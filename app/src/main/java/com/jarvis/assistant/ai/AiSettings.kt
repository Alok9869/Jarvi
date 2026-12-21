package com.jarvis.assistant.ai

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.aiStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_ai")

enum class AiMode(val label: String) { STANDARD("Standard"), ADVANCED("Advanced AI") }

data class AiSettings(
    val mode: AiMode = AiMode.STANDARD,
    /** File name inside the private models folder. */
    val activeModel: String = "",
    val contextLength: Int = 2048,
    val maxTokens: Int = 256,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val repeatPenalty: Float = 1.1f,
    /** 0 = automatic. */
    val threads: Int = 0,
    val useRetrieval: Boolean = true,
    val allowTools: Boolean = true,
    /** Free the model's memory after this many idle minutes (0 = keep loaded). */
    val idleUnloadMinutes: Int = 5,
)

@Singleton
class AiSettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private object K {
        val mode = stringPreferencesKey("mode")
        val active = stringPreferencesKey("active_model")
        val ctx = intPreferencesKey("context_length")
        val maxTokens = intPreferencesKey("max_tokens")
        val temp = floatPreferencesKey("temperature")
        val topP = floatPreferencesKey("top_p")
        val topK = intPreferencesKey("top_k")
        val repeat = floatPreferencesKey("repeat_penalty")
        val threads = intPreferencesKey("threads")
        val retrieval = booleanPreferencesKey("use_retrieval")
        val tools = booleanPreferencesKey("allow_tools")
        val idle = intPreferencesKey("idle_unload")
    }

    val settings: Flow<AiSettings> = context.aiStore.data.map { p ->
        val d = AiSettings()
        AiSettings(
            mode = AiMode.entries.firstOrNull { it.name == p[K.mode] } ?: d.mode,
            activeModel = p[K.active] ?: d.activeModel,
            contextLength = p[K.ctx] ?: d.contextLength,
            maxTokens = p[K.maxTokens] ?: d.maxTokens,
            temperature = p[K.temp] ?: d.temperature,
            topP = p[K.topP] ?: d.topP,
            topK = p[K.topK] ?: d.topK,
            repeatPenalty = p[K.repeat] ?: d.repeatPenalty,
            threads = p[K.threads] ?: d.threads,
            useRetrieval = p[K.retrieval] ?: d.useRetrieval,
            allowTools = p[K.tools] ?: d.allowTools,
            idleUnloadMinutes = p[K.idle] ?: d.idleUnloadMinutes,
        )
    }

    suspend fun current() = settings.first()
    suspend fun setMode(v: AiMode) = context.aiStore.edit { it[K.mode] = v.name }
    suspend fun setActiveModel(v: String) = context.aiStore.edit { it[K.active] = v }
    suspend fun setContextLength(v: Int) = context.aiStore.edit { it[K.ctx] = v }
    suspend fun setMaxTokens(v: Int) = context.aiStore.edit { it[K.maxTokens] = v }
    suspend fun setTemperature(v: Float) = context.aiStore.edit { it[K.temp] = v }
    suspend fun setTopP(v: Float) = context.aiStore.edit { it[K.topP] = v }
    suspend fun setThreads(v: Int) = context.aiStore.edit { it[K.threads] = v }
    suspend fun setUseRetrieval(v: Boolean) = context.aiStore.edit { it[K.retrieval] = v }
    suspend fun setAllowTools(v: Boolean) = context.aiStore.edit { it[K.tools] = v }
    suspend fun setIdleUnload(v: Int) = context.aiStore.edit { it[K.idle] = v }
    suspend fun clear() = context.aiStore.edit { it.clear() }
}
