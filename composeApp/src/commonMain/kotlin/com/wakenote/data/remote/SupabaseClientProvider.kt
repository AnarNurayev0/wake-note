package com.wakenote.data.remote

import com.wakenote.core.config.WakeNoteConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime

object SupabaseClientProvider {
    fun createOrNull(): SupabaseClient? {
        if (!WakeNoteConfig.isSupabaseConfigured) return null
        return createSupabaseClient(
            supabaseUrl = WakeNoteConfig.SUPABASE_URL,
            supabaseKey = WakeNoteConfig.SUPABASE_ANON_KEY
        ) {
            install(Auth) {
                flowType = FlowType.PKCE
                autoLoadFromStorage = true
                autoSaveToStorage = true
            }
            install(Postgrest)
            install(Realtime)
        }
    }
}
