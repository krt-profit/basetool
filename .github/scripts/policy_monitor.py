"""Compare repository protections with reviewed fingerprints without logging raw metadata."""

import argparse
import datetime
import hashlib
import json
import os
import subprocess
from pathlib import Path
from urllib.parse import quote

REPO = "repos/krt-profit/basetool"
BASELINE = Path(__file__).resolve().parents[1] / "policy-baseline.json"
CATEGORIES = (
    "rulesets",
    "bypasses",
    "tags",
    "actions",
    "installations",
    "environments",
    "releases",
)
ERRORS = (OSError, ValueError, TypeError, KeyError, subprocess.SubprocessError)


def fingerprint(value):
    """Make array ordering and object key ordering irrelevant, retaining duplicates."""

    def ordered(item):
        if isinstance(item, list):
            return sorted(
                (ordered(row) for row in item), key=lambda row: json.dumps(row, sort_keys=True)
            )
        if isinstance(item, dict):
            return {key: ordered(row) for key, row in item.items()}
        return item

    body = json.dumps(ordered(value), sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(body.encode()).hexdigest()


def request(path):
    """Read one bounded GitHub response without forwarding error bodies."""
    call = subprocess.run(
        ["gh", "api", "--include", "-H", "X-GitHub-Api-Version: 2022-11-28", path],
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
        check=False,
        timeout=30,
    )
    headers, _, body = call.stdout.replace(b"\r\n", b"\n").partition(b"\n\n")
    if path == REPO + "/immutable-releases" and headers.split()[1:2] == [b"404"]:
        return {"enabled": False}
    call.check_returncode()
    return json.loads(body)


def collection(get, path, key):
    """Refuse a partial page before using any repository data."""
    data = get(path + "?per_page=100")
    if len(data[key]) != data["total_count"]:
        raise ValueError("Incomplete page")
    return data[key]


def rulesets(get):
    """Include inherited rules and notice an added, removed or disabled policy."""
    rows = get(f"{REPO}/rulesets?includes_parents=true&per_page=100")
    if not isinstance(rows, list) or len(rows) >= 100:
        raise ValueError("Missing or oversized ruleset inventory")
    return [get(f"{REPO}/rulesets/{int(row['id'])}") for row in rows]


def policy(rows, tag):
    """Separate protected tag checks from branch and push rules."""
    return [
        {
            key: row[key]
            for key in ("id", "target", "enforcement", "conditions", "rules", "source_type")
        }
        for row in rows
        if (row["target"] == "tag") == tag
    ]


def bypass_version(rows):
    """Bind hidden bypass lists to the revision last verified by a ruleset administrator."""
    return [
        [
            row["id"],
            datetime.datetime.fromisoformat(row["updated_at"].replace("Z", "+00:00")).timestamp(),
        ]
        for row in rows
    ]


def bypass_actors(rows):
    """Only ruleset writers receive the full exception list from GitHub."""
    return [[row["id"], row["bypass_actors"]] for row in rows]


def installations(get):
    """Represent the approved installations without recording account names or event data."""
    rows = collection(get, "orgs/krt-profit/installations", "installations")
    if not isinstance(rows, list):
        raise TypeError("Invalid installation inventory")
    return [
        None
        if row is None
        else [
            row["id"],
            row["repository_selection"],
            row["suspended_at"] is None,
            row["permissions"],
        ]
        for row in rows
    ]


def environments(get):
    """Track protected reviewers, branch restrictions and each environment identity."""
    result = []
    for env in collection(get, REPO + "/environments", "environments"):
        name = quote(env["name"], safe="")
        branches = []
        policy = env["deployment_branch_policy"]
        if policy is not None and policy["custom_branch_policies"]:
            branches = collection(
                get, f"{REPO}/environments/{name}/deployment-branch-policies", "branch_policies"
            )
        rules = []
        for rule in env["protection_rules"]:
            reviewers = [
                [item["type"], item["reviewer"]["id"]] for item in rule.get("reviewers", [])
            ]
            rules.append(
                {
                    "type": rule["type"],
                    "prevent_self_review": rule.get("prevent_self_review"),
                    "wait_timer": rule.get("wait_timer"),
                    "reviewers": reviewers,
                }
            )
        result.append(
            [
                env["id"],
                name,
                env["can_admins_bypass"],
                env["deployment_branch_policy"],
                rules,
                [{"type": item["type"], "name": item["name"]} for item in branches],
            ]
        )
    return result


def actions(get):
    """Include workflow defaults, approval policy, SHA enforcement and permitted repositories."""
    root = REPO + "/actions/permissions"
    mode = get(root)
    if mode["enabled"] is False or mode["allowed_actions"] != "selected":
        return [mode]
    return [
        {key: mode[key] for key in ("enabled", "allowed_actions", "sha_pinning_required")},
        get(root + "/workflow"),
        get(root + "/fork-pr-contributor-approval"),
        get(root + "/selected-actions"),
    ]


def observe(get, *, owner=False):
    """Keep independent checks available if any API call fails."""
    results = {}
    try:
        rows = rulesets(get)
        results["rulesets"] = fingerprint(policy(rows, False))
        results["tags"] = fingerprint(policy(rows, True))
        results["bypasses"] = fingerprint(bypass_version(rows))
        if owner or any("bypass_actors" in row for row in rows):
            results["actors"] = fingerprint(bypass_actors(rows))
    except ERRORS:
        results["bypasses"] = None
    try:
        grants = installations(get)
        if None in grants:
            visible = [grant for grant in grants if grant is not None]
            results["installations"] = None
            if visible:
                results["visible_installations"] = fingerprint(visible)
        else:
            results["installations"] = fingerprint(grants)
    except ERRORS:
        results["installations"] = None
    for category, reader in (
        ("actions", actions),
        ("environments", environments),
        ("releases", lambda read: read(REPO + "/immutable-releases")),
    ):
        try:
            results[category] = fingerprint(reader(get))
        except ERRORS:
            results[category] = None
    return results


def compare(expected, observed):
    """Report only fixed status categories and fail closed on missing values."""
    verdicts = {}
    for key in CATEGORIES:
        if not observed.get(key) or not expected.get(key):
            verdicts[key] = "unknown"
        else:
            verdicts[key] = "ok" if observed[key] == expected[key] else "drift"
    visible = observed.get("visible_installations")
    if visible and expected.get("installations") and visible != expected["installations"]:
        verdicts["installations"] = "drift"
    if not expected.get("actors"):
        verdicts["bypasses"] = "unknown"
    elif "actors" in observed and observed["actors"] != expected["actors"]:
        verdicts["bypasses"] = "drift"
    return verdicts


def main():
    """Publish status only. Owner comparisons also require access to hidden bypass actors."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--owner", action="store_true")
    parser.add_argument("--candidate", action="store_true")
    args = parser.parse_args()
    if args.candidate:
        if not args.owner or os.environ.get("GITHUB_ACTIONS") == "true":
            parser.error("Candidate generation requires a local owner review")
        candidate = observe(request, owner=True)
        if set(candidate) != set(CATEGORIES) | {"actors"} or not all(candidate.values()):
            parser.error("Missing evidence for owner review")
        print(json.dumps(candidate, indent=2, sort_keys=True))
        return
    expected = json.loads(BASELINE.read_text(encoding="utf-8"))
    observed = observe(request, owner=args.owner)
    results = compare(expected, observed)
    complete = "unknown" not in results.values() and observed.get("installations") is not None
    lines = "".join(f"{key}={status}\n" for key, status in results.items())
    lines += f"complete={str(complete).lower()}\n"
    print(lines, end="")
    if os.environ.get("GITHUB_ACTIONS") == "true":
        with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as file:
            file.write(lines)
    elif set(results.values()) != {"ok"}:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
