"""Verify the mapping from protected job steps to bounded supply chain metrics."""

import json
import sys
import unittest
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
import ci_metrics as metrics

NOW = 1_900_000_000


def report(fail=(), missing=(), pending=False):
    """Build public, credential-free workflow and job responses."""

    def read(path):
        if path.startswith("workflows/"):
            return {
                "workflow_runs": [
                    {
                        "event": "schedule",
                        "head_branch": "main",
                        "head_repository": {"full_name": metrics.REPOSITORY},
                        "path": ".github/workflows/verification-monitor.yml",
                        "status": "completed",
                        "conclusion": "failure" if fail or missing else "success",
                        "head_sha": "a" * 40,
                        "id": 42,
                        "run_attempt": 2,
                        "created_at": "2026-01-02T03:04:05Z",
                    }
                ]
            }
        if path != "runs/42/attempts/2/jobs?per_page=100":
            raise ValueError("Unexpected endpoint")
        steps = [
            {
                "name": f"Verify {key}",
                "conclusion": "skipped"
                if key in missing or (pending and key == "required")
                else "failure"
                if key in fail
                else "success",
            }
            for key in (*metrics.VERIFICATION_CHECKS, *metrics.RELEASE_SUBJECTS)
        ]
        steps.append({"name": "Defer required", "conclusion": "success" if pending else "skipped"})
        steps.append(
            {
                "name": "Require complete verification evidence",
                "conclusion": "failure" if missing else "success",
            }
        )
        return {
            "total_count": 1,
            "jobs": [
                {"name": "Observe supply chain evidence", "head_sha": "a" * 40, "steps": steps}
            ],
        }

    return read


class EvidenceMetricsTest(unittest.TestCase):
    def test_monitors_cover_every_two_hours_with_separate_half_day_schedules(self):
        for monitor, minute in (("policy", 23), ("verification", 43)):
            with self.subTest(monitor=monitor):
                path = ROOT / f".github/workflows/{monitor}-monitor.yml"
                flow = yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
                self.assertCountEqual(
                    flow["on"]["schedule"],
                    [{"cron": f"{minute} {hour},{hour + 12} * * *"} for hour in range(0, 12, 2)],
                )

    def test_scheduled_reader(self):
        path = ROOT / ".github/workflows/verification-monitor.yml"
        flow = yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
        self.assertEqual(set(flow["on"]), {"schedule", "workflow_dispatch"})
        job = flow["jobs"]["verify"]
        self.assertIn("github.ref_protected", job["if"])
        self.assertIn("github.ref == 'refs/heads/main'", job["if"])
        self.assertEqual(set(job["permissions"].values()), {"read"})
        inspect = job["steps"][2]
        self.assertIn("!cancelled()", inspect["if"])
        self.assertIn("steps.checkout.outcome == 'success'", inspect["if"])
        self.assertIn("steps.registry.outcome", inspect["env"]["REGISTRY"])
        expected = report()("runs/42/attempts/2/jobs?per_page=100")["jobs"][0]
        self.assertEqual(
            [step["name"] for step in job["steps"][3:]],
            [step["name"] for step in expected["steps"]],
        )

    def test_incomplete_check_results_are_visible_beside_full_image_coverage(self):
        text = metrics.collect_verification(report(missing=("required",)), NOW)
        self.assertIn("basetool_ci_release_verified_subjects 6", text)
        self.assertIn("basetool_ci_verification_available 0", text)
        dashboard = ROOT / "monitoring/grafana/dashboards/11-ops-automation.json"
        panels = json.loads(dashboard.read_text(encoding="utf-8"))["panels"]
        self.assertIn(
            "basetool_ci_verification_available",
            {
                query["expr"]
                for panel in panels
                for query in panel.get("targets", [])
                if "expr" in query
            },
        )

    def test_failed_publication_is_one_alarm_with_no_verified_images(self):
        text = metrics.collect_verification(
            report(fail=("publication",), missing=metrics.RELEASE_SUBJECTS), NOW
        )
        self.assertIn("basetool_ci_release_verified_subjects 0", text)
        self.assertIn("basetool_ci_verification_available 0", text)
        self.assertIn('basetool_ci_verification_failed{category="publication"} 1', text)
        self.assertEqual(text.count('"} 1'), 1)

    def test_in_grace_checks_cannot_clear_a_previous_failure(self):
        previous = 'basetool_ci_verification_failed{category="required"} 1\n'
        delayed = metrics.collect_verification(report(pending=True), NOW, previous)
        self.assertIn(previous, delayed)
        self.assertIn("basetool_ci_verification_available 1", delayed)
        self.assertNotIn(previous, metrics.collect_verification(report(), NOW, previous))

    def test_distinct_coverage_and_failures(self):
        clean = metrics.collect_verification(report(), NOW)
        self.assertIn("basetool_ci_release_verified_subjects 6", clean)
        self.assertIn("basetool_ci_verification_available 1", clean)
        for key in (*metrics.VERIFICATION_CHECKS, *metrics.RELEASE_SUBJECTS):
            with self.subTest(key=key):
                failed = metrics.collect_verification(report(fail={key}), NOW)
                self.assertIn(f'basetool_ci_verification_failed{{category="{key}"}} 1', failed)
                incomplete = metrics.collect_verification(report(missing={key}), NOW)
                self.assertIn("basetool_ci_verification_available 0", incomplete)
                self.assertNotIn(f'category="{key}"', incomplete)
                if key in metrics.RELEASE_SUBJECTS:
                    for observed in (incomplete, failed):
                        self.assertIn("basetool_ci_release_verified_subjects 5", observed)
                self.assertEqual(metrics.collect_verification(report(), NOW), clean)
        partial = metrics.collect_verification(report(fail={"origins"}, missing={"backend"}), NOW)
        self.assertIn('category="origins"} 1', partial)
        self.assertIn("basetool_ci_verification_available 0", partial)
        self.assertEqual(
            metrics.collect_verification(lambda _: {}, NOW),
            "basetool_ci_verification_available 0\n",
        )


if __name__ == "__main__":
    unittest.main()
