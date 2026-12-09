package com.daydose.app.reminders

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.daydose.app.MainActivity
import com.daydose.app.R
import com.daydose.app.container
import com.daydose.app.data.AlertStyle
import com.daydose.app.data.Appointment
import com.daydose.app.data.Contact
import com.daydose.app.data.Medication
import com.daydose.app.data.PhotoStore
import com.daydose.app.util.DeepLink
import com.daydose.app.util.formatTime

object Notifications {
    private const val CHANNEL_ALARM_PREFIX = "dose_alarm_v"
    private const val CHANNEL_SOUND_PREFIX = "dose_sound_v"
    const val CHANNEL_SILENT = "dose_silent"
    const val CHANNEL_REFILLS = "refills"
    const val CHANNEL_APPOINTMENTS = "appointments"
    const val CHANNEL_BP = "bp_reminders"
    const val TEST_ID = 42

    private fun alarmChannelId(context: Context) = CHANNEL_ALARM_PREFIX + context.container.settings.channelVersion
    private fun soundChannelId(context: Context) = CHANNEL_SOUND_PREFIX + context.container.settings.channelVersion

    /**
     * Creates the channels for the current sound choice and removes channels made for
     * earlier choices. Safe to call any time; Android ignores re-creating an existing channel.
     */
    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val sound: Uri? = context.container.settings.soundUriOrNull()
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val alarm = NotificationChannel(alarmChannelId(context), "Dose alarms", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Full-screen alarms for medications set to Alarm"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 300, 500, 300, 500)
            setSound(sound, alarmAttrs)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        val withSound = NotificationChannel(soundChannelId(context), "Dose notifications", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Pop-up reminders with sound for medications set to Notification"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 300, 200, 300)
            setSound(
                sound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        val silent = NotificationChannel(CHANNEL_SILENT, "Quiet dose reminders", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Reminders without sound for medications set to Silent"
            setSound(null, null)
            enableVibration(false)
        }
        val refills = NotificationChannel(CHANNEL_REFILLS, "Refill reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Lets you know when a medication is running low"
        }
        val appointments = NotificationChannel(CHANNEL_APPOINTMENTS, "Appointment reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Reminders before a doctor's appointment"
        }
        val bp = NotificationChannel(CHANNEL_BP, "Blood pressure reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Reminders to check your blood pressure, if you turn them on"
        }
        nm.createNotificationChannels(listOf(alarm, withSound, silent, refills, appointments, bp))
        val keep = setOf(alarm.id, withSound.id, silent.id, refills.id, appointments.id, bp.id)
        nm.notificationChannels
            .filter { it.id !in keep && (it.id.startsWith(CHANNEL_ALARM_PREFIX) || it.id.startsWith(CHANNEL_SOUND_PREFIX) || it.id == "doses") }
            .forEach { nm.deleteNotificationChannel(it.id) }
    }

    /** The channel currently used for a style, for health checks. */
    fun channelFor(context: Context, style: AlertStyle): NotificationChannel? {
        val nm = context.getSystemService(NotificationManager::class.java)
        return nm.getNotificationChannel(
            when (style) {
                AlertStyle.FULL_SCREEN -> alarmChannelId(context)
                AlertStyle.NOTIFICATION -> soundChannelId(context)
                AlertStyle.SILENT -> CHANNEL_SILENT
            }
        )
    }

    fun idFor(scheduledAt: Long): Int = (scheduledAt / 60_000L).toInt()

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun canFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /** The loudest style among the meds due together wins. */
    fun styleFor(meds: List<Medication>): AlertStyle = when {
        meds.any { it.alertStyle == AlertStyle.FULL_SCREEN } -> AlertStyle.FULL_SCREEN
        meds.any { it.alertStyle == AlertStyle.NOTIFICATION } -> AlertStyle.NOTIFICATION
        else -> AlertStyle.SILENT
    }

    fun showDose(context: Context, scheduledAt: Long, meds: List<Medication>, followUp: Boolean) {
        if (meds.isEmpty() || !canPost(context)) return
        createChannels(context)
        val id = idFor(scheduledAt)
        val time = formatTime(context, scheduledAt)
        val title = if (followUp) "Reminder: $time meds not taken yet" else "Time for your $time meds"
        val text = meds.joinToString(", ") { it.displayName }
        val big = meds.joinToString("\n") { listOf(it.displayName, it.dose).filter { s -> s.isNotBlank() }.joinToString(" · ") }
        val style = styleFor(meds)
        val snooze = context.container.settings.current.snoozeMinutes

        val builder = baseBuilder(context, style, title, text, big, scheduledAt)
            .addAction(0, "Taken", ReminderActionReceiver.pending(context, ReminderActionReceiver.ACTION_TAKE, scheduledAt))
            .addAction(0, "Snooze $snooze min", ReminderActionReceiver.pending(context, ReminderActionReceiver.ACTION_SNOOZE, scheduledAt))
            .addAction(0, "Skip", ReminderActionReceiver.pending(context, ReminderActionReceiver.ACTION_SKIP, scheduledAt))

        meds.firstOrNull { it.pillPhoto.isNotBlank() }?.let { med ->
            PhotoStore.loadThumb(context, med.pillPhoto, 256)?.let { builder.setLargeIcon(it) }
        }

        if (style == AlertStyle.FULL_SCREEN) {
            val fullScreen = PendingIntent.getActivity(
                context, id,
                AlarmActivity.intent(context, scheduledAt),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setFullScreenIntent(fullScreen, true)
        }
        post(context, id, builder.build(), style)
    }

    /** A sample reminder so people can hear and see exactly what a dose alert does. */
    fun showTest(context: Context, style: AlertStyle) {
        if (!canPost(context)) return
        createChannels(context)
        val builder = baseBuilder(
            context, style,
            "Test reminder",
            "This is how your ${style.label.lowercase()} reminders will look and sound.",
            "This is how your ${style.label.lowercase()} reminders will look and sound. Tap Taken to dismiss.",
            System.currentTimeMillis(),
        ).addAction(0, "Taken", ReminderActionReceiver.pendingDismiss(context, TEST_ID))
        if (style == AlertStyle.FULL_SCREEN) {
            val fullScreen = PendingIntent.getActivity(
                context, TEST_ID,
                AlarmActivity.testIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setFullScreenIntent(fullScreen, true)
        }
        post(context, TEST_ID, builder.build(), style)
    }

    private fun baseBuilder(
        context: Context,
        style: AlertStyle,
        title: String,
        text: String,
        big: String,
        whenMillis: Long,
    ): NotificationCompat.Builder {
        val settings = context.container.settings.current
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val channel = when (style) {
            AlertStyle.FULL_SCREEN -> alarmChannelId(context)
            AlertStyle.NOTIFICATION -> soundChannelId(context)
            AlertStyle.SILENT -> CHANNEL_SILENT
        }
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            // Alarm category lets the reminder through Do Not Disturb when alarms are allowed.
            .setCategory(if (settings.ringInDnd && style != AlertStyle.SILENT) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setPriority(if (style == AlertStyle.SILENT) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_MAX)
            .setColor(0xFF0E6F68.toInt())
            .setWhen(whenMillis)
            .setShowWhen(true)
            .setAutoCancel(false)
            .setContentIntent(open)
    }

    private fun post(context: Context, id: Int, n: Notification, style: AlertStyle) {
        if (style == AlertStyle.FULL_SCREEN && context.container.settings.current.ringUntilAnswered) {
            // Keeps the sound going until the person acts on it.
            n.flags = n.flags or Notification.FLAG_INSISTENT
        }
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the post.
        }
    }

    fun showRefill(context: Context, med: Medication, daysLeft: Int, pharmacy: Contact? = null) {
        if (!canPost(context)) return
        createChannels(context)
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val base = if (daysLeft <= 0) "You're out. Time to refill." else "About $daysLeft days left. Time to order a refill."
        val text = if (pharmacy != null) "$base Call ${pharmacy.name}." else base
        val builder = NotificationCompat.Builder(context, CHANNEL_REFILLS)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle("${med.name} is running low")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(0xFF0E6F68.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)
        if (pharmacy != null && pharmacy.phone.isNotBlank()) {
            val dial = PendingIntent.getActivity(
                context, 2_000_000 + med.id.toInt(),
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(pharmacy.phone))),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Call pharmacy", dial)
        }
        val n = builder.build()
        try {
            NotificationManagerCompat.from(context).notify(1_000_000_000 + med.id.toInt(), n)
        } catch (_: SecurityException) {}
    }

    fun showAppointment(context: Context, appt: Appointment, doctor: Contact?, kind: CareReminders.Kind) {
        if (!canPost(context)) return
        createChannels(context)
        val time = formatTime(context, appt.startsAt)
        val title = when (kind) {
            CareReminders.Kind.DAY_BEFORE -> "Tomorrow at $time: ${appt.title}"
            CareReminders.Kind.HOUR_BEFORE -> "In 1 hour: ${appt.title}"
            CareReminders.Kind.CUSTOM -> {
                val zone = java.time.ZoneId.systemDefault()
                val day = java.time.Instant.ofEpochMilli(appt.startsAt).atZone(zone).toLocalDate()
                val today = java.time.LocalDate.now(zone)
                val whenText = when (day) {
                    today -> "Today"
                    today.plusDays(1) -> "Tomorrow"
                    else -> day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d", java.util.Locale.getDefault()))
                }
                "$whenText at $time: ${appt.title}"
            }
        }
        val text = listOfNotNull(
            doctor?.name,
            appt.location.ifBlank { doctor?.address }?.takeIf { it.isNotBlank() },
            appt.note.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "Appointment at $time" }
        val open = PendingIntent.getActivity(
            context, 7,
            DeepLink.intent(context, DeepLink.CARE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_APPOINTMENTS)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setColor(0xFF0E6F68.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)
        val place = appt.location.ifBlank { doctor?.address ?: "" }
        if (place.isNotBlank()) {
            val map = PendingIntent.getActivity(
                context, 3_000_000 + appt.id.toInt(),
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Directions", map)
        }
        if (doctor != null && doctor.phone.isNotBlank()) {
            val dial = PendingIntent.getActivity(
                context, 4_000_000 + appt.id.toInt(),
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(doctor.phone))),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Call", dial)
        }
        try {
            NotificationManagerCompat.from(context).notify(1_500_000_000 + appt.id.toInt() * 3 + kind.ordinal, builder.build())
        } catch (_: SecurityException) {}
    }

    fun showBpReminder(context: Context) {
        if (!canPost(context)) return
        createChannels(context)
        val open = PendingIntent.getActivity(
            context, 8,
            DeepLink.intent(context, DeepLink.BP_TIMER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_BP)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle("Time to check your blood pressure")
            .setContentText("Tap to start a 5-minute rest timer first.")
            .setColor(0xFF0E6F68.toInt())
            .setContentIntent(open)
            .addAction(0, "Start rest timer", open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(1_400_000_000, n)
        } catch (_: SecurityException) {}
    }

    fun cancelDose(context: Context, scheduledAt: Long) {
        NotificationManagerCompat.from(context).cancel(idFor(scheduledAt))
    }

    fun cancel(context: Context, id: Int) {
        NotificationManagerCompat.from(context).cancel(id)
    }
}
