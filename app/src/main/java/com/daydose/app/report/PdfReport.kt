package com.daydose.app.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.daydose.app.data.Medication
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Draws a [ReportData] into a US Letter PDF with Android's built-in PdfDocument, entirely on the
 * phone. Summary first, then the medication list, dose history and blood pressure readings.
 */
class PdfReportWriter(
    private val data: ReportData,
    private val describe: (Medication) -> String,
    is24h: Boolean,
) {
    private val pageW = 612
    private val pageH = 792
    private val margin = 48f
    private val contentW = pageW - margin * 2
    private val bottom = pageH - 56f

    private val timeFmt = DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", Locale.getDefault())
    private val dayFmt = DateTimeFormatter.ofPattern("EEE MMM d", Locale.getDefault())
    private val longDay = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())

    private val ink = Color.rgb(20, 28, 40)
    private val muted = Color.rgb(92, 104, 120)
    private val line = Color.rgb(214, 220, 228)
    private val headerBg = Color.rgb(236, 242, 246)
    private val accent = Color.rgb(14, 111, 104)
    private val warn = Color.rgb(166, 80, 0)

    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    private lateinit var canvas: Canvas
    private var y = 0f
    private var pageNo = 0

    private fun paint(size: Float, bold: Boolean = false, color: Int = ink) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private val body = paint(10f)
    private val bodyBold = paint(10f, bold = true)
    private val small = paint(8.5f, color = muted)

    val rangeText: String get() = "${data.from.format(longDay)} to ${data.to.format(longDay)}"

    fun write(out: OutputStream): Int {
        newPage()
        header()
        summary()
        medicationList()
        doseHistory()
        bloodPressure()
        finishPage()
        doc.writeTo(out)
        doc.close()
        return pageNo
    }

    // ---- page handling ----

    private fun newPage() {
        finishPage()
        pageNo++
        val p = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
        page = p
        canvas = p.canvas
        y = margin
        canvas.drawText("Daydose report · $rangeText", margin, pageH - 30f, small)
        val pg = "Page $pageNo"
        canvas.drawText(pg, pageW - margin - small.measureText(pg), pageH - 30f, small)
    }

    private fun finishPage() {
        page?.let { doc.finishPage(it) }
        page = null
    }

    private fun ensure(height: Float): Boolean {
        if (y + height <= bottom) return false
        newPage()
        return true
    }

    // ---- text helpers ----

    private fun wrap(text: String, width: Float, p: Paint): List<String> {
        if (text.isEmpty()) return listOf("")
        val out = mutableListOf<String>()
        for (para in text.split('\n')) {
            var current = ""
            for (word in para.split(' ')) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (p.measureText(candidate) <= width) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) out += current
                    // Break a single word that's too long on its own.
                    var w = word
                    while (p.measureText(w) > width && w.length > 1) {
                        var n = w.length
                        while (n > 1 && p.measureText(w.substring(0, n)) > width) n--
                        out += w.substring(0, n)
                        w = w.substring(n)
                    }
                    current = w
                }
            }
            out += current
        }
        return out
    }

    private fun paragraph(text: String, p: Paint = body, gapAfter: Float = 4f) {
        val lh = p.textSize * 1.35f
        for (l in wrap(text, contentW, p)) {
            ensure(lh)
            canvas.drawText(l, margin, y + p.textSize, p)
            y += lh
        }
        y += gapAfter
    }

    private fun sectionTitle(title: String) {
        ensure(48f)
        y += 10f
        val p = paint(13f, bold = true)
        canvas.drawText(title, margin, y + 13f, p)
        y += 20f
        canvas.drawLine(margin, y, pageW - margin, y, Paint().apply { color = accent; strokeWidth = 1.2f })
        y += 8f
    }

    /** Draws a table that wraps long cells and repeats its header row on each new page. */
    private fun table(
        headers: List<String>,
        widths: List<Float>,
        rows: List<List<String>>,
        cellColor: (row: Int, col: Int) -> Int? = { _, _ -> null },
        boldCell: (row: Int, col: Int) -> Boolean = { _, _ -> false },
    ) {
        val pad = 4f
        val lh = 13f
        fun drawHeader() {
            val h = lh + pad * 2
            canvas.drawRect(margin, y, pageW - margin, y + h, Paint().apply { color = headerBg })
            var x = margin
            headers.forEachIndexed { i, t ->
                canvas.drawText(t, x + pad, y + pad + 10f, paint(9f, bold = true, color = muted))
                x += widths[i]
            }
            y += h
        }
        ensure(lh * 3)
        drawHeader()
        val linePaint = Paint().apply { color = line; strokeWidth = 0.6f }
        rows.forEachIndexed { r, cells ->
            val wrapped = cells.mapIndexed { c, t -> wrap(t, widths[c] - pad * 2, if (boldCell(r, c)) bodyBold else body) }
            val h = wrapped.maxOf { it.size } * lh + pad * 2
            if (ensure(h)) drawHeader()
            var x = margin
            wrapped.forEachIndexed { c, lines ->
                val p = paint(10f, bold = boldCell(r, c), color = cellColor(r, c) ?: ink)
                lines.forEachIndexed { i, l -> canvas.drawText(l, x + pad, y + pad + 10f + i * lh, p) }
                x += widths[c]
            }
            y += h
            canvas.drawLine(margin, y, pageW - margin, y, linePaint)
        }
        y += 6f
    }

    private fun time(m: Long) = Instant.ofEpochMilli(m).atZone(data.zone).format(timeFmt)
    private fun day(m: Long) = Instant.ofEpochMilli(m).atZone(data.zone).format(dayFmt)

    // ---- sections ----

    private fun header() {
        canvas.drawText("Medication and blood pressure report", margin, y + 20f, paint(19f, bold = true))
        y += 30f
        paragraph(rangeText, paint(12f, bold = true, color = accent), gapAfter = 0f)
        val generated = Instant.ofEpochMilli(data.generatedAt).atZone(data.zone)
        paragraph("Created ${generated.format(longDay)} at ${generated.format(timeFmt)} with the Daydose app. Records are as logged by the user.", small)
    }

    private fun summary() {
        sectionTitle("Summary")
        if (data.scheduledCount == 0 && data.totals.none { it.asNeeded > 0 }) {
            paragraph("No medication doses were scheduled in this period.")
        } else {
            paragraph(
                "${data.scheduledCount} scheduled doses: ${data.takenCount} taken, ${data.skippedCount} skipped, " +
                    "${data.unconfirmedCount} unconfirmed (no response recorded).",
                bodyBold,
            )
            val rows = data.totals.map {
                listOf(it.med.displayName, "${it.scheduled}", "${it.taken}", "${it.skipped}", "${it.unconfirmed}", "${it.asNeeded}")
            }
            table(
                listOf("Medication", "Scheduled", "Taken", "Skipped", "Unconfirmed", "As needed"),
                listOf(176f, 68f, 68f, 68f, 80f, 56f),
                rows,
            )
        }
        val bp = data.bp
        if (bp == null) {
            paragraph("No blood pressure readings in this period.")
        } else {
            val pulse = bp.avgPulse?.let { ", average pulse $it" } ?: ""
            paragraph(
                "${bp.count} blood pressure ${if (bp.count == 1) "reading" else "readings"}. " +
                    "Average ${bp.avgSystolic}/${bp.avgDiastolic} mmHg$pulse. " +
                    "Systolic ${bp.minSystolic} to ${bp.maxSystolic}, diastolic ${bp.minDiastolic} to ${bp.maxDiastolic}.",
                bodyBold,
            )
        }
    }

    private fun medicationList() {
        sectionTitle("Medications")
        if (data.meds.isEmpty()) {
            paragraph("No medications.")
            return
        }
        table(
            listOf("Medication", "Dose", "Schedule", "Instructions"),
            listOf(150f, 90f, 156f, 120f),
            data.meds.map {
                listOf(it.displayName + if (it.active) "" else " (paused)", it.dose, describe(it), it.instructions)
            },
            boldCell = { _, c -> c == 0 },
        )
    }

    private fun doseHistory() {
        sectionTitle("Dose history")
        if (data.doses.isEmpty()) {
            paragraph("No dose records in this period.")
            return
        }
        var lastDay = ""
        val rows = data.doses.map { d ->
            val dd = day(d.scheduledAt)
            val showDay = if (dd != lastDay) dd else ""
            lastDay = dd
            listOf(
                showDay,
                if (d.status == ReportStatus.AS_NEEDED) "-" else time(d.scheduledAt),
                d.med.displayName,
                d.status.label,
                d.takenAt?.let { time(it) } ?: "",
            )
        }
        table(
            listOf("Date", "Scheduled", "Medication", "Status", "Taken at"),
            listOf(80f, 64f, 182f, 110f, 80f),
            rows,
            cellColor = { r, c ->
                if (c != 3) null else when (data.doses[r].status) {
                    ReportStatus.TAKEN, ReportStatus.AS_NEEDED -> accent
                    ReportStatus.SKIPPED -> muted
                    ReportStatus.UNCONFIRMED -> warn
                }
            },
            boldCell = { _, c -> c == 0 },
        )
    }

    private fun bloodPressure() {
        sectionTitle("Blood pressure readings")
        if (data.readings.isEmpty()) {
            paragraph("No readings in this period.")
            return
        }
        table(
            listOf("Date", "Time", "BP (mmHg)", "Pulse", "Notes"),
            listOf(90f, 64f, 80f, 50f, 232f),
            data.readings.map { r ->
                listOf(day(r.takenAt), time(r.takenAt), "${r.systolic}/${r.diastolic}", r.pulse?.toString() ?: "", r.note)
            },
            boldCell = { _, c -> c == 2 },
        )
    }
}
