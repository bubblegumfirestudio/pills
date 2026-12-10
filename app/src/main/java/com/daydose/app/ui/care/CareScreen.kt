package com.daydose.app.ui.care

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daydose.app.container
import com.daydose.app.data.Appointment
import com.daydose.app.data.Contact
import com.daydose.app.data.ContactKind
import com.daydose.app.ui.components.TipCard
import com.daydose.app.ui.theme.Day
import com.daydose.app.util.formatTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Doctors, pharmacies and upcoming appointments in one place. */
@Composable
fun CareScreen(
    onBack: (() -> Unit)?,
    onEditAppointment: (Long) -> Unit,
    onEditContact: (Long, ContactKind) -> Unit,
) {
    val context = LocalContext.current
    val dao = context.container.db.careDao()
    val startOfToday = remember { LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    val appts by remember { dao.observeAppointmentsFrom(startOfToday) }.collectAsState(initial = emptyList())
    val contacts by remember { dao.observeContacts() }.collectAsState(initial = emptyList())
    val byId = contacts.associateBy { it.id }

    Column(Modifier.fillMaxSize().background(Day.colors.background)) {
        Row(Modifier.padding(start = 6.dp, top = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Day.colors.ink)
                }
            } else Spacer(Modifier.width(16.dp))
            Text("Doctors & appointments", style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { com.daydose.app.ui.components.DaydoseSays("Save your doctors and pharmacy so you can call them with one tap. I'll remind you about visits too.", mood = com.daydose.app.ui.mascot.MascotMood.HAPPY) }
            item {
                TipCard(
                    "care",
                    "Keep your care team handy",
                    "Save your doctors and pharmacy here so you can call them with one tap. Add appointments and they'll show up on your Today screen, with a reminder the day before, an hour before, or at a time you choose.",
                )
            }
            item { SectionHeader("Upcoming appointments", "Add") { onEditAppointment(0) } }
            if (appts.isEmpty()) item { Empty("No appointments yet. Tap Add to put one on your schedule.") }
            items(appts, key = { "a${it.id}" }) { a -> AppointmentCard(a, a.doctorId?.let(byId::get)) { onEditAppointment(a.id) } }

            item { SectionHeader("Doctors", "Add") { onEditContact(0, ContactKind.DOCTOR) } }
            val doctors = contacts.filter { it.kind == ContactKind.DOCTOR }
            if (doctors.isEmpty()) item { Empty("Add your doctor's name and phone number.") }
            items(doctors, key = { "d${it.id}" }) { c -> ContactCard(c) { onEditContact(c.id, c.kind) } }

            item { SectionHeader("Pharmacies", "Add") { onEditContact(0, ContactKind.PHARMACY) } }
            val pharmacies = contacts.filter { it.kind == ContactKind.PHARMACY }
            if (pharmacies.isEmpty()) item { Empty("Add your pharmacy so refill reminders can show a Call button.") }
            items(pharmacies, key = { "p${it.id}" }) { c -> ContactCard(c) { onEditContact(c.id, c.kind) } }
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Day.colors.ink, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = Day.colors.accent)
            Text(action, color = Day.colors.accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted, modifier = Modifier.padding(vertical = 4.dp))
}

fun appointmentDay(millis: Long): String {
    val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
    }
}

/** A card for one appointment, used here and on the Today screen. */
@Composable
fun AppointmentCard(appt: Appointment, doctor: Contact?, showDay: Boolean = true, onClick: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Day.colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Day.colors.accentSoft), contentAlignment = Alignment.Center) {
                Icon(ContactKind.DOCTOR.icon(), contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(appt.title, style = MaterialTheme.typography.titleSmall, color = Day.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val whenText = (if (showDay) appointmentDay(appt.startsAt) + " at " else "") + formatTime(context, appt.startsAt)
                Text(
                    listOfNotNull(whenText, doctor?.name).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                )
            }
        }
        val place = appt.location.ifBlank { doctor?.address ?: "" }
        if (appt.note.isNotBlank()) Text(appt.note, style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink)
        ContactActions(doctor?.phone ?: "", place)
    }
}

@Composable
private fun ContactCard(c: Contact, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Day.colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Day.colors.accentSoft), contentAlignment = Alignment.Center) {
                Icon(c.kind.icon(), contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(c.name, style = MaterialTheme.typography.titleSmall, color = Day.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOf(c.phone, c.address).filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted, maxLines = 2)
            }
        }
        ContactActions(c.phone, c.address)
    }
}
