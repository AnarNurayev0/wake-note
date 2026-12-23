# WakeNote v1.0 Setup Guide (Phase 1)

## 1. Prerequisites
- **Android Studio** (with embedded JDK 17 or 21 selected under *Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK*).
  > Note: If your system default Java is OpenJDK 25, select JDK 17/21 in Android Studio or set `JAVA_HOME` to a JDK 17/21 installation when running Gradle from the terminal.
- **Android SDK** (`compileSdk = 36`, `build-tools 36.0.0`, `minSdk = 24`).

## 2. Supabase Setup
1. Create a new project at [supabase.com](https://supabase.com).
2. Open **SQL Editor** and execute [supabase_schema.sql](supabase_schema.sql).
3. Go to **Project Settings → API** and copy:
   - **Project URL** (`https://<project-ref>.supabase.co`)
   - **anon / publishable key**
4. Go to **Authentication → Providers → Google**:
   - Enable Google provider and paste your Google OAuth **Web Client ID** and **Client Secret**.
   - Under **Authentication → URL Configuration → Redirect URLs**, add:
     - `http://127.0.0.1:*/callback` (or `http://localhost:8765/callback`) for Desktop PKCE loopback
     - `com.wakenote://login-callback` (if using deep-link redirect)

## 3. Google Cloud OAuth Setup
1. In Google Cloud Console, create an **OAuth 2.0 Client ID** of type **Web application** (used by Supabase and Android Credential Manager).
   - Authorized redirect URI: `https://<project-ref>.supabase.co/auth/v1/callback`
2. Create an **OAuth 2.0 Client ID** of type **Android**:
   - Package name: `com.wakenote`
   - SHA-1 fingerprint of your debug/release keystore.

## 4. Local Configuration
Copy `wakenote.properties.example` to `wakenote.properties` (gitignored) and fill in your values:

```properties
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_ANON_KEY=your-anon-key
GOOGLE_WEB_CLIENT_ID=your-web-client-id.apps.googleusercontent.com
```

> WakeNote will still compile and run cleanly in **offline / demo mode** even before `wakenote.properties` is configured, so you can explore the UI right away.

## 5. Run Commands (from Android Studio or terminal)
> On first open in **Android Studio**, let Gradle Sync download dependencies (or run `gradle wrapper` once if you prefer building from the terminal).
- **Desktop (Linux/Windows):** `:composeApp:run` (or `./gradlew :composeApp:run` after wrapper generation)
- **Android (Debug APK):** `:composeApp:assembleDebug` (or `./gradlew :composeApp:assembleDebug`)
