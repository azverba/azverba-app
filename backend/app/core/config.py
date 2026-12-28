from functools import lru_cache
from pydantic_settings import BaseSettings, SettingsConfigDict

class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")
    app_env: str = "dev"                         # dev | prod | test
    # Render sets this on every deploy. /health reports it so a live check can say which commit it
    # actually tested: a push run starts seconds after a push while a deploy takes a minute, so
    # without it a result can describe the build before the one the run names.
    render_git_commit: str = ""
    database_url: str = "postgresql://postgres:postgres@localhost:5432/postgres"
    # Pending migrations are applied at startup as well as in the deploy's pre-deploy step, so the
    # app can never serve traffic against a schema that is behind the code. Set false only to get
    # the process up for a one-off recovery; the pre-deploy step still guards normal deploys.
    migrate_on_startup: bool = True
    supabase_jwt_secret: str = ""                # HS256 secret (Supabase > Project Settings > API)
    supabase_jwks_url: str = ""                  # optional: asymmetric signing keys
    supabase_url: str = ""                       # https://<project>.supabase.co (password re-auth)
    supabase_anon_key: str = ""                  # the project's public anon key (never the service key)
    cors_origins: str = "http://localhost:3000"
    # AI (provider-independent). provider: openai_compat | anthropic | mock (mock only when app_env=test)
    ai_provider: str = "openai_compat"
    ai_base_url: str = "https://api.openai.com/v1"   # also Groq, OpenRouter, Gemini-compat, Ollama (http://localhost:11434/v1)
    ai_api_key: str = ""
    ai_model: str = ""
    ai_price_in_per_mtok: float = 0.0            # override; 0 = use the published price table
    ai_price_out_per_mtok: float = 0.0
    # Metered caps. Money is metered at list price for both the project and the learner, and a
    # request cap backs it up so a free (zero-price) tier still has a ceiling that refuses calls.
    ai_monthly_budget_usd: float = 5.0           # project, USD per calendar month
    ai_user_monthly_budget_usd: float = 0.25     # one learner, USD per calendar month
    ai_daily_requests: int = 90                  # project, requests per day (below a 100/day free tier)
    ai_user_daily_requests: int = 40             # one learner, requests per day
    ai_monthly_requests: int = 2000              # project, requests per calendar month
    ai_rate_limit_per_min: int = 20
    # One provider's HTTP call, and the whole call including every provider and every retry. The
    # chain multiplies attempts, so without a ceiling one learner request could run for minutes.
    ai_provider_timeout_seconds: int = 45
    ai_call_timeout_seconds: int = 120
    # Nothing in this app may bill: a model that is not on a verified free tier is refused rather
    # than trusted. See app/ai/free_tier.py for the models and the evidence.
    ai_free_tier_only: bool = True
    # The providers a call may use, in order, for example "groq,gemini,openrouter". Empty keeps the
    # single AI_PROVIDER / AI_BASE_URL / AI_API_KEY / AI_MODEL pair above, which is how the service
    # ran before there was a chain. A named provider with no key is skipped, so a chain can be
    # configured ahead of the key being added. Every provider named here must be free tier: nothing
    # in this app may bill, and no provider may hold a card.
    ai_providers: str = ""
    groq_api_key: str = ""
    groq_base_url: str = "https://api.groq.com/openai/v1"
    groq_model: str = ""                            # empty = use AI_MODEL; never substituted silently
    gemini_api_key: str = ""
    gemini_base_url: str = "https://generativelanguage.googleapis.com/v1beta/openai"
    gemini_model: str = "gemini-2.5-flash"           # free tier; no card on the Google project
    openrouter_api_key: str = ""
    openrouter_base_url: str = "https://openrouter.ai/api/v1"
    openrouter_model: str = "z-ai/glm-5.3:free"        # a :free model, priced at zero by OpenRouter
    # The writing gate. When on, POST /lessons/{id}/complete refuses a lesson that carries a
    # writing task until that writing has been graded, so a lesson cannot be finished on an
    # unread answer. Off when unset, because a build that has no writing screen cannot satisfy
    # it, and the deploy must not break the build that is on his phone today.
    lesson_writing_gate: bool = False
    stt_model: str = "whisper-large-v3"           # Groq speech-to-text (free tier); uses AI_BASE_URL / AI_API_KEY

@lru_cache
def get_settings() -> Settings:
    return Settings()
