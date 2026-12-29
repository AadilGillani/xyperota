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
    private val editions = listOf(full, play)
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
        for (pkg in editions) for (code in listOf(null, 0L, -1L)) {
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
        for (pkg in listOf("example.app", "$full.beta", "$play.other")) {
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
            assertEquals(XyperUpgrade.NO_BASELINE, info.copy(picked = info.picked!!.copy(installed = null)).xyperUpgrade)
        }
        assertNull(report("example.app", single(a), rotated).xyperUpgrade)
    }
}
