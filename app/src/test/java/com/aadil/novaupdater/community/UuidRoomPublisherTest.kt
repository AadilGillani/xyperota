package com.aadil.novaupdater.community

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class UuidRoomPublisherTest {
    private val id = "00000000-0000-0000-0000-000000000000"
    private val other = "00000000-0000-0000-0000-000000000001"
    private val group = DirectoryGroup(id, "topic", "Topic", false, null, null)

    @Test fun onlyConfirmedUuidRoomCanBeWritten() {
        assertTrue(UuidRoomPublisher.confirmedRoom(Directory.Browse(listOf(group)), id))
        assertFalse(UuidRoomPublisher.confirmedRoom(Directory.Browse(listOf(group)), other))
        assertFalse(UuidRoomPublisher.confirmedRoom(Directory.Browse(listOf(group), Directory.Failure.ACCESS), id))
        assertFalse(UuidRoomPublisher.confirmedRoom(Directory.Standard, id))
        assertFalse(UuidRoomPublisher.confirmedRoom(Directory.Browse(listOf(group, group)), id))
        assertFalse(UuidRoomPublisher.confirmedRoom(Directory.Browse(listOf(group.copy(id="local/topic"))), "local/topic"))
    }
    @Test fun capabilityMustBeExplicitForSameRoom() {
        val good = JSONObject().put("version", 1).put("room", id).put("can_post", true).put("images", true)
        assertTrue(UuidRoomPublisher.parseCapability(good.toString(), id))
        assertFalse(UuidRoomPublisher.parseCapability(good.toString(), other))
        assertFalse(UuidRoomPublisher.parseCapability(good.put("can_post", "true").toString(), id))
        assertFalse(UuidRoomPublisher.parseCapability("{}", id))
    }
    @Test fun receiptMustConfirmPostAndRoom() {
        val response = JSONObject().put("published", true).put("room", id).put("post_id", other)
        assertEquals(other, UuidRoomPublisher.parseReceipt(response.toString(), id))
        assertNull(UuidRoomPublisher.parseReceipt(response.toString(), other))
        assertNull(UuidRoomPublisher.parseReceipt(response.put("post_id", "").toString(), id))
    }
    @Test fun localDraftDoesNotMeanValidPublication() {
        assertFalse(UuidRoomPublisher.validPublish(RoomDraft()))
        assertFalse(UuidRoomPublisher.validPublish(RoomDraft("  x  ")))
        assertTrue(UuidRoomPublisher.validPublish(RoomDraft("abc")))
    }
}
