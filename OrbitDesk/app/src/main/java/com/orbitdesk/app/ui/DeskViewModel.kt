package com.orbitdesk.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.orbitdesk.app.data.DeskPreferencesRepository

/** Owned by the desk session so that all spatial panels share one set of controls. */
internal class DeskViewModel(private val preferences: DeskPreferencesRepository) {
    var state by mutableStateOf(DeskUiState(preferences.read()))
        private set

    fun dispatch(event: DeskEvent) {
        val current = state.preferences
        val updated = when (event) {
            is DeskEvent.Wheel -> current.copy(reverseWheel = event.reversed)
            is DeskEvent.Pointer -> current.copy(showPointer = event.visible)
            is DeskEvent.Shortcuts -> current.copy(shortcuts = event.items.toList())
            is DeskEvent.Focus -> {
                // A new session must remain operable if the Bluetooth mouse is no longer paired.
                state = state.copy(mouseOnly = event.enabled)
                return
            }
        }
        if (!updated.valid || updated == current) return
        preferences.write(updated)
        state = state.copy(preferences = updated)
    }
}
