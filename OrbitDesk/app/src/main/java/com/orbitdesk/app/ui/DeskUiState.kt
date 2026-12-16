package com.orbitdesk.app.ui

import com.orbitdesk.app.domain.QuickShortcut
import com.orbitdesk.app.domain.model.DeskPreferences

internal data class DeskUiState(val preferences: DeskPreferences, val mouseOnly: Boolean = false)

internal sealed interface DeskEvent {
    data class Wheel(val reversed: Boolean) : DeskEvent
    data class Pointer(val visible: Boolean) : DeskEvent
    data class Shortcuts(val items: List<QuickShortcut>) : DeskEvent
    data class Focus(val enabled: Boolean) : DeskEvent
}
