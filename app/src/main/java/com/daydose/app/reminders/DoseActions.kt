package com.daydose.app.reminders

import android.content.Context
import com.daydose.app.container
import java.time.ZoneId

/** Shared dose actions used by notifications, the alarm screen and the app. */
object DoseActions {
    suspend fun takeAll(context: Context, at: Long) {
        val c = context.container
        c.doses.pendingAt(at, ZoneId.systemDefault()).forEach { c.doses.markTaken(it.id, at) }
        finish(context, at)
    }

    suspend fun skipAll(context: Context, at: Long) {
        val c = context.container
        c.doses.pendingAt(at, ZoneId.systemDefault()).forEach { c.doses.markSkipped(it.id, at) }
        finish(context, at)
    }

    fun snooze(context: Context, at: Long) {
        Notifications.cancelDose(context, at)
        context.container.scheduler.scheduleSnooze(at)
    }

    /** Call after any single dose changes so notifications and alarms stay in sync. */
    suspend fun afterChange(context: Context, at: Long) {
        val pending = context.container.doses.pendingAt(at, ZoneId.systemDefault())
        if (pending.isEmpty()) {
            Notifications.cancelDose(context, at)
            context.container.scheduler.cancelExtras(at)
        }
        context.container.scheduler.rescheduleAll()
    }

    private suspend fun finish(context: Context, at: Long) {
        Notifications.cancelDose(context, at)
        context.container.scheduler.cancelExtras(at)
        context.container.scheduler.rescheduleAll()
    }
}
