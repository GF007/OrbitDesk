package com.orbitdesk.app

import com.orbitdesk.app.domain.InputTarget
import com.orbitdesk.app.domain.Pixel
import com.orbitdesk.app.domain.PrecisionLens
import com.orbitdesk.app.domain.RemoteInput
import com.orbitdesk.app.domain.Viewport
import org.junit.Assert.*
import org.junit.Test

class OfficeTest {
    private val events = mutableListOf<Triple<Int, Int, Int>>()
    private val input = RemoteInput(object : InputTarget {
        override fun pointer(flags: Int, horizontal: Int, vertical: Int) {
            events.add(Triple(flags, horizontal, vertical))
        }

        override fun key(scanCode: Int, down: Boolean) = fail()
        override fun unicode(unit: Int, down: Boolean) = fail()
    })

    @Test fun readingTracksEveryCornerAndInteriorOnResize() {
        for ((pixels, rows) in listOf(1920 to 1080, 1280 to 720, 1440 to 900)) {
            for ((width, height) in listOf(1120f to 656f, 904f to 496f, 2300f to 500f, 950f to 1320f)) {
                val fit = Viewport(pixels, rows, width, height)
                for (target in listOf(Pixel(0, 0), Pixel(pixels - 1, 0), Pixel(0, rows - 1),
                    Pixel(pixels - 1, rows - 1), Pixel(453, 389))) {
                    val view = Viewport(pixels, rows, width, height, target)
                    assertEquals(fit.scale * 2f, view.scale, .0001f)
                    val horizontal = view.left + (target.left + .5f) * view.scale
                    val vertical = view.top + (target.top + .5f) * view.scale
                    assertTrue(horizontal in 0f..width && vertical in 0f..height)
                    assertEquals(target, view.position(horizontal, vertical, false))
                    val lens = PrecisionLens(view, target, 1f)
                    assertTrue(lens.left >= 0 && lens.left + lens.side <= width)
                    assertTrue(lens.top >= 0 && lens.top + lens.side <= height)
                    assertNull(lens.position(horizontal, vertical))
                    assertEquals(target, lens.position(
                        lens.left + (target.left + .5f - lens.sourceLeft) * lens.zoom,
                        lens.top + (target.top + .5f - lens.sourceTop) * lens.zoom))
                }
            }
        }
    }

    @Test fun navigatorClampsAndMapsTheSameCellInEachMode() {
        val fit = Viewport(1920, 1080, 1120f, 656f)
        val focus = fit.mapCenter(1.12f, -.1f)
        assertEquals(Pixel(1919, 0), focus)
        val zoom = Viewport(1920, 1080, 1120f, 656f, focus)
        assertEquals(960f, zoom.startColumn, .01f)
        assertEquals(0f, zoom.startRow, .01f)
        assertEquals(Pixel(960, 0), zoom.position(.5f, .5f, false))
        for (view in listOf(fit, zoom)) {
            val target = Pixel(1125, 230)
            assertEquals(target, view.position(view.left + 1125.5f * view.scale, view.top + 230.5f * view.scale, false))
        }
    }

    @Test fun lastPointerPositionReachesHostBeforeButtonUp() {
        input.syncButtons(RemoteInput.LEFT, Pixel(1125, 230))
        input.track(Pixel(1300, 390))
        input.syncButtons(0, Pixel(1345, 430))
        assertEquals(listOf(Triple(RemoteInput.MOVE, 1345, 430), Triple(RemoteInput.LEFT, 1345, 430)), events.takeLast(2))
        assertFalse(input.dragging)
    }

    @Test fun secondaryMouseReleaseKeepsPrimaryDragActive() {
        val start = Pixel(44, 12)
        input.syncButtons(RemoteInput.LEFT, start)
        input.syncButtons(RemoteInput.LEFT or RemoteInput.RIGHT, start)
        input.syncButtons(RemoteInput.LEFT, start)
        assertTrue(input.dragging)
        input.releaseAll()
        input.releaseAll()
        assertFalse(input.dragging)
        assertEquals(listOf(0x9000, 0xA000, 0x2000, 0x1000), events.map { it.first })
    }

    @Test fun twoPointDragSendsOnlyACompletedGesture() {
        val start = Pixel(1125, 230)
        input.dragBetween(start, Pixel(1126, 230))
        assertTrue(events.isEmpty())
        input.dragBetween(start, Pixel(1345, 430))
        assertEquals(listOf(Triple(RemoteInput.MOVE, 1125, 230), Triple(0x9000, 1125, 230),
            Triple(RemoteInput.MOVE, 1345, 430), Triple(RemoteInput.LEFT, 1345, 430)), events)
        assertFalse(input.dragging)
    }

    @Test fun samePixelHoverAndTinyWheelStepsDoNotFloodRdp() {
        val start = Pixel(0, 0)
        repeat(200) { input.track(start) }
        repeat(4) { input.scroll(0f, .25f, start) }
        assertEquals(listOf(RemoteInput.MOVE, RemoteInput.WHEEL or 0x188), events.map { it.first })
        input.releaseAll()
        input.track(start)
        assertEquals(3, events.size)
        assertEquals(RemoteInput.MOVE, events.last().first)
    }
}
