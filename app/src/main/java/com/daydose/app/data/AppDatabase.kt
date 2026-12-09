package com.daydose.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Medication::class, DoseLog::class, BpReading::class, Contact::class, Appointment::class],
    version = 7,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun medicationDao(): MedicationDao
    abstract fun doseLogDao(): DoseLogDao
    abstract fun bpDao(): BpDao
    abstract fun backupDao(): BackupDao
    abstract fun careDao(): CareDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medications ADD COLUMN alertStyle TEXT NOT NULL DEFAULT 'FULL_SCREEN'")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medications ADD COLUMN pillPhoto TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE medications ADD COLUMN boxPhoto TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE medications ADD COLUMN pharmacyId INTEGER")
                db.execSQL("ALTER TABLE medications ADD COLUMN doctorId INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS contacts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "kind TEXT NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL, note TEXT NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS appointments (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "title TEXT NOT NULL, doctorId INTEGER, startsAt INTEGER NOT NULL, location TEXT NOT NULL, " +
                        "note TEXT NOT NULL, remindDayBefore INTEGER NOT NULL, remindHourBefore INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_appointments_startsAt ON appointments (startsAt)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medications ADD COLUMN rxNumber TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE medications ADD COLUMN labelDirections TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * Version 4 shipped in two forms on different branches: label scanning (rxNumber,
         * labelDirections) and dose history (scheduleSince). This adds whichever columns are missing.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val have = mutableSetOf<String>()
                db.query("PRAGMA table_info(medications)").use { c ->
                    val name = c.getColumnIndex("name")
                    while (c.moveToNext()) have += c.getString(name)
                }
                if ("rxNumber" !in have) db.execSQL("ALTER TABLE medications ADD COLUMN rxNumber TEXT NOT NULL DEFAULT ''")
                if ("labelDirections" !in have) db.execSQL("ALTER TABLE medications ADD COLUMN labelDirections TEXT NOT NULL DEFAULT ''")
                if ("scheduleSince" !in have) db.execSQL("ALTER TABLE medications ADD COLUMN scheduleSince INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Product code, product form and a confirmed reference photo for each medication. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medications ADD COLUMN ndc TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE medications ADD COLUMN form TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE medications ADD COLUMN referencePhoto TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE medications ADD COLUMN referenceInfo TEXT NOT NULL DEFAULT ''")
            }
        }

        /** An appointment reminder at a time the person chooses, alongside the day-before and hour-before ones. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE appointments ADD COLUMN customRemindAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)

        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "daydose.db",
                ).addMigrations(*ALL_MIGRATIONS).build().also { instance = it }
            }
    }
}
