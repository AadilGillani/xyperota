package com.aadil.novaupdater.core

import com.aadil.novaupdater.tools.PermissionAudit

/**
 * A review checklist, not a probability or a verdict. Each of the two evidence
 * sources contributes at most one point. Repeated components, permissions in one
 * group and matching the same SDK through DEX cannot inflate the priority.
 */
internal data class PrivacyReview(
    val requestedGroups: Int,
    val sdkLabels: Int,
    val pickedFile: Boolean,
    val completeForScope: Boolean,
    val monitoredRequests: Int,
    val grantFlags: Int?,
) {
    val points: Int? get() {
        if (!completeForScope) return null
        return (if (requestedGroups > 0) 1 else 0) + (if (sdkLabels > 0) 1 else 0)
    }
}

/** Reuse the inspector's existing results. No scans, file reads, history writes or network. */
internal fun InspectorReport.privacyReview(): PrivacyReview {
    val componentEvidence = with(analysis) {
        activities.isNotEmpty() || services.isNotEmpty() || providers.isNotEmpty() || receivers.isNotEmpty()
    }
    val scan = picked?.dexScan
    val declared = analysis.permissions.filter { PermissionAudit.explain(it) != null }.toSet()
    val scopeComplete = componentEvidence && declared == permissionRisks.map { it.permission }.toSet() &&
        (picked == null || (scan != null && scan.found > 0 && scan.scanned == scan.found))
    val labels = trackerMatches.mapTo(mutableSetOf()) { it.label }
    scan?.matches?.mapTo(labels) { it.label }

    // Only report Android grant flags for the same monitored permissions as #51.
    // A file has declarations only. Special access such as overlay is outside this count.
    val monitored = permissionRisks.filter { it.permission in PermissionAudit.trackedPermissions }
    val names = monitored.map { it.permission }.toSet()
    val known = picked == null && monitored.all { it.granted != null } && names.size == monitored.size &&
        names == analysis.permissions.intersect(PermissionAudit.trackedPermissions)
    return PrivacyReview(
        requestedGroups = permissionRisks.map { it.title }.distinct().size,
        sdkLabels = labels.size,
        pickedFile = picked != null,
        completeForScope = scopeComplete,
        monitoredRequests = names.size,
        grantFlags = if (known) monitored.count { it.granted == true } else null,
    )
}
