package com.jarvis.assistant.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.BudgetEntity
import com.jarvis.assistant.data.db.NoteEntity
import com.jarvis.assistant.data.db.SavingsGoalEntity
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.prefs.DashboardWidget
import com.jarvis.assistant.data.prefs.Settings
import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.data.repo.FinanceRepository
import com.jarvis.assistant.data.repo.FocusRepository
import com.jarvis.assistant.data.repo.NoteRepository
import com.jarvis.assistant.data.repo.TaskRepository
import com.jarvis.assistant.data.db.CategoryTotal
import com.jarvis.assistant.util.startMillis
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class HabitToday(val id: Long, val name: String, val done: Boolean)
data class ProjectSummary(val name: String, val done: Int, val total: Int, val deadline: Long?)

data class DashboardState(
    val today: List<TaskEntity> = emptyList(),
    val open: List<TaskEntity> = emptyList(),
    val monthSpent: Double = 0.0,
    val categoryTotals: List<CategoryTotal> = emptyList(),
    val budgets: List<BudgetEntity> = emptyList(),
    val savings: List<SavingsGoalEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
    val habits: List<HabitToday> = emptyList(),
    val projects: List<ProjectSummary> = emptyList(),
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val tasks: TaskRepository,
    finance: FinanceRepository,
    notes: NoteRepository,
    private val focus: FocusRepository,
    private val lifestyle: com.jarvis.assistant.data.repo.LifestyleRepository,
    dev: com.jarvis.assistant.data.repo.DevRepository,
    settingsRepo: SettingsRepository,
    clock: Clock,
) : ViewModel() {
    private val today = LocalDate.now(clock)
    private val dayStart = today.startMillis(clock.zone)
    private val dayEnd = today.plusDays(1).startMillis(clock.zone)
    private val monthStart = today.withDayOfMonth(1).startMillis(clock.zone)
    private val monthEnd = today.withDayOfMonth(1).plusMonths(1).startMillis(clock.zone)

    val settings: StateFlow<Settings> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    private val habitsToday = combine(lifestyle.habits(), lifestyle.habitLogs(today.toEpochDay())) { hs, logs ->
        val done = logs.filter { it.epochDay == today.toEpochDay() }.map { it.habitId }.toSet()
        hs.map { HabitToday(it.id, it.name, it.id in done) }
    }
    private val activeProjects = combine(dev.projects(), dev.projectProgress()) { ps, pr ->
        val byId = pr.associateBy { it.projectId }
        ps.filter { it.status == "ACTIVE" }.take(4).map { ProjectSummary(it.name, byId[it.id]?.done ?: 0, byId[it.id]?.total ?: 0, it.deadline) }
    }

    val state: StateFlow<DashboardState> = combine(
        combine(tasks.observeBetween(dayStart, dayEnd), tasks.observeOpen(8)) { a, b -> a to b },
        combine(finance.expenseTotal(monthStart, monthEnd), finance.categoryTotals(monthStart, monthEnd)) { a, b -> a to b },
        combine(finance.budgets, finance.savings, notes.observe("").map { it.take(4) }) { b, s, n -> Triple(b, s, n) },
        habitsToday,
        activeProjects,
    ) { (todayItems, open), (spent, totals), (b, s, n), habits, projects ->
        DashboardState(todayItems, open, spent, totals, b, s, n, habits, projects)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    fun toggleHabit(h: HabitToday) = viewModelScope.launch { lifestyle.setHabitDone(h.id, today, !h.done) }

    fun toggleDone(task: TaskEntity) = viewModelScope.launch { tasks.setCompleted(task.id, !task.completed) }
    fun stopFocus() = viewModelScope.launch { focus.finish(completed = false) }

    fun visibleWidgets(s: Settings): List<DashboardWidget> = s.dashboardOrder.filter { it !in s.dashboardHidden }
}
