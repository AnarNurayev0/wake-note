package com.wakenote.core.di

import com.wakenote.auth.DesktopGoogleAuthLauncher
import com.wakenote.data.local.DatabaseDriverFactory
import com.wakenote.domain.platform.GoogleAuthLauncher
import com.wakenote.domain.platform.PlatformInfo
import io.github.jan.supabase.SupabaseClient
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun platformModule(): Module = module {
    single { DatabaseDriverFactory() }
    single<GoogleAuthLauncher> {
        DesktopGoogleAuthLauncher(supabaseClientProvider = { getOrNull<SupabaseClient>() })
    }
    single<PlatformInfo> {
        val osName = System.getProperty("os.name").orEmpty().ifBlank { "Desktop" }
        object : PlatformInfo {
            override val osName: String = "Desktop ($osName)"
            override val isDesktop: Boolean = true
            override val supportsBootWakeListener: Boolean = true
        }
    }
}
