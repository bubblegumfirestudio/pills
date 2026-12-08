package com.daydose.app.ui.meds

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.daydose.app.data.Frequency
import com.daydose.app.scan.LabelParser
import com.daydose.app.scan.Read
import com.daydose.app.scan.ScheduleKind
import com.daydose.app.ui.theme.Day
import java.time.LocalDate

/**
 * What a person's edited directions imply for the dose and schedule. Each value is null when it
 * already matches the form, so only real differences are offered.
 */
data class DirectionsUpdate(
    val dose: String?,
    val frequency: Frequency?,
    val times: List<Int>?,
    val daysMask: Int?,
    val intervalDays: Int?,
    /** "2.5 films · Once a day" */
    val summary: String,
)

/**
 * Compares edited directions with the dose and schedule on the form. Returns null when the
 * directions say nothing new, or say it too unclearly to suggest anything.
 */
fun directionsUpdate(directions: String, dose: String, frequency: Frequency, timeCount: Int): DirectionsUpdate? {
    if (directions.isBlank()) return null
    val s = LabelParser.suggestFromDirections(directions, LocalDate.now().dayOfWeek)
    val newDose = s.dose.value.takeIf { s.dose.read != Read.MISSING && it.isNotBlank() && !it.equals(dose.trim(), ignoreCase = true) }
    var newFrequency: Frequency? = null
    var newTimes: List<Int>? = null
    var newMask: Int? = null
    var newInterval: Int? = null
    when {
        s.schedule.kind == ScheduleKind.AS_NEEDED -> if (frequency != Frequency.AS_NEEDED) newFrequency = Frequency.AS_NEEDED
        s.schedule.schedulable -> {
            if (s.schedule.frequency != frequency) {
                newFrequency = s.schedule.frequency
                newTimes = s.schedule.times
            } else if (s.schedule.times.size != timeCount) {
                newTimes = s.schedule.times
            }
            if (newFrequency == Frequency.SPECIFIC_DAYS) newMask = s.schedule.daysMask
            if (newFrequency == Frequency.EVERY_N_DAYS) newInterval = s.schedule.intervalDays
        }
    }
    if (newDose == null && newFrequency == null && newTimes == null) return null
    val parts = listOfNotNull(
        (newDose ?: s.dose.value.takeIf { it.isNotBlank() }),
        s.schedule.summary.takeIf { it.isNotBlank() && s.schedule.kind != ScheduleKind.UNCLEAR },
    )
    return DirectionsUpdate(newDose, newFrequency, newTimes, newMask, newInterval, parts.joinToString(" · "))
}

/** Offers to update the dose and reminders after the directions were edited. Nothing changes until "Update". */
@Composable
fun DirectionsUpdateCard(update: DirectionsUpdate, onApply: () -> Unit, onDismiss: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Day.colors.accentSoft).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = Day.colors.accent)
            Text("Update the dose and reminders too?", style = MaterialTheme.typography.titleSmall, color = Day.colors.ink)
        }
        Text(
            buildString {
                append("The new directions say: ")
                append(update.summary.ifBlank { "a different dose or schedule" })
                append(". ")
                val what = listOfNotNull(
                    "the dose".takeIf { update.dose != null },
                    "how often".takeIf { update.frequency != null },
                    "the number of reminder times".takeIf { update.frequency == null && update.times != null },
                )
                append("Tap Update to change ${what.joinToString(" and ")} to match. Please check the result before saving.")
            },
            style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = onApply, shape = RoundedCornerShape(20.dp), modifier = Modifier.heightIn(min = 44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Day.colors.accent),
            ) { Text("Update") }
            TextButton(onClick = onDismiss) { Text("Keep as is", color = Day.colors.accent) }
        }
    }
}
