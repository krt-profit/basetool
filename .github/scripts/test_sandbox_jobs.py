#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Check the read-only sandbox and publishing jobs against their event contract."""

from __future__ import annotations

import unittest
from pathlib import Path

import sandbox_image_plan
import yaml

GITHUB = Path(__file__).resolve().parents[1]
PUBLISH = (
    "(github.event_name == 'push' || github.event_name == 'workflow_dispatch') "
    "&& github.ref_protected && (github.ref == 'refs/heads/main' || github.ref_type == 'tag')"
)
CHECK = (
    "github.event_name == 'pull_request' || "
    "(github.ref != 'refs/heads/main' && github.ref_type != 'tag')"
)
CHECK_ACTION = "./.github/actions/check-sandbox-image"


class SandboxJobTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        path = GITHUB / "workflows/sandbox-images.yml"
        cls.workflow = yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
        cls.jobs = cls.workflow["jobs"]

    def test_only_protected_main_or_verified_release_can_write_packages(self):
        self.assertEqual(self.workflow["permissions"], {})
        self.assertEqual(set(self.workflow["on"]), {"pull_request", "workflow_dispatch", "push"})
        for name, job in self.jobs.items():
            with self.subTest(job=name):
                permissions = job["permissions"]
                if name in {"build", "publish"}:
                    self.assertEqual(permissions["packages"], "write")
                    self.assertEqual(job["if"], PUBLISH)
                else:
                    self.assertTrue(all(access == "read" for access in permissions.values()))
        self.assertEqual(self.jobs["build"]["needs"], ["ref-guard", "plan"])
        self.assertEqual(self.jobs["publish"]["needs"], ["ref-guard", "build"])

    def test_base_proposal_exercises_each_affected_sandbox(self):
        apps = ["backend", "frontend", "ingest"]
        dockerfile = "docker/app/Dockerfile"
        proposal = ["docker/base-images.json", dockerfile, "docker/keycloak-server/Dockerfile"]
        for changed, images in (
            ([dockerfile], apps),
            (["healthcheck/src/main.rs"], apps),
            (proposal, [*apps, "keycloak"]),
        ):
            with self.subTest(files=changed):
                rows = sandbox_image_plan.plan(changed)
                self.assertEqual(
                    [(row["image"], row["arch"]) for row in rows],
                    [(name, "amd64") for name in images],
                )
        self.assertIn("docker/app/**", self.workflow["on"]["pull_request"]["paths"])
        for event in ("pull_request", "push"):
            self.assertIn("healthcheck/**", self.workflow["on"][event]["paths"])

    def test_internal_and_fork_pull_requests_run_the_same_checks_without_login(self):
        check = self.jobs["check"]
        self.assertEqual(check["if"], CHECK)
        self.assertEqual(check["permissions"], {"contents": "read"})
        self.assertEqual(check["strategy"], self.jobs["build"]["strategy"])
        self.assertEqual(check["needs"], ["ref-guard", "plan"])
        self.assertEqual(check["steps"], self.jobs["build"]["steps"][:2])
        checkout, verify = check["steps"]
        self.assertTrue(checkout["uses"].startswith("actions/checkout@"))
        self.assertEqual(checkout["with"]["persist-credentials"], "false")
        self.assertEqual(verify["uses"], CHECK_ACTION)
        self.assertNotIn("if", verify)
        for event in ("pull_request", "push"):
            self.assertIn(CHECK_ACTION[2:] + "/**", self.workflow["on"][event]["paths"])


if __name__ == "__main__":
    unittest.main()
