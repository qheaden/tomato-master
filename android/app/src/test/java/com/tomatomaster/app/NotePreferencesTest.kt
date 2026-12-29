package com.tomatomaster.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.tomatomaster.app.timer.CompletionReason
import com.tomatomaster.app.timer.TimerType

class NotePreferencesTest {
    private class MemoryStore : NoteStore {
        val values = mutableMapOf<String, Any>()
        override fun getString(key: String) = values[key] as? String
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun putLong(key: String, value: Long) { values[key] = value }
    }

    @Test fun savesTrimmedLimitedNotesAndBlankClearsAcrossRepositoryInstances() {
        val store = MemoryStore()
        val preferences = NotePreferences(store)
        assertEquals(ThemeChoice.SYSTEM, preferences.theme())
        val saved = preferences.saveNote("  ${"a".repeat(501)}  ", 123L)
        assertEquals("a".repeat(500), saved?.text)
        assertEquals(123L, NotePreferences(store).note()?.savedAtMillis)
        assertNull(NotePreferences(store).saveNote(" \n ", 456L))
        assertNull(NotePreferences(store).note())
    }

    @Test fun pendingOutcomePersistsUntilResolvedAndDoesNotReplay() {
        val store = MemoryStore()
        val preferences = NotePreferences(store)
        preferences.observeWorkOutcome("session-1")
        assertEquals("session-1", NotePreferences(store).pendingPrompt())
        preferences.resolvePrompt("session-1")
        assertNull(NotePreferences(store).pendingPrompt())
        preferences.observeWorkOutcome("session-1")
        assertNull(NotePreferences(store).pendingPrompt())
        preferences.observeWorkOutcome("session-2")
        assertEquals("session-2", NotePreferences(store).pendingPrompt())
    }

    @Test fun themeOverridesSystemAndSystemFollowsBothConfigurationValues() {
        assertTrue(effectiveDarkTheme(ThemeChoice.SYSTEM, true))
        assertEquals(false, effectiveDarkTheme(ThemeChoice.SYSTEM, false))
        assertTrue(effectiveDarkTheme(ThemeChoice.DARK, false))
        assertEquals(false, effectiveDarkTheme(ThemeChoice.LIGHT, true))
        val store = MemoryStore()
        NotePreferences(store).setTheme(ThemeChoice.LIGHT)
        assertEquals(ThemeChoice.LIGHT, NotePreferences(store).theme())
    }

    @Test fun onlyExpiredOrCanceledWorkRequestsANote() {
        assertTrue(shouldRequestWorkNote(TimerType.WORK, CompletionReason.EXPIRED))
        assertTrue(shouldRequestWorkNote(TimerType.WORK, CompletionReason.CANCELLED))
        assertEquals(false, shouldRequestWorkNote(TimerType.SHORT_BREAK, CompletionReason.EXPIRED))
        assertEquals(false, shouldRequestWorkNote(TimerType.LONG_BREAK, CompletionReason.CANCELLED))
    }
}
