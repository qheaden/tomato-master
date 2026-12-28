package com.tomatomaster.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

class LaunchScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchShowsNativeOfflineLandingScreen() {
        composeRule.onNodeWithText("TOMATO MASTER").assertIsDisplayed()
        composeRule.onNodeWithText("Ready when you are")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            "Your focus timer and lists live right here on your device.",
        ).performScrollTo().assertIsDisplayed()
    }
}
