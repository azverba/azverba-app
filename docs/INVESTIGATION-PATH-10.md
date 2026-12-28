# Investigation to corrective-action review, 0.10 candidate

This adds the next coherent English-practice path, not a complete fourteen-domain curriculum or an 8D/CAPA compliance course. Four communication skills run through three original fictional cases: fixture/inspection evidence, label-template mismatch, and a fastening recurrence. The three final review outcomes deliberately differ: the stated criterion met with closure unsigned; insufficient planned coverage; and an observed recurrence with missing coverage.

Twelve encounters each have distinct starting and spoken-update sources, four controlled questions, original writing and a changed revision/reflection. Twenty self-rated vocabulary cards and eight language explanations cover hypotheses, attribution/contrast, action states/purpose and bounded review language. Only the first four guided encounters have prose models after the first snapshot. Transfer/revisit cases do not. No free-writing meaning assessment, expert validation, measured retention or CEFR claim is made.

## Reuse and preservation

The existing inspection path UI/state workflow is reused through a pack-specific engine. Its serialized version, account-local key and cloud resource remain unchanged. The new path has separate investigation-path-1 state, investigation10 local namespace and investigation-path explicit cloud resource. No 0.9 draft is migrated or reset. Native shared validation reads the selected pack version. Existing six-snapshot cap, immutable first checks/help evidence, corrupt-state preservation, scoped reset, export and explicit cloud conflict/preview/backup handling remain.

The existing learning_workspace table, RLS/CAS and retry/export/deletion paths are used without schema or auth changes. The backend rejects the other path's state version. No account data, lesson activity, AI usage, mastery or streak is fabricated. Home and Practice Studio expose both paths.

## Cost and limits

No new dependency, provider, key requirement, schema, infrastructure or recurring charge. No provider/config changes, live learner writes, pronunciation work or Speaking Assessment changes. Existing installed device English voice/transcript only. Packaged native reading/writing is local; cloud copy needs internet and an uncached web page needs network. Path cards are self-rated with a simple local schedule, not measured retention. Sign-out clears native local data, so export or deliberately save/verify a cloud copy first.

ASQ references inform general problem-solving terminology, not the fictional causal conclusions or an authorized factory procedure. British Council references inform language explanations. Fictional criteria are not technical recommendations. No tool settings, release decisions or investigation prescriptions are generated. Qualification is not evidence that human error is impossible, and a clean multi-change trial does not isolate one cause.

## Executed checks so far

- 90 local backend tests passed on isolated UTF-8 Postgres, including cross-account RLS, cloud conflicts/deletion/export and cross-path rejection. One framework deprecation warning.
- Existing 9 inspection state groups and 10 investigation state groups passed; new pack parity, 12 distinct reading/audio sources, 48 questions, 20 cards, model boundaries and old/new serialized-state separation checked.
- Production web build passed. Both old and new complete 12-step browser flows passed with synthetic owners, intercepted network and mocked audio, including conflict/preview/backup, offline/reload, invalid state and six bilingual width combinations.
- All 20 selected old/new native state/UI tests passed. Actual narrow Arabic and wider English pixels inspected. Test harness pixels, not physical-handset acceptance.

Full release lint passed with two warning-level and three informational findings, no errors. Signed APK: com.qenglish.work code 7, version 0.10.0-work, minSdk26/target35. APK SHA-256 54ea3e926f41e65e179a62f682a53057cd4e2301469cc067afcb1ad06edb0075; retained signing certificate SHA-256 2eeb89c5c7aae310f1e8997d4af31f11af1445bfddc0caf760485d27f323f459. Embedded path pack is byte-identical to web/backend. Post-version identity and 24 of 25 selected native regression tests passed together; the existing timing-sensitive SentenceCoach UI case passed alone unchanged, as it did at 0.9. This is a rerun caveat, not an unqualified first-pass result. Compilation exceeded bounded command timeouts before cache-completing; no failed compilation is represented as a passing test. Source upload and deployment are verified separately. No physical phone, audible-output or live synthetic-account acceptance is claimed.
