package com.daydose.app.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.daydose.app.BuildConfig
import com.daydose.app.ui.components.DaydoseSays
import com.daydose.app.ui.mascot.MascotMood
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope

/** About Daydose: version, credits, and the full privacy policy shown right in the app (no browser needed). */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val policy = remember { runCatching { context.assets.open("privacy.md").bufferedReader().readText() }.getOrDefault("") }
    val soundCredits = remember { runCatching { context.assets.open("sound_credits.txt").bufferedReader().readText().trim() }.getOrDefault("") }

    Column(Modifier.fillMaxSize().background(Day.colors.background)) {
        Row(Modifier.padding(start = 6.dp, top = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Day.colors.ink) }
            Text("About Daydose", style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DaydoseSays("Your health info stays on your phone. Here's everything about how I handle it.", mood = MascotMood.PROUD)
            Card {
                Text("Daydose", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
                Text("Founded by Justin Carney", style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink)
                Text("Made by Bubblegum Fire Studio", style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
                Text(
                    "Daydose is a reminder tool, not medical advice. Always follow your doctor's and pharmacist's instructions.",
                    style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                )
            }
            if (soundCredits.isNotBlank()) {
                Card {
                    Text("Sound credits", style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
                    Text(soundCredits, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                }
            }
            Card { MarkdownPolicy(policy) }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Day.colors.card).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** Shows the policy's simple Markdown (headings, bullets, bold, italics, links) as native text. */
@Composable
private fun MarkdownPolicy(md: String) {
    val accent = Day.colors.accent
    md.lines().forEach { raw ->
        val line = raw.trimEnd()
        when {
            line.isBlank() -> Spacer(Modifier.height(2.dp))
            line.startsWith("# ") -> Text(line.removePrefix("# "), fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge, color = Day.colors.ink, modifier = Modifier.semantics { heading() })
            line.startsWith("## ") -> Text(line.removePrefix("## "), fontFamily = Manrope, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            line.startsWith("- ") -> Row {
                Text("•", style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink)
                Spacer(Modifier.width(10.dp))
                Text(inline(line.removePrefix("- "), accent), style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink)
            }
            else -> Text(inline(line, accent), style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink)
        }
    }
}

private val Token = Regex("""\*\*(.+?)\*\*|_(.+?)_|\[(.+?)]\((https?://[^)]+)\)""")

private fun inline(text: String, accent: androidx.compose.ui.graphics.Color): AnnotatedString = buildAnnotatedString {
    var at = 0
    Token.findAll(text).forEach { m ->
        append(text.substring(at, m.range.first))
        val (bold, italic, label, url) = m.destructured
        when {
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
            italic.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic) }
            else -> withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = accent, textDecoration = TextDecoration.Underline)))) { append(label) }
        }
        at = m.range.last + 1
    }
    append(text.substring(at))
}
