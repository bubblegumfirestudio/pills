package com.daydose.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daydose.app.container
import com.daydose.app.data.AlarmWallpaper
import com.daydose.app.data.Sounds
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.mascot.AlarmBackdrop
import com.daydose.app.ui.mascot.Mascot
import com.daydose.app.ui.mascot.MascotMood
import com.daydose.app.ui.mascot.alarmMood
import com.daydose.app.ui.mascot.mascotMoodFor
import com.daydose.app.ui.onboarding.SoundList
import com.daydose.app.ui.onboarding.rememberSoundPreviewer
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope

const val SURPRISE_MOOD = "SURPRISE"

/** Daydose's mood and the alarm wallpaper, with a live preview. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DaydoseLookSettings() {
    val store = LocalContext.current.container.settings
    val settings by store.state.collectAsStateWithLifecycle()
    val mood = mascotMoodFor(settings.mascotMood)

    Text("Daydose's mood", style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Mascot(mood, size = 104.dp)
        Text(
            if (settings.mascotMood == SURPRISE_MOOD) "Surprise me: a different mood each day. Today: ${mood.label}." else mood.description,
            style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
            modifier = Modifier.padding(start = 12.dp).weight(1f),
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MascotMood.entries.forEach { m ->
            Choice(m.label, settings.mascotMood == m.name) { store.update { it.copy(mascotMood = m.name) } }
        }
        Choice("Surprise me", settings.mascotMood == SURPRISE_MOOD) { store.update { it.copy(mascotMood = SURPRISE_MOOD) } }
    }

    Text("Alarm wallpaper", style = MaterialTheme.typography.labelLarge, color = Day.colors.ink, modifier = Modifier.padding(top = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AlarmWallpaper.entries.forEach { w ->
            val on = settings.wallpaper == w
            Column(
                Modifier.weight(1f).clickable { store.update { it.copy(wallpaper = w) } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(0.6f).clip(RoundedCornerShape(14.dp))
                        .border(if (on) 3.dp else 1.dp, if (on) Day.colors.accent else Day.colors.line, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    AlarmBackdrop(w, animate = on)
                    if (w != AlarmWallpaper.PHOTO) Mascot(alarmMood(w, settings.mascotMood), size = 44.dp, animate = on)
                    else Text("8:00", color = androidx.compose.ui.graphics.Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold)
                }
                Text(w.label, style = MaterialTheme.typography.labelMedium, color = if (on) Day.colors.accent else Day.colors.ink, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    Text(settings.wallpaper.description + " Shown on full-screen alarms. Send a test reminder to see it.", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Day.colors.accentSoft else Day.colors.card)
            .border(if (selected) 2.dp else 1.5.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = Day.colors.ink) }
}

/** All 10 built-in sounds with play buttons, plus a way to use a sound from the phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundSheet(onDismiss: () -> Unit, onPhoneSound: () -> Unit) {
    val context = LocalContext.current
    val store = context.container.settings
    val settings by store.state.collectAsStateWithLifecycle()
    val previewer = rememberSoundPreviewer()
    DisposableEffect(Unit) { onDispose { previewer.stop() } }
    ModalBottomSheet(onDismissRequest = { previewer.stop(); onDismiss() }, containerColor = Day.colors.background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Reminder sound", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
            Text("Tap play to hear one. Tap a sound to pick it.", style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
            SoundList(Sounds.all, Sounds.find(context, settings.soundUri)?.id, previewer, { Sounds.choose(context, store, it) }, compact = true)
            OutlinedButton(onClick = { previewer.stop(); onPhoneSound() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Use a sound from my phone", color = Day.colors.accent)
            }
            BigButton("Done", onClick = { previewer.stop(); onDismiss() })
            Box(Modifier.width(1.dp))
        }
    }
}
