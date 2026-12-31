#!/usr/bin/env python3
"""Refuse to let a check be softened on the path to production.

This is a guard, not a proof. It catches the ways a check is weakened today:

  * continue-on-error in any workflow or helper script,
  * a test command followed by "|| true" in any workflow or helper script,
  * pytest exclusions (--ignore, --deselect, -k, -m, -p no:) on a pytest line in a workflow or
    helper script, and the same flags inside addopts in pyproject.toml, pytest.ini, setup.cfg or
    tox.ini,
  * gradle ignoreFailures, and a gradle test command narrowed with --tests or skipping with -x,
  * @Ignore or @Disabled in Android test sources.

It cannot see, and does not claim to see:

  * a test file that was deleted or renamed, because it reads the tree in front of it and has no
    memory of what used to be there,
  * a test that returns early, or a conditional inside a test, or an assertion weakened by hand,
  * an exclusion added through a mechanism that does not exist yet (a new config format, a new
    runner, a wrapper that swallows an exit code),
  * anything outside the paths scanned below.

A green guard means none of the known softeners is present. It does not mean the suite is whole.
That is why the gate also requires every workflow to have actually run and finished green.

Patterns are assembled from fragments so that this file does not match itself.
"""

from __future__ import annotations

import pathlib
import re
import sys

ROOT = pathlib.Path(".")

CONTINUE_ON_ERROR = "continue-on-" + "error"
PYTEST_FLAGS = ["--" + "ignore", "--" + "deselect", "-p no:"]
# A marker or name selection, e.g. pytest -k "signin" or pytest -m "not slow". The -m that invokes
# the pytest module (python -m pytest) is not a selection, which is why this looks after "pytest".
PYTEST_SELECTION = re.compile(r"pytest\b[^\n]*\s(-k|-m)\s+[\"']?[^\s\"']")
TEST_COMMAND = re.compile(r"\b(pytest|gradlew|npm\s+(run\s+)?test|go\s+test|ctest|tox)\b")
SOFT_FAIL = re.compile(r"\|\|\s*(true|:)\s*$|\|\|\s*(true|:)\s*[;|]")
GRADLE_TEST = re.compile(r"\bgradlew?\b.*\b(test|connectedAndroidTest|check)\b")


def read(path: pathlib.Path) -> list[str]:
    try:
        return path.read_text(errors="replace").splitlines()
    except OSError as error:
        print(f"::error::{path}: cannot be read ({error}); the guard fails closed")
        raise SystemExit(1)


def scan_shell_like(path: pathlib.Path, findings: list[str], allow_selection: bool = False) -> None:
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
        if GRADLE_TEST.search(line) and ("--tests" in line or re.search(r"\s-x\s", line)):
            findings.append(f"{path}:{number}: gradle test narrowed or skipped")


def scan_addopts(path: pathlib.Path, findings: list[str]) -> None:
    if not path.exists():
        return
    for number, line in enumerate(read(path), start=1):
        if "addopts" not in line:
            continue
        if any(flag in line for flag in PYTEST_FLAGS) or re.search(r"addopts[^\n]*\s(-k|-m)\s", line):
            findings.append(f"{path}:{number}: addopts excludes tests")


def main() -> int:
    findings: list[str] = []

    for path in sorted((ROOT / ".github" / "workflows").glob("*.yml")):
        scan_shell_like(path, findings)

    for path in sorted((ROOT / "scripts").glob("*.sh")):
        scan_shell_like(path, findings)
    for path in sorted((ROOT / "backend").rglob("*.sh")):
        # backend/tests/e2e is the AI harness: its -m marker chooses free vs live calls, which
        # selects work rather than hiding it, and it is not on the production path. Every other
        # rule still applies there.
        scan_shell_like(path, findings, allow_selection="tests/e2e" in path.as_posix())
    for path in sorted((ROOT / "android" / "ci").rglob("*")):
        if path.is_file() and path.suffix in (".sh", ".yml", ".yaml"):
            scan_shell_like(path, findings)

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
