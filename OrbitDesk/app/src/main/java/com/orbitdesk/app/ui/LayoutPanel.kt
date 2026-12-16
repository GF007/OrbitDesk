package com.orbitdesk.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.orbitdesk.app.R
import com.orbitdesk.app.domain.Arrangement as ScreenMode
import com.orbitdesk.app.domain.DesktopAction
import com.orbitdesk.app.domain.WindowAction
import com.orbitdesk.app.domain.WindowSize
import com.orbitdesk.app.domain.RowStyle
import com.pico.spatial.ui.design.Slider
import kotlin.math.roundToInt
import com.orbitdesk.app.domain.LayoutEffect
import com.orbitdesk.app.domain.Workspace
import com.orbitdesk.app.domain.layoutEffect
import com.orbitdesk.app.domain.requiresLayoutConfirmation
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults

private data class PendingLayout(val target: Workspace, val effect: LayoutEffect)
private enum class LayoutTab(val label: String) {
    SCREENS("显示布局"), WINDOWS("窗口排列"), SPATIAL("空间位置")
}

@Composable
internal fun LayoutPanel(desk: DeskController, focused: Boolean, close: () -> Unit) {
    val plan = desk.display
    val mode = ScreenMode.of(plan, desk.separate)
    var tab by remember { mutableStateOf(LayoutTab.SCREENS) }
    var pending by remember(plan, desk.dynamic) { mutableStateOf<PendingLayout?>(null) }
    val saved = desk.saved
    val ready = focused && !desk.changing
    fun apply(target: Workspace, restore: Boolean = false) {
        if (!ready || desk.hidden) return
        val effect = layoutEffect(plan, desk.separate, target, desk.dynamic, restore)
        if (effect == LayoutEffect.CURRENT || effect == LayoutEffect.UNAVAILABLE) return
        if (requiresLayoutConfirmation(plan, target, effect)) {
            pending = PendingLayout(target, effect)
        } else {
            close()
            if (!restore && effect == LayoutEffect.LOCAL_VIEW) {
                if (target.separate && desk.stageRequested) desk.leaveSpace()
                desk.split(target.separate)
            }
            else desk.arrange(target)
        }
    }

    val request = pending
    if (request != null) {
        val future = request.effect == LayoutEffect.NEXT_CONNECTION
        val removing = request.target.display.screens < plan.screens
        Text(when {
            future -> "下次连接时应用？"
            removing -> "移除扩展屏？"
            else -> "更改远端分辨率？"
        }, style = labelStyle(24, true))
        Text(when {
            future -> "这台电脑不支持实时切换。下次将使用 " + request.target.display.summary + "，现在的桌面保持不变。"
            removing -> "将改为${request.target.display.summary}。Windows 可能重新排列被移除屏幕上的窗口。"
            else -> "将应用 " + request.target.display.summary + "。Windows 可能重新排列窗口。"
        }, style = labelStyle(17), color = SecondaryInk)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action("取消", Modifier.weight(1f)) { pending = null }
            Action(if (future) "下次应用" else if (removing) "确认移除" else "应用布局",
                Modifier.weight(1f), enabled = ready, destructive = removing && !future, primary = !removing || future) {
                if (ready && desk.dynamic == (request.effect == LayoutEffect.LIVE_RESIZE)) {
                    close()
                    desk.arrange(request.target)
                }
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (item in LayoutTab.entries) {
            Action(item.label, compact = true, primary = item == tab, quiet = item != tab) { tab = item }
        }
        Spacer(Modifier.weight(1f))
        Text(if (tab == LayoutTab.SCREENS) "${plan.width} × ${plan.height}" else "",
            style = labelStyle(15), color = SecondaryInk, maxLines = 1)
        ToolButton("收起", R.drawable.ic_cross) { close() }
    }
    if (tab == LayoutTab.WINDOWS) {
        WindowCommands(desk, ready, close)
        return
    }
    if (tab == LayoutTab.SPATIAL) {
        GeometryControls(desk, ready, close)
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (item in ScreenMode.entries) {
            val target = item.target(plan).copy(geometry = desk.geometry)
            val effect = layoutEffect(plan, desk.separate, target, desk.dynamic)
            Choice(item, item == mode, ready && effect != LayoutEffect.UNAVAILABLE,
                Modifier.weight(1f)) { apply(target) }
        }
    }
    val hint = when {
        !plan.copy(screens = 3).valid -> "三屏需调整为每屏 1080p，确认后才会更改。"
        !desk.dynamic -> "更改屏数将在下次连接时生效。"
        desk.stageActive -> "在「空间位置」调整环绕、距离和躺倒模式。"
        mode == ScreenMode.TRIPLE -> "三屏横向拼接，可跨屏拖动。在「空间位置」开启环绕。"
        mode == ScreenMode.SEPARATE -> "两个窗口独立摆放，选连续双屏可跨屏拖动。"
        mode == ScreenMode.JOINED -> "可跨屏拖动。选独立双窗只调整空间窗口。"
        else -> "第二块屏幕会加在右侧，主屏尺寸不变。"
    }
    Text(hint, style = labelStyle(15), color = SecondaryInk)
    Box(Modifier.fillMaxWidth().height(1.dp).background(SurfaceFill))
    Text(if (desk.isDemo) "虚拟桌面 · 本地演示" else "Windows 虚拟桌面", style = labelStyle(17, true))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (action in DesktopAction.entries) {
            Action(action.label, Modifier.weight(1f), compact = true, enabled = ready) {
                if (ready && !desk.hidden) {
                    desk.input?.shortcut(*action.codes)
                    close()
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(SurfaceFill))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (saved != null) {
            Text("已存 · " + ScreenMode.of(saved.display, saved.separate).title,
                Modifier.weight(1f), style = labelStyle(15), color = SecondaryInk, maxLines = 1)
            Action("恢复布局", compact = true, enabled = ready, icon = R.drawable.ic_arrow_clockwise) {
                apply(saved, restore = true)
            }
        } else Spacer(Modifier.weight(1f))
        if (desk.separate) {
            Action("等高并排", compact = true, enabled = ready) {
                if (ready && !desk.hidden) {
                    val size = desk.mainSize ?: WindowSize(1120, 720)
                    close()
                    desk.arrange(Workspace(plan, separate = true, main = size, side = size, geometry = desk.geometry))
                }
            }
        }
        Action("保存布局", compact = true, primary = true, enabled = ready && plan.valid) {
            if (ready) {
                desk.saveLayout()
                close()
            }
        }
    }
}

@Composable
private fun GeometryControls(desk: DeskController, ready: Boolean, close: () -> Unit) {
    val row = desk.geometry
    val spatial = desk.stageActive
    val count = desk.display.screens
    if (count > 1) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (style in RowStyle.entries) {
                Action(style.label, Modifier.weight(1f), primary = row.style == style, compact = true) {
                    desk.geometry = desk.geometry.copy(style = style)
                }
            }
        }
    }
    MeasureRow("距离", row.distanceCm, 110f..230f, "cm") { desk.geometry = desk.geometry.copy(distanceCm = it) }
    MeasureRow("屏宽", row.widthCm, 75f..130f, "cm") { desk.geometry = desk.geometry.copy(widthCm = it) }
    if (count == 3) {
        MeasureRow("两侧联动", row.wingPercent, 70f..115f, "%") {
            desk.geometry = desk.geometry.copy(wingPercent = it)
        }
        MeasureRow("两侧高度", row.liftCm, -25f..25f, "cm", centered = true) {
            desk.geometry = desk.geometry.setHeight(it)
        }
    }
    Text(when {
        !spatial -> "进入空间工作台会暂时离开共享空间，Windows 分辨率不变。"
        desk.followHead -> "整组屏幕跟随头部。点「固定在此」停在当前位置。"
        count == 3 -> "两侧镜像调整，靠近中心线时吸附。可在「显示布局」保存。"
        else -> "位置固定在当前空间。点「躺倒模式」使屏幕跟随头部。"
    }, style = labelStyle(15), color = SecondaryInk)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (spatial) {
            Action("返回平面", compact = true, enabled = ready) { close(); desk.leaveSpace() }
            Action("重新居中", compact = true, enabled = ready) {
                desk.geometry = desk.geometry.setHeight(0)
                desk.recenterId++
            }
            Action(if (desk.followHead) "停止跟随" else "躺倒模式", Modifier.weight(1f),
                compact = true, primary = true, enabled = ready) {
                desk.followHead = !desk.followHead
                close()
            }
        } else {
            Action("躺倒模式", Modifier.weight(1f), compact = true, enabled = ready) {
                close(); desk.enterSpace(follow = true)
            }
            Action("进入空间工作台", Modifier.weight(1f), compact = true, primary = true, enabled = ready) {
                close(); desk.enterSpace()
            }
        }
    }
}

@Composable
private fun MeasureRow(title: String, value: Int, range: ClosedFloatingPointRange<Float>, unit: String,
                       centered: Boolean = false, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.width(78.dp), style = labelStyle(16))
        Slider(value = value.toFloat(), onValueChange = { change(it.roundToInt()) }, valueRange = range,
            modifier = Modifier.weight(1f))
        Text(if (centered && value == 0) "已对齐" else "$value $unit", Modifier.width(76.dp),
            color = OrbitBlue, style = labelStyle(16, true))
    }
}

@Composable
private fun WindowCommands(desk: DeskController, ready: Boolean, close: () -> Unit) {
    Text(if (desk.isDemo) "本地体验 · 使用模拟窗口" else "先选中 Windows 窗口，再选择摆放方式。",
        style = labelStyle(16), color = SecondaryInk)
    val commands = WindowAction.entries
    commands.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (action in row) {
                val move = action == WindowAction.PREVIOUS_SCREEN || action == WindowAction.NEXT_SCREEN
                val supported = (!move || desk.display.screens > 1) &&
                    !(desk.isDemo && action == WindowAction.SNAP_LAYOUTS)
                Action(action.label, Modifier.weight(1f), compact = true, enabled = ready && supported) {
                    if (ready && !desk.hidden && supported) {
                        desk.input?.shortcut(*action.codes)
                        close()
                    }
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(SurfaceFill))
    Text(if (desk.isDemo) "进入远程会话后可打开 Windows 贴靠布局。"
        else "「贴靠布局」打开 Windows 11 的分区选择器，具体选项由系统和当前应用决定。",
        style = labelStyle(15), color = SecondaryInk)
}

@Composable
private fun Choice(kind: ScreenMode, current: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val outline = RoundedCornerShape(19.dp)
    val tint by animateColorAsState(if (current) OrbitBlue else Color(0xA9E4EDFF), tween(125), label = "selection") // design-style: fixed-figma-color v0.6.1-preview LayoutPanel.kt:137
    Button(onClick = onClick, enabled = enabled, shape = outline,
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.height(103.dp).semantics { selected = current }
            .border(if (current) 2.dp else 1.dp, if (current) tint else Color(0x23FFFFFF), outline), // design-style: fixed-figma-color v0.6.1-preview LayoutPanel.kt:141
        colors = ButtonDefaults.buttonColors(containerColor = if (current) Color(0xFF264969) else Color(0xFF383E48), // design-style: fixed-figma-color v0.6.1-preview LayoutPanel.kt:142
            contentColor = Ink)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (current) Box(Modifier.align(Alignment.TopEnd).padding(9.dp)) { Glyph(R.drawable.ic_check, OrbitBlue, 18.dp) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Canvas(Modifier.size(86.dp, 36.dp)) {
                    val edge = 4.dp.toPx()
                    val w = if (kind == ScreenMode.SINGLE) size.width * .69f else size.width
                    val h = if (kind == ScreenMode.SINGLE) size.height * .92f else size.height * .78f
                    val y = (size.height - h) * .5f
                    fun screen(x: Float, width: Float) {
                        val bounds = Size(width, h)
                        drawRoundRect(Brush.verticalGradient(listOf(tint.copy(alpha = .42f), tint.copy(alpha = .08f))),
                            Offset(x,y), bounds, CornerRadius(edge))
                        drawRoundRect(tint, Offset(x,y), bounds, CornerRadius(edge), style = Stroke(1.6.dp.toPx()))
                    }
                    when (kind) {
                        ScreenMode.SINGLE -> screen((size.width - w) / 2, w)
                        ScreenMode.JOINED, ScreenMode.TRIPLE -> {
                            screen(0f, w)
                            val count = if (kind == ScreenMode.TRIPLE) 3 else 2
                            for (i in 1 until count) {
                                val x = i * w / count
                                drawLine(tint, Offset(x, y), Offset(x, y + h), 1.6.dp.toPx())
                            }
                        }
                        ScreenMode.SEPARATE -> {
                            screen(0f, w/2-edge)
                            screen(w/2+edge, w/2-edge)
                        }
                    }
                }
                Text(kind.title, color = if (enabled) Ink else SecondaryInk.copy(alpha = .65f),
                    style = labelStyle(16, current))
            }
        }
    }
}
