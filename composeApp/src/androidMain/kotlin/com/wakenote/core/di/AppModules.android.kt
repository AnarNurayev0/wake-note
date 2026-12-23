package com.wakenote.core.di

import com.wakenote.auth.AndroidGoogleAuthLauncher
import com.wakenote.data.local.DatabaseDriverFactory
import com.wakenote.domain.platform.GoogleAuthLauncher
import com.wakenote.domain.platform.PlatformInfo
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun platformModule(): Module = module {
    single { DatabaseDriverFactory(androidContext()) }
    single { AndroidGoogleAuthLauncher() }
    single<GoogleAuthLauncher> { get<AndroidGoogleAuthLauncher>() }
    single<PlatformInfo> {
        object : PlatformInfo {
            override val osName: String = "Android"
            override val isDesktop: Boolean = false
            override val supportsBootWakeListener: Boolean = false
        }
    }
}
