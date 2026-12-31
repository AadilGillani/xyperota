package com.aadil.novaupdater.core

/**
 * Local identification of previously recorded XyperOTA test downloads.
 * TestApkIndexTest compares every entry with scripts/v15_downloads.json.
 * File hashes cannot establish who signed a file or what is installed.
 * Keep this display-only lookup out of the installer and signer decisions.
 */
internal object TestApkIndex {
    enum class Evidence { MANIFEST, SANDBOX, UPLOAD_ONLY, CONFLICT, UNLISTED }
    data class Result(val evidence: Evidence, val runs: String = "")

    private data class Entry(
        val pkg: String, val bytes: Long, val code: Long, val version: String, val runs: String,
        val uploadOnly: Boolean = false,
    )

    private const val PLAY = "com.aadil.turboenhancer"
    private const val FULL = "com.aadil.turboenhancer.full"

    private const val FULL_SANDBOX = "$FULL.debug"
    private const val PLAY_SANDBOX = "$PLAY.debug"

    // One entry per APK, even if the same file was uploaded in two runs. ZIPs are excluded.
    private val entries = mapOf(
        "fac75177819ea2a3aeda55e5cdaa8662da6c56ff10be97f86bfe77b71ffdb658" to
            Entry(FULL, 78068209L, 15L, "0.9.1", "52100326699"),
        "00cdfe900e1e4db5b1eb0ee221a517fe51bc4fcd56e77c6381f44e9daa86773e" to
            Entry(PLAY, 61672844L, 15L, "0.9.1-play", "52100326699"),
        "b09d13fc564d5f2bb311e69bf972473eab57c48be495228661344c2369afc5d1" to
            Entry(FULL, 78068210L, 17L, "1.5.0-test.2", "52101149610", uploadOnly = true),
        "b4040d4b7bc63e6682997256868d4c461b1e92e88758ddc84d0a3c7b03f58a5d" to
            Entry(PLAY, 61672855L, 17L, "1.5.0-test.2-play", "52101149610"),
        "f8ee23180cfa9405f7832f5806a6cfac4218f3c00aa2f96d592e0e84f55b37a9" to
            Entry(FULL, 78084595L, 17L, "1.5.0-test.2", "52172426953"),
        "99c62c0c0cdc1249caa990bb4a87b94d0ae99766c0a78f338c4ab8c21d5deed8" to
            Entry(PLAY, 61689242L, 17L, "1.5.0-test.2-play", "52172426953"),
        "1afb36d3762457447226714a7c337d75947c6e40ed818afdb3e5fe16329be2e6" to
            Entry(PLAY, 61607305L, 15L, "0.9.1-play", "52266871543"),
        "009d734f7f7f7692b71b3124e2331c869f4f074f3a5972d918af727399a2fabf" to
            Entry(FULL, 78002677L, 15L, "0.9.1", "52266871543"),
        "3829307e4b2cf5c3a8ed2488ecba9ae2133c005ce4a4944fb9c7b73efac5285e" to
            Entry(FULL, 78002673L, 16L, "0.9.2", "52009029545"),
        "5aea50996d2f04d297613f7afb0dfa9956ea220a346f78cab9ab64b20eb7168d" to
            Entry(PLAY, 61607323L, 16L, "0.9.2-play", "52009029545"),
        "d1e46c91ba3d677b51a8180e0cb88f1c70ce50c5fd65b5ceb6da956e8a6df1af" to
            Entry(FULL, 78068206L, 17L, "1.5.0-test.2", "52172252615, 52172236710"),
        "76ffae02aa3ace93b4338055374b15e0bf0dbabfbc3925ba508e8b0a63c1cb0e" to
            Entry(PLAY, 61672853L, 17L, "1.5.0-test.2-play", "52172252615, 52172236710"),
        "6131c76d2ae00d9f609c50b966b76fc3ed604c605680b9f4925a34e063ae652a" to
            Entry(FULL, 79776745L, 18L, "1.5.0-test.3", "52622123236"),
        "77b895bbee549d70890ec69329733458555c66caba094bfedd37f8e72069f851" to
            Entry(PLAY, 63364997L, 18L, "1.5.0-test.3-play", "52622123236"),
        "049ca211697c7f10821ef6c78aba02b46aa0ad423a68603530f88506bdf4bb9f" to
            Entry(FULL_SANDBOX, 82839856L, 30L, "2.0.0-alpha.11-debug", "52861962868"),
        "cfd534d00f5413e839c9023b702dff735129d517d1cb16a6d37b210c735c834e" to
            Entry(PLAY_SANDBOX, 66411691L, 30L, "2.0.0-alpha.11-play-debug", "52861962868"),
    )

    val size: Int get() = entries.size

    fun identify(report: InspectorReport): Result? {
        val picked = report.picked ?: return null
        val app = report.analysis
        // Keep these separate IDs out of the production upgrade policy.
        val sandbox = app.packageName == FULL_SANDBOX || app.packageName == PLAY_SANDBOX
        if (!sandbox && !XyperUpgrade.isEdition(app.packageName)) return null
        val part = report.parts.singleOrNull() ?: return null
        val entry = entries[picked.fileSha256.lowercase()] ?: return Result(Evidence.UNLISTED)
        if (entry.pkg != app.packageName || entry.bytes != report.totalBytes || part.bytes != entry.bytes ||
            entry.code != app.versionCode || entry.version != app.versionName
        ) return Result(Evidence.CONFLICT)
        if (sandbox) return Result(Evidence.SANDBOX, entry.runs)
        return Result(if (entry.uploadOnly) Evidence.UPLOAD_ONLY else Evidence.MANIFEST, entry.runs)
    }
}
