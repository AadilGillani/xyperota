package com.aadil.novaupdater.core

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.nio.charset.CodingErrorAction
import java.nio.ByteBuffer
import java.nio.CharBuffer

/** A folder within an explicit Android SAF tree. Never constructs a storage filesystem path. */
data class WorkspaceFolder(val tree: Uri, val id: String, val name: String) {
    val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, id)
}
data class WorkspaceCopyResult(val bytes: Long, val sha256: String, val destinationName: String, val sourceRemoved: Boolean, val note: String)
data class WorkspaceStreamEvidence(val bytes: Long, val sha256: String, val crc32: Long)
data class WorkspaceEditSnapshot(val text: String, val sha256: String, val bytes: Int)

object WorkspaceSafety {
    const val MAX_COPY_BYTES = 256L * 1024 * 1024
    const val MAX_TEXT_BYTES = 64 * 1024

    /** A single plain cross-provider document name, not a path. */
    fun validName(name: String): Boolean = name.isNotBlank() && name == name.trim() &&
        name != "." && name != ".." && !name.endsWith(".") &&
        name.toByteArray(Charsets.UTF_8).size <= 255 &&
        name.none { it.isISOControl() || it in "\\/:*?\"<>|" || it == '\uFFFD' }

    fun nameAvailable(name: String, others: List<String>): Boolean =
        validName(name) && others.none { it.equals(name, ignoreCase = true) }

    /** Stream once, checking the actual bytes (not a reported length alone). No writes after the cap. */
    fun copyBytes(input: InputStream, output: OutputStream, maxBytes: Long = MAX_COPY_BYTES,
                  expectedBytes: Long? = null, expectedCrc32: Long? = null,
                  checkpoint: () -> Unit = {}): WorkspaceStreamEvidence {
        require(maxBytes in 1..MAX_COPY_BYTES)
        require(expectedBytes == null || expectedBytes in 0..maxBytes)
        val sha = MessageDigest.getInstance("SHA-256")
        val crc = CRC32()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            checkpoint()
            val n = input.read(buffer)
            checkpoint()
            if (n < 0) break
            require(n > 0) { "Provider returned no data" }
            require(total + n <= maxBytes) { "Transfer size limit reached" }
            output.write(buffer, 0, n)
            sha.update(buffer, 0, n)
            crc.update(buffer, 0, n)
            total += n
        }
        require(expectedBytes == null || total == expectedBytes) { "Source changed length" }
        require(expectedCrc32 == null || crc.value == expectedCrc32) { "Archive entry checksum failed" }
        return WorkspaceStreamEvidence(total, sha.digest().joinToString("") { "%02x".format(it) }, crc.value)
    }

    fun sameEvidence(source: WorkspaceStreamEvidence, target: FileHashes): Boolean =
        source.bytes == target.bytes && source.sha256 == target.sha256

    /** Strict UTF-8 document editor; invalid, NUL-containing or oversized text is not editable. */
    fun editableText(input: InputStream, checkpoint: () -> Unit = {}): WorkspaceEditSnapshot {
        val bytes = ByteArray(MAX_TEXT_BYTES + 1)
        var count = 0
        while (count < bytes.size) {
            checkpoint()
            val n = input.read(bytes, count, bytes.size - count)
            checkpoint()
            if (n < 0) break
            require(n > 0) { "Provider returned no data" }
            count += n
        }
        require(count <= MAX_TEXT_BYTES) { "Text exceeds editor limit" }
        require((0 until count).none { bytes[it] == 0.toByte() }) { "Binary document" }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = decoder.decode(ByteBuffer.wrap(bytes, 0, count)).toString()
        val sha = MessageDigest.getInstance("SHA-256")
        sha.update(bytes, 0, count)
        return WorkspaceEditSnapshot(text, sha.digest().joinToString("") { "%02x".format(it) }, count)
    }

    fun textToSave(text: String): ByteArray {
        require(text.none { it == '\u0000' })
        val encoder = Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val encoded = encoder.encode(CharBuffer.wrap(text))
        require(encoded.remaining() <= MAX_TEXT_BYTES)
        return ByteArray(encoded.remaining()).also { encoded.get(it) }
    }
}

/**
 * Only called after UI explicitly confirms a named operation within selected SAF folders.
 * No overwrite, recursive deletion, component launch, unrestricted path access or permission persistence.
 */
object WorkspaceDocuments {
    private val docColumns = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        DocumentsContract.Document.COLUMN_FLAGS,
    )

    fun root(tree: Uri): WorkspaceFolder {
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && DocumentsContract.isTreeUri(tree))
        return WorkspaceFolder(tree, DocumentsContract.getTreeDocumentId(tree), "Selected folder")
    }

    fun detail(resolver: ContentResolver, uri: Uri): AuditedDocument {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        resolver.query(uri, docColumns, null, null, null)?.use { c ->
            require(c.moveToFirst()) { "Document not available" }
            fun string(key: String): String? = c.getColumnIndex(key).let { if (it < 0 || c.isNull(it)) null else c.getString(it) }
            fun long(key: String): Long? = c.getColumnIndex(key).let { if (it < 0 || c.isNull(it)) null else c.getLong(it) }
            return AuditedDocument(uri, string(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                string(DocumentsContract.Document.COLUMN_DISPLAY_NAME) ?: "Unnamed document",
                string(DocumentsContract.Document.COLUMN_MIME_TYPE),
                long(DocumentsContract.Document.COLUMN_SIZE)?.takeIf { it >= 0 },
                long(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.takeIf { it > 0 },
                long(DocumentsContract.Document.COLUMN_FLAGS)?.toInt())
        } ?: throw IllegalArgumentException("Document is unavailable")
    }

    fun canCreate(folder: AuditedDocument?): Boolean = folder?.directory == true &&
        hasFlag(folder, DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE)
    fun canRename(document: AuditedDocument?): Boolean = hasFlag(document, DocumentsContract.Document.FLAG_SUPPORTS_RENAME)
    fun canDelete(document: AuditedDocument?): Boolean = hasFlag(document, DocumentsContract.Document.FLAG_SUPPORTS_DELETE)
    fun hasFlag(document: AuditedDocument?, flag: Int): Boolean = document?.flags?.let { it and flag != 0 } == true

    fun list(resolver: ContentResolver, folder: WorkspaceFolder, checkpoint: () -> Unit): DirectoryAudit =
        DocumentAudit.list(resolver, folder.tree, folder.id, checkpoint)

    /** Requery selected row; refuse stale identity or metadata before potentially destructive actions. */
    private fun fresh(resolver: ContentResolver, expected: AuditedDocument): AuditedDocument {
        val current = detail(resolver, expected.uri)
        require(expected.id != null && current.id == expected.id && current.name == expected.name &&
            current.mime == expected.mime && current.bytes == expected.bytes && current.modifiedAt == expected.modifiedAt) {
            "Document changed; refresh before trying again"
        }
        return current
    }

    private fun newNameAllowed(resolver: ContentResolver, destination: WorkspaceFolder, name: String,
                               excludeId: String? = null, requireCreate: Boolean = true, checkpoint: () -> Unit): Set<String> {
        require(WorkspaceSafety.validName(name)) { "Choose a valid plain filename or folder name" }
        val parent = detail(resolver, destination.uri)
        require(parent.directory)
        if (requireCreate) require(canCreate(parent)) { "Provider does not allow creating documents here" }
        val listing = list(resolver, destination, checkpoint)
        require(!listing.truncated) { "Folder listing is incomplete; cannot safely check filename conflicts" }
        require(WorkspaceSafety.nameAvailable(name, listing.files.filter { it.id != excludeId }.map { it.name })) {
            "A document with this name already exists; no overwrite"
        }
        return listing.files.mapNotNull { it.id }.toSet()
    }

    private fun requireChild(resolver: ContentResolver, parent: WorkspaceFolder, document: AuditedDocument,
                             checkpoint: () -> Unit) {
        require(document.uri.authority == parent.tree.authority &&
            list(resolver, parent, checkpoint).files.any { it.id == document.id }) { "Document no longer belongs to selected folder" }
    }

    private fun created(resolver: ContentResolver, destination: WorkspaceFolder, mime: String, name: String,
                        existingIds: Set<String>): AuditedDocument {
        val target = DocumentsContract.createDocument(resolver, destination.uri, mime, name)
            ?: throw IllegalArgumentException("Provider could not create a document")
        // Only clean a newly created document on the selected provider, and never an existing source.
        require(target.authority == destination.tree.authority) { "Unexpected document provider" }
        val metadata = detail(resolver, target)
        // Do not write or delete a URI if the provider didn't demonstrably return a new document.
        require(metadata.id != null && metadata.id !in existingIds) { "Provider returned an existing document" }
        require(metadata.name == name && metadata.directory == (mime == DocumentsContract.Document.MIME_TYPE_DIR)) {
            "Provider changed the name or type; no file content written"
        }
        return metadata
    }

    fun createFolder(resolver: ContentResolver, destination: WorkspaceFolder, name: String, checkpoint: () -> Unit): AuditedDocument {
        val existing = newNameAllowed(resolver, destination, name, checkpoint = checkpoint)
        checkpoint()
        return created(resolver, destination, DocumentsContract.Document.MIME_TYPE_DIR, name, existing)
    }

    fun rename(resolver: ContentResolver, parent: WorkspaceFolder, source: AuditedDocument, name: String,
               checkpoint: () -> Unit): AuditedDocument {
        val current = fresh(resolver, source)
        require(canRename(current) && WorkspaceSafety.validName(current.name)) { "Rename not supported for this document" }
        require(current.name != name) { "Name is unchanged" }
        requireChild(resolver, parent, current, checkpoint)
        newNameAllowed(resolver, parent, name, excludeId = current.id, requireCreate = false, checkpoint = checkpoint)
        checkpoint()
        val result = DocumentsContract.renameDocument(resolver, current.uri, name)
            ?: throw IllegalArgumentException("Provider did not rename document")
        return detail(resolver, result)
    }

    /** Regular files only. Android providers may recursively delete even an apparently empty folder. */
    fun delete(resolver: ContentResolver, parent: WorkspaceFolder, source: AuditedDocument, checkpoint: () -> Unit): Boolean {
        val current = fresh(resolver, source)
        require(canDelete(current) && WorkspaceSafety.validName(current.name)) { "Delete not supported for this document" }
        requireChild(resolver, parent, current, checkpoint)
        require(!current.directory) { "Folder deletion is not supported in this workspace" }
        checkpoint()
        return DocumentsContract.deleteDocument(resolver, current.uri)
    }

    /** Create a NEW document, stream once, close, then independently read back and verify. */
    internal fun copyFromStream(resolver: ContentResolver, destination: WorkspaceFolder, name: String, mime: String,
                                input: () -> InputStream?, maxBytes: Long, expectedBytes: Long?,
                                expectedCrc32: Long? = null, protectedSource: AuditedDocument? = null, checkpoint: () -> Unit): Pair<AuditedDocument, WorkspaceStreamEvidence> {
        val existing = newNameAllowed(resolver, destination, name, checkpoint = checkpoint)
        checkpoint()
        val target = created(resolver, destination, mime, name, existing)
        require(protectedSource == null || target.uri.authority != protectedSource.uri.authority ||
            (target.id != protectedSource.id && target.uri != protectedSource.uri)) { "Provider returned the source document" }
        var verified = false
        try {
            val src = input() ?: throw IllegalArgumentException("Source could not be opened")
            val evidence = src.use { from ->
                val dst = resolver.openOutputStream(target.uri, "wt") ?: throw IllegalArgumentException("New document could not be opened")
                dst.use { to -> WorkspaceSafety.copyBytes(from, to, maxBytes, expectedBytes, expectedCrc32, checkpoint) }
            }
            checkpoint()
            val actual = resolver.openInputStream(target.uri)?.use { FileAuditLogic.hash(it, maxBytes, checkpoint) }
                ?: throw IllegalArgumentException("Cannot verify new document")
            require(WorkspaceSafety.sameEvidence(evidence, actual)) { "Readback checksum did not match" }
            verified = true
            return target to evidence
        } finally {
            // Cleanup only this newly created target; source and unrelated files are untouched.
            if (!verified) runCatching { DocumentsContract.deleteDocument(resolver, target.uri) }
        }
    }

    /** Cross-provider file copy; MOVE deletes source only after verified destination and a second source hash. */
    fun copyFile(resolver: ContentResolver, sourceParent: WorkspaceFolder, source: AuditedDocument, destination: WorkspaceFolder, name: String,
                 move: Boolean, maxBytes: Long = WorkspaceSafety.MAX_COPY_BYTES, checkpoint: () -> Unit): WorkspaceCopyResult {
        val current = fresh(resolver, source)
        require(!current.directory && WorkspaceSafety.validName(current.name)) { "Select a regular file" }
        requireChild(resolver, sourceParent, current, checkpoint)
        require(maxBytes in 1..WorkspaceSafety.MAX_COPY_BYTES && (current.bytes == null || current.bytes <= maxBytes))
        if (move) require(canDelete(current)) { "Provider does not allow removing this source" }
        val (target, evidence) = copyFromStream(resolver, destination, name,
            current.mime ?: "application/octet-stream", { resolver.openInputStream(current.uri) },
            maxBytes, current.bytes, protectedSource = current, checkpoint = checkpoint)
        if (!move) return WorkspaceCopyResult(evidence.bytes, evidence.sha256, target.name, false, "Copy saved and verified.")
        // If a source changed during transfer or could not be re-read, keep BOTH files.
        val removed = try {
            checkpoint()
            val unchanged = fresh(resolver, current)
            require(unchanged.bytes != null && unchanged.modifiedAt != null) { "Source metadata is insufficient to safely remove it" }
            val secondRead = resolver.openInputStream(unchanged.uri)?.use { FileAuditLogic.hash(it, maxBytes, checkpoint) }
            if (secondRead == null || !WorkspaceSafety.sameEvidence(evidence, secondRead)) false
            else {
                fresh(resolver, current)
                requireChild(resolver, sourceParent, current, checkpoint)
                checkpoint()
                DocumentsContract.deleteDocument(resolver, current.uri)
            }
        } catch (cancel: java.util.concurrent.CancellationException) {
            // Destination is verified; never delete source when the operation was cancelled before deletion.
            throw cancel
        } catch (_: Exception) { false }
        return WorkspaceCopyResult(evidence.bytes, evidence.sha256, target.name, removed,
            if (removed) "Move copied and verified; provider confirmed source deletion."
            else "Copy saved and verified, but source was retained. No deletion confirmed.")
    }

    fun hashDocument(resolver: ContentResolver, document: AuditedDocument, checkpoint: () -> Unit): FileHashes {
        val source = fresh(resolver, document)
        require(!source.directory && (source.bytes == null || source.bytes <= FileAuditLogic.MAX_HASH_BYTES))
        return resolver.openInputStream(source.uri)?.use { FileAuditLogic.hash(it, checkpoint = checkpoint) }
            ?: throw IllegalArgumentException("Cannot read document")
    }

    fun readEditor(resolver: ContentResolver, document: AuditedDocument, checkpoint: () -> Unit): WorkspaceEditSnapshot {
        val source = fresh(resolver, document)
        require(!source.directory && FileAuditLogic.allowsTextPreview(source.mime, source.name)) { "Select a UTF-8 text document" }
        return resolver.openInputStream(source.uri)?.use { WorkspaceSafety.editableText(it, checkpoint) }
            ?: throw IllegalArgumentException("Cannot open document")
    }

    fun readHex(resolver: ContentResolver, document: AuditedDocument, checkpoint: () -> Unit): HexSnapshot {
        val source = fresh(resolver, document)
        require(!source.directory) { "Select a regular document" }
        return resolver.openInputStream(source.uri)?.use { WorkspaceReadOnly.hexPreview(it, checkpoint) }
            ?: throw IllegalArgumentException("Cannot read document")
    }

    /** Save a reviewed new copy. Never truncate, overwrite or rename the original document. */
    fun saveTextCopy(resolver: ContentResolver, destination: WorkspaceFolder, name: String, text: String,
                     checkpoint: () -> Unit): WorkspaceCopyResult {
        val bytes = WorkspaceSafety.textToSave(text)
        val (target, evidence) = copyFromStream(resolver, destination, name, "text/plain",
            { bytes.inputStream() }, WorkspaceSafety.MAX_TEXT_BYTES.toLong(), bytes.size.toLong(), checkpoint = checkpoint)
        return WorkspaceCopyResult(evidence.bytes, evidence.sha256, target.name, false, "Text copy saved and verified.")
    }
}
