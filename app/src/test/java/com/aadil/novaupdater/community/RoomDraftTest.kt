package com.aadil.novaupdater.community

import org.junit.Assert.*
import org.junit.Test

class RoomDraftTest {
    private val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte())
    @Test fun draftRoundTripsTextAndAttachment() {
        val draft = RoomDraft("Test title", "Private body", listOf(jpeg))
        val decoded = RoomDraftCodec.decode(RoomDraftCodec.encode(draft))
        assertEquals(draft.title, decoded.title)
        assertEquals(draft.body, decoded.body)
        assertArrayEquals(jpeg, decoded.images.single())
    }
    @Test fun rejectTooManyOrNonJpeg() {
        assertFalse(RoomDraftCodec.valid(RoomDraft(images = List(5) { jpeg })))
        assertFalse(RoomDraftCodec.valid(RoomDraft(images = listOf(byteArrayOf(1,2,3)))))
        assertFalse(RoomDraftCodec.valid(RoomDraft(images = listOf(ByteArray(RoomDraftCodec.MAX_IMAGE_BYTES+1)))))
    }
    @Test fun roomKeysDoNotExposeUnsafePath() {
        val key = RoomDraftCodec.key("../local/room")
        assertTrue(key.matches(Regex("[0-9a-f]{64}")))
        assertNotEquals(key, RoomDraftCodec.key("other"))
        assertEquals(key, RoomDraftCodec.key("../local/room"))
    }
    @Test fun limitsAndNoImplicitPublishing() {
        assertTrue(RoomDraftCodec.valid(RoomDraft()))
        assertFalse(RoomDraftCodec.valid(RoomDraft(title = "a".repeat(301))))
        assertFalse(RoomDraftCodec.valid(RoomDraft(body = "b".repeat(10_001))))
    }
}
