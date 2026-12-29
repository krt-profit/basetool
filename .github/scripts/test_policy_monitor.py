"""Exercise the status contract from private policy inspection to public workflow telemetry."""

import json
import sys
import unittest
from pathlib import Path

import policy_monitor as monitor
import yaml

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
import ci_metrics as metrics

NOW = 1900000000


def response(path):
    """Provide one complete public observation without authentication."""
    if path.startswith("workflows/"):
        return {
            "workflow_runs": [
                {
                    "event": "schedule",
                    "head_branch": "main",
                    "head_repository": {"full_name": metrics.REPOSITORY},
                    "path": ".github/workflows/policy-monitor.yml",
                    "status": "completed",
                    "conclusion": "success",
                    "head_sha": "a" * 40,
                    "id": 42,
                    "run_attempt": 2,
                    "created_at": "2026-01-02T03:04:05Z",
                }
            ]
        }
    if path != "runs/42/attempts/2/jobs?per_page=100":
        raise ValueError("Unexpected endpoint")
    names = [f"Check {category}" for category in monitor.CATEGORIES]
    return {
        "total_count": 1,
        "jobs": [
            {
                "name": "Verify repository policy",
                "head_sha": "a" * 40,
                "steps": [
                    {"name": name, "conclusion": "success"}
                    for name in [*names, "Require complete policy evidence"]
                ],
            }
        ],
    }


class PolicyTest(unittest.TestCase):
    def test_scoped_workflow(self):
        path = ROOT / ".github/workflows/policy-monitor.yml"
        flow = yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
        self.assertEqual(set(flow["on"]), {"schedule", "workflow_dispatch"})
        job = flow["jobs"]["policy"]
        self.assertEqual(job["environment"], "policy-monitor")
        self.assertIn("github.ref_protected", job["if"])
        self.assertIn("github.ref == 'refs/heads/main'", job["if"])
        self.assertEqual(job["permissions"], {"contents": "read", "id-token": "write"})
        app = job["steps"][1]["with"]
        self.assertNotIn("private-key", app)
        self.assertEqual(
            {value for key, value in app.items() if key.startswith("permission-")}, {"read"}
        )
        self.assertEqual(monitor.CATEGORIES, metrics.POLICY_CHECKS)
        self.assertEqual(
            [step["name"] for step in job["steps"][3:]],
            [
                step["name"]
                for step in response("runs/42/attempts/2/jobs?per_page=100")["jobs"][0]["steps"]
            ],
        )

    def test_each_signal_and_recovery(self):
        baseline = json.loads(monitor.BASELINE.read_text(encoding="utf-8"))
        self.assertEqual(set(baseline), set(monitor.CATEGORIES) | {"actors"})
        clean = metrics.collect(response, NOW)
        self.assertIn("basetool_ci_policy_available 1", clean)
        for key in monitor.CATEGORIES:
            with self.subTest(category=key):
                verdicts = monitor.compare(baseline, {**baseline, key: "changed"})
                self.assertEqual(verdicts[key], "drift")
                self.assertEqual(monitor.compare(baseline, {**baseline, key: None})[key], "unknown")
                self.assertEqual(set(monitor.compare(baseline, baseline).values()), {"ok"})

                def drift(path, category=key):
                    data = response(path)
                    if "jobs" in data:
                        for step in data["jobs"][0]["steps"]:
                            if step["name"] == f"Check {category}":
                                step["conclusion"] = "failure"
                    else:
                        data["workflow_runs"][0]["conclusion"] = "failure"
                    return data

                alert = metrics.collect(drift, NOW)
                self.assertIn('category="' + key + '"} 1', alert)
                self.assertEqual(metrics.collect(drift, NOW), alert)
                self.assertEqual(metrics.collect(response, NOW), clean)

    def test_unavailable_or_partial_status(self):
        def incomplete(path):
            data = response(path)
            if "jobs" in data:
                data["jobs"][0]["steps"].pop()
            return data

        for read in (incomplete, lambda _: {}, lambda _: None):
            self.assertEqual(metrics.collect(read, NOW), "basetool_ci_policy_available 0\n")
        self.assertEqual(metrics.collect(response, 1), "basetool_ci_policy_available 0\n")
        with self.assertRaises(ValueError):
            monitor.collection(lambda _: {"total_count": 2, "items": [{}]}, "path", "items")
        self.assertTrue(all(value == "unknown" for value in monitor.compare({}, {}).values()))

    def test_bypass_revision_and_owner_proof(self):
        row = {"updated_at": "2026-01-02T03:04:05Z", "id": 1}
        new = {**row, "updated_at": "2026-01-02T03:04:06Z"}
        self.assertNotEqual(monitor.bypass_version([row]), monitor.bypass_version([new]))
        with self.assertRaises(KeyError):
            monitor.bypass_actors([row])
        ref = {"bypasses": "same", "actors": "reviewed"}
        self.assertEqual(monitor.compare(ref, {"bypasses": "same"})["bypasses"], "ok")
        self.assertEqual(monitor.compare(ref, {**ref, "actors": "changed"})["bypasses"], "drift")


if __name__ == "__main__":
    unittest.main()
