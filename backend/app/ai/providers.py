import time, httpx
from .base import AIResult, AIError, AINotConfigured
from ..core.config import Settings


def estimate_tokens(text: str) -> int:
    """Tokens in a piece of text, for a reply that did not report its usage.

    About four characters per token, which is close enough for the English the app sends and
    receives. The number is marked as an estimate in the usage row: a provider that omits `usage`
    used to meter as zero, so the money cap could never see that call at all.
    """
    return max(1, len(text or "") // 4)


def metered(usage: dict, prompt_text: str, reply_text: str) -> tuple[int, int, bool]:
    """(input tokens, output tokens, estimated) from the provider's usage, filling in what it left out.

    Providers usually report both counts; some report neither, and some report only the prompt.
    Whatever is missing or zero is counted from the text and flagged, so a zero in the usage table
    always means "nothing was said", never "nobody measured it".
    """
    def count(key):
        if not isinstance(usage, dict):
            return 0
        value = usage.get(key)
        try:
            return int(value or 0)
        except (TypeError, ValueError):
            return 0
    tin = count("prompt_tokens")
    tout = count("completion_tokens")
    estimated = False
    if tin <= 0:
        tin, estimated = estimate_tokens(prompt_text), True
    if tout <= 0:
        tout, estimated = estimate_tokens(reply_text), True
    return tin, tout, estimated


# The HTTP answers that mean "not now" rather than "not this request". Another provider can take
# the same call. A 400 or a 401 is this provider's verdict on the request itself, and asking the
# next one the same question only spends its allowance on a call that fails the same way.
RETRYABLE_STATUS = {408, 409, 425, 429}


def _retryable(status: int) -> bool:
    return status in RETRYABLE_STATUS or status >= 500


def _finish_reason(first: dict, key: str = "finish_reason") -> str:
    """Why the provider stopped writing: `length` means the reply was cut off at the output limit.

    It is the only honest evidence that a reply is short because of the budget and not because the
    model had nothing more to say, and it is what tells a cut reply apart from a garbled one.
    """
    reason = first.get(key) if isinstance(first, dict) else None
    return reason if isinstance(reason, str) else ""


def _reply_text(d) -> tuple[str, str]:
    """The reply text and why it stopped, from an OpenAI-shaped body, or a retryable error.

    Every shape is checked before it is used: a body that is not an object, a `choices` that is not
    a list, a first choice that is not an object, a message that is not an object and content that
    is not text each used to reach the app as an AttributeError or a TypeError, which is a 500 for
    something a second provider can answer. A malformed reply is exactly what the chain exists for.
    """
    if not isinstance(d, dict):
        raise AIError("AI reply was not an object", retryable=True)
    choices = d.get("choices")
    if not isinstance(choices, list) or not choices:
        raise AIError("AI reply had no choices", retryable=True)
    first = choices[0]
    if not isinstance(first, dict):
        raise AIError("AI reply had no message", retryable=True)
    stopped = _finish_reason(first)
    cut = stopped == "length"
    message = first.get("message")
    if not isinstance(message, dict):
        raise AIError("AI reply had no message", retryable=True)
    content = message.get("content")
    if content is None:
        raise AIError("AI reply was empty", code="unreadable", retryable=True, truncated=cut)
    if not isinstance(content, str):
        raise AIError("AI reply content was not text", retryable=True)
    if not content.strip():
        # An empty reply is the provider sending nothing to read, not the provider refusing: a
        # reasoning model that spends its whole allowance thinking ends exactly here.
        raise AIError("AI reply was empty", code="unreadable", retryable=True, truncated=cut)
    return content, stopped


class OpenAICompatProvider:
    """Works with OpenAI, Groq, OpenRouter, Google Gemini (OpenAI-compat endpoint), Ollama, LM Studio, vLLM.

    One class, one wire format. `name` says which of those this instance is, so the usage row and
    the log name the provider that answered rather than the shape of its API. The parts can be
    given explicitly, which is how one process holds several of them at once.
    """
    name = "openai_compat"
    def __init__(self, s: Settings, *, name: str | None = None, base_url: str | None = None,
                 api_key: str | None = None, model: str | None = None):
        self.base_url = (base_url or s.ai_base_url or "").rstrip("/")
        self.api_key = api_key if api_key is not None else s.ai_api_key
        self.model = model or s.ai_model
        if name:
            self.name = name
        if not self.model:
            raise AINotConfigured("AI_MODEL is not set")
        if not self.api_key and "localhost" not in self.base_url:
            raise AINotConfigured("AI_API_KEY is not set")
    def complete(self, system, user, *, json_mode=True, max_tokens=2000, temperature=0.2) -> AIResult:
        t0 = time.time()
        body = {"model": self.model, "temperature": temperature, "max_tokens": max_tokens,
                "messages": [{"role": "system", "content": system}, {"role": "user", "content": user}]}
        if json_mode:
            body["response_format"] = {"type": "json_object"}
        try:
            r = httpx.post(self.base_url + "/chat/completions", json=body,
                           timeout=getattr(self, "timeout", 90),
                           headers={"Authorization": f"Bearer {self.api_key}"})
            r.raise_for_status()
            d = r.json()
        except httpx.HTTPStatusError as e:
            # The provider's own explanation is the only thing that makes a 400 diagnosable.
            # Without it a live outage reads "Client error '400 Bad Request'" and nothing else.
            detail = ""
            try:
                detail = (e.response.text or "").strip()[:300]
            except Exception:
                pass
            status = getattr(e.response, "status_code", 0) or 0
            raise AIError(f"AI request failed: {e}" + (f" :: {detail}" if detail else ""),
                          retryable=_retryable(status)) from e
        except httpx.TimeoutException as e:
            raise AIError(f"AI request timed out: {e}", retryable=True) from e
        except httpx.HTTPError as e:
            raise AIError(f"AI request failed: {e}", retryable=True) from e
        except ValueError as e:
            # A body that is not JSON at all is a malformed reply, not the learner's problem.
            raise AIError(f"AI reply was not JSON: {e}", retryable=True) from e
        text, stopped = _reply_text(d)
        tin, tout, est = metered(d.get("usage") or {}, system + "\n" + user, text)
        return AIResult(text, tin, tout, self.name, self.model, int((time.time() - t0) * 1000), est,
                        truncated=stopped == "length")

class AnthropicProvider:
    name = "anthropic"
    def __init__(self, s: Settings):
        if not s.ai_api_key or not s.ai_model:
            raise AINotConfigured("AI_API_KEY and AI_MODEL are required for the anthropic provider")
        self.s = s
    def complete(self, system, user, *, json_mode=True, max_tokens=2000, temperature=0.2) -> AIResult:
        t0 = time.time()
        sys = system + ("\nRespond with a single valid JSON object only." if json_mode else "")
        try:
            r = httpx.post("https://api.anthropic.com/v1/messages", timeout=90,
                           headers={"x-api-key": self.s.ai_api_key, "anthropic-version": "2023-06-01"},
                           json={"model": self.s.ai_model, "max_tokens": max_tokens, "temperature": temperature,
                                 "system": sys, "messages": [{"role": "user", "content": user}]})
            r.raise_for_status()
            d = r.json()
        except httpx.HTTPStatusError as e:
            status = getattr(e.response, "status_code", 0) or 0
            raise AIError(f"AI request failed: {e}", retryable=_retryable(status)) from e
        except httpx.HTTPError as e:
            raise AIError(f"AI request failed: {e}", retryable=True) from e
        except ValueError as e:
            raise AIError(f"AI reply was not JSON: {e}", retryable=True) from e
        if not isinstance(d, dict):
            raise AIError("AI reply was not an object", retryable=True)
        blocks = d.get("content")
        if not isinstance(blocks, list) or not blocks:
            raise AIError("AI reply had no content", retryable=True)
        text = "".join(b.get("text", "") for b in blocks
                       if isinstance(b, dict) and isinstance(b.get("text"), str))
        if not text.strip():
            raise AIError("AI reply was empty", code="unreadable", retryable=True,
                          truncated=d.get("stop_reason") == "max_tokens")
        tin, tout, est = metered(d.get("usage") or {}, sys + "\n" + user, text)
        return AIResult(text, tin, tout, self.name, self.s.ai_model, int((time.time() - t0) * 1000),
                        est, truncated=d.get("stop_reason") == "max_tokens")

class MockProvider:
    """TEST ONLY. get_provider() refuses to build this unless APP_ENV=test."""
    name = "mock"
    def __init__(self, responder, truncated=False):
        self.responder = responder
        # Set when the reply under test is meant to be one the provider cut off at its limit.
        self.truncated = truncated
    def complete(self, system, user, *, json_mode=True, max_tokens=2000, temperature=0.2) -> AIResult:
        reply = self.responder(system, user)
        cut = self.truncated(system, user) if callable(self.truncated) else self.truncated
        return AIResult(reply, 10, 10, "mock", "mock", 1, truncated=bool(cut))
