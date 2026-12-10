#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Run a fix's new or changed tests against the code before the fix (REQ-OPS-073).

A regression test that passes with and without the fix proves nothing. For a pull request that is
a fix, this script checks the head commit out twice in scratch worktrees. In the first, the test
classes the pull request added or changed run as they are and must pass. In the second, every file
the pull request changed outside the test source sets (production code, resources, build scripts,
scripts, workflows, documentation) is reset to the merge base and a file the pull request added
there is removed; the classes that passed at the head run again, and at least one must fail. A
class with no result there, typically because another new test class of its module does not compile
without the fix, runs once more alone, with the module's other selected classes set back to the
merge base.

A pull request is a fix when its title is a Conventional Commit of type ``fix`` or when it adds a
changelog fragment whose section is ``### Fixed``. A test class is a concrete ``*Test`` or
``*Tests`` class under ``src/test/java``. A class that starts a Spring Boot context or a container,
itself or through a superclass, is listed but not run unless ``--include-context`` is given: each
such run costs minutes.

Outcomes: ``fails-before`` (a class passes at the head and fails before the fix),
``passes-before`` (every class that passes at the head also passes before it), ``inconclusive``
(no class passes at the head, or none runs before the fix, for example because its module does not
compile there), ``no-test`` (a fix without a test class) and ``not-a-fix``. Only ``--enforce``
turns ``passes-before`` into a failing exit code.

Usage::

    python3 scripts/ci-fail-before.py --base <sha> --head <sha> --title <title> [--enforce]
    python3 scripts/ci-fail-before.py --base <sha> --head <sha> --title <title> --detect
    python3 scripts/ci-fail-before.py --selftest
"""

from __future__ import annotations

import argparse
import contextlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from collections.abc import Callable
from dataclasses import dataclass
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]

FIX_TITLE = re.compile(r"^fix(?:\([^)]*\))?!?: ")

FRAGMENT = re.compile(r"^changelog\.d/(?!README\.md$)[a-z0-9-]+\.md$")

TEST_PATH = re.compile(r"^[^/]+/src/(?:test|e2e|testFixtures)/")

TEST_CLASS = re.compile(r"^([^/]+)/src/test/java/(.+/\w+Tests?)\.java$")

ABSTRACT_CLASS = re.compile(r"\babstract\s+class\b")

CONTEXT_MARKERS = re.compile(
    r"@(?:SpringBootTest|DataJpaTest|JdbcTest|LeafServiceMockTest|Testcontainers)\b"
    r"|\b(?:PostgreSQLContainer|GenericContainer|RedisContainer|ComposeContainer)\b"
)

SUPERCLASS = re.compile(r"\bclass\s+\w+(?:<[^{]*?>)?\s+extends\s+(\w+)")

SUPERCLASS_DEPTH = 3

LOOKUP_SOURCE = re.compile(r"^(?:[^/]+/src/test/java|test-support/src/main/java)/.+\.java$")

CONTEXT = "context test, not run"


@dataclass(frozen=True)
class Change:
    """One file the pull request changed, with git's status letter (A, M or D)."""

    status: str
    path: str


@dataclass(frozen=True)
class TestClass:
    """A test class the pull request added or changed."""

    module: str
    path: str
    name: str


@dataclass(frozen=True)
class Result:
    """What one test class did at the head and on the code before the fix.

    Each side is ``fails``, ``passes``, ``inconclusive`` or ``not-run``.
    """

    test: TestClass
    head: str
    before: str

    @property
    def outcome(self) -> str:
        """The class's contribution: only a class that passes at the head counts.

        :return: ``fails``, ``passes`` or ``inconclusive``.
        """
        if self.head != "passes" or self.before not in ("fails", "passes"):
            return "inconclusive"
        return self.before


def git(*args: str, cwd: Path = REPO) -> str:
    """Run git and return its standard output.

    :param args: the git arguments.
    :param cwd: the working directory.
    :return: the output.
    """
    return subprocess.run(
        ["git", *args], cwd=cwd, check=True, capture_output=True, text=True
    ).stdout


def is_fix(title: str, fragments: dict[str, str]) -> bool:
    """Whether a pull request is a fix.

    :param title: the pull request's title.
    :param fragments: the content of every changelog fragment it adds, by path.
    :return: ``True`` for a ``fix`` title or a ``### Fixed`` fragment.
    """
    if FIX_TITLE.match(title):
        return True
    for content in fragments.values():
        first = next((line.strip() for line in content.splitlines() if line.strip()), "")
        if first == "### Fixed":
            return True
    return False


def parse_changes(name_status: str) -> list[Change]:
    """Parse ``git diff --name-status --no-renames``.

    :param name_status: the command's output.
    :return: the changes.
    """
    changes = []
    for line in name_status.splitlines():
        if not line.strip():
            continue
        status, path = line.split("\t", 1)
        changes.append(Change(status[0], path))
    return changes


def test_classes(changes: list[Change], read: Callable[[str], str]) -> list[TestClass]:
    """Pick the concrete test classes the pull request added or changed.

    :param changes: the pull request's changes.
    :param read: reads a repository-relative file of the head commit.
    :return: the test classes.
    """
    found = []
    for change in changes:
        match = TEST_CLASS.match(change.path)
        if change.status not in "AM" or not match:
            continue
        if ABSTRACT_CLASS.search(read(change.path)):
            continue
        found.append(TestClass(match.group(1), change.path, match.group(2).replace("/", ".")))
    return found


def needs_context(test: TestClass, read: Callable[[str], str], sources: list[str]) -> bool:
    """Whether a test class starts a Spring Boot context or a container.

    :param test: the class.
    :param read: reads a repository-relative file of the head commit.
    :param sources: the test sources of the head commit a superclass is looked up in.
    :return: ``True`` when the class or one of its superclasses carries a marker.
    """
    path: str | None = test.path
    for _ in range(SUPERCLASS_DEPTH + 1):
        if path is None:
            return False
        text = read(path)
        if CONTEXT_MARKERS.search(text):
            return True
        match = SUPERCLASS.search(text)
        if not match:
            return False
        candidates = [s for s in sources if s.endswith(f"/{match.group(1)}.java")]
        own = [s for s in candidates if s.startswith(f"{test.module}/")]
        path = (own or candidates or [None])[0]
    return False


def revert_plan(changes: list[Change]) -> tuple[list[str], list[str]]:
    """Split the non-test changes into files to restore from the merge base and files to remove.

    :param changes: the pull request's changes.
    :return: the paths to restore and the paths to remove.
    """
    restore, remove = [], []
    for change in changes:
        if TEST_PATH.match(change.path):
            continue
        (remove if change.status == "A" else restore).append(change.path)
    return restore, remove


def add_tree(commit: str, dest: Path, repo: Path) -> None:
    """Check a commit out at ``dest`` as a detached scratch worktree.

    :param commit: the commit.
    :param dest: the directory; must not exist.
    :param repo: the repository.
    """
    git("worktree", "add", "--detach", str(dest), commit, cwd=repo)


def revert_to_base(tree: Path, merge_base: str, changes: list[Change]) -> None:
    """Reset the non-test changes of a scratch worktree to the merge base.

    :param tree: the scratch worktree at the head commit.
    :param merge_base: the commit the pull request branches from.
    :param changes: the pull request's changes.
    """
    restore, remove = revert_plan(changes)
    if restore:
        git("checkout", merge_base, "--", *restore, cwd=tree)
    for path in remove:
        (tree / path).unlink(missing_ok=True)


def set_aside(tree: Path, paths: list[str], merge_base: str, changes: list[Change]) -> None:
    """Set test classes of a scratch worktree back to the merge base, so one class runs alone.

    A class that changed returns to its merge-base version; a class the pull request added is
    removed. ``git checkout <head> -- <paths>`` puts them back.

    :param tree: the scratch worktree.
    :param paths: the repository-relative paths of the classes.
    :param merge_base: the commit the pull request branches from.
    :param changes: the pull request's changes.
    """
    added = {c.path for c in changes if c.status == "A"}
    restore = [p for p in paths if p not in added]
    if restore:
        git("checkout", merge_base, "--", *restore, cwd=tree)
    for path in paths:
        if path in added:
            (tree / path).unlink(missing_ok=True)


def classify(report: Path) -> str:
    """Read one test class's JUnit XML report.

    :param report: the report Gradle writes for the class.
    :return: ``fails``, ``passes`` or ``inconclusive``.
    """
    if not report.is_file():
        return "inconclusive"
    suite = ET.parse(report).getroot()
    tests = int(suite.get("tests", "0"))
    skipped = int(suite.get("skipped", "0"))
    failed = int(suite.get("failures", "0")) + int(suite.get("errors", "0"))
    if failed:
        return "fails"
    return "passes" if tests - skipped > 0 else "inconclusive"


def verdict(is_a_fix: bool, results: list[Result]) -> str:
    """Sum the classes up.

    :param is_a_fix: whether the pull request is a fix.
    :param results: the result of every test class.
    :return: the overall outcome.
    """
    if not is_a_fix:
        return "not-a-fix"
    if not results:
        return "no-test"
    outcomes = {r.outcome for r in results}
    if "fails" in outcomes:
        return "fails-before"
    return "passes-before" if "passes" in outcomes else "inconclusive"


def run_tests(tree: Path, tests: list[TestClass]) -> dict[TestClass, str]:
    """Run test classes in a worktree, one Gradle call per module.

    :param tree: the worktree.
    :param tests: the classes to run.
    :return: each class's outcome.
    """
    wrapper = str(tree / ("gradlew.bat" if os.name == "nt" else "gradlew"))
    outcomes = {}
    for module in sorted({t.module for t in tests}):
        mine = [t for t in tests if t.module == module]
        command = [wrapper, f":{module}:test", "--continue", "--console=plain"]
        reports = tree / module / "build" / "test-results" / "test"
        for test in mine:
            command += ["--tests", test.name]
            (reports / f"TEST-{test.name}.xml").unlink(missing_ok=True)
        print(f"$ {' '.join(command)}  (in {tree})", flush=True)
        subprocess.run(command, cwd=tree, check=False)
        for test in mine:
            outcomes[test] = classify(reports / f"TEST-{test.name}.xml")
    return outcomes


MESSAGES = {
    "fails-before": "A new or changed test passes at the head and fails on the code before the fix.",
    "passes-before": (
        "Every new or changed test that passes at the head also passes on the code before the "
        "fix: none of them would have caught the bug. Add a test that fails without the fix."
    ),
    "inconclusive": (
        "No new or changed test both passed at the head and ran on the code before the fix (it "
        "fails at the head, its module does not compile without the fix, or it starts a Spring "
        "context or a container and was not run)."
    ),
    "no-test": (
        "The fix adds or changes no test class under src/test/java; a fix ships with a regression "
        "test. A script's self-test or a frontend JS test is not run by this check."
    ),
    "not-a-fix": "Not a fix: nothing to check.",
}


def report(outcome: str, results: list[Result]) -> str:
    """Render the outcome as Markdown for the job summary.

    :param outcome: the overall outcome.
    :param results: the result of every class.
    :return: the Markdown.
    """
    lines = [f"### Fail-before: {outcome}", "", MESSAGES[outcome], ""]
    if results:
        lines += ["| Test class | At the head | Before the fix |", "| --- | --- | --- |"]
        lines += [f"| `{r.test.name}` | {r.head} | {r.before} |" for r in results]
    return "\n".join(lines) + "\n"


def annotate(outcome: str) -> None:
    """Print a GitHub annotation for an outcome a reviewer should see.

    :param outcome: the overall outcome.
    """
    level = {"passes-before": "warning", "no-test": "warning", "inconclusive": "notice"}
    if outcome in level:
        print(f"::{level[outcome]} title=Fail-before {outcome}::{MESSAGES[outcome]}")


def write_github_file(variable: str, text: str) -> None:
    """Append text to the file a GitHub Actions variable names, when it is set.

    :param variable: ``GITHUB_OUTPUT`` or ``GITHUB_STEP_SUMMARY``.
    :param text: the text.
    """
    target = os.environ.get(variable)
    if target:
        with open(target, "a", encoding="utf-8") as out:
            out.write(text)


def check(
    tests: list[TestClass],
    head: str,
    merge_base: str,
    changes: list[Change],
    scratch: Path,
    repo: Path,
) -> list[Result]:
    """Run the classes at the head, then those that passed on the code before the fix.

    :param tests: the classes.
    :param head: the head commit.
    :param merge_base: the commit the pull request branches from.
    :param changes: the pull request's changes.
    :param scratch: an empty directory for the two worktrees.
    :param repo: the repository.
    :return: each class's result.
    """
    at_head_tree, before_tree = scratch / "head", scratch / "before"
    add_tree(head, at_head_tree, repo)
    try:
        at_head = run_tests(at_head_tree, tests)
    finally:
        git("worktree", "remove", "--force", str(at_head_tree), cwd=repo)
    passing = [t for t in tests if at_head[t] == "passes"]
    before: dict[TestClass, str] = {}
    if passing:
        add_tree(head, before_tree, repo)
        try:
            revert_to_base(before_tree, merge_base, changes)
            before = run_tests(before_tree, passing)
            for test in passing:
                others = [t.path for t in passing if t.module == test.module and t != test]
                if before[test] != "inconclusive" or not others:
                    continue
                set_aside(before_tree, others, merge_base, changes)
                before[test] = run_tests(before_tree, [test])[test]
                git("checkout", head, "--", *others, cwd=before_tree)
        finally:
            git("worktree", "remove", "--force", str(before_tree), cwd=repo)
    return [Result(t, at_head[t], before.get(t, "not-run")) for t in tests]


def run(args: argparse.Namespace, repo: Path) -> int:
    """Run the check for one pull request.

    :param args: the parsed arguments.
    :param repo: the repository.
    :return: the exit code.
    """
    merge_base = git("merge-base", args.base, args.head, cwd=repo).strip()
    changes = parse_changes(
        git("diff", "--name-status", "--no-renames", merge_base, args.head, cwd=repo)
    )

    def read(path: str) -> str:
        return git("show", f"{args.head}:{path}", cwd=repo)

    fragments = {
        c.path: read(c.path) for c in changes if c.status == "A" and FRAGMENT.match(c.path)
    }
    is_a_fix = is_fix(args.title, fragments)
    if args.detect:
        line = f"fix={'true' if is_a_fix else 'false'}\n"
        print(line, end="")
        write_github_file("GITHUB_OUTPUT", line)
        return 0

    tests = test_classes(changes, read) if is_a_fix else []
    context: list[TestClass] = []
    if tests and not args.include_context:
        sources = [
            p
            for p in git("ls-tree", "-r", "--name-only", args.head, cwd=repo).splitlines()
            if LOOKUP_SOURCE.match(p)
        ]
        context = [t for t in tests if needs_context(t, read, sources)]
    runnable = [t for t in tests if t not in context]
    results: list[Result] = []
    if runnable:
        scratch_dir = (
            contextlib.nullcontext(args.scratch) if args.scratch else tempfile.TemporaryDirectory()
        )
        with scratch_dir as scratch:
            results = check(runnable, args.head, merge_base, changes, Path(scratch), repo)
    results += [Result(t, CONTEXT, CONTEXT) for t in context]
    outcome = verdict(is_a_fix, results)
    summary = report(outcome, results)
    print(summary)
    write_github_file("GITHUB_STEP_SUMMARY", summary)
    annotate(outcome)
    return 1 if args.enforce and outcome == "passes-before" else 0


def selftest() -> int:
    """Prove the detection, the selection, the revert and the verdict on fixtures.

    :return: 0 when every case holds, 1 otherwise.
    """
    failures = 0

    def expect(name: str, cond: bool) -> None:
        nonlocal failures
        print(f"  [{'ok ' if cond else 'FAIL'}] {name}")
        failures += not cond

    expect("a fix title is a fix", is_fix("fix(bank): round the payout", {}))
    expect("a breaking fix title is a fix", is_fix("fix!: drop the legacy route", {}))
    expect("a feat title is not", not is_fix("feat(bank): add a report", {}))
    expect("a title merely mentioning fix is not", not is_fix("docs: how to fix a test", {}))
    expect(
        "a Fixed fragment makes a fix",
        is_fix("chore: tidy", {"changelog.d/x.md": "\n### Fixed\n\n- **A.** B.\n"}),
    )
    expect(
        "an Added fragment does not", not is_fix("chore: tidy", {"changelog.d/x.md": "### Added\n"})
    )
    expect("the fragment pattern skips the README", not FRAGMENT.match("changelog.d/README.md"))

    changes = parse_changes(
        "M\tbackend/src/main/java/a/Svc.java\n"
        "A\tbackend/src/main/java/a/Helper.java\n"
        "D\tdocs/old.md\n"
        "M\tbackend/src/test/java/a/SvcTest.java\n"
        "A\tbackend/src/test/java/a/HelperTests.java\n"
        "A\tbackend/src/test/java/a/support/Fixture.java\n"
        "A\tbackend/src/test/java/a/BaseTest.java\n"
        "D\tbackend/src/test/java/a/GoneTest.java\n"
        "M\tbackend/src/test/resources/data.sql\n"
        "M\tscripts/x.sh\n"
        "M\tfrontend/src/e2e/java/b/FlowE2eTest.java\n"
    )
    sources = {
        "backend/src/test/java/a/SvcTest.java": "class SvcTest {}",
        "backend/src/test/java/a/HelperTests.java": "final class HelperTests {}",
        "backend/src/test/java/a/BaseTest.java": "abstract class BaseTest {}",
    }
    tests = test_classes(changes, sources.__getitem__)
    expect(
        "selects the added or changed concrete test classes of src/test only",
        [t.name for t in tests] == ["a.SvcTest", "a.HelperTests"],
    )
    expect("knows each class's module", {t.module for t in tests} == {"backend"})

    hierarchy = {
        "m/src/test/java/a/PlainTest.java": "class PlainTest {}",
        "m/src/test/java/a/BootTest.java": "@SpringBootTest\nclass BootTest {}",
        "m/src/test/java/a/LeafTest.java": "@LeafServiceMockTest class LeafTest {}",
        "m/src/test/java/a/ChildTest.java": "class ChildTest extends Middle {}",
        "m/src/test/java/a/Middle.java": "abstract class Middle extends Base<String> {}",
        "m/src/test/java/a/Base.java": "@Testcontainers abstract class Base<T> {}",
        "m/src/test/java/a/HelperTest.java": "class HelperTest extends Helper {}",
        "test-support/src/main/java/t/Helper.java": "class Helper { GenericContainer<?> c; }",
        "m/src/test/java/a/ForeignTest.java": "class ForeignTest extends Object {}",
    }
    lookup = [p for p in hierarchy if LOOKUP_SOURCE.match(p)]

    def context_of(name: str) -> bool:
        path = f"m/src/test/java/a/{name}.java"
        return needs_context(TestClass("m", path, f"a.{name}"), hierarchy.__getitem__, lookup)

    expect("a plain class needs no context", not context_of("PlainTest"))
    expect("@SpringBootTest needs a context", context_of("BootTest"))
    expect("the composed @LeafServiceMockTest needs a context", context_of("LeafTest"))
    expect("a marker two superclasses up needs a context", context_of("ChildTest"))
    expect("a container in a test-support superclass", context_of("HelperTest"))
    expect("an unknown superclass ends the lookup", not context_of("ForeignTest"))
    restore, remove = revert_plan(changes)
    expect(
        "restores changed and deleted non-test files",
        restore == ["backend/src/main/java/a/Svc.java", "docs/old.md", "scripts/x.sh"],
    )
    expect("removes added non-test files", remove == ["backend/src/main/java/a/Helper.java"])

    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        xml = root / "r.xml"
        xml.write_text('<testsuite tests="2" failures="1" errors="0" skipped="0"/>', "utf-8")
        expect("a failure classifies as fails", classify(xml) == "fails")
        xml.write_text('<testsuite tests="2" failures="0" errors="1" skipped="0"/>', "utf-8")
        expect("an error classifies as fails", classify(xml) == "fails")
        xml.write_text('<testsuite tests="2" failures="0" errors="0" skipped="0"/>', "utf-8")
        expect("all green classifies as passes", classify(xml) == "passes")
        xml.write_text('<testsuite tests="1" failures="0" errors="0" skipped="1"/>', "utf-8")
        expect("only skipped tests are inconclusive", classify(xml) == "inconclusive")
        expect("a missing report is inconclusive", classify(root / "none.xml") == "inconclusive")

    t = TestClass("m", "m/src/test/java/A.java", "A")
    expect("a class failing before the fix counts", Result(t, "passes", "fails").outcome == "fails")
    expect("a class failing at the head does not", Result(t, "fails", "fails").outcome != "fails")
    expect(
        "a class not run before the fix", Result(t, "passes", "not-run").outcome == "inconclusive"
    )
    expect("a non-fix is not checked", verdict(False, []) == "not-a-fix")
    expect("a fix without tests", verdict(True, []) == "no-test")
    expect(
        "one class failing before the fix is enough",
        verdict(True, [Result(t, "passes", "passes"), Result(t, "passes", "fails")])
        == "fails-before",
    )
    expect(
        "only classes passing before the fix",
        verdict(True, [Result(t, "passes", "passes")]) == "passes-before",
    )
    expect(
        "a class that fails at the head proves nothing",
        verdict(True, [Result(t, "fails", "not-run")]) == "inconclusive",
    )

    with tempfile.TemporaryDirectory() as tmp:
        repo = Path(tmp) / "repo"
        repo.mkdir()
        git("init", "-q", "-b", "main", cwd=repo)
        git("config", "user.email", "selftest@example.test", cwd=repo)
        git("config", "user.name", "selftest", cwd=repo)
        git("config", "commit.gpgsign", "false", cwd=repo)
        main_file = repo / "m" / "src" / "main" / "java" / "A.java"
        main_file.parent.mkdir(parents=True)
        main_file.write_text("old", "utf-8")
        old_test = repo / "m" / "src" / "test" / "java" / "OldTest.java"
        old_test.parent.mkdir(parents=True)
        old_test.write_text("old test", "utf-8")
        git("add", "-A", cwd=repo)
        git("commit", "-q", "-m", "base", cwd=repo)
        base = git("rev-parse", "HEAD", cwd=repo).strip()
        main_file.write_text("fixed", "utf-8")
        (repo / "m" / "src" / "main" / "java" / "New.java").write_text("new", "utf-8")
        old_test.write_text("changed test", "utf-8")
        test_file = repo / "m" / "src" / "test" / "java" / "ATest.java"
        test_file.write_text("test", "utf-8")
        git("add", "-A", cwd=repo)
        git("commit", "-q", "-m", "fix", cwd=repo)
        head = git("rev-parse", "HEAD", cwd=repo).strip()
        diff = parse_changes(git("diff", "--name-status", "--no-renames", base, head, cwd=repo))
        tree = Path(tmp) / "tree"
        add_tree(head, tree, repo)
        revert_to_base(tree, base, diff)
        expect(
            "the scratch tree holds the old production file",
            (tree / "m/src/main/java/A.java").read_text("utf-8") == "old",
        )
        expect(
            "the scratch tree drops the file the fix added",
            not (tree / "m/src/main/java/New.java").exists(),
        )
        expect(
            "the scratch tree keeps the new test",
            (tree / "m/src/test/java/ATest.java").read_text("utf-8") == "test",
        )
        aside = ["m/src/test/java/ATest.java", "m/src/test/java/OldTest.java"]
        set_aside(tree, aside, base, diff)
        expect(
            "setting aside drops an added test class",
            not (tree / "m/src/test/java/ATest.java").exists(),
        )
        expect(
            "setting aside returns a changed test class to the merge base",
            (tree / "m/src/test/java/OldTest.java").read_text("utf-8") == "old test",
        )
        git("checkout", head, "--", *aside, cwd=tree)
        expect(
            "checking the head out puts both back",
            (tree / "m/src/test/java/ATest.java").read_text("utf-8") == "test"
            and (tree / "m/src/test/java/OldTest.java").read_text("utf-8") == "changed test",
        )
        git("worktree", "remove", "--force", str(tree), cwd=repo)
        expect("the scratch tree is removed", not tree.exists())
        shutil.rmtree(repo, ignore_errors=True)

    print("selftest: FAILED" if failures else "selftest: passed")
    return 1 if failures else 0


def main(argv: list[str]) -> int:
    """Parse the arguments and run the check or its self-test.

    :param argv: the command-line arguments.
    :return: the exit code.
    """
    if "--selftest" in argv:
        return selftest()
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--base", required=True, help="the pull request's base commit")
    parser.add_argument("--head", required=True, help="the pull request's head commit")
    parser.add_argument("--title", required=True, help="the pull request's title")
    parser.add_argument("--scratch", help="an empty directory for the two scratch worktrees")
    parser.add_argument("--detect", action="store_true", help="only say whether it is a fix")
    parser.add_argument(
        "--include-context",
        action="store_true",
        help="also run the classes that start a Spring Boot context or a container",
    )
    parser.add_argument(
        "--enforce", action="store_true", help="exit 1 when every test passes before the fix"
    )
    return run(parser.parse_args(argv), REPO)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
