package com.wakenote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wakenote.auth.AndroidGoogleAuthLauncher
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val googleAuthLauncher: AndroidGoogleAuthLauncher by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        googleAuthLauncher.attachActivity(this)
        setContent {
            WakeNoteApp()
        }
    }

    override fun onResume() {
        super.onResume()
        googleAuthLauncher.attachActivity(this)
    }

    override fun onDestroy() {
        googleAuthLauncher.detachActivity(this)
        super.onDestroy()
    }
}
