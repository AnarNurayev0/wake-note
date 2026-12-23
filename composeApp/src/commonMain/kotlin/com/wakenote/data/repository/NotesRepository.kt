package com.wakenote.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import com.wakenote.core.util.currentTimeMillis
import com.wakenote.core.util.epochMsToIsoUtc
import com.wakenote.core.util.isoUtcToEpochMs
import com.wakenote.core.util.randomUuid
import com.wakenote.data.local.Local_folders
import com.wakenote.data.local.Local_notes
import com.wakenote.data.local.Local_tags
import com.wakenote.data.local.WakeNoteDatabase
import com.wakenote.data.remote.RemoteFolder
import com.wakenote.data.remote.RemoteNote
import com.wakenote.data.remote.RemoteNoteTag
import com.wakenote.data.remote.RemoteTag
import com.wakenote.domain.model.Folder
import com.wakenote.domain.model.Note
import com.wakenote.domain.model.ReminderType
import com.wakenote.domain.model.SyncState
import com.wakenote.domain.model.SyncStatus
import com.wakenote.domain.model.Tag
import com.wakenote.domain.model.UserProfile
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.HasRecord
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecordOrNull
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class NotesRepository(
    private val database: WakeNoteDatabase,
    private val supabaseClient: SupabaseClient?
) {
    private val queries = database.wakeNoteDatabaseQueries
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val syncMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _syncState = MutableStateFlow<SyncState>(SyncState.LocalOnly)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private var activeUser: UserProfile? = null
    private var realtimeChannel: RealtimeChannel? = null
    private var realtimeJob: Job? = null

    // -------------------------------------------------------------------------
    // Reactive Local Queries (Offline-First)
    // -------------------------------------------------------------------------

    fun observeFolders(userId: String): Flow<List<Folder>> =
        queries.selectActiveFolders(userId)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows -> rows.map { it.toDomain() } }

    fun observeTags(userId: String): Flow<List<Tag>> =
        queries.selectActiveTags(userId)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows -> rows.map { it.toDomain() } }

    fun observeNotes(userId: String): Flow<List<Note>> {
        val notesFlow = queries.selectActiveNotes(userId).asFlow().mapToList(Dispatchers.Default)
        val tagsFlow = queries.selectActiveTags(userId).asFlow().mapToList(Dispatchers.Default)
        val linksFlow = queries.selectActiveNoteTagsForUser(userId).asFlow().mapToList(Dispatchers.Default)

        return combine(notesFlow, tagsFlow, linksFlow) { noteRows, tagRows, linkRows ->
            val tagsById = tagRows.associate { it.id to it.toDomain() }
            val tagsByNote = linkRows.groupBy({ it.note_id }, { tagsById[it.tag_id] })
                .mapValues { (_, list) -> list.filterNotNull().sortedBy { it.name.lowercase() } }

            noteRows.map { row ->
                row.toDomain(tags = tagsByNote[row.id].orEmpty())
            }
        }
    }

    fun observePendingOpCount(): Flow<Long> =
        queries.countPendingOps()
            .asFlow()
            .mapToOne(Dispatchers.Default)

    fun observeActiveNoteCount(userId: String): Flow<Long> =
        queries.countActiveNotes(userId)
            .asFlow()
            .mapToOne(Dispatchers.Default)

    fun observeWakeNotes(userId: String): Flow<List<Note>> =
        observeNotes(userId).map { list -> list.filter { it.wakeReminderEnabled } }

    // -------------------------------------------------------------------------
    // CRUD: Notes (Local write + Outbox + Background Cloud Push)
    // -------------------------------------------------------------------------

    suspend fun createNote(
        userId: String,
        title: String = "",
        content: String = "",
        folderId: String? = null,
        isPinned: Boolean = false,
        colorHex: String? = null,
        wakeReminderEnabled: Boolean = false
    ): Note = withContext(Dispatchers.Default) {
        val now = currentTimeMillis()
        val id = randomUuid()
        val syncStatus = initialSyncStatus()

        database.transaction {
            queries.upsertNote(
                id = id,
                user_id = userId,
                folder_id = folderId,
                title = title,
                content = content,
                is_pinned = if (isPinned) 1L else 0L,
                color_hex = colorHex,
                reminder_enabled = 0L,
                reminder_type = ReminderType.NONE.name,
                remind_at_ms = null,
                remind_local_time = null,
                remind_timezone = null,
                remind_repeat_daily = 0L,
                wake_reminder_enabled = if (wakeReminderEnabled) 1L else 0L,
                created_at_ms = now,
                updated_at_ms = now,
                deleted_at_ms = null,
                sync_status = syncStatus.name
            )
            enqueueNoteIfCloud(
                RemoteNote(
                    id = id,
                    userId = userId,
                    folderId = folderId,
                    title = title,
                    content = content,
                    isPinned = isPinned,
                    colorHex = colorHex,
                    wakeReminderEnabled = wakeReminderEnabled,
                    createdAt = epochMsToIsoUtc(now),
                    updatedAt = epochMsToIsoUtc(now),
                    deletedAt = null
                ),
                opType = OP_UPSERT,
                now = now
            )
        }

        triggerBackgroundSync()

        Note(
            id = id,
            userId = userId,
            folderId = folderId,
            title = title,
            content = content,
            isPinned = isPinned,
            colorHex = colorHex,
            wakeReminderEnabled = wakeReminderEnabled,
            createdAtMs = now,
            updatedAtMs = now,
            syncStatus = syncStatus
        )
    }

    suspend fun updateNote(
        noteId: String,
        title: String,
        content: String,
        folderId: String?,
        isPinned: Boolean,
        colorHex: String?,
        wakeReminderEnabled: Boolean
    ) = withContext(Dispatchers.Default) {
        val existing = queries.selectNoteById(noteId).executeAsOneOrNull() ?: return@withContext
        val now = currentTimeMillis()
        val syncStatus = initialSyncStatus()

        database.transaction {
            queries.upsertNote(
                id = existing.id,
                user_id = existing.user_id,
                folder_id = folderId,
                title = title,
                content = content,
                is_pinned = if (isPinned) 1L else 0L,
                color_hex = colorHex,
                reminder_enabled = existing.reminder_enabled,
                reminder_type = existing.reminder_type,
                remind_at_ms = existing.remind_at_ms,
                remind_local_time = existing.remind_local_time,
                remind_timezone = existing.remind_timezone,
                remind_repeat_daily = existing.remind_repeat_daily,
                wake_reminder_enabled = if (wakeReminderEnabled) 1L else 0L,
                created_at_ms = existing.created_at_ms,
                updated_at_ms = now,
                deleted_at_ms = existing.deleted_at_ms,
                sync_status = syncStatus.name
            )
            enqueueNoteIfCloud(
                RemoteNote(
                    id = existing.id,
                    userId = existing.user_id,
                    folderId = folderId,
                    title = title,
                    content = content,
                    isPinned = isPinned,
                    colorHex = colorHex,
                    reminderEnabled = existing.reminder_enabled == 1L,
                    reminderType = existing.reminder_type,
                    remindAt = existing.remind_at_ms?.let(::epochMsToIsoUtc),
                    remindLocalTime = existing.remind_local_time,
                    remindTimezone = existing.remind_timezone,
                    remindRepeatDaily = existing.remind_repeat_daily == 1L,
                    wakeReminderEnabled = wakeReminderEnabled,
                    createdAt = epochMsToIsoUtc(existing.created_at_ms),
                    updatedAt = epochMsToIsoUtc(now),
                    deletedAt = existing.deleted_at_ms?.let(::epochMsToIsoUtc)
                ),
                opType = OP_UPSERT,
                now = now
            )
        }

        triggerBackgroundSync()
    }

    suspend fun togglePin(noteId: String) = withContext(Dispatchers.Default) {
        val existing = queries.selectNoteById(noteId).executeAsOneOrNull() ?: return@withContext
        updateNote(
            noteId = noteId,
            title = existing.title,
            content = existing.content,
            folderId = existing.folder_id,
            isPinned = existing.is_pinned != 1L,
            colorHex = existing.color_hex,
            wakeReminderEnabled = existing.wake_reminder_enabled == 1L
        )
    }

    suspend fun toggleWakeReminder(noteId: String) = withContext(Dispatchers.Default) {
        val existing = queries.selectNoteById(noteId).executeAsOneOrNull() ?: return@withContext
        updateNote(
            noteId = noteId,
            title = existing.title,
            content = existing.content,
            folderId = existing.folder_id,
            isPinned = existing.is_pinned == 1L,
            colorHex = existing.color_hex,
            wakeReminderEnabled = existing.wake_reminder_enabled != 1L
        )
    }

    suspend fun deleteNote(noteId: String) = withContext(Dispatchers.Default) {
        val existing = queries.selectNoteById(noteId).executeAsOneOrNull() ?: return@withContext
        val now = currentTimeMillis()
        val deleteStatus = if (isCloudActive()) SyncStatus.PENDING_DELETE else SyncStatus.SYNCED

        database.transaction {
            queries.softDeleteNote(
                deleted_at_ms = now,
                updated_at_ms = now,
                sync_status = deleteStatus.name,
                id = noteId
            )
            enqueueNoteIfCloud(
                RemoteNote(
                    id = existing.id,
                    userId = existing.user_id,
                    folderId = existing.folder_id,
                    title = existing.title,
                    content = existing.content,
                    isPinned = existing.is_pinned == 1L,
                    colorHex = existing.color_hex,
                    reminderEnabled = existing.reminder_enabled == 1L,
                    reminderType = existing.reminder_type,
                    remindAt = existing.remind_at_ms?.let(::epochMsToIsoUtc),
                    remindLocalTime = existing.remind_local_time,
                    remindTimezone = existing.remind_timezone,
                    remindRepeatDaily = existing.remind_repeat_daily == 1L,
                    wakeReminderEnabled = existing.wake_reminder_enabled == 1L,
                    createdAt = epochMsToIsoUtc(existing.created_at_ms),
                    updatedAt = epochMsToIsoUtc(now),
                    deletedAt = epochMsToIsoUtc(now)
                ),
                opType = OP_DELETE,
                now = now
            )
        }

        triggerBackgroundSync()
    }

    // -------------------------------------------------------------------------
    // CRUD: Folders
    // -------------------------------------------------------------------------

    suspend fun createFolder(userId: String, name: String, colorHex: String? = null): Folder? =
        withContext(Dispatchers.Default) {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return@withContext null
            val now = currentTimeMillis()
            val id = randomUuid()
            val sortOrder = queries.selectActiveFolders(userId).executeAsList().size
            val syncStatus = initialSyncStatus()

            database.transaction {
                queries.upsertFolder(
                    id = id,
                    user_id = userId,
                    name = trimmed,
                    color_hex = colorHex,
                    sort_order = sortOrder.toLong(),
                    created_at_ms = now,
                    updated_at_ms = now,
                    deleted_at_ms = null,
                    sync_status = syncStatus.name
                )
                enqueueFolderIfCloud(
                    RemoteFolder(
                        id = id,
                        userId = userId,
                        name = trimmed,
                        colorHex = colorHex,
                        sortOrder = sortOrder,
                        createdAt = epochMsToIsoUtc(now),
                        updatedAt = epochMsToIsoUtc(now),
                        deletedAt = null
                    ),
                    opType = OP_UPSERT,
                    now = now
                )
            }

            triggerBackgroundSync()

            Folder(id, userId, trimmed, colorHex, sortOrder, now, now, syncStatus)
        }

    suspend fun deleteFolder(folderId: String) = withContext(Dispatchers.Default) {
        val existing = queries.selectFolderById(folderId).executeAsOneOrNull() ?: return@withContext
        val now = currentTimeMillis()
        val status = if (isCloudActive()) SyncStatus.PENDING_DELETE else SyncStatus.SYNCED
        val upsertStatus = initialSyncStatus()

        database.transaction {
            val affectedNotes = queries.selectNotesByFolder(existing.user_id, folderId).executeAsList()
            affectedNotes.forEach { note ->
                queries.clearFolderFromNote(now, upsertStatus.name, note.id)
                enqueueNoteIfCloud(
                    note.toRemote(folderIdOverride = null, updatedAtMs = now),
                    opType = OP_UPSERT,
                    now = now
                )
            }
            queries.softDeleteFolder(now, now, status.name, folderId)
            enqueueFolderIfCloud(
                RemoteFolder(
                    id = existing.id,
                    userId = existing.user_id,
                    name = existing.name,
                    colorHex = existing.color_hex,
                    sortOrder = existing.sort_order.toInt(),
                    createdAt = epochMsToIsoUtc(existing.created_at_ms),
                    updatedAt = epochMsToIsoUtc(now),
                    deletedAt = epochMsToIsoUtc(now)
                ),
                opType = OP_DELETE,
                now = now
            )
        }

        triggerBackgroundSync()
    }

    // -------------------------------------------------------------------------
    // CRUD: Tags & Note-Tag Associations
    // -------------------------------------------------------------------------

    suspend fun createTag(userId: String, name: String, colorHex: String? = null): Tag? =
        withContext(Dispatchers.Default) {
            val trimmed = name.trim().removePrefix("#").trim()
            if (trimmed.isEmpty()) return@withContext null
            val existing = queries.selectActiveTags(userId).executeAsList()
                .firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
            if (existing != null) return@withContext existing.toDomain()

            val now = currentTimeMillis()
            val id = randomUuid()
            val syncStatus = initialSyncStatus()

            database.transaction {
                queries.upsertTag(
                    id = id,
                    user_id = userId,
                    name = trimmed,
                    color_hex = colorHex,
                    created_at_ms = now,
                    updated_at_ms = now,
                    deleted_at_ms = null,
                    sync_status = syncStatus.name
                )
                enqueueTagIfCloud(
                    RemoteTag(
                        id = id,
                        userId = userId,
                        name = trimmed,
                        colorHex = colorHex,
                        createdAt = epochMsToIsoUtc(now),
                        updatedAt = epochMsToIsoUtc(now),
                        deletedAt = null
                    ),
                    opType = OP_UPSERT,
                    now = now
                )
            }

            triggerBackgroundSync()

            Tag(id, userId, trimmed, colorHex, now, now, syncStatus)
        }

    suspend fun deleteTag(tagId: String) = withContext(Dispatchers.Default) {
        val existing = queries.selectTagById(tagId).executeAsOneOrNull() ?: return@withContext
        val now = currentTimeMillis()
        val status = if (isCloudActive()) SyncStatus.PENDING_DELETE else SyncStatus.SYNCED

        database.transaction {
            queries.softDeleteTag(now, now, status.name, tagId)
            enqueueTagIfCloud(
                RemoteTag(
                    id = existing.id,
                    userId = existing.user_id,
                    name = existing.name,
                    colorHex = existing.color_hex,
                    createdAt = epochMsToIsoUtc(existing.created_at_ms),
                    updatedAt = epochMsToIsoUtc(now),
                    deletedAt = epochMsToIsoUtc(now)
                ),
                opType = OP_DELETE,
                now = now
            )
        }

        triggerBackgroundSync()
    }

    suspend fun setNoteTags(userId: String, noteId: String, selectedTagIds: Set<String>) =
        withContext(Dispatchers.Default) {
            val now = currentTimeMillis()
            val existingLinks = queries.selectNoteTagsByNoteId(noteId).executeAsList()
            val existingMap = existingLinks.associateBy { it.tag_id }
            val upsertStatus = initialSyncStatus()
            val deleteStatus = if (isCloudActive()) SyncStatus.PENDING_DELETE else SyncStatus.SYNCED

            database.transaction {
                // Add or re-activate selected tags
                selectedTagIds.forEach { tagId ->
                    val current = existingMap[tagId]
                    if (current == null || current.deleted_at_ms != null) {
                        queries.upsertNoteTag(
                            note_id = noteId,
                            tag_id = tagId,
                            user_id = userId,
                            updated_at_ms = now,
                            deleted_at_ms = null,
                            sync_status = upsertStatus.name
                        )
                        enqueueNoteTagIfCloud(
                            RemoteNoteTag(
                                noteId = noteId,
                                tagId = tagId,
                                userId = userId,
                                updatedAt = epochMsToIsoUtc(now),
                                deletedAt = null
                            ),
                            opType = OP_UPSERT,
                            now = now
                        )
                    }
                }
                // Soft-delete unselected active tags
                existingLinks.forEach { link ->
                    if (link.deleted_at_ms == null && link.tag_id !in selectedTagIds) {
                        queries.upsertNoteTag(
                            note_id = noteId,
                            tag_id = link.tag_id,
                            user_id = userId,
                            updated_at_ms = now,
                            deleted_at_ms = now,
                            sync_status = deleteStatus.name
                        )
                        enqueueNoteTagIfCloud(
                            RemoteNoteTag(
                                noteId = noteId,
                                tagId = link.tag_id,
                                userId = userId,
                                updatedAt = epochMsToIsoUtc(now),
                                deletedAt = epochMsToIsoUtc(now)
                            ),
                            opType = OP_DELETE,
                            now = now
                        )
                    }
                }
            }

            triggerBackgroundSync()
        }

    // -------------------------------------------------------------------------
    // Cloud Sync Lifecycle & Realtime Subscriptions
    // -------------------------------------------------------------------------

    fun startSync(user: UserProfile) {
        if (activeUser?.id == user.id && activeUser?.isOfflineDemo == user.isOfflineDemo) return
        stopSync()
        activeUser = user

        if (user.isOfflineDemo || supabaseClient == null) {
            _syncState.value = SyncState.LocalOnly
            return
        }

        _syncState.value = SyncState.Idle
        scope.launch {
            syncNow()
            subscribeRealtime(user.id)
        }
    }

    fun stopSync() {
        realtimeJob?.cancel()
        realtimeJob = null
        val channel = realtimeChannel
        realtimeChannel = null
        if (channel != null && supabaseClient != null) {
            scope.launch {
                runCatching { supabaseClient.realtime.removeChannel(channel) }
            }
        }
        activeUser = null
        _syncState.value = if (supabaseClient == null) SyncState.LocalOnly else SyncState.Idle
    }

    fun triggerBackgroundSync() {
        if (!isCloudActive()) return
        scope.launch { syncNow() }
    }

    suspend fun syncNow(): Result<Unit> = withContext(Dispatchers.Default) {
        val user = activeUser
        val client = supabaseClient
        if (user == null || user.isOfflineDemo || client == null) {
            _syncState.value = SyncState.LocalOnly
            return@withContext Result.success(Unit)
        }

        syncMutex.withLock {
            _syncState.value = SyncState.Syncing
            runCatching {
                pushPendingOps(client)
                pullAllDeltas(client, user.id)
            }.onSuccess {
                _syncState.value = if (realtimeChannel != null) SyncState.Live else SyncState.Idle
            }.onFailure { err ->
                _syncState.value = SyncState.Error(err.message ?: "Sync failed")
            }
        }
    }

    private suspend fun pushPendingOps(client: SupabaseClient) {
        val ops = queries.selectPendingOps(50L).executeAsList()
        for (op in ops) {
            try {
                when (op.entity_type) {
                    ENTITY_FOLDER -> {
                        val dto = json.decodeFromString<RemoteFolder>(op.payload_json)
                        val saved = client.postgrest.from(TABLE_FOLDERS)
                            .upsert(dto) { select() }
                            .decodeSingle<RemoteFolder>()
                        val serverMs = saved.updatedAt?.let(::isoUtcToEpochMs) ?: currentTimeMillis()
                        queries.updateFolderSyncStatus(SyncStatus.SYNCED.name, serverMs, saved.id)
                    }
                    ENTITY_TAG -> {
                        val dto = json.decodeFromString<RemoteTag>(op.payload_json)
                        val saved = client.postgrest.from(TABLE_TAGS)
                            .upsert(dto) { select() }
                            .decodeSingle<RemoteTag>()
                        val serverMs = saved.updatedAt?.let(::isoUtcToEpochMs) ?: currentTimeMillis()
                        queries.updateTagSyncStatus(SyncStatus.SYNCED.name, serverMs, saved.id)
                    }
                    ENTITY_NOTE -> {
                        val dto = json.decodeFromString<RemoteNote>(op.payload_json)
                        val saved = client.postgrest.from(TABLE_NOTES)
                            .upsert(dto) { select() }
                            .decodeSingle<RemoteNote>()
                        val serverMs = saved.updatedAt?.let(::isoUtcToEpochMs) ?: currentTimeMillis()
                        queries.updateNoteSyncStatus(SyncStatus.SYNCED.name, serverMs, saved.id)
                    }
                    ENTITY_NOTE_TAG -> {
                        val dto = json.decodeFromString<RemoteNoteTag>(op.payload_json)
                        val saved = client.postgrest.from(TABLE_NOTE_TAGS)
                            .upsert(dto) { select() }
                            .decodeSingle<RemoteNoteTag>()
                        val serverMs = saved.updatedAt?.let(::isoUtcToEpochMs) ?: currentTimeMillis()
                        queries.updateNoteTagSyncStatus(
                            SyncStatus.SYNCED.name,
                            serverMs,
                            saved.noteId,
                            saved.tagId
                        )
                    }
                }
                queries.deletePendingOpById(op.id)
            } catch (e: Exception) {
                queries.markPendingOpRetry(e.message ?: "Push failed", op.id)
                throw e
            }
        }
    }

    private suspend fun pullAllDeltas(client: SupabaseClient, userId: String) {
        // Folders
        val foldersCursorKey = cursorKey(userId, TABLE_FOLDERS)
        val foldersSince = queries.selectMeta(foldersCursorKey).executeAsOneOrNull()
        val remoteFolders = client.postgrest.from(TABLE_FOLDERS).select {
            filter {
                eq("user_id", userId)
                if (!foldersSince.isNullOrBlank()) gt("updated_at", foldersSince)
            }
        }.decodeList<RemoteFolder>()
        remoteFolders.forEach { applyRemoteFolder(it) }
        remoteFolders.mapNotNull { it.updatedAt }.maxOrNull()?.let {
            queries.upsertMeta(foldersCursorKey, it)
        }

        // Tags
        val tagsCursorKey = cursorKey(userId, TABLE_TAGS)
        val tagsSince = queries.selectMeta(tagsCursorKey).executeAsOneOrNull()
        val remoteTags = client.postgrest.from(TABLE_TAGS).select {
            filter {
                eq("user_id", userId)
                if (!tagsSince.isNullOrBlank()) gt("updated_at", tagsSince)
            }
        }.decodeList<RemoteTag>()
        remoteTags.forEach { applyRemoteTag(it) }
        remoteTags.mapNotNull { it.updatedAt }.maxOrNull()?.let {
            queries.upsertMeta(tagsCursorKey, it)
        }

        // Notes
        val notesCursorKey = cursorKey(userId, TABLE_NOTES)
        val notesSince = queries.selectMeta(notesCursorKey).executeAsOneOrNull()
        val remoteNotes = client.postgrest.from(TABLE_NOTES).select {
            filter {
                eq("user_id", userId)
                if (!notesSince.isNullOrBlank()) gt("updated_at", notesSince)
            }
        }.decodeList<RemoteNote>()
        remoteNotes.forEach { applyRemoteNote(it) }
        remoteNotes.mapNotNull { it.updatedAt }.maxOrNull()?.let {
            queries.upsertMeta(notesCursorKey, it)
        }

        // Note Tags
        val linksCursorKey = cursorKey(userId, TABLE_NOTE_TAGS)
        val linksSince = queries.selectMeta(linksCursorKey).executeAsOneOrNull()
        val remoteLinks = client.postgrest.from(TABLE_NOTE_TAGS).select {
            filter {
                eq("user_id", userId)
                if (!linksSince.isNullOrBlank()) gt("updated_at", linksSince)
            }
        }.decodeList<RemoteNoteTag>()
        remoteLinks.forEach { applyRemoteNoteTag(it) }
        remoteLinks.mapNotNull { it.updatedAt }.maxOrNull()?.let {
            queries.upsertMeta(linksCursorKey, it)
        }
    }

    private suspend fun subscribeRealtime(userId: String) {
        val client = supabaseClient ?: return
        runCatching {
            val channel = client.realtime.channel("wakenote-sync-$userId")
            val foldersFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = TABLE_FOLDERS
            }
            val tagsFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = TABLE_TAGS
            }
            val notesFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = TABLE_NOTES
            }
            val linksFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = TABLE_NOTE_TAGS
            }

            realtimeChannel = channel
            realtimeJob = scope.launch {
                launch {
                    foldersFlow.collect { action ->
                        val dto = (action as? HasRecord)?.decodeRecordOrNull<RemoteFolder>() ?: return@collect
                        if (dto.userId == userId) applyRemoteFolder(dto)
                    }
                }
                launch {
                    tagsFlow.collect { action ->
                        val dto = (action as? HasRecord)?.decodeRecordOrNull<RemoteTag>() ?: return@collect
                        if (dto.userId == userId) applyRemoteTag(dto)
                    }
                }
                launch {
                    notesFlow.collect { action ->
                        val dto = (action as? HasRecord)?.decodeRecordOrNull<RemoteNote>() ?: return@collect
                        if (dto.userId == userId) applyRemoteNote(dto)
                    }
                }
                launch {
                    linksFlow.collect { action ->
                        val dto = (action as? HasRecord)?.decodeRecordOrNull<RemoteNoteTag>() ?: return@collect
                        if (dto.userId == userId) applyRemoteNoteTag(dto)
                    }
                }
            }

            channel.subscribe()
            _syncState.value = SyncState.Live
        }.onFailure { err ->
            realtimeChannel = null
            _syncState.value = SyncState.Error("Realtime unavailable: ${err.message ?: "offline"}")
        }
    }

    // -------------------------------------------------------------------------
    // Applying Remote Rows (skipping locally dirty rows to protect edits)
    // -------------------------------------------------------------------------

    private fun applyRemoteFolder(dto: RemoteFolder) {
        val local = queries.selectFolderById(dto.id).executeAsOneOrNull()
        if (local != null && local.sync_status != SyncStatus.SYNCED.name) return
        val now = currentTimeMillis()
        queries.upsertFolder(
            id = dto.id,
            user_id = dto.userId,
            name = dto.name,
            color_hex = dto.colorHex,
            sort_order = dto.sortOrder.toLong(),
            created_at_ms = dto.createdAt?.let(::isoUtcToEpochMs) ?: now,
            updated_at_ms = dto.updatedAt?.let(::isoUtcToEpochMs) ?: now,
            deleted_at_ms = dto.deletedAt?.let(::isoUtcToEpochMs),
            sync_status = SyncStatus.SYNCED.name
        )
        dto.updatedAt?.let { queries.upsertMeta(cursorKey(dto.userId, TABLE_FOLDERS), it) }
    }

    private fun applyRemoteTag(dto: RemoteTag) {
        val local = queries.selectTagById(dto.id).executeAsOneOrNull()
        if (local != null && local.sync_status != SyncStatus.SYNCED.name) return
        val now = currentTimeMillis()
        queries.upsertTag(
            id = dto.id,
            user_id = dto.userId,
            name = dto.name,
            color_hex = dto.colorHex,
            created_at_ms = dto.createdAt?.let(::isoUtcToEpochMs) ?: now,
            updated_at_ms = dto.updatedAt?.let(::isoUtcToEpochMs) ?: now,
            deleted_at_ms = dto.deletedAt?.let(::isoUtcToEpochMs),
            sync_status = SyncStatus.SYNCED.name
        )
        dto.updatedAt?.let { queries.upsertMeta(cursorKey(dto.userId, TABLE_TAGS), it) }
    }

    private fun applyRemoteNote(dto: RemoteNote) {
        val local = queries.selectNoteById(dto.id).executeAsOneOrNull()
        if (local != null && local.sync_status != SyncStatus.SYNCED.name) return
        val now = currentTimeMillis()
        queries.upsertNote(
            id = dto.id,
            user_id = dto.userId,
            folder_id = dto.folderId,
            title = dto.title,
            content = dto.content,
            is_pinned = if (dto.isPinned) 1L else 0L,
            color_hex = dto.colorHex,
            reminder_enabled = if (dto.reminderEnabled) 1L else 0L,
            reminder_type = dto.reminderType,
            remind_at_ms = dto.remindAt?.let(::isoUtcToEpochMs),
            remind_local_time = dto.remindLocalTime,
            remind_timezone = dto.remindTimezone,
            remind_repeat_daily = if (dto.remindRepeatDaily) 1L else 0L,
            wake_reminder_enabled = if (dto.wakeReminderEnabled) 1L else 0L,
            created_at_ms = dto.createdAt?.let(::isoUtcToEpochMs) ?: now,
            updated_at_ms = dto.updatedAt?.let(::isoUtcToEpochMs) ?: now,
            deleted_at_ms = dto.deletedAt?.let(::isoUtcToEpochMs),
            sync_status = SyncStatus.SYNCED.name
        )
        dto.updatedAt?.let { queries.upsertMeta(cursorKey(dto.userId, TABLE_NOTES), it) }
    }

    private fun applyRemoteNoteTag(dto: RemoteNoteTag) {
        val local = queries.selectNoteTagByKey(dto.noteId, dto.tagId).executeAsOneOrNull()
        if (local != null && local.sync_status != SyncStatus.SYNCED.name) return
        val now = currentTimeMillis()
        queries.upsertNoteTag(
            note_id = dto.noteId,
            tag_id = dto.tagId,
            user_id = dto.userId,
            updated_at_ms = dto.updatedAt?.let(::isoUtcToEpochMs) ?: now,
            deleted_at_ms = dto.deletedAt?.let(::isoUtcToEpochMs),
            sync_status = SyncStatus.SYNCED.name
        )
        dto.updatedAt?.let { queries.upsertMeta(cursorKey(dto.userId, TABLE_NOTE_TAGS), it) }
    }

    // -------------------------------------------------------------------------
    // Outbox Helpers
    // -------------------------------------------------------------------------

    private fun isCloudActive(): Boolean = supabaseClient != null && activeUser?.isOfflineDemo == false

    private fun initialSyncStatus(): SyncStatus =
        if (isCloudActive()) SyncStatus.PENDING_UPSERT else SyncStatus.SYNCED

    private fun enqueueNoteIfCloud(dto: RemoteNote, opType: String, now: Long) {
        if (!isCloudActive()) return
        queries.deletePendingOpsForEntity(ENTITY_NOTE, dto.id)
        queries.insertPendingOp(ENTITY_NOTE, dto.id, opType, json.encodeToString(dto), now)
    }

    private fun enqueueFolderIfCloud(dto: RemoteFolder, opType: String, now: Long) {
        if (!isCloudActive()) return
        queries.deletePendingOpsForEntity(ENTITY_FOLDER, dto.id)
        queries.insertPendingOp(ENTITY_FOLDER, dto.id, opType, json.encodeToString(dto), now)
    }

    private fun enqueueTagIfCloud(dto: RemoteTag, opType: String, now: Long) {
        if (!isCloudActive()) return
        queries.deletePendingOpsForEntity(ENTITY_TAG, dto.id)
        queries.insertPendingOp(ENTITY_TAG, dto.id, opType, json.encodeToString(dto), now)
    }

    private fun enqueueNoteTagIfCloud(dto: RemoteNoteTag, opType: String, now: Long) {
        if (!isCloudActive()) return
        val compositeId = "${dto.noteId}|${dto.tagId}"
        queries.deletePendingOpsForEntity(ENTITY_NOTE_TAG, compositeId)
        queries.insertPendingOp(ENTITY_NOTE_TAG, compositeId, opType, json.encodeToString(dto), now)
    }

    // -------------------------------------------------------------------------
    // Mappers
    // -------------------------------------------------------------------------

    private fun Local_folders.toDomain() = Folder(
        id = id,
        userId = user_id,
        name = name,
        colorHex = color_hex,
        sortOrder = sort_order.toInt(),
        createdAtMs = created_at_ms,
        updatedAtMs = updated_at_ms,
        syncStatus = SyncStatus.entries.firstOrNull { it.name == sync_status } ?: SyncStatus.PENDING_UPSERT
    )

    private fun Local_tags.toDomain() = Tag(
        id = id,
        userId = user_id,
        name = name,
        colorHex = color_hex,
        createdAtMs = created_at_ms,
        updatedAtMs = updated_at_ms,
        syncStatus = SyncStatus.entries.firstOrNull { it.name == sync_status } ?: SyncStatus.PENDING_UPSERT
    )

    private fun Local_notes.toDomain(tags: List<Tag>) = Note(
        id = id,
        userId = user_id,
        folderId = folder_id,
        title = title,
        content = content,
        isPinned = is_pinned == 1L,
        colorHex = color_hex,
        reminderEnabled = reminder_enabled == 1L,
        reminderType = ReminderType.entries.firstOrNull { it.name == reminder_type } ?: ReminderType.NONE,
        remindAtMs = remind_at_ms,
        remindLocalTime = remind_local_time,
        remindTimezone = remind_timezone,
        remindRepeatDaily = remind_repeat_daily == 1L,
        wakeReminderEnabled = wake_reminder_enabled == 1L,
        tags = tags,
        createdAtMs = created_at_ms,
        updatedAtMs = updated_at_ms,
        syncStatus = SyncStatus.entries.firstOrNull { it.name == sync_status } ?: SyncStatus.PENDING_UPSERT
    )

    private fun Local_notes.toRemote(folderIdOverride: String?, updatedAtMs: Long) = RemoteNote(
        id = id,
        userId = user_id,
        folderId = folderIdOverride,
        title = title,
        content = content,
        isPinned = is_pinned == 1L,
        colorHex = color_hex,
        reminderEnabled = reminder_enabled == 1L,
        reminderType = reminder_type,
        remindAt = remind_at_ms?.let(::epochMsToIsoUtc),
        remindLocalTime = remind_local_time,
        remindTimezone = remind_timezone,
        remindRepeatDaily = remind_repeat_daily == 1L,
        wakeReminderEnabled = wake_reminder_enabled == 1L,
        createdAt = epochMsToIsoUtc(created_at_ms),
        updatedAt = epochMsToIsoUtc(updatedAtMs),
        deletedAt = deleted_at_ms?.let(::epochMsToIsoUtc)
    )

    private fun cursorKey(userId: String, table: String) = "last_pulled_at_${userId}_$table"

    companion object {
        private const val TABLE_FOLDERS = "folders"
        private const val TABLE_TAGS = "tags"
        private const val TABLE_NOTES = "notes"
        private const val TABLE_NOTE_TAGS = "note_tags"

        private const val ENTITY_FOLDER = "FOLDER"
        private const val ENTITY_TAG = "TAG"
        private const val ENTITY_NOTE = "NOTE"
        private const val ENTITY_NOTE_TAG = "NOTE_TAG"

        private const val OP_UPSERT = "UPSERT"
        private const val OP_DELETE = "DELETE"
    }
}
