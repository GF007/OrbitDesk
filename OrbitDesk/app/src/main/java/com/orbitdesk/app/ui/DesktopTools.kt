package com.orbitdesk.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitdesk.app.R
import com.orbitdesk.app.domain.RemoteInput
import com.orbitdesk.app.domain.Pixel
import com.orbitdesk.app.domain.Viewport
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.Switch

internal enum class Tool {
    DESKTOP, PRECISION, READ, DRAG, RIGHT, MORE, TEXT, KEYS, POINTER, CUSTOM, LAYOUT, LEAVE;

    val picking get() = this == PRECISION || this == READ || this == DRAG
    val transient get() = picking || this == RIGHT
}

@Composable
internal fun ToolButton(label: String, icon: Int, active: Boolean = false, click: () -> Unit) {
    val tint = if (active) Color.White else Ink
    IconButton(onClick = click, modifier = Modifier.size(50.dp), size = IconButtonDefaults.Regular,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (active) Brand else Color.Transparent, contentColor = tint)) {
        Icon(painterResource(icon), contentDescription = label, tint = tint, modifier = Modifier.size(23.dp))
    }
}

@Composable
internal fun DeskBar(desk: DeskController, view: Viewport, tool: Tool, selected: Boolean, focused: Boolean,
                     capturing: Boolean, secondary: Boolean, change: (Tool) -> Unit) {
    val choosing = tool != Tool.DESKTOP
    val hint = when {
        desk.changing -> "正在调整显示器…"
        tool == Tool.PRECISION -> if (selected) "点选放大区，点外部取消" else "点一下要放大的位置"
        tool == Tool.DRAG -> if (selected) "点终点完成拖放" else "点一下拖放起点"
        tool == Tool.RIGHT -> "下一次点按为右键"
        tool == Tool.READ -> "点一下要放大的位置"
        tool == Tool.TEXT -> "在本机输入"
        tool == Tool.LEAVE -> "等待确认"
        choosing -> if (desk.isDemo) "本机操作" else "已连接"
        desk.feedback.isNotEmpty() -> desk.feedback
        desk.mouseOnly -> if (capturing) "键鼠专注" else "点按桌面以输入"
        !capturing -> "输入已暂停"
        desk.isDemo -> "本地模拟"
        else -> "输入到 Windows"
    }
    val signal = when {
        desk.changing -> Color(0xFFFFCC70) // design-style: fixed-figma-color v0.6.1-preview DesktopTools.kt:77
        desk.isDemo || tool.transient || tool == Tool.TEXT -> OrbitBlue
        !capturing && !choosing -> SecondaryInk.copy(alpha = .65f)
        else -> Active
    }
    Row(Modifier.fillMaxWidth().height(64.dp).background(Brush.verticalGradient(
        listOf(Color(0xFF242931), Color(0xFF1A1E25)))).padding(start = 21.dp, end = 12.dp), // design-style: fixed-figma-color v0.6.1-preview DesktopTools.kt:83
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(9.dp).background(signal, CircleShape))
            val title = if (desk.isDemo) "离线体验" else desk.profile.host
            val role = when {
                secondary -> "  ·  扩展屏"
                desk.separate -> "  ·  主屏"
                desk.display.screens > 1 -> "  ·  " + desk.display.screenLabel
                else -> ""
            }
            Text(title + role, Modifier.weight(1f, fill = false), style = labelStyle(18, true),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.width(1.dp).height(15.dp).background(Color(0x47FFFFFF))) // design-style: fixed-figma-color v0.6.1-preview DesktopTools.kt:97
            Text(hint, style = labelStyle(15), color = if (tool.transient || desk.feedback.isNotEmpty()) OrbitBlue else SecondaryInk,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!tool.transient && desk.readingCenter == null) {
            ShortcutStrip(desk, Modifier.weight(1.7f), focused && tool == Tool.DESKTOP && !desk.changing,
                tool == Tool.CUSTOM) { change(Tool.CUSTOM) }
        }
        if (tool.transient) Action("取消", compact = true) { change(Tool.DESKTOP) }
        if (desk.stageActive && desk.followHead) {
            Action("固定在此", compact = true, primary = true) { desk.followHead = false }
        }
        if (desk.readingCenter != null && tool == Tool.DESKTOP && view.scale > 0) {
            ReadingMap(view) { desk.readingCenter = it }
            Action("恢复整屏", compact = true) { desk.readingCenter = null }
        }
        Action("布局", compact = true, icon = R.drawable.ic_windows_overlapping,
            primary = tool == Tool.LAYOUT, enabled = !desk.changing) { change(Tool.LAYOUT) }
        Action(if (desk.mouseOnly) "退出专注" else "键鼠专注", compact = true, primary = desk.mouseOnly,
            enabled = !desk.changing, icon = R.drawable.ic_mouse_fill) {
            if (tool != Tool.DESKTOP) change(Tool.DESKTOP)
            desk.toggleMouseOnly()
        }
        Row(Modifier.background(SurfaceFill, CircleShape), verticalAlignment = Alignment.CenterVertically) {
            ToolButton("精确点选", R.drawable.ic_search_plus, tool == Tool.PRECISION) { change(Tool.PRECISION) }
            ToolButton("键盘", R.drawable.ic_keyboard_fill, tool == Tool.TEXT) { change(Tool.TEXT) }
        }
        Box(Modifier.padding(horizontal = 5.dp).width(1.dp).height(21.dp).background(Color(0x42FFFFFF))) // design-style: fixed-figma-color v0.6.1-preview DesktopTools.kt:112
        ToolButton("隐藏", R.drawable.ic_eye_pupil_ring_slash) { desk.hideDesktop() }
        ToolButton("更多", R.drawable.ic_ellipsis, tool == Tool.MORE || tool == Tool.KEYS || tool == Tool.POINTER || tool == Tool.LEAVE) {
            change(Tool.MORE)
        }
    }
}

@Composable
private fun ReadingMap(view: Viewport, shift: (Pixel) -> Unit) {
    Canvas(Modifier.size(100.dp, 56.dp)
        .semantics { contentDescription = "阅读视野，点按或拖动平移" }
        .pointerInput(view.width, view.height) {
            awaitPointerEventScope {
                var owner: PointerId? = null
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { owner == null || owner == it.id } ?: continue
                    if (event.type == PointerEventType.Press && owner == null) owner = change.id
                    if (owner == null) continue
                    val point = change.position
                    if (event.type != PointerEventType.Exit) {
                        shift(view.mapCenter(point.x / size.width, point.y / size.height))
                    }
                    change.consume()
                    if (event.type == PointerEventType.Release || event.type == PointerEventType.Exit) owner = null
                }
            }
        }) {
        val frame = Size(size.width - 8.dp.toPx(), size.height - 8.dp.toPx())
        val origin = Offset(4.dp.toPx(), 4.dp.toPx())
        val corner = CornerRadius(5.dp.toPx())
        drawRoundRect(Color(0xFF283D62), origin, frame, corner) // design-style: fixed-figma-color v0.6.1-preview DesktopTools.kt:144
        drawRoundRect(SecondaryInk.copy(alpha = .65f), origin, frame, corner, style = Stroke(1.dp.toPx()))
        val xScale = frame.width / view.width
        val yScale = frame.height / view.height
        val topLeft = origin + Offset(view.startColumn * xScale, view.startRow * yScale)
        val bounds = Size(view.visibleWidth / view.scale * xScale, view.visibleHeight / view.scale * yScale)
        drawRoundRect(Brand, topLeft, bounds, corner)
        drawRoundRect(OrbitBlue, topLeft, bounds, corner, style = Stroke(2.dp.toPx()))
    }
}

private val shortcuts = listOf(
    "Esc" to intArrayOf(1), "Tab" to intArrayOf(15), "退格" to intArrayOf(14), "回车" to intArrayOf(28),
    "全选" to intArrayOf(29, 30), "复制" to intArrayOf(29, 46), "粘贴" to intArrayOf(29, 47), "撤销" to intArrayOf(29, 44),
    "Win" to intArrayOf(0x15b), "Alt + Tab" to intArrayOf(56, 15),
    "上翻页" to intArrayOf(0x149), "下翻页" to intArrayOf(0x151)
)

@Composable
internal fun BoxScope.DeskPanel(
    desk: DeskController, input: RemoteInput, tool: Tool, view: Viewport, focused: Boolean, change: (Tool) -> Unit
) {
    if (tool == Tool.DESKTOP || tool.transient) return
    val width = when (tool) {
        Tool.MORE -> 260.dp
        Tool.LEAVE -> 444.dp
        Tool.KEYS -> 632.dp
        Tool.LAYOUT -> 608.dp
        Tool.POINTER -> 472.dp
        Tool.CUSTOM -> 584.dp
        else -> 696.dp
    }
    Box(Modifier.fillMaxSize().background(Night.copy(alpha = if (tool == Tool.LEAVE) .42f else .075f))
        .pointerInput(tool) { detectTapGestures { change(Tool.DESKTOP) } })
    val placement = when {
        tool == Tool.MORE || tool == Tool.KEYS || tool == Tool.LAYOUT || tool == Tool.POINTER -> Alignment.TopEnd
        tool == Tool.LEAVE -> Alignment.Center
        tool == Tool.TEXT && (input.lastClick?.let { view.top + it.top * view.scale } ?: Float.MAX_VALUE) <
            (view.visibleTop + view.visibleHeight * .4f) -> Alignment.BottomCenter
        else -> Alignment.TopCenter
    }
    Column(Modifier.align(placement)
        .padding(12.dp).width(width).appear(tool).orbitPanel()
        .pointerInput(Unit) { detectTapGestures { } }.padding(when (tool) {
            Tool.MORE -> 10.dp
            Tool.LEAVE -> 26.dp
            else -> 18.dp
        }), verticalArrangement = Arrangement.spacedBy(if (tool == Tool.MORE) 2.dp else 12.dp)) {
        when (tool) {
            Tool.MORE -> {
                if (desk.readingCenter == null && !desk.separate && !desk.stageActive) {
                    MenuCommand("放大阅读", R.drawable.ic_expand) { change(Tool.READ) }
                }
                MenuCommand("右键", R.drawable.ic_mouse_fill) { change(Tool.RIGHT) }
                MenuCommand("两点拖放", R.drawable.ic_pointer) { change(Tool.DRAG) }
                MenuCommand("快捷键", R.drawable.ic_keyboard_fill) { change(Tool.KEYS) }
                MenuCommand("鼠标设置", R.drawable.ic_sliders_horizontal) { change(Tool.POINTER) }
                Box(Modifier.padding(horizontal = 12.dp, vertical = 5.dp).fillMaxWidth().height(1.dp).background(SurfaceFill))
                MenuCommand(if (desk.isDemo) "结束体验" else "断开", R.drawable.ic_arrow_exit_door, leave = true) {
                    if (desk.isDemo) desk.disconnect() else change(Tool.LEAVE)
                }
            }
            Tool.LAYOUT -> LayoutPanel(desk, focused) { change(Tool.DESKTOP) }
            Tool.CUSTOM -> ShortcutPanel(desk, focused) { change(Tool.DESKTOP) }
            Tool.POINTER -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("鼠标设置", Modifier.weight(1f), style = labelStyle(22, true))
                    ToolButton("收起", R.drawable.ic_cross) { change(Tool.DESKTOP) }
                }
                PointerOption("反转纵向滚轮", "只影响桌面内的上下滚动", desk.reverseWheel, desk::changeWheel)
                Box(Modifier.fillMaxWidth().height(1.dp).background(SurfaceFill))
                PointerOption("显示辅助指针", "系统指针不可见时再开启", desk.showPointer, desk::changePointer)
                Box(Modifier.fillMaxWidth().height(1.dp).background(SurfaceFill))
                Text("「键鼠专注」仅作用于远程画面。眼动、手势和系统焦点由 PICO 管理。",
                    style = labelStyle(15), color = SecondaryInk)
                PicoSettings(desk)
            }
            Tool.LEAVE -> {
                Badge(R.drawable.ic_arrow_exit_door, Warm, 54.dp)
                Text("断开连接？", style = labelStyle(25, true))
                Text("仅断开远程桌面，不主动注销 Windows。", color = SecondaryInk, style = labelStyle(17))
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Action("继续使用", Modifier.weight(1f), primary = true) { change(Tool.DESKTOP) }
                    Action("确认断开", Modifier.weight(1f), destructive = true) { desk.disconnect() }
                }
            }
            Tool.KEYS -> {
                Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glyph(R.drawable.ic_keyboard_fill, OrbitBlue, 24.dp)
                    Text("快捷键", style = labelStyle(21, true))
                }
                shortcuts.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (label, keys) ->
                            Action(label, Modifier.weight(1f), enabled = focused) {
                                input.shortcut(*keys)
                                change(Tool.DESKTOP)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Action("Ctrl + Alt + Del", compact = true, quiet = true, enabled = focused) {
                        input.shortcut(29, 56, 0x153)
                        change(Tool.DESKTOP)
                    }
                    Action("收起", compact = true, quiet = true) { change(Tool.DESKTOP) }
                }
            }
            Tool.TEXT -> TextEntry(focused) { value ->
                if (value != null) input.text(value)
                change(Tool.DESKTOP)
            }
            else -> Unit
        }
    }
}

@Composable
private fun PicoSettings(desk: DeskController) {
    val context = LocalContext.current
    Action("打开 PICO 系统设置", Modifier.fillMaxWidth(), compact = true) {
        try {
            context.startActivity(Intent("pui.settings.action.SETTINGS")
                .setPackage("com.picovr.settings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            desk.message("请从 PICO 控制中心打开系统设置")
        } catch (_: SecurityException) {
            desk.message("当前系统不允许应用打开设置")
        }
    }
}

@Composable
private fun PointerOption(title: String, detail: String, enabled: Boolean, update: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = labelStyle(17, true))
            Text(detail, style = labelStyle(15), color = SecondaryInk)
        }
        Switch(checked = enabled, onCheckedChange = update,
            modifier = Modifier.semantics { contentDescription = title })
    }
}

@Composable
private fun MenuCommand(label: String, icon: Int, leave: Boolean = false, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Ink),
        shape = RoundedCornerShape(15.dp), contentPadding = PaddingValues(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Glyph(icon, if (leave) Warm else OrbitBlue, 24.dp)
            Text(label, color = if (leave) Warm else Ink, style = labelStyle(18))
        }
    }
}

@Composable
private fun TextEntry(focused: Boolean, finish: (String?) -> Unit) {
    val focus = remember { FocusRequester() }
    var draft by remember { mutableStateOf(TextFieldValue()) }
    val problem = when {
        draft.composition != null -> "请先确认候选词"
        draft.text.length > 512 -> "请分段发送，每次最多 512 个字符"
        draft.text.any(Char::isISOControl) -> "请移除换行或控制字符"
        else -> null
    }
    LaunchedEffect(focused) { if (focused) focus.requestFocus() }
    TextField(value = draft, onValueChange = { draft = it }, singleLine = true, cornerRadius = 16.dp,
        textStyle = labelStyle(18), colors = orbitFieldColors(),
        leadingContent = { Glyph(R.drawable.ic_keyboard_fill, OrbitBlue) },
        placeholder = { Text("输入要发送的文字", color = Ink, style = labelStyle(18)) },
        modifier = Modifier.fillMaxWidth().height(58.dp).border(1.dp, OrbitBlue.copy(alpha = .55f),
            RoundedCornerShape(16.dp)).focusRequester(focus).semantics { contentDescription = "要发送的文字" })
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(problem ?: "仅发送文字，不按回车", Modifier.weight(1f).padding(start = 48.dp),
            style = labelStyle(15), color = if (problem == null) SecondaryInk else Warm)
        Action("收起", quiet = true) { finish(null) }
        Action("发送", primary = true, trailing = R.drawable.ic_arrow_right,
            enabled = focused && draft.text.isNotEmpty() && problem == null) {
            if (focused && draft.text.isNotEmpty() && problem == null) {
                val value = draft.text
                draft = TextFieldValue()
                finish(value)
            }
        }
    }
}
