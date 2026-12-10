package com.daydose.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The in-app privacy policy (assets/privacy.md) must match PRIVACY.md, the published policy. */
class PrivacyCopyTest {
    @Test fun inAppPolicyMatchesPublishedPolicy() {
        val published = listOf(File("../PRIVACY.md"), File("PRIVACY.md")).first { it.exists() }.readText()
        val inApp = File("src/main/assets/privacy.md").readText()
        assertEquals("Copy PRIVACY.md to app/src/main/assets/privacy.md", published, inApp)
    }
}
