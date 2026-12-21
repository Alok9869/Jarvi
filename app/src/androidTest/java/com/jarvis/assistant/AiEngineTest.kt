package com.jarvis.assistant

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToLog
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jarvis.assistant.ai.AiEntryPoint
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.ChatTurn
import com.jarvis.assistant.ai.EngineState
import com.jarvis.assistant.ai.GenEvent
import com.jarvis.assistant.ai.GgufReader
import com.jarvis.assistant.ai.LlamaBridge
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs the real llama.cpp engine on the device/emulator with a tiny random-weight model
 * (generated in CI by tools/make_tiny_model.py and packaged as a test asset). The model's text is
 * meaningless; the test checks loading, streaming, cancellation, fallback and the UI flow.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AiEngineTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instr = InstrumentationRegistry.getInstrumentation()
    private val app = instr.targetContext.applicationContext
    private val deps = EntryPointAccessors.fromApplication(app, AiEntryPoint::class.java)
    private val modelName = "tiny-test-model.gguf"

    @Before fun installModel(): Unit = runBlocking {
        val dest = File(deps.models().dir, modelName)
        instr.context.assets.open(modelName).use { i -> dest.outputStream().use { i.copyTo(it) } }
        deps.models().refresh()
        deps.aiSettings().setActiveModel(modelName)
        deps.aiSettings().setContextLength(512)
        deps.aiSettings().setMaxTokens(24)
    }

    @After fun reset(): Unit = runBlocking {
        deps.engine().unload()
        deps.aiSettings().setMode(AiMode.STANDARD)
    }

    @Test fun nativeEngineLoadsStreamsAndCancels(): Unit = runBlocking {
        val info = GgufReader.read(File(deps.models().dir, modelName))
        assertEquals("llama", info.architecture)

        assertNull(deps.engine().load(modelName))
        assertTrue(deps.engine().state.value is EngineState.Ready)
        assertTrue(LlamaBridge.nativeSystemInfo().isNotBlank())

        val events = deps.engine().generate(listOf(ChatTurn("system", "You are JARVIS."), ChatTurn("user", "Hello 😀 नमस्ते"))).toList()
        val tokens = events.filterIsInstance<GenEvent.Token>()
        val done = events.last() as GenEvent.Done
        assertTrue("streamed ${tokens.size} chunks", tokens.isNotEmpty())
        assertEquals(tokens.joinToString("") { it.text }, done.text)
        assertTrue(done.stats.generatedTokens in 1..24)

        // Cancel mid-generation from another thread.
        deps.aiSettings().setMaxTokens(100_000)
        Thread { Thread.sleep(150); deps.engine().cancel() }.start()
        val cancelled = deps.engine().generate(listOf(ChatTurn("user", "Write a very long story."))).toList().last()
        assertTrue("cancelled: $cancelled", cancelled is GenEvent.Done && cancelled.cancelled)

        deps.engine().unload()
        assertTrue(deps.engine().state.value is EngineState.Unloaded)
    }

    @Test fun advancedModeAnswersUnknownRequestsInTheUi() {
        runBlocking { deps.aiSettings().setMode(AiMode.ADVANCED) }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor(hasSetTextAction())
            compose.onNode(hasSetTextAction()).performTextInput("tell me something interesting about the ocean")
            compose.onNode(hasSetTextAction()).performImeAction()
            // The reply bubble carries an "Advanced AI · x tokens/s" detail line once the model finishes.
            waitFor(hasText("Advanced AI ·", substring = true), 60_000)
            // A recognised command still goes to the deterministic engine, even in Advanced mode.
            compose.onNode(hasSetTextAction()).performTextInput("add 77 rupees for food")
            compose.onNode(hasSetTextAction()).performImeAction()
            waitFor(hasText("Added ₹77 for food", substring = true))
        }
    }

    private fun waitFor(m: androidx.compose.ui.test.SemanticsMatcher, timeout: Long = 30_000) {
        try { compose.waitUntilAtLeastOneExists(m, timeout) } catch (e: Throwable) { compose.onRoot().printToLog("JARVIS_TREE"); throw e }
    }
}
