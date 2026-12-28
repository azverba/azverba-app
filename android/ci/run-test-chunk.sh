#!/usr/bin/env bash
# Run one chunk of the Android unit-test suite.
#
# The whole suite does not fit in one test JVM: it is 70+ Robolectric classes
# (Compose UI tests included), and a single JVM either runs out of heap or is
# killed by the OOM killer. So CI splits the classes across several jobs, and
# this script is the splitter. It is deterministic: the class list is sorted and
# taken modulo the chunk count, so every class runs in exactly one chunk and a
# newly added *Test.kt joins a chunk on its own without editing any list.
#
# Usage: ci/run-test-chunk.sh <chunk-index> <chunk-count>
# Env:   QE_TEST_HEAP (default 2g), QE_FORK_EVERY (default 8)
set -euo pipefail

CHUNK="${1:?usage: run-test-chunk.sh <chunk-index> <chunk-count>}"
CHUNKS="${2:?usage: run-test-chunk.sh <chunk-index> <chunk-count>}"
cd "$(dirname "$0")/.." # android/

mapfile -t CLASSES < <(
  find app/src/test/java/com/qenglish/app -maxdepth 1 -name '*Test.kt' -printf '%f\n' \
    | sed 's/\.kt$//' | sort
)
TOTAL=${#CLASSES[@]}
[ "$TOTAL" -gt 0 ] || { echo "no test classes found" >&2; exit 1; }

ARGS=()
MINE=()
for i in "${!CLASSES[@]}"; do
  if (( i % CHUNKS == CHUNK )); then
    MINE+=("${CLASSES[$i]}")
    ARGS+=(--tests "com.qenglish.app.${CLASSES[$i]}")
  fi
done

echo "chunk $CHUNK of $CHUNKS: ${#MINE[@]} of $TOTAL test classes"
printf '  %s\n' "${MINE[@]}"

# -PqeTestHeap / -PqeForkEvery are read by android/app/build.gradle.kts. forkEvery
# restarts the test JVM every N classes, which is what keeps a chunk inside the
# runner's memory even when a few classes are heavy.
#
# The report below runs whether or not the build is green: a red chunk still has
# to say how many tests ran and which ones failed, or the numbers are missing
# exactly when they matter.
GRADLE_LOG=/tmp/chunk-gradle.log

# Maven Central rate-limits the shared IPs of hosted runners: a cold dependency (a new test
# library is enough) can come back "Received status code 429" and kill a chunk that has nothing
# wrong with it. That is infrastructure, so it gets one retry after a wait, and if it still
# refuses the run says so in plain words instead of reporting a broken build.
run_gradle() {
  ./gradlew --no-daemon --stacktrace \
    -PqeTestHeap="${QE_TEST_HEAP:-2g}" \
    -PqeForkEvery="${QE_FORK_EVERY:-8}" \
    :app:testDebugUnitTest "${ARGS[@]}" 2>&1 | tee "$GRADLE_LOG"
  return "${PIPESTATUS[0]}"
}

throttled() { grep -qE "429|Too Many Requests" "$GRADLE_LOG" 2>/dev/null; }

STATUS=0
run_gradle || STATUS=$?
if [ "$STATUS" -ne 0 ] && throttled; then
  echo "::warning::Maven Central refused a dependency download (429). Waiting 90s, then running this chunk once more."
  sleep 90
  STATUS=0
  run_gradle || STATUS=$?
  if [ "$STATUS" -ne 0 ] && throttled; then
    echo "::error::Dependency download refused for rate limiting (429), not a test failure. This chunk proves nothing about the code either way."
  fi
fi

python3 - "$CHUNK" "$CHUNKS" "$STATUS" <<'PY'
import glob, os, sys, xml.etree.ElementTree as ET

chunk, chunks, gradle_status = sys.argv[1], sys.argv[2], int(sys.argv[3])
tests = failures = errors = skipped = 0
failing = []
for path in glob.glob("app/build/test-results/testDebugUnitTest/*.xml"):
    root = ET.parse(path).getroot()
    tests += int(root.get("tests", 0))
    failures += int(root.get("failures", 0))
    errors += int(root.get("errors", 0))
    skipped += int(root.get("skipped", 0))
    for case in root.iter("testcase"):
        for bad in list(case.findall("failure")) + list(case.findall("error")):
            msg = (bad.get("message") or bad.text or "").strip().splitlines()
            first = msg[0][:300] if msg else "no message"
            failing.append("%s#%s: %s" % (case.get("classname"), case.get("name"), first))
            # A red chunk has to say why, not only which test. Without the trace the
            # message is "condition still not satisfied", which cannot tell a slow
            # runner apart from a screen that never renders. Keep it bounded: the
            # first frames name the waiting line, and the test's own printed output
            # (semantics dumps, cache state) is the evidence a reader needs.
            detail = (bad.text or "").strip().splitlines()
            if detail:
                failing.append("    trace: " + " | ".join(l.strip() for l in detail[:12]))
            out = case.find("system-out")
            if out is not None and out.text:
                marks = [
                    l.strip() for l in out.text.splitlines()
                    if l.strip() and ("SEMANTICS" in l or ">>>" in l or "TIMEOUT" in l)
                ]
                if marks:
                    failing.append("    printed: " + " | ".join(marks[-6:])[:1200])
            failing.append("    time: %ss" % case.get("time", "?"))

passed = tests - failures - errors - skipped
print("chunk %s/%s: %d tests, %d passed, %d failed, %d errors, %d skipped"
      % (chunk, chunks, tests, passed, failures, errors, skipped))
if failing:
    print("failing tests:")
    for line in failing[:40]:
        print("  " + line)

summary = "| chunk %s/%s | %d | %d | %d | %d | %d |" % (chunk, chunks, tests, passed, failures, errors, skipped)
with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as fh:
    fh.write(summary + "\n")
    if failing:
        fh.write("\n")
        for line in failing[:40]:
            fh.write("- `%s`\n" % line)

sys.exit(1 if (gradle_status or failures or errors) else 0)
PY
