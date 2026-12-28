# From audit finding to improvement review, 0.12 candidate

This adds the next coherent English-practice path plus a read-only cross-path progress view, not a complete fourteen-domain curriculum, an ISO 9001 course or a lean/Six Sigma certification. Four communication skills run through three original fictional cases: missing recheck records found at an internal audit (guided chain A31), waiting waste at a packing line (transfer chain P07) and a control-chart review after a nozzle change (later revisit C58). The three cases deliberately differ: a bounded finding answered with evidence and a verified recheck; an improvement trial whose waiting result is measured but whose cause stay is unproven; and a revisit where the chart shows the change held for the observed window only.

Twelve encounters each have distinct starting records and spoken updates carrying corrections or new information, four controlled questions, original writing and a changed revision/reflection. Twenty self-rated vocabulary cards and eight language explanations cover requirements and advice (must/should/may), audit evidence in passives, reporting what others found (reported statements), results up to now (present perfect), and bounded improvement claims. Only the first four guided encounters have prose models after the first snapshot. Transfer/revisit cases do not. No free-writing meaning assessment, expert validation, measured retention, standards-compliance or CEFR claim is made.

## Cross-path progression

A new read-only endpoint `GET /learning-paths/work-progress` returns per-path evidence-grounded summaries (completed steps, snapshot and revision counts, first-choice corrections, vocabulary review counts) across the four work paths for the signed-in learner, with bilingual next-step suggestions derived from that evidence. The web Learning Insights area and the systems path surface this as a cross-path panel. It reports what the learner actually did in their own records; it does not award credit, compute mastery or enrol anything in the background. Existing lesson activity, streaks and cloud vocabulary are untouched.

## Reuse and preservation

The existing work-path UI/state workflow is reused through the same pack-specific engine on web and Android. The inspection, investigation and handoff paths keep their serialized versions, account-local keys and cloud resources unchanged. The new path has separate systems-path-1 state, systems12 local namespace and systems-path explicit cloud resource. No earlier draft is migrated or reset. Native pack selection uses the shared WorkPaths definition; existing routes, assets, storage keys and resources are unchanged. Existing six-snapshot cap, immutable first checks/help evidence, corrupt-state preservation, scoped reset, export and explicit cloud conflict/preview/backup handling remain.

The existing learning_workspace table, RLS/CAS and retry/export/deletion paths are used without schema or auth changes. The backend rejects the other paths' state versions, and they reject this one. No account data, lesson activity, AI usage, mastery or streak is fabricated. Home and Practice Studio expose all four paths on web and Android.

## Cost and limits

No new dependency, provider, key requirement, schema, infrastructure or recurring charge. No provider/config changes, live learner writes, pronunciation work or Speaking Assessment changes. Existing installed device English voice/transcript only. Packaged native reading/writing is local; cloud copy needs internet and an uncached web page needs network. Path cards are self-rated with a simple local schedule, not measured retention. Sign-out clears native local data, so export or deliberately save/verify a cloud copy first.

British Council grammar references and ASQ lean/DMAIC descriptions inform the language explanations. Fictional records and criteria are not ISO 9001 compliance advice, an audit method, lean or Six Sigma certification or a technical determination. No tool settings, audit conclusions, release decisions or corrective-action approvals are generated. An improvement trial's measured result covers the observed window only and is not evidence the cause cannot return.

## Executed checks so far

- 106 local backend tests passed on isolated UTF-8 Postgres (96 pre-existing plus 10 new), including the new pack parity/contract tests, cross-account RLS, cloud conflicts/deletion/export and cross-path rejection. One framework deprecation warning.
- New pack parity, 12 distinct reading/audio sources, 48 questions, 20 cards, model boundaries and old/new serialized-state separation checked by the fixture script (10/10).
- Production web build passed. The new path's complete 12-step browser flow passed with synthetic owners, intercepted network and mocked audio, including conflict/preview/backup, offline/reload, invalid state and six bilingual width combinations; screenshots pixel-inspected at 320/390/1280 in English and Arabic.
- Android: 31 unit test classes passed via filtered per-class runs (156 tests, 0 failures, 1 live-acceptance test skipped by design); the version-guard test expectation was updated for versionCode 9 / 0.12.0-work. Signed release APK verified against the retained certificate. Physical handset and audible-voice acceptance remain unverified, as before.
