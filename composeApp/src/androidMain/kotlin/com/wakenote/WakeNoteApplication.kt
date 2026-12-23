package com.wakenote

import android.app.Application
import com.wakenote.core.di.appModules
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class WakeNoteApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@WakeNoteApplication)
            modules(appModules())
        }
    }
}
