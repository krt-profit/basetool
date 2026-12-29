"""Check release provenance and the update boundary without external services."""

import hashlib
import subprocess
import tempfile
import unittest
from datetime import date
from pathlib import Path
from unittest.mock import Mock, patch

import native_release_evidence as evidence
import native_tool_updates as updates


class NativeEvidenceTest(unittest.TestCase):
    """Enforce the per-publisher evidence policy before either job can change pins."""

    @patch.object(evidence, "_verify")
    def test_release_and_signer_policy(self, verify):
        for tool, version, tag in (
            (updates.TOOLS[0], "0.17.8", "0.17.8"),
            (updates.TOOLS[1], "3.15.0", "v3.15.0"),
        ):
            names = tool.artifact_names(version).values()
            digest = hashlib.sha256(b"asset").hexdigest()
            release = updates.Release(
                version, date.today(), "", digests={name: f"sha256:{digest}" for name in names}
            )
            verify.reset_mock()
            updates.release_checksums(tool, lambda _: b"asset", release)
            calls = [call.args for call in verify.call_args_list]
            assets = [args for args in calls if args[:3] == ("gh", "release", "verify-asset")]
            self.assertEqual([Path(args[4]).name for args in assets], list(names))
            for args in assets:
                self.assertEqual(args[3], tag)
                self.assertEqual(args[5:], ("--repo", tool.source.repo))
            attestations = [args for args in calls if args[:3] == ("gh", "attestation", "verify")]
            self.assertEqual(len(attestations), len(names) if tool.key == "ruff" else 0)
            for args in attestations:
                self.assertEqual(
                    args[4:],
                    (
                        "--repo",
                        "astral-sh/ruff",
                        "--signer-workflow",
                        "astral-sh/ruff/.github/workflows/release.yml",
                        "--predicate-type",
                        "https://slsa.dev/provenance/v1",
                    ),
                )

    def test_changed_archive_and_unknown_publisher(self):
        for repo, archive in ((evidence.RUFF, b"changed"), ("example/other", b"asset")):
            with self.subTest(repo=repo), self.assertRaises(updates.UpdateError):
                evidence.github_asset(
                    Mock(return_value=archive),
                    repo,
                    "1.2.3",
                    "asset",
                    hashlib.sha256(b"asset").hexdigest(),
                )

    def test_node_requires_reviewed_keys_and_identical_authenticated_contents(self):
        files = {
            evidence.NODE_KEYRING: b"keys",
            "manifest": b"published\n",
            "manifest.asc": b"signed",
        }
        with patch.object(evidence, "NODE_KEYRING_SHA256", hashlib.sha256(b"keys").hexdigest()):
            with patch.object(evidence, "_verify", return_value=b"published\n") as verify:
                self.assertEqual(
                    evidence.node_manifest(files.__getitem__, "manifest"), "published\n"
                )
                self.assertEqual(verify.call_args.args[0], "gpgv")
                self.assertIn("--keyring", verify.call_args.args)
            for contents in (b"", b"changed\n"):
                with (
                    patch.object(evidence, "_verify", return_value=contents),
                    self.assertRaises(updates.UpdateError),
                ):
                    evidence.node_manifest(files.__getitem__, "manifest")
            files[evidence.NODE_KEYRING] = b"changed"
            with self.assertRaisesRegex(updates.UpdateError, "keyring"):
                evidence.node_manifest(files.__getitem__, "manifest")

    def test_missing_evidence_leaves_both_files_untouched(self):
        files = updates._fixture_fetch()
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "gradle").mkdir()
            fixtures = {
                updates.CATALOG: updates._FIXTURE_CATALOG,
                updates.METADATA: updates._fixture_metadata(),
            }
            for file, contents in fixtures.items():
                (root / file).write_text(contents, encoding="utf-8")
            for failure in (FileNotFoundError(), subprocess.CalledProcessError(1, ["gh"])):
                with (
                    patch.object(subprocess, "run", side_effect=failure),
                    self.assertRaises(updates.UpdateError),
                ):
                    updates.propose(
                        root, files.__getitem__, date(2026, 11, 17), updates.DEFAULT_COOLDOWN_DAYS
                    )
                for file, contents in fixtures.items():
                    self.assertEqual((root / file).read_text(encoding="utf-8"), contents)


if __name__ == "__main__":
    unittest.main()
