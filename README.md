# WakeNote

Cross-platform **Notes, Smart Reminders & File Converter** application built with **Kotlin Multiplatform** and **Compose Multiplatform**, targeting **Android**, **Windows**, and **Linux**.

## Tech Stack

- **UI:** Compose Multiplatform (`1.9.3`) & Material 3
- **Language:** Kotlin (`2.2.21`), Coroutines, Kotlinx Serialization
- **Backend & Auth:** Supabase KMP (`3.2.6` — Auth, Postgrest, Realtime) + Google OAuth 2.0 (Android Credential Manager / Desktop PKCE loopback)
- **Networking:** Ktor (`3.3.0`) — OkHttp (Android), CIO (Desktop)
- **Local Database:** SQLDelight (`2.2.1`) — Android SQLite driver & JVM SQLite driver
- **Dependency Injection:** Koin (`4.1.1`)

## Project Structure

```text
composeApp/
  src/
    commonMain/     # Shared UI, navigation, theme, DI, domain models, SQLDelight schema, Supabase client
    androidMain/    # Android entry point, Credential Manager Google Auth, Android SQLite driver
    desktopMain/    # Desktop entry point, PKCE loopback Google Auth, JVM SQLite driver
docs/
  SETUP.md                # Supabase, Google OAuth & local configuration guide
  supabase_schema.sql     # Database schema for Supabase SQL Editor
wakenote.properties.example
```

## Getting Started

See [docs/SETUP.md](docs/SETUP.md) for full Supabase and Google OAuth configuration instructions.

### Quick Start (Offline / Demo Mode)

The app compiles and runs in offline/demo mode even without `wakenote.properties`:

- **Desktop:**
  ```bash
  ./gradlew :composeApp:run
  ```
- **Android (Debug APK):**
  ```bash
  ./gradlew :composeApp:assembleDebug
  ```

### Cloud Configuration

Copy `wakenote.properties.example` to `wakenote.properties` (gitignored) and fill in:

```properties
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_ANON_KEY=your-anon-key
GOOGLE_WEB_CLIENT_ID=your-web-client-id.apps.googleusercontent.com
```

## Security

Never commit `wakenote.properties`, `local.properties`, keystores (`*.jks`, `*.keystore`), or real API/OAuth credentials. These paths are excluded via `.gitignore`.

## License

This project is licensed under the [MIT License](LICENSE).
