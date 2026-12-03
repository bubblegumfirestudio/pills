package com.daydose.app.reminders

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.daydose.app.container
import com.daydose.app.data.AlertStyle

/** One thing that can stop reminders from arriving, with a one-tap fix where Android allows it. */
data class HealthItem(
    val key: String,
    val title: String,
    val okText: String,
    val problemText: String,
    val ok: Boolean,
    /** Opens the screen that fixes it; null when the fix is a runtime permission request handled by the UI. */
    val fix: Intent?,
    val critical: Boolean,
)

object ReminderHealth {

    fun check(context: Context): List<HealthItem> {
        val pkg = context.packageName
        val items = mutableListOf<HealthItem>()

        items += HealthItem(
            key = "notifications",
            title = "Notifications",
            okText = "Allowed",
            problemText = "Turned off. Daydose can't remind you without them.",
            ok = Notifications.canPost(context),
            fix = if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) null
            else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
            critical = true,
        )

        val style = context.container.settings.current.defaultAlertStyle
        val channel = Notifications.channelFor(context, style)
        val channelOk = channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        items += HealthItem(
            key = "channel",
            title = "Dose reminder category",
            okText = "On",
            problemText = "The \"${channel?.name ?: "Dose"}\" category is turned off in Android settings.",
            ok = channelOk,
            fix = channel?.let {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, it.id)
            },
            critical = true,
        )

        items += HealthItem(
            key = "exact",
            title = "Alarms & reminders",
            okText = "Allowed, so reminders arrive on the minute",
            problemText = "Not allowed. Reminders may arrive up to several minutes late.",
            ok = context.container.scheduler.canScheduleExact(),
            fix = if (Build.VERSION.SDK_INT >= 31) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg")) else null,
            critical = true,
        )

        if (Build.VERSION.SDK_INT >= 34) {
            items += HealthItem(
                key = "fullscreen",
                title = "Full-screen alarms",
                okText = "Allowed, so alarms show over the lock screen",
                problemText = "Not allowed. Alarms show as a normal notification instead of filling the screen.",
                ok = Notifications.canFullScreen(context),
                fix = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$pkg")),
                critical = style == AlertStyle.FULL_SCREEN,
            )
        }

        val pm = context.getSystemService(PowerManager::class.java)
        val unrestricted = pm.isIgnoringBatteryOptimizations(pkg)
        items += HealthItem(
            key = "battery",
            title = "Battery optimization",
            okText = "Unrestricted, so Android won't put Daydose to sleep",
            problemText = "Optimized. Some phones delay or block reminders to save battery.",
            ok = unrestricted,
            fix = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
            critical = false,
        )
        return items
    }

    fun problemCount(context: Context): Int = check(context).count { !it.ok }

    /** Extra steps for phone makers known to kill background apps, from dontkillmyapp.com. */
    fun makerTip(): Pair<String, String>? {
        val maker = Build.MANUFACTURER.lowercase()
        return when {
            "samsung" in maker -> "Samsung" to "Open Settings > Battery > Background usage limits > Never auto sleeping apps, and add Daydose. Also make sure Daydose isn't in Sleeping apps or Deep sleeping apps."
            maker in setOf("xiaomi", "redmi", "poco") -> "Xiaomi" to "Open Settings > Apps > Manage apps > Daydose. Turn on Autostart, and set Battery saver to No restrictions."
            maker in setOf("oneplus", "oppo", "realme") -> "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }}" to "Open Settings > Battery > Daydose (or App battery management) and choose Allow background activity or Don't optimize. Also lock Daydose in the recent apps screen."
            maker in setOf("huawei", "honor") -> "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }}" to "Open Settings > Battery > App launch, find Daydose, switch to Manage manually and turn on all three options."
            "vivo" in maker -> "Vivo" to "Open Settings > Battery > Background power consumption management and allow Daydose to run in the background."
            "motorola" in maker -> null
            "google" in maker -> null
            else -> null
        }
    }

    fun makerInfoUrl(): String = "https://dontkillmyapp.com/" + Build.MANUFACTURER.lowercase().let {
        when (it) { "redmi", "poco" -> "xiaomi"; else -> it }
    }
}
