package com.daydose.app

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * Not part of the normal run. CI installs the previous beta (build 16), opens it, and runs this
 * inside it to write a medication, its schedule, dose history and a blood pressure reading
 * straight into that build's database. Only Android's own SQLite is used here, so it works
 * against the old app's code. Then CI installs the new build over it and runs [UpgradeVerify].
 */
@RunWith(AndroidJUnit4::class)
class UpgradeSeed {
    @Test fun seedPreviousBeta() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = context.getDatabasePath("daydose.db")
        assertTrue("The previous build hasn't created its database yet", file.exists())
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            fun millis(day: LocalDate, minute: Int) = day.atStartOfDay(zone).toInstant().toEpochMilli() + minute * 60_000L
            val medId = insert(
                db, "medications",
                mapOf(
                    "name" to "Upgrade Check", "strength" to "8-2 mg", "dose" to "2.5 films",
                    "instructions" to "", "shape" to "ROUND", "color" to 0xFF4C7DF0, "frequency" to "DAILY",
                    "times" to "480,1200", "daysMask" to 127, "intervalDays" to 1,
                    "startEpochDay" to today.minusDays(10).toEpochDay(), "active" to 1, "trackRefills" to 1, "stock" to 40,
                    "unitsPerDose" to 3, "refillWarnDays" to 7, "alertStyle" to "NOTIFICATION",
                    "createdAt" to System.currentTimeMillis() - 10 * 86_400_000L,
                    "labelDirections" to "Place 2.5 films under the tongue daily", "rxNumber" to "7654321", "form" to "film",
                ),
            )
            val yesterday = today.minusDays(1)
            insert(db, "dose_logs", mapOf("medicationId" to medId, "scheduledAt" to millis(yesterday, 480), "status" to "TAKEN", "actionAt" to millis(yesterday, 485)))
            insert(db, "dose_logs", mapOf("medicationId" to medId, "scheduledAt" to millis(yesterday, 1200), "status" to "SKIPPED", "actionAt" to millis(yesterday, 1210)))
            insert(db, "bp_readings", mapOf("systolic" to 131, "diastolic" to 84, "pulse" to 72, "takenAt" to millis(yesterday, 540), "note" to "upgrade check"))
            println("UPGRADE_SEED medId=$medId")
        } finally {
            db.close()
        }
    }

    /** Inserts a row, filling any other required column of the old schema with an empty value. */
    private fun insert(db: SQLiteDatabase, table: String, values: Map<String, Any>): Long {
        val cv = ContentValues()
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val nameIdx = c.getColumnIndex("name"); val typeIdx = c.getColumnIndex("type")
            val notNullIdx = c.getColumnIndex("notnull"); val pkIdx = c.getColumnIndex("pk")
            while (c.moveToNext()) {
                val col = c.getString(nameIdx)
                if (c.getInt(pkIdx) == 1) continue
                when (val v = values[col]) {
                    is String -> cv.put(col, v)
                    is Int -> cv.put(col, v)
                    is Long -> cv.put(col, v)
                    null -> if (c.getInt(notNullIdx) == 1) {
                        when (c.getString(typeIdx).uppercase()) {
                            "INTEGER" -> cv.put(col, 0)
                            "REAL" -> cv.put(col, 0.0)
                            else -> cv.put(col, "")
                        }
                    }
                }
            }
        }
        val id = db.insertOrThrow(table, null, cv)
        assertTrue("Couldn't write to $table", id > 0)
        return id
    }
}
