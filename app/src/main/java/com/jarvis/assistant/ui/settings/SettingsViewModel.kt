package com.jarvis.assistant.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.MemoryEntity
import com.jarvis.assistant.data.prefs.AccentTheme
import com.jarvis.assistant.data.prefs.DashboardWidget
import com.jarvis.assistant.data.prefs.QuickAction
import com.jarvis.assistant.data.prefs.Settings
import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.data.repo.DataPortability
import com.jarvis.assistant.data.repo.MemoryRepository
import com.jarvis.assistant.system.AlarmScheduler
import com.jarvis.assistant.system.BriefingScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val memory: MemoryRepository,
    private val portability: DataPortability,
    private val briefings: BriefingScheduler,
    val alarms: AlarmScheduler,
) : ViewModel() {
    val settings: StateFlow<Settings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val memories: StateFlow<List<MemoryEntity>> = memory.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val message = MutableStateFlow<String?>(null)

    private fun io(block: suspend () -> Unit) = viewModelScope.launch { block() }

    fun setUserName(v: String) = io { repo.setUserName(v) }
    fun setLanguage(v: String) = io { repo.setSpeechLanguage(v); repo.setVoiceName("") }
    fun setRate(v: Float) = io { repo.setSpeechRate(v) }
    fun setPitch(v: Float) = io { repo.setSpeechPitch(v) }
    fun setVoice(v: String) = io { repo.setVoiceName(v) }
    fun setSpeak(v: Boolean) = io { repo.setSpeakReplies(v) }
    fun setAccent(v: AccentTheme) = io { repo.setAccent(v) }
    fun setIntensity(v: Float) = io { repo.setAnimationIntensity(v) }
    fun setLowPower(v: Boolean) = io { repo.setLowPower(v) }
    fun setAutoLowPower(v: Boolean) = io { repo.setAutoLowPower(v) }
    fun setHaptics(v: Boolean) = io { repo.setHaptics(v) }
    fun setStartupSound(v: Boolean) = io { repo.setStartupSound(v) }
    fun setImmersive(v: Boolean) = io { repo.setImmersive(v) }

    fun moveWidget(w: DashboardWidget, delta: Int) = io {
        val list = settings.value.dashboardOrder.toMutableList()
        val i = list.indexOf(w)
        val j = (i + delta).coerceIn(0, list.lastIndex)
        if (i >= 0 && i != j) { list.removeAt(i); list.add(j, w); repo.setDashboardOrder(list) }
    }
    fun toggleWidget(w: DashboardWidget) = io {
        val hidden = settings.value.dashboardHidden
        repo.setDashboardHidden(if (w in hidden) hidden - w else hidden + w)
    }
    fun toggleQuickAction(a: QuickAction) = io {
        val cur = settings.value.quickActions
        repo.setQuickActions(if (a in cur) cur - a else cur + a)
    }

    fun toggleBriefingSection(key: String) = io {
        val cur = settings.value.briefingSections
        repo.setBriefingSections(if (key in cur) cur - key else cur + key)
    }
    fun setMorning(enabled: Boolean, time: String) = io { repo.setMorningBriefing(enabled, time); briefings.reschedule() }
    fun setEvening(enabled: Boolean, time: String) = io { repo.setEveningBriefing(enabled, time); briefings.reschedule() }

    fun addMemory(text: String, category: String) = io { if (text.isNotBlank()) memory.add(text, category) }
    fun updateMemory(m: MemoryEntity) = io { memory.update(m) }
    fun deleteMemory(id: Long) = io { memory.delete(id) }
    fun deleteAllMemories() = io { memory.clear(); message.value = "All memories deleted." }

    suspend fun memoriesJson() = portability.memoriesJson()
    suspend fun backupJson() = portability.backupJson()
    fun restore(text: String) = io {
        message.value = runCatching { portability.restoreJson(text) }.fold({ "Restored $it records." }, { "Restore failed: ${it.message}" })
    }
    fun deleteEverything() = io {
        portability.deleteEverything()
        briefings.reschedule()
        message.value = "All JARVIS data on this device has been deleted."
    }
}
