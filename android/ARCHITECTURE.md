# Android 0.1 architecture and contracts

Native Kotlin / Compose / Material 3. Not a WebView. One shared FastAPI backend and Supabase Auth account. No database direct access, no Data API, no AI keys on the phone. Backend and web code are unchanged.

Compose screens -> Hilt ViewModel -> Repository -> Retrofit / OkHttp -> existing HTTPS API -> PostgreSQL.
Repository -> Room (per-user lesson cache + idempotent pending lesson answers).
Repository -> DataStore (settings + AES/GCM encrypted auth session). AES key remains in Android Keystore. Backup disabled.

Auth: POST Supabase /auth/v1/token?grant_type=password; refresh_token grant before expiry. Only public publishable key is bundled. No sign-up or email flow in this preview.

Existing REST contracts reused: GET /me/profile, PUT /me/profile, GET /today, GET /plan/current, /assessments (+ /next, /answers, /complete, /report), /writing/evaluate, /writing, /lessons (+ exercises/answer and complete), /conversations, /vocab/due, /vocab/cards/{id}/review, /speech/transcribe and /speech/check. All require Authorization Bearer. See server /openapi.json for authoritative schemas.

Offline: previously opened lessons are cached per account. Lesson-check answers retain client UUIDs in Room and can be retried explicitly with Sync. Never queue AI work silently. Completion is online only and server validates all checks. Assessment and writing drafts persist locally but are submitted only while online. Logout clears all local learning data. No cached progress is represented as current server progress.

Server remains authoritative for scores, history and completion. No fabricated data. Native TextToSpeech uses installed system English voice; availability depends on device. Voice records AAC/M4A, is transcribed by existing server, and is editable before send.
