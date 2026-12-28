# Azverba 0.14 client-design completion candidate

## Actual implementation
This continues the original full redesign request. It is not a separate optional feature project. The 0.13 foundation supplies the identity, welcome, typography, tokens, four destinations and core layouts. This candidate finishes the identified client-layout gaps within the existing Next.js and Compose applications.

- Native Progress opens the real cached analytics and recommendations, with explicit unavailable/offline handling preserved. Existing evidence detail, assessment, history and roadmap remain accessible.
- Native Practice has separate Write, Speak, Listen, Investigate and Apply groups.
- Learn shows actual module description, activity counts, completion progress and status. Catalogue order and identifiers remain unchanged.
- Both lesson screens show passed-check progress from saved exercise IDs and current correct answers, not an invented proficiency score.
- Writing puts the editor and resulting feedback before optional tools. Native feedback presents scores, corrected/professional versions and change explanations without raw object dumps. Original requests, storage and history callbacks remain.
- Speaking has a readable recognized-word result and retains technical details in an expandable section. It is still not accent assessment.
- Vocabulary has a clearer recall-first hierarchy. Inspection shows its actual current workflow stage. All workflow state engines remain unchanged.
- Web detailed tools have constrained reading/editor widths, distinct screen layouts, responsive scenario groups and workflow tabs. Playback/recording actions use matching outline icons rather than emoji.
- Native content is centered and capped at 1000dp. Tablet/landscape content remains scrollable with fixed four-destination navigation.

## Preservation boundaries
No backend, schema, curriculum, provider, authentication or account changes. No paid dependency or service. Technical namespace com.qenglish.app and application ID com.qenglish.work are unchanged. Existing data IDs, local keys, progress writes and signing configuration are unchanged. The APK version changes only so Android can install this as an update. No production learner was used in synthetic QA.

## Verification completed
- Web typecheck and production build pass after all layout edits.
- Earlier full route sweep: 90 phone/desktop renders. Additional tablet/landscape sweep: 36 renders with no overflow or page errors.
- Latest changed-screen sweep: 30 combinations across dark phone, tablet, landscape and desktop, including writing evaluation and selected assessment choices, no overflow or page errors. Additional EN390/AR320 feedback screenshots were captured before the longer sweep reached its process time limit; the uncompleted long run is not counted as a passed suite.
- Native main/test Kotlin compilation passes.
- Native tablet and landscape fixture suites pass. Latest writing/lesson feedback suite passes with localized selectors. Latest landscape plus navigation, standalone identity, saved-practice compatibility, writing checks and five workflow state-engine regression suite passes.
- Actual pixels inspected: narrow Arabic writing feedback, tablet English lesson, tablet native English analytics, tablet Arabic native writing feedback, landscape speaking, tablet/desktop workflows and welcome.
- Fixtures intercept external web requests and native tests use MockWebServer. These tests do not prove live provider availability.

## Publication checkpoint and limits
At this document's creation, these follow-up changes are local only. The last live main was independently checked in the authenticated GitLab repository on 23 November 2026, approximately 14:46 Cairo: 9658cf0ed30195ff0543408fb1a0f8ffdaa877d2, the 0.13 merge. No newer remote main commit was present.

The prior one-update upload credential was revoked and is not reused. Publication needs an authorized existing route or fresh owner-approved temporary write access. No new credential is created by this candidate.

Physical handset installation, keyboard/insets, actual microphone/voice playback, notification timing, and device-specific launcher masks remain unverified. Automated screenshots are not handset acceptance. Existing provider-unavailable states remain. Production learning records were not probed or altered to manufacture a preservation claim.

## Signed artifact verification
Release assembly and release lint pass. APK application ID com.qenglish.work, versionCode11, versionName0.14.0-azverba, minSdk26/targetSdk35. Signer SHA256 matches retained 0.13 certificate: 2eeb89c5c7aae310f1e8997d4af31f11af1445bfddc0caf760485d27f323f459. Temporary local signing-file copies were removed after verification. This is not proof of installation on a handset.
