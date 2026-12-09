package com.daydose.app.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.daydose.app.BuildConfig
import com.daydose.app.data.SettingsStore
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

/**
 * Full-screen (interstitial) ads, kept away from anything urgent. There are two ways one becomes due:
 *
 * - A report was handed to another app (shared or saved). The ad shows once the person is back in
 *   Daydose, never on top of the share sheet or the app they shared to.
 * - Every [ALARMS_PER_AD] dose alarms make one ad eligible. It waits for a natural break in normal
 *   use (arriving on Meds, History or Doctors & appointments) and is never part of the alarm flow.
 *
 * Never when the app has just opened, never within [ALARM_QUIET_MS] of an alarm, never when ads
 * were removed or consent isn't given. Ads are muted app-wide, so these never make sound.
 */
class FullScreenAds(private val context: Context, private val settings: SettingsStore, private val ads: AdsManager) {
    companion object {
        const val ALARMS_PER_AD = 10
        /** Quiet time after a dose alarm rang or its screen was open. */
        const val ALARM_QUIET_MS = 2 * 60_000L
        /** Never two full-screen ads back to back. */
        const val MIN_GAP_MS = 60_000L
        /** The app must have been open this long before an alarm-earned ad can show. */
        const val SETTLE_MS = 30_000L
        /** How long to wait for an ad to load once the person is back from sharing. */
        const val RETURN_WAIT_MS = 5_000L
        /** Google says a loaded interstitial is good for an hour. */
        private const val MAX_AGE_MS = 55 * 60_000L
        private const val TAG = "DaydoseAds"
    }

    private val prefs = context.getSharedPreferences("fullscreen_ads", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private var ad: InterstitialAd? = null
    private var loadedAt = 0L
    private var loading = false
    private val waiting = mutableListOf<() -> Unit>()
    private var showing = false
    private var foregroundSince = 0L
    @Volatile private var exportDone = false

    private fun now() = System.currentTimeMillis()

    /** Dose alarms counted toward the next eligible ad. */
    val alarmCount: Int get() = prefs.getInt("alarm_count", 0)
    /** Ten alarms have rung since the last ad, so one may show at the next natural break. */
    val alarmAdEligible: Boolean get() = prefs.getBoolean("alarm_ad", false)

    /** A dose reminder rang (not a snooze or follow-up). */
    @Synchronized
    fun onDoseAlarm() {
        val n = alarmCount + 1
        val edit = prefs.edit().putLong("last_alarm", now())
        if (n >= ALARMS_PER_AD) edit.putInt("alarm_count", 0).putBoolean("alarm_ad", true) else edit.putInt("alarm_count", n)
        edit.apply()
    }

    /** The full-screen alarm is open. Keeps ads away for a while after it closes. */
    fun onAlarmScreen() {
        prefs.edit().putLong("last_alarm", now()).apply()
    }

    /** The person picked an app in the share sheet for a report. */
    fun onReportExported() {
        exportDone = true
        preload()
    }

    fun onAppForeground() {
        foregroundSince = now()
    }

    /** Daydose's main screen is back in front, for example after sharing a report. */
    fun onAppResumed(activity: Activity) {
        if (exportDone) {
            exportDone = false
            show(activity, "after report export", waitMs = RETURN_WAIT_MS)
        } else if (alarmAdEligible) {
            preload()
        }
    }

    /** The person arrived on a non-urgent screen in normal use. */
    fun onNaturalBreak(activity: Activity) {
        if (!alarmAdEligible) return
        if (now() - foregroundSince < SETTLE_MS) { preload(); return }
        show(activity, "after $ALARMS_PER_AD alarms", waitMs = 0)
    }

    private fun allowed() = ads.ready.value && !settings.current.adsRemoved

    private fun quiet(): Boolean {
        val t = now()
        return t - prefs.getLong("last_alarm", 0) > ALARM_QUIET_MS && t - prefs.getLong("last_shown", 0) > MIN_GAP_MS
    }

    private fun fresh(): InterstitialAd? = ad?.takeIf { now() - loadedAt < MAX_AGE_MS }

    fun preload() {
        main.post { load(null) }
    }

    private fun load(then: (() -> Unit)?) {
        if (!allowed()) return
        if (fresh() != null) { then?.invoke(); return }
        then?.let { waiting += it }
        if (loading) return
        loading = true
        InterstitialAd.load(context, BuildConfig.ADMOB_INTERSTITIAL_ID, AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(loaded: InterstitialAd) {
                Log.i(TAG, "interstitial loaded")
                ad = loaded; loadedAt = now(); loading = false
                val run = waiting.toList(); waiting.clear()
                run.forEach { it() }
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                Log.i(TAG, "interstitial failed: ${error.code} ${error.message}")
                loading = false; waiting.clear()
            }
        })
    }

    private fun resumed(activity: Activity) =
        !activity.isFinishing && (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) != false

    private fun show(activity: Activity, reason: String, waitMs: Long) {
        main.post {
            if (!allowed() || showing || !quiet()) return@post
            val ready = fresh()
            when {
                ready != null -> present(activity, ready, reason)
                waitMs > 0 -> {
                    val asked = now()
                    load { if (now() - asked <= waitMs && resumed(activity) && quiet() && !showing) fresh()?.let { present(activity, it, reason) } }
                }
                else -> load(null)
            }
        }
    }

    private fun present(activity: Activity, shown: InterstitialAd, reason: String) {
        ad = null
        showing = true
        shown.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                Log.i(TAG, "interstitial shown ($reason)")
                // One ad covers both reasons, so an export ad also uses up an alarm-earned one.
                prefs.edit().putLong("last_shown", now()).putBoolean("alarm_ad", false).apply()
            }

            override fun onAdDismissedFullScreenContent() { showing = false }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                Log.i(TAG, "interstitial didn't show: ${error.code} ${error.message}")
                showing = false
            }
        }
        shown.show(activity)
    }
}
