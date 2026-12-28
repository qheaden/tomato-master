package com.tomatomaster.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

class LaunchScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchShowsNativeReadyTimerAndProgressRing() {
        composeRule.onNodeWithText("TOMATO MASTER").assertIsDisplayed()
        composeRule.onNodeWithText("Ready").assertIsDisplayed()
        composeRule.onNodeWithText("25:00").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Timer progress").performScrollTo().assertExists()
    }
}
