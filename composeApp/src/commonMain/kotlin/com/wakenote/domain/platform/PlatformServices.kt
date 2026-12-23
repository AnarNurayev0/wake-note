package com.wakenote.domain.platform

/**
 * Clean platform boundaries (Android vs. Windows vs. Linux).
 * Concrete implementations live in androidMain / desktopMain (Phase 3 & 4).
 */
interface GoogleAuthLauncher {
    /**
     * Initiates Google sign-in on the current platform.
     * - Android: Google Credential Manager -> ID token
     * - Desktop: PKCE OAuth loopback server in system browser
     */
    suspend fun signIn(): Result<GoogleAuthPayload>
}

sealed interface GoogleAuthPayload {
    data class NativeIdToken(val idToken: String, val rawNonce: String?) : GoogleAuthPayload
    data class OAuthCode(val code: String) : GoogleAuthPayload
    data object HandledBySupabase : GoogleAuthPayload
}

interface ReminderScheduler {
    fun scheduleNoteReminder(noteId: String, triggerAtEpochMs: Long, title: String, body: String)
    fun cancelNoteReminder(noteId: String)
    fun rescheduleAll()
}

interface WakeListener {
    fun start(onWakeOrBoot: (reason: WakeReason) -> Unit)
    fun stop()
}

enum class WakeReason {
    COLD_BOOT,
    APP_LAUNCH,
    SYSTEM_RESUME,
    SESSION_UNLOCK
}

interface AutoStartManager {
    val isSupported: Boolean
    fun isEnabled(): Boolean
    fun setEnabled(enabled: Boolean): Result<Unit>
}

interface PlatformInfo {
    val osName: String
    val isDesktop: Boolean
    val supportsBootWakeListener: Boolean
}
