package com.aadil.novaupdater.core

/** Offline comparison of current certificate metadata, independent of Android's update checks. */
internal object SignerReference {
    // Public test builds 42, 0.9.2 and Batch 1 use this developer test certificate.
    // Never treat a copy signed with it as a verified production release.
    const val TEST_CERT = "18aced967bf88af2eb33cbb873a22913598d4de15543271bcf4dc829e6f3468f"

    /** One complete set of simultaneous signers for a package, with a reviewed source. */
    data class Record(val digests: Set<String>, val source: String)

    // Empty until package-specific production records and their provenance have been reviewed.
    private val trusted: Map<String, Record> = emptyMap()
    private val plain = Regex("[0-9a-fA-F]{64}")
    private val separated = Regex("(?:[0-9a-fA-F]{2}:){31}[0-9a-fA-F]{2}")

    private fun normalized(digests: Collection<String>): Set<String>? {
        if (digests.isEmpty()) return null
        // Keep insertion order for rotation histories. Never collapse a repeated certificate.
        val result = linkedSetOf<String>()
        for (digest in digests) {
            if (!plain.matches(digest) && !separated.matches(digest)) return null
            if (!result.add(digest.replace(":", "").lowercase())) return null
        }
        return result
    }

    /**
     * Normalize only for comparison. Keep the report's original fingerprints for display.
     * A single-signer history must end with the reported current certificate. A set of
     * simultaneous signers has no ordered history. Reject ambiguous evidence in either form.
     */
    internal fun validated(report: CertificateReport): CertificateReport? {
        if (report.unknown) return null
        val current = normalized(report.currentSigners)?.toList() ?: return null
        if (report.multipleSigners) {
            if (current.size < 2 || report.rotationHistory.isNotEmpty()) return null
            return report.copy(currentSigners = current)
        }
        val history = normalized(report.rotationHistory)?.toList() ?: return null
        if (current.singleOrNull() != history.last()) return null
        return report.copy(currentSigners = current, rotationHistory = history)
    }

    enum class Result(val message: String) {
        MISSING("Unknown — current signer details are missing or incomplete."),
        TEST("Includes the public XyperOTA test certificate. This does not identify an official release."),
        UNLISTED("Unknown — no trusted signer record for this package."),
        MATCH("Current signer set matches the reference for this package."),
        DIFFERENT("Current signer set differs from the reference. Check the source of this APK."),
    }

    fun compare(
        packageName: String,
        certificates: CertificateReport,
        records: Map<String, Record> = trusted,
    ): Result {
        val current = validated(certificates)?.currentSigners?.toSet() ?: return Result.MISSING
        if (TEST_CERT in current) return Result.TEST
        val record = records[packageName] ?: return Result.UNLISTED
        if (packageName.isBlank() || record.source.isBlank()) return Result.UNLISTED
        val expected = normalized(record.digests) ?: return Result.UNLISTED
        if (TEST_CERT in expected) return Result.UNLISTED
        return if (current == expected) Result.MATCH else Result.DIFFERENT
    }
}
