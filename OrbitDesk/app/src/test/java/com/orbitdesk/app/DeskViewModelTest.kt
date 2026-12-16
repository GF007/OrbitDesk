package com.orbitdesk.app

import com.orbitdesk.app.data.DeskPreferencesRepository
import com.orbitdesk.app.domain.QuickShortcut
import com.orbitdesk.app.domain.model.DeskPreferences
import com.orbitdesk.app.ui.DeskEvent
import com.orbitdesk.app.ui.DeskViewModel
import org.junit.Assert.*
import org.junit.Test

class DeskViewModelTest {
    private class MemoryStore : DeskPreferencesRepository {
        private var preferences = DeskPreferences()
        override fun read() = preferences
        override fun write(preferences: DeskPreferences) { this.preferences = preferences }
    }

    @Test fun pointerAndButtonsPersistButFocusNeverLocksOutANewSession() {
        val store = MemoryStore()
        val vm = DeskViewModel(store)
        assertTrue(vm.state.preferences.reverseWheel)
        assertFalse(vm.state.preferences.showPointer)
        vm.dispatch(DeskEvent.Focus(true))
        vm.dispatch(DeskEvent.Wheel(false))
        vm.dispatch(DeskEvent.Pointer(true))
        vm.dispatch(DeskEvent.Shortcuts(emptyList()))
        assertTrue(vm.state.mouseOnly)
        val restored = DeskViewModel(store).state
        assertFalse(restored.mouseOnly)
        assertFalse(restored.preferences.reverseWheel)
        assertTrue(restored.preferences.showPointer)
        assertTrue(restored.preferences.shortcuts.isEmpty())
    }

    @Test fun invalidOrDuplicateShortcutsNeverReplaceTheToolbar() {
        val store = MemoryStore()
        val vm = DeskViewModel(store)
        val first = QuickShortcut.defaults.first()
        vm.dispatch(DeskEvent.Shortcuts(listOf(first, first)))
        vm.dispatch(DeskEvent.Shortcuts(listOf(first.copy(name = " "))))
        assertEquals(QuickShortcut.defaults, store.read().shortcuts)
    }
}
