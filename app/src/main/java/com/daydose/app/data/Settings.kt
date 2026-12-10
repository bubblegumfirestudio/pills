package com.daydose.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How a dose reminder gets your attention. */
enum class AlertStyle(val label: String, val description: String) {
    FULL_SCREEN("Alarm", "Full-screen alarm with sound, even on the lock screen"),
    NOTIFICATION("Notification", "Pop-up notification with sound"),
    SILENT("Silent", "Quiet notification, no sound or pop-up"),
}

/** What the full-screen alarm looks like. */
enum class AlarmWallpaper(val label: String, val description: String) {
    PLAYFUL("Playful", "Bright colors with Daydose cheering you on."),
    WAITING("Waiting on you", "Daydose leans on the wall and taps his foot until you take it."),
    PHOTO("Your photo", "A simple, clear alarm with the photo of your medicine."),
    SUNRISE("Immersive", "A full-screen sunrise with drifting clouds and soft motion."),
}

data class AppSettings(
    val defaultAlertStyle: AlertStyle = AlertStyle.FULL_SCREEN,
    val snoozeMinutes: Int = 10,
    val followUpEnabled: Boolean = true,
    val followUpMinutes: Int = 30,
    val ringUntilAnswered: Boolean = true,
    val ringInDnd: Boolean = true,
    /** null means the phone's default alarm sound. */
    val soundUri: String? = null,
    val soundName: String = "Default alarm",
    val adsRemoved: Boolean = false,
    val reminderCheckSeen: Boolean = false,
    /** Bigger text and a simpler layout for people who find phones hard to use. */
    val easyMode: Boolean = false,
    /** The first-use tutorial (welcome tour, then a walkthrough of Today) was finished or skipped. */
    val onboardingDone: Boolean = false,
    /** Ids of the one-time help tips that were dismissed. */
    val tipsSeen: Set<String> = emptySet(),
    val bpRemindersOn: Boolean = false,
    /** Minutes after midnight for blood pressure reminders. */
    val bpTimes: List<Int> = listOf(480, 1200),
    /** Alarm screen background. People who had the app before the new setup keep the photo look. */
    val wallpaper: AlarmWallpaper = AlarmWallpaper.PHOTO,
    /** A MascotMood name, or SURPRISE for a different mood each day. */
    val mascotMood: String = "HAPPY",
)

/** Small synchronous settings store. SharedPreferences is enough for a handful of values. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    val current: AppSettings get() = _state.value

    /** Bumped whenever the sound changes, because a notification channel's sound is fixed once created. */
    val channelVersion: Int get() = prefs.getInt("channel_version", 1)

    private fun load() = AppSettings(
        defaultAlertStyle = runCatching { AlertStyle.valueOf(prefs.getString("alert_style", null) ?: "") }.getOrDefault(AlertStyle.FULL_SCREEN),
        snoozeMinutes = prefs.getInt("snooze", 10),
        followUpEnabled = prefs.getBoolean("follow_up", true),
        followUpMinutes = prefs.getInt("follow_up_minutes", 30),
        ringUntilAnswered = prefs.getBoolean("ring_until_answered", true),
        ringInDnd = prefs.getBoolean("ring_in_dnd", true),
        soundUri = prefs.getString("sound_uri", null),
        soundName = prefs.getString("sound_name", null) ?: "Default alarm",
        adsRemoved = prefs.getBoolean("ads_removed", false),
        reminderCheckSeen = prefs.getBoolean("reminder_check_seen", false),
        easyMode = prefs.getBoolean("easy_mode", false),
        // A new key, so people who saw the old tour before the walkthroughs existed get the new tutorial once.
        onboardingDone = prefs.getBoolean("onboarding_v2", false),
        tipsSeen = prefs.getStringSet("tips_seen", null)?.toSet() ?: emptySet(),
        bpRemindersOn = prefs.getBoolean("bp_reminders", false),
        bpTimes = (prefs.getString("bp_times", null) ?: "480,1200")
            .split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 0 until 1440 }.distinct().sorted(),
        wallpaper = runCatching { AlarmWallpaper.valueOf(prefs.getString("wallpaper", null) ?: "") }.getOrDefault(AlarmWallpaper.PHOTO),
        mascotMood = prefs.getString("mascot_mood", null) ?: "HAPPY",
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val old = _state.value
        val new = transform(old)
        prefs.edit()
            .putString("alert_style", new.defaultAlertStyle.name)
            .putInt("snooze", new.snoozeMinutes)
            .putBoolean("follow_up", new.followUpEnabled)
            .putInt("follow_up_minutes", new.followUpMinutes)
            .putBoolean("ring_until_answered", new.ringUntilAnswered)
            .putBoolean("ring_in_dnd", new.ringInDnd)
            .putString("sound_uri", new.soundUri)
            .putString("sound_name", new.soundName)
            .putBoolean("ads_removed", new.adsRemoved)
            .putBoolean("reminder_check_seen", new.reminderCheckSeen)
            .putBoolean("easy_mode", new.easyMode)
            .putBoolean("onboarding_v2", new.onboardingDone)
            .putStringSet("tips_seen", new.tipsSeen)
            .putBoolean("bp_reminders", new.bpRemindersOn)
            .putString("bp_times", new.bpTimes.joinToString(","))
            .putString("wallpaper", new.wallpaper.name)
            .putString("mascot_mood", new.mascotMood)
            .apply {
                if (old.soundUri != new.soundUri) putInt("channel_version", channelVersion + 1)
            }
            .apply()
        _state.value = new
    }

    fun soundUriOrNull(): Uri? = current.soundUri?.let(Uri::parse)
}
