"""One interview is one AI request: the whole session is graded in a single batched call.

The batch is also the fragile part. A reply that runs past the output limit arrives cut in half, and
one bad reply used to mean the learner got no grade at all for a fifteen-minute interview. These
tests pin the three things that make the batch safe: the prompt is fitted to one reply, a cut reply
still returns the answers it finished, and a request that graded nothing is not charged to the
learner.
"""
import json

import pytest

from .conftest import db
from app.ai import service as ai
from app.ai.base import AIError
from app.ai.providers import MockProvider
from app.core.config import get_settings
from app.routers import interview as interview_router


def mock(responder):
    ai.set_test_provider(MockProvider(responder))


def session(n=6, answer="I checked lot {i} and held it."):
    return [{"qid": f"iqc-{i}", "question": f"Question {i}?", "answer": answer.format(i=i)}
            for i in range(1, n + 1)]


def grade_reply(system, user):
    qids = [line.split(":", 1)[1].strip() for line in user.splitlines() if line.startswith("qid:")]
    return json.dumps({
        "turns": [{"qid": q, "fixes": [{"original": "I checked lot", "corrected": "I inspected lot",
                                        "why": "inspection is the word in the record"}], "note": "clear"} for q in qids],
        "summary": "Your answers are clear; use the inspection vocabulary.",
    })


def test_a_whole_interview_is_one_ai_request(client, user):
    uid, h = user
    mock(grade_reply)
    with db() as c:
        before = c.execute("select count(*) n from ai_usage where user_id=%s", (uid,)).fetchone()["n"]
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(6)}, headers=h)
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["answers_graded"] == 6
    assert all(t["fixes"] for t in body["turns"])
    assert body["summary"]
    assert body["partial"] is False
    with db() as c:
        after = c.execute("select count(*) n from ai_usage where user_id=%s", (uid,)).fetchone()["n"]
        rows = c.execute("select feature, count(*) n from ai_usage where user_id=%s group by 1", (uid,)).fetchall()
    assert after - before == 1, f"a six-answer session must cost one request, cost {after - before}"
    assert rows == [{"feature": "interview_grade", "n": 1}]


def test_the_grade_never_invents_an_answer_it_was_not_given(client, user):
    uid, h = user
    mock(lambda s, u: json.dumps({
        "turns": [{"qid": "iqc-1", "fixes": [{"original": "I checked", "corrected": "I inspected", "why": "w"}], "note": ""},
                  {"qid": "not-asked", "fixes": [{"original": "a", "corrected": "b", "why": "w"}], "note": ""},
                  {"qid": "iqc-2", "fixes": [{"original": "same", "corrected": "same", "why": "no change"}], "note": "ok"}],
        "summary": "s"}))
    body = client.post("/interview/grade", json={"role": "sqe", "turns": session(2)}, headers=h).json()
    assert [t["qid"] for t in body["turns"]] == ["iqc-1", "iqc-2"]
    assert body["turns"][1]["fixes"] == [], "a fix that changes nothing is not a fix"
    assert all(t["graded"] for t in body["turns"])


def test_a_grade_that_cannot_run_says_so_plainly(client, user):
    uid, h = user
    mock(lambda s, u: "not json at all")
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
    assert r.status_code == 503
    body = r.json()
    assert body["code"] == "unreadable", body
    assert "could not be read" in body["detail"].lower()
    assert "unavailable" not in body["detail"].lower(), "the learner is told what happened, not that a feature is off"
    mock(grade_reply)
    with db() as c:
        c.execute("insert into ai_usage (user_id,feature,provider,model,est_cost_usd) values (%s,'x','p','m',9.0)", (uid,))
    try:
        r = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
        assert r.status_code == 429
        assert r.json()["code"] == "budget_month"
        assert r.json()["retry_after_seconds"] > 0
    finally:
        with db() as c:
            c.execute("delete from ai_usage where user_id=%s and est_cost_usd >= 9", (uid,))


def test_an_empty_session_is_refused_before_any_ai(client, user):
    uid, h = user
    mock(grade_reply)
    assert client.post("/interview/grade", json={"role": "iqc", "turns": []}, headers=h).status_code == 422
    with db() as c:
        assert c.execute("select count(*) n from ai_usage where user_id=%s", (uid,)).fetchone()["n"] == 0


def test_a_reply_cut_off_halfway_still_grades_the_answers_it_finished(client, user):
    """The failure the batch was really exposed to: twenty answers, a reply that stops mid-object."""
    uid, h = user
    full = grade_reply("", "qid: iqc-1\nqid: iqc-2\nqid: iqc-3\nqid: iqc-4\n")
    mock(lambda s, u: full[:full.index('"qid": "iqc-4"') + len('"qid": "iqc-4", "fixes": [{"original": "I che')])
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(4)}, headers=h)
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["partial"] is True
    assert body["answers_graded"] == 3, "the three answers that arrived whole are graded"
    assert [t["qid"] for t in body["turns"]] == ["iqc-1", "iqc-2", "iqc-3", "iqc-4"]
    assert [t["graded"] for t in body["turns"]] == [True, True, True, False]
    assert body["turns"][3]["fixes"] == [] and body["turns"][3]["note"] == ""


def test_an_answer_the_model_skipped_is_marked_not_graded(client, user):
    uid, h = user
    mock(lambda s, u: json.dumps({
        "turns": [{"qid": "iqc-1", "fixes": [{"original": "I checked", "corrected": "I inspected", "why": "w"}],
                   "note": "clear"}],
        "summary": "Only the first answer came back."}))
    body = client.post("/interview/grade", json={"role": "iqc", "turns": session(3)}, headers=h).json()
    assert body["answers_graded"] == 1 and body["answers_requested"] == 3
    assert [t["graded"] for t in body["turns"]] == [True, False, False]
    assert body["summary"] == "Only the first answer came back."


def test_long_answers_are_shortened_to_fit_one_reply(client, user):
    """Twenty answers of four thousand characters is four times the prompt a single reply can carry."""
    uid, h = user
    seen = {}

    def capture(system, user):
        seen["prompt"] = user
        return grade_reply(system, user)

    mock(capture)
    long_answer = ("We inspected the lot and held it pending the supplier report " * 60)[:3900]
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(20, long_answer)}, headers=h)
    assert r.status_code == 200, r.text
    assert r.json()["trimmed"] is True
    assert len(seen["prompt"]) <= interview_router.PROMPT_CHARS + 20 * 600 + 400, \
        "the prompt is fitted to one reply, not four"
    assert "…" in seen["prompt"], "a shortened answer is marked so it is never read as the whole answer"
    assert r.json()["answers_graded"] == 20


def test_the_reply_budget_grows_with_the_session_and_stays_bounded():
    assert interview_router.max_tokens_for(1) < interview_router.max_tokens_for(6) < interview_router.max_tokens_for(20)
    assert interview_router.max_tokens_for(20) <= interview_router.MAX_OUTPUT_TOKENS
    assert interview_router.max_tokens_for(20) > 2500, "the old flat 2500 is what truncated twenty answers"


def test_a_request_that_graded_nothing_does_not_use_up_the_learners_allowance(client, user, monkeypatch):
    uid, h = user
    s = get_settings()
    monkeypatch.setattr(s, "ai_monthly_budget_usd", 1000.0)
    monkeypatch.setattr(s, "ai_user_monthly_budget_usd", 1000.0)
    monkeypatch.setattr(s, "ai_daily_requests", 0)
    monkeypatch.setattr(s, "ai_user_daily_requests", 1)
    mock(lambda s, u: "the model wrote prose instead of JSON")
    first = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
    assert first.status_code == 503, first.text
    mock(grade_reply)
    second = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
    assert second.status_code == 200, "the empty request must not have spent the one allowed request"
    assert second.json()["answers_graded"] == 2
    with db() as c:
        rows = c.execute("select ok, error from ai_usage where user_id=%s order by created_at", (uid,)).fetchall()
    assert [r["ok"] for r in rows] == [False, True], "the failed request is still recorded, as a failure"


def test_a_provider_that_cannot_make_json_is_asked_once_more(client, user):
    """Groq's JSON mode sometimes answers 400 "Failed to generate JSON". That is the model hiccuping,
    not a broken feature: one more try, and the learner gets their grade instead of "unavailable".

    This is the live failure of 23 December: the nightly check saw a 503 and reported interview
    grading as broken while the prompt and the app were both fine."""
    uid, h = user
    calls = {"n": 0}

    def flaky(system, prompt):
        calls["n"] += 1
        if calls["n"] == 1:
            raise AIError("AI request failed: Client error '400 Bad Request' :: "
                          '{"error":{"message":"Failed to generate JSON. Please adjust your prompt."}}')
        return grade_reply(system, prompt)

    mock(flaky)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
    assert r.status_code == 200, r.text
    assert calls["n"] == 2, "the second try is the whole fix"
    assert r.json()["answers_graded"] == 2
    with db() as c:
        rows = c.execute("select ok from ai_usage where user_id=%s", (uid,)).fetchall()
    assert [row["ok"] for row in rows] == [True], "one successful call, recorded once"


def test_a_provider_that_keeps_failing_is_still_reported(client, user):
    """A retry must not paper over a real outage: two failures in a row and the learner hears it."""
    uid, h = user
    calls = {"n": 0}

    def always(system, prompt):
        calls["n"] += 1
        raise AIError("AI request failed: Client error '400 Bad Request' :: Failed to generate JSON")

    mock(always)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
    assert r.status_code == 503, r.text
    assert calls["n"] == 3, "two retries, never an endless loop"
    with db() as c:
        rows = c.execute("select ok from ai_usage where user_id=%s", (uid,)).fetchall()
    assert [row["ok"] for row in rows] == [False]


class _FlakyJson:
    """A provider that refuses to make JSON a given number of times, then answers."""

    name = "flaky"

    def __init__(self, failures, answer):
        self.failures = failures
        self.answer = answer
        self.json_modes = []

    def complete(self, system, user, *, json_mode=True, max_tokens=2000, temperature=0.2):
        from app.ai.base import AIResult
        self.json_modes.append(json_mode)
        if len(self.json_modes) <= self.failures:
            raise AIError("AI request failed: Client error '400 Bad Request' :: "
                          '{"error":{"message":"Failed to validate JSON. Please adjust your prompt."}}')
        return AIResult(self.answer, 10, 10, "flaky", "flaky", 1)


def test_the_last_try_stops_asking_for_json_mode(client, user):
    """If the provider cannot make JSON twice, the third try drops JSON mode and the lenient parser
    reads a plain reply. The learner still gets a grade, and the model is not asked a fourth time."""
    uid, h = user
    provider = _FlakyJson(2, "```json\n" + json.dumps({
        "turns": [{"qid": "iqc-1", "fixes": [{"original": "I checked", "corrected": "I inspected", "why": "w"}],
                   "note": "clear"}],
        "summary": "Good.",
    }) + "\n```")
    ai.set_test_provider(provider)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert r.status_code == 200, r.text
    assert provider.json_modes == [True, True, False], provider.json_modes
    assert r.json()["answers_graded"] == 1


# --- The three ways the interview grade failed in two days, one test each -------------------------
#
# Every one of them used to reach the learner as the same dead sentence. What these pin is that the
# answer now says which of the three it was, that the app can act on it, and that a grade which can
# still be salvaged is salvaged before any of them is returned.

def test_a_spent_daily_allowance_says_so_and_says_when_it_lifts(client, user, monkeypatch):
    """Failure 1: the learner's own daily cap. It is not an outage and must not read like one."""
    uid, h = user
    monkeypatch.setattr(get_settings(), "ai_user_daily_requests", 1)
    mock(grade_reply)
    first = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert first.status_code == 200, first.text
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert r.status_code == 429, r.text
    body = r.json()
    assert body["code"] == "budget_day", body
    assert body["retry_after_seconds"] and body["retry_after_seconds"] > 0
    assert r.headers.get("Retry-After") == str(body["retry_after_seconds"])
    assert "tomorrow" in body["detail"].lower(), body["detail"]
    assert "unavailable" not in body["detail"].lower(), body["detail"]


def test_a_provider_that_refuses_its_own_json_mode_names_the_provider(client, user):
    """Failure 2: a 400 on the provider's JSON mode. Two retries, then the refusal is named as such."""
    uid, h = user
    calls = {"n": 0}

    def refuses(system, prompt):
        calls["n"] += 1
        raise AIError("AI request failed: Client error '400 Bad Request' :: "
                      '{"error":{"message":"Failed to validate JSON. Please adjust your prompt."}}')

    mock(refuses)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
    assert r.status_code == 503, r.text
    body = r.json()
    assert body["code"] == "provider", body
    assert calls["n"] == 3, f"two retries on the provider's JSON mode, then stop, not {calls['n']}"
    assert "refused" in body["detail"].lower(), body["detail"]


def test_three_unreadable_replies_get_one_repair_try_and_then_a_grade(client, user):
    """Failure 3, the ending that saves the interview: prose three times, then the repair returns JSON."""
    uid, h = user
    calls = {"n": 0}

    def prose_then_json(system, prompt):
        calls["n"] += 1
        if "could not be read" in prompt:
            return grade_reply(system, prompt)
        return "Here is my feedback: your answers are clear and you should use the inspection vocabulary."

    mock(prose_then_json)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
    assert r.status_code == 200, r.text
    assert r.json()["answers_graded"] == 2
    assert calls["n"] == 4, f"three replies and one repair, never more, got {calls['n']}"


def test_a_reply_that_stays_unreadable_after_the_repair_is_named_plainly(client, user):
    """Failure 3, the ending that does not: the repair fails too, and the learner is told which it was."""
    uid, h = user
    calls = {"n": 0}

    def prose(system, prompt):
        calls["n"] += 1
        return "Your answers are clear and you should use the inspection vocabulary."

    mock(prose)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(2)}, headers=h)
    assert r.status_code == 503, r.text
    body = r.json()
    assert body["code"] == "unreadable", body
    assert calls["n"] == 4, f"three replies and one repair, then stop, not {calls['n']}"
    assert "could not be read" in body["detail"].lower(), body["detail"]
    with db() as c:
        rows = c.execute("select ok from ai_usage where user_id=%s", (uid,)).fetchall()
    assert [row["ok"] for row in rows] == [False], "one failed grade is recorded once, as failed"


# --- The reply that is cut off, and the difference between cut and unreadable ---------------------
#
# The failure of 1 January: a one-answer grade, a reasoning model whose thinking is billed against
# the same 530-token output allowance as the object it then writes. The allowance ran out while the
# model was still thinking, so the reply arrived cut. It was retried three times at the same 530
# tokens, repaired once at the same 530 tokens, and the learner was told the AI's answer could not
# be read. What these pin is the budget that lets a reasoning model finish, the parser that keeps
# the corrections a cut reply did finish writing, the one longer try a cut reply earns, and the
# reason the learner is given when even that is not enough.


class Cutting:
    """A provider whose replies are cut off at its own output limit, the way a reasoning model's are."""

    name = "cutting"

    def __init__(self, replies):
        self.replies = list(replies)
        self.budgets = []

    def complete(self, system, user, *, json_mode=True, max_tokens=2000, temperature=0.2):
        from app.ai.base import AIResult
        self.budgets.append(max_tokens)
        text, truncated = self.replies[min(len(self.budgets), len(self.replies)) - 1]
        return AIResult(text, 10, 10, "cutting", "cutting", 1, truncated=truncated)


def one_turn_reply():
    return json.dumps({
        "turns": [{"qid": "iqc-1",
                   "fixes": [{"original": "I checked lot 1", "corrected": "I inspected lot 1",
                              "why": "inspection is the word in the record"}],
                   "note": "clear"}],
        "summary": "Good.",
    })


def test_a_one_answer_grade_has_room_for_the_model_to_think():
    """530 tokens was thinking plus writing for one answer: the model never got to write."""
    budget = interview_router.max_tokens_for(1)
    assert budget >= 1200, f"a one-answer grade needs the reasoning headroom, got {budget}"
    assert budget == interview_router.REASONING_HEADROOM + interview_router.PER_TURN_TOKENS
    assert interview_router.max_tokens_for(20) == interview_router.MAX_OUTPUT_TOKENS, \
        "a twenty-answer session still stops at the hard ceiling"


def test_a_cut_reply_still_grades_the_answer_it_finished_writing(client, user):
    """The row was never closed, but the correction inside it was: that answer is graded."""
    uid, h = user
    full = one_turn_reply()
    cut = full[:full.index('"note"')]
    ai.set_test_provider(MockProvider(lambda s, u: cut, truncated=True))
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["answers_graded"] == 1
    assert body["turns"][0]["graded"] is True
    assert body["turns"][0]["fixes"][0]["corrected"] == "I inspected lot 1"
    assert body["turns"][0]["note"] == "", "the note was still being written, so it is not read"


def test_the_lenient_parser_never_grades_an_answer_the_cut_reply_said_nothing_about():
    """Half a correction is not a correction: a row that is only its qid is not a verdict."""
    from app.ai.service import parse_json_lenient
    with pytest.raises(AIError):
        parse_json_lenient('{"turns": [{"qid": "iqc-1", "fixes": [{"original": "I che')
    with pytest.raises(AIError):
        parse_json_lenient('{"turns": [{"qid": "iqc-1"')
    kept = parse_json_lenient('{"turns": [{"qid": "iqc-1", "fixes": [{"original": "a", "corrected": "b",'
                              ' "why": "w"}], "note": "cl')
    assert [row["qid"] for row in kept["turns"]] == ["iqc-1"]
    assert kept["turns"][0]["fixes"][0]["corrected"] == "b"
    assert "note" not in kept["turns"][0], "a half-written note is dropped, not guessed"


def test_a_cut_reply_that_carries_nothing_is_named_truncated_not_unreadable(client, user):
    """The model was stopped, not garbled: the app is told which, and it is asked once more, longer."""
    uid, h = user
    provider = Cutting([('{"turns": [{"qid": "iqc-1", "fixes": [{"original": "I che', True)] * 2)
    ai.set_test_provider(provider)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert r.status_code == 503, r.text
    body = r.json()
    assert body["code"] == "truncated", body
    assert "cut off" in body["detail"].lower(), body["detail"]
    assert provider.budgets == [interview_router.max_tokens_for(1), interview_router.MAX_OUTPUT_TOKENS], \
        f"one longer try, never the same allowance twice, got {provider.budgets}"


def test_a_cut_reply_is_asked_once_more_with_the_full_allowance(client, user):
    """The escalation is the fix: the same question, one bigger allowance, and a grade."""
    uid, h = user
    provider = Cutting([('{"turns": [{"qid": "iqc-1", "fixes": [{"original": "I che', True),
                        (one_turn_reply(), False)])
    ai.set_test_provider(provider)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert r.status_code == 200, r.text
    assert r.json()["answers_graded"] == 1
    assert provider.budgets == [interview_router.max_tokens_for(1), interview_router.MAX_OUTPUT_TOKENS], \
        f"one longer try, got {provider.budgets}"


def test_an_empty_reply_from_a_model_that_spent_its_allowance_thinking_is_truncation(client, user):
    """The 17:49 failure: content was empty, the code was the generic ai_failed, and nobody could
    tell a cut reply from a broken one. An empty reply that was cut is asked again, longer."""
    uid, h = user
    calls = {"n": 0}

    def empty_then_answer(system, prompt):
        calls["n"] += 1
        if calls["n"] == 1:
            raise AIError("AI reply was empty", code="unreadable", retryable=True, truncated=True)
        return one_turn_reply()

    mock(empty_then_answer)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert r.status_code == 200, r.text
    assert r.json()["answers_graded"] == 1
    assert calls["n"] == 2, "one longer try after the empty reply, not a third identical one"


def test_an_empty_reply_that_was_not_cut_is_named_unreadable(client, user):
    """A provider that answers 200 with nothing and was not stopped: nothing to read, and no reason
    to spend a second, bigger allowance on it."""
    uid, h = user

    def empty(system, prompt):
        raise AIError("AI reply was empty", code="unreadable", retryable=True)

    mock(empty)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert r.status_code == 503, r.text
    assert r.json()["code"] == "unreadable", r.json()


def test_a_reply_that_is_cut_and_also_unreadable_keeps_the_two_reasons_apart(client, user):
    """Prose that was cut off is still prose: the parser has nothing to salvage and the reason is
    the cut, not a bad answer from the model."""
    uid, h = user
    provider = Cutting([("Here is my feedback on your answers: the first one is cle", True)] * 2)
    ai.set_test_provider(provider)
    r = client.post("/interview/grade", json={"role": "iqc", "turns": session(1)}, headers=h)
    assert r.status_code == 503
    assert r.json()["code"] == "truncated", r.json()
