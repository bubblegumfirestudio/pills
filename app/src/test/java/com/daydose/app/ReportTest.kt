package com.daydose.app

import com.daydose.app.data.BpReading
import com.daydose.app.data.DoseLog
import com.daydose.app.data.DoseStatus
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import com.daydose.app.report.CsvExport
import com.daydose.app.report.ReportBuilder
import com.daydose.app.report.ReportStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ReportTest {
    private val zone = ZoneId.of("America/Chicago")
    private val start = LocalDate.of(2026, 11, 1)
    private val med = Medication(id = 1, name = "Amlodipine", strength = "5 mg", dose = "1 tablet", times = "480,1200", startEpochDay = start.toEpochDay())
    private val prn = Medication(id = 2, name = "Tylenol", frequency = Frequency.AS_NEEDED, startEpochDay = start.toEpochDay())

    private fun at(date: LocalDate, minutes: Int) = Schedule.toMillis(date, minutes, zone)

    private val d10 = LocalDate.of(2026, 11, 10)
    private val d11 = d10.plusDays(1)
    private val d12 = d10.plusDays(2)
    private val now = at(LocalDate.of(2026, 11, 20), 600)

    private val logs = listOf(
        DoseLog(medicationId = 1, scheduledAt = at(d10, 480), status = DoseStatus.TAKEN, actionAt = at(d10, 490)),
        DoseLog(medicationId = 1, scheduledAt = at(d10, 1200), status = DoseStatus.SKIPPED),
        DoseLog(medicationId = 1, scheduledAt = at(d11, 480), status = DoseStatus.TAKEN, actionAt = at(d11, 482)),
        // d11 20:00 has no record -> Unconfirmed
        DoseLog(medicationId = 1, scheduledAt = at(d12, 480), status = DoseStatus.TAKEN, actionAt = at(d12, 481)), // outside range
        DoseLog(medicationId = 2, scheduledAt = at(d11, 900), status = DoseStatus.TAKEN, actionAt = at(d11, 900)),
    )
    private val readings = listOf(
        BpReading(id = 1, systolic = 150, diastolic = 95, pulse = 80, takenAt = at(d12, 420), note = "outside"),
        BpReading(id = 2, systolic = 128, diastolic = 82, pulse = 70, takenAt = at(d11, 450), note = "after walk"),
        BpReading(id = 3, systolic = 120, diastolic = 78, pulse = null, takenAt = at(d10, 1300)),
        BpReading(id = 4, systolic = 124, diastolic = 80, pulse = 72, takenAt = at(d11, 450), note = "second, same time"),
    )

    @Test fun customRangeHasExpectedStatusesAndExcludesOutside() {
        val r = ReportBuilder.build(d10, d11, zone, now, listOf(med, prn), logs, readings)
        val scheduled = r.doses.filter { it.status != ReportStatus.AS_NEEDED }
        assertEquals(4, scheduled.size)
        assertEquals(listOf(ReportStatus.TAKEN, ReportStatus.SKIPPED, ReportStatus.TAKEN, ReportStatus.UNCONFIRMED), scheduled.map { it.status })
        assertEquals(1, r.doses.count { it.status == ReportStatus.AS_NEEDED })
        assertEquals(2, r.takenCount)
        assertEquals(1, r.skippedCount)
        assertEquals(1, r.unconfirmedCount)
        assertEquals(at(d10, 490), scheduled[0].takenAt)
        assertNull(scheduled[1].takenAt)
        assertTrue(r.doses.none { it.scheduledAt >= at(d12, 0) })
    }

    @Test fun readingsSortedByMeasurementTimeWithNotesAndPulse() {
        val r = ReportBuilder.build(d10, d11, zone, now, listOf(med), logs, readings)
        assertEquals(listOf(3L, 2L, 4L), r.readings.map { it.id })
        assertEquals("after walk", r.readings[1].note)
        assertEquals(3, r.bp!!.count)
        assertEquals(124, r.bp!!.avgSystolic)
        assertEquals(71, r.bp!!.avgPulse)
    }

    @Test fun futureDosesAreLeftOut() {
        val nowMidday = at(d11, 720)
        val r = ReportBuilder.build(d11, d11, zone, nowMidday, listOf(med), logs, readings)
        assertEquals(1, r.doses.size) // the 20:00 dose hasn't happened yet
    }

    @Test fun csvHasEveryRecordAndEscapes() {
        val notes = readings + BpReading(id = 9, systolic = 130, diastolic = 85, takenAt = at(d10, 600), note = "felt dizzy, \"light\"")
        val csv = CsvExport.build(listOf(med, prn), logs, notes, zone, now)
        val lines = csv.trim().split("\r\n")
        assertEquals(CsvExport.HEADER.joinToString(","), lines[0])
        assertTrue(lines.any { it.contains("\"felt dizzy, \"\"light\"\"\"") })
        assertTrue(lines.any { it.startsWith("dose,2026-11-11,20:00,Amlodipine 5 mg,1 tablet,Unconfirmed") })
        assertTrue(lines.any { it.contains("Taken (as needed)") })
        assertEquals("'=1+1", CsvExport.escape("=1+1").trim('"'))
    }
}
