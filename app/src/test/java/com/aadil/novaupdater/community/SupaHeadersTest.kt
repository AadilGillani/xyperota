package com.aadil.novaupdater.community

import com.aadil.novaupdater.ui.Tab
import com.aadil.novaupdater.ui.visibleTabs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL
import java.net.URLConnection

class SupaHeadersTest {
    private val projectKey = "sb_publishable_test"
    private val legacyKey = "eyJtest.anon.signature"

    private fun headers(key: String, token: String? = null): URLConnection {
        val connection = object : URLConnection(URL("https://example.invalid/")) {
            override fun connect() = error("Header tests must stay offline")
        }
        connection.setCommunityAuthHeaders(key, token)
        assertEquals(key, connection.getRequestProperty("apikey"))
        return connection
    }

    @Test fun signedOutAndAuthRequestsOmitPublishableBearer() {
        for (token in listOf(null, "", "  ", projectKey)) {
            assertNull(headers(projectKey, token).getRequestProperty("Authorization"))
        }
    }

    @Test fun aUserSessionTakesPrecedenceOverEitherKeyType() {
        for (key in listOf(projectKey, legacyKey)) {
            assertEquals("Bearer user-session", headers(key, "user-session").getRequestProperty("Authorization"))
        }
    }

    @Test fun legacyAnonJwtStillWorksWithoutASession() {
        assertEquals("Bearer $legacyKey", headers(legacyKey).getRequestProperty("Authorization"))
    }

    @Test fun signedOutNavigationPreservesCoreTabsAndDoesNotRequireAMembership() {
        assertNull(Supa.session)
        val tabs = visibleTabs()
        assertTrue(tabs.containsAll(listOf(Tab.HOME, Tab.SYSTEM, Tab.ALL, Tab.TOOLS, Tab.SETTINGS)))
        assertEquals(Supa.configured, Tab.COMMUNITY in tabs)
        assertTrue(runBlocking { CommunityRepo.memberships().isEmpty() })
    }
}
