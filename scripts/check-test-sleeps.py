#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when a test waits for a fixed time instead of for a condition (REQ-OPS-072).

A test that sleeps guesses how long the code under test needs: on a loaded runner the guess is
too short and the test flakes, on an idle one it wastes the time. Waiting goes through Awaitility
(``await().atMost(...).until(...)``), which polls for the condition and fails with a message when
it never holds.

The check reads every tracked Java file under ``src/test`` and ``src/e2e`` of every module and under
``src/main`` of ``test-support``, the library only tests use, blanks
its comments, string literals, text blocks and character literals, and reports each
``Thread.sleep``, ``TimeUnit.<UNIT>.sleep``, ``<UNIT>.sleep`` of a statically imported unit and
``LockSupport.park*`` call, and each static import of ``Thread.sleep`` or a ``LockSupport.park*``.

A sleep that is itself the behaviour under test (a stub that answers slowly, passing a deadline on
purpose, the retry backoff of a test harness) is listed in ``config/test-sleeps.txt``: one line per
file with the number of sleeps it may hold and the reason. The list only shrinks: a file with more
sleeps than its line allows fails, and so does a file with fewer, a line for a file that is gone, or
a line without a reason. A selection floor fails the check when it stops finding the test sources.

Usage::

    python3 scripts/check-test-sleeps.py             # check the repository
    python3 scripts/check-test-sleeps.py --selftest  # prove the check can fail
"""

from __future__ import annotations

import re
import subprocess
import sys
import tempfile
from dataclasses import dataclass
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]

ALLOWLIST = "config/test-sleeps.txt"

MIN_SOURCES = 2500

SOURCE_GLOBS = (
    "*/src/test/**/*.java",
    "*/src/e2e/**/*.java",
    "test-support/src/main/**/*.java",
)

UNITS = "NANOSECONDS|MICROSECONDS|MILLISECONDS|SECONDS|MINUTES|HOURS|DAYS"

SLEEP_CALLS = (
    re.compile(r"(?<![\w.])(?:java\s*\.\s*lang\s*\.\s*)?Thread\s*\.\s*sleep\s*\("),
    re.compile(
        r"(?<![\w.])(?:(?:java\s*\.\s*util\s*\.\s*concurrent\s*\.\s*)?TimeUnit\s*\.\s*)?"
        rf"(?:{UNITS})\s*\.\s*sleep\s*\("
    ),
    re.compile(
        r"(?<![\w.])(?:java\s*\.\s*util\s*\.\s*concurrent\s*\.\s*locks\s*\.\s*)?"
        r"LockSupport\s*\.\s*park\w*\s*\("
    ),
    re.compile(r"\bimport\s+static\s+java\s*\.\s*lang\s*\.\s*Thread\s*\.\s*(?:sleep|\*)\s*;"),
    re.compile(
        r"\bimport\s+static\s+java\s*\.\s*util\s*\.\s*concurrent\s*\.\s*locks\s*\.\s*"
        r"LockSupport\s*\.\s*(?:park\w*|\*)\s*;"
    ),
)

ALLOW_LINE = re.compile(r"^(\S+)\s+(\d+)\s+(.*)$")


@dataclass(frozen=True)
class Allowance:
    """One line of the allowlist: a file, how many sleeps it may hold, and why."""

    path: str
    count: int
    reason: str
    line: int


def blank_literals_and_comments(source: str) -> str:
    """Replace comments, string and character literals and text blocks with spaces.

    Newlines stay, so a match keeps its line number.

    :param source: the Java source.
    :return: the source with only code left.
    """
    out: list[str] = []
    i = 0
    n = len(source)

    def blank(text: str) -> str:
        return "".join("\n" if c == "\n" else " " for c in text)

    while i < n:
        c = source[i]
        if source.startswith("//", i):
            end = source.find("\n", i)
            end = n if end < 0 else end
            out.append(blank(source[i:end]))
            i = end
        elif source.startswith("/*", i):
            end = source.find("*/", i + 2)
            end = n if end < 0 else end + 2
            out.append(blank(source[i:end]))
            i = end
        elif source.startswith('"""', i):
            end = source.find('"""', i + 3)
            while end > 0 and source[end - 1] == "\\" and not _escaped_backslash(source, end - 1):
                end = source.find('"""', end + 1)
            end = n if end < 0 else end + 3
            out.append(blank(source[i:end]))
            i = end
        elif c in "\"'":
            j = i + 1
            while j < n and source[j] != c and source[j] != "\n":
                j += 2 if source[j] == "\\" else 1
            end = min(j + 1, n)
            out.append(blank(source[i:end]))
            i = end
        else:
            out.append(c)
            i += 1
    return "".join(out)


def _escaped_backslash(source: str, index: int) -> bool:
    """Whether the backslash at ``index`` is itself escaped by an odd run before it.

    :param source: the Java source.
    :param index: the index of a backslash.
    :return: ``True`` when the backslash is the second of a pair.
    """
    run = 0
    while index - 1 - run >= 0 and source[index - 1 - run] == "\\":
        run += 1
    return run % 2 == 1


def sleeps(source: str) -> list[int]:
    """Find the line of every fixed-time wait in a Java source.

    :param source: the Java source.
    :return: the 1-based line numbers, one per occurrence, in order.
    """
    code = blank_literals_and_comments(source)
    lines: list[int] = []
    for pattern in SLEEP_CALLS:
        for match in pattern.finditer(code):
            lines.append(code.count("\n", 0, match.start()) + 1)
    return sorted(lines)


def parse_allowlist(text: str) -> tuple[list[Allowance], list[str]]:
    """Parse the allowlist.

    :param text: the file's content.
    :return: the allowances and the problems of malformed lines.
    """
    allowances: list[Allowance] = []
    problems: list[str] = []
    seen: set[str] = set()
    for number, raw in enumerate(text.splitlines(), start=1):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        match = ALLOW_LINE.match(line)
        if not match or not match.group(3).strip():
            problems.append(f"{ALLOWLIST}:{number}: expected '<path> <count> <reason>': {line}")
            continue
        path, count, reason = match.group(1), int(match.group(2)), match.group(3).strip()
        if count < 1:
            problems.append(f"{ALLOWLIST}:{number}: a count below 1 allows nothing: {line}")
            continue
        if path in seen:
            problems.append(f"{ALLOWLIST}:{number}: {path} is listed twice")
            continue
        seen.add(path)
        allowances.append(Allowance(path, count, reason, number))
    return allowances, problems


def compare(found: dict[str, list[int]], allowances: list[Allowance]) -> list[str]:
    """Compare the sleeps found with the allowlist.

    :param found: the sleep lines by repository-relative path, only files with a sleep.
    :param allowances: the parsed allowlist.
    :return: the problems, empty when the two agree.
    """
    problems: list[str] = []
    allowed = {a.path: a for a in allowances}
    for path, lines in sorted(found.items()):
        allowance = allowed.get(path)
        if allowance is None:
            problems.extend(f"{path}:{line}: a test waits for a fixed time" for line in lines)
        elif len(lines) > allowance.count:
            problems.append(
                f"{path}: {len(lines)} sleeps at lines {', '.join(map(str, lines))}, "
                f"but {ALLOWLIST}:{allowance.line} allows {allowance.count}"
            )
    for allowance in allowances:
        held = len(found.get(allowance.path, []))
        if held < allowance.count:
            problems.append(
                f"{ALLOWLIST}:{allowance.line}: {allowance.path} holds {held} sleep(s) but the "
                f"line allows {allowance.count}; lower the count or remove the line"
            )
    return problems


def tracked_sources(root: Path) -> list[str]:
    """List the tracked test and E2E Java sources.

    :param root: the repository root.
    :return: their repository-relative paths.
    """
    out = subprocess.run(
        ["git", "ls-files", *SOURCE_GLOBS],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    return sorted(p for p in out.splitlines() if p)


def scan(root: Path, paths: list[str]) -> dict[str, list[int]]:
    """Find the sleeps of the given sources.

    :param root: the repository root.
    :param paths: repository-relative paths of Java sources.
    :return: the sleep lines by path, only files with a sleep.
    """
    found: dict[str, list[int]] = {}
    for path in paths:
        lines = sleeps((root / path).read_text(encoding="utf-8"))
        if lines:
            found[path] = lines
    return found


def check(root: Path) -> int:
    """Check the repository.

    :param root: the repository root.
    :return: the exit code.
    """
    paths = tracked_sources(root)
    if len(paths) < MIN_SOURCES:
        print(
            f"Only {len(paths)} test sources found, fewer than the floor of {MIN_SOURCES}: "
            "the source globs no longer match the layout.",
            file=sys.stderr,
        )
        return 1
    allowances, problems = parse_allowlist((root / ALLOWLIST).read_text(encoding="utf-8"))
    problems += compare(scan(root, paths), allowances)
    if problems:
        print("Fixed-time waits in tests:", file=sys.stderr)
        for problem in problems:
            print(f"  {problem}", file=sys.stderr)
        print(
            "\n  Wait for the condition with Awaitility: await().atMost(<bound>).until(<condition>)."
            f"\n  A sleep that is the behaviour under test goes into {ALLOWLIST} with its reason.",
            file=sys.stderr,
        )
        return 1
    held = sum(a.count for a in allowances)
    print(
        f"Test sleeps OK: {len(paths)} test sources, {held} listed sleep(s) in "
        f"{len(allowances)} file(s), nothing else waits for a fixed time."
    )
    return 0


def selftest() -> int:
    """Prove each form is found, comments and literals are not, and the ratchet holds.

    :return: 0 when every case holds, 1 otherwise.
    """
    failures = 0

    def expect(name: str, cond: bool) -> None:
        nonlocal failures
        print(f"  [{'ok ' if cond else 'FAIL'}] {name}")
        failures += not cond

    caught = (
        "Thread.sleep(10);",
        "java.lang.Thread.sleep(10);",
        "Thread . sleep (10);",
        "TimeUnit.MILLISECONDS.sleep(10);",
        "java.util.concurrent.TimeUnit.SECONDS.sleep(1);",
        "MILLISECONDS.sleep(10);",
        "LockSupport.parkNanos(5);",
        "LockSupport.park();",
        "java.util.concurrent.locks.LockSupport.parkUntil(5);",
        "import static java.lang.Thread.sleep;",
        "import static java.lang.Thread.*;",
        "import static java.util.concurrent.locks.LockSupport.parkNanos;",
    )
    for line in caught:
        expect(f"finds {line!r}", sleeps(f"class A {{\n  {line}\n}}\n") == [2])

    ignored = (
        "// Thread.sleep(10);",
        "/* TimeUnit.SECONDS.sleep(1); */",
        'String s = "Thread.sleep(10)";',
        'char c = \'"\'; String t = "LockSupport.park()";',
        'String b = """\n    Thread.sleep(10);\n    """;',
        'String e = "a \\" Thread.sleep(1) \\" b";',
        "clock.sleep(10);",
        "MyThread.sleep(10);",
        "sleepy(10);",
        "Thread.onSpinWait();",
        "import static java.util.concurrent.TimeUnit.SECONDS;",
        "/**\n * Never Thread.sleep(1).\n */",
    )
    for line in ignored:
        expect(f"ignores {line!r}", sleeps(f"class A {{\n  {line}\n}}\n") == [])

    expect(
        "keeps the line number after a multi-line comment and text block",
        sleeps('/* a\n b */\nString x = """\n y\n """;\nThread.sleep(1);\n') == [6],
    )

    allowances, problems = parse_allowlist(
        "# comment\n\na/T.java 2 a stub answers slowly\nb/U.java 1 passes the deadline\n"
    )
    expect("parses two allowances", len(allowances) == 2 and problems == [])
    _, bad = parse_allowlist("c/V.java 1\nd/W.java x reason\ne/X.java 0 reason\na 1 r\na 1 r\n")
    expect("rejects a missing reason, a bad count, a zero count and a duplicate", len(bad) == 4)

    expect(
        "the listed counts pass",
        compare({"a/T.java": [3, 9], "b/U.java": [4]}, allowances) == [],
    )
    expect(
        "an unlisted file fails per sleep",
        len(compare({"a/T.java": [3, 9], "b/U.java": [4], "c/N.java": [1, 2]}, allowances)) == 2,
    )
    over = compare({"a/T.java": [3, 9, 12], "b/U.java": [4]}, allowances)
    expect("one sleep more than allowed fails", len(over) == 1 and "allows 2" in over[0])
    under = compare({"a/T.java": [3], "b/U.java": [4]}, allowances)
    expect(
        "a sleep removed makes the count stale", len(under) == 1 and "lower the count" in under[0]
    )
    gone = compare({"a/T.java": [3, 9]}, allowances)
    expect("a line for a file without sleeps fails", len(gone) == 1 and "b/U.java" in gone[0])

    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        (root / "m" / "src" / "test" / "java").mkdir(parents=True)
        (root / "m" / "src" / "test" / "java" / "S.java").write_text(
            "class S {\n  void a() throws Exception {\n    Thread.sleep(1);\n  }\n}\n",
            encoding="utf-8",
        )
        expect(
            "scan reads a file",
            scan(root, ["m/src/test/java/S.java"]) == {"m/src/test/java/S.java": [3]},
        )
        subprocess.run(["git", "init", "-q"], cwd=root, check=True)
        subprocess.run(["git", "add", "-A"], cwd=root, check=True)
        expect(
            "the selection finds the tracked source",
            tracked_sources(root) == ["m/src/test/java/S.java"],
        )
        expect("fewer sources than the floor fail", check(root) == 1)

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
