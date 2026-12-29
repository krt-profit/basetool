#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when a Node test of the frontend is not part of ``:frontend:check`` (REQ-OPS-076).

A ``frontend/scripts/*.test.mjs`` runs only when ``frontend/build.gradle.kts`` names it in a
``registerNodeScriptTest`` and ``check`` depends on the registered task. This check reads the tracked
test files and the build script and names every file without a registration and every registered task
that ``check`` leaves out. A selection floor fails the check when it stops finding the test files.

Usage::

    python3 scripts/check-node-tests.py             # check the repository
    python3 scripts/check-node-tests.py --selftest  # prove the check can fail
"""

from __future__ import annotations

import contextlib
import io
import re
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]

MODULE = "frontend"
BUILD_SCRIPT = f"{MODULE}/build.gradle.kts"
TEST_GLOB = f"{MODULE}/scripts/*.test.mjs"

MIN_TESTS = 170

STRING = r'"(?:[^"\\]|\\.)*"'
STRING_OR_COMMENT = re.compile(rf"({STRING})|//[^\n]*|/\*.*?\*/", re.DOTALL)
REGISTRATION = re.compile(
    rf"(?:\bval\s+(\w+)\s*=\s*)?\bregisterNodeScriptTest\(\s*{STRING}\s*,"
    rf"\s*{STRING}(?:\s*\+\s*{STRING})*\s*,\s*\"([^\"]*)\""
)
CHECK_BLOCK = re.compile(
    r'\btasks\.named\("check"\)\.configure \{(.*?)^\}', re.DOTALL | re.MULTILINE
)


def without_comments(script: str) -> str:
    """Remove the comments of a Kotlin script and keep its strings.

    :param script: the script text.
    :return: the text without comments.
    """
    return STRING_OR_COMMENT.sub(lambda match: match.group(1) or " ", script)


def problems_of(tests: list[str], script: str) -> list[str]:
    """Compare the test files with what the build script runs.

    :param tests: the repository-relative paths of the test files.
    :param script: the text of the frontend's build script.
    :return: one message per file or task that ``check`` does not run.
    """
    code = without_comments(script)
    tasks = {f"{MODULE}/{path}": name for name, path in REGISTRATION.findall(code)}
    checked = {word for block in CHECK_BLOCK.findall(code) for word in re.findall(r"\w+", block)}
    problems = [
        f"{test}: no registerNodeScriptTest in {BUILD_SCRIPT} names it, so no build runs it"
        for test in tests
        if test not in tasks
    ]
    problems += [
        f"{path}: its task {name or '(kept in no val)'} is not among the tasks check depends on"
        for path, name in sorted(tasks.items())
        if name not in checked
    ]
    return problems


def tracked_tests(root: Path) -> list[str]:
    """List the tracked Node tests of the frontend.

    :param root: the repository root.
    :return: their repository-relative paths.
    """
    out = subprocess.run(
        ["git", "ls-files", TEST_GLOB], cwd=root, check=True, capture_output=True, text=True
    ).stdout
    return sorted(path for path in out.splitlines() if path)


def check(root: Path) -> int:
    """Check a repository.

    :param root: the repository root.
    :return: the exit code.
    """
    tests = tracked_tests(root)
    problems = problems_of(tests, (root / BUILD_SCRIPT).read_text(encoding="utf-8"))
    if len(tests) < MIN_TESTS:
        problems.append(
            f"only {len(tests)} test files match {TEST_GLOB}, fewer than the floor of {MIN_TESTS}"
        )
    for problem in problems:
        print(f"::error title=node-tests::{problem}")
    print(f"check-node-tests: {len(tests)} Node tests, {len(problems)} problem(s)")
    return 1 if problems else 0


def selftest() -> int:
    """Prove that a test nobody runs is named, and that a complete script passes.

    :return: 0 when every case holds, 1 otherwise.
    """
    failures = 0

    def expect(name: str, cond: bool) -> None:
        nonlocal failures
        print(f"  [{'ok ' if cond else 'FAIL'}] {name}")
        failures += not cond

    def registration(name: str, path: str) -> str:
        return (
            f"val {name} =\n  registerNodeScriptTest(\n"
            f'    "{name}",\n    "Tests, of \\"this\\" (REQ-X-1)." +\n      " More.",\n'
            f'    "{path}",\n    "npmSetup",\n  ) {{\n'
            f'    inputs.file(layout.projectDirectory.file("scripts/c.test.mjs"))\n  }}\n'
        )

    def depends_on(*names: str) -> str:
        lines = "".join(f"    {name},\n" for name in names)
        return f'tasks.named("check").configure {{\n  dependsOn(\n{lines}  )\n}}\n'

    both = registration("testAJs", "scripts/a.test.mjs") + registration(
        "testBJs", "scripts/b.test.mjs"
    )
    tests = ["frontend/scripts/a.test.mjs", "frontend/scripts/b.test.mjs"]
    whole = both + depends_on("testAJs", "testBJs")
    expect("a script that runs every test passes", problems_of(tests, whole) == [])

    found = problems_of([*tests, "frontend/scripts/c.test.mjs"], whole)
    expect(
        "a test that is only the input of another one is named",
        len(found) == 1 and found[0].startswith("frontend/scripts/c.test.mjs:"),
    )
    found = problems_of(tests, both + depends_on("testAJs"))
    expect(
        "a registered task that check leaves out is named",
        len(found) == 1 and "testBJs" in found[0],
    )
    found = problems_of(tests, both + "val unused = testBJs\n" + depends_on("testAJs"))
    expect("a use of the task outside check does not count", len(found) == 1)
    found = problems_of(tests, both + depends_on("testAJs", "// testBJs"))
    expect("a task in a comment does not count", len(found) == 1)
    commented = both.replace("val testBJs", "/* val testBJs") + "*/\n" + depends_on("testAJs")
    found = problems_of(tests, commented)
    expect(
        "a registration in a comment does not count", len(found) == 1 and "b.test.mjs" in found[0]
    )
    found = problems_of(tests, both.replace("val testBJs =\n", "") + depends_on("testAJs"))
    expect("a registration kept in no val is named", len(found) == 1 and "b.test.mjs" in found[0])
    expect(
        "a script without a check block runs nothing", len(problems_of(tests, both)) == len(tests)
    )

    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        (root / "frontend" / "scripts").mkdir(parents=True)
        for test in tests:
            (root / test).write_text("", encoding="utf-8")
        (root / "frontend" / "scripts" / "harness.mjs").write_text("", encoding="utf-8")
        (root / BUILD_SCRIPT).write_text(whole, encoding="utf-8")
        subprocess.run(["git", "init", "-q"], cwd=root, check=True)
        subprocess.run(["git", "add", "-A"], cwd=root, check=True)
        expect("the selection finds the tracked tests alone", tracked_tests(root) == tests)
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            code = check(root)
        expect("fewer tests than the floor fail", code == 1 and "floor" in output.getvalue())

    print("selftest: FAILED" if failures else "selftest: passed")
    return 1 if failures else 0


def main(argv: list[str]) -> int:
    """Run the check or its self-test.

    :param argv: the command-line arguments.
    :return: the exit code.
    """
    if "--selftest" in argv:
        return selftest()
    return check(REPO)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
