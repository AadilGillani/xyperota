package com.aadil.novaupdater.community

import com.aadil.novaupdater.BuildConfig
import com.aadil.novaupdater.ui.Tab
import com.aadil.novaupdater.ui.visibleTabs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline acceptance criteria for upgrades from the Communities-enabled 0.9.2 build.
 * Run on the QA branch for each edition. No connection or sign-in is attempted.
 */
class CommunityUpgradeTest {
    @Test fun editionKeepsItsPackageAndInstallPolicy() {
        val full = when (BuildConfig.FLAVOR) {
            "full" -> true
            "play" -> false
            else -> error("Unexpected edition")
        }
        val appId = if (full) "com.aadil.turboenhancer.full" else "com.aadil.turboenhancer"
        if (BuildConfig.DEBUG_SANDBOX) {
            assertTrue("Sandbox must be debuggable", BuildConfig.DEBUG)
            assertEquals("$appId.debug", BuildConfig.APPLICATION_ID)
            assertTrue(BuildConfig.VERSION_NAME.endsWith("-debug"))
        } else {
            assertEquals(appId, BuildConfig.APPLICATION_ID)
        }
        assertEquals(full, BuildConfig.INSTALL_ENABLED)
    }

    @Test fun signedOutUsersKeepTheCommunityTab() {
        assertNull(Supa.session)
        // Checking only that visibility matches configuration also passes if both disappear.
        assertTrue("Community configuration is missing", Supa.configured)
        assertTrue("Community tab missing for guests", Tab.COMMUNITY in visibleTabs())
    }

    @Test fun googleOptionRemainsConfigured() {
        assertTrue("Community Google configuration absent", BuildConfig.COMMUNITY_GOOGLE_CLIENT_ID.isNotBlank())
        if (BuildConfig.DEBUG_SANDBOX) {
            assertFalse("Sandbox Android OAuth package has not been registered", SignInOptions.google)
            assertFalse("Sandbox browser callback has not been allowlisted", SignInOptions.apple)
        } else {
            assertTrue("Production Google sign-in option is disabled", SignInOptions.google)
        }
    }

    @Test fun callbackFollowsActualInstalledPackage() {
        assertEquals("${BuildConfig.APPLICATION_ID}://auth", SignInOptions.redirect)
    }
}
