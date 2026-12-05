package com.daydose.app.report

import com.daydose.app.data.BpReading
import com.daydose.app.data.DoseLog
import com.daydose.app.data.DoseRecords
import com.daydose.app.data.Medication
import com.daydose.app.report.ReportBuilder.toReportDose
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Full-history CSV export: one row per dose record and one per blood pressure reading. */
object CsvExport {
    val HEADER = listOf(
        "record_type", "date", "time", "medication", "dose", "status", "taken_at",
        "systolic", "diastolic", "pulse", "note",
    )

    fun build(meds: List<Medication>, logs: List<DoseLog>, readings: List<BpReading>, zone: ZoneId, now: Long): String {
        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val time = DateTimeFormatter.ofPattern("HH:mm")
        val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        fun at(m: Long) = Instant.ofEpochMilli(m).atZone(zone)

        val sb = StringBuilder()
        sb.append(HEADER.joinToString(",")).append("\r\n")
        val doses = DoseRecords.build(meds, logs, 0, now + 1, zone, now).map { it.toReportDose() }
        for (d in doses) {
            val t = at(d.scheduledAt)
            row(
                sb, "dose", t.format(date), t.format(time), d.med.displayName, d.med.dose, d.status.label,
                d.takenAt?.let { at(it).format(stamp) } ?: "", "", "", "", "",
            )
        }
        for (r in readings.sortedWith(compareBy({ it.takenAt }, { it.id }))) {
            val t = at(r.takenAt)
            row(
                sb, "blood_pressure", t.format(date), t.format(time), "", "", "", "",
                r.systolic.toString(), r.diastolic.toString(), r.pulse?.toString() ?: "", r.note,
            )
        }
        return sb.toString()
    }

    private fun row(sb: StringBuilder, vararg cells: String) {
        sb.append(cells.joinToString(",") { escape(it) }).append("\r\n")
    }

    /** Quotes a cell when needed, and stops spreadsheet apps from running it as a formula. */
    fun escape(value: String): String {
        var v = value
        if (v.isNotEmpty() && v[0] in "=+@\t") v = "'$v"
        return if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || v != value) {
            "\"" + v.replace("\"", "\"\"") + "\""
        } else v
    }
}
