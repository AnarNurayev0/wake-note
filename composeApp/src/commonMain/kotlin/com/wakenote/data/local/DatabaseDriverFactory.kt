package com.wakenote.data.local

import app.cash.sqldelight.db.SqlDriver

expect class DatabaseDriverFactory {
    fun createDriver(): SqlDriver
}

fun createWakeNoteDatabase(driverFactory: DatabaseDriverFactory): WakeNoteDatabase =
    WakeNoteDatabase(driverFactory.createDriver())
