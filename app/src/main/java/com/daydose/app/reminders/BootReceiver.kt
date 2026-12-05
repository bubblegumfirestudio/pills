package com.daydose.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.daydose.app.appScope
import com.daydose.app.container
import kotlinx.coroutines.launch

/** Re-arms alarms after a reboot, app update, clock or time zone change, or exact-alarm grant. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        context.appScope.launch {
            try {
                val scheduler = context.container.scheduler
                scheduler.rescheduleAll()
                // Doses that came due while the phone was off would otherwise never ring.
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) scheduler.catchUpMissed()
            } finally {
                result.finish()
            }
        }
    }
}
