package com.jarvis.assistant.data.repo

import com.jarvis.assistant.data.db.HealthLogEntity
import com.jarvis.assistant.data.db.LearningItemEntity
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.db.VehicleLogEntity
import com.jarvis.assistant.engine.HealthType
import com.jarvis.assistant.engine.LearningTrack
import com.jarvis.assistant.engine.ProjectInfo
import com.jarvis.assistant.data.db.TransactionEntity
import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.engine.AssistantBackend
import com.jarvis.assistant.engine.NoteInfo
import com.jarvis.assistant.engine.TaskInfo
import com.jarvis.assistant.engine.UndoAction
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/** Connects the deterministic engine's tool registry to the Room-backed repositories. */
@Singleton
class AssistantBackendImpl @Inject constructor(
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
    private val notes: NoteRepository,
    private val memory: MemoryRepository,
    private val focus: FocusRepository,
    private val settings: SettingsRepository,
    private val lifestyle: LifestyleRepository,
    private val adventure: AdventureRepository,
    private val dev: DevRepository,
    private val db: com.jarvis.assistant.data.db.JarvisDatabase,
    private val clock: Clock,
) : AssistantBackend {
    private val zone get() = clock.zone
    private fun LocalDateTime.ms() = toEpochMillis(zone)
    private fun TaskEntity.info() = TaskInfo(id, title, dueAt?.toLocalDateTime(zone), isReminder, priority, completed)

    override suspend fun addReminder(title: String, at: LocalDateTime) =
        tasks.add(TaskEntity(title = title, dueAt = at.ms(), isReminder = true, notify = true))

    override suspend fun addTask(title: String, due: LocalDateTime?, priority: Int) =
        tasks.add(TaskEntity(title = title, dueAt = due?.ms(), isReminder = false, priority = priority, notify = due != null))

    override suspend fun addTransaction(amount: Double, isIncome: Boolean, category: String, note: String?, at: LocalDateTime) =
        finance.add(TransactionEntity(amount = amount, isIncome = isIncome, category = category, note = note.orEmpty(), occurredAt = at.ms()))

    override suspend fun categories() = finance.categoryNames()

    override suspend fun spending(from: LocalDateTime, to: LocalDateTime, category: String?) =
        if (category == null) finance.expenseTotalNow(from.ms(), to.ms()) else finance.expenseTotalFor(category, from.ms(), to.ms())

    override suspend fun income(from: LocalDateTime, to: LocalDateTime) = finance.incomeTotal(from.ms(), to.ms())

    override suspend fun budgetFor(category: String, month: YearMonth) = finance.budget(category)?.monthlyLimit

    override suspend fun budgets(month: YearMonth) = finance.allBudgets().associate { it.category to it.monthlyLimit }

    override suspend fun itemsOn(date: LocalDate) =
        tasks.between(date.atStartOfDay().ms(), date.plusDays(1).atStartOfDay().ms()).map { it.info() }

    override suspend fun upcoming(from: LocalDateTime, to: LocalDateTime) =
        tasks.between(from.ms(), to.ms()).filter { !it.completed }.map { it.info() }

    override suspend fun overdue(now: LocalDateTime) = tasks.overdue(now.ms()).map { it.info() }

    override suspend fun openTasks(limit: Int) = tasks.open(limit).map { it.info() }

    override suspend fun completedOn(date: LocalDate) =
        tasks.completedBetween(date.atStartOfDay().ms(), date.plusDays(1).atStartOfDay().ms()).map { it.info() }

    override suspend fun findOpenTasks(query: String) = tasks.searchOpen(query.trim()).map { it.info() }

    override suspend fun completeTask(id: Long) = tasks.setCompleted(id, true)

    override suspend fun startFocus(minutes: Int, label: String?, pomodoro: Boolean) = focus.start(minutes, label, pomodoro).toLocalDateTime(zone)

    override suspend fun stopFocus() = settings.current().focusSessionId != 0L && run { focus.finish(completed = false); true }

    override suspend fun focusMinutesOn(date: LocalDate) =
        focus.minutesBetween(date.atStartOfDay().ms(), date.plusDays(1).atStartOfDay().ms())

    override suspend fun remember(fact: String) = memory.add(fact)

    override suspend fun recall(query: String?) = memory.search(query).map { "${it.text} (${it.category})" }

    override suspend fun addNote(text: String) = notes.quickNote(text)

    override suspend fun searchNotes(query: String) = notes.search(query).map {
        NoteInfo(it.id, it.title, it.body.replace('\n', ' ').take(80))
    }

    override suspend fun undo(action: UndoAction): Boolean = when (action) {
        is UndoAction.Task -> tasks.delete(action.id)
        is UndoAction.Transaction -> finance.delete(action.id)
        is UndoAction.Memory -> memory.delete(action.id)
        is UndoAction.Note -> notes.delete(action.id)
        is UndoAction.Health -> lifestyle.deleteHealth(action.id)
        is UndoAction.Vehicle -> adventure.deleteVehicle(action.id)
        is UndoAction.Learning -> { dev.deleteLearning(action.id); true }
    }

    override suspend fun userName() = settings.current().userName

    // ------------------------------------------------------------------ Phase 2

    override suspend fun briefingSections() = settings.current().briefingSections

    override suspend fun logHealth(type: HealthType, value: Double?, text: String, at: LocalDateTime) =
        lifestyle.addHealth(HealthLogEntity(type = type.name, at = at.ms(), value = value, text = text))

    override suspend fun markHabit(name: String, date: LocalDate): String? {
        val q = name.trim().lowercase()
        val habits = lifestyle.habitsNow()
        val h = habits.firstOrNull { it.name.equals(q, true) }
            ?: habits.firstOrNull { it.name.lowercase().contains(q) || q.contains(it.name.lowercase()) }
            ?: return null
        lifestyle.setHabitDone(h.id, date, true)
        return h.name
    }

    override suspend fun habitStatus(date: LocalDate) = lifestyle.habitsNow().map { it.name to lifestyle.doneOn(it.id, date) }

    override suspend fun logFuel(amount: Double?, liters: Double?, odometerKm: Double?, at: LocalDateTime) =
        adventure.addVehicleLog(VehicleLogEntity(kind = "FUEL", at = at.ms(), odometerKm = odometerKm, liters = liters, cost = amount), recordExpense = true)

    override suspend fun logOdometer(km: Double, at: LocalDateTime) =
        adventure.addVehicleLog(VehicleLogEntity(kind = "ODOMETER", at = at.ms(), odometerKm = km), recordExpense = false)

    override suspend fun nextServiceDueKm() = adventure.nextServiceDueKm()

    override suspend fun addLearning(track: LearningTrack, title: String, difficulty: String) =
        dev.saveLearning(LearningItemEntity(track = track.name, title = title, difficulty = difficulty, sortOrder = Int.MAX_VALUE / 2))

    override suspend fun studyInProgress() = dev.inProgress(5).map { it.title } +
        tasks.openWithTag("study").map { it.title }

    override suspend fun studyCompletedOn(date: LocalDate) =
        dev.completedBetween(date.atStartOfDay().ms(), date.plusDays(1).atStartOfDay().ms())

    override suspend fun projects(): List<ProjectInfo> {
        val progress = db.dev().projectProgress().first().associateBy { it.projectId }
        return dev.allProjects().map { p ->
            val pr = progress[p.id]
            ProjectInfo(p.name, p.status, pr?.done ?: 0, pr?.total ?: 0, p.deadline?.toLocalDateTime(zone)?.toLocalDate())
        }
    }
}
