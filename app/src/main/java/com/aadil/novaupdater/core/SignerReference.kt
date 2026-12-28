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
        val result = mutableSetOf<String>()
        for (digest in digests) {
            if (!plain.matches(digest) && !separated.matches(digest)) return null
            if (!result.add(digest.replace(":", "").lowercase())) return null
        }
        return result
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
        if (certificates.unknown) return Result.MISSING
        val current = normalized(certificates.currentSigners) ?: return Result.MISSING
        if (certificates.multipleSigners != (current.size > 1)) return Result.MISSING
        if (TEST_CERT in current) return Result.TEST
        val record = records[packageName] ?: return Result.UNLISTED
        if (packageName.isBlank() || record.source.isBlank()) return Result.UNLISTED
        val expected = normalized(record.digests) ?: return Result.UNLISTED
        if (TEST_CERT in expected) return Result.UNLISTED
        return if (current == expected) Result.MATCH else Result.DIFFERENT
    }
}
