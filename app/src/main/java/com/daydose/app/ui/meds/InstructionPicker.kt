package com.daydose.app.ui.meds

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.daydose.app.ui.theme.Day

/** Common warnings printed on prescription labels, offered as tick boxes. */
object LabelInstructions {
    val common = listOf(
        "Take with food",
        "Take on an empty stomach",
        "May cause drowsiness",
        "Avoid alcohol",
        "Take with plenty of water",
    )

    /** Older short wording, kept readable after the change. */
    private val legacy = mapOf(
        "with food" to "Take with food",
        "empty stomach" to "Take on an empty stomach",
        "with water" to "Take with plenty of water",
    )

    /** Splits stored text into the ticked common items and any custom text. */
    fun parse(value: String): Pair<Set<String>, String> {
        val picked = linkedSetOf<String>()
        val custom = mutableListOf<String>()
        value.split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            val known = common.firstOrNull { it.equals(part, ignoreCase = true) } ?: legacy[part.lowercase()]
            if (known != null) picked += known else custom += part
        }
        return picked to custom.joinToString(", ")
    }

    fun join(picked: Set<String>, custom: String): String =
        (common.filter { it in picked } + custom.trim().takeIf { it.isNotEmpty() }).filterNotNull().joinToString(", ")
}

/** Tick boxes for common label instructions, plus a custom bubble the person can fill in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstructionPicker(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val (picked, custom) = remember(value) { LabelInstructions.parse(value) }
    var customOpen by remember { mutableStateOf(custom.isNotBlank()) }
    var customText by remember { mutableStateOf(custom) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LabelInstructions.common.forEach { item ->
                val on = item in picked
                TickBubble(item, on) {
                    onChange(LabelInstructions.join(if (on) picked - item else picked + item, customText))
                }
            }
            TickBubble("Custom", customOpen || customText.isNotBlank(), plus = true) {
                if (customOpen) {
                    customOpen = false; customText = ""
                    onChange(LabelInstructions.join(picked, ""))
                } else customOpen = true
            }
        }
        if (customOpen) {
            OutlinedTextField(
                value = customText,
                onValueChange = { customText = it; onChange(LabelInstructions.join(picked, it)) },
                label = { Text("Your own instruction") },
                placeholder = { Text("e.g. Keep in the fridge") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TickBubble(label: String, on: Boolean, plus: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (on) Day.colors.accent else Day.colors.card)
            .border(2.dp, if (on) Day.colors.accent else Day.colors.line, RoundedCornerShape(22.dp))
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(start = 10.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val icon = when { on -> Icons.Rounded.Check; plus -> Icons.Rounded.Add; else -> null }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (on) Color.White else Day.colors.accent, modifier = Modifier.size(18.dp))
        } else {
            androidx.compose.foundation.layout.Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).border(2.dp, Day.colors.muted, RoundedCornerShape(5.dp)))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else Day.colors.ink)
    }
}
