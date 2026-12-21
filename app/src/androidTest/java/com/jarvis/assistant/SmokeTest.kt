package com.jarvis.assistant

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToLog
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
        // The transaction list is lazy and may be below the fold once other tests have added data.
        waitFor(hasText("OVERVIEW"))
        val target = hasText("₹321", substring = true)
        val lists = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
        for (i in 0 until lists) {
            if (runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(target) }.isSuccess) break
        }
        waitFor(hasText("₹321", substring = true))
    }

    private fun say(text: String, expect: String?) {
        rule.onNode(hasSetTextAction()).performTextInput(text)
        rule.onNode(hasSetTextAction()).performImeAction()
        if (expect != null) waitFor(hasText(expect, substring = true))
    }

    /** Waits generously (first launch on a CI emulator is slow) and dumps the screen if it fails. */
    private fun waitFor(matcher: androidx.compose.ui.test.SemanticsMatcher, timeoutMs: Long = 30_000) {
        try {
            rule.waitUntilAtLeastOneExists(matcher, timeoutMs)
        } catch (e: Throwable) {
            rule.onRoot().printToLog("JARVIS_TREE")
            throw e
        }
    }

    @Test fun phase2VoiceCommands() {
        waitFor(hasSetTextAction())
        rule.waitForIdle()
        say("I slept 7 hours", "Logged 7 hours of sleep")
        say("add dsa problem two sum easy", "Two sum")
        say("log fuel 450 rupees 4 litres at 12000 km", "Fuel logged")
        say("start a pomodoro", "Pomodoro started")
        say("stop the focus timer", "Focus timer stopped")
    }

    @Test fun developerJsonFormatter() {
        rule.waitUntilAtLeastOneExists(hasSetTextAction(), 10_000)
        // The reply navigates straight to the workspace, so wait for the screen, not the chat text.
        say("open my developer workspace", null)
        waitFor(hasText("Tools"))
        rule.onNodeWithText("Tools").performClick()
        rule.waitUntilAtLeastOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput("{\"b\":1,\"a\":[true]}")
        rule.onNodeWithText("Format").performClick()
        rule.waitUntilAtLeastOneExists(hasText("RESULT"), 10_000)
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
