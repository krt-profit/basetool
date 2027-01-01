"""Exercise the status contract from private policy inspection to public workflow telemetry."""

import json
import subprocess
import sys
import unittest
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
from pathlib import Path
from unittest.mock import patch

import policy_monitor as monitor
import yaml

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
import ci_metrics as metrics

NOW = 1900000000


def response(path, marker="Report known null"):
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
                    {
                        "name": name,
                        "conclusion": "skipped" if name == marker else "success",
                    }
                    for name in [
                        *names,
                        "Verify release App",
                        marker,
                        "Require complete policy evidence",
                    ]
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
        proof, warning, coverage = job["steps"][-3:]
        self.assertEqual(proof["if"], "${{ !cancelled() && steps.audit.outcome == 'success' }}")
        self.assertEqual(proof["env"], {"STATUS": "${{ steps.audit.outputs.release_app }}"})
        self.assertEqual(proof["run"], 'test "$STATUS" = ok')
        self.assertEqual(
            warning["if"], "${{ !cancelled() && steps.audit.outputs.known_null == 'true' }}"
        )
        self.assertIn("::warning::", warning["run"])
        self.assertEqual(coverage["if"], "${{ !cancelled() }}")
        self.assertEqual(coverage["env"], {"COMPLETE": "${{ steps.audit.outputs.complete }}"})
        self.assertEqual(coverage["run"], 'test "$COMPLETE" = true')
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
            "client_id": "test-client",
            "app_slug": "basetool-release",
            "target_type": "Organization",
            "account": {"login": "krt-profit"},
            "repository_selection": "selected",
            "suspended_at": None,
            "permissions": {"metadata": "read", "contents": "write"},
        }

    @patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "false"})
    @patch.object(sys, "argv", ["policy_monitor.py"])
    def test_release_proof_requires_reviewed_identity_and_exact_active_grant(self):
        grant = self.release_installation()
        expected = monitor.observe(lambda path: self.policy_response(path, [grant]), owner=True)
        self.assertEqual(
            expected["release_app"],
            monitor.fingerprint({"client": "test-client", "installation": 42}),
        )
        for override in (
            {"app_slug": "another-app"},
            {"client_id": "other-client"},
            {"id": 43},
            {"account": {"login": "other-org"}},
            {"target_type": "User"},
            {"repository_selection": "all"},
            {"suspended_at": "2026-01-01T00:00:00Z"},
            {"permissions": {"metadata": "read", "contents": "write", "pull_requests": "read"}},
            {"permissions": {"metadata": "read", "contents": "read"}},
            {"permissions": {"metadata": "read", "contents": "write", "issues": "write"}},
        ):
            row = {**grant, **override}
            for rows in ([row], [row, None]):
                with self.subTest(change=override, size=len(rows)):
                    self.assert_failed_release(rows, expected)
        for rows in ([], [None], [grant, grant], [grant, dict(grant, id=43)], [grant, {}]):
            self.assert_failed_release(rows, expected)
        self.assert_failed_release([grant], {**expected, "release_app": None})
        other = dict(grant, id=43, app_slug="other-app")
        self.assert_failed_release([grant, other], expected)
        self.assert_failed_release([grant, dict(other, client_id="other"), None], expected)

    def test_release_identity_rejects_ambiguous_evidence_even_with_matching_grants(self):
        grant = self.release_installation()
        other = dict(grant, id=43, app_slug="other-app", client_id="other")
        rows = [grant, other]
        expected = monitor.observe(lambda path: self.policy_response(path, rows), owner=True)
        for duplicate in ("app_slug", "client_id"):
            invalid = [grant, {**other, duplicate: grant[duplicate]}, None]
            observation = monitor.observe(
                lambda path, rows=invalid: self.policy_response(path, rows)
            )
            self.assertEqual(expected["installations"], observation["visible_installations"])
            self.assertIsNone(observation["release_app"])

    def assert_failed_release(self, rows, expected):
        with (
            patch.object(monitor, "request", lambda path: self.policy_response(path, rows)),
            patch.object(monitor, "BASELINE") as baseline,
            redirect_stdout(StringIO()) as output,
            self.assertRaises(SystemExit) as stopped,
        ):
            baseline.read_text.return_value = json.dumps(expected)
            monitor.main()
        self.assertEqual(stopped.exception.code, 1)
        result = dict(line.split("=") for line in output.getvalue().splitlines())
        self.assertEqual(result["release_app"], "failed")
        self.assertNotEqual(result["installations"], "ok")
        self.assertNotIn("test-client", output.getvalue())
        return result

    @patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "false"})
    @patch.object(sys, "argv", ["policy_monitor.py"])
    def test_release_evidence_coverage_is_independent_of_drift(self):
        grant = self.release_installation()
        expected = monitor.observe(lambda path: self.policy_response(path, [grant]), owner=True)
        for key in ("app_slug", "client_id", "account", "target_type"):
            with self.subTest(field=key):
                row = dict(grant)
                del row[key]
                result = self.assert_failed_release([row], expected)
                self.assertEqual(result["complete"], "false")
                self.assertEqual(result["installations"], "unknown")
                row["permissions"] = {"contents": "read"}
                result = self.assert_failed_release([row], expected)
                self.assertEqual(result["complete"], "false")
                self.assertEqual(result["installations"], "drift")
        changed = dict(grant, client_id="other-client")
        result = self.assert_failed_release([changed, None], expected)
        self.assertEqual(result["complete"], "false")
        self.assertEqual(result["installations"], "drift")

    def test_release_pull_request_access_and_recovery(self):
        installation = self.release_installation()
        permissions = installation["permissions"]

        def observe_installation():
            return monitor.observe(
                lambda path: self.policy_response(path, [installation]), owner=True
            )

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
        self.assertEqual(set(baseline), set(monitor.CATEGORIES) | {"actors", "release_app"})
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
                self.assertEqual(result.pop("release_app"), "failed" if changed else "ok")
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
                redirect_stdout(StringIO()) as output,
            ):
                baseline.read_text.return_value = json.dumps(expected)
                if complete and ui == policy == "match":
                    monitor.main()
                else:
                    with self.assertRaises(SystemExit) as stopped:
                        monitor.main()
                    self.assertEqual(stopped.exception.code, 1)
                read.assert_called_once_with("orgs/krt-profit/installations?per_page=100")
                self.assertEqual(
                    output.getvalue(),
                    f"admin_inventory={ui}\nvisible_grants={policy}\napi_complete={str(complete).lower()}\n",
                )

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
        active = monitor.installation_grants([grant])
        grant["suspended_at"] = "2026-01-01T12:00:00Z"
        suspended = monitor.installation_grants([grant])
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
                    steps = {step["name"]: step for step in data["jobs"][0]["steps"]}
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

    def reviewed_rows(self):
        grant = self.release_installation()
        return [grant] + [
            dict(grant, id=i, client_id=f"client-{i}", app_slug=f"app-{i}") for i in range(1, 5)
        ]

    def check_gap(
        self, rows, *, success=False, admin=None, extra=0, mismatch=None, baseline_rows=None
    ):
        expected = monitor.observe(
            lambda path: self.policy_response(path, self.reviewed_rows()), owner=True
        )
        approved = expected["installations"]
        release = expected["release_app"]
        if baseline_rows is not None:
            expected.update(monitor.observe_installations(baseline_rows))
        if mismatch:
            expected[mismatch] = "changed"

        def get(path):
            result = self.policy_response(path, rows)
            if path.startswith("orgs/"):
                result["total_count"] += extra
            return result

        arguments = ["policy_monitor.py"]
        if admin is not None:
            arguments.extend(["--owner", "--check-installations"])
        with (
            patch.object(monitor, "request", get),
            patch.object(monitor, "BASELINE") as baseline,
            patch.object(monitor, "KNOWN_INVENTORY", approved),
            patch.object(monitor, "KNOWN_RELEASE", release),
            patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "false"}),
            patch.object(sys, "argv", arguments),
            patch.object(sys, "stdin", StringIO(admin or "")),
            redirect_stdout(StringIO()) as output,
        ):
            baseline.read_text.return_value = json.dumps(expected)
            if success:
                monitor.main()
            else:
                with self.assertRaises(SystemExit) as stopped:
                    monitor.main()
                self.assertEqual(stopped.exception.code, 1)
        return dict(line.split("=") for line in output.getvalue().splitlines())

    def test_known_null_allows_policy_recovery_without_claiming_raw_completeness(self):
        rows = self.reviewed_rows()
        for position in range(len(rows) + 1):
            gap = rows[:position] + [None] + rows[position:]
            with self.subTest(position=position):
                result = self.check_gap(gap, success=True)
                self.assertEqual(result.pop("known_null"), "true")
                self.assertEqual(result.pop("complete"), "true")
                self.assertEqual(result, dict.fromkeys((*monitor.CATEGORIES, "release_app"), "ok"))
        owner = self.check_gap(gap, admin="1 2 3 4 42", success=True)
        self.assertEqual(
            owner,
            {
                "admin_inventory": "match",
                "visible_grants": "match",
                "api_complete": "false",
                "known_null": "true",
            },
        )
        for admin in ("1 2 3 4", "1 2 3 4 42 43"):
            self.assertNotIn("known_null", self.check_gap(gap, admin=admin))
        self.assertNotIn("known_null", self.check_gap(rows, success=True))

    def test_known_null_cannot_mask_other_gaps_or_drift(self):
        rows = self.reviewed_rows()
        gap = [*rows, None]
        for key in (*monitor.CATEGORIES, "release_app"):
            with self.subTest(category=key):
                result = self.check_gap(gap, mismatch=key)
                self.assertNotIn("known_null", result)
                self.assertEqual(result["complete"], "false")
        self.assertNotIn("known_null", self.check_gap(gap, extra=1))
        for change in (
            {"app_slug": "app-1"},
            {"client_id": "client-1"},
            {"account": {"login": "elsewhere"}},
            {"target_type": "User"},
            {"id": 1},
            {"permissions": {}},
            {"suspended_at": False},
        ):
            with self.subTest(change=change):
                altered = [*rows[:-1], dict(rows[-1], **change), None]
                self.assertNotIn("known_null", self.check_gap(altered))
        for case in ([*gap, None], gap[1:], gap[:-2] + [None, None], [None], []):
            self.assertNotIn("known_null", self.check_gap(case))

    def test_known_null_cannot_follow_a_changed_baseline(self):
        for index, field, value in ((-1, "repository_selection", "all"), (0, "client_id", "other")):
            with self.subTest(field=field):
                rows = self.reviewed_rows()
                rows[index][field] = value
                gap = [*rows, None]
                result = self.check_gap(gap, baseline_rows=rows)
                self.assertEqual(result["complete"], "false")
                self.assertEqual(result["installations"], "unknown")
                self.assertNotIn("known_null", result)
                owner = self.check_gap(gap, admin="1 2 3 4 42", baseline_rows=rows)
                self.assertNotIn("known_null", owner)

    def test_known_null_restores_all_seven_metrics(self):
        def sample(path):
            data = response(path)
            if "jobs" in data:
                steps = data["jobs"][0]["steps"]
                next(step for step in steps if step["name"] == "Report known null")[
                    "conclusion"
                ] = "success"
            return data

        alarm = 'basetool_ci_policy_drift{category="installations"} 1'
        result = metrics.collect(sample, NOW, alarm)
        self.assertIn("policy_available 1", result)
        self.assertNotIn(alarm, result)
        self.assertEqual(result.count('"} 0'), len(monitor.CATEGORIES))

    def test_exception_preserves_missing_signal_six_checks_and_active_installation_alarm(self):
        def sample(path):
            data = response(path, "Apply installation exception")
            if "jobs" in data:
                steps = {step["name"]: step for step in data["jobs"][0]["steps"]}
                for key in ("Check installations", "Require complete policy evidence"):
                    steps[key]["conclusion"] = "skipped"
                steps["Apply installation exception"]["conclusion"] = "success"
            else:
                data["workflow_runs"][0]["created_at"] = "2026-12-30T18:00:00Z"
            return data

        alarm = 'basetool_ci_policy_drift{category="installations"} 1'
        result = metrics.collect(sample, 1798653700, alarm)
        self.assertIn("policy_available 0", result)
        self.assertIn("policy_observed_timestamp_seconds 1798653600", result)
        self.assertIn(alarm, result)
        self.assertEqual(result.count('"} 0'), 6)
        self.assertNotIn("installations", metrics.collect(sample, 1798653700))

        for key in (
            "Apply installation exception",
            "Verify release App",
            "Check tags",
            "Check installations",
            "Require complete policy evidence",
        ):

            def inconsistent(path, key=key):
                data = sample(path)
                if "jobs" in data:
                    steps = {step["name"]: step for step in data["jobs"][0]["steps"]}
                    steps[key]["conclusion"] = "failure"
                return data

            self.assertEqual(
                metrics.collect(inconsistent, 1798653700), "basetool_ci_policy_available 0\n"
            )

    def test_applied_exception_cannot_clear_drift_with_conflicting_coverage(self):
        def conflicting(path):
            data = response(path, "Apply installation exception")
            if "jobs" in data:
                steps = {step["name"]: step for step in data["jobs"][0]["steps"]}
                steps["Apply installation exception"]["conclusion"] = marker
            return data

        alarm = 'basetool_ci_policy_drift{category="installations"} 1'
        for marker in ("success", "failure"):
            with self.subTest(marker=marker):
                result = metrics.collect(conflicting, NOW, alarm)
                self.assertIn("policy_available 0", result)
                self.assertIn(alarm, result)

        def legacy(path):
            data = response(path, "Apply installation exception")
            if "jobs" in data:
                job = data["jobs"][0]
                job["steps"] = [
                    step for step in job["steps"] if step["name"] != "Apply installation exception"
                ]
            return data

        self.assertEqual(metrics.collect(legacy, NOW), metrics.collect(response, NOW))

    def test_policy_removals_are_observations(self):
        expected = json.loads(monitor.BASELINE.read_text(encoding="utf-8"))
        self.assertEqual(
            set(monitor.compare(expected, monitor.observe(self.policy_response)).values()),
            {"drift"},
        )

    @patch.dict(monitor.os.environ, {"GITHUB_ACTIONS": "false"})
    @patch.object(sys, "argv", ["policy_monitor.py", "--owner", "--candidate"])
    def test_release_baseline_requires_every_installation(self):
        rows = self.reviewed_rows()

        def read(path):
            return self.policy_response(path, rows)

        with patch.object(monitor, "request", read):
            with redirect_stdout(StringIO()) as complete:
                monitor.main()
            candidate = json.loads(complete.getvalue())
            self.assertEqual(
                candidate["installations"], monitor.fingerprint(monitor.installation_grants(rows))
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
