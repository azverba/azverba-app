> Historical first delivery. The later, separately authorized [QEnglish Work independent native delivery](ANDROID-WORK-0.4.3.md) supplies an APK under a different application ID and retained signing key. It does not update the old package.

# QEnglish 0.4.3: Learn for work

22 November 2026

## Scope

The approved warm ivory, indigo and peach design is implemented on the existing web app, with matching native Android source changes. This is a private development increment, not a public launch or Play Store release.

### Web

- Compact homepage KPIs use the existing authenticated `/today` and `/analytics` responses. No concept fixtures are imported by production code.
- The primary lesson and destination come from `/recommendations`. The Arabic NCR display adaptation applies only to that existing lesson title; all other recommendations display their own titles and objectives.
- Due review, conversation and writing have direct entries. No AI call runs automatically.
- Seven saved activity dates, ending at the API's `as_of` date, share one window and display the response timezone. Skill estimates share a zero-to-100 scale.
- Null, loading and failed values stay unknown. A failed refresh labels visible values as the last loaded data. No missing metric becomes an invented zero.
- Plan completion/skip actions, every existing route, recommendation evidence and full progress history remain available.
- Horizontal desktop navigation, bilingual menus, local fonts, cards, fields, charts and light/dark colors carry the shared identity through existing screens. Login behavior and session handling are unchanged.
- Catalogue completion means mixed units, including lessons and short reviews, not a count of full lessons.

### Native Android source

- Matching theme, local fonts, compact KPIs, work illustration, recommendation, review/practice entries, saved weekly activity and skill priorities.
- Existing plan practice actions and full history remain available in expandable sections.
- Offline cached analytics/recommendations are explicitly labeled as saved copies. Unknown metrics have no fabricated score.
- Package, version code, session code and backend endpoints remain unchanged. There is no new installable Android release in this increment.

## Executed local verification

- Web production build and TypeScript check passed.
- Existing bilingual web regression harness: 103 checks, 83 screenshots, no failures, uncaught JavaScript errors or unexpected network requests.
- New homepage suite: 31 checks, including changed metric responses, changed recommendation ID/title, seven-day activity, null recall, missing plan, no assessment, partial network failure, loading, dark mode, narrow layouts, preserved plan PATCH destination and no duplicate history fetch.
- Native Kotlin production and test compilation passed.
- Native: 80 distinct tests passed across recorded batches: 48 bilingual screen/state render cases and 32 existing UI, contract, onboarding, writing/parser and evidence tests. Final screen batch included empty and failed homepages. Affected screens were rerendered after compacting the native header.
- Actual pixels were inspected, including Arabic/English phone, desktop, 320px web, native light/dark and empty/error states. These checks do not claim a full accessibility audit.

Tests use synthetic local data and intercepted requests, never the owner's protected learner accounts. No live learner account was used for acceptance testing. Frontend rendering does not establish real microphone, voice-provider, notification or handset-install behavior.

## Android signing blocker

The prior private preview's signing key is not available through the current supported recovery sources. The existing APK includes the certificate, not the private key. No replacement key or differently signed APK was generated. Installing over the current Android preview cannot be promised. Do not uninstall the currently working app; its backend compatibility is unchanged. The Android source is prepared and locally tested, but an install-over release needs the original signing material or a separate explicit migration decision.

## Unchanged boundaries

No backend code, database/auth flow, schema, content IDs, saved progress, AI provider/model or Supabase Data API setting changed. No paid service, automatic AI, protected-account QA, public signup expansion or Play Store work. Existing free-hosting cold starts, provider quotas and email restrictions remain.
