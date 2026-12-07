package com.daydose.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.daydose.app.scan.LabelDraft
import com.daydose.app.scan.LabelReader
import com.daydose.app.scan.Read
import com.daydose.app.scan.ScheduleKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Draws pharmacy labels, photographs them in software, and runs them through the app's real
 * on-device text reader (ML Kit). Names, numbers and addresses are made up. Each result is also
 * reported to CI so the text that was read can be checked.
 */
@RunWith(AndroidJUnit4::class)
class LabelScanTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private data class Line(val text: String, val x: Float, val y: Float, val size: Float, val bold: Boolean = false, val gray: Boolean = false)

    private fun render(name: String, lines: List<Line>, blur: Int = 1): Uri {
        val w = 1600; val h = 1200
        var bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        lines.forEach { l ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (l.gray) Color.rgb(205, 205, 210) else Color.rgb(25, 25, 30)
                textSize = l.size
                typeface = Typeface.create(Typeface.SANS_SERIF, if (l.bold) Typeface.BOLD else Typeface.NORMAL)
            }
            canvas.drawText(l.text, l.x, l.y, p)
        }
        if (blur > 1) {
            // Shrink and enlarge again to lose detail, like an out-of-focus phone photo.
            val small = Bitmap.createScaledBitmap(bmp, w / blur, h / blur, true)
            bmp = Bitmap.createScaledBitmap(small, w, h, true)
        }
        val f = File(context.cacheDir, "$name.jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(f)
    }

    private fun report(name: String, d: LabelDraft?) {
        val text = if (d == null) "nothing read" else
            "directions=\"${d.directions.value}\" (${d.directions.read}); dose=\"${d.dose.value}\" (${d.dose.read}); " +
                "schedule=${d.schedule.kind} ${d.schedule.summary}; name=\"${d.name.value}\"; strength=\"${d.strength.value}\"; ndc=\"${d.ndc}\"; rx=\"${d.rxNumber}\""
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("ocr_$name", text) })
    }

    /** Laid out like a real film label: two columns, a faded warning, Rx number and expiry below the directions. */
    private fun filmLabel(directionsSize: Float = 52f, drugLine: String = "BUPRENORPHINE/NALOX 8-2MG SL FILM") = listOf(
        Line("NDC 0378-8767-93", 80f, 90f, 40f, bold = true),
        Line("JANE Q SAMPLE", 80f, 190f, 44f, bold = true), Line("DATE 10/16/26", 1100f, 190f, 38f),
        Line("100 MAIN ST APT 1 SPRINGFIELD FL 337000000", 80f, 240f, 24f),
        Line(drugLine, 80f, 330f, 46f),
        Line("MFG MYLAN", 80f, 375f, 24f),
        Line("PLACE 2.5 FILM UNDER", 80f, 450f, directionsSize, bold = true),
        Line("THE TONGUE DAILY", 80f, 515f, directionsSize, bold = true),
        Line("Children who accidentally take this medicine need emergency help", 80f, 590f, 30f, gray = true),
        Line("RX 2220000-0", 80f, 680f, 44f, bold = true), Line("EXPIRATION DATE 10/16/27", 900f, 680f, 32f),
        Line("QTY 75", 80f, 750f, 38f), Line("JOHN EXAMPLE, MD", 1000f, 750f, 34f),
        Line("NO REFILLS - DR. AUTH REQUIRED", 80f, 810f, 30f),
        Line("Walgreens", 80f, 920f, 60f, bold = true),
        Line("(555) 555-0100", 80f, 1030f, 44f),
    )

    @Test fun filmLabelReadsOnlyTheDirections() = runBlocking {
        val d = LabelReader.read(context, render("film", filmLabel()))
        report("film_label", d)
        assertNotNull(d)
        d!!
        assertEquals("Place 2.5 film under the tongue daily", d.directions.value)
        assertEquals("2.5 films", d.dose.value)
        assertEquals(ScheduleKind.DAILY, d.schedule.kind)
        assertEquals("Buprenorphine/Naloxone", d.name.value)
        assertFalse(d.directions.value.contains("2220000"))
        assertFalse(d.directions.value.contains("10/16", ignoreCase = true))
        assertFalse(d.directions.value.contains("Children", ignoreCase = true))
    }

    @Test fun directionsSplitAcrossLinesBesideAnotherColumn() = runBlocking {
        val lines = listOf(
            Line("LISINOPRIL 10 MG TABLET", 80f, 120f, 46f, bold = true),
            Line("TAKE 1 TABLET BY MOUTH", 80f, 220f, 50f, bold = true), Line("Rx# 6012345", 1150f, 220f, 36f),
            Line("EVERY MORNING WITH", 80f, 285f, 50f, bold = true), Line("Exp: 12/07/27", 1150f, 285f, 36f),
            Line("WATER", 80f, 350f, 50f, bold = true),
            Line("JANE Q SAMPLE", 80f, 450f, 40f),
            Line("QTY 30   REFILLS 2", 80f, 520f, 36f),
        )
        val d = LabelReader.read(context, render("split", lines))
        report("split_lines", d)
        assertNotNull(d)
        assertEquals("Take 1 tablet by mouth every morning with water", d!!.directions.value)
        assertEquals("1 tablet", d.dose.value)
        assertEquals(ScheduleKind.DAILY, d.schedule.kind)
        assertEquals("6012345", d.rxNumber)
    }

    @Test fun blurryLabelNeverGuessesTheDose() = runBlocking {
        // Small print, then heavily blurred: the amount may not be readable.
        val d = LabelReader.read(context, render("blurry", filmLabel(directionsSize = 30f), blur = 7))
        report("blurry_label", d)
        if (d == null || d.unreadable) return@runBlocking // The app asks for a retake: fine.
        // Either the right dose, or blank and flagged for the person to fill in. Never a different number.
        assertTrue("dose was \"${d.dose.value}\"", d.dose.value == "2.5 films" || d.dose.value.isBlank())
        if (d.dose.value.isBlank()) assertEquals(Read.MISSING, d.dose.read)
        if (d.schedule.schedulable) assertEquals(ScheduleKind.DAILY, d.schedule.kind)
        assertFalse(d.directions.value.contains("2220000"))
    }

    @Test fun nameKeepsOnlyTheDrugWhenTheSlashIsMisread() = runBlocking {
        // The text reader can read the slash in "BUPRENORPHINE/NALOX" as a letter, gluing the two
        // words together. The name field must still hold only the medicine's name.
        val d = LabelReader.read(context, render("film_glued", filmLabel(drugLine = "BUPRENORPHINEINALOX 8-2MG SL FILM")))
        report("film_glued_name", d)
        assertNotNull(d)
        assertEquals("Buprenorphine/Naloxone", d!!.name.value)
        assertEquals("Place 2.5 film under the tongue daily", d.directions.value)
    }
}
