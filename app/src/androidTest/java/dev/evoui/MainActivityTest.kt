package dev.evoui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

/** End-to-end smoke test: the app boots and renders an evolved interface. */
class MainActivityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appStartsAndShowsTheHomeDashboard() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodes(hasText("Your interface is evolving")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Your interface is evolving").assertIsDisplayed()
    }
}