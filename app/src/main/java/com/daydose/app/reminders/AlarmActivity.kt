package com.daydose.app.reminders

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daydose.app.appScope
import com.daydose.app.container
import com.daydose.app.data.AlarmWallpaper
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import com.daydose.app.ui.components.MedImage
import com.daydose.app.ui.mascot.AlarmBackdrop
import com.daydose.app.ui.mascot.Mascot
import com.daydose.app.ui.mascot.alarmMood
import com.daydose.app.ui.components.PhotoThumb
import com.daydose.app.ui.theme.DaydoseTheme
import com.daydose.app.ui.theme.Inter
import com.daydose.app.ui.theme.Manrope
import com.daydose.app.util.formatTime
import com.daydose.app.util.slotName
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** Full-screen dose alarm shown over the lock screen. Never shows ads. */
class AlarmActivity : ComponentActivity() {
    companion object {
        fun intent(context: Context, scheduledAt: Long): Intent =
            Intent(context, AlarmActivity::class.java)
                .putExtra(ReminderReceiver.EXTRA_AT, scheduledAt)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

        fun testIntent(context: Context): Intent =
            Intent(context, AlarmActivity::class.java)
                .putExtra(ReminderReceiver.EXTRA_TEST, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        container.fullScreenAds.onAlarmScreen()
        enableEdgeToEdge()
        val test = intent.getBooleanExtra(ReminderReceiver.EXTRA_TEST, false)
        val at = if (test) System.currentTimeMillis() else intent.getLongExtra(ReminderReceiver.EXTRA_AT, 0L)
        if (test) {
            val dismiss = { Notifications.cancel(applicationContext, 42); finish() }
            setContent {
                DaydoseTheme(darkTheme = true, easyMode = container.settings.current.easyMode) {
                    AlarmContent(at = at, test = true, onTake = dismiss, onSnooze = dismiss, onSkip = dismiss, onNothingPending = dismiss)
                }
            }
            return
        }
        setContent {
            DaydoseTheme(darkTheme = true, easyMode = container.settings.current.easyMode) {
                AlarmContent(
                    at = at,
                    test = false,
                    onTake = { done { DoseActions.takeAll(applicationContext, at) } },
                    onSnooze = { DoseActions.snooze(applicationContext, at); finish() },
                    onSkip = { done { DoseActions.skipAll(applicationContext, at) } },
                    onNothingPending = { finish() },
                )
            }
        }
    }

    private fun done(block: suspend () -> Unit) {
        // Run on the app scope so the write finishes even as the activity closes.
        applicationContext.appScope.launch { block() }
        finish()
    }
}

@Composable
internal fun AlarmContent(at: Long, test: Boolean, onTake: () -> Unit, onSnooze: () -> Unit, onSkip: () -> Unit, onNothingPending: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var meds by remember { mutableStateOf<List<Medication>?>(null) }
    LaunchedEffect(at) {
        if (test) {
            meds = listOf(Medication(name = "Test reminder", dose = "Nothing to take, this is just a test", startEpochDay = 0))
            return@LaunchedEffect
        }
        val pending = context.container.doses.pendingAt(at, ZoneId.systemDefault())
        if (pending.isEmpty()) onNothingPending() else meds = pending
    }
    val local = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime()
    val bg = Color(0xFF0B1626)
    val muted = Color(0xFFB9C4D3)
    val outline = Color(0xFF34506F)
    val accent = Color(0xFF0E6F68)

    val settings = context.container.settings.current
    val wallpaper = settings.wallpaper
    val photoLook = wallpaper == AlarmWallpaper.PHOTO
    val cardBg = if (photoLook) Color(0xFF132338) else Color(0x8C0B1626)
    Box(Modifier.fillMaxSize().background(bg)) {
    AlarmBackdrop(wallpaper)
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(top = if (photoLook) 24.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (photoLook) {
                Box(
                    Modifier.size(148.dp).clip(CircleShape).background(Color(0xFF0D1D30)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(120.dp).clip(CircleShape).background(Color(0xFF0F2539)), contentAlignment = Alignment.Center) {
                        val first = meds?.firstOrNull()
                        if (first != null) MedImage(first, size = 104.dp, onDark = true)
                    }
                }
            } else {
                Mascot(alarmMood(wallpaper, settings.mascotMood), size = 168.dp)
            }
            Spacer(Modifier.height(20.dp))
            Text(formatTime(context, at), color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 56.sp)
            Text(
                "Time for your ${slotName(local.hour * 60 + local.minute).lowercase()} meds",
                color = muted, fontFamily = Inter, fontSize = 17.sp,
            )
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            meds.orEmpty().forEach { med ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cardBg).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MedImage(med, size = 56.dp, onDark = true)
                        Column {
                            Text(med.displayName, color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(
                                listOf(med.dose, med.instructions).filter { it.isNotBlank() }.joinToString(" · "),
                                color = muted, fontFamily = Inter, fontSize = 14.sp,
                            )
                        }
                    }
                    if (med.boxPhoto.isNotBlank()) {
                        PhotoThumb(med.boxPhoto, 96.dp)
                    }
                    val days = Schedule.daysOfSupply(med)
                    if (days != null) {
                        HorizontalDivider(color = Color(0xFF22344D))
                        Text("${med.stock} left · about $days days of supply", color = muted, fontFamily = Inter, fontSize = 13.sp)
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onTake,
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(if ((meds?.size ?: 0) > 1) "Taken (all ${meds?.size})" else "Taken", fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp).border(1.5.dp, outline, RoundedCornerShape(28.dp)),
                    shape = RoundedCornerShape(28.dp),
                    border = null,
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = if (photoLook) Color.Transparent else cardBg),
                ) { Text("Snooze ${context.container.settings.current.snoozeMinutes} min", color = Color.White, fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp).border(1.5.dp, outline, RoundedCornerShape(28.dp)),
                    shape = RoundedCornerShape(28.dp),
                    border = null,
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = if (photoLook) Color.Transparent else cardBg),
                ) { Text("Skip dose", color = Color.White, fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
            }
        }
    }
    }
}
