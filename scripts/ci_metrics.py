#!/usr/bin/env python3
"""Read only public GitHub Actions status and export bounded CI metrics for node_exporter."""

from __future__ import annotations

import argparse
import datetime
import json
import sys
import time
import urllib.request
from pathlib import Path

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


def installation_exception(steps, coverage, checks, conclusion):
    """Recognize only a successful warning with six matches and both evidence gaps explicit."""

    def outcomes(name):
        return [step["conclusion"] for step in steps if step["name"] == name]

    marker = outcomes("Apply installation exception")
    if marker in ([], ["skipped"]):
        return False
    if (
        marker == ["failure"]
        and conclusion == "failure"
        and coverage["conclusion"] == "failure"
        and outcomes("Check installations") == ["skipped"]
    ):
        return False
    if not (
        marker == ["success"]
        and conclusion == "success"
        and coverage["conclusion"] == "skipped"
        and outcomes("Verify release App") == ["success"]
        and outcomes("Check installations") == ["skipped"]
        and checks == {key: 0 for key in POLICY_CHECKS if key != "installations"}
    ):
        raise ValueError("Inconsistent installation exception")
    return True


def verdicts(read, now, workflow, job_name, prefix, categories, coverage_name, deferrable=None):
    """Distinguish a confirmed failure from an unavailable check in the same attempt."""
    run = latest(read, workflow, {"schedule", "workflow_dispatch"})
    (job,) = [item for item in jobs(read, run) if item["name"] == job_name]
    if job["head_sha"] != run["head_sha"] or run["conclusion"] not in {"failure", "success"}:
        raise ValueError("Incomplete run")
    (coverage,) = [row for row in job["steps"] if row["name"] == coverage_name]
    checks = {}
    for category in categories:
        (step,) = [row for row in job["steps"] if row["name"] == f"{prefix} {category}"]
        if step["conclusion"] in {"success", "failure"}:
            checks[category] = int(step["conclusion"] == "failure")
    deferred = False
    if deferrable:
        (delay,) = [row for row in job["steps"] if row["name"] == f"Defer {deferrable}"]
        deferred = delay["conclusion"] == "success" and deferrable not in checks
    complete = coverage["conclusion"] == "success" and len(checks) + int(deferred) == len(
        categories
    )
    if workflow == "policy-monitor" and installation_exception(
        job["steps"], coverage, checks, run["conclusion"]
    ):
        return observed_at(run, now), False, checks
    if (not complete or any(checks.values())) != (run["conclusion"] == "failure"):
        raise ValueError("Inconsistent status")
    return observed_at(run, now), complete, checks


def prior_status(previous, metric, timestamp, categories):
    """Accept only known active alarms and their observation timestamp from the previous scrape."""
    stamp = 0
    rows = set(previous.splitlines())
    for line in rows:
        if line.startswith(timestamp + " ") and line[len(timestamp) + 1 :].isdigit():
            stamp = max(stamp, int(line[len(timestamp) + 1 :]))
    return stamp, {key for key in categories if f'{metric}{{category="{key}"}} 1' in rows}


def render(previous, series, categories, sample, subjects=()):
    """Keep confirmed failures until a newer observation explicitly clears each one."""
    available, timestamp, metric = series
    stamp, active = prior_status(previous, metric, timestamp, categories)
    try:
        when, complete, checks = sample()
    except (ValueError, KeyError, TypeError, OSError):
        when, complete, checks = 0, False, {}
    if when < stamp:
        complete, checks = False, {}
    for key in active:
        if when <= stamp or key not in checks:
            if checks.get(key) == 0:
                complete = False
            checks[key] = 1
    lines = [f"{available} {int(complete)}"]
    if when or active:
        lines.append(f"{timestamp} {max(stamp, when)}")
    if subjects and when:
        verified = sum(checks.get(key) == 0 for key in subjects)
        lines.append(f"basetool_ci_release_verified_subjects {verified}")
    lines.extend(f'{metric}{{category="{key}"}} {flag}' for key, flag in sorted(checks.items()))
    return "\n".join([*lines, ""])


def collect(read, now, previous=""):
    """Read policy drift without treating an outage as a recovery."""
    return render(
        previous,
        (
            "basetool_ci_policy_available",
            "basetool_ci_policy_observed_timestamp_seconds",
            "basetool_ci_policy_drift",
        ),
        POLICY_CHECKS,
        lambda: verdicts(
            read,
            now,
            "policy-monitor",
            "Verify repository policy",
            "Check",
            POLICY_CHECKS,
            "Require complete policy evidence",
        ),
    )


VERIFICATION_CHECKS = ("origins", "checksums", "required", "bases", "archive", "publication")
RELEASE_SUBJECTS = ("backend", "frontend", "ingest", "keycloak", "config", "keycloak-spi")


def collect_verification(read, now, previous=""):
    """Report known failures separately from gaps in release coverage."""
    categories = (*VERIFICATION_CHECKS, *RELEASE_SUBJECTS)
    return render(
        previous,
        (
            "basetool_ci_verification_available",
            "basetool_ci_verification_timestamp_seconds",
            "basetool_ci_verification_failed",
        ),
        categories,
        lambda: verdicts(
            read,
            now,
            "verification-monitor",
            "Observe supply chain evidence",
            "Verify",
            categories,
            "Require complete verification evidence",
            deferrable="required",
        ),
        RELEASE_SUBJECTS,
    )


def previous_scrape(path):
    """Bound reads from the local node exporter textfile."""
    try:
        with Path(path).open("r", encoding="ascii") as source:
            data = source.read(MAX_SIZE + 1)
    except FileNotFoundError:
        return ""
    if len(data) > MAX_SIZE:
        raise CollectorError("Oversized metrics file")
    return data


def main():
    """Publish a complete scrape atomically or retain the previous file on write failure."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True)
    args = parser.parse_args()
    try:
        previous = previous_scrape(args.output)
        now = time.time()
        write_atomically(
            args.output, collect(get, now, previous) + collect_verification(get, now, previous)
        )
    except (OSError, ValueError, CollectorError):
        print("Could not write CI status", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
