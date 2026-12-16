package com.orbitdesk.app

import com.orbitdesk.app.ui.acceptsDesktopPointer
import com.pico.spatial.ui.input.pointer.InteractionKindExtra as Source
import org.junit.Assert.*
import org.junit.Test

class PointerPolicyTest {
    @Test fun focusBlocksSpatialRaysEvenWhenReportedAsMouse() {
        for (kind in listOf(Source.GazeInteractor, Source.GazePinchInteractorLeft,
            Source.HandDirectPokeInteractorRight, Source.HandPointerHoverInteractorLeft,
            Source.HandleRayInteractorRight, Source.HmdPinchInteractorRight, Source.HeadCenterInteractor)) {
            assertFalse(acceptsDesktopPointer(true, true, kind))
            assertTrue(acceptsDesktopPointer(false, false, kind))
        }
    }

    @Test fun focusRetainsHardwareMouseAndWheelButRejectsUnknownTouch() {
        for (kind in listOf(Source.PointerSelectInteractor, Source.PointerScrollInteractor,
            Source.PointerHoverInteractor)) assertTrue(acceptsDesktopPointer(true, false, kind))
        assertTrue(acceptsDesktopPointer(true, true, Source.Unknown))
        assertFalse(acceptsDesktopPointer(true, false, Source.Unknown))
    }
}
