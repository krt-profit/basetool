#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Check the sole Gradle cache writer and the merge queue's artifact boundary."""

from __future__ import annotations

import unittest
from pathlib import Path

import yaml
from check_ci_build_jobs import CHECKS_ACTION

GITHUB = Path(__file__).resolve().parents[1]
SETUP = "./.github/actions/setup-jdk-gradle"
CACHE_ACTIONS = {SETUP, "gradle/actions/setup-gradle", "gradle/actions/dependency-submission"}
KEY = "GRADLE_ENCRYPTION_KEY"
MERGE_GROUP = "${{ github.event_name == 'merge_group' }}"
WRITER = ("ci.yml", "main")


def load(path: Path) -> dict:
    """Load scalars as strings, including the workflow's on key."""
    return yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)


class GradleCacheTest(unittest.TestCase):
    def test_only_main_push_can_save_the_shared_cache_or_receive_the_key(self):
        main = load(GITHUB / "workflows/ci.yml")
        self.assertEqual(main["on"]["push"], {"branches": ["main"]})
        seen = []
        for path in (GITHUB / "workflows").glob("*.y*ml"):
            workflow = load(path)
            expected = 1 if path.name == WRITER[0] else 0
            with self.subTest(workflow=path.name):
                self.assertEqual(str(workflow).upper().count(KEY), expected)
            for name, job in workflow["jobs"].items():
                for step in job.get("steps", []):
                    uses = step.get("uses", "")
                    if uses.partition("@")[0] not in CACHE_ACTIONS:
                        continue
                    identity = (path.name, name)
                    with self.subTest(job=identity):
                        options = step.get("with", {})
                        if identity == WRITER:
                            self.assertEqual(uses, SETUP)
                            self.assertEqual(options["cache-read-only"], "false")
                            self.assertEqual(
                                options["cache-encryption-key"],
                                "${{ secrets.GRADLE_ENCRYPTION_KEY }}",
                            )
                            seen.append(identity)
                        else:
                            self.assertNotIn("cache-encryption-key", options)
                            default = "true" if uses == SETUP else None
                            self.assertEqual(options.get("cache-read-only", default), "true")
        self.assertEqual(seen, [WRITER])

    def test_wrapper_defaults_to_read_only_without_a_key(self):
        setup = load(GITHUB / "actions/setup-jdk-gradle/action.yml")
        self.assertEqual(setup["inputs"]["cache-read-only"]["default"], "true")
        self.assertEqual(setup["inputs"]["cache-encryption-key"]["default"], "")
        [gradle] = [
            step for step in setup["runs"]["steps"] if step["uses"].startswith("gradle/actions/")
        ]
        for option in ("cache-read-only", "cache-encryption-key", "cache-disabled"):
            self.assertEqual(gradle["with"][option], "${{ inputs." + option + " }}")

    def test_only_merge_group_hands_off_and_only_main_takes_over(self):
        jobs = load(GITHUB / "workflows/ci.yml")["jobs"]
        for name in ("backend", "remainder", "coverage", "main"):
            with self.subTest(job=name):
                [checks] = [
                    step for step in jobs[name]["steps"] if step.get("uses") == CHECKS_ACTION
                ]
                options = checks["with"]
                if name == "main":
                    self.assertNotIn("hand-over-build-cache", options)
                    self.assertEqual(options["take-over-build-cache"], "true")
                    self.assertEqual(jobs[name]["permissions"]["actions"], "read")
                else:
                    self.assertEqual(options["hand-over-build-cache"], MERGE_GROUP)
                    self.assertNotIn("take-over-build-cache", options)


if __name__ == "__main__":
    unittest.main()
