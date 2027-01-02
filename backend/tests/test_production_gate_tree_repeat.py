"""A green on content that already went red is not a fresh green.

On 2 January 2027 the gate on merge commit 2f69147a went red on a real Android unit test failure.
Nothing in the gate would have stopped a later commit carrying the same content from earning its
own first-attempt runs and printing the same PASSED line: the gate judged only the commit in front
of it. The rule these cases pin:

  * before PASSED is printed, the gate compares the commit's content with the commits reachable
    from it, nearest first, up to TREE_MATCH_DEPTH of them, over the files the required workflows
    read - so a README-only commit or a revert-and-reapply cannot walk past a red ancestor;
  * the ancestor's red is classified by its log signature. A shape where the run never reached a
    verdict about our code (an unresolvable plugin or dependency, a runner problem, a rate limit)
    makes the repeat legitimate, and the verdict line names it inside the sentence people copy;
  * a real test failure is refused: no deploy hook, and the line names the assertion being
    repeated. An unrecognised signature fails closed the same way, so the list of known
    infrastructure shapes cannot become the next softener;
  * with no such ancestor the output is byte-identical to what the gate printed before the rule.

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
os.environ.setdefault("GITHUB_SHA", "4" * 40)
os.environ.setdefault("GITHUB_RUN_ID", "999999")
os.environ.setdefault("GITHUB_TOKEN", "test-placeholder")

import production_gate as gate  # noqa: E402

ANCESTOR = "3b38218" + "0" * 33
# Captured before any test stubs it, for the case that has to exercise the real ordering logic.
REAL_FAILING_CHECK_CLASSIFICATION = gate.failing_check_classification
OLDER = "b175cfb" + "0" * 33

# The real failure of 2 January 2027, cut to the lines that matter.
REAL_TEST_FAILURE = """\
> Task :app:testDebugUnitTest

LearnProgressCopyTest > successfulProgressLoadOpensALessonWithoutTheFailureNotice FAILED
    java.util.ConcurrentModificationException at LearnProgressCopyTest.kt:322

104 tests completed, 1 failed

> Task :app:testDebugUnitTest FAILED
"""

HILT_PLUGIN_LOG = """\
* What went wrong:
A problem occurred configuring project ':app'.
> org.gradle.api.plugins.UnknownPluginException: Plugin [id: 'com.google.dagger.hilt.android'] was not found
"""

DEPENDENCY_LOG = """\
* What went wrong:
Could not resolve all files for configuration ':app:debugRuntimeClasspath'.
"""

RUNNER_LOG = """\
The runner has received a shutdown signal. This can happen when the runner service is stopped, or a manually started runner is canceled.
"""

RATE_LIMIT_LOG = """\
##[error]API rate limit exceeded for installation ID 12345678.
"""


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


def _green_checks():
    checks = [
        {"name": name, "status": "completed", "conclusion": "success"}
        for name in gate.EXPECTED_GATES
    ]
    checks.append({"name": "production gate", "status": "completed", "conclusion": "success"})
    return checks


def _red_run(name="acceptance", run_id=555):
    return {
        "id": run_id,
        "name": name,
        "status": "completed",
        "conclusion": "failure",
        "run_attempt": 1,
    }


def _drive(monkeypatch, hook, ancestors, red, changed, log):
    monkeypatch.setenv(gate.DEPLOY_HOOK_ENV, hook.url)
    monkeypatch.setattr(gate, "run_local_checks", lambda: None)
    monkeypatch.setattr(gate, "runs_for_commit", _green_runs)
    monkeypatch.setattr(gate, "checks_for_commit", _green_checks)
    monkeypatch.setattr(gate, "backend_touched", lambda: False)
    monkeypatch.setattr(gate, "main_head_sha", lambda: gate.SHA)
    monkeypatch.setattr(gate, "recent_ancestors", lambda: ancestors)
    monkeypatch.setattr(gate, "red_required_runs", lambda sha: red.get(sha, []))
    monkeypatch.setattr(gate, "content_changed", lambda base, head: changed.get(base, True))
    def classify(_run):
        kind, detail = gate.classify_failure(log)
        return "Android unit tests (chunk 0 of 4)", kind, detail

    monkeypatch.setattr(gate, "failing_check_classification", classify)


# --------------------------------------------------------------------------------------------
# The signature classifier.
# --------------------------------------------------------------------------------------------


@pytest.mark.parametrize(
    "log, named",
    [
        (HILT_PLUGIN_LOG, "UnknownPluginException"),
        (DEPENDENCY_LOG, "Could not resolve all files for configuration"),
        (RUNNER_LOG, "runner was shut down"),
        (RATE_LIMIT_LOG, "rate limit"),
    ],
)
def test_each_infrastructure_shape_is_classified_and_named(log, named):
    kind, detail = gate.classify_failure(log)
    assert kind == "infrastructure", (log, kind)
    assert named in detail


def test_a_real_test_failure_is_a_test_and_never_infrastructure():
    # The exact shape that turned 2f69147a red. It must never be read as a repeatable build problem.
    kind, detail = gate.classify_failure(REAL_TEST_FAILURE)
    assert kind == "test"
    assert "successfulProgressLoadOpensALessonWithoutTheFailureNotice" in detail
    assert "ConcurrentModificationException" in detail


def test_a_log_with_both_shapes_is_refused_as_a_test():
    # A dependency problem somewhere in the log does not excuse a test that ran and failed: the
    # refusal direction is the safe one.
    kind, _ = gate.classify_failure(REAL_TEST_FAILURE + HILT_PLUGIN_LOG)
    assert kind == "test"


@pytest.mark.parametrize(
    "log",
    [
        None,
        "",
        "Something went wrong that this gate has never seen before.",
        "2027-01-02T09:00:00Z ##[error]Process completed with exit code 1.",
    ],
)
def test_an_unrecognised_or_missing_log_fails_closed(log):
    kind, detail = gate.classify_failure(log)
    assert kind == "unknown"
    assert detail


TIMESTAMPED_TEST_FAILURE = """\
2027-01-02T09:32:50.3682539Z > Task :app:testDebugUnitTest
2027-01-02T09:32:50.4633540Z LearnProgressCopyTest > successfulProgressLoadOpensALessonWithoutTheFailureNotice FAILED
2027-01-02T09:32:50.4659542Z     java.util.ConcurrentModificationException at LearnProgressCopyTest.kt:322
2027-01-02T09:33:55.3615715Z 104 tests completed, 1 failed
2027-01-02T09:33:55.4631066Z > Task :app:testDebugUnitTest FAILED
"""


def test_the_named_test_survives_the_timestamp_every_log_line_carries():
    # A downloaded job log prefixes every line, which is why the first cut of this classifier read
    # the real failure as an anonymous summary. The name and the exception must both come out.
    kind, detail = gate.classify_failure(TIMESTAMPED_TEST_FAILURE)
    assert kind == "test"
    assert "successfulProgressLoadOpensALessonWithoutTheFailureNotice" in detail
    assert "ConcurrentModificationException" in detail


def test_a_pytest_failure_is_a_test():
    kind, detail = gate.classify_failure("FAILED backend/tests/test_x.py::test_y - AssertionError: 3 != 4")
    assert kind == "test"
    assert "test_y" in detail


def test_the_log_redirect_is_followed_and_the_token_stays_behind(monkeypatch):
    # GitHub answers a job-log read with a redirect to a storage host holding a signed URL. urllib
    # carries our Authorization header along by default, and that host answers 401 when it arrives:
    # the first version of this reader could not read the very log the rule was written for.
    seen = {}

    class _Storage(http.server.BaseHTTPRequestHandler):
        def do_GET(self):  # noqa: N802 - http.server's name
            seen["authorization"] = self.headers.get("Authorization")
            self.send_response(200)
            self.end_headers()
            self.wfile.write(REAL_TEST_FAILURE.encode())

        def log_message(self, *args):
            pass

    class _GitHub(http.server.BaseHTTPRequestHandler):
        def do_GET(self):  # noqa: N802 - http.server's name
            self.send_response(302)
            self.send_header("Location", f"http://127.0.0.1:{storage.server_address[1]}/log")
            self.end_headers()

        def log_message(self, *args):
            pass

    servers = []
    threads = []
    try:
        for handler in (_Storage, _GitHub):
            server = http.server.HTTPServer(("127.0.0.1", 0), handler)
            servers.append(server)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            threads.append(thread)
            if handler is _Storage:
                storage = server
            else:
                github = server
        monkeypatch.setattr(gate, "API", f"http://127.0.0.1:{github.server_address[1]}")
        log = gate.fetch_text_or_none("/repos/x/actions/jobs/1/logs")
    finally:
        for server in servers:
            server.shutdown()
            server.server_close()
        for thread in threads:
            thread.join(timeout=5)
    assert log == REAL_TEST_FAILURE
    assert seen["authorization"] is None


def _jobs(*specs):
    """A run's job list: (id, name, conclusion) triples, in the order GitHub lists them."""
    return [
        {"id": job_id, "name": name, "conclusion": conclusion, "status": "completed"}
        for job_id, name, conclusion in specs
    ]


def test_a_summary_job_before_the_real_one_does_not_hide_an_infrastructure_red(monkeypatch):
    # The shape that made the first version close the hatch: the run's own gate job fails first and
    # its log carries no signature, while the job that broke - with the signature - comes later.
    jobs = _jobs(
        (1, "gate (acceptance)", "failure"),
        (2, "Backend suite", "success"),
        (3, "Android unit tests (chunk 0 of 4)", "failure"),
    )
    logs = {1: "##[error]check gate (acceptance) concluded failure", 3: HILT_PLUGIN_LOG}
    monkeypatch.setattr(gate, "get_pages", lambda path, key, max_pages=5: jobs)
    monkeypatch.setattr(gate, "fetch_text_or_none", lambda path: logs.get(int(path.rstrip("/logs").rsplit("/", 1)[1])))
    check, kind, detail = gate.failing_check_classification({"id": 9})
    assert kind == "infrastructure", (kind, detail)
    assert check == "Android unit tests (chunk 0 of 4)"
    assert "UnknownPluginException" in detail


def test_a_summary_job_before_the_real_one_still_refuses_a_real_test_failure(monkeypatch):
    jobs = _jobs(
        (1, "gate (acceptance)", "failure"),
        (2, "Android unit tests (chunk 0 of 4)", "failure"),
    )
    logs = {1: "##[error]check gate (acceptance) concluded failure", 2: REAL_TEST_FAILURE}
    monkeypatch.setattr(gate, "get_pages", lambda path, key, max_pages=5: jobs)
    monkeypatch.setattr(gate, "fetch_text_or_none", lambda path: logs.get(int(path.rstrip("/logs").rsplit("/", 1)[1])))
    check, kind, detail = gate.failing_check_classification({"id": 9})
    assert kind == "test"
    assert check == "Android unit tests (chunk 0 of 4)"
    assert "successfulProgressLoadOpensALessonWithoutTheFailureNotice" in detail


def test_a_mixed_run_refuses_on_the_test_wherever_the_infrastructure_failure_sits(monkeypatch, capsys, hook):
    # Precedence is across the run, not per job. The dependency failure comes first in the listing
    # and a real assertion after it: if the first job that classifies decided, this run would read
    # as infrastructure and content that failed a real test would be let through on a repeat.
    jobs = _jobs(
        (1, "Android unit tests (chunk 1 of 4)", "failure"),
        (2, "gate (acceptance)", "failure"),
        (3, "Android unit tests (chunk 0 of 4)", "failure"),
    )
    logs = {
        1: DEPENDENCY_LOG,
        2: "##[error]check gate (acceptance) concluded failure",
        3: REAL_TEST_FAILURE,
    }
    monkeypatch.setattr(gate, "get_pages", lambda path, key, max_pages=5: jobs)
    monkeypatch.setattr(gate, "fetch_text_or_none", lambda path: logs.get(int(path.rstrip("/logs").rsplit("/", 1)[1])))
    check, kind, detail = gate.failing_check_classification({"id": 9})
    assert kind == "test", (kind, detail)
    assert check == "Android unit tests (chunk 0 of 4)"
    assert "successfulProgressLoadOpensALessonWithoutTheFailureNotice" in detail

    # And the run it feeds: the repeat is refused, the test is named, and the hook is never called.
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {ANCESTOR: [_red_run()]}, {ANCESTOR: False}, "")
    monkeypatch.setattr(gate, "get_pages", lambda path, key, max_pages=5: jobs)
    monkeypatch.setattr(gate, "fetch_text_or_none", lambda path: logs.get(int(path.rstrip("/logs").rsplit("/", 1)[1])))
    monkeypatch.setattr(gate, "failing_check_classification", REAL_FAILING_CHECK_CLASSIFICATION)
    assert gate.main() == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert "successfulProgressLoadOpensALessonWithoutTheFailureNotice" in out
    assert hook.hits == []


def test_a_run_where_no_failing_job_carries_a_signature_still_fails_closed(monkeypatch):
    jobs = _jobs((1, "gate (acceptance)", "failure"), (2, "gate (Android)", "failure"))
    monkeypatch.setattr(gate, "get_pages", lambda path, key, max_pages=5: jobs)
    monkeypatch.setattr(gate, "fetch_text_or_none", lambda path: "##[error]check gate concluded failure")
    check, kind, detail = gate.failing_check_classification({"id": 9})
    assert kind == "unknown"
    assert check == "gate (acceptance)"
    assert detail


def test_a_repeat_whose_summary_job_comes_first_still_passes_with_the_caveat(monkeypatch, capsys, hook):
    # End to end through main(): the first failing job is the summary, the signature sits in the
    # job behind it, and the repeat is legitimate, so the commit deploys with the caveat named.
    jobs = _jobs((1, "gate (acceptance)", "failure"), (2, "Android unit tests (chunk 0 of 4)", "failure"))
    logs = {1: "##[error]check gate (acceptance) concluded failure", 2: HILT_PLUGIN_LOG}
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {ANCESTOR: [_red_run()]}, {ANCESTOR: False}, "")
    monkeypatch.setattr(gate, "get_pages", lambda path, key, max_pages=5: jobs)
    monkeypatch.setattr(gate, "fetch_text_or_none", lambda path: logs.get(int(path.rstrip("/logs").rsplit("/", 1)[1])))
    # Undo the helper's stub so the real ordering logic runs.
    monkeypatch.setattr(gate, "failing_check_classification", REAL_FAILING_CHECK_CLASSIFICATION)
    assert gate.main() == 0
    out = capsys.readouterr().out
    assert "infrastructure - a Gradle plugin could not be resolved" in out
    assert len(hook.hits) == 1


# --------------------------------------------------------------------------------------------
# The verdict line.
# --------------------------------------------------------------------------------------------


def test_a_repeat_of_an_infrastructure_red_names_it_on_the_passed_line(monkeypatch, capsys, hook):
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {ANCESTOR: [_red_run()]}, {ANCESTOR: False}, HILT_PLUGIN_LOG)
    assert gate.main() == 0
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: PASSED" in out
    expected = (
        f"PRODUCTION GATE: PASSED - {len(_green_checks())} checks green on {gate.SHA}"
        f" (tree identical to {ANCESTOR[:8]}, which failed Android unit tests (chunk 0 of 4) in"
        " acceptance: infrastructure - a Gradle plugin could not be resolved (UnknownPluginException))"
    )
    assert expected in out
    # The repeat is legitimate, so it still deploys.
    assert len(hook.hits) == 1


def test_a_repeat_of_a_real_test_failure_is_refused_and_never_deploys(monkeypatch, capsys, hook):
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {ANCESTOR: [_red_run()]}, {ANCESTOR: False}, REAL_TEST_FAILURE)
    assert gate.main() == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert "A green on identical content is not a pass" in out
    assert "successfulProgressLoadOpensALessonWithoutTheFailureNotice" in out
    assert ANCESTOR[:8] in out
    assert "PASSED" not in out
    assert hook.hits == []


def test_an_unclassifiable_ancestor_red_fails_closed(monkeypatch, capsys, hook):
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {ANCESTOR: [_red_run()]}, {ANCESTOR: False}, "odd output")
    assert gate.main() == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert "fails closed" in out
    assert hook.hits == []


def test_an_unreadable_comparison_fails_closed(monkeypatch, capsys, hook):
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {ANCESTOR: [_red_run()]}, {ANCESTOR: None}, HILT_PLUGIN_LOG)
    assert gate.main() == 1
    out = capsys.readouterr().out
    assert "PRODUCTION GATE: FAILED" in out
    assert "could not be compared" in out
    assert hook.hits == []


def test_a_nearer_ancestor_whose_content_differs_is_skipped(monkeypatch, capsys, hook):
    # The nearest red ancestor changed content, so it says nothing about this commit. The one
    # behind it carries the same content and is the one the verdict line names.
    _drive(
        monkeypatch,
        hook,
        [{"sha": ANCESTOR}, {"sha": OLDER}],
        {ANCESTOR: [_red_run()], OLDER: [_red_run(name="Android", run_id=556)]},
        {ANCESTOR: True, OLDER: False},
        DEPENDENCY_LOG,
    )
    assert gate.main() == 0
    out = capsys.readouterr().out
    assert f"tree identical to {OLDER[:8]}" in out
    assert f"tree identical to {ANCESTOR[:8]}" not in out


def test_no_identical_red_ancestor_leaves_the_passed_line_byte_identical(monkeypatch, capsys, hook):
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {}, {ANCESTOR: False}, REAL_TEST_FAILURE)
    assert gate.main() == 0
    out = capsys.readouterr().out
    assert f"PRODUCTION GATE: PASSED - {len(_green_checks())} checks green on {gate.SHA}\n" in out
    assert "tree identical" not in out
    assert len(hook.hits) == 1


def test_a_green_ancestor_is_not_a_reason_to_say_anything(monkeypatch, capsys, hook):
    # red_required_runs answers only red runs, so an ancestor with nothing red is an empty list.
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {ANCESTOR: []}, {ANCESTOR: False}, REAL_TEST_FAILURE)
    assert gate.main() == 0
    out = capsys.readouterr().out
    assert "tree identical" not in out


def test_the_caveat_and_a_skipped_deploy_both_appear(monkeypatch, capsys, hook):
    newer = "f" * 40
    _drive(monkeypatch, hook, [{"sha": ANCESTOR}], {ANCESTOR: [_red_run()]}, {ANCESTOR: False}, HILT_PLUGIN_LOG)
    # main moved on after this gate started, so the deploy is skipped as well as caveated.
    monkeypatch.setattr(gate, "main_head_sha", lambda: newer)
    assert gate.main() == 0
    out = capsys.readouterr().out
    assert f"PRODUCTION GATE: PASSED (deploy skipped, main is now {newer}) - " in out
    assert f"(tree identical to {ANCESTOR[:8]}, which failed " in out
    assert hook.hits == []


# --------------------------------------------------------------------------------------------
# The comparison and the bound.
# --------------------------------------------------------------------------------------------


@pytest.mark.parametrize(
    "files, expected",
    [
        ([{"filename": "README.md"}, {"filename": "docs/plan.md"}, {"filename": "qa/acceptance/1/a.png"}], False),
        ([{"filename": "android/app/src/main/WorkHome.kt"}], True),
        ([{"filename": "backend/app/routers/interview.py"}], True),
        ([{"filename": "README.md"}, {"filename": "scripts/production_gate.py"}], True),
    ],
)
def test_the_comparison_ignores_changes_no_workflow_reads(monkeypatch, files, expected):
    monkeypatch.setattr(gate, "read_or_none", lambda path: {"status": "ahead", "files": files})
    assert gate.content_changed(ANCESTOR, gate.SHA) is expected


@pytest.mark.parametrize(
    "payload",
    [
        None,
        {},
        {"status": "ahead"},
        {"status": "ahead", "files": "README.md"},
        {"status": "ahead", "files": ["README.md"]},
        {"status": "ahead", "files": [{"path": "README.md"}]},
        {"status": "ahead", "files": [{"filename": "x"} for _ in range(gate.TREE_MATCH_MAX_FILES)]},
    ],
)
def test_the_comparison_answers_cannot_tell_for_anything_it_cannot_read(monkeypatch, payload):
    monkeypatch.setattr(gate, "read_or_none", lambda path: payload)
    assert gate.content_changed(ANCESTOR, gate.SHA) is None


def test_a_compare_that_reports_identical_content_is_not_a_difference(monkeypatch):
    monkeypatch.setattr(gate, "read_or_none", lambda path: {"status": "identical"})
    assert gate.content_changed(ANCESTOR, gate.SHA) is False


def test_recent_ancestors_stops_at_the_stated_bound(monkeypatch):
    history = [{"sha": gate.SHA}] + [{"sha": f"{index:040x}"} for index in range(40)]
    monkeypatch.setattr(gate, "get_json", lambda path: history)
    ancestors = gate.recent_ancestors()
    assert len(ancestors) == gate.TREE_MATCH_DEPTH
    assert gate.SHA not in [entry["sha"] for entry in ancestors]
    assert ancestors[0]["sha"] == history[1]["sha"]


def test_red_required_runs_ignores_green_pending_and_unrequired_runs(monkeypatch):
    runs = [
        {"head_sha": ANCESTOR, "name": "CI", "status": "completed", "conclusion": "success"},
        {"head_sha": ANCESTOR, "name": "Android", "status": "in_progress", "conclusion": None},
        {"head_sha": ANCESTOR, "name": "acceptance", "status": "completed", "conclusion": "failure"},
        {"head_sha": ANCESTOR, "name": "AI end to end", "status": "completed", "conclusion": "failure"},
        {"head_sha": "9" * 40, "name": "acceptance", "status": "completed", "conclusion": "failure"},
    ]
    monkeypatch.setattr(gate, "get_pages", lambda path, key, max_pages=5: runs)
    assert [run["name"] for run in gate.red_required_runs(ANCESTOR)] == ["acceptance"]
