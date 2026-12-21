package com.jarvis.assistant.system

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.data.repo.FocusRepository
import com.jarvis.assistant.data.repo.TaskRepository
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toLocalDateTime
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Receivers obtain dependencies through an entry point rather than field injection. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReceiverEntryPoint {
    fun tasks(): TaskRepository
    fun focus(): FocusRepository
    fun briefings(): BriefingScheduler
}

private fun Context.deps() = EntryPointAccessors.fromApplication(applicationContext, ReceiverEntryPoint::class.java)

class AlarmReceiver : BroadcastReceiver() {
    private lateinit var tasks: TaskRepository
    private lateinit var focus: FocusRepository

    override fun onReceive(context: Context, intent: Intent) {
        context.deps().let { tasks = it.tasks(); focus = it.focus() }
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_TASK_DUE -> onTaskDue(context, id)
                    ACTION_MARK_DONE -> {
                        tasks.setCompleted(id, true)
                        Notifications.cancel(context, notificationId(id))
                    }
                    ACTION_SNOOZE -> {
                        tasks.snooze(id, minutes = 10)
                        Notifications.cancel(context, notificationId(id))
                    }
                    ACTION_FOCUS_END -> {
                        val minutes = focus.finish(completed = true)
                        Notifications.post(
                            context, FOCUS_NOTIFICATION, Notifications.CH_FOCUS,
                            "Focus session complete",
                            if (minutes > 0) "Well done. You focused for $minutes minutes." else "Your focus timer has ended.",
                        )
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun onTaskDue(context: Context, id: Long) {
        val task = tasks.get(id) ?: return
        if (task.completed) return
        val whenText = task.dueAt?.toLocalDateTime()?.format(Fmt.time) ?: ""
        val title = if (task.isReminder) "Reminder" else "Task due"
        Notifications.post(
            context, notificationId(id), Notifications.CH_REMINDERS,
            "$title · $whenText", task.title, route = "schedule",
            actions = listOf(
                action(context, R.drawable.ic_stat_jarvis, "Done", ACTION_MARK_DONE, id, 1),
                action(context, R.drawable.ic_stat_jarvis, "Snooze 10 min", ACTION_SNOOZE, id, 2),
            ),
        )
        tasks.onFired(task)
    }

    private fun action(context: Context, icon: Int, label: String, action: String, id: Long, slot: Int): NotificationCompat.Action {
        val i = Intent(context, AlarmReceiver::class.java).apply { this.action = action; putExtra(EXTRA_ID, id) }
        val pi = PendingIntent.getBroadcast(context, (id * 10 + slot).toInt(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action(icon, label, pi)
    }

    companion object {
        const val ACTION_TASK_DUE = "com.jarvis.assistant.TASK_DUE"
        const val ACTION_MARK_DONE = "com.jarvis.assistant.MARK_DONE"
        const val ACTION_SNOOZE = "com.jarvis.assistant.SNOOZE"
        const val ACTION_FOCUS_END = "com.jarvis.assistant.FOCUS_END"
        const val EXTRA_ID = "id"
        const val FOCUS_NOTIFICATION = 900_001
        fun notificationId(taskId: Long) = (taskId % 800_000).toInt() + 1000
    }
}

/** Restores alarms after reboot, app update or clock/time-zone changes. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val deps = context.deps()
        val tasks = deps.tasks()
        val focus = deps.focus()
        val briefings = deps.briefings()
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                tasks.rescheduleAll()
                focus.restoreAlarm()
                briefings.reschedule()
            } finally {
                pending.finish()
            }
        }
    }
}
