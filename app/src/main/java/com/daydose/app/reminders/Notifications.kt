package com.daydose.app.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.daydose.app.MainActivity
import com.daydose.app.R
import com.daydose.app.data.Medication
import com.daydose.app.util.formatTime

object Notifications {
    const val CHANNEL_DOSES = "doses"
    const val CHANNEL_REFILLS = "refills"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val doses = NotificationChannel(CHANNEL_DOSES, "Dose reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts when it's time to take a medication"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 250, 400, 250, 400)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            setBypassDnd(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        }
        val refills = NotificationChannel(CHANNEL_REFILLS, "Refill reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Lets you know when a medication is running low"
        }
        nm.createNotificationChannels(listOf(doses, refills))
    }

    fun idFor(scheduledAt: Long): Int = (scheduledAt / 60_000L).toInt()

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun showDose(context: Context, scheduledAt: Long, meds: List<Medication>, followUp: Boolean) {
        if (meds.isEmpty() || !canPost(context)) return
        val id = idFor(scheduledAt)
        val time = formatTime(context, scheduledAt)
        val title = if (followUp) "Reminder: $time meds not taken yet" else "Time for your $time meds"
        val text = meds.joinToString(", ") { it.displayName }

        val fullScreen = PendingIntent.getActivity(
            context, id,
            AlarmActivity.intent(context, scheduledAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_DOSES)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(meds.joinToString("\n") { "${it.displayName} · ${it.dose}" }))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setColor(0xFF0E6F68.toInt())
            .setWhen(scheduledAt)
            .setShowWhen(true)
            .setAutoCancel(false)
            .setOngoing(false)
            .setContentIntent(open)
            .setFullScreenIntent(fullScreen, true)
            .addAction(0, "Taken", ReminderActionReceiver.pending(context, ReminderActionReceiver.ACTION_TAKE, scheduledAt))
            .addAction(0, "Snooze ${ReminderScheduler.SNOOZE_MINUTES} min", ReminderActionReceiver.pending(context, ReminderActionReceiver.ACTION_SNOOZE, scheduledAt))
            .addAction(0, "Skip", ReminderActionReceiver.pending(context, ReminderActionReceiver.ACTION_SKIP, scheduledAt))

        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the post.
        }
    }

    fun showRefill(context: Context, med: Medication, daysLeft: Int) {
        if (!canPost(context)) return
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_REFILLS)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle("${med.name} is running low")
            .setContentText(if (daysLeft <= 0) "You're out. Time to refill." else "About $daysLeft days left. Time to order a refill.")
            .setColor(0xFF0E6F68.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(1_000_000_000 + med.id.toInt(), n)
        } catch (_: SecurityException) {}
    }

    fun cancelDose(context: Context, scheduledAt: Long) {
        NotificationManagerCompat.from(context).cancel(idFor(scheduledAt))
    }
}
