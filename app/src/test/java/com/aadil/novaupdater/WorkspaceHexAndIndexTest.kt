package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class WorkspaceHexAndIndexTest {
    @Test fun exactHexPatternValidation() {
        assertArrayEquals(byteArrayOf(0, 0x41, -1), WorkspaceReadOnly.pattern("00 41 ff"))
        assertArrayEquals(byteArrayOf(0x41, 0x42), WorkspaceReadOnly.pattern("4142"))
        assertNull(WorkspaceReadOnly.pattern("??"))
        assertNull(WorkspaceReadOnly.pattern("0"))
        assertNull(WorkspaceReadOnly.pattern("0x41"))
        assertNull(WorkspaceReadOnly.pattern("a".repeat(66)))
    }

    @Test fun overlappingMatchesAndBounds() {
        val snapshot = HexSnapshot("AAAA".toByteArray(), true)
        val matches = WorkspaceReadOnly.findHex(snapshot, "AA".toByteArray())
        assertEquals(3, matches.total)
        assertEquals(listOf(0, 1, 2), matches.offsets)
        val many = WorkspaceReadOnly.findHex(HexSnapshot(ByteArray(300), false), byteArrayOf(0))
        assertEquals(300, many.total)
        assertEquals(128, many.offsets.size)
        assertEquals(0, WorkspaceReadOnly.findHex(HexSnapshot(ByteArray(1), false), ByteArray(2)).total)
    }

    @Test fun cancellationStopsSearch() {
        try {
            WorkspaceReadOnly.findHex(HexSnapshot(ByteArray(400), true), byteArrayOf(0)) { throw CancellationException() }
            fail("Expected cancellation")
        } catch (_: CancellationException) {}
    }

    @Test fun archiveIndexFiltersAndEscapesControls() {
        val entries = listOf(
            ApkArchiveEntry("dir/a.txt", 12, 8, false, 0),
            ApkArchiveEntry("dir/\n\"\u202e.txt", null, null, false, 1),
            ApkArchiveEntry("dir/", 0, 0, true, 2)
        )
        val snapshot = WorkspaceArchive("ab".repeat(32), ApkArchiveInventory(entries, false))
        val report = WorkspaceArchives.indexReport(snapshot, entries.take(2))
        assertEquals(2, report.shown)
        assertTrue(report.partial)
        assertTrue(report.text.contains("dir/\\u000a\\\"\\u202e.txt"))
        assertTrue(report.text.contains("uncompressed=unknown"))
        assertFalse(report.text.contains("#2 DIR"))
    }

    @Test fun reportCapsBytesAndEntriesAndRejectsForgedRows() {
        val rows = (0..600).map { ApkArchiveEntry("dir/" + "ä".repeat(490) + "$it", 1, 1, false, it) }
        val archive = WorkspaceArchive("0".repeat(64), ApkArchiveInventory(rows, true))
        val report = WorkspaceArchives.indexReport(archive, rows)
        assertTrue(report.partial)
        assertTrue(report.shown < 500)
        assertTrue(report.text.toByteArray().size <= WorkspaceSafety.MAX_TEXT_BYTES)
        val fake = WorkspaceArchives.indexReport(archive, listOf(rows.first().copy(name = "forged")))
        assertEquals(0, fake.shown)
        assertFalse(fake.text.contains("forged"))
    }
}
