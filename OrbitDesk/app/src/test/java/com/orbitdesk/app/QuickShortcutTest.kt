package com.orbitdesk.app

import android.view.KeyEvent
import com.orbitdesk.app.domain.InputTarget
import com.orbitdesk.app.domain.KeyChord
import com.orbitdesk.app.domain.QuickShortcut
import com.orbitdesk.app.domain.RemoteInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickShortcutTest {
    private class Target : InputTarget {
        val keys = mutableListOf<Pair<Int, Boolean>>()

        override fun pointer(flags: Int, horizontal: Int, vertical: Int) = Unit

        override fun key(scanCode: Int, down: Boolean) {
            keys += scanCode to down
        }

        override fun unicode(unit: Int, down: Boolean) = Unit
    }

    @Test
    fun ordinaryLettersAndDigitsAreNotShortcutChords() {
        val chords = listOf(
            KeyChord(KeyEvent.KEYCODE_A, 0),
            KeyChord(KeyEvent.KEYCODE_7, 0),
            KeyChord(KeyEvent.KEYCODE_A, KeyEvent.META_SHIFT_ON),
            KeyChord(KeyEvent.KEYCODE_7, KeyEvent.META_SHIFT_ON)
        )

        chords.forEach { chord ->
            assertFalse(chord.valid)
            assertFalse(QuickShortcut("字", listOf(chord)).valid)
        }
    }

    @Test
    fun commonShortcutChordsAreValid() {
        val chords = listOf(
            KeyChord(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON),
            KeyChord(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_META_ON),
            KeyChord(KeyEvent.KEYCODE_TAB, KeyEvent.META_ALT_ON),
            KeyChord(KeyEvent.KEYCODE_F5, 0)
        )

        chords.forEach { assertTrue(it.valid) }
        assertTrue(QuickShortcut("常用", chords).valid)
    }

    @Test
    fun unknownKeysModifierKeysAndUnsupportedMasksAreRejected() {
        listOf(KeyEvent.KEYCODE_UNKNOWN, 999).forEach { key ->
            assertFalse(KeyChord(key, KeyEvent.META_CTRL_ON).valid)
        }
        listOf(
            KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_ALT_LEFT,
            KeyEvent.KEYCODE_META_LEFT
        ).forEach { key ->
            assertFalse(KeyChord(key, 0).valid)
        }
        assertFalse(KeyChord(KeyEvent.KEYCODE_C, KeyEvent.META_CAPS_LOCK_ON).valid)
        assertFalse(
            KeyChord(
                KeyEvent.KEYCODE_C,
                KeyEvent.META_CTRL_ON or KeyEvent.META_CAPS_LOCK_ON
            ).valid
        )
    }

    @Test
    fun ctrlShiftSendsExpectedScansAndReleasesInReverse() {
        val target = Target()
        val chord = KeyChord(
            KeyEvent.KEYCODE_S,
            KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
        )

        assertTrue(chord.valid)
        chord.send(RemoteInput(target))

        assertEquals(
            listOf(
                29 to true,
                42 to true,
                31 to true,
                31 to false,
                42 to false,
                29 to false
            ),
            target.keys
        )
    }

    @Test
    fun shortcutNameAndStepCountHaveInclusiveBounds() {
        val step = KeyChord(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON)

        assertFalse(QuickShortcut("", listOf(step)).valid)
        assertTrue(QuickShortcut("abcdefghijkl", listOf(step)).valid)
        assertFalse(QuickShortcut("abcdefghijklm", listOf(step)).valid)
        assertFalse(QuickShortcut("空步骤", emptyList()).valid)
        assertTrue(QuickShortcut("六步", List(6) { step }).valid)
        assertFalse(QuickShortcut("七步", List(7) { step }).valid)
    }

    @Test
    fun chinesePunctuationNameAndMultipleStepsRoundTrip() {
        val shortcut = QuickShortcut(
            "切换：左/右？",
            listOf(
                KeyChord(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON),
                KeyChord(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_META_ON),
                KeyChord(KeyEvent.KEYCODE_F5, 0)
            )
        )

        assertTrue(shortcut.valid)
        assertEquals(shortcut, QuickShortcut.decode(shortcut.encode()))
    }

    @Test
    fun malformedEncodingsAreRejected() {
        listOf("", " ", "not-a-shortcut", "\u0000").forEach { value ->
            assertNull(QuickShortcut.decode(value))
        }
    }
}
