package com.aadil.novaupdater.community

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** A refresh updates the same login. A replacement, even for the same user, ends the old request. */
class LoginRequestTest {
    private val sessions = SessionRefresh {}
    private val first = Supa.Session("first", "a", 100L, "fixture", null, false)
    private val renewed = first.copy(accessToken = "renewed", refreshToken = "b", expiresAt = 500L)
    private val next = first.copy(userId = "another")
    private var calls = 0

    @Test fun intentionalGuestReadNeedsNoSession() = runBlocking {
        val result = requestForLogin(sessions.loginCheck(), { null }) { bearer ->
            assertNull(bearer)
            "public"
        }
        assertEquals("public", result)
    }

    @Test fun queuedGuestReadCannotAdoptASubsequentLogin() = runBlocking {
        val current = sessions.loginCheck()
        sessions.replace(first)
        val error = runCatching {
            requestForLogin(current, { error("authorization attempted") }) { calls++ }
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(0, calls)
    }

    @Test fun refreshOfSameLoginCanProceed() = runBlocking {
        sessions.restore(first)
        val result = requestForLogin(sessions.loginCheck(), {
            sessions.token({ 100L }) { renewed }
        }) { bearer -> calls++; bearer }
        assertEquals(renewed.accessToken, result)
        assertTrue(sessions.current === renewed)
        assertEquals(1, calls)
    }

    @Test fun staleRequestStopsBeforeSendOnSignOutOrReplacement() = runBlocking {
        for (replacement in listOf(null, first, next)) {
            sessions.restore(first)
            val error = runCatching {
                requestForLogin(sessions.loginCheck(), {
                    sessions.replace(replacement)
                    first.accessToken
                }) { calls++ }
            }.exceptionOrNull()
            assertTrue(error is IOException)
            assertSame(replacement, sessions.current)
        }
        assertEquals(0, calls)
    }

    @Test fun oldResultIsDiscardedWithoutRetryingUnderTheNewAccount() = runBlocking {
        for (replacement in listOf(null, first, next)) {
            sessions.restore(first)
            val response = runCatching {
                requestForLogin(sessions.loginCheck(), { first.accessToken }) {
                    calls++
                    sessions.replace(replacement)
                    "private response"
                }
            }
            assertTrue(response.exceptionOrNull() is IOException)
            assertNull(response.getOrNull())
            assertSame(replacement, sessions.current)
        }
        assertEquals(3, calls)
    }

    @Test fun denialIsPropagatedOnceAndLoginIsRetained() = runBlocking {
        sessions.restore(first)
        val denied = Supa.ApiError(403, "denied", "42501")
        val result = runCatching {
            requestForLogin<Unit>(sessions.loginCheck(), { first.accessToken }) { calls++; throw denied }
        }
        assertSame(denied, result.exceptionOrNull())
        assertSame(first, sessions.current)
        assertEquals(1, calls)
    }
}
