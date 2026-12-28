# Outgoing inspection to customer handoff, 0.11 candidate

This adds the next coherent English-practice path, not a complete fourteen-domain curriculum or an OQC/reporting compliance course. Four communication skills run through three original fictional cases: a panel scratch found before dispatch, a barcode mismatch at a dispatch audit, and a scratch reported by the customer weeks after handoff. The three final outcomes deliberately differ: a clean full-lot recheck with one outstanding customer confirmation; a contained-but-open mismatch whose origin check is unfinished; and a post-handoff recurrence that reopens review and ends in a bounded corrective trial, not a prevention claim.

Twelve encounters each have distinct starting records and spoken updates carrying corrections or new information, four controlled questions, original writing and a changed revision/reflection. Twenty self-rated vocabulary cards and eight language explanations cover bounded reporting (passives, sample scope), meeting updates and correction markers (present perfect, to be precise), objections and agreements (reported-speech backshift, first conditional) and recipient-aware handoffs (scheduled future forms, could-you-confirm requests). Only the first four guided encounters have prose models after the first snapshot. Transfer/revisit cases do not. No free-writing meaning assessment, expert validation, measured retention or CEFR claim is made.

## Reuse and preservation

The existing inspection path UI/state workflow is reused through the same pack-specific engine on web and Android. Its serialized version, account-local key and cloud resource remain unchanged, as does the investigation path's. The new path has separate handoff-path-1 state, handoff11 local namespace and handoff-path explicit cloud resource. No 0.9 or 0.10 draft is migrated or reset. Native pack selection is generalized from a boolean to the shared WorkPaths definition; existing inspection/investigation routes, assets, storage keys and resources are unchanged. Existing six-snapshot cap, immutable first checks/help evidence, corrupt-state preservation, scoped reset, export and explicit cloud conflict/preview/backup handling remain.

The existing learning_workspace table, RLS/CAS and retry/export/deletion paths are used without schema or auth changes. The backend rejects the other paths' state versions, and they reject this one. No account data, lesson activity, AI usage, mastery or streak is fabricated. Home and Practice Studio expose all three paths on web and Android.

## Cost and limits

No new dependency, provider, key requirement, schema, infrastructure or recurring charge. No provider/config changes, live learner writes, pronunciation work or Speaking Assessment changes. Existing installed device English voice/transcript only. Packaged native reading/writing is local; cloud copy needs internet and an uncached web page needs network. Path cards are self-rated with a simple local schedule, not measured retention. Sign-out clears native local data, so export or deliberately save/verify a cloud copy first.

British Council references inform the language explanations. Fictional records and criteria are not technical recommendations, an inspection method or a release/closure authority. No tool settings, release decisions or customer commitments are generated. A clean recheck covers the inspected lot only, and a corrective trial is not evidence that recurrence is impossible.

## Executed checks so far

- 96 local backend tests passed on isolated UTF-8 Postgres (90 pre-existing plus 6 new), including cross-account RLS, cloud conflicts/deletion/export and cross-path rejection. One framework deprecation warning.
- Existing 9 inspection and 10 investigation state groups passed; new pack parity, 12 distinct reading/audio sources, 48 questions, 20 cards, model boundaries and old/new serialized-state separation checked.
- Production web build passed. The new path's complete 12-step browser flow passed with synthetic owners, intercepted network and mocked audio, including conflict/preview/backup, offline/reload, invalid state and six bilingual width combinations; screenshots pixel-inspected at 320/390/1280 in English and Arabic.
- Android native state/UI tests, signed APK and full release lint: see release report. Physical handset and audible-voice acceptance remain unverified, as before.
