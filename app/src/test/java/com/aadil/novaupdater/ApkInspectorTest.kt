package com.aadil.novaupdater

import com.aadil.novaupdater.core.AppAnalysis
import com.aadil.novaupdater.core.InspectorLogic
import com.aadil.novaupdater.core.InspectorReport
import com.aadil.novaupdater.core.InstalledApkBaseline
import com.aadil.novaupdater.core.PickedApkEvidence
import com.aadil.novaupdater.core.SignerReference
import com.aadil.novaupdater.core.SignerReference.Record
import com.aadil.novaupdater.core.SignerReference.Result
import com.aadil.novaupdater.core.VersionComparison
import com.aadil.novaupdater.core.withInspectionCopy
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch 1 offline inspector: logic and temporary-file checks. No device, no network, no installer calls. */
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

    private val certA = "aa".repeat(32)
    private val certB = "bb".repeat(32)
    private val certC = "cc".repeat(32)
    private fun lineage(vararg digests: String) = InspectorLogic.signingEvidence(false, digests.toList())
    private fun concurrent(vararg digests: String) = InspectorLogic.signingEvidence(true, digests.toList())

    @Test
    fun currentSignerMatchesAfterRotation() {
        val installed = lineage(certA, certB)
        assertEquals(listOf(certB), installed.currentSigners)
        assertEquals(listOf(certA, certB), installed.rotationHistory)
        assertTrue(InspectorLogic.compareSigners(lineage(certB), installed).startsWith("Same signer"))
    }

    @Test
    fun formerSignerAloneIsNotACurrentMatch() {
        val result = InspectorLogic.compareSigners(lineage(certA), lineage(certA, certB))
        assertTrue(result.startsWith("Different signer"))
        assertTrue(result.contains("former signer"))
        assertFalse(result.contains("would refuse"))
    }

    @Test
    fun rotatedArchiveDoesNotPredictInstallOutcome() {
        val result = InspectorLogic.compareSigners(lineage(certA, certB), lineage(certA))
        assertTrue(result.startsWith("Different signer"))
        assertTrue(result.contains("rotation history"))
        assertFalse(result.contains("would refuse"))
    }

    @Test
    fun independentLineagesCanHaveTheSameCurrentKey() {
        val result = InspectorLogic.compareSigners(lineage(certA, certB, certC), lineage(certC))
        assertTrue(result.startsWith("Same signer"))
    }

    @Test
    fun sharedAncestorDoesNotImplyThatOneSignerReplacedTheOther() {
        val result = InspectorLogic.compareSigners(lineage(certA, certB), lineage(certA, certC))
        assertTrue(result.startsWith("Different signer"))
        assertFalse(result.contains("former signer"))
        assertFalse(result.contains("rotation history"))
    }

    @Test
    fun repeatedCertificateInLineageCannotEstablishACurrentMatch() {
        val broken = lineage(certA, certB, certA)
        assertTrue(broken.unknown)
        assertTrue(InspectorLogic.compareSigners(broken, lineage(certA)).startsWith("Unknown"))
    }

    @Test
    fun oneMemberOfASimultaneousSetDoesNotImplyRotation() {
        val result = InspectorLogic.compareSigners(concurrent(certA, certB), lineage(certA, certC))
        assertTrue(result.startsWith("Different signer"))
        assertFalse(result.contains("former signer"))
    }

    @Test
    fun differentBuildsAtTheSameRoundedSizeCanFallOnEitherSideOfCode16() {
        assertEquals(VersionComparison.OLDER, InspectorLogic.compareVersions(15, 16))
        assertEquals(VersionComparison.SAME, InspectorLogic.compareVersions(16, 16))
        assertEquals(VersionComparison.NEWER, InspectorLogic.compareVersions(17, 16))
    }

    @Test
    fun versionComparisonKeepsHighBitsAndHiddenAppsUnknown() {
        assertEquals(VersionComparison.UNKNOWN, InspectorLogic.compareVersions(17, null))
        assertEquals(VersionComparison.OLDER, InspectorLogic.compareVersions(17, (1L shl 32) + 15))
        assertEquals(VersionComparison.NEWER, InspectorLogic.compareVersions((1L shl 32) + 15, 17))
    }

    @Test
    fun onlyPickedFilesCompareToAnInstalledCopy() {
        val report = InspectorReport(
            analysis = requireNotNull(AppAnalysis.fromLines(listOf("pkg=sample", "vc=17"))),
            sourceLabel = "sample",
            parts = emptyList(),
            totalBytes = 0,
            permissionRisks = emptyList(),
            trackerMatches = emptyList(),
            certificates = lineage(certB),
            picked = null,
            trackerSummary = "",
        )
        assertNull(report.signerComparison)
        val file = PickedApkEvidence("ab".repeat(32), null)
        assertTrue(report.copy(picked = file).signerComparison.orEmpty().startsWith("Unknown"))
        val baseline = InstalledApkBaseline(null, 16, lineage(certA, certB))
        val visible = report.copy(picked = file.copy(installed = baseline))
        assertTrue(visible.signerComparison.orEmpty().startsWith("Same signer"))
    }

    @Test
    fun multipleSignersAreComparedAsASet() {
        val installed = concurrent(certA, certB)
        assertTrue(installed.rotationHistory.isEmpty())
        assertTrue(InspectorLogic.compareSigners(concurrent(certB, certA), installed).startsWith("Same signer"))
    }

    @Test
    fun partialOverlapIsNotAnExactMatch() {
        val result = InspectorLogic.compareSigners(concurrent(certA, certB), concurrent(certA, certC))
        assertTrue(result.startsWith("Shares a signer"))
    }

    @Test
    fun unrelatedSignersDiffer() {
        assertTrue(InspectorLogic.compareSigners(lineage(certA), lineage(certB)).startsWith("Different signer"))
    }

    @Test
    fun missingOrIncompleteEvidenceCannotEstablishAMatch() {
        val known = lineage(certA)
        assertTrue(InspectorLogic.compareSigners(known, null).startsWith("Unknown"))
        val incomplete = listOf(
            InspectorLogic.signingEvidence(false, null), lineage(), lineage(certA, ""),
            concurrent(), concurrent(certA), concurrent(certA, certA), concurrent(certA, " "),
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

    private fun withCache(test: suspend CoroutineScope.(File) -> Unit) {
        val dir = Files.createTempDirectory("inspector-test").toFile()
        try {
            val prior = File(dir, "inspect-prior.apk").apply { writeText("keep") }
            runBlocking { test(dir) }
            assertEquals(listOf(prior), dir.listFiles()?.toList())
            assertEquals("keep", prior.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun exactLimitClosesInputBeforeParsingAndDeletesOnlyOwnCopy() = withCache { dir ->
        var closed = false
        val data = ByteArray(65537) { it.toByte() }
        val input = object : ByteArrayInputStream(data) {
            override fun close() { closed = true; super.close() }
        }
        val count = withInspectionCopy(dir, { input }, limit = data.size.toLong()) { file, sha256 ->
            assertTrue(closed)
            assertTrue(data.contentEquals(file.readBytes()))
            assertEquals("2deb0bd2129a9d3aed91e3cff58b3993752be549642890a3e853ec1065f9b617", sha256)
            file.length()
        }
        assertEquals(data.size.toLong(), count)
    }

    @Test
    fun digestCoversOnlyReturnedBytesAndUsesOneProviderOpen() = withCache { dir ->
        var opens = 0
        val input = object : ByteArrayInputStream("abc".toByteArray()) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, 1)
        }
        val hash = withInspectionCopy(dir, { opens++; input }) { _, sha256 -> sha256 }
        assertEquals(1, opens)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash)
    }

    @Test
    fun overLimitOnSecondChunkStopsBeforeParsing() = withCache { dir ->
        val error = runCatching {
            withInspectionCopy(dir, { ByteArray(65537).inputStream() }, limit = 65536L) { _, _ ->
                error("Oversized input reached parser")
            }
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException && error.message.orEmpty().contains("larger"))
    }

    @Test
    fun emptyAndMissingStreamsNeverReachParser() = withCache { dir ->
        for (input in listOf(null, byteArrayOf().inputStream())) {
            val error = runCatching {
                withInspectionCopy(dir, { input }) { _, _ -> error("Missing input reached parser") }
            }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        }
    }

    @Test
    fun brokenProviderClosesAndDiscardsPartialFile() = withCache { dir ->
        var closed = false
        val failure = IOException("Provider failed")
        val input = object : ByteArrayInputStream(byteArrayOf(1)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (available() == 0) throw failure
                return super.read(b, off, len)
            }
            override fun close() { closed = true; super.close() }
        }
        val error = runCatching {
            withInspectionCopy(dir, { input }) { _, _ -> error("Partial input reached parser") }
        }.exceptionOrNull()
        assertTrue(error === failure)
        assertTrue(closed)
    }

    @Test
    fun corruptArchiveDoesNotLeaveACopy() = withCache { dir ->
        val error = runCatching {
            withInspectionCopy(dir, { "broken".byteInputStream() }) { file, _ -> ZipFile(file).use { it.size() } }
        }.exceptionOrNull()
        assertTrue(error is ZipException)
    }

    private enum class CancelAt { DATA, EOF, ERROR, CLOSE }

    private fun cancelledProvider(at: CancelAt) = withCache { dir ->
        var parsed = false
        var closed = false
        var written = -1L
        var caught: Throwable? = null
        val task = launch {
            val owner = coroutineContext.job
            val input = object : ByteArrayInputStream(byteArrayOf(1)) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val read = super.read(b, off, len)
                    if (at == CancelAt.DATA && read > 0) owner.cancel()
                    if (at == CancelAt.EOF && read < 0) owner.cancel()
                    if (at == CancelAt.ERROR && read < 0) {
                        owner.cancel()
                        throw IOException("Provider cancelled")
                    }
                    return read
                }
                override fun close() {
                    closed = true
                    written = dir.listFiles()!!.single { it.name != "inspect-prior.apk" }.length()
                    if (at == CancelAt.CLOSE) owner.cancel()
                    super.close()
                }
            }
            caught = runCatching {
                withInspectionCopy(dir, { input }) { _, _ -> parsed = true }
            }.exceptionOrNull()
        }
        task.join()
        assertTrue(task.isCancelled)
        assertTrue(caught is CancellationException)
        assertTrue(closed)
        assertFalse(parsed)
        if (at == CancelAt.DATA) assertEquals(0L, written)
    }

    @Test fun cancelDuringReadDiscardsReturnedBytes() = cancelledProvider(CancelAt.DATA)
    @Test fun cancelAtEofSkipsParser() = cancelledProvider(CancelAt.EOF)
    @Test fun cancelWithReadFailurePreservesCancellation() = cancelledProvider(CancelAt.ERROR)
    @Test fun cancelDuringCloseSkipsParser() = cancelledProvider(CancelAt.CLOSE)
}
