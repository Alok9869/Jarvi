package com.jarvis.assistant.ui.ai

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.AiSettings
import com.jarvis.assistant.ai.AiSettingsRepository
import com.jarvis.assistant.ai.CatalogModel
import com.jarvis.assistant.ai.EngineState
import com.jarvis.assistant.ai.LlamaBridge
import com.jarvis.assistant.ai.LlmEngine
import com.jarvis.assistant.ai.ModelManager
import com.jarvis.assistant.ai.TransferState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AiViewModel @Inject constructor(
    val models: ModelManager,
    val engine: LlmEngine,
    private val repo: AiSettingsRepository,
) : ViewModel() {
    val settings: StateFlow<AiSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AiSettings())

    /** Transfer state per catalog id, or "import" for the file picker. */
    private val _transfers = MutableStateFlow<Map<String, TransferState>>(emptyMap())
    val transfers: StateFlow<Map<String, TransferState>> = _transfers.asStateFlow()
    private val jobs = mutableMapOf<String, Job>()

    val message = MutableStateFlow<String?>(null)
    val freeRam = MutableStateFlow(0L)
    val totalRam = MutableStateFlow(0L)
    val freeStorage = MutableStateFlow(0L)
    val systemInfo = MutableStateFlow<String?>(null)

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        models.refresh()
        freeRam.value = engine.availableMemoryBytes()
        totalRam.value = engine.totalMemoryBytes()
        freeStorage.value = models.freeBytes()
        if (LlamaBridge.isReady) systemInfo.value = runCatching { LlamaBridge.nativeSystemInfo() }.getOrNull()
    }

    private fun track(key: String, start: () -> kotlinx.coroutines.flow.Flow<TransferState>, onDone: suspend (String) -> Unit) {
        jobs[key]?.cancel()
        jobs[key] = viewModelScope.launch {
            start().collect { st ->
                _transfers.value = _transfers.value + (key to st)
                when (st) {
                    is TransferState.Finished -> { onDone(st.fileName); _transfers.value = _transfers.value - key; refresh() }
                    is TransferState.Failed -> message.value = st.message
                    else -> {}
                }
            }
        }
    }

    fun import(uri: Uri) = track("import", { models.import(uri) }) { name ->
        if (settings.value.activeModel.isBlank()) repo.setActiveModel(name)
        message.value = "Imported $name."
    }

    fun download(m: CatalogModel) = track(m.id, { models.download(m) }) { name ->
        if (settings.value.activeModel.isBlank()) repo.setActiveModel(name)
        message.value = "${m.name} is ready."
    }

    fun cancelTransfer(key: String) {
        jobs.remove(key)?.cancel()
        _transfers.value = _transfers.value - key
    }

    fun clearFailure(key: String) { _transfers.value = _transfers.value - key }

    fun setActive(name: String) = viewModelScope.launch {
        if (settings.value.activeModel != name && engine.isReady) engine.unload()
        repo.setActiveModel(name)
    }

    fun load() = viewModelScope.launch {
        val name = settings.value.activeModel
        if (name.isBlank()) { message.value = "Choose a model first."; return@launch }
        engine.load(name)?.let { message.value = it } ?: run { message.value = "Model loaded." }
        refresh()
    }

    fun unload() = viewModelScope.launch { engine.unload(); refresh() }

    fun delete(name: String) = viewModelScope.launch {
        val st = engine.state.value
        if ((st is EngineState.Ready && st.model == name) || (st is EngineState.Generating && st.model == name)) engine.unload()
        models.delete(name)
        if (settings.value.activeModel == name) {
            repo.setActiveModel(models.installed.value.firstOrNull { it.info != null }?.fileName.orEmpty())
            if (models.installed.value.none { it.info != null }) repo.setMode(AiMode.STANDARD)
        }
        refresh()
    }

    fun setMode(mode: AiMode) = viewModelScope.launch {
        if (mode == AiMode.ADVANCED && settings.value.activeModel.isBlank()) { message.value = "Import or download a model first."; return@launch }
        repo.setMode(mode)
        if (mode == AiMode.STANDARD) engine.unload()
    }

    /** Changing context length or threads needs a reload, so unload and let the next request reload. */
    fun setContextLength(v: Int) = viewModelScope.launch { repo.setContextLength(v); if (engine.isReady) engine.unload("Context length changed; the model will reload on the next request.") }
    fun setThreads(v: Int) = viewModelScope.launch { repo.setThreads(v); if (engine.isReady) engine.unload("Thread count changed; the model will reload on the next request.") }
    fun setMaxTokens(v: Int) = viewModelScope.launch { repo.setMaxTokens(v) }
    fun setTemperature(v: Float) = viewModelScope.launch { repo.setTemperature(v) }
    fun setTopP(v: Float) = viewModelScope.launch { repo.setTopP(v) }
    fun setRetrieval(v: Boolean) = viewModelScope.launch { repo.setUseRetrieval(v) }
    fun setTools(v: Boolean) = viewModelScope.launch { repo.setAllowTools(v) }
    fun setIdleUnload(v: Int) = viewModelScope.launch { repo.setIdleUnload(v) }
}
