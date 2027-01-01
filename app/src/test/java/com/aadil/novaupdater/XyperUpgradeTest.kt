package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Offline metadata and synthetic bytes. No APK signing, device or installer involved. */
class XyperUpgradeTest {
    @get:Rule val temp = TemporaryFolder()
    private val play = "com.aadil.turboenhancer"
    private val full = "$play.full"
    private val production = listOf(full, play)
    private val sandboxes = production.map { "$it.debug" }
    private val editions = production + sandboxes
    private val a = "11".repeat(32)
    private val b = "22".repeat(32)
    private val c = "33".repeat(32)
    private fun single(vararg chain: String) = InspectorLogic.signingEvidence(false, chain.toList())
    private val rotated = single(a, b)

    private fun local(pkg: String, candidate: CertificateReport = single(b),
                      installed: CertificateReport = rotated): ApkCheck {
        val part = temp.newFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val old = UpdateReview.Installed(pkg, 18, 1, 2, installed.currentSigners.toSet(), installed.rotationHistory,
            InstalledApks.snapshot("/fixture/base.apk", 0, null, null, null, null))
        return ApkCheck(
            files = listOf(part), packageName = pkg, label = "fixture",
            newVersionName = "1.5.0-test.4", newVersionCode = 19,
            installedVersionName = "1.5.0-test.3", installedVersionCode = 18,
            signerRelation = InspectorLogic.signerRelation(candidate, installed),
            publicTestSigner = SignerReference.compare(pkg, candidate) == SignerReference.Result.TEST,
            minSdk = 28, problems = emptyList(), warnings = emptyList(),
            review = UpdateReview.capture(pkg, old, listOf(part)),
        )
    }

    private fun report(pkg: String, file: CertificateReport, old: CertificateReport): InspectorReport {
        val analysis = AppAnalysis(
            packageName = pkg, versionName = "1.5.0-test.4", versionCode = 19,
            targetSdk = 35, minSdk = 28, abis = emptySet(), nativeLibs = emptySet(),
            activities = emptySet(), services = emptySet(), receivers = emptySet(), providers = emptySet(),
            permissions = emptySet(), trackers = emptySet(), frameworks = emptySet(),
        )
        return InspectorReport(analysis, "fixture", listOf(ApkFilePart("base.apk", 3)), 3, emptyList(),
            emptyList(), file, PickedApkEvidence("fa".repeat(32), InstalledApkBaseline("old", 18, old)), "")
    }

    // Even a stale capture cannot be used for staging or a File Manager retry.
    private fun blocked(value: ApkCheck, reason: XyperUpgrade) {
        assertEquals(reason, value.xyperUpgrade)
        assertFalse(value.canInstall)
        assertEquals(ApkCheck.Prompt.BLOCKED, value.prompt)
        assertThrows(IllegalStateException::class.java) { value.requireReview() }
        val retry = InstallRetry()
        retry.remember(41, value)
        assertNull(retry.finish(41, value.packageName))
    }

    @Test fun sameCurrentSignerAcrossHistoryIsEligibleForReview() {
        for (pkg in editions) {
            val value = local(pkg)
            assertEquals(XyperUpgrade.MATCH, value.xyperUpgrade)
            assertEquals(ApkCheck.Prompt.REVIEW, value.prompt)
            assertSame(value.review, value.requireReview())
        }
    }

    @Test fun oldSignerIsHistoricalOnly() {
        for (pkg in editions) {
            val old = local(pkg, single(a))
            assertEquals(SignerRelation.FORMER, old.signerRelation)
            blocked(old, XyperUpgrade.CHANGED_SIGNER)
        }
    }

    @Test fun forwardRotationRequiresSeparateReviewEvenWithAnAncestor() {
        for (pkg in editions) {
            val future = local(pkg, single(a, b, c))
            assertEquals(SignerRelation.ROTATED, future.signerRelation)
            blocked(future, XyperUpgrade.CHANGED_SIGNER)
        }
    }

    @Test fun unrelatedBranchesWithSharedHistoryAreBlocked() {
        for (pkg in editions) blocked(local(pkg, single(a, c)), XyperUpgrade.CHANGED_SIGNER)
    }

    @Test fun simultaneousSignersMustAgreeAsACompleteSet() {
        val pair = InspectorLogic.signingEvidence(true, listOf(a, b))
        val reverse = InspectorLogic.signingEvidence(true, listOf(b, a))
        for (pkg in editions) {
            assertTrue(local(pkg, pair, reverse).canInstall)
            blocked(local(pkg, pair, rotated), XyperUpgrade.CHANGED_SIGNER)
            blocked(local(pkg, rotated, pair), XyperUpgrade.CHANGED_SIGNER)
        }
    }

    @Test fun missingOrBrokenSignerDataIsInconclusive() {
        for (pkg in editions) for (evidence in listOf(single(), single(b, b), single(""),
            InspectorLogic.signingEvidence(true, listOf(b)))) {
            blocked(local(pkg, evidence), XyperUpgrade.UNKNOWN_SIGNER)
            blocked(local(pkg, rotated, evidence), XyperUpgrade.UNKNOWN_SIGNER)
        }
    }

    @Test fun unknownInstalledVersionDoesNotBecomeAnUpgrade() {
        for (pkg in production) blocked(local(pkg).copy(installedVersionCode = null), XyperUpgrade.NO_BASELINE)
        for (pkg in editions) for (code in listOf(0L, -1L)) {
            blocked(local(pkg).copy(installedVersionCode = code), XyperUpgrade.NO_BASELINE)
        }
    }

    @Test fun sameAndOlderCodesRemainBlockedRegardlessOfVersionName() {
        for (pkg in editions) for (code in listOf(17L, 18L)) {
            blocked(local(pkg).copy(newVersionName = "99.0.0", newVersionCode = code), XyperUpgrade.NOT_NEWER)
        }
    }

    @Test fun uncheckedSplitsCannotRideOnBaseSignerEvidence() {
        for (pkg in editions) {
            val base = local(pkg)
            blocked(base.copy(files = base.files + temp.newFile()), XyperUpgrade.NEED_SINGLE_APK)
            blocked(base.copy(files = emptyList()), XyperUpgrade.NEED_SINGLE_APK)
        }
    }

    @Test fun testCertificateStillPromptsEvenWithMatchingCurrentSets() {
        val key = single(SignerReference.TEST_CERT)
        for (pkg in editions) {
            val value = local(pkg, key, key)
            assertEquals(XyperUpgrade.MATCH, value.xyperUpgrade)
            assertEquals(ApkCheck.Prompt.CHECK_SIGNERS, value.prompt)
            assertTrue(value.publicTestSigner)
        }
    }

    @Test fun noChangesToOtherPackagesOrExistingProblems() {
        for (pkg in listOf("example.app", "$full.beta", "$play.other", "$play.debug.extra", "$full.DEBUG", "$play.debug.full")) {
            val other = local(pkg, single(a))
            assertNull(other.xyperUpgrade)
            assertTrue(other.canInstall)
            assertEquals(ApkCheck.Prompt.CHECK_SIGNERS, other.prompt)
        }
        val incompatible = local(full).copy(problems = listOf("Android version incompatible"))
        assertFalse(incompatible.canInstall)
        assertThrows(IllegalStateException::class.java) { incompatible.requireReview() }
    }

    @Test fun readOnlyInspectorAndInstallCheckAgreeForBothEditions() {
        for (pkg in editions) for (candidate in listOf(single(a), single(b), single(a,c), single(a,b,c), single())) {
            val info = report(pkg, candidate, rotated)
            assertEquals(local(pkg, candidate).xyperUpgrade, info.xyperUpgrade)
            assertNull(info.copy(picked = null).xyperUpgrade)
            val expected = if (pkg in production) XyperUpgrade.NO_BASELINE else null
            assertEquals(expected, info.copy(picked = info.picked!!.copy(installed = null)).xyperUpgrade)
        }
        assertNull(report("example.app", single(a), rotated).xyperUpgrade)
    }

    @Test fun sandboxRotationCannotReachConfirmationOrRetry() {
        for (pkg in sandboxes) {
            val former = local(pkg, single(a))
            assertFalse(former.canInstall)
            blocked(former, XyperUpgrade.CHANGED_SIGNER)
            blocked(local(pkg, single(a, b, c)), XyperUpgrade.CHANGED_SIGNER)
            blocked(local(pkg, single(a, c)), XyperUpgrade.CHANGED_SIGNER)
        }
    }

    @Test fun sandboxSameCodeIsBlockedEvenWithPublicTestKey() {
        val key = single(SignerReference.TEST_CERT)
        for (pkg in sandboxes) {
            val same = local(pkg, key, key).copy(newVersionCode = 18L)
            assertFalse(same.canInstall)
            blocked(same, XyperUpgrade.NOT_NEWER)
            val newer = same.copy(newVersionCode = 19L)
            assertEquals(ApkCheck.Prompt.CHECK_SIGNERS, newer.prompt)
            assertEquals(XyperUpgrade.MATCH, newer.xyperUpgrade)
            assertFalse(XyperUpgrade.isEdition(pkg))
        }
    }

    @Test fun firstSandboxInstallIsSeparateFromAnUpgrade() {
        for (pkg in sandboxes) {
            val value = local(pkg).copy(installedVersionCode = null, installedVersionName = null,
                signerRelation = SignerRelation.UNKNOWN, review = null)
            assertNull(value.xyperUpgrade)
            assertEquals(ApkCheck.Prompt.CHECK_SIGNERS, value.prompt)
            assertThrows(IllegalStateException::class.java) { value.requireReview() }
        }
    }

    private fun printed(value: String) = value.uppercase().chunked(2).joinToString(":")

    @Test fun equivalentFingerprintFormatsMatchWithoutChangingDisplay() {
        val old = single(a, printed(b))
        assertEquals(listOf(printed(b)), old.currentSigners)
        for (pkg in editions) {
            val value = local(pkg, single(b), old)
            assertEquals(SignerRelation.SAME, value.signerRelation)
            assertEquals(XyperUpgrade.MATCH, value.xyperUpgrade)
        }
    }

    @Test fun mixedFormatsPreserveRotationDirection() {
        val old = single(printed(a), b)
        for (pkg in editions) {
            val former = local(pkg, single(a), old)
            val forward = local(pkg, single(printed(b), c), old)
            assertEquals(SignerRelation.FORMER, former.signerRelation)
            assertEquals(SignerRelation.ROTATED, forward.signerRelation)
            blocked(former, XyperUpgrade.CHANGED_SIGNER)
            blocked(forward, XyperUpgrade.CHANGED_SIGNER)
        }
    }

    @Test fun duplicatesAfterFormattingAreNotNewSigners() {
        val lineage = single(a, b, printed(a))
        val pair = InspectorLogic.signingEvidence(true, listOf(b, printed(b)))
        for (pkg in editions) for (bad in listOf(lineage, pair)) {
            assertTrue(bad.unknown)
            blocked(local(pkg, bad, bad), XyperUpgrade.UNKNOWN_SIGNER)
        }
    }

    @Test fun matchingBrokenFingerprintsAreNotEvidence() {
        for (v in listOf("invalid", b.take(62), b + "00", " " + b, printed(b).replaceFirst(":", "-"))) {
            for (pkg in editions) {
                blocked(local(pkg, single(v), single(v)), XyperUpgrade.UNKNOWN_SIGNER)
                blocked(local(pkg, single(v, b), single(b)), XyperUpgrade.UNKNOWN_SIGNER)
            }
        }
    }

    @Test fun contradictoryReportsCannotPassReferenceOrUpdateChecks() {
        val db = editions.associateWith { SignerReference.Record(setOf(b), "synthetic") }
        val invalid = listOf(
            rotated.copy(rotationHistory = listOf(a)),
            rotated.copy(rotationHistory = emptyList()),
            rotated.copy(rotationHistory = listOf(b, a, printed(b))),
            rotated.copy(currentSigners = listOf(b, b)),
            rotated.copy(multipleSigners = true, currentSigners = listOf(a, b)),
            rotated.copy(unknown = true),
        )
        for (pkg in editions) for (report in invalid) {
            assertEquals(SignerReference.Result.MISSING, SignerReference.compare(pkg, report, db))
            blocked(local(pkg, report, rotated), XyperUpgrade.UNKNOWN_SIGNER)
            blocked(local(pkg, rotated, report), XyperUpgrade.UNKNOWN_SIGNER)
        }
    }

    @Test fun mixedFormatsDoNotHideAPartialSetOrTestKey() {
        val key = SignerReference.TEST_CERT
        val pair = InspectorLogic.signingEvidence(true, listOf(printed(key), printed(a)))
        val reverse = InspectorLogic.signingEvidence(true, listOf(a, key))
        for (pkg in editions) {
            val matched = local(pkg, pair, reverse)
            assertEquals(SignerRelation.SAME, matched.signerRelation)
            assertTrue(matched.publicTestSigner)
            assertEquals(ApkCheck.Prompt.CHECK_SIGNERS, matched.prompt)
            val partial = local(pkg, pair, single(a))
            assertEquals(SignerRelation.PARTIAL, partial.signerRelation)
            blocked(partial, XyperUpgrade.CHANGED_SIGNER)
        }
    }

    @Test fun laterMutationOfInputCannotChangeHistory() {
        val data = mutableListOf(a, b)
        val report = InspectorLogic.signingEvidence(false, data)
        data.clear()
        assertEquals(listOf(a, b), report.rotationHistory)
        assertEquals(SignerRelation.FORMER, InspectorLogic.signerRelation(single(a), report))
    }
}
