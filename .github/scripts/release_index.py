#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

"""Assemble the release by digest and bind each platform to its BuildKit evidence."""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import time
from pathlib import Path
from typing import Any, NamedTuple

from image_reuse_plan import IMAGES as SERVICES

BUNDLES = {"config": "CONFIG_DIGEST", "keycloak-spi": "SPI_DIGEST"}
PLATFORMS = ("linux/amd64", "linux/arm64")
INDEX_MEDIA = "application/vnd.oci.image.index.v1+json"
MANIFEST_MEDIA = "application/vnd.oci.image.manifest.v1+json"
COMMAND = ("docker", "buildx", "imagetools")


class PlatformManifests(NamedTuple):
    """The runtime and BuildKit evidence travel together through index assembly."""

    runtime: str
    evidence: str
    runtime_size: int
    evidence_size: int


def digest(value: str) -> str:
    """Accept only a complete canonical SHA-256 digest."""
    if not isinstance(value, str) or not re.fullmatch("sha256:[a-f0-9]{64}", value):
        raise ValueError("Missing or invalid SHA-256 digest")
    return value


def children(index: dict[str, Any], platforms: tuple[str, ...]) -> dict[str, PlatformManifests]:
    """Pair every runtime manifest with its own BuildKit attestation."""
    if index.get("schemaVersion") != 2 or index.get("mediaType") != INDEX_MEDIA:
        raise ValueError("Expected an OCI image index")
    images: dict[str, str] = {}
    subjects: dict[str, str] = {}
    sizes: dict[str, int] = {}
    for entry in index["manifests"]:
        if entry["mediaType"] != MANIFEST_MEDIA:
            raise ValueError("Expected a manifest descriptor")
        platform = entry["platform"]
        name = f"{platform['os']}/{platform['architecture']}"
        child = digest(entry["digest"])
        size = entry.get("size")
        if type(size) is not int or size <= 0:
            raise ValueError("Missing or invalid manifest size")
        if child in sizes:
            raise ValueError("Repeated manifest digest")
        sizes[child] = size
        if name == "unknown/unknown":
            annotations = entry["annotations"]
            if annotations.get("vnd.docker.reference.type") != "attestation-manifest":
                raise ValueError("Unexpected auxiliary manifest")
            subject = digest(annotations["vnd.docker.reference.digest"])
            if subject in subjects:
                raise ValueError("Duplicate BuildKit evidence")
            subjects[subject] = child
        elif name not in platforms or name in images:
            raise ValueError("Unexpected or duplicate platform")
        else:
            images[name] = child
    if set(images) != set(platforms):
        raise ValueError("Missing runtime platform")
    if sorted(subjects) != sorted(images.values()):
        raise ValueError("Incorrect BuildKit attestation subjects")
    return {
        name: PlatformManifests(child, subjects[child], sizes[child], sizes[subjects[child]])
        for name, child in images.items()
    }


def inspect(ref: str, *options: str) -> dict[str, Any]:
    """Read the selected registry object without consulting a tag."""
    result = subprocess.run(
        [*COMMAND, "inspect", ref, *options], check=True, stdout=subprocess.PIPE
    )
    return json.loads(result.stdout)


def checked_index(ref: str, revision: str | None) -> dict[str, PlatformManifests]:
    """Require both platforms to name one source commit."""
    result = children(inspect(ref, "--raw"), PLATFORMS)
    configs = inspect(ref, "--format", "{{json .Image}}")
    revisions = set()
    for name in PLATFORMS:
        config = configs[name]
        if f"{config['os']}/{config['architecture']}" != name:
            raise ValueError("Image config disagrees with descriptor")
        revisions.add(config["config"]["Labels"]["org.opencontainers.image.revision"])
    if len(revisions) != 1 or not re.fullmatch("[a-f0-9]{40}", next(iter(revisions))):
        raise ValueError("The platforms disagree on the source revision")
    if revision is not None and revisions != {revision}:
        raise ValueError("Unexpected source revision")
    return result


def create_index(image: str, sources: list[str], metadata: Path) -> str:
    """Take the assembled index digest from Buildx's result descriptor."""
    for attempt in range(1, 4):
        try:
            subprocess.run(
                [
                    *COMMAND,
                    "create",
                    "--tag",
                    f"{image}:assembly",
                    "--metadata-file",
                    str(metadata),
                    *sources,
                ],
                check=True,
            )
            break
        except subprocess.CalledProcessError:
            if attempt == 3:
                raise
            time.sleep(attempt * 10)
    descriptor = json.loads(metadata.read_text(encoding="utf-8"))["containerimage.descriptor"]
    if descriptor["mediaType"] != INDEX_MEDIA:
        raise ValueError("Buildx returned a non-index result")
    return digest(descriptor["digest"])


def assemble(
    image: str, module: str, work: Path, revision: str
) -> tuple[str, dict[str, PlatformManifests]]:
    """Check that the assembled index contains exactly the built platform manifests."""
    expected = {}
    sources = []
    for platform in PLATFORMS:
        path = work / f"digest-{module}-{platform.replace('/', '-')}" / "digest"
        candidate = digest(path.read_text(encoding="utf-8").strip())
        ref = f"{image}@{candidate}"
        expected.update(children(inspect(ref, "--raw"), (platform,)))
        sources.append(ref)
    selected = create_index(image, sources, work / f"{module}.json")
    actual = checked_index(f"{image}@{selected}", revision)
    if actual != expected:
        raise ValueError(f"{module} merged an unexpected platform descriptor")
    return selected, actual


def release() -> None:
    """Export all six validated indexes and report the scanned platform subjects."""
    prefix = os.environ["IMAGE_PREFIX"]
    work = Path(os.environ["RUNNER_TEMP"]) / "candidates"
    revision = os.environ["GITHUB_SHA"]
    reuse = json.loads(os.environ["REUSED_MODULES"])
    planned = json.loads(os.environ["PLANNED_DIGESTS"])
    if sorted(reuse) != sorted(planned) or not set(planned).issubset(SERVICES):
        raise ValueError("The verified reuse plan is incomplete")

    indexes = {}
    targets = {}
    for module in SERVICES:
        image = f"{prefix}-{module}"
        if module in planned:
            selected = digest(planned[module])
            checked_index(f"{image}@{selected}", None)
            indexes[module] = selected
        else:
            indexes[module], targets[module] = assemble(image, module, work, revision)

    for bundle, key in BUNDLES.items():
        selected = digest(os.environ[key])
        checked_index(f"{prefix}-{bundle}@{selected}", revision)
        indexes[bundle] = selected

    matrix = json.loads(os.environ["BUILD_MATRIX"])
    expected = {(name, platform) for name in targets for platform in PLATFORMS}
    if {(item["module"], item["platform"]) for item in matrix} != expected or len(matrix) != len(
        expected
    ):
        raise ValueError("The scan matrix does not cover the selected platforms")

    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
        print(f"digests={json.dumps(indexes)}", file=output)

    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as summary:
        print("### Validated indexes and scanned runtime manifests", file=summary)
        for name, selected in indexes.items():
            source = "verified reuse" if name in planned else "built"
            print(f"- {name} {selected} ({source})", file=summary)
            for platform, child in targets.get(name, {}).items():
                print(f"  - {platform} {child.runtime} (evidence {child.evidence})", file=summary)


if __name__ == "__main__":
    if len(sys.argv) == 1:
        release()
    elif len(sys.argv) == 3:
        checked_index(f"{sys.argv[1]}@{digest(sys.argv[2])}", None)
    else:
        sys.exit("Usage: release_index.py [IMAGE DIGEST]")
