package com.aadil.novaupdater

import com.aadil.novaupdater.core.ApkCheck
import com.aadil.novaupdater.core.CertificateReport
import com.aadil.novaupdater.core.InspectorLogic
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** Compare the final dialog decision using synthetic metadata. No Android or installer calls.
 * Cases with overlapping history deliberately have no preliminary Android problem.
 * This tests the independent decision after those checks, not PackageManager itself.
 */
class CandidateDecisionTest {
    private val a = "aa".repeat(32)
    private val b = "bb".repeat(32)
    private val c = "cc".repeat(32)
    private fun history(vararg ids: String) = InspectorLogic.signingEvidence(false, ids.toList())
    private fun simultaneous(vararg ids: String) = InspectorLogic.signingEvidence(true, ids.toList())

    private fun decide(
        file: CertificateReport = history(b), installed: CertificateReport? = history(a, b),
        version: Long = 19, count: Int = 1, problems: List<String> = emptyList(),
        expected: Boolean,
    ) {
        for (pkg in listOf("com.aadil.turboenhancer", "com.aadil.turboenhancer.full")) {
            val decision = ApkCheck(
                files = List(count) { File("example-$it.apk") }, packageName = pkg, label = "Fixture",
                newVersionName = "next", newVersionCode = version,
                installedVersionName = installed?.let { "old" }, installedVersionCode = installed?.let { 18L },
                signerRelation = InspectorLogic.signerRelation(file, installed), publicTestSigner = false,
                minSdk = 28, problems = problems, warnings = emptyList(),
            )
            assertEquals(pkg, expected, decision.canInstall)
        }
    }

    // The original dialog accepted these after a preliminary check with no blocking problems.
    private val acceptAmbiguous = false
    @Test fun former() = decide(history(a), expected = acceptAmbiguous)
    @Test fun forward() = decide(history(a, b, c), expected = acceptAmbiguous)
    @Test fun siblings() = decide(history(a, c), expected = acceptAmbiguous)
    @Test fun partial() = decide(simultaneous(a, c), simultaneous(a, b), expected = acceptAmbiguous)
    @Test fun equalCode() = decide(version = 18, expected = acceptAmbiguous)
    @Test fun extraPart() = decide(count = 2, expected = acceptAmbiguous)
    @Test fun missingBaseline() = decide(installed = null, expected = acceptAmbiguous)

    @Test fun exactCurrent() = decide(expected = true)
    @Test fun exactMultiple() = decide(simultaneous(b, a), simultaneous(a, b), expected = true)
    @Test fun unrelated() = decide(history(c), problems = listOf("Unrelated signer"), expected = false)
    @Test fun downgrade() = decide(version = 17, problems = listOf("Older"), expected = false)
}
