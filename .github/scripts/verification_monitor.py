"""Verify independent supply chain signals without publishing source data or identities."""

import datetime
import json
import os
import re
import subprocess
import sys
import time
from pathlib import Path

import input_observation

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "actions" / "verify-one-release"))
from verify_provenance import MODULES, REPO, download_history, verify_subject

REQUIRED = {
    "Build, Test & Lint",
    "Analyze (java-kotlin)",
    "Linters",
    "Repository gates",
    "Self-tests",
    "Container checks",
    "Analyze (actions, python, js)",
    "Commit & repo gates",
    "Dependency review",
}
PR_GRACE = 90 * 60
BASE_MAX_AGE = 30 * 3600
ERRORS = (OSError, ValueError, TypeError, KeyError, subprocess.SubprocessError)


class PublicationFailed(ValueError):
    """The protected publisher returned an explicit negative verdict."""


def get(path):
    """Use only the repository API. Never echo a response or its error text."""
    data = subprocess.check_output(
        ["gh", "api", f"repos/{REPO}/{path}"], stderr=subprocess.DEVNULL, timeout=30
    )
    return json.loads(data)


def age(row, now):
    """Reject future observations instead of extending their useful lifetime."""
    delta = (
        now - datetime.datetime.fromisoformat(row["created_at"].replace("Z", "+00:00")).timestamp()
    )
    if delta < 0:
        raise ValueError("Invalid observation")
    return delta


def checks(read, now):
    """Require successful Actions checks on the active commit after a run grace period."""
    pulls = read("pulls?state=open&base=main&per_page=100")
    if not isinstance(pulls, list) or len(pulls) >= 100:
        raise ValueError("Incomplete pull list")
    result = "ok"
    for pull in pulls:
        if pull["draft"]:
            continue
        sha = pull["head"]["sha"]
        if not re.fullmatch("[0-9a-f]{40}", sha):
            raise ValueError("Unknown head")
        payload = read(f"commits/{sha}/check-runs?app_id=15368&per_page=100")
        if payload["total_count"] != len(payload["check_runs"]):
            raise ValueError("Incomplete checks")
        runs = [
            row
            for row in payload["check_runs"]
            if row["app"]["id"] == 15368 and row["head_sha"] == sha and row["name"] in REQUIRED
        ]
        first = min(
            (run["started_at"] for run in runs if run["started_at"]), default=pull["created_at"]
        )
        expired = age({"created_at": max(first, pull["created_at"])}, now) >= PR_GRACE
        for name in REQUIRED:
            states = [run["conclusion"] for run in runs if run["name"] == name]
            if any(state not in {None, "success"} for state in states):
                return "failed"
            if not states or None in states:
                if expired:
                    return "failed"
                result = "pending"
    return result


def main_runs(read, workflow):
    """Return completed main runs from the expected repository and workflow."""
    runs = read(f"actions/workflows/{workflow}.yml/runs?branch=main&status=completed&per_page=10")
    return [
        run
        for run in runs["workflow_runs"]
        if run["head_repository"]["full_name"] == REPO
        and run["head_branch"] == "main"
        and run["status"] == "completed"
        and run["path"] == f".github/workflows/{workflow}.yml"
    ]


def bases(read, now):
    """A missing or stale daily run is a gap even if the last build passed."""
    for run in main_runs(read, "base-images"):
        if run["event"] in {"schedule", "workflow_dispatch"}:
            if age(run, now) > BASE_MAX_AGE:
                return "unknown"
            return "ok" if run["conclusion"] == "success" else "failed"
    return "unknown"


def published_revision(read):
    """Skip superseded green no-ops, never a failed or incomplete publication."""
    for run in main_runs(read, "release-images"):
        if run["event"] != "push":
            continue
        if run["conclusion"] in {"failure", "timed_out", "action_required"}:
            raise PublicationFailed("Publication failed")
        if run["conclusion"] != "success":
            raise ValueError("No publication result")
        data = read(f"actions/runs/{int(run['id'])}/jobs?filter=latest&per_page=100")
        if len(data["jobs"]) != data["total_count"]:
            raise ValueError("Partial release run")
        jobs = {job["name"]: job["conclusion"] for job in data["jobs"]}
        if (
            jobs.get("Publish the signed release indexes") == "skipped"
            and jobs.get("Validate the six image indexes") == "skipped"
        ):
            continue
        names = {
            "Publish the signed release indexes",
            "Validate the six image indexes",
            *(f"Sign and attest ({module})" for module in MODULES),
        }
        if not all(jobs.get(name) == "success" for name in names):
            raise PublicationFailed("Incomplete release")
        if not re.fullmatch("[0-9a-f]{40}", run["head_sha"]):
            raise ValueError("Unknown source")
        return run["head_sha"]
    raise ValueError("No complete publication")


def verify_image(module, revision, work):
    """Resolve once and check this digest's SLSA evidence under the release identity."""
    image = f"ghcr.io/{REPO}-{module}"
    data = subprocess.check_output(
        [
            "docker",
            "buildx",
            "imagetools",
            "inspect",
            f"{image}:sha-{revision[:7]}",
            "--format",
            "{{.Manifest.Digest}}",
        ],
        stderr=subprocess.DEVNULL,
        timeout=45,
    )
    digest = data.decode("ascii").strip()
    if not re.fullmatch("sha256:[0-9a-f]{64}", digest):
        raise ValueError("Missing subject")
    file = work / f"{module}.jsonl"
    download_history(digest, file)
    verify_subject(image, digest, revision, file)


def archive(read, now):
    """Check immutable coverage only for releases containing the evidence contract."""
    latest = read("releases/latest")
    tag = latest["tag_name"]
    if not re.fullmatch(r"v\d+\.\d+\.\d+", tag):
        raise ValueError("Unexpected release")
    if not input_observation.git(
        "ls-tree", "--name-only", f"refs/tags/{tag}", "--", ".github/scripts/release_evidence.py"
    ):
        return "ok"
    assets = latest["assets"]
    required = {
        f"{name}-bom.{ext}"
        for name in ("backend", "frontend", "ingest", "keycloak-spi")
        for ext in ("json", "xml")
    }
    required.add("release-evidence.zip")
    complete = (
        latest["immutable"]
        and len(assets) == len(required)
        and {a["name"] for a in assets} == required
    )
    if not complete or not all(
        a["state"] == "uploaded"
        and a["size"] > 0
        and re.fullmatch(r"sha256:[0-9a-f]{64}", a["digest"])
        for a in assets
    ):
        return "failed"
    return "ok"


def observe(
    read, now, work, inspect=verify_image, inputs=input_observation.observe, *, registry=True
):
    """Keep independent categories visible when a dependency is unavailable."""
    outputs = {}
    try:
        flags = inputs()
        if set(flags) != {"origins", "checksums"}:
            raise ValueError("Missing input status")
        for name, flag in flags.items():
            outputs[name] = "failed" if flag else "ok"
    except (*ERRORS, input_observation.ET.ParseError):
        outputs.update(origins="unknown", checksums="unknown")
    for name, check in (("required", checks), ("bases", bases), ("archive", archive)):
        try:
            outputs[name] = check(read, now)
        except ERRORS:
            outputs[name] = "unknown"
    try:
        revision = published_revision(read)
    except PublicationFailed:
        outputs["publication"] = "failed"
    except ERRORS:
        outputs["publication"] = "unknown"
    else:
        outputs["publication"] = "ok"
    if outputs["publication"] != "ok" or not registry:
        return {**outputs, **dict.fromkeys(MODULES, "unknown")}
    for module in MODULES:
        try:
            inspect(module, revision, work)
            outputs[module] = "ok"
        except ValueError:
            outputs[module] = "failed"
        except ERRORS:
            outputs[module] = "unknown"
    return outputs


if __name__ == "__main__":
    import tempfile

    with tempfile.TemporaryDirectory() as folder:
        result = observe(
            get, time.time(), Path(folder), registry=os.environ["REGISTRY"] == "success"
        )
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as file:
        for key, value in result.items():
            print(f"{key}={value}", file=file)
        print(f"complete={str('unknown' not in result.values()).lower()}", file=file)
