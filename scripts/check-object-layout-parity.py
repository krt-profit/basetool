#!/usr/bin/env python3
"""Assert that the image's startup cache and every runtime JVM agree on the object layout.

The ``layout=`` of the AOT-cache training run in ``docker/app/Dockerfile`` and every
``JAVA_TOOL_OPTIONS`` in the compose files and ``quadlet/env.d`` templates must set
``UseCompactObjectHeaders`` with the same sign; a mismatched JVM silently starts without the cache
(REQ-OPS-030, ADR-0180).

Usage:
    check-object-layout-parity.py            # check the tree
    check-object-layout-parity.py --selftest
Exit: 0 = consistent; 1 = a mismatch, a missing flag, or an unreadable Dockerfile.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
DOCKERFILE = REPO / "docker" / "app" / "Dockerfile"
FLAG = re.compile(r"-XX:([+-])UseCompactObjectHeaders")
LAYOUT = re.compile(r'layout="(-XX:[+-]UseCompactObjectHeaders)"')
TOOL_OPTIONS = re.compile(r"^\s*JAVA_TOOL_OPTIONS\s*[:=]\s*(.*)$", re.MULTILINE)
ANCHOR = re.compile(r"^&([\w.-]+)\s+(.*)$")
ALIAS = re.compile(r"^\*([\w.-]+)\s*$")


def image_layout(dockerfile: str) -> str | None:
    """Return the sign (``+``/``-``) the training run's ``layout=`` assignment sets.

    :param dockerfile: the text of ``docker/app/Dockerfile``.
    :return: ``"+"`` or ``"-"``, or ``None`` when no single ``layout=`` assignment is found.
    """
    found = LAYOUT.findall(dockerfile)
    if len(set(found)) != 1:
        return None
    return FLAG.search(found[0]).group(1)


def runtime_lines(files: dict[str, str]) -> list[tuple[str, str]]:
    """Collect every ``JAVA_TOOL_OPTIONS`` assignment, as ``(file, value)``.

    A YAML anchor (``&name value``) is stripped from its value, and an alias (``*name``) of an
    earlier anchor in the same file reads that anchor's value; an alias of an unknown anchor stays
    as written and is reported for its missing flag.

    :param files: file name mapped to its text.
    :return: the assignments in file order.
    """
    lines = []
    for name, text in files.items():
        anchors: dict[str, str] = {}
        for m in TOOL_OPTIONS.finditer(text):
            value = m.group(1)
            anchor = ANCHOR.match(value)
            if anchor:
                anchors[anchor.group(1)] = value = anchor.group(2)
            alias = ALIAS.match(value)
            if alias:
                value = anchors.get(alias.group(1), value)
            lines.append((name, value))
    return lines


def mismatches(sign: str | None, lines: list[tuple[str, str]], expected_count: int) -> list[str]:
    """Compare the image's layout with each runtime assignment.

    :param sign: the image's sign from :func:`image_layout`.
    :param lines: the runtime assignments from :func:`runtime_lines`.
    :param expected_count: how many assignments must exist at least (one per JVM service and file).
    :return: human-readable problems; empty when consistent.
    """
    if sign is None:
        return [
            'docker/app/Dockerfile: no single layout="-XX:(+|-)UseCompactObjectHeaders" in the training run'
        ]
    problems = []
    if len(lines) < expected_count:
        problems.append(
            f"only {len(lines)} JAVA_TOOL_OPTIONS assignment(s) found, expected at least {expected_count}"
        )
    for name, value in lines:
        flags = FLAG.findall(value)
        if not flags:
            problems.append(
                f"{name}: JAVA_TOOL_OPTIONS does not set UseCompactObjectHeaders: {value.strip()[:90]}"
            )
        elif flags[-1] != sign:
            problems.append(
                f"{name}: JAVA_TOOL_OPTIONS sets {flags[-1]}UseCompactObjectHeaders, the image cache is trained with {sign}"
            )
    return problems


def selftest() -> int:
    """Check that each mismatch shape is reported and the real tree is readable.

    :return: 0 when every case holds, 1 otherwise.
    """
    failures = 0

    def expect(name: str, cond: bool) -> None:
        nonlocal failures
        print(f"  [{'ok ' if cond else 'FAIL'}] {name}")
        failures += not cond

    df = 'RUN set -eu; \\\n    layout="-XX:+UseCompactObjectHeaders"; \\\n'
    expect("the Dockerfile's layout is read", image_layout(df) == "+")
    expect("a missing layout is reported", image_layout("RUN true") is None)
    ok = runtime_lines(
        {"compose": "    JAVA_TOOL_OPTIONS: -XX:+UseG1GC -XX:+UseCompactObjectHeaders ${X:-}\n"}
    )
    expect("a matching runtime line passes", mismatches("+", ok, 1) == [])
    off = runtime_lines(
        {"compose": "    JAVA_TOOL_OPTIONS: -XX:+UseG1GC -XX:-UseCompactObjectHeaders\n"}
    )
    expect("a flipped runtime line is reported", len(mismatches("+", off, 1)) == 1)
    none = runtime_lines({"env.d": "JAVA_TOOL_OPTIONS=-XX:+UseG1GC -XX:MaxRAMPercentage=50.0\n"})
    expect("a runtime line without the flag is reported", len(mismatches("+", none, 1)) == 1)
    last = runtime_lines(
        {
            "compose": "  JAVA_TOOL_OPTIONS: -XX:-UseCompactObjectHeaders -XX:+UseCompactObjectHeaders\n"
        }
    )
    expect("the last setting wins, as in the JVM", mismatches("+", last, 1) == [])
    aliased = runtime_lines(
        {
            "compose": "  JAVA_TOOL_OPTIONS: &opts -XX:+UseG1GC -XX:+UseCompactObjectHeaders\n"
            "  JAVA_TOOL_OPTIONS: *opts\n"
        }
    )
    expect("an alias reads its anchor's options", mismatches("+", aliased, 2) == [])
    dangling = runtime_lines({"compose": "  JAVA_TOOL_OPTIONS: *missing\n"})
    expect("an alias of an unknown anchor is reported", len(mismatches("+", dangling, 1)) == 1)
    expect("too few assignments are reported", len(mismatches("+", ok, 3)) == 1)
    real = collect()
    expect(
        "the real Dockerfile yields a layout",
        image_layout(DOCKERFILE.read_text(encoding="utf-8")) is not None,
    )
    expect(
        "the real tree yields at least six JAVA_TOOL_OPTIONS lines", len(runtime_lines(real)) >= 6
    )
    print("selftest: FAILED" if failures else "selftest: passed")
    return 1 if failures else 0


def collect() -> dict[str, str]:
    """Read every file that can carry a runtime ``JAVA_TOOL_OPTIONS``.

    :return: repository-relative name mapped to text.
    """
    paths = sorted(REPO.glob("docker-compose*.yml")) + sorted(
        (REPO / "quadlet" / "env.d").glob("*.env.tmpl")
    )
    return {
        str(p.relative_to(REPO)).replace("\\", "/"): p.read_text(encoding="utf-8") for p in paths
    }


def main() -> int:
    """Run the check or the self-test.

    :return: the process exit code.
    """
    if "--selftest" in sys.argv:
        return selftest()
    sign = image_layout(DOCKERFILE.read_text(encoding="utf-8"))
    lines = runtime_lines(collect())
    problems = mismatches(sign, lines, 6)
    for problem in problems:
        print(f"FAIL {problem}")
    if problems:
        print(
            "REQ-OPS-030: the image's AOT cache and the runtime must use the same object layout; a"
            " mismatch makes every JVM start without the cache (ADR-0180, ADR-0209)."
        )
        return 1
    print(
        f"OK: the image cache and {len(lines)} JAVA_TOOL_OPTIONS assignment(s) all use {sign}UseCompactObjectHeaders."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
