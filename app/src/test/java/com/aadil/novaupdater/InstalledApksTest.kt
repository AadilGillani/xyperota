package com.aadil.novaupdater

import com.aadil.novaupdater.core.InstalledApks
import com.aadil.novaupdater.core.UpdateReview
import com.aadil.novaupdater.core.finishPending
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Synthetic paths are metadata only. The candidate contains dummy bytes, never an APK. */
class InstalledApksTest {
    @get:Rule val temp = TemporaryFolder()
    private val production = listOf("com.aadil.turboenhancer", "com.aadil.turboenhancer.full")
    private val sandboxes = production.map { "$it.debug" }
    private val editions = production + sandboxes
    private val base = "/fixture/base.apk"
    private val en = "/fixture/en.apk"
    private val hd = "/fixture/hd.apk"

    private fun layout(
        path: String? = base, revision: Int = 3,
        names: Array<out String?>? = arrayOf("en", "hd"),
        files: Array<out String?>? = arrayOf(en, hd),
        keys: Array<out String?>? = arrayOf("en", "hd"),
        codes: IntArray? = intArrayOf(4, 5),
    ) = InstalledApks.snapshot(path, revision, names, files, keys, codes)

    private val single = layout(names = null, files = null, keys = null, codes = null)
    private fun app(pkg: String, inventory: InstalledApks?) =
        UpdateReview.Installed(pkg, 18, 1, 2, setOf("B"), listOf("A", "B"), inventory)
    private fun file() = temp.newFile().apply { writeText("fixture") }

    @Test fun noSplitsHasOneRepresentation() {
        assertEquals(single, layout(names = emptyArray(), files = emptyArray(),
            keys = emptyArray(), codes = intArrayOf()))
    }

    @Test fun indexOrderMayDifferWhenNameAssociationsStayIntact() {
        val reordered = layout(names = arrayOf("hd", "en"), files = arrayOf(hd, en))
        assertEquals(layout(), reordered)
        assertEquals(layout().hashCode(), reordered.hashCode())
        assertEquals(layout(), layout(keys = arrayOf("hd", "en"), codes = intArrayOf(5, 4)))
    }

    @Test fun pathsAndRevisionsAreBoundToTheirOwnSplit() {
        assertNotEquals(layout(), layout(files = arrayOf(hd, en)))
        assertNotEquals(layout(), layout(codes = intArrayOf(5, 4)))
        assertNotEquals(layout(), layout(keys = arrayOf("hd", "en")))
    }

    @Test fun duplicateOrMissingPathsAreRejected() {
        for (path in listOf(null, "", "relative", "/")) {
            assertThrows(IllegalArgumentException::class.java) { layout(path = path) }
            assertThrows(IllegalArgumentException::class.java) { layout(files = arrayOf(en, path)) }
        }
        assertThrows(IllegalArgumentException::class.java) { layout(files = arrayOf(en, en)) }
        assertThrows(IllegalArgumentException::class.java) { layout(files = arrayOf(en, base)) }
    }

    @Test fun missingOrDisagreeingIndexesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { layout(names = null) }
        assertThrows(IllegalArgumentException::class.java) { layout(files = null) }
        assertThrows(IllegalArgumentException::class.java) { layout(keys = null) }
        assertThrows(IllegalArgumentException::class.java) { layout(codes = null) }
        for (bad in listOf("hd", "", null, "other")) {
            assertThrows(IllegalArgumentException::class.java) { layout(names = arrayOf(bad, "hd")) }
            assertThrows(IllegalArgumentException::class.java) { layout(keys = arrayOf(bad, "hd")) }
        }
    }

    @Test fun snapshotDoesNotAliasMutableAndroidArrays() {
        val paths = arrayOf(en, hd)
        val codes = intArrayOf(4, 5)
        val captured = layout(files = paths, codes = codes)
        paths.reverse()
        codes.reverse()
        assertEquals(layout(), captured)
    }

    @Test fun bothXyperotaEditionsRequireACompleteInstalledSnapshot() {
        for (pkg in production) for (missing in listOf(null, app(pkg, null))) {
            assertThrows(IllegalArgumentException::class.java) {
                UpdateReview.capture(pkg, missing, listOf(file()))
            }
        }
        for (old in listOf(null, app("other", null))) UpdateReview.capture("other", old, listOf(file()))
    }

    @Test fun installedSandboxCannotSkipLayoutCapture() {
        for (pkg in sandboxes) {
            assertThrows(IllegalArgumentException::class.java) {
                UpdateReview.capture(pkg, app(pkg, null), listOf(file()))
            }
        }
    }

    @Test fun firstSandboxInstallStopsIfAnAppAppearsBeforeStaging() {
        for (pkg in sandboxes) {
            val review = UpdateReview.capture(pkg, null, listOf(file()))
            assertThrows(IllegalStateException::class.java) {
                review.stage({ app(pkg, single) }, { _, _ -> errorOutput() })
            }
        }
    }

    @Test fun changedBaseSplitRevisionOrMembershipStopsBeforeOpening() {
        val changes = listOf(layout(path = "/replacement/base.apk"), layout(revision = 4),
            layout(files = arrayOf(en, "/new/hd.apk")), layout(codes = intArrayOf(4, 6)), single)
        for (pkg in editions) for (modified in changes) {
            val review = UpdateReview.capture(pkg, app(pkg, layout()), listOf(file()))
            assertThrows(IllegalStateException::class.java) {
                review.stage({ app(pkg, modified) }, { _, _ -> errorOutput() })
            }
        }
    }

    private fun errorOutput(): Nothing = throw AssertionError("Stale review opened the destination")

    @Test fun splitAddedToSingleBaseIsAlsoAChange() {
        for (pkg in editions) {
            val review = UpdateReview.capture(pkg, app(pkg, single), listOf(file()))
            assertThrows(IllegalStateException::class.java) {
                review.stage({ app(pkg, layout()) }, { _, _ -> errorOutput() })
            }
        }
    }

    @Test fun changeDuringStagingDiscardsPendingOutput() {
        for (pkg in editions) {
            var current = app(pkg, layout())
            val review = UpdateReview.capture(pkg, current, listOf(file()))
            var discarded = false
            var finished = false
            val out = ByteArrayOutputStream()
            assertThrows(IllegalStateException::class.java) {
                finishPending({ discarded = true }) {
                    review.stage({ current }, { _, _ -> out }, { current = app(pkg, single) })
                    finished = true
                }
            }
            assertEquals("fixture", out.toString("UTF-8"))
            assertTrue(discarded)
            assertFalse(finished)
        }
    }

    @Test fun stableSnapshotCanStageInBothEditions() {
        for (pkg in editions) {
            val review = UpdateReview.capture(pkg, app(pkg, layout()), listOf(file()))
            val out = ByteArrayOutputStream()
            review.stage({ app(pkg, layout(keys = arrayOf("hd", "en"), codes = intArrayOf(5, 4))) },
                { _, _ -> out })
            assertEquals("fixture", out.toString("UTF-8"))
        }
    }

    @Test fun pathsStayOutOfMessages() {
        val failure = assertThrows(IllegalArgumentException::class.java) { layout(files = arrayOf(en, base)) }
        assertFalse(failure.message.orEmpty().contains("/fixture"))
        assertFalse(app(editions.first(), layout()).toString().contains("/fixture"))
    }
}
