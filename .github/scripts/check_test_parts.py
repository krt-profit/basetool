#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when the parts of a split test suite are not the whole suite, each class once (REQ-OPS-074).

Reads the JUnit XML in a module's build directory: the inventory is a dry run of the whole suite,
and every class it lists, nested ones included, must have results in exactly one part. Classes are
compared by the class name of their test cases: Gradle shortens long file names, and a suite's name
can be a display name. Every part must also have left its JaCoCo execution data, because JaCoCo skips
a missing file silently.

Usage: ``check_test_parts.py <build directory> <inventory task> <part task>...`` or
``check_test_parts.py --selftest``. Exit 1 on a problem.
"""

from __future__ import annotations

import sys
import tempfile
from pathlib import Path
from xml.etree import ElementTree

SHOWN = 10


def test_classes(build: Path, task: str) -> set[str]:
    """Return the names of the test classes a test task wrote results for."""
    files = (build / "test-results" / task).glob("TEST-*.xml")
    cases = (case for file in files for case in ElementTree.parse(file).iter("testcase"))
    return {case.get("classname", "") for case in cases}


def has_execution_data(build: Path, task: str) -> bool:
    """Tell whether a test task left JaCoCo execution data."""
    file = build / "jacoco" / f"{task}.exec"
    return file.is_file() and file.stat().st_size > 0


def named(classes: set[str]) -> str:
    """Return the number of classes and the first few names."""
    rest = " ..." if len(classes) > SHOWN else ""
    return f"{len(classes)}: {', '.join(sorted(classes)[:SHOWN])}{rest}"


def problems(inventory: set[str], parts: dict[str, set[str]]) -> list[str]:
    """Return what keeps the parts from running every class of the inventory exactly once."""
    found = [f"{part} has no test results" for part, classes in parts.items() if not classes]
    if not inventory:
        found.append("the inventory lists no test class")
    seen: set[str] = set()
    twice: set[str] = set()
    for classes in parts.values():
        twice |= seen & classes
        seen |= classes
    for classes, meaning in (
        (twice, "ran in more than one part"),
        (inventory - seen, "ran in no part"),
        (seen - inventory, "are missing from the inventory"),
    ):
        if classes:
            found.append(f"test classes that {meaning}: {named(classes)}")
    return found


def selftest() -> int:
    """Check a whole split and each way to break it; return the exit code."""
    whole = [{"a.A", "a.A$N"}, {"b.B"}]
    cases = [
        ("a whole split", {"a.A", "a.A$N", "b.B"}, whole, 2, 0),
        ("a class in no part", {"a.A", "b.B", "c.C"}, [{"a.A"}, {"b.B"}], 2, 1),
        ("a class in two parts", {"a.A", "b.B"}, [{"a.A", "b.B"}, {"b.B"}], 2, 1),
        ("the whole suite in each part", {"a.A", "b.B"}, [{"a.A", "b.B"}, {"a.A", "b.B"}], 2, 1),
        ("a class outside the inventory", {"a.A", "b.B"}, [{"a.A"}, {"b.B", "c.C"}], 2, 1),
        ("a part without results", {"a.A"}, [{"a.A"}, set()], 2, 1),
        ("an empty inventory", set(), [{"a.A"}, {"b.B"}], 2, 2),
        ("a part without execution data", {"a.A", "a.A$N", "b.B"}, whole, 1, 1),
    ]
    failures = 0
    for name, inventory, parts, with_data, expected in cases:
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            tasks = {f"part{index}": classes for index, classes in enumerate(parts, start=1)}
            (root / "jacoco").mkdir()
            for task in list(tasks)[:with_data]:
                (root / "jacoco" / f"{task}.exec").write_bytes(b"data")
            for task, classes in {"inventory": inventory, **tasks}.items():
                results = root / "test-results" / task
                results.mkdir(parents=True)
                for index, test_class in enumerate(sorted(classes)):
                    file = results / f"TEST-shortened-{index}.xml"
                    case = f'<testcase name="works" classname="{test_class}"/>'
                    file.write_text(f'<testsuite name="same">{case}</testsuite>', encoding="utf-8")
            found = check(root, "inventory", list(tasks))
        if len(found) != expected:
            failures += 1
            print(f"SELFTEST FAIL: {name}: expected {expected} problems, got {found}")
    print("selftest: FAILED" if failures else "selftest: ok")
    return 1 if failures else 0


def check(build: Path, inventory: str, parts: list[str]) -> list[str]:
    """Return every problem of the parts whose results lie in the build directory."""
    found = problems(
        test_classes(build, inventory), {part: test_classes(build, part) for part in parts}
    )
    return found + [
        f"{part} has no JaCoCo execution data"
        for part in parts
        if not has_execution_data(build, part)
    ]


def main(arguments: list[str]) -> int:
    """Run the self-test or the real check, reporting each problem found."""
    if arguments == ["--selftest"]:
        return selftest()
    if len(arguments) < 3:
        print(__doc__)
        return 2
    build, inventory, *parts = arguments
    found = check(Path(build), inventory, parts)
    if found:
        print("::error::the test parts do not run the whole suite exactly once")
        for problem in found:
            print(f"  - {problem}")
        return 1
    sizes = {part: len(test_classes(Path(build), part)) for part in parts}
    print(f"ok: {sum(sizes.values())} test classes, each in one part: {sizes}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
