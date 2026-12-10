package com.daydose.app

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.daydose.app.data.BpReading
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.scan.LabelParser
import com.daydose.app.ui.health.HealthScreen
import com.daydose.app.ui.history.HistoryScreen
import com.daydose.app.ui.meds.EditMedScreen
import com.daydose.app.ui.meds.MedsScreen
import com.daydose.app.ui.scan.Review
import com.daydose.app.ui.settings.SettingsScreen
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.components.LocalWalkthrough
import com.daydose.app.ui.components.WalkthroughController
import com.daydose.app.ui.components.WalkthroughHost
import com.daydose.app.ui.components.Walkthroughs
import com.daydose.app.ui.theme.DaydoseTheme
import com.daydose.app.ui.today.TodayScreen
import com.daydose.app.ui.welcome.WelcomeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * Takes screenshots of the screens people see most, in standard mode, Easy mode, and Easy mode
 * with the phone's largest common text size, so clipped text and crowded buttons can be found.
 * CI collects them from the app's files and attaches them to a QA release.
 */
@RunWith(AndroidJUnit4::class)
class ScreenTourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private enum class Mode(val easy: Boolean, val fontScale: Float?) { STANDARD(false, null), EASY(true, null), EASY_BIG_TEXT(true, 1.3f) }

    private var screen by mutableStateOf("today")
    private var mode by mutableStateOf(Mode.STANDARD)
    private var editId by mutableStateOf(0L)

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(400)
        rule.waitForIdle()
        // The whole screen as the person sees it, including sheets and dialogs on top.
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: rule.onAllNodes(androidx.compose.ui.test.isRoot()).onLast().captureToImage().asAndroidBitmap()
        val dir = File(context.filesDir, "qa-shots").apply { mkdirs() }
        File(dir, "${mode.name.lowercase()}_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A shot, then more shots while scrolling down, so long pages are seen to the bottom. */
    private fun shotLong(name: String, pages: Int = 3) {
        shot(name)
        for (i in 2..pages) {
            runCatching {
                rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + bottom * 0.2f) }
            }
            rule.mainClock.advanceTimeBy(600)
            shot("${name}_part$i")
        }
    }

    private fun seed() = runBlocking {
        val c = context.container
        c.settings.update { it.copy(onboardingDone = true, reminderCheckSeen = true, tipsSeen = it.tipsSeen + Walkthroughs.ALL) }
        val existing = c.db.medicationDao().getAllMeds().map { it.name }.toSet()
        val today = LocalDate.now().toEpochDay()
        listOf(
            Medication(name = "Hydrochlorothiazide", strength = "12.5 mg", dose = "1 tablet", instructions = "With food", times = "480", startEpochDay = today),
            Medication(name = "Metoprolol succinate ER", strength = "25 mg", dose = "1/2 tablet", times = "480,1260", startEpochDay = today),
            Medication(name = "Atorvastatin", strength = "40 mg", dose = "1 tablet", instructions = "Before bed", times = "1290", startEpochDay = today),
            Medication(name = "Albuterol HFA", strength = "90 mcg", dose = "2 puffs", frequency = Frequency.AS_NEEDED, times = "", startEpochDay = today),
        ).filter { it.name !in existing }.forEach { c.doses.saveMedication(null, it) }
        if (c.db.bpDao().getAll().isEmpty()) {
            val now = System.currentTimeMillis()
            listOf(128 to 82, 134 to 86, 121 to 79).forEachIndexed { i, (s, d) ->
                c.db.bpDao().insert(BpReading(systolic = s, diastolic = d, pulse = 70 + i, takenAt = now - (i + 1) * 86_400_000L))
            }
        }
        editId = c.db.medicationDao().getAllMeds().first { it.name == "Metoprolol succinate ER" }.id
    }

    @Test fun captureMainScreensInEveryMode() {
        seed()
        val draft = LabelParser.parse(
            listOf("SAMPLE PHARMACY", "RX# 7654321", "BUPRENORPHINE/NALOX 8-2MG SL FILM", "PLACE 2.5 FILMS UNDER THE TONGUE DAILY", "EXP 12/31/2027", "QTY 75"),
        )
        val walkthrough = WalkthroughController()
        rule.setContent {
            val m = mode
            val base = LocalDensity.current
            val density = m.fontScale?.let { Density(base.density, it) } ?: base
            CompositionLocalProvider(LocalDensity provides density) {
                DaydoseTheme(darkTheme = false, easyMode = m.easy) {
                  CompositionLocalProvider(LocalWalkthrough provides walkthrough) {
                    Box(Modifier.fillMaxSize().background(Day.colors.background)) {
                        key(screen, m) {
                            when (screen) {
                                "welcome" -> WelcomeScreen(onFinish = {})
                                "setup" -> com.daydose.app.ui.onboarding.OnboardingScreen(onFinish = {})
                                "about" -> com.daydose.app.ui.about.AboutScreen(onBack = {})
                                "care" -> com.daydose.app.ui.care.CareScreen(onBack = null, onEditAppointment = {}, onEditContact = { _, _ -> })
                                "report" -> com.daydose.app.ui.report.ReportScreen(onBack = {})
                                "contact" -> com.daydose.app.ui.care.EditContactScreen(contactId = 0L, kind = com.daydose.app.data.ContactKind.DOCTOR, onDone = {})
                                "appointment" -> com.daydose.app.ui.care.EditAppointmentScreen(appointmentId = 0L, initialDay = java.time.LocalDate.now().toEpochDay(), onDone = {})
                                "alarm" -> com.daydose.app.reminders.AlarmContent(System.currentTimeMillis(), true, {}, {}, {}, {})
                                "today" -> TodayScreen({}, {}, {}, {}, {}, {})
                                "meds" -> MedsScreen(onEdit = {}, onScan = {}, onOpenCare = {})
                                "edit" -> EditMedScreen(medId = editId, onDone = {})
                                "add" -> EditMedScreen(medId = 0L, onDone = {})
                                "scan" -> Review(draft = draft, photo = "", bottleNumber = 1, onBack = {}, onRetake = {}, onSaved = { _, _, _ -> })
                                "health" -> HealthScreen()
                                "history" -> HistoryScreen(onOpenReport = {})
                                "settings" -> SettingsScreen(onBack = {}, onOpenTour = {})
                            }
                        }
                        WalkthroughHost(walkthrough)
                    }
                  }
                }
            }
        }
        val keepEasy = context.container.settings.current.easyMode
        try {
            Mode.entries.forEach { m ->
                mode = m
                // Some screens read Easy mode from settings as well as from the theme.
                context.container.settings.update { it.copy(easyMode = m.easy) }
                listOf("today", "meds", "edit", "add", "scan", "health", "history", "settings").forEach { s ->
                    screen = s
                    if (m == Mode.STANDARD) shotLong(s, if (s == "settings") 6 else 3) else shot(s)
                }
            }
            // First-visit walkthroughs, each shown as it first appears and after tapping Next once.
            mode = Mode.STANDARD
            context.container.settings.update { it.copy(easyMode = false) }
            // The new mascot setup: greeting, how many, add the first medicine.
            screen = "setup"
            shot("setup_01_greeting")
            fun tap(text: String, name: String) = runCatching {
                val n = rule.onAllNodesWithText(text)[0]
                runCatching { n.performScrollTo() }
                n.performClick()
                rule.mainClock.advanceTimeBy(700)
                shot(name)
            }.onFailure {
                InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("ocr_setup_$name", "Setup: couldn't tap \"$text\" for $name") })
            }
            tap("Hi Daydose! Let's go", "setup_02_how_many")
            tap("Just 1", "setup_03_add_medicine")
            runCatching {
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextInput("Lisinopril")
                rule.onAllNodesWithText("Take with food")[0].performClick()
                shot("setup_03b_typed_with_checkbox")
            }
            tap("Continue", "setup_04_pill_photo")
            tap("Pick what it looks like", "setup_04b_pick_look")
            tap("Save the look", "setup_05_times")
            tap("Continue", "setup_06_reminder_style")
            tap("Full screen", "setup_07_wallpaper")
            tap("Continue", "setup_08_sound")
            tap("or choose from a larger list", "setup_08b_all_sounds")
            runCatching { rule.onAllNodesWithText("Done")[0].performClick() }
            tap("Continue", "setup_09_all_set")
            tap("Save your doctor's info", "setup_09b_doctor")
            runCatching { rule.onAllNodesWithText("Cancel")[0].performClick() }
            tap("Start tracking blood pressure", "setup_09c_bp_how_it_works")
            tap("Try a practice reading", "setup_09d_bp_practice")
            runCatching { rule.onAllNodesWithText("Got it")[0].performClick() }
            // Other screens.
            listOf("care", "report", "contact", "appointment").forEach { s -> screen = s; shotLong(s, 2) }
            screen = "about"; shotLong("about", 4)
            screen = "welcome"
            shot("help_1")
            for (page in 2..6) {
                val next = rule.onAllNodesWithText("Next").fetchSemanticsNodes()
                if (next.isEmpty()) break
                rule.onAllNodesWithText("Next")[0].performClick()
                rule.mainClock.advanceTimeBy(600)
                shot("help_$page")
            }
            screen = "settings"
            runCatching { rule.onAllNodesWithText("Alarm wallpaper")[0].performScrollTo(); shot("settings_daydose_mood_wallpaper") }
            screen = "today"
            rule.waitForIdle()
            screen = "settings"
            runCatching { rule.onAllNodesWithText("Sound")[0].performScrollTo(); rule.onAllNodesWithText("Sound")[0].performClick(); rule.mainClock.advanceTimeBy(800); shot("settings_sounds") }
            com.daydose.app.data.AlarmWallpaper.entries.forEach { w ->
                context.container.settings.update { it.copy(wallpaper = w) }
                screen = "settings"
                rule.waitForIdle()
                screen = "alarm"
                rule.mainClock.advanceTimeBy(1500)
                shot("alarm_${w.name.lowercase()}")
            }
            context.container.settings.update { it.copy(wallpaper = com.daydose.app.data.AlarmWallpaper.PHOTO) }
            // The blood pressure intro on the first visit to Health.
            screen = "settings"
            rule.waitForIdle()
            context.container.settings.update { it.copy(tipsSeen = it.tipsSeen - com.daydose.app.ui.onboarding.BP_INTRO_SEEN) }
            screen = "health"
            rule.mainClock.advanceTimeBy(800)
            shot("bp_intro")
            context.container.settings.update { it.copy(tipsSeen = it.tipsSeen + com.daydose.app.ui.onboarding.BP_INTRO_SEEN) }
            listOf("today", "meds", "health").forEach { s ->
                screen = "settings"
                rule.waitForIdle()
                context.container.settings.update { it.copy(tipsSeen = it.tipsSeen - Walkthroughs.ALL + com.daydose.app.ui.onboarding.BP_INTRO_SEEN) }
                screen = s
                // The walkthrough waits a moment for the screen to settle; move the test clock past that.
                rule.mainClock.advanceTimeBy(1500)
                rule.waitForIdle()
                val shown = rule.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty() ||
                    rule.onAllNodesWithText("Got it").fetchSemanticsNodes().isNotEmpty()
                InstrumentationRegistry.getInstrumentation().sendStatus(
                    0, Bundle().apply { putString("ocr_walk_$s", if (shown) "First-visit walkthrough showed on $s" else "No walkthrough showed on $s") },
                )
                shot("walk_${s}_1")
                rule.onAllNodesWithText("Next").fetchSemanticsNodes().takeIf { it.isNotEmpty() }?.let {
                    rule.onAllNodesWithText("Next")[0].performClick()
                    rule.mainClock.advanceTimeBy(600)
                    shot("walk_${s}_2")
                }
                context.container.settings.update { it.copy(tipsSeen = it.tipsSeen + Walkthroughs.ALL) }
            }
        } finally {
            context.container.settings.update { it.copy(easyMode = keepEasy, tipsSeen = it.tipsSeen + Walkthroughs.ALL) }
        }
        val count = File(context.filesDir, "qa-shots").listFiles()?.size ?: 0
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("ocr_screens", "$count screenshots taken") })
    }
}
