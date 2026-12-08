package com.daydose.app.ui.care

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.daydose.app.container
import com.daydose.app.data.Appointment
import com.daydose.app.data.Contact
import com.daydose.app.data.ContactKind
import com.daydose.app.data.Schedule
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.SectionLabel
import com.daydose.app.ui.theme.Day
import com.daydose.app.util.formatMinutes
import com.daydose.app.util.is24h
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
private fun EditHeader(title: String, onBack: () -> Unit, onDelete: (() -> Unit)?) {
    Row(Modifier.padding(start = 6.dp, top = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Day.colors.ink)
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink, modifier = Modifier.weight(1f))
        if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = Day.colors.danger) }
    }
}

@Composable
private fun ConfirmDelete(what: String, detail: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $what?") },
        text = { Text(detail) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Delete", color = Day.colors.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun EditContactScreen(contactId: Long, kind: ContactKind, onDone: () -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val scope = rememberCoroutineScope()
    var original by remember { mutableStateOf<Contact?>(null) }
    var loaded by remember { mutableStateOf(contactId == 0L) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val realKind = original?.kind ?: kind
    val noun = realKind.label().lowercase()

    LaunchedEffect(contactId) {
        if (contactId != 0L) {
            c.db.careDao().contact(contactId)?.let { o ->
                original = o; name = o.name; phone = o.phone; address = o.address; note = o.note
            }
            loaded = true
        }
    }

    Column(Modifier.fillMaxSize().background(Day.colors.background).imePadding()) {
        EditHeader(if (contactId == 0L) "Add a $noun" else "Edit $noun", onDone, if (original != null) ({ confirmDelete = true }) else null)
        if (!loaded) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CareField(
                if (realKind == ContactKind.DOCTOR) "Doctor's name" else "Pharmacy name", name, { name = it },
                placeholder = if (realKind == ContactKind.DOCTOR) "e.g. Dr. Patel" else "e.g. Main Street Pharmacy",
                capitalization = KeyboardCapitalization.Words,
            )
            CareField("Phone number", phone, { phone = it }, keyboard = KeyboardType.Phone)
            CareField("Address", address, { address = it }, placeholder = "Street, city", capitalization = KeyboardCapitalization.Words, singleLine = false)
            CareField(
                "Note (optional)", note, { note = it },
                placeholder = if (realKind == ContactKind.DOCTOR) "e.g. heart doctor, office hours 9 to 5" else "e.g. Rx number, drive-through",
                singleLine = false,
            )
            ContactActions(phone.trim(), address.trim())
        }
        Box(Modifier.padding(horizontal = 22.dp, vertical = 12.dp).navigationBarsPadding()) {
            BigButton("Save $noun", {
                val item = Contact(
                    id = original?.id ?: 0, kind = realKind, name = name.trim(),
                    phone = phone.trim(), address = address.trim(), note = note.trim(),
                )
                scope.launch {
                    if (item.id == 0L) c.db.careDao().insertContact(item) else c.db.careDao().updateContact(item)
                    onDone()
                }
            }, enabled = name.isNotBlank())
        }
    }

    if (confirmDelete) {
        ConfirmDelete(noun, "${original?.name} will be removed from any medications and appointments it's linked to.", onConfirm = {
            val id = original?.id ?: return@ConfirmDelete
            scope.launch {
                c.db.careDao().deleteContact(id)
                confirmDelete = false
                onDone()
            }
        }, onDismiss = { confirmDelete = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditAppointmentScreen(appointmentId: Long, initialDay: Long, onDone: () -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val contacts by remember { c.db.careDao().observeContacts() }.collectAsState(initial = emptyList())

    var original by remember { mutableStateOf<Appointment?>(null) }
    var loaded by remember { mutableStateOf(appointmentId == 0L) }
    var title by remember { mutableStateOf("") }
    var doctorId by remember { mutableStateOf<Long?>(null) }
    var date by remember { mutableStateOf(LocalDate.ofEpochDay(initialDay).let { if (it.isBefore(LocalDate.now())) LocalDate.now() else it }) }
    var minutes by remember { mutableIntStateOf(10 * 60) }
    var location by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dayBefore by remember { mutableStateOf(true) }
    var hourBefore by remember { mutableStateOf(true) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var pickDoctor by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(appointmentId) {
        if (appointmentId != 0L) {
            c.db.careDao().appointment(appointmentId)?.let { a ->
                original = a
                title = a.title; doctorId = a.doctorId; location = a.location; note = a.note
                val local = Instant.ofEpochMilli(a.startsAt).atZone(zone)
                date = local.toLocalDate(); minutes = local.hour * 60 + local.minute
                dayBefore = a.remindDayBefore; hourBefore = a.remindHourBefore
            }
            loaded = true
        }
    }
    val doctor = contacts.firstOrNull { it.id == doctorId }

    Column(Modifier.fillMaxSize().background(Day.colors.background).imePadding()) {
        EditHeader(if (appointmentId == 0L) "Add an appointment" else "Edit appointment", onDone, if (original != null) ({ confirmDelete = true }) else null)
        if (!loaded) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CareField("What is it?", title, { title = it }, placeholder = "e.g. Checkup, blood test, eye exam")
            ContactChooserRow(ContactKind.DOCTOR, "With", doctor) { pickDoctor = true }

            SectionLabel("When")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { pickDate = true }, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1.4f).height(60.dp)) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = Day.colors.accent)
                    Text("  " + date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())), color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                }
                OutlinedButton(onClick = { pickTime = true }, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f).heightIn(min = 60.dp)) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Day.colors.accent)
                    Text("  " + formatMinutes(context, minutes), color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                }
            }

            CareField(
                "Where (optional)", location, { location = it },
                placeholder = doctor?.address?.takeIf { it.isNotBlank() }?.let { "Leave blank to use $it" } ?: "Address or clinic name",
                capitalization = KeyboardCapitalization.Words, singleLine = false,
            )
            CareField("Note (optional)", note, { note = it }, placeholder = "e.g. bring my medication list, fasting", singleLine = false)

            Column(
                Modifier.fillMaxWidth().background(Day.colors.card, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Remind me", style = MaterialTheme.typography.labelLarge, color = Day.colors.ink)
                ToggleLine("The day before", dayBefore) { dayBefore = it }
                ToggleLine("1 hour before", hourBefore) { hourBefore = it }
            }
        }
        Box(Modifier.padding(horizontal = 22.dp, vertical = 12.dp).navigationBarsPadding()) {
            BigButton("Save appointment", {
                val item = Appointment(
                    id = original?.id ?: 0,
                    title = title.trim(),
                    doctorId = doctorId,
                    startsAt = Schedule.toMillis(date, minutes, zone),
                    location = location.trim(),
                    note = note.trim(),
                    remindDayBefore = dayBefore,
                    remindHourBefore = hourBefore,
                )
                scope.launch {
                    if (item.id == 0L) c.db.careDao().insertAppointment(item) else c.db.careDao().updateAppointment(item)
                    // Only remind about moments from now on, not ones that passed before this was saved.
                    c.scheduler.lastCareCheck = System.currentTimeMillis()
                    c.scheduler.scheduleCare()
                    onDone()
                }
            }, enabled = title.isNotBlank())
        }
    }

    if (pickDoctor) {
        ContactPickerDialog(
            kind = ContactKind.DOCTOR,
            contacts = contacts,
            selectedId = doctorId,
            onPick = { doctorId = it; pickDoctor = false },
            onAdd = { new -> scope.launch { doctorId = c.db.careDao().insertContact(new); pickDoctor = false } },
            onDismiss = { pickDoctor = false },
        )
    }
    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
    if (pickTime) {
        val state = rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = is24h(context))
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { TextButton(onClick = { minutes = state.hour * 60 + state.minute; pickTime = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("Cancel") } },
            text = { TimePicker(state = state) },
        )
    }
    if (confirmDelete) {
        ConfirmDelete("this appointment", original?.title ?: "", onConfirm = {
            val a = original ?: return@ConfirmDelete
            scope.launch {
                c.db.careDao().deleteAppointment(a)
                c.scheduler.scheduleCare()
                confirmDelete = false
                onDone()
            }
        }, onDismiss = { confirmDelete = false })
    }
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Day.colors.accent))
    }
}
