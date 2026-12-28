"""The AI cost cap: real prices per model and token type, metered per project and per learner,
and a cap that refuses the call instead of only recording the spend."""
import json
import pytest

from .conftest import db, make_user
from app.ai import service as ai
from app.ai.base import AIResult
from app.ai.pricing import prices_for
from app.ai.providers import MockProvider
from app.core.config import get_settings


def mock(responder):
    ai.set_test_provider(MockProvider(responder))


def writing_ok(system, user):
    return json.dumps({
        "errors": [],
        "scores": {"grammar": 80, "vocabulary": 80, "terminology": 80, "tone": 80, "clarity": 80, "structure": 80},
        "corrected_text": "We found 12 scratches in lot 7782.",
        "professional_text": "We found 12 scratches in lot 7782. Please send an 8D report.",
        "explanations": [], "questions_for_author": [],
        "followup_exercise": {"scenario": "s", "task": "t", "required_vocabulary": [], "rubric": []},
    })


def result(model="llama-3.3-70b-versatile", tin=1_000_000, tout=1_000_000):
    return AIResult("{}", tin, tout, "openai_compat", model, 1)


def prices_from_table(monkeypatch):
    s = get_settings()
    monkeypatch.setattr(s, "ai_price_in_per_mtok", 0.0)
    monkeypatch.setattr(s, "ai_price_out_per_mtok", 0.0)


def test_prices_are_real_per_model_and_token_type(monkeypatch):
    prices_from_table(monkeypatch)
    # A million input and a million output tokens on the model the app actually uses.
    assert ai.estimate_cost(result()) == pytest.approx(0.59 + 0.79, rel=1e-6)
    # The same tokens on a cheaper model cost less; a non-token service costs nothing per token.
    assert ai.estimate_cost(result("llama-3.1-8b-instant")) == pytest.approx(0.05 + 0.08, rel=1e-6)
    assert ai.estimate_cost(result("whisper-large-v3")) == 0.0
    # A dated name still matches its family, and an unknown model is not silently priced as free
    # when the operator sets a price.
    assert prices_for("llama-3.3-70b-versatile-0125") == (0.59, 0.79)
    assert prices_for("some-new-model", 1.5, 2.5) == (1.5, 2.5)


def test_usage_is_metered_per_learner_and_for_the_project(client, user):
    uid, h = user
    mock(writing_ok)
    assert client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."},
                       headers=h).status_code == 200
    with db() as c:
        mine = ai.spend(c, uid)
        project = ai.spend(c, None)
        assert mine > 0, "the learner's call must be metered"
        assert project >= mine, "the project total must include the learner's call"


def test_the_project_cap_refuses_the_call(client, user, monkeypatch):
    uid, h = user
    calls = []
    mock(lambda s, u: (calls.append(1), writing_ok(s, u))[1])
    monkeypatch.setattr(get_settings(), "ai_monthly_budget_usd", 0.000001)
    r = client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."}, headers=h)
    assert r.status_code == 429, r.text
    assert "budget" in r.json()["detail"].lower()
    assert calls == [], "a refused call must never reach the provider"


def test_the_learner_cap_refuses_that_learner_only(client, user, user2, monkeypatch):
    uid, h = user
    uid2, h2 = user2
    mock(writing_ok)
    s = get_settings()
    monkeypatch.setattr(s, "ai_monthly_budget_usd", 1000.0)
    monkeypatch.setattr(s, "ai_user_monthly_budget_usd", 0.000001)
    with db() as c:
        c.execute("insert into ai_usage (user_id,feature,provider,model,est_cost_usd) values (%s,'x','p','m',0.5)", (uid,))
    try:
        r = client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."}, headers=h)
        assert r.status_code == 429 and "budget" in r.json()["detail"].lower()
        # Another learner is untouched by his cap.
        assert client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."},
                           headers=h2).status_code == 200
    finally:
        with db() as c:
            c.execute("delete from ai_usage where user_id=%s and est_cost_usd = 0.5", (uid,))


def test_the_daily_request_cap_refuses_the_second_call(client, user, monkeypatch):
    uid, h = user
    mock(writing_ok)
    s = get_settings()
    monkeypatch.setattr(s, "ai_monthly_budget_usd", 1000.0)
    monkeypatch.setattr(s, "ai_user_monthly_budget_usd", 1000.0)
    monkeypatch.setattr(s, "ai_daily_requests", 0)          # project cap out of the way
    monkeypatch.setattr(s, "ai_user_daily_requests", 1)
    first = client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."}, headers=h)
    assert first.status_code == 200, first.text
    second = client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is another long enough text."}, headers=h)
    assert second.status_code == 429, second.text
    assert "request budget" in second.json()["detail"].lower()


def test_the_usage_endpoint_reports_both_levels(client, user):
    uid, h = user
    mock(writing_ok)
    client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."}, headers=h)
    u = client.get("/ai/usage", headers=h).json()
    assert u["month"]["calls"] >= 1
    assert float(u["month"]["cost"]) > 0
    assert u["caps"]["project_month_usd"] > 0 and u["caps"]["user_month_usd"] > 0
    assert u["caps"]["project_day_requests"] > 0 and u["caps"]["user_day_requests"] > 0


def test_a_metered_ai_call_needs_only_one_pooled_connection(client, user, monkeypatch):
    """The budget guard read the project totals over a second connection from the same pool, so every
    AI call held two of the pool's ten and five concurrent calls could stall on checkout. A pool of
    one connection is the smallest honest proof that the request now needs only the one it holds."""
    from psycopg_pool import ConnectionPool
    from psycopg.rows import dict_row
    from app.db import pool as poolmod
    uid, h = user
    mock(writing_ok)
    poolmod.reset_pool()
    one = ConnectionPool(get_settings().database_url, min_size=1, max_size=1, timeout=5,
                         kwargs={"row_factory": dict_row}, open=True)
    monkeypatch.setattr(poolmod, "_pool", one)
    try:
        r = client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."}, headers=h)
        assert r.status_code == 200, r.text
    finally:
        one.close()
        poolmod.reset_pool()


class _FakeReply:
    def __init__(self, body):
        self._body = body
    def raise_for_status(self):
        return None
    def json(self):
        return self._body


def _fake_provider(monkeypatch, body):
    import httpx
    from app.ai.providers import OpenAICompatProvider
    s = get_settings()
    monkeypatch.setattr(s, "ai_api_key", "test-key")
    monkeypatch.setattr(httpx, "post", lambda *a, **k: _FakeReply(body))
    return OpenAICompatProvider(s)


def test_a_reply_without_usage_is_counted_from_the_text_and_flagged(monkeypatch):
    """A provider that omits `usage` used to meter as zero tokens, so the call cost nothing in the
    table and the money cap could never see it. The counts are estimated, and the row says so."""
    from app.ai.providers import estimate_tokens
    prompt = "a system prompt\n" + "a learner answer " * 40
    reply = '{"turns": []}'
    r = _fake_provider(monkeypatch, {"choices": [{"message": {"content": reply}}]}).complete(
        "a system prompt", "a learner answer " * 40, max_tokens=10)
    assert r.input_tokens == estimate_tokens(prompt) > 0
    assert r.output_tokens == estimate_tokens(reply) > 0
    assert r.estimated is True


def test_a_reported_usage_is_kept_exactly_and_not_flagged(monkeypatch):
    r = _fake_provider(monkeypatch, {"choices": [{"message": {"content": "{}"}}],
                                     "usage": {"prompt_tokens": 1234, "completion_tokens": 56}}).complete(
        "sys", "user", max_tokens=10)
    assert (r.input_tokens, r.output_tokens) == (1234, 56)
    assert r.estimated is False


def test_a_reply_with_no_message_is_an_error_not_a_crash(monkeypatch):
    from app.ai.base import AIError
    with pytest.raises(AIError):
        _fake_provider(monkeypatch, {"choices": []}).complete("sys", "user", max_tokens=10)


def test_the_usage_endpoint_shows_which_rows_were_estimated(client, user):
    uid, h = user
    with db() as c:
        c.execute("insert into ai_usage (user_id,feature,provider,model,input_tokens,output_tokens,"
                  "est_cost_usd,usage_estimated) values (%s,'x','p','m',100,50,0.0001,true)", (uid,))
    u = client.get("/ai/usage", headers=h).json()
    assert u["month"]["estimated_calls"] >= 1
    assert float(u["month"]["cost"]) > 0, "an estimated call is still money and still metered"
