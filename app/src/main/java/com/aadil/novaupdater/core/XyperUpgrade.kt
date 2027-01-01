package com.aadil.novaupdater.core

/**
 * One conservative rule for XyperOTA's own single-APK, in-place updates.
 * History overlap can still inform Android's general installer checks for other apps.
 * Passing this comparison does not authenticate a publisher or promise installation.
 */
internal enum class XyperUpgrade {
    NO_BASELINE, NEED_SINGLE_APK, UNKNOWN_SIGNER, CHANGED_SIGNER, NOT_NEWER, MATCH;

    companion object {
        fun isEdition(pkg: String): Boolean =
            pkg == "com.aadil.turboenhancer" || pkg == "com.aadil.turboenhancer.full"

        // Sandbox packages cannot identify a production download. Compare an installed
        // sandbox only with its own update, leaving the first side-by-side install alone.
        fun needsLocalReview(pkg: String, installed: Boolean): Boolean =
            isEdition(pkg) || (installed &&
                (pkg == "com.aadil.turboenhancer.debug" || pkg == "com.aadil.turboenhancer.full.debug"))

        fun assess(
            pkg: String, parts: Int, candidateCode: Long, installedCode: Long?, relation: SignerRelation,
        ): XyperUpgrade? = when {
            !needsLocalReview(pkg, installedCode != null) -> null
            installedCode == null || installedCode <= 0 -> NO_BASELINE
            parts != 1 -> NEED_SINGLE_APK
            relation == SignerRelation.UNKNOWN -> UNKNOWN_SIGNER
            relation != SignerRelation.SAME -> CHANGED_SIGNER
            candidateCode <= installedCode -> NOT_NEWER
            else -> MATCH
        }
    }
}

// An installed-only report has no selected file to compare.
internal val InspectorReport.xyperUpgrade: XyperUpgrade?
    get() = picked?.let { file ->
        XyperUpgrade.assess(
            analysis.packageName, parts.size, analysis.versionCode, file.installed?.versionCode,
            InspectorLogic.signerRelation(certificates, file.installed?.certificates),
        )
    }
