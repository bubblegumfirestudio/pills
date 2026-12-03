package com.daydose.app.data

import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject

/** Plain JSON backup of everything Daydose stores, so data is never locked in. */
object Backup {
    private const val FORMAT = "daydose-backup"
    private const val VERSION = 1

    data class Summary(val medications: Int, val doses: Int, val readings: Int)

    suspend fun export(db: AppDatabase): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("medications", JSONArray().apply {
            db.backupDao().allMedications().forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id); put("name", m.name); put("strength", m.strength); put("dose", m.dose)
                    put("instructions", m.instructions); put("shape", m.shape.name); put("color", m.color)
                    put("frequency", m.frequency.name); put("times", m.times); put("daysMask", m.daysMask)
                    put("intervalDays", m.intervalDays); put("startEpochDay", m.startEpochDay); put("active", m.active)
                    put("trackRefills", m.trackRefills); put("stock", m.stock); put("unitsPerDose", m.unitsPerDose)
                    put("refillWarnDays", m.refillWarnDays); put("alertStyle", m.alertStyle.name); put("createdAt", m.createdAt)
                })
            }
        })
        root.put("doses", JSONArray().apply {
            db.backupDao().allDoses().forEach { d ->
                put(JSONObject().apply {
                    put("medicationId", d.medicationId); put("scheduledAt", d.scheduledAt)
                    put("status", d.status.name); put("actionAt", d.actionAt)
                })
            }
        })
        root.put("bloodPressure", JSONArray().apply {
            db.backupDao().allReadings().forEach { r ->
                put(JSONObject().apply {
                    put("systolic", r.systolic); put("diastolic", r.diastolic)
                    if (r.pulse != null) put("pulse", r.pulse)
                    put("takenAt", r.takenAt); put("note", r.note)
                })
            }
        })
        return root.toString(2)
    }

    /** Parses and validates without writing anything. Throws IllegalArgumentException with a readable message. */
    fun parse(json: String): Parsed {
        val root = try { JSONObject(json) } catch (e: Exception) { throw IllegalArgumentException("This file isn't a Daydose backup.") }
        if (root.optString("format") != FORMAT) throw IllegalArgumentException("This file isn't a Daydose backup.")
        if (root.optInt("version") > VERSION) throw IllegalArgumentException("This backup is from a newer version of Daydose. Update the app first.")
        val meds = root.optJSONArray("medications") ?: JSONArray()
        val medList = (0 until meds.length()).map { i ->
            val o = meds.getJSONObject(i)
            Medication(
                id = o.getLong("id"),
                name = o.getString("name"),
                strength = o.optString("strength"),
                dose = o.optString("dose", "1 tablet"),
                instructions = o.optString("instructions"),
                shape = enumOr(o.optString("shape"), PillShape.ROUND),
                color = o.optLong("color", 0xFF4C7DF0),
                frequency = enumOr(o.optString("frequency"), Frequency.DAILY),
                times = o.optString("times", "480"),
                daysMask = o.optInt("daysMask", 0b1111111),
                intervalDays = o.optInt("intervalDays", 1),
                startEpochDay = o.getLong("startEpochDay"),
                active = o.optBoolean("active", true),
                trackRefills = o.optBoolean("trackRefills", false),
                stock = o.optInt("stock", 0),
                unitsPerDose = o.optInt("unitsPerDose", 1),
                refillWarnDays = o.optInt("refillWarnDays", 7),
                alertStyle = enumOr(o.optString("alertStyle"), AlertStyle.FULL_SCREEN),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            )
        }
        val ids = medList.map { it.id }.toSet()
        val doses = root.optJSONArray("doses") ?: JSONArray()
        val doseList = (0 until doses.length()).map { i ->
            val o = doses.getJSONObject(i)
            DoseLog(
                medicationId = o.getLong("medicationId"),
                scheduledAt = o.getLong("scheduledAt"),
                status = enumOr(o.optString("status"), DoseStatus.TAKEN),
                actionAt = o.optLong("actionAt", o.getLong("scheduledAt")),
            )
        }.filter { it.medicationId in ids }
        val bp = root.optJSONArray("bloodPressure") ?: JSONArray()
        val bpList = (0 until bp.length()).map { i ->
            val o = bp.getJSONObject(i)
            BpReading(
                systolic = o.getInt("systolic"),
                diastolic = o.getInt("diastolic"),
                pulse = if (o.has("pulse")) o.getInt("pulse") else null,
                takenAt = o.getLong("takenAt"),
                note = o.optString("note"),
            )
        }
        return Parsed(medList, doseList, bpList)
    }

    data class Parsed(val medications: List<Medication>, val doses: List<DoseLog>, val readings: List<BpReading>) {
        val summary get() = Summary(medications.size, doses.size, readings.size)
    }

    /** Replaces everything on the phone with the backup's contents. */
    suspend fun restore(db: AppDatabase, data: Parsed) {
        db.withTransaction {
            val dao = db.backupDao()
            dao.clearDoses(); dao.clearMedications(); dao.clearReadings()
            dao.insertMedications(data.medications)
            dao.insertDoses(data.doses)
            dao.insertReadings(data.readings)
        }
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String, fallback: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
}
