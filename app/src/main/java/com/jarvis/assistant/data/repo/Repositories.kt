package com.jarvis.assistant.data.repo

import com.jarvis.assistant.data.db.BudgetEntity
import com.jarvis.assistant.data.db.CategoryEntity
import com.jarvis.assistant.data.db.ChatMessageEntity
import com.jarvis.assistant.data.db.FocusSessionEntity
import com.jarvis.assistant.data.db.JarvisDatabase
import com.jarvis.assistant.data.db.MemoryEntity
import com.jarvis.assistant.data.db.NoteEntity
import com.jarvis.assistant.data.db.SavingsGoalEntity
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.db.TransactionEntity
import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.engine.Categories
import com.jarvis.assistant.system.AlarmScheduler
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

enum class Recurrence(val label: String) { NONE("Does not repeat"), DAILY("Daily"), WEEKLY("Weekly"), MONTHLY("Monthly") }

fun nextOccurrence(from: LocalDateTime, recurrence: Recurrence, after: LocalDateTime): LocalDateTime? {
    if (recurrence == Recurrence.NONE) return null
    var t = from
    do {
        t = when (recurrence) {
            Recurrence.DAILY -> t.plusDays(1)
            Recurrence.WEEKLY -> t.plusWeeks(1)
            Recurrence.MONTHLY -> t.plusMonths(1)
            Recurrence.NONE -> return null
        }
    } while (!t.isAfter(after))
    return t
}

@Singleton
class TaskRepository @Inject constructor(
    private val db: JarvisDatabase,
    private val alarms: AlarmScheduler,
    private val clock: Clock,
    private val events: AppEvents,
) {
    private val dao get() = db.tasks()
    private fun nowMillis() = clock.millis()

    fun observeAll(): Flow<List<TaskEntity>> = dao.observeAll()
    fun observeBetween(from: Long, to: Long) = dao.observeBetween(from, to)
    fun observeOpen(limit: Int) = dao.observeOpen(limit)
    suspend fun get(id: Long) = dao.get(id)

    suspend fun add(task: TaskEntity): Long {
        val id = dao.insert(task)
        schedule(task.copy(id = id))
        return id
    }

    suspend fun update(task: TaskEntity) {
        dao.update(task)
        alarms.cancelTask(task.id)
        schedule(task)
    }

    suspend fun delete(id: Long): Boolean {
        alarms.cancelTask(id)
        db.taskExtras().deleteSubtasks(id)
        return dao.deleteById(id) > 0
    }

    fun subtasks(parentId: Long) = db.taskExtras().subtasks(parentId)
    fun topLevel() = db.taskExtras().topLevel()
    fun subtaskCounts() = db.taskExtras().subtaskCounts()
    suspend fun openWithTag(tag: String) = db.taskExtras().openWithTag(tag.lowercase())
    suspend fun datedTopLevel() = db.taskExtras().datedTopLevel()

    suspend fun setCompleted(id: Long, done: Boolean) {
        val t = dao.get(id) ?: return
        if (done && !t.completed) events.emit(AppEvents.Type.TASK_COMPLETED)
        val recurrence = Recurrence.entries.firstOrNull { it.name == t.recurrence } ?: Recurrence.NONE
        if (done && recurrence != Recurrence.NONE && t.dueAt != null) {
            // Keep a completed record and move the recurring item to its next occurrence.
            dao.insert(t.copy(id = 0, completed = true, completedAt = nowMillis(), recurrence = Recurrence.NONE.name, notify = false))
            val next = nextOccurrence(t.dueAt.toLocalDateTime(clock.zone), recurrence, LocalDateTime.now(clock))
            update(t.copy(dueAt = next?.toEpochMillis(clock.zone)))
            return
        }
        val updated = t.copy(completed = done, completedAt = if (done) nowMillis() else null)
        dao.update(updated)
        if (done) alarms.cancelTask(id) else schedule(updated)
    }

    suspend fun snooze(id: Long, minutes: Long) {
        val t = dao.get(id) ?: return
        update(t.copy(dueAt = nowMillis() + minutes * 60_000, notify = true))
    }

    /** Called after a notification fires: recurring reminders roll forward automatically. */
    suspend fun onFired(task: TaskEntity) {
        val recurrence = Recurrence.entries.firstOrNull { it.name == task.recurrence } ?: Recurrence.NONE
        if (task.isReminder && recurrence != Recurrence.NONE && task.dueAt != null) {
            val next = nextOccurrence(task.dueAt.toLocalDateTime(clock.zone), recurrence, LocalDateTime.now(clock)) ?: return
            update(task.copy(dueAt = next.toEpochMillis(clock.zone)))
        }
    }

    suspend fun rescheduleAll() {
        dao.futureNotifiable(nowMillis()).forEach { schedule(it) }
    }

    private fun schedule(task: TaskEntity) {
        val due = task.dueAt ?: return
        if (task.completed || !task.notify || due <= nowMillis()) return
        alarms.scheduleTask(task.id, due)
    }

    suspend fun between(from: Long, to: Long) = dao.between(from, to)
    suspend fun overdue(now: Long) = dao.overdue(now)
    suspend fun open(limit: Int) = dao.open(limit)
    suspend fun completedBetween(from: Long, to: Long) = dao.completedBetween(from, to)
    suspend fun searchOpen(q: String) = dao.searchOpen(q)
}

@Singleton
class FinanceRepository @Inject constructor(private val db: JarvisDatabase, private val events: AppEvents) {
    val categories: Flow<List<CategoryEntity>> get() = db.categories().observeAll()
    val budgets: Flow<List<BudgetEntity>> get() = db.budgets().observeAll()
    val savings: Flow<List<SavingsGoalEntity>> get() = db.savings().observeAll()

    fun transactionsBetween(from: Long, to: Long) = db.transactions().observeBetween(from, to)
    fun search(q: String) = db.transactions().search(q)
    fun expenseTotal(from: Long, to: Long) = db.transactions().observeExpenseTotal(from, to)
    fun categoryTotals(from: Long, to: Long) = db.transactions().observeCategoryTotals(from, to)

    suspend fun categoryNames(): List<String> = db.categories().all().map { it.name }.ifEmpty { Categories.defaults }
    suspend fun add(tx: TransactionEntity): Long = db.transactions().insert(tx).also { if (!tx.isIncome) events.emit(AppEvents.Type.EXPENSE_ADDED) }
    suspend fun update(tx: TransactionEntity) = db.transactions().update(tx)
    suspend fun delete(id: Long) = db.transactions().deleteById(id) > 0
    suspend fun expenseTotalNow(from: Long, to: Long) = db.transactions().expenseTotal(from, to)
    suspend fun expenseTotalFor(category: String, from: Long, to: Long) = db.transactions().expenseTotalFor(category, from, to)
    suspend fun incomeTotal(from: Long, to: Long) = db.transactions().incomeTotal(from, to)
    suspend fun budget(category: String) = db.budgets().get(category)
    suspend fun allBudgets() = db.budgets().all()
    suspend fun setBudget(category: String, limit: Double?) =
        if (limit == null || limit <= 0) db.budgets().delete(category) else db.budgets().upsert(BudgetEntity(category, limit))
    suspend fun addCategory(name: String, color: Long) = db.categories().insert(CategoryEntity(name.trim(), color, 100))
    suspend fun deleteCategory(name: String) = db.categories().delete(name)
    suspend fun saveGoal(goal: SavingsGoalEntity) = db.savings().upsert(goal)
    suspend fun deleteGoal(id: Long) = db.savings().delete(id)
    suspend fun allTransactions() = db.transactions().all()
    suspend fun insertAll(txs: List<TransactionEntity>) = db.transactions().insertAll(txs)

    suspend fun seedCategoriesIfEmpty() {
        if (db.categories().count() > 0) return
        db.categories().insertAll(Categories.defaults.mapIndexed { i, n -> CategoryEntity(n, PALETTE[i % PALETTE.size], i) })
    }

    companion object {
        val PALETTE = listOf(
            0xFF22D3EEL, 0xFF3B82F6L, 0xFFA855F7L, 0xFF10B981L, 0xFFF59E0BL,
            0xFFEF4444L, 0xFFEC4899L, 0xFF14B8A6L, 0xFF6366F1L, 0xFF94A3B8L,
        )
    }
}

@Singleton
class NoteRepository @Inject constructor(private val db: JarvisDatabase, private val clock: Clock) {
    fun observe(query: String): Flow<List<NoteEntity>> =
        if (query.isBlank()) db.notes().observeAll() else db.notes().observeSearch(query.trim())
    suspend fun get(id: Long) = db.notes().get(id)
    suspend fun save(note: NoteEntity): Long {
        val n = note.copy(updatedAt = clock.millis(), tags = normalizeTags(note.tags))
        return if (n.id == 0L) db.notes().insert(n) else { db.notes().update(n); n.id }
    }
    suspend fun delete(id: Long) = db.notes().delete(id) > 0
    suspend fun search(q: String) = db.notes().search(q)

    /** Creates a note from a single spoken sentence; the first line becomes the title. */
    suspend fun quickNote(text: String): Long {
        val title = text.lineSequence().first().take(60).trim()
        return save(NoteEntity(title = title, body = text, tags = "voice"))
    }

    companion object {
        fun normalizeTags(raw: String) = raw.split(',', ' ', '#')
            .map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().joinToString(",")
    }
}

@Singleton
class MemoryRepository @Inject constructor(private val db: JarvisDatabase, private val clock: Clock) {
    val all: Flow<List<MemoryEntity>> get() = db.memories().observeAll()
    suspend fun add(text: String, category: String = guessCategory(text)) =
        db.memories().insert(MemoryEntity(text = text.trim(), category = category))
    suspend fun update(m: MemoryEntity) = db.memories().update(m.copy(updatedAt = clock.millis()))
    suspend fun delete(id: Long) = db.memories().delete(id) > 0
    suspend fun search(q: String?) = if (q.isNullOrBlank()) db.memories().all() else {
        val words = q.split(' ').filter { it.length > 2 }
        val hits = db.memories().search(q)
        if (hits.isNotEmpty() || words.isEmpty()) hits
        else words.flatMap { db.memories().search(it) }.distinctBy { it.id }
    }
    suspend fun allNow() = db.memories().all()
    suspend fun clear() = db.memories().clear()

    companion object {
        val CATEGORIES = listOf("General", "Preferences", "Career", "Study", "Important dates", "Projects", "Routine", "Travel")
        fun guessCategory(text: String): String {
            val t = text.lowercase()
            return when {
                Regex("\\b(prefer|like|love|hate|favourite|favorite)\\b").containsMatchIn(t) -> "Preferences"
                Regex("\\b(interview|job|career|promotion|resume|salary)\\b").containsMatchIn(t) -> "Career"
                Regex("\\b(study|exam|course|learn|java|spring|dsa)\\b").containsMatchIn(t) -> "Study"
                Regex("\\b(birthday|anniversary|tomorrow|on \\d|date)\\b").containsMatchIn(t) -> "Important dates"
                Regex("\\b(project|repo|app|build)\\b").containsMatchIn(t) -> "Projects"
                Regex("\\b(trip|travel|ride|flight|hotel)\\b").containsMatchIn(t) -> "Travel"
                Regex("\\b(every|daily|routine|morning|evening)\\b").containsMatchIn(t) -> "Routine"
                else -> "General"
            }
        }
    }
}

@Singleton
class ChatRepository @Inject constructor(private val db: JarvisDatabase) {
    fun recent(limit: Int = 150) = db.chat().observeRecent(limit)
    suspend fun add(m: ChatMessageEntity) = db.chat().insert(m)
    suspend fun clear() = db.chat().clear()
}

@Singleton
class FocusRepository @Inject constructor(
    private val db: JarvisDatabase,
    private val settings: SettingsRepository,
    private val alarms: AlarmScheduler,
    private val clock: Clock,
) {
    suspend fun start(minutes: Int, label: String?, pomodoro: Boolean = false): Long {
        finish(completed = false)
        return begin(minutes, label.orEmpty(), if (pomodoro) 1 else 0, onBreak = false)
    }

    private suspend fun begin(minutes: Int, label: String, round: Int, onBreak: Boolean): Long {
        val start = clock.millis()
        val end = start + minutes * 60_000L
        val id = db.focus().insert(FocusSessionEntity(label = if (onBreak) BREAK_LABEL else label, startedAt = start, plannedMinutes = minutes))
        settings.setFocus(end, label, id, minutes, round, onBreak)
        alarms.scheduleFocusEnd(id, end)
        return end
    }

    /**
     * Called when the focus alarm fires. Ends the session and, in Pomodoro mode, starts the
     * next break or work round. Returns the notification title and text.
     */
    suspend fun onAlarm(): Pair<String, String> {
        val s = settings.current()
        val minutes = finish(completed = true)
        if (s.pomodoroRound == 0) {
            return "Focus session complete" to (if (minutes > 0) "Well done. You focused for $minutes minutes." else "Your focus timer has ended.")
        }
        val round = s.pomodoroRound
        return if (!s.pomodoroOnBreak) {
            val breakMin = if (round >= POMODORO_ROUNDS) 15 else 5
            begin(breakMin, s.focusLabel, round, onBreak = true)
            "Round $round of $POMODORO_ROUNDS done" to "Take a $breakMin-minute break. The next round starts automatically."
        } else if (round >= POMODORO_ROUNDS) {
            "Pomodoro complete" to "You finished all $POMODORO_ROUNDS rounds. Nice work."
        } else {
            begin(POMODORO_WORK, s.focusLabel, round + 1, onBreak = false)
            "Break over" to "Round ${round + 1} of $POMODORO_ROUNDS has started: $POMODORO_WORK minutes of focus."
        }
    }

    /** Ends the running session. Returns the minutes focused, or 0 if nothing was running. */
    suspend fun finish(completed: Boolean): Int {
        val s = settings.current()
        if (s.focusSessionId == 0L) return 0
        val session = db.focus().get(s.focusSessionId)
        val now = clock.millis()
        alarms.cancelFocus()
        settings.clearFocus()
        if (session == null) return 0
        db.focus().update(session.copy(endedAt = now, completed = completed))
        return ((now - session.startedAt) / 60_000L).toInt().coerceAtMost(session.plannedMinutes)
    }

    suspend fun restoreAlarm() {
        val s = settings.current()
        if (s.focusSessionId == 0L) return
        if (s.focusEndAt > clock.millis()) alarms.scheduleFocusEnd(s.focusSessionId, s.focusEndAt)
        else finish(completed = true)
    }

    companion object {
        const val BREAK_LABEL = "Break"
        const val POMODORO_ROUNDS = 4
        const val POMODORO_WORK = 25
    }

    suspend fun minutesBetween(from: Long, to: Long): Int = db.focus().between(from, to).filter { it.label != BREAK_LABEL }.sumOf { s ->
        val end = s.endedAt ?: return@sumOf 0
        ((end - s.startedAt) / 60_000L).toInt().coerceAtMost(s.plannedMinutes)
    }
}
