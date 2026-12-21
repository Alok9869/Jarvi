package com.jarvis.assistant.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.repo.TaskRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class ScheduleFilter(val label: String) { TODAY("Today"), UPCOMING("Upcoming"), OVERDUE("Overdue"), ALL("All"), DONE("Done") }

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val tasks: TaskRepository,
    private val clock: Clock,
) : ViewModel() {
    val filter = MutableStateFlow(ScheduleFilter.TODAY)

    val items: StateFlow<List<TaskEntity>> = combine(tasks.observeAll(), filter) { all, f ->
        val zone: ZoneId = clock.zone
        val now = clock.millis()
        val today = LocalDate.now(clock)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        when (f) {
            ScheduleFilter.TODAY -> all.filter { !it.completed && it.dueAt != null && it.dueAt in start until end }
            ScheduleFilter.UPCOMING -> all.filter { !it.completed && (it.dueAt == null || it.dueAt >= end) }
            ScheduleFilter.OVERDUE -> all.filter { !it.completed && it.dueAt != null && it.dueAt < now && !it.isReminder }
            ScheduleFilter.ALL -> all.filter { !it.completed }
            ScheduleFilter.DONE -> all.filter { it.completed }.sortedByDescending { it.completedAt }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(t: TaskEntity) = viewModelScope.launch { if (t.id == 0L) tasks.add(t) else tasks.update(t) }
    fun toggle(t: TaskEntity) = viewModelScope.launch { tasks.setCompleted(t.id, !t.completed) }
    fun delete(t: TaskEntity) = viewModelScope.launch { tasks.delete(t.id) }
}
