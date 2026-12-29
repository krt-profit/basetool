#!/usr/bin/env python3
"""Read only public GitHub Actions status and export bounded CI metrics for node_exporter."""

from __future__ import annotations

import argparse
import datetime
import json
import sys
import time
import urllib.request

from textfile_metrics import CollectorError, write_atomically

REPOSITORY = "krt-profit/basetool"
API = f"https://api.github.com/repos/{REPOSITORY}/actions/"
POLICY_CHECKS = (
    "rulesets",
    "bypasses",
    "tags",
    "actions",
    "installations",
    "environments",
    "releases",
)
MAX_SIZE = 4 * 1024 * 1024


def get(path):
    """Read public status without credentials, redirects or unbounded response bodies."""
    url = API + path
    request = urllib.request.Request(url, headers={"Accept": "application/vnd.github+json"})
    with urllib.request.urlopen(request, timeout=12) as response:
        if response.url != url or response.status != 200:
            raise ValueError("Unexpected response")
        raw = response.read(MAX_SIZE + 1)
    if len(raw) > MAX_SIZE:
        raise ValueError("Too much data")
    return json.loads(raw)


def latest(read, workflow, events):
    """Choose the latest completed trusted main run regardless of conclusion."""
    runs = read(f"workflows/{workflow}.yml/runs?branch=main&status=completed&per_page=10")
    for run in runs["workflow_runs"]:
        if (
            run["event"] in events
            and run["head_branch"] == "main"
            and run["head_repository"]["full_name"] == REPOSITORY
            and run["path"] == f".github/workflows/{workflow}.yml"
            and run["status"] == "completed"
        ):
            return run
    raise ValueError("Missing workflow run")


def observed_at(run, now):
    """Use the original trigger time so rerunning an old observation cannot refresh it."""
    when = datetime.datetime.fromisoformat(run["created_at"].replace("Z", "+00:00")).timestamp()
    if not 0 < when <= now:
        raise ValueError("Invalid timestamp")
    return int(when)


def jobs(read, run):
    """Read jobs from the chosen attempt and reject a partial page."""
    data = read(f"runs/{int(run['id'])}/attempts/{int(run['run_attempt'])}/jobs?per_page=100")
    if len(data["jobs"]) != data["total_count"]:
        raise ValueError("Incomplete job list")
    return data["jobs"]


def policy(read, now):
    """A missing step, unavailable API or ambiguous result is missing evidence."""
    run = latest(read, "policy-monitor", {"schedule", "workflow_dispatch"})
    (job,) = [item for item in jobs(read, run) if item["name"] == "Verify repository policy"]
    if job["head_sha"] != run["head_sha"] or run["conclusion"] not in {"failure", "success"}:
        raise ValueError("Incomplete run")
    (coverage,) = [row for row in job["steps"] if row["name"] == "Require complete policy evidence"]
    if coverage["conclusion"] != "success":
        raise ValueError("Incomplete observation")
    checks = {}
    for category in POLICY_CHECKS:
        (step,) = [row for row in job["steps"] if row["name"] == f"Check {category}"]
        if step["conclusion"] not in {"success", "failure"}:
            raise ValueError("Missing verdict")
        checks[category] = int(step["conclusion"] == "failure")
    if bool(max(checks.values())) != (run["conclusion"] == "failure"):
        raise ValueError("Inconsistent status")
    return [
        f"basetool_ci_policy_observed_timestamp_seconds {observed_at(run, now)}",
        *(f'basetool_ci_policy_drift{{category="{key}"}} {flag}' for key, flag in checks.items()),
    ]


def collect(read, now):
    """Drop stale per-category results whenever the source becomes unreadable."""
    try:
        lines = policy(read, now)
    except (ValueError, KeyError, TypeError, OSError):
        return "basetool_ci_policy_available 0\n"
    return "\n".join(["basetool_ci_policy_available 1", *lines, ""])


def main():
    """Publish a complete scrape atomically or retain the previous file on write failure."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True)
    args = parser.parse_args()
    try:
        write_atomically(args.output, collect(get, time.time()))
    except CollectorError:
        print("Could not write CI status", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
