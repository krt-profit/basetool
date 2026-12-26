#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when the promtool alert-rule unit tests outgrow their time budget in CI.

``promtool test rules`` evaluates every rule its ``rule_files`` load once per
``evaluation_interval``, from the start of each test group up to its latest ``eval_time``, which
counts from the group's ``start_timestamp``. A test file therefore costs

    sum over its groups of (latest eval_time // evaluation_interval + 1) * rules loaded

rule evaluations, and the run time of the unit-test step follows their sum over all files
(REQ-OPS-069, ADR-0434). The check fails above ``BUDGET`` and names the costliest files.

Usage:
    python scripts/check-promtool-test-cost.py [--tests-dir DIR] [--top N]

Exits 0 inside the budget, 1 over it and 2 when a test or rule file cannot be read.
"""

from __future__ import annotations

import argparse
import glob
import os
import re
import sys
from dataclasses import dataclass
from functools import cache
from pathlib import Path

import yaml

# Rule evaluations of all test files together; ADR-0434 derives it from the job limit.
BUDGET = 12_000_000

DEFAULT_INTERVAL = "1m"
DEFAULT_TESTS_DIR = Path(__file__).resolve().parent.parent / "monitoring" / "prometheus" / "tests"
TEST_FILE_GLOB = "*_test.yml"

UNIT_MS = {
    "y": 365 * 86_400_000,
    "w": 7 * 86_400_000,
    "d": 86_400_000,
    "h": 3_600_000,
    "m": 60_000,
    "s": 1_000,
    "ms": 1,
}
# Prometheus duration syntax; "ms" precedes "m" so that "5ms" is not read as minutes.
DURATION = re.compile(r"(?:\d+(?:ms|y|w|d|h|m|s))+")
DURATION_PART = re.compile(r"(\d+)(ms|y|w|d|h|m|s)")

HINT = (
    "Raise evaluation_interval in the costliest files to a value that divides every eval_time "
    "in the file and the for: of each alert it tests, and give every test group its own "
    "interval:, or shorten their timelines (monitoring/README.md, 'What a rule test costs')."
)


class CostError(Exception):
    """A test or rule file the cost cannot be computed from."""


@dataclass(frozen=True)
class FileCost:
    """The rule evaluations one test file costs and the figures they come from.

    Attributes:
        path: The test file.
        steps: Evaluation steps over all its test groups.
        rules: Rules its ``rule_files`` load.
        interval_ms: Its ``evaluation_interval`` in milliseconds.
    """

    path: Path
    steps: int
    rules: int
    interval_ms: int

    @property
    def evaluations(self) -> int:
        """Rule evaluations promtool runs for this file."""
        return self.steps * self.rules


def parse_duration_ms(value: object, where: str) -> int:
    """Parse a Prometheus duration such as ``90m`` or ``1h30m`` into milliseconds.

    Args:
        value: The YAML value; a bare ``0`` is accepted as YAML reads it, an integer.
        where: The file and key named in the error.

    Returns:
        The duration in milliseconds.

    Raises:
        CostError: The value is not a Prometheus duration.
    """
    text = str(value).strip()
    if text == "0":
        return 0
    if not DURATION.fullmatch(text):
        raise CostError(f"{where}: cannot parse duration {value!r}")
    return sum(int(n) * UNIT_MS[unit] for n, unit in DURATION_PART.findall(text))


def format_duration(ms: int) -> str:
    """Render milliseconds in the largest Prometheus unit that divides them, e.g. ``15m``."""
    for unit, size in UNIT_MS.items():
        if ms and ms % size == 0:
            return f"{ms // size}{unit}"
    return "0s"


def load_yaml(path: Path) -> dict:
    """Read one YAML mapping, empty for an empty file.

    Raises:
        CostError: The file is missing, is not YAML or is not a mapping.
    """
    try:
        data = yaml.safe_load(path.read_text(encoding="utf-8"))
    except (OSError, yaml.YAMLError) as e:
        raise CostError(f"{path}: cannot read: {e}") from e
    if data is None:
        return {}
    if not isinstance(data, dict):
        raise CostError(f"{path}: expected a YAML mapping")
    return data


@cache
def count_rules(rule_file: Path) -> int:
    """Count the alerting and recording rules of every group in one rule file."""
    groups = load_yaml(rule_file).get("groups") or []
    return sum(len(group.get("rules") or []) for group in groups)


def rule_paths(test_file: Path, patterns: list[str]) -> list[Path]:
    """Resolve ``rule_files`` the way promtool does: globs, relative to the test file.

    Raises:
        CostError: An entry matches no file.
    """
    paths = []
    for pattern in patterns:
        matches = sorted(glob.glob(os.path.join(test_file.parent, pattern)))
        if not matches:
            raise CostError(f"{test_file}: rule_files entry {pattern!r} matches no file")
        paths.extend(Path(m).resolve() for m in matches)
    return paths


def group_steps(test_file: Path, index: int, group: dict, interval_ms: int) -> int:
    """Count the evaluation steps of one test group, from its start to its latest ``eval_time``."""
    where = f"{test_file} tests[{index}]"
    cases = (group.get("alert_rule_test") or []) + (group.get("promql_expr_test") or [])
    latest = max((parse_duration_ms(c.get("eval_time"), where) for c in cases), default=0)
    return latest // interval_ms + 1


def file_cost(test_file: Path) -> FileCost:
    """Compute what one promtool test file costs.

    Raises:
        CostError: The file, a rule file or a duration in it cannot be read.
    """
    doc = load_yaml(test_file)
    interval_value = doc.get("evaluation_interval", DEFAULT_INTERVAL)
    interval_ms = parse_duration_ms(interval_value, f"{test_file} evaluation_interval")
    if interval_ms <= 0:
        raise CostError(f"{test_file}: evaluation_interval must be positive")
    rules = sum(count_rules(p) for p in rule_paths(test_file, doc.get("rule_files") or []))
    groups = doc.get("tests") or []
    steps = sum(group_steps(test_file, i, g, interval_ms) for i, g in enumerate(groups))
    return FileCost(test_file, steps, rules, interval_ms)


def describe(cost: FileCost, total: int) -> str:
    """One report line: evaluations, share of the total and the figures behind them."""
    share = cost.evaluations / total if total else 0
    return (
        f"  {cost.evaluations:>12,}  {share:6.1%}  {cost.path.name}  ({cost.steps:,} steps x "
        f"{cost.rules} rules, evaluation_interval {format_duration(cost.interval_ms)})"
    )


def main(argv: list[str] | None = None) -> int:
    """Sum the cost of every test file, print it and compare it with the budget."""
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--tests-dir", type=Path, default=DEFAULT_TESTS_DIR)
    parser.add_argument("--top", type=int, default=10, help="costliest files to list")
    args = parser.parse_args(argv)

    test_files = sorted(args.tests_dir.glob(TEST_FILE_GLOB))
    if not test_files:
        print(f"ERROR: no {TEST_FILE_GLOB} under {args.tests_dir}; this check checked nothing")
        return 2
    try:
        costs = sorted((file_cost(f) for f in test_files), key=lambda c: -c.evaluations)
    except CostError as e:
        print(f"ERROR: {e}")
        return 2

    total = sum(c.evaluations for c in costs)
    verdict = "inside" if total <= BUDGET else "OVER"
    print(
        f"promtool unit tests: {len(costs)} files cost {total:,} rule evaluations, "
        f"{total / BUDGET:.0%} of the budget of {BUDGET:,} ({verdict})."
    )
    print("Costliest files:")
    for cost in costs[: args.top]:
        print(describe(cost, total))
    if total > BUDGET:
        print(f"FAIL: the alert rule unit tests are over the budget. {HINT}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
