# QEnglish 0.4.2 preview

22 November 2026

## Changes

- Shared teal, navy and mint identity across Android and web, with clearer type, spacing, cards, input fields and icons.
- Grouped navigation keeps every existing learning and practice screen reachable. Android sections have a clear back action.
- Three-step first-run introduction in English and Arabic, with skip, language switch and replay in Settings. Signed-in Android users are not interrupted. The introduction is device-local and does not change account authentication.
- Better Arabic layout and separate left-to-right English learning text, question choices, templates and report fields.
- Clearer loading, error and empty states. Skill charts use the same 0-100 range. Native assessment weaknesses are readable evidence instead of raw JSON.
- Fixed independent Android learning panels that could be skipped while their parent was loading. Read-only panels no longer share the guard used for user commands.

## Verification

- Backend: 62 tests passed against a fresh disposable database.
- Android: 79 distinct tests passed, including 44 bilingual screen/state render cases, six first-run behavior tests and 29 existing/new contract, storage, parser, reminder, writing and evidence-format tests. The final affected-screen rerun passed 16 visual cases and all 29 unit tests.
- Web: production build passed. 83 screenshots and 103 browser checks passed, including English, Arabic, 320px mobile, desktop, dark theme, welcome skip/replay, error/loading, answer selection, writing feedback, saved conversation and local report extraction.
- Shared JavaScript report extraction: 12 fixture cases plus input/output bounds passed. Writing format hints: 10 assertions passed.
- Actual Android renders and web screenshots were visually inspected. RTL defects found during that review were fixed and inspected again.
- The local report exercise made no upload request in the tested flow. Synthetic fixtures were used, not private learner data.
- APK: package com.qenglish.app, versionCode 6, versionName 0.4.2-preview, minimum Android 8.0 / API 26, target API 35. Same debug signing certificate as 0.4.1, allowing an in-place update.

## Limits

This is still a privately distributed, debug-signed preview, not a Google Play release. Install as an update rather than uninstalling, to preserve local unsynced work. Keep a backup of important drafts.

Rendering and automated checks are not a new physical-device acceptance test. Microphone behavior, background reminders, audio playback and the overall feel still need checking on a handset. Real AI and voice calls were not repeated for this visual-only increment. AI feedback can be wrong and is not technical quality approval.

No paid service, AI provider/model, account-auth flow, schema, protected learner account or Supabase Data API setting was changed. No confidential workplace material was used. Existing free-hosting cold starts, AI quotas and signup-email limits still apply. First-run guidance does not remove those limits or make the app ready for unrestricted public signup.

## Delivery state

Android build and local verification are complete. The code is in the existing private GitLab repository. The deployed web introduction and login were checked at phone size in Arabic and English, including language switching, completion and persistence after reload. The APK was uploaded to the existing owner-only Drive folder, downloaded again and verified against its SHA-256. Source, executed results and visual evidence accompany the private release. There is no public launch.
