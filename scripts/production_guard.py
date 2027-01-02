#!/usr/bin/env python3
"""Refuse to let a check be softened on the path to production.

This is a guard, not a proof. It catches the ways a check is weakened today:

  * continue-on-error in any workflow or helper script,
  * a retry on the path to production: a retry action in a workflow, a pytest rerun flag, a
    rerun plugin in a requirements file, or a shell loop that wraps a test command,
  * a test command, or a script under ci/ or scripts/, followed by "|| true" or "|| :",
  * pytest exclusions (--ignore, --deselect, -p no:) on a pytest line, and a marker or name
    selection (-k, -m) on a pytest line, plus the same flags inside addopts in pyproject.toml,
    pytest.ini, setup.cfg or tox.ini,
  * gradle ignoreFailures; a gradle test task narrowed with --tests, unless it is the one reviewed
    narrowing named in ALLOWED_GRADLE_NARROWING; and a gradle test task skipped with -x,
  * @Ignore or @Disabled in Android test sources,
  * a fixed Thread.sleep in Android test sources outside WaitHarness.kt, the one waiting
    harness: a test waits for the condition it asserts on, it does not guess a duration,
  * a Handler built in app sources without the main looper, and an imperative dialog
    (AlertDialog.Builder, Dialog, TimePickerDialog, DatePickerDialog, ProgressDialog) built
    in app sources outside the reviewed list below: both belong on the main dispatcher, and a
    source scan cannot see which dispatcher a new call site runs on, so a new one is a finding
    for review rather than a silent pass. Compose AlertDialog is a composable and is not
    flagged; it can only be composed on the main thread.

Known gaps, deliberately not closed here:

  * the gate breaks its wait loop as soon as every known run is complete, without one quiet poll
    first, so a check run that GitHub creates a moment after its workflow run completes could in
    principle be missed on the first pass,
  * pytest's norecursedirs and testpaths can hide tests without any flag appearing on a command
    line, and this guard does not read them,
  * "-p no:" is flagged on sight, which also flags a legitimate plugin disable such as
    -p no:cacheprovider,
  * the gate's own summary line counts an allowed skip among the green checks, which reads better
    than it is,
  * a retry that is built across several lines, in a helper function, or inside a test itself, and
    a retry offered by a runner flag this list does not know,
  * a test file that was deleted or renamed, a test that returns early, an assertion weakened by
    hand, an exclusion through a mechanism that does not exist yet, and anything outside the paths
    scanned below,
  * a script invoked without a leading ./ or a slash (bare "scripts/x.sh"): nothing in the repo is
    written that way today, and the pattern requires the path separator,
  * the gradle task is the first :app: token on the line, so a compile task placed before the test
    task gives a false positive rather than a false pass.

A green guard means none of the known softeners is present. It does not mean the suite is whole.

The floor this leaves, stated rather than implied: the step that runs the gate could itself be
neutered (a "|| true", a step deleted, this script edited to skip the guard). Nothing in these
scripts can make that impossible, because the thing that would have to be trusted is the same
workflow being checked. The last line of defence is review of every workflow change plus branch
protection on main, which is why the gate asks for it.

Patterns are assembled from fragments so that this file does not match itself.
"""

from __future__ import annotations

import pathlib
import re
import sys

ROOT = pathlib.Path(".")

CONTINUE_ON_ERROR = "continue-on-" + "error"
PYTEST_FLAGS = ["--" + "ignore", "--" + "deselect", "-p no:", "--" + "reruns", "--" + "rerun-failed"]

# A retry is the same softening as continue-on-error wearing a different coat: it turns a red
# result into a green one without anyone deciding that the failure was acceptable.
RETRY_ACTION = re.compile(r"uses:\s*\S*retry", re.IGNORECASE)
RETRY_LOOP = re.compile(r"\b(for\s+\w+\s+in\b|until\s|while\s)")
RETRY_PLUGINS = ("rerunfailures", "pytest-retry", "pytest_retry")
# A marker or name selection, e.g. pytest -k "signin" or pytest -m "not slow". The -m that invokes
# the pytest module (python -m pytest) is not a selection, which is why this looks after "pytest".
PYTEST_SELECTION = re.compile(r"pytest\b[^\n]*\s(-k|-m)\s+[\"']?[^\s\"']")

# Test runners, plus any script under ci/ or scripts/, so a runner added later needs no new entry.
TEST_COMMAND = re.compile(
    r"\b(pytest|gradlew|npm\s+(run\s+)?test|go\s+test|ctest|tox)\b"
    r"|(^|\s)(\./)?[\w./-]*(^|/)(ci|scripts)/[\w./-]+\.sh\b"
)
SOFT_FAIL = re.compile(r"\|\|\s*(true|:)\s*($|[;|&])")

# Gradle: the tasks this repo actually runs are :app:testDebugUnitTest, :app:testReleaseUnitTest
# and :app:check, invoked as ./gradlew ... :app:<task>.
GRADLE = re.compile(r"\bgradlew?\b")
GRADLE_TASK = re.compile(r"(?::[\w.-]+)*:(test[\w]*|check|connected[\w]*AndroidTest)\b|\btest(?:Debug|Release)UnitTest\b")
GRADLE_TESTS_FLAG = re.compile(r"--tests\s+\"?([^\s\"]+)\"?")

# The one reviewed narrowing: a single-class check of the API base variant that runs *alongside*
# the full suite, not instead of it. Anything else narrowed is a finding.
ALLOWED_GRADLE_NARROWING = {("testReleaseUnitTest", "com.qenglish.app.ApiBaseVariantTest")}

# The only file exempt from the pytest-selection rule: it uses -m to choose free versus live AI
# calls, which selects work rather than hiding it, and it is not on the production path.
E2E_MARKER_SCRIPT = "backend/tests/e2e/run_live.sh"

# The one file allowed to sleep: the waiting harness polls a condition there, once, instead of
# every test guessing its own duration. Anywhere else a fixed sleep is a finding.
WAIT_HARNESS = "android/app/src/test/java/com/qenglish/app/WaitHarness.kt"
FIXED_SLEEP = "Thread." + "sleep"

# Imperative dialog constructions reviewed as running on the main thread: the reminder time
# picker is built inside a Compose onClick, which runs on main. A new construction anywhere
# else is flagged until it is reviewed and named here with its reason.
REVIEWED_DIALOGS = {
    ("android/app/src/main/java/com/qenglish/app/Reminders.kt", "TimePickerDialog"),
}
HANDLER_CONSTRUCTION = re.compile(r"\bHandler\s*\(")
DIALOG_CONSTRUCTION = re.compile(
    r"\b(AlertDialog\.Builder|TimePickerDialog|DatePickerDialog|ProgressDialog|Dialog)\s*\("
)


def read(path: pathlib.Path) -> list[str]:
    try:
        return path.read_text(errors="replace").splitlines()
    except OSError as error:
        print(f"::error::{path}: cannot be read ({error}); the guard fails closed")
        raise SystemExit(1)


def scan_shell_like(path: pathlib.Path, findings: list[str]) -> None:
    allow_selection = path.as_posix() == E2E_MARKER_SCRIPT
    for number, line in enumerate(read(path), start=1):
        stripped = line.strip()
        if stripped.startswith("#"):
            continue
        if CONTINUE_ON_ERROR in line:
            findings.append(f"{path}:{number}: {CONTINUE_ON_ERROR}")
        if "pytest" in line and any(flag in line for flag in PYTEST_FLAGS):
            findings.append(f"{path}:{number}: pytest exclusion flag")
        if not allow_selection and PYTEST_SELECTION.search(line):
            findings.append(f"{path}:{number}: pytest selects a subset of tests")
        if TEST_COMMAND.search(line) and SOFT_FAIL.search(line):
            findings.append(f"{path}:{number}: a test command swallows its exit code")
        if RETRY_ACTION.search(line):
            findings.append(f"{path}:{number}: a retry action on the path to production")
        if TEST_COMMAND.search(line) and RETRY_LOOP.search(line):
            findings.append(f"{path}:{number}: a test command inside a retry loop")
        if GRADLE.search(line) and GRADLE_TASK.search(line):
            if re.search(r"(^|\s)-x\s+\S", line):
                findings.append(f"{path}:{number}: gradle test task excluded with -x")
            task_match = re.search(r":app:(\w+)", line)
            task = task_match.group(1) if task_match else ""
            for narrowed in GRADLE_TESTS_FLAG.findall(line):
                if (task, narrowed) not in ALLOWED_GRADLE_NARROWING:
                    findings.append(
                        f"{path}:{number}: gradle test narrowed with --tests {narrowed} on {task or 'a task'}"
                    )


def scan_addopts(path: pathlib.Path, findings: list[str]) -> None:
    if not path.exists():
        return
    for number, line in enumerate(read(path), start=1):
        if "addopts" not in line:
            continue
        if any(flag in line for flag in PYTEST_FLAGS) or re.search(r"addopts[^\n]*\s(-k|-m)\s", line):
            findings.append(f"{path}:{number}: addopts excludes tests")


def scan_android_sources(findings: list[str]) -> None:
    """The harness and main-dispatcher rules over the Android sources."""
    for pattern in ("**/src/test/**/*.kt", "**/src/androidTest/**/*.kt"):
        for path in sorted((ROOT / "android").glob(pattern)):
            if path.as_posix().endswith(WAIT_HARNESS):
                continue
            for number, line in enumerate(read(path), start=1):
                if line.strip().startswith("//"):
                    continue
                if FIXED_SLEEP in line:
                    findings.append(
                        f"{path}:{number}: a fixed sleep outside the waiting harness; "
                        "wait for the condition instead (WaitHarness.kt)"
                    )
    for path in sorted((ROOT / "android").glob("**/src/main/**/*.kt")):
        lines = read(path)
        # Dialog( is the Compose composable when the file imports it from Compose, and the
        # imperative android.app.Dialog otherwise. Only the imperative one can be built off
        # the main thread, so only it is flagged.
        compose_dialog = any(
            "androidx.compose.ui.window.Dialog" in line for line in lines
        )
        for number, line in enumerate(lines, start=1):
            if line.strip().startswith("//"):
                continue
            if HANDLER_CONSTRUCTION.search(line) and "getMainLooper" not in line:
                findings.append(
                    f"{path}:{number}: a Handler built without the main looper; "
                    "main-thread work belongs on the main dispatcher"
                )
            for match in DIALOG_CONSTRUCTION.finditer(line):
                if match.group(1) == "Dialog" and compose_dialog:
                    continue
                if not any(path.as_posix().endswith(reviewed) and match.group(1) == kind
                           for reviewed, kind in REVIEWED_DIALOGS):
                    findings.append(
                        f"{path}:{number}: an imperative {match.group(1)} built outside the "
                        "reviewed list; a dialog belongs on the main dispatcher, so a new "
                        "construction is reviewed and named in production_guard.py first"
                    )


def collect() -> list[str]:
    """Return every finding in the tree, for callers that run this in process."""
    findings: list[str] = []

    for path in sorted((ROOT / ".github" / "workflows").glob("*.yml")):
        scan_shell_like(path, findings)

    for path in sorted((ROOT / "scripts").glob("*.sh")):
        scan_shell_like(path, findings)
    for path in sorted((ROOT / "backend").rglob("*.sh")):
        scan_shell_like(path, findings)
    for path in sorted((ROOT / "android" / "ci").rglob("*")):
        if path.is_file() and path.suffix in (".sh", ".yml", ".yaml"):
            scan_shell_like(path, findings)

    for requirement in sorted(ROOT.glob("**/requirements*.txt")):
        for number, line in enumerate(read(requirement), start=1):
            lowered = line.lower()
            if any(plugin in lowered for plugin in RETRY_PLUGINS):
                findings.append(f"{requirement}:{number}: a rerun plugin on the path to production")

    for name in ("pyproject.toml", "pytest.ini", "setup.cfg", "tox.ini"):
        scan_addopts(ROOT / name, findings)
        scan_addopts(ROOT / "backend" / name, findings)

    for path in sorted((ROOT / "android").glob("**/build.gradle*")):
        for number, line in enumerate(read(path), start=1):
            if "ignoreFailures" in line:
                findings.append(f"{path}:{number}: gradle ignoreFailures")

    for pattern in ("**/src/test/**/*.kt", "**/src/test/**/*.java",
                    "**/src/androidTest/**/*.kt", "**/src/androidTest/**/*.java"):
        for path in sorted((ROOT / "android").glob(pattern)):
            for number, line in enumerate(read(path), start=1):
                stripped = line.strip()
                if stripped.startswith("@Ignore") or stripped.startswith("@Disabled"):
                    findings.append(f"{path}:{number}: a test is disabled")

    scan_android_sources(findings)

    return findings


def main() -> int:
    findings = collect()
    if findings:
        for finding in findings:
            print(f"::error::{finding}")
        print("PRODUCTION GUARD: FAILED")
        return 1
    print("PRODUCTION GUARD: PASSED - no known softener on the path to production")
    print("This is a guard, not a proof: see the docstring for what it cannot see.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
