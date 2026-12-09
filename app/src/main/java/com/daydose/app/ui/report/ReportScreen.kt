package com.daydose.app.ui.report

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.daydose.app.container
import com.daydose.app.report.ReportData
import com.daydose.app.report.ReportFiles
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.theme.Day
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Preset(val label: String, val days: Int) { D7("7 days", 7), D14("14 days", 14), D28("28 days", 28), CUSTOM("Custom", 0) }

/**
 * One combined report for the doctor: pick a period, see the PDF, then share or save it.
 * Built on the phone and works offline. No banner or upgrade prompt here. Once a report is shared
 * and the person comes back to Daydose, one full-screen ad may show (see FullScreenAds).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    var preset by remember { mutableStateOf(Preset.D28) }
    var customFrom by remember { mutableStateOf(today.minusDays(29)) }
    var customTo by remember { mutableStateOf(today) }
    var picking by remember { mutableStateOf<String?>(null) }

    val from = if (preset == Preset.CUSTOM) customFrom else today.minusDays(preset.days - 1L)
    val to = if (preset == Preset.CUSTOM) customTo else today

    var file by remember { mutableStateOf<File?>(null) }
    var data by remember { mutableStateOf<ReportData?>(null) }
    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var pageCount by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var exporting by remember { mutableStateOf(false) }

    val widthPx = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp.dp - 44.dp).roundToPx() }.coerceIn(400, 1200)

    // Load a full-screen ad now so it's ready when the person comes back from sharing.
    LaunchedEffect(Unit) { context.container.fullScreenAds.preload() }

    LaunchedEffect(from, to) {
        busy = true
        val d = ReportFiles.data(context, from, to)
        val f = ReportFiles.writePdf(context, d)
        val (bitmaps, total) = ReportFiles.renderPreview(f, widthPx)
        data = d; file = f; pages = bitmaps; pageCount = total
        busy = false
    }

    val fmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())

    Column(Modifier.fillMaxSize().background(Day.colors.background)) {
        Row(Modifier.padding(start = 6.dp, top = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Day.colors.ink)
            }
            Text("Share report", style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
        }

        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { com.daydose.app.ui.components.DaydoseSays("Pick how far back to go and I'll make a report you can send to your doctor.", mood = com.daydose.app.ui.mascot.MascotMood.PROUD) }
            item {
                Text(
                    "One PDF with your medicines, every dose and your blood pressure readings. Made on this phone, no internet or account needed.",
                    style = MaterialTheme.typography.bodyLarge, color = Day.colors.muted,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Preset.entries.forEach { p ->
                        val on = p == preset
                        Box(
                            Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (on) Day.colors.hero else Day.colors.card)
                                .border(1.dp, if (on) Day.colors.hero else Day.colors.line, RoundedCornerShape(24.dp))
                                .clickable { preset = p }
                                .semantics { contentDescription = "Report period ${p.label}" + if (on) ", selected" else "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(p.label, style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else Day.colors.ink)
                        }
                    }
                }
            }
            if (preset == Preset.CUSTOM) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DateButton("From", customFrom.format(fmt), Modifier.weight(1f)) { picking = "from" }
                        DateButton("To", customTo.format(fmt), Modifier.weight(1f)) { picking = "to" }
                    }
                }
            }
            item {
                Text("${from.format(fmt)} to ${to.format(fmt)}", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
                data?.let { d ->
                    Text(
                        "${d.scheduledCount} scheduled doses · ${d.takenCount} taken · ${d.skippedCount} skipped · ${d.unconfirmedCount} unconfirmed · ${d.readings.size} BP readings",
                        style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                    )
                }
            }
            if (busy) {
                item {
                    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Day.colors.accent) }
                }
            } else {
                itemsIndexed(pages) { i, bmp ->
                    Image(
                        bmp.asImageBitmap(),
                        contentDescription = "Report page ${i + 1} of $pageCount",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).border(1.dp, Day.colors.line, RoundedCornerShape(6.dp)),
                    )
                }
                if (pageCount > pages.size) {
                    item {
                        Text(
                            "${pageCount - pages.size} more pages in the PDF. Tap Open to see them all.",
                            style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                        )
                    }
                }
            }
            item {
                HorizontalDivider(color = Day.colors.line, modifier = Modifier.padding(vertical = 8.dp))
                Text("Take all your records with you", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
                Text(
                    "A spreadsheet file (CSV) with every dose and reading you've ever logged. Free, like everything here.",
                    style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        if (exporting) return@OutlinedButton
                        exporting = true
                        scope.launch {
                            val f = ReportFiles.writeCsv(context)
                            exporting = false
                            ReportFiles.share(context, f, ReportFiles.CSV, "Daydose: all my records")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(28.dp),
                ) {
                    Icon(Icons.Rounded.TableChart, contentDescription = null, tint = Day.colors.ink)
                    Spacer(Modifier.width(8.dp))
                    Text(if (exporting) "Preparing…" else "Export full history (CSV)", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().background(Day.colors.card).navigationBarsPadding().padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BigButton(
                "Share or save PDF",
                { file?.let { ReportFiles.share(context, it, ReportFiles.PDF, "Medication and blood pressure report") } },
                enabled = !busy && file != null,
                leading = { Icon(Icons.Rounded.IosShare, contentDescription = null) },
            )
            OutlinedButton(
                onClick = {
                    val f = file ?: return@OutlinedButton
                    if (!ReportFiles.open(context, f, ReportFiles.PDF)) {
                        Toast.makeText(context, "No PDF viewer found. Use Share or save instead.", Toast.LENGTH_LONG).show()
                    }
                },
                enabled = !busy && file != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, Day.colors.line),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = Day.colors.ink)
                Spacer(Modifier.width(8.dp))
                Text("Open in PDF viewer", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
            }
        }
    }

    picking?.let { which ->
        val initial = if (which == "from") customFrom else customTo
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(today)
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        val d = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        if (which == "from") {
                            customFrom = d
                            if (customTo.isBefore(d)) customTo = d
                        } else {
                            customTo = d
                            if (customFrom.isAfter(d)) customFrom = d
                        }
                    }
                    picking = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun DateButton(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Day.colors.card)
            .border(1.dp, Day.colors.line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Day.colors.muted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
    }
}
