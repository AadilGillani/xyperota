package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class WorkspaceReadOnlyTest {
    private fun sample(value: String) = WorkspaceSafety.editableText(value.byteInputStream())
    @Test fun hexAsciiAndOffsets() {
        val data = ByteArray(300) { it.toByte() }
        val snapshot = WorkspaceReadOnly.hexPreview(data.inputStream())
        assertFalse(snapshot.truncated)
        val page = WorkspaceReadOnly.hexPage(snapshot, 1)
        assertEquals(256, page.first().offset)
        assertTrue(page.first().hex.startsWith("00 01 02"))
        assertEquals("................", page.first().ascii)
        assertEquals(3, page.size)
        assertTrue(WorkspaceReadOnly.hexPage(snapshot, 2).isEmpty())
    }

    @Test fun sampleLimitAndPrintability() {
        val max = WorkspaceReadOnly.MAX_HEX_BYTES
        assertFalse(WorkspaceReadOnly.hexPreview(ByteArray(max).inputStream()).truncated)
        val snapshot = WorkspaceReadOnly.hexPreview(ByteArray(max+1).inputStream())
        assertTrue(snapshot.truncated)
        assertEquals(max, snapshot.bytes.size)
        val small = WorkspaceReadOnly.hexPreview(byteArrayOf(32, 65, 126, 127, -1).inputStream())
        assertEquals("20 41 7E 7F FF", WorkspaceReadOnly.hexPage(small, 0).single().hex)
        assertEquals(" A~..", WorkspaceReadOnly.hexPage(small, 0).single().ascii)
    }

    @Test fun unchangedAndOneLineReplacement() {
        val a = sample("alpha\nbeta\ngamma\n")
        val same = WorkspaceReadOnly.diff(a, a)
        assertTrue(same.sameBytes)
        assertTrue(same.rows.isEmpty())
        val diff = WorkspaceReadOnly.diff(a, sample("alpha\nBETA\ngamma\n"))
        assertFalse(diff.sameBytes)
        assertTrue(diff.exactLineAlignment)
        assertEquals(1, diff.removed)
        assertEquals(1, diff.added)
        assertEquals(listOf("beta", "BETA"), diff.rows.map { it.text })
        assertEquals(2, diff.rows[0].leftLine)
        assertEquals(2, diff.rows[1].rightLine)
    }

    @Test fun newlineDifferenceIsVisible() {
        val a = sample("hello\r\nworld\n")
        val b = sample("hello\nworld")
        val d = WorkspaceReadOnly.diff(a, b)
        assertFalse(d.sameBytes)
        assertEquals(2, d.added)
        assertEquals(2, d.removed)
        assertEquals(setOf("CRLF", "LF", "No newline"), d.rows.map { it.ending }.toSet())
    }

    @Test fun largeDiffUsesBoundedFallbackAndExcerpt() {
        val a = sample("head\n" + "a\n".repeat(700) + "tail")
        val b = sample("head\n" + "b\n".repeat(700) + "tail")
        val d = WorkspaceReadOnly.diff(a, b)
        assertFalse(d.exactLineAlignment)
        assertEquals(700, d.added)
        assertEquals(700, d.removed)
        assertEquals(WorkspaceReadOnly.MAX_DIFF_ROWS, d.rows.size)
        assertEquals(1400 - WorkspaceReadOnly.MAX_DIFF_ROWS, d.rowsOmitted)
        val capped = WorkspaceReadOnly.diff(sample("a".repeat(500)), sample("b"))
        assertEquals(402, capped.rows.first().text.length)
    }

    @Test fun cancellationPropagates() {
        try {
            WorkspaceReadOnly.hexPreview(ByteArray(100).inputStream()) { throw CancellationException() }
            fail("Expected cancellation")
        } catch (_: CancellationException) {}
        try {
            WorkspaceReadOnly.diff(sample("a\n"), sample("b\n")) { throw CancellationException() }
            fail("Expected cancellation")
        } catch (_: CancellationException) {}
    }
}
