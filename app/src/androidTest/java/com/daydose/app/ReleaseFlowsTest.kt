package com.daydose.app

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.daydose.app.data.AppDatabase
import com.daydose.app.data.Backup
import com.daydose.app.data.BpReading
import com.daydose.app.data.DoseRepository
import com.daydose.app.data.DoseStatus
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import com.daydose.app.report.CsvExport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** Release checks, Dec 2026: Taken and Skipped logging, CSV export, and backup then restore. */
@RunWith(AndroidJUnit4::class)
class ReleaseFlowsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.systemDefault()
    private lateinit var db: AppDatabase
    private lateinit var repo: DoseRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = DoseRepository(db)
    }

    @After fun tearDown() { db.close() }

    private suspend fun seed(): Long {
        val start = LocalDate.now().minusDays(2)
        val id = repo.saveMedication(
            null,
            Medication(
                name = "Buprenorphine/Naloxone", strength = "8-2 mg", dose = "2.5 films", times = "480,1200",
                frequency = Frequency.DAILY, startEpochDay = start.toEpochDay(), labelDirections = "Place 2.5 films under the tongue daily",
                form = "film", rxNumber = "7654321", trackRefills = true, stock = 30, unitsPerDose = 3,
            ),
        )
        val yesterday = LocalDate.now().minusDays(1)
        repo.markTaken(id, Schedule.toMillis(yesterday, 480, zone))
        repo.markSkipped(id, Schedule.toMillis(yesterday, 1200, zone))
        db.bpDao().insert(BpReading(systolic = 128, diastolic = 82, pulse = 70, takenAt = System.currentTimeMillis() - 3_600_000L, note = "after walk"))
        return id
    }

    @Test fun takenAndSkippedAreRecordedAndStockCounts() = runBlocking<Unit> {
        val id = seed()
        val rows = db.doseLogDao().getForMed(id).sortedBy { it.scheduledAt }
        assertEquals(listOf(DoseStatus.TAKEN, DoseStatus.SKIPPED), rows.map { it.status })
        // Taking one dose of a 2.5-film medicine counts 3 films off the supply, never fewer.
        assertEquals(27, db.medicationDao().get(id)!!.stock)
        // Changing a skipped dose to taken keeps one record per dose.
        val yesterday = LocalDate.now().minusDays(1)
        repo.markTaken(id, Schedule.toMillis(yesterday, 1200, zone))
        assertEquals(2, db.doseLogDao().getForMed(id).size)
        assertTrue(db.doseLogDao().getForMed(id).all { it.status == DoseStatus.TAKEN })
    }

    @Test fun csvExportHasDosesAndReadings() = runBlocking<Unit> {
        val id = seed()
        val csv = CsvExport.build(
            db.medicationDao().getAll(listOf(id)), db.doseLogDao().getForMed(id), db.bpDao().getAll(), zone, System.currentTimeMillis(),
        )
        assertTrue(csv, csv.contains("Buprenorphine/Naloxone"))
        assertTrue(csv, csv.contains("2.5 films"))
        assertTrue(csv, csv.contains("128"))
        assertTrue(csv, csv.lines().count { it.isNotBlank() } >= 4)
    }

    @Test fun backupThenRestoreKeepsEverything() = runBlocking<Unit> {
        val id = seed()
        val json = Backup.export(context, db)
        val parsed = Backup.parse(json)
        assertEquals(1, parsed.summary.medications)
        assertEquals(2, parsed.summary.doses)
        assertEquals(1, parsed.summary.readings)

        val other = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            Backup.restore(context, other, parsed)
            val med = other.medicationDao().get(id)
            assertNotNull(med)
            med!!
            assertEquals("2.5 films", med.dose)
            assertEquals("Place 2.5 films under the tongue daily", med.labelDirections)
            assertEquals("480,1200", med.times)
            assertEquals(Frequency.DAILY, med.frequency)
            assertEquals("film", med.form)
            assertEquals("7654321", med.rxNumber)
            val logs = other.doseLogDao().getForMed(id).sortedBy { it.scheduledAt }
            assertEquals(listOf(DoseStatus.TAKEN, DoseStatus.SKIPPED), logs.map { it.status })
            val bp = other.bpDao().getAll().single()
            assertEquals(128, bp.systolic); assertEquals(82, bp.diastolic); assertEquals(70, bp.pulse); assertEquals("after walk", bp.note)
        } finally {
            other.close()
        }
    }
}
