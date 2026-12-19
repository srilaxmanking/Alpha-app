package com.example.reminder

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AetherContainer
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderAlarmReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TRIGGER_REMINDER = "com.example.action.TRIGGER_REMINDER"
        const val ACTION_MARK_DONE = "com.example.action.MARK_REMINDER_DONE"
        const val ACTION_SNOOZE_15M = "com.example.action.SNOOZE_REMINDER_15M"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(ReminderScheduler.EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0L) return

        val pendingResult = goAsync()
        val container = AetherContainer.get(context)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_MARK_DONE -> {
                        container.database.reminderDao().setCompleted(reminderId, true)
                        dismissNotification(context, reminderId)
                    }
                    ACTION_SNOOZE_15M -> {
                        val existing = container.database.reminderDao().getById(reminderId)
                        if (existing != null && !existing.isCompleted) {
                            val snoozed = existing.copy(
                                triggerAtMillis = System.currentTimeMillis() + 15 * 60_000L
                            )
                            container.database.reminderDao().update(snoozed)
                            ReminderScheduler.scheduleReminder(context, snoozed)
                        }
                        dismissNotification(context, reminderId)
                    }
                    else -> {
                        val reminder = container.database.reminderDao().getById(reminderId)
                        val title = reminder?.title
                            ?: intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_TITLE)
                            ?: "Personal Reminder"
                        val category = reminder?.category
                            ?: intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_CATEGORY)
                            ?: "Personal"
                        val repeatDaily = reminder?.repeatDaily
                            ?: intent.getBooleanExtra(ReminderScheduler.EXTRA_REPEAT_DAILY, false)

                        if (reminder == null || !reminder.isCompleted) {
                            showReminderNotification(context, reminderId, title, category)
                            if (repeatDaily && reminder != null) {
                                val nextDay = reminder.copy(
                                    triggerAtMillis = reminder.triggerAtMillis + 24L * 60L * 60L * 1000L
                                )
                                container.database.reminderDao().update(nextDay)
                                ReminderScheduler.scheduleReminder(context, nextDay)
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun dismissNotification(context: Context, reminderId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(reminderId.toInt())
    }

    private fun showReminderNotification(
        context: Context,
        reminderId: Long,
        title: String,
        category: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ReminderScheduler.ensureNotificationChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val openAppIntent = PendingIntent.getActivity(
            context,
            reminderId.toInt(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = PendingIntent.getBroadcast(
            context,
            (reminderId * 10 + 1).toInt(),
            Intent(context, ReminderAlarmReceiver::class.java).apply {
                action = ACTION_MARK_DONE
                putExtra(ReminderScheduler.EXTRA_REMINDER_ID, reminderId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            (reminderId * 10 + 2).toInt(),
            Intent(context, ReminderAlarmReceiver::class.java).apply {
                action = ACTION_SNOOZE_15M
                putExtra(ReminderScheduler.EXTRA_REMINDER_ID, reminderId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_REMINDERS)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("Alpha • $category")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Done", doneIntent)
            .addAction(0, "Snooze 15m", snoozeIntent)
            .build()

        manager.notify(reminderId.toInt(), notification)
    }
}
