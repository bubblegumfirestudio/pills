package com.daydose.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.daydose.app.data.DoseStatus
import com.daydose.app.data.Frequency
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Not part of the normal run. Checks, in the new build, what [UpgradeSeed] wrote in the old one. */
@RunWith(AndroidJUnit4::class)
class UpgradeVerify {
    @Test fun updateKeepsMedicationsSchedulesAndHistory() = runBlocking<Unit> {
        val c = InstrumentationRegistry.getInstrumentation().targetContext.container
        val med = c.db.medicationDao().getAllMeds().firstOrNull { it.name == "Upgrade Check" }
        assertNotNull("The medication from the previous build is missing after the update", med)
        med!!
        assertEquals("2.5 films", med.dose)
        assertEquals("8-2 mg", med.strength)
        assertEquals("480,1200", med.times)
        assertEquals(Frequency.DAILY, med.frequency)
        assertEquals("Place 2.5 films under the tongue daily", med.labelDirections)
        assertEquals(40, med.stock)
        val logs = c.db.doseLogDao().getForMed(med.id).sortedBy { it.scheduledAt }
        assertEquals(listOf(DoseStatus.TAKEN, DoseStatus.SKIPPED), logs.map { it.status })
        val bp = c.db.bpDao().getAll().firstOrNull { it.note == "upgrade check" }
        assertNotNull("The blood pressure reading from the previous build is missing", bp)
        assertEquals(131, bp!!.systolic)
        // Today's schedule still shows both doses.
        val day = c.doses.records(
            java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            java.time.LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() - 1,
            java.time.ZoneId.systemDefault(),
        ).filter { it.med.id == med.id }
        assertEquals(2, day.size)
        InstrumentationRegistry.getInstrumentation().sendStatus(
            0,
            android.os.Bundle().apply { putString("ocr_upgrade", "kept ${med.name} ${med.dose} at ${med.times}, ${logs.size} dose records, BP ${bp.systolic}/${bp.diastolic}; today shows ${day.size} doses") },
        )
    }
}
