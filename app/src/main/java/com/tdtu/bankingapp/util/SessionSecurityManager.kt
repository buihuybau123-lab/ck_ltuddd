package com.tdtu.bankingapp.util

import android.content.Context
import android.os.SystemClock
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.domain.repository.AuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

sealed class SessionNavEvent {
    object LockToSessionCheck : SessionNavEvent()
    object GoToLogin : SessionNavEvent()
}

@Singleton
class SessionSecurityManager @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val auth: FirebaseAuth,
    private val authRepository: AuthRepository,
    private val pendingHolder: PendingTransactionHolder
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var currentRoute: String? = null
    private var lastActiveElapsedMs: Long = SystemClock.elapsedRealtime()
    private var backgroundedElapsedMs: Long? = null
    private var lastWallWriteElapsedMs: Long = 0L
    private var isSigningOut: Boolean = false
    private var userMonitorJob: Job? = null
    private var monitoredUid: String? = null

    private val _warningSecondsLeft = MutableStateFlow<Long?>(null)
    val warningSecondsLeft: StateFlow<Long?> = _warningSecondsLeft.asStateFlow()

    private val _signOutNotice = MutableStateFlow<String?>(null)
    val signOutNotice: StateFlow<String?> = _signOutNotice.asStateFlow()

    private val _navEvents = MutableSharedFlow<SessionNavEvent>(extraBufferCapacity = 4)
    val navEvents: SharedFlow<SessionNavEvent> = _navEvents.asSharedFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val currentUid = firebaseAuth.currentUser?.uid
        if (currentUid == null) {
            monitoredUid = null
            userMonitorJob?.cancel()
            userMonitorJob = null
            backgroundedElapsedMs = null
            _warningSecondsLeft.value = null
            lastActiveElapsedMs = SystemClock.elapsedRealtime()
        } else {
            if (lastWallWriteElapsedMs == 0L) {
                lastActiveElapsedMs = SystemClock.elapsedRealtime()
            }
            if (monitoredUid != currentUid || userMonitorJob?.isActive != true) {
                monitoredUid = currentUid
                userMonitorJob?.cancel()
                userMonitorJob = scope.launch {
                    authRepository.getCurrentUserFlow().collect { user ->
                        if (user != null && !user.isActive &&
                            SessionTimeoutHelper.isAuthenticatedRoute(currentRoute)
                        ) {
                            forceSignOut(
                                "Tài khoản của bạn đã bị khóa bởi Nhân viên ngân hàng. Vui lòng liên hệ quầy giao dịch."
                            )
                        }
                    }
                }
            }
        }
    }

    init {
        auth.addAuthStateListener(authListener)
    }

    fun setCurrentRoute(route: String?) {
        currentRoute = route
        if (!SessionTimeoutHelper.isAuthenticatedRoute(route)) {
            _warningSecondsLeft.value = null
            if (route?.startsWith("login") == true || route?.startsWith("register") == true) {
                backgroundedElapsedMs = null
            }
        }
    }

    fun onUserInteraction() {
        val uid = auth.currentUser?.uid ?: return
        if (!SessionTimeoutHelper.isAuthenticatedRoute(currentRoute)) return
        // While warning countdown modal is showing, user must tap an action button on the modal.
        if (_warningSecondsLeft.value != null) return

        val nowElapsed = SystemClock.elapsedRealtime()
        lastActiveElapsedMs = nowElapsed
        if (nowElapsed - lastWallWriteElapsedMs >= 10_000L) {
            lastWallWriteElapsedMs = nowElapsed
            SessionTimeoutHelper.recordActiveWallTime(appContext, uid, System.currentTimeMillis())
        }
    }

    fun onAppStopped() {
        val uid = auth.currentUser?.uid ?: return
        if (!SessionTimeoutHelper.isAuthenticatedRoute(currentRoute)) return
        backgroundedElapsedMs = SystemClock.elapsedRealtime()
        if (_warningSecondsLeft.value == null) {
            SessionTimeoutHelper.recordActiveWallTime(appContext, uid, System.currentTimeMillis())
        }
    }

    fun onAppStarted() {
        val uid = auth.currentUser?.uid ?: run {
            backgroundedElapsedMs = null
            return
        }
        if (!SessionTimeoutHelper.isAuthenticatedRoute(currentRoute)) {
            backgroundedElapsedMs = null
            return
        }

        val bgStart = backgroundedElapsedMs
        backgroundedElapsedMs = null
        val nowElapsed = SystemClock.elapsedRealtime()
        val bgElapsed = if (bgStart != null) (nowElapsed - bgStart).coerceAtLeast(0L) else 0L
        val totalIdle = (nowElapsed - lastActiveElapsedMs).coerceAtLeast(bgElapsed)
        val savedWall = SessionTimeoutHelper.getLastActiveWallTime(appContext, uid)
        val wallExpired = SessionTimeoutHelper.isOfflineSessionExpired(savedWall, System.currentTimeMillis())

        val action = if (wallExpired) {
            SessionTimeoutHelper.TimeoutAction.SIGN_OUT
        } else {
            SessionTimeoutHelper.evaluateResumeTimeout(bgElapsed, totalIdle)
        }

        when (action) {
            SessionTimeoutHelper.TimeoutAction.SIGN_OUT -> {
                forceSignOut(
                    "Phiên đăng nhập đã tự động đăng xuất do không hoạt động quá 10 phút. Vui lòng đăng nhập lại."
                )
            }
            SessionTimeoutHelper.TimeoutAction.LOCK_TO_SESSION_CHECK -> {
                pendingHolder.clear()
                _warningSecondsLeft.value = null
                _navEvents.tryEmit(SessionNavEvent.LockToSessionCheck)
            }
            else -> {
                if (_warningSecondsLeft.value == null) {
                    lastWallWriteElapsedMs = nowElapsed
                    SessionTimeoutHelper.recordActiveWallTime(appContext, uid, System.currentTimeMillis())
                }
            }
        }
    }

    fun onForegroundTick() {
        if (isSigningOut || auth.currentUser == null || !SessionTimeoutHelper.isAuthenticatedRoute(currentRoute)) {
            if (_warningSecondsLeft.value != null) _warningSecondsLeft.value = null
            return
        }
        val elapsedIdle = (SystemClock.elapsedRealtime() - lastActiveElapsedMs).coerceAtLeast(0L)
        when (SessionTimeoutHelper.evaluateForegroundTimeout(elapsedIdle, true)) {
            SessionTimeoutHelper.TimeoutAction.SIGN_OUT -> {
                forceSignOut(
                    "Bạn đã không thao tác quá 10 phút. Hệ thống tự động đăng xuất để bảo vệ tài khoản."
                )
            }
            SessionTimeoutHelper.TimeoutAction.SHOW_WARNING -> {
                _warningSecondsLeft.value = SessionTimeoutHelper.remainingSecondsBeforeSignOut(elapsedIdle)
            }
            else -> {
                if (_warningSecondsLeft.value != null) _warningSecondsLeft.value = null
            }
        }
    }

    fun extendSession() {
        val nowElapsed = SystemClock.elapsedRealtime()
        lastActiveElapsedMs = nowElapsed
        lastWallWriteElapsedMs = nowElapsed
        _warningSecondsLeft.value = null
        auth.currentUser?.uid?.let { uid ->
            SessionTimeoutHelper.recordActiveWallTime(appContext, uid, System.currentTimeMillis())
        }
    }

    fun signOutNow() {
        forceSignOut(null)
    }

    fun markSessionUnlocked() {
        val nowElapsed = SystemClock.elapsedRealtime()
        lastActiveElapsedMs = nowElapsed
        lastWallWriteElapsedMs = nowElapsed
        backgroundedElapsedMs = null
        _warningSecondsLeft.value = null
        auth.currentUser?.uid?.let { uid ->
            SessionTimeoutHelper.recordActiveWallTime(appContext, uid, System.currentTimeMillis())
        }
    }

    fun checkOfflineSessionExpired(uid: String): Boolean {
        val savedWall = SessionTimeoutHelper.getLastActiveWallTime(appContext, uid)
        if (SessionTimeoutHelper.isOfflineSessionExpired(savedWall, System.currentTimeMillis())) {
            _signOutNotice.value =
                "Phiên đăng nhập đã hết hạn do không hoạt động quá 10 phút. Vui lòng đăng nhập lại."
            return true
        }
        return false
    }

    fun clearSignOutNotice() {
        _signOutNotice.value = null
    }

    private fun forceSignOut(notice: String?) {
        if (isSigningOut) return
        isSigningOut = true
        pendingHolder.clear()
        _warningSecondsLeft.value = null
        backgroundedElapsedMs = null
        if (!notice.isNullOrBlank()) {
            _signOutNotice.value = notice
        }
        scope.launch {
            try {
                authRepository.logout()
            } finally {
                isSigningOut = false
                _navEvents.tryEmit(SessionNavEvent.GoToLogin)
            }
        }
    }
}
