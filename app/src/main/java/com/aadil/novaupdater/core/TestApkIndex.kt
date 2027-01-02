package com.aadil.novaupdater.core

/**
 * Display only. The selected file's existing SHA-256 identifies recorded bytes, never
 * the installed signer, download source or eligibility for an in-place update.
 */
internal object TestApkIndex {
    enum class Evidence {
        MANIFEST, SANDBOX, UPLOAD_ONLY, ARCHIVED_TEST, ARCHIVED_SANDBOX, ARCHIVED_UNSIGNED,
        CONFLICT, UNLISTED,
    }

    data class Result(val evidence: Evidence, val runs: String = "", val listings: Int = 0)

    // Release metadata alone has no verified package or version. Never infer them from a filename.
    data class Record(
        val evidence: Evidence, val bytes: Long, val listings: Int,
        val pkg: String? = null, val code: Long? = null, val version: String? = null, val runs: String = "",
    )

    private val digest = Regex("[a-fA-F0-9]{64}")

    fun identify(report: InspectorReport): Result? {
        val picked = report.picked ?: return null
        val app = report.analysis
        val separate = app.packageName == "com.aadil.turboenhancer.debug" ||
            app.packageName == "com.aadil.turboenhancer.full.debug"
        if (!separate && !XyperUpgrade.isEdition(app.packageName)) return null
        val part = report.parts.singleOrNull() ?: return null
        val hash = picked.fileSha256
        if (!digest.matches(hash)) return Result(Evidence.UNLISTED)
        val record = recordedApks[hash.lowercase()] ?: return Result(Evidence.UNLISTED)
        if (record.bytes != part.bytes || record.bytes != report.totalBytes) return Result(Evidence.CONFLICT)
        if (record.pkg != null && (record.pkg != app.packageName || record.code != app.versionCode ||
                record.version != app.versionName)) return Result(Evidence.CONFLICT)
        if (record.evidence == Evidence.ARCHIVED_SANDBOX && !separate ||
            record.evidence == Evidence.ARCHIVED_TEST && separate) return Result(Evidence.CONFLICT)
        return Result(record.evidence, record.runs, record.listings)
    }
}
