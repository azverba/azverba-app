"""The live AI check is advisory unless the commit touches the backend.

The live AI check grades one real provider call against the build production is serving, not
against the commit it is attached to, and it spends a daily allowance the app itself draws on. On
1 January 2027 it turned a commit red for a 503 from the provider that the commit could not have
caused and its author could not fix. The group's decision was to narrow the gate to that one
external dependency: a red live AI check is reported loudly and does not fail the gate when the
commit changed nothing under backend/, and stays required when it did.

These cases pin the four paths, plus the reading underneath them:

  * untouched backend, red AI check: passes, prints a ::warning::, and still deploys;
  * touched backend, red AI check: fails, nothing deploys;
  * unreadable changed-file list, red AI check: fails closed, treated as required;
  * every other red check: still fails, whatever the backend answer is.

The changed-file reading is tested directly too, including the shapes that must come back as
"cannot tell" rather than as a quiet "nothing under backend/".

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


def _run_main(monkeypatch, checks, touched):
    monkeypatch.setattr(gate, "run_local_checks", lambda: None)
    monkeypatch.setattr(gate, "runs_for_commit", _green_runs)
    monkeypatch.setattr(gate, "checks_for_commit", lambda: checks)
    monkeypatch.setattr(gate, "backend_touched", lambda: touched)
    # The repeat rule walks GitHub history of its own; it has its own file and its own cases, so
    # these cases keep their subject and stay off the network.
    monkeypatch.setattr(gate, "repeat_of_a_red_ancestor", lambda: ("", ""))
    return gate.main()


def test_an_untouched_backend_with_a_red_ai_check_passes_with_a_warning(monkeypatch, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, _checks(), touched=False) == 0
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: PASSED" in out
    assert "::warning::" in out
    assert gate.AI_LIVE_CHECK in out
    assert "advisory" in out
    # The verdict line must not call a red check green: it names the advisory instead.
    assert f"1 advisory ({gate.AI_LIVE_CHECK})" in out
    assert f"{len(_checks())} checks green" not in out
    # The point of the rule: the commit is not held back, so it deploys.
    assert len(hook.hits) == 1
    assert "deploy requested" in out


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
