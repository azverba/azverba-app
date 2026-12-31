"""End-to-end checks against the live API.

These are not unit tests. Each one makes a real request to the deployed backend, which
makes a real call to the AI provider, and asserts that a real answer came back. They exist
because a 500 ran for hours on 21 December while every unit test passed: the unit tests
mock the provider, so they cannot tell us the provider is down, the key is dead, or the
prompt stopped parsing.

Run them by hand:

    export E2E_EMAIL=...            # a dedicated test account, never the owner's
    export E2E_PASSWORD=...
    export E2E_SUPABASE_URL=...     # https://<project>.supabase.co
    export E2E_SUPABASE_ANON_KEY=...
    pytest backend/tests/e2e/test_production_ai.py -q

or set E2E_TOKEN to a ready JWT and skip the sign-in. E2E_BASE_URL defaults to production.

Design rules, so a green run means something:
- one real call per AI feature, not five: the free provider tier is 100 requests a day and
  this suite must not eat it;
- assertions are about the shape and the substance of the answer, never about exact wording;
- a skipped run is loud: if the credentials are missing the module skips with a reason, and
  the workflow that runs it fails on "no tests ran" so silence is never mistaken for health.
"""

import io
import os
import uuid
import wave

import pytest
import requests

# What each check costs, so the workflow can pick a cheap set for every pull request:
#   free  - no AI provider call at all
#   smoke - exactly one provider call, the interview grade: the feature that actually broke
#   live  - a provider call of its own

BASE_URL = os.environ.get("E2E_BASE_URL", "https://qenglish-api.onrender.com").rstrip("/")
TIMEOUT = float(os.environ.get("E2E_TIMEOUT", "120"))  # the free instance sleeps: first call is slow


def _sign_in() -> str:
    token = os.environ.get("E2E_TOKEN", "").strip()
    if token:
        return token
    email = os.environ.get("E2E_EMAIL", "").strip()
    password = os.environ.get("E2E_PASSWORD", "").strip()
    supabase = os.environ.get("E2E_SUPABASE_URL", "").strip().rstrip("/")
    anon = os.environ.get("E2E_SUPABASE_ANON_KEY", "").strip()
    missing = [n for n, v in (("E2E_EMAIL", email), ("E2E_PASSWORD", password),
                              ("E2E_SUPABASE_URL", supabase), ("E2E_SUPABASE_ANON_KEY", anon)) if not v]
    if missing:
        pytest.skip("no live credentials: set E2E_TOKEN or " + ", ".join(missing))
    r = requests.post(
        f"{supabase}/auth/v1/token?grant_type=password",
        headers={"apikey": anon, "Content-Type": "application/json"},
        json={"email": email, "password": password},
        timeout=TIMEOUT,
    )
    if r.status_code != 200:
        pytest.fail(f"could not sign in the test account: {r.status_code} {r.text[:200]}")
    return r.json()["access_token"]


@pytest.fixture(scope="session")
def token() -> str:
    return _sign_in()


class Api:
    """A tiny client that carries the token, so a raw-body call can reuse the session."""

    def __init__(self, token: str):
        self.token = token
        self.session = requests.Session()
        self.session.headers.update({"Authorization": f"Bearer {token}"})

    def __call__(self, method: str, path: str, json=None, **kw):
        kw.setdefault("timeout", TIMEOUT)
        headers = kw.pop("headers", {})
        headers.setdefault("Authorization", f"Bearer {self.token}")
        if json is not None:
            headers.setdefault("Content-Type", "application/json")
        return self.session.request(method, f"{BASE_URL}{path}", json=json, headers=headers, **kw)


@pytest.fixture(scope="session")
def api(token) -> Api:
    return Api(token)


@pytest.mark.free
def test_health(api):
    """The cheapest thing that says the service is up at all."""
    r = api("GET", "/health")
    assert r.status_code == 200, r.text[:300]
    body = r.json()
    assert body.get("status") == "ok", body


@pytest.mark.live
def test_writing_grading_returns_a_real_review(api):
    """Grading: the learner writes, the model answers with a corrected version and scores."""
    text = (
        "We found a supplier with a wrong label on the carton. I check 20 pcs and 3 pcs had "
        "the wrong model number. I stop the line and told the supplier to send new labels. "
        "They will send tomorrow and I will check again."
    )
    r = api("POST", "/writing/evaluate", json={"doc_type": "supplier_email", "mode": "editor", "text": text})
    assert r.status_code == 200, f"{r.status_code} {r.text[:300]}"
    body = r.json()
    feedback = body.get("feedback") or {}
    assert feedback, "no feedback stored: the model call or its parsing failed"
    assert feedback.get("corrected_text"), "no corrected text came back"
    assert feedback.get("scores"), "no scores came back"
    assert any(isinstance(v, (int, float)) for v in feedback["scores"].values()), feedback["scores"]
    # the corrected version must still be about the same thing: the numbers survive
    assert "20" in feedback["corrected_text"], "the rewrite lost the sample size"


@pytest.mark.live
def test_lesson_transfer_grading_returns_a_verdict(api):
    """The lesson's writing task, graded by the real provider, through the route the app posts to.

    This is the live twin of what the acceptance gate now does with a scripted grader: it is the only
    check on the path that proves the real model still answers this prompt with a payload the app
    accepts. It is deliberately not required for a deploy, so it is loud when red and it is never
    re-run until green.
    """
    r = api("GET", "/lessons")
    assert r.status_code == 200, f"{r.status_code} {r.text[:300]}"
    lessons = r.json()
    rows = lessons.get("lessons") if isinstance(lessons, dict) else lessons
    assert isinstance(rows, list) and rows, f"the lesson list came back empty: {str(lessons)[:300]}"

    lesson = None
    for row in rows[:40]:
        lid = row.get("id") if isinstance(row, dict) else None
        if not lid:
            continue
        detail = api("GET", f"/lessons/{lid}")
        if detail.status_code != 200:
            continue
        body = detail.json()
        if isinstance(body, dict) and ((body.get("body") or {}).get("transfer") or "").strip():
            lesson = body
            break
    assert lesson is not None, "no lesson in the first forty carries a writing task"

    sentence = ("I checked the slots of 480 housings and 12 were scratched. "
                "I stopped the line and moved the batch to the hold area.")
    r = api("POST", f"/lessons/{lesson['id']}/transfer", json={"text": sentence})
    assert r.status_code == 200, f"the writing check was not graded: {r.status_code} {r.text[:300]}"
    body = r.json()
    assert body.get("verdict") in ("meets", "partly", "needs_work"), f"no verdict: {str(body)[:300]}"
    correction = body.get("correction") or {}
    assert isinstance(correction.get("corrected"), str) and correction["corrected"].strip(), (
        f"the answer came back with no correction: {str(body)[:300]}")
    assert isinstance(body.get("right"), list), f"no list of what he did right: {str(body)[:300]}"
    assert isinstance(body.get("wrong"), list), f"no list of what to fix: {str(body)[:300]}"
    assert body.get("can_complete") is (body["verdict"] == "meets"), (
        "the lesson can be completed on a verdict that does not meet the task")


@pytest.mark.smoke
@pytest.mark.live
def test_interview_grading_returns_a_score(api):
    """Interview: one answered question is graded with a score and something to improve."""
    r = api("POST", "/interview/grade", json={
        "role": "iqc",
        "turns": [{
            "qid": "q1",
            "question": "Tell me about a time you stopped a shipment because of a quality problem.",
            "answer": (
                "Last month we received a lot of 500 brackets from a supplier and the plating "
                "thickness was under the drawing. I sampled twenty pieces, eight were out of "
                "tolerance. I put the lot on hold, informed the production manager, and asked the "
                "supplier for a 8D. They replaced the lot in five days and we added plating "
                "thickness to the incoming inspection plan."
            ),
        }],
    })
    assert r.status_code == 200, f"{r.status_code} {r.text[:300]}"
    body = r.json()
    # The grader deliberately does not score how good an answer is: the prompt tells the model to
    # grade the English only. What it must return is the answer, graded, with something to fix.
    assert body, "empty grading response"
    assert body.get("answers_graded") == 1, f"the answer was not graded: {str(body)[:300]}"
    turn = (body.get("turns") or [{}])[0]
    assert turn.get("graded") is True, f"the answer came back ungraded: {str(body)[:300]}"
    fixes = turn.get("fixes") or []
    assert fixes, f"no corrections came back: {str(body)[:300]}"
    assert fixes[0].get("original") and fixes[0].get("corrected"), fixes[0]


@pytest.mark.live
def test_conversation_reply_and_finish(api):
    """Conversation: the partner answers in character, and finishing gives feedback."""
    scenarios = api("GET", "/conversations/scenarios")
    assert scenarios.status_code == 200, scenarios.text[:200]
    items = scenarios.json()
    items = items if isinstance(items, list) else items.get("scenarios", [])
    assert items, "no conversation scenarios are configured"
    sid = items[0].get("id") or items[0].get("scenario_id")

    # The client id is the app's own idempotency key for starting a conversation, and the API requires
    # a UUID. A fixed readable string made this check fail with a 422 that said nothing about the app.
    started = api("POST", "/conversations", json={"scenario_id": sid, "client_id": str(uuid.uuid4())})
    assert started.status_code in (200, 201), f"{started.status_code} {started.text[:300]}"
    conv = started.json()
    # Starting a conversation answers with the conversation nested under its own key, next to the
    # scenario and the opening messages; the id is not at the top level.
    conv = conv.get("conversation") or conv
    cid = conv.get("id") or conv.get("conversation_id")
    assert cid, f"starting a conversation gave no id: {started.text[:300]}"

    # Every message carries the app's own client id: it is what makes a retried send land once.
    reply = api("POST", f"/conversations/{cid}/messages", json={
        "text": "Good morning. I would like to discuss the corrective action for the last lot.",
        "client_id": str(uuid.uuid4()),
    })
    assert reply.status_code == 200, f"{reply.status_code} {reply.text[:300]}"
    # The endpoint answers with the whole session, so the partner's line is the last assistant
    # message in it, not a "reply" field at the top level.
    body = reply.json()
    said = [m for m in (body.get("messages") or []) if (m.get("role") or "") == "assistant"]
    assert said, f"the partner said nothing: {reply.text[:300]}"
    assert (said[-1].get("content") or "").strip(), f"the partner's line was empty: {said[-1]}"

    finished = api("POST", f"/conversations/{cid}/finish")
    assert finished.status_code == 200, f"{finished.status_code} {finished.text[:300]}"
    assert finished.json(), "finishing the conversation returned nothing"


@pytest.mark.free
def test_assessment_starts_and_serves_a_question(api):
    """Assessment: starting one gives an item to answer, which is what the app's first screen needs."""
    started = api("POST", "/assessments", json={"kind": "diagnostic"})
    assert started.status_code in (200, 201), f"{started.status_code} {started.text[:300]}"
    aid = started.json().get("id") or started.json().get("assessment_id")
    assert aid, started.text[:300]

    nxt = api("GET", f"/assessments/{aid}/next")
    assert nxt.status_code == 200, f"{nxt.status_code} {nxt.text[:300]}"
    item = nxt.json().get("item") or nxt.json()
    assert item.get("id") or item.get("item_id"), f"no question to answer: {nxt.text[:300]}"


@pytest.mark.live
def test_speech_synthesis_returns_audio(api):
    """Speech out: the server voice is the one the learner is supposed to hear."""
    r = api("POST", "/speech/synthesize", json={"text": "Quality is everyone's responsibility.", "voice": "troy"})
    assert r.status_code == 200, f"{r.status_code} {r.text[:300]}"
    assert r.headers.get("content-type", "").startswith("audio/"), r.headers.get("content-type")
    assert len(r.content) > 2000, f"only {len(r.content)} bytes of audio"


def _one_second_of_silence() -> bytes:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(16000)
        w.writeframes(b"\x00\x00" * 16000)
    return buf.getvalue()


@pytest.mark.live
def test_speech_transcription_path_is_alive(api):
    """Speech in: silence is the cheapest real request. A 422 means it reached the provider and
    found no words, which is the healthy answer; a 5xx means the voice path is broken."""
    audio = _one_second_of_silence()
    r = api("POST", "/speech/transcribe", data=audio,
            headers={"Content-Type": "audio/wav"})
    assert r.status_code in (200, 422), f"{r.status_code} {r.text[:300]}"
    if r.status_code == 200:
        assert "text" in r.json()


@pytest.mark.free
def test_no_feature_answers_with_a_server_error(api):
    """The 500 that ran for hours would have failed here on its first run."""
    for path in ("/lessons", "/insights/recommendations", "/practice/catalog"):
        r = api("GET", path)
        assert r.status_code < 500, f"{path} returned {r.status_code}: {r.text[:200]}"
