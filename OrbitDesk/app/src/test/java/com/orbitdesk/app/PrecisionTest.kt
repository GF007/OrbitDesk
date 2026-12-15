package com.orbitdesk.app

import com.orbitdesk.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class PrecisionTest {
    @Test fun zoomTracksCornersAndCentreAcrossScales() {
        for (width in listOf(1280, 1920)) for (density in listOf(1f, 1.5f, 2f)) {
            for ((windowWidth, windowHeight) in listOf(1120 to 656, 904 to 496, 1500 to 580)) {
                val view = Viewport(width, width * 9 / 16, windowWidth * density, windowHeight * density)
                for (column in listOf(0, width / 2, width - 1)) for (row in listOf(0, view.height / 2, view.height - 1)) {
                    val target = Pixel(column, row)
                    val lens = PrecisionLens(view, target, density)
                    val horizontal = lens.left + (column + .5f - lens.sourceLeft) * lens.zoom
                    val vertical = lens.top + (row + .5f - lens.sourceTop) * lens.zoom
                    assertEquals(target, lens.position(horizontal, vertical))
                    assertTrue(lens.zoom * 16 >= 56 * density)
                    assertTrue(lens.left >= view.left && lens.left + lens.side <= view.left + width * view.scale)
                    assertTrue(lens.top >= view.top && lens.top + lens.side <= view.top + view.height * view.scale)
                    assertNull(lens.position(view.left + (column + .5f) * view.scale, view.top + (row + .5f) * view.scale))
                }
            }
        }
    }

    @Test fun noClickUntilInsideLensAndOnlyOneClickAtChosenPixel() {
        val events = mutableListOf<Triple<Int, Int, Int>>()
        val input = RemoteInput(object : InputTarget {
            override fun pointer(flags: Int, horizontal: Int, vertical: Int) {
                events.add(Triple(flags, horizontal, vertical))
            }
            override fun key(scanCode: Int, down: Boolean) = fail()
            override fun unicode(unit: Int, down: Boolean) = fail()
        })
        val lens = PrecisionLens(Viewport(1920, 1080, 1120f, 656f), Pixel(500, 490), 1f)
        lens.position(Float.NaN, lens.top)?.let(input::preciseClick)
        lens.position(lens.left + lens.side, lens.top)?.let(input::preciseClick)
        lens.position(lens.left, lens.top + lens.side)?.let(input::preciseClick)
        assertTrue(events.isEmpty())
        lens.position(lens.left + lens.side / 2, lens.top + lens.side / 2)?.let(input::preciseClick)
        assertEquals(listOf(Triple(RemoteInput.MOVE, 500, 490),
            Triple(RemoteInput.DOWN or RemoteInput.LEFT, 500, 490),
            Triple(RemoteInput.LEFT, 500, 490)), events)
        assertFalse(input.dragging)
    }
}
