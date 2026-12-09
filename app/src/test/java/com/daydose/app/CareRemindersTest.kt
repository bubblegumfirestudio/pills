package com.daydose.app

import com.daydose.app.data.Appointment
import com.daydose.app.reminders.CareReminders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CareRemindersTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(date: LocalDate, h: Int, m: Int = 0) = date.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val day = LocalDate.of(2026, 12, 10)

    @Test fun nextDailyTimePicksLaterToday() {
        val next = CareReminders.nextDailyTime(listOf(480, 1200), at(day, 9), zone)
        assertEquals(at(day, 20), next)
    }

    @Test fun nextDailyTimeRollsToTomorrow() {
        val next = CareReminders.nextDailyTime(listOf(480, 1200), at(day, 21), zone)
        assertEquals(at(day.plusDays(1), 8), next)
    }

    @Test fun nextDailyTimeIsStrictlyAfter() {
        val next = CareReminders.nextDailyTime(listOf(480), at(day, 8), zone)
        assertEquals(at(day.plusDays(1), 8), next)
    }

    @Test fun noTimesMeansNoReminder() {
        assertNull(CareReminders.nextDailyTime(emptyList(), at(day, 8), zone))
    }

    @Test fun appointmentHasDayAndHourReminders() {
        val a = Appointment(id = 1, title = "Checkup", startsAt = at(day, 10))
        val times = CareReminders.reminderTimes(listOf(a)).map { it.first }.sorted()
        assertEquals(listOf(at(day.minusDays(1), 10), at(day, 9)), times)
    }

    @Test fun dueOnlyIncludesRemindersInTheWindow() {
        val a = Appointment(id = 1, title = "Checkup", startsAt = at(day, 10))
        val due = CareReminders.due(listOf(a), since = at(day, 8, 30), now = at(day, 9))
        assertEquals(1, due.size)
        assertEquals(CareReminders.Kind.HOUR_BEFORE, due.first().second)
    }

    @Test fun startedAppointmentsDontRemind() {
        val a = Appointment(id = 1, title = "Checkup", startsAt = at(day, 10))
        assertTrue(CareReminders.due(listOf(a), since = at(day, 8), now = at(day, 10, 5)).isEmpty())
    }

    @Test fun turnedOffRemindersAreSkipped() {
        val a = Appointment(id = 1, title = "Checkup", startsAt = at(day, 10), remindDayBefore = false, remindHourBefore = false)
        assertTrue(CareReminders.reminderTimes(listOf(a)).isEmpty())
    }

    @Test fun customReminderFiresAtTheChosenTime() {
        val a = Appointment(id = 1, title = "Checkup", startsAt = at(day, 14), customRemindAt = at(day.minusDays(2), 9, 30))
        val times = CareReminders.reminderTimes(listOf(a)).map { it.first }.sorted()
        assertEquals(listOf(at(day.minusDays(2), 9, 30), at(day.minusDays(1), 14), at(day, 13)), times)
        val due = CareReminders.due(listOf(a), since = at(day.minusDays(2), 9), now = at(day.minusDays(2), 9, 30))
        assertEquals(listOf(CareReminders.Kind.CUSTOM), due.map { it.second })
    }

    @Test fun customReminderWorksWithTheOthersTurnedOff() {
        val a = Appointment(id = 1, title = "Checkup", startsAt = at(day, 14), remindDayBefore = false, remindHourBefore = false, customRemindAt = at(day, 8))
        assertEquals(listOf(at(day, 8)), CareReminders.reminderTimes(listOf(a)).map { it.first })
    }

    @Test fun customReminderAfterTheStartIsIgnored() {
        val a = Appointment(id = 1, title = "Checkup", startsAt = at(day, 14), remindDayBefore = false, remindHourBefore = false, customRemindAt = at(day, 15))
        assertTrue(CareReminders.reminderTimes(listOf(a)).isEmpty())
    }
}
