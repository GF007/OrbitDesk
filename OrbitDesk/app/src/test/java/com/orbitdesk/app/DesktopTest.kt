package com.orbitdesk.app

import com.orbitdesk.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class DesktopTest {
    private val events = mutableListOf<List<Int>>()
    private val input = RemoteInput(object : InputTarget {
        override fun pointer(flags: Int, horizontal: Int, vertical: Int) {
            events.add(listOf(flags, horizontal, vertical))
        }
        override fun key(scanCode: Int, down: Boolean) {
            events.add(listOf(scanCode, if (down) 1 else 0))
        }
        override fun unicode(unit: Int, down: Boolean) {
            events.add(listOf(unit, if (down) 1 else 0))
        }
    })

    @Test fun fitMapsNinePositionsAcrossResolutionsAndAspectRatios() {
        for (width in listOf(1280, 1920)) {
            val height = width * 9 / 16
            for ((screenWidth, screenHeight) in listOf(850f to 510f, 1360f to 480f, 960f to 540f)) {
                val box = Viewport(width, height, screenWidth, screenHeight)
                for (column in listOf(0, width / 2, width - 1)) {
                    for (row in listOf(0, height / 2, height - 1)) {
                        val position = box.position(box.left + (column + .5f) * box.scale,
                            box.top + (row + .5f) * box.scale, false)
                        assertEquals(Pixel(column, row), position)
                    }
                }
            }
        }
    }

    @Test fun clicksRejectLetterboxesButReleaseIsClamped() {
        val box = Viewport(1920, 1080, 1000f, 1000f)
        assertNull(box.position(500f, 20f, false))
        assertNull(box.position(500f, 980f, false))
        assertEquals(Pixel(1919, 0), box.position(1100f, 15f, true))
        assertNull(Viewport(1920, 1080, 0f, 0f).position(0f, 0f, true))
    }

    @Test fun domainLoginIsSplitWithoutTouchingUpn() {
        val pc = Computer(" Host ", "03389", " LAB\\Alice ").clean()
        assertNull(pc.problem())
        assertEquals("Alice", pc.login)
        assertEquals("LAB", pc.domain)
        assertEquals("Host:3389", pc.address)
        assertEquals("a@b.org", pc.copy(user = "a@b.org").login)
    }

    @Test fun incompleteProfilesAreRejected() {
        val pc = Computer("host", user = "alice")
        for (host in listOf("", "https://server", "a b", "999.1.2.3", "host:3389", "a\nb"))
            assertNotNull(pc.copy(host = host).problem())
        for (port in listOf("0", "65536", "12a")) assertNotNull(pc.copy(port = port).problem())
        for (user in listOf("", "dom\\", "\\login", "abc\\def\\ghi"))
            assertNotNull(pc.copy(user = user).problem())
    }

    @Test fun hostAndUserDefineProfileIdentity() {
        val pc = Computer("[::1]", user = "alice").clean()
        assertNull(pc.problem())
        assertEquals("[::1]:3389", pc.address)
        assertNotEquals(pc.id, pc.copy(port = "3390").id)
        assertNotEquals(pc.id, pc.copy(user = "bob").id)
        assertEquals(pc.id, pc.copy(display = DisplayPlan.HD).id)
    }

    @Test fun changedCertificatesNeverAutoApprove() {
        assertEquals(PinState.INVALID, comparePin(null, ""))
        assertEquals(PinState.FIRST, comparePin(null, "alpha"))
        assertEquals(PinState.TRUSTED, comparePin("alpha", "alpha"))
        assertEquals(PinState.CHANGED, comparePin("alpha", "beta"))
    }

    @Test fun losingFocusReleasesButtonAndModifiersExactlyOnce() {
        input.key(29, true)
        input.key(42, true)
        input.press(RemoteInput.LEFT, Pixel(25, 26))
        input.move(Pixel(100, 101))
        input.releaseAll()
        input.releaseAll()
        assertEquals(listOf(listOf(29, 1), listOf(42, 1), listOf(0x9000, 25, 26),
            listOf(0x800, 100, 101), listOf(0x1000, 100, 101), listOf(42, 0), listOf(29, 0)), events)
        assertFalse(input.dragging)
    }

    @Test fun shortcutKeepsHeldControlDown() {
        input.key(29, true)
        input.shortcut(29, 46)
        input.key(29, false)
        assertEquals(listOf(listOf(29, 1), listOf(46, 1), listOf(46, 0), listOf(29, 0)), events)
    }

    @Test fun wheelUsesSignedNineBitRotation() {
        input.scroll(-1f, Pixel(11, 12))
        input.scroll(1f, Pixel(13, 14))
        assertEquals(listOf(0x278, 11, 12), events[1])
        assertEquals(listOf(0x388, 13, 14), events[3])
    }

    @Test fun imeCommitsUtf16Once() {
        input.text("远A")
        assertEquals(listOf(listOf('远'.code, 1), listOf('远'.code, 0),
            listOf('A'.code, 1), listOf('A'.code, 0)), events)
    }
}
