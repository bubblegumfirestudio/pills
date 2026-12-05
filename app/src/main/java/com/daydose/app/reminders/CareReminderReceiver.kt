package com.daydose.app.reminders

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.daydose.app.appScope
import com.daydose.app.container
import kotlinx.coroutines.launch

/** Fires for appointment reminders and blood pressure reminders. */
class CareReminderReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_APPOINTMENT = "com.daydose.app.APPOINTMENT_REMINDER"
        const val ACTION_BP = "com.daydose.app.BP_REMINDER"

        fun pending(context: Context, action: String): PendingIntent {
            val intent = Intent(context, CareReminderReceiver::class.java).setAction(action)
            val code = if (action == ACTION_BP) 6 else 5
            return PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        context.appScope.launch {
            try {
                val c = context.container
                val now = System.currentTimeMillis()
                when (intent.action) {
                    ACTION_APPOINTMENT -> {
                        val since = c.scheduler.lastCareCheck.coerceAtLeast(now - CareReminders.MISSED_WINDOW)
                        val appts = c.db.careDao().appointmentsFrom(now)
                        val due = CareReminders.due(appts, since, now)
                        for ((appt, kind) in due) {
                            val doctor = appt.doctorId?.let { c.db.careDao().contact(it) }
                            Notifications.showAppointment(context, appt, doctor, kind)
                        }
                        c.scheduler.lastCareCheck = now + 30_000L
                    }
                    ACTION_BP -> if (c.settings.current.bpRemindersOn) Notifications.showBpReminder(context)
                }
                c.scheduler.scheduleCare()
            } finally {
                result.finish()
            }
        }
    }
}
