package com.jarvis.assistant.ai

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

sealed interface EngineState {
    data object Unloaded : EngineState
    data class Loading(val model: String) : EngineState
    data class Ready(val model: String, val info: LoadedModelInfo) : EngineState
    data class Generating(val model: String, val info: LoadedModelInfo) : EngineState
    data class Failed(val message: String) : EngineState
}

data class LoadedModelInfo(val description: String, val params: Long, val bytes: Long, val trainCtx: Int, val ctx: Int, val hasTemplate: Boolean)

data class GenStats(val promptTokens: Int, val generatedTokens: Int, val promptMs: Long, val genMs: Long) {
    val tokensPerSecond: Double get() = if (genMs > 0) generatedTokens * 1000.0 / genMs else 0.0
}

sealed interface GenEvent {
    data class Token(val text: String) : GenEvent
    data class Done(val text: String, val stats: GenStats, val cancelled: Boolean) : GenEvent
    data class Failed(val message: String) : GenEvent
}

/**
 * Owns the single native model instance. All native calls run on one dedicated thread, so the
 * UI never blocks and llama.cpp is never entered concurrently. Guards: free-RAM check before
 * loading, unload on memory pressure, stop on severe thermal status, unload after idle time.
 */
@Singleton
class LlmEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val models: ModelManager,
    private val aiSettings: AiSettingsRepository,
) : ComponentCallbacks2 {
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "jarvis-llm").apply { priority = Thread.NORM_PRIORITY } }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob())
    private val mutex = Mutex()
    private var idleJob: Job? = null

    private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _lastStats = MutableStateFlow<GenStats?>(null)
    val lastStats: StateFlow<GenStats?> = _lastStats.asStateFlow()

    /** Last reason the engine fell back or unloaded itself, shown in the UI. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _thermal = MutableStateFlow(0)
    val thermalStatus: StateFlow<Int> = _thermal.asStateFlow()

    init {
        context.registerComponentCallbacks(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(PowerManager::class.java)
            _thermal.value = pm.currentThermalStatus
            pm.addThermalStatusListener(context.mainExecutor) { status ->
                _thermal.value = status
                if (status >= PowerManager.THERMAL_STATUS_SEVERE) {
                    cancel()
                    scope.launch { unload("Phone is too hot; Advanced AI paused and Standard mode is answering.") }
                }
            }
        }
    }

    val isReady: Boolean get() = _state.value is EngineState.Ready || _state.value is EngineState.Generating

    fun availableMemoryBytes(): Long {
        val am = context.getSystemService(ActivityManager::class.java)
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
    }

    fun totalMemoryBytes(): Long {
        val am = context.getSystemService(ActivityManager::class.java)
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }

    fun tooHot(): Boolean = _thermal.value >= 3 // PowerManager.THERMAL_STATUS_SEVERE

    private fun nativeReady(): String? {
        LlamaBridge.loadLibrary()?.let { return it }
        return try { LlamaBridge.init(context.applicationInfo.nativeLibraryDir); null } catch (e: Throwable) { e.message ?: "Native init failed." }
    }

    /** Loads [fileName] from the models folder. Returns an error message, or null when ready. */
    suspend fun load(fileName: String): String? = mutex.withLock {
        val current = _state.value
        if (current is EngineState.Ready && current.model == fileName) return null
        val file: File = models.fileFor(fileName) ?: return fail("The selected model file is missing. Choose or import a model.")
        if (tooHot()) return fail("Phone is too hot to load a model right now.")
        val s = aiSettings.current()
        val info = runCatching { GgufReader.read(file) }.getOrElse { return fail(it.message ?: "Invalid model file.") }
        val needed = MemoryEstimator.bytes(info, s.contextLength)
        val free = availableMemoryBytes()
        if (needed > free * 0.9) {
            return fail("Not enough free memory: this model needs about ${MemoryEstimator.format(needed)} but ${MemoryEstimator.format(free)} is free. Close other apps, lower the context length, or use a smaller model.")
        }
        _state.value = EngineState.Loading(fileName)
        val err = withContext(dispatcher) {
            nativeReady() ?: run {
                val threads = if (s.threads > 0) s.threads else defaultThreads()
                LlamaBridge.nativeLoad(file.absolutePath, s.contextLength, threads).ifEmpty { null }
            }
        }
        if (err != null) return fail(err)
        val parts = withContext(dispatcher) { LlamaBridge.nativeModelInfo() }.split('|')
        val loaded = LoadedModelInfo(
            description = parts.getOrNull(0).orEmpty(),
            params = parts.getOrNull(1)?.toLongOrNull() ?: 0,
            bytes = parts.getOrNull(2)?.toLongOrNull() ?: 0,
            trainCtx = parts.getOrNull(3)?.toIntOrNull() ?: 0,
            ctx = parts.getOrNull(4)?.toIntOrNull() ?: s.contextLength,
            hasTemplate = parts.getOrNull(5) == "1",
        )
        _state.value = EngineState.Ready(fileName, loaded)
        _notice.value = null
        scheduleIdleUnload()
        Log.i(TAG, "loaded $fileName: $loaded")
        return null
    }

    private fun fail(message: String): String {
        _state.value = EngineState.Failed(message)
        return message
    }

    suspend fun unload(reason: String? = null) {
        LlamaBridge.takeIf { it.isReady }?.nativeCancel()
        mutex.withLock {
            if (LlamaBridge.isReady) withContext(dispatcher) { LlamaBridge.nativeUnload() }
            _state.value = EngineState.Unloaded
            if (reason != null) _notice.value = reason
        }
    }

    fun cancel() {
        if (LlamaBridge.isReady) LlamaBridge.nativeCancel()
    }

    /** Streams a reply for [turns] (role/content pairs, already templated by role). */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun generate(turns: List<ChatTurn>): Flow<GenEvent> = callbackFlow {
        val s = aiSettings.current()
        val job = scope.launch {
            mutex.withLock {
                val ready = _state.value as? EngineState.Ready
                if (ready == null) { trySend(GenEvent.Failed("No model is loaded.")); return@withLock }
                if (tooHot()) { trySend(GenEvent.Failed("Phone is too hot for Advanced AI right now.")); return@withLock }
                idleJob?.cancel()
                _state.value = EngineState.Generating(ready.model, ready.info)
                val full = StringBuilder()
                val result = withContext(dispatcher) {
                    LlamaBridge.nativeGenerate(
                        turns.map { it.role }.toTypedArray(), turns.map { it.content }.toTypedArray(),
                        s.maxTokens, s.temperature, s.topP, s.topK, s.repeatPenalty, -1,
                    ) { bytes ->
                        val piece = String(bytes, Charsets.UTF_8)
                        full.append(piece)
                        trySend(GenEvent.Token(piece))
                    }
                }
                _state.value = EngineState.Ready(ready.model, ready.info)
                scheduleIdleUnload()
                val parts = result.split('|')
                val stats = GenStats(
                    parts.getOrNull(1)?.toIntOrNull() ?: 0, parts.getOrNull(2)?.toIntOrNull() ?: 0,
                    parts.getOrNull(3)?.toLongOrNull() ?: 0, parts.getOrNull(4)?.toLongOrNull() ?: 0,
                )
                _lastStats.value = stats
                val status = parts.firstOrNull().orEmpty()
                when {
                    status == "ok" || status == "context_full" && full.isNotEmpty() -> trySend(GenEvent.Done(full.toString(), stats, cancelled = false))
                    status == "cancelled" -> trySend(GenEvent.Done(full.toString(), stats, cancelled = true))
                    status == "context_full" -> trySend(GenEvent.Failed("The conversation is too long for the model's context window. Increase the context length or clear the conversation."))
                    else -> trySend(GenEvent.Failed(status.removePrefix("error:").ifBlank { "Generation failed." }))
                }
            }
            close()
        }
        awaitClose {
            if (job.isActive) cancel()
        }
    }

    private fun defaultThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        // Snapdragon 7-series: 1-2 prime/performance + big cores; avoid the little cores.
        return (cores - 2).coerceIn(2, 4)
    }

    private fun scheduleIdleUnload() {
        idleJob?.cancel()
        idleJob = scope.launch {
            val minutes = aiSettings.current().idleUnloadMinutes
            if (minutes <= 0) return@launch
            delay(minutes * 60_000L)
            if (_state.value is EngineState.Ready) unload("Model unloaded after $minutes idle minutes to save memory. It reloads automatically when needed.")
        }
    }

    // ---- memory pressure

    override fun onTrimMemory(level: Int) {
        @Suppress("DEPRECATION")
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL && level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && isReady) {
            cancel()
            scope.launch { unload("Android was low on memory, so the model was unloaded. Standard mode is answering.") }
        }
    }

    override fun onLowMemory() {
        if (isReady) { cancel(); scope.launch { unload("Android was low on memory, so the model was unloaded.") } }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {}

    companion object { private const val TAG = "LlmEngine" }
}
