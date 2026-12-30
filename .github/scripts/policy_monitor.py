"""Compare repository protections with reviewed fingerprints without logging raw metadata."""

import argparse
import datetime
import hashlib
import json
import os
import subprocess
import sys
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
# Freeze the approved grant set independently of future baseline edits.
APPROVED_INSTALLATIONS = "d958e0acbddb846959f8f9c959a4fa4eb3706d9755dc79419f1da7e03a05963f"
EXCEPTION_START = datetime.datetime(2026, 12, 30, 18, tzinfo=datetime.timezone.utc)
EXCEPTION_END = EXCEPTION_START + datetime.timedelta(days=30)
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
    if type(data["total_count"]) is not int or len(data[key]) != data["total_count"]:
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


def installation_grant(row):
    """Validate the fields that contribute to one installation fingerprint."""
    identifier = row["id"]
    selection = row["repository_selection"]
    suspended = row["suspended_at"]
    permissions = row["permissions"]
    if type(identifier) is not int or identifier <= 0 or selection not in ("all", "selected"):
        raise ValueError("Invalid installation identity or scope")
    if suspended is not None:
        if not isinstance(suspended, str):
            raise TypeError("Invalid suspension time")
        timestamp = datetime.datetime.fromisoformat(suspended.replace("Z", "+00:00"))
        if timestamp.tzinfo is None:
            raise ValueError("Missing suspension time zone")
    if not isinstance(permissions, dict) or any(
        not key.strip() or level not in ("read", "write", "admin", "none")
        for key, level in permissions.items()
    ):
        raise ValueError("Invalid installation permissions")
    return [identifier, selection, suspended is None, permissions]


def installations(get):
    """Require one distinct installation per readable row."""
    rows = collection(get, "orgs/krt-profit/installations", "installations")
    if not isinstance(rows, list):
        raise TypeError("Invalid installation inventory")
    grants = [installation_grant(row) if row is not None else None for row in rows]
    ids = [grant[0] for grant in grants if grant is not None]
    if len(set(ids)) != len(ids):
        raise ValueError("Duplicate installation")
    return grants


def approved_gap(expected, visible, missing, now):
    """Match the owner's fixed approval independently of future inventory changes."""
    return (
        EXCEPTION_START <= now < EXCEPTION_END
        and missing == 1
        and expected == visible == APPROVED_INSTALLATIONS
    )


def check_installations(expected):
    """Compare privately supplied administration IDs with visible grants and API coverage."""
    try:
        values = sys.stdin.read().split()
        if not values or any(not item.isascii() or not item.isdecimal() for item in values):
            raise ValueError("Missing or invalid IDs")
        ids = {int(item) for item in values}
        if 0 in ids or len(ids) != len(values):
            raise ValueError("Invalid or repeated IDs")
        grants = installations(request)
    except ERRORS:
        raise SystemExit("Installation comparison unavailable") from None
    visible = [grant for grant in grants if grant is not None]
    same = ids == {grant[0] for grant in visible}
    missing = len(grants) - len(visible)
    complete = missing == 0
    digest = fingerprint(visible) if visible else None
    policy = "unknown"
    if digest and expected:
        policy = "match" if digest == expected else "different"
    print(f"admin_inventory={'match' if same else 'different'}")
    print(f"visible_grants={policy}")
    print(f"api_complete={str(complete).lower()}")
    if same and approved_gap(
        expected, digest, missing, datetime.datetime.now(datetime.timezone.utc)
    ):
        print(f"exception_until={EXCEPTION_END.isoformat()}")
    if not same or policy != "match" or not complete:
        raise SystemExit(1)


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
            results["missing_installations"] = grants.count(None)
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


def installation_exception(expected, observed, verdicts, now):
    """Allow only the reviewed coverage gap during the fixed REQ-OPS-086 window."""
    return (
        approved_gap(
            expected.get("installations"),
            observed.get("visible_installations"),
            observed.get("missing_installations"),
            now,
        )
        and verdicts["installations"] == "unknown"
        and all(verdicts[key] == "ok" for key in CATEGORIES if key != "installations")
    )


class PolicyParser(argparse.ArgumentParser):
    """Keep accidental installation IDs out of command-line errors."""

    def error(self, message):
        self.exit(2, "Invalid policy monitor arguments. See --help.\n")


def main():
    """Publish status only. Owner comparisons also require access to hidden bypass actors."""
    parser = PolicyParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--owner", action="store_true")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--candidate", action="store_true")
    mode.add_argument("--check-installations", action="store_true")
    args = parser.parse_args()
    if (args.candidate or args.check_installations) and (
        not args.owner or os.environ.get("GITHUB_ACTIONS") == "true"
    ):
        parser.exit(2, "This mode requires a local owner review\n")
    if args.candidate:
        candidate = observe(request, owner=True)
        if set(candidate) != set(CATEGORIES) | {"actors"} or not all(candidate.values()):
            parser.exit(2, "Missing evidence for owner review\n")
        print(json.dumps(candidate, indent=2, sort_keys=True))
        return
    expected = json.loads(BASELINE.read_text(encoding="utf-8"))
    if args.check_installations:
        return check_installations(expected.get("installations"))
    observed = observe(request, owner=args.owner)
    results = compare(expected, observed)
    complete = "unknown" not in results.values() and observed.get("installations") is not None
    lines = "".join(f"{key}={status}\n" for key, status in results.items())
    lines += f"complete={str(complete).lower()}\n"
    print(lines, end="")
    if os.environ.get("GITHUB_ACTIONS") == "true":
        with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as file:
            file.write(lines)
            if installation_exception(
                expected, observed, results, datetime.datetime.now(datetime.timezone.utc)
            ):
                file.write(f"exception_until={EXCEPTION_END.isoformat()}\n")
    elif set(results.values()) != {"ok"}:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
