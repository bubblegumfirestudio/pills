package com.daydose.app.util

import android.content.Context
import android.content.Intent
import com.daydose.app.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow

/** Lets a notification open a specific screen inside the app. */
object DeepLink {
    const val EXTRA = "open"
    const val CARE = "care"
    const val BP_TIMER = "bp_timer"

    /** The screen a notification asked for, consumed once by the app's navigation. */
    val pending = MutableStateFlow<String?>(null)

    /** Set when the Health screen should open its rest timer straight away. */
    val startBpTimer = MutableStateFlow(false)

    fun intent(context: Context, target: String): Intent =
        Intent(context, MainActivity::class.java)
            .putExtra(EXTRA, target)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun handle(intent: Intent?) {
        val target = intent?.getStringExtra(EXTRA) ?: return
        intent.removeExtra(EXTRA)
        if (target == BP_TIMER) startBpTimer.value = true
        pending.value = target
    }
}
