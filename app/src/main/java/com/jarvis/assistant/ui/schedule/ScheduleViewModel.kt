package com.jarvis.assistant.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.SubtaskCount
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.repo.Recurrence
import com.jarvis.assistant.data.repo.TaskRepository
import com.jarvis.assistant.tools.Ics
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

enum class ScheduleFilter(val label: String) { TODAY("Today"), UPCOMING("Upcoming"), OVERDUE("Overdue"), ALL("All"), DONE("Done") }
enum class ScheduleMode(val label: String) { LIST("List"), DAY("Day"), WEEK("Week"), MONTH("Month") }

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val tasks: TaskRepository,
    private val clock: Clock,
) : ViewModel() {
    val mode = MutableStateFlow(ScheduleMode.LIST)
    val filter = MutableStateFlow(ScheduleFilter.TODAY)
    val tag = MutableStateFlow<String?>(null)
    val date = MutableStateFlow(LocalDate.now(clock))
    val message = MutableStateFlow<String?>(null)

    val all: StateFlow<List<TaskEntity>> = tasks.topLevel().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val subtaskCounts: StateFlow<Map<Long, SubtaskCount>> = tasks.subtaskCounts().map { l -> l.associateBy { it.parentId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val tags: StateFlow<List<String>> = all.map { l ->
        l.flatMap { it.tags.split(',') }.map { it.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val items: StateFlow<List<TaskEntity>> = combine(all, filter, tag) { list, f, t ->
        val zone: ZoneId = clock.zone
        val now = clock.millis()
        val today = LocalDate.now(clock)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val tagged = if (t == null) list else list.filter { it.tags.split(',').contains(t) }
        when (f) {
            ScheduleFilter.TODAY -> tagged.filter { !it.completed && it.dueAt != null && it.dueAt in start until end }
            ScheduleFilter.UPCOMING -> tagged.filter { !it.completed && (it.dueAt == null || it.dueAt >= end) }
            ScheduleFilter.OVERDUE -> tagged.filter { !it.completed && it.dueAt != null && it.dueAt < now && !it.isReminder }
            ScheduleFilter.ALL -> tagged.filter { !it.completed }
            ScheduleFilter.DONE -> tagged.filter { it.completed }.sortedByDescending { it.completedAt }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Items grouped by date, including the future occurrences of recurring items within the range. */
    fun byDate(list: List<TaskEntity>, from: LocalDate, toExclusive: LocalDate): Map<LocalDate, List<TaskEntity>> {
        val out = mutableMapOf<LocalDate, MutableList<TaskEntity>>()
        for (t in list) {
            val due = t.dueAt?.toLocalDateTime(clock.zone) ?: continue
            val rec = Recurrence.entries.firstOrNull { it.name == t.recurrence } ?: Recurrence.NONE
            var d = due
            var guard = 0
            while (d.toLocalDate().isBefore(toExclusive) && guard++ < 400) {
                if (!d.toLocalDate().isBefore(from)) out.getOrPut(d.toLocalDate()) { mutableListOf() } += t
                d = when (rec) {
                    Recurrence.NONE -> break
                    Recurrence.DAILY -> d.plusDays(1)
                    Recurrence.WEEKLY -> d.plusWeeks(1)
                    Recurrence.MONTHLY -> d.plusMonths(1)
                }
            }
        }
        return out.mapValues { e -> e.value.sortedBy { it.dueAt?.toLocalDateTime(clock.zone)?.toLocalTime() } }
    }

    fun subtasks(parentId: Long): Flow<List<TaskEntity>> = tasks.subtasks(parentId)

    fun save(t: TaskEntity) = viewModelScope.launch { if (t.id == 0L) tasks.add(t) else tasks.update(t) }
    fun toggle(t: TaskEntity) = viewModelScope.launch { tasks.setCompleted(t.id, !t.completed) }
    fun delete(t: TaskEntity) = viewModelScope.launch { tasks.delete(t.id) }
    fun addSubtask(parent: TaskEntity, title: String) = viewModelScope.launch {
        tasks.add(TaskEntity(title = title, parentId = parent.id, notify = false, tags = parent.tags))
    }

    suspend fun exportIcs(): String {
        val events = tasks.datedTopLevel().filter { !it.completed }.map { t ->
            val start = t.dueAt!!.toLocalDateTime(clock.zone)
            Ics.Event(
                uid = "task-${t.id}@jarvis.local", summary = t.title, description = t.notes,
                start = start, allDay = start.toLocalTime() == LocalTime.of(23, 59),
                frequency = t.recurrence.takeIf { it != "NONE" },
            )
        }
        return Ics.export(events, LocalDateTime.now(clock))
    }

    fun importIcs(text: String) = viewModelScope.launch {
        val events = runCatching { Ics.parse(text) }.getOrElse { message.value = "Couldn't read that calendar file."; return@launch }
        val now = LocalDateTime.now(clock)
        var n = 0
        for (e in events) {
            val at = if (e.allDay) e.start.toLocalDate().atTime(9, 0) else e.start
            if (at.isBefore(now.minusDays(30)) && e.frequency == null) continue // skip old one-off events
            tasks.add(
                TaskEntity(
                    title = e.summary.take(200), notes = e.description.take(2_000), dueAt = at.toEpochMillis(clock.zone),
                    isReminder = true, recurrence = e.frequency ?: "NONE", notify = at.isAfter(now), tags = "imported",
                ),
            )
            n++
        }
        message.value = if (n == 0) "No upcoming events found in that file." else "Imported $n event${if (n == 1) "" else "s"} as reminders."
    }
}
