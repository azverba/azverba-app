"""Published list prices per model and token type, in USD per 1M tokens.

The provider may be free (a Groq free tier, a local model), but the tokens still cost
something at list price: metering them at zero is what made the cap unreachable. These are
the published list prices, used unless AI_PRICE_IN_PER_MTOK / AI_PRICE_OUT_PER_MTOK are set.
"""

# (input, output) USD per 1M tokens, published list prices.
MODEL_PRICES: dict[str, tuple[float, float]] = {
    # Groq
    "llama-3.3-70b-versatile": (0.59, 0.79),
    "llama-3.1-8b-instant": (0.05, 0.08),
    "openai/gpt-oss-120b": (0.15, 0.75),
    "openai/gpt-oss-20b": (0.10, 0.50),
    "whisper-large-v3": (0.0, 0.0),                 # billed per audio hour, not per token
    "canopylabs/orpheus-v1-english": (0.0, 0.0),    # billed per character, not per token
    # OpenAI
    "gpt-4o-mini": (0.15, 0.60),
    "gpt-4o": (2.50, 10.00),
    "gpt-4.1-mini": (0.40, 1.60),
    # Anthropic
    "claude-3-5-haiku-latest": (0.80, 4.00),
    "claude-sonnet-4-20250514": (3.00, 15.00),
    # Google (OpenAI-compatible endpoint)
    "gemini-2.0-flash": (0.10, 0.40),
    "gemini-2.5-flash": (0.30, 2.50),
}


def prices_for(model: str, default_in: float = 0.0, default_out: float = 0.0) -> tuple[float, float]:
    """(input, output) price for a model. An explicit setting wins; then the table; then the default."""
    if default_in > 0 or default_out > 0:
        return default_in, default_out
    key = (model or "").strip()
    if key in MODEL_PRICES:
        return MODEL_PRICES[key]
    # A dated or suffixed name ("llama-3.3-70b-versatile-0125") still matches its family.
    for name, price in MODEL_PRICES.items():
        if key.startswith(name):
            return price
    return default_in, default_out
