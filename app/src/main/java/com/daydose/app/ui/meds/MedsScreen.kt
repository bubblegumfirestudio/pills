package com.daydose.app.ui.meds

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daydose.app.container
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.MedImage
import com.daydose.app.ui.components.WalkStep
import com.daydose.app.ui.components.Walkthrough
import com.daydose.app.ui.components.Walkthroughs
import com.daydose.app.ui.components.walkTarget
import androidx.compose.material.icons.rounded.MedicalServices
import com.daydose.app.ui.theme.Day
import com.daydose.app.util.formatMinutes
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun MedsScreen(onEdit: (Long) -> Unit, onScan: () -> Unit, onOpenCare: () -> Unit) {
    val context = LocalContext.current
    val flow = remember { context.container.db.medicationDao().observeAll() }
    val meds by flow.collectAsState(initial = null)

    MedsWalkthrough(loaded = meds != null)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Medicines", style = MaterialTheme.typography.headlineMedium, color = Day.colors.ink, modifier = Modifier.padding(bottom = 6.dp))
            }
            meds?.let { list ->
                item {
                    com.daydose.app.ui.components.DaydoseSays(
                        when (list.size) {
                            0 -> "No medicines yet. Snap a picture of a label and I'll set it up."
                            1 -> "Here's your medicine. Tap it to change the dose, times or photo."
                            else -> "You have ${list.size} medicines. Tap one to change the dose, times or photo."
                        },
                        mood = if (list.isEmpty()) com.daydose.app.ui.mascot.MascotMood.WAVE else com.daydose.app.ui.mascot.MascotMood.THINK,
                    )
                }
            }
            item { Box(Modifier.walkTarget("meds_care")) { CareEntry(onOpenCare) } }
            val list = meds
            if (list != null && list.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Add each prescription bottle, one at a time, and I'll start reminding you.",
                            color = Day.colors.muted, style = MaterialTheme.typography.bodyLarge,
                        )
                        BigButton("Snap a picture of the label", onScan, leading = { Icon(Icons.Rounded.DocumentScanner, contentDescription = null) })
                        TextButton(onClick = { onEdit(0) }, modifier = Modifier.fillMaxWidth()) {
                            Text("or type it", color = Day.colors.accent, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            itemsIndexed(list.orEmpty(), key = { _, m -> m.id }) { i, med ->
                Box(if (i == 0) Modifier.walkTarget("meds_first") else Modifier) { MedRow(med) { onEdit(med.id) } }
            }
        }
        Surface(
            onClick = onScan,
            shape = RoundedCornerShape(20.dp),
            color = Day.colors.accent,
            shadowElevation = 8.dp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(22.dp).size(60.dp).walkTarget("meds_add"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, contentDescription = "Add a medication", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun MedsWalkthrough(loaded: Boolean) {
    Walkthrough(
        Walkthroughs.MEDS,
        enabled = loaded,
        steps = listOf(
            WalkStep(
                "meds_add", "Add a medicine",
                "Tap + to scan the label on a prescription bottle, one bottle at a time. You can also type a medicine in.",
            ),
            WalkStep(
                "meds_first", "Change a medicine",
                "Tap a medicine to change its times or dose, add a photo of the pill, or pause it. Past doses stay in your history.",
                needsTarget = true,
            ),
            WalkStep(
                "meds_care", "Doctors and pharmacy",
                "Save phone numbers and addresses here, and add appointments with reminders.",
                needsTarget = true,
            ),
        ),
    )
}

@Composable
private fun MedRow(med: Medication, onClick: () -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Day.colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .alpha(if (med.active) 1f else 0.55f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MedImage(med, size = 48.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(med.displayName, style = MaterialTheme.typography.titleSmall, color = Day.colors.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(scheduleSummary(med) { formatMinutes(context, it) }, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted, maxLines = 2)
            val supply = Schedule.daysOfSupply(med)
            if (!med.active) {
                Text("Paused", style = MaterialTheme.typography.labelSmall, color = Day.colors.muted)
            } else if (supply != null) {
                Text(
                    "${med.stock} left · about $supply days",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (Schedule.needsRefill(med)) Day.colors.danger else Day.colors.muted,
                )
            }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Day.colors.muted)
    }
}

fun scheduleSummary(med: Medication, fmt: (Int) -> String): String {
    val times = med.timeList.joinToString(", ") { fmt(it) }
    return when (med.frequency) {
        Frequency.DAILY -> "Every day · $times"
        Frequency.SPECIFIC_DAYS -> {
            val days = DayOfWeek.values().filter { med.daysMask and Schedule.dayBit(it) != 0 }
                .joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
            "$days · $times"
        }
        Frequency.EVERY_N_DAYS -> "Every ${med.intervalDays} days · $times"
        Frequency.AS_NEEDED -> "As needed"
    }
}

@Composable
private fun CareEntry(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Day.colors.accentSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Day.colors.card), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MedicalServices, contentDescription = null, tint = Day.colors.accent)
        }
        Column(Modifier.weight(1f)) {
            Text("Doctors & appointments", style = MaterialTheme.typography.titleSmall, color = Day.colors.ink)
            Text("Phone numbers, pharmacy and upcoming visits", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Day.colors.muted)
    }
}
