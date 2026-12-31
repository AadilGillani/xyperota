package com.aadil.novaupdater

import com.aadil.novaupdater.core.ApkCheck
import com.aadil.novaupdater.core.InstallRetry
import com.aadil.novaupdater.core.SignerRelation
import com.aadil.novaupdater.core.UpdateReview
import com.aadil.novaupdater.core.finishPending
import com.aadil.novaupdater.core.requireReview
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** JVM-only tests. File contents and package metadata are synthetic. */
class UpdateReviewTest {
    @get:Rule val temp = TemporaryFolder()
    private val pkg = "example.test"
    private val before = UpdateReview.Installed(pkg, 10, 1, 2, setOf("B"), listOf("A", "B"))

    private fun part(name: String = "base.apk", size: Int = 11) =
        temp.newFile(name).apply { writeBytes(ByteArray(size) { (it % 251).toByte() }) }

    private fun approved(vararg files: File) = ApkCheck(
        files = files.toList(), packageName = pkg, label = "Fixture",
        newVersionName = "11", newVersionCode = 11, installedVersionName = "10",
        installedVersionCode = 10, signerRelation = SignerRelation.SAME, publicTestSigner = false,
        minSdk = 28, problems = emptyList(), warnings = emptyList(),
        review = UpdateReview.capture(pkg, before, files.toList()),
    )

    private fun stage(check: ApkCheck) =
        check.requireReview().stage({ before }, { _, _ -> ByteArrayOutputStream() })

    @Test fun unchangedBundleWritesExactReviewedBytesAndSyncsEachPart() {
        val files = listOf(part(size = 131075), part("split.apk", 23))
        val outputs = files.map { ByteArrayOutputStream() }
        var flushed = 0
        approved(*files.toTypedArray()).requireReview().stage({ before }, { i, n ->
            assertEquals(files[i].length(), n)
            outputs[i]
        }, { flushed++ })
        assertEquals(2, flushed)
        files.forEachIndexed { i, file -> assertArrayEquals(file.readBytes(), outputs[i].toByteArray()) }
    }

    @Test fun sameLengthReplacementWithOriginalTimestampDiscardsPendingOutput() {
        val file = part()
        val check = approved(file)
        val time = file.lastModified()
        file.writeBytes(ByteArray(11) { 8 })
        assertTrue(file.setLastModified(time))
        var discarded = 0
        var finished = false
        assertThrows(IllegalStateException::class.java) {
            finishPending({ discarded++ }) {
                stage(check)
                finished = true
            }
        }
        assertFalse(finished)
        assertEquals(1, discarded)
    }

    @Test fun changedSecondSplitStopsTheWholeSession() {
        val split = part("split.apk")
        val review = approved(part(), split).requireReview()
        var synced = 0
        assertThrows(IllegalStateException::class.java) {
            review.stage({ before }, { _, _ -> ByteArrayOutputStream() }, {
                synced++
                split.writeBytes(ByteArray(11))
            })
        }
        assertEquals(1, synced)
    }

    @Test fun truncationOrGrowthAfterOpeningDestinationFails() {
        for (size in listOf(7, 14)) {
            val file = part("test$size.apk")
            val review = approved(file).requireReview()
            assertThrows(IllegalStateException::class.java) {
                review.stage({ before }, { _, _ ->
                    file.writeBytes(ByteArray(size))
                    ByteArrayOutputStream()
                })
            }
        }
    }

    @Test fun missingEmptyOrDuplicatePartsNeverComplete() {
        val file = part()
        val check = approved(file)
        assertThrows(IllegalArgumentException::class.java) { approved() }
        assertThrows(IllegalArgumentException::class.java) { approved(file, file) }
        assertThrows(IllegalArgumentException::class.java) { approved(part("empty.apk", 0)) }
        assertTrue(file.delete())
        assertThrows(IllegalStateException::class.java) { stage(check) }
    }

    @Test fun staleInstalledMetadataStopsBeforeAnyOutput() {
        val review = approved(part()).requireReview()
        val cases = listOf(null, before.copy(code = 11), before.copy(firstInstall = 12),
            before.copy(lastUpdate = 13), before.copy(current = setOf("A")),
            before.copy(current = setOf("B", "C")), before.copy(history = listOf("B")),
            before.copy(pkg = "example.other"))
        for (changed in cases) {
            var opens = 0
            assertThrows(IllegalStateException::class.java) {
                review.stage({ changed }, { _, _ -> opens++; ByteArrayOutputStream() })
            }
            assertEquals(0, opens)
        }
    }

    @Test fun packageChangeDuringWriteDiscardsPendingCopy() {
        val review = approved(part()).requireReview()
        var active = before
        var discarded = false
        assertThrows(IllegalStateException::class.java) {
            finishPending({ discarded = true }) {
                review.stage({ active }, { _, _ -> ByteArrayOutputStream() },
                    { active = before.copy(current = setOf("C"), history = listOf("A", "B", "C")) })
            }
        }
        assertTrue(discarded)
    }

    @Test fun firstInstallMustRemainAbsent() {
        val review = UpdateReview.capture(pkg, null, listOf(part()))
        review.stage({ null }, { _, _ -> ByteArrayOutputStream() })
        assertThrows(IllegalStateException::class.java) {
            review.stage({ before }, { _, _ -> ByteArrayOutputStream() })
        }
    }

    @Test fun blockedMissingMismatchedAndReorderedReviewsStop() {
        val check = approved(part(), part("split.apk"))
        for (bad in listOf(check.copy(problems = listOf("blocked")), check.copy(review = null),
            check.copy(packageName = "other"), check.copy(files = check.files.reversed()))) {
            assertThrows(IllegalStateException::class.java) { stage(bad) }
        }
    }

    @Test fun retryRequiresTheMatchingSessionAndPackageAndCanOnlyBeUsedOnce() {
        val first = approved(part())
        val next = approved(part("next.apk"))
        val retry = InstallRetry()
        retry.remember(3, first)
        retry.remember(4, next)
        assertNull(retry.finish(3, pkg))
        assertNull(retry.finish(4, "other"))
        assertSame(next, retry.finish(4, pkg))
        assertNull(retry.finish(4, pkg))
    }

    @Test fun noRetryForBlockedChecksBundlesOrLostState() {
        val file = part()
        val check = approved(file)
        val retry = InstallRetry()
        assertNull(retry.finish(1, pkg))
        for (bad in listOf(check.copy(problems = listOf("blocked")), check.copy(review = null),
            approved(file, part("split.apk")))) {
            retry.remember(1, bad)
            assertNull(retry.finish(1, pkg))
        }
    }

    @Test fun aRetryChecksTheOriginalBytesAgain() {
        val file = part()
        val retry = InstallRetry()
        retry.remember(8, approved(file))
        file.writeBytes(ByteArray(11))
        val original = requireNotNull(retry.finish(8, pkg))
        assertThrows(IllegalStateException::class.java) { stage(original) }
    }

    @Test fun discardRunsOnlyOnFailureAndKeepsTheOriginalError() {
        var discards = 0
        finishPending({ discards++ }) { stage(approved(part())) }
        assertEquals(0, discards)
        val failure = IOException("save failed")
        val caught = assertThrows(IOException::class.java) {
            finishPending({ discards++; throw IOException("cleanup failed") }) { throw failure }
        }
        assertSame(failure, caught)
        assertEquals(1, caught.suppressed.size)
        assertEquals(1, discards)
    }
}
