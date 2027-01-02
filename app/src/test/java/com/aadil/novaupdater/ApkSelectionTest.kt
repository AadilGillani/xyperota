package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import com.aadil.novaupdater.data.*
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Synthetic files and metadata only. Exercises the state used by the picker, WebView and Full updater. */
class ApkSelectionTest {
    @get:Rule val temp = TemporaryFolder()
    private val ui = ApkSelection()
    private val pkg = "com.aadil.turboenhancer.full"
    private val warning = ReportSummary(4, 0, emptyList())

    private fun page() = DownloadUiState(InstalledApp(pkg, "Example", "18", 18, false, false),
        "https://example.invalid/update", "19", 19)

    private fun checked(name: String = pkg): ApkCheck {
        val files = listOf(temp.newFile().apply { writeText("fixture") })
        val old = UpdateReview.Installed(name, 18, 1, 2, setOf("B"), listOf("A", "B"),
            InstalledApks.snapshot("/fixture/base.apk", 0, null, null, null, null))
        return ApkCheck(files, name, "Fixture", "19", 19, "18", 18, SignerRelation.SAME, false,
            28, emptyList(), emptyList(), review = UpdateReview.capture(name, old, files))
    }

    private fun local(check: ApkCheck = checked(), fileManager: Boolean = false) =
        requireNotNull(ui.present(requireNotNull(ui.startLocal()), check, fileManager))

    @Test fun skippedTransferCannotReplaceTheNextPageEvenForTheSameUrl() {
        val first = page()
        ui.open(first)
        val old = requireNotNull(ui.startDownload(first.pageId) {})
        assertTrue(ui.close(first.pageId))
        val next = page()
        ui.open(next)
        assertNull(ui.present(old, checked(), true))
        assertFalse(ui.fail(old, "late error"))
        assertThrows(CancellationException::class.java) { old.progress(0.9f) }
        assertSame(next, ui.download.value)
        assertNull(ui.review.value)
    }

    @Test fun oldWebViewCannotStartSkipOrErrorTheNewPage() {
        val old = page()
        ui.open(old)
        val next = page()
        ui.open(next)
        assertNull(ui.startDownload(old.pageId) {})
        assertFalse(ui.close(old.pageId))
        ui.unsupported(old.pageId, "stale")
        assertSame(next, ui.download.value)
        ui.unsupported(next.pageId, "current")
        assertEquals("current", ui.download.value?.error)
    }

    @Test fun progressKeepsPageIdentityAndDuplicateTapsDoNotCreateMoreTransfers() {
        val id = page().also(ui::open).pageId
        val request = requireNotNull(ui.startDownload(id) {})
        request.progress(0.5f)
        ui.unsupported(id, "late")
        assertNull(ui.startDownload(id) {})
        val active = requireNotNull(ui.download.value)
        assertTrue(active.downloading)
        assertSame(id, active.pageId)
        assertEquals(0.5f, active.progress, 0f)
        assertNull(active.error)
        assertTrue(ui.close(id))
        assertFalse(ui.close(id))
    }

    @Test fun retryUsesFreshAttemptAndIgnoresOldSuccessAndFailure() {
        val id = page().also(ui::open).pageId
        val first = requireNotNull(ui.startDownload(id) {})
        first.progress(0.6f)
        assertTrue(ui.fail(first, "timeout"))
        assertEquals("timeout", ui.download.value?.error)
        val retry = requireNotNull(ui.startDownload(id) {})
        assertNull(ui.download.value?.error)
        assertEquals(0f, requireNotNull(ui.download.value).progress, 0f)
        assertFalse(ui.fail(first, "late"))
        assertNull(ui.present(first, checked(), true))
        val current = requireNotNull(ui.present(retry, checked(), false))
        assertNull(ui.download.value)
        assertSame(current, ui.review.value)
        assertNull(ui.present(retry, checked(), true))
        assertTrue(ui.accept(current))
    }

    @Test fun newerLocalPickSupersedesUnfinishedSelfUpdate() {
        var cancelled = 0
        val old = requireNotNull(ui.startLocal { cancelled++ })
        val shown = local(fileManager = true)
        assertEquals(1, cancelled)
        assertThrows(CancellationException::class.java) { old.ensureCurrent() }
        assertFalse(ui.fail(old, "late error"))
        assertNull(ui.present(old, checked(), false))
        assertSame(shown, ui.review.value)
        assertTrue(shown.viaFileManager)
    }

    @Test fun pickerCannotStealTheQueueOrItsActiveConfirmation() {
        val id = page().also(ui::open).pageId
        assertNull(ui.startLocal())
        val download = requireNotNull(ui.startDownload(id) {})
        assertNull(ui.startLocal())
        val shown = requireNotNull(ui.present(download, checked(), false))
        assertNull(ui.startLocal())
        assertFalse(ui.close(id))
        assertTrue(ui.dismiss(shown))
        assertNotNull(ui.startLocal())
    }

    @Test fun closingBeforeAWorkerResumesSuppressesItsWritesAndCancelsNoticeOnce() {
        val id = page().also(ui::open).pageId
        var cancelled = 0
        val old = requireNotNull(ui.startDownload(id) { cancelled++ })
        val ready = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val late = FutureTask {
            ready.countDown()
            check(resume.await(5, TimeUnit.SECONDS))
            assertThrows(CancellationException::class.java) { old.progress(0.9f) }
            assertThrows(CancellationException::class.java) { old.ensureCurrent() }
        }
        Thread(late).start()
        assertTrue(ready.await(5, TimeUnit.SECONDS))
        assertTrue(ui.close(id))
        val next = page().also(ui::open)
        resume.countDown()
        late.get(5, TimeUnit.SECONDS)
        assertEquals(1, cancelled)
        assertSame(next, ui.download.value)
    }

    @Test fun lateCommunityReportCannotCarryOverToIdenticalSelection() {
        val check = checked()
        val first = local(check, true)
        assertTrue(ui.dismiss(first))
        val next = local(check, false)
        ui.addReports(first, warning)
        assertSame(next, ui.review.value)
        assertNull(next.reports)
        assertFalse(next.viaFileManager)
        assertFalse(ui.accept(first))
        assertFalse(ui.dismiss(first))
        assertTrue(ui.accept(next))
    }

    @Test fun aNewWarningInvalidatesTheEarlierInstallButton() {
        val old = local(fileManager = true)
        ui.addReports(old, warning)
        assertFalse(ui.accept(old))
        val latest = requireNotNull(ui.review.value)
        assertTrue(requireNotNull(latest.reports).shouldWarn)
        assertTrue(latest.viaFileManager)
        assertSame(old.check, latest.check)
        assertTrue(ui.accept(latest))
        assertFalse(ui.accept(latest))
    }

    @Test fun staleSuccessfulReviewCannotApproveFormerSignerOrRotation() {
        for (name in listOf(pkg, "com.aadil.turboenhancer")) {
            for (relation in SignerRelation.values().filter { it != SignerRelation.SAME }) {
                val old = local(checked(name))
                assertTrue(ui.dismiss(old))
                val blocked = local(old.check.copy(signerRelation = relation))
                assertFalse(ui.accept(old))
                assertFalse(ui.accept(blocked))
                assertTrue(ui.dismiss(blocked))
            }
        }
    }

    @Test fun aFailedOrMissingReviewCannotBeSentToFileManager() {
        val good = checked()
        for (bad in listOf(good.copy(review = null), good.copy(problems = listOf("blocked")),
            good.copy(files = listOf(temp.newFile())), good.copy(newVersionCode = 18))) {
            val shown = local(bad, true)
            assertFalse(ui.accept(shown))
            assertTrue(ui.dismiss(shown))
        }
    }

    @Test fun dismissAndReportAfterConfirmationCannotAdvanceTwiceOrReopenIt() {
        val current = local()
        assertTrue(ui.accept(current))
        assertFalse(ui.accept(current))
        assertFalse(ui.dismiss(current))
        ui.addReports(current, warning)
        assertNull(ui.review.value)
    }

    @Test fun clearInvalidatesInFlightWorkAndClosedReviews() {
        val active = requireNotNull(ui.startLocal())
        ui.clear()
        assertNull(ui.present(active, checked(), false))
        val old = local()
        ui.clear()
        assertFalse(ui.accept(old))
        assertNull(ui.review.value)
    }

    @Test fun simultaneousDownloadsUseDistinctFilesAndCleanUpOnlyTheirOwnInput() {
        val first = withApkDownload(temp.root) { first ->
            first.writeText("original")
            val second = withApkDownload(temp.root) { second ->
                assertNotEquals(first, second)
                second.writeText("other")
                second
            }
            assertFalse(second.exists())
            assertEquals("original", first.readText())
            first
        }
        assertFalse(first.exists())
    }

    @Test fun transferFailureAndCancellationCleanUpTheTemporaryFile() {
        lateinit var pending: File
        assertThrows(IOException::class.java) {
            withApkDownload(temp.root) { pending = it; throw IOException("offline") }
        }
        assertFalse(pending.exists())
        assertThrows(CancellationException::class.java) {
            withApkDownload(temp.root) { pending = it; throw CancellationException() }
        }
        assertFalse(pending.exists())
    }
}
