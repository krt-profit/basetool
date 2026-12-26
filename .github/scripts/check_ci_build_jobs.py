#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when the parallel jobs of ``ci.yml`` leave a part of the build unrun (REQ-OPS-074).

The build jobs share the tasks of ``./gradlew build`` by excluding from one job what another one
runs, and the backend's tests run in ``backendTestParts`` parts. This gate holds that

* every task one job excludes with ``-x`` is named by another job;
* every test part ``1..n`` runs in exactly one job, and the coverage job checks all of them;
* the judging job needs every build job and reads its result.

Usage: ``check_ci_build_jobs.py [--selftest]``. Exit 1 on a problem.
"""

from __future__ import annotations

import sys
from pathlib import Path

import yaml

WORKFLOW = Path(__file__).resolve().parents[2] / ".github" / "workflows" / "ci.yml"
PARTS_PROPERTY = "ORG_GRADLE_PROJECT_backendTestParts"
PART_TASK = ":backend:testPart"
BACKEND_BUILD = ":backend:build"
CHECKS_ACTION = "./.github/actions/gradle-checks"
MATRIX_TASKS = "${{ matrix.tasks }}"
RESULTS_CHECK = ".github/scripts/check_test_parts.py"
PART_JOBS = ("backend", "remainder", "coverage")
BUILD_JOBS = (*PART_JOBS, "main")
JUDGE = "build"


def split_tasks(arguments: str) -> tuple[set[str], set[str]]:
    """Return the requested and the excluded tasks of a Gradle command line."""
    requested, excluded = set(), set()
    words = iter(arguments.split())
    for word in words:
        if word == "-x":
            excluded.add(next(words, ""))
        elif not word.startswith("-"):
            requested.add(word)
    return requested, excluded


def build_legs(workflow: dict) -> dict[str, tuple[set[str], set[str]]]:
    """Return the tasks of every job run, one entry per leg of a job's matrix."""
    legs = {}
    for name in PART_JOBS:
        job = workflow["jobs"][name]
        tasks = " ".join(
            step["with"]["tasks"] for step in job["steps"] if step.get("uses") == CHECKS_ACTION
        )
        matrix = job.get("strategy", {}).get("matrix", {}).get("include")
        for leg in matrix or [{"part": ""}]:
            legs[f"{name} {leg['part']}".strip()] = split_tasks(
                tasks.replace(MATRIX_TASKS, leg.get("tasks", ""))
            )
    return legs


def exclusion_problems(legs: dict[str, tuple[set[str], set[str]]]) -> list[str]:
    """Return every task a job excludes although no other job names it."""
    return [
        f"{name} excludes {task}, which no other job names"
        for name, (_, excluded) in legs.items()
        for task in sorted(excluded)
        if not any(task in requested for other, (requested, _) in legs.items() if other != name)
    ]


def part_problems(legs: dict[str, tuple[set[str], set[str]]], parts: list[str]) -> list[str]:
    """Return every test part that does not run in exactly one job."""
    found = []
    for part in parts:
        runs_in = [
            name
            for name, (requested, excluded) in legs.items()
            if part in requested or (BACKEND_BUILD in requested and part not in excluded)
        ]
        if len(runs_in) != 1:
            found.append(f"{part} runs in {len(runs_in)} jobs: {runs_in}")
    named = {task for legs_tasks in legs.values() for tasks in legs_tasks for task in tasks}
    unknown = sorted(t for t in named if t.startswith(PART_TASK) and t not in parts)
    return found + [f"{task} is none of the {len(parts)} parts" for task in unknown]


def judge_problems(workflow: dict) -> list[str]:
    """Return every build job the judging job does not need or whose result it does not read."""
    judge = workflow["jobs"][JUDGE]
    text = yaml.safe_dump(judge["steps"])
    return [
        f"the judging job does not require the result of {job}"
        for job in BUILD_JOBS
        if job not in judge["needs"] or f"needs.{job}.result" not in text
    ]


def check(workflow: dict) -> list[str]:
    """Return every problem of the parsed workflow; empty means the jobs run the whole build."""
    count = int(workflow["env"][PARTS_PROPERTY])
    parts = [f"{PART_TASK}{index}" for index in range(1, count + 1)]
    legs = build_legs(workflow)
    found = part_problems(legs, parts) + exclusion_problems(legs) + judge_problems(workflow)
    checks = [
        step["run"].split()
        for step in workflow["jobs"]["coverage"]["steps"]
        if RESULTS_CHECK in step.get("run", "")
    ]
    expected = [part.removeprefix(":backend:") for part in parts]
    if [words[-count:] for words in checks] != [expected]:
        found.append(f"the coverage job does not run {RESULTS_CHECK} over {expected}")
    return found


def _sample() -> dict:
    """Build the parts of a sound workflow the check reads, for the self-test."""
    merging = ":backend:jacocoTestReport :backend:jacocoTestCoverageVerification"
    second = ":backend:build -x :backend:testPart1 -x :backend:jacocoTestCoverageVerification"
    legs = [{"part": 1, "tasks": ":backend:testPart1"}, {"part": 2, "tasks": second}]
    results = " ".join(f"${{{{ needs.{job}.result }}}}" for job in BUILD_JOBS)
    return {
        "env": {PARTS_PROPERTY: "2"},
        "jobs": {
            "backend": {
                "strategy": {"matrix": {"include": legs}},
                "steps": [{"uses": CHECKS_ACTION, "with": {"tasks": MATRIX_TASKS}}],
            },
            "remainder": {
                "steps": [{"uses": CHECKS_ACTION, "with": {"tasks": "build -x :backend:build"}}]
            },
            "coverage": {
                "steps": [
                    {"uses": CHECKS_ACTION, "with": {"tasks": merging}},
                    {"run": f"python3 {RESULTS_CHECK} results testInventory testPart1 testPart2"},
                ]
            },
            JUDGE: {"needs": list(BUILD_JOBS), "steps": [{"env": {"RESULTS": results}}]},
        },
    }


def selftest() -> int:
    """Check a sound workflow and each way to break it; return the exit code."""

    def leg(index: int, tasks: str):
        def change(workflow: dict) -> None:
            workflow["jobs"]["backend"]["strategy"]["matrix"]["include"][index]["tasks"] = tasks

        return change

    def third_part(workflow: dict) -> None:
        workflow["env"][PARTS_PROPERTY] = "3"

    def unjudged(workflow: dict) -> None:
        workflow["jobs"][JUDGE]["needs"].remove("coverage")

    def unread(workflow: dict) -> None:
        workflow["jobs"][JUDGE]["steps"] = [{"env": {"RESULTS": "${{ needs.main.result }}"}}]

    def unchecked(workflow: dict) -> None:
        workflow["jobs"]["coverage"]["steps"][1]["run"] = f"python3 {RESULTS_CHECK} r i testPart1"

    second = _sample()["jobs"]["backend"]["strategy"]["matrix"]["include"][1]["tasks"]
    cases = [
        ("sound workflow", lambda _: None, False),
        ("a part in no job", leg(0, ":backend:testClasses"), True),
        ("a part in two jobs", leg(1, second.replace("-x :backend:testPart1", "")), True),
        ("a part beyond the last", leg(0, ":backend:testPart1 :backend:testPart3"), True),
        ("an unlisted third part", third_part, True),
        ("a task excluded everywhere", leg(1, f"{second} -x :backend:spotbugsMain"), True),
        ("a job the judge does not need", unjudged, True),
        ("a job whose result nobody reads", unread, True),
        ("a part the results check omits", unchecked, True),
    ]
    failures = 0
    for name, change, expect_problems in cases:
        workflow = _sample()
        change(workflow)
        found = check(workflow)
        if bool(found) != expect_problems:
            failures += 1
            print(f"SELFTEST FAIL: {name}: expected problems={expect_problems}, got {found}")
    print("selftest: FAILED" if failures else "selftest: ok")
    return 1 if failures else 0


def main() -> int:
    """Run the self-test or the real check, reporting each problem found."""
    if "--selftest" in sys.argv:
        return selftest()
    found = check(yaml.safe_load(WORKFLOW.read_text(encoding="utf-8")))
    if found:
        print("FAIL: the jobs of ci.yml leave a part of the build unrun:")
        for problem in found:
            print(f"  - {problem}")
        return 1
    print("ok: the build jobs run every test part once and every task another job excludes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
