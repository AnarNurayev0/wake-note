import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.sqldelight)
}

// Read optional wakenote.properties (or env vars) for Supabase / Google OAuth config.
// Falls back to empty strings so the app runs cleanly in offline/demo mode before setup.
val wakeNoteProps = Properties().apply {
    val file = rootProject.file("wakenote.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun configValue(key: String): String {
    val raw = wakeNoteProps.getProperty(key)?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: System.getenv(key)?.trim().orEmpty()
    return raw.replace("\\", "\\\\").replace("\"", "\\\"")
}

val generatedConfigDir = layout.buildDirectory.dir("generated/wakenote/commonMain/kotlin")

val generateWakeNoteConfig by tasks.registering {
    val supabaseUrl = configValue("SUPABASE_URL")
    val supabaseAnonKey = configValue("SUPABASE_ANON_KEY")
    val googleWebClientId = configValue("GOOGLE_WEB_CLIENT_ID")
    val outDir = generatedConfigDir

    inputs.property("supabaseUrl", supabaseUrl)
    inputs.property("supabaseAnonKey", supabaseAnonKey)
    inputs.property("googleWebClientId", googleWebClientId)
    outputs.dir(outDir)

    doLast {
        val pkgDir = outDir.get().file("com/wakenote/core/config").asFile
        pkgDir.mkdirs()
        pkgDir.resolve("WakeNoteConfig.kt").writeText(
            """
            package com.wakenote.core.config

            object WakeNoteConfig {
                const val APP_NAME = "WakeNote"
                const val PACKAGE_NAME = "com.wakenote"
                const val SUPABASE_URL = "$supabaseUrl"
                const val SUPABASE_ANON_KEY = "$supabaseAnonKey"
                const val GOOGLE_WEB_CLIENT_ID = "$googleWebClientId"

                val isSupabaseConfigured: Boolean
                    get() = SUPABASE_URL.startsWith("https://") && SUPABASE_ANON_KEY.isNotBlank()

                val isGoogleAuthConfigured: Boolean
                    get() = isSupabaseConfigured && GOOGLE_WEB_CLIENT_ID.isNotBlank()
            }
            """.trimIndent() + "\n"
        )
    }
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        val commonMain by getting {
            kotlin.srcDir(generatedConfigDir)
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation(compose.components.uiToolingPreview)
                implementation(libs.compose.material.icons.extended)

                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)

                implementation(libs.ktor.client.core)

                implementation(project.dependencies.platform(libs.supabase.bom))
                implementation(libs.supabase.auth)
                implementation(libs.supabase.postgrest)
                implementation(libs.supabase.realtime)

                implementation(project.dependencies.platform(libs.koin.bom))
                implementation(libs.koin.core)
                implementation(libs.koin.compose)

                implementation(libs.sqldelight.runtime)
                implementation(libs.sqldelight.coroutines)
            }
        }

        val androidMain by getting {
            dependencies {
                implementation(libs.androidx.activity.compose)
                implementation(libs.androidx.credentials)
                implementation(libs.androidx.credentials.play.services)
                implementation(libs.google.id)
                implementation(libs.kotlinx.coroutines.android)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.koin.android)
                implementation(libs.sqldelight.android.driver)
            }
        }

        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.ktor.client.cio)
                implementation(libs.sqldelight.sqlite.driver)
            }
        }
    }
}

tasks.matching { it.name.startsWith("compile") && it.name.contains("Kotlin") }.configureEach {
    dependsOn(generateWakeNoteConfig)
}

android {
    namespace = "com.wakenote"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.wakenote"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0.0"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

sqldelight {
    databases {
        create("WakeNoteDatabase") {
            packageName.set("com.wakenote.data.local")
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.wakenote.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Deb, TargetFormat.AppImage)
            packageName = "WakeNote"
            packageVersion = "1.0.0"
            description = "Cross-platform Notes, Smart Reminders & File Converter"
            vendor = "WakeNote"
        }
    }
}
