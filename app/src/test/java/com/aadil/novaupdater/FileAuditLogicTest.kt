package com.aadil.novaupdater

import com.aadil.novaupdater.core.FileAuditLogic
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class FileAuditLogicTest {
    @Test fun hashesExactSelectedBytesAndComparesFully() {
        val h = FileAuditLogic.hash(ByteArrayInputStream("abc".toByteArray()))
        assertEquals(3L, h.bytes)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h.sha256)
        assertEquals("900150983cd24fb0d6963f7d28e17f72", h.md5)
        assertEquals("ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f", h.sha512)
        assertEquals("SHA-256" to true, FileAuditLogic.compare(" " + h.sha256.uppercase() + " ", h))
        assertEquals("MD5" to true, FileAuditLogic.compare(h.md5, h))
        assertEquals("SHA-512" to true, FileAuditLogic.compare(h.sha512, h))
        assertEquals("SHA-256" to false, FileAuditLogic.compare("0".repeat(64), h))
        assertNull(FileAuditLogic.compare("abc", h))
        assertNull(FileAuditLogic.compare("g".repeat(64), h))
    }

    @Test fun emptyFileHashValid() {
        val h = FileAuditLogic.hash(ByteArrayInputStream(byteArrayOf()))
        assertEquals(0L, h.bytes)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", h.sha256)
    }

    @Test fun boundedHashRejectsOversizeAndCancellation() {
        var exceeded = false
        try { FileAuditLogic.hash(ByteArrayInputStream(ByteArray(11)), maxBytes = 10) }
        catch (_: IllegalArgumentException) { exceeded = true }
        assertTrue(exceeded)
        var cancelled = false
        try {
            FileAuditLogic.hash(ByteArrayInputStream(byteArrayOf(1))) { throw java.util.concurrent.CancellationException() }
        } catch (_: java.util.concurrent.CancellationException) { cancelled = true }
        assertTrue(cancelled)
    }

    @Test fun previewReadsOnlyLimitedUtf8Text() {
        val p = FileAuditLogic.preview(ByteArrayInputStream("hello world".toByteArray()), maxBytes = 5)
        assertEquals("hello", p.text)
        assertTrue(p.truncated)
        val complete = FileAuditLogic.preview(ByteArrayInputStream("سلام".toByteArray()))
        assertEquals("سلام", complete.text)
        assertFalse(complete.truncated)
    }

    @Test fun binaryNulCannotBePreviewedAsText() {
        var rejected = false
        try { FileAuditLogic.preview(ByteArrayInputStream(byteArrayOf(97, 0, 98))) }
        catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
        assertTrue(FileAuditLogic.allowsTextPreview("text/plain", "unknown"))
        assertTrue(FileAuditLogic.allowsTextPreview(null, "config.JSON"))
        assertFalse(FileAuditLogic.allowsTextPreview("application/vnd.android.package-archive", "app.apk"))
    }
}
