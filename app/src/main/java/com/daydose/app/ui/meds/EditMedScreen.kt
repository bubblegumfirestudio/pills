package com.daydose.app.ui.meds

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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.daydose.app.container
import com.daydose.app.data.ContactKind
import com.daydose.app.data.PhotoStore
import com.daydose.app.ui.care.ContactChooserRow
import com.daydose.app.ui.care.ContactPickerDialog
import com.daydose.app.ui.components.rememberPhotoViewer
import androidx.compose.runtime.collectAsState
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.PillShape
import com.daydose.app.data.Schedule
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.PillColors
import com.daydose.app.ui.components.PillIcon
import com.daydose.app.ui.components.SectionLabel
import com.daydose.app.ui.settings.AlertStylePicker
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope
import com.daydose.app.util.formatMinutes
import com.daydose.app.util.is24h
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val Instructions = listOf("With food", "Empty stomach", "Before bed", "With water")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditMedScreen(medId: Long, onDone: () -> Unit, onFindReference: (Long, Boolean) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    val c = context.container
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(medId == 0L) }
    var original by remember { mutableStateOf<Medication?>(null) }
    var name by remember { mutableStateOf("") }
    var strength by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var shape by remember { mutableStateOf(PillShape.ROUND) }
    var color by remember { mutableStateOf(0xFF4C7DF0) }
    var frequency by remember { mutableStateOf(Frequency.DAILY) }
    val times = remember { mutableStateListOf(480) }
    var daysMask by remember { mutableIntStateOf(0b1111111) }
    var interval by remember { mutableIntStateOf(2) }
    var trackRefills by remember { mutableStateOf(false) }
    var stock by remember { mutableStateOf("") }
    var unitsPerDose by remember { mutableStateOf("1") }
    var active by remember { mutableStateOf(true) }
    var alertStyle by remember { mutableStateOf(c.settings.current.defaultAlertStyle) }
    var editingTime by remember { mutableStateOf<Int?>(null) } // index, or -1 for new
    var confirmDelete by remember { mutableStateOf(false) }
    var nameFocused by remember { mutableStateOf(false) }
    var pillPhoto by remember { mutableStateOf("") }
    var boxPhoto by remember { mutableStateOf("") }
    var pharmacyId by remember { mutableStateOf<Long?>(null) }
    var doctorId by remember { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf<ContactKind?>(null) }
    var directions by remember { mutableStateOf("") }
    // Directions text for which the "update dose too?" offer was answered (or that was loaded).
    var answeredFor by remember { mutableStateOf("") }
    // The saved row, so a reference photo chosen on its own screen shows up here straight away.
    val live by remember(medId) { c.db.medicationDao().observe(medId) }.collectAsState(initial = null)
    val contacts by remember { c.db.careDao().observeContacts() }.collectAsState(initial = emptyList())
    val viewer = rememberPhotoViewer()

    LaunchedEffect(medId) {
        if (medId != 0L) {
            c.db.medicationDao().get(medId)?.let { m ->
                original = m
                name = m.name; strength = m.strength; dose = m.dose; instructions = m.instructions
                shape = m.shape; color = m.color; frequency = m.frequency
                times.clear(); times.addAll(m.timeList.ifEmpty { listOf(480) })
                daysMask = m.daysMask; interval = m.intervalDays.coerceAtLeast(2)
                trackRefills = m.trackRefills; stock = if (m.trackRefills) m.stock.toString() else ""
                unitsPerDose = m.unitsPerDose.toString(); active = m.active; alertStyle = m.alertStyle
                pillPhoto = m.pillPhoto; boxPhoto = m.boxPhoto; pharmacyId = m.pharmacyId; doctorId = m.doctorId
                directions = m.labelDirections; answeredFor = m.labelDirections
            }
            loaded = true
        }
    }

    // Picks up a new reference photo, or a new refill photo, saved on the reference screen.
    LaunchedEffect(live) {
        val l = live ?: return@LaunchedEffect
        val o = original ?: return@LaunchedEffect
        if (pillPhoto == o.pillPhoto) pillPhoto = l.pillPhoto
        original = o.copy(pillPhoto = l.pillPhoto, referencePhoto = l.referencePhoto, referenceInfo = l.referenceInfo, ndc = l.ndc, form = l.form)
    }

    val suggestions = remember(name) {
        if (name.length < 2) emptyList()
        else CommonMeds.filter { it.startsWith(name, ignoreCase = true) && !it.equals(name, ignoreCase = true) }.take(4)
    }

    fun save() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val med = Medication(
            id = original?.id ?: 0,
            name = trimmed,
            strength = strength.trim(),
            dose = dose.trim(),
            instructions = instructions.trim(),
            shape = shape,
            color = color,
            frequency = frequency,
            times = times.distinct().sorted().joinToString(","),
            daysMask = if (daysMask == 0) 0b1111111 else daysMask,
            intervalDays = if (frequency == Frequency.EVERY_N_DAYS) interval else 1,
            startEpochDay = original?.startEpochDay ?: LocalDate.now().toEpochDay(),
            active = active,
            trackRefills = trackRefills,
            stock = stock.toIntOrNull() ?: 0,
            unitsPerDose = unitsPerDose.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            refillWarnDays = original?.refillWarnDays ?: 7,
            alertStyle = alertStyle,
            createdAt = original?.createdAt ?: System.currentTimeMillis(),
            pillPhoto = pillPhoto,
            boxPhoto = boxPhoto,
            pharmacyId = pharmacyId,
            doctorId = doctorId,
            rxNumber = original?.rxNumber.orEmpty(),
            labelDirections = directions.trim(),
            ndc = original?.ndc.orEmpty(),
            form = original?.form?.takeIf { it.isNotBlank() }
                ?: com.daydose.app.scan.LabelParser.suggestFromDirections("$dose $directions").form.label,
            referencePhoto = original?.referencePhoto.orEmpty(),
            referenceInfo = original?.referenceInfo.orEmpty(),
        )
        scope.launch {
            // Photos that were replaced or removed are deleted once the change is saved.
            original?.let { o ->
                listOf(o.pillPhoto, o.boxPhoto).filter { it.isNotBlank() && it != pillPhoto && it != boxPhoto }
                    .forEach { PhotoStore.delete(context, it) }
            }
            // Keeps past doses in history when the schedule changes, then re-arms reminders.
            c.doses.saveMedication(original, med.copy(scheduleSince = original?.scheduleSince ?: 0L))
            c.scheduler.rescheduleAll()
            onDone()
        }
    }

    Column(Modifier.fillMaxSize().background(Day.colors.background).imePadding()) {
        Row(Modifier.padding(start = 6.dp, top = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Day.colors.ink)
            }
            Text(
                if (medId == 0L) "Add a medication" else "Edit medication",
                style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink, modifier = Modifier.weight(1f),
            )
            if (original != null) {
                TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = Day.colors.danger) }
            }
        }

        if (!loaded) return@Column

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Name with offline suggestions
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Name", name, { name = it }, capitalization = KeyboardCapitalization.Words, onFocus = { nameFocused = it })
                if (nameFocused && suggestions.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Day.colors.card)) {
                        suggestions.forEach { s ->
                            Text(
                                s, style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink,
                                modifier = Modifier.fillMaxWidth().clickable { name = s }.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("Strength", strength, { strength = it }, placeholder = "e.g. 10 mg", modifier = Modifier.weight(1f))
                    Field("Dose", dose, { dose = it }, placeholder = "As on the label", modifier = Modifier.weight(1f))
                }
            }

            // Directions, editable. Corrections are saved with the medication.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Directions")
                OutlinedTextField(
                    value = directions,
                    onValueChange = { directions = it },
                    label = { Text("Directions on the label") },
                    placeholder = { Text("e.g. Take 1 tablet by mouth once daily") },
                    minLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Day.colors.card,
                        unfocusedContainerColor = Day.colors.card,
                        focusedBorderColor = Day.colors.accent,
                        unfocusedBorderColor = Day.colors.line,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                original?.rxNumber?.takeIf { it.isNotBlank() }?.let {
                    Text("Rx $it", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                }
                if (directions.trim() != answeredFor.trim()) {
                    val update = remember(directions, dose, frequency, times.size) { directionsUpdate(directions, dose, frequency, times.size) }
                    update?.let { u ->
                        DirectionsUpdateCard(
                            u,
                            onApply = {
                                u.dose?.let { dose = it }
                                u.frequency?.let { frequency = it }
                                u.times?.let { t -> times.clear(); times.addAll(t) }
                                u.daysMask?.let { daysMask = it }
                                u.intervalDays?.let { interval = it.coerceAtLeast(2) }
                                answeredFor = directions
                            },
                            onDismiss = { answeredFor = directions },
                        )
                    }
                }
            }

            // Photos
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Photos (optional)")
                Text(
                    "A photo of the pill and of the bottle label shows on every reminder, so you always know which one to take.",
                    style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                )
                val film = (original?.form ?: "") == "film" || Regex("""\bfilms?\b""", RegexOption.IGNORE_CASE).containsMatchIn("$dose $directions")
                val pillLabel = if (film) "Film or wrapper" else "The pill"
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PhotoSlot(pillLabel, pillPhoto, { pillPhoto = it }, { viewer.show(pillPhoto, pillLabel) }, Modifier.weight(1f))
                    PhotoSlot("Bottle or box label", boxPhoto, { boxPhoto = it }, { viewer.show(boxPhoto, "Bottle or box label") }, Modifier.weight(1f))
                }
                ReferencePhotoRow(
                    med = original,
                    onView = { name -> viewer.show(name, "Reference photo") },
                    onFind = { refill -> original?.let { onFindReference(it.id, refill) } },
                )
            }

            // Looks like
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(if (pillPhoto.isBlank()) "Looks like" else "Icon (used where a photo doesn't fit)")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillShape.entries.forEach { s ->
                        val selected = s == shape
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Day.colors.card)
                                .border(2.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(14.dp))
                                .clickable { shape = s },
                            contentAlignment = Alignment.Center,
                        ) { PillIcon(s, color, size = 40.dp) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillColors.forEach { hex ->
                        val selected = hex == color
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(if (selected) 3.dp else 1.5.dp, if (selected) Day.colors.ink else Day.colors.line, CircleShape)
                                .clickable { color = hex },
                        )
                    }
                }
            }

            // How often
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("How often")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Frequency.DAILY to "Every day",
                        Frequency.SPECIFIC_DAYS to "Some days",
                        Frequency.EVERY_N_DAYS to "Every few days",
                        Frequency.AS_NEEDED to "As needed",
                    ).forEach { (f, label) -> Chip(label, f == frequency) { frequency = f } }
                }
                if (frequency == Frequency.SPECIFIC_DAYS) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.values().forEach { d ->
                            val bit = Schedule.dayBit(d)
                            val on = daysMask and bit != 0
                            Box(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (on) Day.colors.accent else Day.colors.card)
                                    .clickable { daysMask = daysMask xor bit },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    d.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                                    color = if (on) Color.White else Day.colors.ink,
                                    style = MaterialTheme.typography.labelLarge,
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
                if (frequency != Frequency.AS_NEEDED) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        times.forEachIndexed { i, t ->
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Day.colors.card)
                                    .clickable { editingTime = i }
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
                                Modifier
                                    .heightIn(min = 60.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.5.dp, Day.colors.line, RoundedCornerShape(14.dp))
                                    .clickable { editingTime = -1 }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Day.colors.accent)
                                    Text("Add time", color = Day.colors.accent, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }

            if (frequency != Frequency.AS_NEEDED) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel("How to remind me")
                    AlertStylePicker(alertStyle) { alertStyle = it }
                }
            }

            // Instructions
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Instructions")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Instructions.forEach { ins -> Chip(ins, instructions.equals(ins, true)) { instructions = if (instructions.equals(ins, true)) "" else ins } }
                }
                Field("Note (optional)", instructions, { instructions = it }, placeholder = "e.g. take with a full glass of water")
            }

            // Doctor and pharmacy
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Doctor and pharmacy (optional)")
                ContactChooserRow(ContactKind.DOCTOR, "Prescribed by", contacts.firstOrNull { it.id == doctorId }) { picking = ContactKind.DOCTOR }
                ContactChooserRow(ContactKind.PHARMACY, "Filled at", contacts.firstOrNull { it.id == pharmacyId }) { picking = ContactKind.PHARMACY }
            }

            // Refills
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Day.colors.card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Track refills", style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
                        Text("We'll warn you when about 7 days are left", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                    }
                    Switch(
                        checked = trackRefills, onCheckedChange = { trackRefills = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = Day.colors.accent),
                    )
                }
                if (trackRefills) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field("On hand", stock, { stock = it.filter(Char::isDigit).take(5) }, keyboard = KeyboardType.Number, modifier = Modifier.weight(1f))
                        Field("Used per dose", unitsPerDose, { unitsPerDose = it.filter(Char::isDigit).take(3) }, keyboard = KeyboardType.Number, modifier = Modifier.weight(1f))
                    }
                }
            }

            if (original != null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Day.colors.card).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Active", style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
                        Text("Turn off to pause reminders and keep history", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                    }
                    Switch(checked = active, onCheckedChange = { active = it }, colors = SwitchDefaults.colors(checkedTrackColor = Day.colors.accent))
                }
            }
        }

        val needsDose = active && frequency != Frequency.AS_NEEDED && dose.isBlank()
        Column(
            Modifier.padding(horizontal = 22.dp, vertical = 12.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BigButton("Save medication", ::save, enabled = name.isNotBlank() && !needsDose)
            val hint = when {
                name.isBlank() -> "Add the medication's name first."
                needsDose -> "Add how much to take each time, as written on the label."
                else -> null
            }
            hint?.let {
                Text(
                    it, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    editingTime?.let { idx ->
        val initial = if (idx >= 0) times[idx] else (times.lastOrNull()?.plus(240))?.rem(1440) ?: 480
        TimeDialog(
            initialMinutes = initial,
            is24 = is24h(context),
            onDismiss = { editingTime = null },
            onConfirm = { m ->
                if (idx >= 0) times[idx] = m else times.add(m)
                val sorted = times.distinct().sorted()
                times.clear(); times.addAll(sorted)
                editingTime = null
            },
        )
    }

    picking?.let { kind ->
        ContactPickerDialog(
            kind = kind,
            contacts = contacts,
            selectedId = if (kind == ContactKind.DOCTOR) doctorId else pharmacyId,
            onPick = { id -> if (kind == ContactKind.DOCTOR) doctorId = id else pharmacyId = id; picking = null },
            onAdd = { new ->
                scope.launch {
                    val id = c.db.careDao().insertContact(new)
                    if (kind == ContactKind.DOCTOR) doctorId = id else pharmacyId = id
                    picking = null
                }
            },
            onDismiss = { picking = null },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${original?.name}?") },
            text = { Text("This removes the medication and its dose history. To keep the history, pause it instead.") },
            confirmButton = {
                TextButton(onClick = {
                    val m = original ?: return@TextButton
                    scope.launch {
                        c.db.medicationDao().delete(m)
                        m.photoFiles.forEach { PhotoStore.delete(context, it) }
                        c.scheduler.rescheduleAll()
                        confirmDelete = false
                        onDone()
                    }
                }) { Text("Delete", color = Day.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    onFocus: ((Boolean) -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, capitalization = capitalization),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Day.colors.card,
            unfocusedContainerColor = Day.colors.card,
            focusedBorderColor = Day.colors.accent,
            unfocusedBorderColor = Day.colors.line,
        ),
        modifier = modifier.then(
            if (onFocus != null) Modifier.onFocusChanged { onFocus(it.isFocused) } else Modifier
        ),
    )
}

@Composable
internal fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Day.colors.accentSoft else Day.colors.card)
            .border(if (selected) 2.dp else 1.5.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = Day.colors.ink) }
}

@Composable
internal fun Stepper(value: Int, onChange: (Int) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).background(Day.colors.card),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { onChange(value - 1) }) { Text("−", style = MaterialTheme.typography.titleLarge, color = Day.colors.ink) }
        Text("$value", style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
        TextButton(onClick = { onChange(value + 1) }) { Text("+", style = MaterialTheme.typography.titleLarge, color = Day.colors.ink) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(initialMinutes: Int, is24: Boolean, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = initialMinutes / 60, initialMinute = initialMinutes % 60, is24Hour = is24)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state = state) },
    )
}

/** The confirmed reference photo, with ways to find one or replace it after a refill. */
@Composable
private fun ReferencePhotoRow(med: Medication?, onView: (String) -> Unit, onFind: (Boolean) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Day.colors.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (med == null) {
            Text(
                "After you save, you can find a reference photo of this exact product.",
                style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
            )
            return@Column
        }
        if (med.referencePhoto.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                com.daydose.app.ui.components.PhotoThumb(
                    med.referencePhoto, 72.dp,
                    Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)),
                ) { onView(med.referencePhoto) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Reference photo", style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
                    Text(med.referenceInfo, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                }
            }
            TextButton(onClick = { onFind(true) }) { Text("Update photo for new refill", color = Day.colors.accent) }
        } else {
            Text("Reference photo", style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
            Text(
                "Compare your photo with the official picture of this exact product, found by the code on the label or the markings on the pill.",
                style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
            )
            Row {
                TextButton(onClick = { onFind(false) }) { Text("Find reference photo", color = Day.colors.accent) }
                TextButton(onClick = { onFind(true) }) { Text("New refill", color = Day.colors.accent) }
            }
        }
    }
}
