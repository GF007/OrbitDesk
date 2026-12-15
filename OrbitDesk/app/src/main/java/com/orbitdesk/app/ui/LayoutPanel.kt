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
import com.orbitdesk.app.domain.LayoutEffect
import com.orbitdesk.app.domain.Workspace
import com.orbitdesk.app.domain.layoutEffect
import com.orbitdesk.app.domain.requiresLayoutConfirmation
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults

private data class PendingLayout(val target: Workspace, val effect: LayoutEffect)

@Composable
internal fun LayoutPanel(desk: DeskController, focused: Boolean, close: () -> Unit) {
    val plan = desk.display
    val mode = ScreenMode.of(plan, desk.separate)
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
            if (!restore && effect == LayoutEffect.LOCAL_VIEW) desk.split(target.separate)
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
            removing -> "Windows 可能把副屏窗口移到主屏。只想把屏幕放在一起，可以选择连续双屏。"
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
        Text("显示布局", Modifier.weight(1f), style = labelStyle(22, true))
        Text("${plan.width} × ${plan.height}" + if (plan.screens == 2) " / 屏" else "",
            style = labelStyle(16), color = SecondaryInk)
        ToolButton("收起", R.drawable.ic_cross) { close() }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (item in ScreenMode.entries) {
            val target = item.target(plan)
            val effect = layoutEffect(plan, desk.separate, target, desk.dynamic)
            Choice(item, item == mode, ready && effect != LayoutEffect.UNAVAILABLE,
                Modifier.weight(1f)) { apply(target) }
        }
    }
    val hint = when {
        !plan.copy(screens = 2).valid -> "双屏超过当前像素上限，请先降低每屏分辨率。"
        !desk.dynamic -> "更改屏数将在下次连接时生效。"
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
        Action("保存布局", compact = true, primary = true, enabled = ready && plan.valid) {
            if (ready) {
                desk.saveLayout()
                close()
            }
        }
    }
}

@Composable
private fun Choice(kind: ScreenMode, current: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val outline = RoundedCornerShape(19.dp)
    val tint by animateColorAsState(if (current) OrbitBlue else Color(0xA9E4EDFF), tween(125), label = "selection")
    Button(onClick = onClick, enabled = enabled, shape = outline,
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.height(103.dp).semantics { selected = current }
            .border(if (current) 2.dp else 1.dp, if (current) tint else Color(0x23FFFFFF), outline),
        colors = ButtonDefaults.buttonColors(containerColor = if (current) Color(0xFF264969) else Color(0xFF383E48),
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
                        ScreenMode.JOINED -> {
                            screen(0f, w)
                            drawLine(tint, Offset(w/2,y), Offset(w/2,y+h), 1.6.dp.toPx())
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
