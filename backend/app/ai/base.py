from dataclasses import dataclass
from typing import Protocol

@dataclass
class AIResult:
    text: str
    input_tokens: int
    output_tokens: int
    provider: str
    model: str
    latency_ms: int
    # True when the provider did not report usage and the tokens were counted from the text.
    # The usage row keeps the flag so an estimate is never mistaken for a measured number.
    estimated: bool = False
    # True when the provider stopped at the output limit: the reply is cut off, not finished.
    # It is the one failure another try with the same budget can never fix, so it is carried out
    # of the provider rather than guessed from the text.
    truncated: bool = False

class AIError(Exception):
    """A call that did not produce an answer.

    `code` is the reason in a form a client can act on, and `retry_after_seconds` is how long until
    trying again could work. The app turns the code into its own words; the message here is for the
    logs and for a client that does not know the code yet, and it is never the learner's copy.

    `retryable` says whether another provider could answer the same call: a rate limit, a timeout,
    a 5xx, or a reply that came back malformed. A 400 or a 401 is that provider's verdict on the
    request itself, so moving down the chain would spend another provider's allowance on a call
    that is going to fail the same way.
    """
    code: str = "ai_failed"
    retryable: bool = False

    def __init__(self, message: str = "", *, code: str | None = None,
                 retry_after_seconds: int | None = None, retryable: bool | None = None,
                 truncated: bool = False):
        super().__init__(message)
        if code:
            self.code = code
        if retryable is not None:
            self.retryable = retryable
        self.retry_after_seconds = retry_after_seconds
        # The reply was cut off at the output limit. A caller that can afford a bigger allowance
        # retries with one; a caller that cannot must say the reply was cut, not that it was junk.
        self.truncated = truncated

class AINotConfigured(AIError):
    code = "not_configured"

class AIBudgetReached(AIError):
    """A metered cap (project or learner, money or requests) refused the call."""
    code = "budget"

class AIProviderRefused(AIError):
    """The provider answered with an error instead of a reply: a 400 on its JSON mode, a 5xx, a timeout.

    Different from an unreadable reply: there was no reply at all, so nothing can be salvaged from it.
    """
    code = "provider"

class AIUnreadable(AIError):
    """The provider answered, but nothing in the replies could be read as an answer."""
    code = "unreadable"

class AITruncated(AIUnreadable):
    """The provider answered, but the reply was cut off at the output limit before it could be read.

    Not the provider's refusal and not a garbled answer: the model was still writing when the
    allowance ran out. The app needs the two apart, because a refusal is the service's problem and
    a cut reply is the size of the budget we sent, and only one of them is worth a second, longer try.
    """
    code = "truncated"

class Provider(Protocol):
    name: str
    def complete(self, system: str, user: str, *, json_mode: bool = True, max_tokens: int = 2000,
                 temperature: float = 0.2) -> AIResult: ...
