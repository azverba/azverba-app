# External services and cost
| Service | Use | Cost |
|---|---|---|
| Supabase | Postgres + Auth | Free tier is enough for one learner (verify current limits at supabase.com/pricing) |
| Backend hosting | FastAPI | Free/low tier (Render/Fly/Railway) or run locally; check provider pricing |
| Vercel | Next.js hosting | Free hobby tier (non-commercial) |
| LLM | Writing feedback, grading productive items, conversation | Pay-per-token, or **free with local Ollama**. Set `AI_PRICE_*` and `AI_MONTHLY_BUDGET_USD`; the API blocks calls past the cap |
| TTS | Server Groq Orpheus, browser/Android fallback | Free-tier quota only; unavailable/quota errors fall back automatically |
| STT | Existing Groq transcription | Existing free-tier quota; typed input remains available |
| Android reminders | Local AlarmManager/notifications, optional | No push provider or subscription |
Prices change; none are hardcoded as facts here. The app stores real token usage in `ai_usage` and shows estimated spend.
