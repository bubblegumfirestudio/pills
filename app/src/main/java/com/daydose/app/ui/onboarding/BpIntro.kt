package com.daydose.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.daydose.app.data.BpCategory
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.health.BpReminderCard
import com.daydose.app.ui.mascot.Mascot
import com.daydose.app.ui.mascot.MascotMood
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope

/** Id in tipsSeen once the blood pressure intro was shown (in setup or on the first visit to Health). */
const val BP_INTRO_SEEN = com.daydose.app.ui.components.Walkthroughs.BP_INTRO

private val CategoryColors = mapOf(
    BpCategory.NORMAL to Color(0xFF3FA66B),
    BpCategory.ELEVATED to Color(0xFFD99A2B),
    BpCategory.STAGE_1 to Color(0xFFE07B39),
    BpCategory.STAGE_2 to Color(0xFFC9532B),
    BpCategory.CRISIS to Color(0xFF9F1D1D),
)

/**
 * Two short pages with Daydose: how blood pressure tracking works, then a practice reading that
 * is never saved, with the option to turn on reminders to check.
 */
@Composable
fun BpIntroDialog(onDone: () -> Unit) {
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var page by rememberSaveable { mutableIntStateOf(0) }
        Column(Modifier.fillMaxSize().background(Day.colors.background).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Blood pressure ${page + 1} of 2", style = MaterialTheme.typography.labelLarge, color = Day.colors.muted, modifier = Modifier.weight(1f))
                TextButton(onClick = onDone) { Text("Close", color = Day.colors.accent) }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (page == 0) HowItWorks() else Practice()
            }
            Box(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
                BigButton(if (page == 0) "Try a practice reading" else "Got it", onClick = { if (page == 0) page = 1 else onDone() })
            }
        }
    }
}

@Composable
private fun HowItWorks() {
    MascotTalk(MascotMood.THINK, "Tracking your blood pressure is easy. Here's how it works.")
    Text("How it works", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
    StepRow(1, "Rest for 5 minutes", "Sit quietly first for a truer number. Daydose has a rest timer that counts down for you.")
    StepRow(2, "Measure with your cuff", "Use your home blood pressure cuff like you normally would.")
    StepRow(3, "Type in the numbers", "Enter the top and bottom numbers, and your pulse if you like. A color shows your range.")
    StepRow(4, "Share with your doctor", "Your readings build a chart and a report you can send before a visit.")
}

@Composable
private fun Practice() {
    var top by rememberSaveable { mutableStateOf("118") }
    var bottom by rememberSaveable { mutableStateOf("76") }
    MascotTalk(MascotMood.HAPPY, "Let's practice. Change the numbers and watch the color. Nothing here is saved.")
    Text("Practice reading", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = top, onValueChange = { v -> top = v.filter(Char::isDigit).take(3) },
            label = { Text("Top") }, singleLine = true, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Text("/", style = MaterialTheme.typography.headlineMedium, color = Day.colors.muted)
        OutlinedTextField(
            value = bottom, onValueChange = { v -> bottom = v.filter(Char::isDigit).take(3) },
            label = { Text("Bottom") }, singleLine = true, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
    val s = top.toIntOrNull()
    val d = bottom.toIntOrNull()
    if (s != null && d != null && s in 60..260 && d in 30..160) {
        val cat = BpCategory.of(s, d)
        val color = CategoryColors[cat] ?: Day.colors.accent
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.14f)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(color))
            Text(
                "  $s/$d is in the ${cat.label.lowercase()} range",
                style = MaterialTheme.typography.titleMedium, color = Day.colors.ink,
            )
        }
    } else {
        Text("Type two numbers, like 120 and 80.", style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
    }
    Text("This is general information, not medical advice. Ask your doctor what numbers are right for you.", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
    BpReminderCard()
}

@Composable
private fun StepRow(n: Int, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Day.colors.accentSoft), contentAlignment = Alignment.Center) {
            Text("$n", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, color = Day.colors.accent)
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
        }
    }
}

/** Daydose with a speech bubble. Shared by setup and the blood pressure intro. */
@Composable
fun MascotTalk(mood: MascotMood, line: String, size: androidx.compose.ui.unit.Dp = 112.dp) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Mascot(mood, size = size)
        Box(Modifier.width(8.dp))
        Text(
            line,
            style = MaterialTheme.typography.bodyLarge,
            color = Day.colors.ink,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp))
                .background(Day.colors.card)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}
