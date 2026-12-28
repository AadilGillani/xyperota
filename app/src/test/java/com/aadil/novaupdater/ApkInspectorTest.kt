package com.aadil.novaupdater

import com.aadil.novaupdater.core.InspectorLogic
import com.aadil.novaupdater.core.SignerReference
import com.aadil.novaupdater.core.SignerReference.Record
import com.aadil.novaupdater.core.SignerReference.Result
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

    private fun lineage(vararg digests: String) = InspectorLogic.signingEvidence(false, digests.toList())
    private fun concurrent(vararg digests: String) = InspectorLogic.signingEvidence(true, digests.toList())

    @Test
    fun currentSignerMatchesAfterRotation() {
        val installed = lineage("A", "B")
        assertEquals(listOf("B"), installed.currentSigners)
        assertEquals(listOf("A", "B"), installed.rotationHistory)
        assertTrue(InspectorLogic.compareSigners(lineage("B"), installed).startsWith("Same signer"))
    }

    @Test
    fun formerSignerAloneIsNotACurrentMatch() {
        val result = InspectorLogic.compareSigners(lineage("A"), lineage("A", "B"))
        assertTrue(result.startsWith("Different signer"))
        assertFalse(result.contains("would refuse"))
    }

    @Test
    fun rotatedArchiveDoesNotPredictInstallOutcome() {
        val result = InspectorLogic.compareSigners(lineage("A", "B"), lineage("A"))
        assertTrue(result.startsWith("Different signer"))
        assertFalse(result.contains("would refuse"))
    }

    @Test
    fun independentLineagesCanHaveTheSameCurrentKey() {
        val result = InspectorLogic.compareSigners(lineage("A", "B", "C"), lineage("C"))
        assertTrue(result.startsWith("Same signer"))
    }

    @Test
    fun multipleSignersAreComparedAsASet() {
        val installed = concurrent("A", "B")
        assertTrue(installed.rotationHistory.isEmpty())
        assertTrue(InspectorLogic.compareSigners(concurrent("B", "A"), installed).startsWith("Same signer"))
    }

    @Test
    fun partialOverlapIsNotAnExactMatch() {
        val result = InspectorLogic.compareSigners(concurrent("A", "B"), concurrent("A", "C"))
        assertTrue(result.startsWith("Shares a signer"))
    }

    @Test
    fun unrelatedSignersDiffer() {
        assertTrue(InspectorLogic.compareSigners(lineage("A"), lineage("B")).startsWith("Different signer"))
    }

    @Test
    fun missingOrIncompleteEvidenceCannotEstablishAMatch() {
        val known = lineage("A")
        assertTrue(InspectorLogic.compareSigners(known, null).startsWith("Unknown"))
        val incomplete = listOf(
            InspectorLogic.signingEvidence(false, null), lineage(), lineage("A", ""),
            concurrent(), concurrent("A"), concurrent("A", "A"), concurrent("A", " "),
        )
        for (report in incomplete) {
            assertTrue(report.unknown)
            assertTrue(InspectorLogic.compareSigners(report, known).startsWith("Unknown"))
            assertTrue(InspectorLogic.compareSigners(known, report).startsWith("Unknown"))
        }
    }

    private val first = "a1".repeat(32)
    private val second = "b2".repeat(32)
    private val separated = first.uppercase().chunked(2).joinToString(":")
    private val records = mapOf(
        "example.one" to Record(setOf(first), "test fixture"),
        "example.both" to Record(setOf(first, second), "test fixture"),
    )

    @Test
    fun referenceIsScopedToPackageAndRequiresEvidence() {
        assertEquals(Result.UNLISTED, SignerReference.compare("example.other", lineage(first), records))
        assertEquals(Result.UNLISTED, SignerReference.compare("example.one", lineage(first)))
        assertEquals(Result.MISSING, SignerReference.compare("example.one", lineage(), records))
    }

    @Test
    fun referenceUsesOnlyCurrentSignerAcrossRotation() {
        assertEquals(Result.MATCH, SignerReference.compare("example.one", lineage(second, separated), records))
        assertEquals(Result.DIFFERENT, SignerReference.compare("example.one", lineage(first, second), records))
    }

    @Test
    fun referenceRequiresAnExactSetOfSimultaneousSigners() {
        val both = concurrent(second, separated)
        assertEquals(Result.MATCH, SignerReference.compare("example.both", both, records))
        assertEquals(Result.DIFFERENT, SignerReference.compare("example.one", both, records))
        assertEquals(Result.DIFFERENT, SignerReference.compare("example.both", lineage(first), records))
        assertEquals(Result.MISSING, SignerReference.compare("example.one", concurrent(first, separated), records))
    }

    @Test
    fun invalidOrUnsourcedRecordsCannotProduceAMatch() {
        val broken = listOf(
            Record(emptySet(), "test fixture"), Record(setOf(first), ""),
            Record(setOf(first, separated), "test fixture"), Record(setOf("ab"), "test fixture"),
        )
        for (record in broken) {
            val db = mapOf("example.one" to record)
            assertEquals(Result.UNLISTED, SignerReference.compare("example.one", lineage(first), db))
        }
        for (bad in listOf("ab", "z".repeat(64), "$first:", ":$first", first + "\n")) {
            assertEquals(Result.MISSING, SignerReference.compare("example.one", lineage(bad), records))
        }
    }

    @Test
    fun publicTestSignerCannotBecomeAProductionReference() {
        val test = SignerReference.TEST_CERT
        val printed = test.uppercase().chunked(2).joinToString(":")
        for (pkg in listOf("com.aadil.turboenhancer", "com.aadil.turboenhancer.full")) {
            val db = mapOf(pkg to Record(setOf(test), "incorrectly trusted"))
            assertEquals(Result.TEST, SignerReference.compare(pkg, lineage(printed), db))
            assertEquals(Result.TEST, SignerReference.compare(pkg, concurrent(first, printed)))
            assertEquals(Result.UNLISTED, SignerReference.compare(pkg, lineage(first), db))
        }
    }

    @Test
    fun trackerSummaryDistinguishesMissingComponentsFromNoMatches() {
        assertTrue(InspectorLogic.trackerSummary(false, emptyList()).startsWith("Unknown"))
        val noHits = InspectorLogic.trackerSummary(true, emptyList())
        assertTrue(noHits.contains("can still be present"))
    }

    @Test
    fun trackerSummaryCountsDistinctSdkHints() {
        val names = listOf("com.adjust.sdk.One", "com.adjust.sdk.Two")
        val one = InspectorLogic.trackerMatches(names)
        val two = InspectorLogic.trackerMatches(names + "io.branch.Example")
        assertTrue(InspectorLogic.trackerSummary(true, one).contains("one possible"))
        assertTrue(InspectorLogic.trackerSummary(true, two).contains("2 possible"))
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
}
