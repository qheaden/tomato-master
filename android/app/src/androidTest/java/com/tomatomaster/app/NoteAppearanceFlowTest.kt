package com.tomatomaster.app

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.app.UiModeManager
import android.media.AudioManager
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.tomatomaster.app.timer.CompletionReason
import com.tomatomaster.app.timer.SharedPreferencesTimerStore
import com.tomatomaster.app.timer.TimerCoordinator
import com.tomatomaster.app.timer.TimerSnapshot
import com.tomatomaster.app.timer.TimerStatus
import com.tomatomaster.app.timer.TimerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Drives the production Activity and receiver with short persisted timer fixtures. */
class NoteAppearanceFlowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test
    fun canceledWorkShowsRealPromptAndSkipClearsSavedNote() = withAppFixture {
        val notes = notePrefs()
        notes.saveNote("older context", 10L)
        seed(TimerSnapshot(
            sessionId = "cancel-work-fixture",
            type = TimerType.WORK,
            status = TimerStatus.PAUSED,
            remainingMillis = 20_000L,
            bootCount = bootCount(),
        ))
        recreate()
        composeRule.onNodeWithText("Work paused").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performScrollTo().performClick()
        composeRule.onNodeWithText("Work session canceled").assertIsDisplayed()
        composeRule.onNodeWithText("Skip").performClick()
        assertEquals(null, notePrefs().note())
        assertEquals(null, notePrefs().pendingPrompt())
    }

    @Test
    fun blankSaveOnCanceledWorkClearsPriorNoteDurably() = withAppFixture {
        notePrefs().saveNote("prior context", 11L)
        seed(
            TimerSnapshot(
                sessionId = "blank-save-work-fixture",
                type = TimerType.WORK,
                status = TimerStatus.PAUSED,
                remainingMillis = 20_000L,
                bootCount = bootCount(),
            ),
        )
        recreate()
        composeRule.onNodeWithText("prior context").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performScrollTo().performClick()
        composeRule.onNodeWithText("Work session canceled").assertIsDisplayed()
        composeRule.onNodeWithText("What was on your mind?").performTextInput("   \n  ")
        composeRule.onNodeWithText("Save").performClick()

        assertEquals(null, notePrefs().note())
        assertTrue(composeRule.onAllNodesWithText("prior context").fetchSemanticsNodes().isEmpty())
        recreate()
        assertEquals(null, notePrefs().note())
        assertTrue(composeRule.onAllNodesWithText("prior context").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Work session canceled").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun expiredWorkReceiverPersistsPromptAcrossActivityReopen() = withAppFixture {
        val sessionId = "expired-work-fixture"
        seed(expiredRunning(TimerType.WORK, sessionId))
        backgroundAndDeliverReceiver(sessionId, TimerType.WORK)
        recreate()
        composeRule.onNodeWithText("Work session complete").assertIsDisplayed()
        assertEquals(sessionId, notePrefs().pendingPrompt())
        recreate()
        composeRule.onNodeWithText("Work session complete").assertIsDisplayed()
        assertEquals(sessionId, notePrefs().pendingPrompt())
        composeRule.onNodeWithText("Skip").performClick()
        assertEquals(null, notePrefs().pendingPrompt())
    }

    @Test
    fun savedBannerDismissesWithoutDeletingAndReturnsAfterActivityReopen() = withAppFixture {
        notePrefs().saveNote("restored context", 20L)
        recreate()
        composeRule.onNodeWithText("restored context").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Dismiss").performScrollTo().performClick()
        assertEquals("restored context", notePrefs().note()?.text)
        assertTrue(composeRule.onAllNodesWithText("restored context").fetchSemanticsNodes().isEmpty())
        recreate()
        composeRule.onNodeWithText("restored context").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bothExpiredBreakTypesGoThroughReceiverWithoutPrompt() = withAppFixture {
        for (type in listOf(TimerType.SHORT_BREAK, TimerType.LONG_BREAK)) {
            val id = "expired-${type.name.lowercase()}-fixture"
            seed(expiredRunning(type, id))
            backgroundAndDeliverReceiver(id, type)
            recreate()
            assertTrue(composeRule.onAllNodesWithText("Work session complete").fetchSemanticsNodes().isEmpty())
            assertTrue(composeRule.onAllNodesWithText("Work session canceled").fetchSemanticsNodes().isEmpty())
            assertEquals(null, notePrefs().pendingPrompt())
        }
    }

    @Test
    fun forcedThemesPersistAndSystemTracksRealAndroidNightModeChanges() = withAppFixture {
        val uiModeManager = context.getSystemService(UiModeManager::class.java)
        val originalNightMode = uiModeManager.nightMode
        try {
            setNightMode("no")
            notePrefs().setTheme(ThemeChoice.LIGHT)
            recreate()
            composeRule.onNodeWithTag("observed-theme-light").assertExists()
            notePrefs().setTheme(ThemeChoice.DARK)
            recreate()
            composeRule.onNodeWithTag("observed-theme-dark").assertExists()

            notePrefs().setTheme(ThemeChoice.SYSTEM)
            recreate()
            setNightMode("no")
            recreate()
            composeRule.onNodeWithTag("observed-theme-light").assertExists()
            setNightMode("yes")
            recreate()
            composeRule.onNodeWithTag("observed-theme-dark").assertExists()
            recreate()
            composeRule.onNodeWithTag("observed-theme-dark").assertExists()
            assertEquals(ThemeChoice.SYSTEM, notePrefs().theme())
        } finally {
            setNightMode(
                when (originalNightMode) {
                    UiModeManager.MODE_NIGHT_YES -> "yes"
                    UiModeManager.MODE_NIGHT_NO -> "no"
                    else -> "auto"
                },
            )
        }
    }

    @Test
    fun taskFieldsRecolorWhenAppearanceChanges() = withAppFixture {
        notePrefs().setTheme(ThemeChoice.LIGHT)
        recreate()
        assertTaskFieldsFollowTheme(dark = false)
        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        assertTaskFieldsFollowTheme(dark = true)
        composeRule.onNodeWithText("Light").performScrollTo().performClick()
        assertTaskFieldsFollowTheme(dark = false)
    }

    private fun assertTaskFieldsFollowTheme(dark: Boolean) {
        for (label in listOf("New task", "New side quest")) {
            val pixels = composeRule.onNodeWithContentDescription(label)
                .performScrollTo().captureToImage().toPixelMap()
            // Sample the background above the placeholder, clear of the rounded corners.
            val background = pixels[pixels.width / 2, 0].luminance()
            assertTrue(
                "$label background should be ${if (dark) "dark" else "light"} (luminance: $background)",
                if (dark) background < 0.2f else background > 0.6f,
            )
        }
    }

    private fun expiredRunning(type: TimerType, id: String) = TimerSnapshot(
        sessionId = id,
        type = type,
        status = TimerStatus.RUNNING,
        deadlineElapsedMillis = SystemClock.elapsedRealtime() - 1L,
        bootCount = bootCount(),
    )

    private fun backgroundAndDeliverReceiver(sessionId: String, expectedType: TimerType) {
        val state = SharedPreferencesTimerStore(context).load()
        val deadline = requireNotNull(state.deadlineElapsedMillis)
        val audio = context.getSystemService(AudioManager::class.java)
        val originalAlarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
            val receiverFinished = java.util.concurrent.CountDownLatch(1)
            context.sendOrderedBroadcast(
                Intent(context, com.tomatomaster.app.timer.TimerAlarmReceiver::class.java).apply {
                    action = TimerCoordinator.ACTION_TIMER_ALARM
                    putExtra(TimerCoordinator.EXTRA_SESSION_ID, sessionId)
                    putExtra(TimerCoordinator.EXTRA_DEADLINE, deadline)
                },
                null,
                object : android.content.BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        receiverFinished.countDown()
                    }
                },
                Handler(Looper.getMainLooper()),
                0,
                null,
                null,
            )
            assertTrue("Alarm receiver did not complete", receiverFinished.await(5L, java.util.concurrent.TimeUnit.SECONDS))
            val outcome = requireNotNull(SharedPreferencesTimerStore(context).load().outcome)
            assertEquals(sessionId, outcome.sessionId)
            assertEquals(expectedType, outcome.type)
            assertEquals(
                CompletionReason.EXPIRED,
                outcome.reason,
            )
            assertTrue("Receiver outcome did not claim its alert once", outcome.alertDelivered)
        } finally {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, originalAlarmVolume, 0)
        }
    }

    private fun seed(snapshot: TimerSnapshot) {
        SharedPreferencesTimerStore(context).save(snapshot)
    }

    private fun recreate() {
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
    }

    private fun bootCount() = Settings.Global.getInt(
        context.contentResolver,
        Settings.Global.BOOT_COUNT,
        0,
    )

    private fun notePrefs() = NotePreferences(SharedPreferencesNoteStore(context))

    private fun setNightMode(mode: String) {
        runShell("cmd uimode night $mode")
    }

    private fun runShell(command: String) {
        val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
        java.io.FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }
        descriptor.close()
        instrumentation.waitForIdleSync()
    }

    /**
     * Back up and restore only timer/note preference files touched by this fixture. Task-list
     * storage, notification grants, and all unrelated app data remain outside the test scope.
     */
    private inline fun withAppFixture(block: () -> Unit) {
        val timer = context.getSharedPreferences("pomodoro_timer", Context.MODE_PRIVATE)
        val notes = context.getSharedPreferences("context_notes_and_appearance", Context.MODE_PRIVATE)
        val timerBefore = timer.all.toMap()
        val notesBefore = notes.all.toMap()
        try {
            notes.edit().clear().commit()
            seed(TimerSnapshot(bootCount = bootCount()))
            block()
        } finally {
            restore(timer, timerBefore)
            restore(notes, notesBefore)
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
        }
    }

    private fun restore(preferences: SharedPreferences, values: Map<String, *>) {
        val editor = preferences.edit().clear()
        values.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        assertTrue("Fixture preference restore failed", editor.commit())
    }
}
