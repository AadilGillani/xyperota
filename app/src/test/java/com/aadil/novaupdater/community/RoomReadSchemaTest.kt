package com.aadil.novaupdater.community

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class RoomReadSchemaTest {
    private val roomId = "00000000-0000-4000-8000-000000000001"
    private val directory = Directory.Browse(listOf(DirectoryGroup(roomId,"help","Help",false,null,null)))

    @Test fun missingColumnHasExplicitCompatibilityState() = runBlocking {
        var calls = 0
        val result = loadRoom(directory, roomId) { query ->
            calls++
            assertTrue(query.contains("removed=eq.false"))
            assertTrue(query.contains("community_id=eq.$roomId"))
            throw Supa.ApiError(400, "missing field", "42703")
        }
        assertEquals(RoomRead.SchemaMismatch, result)
        assertEquals(1, calls)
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
