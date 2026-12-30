#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Exercise the main build's task limit on cold and reused Gradle configuration graphs."""

from __future__ import annotations

import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WRAPPER = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")

PROJECT = """
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

abstract class Probe extends DefaultTask {
    private static final AtomicInteger active = new AtomicInteger()
    private static final CountDownLatch overlap = new CountDownLatch(1)

    @TaskAction
    void probe() {
        if (active.incrementAndGet() > 1) {
            overlap.countDown()
        }
        try {
            if (overlap.await(1, TimeUnit.SECONDS)) {
                throw new GradleException('Independent project tasks overlapped')
            }
        } finally {
            active.decrementAndGet()
        }
        logger.lifecycle("Finished " + path)
    }
}

subprojects {
    tasks.register('probe', Probe)
}
"""


class MainCacheTest(unittest.TestCase):
    def test_project_tasks_do_not_overlap_on_either_graph(self):
        with tempfile.TemporaryDirectory() as directory:
            project = Path(directory)
            for name in ("left", "right"):
                (project / name).mkdir()
            (project / "settings.gradle").write_text("include 'left', 'right'\n", encoding="utf-8")
            (project / "build.gradle").write_text(PROJECT, encoding="utf-8")
            for outcome in ("stored", "reused"):
                with self.subTest(cache=outcome):
                    result = subprocess.run(
                        [
                            str(WRAPPER),
                            "-p",
                            directory,
                            "probe",
                            "--offline",
                            "--configuration-cache",
                            "--no-parallel",
                            "--max-workers=2",
                            "--init-script",
                            str(ROOT / ".github/scripts/main-cache.init.gradle.kts"),
                            "--console=plain",
                        ],
                        cwd=ROOT,
                        capture_output=True,
                        text=True,
                        check=False,
                        timeout=180,
                    )
                    self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
                    for name in ("left", "right"):
                        self.assertIn(f"Finished :{name}:probe", result.stdout)
                    self.assertIn(f"Configuration cache entry {outcome}", result.stdout)


if __name__ == "__main__":
    unittest.main()
