package com.daydose.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.scan.LabelReader
import com.daydose.app.scan.ProductForm
import com.daydose.app.scan.Read
import com.daydose.app.scan.ScheduleKind
import com.daydose.app.ui.meds.EditMedScreen
import com.daydose.app.ui.scan.Review
import com.daydose.app.ui.theme.DaydoseTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The scan brief from the release check: a made-up label that says "Place 2.5 films under the
 * tongue daily" with an Rx number and expiration date right beside it. It goes through the real
 * on-device text reader and the real review screen, is saved only after the confirmation box is
 * ticked, and then Directions and Dose are edited on the medication screen. A second
 * instrumentation run (a new app process) checks the edits are still there.
 */
@RunWith(AndroidJUnit4::class)
class ScanToEditUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun label(): Uri {
        val w = 1600; val h = 1000
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        fun line(text: String, x: Float, y: Float, size: Float, bold: Boolean = false) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(25, 25, 30); textSize = size
                typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            canvas.drawText(text, x, y, p)
        }
        line("SAMPLE PHARMACY", 80f, 100f, 50f, bold = true)
        line("JANE Q SAMPLE", 80f, 190f, 40f)
        line("BUPRENORPHINE/NALOX 8-2MG SL FILM", 80f, 290f, 46f)
        line("PLACE 2.5 FILMS UNDER", 80f, 400f, 54f, bold = true); line("RX# 7654321", 1150f, 400f, 38f)
        line("THE TONGUE DAILY", 80f, 470f, 54f, bold = true); line("EXP 12/31/2027", 1150f, 470f, 38f)
        line("QTY 75   NO REFILLS", 80f, 580f, 38f)
        val f = File(context.cacheDir, "brief_label.jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return Uri.fromFile(f)
    }

    private fun status(key: String, value: String) =
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString(key, value) })

    @Test fun briefLabelReviewSaveThenEditDirectionsAndDose() = runBlocking<Unit> {
        val c = context.container
        // Start clean so the "already on your list" prompt doesn't appear.
        c.db.medicationDao().getAllMeds().filter { it.name.startsWith("Buprenorphine", ignoreCase = true) }
            .forEach { c.db.medicationDao().delete(it) }

        val draft = LabelReader.read(context, label())
        assertNotNull("The text reader found nothing", draft)
        draft!!
        status(
            "ocr_brief_label",
            "directions=\"${draft.directions.value}\"; dose=\"${draft.dose.value}\" (${draft.dose.read}); form=${draft.form}; " +
                "schedule=${draft.schedule.kind}; rx=\"${draft.rxNumber}\"; name=\"${draft.name.value}\"",
        )
        assertEquals("Place 2.5 films under the tongue daily", draft.directions.value)
        assertEquals("2.5 films", draft.dose.value)
        assertEquals(Read.OK, draft.dose.read)
        assertEquals(ProductForm.FILM, draft.form)
        assertEquals(ScheduleKind.DAILY, draft.schedule.kind)

        var saved by mutableStateOf<Medication?>(null)
        var editing by mutableStateOf(false)
        var editDone by mutableStateOf(false)
        rule.setContent {
            DaydoseTheme(darkTheme = false) {
                val m = saved
                if (editing && m != null) {
                    EditMedScreen(medId = m.id, onDone = { editDone = true })
                } else {
                    Review(draft = draft, photo = "", bottleNumber = 1, onBack = {}, onRetake = {}, onSaved = { med, _, _ -> saved = med })
                }
            }
        }

        // Review screen suggests 2.5 films, daily, and the directions alone.
        rule.onNode(hasSetTextAction() and hasText("2.5 films")).assertExists()
        rule.onNode(hasSetTextAction() and hasText("Place 2.5 films under the tongue daily")).assertExists()
        rule.onNodeWithText("Every day").assertExists()
        // Nothing can be saved, and no reminder set, until the person confirms.
        rule.onNodeWithText("Turn on reminders").assertIsNotEnabled()
        rule.onNodeWithText("I compared the name", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Turn on reminders").assertIsEnabled().performClick()
        rule.waitUntil(15_000) { saved != null }

        val id = saved!!.id
        val stored = c.db.medicationDao().get(id)!!
        assertEquals("2.5 films", stored.dose)
        assertEquals("Place 2.5 films under the tongue daily", stored.labelDirections)
        assertEquals(Frequency.DAILY, stored.frequency)
        assertEquals(1, stored.timeList.size)
        assertEquals("film", stored.form)
        assertEquals("7654321", stored.rxNumber)
        assertFalse(stored.dose.contains("tablet", ignoreCase = true))
        assertEquals(3, stored.unitsPerDose)

        // Edit Directions and Dose after saving.
        editing = true
        // The edit screen loads the saved medication from the database first.
        rule.waitUntil(15_000) {
            rule.onAllNodes(hasSetTextAction() and hasText("2.5 films")).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(hasSetTextAction() and hasText("2.5 films")).performScrollTo().performTextReplacement("3 films")
        rule.onNode(hasSetTextAction() and hasText("Place 2.5 films under the tongue daily")).performScrollTo()
            .performTextReplacement("Place 3 films under the tongue daily")
        rule.onNodeWithText("Save medication").performClick()
        rule.waitUntil(15_000) { editDone }

        val edited = c.db.medicationDao().get(id)!!
        assertEquals("3 films", edited.dose)
        assertEquals("Place 3 films under the tongue daily", edited.labelDirections)
        File(context.filesDir, "qa-edited-med-id").writeText(id.toString())
        status("ocr_brief_edit", "saved dose=\"${stored.dose}\", edited to \"${edited.dose}\" / \"${edited.labelDirections}\"")
    }
}
