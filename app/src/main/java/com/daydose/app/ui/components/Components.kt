package com.daydose.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daydose.app.data.PillShape
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope

val PillColors = listOf(
    0xFFFFFFFF, 0xFF4C7DF0, 0xFFE8833A, 0xFFE2B93B, 0xFF9B6BDF, 0xFFE25D7A, 0xFF3FA66B, 0xFF8A6A50,
)

/** A small drawn pill in the medication's shape and color, on a tinted tile. */
@Composable
fun PillIcon(shape: PillShape, color: Long, modifier: Modifier = Modifier, size: Dp = 40.dp, onDark: Boolean = false) {
    val c = Color(color)
    val isWhite = color == 0xFFFFFFFF
    val tint = when {
        onDark -> Color(0xFF1E3A66)
        isWhite -> Day.colors.line
        else -> lerp(c, Day.colors.card, 0.82f)
    }
    val outline = if (isWhite) Color(0xFF9AA6B5) else Color.Transparent
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(tint),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.58f)) {
            val w = this.size.width
            val h = this.size.height
            when (shape) {
                PillShape.ROUND -> {
                    drawCircle(c, radius = w * 0.42f)
                    if (isWhite) drawCircle(outline, radius = w * 0.42f, style = Stroke(1.5.dp.toPx()))
                    drawLine(Color.White.copy(alpha = 0.6f), Offset(w * 0.3f, h / 2), Offset(w * 0.7f, h / 2), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
                PillShape.OVAL -> {
                    drawOval(c, topLeft = Offset(0f, h * 0.22f), size = Size(w, h * 0.56f))
                    if (isWhite) drawOval(outline, topLeft = Offset(0f, h * 0.22f), size = Size(w, h * 0.56f), style = Stroke(1.5.dp.toPx()))
                }
                PillShape.CAPSULE -> {
                    val top = h * 0.3f
                    val ch = h * 0.4f
                    drawRoundRect(c, topLeft = Offset(0f, top), size = Size(w, ch), cornerRadius = CornerRadius(ch / 2))
                    drawRoundRect(Color.White.copy(alpha = 0.55f), topLeft = Offset(w / 2, top), size = Size(w / 2, ch), cornerRadius = CornerRadius(ch / 2))
                    if (isWhite) drawRoundRect(outline, topLeft = Offset(0f, top), size = Size(w, ch), cornerRadius = CornerRadius(ch / 2), style = Stroke(1.5.dp.toPx()))
                }
                PillShape.LIQUID, PillShape.DROPS -> {
                    val p = Path().apply {
                        moveTo(w / 2, 0f)
                        cubicTo(w * 0.85f, h * 0.38f, w * 0.92f, h * 0.55f, w * 0.92f, h * 0.64f)
                        cubicTo(w * 0.92f, h * 0.88f, w * 0.72f, h, w / 2, h)
                        cubicTo(w * 0.28f, h, w * 0.08f, h * 0.88f, w * 0.08f, h * 0.64f)
                        cubicTo(w * 0.08f, h * 0.55f, w * 0.15f, h * 0.38f, w / 2, 0f)
                        close()
                    }
                    drawPath(p, c)
                    if (isWhite) drawPath(p, outline, style = Stroke(1.5.dp.toPx()))
                }
                PillShape.INJECTION -> {
                    val sw = 3.dp.toPx()
                    drawLine(c, Offset(w * 0.15f, h * 0.85f), Offset(w * 0.72f, h * 0.28f), strokeWidth = sw * 2.2f, cap = StrokeCap.Round)
                    drawLine(c, Offset(w * 0.72f, h * 0.28f), Offset(w * 0.92f, h * 0.08f), strokeWidth = sw * 0.7f, cap = StrokeCap.Round)
                    drawLine(c, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.8f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
                }
            }
        }
    }
}

/** The app's standard white rounded card. */
@Composable
fun DayCard(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    color: Color = Day.colors.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(22.dp), color = color, shadowElevation = 0.5.dp) {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** Large pill-shaped primary button used for the main action on a screen. */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leading: (@Composable () -> Unit)? = null) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Day.colors.accent, contentColor = Color.White),
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
        Text(text, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium)
    }
}

/** Progress ring drawn with round caps. */
@Composable
fun ProgressRing(progress: Float, track: Color, bar: Color, modifier: Modifier = Modifier, stroke: Dp = 9.dp, content: @Composable () -> Unit = {}) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val sw = stroke.toPx()
            val d = size.minDimension - sw
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(track, 0f, 360f, false, topLeft = tl, size = Size(d, d), style = Stroke(sw))
            if (progress > 0f) {
                drawArc(bar, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft = tl, size = Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Day.colors.muted, modifier = modifier)
}

@Composable
fun Banner(text: String, actionLabel: String?, onAction: (() -> Unit)?, modifier: Modifier = Modifier, warn: Boolean = true) {
    val bg = if (warn) Day.colors.warnBg else Day.colors.accentSoft
    val fg = if (warn) Day.colors.warnInk else Day.colors.ink
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text, color = fg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            androidx.compose.material3.TextButton(onClick = onAction) {
                Text(actionLabel, color = fg, fontWeight = FontWeight.Bold)
            }
        }
    }
}
