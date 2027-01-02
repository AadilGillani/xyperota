package com.aadil.novaupdater.community

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aadil.novaupdater.core.DeviceInfo
import com.aadil.novaupdater.core.DeviceInfoReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Who you are in Communities and what you've joined, shared by every Communities screen. */
class CommunityViewModel(app: Application) : AndroidViewModel(app) {

    val device: DeviceInfo? = runCatching { DeviceInfoReader.read() }.getOrNull()
    val codename: String get() = device?.codename.orEmpty()
    val phoneName: String get() = device?.marketName.orEmpty()
    /** This phone's ROM build, filled in on new posts so others know what you're running. */
    val build: String get() = device?.romBuild?.raw.orEmpty()

    val signedIn: StateFlow<Boolean> = Supa.signedIn

    private val _profile = MutableStateFlow<Profile?>(null)
    val profile: StateFlow<Profile?> = _profile

    private val _members = MutableStateFlow<Map<Long, Membership>>(emptyMap())
    val members: StateFlow<Map<Long, Membership>> = _members

    private val _myPhone = MutableStateFlow<Community?>(null)
    val myPhone: StateFlow<Community?> = _myPhone

    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    /** Set when you've signed in but haven't picked a username yet. */
    private val _needsUsername = MutableStateFlow(false)
    val needsUsername: StateFlow<Boolean> = _needsUsername

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _directory = MutableStateFlow<Directory>(Directory.Loading)
    internal val directory: StateFlow<Directory> = _directory
    private var refreshJob: Job? = null
    private var refreshNumber = 0

    init {
        Supa.init(app)
        viewModelScope.launch {
            signedIn.collect { active ->
                if (!active) {
                    _profile.value = null
                    _members.value = emptyMap()
                    _needsUsername.value = false
                    _unread.value = 0
                }
            }
        }
        refresh()
    }

    fun say(text: String?) { _message.value = text }

    /** Runs a backend call and shows any error as a message. */
    fun act(success: String? = null, then: suspend () -> Unit = {}, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                if (success != null) say(success)
                then()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say(e.message ?: "Something went wrong")
            }
        }
    }

    fun refresh() {
        if (!Supa.configured) return
        val number = ++refreshNumber
        val sameLogin = Supa.loginCheck()
        val current = { number == refreshNumber && sameLogin() }
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _loading.value = true
            try {
                if (_directory.value != Directory.Standard) {
                    val result = loadDirectory()
                    if (number != refreshNumber) return@launch
                    // A rejected refresh may sign us out. Keep the read-only access message in that case.
                    val rejected = Supa.session == null && result is Directory.Browse &&
                        result.failure == Directory.Failure.ACCESS
                    if (!sameLogin() && !rejected) return@launch
                    _directory.value = result
                    if (result != Directory.Standard) {
                        _profile.value = null
                        _members.value = emptyMap()
                        _needsUsername.value = false
                        return@launch
                    }
                }
                val p = if (Supa.session != null) CommunityRepo.myProfile() else null
                if (!current() || (p != null && p.id != Supa.session?.userId)) return@launch
                _profile.value = p
                _needsUsername.value = Supa.session != null && p == null
                val members = if (p != null) CommunityRepo.memberships() else emptyMap()
                if (!current()) return@launch
                _members.value = members
                val phone = if (codename.isNotBlank()) {
                    runCatching { CommunityRepo.deviceCommunity(codename, phoneName) }.getOrNull()
                } else null
                currentCoroutineContext().ensureActive()
                if (!current()) return@launch
                _myPhone.value = phone
                val unread = if (p != null) runCatching { CommunityRepo.unreadCount() }.getOrDefault(0) else 0
                currentCoroutineContext().ensureActive()
                if (!current()) return@launch
                _unread.value = unread
                if (p != null && phone != null) {
                    rememberPhoneMembership(
                        done = autoJoinDone(p.id), phoneId = phone.id, members = _members.value,
                        current = { current() && !autoJoinDone(p.id) },
                        join = { CommunityRepo.join(phone.id) },
                        read = { CommunityRepo.memberships() },
                    ) { confirmed ->
                        _members.value = confirmed
                        markAutoJoined(p.id)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (current()) say(e.message)
            } finally {
                if (number == refreshNumber) {
                    if (_directory.value == Directory.Loading)
                        _directory.value = Directory.Browse(bundledGroups, Directory.Failure.UNAVAILABLE)
                    _loading.value = false
                }
            }
        }
    }

    private fun prefs() = getApplication<Application>().getSharedPreferences("community_prefs", 0)
    private fun autoJoinDone(user: String) = prefs().getBoolean("auto_joined_$user", false)
    private fun markAutoJoined(user: String) = prefs().edit().putBoolean("auto_joined_$user", true).apply()

    fun afterSignIn() {
        refresh()
        if (_directory.value == Directory.Standard) CommunityInboxWorker.schedule(getApplication())
    }

    fun createProfile(username: String, onDone: () -> Unit) = act(then = { refresh(); onDone() }) {
        if (!CommunityRepo.usernameAvailable(username)) throw Supa.ApiError(0, "That username is taken or not allowed")
        CommunityRepo.createProfile(username, codename.ifBlank { null }, phoneName.ifBlank { null })
    }

    fun toggleJoin(c: Community) {
        val user = Supa.session?.userId ?: run { say("Sign in to join communities"); return }
        val joined = c.id in _members.value
        act(then = { _members.value = CommunityRepo.memberships() }) {
            if (joined) CommunityRepo.leave(c.id) else CommunityRepo.join(c.id)
            if (c.id == _myPhone.value?.id) markAutoJoined(user)
        }
    }

    fun toggleBell(c: Community) {
        val m = _members.value[c.id] ?: return
        act(success = if (m.notify) "You won't hear about new posts here" else "You'll hear about every new post here",
            then = { _members.value = CommunityRepo.memberships() }) { CommunityRepo.setBell(c.id, !m.notify) }
    }

    fun signOut() = act(then = { refresh() }) {
        CommunityInboxWorker.cancel(getApplication())
        Supa.signOut()
        _profile.value = null
        _members.value = emptyMap()
    }

    fun deleteAccount(onDone: () -> Unit) = act(success = "Your account and everything you posted are deleted", then = { refresh(); onDone() }) {
        CommunityInboxWorker.cancel(getApplication())
        CommunityRepo.deleteAccount()
    }

    fun refreshUnread() = viewModelScope.launch {
        val current = Supa.loginCheck()
        val profile = _profile.value ?: return@launch
        val count = runCatching { CommunityRepo.unreadCount() }.getOrNull()
        currentCoroutineContext().ensureActive()
        if (count != null && current() && _profile.value === profile) _unread.value = count
    }
}
