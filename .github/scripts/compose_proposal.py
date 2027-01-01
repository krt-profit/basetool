#!/usr/bin/env python3
"""Bind a Compose proposal to signed Dependabot commits and validated image substitutions."""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
from pathlib import Path

import dependabot_compose_followup as compose

BOT = "dependabot[bot]"
FOLLOW_UP_AUTHORS = {"basetool-maintenance[bot]", "basetool-release[bot]"}
PREFIX = "dependabot/docker_compose/"
TAG = re.compile(r"[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}")
MAX_ARTIFACT_BYTES = 8 * 1024 * 1024
PROMTOOL_TESTS = {
    "scripts/cert-expiry-metrics.test.sh",
    "scripts/cgroup-container-metrics.test.sh",
    "scripts/edge-firewall-metrics.test.sh",
}


def api(endpoint: str) -> dict:
    """Read GitHub metadata for this workflow repository."""
    return json.loads(
        subprocess.check_output(
            ["gh", "api", f"repos/{os.environ['GITHUB_REPOSITORY']}/{endpoint}"], timeout=45
        )
    )


def eligible(pr: dict, repository: str) -> bool:
    """Recognize open same-repository Dependabot Compose branches targeting main."""
    return (
        pr["state"] == "open"
        and pr["user"]["login"] == BOT
        and pr["base"]["ref"] == "main"
        and pr["base"]["repo"]["full_name"] == repository
        and (pr["head"]["repo"] or {}).get("full_name") == repository
        and pr["head"]["ref"].startswith(PREFIX)
    )


def completed(commit: dict) -> bool:
    """Recognize a verified follow-up without granting its author write authority."""
    return (commit["author"] or {}).get("login") in FOLLOW_UP_AUTHORS and commit["commit"][
        "verification"
    ]["verified"]


def discover() -> list[dict]:
    """Select Compose pull requests without resolving any individual commit."""
    items = []
    pulls = subprocess.check_output(
        [
            "gh",
            "api",
            "--paginate",
            "--slurp",
            f"repos/{os.environ['GITHUB_REPOSITORY']}/pulls?state=open&base=main&per_page=100",
        ],
        timeout=120,
    )
    for page in json.loads(pulls):
        for pr in page:
            if eligible(pr, os.environ["GITHUB_REPOSITORY"]):
                head = pr["head"]["sha"]

                items.append({"number": pr["number"], "head": head})
    return items


def verify_pr(number: int, base: str, head: str) -> str:
    """Check the PR, its current refs and all commit signatures using repository metadata."""
    pr = api(f"pulls/{number}")
    if not (
        eligible(pr, os.environ["GITHUB_REPOSITORY"])
        and pr["head"]["sha"] == head
        and api("git/ref/heads/main")["object"]["sha"] == base
    ):
        raise ValueError("the open Dependabot PR no longer matches the planned base and head")
    compose.git("fetch", "--no-tags", "origin", f"refs/pull/{number}/head")
    if compose.git("rev-parse", "FETCH_HEAD").strip() != head or compose.guard(base, head):
        raise ValueError("unexpected pull request history")
    for sha in compose.git("rev-list", f"{base}..{head}").splitlines():
        commit = api(f"commits/{sha}")
        if (commit["author"] or {}).get("login") != BOT or not commit["commit"]["verification"][
            "verified"
        ]:
            raise ValueError(f"{sha} is not a verified Dependabot commit")
    return pr["head"]["ref"]


def replacements(before: str, after: str) -> dict[str, str]:
    """Accept only image tag and digest substitutions on existing image lines."""
    changed = {}
    original = before.splitlines(keepends=True)
    updated = after.splitlines(keepends=True)
    if len(original) != len(updated):
        raise ValueError("unexpected compose line count")
    for old, new in zip(original, updated):
        if old == new:
            continue
        left = compose.IMAGE_LINE.fullmatch(old.rstrip("\n"))
        right = compose.IMAGE_LINE.fullmatch(new.rstrip("\n"))
        if (
            not left
            or not right
            or not TAG.fullmatch(right["tag"])
            or left["name"] != right["name"]
        ):
            raise ValueError("only a pinned version of an existing image is allowed")
        source = f"{left['name']}:{left['tag']}@{left['digest']}"
        target = f"{right['name']}:{right['tag']}@{right['digest']}"
        if old.replace(source, target, 1) != new or changed.setdefault(source, target) != target:
            raise ValueError("inconsistent image substitution")
    return changed


def read_pins(base: str, head: str) -> dict[str, str]:
    """Copy only validated pins into the trusted checkout and independently resolve digests."""
    merge = compose.git("merge-base", base, head).strip()
    paths = compose.git("diff", "--no-renames", "--name-only", "-z", merge, head).split("\0")[:-1]
    result = {}
    for name in paths:
        path = Path(name)
        if not compose.COMPOSE_PATH.fullmatch(name) or not path.is_file() or path.is_symlink():
            raise ValueError("unexpected Compose path")
        previous = compose.git("show", f"{merge}:{name}")
        updated = compose.git("show", f"{head}:{name}")
        if previous != path.read_text(encoding="utf-8"):
            raise ValueError("main changed the compose file, recreate the pull request")
        if not replacements(previous, updated):
            raise ValueError("empty image bump")
        if not compose.git("ls-tree", head, "--", name).startswith("100644 blob "):
            raise ValueError("unexpected Compose file mode")
        path.write_text(updated, encoding="utf-8", newline="\n")
        result[name] = updated
    if not result:
        raise ValueError("no image update found")
    compose.refresh_digests(base, head=head)
    return result


def pack(target: Path) -> None:
    """Record the generated tracked files without sending code or a Git patch to the writer."""
    if compose.git("ls-files", "--others", "--exclude-standard") or compose.git(
        "diff", "--cached", "--name-only"
    ):
        raise ValueError("the generator created or staged files")
    paths = compose.git("diff", "--name-only", "-z", "HEAD").split("\0")[:-1]
    if any(Path(path).is_symlink() for path in paths):
        raise ValueError("unexpected symbolic link")
    files = {path: Path(path).read_text(encoding="utf-8") for path in paths}
    target.write_text(json.dumps(files), encoding="utf-8")


def expected(name: str, original: str, pins: dict[str, str]) -> str:
    """Reconstruct each allowed generated update from the validated Compose pins."""
    if name == compose.TEST_IMAGES.as_posix():
        app = compose.TEST_IMAGES_COMPOSE.read_text(encoding="utf-8")
        return compose.sync_constants(original, compose.compose_pins(app))[0]
    if re.fullmatch(r"quadlet/systemd/[A-Za-z0-9_.-]+\.container", name):
        return "".join(
            substitute(line, pins) if line.startswith("Image=") else line
            for line in original.splitlines(keepends=True)
        )
    if name in PROMTOOL_TESTS or (
        name.endswith(".md") and (name.startswith(("docs/", "monitoring/")) or "/" not in name)
    ):
        tags = {old.split("@")[0]: new.split("@")[0] for old, new in pins.items()}
        if name in PROMTOOL_TESTS:
            tags = {old: new for old, new in tags.items() if old.startswith("prom/prometheus:")}
        return substitute(original, tags)
    raise ValueError("unexpected generated file")


def substitute(text: str, pins: dict[str, str]) -> str:
    """Replace complete image references without recursively replacing new versions."""
    if not pins:
        return text
    pattern = "|".join(re.escape(old) for old in pins)
    return re.sub(rf"(?:{pattern})(?![\w.-])", lambda m: pins[m[0]], text)


def validate(source: Path, head: str, proposed: dict[str, str]) -> list[str]:
    """Verify every generated byte and reject files changed on main since the proposal."""
    if source.stat().st_size > MAX_ARTIFACT_BYTES:
        raise ValueError("oversized Compose proposal")
    files = json.loads(source.read_bytes())
    pins = {}
    changes = []
    for name, previous in proposed.items():
        current = Path(name).read_text(encoding="utf-8")
        original = compose.git("show", f"HEAD:{name}")
        if files.pop(name, original) != current:
            raise ValueError("the registry or pin changed during generation")
        pins.update(replacements(original, current))
        if previous != current:
            changes.append(name)
    tracked = set(compose.git("ls-files", "-z").split("\0"))
    for name, content in files.items():
        path = Path(name)
        if name not in tracked or path.is_symlink():
            raise ValueError("unexpected output path")
        original = path.read_text(encoding="utf-8")
        if original != compose.git("show", f"{head}:{name}"):
            raise ValueError("main changed a generated file, recreate the pull request")
        if content == original or expected(name, original, pins) != content:
            raise ValueError(f"unapproved change in {name}")
        path.write_text(content, encoding="utf-8", newline="\n")
        changes.append(name)
    return changes


def output(key: str, value: str) -> None:
    """Emit a single-line step output."""
    if "\n" in value or "\r" in value:
        raise ValueError("invalid output")
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as handle:
        print(f"{key}={value}", file=handle)


def selftest() -> None:
    """Exercise branch selection, restricted substitutions and generated-file validation."""
    repo = {"full_name": "demo/project"}
    request = {
        "state": "open",
        "user": {"login": BOT},
        "base": {"ref": "main", "repo": repo},
        "head": {"ref": PREFIX + "demo", "repo": repo},
    }
    assert eligible(request, repo["full_name"])
    for actor in (*FOLLOW_UP_AUTHORS, BOT):
        for signed in (True, False):
            commit = {"author": {"login": actor}, "commit": {"verification": {"verified": signed}}}
            assert completed(commit) == (signed and actor != BOT)
    for key, value in (("state", "closed"), ("user", {"login": "other"}), ("head", {"repo": None})):
        assert not eligible({**request, key: value}, repo["full_name"])
    old = "demo:1@sha256:" + "a" * 64
    new = "demo:2@sha256:" + "b" * 64
    text = f"    image: {old}\n"
    moved = text.replace(old, new)
    pins = replacements(text, moved)
    assert pins == {old: new}
    unit = f"Image=docker.io/{old}\nOther={old}\n"
    assert expected("quadlet/systemd/demo.container", unit, pins) == unit.replace(old, new, 1)
    assert expected("monitoring/README.md", "demo:1 demo:12", pins) == "demo:2 demo:12"
    image = "prom/prometheus"
    prom = {f"{image}:v1@sha256:a": f"{image}:v2@sha256:b", **pins}
    for path in PROMTOOL_TESTS:
        assert expected(path, f"{image}:v1 demo:1", prom) == f"{image}:v2 demo:1"
    for other in (
        moved.replace("demo:", "another:"),
        moved.replace("demo:2", "demo:invalid/tag"),
        moved + "extra\n",
        moved.rstrip() + " # changed\n",
        moved.replace("image:", "command:"),
    ):
        try:
            replacements(text, other)
        except ValueError:
            continue
        raise AssertionError("invalid Compose change accepted")
    try:
        expected(".github/workflows/example.yml", text, pins)
    except ValueError:
        return
    raise AssertionError("unexpected generated path accepted")


def main(command: str) -> None:
    """Dispatch the appropriate half of the two-runner handoff."""
    if command == "--selftest":
        selftest()
    elif command == "discover":
        output("proposals", json.dumps(discover(), separators=(",", ":")))
    elif command == "pack":
        pack(Path(os.environ["RUNNER_TEMP"]) / "compose.json")
    elif command in {"prepare", "validate"}:
        head = os.environ["EXPECTED_HEAD"]
        if command == "prepare":
            pending = not completed(api(f"commits/{head}"))
            output("pending", "true" if pending else "false")
            if not pending:
                return
        base = os.environ["GITHUB_SHA"]
        ref = verify_pr(int(os.environ["PR_NUMBER"]), base, head)
        proposed = read_pins(base, head)
        if command == "validate":
            root = Path(os.environ["RUNNER_TEMP"])
            paths = validate(root / "proposal/compose.json", head, proposed)
            (root / "paths").write_text("".join(f"{p}\n" for p in paths), encoding="utf-8")
            output("changed", "true" if paths else "false")
            output("branch", ref)
    else:
        raise SystemExit("unknown command")


if __name__ == "__main__":
    main(sys.argv[1])
