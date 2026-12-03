package com.daydose.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.ZoneId

enum class DoseState { TAKEN, SKIPPED, DUE, OVERDUE, UPCOMING }

/** One scheduled dose of one medication, joined with its log if there is one. */
data class DoseItem(
    val med: Medication,
    val scheduledAt: Long,
    val log: DoseLog?,
    val state: DoseState,
)

/** Per-day adherence summary used by History. */
data class DaySummary(val date: LocalDate, val scheduled: Int, val taken: Int, val skipped: Int) {
    val allTaken get() = scheduled > 0 && taken >= scheduled
    /** Every dose was answered. Skipping on purpose doesn't break a streak. */
    val allAnswered get() = scheduled > 0 && taken + skipped >= scheduled
    val missed get() = scheduled > 0 && taken == 0
}

class DoseRepository(private val db: AppDatabase) {
    private val meds = db.medicationDao()
    private val logs = db.doseLogDao()

    /** A dose counts as "due" from 30 minutes before until 60 minutes after its time. */
    private val dueBefore = 30 * 60_000L
    private val overdueAfter = 60 * 60_000L

    fun observeDay(date: LocalDate, zone: ZoneId, nowProvider: () -> Long): Flow<List<DoseItem>> {
        val (from, to) = Schedule.dayBounds(date, zone)
        return combine(meds.observeActive(), logs.observeBetween(from, to)) { medList, logList ->
            buildDay(date, zone, medList, logList, nowProvider())
        }
    }

    fun buildDay(
        date: LocalDate,
        zone: ZoneId,
        medList: List<Medication>,
        logList: List<DoseLog>,
        now: Long,
    ): List<DoseItem> {
        val byKey = logList.associateBy { it.medicationId to it.scheduledAt }
        val items = mutableListOf<DoseItem>()
        for (med in medList) {
            for (t in Schedule.dosesOn(med, date, zone)) {
                val log = byKey[med.id to t]
                items += DoseItem(med, t, log, stateOf(t, log, now))
            }
        }
        // As-needed doses logged today show up too.
        val asNeeded = medList.filter { it.frequency == Frequency.AS_NEEDED }.associateBy { it.id }
        for (log in logList) {
            val med = asNeeded[log.medicationId] ?: continue
            items += DoseItem(med, log.scheduledAt, log, stateOf(log.scheduledAt, log, now))
        }
        return items.sortedWith(compareBy({ it.scheduledAt }, { it.med.name.lowercase() }))
    }

    fun stateOf(scheduledAt: Long, log: DoseLog?, now: Long): DoseState = when {
        log?.status == DoseStatus.TAKEN -> DoseState.TAKEN
        log?.status == DoseStatus.SKIPPED -> DoseState.SKIPPED
        now < scheduledAt - dueBefore -> DoseState.UPCOMING
        now <= scheduledAt + overdueAfter -> DoseState.DUE
        else -> DoseState.OVERDUE
    }

    suspend fun markTaken(medId: Long, scheduledAt: Long, actionAt: Long = System.currentTimeMillis()) {
        val previous = logs.find(medId, scheduledAt)
        if (previous?.status == DoseStatus.TAKEN) {
            if (previous.actionAt != actionAt) logs.upsert(previous.copy(actionAt = actionAt))
            return
        }
        logs.upsert(DoseLog(id = previous?.id ?: 0, medicationId = medId, scheduledAt = scheduledAt, status = DoseStatus.TAKEN, actionAt = actionAt))
        val med = meds.get(medId) ?: return
        meds.adjustStock(medId, -med.unitsPerDose)
    }

    suspend fun markSkipped(medId: Long, scheduledAt: Long) {
        val previous = logs.find(medId, scheduledAt)
        if (previous?.status == DoseStatus.TAKEN) {
            val med = meds.get(medId)
            if (med != null) meds.adjustStock(medId, med.unitsPerDose)
        }
        logs.upsert(DoseLog(id = previous?.id ?: 0, medicationId = medId, scheduledAt = scheduledAt, status = DoseStatus.SKIPPED))
    }

    suspend fun undo(medId: Long, scheduledAt: Long) {
        val previous = logs.find(medId, scheduledAt) ?: return
        logs.delete(medId, scheduledAt)
        if (previous.status == DoseStatus.TAKEN) {
            val med = meds.get(medId) ?: return
            meds.adjustStock(medId, med.unitsPerDose)
        }
    }

    /** Log an as-needed dose right now. */
    suspend fun logAsNeeded(medId: Long, at: Long = System.currentTimeMillis()) {
        // Round to the second so the unique index can't collide on rapid taps.
        markTaken(medId, at / 1000 * 1000)
    }

    /** Doses at [scheduledAt] that still need an answer. */
    suspend fun pendingAt(scheduledAt: Long, zone: ZoneId): List<Medication> {
        val date = Schedule.localDate(scheduledAt, zone)
        return meds.getActive().filter { med ->
            scheduledAt in Schedule.dosesOn(med, date, zone) && logs.find(med.id, scheduledAt) == null
        }
    }

    suspend fun summaries(from: LocalDate, to: LocalDate, zone: ZoneId): List<DaySummary> {
        val medList = meds.getActive()
        val (start, _) = Schedule.dayBounds(from, zone)
        val (_, end) = Schedule.dayBounds(to, zone)
        val logList = logs.getBetween(start, end)
        val byKey = logList.associateBy { it.medicationId to it.scheduledAt }
        val out = mutableListOf<DaySummary>()
        var d = from
        while (!d.isAfter(to)) {
            var scheduled = 0; var taken = 0; var skipped = 0
            for (med in medList) for (t in Schedule.dosesOn(med, d, zone)) {
                scheduled++
                when (byKey[med.id to t]?.status) {
                    DoseStatus.TAKEN -> taken++
                    DoseStatus.SKIPPED -> skipped++
                    null -> {}
                }
            }
            out += DaySummary(d, scheduled, taken, skipped)
            d = d.plusDays(1)
        }
        return out
    }
}

/**
 * Consecutive days, ending today, with every dose answered (taken or deliberately skipped).
 * Today only adds to the streak once it's complete and never breaks it. Days with nothing
 * scheduled are passed over. Fixing a forgotten log on a past day restores the streak,
 * because it's always recomputed from the log.
 */
fun streakOf(days: List<DaySummary>): Int {
    if (days.isEmpty()) return 0
    var count = if (days.last().allAnswered) 1 else 0
    for (d in days.dropLast(1).asReversed()) {
        if (d.scheduled == 0) continue
        if (d.allAnswered) count++ else break
    }
    return count
}
