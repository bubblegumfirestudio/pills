package com.daydose.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.ZoneId

enum class DoseState { TAKEN, SKIPPED, DUE, OVERDUE, UPCOMING }

/**
 * One scheduled dose of one medication, joined with its record if there is one.
 * [scheduled] is false for an as-needed dose the person logged themselves.
 */
data class DoseItem(
    val med: Medication,
    val scheduledAt: Long,
    val log: DoseLog?,
    val state: DoseState,
    val scheduled: Boolean = true,
) {
    /** The dose time has passed and nobody marked it taken or skipped. */
    fun isUnconfirmed(now: Long): Boolean =
        scheduled && scheduledAt <= now && state != DoseState.TAKEN && state != DoseState.SKIPPED
}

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

    /** Serializes dose writes so a double tap or a retried notification action makes one record. */
    private val writeLock = Mutex()

    fun observeDay(date: LocalDate, zone: ZoneId, nowProvider: () -> Long): Flow<List<DoseItem>> {
        val (from, to) = Schedule.dayBounds(date, zone)
        return combine(meds.observeAll(), logs.observeBetween(from, to)) { medList, logList ->
            buildDay(date, zone, medList, logList, nowProvider())
        }
    }

    /** [medList] should hold every medication, paused ones included, so their past records show. */
    fun buildDay(
        date: LocalDate,
        zone: ZoneId,
        medList: List<Medication>,
        logList: List<DoseLog>,
        now: Long,
    ): List<DoseItem> {
        val (from, to) = Schedule.dayBounds(date, zone)
        return DoseRecords.build(medList, logList, from, to, zone, now)
    }

    /** Every dose record between [from] and [to] (epoch millis, end exclusive). */
    suspend fun records(from: Long, to: Long, zone: ZoneId, now: Long = System.currentTimeMillis()): List<DoseItem> =
        DoseRecords.build(meds.getAllMeds(), logs.getBetween(from, to), from, to, zone, now)

    fun stateOf(scheduledAt: Long, log: DoseLog?, now: Long): DoseState = DoseRecords.stateOf(scheduledAt, log, now)

    suspend fun markTaken(medId: Long, scheduledAt: Long, actionAt: Long = System.currentTimeMillis()) = write {
        val previous = logs.find(medId, scheduledAt)
        if (previous?.status == DoseStatus.TAKEN) {
            if (previous.actionAt != actionAt) logs.upsert(previous.copy(actionAt = actionAt))
            return@write
        }
        logs.upsert(DoseLog(id = previous?.id ?: 0, medicationId = medId, scheduledAt = scheduledAt, status = DoseStatus.TAKEN, actionAt = actionAt))
        val med = meds.get(medId) ?: return@write
        meds.adjustStock(medId, -med.unitsPerDose)
    }

    suspend fun markSkipped(medId: Long, scheduledAt: Long) = write {
        val previous = logs.find(medId, scheduledAt)
        if (previous?.status == DoseStatus.SKIPPED) return@write
        if (previous?.status == DoseStatus.TAKEN) {
            val med = meds.get(medId)
            if (med != null) meds.adjustStock(medId, med.unitsPerDose)
        }
        logs.upsert(DoseLog(id = previous?.id ?: 0, medicationId = medId, scheduledAt = scheduledAt, status = DoseStatus.SKIPPED))
    }

    /** Puts the dose back to unconfirmed. An as-needed log is removed instead. */
    suspend fun undo(medId: Long, scheduledAt: Long) = write {
        val previous = logs.find(medId, scheduledAt) ?: return@write
        val med = meds.get(medId)
        if (med == null || med.frequency == Frequency.AS_NEEDED) {
            logs.delete(medId, scheduledAt)
        } else {
            logs.upsert(previous.copy(status = DoseStatus.UNCONFIRMED, actionAt = scheduledAt))
        }
        if (previous.status == DoseStatus.TAKEN && med != null) meds.adjustStock(medId, med.unitsPerDose)
    }

    /** Log an as-needed dose right now. */
    suspend fun logAsNeeded(medId: Long, at: Long = System.currentTimeMillis()) {
        // Round to the second so the unique index can't collide on rapid taps.
        markTaken(medId, at / 1000 * 1000)
    }

    /** Doses at [scheduledAt] that still need an answer. */
    suspend fun pendingAt(scheduledAt: Long, zone: ZoneId): List<Medication> =
        meds.getActive().filter { med ->
            DoseRecords.scheduled(med, scheduledAt, scheduledAt + 1, zone).isNotEmpty() &&
                logs.find(med.id, scheduledAt)?.status.let { it == null || it == DoseStatus.UNCONFIRMED }
        }

    /**
     * Saves a new or edited medication. When the schedule changes, every past dose of the old
     * schedule is kept as a record, leftover future placeholders are removed, and the new schedule
     * starts now. Returns the medication id.
     */
    suspend fun saveMedication(
        original: Medication?,
        med: Medication,
        zone: ZoneId = ZoneId.systemDefault(),
        now: Long = System.currentTimeMillis(),
    ): Long = writeLock.withLock {
        db.withTransaction {
            if (original == null || med.id == 0L) {
                meds.insert(med)
            } else {
                var toSave = med
                if (DoseRecords.scheduleChanged(original, med)) {
                    logs.insertIfMissing(DoseRecords.freezeRows(original, now, zone))
                    logs.deleteUnconfirmedAfter(med.id, now)
                    toSave = med.copy(scheduleSince = now)
                }
                meds.update(toSave)
                med.id
            }
        }
    }

    suspend fun summaries(from: LocalDate, to: LocalDate, zone: ZoneId): List<DaySummary> {
        val (start, _) = Schedule.dayBounds(from, zone)
        val (_, end) = Schedule.dayBounds(to, zone)
        val byDay = records(start, end, zone).filter { it.scheduled }.groupBy { Schedule.localDate(it.scheduledAt, zone) }
        val out = mutableListOf<DaySummary>()
        var d = from
        while (!d.isAfter(to)) {
            val day = byDay[d].orEmpty()
            out += DaySummary(d, day.size, day.count { it.state == DoseState.TAKEN }, day.count { it.state == DoseState.SKIPPED })
            d = d.plusDays(1)
        }
        return out
    }

    private suspend fun write(block: suspend () -> Unit) {
        writeLock.withLock { db.withTransaction { block() } }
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
