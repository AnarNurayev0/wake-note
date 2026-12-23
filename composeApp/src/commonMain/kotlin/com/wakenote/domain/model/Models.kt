package com.wakenote.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ReminderType {
    NONE,
    TIME_ONLY,
    DATE_TIME
}

@Serializable
enum class SyncStatus {
    SYNCED,
    PENDING_UPSERT,
    PENDING_DELETE
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Serializable
data class UserProfile(
    val id: String,
    val email: String?,
    val displayName: String?,
    val avatarUrl: String? = null,
    val isOfflineDemo: Boolean = false
)

sealed interface AuthState {
    data object Initializing : AuthState
    data object SignedOut : AuthState
    data class Authenticated(val user: UserProfile) : AuthState
    data class Error(val message: String) : AuthState
}

data class NoteSummary(
    val id: String,
    val title: String,
    val contentPreview: String,
    val isPinned: Boolean,
    val reminderType: ReminderType,
    val reminderEnabled: Boolean,
    val remindLocalTime: String?,
    val wakeReminderEnabled: Boolean,
    val updatedAtMs: Long,
    val syncStatus: SyncStatus
)
