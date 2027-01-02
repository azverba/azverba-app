"""The live AI check is classified pass / fail / unverified before anything is softened.

The live AI check grades one real provider call against the build production is serving, not
against the commit it is attached to, and it spends a daily allowance the app itself draws on. On
1 January 2027 it turned a commit red for a 503 from the provider that the commit could not have
caused and its author could not fix. The group's decision was to narrow the gate to that one
external dependency - and then to narrow it again: only a provider outage (5xx, 429, timeout, a
dropped connection) is unverified and advisory, and only on a commit that touches neither the
backend nor the AI check itself. A 4xx that is not 429 is our configuration, a 200 with the wrong
content is a wrong answer, and both are fail and block on every commit. A log with no recognised
signature is unknown and blocks too. The precedence is the tree-repeat classifier's, lifted to the
whole run: fail anywhere wins, then unknown, and only an all-unverified run is unverified.

These cases pin the paths, plus the readings underneath them:

  * untouched backend, unverified AI check: passes, prints a ::warning::, names the counts and
    "published without AI confirmation" in the verdict line, and still deploys;
  * untouched backend, fail or unknown AI check: fails, nothing deploys;
  * touched backend, unverified AI check: fails, nothing deploys;
  * unreadable changed-file list, unverified AI check: fails closed, treated as required;
  * every other red check: still fails, whatever the backend answer is.

The classifier and the changed-file reading are tested directly too, including the shapes that
must come back as "cannot tell" rather than as a quiet "nothing under backend/".

Nothing here reaches GitHub or Render: the reads are replaced and the hook is a local stub.
"""

import http.server
import os
import pathlib
import sys
import threading

import pytest

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
os.environ.setdefault("GITHUB_REPOSITORY", "azverba/azverba-app")
os.environ.setdefault("GITHUB_SHA", "3" * 40)
os.environ.setdefault("GITHUB_RUN_ID", "999999")
os.environ.setdefault("GITHUB_TOKEN", "test-placeholder")

import production_gate as gate  # noqa: E402


class _Hook(http.server.BaseHTTPRequestHandler):
    """A stand-in for Render's deploy hook: records the request and answers 200."""

    def do_POST(self):  # noqa: N802 - http.server's name
        length = int(self.headers.get("Content-Length") or 0)
        if length:
            self.rfile.read(length)
        self.server.hits.append(self.path)
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b"ok")

    def log_message(self, *args):  # keep the test output clean
        pass


@pytest.fixture
def hook():
    server = http.server.HTTPServer(("127.0.0.1", 0), _Hook)
    server.hits = []
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    server.url = f"http://127.0.0.1:{server.server_address[1]}/deploy/secret-token-in-the-path"
    try:
        yield server
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)


def _green_runs():
    return [
        {
            "id": index,
            "name": name,
            "status": "completed",
            "conclusion": "success",
            "run_attempt": 1,
            "html_url": f"https://example.invalid/runs/{index}",
        }
        for index, name in enumerate(gate.EXPECTED_WORKFLOWS, start=1)
    ]


def _checks(red=None, ai_conclusion="failure"):
    """Every required gate green, plus the live AI check in whatever state a case needs."""
    checks = [
        {"name": name, "status": "completed", "conclusion": "failure" if name == red else "success"}
        for name in gate.EXPECTED_GATES
    ]
    checks.append({"name": "production gate", "status": "completed", "conclusion": "success"})
    if ai_conclusion is not None:
        checks.append(
            {
                "name": gate.AI_LIVE_CHECK,
                "status": "completed",
                "conclusion": ai_conclusion,
                "details_url": "https://example.invalid/actions/runs/424242/job/7",
            }
        )
    return checks


def _run_main(monkeypatch, checks, touched, ai_kind="unverified"):
    monkeypatch.setattr(gate, "run_local_checks", lambda: None)
    monkeypatch.setattr(gate, "runs_for_commit", _green_runs)
    monkeypatch.setattr(gate, "checks_for_commit", lambda: checks)
    monkeypatch.setattr(gate, "backend_touched", lambda: touched)
    monkeypatch.setattr(
        gate,
        "ai_check_classification",
        lambda check, run: (gate.AI_LIVE_CHECK, ai_kind, f"classified {ai_kind} for the test"),
    )
    # The repeat rule walks GitHub history of its own; it has its own file and its own cases, so
    # these cases keep their subject and stay off the network.
    monkeypatch.setattr(gate, "repeat_of_a_red_ancestor", lambda: ("", ""))
    return gate.main()


def test_an_untouched_backend_with_an_unverified_ai_check_passes_with_a_warning(
    monkeypatch, capsys, hook
):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, _checks(), touched=False) == 0
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: PASSED" in out
    assert "::warning::" in out
    assert gate.AI_LIVE_CHECK in out
    assert "advisory" in out
    # The verdict line must not call a red check green: it names the advisory instead, carries the
    # classified counts, and says in so many words that this published without AI confirmation.
    assert f"1 advisory ({gate.AI_LIVE_CHECK})" in out
    assert "AI check pass=0 fail=0 unverified=1" in out
    assert "published without AI confirmation" in out
    assert f"{len(_checks())} checks green" not in out
    # The point of the rule: the commit is not held back, so it deploys.
    assert len(hook.hits) == 1
    assert "deploy requested" in out


@pytest.mark.parametrize("ai_kind", ["fail", "unknown"])
def test_an_untouched_backend_with_a_blocking_ai_check_fails(monkeypatch, capsys, hook, ai_kind):
    # The narrowing this slice adds: a wrong answer, our own configuration error, or a failure the
    # gate cannot classify blocks even when the commit touched nothing under backend/. Only a
    # provider outage is ever advisory.
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, _checks(), touched=False, ai_kind=ai_kind) == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert f"AI classification: {ai_kind}" in out
    assert "AI check pass=0 fail=1 unverified=0" in out
    assert "::warning::" not in out
    assert hook.hits == []


def test_a_clean_commit_still_reports_every_check_green(monkeypatch, capsys, hook):
    # The advisory wording appears only when something was advisory; an ordinary green run keeps
    # the line it has always printed.
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    checks = _checks(ai_conclusion="success")
    assert _run_main(monkeypatch, checks, touched=False) == 0
    out = capsys.readouterr().out
    assert f"{len(checks)} checks green on {gate.SHA}" in out
    assert "advisory" not in out
    assert "AI check pass=1 fail=0 unverified=0" in out
    assert "without AI confirmation" not in out


def test_a_touched_backend_with_a_red_ai_check_fails(monkeypatch, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, _checks(), touched=True) == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert "::warning::" not in out
    assert "required" in out
    assert hook.hits == []


def test_an_unreadable_changed_file_list_fails_closed(monkeypatch, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, _checks(), touched=None) == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert "could not be read" in out
    assert "::warning::" not in out
    assert hook.hits == []


@pytest.mark.parametrize("red", gate.EXPECTED_GATES)
def test_every_other_red_check_still_fails(monkeypatch, capsys, hook, red):
    # The advisory rule names one check and no other, and it does not depend on the backend answer.
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    for touched in (False, True, None):
        assert _run_main(monkeypatch, _checks(red=red), touched=touched) == 1, (red, touched)
        assert hook.hits == []


def test_a_check_with_no_readable_conclusion_stays_required(monkeypatch, capsys, hook):
    # A conclusion the gate cannot read is not a red it is allowed to soften.
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    checks = _checks(ai_conclusion=None)
    checks.append({"name": gate.AI_LIVE_CHECK, "status": "completed", "conclusion": None})
    assert _run_main(monkeypatch, checks, touched=False) == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert "::warning::" not in out
    assert hook.hits == []


def _commit(files, parents=("a" * 40,)):
    return {"parents": [{"sha": sha} for sha in parents], "files": [{"filename": name} for name in files]}


def test_the_reader_sees_a_backend_change_as_touched(monkeypatch):
    monkeypatch.setattr(
        gate,
        "read_or_none",
        lambda path: _commit(["android/app/src/main/WorkHome.kt", "backend/app/routers/interview.py"]),
    )
    assert gate.backend_touched() is True


def test_the_reader_sees_an_android_only_change_as_untouched(monkeypatch):
    monkeypatch.setattr(
        gate, "read_or_none", lambda path: _commit(["android/app/src/main/WorkHome.kt", "README.md"])
    )
    assert gate.backend_touched() is False


@pytest.mark.parametrize(
    "payload",
    [
        None,  # the read failed
        {},  # no parents, no files
        {"parents": [], "files": [{"filename": "backend/x.py"}]},  # nothing to compare against
        {"parents": [{"sha": "a" * 40}]},  # no file list at all
        {"parents": [{"sha": "a" * 40}], "files": "backend/x.py"},  # not a list
        {"parents": [{"sha": "a" * 40}], "files": ["backend/x.py"]},  # entries not objects
        {"parents": [{"sha": "a" * 40}], "files": [{"path": "backend/x.py"}]},  # no filename field
        _commit(["backend/x.py"] * gate.CHANGED_FILES_CAP),  # at the API cap, may be cut short
    ],
)
def test_the_reader_answers_cannot_tell_for_anything_it_cannot_read(monkeypatch, payload):
    monkeypatch.setattr(gate, "read_or_none", lambda path: payload)
    assert gate.backend_touched() is None


def test_the_reader_reads_the_commit_itself(monkeypatch):
    seen = []

    def read(path):
        seen.append(path)
        return _commit(["backend/app/ai/provider.py"])

    monkeypatch.setattr(gate, "read_or_none", read)
    gate.backend_touched()
    assert seen == [f"/repos/{gate.REPO}/commits/{gate.SHA}"]


# --------------------------------------------------------------------------------------------
# The classifier itself, on the shapes the live workflow actually prints.
# --------------------------------------------------------------------------------------------

PROVIDER_503 = """
FAILED backend/tests/e2e/test_production_ai.py::test_interview_grading_returns_a_score
E       AssertionError: 503 {"detail": "provider unavailable"}
E       assert 503 == 200
"""
QUOTA_429 = """
::warning::The AI provider refused this run for quota (429). Waiting 120s and trying once more.
::error::Quota, not code: the AI provider refused these checks twice (429).
E       assert 429 == 200
"""
DEAD_KEY_401 = """
E       AssertionError: 401 {"detail": "invalid api key"}
E       assert 401 == 200
"""
WRONG_CONTENT_200 = """
E       AssertionError: the answer was not graded: {'answers_graded': 0}
E       assert 0 == 1
"""


@pytest.mark.parametrize(
    "log,kind",
    [
        (PROVIDER_503, "unverified"),
        (QUOTA_429, "unverified"),
        ("requests.exceptions.ReadTimeout: HTTPSConnectionPool: Read timed out.", "unverified"),
        ("requests.exceptions.ConnectionError: Connection aborted.", "unverified"),
        (DEAD_KEY_401, "fail"),
        ("E assert 422 in (200, 201)", "fail"),
        (WRONG_CONTENT_200, "fail"),
        ("E AssertionError: no feedback stored: the model call or its parsing failed", "fail"),
        ("::error::No live check passed. The suite skipped or never started.", "fail"),
        # Precedence inside one log: the refusal direction wins wherever it appears.
        (QUOTA_429 + DEAD_KEY_401, "fail"),
        (PROVIDER_503 + WRONG_CONTENT_200, "fail"),
        (DEAD_KEY_401 + PROVIDER_503, "fail"),
        # An assertion this list does not know is fail, never unverified.
        ("FAILED test_x.py::test_y\nE AssertionError: something new broke", "fail"),
        # The mixed log in one job: run_live.sh runs the whole suite together, so an outage
        # beside an assertion the named list does not know is fail, whatever shape that
        # assertion takes and whichever comes first. Only the outage lines are removed before
        # the generic check, so the pure outages above stay unverified.
        (PROVIDER_503 + "E AssertionError: the writing check was not graded\n", "fail"),
        ("E AssertionError: the writing check was not graded\n" + PROVIDER_503, "fail"),
        (PROVIDER_503 + "E assert 0 == 1\n", "fail"),
        (QUOTA_429 + "E AssertionError: something new broke\n", "fail"),
        (
            "requests.exceptions.ReadTimeout: Read timed out.\n"
            "E AssertionError: something new broke\n",
            "fail",
        ),
        (PROVIDER_503 + "E KeyError: 'verdict'\n", "fail"),
        (
            PROVIDER_503
            + "FAILED backend/tests/e2e/test_production_ai.py::test_other"
            " - AssertionError: something new broke\n",
            "fail",
        ),
        # A pure outage assertion in its other printed shape stays unverified.
        ("E AssertionError: 429 Too Many Requests\nE assert 429 == 200\n", "unverified"),
        ("the job was cancelled by the runner", "unknown"),
        ("", "unknown"),
        (None, "unknown"),
    ],
)
def test_the_ai_classifier_reads_the_log_shapes(log, kind):
    assert gate.classify_ai_failure(log)[0] == kind


def _ai_jobs(monkeypatch, logs):
    jobs = [
        {"id": index, "name": f"job {index}", "conclusion": "failure", "status": "completed"}
        for index in logs
    ]
    monkeypatch.setattr(gate, "get_pages", lambda path, key, max_pages=5: jobs)
    monkeypatch.setattr(
        gate,
        "fetch_text_or_none",
        lambda path: logs.get(int(path.rstrip("/logs").rsplit("/", 1)[1])),
    )
    check = {
        "name": gate.AI_LIVE_CHECK,
        "details_url": "https://example.invalid/actions/runs/424242/job/1",
    }
    return gate.ai_check_classification(check, {"id": 424242})


def test_an_all_unverified_ai_run_is_unverified(monkeypatch):
    assert _ai_jobs(monkeypatch, {1: PROVIDER_503, 2: QUOTA_429})[1] == "unverified"


def test_a_fail_anywhere_in_the_ai_run_wins_over_an_outage(monkeypatch):
    # The mixed run PR #16 taught: one job losing the provider beside another asserting a wrong
    # answer must not read as an outage, whichever order GitHub lists them in.
    assert _ai_jobs(monkeypatch, {1: PROVIDER_503, 2: WRONG_CONTENT_200})[1] == "fail"
    assert _ai_jobs(monkeypatch, {1: WRONG_CONTENT_200, 2: PROVIDER_503})[1] == "fail"


def test_a_mixed_log_in_one_ai_job_is_fail_not_an_outage(monkeypatch):
    # The hole this closes, at run level: one job whose log carries both the provider outage
    # and an unnamed failed assertion must not read as unverified beside a quota job either.
    mixed = PROVIDER_503 + "E AssertionError: the writing check was not graded\n"
    assert _ai_jobs(monkeypatch, {1: mixed})[1] == "fail"
    assert _ai_jobs(monkeypatch, {1: mixed, 2: QUOTA_429})[1] == "fail"


def test_an_unknown_anywhere_in_the_ai_run_blocks_the_outage_reading(monkeypatch):
    assert _ai_jobs(monkeypatch, {1: PROVIDER_503, 2: "cancelled, no signature"})[1] == "unknown"
    assert _ai_jobs(monkeypatch, {1: PROVIDER_503, 2: None})[1] == "unknown"


def test_touching_the_ai_workflow_itself_counts_as_touched(monkeypatch):
    monkeypatch.setattr(
        gate, "read_or_none", lambda path: _commit([".github/workflows/ai-e2e.yml"])
    )
    assert gate.backend_touched() is True
