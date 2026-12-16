package com.orbitdesk.app

import com.orbitdesk.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class ArrangementTest {
    private val single = DisplayPlan()
    private val dual = single.copy(screens = 2)

    @Test fun triplePreservesSizeWheneverPossibleAndConfirmsDownscalingOrRemoval() {
        val tri = Arrangement.TRIPLE.target(dual)
        assertEquals(DisplayPlan(1920,1080,3), tri.display)
        assertFalse(tri.separate)
        assertFalse(requiresLayoutConfirmation(dual, tri, LayoutEffect.LIVE_RESIZE))
        val qhd = DisplayPlan(2560,1440,2)
        val fallback = Arrangement.TRIPLE.target(qhd)
        assertEquals(tri, fallback)
        assertTrue(requiresLayoutConfirmation(qhd, fallback, LayoutEffect.LIVE_RESIZE))
        assertTrue(requiresLayoutConfirmation(tri.display, Workspace(dual), LayoutEffect.LIVE_RESIZE))
        assertEquals(LayoutEffect.NEXT_CONNECTION, layoutEffect(dual, false, tri, false))
        assertEquals(LayoutEffect.UNAVAILABLE, layoutEffect(dual, false, tri.copy(separate = true), true))
    }

    @Test fun alreadySelectedControlDoesNotIssueASecondRequest() {
        for (item in Arrangement.entries) {
            val view = item.target(single)
            assertEquals(item, Arrangement.of(view.display, view.separate))
            assertEquals(LayoutEffect.CURRENT, layoutEffect(view.display, view.separate, view, true))
            assertEquals(LayoutEffect.LOCAL_VIEW, layoutEffect(view.display, view.separate, view, true, restore = true))
        }
    }

    @Test fun twoSpatialViewsNeverChangeTheServer() {
        for (dynamic in listOf(true, false)) {
            for (separate in listOf(true, false)) {
                val next = Workspace(dual, !separate)
                val effect = layoutEffect(dual, separate, next, dynamic)
                assertEquals(LayoutEffect.LOCAL_VIEW, effect)
                assertFalse(requiresLayoutConfirmation(dual, next, effect))
            }
        }
    }

    @Test fun addingOneSameSizeMonitorIsDirectButRemovingOneIsExplicit() {
        for (mode in listOf(Arrangement.JOINED, Arrangement.SEPARATE)) {
            val add = mode.target(single)
            assertEquals(dual, add.display)
            val change = layoutEffect(single, false, add, dynamic = true)
            assertEquals(LayoutEffect.LIVE_RESIZE, change)
            assertFalse(requiresLayoutConfirmation(single, add, change))
            val remove = Arrangement.SINGLE.target(dual)
            val shrink = layoutEffect(dual, add.separate, remove, dynamic = true)
            assertTrue(requiresLayoutConfirmation(dual, remove, shrink))
        }
    }

    @Test fun aSavedResolutionChangeRequiresConfirmation() {
        val saved = Workspace(DisplayPlan.HD)
        val effect = layoutEffect(single, false, saved, true, restore = true)
        assertTrue(requiresLayoutConfirmation(single, saved, effect))
    }

    @Test fun aStaticServerCannotSilentlyStageAChangeOrPromiseASplit() {
        val target = Arrangement.JOINED.target(single)
        val later = layoutEffect(single, false, target, false)
        assertEquals(LayoutEffect.NEXT_CONNECTION, later)
        assertTrue(requiresLayoutConfirmation(single, target, later))
        assertEquals(LayoutEffect.UNAVAILABLE, layoutEffect(single, false, target.copy(separate = true), false))
        assertEquals(LayoutEffect.NEXT_CONNECTION, layoutEffect(single, false, target.copy(separate = true), false, true))
    }

    @Test fun badWidthAndExcessiveDualScreenAreNotSelectable() {
        for (bad in listOf(DisplayPlan(1025, 720), DisplayPlan(3840, 2160, 2))) {
            assertEquals(LayoutEffect.UNAVAILABLE, layoutEffect(single, false, Workspace(bad), true))
        }
        assertEquals(LayoutEffect.UNAVAILABLE, layoutEffect(single, false, Workspace(single, true), true))
    }
}
