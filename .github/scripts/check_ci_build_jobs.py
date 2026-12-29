#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when the build jobs of ``ci.yml`` do not have the shape that runs the whole build.

The jobs share the tasks of ``./gradlew build``, and the backend's tests run in ``backendTestParts``
parts (REQ-OPS-074). This gate compares the workflow with that shape instead of searching it for
known mistakes, so a deliberate change of the split changes this file as well:

* each job requests and excludes exactly the tasks below, without another Gradle option;
* a build job and its steps carry no key that could skip them or hide their failure;
* the coverage job checks the results of every part;
* the required check runs always, compares the result of every build job and carries no key that could
  change its script or its result.

Usage: ``check_ci_build_jobs.py [--selftest]``. Exit 1 on a problem.
"""

from __future__ import annotations

import sys
from collections.abc import Callable
from pathlib import Path

import yaml

WORKFLOW = Path(__file__).resolve().parents[2] / ".github" / "workflows" / "ci.yml"
PARTS_PROPERTY = "ORG_GRADLE_PROJECT_backendTestParts"
CHECKS_ACTION = "./.github/actions/gradle-checks"
MATRIX_TASKS = "${{ matrix.tasks }}"
RESULTS_CHECK = (
    'python3 .github/scripts/check_test_parts.py "$RUNNER_TEMP/backend-test-data" testInventory'
)
BACKEND_BUILD = ":backend:build"
COVERAGE_TASKS = {":backend:jacocoTestReport", ":backend:jacocoTestCoverageVerification"}

NOT_ON_PUSH = "github.event_name != 'push'"
CONDITIONS = {
    "backend": NOT_ON_PUSH,
    "remainder": NOT_ON_PUSH,
    "coverage": NOT_ON_PUSH,
    "main": (
        "${{ !cancelled() && github.event_name == 'push' && github.ref == 'refs/heads/main' "
        "&& github.ref_protected && needs.supersede.outputs.skip != 'true' }}"
    ),
}
JOB_KEYS = {
    "name",
    "needs",
    "if",
    "runs-on",
    "timeout-minutes",
    "permissions",
    "strategy",
    "steps",
}
JUDGE_KEYS = JOB_KEYS - {"strategy"}
STEP_KEYS = {"name", "uses", "with", "run"}

JUDGE = "build"
JUDGE_JOB = {
    "name": "Build, Test & Lint",
    "needs": ["supersede", *CONDITIONS],
    "if": "${{ always() && needs.supersede.outputs.skip != 'true' }}",
}
JUDGE_ENV = {
    "EVENT_NAME": "${{ github.event_name }}",
    **{job.upper(): f"${{{{ needs.{job}.result }}}}" for job in CONDITIONS},
}
JUDGE_SCRIPT = """\
if [ "$EVENT_NAME" = push ]; then
  required=success
  ended="$MAIN"
else
  required='success success success'
  ended="$BACKEND $REMAINDER $COVERAGE"
fi
if [ "$ended" != "$required" ]; then
  echo "::error::the build jobs of this run ended with '${ended}'"
  exit 1
fi
"""

Tasks = tuple[set[str], set[str]]


def expected_tasks(count: int) -> dict[str, Tasks]:
    """Return the requested and the excluded tasks of every leg for a number of test parts."""
    parts = [f":backend:testPart{index}" for index in range(1, count + 1)]
    legs: dict[str, Tasks] = {
        f"backend {index}": ({part}, set()) for index, part in enumerate(parts[:-1], start=1)
    }
    legs[f"backend {count}"] = (
        {BACKEND_BUILD, parts[-1], ":backend:testInventory"},
        {*parts[:-1], *COVERAGE_TASKS},
    )
    legs["remainder"] = ({"build"}, {BACKEND_BUILD})
    legs["coverage"] = (COVERAGE_TASKS, set(parts))
    legs["main"] = ({"build"}, set())
    return legs


def split_tasks(arguments: str) -> Tasks:
    """Return the requested and the excluded tasks; an unknown option counts as requested."""
    requested, excluded = set(), set()
    words = iter(arguments.split())
    for word in words:
        if word == "-x":
            excluded.add(next(words, ""))
        else:
            requested.add(word)
    return requested, excluded


def actual_tasks(jobs: dict) -> dict[str, Tasks]:
    """Return the tasks of every leg of the build jobs."""
    legs = {}
    for name in CONDITIONS:
        job = jobs[name]
        tasks = " ".join(
            step["with"]["tasks"] for step in job["steps"] if step.get("uses") == CHECKS_ACTION
        )
        matrix = job.get("strategy", {}).get("matrix", {}).get("include")
        for leg in matrix or [{"part": ""}]:
            legs[f"{name} {leg['part']}".strip()] = split_tasks(
                tasks.replace(MATRIX_TASKS, leg.get("tasks", ""))
            )
    return legs


def task_problems(actual: dict[str, Tasks], expected: dict[str, Tasks]) -> list[str]:
    """Return every leg that is missing, unknown or runs other tasks than expected."""
    found = [f"{leg} is missing" for leg in expected if leg not in actual]
    for leg, tasks in actual.items():
        if leg not in expected:
            found.append(f"{leg} is not a leg of this split")
            continue
        for kind, has, wants in zip(("request", "exclude"), tasks, expected[leg], strict=True):
            if has != wants:
                found.append(f"{leg} must {kind} {sorted(wants)}, not {sorted(has)}")
    return found


def job_problems(name: str, job: dict) -> list[str]:
    """Return what could skip a build job or one of its steps or hide a failure."""
    found = [f"{name} must not set `{key}`" for key in sorted(set(job) - JOB_KEYS)]
    if job.get("if") != CONDITIONS[name]:
        found.append(f"{name} must run on the condition {CONDITIONS[name]}")
    for step in job["steps"]:
        found += [
            f"{name}: the step '{step.get('name')}' must not set `{key}`"
            for key in sorted(set(step) - STEP_KEYS)
        ]
    return found


def judge_problems(judge: dict) -> list[str]:
    """Return what lets the required check pass without the success of every build job."""
    found = [
        f"the required check needs `{key}` to be {value}"
        for key, value in JUDGE_JOB.items()
        if judge.get(key) != value
    ]
    found += [f"the required check must not set `{key}`" for key in sorted(set(judge) - JUDGE_KEYS)]
    if len(judge["steps"]) != 1:
        found.append("the required check needs exactly one step that decides")
    step = judge["steps"][0]
    if set(step) != {"name", "env", "run"}:
        found.append("the step of the required check needs only a name, an env and a script")
    if step.get("env") != JUDGE_ENV:
        found.append(f"the required check must read {JUDGE_ENV}")
    if step.get("run") != JUDGE_SCRIPT:
        found.append(
            "the required check must compare every result as this gate's JUDGE_SCRIPT does"
        )
    return found


def check(workflow: dict) -> list[str]:
    """Return every problem of the parsed workflow; empty means the jobs run the whole build."""
    jobs = workflow["jobs"]
    count = int(workflow["env"][PARTS_PROPERTY])
    found = task_problems(actual_tasks(jobs), expected_tasks(count))
    for name in CONDITIONS:
        found += job_problems(name, jobs[name])
    results_check = " ".join(
        [RESULTS_CHECK, *(f"testPart{index}" for index in range(1, count + 1))]
    )
    if results_check not in [step.get("run", "").strip() for step in jobs["coverage"]["steps"]]:
        found.append(f"coverage must run exactly: {results_check}")
    if "defaults" in workflow:
        found.append("the workflow must not set `defaults`, which can change the shell")
    return found + judge_problems(jobs[JUDGE])


def _sample() -> dict:
    """Build a sound workflow with two test parts for the self-test."""

    def arguments(tasks: Tasks) -> str:
        requested, excluded = tasks
        return " ".join([*sorted(requested), *(f"-x {task}" for task in sorted(excluded))])

    legs = {leg: arguments(tasks) for leg, tasks in expected_tasks(2).items()}
    jobs: dict = {
        name: {
            "if": condition,
            "steps": [
                {"name": "Build", "uses": CHECKS_ACTION, "with": {"tasks": legs.get(name, "")}}
            ],
        }
        for name, condition in CONDITIONS.items()
    }
    jobs["backend"]["steps"][0]["with"]["tasks"] = MATRIX_TASKS
    jobs["backend"]["strategy"] = {
        "matrix": {"include": [{"part": str(i), "tasks": legs[f"backend {i}"]} for i in (1, 2)]}
    }
    jobs["coverage"]["steps"].insert(
        0, {"name": "Compare", "run": f"{RESULTS_CHECK} testPart1 testPart2"}
    )
    step = {"name": "Judge", "env": dict(JUDGE_ENV), "run": JUDGE_SCRIPT}
    jobs[JUDGE] = {**JUDGE_JOB, "needs": list(JUDGE_JOB["needs"]), "steps": [step]}
    return {"env": {PARTS_PROPERTY: "2"}, "jobs": jobs}


def _cases() -> list[tuple[str, Callable[[dict], object], str]]:
    """Return each way to break the sample with a part of the message that names it."""

    def legs(jobs: dict) -> list[dict]:
        return jobs["backend"]["strategy"]["matrix"]["include"]

    def edit(holder: dict, old: str, new: str, key: str = "tasks") -> None:
        if old not in holder[key]:
            raise ValueError(f"the sample has no {old!r}")
        holder[key] = holder[key].replace(old, new)

    def tasks(jobs: dict, job: str) -> dict:
        return jobs[job]["steps"][-1]["with"]

    def judge(jobs: dict) -> dict:
        return jobs[JUDGE]["steps"][0]

    return [
        (
            "a part in no job",
            lambda j: edit(legs(j)[0], ":backend:testPart1", "help"),
            "backend 1 must request",
        ),
        (
            "a part in two jobs",
            lambda j: edit(legs(j)[1], "-x :backend:testPart1", ""),
            "backend 2 must exclude",
        ),
        ("a lost leg", lambda j: legs(j).pop(0), "backend 1 is missing"),
        (
            "a leg too many",
            lambda j: legs(j).append({"part": "3", "tasks": "help"}),
            "backend 3 is not a leg",
        ),
        (
            "a check that runs nowhere",
            lambda j: edit(
                legs(j)[1], "-x :backend:testPart1", "-x :backend:testPart1 -x :backend:check"
            ),
            "backend 2 must exclude",
        ),
        (
            "the long exclude option",
            lambda j: edit(
                legs(j)[1], ":backend:build", ":backend:build --exclude-task :backend:check"
            ),
            "backend 2 must request",
        ),
        (
            "other modules left out",
            lambda j: edit(tasks(j, "remainder"), "build -x", "help -x"),
            "remainder must request",
        ),
        (
            "coverage that reruns a part",
            lambda j: edit(tasks(j, "coverage"), "-x :backend:testPart2", ""),
            "coverage must exclude",
        ),
        (
            "main without a task",
            lambda j: edit(tasks(j, "main"), "build", "help"),
            "main must request",
        ),
        (
            "a job that may fail",
            lambda j: j["backend"].update({"continue-on-error": "true"}),
            "backend must not set `continue-on-error`",
        ),
        (
            "a job with its own number of parts",
            lambda j: j["backend"].update({"env": {PARTS_PROPERTY: "3"}}),
            "backend must not set `env`",
        ),
        (
            "a job that never runs",
            lambda j: j["coverage"].update({"if": "false"}),
            "coverage must run on the condition",
        ),
        (
            "a step that may fail",
            lambda j: j["coverage"]["steps"][0].update({"continue-on-error": "true"}),
            "coverage: the step 'Compare' must not set `continue-on-error`",
        ),
        (
            "a skipped step",
            lambda j: j["remainder"]["steps"][0].update({"if": "false"}),
            "remainder: the step 'Build' must not set `if`",
        ),
        (
            "a results check that may fail",
            lambda j: edit(j["coverage"]["steps"][0], "testPart2", "testPart2 || true", "run"),
            "coverage must run exactly",
        ),
        (
            "a part the results check omits",
            lambda j: edit(j["coverage"]["steps"][0], " testPart2", "", "run"),
            "coverage must run exactly",
        ),
        (
            "a judge that does not wait for a job",
            lambda j: j[JUDGE]["needs"].remove("coverage"),
            "the required check needs `needs`",
        ),
        (
            "a judge that a failure skips",
            lambda j: j[JUDGE].update({"if": "success()"}),
            "the required check needs `if`",
        ),
        (
            "a renamed required check",
            lambda j: j[JUDGE].update({"name": "Build"}),
            "the required check needs `name`",
        ),
        *(
            (
                f"a judge with `{key}`",
                lambda j, key=key: j[JUDGE].update({key: "any"}),
                f"the required check must not set `{key}`",
            )
            for key in ("continue-on-error", "container", "defaults", "env", "outputs", "strategy")
        ),
        (
            "a result from the wrong job",
            lambda j: judge(j)["env"].update({"COVERAGE": JUDGE_ENV["BACKEND"]}),
            "the required check must read",
        ),
        (
            "a result nobody compares",
            lambda j: edit(judge(j), " $COVERAGE", "", "run"),
            "the required check must compare",
        ),
        (
            "a judge without an exit code",
            lambda j: edit(judge(j), "exit 1", "true", "run"),
            "the required check must compare",
        ),
    ]


def selftest() -> int:
    """Check a sound workflow and each way to break it, with its reason; return the exit code."""
    failed = [f"sound workflow: {problem}" for problem in check(_sample())]
    cases = _cases()
    for name, change, reason in cases:
        workflow = _sample()
        change(workflow["jobs"])
        found = check(workflow)
        if len(found) != 1 or reason not in found[0]:
            failed.append(f"{name}: expected one problem with '{reason}', got {found}")
    three = _sample()
    three["env"][PARTS_PROPERTY] = "3"
    if "backend 3 is missing" not in check(three):
        failed.append("a third part without a leg: not reported")
    for failure in failed:
        print(f"SELFTEST FAIL: {failure}")
    print("selftest: FAILED" if failed else f"selftest: ok ({len(cases) + 2} cases)")
    return 1 if failed else 0


def main() -> int:
    """Run the self-test or the real check, reporting each problem found."""
    if "--selftest" in sys.argv:
        return selftest()
    text = WORKFLOW.read_text(encoding="utf-8")
    found = check(yaml.load(text, Loader=yaml.BaseLoader))
    if found:
        print("FAIL: the jobs of ci.yml could leave a part of the build unrun or unnoticed:")
        for problem in found:
            print(f"  - {problem}")
        return 1
    print("ok: the build jobs run every task of the build once, and the required check judges all")
    return 0


if __name__ == "__main__":
    sys.exit(main())
