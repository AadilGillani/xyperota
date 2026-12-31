package com.aadil.novaupdater.community

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RoomReadSchemaTest {
    private val roomId = "00000000-0000-4000-8000-000000000001"
    private val directory = Directory.Browse(listOf(DirectoryGroup(roomId,"help","Help",false,null,null)))

    @Test fun missingBothColumnsHasExplicitCompatibilityState() = runBlocking {
        val requests = mutableListOf<String>()
        val result = loadRoom(directory, roomId) { query ->
            requests += query
            throw Supa.ApiError(400, "missing field", "42703")
        }
        assertEquals(RoomRead.SchemaMismatch, result)
        assertEquals(2, requests.size)
        assertTrue(requests[0].contains("removed=eq.false"))
        assertTrue(requests[1].contains("is_deleted=eq.false"))
        assertTrue(requests.all { it.contains("community_id=eq.$roomId") && it.contains("limit=30") })
    }

    @Test fun observedUuidContractCanReturnGenuinelyEmptyRoom() = runBlocking {
        var calls = 0
        val result = loadRoom(directory, roomId) {
            if (++calls == 1) throw Supa.ApiError(400, "undefined removed column", "42703")
            assertTrue(it.contains("is_deleted=eq.false"))
            JSONArray()
        }
        assertEquals(RoomRead.Ready(emptyList()), result)
        assertEquals(2, calls)
    }

    private fun post(flag: Any?, id: String = roomId) = JSONObject()
        .put("id","post-id").put("community_id",id).put("title","Test").put("body","body")
        .put("created_at","2026-12-31T00:00:00Z").apply { if (flag != null) put("is_deleted",flag) }

    @Test fun alternateContractAcceptsScopedExplicitlyNonDeletedPost() = runBlocking {
        var calls = 0
        val result = loadRoom(directory, roomId) {
            if (++calls == 1) throw Supa.ApiError(400, "undefined removed column", "42703")
            JSONArray().put(post(false))
        } as RoomRead.Ready
        assertEquals("post-id", result.posts.single().id)
    }

    @Test fun alternateContractRefusesDeletedUnknownAndCrossRoomRows() = runBlocking {
        for (fixture in listOf(post(true),post(null),post("false"),post(false,"different-room"))) {
            var calls = 0
            assertEquals(RoomRead.Unavailable, loadRoom(directory, roomId) {
                if (++calls == 1) throw Supa.ApiError(400, "undefined removed column", "42703")
                JSONArray().put(fixture)
            })
        }
    }

    @Test fun alternateDenialStopsWithoutUnfilteredRead() = runBlocking {
        var calls = 0
        val result = loadRoom(directory, roomId) {
            if (++calls == 1) throw Supa.ApiError(400, "undefined removed column", "42703")
            assertTrue(it.contains("is_deleted=eq.false"))
            throw Supa.ApiError(403, "restricted", "42501")
        }
        assertEquals(RoomRead.Denied, result)
        assertEquals(2, calls)
    }

    @Test fun deniedNeverTriesLessRestrictiveQuery() = runBlocking {
        var calls = 0
        val result = loadRoom(directory, roomId) {
            calls++
            throw Supa.ApiError(403, "restricted", "42501")
        }
        assertEquals(RoomRead.Denied, result)
        assertEquals(1, calls)
    }

    @Test fun emptyAuthorizedResponseIsDistinct() = runBlocking {
        val result = loadRoom(directory, roomId) { q ->
            assertTrue(q.contains("removed=eq.false"))
            JSONArray()
        }
        assertEquals(RoomRead.Ready(emptyList()), result)
    }

    @Test fun transientFailureRemainsUnavailable() = runBlocking {
        assertEquals(RoomRead.Unavailable, loadRoom(directory, roomId) {
            throw Supa.ApiError(500, "unavailable")
        })
    }
}
