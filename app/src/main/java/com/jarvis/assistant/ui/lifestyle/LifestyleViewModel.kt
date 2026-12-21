package com.jarvis.assistant.ui.lifestyle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.HabitEntity
import com.jarvis.assistant.data.db.HealthLogEntity
import com.jarvis.assistant.data.repo.LifestyleRepository
import com.jarvis.assistant.engine.HealthType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class HabitRow(val habit: HabitEntity, val week: List<Pair<LocalDate, Boolean>>, val streak: Int, val doneThisWeek: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LifestyleViewModel @Inject constructor(
    private val repo: LifestyleRepository,
    private val clock: Clock,
) : ViewModel() {
    val today: LocalDate get() = LocalDate.now(clock)

    val habits: StateFlow<List<HabitRow>> = combine(repo.habits(), repo.habitLogs(LocalDate.now(clock).minusDays(400).toEpochDay())) { hs, logs ->
        val t = LocalDate.now(clock)
        val byHabit = logs.groupBy({ it.habitId }, { it.epochDay }).mapValues { it.value.toHashSet() }
        hs.map { h ->
            val days = byHabit[h.id].orEmpty()
            val week = (6 downTo 0).map { t.minusDays(it.toLong()) }.map { it to (it.toEpochDay() in days) }
            var d = if (t.toEpochDay() in days) t else t.minusDays(1)
            var streak = 0
            while (d.toEpochDay() in days) { streak++; d = d.minusDays(1) }
            val monday = t.minusDays((t.dayOfWeek.value - 1).toLong())
            HabitRow(h, week, streak, days.count { it >= monday.toEpochDay() && it <= t.toEpochDay() })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val type = MutableStateFlow(HealthType.WORKOUT)
    val entries: StateFlow<List<HealthLogEntity>> = type.flatMapLatest { repo.health(it.name, clock.millis() - 180L * 86_400_000) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveHabit(h: HabitEntity) = viewModelScope.launch { repo.saveHabit(h) }
    fun deleteHabit(id: Long) = viewModelScope.launch { repo.deleteHabit(id) }
    fun toggle(habitId: Long, day: LocalDate, done: Boolean) = viewModelScope.launch { repo.setHabitDone(habitId, day, done) }
    fun addEntry(e: HealthLogEntity) = viewModelScope.launch { repo.addHealth(e) }
    fun deleteEntry(id: Long) = viewModelScope.launch { repo.deleteHealth(id) }
}
