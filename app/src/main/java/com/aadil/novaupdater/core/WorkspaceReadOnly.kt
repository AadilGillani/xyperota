package com.aadil.novaupdater.core

import java.io.InputStream

data class HexSnapshot(val bytes: ByteArray, val truncated: Boolean)
data class HexMatches(val total: Int, val offsets: List<Int>)
data class HexRow(val offset: Int, val hex: String, val ascii: String)
data class TextDiffRow(val kind: TextDiffKind, val leftLine: Int?, val rightLine: Int?, val text: String, val ending: String)
enum class TextDiffKind(val mark: String) { REMOVED("−"), ADDED("+"), SAME(" ") }
data class WorkspaceTextDiff(val sameBytes: Boolean, val leftBytes: Int, val rightBytes: Int,
                             val leftLines: Int, val rightLines: Int, val added: Int, val removed: Int,
                             val exactLineAlignment: Boolean, val rows: List<TextDiffRow>, val rowsOmitted: Int)

/** Local, bounded read-only viewers. Never save, execute, interpret or modify a selected document. */
object WorkspaceReadOnly {
    const val MAX_HEX_BYTES = 64 * 1024
    const val HEX_PAGE_BYTES = 256
    const val MAX_HEX_PATTERN = 32
    const val MAX_HEX_MATCHES = 128
    const val MAX_DIFF_CELLS = 250_000L
    const val MAX_DIFF_ROWS = 160
    private val hexChars = "0123456789ABCDEF"

    fun hexPreview(input: InputStream, checkpoint: () -> Unit = {}): HexSnapshot {
        val buffer = ByteArray(MAX_HEX_BYTES + 1)
        var count = 0
        while (count < buffer.size) {
            checkpoint()
            val n = input.read(buffer, count, buffer.size - count)
            checkpoint()
            if (n < 0) break
            require(n > 0)
            count += n
        }
        return HexSnapshot(buffer.copyOf(minOf(count, MAX_HEX_BYTES)), count > MAX_HEX_BYTES)
    }

    private fun byteHex(value: Byte): String {
        val n = value.toInt() and 255
        return "${hexChars[n shr 4]}${hexChars[n and 15]}"
    }

    fun hexPage(snapshot: HexSnapshot, page: Int): List<HexRow> {
        require(page >= 0 && page <= MAX_HEX_BYTES / HEX_PAGE_BYTES)
        require(snapshot.bytes.size <= MAX_HEX_BYTES)
        val offset = page * HEX_PAGE_BYTES
        val end = minOf(offset + HEX_PAGE_BYTES, snapshot.bytes.size)
        return (offset until end step 16).map { start ->
            val row = snapshot.bytes.copyOfRange(start, minOf(start + 16, end))
            HexRow(start, row.joinToString(" ") { byteHex(it) }, row.joinToString("") {
                val n = it.toInt() and 255
                if (n in 32..126) n.toChar().toString() else "."
            })
        }
    }

    /** Only exact hexadecimal bytes, no regex, masks, patching or wildcards. */
    fun pattern(input: String): ByteArray? {
        if (input.length > 128) return null
        val text = input.filterNot { it == ' ' || it == '\t' || it == '\n' || it == '\r' }
        if (text.isEmpty() || text.length % 2 != 0 || text.length > MAX_HEX_PATTERN * 2 ||
            text.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
        return ByteArray(text.length / 2) { i -> text.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    fun findHex(snapshot: HexSnapshot, pattern: ByteArray, checkpoint: () -> Unit = {}): HexMatches {
        require(snapshot.bytes.size <= MAX_HEX_BYTES && pattern.size in 1..MAX_HEX_PATTERN)
        var total = 0
        val offsets = mutableListOf<Int>()
        for (i in 0..snapshot.bytes.size - pattern.size) {
            if (i % 128 == 0) checkpoint()
            if (pattern.indices.all { pattern[it] == snapshot.bytes[i + it] }) {
                total++
                if (offsets.size < MAX_HEX_MATCHES) offsets += i
            }
        }
        checkpoint()
        return HexMatches(total, offsets)
    }

    private data class Line(val text: String, val ending: String)
    private fun lines(text: String): List<Line> {
        val result = mutableListOf<Line>()
        var start = 0
        var index = 0
        while (index < text.length) {
            val c = text[index]
            if (c == '\r' || c == '\n') {
                val end = if (c == '\r' && index + 1 < text.length && text[index + 1] == '\n') index + 2 else index + 1
                val ending = if (end - index == 2) "CRLF" else if (c == '\n') "LF" else "CR"
                result += Line(text.substring(start, index), ending)
                start = end; index = end
            } else index++
        }
        if (start < text.length) result += Line(text.substring(start), "No newline")
        return result
    }

    fun diff(left: WorkspaceEditSnapshot, right: WorkspaceEditSnapshot, checkpoint: () -> Unit = {}): WorkspaceTextDiff {
        require(left.bytes in 0..WorkspaceSafety.MAX_TEXT_BYTES && right.bytes in 0..WorkspaceSafety.MAX_TEXT_BYTES)
        val a = lines(left.text); val b = lines(right.text)
        var added = 0; var removed = 0; var omitted = 0
        val rows = mutableListOf<TextDiffRow>()
        fun emit(kind: TextDiffKind, i: Int?, j: Int?, line: Line) {
            // UI needs only changed rows; report total counts even when excerpts are capped.
            when (kind) { TextDiffKind.REMOVED -> removed++; TextDiffKind.ADDED -> added++; TextDiffKind.SAME -> return }
            if (rows.size < MAX_DIFF_ROWS) rows += TextDiffRow(kind, i?.plus(1), j?.plus(1),
                line.text.take(400) + if (line.text.length > 400) " …" else "", line.ending)
            else omitted++
        }
        val exact = (a.size.toLong() + 1) * (b.size.toLong() + 1) <= MAX_DIFF_CELLS
        if (exact) {
            val dp = Array(a.size + 1) { IntArray(b.size + 1) }
            for (i in a.indices.reversed()) {
                checkpoint()
                for (j in b.indices.reversed()) dp[i][j] = if (a[i] == b[j]) dp[i+1][j+1] + 1 else maxOf(dp[i+1][j], dp[i][j+1])
            }
            var i = 0; var j = 0
            while (i < a.size || j < b.size) {
                checkpoint()
                if (i < a.size && j < b.size && a[i] == b[j]) { i++; j++ }
                else if (i < a.size && (j == b.size || dp[i+1][j] >= dp[i][j+1])) { emit(TextDiffKind.REMOVED, i, null, a[i]); i++ }
                else { emit(TextDiffKind.ADDED, null, j, b[j]); j++ }
            }
        } else {
            // Large/repeated-line files: show conservative replaced middle, not a fabricated exact LCS.
            var prefix = 0
            while (prefix < minOf(a.size, b.size) && a[prefix] == b[prefix]) { checkpoint(); prefix++ }
            var suffix = 0
            while (suffix < minOf(a.size, b.size) - prefix &&
                a[a.lastIndex - suffix] == b[b.lastIndex - suffix]) { checkpoint(); suffix++ }
            for (i in prefix until a.size - suffix) { checkpoint(); emit(TextDiffKind.REMOVED, i, null, a[i]) }
            for (j in prefix until b.size - suffix) { checkpoint(); emit(TextDiffKind.ADDED, null, j, b[j]) }
        }
        return WorkspaceTextDiff(left.sha256 == right.sha256 && left.bytes == right.bytes, left.bytes, right.bytes,
            a.size, b.size, added, removed, exact, rows, omitted)
    }
}
