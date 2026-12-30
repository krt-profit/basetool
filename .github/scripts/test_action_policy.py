"""Exercise the repository policy for direct and transitive action references."""

import io
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import call, patch
from urllib.error import HTTPError

import action_policy as policy

ALLOWED = {"actions/checkout", "approved/tool"}
HEAD = "approved/tool/run@" + "a" * 40
CHILD = "actions/checkout@" + "b" * 40


def action(*refs):
    return {"runs": {"using": "composite", "steps": [{"uses": ref} for ref in refs]}}


class ActionPolicyTest(unittest.TestCase):
    def test_inventory_and_approved_update(self):
        for ref in (HEAD, HEAD.replace("a" * 40, "c" * 40)):
            with self.subTest(reference=ref):
                graph = {ref: action(CHILD, CHILD), CHILD: {"runs": {"using": "node24"}}}
                found = policy.inventory([ref], ALLOWED, lambda match, nodes=graph: nodes[match[0]])
                self.assertEqual({ref: [CHILD], CHILD: []}, found)

    def test_unlisted_and_unpinned_actions_are_rejected_at_any_depth(self):
        for bad in (
            "approved/other@" + "a" * 40,
            "approved/tool@main",
            "approved/tool/sub@v1",
            "approved/tool/../other@" + "c" * 40,
            "docker://example.invalid:latest",
        ):
            with self.subTest(reference=bad), self.assertRaises(ValueError):
                policy.inventory([bad], ALLOWED, lambda _: self.fail("unexpected fetch"))
            with self.subTest(nested=bad), self.assertRaises(ValueError):
                policy.inventory([HEAD], ALLOWED, lambda _, ref=bad: action(ref))

    def test_workflow_and_local_actions(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            (folder / "workflows").mkdir()
            (folder / "actions" / "example").mkdir(parents=True)
            data = {
                "jobs": {
                    "release": {"uses": HEAD},
                    "verify": {
                        "steps": [
                            {"run": "echo uses: ignored"},
                            {"uses": "./.github/actions/example"},
                        ]
                    },
                }
            }
            (folder / "workflows" / "release.yaml").write_text(json.dumps(data), encoding="utf-8")
            (folder / "actions" / "example" / "action.yml").write_text(
                json.dumps(action(CHILD)), encoding="utf-8"
            )
            self.assertCountEqual([HEAD, CHILD], policy.local_references(folder))

    def test_missing_local_manifests(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            (folder / "workflows").mkdir()
            workflow = folder / "workflows" / "release.yml"
            for missing in ("actions/absent", "workflows/gone.yml", "workflows/nested/tool"):
                data = {
                    "jobs": {
                        "verify": {"steps": [{"uses": HEAD}, {"uses": "./.github/" + missing}]}
                    }
                }
                workflow.write_text(json.dumps(data), encoding="utf-8")
                with self.subTest(target=missing), self.assertRaises(ValueError):
                    list(policy.local_references(folder))

    def test_settings_cover_all_third_party_action_paths(self):
        allowed = policy.repositories()
        direct = set(policy.local_references())
        policy.check_coverage(direct, allowed)
        for part in ("dependency-submission", "setup-gradle", "wrapper-validation"):
            self.assertIn(
                f"gradle/actions/{part}@*", policy.selected_actions(allowed)["patterns_allowed"]
            )
        with self.assertRaises(ValueError):
            policy.check_coverage(["gradle/actions/unknown@" + "c" * 40], allowed)

    def test_maintenance_does_not_authorize_an_external_pr_writer(self):
        allowed = policy.repositories()
        writer = "peter-evans/create-pull-request"
        with self.assertRaises(ValueError):
            policy.validate(writer + "@" + "a" * 40, allowed)
        stale = policy.selected_actions(allowed | {writer})
        with self.assertRaises(ValueError):
            policy.check_settings(
                allowed,
                dict(stale, enabled=True, allowed_actions="selected", sha_pinning_required=True),
            )

    def test_drift(self):
        expected = policy.selected_actions(ALLOWED)
        self.assertEqual(["approved/tool@*"], expected["patterns_allowed"])
        current = dict(
            expected, enabled=True, allowed_actions="selected", sha_pinning_required=True
        )
        policy.check_settings(ALLOWED, current)
        for key, value in (
            ("allowed_actions", "all"),
            ("enabled", False),
            ("sha_pinning_required", False),
            ("verified_allowed", True),
            ("github_owned_allowed", False),
            ("patterns_allowed", ["approved/*"]),
            ("patterns_allowed", []),
        ):
            with self.subTest(key=key), self.assertRaises(ValueError):
                policy.check_settings(ALLOWED, {**current, key: value})

    @patch("action_policy.read_manifest")
    def test_metadata_is_required(self, load):
        match = policy.validate(HEAD, ALLOWED)
        load.side_effect = [None, action(CHILD)]
        self.assertEqual(action(CHILD), policy.manifest(match))
        self.assertTrue(load.call_args.args[0].endswith("/run/action.yaml"))
        load.side_effect = [None, None]
        with self.assertRaises(ValueError):
            policy.manifest(match)

    @patch("action_policy.time.sleep")
    @patch("action_policy.urllib.request.urlopen")
    def test_throttle_pauses_the_audit_before_resuming_nested_checks(self, request, sleep):
        calls = []

        def fetch(url, timeout):
            calls.append(url)
            if len(calls) == 1:
                raise HTTPError(url, 429, "slow down", {"Retry-After": "9"}, None)
            response = io.BytesIO(
                json.dumps(action(CHILD) if len(calls) == 3 else action()).encode()
            )
            response.url = url
            return response

        request.side_effect = fetch
        sleep.side_effect = lambda seconds: calls.append(seconds)
        graph = policy.inventory([HEAD], ALLOWED)
        self.assertEqual(graph, {HEAD: [CHILD], CHILD: []})
        self.assertEqual(calls, [calls[0], 9, calls[0], calls[-1]])
        self.assertIn("actions/checkout/", calls[-1])

    @patch("action_policy.time.sleep")
    @patch("action_policy.urllib.request.urlopen")
    def test_throttling_budget_is_shared_across_the_graph(self, request, sleep):
        response = io.BytesIO(json.dumps(action(CHILD)).encode())
        response.url = f"https://raw.githubusercontent.com/approved/tool/{'a' * 40}/run/action.yml"
        limited = HTTPError("url", 429, "slow down", {}, None)
        request.side_effect = [limited, response, limited, limited]
        with self.assertRaises(HTTPError):
            policy.inventory([HEAD], ALLOWED)
        self.assertEqual(request.call_count, 4)
        self.assertEqual(sleep.call_args_list, [call(60), call(120)])

    @patch("action_policy.time.sleep")
    @patch("action_policy.urllib.request.urlopen")
    def test_permanent_or_excessive_throttle_errors_stop_the_audit(self, request, sleep):
        for status, hint in (
            (403, "5"),
            (429, "3600"),
            (429, "invalid"),
            (429, "Thu, 01 Jan 1970 00:00:25 GMT garbage"),
            (429, "Thu, 01 Jan 1970 00:00:25"),
            (429, "Fri, 01 Jan 1970 00:00:25 GMT"),
        ):
            with self.subTest(status=status, hint=hint):
                request.reset_mock()
                request.side_effect = HTTPError("url", status, "stop", {"Retry-After": hint}, None)
                with self.assertRaises(HTTPError):
                    policy.inventory([HEAD, CHILD], ALLOWED)
                request.assert_called_once()
                self.assertTrue(request.side_effect.closed)
                sleep.assert_not_called()

    @patch("action_policy.time.time", return_value=0)
    @patch("action_policy.time.sleep")
    @patch("action_policy.urllib.request.urlopen")
    def test_retry_date_and_missing_manifest(self, request, sleep, _clock):
        for date in (
            "Thu, 01 Jan 1970 00:00:25 GMT",
            "Thursday, 01-Jan-70 00:00:25 GMT",
            "Thu Jan  1 00:00:25 1970",
        ):
            with self.subTest(date=date):
                request.reset_mock()
                sleep.reset_mock()
                limited = HTTPError("url", 429, "slow down", {"Retry-After": date}, None)
                missing = HTTPError("url", 404, "absent", {}, None)
                request.side_effect = [limited, missing, missing]
                with self.assertRaisesRegex(ValueError, "No manifest"):
                    policy.inventory([HEAD], ALLOWED)
                sleep.assert_called_once_with(25)
                self.assertEqual(request.call_count, 3)
                self.assertTrue(limited.closed)
                self.assertTrue(missing.closed)

    def test_invalid_policy(self):
        for data in (["approved/*"], ["approved/tool", "approved/tool"], []):
            with (
                patch.object(Path, "read_text", return_value=json.dumps(data)),
                self.assertRaises(ValueError),
            ):
                policy.repositories()

    @patch("action_policy.urllib.request.urlopen")
    def test_refuse_redirect_or_unbounded_input(self, request):
        for size, url in ((1, "elsewhere"), (policy.MAX_BYTES + 1, "expected")):
            response = io.BytesIO(b"x" * size)
            response.url = url
            request.return_value = response
            with self.assertRaises(ValueError):
                policy.read_manifest("expected")


if __name__ == "__main__":
    unittest.main()
