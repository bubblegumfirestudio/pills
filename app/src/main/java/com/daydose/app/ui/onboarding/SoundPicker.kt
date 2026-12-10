package com.daydose.app.ui.onboarding

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.daydose.app.data.BuiltInSound
import com.daydose.app.ui.theme.Day

/** Plays one sound at a time for previews. Uses the alarm volume, like a real reminder. */
class SoundPreviewer(private val context: Context) {
    var playing by mutableStateOf<String?>(null)
        private set
    private var player: MediaPlayer? = null

    fun toggle(sound: BuiltInSound) {
        val again = playing == sound.id
        stop()
        if (again) return
        val mp = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(context, sound.uri(context))
                setOnCompletionListener { if (player === it) stop() }
                prepare()
                start()
            }
        }.getOrNull() ?: return
        player = mp
        playing = sound.id
    }

    fun stop() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        playing = null
    }
}

@Composable
fun rememberSoundPreviewer(): SoundPreviewer {
    val context = LocalContext.current
    val p = remember { SoundPreviewer(context.applicationContext) }
    DisposableEffect(p) { onDispose { p.stop() } }
    return p
}

/** One sound: a play button and a row you tap to choose it. */
@Composable
fun SoundRow(sound: BuiltInSound, selected: Boolean, playing: Boolean, onPlay: () -> Unit, onPick: () -> Unit, compact: Boolean = false) {
    val bg = if (selected) Day.colors.accent else Day.colors.card
    val fg = if (selected) Color.White else Day.colors.ink
    val sub = if (selected) Color(0xFFCDEFEA) else Day.colors.muted
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 60.dp else 72.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(bg)
            .border(2.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(36.dp))
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onPlay,
            modifier = Modifier.size(if (compact) 44.dp else 52.dp).clip(CircleShape).background(if (selected) Color.White else Day.colors.accentSoft),
        ) {
            Icon(
                if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = (if (playing) "Stop " else "Play ") + sound.name,
                tint = Day.colors.accent,
            )
        }
        Row(
            Modifier.weight(1f).clickable(role = Role.RadioButton, onClick = onPick).padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(sound.name, style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium, color = fg)
                Text(sound.description, style = MaterialTheme.typography.bodySmall, color = sub)
            }
            if (playing) Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = fg, modifier = Modifier.padding(end = 6.dp))
            CheckDot(selected)
        }
    }
}

@Composable
fun CheckDot(selected: Boolean) {
    if (selected) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(18.dp))
        }
    } else {
        Box(Modifier.size(26.dp).clip(CircleShape).border(2.dp, Day.colors.line, CircleShape))
    }
}

@Composable
fun SoundList(sounds: List<BuiltInSound>, selectedId: String?, previewer: SoundPreviewer, onPick: (BuiltInSound) -> Unit, compact: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
        sounds.forEach { s ->
            SoundRow(
                sound = s,
                selected = s.id == selectedId,
                playing = previewer.playing == s.id,
                onPlay = { previewer.toggle(s); onPick(s) },
                onPick = { onPick(s) },
                compact = compact,
            )
        }
    }
}
