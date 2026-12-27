package com.aadil.novaupdater

import com.aadil.novaupdater.core.InspectorLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch 1 offline inspector: pure-logic checks. No device, no network, no installer calls. */
class ApkInspectorTest {

    @Test
    fun trackerMatchReportsComponentAndRule() {
        val matches = InspectorLogic.trackerMatches(
            listOf("com.adjust.sdk.AdjustReceiver", "com.example.app.MainActivity")
        )
        assertEquals(1, matches.size)
        assertEquals("Adjust", matches[0].label)
        assertEquals("com.adjust.sdk.AdjustReceiver", matches[0].component)
        assertEquals("com.adjust.sdk", matches[0].rule)
    }

    @Test
    fun trackerRuleNeedsPackageBoundary() {
        // Look-alike packages must not match: false positives would scare users wrongly.
        val matches = InspectorLogic.trackerMatches(
            listOf("com.adjust.sdkx.Foo", "com.adjustsdk.Bar", "io.branchy.Baz")
        )
        assertTrue(matches.isEmpty())
    }

    @Test
    fun emptyTrackerResultIsJustEmpty() {
        assertTrue(InspectorLogic.trackerMatches(emptyList()).isEmpty())
        assertTrue(InspectorLogic.trackerMatches(listOf("com.example.app.MainActivity")).isEmpty())
    }

    @Test
    fun sensitivePermissionsAreExplained() {
        assertNotNull(InspectorLogic.explainPermission("android.permission.CAMERA"))
        assertNotNull(InspectorLogic.explainPermission("android.permission.ACCESS_FINE_LOCATION"))
        assertNotNull(InspectorLogic.explainPermission("android.permission.READ_SMS"))
        assertNull(InspectorLogic.explainPermission("android.permission.INTERNET"))
        assertNull(InspectorLogic.explainPermission("android.permission.VIBRATE"))
    }

    @Test
    fun signerComparisonNeverGuesses() {
        val a = setOf("AA:BB")
        val b = setOf("CC:DD")
        assertTrue(InspectorLogic.compareSigners(a, a).startsWith("Same signer"))
        assertTrue(InspectorLogic.compareSigners(a, b).startsWith("Different signer"))
        assertTrue(InspectorLogic.compareSigners(a, null).startsWith("Unknown"))
        assertTrue(InspectorLogic.compareSigners(emptySet(), a).startsWith("Unknown"))
        assertTrue(
            InspectorLogic.compareSigners(setOf("AA:BB", "CC:DD"), a).startsWith("Shares a signer")
        )
    }

    @Test
    fun oversizedFilesAreRefused() {
        assertFalse(InspectorLogic.isOversized(1024))
        assertFalse(InspectorLogic.isOversized(InspectorLogic.MAX_APK_BYTES))
        assertTrue(InspectorLogic.isOversized(InspectorLogic.MAX_APK_BYTES + 1))
    }

    @Test
    fun byteFormatting() {
        assertEquals("512 B", InspectorLogic.formatBytes(512))
        assertEquals("1.0 KB", InspectorLogic.formatBytes(1024))
        assertEquals("1.0 MB", InspectorLogic.formatBytes(1024 * 1024))
    }

    @Test
    fun officialVerifierIsUnknownWithoutRecordOrEvidence() {
        assertTrue(InspectorLogic.verifyOfficial(emptySet(), setOf("aa")).startsWith("Unknown"))
        assertTrue(InspectorLogic.verifyOfficial(setOf("aa"), null).startsWith("Unknown"))
        assertTrue(InspectorLogic.verifyOfficial(setOf("aa"), emptySet()).startsWith("Unknown"))
    }

    @Test
    fun officialVerifierMatchesAndRejectsExactSets() {
        assertEquals("Matches the official signer on record.",
            InspectorLogic.verifyOfficial(setOf("aa"), setOf("aa")))
        assertTrue(InspectorLogic.verifyOfficial(setOf("bb"), setOf("aa")).startsWith("Does not match"))
        // A partial overlap is not a match for an official signer.
        assertTrue(InspectorLogic.verifyOfficial(setOf("aa", "bb"), setOf("aa")).startsWith("Does not match"))
    }

    @Test
    fun trackerSummaryNeverClaimsTrackerFree() {
        assertTrue(InspectorLogic.trackerSummary(null, emptyList()).startsWith("Unknown"))
        assertTrue(InspectorLogic.trackerSummary(emptyList(), emptyList()).startsWith("Unknown"))
        val none = InspectorLogic.trackerSummary(listOf("com.example.Main"), emptyList())
        assertTrue(none.contains("does not prove"))
        assertFalse(none.contains("tracker-free.") && !none.contains("does not prove"))
    }

    @Test
    fun trackerSummaryListsDistinctLabels() {
        val names = listOf("com.adjust.sdk.AdjustReceiver", "com.adjust.sdk.Other", "io.branch.Foo")
        val matches = InspectorLogic.trackerMatches(names)
        val text = InspectorLogic.trackerSummary(names, matches)
        assertEquals("2 known tracker SDK hint(s): Adjust, Branch.", text)
    }
}
