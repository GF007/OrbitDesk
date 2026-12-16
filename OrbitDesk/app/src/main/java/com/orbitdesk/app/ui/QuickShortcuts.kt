package com.orbitdesk.app.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitdesk.app.R
import com.orbitdesk.app.domain.KeyChord
import com.orbitdesk.app.domain.QuickShortcut
import com.pico.spatial.ui.design.TextField
import kotlinx.coroutines.delay

@Composable
internal fun ShortcutStrip(
    desk: DeskController, modifier: Modifier, enabled: Boolean, editing: Boolean, manage: () -> Unit
) {
    val input = desk.input ?: return
    var playing by remember(input) { mutableStateOf<QuickShortcut?>(null) }
    LaunchedEffect(input, playing, enabled) {
        val command = playing ?: return@LaunchedEffect
        try {
            if (!enabled) return@LaunchedEffect
            for ((i, step) in command.steps.withIndex()) {
                if (i > 0) delay(110)
                if (desk.input !== input || desk.page != Page.DESKTOP || desk.hidden ||
                    desk.changing || input.dragging) break
                step.send(input)
            }
        } finally {
            playing = null
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
        Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (item in desk.quickShortcuts) {
                Action(item.name, Modifier.widthIn(max = 152.dp), compact = true,
                    enabled = enabled && playing == null) {
                    if (enabled && playing == null && !input.dragging) playing = item
                }
            }
        }
        ToolButton("自定义快捷键", R.drawable.ic_plus, editing, manage)
    }
}

@Composable
internal fun ShortcutPanel(desk: DeskController, focused: Boolean, close: () -> Unit) {
    val items = desk.quickShortcuts
    var editing by remember { mutableStateOf<Int?>(if (items.size < QuickShortcut.MAX_ITEMS) -1 else null) }
    val index = editing
    if (index != null) {
        val original = items.getOrNull(index)
        key(index, original) {
            EditShortcut(original, focused, items.filterIndexed { i, _ -> i != index },
                manage = if (items.isEmpty()) null else ({ editing = null }), close = close) { replacement ->
                val next = items.toMutableList()
                when {
                    original == null && replacement != null -> next.add(replacement)
                    original != null && replacement == null -> next.removeAt(index)
                    original != null && replacement != null -> next[index] = replacement
                }
                desk.saveShortcuts(next)
                close()
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("管理快捷键", Modifier.weight(1f), style = labelStyle(21, true))
        if (items.size < QuickShortcut.MAX_ITEMS) {
            Action("新建", compact = true, icon = R.drawable.ic_plus) { editing = -1 }
        }
        ToolButton("收起", R.drawable.ic_cross, click = close)
    }
    Column(Modifier.heightIn(max = 285.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, item ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = labelStyle(17, true))
                    Text(item.label, color = SecondaryInk, style = labelStyle(14), maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                Action("编辑", Modifier.semantics { contentDescription = "编辑" + item.name },
                    compact = true) { editing = i }
            }
        }
    }
}

@Composable
private fun EditShortcut(
    original: QuickShortcut?, focused: Boolean, others: List<QuickShortcut>, manage: (() -> Unit)?,
    close: () -> Unit, save: (QuickShortcut?) -> Unit
) {
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    var steps by remember { mutableStateOf(original?.steps.orEmpty()) }
    var recording by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf("") }
    val command = QuickShortcut(name.trim(), steps)
    val duplicate = others.any { it.name == command.name }
    val focus = remember { FocusRequester() }
    var recorderFocused by remember(recording) { mutableStateOf(false) }
    LaunchedEffect(focused, recording) {
        if (!focused) recording = false
        else if (recording) focus.requestFocus()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (original == null) "新建快捷键" else "编辑快捷键", Modifier.weight(1f),
            style = labelStyle(22, true))
        if (manage != null && !recording) Action("管理", compact = true, quiet = true, onClick = manage)
        ToolButton("取消编辑", R.drawable.ic_cross, click = close)
    }
    if (deleting) {
        Text("从顶栏移除「${original?.name}」？", style = labelStyle(18))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action("取消", Modifier.weight(1f)) { deleting = false }
            Action("确认移除", Modifier.weight(1f), destructive = true) { save(null) }
        }
        return
    }
    if (!recording) {
        TextField(value = name, onValueChange = {
            if (it.length <= 12 && it.none(Char::isISOControl)) name = it
        }, singleLine = true, cornerRadius = 16.dp, textStyle = labelStyle(17),
            colors = orbitFieldColors(), placeholder = { Text("名称，例如 保存全部", color = SecondaryInk) },
            modifier = Modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = "快捷键名称" })
    }
    // Only this explicit, focused recorder handles hardware key events. Label entry, the login
    // form and the rest of the application are never observed. No background listener.
    val recorder = if (!recording) Modifier else Modifier.focusRequester(focus)
        .onFocusChanged {
            if (recorderFocused && !it.hasFocus) recording = false
            recorderFocused = it.hasFocus
        }
        .onPreviewKeyEvent {
            val event = it.nativeKeyEvent
            if (focused && recording && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
                !KeyChord.isModifier(event.keyCode)) {
                val chord = KeyChord.fromEvent(event)
                when {
                    event.keyCode == KeyEvent.KEYCODE_ESCAPE -> recording = false
                    !chord.valid -> warning = "请按组合键或功能键，普通文字不会录入"
                    steps.size < QuickShortcut.MAX_STEPS -> {
                        steps = steps + chord
                        warning = ""
                        if (steps.size == QuickShortcut.MAX_STEPS) recording = false
                    }
                }
            }
            true
        }.focusable()
    Column(Modifier.fillMaxWidth().background(if (recording) Brand.copy(alpha = .24f) else SurfaceFill,
        RoundedCornerShape(16.dp)).then(recorder).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(when {
            recording -> "●  正在录制  ·  ${steps.size} / ${QuickShortcut.MAX_STEPS}"
            steps.isEmpty() -> "键盘组合"
            else -> "已录入 ${steps.size} 步"
        }, style = labelStyle(15, true), color = if (recording) OrbitBlue else SecondaryInk)
        Text(command.label.ifEmpty { if (recording) "按下组合键，Esc 结束" else "点击开始录制，例如 Ctrl + S" },
            Modifier.heightIn(max = 90.dp).verticalScroll(rememberScrollState()), style = labelStyle(18, true))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val wasRecording = recording
        Action(if (recording) "停止录制" else if (steps.isEmpty()) "开始录制" else "继续录制",
            compact = true, enabled = focused && (recording || steps.size < QuickShortcut.MAX_STEPS)) {
            warning = ""
            recording = !wasRecording
        }
        if (steps.isNotEmpty()) {
            Action("撤回一步", compact = true, quiet = true) { steps = steps.dropLast(1); warning = "" }
        }
        Spacer(Modifier.weight(1f))
        if (original != null && !recording) Action("删除", compact = true, destructive = true) { deleting = true }
        Action("保存", compact = true, primary = true,
            enabled = focused && !recording && command.valid && !duplicate) { save(command) }
    }
    Text(when {
        duplicate -> "名称已存在，请换一个名称"
        warning.isNotEmpty() -> warning
        recording -> "仅录入此面板中的组合键，不会发送到远程电脑"
        else -> "最多 6 步。系统占用的快捷键可能无法录入。"
    }, style = labelStyle(15), color = if (duplicate || warning.isNotEmpty()) Warm else SecondaryInk)
}
