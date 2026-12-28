"""Which provider failures another provider may answer, decided where the call is made.

A rate limit, a timeout, a 5xx or a reply that arrives malformed mean "not now", so the chain moves
on. A 400 or a 401 is that provider's verdict on the request itself: asking the next provider the
same question would spend its allowance on a call that fails the same way.
"""
import httpx
import pytest

from app.ai import providers
from app.ai.base import AIError
from app.ai.providers import OpenAICompatProvider
from app.core.config import Settings


def test_a_rate_limit_is_retryable_and_a_bad_key_is_not(monkeypatch):
    """The classification the chain moves on, tested where it is decided: the provider call."""
    def failing(status, text="nope"):
        def post(*a, **k):
            req = httpx.Request("POST", "http://provider.test/chat/completions")
            resp = httpx.Response(status, request=req, text=text)
            raise httpx.HTTPStatusError(f"{status}", request=req, response=resp)
        return post

    prov = OpenAICompatProvider(Settings(ai_model="m", ai_api_key="k", ai_base_url="http://provider.test"))
    for status in (429, 500, 503):
        monkeypatch.setattr(providers.httpx, "post", failing(status))
        with pytest.raises(AIError) as e:
            prov.complete("s", "u")
        assert e.value.retryable is True, f"a {status} should let another provider answer"
    for status in (400, 401, 403):
        monkeypatch.setattr(providers.httpx, "post", failing(status))
        with pytest.raises(AIError) as e:
            prov.complete("s", "u")
        assert e.value.retryable is False, f"a {status} is this provider's verdict on the request"


def test_a_timeout_is_retryable(monkeypatch):
    def boom(*a, **k):
        raise httpx.ConnectTimeout("timed out")
    monkeypatch.setattr(providers.httpx, "post", boom)
    prov = OpenAICompatProvider(Settings(ai_model="m", ai_api_key="k", ai_base_url="http://provider.test"))
    with pytest.raises(AIError) as e:
        prov.complete("s", "u")
    assert e.value.retryable is True


def test_an_empty_reply_is_malformed_and_retryable(monkeypatch):
    def empty(*a, **k):
        req = httpx.Request("POST", "http://provider.test/chat/completions")
        return httpx.Response(200, request=req,
                              json={"choices": [{"message": {"content": "  "}}]})
    monkeypatch.setattr(providers.httpx, "post", empty)
    prov = OpenAICompatProvider(Settings(ai_model="m", ai_api_key="k", ai_base_url="http://provider.test"))
    with pytest.raises(AIError) as e:
        prov.complete("s", "u")
    assert e.value.retryable is True


@pytest.mark.parametrize("body", [
    "not an object",
    [],
    {"choices": "nope"},
    {"choices": []},
    {"choices": ["not an object"]},
    {"choices": [{}]},
    {"choices": [{"message": "not an object"}]},
    {"choices": [{"message": {}}]},
    {"choices": [{"message": {"content": 42}}]},
    {"choices": [{"message": {"content": "   "}}]},
])
def test_a_malformed_body_is_a_retryable_error_not_a_crash(monkeypatch, body):
    """Every shape is checked before it is used: a TypeError here is a 500 for a second provider's job."""
    def reply(*a, **k):
        req = httpx.Request("POST", "http://provider.test/chat/completions")
        return httpx.Response(200, request=req, json=body)
    monkeypatch.setattr(providers.httpx, "post", reply)
    prov = OpenAICompatProvider(Settings(ai_model="m", ai_api_key="k", ai_base_url="http://provider.test"))
    with pytest.raises(AIError) as e:
        prov.complete("s", "u")
    assert e.value.retryable is True, body


def test_an_empty_anthropic_reply_is_malformed_too(monkeypatch):
    from app.ai.providers import AnthropicProvider
    def reply(*a, **k):
        req = httpx.Request("POST", "https://api.anthropic.com/v1/messages")
        return httpx.Response(200, request=req, json={"content": [{"text": ""}]})
    monkeypatch.setattr(providers.httpx, "post", reply)
    prov = AnthropicProvider(Settings(ai_api_key="k", ai_model="claude-3-5-haiku-latest"))
    with pytest.raises(AIError) as e:
        prov.complete("s", "u")
    assert e.value.retryable is True


def test_the_provider_timeout_comes_from_the_settings(monkeypatch):
    seen = {}
    def reply(*a, **k):
        seen["timeout"] = k.get("timeout")
        req = httpx.Request("POST", "http://provider.test/chat/completions")
        return httpx.Response(200, request=req,
                              json={"choices": [{"message": {"content": "{}"}}]})
    monkeypatch.setattr(providers.httpx, "post", reply)
    prov = OpenAICompatProvider(Settings(ai_model="m", ai_api_key="k", ai_base_url="http://provider.test"))
    prov.timeout = 7
    prov.complete("s", "u")
    assert seen["timeout"] == 7


def test_a_non_json_anthropic_body_is_retryable(monkeypatch):
    from app.ai.providers import AnthropicProvider
    def reply(*a, **k):
        req = httpx.Request("POST", "https://api.anthropic.com/v1/messages")
        return httpx.Response(200, request=req, text="<html>gateway</html>")
    monkeypatch.setattr(providers.httpx, "post", reply)
    prov = AnthropicProvider(Settings(ai_api_key="k", ai_model="claude-3-5-haiku-latest"))
    with pytest.raises(AIError) as e:
        prov.complete("s", "u")
    assert e.value.retryable is True


@pytest.mark.parametrize("usage", ["not an object", [], {"prompt_tokens": "many"}, {"completion_tokens": None}])
def test_a_malformed_usage_block_does_not_crash(monkeypatch, usage):
    def reply(*a, **k):
        req = httpx.Request("POST", "http://provider.test/chat/completions")
        return httpx.Response(200, request=req,
                              json={"choices": [{"message": {"content": "{}"}}], "usage": usage})
    monkeypatch.setattr(providers.httpx, "post", reply)
    prov = OpenAICompatProvider(Settings(ai_model="m", ai_api_key="k", ai_base_url="http://provider.test"))
    res = prov.complete("s", "u")
    assert res.text == "{}" and res.input_tokens >= 0 and res.output_tokens >= 0
