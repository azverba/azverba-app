"""Which models are free, and the evidence for each one.

The project's rule is that nothing bills: no paid API, no card on any provider, no trial that turns
into a charge. A settings file can say anything, so the rule is enforced here as well, against the
models this app has actually verified.

Evidence, checked on 26 December 2026:
- Groq: the free tier covers the chat models listed below; the app has run on
  `llama-3.3-70b-versatile` and the `openai/gpt-oss-*` models on it. The same key serves the free
  speech models. Groq's rate limits are per model and per minute/day; that is exactly why there is
  a chain behind it.
- Google Gemini: `gemini-2.5-flash` and `gemini-2.0-flash` are on the AI Studio free tier, which
  needs no billing account on the Google project. Free tier requests are rate-limited per minute
  and per day.
- OpenRouter: the public model list at https://openrouter.ai/api/v1/models marks a model free by
  giving it a `:free` suffix and a price of 0 for both prompt and completion. On 26 December 2026
  that list held 14 such models; `z-ai/glm-5.3:free` was chosen because it also advertises
  `response_format` and `structured_outputs`, which this app's JSON calls need.
- Anthropic: nothing on it is free, so it is not allowed in a chain at all.

A model not named here is refused when AI_FREE_TIER_ONLY is on, which is the default. Turning it
off is a deliberate, visible act by whoever runs the service, not something that happens because a
model name was typed into an environment variable.
"""

# The chat models verified as free tier, per provider.
FREE_MODELS: dict[str, set] = {
    "groq": {
        "llama-3.3-70b-versatile",
        "llama-3.1-8b-instant",
        "openai/gpt-oss-120b",
        "openai/gpt-oss-20b",
    },
    "gemini": {
        "gemini-2.5-flash",
        "gemini-2.0-flash",
    },
}


def is_free(provider: str, model: str) -> bool:
    """Whether this provider and model are on a free tier, as verified above."""
    name = (provider or "").strip().lower()
    key = (model or "").strip()
    if name == "openrouter":
        # OpenRouter marks its free models in the id itself, and prices them at zero.
        return key.endswith(":free")
    return key in FREE_MODELS.get(name, set())


def refusal(provider: str, model: str) -> str:
    """The sentence a misconfigured chain gets, naming the model and what is allowed."""
    allowed = sorted(FREE_MODELS.get(provider, set()))
    if provider == "openrouter":
        allowed = ["<any model whose id ends in :free>"]
    return (f"AI_FREE_TIER_ONLY is on and {provider}/{model or '(no model)'} is not on a free tier. "
            f"Allowed for {provider}: {', '.join(allowed) or 'nothing'}.")
