package com.orbitdesk.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.orbitdesk.app.domain.OfficeGeometry
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.cos
import kotlin.math.sin

private const val PANEL_DP = 1120

/** One rigid transform owns every panel. Turning follow off stops pose writes
 * without re-creating that transform, so the last pose remains in the room. */
private class OfficeRig {
    val world = Entity()
    val head = Entity()
    val panels = mutableListOf<Entity>()
    var located = false
    var centeredAt = -1

    fun arrange(options: OfficeGeometry, actualWidth: Float) {
        if (actualWidth <= 0f || !actualWidth.isFinite()) return
        panels.forEachIndexed { i, panel ->
            val p = options.panel(panels.size, i)
            val factor = p.width / actualWidth
            val y = p.yaw * .5f
            val x = p.pitch * .5f
            panel.components[TransformComponent::class.java]?.apply {
                setScaleVector(Vector3(factor, factor, factor))
                setPosition(Vector3(p.x, p.y, p.z))
                setQuaternion(Quat(cos(y)*sin(x), sin(y)*cos(x), -sin(y)*sin(x), cos(y)*cos(x)))
            }
        }
    }
}

@Composable
internal fun OfficeStage(desk: DeskController) {
    val navigator = LocalSpatialNavigator.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = remember { Any() }
    // Only restore a shared window this stage actually minimized.
    var minimized by remember { mutableStateOf(false) }
    fun restoreCaller() {
        if (minimized) {
            minimized = false
            runCatching { navigator.restoreWindowContainer("OrbitDeskWindow") }
        }
    }
    var running by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    val session = desk.page == Page.DESKTOP && desk.stageRequested
    DisposableEffect(lifecycle) {
        desk.stageActive = true
        if (running) desk.visibility(window, true)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_STOP) {
                running = event == Lifecycle.Event.ON_START
                desk.visibility(window, running)
                if (!running) desk.owner.clear()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            restoreCaller()
            desk.stageActive = false
            desk.leaveSpace()
            desk.visibility(window, false)
        }
    }
    LaunchedEffect(session) {
        if (session) {
            minimized = runCatching { navigator.minimizeWindowContainer("OrbitDeskWindow") }.getOrDefault(false)
        } else {
            restoreCaller()
            navigator.closeStage()
        }
    }
    if (!session) return
    val count = desk.display.screens
    val converter = LocalPhysicalLengthConverter.current
    val panelMeters = converter.dpToLength(PANEL_DP.dp, LengthUnit.Meters)
    val follow = desk.followHead
    val center = desk.recenterId
    val hidden = desk.hidden
    key(count) {
        val rig = remember { OfficeRig() }
        var attached by remember { mutableStateOf(false) }
        DisposableEffect(rig) { onDispose { rig.world.destroy() } }
        LaunchedEffect(attached, desk.geometry, panelMeters) {
            if (attached) rig.arrange(desk.geometry, panelMeters)
        }
        LaunchedEffect(attached, running, follow, center, hidden) {
            if (!attached || !running || hidden || (!follow && rig.located && rig.centeredAt == center))
                return@LaunchedEffect
            val provider = HMDTrackingProvider()
            val transform = rig.head.components[TransformComponent::class.java] ?: return@LaunchedEffect
            try {
                provider.start()
                fun place(position: Vector3, rotation: Quat) {
                    transform.setPosition(rig.world.convertPositionFrom(position, null))
                    transform.setQuaternion(rig.world.convertRotationFrom(rotation, null))
                    rig.located = true
                    rig.centeredAt = center
                }
                val pose = withTimeoutOrNull(2600) { provider.dataFlow.first() }?.hmdPose
                if (pose == null) {
                    desk.leaveSpace()
                    desk.message("未收到头部位置，已返回平面桌面")
                    return@LaunchedEffect
                }
                place(pose.position, pose.rotation)
                if (follow) provider.dataFlow.collect { sample ->
                    if (desk.followHead && desk.stageRequested && !desk.hidden)
                        place(sample.hmdPose.position, sample.hmdPose.rotation)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                desk.leaveSpace()
                desk.message("头部跟随不可用，已返回平面桌面")
            } finally {
                runCatching { provider.stop() }
            }
        }
        val size = panelSize(PANEL_DP.dp, 694.dp)
        SpatialView(Modifier.fillMaxSize(), attachments = {
            repeat(count) { index ->
                AttachmentPanel(id = "orbit-$index", size = size,
                    alignment = AttachmentPanelComponent.Alignment.CENTER) {
                    PicoTheme {
                        CompositionLocalProvider(LocalSession provides true) {
                            if (desk.hidden) Privacy(desk)
                            else if (desk.page == Page.DESKTOP && desk.display.screens == count)
                                Desktop(desk, running, false, index)
                        }
                    }
                }
            }
        }, initial = { content, attachments ->
            content.addEntity(rig.world)
            rig.world.addChild(rig.head)
            repeat(count) { i ->
                attachments.entity("orbit-$i")?.let { panel ->
                    rig.head.addChild(panel)
                    rig.panels.add(panel)
                }
            }
            if (rig.panels.size == count) {
                rig.arrange(desk.geometry, panelMeters)
                attached = true
            } else {
                desk.leaveSpace()
                desk.message("未能完整创建空间屏幕，已返回平面桌面")
            }
        })
    }
}
