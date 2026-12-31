#!/usr/bin/env python3
"""Fail unless every gated workflow is wired to its own coverage check, and the gate is wired in.

A gate job is only worth its check if it reads its own workflow. Retargeting ci.yml's gate at
android.yml, or deleting the coverage step, would leave ci.yml uncovered while everything stayed
green.

This reads text, not YAML, so it has no dependency and can run in process inside production_gate.py.

Usage: workflow_gate_wiring.py   (exit 0 wired, 1 not)
"""

from __future__ import annotations

import pathlib
import sys

# production-gate.yml is the workflow that judges everything else. It must run production_gate.py,
# which itself runs this check and the guard in process: there is no separate guard step to weaken.
GATE_WORKFLOW = ".github/workflows/production-gate.yml"
GATE_INVOCATION = "python3 scripts/production_gate.py"

GATED = [
    ".github/workflows/ci.yml",
    ".github/workflows/android.yml",
    ".github/workflows/android-emulator-gate.yml",
    ".github/workflows/acceptance.yml",
]
GATE_JOB = "gate"


def live_lines(path: pathlib.Path) -> list[str]:
    return [
        line for line in path.read_text(errors="replace").splitlines()
        if not line.lstrip().startswith("#")
    ]


def collect() -> list[str]:
    problems: list[str] = []
    for path in GATED:
        file = pathlib.Path(path)
        if not file.exists():
            problems.append(f"{path}: missing")
            continue
        lines = live_lines(file)
        if not any(line.strip() == f"{GATE_JOB}:" for line in lines):
            problems.append(f"{path}: no job named {GATE_JOB}")
        expected = f"workflow_gate_coverage.py {path} {GATE_JOB}"
        if not any(expected in line for line in lines):
            problems.append(f"{path}: its gate does not run its own coverage check ({expected!r})")
        for other in GATED:
            if other != path and any(f"workflow_gate_coverage.py {other}" in line for line in lines):
                problems.append(f"{path}: its gate runs the coverage check of {other}")

    gate_workflow = pathlib.Path(GATE_WORKFLOW)
    if not gate_workflow.exists():
        problems.append(f"{GATE_WORKFLOW}: missing")
    elif not any(GATE_INVOCATION in line for line in live_lines(gate_workflow)):
        problems.append(f"{GATE_WORKFLOW}: it does not run {GATE_INVOCATION!r}")
    return problems


def main() -> int:
    problems = collect()
    if problems:
        for problem in problems:
            print(f"::error::{problem}")
        print("PRODUCTION GATE WIRING: FAILED")
        return 1
    print(
        f"PRODUCTION GATE WIRING: PASSED - {len(GATED)} workflows each cover themselves, "
        f"and {GATE_WORKFLOW} runs the gate"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
