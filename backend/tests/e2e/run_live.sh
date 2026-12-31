#!/usr/bin/env bash
# Runs the live AI checks and tells the difference between three outcomes:
#
#   the checks passed              -> exit 0
#   the app or the checks broke    -> exit 1, a plain error
#   the provider refused for quota -> one retry after a wait, then exit 1 with an annotation
#                                     that says the refusal was quota and nothing was proven
#   production is not this commit  -> on a dispatch that names a commit: exit 1 before any check
#                                     runs, saying what is live instead, because a result here
#                                     would describe a different build
#   production is not on main      -> exit 1 before any check runs: a build that is not in main's
#                                     history is not this project's production
#
# Whatever happens, the run reports the commit production actually served, so a green run names the
# build it proved and never leaves the reader guessing.
#
# What a green here means, and all it means: the real provider answered this prompt with a payload we
# accept, on the build production was serving at that moment. It is not "this commit is verified",
# and when the served build is not the commit the run is attached to, the run says so in an
# annotation rather than letting the check's name do the overstating.
#
# A quota refusal must never read as success, and must never read as a broken feature either:
# the free tier is shared with real learners, and a busy day here is not a code defect.
#
# Usage: run_live.sh "<marker expression>"     e.g. "free or smoke", "free or live"
set -uo pipefail

MARKERS="${1:-free or live}"
LOG=/tmp/e2e.log
# The live invocation keeps its own log: counting from the combined one let the free run's "N passed"
# stand in for live checks that never ran, which is the overstatement this is meant to stop.
LIVE_LOG=/tmp/e2e-live.log

run_once() {
  # tee keeps the log the workflow prints; PIPESTATUS[0] is pytest's own exit code.
  #
  # The live checks run as their own invocation when the selection includes them, so the log can say
  # how many checks actually went to the real provider. Selected together with the free ones, a
  # skipped live test sat next to a passing free test and the run read as green: a green that could
  # be a skip is the same defect as a check that cannot fail.
  if [ "$MARKERS" = "free or live" ]; then
    python -m pytest backend/tests/e2e/test_production_ai.py -q -rs -m "free" 2>&1 | tee "$LOG"
    local rc="${PIPESTATUS[0]}"
    [ "$rc" -ne 0 ] && return "$rc"
    rm -f "$LIVE_LOG"
    python -m pytest backend/tests/e2e/test_production_ai.py -q -rs -m "live" 2>&1 | tee -a "$LOG" "$LIVE_LOG"
    return "${PIPESTATUS[0]}"
  fi
  python -m pytest backend/tests/e2e/test_production_ai.py -q -rs -m "$MARKERS" 2>&1 | tee "$LOG"
  return "${PIPESTATUS[0]}"
}

live_proof() {
  # What the run is allowed to claim: how many live checks went to the real provider and passed.
  # Nothing here counts a skip as a pass.
  [ "$MARKERS" = "free or live" ] || return 0
  local passed
  passed=$(grep -oE '[0-9]+ passed' "$LIVE_LOG" 2>/dev/null | tail -1 | grep -oE '[0-9]+')
  if [ -z "$passed" ] || [ "$passed" -lt 1 ]; then
    echo "::error::No live AI check ran against the real provider: the run reported no passing live test. A free check passing is not that. This run proves nothing about the provider."
    return 1
  fi
  if grep -qE '[0-9]+ skipped' "$LIVE_LOG" 2>/dev/null; then
    echo "::error::A live AI check was skipped ($(grep -oE '[0-9]+ skipped' "$LIVE_LOG" | tail -1)). A skip is not a pass: this run cannot claim the provider answered. Check the credentials and re-run."
    return 1
  fi
  echo "live AI checks that ran against the real provider and passed: ${passed}"
  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    echo "- live AI checks that ran against the real provider and passed: ${passed}" >> "$GITHUB_STEP_SUMMARY"
  fi
  return 0
}

quota_refused() {
  # The app answers 429 when the provider or the app's own daily cap refuses the call.
  grep -qE '429|Too Many Requests|quota|rate limit' "$LOG"
}

passed_something() {
  grep -Eq '[0-9]+ passed' "$LOG"
}

BASE_URL="${E2E_BASE_URL:-https://qenglish-api.onrender.com}"
# A run demands one specific commit only when it is told which: E2E_EXPECT_COMMIT, set by a hand-run
# that is checking a deploy it just made. Everything else tests what production actually serves and
# names it, which is what a push to main needs: deploys are gated now, so a push is not live when the
# run starts and may not be live for a while. Demanding the pushed commit here made every merge that
# touches AI code unshippable: the gate failed the live check because the deploy had not happened,
# and the deploy could not happen because the gate was red.
EXPECT="${E2E_EXPECT_COMMIT:-}"
WAIT_SECONDS="${E2E_WAIT_SECONDS:-600}"

live_commit() {
  # What production says it is running. Empty when it cannot answer, which is itself the answer.
  python3 - "$BASE_URL" <<'PY' 2>/dev/null || true
import json, sys, urllib.request
try:
    with urllib.request.urlopen(sys.argv[1].rstrip("/") + "/health", timeout=30) as r:
        print((json.load(r).get("commit") or "").strip())
except Exception:
    print("")
PY
}

matches() {
  # $1 reported by production, $2 expected. Either may be a short sha of the other.
  [ -n "$1" ] || return 1
  case "$2" in "$1"*) return 0 ;; esac
  case "$1" in "$2"*) return 0 ;; esac
  return 1
}

LIVE_COMMIT="$(live_commit)"
if [ -n "$EXPECT" ]; then
  # A push run starts seconds after the push; the deploy it is meant to test is a minute or two
  # behind. Waiting for the commit is the difference between testing the new build and blaming the
  # old one. The wait is bounded, and running out of it is a failure with its own message, never a
  # silent run against whatever was already live.
  waited=0
  while ! matches "$LIVE_COMMIT" "$EXPECT" && [ "$waited" -lt "$WAIT_SECONDS" ]; do
    step=10
    remaining=$((WAIT_SECONDS - waited))
    [ "$remaining" -lt 10 ] && step=$remaining
    sleep "$step"
    waited=$((waited + step))
    LIVE_COMMIT="$(live_commit)"
  done
  if ! matches "$LIVE_COMMIT" "$EXPECT"; then
    echo "::error::Could not verify what is live: after ${waited}s production reports '${LIVE_COMMIT:-nothing}', not ${EXPECT}. No check was run, because any result would describe a different build. Wait for the deploy to finish, then re-run."
    exit 1
  fi
  echo "Production is serving ${LIVE_COMMIT}, the commit this run names."
else
  # No commit was demanded, so this run proves what is actually deployed. It is not a licence to
  # test anything: what is live has to belong to main's history, or the answer describes a build
  # this project never shipped.
  if [ -z "$LIVE_COMMIT" ]; then
    echo "::error::Production did not report a commit at /health, so this run cannot say what it tested. No check was run."
    exit 1
  fi
  TARGET="$(git rev-parse --verify -q origin/main || git rev-parse HEAD)"
  if ! git merge-base --is-ancestor "$LIVE_COMMIT" "$TARGET" 2>/dev/null; then
    echo "::error::Production is serving ${LIVE_COMMIT}, which is not in main's history (checked against ${TARGET}). That is not this project's production build, so no check was run. Fetch main's history (checkout fetch-depth: 0) or deploy main, then re-run."
    exit 1
  fi
  echo "Production is serving ${LIVE_COMMIT}, which is on main; this run tests that build and names it."
  # The green lands on the pushed commit, whoever's build was tested. If those are not the same, say
  # so where the check is read, or "Live AI checks: success" on that commit reads as "this commit was
  # verified live", which is exactly what it does not mean.
  if ! matches "${LIVE_COMMIT}" "${GITHUB_SHA:-}"; then
    echo "::warning::This run tested ${LIVE_COMMIT}, the build production is serving, not ${GITHUB_SHA:-the pushed commit}. The green on this commit means the live build is healthy and belongs to main; it does not mean this commit was deployed or tested live."
  fi
fi

# The commit that was actually tested, in the log and on the run page.
echo "production commit tested: ${LIVE_COMMIT:-unknown}"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  echo "- production commit tested: \`${LIVE_COMMIT:-unknown}\`" >> "$GITHUB_STEP_SUMMARY"
fi

if run_once; then
  if passed_something; then
    live_proof || exit 1
    exit 0
  fi
  echo "::error::No live check passed. The suite skipped or never started, and a silent skip is not health."
  exit 1
fi

if quota_refused; then
  echo "::warning::The AI provider refused this run for quota (429). Waiting 120s and trying once more."
  sleep 120
  if run_once && passed_something; then
    live_proof || exit 1
    exit 0
  fi
  if quota_refused; then
    echo "::error::Quota, not code: the AI provider refused these checks twice (429). This run proves nothing about the app either way. Check the provider's daily allowance and the app's ai_daily_requests cap, then re-run."
    exit 1
  fi
fi

echo "::error::The live AI checks failed. The log above names the check and what the API answered."
exit 1
