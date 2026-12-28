"""The lesson's own writing task is the gate: a lesson counts only once what he wrote has been read.

These are the two behaviours that matter to the learner: he cannot finish a lesson without writing
the task, and a grading that failed never marks the lesson done.
"""
import json, os, subprocess
import pytest
from .conftest import db, ROOT
from app.ai import service as ai
from app.ai.providers import MockProvider


@pytest.fixture(scope="module", autouse=True)
def lesson_seed(database):
    subprocess.run(["python", str(ROOT / "scripts/seed_lessons.py")], env=os.environ, check=True)


@pytest.fixture
def writing_gate_off(monkeypatch):
    """The gate as it ships: unset, which is off, and the route behaves as it did before."""
    from app.core import config
    monkeypatch.delenv("LESSON_WRITING_GATE", raising=False)
    config.get_settings.cache_clear()
    yield
    monkeypatch.setenv("LESSON_WRITING_GATE", "1")
    config.get_settings.cache_clear()


GOOD = {
    "verdict": "partly",
    "right": ["You named the lot."],
    "wrong": [{"what": "The sample size is missing", "why": "The task asked for the sample."}],
    "correction": {
        "original": "6 cartons cracked",
        "corrected": "6 of 80 cartons were cracked",
        "why": "Name the sample so the finding can be checked.",
    },
    "checks": {"states_observation": True, "no_invented_cause": True, "names_lot_and_sample": False, "grammatical": True},
    "model_answer": "In lot CT-18, 6 of 80 cartons were found cracked during inspection.",
}


def lesson_with_task(client, h, skip_completed=False):
    for row in client.get("/lessons", headers=h).json():
        l = client.get("/lessons/" + row["id"], headers=h).json()
        if not (l.get("body") or {}).get("transfer"):
            continue
        if skip_completed and l["completed"]:
            continue
        return l
    raise AssertionError("no lesson carries a writing task")


def answer_checks(client, h, lesson):
    for e in lesson["exercises"]:
        with db() as c:
            key = c.execute("select answer_key from exercises where id=%s", (e["id"],)).fetchone()["answer_key"]
        r = client.post(
            "/lessons/%s/exercises/%s/answer" % (lesson["id"], e["id"]),
            headers=h,
            json={"option": key["answer"], "client_id": str(__import__("uuid").uuid4())},
        )
        assert r.status_code == 200, r.text


def test_the_task_has_to_be_written_and_read_before_the_lesson_counts(client, user):
    uid, h = user
    l = lesson_with_task(client, h)
    answer_checks(client, h, l)

    # Every check answered correctly is not enough any more: the lesson asked him to write, so the
    # writing has to be read before the lesson is done.
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 422 and "Write the lesson task" in r.json()["detail"]

    ai.set_test_provider(MockProvider(lambda s, u: json.dumps(GOOD)))
    t = client.post("/lessons/%s/transfer" % l["id"], headers=h, json={"text": "I found 6 cartons cracked in lot CT-18."})
    assert t.status_code == 200, t.text
    body = t.json()
    assert body["verdict"] == "partly"
    assert body["correction"]["corrected"]
    assert body["right"] and body["wrong"]
    assert body["model_answer"] and body["task"]
    assert body["can_complete"] is False and body["attempts"] == 1

    # Partly is not done: the correction is shown, he tries again, and direct completion is
    # refused. Leaving and returning restores his answer and the correction before any new
    # judgement.
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 422 and "Fix the writing task" in r.json()["detail"]
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["transfer_state"] == "graded" and got["transfer_verdict"] == "partly"
    assert got["transfer_text"] == "I found 6 cartons cracked in lot CT-18."
    assert got["transfer_attempts"] == 1
    assert got["transfer_feedback"]["correction"]["corrected"] == GOOD["correction"]["corrected"]
    assert "model_answer" not in got["transfer_feedback"]
    assert got["completion_state"] == "none" and not got["completed"]

    # The model answer is not a shortcut: no confirmation and no rewrite is refused, copying
    # the model is refused, and resubmitting the same wrong text as a "rewrite" is refused.
    mc = "/lessons/%s/transfer/model-confirm" % l["id"]
    assert client.post(mc, headers=h, json={}).status_code == 422
    model = (got.get("body") or {}).get("transfer_model") or ""
    if model:
        assert client.post(mc, headers=h, json={"rewritten": model}).status_code == 422
    assert client.post(mc, headers=h, json={"rewritten": got["transfer_text"]}).status_code == 422
    assert client.post("/lessons/%s/complete" % l["id"], headers=h).status_code == 422

    # Explicitly confirming he understands closes it only as needs-review: not mastery, not a
    # full completion, and named that way everywhere it is read back.
    r = client.post(mc, headers=h, json={"understood": True})
    assert r.status_code == 200 and r.json()["transfer_state"] == "needs_review", r.text
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["transfer_state"] == "needs_review" and got["transfer_text"]
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 200 and r.json()["needs_review"] is True
    assert r.json()["completion_state"] == "needs_review"
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["completed"] and got["completion_state"] == "needs_review"
    row = [x for x in client.get("/lessons", headers=h).json() if x["id"] == l["id"]][0]
    assert row["completion_state"] == "needs_review"
    analytics = client.get("/analytics", headers=h).json()
    assert analytics["completed_lessons"] == 0 and analytics["needs_review_lessons"] == 1


def test_a_failed_grading_is_needs_review_not_a_grade_and_does_not_trap(client, user):
    uid, h = user
    l = lesson_with_task(client, h, skip_completed=True)
    answer_checks(client, h, l)

    # A reply that cannot be read is a failure with a reason, not a grade: the lesson stays open.
    ai.set_test_provider(MockProvider(lambda s, u: "this is not json at all"))
    t = client.post("/lessons/%s/transfer" % l["id"], headers=h, json={"text": "Something he wrote for the task."})
    assert t.status_code == 503
    assert t.json()["code"]
    # Not a grade, and named as such; his writing is stored, so he is not trapped.
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["transfer_state"] == "needs_review"
    assert got["transfer_text"] == "Something he wrote for the task."
    assert got["transfer_verdict"] == "" and got["transfer_attempts"] == 0
    assert got["transfer_feedback"] is None and got["completion_state"] == "none"
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 200 and r.json()["needs_review"] is True
    assert r.json()["completion_state"] == "needs_review"
    assert client.get("/lessons/" + l["id"], headers=h).json()["completion_state"] == "needs_review"


def test_with_the_gate_off_a_writing_lesson_still_finishes(client, user, writing_gate_off):
    """The build on his phone has no writing screen, so with the gate off it must still finish.

    This is the deploy-safety test: with the flag unset, a lesson that carries a writing task and
    has nothing graded completes exactly as it did before the writing slice existed.
    """
    uid, h = user
    l = lesson_with_task(client, h, skip_completed=True)
    answer_checks(client, h, l)
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 200, r.text
    assert r.json()["completed"] is True
    assert client.get("/lessons/" + l["id"], headers=h).json()["completed"] is True


def test_a_lesson_without_a_task_is_unchanged(client, user):
    uid, h = user
    for row in client.get("/lessons", headers=h).json():
        l = client.get("/lessons/" + row["id"], headers=h).json()
        if not (l.get("body") or {}).get("transfer"):
            assert client.post("/lessons/%s/transfer" % l["id"], headers=h, json={"text": "x"}).status_code == 400
            return


MEETS = dict(GOOD, verdict="meets", wrong=[])
WRONG = dict(GOOD, verdict="needs_work")


def test_meets_is_the_only_full_completion(client, user):
    uid, h = user
    l = lesson_with_task(client, h, skip_completed=True)
    answer_checks(client, h, l)
    # The model route does not open before an attempt.
    assert client.post("/lessons/%s/transfer/model-confirm" % l["id"], headers=h,
                       json={"understood": True}).status_code == 422
    ai.set_test_provider(MockProvider(lambda s, u: json.dumps(MEETS)))
    t = client.post("/lessons/%s/transfer" % l["id"], headers=h,
                    json={"text": "In lot CT-18, 6 of 80 cartons were found cracked during inspection."})
    assert t.status_code == 200 and t.json()["can_complete"] is True, t.text
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 200 and r.json()["needs_review"] is False
    assert r.json()["completion_state"] == "completed"
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["transfer_state"] == "graded" and got["completion_state"] == "completed"


def test_a_wrong_answer_then_a_provider_outage_still_cannot_complete(client, user):
    """An outage after a wrong grade is not an escape hatch and not a punishment either."""
    uid, h = user
    l = lesson_with_task(client, h, skip_completed=True)
    answer_checks(client, h, l)
    ai.set_test_provider(MockProvider(lambda s, u: json.dumps(WRONG)))
    t = client.post("/lessons/%s/transfer" % l["id"], headers=h, json={"text": "Cartons bad."})
    assert t.status_code == 200 and t.json()["verdict"] == "needs_work", t.text
    assert client.post("/lessons/%s/complete" % l["id"], headers=h).status_code == 422
    ai.set_test_provider(MockProvider(lambda s, u: "this is not json at all"))
    t = client.post("/lessons/%s/transfer" % l["id"], headers=h, json={"text": "Cartons were bad in the lot."})
    assert t.status_code == 503
    got = client.get("/lessons/" + l["id"], headers=h).json()
    # The wrong grade and its correction survive; the failed recheck neither erases it nor
    # converts it into a deferred close.
    assert got["transfer_state"] == "graded" and got["transfer_verdict"] == "needs_work"
    assert got["transfer_feedback"]["correction"]["corrected"]
    assert client.post("/lessons/%s/complete" % l["id"], headers=h).status_code == 422
    # Rewriting in his own words after choosing the model closes it as needs-review only.
    r = client.post("/lessons/%s/transfer/model-confirm" % l["id"], headers=h,
                    json={"rewritten": "Six cartons in lot CT-18 were cracked, out of eighty checked."})
    assert r.status_code == 200 and r.json()["needs_review"] is True, r.text
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["transfer_state"] == "needs_review"
    assert got["transfer_text"].startswith("Six cartons")
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 200 and r.json()["completion_state"] == "needs_review"


def test_a_lesson_saved_as_needs_review_is_completed_when_it_is_completed_again(client, user):
    """The completion row is rewritten, not frozen: the first close must not win forever.

    He can close a writing lesson as needs-review when a grading failed, then write again and
    finish it properly. The stored completion has to follow the later completion. The regression
    this guards is a completion upsert that does nothing on conflict: the first needs-review row
    then stays in place for good and the lesson can never read as completed.
    """
    uid, h = user
    l = lesson_with_task(client, h, skip_completed=True)
    answer_checks(client, h, l)

    # First close: the grading failed, so the lesson closes as needs-review.
    ai.set_test_provider(MockProvider(lambda s, u: "this is not json at all"))
    assert client.post("/lessons/%s/transfer" % l["id"], headers=h,
                       json={"text": "Something he wrote for the task."}).status_code == 503
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 200 and r.json()["completion_state"] == "needs_review", r.text
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["completed"] is True and got["completion_state"] == "needs_review"

    # He writes again, this time the task is met, and he completes the lesson properly.
    ai.set_test_provider(MockProvider(lambda s, u: json.dumps(MEETS)))
    t = client.post("/lessons/%s/transfer" % l["id"], headers=h,
                    json={"text": "In lot CT-18, 6 of 80 cartons were found cracked during inspection."})
    assert t.status_code == 200 and t.json()["can_complete"] is True, t.text
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 200, r.text
    assert r.json()["needs_review"] is False and r.json()["completion_state"] == "completed"
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["completed"] is True and got["completion_state"] == "completed"

    # Completing once more keeps it completed; it never falls back to the first close.
    r = client.post("/lessons/%s/complete" % l["id"], headers=h)
    assert r.status_code == 200 and r.json()["completion_state"] == "completed", r.text
    got = client.get("/lessons/" + l["id"], headers=h).json()
    assert got["completion_state"] == "completed"
