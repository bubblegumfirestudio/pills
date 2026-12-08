package com.daydose.app.ads

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.daydose.app.BuildConfig
import com.daydose.app.container
import com.daydose.app.data.SettingsStore
import android.util.Log
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ads follow strict rules: banners only, only on Meds, Health and History, never on the
 * Today screen or the alarm, no sound or video, nothing shown at app open.
 */
class AdsManager(private val context: Context, private val settings: SettingsStore) {
    private val started = AtomicBoolean(false)
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val consent: ConsentInformation = UserMessagingPlatform.getConsentInformation(context)

    /** Asks for consent where the law requires it (EU, UK and others), then starts the SDK. */
    fun gatherConsent(activity: Activity) {
        val params = ConsentRequestParameters.Builder().build()
        consent.requestConsentInfoUpdate(
            activity, params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { initIfAllowed() }
            },
            { initIfAllowed() },
        )
        initIfAllowed()
    }

    val privacyOptionsRequired: Boolean
        get() = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { initIfAllowed() }
    }

    private fun initIfAllowed() {
        if (!consent.canRequestAds()) return
        if (!started.compareAndSet(false, true)) return
        Thread {
            MobileAds.initialize(context) {}
            MobileAds.setAppMuted(true)
            _ready.value = true
        }.start()
    }
}

/** An anchored adaptive banner. Renders nothing when ads are off, removed, or not allowed. */
@Composable
fun AdBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ready by context.container.ads.ready.collectAsState()
    val settings by context.container.settings.state.collectAsState()
    if (!ready || settings.adsRemoved) return
    val width = LocalConfiguration.current.screenWidthDp
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { ctx ->
            AdView(ctx).apply {
                adUnitId = BuildConfig.ADMOB_BANNER_ID
                setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, width))
                // One log line per banner so release checks can confirm ads load (or why not).
                adListener = object : AdListener() {
                    override fun onAdLoaded() { Log.i("DaydoseAds", "banner loaded") }
                    override fun onAdFailedToLoad(error: LoadAdError) { Log.i("DaydoseAds", "banner failed: ${error.code} ${error.message}") }
                }
                loadAd(AdRequest.Builder().build())
            }
        },
        onRelease = { it.destroy() },
    )
}
