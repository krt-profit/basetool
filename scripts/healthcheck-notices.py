#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2027 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Generate or check the native probe's licence inventory from a frozen Cargo resolution."""

import argparse
import json
import re
import subprocess
from pathlib import Path

TARGETS = ("x86_64-unknown-linux-musl", "aarch64-unknown-linux-musl")
LICENCES = {
    "Apache-2.0": "Apache License 2.0",
    "BSD-2-Clause": 'BSD 2-Clause "Simplified" License',
    "BSD-3-Clause": 'BSD 3-Clause "New" or "Revised" License',
    "CC0-1.0": "Creative Commons Zero v1.0 Universal",
    "ISC": "ISC License",
    "MIT": "MIT License",
    "MIT-0": "MIT No Attribution",
}
ALTERNATIVES = {
    "Unlicense": "The Unlicense",
    "Apache-2.0 WITH LLVM-exception": "Apache License 2.0 with LLVM Exception",
}
NOTICE = re.compile(
    r"(?:unlicen[cs]e|licen[cs]e|notice|copyright|copying)(?:[._-].*)?", re.IGNORECASE
)


def licences(expression: str) -> list[dict]:
    """Require an approved choice for every conjunct in the supported SPDX expressions."""
    identifiers = set()
    for clause in expression.split(" AND "):
        if clause.startswith("(") and clause.endswith(")"):
            clause = clause[1:-1]
        choices = set(re.split(r" OR |\s*/\s*", clause))
        if not choices.intersection(LICENCES) or choices - LICENCES.keys() - ALTERNATIVES.keys():
            raise ValueError(f"Unreviewed Rust licence expression: {expression}")
        identifiers.update(choices)
    names = LICENCES | ALTERNATIVES
    return [
        {
            "spdxId": identifier,
            "name": names[identifier],
            "url": f"https://spdx.org/licenses/{identifier.split()[-1]}.html",
        }
        for identifier in sorted(identifiers)
    ]


def libraries(target: str):
    """Walk normal dependencies only, excluding host-only procedural macros."""
    result = subprocess.run(
        ["cargo", "metadata", "--frozen", "--format-version", "1", "--filter-platform", target],
        stdout=subprocess.PIPE,
        check=True,
    )
    metadata = json.loads(result.stdout)
    packages = {package["id"]: package for package in metadata["packages"]}
    graph = metadata["resolve"]
    nodes = {node["id"]: node for node in graph["nodes"]}
    pending = [graph["root"]]
    visited = set()
    while pending:
        key = pending.pop()
        if key in visited:
            continue
        visited.add(key)
        package = packages[key]
        if any("proc-macro" in item["kind"] for item in package["targets"]):
            continue
        if key != graph["root"]:
            if package["source"] != "registry+https://github.com/rust-lang/crates.io-index":
                raise ValueError(f"Unreviewed source for {key}")
            yield package
        for dependency in nodes[key]["deps"]:
            if any(edge["kind"] is None for edge in dependency["dep_kinds"]):
                pending.append(dependency["pkg"])


def notices(package: dict) -> list[str]:
    """Preserve the upstream copyright and redistribution notices."""
    root = Path(package["manifest_path"]).parent
    paths = sorted(
        path for path in root.rglob("*") if path.is_file() and NOTICE.fullmatch(path.name)
    )
    if not paths and (package["name"], package["version"]) == ("yasna", "0.5.2"):
        header = (root / "src/lib.rs").read_text(encoding="utf-8").split("\n\n", 1)[0]
        if header.startswith("// Copyright") and "Apache License" in header:
            return [header]
    if not paths:
        raise ValueError(f"Missing licence text for {package['id']}")
    return [path.read_text(encoding="utf-8") for path in paths]


def inventory() -> tuple[dict, list[str]]:
    """List the union of the two published targets, once per package and version."""
    packages = {p["id"]: p for target in TARGETS for p in libraries(target)}
    if not packages:
        raise ValueError("Empty native runtime dependency graph")
    rows = []
    texts = []
    for key in sorted(packages):
        package = packages[key]
        name, version = package["name"], package["version"]
        rows.append(
            {
                "name": f"cargo/{name}",
                "version": version,
                "url": f"https://crates.io/crates/{name}/{version}",
                "modules": ["backend", "frontend", "ingest"],
                "licenses": licences(package["license"]),
            }
        )
        texts.extend([f"{name} {version} ({package['license']})", *notices(package)])
    return {"components": rows}, texts


def main() -> None:
    """Write JSON to stdout or validate a reviewed inventory and emit the notices."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", type=Path)
    args = parser.parse_args()
    report, texts = inventory()
    if args.check is None:
        print(json.dumps(report, indent=2))
    elif json.loads(args.check.read_bytes()) != report:
        raise SystemExit("Regenerate healthcheck/oss-components.json with healthcheck-notices.py")
    else:
        print("\n\n".join(texts))


if __name__ == "__main__":
    main()
