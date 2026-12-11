package com.ritmo.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.LocalDateTime
import java.time.ZoneId

object WorkoutReminderScheduler {
    private const val PREFS = "workout_reminders"
    private const val ENABLED = "enabled"
    private const val ACTION_REMIND = "com.ritmo.app.REMIND_NEXT_WORKOUT"
    private const val CHANNEL_ID = "ritmo_workout_reminders"
    private const val NOTIFICATION_ID = 4212

    fun enabled(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ENABLED, enabled).apply()
        scheduleNext(context)
    }

    fun scheduleNext(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = reminderPendingIntent(context, null)
        alarmManager.cancel(pending)
        if (!enabled(context)) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return

        val now = LocalDateTime.now()
        val next = WorkoutData.timeline(context).firstOrNull { scheduled ->
            val time = scheduled.workout.time.takeIf { it.isNotBlank() }?.let { runCatching { java.time.LocalTime.parse(it) }.getOrNull() } ?: return@firstOrNull false
            scheduled.date.atTime(time).isAfter(now)
        } ?: return
        val workout = next.workout
        val time = java.time.LocalTime.parse(workout.time)
        val trigger = next.date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(context, WorkoutReminderReceiver::class.java).setAction(ACTION_REMIND)
            .putExtra("date", next.date.toString()).putExtra("time", workout.time)
            .putExtra("title", workout.title).putExtra("category", workout.category)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, reminderPendingIntent(context, intent))
    }

    internal fun showReminder(context: Context, intent: Intent) {
        if (!enabled(context)) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return

        val date = runCatching { java.time.LocalDate.parse(intent.getStringExtra("date")) }.getOrNull() ?: return
        val title = intent.getStringExtra("title") ?: return
        val time = intent.getStringExtra("time") ?: return
        val category = intent.getStringExtra("category").orEmpty()
        val plannedWorkout = WorkoutData.day(context, date).firstOrNull { it.title == title && it.time == time && it.category == category }
        if (plannedWorkout == null) {
            scheduleNext(context)
            return
        }

        createChannel(context)
        val open = Intent(context, WorkoutActivity::class.java)
            .putExtra(WorkoutActivity.EXTRA_OPEN_DATE, date.toString())
            .putExtra(WorkoutActivity.EXTRA_OPEN_TITLE, title)
        val contentIntent = PendingIntent.getActivity(context, NOTIFICATION_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val message = "$category · $time"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_ritmo)
            .setContentTitle(WorkoutPresentation.displayTitle(plannedWorkout))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$category: $title. Hora planificada: $time."))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        WorkoutWidget.refresh(context)
        scheduleNext(context)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Recordatorios de entrenamiento", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisos opcionales con la próxima sesión de entrenamiento y su hora."
            })
        }
    }

    private fun reminderPendingIntent(context: Context, intent: Intent?): PendingIntent {
        val value = intent ?: Intent(context, WorkoutReminderReceiver::class.java).setAction(ACTION_REMIND)
        return PendingIntent.getBroadcast(context, NOTIFICATION_ID, value, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

class WorkoutReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = WorkoutReminderScheduler.showReminder(context, intent)
}
