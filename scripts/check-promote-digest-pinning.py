#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Check that each promotion workflow resolves the release's digests once and nowhere else.

Covers ``promote.yml`` and ``promote-testing.yml`` (REQ-OPS-024, REQ-OPS-036). The ``resolve`` job
turns ``inputs.version`` into one manifest digest per artifact and publishes them as its
``digests`` output. Every other job must take the digests from that output, so a tag moved during
the run can neither swap what is scanned, verified, compared and re-tagged nor detach the scan from
the promoted content. The checker refuses:

1. a workflow without a ``resolve`` job that declares a ``digests`` output;
2. a ``run`` script outside ``resolve`` that names the version as an image tag (``:${VERSION}``,
   ``:$VERSION`` or ``:${{ inputs.version }}``);
3. a Trivy step whose ``image-ref`` does not come from ``needs.resolve.outputs.digests``;
4. a ``retag-verified-digest`` step without a ``source-digest`` from that output;
5. a job that reads ``needs.resolve`` without listing ``resolve`` in its ``needs``.
6. a tag write that skips the shared Buildx result and destination checks.

Usage:
    python scripts/check-promote-digest-pinning.py [--workflow PATH]...

Exits 0 when every workflow complies, 1 listing every problem, and 2 when a file cannot be read or
parsed.
"""

from __future__ import annotations

import argparse
import pathlib
import re
import sys

import yaml

DEFAULT_WORKFLOWS = (
    pathlib.Path(".github/workflows/promote.yml"),
    pathlib.Path(".github/workflows/promote-testing.yml"),
)
RESOLVE_JOB = "resolve"
DIGESTS_OUTPUT = "needs.resolve.outputs.digests"
RETAG_ACTION = "./.github/actions/retag-verified-digest"
TRIVY_ACTION = "aquasecurity/trivy-action@"
VERSION_AS_TAG = re.compile(r":(?:\$\{?VERSION\b|\$\{\{\s*inputs\.version\s*\}\})")


def needs_of(job: dict) -> list[str]:
    """Return the job's ``needs`` as a list, whether written as a string or a sequence."""
    needs = job.get("needs") or []
    return [needs] if isinstance(needs, str) else list(needs)


def problems_in(workflow: dict) -> list[str]:
    """List every way ``workflow`` reads the version tag after the ``resolve`` job."""
    jobs = workflow.get("jobs") or {}
    problems: list[str] = []

    resolve = jobs.get(RESOLVE_JOB)
    if not isinstance(resolve, dict):
        problems.append(f"no '{RESOLVE_JOB}' job resolves the release's digests")
    elif "digests" not in (resolve.get("outputs") or {}):
        problems.append(f"job '{RESOLVE_JOB}' declares no 'digests' output")

    for name, job in jobs.items():
        if name == RESOLVE_JOB or not isinstance(job, dict):
            continue
        reads_digests = DIGESTS_OUTPUT in yaml.safe_dump(job)
        if reads_digests and RESOLVE_JOB not in needs_of(job):
            problems.append(
                f"job '{name}' reads {DIGESTS_OUTPUT} but does not list '{RESOLVE_JOB}' in needs"
            )
        for index, step in enumerate(job.get("steps") or []):
            label = (
                f"job '{name}' step {index + 1} ({step.get('name', step.get('uses', 'unnamed'))})"
            )
            run = step.get("run") or ""
            if re.search(r"\bimagetools\s+create\b", run):
                problems.append(f"{label} skips the verified tag publisher")
            if VERSION_AS_TAG.search(run):
                problems.append(
                    f"{label} resolves the version tag itself instead of using {DIGESTS_OUTPUT}"
                )
            uses = step.get("uses") or ""
            with_block = step.get("with") or {}
            if uses.startswith(TRIVY_ACTION) and DIGESTS_OUTPUT not in str(
                with_block.get("image-ref", "")
            ):
                problems.append(
                    f"{label} scans an image-ref that does not come from {DIGESTS_OUTPUT}"
                )
            if uses == RETAG_ACTION and DIGESTS_OUTPUT not in str(
                with_block.get("source-digest", "")
            ):
                problems.append(
                    f"{label} calls retag-verified-digest without a source-digest from {DIGESTS_OUTPUT}"
                )
    return problems


def check_workflow(path: pathlib.Path) -> int:
    """Check one workflow file and print its verdict.

    :param path: the workflow to read.
    :return: 0 when it complies, 1 when it has problems, 2 when it cannot be read or parsed.
    """
    try:
        workflow = yaml.safe_load(path.read_text(encoding="utf-8"))
    except FileNotFoundError:
        print(f"FATAL: {path} does not exist", file=sys.stderr)
        return 2
    except yaml.YAMLError as error:
        print(f"FATAL: {path} is not valid YAML: {error}", file=sys.stderr)
        return 2
    if not isinstance(workflow, dict):
        print(f"FATAL: {path} holds no workflow mapping", file=sys.stderr)
        return 2

    problems = problems_in(workflow)
    if problems:
        print(f"{path}: the promotion reads the version tag after resolving it:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print(f"Promote digest pinning OK: {path} resolves the version once, in '{RESOLVE_JOB}'.")
    return 0


def main(argv: list[str] | None = None) -> int:
    """Run the check over every requested workflow and return the worst verdict."""
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--workflow", type=pathlib.Path, action="append")
    args = parser.parse_args(argv)
    return max(check_workflow(path) for path in args.workflow or DEFAULT_WORKFLOWS)


if __name__ == "__main__":
    sys.exit(main())
