package com.tomatomaster.app

import android.content.Context
import android.content.SharedPreferences

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

fun effectiveDarkTheme(choice: ThemeChoice, systemDark: Boolean): Boolean = when (choice) {
    ThemeChoice.SYSTEM -> systemDark
    ThemeChoice.LIGHT -> false
    ThemeChoice.DARK -> true
}

fun shouldRequestWorkNote(type: com.tomatomaster.app.timer.TimerType, reason: com.tomatomaster.app.timer.CompletionReason): Boolean =
    type == com.tomatomaster.app.timer.TimerType.WORK &&
        (reason == com.tomatomaster.app.timer.CompletionReason.EXPIRED ||
            reason == com.tomatomaster.app.timer.CompletionReason.CANCELLED)

data class SavedNote(val text: String, val savedAtMillis: Long)

/** Durable context-note and prompt state. A prompt is resolved only by Save or Skip. */
class NotePreferences(private val store: NoteStore) {
    fun note(): SavedNote? {
        val text = store.getString(KEY_NOTE).orEmpty()
        return text.takeIf(String::isNotEmpty)?.let {
            SavedNote(it, store.getLong(KEY_NOTE_TIME, 0L))
        }
    }

    fun saveNote(text: String, nowMillis: Long): SavedNote? {
        val trimmed = text.trim().take(500)
        val result = trimmed.takeIf(String::isNotEmpty)?.let { SavedNote(it, nowMillis) }
        store.putString(KEY_NOTE, result?.text.orEmpty())
        store.putLong(KEY_NOTE_TIME, result?.savedAtMillis ?: 0L)
        return result
    }

    fun observeWorkOutcome(sessionId: String) {
        if (sessionId == store.getString(KEY_RESOLVED) || sessionId == store.getString(KEY_PENDING)) return
        store.putString(KEY_PENDING, sessionId)
    }

    fun pendingPrompt(): String? = store.getString(KEY_PENDING)?.takeIf(String::isNotEmpty)

    fun resolvePrompt(sessionId: String) {
        if (pendingPrompt() == sessionId) {
            store.putString(KEY_RESOLVED, sessionId)
            store.putString(KEY_PENDING, "")
        }
    }

    fun theme(): ThemeChoice = runCatching {
        ThemeChoice.valueOf(store.getString(KEY_THEME) ?: ThemeChoice.SYSTEM.name)
    }.getOrDefault(ThemeChoice.SYSTEM)

    fun setTheme(choice: ThemeChoice) = store.putString(KEY_THEME, choice.name)

    companion object {
        private const val KEY_NOTE = "context_note"
        private const val KEY_NOTE_TIME = "context_note_time"
        private const val KEY_PENDING = "pending_note_prompt"
        private const val KEY_RESOLVED = "resolved_note_prompt"
        private const val KEY_THEME = "theme_choice"
    }
}

interface NoteStore {
    fun getString(key: String): String?
    fun getLong(key: String, default: Long): Long
    fun putString(key: String, value: String)
    fun putLong(key: String, value: Long)
}

class SharedPreferencesNoteStore(context: Context) : NoteStore {
    private val preferences: SharedPreferences =
        context.getSharedPreferences("context_notes_and_appearance", Context.MODE_PRIVATE)

    override fun getString(key: String): String? = preferences.getString(key, null)
    override fun getLong(key: String, default: Long): Long = preferences.getLong(key, default)
    override fun putString(key: String, value: String) { preferences.edit().putString(key, value).apply() }
    override fun putLong(key: String, value: Long) { preferences.edit().putLong(key, value).apply() }
}
