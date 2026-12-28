# Technical decisions
| # | Decision | Why | Trade-off |
|---|---|---|---|
| 1 | Supabase (Postgres, Auth, RLS) + FastAPI | Free tier, managed auth, real SQL; FastAPI for AI orchestration and engines | Two deployables; API uses a direct DB connection |
| 2 | Next.js + TypeScript (web) | Requested; strong charting/RTL ecosystem | Needs Node hosting (Vercel free tier) |
| 3 | Kotlin + Compose + Room (Android) | Requested; offline-first | APK build needs Android SDK (not available in this sandbox) |
| 4 | OpenAI-compatible provider + Anthropic provider | One adapter covers OpenAI, Groq, OpenRouter, Gemini-compat, Ollama (free/local) | Provider quality varies; prompts versioned |
| 5 | Rasch 1PL, not 3PL | Few items, one learner: simple and explainable; no guessing parameter needed with calibrated starter bank | Item difficulties are CEFR-assigned, not empirically calibrated yet |
| 6 | SM-2 | Documented, simple, proven | No per-user optimisation (FSRS is a later option) |
| 7 | Listening/speech via on-device TTS/STT first | Zero cost (Android TextToSpeech/SpeechRecognizer, Web Speech API) | Quality/availability varies; server STT later |
| 8 | Single-learner first | Multi-user safe via RLS already; no admin/tenant features | Admin tooling deferred |
