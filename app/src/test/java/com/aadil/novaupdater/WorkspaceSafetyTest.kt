package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.CRC32

class WorkspaceSafetyTest {
    @Test fun plainNamesRejectTraversalReservedAndConflictingValues() {
        for (name in listOf("", " ", ".", "..", "../secret", "x/y", "x\\y", "C:evil", "bad\u0000file",
            "bad\nname", "trailing ", "leading.", "x?y", "a".repeat(256))) {
            // "leading." is intentionally rejected as a trailing-dot filename.
            assertFalse(name, WorkspaceSafety.validName(name))
        }
        assertTrue(WorkspaceSafety.validName("notes draft.txt"))
        assertTrue(WorkspaceSafety.validName("سلام.txt"))
        assertFalse(WorkspaceSafety.nameAvailable("A.txt", listOf("a.TXT")))
        assertTrue(WorkspaceSafety.nameAvailable("b.txt", listOf("a.txt")))
    }

    @Test fun streamedCopyVerifiedExactEvidence() {
        val input = "abc".toByteArray()
        val output = ByteArrayOutputStream()
        val crc = CRC32().apply { update(input) }.value
        val evidence = WorkspaceSafety.copyBytes(ByteArrayInputStream(input), output, maxBytes = 10, expectedBytes = 3, expectedCrc32 = crc)
        assertArrayEquals(input, output.toByteArray())
        assertEquals(3L, evidence.bytes)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", evidence.sha256)
        val same = FileAuditLogic.hash(ByteArrayInputStream(output.toByteArray()))
        val different = FileAuditLogic.hash(ByteArrayInputStream("xyz".toByteArray()))
        assertTrue(WorkspaceSafety.sameEvidence(evidence, same))
        assertFalse(WorkspaceSafety.sameEvidence(evidence, different))
    }

    @Test fun streamedCopyStopsAtLimitAndRejectsLengthsAndCrc() {
        val out = ByteArrayOutputStream()
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceSafety.copyBytes(ByteArrayInputStream(ByteArray(11)), out, maxBytes = 10)
        }
        assertEquals(0, out.size())
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceSafety.copyBytes(ByteArrayInputStream(byteArrayOf(1)), ByteArrayOutputStream(), expectedBytes = 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceSafety.copyBytes(ByteArrayInputStream(byteArrayOf(1)), ByteArrayOutputStream(), expectedCrc32 = 0)
        }
    }

    @Test fun detectsZeroProgressAndCancellationBeforeWriting() {
        val zero = object : InputStream() {
            override fun read() = 0
            override fun read(b: ByteArray, off: Int, len: Int) = 0
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceSafety.copyBytes(zero, ByteArrayOutputStream())
        }
        val out = ByteArrayOutputStream()
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            WorkspaceSafety.copyBytes(ByteArrayInputStream(byteArrayOf(1)), out) { throw java.util.concurrent.CancellationException() }
        }
        assertEquals(0, out.size())
    }

    @Test fun zipExtractionGuardRejectsTraversalBombUnknownAndDirectories() {
        for (path in listOf("../evil.txt", "safe/../evil.txt", "/absolute", "C:evil", "a\\b", "a//b", "./a", "root/.", "nul\u0000x")) {
            assertNull(path, WorkspaceArchives.safeEntry(path, 10, 8, 123, false))
        }
        assertNull(WorkspaceArchives.safeEntry("a", 1000, 1, 123, false))
        assertNull(WorkspaceArchives.safeEntry("a", -1, 1, 123, false))
        assertNull(WorkspaceArchives.safeEntry("a", 1, 0, 123, false))
        assertNull(WorkspaceArchives.safeEntry("a", 1, 1, -1, false))
        assertNull(WorkspaceArchives.safeEntry("a", WorkspaceArchives.MAX_EXTRACT_BYTES + 1, 100, 123, false))
        assertNull(WorkspaceArchives.safeEntry("a/", 0, 0, 0, true))
        val valid = WorkspaceArchives.safeEntry("nested/report.txt", 100, 50, 123, false)!!
        assertEquals("report.txt", valid.outputName)
        assertEquals(100L, valid.bytes)
        assertNotNull(WorkspaceArchives.safeEntry("empty.txt", 0, 0, 0, false))
    }

    @Test fun strictUtf8EditorRejectsBinaryInvalidAndOversizedDocuments() {
        val original = "سلام\nnotes"
        val snapshot = WorkspaceSafety.editableText(ByteArrayInputStream(original.toByteArray(Charsets.UTF_8)))
        assertEquals(original, snapshot.text)
        assertArrayEquals(original.toByteArray(Charsets.UTF_8), WorkspaceSafety.textToSave(original))
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceSafety.editableText(ByteArrayInputStream(byteArrayOf(97, 0, 98)))
        }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            WorkspaceSafety.editableText(ByteArrayInputStream(byteArrayOf(0xc3.toByte(), 0x28)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceSafety.editableText(ByteArrayInputStream(ByteArray(WorkspaceSafety.MAX_TEXT_BYTES + 1) { 65 }))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkspaceSafety.textToSave("x".repeat(WorkspaceSafety.MAX_TEXT_BYTES + 1))
        }
    }

    @Test fun textReviewAndSearchRetainExactLocalDraft() {
        val review = WorkspaceTextReview.review("a\nb\nc", "a\nB\nx\nc")
        assertEquals(1, review.unchangedPrefix)
        assertEquals(1, review.unchangedSuffix)
        assertEquals(listOf("b"), review.beforeExcerpt)
        assertEquals(listOf("B", "x"), review.afterExcerpt)
        val hits = WorkspaceTextReview.search("Hello\nworld\nHELLO again", "hello")
        assertEquals(2, hits.matches)
        assertEquals(listOf(1, 3), hits.linesShown.map { it.first })
    }

    private fun entry(name: String, size: Long? = 1, time: Long? = 2, directory: Boolean = false) =
        WorkspaceTreeEntry(name, directory, if (directory) "dir" else "text/plain", size, time)

    @Test fun folderMetadataComparisonPartialAndUnknownNeverClaimMissingOrContentMatch() {
        val l = WorkspaceTreeSnapshot(listOf(entry("same"), entry("left"), entry("different", 3), entry("unknown", null),
            entry("time", time = 5), entry("duplicate"), entry("duplicate"), entry("type", directory = true)), false)
        val r = WorkspaceTreeSnapshot(listOf(entry("same"), entry("right"), entry("different", 4), entry("unknown"),
            entry("time", time = 6), entry("duplicate"), entry("type")), true)
        val result = WorkspaceTreeScan.compare(l, r).associate { it.path to it.status }
        assertEquals(WorkspaceDifference.METADATA_MATCH, result["same"])
        assertEquals(WorkspaceDifference.UNKNOWN, result["left"])
        assertEquals(WorkspaceDifference.RIGHT_ONLY, result["right"])
        assertEquals(WorkspaceDifference.SIZE_DIFFERENT, result["different"])
        assertEquals(WorkspaceDifference.UNKNOWN, result["unknown"])
        assertEquals(WorkspaceDifference.MODIFIED_DIFFERENT, result["time"])
        assertEquals(WorkspaceDifference.AMBIGUOUS, result["duplicate"])
        assertEquals(WorkspaceDifference.TYPE_DIFFERENT, result["type"])
        assertEquals(WorkspaceDifference.LEFT_ONLY, WorkspaceTreeScan.compare(l, r.copy(partial = false)).first { it.path == "left" }.status)
    }

    @Test fun folderSearchByRelativePathMimeAndDate() {
        val snap = WorkspaceTreeSnapshot(listOf(entry("folder/Report", time = 100), entry("old/report", time = 10),
            entry("report-unknown", time = null), entry("other", time = 200)), false)
        assertEquals(listOf("folder/Report"), WorkspaceTreeScan.search(snap, "REPORT", "text", 50).map { it.relativePath })
        assertEquals(3, WorkspaceTreeScan.search(snap, "report", "", null).size)
    }
}
