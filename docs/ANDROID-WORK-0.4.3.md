# QEnglish Work 0.4.3, independent native delivery

22 November 2026

## Identity and installation

- Launcher name: **QEnglish Work**.
- Application ID: `com.qenglish.work`, distinct from the existing `com.qenglish.app` preview.
- Version: `0.4.3-work`, version code `1`. Android 8.0+ / API 26 minimum, target 35.
- This is a signed native Compose release APK, not a WebView wrapper or website shortcut. Release debugging is disabled.
- Install alongside the old QEnglish app. Do not remove the old app or clear its data. Nothing in this release installs onto, exports from or modifies that existing installation.
- Sign in with the existing QEnglish account. Cloud-saved learning records use the existing account identity and shared backend. Local drafts, cached lessons, queued unsent answers, favourites, settings, introduction state and reminders are not automatically transferred.
- In particular, do not log out of the old app as a migration step. Its existing logout clears local settings, cache and pending answers.

## Included product scope

The current and approved features remain native: the Learn for work homepage and adaptive plan, real account-backed metrics and recommendations, lessons/checks/listening, spaced vocabulary review and collections, assessment/resume/history/roadmap, writing templates and explicit AI evaluation/history, workplace conversation with record/edit/send and saved history, speech playback/server fallback, honest transcript word-match practice, local report language tools and selected-term saving, presentation/daily-QE practice, account-scoped opened-lesson caches/queued checks/local drafts, sync controls, bilingual themes/onboarding and optional reminders.

This means the existing product scope and approved design changes, not every future roadmap item. It does not add a full offline course downloader, background conflict merging, certified CEFR or acoustic pronunciation scoring, production email infrastructure, or store publication. See the feature acceptance matrix for each area and the remaining handset checks.

## Retained signing and future updates

This independent application has its own stable, encrypted PKCS12 keystore. The encrypted backup is retained in the owner's private QEnglish Drive folder as `QEnglish-Work-release-signing.p12`. Its password is retained separately in the saved credential named `QEnglish Android release signing`.

- Key alias: `qenglish-work`.
- Certificate SHA-256: `2EEB89C5C7AAE310F1E8997D4AF31F11AF1445BFDDC0CAF760485D27F323F459`.
- Encrypted keystore SHA-256: `9d4bede8c836ffcb1d313dab5d507b6b572e23e74a3d4457ca1cf5cbc2b05881`.
- The backup was downloaded again, hash-checked and used to sign the delivered release. Signing is not dependent on a disposable default debug key.
- Never replace this signing key for an update to `com.qenglish.work`. Retain the application ID and certificate, and increase version code above `1` for subsequent releases.
- The old application's unavailable signing key was not recovered, replaced, or used. The new key does not sign updates for the old package.

For an authorized future build, retrieve the encrypted backup, verify its hash/certificate and obtain its password into a private file. Set `QE_ANDROID_KEYSTORE` to the keystore file and `QE_ANDROID_PASSWORD_FILE` to that private password file, then run `:app:assembleRelease` with Java 17. Keep both files outside the source tree and remove temporary password copies afterward. Verify the resulting APK's application ID, version code, signature certificate and checksum before distributing it. Never commit signing files/passwords or include them in source ZIPs.

## Acceptance limits

Native compilation, signing/manifest inspection and automated test/render coverage do not prove installation or hardware behaviour on the user's phone. Actual installation, Android Keystore/session restoration across a device restart, microphone permissions/capture, audible speech playback, notification delivery/battery restrictions and keyboard/back-navigation lifecycle acceptance still need a handset check. No protected learner account is used for QA. Explicit AI/voice features retain the existing free-provider limits and were not newly exercised against paid services.

The web and backend remain as deployed. No database/auth/provider/model/schema/content-ID or Data API settings change is part of this delivery. No paid service, Play Store submission or public launch.
