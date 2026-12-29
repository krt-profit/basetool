"""Detect newly referenced download origins and changes to previously pinned bytes."""

from __future__ import annotations

import json
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import PurePosixPath
from urllib.parse import urlsplit

PATHS = (
    ".github",
    "ansible",
    "build-logic",
    "docker",
    "gradle",
    "scripts",
    "frontend/package-lock.json",
    "settings.gradle.kts",
    "build.gradle.kts",
)
MAX_COMMITS = 100
TOOL_PIN = re.compile(
    r"^\s+([A-Z][A-Z_0-9]+)_(VERSION|SHA256|SHA512|INTEGRITY):\s+(\S+)", re.MULTILINE
)
URL = re.compile(r"https?://[A-Za-z0-9][A-Za-z0-9.-]*(?::[0-9]+)?(?:/[^\s'\"<>]*)?")
GITHUB = {"github.com", "raw.githubusercontent.com", "api.github.com"}


def git(*args):
    """Read the selected protected history without checking out historical code."""
    return subprocess.check_output(["git", *args], stderr=subprocess.DEVNULL, timeout=30).decode(
        "utf-8"
    )


def origins(source):
    """Compare hosts and distinguish publishers sharing a download service."""
    result = set()
    for url in URL.findall(source.replace(r"\:", ":")):
        parsed = urlsplit(url)
        path = parsed.path.strip("/").removeprefix("repos/").split("/")
        publisher = "/".join(path[:2]) if parsed.hostname in GITHUB else ""
        result.add((parsed.scheme, parsed.netloc.lower(), publisher))
    return result


def pins(path, source):
    """Key each digest set by artifact, platform and version rather than line number."""
    result = {}
    if not source:
        return result
    if path == "gradle/verification-metadata.xml":
        for component in ET.fromstring(source).iterfind(".//{*}component"):
            owner = tuple(component.attrib[field] for field in ("group", "name", "version"))
            for artifact in component.iterfind("{*}artifact"):
                key = (*owner, artifact.attrib["name"])
                result[key] = sorted(
                    item.attrib["value"] for item in artifact.iterfind("{*}sha256")
                )
    elif path.endswith("/package-lock.json"):
        for package, entry in json.loads(source)["packages"].items():
            if "version" in entry:
                result[package, entry["version"]] = entry.get("integrity")
    elif path == "ansible/collections.lock.json":
        lock = json.loads(source)
        result["wheel", lock["wheel"]["version"]] = lock["wheel"]["sha256"]
        for name, entry in lock["collections"].items():
            result[name, entry["version"]] = entry["manifest_sha256"]
    elif path == "gradle/wrapper/gradle-wrapper.properties":
        properties = dict(line.split("=", 1) for line in source.splitlines() if "=" in line)
        result[PurePosixPath(properties["distributionUrl"]).name] = properties[
            "distributionSha256Sum"
        ]
    elif path.startswith(".github/requirements/") and path.endswith(".txt"):
        for line in source.replace("\\\n", " ").splitlines():
            if match := re.match(r"^([\w.-]+)==([^\s;]+)", line):
                result[match.groups()] = sorted(re.findall(r"--hash=sha256:([a-f0-9]+)", line))
    elif path.startswith((".github/workflows/", ".github/actions/")):
        values = {(tool, field): value for tool, field, value in TOOL_PIN.findall(source)}
        for (tool, field), value in values.items():
            if field == "VERSION":
                result[tool, value] = {
                    (target, kind): digest
                    for (target, kind), digest in values.items()
                    if kind != "VERSION" and (target == tool or target.startswith(tool + "_"))
                }
    return result


def changes(path, before, after):
    """Do not treat a new version as a checksum-only update."""
    old, new = pins(path, before), pins(path, after)
    return bool(origins(after) - origins(before)), any(
        old[k] != new[k] for k in old.keys() & new.keys()
    )


def observe(read=git, clock=time.time):
    """Inspect every first-parent transition in the last day, including reverted changes."""
    cutoff = clock() - 24 * 3600
    history = []
    rows = read("log", "--first-parent", "--format=%H %ct", f"-n{MAX_COMMITS + 1}", "HEAD")
    for line in rows.splitlines():
        sha, committed = line.split()
        if int(committed) < cutoff:
            break
        history.append(sha)
    else:
        raise ValueError("Incomplete history")
    alerts = {"origins": False, "checksums": False}
    for sha in history:
        items = read(
            "diff", "--no-renames", "--name-status", "-z", sha + "^1", sha, "--", *PATHS
        ).strip("\0")
        if not items:
            continue
        fields = items.split("\0")
        for status, path in zip(fields[::2], fields[1::2], strict=True):
            name = PurePosixPath(path).name
            if (
                name.startswith(("test_", "test-"))
                or ".test." in name
                or "tests" in PurePosixPath(path).parts
            ):
                continue
            if status == "D" or not path.endswith(
                (
                    ".py",
                    ".sh",
                    ".gradle.kts",
                    ".kt",
                    ".yml",
                    ".yaml",
                    ".properties",
                    "Dockerfile",
                    ".lock.json",
                    "package-lock.json",
                    "verification-metadata.xml",
                    ".txt",
                )
            ):
                continue
            before = "" if status == "A" else read("show", f"{sha}^1:{path}")
            after = read("show", f"{sha}:{path}")
            origin, mismatch = changes(path, before, after)
            alerts["origins"] |= origin
            alerts["checksums"] |= mismatch
    return alerts
