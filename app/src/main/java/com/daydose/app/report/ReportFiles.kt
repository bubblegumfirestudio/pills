package com.daydose.app.report

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import com.daydose.app.container
import com.daydose.app.ui.meds.scheduleSummary
import com.daydose.app.util.formatMinutes
import com.daydose.app.util.is24h
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Builds report files on the phone and hands them to Android's share sheet or a PDF viewer. */
object ReportFiles {
    const val PDF = "application/pdf"
    const val CSV = "text/csv"

    private fun dir(context: Context) = File(context.cacheDir, "reports").apply { mkdirs() }

    suspend fun data(context: Context, from: LocalDate, to: LocalDate, now: Long = System.currentTimeMillis()): ReportData =
        withContext(Dispatchers.IO) {
            val db = context.container.db
            val zone = ZoneId.systemDefault()
            val (start, _) = com.daydose.app.data.Schedule.dayBounds(from, zone)
            val (_, end) = com.daydose.app.data.Schedule.dayBounds(to, zone)
            ReportBuilder.build(
                from, to, zone, now,
                meds = db.medicationDao().getAllMeds(),
                logs = db.doseLogDao().getBetween(start, end),
                readings = db.bpDao().getBetween(start, end),
            )
        }

    suspend fun writePdf(context: Context, data: ReportData): File = withContext(Dispatchers.IO) {
        val file = File(dir(context), "daydose-report-${data.from}-to-${data.to}.pdf")
        val writer = PdfReportWriter(data, { med -> scheduleSummary(med) { formatMinutes(context, it) } }, is24h(context))
        file.outputStream().use { writer.write(it) }
        file
    }

    suspend fun writeCsv(context: Context, now: Long = System.currentTimeMillis()): File = withContext(Dispatchers.IO) {
        val db = context.container.db
        val csv = CsvExport.build(
            db.medicationDao().getAllMeds(), db.doseLogDao().getAll(), db.bpDao().getAll(),
            ZoneId.systemDefault(), now,
        )
        File(dir(context), "daydose-all-records-${LocalDate.now()}.csv").apply { writeText(csv) }
    }

    /** Renders up to [maxPages] pages for an on-screen preview. Returns the pages and the total count. */
    suspend fun renderPreview(file: File, widthPx: Int, maxPages: Int = 12): Pair<List<Bitmap>, Int> = withContext(Dispatchers.IO) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                val pages = (0 until minOf(r.pageCount, maxPages)).map { i ->
                    r.openPage(i).use { p ->
                        val bmp = Bitmap.createBitmap(widthPx, widthPx * p.height / p.width, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
                pages to r.pageCount
            }
        }
    }

    private fun uri(context: Context, file: File) =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    fun share(context: Context, file: File, mime: String, subject: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri(context, file))
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Android tells ShareChosenReceiver when an app is picked. Closing the sheet without
        // picking one sends nothing, so only a real export counts.
        val chosen = PendingIntent.getBroadcast(
            context, 8, Intent(context, ShareChosenReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
        )
        context.startActivity(Intent.createChooser(send, "Share or save", chosen.intentSender).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Opens the file in another app, such as a PDF viewer. Returns false when no app can open it. */
    fun open(context: Context, file: File, mime: String): Boolean {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri(context, file), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(Intent.createChooser(view, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}
