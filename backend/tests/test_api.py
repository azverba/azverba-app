import json, uuid
import pytest
from .conftest import db, make_user
from app.ai import service as ai
from app.ai.providers import MockProvider
from app.ai.base import AIError

def mock(responder):
    ai.set_test_provider(MockProvider(responder))

def grade_ok(system, user):
    return json.dumps({"score": 0.8, "criteria": [{"name": "facts", "score": 0.8, "note": "ok"}],
                       "errors": [{"category": "article_omission", "original": "defect on cover", "corrected": "a defect on the cover", "severity": 2}]})

def key_for(item_id):
    with db() as c:
        return c.execute("select answer_key, cefr from assessment_items where id=%s", (item_id,)).fetchone()

def run_assessment(client, h, accuracy_max_b="B1"):
    order = ["A1", "A2", "B1", "B2", "C1", "C2"]
    aid = client.post("/assessments", json={"kind": "diagnostic"}, headers=h).json()["id"]
    n = 0
    while True:
        r = client.get(f"/assessments/{aid}/next", headers=h).json()
        if r["done"]:
            break
        it = r["item"]; assert "answer_key" not in it and "rubric" not in it     # no answer leakage
        if it["auto_graded"]:
            k = key_for(it["id"]); right = order.index(k["cefr"]) <= order.index(accuracy_max_b)
            choice = k["answer_key"]["correct"] if right else "z"
            resp = client.post(f"/assessments/{aid}/answers", json={"item_id": it["id"], "response": {"choice": choice}}, headers=h)
        else:
            resp = client.post(f"/assessments/{aid}/answers", json={"item_id": it["id"], "response": {"text": "Dear supplier, we found a defect."}}, headers=h)
        assert resp.status_code == 200, resp.text
        n += 1; assert n < 100
    return aid

def test_health_and_auth(client):
    assert client.get("/health").json()["status"] == "ok"
    assert client.get("/me/profile").status_code == 401
    assert client.get("/me/profile", headers={"Authorization": "Bearer junk"}).status_code == 401

def test_health_names_the_commit_that_is_serving(client, monkeypatch):
    """A live check has to be able to say which build it tested, so /health reports the commit."""
    from app.core.config import get_settings
    sha = "9f3c2b1d4e5a60718293a4b5c6d7e8f901234567"
    monkeypatch.setattr(get_settings(), "render_git_commit", sha)
    assert client.get("/health").json()["commit"] == sha
    monkeypatch.setattr(get_settings(), "render_git_commit", "  ")
    assert client.get("/health").json()["commit"] is None, "an empty commit is reported as unknown, not as blank"

def test_profile_defaults_and_update(client, user):
    uid, h = user
    p = client.get("/me/profile", headers=h).json()
    assert p["daily_target_minutes"] == 60 and p["explanation_mode"] == "mixed"
    p = client.put("/me/profile", json={"daily_target_minutes": 45, "ui_language": "ar", "theme": "dark"}, headers=h).json()
    assert p["daily_target_minutes"] == 45 and p["ui_language"] == "ar"
    assert client.put("/me/profile", json={"daily_target_minutes": 5}, headers=h).status_code == 422

def test_full_assessment_to_plan_to_today(client, user):
    uid, h = user
    mock(grade_ok)
    aid = run_assessment(client, h, "B1")
    rep = client.post(f"/assessments/{aid}/complete", headers=h).json()
    skills = {s["skill"]: s for s in rep["skills"]}
    assert {"grammar", "vocabulary", "quality_terminology", "reading", "business_communication", "writing"} <= set(skills)
    assert "listening" in rep["not_assessed"] and "speaking" in rep["not_assessed"]      # honest: no items => not assessed
    assert "Not an official CEFR" in rep["disclaimer"]
    order = ["A1", "A2", "B1", "B2", "C1", "C2"]
    assert order.index(skills["grammar"]["cefr"]) <= 3                                    # B1-capable learner is not rated C-level
    assert all(0 <= float(s["confidence"]) <= 1 and s["evidence"] for s in skills.values())
    # completed assessments are immutable
    assert client.post(f"/assessments/{aid}/answers", json={"item_id": str(uuid.uuid4()), "response": {}}, headers=h).status_code == 409
    plan = client.get("/plan/current", headers=h).json()
    assert plan["priority_ranking"] and len([m for m in plan["milestones"] if m["period"] == "month"]) == 6
    today = client.get("/today", headers=h).json()
    assert sum(a["planned_minutes"] for a in today["activities"]) == 60 and all(a["reason"] for a in today["activities"])
    act = today["activities"][0]
    assert client.patch(f"/activities/{act['id']}", json={"status": "skipped"}, headers=h).status_code == 422
    done = client.patch(f"/activities/{act['id']}", json={"status": "done", "add_seconds": 300}, headers=h).json()
    assert done["status"] == "done" and done["actual_seconds"] == 300
    assert client.get("/today", headers=h).json()["actual_minutes"] == 5.0
    hist = client.get("/assessments", headers=h).json()
    assert hist[0]["status"] == "completed" and hist[0]["skills"]

def test_stronger_learner_scores_higher(client, user, user2):
    mock(grade_ok)
    out = {}
    for name, (uid, h), lvl in (("low", user, "A2"), ("high", user2, "C2")):
        aid = run_assessment(client, h, lvl)
        out[name] = {s["skill"]: float(s["score"]) for s in client.post(f"/assessments/{aid}/complete", headers=h).json()["skills"]}
    assert out["high"]["grammar"] > out["low"]["grammar"] and out["high"]["quality_terminology"] > out["low"]["quality_terminology"]

def test_data_isolation(client, user, user2):
    (ua, ha), (ub, hb) = user, user2
    mock(grade_ok)
    aid = run_assessment(client, ha)
    assert client.get(f"/assessments/{aid}/report", headers=hb).status_code == 404
    assert client.get(f"/assessments/{aid}/next", headers=hb).status_code == 404
    assert client.get("/assessments", headers=hb).json() == []
    assert client.get("/plan/current", headers=hb).status_code == 404

def test_ai_failure_does_not_fake_or_lose(client, user):
    uid, h = user
    def boom(s, u): raise AIError("provider down")
    mock(boom)
    aid = client.post("/assessments", json={}, headers=h).json()["id"]
    with db() as c:
        w = c.execute("select id from assessment_items where code='w-b1-1'").fetchone()["id"]
    r = client.post(f"/assessments/{aid}/answers", json={"item_id": str(w), "response": {"text": "x"}}, headers=h)
    assert r.status_code == 503 and "not recorded" in r.json()["detail"]
    with db() as c:
        assert c.execute("select count(*) n from assessment_answers where assessment_id=%s", (aid,)).fetchone()["n"] == 0
        assert c.execute("select count(*) n from ai_usage where user_id=%s and ok=false", (uid,)).fetchone()["n"] == 1

def writing_ai(drop_number=False):
    def f(s, u):
        prof = "We found a scratch problem on lot 7782. Please send an 8D report." if drop_number else "During incoming inspection we found 12 scratches in lot 7782. Please send an 8D report."
        return json.dumps({"errors": [{"type": "grammar", "original": "found 12 scratch", "corrected": "found 12 scratches", "rule_en": "plural", "explanation_ar": "الجمع", "category": "plural_noun", "severity": 1}],
                           "scores": {"grammar": 70, "vocabulary": 75, "terminology": 80, "tone": 85, "clarity": 80, "structure": 78},
                           "corrected_text": "We found 12 scratches in lot 7782.", "professional_text": prof,
                           "explanations": [{"change": "scratch->scratches", "why_en": "plural", "why_ar": "جمع"}], "questions_for_author": [],
                           "followup_exercise": {"scenario": "s", "task": "t", "required_vocabulary": ["scratch"], "rubric": ["r"]}})
    return f

def test_writing_eval_saves_original_feedback_mistakes_and_usage(client, user):
    uid, h = user
    mock(writing_ai())
    text = "We found 12 scratch in lot 7782 during inspection."
    r = client.post("/writing/evaluate", json={"doc_type": "supplier_email", "mode": "editor", "text": text, "client_id": "w1"}, headers=h)
    assert r.status_code == 200, r.text
    j = r.json()
    assert j["submission"]["original_text"] == text and j["feedback"]["facts_preserved"] is True and j["facts_warning"] is None
    assert client.post("/writing/evaluate", json={"doc_type": "supplier_email", "text": text, "client_id": "w1"}, headers=h).json()["submission"]["id"] == j["submission"]["id"]  # idempotent
    with db() as c:
        assert c.execute("select count(*) n from mistakes where user_id=%s and category='plural_noun'", (uid,)).fetchone()["n"] == 1
    u = client.get("/ai/usage", headers=h).json()
    assert u["month"]["calls"] >= 1 and float(u["month"]["cost"]) > 0

def test_writing_flags_dropped_facts(client, user):
    uid, h = user
    mock(writing_ai(drop_number=True))
    r = client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "We found 12 scratch in lot 7782 during inspection."}, headers=h).json()
    assert r["feedback"]["facts_preserved"] is False and "12" in r["facts_warning"]["missing"]

def test_writing_validation_and_ai_down(client, user):
    uid, h = user
    assert client.post("/writing/evaluate", json={"doc_type": "poem", "text": "x" * 20}, headers=h).status_code == 422
    mock(lambda s, u: "not json at all")
    r = client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."}, headers=h)
    assert r.status_code == 503
    assert client.get("/writing/submissions", headers=h).json() == []

def test_budget_cap_blocks_ai(client, user):
    uid, h = user
    mock(writing_ai())
    with db() as c:
        c.execute("insert into ai_usage (user_id,feature,provider,model,est_cost_usd) values (%s,'x','p','m',5.5)", (uid,))
    try:
        r = client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "This is a long enough text."}, headers=h)
        assert r.status_code == 429 and "budget" in r.json()["detail"]
    finally:
        # The cap is metered for the whole project, so a deliberately huge row has to go again.
        with db() as c:
            c.execute("delete from ai_usage where user_id=%s and est_cost_usd >= 5", (uid,))

def test_srs_flow(client, user):
    uid, h = user
    assert client.post("/vocab/collections/quality/enroll", headers=h).json()["enrolled"] >= 20
    assert client.post("/vocab/collections/quality/enroll", headers=h).json()["enrolled"] == 0
    due = client.get("/vocab/due?limit=5", headers=h).json()
    assert len(due) == 5 and due[0]["arabic"]
    cid = due[0]["card_id"]
    r = client.post(f"/vocab/cards/{cid}/review", json={"quality": 5, "client_id": "r1"}, headers=h).json()
    assert r["interval_days"] == 1
    assert client.post(f"/vocab/cards/{cid}/review", json={"quality": 5, "client_id": "r1"}, headers=h).json()["duplicate"]
    assert cid not in [d["card_id"] for d in client.get("/vocab/due?limit=100", headers=h).json()]
    assert client.post(f"/vocab/cards/{cid}/review", json={"quality": 9}, headers=h).status_code == 422

def test_export_and_delete(client):
    uid, h = make_user()
    client.get("/me/profile", headers=h)
    mock(writing_ai())
    client.post("/writing/evaluate", json={"doc_type": "ncr", "text": "We found 12 scratch in lot 7782 here."}, headers=h)
    ex = client.get("/me/export", headers=h).json()
    assert len(ex["profiles"]) == 1 and len(ex["writing_submissions"]) == 1
    assert client.request("DELETE", "/me", json={"confirm": "no"}, headers=h).status_code == 422
    # Deleting now needs the password again; the test environment has no Supabase to check it
    # against, so the check is stood in for here and proven separately in test_account_delete.py.
    from app.routers import account as account_router
    original = account_router.password_is_right
    account_router.password_is_right = lambda email, password: password == "right"
    try:
        assert client.request("DELETE", "/me", json={"confirm": "DELETE MY ACCOUNT", "password": "right"},
                              headers=h).json()["deleted"]
    finally:
        account_router.password_is_right = original
    with db() as c:
        assert c.execute("select count(*) n from writing_submissions where user_id=%s", (uid,)).fetchone()["n"] == 0

def test_mock_provider_refused_outside_test(monkeypatch):
    from app.core import config
    monkeypatch.setenv("APP_ENV", "prod"); config.get_settings.cache_clear()
    try:
        with pytest.raises(RuntimeError): ai.set_test_provider(MockProvider(lambda s, u: ""))
    finally:
        monkeypatch.setenv("APP_ENV", "test"); config.get_settings.cache_clear()
