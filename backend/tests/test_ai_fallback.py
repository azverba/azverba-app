"""The AI layer survives one provider being rate-limited or down.

The app ran on a single provider. Its free tier is rate-limited, so the second person to use the app
would have seen a grading failure for something another provider could have answered. These tests
hold the fallback to its promises: the next provider answers, the learner is told which one did, a
call that no provider could answer reaches the existing failure path instead of a made-up result,
and a bad key does not burn the providers behind it.
"""
import json

import pytest

from app.ai import service as ai
from app.ai.base import AIError, AIResult, AINotConfigured
from app.ai.chain import FallbackProvider
from app.ai.providers import MockProvider
from app.core.config import Settings, get_settings
from .conftest import db

WRITING_JSON = json.dumps({
    "errors": [{"type": "grammar", "original": "found 12 scratch", "corrected": "found 12 scratches",
                "rule_en": "plural", "explanation_ar": "الجمع", "category": "plural_noun", "severity": 1}],
    "scores": {"grammar": 70, "vocabulary": 75, "terminology": 80, "tone": 85, "clarity": 80, "structure": 78},
    "corrected_text": "We found 12 scratches in lot 7782.",
    "professional_text": "During incoming inspection we found 12 scratches in lot 7782. Please send an 8D report.",
    "explanations": [{"change": "scratch->scratches", "why_en": "plural", "why_ar": "جمع"}],
    "questions_for_author": [],
    "followup_exercise": {"scenario": "s", "task": "t", "required_vocabulary": ["scratch"], "rubric": ["r"]},
})

TEXT = "We found 12 scratch in lot 7782 during inspection."


class Refusing:
    """A provider that answers with an error instead of a reply."""

    def __init__(self, name, message="429 Too Many Requests", retryable=True):
        self.name, self.model = name, name + "-model"
        self.message, self.retryable, self.calls = message, retryable, 0

    def complete(self, system, user, *, json_mode=True, max_tokens=2000, temperature=0.2):
        self.calls += 1
        raise AIError(self.message, retryable=self.retryable)


class Answering:
    """A provider that answers with a fixed reply."""

    def __init__(self, name, text=WRITING_JSON):
        self.name, self.model, self.text, self.calls = name, name + "-model", text, 0

    def complete(self, system, user, *, json_mode=True, max_tokens=2000, temperature=0.2):
        self.calls += 1
        return AIResult(self.text, 10, 10, self.name, self.model, 1)


def evaluate(client, headers, client_id="fallback-1"):
    return client.post("/writing/evaluate", headers=headers,
                       json={"doc_type": "supplier_email", "mode": "editor", "text": TEXT,
                             "client_id": client_id})


def last_usage(uid):
    with db() as c:
        return c.execute("select provider, model, ok, feature from ai_usage where user_id=%s "
                         "order by created_at desc, ctid desc limit 1", (uid,)).fetchone()


def test_a_rate_limited_provider_moves_the_call_to_the_next_one(client, user):
    """The whole point: a 429 on the first provider is not a failed lesson for the learner."""
    uid, h = user
    first, second = Refusing("groq"), Answering("gemini")
    ai.set_test_provider(FallbackProvider([first, second]))
    r = evaluate(client, h)
    assert r.status_code == 200, r.text
    assert first.calls >= 1, "the first provider was tried"
    assert second.calls == 1, f"the second provider answered once, got {second.calls}"
    row = last_usage(uid)
    assert row["provider"] == "gemini" and row["ok"] is True, row
    assert row["model"] == "gemini-model", row
    # The feedback the learner keeps says which provider made it, not which one was configured first.
    with db() as c:
        saved = c.execute("select provider, model from writing_feedback where user_id=%s", (uid,)).fetchone()
    assert saved["provider"] == "gemini" and saved["model"] == "gemini-model", saved


def test_a_timeout_and_a_5xx_also_move_down_the_chain(client, user):
    uid, h = user
    chain = FallbackProvider([Refusing("groq", "timed out", retryable=True),
                              Refusing("gemini", "503 Service Unavailable", retryable=True),
                              Answering("openrouter")])
    ai.set_test_provider(chain)
    assert evaluate(client, h, "fallback-2").status_code == 200
    assert last_usage(uid)["provider"] == "openrouter"


def test_when_every_provider_fails_the_learner_gets_the_failure_path_and_no_invented_result(client, user):
    """No provider could answer, so nothing is stored and nothing is scored."""
    uid, h = user
    ai.set_test_provider(FallbackProvider([Refusing("groq"), Refusing("gemini", "503 Service Unavailable")]))
    r = evaluate(client, h, "fallback-3")
    assert r.status_code == 503, r.text
    assert client.get("/writing/submissions", headers=h).json() == [], "no feedback was made up"
    # Two providers were tried and neither answered, and the call itself was recorded: three rows,
    # so the money and request caps see every allowance the chain spent.
    with db() as c:
        rows = c.execute("select provider, ok from ai_usage where user_id=%s order by ctid", (uid,)).fetchall()
    assert [(r["provider"], r["ok"]) for r in rows] == [("groq", False), ("gemini", False), ("chain(groq,gemini)", False)], rows


def test_a_reply_that_cannot_be_read_moves_to_the_next_provider(client, user):
    """A provider that answers prose three times is a malformed answer, not a dead end."""
    uid, h = user
    first = Answering("groq", "Here is my feedback: your writing is clear and you should keep going.")
    second = Answering("gemini")
    ai.set_test_provider(FallbackProvider([first, second]))
    r = evaluate(client, h, "fallback-4")
    assert r.status_code == 200, r.text
    assert second.calls == 1, "the second provider was asked once the first could not be read"
    assert last_usage(uid)["provider"] == "gemini"


def test_a_refused_request_does_not_burn_the_providers_behind_it(client, user):
    """A bad key or a bad request is that provider's verdict; asking the next one spends its allowance."""
    uid, h = user
    first, second = Refusing("groq", "401 Unauthorized", retryable=False), Answering("gemini")
    ai.set_test_provider(FallbackProvider([first, second]))
    assert evaluate(client, h, "fallback-5").status_code == 503
    assert first.calls == 1 and second.calls == 0, "the chain stopped at the refused request"











def test_the_chain_is_built_from_settings_in_the_order_given():
    three = Settings(ai_providers="groq,gemini,openrouter", groq_api_key="g", gemini_api_key="m",
                     openrouter_api_key="o", ai_model="llama-3.3-70b-versatile")
    chain = ai.build_chain(three)
    assert isinstance(chain, FallbackProvider)
    assert chain.names() == ["groq", "gemini", "openrouter"], chain.names()

    # A provider with no key yet is skipped, not a broken chain: adding the key is a settings change.
    partial = ai.build_chain(Settings(ai_providers="groq,gemini", groq_api_key="g",
                                      ai_model="llama-3.3-70b-versatile"))
    assert not isinstance(partial, FallbackProvider) and partial.name == "groq"

    # The single-provider configuration the service ran on before the chain still builds one provider.
    legacy = Settings(ai_model="llama-3.3-70b-versatile", ai_api_key="k",
                      ai_base_url="https://api.groq.com/openai/v1")
    single = ai.build_chain(legacy)
    assert not isinstance(single, FallbackProvider) and single.name == "openai_compat"

    with pytest.raises(AINotConfigured):
        ai.build_chain(Settings(ai_providers="gemini,openrouter"))


def test_groq_takes_the_key_that_is_already_configured_for_it():
    """The live service sets AI_API_KEY for Groq; naming groq in the chain must use it, not a new key."""
    s = Settings(ai_providers="groq,gemini", ai_api_key="existing-groq-key",
                 ai_base_url="https://api.groq.com/openai/v1", gemini_api_key="gem",
                 ai_model="llama-3.3-70b-versatile")
    assert ai.build_chain(s).names() == ["groq", "gemini"]


def test_the_service_returns_the_configured_chain(monkeypatch):
    ai.set_test_provider(None)
    s = get_settings()
    monkeypatch.setattr(s, "ai_providers", "groq,gemini,openrouter")
    monkeypatch.setattr(s, "groq_api_key", "g")
    monkeypatch.setattr(s, "gemini_api_key", "m")
    monkeypatch.setattr(s, "openrouter_api_key", "o")
    monkeypatch.setattr(s, "ai_model", "llama-3.3-70b-versatile")
    prov = ai.get_provider()
    assert isinstance(prov, FallbackProvider) and prov.names() == ["groq", "gemini", "openrouter"]


def test_no_provider_key_is_read_from_the_repository():
    """Keys come from the environment only: the shipped settings hold no key at all."""
    s = Settings()
    assert s.ai_api_key == "" and s.groq_api_key == "" and s.gemini_api_key == "" and s.openrouter_api_key == ""


def test_an_answer_with_nothing_usable_in_it_moves_to_the_next_provider(client, user):
    """The interview's own rule: half a grade beats none, but nothing usable is not a grade at all."""
    uid, h = user
    empty = Answering("groq", json.dumps({"turns": []}))
    full = Answering("gemini", json.dumps({"turns": [{"qid": "iqc-1", "note": "ok"}]}))
    ai.set_test_provider(FallbackProvider([empty, full]))
    with db() as c:
        data, res = ai.run_json(c, uid, "test_usable", "sys", "user",
                                usable=lambda d: any(t.get("qid") == "iqc-1" for t in d.get("turns") or []))
    assert res.provider == "gemini", res.provider
    assert data["turns"][0]["qid"] == "iqc-1"
    assert last_usage(uid)["provider"] == "gemini"


def test_one_more_provider_never_asks_the_one_that_already_failed(client, user):
    """A provider that failed this call is not asked the same question again."""
    uid, h = user
    first = Answering("groq", json.dumps({"turns": []}))          # answers, but nothing usable
    second = Refusing("gemini")                                    # rate-limited
    third = Answering("openrouter", json.dumps({"turns": [{"qid": "iqc-1"}]}))
    ai.set_test_provider(FallbackProvider([first, second, third]))
    with db() as c:
        data, res = ai.run_json(c, uid, "test_next", "sys", "user",
                                usable=lambda d: any(t.get("qid") == "iqc-1" for t in d.get("turns") or []))
    assert res.provider == "openrouter", res.provider
    assert first.calls == 1, f"the provider that gave an unusable answer was asked {first.calls} times"
    assert second.calls == 1, f"the rate-limited provider was asked {second.calls} times"
    assert third.calls == 1


def test_every_failed_attempt_is_counted_in_the_usage_table(client, user):
    """The chain spends three allowances; the caps must see three attempts, not one."""
    uid, h = user
    ai.set_test_provider(FallbackProvider([Refusing("groq"), Refusing("gemini", "503 down"),
                                           Answering("openrouter")]))
    assert evaluate(client, h, "fallback-attempts").status_code == 200
    with db() as c:
        rows = c.execute("select provider, ok from ai_usage where user_id=%s order by ctid", (uid,)).fetchall()
    assert [(r["provider"], r["ok"]) for r in rows] == [("groq", False), ("gemini", False), ("openrouter", True)], rows


def test_a_call_that_runs_past_its_ceiling_stops_and_is_recorded(client, user, monkeypatch):
    """The per-provider timeout multiplied by the chain is not a call that can run forever."""
    uid, h = user
    s = get_settings()
    monkeypatch.setattr(s, "ai_call_timeout_seconds", 0)
    ai.set_test_provider(FallbackProvider([Answering("groq"), Answering("gemini")]))
    with db() as c:
        with pytest.raises(AIError) as e:
            ai.run_json(c, uid, "test_ceiling", "sys", "user")
    assert e.value.code == "timeout"
    with db() as c:
        row = c.execute("select ok, error from ai_usage where user_id=%s order by ctid desc limit 1", (uid,)).fetchone()
    assert row["ok"] is False and "ceiling" in (row["error"] or "")


def test_a_model_that_is_not_free_is_refused():
    """Nothing bills: a chain naming a paid model does not build at all."""
    with pytest.raises(AINotConfigured) as e:
        ai.build_chain(Settings(ai_providers="gemini", gemini_api_key="k", gemini_model="gemini-2.5-pro"))
    assert "free tier" in str(e.value)
    with pytest.raises(AINotConfigured):
        ai.build_chain(Settings(ai_providers="openrouter", openrouter_api_key="k",
                                openrouter_model="anthropic/claude-sonnet-4"))
    # The verified free ones build.
    assert ai.build_chain(Settings(ai_providers="gemini", gemini_api_key="k",
                                   gemini_model="gemini-2.5-flash")).name == "gemini"
    assert ai.build_chain(Settings(ai_providers="openrouter", openrouter_api_key="k",
                                   openrouter_model="z-ai/glm-5.3:free")).name == "openrouter"
    # And a deliberate opt-out is possible, and visible in the settings.
    paid = ai.build_chain(Settings(ai_providers="gemini", gemini_api_key="k",
                                   gemini_model="gemini-2.5-pro", ai_free_tier_only=False))
    assert paid.name == "gemini"


def test_groq_uses_the_configured_model_instead_of_swapping_in_its_own():
    """No silent substitution: what the settings say is what is sent."""
    s = Settings(ai_providers="groq", ai_api_key="k", ai_base_url="https://api.groq.com/openai/v1",
                 ai_model="llama-3.1-8b-instant", groq_model="")
    assert ai.build_chain(s).model == "llama-3.1-8b-instant"
    s2 = Settings(ai_providers="groq", ai_api_key="k", ai_base_url="https://api.groq.com/openai/v1",
                  ai_model="llama-3.1-8b-instant", groq_model="openai/gpt-oss-20b")
    assert ai.build_chain(s2).model == "openai/gpt-oss-20b"


def test_the_repair_does_not_restart_the_chain_from_the_provider_that_failed(client, user):
    """Prose from the first provider is repaired by the next one, not asked of the first again."""
    uid, h = user
    prose = Answering("groq", "Here is my feedback: your writing is clear and you keep going.")
    good = Answering("gemini", WRITING_JSON)
    ai.set_test_provider(FallbackProvider([prose, good]))
    assert evaluate(client, h, "fallback-repair").status_code == 200
    assert prose.calls == 3, f"the first provider got its three tries, not {prose.calls}"
    assert good.calls == 1, f"the repair went to the next provider once, got {good.calls}"


def test_the_legacy_single_provider_path_cannot_bypass_the_free_tier_rule():
    """One provider configured the old way is still subject to the no-billing rule."""
    with pytest.raises(AINotConfigured):
        ai.build_chain(Settings(ai_provider="anthropic", ai_api_key="k",
                                ai_model="claude-3-5-haiku-latest"))
    with pytest.raises(AINotConfigured):
        ai.build_chain(Settings(ai_api_key="k", ai_base_url="https://api.groq.com/openai/v1",
                                ai_model="llama-3.3-70b-versatile-free-ish"))
    # The model the live service actually uses on Groq passes, and it carries the timeout.
    prov = ai.build_chain(Settings(ai_api_key="k", ai_base_url="https://api.groq.com/openai/v1",
                                   ai_model="llama-3.3-70b-versatile"))
    assert prov.model == "llama-3.3-70b-versatile" and prov.timeout == get_settings().ai_provider_timeout_seconds


def test_the_ceiling_is_checked_inside_the_chain_too(client, user, monkeypatch):
    """The chain stops itself: a second provider is not called once the call is past its ceiling."""
    uid, h = user
    first, second = Refusing("groq"), Answering("gemini")
    chain = FallbackProvider([first, second])
    monkeypatch.setattr(get_settings(), "ai_call_timeout_seconds", 0)
    ai.set_test_provider(chain)
    with db() as c:
        with pytest.raises(AIError) as e:
            ai.run_json(c, uid, "test_ceiling_chain", "sys", "user")
    assert e.value.code == "timeout"
    assert first.calls == 0 and second.calls == 0, "no provider is called past the ceiling"
