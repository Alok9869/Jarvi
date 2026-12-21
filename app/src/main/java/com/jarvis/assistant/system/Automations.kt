package com.jarvis.assistant.system

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jarvis.assistant.data.db.AutomationEntity
import com.jarvis.assistant.data.db.AutomationRunEntity
import com.jarvis.assistant.data.db.JarvisDatabase
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.repo.AppEvents
import com.jarvis.assistant.data.repo.DevRepository
import com.jarvis.assistant.data.repo.FinanceRepository
import com.jarvis.assistant.data.repo.TaskRepository
import com.jarvis.assistant.engine.CommandExecutor
import com.jarvis.assistant.engine.Money
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.IsoFields
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class TriggerType(val label: String) {
    DAILY_AT("Every day at a time"),
    WEEKLY_AT("Every week on a day and time"),
    EXPENSE_ADDED("When an expense is recorded"),
    TASK_COMPLETED("When a task is completed"),
    DEADLINE_WITHIN("When a deadline is approaching"),
}

enum class ConditionType(val label: String) {
    NONE("Always"),
    OPEN_TASKS_TAGGED("Only if tasks with a tag are still open"),
    SPENT_TODAY_OVER("Only if today's spending is over an amount"),
    BUDGET_USED_OVER("Only if a budget is used beyond a percentage"),
}

enum class ActionType(val label: String) {
    NOTIFY("Show a notification"),
    MORNING_BRIEFING("Morning briefing notification"),
    EVENING_BRIEFING("Evening summary notification"),
    FINANCE_SUMMARY("Weekly finance summary"),
    STUDY_REMINDER("Study reminder"),
    CREATE_TASK("Create a task for today"),
}

/** Ready-made automations offered in the builder. */
object AutomationTemplates {
    val all: List<AutomationEntity> = listOf(
        AutomationEntity(name = "Morning briefing", triggerType = "DAILY_AT", triggerParam = "07:30", actionType = "MORNING_BRIEFING"),
        AutomationEntity(name = "Evening study reminder", triggerType = "DAILY_AT", triggerParam = "20:00", conditionType = "OPEN_TASKS_TAGGED", conditionParam = "study", actionType = "STUDY_REMINDER"),
        AutomationEntity(name = "Weekly finance summary", triggerType = "WEEKLY_AT", triggerParam = "7 20:00", actionType = "FINANCE_SUMMARY"),
        AutomationEntity(name = "Deadline in 24 hours", triggerType = "DEADLINE_WITHIN", triggerParam = "24", actionType = "NOTIFY", actionParam = "Deadline approaching"),
        AutomationEntity(name = "Budget alert at 90%", triggerType = "EXPENSE_ADDED", conditionType = "BUDGET_USED_OVER", conditionParam = "90", actionType = "NOTIFY", actionParam = "Budget alert"),
        AutomationEntity(name = "Evening summary", triggerType = "DAILY_AT", triggerParam = "21:30", actionType = "EVENING_BRIEFING"),
    )
}

/**
 * Runs user automations: trigger → condition → validated action. Time-based automations are
 * checked by a WorkManager job every 15 minutes, so they fire within roughly 15 minutes of the
 * chosen time, not exactly. [AutomationEntity.lastRunKey] prevents a second run in the same
 * period, and a mutex prevents overlapping checks.
 */
@Singleton
class AutomationEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: JarvisDatabase,
    private val executor: CommandExecutor,
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
    private val dev: DevRepository,
    private val clock: Clock,
) {
    private val dao get() = db.automations()
    private val mutex = Mutex()

    fun schedule() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "automations", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AutomationWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    suspend fun checkScheduled() = mutex.withLock {
        val now = LocalDateTime.now(clock)
        for (a in dao.enabled()) {
            when (a.triggerType) {
                "DAILY_AT" -> {
                    val t = parseTime(a.triggerParam) ?: continue
                    val key = now.toLocalDate().toString()
                    if (!now.toLocalTime().isBefore(t) && a.lastRunKey != key) run(a, key)
                }
                "WEEKLY_AT" -> {
                    val parts = a.triggerParam.split(' ')
                    val dow = parts.getOrNull(0)?.toIntOrNull() ?: continue
                    val t = parseTime(parts.getOrNull(1).orEmpty()) ?: continue
                    val key = "${now.get(IsoFields.WEEK_BASED_YEAR)}-W${now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
                    val due = now.dayOfWeek.value > dow || (now.dayOfWeek.value == dow && !now.toLocalTime().isBefore(t))
                    if (due && a.lastRunKey != key) run(a, key)
                }
                "DEADLINE_WITHIN" -> {
                    val hours = a.triggerParam.toLongOrNull() ?: 24
                    val upcoming = tasks.between(now.toEpochMillis(clock.zone), now.plusHours(hours).toEpochMillis(clock.zone))
                        .filter { !it.completed && !it.isReminder }
                    val milestones = dev.milestonesDueBefore(now.plusHours(hours).toEpochMillis(clock.zone))
                        .filter { (it.dueAt ?: 0) > now.toEpochMillis(clock.zone) }
                    val already = a.lastRunKey.split(',').filter { it.isNotBlank() }.toSet()
                    val fresh = upcoming.filter { "t${it.id}" !in already } to milestones.filter { "m${it.id}" !in already }
                    if (fresh.first.isEmpty() && fresh.second.isEmpty()) continue
                    val names = fresh.first.map { "${it.title} (${it.dueAt?.toLocalDateTime(clock.zone)?.toLocalDate()})" } +
                        fresh.second.map { "Milestone: ${it.title}" }
                    val keys = (already + fresh.first.map { "t${it.id}" } + fresh.second.map { "m${it.id}" }).toList().takeLast(60)
                    run(a, keys.joinToString(","), extra = names)
                }
            }
        }
        dao.trimRuns()
    }

    suspend fun onEvent(type: AppEvents.Type) = mutex.withLock {
        for (a in dao.enabledByTrigger(type.name)) run(a, a.lastRunKey, extra = emptyList(), event = true)
        dao.trimRuns()
    }

    /** Runs an automation immediately from the builder's "Test" button. */
    suspend fun runNow(a: AutomationEntity) = mutex.withLock { run(a, a.lastRunKey, extra = emptyList(), event = true, test = true) }

    private suspend fun run(a: AutomationEntity, key: String, extra: List<String> = emptyList(), event: Boolean = false, test: Boolean = false) {
        try {
            val condition = checkCondition(a)
            if (condition == null) {
                log(a, "SKIPPED", "Condition not met: ${ConditionType.entries.firstOrNull { it.name == a.conditionType }?.label ?: a.conditionType}")
                if (!event) dao.setLastRunKey(a.id, key) // don't keep re-checking the same period
                return
            }
            val message = perform(a, condition + extra)
            if (!event || test) dao.setLastRunKey(a.id, if (test) a.lastRunKey else key)
            log(a, "SUCCESS", (if (test) "Test run: " else "") + message)
        } catch (e: Exception) {
            log(a, "ERROR", e.message ?: e.javaClass.simpleName)
        }
    }

    /** Returns detail lines if the condition holds, or null if it doesn't. */
    private suspend fun checkCondition(a: AutomationEntity): List<String>? {
        val now = LocalDateTime.now(clock)
        return when (a.conditionType) {
            "OPEN_TASKS_TAGGED" -> {
                val tag = a.conditionParam.ifBlank { "study" }
                val open = tasks.openWithTag(tag).map { it.title }
                val learning = if (tag == "study") dev.inProgress(5).map { "${it.title} (${it.track.lowercase().replace('_', ' ')})" } else emptyList()
                (open + learning).takeIf { it.isNotEmpty() }
            }
            "SPENT_TODAY_OVER" -> {
                val limit = a.conditionParam.toDoubleOrNull() ?: return null
                val start = now.toLocalDate().atStartOfDay()
                val spent = finance.expenseTotalNow(start.toEpochMillis(clock.zone), start.plusDays(1).toEpochMillis(clock.zone))
                if (spent > limit) listOf("Spent today: ${Money.format(spent)} (limit ${Money.format(limit)})") else null
            }
            "BUDGET_USED_OVER" -> {
                val pct = a.conditionParam.toDoubleOrNull() ?: 90.0
                val m = YearMonth.from(now)
                val from = m.atDay(1).atStartOfDay().toEpochMillis(clock.zone)
                val to = m.plusMonths(1).atDay(1).atStartOfDay().toEpochMillis(clock.zone)
                val over = finance.allBudgets().mapNotNull { b ->
                    val spent = finance.expenseTotalFor(b.category, from, to)
                    val used = spent / b.monthlyLimit * 100
                    if (used >= pct) "${b.category}: ${used.toInt()}% used (${Money.format(spent)} of ${Money.format(b.monthlyLimit)})" else null
                }
                over.takeIf { it.isNotEmpty() }
            }
            else -> emptyList()
        }
    }

    private suspend fun perform(a: AutomationEntity, details: List<String>): String {
        val notifId = 910_000 + (a.id % 10_000).toInt()
        fun notify(title: String, lines: List<String>) =
            Notifications.post(context, notifId, Notifications.CH_BRIEFINGS, title, lines.joinToString("\n").ifBlank { title })
        return when (a.actionType) {
            "NOTIFY" -> {
                val title = a.actionParam.ifBlank { a.name }
                notify(title, details)
                "Notified: $title" + if (details.isNotEmpty()) " (${details.size} item${if (details.size == 1) "" else "s"})" else ""
            }
            "MORNING_BRIEFING", "EVENING_BRIEFING", "FINANCE_SUMMARY" -> {
                val r = when (a.actionType) {
                    "MORNING_BRIEFING" -> executor.morningBriefing()
                    "EVENING_BRIEFING" -> executor.eveningBriefing()
                    else -> executor.financeSummary()
                }
                notify(a.name, listOf(r.text) + r.details.take(6))
                r.text
            }
            "STUDY_REMINDER" -> {
                val items = details.ifEmpty { dev.inProgress(5).map { it.title } }
                notify(a.actionParam.ifBlank { "Time to study" }, items.ifEmpty { listOf("No open study items. Pick something from your learning tracker.") })
                "Study reminder with ${items.size} item${if (items.size == 1) "" else "s"}"
            }
            "CREATE_TASK" -> {
                val title = a.actionParam.ifBlank { a.name }
                val due = LocalDateTime.now(clock).toLocalDate().atTime(LocalTime.of(23, 59))
                tasks.add(TaskEntity(title = title, dueAt = due.toEpochMillis(clock.zone), notify = false, tags = "automation"))
                "Created task: $title"
            }
            else -> throw IllegalArgumentException("Unknown action ${a.actionType}")
        }
    }

    private suspend fun log(a: AutomationEntity, status: String, message: String) {
        dao.insertRun(AutomationRunEntity(automationId = a.id, at = clock.millis(), status = status, message = message.take(300)))
    }

    companion object {
        fun parseTime(s: String): LocalTime? = runCatching { LocalTime.parse(s.trim()) }.getOrNull()
    }
}

@HiltWorker
class AutomationWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val engine: AutomationEngine,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        engine.checkScheduled()
        return Result.success()
    }
}
