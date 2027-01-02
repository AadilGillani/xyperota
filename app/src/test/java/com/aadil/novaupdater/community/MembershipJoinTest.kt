package com.aadil.novaupdater.community

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Capture requests locally. Nothing here contacts PostgREST or simulates an RLS verdict. */
class MembershipJoinTest {
    @Test fun insertNamesExactlyTheCompositeKeyAndGrantedFields() = runBlocking {
        var hits = 0
        submitMembership(Long.MAX_VALUE, "tester", true) { path, raw, preference ->
            hits++
            assertEquals("/rest/v1/community_members?on_conflict=community_id,user_id", path)
            assertEquals("resolution=ignore-duplicates,return=minimal", preference)
            val row = JSONObject(raw)
            assertEquals(setOf("community_id", "user_id", "notify"), row.keys().asSequence().toSet())
            assertEquals(Long.MAX_VALUE, row.getLong("community_id"))
            assertEquals("tester", row.getString("user_id"))
            assertTrue(row.getBoolean("notify"))
        }
        assertEquals(1, hits)
    }

    @Test fun retryNeverAsksToMergeNotificationsOrRole() = runBlocking {
        for (initial in listOf(false, true)) {
            for (requested in listOf(initial, !initial)) {
                submitMembership(37L, "tester", requested) { _, raw, preference ->
                    assertEquals("resolution=ignore-duplicates", preference.substringBefore(','))
                    val row = JSONObject(raw)
                    assertEquals(requested, row.getBoolean("notify"))
                    assertFalse(row.has("role"))
                    assertFalse(row.has("joined_at"))
                }
            }
        }
    }

    @Test fun noGuessedIdentityIsSent() {
        for ((id, user) in listOf(0L to "tester", -1L to "tester", 1L to "", 1L to "  ")) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { submitMembership(id, user, false) { _, _, _ -> fail("Unexpected request") } }
            }
        }
    }

    @Test fun accessFailureIsNotReportedAsMembership() {
        var calls = 0
        val denied = IOException("denied")
        val error = assertThrows(IOException::class.java) {
            runBlocking { submitMembership(10, "tester", false) { _, _, _ -> calls++; throw denied } }
        }
        assertSame(denied, error)
        assertEquals(1, calls)
    }

    @Test fun cancellationIsNotRetried() {
        var calls = 0
        assertThrows(CancellationException::class.java) {
            runBlocking { submitMembership(10, "tester", false) { _, _, _ ->
                calls++
                throw CancellationException("cancelled")
            } }
        }
        assertEquals(1, calls)
    }
}
