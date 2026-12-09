package com.daydose.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daydose.app.container
import com.daydose.app.ui.theme.Day
import kotlinx.coroutines.delay

/** One stop of a walkthrough. [target] names a [walkTarget] on screen to point at, or null for a general note. */
data class WalkStep(
    val target: String?,
    val title: String,
    val body: String,
    /** Leave the step out when its target isn't on screen (for example the History tab in Easy mode). */
    val needsTarget: Boolean = false,
)

/**
 * Coach marks over the real screen: the screen dims, the thing being explained stays lit,
 * and a card says what it does in plain words. Each walkthrough runs once, the first time
 * its screen opens. Settings > Help tips brings them all back.
 */
@Stable
class WalkthroughController {
    internal val targets = mutableStateMapOf<String, Rect>()
    internal var active by mutableStateOf<Active?>(null)
    val isShowing: Boolean get() = active != null

    internal class Active(val id: String, val steps: List<WalkStep>)
}

val LocalWalkthrough = staticCompositionLocalOf<WalkthroughController?> { null }

/** Ids of every walkthrough, also stored in AppSettings.tipsSeen once seen. */
object Walkthroughs {
    const val TODAY = "walk_today"
    const val MEDS = "walk_meds"
    const val HEALTH = "walk_health"
    const val BP_INTRO = "bp_intro"
    val ALL = setOf(TODAY, MEDS, HEALTH, BP_INTRO)
}

/** Marks this element as something a walkthrough can point at. Does nothing outside the app's main screen. */
fun Modifier.walkTarget(key: String): Modifier = composed {
    val controller = LocalWalkthrough.current
    if (controller == null) {
        this
    } else {
        DisposableEffect(controller, key) { onDispose { controller.targets.remove(key) } }
        onGloballyPositioned { coords ->
            val r = coords.boundsInRoot()
            if (controller.targets[key] != r) controller.targets[key] = r
        }
    }
}

/**
 * Starts walkthrough [id] once its screen has settled, unless it was seen before. Put it inside
 * the screen it explains: leaving that screen ends it without marking it seen.
 */
@Composable
fun Walkthrough(id: String, steps: List<WalkStep>, enabled: Boolean = true) {
    val controller = LocalWalkthrough.current ?: return
    val store = LocalContext.current.container.settings
    val settings by store.state.collectAsStateWithLifecycle()
    val seen = id in settings.tipsSeen
    val latestSteps by rememberUpdatedState(steps)
    LaunchedEffect(id, enabled, seen) {
        if (!enabled || seen) return@LaunchedEffect
        // Let the screen finish laying out (and any page transition end) before dimming it.
        delay(700)
        if (controller.active != null) return@LaunchedEffect
        val usable = latestSteps.filter { !it.needsTarget || it.target in controller.targets }
        if (usable.isNotEmpty()) controller.active = WalkthroughController.Active(id, usable)
    }
    DisposableEffect(controller, id) {
        onDispose { if (controller.active?.id == id) controller.active = null }
    }
}

/** Draws the active walkthrough on top of everything. Place it over the whole app, once. */
@Composable
fun WalkthroughHost(controller: WalkthroughController) {
    val active = controller.active
    val store = LocalContext.current.container.settings
    AnimatedVisibility(visible = active != null, enter = fadeIn(), exit = fadeOut()) {
        val a = active ?: return@AnimatedVisibility
        var index by remember(a) { mutableIntStateOf(0) }
        val step = a.steps[index.coerceIn(0, a.steps.lastIndex)]
        val last = index >= a.steps.lastIndex

        fun end() {
            store.update { it.copy(tipsSeen = it.tipsSeen + a.id) }
            controller.active = null
        }
        BackHandler { end() }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                // Taps on the dimmed screen do nothing, so the walkthrough can't be lost by accident.
                .pointerInput(a) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
        ) {
            val density = LocalDensity.current
            val heightPx = with(density) { maxHeight.toPx() }
            val widthPx = with(density) { maxWidth.toPx() }
            val pad = with(density) { 8.dp.toPx() }
            val raw = step.target?.let { controller.targets[it] }
            // Only point at something that's fully on screen.
            val rect = raw?.takeIf { it.top >= 0f && it.bottom <= heightPx && it.left >= 0f && it.right <= widthPx && it.height > 0f }
                ?.let { Rect(it.left - pad, it.top - pad, it.right + pad, it.bottom + pad) }
            val accent = Day.colors.accent

            Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
                drawRect(Color(0xFF0B1626).copy(alpha = 0.72f))
                if (rect != null) {
                    val radius = CornerRadius(18.dp.toPx())
                    drawRoundRect(Color.Transparent, Offset(rect.left, rect.top), rect.size, radius, blendMode = BlendMode.Clear)
                    drawRoundRect(accent, Offset(rect.left, rect.top), rect.size, radius, style = Stroke(3.dp.toPx()))
                }
            }

            // Card goes below the lit area when it's in the top half of the screen, otherwise above it.
            val gap = 16.dp
            val below = rect != null && rect.center.y < heightPx / 2
            val cardModifier = when {
                rect == null -> Modifier.align(Alignment.Center)
                below -> Modifier.align(Alignment.TopCenter).padding(top = with(density) { rect.bottom.toDp() } + gap)
                else -> Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { (heightPx - rect.top).toDp() } + gap)
            }
            Column(
                cardModifier
                    .padding(horizontal = 20.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Day.colors.card)
                    .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.daydose.app.ui.mascot.Mascot(
                        if (last) com.daydose.app.ui.mascot.MascotMood.PARTY else com.daydose.app.ui.mascot.MascotMood.HAPPY,
                        size = 56.dp,
                    )
                    Column(Modifier.padding(start = 10.dp).weight(1f)) {
                        if (a.steps.size > 1) {
                            Text("${index + 1} of ${a.steps.size}", style = MaterialTheme.typography.labelLarge, color = Day.colors.muted)
                        }
                        Text(
                            step.title,
                            style = MaterialTheme.typography.titleLarge, color = Day.colors.ink,
                            modifier = Modifier.padding(end = 8.dp).semantics { heading() },
                        )
                    }
                }
                Text(
                    step.body,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (Day.easy) 20.sp else 17.sp, lineHeight = if (Day.easy) 28.sp else 24.sp),
                    color = Day.colors.ink, modifier = Modifier.padding(end = 8.dp),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (!last) {
                        TextButton(onClick = ::end, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Skip", color = Day.colors.muted, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    Box(Modifier.weight(1f))
                    if (index > 0) {
                        TextButton(onClick = { index-- }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Back", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    TextButton(onClick = { if (last) end() else index++ }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (last) "Got it" else "Next", color = accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
