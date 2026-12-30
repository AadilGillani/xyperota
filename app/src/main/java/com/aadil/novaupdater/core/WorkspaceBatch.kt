package com.aadil.novaupdater.core

data class BatchName(val id: String, val name: String, val bytes: Long? = null)
enum class BatchNameStatus(val label: String) {
    READY("Ready"), UNCHANGED("Unchanged"), INVALID("Invalid name"), CONFLICT("Existing or duplicate target"), LIMIT("Batch limit reached")
}
data class BatchNameRow(val id: String, val oldName: String, val newName: String, val status: BatchNameStatus)
enum class BatchRenameMode { LITERAL, NUMBERED }
data class BatchResult(val name: String, val success: Boolean, val detail: String)

/** Deterministic plan; never writes. No regex execution or temporary names that overwrite existing files. */
object WorkspaceBatch {
    const val MAX_FILES = 20
    const val MAX_TOTAL_COPY_BYTES = 512L * 1024 * 1024

    fun extension(name: String): String? {
        val i = name.lastIndexOf('.')
        return if (i > 0 && i < name.lastIndex) name.substring(i + 1).lowercase() else null
    }

    /** Keep unique IDs in the caller's visible order. Batch actions never include unseen rows. */
    fun selectVisible(current: Set<String>, visible: List<String>, invert: Boolean): Set<String> {
        val chosen = if (invert) visible.filterNot { it in current } else visible
        return chosen.distinct().take(MAX_FILES).toSet()
    }

    private fun replaceLiteral(text: String, find: String, replace: String): String =
        if (find.isEmpty()) text else text.replace(find, replace)

    fun renamePlan(selected: List<BatchName>, siblings: List<BatchName>, mode: BatchRenameMode,
                   find: String = "", replace: String = "", prefix: String = "", start: Int = 1): List<BatchNameRow> {
        if (selected.size > MAX_FILES || selected.map { it.id }.distinct().size != selected.size) {
            return selected.take(MAX_FILES).map { BatchNameRow(it.id, it.name, it.name, BatchNameStatus.LIMIT) }
        }
        val candidates = selected.mapIndexed { index, file ->
            val next = if (mode == BatchRenameMode.LITERAL) replaceLiteral(file.name, find, replace)
                else {
                    val ext = extension(file.name)?.let { "." + file.name.substringAfterLast('.') } ?: ""
                    if (start !in 0..999999 || start + index > 999999) "" else
                        prefix + (start + index).toString().padStart(3, '0') + ext
                }
            file to next
        }
        val duplicates = candidates.groupingBy { it.second.lowercase() }.eachCount()
        return candidates.map { (file, next) ->
            val status = when {
                !WorkspaceSafety.validName(next) -> BatchNameStatus.INVALID
                next == file.name -> BatchNameStatus.UNCHANGED
                // No chaining or overwrites, even when another selected source is scheduled to move away.
                duplicates[next.lowercase()] != 1 || siblings.any { it.id != file.id && it.name.equals(next, true) } -> BatchNameStatus.CONFLICT
                else -> BatchNameStatus.READY
            }
            BatchNameRow(file.id, file.name, next, status)
        }
    }

    fun transferPlan(selected: List<BatchName>, destinationNames: List<String>): List<BatchNameRow> {
        if (selected.size > MAX_FILES || selected.map { it.id }.distinct().size != selected.size)
            return selected.take(MAX_FILES).map { BatchNameRow(it.id, it.name, it.name, BatchNameStatus.LIMIT) }
        var total = 0L
        var exceeds = false
        for (item in selected) {
            val bytes = item.bytes
            if (bytes == null) { exceeds = true; break }
            if (bytes < 0 || bytes > WorkspaceSafety.MAX_COPY_BYTES || bytes > MAX_TOTAL_COPY_BYTES - total) {
                exceeds = true; break
            }
            total += bytes
        }
        val duplicates = selected.groupingBy { it.name.lowercase() }.eachCount()
        return selected.map { file ->
            val status = when {
                exceeds -> BatchNameStatus.LIMIT
                !WorkspaceSafety.validName(file.name) -> BatchNameStatus.INVALID
                duplicates[file.name.lowercase()] != 1 || destinationNames.any { it.equals(file.name, true) } -> BatchNameStatus.CONFLICT
                else -> BatchNameStatus.READY
            }
            BatchNameRow(file.id, file.name, file.name, status)
        }
    }

    fun canExecute(plan: List<BatchNameRow>): Boolean =
        plan.any { it.status == BatchNameStatus.READY } && plan.all { it.status == BatchNameStatus.READY || it.status == BatchNameStatus.UNCHANGED }

    /** Emit every completed result before moving on. Cancellation halts the queue and is never treated as success. */
    suspend fun runQueue(plan: List<BatchNameRow>, checkpoint: () -> Unit,
                         progress: (Int, Int, String) -> Unit,
                         completed: (BatchResult) -> Unit,
                         execute: suspend (BatchNameRow) -> BatchResult) {
        require(plan.size <= MAX_FILES && canExecute(plan))
        val work = plan.filter { it.status == BatchNameStatus.READY }
        for ((i, row) in work.withIndex()) {
            checkpoint()
            progress(i + 1, work.size, row.oldName)
            val outcome = try { execute(row) }
                catch (cancel: java.util.concurrent.CancellationException) { throw cancel }
                catch (_: Exception) { BatchResult(row.oldName, false, "Provider rejected the operation or a safety check failed.") }
            completed(outcome)
            checkpoint()
        }
    }
}
