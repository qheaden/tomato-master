package com.tomatomaster.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import android.provider.Settings
import com.tomatomaster.app.timer.SharedPreferencesTimerStore
import com.tomatomaster.app.timer.TimerSnapshot
import org.junit.Rule
import org.junit.Test

class LaunchScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchShowsNativeReadyTimerAndProgressRing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bootCount = Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.BOOT_COUNT,
            0,
        )
        // Establish a clean Ready state regardless of outcomes left by earlier
        // instrumentation runs, then recreate the Activity from persisted state.
        SharedPreferencesTimerStore(context).save(TimerSnapshot(bootCount = bootCount))
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("TOMATO MASTER").assertIsDisplayed()
        composeRule.onNodeWithText("Ready").assertIsDisplayed()
        composeRule.onNodeWithText("25:00").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Timer progress").performScrollTo().assertExists()
    }
}
