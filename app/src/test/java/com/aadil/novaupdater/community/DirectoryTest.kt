package com.aadil.novaupdater.community

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DirectoryTest {
    private fun item(id: Any, kind: String) = JSONObject().put("id", id).put("slug", "rothko")
        .put("name", "Xiaomi 14T Pro").put("kind", kind).put("codename", "rothko")

    @Test fun uuidRowsStayReadOnlyAndSearchWorksAcrossFields() {
        val id = "00000000-0000-4000-8000-000000000001"
        val browse = parseDirectory(JSONArray().put(item(id, "phone"))) as Directory.Browse
        val row = browse.rows.single()
        assertEquals(id, row.id)
        assertTrue(row.phone)
        assertTrue(row.matches(" 14t   ROTHKO "))
        assertFalse(row.matches("corot"))
        assertFalse(DIRECTORY_QUERY.contains("member_count"))
    }

    @Test fun numericAndUuidContractsCannotBeMixed() {
        val data = JSONArray().put(item(1, "device"))
        assertEquals(Directory.Standard, parseDirectory(data))
        assertTrue(parseDirectory(data.put(item("uuid", "topic"))) is Directory.Browse)
        assertTrue(parseDirectory(JSONArray().put(item(1, "phone"))) is Directory.Browse)
    }

    @Test fun absentCountsStayUnknownAndZeroIsRetained() {
        val rows = parseCommunities(JSONArray().put(item(2, "device").put("post_count", 0)))
        assertNull(rows.single().members)
        assertEquals(0, rows.single().posts)
    }

    @Test fun failedReadsRemainDistinctFromEmptyResults() = runBlocking {
        assertEquals(Directory.Browse(emptyList()), loadDirectory { JSONArray() })
        for (code in listOf(401,403,500)) {
            val result = loadDirectory { throw Supa.ApiError(code, "private reason") } as Directory.Browse
            assertEquals(if (code == 500) Directory.Failure.UNAVAILABLE else Directory.Failure.ACCESS, result.failure)
            assertEquals(18, result.rows.distinctBy { it.id }.size)
            assertEquals(13, result.rows.count { it.phone })
            assertEquals(5, result.rows.count { !it.phone })
        }
    }

    @Test fun restrictedGuestsKeepAnExplicitRouteToSignInWithoutMembershipActions() = runBlocking {
        for (status in listOf(401, 403)) {
            var reads = 0
            val result = loadDirectory {
                reads++
                throw Supa.ApiError(status, "restricted")
            } as Directory.Browse
            assertEquals(Directory.Failure.ACCESS, result.failure)
            assertEquals(bundledGroups, result.rows)
            assertTrue(result.rows.all { it.id.startsWith("local/") })
            assertEquals(Directory.AccountAction.SIGN_IN, result.accountAction(false, true))
            assertEquals(Directory.AccountAction.NONE, result.accountAction(false, false))
            assertEquals(Directory.AccountAction.SIGN_OUT, result.accountAction(true, true))
            assertEquals(1, reads)
        }
    }

    @Test fun unavailableDirectoryKeepsRetryAndNeverSuggestsLogin() = runBlocking {
        for (error in listOf(Supa.ApiError(500, "unavailable"), java.io.IOException(), IllegalArgumentException())) {
            val result = loadDirectory { throw error } as Directory.Browse
            assertEquals(Directory.Failure.UNAVAILABLE, result.failure)
            assertEquals(Directory.AccountAction.NONE, result.accountAction(false, true))
            assertEquals(Directory.AccountAction.SIGN_OUT, result.accountAction(true, false))
        }
    }

    @Test fun accountChoiceTracksSessionChangesOnEmptyAndReadOnlyDirectories() {
        val phone = item("00000000-0000-4000-8000-000000000001", "phone")
        for (rows in listOf(JSONArray(), JSONArray().put(phone))) {
            val result = parseDirectory(rows) as Directory.Browse
            assertNull(result.failure)
            assertEquals(Directory.AccountAction.SIGN_OUT, result.accountAction(true, true))
            assertEquals(Directory.AccountAction.SIGN_IN, result.accountAction(false, true))
            assertEquals(Directory.AccountAction.NONE, result.accountAction(false, false))
            assertEquals(rows.length(), result.rows.size)
        }
    }

    @Test fun cancellationNeverSubstitutesTheOfflineList() {
        assertThrows(CancellationException::class.java) {
            runBlocking { loadDirectory { throw CancellationException() } }
        }
    }

    @Test fun onlySelfProjectionReadsRulesAndMissingEvidenceFailsClosed() {
        assertTrue("accepted_rules_at" in MY_PROFILE_FIELDS.split(','))
        assertFalse("accepted_rules_at" in PUBLIC_PROFILE_FIELDS.split(','))
        val o = JSONObject().put("id","uid").put("username","test")
        assertFalse(parseProfile(o).acceptedRules)
        assertFalse(parseProfile(o.put("accepted_rules_at", JSONObject.NULL)).acceptedRules)
        assertTrue(parseProfile(o.put("accepted_rules_at", "2026-12-25T00:00:00Z")).acceptedRules)
    }

    @Test fun previousMembershipProtectsAnIntentionalLeave() = runBlocking {
        var done = false
        var writes = 0
        for (joined in listOf(true, false, false)) {
            val members = if (joined) mapOf(5L to Membership(5L, "member", false)) else emptyMap()
            rememberPhoneMembership(done, 5L, members, { true }, { writes++ }, { error("unexpected read") }) {
                done = true
            }
        }
        assertTrue(done)
        assertEquals(0, writes)
    }

    @Test fun failedJoinCanRetryWithoutDuplicates() = runBlocking {
        var done = false
        var attempts = 0
        repeat(3) {
            try {
                rememberPhoneMembership(done, 5L, emptyMap(), { true }, {
                    if (++attempts == 1) throw java.io.IOException()
                }, { mapOf(5L to Membership(5L, "member", false)) }) { done = true }
            } catch (_: java.io.IOException) { assertFalse(done) }
        }
        assertEquals(2, attempts)
        assertTrue(done)
    }
}
