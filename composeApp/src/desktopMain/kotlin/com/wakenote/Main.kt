package com.wakenote

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.wakenote.core.di.appModules
import org.koin.core.context.startKoin

fun main() {
    startKoin {
        modules(appModules())
    }

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "WakeNote",
            state = rememberWindowState(width = 1120.dp, height = 740.dp)
        ) {
            WakeNoteApp()
        }
    }
}
