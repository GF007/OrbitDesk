package com.orbitdesk.app.data

import android.content.Context
import androidx.core.content.edit
import com.orbitdesk.app.domain.QuickShortcut
import com.orbitdesk.app.domain.model.DeskPreferences

internal interface DeskPreferencesRepository {
    fun read(): DeskPreferences
    fun write(preferences: DeskPreferences)
}

internal class LocalDeskPreferences(context: Context) : DeskPreferencesRepository {
    private val storage = context.getSharedPreferences("orbit.pointer", Context.MODE_PRIVATE)

    override fun read(): DeskPreferences {
        val defaults = DeskPreferences()
        val commands = storage.getString("quickShortcuts", null)?.lineSequence()
            ?.mapNotNull(QuickShortcut::decode)?.distinctBy { it.name }?.take(QuickShortcut.MAX_ITEMS)?.toList()
        return DeskPreferences(
            storage.getBoolean("reverseWheel", defaults.reverseWheel),
            storage.getBoolean("showPointer", defaults.showPointer),
            commands ?: defaults.shortcuts
        )
    }

    override fun write(preferences: DeskPreferences) {
        storage.edit {
            putBoolean("reverseWheel", preferences.reverseWheel)
            putBoolean("showPointer", preferences.showPointer)
            putString("quickShortcuts", preferences.shortcuts.joinToString("\n") { it.encode() })
        }
    }
}
