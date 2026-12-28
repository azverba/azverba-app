# Azverba Android 0.14.1 repair

23 November 2026, Cairo

## Repair shipped in the Android APK
- Existing signed-in learners receive the creator introduction once after moving to the new identity. The real supplied portrait is shown in a circle. A separate local completion flag preserves earlier onboarding state and avoids showing the introduction on every return.
- Settings can intentionally replay the introduction.
- Learn opens the actual module/lesson catalogue directly, with vocabulary and spaced review clearly accessible.
- Today brings daily-plan access forward and places the four extended workflow summaries in an optional section. Existing workflow routes remain in Practice.
- Android package, namespaces, authentication, history identifiers, curriculum, providers and signing configuration are unchanged. No production learner data was written during QA.

## Verification
- 6 native onboarding tests pass in Arabic and English, including an existing signed-in learner whose old onboarding flag is already complete, dismissal, composition restart and intentional replay.
- 14 native landscape screen tests pass.
- Native main and test Kotlin compilation pass.
- Actual native signed-in welcome and landscape Today pixels were inspected. The supplied real face is present, and navigation remains readable.
- Release assembly and release vital lint pass. Full lintRelease analysis did not complete within the available execution windows. This is not reported as a full lint pass or as a clean full-lint report.
- A separate local web candidate builds and passes 46 focused checks, but is NOT deployed. Web is not evidence of Android device acceptance.

## APK identity
- Application ID: com.qenglish.work
- Version code: 12
- Version name: 0.14.1-azverba
- Minimum SDK: 26; target SDK: 35
- Certificate SHA256: 2eeb89c5c7aae310f1e8997d4af31f11af1445bfddc0caf760485d27f323f459
- APK SHA256: 14cc66db527321a89be45e3aea1030310e3b0940b4225041c091647ef9b52029
- APK bytes: 12926084

Install over the existing QEnglish Work / Azverba app without uninstalling. The retained certificate matches the preceding APK. Physical handset installation, microphone/audio, keyboard/insets, notifications and launcher-mask acceptance remain unverified until tested on the user's handset.

## Publication and preservation
The Android APK is uploaded privately for the owner. Temporary local signing container and password copies were deleted after verification. No GitLab token was created, no source changes were published to GitLab and no web deployment was made. The source backup contains the native repair plus the undeployed web candidate, clearly separated by client directories.
