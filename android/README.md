## Current independent native app: QEnglish Work 0.4.3

Signed native release, application ID `com.qenglish.work`, launcher label **QEnglish Work**, version code 1. Installs alongside the old `com.qenglish.app`; do not uninstall or clear the old app. Uses the same account and service, without automatically importing device-only data. The retained signing key is separately encrypted and privately backed up. See [installation/signing notes](../docs/ANDROID-WORK-0.4.3.md) and the feature acceptance matrix. Earlier sections below describe historical releases.

## 0.4.2-preview

Version code 6. Shared product theme, section navigation, bilingual first-run introduction and RTL polish. Install over the existing preview without uninstalling. The signing certificate is unchanged. Introduction state is device-local and survives clearing the account cache. See [release notes](../docs/RELEASE-0.4.2.md). This is not a physical-handset acceptance test.

## 0.4.1-preview

Version code 5. Presentation path and local report practice are native Compose screens. Raw reports are temporary screen state; only explicitly selected dictionary entries are saved online. Install over the existing preview without uninstalling. Physical-handset acceptance remains unverified.

## 0.4 incremental preview (22 November 2026)

Current preview: version 4 / 0.4.0-preview. Read docs/0.4-DEVELOPMENT.md and docs/0.4-TEST-RESULTS.md (from the repository root) for the 0.3 comparison, exact test results, costs and limits. 24 QE topics across three study bands, 72 new graded units and 72 open-book reviews, with old lessons retained. Core levels are A2/B2/C1, not exhaustive A1-C2 instruction. Added evidence recommendations, static studies, writing guidance/local hints and saved-record analytics. No migration, auth/speaking/provider change, automatic AI or Play release work.

# QEnglish Android preview 0.3

Native Kotlin + Jetpack Compose + Material 3, Android 8.0+ (API 26). Same QEnglish email/password and shared backend as the web. This is an early preview, not the completed master specification.

## Install
Open the supplied `QEnglish-0.3-preview.apk` on Android and tap Install. If Android blocks this, use the install prompt's Settings to permit installs from that specific app (browser or file manager), then return and Install. Turn that permission off afterwards. No store listing or paid service is required. Sign in with your existing confirmed account. No sign-up/email workflow is included.

This APK is debug-signed for private testing, not a production/store release. Android may warn about an unknown developer. Verify the SHA-256 supplied with the attachment. A stable release signing key, release hardening and a real-device acceptance pass remain before wider distribution. This 0.3 build keeps the 0.1/0.2 signing key, so install it as an update without uninstalling.

## Build
Install JDK 17 and Android SDK 35, accept Android SDK licences, set ANDROID_HOME, then:

```
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Gradle wrapper 8.9, AGP 8.7.3, Kotlin 1.9.25. No secret config needed: only the existing public Supabase publishable key and HTTPS API URLs are included. Groq keys stay on the server. For a low-memory build use one worker as in gradle.properties.

## Implemented
- Existing account sign-in, automatic token refresh, Android-Keystore AES/GCM encrypted session, backup disabled.
- Today and adaptive plan, lessons, listening with server Orpheus speech and native TextToSpeech fallback, hidden transcripts, checks, completion, publisher video links.
- Assessment start/resume, answer draft saving, results, radar, assessment history, roadmap.
- Writing teacher/editor, document types, saved web/Android submissions, local draft saving.
- Saved business role-play, per-turn AI feedback, record/transcribe/edit/send, native speech playback, speaking word-match check.
- SM-2 vocabulary reviews through the existing server.
- English/Arabic navigation and RTL, light/dark/system theme, profile/target, explicit Sync and logout cleanup.
- Room account-scoped opened-lesson cache and queued idempotent lesson checks. Reconnect and tap Sync. No silent background AI requests. Completion remains online and server-validated.

## Verification and limits
- APK build and APK signature verification pass. Automated tests cover native English/Arabic login layout and developer credit, opt-in reminder scheduling/cancellation, reminder day/DST behavior, speech chunk limits, Room account isolation/queue cleanup, Retrofit auth/speech query+headers, and JSON helpers.
- Native login images were rendered with Robolectric and visually inspected. This is **not** a device/emulator install test.
- Live disposable-account API checks: 12 lessons, lesson checks/completion persisted, assessment resume, real Groq writing + saved history, real conversation feedback + finish. Test account and records removed after checks.
- The user reported that 0.1 installed and worked on his phone. This does not validate every feature or the 0.3 update. Full device acceptance for keyboard/back navigation, real microphone capture, new server audio, session restoration/Keystore integration, reminder delivery and Android/web end-to-end sync remains outstanding.
- Offline supports opened lessons, explicitly saved drafts and queued lesson checks only. Not a complete offline course downloader, background sync service or conflict-merging engine. Writing/AI/conversation/assessment submission requires internet.
- Optional local daily notifications are available in Settings, off by default. They use device local time, need notification permission on Android 13+, and can be delayed by battery saving. No paid push service. No full analytics exports, account deletion/export UI, production SMTP, or complete master-spec feature parity yet. AI scores are internal estimates, never official CEFR certification.
- Free Render can cold-start slowly. Free Groq quotas may return errors. Server audio uses free Groq Orpheus quota; when unavailable, playback falls back to an installed English voice. Recording needs microphone permission. AI feedback can be wrong; never submit confidential employer data.

## Follow-up
1. Real-device acceptance pass before calling this tested/install-verified.
2. Stable release signing/secure key retention and release distribution.
3. Expand offline tests, encrypted local learning data and cache retention controls.
4. Production auth: custom SMTP / Send Email hook remains needed before wider signup use. Supabase Data API stays off.

## Live QA record
Disposable account only, no protected users used. On 2026-11-21 live API checks passed for profile, 12-lesson catalogue, lesson detail, correct checks + completion + re-read, assessment creation/resume, actual writing evaluation + shared history, role-play start + actual AI reply/feedback + finish. This proves server/API compatibility, not a handset end-to-end acceptance test.

## 0.2 update record, 2026-11-21
- Server Orpheus is the default playback path in web and Android, with automatic browser/device fallback, slow playback, cancellation, and 200-character chunks. Keys stay server-side. Groq gpt-oss-120b chat is unchanged.
- Live authenticated production synthesis returned a real six-second WAV; the web listening lesson completed with the Server voice label. This does not prove audible playback on a physical Android phone.
- Login/settings include the small bilingual Developed by Abdelaziz Amr credit.
- Daily reminders are local, optional and default off. Enable them and choose a time in Android Settings. No exact-alarm permission or paid push service is used.
- Pronunciation stays an honest recognition/word-match check. The existing free stack has no validated acoustic/phoneme scoring; transcript-derived scores would not measure actual pronunciation.
- No domain is owned. Resend shared test mail cannot send to arbitrary recipients and Brevo requires authenticated sender/domain setup. Personal Gmail is not used as transactional mail. Supabase built-in email remains unchanged: 2 messages/hour, authorized team addresses only, not suitable for wider production signup. See https://supabase.com/docs/guides/auth/auth-smtp and https://resend.com/docs/knowledge-base/403-error-domain-mismatch .
- Supabase Data API stays off. No Play Store release or paid account was created.
- New reminder delivery, Android server audio, microphone capture, and real-device lifecycle behavior still need handset acceptance. Native screenshots use Robolectric rendering, not an installed emulator.

## 0.3 update record, 2026-11-22

The shared service now recommends lessons from saved assessment/check evidence and provides real-history analytics. Today shows completed lessons, review stats, recorded time or unknown, activity, goals, streaks and earned milestones. Vocabulary adds search, collections, difficult words and cached term browsing. Writing adds eight static templates, before/after examples, placeholder checks and device-local favourites. Seven scenarios provide no-AI guidance/model answers. Fourteen additional QE topics bring the catalogue to 26 concise lessons.

No new service, API key, migration, subscription or recurring cost. No added automatic AI calls. Existing auth, voice, AI configuration and Speaking Assessment are unchanged. Cached insights are not live data; favourites do not sync between devices. AI/reviews/writes still need connection. See ../docs/0.3-DEVELOPMENT.md for per-feature costs and limits.

Final automated verification: 13 native/contract/storage tests, including disk-backed queue reopen/failure/retry/account isolation, plus English/Arabic insight rendering. Debug assembly and signature/version checks pass. Live API tests use a disposable account only. These do not establish physical-handset behavior.
