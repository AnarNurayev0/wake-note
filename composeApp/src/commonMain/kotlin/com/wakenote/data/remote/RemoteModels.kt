package com.wakenote.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RemoteFolder(
    val id: String,
    @SerialName("user_id") val userId: String,
    val name: String,
    @SerialName("color_hex") val colorHex: String? = null,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null
)

@Serializable
data class RemoteTag(
    val id: String,
    @SerialName("user_id") val userId: String,
    val name: String,
    @SerialName("color_hex") val colorHex: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null
)

@Serializable
data class RemoteNote(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("folder_id") val folderId: String? = null,
    val title: String = "",
    val content: String = "",
    @SerialName("is_pinned") val isPinned: Boolean = false,
    @SerialName("color_hex") val colorHex: String? = null,
    @SerialName("reminder_enabled") val reminderEnabled: Boolean = false,
    @SerialName("reminder_type") val reminderType: String = "NONE",
    @SerialName("remind_at") val remindAt: String? = null,
    @SerialName("remind_local_time") val remindLocalTime: String? = null,
    @SerialName("remind_timezone") val remindTimezone: String? = null,
    @SerialName("remind_repeat_daily") val remindRepeatDaily: Boolean = false,
    @SerialName("wake_reminder_enabled") val wakeReminderEnabled: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null
)

@Serializable
data class RemoteNoteTag(
    @SerialName("note_id") val noteId: String,
    @SerialName("tag_id") val tagId: String,
    @SerialName("user_id") val userId: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null
)
