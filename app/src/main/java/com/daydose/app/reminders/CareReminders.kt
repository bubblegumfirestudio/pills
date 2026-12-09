package com.daydose.app.reminders

import com.daydose.app.data.Appointment
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Pure timing math for appointment and blood pressure reminders, kept testable. */
object CareReminders {
    const val HOUR = 3_600_000L
    const val DAY = 24 * HOUR
    /** A reminder missed while the phone was off still shows if it's at most this old. */
    const val MISSED_WINDOW = 2 * HOUR

    enum class Kind { DAY_BEFORE, HOUR_BEFORE, CUSTOM }

    /** Every reminder moment for [appts], paired with the appointment and which reminder it is. */
    fun reminderTimes(appts: List<Appointment>): List<Triple<Long, Appointment, Kind>> =
        appts.flatMap { a ->
            buildList {
                if (a.remindDayBefore) add(Triple(a.startsAt - DAY, a, Kind.DAY_BEFORE))
                if (a.remindHourBefore) add(Triple(a.startsAt - HOUR, a, Kind.HOUR_BEFORE))
                if (a.customRemindAt in 1 until a.startsAt) add(Triple(a.customRemindAt, a, Kind.CUSTOM))
            }
        }

    /** Reminders that are due now: after [since] and no later than [now] plus a little slack. */
    fun due(appts: List<Appointment>, since: Long, now: Long): List<Pair<Appointment, Kind>> =
        reminderTimes(appts)
            .filter { (t, a, _) -> t > since && t <= now + 30_000L && a.startsAt > now }
            .map { (_, a, k) -> a to k }

    /** The next moment strictly after [after] that matches one of [times] (minutes after midnight). */
    fun nextDailyTime(times: List<Int>, after: Long, zone: ZoneId): Long? {
        if (times.isEmpty()) return null
        val start = Instant.ofEpochMilli(after).atZone(zone).toLocalDate()
        for (offset in 0..1) {
            val date: LocalDate = start.plusDays(offset.toLong())
            val next = times.sorted()
                .map { m -> date.atTime(m / 60 % 24, m % 60).atZone(zone).toInstant().toEpochMilli() }
                .firstOrNull { it > after }
            if (next != null) return next
        }
        return null
    }
}
