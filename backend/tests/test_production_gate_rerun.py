"""The production gate refuses a result that needed a rerun.

A job that failed and then passed on a re-run leaves a latest check that reads exactly like a
first-time pass; the workflow run's run_attempt is where that history survives. These cases pin
the gate's reading of it: first attempts pass this check, anything else fails it, and the gate's
own run is the one exclusion because it judges the others rather than relying on itself.
"""

import os
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
os.environ.setdefault("GITHUB_REPOSITORY", "azverba/azverba-app")
os.environ.setdefault("GITHUB_SHA", "0" * 40)
os.environ.setdefault("GITHUB_RUN_ID", "999999")
os.environ.setdefault("GITHUB_TOKEN", "test-placeholder")

import production_gate as gate  # noqa: E402

OWN = "999999"


def run(name, attempt, run_id=1, conclusion="success"):
    return {"id": run_id, "name": name, "run_attempt": attempt, "conclusion": conclusion}


def test_first_attempt_runs_have_no_rerun_problem():
    runs = [run(name, 1, run_id=index) for index, name in enumerate(gate.EXPECTED_WORKFLOWS)]
    assert gate.rerun_problems(runs, own_run_id=OWN) == []


def test_a_rerun_android_run_fails_even_when_it_finished_green():
    runs = [run("Android", 2)]
    problems = gate.rerun_problems(runs, own_run_id=OWN)
    assert len(problems) == 1
    assert "Android" in problems[0]
    assert "attempt 2" in problems[0]


def test_a_rerun_in_a_workflow_outside_the_expected_set_still_fails():
    # The gate waits for every run on the commit and judges every check, so a rerun in any run
    # present on the commit is refused, not only in the four expected workflows.
    problems = gate.rerun_problems([run("AI end to end", 3)], own_run_id=OWN)
    assert len(problems) == 1
    assert "AI end to end" in problems[0]


def test_a_superseded_rerun_is_not_laundered_by_a_later_fresh_run():
    runs = [run("Android", 2, run_id=1), run("Android", 1, run_id=2)]
    problems = gate.rerun_problems(runs, own_run_id=OWN)
    assert len(problems) == 1
    assert "attempt 2" in problems[0]


def test_the_gates_own_rerun_is_the_one_exclusion():
    runs = [run("production gate", 2, run_id=int(OWN)), run("CI", 1, run_id=2)]
    assert gate.rerun_problems(runs, own_run_id=OWN) == []


def test_a_missing_or_unusable_attempt_fails_closed():
    for attempt in (None, 0, "2", True):
        problems = gate.rerun_problems([run("CI", attempt)], own_run_id=OWN)
        assert len(problems) == 1, attempt
        assert "fails closed" in problems[0]


def test_a_first_attempt_failure_is_left_to_the_conclusion_check():
    # Preserving the existing behaviour for other cases: a red first attempt is already failed
    # by the conclusion checks in main(), so the rerun check adds nothing for it.
    assert gate.rerun_problems([run("CI", 1, conclusion="failure")], own_run_id=OWN) == []
