package com.tomatomaster.app

import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.tomatomaster.app.timer.SharedPreferencesTimerStore
import com.tomatomaster.app.timer.TimerSnapshot
import com.tomatomaster.app.timer.TimerStatus
import com.tomatomaster.app.timer.TimerType
import org.junit.Rule
import org.junit.Test

class TimerRestoreTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun pausedSessionAndRemainingTimeRestoreAfterActivityRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SharedPreferencesTimerStore(context)
        val bootCount = Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.BOOT_COUNT,
            0,
        )
        store.save(
            TimerSnapshot(
                sessionId = "activity-restore-test",
                type = TimerType.WORK,
                status = TimerStatus.PAUSED,
                remainingMillis = 23 * 60_000L,
                bootCount = bootCount,
            ),
        )

        try {
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Work paused").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("23:00").performScrollTo().assertIsDisplayed()
        } finally {
            store.save(TimerSnapshot(bootCount = bootCount))
        }
    }
}
