"""The order the app tries AI providers in, and the rule for moving down it.

One provider is a single point of failure. Groq's free tier is the first choice and it is
rate-limited: the moment a second person used the app, a 429 came back and the learner saw a
grading failure for something that another provider could have answered. This holds the list and
walks it.

The move is only for answers that mean "not now": a rate limit, a timeout, a 5xx, or a reply that
arrived malformed. A 400 or a 401 is that provider's verdict on the request itself, so asking the
next one the same question would spend its allowance on a call that is going to fail the same way.
"""
import logging
import time

from .base import AIError, AINotConfigured, AIResult

log = logging.getLogger("azverba.ai")


class FallbackProvider:
    """An ordered list of providers, tried one after another until one answers."""

    name = "chain"

    def __init__(self, providers: list, on_failure=None):
        self.providers = [p for p in providers if p is not None]
        # Called with (provider name, model, error) for every attempt that did not answer, so a
        # failed provider still shows up in the usage table and against the money and request caps.
        self.on_failure = on_failure
        # Absolute time after which no further provider is called for this request.
        self.deadline = None
        self.name = "chain(" + ",".join(getattr(p, "name", "?") for p in self.providers) + ")"

    def names(self) -> list:
        return [getattr(p, "name", "?") for p in self.providers]

    def without(self, name: str) -> "FallbackProvider":
        """The same chain with one provider taken out, for a second attempt at the same question."""
        return FallbackProvider([p for p in self.providers if getattr(p, "name", "?") != name],
                                on_failure=self.on_failure)

    def complete(self, system, user, *, json_mode=True, max_tokens=2000, temperature=0.2) -> AIResult:
        if not self.providers:
            raise AINotConfigured("No AI provider is configured")
        tried, last = [], None
        for p in self.providers:
            if self.deadline is not None and time.monotonic() > self.deadline:
                raise AIError("The AI call ran past its time ceiling.", code="timeout",
                              retryable=False)
            try:
                res = p.complete(system, user, json_mode=json_mode, max_tokens=max_tokens,
                                 temperature=temperature)
            except AIError as e:
                last = e
                tried.append(getattr(p, "name", "?"))
                if not getattr(e, "retryable", False):
                    log.warning("ai: %s refused the call (%s); not asking another provider",
                                tried[-1], e.code)
                    raise
                log.warning("ai: %s could not answer (%s: %s); trying the next provider",
                            tried[-1], e.code, str(e)[:200])
                if self.on_failure is not None:
                    self.on_failure(tried[-1], getattr(p, "model", ""), e)
                continue
            if tried:
                # Which one answered is the thing to know when a provider starts failing silently.
                log.info("ai: %s answered after %s failed", getattr(p, "name", "?"), ", ".join(tried))
            return res
        raise last
