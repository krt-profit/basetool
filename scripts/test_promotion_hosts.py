#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Exercise the stable promotion's host confirmations without contacting a registry."""

import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path
from typing import NamedTuple

import yaml

WORKFLOW = Path(__file__).resolve().parents[1] / ".github/workflows/promote.yml"
RELEASE = "1.31.0"
STABLE_HASH = "a" * 64
CHANGED_HASH = "b" * 64

FIXTURES = """
docker() {
  case "$1" in
    create) [[ -n "${TARGET_HASH:-}" ]] && echo "$2" ;;
    cp)
      if [[ "$2" = "$IMAGE:stable:/config/host-scripts.sha256" ]]; then
        echo "$STABLE_HASH  deploy.sh" > "$3"
        if [[ "${REMOVAL:-}" == "true" ]]; then
          echo "$STABLE_HASH  lib/retired.sh" >> "$3"
        fi
      elif [[ "$2" = "$IMAGE@$DIGEST:/config/host-scripts.sha256" ]]; then
        echo "$TARGET_HASH  deploy.sh" > "$3"
      else
        return 1
      fi ;;
    rm) return 0 ;;
    *) return 1 ;;
  esac
}
jq() { :; }
"""


class StepResult(NamedTuple):
    """Keep the two GitHub records separate from the step log."""

    output: str
    summary: str
    log: str


class PromotionHosts(unittest.TestCase):
    """Run the actual input, manifest and approval steps with local config image fixtures."""

    @classmethod
    def setUpClass(cls):
        """Read the workflow and preserve the spelling of the dispatch inputs."""
        workflow = yaml.load(WORKFLOW.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
        cls.inputs = workflow["on"]["workflow_dispatch"]["inputs"]
        cls.jobs = workflow["jobs"]
        cls.validation = cls.jobs["validate-inputs"]["steps"][-1]
        cls.comparison = cls.jobs["host-scripts"]["steps"][-1]
        cls.approval = cls.jobs["approve"]["steps"][0]

    def test_explicit_confirmation_before_resolution(self):
        """Require the opt-in and pass its validated scope to both records."""
        inactive = self.inputs["testing_inactive_1_31_0"]
        self.assertEqual(inactive["type"], "boolean")
        self.assertEqual(inactive["default"], "false")
        self.assertEqual(self.jobs["resolve"]["needs"], "validate-inputs")
        self.assertNotIn("if", self.validation)
        self.assertEqual(self.validation["env"]["VERSION"], "${{ inputs.version }}")
        self.assertEqual(
            self.validation["env"]["CONFIRMED"], "${{ inputs.host_scripts_installed }}"
        )
        self.assertEqual(
            self.validation["env"]["TESTING_INACTIVE"], "${{ inputs.testing_inactive_1_31_0 }}"
        )
        self.assertEqual(
            self.jobs["validate-inputs"]["outputs"]["host_confirmation"],
            "${{ steps.hosts.outputs.confirmation }}",
        )
        self.assertEqual(self.validation["id"], "hosts")
        self.assertEqual(
            self.comparison["env"]["TESTING_INACTIVE"], self.validation["env"]["TESTING_INACTIVE"]
        )
        self.assertIn("host-scripts", self.jobs["approve"]["needs"])
        for job, step in (("host-scripts", self.comparison), ("approve", self.approval)):
            self.assertIn("validate-inputs", self.jobs[job]["needs"])
            self.assertEqual(
                step["env"]["HOST_CONFIRMATION"],
                "${{ needs.validate-inputs.outputs.host_confirmation }}",
            )

    def step(self, step, *, expected=0, **env) -> StepResult:
        """Run one step in isolation and capture the workflow's records."""
        with tempfile.TemporaryDirectory() as work:
            if step is self.comparison:
                scripts = Path(work) / "scripts"
                scripts.mkdir()
                shutil.copy(Path(__file__).with_name("host-scripts-manifest.sh"), scripts)
            output = Path(work) / "output"
            summary = Path(work) / "summary"
            output.touch()
            summary.touch()
            result = subprocess.run(
                ["/bin/bash", "-e", "-c", FIXTURES + step["run"]],
                cwd=work,
                env={
                    "PATH": "/usr/bin:/bin",
                    "STABLE_HASH": STABLE_HASH,
                    "GITHUB_OUTPUT": str(output),
                    "GITHUB_STEP_SUMMARY": str(summary),
                    "IMAGE": "example.test/config",
                    "DIGEST": "unused",
                    "DIGESTS": "{}",
                    "BYPASS": "false",
                    **env,
                },
                text=True,
                capture_output=True,
                check=False,
                timeout=10,
            )
            self.assertEqual(result.returncode, expected, result.stdout + result.stderr)
            return StepResult(
                output.read_text(encoding="utf-8"),
                summary.read_text(encoding="utf-8"),
                result.stdout,
            )

    def test_reject_inactive_testing_for_any_other_target_or_without_production(self):
        """A missing role run, a rollback, an alias or another release cannot use the exception."""
        for version in (RELEASE, "1.30.4", "1.31.1", "v1.31.0", "sha-abc1234", "1.31.0 "):
            with self.subTest(version=version):
                result = self.step(
                    self.validation,
                    expected=1,
                    VERSION=version,
                    TESTING_INACTIVE="true",
                    CONFIRMED="false" if version == RELEASE else "true",
                )
                self.assertIn("::error::", result.log)
                self.assertEqual(result.output, "")

    def test_regular_confirmation_still_covers_both_hosts_on_other_releases(self):
        """Other versions retain the ordinary two-host path."""
        for version in ("1.30.4", "1.31.1"):
            with self.subTest(version=version):
                result = self.step(
                    self.validation, VERSION=version, CONFIRMED="true", TESTING_INACTIVE="false"
                )
                self.assertIn("production and testing", result.output)
                self.assertNotIn("testing_inactive_1_31_0=true", result.output)

    def assert_manifest(self, target, inactive, confirmation):
        """Check the manifest decision and the role commands shown to the operator."""
        needs_role = target != STABLE_HASH
        blocked = needs_role and not confirmation
        comparison = self.step(
            self.comparison,
            expected=1 if blocked else 0,
            VERSION=RELEASE,
            TESTING_INACTIVE=inactive,
            HOST_CONFIRMATION=confirmation,
            TARGET_HASH=target,
        )
        summary = comparison.summary
        if not needs_role:
            self.assertIn("manual host checks still apply", summary)
        self.assertEqual("changed `deploy.sh`" in summary, target == CHANGED_HASH)
        self.assertEqual("--tags observability" in summary, needs_role)
        self.assertEqual("--tags updates" in summary, needs_role)
        self.assertEqual("--limit production" in summary, needs_role)
        self.assertEqual("--limit testing" in summary, needs_role and inactive == "false")
        if blocked:
            self.assertIn("::error::", comparison.log)
        if confirmation:
            self.assertIn(confirmation, summary.splitlines())

    def test_removal_only_is_not_an_identical_manifest(self):
        """A removal changes the manifest without adding a script to install."""
        result = self.step(
            self.comparison,
            VERSION=RELEASE,
            TESTING_INACTIVE="false",
            HOST_CONFIRMATION="",
            TARGET_HASH=STABLE_HASH,
            REMOVAL="true",
        )
        self.assertIn("removed `lib/retired.sh`", result.summary)
        self.assertIn("adds or changes no host scripts", result.summary)
        self.assertNotIn("--limit", result.summary)

    def test_manifest_gate_and_records(self):
        """Check the confirmation scope for missing, changed and identical manifests."""
        for confirmed, inactive, scope in (
            ("false", "false", ""),
            ("true", "false", "production and testing"),
            ("true", "true", "production only"),
        ):
            with self.subTest(confirmed=confirmed, inactive=inactive):
                result = self.step(
                    self.validation, VERSION=RELEASE, CONFIRMED=confirmed, TESTING_INACTIVE=inactive
                )
                key, value = result.output.strip().split("=", maxsplit=1)
                self.assertEqual(key, "confirmation")
                for target in ("", CHANGED_HASH, STABLE_HASH):
                    with self.subTest(target=target):
                        self.assert_manifest(target, inactive, value)
                if not scope:
                    self.assertEqual(value, "")
                    continue
                approval = self.step(self.approval, VERSION=RELEASE, HOST_CONFIRMATION=value)
                self.assertIn(scope, value)
                self.assertIn(value, approval.log)
                if inactive == "true":
                    self.assertIn("testing_inactive_1_31_0=true", value)
                    self.assertNotIn("both hosts", approval.log)


if __name__ == "__main__":
    unittest.main()
