package com.aadil.novaupdater.community

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** No network, device, account, preferences or production credentials. */
class SupaRefreshTest {
    private val writes = mutableListOf<Supa.Session?>()
    private val manager = SessionRefresh { writes.add(it) }
    private val now = { 1000L }
    private val old = Supa.Session("old", "first", 990L, "test", null, false)
    private val renewed = old.copy(accessToken = "new", refreshToken = "next", expiresAt = 4000L)

    private suspend fun stopped(error: IOException) {
        var sent = false
        val result = runCatching {
            manager.token(now) { throw error }
            sent = true
        }
        assertSame(error, result.exceptionOrNull())
        assertFalse("No fallback guest request", sent)
    }

    @Test fun guestsStayGuestsAndFreshLoginsSkipRefresh() = runBlocking {
        assertNull(manager.token(now) { error("unexpected refresh") })
        manager.restore(renewed)
        assertEquals("new", manager.token(now) { error("unexpected refresh") })
        assertTrue(manager.signedIn.value)
        assertTrue(writes.isEmpty())
    }

    @Test fun temporaryOrUnclassifiedErrorsPreserveTheSavedLogin() = runBlocking {
        manager.restore(old)
        for (status in listOf(400, 401, 403, 408, 409, 422, 429, 500, 503, 504)) {
            stopped(Supa.ApiError(status, "session_expired"))
        }
        stopped(Supa.ApiError(429, "limited", "over_request_rate_limit"))
        stopped(Supa.ApiError(503, "temporary", "session_not_found"))
        stopped(IOException("offline"))
        assertSame(old, manager.current)
        assertTrue(manager.signedIn.value)
        assertTrue(writes.isEmpty())
    }

    @Test fun confirmedInvalidationOnlyClearsTheRejectedLogin() = runBlocking {
        for (reason in listOf("refresh_token_not_found", "refresh_token_already_used",
                "session_expired", "session_not_found")) {
            manager.restore(old)
            stopped(Supa.ApiError(400, "rejected", reason))
            assertNull(manager.current)
            assertFalse(manager.signedIn.value)
        }
        assertEquals(4, writes.size)
        assertTrue(writes.all { it == null })
    }

    @Test fun retryAfterThrottleRefreshesOnceWithTheSavedLogin() = runBlocking {
        manager.restore(old)
        stopped(Supa.ApiError(429, "busy"))
        assertEquals("new", manager.token(now) { assertSame(old, it); renewed })
        assertEquals("new", manager.token(now) { error("second refresh") })
        assertSame(renewed, writes.single())
    }

    @Test fun staleSuccessCannotUndoSignOut() = runBlocking {
        manager.restore(old)
        val attempt = runCatching { manager.token(now) { manager.replace(null); renewed } }
        assertTrue(attempt.exceptionOrNull() is IOException)
        assertNull(writes.single())
        assertNull(manager.current)
    }

    @Test fun staleRejectionCannotDeleteNewLoginEvenForSameUser() = runBlocking {
        manager.restore(old)
        val result = runCatching {
            manager.token(now) {
                manager.replace(renewed)
                throw Supa.ApiError(401, "expired", "session_expired")
            }
        }
        assertTrue(result.exceptionOrNull() is Supa.ApiError)
        assertSame(renewed, manager.current)
        assertSame(renewed, writes.single())
    }

    @Test fun malformedOrDifferentAccountResponseCannotReplaceSavedLogin() = runBlocking {
        manager.restore(old)
        for (bad in listOf(renewed.copy(userId = "other"), renewed.copy(accessToken = ""),
                renewed.copy(refreshToken = " "), renewed.copy(expiresAt = 1000L))) {
            val attempt = runCatching { manager.token(now) { bad } }
            assertTrue(attempt.exceptionOrNull() is IOException)
        }
        assertSame(old, manager.current)
        assertTrue(writes.isEmpty())
    }

    @Test fun concurrentReadersShareOneSuccessfulRefresh() = runBlocking {
        manager.restore(old)
        val gate = CompletableDeferred<Unit>()
        var requests = 0
        val calls = List(6) {
            async(start = CoroutineStart.UNDISPATCHED) {
                manager.token(now) { requests++; gate.await(); renewed }
            }
        }
        gate.complete(Unit)
        calls.forEach { assertEquals("new", it.await()) }
        assertEquals(1, requests)
        assertSame(renewed, writes.single())
    }

    @Test fun queuedAndActiveCallsCannotUseTheNextAccount() = runBlocking {
        manager.restore(old)
        val gate = CompletableDeferred<Unit>()
        val calls = List(2) {
            async(start = CoroutineStart.UNDISPATCHED) {
                runCatching { manager.token(now) { gate.await(); renewed } }
            }
        }
        val replacement = renewed.copy(userId = "other")
        manager.replace(replacement)
        gate.complete(Unit)
        calls.forEach { assertTrue(it.await().exceptionOrNull() is IOException) }
        assertSame(replacement, manager.current)
        assertSame(replacement, writes.single())
    }
}
