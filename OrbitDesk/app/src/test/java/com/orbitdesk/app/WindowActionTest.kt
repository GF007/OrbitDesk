package com.orbitdesk.app

import com.orbitdesk.app.domain.InputTarget
import com.orbitdesk.app.domain.RemoteInput
import com.orbitdesk.app.domain.WindowAction
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WindowActionTest {
    private class Target : InputTarget {
        val keys = mutableListOf<Pair<Int, Boolean>>()

        override fun pointer(flags: Int, horizontal: Int, vertical: Int) = Unit
        override fun key(scanCode: Int, down: Boolean) {
            keys += scanCode to down
        }
        override fun unicode(unit: Int, down: Boolean) = Unit
    }

    @Test
    fun actionsExposeLabelsAndSourceScanCodes() {
        val expected = listOf(
            WindowAction.LEFT to ("左半屏" to intArrayOf(0x15b, 0x14b)),
            WindowAction.RIGHT to ("右半屏" to intArrayOf(0x15b, 0x14d)),
            WindowAction.MAXIMIZE to ("最大化" to intArrayOf(0x15b, 0x148)),
            WindowAction.RESTORE to ("还原/最小化" to intArrayOf(0x15b, 0x150)),
            WindowAction.PREVIOUS_SCREEN to ("移到左屏" to intArrayOf(0x15b, 0x2a, 0x14b)),
            WindowAction.NEXT_SCREEN to ("移到右屏" to intArrayOf(0x15b, 0x2a, 0x14d)),
            WindowAction.SWITCH to ("切换窗口" to intArrayOf(0x38, 0x0f)),
            WindowAction.SNAP_LAYOUTS to ("贴靠布局" to intArrayOf(0x15b, 0x2c))
        )

        expected.forEach { (action, labelAndCodes) ->
            assertEquals(labelAndCodes.first, action.label)
            assertArrayEquals(labelAndCodes.second, action.codes)
        }
    }

    @Test
    fun shortcutPressesInOrderAndReleasesInReverseOrder() {
        WindowAction.entries.forEach { action ->
            val target = Target()
            RemoteInput(target).shortcut(*action.codes)

            val expected = action.codes.map { it to true } +
                action.codes.reversed().map { it to false }
            assertEquals(action.name, expected, target.keys)
        }
    }

    @Test
    fun shortcutKeepsHeldWindowModifierUntilReleaseAll() {
        val target = Target()
        val input = RemoteInput(target)

        input.key(0x15b, true)
        input.shortcut(*WindowAction.PREVIOUS_SCREEN.codes)

        assertEquals(
            listOf(0x15b to true, 0x2a to true, 0x14b to true,
                0x14b to false, 0x2a to false),
            target.keys
        )

        input.releaseAll()
        input.releaseAll()
        assertEquals(0x15b to false, target.keys.last())
    }
}
