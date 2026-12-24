#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when a use of ``actions/setup-java`` does not enforce the JDK's signature (REQ-OPS-034).

Without ``verify-signature: true`` the action only warns about a wrong signature and installs the
JDK; without ``force-download: true`` it takes a JDK from the runner's tool cache unchecked. Reads
every workflow and composite action below ``.github``; the values stay strings, so only a literal
``true`` counts.

Usage: ``check_setup_java_signature.py [--selftest]``. Exit 1 on a problem.
"""

from __future__ import annotations

import sys
from collections.abc import Iterator
from pathlib import Path

import yaml

REPO = Path(__file__).resolve().parents[2]
SOURCES = ("workflows", "actions")
ACTION = "actions/setup-java@"
REQUIRED_INPUTS = ("verify-signature", "force-download")


def setup_java_steps(node: object) -> Iterator[dict]:
    """Yield every step below a parsed YAML node that uses ``actions/setup-java``."""
    if isinstance(node, dict):
        if str(node.get("uses", "")).lower().startswith(ACTION):
            yield node
        node = list(node.values())
    if isinstance(node, list):
        for child in node:
            yield from setup_java_steps(child)


def step_problems(step: dict) -> list[str]:
    """Return what keeps the step from checking the signature of every JDK it installs."""
    inputs = step.get("with") or {}
    if not isinstance(inputs, dict):
        return ["has a `with` that is no mapping"]
    return [f"needs `{name}: true`" for name in REQUIRED_INPUTS if inputs.get(name) != "true"]


def check(documents: dict[str, str]) -> list[str]:
    """Return every problem of the YAML documents, keyed by their name; empty means none."""
    steps = [
        (name, step)
        for name, text in documents.items()
        for step in setup_java_steps(yaml.load(text, Loader=yaml.BaseLoader))
    ]
    if not steps:
        return [f"no use of {ACTION} found, so this check reads nothing"]
    return [
        f"{name}: step {step.get('name', step['uses'])!r} {problem}"
        for name, step in steps
        for problem in step_problems(step)
    ]


def repository_documents() -> dict[str, str]:
    """Read every YAML file of the workflows and composite actions."""
    return {
        path.relative_to(REPO).as_posix(): path.read_text(encoding="utf-8")
        for source in SOURCES
        for path in sorted((REPO / ".github" / source).rglob("*.y*ml"))
    }


def selftest() -> int:
    """Check enforcing and non-enforcing steps of both file kinds; return the exit code."""
    action = "{uses: %s, with: {java-version: '27'%s}}"
    pinned = "actions/setup-java@0123abc"
    both = ", verify-signature: true, force-download: true"
    workflow = "jobs: {build: {steps: [{run: 'true'}, %s]}}"
    composite = "runs: {using: composite, steps: [%s]}"
    enforced = action % (pinned, both)
    bare = action % (pinned, "")

    def signature(value: str) -> str:
        """Return a workflow that forces the download and sets the signature input to a value."""
        return workflow % action % (pinned, f", force-download: true, verify-signature: {value}")

    cases = [
        ("workflow enforces", workflow % enforced, False),
        ("composite action enforces", composite % enforced, False),
        ("quoted value", signature("'true'"), False),
        ("tag ref enforces", workflow % action % ("actions/setup-java@v6", both), False),
        ("workflow without the inputs", workflow % bare, True),
        ("composite action without the inputs", composite % bare, True),
        ("tag ref without the inputs", workflow % action % ("actions/setup-java@v6", ""), True),
        ("mixed-case action", workflow % action % ("Actions/Setup-Java@0123abc", ""), True),
        ("no forced download", workflow % action % (pinned, ", verify-signature: true"), True),
        ("no signature check", workflow % action % (pinned, ", force-download: true"), True),
        ("switched off", signature("false"), True),
        ("empty value", signature(""), True),
        ("yes", signature("yes"), True),
        ("on", signature("on"), True),
        ("expression", signature("'${{ inputs.verify }}'"), True),
        ("step without inputs", workflow % f"{{uses: {pinned}}}", True),
        ("inputs are no mapping", workflow % f"{{uses: {pinned}, with: [a]}}", True),
        ("one of two steps", workflow % f"{enforced}, {bare}", True),
        ("no use at all", workflow % "{uses: actions/checkout@0123abc}", True),
    ]
    failures = 0
    for name, text, expect_problems in cases:
        problems = check({"sample.yml": text})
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
        print("FAIL: CI could install a JDK whose signature is wrong or unchecked:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print(f"ok: every use of {ACTION.rstrip('@')} enforces the JDK's signature")
    return 0


if __name__ == "__main__":
    sys.exit(main())
