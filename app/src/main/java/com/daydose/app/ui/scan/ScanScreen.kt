package com.daydose.app.ui.scan

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.daydose.app.container
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.PhotoStore
import com.daydose.app.data.PillShape
import com.daydose.app.data.Schedule
import com.daydose.app.scan.LabelDraft
import com.daydose.app.scan.LabelParser
import com.daydose.app.scan.LabelReader
import com.daydose.app.scan.Read
import com.daydose.app.scan.ScheduleKind
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.PhotoThumb
import com.daydose.app.ui.components.PillColors
import com.daydose.app.ui.components.SectionLabel
import com.daydose.app.ui.components.rememberPhotoViewer
import com.daydose.app.ui.meds.Chip
import com.daydose.app.ui.meds.DirectionsUpdateCard
import com.daydose.app.ui.meds.directionsUpdate
import com.daydose.app.ui.meds.Stepper
import com.daydose.app.ui.meds.TimeDialog
import com.daydose.app.ui.meds.scheduleSummary
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope
import com.daydose.app.util.formatMinutes
import com.daydose.app.util.is24h
import kotlinx.coroutines.launch
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private sealed interface Step {
    data object Intro : Step
    data object Reading : Step
    data class Unreadable(val photo: String) : Step
    data class Review(val draft: LabelDraft, val photo: String) : Step
    data class Saved(val med: Medication, val updated: Boolean, val productChanged: Boolean) : Step
}

/**
 * Add a medication by photographing its pharmacy label, one bottle at a time. The photo fills in
 * an editable draft; nothing is saved and no reminder starts until the person has checked it.
 */
@Composable
fun ScanScreen(onDone: () -> Unit, onTypeIn: () -> Unit, onFindReference: (Long, Boolean) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<Step>(Step.Intro) }
    var added by rememberSaveable { mutableIntStateOf(0) }
    var capturePath by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun discardPhoto() {
        when (val s = step) {
            is Step.Review -> PhotoStore.delete(context, s.photo)
            is Step.Unreadable -> PhotoStore.delete(context, s.photo)
            else -> Unit
        }
    }

    fun readFrom(uri: Uri, cleanup: File?) {
        discardPhoto()
        step = Step.Reading
        scope.launch {
            val draft = LabelReader.read(context, uri)
            val photo = PhotoStore.import(context, uri).orEmpty()
            cleanup?.delete()
            step = when {
                draft == null && photo.isBlank() -> {
                    error = "Couldn't open that photo. Please try again."
                    Step.Intro
                }
                draft == null || draft.unreadable -> Step.Unreadable(photo)
                else -> Step.Review(draft, photo)
            }
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = capturePath.takeIf { it.isNotBlank() }?.let(::File)
        capturePath = ""
        if (ok && f != null && f.length() > 0) readFrom(Uri.fromFile(f), f) else f?.delete()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) readFrom(uri, null)
    }

    fun takePhoto() {
        val (file, uri) = PhotoStore.newCaptureUri(context)
        capturePath = file.path
        if (runCatching { camera.launch(uri) }.isFailure) {
            file.delete(); capturePath = ""
            error = "No camera app was found. Choose a photo of the label from your gallery instead."
        }
    }

    fun pickPhoto() = gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    fun leave() {
        discardPhoto()
        onDone()
    }

    BackHandler(enabled = step is Step.Review || step is Step.Unreadable) {
        discardPhoto()
        step = Step.Intro
    }

    Column(Modifier.fillMaxSize().background(Day.colors.background)) {
        when (val s = step) {
            Step.Intro -> Intro(
                added = added,
                onBack = ::leave,
                onCamera = ::takePhoto,
                onGallery = ::pickPhoto,
                onTypeIn = onTypeIn,
            )
            Step.Reading -> Reading()
            is Step.Unreadable -> Unreadable(
                photo = s.photo,
                onBack = { discardPhoto(); step = Step.Intro },
                onRetake = ::takePhoto,
                onTypeIn = { discardPhoto(); onTypeIn() },
            )
            is Step.Review -> Review(
                draft = s.draft,
                photo = s.photo,
                bottleNumber = added + 1,
                onBack = { discardPhoto(); step = Step.Intro },
                onRetake = ::takePhoto,
                onSaved = { med, updated, productChanged ->
                    added++
                    step = Step.Saved(med, updated, productChanged)
                },
            )
            is Step.Saved -> Saved(
                med = s.med,
                updated = s.updated,
                productChanged = s.productChanged,
                added = added,
                onNext = ::takePhoto,
                onDone = onDone,
                onFindReference = { onFindReference(s.med.id, s.productChanged) },
            )
        }
    }

    error?.let { msg ->
        AlertDialog(
            onDismissRequest = { error = null },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit, subtitle: String? = null) {
    Row(Modifier.padding(start = 6.dp, top = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Day.colors.ink)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted) }
        }
    }
}

@Composable
private fun Intro(added: Int, onBack: () -> Unit, onCamera: () -> Unit, onGallery: () -> Unit, onTypeIn: () -> Unit) {
    TopBar("Add a medicine", onBack)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        com.daydose.app.ui.components.DaydoseSays(
            if (added > 0) "Nice! That's $added so far. Ready for the next bottle?" else "Let's add your medicine. I'll read the label for you.",
            mood = if (added > 0) com.daydose.app.ui.mascot.MascotMood.PROUD else com.daydose.app.ui.mascot.MascotMood.HAPPY,
        )
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Day.colors.accent).clickable(onClick = onCamera).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text("Snap a picture of the label", color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge)
                Text("I'll read the name, dose and directions. You check everything before it's saved.", color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        TextButton(onClick = onGallery) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(18.dp))
            Text("  Use a photo you already took", color = Day.colors.accent, style = MaterialTheme.typography.titleSmall)
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Tip(Icons.Rounded.CameraAlt, "One bottle at a time. Turn it so the directions face you.")
            Tip(Icons.Rounded.WbSunny, "Use good light, hold steady, and fill the screen with the label.")
            Tip(Icons.Rounded.Lock, "The photo is read on your phone. Nothing is uploaded.")
        }

        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(30.dp)).background(Day.colors.card)
                .border(2.dp, Day.colors.line, RoundedCornerShape(30.dp)).clickable(onClick = onTypeIn).padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = null, tint = Day.colors.accent)
            Text("  or type it", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
        }
        Spacer(Modifier.height(12.dp).navigationBarsPadding())
    }
}

@Composable
private fun Tip(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Day.colors.card), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(22.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Reading() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        com.daydose.app.ui.mascot.Mascot(com.daydose.app.ui.mascot.MascotMood.THINK, size = 150.dp)
        Spacer(Modifier.height(12.dp))
        CircularProgressIndicator(color = Day.colors.accent, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(16.dp))
        Text("Reading the label…", style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
        Text("This takes a few seconds.", style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
    }
}

@Composable
private fun Unreadable(photo: String, onBack: () -> Unit, onRetake: () -> Unit, onTypeIn: () -> Unit) {
    val viewer = rememberPhotoViewer()
    TopBar("Couldn't read the label", onBack)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        com.daydose.app.ui.components.DaydoseSays("Hmm, I couldn't read that one. Try again in good light, or type it in.", mood = com.daydose.app.ui.mascot.MascotMood.THINK)
        if (photo.isNotBlank()) {
            PhotoThumb(photo, size = 400.dp, modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(18.dp))) {
                viewer.show(photo, "Your photo")
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Day.colors.warnBg).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Day.colors.warnInk)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("We couldn't find a medicine name or directions in this photo.", style = MaterialTheme.typography.titleSmall, color = Day.colors.warnInk)
                Text(
                    "Try again closer to the label, in brighter light, with the directions facing the camera. A round bottle may need a photo of the side with the directions.",
                    style = MaterialTheme.typography.bodyMedium, color = Day.colors.warnInk,
                )
            }
        }
        BigButton("Retake photo", onRetake, leading = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) })
        OutlinedButton(onClick = onTypeIn, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Icon(Icons.Rounded.Edit, contentDescription = null, tint = Day.colors.accent)
            Text("  Type it in instead", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
        }
    }
}

private fun defaultTimes(kind: ScheduleKind, times: List<Int>) = times.ifEmpty { listOf(480) }.let {
    if (kind == ScheduleKind.AS_NEEDED || kind == ScheduleKind.UNCLEAR) listOf(480) else it
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Review(
    draft: LabelDraft,
    photo: String,
    bottleNumber: Int,
    onBack: () -> Unit,
    onRetake: () -> Unit,
    onSaved: (Medication, Boolean, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val c = context.container
    val scope = rememberCoroutineScope()
    val viewer = rememberPhotoViewer()
    val meds by remember { c.db.medicationDao().observeAll() }.collectAsState(initial = emptyList())

    var name by remember(draft) { mutableStateOf(draft.name.value) }
    var strength by remember(draft) { mutableStateOf(draft.strength.value) }
    var dose by remember(draft) { mutableStateOf(draft.dose.value) }
    var directions by remember(draft) { mutableStateOf(draft.directions.value) }
    var instructions by remember(draft) { mutableStateOf(draft.instructions) }
    var stock by remember(draft) { mutableStateOf(draft.quantity?.toString().orEmpty()) }
    // Reminders are on only when the label gives a clear, regular schedule.
    var remind by remember(draft) { mutableStateOf(draft.schedule.schedulable) }
    var frequency by remember(draft) { mutableStateOf(if (draft.schedule.schedulable) draft.schedule.frequency else Frequency.DAILY) }
    val times = remember(draft) { mutableStateListOf<Int>().apply { addAll(defaultTimes(draft.schedule.kind, draft.schedule.times)) } }
    var daysMask by remember(draft) { mutableIntStateOf(draft.schedule.daysMask) }
    var interval by remember(draft) { mutableIntStateOf(draft.schedule.intervalDays.coerceAtLeast(2)) }
    var confirmed by remember(draft) { mutableStateOf(false) }
    var editingTime by remember { mutableStateOf<Int?>(null) }
    var showAllText by remember { mutableStateOf(false) }
    var askMatch by remember { mutableStateOf<Medication?>(null) }
    var saving by remember { mutableStateOf(false) }
    // Directions text for which the person already answered the "update dose too?" offer.
    var answeredFor by remember(draft) { mutableStateOf(draft.directions.value) }

    val match = remember(name, meds) { LabelParser.findMatch(name, draft.rxNumber, meds) }
    val unclearOrPrn = draft.schedule.kind == ScheduleKind.AS_NEEDED || draft.schedule.kind == ScheduleKind.UNCLEAR
    val needsDay = draft.schedule.kind == ScheduleKind.SPECIFIC_DAYS && draft.schedule.read != Read.OK

    fun buildMed(base: Medication?): Medication {
        val scheduled = remind && times.isNotEmpty()
        val freq = if (scheduled) frequency else Frequency.AS_NEEDED
        val units = com.daydose.app.data.DoseAmount.units(dose) ?: base?.unitsPerDose ?: 1
        val qty = stock.trim().toIntOrNull()
        val today = LocalDate.now().toEpochDay()
        val nextColor = PillColors.drop(1)[meds.size % (PillColors.size - 1)]
        val shape = draft.shape ?: base?.shape ?: PillShape.ROUND
        return (base ?: Medication(name = name, startEpochDay = today, color = nextColor, shape = shape, alertStyle = c.settings.current.defaultAlertStyle)).copy(
            name = name.trim(),
            strength = strength.trim(),
            dose = dose.trim(),
            instructions = instructions.trim(),
            frequency = freq,
            times = times.distinct().sorted().joinToString(","),
            daysMask = if (daysMask == 0) 0b1111111 else daysMask,
            intervalDays = if (freq == Frequency.EVERY_N_DAYS) interval else 1,
            startEpochDay = if (base == null || (freq == Frequency.EVERY_N_DAYS && base.frequency != Frequency.EVERY_N_DAYS)) today else base.startEpochDay,
            active = true,
            trackRefills = if (qty != null) true else base?.trackRefills ?: false,
            stock = qty ?: base?.stock ?: 0,
            unitsPerDose = units,
            boxPhoto = photo.ifBlank { base?.boxPhoto.orEmpty() },
            rxNumber = draft.rxNumber.ifBlank { base?.rxNumber.orEmpty() },
            labelDirections = directions.trim(),
            ndc = draft.ndc.ifBlank { base?.ndc.orEmpty() },
            form = draft.form.label.ifBlank { base?.form.orEmpty() },
        )
    }

    fun save(into: Medication?) {
        if (saving) return
        saving = true
        val med = buildMed(into)
        scope.launch {
            val saved = if (into == null) {
                med.copy(id = c.doses.saveMedication(null, med))
            } else {
                if (into.boxPhoto.isNotBlank() && into.boxPhoto != med.boxPhoto) PhotoStore.delete(context, into.boxPhoto)
                // Goes through the repository so a changed schedule keeps the old doses in history.
                val updated = med.copy(scheduleSince = into.scheduleSince)
                c.doses.saveMedication(into, updated)
                c.db.medicationDao().get(updated.id) ?: updated
            }
            c.scheduler.rescheduleAll()
            // A refill whose product code differs may look different: offer a new reference photo.
            val productChanged = into != null && into.ndc.isNotBlank() && draft.ndc.isNotBlank() &&
                !com.daydose.app.scan.Ndc.same(into.ndc, draft.ndc)
            onSaved(saved, into != null, productChanged)
        }
    }

    fun onSavePressed() {
        if (match != null) askMatch = match else save(null)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Check the label", onBack, subtitle = "Bottle $bottleNumber")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            com.daydose.app.ui.components.DaydoseSays(
                "Here's what I read. Fix any spelling, check the boxes that are on the label, then save.",
                mood = com.daydose.app.ui.mascot.MascotMood.THINK,
            )
            // What the label says, to compare against.
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Day.colors.card).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (photo.isNotBlank()) {
                        PhotoThumb(photo, size = 96.dp, modifier = Modifier.size(96.dp).clip(RoundedCornerShape(14.dp))) {
                            viewer.show(photo, "The label you scanned")
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionLabel("DIRECTIONS ON THE LABEL")
                        if (draft.directions.read == Read.MISSING) {
                            Text("We couldn't find the directions in this photo.", style = MaterialTheme.typography.bodyLarge, color = Day.colors.warnInk)
                        } else {
                            Text(
                                "“${draft.directions.value}”",
                                style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, color = Day.colors.ink,
                            )
                        }
                        if (photo.isNotBlank()) {
                            Text("Tap the photo to zoom in", style = MaterialTheme.typography.labelSmall, color = Day.colors.muted)
                        }
                    }
                }
                val extras = listOfNotNull(
                    draft.rxNumber.takeIf { it.isNotBlank() }?.let { "Rx $it" },
                    draft.quantity?.let { "Qty $it" },
                    draft.refills.takeIf { it.isNotBlank() }?.let { if (it == "0") "No refills" else "Refills $it" },
                    draft.prescriber.takeIf { it.isNotBlank() }?.let { "Dr. $it" },
                )
                if (extras.isNotEmpty()) {
                    Text(extras.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                }
                Text(
                    if (showAllText) "Hide the text we read" else "Show all the text we read",
                    style = MaterialTheme.typography.labelLarge, color = Day.colors.accent,
                    modifier = Modifier.clickable { showAllText = !showAllText }.padding(vertical = 4.dp),
                )
                if (showAllText) {
                    Text(draft.lines.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                }
            }

            if (draft.needsAttention) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Day.colors.warnBg).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Day.colors.warnInk)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Some parts were hard to read. They're marked below. Retake the photo, or type them in.",
                            style = MaterialTheme.typography.bodyMedium, color = Day.colors.warnInk,
                        )
                        Text(
                            "Retake photo", style = MaterialTheme.typography.labelLarge, color = Day.colors.warnInk,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onRetake).padding(vertical = 4.dp),
                        )
                    }
                }
            }

            if (match != null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Day.colors.accentSoft).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = Day.colors.accent)
                    Text(
                        "${match.displayName} is already on your list. When you save, Daydose will ask whether to update it instead of adding a second reminder.",
                        style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink, modifier = Modifier.weight(1f),
                    )
                }
            }

            // The medicine
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Medicine")
                ScanField("Name", name, { name = it }, draft.name.read, name != draft.name.value, capitalization = KeyboardCapitalization.Words)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScanField("Strength", strength, { strength = it }, draft.strength.read, strength != draft.strength.value, Modifier.weight(1f), placeholder = "e.g. 10 mg")
                    ScanField("Each dose", dose, { dose = it }, draft.dose.read, dose != draft.dose.value, Modifier.weight(1f), placeholder = "As on the label")
                }
                if (draft.dose.read != Read.MISSING && dose == draft.dose.value && dose.isNotBlank()) {
                    Text(
                        "Suggested from the directions. Please check it against the label.",
                        style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                    )
                } else if (dose.isBlank() && draft.doseHint.isNotBlank()) {
                    Text(
                        "We left the dose blank because it wasn't clear. The label seems to say “${draft.doseHint.lowercase()}”. Type the dose as the label shows it, for example 2 tablets.",
                        style = MaterialTheme.typography.bodySmall, color = Day.colors.warnInk,
                    )
                } else if (dose.isBlank()) {
                    Text(
                        "We left the dose blank because we couldn't read it. Type it as the label shows it.",
                        style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                    )
                }
            }

            // Directions
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Directions")
                ScanField(
                    "Directions", directions, { directions = it }, draft.directions.read, directions != draft.directions.value,
                    singleLine = false, placeholder = "e.g. Take 1 tablet by mouth once daily",
                )
                if (directions.trim() != answeredFor.trim()) {
                    val update = remember(directions, dose, frequency, remind, times.size) {
                        directionsUpdate(directions, dose, if (remind) frequency else Frequency.AS_NEEDED, times.size)
                    }
                    update?.let { u ->
                        DirectionsUpdateCard(
                            u,
                            onApply = {
                                u.dose?.let { dose = it }
                                when (u.frequency) {
                                    null -> Unit
                                    Frequency.AS_NEEDED -> remind = false
                                    else -> { remind = true; frequency = u.frequency }
                                }
                                u.times?.let { t -> times.clear(); times.addAll(t) }
                                u.daysMask?.let { daysMask = it }
                                u.intervalDays?.let { interval = it.coerceAtLeast(2) }
                                answeredFor = directions
                                // The new values must be checked again before reminders start.
                                confirmed = false
                            },
                            onDismiss = { answeredFor = directions },
                        )
                    }
                }
                com.daydose.app.ui.meds.InstructionPicker(instructions, { instructions = it })
            }

            // Reminders
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Reminders")
                if (draft.schedule.summary.isNotBlank()) {
                    Text(
                        "From the label: ${draft.schedule.summary}",
                        style = MaterialTheme.typography.titleSmall, color = Day.colors.ink,
                    )
                }
                if (unclearOrPrn || needsDay || draft.schedule.note.isNotBlank()) {
                    val warn = draft.schedule.read != Read.OK
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(if (warn) Day.colors.warnBg else Day.colors.accentSoft).padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(if (warn) Icons.Rounded.ErrorOutline else Icons.Rounded.Info, contentDescription = null, tint = if (warn) Day.colors.warnInk else Day.colors.accent)
                        Text(draft.schedule.note, style = MaterialTheme.typography.bodyMedium, color = if (warn) Day.colors.warnInk else Day.colors.ink, modifier = Modifier.weight(1f))
                    }
                }

                if (unclearOrPrn && !remind) {
                    OutlinedButton(onClick = { remind = true }, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Pick reminder times myself", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                    }
                }

                if (remind) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Frequency.DAILY to "Every day",
                            Frequency.SPECIFIC_DAYS to "Some days",
                            Frequency.EVERY_N_DAYS to "Every few days",
                        ).forEach { (f, label) -> Chip(label, f == frequency) { frequency = f } }
                    }
                    if (frequency == Frequency.SPECIFIC_DAYS) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DayOfWeek.values().forEach { d ->
                                val bit = Schedule.dayBit(d)
                                val on = daysMask and bit != 0
                                Box(
                                    Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                                        .background(if (on) Day.colors.accent else Day.colors.card)
                                        .border(if (needsDay && !on) 1.5.dp else 0.dp, if (needsDay && !on) Day.colors.warnInk.copy(alpha = 0.4f) else Color.Transparent, RoundedCornerShape(12.dp))
                                        .clickable { daysMask = daysMask xor bit },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        d.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                                        color = if (on) Color.White else Day.colors.ink, style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                    if (frequency == Frequency.EVERY_N_DAYS) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Every", color = Day.colors.ink, style = MaterialTheme.typography.bodyLarge)
                            Stepper(interval, { interval = it.coerceIn(2, 90) })
                            Text("days, starting today", color = Day.colors.ink, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Text("Remind me at", style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        times.forEachIndexed { i, t ->
                            Row(
                                Modifier.clip(RoundedCornerShape(14.dp)).background(Day.colors.card).clickable { editingTime = i }
                                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text("Dose ${i + 1}", style = MaterialTheme.typography.labelSmall, color = Day.colors.muted)
                                    Text(formatMinutes(context, t), style = MaterialTheme.typography.titleLarge, fontFamily = Manrope, color = Day.colors.ink)
                                }
                                if (times.size > 1) {
                                    IconButton(onClick = { times.removeAt(i) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove dose ${i + 1}", tint = Day.colors.muted, modifier = Modifier.size(18.dp))
                                    }
                                } else Spacer(Modifier.width(10.dp))
                            }
                        }
                        if (times.size < 8) {
                            Box(
                                Modifier.heightIn(min = 60.dp).clip(RoundedCornerShape(14.dp)).border(1.5.dp, Day.colors.line, RoundedCornerShape(14.dp))
                                    .clickable { editingTime = -1 }.padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Day.colors.accent)
                                    Text("Add time", color = Day.colors.accent, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                    Text("Tap a time to change it. Pick times that fit your day.", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                    if (unclearOrPrn) {
                        TextButton(onClick = { remind = false }) { Text("No scheduled reminders for this one", color = Day.colors.accent) }
                    }
                } else if (!unclearOrPrn) {
                    TextButton(onClick = { remind = true }) { Text("Turn scheduled reminders back on", color = Day.colors.accent) }
                }
            }

            // Supply
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Refill reminder (optional)")
                ScanField(
                    "How many are in the bottle", stock, { v -> stock = v.filter { it.isDigit() }.take(4) }, Read.OK, false,
                    keyboard = KeyboardType.Number, placeholder = "e.g. 30",
                )
            }

            // Confirm
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(if (confirmed) Day.colors.accentSoft else Day.colors.card)
                    .border(1.5.dp, if (confirmed) Day.colors.accent else Day.colors.line, RoundedCornerShape(18.dp))
                    .clickable { confirmed = !confirmed }.padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = confirmed, onCheckedChange = { confirmed = it },
                    colors = CheckboxDefaults.colors(checkedColor = Day.colors.accent),
                )
                Text(
                    "I compared the name, strength, dose, directions and how often with the label, and they're right.",
                    style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink, modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        val scheduled = remind && times.isNotEmpty() && !(frequency == Frequency.SPECIFIC_DAYS && daysMask == 0)
        val needsDose = scheduled && dose.isBlank()
        val ready = confirmed && name.isNotBlank() && !needsDose && !saving
        Column(
            Modifier.fillMaxWidth().background(Day.colors.background).padding(horizontal = 22.dp, vertical = 12.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BigButton(
                if (scheduled) "Turn on reminders" else "Save medicine",
                ::onSavePressed,
                enabled = ready && (!remind || scheduled),
            )
            Text(
                when {
                    name.isBlank() -> "Add the medicine's name first."
                    needsDose -> "Add how much to take each time, as written on the label."
                    !confirmed -> "Check the box above once you've compared it with the bottle."
                    scheduled -> "Reminders start after you save."
                    else -> "Saved without scheduled reminders. You can log doses from Today."
                },
                style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    editingTime?.let { idx ->
        val initial = if (idx >= 0) times[idx] else (times.maxOrNull()?.plus(240)?.coerceAtMost(1320) ?: 480)
        TimeDialog(initial, is24h(context), onDismiss = { editingTime = null }) { m ->
            if (idx >= 0) times[idx] = m else times.add(m)
            times.sort()
            editingTime = null
        }
    }

    askMatch?.let { existing ->
        AlertDialog(
            onDismissRequest = { askMatch = null },
            title = { Text("Already on your list") },
            text = {
                Text(
                    "You already have ${existing.displayName} (${scheduleSummary(existing) { formatMinutes(context, it) }}). " +
                        "Update that entry with this label? Its history and photos are kept.",
                )
            },
            confirmButton = {
                TextButton(onClick = { askMatch = null; save(existing) }) { Text("Update it") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { askMatch = null }) { Text("Cancel") }
                    TextButton(onClick = { askMatch = null; save(null) }) { Text("Add as new") }
                }
            },
        )
    }
}

/** A text field that is outlined in orange while it still holds a part we couldn't read clearly. */
@Composable
private fun ScanField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    read: Read,
    edited: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
) {
    val flag = !edited && (read != Read.OK || value.isBlank() && read == Read.MISSING)
    val border = if (flag) Day.colors.warnInk else Day.colors.line
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, capitalization = capitalization),
        supportingText = if (flag) {
            {
                Text(
                    if (read == Read.MISSING) "Couldn't read this. Type it in or retake the photo." else "Please check this against the bottle.",
                    color = Day.colors.warnInk,
                )
            }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = if (flag) Day.colors.warnBg else Day.colors.card,
            unfocusedContainerColor = if (flag) Day.colors.warnBg else Day.colors.card,
            focusedBorderColor = if (flag) Day.colors.warnInk else Day.colors.accent,
            unfocusedBorderColor = border,
        ),
        modifier = modifier,
    )
}

@Composable
private fun Saved(
    med: Medication,
    updated: Boolean,
    productChanged: Boolean,
    added: Int,
    onNext: () -> Unit,
    onDone: () -> Unit,
    onFindReference: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        com.daydose.app.ui.mascot.Mascot(com.daydose.app.ui.mascot.MascotMood.PARTY, size = 150.dp)
        Text(
            if (updated) "${med.displayName} updated" else "${med.displayName} added",
            style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink, textAlign = TextAlign.Center,
        )
        Text(
            if (med.frequency == Frequency.AS_NEEDED) "No scheduled reminders. Log a dose from Today whenever you take it."
            else "Reminders are on: " + scheduleSummary(med) { formatMinutes(context, it) },
            style = MaterialTheme.typography.bodyLarge, color = Day.colors.muted, textAlign = TextAlign.Center,
        )
        Text(
            "$added ${if (added == 1) "medicine" else "medicines"} added this time.",
            style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
        )
        ReferenceOffer(med, productChanged, onFindReference)
        Spacer(Modifier.height(4.dp))
        BigButton("Scan next bottle", onNext, leading = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) })
        OutlinedButton(onClick = onDone, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text("I'm done", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** After a label is saved: offer a reference photo of the exact product to compare refills against. */
@Composable
private fun ReferenceOffer(med: Medication, productChanged: Boolean, onFind: () -> Unit) {
    val film = med.form == "film"
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(if (productChanged) Day.colors.warnBg else Day.colors.card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.ImageSearch, contentDescription = null, tint = if (productChanged) Day.colors.warnInk else Day.colors.accent)
            Text(
                if (productChanged) "This refill has a different product code" else "Find reference photo",
                style = MaterialTheme.typography.titleSmall, color = if (productChanged) Day.colors.warnInk else Day.colors.ink,
            )
        }
        Text(
            when {
                productChanged -> "The maker may have changed, so it can look different. Update the photo so reminders show what you have now."
                film -> "See the official picture of this film's package next to your own photo of the wrapper."
                else -> "See the official picture of this exact pill next to your own photo, so you can tell them apart at a glance."
            },
            style = MaterialTheme.typography.bodyMedium, color = if (productChanged) Day.colors.warnInk else Day.colors.muted,
        )
        OutlinedButton(onClick = onFind, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (productChanged) "Update photo for new refill" else "Find reference photo", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
        }
    }
}

