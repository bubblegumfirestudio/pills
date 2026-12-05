package com.daydose.app

import com.daydose.app.data.DoseLog
import com.daydose.app.data.DoseRecords
import com.daydose.app.data.DoseState
import com.daydose.app.data.DoseStatus
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DoseRecordsTest {
    private val zone = ZoneId.of("America/New_York")
    private val day1 = LocalDate.of(2026, 12, 1)

    private fun med(times: String = "480", active: Boolean = true, since: Long = 0, freq: Frequency = Frequency.DAILY) =
        Medication(id = 7, name = "Lisinopril", times = times, startEpochDay = day1.toEpochDay(), active = active, scheduleSince = since, frequency = freq)

    private fun at(date: LocalDate, minutes: Int) = Schedule.toMillis(date, minutes, zone)
    private fun bounds(from: LocalDate, to: LocalDate) = Schedule.dayBounds(from, zone).first to Schedule.dayBounds(to, zone).second

    @Test fun pastDoseWithoutRecordIsUnconfirmed() {
        val (from, to) = bounds(day1, day1)
        val now = at(day1, 600)
        val items = DoseRecords.build(listOf(med()), emptyList(), from, to, zone, now)
        assertEquals(1, items.size)
        assertTrue(items[0].isUnconfirmed(now))
    }

    @Test fun storedUnconfirmedRowIsStillUnconfirmed() {
        val (from, to) = bounds(day1, day1)
        val t = at(day1, 480)
        val now = at(day1, 900)
        val log = DoseLog(medicationId = 7, scheduledAt = t, status = DoseStatus.UNCONFIRMED)
        val items = DoseRecords.build(listOf(med()), listOf(log), from, to, zone, now)
        assertEquals(1, items.size)
        assertEquals(DoseState.OVERDUE, items[0].state)
        assertTrue(items[0].isUnconfirmed(now))
    }

    @Test fun scheduleEditKeepsOldDosesAndStartsNewOnes() {
        val day3 = day1.plusDays(2)
        val editAt = at(day3, 600) // 10:00 on day 3
        val old = med(times = "480")
        val frozen = DoseRecords.freezeRows(old, editAt, zone)
        // 8:00 on days 1, 2 and 3 are all before the edit.
        assertEquals(3, frozen.size)
        val taken = frozen[0].copy(status = DoseStatus.TAKEN, actionAt = at(day1, 485))
        val logs = listOf(taken) + frozen.drop(1)
        val new = old.copy(times = "540", scheduleSince = editAt)

        val (from, to) = bounds(day1, day3.plusDays(1))
        val items = DoseRecords.build(listOf(new), logs, from, to, zone, now = editAt)
        val times = items.map { it.scheduledAt }
        // Old 8:00 records stay, the new 9:00 time starts the day after the edit (9:00 on day 3 already passed).
        assertEquals(listOf(at(day1, 480), at(day1.plusDays(1), 480), at(day3, 480), at(day3.plusDays(1), 540)), times)
        assertEquals(DoseState.TAKEN, items[0].state)
        assertFalse(times.contains(at(day3, 540)))
    }

    @Test fun pausedMedKeepsHistoryButNoNewDoses() {
        val day2 = day1.plusDays(1)
        val pauseAt = at(day2, 720)
        val frozen = DoseRecords.freezeRows(med(), pauseAt, zone)
        val paused = med(active = false, since = pauseAt)
        val (from, to) = bounds(day1, day2.plusDays(5))
        val items = DoseRecords.build(listOf(paused), frozen, from, to, zone, now = pauseAt)
        assertEquals(2, items.size)
    }

    @Test fun recordAndScheduleNeverDuplicate() {
        val (from, to) = bounds(day1, day1)
        val t = at(day1, 480)
        val logs = listOf(DoseLog(medicationId = 7, scheduledAt = t, status = DoseStatus.TAKEN))
        val items = DoseRecords.build(listOf(med()), logs, from, to, zone, now = at(day1, 900))
        assertEquals(1, items.size)
        assertEquals(DoseState.TAKEN, items[0].state)
    }

    @Test fun asNeededLogsAreNotScheduled() {
        val (from, to) = bounds(day1, day1)
        val prn = med(freq = Frequency.AS_NEEDED)
        val logs = listOf(DoseLog(medicationId = 7, scheduledAt = at(day1, 700), status = DoseStatus.TAKEN))
        val items = DoseRecords.build(listOf(prn), logs, from, to, zone, now = at(day1, 900))
        assertEquals(1, items.size)
        assertFalse(items[0].scheduled)
    }

    @Test fun scheduleChangeDetection() {
        val m = med()
        assertFalse(DoseRecords.scheduleChanged(m, m.copy(name = "Other", instructions = "With food")))
        assertTrue(DoseRecords.scheduleChanged(m, m.copy(times = "480,1200")))
        assertTrue(DoseRecords.scheduleChanged(m, m.copy(active = false)))
        assertTrue(DoseRecords.scheduleChanged(m, m.copy(frequency = Frequency.EVERY_N_DAYS, intervalDays = 2)))
    }
}
