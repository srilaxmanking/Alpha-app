package com.example.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.ReminderEntity

object ReminderScheduler {
    const val CHANNEL_REMINDERS = "aether_reminders_channel"
    const val CHANNEL_OVERLAY_SERVICE = "aether_overlay_service_channel"
    const val CHANNEL_WAKE_SERVICE = "alpha_wake_service_channel"

    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
    const val EXTRA_REMINDER_CATEGORY = "extra_reminder_category"
    const val EXTRA_REPEAT_DAILY = "extra_repeat_daily"

    fun ensureNotificationChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Personal Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Scheduled personal needs and task reminders from Alpha"
            enableVibration(true)
        }

        val serviceChannel = NotificationChannel(
            CHANNEL_OVERLAY_SERVICE,
            "Floating Push-to-Talk Button",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps the floating voice button responsive across apps"
            setShowBadge(false)
        }

        val wakeChannel = NotificationChannel(
            CHANNEL_WAKE_SERVICE,
            "Alpha Wake Listener",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Listens only for the wake word Alpha, including when locked"
            setShowBadge(false)
        }

        manager.createNotificationChannel(reminderChannel)
        manager.createNotificationChannel(serviceChannel)
        manager.createNotificationChannel(wakeChannel)
    }

    fun scheduleReminder(context: Context, reminder: ReminderEntity) {
        if (reminder.isCompleted) return
        ensureNotificationChannels(context)

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildAlarmPendingIntent(context, reminder)

        val triggerAt = maxOf(reminder.triggerAtMillis, System.currentTimeMillis() + 2_000L)
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent
            )
        }
    }

    fun cancelReminder(context: Context, reminderId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        reminder: ReminderEntity
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_TRIGGER_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminder.id)
            putExtra(EXTRA_REMINDER_TITLE, reminder.title)
            putExtra(EXTRA_REMINDER_CATEGORY, reminder.category)
            putExtra(EXTRA_REPEAT_DAILY, reminder.repeatDaily)
        }
        return PendingIntent.getBroadcast(
            context,
            reminder.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
