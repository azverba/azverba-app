# Azverba Android 0.15.0

23 November 2026, Cairo

## Workplace practice today
The primary Today action opens one connected workplace session, using the four existing practical paths. Selection reads the signed-in account's current local records, not potentially older explicit cloud copies. Existing drafts, content IDs, path state formats, snapshots and review schedules are retained.

The session offers reading/listening, controlled questions, first writing before model access, changed revision with reflection, then the learner's actual saved choices and writing with the next task. It reuses the existing material and rules, without adding AI grading. A previously self-reviewed word due in that selected path can be reviewed at the end. Unseen cards are not falsely labelled overdue. There is no fixed duration claim.

Existing standalone path screens remain in Practice, including export, explicit cloud save, preview/replace conflict handling and recovery of unreadable records. The session never uploads work automatically. Local automatic saves retain the original owner-scoped namespace and format. An unreadable record is not silently replaced. Existing auth, providers, backend and web code are unchanged in this release. The backup still contains the previous undeployed web candidate; it is not live.

Selection prioritizes an unfinished path with existing work, using snapshot/review timestamps when available and stable path order when draft timestamps do not exist. Within it, the current unfinished drafted step is resumed; otherwise the first accessible unfinished step is selected. It does not invent a most-recent draft timestamp. When all work steps have records, it offers a due previously reviewed card or reports that no such review is due.

## Verification
38 native automated tests pass, zero failures/errors:
- WorkSessionPlanTest: 6
- WorkSessionUiTest: 2
- InspectionPathStateTest: 5
- InspectionPathUiTest: 5
- Onboarding042Test: 6
- AzverbaLandscapeTest: 14

Native main/test and release compilation passed. Signed APK assembly and release vital lint passed. Full lintRelease was not run to completion and is not claimed passed. Native pixels inspected: English session introduction and final actual-writing/next-step view; 320dp Arabic resumed later systems draft; Arabic landscape Today entry. These are native Robolectric renders with synthetic local data, not web screenshots or physical-handset acceptance.

No production learner records were read or written. No deployment, GitLab token, new account, provider change, paid service or Play publication. Temporary signing container and password files deleted after verification.

## APK
Application ID: com.qenglish.work
Version code: 13
Version name: 0.15.0-azverba
Minimum SDK: 26; target SDK: 35
Certificate SHA256: 2eeb89c5c7aae310f1e8997d4af31f11af1445bfddc0caf760485d27f323f459
APK SHA256: 2a87ec2c770448c5943a06bc1e611dc0d835d12436a7f69b6143cbb9a765be25
APK bytes: 12942468

Install over the existing Azverba/QEnglish Work app without uninstalling. Physical handset update, microphone/audio, keyboard/insets and notifications remain unverified. Existing local records are removed by the app's existing sign-out cleanup, so export important work from its standalone path before signing out. No new background sync behavior is introduced.

## 0.15.1 (code 14)
Android only. Today now shows the creator portrait (existing bundled photo, unmodified, cropped round) in the pinned header above the scrolling page. Header only; Settings/account is unchanged and the portrait is separate from the learner account. Welcome tour, Learn catalogue and the 0.15.0 workplace session are unchanged. No web, backend, auth, provider or data changes. Tests: HomePortraitTest (2), Onboarding042 (6), AzverbaLandscape (14), WorkSessionUi (2), NativeUi (16) pass.
