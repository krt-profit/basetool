"""Drive refresh, evidence generation and review of signed runtime bases."""

from __future__ import annotations

import argparse
import json
import os
import subprocess
import time
from pathlib import Path

from base_evidence import collect, fixed_findings, packages, publish_index, scan
from base_policy import (
    ARCHES,
    DAY,
    LOCK,
    MAX_AGE,
    RECIPES,
    RENEW,
    REVISION,
    RUN,
    binding,
    check_lock,
    check_record,
    check_transition,
    recipe_inputs,
    repository,
    select,
    verify,
)


def refresh_reason(current: dict | None, now: int, manual: bool, folder: Path) -> str:
    """Return one bounded reason after checking the exact approved platform digests."""
    if manual:
        return "manual"
    if current is None:
        return "bootstrap"
    check_record(current, now)
    if current["inputs"] != recipe_inputs():
        return "upstream"
    if now - current["issued"] >= RENEW:
        print("::warning::Runtime bases need weekly renewal")
        return "renewal"
    verify(current)
    findings = 0
    for name, image in current["images"].items():
        for arch, evidence in image["platforms"].items():
            ref = f"{repository(name)}@{evidence['digest']}"
            report = scan(ref, arch, folder / f"{name}-{arch}.json")
            packages(report)
            findings += fixed_findings(report)
    return "fix" if findings else "current"


def awaiting_review(lock: dict, now: int, folder: Path) -> bool:
    """Deduplicate only an open same-repository proposal whose signed bases are still suitable."""
    repo = os.environ["GITHUB_REPOSITORY"]
    pages = json.loads(
        subprocess.check_output(
            [
                "gh",
                "api",
                "--paginate",
                "--slurp",
                f"repos/{repo}/pulls?state=open&base=main&per_page=100",
            ]
        )
    )
    for page in pages:
        for pr in page:
            head = pr["head"]
            if (
                pr["user"]["login"] != "basetool-maintenance[bot]"
                or (head["repo"] or {}).get("full_name") != repo
                or not head["ref"].startswith("chore/base-images-")
            ):
                continue
            if not REVISION.fullmatch(head["sha"]):
                raise ValueError("invalid proposal head")
            pending = json.loads(
                subprocess.check_output(
                    [
                        "gh",
                        "api",
                        "-H",
                        "Accept: application/vnd.github.raw+json",
                        f"repos/{repo}/contents/{LOCK.as_posix()}?ref={head['sha']}",
                    ]
                )
            )
            if pending["previous"] != lock["current"]:
                continue
            return refresh_reason(pending["current"], now, False, folder) == "current"
    return False


def build_record(run: str, issued: int, folder: Path) -> dict:
    """Build and sign only fully validated native manifests and indexes."""
    if not 0 <= int(time.time()) - issued < DAY:
        raise ValueError("the refresh plan has expired")
    record = {
        "revision": os.environ["GITHUB_SHA"],
        "issued": issued,
        "run": run,
        "inputs": recipe_inputs(),
        "images": {name: publish_index(name, run, folder) for name in RECIPES},
    }
    check_record(record, int(time.time()))
    for name, image in record["images"].items():
        for subject in [image, *image["platforms"].values()]:
            subprocess.run(
                [
                    "cosign",
                    "sign",
                    "--yes",
                    "-a",
                    binding(record),
                    f"{repository(name)}@{subject['digest']}",
                ],
                check=True,
            )
    verify(record, platforms=True)
    return record


def check_checkout(lock: dict, now: int, publication: bool, base: str) -> None:
    """Compare against the actual parent of a PR or merge group when available."""
    if base:
        if not REVISION.fullmatch(base):
            raise ValueError("invalid review base")
        subprocess.run(["git", "cat-file", "-e", f"{base}^{{commit}}"], check=True)
        if subprocess.check_output(["git", "ls-tree", "--name-only", base, "--", str(LOCK)]):
            old = json.loads(subprocess.check_output(["git", "show", f"{base}:{LOCK.as_posix()}"]))
        else:
            old = {"current": None, "previous": None}
        check_transition(old, lock)
    check_lock(lock, now, publication=publication)


def propose(lock: dict, candidate: dict, run: str, now: int) -> None:
    """Generate an exact file allowlist from this run's public, independently verified output."""
    check_record(candidate, now)
    if candidate["run"] != run or candidate["revision"] != os.environ["GITHUB_SHA"]:
        raise ValueError("base pair belongs to another run or revision")
    if candidate["inputs"] != recipe_inputs() or now - candidate["issued"] >= RENEW:
        raise ValueError("stale or mismatched base proposal")
    verify(candidate, platforms=True)
    select(lock, candidate)


def rollback(lock: dict, now: int) -> None:
    """Verify the previous approved pair before preparing a local review branch."""
    previous = lock["previous"]
    if previous is None:
        raise ValueError("no previously approved base pair")
    check_record(previous, now)
    verify(previous, platforms=True)
    select(lock, previous)


def main() -> None:
    """Run one stage in the workflow checkout."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "stage", choices=("verify", "publication", "rollback", "plan", "collect", "sign", "propose")
    )
    parser.add_argument("--base", default="")
    parser.add_argument("--name", choices=RECIPES)
    parser.add_argument("--arch", choices=ARCHES)
    args = parser.parse_args()
    lock = json.loads(LOCK.read_bytes())
    now = int(time.time())
    if args.stage == "rollback":
        rollback(lock, now)
        return
    if args.stage in ("verify", "publication"):
        publication = args.stage == "publication"
        check_checkout(lock, now, publication, args.base)
        if publication and "GITHUB_OUTPUT" in os.environ:
            current = lock["current"]
            deadline = current["issued"] + MAX_AGE if current else "bootstrap"
            with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
                print(f"base_deadline={deadline}", file=output)
        return
    folder = Path(os.environ["RUNNER_TEMP"])
    if args.stage == "plan":
        manual = os.environ["GITHUB_EVENT_NAME"] == "workflow_dispatch"
        reason = refresh_reason(lock["current"], now, manual, folder)
        if reason not in ("manual", "current") and awaiting_review(lock, now, folder):
            print("::warning::A fresh signed base pair awaits owner review")
            reason = "pending"
        with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
            print(f"reason={reason}", file=output)
            print(f"issued={now}", file=output)
        with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as summary:
            print(f"Runtime base check — {reason}", file=summary)
    elif args.stage == "collect":
        if not args.name or not args.arch:
            parser.error("collect requires both name and arch")
        collect(args.name, args.arch, folder / "evidence")
    else:
        run = os.environ["BASE_RUN"]
        if not RUN.fullmatch(run):
            raise ValueError("invalid refresh run")
        candidate = folder / "candidate.json"
        if args.stage == "sign":
            record = build_record(run, int(os.environ["BASE_ISSUED"]), folder / "platforms")
            candidate.write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
        else:
            propose(lock, json.loads((folder / "inputs" / candidate.name).read_bytes()), run, now)


if __name__ == "__main__":
    main()
