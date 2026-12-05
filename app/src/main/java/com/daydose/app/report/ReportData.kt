package com.daydose.app.report

import com.daydose.app.data.BpReading
import com.daydose.app.data.DoseItem
import com.daydose.app.data.DoseLog
import com.daydose.app.data.DoseRecords
import com.daydose.app.data.DoseState
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import java.time.LocalDate
import java.time.ZoneId

/** Status words used in the report and CSV. Unconfirmed is always kept apart from Skipped. */
enum class ReportStatus(val label: String) {
    TAKEN("Taken"),
    SKIPPED("Skipped"),
    UNCONFIRMED("Unconfirmed"),
    AS_NEEDED("Taken (as needed)"),
}

data class ReportDose(
    val med: Medication,
    val scheduledAt: Long,
    val status: ReportStatus,
    /** When the person said they took it, for Taken doses. */
    val takenAt: Long?,
)

data class MedTotals(
    val med: Medication,
    val scheduled: Int,
    val taken: Int,
    val skipped: Int,
    val unconfirmed: Int,
    val asNeeded: Int,
)

data class BpSummary(
    val count: Int,
    val avgSystolic: Int,
    val avgDiastolic: Int,
    val avgPulse: Int?,
    val minSystolic: Int,
    val maxSystolic: Int,
    val minDiastolic: Int,
    val maxDiastolic: Int,
)

/** Everything the PDF shows, worked out ahead of drawing so it can be unit tested. */
data class ReportData(
    val from: LocalDate,
    val to: LocalDate,
    val generatedAt: Long,
    val zone: ZoneId,
    val meds: List<Medication>,
    val doses: List<ReportDose>,
    val totals: List<MedTotals>,
    val readings: List<BpReading>,
    val bp: BpSummary?,
) {
    val scheduledCount get() = totals.sumOf { it.scheduled }
    val takenCount get() = totals.sumOf { it.taken }
    val skippedCount get() = totals.sumOf { it.skipped }
    val unconfirmedCount get() = totals.sumOf { it.unconfirmed }
}

object ReportBuilder {
    /**
     * Builds the report for [from]..[to] (both inclusive, local dates). Doses after [now] are left
     * out because they haven't happened yet, and so is anything outside the range.
     */
    fun build(
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId,
        now: Long,
        meds: List<Medication>,
        logs: List<DoseLog>,
        readings: List<BpReading>,
    ): ReportData {
        val start = Schedule.dayBounds(from, zone).first
        val end = Schedule.dayBounds(to, zone).second
        val doseEnd = minOf(end, now + 1)
        val items: List<DoseItem> = if (doseEnd > start) DoseRecords.build(meds, logs, start, doseEnd, zone, now) else emptyList()
        val doses = items.map { it.toReportDose() }

        val inRange = readings.filter { it.takenAt in start until end }.sortedWith(compareBy({ it.takenAt }, { it.id }))

        // Medications to list: anything with a record in the range plus every active medication.
        val withRecords = doses.map { it.med.id }.toSet()
        val listed = meds.filter { it.id in withRecords || it.active }
            .sortedWith(compareBy({ !it.active }, { it.name.lowercase() }))

        val totals = listed.map { med ->
            val mine = doses.filter { it.med.id == med.id }
            MedTotals(
                med = med,
                scheduled = mine.count { it.status != ReportStatus.AS_NEEDED },
                taken = mine.count { it.status == ReportStatus.TAKEN },
                skipped = mine.count { it.status == ReportStatus.SKIPPED },
                unconfirmed = mine.count { it.status == ReportStatus.UNCONFIRMED },
                asNeeded = mine.count { it.status == ReportStatus.AS_NEEDED },
            )
        }

        val bp = if (inRange.isEmpty()) null else BpSummary(
            count = inRange.size,
            avgSystolic = Math.round(inRange.map { it.systolic }.average()).toInt(),
            avgDiastolic = Math.round(inRange.map { it.diastolic }.average()).toInt(),
            avgPulse = inRange.mapNotNull { it.pulse }.takeIf { it.isNotEmpty() }?.let { Math.round(it.average()).toInt() },
            minSystolic = inRange.minOf { it.systolic },
            maxSystolic = inRange.maxOf { it.systolic },
            minDiastolic = inRange.minOf { it.diastolic },
            maxDiastolic = inRange.maxOf { it.diastolic },
        )

        return ReportData(from, to, now, zone, listed, doses, totals, inRange, bp)
    }

    fun DoseItem.toReportDose(): ReportDose {
        val status = when {
            !scheduled -> ReportStatus.AS_NEEDED
            state == DoseState.TAKEN -> ReportStatus.TAKEN
            state == DoseState.SKIPPED -> ReportStatus.SKIPPED
            else -> ReportStatus.UNCONFIRMED
        }
        val takenAt = if (state == DoseState.TAKEN) log?.actionAt else null
        return ReportDose(med, scheduledAt, status, takenAt)
    }
}
