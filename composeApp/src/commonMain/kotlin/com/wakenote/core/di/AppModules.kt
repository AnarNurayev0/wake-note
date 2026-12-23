package com.wakenote.core.di

import com.wakenote.core.config.WakeNoteConfig
import com.wakenote.data.local.DatabaseDriverFactory
import com.wakenote.data.local.WakeNoteDatabase
import com.wakenote.data.local.createWakeNoteDatabase
import com.wakenote.data.remote.SupabaseClientProvider
import com.wakenote.data.repository.AuthRepository
import com.wakenote.data.repository.NotesRepository
import io.github.jan.supabase.SupabaseClient
import org.koin.core.module.Module
import org.koin.dsl.module

expect fun platformModule(): Module

val commonModule = module {
    single<WakeNoteDatabase> { createWakeNoteDatabase(get<DatabaseDriverFactory>()) }
    if (WakeNoteConfig.isSupabaseConfigured) {
        single<SupabaseClient> { requireNotNull(SupabaseClientProvider.createOrNull()) }
    }
    single {
        AuthRepository(
            supabaseClient = getOrNull(),
            googleAuthLauncher = get(),
            database = get()
        )
    }
    single {
        NotesRepository(
            database = get(),
            supabaseClient = getOrNull()
        )
    }
}

fun appModules(): List<Module> = listOf(platformModule(), commonModule)
