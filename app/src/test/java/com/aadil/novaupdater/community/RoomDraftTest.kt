package com.aadil.novaupdater.community

import org.junit.Assert.*
import org.junit.Test

class RoomDraftTest {
    private val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte())
    @Test fun draftRoundTripsTextAndAttachment() {
        val draft = RoomDraft("Test title", "Private body", listOf(jpeg), "Bug")
        val decoded = RoomDraftCodec.decode(RoomDraftCodec.encode(draft))
        assertEquals(draft.title, decoded.title)
        assertEquals(draft.body, decoded.body)
        assertEquals("Bug", decoded.flair)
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
    @Test fun draftIndexRejectsCrossRoomOrMalformedMetadata() {
        val summary = LocalDraftSummary("local/android-17", "Android 17", "Question", 2, 100)
        val key = RoomDraftCodec.key(summary.roomId)
        val text = LocalDraftIndex.encode(summary)
        assertEquals(summary, LocalDraftIndex.decode(key, text))
        assertNull(LocalDraftIndex.decode(RoomDraftCodec.key("local/other"), text))
        assertNull(LocalDraftIndex.decode(key, "{}"))
    }
    @Test fun oldDraftWithoutFlairRemainsReadable() {
        assertNull(RoomDraftCodec.decode("""{"title":"old","body":"body","images":[]}""".toByteArray()).flair)
        assertFalse(RoomDraftCodec.valid(RoomDraft(flair="unverified")))
    }
    @Test fun legacyDraftVisibleOnlyToItsAccount() {
        assertTrue(canViewLocalDraft("legacy/account-a/12", "account-a"))
        assertFalse(canViewLocalDraft("legacy/account-a/12", null))
        assertFalse(canViewLocalDraft("legacy/account-a/12", "account-b"))
        assertTrue(canViewLocalDraft("local/android-17", null))
    }
    @Test fun malformedLegacyKeysAreNotExposed() {
        assertFalse(canViewLocalDraft("legacy/account-a/0", "account-a"))
        assertFalse(canViewLocalDraft("legacy/account-a/1/extra", "account-a"))
        assertFalse(canViewLocalDraft("legacy//4", ""))
    }
    @Test fun limitsAndNoImplicitPublishing() {
        assertTrue(RoomDraftCodec.valid(RoomDraft()))
        assertFalse(RoomDraftCodec.valid(RoomDraft(title = "a".repeat(301))))
        assertFalse(RoomDraftCodec.valid(RoomDraft(body = "b".repeat(10_001))))
    }
}
