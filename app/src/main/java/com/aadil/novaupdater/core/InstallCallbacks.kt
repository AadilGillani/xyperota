package com.aadil.novaupdater.core

import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The explicit broadcast carries our session and package. Android may supply its own pair too. */
internal data class InstallId private constructor(val session: Int, val pkg: String) {
    // Keep just a comparison value while waiting for Android. Never persist an APK or retry.
    fun marker(): String = MessageDigest.getInstance("SHA-256")
        .digest("$session:$pkg".toByteArray(Charsets.UTF_8)).toHex()

    companion object {
        fun from(session: Int, pkg: String?, platformSession: Int? = null, platformPkg: String? = null): InstallId? {
            if (session < 0 || pkg.isNullOrBlank()) return null
            if (platformSession != null && platformSession != session) return null
            if (platformPkg != null && platformPkg != pkg) return null
            return InstallId(session, pkg)
        }
    }
}

/** Private app storage, used only to recognize an Android callback across process replacement. */
internal interface InstallReceipt {
    fun read(): String?
    fun save(marker: String): Boolean
    fun clear()
}

/**
 * One review at a time. Callback ownership is independent of File Manager eligibility.
 * T is the Android confirmation intent in production. Keep it only until the next foreground
 * hand-off, terminal result or failure. Never retain the Activity that presents it.
 */
internal class InstallCallbacks<T : Any> {
    class Attempt internal constructor()
    class Prompt<T> internal constructor(val id: InstallId, val value: T)

    private val retry = InstallRetry()
    private val current = MutableStateFlow<InstallState>(InstallState.Idle)
    private val pending = MutableStateFlow<Prompt<T>?>(null)
    val state = current.asStateFlow()
    val confirmations = pending.asStateFlow()
    private var attempt: Attempt? = null
    private var active: InstallId? = null

    @Synchronized fun begin(message: String): Attempt? {
        if (current.value !== InstallState.Idle) return null
        val ticket = Attempt()
        attempt = ticket
        current.value = InstallState.Working(message)
        return ticket
    }

    /** Called on the staging worker before session.commit. No disk write under the state lock. */
    fun register(ticket: Attempt, session: Int, check: ApkCheck, receipt: InstallReceipt, waiting: String) {
        check.requireReview()
        val id = requireNotNull(InstallId.from(session, check.packageName))
        synchronized(this) { kotlin.check(attempt === ticket && active == null) }
        kotlin.check(receipt.save(id.marker())) { "Could not record the pending installation." }
        synchronized(this) {
            kotlin.check(attempt === ticket && active == null)
            active = id
            retry.remember(session, check)
            current.value = InstallState.Working(waiting)
        }
    }

    @Synchronized fun failed(ticket: Attempt, receipt: InstallReceipt, message: String) {
        if (attempt !== ticket) return
        finish(receipt) { InstallState.Failed(message) }
    }

    private fun accepts(id: InstallId, receipt: InstallReceipt): Boolean {
        if (active != null) return active == id
        // A cold process has no reviewed bytes to retry. Only recover the matching result.
        if (current.value !== InstallState.Idle || receipt.read() != id.marker()) return false
        active = id
        return true
    }

    @Synchronized fun request(id: InstallId, receipt: InstallReceipt, value: T?, waiting: String, error: String) {
        if (!accepts(id, receipt) || pending.value != null) return
        if (value == null) {
            finish(receipt) { InstallState.Failed(error) }
            return
        }
        current.value = InstallState.Working(waiting)
        pending.value = Prompt(id, value)
    }

    /** The resumed Activity and the receiver run on Main. Consume before launching. */
    fun present(prompt: Prompt<T>, receipt: InstallReceipt, error: String, launch: (T) -> Unit) {
        synchronized(this) {
            if (pending.value !== prompt || active != prompt.id) return
            pending.value = null
        }
        try {
            launch(prompt.value)
        } catch (_: RuntimeException) {
            complete(prompt.id, receipt) { InstallState.Failed(error) }
        }
    }

    @Synchronized fun complete(id: InstallId, receipt: InstallReceipt, result: (ApkCheck?) -> InstallState) {
        if (accepts(id, receipt)) finish(receipt, result)
    }

    private fun finish(receipt: InstallReceipt, result: (ApkCheck?) -> InstallState) {
        val reviewed = active?.let { retry.finish(it.session, it.pkg) }
        active = null
        attempt = null
        pending.value = null
        receipt.clear()
        current.value = result(reviewed)
    }

    @Synchronized fun dismiss(shown: InstallState): Boolean {
        if (current.value !== shown || (shown !is InstallState.Failed && shown !is InstallState.Done)) return false
        current.value = InstallState.Idle
        return true
    }
}

/** Main-thread only. A restarted batch can include the very same package again. */
internal class InstallQueue {
    class Item(val pkg: String)
    private var current: Item? = null
    private var submitted: Item? = null

    fun next(pkg: String) { current = Item(pkg) }
    fun clear() { current = null; submitted = null }
    fun itemFor(pkg: String): Item? = current?.takeIf { it.pkg == pkg }
    fun submit(pkg: String) { submitted = itemFor(pkg) }
    fun take(): Item? {
        val owner = submitted
        submitted = null
        return owner?.takeIf { it === current }
    }
    fun owns(item: Item?): Boolean = item != null && item === current
}
