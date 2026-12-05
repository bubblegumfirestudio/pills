package com.daydose.app.data

import java.time.ZoneId

/**
 * Pure logic that turns medications plus stored dose rows into one record per scheduled dose.
 *
 * A dose record comes from two places:
 *  - the medication's current schedule, but only from [Medication.scheduleSince] onward, and
 *  - stored rows in dose_logs (Taken, Skipped, or Unconfirmed rows frozen when a schedule changed).
 *
 * Because older doses only come from stored rows, editing or pausing a schedule never rewrites
 * history, and the same dose can never appear twice.
 */
object DoseRecords {
    /** A dose counts as "due" from 30 minutes before until 60 minutes after its time. */
    const val DUE_BEFORE = 30 * 60_000L
    const val OVERDUE_AFTER = 60 * 60_000L

    fun stateOf(scheduledAt: Long, log: DoseLog?, now: Long): DoseState = when {
        log?.status == DoseStatus.TAKEN -> DoseState.TAKEN
        log?.status == DoseStatus.SKIPPED -> DoseState.SKIPPED
        now < scheduledAt - DUE_BEFORE -> DoseState.UPCOMING
        now <= scheduledAt + OVERDUE_AFTER -> DoseState.DUE
        else -> DoseState.OVERDUE
    }

    /** Times of [med]'s current schedule in [from, to), never earlier than its scheduleSince. */
    fun scheduled(med: Medication, from: Long, to: Long, zone: ZoneId): List<Long> {
        if (!med.active || med.frequency == Frequency.AS_NEEDED) return emptyList()
        val firstDay = Schedule.dayBounds(java.time.LocalDate.ofEpochDay(med.startEpochDay), zone).first
        val start = maxOf(from, med.scheduleSince, firstDay)
        if (start >= to) return emptyList()
        val out = mutableListOf<Long>()
        var d = Schedule.localDate(start, zone)
        val last = Schedule.localDate(to - 1, zone)
        while (!d.isAfter(last)) {
            for (t in Schedule.dosesOn(med, d, zone)) if (t >= start && t < to) out += t
            d = d.plusDays(1)
        }
        return out
    }

    /** Every dose record in [from, to), sorted by scheduled time then name. */
    fun build(
        meds: List<Medication>,
        logs: List<DoseLog>,
        from: Long,
        to: Long,
        zone: ZoneId,
        now: Long,
    ): List<DoseItem> {
        val byId = meds.associateBy { it.id }
        val byKey = logs.filter { it.scheduledAt in from until to }.associateBy { it.medicationId to it.scheduledAt }
        val seen = HashSet<Pair<Long, Long>>()
        val items = mutableListOf<DoseItem>()
        for (med in meds) {
            for (t in scheduled(med, from, to, zone)) {
                val key = med.id to t
                seen += key
                val log = byKey[key]
                items += DoseItem(med, t, log, stateOf(t, log, now), scheduled = true)
            }
        }
        for ((key, log) in byKey) {
            if (key in seen) continue
            val med = byId[log.medicationId] ?: continue
            // An as-needed dose is something the person logged, not something that was scheduled.
            val scheduled = med.frequency != Frequency.AS_NEEDED
            items += DoseItem(med, log.scheduledAt, log, stateOf(log.scheduledAt, log, now), scheduled)
        }
        return items.sortedWith(compareBy({ it.scheduledAt }, { it.med.name.lowercase() }))
    }

    /** True when any part of the schedule that decides dose times changed. */
    fun scheduleChanged(old: Medication, new: Medication): Boolean =
        old.frequency != new.frequency ||
            old.timeList != new.timeList ||
            (new.frequency == Frequency.SPECIFIC_DAYS && old.daysMask != new.daysMask) ||
            (new.frequency == Frequency.EVERY_N_DAYS && old.intervalDays != new.intervalDays) ||
            old.startEpochDay != new.startEpochDay ||
            old.active != new.active

    /** Unconfirmed rows for every past dose of [old]'s schedule up to [now], to keep them in history. */
    fun freezeRows(old: Medication, now: Long, zone: ZoneId): List<DoseLog> =
        scheduled(old, 0, now + 1, zone).map {
            DoseLog(medicationId = old.id, scheduledAt = it, status = DoseStatus.UNCONFIRMED, actionAt = it)
        }
}
