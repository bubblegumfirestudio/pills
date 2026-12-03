package com.daydose.app

import com.daydose.app.data.BpCategory
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import com.daydose.app.data.DaySummary
import com.daydose.app.data.streakOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ScheduleTest {
    private val zone = ZoneId.of("America/New_York")
    private val start = LocalDate.of(2026, 12, 3) // a Thursday

    private fun med(
        id: Long = 1,
        freq: Frequency = Frequency.DAILY,
        times: String = "480,1200",
        mask: Int = 0b1111111,
        interval: Int = 1,
    ) = Medication(
        id = id, name = "Test", frequency = freq, times = times,
        daysMask = mask, intervalDays = interval, startEpochDay = start.toEpochDay(),
    )

    @Test fun dailyHasAllTimes() {
        val doses = Schedule.dosesOn(med(), start, zone)
        assertEquals(2, doses.size)
        assertEquals(Schedule.toMillis(start, 480, zone), doses[0])
    }

    @Test fun notBeforeStart() {
        assertFalse(Schedule.occursOn(med(), start.minusDays(1)))
    }

    @Test fun specificDays() {
        val mondayOnly = med(freq = Frequency.SPECIFIC_DAYS, mask = 0b0000001)
        assertFalse(Schedule.occursOn(mondayOnly, start))
        assertTrue(Schedule.occursOn(mondayOnly, LocalDate.of(2026, 12, 7)))
    }

    @Test fun everyThreeDays() {
        val m = med(freq = Frequency.EVERY_N_DAYS, interval = 3)
        assertTrue(Schedule.occursOn(m, start))
        assertFalse(Schedule.occursOn(m, start.plusDays(1)))
        assertTrue(Schedule.occursOn(m, start.plusDays(3)))
    }

    @Test fun asNeededNeverScheduled() {
        assertFalse(Schedule.occursOn(med(freq = Frequency.AS_NEEDED), start))
    }

    @Test fun nextDoseGroupsSameTime() {
        val a = med(id = 1, times = "480")
        val b = med(id = 2, times = "480,1200")
        val after = Schedule.toMillis(start, 300, zone)
        val (time, meds) = Schedule.nextDose(listOf(a, b), after, zone)!!
        assertEquals(Schedule.toMillis(start, 480, zone), time)
        assertEquals(2, meds.size)
    }

    @Test fun nextDoseRollsToTomorrow() {
        val a = med(times = "480")
        val after = Schedule.toMillis(start, 600, zone)
        val (time, _) = Schedule.nextDose(listOf(a), after, zone)!!
        assertEquals(Schedule.toMillis(start.plusDays(1), 480, zone), time)
    }

    @Test fun nextDoseNoneForAsNeeded() {
        assertNull(Schedule.nextDose(listOf(med(freq = Frequency.AS_NEEDED)), 0, zone, maxDays = 10))
    }

    @Test fun supplyDays() {
        val m = med().copy(trackRefills = true, stock = 30)
        assertEquals(15, Schedule.daysOfSupply(m))
        assertFalse(Schedule.needsRefill(m))
        assertTrue(Schedule.needsRefill(m.copy(stock = 14)))
    }

    @Test fun bpCategories() {
        assertEquals(BpCategory.NORMAL, BpCategory.of(115, 75))
        assertEquals(BpCategory.ELEVATED, BpCategory.of(125, 78))
        assertEquals(BpCategory.STAGE_1, BpCategory.of(126, 82))
        assertEquals(BpCategory.STAGE_2, BpCategory.of(142, 85))
        assertEquals(BpCategory.CRISIS, BpCategory.of(185, 100))
    }

    private fun day(offset: Long, scheduled: Int, taken: Int, skipped: Int = 0) =
        DaySummary(start.plusDays(offset), scheduled, taken, skipped)

    @Test fun streakSkipsDontBreak() {
        val days = listOf(day(0, 2, 2), day(1, 2, 1, 1), day(2, 2, 2), day(3, 2, 0))
        // Today (last) is incomplete: it doesn't count but doesn't break.
        assertEquals(3, streakOf(days))
    }

    @Test fun streakBrokenByMissedDay() {
        val days = listOf(day(0, 2, 2), day(1, 2, 1), day(2, 2, 2), day(3, 2, 2))
        assertEquals(2, streakOf(days))
    }

    @Test fun streakIgnoresEmptyDays() {
        val days = listOf(day(0, 1, 1), day(1, 0, 0), day(2, 1, 1))
        assertEquals(2, streakOf(days))
    }
}
