package com.daydose.app.ui.health

import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daydose.app.appScope
import com.daydose.app.container
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.DayCard
import com.daydose.app.ui.components.ProgressRing
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope
import com.daydose.app.util.formatMinutes
import com.daydose.app.util.is24h
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val REST_MILLIS = 5 * 60_000L

/** Optional daily reminders to measure blood pressure. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BpReminderCard() {
    val context = LocalContext.current
    val store = context.container.settings
    val settings by store.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Int?>(null) } // index, or -1 for a new time

    fun save(on: Boolean, times: List<Int>) {
        store.update { it.copy(bpRemindersOn = on, bpTimes = times.distinct().sorted()) }
        context.appScope.launch { context.container.scheduler.scheduleCare() }
    }

    DayCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Remind me to check", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
                Text("A gentle reminder to take your blood pressure at the times you pick.", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
            }
            Switch(
                checked = settings.bpRemindersOn,
                onCheckedChange = { save(it, settings.bpTimes.ifEmpty { listOf(480) }) },
                colors = SwitchDefaults.colors(checkedTrackColor = Day.colors.accent),
            )
        }
        if (settings.bpRemindersOn) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                settings.bpTimes.forEachIndexed { i, t ->
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Day.colors.background)
                            .clickable { editing = i }
                            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(formatMinutes(context, t), style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
                        if (settings.bpTimes.size > 1) {
                            IconButton(onClick = { save(true, settings.bpTimes.filterIndexed { j, _ -> j != i }) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove ${formatMinutes(context, t)}", tint = Day.colors.muted, modifier = Modifier.size(18.dp))
                            }
                        } else {
                            Box(Modifier.size(12.dp))
                        }
                    }
                }
                if (settings.bpTimes.size < 4) {
                    TextButton(onClick = { editing = -1 }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Day.colors.accent)
                        Text("Add time", color = Day.colors.accent)
                    }
                }
            }
        }
    }

    editing?.let { idx ->
        val initial = if (idx >= 0) settings.bpTimes[idx] else 12 * 60
        BpTimeDialog(initial, onDismiss = { editing = null }) { m ->
            val list = settings.bpTimes.toMutableList()
            if (idx >= 0) list[idx] = m else list.add(m)
            save(true, list)
            editing = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BpTimeDialog(initialMinutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(initialHour = initialMinutes / 60, initialMinute = initialMinutes % 60, is24Hour = is24h(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reminder time") },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state = state) },
    )
}

/**
 * Counts down 5 minutes of quiet rest before a reading, as heart doctors recommend.
 * Keeps the screen on, then chimes and vibrates once when it's time.
 */
@Composable
fun RestTimerDialog(onDismiss: () -> Unit, onReady: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val endAt = remember { System.currentTimeMillis() + REST_MILLIS }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val left = (endAt - now).coerceAtLeast(0L)
    val done = left == 0L

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(Unit) {
        while (System.currentTimeMillis() < endAt) {
            now = System.currentTimeMillis()
            delay(250)
        }
        now = System.currentTimeMillis()
        chime(context)
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(if (done) "Time to measure" else "Rest for 5 minutes", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                ProgressRing(
                    progress = 1f - left.toFloat() / REST_MILLIS,
                    track = Day.colors.line, bar = Day.colors.accent,
                    modifier = Modifier.size(180.dp), stroke = 12.dp,
                ) {
                    val secs = (left + 999) / 1000
                    Text(
                        if (done) "Ready" else "%d:%02d".format(secs / 60, secs % 60),
                        fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, color = Day.colors.ink,
                    )
                }
                Text(
                    if (done) "Keep sitting still and take your reading now. Then tap the button below to write it down."
                    else "Sit with your back supported and feet flat on the floor. Rest your arm on a table at heart level. Try not to talk.",
                    style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink, textAlign = TextAlign.Center,
                )
                if (done) BigButton("Write down my reading", onReady)
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (done) "Close" else "Stop timer", color = Day.colors.muted) }
        },
    )
}

private fun chime(context: android.content.Context) {
    runCatching {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        RingtoneManager.getRingtone(context, uri)?.apply {
            audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).build()
            play()
        }
    }
    runCatching {
        val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1))
    }
}
