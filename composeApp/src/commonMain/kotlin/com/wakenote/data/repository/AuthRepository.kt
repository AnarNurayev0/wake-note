package com.wakenote.data.repository

import com.wakenote.core.config.WakeNoteConfig
import com.wakenote.data.local.WakeNoteDatabase
import com.wakenote.domain.model.AuthState
import com.wakenote.domain.model.ThemeMode
import com.wakenote.domain.model.UserProfile
import com.wakenote.domain.platform.GoogleAuthLauncher
import com.wakenote.domain.platform.GoogleAuthPayload
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AuthRepository(
    private val supabaseClient: SupabaseClient?,
    private val googleAuthLauncher: GoogleAuthLauncher,
    private val database: WakeNoteDatabase
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _authState = MutableStateFlow<AuthState>(AuthState.Initializing)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _isConfigured = MutableStateFlow(WakeNoteConfig.isSupabaseConfigured)
    val isSupabaseConfigured: StateFlow<Boolean> = _isConfigured.asStateFlow()

    init {
        observeSupabaseSession()
    }

    private fun observeSupabaseSession() {
        val client = supabaseClient
        if (client == null) {
            val savedDemo = database.wakeNoteDatabaseQueries.selectMeta(KEY_DEMO_MODE).executeAsOneOrNull()
            _authState.value = if (savedDemo == "true") {
                AuthState.Authenticated(demoUser())
            } else {
                AuthState.SignedOut
            }
            return
        }

        scope.launch {
            client.auth.sessionStatus.collectLatest { status ->
                when (status) {
                    is SessionStatus.Initializing -> {
                        _authState.value = AuthState.Initializing
                    }
                    is SessionStatus.Authenticated -> {
                        val user = status.session.user
                        _authState.value = AuthState.Authenticated(
                            UserProfile(
                                id = user?.id.orEmpty(),
                                email = user?.email,
                                displayName = user?.userMetadata?.get("full_name")
                                    ?.toString()?.trim('"')
                                    ?: user?.email?.substringBefore("@")
                                    ?: "WakeNote User",
                                avatarUrl = user?.userMetadata?.get("avatar_url")
                                    ?.toString()?.trim('"'),
                                isOfflineDemo = false
                            )
                        )
                    }
                    is SessionStatus.NotAuthenticated -> {
                        val savedDemo = database.wakeNoteDatabaseQueries.selectMeta(KEY_DEMO_MODE).executeAsOneOrNull()
                        _authState.value = if (savedDemo == "true") {
                            AuthState.Authenticated(demoUser())
                        } else {
                            AuthState.SignedOut
                        }
                    }
                    is SessionStatus.RefreshFailure -> {
                        _authState.value = AuthState.Error("Session refresh failed. Please sign in again.")
                    }
                }
            }
        }
    }

    suspend fun signInWithGoogle(): Result<Unit> {
        val client = supabaseClient
            ?: return Result.failure(
                IllegalStateException(
                    "Supabase keys are not configured yet. Add them to wakenote.properties or use Continue Offline."
                )
            )

        return runCatching {
            when (val payload = googleAuthLauncher.signIn().getOrThrow()) {
                is GoogleAuthPayload.NativeIdToken -> {
                    client.auth.signInWith(IDToken) {
                        idToken = payload.idToken
                        provider = Google
                        nonce = payload.rawNonce
                    }
                }
                is GoogleAuthPayload.OAuthCode -> {
                    client.auth.exchangeCodeForSession(payload.code)
                }
                is GoogleAuthPayload.HandledBySupabase -> Unit
            }
            database.wakeNoteDatabaseQueries.deleteMeta(KEY_DEMO_MODE)
            Unit
        }.onFailure { error ->
            _authState.value = AuthState.Error(error.message ?: "Google sign-in failed.")
        }
    }

    fun continueOfflineDemo() {
        database.wakeNoteDatabaseQueries.upsertMeta(KEY_DEMO_MODE, "true")
        _authState.value = AuthState.Authenticated(demoUser())
    }

    suspend fun signOut() {
        database.wakeNoteDatabaseQueries.deleteMeta(KEY_DEMO_MODE)
        runCatching { supabaseClient?.auth?.signOut() }
        _authState.value = AuthState.SignedOut
    }

    fun clearError() {
        if (_authState.value is AuthState.Error) {
            _authState.value = AuthState.SignedOut
        }
    }

    fun loadThemeMode(): ThemeMode {
        val raw = database.wakeNoteDatabaseQueries.selectMeta(KEY_THEME_MODE).executeAsOneOrNull()
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun saveThemeMode(mode: ThemeMode) {
        database.wakeNoteDatabaseQueries.upsertMeta(KEY_THEME_MODE, mode.name)
    }

    private fun demoUser() = UserProfile(
        id = LOCAL_DEMO_USER_ID,
        email = "offline@wakenote.local",
        displayName = "Local Workspace",
        isOfflineDemo = true
    )

    companion object {
        const val LOCAL_DEMO_USER_ID = "00000000-0000-0000-0000-000000000001"
        private const val KEY_DEMO_MODE = "offline_demo_mode"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
