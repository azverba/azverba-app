"""The test quarantine: a named flake may be advisory, never invisible.

The list in scripts/test-quarantine.json is bounded in the gate itself, not in
reviewers' memory: at most five entries, each with an owner, an expiry at most
30 days out, and a green_sha whose required workflows finished green first
attempt. Entry and renewal additionally need that green on the same tree as
the commit admitting the entry. Expiry fails closed even when the test passes.
A failure inside the list prints a warning naming the test and its expiry in
every run and counts as advisory in the verdict, never as green. Anything the
excuse cannot account for - an unlisted test, an unreadable log, a cancelled
run, another workflow - blocks exactly as before, so a first failure still
blocks: a test cannot enter until it has passed on the same tree.

Nothing here reaches GitHub or Render: the reads are replaced and the hook is
a local stub, as in the advisory cases.
"""

import datetime
import http.server
import json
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

TODAY = datetime.date.today()
GREEN_SHA = "a" * 40
TEST = "com.qenglish.app.FlakyTest > itRacesTheList"


def _entry(**overrides):
    entry = {
        "test": TEST,
        "owner": "Lux",
        "entered": TODAY.isoformat(),
        "expires": (TODAY + datetime.timedelta(days=7)).isoformat(),
        "green_sha": GREEN_SHA,
    }
    entry.update(overrides)
    return entry


def _write_list(monkeypatch, tmp_path, payload):
    path = tmp_path / "test-quarantine.json"
    path.write_text(payload if isinstance(payload, str) else json.dumps(payload))
    monkeypatch.setattr(gate, "QUARANTINE_PATH", path)
    return path


class _Hook(http.server.BaseHTTPRequestHandler):
    def do_POST(self):  # noqa: N802 - http.server's name
        length = int(self.headers.get("Content-Length") or 0)
        if length:
            self.rfile.read(length)
        self.server.hits.append(self.path)
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b"ok")

    def log_message(self, *args):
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


# --- the list itself -------------------------------------------------------


def test_an_empty_list_is_admissible(monkeypatch, tmp_path):
    _write_list(monkeypatch, tmp_path, {"entries": []})
    entries, problems = gate.load_quarantine()
    assert entries == []
    assert problems == []


def test_a_well_formed_entry_is_admissible(monkeypatch, tmp_path):
    _write_list(monkeypatch, tmp_path, {"entries": [_entry()]})
    entries, problems = gate.load_quarantine()
    assert problems == []
    assert [entry["test"] for entry in entries] == [TEST]


def test_a_missing_or_unreadable_list_fails_closed(monkeypatch, tmp_path):
    monkeypatch.setattr(gate, "QUARANTINE_PATH", tmp_path / "absent.json")
    entries, problems = gate.load_quarantine()
    assert entries == []
    assert problems and "fails closed" in problems[0]
    _write_list(monkeypatch, tmp_path, "not json")
    entries, problems = gate.load_quarantine()
    assert problems


def test_the_cap_is_enforced_in_the_gate(monkeypatch, tmp_path):
    entries = [_entry(test=f"com.qenglish.app.Flaky{i}Test > itRaces") for i in range(6)]
    _write_list(monkeypatch, tmp_path, {"entries": entries})
    _, problems = gate.load_quarantine()
    assert any("over the cap of 5" in problem for problem in problems)


@pytest.mark.parametrize(
    "overrides, fragment",
    [
        ({"owner": ""}, "no owner"),
        ({"owner": None}, "no owner"),
        ({"test": "FlakyTest"}, "does not name a test"),
        ({"expires": "soon"}, "unreadable"),
        ({"entered": (TODAY + datetime.timedelta(days=1)).isoformat()}, "in the future"),
        ({"expires": (TODAY + datetime.timedelta(days=31)).isoformat()}, "more than 30 days"),
        ({"green_sha": "abc123"}, "full green_sha"),
        (
            {
                "entered": (TODAY - datetime.timedelta(days=10)).isoformat(),
                "expires": (TODAY - datetime.timedelta(days=1)).isoformat(),
            },
            "expired on",
        ),
    ],
)
def test_an_inadmissible_entry_fails_closed(monkeypatch, tmp_path, overrides, fragment):
    _write_list(monkeypatch, tmp_path, {"entries": [_entry(**overrides)]})
    entries, problems = gate.load_quarantine()
    assert entries == []
    assert any(fragment in problem for problem in problems), problems


def test_a_duplicate_or_unknown_field_fails_closed(monkeypatch, tmp_path):
    _write_list(monkeypatch, tmp_path, {"entries": [_entry(), _entry()]})
    _, problems = gate.load_quarantine()
    assert any("listed twice" in problem for problem in problems)
    _write_list(monkeypatch, tmp_path, {"entries": [{**_entry(), "note": "trust me"}]})
    entries, problems = gate.load_quarantine()
    assert entries == []
    assert problems


# --- reading a failing log ---------------------------------------------------


def test_every_failed_test_in_a_log_is_named():
    log = (
        "2027-01-02T00:00:00Z com.qenglish.app.FlakyTest > itRacesTheList FAILED\n"
        "    java.lang.AssertionError at FlakyTest.kt:10\n"
        "12 tests completed, 1 failed\n"
    )
    assert gate.failed_tests_in_log(log) == [TEST]


def test_a_log_that_cannot_account_for_its_failure_excuses_nothing():
    # The summary counts more failures than the names that could be read.
    assert gate.failed_tests_in_log(
        "com.qenglish.app.FlakyTest > itRacesTheList FAILED\n12 tests completed, 2 failed\n"
    ) is None
    # A failure with no named test.
    assert gate.failed_tests_in_log("There were failing tests. See the report.") is None
    # Infrastructure alongside the tests is not a quarantined flake.
    assert gate.failed_tests_in_log(
        "com.qenglish.app.FlakyTest > itRacesTheList FAILED\nCould not resolve com.example:x\n"
    ) is None
    assert gate.failed_tests_in_log(None) is None
    assert gate.failed_tests_in_log("") is None


def test_an_entry_covers_its_parameterisations_and_nothing_else():
    entry = _entry(test="com.qenglish.app.VisualTest > screenRenders")
    assert gate.quarantine_match(entry, "com.qenglish.app.VisualTest > screenRenders[today-false]")
    assert gate.quarantine_match(entry, "com.qenglish.app.VisualTest > screenRenders")
    assert not gate.quarantine_match(entry, "com.qenglish.app.VisualTest > screenRendersBadly")
    assert not gate.quarantine_match(entry, "com.qenglish.app.OtherTest > screenRenders")


# --- the gate judging a commit ----------------------------------------------


def _runs(android_conclusion="failure", acceptance_conclusion="success"):
    conclusions = {
        "CI": "success",
        "Android": android_conclusion,
        "Android emulator gate": "success",
        "acceptance": acceptance_conclusion,
    }
    return [
        {
            "id": index,
            "name": name,
            "status": "completed",
            "conclusion": conclusions[name],
            "run_attempt": 1,
            "html_url": f"https://example.invalid/runs/{index}",
        }
        for index, name in enumerate(gate.EXPECTED_WORKFLOWS, start=1)
    ]


def _checks():
    checks = [
        {
            "name": name,
            "status": "completed",
            "conclusion": "failure" if name == "gate (Android)" else "success",
            "details_url": "https://example.invalid/actions/runs/2/job/9",
        }
        for name in gate.EXPECTED_GATES
    ]
    checks.append(
        {
            "name": "Unit tests (chunk 1 of 4)",
            "status": "completed",
            "conclusion": "failure",
            "details_url": "https://example.invalid/actions/runs/2/job/3",
        }
    )
    checks.append({"name": "production gate", "status": "completed", "conclusion": "success"})
    return checks


def _green_runs_for(sha):
    return [
        {
            "id": 100 + index,
            "name": name,
            "status": "completed",
            "conclusion": "success",
            "run_attempt": 1,
            "head_sha": sha,
        }
        for index, name in enumerate(gate.EXPECTED_WORKFLOWS)
    ]


def _run_main(monkeypatch, tmp_path, entries, log, changed=(), same_tree=False,
              green_runs=None, runs=None, checks=None):
    _write_list(monkeypatch, tmp_path, {"entries": entries})
    monkeypatch.setattr(gate, "run_local_checks", lambda: None)
    monkeypatch.setattr(gate, "runs_for_commit", lambda: runs or _runs())
    monkeypatch.setattr(gate, "checks_for_commit", lambda: checks or _checks())
    monkeypatch.setattr(gate, "changed_files", lambda: list(changed))
    monkeypatch.setattr(gate, "content_changed", lambda base, head, ignore_paths=frozenset():
                        not same_tree)
    monkeypatch.setattr(gate, "repeat_of_a_red_ancestor", lambda: ("", ""))
    monkeypatch.setattr(gate, "fetch_text_or_none", lambda path: log)

    def get_pages(path, key, max_pages=5):
        if "head_sha=" in path:
            return green_runs if green_runs is not None else _green_runs_for(GREEN_SHA)
        if "/jobs" in path:
            return [
                {"id": 3, "name": "Unit tests (chunk 1 of 4)", "conclusion": "failure"},
                {"id": 9, "name": "gate (Android)", "conclusion": "failure"},
            ]
        raise AssertionError(f"unexpected read {path}")

    monkeypatch.setattr(gate, "get_pages", get_pages)
    return gate.main()


QUARANTINED_LOG = (
    "com.qenglish.app.FlakyTest > itRacesTheList FAILED\n"
    "    java.lang.AssertionError at FlakyTest.kt:10\n"
    "40 tests completed, 1 failed\n"
)


def test_a_quarantined_failure_is_advisory_loud_and_deploys(monkeypatch, tmp_path, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, tmp_path, [_entry()], QUARANTINED_LOG) == 0
    out = capsys.readouterr().out
    # Visible in the run: the entry line, and the failure line naming test and expiry.
    assert f"quarantine entry: {TEST}" in out
    assert f"::warning::workflow Android failed only on quarantined {TEST}" in out
    assert _entry()["expires"] in out
    # The verdict counts the red checks as advisory, never as green.
    assert "advisory (quarantined " + TEST in out
    assert f"{len(_checks())} checks green" not in out
    assert len(hook.hits) == 1


def test_an_unlisted_failure_still_blocks(monkeypatch, tmp_path, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    log = QUARANTINED_LOG.replace("itRacesTheList", "aRealBug")
    assert _run_main(monkeypatch, tmp_path, [_entry()], log) == 1
    assert hook.hits == []


def test_a_first_failure_with_no_entry_blocks(monkeypatch, tmp_path, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    assert _run_main(monkeypatch, tmp_path, [], QUARANTINED_LOG) == 1
    assert hook.hits == []


def test_an_expired_entry_blocks_even_when_everything_is_green(
        monkeypatch, tmp_path, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    expired = _entry(
        entered=(TODAY - datetime.timedelta(days=10)).isoformat(),
        expires=(TODAY - datetime.timedelta(days=1)).isoformat(),
    )
    green_checks = [{**check, "conclusion": "success"} for check in _checks()]
    with pytest.raises(SystemExit):
        _run_main(monkeypatch, tmp_path, [expired], QUARANTINED_LOG,
                  runs=_runs(android_conclusion="success"), checks=green_checks)
    out = capsys.readouterr().out
    assert "expired on" in out
    assert hook.hits == []


def test_entry_needs_a_green_run_behind_its_green_sha(monkeypatch, tmp_path, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    red_green = _green_runs_for(GREEN_SHA)
    red_green[1] = {**red_green[1], "conclusion": "failure"}
    with pytest.raises(SystemExit):
        _run_main(monkeypatch, tmp_path, [_entry()], QUARANTINED_LOG, green_runs=red_green)
    assert "not a completed first-attempt success" in capsys.readouterr().out
    assert hook.hits == []


def test_entry_only_after_a_green_run_on_the_same_tree(monkeypatch, tmp_path, capsys, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    # This commit admits the entry, but its content differs from the green tree.
    with pytest.raises(SystemExit):
        _run_main(monkeypatch, tmp_path, [_entry()], QUARANTINED_LOG,
                  changed=[gate.QUARANTINE_REPO_PATH], same_tree=False)
    assert "same tree" in capsys.readouterr().out
    assert hook.hits == []
    # The same admission on the same tree is admissible and the flake is advisory.
    assert _run_main(monkeypatch, tmp_path, [_entry()], QUARANTINED_LOG,
                     changed=[gate.QUARANTINE_REPO_PATH], same_tree=True) == 0
    assert len(hook.hits) == 1


def test_a_cancelled_run_is_never_excused(monkeypatch, tmp_path, hook):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    runs = _runs(android_conclusion="cancelled")
    assert _run_main(monkeypatch, tmp_path, [_entry()], QUARANTINED_LOG, runs=runs) == 1
    assert hook.hits == []
