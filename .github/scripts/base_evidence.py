"""Collect base package evidence and bind native image digests into verified indexes."""

from __future__ import annotations

import json
import subprocess
from pathlib import Path

from base_policy import ARCHES, DIGEST, checksum, repository

BLOCKING = {"HIGH", "CRITICAL"}


def scan(ref: str, arch: str, output: Path) -> dict:
    """Scan all OS packages at the selected digest using fresh vulnerability data."""
    if arch not in ARCHES or not DIGEST.fullmatch(ref.partition("@")[2]):
        raise ValueError("unapproved scan subject")
    subprocess.run(
        [
            "trivy",
            "image",
            "--image-src",
            "remote",
            "--platform",
            f"linux/{arch}",
            "--scanners",
            "vuln",
            "--list-all-pkgs",
            "--format",
            "json",
            "--output",
            str(output),
            ref,
        ],
        check=True,
    )
    report = json.loads(output.read_bytes())
    check_scan(report, ref, arch)
    return report


def check_scan(report: dict, ref: str, arch: str) -> None:
    """Reject reports for a different manifest or platform."""
    config = report["Metadata"]["ImageConfig"]
    if report["ArtifactName"] != ref or config["architecture"] != arch or config["os"] != "linux":
        raise ValueError("incorrect scan identity")


def packages(report: dict) -> list:
    """Require a nonempty OS inventory including distro release and architecture."""
    inventory = sorted(
        [pkg["Name"], pkg["Version"], pkg.get("Release", ""), pkg.get("Arch", "")]
        for result in report["Results"]
        if result.get("Class") == "os-pkgs"
        for pkg in result["Packages"]
    )
    if not inventory or not all(item[0] and item[1] for item in inventory):
        raise ValueError("missing OS package inventory")
    return inventory


def fixed_findings(report: dict) -> int:
    """Count fixable HIGH and CRITICAL vulnerabilities, including non-OS libraries."""
    return sum(
        1
        for result in report["Results"]
        for finding in result.get("Vulnerabilities", [])
        if finding["Severity"] in BLOCKING and finding.get("FixedVersion")
    )


def inspect_scan(name: str, arch: str, digest: str, directory: Path) -> dict:
    """Bind the inventory, SBOM and clean scan to the actual build output."""
    if not DIGEST.fullmatch(digest):
        raise ValueError("invalid native image digest")
    raw = (directory / "scan.json").read_bytes()
    report = json.loads(raw)
    check_scan(report, f"{repository(name)}@{digest}", arch)
    inventory = (directory / "inventory.json").read_bytes()
    if json.loads(inventory) != packages(report) or fixed_findings(report):
        raise ValueError("inconsistent inventory or blocking vulnerability")
    sbom = (directory / "sbom.json").read_bytes()
    document = json.loads(sbom)
    component = document["metadata"]["component"]
    if (
        document["bomFormat"] != "CycloneDX"
        or not document["components"]
        or component["type"] != "container"
        or component["name"] != report["ArtifactName"]
    ):
        raise ValueError("missing or unrelated CycloneDX evidence")
    return {
        "digest": digest,
        "inventory": checksum(inventory),
        "scan": checksum(raw),
        "sbom": checksum(sbom),
    }


def collect(name: str, arch: str, directory: Path) -> None:
    """Produce the three platform evidence files from one scanner result."""
    digest = (directory / "digest.txt").read_text(encoding="utf-8").strip()
    path = directory / "scan.json"
    report = scan(f"{repository(name)}@{digest}", arch, path)
    (directory / "inventory.json").write_text(
        json.dumps(packages(report), indent=2) + "\n", encoding="utf-8"
    )
    subprocess.run(
        [
            "trivy",
            "convert",
            "--format",
            "cyclonedx",
            "--output",
            str(directory / "sbom.json"),
            str(path),
        ],
        check=True,
    )
    inspect_scan(name, arch, digest, directory)


def check_index(index: dict, platforms: dict) -> None:
    """Match both native manifests exactly, with no extras or missing platforms."""
    expected = {(arch, platforms[arch]["digest"]) for arch in ARCHES}
    actual = {
        (item["platform"]["architecture"], item["digest"])
        for item in index["manifests"]
        if item["platform"]["os"] == "linux"
    }
    if len(index["manifests"]) != len(expected) or actual != expected:
        raise ValueError("unexpected base index coverage")


def publish_index(name: str, run: str, root: Path) -> dict:
    """Assemble by digest and validate the metadata digest independently of the tag."""
    platforms = {}
    for arch in ARCHES:
        folder = root / f"base-{name}-{arch}-{run}"
        digest = (folder / "digest.txt").read_text(encoding="utf-8").strip()
        platforms[arch] = inspect_scan(name, arch, digest, folder)
    image = repository(name)
    metadata = root / f"{name}.json"
    command = ["docker", "buildx", "imagetools"]
    subprocess.run(
        [
            *command,
            "create",
            "--metadata-file",
            str(metadata),
            "--tag",
            f"{image}:build-{run}",
            *(f"{image}@{entry['digest']}" for entry in platforms.values()),
        ],
        check=True,
    )
    digest = json.loads(metadata.read_bytes())["containerimage.descriptor"]["digest"]
    if not DIGEST.fullmatch(digest):
        raise ValueError("invalid assembled digest")
    index = json.loads(subprocess.check_output([*command, "inspect", f"{image}@{digest}", "--raw"]))
    check_index(index, platforms)
    return {"digest": digest, "platforms": platforms}
