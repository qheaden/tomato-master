package com.tomatomaster.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tomatomaster.app.timer.CompletionReason
import com.tomatomaster.app.timer.TimerOutcome
import com.tomatomaster.app.timer.TimerSnapshot
import com.tomatomaster.app.timer.TimerStatus
import com.tomatomaster.app.timer.TimerType
import com.tomatomaster.app.timer.TimerAlertMessage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TimerScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun controlsAreExclusiveAndCountdownRendersFromElapsedDeadline() {
        var now by mutableLongStateOf(10_000L)
        var state by mutableStateOf(TimerSnapshot())
        composeRule.setContent {
            TimerScreen(
                snapshot = state,
                nowElapsedMillis = now,
                exactAlarmAllowed = true,
                onStart = { type ->
                    state = TimerSnapshot(
                        sessionId = "ui-session",
                        type = type,
                        status = TimerStatus.RUNNING,
                        deadlineElapsedMillis = now + type.durationMillis,
                    )
                },
                onPause = {
                    state = state.copy(
                        status = TimerStatus.PAUSED,
                        remainingMillis = state.remainingAt(now),
                        deadlineElapsedMillis = null,
                    )
                },
                onResume = {
                    val left = state.remainingAt(now)
                    state = state.copy(
                        status = TimerStatus.RUNNING,
                        deadlineElapsedMillis = now + left,
                        remainingMillis = null,
                    )
                },
                onCancel = {
                    state = TimerSnapshot(
                        outcome = TimerOutcome(
                            requireNotNull(state.sessionId),
                            requireNotNull(state.type),
                            CompletionReason.CANCELLED,
                            now,
                        ),
                    )
                },
                onOpenExactAlarmSettings = {},
                onTestNotifications = {},
            )
        }

        composeRule.onNodeWithText("Start Work").performScrollTo().performClick()
        composeRule.onNodeWithText("Pause").performScrollTo().assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText("Start Work").fetchSemanticsNodes().isEmpty(),
        )
        composeRule.onNodeWithText("25:00").performScrollTo().assertIsDisplayed()
        val ringProgressBefore = composeRule
            .onNodeWithContentDescription("Timer progress")
            .fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo]
            .current

        now += 60_000L
        composeRule.runOnIdle { }
        composeRule.onNodeWithText("24:00").performScrollTo().assertIsDisplayed()
        val ringProgressAfter = composeRule
            .onNodeWithContentDescription("Timer progress")
            .fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo]
            .current
        assertTrue(ringProgressAfter > ringProgressBefore)

        composeRule.onNodeWithText("Pause").performScrollTo().performClick()
        composeRule.onNodeWithText("Resume").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Pause").fetchSemanticsNodes().isEmpty())
        now += 60_000L
        composeRule.runOnIdle { }
        composeRule.onNodeWithText("24:00").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Resume").performScrollTo().performClick()
        composeRule.onNodeWithText("Pause").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performScrollTo().performClick()
        composeRule.onNodeWithText("Work canceled").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Start Work").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Pause").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun testNotificationsDoesNotChangeTimerOrPendingWorkOutcome() {
        val state = TimerSnapshot(
            outcome = TimerOutcome("session", TimerType.WORK, CompletionReason.EXPIRED, 42L),
        )
        var testRequested = false
        composeRule.setContent {
            TimerScreen(
                snapshot = state,
                nowElapsedMillis = 50L,
                exactAlarmAllowed = true,
                onStart = {},
                onPause = {},
                onResume = {},
                onCancel = {},
                onOpenExactAlarmSettings = {},
                onTestNotifications = { testRequested = true },
            )
        }
        composeRule.onNodeWithText("Test Notifications").performScrollTo().performClick()
        composeRule.runOnIdle {
            assertTrue(testRequested)
            assertTrue(state.outcome?.reason == CompletionReason.EXPIRED)
            assertTrue(state.outcome?.alertDelivered == false)
            assertTrue(state.outcome?.type == TimerType.WORK)
        }
    }

    @Test
    fun expiryMessagesIdentifyEverySessionType() {
        assertTrue(TimerAlertMessage.forType(TimerType.WORK).contains("Work"))
        assertTrue(TimerAlertMessage.forType(TimerType.SHORT_BREAK).contains("Short break"))
        assertTrue(TimerAlertMessage.forType(TimerType.LONG_BREAK).contains("Long break"))
    }

    @Test
    fun exactAlarmRequiredMessageAndSettingsActionAreVisibleWithoutStarting() {
        var settingsOpened = false
        composeRule.setContent {
            TimerScreen(
                snapshot = TimerSnapshot(),
                nowElapsedMillis = 10_000L,
                exactAlarmAllowed = false,
                onStart = {},
                onPause = {},
                onResume = {},
                onCancel = {},
                onOpenExactAlarmSettings = { settingsOpened = true },
                onTestNotifications = {},
            )
        }

        composeRule.onNodeWithText("Exact alarm access is needed to keep a running timer on schedule.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Exact alarm settings").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(settingsOpened) }
        composeRule.onNodeWithText("Ready").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Start Work").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun workPromptSaveAndSkipAreActionableAndThemeChoiceIsExposed() {
        var saved: String? = null
        var skipped = false
        var selectedTheme: ThemeChoice? = null
        composeRule.setContent {
            TimerScreen(
                snapshot = TimerSnapshot(),
                nowElapsedMillis = 0L,
                exactAlarmAllowed = true,
                onStart = {},
                onPause = {},
                onResume = {},
                onCancel = {},
                onOpenExactAlarmSettings = {},
                onTestNotifications = {},
                pendingPromptTitle = "Work session complete",
                onSaveNote = { saved = it },
                onSkipNote = { skipped = true },
                themeChoice = ThemeChoice.SYSTEM,
                onThemeChoice = { selectedTheme = it },
            )
        }
        composeRule.onNodeWithText("Work session complete").assertIsDisplayed()
        composeRule.onNodeWithText("What was on your mind?").performTextInput("  shipped feature  ")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.runOnIdle { assertTrue(saved == "  shipped feature  ") }
        composeRule.onNodeWithText("Skip").performClick()
        composeRule.runOnIdle { assertTrue(skipped) }
        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(selectedTheme == ThemeChoice.DARK) }
    }

    @Test
    fun canceledWorkUsesCanceledTitleAndDismissingBannerKeepsNoteForReopen() {
        var hidden = false
        composeRule.setContent {
            TimerScreen(
                snapshot = TimerSnapshot(),
                nowElapsedMillis = 0L,
                exactAlarmAllowed = true,
                onStart = {},
                onPause = {},
                onResume = {},
                onCancel = {},
                onOpenExactAlarmSettings = {},
                onTestNotifications = {},
                savedNote = SavedNote("Keep this", 10L).takeUnless { hidden },
                onDismissNoteBanner = { hidden = true },
                pendingPromptTitle = "Work session canceled",
            )
        }
        composeRule.onNodeWithText("Work session canceled").assertIsDisplayed()
        composeRule.onNodeWithText("Keep this").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Dismiss").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(hidden) }
        composeRule.runOnIdle { hidden = false }
        composeRule.onNodeWithText("Keep this").performScrollTo().assertIsDisplayed()
    }
}
