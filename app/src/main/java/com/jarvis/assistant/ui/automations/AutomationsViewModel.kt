package com.jarvis.assistant.ui.automations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.AutomationEntity
import com.jarvis.assistant.data.db.JarvisDatabase
import com.jarvis.assistant.system.AutomationEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AutomationsViewModel @Inject constructor(
    private val db: JarvisDatabase,
    private val engine: AutomationEngine,
) : ViewModel() {
    val automations = db.automations().automations().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val runs = db.automations().runs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(a: AutomationEntity) = viewModelScope.launch {
        // Editing resets the duplicate-run key so a changed schedule can fire in the current period.
        db.automations().upsert(a.copy(lastRunKey = ""))
        engine.schedule()
    }
    fun setEnabled(a: AutomationEntity, on: Boolean) = viewModelScope.launch { db.automations().upsert(a.copy(enabled = on)) }
    fun delete(id: Long) = viewModelScope.launch { db.automations().delete(id) }
    fun test(a: AutomationEntity) = viewModelScope.launch { engine.runNow(a) }
}
