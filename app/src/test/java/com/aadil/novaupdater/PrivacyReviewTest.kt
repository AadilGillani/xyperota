package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import com.aadil.novaupdater.tools.PermissionAudit
import com.aadil.novaupdater.tools.auditGrants
import org.junit.Assert.*
import org.junit.Test

/** Report-only checks using the same permission groups and component rules as the app. */
class PrivacyReviewTest {
    private val camera = "android.permission.CAMERA"
    private val audio = "android.permission.RECORD_AUDIO"
    private val coarse = "android.permission.ACCESS_COARSE_LOCATION"
    private val fine = "android.permission.ACCESS_FINE_LOCATION"
    private val special = "android.permission.SYSTEM_ALERT_WINDOW"
    private val component = "com.adjust.sdk.AdjustReceiver"
    private val hint = DexHint("Adjust", "com.adjust.sdk", "com.adjust.sdk.Other", "classes.dex")
    private val other = DexHint("Branch", "io.branch", "io.branch.Main", "classes2.dex")
    private val complete = DexScan(2, 2, 8, listOf(hint, other))

    private fun report(
        grants: Map<String, Boolean?> = emptyMap(),
        components: Set<String> = setOf("example.Main"),
        file: PickedApkEvidence? = null,
    ): InspectorReport {
        val analysis = AppAnalysis(
            packageName = "example.app", versionName = "v", versionCode = 1,
            targetSdk = 35, minSdk = 28, abis = emptySet(), nativeLibs = emptySet(),
            activities = components, services = emptySet(), receivers = emptySet(), providers = emptySet(),
            permissions = grants.keys, trackers = Trackers.detect(components), frameworks = emptySet(),
        )
        val risks = grants.mapNotNull { (name, granted) ->
            val details = PermissionAudit.explain(name) ?: return@mapNotNull null
            PermissionRisk(name, details.first, details.second, granted)
        }
        return InspectorReport(
            analysis, "fixture", emptyList(), 0, risks, InspectorLogic.trackerMatches(components),
            InspectorLogic.signingEvidence(false, null), file, "",
        )
    }

    private fun file(scan: DexScan?) = PickedApkEvidence("ab".repeat(32), null, scan)

    @Test fun twoIndependentSignalsHaveFourOutcomes() {
        val request = mapOf(camera to false)
        assertEquals(0, report().privacyReview().points)
        assertEquals(1, report(request).privacyReview().points)
        assertEquals(1, report(components = setOf(component)).privacyReview().points)
        assertEquals(2, report(request, setOf(component)).privacyReview().points)
    }

    @Test fun permissionGroupsAreNotGrantCounts() {
        val r = report(mapOf(fine to true, coarse to false, camera to true)).privacyReview()
        assertEquals(2, r.requestedGroups)
        assertEquals(3, r.monitoredRequests)
        assertEquals(2, r.grantFlags)
        assertEquals(1, r.points)
    }

    @Test fun oneGrantChangeDoesNotRewriteTheRequestScore() {
        val yes = report(mapOf(camera to true)).privacyReview()
        val no = report(mapOf(camera to false)).privacyReview()
        assertEquals(yes.points, no.points)
        assertEquals(1, yes.grantFlags)
        assertEquals(0, no.grantFlags)
    }

    @Test fun specialAccessIsNotCountedAsARuntimeGrant() {
        val r = report(mapOf(special to true, audio to false)).privacyReview()
        assertEquals(2, r.requestedGroups)
        assertEquals(1, r.monitoredRequests)
        assertEquals(0, r.grantFlags)
    }

    @Test fun missingAndConflictingFlagsNeverBecomeDenials() {
        val missing = report(mapOf(camera to null, audio to false))
        assertNull(missing.privacyReview().grantFlags)
        val base = report(mapOf(camera to true))
        val conflict = base.permissionRisks.single().copy(granted = false)
        assertNull(base.copy(permissionRisks = base.permissionRisks + conflict).privacyReview().grantFlags)
    }

    @Test fun pickedApkCannotInheritGrantsEvenIfProvided() {
        val result = report(mapOf(camera to true), file = file(complete)).privacyReview()
        assertTrue(result.pickedFile)
        assertEquals(2, result.points)
        assertNull(result.grantFlags)
    }

    @Test fun componentAndClassMatchesAreDeduplicatedByLabel() {
        val components = setOf(component, "com.adjust.sdk.Other", "io.branch.Activity")
        val r = report(components = components, file = file(complete)).privacyReview()
        assertEquals(2, r.sdkLabels)
        assertEquals(1, r.points)
    }

    @Test fun multipleRulesForTheSameSdkContributeOnce() {
        val components = setOf("com.unity3d.services.Foo", "com.unity3d.ads.Bar")
        assertEquals(1, report(components = components).privacyReview().sdkLabels)
    }

    @Test fun unreadableOrPartialApkRetainsHintsWithoutANumericScore() {
        for (scan in listOf(null, DexScan(0, 0, 0, emptyList()), DexScan(2, 0, 0, emptyList()),
            DexScan(2, 1, 8, listOf(hint)))) {
            val r = report(mapOf(audio to null), setOf(component), file(scan)).privacyReview()
            assertEquals(1, r.sdkLabels)
            assertEquals(1, r.requestedGroups)
            assertNull(r.points)
        }
    }

    @Test fun absentComponentsDoNotProduceAReassuringZero() {
        assertNull(report(components = emptySet()).privacyReview().points)
        val picked = report(components = emptySet(), file = file(complete)).privacyReview()
        assertNull(picked.points)
        assertEquals(2, picked.sdkLabels)
    }

    @Test fun incompletePermissionMappingWithholdsScore() {
        val original = report(mapOf(camera to true))
        val incomplete = original.copy(permissionRisks = emptyList()).privacyReview()
        assertNull(incomplete.points)
        assertNull(incomplete.grantFlags)
    }

    @Test fun ordinaryPermissionAndSimilarPrefixDoNotInflateScore() {
        val result = report(mapOf("android.permission.INTERNET" to true), setOf("com.adjust.sdkx.Screen"),
            file(complete.copy(matches = emptyList()))).privacyReview()
        assertEquals(0, result.requestedGroups)
        assertEquals(0, result.sdkLabels)
        assertEquals(0, result.points)
    }

    @Test fun duplicateFlagsNeverBecomeALastEntryWinsGrantOrDenial() {
        for (flags in listOf(intArrayOf(0, 2), intArrayOf(2, 0), intArrayOf(2, 2))) {
            val names = arrayOf(camera, camera)
            assertNull(permissionGrantFlags(names, flags))
            assertThrows(IllegalArgumentException::class.java) { auditGrants(names, flags) }
        }
    }

    @Test fun grantEvidenceNeedsOneNamePerFlag() {
        assertNull(permissionGrantFlags(arrayOf(camera, null), intArrayOf(2, 2)))
        assertNull(permissionGrantFlags(arrayOf(" "), intArrayOf(0)))
        assertNull(permissionGrantFlags(arrayOf(camera), intArrayOf()))
        assertNull(permissionGrantFlags(null, intArrayOf(0)))
        assertNull(permissionGrantFlags(arrayOf(camera), null))
    }

    @Test fun validFlagsAgreeBetweenInspectorHistoryAndChecklist() {
        val names = arrayOf(camera, audio, "android.permission.INTERNET")
        val flags = intArrayOf(6, 4, 2)
        val inspected = requireNotNull(permissionGrantFlags(names, flags))
        val history = auditGrants(names, flags)
        assertEquals(mapOf(camera to true, audio to false), history)
        assertEquals(history, inspected.filterKeys { it in PermissionAudit.trackedPermissions })
        assertEquals(1, report(inspected).privacyReview().grantFlags)
        assertNull(report(inspected, file = file(complete)).privacyReview().grantFlags)
    }
}
