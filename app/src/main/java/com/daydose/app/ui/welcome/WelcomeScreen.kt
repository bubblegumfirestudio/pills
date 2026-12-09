package com.daydose.app.ui.welcome

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daydose.app.container
import com.daydose.app.data.PillShape
import com.daydose.app.reminders.Notifications
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.PillIcon
import com.daydose.app.ui.components.Walkthroughs
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope

private const val PAGES = 6

/**
 * A short, plain-language tour written for people who don't use apps much.
 * One idea per page, big text, big buttons, and no swiping needed.
 */
@Composable
fun WelcomeScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    val store = context.container.settings
    val settings by store.state.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var notifOk by remember { mutableStateOf(Notifications.canPost(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifOk = it || Notifications.canPost(context) }

    // Finishing the pages leads into the walkthrough of the Today screen (again, when the tour is
    // replayed from Help). Skipping skips both.
    fun finish() {
        store.update { it.copy(onboardingDone = true, tipsSeen = it.tipsSeen - Walkthroughs.TODAY) }
        onFinish()
    }

    fun skip() {
        store.update { it.copy(onboardingDone = true, tipsSeen = it.tipsSeen + Walkthroughs.TODAY) }
        onFinish()
    }

    Column(Modifier.fillMaxSize().background(Day.colors.background).navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Step ${page + 1} of $PAGES", style = MaterialTheme.typography.labelLarge, color = Day.colors.muted, modifier = Modifier.weight(1f))
            if (page < PAGES - 1) {
                TextButton(onClick = ::skip) { Text("Skip tour", color = Day.colors.accent, style = MaterialTheme.typography.labelLarge) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(PAGES) { i ->
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (i <= page) Day.colors.accent else Day.colors.line))
            }
        }

        AnimatedContent(
            targetState = page,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f),
            label = "tour",
        ) { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                when (p) {
                    0 -> Page(
                        art = { PillIcon(PillShape.CAPSULE, 0xFF4C7DF0, size = 120.dp) },
                        title = "Welcome to Daydose",
                        body = "Daydose reminds you when it's time to take your medicine, and keeps track of what you've taken.\n\nThis short tour shows you how it works. It takes about a minute. Tap Next to go on. Afterwards, we'll point out the main buttons on your screen.",
                    )
                    1 -> Page(
                        art = { AlarmMock() },
                        title = "When it's time, your phone rings",
                        body = "A reminder fills the screen, even when your phone is locked.\n\nAfter you take your medicine, tap the big green Taken button. Not ready yet? Tap Snooze and we'll remind you again in a few minutes.",
                    )
                    2 -> Page(
                        art = { IconArt(Icons.Rounded.Add) },
                        title = "Adding a medicine",
                        body = "Tap the round + button at the bottom of the screen.\n\nTake a photo of the pharmacy label. Daydose fills in the medicine for you. Check it, pick your times, and you're done. You can also type it in.",
                    )
                    3 -> Page(
                        art = { IconArt(Icons.Rounded.PhotoCamera) },
                        title = "Take a photo of each pill",
                        body = "You can add a photo of the pill and of the bottle's label. The photo shows on every reminder, so you can tell your pills apart at a glance.\n\nPhotos stay on your phone. They're never uploaded.",
                    )
                    4 -> Page(
                        art = {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                IconArt(Icons.Rounded.Event, small = true)
                                IconArt(Icons.Rounded.Call, small = true)
                            }
                        },
                        title = "Doctors and appointments",
                        body = "Save your doctor's and pharmacy's phone numbers so you can call them with one tap.\n\nAdd your appointments and they'll show up on your day, with a reminder the day before, an hour before, or at a time you choose.",
                    )
                    else -> {
                        Page(
                            art = { IconArt(Icons.Rounded.FormatSize) },
                            title = "Make it easy to read",
                            body = "Easy mode makes the words and buttons bigger and hides the extras, so only what matters is on screen.",
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(Day.colors.card)
                                .border(2.dp, if (settings.easyMode) Day.colors.accent else Day.colors.line, RoundedCornerShape(18.dp))
                                .clickable { store.update { it.copy(easyMode = !it.easyMode) } }
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Easy mode", style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
                                Text(if (settings.easyMode) "On. You can change this any time in Settings." else "Off", style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
                            }
                            Switch(
                                checked = settings.easyMode,
                                onCheckedChange = { v -> store.update { it.copy(easyMode = v) } },
                                colors = SwitchDefaults.colors(checkedTrackColor = Day.colors.accent),
                            )
                        }
                        if (!notifOk && Build.VERSION.SDK_INT >= 33) {
                            OutlinedButton(
                                onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                shape = RoundedCornerShape(28.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            ) {
                                Icon(Icons.Rounded.Notifications, contentDescription = null, tint = Day.colors.accent)
                                Text("  Allow reminders", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                "Your phone will ask if Daydose may send notifications. Tap Allow so your reminders can ring.",
                                style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                            )
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (page > 0) {
                OutlinedButton(
                    onClick = { page-- },
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) { Text("Back", color = Day.colors.ink, style = MaterialTheme.typography.titleMedium) }
            }
            BigButton(
                if (page < PAGES - 1) "Next" else "Start using Daydose",
                { if (page < PAGES - 1) page++ else finish() },
                modifier = Modifier.weight(if (page > 0) 1.6f else 1f),
            )
        }
    }
}

@Composable
private fun Page(art: @Composable () -> Unit, title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { art() }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = Day.colors.ink, modifier = Modifier.semantics { heading() })
        Text(body, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 28.sp), color = Day.colors.ink)
    }
}

@Composable
private fun IconArt(icon: ImageVector, small: Boolean = false) {
    val size = if (small) 96.dp else 120.dp
    Box(Modifier.size(size).clip(CircleShape).background(Day.colors.accentSoft), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(size * 0.5f))
    }
}

/** A small picture of the alarm screen so people recognize it when it rings. */
@Composable
private fun AlarmMock() {
    Column(
        Modifier.width(240.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF0B1626)).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PillIcon(PillShape.ROUND, 0xFFE8833A, size = 56.dp, onDark = true)
        Text("8:00 AM", color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp)
        Text("Time for your morning meds", color = Color(0xFFB9C4D3), fontSize = 13.sp)
        Spacer(Modifier.height(2.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF0E6F68)),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White)
            Text(" Taken", color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Snooze", "Skip").forEach {
                Box(
                    Modifier.weight(1f).heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, Color(0xFF34506F), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) { Text(it, color = Color.White, fontSize = 13.sp) }
            }
        }
    }
}
