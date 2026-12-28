# Azverba — development status

The one file to read first. It says what exists, what is actually tested, how to build and deploy it,
how to get the data back if it is lost, and what is knowingly not done.

Last rewritten: 21 December 2026, at commit `d9f985b`. Everything below was run, not assumed, unless
it is under **Known limits**.

## What this is

Azverba (formerly QEnglish) is an English-learning app for a quality engineer: practical business and
quality-engineering English, a guided daily path, and AI feedback on writing, conversation and spoken
interview answers. One account and one learning history across the Android app and the web app, both
on one backend.

- **Android** — Kotlin + Jetpack Compose, one module. This is the app the owner uses daily.
- **Web** — Next.js 15 + TypeScript in `web/`. Same backend, same account.
- **Backend** — FastAPI + PostgreSQL (Supabase), row-level security on every learner table.
- **AI** — one provider-agnostic layer (OpenAI-compatible: Groq by default), metered per call.

## Status at a glance

| Area | State |
|---|---|
| Backend API | 46 paths / 51 operations, 136 tests green |
| Android app | builds; 298 unit tests, split across 4 CI jobs |
| Web app | typechecks and builds in CI, deployed by workflow |
| Database | migrations apply from scratch, RLS tested |
| AI cost cap | enforced live, per project and per learner |
| Backups | nightly, encrypted, restored and compared on every run |
| CI | backend, web, Android on every push to main |
| Deploy | API on Render, web on Vercel, both from `main` |

## Layout

```
backend/            FastAPI app, tests
  app/routers/      one file per feature area (interview, writing, assessments, account, ...)
  app/ai/           provider layer, prompts, pricing, budget guard, JSON parsing
  app/engines/      assessment, planner, SRS, roadmap, writing, conversation, speech
  tests/            pytest suite, runs against a real Postgres
android/            Kotlin/Compose app, app/src/main and app/src/test (Robolectric)
web/                Next.js site
supabase/migrations schema, RLS policies, SQL functions — the source of truth for the database
backups/            what the nightly backup does and how to restore it
scripts/            db setup, seed, content builders, one-off checks
.github/workflows/  ci.yml, android.yml, db-backup.yml, deploy-web.yml
```

## What is tested

### Backend — 131 tests

```bash
# a database with the schema, RLS and seed data
./scripts/test_db.sh            # needs a local postgres superuser
cd backend && python -m pytest -q tests
```

The suite runs against a real PostgreSQL, not mocks, because most of what can go wrong here is
database-shaped: RLS isolation between learners, the migration chain applying to an empty database,
append-only history, and the AI budget guard. AI providers are the one thing mocked (a test-only
`MockProvider`, refused outside `APP_ENV=test`).

What it covers, in the areas that matter:

- **Assessment** — adaptive engine with simulated learners, start/resume/answer/complete, history.
- **Writing** — evaluation, fact preservation (numbers and codes dropped by a rewrite are flagged).
- **Interview** — the whole session graded in one AI request, a reply that arrives cut short still
  grading the answers it finished, and a request that graded nothing not using up the learner's
  allowance.
- **AI budget** — list-price metering per model and token type, the project cap and the learner cap
  each refusing the call, usage estimated and flagged when a provider reports none.
- **Account** — deletion requires the typed confirmation and the account's own password; export.
- **Database** — RLS isolation, direct cross-account writes rejected, role privileges.

### Android — 298 unit tests

Robolectric, on the JVM, no emulator. They cover the state machines (assessment flow, work session,
sentence coach, planner), the storage layer, the network contract, and the Compose screens that can be
mounted headlessly.

```bash
cd android && ./gradlew :app:assembleDebug :app:testDebugUnitTest
```

The suite does not fit one JVM on a free CI runner (it OOM-kills), so `android.yml` runs it in four
chunks plus a separate `assembleDebug`. That is a runner limitation, not a coverage choice: every
class runs in exactly one chunk.

### Web

`npm run typecheck` and `npm run build` in `web/`, both in CI. No component tests.

## How to build

**Backend** (Python 3.12; `backend/requirements.txt`):

```bash
cd backend && pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Configuration is environment-only (`app/core/config.py`): `DATABASE_URL`, `SUPABASE_JWT_SECRET`,
`SUPABASE_URL` + `SUPABASE_ANON_KEY` (password re-check on account deletion), `AI_BASE_URL`,
`AI_API_KEY`, `AI_MODEL`, and the caps. Nothing secret is in the repository.

**Android** (JDK 17, Android SDK 35):

```bash
cd android && ./gradlew :app:assembleDebug
```

The APK is `android/app/build/outputs/apk/debug/app-debug.apk`. CI builds and tests it but never signs
or publishes it.

**Web** (Node 20):

```bash
cd web && npm ci && npm run build
```

Needs `NEXT_PUBLIC_SUPABASE_URL`, `NEXT_PUBLIC_SUPABASE_ANON_KEY`, `NEXT_PUBLIC_API_URL`
(see `web/.env.example`).

## How to deploy

Both deploy from `main`. Nothing is deployed by hand.

- **API** — Render, service `qenglish-api` (Frankfurt, free plan), building `backend/` from
  `github.com/azverba/azverba` branch `main`. Build `pip install -r requirements.txt`, start
  `uvicorn app.main:app --host 0.0.0.0 --port $PORT`. Live at <https://qenglish-api.onrender.com>
  (`/health`, and `/docs` for the full surface). A push to `main` deploys.
- **Web** — `.github/workflows/deploy-web.yml` builds `web/` and uploads a prebuilt deployment to
  Vercel on every push to `main`.
- **Database** — schema changes are `supabase/migrations/*.sql`. They are applied automatically by
  the app itself: `backend/app/db/migrate.py` runs at startup (before the first request), so a deploy
  can never serve a schema that is behind the code. A migration that fails stops the process,
  uvicorn exits non-zero, Render marks the deploy failed and the previous version keeps serving;
  each file is one transaction, so the database is left exactly as it was. `schema_migrations`
  records what ran and with which checksum, so a re-run with nothing pending is one SELECT, two
  instances cannot race (advisory lock), and a file edited after it was applied is an error rather
  than a silent skip. To see the state without changing anything:
  `cd backend && python -m app.db.migrate --status`.

  Render's pre-deploy command would run earlier still, but that field is a gated feature on the free
  plan (the dashboard shows it disabled). If the service ever moves to a paid instance, set it to
  `python -m app.db.migrate` and nothing else changes.

**A red CI run does not stop a deploy yet.** That is the one remaining gap in this area: the Render
service still auto-deploys on the commit, and `deploy-web.yml` still runs on the push. The fix is a
workflow change (a deploy job that `needs:` the test jobs, plus a Render deploy hook instead of
auto-deploy); it is written up for the workflow owner, not applied here.

## Rolling back

The rollback point is a tag, never a commit hash someone has to remember. The current one is
**`known-good-2026-12-23-api`** (29a7b41), annotated with what makes it good: the live AI suite 8 of 8
against production, ten required status checks on `main`, and the emulator gate green on a real
Android runtime.

```bash
git fetch --tags && git tag -l 'known-good-*' | tail -3   # the newest is the anchor
git switch --detach known-good-2026-12-23-api             # look at it
cd backend && python -m pytest -q tests                   # prove it before trusting it
```

This was exercised on 23 December, not just written down. A deliberately broken API build was put on
production at 10:41 (a production-only 500 on `/writing/evaluate`, the kind CI cannot see), the live
AI suite caught it at 10:43, the known-good commit was deployed at 10:46 and production was serving
correctly again at 10:47, with the suite green at 10:48. Six minutes end to end, 47 seconds of it the
build. Two things learned in that drill, now in the doc because they cost time:
- The production environment is called `prod`, not `production`.
- A manual deploy turns Auto-Deploy off. Auto-Deploy is now set to **After CI Checks Pass**, so a red
  run on `main` no longer reaches production at all; if it is ever set back to On Commit, a red run
  deploys.

To put production back on it, revert what came after it (preferred: history stays linear and every
revert is reviewable):

```bash
git revert --no-edit <bad-commit>..HEAD
git push origin main                          # Render deploys the revert
```

In an incident, when speed matters more than history, move `main` back instead:

```bash
git push --force-with-lease origin known-good-2026-12-23-api:main
```

Render's Deploys page also has a Rollback action on every past deploy. It is the fastest lever, but
it puts production behind git until the next push, so use it to stop the bleeding and then fix main.

**The database does not roll back with the code.** Migrations are forward-only; the runner has no
down-migrations. Going back to an older commit leaves every migration that has run since still
applied. That is safe as long as migrations stay additive (a new column, function or table): old code
ignores what it does not know about, and that is exactly why they must stay additive. It is not safe
if a migration drops or renames something. If a bad migration ships, the fix is a new migration
forward, not a rollback.

## Commit and release discipline

Four rules, so a break can always be traced and undone:

1. **One concern per commit.** A migration and a UI change are two commits, even when they ship
together.
2. **A plain subject, then one short Arabic line** saying what changed for him, in his words. The
subject stays in English for the log; the Arabic line is what he reads when he asks what happened.
3. **Nothing is stacked on an unverified commit.** The suite runs before the next commit is made, not
only before the push.
4. **Every state we would be willing to ship gets a tag**, `known-good-YYYY-MM-DD`, annotated, with
the tests, the migrations and the production check that make it good.

## How to restore a backup

Full detail, including the exact commands and what each one proves, is in `backups/README.md`. The
short version:

1. `.github/workflows/db-backup.yml` runs nightly (04:17 Cairo) and on demand. It dumps `public` and
   `auth`, encrypts the dump with gpg (AES-256) before it leaves the runner, and commits only
   ciphertext to the `db-backups` branch (newest 14), plus a `.sha256` and a manifest with per-table
   row counts and the RLS policy count.
2. The key is the repository secret `BACKUP_ENCRYPTION_KEY`, with a copy kept privately outside the
   repository. Without it the dumps are unreadable, on purpose.
3. Every run has a `verify` job that proves the file is opaque, decrypts it, restores it into a
   scratch Postgres, and compares every table's row count and the policy count against the live
   database as it was at dump time. A backup that cannot be restored is a red run, not a surprise.

To restore for real: `git show origin/db-backups:db/azverba-YYYY-MM-DD.sql.gz.gpg`, decrypt with gpg,
then `psql -v ON_ERROR_STOP=1 < backup.sql` into an empty database after creating the roles the grants
name. `backups/README.md` has the copy-paste version.

## Known limits

- **The push credential expires around 19 January 2027.** Pushes use a fine-grained GitHub token
  scoped to this one repository with contents read and write. When it expires, pushes fail with a
  401. Replace it before a release, not in the middle of one.
- **Free tier everywhere, and it shows.** The Render free instance sleeps: the first request after a
  quiet period takes about 50 seconds. Supabase's free plan limits connections and auth emails
  (2 messages/hour, so sign-up email is not usable at scale). The AI runs on Groq's free tier, so
  the caps in `app/core/config.py` (project $5/month, learner $0.25/month, 90 project requests/day,
  40 learner/day) are what keep it free rather than what keeps it fast.
- **Built for one learner.** One owner, a handful of accounts. The database is multi-tenant with RLS
  and the caps are per learner, but nothing has been load-tested beyond a few concurrent requests.
- **The Android app is a private debug build.** No Play Store listing, no signing pipeline in CI, and
  the APK is handed over directly. The original signing key was lost once; the current one is backed
  up privately outside the repository.
- **AI feedback is learning material, not assessment.** Grading quality has not been calibrated
  against a teacher, and it is not a CEFR certification. Writing feedback is the most developed;
  spoken answers are graded on the transcript, not on pronunciation.
- **Pronunciation scoring is not implemented** (decided out of scope). The speaking checks compare
  words, not sounds.
- **Content is curated, not calibrated.** Lessons and questions were written for this project; CEFR
  labels are the author's, not empirically measured.
- **Supabase's REST data API (`/rest/v1/`) returns 503 PGRST002.** Confirmed against the live project
  on 21 December 2026: every table query fails while `/auth/v1/health` answers 200. Nothing in the
  product uses it — the web app uses Supabase only for auth, the Android app talks to this API, and
  the API talks to Postgres directly — so no feature is affected. It is a Supabase-side service
  fault; a project restart from the Supabase dashboard is the fix, and it is tracked as an open item
  rather than fixed here because it briefly interrupts sign-in.
- **`docs/` holds the build history** (per-version notes, the 0.3–0.5 development logs). It is a
  record, not a current description; this file is the current description.

## Running the whole check locally

```bash
./scripts/test_all.sh          # database + RLS, then the backend suite
cd android && ./gradlew :app:testDebugUnitTest
cd web && npm run typecheck && npm run build
```

That is the same set CI runs, minus the four-way split of the Android suite.
