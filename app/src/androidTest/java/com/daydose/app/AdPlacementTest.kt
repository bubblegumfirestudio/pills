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
import com.google.android.gms.ads.BaseAdView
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
                it.copy(onboardingDone = true, reminderCheckSeen = true, adsRemoved = false, easyMode = false)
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
            tab("Meds"); rule.waitUntil(10_000) { banners() == 1 }
            tab("History"); rule.waitUntil(10_000) { banners() == 1 }
            c.settings.update { it.copy(adsRemoved = true) }
            rule.waitUntil(10_000) { banners() == 0 }
            tab("Meds"); assertEquals("Meds must have no banner after Remove ads", 0, banners())
            status.putString("ocr_ads", "Banners on Meds and History only; none on Today or Health; Remove ads hid them at once")
            InstrumentationRegistry.getInstrumentation().sendStatus(0, status)
        } finally {
            c.settings.update { it.copy(adsRemoved = false) }
        }
    }
}
