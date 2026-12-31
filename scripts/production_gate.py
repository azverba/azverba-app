#!/usr/bin/env python3
"""The gate a main commit must pass before Render may deploy it.

Run by .github/workflows/production-gate.yml on every push to main. Render's own auto-deploy
treats a skipped, neutral or cancelled check as passing, so Render is not the gate. This is:

  * every expected workflow must have a completed run for this exact commit, and its conclusion
    must be success (a workflow that never ran is a failure, not a pass);
  * every per-workflow gate job must be present on the commit and successful (a gate check that
    disappears is a failure, not a pass);
  * no check run on the commit may end in anything other than success.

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

API = "https://api.github.com"
REPO = os.environ["GITHUB_REPOSITORY"]
SHA = os.environ["GITHUB_SHA"]
RUN_ID = os.environ.get("GITHUB_RUN_ID", "")
TOKEN = os.environ["GITHUB_TOKEN"]

# Workflows that must run for every commit on main. ai-e2e is deliberately absent: it is
# path-filtered and spends the daily provider allowance. If it does run, a failure in it still
# fails this gate, because every check on the commit must be green.
EXPECTED_WORKFLOWS = ["CI", "Android", "Android emulator gate", "acceptance"]

# The last job of each of those workflows. Each fails unless every job in its workflow succeeded.
EXPECTED_GATES = ["gate (CI)", "gate (Android)", "gate (emulator)", "gate (acceptance)"]

POLL_SECONDS = int(os.environ.get("POLL_SECONDS", "30"))
MISSING_GRACE_SECONDS = int(os.environ.get("MISSING_GRACE_SECONDS", "300"))
MAX_WAIT_SECONDS = int(os.environ.get("MAX_WAIT_SECONDS", "2700"))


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


def describe(check: dict) -> str:
    return f"{check.get('status')}/{check.get('conclusion')}"


def main() -> int:
    started = time.time()
    print(f"production gate: commit {SHA} in {REPO}")

    while True:
        all_runs = runs_for_commit()
        runs = latest_run_by_name(all_runs)
        pending = [
            name
            for name in EXPECTED_WORKFLOWS
            if name not in runs or runs[name].get("status") != "completed"
        ]
        if not pending:
            break
        elapsed = time.time() - started
        absent = [name for name in EXPECTED_WORKFLOWS if name not in runs]
        if absent and elapsed > MISSING_GRACE_SECONDS:
            fail(
                "no run at all for this commit from: "
                + ", ".join(absent)
                + " (a workflow that does not run is a failure, not a pass)"
            )
        if elapsed > MAX_WAIT_SECONDS:
            fail("timed out waiting for: " + ", ".join(pending))
        print(f"waiting on: {', '.join(pending)}")
        time.sleep(POLL_SECONDS)

    problems: list[str] = []

    for name in EXPECTED_WORKFLOWS:
        run = runs[name]
        print(f"workflow {name}: {run.get('status')}/{run.get('conclusion')} ({run.get('html_url')})")
        if run.get("conclusion") != "success":
            problems.append(f"workflow {name} concluded {run.get('conclusion')}")

    checks = checks_for_commit()
    by_name = {check.get("name"): check for check in checks}
    for name in EXPECTED_GATES:
        check = by_name.get(name)
        if check is None:
            problems.append(f"gate check {name} is missing from this commit")
        elif check.get("status") != "completed" or check.get("conclusion") != "success":
            problems.append(f"gate check {name} is {describe(check)}")

    # A check belonging to a workflow that must gate production has to be success, full stop.
    # A check belonging to any other workflow may be skipped or neutral only when that whole
    # workflow run finished green (ai-e2e skips its gate job on a push by design). Everything
    # else, including a check whose workflow run cannot be resolved, has to be success.
    runs_by_id = {run.get("id"): run for run in all_runs}
    for check in sorted(checks, key=lambda c: c.get("name") or ""):
        name = check.get("name")
        run_id = None
        match = re.search(r"/actions/runs/(\d+)", check.get("details_url") or "")
        if match:
            run_id = int(match.group(1))
        run = runs_by_id.get(run_id)
        in_required = bool(run and (run.get("name") in EXPECTED_WORKFLOWS))
        conclusion = check.get("conclusion")
        if check.get("status") != "completed":
            problems.append(f"check {name} never completed ({check.get('status')})")
        elif conclusion == "success":
            continue
        elif (not in_required) and conclusion in ("skipped", "neutral") and run and run.get("conclusion") == "success":
            print(f"check {name}: {conclusion}, allowed because {run.get('name')} finished green")
        else:
            problems.append(f"check {name} concluded {conclusion}")

    if problems:
        for problem in problems:
            print(f"::error::{problem}")
        print("PRODUCTION GATE: FAILED")
        for problem in problems:
            print(f"  - {problem}")
        return 1

    print(f"PRODUCTION GATE: PASSED - {len(checks)} checks green on {SHA}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
