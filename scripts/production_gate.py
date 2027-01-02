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

The live AI check: classified pass / fail / unverified, advisory only for a provider outage on a
commit that touches neither the backend nor the AI check itself.

This is a deliberate narrowing of the gate to the one external dependency, and it is written down
here rather than left to be inferred from the code:

  * the check named "AI gate (free checks + interview grade)" grades one real provider call. It
    tests the build production is serving at that moment, not the commit it is attached to: the
    workflow says so in its own annotation, and the gate reads that build's name in the log. So a
    red one is a statement about production and the provider, not about the commit being judged;
  * a red live AI check is classified from its own job log before anything is softened. "fail" is
    ours: any 4xx other than 429 (a dead key, a wrong model, a malformed request), a 200 whose
    content does not match what the check asserts, a skipped or absent live check, or any other
    assertion the log shows. "unverified" is the provider not answering at all: a 5xx, a 429 quota
    refusal, a timeout, or a dropped connection. A log with no signature this gate recognises, or
    no readable log, is "unknown". The precedence is the one the tree-repeat classifier uses,
    lifted to the whole run: a fail signature anywhere wins, then unknown, and only a run whose
    every failing job is unverified counts as unverified. Fail and unknown both block, exactly as
    a red check always has; the signature list cannot become a softener;
  * only an unverified result, and only when the commit changed nothing under backend/ and did not
    touch the AI check's own workflow, is reported here as a loud warning - a ::warning::
    annotation and a plain line - and does not fail this gate. Nothing in an Android-only commit
    can change what the provider answers, and the provider's allowance is shared with the app
    itself, so failing such a commit on a provider outage would stop a deploy for a reason the
    commit cannot fix and its author cannot see. The verdict line then carries the counts
    (pass/fail/unverified) and says in so many words that the commit was published without AI
    confirmation, so the warning travels with the sentence people copy;
  * when the commit did change anything under backend/, which includes the AI modules, or touched
    the AI workflow, the live AI check stays required exactly as before: any red one, unverified
    included, fails this gate and nothing deploys;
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

# The live AI check: the one required check that grades an external dependency, and the only check
# whose failure can be advisory. It is advisory only when its failure classifies unverified (the
# provider did not answer) and the commit changed nothing under BACKEND_PREFIX and did not touch
# the AI check's own workflow; see the module docstring for the rule and its reasons.
AI_LIVE_CHECK = "AI gate (free checks + interview grade)"
BACKEND_PREFIX = "backend/"
AI_TOUCH_PREFIXES = (BACKEND_PREFIX, ".github/workflows/ai-e2e.yml")
# GitHub's commit endpoint returns at most 300 changed files. At the cap the list may be cut short,
# and a cut-short list could hide a backend file, so it is treated as unreadable rather than trusted.
CHANGED_FILES_CAP = 300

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


def backend_touched() -> bool | None:
    """Did this commit change the backend or the AI check itself? None when that cannot be told.

    The answer comes from the commit's own changed files against its parent, read from the GitHub
    commit endpoint: for a merge commit that is the diff against main's previous head, which is
    exactly what the merge brought into main. Nothing here is guessed from a commit message, a
    branch name or a workflow name.

    None is the fail-closed answer, and the caller treats it as "the live AI check is required".
    It comes back for a failed read, a payload without a usable file list, a commit with no parent
    to compare against (a root commit tells us nothing about what it touched), and a list at the
    API's 300-file cap, where the list may be cut short and a cut-short list could hide a backend
    file.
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
    for entry in files:
        if not isinstance(entry, dict):
            return None
        filename = entry.get("filename")
        if not isinstance(filename, str):
            return None
        if filename.startswith(AI_TOUCH_PREFIXES):
            return True
    return False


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


def content_changed(base: str, head: str) -> bool | None:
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
GRADLE_FAILED_TEST = re.compile(r"([\w$.]+) > ([\w$.]+) FAILED\s*$", re.M)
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


# --------------------------------------------------------------------------------------------
# The live AI check, classified pass / fail / unverified from its own log.
#
# The shapes are read from the log the AI workflow actually prints: pytest assertion lines carrying
# the status the API answered ("assert 503 == 200"), the content assertions of
# backend/tests/e2e/test_production_ai.py by their messages, run_live.sh's own quota and
# no-live-check lines, and the requests exception names a timeout or a dropped connection leaves.
# Anything else a red log shows - a bare assertion, a failure this list does not know - is not
# unverified: it blocks. The list is a whitelist for the one softening, never a blacklist for
# blocking, so a new failure shape fails closed until it is named here with a test.
# --------------------------------------------------------------------------------------------

# Ours, and blocking: a 4xx that is not the provider's quota refusal. A dead key (401), a wrong
# model or route (404), a malformed request (400/422) are configuration we own, however the commit
# being judged is shaped.
AI_FAIL_STATUS = re.compile(
    r"assert (4\d\d) (?:== 200|in \(200|< 500)|could not sign in the test account: (4\d\d)"
    r"|returned (4\d\d):"
)
# A 200 whose content is wrong, in the words the live checks themselves assert with. Each of these
# means the provider answered and the answer was not acceptable, which is a fail, not an outage.
AI_FAIL_CONTENT = (
    "no feedback stored",
    "no corrected text came back",
    "no scores came back",
    "the rewrite lost the sample size",
    "no verdict:",
    "no correction came back",
    "no list of what he did right",
    "no list of what to fix",
    "empty grading response",
    "the answer was not graded",
    "the turn came back ungraded",
    "no corrections came back",
    "the partner said nothing",
    "empty conversation response",
    "the lesson list came back empty",
    "no lesson in the first forty carries a writing task",
    "No live check passed",
    "No live AI check ran",
    "A live AI check was skipped",
    "Production did not report a commit",
    "not in main's history",
    "Could not verify what is live",
)
# The provider not answering: a 5xx or the 429 quota refusal in the same status shapes,
# run_live.sh's quota lines, and the exception names of a timeout or a dropped connection.
AI_UNVERIFIED_STATUS = re.compile(
    r"assert (429|5\d\d) (?:== 200|in \(200|< 500)|could not sign in the test account: (429|5\d\d)"
    r"|returned (429|5\d\d):"
)
AI_UNVERIFIED_MARKERS = (
    "Quota, not code",
    "refused this run for quota",
    "Too Many Requests",
    "ReadTimeout",
    "ConnectTimeout",
    "Read timed out",
    "ConnectionError",
    "ConnectError",
    "RemoteDisconnected",
    "ConnectionResetError",
    "Connection aborted",
    "Failed to establish a new connection",
)


# A failed assertion that the outage shapes do not explain, in the shapes pytest prints it: an
# AssertionError line, the evaluated "E assert ..." line under it, another exception on an
# "E ..." line, or assertion detail carried on the summary line itself. The bare summary
# "FAILED path::test" line is not one of these on its own - the outage test itself leaves one -
# so it is the detail lines that decide, never the summary.
AI_ASSERTION_FAILURE = re.compile(
    r"AssertionError|\bE\s+assert\b"
    r"|\bE\s+(?:[A-Za-z_][\w]*\.)*[A-Z][\w]*(?:Error|Exception)\b"
    r"|\bFAILED\s+\S+.*-\s+assert\b"
)
AI_OUTAGE_ASSERTION = re.compile(r"AssertionError:\s*(?:429|5\d\d)\b")


def _ai_log_without_outage_lines(log: str) -> str:
    """The log with only the known provider-outage lines removed.

    run_live.sh runs the whole live suite in one job, so one log can carry a provider outage
    beside a failed assertion from another check. Reading the outage first and returning
    unverified would soften that assertion, named or not, so the generic assertion check has
    to run on what is left after the outage lines are taken out - and only those lines, so a
    legitimate outage is not flipped into a fail by its own AssertionError.

    An AssertionError line is removed only when the outage itself is its message
    ("AssertionError: 503 ...") or it carries an outage status shape ("returned 503:"); a
    marker word inside an assertion message does not explain that assertion away. The pytest
    summary line is removed only when it carries no assertion detail of its own.
    """
    kept = []
    for line in log.splitlines():
        if AI_OUTAGE_ASSERTION.search(line) or AI_UNVERIFIED_STATUS.search(line):
            continue
        if "AssertionError" not in line and any(
            marker in line for marker in AI_UNVERIFIED_MARKERS
        ):
            continue
        if re.search(r"\bFAILED\s+\S+", line) and not AI_ASSERTION_FAILURE.search(line):
            continue
        kept.append(line)
    return "\n".join(kept)


def classify_ai_failure(log: str | None) -> tuple[str, str]:
    """Read a red live-AI job's log: "fail", "unverified", or "unknown", with the shape named.

    The precedence inside one log is the refusal direction first, as classify_failure has it: a
    fail signature anywhere in the log decides, even beside a provider outage, because a run that
    both lost the provider and produced a wrong answer has produced a wrong answer. Only a log
    whose every recognisable shape is the provider not answering is unverified. A log with an
    assertion this list does not know is fail - it reached a verdict about something and the
    verdict was no - even when the same log also carries a provider outage: the outage lines
    are removed first and any assertion left behind, in whatever shape, decides fail before
    unverified is read. A log with no signature at all, or no log, is unknown. Both block.
    """
    if not log:
        return "unknown", "the log of the failing AI job could not be read"
    for match in AI_FAIL_STATUS.finditer(log):
        code = next((group for group in match.groups() if group), "")
        if code and code != "429":
            return "fail", f"the API answered {code}, a configuration error this project owns"
    for marker in AI_FAIL_CONTENT:
        if marker in log:
            return "fail", f"the live check asserted: {marker}"
    residual = _ai_log_without_outage_lines(log)
    if AI_ASSERTION_FAILURE.search(residual) or test_failure_signature(residual):
        return "fail", "the live check failed an assertion this gate does not read as an outage"
    match = AI_UNVERIFIED_STATUS.search(log)
    if match:
        code = next(group for group in match.groups() if group)
        return "unverified", f"the provider did not answer usefully (the API answered {code})"
    for marker in AI_UNVERIFIED_MARKERS:
        if marker in log:
            return "unverified", f"the provider did not answer ({marker})"
    return "unknown", "no AI failure signature this gate recognises"


def ai_check_classification(check: dict, run: dict | None) -> tuple[str, str, str]:
    """The live AI check's classification across its whole run: (job, kind, detail).

    Every failing job in the run is read, with the precedence classify_ai_failure applies inside
    one log lifted to the run, as PR #16 lifted the tree-repeat precedence: a fail anywhere means
    fail, else an unknown anywhere means unknown, and only when every failing job is unverified is
    the answer unverified. One job losing the provider beside another job asserting a wrong answer
    must not read as an outage. A run that cannot be named, or with no failing job to read, is
    unknown, and unknown blocks.
    """
    run_id = run.get("id") if isinstance(run, dict) else None
    if not run_id:
        match = re.search(r"/actions/runs/(\d+)", check.get("details_url") or "")
        run_id = int(match.group(1)) if match else None
    if not run_id:
        return AI_LIVE_CHECK, "unknown", "the AI check's workflow run could not be named"
    jobs = get_pages(f"/repos/{REPO}/actions/runs/{run_id}/jobs", "jobs", max_pages=1)
    found: list[tuple[str, str, str]] = []
    for job in jobs:
        if job.get("conclusion") not in ("failure", "timed_out", "cancelled"):
            continue
        name = str(job.get("name") or "unnamed job")
        log = fetch_text_or_none(f"/repos/{REPO}/actions/jobs/{job.get('id')}/logs")
        kind, detail = classify_ai_failure(log)
        found.append((name, kind, detail))
    if not found:
        return AI_LIVE_CHECK, "unknown", "no failing job in the AI run could be read"
    for deciding in ("fail", "unknown"):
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
    advisories: list[str] = []
    # The live AI check's classified result, for the verdict line's counts. None when the check did
    # not run on this commit (skipped by design on a push), in which case no count is claimed.
    ai_result: str | None = None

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
            if name == AI_LIVE_CHECK:
                ai_result = "pass"
            continue
        run_id = None
        match = re.search(r"/actions/runs/(\d+)", check.get("details_url") or "")
        if match:
            run_id = int(match.group(1))
        run = runs_by_id.get(run_id)
        if name in ALLOWED_SKIPS and conclusion in ("skipped", "neutral") and run and run.get("conclusion") == "success":
            print(f"check {name}: {conclusion}, allowed by ALLOWED_SKIPS because {run.get('name')} finished green")
            continue
        if name == AI_LIVE_CHECK and isinstance(conclusion, str):
            # The live AI check grades the build production is serving and one external dependency.
            # Its red is classified from its own log first: only an unverified result - the
            # provider did not answer - on a commit that touches neither the backend nor the AI
            # check itself is reported and not enforced. A fail (our configuration, a wrong
            # answer) and an unknown both block, on every commit. A conclusion the gate cannot
            # read - a missing one, a check that never completed - never reaches this branch and
            # stays a problem below.
            job, kind, detail = ai_check_classification(check, run)
            ai_result = kind
            print(f"check {name}: {conclusion}, classified {kind} ({job}: {detail})")
            touched = backend_touched()
            if kind == "unverified" and touched is False:
                print(
                    f"::warning::check {name} concluded {conclusion} and is unverified - "
                    f"{detail} - and this commit changes nothing under {BACKEND_PREFIX} and does "
                    "not touch the AI check itself, so the live AI check is advisory here and "
                    "does not fail this gate. It graded the build production is serving, not this "
                    "commit, and it spends an allowance shared with the app. Every other check "
                    "keeps its normal behaviour, and this commit is published without AI "
                    "confirmation."
                )
                print(
                    f"check {name}: {conclusion}, unverified and advisory because this commit "
                    f"changes nothing under {BACKEND_PREFIX}"
                )
                advisories.append(name)
                continue
            if kind != "unverified":
                print(
                    f"check {name}: classified {kind}, so it blocks on every commit; only a "
                    "provider outage is ever advisory"
                )
            elif touched is None:
                print(
                    f"check {name}: {conclusion}; this commit's changed files could not be read, "
                    "so the live AI check stays required rather than assumed harmless"
                )
            else:
                print(
                    f"check {name}: {conclusion}; this commit changes something under "
                    f"{BACKEND_PREFIX} or the AI check itself, so the live AI check is required"
                )
            problems.append(
                f"check {name} concluded {conclusion} (AI classification: {kind} - {detail})"
            )
            continue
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

    # The AI counts ride in the verdict line itself, in the three classified states. An unknown
    # counts as fail there because that is what it did: it blocked. No count is claimed when the
    # check did not run on this commit.
    ai_counts = ""
    if ai_result is not None:
        counted = "fail" if ai_result == "unknown" else ai_result
        ai_counts = (
            f"; AI check pass={1 if counted == 'pass' else 0} "
            f"fail={1 if counted == 'fail' else 0} "
            f"unverified={1 if counted == 'unverified' else 0}"
        )
        if counted == "unverified":
            ai_counts += " - published without AI confirmation"

    if problems:
        for problem in problems:
            print(f"::error::{problem}")
        print(f"PRODUCTION GATE: FAILED{ai_counts}")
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
            f"PRODUCTION GATE: PASSED{suffix} - {len(checks) - len(advisories)} checks green, "
            f"{len(advisories)} advisory ({', '.join(advisories)}) on {SHA}{repeat}{ai_counts}"
        )
    else:
        print(
            f"PRODUCTION GATE: PASSED{suffix} - {len(checks)} checks green on {SHA}"
            f"{repeat}{ai_counts}"
        )
    return 0


if __name__ == "__main__":
    sys.exit(main())
