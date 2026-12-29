package com.aadil.novaupdater.community

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Directory and membership response fixtures only. Never contacts a backend. */
class CommunityIdentityTest {
    private fun row(id: Any, kind: String = "device") =
        JSONObject().put("id", id).put("kind", kind).put("name", "Example").put("slug", "example")
    private fun membership(id: Any, role: String = "member") =
        JSONObject().put("community_id", id).put("role", role).put("notify", true)

    @Test fun numericKeysRemainExactBeyondFloatingPointPrecision() {
        for (id in listOf(1L, 2147483648L, 9007199254740993L, Long.MAX_VALUE)) {
            for (key in listOf<Any>(id, id.toString())) {
                val rows = JSONArray().put(row(key))
                assertEquals(Directory.Standard, parseDirectory(rows))
                assertEquals(id, parseCommunities(rows).single().id)
                assertEquals(setOf(id), parseMemberships(JSONArray().put(membership(key))).keys)
            }
        }
    }

    @Test fun signedPaddedOrOutOfRangeValuesNeverOpenNumericActions() {
        for (id in listOf("0", "-1", "+1", "01", " 1", "1 ", "１", "١", "1.0", "1e3", "9223372036854775808")) {
            val rows = JSONArray().put(row(id))
            assertTrue(parseDirectory(rows) is Directory.Browse)
            assertThrows(IllegalArgumentException::class.java) { parseCommunities(rows) }
            assertThrows(IllegalArgumentException::class.java) { parseMemberships(JSONArray().put(membership(id))) }
        }
    }

    @Test fun aliasesInOneDirectoryCannotShareAnActionTarget() {
        val rows = JSONArray().put(row(1)).put(row("01"))
        val result = parseDirectory(rows) as Directory.Browse
        assertEquals(listOf("1", "01"), result.rows.map { it.id })
        assertThrows(IllegalArgumentException::class.java) { parseCommunities(rows) }
    }

    @Test fun duplicateCommunityKeysStopBeforeRendering() {
        val rows = JSONArray().put(row(1)).put(row("1"))
        assertThrows(IllegalArgumentException::class.java) { parseDirectory(rows) }
        assertThrows(IllegalArgumentException::class.java) { parseCommunities(rows) }
    }

    @Test fun duplicateMembershipCannotReplaceAUsersRole() {
        val rows = JSONArray().put(membership(1)).put(membership("1", "moderator"))
        assertThrows(IllegalArgumentException::class.java) { parseMemberships(rows) }
    }

    @Test fun mixedAndOpaqueIdsRemainReadOnly() {
        val uuid = "00000000-0000-4000-8000-000000000001"
        val rows = JSONArray().put(row(1)).put(row(uuid, "topic"))
        assertEquals(uuid, (parseDirectory(rows) as Directory.Browse).rows.last().id)
        assertThrows(IllegalArgumentException::class.java) { parseCommunities(rows) }
    }

    @Test fun phoneRowsStayReadOnlyEvenIfTheirIDsAreNumeric() {
        val rows = JSONArray().put(row(7, "phone"))
        assertTrue(parseDirectory(rows) is Directory.Browse)
        assertThrows(IllegalArgumentException::class.java) { parseCommunities(rows) }
    }

    @Test fun malformedIdsFallBackWithoutRequestingSignIn() = runBlocking {
        for (id in listOf(1.5, 1.0, JSONObject.NULL, true, JSONObject(), JSONArray(), " ")) {
            val result = loadDirectory { JSONArray().put(row(id)) } as Directory.Browse
            assertEquals(Directory.Failure.UNAVAILABLE, result.failure)
            assertEquals(bundledGroups, result.rows)
            assertEquals(Directory.AccountAction.NONE, result.accountAction(false, true))
        }
    }

    @Test fun validMemberPreferencesAndEmptyListsArePreserved() {
        assertTrue(parseMemberships(JSONArray()).isEmpty())
        val data = JSONArray().put(membership(4)).put(membership("5", "moderator"))
        val result = parseMemberships(data)
        assertTrue(result.getValue(4L).notify)
        assertFalse(result.getValue(4L).isMod)
        assertTrue(result.getValue(5L).isMod)
    }

    @Test fun malformedRpcResultsStayOutOfFollowUpLookups() {
        assertEquals(19L, requireCommunityId("19"))
        for (value in listOf(null, false, 1.9, -1, 0L, "19.0", "+19")) {
            assertThrows(IllegalArgumentException::class.java) { requireCommunityId(value) }
        }
    }
}
