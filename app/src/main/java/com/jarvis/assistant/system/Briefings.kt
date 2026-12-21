package com.jarvis.assistant.system

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.data.repo.TaskRepository
import com.jarvis.assistant.engine.CommandExecutor
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Daily briefing notifications run through WorkManager, so Android decides the exact moment:
 * they usually arrive within a few minutes of the chosen time but are not guaranteed to be exact.
 */
@Singleton
class BriefingScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    private val wm get() = WorkManager.getInstance(context)

    /** [fromWorker] chains after the running job instead of cancelling it. */
    suspend fun reschedule(fromWorker: String? = null) {
        val s = settings.current()
        schedule(MORNING, s.morningBriefing, s.morningTime, fromWorker == MORNING)
        schedule(EVENING, s.eveningBriefing, s.eveningTime, fromWorker == EVENING)
        wm.enqueueUniquePeriodicWork(
            "overdue-check",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<OverdueWorker>(12, TimeUnit.HOURS).build(),
        )
    }

    private fun schedule(kind: String, enabled: Boolean, time: String, append: Boolean) {
        val name = "briefing-$kind"
        if (!enabled) { if (!append) wm.cancelUniqueWork(name); return }
        val t = runCatching { LocalTime.parse(time) }.getOrDefault(LocalTime.of(7, 30))
        val now = LocalDateTime.now(clock)
        var next = now.toLocalDate().atTime(t)
        if (!next.isAfter(now.plusMinutes(if (append) 5 else 0))) next = next.plusDays(1)
        val delay = Duration.between(now, next).toMillis()
        wm.enqueueUniqueWork(
            name, if (append) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BriefingWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("kind" to kind))
                .build(),
        )
    }

    companion object {
        const val MORNING = "morning"
        const val EVENING = "evening"
    }
}

@HiltWorker
class BriefingWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val executor: CommandExecutor,
    private val scheduler: BriefingScheduler,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val kind = inputData.getString("kind") ?: BriefingScheduler.MORNING
        val reply = if (kind == BriefingScheduler.MORNING) executor.morningBriefing() else executor.eveningBriefing()
        Notifications.post(
            applicationContext,
            if (kind == BriefingScheduler.MORNING) 900_101 else 900_102,
            Notifications.CH_BRIEFINGS,
            if (kind == BriefingScheduler.MORNING) "Morning briefing" else "Evening summary",
            (listOf(reply.text) + reply.details.take(6)).joinToString("\n"),
            route = "assistant",
        )
        scheduler.reschedule(fromWorker = kind) // queue tomorrow's run
        return Result.success()
    }
}

@HiltWorker
class OverdueWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val tasks: TaskRepository,
    private val clock: Clock,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val overdue = tasks.overdue(clock.millis())
        if (overdue.isNotEmpty()) {
            Notifications.post(
                applicationContext, 900_201, Notifications.CH_OVERDUE,
                "${overdue.size} overdue task${if (overdue.size == 1) "" else "s"}",
                overdue.take(5).joinToString("\n") { "• ${it.title}" },
                route = "schedule",
            )
        }
        return Result.success()
    }
}
