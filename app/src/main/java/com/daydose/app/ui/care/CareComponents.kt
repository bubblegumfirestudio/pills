package com.daydose.app.ui.care

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daydose.app.data.Contact
import com.daydose.app.data.ContactKind
import com.daydose.app.ui.theme.Day

fun ContactKind.label(): String = if (this == ContactKind.DOCTOR) "Doctor" else "Pharmacy"
fun ContactKind.icon(): ImageVector = if (this == ContactKind.DOCTOR) Icons.Rounded.MedicalServices else Icons.Rounded.LocalPharmacy

/** Opens the phone's dialer with the number filled in. Needs no permission; the person presses call. */
fun dial(context: Context, phone: String) {
    if (phone.isBlank()) return
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone)))) }
}

/** Opens the address in Google Maps or any maps app. */
fun openMap(context: Context, address: String) {
    if (address.isBlank()) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(address)))) }
}

/** Big, labelled Call and Directions buttons. */
@Composable
fun ContactActions(phone: String, address: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (phone.isBlank() && address.isBlank()) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (phone.isNotBlank()) {
            OutlinedButton(
                onClick = { dial(context, phone) },
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, tint = Day.colors.accent)
                Text("  Call", color = Day.colors.ink, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (address.isNotBlank()) {
            OutlinedButton(
                onClick = { openMap(context, address) },
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Place, contentDescription = null, tint = Day.colors.accent)
                Text("  Directions", color = Day.colors.ink, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun CareField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, capitalization = capitalization),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Day.colors.card,
            unfocusedContainerColor = Day.colors.card,
            focusedBorderColor = Day.colors.accent,
            unfocusedBorderColor = Day.colors.line,
        ),
        modifier = modifier,
    )
}

/** A tappable row that shows the chosen doctor or pharmacy, or "None". */
@Composable
fun ContactChooserRow(kind: ContactKind, title: String, selected: Contact?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Day.colors.card)
            .border(1.5.dp, Day.colors.line, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Day.colors.accentSoft), contentAlignment = Alignment.Center) {
            Icon(kind.icon(), contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = Day.colors.muted)
            Text(selected?.name ?: "Not set", style = MaterialTheme.typography.titleSmall, color = Day.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (selected == null) "Choose" else "Change", style = MaterialTheme.typography.labelMedium, color = Day.colors.accent)
    }
}

/**
 * Pick a saved doctor or pharmacy, or add a new one right here without leaving the form.
 * [onAdd] saves the new contact and returns its id.
 */
@Composable
fun ContactPickerDialog(
    kind: ContactKind,
    contacts: List<Contact>,
    selectedId: Long?,
    onPick: (Long?) -> Unit,
    onAdd: (Contact) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = contacts.filter { it.kind == kind }
    var adding by remember { mutableStateOf(options.isEmpty()) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    val noun = kind.label().lowercase()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (adding) "Add a $noun" else "Choose a $noun") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (adding) {
                    CareField(if (kind == ContactKind.DOCTOR) "Doctor's name" else "Pharmacy name", name, { name = it }, capitalization = KeyboardCapitalization.Words)
                    CareField("Phone number", phone, { phone = it }, keyboard = KeyboardType.Phone)
                    CareField("Address (optional)", address, { address = it }, capitalization = KeyboardCapitalization.Words)
                } else {
                    options.forEach { c ->
                        PickRow(c.name, c.phone, c.id == selectedId) { onPick(c.id) }
                    }
                    PickRow("None", "", selectedId == null) { onPick(null) }
                    TextButton(onClick = { adding = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Day.colors.accent)
                        Text(" Add a new $noun", color = Day.colors.accent, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        confirmButton = {
            if (adding) {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = { onAdd(Contact(kind = kind, name = name.trim(), phone = phone.trim(), address = address.trim())) },
                ) { Text("Save") }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (adding && options.isNotEmpty()) adding = false else onDismiss() }) {
                Text(if (adding && options.isNotEmpty()) "Back" else "Cancel")
            }
        },
    )
}

@Composable
private fun PickRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Day.colors.accentSoft else Day.colors.card)
            .border(if (selected) 2.dp else 1.dp, if (selected) Day.colors.accent else Day.colors.line, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Day.colors.ink)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
        }
    }
}
