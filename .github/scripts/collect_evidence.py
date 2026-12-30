"""Collect bounded public artifacts from the approved release and base runs."""

from __future__ import annotations

import json
import os
import subprocess
import tempfile
import time
from http.client import HTTPException
from pathlib import Path

from evidence_inputs import (
    ARCHIVE,
    BASE_FILES,
    BASE_LOCK,
    REPO,
    STAGED,
    WORKFLOW,
    base_records,
    sha256,
)
from maintenance_inputs import MAX_INVENTORY_BYTES, read_files, release_version
from publish_release import find_release

POLL_SECONDS = 30
MAX_WAIT_SECONDS = 90 * 60


def successful_run(runs: list, merge: str, tag: str) -> int | None:
    """Accept only a unique successful tag push in the canonical repository."""
    candidates = [
        item
        for item in runs
        if item["head_branch"] == tag
        and item["head_sha"] == merge
        and item["event"] == "push"
        and item["path"] == WORKFLOW
        and item["head_repository"]["full_name"] == REPO
    ]
    if not candidates:
        return None
    if len(candidates) != 1:
        raise ValueError("Ambiguous image evidence")
    run = candidates[0]
    if run["status"] != "completed":
        return None
    if run["conclusion"] != "success" or type(run["id"]) is not int or run["id"] <= 0:
        raise ValueError("Release Images did not complete successfully")
    return run["id"]


def wait_for_images(merge: str, tag: str) -> int:
    """Allow the independently triggered image run to finish within a fixed budget."""
    deadline = time.monotonic() + MAX_WAIT_SECONDS
    url = f"repos/{REPO}/actions/workflows/release-images.yml/runs?event=push&head_sha={merge}&per_page=100"
    while time.monotonic() < deadline:
        response = subprocess.run(["gh", "api", url], check=True, stdout=subprocess.PIPE)
        listing = json.loads(response.stdout)
        if listing["total_count"] != len(listing["workflow_runs"]):
            raise ValueError("Incomplete image run listing")
        run = successful_run(listing["workflow_runs"], merge, tag)
        if run is not None:
            return run
        time.sleep(POLL_SECONDS)
    raise TimeoutError("Release Images did not complete in time")


def download(run: int, name: str, files: set[str]) -> dict[str, bytes]:
    """Accept only the named regular files from an isolated artifact directory."""
    with tempfile.TemporaryDirectory() as work:
        subprocess.run(
            ["gh", "run", "download", str(run), "--repo", REPO, "--name", name, "--dir", work],
            check=True,
        )
        data = read_files(Path(work), {Path(file) for file in files}, MAX_INVENTORY_BYTES)
        return {key.name: value for key, value in data.items()}


def collect(run: int, root: Path) -> None:
    """Discard raw reports after binding the approved base evidence to its pins."""
    for name in sorted({path.split("/")[0] for path in STAGED}):
        names = {path.split("/")[1] for path in STAGED if path.startswith(name + "/")}
        files = download(run, name, names)
        if name.startswith("scan-"):
            files["counts.json"] = json.dumps(
                json.loads(files["counts.json"]), sort_keys=True
            ).encode()
        write_files(root / name, files)
    if Path(BASE_LOCK).exists():
        for name, record in base_records(Path(BASE_LOCK).read_bytes()).items():
            base_run = int(name.split("-")[-2])
            files = download(base_run, name, {*BASE_FILES, "scan.json", "digest.txt"})
            if (
                files.pop("digest.txt").decode().strip() != record["digest"]
                or "sha256:" + sha256(files.pop("scan.json")) != record["scan"]
            ):
                raise ValueError("Unexpected base image or scan")
            write_files(root / name, files)


def write_files(directory: Path, files: dict[str, bytes]) -> None:
    """Write only fixed file names to a fresh staging directory."""
    directory.mkdir(parents=True)
    for name, body in files.items():
        (directory / name).write_bytes(body)


def stage_if_needed(tag: str) -> bool:
    """Collect fresh proofs when no published evidence is visible to the reader."""
    release = find_release(tag)
    if release and any(asset["name"] == ARCHIVE for asset in release["assets"]):
        return False
    run = wait_for_images(os.environ["GITHUB_SHA"], tag)
    collect(run, Path(os.environ["RUNNER_TEMP"]) / "proofs")
    return True


def main() -> None:
    """Let the writer check for an existing signed archive even when fresh proofs expire."""
    tag = "v" + release_version(os.environ["VERSION"])
    try:
        staged = stage_if_needed(tag)
    except (
        OSError,
        HTTPException,
        KeyError,
        TypeError,
        ValueError,
        subprocess.CalledProcessError,
    ) as error:
        print(
            f"::warning::Collection failed ({type(error).__name__}). A verified release archive is required."
        )
        staged = False
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
        print(f"staged={str(staged).lower()}", file=output)


if __name__ == "__main__":
    main()
