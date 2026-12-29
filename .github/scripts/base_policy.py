"""Validate and select the signed runtime bases for REQ-OPS-085."""

from __future__ import annotations

import hashlib
import json
import re
import subprocess
from pathlib import Path

LOCK = Path("docker/base-images.json")
RECIPES = {
    "app": Path("docker/app/Dockerfile"),
    "keycloak": Path("docker/keycloak-server/Dockerfile"),
}
ARCHES = ("amd64", "arm64")
DIGEST = re.compile(r"sha256:[0-9a-f]{64}")
REVISION = re.compile(r"[0-9a-f]{40}")
RUN = re.compile(r"[1-9][0-9]*-[1-9][0-9]*")
SIGNER = "https://github.com/krt-profit/basetool/.github/workflows/base-images.yml@refs/heads/main"
DAY = 86400
RENEW = 7 * DAY
MAX_AGE = 14 * DAY


def checksum(data: bytes) -> str:
    """Return a content digest in registry notation."""
    return "sha256:" + hashlib.sha256(data).hexdigest()


def binding(record: dict) -> str:
    """Cover both indexes and the complete platform evidence in a single annotation."""
    return "runtime-bases=" + checksum(
        json.dumps(record, sort_keys=True, separators=(",", ":")).encode()
    )


def repository(name: str) -> str:
    """Restrict base reads and writes to the two approved public packages."""
    if name not in RECIPES:
        raise ValueError("unapproved base")
    return "ghcr.io/krt-profit/basetool-base-" + name


def pin(name: str, record: dict | None) -> str:
    """Render the literal FROM line consumed by every runtime build."""
    image = "runtime-base"
    if record:
        image = f"{repository(name)}:build-{record['run']}@{record['images'][name]['digest']}"
    return f"FROM {image} AS {'runtime' if name == 'app' else 'keycloak'}"


def check_fields(value: dict, expected) -> None:
    """Reject missing and unrecognized fields before using a downloaded record."""
    if not isinstance(value, dict) or set(value) != set(expected):
        raise ValueError("incomplete or unexpected base evidence")


def check_record(record: dict, now: int) -> None:
    """Require the exact two images, architectures, checksums and workflow coordinates."""
    check_fields(record, ("revision", "run", "issued", "inputs", "images"))
    if not REVISION.fullmatch(record["revision"]) or not RUN.fullmatch(record["run"]):
        raise ValueError("invalid base build identity")
    if (
        not isinstance(record["issued"], int)
        or isinstance(record["issued"], bool)
        or not 0 < record["issued"] <= now
    ):
        raise ValueError("invalid base issue time")
    if not DIGEST.fullmatch(record["inputs"]):
        raise ValueError("invalid input digest")
    check_fields(record["images"], RECIPES)
    seen = set()
    for image in record["images"].values():
        check_fields(image, ("digest", "platforms"))
        if not DIGEST.fullmatch(image["digest"]):
            raise ValueError("invalid base index digest")
        seen.add(image["digest"])
        check_fields(image["platforms"], ARCHES)
        for platform in image["platforms"].values():
            check_fields(platform, ("digest", "inventory", "scan", "sbom"))
            if not all(DIGEST.fullmatch(value) for value in platform.values()):
                raise ValueError("invalid platform evidence digest")
            seen.add(platform["digest"])
    if len(seen) != len(RECIPES) * (1 + len(ARCHES)):
        raise ValueError("duplicate image or platform digest")


def verify(record: dict, *, platforms: bool = False) -> None:
    """Verify immutable indexes and, when signing, their individual platform images."""
    for name, image in record["images"].items():
        subjects = [image]
        if platforms:
            subjects.extend(image["platforms"].values())
        for subject in subjects:
            subprocess.run(
                [
                    "cosign",
                    "verify",
                    "--certificate-identity",
                    SIGNER,
                    "--certificate-oidc-issuer",
                    "https://token.actions.githubusercontent.com",
                    "-a",
                    binding(record),
                    f"{repository(name)}@{subject['digest']}",
                ],
                stdout=subprocess.DEVNULL,
                check=True,
            )


def recipe_inputs() -> str:
    """Hash just the upstream package recipes, independent of the selected output pins."""
    stages = []
    for name, path in RECIPES.items():
        start = "runtime-base" if name == "app" else "micro"
        target = "runtime" if name == "app" else "keycloak"
        text = path.read_text(encoding="utf-8")
        first = re.search(rf"^FROM \S+ AS {start}$", text, re.MULTILINE)
        last = re.search(rf"^FROM \S+ AS {target}$", text, re.MULTILINE)
        if not first or not last or first.start() >= last.start():
            raise ValueError("missing base recipe")
        stages.append(text[first.start() : last.start()])
    return checksum("\n".join(stages).encode())


def check_lock(lock: dict, now: int, *, publication: bool = False) -> None:
    """Validate a checkout while reserving the age veto for publication."""
    check_fields(lock, ("current", "previous"))
    current = lock["current"]
    if current is None:
        if lock["previous"] is not None:
            raise ValueError("missing current base pair")
        print("::warning::Runtime bases await the first reviewed pin PR")
    else:
        check_record(current, now)
        if lock["previous"] is not None:
            check_record(lock["previous"], now)
        age = now - current["issued"]
        print(f"Approved runtime base age in days = {age // DAY}")
        if age >= RENEW:
            print("::warning::Runtime bases need renewal")
        if publication and age > MAX_AGE:
            raise ValueError("stale runtime bases cannot be published")
    for name, path in RECIPES.items():
        text = path.read_text(encoding="utf-8")
        if text.splitlines().count(pin(name, current)) != 1:
            raise ValueError(f"{name} must consume the approved base")
        if current and re.search(r"(?im)^(?:FROM\s+|COPY\s+--from=)runtime-base\b", text):
            raise ValueError("the local refresh target is not an approved runtime")
        runtime = text.partition(pin(name, current))[2]
        if re.search(r"\b(?:apk|dnf|microdnf|yum)\s+(?:add|update|upgrade|install)\b", runtime):
            raise ValueError("package changes belong in runtime-base")
    if current is not None:
        verify(current)


def check_transition(old: dict, lock: dict) -> None:
    """Keep the former approved pair, including when rolling back."""
    if old == lock:
        return
    if not lock["current"] or lock["previous"] != old["current"]:
        raise ValueError("expected a signed replacement and the previous pair")
    if lock["current"] == old["previous"]:
        return
    if lock["current"]["inputs"] != recipe_inputs():
        raise ValueError("the new runtime bases do not match the reviewed recipes")
    if old["current"] and lock["current"]["issued"] <= old["current"]["issued"]:
        raise ValueError("only the prior verified pair may supersede a newer approval")


def select(lock: dict, candidate: dict) -> None:
    """Change only the consumer FROM lines and their two-generation lock."""
    for name, path in RECIPES.items():
        text = path.read_text(encoding="utf-8")
        old = pin(name, lock["current"])
        if text.splitlines().count(old) != 1:
            raise ValueError(f"unexpected consumer in {path}")
        path.write_text(text.replace(old + "\n", pin(name, candidate) + "\n"), encoding="utf-8")
    new = {"current": candidate, "previous": lock["current"]}
    LOCK.write_text(json.dumps(new, indent=2) + "\n", encoding="utf-8")
