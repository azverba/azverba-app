# Learning-depth coverage audit and next unit
22 November 2026, source checkpoint e784d55f3eb06ca943005619c117f0e27f536700. Internal working research, not a new release.

## Answer

All 14 quality-work areas in the owner's original 21 November brief have a named introduction in the packaged catalogue. That does not mean the requested full module treatment is complete. Each domain introduction currently has one vocabulary item, three teaching blocks, a two-turn listening script, one comprehension question and a writing prompt. The 0.6 writing strand and 0.7 workshop add more useful work on four cross-cutting writing skills, but do not supply deep, varied coverage across the 14 domains.

Failure Analysis is a useful next coherent unit: its dedicated coverage is especially thin, and it has no dedicated topic in the 144-entry graded course. The local prototype now includes a reading-to-listening correction, evidence reconciliation, grammar contrasts, original writing, a different transfer case and a later-session case. It is authored and structurally checked, NOT integrated or released. Audio playback and actual learning effectiveness remain unverified.

## Evidence and counting rules

- Original owner request: authenticated WhatsApp message at 23:55:41 Cairo, 21 November 2026, message ID wamid.HBgMMjAxNTUzODQ2MDgzFQIAEhggQUNGQ0M3ODkzNUFDRkZEN0Q1MEE4QzU4MTgxMzEzMjQA. Requires vocabulary, expressions, grammar, reading, listening with existing playback, comprehension, writing and workplace scenarios for 14 domains. Explicitly forbids developing/upgrading speaking assessment and pronunciation scoring.
- Released repository source: https://gitlab.com/abdelaziz-qenglish/qenglish/-/commit/06695c80db0a4f68a2d1316ae6b59395e7a3d910 . Local source tree checkpoint e784d55f is the uploaded branch parent of this merge.
- `backend/app/content/offline_course05.json`: packaged catalogue and full lesson bodies. Count an entry as an entry, not necessarily a complete lesson. It includes short reviews.
- `backend/app/content/practice05.json`, `practice05_cases.json`, `practice06.json`, `practice06_cases.json`, `sentence_coach07.json`: local practice content and variants.
- `content/lessons.py`, `content/listening.py`, `content/bank.py`: original source material. The bank contains 98 authored items and 40 term records, not 98 lessons or a verified current learner/database total.
- No protected learner account, current learner progress or live database was queried for this map. Labels in the source are not CEFR validation.
- Machine-readable exact introduction IDs/counts and graded topics are in `coverage-evidence.json`.

## Catalogue composition

| Packaged grouping | Entries | What that count means |
|---|---:|---|
| Quality English: B2 to C1 | 12 | Eight original micro-lessons plus four listening entries |
| Quality Engineering English Library | 14 | One short introduction for each requested domain |
| Graded Quality English 0.4 | 144 | 24 topics × three labelled bands × teaching/review pair |
| Advanced Presentations and Daily QE Practice 0.4.1 | 54 | 24 presentation entries plus 30 daily-work entries |
| Total | 224 | Mixed catalogue entries, not 224 full-depth lessons |

The source's skill labels are reading80, grammar76, writing31, vocabulary25, listening5, business_communication5, quality_terminology2. These are navigation labels. Most bodies also contain a script, so listening-labelled entries are not the full script count. Conversely, a script in a body is not proof of independent listening practice.

The catalogue's individual CEFR labels are A2:58, B2:89, C1:77. Path headings advertise broader A1/A2, B1/B2 and C1/C2 bands. Neither set establishes attained proficiency or a validated A1–C2 curriculum.

## Domain coverage

Every row below also has the same short introduction structure described above. The graded column counts only direct topic matches, not every passage that mentions the domain. Graded counts include reviews and repeated formats. Practice overlaps are curricular judgments, not automatic evidence of completion.

| Requested domain | Direct graded entries | Deeper cross-cutting overlap | Remaining emphasis |
|---|---:|---|---|
| Incoming Quality Control | 6 | Daily incoming handoff; observation/scope writing | Varied inspection records, listening corrections and independent reporting |
| Outgoing Quality Control | 6 | Scope/status language | Distinct outgoing handoff, customer context and varied evidence gaps |
| Supplier Quality Management | 6 | Requests, supplier writing/escalation | Multi-turn negotiated requests without inventing agreement |
| Non-Conformity Reports | 6 | Grammar, NCR samples and writing strand | Multiple complete NCR communication chains and targeted feedback |
| CAPA | 6 | Containment/effectiveness daily work; balanced update | Repeated decisions about action evidence versus effectiveness evidence |
| Root Cause Analysis | 6 | 5 Why and fishbone topics; chronology | Varied competing explanations, evidence requests and later revision |
| 8D | 6 | 8D/CAPA original micro-lessons and report samples | Connected report revision across stages, not isolated terminology |
| Failure Analysis | 0 | One short introduction; hypothesis language elsewhere | New connected listening-to-report unit, proposed below |
| Technical Reports | 6 | Daily reporting, presentations, four writing modules | Longer original reports with dependable meaning-sensitive feedback |
| Quality Meetings | 6 | Meeting micro-lessons and handoff practice | Different speakers, clarification and correction of a spoken record |
| Professional Emails | 0 | Supplier writing, request strand, email samples | Sustained thread handling and original recipient-aware writing |
| Customer and Supplier Communication | 0 | Supplier, meetings, email work | Customer-facing uncertainty and changing requirements |
| ISO 9001 terminology | 6 | Audit topic and one introduction | Language use with verified source boundaries; not compliance advice |
| Lean Six Sigma terminology | 12 | Lean6 and Six Sigma6 direct topic entries | More contextual reading, listening and accurate interpretation |

The remaining graded topics are PQC, 5 Why, fishbone, FMEA, control plans, SPC, MSA, PPAP, APQP, internal audit, cost of quality and supplier performance. Those broaden topic names, but do not prove depth or standards coverage.

## Repetition that matters

- All 72 graded teaching/review pairs have identical listening objects within the pair. A learner can therefore revisit the same script rather than extract new spoken information.
- The 72 graded teaching entries contain only three distinct English explanations under the exact heading `Grammar in context`, one reused across each band's 24 topics. Contextual examples help, but this is not a broad grammar sequence.
- Each of the 14 domain introductions has only one comprehension item. A correct multiple-choice answer is not sufficient evidence of original workplace communication.
- The 12-stage 0.6 strand supplies four modules with learn/guided/transfer stages: observations and scope; chronology and pending verification; specific supplier requests; balanced containment/CAPA updates. The 0.7 workshop adds eight controlled meaning-repair cases to those modules. Neither adds a complete domain curriculum or validates free writing.

These are concrete source facts. They support deepening a connected unit before adding more topic cards.

## New authored unit, local prototype only

`backend/app/content/failure_analysis08_draft.json`, generated reproducibly by `scripts/build_failure_analysis08_draft.py`.

Working title: Failure analysis: reconcile the spoken correction before reporting.

1. Read a preliminary log of 24 boards and four failure entries, where the distinct-board count is not yet confirmed.
2. Hear new information: one entry was duplicated, three distinct boards were affected, two were retested and both failed again, one remains untested. The audio is not the written passage repeated.
3. Answer six controlled questions covering the corrected count, denominator, retest scope, unsupported cause, record correction and requested next step.
4. Study three worked contrasts: after versus because of; failure events versus distinct units; did not recur versus cannot recur.
5. Write an original 80–140 word manager update before viewing a 98-word model. Apply a six-dimension self-review, not a fabricated automatic grade.
6. Use a different display-module record with five events across three units and only one retested unit. Three controlled checks and an original report, no prose model.
7. Return in a later learner-chosen session to a third record: six events across four boards, two retested with mixed results. Explain an unsupported sentence deliberately avoided. The suggested two-day gap is an authoring choice, not a validated optimal schedule.

All names, results and lots are fictional. This is language practice, not a test procedure or shipment decision. The exercise does not infer a mechanism from reproduction conditions.

## Local checks completed

`python -m unittest discover -s tests/content08 -v` passed all 12 authoring checks. They cover record arithmetic, separate audio/read sources, deterministic question keys and bilingual feedback presence, worked-model length and record boundaries, no prose model in transfer/delayed cases, explicit delivery/assessment limits, unchanged source catalogue counts and no client/API import of this draft. The model and three fictional records were also read for internal consistency. These are structural checks, not executed audio, renderer acceptance, language-expert review or evidence of learning. `git diff --check` passed. No Android/web rebuild or external deployment was needed for an unreferenced authoring pack.

Reproduce coverage with `python scripts/audit_learning_coverage08.py`. Rebuild the draft with `python scripts/build_failure_analysis08_draft.py`.

## What is not yet implemented

This pack is not imported by a client or API and has not changed 0.7. Required before delivery:

- Existing playback integration, replay, device voice availability and audio quality.
- Accessible transcript/no-audio path without punishing access needs. Transcript/model/help exposure must be separate from correctness; older unknown exposure remains unknown.
- First-response/first-draft sequencing, scoped draft persistence, revision comparison and ownership checks using existing supported storage.
- Correct use of existing completion semantics. No passing from opening content, playing audio or saving arbitrary text.
- Arabic support for all learner-facing prompts and feedback, not only the main instructions and current controlled checks.
- Native/web interaction and pixel verification at narrow Arabic/English widths, plus regression testing.
- A later-session attempt with genuinely separate state before calling anything delayed or independent.
- No claim of validated free-writing feedback, CEFR attainment or educational effectiveness.

## Cost and compatibility

The authored pack adds no service, key, API call, recurring cost or schema. Content can be packaged locally; playback depends on existing device capabilities, and cloud-save remains network-dependent. The future renderer must reuse supported interfaces rather than assume a new migration. No authentication/provider/speaking-assessment change is planned. This is not an authorization to release, add credentials or create live QA accounts.

## Design sources and limitations

- British Council, practitioner guidance, Process writing: https://www.teachingenglish.org.uk/professional-development/teachers/teaching-knowledge-database/n-p/process-writing . Supports planning, drafting, revision and editing as distinct activities.
- Council of Europe, official language-assessment guidance, Classroom assessment: https://www.coe.int/en/web/common-european-framework-reference-languages/classroom-assessment . Supports feedback relevant to a learning task without converting labels into a proficiency certificate.
- IES/What Works Clearinghouse, evidence-based secondary-writing practice guide (2016): https://ies.ed.gov/ncee/wwc/Docs/practiceguide/wwc_secondary_writing_110116.pdf . Supports explicit strategy instruction, modeling, practice and reflection. School-focused, not validation for adult EFL software.
- IES/ERIC recommendation summary: https://files.eric.ed.gov/fulltext/ED597318.pdf . Same underlying guide, not independent corroboration.
- NCTE professional position statement (2018): https://ncte.org/statement/teachingcomposition/ . Writing depends on purpose/audience and benefits from revision and useful feedback.
- ACER instructional book excerpt: https://www.acer.org/files/Effective_Writing_Instruction.pdf . Supports explicit goals and self-monitoring. Not a trial of this product.

These previously fetched/read sources inform design. They do not independently validate the original fictional technical content. No external expert, standards-compliance or learning-effectiveness review has taken place.
