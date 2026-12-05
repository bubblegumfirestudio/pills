package com.daydose.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.daydose.app.data.AlertStyle
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * Not part of the normal run. CI runs this, reboots the emulator, then checks from the shell that
 * the dose reminder armed before the reboot still fires afterward.
 */
@RunWith(AndroidJUnit4::class)
class RebootSetup {
    @Test fun armReminderBeforeReboot() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val c = context.container
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val minutesNow = ((System.currentTimeMillis() - Schedule.dayBounds(today, zone).first) / 60_000).toInt()
        val minute = (minutesNow + 5).coerceAtMost(1439)
        c.doses.saveMedication(
            null,
            Medication(name = "Reboot check", times = "$minute", startEpochDay = today.toEpochDay(), alertStyle = AlertStyle.NOTIFICATION),
        )
        c.scheduler.rescheduleAll()
        val at = Schedule.toMillis(today, minute, zone)
        println("REBOOT_DOSE_AT=$at")
    }
}
