package com.jarvis.assistant.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules reminder and focus alarms. Uses exact alarms when the user has granted them;
 * otherwise falls back to inexact alarms, which Android may delay by several minutes.
 */
@Singleton
class AlarmScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    private val am = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    fun scheduleTask(taskId: Long, atMillis: Long) =
        schedule(pending(AlarmReceiver.ACTION_TASK_DUE, taskId.toInt(), taskId), atMillis)

    fun cancelTask(taskId: Long) {
        am.cancel(pending(AlarmReceiver.ACTION_TASK_DUE, taskId.toInt(), taskId))
    }

    fun scheduleFocusEnd(sessionId: Long, atMillis: Long) =
        schedule(pending(AlarmReceiver.ACTION_FOCUS_END, FOCUS_REQUEST, sessionId), atMillis)

    fun cancelFocus() {
        am.cancel(pending(AlarmReceiver.ACTION_FOCUS_END, FOCUS_REQUEST, 0))
    }

    private fun schedule(pi: PendingIntent, atMillis: Long) {
        try {
            if (canScheduleExact()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }

    private fun pending(action: String, requestCode: Int, id: Long): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmReceiver.EXTRA_ID, id)
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        const val FOCUS_REQUEST = Int.MAX_VALUE - 7
    }
}
