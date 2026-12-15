package com.orbitdesk.app.platform

import android.view.KeyEvent
import com.orbitdesk.app.domain.RemoteInput

private val letters = intArrayOf(
    0x1e, 0x30, 0x2e, 0x20, 0x12, 0x21, 0x22, 0x23, 0x17, 0x24, 0x25, 0x26, 0x32,
    0x31, 0x18, 0x19, 0x10, 0x13, 0x1f, 0x14, 0x16, 0x2f, 0x11, 0x2d, 0x15, 0x2c
)

private val numpad = intArrayOf(
    0x52, 0x4f, 0x50, 0x51, 0x4b, 0x4c, 0x4d, 0x47, 0x48, 0x49
)

internal fun scan(code: Int): Int = when (code) {
    in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> letters[code - KeyEvent.KEYCODE_A]
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 ->
        if (code == KeyEvent.KEYCODE_0) 0x0b else code - KeyEvent.KEYCODE_1 + 2
    in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F10 -> code - KeyEvent.KEYCODE_F1 + 0x3b
    KeyEvent.KEYCODE_F11 -> 0x57
    KeyEvent.KEYCODE_F12 -> 0x58
    KeyEvent.KEYCODE_ESCAPE -> 1
    KeyEvent.KEYCODE_MINUS -> 0x0c
    KeyEvent.KEYCODE_EQUALS -> 0x0d
    KeyEvent.KEYCODE_DEL -> 0x0e
    KeyEvent.KEYCODE_TAB -> 0x0f
    KeyEvent.KEYCODE_LEFT_BRACKET -> 0x1a
    KeyEvent.KEYCODE_RIGHT_BRACKET -> 0x1b
    KeyEvent.KEYCODE_ENTER -> 0x1c
    KeyEvent.KEYCODE_CTRL_LEFT -> 0x1d
    KeyEvent.KEYCODE_SEMICOLON -> 0x27
    KeyEvent.KEYCODE_APOSTROPHE -> 0x28
    KeyEvent.KEYCODE_GRAVE -> 0x29
    KeyEvent.KEYCODE_SHIFT_LEFT -> 0x2a
    KeyEvent.KEYCODE_BACKSLASH -> 0x2b
    KeyEvent.KEYCODE_COMMA -> 0x33
    KeyEvent.KEYCODE_PERIOD -> 0x34
    KeyEvent.KEYCODE_SLASH -> 0x35
    KeyEvent.KEYCODE_SHIFT_RIGHT -> 0x36
    KeyEvent.KEYCODE_ALT_LEFT -> 0x38
    KeyEvent.KEYCODE_SPACE -> 0x39
    KeyEvent.KEYCODE_CAPS_LOCK -> 0x3a
    KeyEvent.KEYCODE_SCROLL_LOCK -> 0x46
    KeyEvent.KEYCODE_NUM_LOCK -> 0x45
    KeyEvent.KEYCODE_STAR -> 0x37
    KeyEvent.KEYCODE_POUND -> 0x04
    KeyEvent.KEYCODE_AT -> 0x03
    KeyEvent.KEYCODE_PLUS -> 0x0d
    KeyEvent.KEYCODE_CLEAR -> 0x4c
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 ->
        numpad[code - KeyEvent.KEYCODE_NUMPAD_0]
    KeyEvent.KEYCODE_NUMPAD_DIVIDE -> 0x135
    KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> 0x37
    KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> 0x4a
    KeyEvent.KEYCODE_NUMPAD_ADD -> 0x4e
    KeyEvent.KEYCODE_NUMPAD_DOT, KeyEvent.KEYCODE_NUMPAD_COMMA -> 0x53
    KeyEvent.KEYCODE_NUMPAD_ENTER -> 0x11c
    KeyEvent.KEYCODE_CTRL_RIGHT -> 0x11d
    KeyEvent.KEYCODE_ALT_RIGHT -> 0x138
    KeyEvent.KEYCODE_MOVE_HOME -> 0x147
    KeyEvent.KEYCODE_DPAD_UP -> 0x148
    KeyEvent.KEYCODE_PAGE_UP -> 0x149
    KeyEvent.KEYCODE_DPAD_LEFT -> 0x14b
    KeyEvent.KEYCODE_DPAD_RIGHT -> 0x14d
    KeyEvent.KEYCODE_MOVE_END -> 0x14f
    KeyEvent.KEYCODE_DPAD_DOWN -> 0x150
    KeyEvent.KEYCODE_PAGE_DOWN -> 0x151
    KeyEvent.KEYCODE_INSERT -> 0x152
    KeyEvent.KEYCODE_FORWARD_DEL -> 0x153
    KeyEvent.KEYCODE_META_LEFT -> 0x15b
    KeyEvent.KEYCODE_META_RIGHT -> 0x15c
    else -> 0
}

fun RemoteInput.handle(event: KeyEvent): Boolean {
    val down = when (event.action) {
        KeyEvent.ACTION_DOWN -> true
        KeyEvent.ACTION_UP -> false
        else -> return false
    }
    val code = scan(event.keyCode)
    if (code == 0) return false
    key(code, down)
    return true
}
