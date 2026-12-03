package com.daydose.app.reminders

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.daydose.app.appScope
import kotlinx.coroutines.launch

/** Handles the Taken / Snooze / Skip buttons on a dose notification. */
class ReminderActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_TAKE = "com.daydose.app.TAKE"
        const val ACTION_SKIP = "com.daydose.app.SKIP"
        const val ACTION_SNOOZE = "com.daydose.app.SNOOZE"
        const val ACTION_DISMISS = "com.daydose.app.DISMISS"
        private const val EXTRA_NOTIFICATION_ID = "notification_id"

        fun pendingDismiss(context: Context, notificationId: Int): PendingIntent {
            val intent = Intent(context, ReminderActionReceiver::class.java)
                .setAction(ACTION_DISMISS)
                .putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            return PendingIntent.getBroadcast(
                context, notificationId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun pending(context: Context, action: String, scheduledAt: Long): PendingIntent {
            val intent = Intent(context, ReminderActionReceiver::class.java)
                .setAction(action)
                .putExtra(ReminderReceiver.EXTRA_AT, scheduledAt)
            val code = Notifications.idFor(scheduledAt) * 3 + when (action) {
                ACTION_TAKE -> 0; ACTION_SKIP -> 1; else -> 2
            }
            return PendingIntent.getBroadcast(
                context, code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DISMISS) {
            Notifications.cancel(context, intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
            return
        }
        val at = intent.getLongExtra(ReminderReceiver.EXTRA_AT, 0L)
        if (at <= 0) return
        val result = goAsync()
        context.appScope.launch {
            try {
                when (intent.action) {
                    ACTION_TAKE -> DoseActions.takeAll(context, at)
                    ACTION_SKIP -> DoseActions.skipAll(context, at)
                    ACTION_SNOOZE -> DoseActions.snooze(context, at)
                }
            } finally {
                result.finish()
            }
        }
    }
}
