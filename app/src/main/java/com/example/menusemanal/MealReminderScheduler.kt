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

object MealReminderScheduler {
    private const val PREFS = "meal_reminders"
    private const val ENABLED = "enabled"
    private const val ACTION_REMIND = "com.ritmo.app.REMIND_NEXT_MEAL"
    private const val CHANNEL_ID = "ritmo_meal_reminders"
    private const val NOTIFICATION_ID = 4211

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
        val next = PlanData.history(context).firstOrNull { scheduled ->
            val time = runCatching { java.time.LocalTime.parse(scheduled.meal.time) }.getOrNull() ?: return@firstOrNull false
            scheduled.date.atTime(time).isAfter(now)
        } ?: return
        val meal = next.meal
        val trigger = next.date.atTime(java.time.LocalTime.parse(meal.time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(context, MealReminderReceiver::class.java).setAction(ACTION_REMIND)
            .putExtra("date", next.date.toString()).putExtra("time", meal.time)
            .putExtra("name", meal.name).putExtra("slot", meal.slot)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, reminderPendingIntent(context, intent))
    }

    internal fun showReminder(context: Context, intent: Intent) {
        if (!enabled(context)) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return

        val date = runCatching { java.time.LocalDate.parse(intent.getStringExtra("date")) }.getOrNull()
        val name = intent.getStringExtra("name") ?: return
        val time = intent.getStringExtra("time") ?: return
        val slot = intent.getStringExtra("slot")?.takeIf { it.isNotBlank() } ?: "lunch"
        val isStillPlanned = date?.let { plannedDate ->
            PlanData.day(context, plannedDate).any { it.name == name && it.time == time }
        } ?: false
        if (!isStillPlanned) {
            scheduleNext(context)
            return
        }

        createChannel(context)
        val open = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_DATE, date.toString())
        val contentIntent = PendingIntent.getActivity(context, NOTIFICATION_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val message = "${MealMoments.labelFor(slot)} · planificada para las $time"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_ritmo)
            .setContentTitle(name)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${MealMoments.labelFor(slot)}: $name. Hora planificada: $time."))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        MenuWidget.refresh(context)
        scheduleNext(context)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Recordatorios de comidas", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisos opcionales con la siguiente comida planificada y su hora."
            })
        }
    }

    private fun reminderPendingIntent(context: Context, intent: Intent?): PendingIntent {
        val value = intent ?: Intent(context, MealReminderReceiver::class.java).setAction(ACTION_REMIND)
        return PendingIntent.getBroadcast(context, NOTIFICATION_ID, value, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

class MealReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = MealReminderScheduler.showReminder(context, intent)
}

class MealReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
            MealReminderScheduler.scheduleNext(context)
            WorkoutReminderScheduler.scheduleNext(context)
        }
    }
}
