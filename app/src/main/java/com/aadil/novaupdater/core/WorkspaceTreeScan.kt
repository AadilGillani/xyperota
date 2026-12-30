package com.aadil.novaupdater.core

import android.content.ContentResolver
import android.net.Uri

data class WorkspaceTreeEntry(
    val relativePath: String,
    val directory: Boolean,
    val mime: String?,
    val bytes: Long?,
    val modifiedAt: Long?,
)
data class WorkspaceTreeSnapshot(val entries: List<WorkspaceTreeEntry>, val partial: Boolean)
enum class WorkspaceDifference(val label: String) {
    LEFT_ONLY("Only left"), RIGHT_ONLY("Only right"), SIZE_DIFFERENT("Different file size"),
    TYPE_DIFFERENT("Different type"), METADATA_MATCH("Same recorded metadata (not content)"),
    MODIFIED_DIFFERENT("Modified time differs"), UNKNOWN("Insufficient evidence"), AMBIGUOUS("Ambiguous duplicate path")
}
data class WorkspaceDiffRow(val path: String, val status: WorkspaceDifference, val left: WorkspaceTreeEntry?, val right: WorkspaceTreeEntry?)

object WorkspaceTreeScan {
    const val MAX_DEPTH = 4
    const val MAX_FOLDERS = 40
    const val MAX_ITEMS = 3000

    /** Bounded recursive read in the selected SAF tree only. Never follows a device-wide path. */
    fun scan(resolver: ContentResolver, root: WorkspaceFolder, checkpoint: () -> Unit): WorkspaceTreeSnapshot {
        data class Pending(val folder: WorkspaceFolder, val path: String, val depth: Int)
        val queue = ArrayDeque<Pending>()
        val visited = mutableSetOf<String>()
        val result = mutableListOf<WorkspaceTreeEntry>()
        var folderCount = 0
        var partial = false
        queue.add(Pending(root, "", 0))
        while (queue.isNotEmpty()) {
            checkpoint()
            if (folderCount >= MAX_FOLDERS || result.size >= MAX_ITEMS) { partial = true; break }
            val next = queue.removeFirst()
            if (!visited.add(next.folder.id)) { partial = true; continue }
            if (next.depth > MAX_DEPTH) { partial = true; continue }
            folderCount++
            val listing = try { WorkspaceDocuments.list(resolver, next.folder, checkpoint) }
            catch (cancel: java.util.concurrent.CancellationException) { throw cancel }
            catch (_: Exception) { partial = true; continue }
            if (listing.truncated) partial = true
            for (doc in listing.files) {
                checkpoint()
                if (result.size >= MAX_ITEMS) { partial = true; break }
                // Paths are comparison/display strings only; never used as document URIs.
                if (doc.name.contains('/') || doc.name.contains('\\') || doc.name == "." || doc.name == ".." ||
                    doc.name.any { it == '\uFFFD' || it.isISOControl() }) { partial = true; continue }
                val path = if (next.path.isEmpty()) doc.name else "${next.path}/${doc.name}"
                result += WorkspaceTreeEntry(path, doc.directory, doc.mime, doc.bytes, doc.modifiedAt)
                if (doc.directory) {
                    val id = doc.id
                    if (id == null || next.depth >= MAX_DEPTH || queue.size >= MAX_FOLDERS) partial = true
                    else queue.add(Pending(WorkspaceFolder(root.tree, id, doc.name), path, next.depth + 1))
                }
            }
        }
        return WorkspaceTreeSnapshot(result, partial)
    }

    fun search(snapshot: WorkspaceTreeSnapshot, query: String, mimeQuery: String, newerThan: Long?): List<WorkspaceTreeEntry> {
        val q = query.trim()
        val mime = mimeQuery.trim()
        return snapshot.entries.filter {
            (q.isEmpty() || it.relativePath.contains(q, ignoreCase = true)) &&
                (mime.isEmpty() || it.mime?.contains(mime, ignoreCase = true) == true) &&
                (newerThan == null || (it.modifiedAt != null && it.modifiedAt >= newerThan))
        }.sortedBy { it.relativePath.lowercase() }
    }

    /**
     * Metadata comparison only. Missing path in a partial snapshot is unknown, and equal size/time
     * never establishes identical content. Duplicate display paths cannot be matched safely.
     */
    fun compare(left: WorkspaceTreeSnapshot, right: WorkspaceTreeSnapshot): List<WorkspaceDiffRow> {
        val a = left.entries.groupBy { it.relativePath }
        val b = right.entries.groupBy { it.relativePath }
        return (a.keys + b.keys).sorted().map { path ->
            val one = a[path].orEmpty()
            val two = b[path].orEmpty()
            val l = one.singleOrNull()
            val r = two.singleOrNull()
            val status = when {
                one.size > 1 || two.size > 1 -> WorkspaceDifference.AMBIGUOUS
                l != null && r == null -> if (right.partial) WorkspaceDifference.UNKNOWN else WorkspaceDifference.LEFT_ONLY
                l == null && r != null -> if (left.partial) WorkspaceDifference.UNKNOWN else WorkspaceDifference.RIGHT_ONLY
                l == null || r == null -> WorkspaceDifference.UNKNOWN
                l.directory != r.directory -> WorkspaceDifference.TYPE_DIFFERENT
                l.directory -> WorkspaceDifference.METADATA_MATCH
                l.bytes == null || r.bytes == null -> WorkspaceDifference.UNKNOWN
                l.bytes != r.bytes -> WorkspaceDifference.SIZE_DIFFERENT
                l.modifiedAt == null || r.modifiedAt == null -> WorkspaceDifference.UNKNOWN
                l.modifiedAt != r.modifiedAt -> WorkspaceDifference.MODIFIED_DIFFERENT
                else -> WorkspaceDifference.METADATA_MATCH
            }
            WorkspaceDiffRow(path, status, l, r)
        }
    }
}

data class TextReview(val originalLines: Int, val editedLines: Int, val unchangedPrefix: Int,
                      val unchangedSuffix: Int, val beforeExcerpt: List<String>, val afterExcerpt: List<String>)
data class TextSearchResult(val matches: Int, val linesShown: List<Pair<Int, String>>)

object WorkspaceTextReview {
    /** Bounded change preview based on exact common prefix/suffix; not a full minimal-edit diff. */
    fun review(original: String, edited: String): TextReview {
        val before = original.lines()
        val after = edited.lines()
        var prefix = 0
        while (prefix < minOf(before.size, after.size) && before[prefix] == after[prefix]) prefix++
        var suffix = 0
        while (suffix < minOf(before.size, after.size) - prefix &&
            before[before.lastIndex - suffix] == after[after.lastIndex - suffix]) suffix++
        return TextReview(before.size, after.size, prefix, suffix,
            before.subList(prefix, before.size - suffix).take(15).map { it.take(250) },
            after.subList(prefix, after.size - suffix).take(15).map { it.take(250) })
    }

    fun search(text: String, query: String): TextSearchResult {
        if (query.isBlank()) return TextSearchResult(0, emptyList())
        val matches = text.lineSequence().mapIndexed { i, line -> (i + 1) to line }
            .filter { it.second.contains(query, ignoreCase = true) }.toList()
        return TextSearchResult(matches.size, matches.take(20).map { (line, value) -> line to value.take(250) })
    }
}
