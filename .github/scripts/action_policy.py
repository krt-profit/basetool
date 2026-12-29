"""Audit pinned workflow and composite action references against the approved repositories."""

import argparse
import json
import math
import re
import sys
import time
import urllib.error
import urllib.request
from datetime import timezone
from email.utils import format_datetime, parsedate_to_datetime
from pathlib import Path

import yaml

GITHUB = Path(__file__).resolve().parents[1]
POLICY = GITHUB / "action-repositories.json"
REFERENCE = re.compile(
    r"(?P<repo>[\w.-]+/[\w.-]+)(?P<path>(?:/[\w.-]+)*)@(?P<sha>[a-f0-9]{40})", re.ASCII
)
MAX_BYTES = 1024 * 1024
MAX_REFERENCES = 128
THROTTLE_BUDGETS = (60, 120)
GITHUB_OWNERS = {"actions", "github"}
ACTION_PATHS = {
    "gradle/actions": ("dependency-submission", "setup-gradle", "wrapper-validation"),
}


def repositories(path=POLICY):
    """Read an explicit set of repository names without wildcards or duplicate approvals."""
    names = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(names, list) or not names or names != sorted(set(names)):
        raise ValueError("Expected sorted, unique action repositories")
    if not all(re.fullmatch(r"[a-z0-9][a-z0-9.-]*/[a-z0-9][a-z0-9._-]*", n) for n in names):
        raise ValueError("Invalid repository in action policy")
    return set(names)


def selected_actions(approved):
    """Render the repository-level selected-actions settings."""
    patterns = sorted(
        f"{repo}{suffix}@*"
        for repo in approved
        if repo.split("/")[0] not in GITHUB_OWNERS
        for suffix in ("", *(f"/{part}" for part in ACTION_PATHS.get(repo, ())))
    )
    return {"github_owned_allowed": True, "verified_allowed": False, "patterns_allowed": patterns}


def references(document):
    """Extract step actions and reusable workflows without interpreting script or input strings."""
    for job in document.get("jobs", {}).values():
        if "uses" in job:
            yield job["uses"]
        for step in job.get("steps", []):
            if "uses" in step:
                yield step["uses"]
    for step in document.get("runs", {}).get("steps", []):
        if "uses" in step:
            yield step["uses"]


def local_references(folder=GITHUB):
    """Inventory the repository workflows and all local composite actions."""
    files = []
    for extension in ("yml", "yaml"):
        files.extend((folder / "workflows").glob(f"*.{extension}"))
        files.extend((folder / "actions").rglob(f"action.{extension}"))
    local = set()
    for path in files:
        target = path if path.parent == folder / "workflows" else path.parent
        name = "./.github/" + target.relative_to(folder).as_posix()
        if (
            name in local
            or path.is_symlink()
            or not path.resolve().is_relative_to(folder.resolve())
        ):
            raise ValueError(f"Ambiguous or external manifest {name}")
        local.add(name)
    for path in sorted(files):
        for ref in references(yaml.safe_load(path.read_text(encoding="utf-8"))):
            if ref.startswith("./"):
                if ref not in local:
                    raise ValueError(f"Uninventoried local action in {path.name}")
                continue
            yield ref


def validate(ref, approved):
    """Require a full immutable reference before any metadata lookup."""
    match = REFERENCE.fullmatch(ref)
    if not match or any(segment in (".", "..") for segment in ref.split("/")):
        raise ValueError("Actions require an explicit repository and full lowercase commit SHA")
    if match["repo"] not in approved:
        raise ValueError(f"Unapproved action repository {match['repo']}")
    return match


def read_manifest(url):
    """Read bounded YAML from the pinned public revision without any runner credentials."""
    for attempt in range(3):
        try:
            with urllib.request.urlopen(url, timeout=15) as result:
                data = result.read(MAX_BYTES + 1)
                if len(data) > MAX_BYTES or result.url != url:
                    raise ValueError("Unexpected action metadata response")
                return yaml.safe_load(data)
        except urllib.error.HTTPError as error:
            error.close()
            if error.code == 404:
                return None
            if error.code < 500 or attempt == 2:
                raise
        except (urllib.error.URLError, TimeoutError):
            if attempt == 2:
                raise
        time.sleep(2**attempt)
    raise RuntimeError("Action metadata unavailable")


def manifest(match):
    """Read an action definition or reusable workflow from the selected commit."""
    base = f"https://raw.githubusercontent.com/{match['repo']}/{match['sha']}{match['path']}"
    if match["path"].startswith("/.github/workflows/"):
        candidates = [base]
    else:
        candidates = [f"{base}/action.yml", f"{base}/action.yaml"]
    for url in candidates:
        document = read_manifest(url)
        if document is not None:
            if not isinstance(document, dict) or not ({"jobs", "runs"} & document.keys()):
                raise ValueError("Invalid action definition")
            return document
    raise ValueError(f"No manifest at {match[0]}")


def throttle_delay(header, budget):
    """Honor an RFC 9110 Retry-After within the remaining pause allowance."""
    if header is None:
        return budget
    if re.fullmatch(r"[0-9]+", header):
        return int(header)
    retry_at = parsedate_to_datetime(header).replace(tzinfo=timezone.utc)
    # Round-trip all three HTTP-date forms because the email parser accepts trailing fields.
    if header not in (
        format_datetime(retry_at, usegmt=True),
        retry_at.strftime("%A, %d-%b-%y %H:%M:%S GMT"),
        retry_at.ctime(),
    ):
        raise ValueError("Invalid HTTP date")
    return max(0, math.ceil(retry_at.timestamp() - time.time()))


def load_with_backoff(load, match, pauses):
    """Share the throttling budget across all references in one audit."""
    while True:
        try:
            return load(match)
        except urllib.error.HTTPError as error:
            if error.code != 429 or (budget := next(pauses, None)) is None:
                raise
            try:
                delay = throttle_delay(error.headers.get("Retry-After"), budget)
            except (ValueError, OverflowError, OSError):
                raise error from None
            if delay > budget:
                raise
            time.sleep(delay)


def inventory(direct, approved, load=manifest):
    """Traverse immutable references once, including nested composite calls."""
    pending = set(direct)
    seen = {}
    if not pending:
        raise ValueError("No direct action references found")
    pauses = iter(THROTTLE_BUDGETS)
    while pending:
        if len(seen) + len(pending) > MAX_REFERENCES:
            raise ValueError("Action graph exceeds the review bound")
        batch = [validate(ref, approved) for ref in sorted(pending)]
        pending.clear()
        for match in batch:
            document = load_with_backoff(load, match, pauses)
            targets = sorted(set(references(document)))
            seen[match[0]] = targets
            pending.update(targets)
        pending.difference_update(seen)
    return seen


def check_coverage(graph, approved):
    """Cover every third-party path explicitly before proposing narrower settings."""
    patterns = set(selected_actions(approved)["patterns_allowed"])
    for ref in graph:
        target = ref.split("@")[0]
        if target.split("/")[0] not in GITHUB_OWNERS and f"{target}@*" not in patterns:
            raise ValueError(f"Action path missing from repository settings: {target}")


def check_settings(approved, current):
    """Reject drift in either the permission mode or the effective selected action list."""
    if not current.get("enabled") or current.get("allowed_actions") != "selected":
        raise ValueError("Selected actions must be enabled")
    if current.get("sha_pinning_required") is not True:
        raise ValueError("The GitHub full SHA requirement must remain enabled")
    for key, expected in selected_actions(approved).items():
        value = current.get(key)
        if key == "patterns_allowed" and isinstance(value, list):
            value = sorted(value)
        if value != expected:
            raise ValueError(f"Repository Actions policy drift in {key}")


def main():
    """Report the complete reviewed dependency graph or emit proposed settings."""
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--selected-actions", action="store_true")
    mode.add_argument("--check-settings", action="store_true")
    args = parser.parse_args()
    approved = repositories()
    if args.check_settings:
        check_settings(approved, json.load(sys.stdin))
        return
    direct = set(local_references())
    graph = inventory(direct, approved)
    check_coverage(graph, approved)
    if args.selected_actions:
        print(json.dumps(selected_actions(approved), indent=2))
    else:
        for ref in sorted(graph):
            print(f"{'direct' if ref in direct else 'nested'} {ref}")
        used = {validate(ref, approved)["repo"] for ref in graph}
        for repo in sorted(approved - used):
            print(f"Review unused approval for {repo}")
        print(
            f"Verified {len(graph)} pinned references including {len(graph) - len(direct)} nested."
        )


if __name__ == "__main__":
    main()
