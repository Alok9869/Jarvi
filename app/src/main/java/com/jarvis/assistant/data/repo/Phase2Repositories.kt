package com.jarvis.assistant.data.repo

import com.jarvis.assistant.data.db.ApiRequestEntity
import com.jarvis.assistant.data.db.BookmarkEntity
import com.jarvis.assistant.data.db.ChecklistItemEntity
import com.jarvis.assistant.data.db.HabitEntity
import com.jarvis.assistant.data.db.HabitLogEntity
import com.jarvis.assistant.data.db.HealthLogEntity
import com.jarvis.assistant.data.db.JarvisDatabase
import com.jarvis.assistant.data.db.LearningItemEntity
import com.jarvis.assistant.data.db.MilestoneEntity
import com.jarvis.assistant.data.db.ProjectEntity
import com.jarvis.assistant.data.db.SnippetEntity
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.db.TransactionEntity
import com.jarvis.assistant.data.db.TripEntity
import com.jarvis.assistant.data.db.TripJournalEntity
import com.jarvis.assistant.data.db.VehicleLogEntity
import com.jarvis.assistant.engine.LearningTrack
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** In-process event stream that lets automations react to app events without circular dependencies. */
@Singleton
class AppEvents @Inject constructor() {
    enum class Type { EXPENSE_ADDED, TASK_COMPLETED }
    private val _events = MutableSharedFlow<Type>(extraBufferCapacity = 32)
    val events: SharedFlow<Type> = _events.asSharedFlow()
    fun emit(t: Type) { _events.tryEmit(t) }
}

@Singleton
class DevRepository @Inject constructor(private val db: JarvisDatabase, private val clock: Clock) {
    private val dao get() = db.dev()
    fun projects() = dao.projects()
    fun projectProgress() = dao.projectProgress()
    fun milestones(projectId: Long) = dao.milestones(projectId)
    suspend fun project(id: Long) = dao.project(id)
    suspend fun allProjects() = dao.allProjects()
    suspend fun saveProject(p: ProjectEntity) = dao.upsertProject(p)
    suspend fun deleteProject(id: Long) = dao.deleteProject(id)
    suspend fun saveMilestone(m: MilestoneEntity) = dao.upsertMilestone(m)
    suspend fun deleteMilestone(id: Long) = dao.deleteMilestone(id)
    suspend fun milestonesDueBefore(t: Long) = dao.milestonesDueBefore(t)

    fun learning(track: LearningTrack) = dao.learning(track.name)
    fun trackProgress() = dao.trackProgress()
    suspend fun saveLearning(i: LearningItemEntity) = dao.upsertLearning(i.copy(updatedAt = clock.millis()))
    suspend fun deleteLearning(id: Long) = dao.deleteLearning(id)
    suspend fun inProgress(limit: Int) = dao.inProgress(limit)
    suspend fun completedBetween(from: Long, to: Long) = dao.completedBetween(from, to)

    fun snippets(q: String) = dao.snippets(q.trim())
    suspend fun saveSnippet(s: SnippetEntity) = dao.upsertSnippet(s.copy(updatedAt = clock.millis()))
    suspend fun deleteSnippet(id: Long) = dao.deleteSnippet(id)

    fun bookmarks() = dao.bookmarks()
    suspend fun saveBookmark(b: BookmarkEntity) = dao.upsertBookmark(b.copy(kind = if (b.url.contains("github.com", true)) "GITHUB" else b.kind))
    suspend fun deleteBookmark(id: Long) = dao.deleteBookmark(id)

    fun apiHistory() = dao.apiHistory()
    suspend fun recordApi(r: ApiRequestEntity) { dao.insertApi(r); dao.trimApi() }
    suspend fun clearApiHistory() = dao.clearApi()

    /** Starter roadmaps: generic study topics (not personal data), added once per empty track. */
    suspend fun seedRoadmapsIfEmpty() {
        for ((track, items) in ROADMAPS) {
            if (dao.countTrack(track.name) == 0) {
                dao.insertLearning(items.mapIndexed { i, t -> LearningItemEntity(track = track.name, title = t, sortOrder = i) })
            }
        }
    }

    companion object {
        val ROADMAPS: Map<LearningTrack, List<String>> = mapOf(
            LearningTrack.JAVA to listOf(
                "OOP: classes, interfaces, inheritance", "Collections framework", "Generics", "Exceptions",
                "Streams and lambdas", "Optional", "Concurrency: threads, executors", "CompletableFuture",
                "JVM memory model and GC", "Records, sealed classes, pattern matching", "Virtual threads", "Testing with JUnit 5",
            ),
            LearningTrack.SPRING to listOf(
                "Dependency injection and beans", "Spring Boot auto-configuration", "REST controllers", "Validation",
                "Spring Data JPA", "Transactions", "Exception handling", "Spring Security basics", "JWT authentication",
                "Testing with MockMvc", "Actuator and observability", "Profiles and configuration", "Kafka with Spring",
            ),
            LearningTrack.SYSTEM_DESIGN to listOf(
                "Scalability basics", "Load balancing", "Caching strategies", "Database sharding and replication",
                "CAP theorem", "Consistent hashing", "Message queues (Kafka)", "Rate limiting", "API gateway",
                "Design a URL shortener", "Design a chat system", "Design a news feed",
            ),
            LearningTrack.INTERVIEW to listOf(
                "Tell me about yourself", "Project deep-dive story", "Behavioural: conflict", "Behavioural: failure",
                "Core Java questions", "Spring Boot questions", "SQL questions", "Mock coding interview",
            ),
        )
    }
}

@Singleton
class LifestyleRepository @Inject constructor(private val db: JarvisDatabase, private val clock: Clock) {
    private val dao get() = db.lifestyle()
    fun habits() = dao.habits()
    fun habitLogs(fromDay: Long) = dao.habitLogs(fromDay)
    suspend fun habitsNow() = dao.habitsNow()
    suspend fun saveHabit(h: HabitEntity) = dao.upsertHabit(h)
    suspend fun deleteHabit(id: Long) = dao.deleteHabit(id)
    suspend fun setHabitDone(habitId: Long, day: LocalDate, done: Boolean) {
        if (done) dao.logHabit(HabitLogEntity(habitId, day.toEpochDay())) else dao.unlogHabit(habitId, day.toEpochDay())
    }
    suspend fun doneOn(habitId: Long, day: LocalDate) = dao.logsFor(habitId).any { it.epochDay == day.toEpochDay() }

    /** Consecutive days up to [today] (or yesterday, if today isn't done yet). */
    suspend fun streak(habitId: Long, today: LocalDate): Int {
        val days = dao.logsFor(habitId).map { it.epochDay }.toHashSet()
        var d = if (today.toEpochDay() in days) today else today.minusDays(1)
        var n = 0
        while (d.toEpochDay() in days) { n++; d = d.minusDays(1) }
        return n
    }

    fun health(type: String, from: Long) = dao.health(type, from)
    suspend fun latest(type: String) = dao.latest(type)
    suspend fun healthBetween(type: String, from: Long, to: Long) = dao.healthBetween(type, from, to)
    suspend fun addHealth(h: HealthLogEntity) = dao.insertHealth(h)
    suspend fun deleteHealth(id: Long) = dao.deleteHealth(id) > 0
}

@Singleton
class AdventureRepository @Inject constructor(
    private val db: JarvisDatabase,
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
    private val clock: Clock,
) {
    private val dao get() = db.adventure()
    fun trips() = dao.trips()
    suspend fun trip(id: Long) = dao.trip(id)
    suspend fun saveTrip(t: TripEntity): Long {
        val isNew = t.id == 0L
        val id = dao.upsertTrip(t)
        val realId = if (isNew) id else t.id
        if (isNew) dao.insertChecklist(DEFAULT_CHECKLIST.map { ChecklistItemEntity(tripId = realId, text = it) })
        return realId
    }
    suspend fun deleteTrip(id: Long) = dao.deleteTrip(id)
    fun checklist(tripId: Long) = dao.checklist(tripId)
    suspend fun saveChecklist(i: ChecklistItemEntity) = dao.upsertChecklist(i)
    suspend fun deleteChecklist(id: Long) = dao.deleteChecklist(id)
    fun journal(tripId: Long) = dao.journal(tripId)
    suspend fun saveJournal(j: TripJournalEntity) = dao.upsertJournal(j)
    suspend fun deleteJournal(id: Long) = dao.deleteJournal(id)
    fun tripExpenses(tripId: Long) = dao.tripExpenses(tripId)
    suspend fun addTripExpense(tripId: Long, amount: Double, note: String) =
        finance.add(TransactionEntity(amount = amount, isIncome = false, category = "Travel", note = note, occurredAt = clock.millis(), tripId = tripId))

    fun vehicleLogs() = dao.vehicleLogs()
    suspend fun vehicleLogsNow() = dao.vehicleLogsNow()
    suspend fun maxOdometer() = dao.maxOdometer()
    suspend fun deleteVehicle(id: Long) = dao.deleteVehicle(id) > 0

    /**
     * Saves a motorcycle log entry. Fuel with a cost also records a Petrol expense; a service
     * entry with a next-service date also creates a reminder.
     */
    suspend fun addVehicleLog(v: VehicleLogEntity, recordExpense: Boolean): Long {
        val id = dao.insertVehicle(v)
        if (recordExpense && v.cost != null && v.cost > 0) {
            val category = if (v.kind == "FUEL") "Petrol" else "Motorcycle"
            val note = when (v.kind) {
                "FUEL" -> "Fuel" + (v.liters?.let { " · ${it} L" } ?: "")
                "SERVICE" -> "Motorcycle service"
                else -> "Motorcycle ${v.kind.lowercase()}"
            }
            finance.add(TransactionEntity(amount = v.cost, isIncome = false, category = category, note = note, occurredAt = v.at))
        }
        v.nextServiceAt?.let { at ->
            if (at > clock.millis()) tasks.add(TaskEntity(title = "Motorcycle service due", dueAt = at, isReminder = true, notify = true, tags = "motorcycle"))
        }
        return id
    }

    /** The odometer reading at which the next service is due, from the latest service entry. */
    suspend fun nextServiceDueKm(): Double? = dao.vehicleLogsNow().firstOrNull { it.kind == "SERVICE" && it.nextServiceKm != null }?.nextServiceKm

    companion object {
        val DEFAULT_CHECKLIST = listOf(
            "Helmet", "Riding jacket and gloves", "Driving licence and RC", "Insurance papers", "Phone mount and charger",
            "Puncture kit and pump", "Chain lube", "First-aid kit", "Rain gear", "Water bottle", "Cash and cards",
        )
    }
}
