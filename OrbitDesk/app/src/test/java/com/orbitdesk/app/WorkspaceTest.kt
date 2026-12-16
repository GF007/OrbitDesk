package com.orbitdesk.app

import com.orbitdesk.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class WorkspaceTest {
    private val dual = DisplayPlan(1920, 1080, 2)

    @Test fun tripleRequiresThreeDistinctEqualRectanglesAndOnePrimary() {
        val a = intArrayOf(0, 0, 1920, 1080, 1)
        val b = intArrayOf(1920, 0, 1920, 1080, 0)
        val c = intArrayOf(3840, 0, 1920, 1080, 0)
        val plan = DisplayPlan(screens = 3)
        for (order in listOf(a+b+c, c+a+b, b+c+a)) assertEquals(plan, DisplayPlan.fromServer(order))
        for (bad in listOf(a+b+b, a+c+c, a+b+c+c, a+b+c.clone().apply { this[4] = 1 },
            a+b+c.clone().apply { this[2] = 1280 }, a+b+c.clone().apply { this[0]++ },
            a+b+c.clone().apply { this[1]++ }, a+b+c.clone().apply { this[0] = -1920 })) {
            assertNull(DisplayPlan.fromServer(bad))
        }
        assertEquals(1, DisplayPlan.fromServer(intArrayOf(0,0,5760,1080,1))!!.screens)
        assertFalse(DisplayPlan(2560,1440,3).valid)
        assertFalse(DisplayPlan(3000,720,3).valid)
        val saved = Workspace(plan, center = Pixel(4620, 420), main = WindowSize(2400, 560))
        assertEquals(saved, Workspace.decode(saved.encode()))
        assertNull(Workspace.decode(saved.copy(separate = true).encode()))
    }

    @Test fun tripleSpansBothSeamsAndMapsTheLastPixel() {
        val viewport = Viewport(5760,1080,2400f,496f)
        for (x in listOf(0,1919,1920,3839,3840,5759)) {
            val p = viewport.position(viewport.left + (x + .5f) * viewport.scale,248f,true)
            assertEquals(x,p!!.left)
        }
    }

    @Test fun onlyAcceptAnExplicitVerifiedMonitorPair() {
        val a = intArrayOf(0, 0, 1920, 1080, 1)
        val b = intArrayOf(1920, 0, 1920, 1080, 0)
        assertEquals(dual, DisplayPlan.fromServer(a + b))
        assertEquals(dual, DisplayPlan.fromServer(b + a))
        assertEquals(DisplayPlan(), DisplayPlan.fromServer(a))
        assertEquals(1, DisplayPlan.fromServer(intArrayOf(0, 0, 3840, 1080, 1))!!.screens)
        for (bad in listOf(a + a, b + b, a + b + b, a + 1,
            a + intArrayOf(1921, 0, 1920, 1080, 0), a + intArrayOf(1920, 0, 1920, 720, 0)))
            assertNull(DisplayPlan.fromServer(bad))
    }

    @Test fun savedLayoutsAreVersionedAndDoNotContainSessionData() {
        for (saved in listOf(Workspace(dual, true), Workspace(dual, center = Pixel(3624, 180)),
            Workspace(dual, true, main = WindowSize(1330, 764), side = WindowSize(960, 604)),
            Workspace(DisplayPlan.HD), Workspace(DisplayPlan(2560, 1440)))) {
            assertEquals(saved, Workspace.decode(saved.encode()))
            assertTrue(saved.encode().matches(Regex("[-,0-9]+")))
        }
        for (bad in listOf(null, "", "1,1920,1080", "4,1920,1080,1,0,-1,-1", "1,1920,1080,1,1,-1,-1",
            "1,1920,1080,1,0,1920,0", "1,1920,1080,2,1,30,10", "1,1920,1080,1,0,-1,14",
            "1,2147483647,1080,2,0,-1,-1", "1,3840,2160,2,0,-1,-1"))
            assertNull(Workspace.decode(bad))
    }

    @Test fun pixelBudgetChecksAllScreensBeforeAllocation() {
        assertTrue(DisplayPlan(2560, 1440, 2).valid)
        assertTrue(DisplayPlan(3840, 2160).valid)
        assertFalse(DisplayPlan(3840, 2160, 2).valid)
        assertFalse(DisplayPlan(1279, 720).valid)
        assertTrue(DisplayPlan(1920, 1080, 3).valid)
        assertFalse(DisplayPlan(1920, 1080, 4).valid)
        assertFalse(DisplayPlan(2560, 1440, 3).valid)
    }

    @Test fun aSingleDragRemainsDownAcrossTheSeamInEitherDirection() {
        val view = Viewport(3840, 1080, 1920f, 1080f)
        val events = mutableListOf<Pair<Int, Int>>()
        val sink = object : InputTarget {
            override fun pointer(flags: Int, horizontal: Int, vertical: Int) {
                events.add(flags to horizontal)
            }
            override fun key(scanCode: Int, down: Boolean) = Unit
            override fun unicode(unit: Int, down: Boolean) = Unit
        }
        val input = RemoteInput(sink)
        for (route in listOf(listOf(100, 1919, 1920, 3839), listOf(3839, 1920, 1919, 100))) {
            events.clear()
            val points = route.map { view.position((it + .5f) * .5f, 540f, true)!! }
            input.press(RemoteInput.LEFT, points.first())
            points.drop(1).forEach { input.track(it) }
            input.release(RemoteInput.LEFT)
            assertEquals(route + route.last(), events.map { it.second })
            assertEquals(listOf(0x9000, 0x800, 0x800, 0x800, 0x1000), events.map { it.first })
            assertFalse(input.dragging)
        }
    }

    @Test fun rightHandSurfaceAndLensUseGlobalCoordinates() {
        for (panel in listOf(1120f to 656f, 1680f to 750f, 900f to 900f)) {
            val view = Viewport(1920, 1080, panel.first, panel.second, firstColumn = 1920)
            assertEquals(Pixel(2880, 540), view.mapCenter(.5f, .5f))
            assertNull(view.position(view.visibleLeft - 1, panel.second / 2, false))
            for (x in listOf(1920, 2879, 3839)) {
                val point = view.position(view.left + (x + .5f) * view.scale, view.top + .5f * view.scale, false)!!
                assertEquals(Pixel(x, 0), point)
                val lens = PrecisionLens(view, point, 1f)
                assertTrue(lens.sourceLeft >= 1920f)
                assertTrue(lens.sourceLeft + lens.span <= 3840.01f)
                assertEquals(point, lens.position(lens.left + (x + .5f - lens.sourceLeft) * lens.zoom,
                    lens.top + .5f * lens.zoom))
            }
        }
    }

    @Test fun delayedOldWindowCleanupDoesNotReleaseNewOwner() {
        val left = Any()
        val right = Any()
        var releases = 0
        val owner = InputOwner { releases++ }
        owner.take(left)
        owner.take(left)
        assertEquals(0, releases)
        owner.take(right)
        owner.drop(left)
        assertTrue(owner.owns(right))
        assertEquals(1, releases)
        owner.drop(right)
        owner.clear()
        assertEquals(2, releases)
    }

    @Test fun workspaceCommandsArePairedAndNeverLeaveAModifierDown() {
        val output = mutableListOf<Int>()
        val input = RemoteInput(object : InputTarget {
            override fun pointer(flags: Int, horizontal: Int, vertical: Int) = error("pointer")
            override fun unicode(unit: Int, down: Boolean) = error("text")
            override fun key(scanCode: Int, down: Boolean) { output += if (down) scanCode else -scanCode }
        })
        val expected = listOf(listOf(347,15), listOf(347,29,32), listOf(347,29,331), listOf(347,29,333))
        DesktopAction.entries.forEachIndexed { index, action ->
            output.clear()
            input.shortcut(*action.codes)
            input.releaseAll()
            val down = expected[index]
            assertEquals(down + down.reversed().map { -it }, output)
        }
    }
}
