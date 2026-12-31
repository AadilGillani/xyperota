package com.aadil.novaupdater.community

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Directory + refresh behavior together, with only in-memory data and no backend. */
class DirectoryRefreshTest {
    private val saved = Supa.Session("previous", "fixture", 99L, "test", null, false)
    private val renewed = saved.copy(accessToken = "renewed", expiresAt = 500L)
    private val writes = mutableListOf<Supa.Session?>()
    private val state = SessionRefresh { writes.add(it) }.apply { restore(saved) }
    private var reads = 0
    private fun row(id: Any, kind: String) = JSONArray().put(
        JSONObject().put("id", id).put("kind", kind).put("name", "Example").put("slug", "example")
    )

    private suspend fun rejected(error: Supa.ApiError): Directory.Browse {
        val result = loadDirectory {
            state.token({ 100L }) { throw error }
            reads++
            row(1, "device")
        }
        assertEquals("No unauthenticated retry", 0, reads)
        return result as Directory.Browse
    }

    @Test fun throttleKeepsLoginAndNextReadUsesRenewedSession() = runBlocking {
        val failed = rejected(Supa.ApiError(429, "throttled"))
        assertEquals(Directory.Failure.UNAVAILABLE, failed.failure)
        assertTrue(state.signedIn.value)
        assertSame(saved, state.current)
        assertTrue(writes.isEmpty())
        assertEquals(Directory.AccountAction.SIGN_OUT, failed.accountAction(state.signedIn.value, true))

        val next = loadDirectory {
            val result = state.token({ 100L }) { previous ->
                assertSame(saved, previous)
                renewed
            }
            assertEquals(renewed.accessToken, result)
            reads++
            row("00000000-0000-4000-8000-000000000001", "phone")
        } as Directory.Browse
        assertNull(next.failure)
        assertEquals(1, reads)
        assertEquals("example", next.rows.single().slug)
        assertEquals(listOf(renewed), writes)
    }

    @Test fun confirmedExpiryOffersManualSignInOnReadOnlyDirectory() = runBlocking {
        val result = rejected(Supa.ApiError(400, "expired", "refresh_token_not_found"))
        assertFalse(state.signedIn.value)
        assertNull(state.current)
        assertEquals(1, writes.size)
        assertNull(writes.single())
        assertEquals(Directory.Failure.ACCESS, result.failure)
        assertEquals(Directory.AccountAction.SIGN_IN, result.accountAction(state.signedIn.value, true))
        assertEquals(Directory.AccountAction.NONE, result.accountAction(false, false))
    }

    @Test fun missingColumnDoesNotImplyLoginFailure() = runBlocking {
        var called = false
        val result = loadDirectory {
            state.token({ 100L }) { renewed }
            called = true
            throw Supa.ApiError(400, "property unavailable", "42703")
        } as Directory.Browse
        assertTrue(called)
        assertSame(renewed, state.current)
        assertEquals(Directory.Failure.UNAVAILABLE, result.failure)
        assertEquals(Directory.AccountAction.NONE, result.accountAction(false, true))
    }

    @Test fun accessPolicyDenialDoesNotEraseLogin() = runBlocking {
        val result = loadDirectory {
            state.token({ 100L }) { renewed }
            throw Supa.ApiError(403, "denied", "42501")
        } as Directory.Browse
        assertTrue(state.signedIn.value)
        assertSame(renewed, state.current)
        assertEquals(Directory.Failure.ACCESS, result.failure)
        assertEquals(Directory.AccountAction.SIGN_OUT, result.accountAction(true, true))
    }

    @Test fun oldResponseCannotCrossAChangeOfLogin() = runBlocking {
        val replacement = renewed.copy(userId = "other")
        val result = loadDirectory {
            state.token({ 100L }) {
                state.replace(replacement)
                renewed
            }
            reads++
            row(1, "device")
        } as Directory.Browse
        assertEquals(0, reads)
        assertEquals(Directory.Failure.UNAVAILABLE, result.failure)
        assertSame(replacement, state.current)
        assertEquals(listOf(replacement), writes)
    }

    @Test fun cancellationDuringRefreshDoesNotSubstituteBundledRows() = runBlocking {
        try {
            loadDirectory {
                state.token({ 100L }) { throw CancellationException("left screen") }
                reads++
                row(1, "device")
            }
            fail("cancellation swallowed")
        } catch (_: CancellationException) {
            assertEquals(0, reads)
            assertSame(saved, state.current)
            assertTrue(writes.isEmpty())
        }
    }
}
