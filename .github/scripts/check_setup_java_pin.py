#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when ``actions/setup-java`` could install anything but the pinned archive (REQ-OPS-034).

Only the composite action ``setup-jdk`` may use that action. It has exactly two steps: the first
checks the archive's SHA-256, the second installs that file. Reads every workflow and composite
action below ``.github``; the values stay strings, so only a literal ``true`` counts. A JDK that a
workflow installs in another way is not seen.

Usage: ``check_setup_java_pin.py [--selftest]``. Exit 1 on a problem.
"""

from __future__ import annotations

import json
import sys
from collections.abc import Iterator
from pathlib import Path

import yaml

REPO = Path(__file__).resolve().parents[2]
SOURCES = ("workflows", "actions")
ACTION = "actions/setup-java"
HOME = ".github/actions/setup-jdk/action.yml"
DOWNLOAD_ID = "download"
CHECKSUM_LINE = 'echo "${TEMURIN_LINUX_X64_SHA256}  ${archive}" | sha256sum -c -'
SCRIPT_END = [
    CHECKSUM_LINE,
    'echo "archive=${archive}" >> "$GITHUB_OUTPUT"',
    'echo "version=${TEMURIN_VERSION}" >> "$GITHUB_OUTPUT"',
]
INSTALL_INPUTS = {
    "distribution": "jdkfile",
    "jdk-file": f"${{{{ steps.{DOWNLOAD_ID}.outputs.archive }}}}",
    "java-version": f"${{{{ steps.{DOWNLOAD_ID}.outputs.version }}}}",
    "force-download": "true",
}
SKIPPING_KEYS = ("if", "continue-on-error")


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
    return str(step.get("uses", "")).lower().startswith(f"{ACTION}@")


def pinned_action_problems(steps: list[dict]) -> list[str]:
    """Return what lets the pinned action install a file whose SHA-256 it did not check."""
    if len(steps) != 2 or not is_setup_java(steps[1]):
        return [f"needs exactly two steps, the checked download and {ACTION}"]
    download, install = steps
    problems = [
        f"has a step with `{key}`" for step in steps for key in SKIPPING_KEYS if key in step
    ]
    if download.get("id") != DOWNLOAD_ID:
        problems.append(f"needs the id `{DOWNLOAD_ID}` on its first step")
    if download.get("shell") != "bash":
        problems.append("needs `shell: bash` on its first step, which ends it on an error")
    if str(download.get("run", "")).splitlines()[-len(SCRIPT_END) :] != SCRIPT_END:
        problems.append(f"needs these last lines in its first step: {SCRIPT_END}")
    if install.get("with") != INSTALL_INPUTS:
        problems.append(f"needs exactly these inputs for {ACTION}: {INSTALL_INPUTS}")
    return problems


def check(documents: dict[str, str]) -> list[str]:
    """Return every problem of the YAML documents, keyed by their path; empty means none."""
    steps = {
        name: list(steps_of(yaml.load(text, Loader=yaml.BaseLoader)))
        for name, text in documents.items()
    }
    problems = [f"{HOME} {problem}" for problem in pinned_action_problems(steps.pop(HOME, []))]
    return problems + [
        f"{name} uses {ACTION} itself; use ./.github/actions/setup-jdk"
        for name, found in steps.items()
        if any(is_setup_java(step) for step in found)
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
    download = {"id": DOWNLOAD_ID, "shell": "bash", "run": "\n".join(["curl x", *SCRIPT_END])}
    install = {"uses": f"{ACTION}@0123abc", "with": INSTALL_INPUTS}

    def home(*steps: dict) -> dict[str, str]:
        """Return a repository whose only document is the pinned action with these steps."""
        return {HOME: json.dumps({"runs": {"using": "composite", "steps": steps}})}

    def with_workflow(step: dict) -> dict[str, str]:
        """Return the pinned action beside a workflow with one step."""
        workflow = json.dumps({"jobs": {"build": {"steps": [step]}}})
        return home(download, install) | {".github/workflows/other.yml": workflow}

    def inputs(**changed: str) -> dict:
        """Return the installing step with changed inputs; ``_`` in a name stands for ``-``."""
        renamed = {name.replace("_", "-"): value for name, value in changed.items()}
        return install | {"with": INSTALL_INPUTS | renamed}

    def script(line: str) -> dict:
        """Return the download step with another line in place of the checksum."""
        return download | {"run": download["run"].replace(CHECKSUM_LINE, line)}

    good = {
        "pinned action": home(download, install),
        "workflow that uses the pinned action": with_workflow({"uses": "./x"}),
    }
    bad = {
        "no checksum": home(script("curl y"), install),
        "file exchanged after the checksum": home(script(f"{CHECKSUM_LINE}\ncurl y"), install),
        "shell that goes on after an error": home(download | {"shell": "bash {0}"}, install),
        "checksum that may fail": home(script(f"{CHECKSUM_LINE} || true"), install),
        "checksum that is only printed": home(script(f"echo {CHECKSUM_LINE}"), install),
        "checksum of another file": home(script(CHECKSUM_LINE.replace("${archive}", "x")), install),
        "download without its id": home(download | {"id": "other"}, install),
        "download that is skipped": home(download | {"if": "false"}, install),
        "download that may fail": home(download | {"continue-on-error": "true"}, install),
        "installation before the download": home(install, download),
        "step in between": home(download, {"run": "mv x y"}, install),
        "second installation": home(download, install, install),
        "another action with the same inputs": home(download, install | {"uses": "./x"}),
        "vendor distribution": home(download, inputs(distribution="temurin")),
        "unchecked file": home(download, inputs(jdk_file="/tmp/other.tar.gz")),
        "tool cache allowed": home(download, inputs(force_download="false")),
        "second spelling of an input": home(download, inputs(Distribution="temurin")),
        "installation without inputs": home(download, {"uses": install["uses"]}),
        "pinned action installs nothing": home(download),
        "pinned action is gone": {},
        "workflow copies the installation": with_workflow(install),
        "mixed-case tag ref in a workflow": with_workflow({"uses": "Actions/Setup-Java@v6"}),
    }
    failed = [f"{name}: {check(documents)}" for name, documents in good.items() if check(documents)]
    failed += [f"{name}: not reported" for name, documents in bad.items() if not check(documents)]
    for failure in failed:
        print(f"SELFTEST FAIL: {failure}")
    print("selftest: FAILED" if failed else f"selftest: ok ({len(good) + len(bad)} cases)")
    return 1 if failed else 0


def main() -> int:
    """Run the self-test or the real check, reporting each problem found."""
    if "--selftest" in sys.argv:
        return selftest()
    problems = check(repository_documents())
    if problems:
        print(f"FAIL: {ACTION} could install another JDK than the pinned archive:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print(f"ok: only {HOME} uses {ACTION}, with the archive whose SHA-256 it checked")
    return 0


if __name__ == "__main__":
    sys.exit(main())
