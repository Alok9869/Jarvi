package com.jarvis.assistant.ui.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.CategoryTotal
import com.jarvis.assistant.data.db.SavingsGoalEntity
import com.jarvis.assistant.data.db.TransactionEntity
import com.jarvis.assistant.data.repo.DataPortability
import com.jarvis.assistant.data.repo.FinanceRepository
import com.jarvis.assistant.util.startMillis
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject

data class MonthSummary(
    val month: YearMonth,
    val transactions: List<TransactionEntity> = emptyList(),
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val byCategory: List<CategoryTotal> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FinanceViewModel @Inject constructor(
    private val finance: FinanceRepository,
    private val portability: DataPortability,
    private val clock: Clock,
) : ViewModel() {
    val month = MutableStateFlow(YearMonth.now(clock))
    val query = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)

    private fun bounds(m: YearMonth) = m.atDay(1).startMillis(clock.zone) to m.plusMonths(1).atDay(1).startMillis(clock.zone)

    val summary: StateFlow<MonthSummary> = month.flatMapLatest { m ->
        val (from, to) = bounds(m)
        combine(finance.transactionsBetween(from, to), finance.categoryTotals(from, to)) { txs, cats ->
            MonthSummary(
                m, txs,
                income = txs.filter { it.isIncome }.sumOf { it.amount },
                expense = txs.filter { !it.isIncome }.sumOf { it.amount },
                byCategory = cats,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthSummary(YearMonth.now(clock)))

    /** Expense totals for the six months ending at the selected month (oldest first). */
    val trend: StateFlow<List<Pair<YearMonth, Double>>> = combine(month, summary) { m, _ -> m }.flatMapLatest { m ->
        flow {
            emit((5 downTo 0).map { back ->
                val ym = m.minusMonths(back.toLong())
                val (f, t) = bounds(ym)
                ym to finance.expenseTotalNow(f, t)
            })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val searchResults: StateFlow<List<TransactionEntity>> = query.flatMapLatest { q ->
        if (q.isBlank()) flow { emit(emptyList()) } else finance.search(q.trim())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories = finance.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val budgets = finance.budgets.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val goals = finance.savings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun shiftMonth(delta: Long) { month.value = month.value.plusMonths(delta) }
    fun save(tx: TransactionEntity) = viewModelScope.launch { if (tx.id == 0L) finance.add(tx) else finance.update(tx) }
    fun delete(tx: TransactionEntity) = viewModelScope.launch { finance.delete(tx.id) }
    fun setBudget(category: String, limit: Double?) = viewModelScope.launch { finance.setBudget(category, limit) }
    fun addCategory(name: String) = viewModelScope.launch {
        if (name.isNotBlank()) finance.addCategory(name.trim().replaceFirstChar { it.uppercase() }, FinanceRepository.PALETTE[categories.value.size % FinanceRepository.PALETTE.size])
    }
    fun deleteCategory(name: String) = viewModelScope.launch { finance.deleteCategory(name); finance.setBudget(name, null) }
    fun saveGoal(g: SavingsGoalEntity) = viewModelScope.launch { finance.saveGoal(g) }
    fun deleteGoal(id: Long) = viewModelScope.launch { finance.deleteGoal(id) }

    suspend fun exportCsv(): String = portability.transactionsCsv()
    fun importCsv(text: String) = viewModelScope.launch {
        val r = runCatching { portability.importTransactionsCsv(text) }
        message.value = r.fold({ "Imported ${it.imported} transactions" + if (it.skipped > 0) ", skipped ${it.skipped} unreadable rows." else "." }, { "Import failed: ${it.message}" })
    }
}
