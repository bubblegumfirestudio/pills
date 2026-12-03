package com.daydose.app.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Pure schedule math, kept free of Android types so it can be unit tested. */
object Schedule {

    fun occursOn(med: Medication, date: LocalDate): Boolean {
        if (!med.active || med.frequency == Frequency.AS_NEEDED) return false
        val day = date.toEpochDay()
        if (day < med.startEpochDay) return false
        return when (med.frequency) {
            Frequency.DAILY -> true
            Frequency.SPECIFIC_DAYS -> med.daysMask and dayBit(date.dayOfWeek) != 0
            Frequency.EVERY_N_DAYS -> (day - med.startEpochDay) % med.intervalDays.coerceAtLeast(1) == 0L
            Frequency.AS_NEEDED -> false
        }
    }

    fun dayBit(dow: DayOfWeek): Int = 1 shl (dow.value - 1)

    /** Epoch millis of each scheduled dose of [med] on [date]. */
    fun dosesOn(med: Medication, date: LocalDate, zone: ZoneId): List<Long> {
        if (!occursOn(med, date)) return emptyList()
        return med.timeList.map { minutes -> toMillis(date, minutes, zone) }
    }

    fun toMillis(date: LocalDate, minutesOfDay: Int, zone: ZoneId): Long =
        date.atTime(LocalTime.of(minutesOfDay / 60 % 24, minutesOfDay % 60))
            .atZone(zone).toInstant().toEpochMilli()

    fun dayBounds(date: LocalDate, zone: ZoneId): Pair<Long, Long> =
        date.atStartOfDay(zone).toInstant().toEpochMilli() to
            date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun localDate(millis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /**
     * The earliest scheduled dose strictly after [afterMillis] across [meds],
     * with every medication due at that same moment. Looks ahead up to [maxDays].
     */
    fun nextDose(
        meds: List<Medication>,
        afterMillis: Long,
        zone: ZoneId,
        maxDays: Int = 400,
    ): Pair<Long, List<Medication>>? {
        val start = localDate(afterMillis, zone)
        for (offset in 0..maxDays) {
            val date = start.plusDays(offset.toLong())
            val byTime = sortedMapOf<Long, MutableList<Medication>>()
            for (med in meds) {
                for (t in dosesOn(med, date, zone)) {
                    if (t > afterMillis) byTime.getOrPut(t) { mutableListOf() }.add(med)
                }
            }
            if (byTime.isNotEmpty()) {
                val first = byTime.firstKey()
                return first to byTime.getValue(first)
            }
        }
        return null
    }

    /** Average doses per day, used for refill estimates. */
    fun dosesPerDay(med: Medication): Double {
        val perDay = med.timeList.size.toDouble()
        return when (med.frequency) {
            Frequency.DAILY -> perDay
            Frequency.SPECIFIC_DAYS -> perDay * Integer.bitCount(med.daysMask and 0x7F) / 7.0
            Frequency.EVERY_N_DAYS -> perDay / med.intervalDays.coerceAtLeast(1)
            Frequency.AS_NEEDED -> 0.0
        }
    }

    /** Whole days of supply left, or null when refills aren't tracked or can't be estimated. */
    fun daysOfSupply(med: Medication): Int? {
        if (!med.trackRefills) return null
        val perDay = dosesPerDay(med) * med.unitsPerDose.coerceAtLeast(1)
        if (perDay <= 0.0) return null
        return (med.stock / perDay).toInt()
    }

    fun needsRefill(med: Medication): Boolean {
        val days = daysOfSupply(med) ?: return false
        return med.active && days <= med.refillWarnDays
    }
}

/** Blood pressure category per the 2017 ACC/AHA guideline. */
enum class BpCategory(val label: String) {
    NORMAL("Normal"),
    ELEVATED("Elevated"),
    STAGE_1("Stage 1"),
    STAGE_2("Stage 2"),
    CRISIS("Crisis");

    companion object {
        fun of(systolic: Int, diastolic: Int): BpCategory = when {
            systolic > 180 || diastolic > 120 -> CRISIS
            systolic >= 140 || diastolic >= 90 -> STAGE_2
            systolic >= 130 || diastolic >= 80 -> STAGE_1
            systolic >= 120 -> ELEVATED
            else -> NORMAL
        }
    }
}
