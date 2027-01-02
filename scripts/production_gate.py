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
    re-running it until it goes green would throw away the one signal it carries. Whether a red one
    blocks this gate depends on what the commit touched, and that rule is stated in full below; the
    rule does not change the instruction not to re-run it;
  * one external dependency remains inside the required set and is named rather than hidden: the
    emulator gate signs in against the live Supabase project and the backend verifies the token
    against that project's JWKS. Removing it is a separate change with its own review;
  * the residual, stated plainly: a scripted grader proves our handling of a shape we chose. It will
    not notice the real model drifting away from that shape. Only the live check does.

The live AI check: advisory unless the commit touches the backend.

This is a deliberate narrowing of the gate to the one external dependency, and it is written down
here rather than left to be inferred from the code:

  * the check named "AI gate (free checks + interview grade)" grades one real provider call. It
    tests the build production is serving at that moment, not the commit it is attached to: the
    workflow says so in its own annotation, and the gate reads that build's name in the log. So a
    red one is a statement about production and the provider, not about the commit being judged;
  * when the commit changed nothing under backend/, a red live AI check is reported here as a loud
    warning - a ::warning:: annotation and a plain line - and does not fail this gate. Nothing in an
    Android-only or workflow-only commit can change what the provider answers, and the provider's
    allowance is shared with the app itself, so failing such a commit on this check would stop a
    deploy for a reason the commit cannot fix and its author cannot see;
  * when the commit did change anything under backend/, which includes the AI modules, the live AI
    check stays required exactly as before: a red one fails this gate and nothing deploys;
  * "changed anything under backend/" is read from the commit's own changed files against its
    parent, through the GitHub API, never guessed. When that list cannot be read, when the commit
    has no parent to compare against, or when the list comes back at the API's 300-file cap, the
    gate cannot tell, so the live AI check stays required. An unreadable answer never turns a red
    into a green;
  * every other check keeps exactly the behaviour it had. A red one still fails this gate on a
    commit that touched nothing under backend/. The advisory rule names one check and no other.

A green on content that already went red is not a fresh green.

On 2 January 2027 a merge commit's gate went red on a real test failure (a
ConcurrentModificationException in an Android unit test). Any later commit carrying the same content
would have earned its own first-attempt runs and printed the same PASSED line, because this gate
judged only the commit in front of it. The rule that closes that hole:

  * before printing PASSED, the gate compares the commit's content with the commits reachable from
    it, nearest first, up to TREE_MATCH_DEPTH (20) of them. Content, not commit ids: the comparison
    is over the files the required workflows read, so a README-only commit, or a revert-and-reapply,
    cannot walk past a red ancestor by changing something no workflow opens;
  * when an ancestor's content is identical and that ancestor has a red required run, the failure
    is classified by its log signature. Every failing job in that run is read: the run's own gate
    job fails because another job broke and says nothing itself, so the first failing job is not
    necessarily the one that knows. The precedence is the same one a single log gets - a test
    signature anywhere in the run wins, then infrastructure, then unknown. The shapes where the
    run never reached a verdict about our code - a Gradle plugin or dependency that could not be resolved, a runner image or shutdown
    problem, a rate limit - make a repeat commit legitimate, and the gate says so by name in the
    verdict line itself: PASSED - N checks green on <sha> (tree identical to <ancestor>, which
    failed <check>: infrastructure - <shape>);
  * a real test or acceptance assertion failure is the opposite: identical content that failed is
    not made good by a later run, so the gate refuses it, names the assertion it is repeating, and
    never calls the deploy hook. A signature this gate does not recognise fails closed the same
    way, so the signature list cannot become the next softener;
  * with no tree-identical red ancestor the output is byte-identical to what it printed before this
    rule existed, and the extra reads are skipped when the commit is already red for its own
    reasons.

If the API cannot be read, the gate fails. It never passes on an error.

The test quarantine: a named flake may be advisory, never invisible.

Four Android tests failed in one night on commits unrelated to them, each costing a full commit
cycle, all from one family: fixed-time waits and races in shared lists. The harness half of the
fix removes the fixed waits. This half is the pressure valve for the next flake, bounded so it
cannot become a place failures go to be forgotten. The list is scripts/test-quarantine.json and
every rule below is enforced here, in the gate, not remembered by whoever edits the file:

  * at most QUARANTINE_CAP (5) entries. A sixth entry fails this gate whatever else is green.
    Widening the cap is a new written proposal and a new vote, not an edit to a constant;
  * every entry names the exact test ("Class > method"), an owner, the date it entered, an
    expiry date at most QUARANTINE_MAX_DAYS after entry, and green_sha: a commit whose required
    workflows all finished green on their first attempt. An entry missing any of these, with a
    duplicate test, or with a field this gate does not know, fails closed;
  * entry only after a green run on the same tree. When a commit changes the quarantine file,
    each entry's green_sha must carry the same content as that commit, apart from the quarantine
    file itself and the paths no workflow reads. So a test that has only ever failed cannot be
    quarantined: it must first pass on the very content being judged, which is what makes it a
    flake rather than a bug being hidden. Renewing an entry changes the file, so renewal needs
    a fresh same-tree green and, by the team's rule, a new commit with two votes;
  * expiry is fail closed. An expired entry fails this gate even when its test passes, so the
    list cannot rot into decoration: it is renewed in a new commit or removed;
  * a failure inside the list is visible in every run. The entries are printed on every gate
    run, and when a quarantined test actually fails, the gate prints a ::warning:: line naming
    the test, its owner and its expiry, and the verdict line counts it as advisory, never green;
  * only an Android unit-test failure can be advisory, and only when every failing job in the
    Android and acceptance workflows failed on quarantined tests and nothing else: every failed
    test in the log is named and listed, the log's own failed count matches the names read, and
    no infrastructure signature is present. A first failure blocks exactly as before, because a
    test cannot enter the list until it has passed on the same tree; an unlisted failure, an
    unreadable log, a cancelled or timed-out run, and every other check keep their old behaviour;
  * nothing here re-runs anything. The rerun rule above is unchanged, and no assertion is
    weakened: the quarantined test still runs, still fails loudly, and still blocks the moment
    its entry expires.

The residual, stated plainly: an entry can hide a real bug in that one test until its expiry.
The cap, the owner, the same-tree green and the expiry are what bound that, which is why all
four are enforced here rather than left to review alone.
"""

from __future__ import annotations

import datetime
import json
import os
import pathlib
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

# The live AI check: the one required check that grades an external dependency, and the only check
# whose failure can be advisory. It is advisory when the commit changed nothing under BACKEND_PREFIX
# and required when it did; see the module docstring for the rule and its reasons.
AI_LIVE_CHECK = "AI gate (free checks + interview grade)"
BACKEND_PREFIX = "backend/"
# GitHub's commit endpoint returns at most 300 changed files. At the cap the list may be cut short,
# and a cut-short list could hide a backend file, so it is treated as unreadable rather than trusted.
CHANGED_FILES_CAP = 300

# The test quarantine (see the module docstring for the rules and their reasons). The list lives
# beside this file so the gate reads the copy in the commit it is judging, never a path that
# depends on where the process was started.
QUARANTINE_PATH = pathlib.Path(__file__).resolve().parent / "test-quarantine.json"
QUARANTINE_REPO_PATH = "scripts/test-quarantine.json"
QUARANTINE_CAP = 5
QUARANTINE_MAX_DAYS = 30
# The workflows whose Android unit-test failures a quarantine entry can make advisory. The
# acceptance workflow runs the same suite in its android-unit chunks, so excusing only the
# Android workflow would leave the same flake red there. CI (backend/web) and the emulator gate
# are not unit tests and are never excused.
QUARANTINE_WORKFLOWS = {"Android", "acceptance"}
QUARANTINE_FIELDS = {"test", "owner", "entered", "expires", "green_sha"}

# The tree-identical ancestor rule: how far back the gate looks. A commit whose content repeats an
# ancestor that went red is not a fresh green, so before the verdict line is printed the gate walks
# back over the commits reachable from the one it is judging - nearest first - and compares content,
# not commit ids. The bound is stated here and in the PR that added the rule rather than left to
# chance: TREE_MATCH_DEPTH commits, which at this repo's pace is about a day of merges.
TREE_MATCH_DEPTH = 20
# The compare endpoint returns at most 300 files for one comparison. At the cap the list may be cut
# short, and a cut-short list could hide a changed source file, so it is read as "cannot tell".
TREE_MATCH_MAX_FILES = 300
# Paths no required workflow reads. A change confined to these is not a change of content: the four
# workflows build android/, backend/, scripts/, ci/ and .github/, and none of them opens a markdown
# file or the qa/ screenshot tree. Everything not named here counts as content, so a new source
# directory is inside the comparison by default and cannot be used to walk past it.
NON_BUILD_PATHS = ("docs/", "qa/")
NON_BUILD_SUFFIXES = (".md",)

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


def get_json(path: str):
    """The JSON a GitHub read answers, of whatever shape. Any read failure fails the gate."""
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


def get(path: str) -> dict:
    """A GitHub read that must answer an object. Every reader below this one expects one."""
    payload = get_json(path)
    if not isinstance(payload, dict):
        fail(f"GitHub API {path} answered {type(payload).__name__}, not an object")
    return payload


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


def read_or_none(path: str):
    """A GitHub read that answers None instead of failing the gate.

    Only the changed-file read uses it. Every other read here fails the gate when it fails, because
    an unread answer must never be read as a pass. This one is different on purpose: its unreadable
    answer does not decide the gate by itself, it only decides whether the live AI check is advisory
    or required, and the caller treats None as "required" - the same verdict a red check produced.
    Failing the whole gate here instead would let a transient API error on an unrelated question
    stop a commit, which is the opposite of what this rule is for.
    """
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
            payload = json.load(response)
    except Exception:  # noqa: BLE001 - any read failure is answered as "cannot tell"
        return None
    return payload if isinstance(payload, dict) else None


def changed_files() -> list[str] | None:
    """The files this commit changed against its parent, or None when that cannot be told.

    The answer comes from the GitHub commit endpoint: for a merge commit that is the diff against
    main's previous head, which is exactly what the merge brought into main. Nothing here is
    guessed from a commit message, a branch name or a workflow name.

    None is the fail-closed answer. It comes back for a failed read, a payload without a usable
    file list, a commit with no parent to compare against (a root commit tells us nothing about
    what it touched), and a list at the API's 300-file cap, where the list may be cut short and a
    cut-short list could hide the file that matters.
    """
    payload = read_or_none(f"/repos/{REPO}/commits/{SHA}")
    if payload is None:
        return None
    parents = payload.get("parents")
    files = payload.get("files")
    if not isinstance(parents, list) or not parents:
        return None
    if not isinstance(files, list):
        return None
    if len(files) >= CHANGED_FILES_CAP:
        return None
    names: list[str] = []
    for entry in files:
        if not isinstance(entry, dict):
            return None
        filename = entry.get("filename")
        if not isinstance(filename, str):
            return None
        names.append(filename)
    return names


def backend_touched() -> bool | None:
    """Did this commit change anything under backend/? None when that cannot be told.

    The caller treats None as "the live AI check is required": an unreadable answer never turns
    a red into a green. The reading itself is changed_files(), shared with the quarantine rule.
    """
    files = changed_files()
    if files is None:
        return None
    return any(name.startswith(BACKEND_PREFIX) for name in files)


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


def is_build_path(path: str) -> bool:
    """Does a required workflow read this path?

    Documentation and the screenshot tree are named as read by nobody; every other path counts as
    content, so a directory added tomorrow is inside the comparison without anyone remembering to
    add it here.
    """
    if path.startswith(NON_BUILD_PATHS):
        return False
    return not path.endswith(NON_BUILD_SUFFIXES)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """Do not follow redirects automatically, so the caller can drop the token on the way out.

    A job log answers with a redirect to a storage host and a signed URL. urllib would carry our
    Authorization header to that host, which answers 401 when it arrives, and which has no business
    receiving the token in the first place.
    """

    def redirect_request(self, req, fp, code, msg, headers, newurl):  # noqa: D401, ANN001
        return None


def fetch_text_or_none(path: str) -> str | None:
    """A GitHub read that answers text, or None. Used only for a red run's log.

    A log that cannot be read is not a pass: the caller classifies None as unknown, and an unknown
    signature fails closed.
    """
    request = urllib.request.Request(
        API + path,
        headers={
            "Authorization": f"Bearer {TOKEN}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "production-gate",
        },
    )
    opener = urllib.request.build_opener(NoRedirect())
    location = ""
    try:
        with opener.open(request, timeout=60) as response:
            return response.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as error:
        location = error.headers.get("Location") or ""
        if error.code not in (301, 302, 303, 307, 308) or not location:
            return None
    except Exception:  # noqa: BLE001 - any read failure is answered as "cannot tell"
        return None
    # The signed URL is never printed and never given our token: it carries its own credential.
    try:
        with urllib.request.urlopen(urllib.request.Request(location), timeout=60) as response:
            return response.read().decode("utf-8", "replace")
    except Exception:  # noqa: BLE001 - a log we cannot fetch is "cannot tell", not a pass
        return None


def recent_ancestors(depth: int = TREE_MATCH_DEPTH) -> list[dict]:
    """Commits reachable from the judged commit, nearest first, without the commit itself.

    The bound is TREE_MATCH_DEPTH, stated in the constant rather than left to whatever the API
    happens to return, and it is the same bound the PR body states.
    """
    commits = get_json(f"/repos/{REPO}/commits?sha={SHA}&per_page=100")
    if not isinstance(commits, list):
        fail(f"GitHub API commits for {SHA} answered {type(commits).__name__}, not a list")
    ancestors = [
        commit for commit in commits
        if isinstance(commit, dict) and isinstance(commit.get("sha"), str) and commit["sha"] != SHA
    ]
    return ancestors[:depth]


def red_required_runs(sha: str) -> list[dict]:
    """Finished required-workflow runs on a commit that are not green.

    A run still in progress is not a red: the rule is about a failure that has already happened.
    A cancelled or timed-out required run counts as red, because it is not a pass either.
    """
    runs = get_pages(f"/repos/{REPO}/actions/runs?head_sha={sha}", "workflow_runs", max_pages=1)
    red: list[dict] = []
    for run in runs:
        if run.get("head_sha") != sha:
            continue
        if run.get("name") not in EXPECTED_WORKFLOWS:
            continue
        if run.get("status") != "completed":
            continue
        if run.get("conclusion") == "success":
            continue
        red.append(run)
    return red


def content_changed(base: str, head: str, ignore_paths: frozenset = frozenset()) -> bool | None:
    """Did anything a required workflow reads change between two commits?

    False means the two commits carry the same content for every purpose the gate measures, which
    is what the repeat rule keys on. True means they differ. None means the comparison could not be
    read or was cut short, and the caller fails closed rather than read it as "identical".
    """
    payload = read_or_none(f"/repos/{REPO}/compare/{base}...{head}")
    if payload is None:
        return None
    files = payload.get("files")
    if files is None:
        return False if payload.get("status") == "identical" else None
    if not isinstance(files, list):
        return None
    if len(files) >= TREE_MATCH_MAX_FILES:
        return None
    for entry in files:
        filename = entry.get("filename") if isinstance(entry, dict) else None
        if not isinstance(filename, str):
            return None
        if filename in ignore_paths:
            continue
        if is_build_path(filename):
            return True
    return False


# The shapes of a red run that never reached a verdict about our code: the build could not get as
# far as running anything. Each entry is a marker in the log and the name the gate prints for it.
INFRASTRUCTURE_SIGNATURES = (
    ("UnknownPluginException", "a Gradle plugin could not be resolved (UnknownPluginException)"),
    (
        "Could not resolve all files for configuration",
        "Gradle could not resolve a dependency (Could not resolve all files for configuration)",
    ),
    ("Could not resolve dependencies", "Gradle could not resolve a dependency"),
    ("Could not resolve com.", "Gradle could not resolve a dependency (Could not resolve com.)"),
    ("Could not download", "a Gradle download failed (Could not download)"),
    ("API rate limit exceeded", "the GitHub API rate limit (API rate limit exceeded)"),
    ("rate limit exceeded", "a rate limit (rate limit exceeded)"),
    ("The runner has received a shutdown signal", "the runner was shut down mid-job"),
    ("The self-hosted runner lost communication", "the runner lost communication"),
    ("No space left on device", "the runner ran out of disk (No space left on device)"),
)

# A test that failed, in the shapes this repo produces: Gradle's "Class > method FAILED" with its
# exception line under it, pytest's "FAILED path::test", and a bare assertion error.
# The line may carry a prefix: a downloaded job log puts an ISO timestamp on every line, and a
# pattern anchored at the start of the line missed the real failure of 2 January 2027 entirely.
GRADLE_FAILED_TEST = re.compile(r"([\w$.]+) > (.+?) FAILED\s*$", re.M)
GRADLE_TEST_SUMMARY = re.compile(r"(\d+) tests? completed, (\d+) failed")
PYTEST_FAILED_TEST = re.compile(r"^FAILED (\S+)", re.M)
EXCEPTION_NAME = re.compile(r"((?:[A-Za-z_][\w$]*\.)*[A-Z][\w$]*(?:Exception|Error))")
ASSERTION_ERROR = re.compile(r"AssertionError:? ?([^\n]*)")


def test_failure_signature(text: str) -> str:
    """The failing test, named, when the log shows one. Empty when it does not."""
    match = GRADLE_FAILED_TEST.search(text)
    if match:
        following = text[match.end():match.end() + 600]
        exception = EXCEPTION_NAME.search(following)
        name = f"{match.group(1)} > {match.group(2)}"
        return f"the test {name} failed" + (f" ({exception.group(1)})" if exception else "")
    match = GRADLE_TEST_SUMMARY.search(text)
    if match:
        return f"{match.group(2)} of {match.group(1)} tests failed"
    match = PYTEST_FAILED_TEST.search(text)
    if match:
        return f"the test {match.group(1)} failed"
    match = ASSERTION_ERROR.search(text)
    if match:
        detail = match.group(1).strip()
        return "an assertion failed" + (f" ({detail[:200]})" if detail else "")
    if "There were failing tests" in text:
        return "the run reported failing tests"
    return ""


def classify_failure(log: str | None) -> tuple[str, str]:
    """Read a red run's log for the shape of its failure.

    "test" - the run reached our code and something in it failed. A repeat of identical content is
             not a pass, so the gate refuses it and names the test.
    "infrastructure" - the run never got to a verdict about our code: a plugin or dependency that
             could not be resolved, a runner problem, a rate limit. A repeat commit is legitimate
             and the gate says so by name.
    "unknown" - no signature this gate knows, or no log at all. Fails closed, exactly like a red.

    A log carrying both shapes is "test": the refusal direction is the safe one.
    """
    if not log:
        return "unknown", "the log of the failing job could not be read"
    test = test_failure_signature(log)
    if test:
        return "test", test
    for marker, name in INFRASTRUCTURE_SIGNATURES:
        if marker in log:
            return "infrastructure", name
    return "unknown", "no failure signature this gate recognises"


def failing_check_classification(run: dict) -> tuple[str, str, str]:
    """The failing check inside a red workflow run that carries the deciding signature.

    A red run usually has more than one failing job. The workflow's own gate job ("gate
    (acceptance)", "gate (Android)") fails because the job that broke failed, and it comes first in
    the listing: its log says the workflow failed, never why. So every failing job is read.

    The precedence is the one classify_failure applies inside a single log, lifted to the run: a
    test signature anywhere in the run means test, then an infrastructure signature anywhere means
    infrastructure, and only when neither appears is the answer unknown. Reading "the first job that
    classifies" was per job, not across the run: a run whose first failure was an unresolvable
    dependency and whose second was a real assertion would have been called infrastructure, and
    content that failed a real test would then have been let through on a repeat. The refusal
    direction has to win wherever it appears.

    The name returned is the job that carried the deciding signature. When no failing job
    classifies, the answer is the first failing job with its unknown classification, which the
    caller still treats as fail-closed. A run with no failing job at all answers the same way.
    """
    jobs = get_pages(f"/repos/{REPO}/actions/runs/{run.get('id')}/jobs", "jobs", max_pages=1)
    found: list[tuple[str, str, str]] = []
    for job in jobs:
        if job.get("conclusion") not in ("failure", "timed_out", "cancelled"):
            continue
        name = str(job.get("name") or "unnamed job")
        log = fetch_text_or_none(f"/repos/{REPO}/actions/jobs/{job.get('id')}/logs")
        kind, detail = classify_failure(log)
        found.append((name, kind, detail))
    if not found:
        return "no job reported a failure", "unknown", "no failing job in the run could be read"
    for deciding in ("test", "infrastructure"):
        for name, kind, detail in found:
            if kind == deciding:
                return name, kind, detail
    return found[0]


def repeat_of_a_red_ancestor() -> tuple[str, str]:
    """Is this commit's content a repeat of an ancestor that went red?

    Returns (caveat, refusal). Both empty when no ancestor within TREE_MATCH_DEPTH has the same
    content as this commit and a red required run, which is the ordinary case and prints nothing.

    A caveat is a legitimate repeat: the ancestor's red was infrastructure, and the verdict line
    names it so the PASSED cannot be read as a fresh green. A refusal fails the gate before the
    deploy hook: the ancestor's red was a real test failure, or a shape the gate cannot classify.
    """
    for ancestor in recent_ancestors():
        sha = ancestor["sha"]
        red = red_required_runs(sha)
        if not red:
            continue
        changed = content_changed(sha, SHA)
        if changed is True:
            continue
        short = sha[:8]
        if changed is None:
            return "", (
                f"this commit could not be compared with {short}, which has a red required run, so"
                " the gate cannot tell whether its content is a repeat; an unreadable answer does"
                " not turn a red into a green, so it fails closed"
            )
        run = red[0]
        workflow = run.get("name") or "unnamed workflow"
        check, kind, detail = failing_check_classification(run)
        if kind == "infrastructure":
            print(
                f"content identical to {short}: {check} in {workflow} failed there with"
                f" infrastructure ({detail}), so a repeat commit is legitimate and the verdict"
                " line says so by name"
            )
            return (
                f"tree identical to {short}, which failed {check} in {workflow}:"
                f" infrastructure - {detail}",
                "",
            )
        repeated = (
            f"the content of this commit is identical to {short}, for every file the required"
            f" workflows read, and {check} in {workflow} failed there"
        )
        if kind == "test":
            return "", (
                f"{repeated}: {detail}. A green on identical content is not a pass, so this gate"
                " refuses it and does not call the deploy hook; the failure has to be fixed in a"
                " commit that changes the content"
            )
        return "", (
            f"{repeated}, and the gate cannot classify that failure ({detail}); it fails closed"
            " rather than treat an unknown red as repeatable"
        )
    return "", ""


def load_quarantine(today: datetime.date | None = None) -> tuple[list[dict], list[str]]:
    """The quarantine entries and every reason the list itself is not admissible.

    Validation is total and fail closed: an unreadable file, a list over the cap, an entry
    without an owner or an expiry, an expiry further out than QUARANTINE_MAX_DAYS, an entry
    already expired, a duplicate test, or a field this gate does not know are all problems, and
    a problem here fails the gate before anything is excused. The green_sha evidence is checked
    separately in verify_quarantine_entries(), which needs the API.
    """
    today = today or datetime.date.today()
    try:
        payload = json.loads(QUARANTINE_PATH.read_text())
    except Exception as error:  # noqa: BLE001 - an unreadable list is not an empty list
        return [], [f"the quarantine list {QUARANTINE_REPO_PATH} could not be read ({error}); "
                    "the gate fails closed rather than assume it is empty"]
    if not isinstance(payload, dict) or set(payload) != {"entries"}:
        return [], [f"the quarantine list {QUARANTINE_REPO_PATH} must be an object with exactly "
                    "an 'entries' list"]
    raw = payload["entries"]
    if not isinstance(raw, list):
        return [], [f"the quarantine list {QUARANTINE_REPO_PATH} entries is not a list"]
    problems: list[str] = []
    if len(raw) > QUARANTINE_CAP:
        problems.append(
            f"the quarantine list holds {len(raw)} entries, over the cap of {QUARANTINE_CAP}; "
            "widening the cap takes a new written proposal and a new vote, not a longer list"
        )
    entries: list[dict] = []
    seen: set[str] = set()
    for index, entry in enumerate(raw):
        where = f"quarantine entry {index + 1}"
        if not isinstance(entry, dict) or set(entry) != QUARANTINE_FIELDS:
            problems.append(f"{where} must carry exactly the fields {sorted(QUARANTINE_FIELDS)}")
            continue
        test, owner = entry["test"], entry["owner"]
        if not isinstance(test, str) or not re.fullmatch(r"[\w$.]+ > .+", test):
            problems.append(f"{where} does not name a test as 'Class > method' ({test!r})")
            continue
        where = f"quarantine entry for {test}"
        if test in seen:
            problems.append(f"{where} is listed twice")
            continue
        seen.add(test)
        if not isinstance(owner, str) or not owner.strip():
            problems.append(f"{where} has no owner; an entry nobody owns is a failure nobody fixes")
            continue
        try:
            entered = datetime.date.fromisoformat(entry["entered"])
            expires = datetime.date.fromisoformat(entry["expires"])
        except (TypeError, ValueError):
            problems.append(f"{where} has an unreadable entered/expires date "
                            f"({entry['entered']!r} / {entry['expires']!r})")
            continue
        if entered > today:
            problems.append(f"{where} entered on {entered}, which is in the future")
            continue
        if expires < entered or (expires - entered).days > QUARANTINE_MAX_DAYS:
            problems.append(
                f"{where} expires on {expires}, more than {QUARANTINE_MAX_DAYS} days after it "
                f"entered on {entered}; a far-off expiry is decoration, not a bound"
            )
            continue
        if expires < today:
            problems.append(
                f"{where} expired on {expires} (owner {owner}); expiry is fail closed, so this "
                "gate blocks until the entry is renewed in a new commit with two votes or removed"
            )
            continue
        green_sha = entry["green_sha"]
        if not isinstance(green_sha, str) or not re.fullmatch(r"[0-9a-f]{40}", green_sha):
            problems.append(f"{where} does not name a full green_sha commit ({green_sha!r})")
            continue
        entries.append({**entry, "entered_date": entered, "expires_date": expires})
    return entries, problems


def verify_quarantine_entries(entries: list[dict]) -> list[str]:
    """Check each entry's green evidence: a green run, and on entry the same tree.

    Every entry's green_sha must be a commit whose required workflows all finished green on
    their first attempt. When this commit changes the quarantine file - an entry arriving or
    being renewed - the green_sha must also carry the same content as this commit apart from
    the quarantine file itself: entry only after a green run on the same tree, which is what
    separates a flake from a bug being hidden. An unreadable answer fails closed.
    """
    if not entries:
        return []
    changed = changed_files()
    if changed is None:
        return ["this commit's changed files could not be read, so the gate cannot tell whether "
                "a quarantine entry is newly admitted; it fails closed"]
    admitting = QUARANTINE_REPO_PATH in changed
    problems: list[str] = []
    for entry in entries:
        green_sha = entry["green_sha"]
        runs = get_pages(f"/repos/{REPO}/actions/runs?head_sha={green_sha}",
                         "workflow_runs", max_pages=1)
        latest = latest_run_by_name([r for r in runs if r.get("head_sha") == green_sha])
        for name in EXPECTED_WORKFLOWS:
            run = latest.get(name)
            if run is None or run.get("status") != "completed" \
                    or run.get("conclusion") != "success" or run.get("run_attempt") != 1:
                problems.append(
                    f"quarantine entry for {entry['test']} names green_sha {green_sha[:8]}, but "
                    f"workflow {name} there is not a completed first-attempt success; entry "
                    "needs a green run, not a claim of one"
                )
                break
        else:
            if admitting:
                same = content_changed(green_sha, SHA,
                                       ignore_paths=frozenset({QUARANTINE_REPO_PATH}))
                if same is not False:
                    problems.append(
                        f"quarantine entry for {entry['test']} is admitted by this commit, but "
                        f"its green_sha {green_sha[:8]} does not carry the same content as this "
                        "commit; entry is only after a green run on the same tree"
                    )
    return problems


def failed_tests_in_log(log: str | None) -> list[str] | None:
    """Every failed test a job log names, or None when the log cannot account for its failure.

    None is the fail-closed answer: an unreadable log, a log whose own failed count exceeds the
    names that could be read from it, a failure reported without names, or an infrastructure
    signature alongside the tests. A quarantine excuse needs the whole failure named, so a
    partial reading excuses nothing.
    """
    if not log:
        return None
    if any(marker in log for marker, _ in INFRASTRUCTURE_SIGNATURES):
        return None
    names = [f"{cls} > {method}" for cls, method in GRADLE_FAILED_TEST.findall(log)]
    summaries = GRADLE_TEST_SUMMARY.findall(log)
    if summaries and sum(int(failed) for _, failed in summaries) > len(names):
        return None
    if not names:
        return None
    return names


def quarantine_match(entry: dict, failed_name: str) -> bool:
    """Does this entry cover that failed test?

    Exact, or the entry names the method and the log carries its parameterised form
    ("method[today-false]"), so one entry covers the parameterisations of one test and no
    other test in the class.
    """
    return failed_name == entry["test"] or failed_name.startswith(entry["test"] + "[")


def quarantine_excuse(run: dict, entries: list[dict]) -> list[dict] | None:
    """The entries covering a red workflow run, or None when it stays red.

    Only the Android and acceptance workflows, only a plain failure conclusion, and only when
    every failing job besides the workflow's own gate job failed on named tests that are all
    in the list. Anything else - another workflow, a cancellation, a job whose log names no
    test or an unlisted one - returns None and the run blocks exactly as before.
    """
    if not entries or run.get("name") not in QUARANTINE_WORKFLOWS:
        return None
    if run.get("conclusion") != "failure" or run.get("id") is None:
        return None
    jobs = get_pages(f"/repos/{REPO}/actions/runs/{run.get('id')}/jobs", "jobs", max_pages=1)
    matched: dict[str, dict] = {}
    failing = 0
    for job in jobs:
        if job.get("conclusion") not in ("failure", "timed_out", "cancelled"):
            continue
        if job.get("name") in EXPECTED_GATES:
            continue  # the gate job fails because another job did; it names nothing itself
        failing += 1
        if job.get("conclusion") != "failure":
            return None
        log = fetch_text_or_none(f"/repos/{REPO}/actions/jobs/{job.get('id')}/logs")
        names = failed_tests_in_log(log)
        if not names:
            return None
        for name in names:
            entry = next((e for e in entries if quarantine_match(e, name)), None)
            if entry is None:
                return None
            matched[entry["test"]] = entry
    if not failing or not matched:
        return None
    return list(matched.values())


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

    # The quarantine list is judged before anything is excused by it, and its entries are
    # printed on every run: a quarantined failure is advisory, never invisible. An inadmissible
    # list - over the cap, ownerless, expired, without its green evidence - fails here, before
    # the wait, so a broken list cannot ride a green commit into production.
    quarantine, quarantine_problems = load_quarantine()
    print(f"quarantine: {len(quarantine)} of {QUARANTINE_CAP} entries")
    for entry in quarantine:
        print(
            f"::warning::quarantine entry: {entry['test']} (owner {entry['owner']}, "
            f"entered {entry['entered']}, expires {entry['expires']})"
        )
    quarantine_problems += verify_quarantine_entries(quarantine)
    if quarantine_problems:
        for problem in quarantine_problems:
            print(f"::error::{problem}")
        fail("the test quarantine list is not admissible; nothing is excused by it")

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
    advisories: list[str] = []
    advisory_checks = 0
    excused_runs: dict[int, list[dict]] = {}

    for name in EXPECTED_WORKFLOWS:
        run = by_name[name]
        print(
            f"workflow {name}: {run.get('status')}/{run.get('conclusion')} "
            f"attempt {run.get('run_attempt')} ({run.get('html_url')})"
        )
        if run.get("conclusion") != "success":
            excuse = quarantine_excuse(run, quarantine)
            if excuse:
                # Every failing job in this run failed only on listed tests. The failure stays
                # loud - a warning naming each test and its expiry, and an advisory verdict -
                # but it does not block. Anything the excuse could not account for returned
                # None above and blocks exactly as before.
                excused_runs[run.get("id")] = excuse
                for entry in excuse:
                    label = f"quarantined {entry['test']} (expires {entry['expires']})"
                    print(
                        f"::warning::workflow {name} failed only on {label}, owner "
                        f"{entry['owner']}; advisory until {entry['expires']}, then fail closed"
                    )
                    if label not in advisories:
                        advisories.append(label)
            else:
                problems.append(f"workflow {name} concluded {run.get('conclusion')}")

    checks = checks_for_commit()
    by_check_name = {check.get("name"): check for check in checks}
    for workflow_name, name in zip(EXPECTED_WORKFLOWS, EXPECTED_GATES):
        check = by_check_name.get(name)
        if check is None:
            problems.append(f"gate check {name} is missing from this commit")
        elif check.get("status") != "completed" or check.get("conclusion") != "success":
            if by_name[workflow_name].get("id") in excused_runs:
                print(f"gate check {name}: {check.get('conclusion')}, advisory because "
                      f"workflow {workflow_name} failed only on quarantined tests")
            else:
                problems.append(
                    f"gate check {name} is {check.get('status')}/{check.get('conclusion')}")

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
        if run_id in excused_runs and conclusion == "failure":
            print(f"check {name}: failure, advisory because workflow {run.get('name')} "
                  "failed only on quarantined tests")
            advisory_checks += 1
            continue
        if name in ALLOWED_SKIPS and conclusion in ("skipped", "neutral") and run and run.get("conclusion") == "success":
            print(f"check {name}: {conclusion}, allowed by ALLOWED_SKIPS because {run.get('name')} finished green")
            continue
        if name == AI_LIVE_CHECK and isinstance(conclusion, str):
            # The live AI check grades the build production is serving and one external dependency,
            # so on a commit that touches nothing under backend/ its red is reported and not
            # enforced. A conclusion the gate cannot read - a missing one, a check that never
            # completed - never reaches this branch and stays a problem below.
            touched = backend_touched()
            if touched is False:
                print(
                    f"::warning::check {name} concluded {conclusion}, but this commit changes "
                    f"nothing under {BACKEND_PREFIX}, so the live AI check is advisory here and "
                    "does not fail this gate. It graded the build production is serving, not this "
                    "commit, and it spends an allowance shared with the app. Every other check "
                    "keeps its normal behaviour."
                )
                print(
                    f"check {name}: {conclusion}, advisory because this commit changes nothing "
                    f"under {BACKEND_PREFIX}"
                )
                advisories.append(name)
                advisory_checks += 1
                continue
            if touched is None:
                print(
                    f"check {name}: {conclusion}; this commit's changed files could not be read, "
                    "so the live AI check stays required rather than assumed harmless"
                )
            else:
                print(
                    f"check {name}: {conclusion}; this commit changes something under "
                    f"{BACKEND_PREFIX}, so the live AI check is required"
                )
        problems.append(f"check {name} concluded {conclusion}")

    caveat = ""
    if not problems:
        # Nothing the commit did wrong so far. Before this is called a fresh green, check whether
        # its content repeats an ancestor that went red: the runs just earned prove nothing new
        # about content that already failed. Skipped when the commit is already red for its own
        # reasons, where the extra reads would change nothing.
        caveat, refusal = repeat_of_a_red_ancestor()
        if refusal:
            problems.append(refusal)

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
    # An advisory check is named here rather than counted as green: it did not pass, and a line
    # that called it green would be the overstatement this whole rule is careful to avoid.
    suffix = f" ({deploy_note})" if deploy_note else ""
    # The repeat caveat rides inside the verdict line, because that is the sentence people copy:
    # a PASSED that says nothing about the identical red ancestor would be the fresh green this
    # rule exists to prevent. With no such ancestor the line is exactly what it always was.
    repeat = f" ({caveat})" if caveat else ""
    if advisories:
        print(
            f"PRODUCTION GATE: PASSED{suffix} - {len(checks) - advisory_checks} checks green, "
            f"{advisory_checks} advisory ({', '.join(advisories)}) on {SHA}{repeat}"
        )
    else:
        print(f"PRODUCTION GATE: PASSED{suffix} - {len(checks)} checks green on {SHA}{repeat}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
