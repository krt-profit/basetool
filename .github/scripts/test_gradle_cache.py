#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Check the sole Gradle cache writer and the merge queue's artifact boundary."""

from __future__ import annotations

import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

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
    def test_only_numeric_counters_are_logged(self):
        from build_resources import sample

        with tempfile.TemporaryDirectory() as directory:
            proc = Path(directory)
            (proc / "meminfo").write_text(
                "MemAvailable: 480 kB\nSwapFree: invalid\nOther: 27 kB\n", encoding="ascii"
            )
            (proc / "vmstat").write_text("oom_kill 4\n", encoding="ascii")
            self.assertRegex(
                sample(70, proc),
                r"^elapsed_s=70 available_kib=480 swap_free_kib=-1 disk_free_kib=\d+ oom_kill=4$",
            )
            with patch("build_resources.shutil.disk_usage", side_effect=OSError):
                self.assertEqual(
                    sample(0, proc / "missing"),
                    "elapsed_s=0 available_kib=-1 swap_free_kib=-1 disk_free_kib=-1 oom_kill=-1",
                )

    def test_job_budgets(self):
        jobs = load(GITHUB / "workflows/ci.yml")["jobs"]
        expected = {"main": "120", "backend": "45", "remainder": "45", "coverage": "15"}
        self.assertEqual({name: jobs[name]["timeout-minutes"] for name in expected}, expected)

    def test_build_arguments_and_exit_status(self):
        jobs = load(GITHUB / "workflows/ci.yml")["jobs"]
        main_options = [
            "--no-parallel",
            "--max-workers=2",
            "--init-script",
            ".github/scripts/main-cache.init.gradle.kts",
        ]
        cases = [
            ("false", leg["tasks"], []) for leg in jobs["backend"]["strategy"]["matrix"]["include"]
        ]
        for job in ("main", "remainder", "coverage"):
            [step] = [step for step in jobs[job]["steps"] if step.get("uses") == CHECKS_ACTION]
            main = job == "main"
            cases.append(
                ("true" if main else "false", step["with"]["tasks"], main_options if main else [])
            )
        action = load(GITHUB / "actions/gradle-checks/action.yml")
        [build] = [step for step in action["runs"]["steps"] if "TASKS" in step.get("env", {})]
        self.assertEqual(action["inputs"]["take-over-build-cache"]["default"], "false")
        common = ["--continue", "--stacktrace", "--configuration-cache"]
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            sampler = work / ".github/scripts/build_resources.py"
            sampler.parent.mkdir(parents=True)
            sampler.write_text(
                "import signal\n"
                "from pathlib import Path\n"
                "signal.signal(signal.SIGTERM, signal.SIG_IGN)\n"
                "Path('started').touch()\n"
                "raise SystemExit(29)\n",
                encoding="utf-8",
            )
            wrapper = work / "gradlew"
            wrapper.write_text(
                "#!/bin/bash\n"
                'printf "%s\\n" "$@" > arguments\n'
                'if [[ "$MAIN_CACHE" == true ]]; then\n'
                "  until [[ -e started ]]; do (( SECONDS < 5 )) || exit 47; done\n"
                "fi\n"
                'exit "$RESULT"\n',
                encoding="utf-8",
            )
            wrapper.chmod(0o755)
            for main, tasks, extra in cases:
                for status in (0, 23):
                    with self.subTest(tasks=tasks, status=status):
                        result = subprocess.run(
                            [
                                "bash",
                                "--noprofile",
                                "--norc",
                                "-eo",
                                "pipefail",
                                "-c",
                                build["run"],
                            ],
                            cwd=work,
                            env={
                                "PATH": os.environ["PATH"],
                                "TASKS": tasks,
                                "MAIN_CACHE": main,
                                "RESULT": str(status),
                            },
                            check=False,
                            capture_output=True,
                            text=True,
                            timeout=15,
                        )
                        self.assertEqual(result.returncode, status)
                        self.assertEqual((work / "started").exists(), main == "true")
                        if main == "true":
                            self.assertIn("::warning::Resource sampling unavailable", result.stdout)
                            (work / "started").unlink()
                        args = (work / "arguments").read_text(encoding="utf-8").splitlines()
                        self.assertEqual(args, tasks.split() + extra + common)
                        (work / "arguments").unlink()
        self.assertEqual(build["env"]["MAIN_CACHE"], "${{ inputs.take-over-build-cache }}")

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
