package com.aadil.novaupdater.community

import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only a structured rejection from the refresh endpoint can invalidate a saved session. */
internal fun Supa.ApiError.endsSession(): Boolean =
    status in setOf(400, 401, 403) && authCode in setOf(
        "refresh_token_not_found", "refresh_token_already_used", "session_expired", "session_not_found",
    )

/** Distinguish one login from another, even if the same person signs in again. */
internal class SessionRefresh(private val persist: (Supa.Session?) -> Unit) {
    private class Login(@Volatile var session: Supa.Session)
    @Volatile private var active: Login? = null
    private val serial = Mutex()
    private val state = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> get() = state
    val current: Supa.Session? get() = active?.session

    /** Pin the login before moving a request to IO. Refresh keeps this identity, re-login replaces it. */
    fun loginCheck(): () -> Boolean {
        val expected = active
        return { active === expected }
    }

    @Synchronized fun restore(saved: Supa.Session) {
        active = Login(saved)
        state.value = true
    }

    @Synchronized fun replace(next: Supa.Session?) {
        persist(next)
        active = next?.let { Login(it) }
        state.value = next != null
    }

    private fun requireActive(login: Login) {
        if (active !== login) throw IOException("The account changed. Please try again.")
    }

    /** No network I/O under the monitor. Sign-out must be able to win while refresh is pending. */
    @Synchronized private fun accept(login: Login, next: Supa.Session): String {
        requireActive(login)
        if (next.userId != login.session.userId || next.accessToken.isBlank() || next.refreshToken.isBlank()) {
            throw IOException("Could not verify the refreshed session. Please try again.")
        }
        persist(next)
        login.session = next
        return next.accessToken
    }

    @Synchronized private fun invalidate(login: Login) {
        if (active === login) replace(null)
    }

    /** Only an intentional guest call can return null. A failed refresh stops the original request. */
    suspend fun token(now: () -> Long, request: suspend (Supa.Session) -> Supa.Session): String? {
        val login = active ?: return null
        return serial.withLock {
            requireActive(login)
            val saved = login.session
            if (saved.expiresAt > now() + 60 && saved.accessToken.isNotBlank()) return@withLock saved.accessToken
            val next = try {
                request(saved)
            } catch (e: Supa.ApiError) {
                if (e.endsSession()) invalidate(login)
                throw e
            }
            if (next.expiresAt <= now()) throw IOException("The sign-in response expired. Please try again.")
            accept(login, next)
        }
    }
}

/** Never send an old request under a new account or deliver a late result to that account. */
internal suspend fun <T> requestForLogin(
    current: () -> Boolean,
    authorize: suspend () -> String?,
    send: suspend (String?) -> T,
): T {
    suspend fun checkLogin() {
        currentCoroutineContext().ensureActive()
        if (!current()) throw IOException("The account changed. Please try again.")
    }
    checkLogin()
    val bearer = authorize()
    checkLogin()
    val result = send(bearer)
    checkLogin()
    return result
}
