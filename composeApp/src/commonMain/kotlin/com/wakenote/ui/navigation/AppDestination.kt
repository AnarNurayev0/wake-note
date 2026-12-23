package com.wakenote.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.ui.graphics.vector.ImageVector

enum class AppDestination(
    val label: String,
    val icon: ImageVector
) {
    NOTES("Notes", Icons.Outlined.Description),
    REMINDERS("Reminders", Icons.Outlined.Alarm),
    WAKE("PC Wake", Icons.Outlined.PowerSettingsNew),
    CONVERTER("Converter", Icons.Outlined.Transform),
    SETTINGS("Settings", Icons.Outlined.Settings)
}
