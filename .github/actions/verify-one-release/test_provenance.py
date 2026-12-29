"""Exercise the provenance gate and both promotion job graphs."""

import json
import re
import subprocess
import unittest
from pathlib import Path
from unittest.mock import patch

import yaml
from verify_provenance import IDENTITY, MODULES, PREDICATE, REPO, verify_release

CURRENT = "a" * 40
PRIOR = "b" * 40
DIGESTS = {module: f"sha256:{i:064x}" for i, module in enumerate(MODULES)}
ORIGINS = dict.fromkeys(MODULES, CURRENT)


def evidence(command, **options):
    ref = command[3].removeprefix("oci://")
    image, digest = ref.split("@")
    statement = {
        "predicateType": PREDICATE,
        "subject": [{"name": image, "digest": {"sha256": digest.removeprefix("sha256:")}}],
    }
    result = {"verificationResult": {"statement": statement}}
    return subprocess.CompletedProcess(command, 0, stdout=json.dumps([result]))


class HistoryTest(unittest.TestCase):
    @patch("verify_provenance.subprocess.run")
    def test_paginated_history_is_supplied_to_both_checks(self, run):
        def respond(command, **options):
            if command[1] == "api":
                self.assertIn("--paginate", command)
                self.assertIn(".attestations[].bundle", command)
                self.assertTrue(options["check"])
                for entry in range(101):
                    options["stdout"].write(json.dumps({"index": entry}).encode() + b"\n")
                return subprocess.CompletedProcess(command, 0)
            bundle = Path(command[command.index("--bundle") + 1])
            rows = bundle.read_text(encoding="utf-8").splitlines()
            self.assertEqual(list(range(101)), [json.loads(row)["index"] for row in rows])
            return evidence(command)

        run.side_effect = respond
        verify_release(DIGESTS, {**ORIGINS, "backend": PRIOR}, CURRENT)
        self.assertEqual(2 * len(MODULES) + 1, run.call_count)

    @patch("verify_provenance.subprocess.run")
    def test_unavailable_history_stops_verification(self, run):
        with self.assertRaisesRegex(ValueError, "No attestations"):
            verify_release(DIGESTS, ORIGINS, CURRENT)
        run.side_effect = subprocess.CalledProcessError(1, ["gh", "api"])
        with self.assertRaises(subprocess.CalledProcessError):
            verify_release(DIGESTS, ORIGINS, CURRENT)


class ProvenanceTest(unittest.TestCase):
    def setUp(self):
        self.enterContext(patch("verify_provenance.download_history"))

    @patch("verify_provenance.subprocess.run", side_effect=evidence)
    def test_exact_subjects_and_sources(self, run):
        verify_release(DIGESTS, ORIGINS, CURRENT)
        self.assertEqual(len(MODULES), run.call_count)
        for module, call in zip(MODULES, run.call_args_list):
            args = call.args[0]
            self.assertEqual(["gh", "attestation", "verify"], args[:3])
            self.assertEqual(f"oci://ghcr.io/{REPO}-{module}@{DIGESTS[module]}", args[3])
            self.assertEqual(REPO, args[args.index("--repo") + 1])
            self.assertEqual(CURRENT, args[args.index("--source-digest") + 1])
            self.assertEqual(IDENTITY, args[args.index("--cert-identity-regex") + 1])
            self.assertIn("--deny-self-hosted-runners", args)
            self.assertTrue(call.kwargs["check"])
        path = f"https://github.com/{REPO}/.github/workflows/"
        for ref in ("heads/main", "tags/v1.2.3"):
            self.assertRegex(f"{path}release-images.yml@refs/{ref}", IDENTITY)
        for suffix in ("promote.yml@refs/heads/main", "release-images.yml@refs/heads/other"):
            self.assertIsNone(re.fullmatch(IDENTITY, path + suffix))

    @patch("verify_provenance.subprocess.run", side_effect=evidence)
    def test_reuse_needs_origin_and_release(self, run):
        origins = {**ORIGINS, "backend": PRIOR}
        self.assertIn("1 reused", verify_release(DIGESTS, origins, CURRENT))
        calls = [c.args[0] for c in run.call_args_list if "-backend@" in c.args[0][3]]
        self.assertEqual([PRIOR, CURRENT], [c[c.index("--source-digest") + 1] for c in calls])
        for failure in (PRIOR, CURRENT):

            def refuse(command, blocked=failure, **options):
                if "-backend@" in command[3] and blocked in command:
                    raise subprocess.CalledProcessError(1, command)
                return evidence(command)

            run.side_effect = refuse
            with self.assertRaises(subprocess.CalledProcessError):
                verify_release(DIGESTS, origins, CURRENT)

    @patch("verify_provenance.subprocess.run")
    def test_invalid_or_missing_evidence(self, run):
        for result in ("[]", "not-json", evidence(["", "", "", "other@sha256:0"]).stdout):
            run.return_value.stdout = result
            with self.assertRaises(ValueError):
                verify_release(DIGESTS, ORIGINS, CURRENT)
        run.side_effect = subprocess.TimeoutExpired("gh", 90)
        with self.assertRaises(subprocess.TimeoutExpired):
            verify_release(DIGESTS, ORIGINS, CURRENT)

    @patch("verify_provenance.subprocess.run")
    def test_incomplete_or_inconsistent_release(self, run):
        for origins in ({}, {**ORIGINS, "config": PRIOR}, {**ORIGINS, "backend": "branch"}):
            with self.assertRaises(ValueError):
                verify_release(DIGESTS, origins, CURRENT)
        with self.assertRaises(ValueError):
            verify_release({**DIGESTS, "extra": DIGESTS["backend"]}, ORIGINS, CURRENT)
        run.assert_not_called()

    def test_provenance_precedes_each_approval(self):
        action = Path(__file__).resolve().parent
        definition = yaml.safe_load((action / "action.yml").read_text(encoding="utf-8"))
        self.assertIn("verify_provenance.py", definition["runs"]["steps"][-1]["run"])
        for name in ("promote.yml", "promote-testing.yml"):
            workflow = action.parents[1] / "workflows" / name
            jobs = yaml.safe_load(workflow.read_text(encoding="utf-8"))["jobs"]
            self.assertEqual("resolve", jobs["verify"]["needs"])
            self.assertEqual({"verify", "resolve"}, set(jobs["same-revision"]["needs"]))
            self.assertEqual("read", jobs["same-revision"]["permissions"]["attestations"])
            expected = {"validate-inputs", "resolve", "same-revision"}
            if name == "promote.yml":
                expected.update(("scan", "host-scripts"))
            self.assertEqual(expected, set(jobs["approve"]["needs"]))
            self.assertIn("approve", jobs["promote"]["needs"])


if __name__ == "__main__":
    unittest.main()
