package com.daydose.app.util

import android.content.Context
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun is24h(context: Context): Boolean = DateFormat.is24HourFormat(context)

fun timeFormatter(context: Context): DateTimeFormatter =
    DateTimeFormatter.ofPattern(if (is24h(context)) "HH:mm" else "h:mm a", Locale.getDefault())

fun formatTime(context: Context, millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormatter(context))

fun formatMinutes(context: Context, minutesOfDay: Int): String =
    LocalTime.of(minutesOfDay / 60 % 24, minutesOfDay % 60).format(timeFormatter(context))

/** "Morning", "Midday", "Afternoon", "Evening" or "Night" for a time of day. */
fun slotName(minutesOfDay: Int): String = when (minutesOfDay) {
    in 240 until 660 -> "Morning"
    in 660 until 840 -> "Midday"
    in 840 until 1020 -> "Afternoon"
    in 1020 until 1260 -> "Evening"
    else -> "Night"
}

fun greeting(minutesOfDay: Int): String = when (minutesOfDay) {
    in 240 until 720 -> "Good morning"
    in 720 until 1020 -> "Good afternoon"
    else -> "Good evening"
}
