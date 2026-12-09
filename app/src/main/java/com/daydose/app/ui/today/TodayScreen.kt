package com.daydose.app.ui.today

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.ui.text.style.TextAlign
import com.daydose.app.reminders.ReminderHealth
import com.daydose.app.util.is24h
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daydose.app.container
import com.daydose.app.data.DoseItem
import com.daydose.app.data.DoseState
import com.daydose.app.data.Medication
import com.daydose.app.reminders.Notifications
import com.daydose.app.ui.components.Banner
import com.daydose.app.ui.components.WalkStep
import com.daydose.app.ui.components.Walkthrough
import com.daydose.app.ui.components.Walkthroughs
import com.daydose.app.ui.components.walkTarget
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.PillIcon
import com.daydose.app.ui.components.MedImage
import com.daydose.app.ui.components.PhotoThumb
import com.daydose.app.ui.components.rememberPhotoViewer
import com.daydose.app.ui.care.AppointmentCard
import com.daydose.app.ui.care.dial
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Medication
import com.daydose.app.ui.components.ProgressRing
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.theme.Manrope
import com.daydose.app.util.formatTime
import com.daydose.app.util.greeting
import com.daydose.app.util.slotName
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun TodayScreen(
    onAddMed: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddAppointment: (Long) -> Unit,
    onOpenAppointment: (Long) -> Unit,
    onOpenCare: () -> Unit,
    onOpenTour: () -> Unit,
    vm: TodayViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var sheetFor by remember { mutableStateOf<DoseItem?>(null) }
    var addMenu by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val easy = Day.easy
    val context = LocalContext.current

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header(state.date, onOpenSettings, onOpenTour) }
            if (!state.loading) item {
                val (mood, line) = todayLine(state, state.date == today, context)
                com.daydose.app.ui.components.DaydoseSays(line, mood = mood)
            }
            item { PermissionBanners(onOpenSettings) }
            if (!state.loading && !state.hasMeds) {
                item { EmptyState(onAddMed) }
            } else {
                item { Box(Modifier.walkTarget("today_hero")) { HeroCard(state, isToday = state.date == today) } }
                if (!easy) {
                    item { WeekStrip(state, onSelect = vm::select, onShift = vm::shiftWeek) }
                } else if (state.date != today) {
                    item { BigButton("Back to today", { vm.select(today) }) }
                }
                state.refills.forEach { (med, days) ->
                    item(key = "refill_${med.id}") {
                        val pharmacy = med.pharmacyId?.let { state.care.contacts[it] }
                        Banner(
                            text = (if (days <= 0) "${med.name}: you're out. Time to refill." else "${med.name}: $days days left. Time to order a refill.") +
                                (pharmacy?.let { " Call ${it.name}." } ?: ""),
                            actionLabel = if (pharmacy != null && pharmacy.phone.isNotBlank()) "Call" else null,
                            onAction = pharmacy?.let { p -> { dial(context, p.phone) } },
                        )
                    }
                }
                if (state.care.dayAppointments.isNotEmpty()) {
                    item { Text("Appointments", style = MaterialTheme.typography.titleSmall, color = Day.colors.ink) }
                    state.care.dayAppointments.forEach { a ->
                        item(key = "appt_${a.id}") {
                            AppointmentCard(a, a.doctorId?.let { state.care.contacts[it] }, showDay = false) { onOpenAppointment(a.id) }
                        }
                    }
                } else if (state.date == today) {
                    state.care.upcoming?.let { a ->
                        item(key = "upcoming_${a.id}") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Coming up", style = MaterialTheme.typography.titleSmall, color = Day.colors.ink)
                                AppointmentCard(a, a.doctorId?.let { state.care.contacts[it] }) { onOpenAppointment(a.id) }
                            }
                        }
                    }
                }
                val scheduled = state.items.filter { it.scheduled }
                val groups = scheduled.groupBy { it.scheduledAt }
                if (groups.isEmpty() && state.hasMeds) {
                    item {
                        Text(
                            "Nothing scheduled for this day.",
                            style = MaterialTheme.typography.bodyLarge, color = Day.colors.muted,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                }
                groups.forEach { (at, doses) ->
                    item(key = "slot_$at") { SlotGroup(at, doses, onTap = { sheetFor = it }, onTake = vm::take) }
                }
                if (state.asNeeded.isNotEmpty()) {
                    item { AsNeededSection(state.asNeeded, state.items, onLog = vm::logAsNeeded) }
                }
            }
        }

        if (state.hasMeds) {
            Surface(
                onClick = { addMenu = true },
                shape = RoundedCornerShape(20.dp),
                color = Day.colors.accent,
                shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(22.dp).size(60.dp).walkTarget("today_add"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add a medication or appointment", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }
    }

    val onboarded by context.container.settings.state.collectAsStateWithLifecycle()
    Walkthrough(
        Walkthroughs.TODAY,
        enabled = onboarded.onboardingDone && !state.loading,
        steps = listOf(
            WalkStep(
                if (state.hasMeds) "today_hero" else null,
                "This is your day",
                "Your Today screen shows each medicine at its time. When a reminder rings, tap Taken after you take it, and Daydose keeps the record for you.",
            ),
            WalkStep(
                "today_add",
                if (state.hasMeds) "Add more" else "Add your first medicine",
                if (state.hasMeds) "Tap + to add another medicine or a doctor's appointment."
                else "Tap here and take a photo of the label on your pill bottle. Daydose fills in the details, and you check them. You can also type it in.",
            ),
            WalkStep("tab_meds", "Your medicine list", "All your medicines are here. Tap one to change its times, add a photo of the pill, or pause it.", needsTarget = true),
            WalkStep("tab_health", "Blood pressure", "Log your readings here, see how they change, and share a report with your doctor.", needsTarget = true),
            WalkStep("tab_history", "History", "See which doses you took or missed, day by day.", needsTarget = true),
            WalkStep("today_settings", "Settings", "Turn on Easy mode for bigger text, pick your alarm sound, and back up your records.", needsTarget = true),
            WalkStep("today_help", "Help is always here", "Tap the question mark any time to see this tour again.", needsTarget = true),
        ),
    )

    if (addMenu) {
        AddMenuSheet(
            onDismiss = { addMenu = false },
            onAddMed = { addMenu = false; onAddMed() },
            onAddAppointment = { addMenu = false; onAddAppointment(state.date.toEpochDay()) },
            onOpenCare = { addMenu = false; onOpenCare() },
        )
    }

    sheetFor?.let { item ->
        DoseSheet(
            item = item,
            onDismiss = { sheetFor = null },
            onTake = { vm.take(item); sheetFor = null },
            onSkip = { vm.skip(item); sheetFor = null },
            onUndo = { vm.undo(item); sheetFor = null },
            onTakeAt = { minutes -> vm.takeAt(item, minutes); sheetFor = null },
        )
    }
}

@Composable
private fun Header(date: LocalDate, onOpenSettings: () -> Unit, onOpenTour: () -> Unit) {
    val now = LocalTime.now()
    val fmt = remember { DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(date.format(fmt), style = MaterialTheme.typography.labelLarge, color = Day.colors.muted, fontWeight = FontWeight.Medium)
        Text(
            if (date == LocalDate.now()) greeting(now.hour * 60 + now.minute) else "Doses for this day",
            style = MaterialTheme.typography.headlineMedium, color = Day.colors.ink,
        )
    }
    IconButton(onClick = onOpenTour, modifier = Modifier.walkTarget("today_help").clip(CircleShape).background(Day.colors.accentSoft)) {
        Icon(Icons.Rounded.HelpOutline, contentDescription = "Help: how Daydose works", tint = Day.colors.accent)
    }
    Spacer(Modifier.width(8.dp))
    IconButton(onClick = onOpenSettings, modifier = Modifier.walkTarget("today_settings").clip(CircleShape).background(Day.colors.accentSoft)) {
        Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = Day.colors.accent)
    }
    }
}

@Composable
private fun PermissionBanners(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var notifOk by remember { mutableStateOf(Notifications.canPost(context)) }
    var problems by remember { mutableStateOf(ReminderHealth.check(context).count { !it.ok && it.critical }) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifOk = Notifications.canPost(context)
        problems = ReminderHealth.check(context).count { !it.ok && it.critical }
    }
    fun openNotificationSettings() {
        runCatching {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifOk = granted && Notifications.canPost(context)
        problems = ReminderHealth.check(context).count { !it.ok && it.critical }
        // Android stops showing the permission prompt after it's been declined, so go to settings instead.
        if (!granted) openNotificationSettings()
    }
    val seen = context.container.settings.state.collectAsStateWithLifecycle().value.reminderCheckSeen

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!notifOk && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Banner(
                text = "Reminders are off: Daydose isn't allowed to show notifications. Turn them on so you get your dose alarms.",
                actionLabel = "Turn on",
                onAction = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            )
        } else if (!notifOk) {
            Banner(
                text = "Reminders are off: notifications for Daydose are turned off in Android settings.",
                actionLabel = "Open settings",
                onAction = { openNotificationSettings() },
            )
        } else if (problems > 0) {
            Banner(
                text = if (problems == 1) "1 setting could stop your reminders from arriving." else "$problems settings could stop your reminders from arriving.",
                actionLabel = "Fix",
                onAction = onOpenSettings,
            )
        } else if (!seen) {
            Banner(
                text = "Run the 1-minute reminder check so alarms work reliably on your phone.",
                actionLabel = "Check",
                onAction = onOpenSettings,
                warn = false,
            )
        }
    }
}

@Composable
private fun HeroCard(state: TodayState, isToday: Boolean) {
    val context = LocalContext.current
    val colors = Day.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.hero).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        val progress = if (state.total == 0) 0f else state.taken.toFloat() / state.total
        ProgressRing(progress, colors.heroTrack, colors.accentBright, Modifier.size(76.dp)) {
            // Sized to the ring, not the phone's font size, so it always fits inside the circle.
            val ringText = with(LocalDensity.current) { 19.dp.toSp() }
            Text("${state.taken}/${state.total}", color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = ringText, maxLines = 1, softWrap = false)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val next = state.next
            val title: String
            val sub: String
            when {
                state.total == 0 -> { title = "No doses scheduled"; sub = "Enjoy the day off" }
                next == null -> { title = "All done for the day"; sub = "Every dose is logged" }
                else -> {
                    title = "Next: ${next.med.name} at ${formatTime(context, next.scheduledAt)}"
                    val mins = (next.scheduledAt - state.now) / 60_000
                    val whenText = when {
                        !isToday -> ""
                        mins > 90 -> "In ${(mins + 30) / 60} hours"
                        mins > 1 -> "In $mins minutes"
                        mins >= -1 -> "Now"
                        else -> "${-mins} minutes late"
                    }
                    sub = listOf(whenText, next.med.instructions).filter { it.isNotBlank() }.joinToString(" · ")
                }
            }
            Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 5, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, color = colors.heroMuted, style = MaterialTheme.typography.bodyMedium)
            if (state.streak > 1 && !Day.easy) {
                Text("${state.streak}-day on-time streak", color = colors.accentBright, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun WeekStrip(state: TodayState, onSelect: (LocalDate) -> Unit, onShift: (Long) -> Unit) {
    val colors = Day.colors
    val today = LocalDate.now()
    val monday = state.week.firstOrNull()?.date
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onShift(-1) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous week", tint = colors.muted)
        }
        val label = when {
            monday == null -> ""
            !today.isBefore(monday) && today.isBefore(monday.plusDays(7)) -> "This week"
            else -> "Week of " + monday.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.muted, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        if (state.date != today) {
            TextButton(onClick = { onSelect(today) }) { Text("Today", color = colors.accent) }
        }
        IconButton(onClick = { onShift(1) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next week", tint = colors.muted)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        state.week.forEach { day ->
            val selected = day.date == state.date
            val dot = when {
                day.date.isAfter(today) || day.scheduled == 0 -> Color.Transparent
                day.allTaken -> colors.accent
                day.allAnswered -> colors.accentBright
                day.date == today -> Color(0xFFF59E0B)
                day.taken == 0 -> colors.danger
                else -> Color(0xFFF59E0B)
            }
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) colors.hero else Color.Transparent)
                    .clickable { onSelect(day.date) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) colors.heroMuted else colors.muted,
                )
                Text(
                    day.date.dayOfMonth.toString(),
                    fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    color = if (selected) Color.White else colors.ink,
                )
                Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            }
        }
    }
    }
}

@Composable
private fun SlotGroup(at: Long, doses: List<DoseItem>, onTap: (DoseItem) -> Unit, onTake: (DoseItem) -> Unit) {
    val context = LocalContext.current
    val local = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.animateContentSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text(slotName(local.hour * 60 + local.minute), style = MaterialTheme.typography.titleSmall, color = Day.colors.ink)
            Text(formatTime(context, at), style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
        }
        doses.forEach { DoseCard(it, onTap, onTake) }
    }
}

@Composable
private fun DoseCard(item: DoseItem, onTap: (DoseItem) -> Unit, onTake: (DoseItem) -> Unit) {
    val context = LocalContext.current
    val colors = Day.colors
    val actionable = item.state == DoseState.DUE || item.state == DoseState.OVERDUE
    val borderColor = when (item.state) {
        DoseState.DUE -> colors.accent
        DoseState.OVERDUE -> colors.danger
        else -> Color.Transparent
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.card)
            .border(2.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable { onTap(item) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MedImage(item.med, size = if (Day.easy) 56.dp else 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                item.med.displayName, style = MaterialTheme.typography.labelLarge, color = colors.ink,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            val detail = listOf(item.med.dose, item.med.instructions).filter { it.isNotBlank() }.joinToString(" · ")
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (item.state == DoseState.OVERDUE) {
                Text("Unconfirmed", style = MaterialTheme.typography.labelMedium, color = colors.danger)
            }
        }
        when (item.state) {
            DoseState.TAKEN -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = "Taken", tint = colors.accent, modifier = Modifier.size(20.dp))
                Text(formatTime(context, item.log?.actionAt ?: item.scheduledAt), style = MaterialTheme.typography.labelMedium, color = colors.accent)
            }
            DoseState.SKIPPED -> Text("Skipped", style = MaterialTheme.typography.labelMedium, color = colors.muted)
            DoseState.UPCOMING -> Text("Later", style = MaterialTheme.typography.labelMedium, color = colors.muted)
            DoseState.DUE, DoseState.OVERDUE -> Button(
                onClick = { onTake(item) },
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 18.dp),
                modifier = Modifier.heightIn(min = if (Day.easy) 52.dp else 40.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (item.state == DoseState.OVERDUE) colors.danger else colors.accent,
                    contentColor = Color.White,
                ),
            ) { Text(if (Day.easy) "I took it" else if (item.state == DoseState.OVERDUE) "Mark taken" else "Take", fontWeight = FontWeight.SemiBold) }
        }
        if (!actionable) Spacer(Modifier.width(0.dp))
    }
}

@Composable
private fun AsNeededSection(meds: List<Medication>, items: List<DoseItem>, onLog: (Medication) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("As needed", style = MaterialTheme.typography.titleSmall, color = Day.colors.ink)
        meds.forEach { med ->
            val logged = items.filter { it.med.id == med.id && it.state == DoseState.TAKEN }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Day.colors.card).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MedImage(med, size = if (Day.easy) 56.dp else 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(med.displayName, style = MaterialTheme.typography.labelLarge, color = Day.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (logged.isEmpty()) "Not taken today"
                        else "Taken ${logged.size}× · last ${formatTime(context, logged.maxOf { it.scheduledAt })}",
                        style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                    )
                }
                OutlinedButton(onClick = { onLog(med) }, shape = RoundedCornerShape(20.dp), modifier = Modifier.heightIn(min = 40.dp)) {
                    Text("Log dose", color = Day.colors.ink)
                }
            }
        }
    }
}

/** What Daydose says at the top of Today, and how he looks saying it. */
private fun todayLine(state: TodayState, isToday: Boolean, context: android.content.Context): Pair<com.daydose.app.ui.mascot.MascotMood?, String> {
    val next = state.next
    val left = state.total - state.taken
    return when {
        !state.hasMeds -> com.daydose.app.ui.mascot.MascotMood.WAVE to "Hi! Add a medicine and I'll remind you right on time."
        !isToday -> null to "Here's what was planned for this day. Tap a dose to change it."
        state.total == 0 -> null to "Nothing to take today. Enjoy your day!"
        next == null -> com.daydose.app.ui.mascot.MascotMood.PARTY to "All done for today! I'm so proud of you."
        next.scheduledAt < state.now - 15 * 60_000L -> com.daydose.app.ui.mascot.MascotMood.SASSY to
            "Psst… your ${formatTime(context, next.scheduledAt)} ${next.med.name} is still waiting on you."
        state.streak > 2 -> com.daydose.app.ui.mascot.MascotMood.PROUD to "${state.streak} days in a row! $left to go today."
        else -> null to (if (left == 1) "Just 1 dose left today." else "$left doses left today.") + " I'll ring at ${formatTime(context, next.scheduledAt)}."
    }
}

@Composable
private fun EmptyState(onAddMed: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Day.colors.card).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Let's add your first medicine", style = MaterialTheme.typography.titleLarge, color = Day.colors.ink, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold)
        Text(
            "I remind you at the right time, keep track of what you've taken, and tell you before you run out.",
            style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
        )
        Spacer(Modifier.height(4.dp))
        BigButton("Snap a picture of the label", onAddMed, modifier = Modifier.walkTarget("today_add"))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DoseSheet(item: DoseItem, onDismiss: () -> Unit, onTake: () -> Unit, onSkip: () -> Unit, onUndo: () -> Unit, onTakeAt: (Int) -> Unit) {
    val context = LocalContext.current
    var pickTime by remember { mutableStateOf(false) }
    val doseDate = Instant.ofEpochMilli(item.scheduledAt).atZone(ZoneId.systemDefault()).toLocalDate()
    val isFutureDay = doseDate.isAfter(LocalDate.now())
    val isPastDay = doseDate.isBefore(LocalDate.now())
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Day.colors.card) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MedImage(item.med, size = 56.dp)
                Column {
                    Text(item.med.displayName, style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
                    Text(
                        listOf("Scheduled ${formatTime(context, item.scheduledAt)}", item.med.dose).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                    )
                }
            }
            if (item.med.instructions.isNotBlank()) {
                Text(item.med.instructions, style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink)
            }
            MedPhotos(item.med)
            when (item.state) {
                DoseState.TAKEN, DoseState.SKIPPED -> {
                    Text(
                        if (item.state == DoseState.TAKEN) "Taken at ${formatTime(context, item.log?.actionAt ?: item.scheduledAt)}" else "Skipped",
                        style = MaterialTheme.typography.labelLarge, color = Day.colors.muted,
                    )
                    if (item.state == DoseState.TAKEN) {
                        OutlinedButton(onClick = { pickTime = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(26.dp)) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Day.colors.ink)
                            Spacer(Modifier.width(8.dp))
                            Text("Change the time I took it", color = Day.colors.ink)
                        }
                    }
                    OutlinedButton(onClick = onUndo, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(26.dp)) {
                        Icon(Icons.Rounded.Undo, contentDescription = null, tint = Day.colors.ink)
                        Spacer(Modifier.width(8.dp))
                        Text("Undo", color = Day.colors.ink)
                    }
                }
                else -> if (isFutureDay) {
                    Text("You can log this dose on the day.", style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted)
                } else {
                    BigButton(if (isPastDay) "Mark as taken on time" else "Mark as taken now", onTake, leading = { Icon(Icons.Rounded.Check, contentDescription = null) })
                    OutlinedButton(onClick = { pickTime = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(26.dp)) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Day.colors.ink)
                        Spacer(Modifier.width(8.dp))
                        Text("Taken at a different time", color = Day.colors.ink)
                    }
                    OutlinedButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(26.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = null, tint = Day.colors.ink)
                        Spacer(Modifier.width(8.dp))
                        Text("Skip this dose", color = Day.colors.ink)
                    }
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Close", color = Day.colors.muted)
            }
        }
    }
    if (pickTime) {
        val initial = Instant.ofEpochMilli(item.log?.actionAt ?: item.scheduledAt).atZone(ZoneId.systemDefault()).toLocalTime()
        TakenTimeDialog(
            initialMinutes = initial.hour * 60 + initial.minute,
            is24 = is24h(context),
            onDismiss = { pickTime = false },
            onConfirm = { m -> pickTime = false; onTakeAt(m) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TakenTimeDialog(initialMinutes: Int, is24: Boolean, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = initialMinutes / 60, initialMinute = initialMinutes % 60, is24Hour = is24)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("When did you take it?") },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state = state) },
    )
}

/** The pill and bottle photos, side by side, each opening full screen when tapped. */
@Composable
fun MedPhotos(med: Medication) {
    if (med.photoFiles.isEmpty()) return
    val viewer = rememberPhotoViewer()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(
            med.pillPhoto to (if (med.form == "film") "Film or wrapper" else "The pill"),
            med.boxPhoto to "Bottle or box label",
            med.referencePhoto to "Reference photo",
        ).filter { it.first.isNotBlank() }.forEach { (name, caption) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PhotoThumb(name, 120.dp, onClick = { viewer.show(name, caption) })
                Text(caption, style = MaterialTheme.typography.labelSmall, color = Day.colors.muted)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMenuSheet(onDismiss: () -> Unit, onAddMed: () -> Unit, onAddAppointment: () -> Unit, onOpenCare: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Day.colors.card) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("What would you like to add?", style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
            AddOption(Icons.Rounded.Medication, "A medication", "Scan the pharmacy label, or type it in", onAddMed)
            AddOption(Icons.Rounded.Event, "A doctor's appointment", "Shows on your day, with reminders", onAddAppointment)
            AddOption(Icons.Rounded.MedicalServices, "A doctor or pharmacy", "Save their phone number and address", onOpenCare)
        }
    }
}

@Composable
private fun AddOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.5.dp, Day.colors.line, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Day.colors.accentSoft), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
        }
    }
}
