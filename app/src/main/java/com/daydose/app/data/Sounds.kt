package com.daydose.app.data

import android.content.Context
import android.net.Uri
import com.daydose.app.R

/** A reminder sound that ships with the app. */
data class BuiltInSound(val id: String, val name: String, val description: String, val resId: Int) {
    fun uri(context: Context): Uri = Uri.parse("android.resource://${context.packageName}/$resId")
}

object Sounds {
    /** The four very different sounds offered during setup. */
    val featured = listOf(
        BuiltInSound("rooster", "Rooster wake-up", "A cartoon horn crows cock-a-doodle-doo", R.raw.sound_rooster),
        BuiltInSound("voice", "Daydose says it", "My voice: \"It's pill time\"", R.raw.sound_voice),
        BuiltInSound("ocean", "Ocean waves", "Calm marimba over gentle waves", R.raw.sound_ocean),
        BuiltInSound("alarm_clock", "Classic alarm clock", "Old-school ringing bell", R.raw.sound_alarm_clock),
    )

    /** The full list, also offered in Settings. */
    val all = featured + listOf(
        BuiltInSound("birds", "Morning birds", "Bright birdsong", R.raw.sound_birds),
        BuiltInSound("guitar", "Acoustic guitar", "A warm little riff", R.raw.sound_guitar),
        BuiltInSound("rain", "Rain and chimes", "Soft rain with gentle bells", R.raw.sound_rain),
        BuiltInSound("retro", "Retro game", "A level-up jingle", R.raw.sound_retro),
        BuiltInSound("chimes", "Wind chimes", "Light and peaceful", R.raw.sound_chimes),
        BuiltInSound("beep", "Steady beep", "Loudest, easy to hear", R.raw.sound_beep),
    )

    /** The built-in sound a stored sound address points at, if any. */
    fun find(context: Context, uri: String?): BuiltInSound? = all.firstOrNull { it.uri(context).toString() == uri }

    /** Picks [sound] as the reminder sound and rebuilds the notification channels to use it. */
    fun choose(context: Context, settings: SettingsStore, sound: BuiltInSound) {
        settings.update { it.copy(soundUri = sound.uri(context).toString(), soundName = sound.name) }
        com.daydose.app.reminders.Notifications.createChannels(context)
    }
}
