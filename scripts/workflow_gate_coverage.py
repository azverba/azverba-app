#!/usr/bin/env python3
"""Fail unless a workflow's gate job needs every other job in that workflow.

Without this check, needs completeness is held by habit: a job added later can fail or be skipped
while the gate stays green, because nothing compares the gate's needs with the workflow's jobs.

Usage: workflow_gate_coverage.py <workflow file> <gate job id>
"""

from __future__ import annotations

import pathlib
import sys

import yaml


def main(path: str, gate_job: str) -> int:
    document = yaml.safe_load(pathlib.Path(path).read_text()) or {}
    jobs = document.get("jobs") or {}
    if gate_job not in jobs:
        print(f"::error::{path}: there is no job named {gate_job!r}")
        return 1
    needs = jobs[gate_job].get("needs") or []
    if isinstance(needs, str):
        needs = [needs]
    others = set(jobs) - {gate_job}
    missing = sorted(others - set(needs))
    extra = sorted(set(needs) - others)
    if missing:
        print(f"::error::{path}: gate needs is missing {', '.join(missing)}")
    if extra:
        print(f"::error::{path}: gate needs names jobs that do not exist: {', '.join(extra)}")
    if missing or extra:
        return 1
    print(f"{path}: gate needs covers all {len(others)} other jobs ({', '.join(sorted(others))})")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print("usage: workflow_gate_coverage.py <workflow file> <gate job id>")
        raise SystemExit(2)
    raise SystemExit(main(sys.argv[1], sys.argv[2]))
