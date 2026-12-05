package com.daydose.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daydose.app.container
import com.daydose.app.ui.theme.Day

/**
 * A one-time "how this screen works" card in plain words. Once dismissed it stays hidden
 * until the person asks for tips again in Settings.
 */
@Composable
fun TipCard(id: String, title: String, body: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = context.container.settings
    val settings by store.state.collectAsStateWithLifecycle()
    if (id in settings.tipsSeen) return
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Day.colors.accentSoft).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(22.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink, modifier = Modifier.padding(start = 8.dp))
        }
        Text(body, style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink)
        TextButton(onClick = { store.update { it.copy(tipsSeen = it.tipsSeen + id) } }, modifier = Modifier.align(Alignment.End)) {
            Text("Got it", color = Day.colors.accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        }
    }
}
