package com.jarvis.assistant

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** End-to-end check on a device or emulator: typed command -> engine -> Room -> reply -> Finance screen. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun typedExpenseCommandIsRecorded() {
        rule.waitUntilAtLeastOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput("add 321 rupees for petrol")
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitUntilAtLeastOneExists(hasText("Added ₹321 for petrol", substring = true), 10_000)

        rule.onNodeWithText("Finance").performClick()
        rule.waitUntilAtLeastOneExists(hasText("₹321", substring = true), 10_000)
    }

    @Test fun reminderNeedsTimeThenIsScheduled() {
        rule.waitUntilAtLeastOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput("remind me to stretch")
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitUntilAtLeastOneExists(hasText("When should I remind you", substring = true), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput("in 30 minutes")
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitUntilAtLeastOneExists(hasText("Reminder set: Stretch", substring = true), 10_000)
    }
}
