"""Exercise the status contract from private policy inspection to public workflow telemetry."""

import json
import subprocess
import sys
import unittest
from contextlib import redirect_stderr, redirect_stdout
from datetime import datetime, timedelta
from io import StringIO
from pathlib import Path
from unittest.mock import mock_open, patch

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
                "steps": [{"name": name, "conclusion": "success"} for name in names]
                + [
                    {"name": "Apply installation exception", "conclusion": "skipped"},
                    {"name": "Require complete policy evidence", "conclusion": "success"},
                ],
            }
        ],
    }


def policy_steps(data):
    """Index the public checks from one synthetic observation."""
    return {step["name"]: step for step in data["jobs"][0]["steps"]}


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

    @staticmethod
    def release_installation():
        return {
            "id": 42,
            "repository_selection": "selected",
            "suspended_at": None,
            "permissions": {"metadata": "read", "contents": "write"},
        }

    def inventory(self):
        return [dict(self.release_installation(), id=i) for i in range(1, 6)]

    def test_release_pull_request_access_and_recovery(self):
        installation = self.release_installation()
        permissions = installation["permissions"]

        def observe_installation():
            rows = monitor.installations(
                lambda _: {"total_count": 1, "installations": [installation]}
            )
            return {"installations": monitor.fingerprint(rows)}

        expected = observe_installation()
        for access in ("read", "write"):
            with self.subTest(access=access):
                permissions["pull_requests"] = access
                self.assertEqual(
                    monitor.compare(expected, observe_installation())["installations"], "drift"
                )
                del permissions["pull_requests"]
                self.assertEqual(
                    monitor.compare(expected, observe_installation())["installations"], "ok"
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

    def policy_response(self, path, installations=()):
        if "/rulesets?" in path:
            return []
        if "/environments?" in path:
            return {
                "total_count": 1,
                "environments": [
                    {
                        "id": 1,
                        "name": "release",
                        "can_admins_bypass": True,
                        "deployment_branch_policy": None,
                        "protection_rules": [],
                    }
                ],
            }
        if path.endswith("/actions/permissions"):
            return {"enabled": True, "allowed_actions": "all"}
        if path.endswith("/immutable-releases"):
            return {"enabled": False}
        if path.startswith("orgs/"):
            return {"total_count": len(installations), "installations": list(installations)}
        self.fail("Unexpected conditional endpoint")

    @patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "false"})
    @patch.object(sys, "argv", ["policy_monitor.py"])
    def test_visible_installations_during_incomplete_observations(self):
        grant = self.release_installation()
        rows = [grant]

        def read(path):
            return self.policy_response(path, rows)

        expected = monitor.observe(read, owner=True)
        for missing, changed, status, complete in (
            (True, False, "unknown", False),
            (True, True, "drift", False),
            (False, True, "drift", True),
            (False, False, "ok", True),
        ):
            rows[:] = [grant, None] if missing else [grant]
            grant["permissions"]["contents"] = "read" if changed else "write"
            with (
                self.subTest(missing=missing, changed=changed),
                patch.object(monitor, "request", read),
                patch.object(monitor, "BASELINE") as baseline,
                redirect_stdout(StringIO()) as output,
            ):
                baseline.read_text.return_value = json.dumps(expected)
                if status == "ok":
                    monitor.main()
                else:
                    with self.assertRaises(SystemExit) as stopped:
                        monitor.main()
                    self.assertEqual(stopped.exception.code, 1)
                result = dict(line.split("=") for line in output.getvalue().splitlines())
                self.assertEqual(set(result), set(monitor.CATEGORIES) | {"complete"})
                self.assertEqual(result.pop("complete"), str(complete).lower())
                self.assertEqual(result.pop("installations"), status)
                self.assertEqual(set(result.values()), {"ok"})

    @patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "false"})
    @patch.object(sys, "argv", ["policy_monitor.py", "--owner", "--check-installations"])
    def test_owner_inventory_reconciles_visible_grants_without_clearing_gaps(self):
        grant = self.release_installation()
        changed = dict(grant, repository_selection="all")
        expected = monitor.observe(lambda path: self.policy_response(path, [grant]), owner=True)
        for rows, admin, ui, policy, complete in (
            ([grant], "42", "match", "match", True),
            ([None, grant], "42", "match", "match", False),
            ([None, grant, None], "42", "match", "match", False),
            ([grant, None], "42 43", "different", "match", False),
            ([changed, None], "42", "match", "different", False),
            ([grant], "43", "different", "match", True),
            ([None], "42", "different", "unknown", False),
        ):
            with (
                self.subTest(ui=ui, policy=policy, complete=complete),
                patch.object(
                    monitor,
                    "request",
                    return_value={"installations": rows, "total_count": len(rows)},
                ) as read,
                patch.object(monitor, "BASELINE") as baseline,
                patch.object(sys, "stdin", StringIO(admin)),
                patch.object(monitor, "APPROVED_INSTALLATIONS", expected["installations"]),
                patch.object(monitor, "datetime") as clock,
                redirect_stdout(StringIO()) as output,
            ):
                baseline.read_text.return_value = json.dumps(expected)
                clock.datetime.now.return_value = monitor.EXCEPTION_START
                if complete and ui == policy == "match":
                    monitor.main()
                else:
                    with self.assertRaises(SystemExit) as stopped:
                        monitor.main()
                    self.assertEqual(stopped.exception.code, 1)
                read.assert_called_once_with("orgs/krt-profit/installations?per_page=100")
                status = f"admin_inventory={ui}\nvisible_grants={policy}\napi_complete={str(complete).lower()}\n"
                if rows == [None, grant]:
                    status += "exception_until=2027-01-29T18:00:00+00:00\n"
                self.assertEqual(output.getvalue(), status)

    @patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "false"})
    @patch.object(sys, "argv", ["policy_monitor.py", "--owner", "--candidate"])
    def test_untrustworthy_inventory_cannot_become_a_candidate(self):
        grant = self.release_installation()
        for rows in (
            [grant, grant],
            [dict(grant, id=True)],
            [dict(grant, id=0)],
            [dict(grant, permissions=None)],
            [dict(grant, permissions={"metadata": None})],
            [dict(grant, suspended_at=False)],
            [dict(grant, suspended_at="2026-01-01")],
            [dict(grant, suspended_at="2026-01-01T12:00:00")],
            [dict(grant, repository_selection=None)],
        ):
            with (
                self.subTest(rows=rows),
                patch.object(
                    monitor, "request", lambda path, rows=rows: self.policy_response(path, rows)
                ),
                redirect_stdout(StringIO()) as output,
                redirect_stderr(StringIO()),
            ):
                with self.assertRaises(SystemExit) as stopped:
                    monitor.main()
                self.assertEqual(stopped.exception.code, 2)
                self.assertEqual(output.getvalue(), "")

    def test_suspension_changes_the_grant(self):
        grant = self.release_installation()
        active = monitor.installations(lambda _: self.policy_response("orgs/", [grant]))
        grant["suspended_at"] = "2026-01-01T12:00:00Z"
        suspended = monitor.installations(lambda _: self.policy_response("orgs/", [grant]))
        self.assertNotEqual(monitor.fingerprint(active), monitor.fingerprint(suspended))

    def test_owner_comparison_rejects_bad_inputs_before_reading_github(self):
        for actions, args, data in (
            ("true", ["--owner"], "42"),
            ("false", [], "42"),
            ("false", ["--owner", "--candidate"], "42"),
            ("false", ["--owner"], ""),
            ("false", ["--owner"], "42 042"),
            ("false", ["--owner"], "0"),
            ("false", ["--owner"], "private-input"),
            ("false", ["--owner", "424242"], ""),
        ):
            with (
                self.subTest(actions=actions, args=args, data=data),
                patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": actions}),
                patch.object(sys, "argv", ["policy_monitor.py", "--check-installations", *args]),
                patch.object(sys, "stdin", StringIO(data)),
                patch.object(monitor, "request") as read,
                redirect_stdout(StringIO()) as output,
                redirect_stderr(StringIO()) as errors,
            ):
                with self.assertRaises(SystemExit) as stopped:
                    monitor.main()
                self.assertNotEqual(stopped.exception.code, 0)
                self.assertEqual(output.getvalue(), "")
                self.assertNotIn("private-input", errors.getvalue())
                self.assertNotIn("424242", errors.getvalue())
                read.assert_not_called()

    def test_partial_installation_match_keeps_drift_until_complete_recovery(self):
        def sample(day, installation, coverage):
            def get(path):
                data = response(path)
                if "jobs" in data:
                    steps = policy_steps(data)
                    steps["Check installations"]["conclusion"] = installation
                    steps["Require complete policy evidence"]["conclusion"] = coverage
                else:
                    run = data["workflow_runs"][0]
                    run["created_at"] = f"2026-01-0{day}T03:04:05Z"
                    run["conclusion"] = coverage
                return data

            return get

        active = 'basetool_ci_policy_drift{category="installations"} 1'
        drift = metrics.collect(sample(2, "failure", "failure"), NOW)
        self.assertIn(active, drift)
        self.assertIn("policy_available 0", drift)
        missing = metrics.collect(sample(3, "skipped", "failure"), NOW, drift)
        self.assertIn(active, missing)
        self.assertIn("policy_available 0", missing)
        recovered = metrics.collect(sample(4, "success", "success"), NOW, missing)
        self.assertIn('basetool_ci_policy_drift{category="installations"} 0', recovered)
        self.assertIn("policy_available 1", recovered)

    def test_only_the_approved_gap_qualifies_for_thirty_days(self):
        grants = self.inventory()

        def observe(rows):
            return monitor.observe(lambda path: self.policy_response(path, rows), owner=True)

        expected = observe(grants)
        changed = [*grants[1:], dict(grants[0], repository_selection="all")]
        gap = observe([None, *grants])
        start = datetime.fromisoformat("2026-12-30T18:00:00+00:00")
        end = datetime.fromisoformat("2027-01-29T18:00:00+00:00")
        tick = timedelta(microseconds=1)

        def qualifies(snapshot, now=start, baseline=expected):
            return monitor.installation_exception(
                baseline, snapshot, monitor.compare(baseline, snapshot), now
            )

        with patch.object(monitor, "APPROVED_INSTALLATIONS", expected["installations"]):
            self.assertFalse(qualifies(gap, start - tick))
            self.assertTrue(qualifies(gap))
            self.assertTrue(qualifies(observe([*reversed(grants), None]), end - tick))
            self.assertFalse(qualifies(gap, end))
            self.assertFalse(qualifies(gap, end + tick))
            self.assertFalse(qualifies(gap, baseline=observe(changed)))
            self.assertFalse(qualifies(gap, baseline={**expected, "installations": None}))
            self.assertFalse(qualifies(observe([*changed, None]), baseline=observe(changed)))
            for category in set(monitor.CATEGORIES) - {"installations"}:
                for value in (None, "changed"):
                    with self.subTest(category=category, value=value):
                        self.assertFalse(qualifies({**gap, category: value}))
            for rows in (
                grants,
                [None],
                [None, None, *grants],
                [None, *grants[1:]],
                [None, *grants, dict(grants[0], id=99)],
                [None, *grants, grants[0]],
                [None, *changed],
                [None, *grants[1:], dict(grants[0], permissions={})],
                [None, *grants[1:], dict(grants[0], suspended_at=start.isoformat())],
            ):
                with self.subTest(rows=rows):
                    self.assertFalse(qualifies(observe(rows)))

    @patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "true", "GITHUB_OUTPUT": "output"})
    @patch.object(sys, "argv", ["policy_monitor.py"])
    def test_hosted_exception_never_claims_full_coverage(self):
        rows = self.inventory()

        def read(path):
            result = self.policy_response(path, rows)
            if path.startswith("orgs/"):
                result["total_count"] = total
            return result

        total = len(rows)
        expected = monitor.observe(read, owner=True)
        rows.append(None)
        for total, eligible in ((6, True), (7, False)):
            with (
                self.subTest(total=total),
                patch.object(monitor, "request", read),
                patch.object(monitor, "APPROVED_INSTALLATIONS", expected["installations"]),
                patch.object(monitor, "BASELINE") as baseline,
                patch.object(monitor, "datetime") as clock,
                patch.object(Path, "open", mock_open()) as output,
                redirect_stdout(StringIO()) as log,
            ):
                baseline.read_text.return_value = json.dumps(expected)
                clock.datetime.now.return_value = monitor.EXCEPTION_START
                monitor.main()
                lines = "".join(c.args[0] for c in output().write.call_args_list)
                self.assertIn("installations=unknown\n", lines)
                self.assertIn("complete=false\n", lines)
                self.assertEqual("exception_until=" in lines, eligible)
                if eligible:
                    self.assertIn("exception_until=2027-01-29T18:00:00+00:00\n", lines)
                self.assertNotIn(expected["installations"], lines + log.getvalue())

    def test_exception_preserves_missing_coverage_and_confirmed_drift(self):
        def read(path):
            data = response(path)
            if "jobs" in data:
                steps = policy_steps(data)
                steps["Check installations"]["conclusion"] = "skipped"
                steps["Apply installation exception"]["conclusion"] = "success"
                steps["Require complete policy evidence"]["conclusion"] = "skipped"
            return data

        active = 'basetool_ci_policy_drift{category="installations"} 1'
        result = metrics.collect(read, NOW, active)
        self.assertIn("policy_available 0", result)
        self.assertIn("policy_observed_timestamp_seconds 1767323045", result)
        self.assertIn(active, result)
        self.assertIn('category="actions"} 0', result)
        self.assertNotIn('category="installations"', metrics.collect(read, NOW))
        self.assertIn("policy_available 1", metrics.collect(response, NOW, active))

        for step in (
            "Check installations",
            "Check actions",
            "Require complete policy evidence",
            "Apply installation exception",
        ):

            def inconsistent(path, name=step):
                data = read(path)
                if "jobs" in data:
                    steps = policy_steps(data)
                    steps[name]["conclusion"] = (
                        "skipped"
                        if name in {"Check actions", "Apply installation exception"}
                        else "success"
                    )
                return data

            with self.subTest(step=step):
                self.assertEqual(
                    metrics.collect(inconsistent, NOW), "basetool_ci_policy_available 0\n"
                )

    def test_policy_removals_are_observations(self):
        expected = json.loads(monitor.BASELINE.read_text(encoding="utf-8"))
        self.assertEqual(
            set(monitor.compare(expected, monitor.observe(self.policy_response)).values()),
            {"drift"},
        )

    @patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "false"})
    @patch.object(sys, "argv", ["policy_monitor.py", "--owner", "--candidate"])
    def test_release_baseline_requires_every_installation(self):
        rows = [self.release_installation()]

        def read(path):
            return self.policy_response(path, rows)

        with patch.object(monitor, "request", read):
            with redirect_stdout(StringIO()) as complete:
                monitor.main()
            candidate = json.loads(complete.getvalue())
            self.assertEqual(
                candidate["installations"], monitor.fingerprint(monitor.installations(read))
            )

            rows.append(None)
            with (
                redirect_stdout(StringIO()) as output,
                redirect_stderr(StringIO()) as error,
                self.assertRaises(SystemExit) as stopped,
            ):
                monitor.main()
            self.assertEqual(stopped.exception.code, 2)
            self.assertEqual(output.getvalue(), "")
            self.assertIn("Missing evidence for owner review", error.getvalue())

    @patch("policy_monitor.subprocess.run")
    def test_disabled_immutable_releases(self, run):
        run.return_value = subprocess.CompletedProcess(
            ["gh"], 1, stdout=b"HTTP/2.0 404 Not Found\r\n\r\n{}"
        )
        self.assertEqual(monitor.request(monitor.REPO + "/immutable-releases"), {"enabled": False})
        with self.assertRaises(subprocess.CalledProcessError):
            monitor.request(monitor.REPO + "/environments")

    def test_independent_drift_survives_partial_evidence_and_outage(self):
        def mixed(path):
            data = response(path)
            if "jobs" in data:
                steps = data["jobs"][0]["steps"]
                steps[0]["conclusion"] = "failure"
                steps[1]["conclusion"] = "skipped"
                steps[-1]["conclusion"] = "failure"
            else:
                data["workflow_runs"][0]["conclusion"] = "failure"
            return data

        failed = metrics.collect(mixed, NOW)
        self.assertIn('category="rulesets"} 1', failed)
        self.assertIn("policy_available 0", failed)
        missing = metrics.collect(lambda _: {}, NOW, failed)
        self.assertIn('category="rulesets"} 1', missing)
        self.assertNotIn('category="tags"} 0', missing)
        self.assertIn('category="rulesets"} 1', metrics.collect(response, NOW, missing))

        def later(path):
            data = response(path)
            if "workflow_runs" in data:
                data["workflow_runs"][0]["created_at"] = "2026-01-03T03:04:05Z"
            return data

        self.assertIn('category="rulesets"} 0', metrics.collect(later, NOW, missing))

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
