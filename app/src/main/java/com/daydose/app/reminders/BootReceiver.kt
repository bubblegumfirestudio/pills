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
                context.container.scheduler.rescheduleAll()
            } finally {
                result.finish()
            }
        }
    }
}
