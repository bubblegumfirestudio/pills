package com.daydose.app.ui.history

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.daydose.app.container
import com.daydose.app.data.DaySummary
import com.daydose.app.data.DoseStatus
import com.daydose.app.data.Schedule
import com.daydose.app.ui.components.DayCard
import com.daydose.app.ui.theme.Day
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HistoryScreen() {
    val context = LocalContext.current
    val c = context.container
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    var month by remember { mutableStateOf(YearMonth.now()) }
    var monthDays by remember { mutableStateOf<List<DaySummary>>(emptyList()) }
    var last30 by remember { mutableStateOf<List<DaySummary>>(emptyList()) }
    var streak by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    // Recompute whenever any log changes.
    val logsFlow = remember { c.db.doseLogDao().observeBetween(0, Long.MAX_VALUE) }
    val logs by logsFlow.collectAsState(initial = emptyList())

    LaunchedEffect(month, logs) {
        val end = minOf(month.atEndOfMonth(), today)
        monthDays = if (month.atDay(1).isAfter(today)) emptyList() else c.doses.summaries(month.atDay(1), end, zone)
        last30 = c.doses.summaries(today.minusDays(29), today, zone)
        val past = c.doses.summaries(today.minusDays(180), today, zone)
        var s = if (past.lastOrNull()?.allTaken == true) 1 else 0
        for (d in past.dropLast(1).asReversed()) {
            if (d.scheduled == 0) continue
            if (d.allTaken) s++ else break
        }
        streak = s
    }

    val scheduled30 = last30.sumOf { it.scheduled }
    val taken30 = last30.sumOf { it.taken }
    // Today's doses that haven't come up yet shouldn't count as missed.
    val missed30 = last30.dropLast(1).sumOf { (it.scheduled - it.taken - it.skipped).coerceAtLeast(0) }
    val pct = if (scheduled30 == 0) null else (taken30 * 100 / scheduled30)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("History", style = MaterialTheme.typography.headlineMedium, color = Day.colors.ink, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { scope.launch { shareReport(context) } }, shape = RoundedCornerShape(20.dp)) {
                Icon(Icons.Rounded.IosShare, contentDescription = null, tint = Day.colors.ink, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Doctor report", color = Day.colors.ink)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(pct?.let { "$it%" } ?: "–", "Taken, 30 days", Modifier.weight(1f))
            Stat("$streak", "Day streak", Modifier.weight(1f))
            Stat("$missed30", "Missed, 30 days", Modifier.weight(1f))
        }

        DayCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.minusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous month", tint = Day.colors.ink)
                }
                Text(
                    month.atDay(1).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                    style = MaterialTheme.typography.titleMedium, color = Day.colors.ink,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                )
                IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.now()) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next month", tint = Day.colors.ink)
                }
            }
            val mTaken = monthDays.sumOf { it.taken }
            val mSched = monthDays.sumOf { it.scheduled }
            if (mSched > 0) {
                Text("$mTaken of $mSched doses taken", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
            }
            MonthGrid(month, monthDays, today)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LegendSwatch("All taken", Day.colors.accent, filled = true)
                LegendSwatch("Some taken", Day.colors.accentSoft, filled = true)
                LegendSwatch("Missed", Day.colors.danger, filled = false)
            }
        }

        Text(
            "Daydose keeps all your data on this phone. Nothing is uploaded.",
            style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
        )
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Day.colors.card).padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Day.colors.muted)
    }
}

@Composable
private fun MonthGrid(month: YearMonth, days: List<DaySummary>, today: LocalDate) {
    val byDate = days.associateBy { it.date }
    val lead = month.atDay(1).dayOfWeek.value - 1
    val cells: List<LocalDate?> = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayOfWeek.values().forEach {
                Text(
                    it.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall, color = Day.colors.muted,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                )
            }
        }
        cells.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until 7) {
                    val date = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f)) {
                        if (date != null) DayCell(date, byDate[date], today)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, s: DaySummary?, today: LocalDate) {
    val colors = Day.colors
    val isPast = date.isBefore(today)
    val (bg, fg, border) = when {
        s == null || s.scheduled == 0 -> Triple(Color.Transparent, colors.muted, Color.Transparent)
        s.allTaken -> Triple(colors.accent, Color.White, Color.Transparent)
        s.taken > 0 -> Triple(colors.accentSoft, colors.ink, Color.Transparent)
        isPast -> Triple(Color.Transparent, colors.danger, colors.danger)
        else -> Triple(Color.Transparent, colors.ink, colors.line)
    }
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(2.dp, border, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text("${date.dayOfMonth}", style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

@Composable
private fun LegendSwatch(label: String, color: Color, filled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(12.dp).clip(RoundedCornerShape(4.dp))
                .then(if (filled) Modifier.background(color) else Modifier.border(2.dp, color, RoundedCornerShape(4.dp))),
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = Day.colors.muted)
    }
}

/** Builds a CSV of the last 90 days of doses and blood pressure and opens the share sheet. */
private suspend fun shareReport(context: Context) {
    val c = context.container
    val zone = ZoneId.systemDefault()
    val file = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val from = today.minusDays(89)
        val (start, _) = Schedule.dayBounds(from, zone)
        val (_, end) = Schedule.dayBounds(today, zone)
        val meds = c.db.medicationDao().getActive()
        val logs = c.db.doseLogDao().getBetween(start, end).associateBy { it.medicationId to it.scheduledAt }
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        fun ts(m: Long) = Instant.ofEpochMilli(m).atZone(zone).format(fmt)
        val sb = StringBuilder()
        sb.append("Daydose report,${today}\n\n")
        sb.append("MEDICATION DOSES (last 90 days)\nScheduled,Medication,Dose,Status,Logged at\n")
        var d = from
        while (!d.isAfter(today)) {
            for (med in meds) for (t in Schedule.dosesOn(med, d, zone)) {
                if (t > System.currentTimeMillis()) continue
                val log = logs[med.id to t]
                val status = when (log?.status) { DoseStatus.TAKEN -> "Taken"; DoseStatus.SKIPPED -> "Skipped"; null -> "Missed" }
                sb.append("${ts(t)},\"${med.displayName.replace("\"", "'")}\",\"${med.dose}\",$status,${log?.let { ts(it.actionAt) } ?: ""}\n")
            }
            d = d.plusDays(1)
        }
        sb.append("\nBLOOD PRESSURE\nTaken at,Systolic,Diastolic,Pulse,Category,Note\n")
        c.db.bpDao().getSince(start).forEach { r ->
            sb.append("${ts(r.takenAt)},${r.systolic},${r.diastolic},${r.pulse ?: ""},${com.daydose.app.data.BpCategory.of(r.systolic, r.diastolic).label},\"${r.note.replace("\"", "'")}\"\n")
        }
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        File(dir, "daydose-report-$today.csv").apply { writeText(sb.toString()) }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "Daydose medication and blood pressure report")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
