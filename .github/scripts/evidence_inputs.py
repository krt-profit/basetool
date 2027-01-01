"""Select public release inputs and validate the cross-workflow evidence."""

from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path

from maintenance_inputs import INVENTORIES, MODULES, check_pair
from release_index import BUNDLES, PLATFORMS, SERVICES, children, digest

IMAGES = (*SERVICES, *BUNDLES)
REPO = "krt-profit/basetool"
ARCHIVE = "release-evidence.zip"
BASE_LOCK = "docker/base-images.json"
WORKFLOW = ".github/workflows/release-images.yml"
APP_RECIPE = "docker/app/Dockerfile"
HEALTHCHECK = {
    "healthcheck/Cargo.toml",
    "healthcheck/Cargo.lock",
    "healthcheck/oss-components.json",
    "scripts/healthcheck-notices.py",
}
SOURCE = {
    WORKFLOW,
    ".github/workflows/release-publish.yml",
    ".github/workflows/release-prepare.yml",
    ".github/actions/setup-buildx/action.yml",
    ".github/actions/setup-buildx/Dockerfile",
    ".github/actions/setup-jdk/action.yml",
    ".github/actions/setup-jdk-gradle/action.yml",
    ".github/requirements/ansible-lint.txt",
    ".github/requirements/pyyaml.txt",
    ".github/requirements/zizmor.txt",
    ".github/tools/markdownlint/package-lock.json",
    "ansible/collections.lock.json",
    "ansible/controller.Dockerfile",
    APP_RECIPE,
    "docker/config/Dockerfile",
    "docker/keycloak-server/Dockerfile",
    "docker/keycloak-spi/Dockerfile",
    "frontend/package-lock.json",
    "gradle/libs.versions.toml",
    "gradle/verification-metadata.xml",
    "gradle/wrapper/gradle-wrapper.properties",
}
BOMS = {item.as_posix() for item in INVENTORIES}
INDEX_FILES = ("index.json", "index.sigstore.json")
BASE_FILES = ("inventory.json", "sbom.json")
STAGED = {f"index-{name}/{file}" for name in IMAGES for file in INDEX_FILES} | {
    f"scan-{name}/counts.json" for name in MODULES
}


def sha256(data: bytes) -> str:
    """Return the lower-case SHA-256 of archived bytes."""
    return hashlib.sha256(data).hexdigest()


def base_records(lock: bytes | None) -> dict[str, dict]:
    """Derive fixed artifact names and hashes from the reviewed base pins."""
    if lock is None:
        return {}
    current = json.loads(lock)["current"]
    if current is None:
        return {}
    run = current["run"]
    if not re.fullmatch(r"[1-9][0-9]*-[1-9][0-9]*", run):
        raise ValueError("Invalid base evidence run")
    records = {}
    for image in ("app", "keycloak"):
        item = current["images"][image]
        digest(item["digest"])
        for arch in ("amd64", "arm64"):
            platform = item["platforms"][arch]
            for key in ("inventory", "scan", "sbom", "digest"):
                digest(platform[key])
            records[f"base-{image}-{arch}-{run}"] = platform
    return records


def expected(lock: bytes | None, recipe: bytes) -> set[str]:
    """Limit every archive to reviewed source manifests and release-specific data."""
    paths = SOURCE | BOMS | STAGED
    if b"healthcheck/Cargo.lock" in recipe:
        paths.update(HEALTHCHECK)
    if lock is not None:
        paths.update({BASE_LOCK, ".github/workflows/base-images.yml"})
        paths.update(f"{name}/{file}" for name in base_records(lock) for file in BASE_FILES)
    return paths


def check_inputs(files: dict[str, bytes], version: str) -> None:
    """Bind each summary to its BOM and each base manifest to its reviewed hash."""
    lock = files.get(BASE_LOCK)
    if files.keys() != expected(lock, files.get(APP_RECIPE, b"")):
        raise ValueError("Unexpected or missing release evidence")
    for folder, record in base_records(lock).items():
        for file in BASE_FILES:
            if "sha256:" + sha256(files[f"{folder}/{file}"]) != record[Path(file).stem]:
                raise ValueError("Base evidence differs from the reviewed pin")
    for name in IMAGES:
        children(json.loads(files[f"index-{name}/index.json"]), PLATFORMS)
    (trivy,) = re.findall(
        r"^  TRIVY_VERSION: (v[0-9]+\.[0-9]+\.[0-9]+)\r?$", files[WORKFLOW].decode(), re.MULTILINE
    )
    for module in MODULES:
        path = f"{module}/docs/{module}-bom"
        bom = files[path + ".json"]
        check_pair(module, version, bom, files[path + ".xml"])
        summary = json.loads(files[f"scan-{module}/counts.json"])
        if (
            summary.keys() != {"sha256", "trivy", "high", "critical"}
            or summary["sha256"] != sha256(bom)
            or summary["trivy"] != trivy
            or any(
                type(summary[key]) is not int or summary[key] < 0 for key in ("high", "critical")
            )
        ):
            raise ValueError("Unexpected dependency scan summary")
