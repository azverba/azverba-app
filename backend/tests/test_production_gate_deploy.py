"""The gate starts the deploy, and only when everything it judges is green.

The gate used to judge a commit and stop there, which left the deploy to Render's own detection:
two merges in one morning, the same green gate, and production moved for one of them and not the
other. These cases pin the four properties that make the gate the trigger instead, without letting
it claim more than it can see:

  * a red commit never reaches the hook (the call sits after every assertion);
  * a green commit posts to the hook exactly once, and only the status code is printed - the hook
    URL carries its own token, so it never appears in the log or in an error;
  * a missing hook fails the gate rather than passing and deploying nothing;
  * a commit main has moved past does not deploy, so two quick merges cannot deploy backwards.

Nothing here reaches Render: the hook is a local stub server, and the GitHub reads are replaced.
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
os.environ.setdefault("GITHUB_SHA", "1" * 40)
os.environ.setdefault("GITHUB_RUN_ID", "999999")
os.environ.setdefault("GITHUB_TOKEN", "test-placeholder")

import production_gate as gate  # noqa: E402


class _Hook(http.server.BaseHTTPRequestHandler):
    """A stand-in for Render's deploy hook: records the request and answers a fixed status."""

    status = 200

    def do_POST(self):  # noqa: N802 - http.server's name
        length = int(self.headers.get("Content-Length") or 0)
        if length:
            self.rfile.read(length)
        self.server.hits.append(self.path)
        self.send_response(self.status)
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


def test_a_missing_hook_fails_the_gate(monkeypatch, capsys):
    monkeypatch.delenv(gate.DEPLOY_HOOK_ENV, raising=False)
    with pytest.raises(SystemExit) as raised:
        gate.trigger_deploy()
    assert raised.value.code == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert gate.DEPLOY_HOOK_ENV in out
    assert "deploys nothing" in out


def test_a_green_commit_posts_once_and_prints_only_the_status(monkeypatch, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    gate.trigger_deploy()
    assert len(hook.hits) == 1
    out = capsys.readouterr().out
    assert "deploy requested: the hook answered 200" in out
    # The URL is a secret: the token in its path must never reach the log.
    assert hook.url not in out
    assert "secret-token-in-the-path" not in out


def test_a_commit_main_has_moved_past_is_not_deployed(monkeypatch, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    newer = "2" * 40
    monkeypatch.setattr(gate, "main_head_sha", lambda: newer)
    assert gate.trigger_deploy() == f"deploy skipped, main is now {newer}"
    assert hook.hits == []
    out = capsys.readouterr().out
    assert "deploy skipped" in out
    assert newer in out and gate.SHA in out


def test_a_skipped_deploy_is_named_on_the_passed_line(monkeypatch, capsys, hook):
    # PASSED on its own would read as "deployed" on a commit that deployed nothing, so the last
    # line of a skipped run has to carry the skip. The exit code stays 0: the checks did pass.
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    newer = "2" * 40
    monkeypatch.setattr(gate, "main_head_sha", lambda: newer)
    assert _run_main(monkeypatch, _checks()) == 0
    assert hook.hits == []
    out = capsys.readouterr().out
    assert f"PRODUCTION GATE: PASSED (deploy skipped, main is now {newer})" in out


def test_a_refused_hook_fails_the_gate_without_leaking_the_url(monkeypatch, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    monkeypatch.setattr(hook, "status", 500, raising=False)
    _Hook.status = 500
    try:
        with pytest.raises(SystemExit) as raised:
            gate.trigger_deploy()
    finally:
        _Hook.status = 200
    assert raised.value.code == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert "500" in out
    assert hook.url not in out
    assert "secret-token-in-the-path" not in out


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


def _checks(red_gate=None):
    checks = [
        {"name": name, "status": "completed", "conclusion": "failure" if name == red_gate else "success"}
        for name in gate.EXPECTED_GATES
    ]
    checks.append({"name": "production gate", "status": "completed", "conclusion": "success"})
    return checks


def _run_main(monkeypatch, checks):
    monkeypatch.setattr(gate, "run_local_checks", lambda: None)
    monkeypatch.setattr(gate, "runs_for_commit", _green_runs)
    monkeypatch.setattr(gate, "checks_for_commit", lambda: checks)
    # The repeat rule walks GitHub history of its own; it has its own file and its own cases, so
    # these cases keep their subject and stay off the network.
    monkeypatch.setattr(gate, "repeat_of_a_red_ancestor", lambda: ("", ""))
    return gate.main()


def test_a_red_commit_never_reaches_the_hook(monkeypatch, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, _checks(red_gate="gate (acceptance)")) == 1
    assert hook.hits == []
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out


def test_a_green_commit_is_deployed_by_main_itself(monkeypatch, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, _checks()) == 0
    assert len(hook.hits) == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: PASSED" in out
    assert "deploy requested" in out
