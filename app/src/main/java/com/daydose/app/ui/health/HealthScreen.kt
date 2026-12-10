package com.daydose.app.ui.health

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.daydose.app.container
import com.daydose.app.data.BpCategory
import com.daydose.app.data.BpReading
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.DayCard
import com.daydose.app.ui.components.WalkStep
import com.daydose.app.ui.components.Walkthrough
import com.daydose.app.ui.components.Walkthroughs
import com.daydose.app.ui.components.walkTarget
import com.daydose.app.util.DeepLink
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import com.daydose.app.ui.theme.Day
import com.daydose.app.util.formatTime
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import com.daydose.app.util.formatMinutes
import com.daydose.app.util.is24h
import java.time.ZoneOffset
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CategoryColors = mapOf(
    BpCategory.NORMAL to Color(0xFF9BD8CF),
    BpCategory.ELEVATED to Color(0xFFF2B865),
    BpCategory.STAGE_1 to Color(0xFFE98A4B),
    BpCategory.STAGE_2 to Color(0xFFC9532B),
    BpCategory.CRISIS to Color(0xFF9F1D1D),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(onOpenReport: () -> Unit = {}) {
    val context = LocalContext.current
    val dao = context.container.db.bpDao()
    val flow = remember { dao.observeAll() }
    val readings by flow.collectAsState(initial = emptyList())
    // The reading open in the entry sheet: id 0 for a new one, otherwise the one being corrected.
    var editing by remember { mutableStateOf<BpReading?>(null) }
    var range by remember { mutableIntStateOf(7) }
    var toDelete by remember { mutableStateOf<BpReading?>(null) }
    var timer by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val startTimer by DeepLink.startBpTimer.collectAsState()
    LaunchedEffect(startTimer) {
        if (startTimer) { timer = true; DeepLink.startBpTimer.value = false }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Blood pressure", style = MaterialTheme.typography.headlineMedium, color = Day.colors.ink)
            }
        }
        val latest = readings.firstOrNull()
        item {
            com.daydose.app.ui.components.DaydoseSays(
                when {
                    latest == null -> "Rest for 5 minutes, measure with your cuff, then tap Add reading. I'll keep track."
                    readings.size == 1 -> "Nice, your first reading! A few more and I'll draw you a chart."
                    else -> "You have ${readings.size} readings. Share a report before your next visit."
                },
                mood = if (latest == null) com.daydose.app.ui.mascot.MascotMood.THINK else com.daydose.app.ui.mascot.MascotMood.PROUD,
            )
        }
        item { Box(Modifier.walkTarget("health_latest")) { LatestCard(latest) } }
        if (readings.size >= 2) {
            item { TrendCard(readings, range) { range = it } }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Add reading", { editing = BpReading(systolic = 0, diastolic = 0) }, modifier = Modifier.walkTarget("health_add"), leading = { Icon(Icons.Rounded.Add, contentDescription = null) })
                OutlinedButton(
                    onClick = { timer = true },
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).walkTarget("health_timer"),
                ) {
                    Icon(Icons.Rounded.Timer, contentDescription = null, tint = Day.colors.accent)
                    Text("  5-minute rest timer", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                }
                OutlinedButton(
                    onClick = onOpenReport,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).walkTarget("health_report"),
                ) {
                    Icon(Icons.Rounded.IosShare, contentDescription = null, tint = Day.colors.accent)
                    Text("  Share report with your doctor", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        item { Box(Modifier.walkTarget("health_reminders")) { BpReminderCard() } }
        if (readings.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 8.dp)) {
                    Text("All readings", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
                    Text("Newest first. Tap a reading to correct it.", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                }
            }
            items(readings, key = { it.id }) { r -> ReadingRow(r) { editing = r } }
        }
    }

    // First visit: Daydose explains how tracking works, then the walkthrough points at the buttons.
    val tipsSeen by context.container.settings.state.collectAsState()
    val introSeen = com.daydose.app.ui.onboarding.BP_INTRO_SEEN in tipsSeen.tipsSeen
    if (!introSeen) {
        com.daydose.app.ui.onboarding.BpIntroDialog(onDone = {
            context.container.settings.update { it.copy(tipsSeen = it.tipsSeen + com.daydose.app.ui.onboarding.BP_INTRO_SEEN) }
        })
    }
    Walkthrough(
        Walkthroughs.HEALTH,
        enabled = introSeen,
        steps = listOf(
            WalkStep(
                "health_add", "Add a reading",
                "After you measure with your cuff, tap here and type the top and bottom numbers. You can add your pulse too.",
            ),
            WalkStep(
                "health_timer", "Rest first",
                "For a truer number, sit quietly for 5 minutes before you measure. This timer counts down for you.",
                needsTarget = true,
            ),
            WalkStep(
                "health_latest", "Your latest reading",
                "Your newest reading shows here. The color tells you its range, from normal to high. Once you have a few, a chart shows how they change.",
                needsTarget = true,
            ),
            WalkStep(
                "health_report", "Share with your doctor",
                "Make a PDF of your readings and doses to show or send to your doctor.",
                needsTarget = true,
            ),
            WalkStep(
                "health_reminders", "Daily reminders",
                "Turn this on and Daydose reminds you to check your blood pressure at the times you pick.",
                needsTarget = true,
            ),
        ),
    )

    editing?.let { current ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { editing = null }, sheetState = sheet, containerColor = Day.colors.card) {
            ReadingForm(
                initial = current,
                onSave = { r ->
                    scope.launch {
                        if (r.id == 0L) dao.insert(r) else dao.update(r)
                        editing = null
                    }
                },
                onDelete = if (current.id == 0L) null else ({ editing = null; toDelete = current }),
            )
        }
    }

    if (timer) {
        RestTimerDialog(
            onDismiss = { timer = false },
            onReady = { timer = false; editing = BpReading(systolic = 0, diastolic = 0) },
        )
    }

    toDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete reading?") },
            text = { Text("${r.systolic}/${r.diastolic} from ${dateTime(context, r.takenAt)}") },
            confirmButton = {
                TextButton(onClick = { scope.launch { dao.delete(r); toDelete = null } }) { Text("Delete", color = Day.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

private fun dateTime(context: android.content.Context, millis: Long): String {
    val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    val day = when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
        else -> date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()))
    }
    return "$day ${formatTime(context, millis)}"
}

@Composable
private fun LatestCard(latest: BpReading?) {
    val context = LocalContext.current
    DayCard {
        if (latest == null) {
            Text("No readings yet", style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
            Text(
                "Sit quietly for 5 minutes, rest your arm at heart level, then take your reading and add it here.",
                style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
            )
            return@DayCard
        }
        val cat = BpCategory.of(latest.systolic, latest.diastolic)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Latest · ${dateTime(context, latest.takenAt)}", style = MaterialTheme.typography.labelMedium, color = Day.colors.muted)
                Text(
                    buildAnnotatedString {
                        append("${latest.systolic}")
                        withStyle(SpanStyle(color = Day.colors.muted)) { append("/") }
                        append("${latest.diastolic}")
                    },
                    style = MaterialTheme.typography.displaySmall, color = Day.colors.ink,
                )
                Text(
                    "mmHg" + (latest.pulse?.let { " · pulse $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                )
            }
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(CategoryColors.getValue(cat).copy(alpha = 0.25f)).padding(horizontal = 12.dp, vertical = 6.dp),
            ) { Text(cat.label, style = MaterialTheme.typography.labelMedium, color = Day.colors.ink) }
        }
        val scale = BpCategory.entries.filter { it != BpCategory.CRISIS }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                scale.forEach { c ->
                    val on = c == cat || (cat == BpCategory.CRISIS && c == BpCategory.STAGE_2)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(8.dp)
                            .then(if (on) Modifier.border(2.dp, Day.colors.ink, RoundedCornerShape(4.dp)) else Modifier)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CategoryColors.getValue(c)),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                scale.forEach { c -> Text(c.label, style = MaterialTheme.typography.labelSmall, color = Day.colors.muted, modifier = Modifier.weight(1f)) }
            }
            Text("Categories follow the 2017 ACC/AHA guideline. This isn't medical advice.", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
            if (cat == BpCategory.CRISIS) {
                Text(
                    "A reading this high can be serious. Wait a few minutes and measure again. If it stays this high, or you have chest pain, shortness of breath, or trouble speaking, call emergency services.",
                    style = MaterialTheme.typography.bodyMedium, color = Day.colors.danger,
                )
            }
        }
    }
}

@Composable
private fun TrendCard(readings: List<BpReading>, range: Int, onRange: (Int) -> Unit) {
    val colors = Day.colors
    val cutoff = System.currentTimeMillis() - range * 86_400_000L
    val points = readings.filter { it.takenAt >= cutoff }.sortedBy { it.takenAt }
    DayCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Trend", style = MaterialTheme.typography.titleMedium, color = colors.ink, modifier = Modifier.weight(1f))
            listOf(7 to "7D", 30 to "30D", 90 to "90D").forEach { (d, label) ->
                val on = d == range
                Box(
                    Modifier
                        .padding(start = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (on) colors.hero else Color.Transparent)
                        .clickable { onRange(d) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(label, style = MaterialTheme.typography.labelSmall, color = if (on) Color.White else colors.muted) }
            }
        }
        if (points.size < 2) {
            Text("Add at least two readings in this period to see a trend.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            return@DayCard
        }
        val avgS = points.map { it.systolic }.average().toInt()
        val avgD = points.map { it.diastolic }.average().toInt()
        Text("Average $avgS/$avgD · ${points.size} readings", style = MaterialTheme.typography.bodySmall, color = colors.muted)
        val lo = (points.minOf { it.diastolic } - 10).coerceAtMost(70)
        val hi = (points.maxOf { it.systolic } + 10).coerceAtLeast(150)
        val t0 = points.first().takenAt
        val t1 = points.last().takenAt.coerceAtLeast(t0 + 1)
        Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            fun x(t: Long) = (t - t0).toFloat() / (t1 - t0) * size.width
            fun y(v: Int) = size.height - (v - lo).toFloat() / (hi - lo) * size.height
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
            listOf(120, 80).forEach { ref ->
                drawLine(colors.line, Offset(0f, y(ref)), Offset(size.width, y(ref)), strokeWidth = 2f, pathEffect = dash)
            }
            fun series(values: List<Int>, color: Color) {
                val path = Path()
                points.forEachIndexed { i, p ->
                    val px = x(p.takenAt); val py = y(values[i])
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                points.forEachIndexed { i, p ->
                    drawCircle(Color.White, radius = 4.5.dp.toPx(), center = Offset(x(p.takenAt), y(values[i])))
                    drawCircle(color, radius = 3.dp.toPx(), center = Offset(x(p.takenAt), y(values[i])))
                }
            }
            series(points.map { it.systolic }, colors.accent)
            series(points.map { it.diastolic }, colors.diastolic)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Legend("Systolic", colors.accent)
            Legend("Diastolic", colors.diastolic)
            Legend("120/80 lines", colors.line)
        }
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.width(14.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Day.colors.muted)
    }
}

@Composable
private fun ReadingRow(r: BpReading, onLongPress: () -> Unit) {
    val context = LocalContext.current
    val cat = BpCategory.of(r.systolic, r.diastolic)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Day.colors.card)
            .clickable(onClick = onLongPress)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(CategoryColors.getValue(cat)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${r.systolic}/${r.diastolic}" + (r.pulse?.let { "  ·  pulse $it" } ?: ""), style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
            Text(
                dateTime(context, r.takenAt) + if (r.note.isNotBlank()) " · ${r.note}" else "",
                style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted, maxLines = 2,
            )
        }
        Text(cat.label, style = MaterialTheme.typography.labelSmall, color = Day.colors.muted)
    }
}

/**
 * Entry and correction form for one reading from any cuff. The date and time default to now and
 * can be moved back for a reading taken earlier.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadingForm(initial: BpReading, onSave: (BpReading) -> Unit, onDelete: (() -> Unit)?) {
    val context = LocalContext.current
    val isNew = initial.id == 0L
    val zone = ZoneId.systemDefault()
    var sys by remember { mutableStateOf(if (isNew) "" else initial.systolic.toString()) }
    var dia by remember { mutableStateOf(if (isNew) "" else initial.diastolic.toString()) }
    var pulse by remember { mutableStateOf(initial.pulse?.toString() ?: "") }
    var note by remember { mutableStateOf(initial.note) }
    val start = Instant.ofEpochMilli(if (isNew) System.currentTimeMillis() else initial.takenAt).atZone(zone)
    var date by remember { mutableStateOf(start.toLocalDate()) }
    var minutes by remember { mutableIntStateOf(start.hour * 60 + start.minute) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }

    val takenAt = date.atTime(minutes / 60, minutes % 60).atZone(zone).toInstant().toEpochMilli()
    val inFuture = takenAt > System.currentTimeMillis() + 60_000L
    val s = sys.toIntOrNull()
    val d = dia.toIntOrNull()
    val numbersOk = s != null && d != null && s in 60..260 && d in 30..180 && s > d
    val valid = numbersOk && !inFuture
    Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (isNew) "New reading" else "Correct reading", style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Systolic (top)", sys, { sys = it }, Modifier.weight(1f))
            NumField("Diastolic", dia, { dia = it }, Modifier.weight(1f))
            NumField("Pulse", pulse, { pulse = it }, Modifier.weight(1f))
        }
        if (s != null && d != null && numbersOk) {
            Text("Category: ${BpCategory.of(s, d).label}", style = MaterialTheme.typography.labelLarge, color = Day.colors.muted)
        } else if (sys.isNotEmpty() && dia.isNotEmpty()) {
            Text("Check the numbers: the top number is usually 90 to 200 and higher than the bottom one.", style = MaterialTheme.typography.bodyMedium, color = Day.colors.danger)
        }
        Text("When was it measured?", style = MaterialTheme.typography.titleSmall, color = Day.colors.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.weight(1f).heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) {
                Text(dayLabel(date), color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
            }
            OutlinedButton(onClick = { pickTime = true }, modifier = Modifier.weight(1f).heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) {
                Text(formatMinutes(context, minutes), color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
            }
        }
        if (inFuture) {
            Text("That time hasn't happened yet. Pick the time the reading was taken.", style = MaterialTheme.typography.bodyMedium, color = Day.colors.danger)
        }
        OutlinedTextField(
            value = note, onValueChange = { note = it.take(200) },
            label = { Text("Note (optional)") }, shape = RoundedCornerShape(14.dp),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Day.colors.accent, unfocusedBorderColor = Day.colors.line),
        )
        BigButton(if (isNew) "Save reading" else "Save correction", {
            if (valid) onSave(
                initial.copy(
                    systolic = s!!, diastolic = d!!,
                    pulse = pulse.toIntOrNull()?.takeIf { it in 25..250 },
                    note = note.trim(), takenAt = takenAt,
                )
            )
        }, enabled = valid)
        if (onDelete != null) {
            TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                Text("Delete this reading", color = Day.colors.danger, style = MaterialTheme.typography.titleSmall)
            }
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(LocalDate.now())
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
    if (pickTime) {
        val state = rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = is24h(context))
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { TextButton(onClick = { minutes = state.hour * 60 + state.minute; pickTime = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("Cancel") } },
            text = { TimePicker(state = state) },
        )
    }
}

private fun dayLabel(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
    }
}

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(3)) },
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        textStyle = MaterialTheme.typography.titleLarge,
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Day.colors.accent, unfocusedBorderColor = Day.colors.line),
        modifier = modifier,
    )
}
