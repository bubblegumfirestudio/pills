package com.daydose.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** How often a medication is taken. */
enum class Frequency { DAILY, SPECIFIC_DAYS, EVERY_N_DAYS, AS_NEEDED }

/** What the pill looks like, used for the icon. */
enum class PillShape { ROUND, OVAL, CAPSULE, LIQUID, INJECTION, DROPS }

/**
 * What happened to one scheduled dose. UNCONFIRMED means the dose came due and nobody answered it
 * (snoozed, dismissed, or ignored). Rows with UNCONFIRMED are written when a schedule changes so
 * the old doses stay in history; otherwise a missing row means the same thing.
 */
enum class DoseStatus { TAKEN, SKIPPED, UNCONFIRMED }

@Entity(tableName = "medications")
data class Medication(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Free text such as "10 mg". */
    val strength: String = "",
    /** Free text such as "2.5 films", exactly as the person or the label wrote it. Blank when unknown. */
    val dose: String = "",
    val instructions: String = "",
    val shape: PillShape = PillShape.ROUND,
    /** ARGB color of the pill icon. */
    val color: Long = 0xFF4C7DF0,
    val frequency: Frequency = Frequency.DAILY,
    /** Minutes after midnight, comma separated, e.g. "480,1200". */
    val times: String = "480",
    /** Bitmask, bit 0 = Monday ... bit 6 = Sunday. Used for SPECIFIC_DAYS. */
    val daysMask: Int = 0b1111111,
    /** Used for EVERY_N_DAYS. */
    val intervalDays: Int = 1,
    /** Epoch day the schedule starts on. */
    val startEpochDay: Long,
    val active: Boolean = true,
    val trackRefills: Boolean = false,
    val stock: Int = 0,
    /** Units consumed by one dose, used for refill math. */
    val unitsPerDose: Int = 1,
    /** Warn when this many days of supply are left. */
    val refillWarnDays: Int = 7,
    @ColumnInfo(defaultValue = "FULL_SCREEN")
    val alertStyle: AlertStyle = AlertStyle.FULL_SCREEN,
    val createdAt: Long = System.currentTimeMillis(),
    /** File name in the app's private photos folder, or blank. */
    val pillPhoto: String = "",
    /** Photo of the bottle or box label, or blank. */
    val boxPhoto: String = "",
    /** Contact id of the pharmacy that fills this prescription. */
    val pharmacyId: Long? = null,
    /** Contact id of the prescribing doctor. */
    val doctorId: Long? = null,
    /** Prescription number from the pharmacy label, used to spot a refill of the same medicine. */
    val rxNumber: String = "",
    /** The directions exactly as printed on the label, kept so they can be compared later. */
    val labelDirections: String = "",
    /**
     * Epoch millis from which the current schedule applies. Doses before this come only from
     * stored dose records, so editing or pausing a schedule never rewrites past history.
     */
    @ColumnInfo(defaultValue = "0")
    val scheduleSince: Long = 0,
    /** Product code (NDC) printed on the label, used to find the exact product's reference photo. */
    @ColumnInfo(defaultValue = "")
    val ndc: String = "",
    /** Kind of product as a word: tablet, capsule, film, liquid, other, or blank if unknown. */
    @ColumnInfo(defaultValue = "")
    val form: String = "",
    /** A reference photo of the exact product that the person confirmed matches theirs, or blank. */
    @ColumnInfo(defaultValue = "")
    val referencePhoto: String = "",
    /** Where the reference photo came from and what it shows, such as the maker and markings. */
    @ColumnInfo(defaultValue = "")
    val referenceInfo: String = "",
) {
    val timeList: List<Int>
        get() = times.split(',').mapNotNull { it.trim().toIntOrNull() }.sorted()

    val displayName: String
        get() = if (strength.isBlank()) name else "$name $strength"

    /** Every stored photo file this medication points to. */
    val photoFiles: List<String>
        get() = listOf(pillPhoto, boxPhoto, referencePhoto).filter { it.isNotBlank() }
}

@Entity(
    tableName = "dose_logs",
    foreignKeys = [
        ForeignKey(
            entity = Medication::class,
            parentColumns = ["id"],
            childColumns = ["medicationId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["medicationId", "scheduledAt"], unique = true),
        Index(value = ["scheduledAt"]),
    ],
)
data class DoseLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicationId: Long,
    /** Epoch millis of the scheduled dose. For as-needed doses, the time it was taken. */
    val scheduledAt: Long,
    val status: DoseStatus,
    val actionAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "bp_readings", indices = [Index(value = ["takenAt"])])
data class BpReading(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val systolic: Int,
    val diastolic: Int,
    val pulse: Int? = null,
    val takenAt: Long = System.currentTimeMillis(),
    val note: String = "",
)

enum class ContactKind { DOCTOR, PHARMACY }

/** A doctor or pharmacy the person wants to reach quickly. */
@Entity(tableName = "contacts")
data class Contact(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: ContactKind,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val note: String = "",
)

/** A doctor's appointment shown on the day's schedule. */
@Entity(tableName = "appointments", indices = [Index(value = ["startsAt"])])
data class Appointment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val doctorId: Long? = null,
    val startsAt: Long,
    val location: String = "",
    val note: String = "",
    val remindDayBefore: Boolean = true,
    val remindHourBefore: Boolean = true,
    /** A reminder at a moment the person picked themselves (epoch millis), or 0 for none. */
    val customRemindAt: Long = 0,
)
