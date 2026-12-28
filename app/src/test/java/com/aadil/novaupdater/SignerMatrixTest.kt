package com.aadil.novaupdater

import com.aadil.novaupdater.core.CertificateReport
import com.aadil.novaupdater.core.InspectorLogic
import com.aadil.novaupdater.core.SignerReference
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
}
