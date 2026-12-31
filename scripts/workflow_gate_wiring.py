#!/usr/bin/env python3
"""Fail unless every gated workflow is wired to its own coverage check.

A gate job is only worth its check if it reads its own workflow. Retargeting ci.yml's gate at
android.yml, or deleting the coverage step, would leave ci.yml uncovered while everything stayed
green. This asserts, for each workflow, that the file it names is itself and that the step is there.

Usage: workflow_gate_wiring.py
"""

from __future__ import annotations

import pathlib
import sys

import yaml

# production-gate.yml is the workflow that judges everything else, so it has to carry both of its
# own steps. Without this, deleting the guard step would leave every other check green while the
# only thing that forbids a disabled check was gone.
GATE_WORKFLOW = ".github/workflows/production-gate.yml"
GATE_WORKFLOW_SCRIPTS = ["production_guard.py", "production_gate.py"]

GATED = [
    ".github/workflows/ci.yml",
    ".github/workflows/android.yml",
    ".github/workflows/android-emulator-gate.yml",
    ".github/workflows/acceptance.yml",
]
GATE_JOB = "gate"


def main() -> int:
    problems: list[str] = []
    for path in GATED:
        file = pathlib.Path(path)
        if not file.exists():
            problems.append(f"{path}: missing")
            continue
        text = file.read_text()
        document = yaml.safe_load(text) or {}
        jobs = document.get("jobs") or {}
        if GATE_JOB not in jobs:
            problems.append(f"{path}: no job named {GATE_JOB}")
            continue
        expected = f"workflow_gate_coverage.py {path} {GATE_JOB}"
        if expected not in text:
            problems.append(f"{path}: its gate does not run its own coverage check ({expected!r})")
        for other in GATED:
            if other == path:
                continue
            if f"workflow_gate_coverage.py {other}" in text:
                problems.append(f"{path}: its gate runs the coverage check of {other}")
    gate_workflow = pathlib.Path(GATE_WORKFLOW)
    if not gate_workflow.exists():
        problems.append(f"{GATE_WORKFLOW}: missing")
    else:
        lines = [
            line for line in gate_workflow.read_text().splitlines()
            if not line.lstrip().startswith("#")
        ]
        for script in GATE_WORKFLOW_SCRIPTS:
            invocation = f"python3 scripts/{script}"
            if not any(invocation in line for line in lines):
                problems.append(f"{GATE_WORKFLOW}: it does not run {script} ({invocation!r})")

    if problems:
        for problem in problems:
            print(f"::error::{problem}")
        print("PRODUCTION GATE WIRING: FAILED")
        return 1
    print(
        f"PRODUCTION GATE WIRING: PASSED - {len(GATED)} workflows each cover themselves, "
        f"and {GATE_WORKFLOW} runs both of its own steps"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
