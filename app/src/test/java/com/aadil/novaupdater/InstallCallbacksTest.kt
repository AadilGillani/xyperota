package com.aadil.novaupdater

import android.content.pm.PackageInstaller
import com.aadil.novaupdater.core.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Synthetic APK bytes and callbacks. No PackageInstaller, install or signing operation runs. */
class InstallCallbacksTest {
    @get:Rule val temp = TemporaryFolder()
    private val app = "example.app"
    private val ui = InstallCallbacks<String>()
    private val disk = object : InstallReceipt {
        var marker: String? = null
        var writable = true
        override fun read() = marker
        override fun save(marker: String): Boolean { this.marker = marker; return writable }
        override fun clear() { marker = null }
    }
    private val isolation = "INSTALL_FAILED_HYPEROS_ISOLATION_VIOLATION"

    private fun id(session: Int = 7, pkg: String = app) = requireNotNull(InstallId.from(session, pkg))
    private fun reviewed(pkg: String = app, count: Int = 1): ApkCheck {
        val files = List(count) { temp.newFile().apply { writeText("fixture") } }
        val before = UpdateReview.Installed(pkg, 10, 1, 2, setOf("B"), listOf("A", "B"))
        return ApkCheck(files, pkg, "Fixture", "11", 11, "10", 10, SignerRelation.SAME, false,
            28, emptyList(), emptyList(), review = UpdateReview.capture(pkg, before, files))
    }

    private fun start(check: ApkCheck = reviewed(), session: Int = 7): InstallCallbacks.Attempt {
        val ticket = requireNotNull(ui.begin("preparing"))
        ui.register(ticket, session, check, disk, "waiting")
        return ticket
    }

    private fun request(value: String? = "confirm", key: InstallId = id(), owner: InstallCallbacks<String> = ui) {
        owner.request(key, disk, value, "waiting", "unavailable")
    }

    private fun finish(key: InstallId = id(), status: Int = PackageInstaller.STATUS_SUCCESS,
                       message: String? = null, owner: InstallCallbacks<String> = ui) {
        owner.complete(key, disk) { installResult(key, status, message, it) }
    }

    @Test fun explicitAndAndroidIdentitiesMustAgree() {
        assertNull(InstallId.from(-1, app))
        assertNull(InstallId.from(7, null))
        assertNull(InstallId.from(7, "  "))
        assertNull(InstallId.from(7, app, 8, app))
        assertNull(InstallId.from(7, app, 7, "other"))
        assertEquals(id(), InstallId.from(7, app, 7, app))
        assertEquals(id(), InstallId.from(7, app))
        assertNotEquals(id().marker(), id(8).marker())
        assertNotEquals(id().marker(), id(pkg = "other").marker())
    }

    @Test fun unsolicitedCallbacksAndOldReceiptsCannotInterruptPreparation() {
        finish()
        request()
        assertSame(InstallState.Idle, ui.state.value)
        disk.save(id().marker())
        val ticket = requireNotNull(ui.begin("preparing"))
        finish()
        request()
        assertNull(ui.confirmations.value)
        assertNull(ui.begin("second"))
        assertFalse(ui.dismiss(ui.state.value))
        ui.failed(ticket, disk, "failed")
        assertNull(disk.marker)
        assertEquals(InstallState.Failed("failed"), ui.state.value)
    }

    @Test fun staleSessionAndWrongPackageCannotChangeARealInstall() {
        val approved = reviewed()
        start(approved)
        for (bad in listOf(id(6), id(pkg = "other"))) {
            request(key = bad)
            finish(bad)
            finish(bad, PackageInstaller.STATUS_FAILURE_BLOCKED, isolation)
        }
        assertNull(ui.confirmations.value)
        assertEquals(id().marker(), disk.marker)
        assertTrue(ui.state.value is InstallState.Working)
        finish(status = PackageInstaller.STATUS_FAILURE_BLOCKED, message = isolation)
        assertSame(approved, (ui.state.value as InstallState.Failed).retry)
    }

    @Test fun delayedFailureAndRepeatedResultsCannotOverwriteSuccess() {
        val ticket = start()
        finish()
        val done = ui.state.value
        finish(status = PackageInstaller.STATUS_FAILURE_BLOCKED, message = isolation)
        ui.failed(ticket, disk, "too late")
        request()
        assertSame(done, ui.state.value)
        assertEquals(InstallState.Done(app), done)
        assertNull(ui.confirmations.value)
        assertNull(ui.begin("again"))
        assertFalse(ui.dismiss(InstallState.Done(app)))
        assertTrue(ui.dismiss(done))
        assertFalse(ui.dismiss(done))
        finish()
        assertSame(InstallState.Idle, ui.state.value)
    }

    @Test fun oldCommitFailureAndDismissalCannotCloseNewResultForSameApp() {
        val ticket = start()
        finish()
        val old = ui.state.value
        assertTrue(ui.dismiss(old))
        start(session = 8)
        ui.failed(ticket, disk, "late")
        finish()
        assertEquals(id(8).marker(), disk.marker)
        finish(id(8))
        assertEquals(old, ui.state.value)
        assertFalse(ui.dismiss(old))
    }

    @Test fun failedCommitForgetsReviewAndConfirmation() {
        val ticket = start()
        request()
        ui.failed(ticket, disk, "commit failed")
        finish()
        assertNull(disk.marker)
        assertNull(ui.confirmations.value)
        assertEquals(InstallState.Failed("commit failed"), ui.state.value)
    }

    @Test fun persistenceFailureStopsSubmissionAndCleansInMemoryReceipt() {
        disk.writable = false
        val ticket = requireNotNull(ui.begin("staging"))
        val failure = runCatching { ui.register(ticket, 7, reviewed(), disk, "waiting") }
        assertTrue(failure.exceptionOrNull() is IllegalStateException)
        ui.failed(ticket, disk, "storage failed")
        assertNull(disk.marker)
        finish()
        assertEquals(InstallState.Failed("storage failed"), ui.state.value)
    }

    @Test fun quarantinedXyperSignerCannotRegisterForEitherEdition() {
        for (pkg in listOf("com.aadil.turboenhancer", "com.aadil.turboenhancer.full")) {
            for (relation in listOf(SignerRelation.FORMER, SignerRelation.ROTATED, SignerRelation.UNKNOWN)) {
                val check = reviewed(pkg).copy(signerRelation = relation)
                val ticket = requireNotNull(ui.begin("staging"))
                assertTrue(runCatching { ui.register(ticket, 7, check, disk, "waiting") }.isFailure)
                assertNull(disk.marker)
                ui.failed(ticket, disk, "blocked")
                assertTrue(ui.dismiss(ui.state.value))
            }
        }
    }

    @Test fun foregroundHandoffConsumesOnePromptAndPermitsANewAndroidAction() {
        start()
        request()
        val first = requireNotNull(ui.confirmations.value)
        request("duplicate")
        assertSame(first, ui.confirmations.value)
        val launches = mutableListOf<String>()
        repeat(2) { ui.present(first, disk, "failed") { launches.add(it) } }
        assertNull(ui.confirmations.value)
        assertTrue(ui.state.value is InstallState.Working)
        request("another step")
        val next = requireNotNull(ui.confirmations.value)
        ui.present(first, disk, "failed") { fail("stale") }
        ui.present(next, disk, "failed") { launches.add(it) }
        assertEquals(listOf("confirm", "another step"), launches)
        finish()
        assertEquals(InstallState.Done(app), ui.state.value)
    }

    @Test fun terminalBeforeResumeInvalidatesPrompt() {
        start()
        request()
        val prompt = requireNotNull(ui.confirmations.value)
        finish(status = PackageInstaller.STATUS_FAILURE_ABORTED)
        assertNull(ui.confirmations.value)
        ui.present(prompt, disk, "failed") { fail("stale") }
        assertEquals(InstallState.Failed("Install cancelled."), ui.state.value)
    }

    @Test fun missingIntentDoesNotLeaveWorkingStuck() {
        start()
        request(null)
        assertEquals(InstallState.Failed("unavailable"), ui.state.value)
        assertNull(ui.confirmations.value)
        assertNull(disk.marker)
    }

    @Test fun launchExceptionIsTerminalAndCannotGrantARetry() {
        start()
        request()
        val prompt = requireNotNull(ui.confirmations.value)
        ui.present(prompt, disk, "launch failed") { throw SecurityException() }
        finish()
        assertNull(disk.marker)
        assertEquals(InstallState.Failed("launch failed"), ui.state.value)
    }

    @Test fun coldProcessRequiresBothIdentifiersAndConsumesReceiptOnce() {
        start()
        val fresh = InstallCallbacks<String>()
        finish(id(9), owner = fresh)
        request(key = id(pkg = "other"), owner = fresh)
        assertSame(InstallState.Idle, fresh.state.value)
        assertNull(fresh.confirmations.value)
        finish(owner = fresh)
        assertEquals(InstallState.Done(app), fresh.state.value)
        assertNull(disk.marker)
        val later = InstallCallbacks<String>()
        finish(owner = later)
        assertSame(InstallState.Idle, later.state.value)
    }

    @Test fun coldConfirmationCannotRecreateAuthorityToExportBytes() {
        start()
        val fresh = InstallCallbacks<String>()
        request(owner = fresh)
        val prompt = requireNotNull(fresh.confirmations.value)
        fresh.present(prompt, disk, "failed") { assertEquals("confirm", it) }
        finish(status = PackageInstaller.STATUS_FAILURE_BLOCKED, message = isolation, owner = fresh)
        assertNull((fresh.state.value as InstallState.Failed).retry)
        assertNull(disk.marker)
    }

    @Test fun isolationOnlyOffersTheMatchingSingleReviewedFile() {
        val single = reviewed()
        start(single)
        finish(status = PackageInstaller.STATUS_FAILURE, message = isolation)
        assertSame(single, (ui.state.value as InstallState.Failed).retry)
        assertTrue(ui.dismiss(ui.state.value))
        start(reviewed(count = 2), 8)
        finish(id(8), PackageInstaller.STATUS_FAILURE_BLOCKED, isolation)
        assertNull((ui.state.value as InstallState.Failed).retry)
    }

    @Test fun multiplePartsStillReceiveAValidSuccess() {
        start(reviewed(count = 2))
        finish()
        assertEquals(InstallState.Done(app), ui.state.value)
    }

    @Test fun conflictingStatusWinsOverIsolationText() {
        val single = reviewed()
        for (code in listOf(PackageInstaller.STATUS_FAILURE_ABORTED, PackageInstaller.STATUS_FAILURE_STORAGE,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INVALID, 1234)) {
            start(single, code)
            finish(id(code), code, isolation)
            assertNull((ui.state.value as InstallState.Failed).retry)
            assertTrue(ui.dismiss(ui.state.value))
        }
    }

    @Test fun queueOnlyAdvancesTheSubmittedItemOnce() {
        val q = InstallQueue()
        q.next(app)
        assertNull(q.take())
        q.submit("other")
        assertNull(q.take())
        q.submit(app)
        assertTrue(q.owns(q.take()))
        assertNull(q.take())
        assertFalse(q.owns(null))
    }

    @Test fun restartingABatchOrReplacingAnItemInvalidatesLateOutcomes() {
        val q = InstallQueue()
        q.next(app)
        q.submit(app)
        q.next(app)
        assertNull(q.take())
        val oldSave = q.itemFor(app)
        q.submit(app)
        q.clear()
        q.next(app)
        assertNull(q.take())
        assertFalse(q.owns(oldSave))
    }
}
