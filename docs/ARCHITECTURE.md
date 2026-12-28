# Architecture

```mermaid
flowchart LR
  subgraph Clients
    A[Android app<br/>Kotlin + Compose + Room]
    W[Web app<br/>Next.js + TypeScript]
  end
  subgraph Supabase
    AU[Auth - JWT]
    PG[(PostgreSQL + RLS)]
  end
  subgraph Backend[FastAPI service]
    API[REST API]
    ENG[Engines: assessment, roadmap,<br/>planner, SM-2, writing guard]
    AIL[AI layer: provider abstraction,<br/>budget guard, usage log]
  end
  LLM[(LLM provider<br/>OpenAI-compatible / Anthropic / local Ollama)]
  A & W -- sign in --> AU
  A & W -- Bearer JWT --> API
  API --> ENG
  API -- "SET ROLE authenticated + uid claim" --> PG
  API --> AIL --> LLM
```

## Principles
- **One source of truth:** Postgres. Both clients talk only to the FastAPI API (and Supabase Auth for sign-in).
- **RLS twice:** the API runs every learner query as role `authenticated` with the caller's uid, so Postgres enforces
  isolation even if a handler forgets a filter. Append-only history tables have no UPDATE/DELETE policy.
- **Deterministic engines:** scoring, prioritisation, time allocation and spaced repetition are pure Python (no AI),
  unit-tested. AI is used only for grading free-text/speech and for writing feedback, and its output is validated.
- **No faked AI:** if the provider is down, unconfigured or over budget, the API returns 503/429 and records nothing.
  Mock providers exist only for tests and refuse to load unless `APP_ENV=test`.
- **Offline sync (Android):** every write carries a client-generated `client_id` (unique per user) = idempotent retries.
  History rows are never overwritten; mutable rows (profile, SRS card) carry `version` for conflict detection.

## Assessment model
Rasch (1PL) ability per skill, MAP estimate with a weak prior; level is not assumed (start at B1/B2 boundary).
Next item = closest difficulty to current estimate. Stop at SE <= 0.55 (min 5, max 10 items). AI-graded items weigh 0.7.
Confidence is reported and low-evidence skills are flagged. Output is an internal estimate, never an official CEFR result.

## Roadmap model
`priority = 0.40 gap + 0.25 error burden + 0.20 professional relevance + 0.10 prerequisite boost + 0.05 retention risk`,
each with a human-readable reason. Daily minutes = 35% spec baseline (10/10/10/15/15) + 65% weakness demand, 40% cap per activity.
Levels rise only from graded reassessment with confidence >= 0.6, never from lesson completion.
