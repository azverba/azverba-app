# Azverba

Azverba is an English-practice app for people working in manufacturing quality: guided lessons, workplace scenarios, writing practice and vocabulary, in English and Arabic.

This repository holds the source of the Android app together with the web client, the API backend and the database migrations it runs against.

## Version at this commit

- App version: **0.30.0** (`versionName = "0.30.0-azverba"`)
- Version code: **35**
- Application ID: `com.qenglish.work` (minSdk 26, targetSdk 35)

## Layout

- `android/` - native Android app (Kotlin, Jetpack Compose, Material 3)
- `web/` - web client (Next.js)
- `backend/` - API (Python, FastAPI)
- `supabase/migrations/` - database schema and policies
- `content/`, `scripts/` - lesson content and maintenance scripts
- `docs/` - design, release and verification notes
- `qa/` - test fixtures and local checks

## Building the Android app

Requirements: JDK 17, Android SDK 35 (platform and build-tools), Gradle wrapper included.

```bash
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Release build:

```bash
cd android
./gradlew :app:assembleRelease
```

## Signing

Release APKs are signed with a dedicated release keystore that is **not** part of this repository (`*.jks`, `*.keystore` and `local.properties` are ignored). To build a signed release, add your own keystore and point the signing config at it locally. Debug builds use the standard debug keystore.

The published APK keeps one stable signing certificate across updates, so new versions install over the previous one; do not uninstall the app to update it.

## Backend and web configuration

No credentials are stored in this repository. Configuration is read from environment variables; see `web/.env.example`, `ENVIRONMENT_SETUP.md` and `backend/` for the variables a local run needs.

## Credit

Developed by Abdelaziz Amr.
