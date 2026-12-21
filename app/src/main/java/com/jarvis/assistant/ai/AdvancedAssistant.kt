package com.jarvis.assistant.ai

import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.data.repo.FinanceRepository
import com.jarvis.assistant.data.repo.MemoryRepository
import com.jarvis.assistant.data.repo.NoteRepository
import com.jarvis.assistant.engine.AssistantIntent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AdvancedEvent {
    /** Text the user should see appear while the model writes. */
    data class Partial(val textSoFar: String) : AdvancedEvent
    data class Status(val text: String) : AdvancedEvent
    data class Answer(val text: String, val stats: GenStats?, val cancelled: Boolean, val usedContext: List<ContextDoc>) : AdvancedEvent
    /** The model asked for a validated action; the deterministic executor performs it. */
    data class Action(val intent: AssistantIntent, val tool: String) : AdvancedEvent
    /** Advanced mode couldn't answer; the caller falls back to Standard mode. */
    data class Fallback(val reason: String) : AdvancedEvent
}

@Singleton
class AdvancedAssistant @Inject constructor(
    private val engine: LlmEngine,
    private val aiSettings: AiSettingsRepository,
    private val settings: SettingsRepository,
    private val notes: NoteRepository,
    private val memory: MemoryRepository,
    private val finance: FinanceRepository,
    private val clock: Clock,
) {
    fun respond(userText: String, history: List<ChatTurn>): Flow<AdvancedEvent> = flow {
        val ai = aiSettings.current()
        if (ai.activeModel.isBlank()) { emit(AdvancedEvent.Fallback("No model selected. Choose one in Settings → Advanced AI.")); return@flow }
        if (engine.tooHot()) { emit(AdvancedEvent.Fallback("Phone is too hot for Advanced AI right now.")); return@flow }
        if (!engine.isReady) {
            emit(AdvancedEvent.Status("Loading model…"))
            engine.load(ai.activeModel)?.let { emit(AdvancedEvent.Fallback(it)); return@flow }
        }
        val nCtx = (engine.state.value as? EngineState.Ready)?.info?.ctx ?: ai.contextLength

        val docs = if (ai.useRetrieval) retrieve(userText) else emptyList()
        val categories = finance.categoryNames()
        val tools = ToolRegistry(clock) { categories }
        val turns = PromptBuilder(tools).build(
            userMessage = userText, history = history, context = docs, now = LocalDateTime.now(clock),
            userName = settings.current().userName, nCtx = nCtx, maxReplyTokens = ai.maxTokens, allowTools = ai.allowTools,
        )

        emit(AdvancedEvent.Status("Thinking…"))
        val sb = StringBuilder()
        var final: GenEvent? = null
        engine.generate(turns).collect { ev ->
            when (ev) {
                is GenEvent.Token -> {
                    sb.append(ev.text)
                    val shown = sb.toString().trimStart()
                    // Hold back anything that looks like the start of a tool call.
                    if (!shown.startsWith("<") && !shown.startsWith("{")) emit(AdvancedEvent.Partial(ToolCallParser.stripMarkup(shown)))
                }
                else -> final = ev
            }
        }
        when (val f = final) {
            is GenEvent.Failed -> emit(AdvancedEvent.Fallback(f.message))
            is GenEvent.Done -> {
                if (ai.allowTools && !f.cancelled) {
                    when (val p = ToolCallParser.parse(f.text)) {
                        is ToolCallParser.Parsed.Call -> when (val v = tools.validate(p.call)) {
                            is ToolCallResult.Valid -> { emit(AdvancedEvent.Action(v.intent, v.tool)); return@flow }
                            is ToolCallResult.Invalid -> {
                                emit(AdvancedEvent.Answer("I wanted to use ${v.tool ?: "a tool"} but the request wasn't valid: ${v.reason} Please say it another way.", f.stats, false, docs))
                                return@flow
                            }
                        }
                        is ToolCallParser.Parsed.Malformed -> {
                            emit(AdvancedEvent.Answer("I couldn't complete that action (${p.reason}). Please rephrase.", f.stats, false, docs))
                            return@flow
                        }
                        ToolCallParser.Parsed.None -> {}
                    }
                }
                val text = ToolCallParser.stripMarkup(f.text).trim()
                emit(AdvancedEvent.Answer(text.ifBlank { if (f.cancelled) "(stopped)" else "I don't have an answer for that." }, f.stats, f.cancelled, docs))
            }
            else -> emit(AdvancedEvent.Fallback("The model stopped unexpectedly."))
        }
    }

    /** Candidate notes/memories via indexed LIKE lookups, then ranked locally with BM25. */
    private suspend fun retrieve(query: String): List<ContextDoc> {
        val terms = Retriever.terms(query).sortedByDescending { it.length }.take(5)
        if (terms.isEmpty()) return emptyList()
        val noteDocs = terms.flatMap { notes.search(it) }.distinctBy { it.id }.take(60)
            .map { ContextDoc("n${it.id}", "note", it.title, it.body) }
        val memDocs = memory.allNow().take(200).map { ContextDoc("m${it.id}", "memory", it.category, it.text) }
        return Retriever.search(query, noteDocs + memDocs, limit = 4)
    }
}
