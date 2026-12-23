package com.wakenote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wakenote.core.util.formatShortTimestamp
import com.wakenote.domain.model.Folder
import com.wakenote.domain.model.Note
import com.wakenote.domain.model.NoteColorPreset
import com.wakenote.domain.model.SyncStatus
import com.wakenote.domain.model.Tag
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteEditorPane(
    note: Note,
    folders: List<Folder>,
    allTags: List<Tag>,
    isOfflineDemo: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSaveNote: (
        noteId: String,
        title: String,
        content: String,
        folderId: String?,
        isPinned: Boolean,
        colorHex: String?,
        wakeReminderEnabled: Boolean
    ) -> Unit,
    onSetTags: (noteId: String, tagIds: Set<String>) -> Unit,
    onCreateTag: (name: String) -> Unit,
    onDeleteNote: (noteId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var title by remember(note.id) { mutableStateOf(note.title) }
    var content by remember(note.id) { mutableStateOf(note.content) }
    var folderId by remember(note.id) { mutableStateOf(note.folderId) }
    var isPinned by remember(note.id) { mutableStateOf(note.isPinned) }
    var colorHex by remember(note.id) { mutableStateOf(note.colorHex) }
    var wakeEnabled by remember(note.id) { mutableStateOf(note.wakeReminderEnabled) }

    var showFolderMenu by remember { mutableStateOf(false) }
    var showTagsDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isDirty by remember(note.id) { mutableStateOf(false) }

    val latestSave by rememberUpdatedState(onSaveNote)

    // Keep state in sync if another device updates this note and user isn't mid-edit
    LaunchedEffect(note.updatedAtMs, note.id) {
        if (!isDirty) {
            title = note.title
            content = note.content
            folderId = note.folderId
            isPinned = note.isPinned
            colorHex = note.colorHex
            wakeEnabled = note.wakeReminderEnabled
        }
    }

    // Debounced auto-save for typing
    LaunchedEffect(note.id, title, content, isDirty) {
        if (!isDirty) return@LaunchedEffect
        delay(450)
        latestSave(note.id, title, content, folderId, isPinned, colorHex, wakeEnabled)
        isDirty = false
    }

    // Flush pending edits when switching notes or leaving editor
    DisposableEffect(note.id) {
        onDispose {
            if (isDirty) {
                latestSave(note.id, title, content, folderId, isPinned, colorHex, wakeEnabled)
            }
        }
    }

    val saveNow: () -> Unit = {
        isDirty = false
        latestSave(note.id, title, content, folderId, isPinned, colorHex, wakeEnabled)
    }

    val accentColor = remember(colorHex) { parseNoteHexColor(colorHex) }
    val selectedFolder = folders.firstOrNull { it.id == folderId }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                if (accentColor != null) {
                    accentColor.copy(alpha = 0.05f)
                } else {
                    MaterialTheme.colorScheme.background
                }
            )
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBackButton) {
                IconButton(onClick = {
                    if (isDirty) saveNow()
                    onBack()
                }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
            }

            // Folder selector
            Box {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.clickable { showFolderMenu = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = selectedFolder?.name ?: "No folder",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                DropdownMenu(
                    expanded = showFolderMenu,
                    onDismissRequest = { showFolderMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("No folder") },
                        trailingIcon = {
                            if (folderId == null) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp))
                        },
                        onClick = {
                            folderId = null
                            showFolderMenu = false
                            saveNow()
                        }
                    )
                    folders.forEach { folder ->
                        DropdownMenuItem(
                            text = { Text(folder.name) },
                            trailingIcon = {
                                if (folderId == folder.id) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp))
                            },
                            onClick = {
                                folderId = folder.id
                                showFolderMenu = false
                                saveNow()
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.width(8.dp))

            // Tags button
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.clickable { showTagsDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Label,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (note.tags.isEmpty()) "Tags" else "${note.tags.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            IconButton(onClick = {
                isPinned = !isPinned
                saveNow()
            }) {
                Icon(
                    imageVector = if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (isPinned) "Unpin note" else "Pin note",
                    tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = { showDeleteConfirm = true }) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete note",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

        // Scrollable editor area
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Color presets row
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NoteColorPreset.entries.forEach { preset ->
                    val dotColor = preset.hex?.let(::parseNoteHexColor)
                        ?: MaterialTheme.colorScheme.surfaceVariant
                    val isSelected = colorHex == preset.hex
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                            .clickable {
                                colorHex = preset.hex
                                saveNow()
                            }
                    )
                }
            }

            // Title input
            BasicTextField(
                value = title,
                onValueChange = {
                    title = it
                    isDirty = true
                },
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box {
                        if (title.isEmpty()) {
                            Text(
                                text = "Untitled note",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                        inner()
                    }
                }
            )

            // Active tag pills
            if (note.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    note.tags.forEach { tag ->
                        InputChip(
                            selected = true,
                            onClick = { showTagsDialog = true },
                            label = { Text("#${tag.name}", style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }

            // Remind on PC Start / Wake toggle card (high contrast in both Light & Dark themes)
            val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            val wakeCardBg = when {
                wakeEnabled && isDark -> Color(0xFF3A2807)
                wakeEnabled && !isDark -> Color(0xFFFEF3C7)
                !wakeEnabled && isDark -> Color(0xFF26262E)
                else -> Color(0xFFFFFFFF)
            }
            val wakeCardBorder = when {
                wakeEnabled -> Color(0xFFF59E0B)
                isDark -> Color(0xFF565664)
                else -> Color(0xFFB8B8C4)
            }
            val wakeIconBg = when {
                wakeEnabled -> Color(0xFFF59E0B)
                isDark -> Color(0xFF383844)
                else -> Color(0xFFE7E7EE)
            }
            val wakeIconTint = when {
                wakeEnabled -> Color(0xFF1F1600)
                isDark -> Color(0xFFE4E4EE)
                else -> Color(0xFF3F3F4A)
            }
            val wakeTitleColor = when {
                wakeEnabled && isDark -> Color(0xFFFDE68A)
                wakeEnabled && !isDark -> Color(0xFF451A03)
                isDark -> Color(0xFFF4F4F8)
                else -> Color(0xFF18181B)
            }
            val wakeSubtitleColor = when {
                wakeEnabled && isDark -> Color(0xFFFCD34D).copy(alpha = 0.85f)
                wakeEnabled && !isDark -> Color(0xFF78350F)
                isDark -> Color(0xFFB8B8C6)
                else -> Color(0xFF52525B)
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = wakeCardBg,
                border = BorderStroke(1.5.dp, wakeCardBorder),
                shadowElevation = if (isDark) 0.dp else 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            wakeEnabled = !wakeEnabled
                            saveNow()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(wakeIconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PowerSettingsNew,
                            contentDescription = null,
                            tint = wakeIconTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Remind on PC Start / Wake",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = wakeTitleColor,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (wakeEnabled) {
                                    Color(0xFFF59E0B)
                                } else if (isDark) {
                                    Color(0xFF3E3E4B)
                                } else {
                                    Color(0xFFE4E4EB)
                                }
                            ) {
                                Text(
                                    text = if (wakeEnabled) "ON" else "OFF",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (wakeEnabled) {
                                        Color(0xFF1F1600)
                                    } else if (isDark) {
                                        Color(0xFFD4D4DE)
                                    } else {
                                        Color(0xFF52525B)
                                    },
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = if (wakeEnabled) {
                                    "Triggers on PC boot & wake"
                                } else {
                                    "Notify when PC boots or wakes up"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = wakeSubtitleColor,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = wakeEnabled,
                        onCheckedChange = {
                            wakeEnabled = it
                            saveNow()
                        },
                        colors = wakeSwitchColors(isDark)
                    )
                }
            }

            // Content input
            BasicTextField(
                value = content,
                onValueChange = {
                    content = it
                    isDirty = true
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onBackground
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(400.dp),
                decorationBox = { inner ->
                    Box {
                        if (content.isEmpty()) {
                            Text(
                                text = "Write your thoughts, checklists, or reminders...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                        inner()
                    }
                }
            )
        }

        // Subtle footer bar
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Edited ${formatShortTimestamp(note.updatedAtMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (statusIcon, statusText) = when {
                    isDirty -> Icons.Outlined.CloudUpload to "Saving…"
                    isOfflineDemo -> Icons.Outlined.CloudOff to "Saved locally"
                    note.syncStatus == SyncStatus.SYNCED -> Icons.Outlined.CloudDone to "Synced"
                    else -> Icons.Outlined.CloudUpload to "Queued for sync"
                }
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showTagsDialog) {
        TagsPickerDialog(
            allTags = allTags,
            selectedIds = note.tags.map { it.id }.toSet(),
            onCreateTag = onCreateTag,
            onDismiss = { showTagsDialog = false },
            onConfirm = { newIds ->
                onSetTags(note.id, newIds)
                showTagsDialog = false
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete note?") },
            text = { Text("This note will be removed from your workspace and synced devices.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    isDirty = false
                    onDeleteNote(note.id)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun TagsPickerDialog(
    allTags: List<Tag>,
    selectedIds: Set<String>,
    onCreateTag: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit
) {
    var chosen by remember(selectedIds) { mutableStateOf(selectedIds) }
    var newTagName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage Tags") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it },
                        placeholder = { Text("New tag name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val trimmed = newTagName.trim()
                            if (trimmed.isNotEmpty()) {
                                onCreateTag(trimmed)
                                newTagName = ""
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Create tag")
                    }
                }

                if (allTags.isEmpty()) {
                    Text(
                        text = "No tags yet. Create your first tag above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(modifier = Modifier.height(220.dp).verticalScroll(rememberScrollState())) {
                        allTags.forEach { tag ->
                            val isChecked = tag.id in chosen
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        chosen = if (isChecked) chosen - tag.id else chosen + tag.id
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        chosen = if (checked) chosen + tag.id else chosen - tag.id
                                    }
                                )
                                Text(
                                    text = "#${tag.name}",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(chosen) }) { Text("Done") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

fun parseNoteHexColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    val cleaned = hex.removePrefix("#")
    if (cleaned.length != 6) return null
    val rgb = cleaned.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or rgb)
}

@Composable
fun wakeSwitchColors(isDark: Boolean) = SwitchDefaults.colors(
    checkedThumbColor = if (isDark) Color(0xFF1F1600) else Color.White,
    checkedTrackColor = Color(0xFFF59E0B),
    checkedBorderColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706),
    uncheckedThumbColor = if (isDark) Color(0xFFE4E4EE) else Color.White,
    uncheckedTrackColor = if (isDark) Color(0xFF3E3E4B) else Color(0xFFD4D4DC),
    uncheckedBorderColor = if (isDark) Color(0xFF8E8EA0) else Color(0xFF71717A)
)
