# Environment setup
## Backend (works today)
1. Python 3.12; `cd backend && pip install -r requirements.txt`
2. Create a Supabase project (free). Run `supabase/migrations/*.sql` in the SQL editor (or `supabase db push`).
3. `backend/.env`:
```
DATABASE_URL=postgresql://postgres:<pw>@<host>:5432/postgres   # Supabase > Project Settings > Database
SUPABASE_JWT_SECRET=<JWT secret>                                  # Project Settings > API (or SUPABASE_JWKS_URL for asymmetric keys)
AI_PROVIDER=openai_compat        # or anthropic
AI_BASE_URL=https://api.openai.com/v1   # Groq/OpenRouter/Ollama (http://localhost:11434/v1) also work
AI_API_KEY=<key>                 # server-side only
AI_MODEL=<model name>
AI_PRICE_IN_PER_MTOK=<usd>  AI_PRICE_OUT_PER_MTOK=<usd>  AI_MONTHLY_BUDGET_USD=5
```
### More than one AI provider
The AI layer can hold several free-tier providers and move down the list when one is rate-limited,
times out, answers a 5xx or sends a reply that cannot be read. `AI_PROVIDERS` names them in the
order they are tried:
```
AI_PROVIDERS=groq,gemini,openrouter
GROQ_API_KEY=<key>          # optional: falls back to AI_API_KEY when AI_BASE_URL is Groq
GEMINI_API_KEY=<key>        # Google AI Studio free tier, no card on the project
OPENROUTER_API_KEY=<key>    # OpenRouter, used with a :free model
```
Models can be set with `GROQ_MODEL`, `GEMINI_MODEL` (default `gemini-2.5-flash`) and
`OPENROUTER_MODEL` (default `z-ai/glm-5.3:free`). A provider named with no key is skipped, so the
chain can be written before the keys exist. With `AI_PROVIDERS` empty the service uses the single
`AI_PROVIDER` / `AI_BASE_URL` / `AI_API_KEY` / `AI_MODEL` pair exactly as before. Every provider in
the chain must be free tier: nothing in this app may bill, and no provider may hold a card. Voice
(speech to text, and the spoken reply) still calls Groq directly and is not part of the chain.

4. Seed content: `python scripts/seed.py` (uses DATABASE_URL, service role connection).
5. Run: `cd backend && uvicorn app.main:app --reload` -> http://localhost:8000/docs
## Tests
`scripts/test_all.sh` needs a local PostgreSQL (user postgres/password postgres on localhost).
## Android
Needs JDK 17 and Android SDK 35. See android/README.md.

## Native Android
See android/README.md. JDK 17, SDK platform/build-tools 35, Gradle wrapper 8.9. Run `cd android && ./gradlew :app:assembleDebug :app:testDebugUnitTest`. Existing Vercel/Render source paths and deployment settings are unchanged. No new paid service or server secret is required.

## 0.3 content update
After existing migrations and seed content, run `python scripts/seed_curriculum03.py` with the existing DATABASE_URL to add the 14 original QE topics and terms. This idempotent script modifies global content only. No new migration or AI key is needed.
