#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Check frontend test cache hits and invalidation against real Spring Boot archives."""

from __future__ import annotations

import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
WRAPPER = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
EXTRA_JAR = "unlisted-cache-probe-1.0.jar"
INIT = """
def scratch = new File(System.getProperty("archiveProbe"))
settingsEvaluated { settings ->
    settings.buildCache.local.directory = new File(scratch, "cache")
}
gradle.beforeProject { project ->
    if (project.path == ":frontend") {
        project.layout.buildDirectory.set(new File(scratch, "frontend"))
        project.tasks.configureEach { task ->
            if (task.name == "bootJar") {
                task.from(new File(scratch, "overlay"))
                if (Boolean.getBoolean("omitLibrary")) {
                    task.exclude("**/spring-boot-?.*.jar")
                }
            }
        }
    }
}
"""


def run_test(work: Path, version: str, *, omit: bool = False) -> subprocess.CompletedProcess[str]:
    """Run the real license assertion with separate build products and a local task cache."""
    return subprocess.run(
        [
            str(WRAPPER),
            f"-DarchiveProbe={work.as_posix()}",
            f"-PappVersion={version}",
            f"-DomitLibrary={str(omit).lower()}",
            "--init-script",
            str(work / "probe.gradle"),
            "--configuration-cache",
            "--build-cache",
            "--console=plain",
            "--max-workers=2",
            ":frontend:cleanTest",
            ":frontend:test",
            "--tests",
            "*OssLicenseCatalogTest",
        ],
        cwd=ROOT,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        check=False,
        timeout=900,
    )


def archive_contents(work: Path) -> tuple[bytes, list[str]]:
    """Read the actual build metadata and the complete library name list."""
    [jar] = (work / "frontend/libs").glob("*.jar")
    with ZipFile(jar) as archive:
        return archive.read("META-INF/build-info.properties"), sorted(
            name
            for name in archive.namelist()
            if name.startswith("BOOT-INF/lib/") and name.endswith(".jar")
        )


class FrontendArchiveCacheTest(unittest.TestCase):
    def assert_license_failure(
        self, work: Path, result: subprocess.CompletedProcess[str], *messages: str
    ) -> None:
        self.assertNotEqual(result.returncode, 0, result.stdout)
        [report] = (work / "frontend/test-results/test").glob("TEST-*OssLicenseCatalogTest.xml")
        failure = report.read_text(encoding="utf-8")
        for message in messages:
            self.assertIn(message, failure)

    def test_only_the_packaged_libraries_affect_the_archive_input(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "probe.gradle").write_text(INIT, encoding="utf-8")
            overlay = work / "overlay"
            overlay.mkdir()
            first = run_test(work, "1.2.3")
            self.assertEqual(first.returncode, 0, first.stdout)
            self.assertIn("> Task :frontend:test\n", first.stdout)
            metadata, libraries = archive_contents(work)
            self.assertTrue(libraries)

            version = "1.2.4"
            second = run_test(work, version)
            self.assertEqual(second.returncode, 0, second.stdout)
            updated, same_libraries = archive_contents(work)
            self.assertIn(f"build.version={version}".encode(), updated)
            self.assertNotEqual(metadata, updated)
            self.assertEqual(libraries, same_libraries)
            self.assertIn("> Task :frontend:test FROM-CACHE", second.stdout)

            replay = run_test(work, version)
            self.assertEqual(replay.returncode, 0, replay.stdout)
            self.assertIn("Configuration cache entry reused", replay.stdout)
            self.assertIn("> Task :frontend:test FROM-CACHE", replay.stdout)

            library = overlay / "BOOT-INF/lib" / EXTRA_JAR
            library.parent.mkdir(parents=True)
            with ZipFile(library, "w") as archive:
                archive.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n")
            self.assert_license_failure(
                work,
                run_test(work, version),
                "jars in BOOT-INF/lib that no frontend row names",
                EXTRA_JAR,
            )
            library.unlink()
            self.assert_license_failure(
                work,
                run_test(work, version, omit=True),
                "frontend rows with no jar in BOOT-INF/lib",
            )


if __name__ == "__main__":
    unittest.main()
