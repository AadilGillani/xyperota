package com.aadil.novaupdater

import com.aadil.novaupdater.core.ApkCheck
import com.aadil.novaupdater.core.CertificateReport
import com.aadil.novaupdater.core.InspectorLogic
import com.aadil.novaupdater.core.SignerReference
import com.aadil.novaupdater.core.SignerRelation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic certificate metadata only. No Android signing keys or installation calls. */
class SignerMatrixTest {
    private val ids = listOf("ab", "cd", "ef", "ba").map { it.repeat(32) }

    private data class Case(val report: CertificateReport, val expected: Set<String>)

    // Enumerate all orderings of one to four different certificate identifiers.
    // In a lineage only the final one is current. In a simultaneous set all are current.
    private fun cases(): List<Case> {
        val result = mutableListOf<Case>()
        fun visit(chain: List<String>) {
            if (chain.isNotEmpty()) {
                result += Case(InspectorLogic.signingEvidence(false, chain), setOf(chain.last()))
            }
            if (chain.size > 1) {
                result += Case(InspectorLogic.signingEvidence(true, chain), chain.toSet())
            }
            for (id in ids) if (id !in chain) visit(chain + id)
        }
        visit(emptyList())
        assertEquals(124, result.size)
        return result
    }

    @Test fun exactMatchesRequireIdenticalCurrentSetsInBothDirections() {
        val samples = cases()
        for (file in samples) for (installed in samples) {
            val expected = when {
                file.expected == installed.expected -> "Same signer set"
                file.expected.intersect(installed.expected).isNotEmpty() -> "Shares a signer"
                else -> "Different signer"
            }
            val message = InspectorLogic.compareSigners(file.report, installed.report)
            check(message.startsWith(expected)) { "Expected $expected for $file vs $installed, got $message" }
        }
    }

    @Test fun packageReferenceAcceptsOnlyTheCompleteCurrentSet() {
        val samples = cases()
        val sets = samples.map { it.expected }.toSet()
        assertEquals(15, sets.size)
        for (expected in sets) {
            val printed = expected.map { it.uppercase().chunked(2).joinToString(":") }.toSet()
            val records = mapOf("qa.pkg" to SignerReference.Record(printed, "synthetic fixture"))
            for (file in samples) {
                val verdict = if (file.expected == expected) SignerReference.Result.MATCH
                              else SignerReference.Result.DIFFERENT
                assertEquals(verdict, SignerReference.compare("qa.pkg", file.report, records))
                assertEquals(SignerReference.Result.UNLISTED, SignerReference.compare("qa.other", file.report, records))
            }
        }
    }

    @Test fun missingEvidenceCannotTurnIntoAMatch() {
        val invalid = listOf(
            InspectorLogic.signingEvidence(false, null),
            InspectorLogic.signingEvidence(false, listOf(ids[0], " ")),
            InspectorLogic.signingEvidence(false, listOf(ids[0], ids[1], ids[0])),
            InspectorLogic.signingEvidence(true, listOf(ids[0])),
            InspectorLogic.signingEvidence(true, listOf(ids[0], ids[0])),
        )
        for (good in cases()) for (bad in invalid) {
            assertTrue(InspectorLogic.compareSigners(good.report, bad).startsWith("Unknown"))
            assertTrue(InspectorLogic.compareSigners(bad, good.report).startsWith("Unknown"))
        }
    }

    private fun dialog(file: CertificateReport, installed: CertificateReport?) = ApkCheck(
        files = emptyList(), packageName = "qa.pkg", label = "QA",
        newVersionName = "2", newVersionCode = 2L, installedVersionName = "1", installedVersionCode = 1L,
        signerRelation = InspectorLogic.signerRelation(file, installed),
        publicTestSigner = SignerReference.compare("qa.pkg", file) == SignerReference.Result.TEST,
        minSdk = 28, problems = emptyList(), warnings = emptyList(),
    )

    @Test fun nonIdenticalCurrentSetsAlwaysGetACautionEvenWithoutInstallerProblems() {
        val samples = cases()
        for (file in samples) for (installed in samples) {
            val check = dialog(file.report, installed.report)
            val expected = if (file.expected == installed.expected) ApkCheck.Prompt.REVIEW
                           else ApkCheck.Prompt.CHECK_SIGNERS
            assertEquals(expected, check.prompt)
            assertTrue(check.canInstall) // Presentation leaves the preliminary check unchanged.
        }
    }

    @Test fun rotationDirectionAndMissingEvidenceAreExplicit() {
        val a = InspectorLogic.signingEvidence(false, ids.take(1))
        val ab = InspectorLogic.signingEvidence(false, ids.take(2))
        val ac = InspectorLogic.signingEvidence(false, listOf(ids[0], ids[2]))
        val pair = InspectorLogic.signingEvidence(true, ids.take(2))
        assertEquals(SignerRelation.FORMER, dialog(a, ab).signerRelation)
        assertEquals(SignerRelation.ROTATED, dialog(ab, a).signerRelation)
        assertEquals(SignerRelation.DIFFERENT, dialog(ac, ab).signerRelation)
        assertEquals(SignerRelation.PARTIAL, dialog(pair, ab).signerRelation)
        val unknown = InspectorLogic.signingEvidence(false, null)
        for (check in listOf(dialog(a, null), dialog(a, unknown), dialog(unknown, a))) {
            assertEquals(SignerRelation.UNKNOWN, check.signerRelation)
            assertEquals(ApkCheck.Prompt.CHECK_SIGNERS, check.prompt)
        }
    }

    @Test fun publicTestKeyNeedsCautionEvenWithIdenticalCurrentSets() {
        val test = SignerReference.TEST_CERT.uppercase().chunked(2).joinToString(":")
        for (file in listOf(InspectorLogic.signingEvidence(false, listOf(test)),
                            InspectorLogic.signingEvidence(true, listOf(ids[0], test)))) {
            val check = dialog(file, file)
            assertEquals(SignerRelation.SAME, check.signerRelation)
            assertTrue(check.publicTestSigner)
            assertEquals(ApkCheck.Prompt.CHECK_SIGNERS, check.prompt)
        }
    }

    @Test fun blockingProblemsTakePrecedenceRegardlessOfSigningEvidence() {
        val a = InspectorLogic.signingEvidence(false, ids.take(1))
        for (relation in SignerRelation.values()) for (test in listOf(false, true)) {
            val blocked = dialog(a, a).copy(signerRelation = relation, publicTestSigner = test,
                problems = listOf("Incompatible version"))
            assertEquals(ApkCheck.Prompt.BLOCKED, blocked.prompt)
            assertTrue(!blocked.canInstall)
        }
    }
}
