package com.orbitdesk.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.orbitdesk.app.R
import com.orbitdesk.app.EXTENSION
import com.orbitdesk.app.OFFICE_STAGE
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.LocalSpatialContainerStateManager
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import kotlinx.coroutines.delay
import com.orbitdesk.app.domain.Computer
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.CircularProgressDefaults
import com.pico.spatial.ui.design.CircularProgressIndicator

@Composable
fun DeskScreen(desk: DeskController, secondary: Boolean = false) {
    val navigator = LocalSpatialNavigator.current
    val focused = LocalWindowInfo.current.isWindowFocused &&
        LocalSpatialContainerStateManager.current.isFocused.value
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = remember { Any() }
    val session = desk.page == Page.DESKTOP
    val showSide = session && desk.separate && !desk.reattach
    if (!secondary) {
        LaunchedEffect(session, desk.display.screens, desk.changing) {
            if (session && desk.display.screens == 3 && !desk.changing && !desk.stageRequested &&
                !desk.stageActive && !desk.suppressStage) desk.enterSpace()
        }
        LaunchedEffect(desk.stageRequested, session) {
            if (session && desk.stageRequested && !desk.stageActive) {
                try {
                    val result = navigator.openStage(OFFICE_STAGE, StageStyle.Mixed)
                    if (result !is OpenStageResult.Allowed) {
                        desk.leaveSpace()
                        desk.message("未能打开空间工作台，继续平面显示")
                    }
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    desk.leaveSpace()
                    desk.message("空间模式不可用，已保留平面桌面")
                }
            }
        }
        LaunchedEffect(showSide) {
            if (showSide && !desk.sideAttached) {
                navigator.openWindowContainer(EXTENSION, tag = "right")
                delay(3500)
                if (!desk.sideAttached) {
                    desk.split(false)
                    desk.message("副窗未打开，已合并显示")
                }
            }
        }
    } else {
        LaunchedEffect(showSide) { if (!showSide) navigator.closeWindowContainer() }
    }
    DisposableEffect(lifecycle, desk) {
        if (secondary) desk.sideAttached = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) desk.visibility(window, true)
            if (event == Lifecycle.Event.ON_STOP) desk.visibility(window, false)
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            desk.visibility(window, false)
            if (secondary) {
                desk.sideClosed()
            } else if (!desk.stageRequested && !desk.stageActive && desk.page != Page.LOGIN && desk.page != Page.ERROR) {
                desk.disconnect()
            }
        }
    }
    if (secondary && !showSide) return
    CompositionLocalProvider(LocalSession provides session) {
        Box(Modifier.fillMaxSize().background(if (session) Night else Paper), contentAlignment = Alignment.Center) {
            when (desk.page) {
                Page.LOGIN -> Login(desk)
                Page.DESKTOP -> if (desk.hidden) Privacy(desk) else if (desk.stageActive) {
                    Action("返回平面桌面") { desk.leaveSpace() }
                } else Desktop(desk, focused, secondary)
                else -> ConnectionShell { Status(desk) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConnectionShell(
    history: (@Composable () -> Unit)? = null, preview: (() -> Unit)? = null,
    localDesktop: (() -> Unit)? = null,
    screen: Any = Unit, content: @Composable () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Night)) {
        Image(painterResource(R.drawable.first_light), null, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(Color(0x4D06182E), Color.Transparent, Color(0x36081524))))) // design-style: fixed-figma-color v0.6.1-preview DeskScreen.kt:103
        Row(Modifier.fillMaxSize().padding(24.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp, end = 24.dp, top = 12.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.orbit_mark), null, Modifier.size(50.dp))
                    Text("Orbit Desk", style = labelStyle(29, true), color = Color.White)
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.CenterStart) {
                    if (history != null) {
                        val tile = RoundedCornerShape(27.dp)
                        Column(Modifier.widthIn(max = 394.dp).fillMaxWidth()
                            .background(Color(0xD0192536), tile).border(1.dp, Color(0x42FFFFFF), tile) // design-style: fixed-figma-color v0.6.1-preview DeskScreen.kt:114
                            .padding(16.dp)) { history() }
                    }
                }
                if (preview != null) {
                    val pill = RoundedCornerShape(30.dp)
                    val glass = Modifier.background(Color(0x87101F30), pill).border(1.dp, Color(0x5AFFFFFF), pill) // design-style: fixed-figma-color v0.6.1-preview DeskScreen.kt:120
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (localDesktop != null) {
                            Action("电脑键鼠 · PICO 互联", glass, dark = true,
                                quiet = true, icon = R.drawable.ic_mouse_fill, onClick = localDesktop)
                        }
                        Action("体验桌面", glass, dark = true, quiet = true,
                            icon = R.drawable.ic_play_circle, onClick = preview)
                    }
                }
            }
            val sheet = RoundedCornerShape(34.dp)
            Box(Modifier.width(510.dp).fillMaxHeight()
                .shadow(20.dp, sheet).clip(sheet)
                .background(Brush.linearGradient(listOf(Color(0xFBFFFFFF), Color(0xF5F2F5F9), Color(0xF2EAF1F9)))) // design-style: fixed-figma-color v0.6.1-preview DeskScreen.kt:135
                .border(1.dp, Color(0xD9FFFFFF), sheet).padding(horizontal = 34.dp, vertical = 18.dp), // design-style: fixed-figma-color v0.6.1-preview DeskScreen.kt:136
                contentAlignment = Alignment.Center) {
                key(screen) {
                    Column(Modifier.fillMaxWidth().appear(screen).verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
                }
            }
        }
    }
}

@Composable
internal fun PageHeading(title: String, subtitle: String? = null, icon: Int? = null, tint: Color = Brand) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (icon != null) {
            Badge(icon, tint)
            Spacer(Modifier.height(4.dp))
        }
        Text(title, style = labelStyle(if (title.length > 10) 27 else 34, true))
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = labelStyle(17), color = NoteInk,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun History(desk: DeskController, select: (Computer?) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text("我的电脑", style = labelStyle(18, true), color = Ink)
        Action("添加", compact = true, dark = true, icon = R.drawable.ic_plus) { select(null) }
    }
    Spacer(Modifier.height(14.dp))
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        desk.profiles.forEach { item ->
            key(item.id) {
                val active = desk.selected == item.id && desk.profile.clean().id == item.id
                val shape = RoundedCornerShape(20.dp)
                Button(onClick = { select(item) }, modifier = Modifier.fillMaxWidth().height(78.dp)
                    .border(1.dp, Color.White.copy(alpha = if (active) .54f else .11f), shape),
                    shape = shape, contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor =
                        if (active) Color(0xFFF3F7FD) else SurfaceFill)) { // design-style: fixed-figma-color v0.6.1-preview DeskScreen.kt:178
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Glyph(R.drawable.ic_computer, if (active) Brand else OrbitBlue, 28.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(if (item.port == "3389") item.host else item.address,
                                color = if (active) TitleInk else Ink, style = labelStyle(18,true),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.user, style = labelStyle(15), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = if (active) NoteInk else SecondaryInk)
                        }
                        if (active) Glyph(R.drawable.ic_check, Brand)
                    }
                }
            }
        }
    }
}

@Composable
private fun Status(desk: DeskController) {
    val cert = desk.challenge
    val error = desk.page == Page.ERROR || cert?.previous != null
    val title = when (desk.page) {
        Page.CERTIFICATE -> if (cert?.previous == null) "确认电脑身份" else "证书已更改，已阻止连接"
        Page.ERROR -> "连接未完成"
        Page.CLOSING -> "正在断开连接…"
        else -> desk.status
    }
    val waiting = desk.page == Page.CONNECTING || desk.page == Page.CLOSING
    if (waiting) CircularProgressIndicator(progressSize = CircularProgressDefaults.Regular, color = Brand)
    PageHeading(title, if (desk.isDemo) "离线体验" else desk.profile.address,
        when {
            waiting -> null
            error -> R.drawable.ic_exclamation_circle
            cert != null -> R.drawable.ic_shield
            else -> R.drawable.ic_computer
        }, if (error) Risk else Brand)
    if (cert != null) {
        Text(if (cert.previous == null) "请通过可信渠道核对证书指纹。若不一致，请取消连接。"
            else "当前指纹与上次保存的不同。请取消连接后核实电脑身份。",
            style = labelStyle(16), color = if (error) Risk else NoteInk)
        Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(18.dp))
            .border(1.dp, Rule, RoundedCornerShape(18.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("颁发给  " + cert.subject, style = labelStyle(16), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("颁发者  " + cert.issuer, style = labelStyle(16), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(vertical = 3.dp).fillMaxWidth().height(1.dp).background(Rule))
            Fingerprint("指纹", cert.fingerprint)
            if (cert.previous != null) Fingerprint("原指纹", cert.previous, Risk)
        }
    }
    if (desk.page == Page.ERROR) Text(desk.notice, style = labelStyle(17), color = NoteInk)
    when (desk.page) {
        Page.CLOSING -> Unit
        Page.ERROR -> Action("返回连接页", Modifier.fillMaxWidth(), primary = true) { desk.back() }
        else -> {
            if (cert != null && cert.previous == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (desk.rememberProfile) Action("信任并记住", Modifier.weight(1f)) { desk.trust(true) }
                    Action("仅本次信任", Modifier.weight(1f), primary = true) { desk.trust(false) }
                }
            }
            Action("取消连接", Modifier.fillMaxWidth(), quiet = cert != null && !error) { desk.disconnect() }
        }
    }
}

@Composable
private fun Fingerprint(label: String, value: String, color: Color = TitleInk) {
    Text(label, style = labelStyle(15, true), color = color)
    Text(groupFingerprint(value),
        modifier = Modifier.clearAndSetSemantics { contentDescription = label + "  " + value },
        style = labelStyle(16).copy(fontFamily = FontFamily.Monospace), color = color)
}

internal fun groupFingerprint(value: String): String {
    val bytes = value.split(':')
    if (bytes.size != 32 || bytes.any { it.length != 2 || it.any { digit -> digit !in "0123456789abcdefABCDEF" } }) return value
    return bytes.chunked(8).joinToString("\n") { it.joinToString(":") }
}

@Composable
internal fun Privacy(desk: DeskController) {
    Box(Modifier.fillMaxSize().background(Night), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.first_light), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color(0x66121C2E))) // design-style: fixed-figma-color v0.6.1-preview DeskScreen.kt:264
        Column(Modifier.width(420.dp).appear(Unit).orbitPanel(32.dp).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Badge(R.drawable.ic_eye_pupil_ring_slash, OrbitBlue, 82.dp)
            Spacer(Modifier.height(4.dp))
            Text("桌面已隐藏", style = labelStyle(32, true))
            Text(if (desk.isDemo) "本地体验已暂停" else "连接保持中，键鼠输入已暂停",
                style = labelStyle(17), color = SecondaryInk)
            Spacer(Modifier.height(12.dp))
            Action("继续使用", Modifier.fillMaxWidth(), primary = true, icon = R.drawable.ic_eye_pupil_ring) {
                desk.hidden = false
            }
            Action(if (desk.isDemo) "结束体验" else "断开连接", quiet = true) { desk.disconnect() }
        }
    }
}
