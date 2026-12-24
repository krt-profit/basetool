#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when a use of ``actions/setup-java`` does not enforce the JDK's signature (REQ-OPS-034).

Without ``verify-signature: true`` the action only warns about a wrong signature and installs the
JDK. Reads every workflow and composite action below ``.github``.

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
INPUT = "verify-signature"


def setup_java_steps(node: object) -> Iterator[dict]:
    """Yield every step below a parsed YAML node that uses ``actions/setup-java``."""
    if isinstance(node, dict):
        if str(node.get("uses", "")).lower().startswith(ACTION):
            yield node
        node = list(node.values())
    if isinstance(node, list):
        for child in node:
            yield from setup_java_steps(child)


def enforces_signature(step: dict) -> bool:
    """Return whether the step sets the input to a literal ``true``."""
    return str((step.get("with") or {}).get(INPUT)).lower() == "true"


def check(documents: dict[str, str]) -> list[str]:
    """Return every problem of the YAML documents, keyed by their name; empty means none."""
    steps = [
        (name, step)
        for name, text in documents.items()
        for step in setup_java_steps(yaml.safe_load(text))
    ]
    if not steps:
        return [f"no use of {ACTION} found, so this check reads nothing"]
    return [
        f"{name}: step {step.get('name', step['uses'])!r} needs `{INPUT}: true`"
        for name, step in steps
        if not enforces_signature(step)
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
    step = "{uses: actions/setup-java@0123abc, with: {java-version: '27'%s}}"
    workflow = "jobs: {build: {steps: [{run: 'true'}, %s]}}"
    composite = "runs: {using: composite, steps: [%s]}"
    enforced = step % ", verify-signature: true"
    cases = [
        ("workflow enforces", workflow % enforced, False),
        ("composite action enforces", composite % enforced, False),
        ("quoted value", workflow % step % ", verify-signature: 'true'", False),
        ("workflow without the input", workflow % step % "", True),
        ("composite action without the input", composite % step % "", True),
        ("switched off", workflow % step % ", verify-signature: false", True),
        ("empty value", workflow % step % ", verify-signature: ", True),
        ("expression", workflow % step % ", verify-signature: '${{ inputs.verify }}'", True),
        ("step without inputs", workflow % "{uses: actions/setup-java@0123abc}", True),
        ("one of two steps", workflow % f"{enforced}, {step % ''}", True),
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
        print("FAIL: a wrong JDK signature would only raise a warning:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print(f"ok: every use of {ACTION.rstrip('@')} enforces the JDK's signature")
    return 0


if __name__ == "__main__":
    sys.exit(main())
