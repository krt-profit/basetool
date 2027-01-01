#!/usr/bin/env python3
"""Publish attested SBOMs once, filling only missing assets in the same workflow's draft."""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
from dataclasses import dataclass
from http.client import HTTPSConnection
from pathlib import Path

from evidence_inputs import (
    APP_RECIPE,
    ARCHIVE,
    BASE_LOCK,
    BOMS,
    HEALTHCHECK,
    REPO,
    SOURCE,
    expected,
    sha256,
)
from maintenance_inputs import (
    INVENTORIES,
    MAX_INVENTORY_BYTES,
    MODULES,
    check_pair,
    read_files,
    release_version,
)
from release_evidence import (
    INDEX,
    MAX_ARCHIVE,
    PUBLISH,
    SIGNATURE,
    Release,
    archive,
    verify,
    verify_bundle,
    verify_images,
)


def request(method: str, path: str, *, data=None, asset: bytes | None = None):
    """Send only to GitHub's API or release upload host and refuse redirects."""
    upload = asset is not None
    host = "uploads.github.com" if upload else "api.github.com"
    headers = {
        "Accept": "application/vnd.github+json",
        "Content-Type": "application/octet-stream" if upload else "application/json",
        "Authorization": f"Bearer {os.environ['GH_TOKEN']}",
        "User-Agent": "basetool-release",
        "X-GitHub-Api-Version": "2026-03-10",
    }
    body = json.dumps(data).encode() if data is not None else asset
    connection = HTTPSConnection(host, timeout=60)
    try:
        connection.request(method, f"/repos/krt-profit/basetool/{path}", body, headers)
        response = connection.getresponse()
        if response.status != (201 if method == "POST" else 200):
            raise ValueError(f"{method} {path} failed with HTTP {response.status}")
        return json.load(response)
    finally:
        connection.close()


def find_release(tag: str) -> dict | None:
    """Include drafts and reject duplicate releases for one tag."""
    page = 1
    limit = 100
    match = None
    while True:
        releases = request("GET", f"releases?per_page={limit}&page={page}")
        if not isinstance(releases, list):
            raise TypeError("Invalid release listing")
        for release in releases:
            if release["tag_name"] == tag:
                if match is not None:
                    raise ValueError("Ambiguous release tag")
                match = release
        if len(releases) < limit:
            return match
        page += 1


def release_id(release: dict) -> int:
    """Require a numeric release ID before addressing a draft."""
    value = release["id"]
    if type(value) is not int or value <= 0:
        raise ValueError("Invalid release ID")
    return value


def inventory(version: str) -> dict[str, bytes]:
    """Read the exact attested files and verify their CycloneDX pairs."""
    paths = [Path(path) for path in os.environ["ASSETS"].split()]
    if len(paths) != len(INVENTORIES) or set(paths) != INVENTORIES:
        raise ValueError("Unexpected release inventory")
    contents = {path.name: path.read_bytes() for path in paths}
    for module in MODULES:
        check_pair(module, version, contents[f"{module}-bom.json"], contents[f"{module}-bom.xml"])
    return contents


def verify_asset(asset: dict, expected: bytes) -> None:
    """Require the uploaded bytes to match GitHub's SHA-256 digest."""
    digest = "sha256:" + sha256(expected)
    if asset["state"] != "uploaded" or asset["digest"] != digest or asset["size"] != len(expected):
        raise ValueError("Release asset is incomplete or differs from the merge")


@dataclass(frozen=True)
class Publication:
    """Bind the attested inventory to one protected merge and workflow run."""

    tag: str
    object_id: str
    merge: str
    notes: str
    assets: dict[str, bytes]

    def verify_tag(self) -> None:
        """Require the exact ref object already resolved by the checkout-free tag job."""
        ref = request("GET", f"git/ref/tags/{self.tag}")
        if ref["ref"] != f"refs/tags/{self.tag}" or ref["object"]["sha"] != self.object_id:
            raise ValueError("The verified release tag changed")

    def missing(self, release: dict) -> dict[str, bytes]:
        """Validate all existing files before proposing the first write."""
        if release["tag_name"] != self.tag or release["prerelease"] is not False:
            raise ValueError("Wrong release identity")
        if not isinstance(release["assets"], list):
            raise TypeError("Invalid asset list")
        remaining = self.assets.copy()
        for asset in release["assets"]:
            content = remaining.pop(asset["name"], None)
            if content is None:
                raise ValueError("Unexpected or duplicate release asset")
            verify_asset(asset, content)
        if release["draft"] is False:
            if release["immutable"] is not True or remaining:
                raise ValueError("Published release must be immutable and complete")
        elif (
            release["draft"] is not True
            or release["author"]["login"] != "github-actions[bot]"
            or release["name"] != self.tag
            or release["body"].splitlines() != self.notes.splitlines()
        ):
            raise ValueError("Draft does not belong to this release run")
        return remaining

    def plan(self) -> str:
        """Report a completed publication, a specific resumable draft, or an unused tag."""
        self.verify_tag()
        return self.target(find_release(self.tag))

    def target(self, current: dict | None) -> str:
        """Check release state against one snapshot of all uploaded assets."""
        if current is None:
            return "new"
        self.missing(current)
        return str(release_id(current)) if current["draft"] else "complete"

    def publish(self, target: str) -> None:
        """Recheck the plan after attestation and publish only a verified complete draft."""
        if target != "new" and not re.fullmatch(r"[1-9][0-9]*", target):
            raise ValueError("Expected a draft ID or a new release")
        if self.plan() != target:
            raise ValueError("Release changed during attestation")
        if target == "new":
            draft = request(
                "POST",
                "releases",
                data={
                    "tag_name": self.tag,
                    "target_commitish": self.merge,
                    "name": self.tag,
                    "body": self.notes,
                    "draft": True,
                },
            )
            target = str(release_id(draft))
        path = f"releases/{target}"
        draft = request("GET", path)
        self.require_draft(target, draft)
        for name, content in self.missing(draft).items():
            uploaded = request("POST", f"{path}/assets?name={name}", asset=content)
            if uploaded["name"] != name:
                raise ValueError("Upload returned a different asset")
            verify_asset(uploaded, content)
        current = request("GET", path)
        self.require_draft(target, current)
        if self.missing(current):
            raise ValueError("Release draft is incomplete after upload")
        self.verify_tag()
        request("PATCH", path, data={"draft": False})
        published = request("GET", path)
        if str(release_id(published)) != target or published["draft"] is not False:
            raise ValueError("Publication did not complete")
        self.missing(published)
        self.verify_tag()

    @staticmethod
    def require_draft(target: str, release: dict) -> None:
        """Refuse to mutate a different or already published release."""
        if str(release_id(release)) != target or release["draft"] is not True:
            raise ValueError("Release is no longer the expected draft")


def public_inputs() -> dict[str, bytes]:
    """Collect only reviewed public files from the pristine merge checkout."""
    paths = SOURCE | BOMS | HEALTHCHECK
    if Path(BASE_LOCK).is_file():
        paths.update({BASE_LOCK, ".github/workflows/base-images.yml"})
    files = {}
    for name in paths:
        path = Path(name)
        if (
            path.is_symlink()
            or not path.is_file()
            or not 0 < path.stat().st_size <= MAX_INVENTORY_BYTES
        ):
            raise ValueError("Invalid public release input")
        files[name] = path.read_bytes()
    return files


def release_files(root: Path, inputs: dict[str, bytes]) -> dict[str, bytes]:
    """Import only the expected data from the read-only collector."""
    required = expected(inputs.get(BASE_LOCK), inputs[APP_RECIPE]) - inputs.keys()
    staged = read_files(root / "proofs", {Path(path) for path in required}, MAX_INVENTORY_BYTES)
    return inputs | {path.as_posix(): data for path, data in staged.items()}


def original_archive(release: dict | None) -> bytes | None:
    """Retain the original signed bytes across a retry with a different signing time."""
    matches = [asset for asset in release["assets"] if asset["name"] == ARCHIVE] if release else []
    if not matches:
        return None
    (asset,) = matches
    if type(asset["size"]) is not int or not 0 < asset["size"] <= MAX_ARCHIVE:
        raise ValueError("Invalid archive length")
    url = f"repos/{REPO}/releases/assets/{release_id(asset)}"
    response = subprocess.run(
        ["gh", "api", "-H", "Accept: application/octet-stream", url],
        check=True,
        stdout=subprocess.PIPE,
    )
    verify_asset(asset, response.stdout)
    return response.stdout


def verified_archive(data: bytes, release: Release, trust: Path, inputs: dict[str, bytes]) -> bytes:
    """Bind the recovered or freshly signed archive to this exact checkout."""
    files = verify(data, release, trust)
    if {key: files[key] for key in inputs} != inputs or (BASE_LOCK in files) != (
        BASE_LOCK in inputs
    ):
        raise ValueError("Signed release differs from the approved source")
    return data


def prepare_evidence(publication: Publication, release: Release, root: Path) -> tuple[str, bool]:
    """Plan a new signature only if no attested archive exists on this release."""
    publication.verify_tag()
    current = find_release(release.tag)
    original = original_archive(current)
    trust = root / "trusted-root.jsonl"
    inputs = public_inputs()
    if original is not None:
        verified_archive(original, release, trust, inputs)
        (root / ARCHIVE).write_bytes(original)
        publication.assets[ARCHIVE] = original
    target = publication.target(current)
    if original is None:
        if target == "complete":
            raise ValueError("A published release lacks signed evidence")
        if os.environ.get("STAGED") != "true":
            raise ValueError("No signed archive or fresh evidence available")
        files = release_files(root, inputs)
        index = release.index(files)
        verify_images(release, files, trust)
        Path(INDEX).write_bytes(index)
    return target, original is None


def stage_archive(release: Release, root: Path) -> None:
    """Assemble verified evidence once before the separate archive attestation."""
    inputs = public_inputs()
    files = release_files(root, inputs)
    bundle = Path(os.environ["PROVENANCE"]).read_bytes()
    data = archive(files | {INDEX: Path(INDEX).read_bytes(), SIGNATURE: bundle})
    verified_archive(data, release, root / "trusted-root.jsonl", inputs)
    (root / ARCHIVE).write_bytes(data)


def signed_archive(release: Release, root: Path) -> bytes:
    """Authenticate the exact staged bytes and their inventory before any release write."""
    data = (root / ARCHIVE).read_bytes()
    trust = root / "trusted-root.jsonl"
    proof = Path(os.environ["ZIP_PROVENANCE"]).read_bytes()
    subjects = verify_bundle(data, proof, trust, release.merge, PUBLISH, "refs/heads/main")
    if subjects != [{"name": ARCHIVE, "digest": {"sha256": sha256(data)}}]:
        raise ValueError("Unexpected release archive provenance")
    return verified_archive(data, release, trust, public_inputs())


def main() -> None:
    """Check release state before attestation, then apply only that plan."""
    if os.environ["GITHUB_REPOSITORY"] != REPO:
        raise ValueError("Unexpected release repository")
    version = release_version(os.environ["VERSION"])
    merge = os.environ["GITHUB_SHA"]
    object_id = os.environ["TAG_OBJECT"]
    release = Release(f"v{version}", merge, object_id)
    root = Path(os.environ["RUNNER_TEMP"])
    if sys.argv[1:] == ["stage"]:
        stage_archive(release, root)
        return
    notes = Path(os.environ["NOTES"]).read_text(encoding="utf-8").rstrip()
    marker = f"<!-- basetool-release {os.environ['GITHUB_RUN_ID']} {merge} -->"
    publication = Publication(
        f"v{version}", object_id, merge, f"{notes}\n\n{marker}", inventory(version)
    )
    if sys.argv[1:] == ["publish"]:
        publication.assets[ARCHIVE] = signed_archive(release, root)
        publication.publish(os.environ["DRAFT_TARGET"])
        result = "Published and verified immutable release"
    elif sys.argv[1:] == ["plan"]:
        target, attest = prepare_evidence(publication, release, root)
        with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
            print(f"target={target}", file=output)
            print(f"attest={str(attest).lower()}", file=output)
        result = (
            "Verified existing immutable release" if target == "complete" else "Checked draft plan"
        )
    else:
        raise ValueError("Expected plan, stage or publish")
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as summary:
        print(
            f"{result} for v{version} with {len(INVENTORIES)} SBOMs and verified evidence.",
            file=summary,
        )


if __name__ == "__main__":
    main()
