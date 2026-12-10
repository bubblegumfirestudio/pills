package com.daydose.app.ui.mascot

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Daydose's moods. Each one has its own face, pose and movement. */
enum class MascotMood(val label: String, val description: String, val a11y: String) {
    WAVE("Hello", "Waves and hops to say hi every time.", "waving hello"),
    HAPPY("Happy", "A cheerful little wiggle.", "smiling"),
    THINK("Thinking", "Curious and thoughtful, taps his chin.", "thinking"),
    PARTY("Celebrating", "Jumps and throws confetti for every dose.", "celebrating"),
    MUSIC("Grooving", "Dances along to your reminder sound.", "dancing to music"),
    SASSY("Sassy", "Leans on the wall and taps his foot until you take it.", "leaning on a wall with arms crossed, tapping a foot"),
    PROUD("Proud of you", "Blushes and cheers you on.", "blushing with hearts"),
}

private val Navy = Color(0xFF0F1B2D)
private val Coral = Color(0xFFFF7A59)
private val CoralShade = Color(0xFFE8603F)
private val Mint = Color(0xFF5EE0C9)
private val MintShade = Color(0xFF3CC4AC)
private val Cheek = Color(0xFFFF8FA3)
private val Wall = Color(0xFFC9B6E4)

/**
 * The Daydose mascot: a coral and mint capsule with a face. Drawn in a 200 x 220 box and scaled
 * to [size] wide. Every mood moves differently so they are easy to tell apart.
 */
@Composable
fun Mascot(mood: MascotMood, modifier: Modifier = Modifier, size: Dp = 160.dp, animate: Boolean = true) {
    val t = rememberInfiniteTransition(label = "mascot")
    fun loop(ms: Int, easing: androidx.compose.animation.core.Easing = FastOutSlowInEasing, reverse: Boolean = true) =
        infiniteRepeatable<Float>(tween(ms, easing = easing), if (reverse) RepeatMode.Reverse else RepeatMode.Restart)

    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(periodFor(mood), easing = LinearEasing)), label = "phase")
    val blink by t.animateFloat(1f, 1f, infiniteRepeatable(keyframes {
        durationMillis = 4200
        1f at 3800; 0.08f at 3950; 1f at 4100
    }), label = "blink")
    val wave by t.animateFloat(0f, -30f, loop(550), label = "wave")
    val tap by t.animateFloat(0f, -24f, loop(160, LinearEasing), label = "tap")
    val swing by t.animateFloat(-14f, 18f, loop(400), label = "swing")
    val sparkle by t.animateFloat(0.2f, 1f, loop(800), label = "sparkle")
    val float by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "float")

    val p = if (animate) phase else 0f
    Canvas(
        modifier
            .size(size, size * 1.1f)
            .semantics { contentDescription = "Daydose the capsule pill, ${mood.a11y}" },
    ) {
        val s = this.size.width / 200f
        scale(s, s, pivot = Offset.Zero) {
            drawMascot(
                mood = mood,
                phase = p,
                blink = if (animate) blink else 1f,
                wave = if (animate) wave else -15f,
                tap = if (animate) tap else 0f,
                swing = if (animate) swing else 0f,
                sparkle = if (animate) sparkle else 1f,
                float = if (animate) float else 0.4f,
            )
        }
    }
}

private fun periodFor(mood: MascotMood) = when (mood) {
    MascotMood.WAVE -> 1600
    MascotMood.HAPPY -> 1300
    MascotMood.THINK -> 3000
    MascotMood.PARTY -> 1100
    MascotMood.MUSIC -> 800
    MascotMood.SASSY -> 3200
    MascotMood.PROUD -> 2000
}

private fun Float.wrap() = this - kotlin.math.floor(this)
private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

/** Piecewise-linear value through (position, value) points over one loop of [phase] 0..1. */
private fun track(phase: Float, vararg pts: Pair<Float, Float>): Float {
    val x = phase.wrap()
    for (i in 0 until pts.size - 1) {
        val (x0, y0) = pts[i]; val (x1, y1) = pts[i + 1]
        if (x in x0..x1) {
            val f = if (x1 == x0) 0f else (x - x0) / (x1 - x0)
            // Ease in and out between points.
            val e = (1 - kotlin.math.cos(f * Math.PI.toFloat())) / 2
            return lerp(y0, y1, e)
        }
    }
    return pts.last().second
}

private fun DrawScope.drawMascot(mood: MascotMood, phase: Float, blink: Float, wave: Float, tap: Float, swing: Float, sparkle: Float, float: Float) {
    val sassy = mood == MascotMood.SASSY
    val stroke4 = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val stroke5 = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val stroke3 = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    if (sassy) {
        // A door frame to lean on, with trim and a handle.
        val cr = androidx.compose.ui.geometry.CornerRadius(5f)
        drawRoundRect(Color(0xFFD9A066), Offset(170f, 0f), Size(40f, 216f), cr)
        drawRoundRect(Color(0xFFB57A43), Offset(176f, 0f), Size(8f, 216f), cr)
        drawRoundRect(Navy, Offset(170f, 0f), Size(40f, 216f), cr, style = stroke3)
        drawCircle(Color(0xFFFFD166), 4.5f, Offset(200f, 120f))
        drawCircle(Navy, 4.5f, Offset(200f, 120f), style = Stroke(2f))
        // A little "..." bubble: he's waiting.
        drawRoundRect(Color.White, Offset(4f, 6f), Size(54f, 30f), androidx.compose.ui.geometry.CornerRadius(15f))
        drawRoundRect(Navy, Offset(4f, 6f), Size(54f, 30f), androidx.compose.ui.geometry.CornerRadius(15f), style = stroke3)
        drawCircle(Color.White, 5f, Offset(52f, 42f)); drawCircle(Navy, 5f, Offset(52f, 42f), style = Stroke(2.5f))
        for (i in 0 until 3) {
            val on = ((phase * 3f).toInt() % 3) >= i
            drawCircle(if (on) Navy else Navy.copy(alpha = 0.25f), 4f, Offset(19f + i * 12f, 21f))
        }
    }

    // Body movement per mood: offset (dx, dy) and a rotation around the feet.
    var dx = 0f; var dy = 0f; var rot = 0f; var squash = 1f
    when (mood) {
        MascotMood.WAVE -> dy = track(phase, 0f to 0f, 0.55f to 0f, 0.65f to -16f, 0.75f to 0f, 0.82f to -5f, 0.9f to 0f, 1f to 0f)
        MascotMood.HAPPY -> { rot = track(phase, 0f to 0f, 0.25f to -8f, 0.5f to 0f, 0.75f to 8f, 1f to 0f); dy = -kotlin.math.abs(rot) * 0.75f }
        MascotMood.THINK -> rot = track(phase, 0f to -5f, 0.5f to 5f, 1f to -5f)
        MascotMood.PARTY -> { dy = track(phase, 0f to 0f, 0.3f to -16f, 0.6f to 0f, 1f to 0f); rot = track(phase, 0f to 0f, 0.3f to -5f, 0.6f to 4f, 1f to 0f) }
        MascotMood.MUSIC -> { rot = track(phase, 0f to -10f, 0.25f to 0f, 0.5f to 10f, 0.75f to 0f, 1f to -10f); dy = track(phase, 0f to 0f, 0.25f to -14f, 0.5f to 0f, 0.75f to -14f, 1f to 0f) }
        MascotMood.SASSY -> Unit
        MascotMood.PROUD -> { rot = track(phase, 0f to 0f, 0.3f to -7f, 0.6f to 6f, 1f to 0f); squash = track(phase, 0f to 1f, 0.3f to 1.04f, 0.6f to 1.02f, 1f to 1f) }
    }

    // Shadow shrinks as he lifts off.
    val shadowScale = (1f + dy / 60f).coerceIn(0.7f, 1f)
    drawOval(Navy.copy(alpha = 0.13f), Offset(100f - 40f * shadowScale, 202f), Size(80f * shadowScale, 12f))

    withTransform({
        translate(dx, dy)
        rotate(rot, Offset(100f, 200f))
        scale(squash, squash, Offset(100f, 200f))
    }) {
        // Feet
        drawOval(Navy, Offset(73f, 193f), Size(22f, 12f))
        rotate(if (sassy) tap else 0f, Offset(108f, 200f)) { drawOval(Navy, Offset(105f, 193f), Size(22f, 12f)) }

        val lean = if (sassy) 13f else -8f
        val leanPivot = if (sassy) Offset(100f, 200f) else Offset(100f, 115f)
        rotate(lean, leanPivot) {
            val wavePose = mood == MascotMood.WAVE || mood == MascotMood.PARTY
            val armsUp = mood == MascotMood.PARTY || mood == MascotMood.MUSIC
            // Left arm
            when {
                sassy -> Unit
                mood == MascotMood.THINK -> drawPath(Path().apply { moveTo(58f, 150f); quadraticBezierTo(66f, 176f, 84f, 168f) }, Navy, style = stroke5)
                armsUp -> rotate(if (mood == MascotMood.MUSIC) swing else 0f, Offset(58f, 136f)) {
                    drawPath(Path().apply { moveTo(58f, 136f); quadraticBezierTo(38f, 128f, 36f, 106f) }, Navy, style = stroke5)
                    hand(36f, 102f)
                }
                else -> { drawPath(Path().apply { moveTo(58f, 140f); quadraticBezierTo(40f, 146f, 36f, 132f) }, Navy, style = stroke5); hand(35f, 128f) }
            }
            // Right arm
            when {
                sassy -> Unit
                wavePose || mood == MascotMood.MUSIC -> rotate(if (mood == MascotMood.MUSIC) -swing else wave, Offset(142f, 138f)) {
                    drawPath(Path().apply { moveTo(142f, 138f); quadraticBezierTo(162f, 128f, 164f, 106f) }, Navy, style = stroke5)
                    hand(164f, 101f, 8f)
                }
                else -> { drawPath(Path().apply { moveTo(142f, 140f); quadraticBezierTo(160f, 146f, 164f, 132f) }, Navy, style = stroke5); hand(165f, 128f) }
            }

            // Capsule
            drawRoundRect(Mint, Offset(56f, 28f), Size(88f, 168f), androidx.compose.ui.geometry.CornerRadius(44f))
            drawPath(Path().apply {
                moveTo(58f, 112f); lineTo(58f, 72f); arcTo(Rect(58f, 30f, 142f, 114f), 180f, 180f, false); lineTo(142f, 112f); close()
            }, Coral)
            drawPath(Path().apply {
                moveTo(124f, 112f); lineTo(124f, 36f); arcTo(Rect(58f, 30f, 142f, 114f), -56.3f, 56.3f, false); lineTo(142f, 112f); close()
            }, CoralShade.copy(alpha = 0.55f))
            drawPath(Path().apply {
                moveTo(126f, 114f); lineTo(142f, 114f); lineTo(142f, 152f); arcTo(Rect(58f, 110f, 142f, 194f), 0f, 54.8f, false)
                quadraticBezierTo(132f, 160f, 126f, 114f); close()
            }, MintShade.copy(alpha = 0.6f))
            drawRoundRect(Navy, Offset(56f, 28f), Size(88f, 168f), androidx.compose.ui.geometry.CornerRadius(44f), style = stroke4)
            drawLine(Navy, Offset(58f, 112f), Offset(142f, 112f), 4f)
            drawPath(Path().apply { moveTo(72f, 98f); lineTo(72f, 76f); quadraticBezierTo(72f, 56f, 90f, 47f) }, Color.White.copy(alpha = 0.65f), style = Stroke(6f, cap = StrokeCap.Round))
            drawCircle(Color.White.copy(alpha = 0.65f), 3f, Offset(76f, 104f))
            drawLine(Color.White.copy(alpha = 0.6f), Offset(70f, 168f), Offset(70f, 178f), 6f, cap = StrokeCap.Round)

            // Brows
            val (bl, br) = brows(mood)
            drawPath(bl, Navy, style = stroke4); drawPath(br, Navy, style = stroke4)

            // Eyes
            val closedEyes = mood == MascotMood.MUSIC || mood == MascotMood.PROUD
            if (closedEyes) {
                drawPath(Path().apply { moveTo(72f, 139f); quadraticBezierTo(82f, 128f, 92f, 139f) }, Navy, style = stroke4)
                drawPath(Path().apply { moveTo(108f, 139f); quadraticBezierTo(118f, 128f, 128f, 139f) }, Navy, style = stroke4)
            } else {
                scale(1f, blink, Offset(100f, 136f)) {
                    listOf(82f, 118f).forEach { cx ->
                        drawOval(Color.White, Offset(cx - 11.5f, 123f), Size(23f, 26f))
                        drawOval(Navy, Offset(cx - 11.5f, 123f), Size(23f, 26f), style = stroke3)
                    }
                    var (px, py) = when (mood) {
                        MascotMood.THINK -> 3f to -4f
                        MascotMood.SASSY -> -4f to 1f
                        MascotMood.PARTY -> 0f to -1f
                        else -> 0f to 0f
                    }
                    if (mood == MascotMood.THINK) {
                        px += track(phase, 0f to 0f, 0.3f to -6f, 0.65f to 1f, 1f to 0f)
                        py += track(phase, 0f to 0f, 0.3f to 3f, 0.65f to -1f, 1f to 0f)
                    }
                    if (sassy) { // the eye roll
                        val roll = track(phase, 0f to 0f, 0.7f to 0f, 0.78f to 1f, 0.9f to 1f, 1f to 0f)
                        px += roll * 7f; py -= roll * 7f
                    }
                    translate(px, py) {
                        listOf(83f, 119f).forEach { cx ->
                            drawCircle(Navy, 6.5f, Offset(cx, 138f))
                            drawCircle(Color.White, 2.4f, Offset(cx + 2.5f, 135f))
                            drawCircle(Color.White, 1.1f, Offset(cx - 2f, 141f))
                        }
                    }
                    if (sassy) {
                        listOf(82f, 118f).forEach { cx ->
                            val lid = Path().apply { moveTo(cx - 12f, 137f); arcTo(Rect(cx - 11.5f, 123f, cx + 11.5f, 149f), 180f, 180f, false); close() }
                            drawPath(lid, Mint); drawPath(lid, Navy, style = stroke3)
                        }
                    }
                }
            }

            // Cheeks
            val blush = when (mood) { MascotMood.PROUD, MascotMood.PARTY -> 1f; MascotMood.SASSY -> 0.35f; else -> 0.8f }
            drawOval(Cheek.copy(alpha = blush), Offset(58.5f, 151.5f), Size(15f, 9f))
            drawOval(Cheek.copy(alpha = blush), Offset(126.5f, 151.5f), Size(15f, 9f))

            // Mouth
            when (mood) {
                MascotMood.WAVE, MascotMood.PARTY -> {
                    val m = Path().apply { moveTo(87f, 155f); quadraticBezierTo(100f, 176f, 113f, 155f); close() }
                    drawPath(m, Navy); drawPath(m, Navy, style = stroke3)
                    drawPath(Path().apply { moveTo(93f, 165f); quadraticBezierTo(100f, 160f, 107f, 165f); quadraticBezierTo(100f, 171f, 93f, 165f); close() }, Cheek)
                    drawPath(Path().apply { moveTo(91f, 156f); lineTo(109f, 156f); lineTo(109f, 159f); quadraticBezierTo(100f, 161f, 91f, 159f); close() }, Color.White)
                }
                MascotMood.THINK -> drawOval(Navy, Offset(99.5f, 156f), Size(9f, 8f))
                MascotMood.SASSY -> drawPath(Path().apply { moveTo(90f, 162f); quadraticBezierTo(101f, 163f, 113f, 155f) }, Navy, style = stroke4)
                MascotMood.MUSIC -> drawPath(Path().apply { moveTo(88f, 156f); quadraticBezierTo(100f, 170f, 112f, 156f) }, Navy, style = stroke4)
                else -> drawPath(Path().apply { moveTo(89f, 157f); quadraticBezierTo(100f, 168f, 111f, 157f) }, Navy, style = stroke4)
            }

            if (sassy) {
                drawPath(Path().apply { moveTo(58f, 160f); quadraticBezierTo(88f, 186f, 124f, 174f) }, Navy, style = stroke5)
                drawPath(Path().apply { moveTo(142f, 160f); quadraticBezierTo(112f, 186f, 78f, 174f) }, Navy, style = stroke5)
                hand(125f, 173f); hand(77f, 173f)
            }
            if (mood == MascotMood.THINK) {
                // Chin tap
                val tapY = track(phase, 0f to 0f, 0.15f to -3f, 0.3f to 0f, 0.45f to -3f, 0.6f to 0f, 1f to 0f)
                hand(86f, 167f + tapY)
            }
        }
    }

    // Extras around him
    when (mood) {
        MascotMood.PARTY -> {
            star(31f, 43f, 12f, Color(0xFFFFC93C), sparkle)
            star(170.5f, 32.5f, 9.5f, Coral, 1.2f - sparkle)
            drawCircle(Mint.copy(alpha = sparkle), 5f, Offset(178f, 150f))
            drawCircle(Cheek.copy(alpha = 1.2f - sparkle), 4.5f, Offset(20f, 160f))
            star(102f, 6f, 8f, Color(0xFF7C8CFF), sparkle)
        }
        MascotMood.THINK -> {
            listOf(Triple(156f, 44f, 4f), Triple(168f, 28f, 6f), Triple(184f, 10f, 8f)).forEachIndexed { i, (x, y, r) ->
                val a = ((sparkle + i * 0.3f) % 1f).coerceIn(0.25f, 1f)
                drawCircle(Color.White.copy(alpha = a), r, Offset(x, y))
                drawCircle(Navy.copy(alpha = a), r, Offset(x, y), style = stroke3)
            }
        }
        MascotMood.MUSIC -> {
            note(156f, 60f, Color(0xFF0E6F68), float)
            note(26f, 72f, Coral, (float + 0.35f) % 1f)
            note(170f, 112f, Color(0xFF7C8CFF), (float + 0.65f) % 1f)
        }
        MascotMood.PROUD -> {
            heart(160f, 78f, 1f, Color(0xFFFF6B81), float)
            heart(34f, 90f, 0.75f, Cheek, (float + 0.5f) % 1f)
        }
        MascotMood.SASSY -> {
            val a = if (tap < -12f) 1f else 0.25f
            drawPath(Path().apply { moveTo(136f, 206f); lineTo(144f, 202f); moveTo(138f, 214f); lineTo(147f, 214f) }, Navy.copy(alpha = a), style = Stroke(2.5f, cap = StrokeCap.Round))
        }
        else -> Unit
    }
}

private fun DrawScope.hand(x: Float, y: Float, r: Float = 7f) {
    drawCircle(Color.White, r, Offset(x, y))
    drawCircle(Navy, r, Offset(x, y), style = Stroke(4f))
}

private fun brows(mood: MascotMood): Pair<Path, Path> {
    fun q(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float) = Path().apply { moveTo(x0, y0); quadraticBezierTo(cx, cy, x1, y1) }
    return when (mood) {
        MascotMood.WAVE -> q(71f, 117f, 82f, 110f, 93f, 116f) to q(107f, 116f, 118f, 110f, 129f, 117f)
        MascotMood.THINK -> q(71f, 121f, 82f, 119f, 93f, 121f) to q(107f, 114f, 118f, 106f, 129f, 112f)
        MascotMood.PARTY -> q(71f, 114f, 82f, 106f, 93f, 113f) to q(107f, 113f, 118f, 106f, 129f, 114f)
        MascotMood.MUSIC -> q(71f, 119f, 82f, 115f, 93f, 119f) to q(107f, 119f, 118f, 115f, 129f, 119f)
        MascotMood.SASSY -> q(71f, 121f, 82f, 122.5f, 93f, 124f) to q(107f, 113f, 118f, 105f, 129f, 114f)
        MascotMood.PROUD -> q(71f, 118f, 82f, 113f, 93f, 119f) to q(107f, 119f, 118f, 113f, 129f, 118f)
        MascotMood.HAPPY -> q(71f, 118f, 82f, 112f, 93f, 118f) to q(107f, 118f, 118f, 112f, 129f, 118f)
    }
}

private fun DrawScope.star(cx: Float, cy: Float, r: Float, color: Color, alpha: Float) {
    val a = alpha.coerceIn(0.15f, 1f)
    val k = 0.25f * r
    val p = Path().apply {
        moveTo(cx, cy - r); lineTo(cx + k, cy - k); lineTo(cx + r, cy); lineTo(cx + k, cy + k)
        lineTo(cx, cy + r); lineTo(cx - k, cy + k); lineTo(cx - r, cy); lineTo(cx - k, cy - k); close()
    }
    scale(0.5f + 0.6f * a, Offset(cx, cy)) { drawPath(p, color.copy(alpha = a)) }
}

private fun DrawScope.note(x: Float, y: Float, color: Color, progress: Float) {
    val a = when { progress < 0.3f -> progress / 0.3f; else -> (1f - progress) / 0.7f }.coerceIn(0f, 1f)
    val dy = 8f - 36f * progress
    translate(0f, dy) {
        val c = color.copy(alpha = a)
        drawOval(c, Offset(x - 6f, y - 4f), Size(11f, 8f))
        drawLine(c, Offset(x + 4f, y), Offset(x + 4f, y - 20f), 2.5f)
        drawLine(c, Offset(x + 4f, y - 20f), Offset(x + 12f, y - 14f), 2.5f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.heart(x: Float, y: Float, s: Float, color: Color, progress: Float) {
    val a = when { progress < 0.3f -> progress / 0.3f; else -> (1f - progress) / 0.7f }.coerceIn(0f, 1f)
    translate(0f, 8f - 36f * progress) {
        scale(s, Offset(x, y)) {
            val p = Path().apply {
                moveTo(x, y + 10f)
                cubicTo(x - 14f, y, x - 10f, y - 12f, x, y - 5f)
                cubicTo(x + 10f, y - 12f, x + 14f, y, x, y + 10f)
                close()
            }
            drawPath(p, color.copy(alpha = a))
        }
    }
}
