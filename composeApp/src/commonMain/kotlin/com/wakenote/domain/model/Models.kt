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

data class Folder(
    val id: String,
    val userId: String,
    val name: String,
    val colorHex: String? = null,
    val sortOrder: Int = 0,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPSERT
)

data class Tag(
    val id: String,
    val userId: String,
    val name: String,
    val colorHex: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPSERT
)

data class Note(
    val id: String,
    val userId: String,
    val folderId: String? = null,
    val title: String,
    val content: String,
    val isPinned: Boolean = false,
    val colorHex: String? = null,
    val reminderEnabled: Boolean = false,
    val reminderType: ReminderType = ReminderType.NONE,
    val remindAtMs: Long? = null,
    val remindLocalTime: String? = null,
    val remindTimezone: String? = null,
    val remindRepeatDaily: Boolean = false,
    val wakeReminderEnabled: Boolean = false,
    val tags: List<Tag> = emptyList(),
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPSERT
)

sealed interface SyncState {
    data object LocalOnly : SyncState
    data object Idle : SyncState
    data object Syncing : SyncState
    data object Live : SyncState
    data class Error(val message: String) : SyncState
}

enum class NoteColorPreset(val label: String, val hex: String?) {
    NONE("Default", null),
    INDIGO("Indigo", "#4F46E5"),
    AMBER("Amber", "#F59E0B"),
    EMERALD("Sage", "#10B981"),
    ROSE("Rose", "#E11D48"),
    SKY("Sky", "#0EA5E9")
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
