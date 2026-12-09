package com.daydose.app.data

import android.content.Context
import android.util.Base64
import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject

/** Plain JSON backup of everything Daydose stores, so data is never locked in. */
object Backup {
    private const val FORMAT = "daydose-backup"
    private const val VERSION = 2

    data class Summary(val medications: Int, val doses: Int, val readings: Int, val appointments: Int = 0, val contacts: Int = 0)

    suspend fun export(context: Context, db: AppDatabase): String {
        val photoNames = mutableSetOf<String>()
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
                    put("intervalDays", m.intervalDays); put("startEpochDay", m.startEpochDay); put("active", m.active); put("scheduleSince", m.scheduleSince)
                    put("trackRefills", m.trackRefills); put("stock", m.stock); put("unitsPerDose", m.unitsPerDose)
                    put("refillWarnDays", m.refillWarnDays); put("alertStyle", m.alertStyle.name); put("createdAt", m.createdAt)
                    put("pillPhoto", m.pillPhoto); put("boxPhoto", m.boxPhoto)
                    put("rxNumber", m.rxNumber); put("labelDirections", m.labelDirections)
                    put("ndc", m.ndc); put("form", m.form); put("referencePhoto", m.referencePhoto); put("referenceInfo", m.referenceInfo)
                    m.pharmacyId?.let { put("pharmacyId", it) }
                    m.doctorId?.let { put("doctorId", it) }
                    photoNames += m.photoFiles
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
        root.put("contacts", JSONArray().apply {
            db.backupDao().allContacts().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("kind", c.kind.name); put("name", c.name)
                    put("phone", c.phone); put("address", c.address); put("note", c.note)
                })
            }
        })
        root.put("appointments", JSONArray().apply {
            db.backupDao().allAppointments().forEach { a ->
                put(JSONObject().apply {
                    put("title", a.title); a.doctorId?.let { put("doctorId", it) }; put("startsAt", a.startsAt)
                    put("location", a.location); put("note", a.note)
                    put("remindDayBefore", a.remindDayBefore); put("remindHourBefore", a.remindHourBefore)
                    if (a.customRemindAt > 0) put("customRemindAt", a.customRemindAt)
                })
            }
        })
        // Photos go inside the file so one backup restores everything on a new phone.
        root.put("photos", JSONObject().apply {
            photoNames.forEach { name ->
                PhotoStore.readBytes(context, name)?.let { put(name, Base64.encodeToString(it, Base64.NO_WRAP)) }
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
                dose = o.optString("dose", ""),
                instructions = o.optString("instructions"),
                shape = enumOr(o.optString("shape"), PillShape.ROUND),
                color = o.optLong("color", 0xFF4C7DF0),
                frequency = enumOr(o.optString("frequency"), Frequency.DAILY),
                times = o.optString("times", "480"),
                daysMask = o.optInt("daysMask", 0b1111111),
                intervalDays = o.optInt("intervalDays", 1),
                startEpochDay = o.getLong("startEpochDay"),
                scheduleSince = o.optLong("scheduleSince", 0L),
                active = o.optBoolean("active", true),
                trackRefills = o.optBoolean("trackRefills", false),
                stock = o.optInt("stock", 0),
                unitsPerDose = o.optInt("unitsPerDose", 1),
                refillWarnDays = o.optInt("refillWarnDays", 7),
                alertStyle = enumOr(o.optString("alertStyle"), AlertStyle.FULL_SCREEN),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                pillPhoto = safeName(o.optString("pillPhoto")),
                boxPhoto = safeName(o.optString("boxPhoto")),
                pharmacyId = if (o.has("pharmacyId")) o.getLong("pharmacyId") else null,
                doctorId = if (o.has("doctorId")) o.getLong("doctorId") else null,
                rxNumber = o.optString("rxNumber"),
                labelDirections = o.optString("labelDirections"),
                ndc = o.optString("ndc"),
                form = o.optString("form"),
                referencePhoto = safeName(o.optString("referencePhoto")),
                referenceInfo = o.optString("referenceInfo"),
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
        val cs = root.optJSONArray("contacts") ?: JSONArray()
        val contactList = (0 until cs.length()).map { i ->
            val o = cs.getJSONObject(i)
            Contact(
                id = o.getLong("id"),
                kind = enumOr(o.optString("kind"), ContactKind.DOCTOR),
                name = o.optString("name"),
                phone = o.optString("phone"),
                address = o.optString("address"),
                note = o.optString("note"),
            )
        }
        val contactIds = contactList.map { it.id }.toSet()
        val ap = root.optJSONArray("appointments") ?: JSONArray()
        val apptList = (0 until ap.length()).map { i ->
            val o = ap.getJSONObject(i)
            Appointment(
                title = o.optString("title"),
                doctorId = if (o.has("doctorId")) o.getLong("doctorId").takeIf { it in contactIds } else null,
                startsAt = o.getLong("startsAt"),
                location = o.optString("location"),
                note = o.optString("note"),
                remindDayBefore = o.optBoolean("remindDayBefore", true),
                remindHourBefore = o.optBoolean("remindHourBefore", true),
                customRemindAt = o.optLong("customRemindAt", 0L),
            )
        }
        val ph = root.optJSONObject("photos") ?: JSONObject()
        val photos = ph.keys().asSequence().map { safeName(it) }.filter { it.isNotBlank() }
            .associateWith { ph.getString(it) }
        val fixedMeds = medList.map { m ->
            m.copy(
                pharmacyId = m.pharmacyId?.takeIf { it in contactIds },
                doctorId = m.doctorId?.takeIf { it in contactIds },
                pillPhoto = m.pillPhoto.takeIf { it in photos } ?: "",
                boxPhoto = m.boxPhoto.takeIf { it in photos } ?: "",
                referencePhoto = m.referencePhoto.takeIf { it in photos } ?: "",
            )
        }
        return Parsed(fixedMeds, doseList, bpList, contactList, apptList, photos)
    }

    data class Parsed(
        val medications: List<Medication>,
        val doses: List<DoseLog>,
        val readings: List<BpReading>,
        val contacts: List<Contact> = emptyList(),
        val appointments: List<Appointment> = emptyList(),
        /** File name to base64 JPEG. */
        val photos: Map<String, String> = emptyMap(),
    ) {
        val summary get() = Summary(medications.size, doses.size, readings.size, appointments.size, contacts.size)
    }

    /** Photo names are plain file names; anything with a path is ignored. */
    private fun safeName(name: String): String =
        name.takeIf { it.isNotBlank() && !it.contains('/') && !it.contains('\\') && !it.startsWith(".") } ?: ""

    /** Replaces everything on the phone with the backup's contents. */
    suspend fun restore(context: Context, db: AppDatabase, data: Parsed) {
        // Write photos first; if that fails nothing in the database has changed.
        data.photos.forEach { (name, b64) -> PhotoStore.writeBytes(context, name, Base64.decode(b64, Base64.DEFAULT)) }
        db.withTransaction {
            val dao = db.backupDao()
            dao.clearDoses(); dao.clearMedications(); dao.clearReadings()
            dao.clearAppointments(); dao.clearContacts()
            dao.insertContacts(data.contacts)
            dao.insertMedications(data.medications)
            dao.insertDoses(data.doses)
            dao.insertReadings(data.readings)
            dao.insertAppointments(data.appointments)
        }
        val keep = data.medications.flatMap { it.photoFiles }.toSet()
        PhotoStore.cleanUp(context, keep)
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String, fallback: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
}
