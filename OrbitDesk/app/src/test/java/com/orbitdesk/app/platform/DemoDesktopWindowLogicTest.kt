package com.orbitdesk.app.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoDesktopWindowLogicTest {
    private val normal = DemoWindowFrame(490f, 208f, 940f, 570f)

    @Test
    fun snapAndRestoreKeepTheNormalWindowFrame() {
        val snapped = DemoDesktopWindowLogic.apply(
            DemoWindowAction.SNAP_LEFT, normal, null, screenCount = 3
        )

        assertEquals(DemoWindowFrame(40f, 100f, 920f, 868f), snapped.frame)
        assertEquals(normal, snapped.restoreFrame)

        val restored = DemoDesktopWindowLogic.apply(
            DemoWindowAction.RESTORE, snapped.frame, snapped.restoreFrame, screenCount = 3
        )
        assertEquals(normal, restored.frame)
        assertNull(restored.restoreFrame)
        assertTrue(restored.changed)
    }

    @Test
    fun maximizeUsesTheActiveScreenAndCanRestore() {
        val rightScreen = normal.copy(left = 1920f + 490f)
        val maximized = DemoDesktopWindowLogic.apply(
            DemoWindowAction.MAXIMIZE, rightScreen, null, screenCount = 3
        )

        assertEquals(DemoWindowFrame(1960f, 100f, 1840f, 868f), maximized.frame)
        assertEquals(rightScreen, maximized.restoreFrame)
    }

    @Test
    fun shiftMovesAWindowAcrossTheMiddleAndRightScreens() {
        val middle = normal.copy(left = 1920f + 490f)
        val movedRight = DemoDesktopWindowLogic.apply(
            DemoWindowAction.MOVE_RIGHT, middle, null, screenCount = 3
        )
        assertEquals(1920f * 2f + 490f, movedRight.frame.left, 0f)

        val movedLeft = DemoDesktopWindowLogic.apply(
            DemoWindowAction.MOVE_LEFT, movedRight.frame, null, screenCount = 3
        )
        assertEquals(middle, movedLeft.frame)
    }

    @Test
    fun shiftStopsAtTheThreeScreenEdges() {
        val left = DemoDesktopWindowLogic.apply(
            DemoWindowAction.MOVE_LEFT, normal, null, screenCount = 3
        )
        assertFalse(left.changed)
        assertEquals(normal, left.frame)

        val right = normal.copy(left = 1920f * 2f + 490f)
        val edge = DemoDesktopWindowLogic.apply(
            DemoWindowAction.MOVE_RIGHT, right, null, screenCount = 3
        )
        assertFalse(edge.changed)
        assertEquals(right, edge.frame)
    }
}
