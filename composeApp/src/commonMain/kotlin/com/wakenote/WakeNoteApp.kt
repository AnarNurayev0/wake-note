package com.wakenote

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.wakenote.data.repository.AuthRepository
import com.wakenote.data.repository.NotesRepository
import com.wakenote.domain.model.AuthState
import com.wakenote.domain.model.ThemeMode
import com.wakenote.domain.model.UserProfile
import com.wakenote.domain.platform.PlatformInfo
import com.wakenote.ui.navigation.AppDestination
import com.wakenote.ui.screens.LoginScreen
import com.wakenote.ui.screens.NotesScreen
import com.wakenote.ui.screens.SettingsScreen
import com.wakenote.ui.screens.WakeNotesPreviewScreen
import com.wakenote.ui.screens.WorkspacePlaceholderScreen
import com.wakenote.ui.theme.WakeNoteTheme
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
fun WakeNoteApp() {
    val authRepository: AuthRepository = koinInject()
    val notesRepository: NotesRepository = koinInject()
    val platformInfo: PlatformInfo = koinInject()
    val scope = rememberCoroutineScope()

    val authState by authRepository.authState.collectAsState()
    val isSupabaseConfigured by authRepository.isSupabaseConfigured.collectAsState()

    var themeMode by remember { mutableStateOf(authRepository.loadThemeMode()) }
    var isSigningIn by remember { mutableStateOf(false) }

    LaunchedEffect(authState) {
        when (val state = authState) {
            is AuthState.Authenticated -> notesRepository.startSync(state.user)
            is AuthState.SignedOut -> notesRepository.stopSync()
            else -> Unit
        }
    }

    WakeNoteTheme(themeMode = themeMode) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (val state = authState) {
                is AuthState.Initializing -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is AuthState.SignedOut, is AuthState.Error -> {
                    LoginScreen(
                        isSupabaseConfigured = isSupabaseConfigured,
                        isLoading = isSigningIn,
                        errorMessage = (state as? AuthState.Error)?.message,
                        onGoogleSignIn = {
                            scope.launch {
                                isSigningIn = true
                                authRepository.clearError()
                                authRepository.signInWithGoogle()
                                isSigningIn = false
                            }
                        },
                        onContinueOffline = {
                            authRepository.continueOfflineDemo()
                        }
                    )
                }
                is AuthState.Authenticated -> {
                    AuthenticatedShell(
                        user = state.user,
                        notesRepository = notesRepository,
                        platformName = platformInfo.osName,
                        themeMode = themeMode,
                        onThemeModeChange = { mode ->
                            themeMode = mode
                            authRepository.saveThemeMode(mode)
                        },
                        onSignOut = {
                            scope.launch {
                                notesRepository.stopSync()
                                authRepository.signOut()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedShell(
    user: UserProfile,
    notesRepository: NotesRepository,
    platformName: String,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onSignOut: () -> Unit
) {
    var selected by remember { mutableStateOf(AppDestination.NOTES) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useSidebar = maxWidth >= 720.dp

        if (useSidebar) {
            Row(modifier = Modifier.fillMaxSize()) {
                DesktopSidebar(
                    selected = selected,
                    user = user,
                    onSelect = { selected = it }
                )
                VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                DestinationContent(
                    selected = selected,
                    user = user,
                    notesRepository = notesRepository,
                    platformName = platformName,
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    onSignOut = onSignOut,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Scaffold(
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        AppDestination.entries.forEach { dest ->
                            NavigationBarItem(
                                selected = selected == dest,
                                onClick = { selected = dest },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label, maxLines = 1) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                DestinationContent(
                    selected = selected,
                    user = user,
                    notesRepository = notesRepository,
                    platformName = platformName,
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    onSignOut = onSignOut,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun DesktopSidebar(
    selected: AppDestination,
    user: UserProfile,
    onSelect: (AppDestination) -> Unit
) {
    Column(
        modifier = Modifier
            .width(236.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "WakeNote",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppDestination.entries.forEach { dest ->
                val isSelected = selected == dest
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface
                        )
                        .clickable { onSelect(dest) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = dest.icon,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = dest.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
        Spacer(Modifier.height(10.dp))

        Column(modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = user.displayName ?: "WakeNote User",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = user.email.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DestinationContent(
    selected: AppDestination,
    user: UserProfile,
    notesRepository: NotesRepository,
    platformName: String,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (selected) {
        AppDestination.NOTES -> NotesScreen(
            user = user,
            notesRepository = notesRepository,
            modifier = modifier
        )
        AppDestination.WAKE -> WakeNotesPreviewScreen(
            user = user,
            notesRepository = notesRepository,
            modifier = modifier
        )
        AppDestination.SETTINGS -> SettingsScreen(
            user = user,
            notesRepository = notesRepository,
            platformName = platformName,
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
            onSignOut = onSignOut,
            modifier = modifier
        )
        else -> WorkspacePlaceholderScreen(
            destination = selected,
            user = user,
            modifier = modifier
        )
    }
}
