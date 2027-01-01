#!/usr/bin/env python3
"""The gate a main commit must pass before Render may deploy it.

Run by .github/workflows/production-gate.yml on every push to main. Render's own auto-deploy
treats a skipped, neutral or cancelled check as passing, so Render is not the gate. This is:

  * every workflow run that exists for this commit must finish before the commit is judged, and
    every workflow that must run for a commit on main must have a completed run whose conclusion
    is success (a workflow that never ran is a failure, not a pass);
  * every per-workflow gate job must be present on the commit and successful (a gate check that
    disappears is a failure, not a pass);
  * every workflow run for this commit must be on its first attempt (run_attempt 1): a result
    reached only after a re-run is not a first-attempt pass, and a rerun does not turn an earlier
    failure green, so a commit whose runs needed a rerun does not deploy. The remedy is a new
    commit with fresh first-attempt runs, never re-running a red job until it turns green;
  * every check run on the commit must be success, except the named entries in ALLOWED_SKIPS,
    which may be skipped or neutral only when their workflow run finished green.

Before it looks at GitHub at all, it runs the wiring check and the softener guard in process,
not as separate workflow steps: a step can be softened with "|| true" or deleted, and a call inside
this process cannot be edited from a workflow line.

What this gate does when it passes, and what it does not:

  * it starts the deploy. When every assertion above has passed, it calls the Render deploy hook
    named by RENDER_DEPLOY_HOOK_URL and prints the status the hook answered. It is the only thing
    that acts on the verdict, it sits after every assertion, and no failure can reach it. The URL
    is a repository secret because Render's hook carries its own token in its path; it is never
    printed and never put in an error message. A missing hook fails the gate: a gate that prints
    PASSED and deploys nothing is the same lie as one that passes a red commit;
  * it does not deploy a commit main has moved past. Before calling the hook it reads main's head
    and skips, saying so, when the head is not the commit it judged: two merges in quick
    succession would otherwise deploy backwards;
  * it does not verify the deploy, and it cannot name the commit the deploy will build. A Render
    deploy hook builds whatever main's head is when the build starts: the request carries no sha.
    Reading the head just before the call narrows that to the gap between the read and Render
    fetching the commit, which is small and not zero, and a queued build makes it wider. So the
    gate requests a deploy of main, and in the ordinary case that is the commit it judged; it is
    not a promise about which commit a queued build picks up. A request to build is not a build
    either: if Render's build fails, this gate is still green and production is stale. Confirming
    that production serves the commit stays a separate check on purpose, so that Render's uptime
    never becomes part of the required set.

The floor that leaves, stated rather than implied: the single step that runs this file could still
be neutered, or this file itself edited to skip its checks. A third way out, and the reason the
attempt check is not total: a run can be deleted by someone with admin, which removes it from the
listing this gate reads, so deleting a red run and dispatching a fresh one leaves attempt 1 with a
green conclusion. No script can prevent any of that, because the thing that would have to be trusted
is the same workflow being checked. The last line of defence is review of every workflow change plus
branch protection on main.

What this gate is measuring, and what it deliberately is not:

  * the required set is our code and our app's behaviour. The acceptance gate grades its writing
    check with a scripted stand-in (scripts/stub_ai_provider.py) rather than a real provider, so a
    provider outage cannot turn a commit red, and the app's own handling of a provider failure is
    tested on a device instead of being reported as a broken gate;
  * third-party uptime lives outside the required set. The real provider is checked by the live AI
    checks (.github/workflows/ai-e2e.yml), which are scheduled and on demand, are loud when red, and
    are not in EXPECTED_WORKFLOWS. A red live check is stop-the-line for a human, not a retry: it is
    the only thing that proves the real model still answers our prompt with a payload we accept, so
    re-running it until it goes green would throw away the one signal it carries;
  * one external dependency remains inside the required set and is named rather than hidden: the
    emulator gate signs in against the live Supabase project and the backend verifies the token
    against that project's JWKS. Removing it is a separate change with its own review;
  * the residual, stated plainly: a scripted grader proves our handling of a shape we chose. It will
    not notice the real model drifting away from that shape. Only the live check does.

If the API cannot be read, the gate fails. It never passes on an error.
"""

from __future__ import annotations

import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

import production_guard
import workflow_gate_wiring

API = "https://api.github.com"
REPO = os.environ["GITHUB_REPOSITORY"]
SHA = os.environ["GITHUB_SHA"]
RUN_ID = os.environ.get("GITHUB_RUN_ID", "")
TOKEN = os.environ["GITHUB_TOKEN"]

# Workflows that must run for every commit on main. ai-e2e is deliberately absent from this list:
# it is path-filtered and spends the daily provider allowance. When it does run, it is waited for
# like any other run, and a failure in it still fails this gate.
EXPECTED_WORKFLOWS = ["CI", "Android", "Android emulator gate", "acceptance"]

# The last job of each of those workflows. Each fails unless every job in its workflow succeeded.
EXPECTED_GATES = ["gate (CI)", "gate (Android)", "gate (emulator)", "gate (acceptance)"]

# The only checks allowed to be skipped or neutral, and only when their workflow run is green.
# ai-e2e skips its gate job on a push by design; that job is the single case. Everything else on
# the commit, including a third-party check that reports neutral, must be success.
ALLOWED_SKIPS = {"AI gate (free checks + interview grade)"}

POLL_SECONDS = int(os.environ.get("POLL_SECONDS", "30"))
MISSING_GRACE_SECONDS = int(os.environ.get("MISSING_GRACE_SECONDS", "300"))
# Acceptance alone took about 22 minutes and the slowest workflow can run for an hour, so the cap
# leaves room for a slow queue day. It still fails safe: a timeout never deploys.
MAX_WAIT_SECONDS = int(os.environ.get("MAX_WAIT_SECONDS", "5400"))

# The deploy hook is the only thing that starts a deploy, and it is a repository secret because
# Render's hook URL carries its own token in its path. It is never printed, never put in an
# exception message, and never written down in this file or anywhere else in the repo.
DEPLOY_HOOK_ENV = "RENDER_DEPLOY_HOOK_URL"
DEPLOY_HOOK_TIMEOUT_SECONDS = int(os.environ.get("DEPLOY_HOOK_TIMEOUT_SECONDS", "30"))


def fail(message: str) -> None:
    print(f"::error::{message}")
    print(f"PRODUCTION GATE: FAILED - {message}")
    raise SystemExit(1)


def get(path: str) -> dict:
    request = urllib.request.Request(
        API + path,
        headers={
            "Authorization": f"Bearer {TOKEN}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "production-gate",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        body = error.read().decode("utf-8", "replace")[:300]
        fail(f"GitHub API {path} returned {error.code}: {body}")
    except Exception as error:  # noqa: BLE001 - any read failure must fail the gate
        fail(f"GitHub API {path} could not be read: {error}")
    raise AssertionError("unreachable")


def get_pages(path: str, key: str, max_pages: int = 5) -> list:
    items: list = []
    for page in range(1, max_pages + 1):
        separator = "&" if "?" in path else "?"
        payload = get(f"{path}{separator}per_page=100&page={page}")
        batch = payload.get(key) or []
        items.extend(batch)
        if len(batch) < 100:
            break
    return items


def main_head_sha() -> str:
    """The commit main points at right now. A read failure fails the gate, as every read does."""
    return get(f"/repos/{REPO}/git/ref/heads/main")["object"]["sha"]


def trigger_deploy() -> str:
    """Ask Render to deploy main. Reached only after every assertion in main() has passed.

    Returns a short note when the deploy was skipped, and an empty string when it was requested,
    so the caller's final line can say which of the two happened: PASSED alone must not be read as
    "deployed".

    Three things this deliberately does not do: it does not run on a failed gate (it is
    unreachable there), it does not deploy a commit that main has already moved past, and it
    does not treat a missing hook as a pass. A gate that prints PASSED and deploys nothing is
    the same lie as a gate that passes a red commit.
    """
    hook = os.environ.get(DEPLOY_HOOK_ENV, "").strip()
    if not hook:
        fail(
            "the commit is green but no deploy hook is configured: "
            + DEPLOY_HOOK_ENV
            + " is not set, so nothing would have deployed. A gate that passes and deploys nothing"
            " is not a gate."
        )
    head = main_head_sha()
    if head != SHA:
        note = f"deploy skipped, main is now {head}"
        print(f"{note}: this gate judged {SHA}, and a newer commit owns the deploy")
        return note
    request = urllib.request.Request(hook, data=b"", method="POST")
    try:
        with urllib.request.urlopen(request, timeout=DEPLOY_HOOK_TIMEOUT_SECONDS) as response:
            code = response.status
    except urllib.error.HTTPError as error:
        # Only the status and the reason phrase: the URL in the exception carries the token.
        fail(f"the deploy hook returned {error.code} ({error.reason}); production was not started")
    except Exception as error:  # noqa: BLE001 - any failure to ask must fail the gate
        # The exception type only. Some exception messages quote the request URL.
        fail(
            "the deploy hook could not be reached ("
            + type(error).__name__
            + "); production was not started"
        )
    print(f"deploy requested: the hook answered {code}")
    return ""


def runs_for_commit() -> list:
    runs = get_pages(f"/repos/{REPO}/actions/runs?head_sha={SHA}", "workflow_runs")
    return [run for run in runs if run.get("head_sha") == SHA]


def latest_run_by_name(runs: list) -> dict:
    latest: dict = {}
    for run in runs:
        name = run.get("name") or ""
        previous = latest.get(name)
        if previous is None or (run.get("created_at") or "") > (previous.get("created_at") or ""):
            latest[name] = run
    return latest


def other_runs(runs: list, expected_ids: set) -> list:
    """Every run for this commit except this gate's own and the expected workflows.

    The expected workflows are already reported as "waiting on" by name, and listing them a second
    time from the general set printed "waiting on: acceptance, acceptance (in_progress)", which read
    like a bug in the gate rather than like one workflow that had not finished.
    """
    return [run for run in runs
            if str(run.get("id")) != RUN_ID and run.get("id") not in expected_ids]


def rerun_problems(runs: list, own_run_id: str | None = None) -> list[str]:
    """Fail any run for this commit that is not on its first attempt.

    GitHub increments a workflow run's run_attempt when jobs in it are re-run, and the check
    list then shows only the latest check under each name, so a job that failed first and passed
    on the rerun reads exactly like a job that passed first time. The attempt number is the one
    place that history survives, so it is judged here: every run for this commit except this
    gate's own must report attempt 1, including a run a later fresh run superseded, because a
    rerun anywhere on the commit is the history being refused. This gate's own run is excluded
    because it judges the others and does not rely on itself; re-running it re-judges the same
    evidence and cannot launder a rerun elsewhere, which still fails here. A missing or unusable
    attempt fails closed rather than being assumed to be a first attempt.
    """
    own = RUN_ID if own_run_id is None else own_run_id
    problems: list[str] = []
    for run in runs:
        if own and str(run.get("id")) == str(own):
            continue
        name = run.get("name") or "unnamed workflow"
        attempt = run.get("run_attempt")
        if isinstance(attempt, bool) or not isinstance(attempt, int) or attempt < 1:
            problems.append(
                f"workflow {name} does not report a usable run_attempt ({attempt!r}); "
                "the gate fails closed rather than assume a first attempt"
            )
        elif attempt > 1:
            problems.append(
                f"workflow {name} is on attempt {attempt}, not its first, so its result is not "
                "a first-attempt pass and a rerun does not turn an earlier failure green; "
                "this commit does not deploy, a new commit with fresh runs is the remedy"
            )
    return problems


def checks_for_commit() -> list:
    checks = get_pages(f"/repos/{REPO}/commits/{SHA}/check-runs?filter=all", "check_runs")
    mine = f"/actions/runs/{RUN_ID}" if RUN_ID else None
    latest: dict = {}
    for check in checks:
        if mine and mine in (check.get("details_url") or ""):
            continue  # this gate does not judge itself
        name = check.get("name") or ""
        previous = latest.get(name)
        if previous is None or (check.get("started_at") or "") > (previous.get("started_at") or ""):
            latest[name] = check
    return list(latest.values())


def run_local_checks() -> None:
    problems = workflow_gate_wiring.collect() + production_guard.collect()
    if problems:
        for problem in problems:
            print(f"::error::{problem}")
        fail("the tree softens or unwires a check on the path to production")
    print("wiring and softener guard: clean (run in process)")


def main() -> int:
    started = time.time()
    print(f"production gate: commit {SHA} in {REPO}")
    run_local_checks()

    while True:
        all_runs = runs_for_commit()
        by_name = latest_run_by_name(all_runs)
        missing_expected = [name for name in EXPECTED_WORKFLOWS if name not in by_name]
        pending_expected = [
            name for name in EXPECTED_WORKFLOWS
            if name in by_name and by_name[name].get("status") != "completed"
        ]
        expected_ids = {by_name[name].get("id") for name in EXPECTED_WORKFLOWS if name in by_name}
        pending_others = [
            f"{run.get('name')} ({run.get('status')})"
            for run in other_runs(all_runs, expected_ids)
            if run.get("status") != "completed"
        ]
        if not pending_expected and not pending_others and not missing_expected:
            break
        elapsed = time.time() - started
        if missing_expected and elapsed > MISSING_GRACE_SECONDS:
            fail(
                "no run at all for this commit from: "
                + ", ".join(missing_expected)
                + " (a workflow that does not run is a failure, not a pass)"
            )
        if elapsed > MAX_WAIT_SECONDS:
            waiting = pending_expected + pending_others + [f"{name} (no run)" for name in missing_expected]
            fail("timed out after " + str(MAX_WAIT_SECONDS) + "s waiting for: " + ", ".join(waiting))
        waiting = pending_expected + pending_others + [f"{name} (no run)" for name in missing_expected]
        print(f"waiting on: {', '.join(waiting)}")
        time.sleep(POLL_SECONDS)

    problems: list[str] = rerun_problems(all_runs)

    for name in EXPECTED_WORKFLOWS:
        run = by_name[name]
        print(
            f"workflow {name}: {run.get('status')}/{run.get('conclusion')} "
            f"attempt {run.get('run_attempt')} ({run.get('html_url')})"
        )
        if run.get("conclusion") != "success":
            problems.append(f"workflow {name} concluded {run.get('conclusion')}")

    checks = checks_for_commit()
    by_check_name = {check.get("name"): check for check in checks}
    for name in EXPECTED_GATES:
        check = by_check_name.get(name)
        if check is None:
            problems.append(f"gate check {name} is missing from this commit")
        elif check.get("status") != "completed" or check.get("conclusion") != "success":
            problems.append(f"gate check {name} is {check.get('status')}/{check.get('conclusion')}")

    runs_by_id = {run.get("id"): run for run in all_runs}
    for check in sorted(checks, key=lambda c: c.get("name") or ""):
        name = check.get("name")
        conclusion = check.get("conclusion")
        if check.get("status") != "completed":
            problems.append(f"check {name} never completed ({check.get('status')})")
            continue
        if conclusion == "success":
            continue
        run_id = None
        match = re.search(r"/actions/runs/(\d+)", check.get("details_url") or "")
        if match:
            run_id = int(match.group(1))
        run = runs_by_id.get(run_id)
        if name in ALLOWED_SKIPS and conclusion in ("skipped", "neutral") and run and run.get("conclusion") == "success":
            print(f"check {name}: {conclusion}, allowed by ALLOWED_SKIPS because {run.get('name')} finished green")
            continue
        problems.append(f"check {name} concluded {conclusion}")

    if problems:
        for problem in problems:
            print(f"::error::{problem}")
        print("PRODUCTION GATE: FAILED")
        for problem in problems:
            print(f"  - {problem}")
        return 1

    # Everything above judged the commit. This is the only line that acts on the verdict, and it
    # is unreachable when any problem was found: the branch above returns 1 first.
    deploy_note = trigger_deploy()

    # The verdict line carries the deploy outcome, because PASSED on its own would read as
    # "deployed" on a commit that deployed nothing. The exit code stays 0: the checks did pass.
    suffix = f" ({deploy_note})" if deploy_note else ""
    print(f"PRODUCTION GATE: PASSED{suffix} - {len(checks)} checks green on {SHA}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
