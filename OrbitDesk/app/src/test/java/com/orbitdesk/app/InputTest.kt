package com.orbitdesk.app

import android.view.KeyEvent
import com.orbitdesk.app.domain.InputTarget
import com.orbitdesk.app.domain.Pixel
import com.orbitdesk.app.domain.RemoteInput
import com.orbitdesk.app.platform.scan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputTest {
    private class Target : InputTarget {
        val pointers = mutableListOf<List<Int>>()
        val keys = mutableListOf<Pair<Int, Boolean>>()
        val unicodeEvents = mutableListOf<Pair<Int, Boolean>>()

        override fun pointer(flags: Int, horizontal: Int, vertical: Int) {
            pointers += listOf(flags, horizontal, vertical)
        }

        override fun key(scanCode: Int, down: Boolean) {
            keys += scanCode to down
        }

        override fun unicode(unit: Int, down: Boolean) {
            unicodeEvents += unit to down
        }
    }

    @Test fun wheelPreferenceChangesOnlyVerticalAndDropsPartialOldTicks() {
        val target = Target()
        val input = RemoteInput(target)
        val point = Pixel(16, 48)
        input.scroll(.5f, .75f, point)
        input.reverseWheel = true
        input.scroll(.5f, .5f, point)
        assertEquals(listOf(RemoteInput.MOVE, 0x478), target.pointers.map { it.first() })
        input.scroll(0f, .5f, point)
        input.scroll(0f, -1f, point)
        assertEquals(listOf(0x278, 0x388), target.pointers.takeLast(2).map { it.first() })
        input.reverseWheel = false
        input.scroll(0f, -1f, point)
        assertEquals(0x278, target.pointers.last().first())
        assertFalse(input.dragging)
    }

    @Test
    fun fractionalScrollAccumulatesPerAxisAndUsesHorizontalFlag() {
        val target = Target()
        val input = RemoteInput(target)
        val point = Pixel(10, 20)

        repeat(4) { input.scroll(0.25f, 0.25f, point) }

        val positive = RemoteInput.WHEEL_DELTA
        val negative = RemoteInput.WHEEL_NEGATIVE_ROTATION
        assertEquals(
            listOf(
                listOf(RemoteInput.HWHEEL or positive, point.left, point.top),
                listOf(RemoteInput.WHEEL or negative, point.left, point.top)
            ),
            target.pointers.filter { it[0] and (RemoteInput.WHEEL or RemoteInput.HWHEEL) != 0 }
        )
    }

    @Test
    fun hugeScrollIsBoundedPerAxis() {
        val target = Target()
        val input = RemoteInput(target)

        input.scroll(Float.MAX_VALUE, Float.MAX_VALUE, Pixel(1, 2))

        val wheels = target.pointers.filter { it[0] and (RemoteInput.WHEEL or RemoteInput.HWHEEL) != 0 }
        assertEquals(RemoteInput.MAX_WHEEL_STEPS * 2, wheels.size)
        assertEquals(RemoteInput.MAX_WHEEL_STEPS, wheels.count { it[0] and RemoteInput.HWHEEL != 0 })
        assertEquals(RemoteInput.MAX_WHEEL_STEPS, wheels.count { it[0] and RemoteInput.WHEEL != 0 })
    }

    @Test
    fun legacyScrollKeepsOneNotchEncoding() {
        val target = Target()
        val input = RemoteInput(target)
        val point = Pixel(11, 12)

        input.scroll(-0.1f, point)
        input.scroll(3f, point)

        assertEquals(RemoteInput.WHEEL or RemoteInput.WHEEL_DELTA, target.pointers[1][0])
        assertEquals(RemoteInput.WHEEL or RemoteInput.WHEEL_NEGATIVE_ROTATION, target.pointers[3][0])
    }

    @Test
    fun focusLossReleasesEachButtonAndKeyOnceAndClearsScrollResidual() {
        val target = Target()
        val input = RemoteInput(target)
        val point = Pixel(25, 26)

        input.key(0x1e, true)
        input.key(0x1e, true)
        input.press(RemoteInput.LEFT, point)
        input.press(RemoteInput.RIGHT, point)
        input.release(RemoteInput.LEFT, point)
        input.scroll(0.5f, 0.5f, point)
        input.releaseAll()
        input.releaseAll()

        assertEquals(listOf(0x1e to true, 0x1e to true, 0x1e to false), target.keys)
        assertEquals(
            listOf(RemoteInput.LEFT, RemoteInput.RIGHT),
            target.pointers.filter { it[0] == RemoteInput.LEFT || it[0] == RemoteInput.RIGHT }
                .map { it[0] }
        )
        assertFalse(input.dragging)

        input.scroll(0.5f, 0.5f, point)
        assertTrue(target.pointers.none { it[0] and (RemoteInput.WHEEL or RemoteInput.HWHEEL) != 0 })
    }

    @Test
    fun keyboardMapsNumpadSymbolsFunctionsAndSideModifiers() {
        val target = Target()
        val input = RemoteInput(target)
        val mappings = linkedMapOf(
            KeyEvent.KEYCODE_NUMPAD_0 to 0x52,
            KeyEvent.KEYCODE_NUMPAD_5 to 0x4c,
            KeyEvent.KEYCODE_NUMPAD_9 to 0x49,
            KeyEvent.KEYCODE_NUMPAD_DIVIDE to 0x135,
            KeyEvent.KEYCODE_NUMPAD_ADD to 0x4e,
            KeyEvent.KEYCODE_NUMPAD_DOT to 0x53,
            KeyEvent.KEYCODE_NUMPAD_ENTER to 0x11c,
            KeyEvent.KEYCODE_NUM_LOCK to 0x45,
            KeyEvent.KEYCODE_SCROLL_LOCK to 0x46,
            KeyEvent.KEYCODE_F12 to 0x58,
            KeyEvent.KEYCODE_AT to 0x03,
            KeyEvent.KEYCODE_PLUS to 0x0d,
            KeyEvent.KEYCODE_CTRL_RIGHT to 0x11d,
            KeyEvent.KEYCODE_ALT_RIGHT to 0x138,
            KeyEvent.KEYCODE_META_LEFT to 0x15b,
            KeyEvent.KEYCODE_META_RIGHT to 0x15c
        )

        mappings.forEach { (keyCode, scanCode) ->
            assertEquals(scanCode, scan(keyCode))
            input.key(scanCode, true)
            input.key(scanCode, false)
        }

        assertEquals(
            mappings.values.flatMap { listOf(it to true, it to false) },
            target.keys
        )
    }

    @Test
    fun repeatedDownIsForwardedAndUnmatchedUpIsIgnored() {
        val target = Target()
        val input = RemoteInput(target)

        input.key(0x1e, true)
        input.key(0x1e, true)
        input.key(0x1e, false)
        input.key(0x1e, false)

        assertEquals(listOf(0x1e to true, 0x1e to true, 0x1e to false), target.keys)
    }

    @Test
    fun systemKeysAreNotForwarded() {
        val target = Target()
        val input = RemoteInput(target)
        val systemKeys = listOf(
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_SYSRQ,
            KeyEvent.KEYCODE_BREAK
        )

        systemKeys.forEach { keyCode ->
            assertEquals(0, scan(keyCode))
        }

        assertTrue(target.keys.isEmpty())
    }
}
