package com.daydose.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.daydose.app.MainActivity
import com.daydose.app.data.AppDatabase
import com.daydose.app.data.DoseRepository
import com.daydose.app.data.Schedule
import java.time.ZoneId

/**
 * Keeps exactly one "next dose" alarm armed, plus any snoozes and follow-ups.
 * Uses setAlarmClock when exact alarms are allowed, because it survives Doze
 * and battery savers better than any other API.
 */
class ReminderScheduler(
    private val context: Context,
    private val db: AppDatabase,
    private val doses: DoseRepository,
    private val settings: com.daydose.app.data.SettingsStore,
) {
    companion object {
        private const val REQ_NEXT = 1
        private const val KIND_SNOOZE = 1
        private const val KIND_FOLLOW_UP = 2
    }

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()

    suspend fun rescheduleAll() {
        val zone = ZoneId.systemDefault()
        val meds = db.medicationDao().getActive()
        var after = System.currentTimeMillis()
        var target: Long? = null
        // Skip over slots the person already answered early.
        for (i in 0 until 60) {
            val next = Schedule.nextDose(meds, after, zone) ?: break
            if (doses.pendingAt(next.first, zone).isNotEmpty()) {
                target = next.first
                break
            }
            after = next.first
        }
        val pi = ReminderReceiver.pending(context, REQ_NEXT, target ?: 0L, followUp = false)
        val t = target
        if (t == null) alarmManager.cancel(pi) else setAlarm(t, pi)
        checkRefills()
        scheduleCare()
    }

    /**
     * After the phone restarts, shows any dose from the last [windowMillis] that came due while it
     * was off and still has no answer. The dose stays unconfirmed until the person responds.
     */
    suspend fun catchUpMissed(windowMillis: Long = 2 * 60 * 60_000L) {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val times = db.medicationDao().getActive()
            .flatMap { com.daydose.app.data.DoseRecords.scheduled(it, now - windowMillis, now + 1, zone) }
            .toSortedSet()
        for (t in times) {
            val pending = doses.pendingAt(t, zone)
            if (pending.isNotEmpty()) Notifications.showDose(context, t, pending, followUp = true)
        }
    }

    private val carePrefs = context.getSharedPreferences("care_alarms", Context.MODE_PRIVATE)

    /** When appointment reminders were last handled, so two reminders at the same moment both fire. */
    var lastCareCheck: Long
        get() = carePrefs.getLong("last_check", 0L).takeIf { it > 0 } ?: System.currentTimeMillis().also { lastCareCheck = it }
        set(v) { carePrefs.edit().putLong("last_check", v).apply() }

    /** Arms the next appointment reminder and the next blood pressure reminder. */
    suspend fun scheduleCare() {
        val now = System.currentTimeMillis()
        val appts = db.careDao().appointmentsFrom(now - CareReminders.HOUR)
        val nextAppt = CareReminders.reminderTimes(appts).map { it.first }.filter { it > lastCareCheck.coerceAtLeast(now - CareReminders.MISSED_WINDOW) }.minOrNull()
        val apptPi = CareReminderReceiver.pending(context, CareReminderReceiver.ACTION_APPOINTMENT)
        if (nextAppt == null) alarmManager.cancel(apptPi) else setExact(nextAppt, apptPi)

        val s = settings.current
        val bpPi = CareReminderReceiver.pending(context, CareReminderReceiver.ACTION_BP)
        val nextBp = if (s.bpRemindersOn) CareReminders.nextDailyTime(s.bpTimes, now, ZoneId.systemDefault()) else null
        if (nextBp == null) alarmManager.cancel(bpPi) else setExact(nextBp, bpPi)
    }

    /** Exact but without the alarm-clock icon; these are gentle reminders, not dose alarms. */
    private fun setExact(at: Long, pi: PendingIntent) {
        if (canScheduleExact()) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun scheduleSnooze(scheduledAt: Long) {
        val fireAt = System.currentTimeMillis() + settings.current.snoozeMinutes * 60_000L
        setAlarm(fireAt, ReminderReceiver.pending(context, requestCode(scheduledAt, KIND_SNOOZE), scheduledAt, followUp = true))
    }

    fun scheduleFollowUp(scheduledAt: Long) {
        if (!settings.current.followUpEnabled) return
        val fireAt = scheduledAt + settings.current.followUpMinutes * 60_000L
        if (fireAt <= System.currentTimeMillis()) return
        setAlarm(fireAt, ReminderReceiver.pending(context, requestCode(scheduledAt, KIND_FOLLOW_UP), scheduledAt, followUp = true))
    }

    fun cancelExtras(scheduledAt: Long) {
        alarmManager.cancel(ReminderReceiver.pending(context, requestCode(scheduledAt, KIND_SNOOZE), scheduledAt, true))
        alarmManager.cancel(ReminderReceiver.pending(context, requestCode(scheduledAt, KIND_FOLLOW_UP), scheduledAt, true))
    }

    private fun requestCode(scheduledAt: Long, kind: Int): Int =
        ((scheduledAt / 60_000L) % 10_000_000L).toInt() * 4 + kind + 8

    /** Fires a test reminder in [seconds] seconds through the real alarm path. */
    fun scheduleTest(seconds: Int) {
        setAlarm(System.currentTimeMillis() + seconds * 1000L, ReminderReceiver.pendingTest(context))
    }

    private fun setAlarm(at: Long, pi: PendingIntent) {
        if (canScheduleExact()) {
            val show = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private val refillPrefs = context.getSharedPreferences("refill_alerts", Context.MODE_PRIVATE)

    /** Posts at most one low-supply alert per medication per day. */
    private suspend fun checkRefills() {
        val today = java.time.LocalDate.now().toEpochDay()
        for (med in db.medicationDao().getActive()) {
            if (!Schedule.needsRefill(med)) continue
            val key = "med_${med.id}"
            if (refillPrefs.getLong(key, -1) == today) continue
            val pharmacy = med.pharmacyId?.let { db.careDao().contact(it) }
            Notifications.showRefill(context, med, Schedule.daysOfSupply(med) ?: 0, pharmacy)
            refillPrefs.edit().putLong(key, today).apply()
        }
    }
}
