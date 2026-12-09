package com.daydose.app.reminders

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.daydose.app.appScope
import com.daydose.app.container
import kotlinx.coroutines.launch
import java.time.ZoneId

/** Fires when a dose (or its snooze/follow-up) is due. */
class ReminderReceiver : BroadcastReceiver() {
    companion object {
        const val EXTRA_AT = "scheduled_at"
        const val EXTRA_FOLLOW_UP = "follow_up"

        const val EXTRA_TEST = "test"

        fun pendingTest(context: Context): PendingIntent {
            val intent = Intent(context, ReminderReceiver::class.java)
                .setAction("com.daydose.app.TEST")
                .putExtra(EXTRA_TEST, true)
            return PendingIntent.getBroadcast(context, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        fun pending(context: Context, requestCode: Int, scheduledAt: Long, followUp: Boolean): PendingIntent {
            val intent = Intent(context, ReminderReceiver::class.java)
                .setAction("com.daydose.app.DOSE_DUE")
                .putExtra(EXTRA_AT, scheduledAt)
                .putExtra(EXTRA_FOLLOW_UP, followUp)
            return PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_TEST, false)) {
            Notifications.showTest(context, context.container.settings.current.defaultAlertStyle)
            return
        }
        val at = intent.getLongExtra(EXTRA_AT, 0L)
        val followUp = intent.getBooleanExtra(EXTRA_FOLLOW_UP, false)
        val result = goAsync()
        context.appScope.launch {
            try {
                val c = context.container
                if (at > 0) {
                    val pending = c.doses.pendingAt(at, ZoneId.systemDefault())
                    if (pending.isNotEmpty()) {
                        Notifications.showDose(context, at, pending, followUp)
                        if (!followUp) {
                            c.scheduler.scheduleFollowUp(at)
                            // Counts toward a full-screen ad shown later in normal use, never here.
                            c.fullScreenAds.onDoseAlarm()
                        }
                    }
                }
                if (!followUp) c.scheduler.rescheduleAll()
            } finally {
                result.finish()
            }
        }
    }
}
