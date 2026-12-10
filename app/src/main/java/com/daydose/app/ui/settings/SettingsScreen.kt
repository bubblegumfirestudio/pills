package com.daydose.app.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.daydose.app.BuildConfig
import com.daydose.app.container
import com.daydose.app.data.AlertStyle
import com.daydose.app.data.Backup
import com.daydose.app.reminders.HealthItem
import com.daydose.app.reminders.Notifications
import com.daydose.app.reminders.ReminderHealth
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.SectionLabel
import com.daydose.app.ui.theme.Day
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

const val PRIVACY_URL = "https://github.com/bubblegumfirestudio/pills/blob/claude/project-thread-szh074/PRIVACY.md"

fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenTour: () -> Unit, onOpenAbout: () -> Unit = {}, onOpenHelp: () -> Unit = {}) {
    val context = LocalContext.current
    val c = context.container
    val settings by c.settings.state.collectAsState()
    val product by c.billing.product.collectAsState()
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current

    var health by remember { mutableStateOf(ReminderHealth.check(context)) }
    var testSent by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val billingNotice by c.billing.notice.collectAsState()
    LaunchedEffect(billingNotice) {
        billingNotice?.let { message = it; c.billing.clearNotice() }
    }
    var pendingRestore by remember { mutableStateOf<Backup.Parsed?>(null) }
    var showSounds by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        health = ReminderHealth.check(context)
        c.settings.update { it.copy(reminderCheckSeen = true) }
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        }
        health = ReminderHealth.check(context)
    }

    val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val picked: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            val name = picked?.let { RingtoneManager.getRingtone(context, it)?.getTitle(context) } ?: "Default alarm"
            c.settings.update { it.copy(soundUri = picked?.toString(), soundName = name) }
            Notifications.createChannels(context)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = try {
                val json = Backup.export(context, c.db)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(target)?.use { it.write(json.toByteArray()) }
                }
                "Backup saved. Keep it somewhere safe, like Google Drive or email."
            } catch (e: Exception) {
                "Couldn't save the backup. Try saving it to a different place, such as Downloads or Google Drive."
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(source)?.use { it.readBytes().decodeToString() } ?: ""
                }
                pendingRestore = Backup.parse(text)
            } catch (e: IllegalArgumentException) {
                message = e.message
            } catch (e: Exception) {
                message = "Couldn't read that file. Choose a backup file that Daydose saved (it ends in .json)."
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Day.colors.background)) {
        Row(Modifier.padding(start = 6.dp, top = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Day.colors.ink)
            }
            Text("Settings", style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            com.daydose.app.ui.components.DaydoseSays("Make me yours! Pick my mood, how your alarm looks and sounds, and more.")
            Section("Easy to use") {
                ToggleRow("Easy mode", "Bigger text and buttons, and fewer things on screen.", settings.easyMode) { v ->
                    c.settings.update { it.copy(easyMode = v) }
                }
                SettingRow("How Daydose works", "A 1-minute tour with Daydose of the main things the app does", "Start") { onOpenHelp() }
                SettingRow("Set up again with Daydose", "Add a medicine, pick reminder style, wallpaper and sound", "Start") { onOpenTour() }
                SettingRow("Help tips", if (settings.tipsSeen.isEmpty()) "Showing on each screen" else "Show the tips on each screen again", "Show") {
                    c.settings.update { it.copy(tipsSeen = emptySet()) }
                    message = "Help tips will show again on each screen."
                }
            }

            // Reminder check
            Section("Reminder check") {
                val problems = health.count { !it.ok }
                Text(
                    if (problems == 0) "Everything looks good. Your reminders should arrive on time."
                    else "$problems ${if (problems == 1) "setting needs" else "settings need"} attention so reminders arrive reliably.",
                    style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                )
                health.forEach { item ->
                    HealthRow(item) {
                        if (item.fix == null && Build.VERSION.SDK_INT >= 33) {
                            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else if (item.fix != null) {
                            runCatching { context.startActivity(item.fix) }
                        }
                    }
                }
                ReminderHealth.makerTip()?.let { (maker, tip) ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Day.colors.accentSoft).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = Day.colors.ink, modifier = Modifier.size(18.dp))
                            Text("Extra step for $maker phones", style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
                        }
                        Text(tip, style = MaterialTheme.typography.bodySmall, color = Day.colors.ink)
                        Text(
                            "More help for your phone",
                            style = MaterialTheme.typography.labelMedium, color = Day.colors.accent,
                            modifier = Modifier.clickable { runCatching { uri.openUri(ReminderHealth.makerInfoUrl()) } },
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        c.scheduler.scheduleTest(5)
                        testSent++
                    },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(if (testSent == 0) "Send a test reminder" else "Test reminder coming in 5 seconds…", color = Day.colors.ink) }
                Text(
                    "Lock your phone after tapping to see exactly what a real reminder does.",
                    style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                )
            }

            // Alerts
            Section("Reminders") {
                SectionLabel("Default alert for new medications")
                AlertStylePicker(settings.defaultAlertStyle) { style -> c.settings.update { it.copy(defaultAlertStyle = style) } }
                Text("You can choose a different alert for each medication.", style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)

                SettingRow("Sound", settings.soundName) { showSounds = true }
                if (showSounds) SoundSheet(onDismiss = { showSounds = false }) {
                    showSounds = false
                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Reminder sound")
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, c.settings.soundUriOrNull())
                    runCatching { soundPicker.launch(intent) }
                }
                ToggleRow("Keep ringing until answered", "For alarms. Turn off to ring once.", settings.ringUntilAnswered) { v ->
                    c.settings.update { it.copy(ringUntilAnswered = v) }
                }
                ToggleRow("Ring during Do Not Disturb", "Reminders count as alarms, which Do Not Disturb lets through by default.", settings.ringInDnd) { v ->
                    c.settings.update { it.copy(ringInDnd = v) }
                }
                ToggleRow("Remind me again if I don't answer", "One more reminder ${settings.followUpMinutes} minutes later.", settings.followUpEnabled) { v ->
                    c.settings.update { it.copy(followUpEnabled = v) }
                }
                SectionLabel("Snooze length")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 30).forEach { m ->
                        Pill("$m min", settings.snoozeMinutes == m) { c.settings.update { it.copy(snoozeMinutes = m) } }
                    }
                }
                Text(
                    "Volume follows your phone's alarm volume for alarms and notification volume for notifications.",
                    style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                )
            }

            Section("Daydose") {
                DaydoseLookSettings()
            }

            // Backup
            Section("Backup") {
                Text(
                    "Your data stays on this phone and is never locked in. Save a backup file to Drive or email, and restore it on a new phone. Backups include your photos, appointments, doctors and pharmacies.",
                    style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("daydose-backup-${LocalDate.now()}.json") },
                        shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("Save backup", color = Day.colors.ink) }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                        shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("Restore", color = Day.colors.ink) }
                }
            }

            // Ads
            Section("Ads") {
                if (settings.adsRemoved) {
                    Text("Ads are removed. Thank you for supporting Daydose!", style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink)
                } else {
                    Text(
                        "Daydose is free because of a few small ads. They never appear on the Today screen or your alarms, and never make sound.",
                        style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                    )
                    val price = product?.let { c.billing.priceText() }
                    if (price != null) {
                        BigButton("Remove ads for $price, one time", {
                            context.findActivity()?.let { c.billing.buy(it) }
                        })
                    }
                    if (price == null) {
                        Text(
                            "The one-time Remove ads option appears here when Google Play is available on this phone.",
                            style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                        )
                    }
                    TextButton(onClick = { c.billing.restore { result -> message = result } }) {
                        Text("Restore purchase", color = Day.colors.accent)
                    }
                }
                if (c.ads.privacyOptionsRequired) {
                    TextButton(onClick = { context.findActivity()?.let { c.ads.showPrivacyOptions(it) } }) {
                        Text("Ad privacy choices", color = Day.colors.accent)
                    }
                }
            }

            Section("About") {
                SettingRow("About Daydose & privacy policy", "Version, credits, and how your data stays on your phone", "Open") { onOpenAbout() }
                Text(
                    "Daydose ${BuildConfig.VERSION_NAME}. Daydose is a reminder tool, not medical advice. Always follow your doctor's and pharmacist's instructions.",
                    style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    message?.let { text ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
        )
    }

    pendingRestore?.let { data ->
        val s = data.summary
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore this backup?") },
            text = {
                Text("It has ${s.medications} medications, ${s.doses} logged doses, ${s.readings} blood pressure readings, ${s.appointments} appointments and ${s.contacts} doctors and pharmacies. Everything currently in Daydose on this phone will be replaced.")
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        message = try {
                            Backup.restore(context, c.db, data)
                            c.scheduler.rescheduleAll()
                            "Backup restored."
                        } catch (e: Exception) {
                            "Restore didn't work, so nothing on this phone was changed. The file may be damaged. Try another backup file."
                        }
                    }
                }) { Text("Replace and restore", color = Day.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Day.colors.card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
private fun HealthRow(item: HealthItem, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            if (item.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = if (item.ok) "OK" else "Needs attention",
            tint = when {
                item.ok -> Day.colors.accent
                item.critical -> Day.colors.danger
                else -> Color(0xFFD97706)
            },
            modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
            Text(if (item.ok) item.okText else item.problemText, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
        }
        if (!item.ok) {
            TextButton(onClick = onFix) { Text("Fix", color = Day.colors.accent, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun AlertStylePicker(selected: AlertStyle, onSelect: (AlertStyle) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AlertStyle.values().forEach { style ->
            val on = style == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (on) Day.colors.accentSoft else Day.colors.card)
                    .border(if (on) 2.dp else 1.5.dp, if (on) Day.colors.accent else Day.colors.line, RoundedCornerShape(14.dp))
                    .clickable { onSelect(style) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape)
                        .border(2.dp, if (on) Day.colors.accent else Day.colors.muted, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(Day.colors.accent)) }
                Column(Modifier.weight(1f)) {
                    Text(style.label, style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
                    Text(style.description, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
                }
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, action: String = "Change", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
            Text(value, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
        }
        Text(action, style = MaterialTheme.typography.labelMedium, color = Day.colors.accent)
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Day.colors.accent))
    }
}

@Composable
private fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Day.colors.accentSoft else Day.colors.card)
            .border(if (selected) 2.dp else 1.5.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = Day.colors.ink) }
}
