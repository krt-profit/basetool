#!/usr/bin/env python3
"""Print the job matrix of ``sandbox-images.yml`` as a JSON ``include`` list.

Without ``--changed`` every image is planned for both architectures, which is what ``main`` and a
release tag publish. With it, only the images the changed files go into are planned, for amd64 alone;
a change of the build definition itself plans everything.

Usage: ``sandbox_image_plan.py [--changed <file listing one path per line>] [--selftest]``.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

APPS = ("backend", "frontend", "ingest")
IMAGES = (*APPS, "keycloak")
RUNNERS = {"amd64": "ubuntu-latest", "arm64": "ubuntu-26.04-arm"}

WIRE_RECORDS = (
    "build-logic/src/main/kotlin/de/greluc/krt/profit/basetool/conventions/GenerateWireRecords.kt"
)
IMAGES_BY_PATH = (
    ("frontend/build.gradle.kts", ("frontend",)),
    (WIRE_RECORDS, ("frontend",)),
    ("docker/app/", APPS),
    ("healthcheck/", APPS),
    ("scripts/healthcheck-notices.py", APPS),
    ("docker/keycloak-server/", ("keycloak",)),
    ("docker/sandbox/keycloak/", ("keycloak",)),
    ("docker/sandbox/SANDBOX", APPS),
    ("docker/sandbox/app.Dockerfile", APPS),
)
BUILD_DEFINITION = (
    ".github/actions/check-sandbox-image/action.yml",
    ".github/scripts/sandbox_image_plan.py",
    ".github/workflows/sandbox-images.yml",
    "docker-compose.sandbox-build.yml",
)


def matrix(images: tuple[str, ...], architectures: tuple[str, ...]) -> list[dict[str, str]]:
    """Return one leg per image and architecture."""
    return [
        {"image": image, "arch": arch, "runner": RUNNERS[arch]}
        for image in images
        for arch in architectures
    ]


def plan(changed: list[str] | None) -> list[dict[str, str]]:
    """Return the legs for the changed paths, or every leg without them or without a match."""
    if changed is None or any(path in BUILD_DEFINITION for path in changed):
        return matrix(IMAGES, tuple(RUNNERS))
    selected = {
        image
        for path in changed
        for prefix, images in IMAGES_BY_PATH
        if path.startswith(prefix)
        for image in images
    }
    if not selected:
        return matrix(IMAGES, tuple(RUNNERS))
    return matrix(tuple(image for image in IMAGES if image in selected), ("amd64",))


def selftest() -> int:
    """Check the selection for each kind of change and return the exit code."""
    cases = [
        ("no list", None, 8),
        ("workflow", [".github/workflows/sandbox-images.yml", "frontend/build.gradle.kts"], 8),
        (
            "checks",
            [".github/actions/check-sandbox-image/action.yml", "frontend/build.gradle.kts"],
            8,
        ),
        ("frontend build", ["frontend/build.gradle.kts", "README.md"], 1),
        ("realm", ["docker/sandbox/keycloak/realm-basetool.json"], 1),
        ("marker file", ["docker/sandbox/SANDBOX"], 3),
        ("native readiness probe", ["healthcheck/Cargo.lock"], 3),
        ("both Dockerfiles", ["docker/sandbox/app.Dockerfile", "docker/keycloak-server/x"], 4),
        ("no known path", ["README.md"], 8),
    ]
    failures = 0
    for name, changed, expected in cases:
        legs = plan(changed)
        if len(legs) != expected:
            failures += 1
            print(f"SELFTEST FAIL: {name}: expected {expected} legs, got {legs}")
    print("selftest: FAILED" if failures else "selftest: ok")
    return 1 if failures else 0


def main() -> int:
    """Print the planned matrix or run the self-test."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--changed", type=Path)
    parser.add_argument("--selftest", action="store_true")
    args = parser.parse_args()
    if args.selftest:
        return selftest()
    changed = args.changed.read_text(encoding="utf-8").splitlines() if args.changed else None
    print(json.dumps(plan(changed)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
