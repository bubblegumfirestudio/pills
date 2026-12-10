package com.daydose.app.ui.mascot

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.daydose.app.data.AlarmWallpaper
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The mood a "Daydose's mood" setting stands for today. SURPRISE (or anything unknown) changes daily. */
fun mascotMoodFor(setting: String, epochDay: Long = LocalDate.now().toEpochDay()): MascotMood =
    MascotMood.entries.firstOrNull { it.name == setting }
        ?: MascotMood.entries[Math.floorMod(epochDay, MascotMood.entries.size.toLong()).toInt()]

/** The mascot mood used on an alarm with this wallpaper. "Waiting on you" is always the sassy wall lean. */
fun alarmMood(wallpaper: AlarmWallpaper, setting: String): MascotMood =
    if (wallpaper == AlarmWallpaper.WAITING) MascotMood.SASSY else mascotMoodFor(setting)

/** True when white text reads well on top of this wallpaper. All four are dark enough. */
val AlarmWallpaper.lightText: Boolean get() = true

/**
 * The animated background behind the full-screen alarm. Drawn, not bitmaps, so it costs no download
 * size and stays sharp on every screen. The photo look keeps the original calm navy.
 */
@Composable
fun AlarmBackdrop(wallpaper: AlarmWallpaper, modifier: Modifier = Modifier, animate: Boolean = true) {
    val t = if (animate) {
        val inf = rememberInfiniteTransition(label = "backdrop")
        val v by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart), label = "t")
        v
    } else 0.3f
    val confetti = remember { List(46) { Confetto(Random(it * 7919)) } }
    Canvas(modifier.fillMaxSize()) {
        when (wallpaper) {
            AlarmWallpaper.PHOTO -> drawRect(Color(0xFF0B1626))
            AlarmWallpaper.PLAYFUL -> playful(t, confetti)
            AlarmWallpaper.WAITING -> waiting(t)
            AlarmWallpaper.SUNRISE -> sunrise(t)
        }
    }
}

private class Confetto(r: Random) {
    val x = r.nextFloat()
    val start = r.nextFloat()
    val speed = 0.6f + r.nextFloat() * 0.9f
    val drift = (r.nextFloat() - 0.5f) * 0.08f
    val spin = (r.nextFloat() - 0.5f) * 1440f
    val w = 6f + r.nextFloat() * 8f
    val color = listOf(0xFFFFD166, 0xFF5EE0C9, 0xFFFF7A59, 0xFFFFFFFF, 0xFF7FD1FF, 0xFFFF9EC7)[r.nextInt(6)]
    val round = r.nextBoolean()
}

private fun DrawScope.playful(t: Float, confetti: List<Confetto>) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF5B3FD0), Color(0xFFB548C6), Color(0xFFFF6F7D))))
    // Soft bubbles that breathe.
    val bubbles = listOf(Triple(0.15f, 0.18f, 0.22f), Triple(0.88f, 0.32f, 0.3f), Triple(0.3f, 0.82f, 0.34f), Triple(0.95f, 0.9f, 0.2f))
    bubbles.forEachIndexed { i, (bx, by, br) ->
        val pulse = 1f + 0.06f * sin((t * 6f + i) * 2f * PI.toFloat())
        drawCircle(Color.White.copy(alpha = 0.08f), radius = size.width * br * pulse, center = Offset(size.width * bx, size.height * by))
    }
    // Falling confetti, looping.
    confetti.forEach { c ->
        val p = ((c.start + t * c.speed * 3f) % 1f)
        val y = -20f + p * (size.height + 40f)
        val x = size.width * (c.x + c.drift * sin(p * 6f * PI.toFloat()))
        rotate(c.spin * p, pivot = Offset(x, y)) {
            if (c.round) drawCircle(Color(c.color), radius = c.w * 0.45f * density / 2.5f, center = Offset(x, y))
            else drawRoundRect(
                Color(c.color),
                topLeft = Offset(x - c.w * density / 5f, y - c.w * density / 10f),
                size = Size(c.w * density / 2.5f, c.w * density / 5f),
                cornerRadius = CornerRadius(2f, 2f),
            )
        }
    }
}

private fun DrawScope.waiting(t: Float) {
    val floorY = size.height * 0.8f
    drawRect(Brush.verticalGradient(listOf(Color(0xFF173E52), Color(0xFF1F5468)), endY = floorY), size = Size(size.width, floorY))
    // Wallpaper stripes.
    val stripe = size.width / 9f
    for (i in 0 until 10) {
        if (i % 2 == 0) drawRect(Color.White.copy(alpha = 0.035f), topLeft = Offset(i * stripe, 0f), size = Size(stripe, floorY))
    }
    // Floor and skirting board.
    drawRect(Color(0xFF0E2633), topLeft = Offset(0f, floorY), size = Size(size.width, size.height - floorY))
    drawRect(Color(0xFF2C6A80), topLeft = Offset(0f, floorY - 10f * density), size = Size(size.width, 10f * density))
    // A wall clock that ticks while he waits.
    val c = Offset(size.width * 0.8f, size.height * 0.12f)
    val r = size.width * 0.11f
    drawCircle(Color(0xFFF7F3EA), r, c)
    drawCircle(Color(0xFF0F1B2D), r, c, style = Stroke(3f * density))
    for (h in 0 until 12) {
        val a = h / 12f * 2f * PI.toFloat()
        drawLine(Color(0xFF0F1B2D), Offset(c.x + cos(a) * r * 0.78f, c.y + sin(a) * r * 0.78f), Offset(c.x + cos(a) * r * 0.9f, c.y + sin(a) * r * 0.9f), 1.5f * density)
    }
    val sec = (t * 24f * 60f).toInt() % 60 // one tick per second of the 24 s loop... scaled so it visibly moves
    val secA = (sec / 60f) * 2f * PI.toFloat() - PI.toFloat() / 2f
    val minA = (t * 2f * PI.toFloat()) - PI.toFloat() / 2f
    drawLine(Color(0xFF0F1B2D), c, Offset(c.x + cos(minA) * r * 0.6f, c.y + sin(minA) * r * 0.6f), 3f * density, cap = StrokeCap.Round)
    drawLine(Color(0xFFFF7A59), c, Offset(c.x + cos(secA) * r * 0.82f, c.y + sin(secA) * r * 0.82f), 1.5f * density, cap = StrokeCap.Round)
    drawCircle(Color(0xFF0F1B2D), 2.5f * density, c)
    // A little framed picture on the wall.
    val f = Offset(size.width * 0.08f, size.height * 0.08f)
    drawRect(Color(0xFFE8B04B), topLeft = f, size = Size(size.width * 0.16f, size.width * 0.12f))
    drawRect(Color(0xFF7FD1C4), topLeft = Offset(f.x + 4f * density, f.y + 4f * density), size = Size(size.width * 0.16f - 8f * density, size.width * 0.12f - 8f * density))
}

private fun DrawScope.sunrise(t: Float) {
    val w = size.width
    val h = size.height
    val wave = sin(t * 2f * PI.toFloat())
    drawRect(
        Brush.verticalGradient(
            0f to Color(0xFF14204A), 0.32f to Color(0xFF4A3B7C), 0.55f to Color(0xFFC75C7A),
            0.72f to Color(0xFFF59A62), 1f to Color(0xFFFFD27A),
        ),
    )
    // Fading stars.
    val stars = Random(42)
    repeat(40) {
        val sx = stars.nextFloat() * w
        val sy = stars.nextFloat() * h * 0.35f
        val tw = 0.35f + 0.35f * sin((t * 8f + stars.nextFloat()) * 2f * PI.toFloat())
        drawCircle(Color.White.copy(alpha = tw.coerceIn(0f, 1f) * (1f - sy / (h * 0.35f))), 1.4f * density, Offset(sx, sy))
    }
    // The sun with a warm glow, rising and settling slowly.
    val sun = Offset(w * 0.5f, h * (0.66f - 0.015f * wave))
    drawCircle(Brush.radialGradient(listOf(Color(0x88FFE6A8), Color(0x00FFE6A8)), center = sun, radius = w * 0.75f), w * 0.75f, sun)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF3C4), Color(0xFFFFC566)), center = sun, radius = w * 0.17f), w * 0.17f, sun)
    // Sun rays turning slowly.
    rotate(t * 90f, pivot = sun) {
        for (i in 0 until 12) {
            val a = i / 12f * 2f * PI.toFloat()
            drawLine(
                Color(0x40FFF1C1), Offset(sun.x + cos(a) * w * 0.22f, sun.y + sin(a) * w * 0.22f),
                Offset(sun.x + cos(a) * w * 0.36f, sun.y + sin(a) * w * 0.36f), 5f * density, cap = StrokeCap.Round,
            )
        }
    }
    // Drifting clouds at two depths.
    cloud(Offset(((0.1f + t) % 1.3f - 0.15f) * w, h * 0.42f), w * 0.2f, Color(0x55FFE2EC))
    cloud(Offset(((0.7f + t * 0.6f) % 1.3f - 0.15f) * w, h * 0.3f), w * 0.15f, Color(0x40FFFFFF))
    cloud(Offset(((0.4f + t * 1.4f) % 1.3f - 0.15f) * w, h * 0.52f), w * 0.26f, Color(0x66FFD3C2))
    // Birds gliding across.
    val bx = ((t * 1.6f) % 1.2f - 0.1f) * w
    for (i in 0 until 3) {
        val o = Offset(bx - i * 26f * density, h * 0.24f + i * 12f * density + 4f * density * sin((t * 30f + i) * 2f * PI.toFloat()))
        val p = Path().apply {
            moveTo(o.x - 8f * density, o.y - 3f * density)
            quadraticBezierTo(o.x - 3f * density, o.y - 6f * density, o.x, o.y)
            quadraticBezierTo(o.x + 3f * density, o.y - 6f * density, o.x + 8f * density, o.y - 3f * density)
        }
        drawPath(p, Color(0xCC2A1F3D), style = Stroke(2f * density, cap = StrokeCap.Round))
    }
    // Rolling hills, far to near.
    hills(h * 0.7f, h * 0.05f, 0.9f, t * 0.2f, Color(0xFF8E4C7A))
    hills(h * 0.78f, h * 0.06f, 1.4f, t * 0.35f + 0.3f, Color(0xFF5E3566))
    hills(h * 0.87f, h * 0.05f, 1.9f, t * 0.5f + 0.6f, Color(0xFF34204A))
    // A sparkle of light on the nearest hill.
    drawRect(Brush.verticalGradient(listOf(Color(0x00000000), Color(0x66140C22)), startY = h * 0.85f), topLeft = Offset(0f, h * 0.85f))
}

private fun DrawScope.cloud(c: Offset, r: Float, color: Color) {
    drawCircle(color, r * 0.5f, Offset(c.x - r * 0.5f, c.y + r * 0.1f))
    drawCircle(color, r * 0.65f, Offset(c.x, c.y - r * 0.1f))
    drawCircle(color, r * 0.48f, Offset(c.x + r * 0.55f, c.y + r * 0.12f))
    drawRoundRect(color, topLeft = Offset(c.x - r, c.y), size = Size(r * 2f, r * 0.45f), cornerRadius = CornerRadius(r * 0.25f))
}

private fun DrawScope.hills(baseY: Float, amp: Float, freq: Float, phase: Float, color: Color) {
    val p = Path().apply {
        moveTo(0f, size.height)
        lineTo(0f, baseY)
        val steps = 40
        for (i in 0..steps) {
            val x = size.width * i / steps
            val y = baseY - amp * (0.6f * sin((i / steps.toFloat() * freq + phase) * 2f * PI.toFloat()) + 0.4f * sin((i / steps.toFloat() * freq * 2.3f + phase * 1.7f) * 2f * PI.toFloat()))
            lineTo(x, y)
        }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(p, color)
}
