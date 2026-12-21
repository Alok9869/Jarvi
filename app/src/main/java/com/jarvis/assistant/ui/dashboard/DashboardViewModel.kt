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

data class DashboardState(
    val today: List<TaskEntity> = emptyList(),
    val open: List<TaskEntity> = emptyList(),
    val monthSpent: Double = 0.0,
    val categoryTotals: List<CategoryTotal> = emptyList(),
    val budgets: List<BudgetEntity> = emptyList(),
    val savings: List<SavingsGoalEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val tasks: TaskRepository,
    finance: FinanceRepository,
    notes: NoteRepository,
    private val focus: FocusRepository,
    settingsRepo: SettingsRepository,
    clock: Clock,
) : ViewModel() {
    private val today = LocalDate.now(clock)
    private val dayStart = today.startMillis(clock.zone)
    private val dayEnd = today.plusDays(1).startMillis(clock.zone)
    private val monthStart = today.withDayOfMonth(1).startMillis(clock.zone)
    private val monthEnd = today.withDayOfMonth(1).plusMonths(1).startMillis(clock.zone)

    val settings: StateFlow<Settings> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    val state: StateFlow<DashboardState> = combine(
        tasks.observeBetween(dayStart, dayEnd),
        tasks.observeOpen(8),
        finance.expenseTotal(monthStart, monthEnd),
        finance.categoryTotals(monthStart, monthEnd),
        combine(finance.budgets, finance.savings, notes.observe("").map { it.take(4) }) { b, s, n -> Triple(b, s, n) },
    ) { todayItems, open, spent, totals, (b, s, n) ->
        DashboardState(todayItems, open, spent, totals, b, s, n)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    fun toggleDone(task: TaskEntity) = viewModelScope.launch { tasks.setCompleted(task.id, !task.completed) }
    fun stopFocus() = viewModelScope.launch { focus.finish(completed = false) }

    fun visibleWidgets(s: Settings): List<DashboardWidget> = s.dashboardOrder.filter { it !in s.dashboardHidden }
}
