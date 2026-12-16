package com.orbitdesk.app.domain.model

import com.orbitdesk.app.domain.QuickShortcut

/** Only device preferences, independent of the remote account or current window. */
internal data class DeskPreferences(
    val reverseWheel: Boolean = true,
    val showPointer: Boolean = false,
    val shortcuts: List<QuickShortcut> = QuickShortcut.defaults
) {
    val valid get() = shortcuts.size <= QuickShortcut.MAX_ITEMS && shortcuts.all { it.valid } &&
        shortcuts.distinctBy { it.name }.size == shortcuts.size
}
