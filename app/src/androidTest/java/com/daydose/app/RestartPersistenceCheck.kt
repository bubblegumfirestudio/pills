package com.daydose.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Not part of the normal run. CI runs it in a separate instrumentation (a fresh app process)
 * after [ScanToEditUiTest], to show the Directions and Dose edits survive an app restart.
 */
@RunWith(AndroidJUnit4::class)
class RestartPersistenceCheck {
    @Test fun editedDirectionsAndDoseSurviveRestart() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val f = File(context.filesDir, "qa-edited-med-id")
        assertTrue("The scan-to-edit test didn't leave a medication to check", f.exists())
        val med = context.container.db.medicationDao().get(f.readText().trim().toLong())!!
        assertEquals("3 films", med.dose)
        assertEquals("Place 3 films under the tongue daily", med.labelDirections)
    }
}
