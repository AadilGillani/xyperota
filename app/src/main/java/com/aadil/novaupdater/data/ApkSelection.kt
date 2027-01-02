package com.aadil.novaupdater.data

import com.aadil.novaupdater.core.ApkCheck
import java.io.File
import java.util.concurrent.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A click belongs to the exact dialog shown, including its warnings and hand-off route. */
internal class ApkReview(val check: ApkCheck, val viaFileManager: Boolean, val reports: ReportSummary? = null)

/**
 * Page identity survives progress updates. Each attempt, even a retry for the same URL,
 * has a separate lifetime. All transitions run on Main except progress and ensureCurrent.
 */
internal class ApkSelection {
    private val page = MutableStateFlow<DownloadUiState?>(null)
    private val dialog = MutableStateFlow<ApkReview?>(null)
    val download = page.asStateFlow()
    val review = dialog.asStateFlow()

    @Volatile private var active: Attempt? = null

    internal inner class Attempt(val cancelNotice: () -> Unit) {
        fun ensureCurrent() {
            if (active !== this) throw CancellationException("APK selection changed")
        }

        fun progress(value: Float) {
            ensureCurrent()
            // Recheck inside the CAS loop if Skip or a retry replaced this page.
            page.update { if (active === this) it?.copy(progress = value) else it }
        }
    }

    fun clear() {
        val old = active
        active = null
        page.value = null
        dialog.value = null
        old?.cancelNotice?.invoke()
    }

    fun open(next: DownloadUiState) {
        clear()
        page.value = next
    }

    fun close(id: Any): Boolean {
        if (page.value?.pageId !== id) return false
        clear()
        return true
    }

    fun unsupported(id: Any, message: String) {
        val current = page.value ?: return
        if (current.pageId === id && !current.downloading) page.value = current.copy(error = message)
    }

    fun startDownload(id: Any, cancelNotice: () -> Unit): Attempt? {
        val current = page.value ?: return null
        if (current.pageId !== id || current.downloading) return null
        page.value = current.copy(downloading = true, progress = 0f, error = null)
        return Attempt(cancelNotice).also { active = it }
    }

    fun startLocal(cancelNotice: () -> Unit = {}): Attempt? {
        // A delayed picker callback cannot take over an Update all page or its dialog.
        if (page.value != null || dialog.value != null) return null
        clear()
        return Attempt(cancelNotice).also { active = it }
    }

    fun fail(attempt: Attempt, message: String): Boolean {
        if (active !== attempt) return false
        active = null
        page.update { it?.copy(downloading = false, error = message) }
        return true
    }

    fun present(attempt: Attempt, check: ApkCheck, viaFileManager: Boolean): ApkReview? {
        if (active !== attempt) return null
        active = null
        page.value = null
        return ApkReview(check, viaFileManager).also { dialog.value = it }
    }

    fun addReports(shown: ApkReview, summary: ReportSummary) {
        if (dialog.value === shown) dialog.value = ApkReview(shown.check, shown.viaFileManager, summary)
    }

    fun dismiss(shown: ApkReview): Boolean {
        if (dialog.value !== shown) return false
        dialog.value = null
        return true
    }

    fun accept(shown: ApkReview): Boolean {
        val check = shown.check
        if (!check.canInstall || check.review?.matches(check.packageName, check.files) != true) return false
        return dismiss(shown)
    }
}

/** Overlapping requests for the same version must never write to the same input file. */
internal inline fun <T> withApkDownload(cacheDir: File, read: (File) -> T): T {
    val file = File.createTempFile("download-", ".apk", cacheDir)
    try {
        return read(file)
    } finally {
        file.delete()
    }
}
