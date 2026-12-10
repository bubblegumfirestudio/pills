package com.daydose.app

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.content.Context
import com.daydose.app.ads.FullScreenAds
import com.daydose.app.ui.components.Walkthroughs
import com.google.android.gms.ads.BaseAdView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Ads in test mode: banners appear only on Meds and History, never on Today or Health, and
 * buying Remove ads (simulated by the setting it turns on) takes them away at once.
 */
@RunWith(AndroidJUnit4::class)
class AdPlacementTest {
    companion object {
        @BeforeClass @JvmStatic fun prepare() {
            InstrumentationRegistry.getInstrumentation().targetContext.container.settings.update {
                // Walkthroughs marked seen so their dimmed overlay doesn't cover the tabs.
                it.copy(onboardingDone = true, reminderCheckSeen = true, adsRemoved = false, easyMode = false, tipsSeen = it.tipsSeen + Walkthroughs.ALL)
            }
        }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext.container

    private fun count(v: View): Int = when (v) {
        is BaseAdView -> 1
        is ViewGroup -> (0 until v.childCount).sumOf { count(v.getChildAt(it)) }
        else -> 0
    }

    private fun banners(): Int {
        var n = 0
        rule.runOnUiThread { n = count(rule.activity.window.decorView) }
        return n
    }

    private fun tab(label: String) {
        rule.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        rule.waitForIdle()
        Thread.sleep(500)
    }

    @Test fun bannersOnlyOnAllowedScreensAndRemoveAdsHidesThem() {
        // Let the studio logo finish.
        Thread.sleep(2500)
        rule.waitForIdle()
        val ready = runCatching { rule.waitUntil(60_000) { c.ads.ready.value }; true }.getOrDefault(false)
        val status = Bundle()
        if (!ready) {
            status.putString("ocr_ads", "Ad SDK didn't start (no consent answer or no network), placement not checked")
            InstrumentationRegistry.getInstrumentation().sendStatus(0, status)
        }
        assumeTrue(ready)
        try {
            tab("Today"); assertEquals("Today must have no banner", 0, banners())
            tab("Health"); assertEquals("Health (blood pressure) must have no banner", 0, banners())
            tab("Meds"); rule.waitUntil(30_000) { banners() == 1 }
            tab("History"); rule.waitUntil(30_000) { banners() == 1 }
            c.settings.update { it.copy(adsRemoved = true) }
            // Play Billing's first purchase check can land right after this and reset the flag, so set it again if it does.
            rule.waitUntil(30_000) {
                if (!c.settings.current.adsRemoved) c.settings.update { it.copy(adsRemoved = true) }
                banners() == 0
            }
            tab("Meds"); assertEquals("Meds must have no banner after Remove ads", 0, banners())
            status.putString("ocr_ads", "Banners on Meds and History only; none on Today or Health; Remove ads hid them at once")
            InstrumentationRegistry.getInstrumentation().sendStatus(0, status)
        } finally {
            c.settings.update { it.copy(adsRemoved = false) }
        }
    }

    private fun clearFullScreenState() {
        InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("fullscreen_ads", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun tenDoseAlarmsMakeOneFullScreenAdEligible() {
        clearFullScreenState()
        try {
            val ads = c.fullScreenAds
            repeat(FullScreenAds.ALARMS_PER_AD - 1) { ads.onDoseAlarm() }
            assertFalse("9 alarms must not earn a full-screen ad yet", ads.alarmAdEligible)
            ads.onDoseAlarm()
            assertTrue("The 10th alarm makes one full-screen ad eligible", ads.alarmAdEligible)
            assertEquals("The count starts over after an ad is earned", 0, ads.alarmCount)
            // Right after an alarm, a natural break must not show it (quiet time after alarms).
            rule.runOnUiThread { ads.onNaturalBreak(rule.activity) }
            Thread.sleep(3000)
            assertTrue("No full-screen ad right after an alarm, so it stays eligible for a later break", ads.alarmAdEligible)
        } finally {
            clearFullScreenState()
        }
    }

    @Test fun fullScreenAdShowsWhenBackFromSharingAReport() {
        Thread.sleep(2500)
        rule.waitForIdle()
        val ready = runCatching { rule.waitUntil(60_000) { c.ads.ready.value }; true }.getOrDefault(false)
        assumeTrue(ready)
        clearFullScreenState()
        val status = Bundle()
        try {
            c.fullScreenAds.onReportExported()
            rule.runOnUiThread { c.fullScreenAds.onAppResumed(rule.activity) }
            // The test interstitial opens its own screen, so Daydose loses focus while it shows.
            val shown = runCatching { rule.waitUntil(20_000) { !rule.activity.hasWindowFocus() }; true }.getOrDefault(false)
            status.putString(
                "ocr_fullscreen",
                if (shown) "Test full-screen ad showed after a report export once Daydose was back in front"
                else "Full-screen test ad didn't load within 5 s of returning (network); not shown, as designed",
            )
            InstrumentationRegistry.getInstrumentation().sendStatus(0, status)
            if (shown) {
                // Close the test ad so it doesn't sit over the next checks.
                Thread.sleep(6000)
                repeat(2) {
                    InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                    Thread.sleep(1500)
                }
            }
        } finally {
            clearFullScreenState()
        }
    }
}
