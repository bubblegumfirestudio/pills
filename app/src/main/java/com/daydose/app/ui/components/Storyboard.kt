package com.daydose.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daydose.app.container
import com.daydose.app.ui.mascot.Mascot
import com.daydose.app.ui.mascot.MascotMood
import com.daydose.app.ui.mascot.mascotMoodFor
import com.daydose.app.ui.theme.Day

/** The mood picked in Settings (or today's surprise mood). */
@Composable
fun userMood(): MascotMood {
    val settings by LocalContext.current.container.settings.state.collectAsStateWithLifecycle()
    return mascotMoodFor(settings.mascotMood)
}

/**
 * Daydose with a speech bubble, the storyboard look used at the top of every screen.
 * [mood] null means the mood picked in Settings.
 */
@Composable
fun DaydoseSays(line: String, modifier: Modifier = Modifier, mood: MascotMood? = null, size: Dp = 84.dp) {
    val m = mood ?: userMood()
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Daydose says: $line" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mascot(m, size = size)
        Box(Modifier.width(6.dp))
        Text(
            line,
            style = MaterialTheme.typography.bodyLarge,
            color = Day.colors.ink,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp))
                .background(Day.colors.card)
                .border(1.5.dp, Day.colors.line, RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** A storyboard-style rounded answer bubble. */
@Composable
fun BubbleChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) Day.colors.accentSoft else Day.colors.card)
            .border(2.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) Day.colors.accent else Day.colors.ink) }
}
