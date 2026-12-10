package com.daydose.app.ui.onboarding

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daydose.app.container
import com.daydose.app.data.AlarmWallpaper
import com.daydose.app.data.AlertStyle
import com.daydose.app.data.Contact
import com.daydose.app.data.ContactKind
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.PhotoStore
import com.daydose.app.data.PillShape
import com.daydose.app.data.Sounds
import com.daydose.app.scan.LabelDraft
import com.daydose.app.scan.LabelReader
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.PillColors
import com.daydose.app.ui.components.PillIcon
import com.daydose.app.ui.components.Walkthroughs
import com.daydose.app.ui.mascot.AlarmBackdrop
import com.daydose.app.ui.mascot.Mascot
import com.daydose.app.ui.mascot.MascotMood
import com.daydose.app.ui.mascot.alarmMood
import com.daydose.app.ui.meds.InstructionPicker
import com.daydose.app.ui.meds.TimeDialog
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope
import com.daydose.app.util.formatMinutes
import com.daydose.app.util.is24h
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/** The setup screens, in order. READING and REVIEW only appear when the label is photographed. */
private enum class Step(val dot: Int) {
    GREETING(0), COUNT(1), ADD(2), READING(2), REVIEW(2), PHOTO(3), TIMES(4), STYLE(5), WALLPAPER(6), SOUND(7), ALL_SET(8),
}

private const val DOTS = 9

/**
 * First-run setup with Daydose, the pill mascot. One question per screen, with big bubble
 * answers, from "how many medicines" through adding the first one, reminder style, alarm
 * wallpaper and sound. Every step can be changed later in Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val store = c.settings
    val settings by store.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    var count by rememberSaveable { mutableIntStateOf(-1) }
    var medId by rememberSaveable { mutableLongStateOf(0L) }
    var typedName by rememberSaveable { mutableStateOf("") }
    var typedInstructions by rememberSaveable { mutableStateOf("") }
    var labelCapture by rememberSaveable { mutableStateOf("") }
    var pillCapture by rememberSaveable { mutableStateOf("") }
    var labelError by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<LabelDraft?>(null) }
    var reviewPhoto by remember { mutableStateOf("") }
    var doctorSaved by rememberSaveable { mutableStateOf(false) }
    var showDoctor by remember { mutableStateOf(false) }
    var showBp by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // The label draft can't survive the app being closed; fall back to the add screen.
    val step = Step.entries[stepIndex].let { if (it == Step.REVIEW && draft == null) Step.ADD else it }
    fun go(s: Step) { stepIndex = s.ordinal }

    val med by remember { c.db.medicationDao().observeAll() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val current = med.firstOrNull { it.id == medId }

    fun finish(skipped: Boolean) {
        store.update {
            it.copy(
                onboardingDone = true,
                tipsSeen = if (skipped) it.tipsSeen + Walkthroughs.TODAY else it.tipsSeen - Walkthroughs.TODAY,
            )
        }
        scope.launch { c.scheduler.rescheduleAll() }
        onFinish()
    }

    fun discardReviewPhoto() {
        if (reviewPhoto.isNotBlank()) PhotoStore.delete(context, reviewPhoto)
        reviewPhoto = ""
    }

    fun readLabel(uri: Uri, cleanup: File?) {
        discardReviewPhoto()
        labelError = null
        go(Step.READING)
        scope.launch {
            val d = LabelReader.read(context, uri)
            val photo = PhotoStore.import(context, uri).orEmpty()
            cleanup?.delete()
            labelCapture = ""
            if (d == null || d.unreadable) {
                if (photo.isNotBlank()) PhotoStore.delete(context, photo)
                labelError = "I couldn't read that label. Try again in good light with the label flat, or type the name below."
                go(Step.ADD)
            } else {
                draft = d
                reviewPhoto = photo
                go(Step.REVIEW)
            }
        }
    }

    val labelCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = labelCapture.takeIf { it.isNotBlank() }?.let(::File)
        if (ok && f != null && f.length() > 0) readLabel(Uri.fromFile(f), f) else { f?.delete(); labelCapture = "" }
    }
    val labelGallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) readLabel(uri, null)
    }

    fun snapLabel() {
        val (file, uri) = PhotoStore.newCaptureUri(context)
        labelCapture = file.path
        if (runCatching { labelCamera.launch(uri) }.isFailure) {
            file.delete(); labelCapture = ""
            error = "No camera app was found. Choose a photo of the label instead."
        }
    }

    fun updateMed(change: (Medication) -> Medication, then: () -> Unit = {}) {
        val id = medId
        scope.launch {
            val original = c.db.medicationDao().get(id)
            if (original != null) c.doses.saveMedication(original, change(original))
            then()
        }
    }

    val pillCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pillCapture.takeIf { it.isNotBlank() }?.let(::File)
        pillCapture = ""
        if (ok && f != null && f.length() > 0) {
            scope.launch {
                val name = PhotoStore.import(context, Uri.fromFile(f)).orEmpty()
                f.delete()
                if (name.isNotBlank()) {
                    updateMed({ old ->
                        if (old.pillPhoto.isNotBlank()) PhotoStore.delete(context, old.pillPhoto)
                        old.copy(pillPhoto = name)
                    }) { go(Step.TIMES) }
                }
            }
        } else f?.delete()
    }

    fun snapPill() {
        val (file, uri) = PhotoStore.newCaptureUri(context)
        pillCapture = file.path
        if (runCatching { pillCamera.launch(uri) }.isFailure) {
            file.delete(); pillCapture = ""
            error = "No camera app was found. You can pick what it looks like instead."
        }
    }

    fun saveTyped() {
        val name = typedName.trim()
        if (name.isEmpty()) return
        scope.launch {
            val existing = if (medId > 0) c.db.medicationDao().get(medId) else null
            if (existing != null) {
                c.doses.saveMedication(existing, existing.copy(name = name, instructions = typedInstructions.trim()))
            } else {
                val newMed = Medication(
                    name = name,
                    instructions = typedInstructions.trim(),
                    startEpochDay = LocalDate.now().toEpochDay(),
                    color = PillColors[1],
                    shape = PillShape.ROUND,
                    alertStyle = store.current.defaultAlertStyle,
                )
                medId = c.doses.saveMedication(null, newMed)
            }
            go(Step.PHOTO)
        }
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish(skipped = false) }
    fun goToMyDay() {
        if (Build.VERSION.SDK_INT >= 33 && !com.daydose.app.reminders.Notifications.canPost(context)) {
            runCatching { notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }.onFailure { finish(skipped = false) }
        } else finish(skipped = false)
    }

    fun back() {
        when (step) {
            Step.GREETING, Step.READING -> Unit
            Step.COUNT -> go(Step.GREETING)
            Step.ADD -> go(Step.COUNT)
            Step.REVIEW -> { discardReviewPhoto(); draft = null; go(Step.ADD) }
            Step.PHOTO -> go(Step.ADD)
            Step.TIMES -> go(Step.PHOTO)
            Step.STYLE -> go(if (count == 0 || medId == 0L) Step.COUNT else Step.TIMES)
            Step.WALLPAPER -> go(Step.STYLE)
            Step.SOUND -> go(if (settings.defaultAlertStyle == AlertStyle.FULL_SCREEN) Step.WALLPAPER else Step.STYLE)
            Step.ALL_SET -> go(Step.SOUND)
        }
    }
    BackHandler(enabled = step != Step.GREETING) { back() }

    Column(Modifier.fillMaxSize().background(Day.colors.background).navigationBarsPadding().imePadding()) {
        if (step != Step.REVIEW) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (step != Step.GREETING && step != Step.READING) {
                    TextButton(onClick = ::back) { Text("Back", color = Day.colors.accent, style = MaterialTheme.typography.labelLarge) }
                } else Spacer(Modifier.width(16.dp))
                Row(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(DOTS) { i ->
                        Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (i <= step.dot) Day.colors.accent else Day.colors.line))
                    }
                }
                if (step != Step.ALL_SET) {
                    TextButton(onClick = { finish(skipped = true) }) { Text("Skip", color = Day.colors.accent, style = MaterialTheme.typography.labelLarge) }
                } else Spacer(Modifier.width(16.dp))
            }
        }

        AnimatedContent(targetState = step, transitionSpec = { fadeIn() togetherWith fadeOut() }, modifier = Modifier.weight(1f), label = "setup") { s ->
            when (s) {
                Step.GREETING -> Page(
                    mood = MascotMood.WAVE,
                    line = "Hi there! I'm Daydose. I'll help you remember your medicine, every day.",
                    title = "Nice to meet you!",
                    body = "I'll ask you a few quick questions to set things up. It takes about two minutes.",
                ) {
                    Bubble("Hi Daydose! Let's go", selected = false, emoji = "👋") { go(Step.COUNT) }
                    Spacer(Modifier.height(16.dp))
                    LargePrintToggle(settings.easyMode) { on -> store.update { it.copy(easyMode = on) } }
                }

                Step.COUNT -> Page(
                    mood = MascotMood.THINK,
                    line = "First things first.",
                    title = "How many medicines do you take?",
                    body = "Count anything you take on a schedule, like pills, liquids or shots.",
                ) {
                    listOf(0 to "None right now", 1 to "Just 1", 2 to "2", 3 to "More than two").forEach { (n, label) ->
                        Bubble(label, selected = count == n) {
                            count = n
                            go(if (n == 0) Step.STYLE else Step.ADD)
                        }
                    }
                }

                Step.ADD -> Page(
                    mood = MascotMood.HAPPY,
                    line = if (count > 1) "Let's start with one. You can add the rest after." else "Let's add your medicine.",
                    title = "Add your first medicine",
                    body = null,
                    primary = "Continue" to typedName.isNotBlank(),
                    onPrimary = ::saveTyped,
                ) {
                    BigChoiceCard(
                        icon = Icons.Rounded.PhotoCamera,
                        title = "Snap a picture of the label",
                        body = "I'll read the name, dose and directions for you. You check everything before it's saved.",
                        onClick = ::snapLabel,
                    )
                    TextButton(onClick = { labelGallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text("Use a photo you already took", color = Day.colors.accent)
                    }
                    labelError?.let { Text(it, color = Day.colors.warnInk, style = MaterialTheme.typography.bodyMedium) }
                    Text("or type it", style = MaterialTheme.typography.titleMedium, color = Day.colors.muted, modifier = Modifier.padding(top = 4.dp))
                    OutlinedTextField(
                        value = typedName,
                        onValueChange = { typedName = it },
                        label = { Text("Medicine name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    Text("Anything on the label?", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink, modifier = Modifier.padding(top = 4.dp))
                    InstructionPicker(typedInstructions, { typedInstructions = it })
                }

                Step.READING -> Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Mascot(MascotMood.THINK, size = 150.dp)
                    Spacer(Modifier.height(20.dp))
                    Text("Reading your label…", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
                    Spacer(Modifier.height(16.dp))
                    CircularProgressIndicator(color = Day.colors.accent)
                }

                Step.REVIEW -> {
                    val d = draft
                    if (d != null) {
                        com.daydose.app.ui.scan.Review(
                            draft = d,
                            photo = reviewPhoto,
                            bottleNumber = 1,
                            onBack = { back() },
                            onRetake = ::snapLabel,
                            onSaved = { saved, _, _ ->
                                medId = saved.id
                                typedName = saved.name
                                typedInstructions = saved.instructions
                                reviewPhoto = "" // now belongs to the saved medicine
                                draft = null
                                go(Step.PHOTO)
                            },
                        )
                    }
                }

                Step.PHOTO -> PhotoStep(current, onSnap = ::snapPill, onPick = { shape, color ->
                    updateMed({ it.copy(shape = shape, color = color) }) { go(Step.TIMES) }
                }, onSkip = { go(Step.TIMES) })

                Step.TIMES -> TimesStep(current) { times, asNeeded ->
                    updateMed({ old ->
                        when {
                            asNeeded -> old.copy(frequency = Frequency.AS_NEEDED)
                            else -> old.copy(
                                times = times.distinct().sorted().joinToString(","),
                                frequency = if (old.frequency == Frequency.AS_NEEDED) Frequency.DAILY else old.frequency,
                            )
                        }
                    }) {
                        scope.launch { c.scheduler.rescheduleAll() }
                        go(Step.STYLE)
                    }
                }

                Step.STYLE -> Page(
                    mood = MascotMood.THINK,
                    line = "How loud should I be?",
                    title = "How should reminders look?",
                    body = "You can change this for each medicine later.",
                ) {
                    ReminderBlockers()
                    StyleCard(
                        title = "Full screen",
                        body = "Fills the screen and rings, even when your phone is locked. Hard to miss.",
                        selected = settings.defaultAlertStyle == AlertStyle.FULL_SCREEN,
                        full = true,
                    ) {
                        store.update { it.copy(defaultAlertStyle = AlertStyle.FULL_SCREEN) }
                        if (medId > 0) updateMed({ it.copy(alertStyle = AlertStyle.FULL_SCREEN) })
                        go(Step.WALLPAPER)
                    }
                    StyleCard(
                        title = "Small reminder",
                        body = "A notification at the top of the screen with a sound. Quieter.",
                        selected = settings.defaultAlertStyle == AlertStyle.NOTIFICATION,
                        full = false,
                    ) {
                        store.update { it.copy(defaultAlertStyle = AlertStyle.NOTIFICATION) }
                        if (medId > 0) updateMed({ it.copy(alertStyle = AlertStyle.NOTIFICATION) })
                        go(Step.SOUND)
                    }
                }

                Step.WALLPAPER -> Page(
                    mood = MascotMood.PARTY,
                    line = "Ooh, the fun part!",
                    title = "Pick your alarm wallpaper",
                    body = "This is what fills your screen when it's time.",
                    primary = "Continue" to true,
                    onPrimary = { go(Step.SOUND) },
                    mascotSize = 80.dp,
                ) {
                    val photoMed = current
                    AlarmWallpaper.entries.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { w ->
                                WallpaperChoice(
                                    wallpaper = w,
                                    mood = alarmMood(w, settings.mascotMood),
                                    med = photoMed,
                                    selected = settings.wallpaper == w,
                                    modifier = Modifier.weight(1f),
                                ) { store.update { it.copy(wallpaper = w) } }
                            }
                        }
                    }
                }

                Step.SOUND -> SoundStep(
                    selectedId = Sounds.find(context, settings.soundUri)?.id,
                    onPick = { Sounds.choose(context, store, it) },
                    onContinue = { go(Step.ALL_SET) },
                )

                Step.ALL_SET -> Page(
                    mood = MascotMood.PARTY,
                    line = "Woohoo! You did it!",
                    title = "You're all set",
                    body = null,
                    primary = "Complete setup" to true,
                    onPrimary = ::goToMyDay,
                ) {
                    ReminderBlockers()
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Day.colors.card).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        current?.let { m ->
                            val times = m.times.split(",").mapNotNull { it.trim().toIntOrNull() }.joinToString(", ") { formatMinutes(context, it) }
                            SummaryLine("💊", if (m.frequency == Frequency.AS_NEEDED) "${m.displayName}, when needed" else "${m.displayName} at $times")
                        }
                        val full = settings.defaultAlertStyle == AlertStyle.FULL_SCREEN
                        SummaryLine("🔔", if (full) "Full-screen alarm" else "Small reminder")
                        if (full) SummaryLine("🖼️", "${settings.wallpaper.label} wallpaper")
                        SummaryLine("🎵", settings.soundName)
                        if (count > 1) SummaryLine("➕", "Add your other medicines with the + button")
                    }
                    Text("Want to do more? Both are optional.", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink, modifier = Modifier.padding(top = 6.dp))
                    OptionalCard(
                        icon = Icons.Rounded.LocalHospital,
                        title = if (doctorSaved) "Doctor saved" else "Save your doctor's info",
                        body = if (doctorSaved) "You'll find it under Care." else "Keep their name and number handy for calls and visits.",
                        done = doctorSaved,
                    ) { if (!doctorSaved) showDoctor = true }
                    OptionalCard(
                        icon = Icons.Rounded.Favorite,
                        title = "Start tracking blood pressure",
                        body = "See how it works and try a practice reading.",
                        done = BP_INTRO_SEEN in settings.tipsSeen,
                    ) { showBp = true }
                }
            }
        }
    }

    if (showDoctor) {
        SaveDoctorDialog(onDismiss = { showDoctor = false }) { name, phone ->
            showDoctor = false
            scope.launch {
                c.db.careDao().insertContact(Contact(kind = ContactKind.DOCTOR, name = name, phone = phone))
                doctorSaved = true
            }
        }
    }
    if (showBp) {
        BpIntroDialog(onDone = {
            showBp = false
            store.update { it.copy(tipsSeen = it.tipsSeen + BP_INTRO_SEEN) }
        })
    }
    error?.let { msg ->
        AlertDialog(
            onDismissRequest = { error = null },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}

/** One setup screen: Daydose talking, a question, answers, and an optional button at the bottom. */
@Composable
private fun Page(
    mood: MascotMood,
    line: String,
    title: String,
    body: String?,
    primary: Pair<String, Boolean>? = null,
    onPrimary: () -> Unit = {},
    mascotSize: androidx.compose.ui.unit.Dp = 112.dp,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MascotTalk(mood, line, size = mascotSize)
            Text(
                title,
                fontFamily = Manrope, fontWeight = FontWeight.ExtraBold,
                style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink,
                modifier = Modifier.semantics { heading() }.padding(top = 4.dp),
            )
            if (body != null) Text(body, style = MaterialTheme.typography.bodyLarge, color = Day.colors.muted)
            Spacer(Modifier.height(2.dp))
            content()
            Spacer(Modifier.height(8.dp))
        }
        if (primary != null) {
            Box(Modifier.padding(horizontal = 22.dp, vertical = 14.dp)) {
                BigButton(primary.first, onClick = onPrimary, enabled = primary.second)
            }
        }
    }
}

/**
 * Shown while setting up reminders when the phone is blocking them (notifications, alarms,
 * full-screen alerts), with a button to fix each one. Rechecks when the person comes back.
 */
@Composable
private fun ReminderBlockers() {
    val context = LocalContext.current
    fun problems() = com.daydose.app.reminders.ReminderHealth.check(context).filter { !it.ok && it.critical }
    var items by remember { mutableStateOf(problems()) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { items = problems() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        items = problems()
        if (!granted) runCatching {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }
    if (items.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Day.colors.warnBg)
            .border(2.dp, Day.colors.warnInk.copy(alpha = 0.35f), RoundedCornerShape(22.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mascot(MascotMood.SASSY, size = 64.dp)
            Text(
                "Wait! Your phone is blocking me. Turn ${if (items.size == 1) "this" else "these"} on so I can ring for your pills.",
                style = MaterialTheme.typography.titleSmall, color = Day.colors.warnInk, modifier = Modifier.padding(start = 8.dp).weight(1f),
            )
        }
        items.forEach { item ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Day.colors.card).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, color = Day.colors.ink)
                    Text(item.problemText, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                }
                androidx.compose.material3.Button(
                    onClick = {
                        val fix = item.fix
                        if (fix == null && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else if (fix != null) runCatching { context.startActivity(fix) }
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Day.colors.accent),
                ) { Text("Turn on") }
            }
        }
    }
}

/** Bigger text and buttons everywhere (Easy mode), offered right at the start. */
@Composable
private fun LargePrintToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Row(
            Modifier
                .clip(RoundedCornerShape(26.dp))
                .background(if (on) Day.colors.accentSoft else Day.colors.card)
                .border(2.dp, if (on) Day.colors.accent else Day.colors.line, RoundedCornerShape(26.dp))
                .clickable { onChange(!on) }
                .padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Aa", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Day.colors.accent)
            Text("  Large print", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
            Spacer(Modifier.width(10.dp))
            androidx.compose.material3.Switch(
                checked = on, onCheckedChange = onChange,
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Day.colors.accent),
            )
        }
    }
}

/** A big rounded answer. Tapping it answers the question. */
@Composable
private fun Bubble(text: String, selected: Boolean, emoji: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(if (selected) Day.colors.accentSoft else Day.colors.card)
            .border(2.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(30.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (emoji != null) Text(emoji, fontSize = 22.sp, modifier = Modifier.padding(end = 12.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Day.colors.accent)
    }
}

@Composable
private fun BigChoiceCard(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Day.colors.accent)
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(title, color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge)
            Text(body, color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun OutlineChoice(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Day.colors.card)
            .border(2.dp, Day.colors.line, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Day.colors.accentSoft), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Day.colors.accent)
        }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoStep(med: Medication?, onSnap: () -> Unit, onPick: (PillShape, Long) -> Unit, onSkip: () -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    var shape by rememberSaveable { mutableStateOf(med?.shape ?: PillShape.ROUND) }
    var color by rememberSaveable { mutableLongStateOf(med?.color ?: PillColors[1]) }
    Page(
        mood = MascotMood.HAPPY,
        line = "A picture helps you know you've got the right one.",
        title = if (picking) "Pick what it looks like" else "Want a photo of the pill too?",
        body = med?.let { if (picking) "Choose the shape and color of ${it.displayName}." else "For ${it.displayName}." },
        primary = if (picking) "Save the look" to true else null,
        onPrimary = { onPick(shape, color) },
    ) {
        if (!picking) {
            BigChoiceCard(Icons.Rounded.PhotoCamera, "Take a photo of the pill", "Put one pill on a plain surface and snap it.", onSnap)
            OutlineChoice(Icons.Rounded.Palette, "Pick what it looks like", "Choose the shape and color.") { picking = true }
            Bubble("Skip for now", selected = false, onClick = onSkip)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { PillIcon(shape, color, size = 96.dp) }
            Text("Shape", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PillShape.entries.forEach { s ->
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp))
                            .border(2.dp, if (s == shape) Day.colors.accent else Day.colors.line, RoundedCornerShape(16.dp))
                            .clickable { shape = s }.padding(6.dp),
                    ) { PillIcon(s, color, size = 48.dp) }
                }
            }
            Text("Color", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PillColors.forEach { col ->
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Color(col))
                            .border(if (col == color) 3.dp else 1.dp, if (col == color) Day.colors.accent else Day.colors.line, CircleShape)
                            .clickable { color = col },
                    )
                }
            }
            TextButton(onClick = { picking = false; onSnap() }) {
                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(18.dp))
                Text("  Take a photo instead", color = Day.colors.accent)
            }
        }
    }
}

private val SuggestedTimes = listOf(480 to "Morning", 720 to "Midday", 1080 to "Evening", 1260 to "Bedtime")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimesStep(med: Medication?, onSave: (List<Int>, Boolean) -> Unit) {
    val context = LocalContext.current
    val times = remember(med?.id) {
        mutableStateListOf<Int>().apply {
            if (med != null && med.frequency != Frequency.AS_NEEDED) addAll(med.times.split(",").mapNotNull { it.trim().toIntOrNull() })
            if (isEmpty()) add(480)
        }
    }
    var editing by remember { mutableStateOf<Int?>(null) } // index, or -1 for a new custom time
    Page(
        mood = MascotMood.THINK,
        line = "I'll ring at exactly these times.",
        title = "When do you take it?",
        body = "Tap a time to change it. Add as many as you need.",
        primary = "Continue" to times.isNotEmpty(),
        onPrimary = { onSave(times.toList(), false) },
    ) {
        ReminderBlockers()
        times.sorted().forEach { t ->
            val i = times.indexOf(t)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Day.colors.card)
                    .clickable { editing = i }.padding(start = 18.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(formatMinutes(context, t), fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, color = Day.colors.ink, modifier = Modifier.weight(1f))
                Text("Change", color = Day.colors.accent, style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = { times.remove(t) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove ${formatMinutes(context, t)}", tint = Day.colors.muted)
                }
            }
        }
        Text("Quick add", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink, modifier = Modifier.padding(top = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SuggestedTimes.forEach { (m, label) ->
                val on = m in times
                Text(
                    "$label ${formatMinutes(context, m)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) Day.colors.accent else Day.colors.ink,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp))
                        .background(if (on) Day.colors.accentSoft else Day.colors.card)
                        .border(1.5.dp, if (on) Day.colors.accent else Day.colors.line, RoundedCornerShape(20.dp))
                        .clickable { if (on) times.remove(m) else times.add(m) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        OutlineChoice(Icons.Rounded.Add, "Add a custom time", "Pick any time you like.") { editing = -1 }
        TextButton(onClick = { onSave(emptyList(), true) }) { Text("I only take it when I need it", color = Day.colors.accent) }
    }
    editing?.let { i ->
        TimeDialog(
            initialMinutes = if (i >= 0) times.getOrElse(i) { 540 } else 540,
            is24 = is24h(context),
            onDismiss = { editing = null },
            onConfirm = { m ->
                if (i >= 0 && i < times.size) times[i] = m else if (m !in times) times.add(m)
                editing = null
            },
        )
    }
}

@Composable
private fun StyleCard(title: String, body: String, selected: Boolean, full: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) Day.colors.accentSoft else Day.colors.card)
            .border(2.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A tiny phone showing the style.
        Box(
            Modifier.width(56.dp).height(96.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF0F1B2D)).padding(4.dp),
        ) {
            if (full) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(Color(0xFF0E6F68)), contentAlignment = Alignment.Center) {
                    Text("8:00", color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
            } else {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(Color(0xFF34506F))) {
                    Box(Modifier.padding(3.dp).fillMaxWidth().height(16.dp).clip(RoundedCornerShape(5.dp)).background(Color.White))
                }
            }
        }
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(title, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
        }
    }
}

@Composable
private fun WallpaperChoice(wallpaper: AlarmWallpaper, mood: MascotMood, med: Medication?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shadow = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), androidx.compose.ui.geometry.Offset(0f, 2f), 6f))
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(if (selected) 3.dp else 1.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(18.dp)),
        ) {
            AlarmBackdrop(wallpaper)
            Column(Modifier.fillMaxSize().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (wallpaper == AlarmWallpaper.PHOTO) {
                    Spacer(Modifier.height(8.dp))
                    // A clear sample of the pill photo that fills the alarm (theirs once they've taken one).
                    Box(Modifier.size(62.dp).clip(CircleShape).background(Color(0xFFF3F5F7)), contentAlignment = Alignment.Center) {
                        if (med != null && med.pillPhoto.isNotBlank()) com.daydose.app.ui.components.MedImage(med, size = 62.dp)
                        else PillIcon(med?.shape ?: PillShape.CAPSULE, med?.color ?: 0xFF4C7DF0, size = 50.dp)
                    }
                    Text("Your pill photo", color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                } else {
                    Mascot(mood, size = 70.dp)
                }
                Text("8:00", color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, style = shadow)
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF0E6F68)))
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Day.colors.accent),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(15.dp)) }
            }
        }
        Text(wallpaper.label, style = MaterialTheme.typography.titleSmall, color = Day.colors.ink, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoundStep(selectedId: String?, onPick: (com.daydose.app.data.BuiltInSound) -> Unit, onContinue: () -> Unit) {
    val previewer = rememberSoundPreviewer()
    var more by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { previewer.stop() } }
    Page(
        mood = if (previewer.playing != null) MascotMood.MUSIC else MascotMood.HAPPY,
        line = if (previewer.playing != null) "Ooh, I love this one!" else "Tap play to hear each one.",
        title = "Pick your reminder sound",
        body = "This plays at your alarm volume.",
        primary = "Continue" to true,
        onPrimary = { previewer.stop(); onContinue() },
    ) {
        SoundList(Sounds.featured, selectedId, previewer, onPick)
        TextButton(onClick = { more = true }, modifier = Modifier.fillMaxWidth()) {
            Text("or choose from a larger list", color = Day.colors.accent, style = MaterialTheme.typography.titleMedium)
        }
    }
    if (more) {
        ModalBottomSheet(onDismissRequest = { more = false }, containerColor = Day.colors.background) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("All sounds", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
                SoundList(Sounds.all, selectedId, previewer, onPick, compact = true)
                BigButton("Done", onClick = { previewer.stop(); more = false })
            }
        }
    }
}

@Composable
private fun SummaryLine(emoji: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 18.sp, modifier = Modifier.width(30.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink)
    }
}

@Composable
private fun OptionalCard(icon: ImageVector, title: String, body: String, done: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Day.colors.card)
            .border(1.5.dp, if (done) Day.colors.accent else Day.colors.line, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Day.colors.accentSoft), contentAlignment = Alignment.Center) {
            Icon(if (done) Icons.Rounded.Check else icon, contentDescription = null, tint = Day.colors.accent)
        }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
        }
    }
}

@Composable
private fun SaveDoctorDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your doctor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name, like Dr. Lee") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it }, label = { Text("Phone (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), phone.trim()) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
