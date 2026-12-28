# Linked writing strand, local candidate verification

Date: 22 November 2026
Status: locally verified candidate, not deployed or released.

## Changes

- Four original workplace-writing modules: observation/scope, chronology and pending verification, supplier requests, and balanced containment/CAPA updates.
- Each module has a learn stage, a guided draft/revision stage, and a fresh-case stage. There are 12 distinct fictional records and 20 module vocabulary items. Grammar support, controlled retrieval questions, original dialogue scripts, annotated models and revision guidance accompany the cases.
- Fresh-case models remain hidden in the ordinary UI until a first draft is saved. This is informal practice, not secure examination or proof of unaided work.
- Saved first drafts and revisions can be inspected together. Feature differences require matching recorded rubric versions. Original rows are not rewritten, and older model exposure stays unknown.
- Saved practice contributes to activity and streak counts, with all-record first-draft, revision and task counts. These are not language grades or lesson completion. Existing writing-submission counts are retained separately.
- Web and Android preserve older pending request bodies and IDs when only the new metadata differs. Android compares answer objects without depending on key order.
- No schema migration, provider change, signing change, package change, version bump or old-app change is included.

## Verification

- Backend: 80 tests passed against an isolated local PostgreSQL database.
- Specified-feature checker parity: 36 shared cases passed on backend, browser and Android. These cases do not validate general grammar, meaning or technical correctness.
- Web: production build passed. An actual local browser/API workflow verified first drafts, revisions, original snapshots, prerequisites, model gating, activity counts and replay of an old pending body without a second row.
- Browser layouts: English and Arabic at 320, 390 and 1280 pixels passed overflow and browser-error checks. Representative final layouts were inspected as images, including the narrow Arabic study-first view and saved comparison.
- Android: main and test source compilation passed. Across bounded test groups, 109 distinct local tests passed with zero failures, errors or skips. This includes 48 bilingual screen-render/network-route cases. It does not mean all 48 screenshots received individual visual review.
- Android visual inspection covered the new transfer-model gate, Arabic study/vocabulary and actual activity-counter pixels, and saved first-draft/revision rendering using a response exported from the actual local API. Representative home, dark home, Arabic progress navigation and large-text settings images were also inspected.
- The six older bridge cases and their shared checker cases are byte-for-byte unchanged. New backend/browser content assets are byte-identical. Android packages the shared backend content assets.
- Application identity, manifest, signing configuration, database schema and authentication/provider configuration have no candidate diff.

One broad Android test attempt lost its build process under memory pressure. It is not counted as a successful run. The complete local suite was subsequently covered by smaller test groups with bounded memory, and their fresh XML results were checked and deduplicated by class and case name.

## Preserved delivered release

The delivered 0.5 files were not rebuilt or changed. Their hashes were rechecked after candidate validation:

- APK SHA-256: `06ce101170c447265e63b8e5ad964ecd3a948db0a044ff622beff7cfc02ef27e`
- Source ZIP SHA-256: `0e6fcc8e1a1870ddbbe4daeeaf7abe26ef5408501e9f4559871e8abe1880344b`

## Remaining acceptance gate

No candidate push, preview deployment, new APK, source release, live test account, live learner write or live credential lifecycle has occurred in this increment.

Before release, the next bounded phase needs an authorized personal-preview rollout and a disposable live acceptance lifecycle. Recommended coverage is two disposable QA accounts: one for web/Android save, reload, revision, old-request replay and cross-device evidence; the second for account isolation. Remove all test-created records and accounts after acceptance. Existing learners must not be used for QA. Check old 0.5 client compatibility after the server change, then validate a separately versioned, same-package/same-signature Android release. Preserve the delivered 0.5 artifacts and their access settings.

Independent educational and quality-engineering review, validated CEFR calibration, free-writing semantic/grammar grading, pronunciation evaluation and learning-effectiveness validation remain outside this increment. The dialogue assets are scripts, not a new validated listening or pronunciation assessment.
