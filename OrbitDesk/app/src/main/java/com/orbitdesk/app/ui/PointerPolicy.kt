package com.orbitdesk.app.ui

import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.pico.spatial.ui.input.pointer.InteractionKindExtra
import com.pico.spatial.ui.input.pointer.readInteractionKindExtra

// PICO can map both a ray and a hardware mouse to a generic pointer. Prefer the
// spatial origin, and use Android's mouse type only for events without one.
internal fun acceptsDesktopPointer(mouseOnly: Boolean, mouse: Boolean, kind: InteractionKindExtra) =
    !mouseOnly || when (kind) {
        InteractionKindExtra.PointerSelectInteractor, InteractionKindExtra.PointerHoverInteractor,
        InteractionKindExtra.PointerScrollInteractor -> true
        InteractionKindExtra.Unknown -> mouse
        else -> false
    }

internal fun PointerInputChange.allowedOnDesktop(mouseOnly: Boolean): Boolean =
    !mouseOnly || acceptsDesktopPointer(true, type == PointerType.Mouse, readInteractionKindExtra())
