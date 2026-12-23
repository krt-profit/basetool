#!/usr/bin/env python3
"""Fail when a leg of the E2E matrix leaves part of the suite or a device class unrun.

``e2e.yml`` selects one of two ``include`` lists, one for pull requests and one for the nightly and
manual runs. This gate holds them to REQ-OPS-066:

* every engine has a leg for each shard ``1..shards`` exactly once, in both lists;
* the nightly list runs the whole suite (no ``tag``) on every device class on all three engines;
* the pull-request list does so on Chromium, and restricts the other engines to the classes tagged
  ``browser-sensitive`` and to device classes ``TouchClassLayoutE2eTest`` declares (REQ-UI-009);
* the run step passes every value of the leg to ``e2eTest``.

Usage: ``check_e2e_matrix.py [--selftest]``. Exit 1 on a problem.
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
WORKFLOW = REPO / ".github" / "workflows" / "e2e.yml"
SUITE = REPO / "frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e"
SWEEP = SUITE / "TouchClassLayoutE2eTest.java"

ENGINES = ("chromium", "firefox", "webkit")
FULL_ENGINE = "chromium"
SENSITIVE_TAG = "browser-sensitive"
LEG_KEYS = {"browser", "shard", "shards", "tag", "layout-devices"}

MATRIX = re.compile(
    r"include:\s*>-\s*\$\{\{\s*fromJSON\(\s*github\.event_name == 'pull_request'\s*&&\s*"
    r"'(?P<pr>\[[^']*\])'\s*\|\|\s*'(?P<full>\[[^']*\])'\s*\)\s*\}\}"
)
RUN_ARGUMENTS = {
    "BROWSER: ${{ matrix.browser }}": '-Pe2e.browser="$BROWSER"',
    "SHARD: ${{ matrix.shard }}/${{ matrix.shards }}": '-Pe2e.shard="$SHARD"',
    "TAG: ${{ matrix.tag }}": '-Pe2e.tag="$TAG"',
    "LAYOUT_DEVICES: ${{ matrix.layout-devices }}": '-Pe2e.layoutDevices="$LAYOUT_DEVICES"',
}
DEVICE_DECLARATION = re.compile(r"\bDEVICE_CLASSES\s*=\s*List\.of\((?P<entries>[^;]*)\)\s*;")
VIEWPORT = r"new\s+Viewport\(\s*([1-9][0-9]*)\s*,\s*([1-9][0-9]*)\s*\)"
VIEWPORT_LIST = re.compile(rf"\s*{VIEWPORT}(?:\s*,\s*{VIEWPORT})*\s*")


def workflow_legs(text: str) -> tuple[list[dict], list[dict]]:
    """Return the pull-request and the full ``include`` list of the workflow."""
    match = MATRIX.search(text)
    if not match:
        raise SystemExit(
            "FAIL: no `include: >- ${{ fromJSON(github.event_name == 'pull_request' && '[...]' || "
            "'[...]') }}` matrix in .github/workflows/e2e.yml"
        )
    return json.loads(match.group("pr")), json.loads(match.group("full"))


def sweep_devices(text: str) -> list[str]:
    """Return ``DEVICE_CLASSES`` as WxH strings in declaration order."""
    declaration = DEVICE_DECLARATION.search(text)
    if not declaration or not VIEWPORT_LIST.fullmatch(declaration.group("entries")):
        raise SystemExit(
            "FAIL: TouchClassLayoutE2eTest.java needs a DEVICE_CLASSES List.of declaration that "
            "holds only literal Viewport(width, height) entries"
        )
    return [
        f"{width}x{height}" for width, height in re.findall(VIEWPORT, declaration.group("entries"))
    ]


def leg_problems(name: str, legs: list[dict]) -> list[str]:
    """Return every engine whose legs do not run each of its shards exactly once."""
    malformed = [leg for leg in legs if set(leg) != LEG_KEYS]
    if malformed:
        return [f"{name}: a leg needs exactly the keys {sorted(LEG_KEYS)}, got {malformed}"]
    problems = [
        f"{name}: unknown engine {browser}"
        for browser in sorted({leg["browser"] for leg in legs} - set(ENGINES))
    ]
    for engine in ENGINES:
        own = [leg for leg in legs if leg["browser"] == engine]
        totals = {leg["shards"] for leg in own}
        if not own:
            problems.append(f"{name}: {engine} has no leg")
        elif len(totals) != 1 or sorted(leg["shard"] for leg in own) != list(
            range(1, max(totals) + 1)
        ):
            problems.append(
                f"{name}: the legs of {engine} do not run every shard once, so part of the suite "
                f"never runs or runs twice: {[(leg['shard'], leg['shards']) for leg in own]}"
            )
        if len({(leg["tag"], leg["layout-devices"]) for leg in own}) > 1:
            problems.append(f"{name}: the shards of {engine} select different tests")
    return problems


def selection_problems(name: str, legs: list[dict], devices: list[str]) -> list[str]:
    """Return every leg whose test or device selection breaks the rule of its list."""
    problems = []
    for leg in legs:
        where = f"{name}: {leg['browser']} shard {leg['shard']}"
        reduced = name == "pull request" and leg["browser"] != FULL_ENGINE
        if leg["tag"] != (SENSITIVE_TAG if reduced else ""):
            problems.append(f"{where} runs tag {leg['tag']!r}")
        selected = [device for device in leg["layout-devices"].split(",") if device]
        unknown = [device for device in selected if device not in devices]
        if unknown:
            problems.append(f"{where} names device classes the sweep does not declare: {unknown}")
        if selected and not reduced:
            problems.append(f"{where} measures only {selected}, not every device class")
    return problems


def run_step_problems(text: str) -> list[str]:
    """Return every leg value the run step does not hand to ``e2eTest``."""
    return [
        f"the run step does not pass {argument} from `{variable}`"
        for variable, argument in RUN_ARGUMENTS.items()
        if variable not in text or argument not in text
    ]


def check(workflow: str, devices: list[str]) -> list[str]:
    """Return every problem of the workflow; empty means the matrix is whole."""
    problems = run_step_problems(workflow)
    for name, legs in zip(("pull request", "nightly"), workflow_legs(workflow), strict=True):
        shape = leg_problems(name, legs)
        problems += shape or selection_problems(name, legs, devices)
    return problems


def tagged_classes(suite: Path) -> int:
    """Count the test sources that carry the browser-sensitive tag."""
    return sum(
        f'@Tag("{SENSITIVE_TAG}")' in path.read_text(encoding="utf-8")
        for path in suite.glob("*.java")
    )


def _leg(browser: str, shard: int, shards: int, tag: str = "", devices: str = "") -> dict:
    """Build one leg for the self-test."""
    return {
        "browser": browser,
        "shard": shard,
        "shards": shards,
        "tag": tag,
        "layout-devices": devices,
    }


def _workflow(pr: list[dict], full: list[dict]) -> str:
    """Render the parts of a workflow the check reads."""
    lines = [f"{variable}\n{argument}" for variable, argument in RUN_ARGUMENTS.items()]
    return (
        "include: >-\n  ${{ fromJSON(github.event_name == 'pull_request' && '"
        + json.dumps(pr)
        + "' || '"
        + json.dumps(full)
        + "') }}\n"
        + "\n".join(lines)
    )


def selftest() -> int:
    """Check a whole matrix and each way to break it; return the exit code."""
    devices = ["375x812", "1600x900"]
    full = [_leg(engine, shard, 2) for engine in ENGINES for shard in (1, 2)]
    pr = [
        _leg("chromium", 1, 2),
        _leg("chromium", 2, 2),
        _leg("firefox", 1, 1, SENSITIVE_TAG, "375x812"),
        _leg("webkit", 1, 1, SENSITIVE_TAG, "375x812"),
    ]
    good = _workflow(pr, full)
    cases = [
        ("whole matrix", good, False),
        ("missing shard", _workflow(pr, full[1:]), True),
        ("shard run twice", _workflow(pr, [*full, full[0]]), True),
        ("engine missing nightly", _workflow(pr, full[:4]), True),
        ("engine missing on pull requests", _workflow(pr[:3], full), True),
        ("unknown engine", _workflow([*pr, _leg("edge", 1, 1)], full), True),
        (
            "nightly restricted to the tag",
            _workflow(pr, [*full[:4], *(_leg("webkit", s, 2, SENSITIVE_TAG) for s in (1, 2))]),
            True,
        ),
        (
            "nightly without a device class",
            _workflow(pr, [*full[:4], *(_leg("webkit", s, 2, "", "375x812") for s in (1, 2))]),
            True,
        ),
        (
            "Chromium restricted on pull requests",
            _workflow([_leg("chromium", 1, 1, SENSITIVE_TAG), *pr[2:]], full),
            True,
        ),
        (
            "undeclared device class",
            _workflow([*pr[:3], _leg("webkit", 1, 1, SENSITIVE_TAG, "1x1")], full),
            True,
        ),
        ("leg without a tag", _workflow([{"browser": "chromium"}, *pr], full), True),
        ("shard not passed", good.replace('-Pe2e.shard="$SHARD"', ""), True),
        ("tag not passed", good.replace('-Pe2e.tag="$TAG"', ""), True),
    ]
    failures = 0
    for name, workflow, expect_problems in cases:
        problems = check(workflow, devices)
        if bool(problems) != expect_problems:
            failures += 1
            print(f"SELFTEST FAIL: {name}: expected problems={expect_problems}, got {problems}")
    sample = "DEVICE_CLASSES = List.of(new Viewport(375, 812),\nnew Viewport(1180, 820));"
    if sweep_devices(sample) != ["375x812", "1180x820"]:
        failures += 1
        print("SELFTEST FAIL: the viewport declaration parsed incorrectly")
    for invalid in ("DEVICE_CLASSES = List.of();", "DEVICE_CLASSES = List.of(desktop());"):
        try:
            sweep_devices(invalid)
        except SystemExit:
            continue
        failures += 1
        print(f"SELFTEST FAIL: invalid declaration passed: {invalid}")
    print("selftest: FAILED" if failures else "selftest: ok")
    return 1 if failures else 0


def main() -> int:
    """Run the self-test or the real check, reporting each problem found."""
    if "--selftest" in sys.argv:
        return selftest()
    devices = sweep_devices(SWEEP.read_text(encoding="utf-8"))
    problems = check(WORKFLOW.read_text(encoding="utf-8"), devices)
    tagged = tagged_classes(SUITE)
    if tagged == 0:
        problems.append(
            f"no E2E class carries @Tag({SENSITIVE_TAG!r}), so the reduced legs run none"
        )
    if problems:
        print("FAIL: the E2E matrix leaves part of the suite unrun:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print(
        f"ok: every engine runs every shard; {len(devices)} device classes; "
        f"{tagged} classes hold browser-sensitive tests"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
