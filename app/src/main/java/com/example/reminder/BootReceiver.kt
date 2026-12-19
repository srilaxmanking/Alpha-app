package com.example.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.AetherContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val pendingResult = goAsync()
        val container = AetherContainer.get(context)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val active = container.database.reminderDao().getActiveReminders()
                val now = System.currentTimeMillis()
                active.forEach { reminder ->
                    if (reminder.triggerAtMillis > now - 60_000L) {
                        ReminderScheduler.scheduleReminder(context, reminder)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
