package com.daydose.app

import android.app.NotificationManager
import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.daydose.app.data.AppDatabase
import com.daydose.app.data.BpReading
import com.daydose.app.data.DoseRecords
import com.daydose.app.data.DoseRepository
import com.daydose.app.data.DoseState
import com.daydose.app.data.DoseStatus
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import com.daydose.app.report.PdfReportWriter
import com.daydose.app.report.ReportBuilder
import com.daydose.app.report.ReportStatus
import com.daydose.app.reminders.DoseActions
import com.daydose.app.reminders.Notifications
import com.daydose.app.reminders.ReminderActionReceiver
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Acceptance checks from the beta brief, run on an emulator in CI. */
@RunWith(AndroidJUnit4::class)
class CoreFlowsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.systemDefault()
    private lateinit var memDb: AppDatabase
    private lateinit var repo: DoseRepository

    @Before fun setUp() {
        memDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = DoseRepository(memDb)
    }

    @After fun tearDown() { memDb.close() }

    private fun shell(cmd: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).close()
    }

    @Test fun tappingTakenTwiceMakesOneRecord() = runBlocking<Unit> {
        val today = LocalDate.now()
        val id = repo.saveMedication(null, Medication(name = "Twice", times = "480", startEpochDay = today.toEpochDay(), trackRefills = true, stock = 10))
        val at = Schedule.toMillis(today, 480, zone)
        (1..5).map { async { repo.markTaken(id, at) } }.awaitAll()
        val rows = memDb.doseLogDao().getForMed(id)
        assertEquals(1, rows.size)
        assertEquals(DoseStatus.TAKEN, rows[0].status)
        assertEquals(9, memDb.medicationDao().get(id)!!.stock)
    }

    @Test fun scheduleChangeKeepsHistoryAndDropsOldFutureTimes() = runBlocking<Unit> {
        val today = LocalDate.now()
        val start = today.minusDays(3)
        val original = Medication(name = "Edit me", times = "480", startEpochDay = start.toEpochDay())
        val id = repo.saveMedication(null, original)
        val saved = memDb.medicationDao().get(id)!!
        val first = Schedule.toMillis(start, 480, zone)
        repo.markTaken(id, first, first + 60_000)

        val now = System.currentTimeMillis()
        repo.saveMedication(saved, saved.copy(times = "1439"), zone, now)
        val updated = memDb.medicationDao().get(id)!!
        assertEquals(now, updated.scheduleSince)

        val (from, _) = Schedule.dayBounds(start, zone)
        val (_, to) = Schedule.dayBounds(today.plusDays(2), zone)
        val items = repo.records(from, to, zone, now)
        // Every 8:00 dose before the edit is still there, the taken one still taken.
        val old = items.filter { Schedule.localDate(it.scheduledAt, zone).let { d -> it.scheduledAt == Schedule.toMillis(d, 480, zone) } }
        assertTrue(old.all { it.scheduledAt <= now })
        assertTrue(old.size >= 3)
        assertEquals(DoseState.TAKEN, old.first().state)
        // No 8:00 dose is scheduled in the future any more; 23:59 doses are.
        val next = Schedule.nextDose(listOf(updated), now, zone)!!
        assertEquals(1439, Schedule.localDate(next.first, zone).let { ((next.first - Schedule.dayBounds(it, zone).first) / 60_000).toInt() })
    }

    @Test fun snoozeKeepsDoseUnconfirmedAndOriginalTime() = runBlocking<Unit> {
        val c = context.container
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val minute = ((now - Schedule.dayBounds(today, zone).first) / 60_000).toInt() - 1
        val id = c.doses.saveMedication(null, Medication(name = "Snooze test", times = "${minute.coerceAtLeast(0)}", startEpochDay = today.toEpochDay()))
        val at = Schedule.toMillis(today, minute.coerceAtLeast(0), zone)
        DoseActions.snooze(context, at)
        val log = c.db.doseLogDao().find(id, at)
        assertTrue(log == null || log.status == DoseStatus.UNCONFIRMED)
        assertTrue(c.doses.pendingAt(at, zone).any { it.id == id })
        // The notification action path: Taken sent twice through the real PendingIntent.
        val pi = ReminderActionReceiver.pending(context, ReminderActionReceiver.ACTION_TAKE, at)
        pi.send(); pi.send()
        var rows = emptyList<com.daydose.app.data.DoseLog>()
        repeat(50) {
            rows = c.db.doseLogDao().getForMed(id)
            if (rows.any { it.status == DoseStatus.TAKEN }) return@repeat
            Thread.sleep(100)
        }
        Thread.sleep(500)
        rows = c.db.doseLogDao().getForMed(id)
        assertEquals(1, rows.size)
        assertEquals(DoseStatus.TAKEN, rows[0].status)
        assertEquals(at, rows[0].scheduledAt)
        c.db.medicationDao().get(id)?.let { c.db.medicationDao().delete(it) }
    }

    @Test fun lockedPhoneGetsTestReminder() {
        val pkg = context.packageName
        shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        shell("appops set $pkg SCHEDULE_EXACT_ALARM allow")
        shell("input keyevent KEYCODE_SLEEP")
        Thread.sleep(1500)
        context.container.scheduler.scheduleTest(5)
        val nm = context.getSystemService(NotificationManager::class.java)
        var found = false
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline && !found) {
            found = nm.activeNotifications.any { it.id == Notifications.TEST_ID }
            if (!found) Thread.sleep(500)
        }
        shell("input keyevent KEYCODE_WAKEUP")
        Notifications.cancel(context, Notifications.TEST_ID)
        assertTrue("Test reminder didn't arrive while the screen was locked", found)
    }

    @Test fun backdatedReadingsSortAndCorrectionSurvivesReopen() = runBlocking<Unit> {
        val name = "bp-acceptance.db"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        var db = open()
        val dao = db.bpDao()
        val today = dao.insert(BpReading(systolic = 130, diastolic = 85, takenAt = now - hour))
        val threeDaysAgo = dao.insert(BpReading(systolic = 140, diastolic = 90, pulse = 75, takenAt = now - 72 * hour, note = "backdated"))
        val sameDayA = dao.insert(BpReading(systolic = 120, diastolic = 80, takenAt = now - 30 * hour))
        val sameDayB = dao.insert(BpReading(systolic = 125, diastolic = 82, takenAt = now - 26 * hour))
        dao.update(dao.get(threeDaysAgo)!!.copy(systolic = 142, note = "corrected"))
        db.close()

        db = open()
        val all = db.bpDao().getAll()
        assertEquals(listOf(today, sameDayB, sameDayA, threeDaysAgo), all.map { it.id })
        val fixed = all.last()
        assertEquals(142, fixed.systolic)
        assertEquals("corrected", fixed.note)
        assertEquals(75, fixed.pulse)
        assertEquals(130, all.first().systolic)
        db.close()
        context.deleteDatabase(name)
    }

    @Test fun offlinePdfForCustomRange() = runBlocking<Unit> {
        val today = LocalDate.now()
        val from = today.minusDays(5)
        val to = today.minusDays(3)
        val id = repo.saveMedication(null, Medication(name = "Metoprolol", strength = "25 mg", times = "480,1200", startEpochDay = today.minusDays(10).toEpochDay()))
        repo.markTaken(id, Schedule.toMillis(from, 480, zone))
        repo.markSkipped(id, Schedule.toMillis(from, 1200, zone))
        repo.markTaken(id, Schedule.toMillis(today.minusDays(1), 480, zone)) // outside the range
        memDb.bpDao().insert(BpReading(systolic = 131, diastolic = 84, pulse = 66, takenAt = Schedule.toMillis(to, 600, zone), note = "left arm"))
        memDb.bpDao().insert(BpReading(systolic = 150, diastolic = 95, takenAt = Schedule.toMillis(today, 60, zone), note = "outside"))

        val now = System.currentTimeMillis()
        val data = ReportBuilder.build(
            from, to, zone, now,
            memDb.medicationDao().getAllMeds(), memDb.doseLogDao().getAll(), memDb.bpDao().getAll(),
        )
        assertEquals(6, data.doses.size)
        assertEquals(1, data.doses.count { it.status == ReportStatus.TAKEN })
        assertEquals(1, data.doses.count { it.status == ReportStatus.SKIPPED })
        assertEquals(4, data.doses.count { it.status == ReportStatus.UNCONFIRMED })
        assertEquals(listOf("left arm"), data.readings.map { it.note })

        val file = File(context.cacheDir, "acceptance-report.pdf")
        val pages = file.outputStream().use { PdfReportWriter(data, { "Every day" }, false).write(it) }
        assertTrue(pages >= 1)
        assertEquals("%PDF", file.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII))
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { assertEquals(pages, it.pageCount) }
        }
        assertFalse(DoseRecords.scheduleChanged(memDb.medicationDao().get(id)!!, memDb.medicationDao().get(id)!!))
        assertNotNull(file)
    }
}
