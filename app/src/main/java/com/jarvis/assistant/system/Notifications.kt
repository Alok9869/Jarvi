package com.jarvis.assistant.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R

object Notifications {
    const val CH_REMINDERS = "reminders"
    const val CH_FOCUS = "focus"
    const val CH_BRIEFINGS = "briefings"
    const val CH_OVERDUE = "overdue"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_REMINDERS, "Reminders and tasks", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminders you set and task due times"
                },
                NotificationChannel(CH_FOCUS, "Focus timer", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Focus session completion"
                },
                NotificationChannel(CH_BRIEFINGS, "Briefings", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Morning and evening briefings"
                },
                NotificationChannel(CH_OVERDUE, "Overdue tasks", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Daily note about overdue tasks"
                },
            ),
        )
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun openAppIntent(context: Context, requestCode: Int, route: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            route?.let { putExtra(MainActivity.EXTRA_ROUTE, it) }
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun post(
        context: Context,
        id: Int,
        channel: String,
        title: String,
        text: String,
        route: String? = null,
        actions: List<NotificationCompat.Action> = emptyList(),
    ) {
        if (!canPost(context)) return
        val b = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setColor(0xFF22D3EE.toInt())
            .setContentIntent(openAppIntent(context, id, route))
            .setPriority(if (channel == CH_REMINDERS || channel == CH_FOCUS) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
        actions.forEach { b.addAction(it) }
        try {
            NotificationManagerCompat.from(context).notify(id, b.build())
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)
}
