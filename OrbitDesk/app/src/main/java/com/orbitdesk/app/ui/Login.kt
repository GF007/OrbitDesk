package com.orbitdesk.app.ui

import android.content.ActivityNotFoundException
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbitdesk.app.R
import com.orbitdesk.app.domain.Computer
import com.orbitdesk.app.domain.DisplayPlan
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.SegmentControl
import com.pico.spatial.ui.design.SegmentControlDefaults
import com.pico.spatial.ui.design.SegmentItem
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
import com.pico.spatial.ui.platform.LocalSpatialContainerStateManager

private enum class Form { LOGIN, OPTIONS, DISPLAYS, REMOVE }

// PICO Connect 20.6.7 exposes its shared input as external keyboard/mouse devices.
// Observe device capabilities only. The system keeps ownership of focus and input routing.
@Composable
private fun hasSharedInput(): Boolean {
    val manager = LocalContext.current.getSystemService(InputManager::class.java) ?: return false
    fun detected() = manager.inputDeviceIds.any { id ->
        val device = manager.getInputDevice(id) ?: return@any false
        device.name == "PICOConnect" && device.isExternal && device.isEnabled &&
            device.supportsSource(InputDevice.SOURCE_KEYBOARD) && device.supportsSource(InputDevice.SOURCE_MOUSE)
    }
    var active by remember(manager) { mutableStateOf(detected()) }
    DisposableEffect(manager) {
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { active = detected() }
            override fun onInputDeviceChanged(deviceId: Int) { active = detected() }
            override fun onInputDeviceRemoved(deviceId: Int) { active = detected() }
        }
        manager.registerInputDeviceListener(listener, null)
        active = detected()
        onDispose { manager.unregisterInputDeviceListener(listener) }
    }
    return active
}

@Composable
internal fun Login(desk: DeskController) {
    val profile = desk.profile
    val context = LocalContext.current
    val picoConnect = remember(context) {
        context.packageManager.getLaunchIntentForPackage("com.picovr.picostreamassistant")
    }
    val sharedInput = picoConnect != null && hasSharedInput()
    var password by remember { mutableStateOf("") }
    var form by remember { mutableStateOf(Form.LOGIN) }

    var editing by remember { mutableStateOf(false) }
    var returnTo by remember { mutableStateOf(Form.OPTIONS) }
    val selected = desk.selected != null && desk.selected == profile.clean().id && !editing

    fun connect() {
        if (desk.connect(password)) password = ""
    }

    fun displays() {
        returnTo = form
        form = Form.DISPLAYS
    }

    fun select(item: Computer?) {
        editing = false
        password = ""
        form = Form.LOGIN
        desk.select(item)
    }
    fun edit(item: Computer) {
        if (item.host != profile.host || item.port != profile.port || item.user != profile.user) password = ""
        desk.edit(item)
    }

    val shelf: (@Composable () -> Unit)? =
        if (desk.profiles.isEmpty()) null else ({ History(desk, ::select) })
    Box(Modifier.fillMaxSize().onPreviewKeyEvent {
        val key = it.nativeKeyEvent
        if (key.keyCode == KeyEvent.KEYCODE_ESCAPE && form != Form.LOGIN) {
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
                form = when (form) {
                    Form.DISPLAYS -> returnTo
                    Form.REMOVE -> Form.OPTIONS
                    else -> Form.LOGIN
                }
                desk.edit(profile)
            }
            true
        } else false
    }) {
        ConnectionShell(history = shelf, screen = form to selected,
            localDesktop = if (form == Form.LOGIN && picoConnect != null) ({
                // Keep Windows on its local console. Pass no RDP identity, password or host.
                try {
                    context.startActivity(picoConnect)
                    password = ""
                } catch (_: ActivityNotFoundException) {
                    desk.connectUnavailable()
                } catch (_: SecurityException) {
                    desk.connectUnavailable()
                }
            }) else null,
            preview = if (form == Form.LOGIN) ({
                password = ""
                desk.preview()
            }) else null) {
            when (form) {
                Form.LOGIN -> {
                    PageHeading(if (selected) "继续连接" else "连接电脑",
                        if (sharedInput) "电脑键鼠已接入 · 同一台电脑请用互联桌面" else "Windows 远程桌面")
                    if (selected) {
                        Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp)).padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Badge(R.drawable.ic_computer, Brand, 48.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(if (profile.port == "3389") profile.host else profile.address,
                                    style = labelStyle(19, true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(profile.user, style = labelStyle(16), color = NoteInk, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            Action("编辑", quiet = true, compact = true) { editing = true }
                        }
                    } else {
                        Field(if (profile.port == "3389") "电脑地址" else "电脑地址  ·  端口 " + profile.port,
                            "主机名或 IP 地址", profile.host, R.drawable.ic_computer, next = true) {
                            edit(profile.copy(host = it))
                        }
                        Field("用户名", "Windows 用户名或邮箱", profile.user, R.drawable.ic_user, next = true) {
                            edit(profile.copy(user = it))
                        }
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        key(desk.selected, profile.id) {
                            Field("密码", if (desk.hasPassword) "已保存，可直接连接" else "Windows 账户密码",
                                password, R.drawable.ic_lock,
                                KeyboardType.Password, submit = ::connect) {
                                password = it
                                desk.edit(profile)
                            }
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Switch(checked = desk.rememberPassword, onCheckedChange = desk::keepPassword,
                                modifier = Modifier.semantics { contentDescription = "记住密码" })
                            Text("记住密码", style = labelStyle(16, true))
                            if (desk.notice.isEmpty()) {
                                val hint = when {
                                    !desk.rememberPassword -> "仅本次使用"
                                    desk.hasPassword && password.isEmpty() -> "已在本机加密保存"
                                    else -> "连接成功后在本机加密保存"
                                }
                                Spacer(Modifier.weight(1f))
                                Text(hint, color = NoteInk, style = labelStyle(15))
                            } else Box(Modifier.weight(1f)) { Notice(desk.notice) }
                        }
                    }
                    Action(if (sharedInput) "连接远程电脑" else "连接", Modifier.fillMaxWidth(), primary = true,
                        trailing = R.drawable.ic_arrow_right, onClick = ::connect)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        val size = profile.display
                        val sizeText = if (size.width * 9 == size.height * 16) size.height.toString() + "p"
                            else size.width.toString() + " × " + size.height
                        val kind = size.screenLabel
                        val scaleText = if (profile.desktopScale > 0) " · ${profile.desktopScale}%" else ""
                        Action("$kind · $sizeText$scaleText", Modifier.weight(1f, fill = false)
                            .semantics { contentDescription = "显示设置" },
                            compact = true, quiet = true, icon = R.drawable.ic_windows_overlapping, onClick = ::displays)
                        Action("连接选项", compact = true, quiet = true, icon = R.drawable.ic_sliders_horizontal) {
                            desk.edit(profile)
                            form = Form.OPTIONS
                        }
                    }
                }
                Form.OPTIONS -> {
                    PageHeading("连接选项", profile.host.ifBlank { null })
                    Field("端口", "3389", profile.port, R.drawable.ic_link, KeyboardType.Number) {
                        if (it.length <= 5 && it.all(Char::isDigit)) edit(profile.copy(port = it))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(profile.display.summary, Modifier.weight(1f), style = labelStyle(17, true))
                        Action("显示设置", compact = true, icon = R.drawable.ic_computer, onClick = ::displays)
                    }
                    Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(18.dp)).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("保存连接资料", style = labelStyle(17,true))
                            Text("连接成功后记住电脑和用户名", style = labelStyle(15), color = NoteInk)
                        }
                        Switch(checked = desk.rememberProfile, onCheckedChange = desk::keepProfile,
                            modifier = Modifier.semantics { contentDescription = "保存连接资料" })
                    }
                    Notice(desk.notice)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (desk.selected != null) Action("删除", destructive = true) { form = Form.REMOVE }
                        if (desk.rememberProfile && profile.host.isNotBlank() && profile.user.isNotBlank()) {
                            Action(if (desk.selected == null) "保存" else "更新") {
                                if (desk.save()) {
                                    editing = false
                                    form = Form.LOGIN
                                }
                            }
                        }
                        Action("完成", Modifier.weight(1f), primary = true) {
                            if (profile.port.toIntOrNull() in 1..65535) {
                                desk.edit(profile.copy(port = profile.port.toInt().toString()))
                                form = Form.LOGIN
                            } else desk.invalidPort()
                        }
                    }
                }
                Form.DISPLAYS -> DisplayOptions(profile) { result ->
                    if (result != null) edit(result)
                    form = returnTo
                }
                Form.REMOVE -> {
                    val saved = desk.profiles.firstOrNull { it.id == desk.selected }
                    PageHeading("删除这台电脑？", saved?.address, R.drawable.ic_delete, Risk)
                    Text("将移除本机保存的连接资料和密码。远程电脑上的账户和文件不受影响。", style = labelStyle(17), color = NoteInk)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Action("取消", Modifier.weight(1f)) { form = Form.OPTIONS }
                        Action("确认删除", Modifier.weight(1f), destructive = true) {
                            password = ""
                            editing = false
                            desk.remove()
                            form = Form.LOGIN
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DisplaySegments(labels: List<String>, selectedIndex: Int, select: (Int) -> Unit) {
    SegmentControl(modifier = Modifier.fillMaxWidth().height(54.dp),
        backgroundColor = Color(0x150B203C), cornerRadius = 18.dp) { // design-style: fixed-figma-color v0.6.1-preview Login.kt:262
        labels.forEachIndexed { index, title ->
            val active = selectedIndex == index
            SegmentItem(selected = active, onClick = { select(index) },
                title = { Text(title, style = labelStyle(17, active), color = if (active) Brand else NoteInk) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                colors = SegmentControlDefaults.colors(itemBackgroundColor = Color.Transparent,
                    itemContentColor = NoteInk, selectedItemContentColor = Brand, selectedItemBackgroundColor = Color.White))
        }
    }
}

@Composable
private fun DisplayOptions(profile: Computer, done: (Computer?) -> Unit) {
    val display = profile.display
    var scale by remember { mutableIntStateOf(profile.desktopScale) }
    var width by remember { mutableStateOf(display.width.toString()) }
    var height by remember { mutableStateOf(display.height.toString()) }
    var count by remember { mutableIntStateOf(display.screens) }
    val plan = DisplayPlan(width.toIntOrNull() ?: 0, height.toIntOrNull() ?: 0, count)
    PageHeading("显示设置", "接回已有会话时，尽量沿用原来的屏数和分辨率。")
    DisplaySegments(listOf("单屏", "双屏", "三屏"), count - 1) { count = it + 1 }
    val sizes = listOf(DisplayPlan.HD, DisplayPlan(), DisplayPlan(2560, 1440))
    DisplaySegments(sizes.map { "${it.height}p" }, sizes.indexOf(plan.copy(screens = 1))) {
        width = sizes[it].width.toString()
        height = sizes[it].height.toString()
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) {
            Field("每屏宽度", "1920", width, R.drawable.ic_computer, KeyboardType.Number) {
                if (it.length <= 4 && it.all(Char::isDigit)) width = it
            }
        }
        Box(Modifier.weight(1f)) {
            Field("每屏高度", "1080", height, R.drawable.ic_computer, KeyboardType.Number) {
                if (it.length <= 4 && it.all(Char::isDigit)) height = it
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(if (scale == 0) "缩放 · 由 Windows 决定" else "Windows 缩放 · $scale%",
            style = labelStyle(16, true))
        DisplaySegments(Computer.scales.map { if (it == 0) "自动" else "$it%" }, Computer.scales.indexOf(scale)) {
            scale = Computer.scales[it]
        }
    }
    if (!plan.valid) Notice(if (count == 3) "三屏建议每屏 1080p，总宽不超过 8192，像素不超过 4K。"
        else "每屏至少 640 × 480，宽度为偶数，总像素不超过 4K。")
    else Text(if (count > 1) "主屏在左，扩展屏向右并排。需远端支持多显示器。" else "调整空间窗大小不会改变远端分辨率。",
        style = labelStyle(15), color = NoteInk)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Action("取消", Modifier.weight(1f)) { done(null) }
        Action("应用", Modifier.weight(1f), primary = true, enabled = plan.valid) {
            done(profile.copy(display = plan, desktopScale = scale))
        }
    }
}

@Composable
private fun Notice(message: String) {
    if (message.isEmpty()) return
    val saved = message.startsWith("已保存")
    val tint = if (saved) Brand else Risk
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Glyph(if (saved) R.drawable.ic_check else R.drawable.ic_exclamation_circle, tint, 19.dp)
        Text(message, style = labelStyle(15), color = tint)
    }
}

@Composable
private fun Field(
    label: String, hint: String, value: String, icon: Int,
    type: KeyboardType = KeyboardType.Text, next: Boolean = false, submit: (() -> Unit)? = null,
    change: (String) -> Unit
) {
    val focus = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val password = type == KeyboardType.Password
    val canReveal = password && value.isNotEmpty() && LocalWindowInfo.current.isWindowFocused &&
        LocalSpatialContainerStateManager.current.isFocused.value
    var revealed by remember(canReveal) { mutableStateOf(false) }
    LaunchedEffect(focused) { if (!focused) revealed = false }
    val shape = RoundedCornerShape(16.dp)
    val fieldStyle = labelStyle(17).copy(lineHeight = 33.sp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, style = labelStyle(16, true))
        TextField(value = value, onValueChange = change, colors = orbitFieldColors(), textStyle = fieldStyle,
            interactionSource = interaction, cornerRadius = 16.dp,
            leadingContent = { Glyph(icon, if (focused) Brand else NoteInk, 23.dp) },
            trailingContent = if (!password) null else ({
                IconButton(onClick = { revealed = !revealed }, enabled = canReveal,
                    modifier = Modifier.size(46.dp).focusProperties { canFocus = false }
                        .semantics { contentDescription = if (revealed) "隐藏密码" else "显示密码" },
                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Transparent,
                        contentColor = NoteInk)) {
                    Glyph(if (revealed) R.drawable.ic_eye_pupil_ring_slash else R.drawable.ic_eye_pupil_ring,
                        if (revealed) Brand else NoteInk.copy(alpha = if (canReveal) 1f else .45f), 22.dp)
                }
            }),
            placeholder = { Text(hint, color = NoteInk, style = fieldStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.fillMaxWidth().height(56.dp)
                .border(if (focused) 2.dp else 1.dp, if (focused) Brand else Rule, shape)
                .semantics { contentDescription = label },
            keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false,
                imeAction = if (next) ImeAction.Next else ImeAction.Done),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) },
                onDone = { if (submit != null) submit() else focus.clearFocus() }),
            visualTransformation = if (password && !revealed) PasswordVisualTransformation()
                else VisualTransformation.None, singleLine = true)
    }
}
