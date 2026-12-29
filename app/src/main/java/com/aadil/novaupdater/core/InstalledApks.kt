package com.aadil.novaupdater.core

/**
 * Snapshot of Android's reported installed base and split metadata for an XyperOTA update.
 * Never open these paths, write them to disk, or include them in diagnostic messages.
 * This detects layout and revision changes. It does not hash the installed files.
 */
internal class InstalledApks private constructor(
    private val base: Part,
    private val splits: Map<String, Part>,
) {
    private data class Part(val path: String, val revision: Int)

    override fun equals(other: Any?) =
        other is InstalledApks && base == other.base && splits == other.splits

    override fun hashCode() = 31 * base.hashCode() + splits.hashCode()
    override fun toString() = "InstalledApks(splitCount=${splits.size})"

    companion object {
        private const val ERROR = "Cannot verify the installed APK layout. Repeat the update check."

        /** Names and paths are paired by index, as are package split names and revisions. */
        fun snapshot(
            basePath: String?, baseRevision: Int,
            appNames: Array<out String?>?, paths: Array<out String?>?,
            packageNames: Array<out String?>?, revisions: IntArray?,
        ): InstalledApks {
            val seen = hashSetOf<String>()
            fun checkedPath(path: String?): String {
                require(path != null && path.startsWith("/") && path.length > 1 && seen.add(path)) { ERROR }
                return path
            }
            val base = Part(checkedPath(basePath), baseRevision)
            val names = appNames.orEmpty()
            val files = paths.orEmpty()
            val keys = packageNames.orEmpty()
            val codes = revisions ?: intArrayOf()
            require(names.size == files.size && keys.size == codes.size && names.size == keys.size) { ERROR }
            val byName = mutableMapOf<String, Int>()
            for (i in keys.indices) {
                val name = keys[i]
                require(!name.isNullOrBlank() && byName.put(name, codes[i]) == null) { ERROR }
            }
            val parts = mutableMapOf<String, Part>()
            for (i in names.indices) {
                val name = names[i]
                require(!name.isNullOrBlank()) { ERROR }
                val code = requireNotNull(byName.remove(name)) { ERROR }
                parts[name] = Part(checkedPath(files[i]), code)
            }
            return InstalledApks(base, parts)
        }
    }
}
