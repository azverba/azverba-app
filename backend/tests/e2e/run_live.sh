#!/usr/bin/env bash
# Runs the live AI checks and tells the difference between three outcomes:
#
#   the checks passed              -> exit 0
#   the app or the checks broke    -> exit 1, a plain error
#   the provider refused for quota -> one retry after a wait, then exit 1 with an annotation
#                                     that says the refusal was quota and nothing was proven
#   production is not the commit   -> exit 1 before any check runs, saying what is live instead,
#   this run names                    because a result here would describe a different build
#
# Whatever happens, the run reports the commit production actually served, so a green run names the
# build it proved and never leaves the reader guessing.
#
# A quota refusal must never read as success, and must never read as a broken feature either:
# the free tier is shared with real learners, and a busy day here is not a code defect.
#
# Usage: run_live.sh "<marker expression>"     e.g. "free or smoke", "free or live"
set -uo pipefail

MARKERS="${1:-free or live}"
LOG=/tmp/e2e.log

run_once() {
  # tee keeps the log the workflow prints; PIPESTATUS[0] is pytest's own exit code.
  python -m pytest backend/tests/e2e/test_production_ai.py -q -rs -m "$MARKERS" 2>&1 | tee "$LOG"
  return "${PIPESTATUS[0]}"
}

quota_refused() {
  # The app answers 429 when the provider or the app's own daily cap refuses the call.
  grep -qE '429|Too Many Requests|quota|rate limit' "$LOG"
}

passed_something() {
  grep -Eq '[0-9]+ passed' "$LOG"
}

BASE_URL="${E2E_BASE_URL:-https://qenglish-api.onrender.com}"
# GitHub sets GITHUB_EVENT_NAME and GITHUB_SHA on every step, so a push run knows the commit it is
# meant to be testing without the workflow having to pass it. E2E_EXPECT_COMMIT overrides it for a
# hand-run. A pull request, the nightly and a manual dispatch do not wait: their commit is not meant
# to be live, and waiting would only turn a real answer into a timeout.
EXPECT="${E2E_EXPECT_COMMIT:-}"
if [ -z "$EXPECT" ] && [ "${GITHUB_EVENT_NAME:-}" = "push" ]; then
  EXPECT="${GITHUB_SHA:-}"
fi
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
fi

# The commit that was actually tested, in the log and on the run page.
echo "production commit tested: ${LIVE_COMMIT:-unknown}"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  echo "- production commit tested: \`${LIVE_COMMIT:-unknown}\`" >> "$GITHUB_STEP_SUMMARY"
fi

if run_once; then
  if passed_something; then
    exit 0
  fi
  echo "::error::No live check passed. The suite skipped or never started, and a silent skip is not health."
  exit 1
fi

if quota_refused; then
  echo "::warning::The AI provider refused this run for quota (429). Waiting 120s and trying once more."
  sleep 120
  if run_once && passed_something; then
    exit 0
  fi
  if quota_refused; then
    echo "::error::Quota, not code: the AI provider refused these checks twice (429). This run proves nothing about the app either way. Check the provider's daily allowance and the app's ai_daily_requests cap, then re-run."
    exit 1
  fi
fi

echo "::error::The live AI checks failed. The log above names the check and what the API answered."
exit 1
