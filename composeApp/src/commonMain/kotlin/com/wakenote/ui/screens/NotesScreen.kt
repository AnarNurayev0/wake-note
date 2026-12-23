package com.wakenote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wakenote.core.util.formatShortTimestamp
import com.wakenote.data.repository.NotesRepository
import com.wakenote.domain.model.Folder
import com.wakenote.domain.model.Note
import com.wakenote.domain.model.SyncState
import com.wakenote.domain.model.SyncStatus
import com.wakenote.domain.model.Tag
import com.wakenote.domain.model.UserProfile
import kotlinx.coroutines.launch

private enum class NoteFilter {
    ALL, PINNED, WAKE
}

@Composable
fun NotesScreen(
    user: UserProfile,
    notesRepository: NotesRepository,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val notes by remember(user.id) { notesRepository.observeNotes(user.id) }
        .collectAsState(initial = emptyList())
    val folders by remember(user.id) { notesRepository.observeFolders(user.id) }
        .collectAsState(initial = emptyList())
    val tags by remember(user.id) { notesRepository.observeTags(user.id) }
        .collectAsState(initial = emptyList())
    val syncState by notesRepository.syncState.collectAsState()
    val pendingOps by remember { notesRepository.observePendingOpCount() }
        .collectAsState(initial = 0L)

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(NoteFilter.ALL) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var selectedTagId by remember { mutableStateOf<String?>(null) }
    var selectedNoteId by remember { mutableStateOf<String?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }

    val filteredNotes = remember(notes, searchQuery, selectedFilter, selectedFolderId, selectedTagId) {
        notes.filter { note ->
            val matchesFilter = when (selectedFilter) {
                NoteFilter.ALL -> true
                NoteFilter.PINNED -> note.isPinned
                NoteFilter.WAKE -> note.wakeReminderEnabled
            }
            val matchesFolder = selectedFolderId == null || note.folderId == selectedFolderId
            val matchesTag = selectedTagId == null || note.tags.any { it.id == selectedTagId }
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                note.title.lowercase().contains(q) ||
                note.content.lowercase().contains(q) ||
                note.tags.any { it.name.lowercase().contains(q) }
            matchesFilter && matchesFolder && matchesTag && matchesQuery
        }
    }

    // Clear selection if deleted
    LaunchedEffect(notes, selectedNoteId) {
        if (selectedNoteId != null && notes.none { it.id == selectedNoteId }) {
            selectedNoteId = null
        }
    }

    val activeNote = notes.firstOrNull { it.id == selectedNoteId }
    val folderNameById = remember(folders) { folders.associate { it.id to it.name } }

    val createNewNote: () -> Unit = {
        scope.launch {
            val created = notesRepository.createNote(
                userId = user.id,
                folderId = selectedFolderId,
                isPinned = selectedFilter == NoteFilter.PINNED,
                wakeReminderEnabled = selectedFilter == NoteFilter.WAKE
            )
            selectedNoteId = created.id
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 960.dp

        if (isTwoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                NotesListPane(
                    filteredNotes = filteredNotes,
                    totalNoteCount = notes.size,
                    folders = folders,
                    tags = tags,
                    folderNameById = folderNameById,
                    selectedNoteId = selectedNoteId,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    selectedFilter = selectedFilter,
                    onFilterChange = { selectedFilter = it },
                    selectedFolderId = selectedFolderId,
                    onFolderChange = { selectedFolderId = it },
                    selectedTagId = selectedTagId,
                    onTagChange = { selectedTagId = it },
                    syncState = syncState,
                    pendingOps = pendingOps,
                    isOfflineDemo = user.isOfflineDemo,
                    onRetrySync = { scope.launch { notesRepository.syncNow() } },
                    onSelectNote = { selectedNoteId = it },
                    onTogglePin = { id -> scope.launch { notesRepository.togglePin(id) } },
                    onNewNote = createNewNote,
                    onNewFolderClick = { showCreateFolderDialog = true },
                    onDeleteFolder = { id ->
                        if (selectedFolderId == id) selectedFolderId = null
                        scope.launch { notesRepository.deleteFolder(id) }
                    },
                    showHeaderNewButton = true,
                    modifier = Modifier.width(380.dp).fillMaxHeight()
                )
                VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                if (activeNote != null) {
                    NoteEditorPane(
                        note = activeNote,
                        folders = folders,
                        allTags = tags,
                        isOfflineDemo = user.isOfflineDemo,
                        showBackButton = false,
                        onBack = { selectedNoteId = null },
                        onSaveNote = { id, t, c, fId, pin, color, wake ->
                            scope.launch {
                                notesRepository.updateNote(id, t, c, fId, pin, color, wake)
                            }
                        },
                        onSetTags = { noteId, ids ->
                            scope.launch { notesRepository.setNoteTags(user.id, noteId, ids) }
                        },
                        onCreateTag = { name ->
                            scope.launch { notesRepository.createTag(user.id, name) }
                        },
                        onDeleteNote = { id ->
                            scope.launch { notesRepository.deleteNote(id) }
                            selectedNoteId = null
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    EmptyEditorPane(
                        onNewNote = createNewNote,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            if (activeNote != null) {
                NoteEditorPane(
                    note = activeNote,
                    folders = folders,
                    allTags = tags,
                    isOfflineDemo = user.isOfflineDemo,
                    showBackButton = true,
                    onBack = { selectedNoteId = null },
                    onSaveNote = { id, t, c, fId, pin, color, wake ->
                        scope.launch {
                            notesRepository.updateNote(id, t, c, fId, pin, color, wake)
                        }
                    },
                    onSetTags = { noteId, ids ->
                        scope.launch { notesRepository.setNoteTags(user.id, noteId, ids) }
                    },
                    onCreateTag = { name ->
                        scope.launch { notesRepository.createTag(user.id, name) }
                    },
                    onDeleteNote = { id ->
                        scope.launch { notesRepository.deleteNote(id) }
                        selectedNoteId = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    NotesListPane(
                        filteredNotes = filteredNotes,
                        totalNoteCount = notes.size,
                        folders = folders,
                        tags = tags,
                        folderNameById = folderNameById,
                        selectedNoteId = null,
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        selectedFilter = selectedFilter,
                        onFilterChange = { selectedFilter = it },
                        selectedFolderId = selectedFolderId,
                        onFolderChange = { selectedFolderId = it },
                        selectedTagId = selectedTagId,
                        onTagChange = { selectedTagId = it },
                        syncState = syncState,
                        pendingOps = pendingOps,
                        isOfflineDemo = user.isOfflineDemo,
                        onRetrySync = { scope.launch { notesRepository.syncNow() } },
                        onSelectNote = { selectedNoteId = it },
                        onTogglePin = { id -> scope.launch { notesRepository.togglePin(id) } },
                        onNewNote = createNewNote,
                        onNewFolderClick = { showCreateFolderDialog = true },
                        onDeleteFolder = { id ->
                            if (selectedFolderId == id) selectedFolderId = null
                            scope.launch { notesRepository.deleteFolder(id) }
                        },
                        showHeaderNewButton = false,
                        modifier = Modifier.fillMaxSize()
                    )
                    FloatingActionButton(
                        onClick = createNewNote,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(20.dp)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "New Note")
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onCreate = { name ->
                scope.launch {
                    val created = notesRepository.createFolder(user.id, name)
                    if (created != null) selectedFolderId = created.id
                }
                showCreateFolderDialog = false
            }
        )
    }
}

@Composable
private fun NotesListPane(
    filteredNotes: List<Note>,
    totalNoteCount: Int,
    folders: List<Folder>,
    tags: List<Tag>,
    folderNameById: Map<String, String>,
    selectedNoteId: String?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    selectedFilter: NoteFilter,
    onFilterChange: (NoteFilter) -> Unit,
    selectedFolderId: String?,
    onFolderChange: (String?) -> Unit,
    selectedTagId: String?,
    onTagChange: (String?) -> Unit,
    syncState: SyncState,
    pendingOps: Long,
    isOfflineDemo: Boolean,
    onRetrySync: () -> Unit,
    onSelectNote: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onNewNote: () -> Unit,
    onNewFolderClick: () -> Unit,
    onDeleteFolder: (String) -> Unit,
    showHeaderNewButton: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Notes",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "$totalNoteCount total",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SyncStatusPill(
                    syncState = syncState,
                    pendingOps = pendingOps,
                    isOfflineDemo = isOfflineDemo,
                    onClick = onRetrySync
                )
                if (showHeaderNewButton) {
                    IconButton(
                        onClick = onNewNote,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = "New note",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search notes or #tags...") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        )

        // Filter chips (All / Pinned / PC Wake + Folders)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedFilter == NoteFilter.ALL && selectedFolderId == null && selectedTagId == null,
                onClick = {
                    onFilterChange(NoteFilter.ALL)
                    onFolderChange(null)
                    onTagChange(null)
                },
                label = { Text("All") }
            )
            FilterChip(
                selected = selectedFilter == NoteFilter.PINNED,
                onClick = {
                    onFilterChange(if (selectedFilter == NoteFilter.PINNED) NoteFilter.ALL else NoteFilter.PINNED)
                },
                label = { Text("Pinned") },
                leadingIcon = { Icon(Icons.Outlined.PushPin, null, Modifier.size(15.dp)) }
            )
            FilterChip(
                selected = selectedFilter == NoteFilter.WAKE,
                onClick = {
                    onFilterChange(if (selectedFilter == NoteFilter.WAKE) NoteFilter.ALL else NoteFilter.WAKE)
                },
                label = { Text("PC Wake") },
                leadingIcon = { Icon(Icons.Outlined.PowerSettingsNew, null, Modifier.size(15.dp)) }
            )
            folders.forEach { folder ->
                val isSelected = selectedFolderId == folder.id
                FilterChip(
                    selected = isSelected,
                    onClick = { onFolderChange(if (isSelected) null else folder.id) },
                    label = { Text(folder.name) },
                    leadingIcon = { Icon(Icons.Outlined.Folder, null, Modifier.size(15.dp)) },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "Delete folder",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onDeleteFolder(folder.id) }
                            )
                        }
                    } else null
                )
            }
            OutlinedButton(
                onClick = onNewFolderClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Folder", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Optional Tag filter strip
        if (tags.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tags.forEach { tag ->
                    val isSelected = selectedTagId == tag.id
                    FilterChip(
                        selected = isSelected,
                        onClick = { onTagChange(if (isSelected) null else tag.id) },
                        label = { Text("#${tag.name}", style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
        }

        // Notes list
        if (filteredNotes.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (totalNoteCount == 0) "No notes yet" else "No matching notes",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (totalNoteCount == 0) {
                        "Create your first note to get started."
                    } else {
                        "Try clearing your search or filters."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (totalNoteCount == 0) {
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onNewNote) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create Note")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 84.dp)
            ) {
                items(filteredNotes, key = { it.id }) { note ->
                    NoteListCard(
                        note = note,
                        folderName = note.folderId?.let { folderNameById[it] },
                        isSelected = note.id == selectedNoteId,
                        onClick = { onSelectNote(note.id) },
                        onTogglePin = { onTogglePin(note.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteListCard(
    note: Note,
    folderName: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit
) {
    val accentColor = remember(note.colorHex) { parseNoteHexColor(note.colorHex) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else if (accentColor != null) {
                accentColor.copy(alpha = 0.08f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else if (accentColor != null) {
                accentColor.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = note.title.ifBlank { "Untitled note" },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (note.title.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = if (note.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (note.isPinned) "Unpin" else "Pin",
                        modifier = Modifier.size(16.dp),
                        tint = if (note.isPinned) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }

            if (note.content.isNotBlank()) {
                Text(
                    text = note.content.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (note.wakeReminderEnabled) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Wake",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
                if (folderName != null) {
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (note.tags.isNotEmpty()) {
                    Text(
                        text = note.tags.take(2).joinToString(" ") { "#${it.name}" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                Spacer(Modifier.weight(1f))
                if (note.syncStatus != SyncStatus.SYNCED) {
                    Icon(
                        Icons.Outlined.CloudSync,
                        contentDescription = "Pending sync",
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = formatShortTimestamp(note.updatedAtMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EmptyEditorPane(
    onNewNote: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.Description,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Select a note or create a new one",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "All changes save instantly offline and sync via Supabase when signed in.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Button(onClick = onNewNote) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("New Note")
        }
    }
}

@Composable
fun SyncStatusPill(
    syncState: SyncState,
    pendingOps: Long,
    isOfflineDemo: Boolean,
    onClick: () -> Unit
) {
    val (icon, label, bg, fg) = when {
        isOfflineDemo || syncState is SyncState.LocalOnly -> PillStyle(
            Icons.Outlined.CloudOff,
            "Local",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        syncState is SyncState.Syncing -> PillStyle(
            Icons.Outlined.CloudSync,
            "Syncing",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        syncState is SyncState.Error -> PillStyle(
            Icons.Outlined.ErrorOutline,
            "Retry",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        pendingOps > 0 -> PillStyle(
            Icons.Outlined.CloudSync,
            "Pending ($pendingOps)",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        syncState is SyncState.Live -> PillStyle(
            Icons.Outlined.CloudDone,
            "Live",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        else -> PillStyle(
            Icons.Outlined.CloudDone,
            "Synced",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clickable(enabled = !isOfflineDemo, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = fg)
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = fg)
        }
    }
}

private data class PillStyle(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String,
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color
)

@Composable
private fun CreateFolderDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Folder") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("e.g. Work, Ideas, Study") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onCreate(name.trim()) }
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
