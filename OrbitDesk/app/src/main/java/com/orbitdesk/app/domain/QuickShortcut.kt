package com.orbitdesk.app.domain

import android.view.KeyEvent
import com.orbitdesk.app.platform.scan

private const val CTRL = KeyEvent.META_CTRL_ON
private const val SHIFT = KeyEvent.META_SHIFT_ON
private const val ALT = KeyEvent.META_ALT_ON
private const val WIN = KeyEvent.META_META_ON
private const val MODIFIERS = CTRL or SHIFT or ALT or WIN

/** A named command stores shortcuts only. Never record ordinary typing or raw key events. */
internal data class KeyChord(val key: Int, val modifiers: Int) {
    private val standalone get() = key in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 ||
        key in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT ||
        key == KeyEvent.KEYCODE_MOVE_HOME || key == KeyEvent.KEYCODE_MOVE_END ||
        key == KeyEvent.KEYCODE_PAGE_UP || key == KeyEvent.KEYCODE_PAGE_DOWN ||
        key == KeyEvent.KEYCODE_TAB || key == KeyEvent.KEYCODE_ENTER ||
        key == KeyEvent.KEYCODE_FORWARD_DEL || key == KeyEvent.KEYCODE_DEL ||
        key == KeyEvent.KEYCODE_ESCAPE || key == KeyEvent.KEYCODE_INSERT

    val valid get() = scan(key) != 0 && !isModifier(key) && modifiers and MODIFIERS == modifiers &&
        (standalone || modifiers and (CTRL or ALT or WIN) != 0)

    val label get() = buildList {
        if (modifiers and CTRL != 0) add("Ctrl")
        if (modifiers and SHIFT != 0) add("Shift")
        if (modifiers and ALT != 0) add("Alt")
        if (modifiers and WIN != 0) add("Win")
        add(KeyEvent.keyCodeToString(key).removePrefix("KEYCODE_").removePrefix("DPAD_"))
    }.joinToString("+")

    fun send(input: RemoteInput) {
        if (!valid) return
        val codes = buildList {
            if (modifiers and CTRL != 0) add(0x1d)
            if (modifiers and SHIFT != 0) add(0x2a)
            if (modifiers and ALT != 0) add(0x38)
            if (modifiers and WIN != 0) add(0x15b)
            add(scan(key))
        }
        input.shortcut(*codes.toIntArray())
    }

    companion object {
        fun isModifier(code: Int) = when (code) {
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT, KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> true
            else -> false
        }

        fun fromEvent(event: KeyEvent) = KeyChord(event.keyCode, event.metaState and MODIFIERS)
    }
}

internal data class QuickShortcut(val name: String, val steps: List<KeyChord>) {
    val valid get() = name.isNotBlank() && name.length <= 12 && name.none(Char::isISOControl) &&
        steps.size in 1..MAX_STEPS && steps.all { it.valid }
    val label get() = steps.joinToString(" → ") { it.label }

    fun encode(): String {
        require(valid)
        return steps.joinToString(",") { "${it.key}:${it.modifiers}" } + "|" + name
    }

    companion object {
        const val MAX_STEPS = 6
        const val MAX_ITEMS = 6
        val defaults = listOf(
            QuickShortcut("复制", listOf(KeyChord(KeyEvent.KEYCODE_C, CTRL))),
            QuickShortcut("粘贴", listOf(KeyChord(KeyEvent.KEYCODE_V, CTRL))),
            QuickShortcut("撤销", listOf(KeyChord(KeyEvent.KEYCODE_Z, CTRL)))
        )

        fun decode(value: String): QuickShortcut? {
            if (value.length > 128 || '|' !in value) return null
            val steps = value.substringBefore('|').split(',').map {
                if (':' !in it) return null
                KeyChord(it.substringBefore(':').toIntOrNull() ?: return null,
                    it.substringAfter(':').toIntOrNull() ?: return null)
            }
            return QuickShortcut(value.substringAfter('|'), steps).takeIf { it.valid }
        }
    }
}
