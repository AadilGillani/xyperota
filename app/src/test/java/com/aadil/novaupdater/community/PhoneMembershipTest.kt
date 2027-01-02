package com.aadil.novaupdater.community

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Model the insert and the subsequent authenticated read independently. No backend traffic. */
class PhoneMembershipTest {
    private val phone = 8L
    private val confirmed = mapOf(phone to Membership(phone, "member", true))
    private var active = true
    private var stored: Map<Long, Membership>? = null
    private var posts = 0
    private var reads = 0

    private suspend fun attempt(
        done: Boolean = false,
        id: Long = phone,
        known: Map<Long, Membership> = emptyMap(),
        post: suspend () -> Unit = {},
        load: suspend () -> Map<Long, Membership> = { confirmed },
    ) = rememberPhoneMembership(
        done, id, known, { active },
        { posts++; post() }, { reads++; load() },
    ) { stored = it }

    @Test fun confirmedMembershipRetainsTheServerNotificationSetting() = runBlocking {
        attempt()
        assertSame(confirmed, stored)
        assertTrue(stored!!.getValue(phone).notify)
        assertEquals(1, posts)
        assertEquals(1, reads)
    }

    @Test fun unconfirmedInsertDoesNotSetTheFirstJoinFlag() = runBlocking {
        for (rows in listOf(emptyMap(), mapOf(9L to Membership(9L, "member", false)),
                mapOf(phone to Membership(9L, "member", false)))) {
            attempt(load = { rows })
            assertNull(stored)
        }
        assertEquals(3, posts)
        assertEquals(3, reads)
    }

    @Test fun alreadyJoinedDoesNotPostOrReadTwice() = runBlocking {
        attempt(known = confirmed)
        assertSame(confirmed, stored)
        assertEquals(0, posts)
        assertEquals(0, reads)
    }

    @Test fun intentionalLeaveInvalidIdAndStaleWorkCannotRejoin() = runBlocking {
        attempt(done = true)
        attempt(id = 0)
        attempt(id = -5)
        active = false
        attempt()
        attempt(known = confirmed)
        assertNull(stored)
        assertEquals(0, posts)
        assertEquals(0, reads)
    }

    @Test fun signOutDuringInsertStopsFollowUpRead() = runBlocking {
        attempt(post = { active = false })
        assertNull(stored)
        assertEquals(1, posts)
        assertEquals(0, reads)
    }

    @Test fun supersededReadCannotRestoreMembership() = runBlocking {
        attempt(load = { active = false; confirmed })
        assertNull(stored)
        assertEquals(1, reads)
    }

    @Test fun failedReadCanRecoverFromExistingRowWithoutReposting() = runBlocking {
        val denied = Supa.ApiError(403, "denied", "42501")
        assertSame(denied, runCatching { attempt(load = { throw denied }) }.exceptionOrNull())
        assertNull(stored)
        attempt(known = confirmed)
        assertSame(confirmed, stored)
        assertEquals(1, posts)
        assertEquals(1, reads)
    }

    @Test fun cancelledReadCannotPersistEvenIfItReturnsRows() = runBlocking {
        val error = runCatching {
            coroutineScope { attempt(load = { cancel(); confirmed }) }
        }.exceptionOrNull()
        assertTrue(error is CancellationException)
        assertNull(stored)
        assertEquals(1, reads)
    }
}
