package com.jarvis.assistant.ui.assistant

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.ChatMessageEntity
import com.jarvis.assistant.data.prefs.Settings
import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.data.repo.ChatRepository
import com.jarvis.assistant.data.repo.FinanceRepository
import com.jarvis.assistant.engine.AssistantIntent
import com.jarvis.assistant.engine.CommandExecutor
import com.jarvis.assistant.engine.ConversationContext
import com.jarvis.assistant.engine.IntentParser
import com.jarvis.assistant.engine.Outcome
import com.jarvis.assistant.engine.Section
import com.jarvis.assistant.system.DeviceStatus
import com.jarvis.assistant.ui.components.OrbState
import com.jarvis.assistant.voice.ListenState
import com.jarvis.assistant.voice.SpeechController
import com.jarvis.assistant.voice.TtsController
import dagger.hilt.android.lifecycle.HiltViewModel
import android.util.Log
import com.jarvis.assistant.ai.AdvancedAssistant
import com.jarvis.assistant.ai.AdvancedEvent
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.AiSettings
import com.jarvis.assistant.ai.AiSettingsRepository
import com.jarvis.assistant.ai.ChatTurn
import com.jarvis.assistant.ai.LlmEngine
import com.jarvis.assistant.engine.AssistantReply
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "JARVIS"

enum class Phase { IDLE, PROCESSING, SUCCESS, ERROR }

@HiltViewModel
class AssistantViewModel @Inject constructor(
    app: Application,
    private val parser: IntentParser,
    private val executor: CommandExecutor,
    private val chat: ChatRepository,
    private val finance: FinanceRepository,
    private val settingsRepo: SettingsRepository,
    val speech: SpeechController,
    val tts: TtsController,
    private val advanced: AdvancedAssistant,
    val engine: LlmEngine,
    aiSettingsRepo: AiSettingsRepository,
) : AndroidViewModel(app) {

    val settings: StateFlow<Settings> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val messages: StateFlow<List<ChatMessageEntity>> = chat.recent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val online: StateFlow<Boolean> = DeviceStatus.online(app).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val powerSave: StateFlow<Boolean> = DeviceStatus.powerSave(app).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val phase = MutableStateFlow(Phase.IDLE)

    val aiSettings: StateFlow<AiSettings> = aiSettingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AiSettings())

    /** Text the local model has produced so far for the reply being generated, or null. */
    private val _streaming = MutableStateFlow<String?>(null)
    val streaming: StateFlow<String?> = _streaming

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating

    val orbState: StateFlow<OrbState> = combine(phase, speech.state, tts.speaking) { p, l, speaking ->
        when {
            l is ListenState.Listening -> OrbState.LISTENING
            p == Phase.SUCCESS -> OrbState.SUCCESS
            p == Phase.ERROR -> OrbState.ERROR
            p == Phase.PROCESSING -> OrbState.PROCESSING
            speaking -> OrbState.SPEAKING
            else -> OrbState.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, OrbState.IDLE)

    private val _navigation = MutableSharedFlow<Section>(extraBufferCapacity = 4)
    val navigation = _navigation.asSharedFlow()

    private val _statusLine = MutableStateFlow("Standard mode · on-device")
    val statusLine: StateFlow<String> = _statusLine

    private var context = ConversationContext()

    init {
        tts.init()
        viewModelScope.launch {
            speech.state.collect { s ->
                when (s) {
                    is ListenState.Result -> { speech.consume(); submit(s.text) }
                    is ListenState.Error -> {
                        speech.consume()
                        flash(Phase.ERROR)
                        _statusLine.value = s.message
                    }
                    is ListenState.Listening -> _statusLine.value = if (s.partial.isBlank()) "Listening…" else "“${s.partial}”"
                    ListenState.Idle -> {}
                }
            }
        }
    }

    fun submit(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            // Only touch the TTS engine if it is talking; on a cold start the engine may still be binding.
            if (tts.speaking.value) tts.stop()
            phase.value = Phase.PROCESSING
            _statusLine.value = "Processing…"
            Log.i(TAG, "submit: saving user message")
            chat.add(ChatMessageEntity(fromUser = true, text = text))
            val categories = finance.categoryNames()
            val parsed = parser.parse(text, context, categories)
            if (parsed is AssistantIntent.Unknown && aiSettings.value.mode == AiMode.ADVANCED) {
                runAdvanced(text)
                return@launch
            }
            val result = withTimeoutOrNull(15_000) {
                Log.i(TAG, "submit: executing ${parsed::class.simpleName}")
                parsed to executor.execute(parsed, context)
            }
            val (intent, reply) = result ?: (null to AssistantReply("That took too long to process. Please try again.", Outcome.ERROR))
            Log.i(TAG, "submit: reply ready (${reply.outcome})")
            delay(250) // let the processing animation register
            if (intent != null) {
                context = ConversationContext(
                    lastIntent = intent,
                    lastUndo = if (intent is AssistantIntent.Undo) null else reply.undo ?: context.lastUndo,
                )
            }
            chat.add(ChatMessageEntity(fromUser = false, text = reply.text, details = reply.details.joinToString("\n"), outcome = reply.outcome.name))
            Log.i(TAG, "submit: reply saved")
            val s = settings.value
            if (s.speakReplies) tts.speak(reply.text, s.speechLanguage, s.speechRate, s.speechPitch, s.voiceName)
            reply.navigateTo?.let { _navigation.tryEmit(it) }
            _statusLine.value = "Standard mode · on-device"
            when (reply.outcome) {
                Outcome.SUCCESS -> flash(Phase.SUCCESS)
                Outcome.ERROR -> flash(Phase.ERROR)
                Outcome.INFO -> phase.value = Phase.IDLE
            }
        }
    }

    /**
     * Advanced mode: only for requests the deterministic engine didn't recognise. The local model
     * either answers in text or requests one validated tool, which the normal executor performs.
     */
    private suspend fun runAdvanced(text: String) {
        val history = messages.value.takeLast(13).dropLastWhile { it.fromUser && it.text == text }.takeLast(12)
            .map { ChatTurn(if (it.fromUser) "user" else "assistant", it.text) }
        _generating.value = true
        _streaming.value = ""
        var reply: AssistantReply? = null
        var fellBack: String? = null
        try {
            advanced.respond(text, history).collect { ev ->
                when (ev) {
                    is AdvancedEvent.Status -> _statusLine.value = ev.text
                    is AdvancedEvent.Partial -> { _streaming.value = ev.textSoFar; _statusLine.value = "Advanced AI · generating" }
                    is AdvancedEvent.Answer -> {
                        val meta = buildList {
                            add("Advanced AI" + (ev.stats?.let { " · %.1f tokens/s".format(it.tokensPerSecond) } ?: "") + if (ev.cancelled) " · stopped" else "")
                            ev.usedContext.forEach { add("Used ${it.kind}: ${it.title}") }
                        }
                        reply = AssistantReply(ev.text, Outcome.INFO, details = meta)
                        context = ConversationContext(lastIntent = null, lastUndo = context.lastUndo)
                    }
                    is AdvancedEvent.Action -> {
                        _statusLine.value = "Running ${ev.tool}…"
                        val r = executor.execute(ev.intent, context)
                        reply = r.copy(details = r.details + "Advanced AI · used tool ${ev.tool}")
                        context = ConversationContext(lastIntent = ev.intent, lastUndo = r.undo ?: context.lastUndo)
                    }
                    is AdvancedEvent.Fallback -> fellBack = ev.reason
                }
            }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "advanced mode failed", e)
            fellBack = e.message ?: e.javaClass.simpleName
        } finally {
            _generating.value = false
            _streaming.value = null
        }
        val final = reply ?: run {
            val std = executor.execute(AssistantIntent.Unknown(text), context)
            std.copy(details = std.details + "Advanced AI unavailable: ${fellBack ?: "no answer"}. Using Standard mode.")
        }
        chat.add(ChatMessageEntity(fromUser = false, text = final.text, details = final.details.joinToString("\n"), outcome = final.outcome.name))
        val s = settings.value
        if (s.speakReplies) tts.speak(final.text, s.speechLanguage, s.speechRate, s.speechPitch, s.voiceName)
        final.navigateTo?.let { _navigation.tryEmit(it) }
        _statusLine.value = if (fellBack != null) "Standard mode (fallback)" else "Advanced AI · on-device"
        when (final.outcome) {
            Outcome.SUCCESS -> flash(Phase.SUCCESS)
            Outcome.ERROR -> flash(Phase.ERROR)
            Outcome.INFO -> phase.value = Phase.IDLE
        }
    }

    fun stopGenerating() = engine.cancel()

    private fun flash(p: Phase) {
        viewModelScope.launch {
            phase.value = p
            delay(900)
            if (phase.value == p) phase.value = Phase.IDLE
        }
    }

    fun startListening() {
        tts.stop()
        speech.start(settings.value.speechLanguage)
    }

    fun stopListening() = speech.stop()

    fun stopSpeaking() = tts.stop()

    fun clearHistory() = viewModelScope.launch {
        chat.clear()
        context = ConversationContext()
    }

    override fun onCleared() {
        speech.stop()
        tts.stop()
    }
}
