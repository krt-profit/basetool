#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when CI could install a JDK other than the pinned archive (REQ-OPS-034).

Only the composite action ``setup-jdk`` may use ``actions/setup-java``: it checks the archive's
SHA-256 first and hands over the file. ``distribution: jdkfile`` keeps the action from asking a
vendor API, ``force-download: true`` from taking a JDK out of the runner's tool cache. Reads every
workflow and composite action below ``.github``; the values stay strings, so only a literal
``true`` counts.

Usage: ``check_setup_java_pin.py [--selftest]``. Exit 1 on a problem.
"""

from __future__ import annotations

import sys
from collections.abc import Iterator
from pathlib import Path

import yaml

REPO = Path(__file__).resolve().parents[2]
SOURCES = ("workflows", "actions")
ACTION = "actions/setup-java@"
HOME = ".github/actions/setup-jdk/action.yml"
REQUIRED_INPUTS = {"distribution": "jdkfile", "force-download": "true"}
CHECKSUM = "sha256sum -c"


def steps_of(node: object) -> Iterator[dict]:
    """Yield every step below a parsed YAML node, in the order of the file."""
    if isinstance(node, dict):
        if "uses" in node or "run" in node:
            yield node
        node = list(node.values())
    if isinstance(node, list):
        for child in node:
            yield from steps_of(child)


def is_setup_java(step: dict) -> bool:
    """Tell whether the step uses ``actions/setup-java``."""
    return str(step.get("uses", "")).lower().startswith(ACTION)


def step_problems(step: dict) -> list[str]:
    """Return what lets the step install something else than the file it is given."""
    inputs = step.get("with") or {}
    if not isinstance(inputs, dict):
        return ["has a `with` that is no mapping"]
    return [
        f"needs `{name}: {value}`"
        for name, value in REQUIRED_INPUTS.items()
        if inputs.get(name) != value
    ]


def document_problems(name: str, text: str) -> list[str]:
    """Return every problem of one YAML document."""
    problems = []
    checked = False
    for step in steps_of(yaml.load(text, Loader=yaml.BaseLoader)):
        checked = checked or CHECKSUM in str(step.get("run", ""))
        if not is_setup_java(step):
            continue
        label = f"{name}: step {step.get('name', step['uses'])!r}"
        if name != HOME:
            problems.append(f"{label} sets up Java itself; use ./.github/actions/setup-jdk")
        if not checked:
            problems.append(f"{label} has no `{CHECKSUM}` before it")
        problems += [f"{label} {problem}" for problem in step_problems(step)]
    return problems


def check(documents: dict[str, str]) -> list[str]:
    """Return every problem of the YAML documents, keyed by their path; empty means none."""
    home = yaml.load(documents.get(HOME, ""), Loader=yaml.BaseLoader)
    if not any(is_setup_java(step) for step in steps_of(home)):
        return [f"{HOME} does not use {ACTION.rstrip('@')}, so this check reads nothing"]
    return [
        problem for name, text in documents.items() for problem in document_problems(name, text)
    ]


def repository_documents() -> dict[str, str]:
    """Read every YAML file of the workflows and composite actions."""
    return {
        path.relative_to(REPO).as_posix(): path.read_text(encoding="utf-8")
        for source in SOURCES
        for path in sorted((REPO / ".github" / source).rglob("*.y*ml"))
    }


def selftest() -> int:
    """Check the pinned action and every way past it; return the exit code."""
    checksum = "{run: 'echo x | sha256sum -c -'}"
    composite = "runs: {using: composite, steps: [%s]}"
    workflow = "jobs: {build: {steps: [%s]}}"

    def java(inputs: str, action: str = "actions/setup-java@0123abc") -> str:
        """Return a step that uses the action with the given inputs."""
        return f"{{uses: {action}, with: {inputs}}}"

    file_step = java("{distribution: jdkfile, force-download: true}")
    vendor_step = java("{distribution: temurin, force-download: true, verify-signature: true}")
    pinned = composite % f"{checksum}, {file_step}"
    other = ".github/workflows/other.yml"

    def home(*steps: str) -> dict[str, str]:
        """Return a repository whose only document is the pinned action with these steps."""
        return {HOME: composite % ", ".join(steps)}

    cases = [
        ("pinned action", {HOME: pinned}, False),
        (
            "quoted value",
            home(checksum, java("{distribution: jdkfile, force-download: 'true'}")),
            False,
        ),
        (
            "workflow that uses the pinned action",
            {HOME: pinned, other: workflow % "{uses: ./x}"},
            False,
        ),
        ("no checksum", home(file_step), True),
        ("checksum after the installation", home(file_step, checksum), True),
        ("vendor distribution", home(checksum, vendor_step), True),
        ("tool cache allowed", home(checksum, java("{distribution: jdkfile}")), True),
        (
            "switched off",
            home(checksum, java("{distribution: jdkfile, force-download: false}")),
            True,
        ),
        ("yes", home(checksum, java("{distribution: jdkfile, force-download: yes}")), True),
        ("inputs are no mapping", home(checksum, java("[a]")), True),
        ("step without inputs", home(checksum, "{uses: actions/setup-java@0123abc}"), True),
        ("workflow sets up Java itself", {HOME: pinned, other: workflow % vendor_step}, True),
        (
            "workflow copies the pin",
            {HOME: pinned, other: workflow % f"{checksum}, {file_step}"},
            True,
        ),
        (
            "mixed-case tag ref in a workflow",
            {HOME: pinned, other: workflow % java("{}", "Actions/Setup-Java@v6")},
            True,
        ),
        ("pinned action is gone", {other: workflow % "{uses: ./x}"}, True),
        ("pinned action installs nothing", home(checksum), True),
    ]
    failures = 0
    for name, documents, expect_problems in cases:
        problems = check(documents)
        if bool(problems) != expect_problems:
            failures += 1
            print(f"SELFTEST FAIL: {name}: expected problems={expect_problems}, got {problems}")
    print("selftest: FAILED" if failures else "selftest: ok")
    return 1 if failures else 0


def main() -> int:
    """Run the self-test or the real check, reporting each problem found."""
    if "--selftest" in sys.argv:
        return selftest()
    problems = check(repository_documents())
    if problems:
        print("FAIL: CI could install a JDK other than the pinned archive:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print(f"ok: only {HOME} sets up Java, from the archive whose SHA-256 it checked")
    return 0


if __name__ == "__main__":
    sys.exit(main())
