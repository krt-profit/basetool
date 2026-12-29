#!/usr/bin/env python3
"""Publish attested SBOMs once, filling only missing assets in the same workflow's draft."""

from __future__ import annotations

import hashlib
import json
import os
import re
import sys
from dataclasses import dataclass
from http.client import HTTPSConnection
from pathlib import Path

from maintenance_inputs import INVENTORIES, MODULES, check_pair, release_version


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
    digest = "sha256:" + hashlib.sha256(expected).hexdigest()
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
        current = find_release(self.tag)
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


def main() -> None:
    """Check release state before attestation, then apply only that plan."""
    if os.environ["GITHUB_REPOSITORY"] != "krt-profit/basetool":
        raise ValueError("Unexpected release repository")
    version = release_version(os.environ["VERSION"])
    merge = os.environ["GITHUB_SHA"]
    object_id = os.environ["TAG_OBJECT"]
    if not all(re.fullmatch(r"[0-9a-f]{40}", value) for value in (merge, object_id)):
        raise ValueError("Invalid commit or tag object")
    notes = Path(os.environ["NOTES"]).read_text(encoding="utf-8").rstrip()
    marker = f"<!-- basetool-release {os.environ['GITHUB_RUN_ID']} {merge} -->"
    publication = Publication(
        f"v{version}", object_id, merge, f"{notes}\n\n{marker}", inventory(version)
    )
    if sys.argv[1:] == ["publish"]:
        publication.publish(os.environ["DRAFT_TARGET"])
        result = "Published and verified immutable release"
    elif sys.argv[1:] == ["plan"]:
        target = publication.plan()
        with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
            print(f"target={target}", file=output)
        result = (
            "Verified existing immutable release" if target == "complete" else "Checked draft plan"
        )
    else:
        raise ValueError("Expected plan or publish")
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as summary:
        print(f"{result} for v{version} with {len(publication.assets)} SBOMs.", file=summary)


if __name__ == "__main__":
    main()
