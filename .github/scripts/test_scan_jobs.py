#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Exercise the Trivy jobs' upload permissions and the stable code-scanning categories."""

from __future__ import annotations

import json
import subprocess
import tempfile
import unittest
from pathlib import Path

import yaml

GITHUB = Path(__file__).resolve().parents[1]
PUBLISH = (
    "github.ref == 'refs/heads/main' && github.ref_protected "
    "&& (github.event_name == 'push' || github.event_name == 'schedule' "
    "|| github.event_name == 'workflow_dispatch')"
)
CHECK = "github.event_name == 'pull_request' || github.ref != 'refs/heads/main' || !github.ref_protected"
WRITERS = {"scan", "scan-runtime-image"}
KEYCLOAK = "ghcr.io/example/basetool-keycloak:stable"
POSTGRES = "docker.io/postgres:18-alpine@sha256:" + "a" * 64
BACKEND = "docker.io/postgres:19-alpine@sha256:" + "b" * 64


class ScanJobTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        path = GITHUB / "workflows/vulnerability-scan.yml"
        cls.workflow = yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
        cls.jobs = cls.workflow["jobs"]

    def test_only_protected_main_can_upload_or_retire(self):
        self.assertEqual(self.workflow["permissions"], {})
        self.assertEqual(
            set(self.workflow["on"]), {"pull_request", "workflow_dispatch", "push", "schedule"}
        )
        self.assertNotIn("PUBLISH_SARIF", self.workflow["env"])
        for name, job in self.jobs.items():
            with self.subTest(job=name):
                permissions = job["permissions"]
                if name in WRITERS:
                    self.assertEqual(job["if"], PUBLISH)
                    self.assertEqual(permissions["security-events"], "write")
                    if name == "scan":
                        self.assertEqual(job["env"]["PUBLISH_SARIF"], "true")
                elif name == "report":
                    self.assertIn("github.event_name == 'schedule'", job["if"])
                    self.assertTrue(WRITERS.issubset(job["needs"]))
                    self.assertEqual(permissions, {"contents": "read", "issues": "write"})
                else:
                    self.assertTrue(all(access == "read" for access in permissions.values()))
                    self.assertNotIn("PUBLISH_SARIF", job.get("env", {}))

    def test_internal_and_fork_pull_requests_scan_without_writing(self):
        for scan, validation in (("scan", "check"), ("scan-runtime-image", "check-runtime-image")):
            with self.subTest(job=validation):
                reader, writer = self.jobs[validation], self.jobs[scan]
                self.assertEqual(reader["if"], CHECK)
                self.assertEqual(reader["needs"], writer["needs"])
                self.assertEqual(reader.get("strategy"), writer.get("strategy"))
                self.assertEqual(reader["steps"], writer["steps"][: len(reader["steps"])])
                self.assertNotIn("upload-sarif", str(reader["steps"]))
        self.assertEqual(self.jobs["check"]["steps"], self.jobs["scan"]["steps"])
        self.assertEqual(len(self.jobs["check-runtime-image"]["steps"]), 3)

    def test_unprotected_main_keeps_read_only_scans_without_retirement(self):
        for name in ("check", "check-runtime-image"):
            self.assertIn("|| !github.ref_protected", self.jobs[name]["if"])
        self.assertIn("&& github.ref_protected", self.jobs["report"]["if"])
        listing = self.jobs["runtime-images"]["steps"][-1]["run"]
        self.assertEqual(listing.count("GITHUB_REF_PROTECTED"), 1)
        self.assertIn(
            'if [[ -n "$RETIRE_CATEGORIES" && ( "$GITHUB_REF" != refs/heads/main '
            '|| "$GITHUB_REF_PROTECTED" != true ) ]]; then',
            listing,
        )

    def test_every_dependency_list_is_scanned_even_after_a_finding(self):
        scans = [
            step
            for step in self.jobs["scan"]["steps"]
            if step.get("uses") == "./.github/actions/scan-dependencies"
        ]
        self.assertCountEqual(
            [step["with"]["target"] for step in scans],
            [
                "backend",
                "frontend",
                "ingest",
                "keycloak-spi",
                "healthcheck",
                "frontend-npm",
                "markdownlint-npm",
            ],
        )
        [probe] = [step["with"] for step in scans if step["with"]["target"] == "healthcheck"]
        self.assertEqual(probe["scan-type"], "fs")
        self.assertEqual(probe["scan-ref"], "healthcheck/Cargo.lock")
        for event in ("pull_request", "push"):
            self.assertIn(probe["scan-ref"], self.workflow["on"][event]["paths"])
        for step in scans:
            self.assertEqual(step["if"], "${{ !cancelled() }}")
        action = GITHUB / "actions/scan-dependencies/action.yml"
        trivy, upload = yaml.load(action.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)[
            "runs"
        ]["steps"]
        self.assertEqual(trivy["with"]["exit-code"], "1")
        self.assertIn("always() && env.PUBLISH_SARIF == 'true'", upload["if"])
        self.assertEqual(upload["with"]["category"], "trivy-deps-${{ inputs.target }}")

    def test_runtime_image_and_retirement_share_the_category(self):
        steps = self.jobs["scan-runtime-image"]["steps"]
        self.assertIn("matrix.image == ''", steps[-2]["if"])
        self.assertTrue(steps[-1]["uses"].startswith("github/codeql-action/upload-sarif@"))
        self.assertEqual(steps[-1]["with"]["category"], "trivy-image-${{ matrix.target }}")

    def list_images(self, units, retire="", error=None):
        """Run the workflow listing against isolated units with a published Keycloak image."""
        listing = self.jobs["runtime-images"]["steps"][-1]["run"]
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            directory = root / "quadlet/systemd"
            directory.mkdir(parents=True)
            for name, image in {"keycloak": KEYCLOAK, **units}.items():
                (directory / f"{name}.container").write_text(f"Image={image}\n", encoding="utf-8")
            output = root / "output"
            result = subprocess.run(
                ["bash", "-c", "docker() { return 0; }\n" + listing],
                cwd=root,
                env={
                    "GITHUB_REF": "refs/heads/main",
                    "GITHUB_REF_PROTECTED": "true",
                    "GITHUB_OUTPUT": str(output),
                    "RETIRE_CATEGORIES": retire,
                    "TMPDIR": folder,
                },
                capture_output=True,
                text=True,
                check=False,
            )
            if error:
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(error, result.stderr)
                self.assertFalse(output.exists())
                return
            self.assertEqual(result.returncode, 0, result.stderr)
            return json.loads(output.read_text(encoding="utf-8").removeprefix("images="))

    def test_postgres_scans_follow_the_unit_across_pin_changes(self):
        for backend in (BACKEND, POSTGRES.replace("a" * 64, "0" * 64)):
            with self.subTest(backend=backend):
                images = self.list_images({"db-keycloak": POSTGRES, "db-backend": backend})
                self.assertCountEqual(
                    images,
                    [
                        {"image": KEYCLOAK, "target": "basetool-keycloak"},
                        {"image": POSTGRES, "target": "postgres"},
                        {"image": backend, "target": "postgres-backend"},
                    ],
                )

    def test_postgres_retirement_requires_a_shared_pin(self):
        units = {"db-keycloak": POSTGRES, "db-backend": BACKEND}
        for category in ("trivy-image-postgres", "trivy-image-postgres-backend"):
            with self.subTest(category=category):
                self.list_images(units, category, "category of a pinned image")
        units["db-backend"] = POSTGRES
        self.assertCountEqual(
            self.list_images(units, "trivy-image-postgres-backend"),
            [
                {"image": KEYCLOAK, "target": "basetool-keycloak"},
                {"image": POSTGRES, "target": "postgres"},
                {"image": "", "target": "postgres-backend"},
            ],
        )

    def test_other_colliding_pins_fail_listing(self):
        pair = {"db-keycloak": POSTGRES, "db-backend": BACKEND}
        for units in (
            {**pair, "third": POSTGRES.replace("18", "17")},
            {**pair, "other": POSTGRES.replace("postgres:", "postgres-backend:")},
            {"db-backend": BACKEND, "other": POSTGRES},
            {**pair, "db-backend": BACKEND.replace("docker.io", "example.org")},
            {name: image.replace("postgres", "redis") for name, image in pair.items()},
        ):
            with self.subTest(units=units):
                self.list_images(units, error="would share the code-scanning category")


if __name__ == "__main__":
    unittest.main()
