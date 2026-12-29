#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

"""Exercise the release assembly contract without a registry or a signing identity."""

from __future__ import annotations

import hashlib
import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import release_index as release
import yaml

WORKFLOW = Path(__file__).resolve().parents[1] / "workflows" / "release-images.yml"
REVISION = "a" * 40
IMAGE = "ghcr.io/example/service"
AMD64, ARM64 = release.PLATFORMS


def sha(number: int) -> str:
    """Return a distinct synthetic digest."""
    return f"sha256:{number:064x}"


def index(*platforms: str) -> dict:
    """Build an OCI index with one BuildKit evidence descriptor per platform."""
    entries = []
    for name in platforms:
        i = release.PLATFORMS.index(name)
        entries.extend(
            [
                {
                    "mediaType": release.MANIFEST_MEDIA,
                    "digest": sha(i),
                    "size": 512,
                    "platform": {"os": "linux", "architecture": name.split("/")[1]},
                },
                {
                    "mediaType": release.MANIFEST_MEDIA,
                    "digest": sha(10 + i),
                    "size": 256,
                    "platform": {"os": "unknown", "architecture": "unknown"},
                    "annotations": {
                        "vnd.docker.reference.type": "attestation-manifest",
                        "vnd.docker.reference.digest": sha(i),
                    },
                },
            ]
        )
    return {"schemaVersion": 2, "mediaType": release.INDEX_MEDIA, "manifests": entries}


def configs(revision: str = REVISION) -> dict:
    """Return the two platform configurations reported by Buildx."""
    return {
        name: {
            "os": "linux",
            "architecture": name.split("/")[1],
            "config": {"Labels": {"org.opencontainers.image.revision": revision}},
        }
        for name in release.PLATFORMS
    }


class ReleaseIndexTest(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.work = Path(self.directory.name)

    def test_manual_plan_uses_the_source_tag_input(self) -> None:
        steps = yaml.safe_load(WORKFLOW.read_text(encoding="utf-8"))["jobs"]["plan"]["steps"]
        decide = next(step for step in steps if step.get("id") == "decide")
        source = next(step for step in steps if step.get("id") == "source-tag")
        self.assertIn("type=sha", source["with"]["tags"])
        output = self.work / "outputs"
        env = {
            "PATH": os.environ["PATH"],
            "GITHUB_OUTPUT": str(output),
            "GITHUB_STEP_SUMMARY": str(self.work / "summary"),
            "EVENT_NAME": "workflow_dispatch",
        }
        if decide["env"].get("SOURCE_TAG") == "${{ steps.source-tag.outputs.version }}":
            env["SOURCE_TAG"] = "sha-1234567"
        result = subprocess.run(
            ["bash", "-c", decide["run"]], env=env, check=False, capture_output=True, text=True
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("a manual run always builds", result.stdout)
        self.assertIn("skip=false", output.read_text(encoding="utf-8"))

    def test_signing_trials_check_raw_index_and_stage_evidence_only_for_tag_pushes(self) -> None:
        steps = yaml.safe_load(WORKFLOW.read_text(encoding="utf-8"))["jobs"]["sign"]["steps"]
        read = next(step for step in steps if "imagetools inspect --raw" in step.get("run", ""))
        self.assertNotIn("if", read)
        self.assertNotIn("continue-on-error", read)
        self.assertEqual(read["id"], "verified_index")
        self.assertIn("steps.verified_index.outcome == 'success'", steps[-1]["if"])
        data = json.dumps(index(AMD64, ARM64))
        env = {
            "PATH": os.environ["PATH"],
            "RUNNER_TEMP": str(self.work),
            "IMAGE": IMAGE,
            "DIGEST": f"sha256:{hashlib.sha256(data.encode()).hexdigest()}",
        }
        command = (
            'docker() { [[ "$*" == "buildx imagetools inspect --raw $IMAGE@$DIGEST" ]] '
            '&& printf "%s" "$RAW"; }\n' + read["run"]
        )
        for raw, valid in (("{}", False), (data, True), (data + "\n", True)):
            result = subprocess.run(
                ["bash", "-c", command], env={**env, "RAW": raw}, capture_output=True, check=False
            )
            self.assertEqual(result.returncode == 0, valid, result.stderr)
            if valid:
                self.assertEqual((self.work / "index.json").read_bytes(), data.encode())

        proof = self.work / "proof"
        self.assertFalse(proof.exists())
        stage = next(step for step in steps if "index.sigstore.json" in step.get("run", ""))
        upload = next(step for step in steps if "actions/upload-artifact@" in step.get("uses", ""))
        self.assertEqual(stage["if"], "github.event_name == 'push' && github.ref_type == 'tag'")
        self.assertEqual(upload["if"], stage["if"])
        bundle = self.work / "bundle"
        bundle.write_bytes(b"synthetic bundle")
        subprocess.run(["bash", "-c", stage["run"]], env={**env, "BUNDLE": str(bundle)}, check=True)
        self.assertEqual((proof / "index.json").read_bytes(), data.encode())
        self.assertEqual((proof / "index.sigstore.json").read_bytes(), bundle.read_bytes())

    def test_requires_exactly_two_distinct_platforms(self) -> None:
        for bad in (index(AMD64), index(AMD64, ARM64, ARM64), index()):
            with self.assertRaises(ValueError):
                release.children(bad, release.PLATFORMS)
        repeated = index(AMD64, ARM64)
        repeated["manifests"][2]["digest"] = sha(0)
        with self.assertRaises(ValueError):
            release.children(repeated, release.PLATFORMS)

    def test_requires_positive_integer_sizes_for_runtime_and_evidence(self) -> None:
        for position in (0, 1):
            for size in (None, False, True, 0, -1, 1.5, "512"):
                with self.subTest(position=position, size=size):
                    bad = index(AMD64, ARM64)
                    descriptor = bad["manifests"][position]
                    if size is None:
                        del descriptor["size"]
                    else:
                        descriptor["size"] = size
                    with self.assertRaisesRegex(ValueError, "manifest size"):
                        release.children(bad, release.PLATFORMS)

    def test_requires_complete_attestation_coverage(self) -> None:
        bad = index(AMD64, ARM64)
        bad["manifests"][1]["annotations"]["vnd.docker.reference.digest"] = sha(1)
        with self.assertRaises(ValueError):
            release.children(bad, release.PLATFORMS)

    def test_rejects_mixed_revisions_and_wrong_platform_config(self) -> None:
        bad = configs()
        bad[ARM64] = configs("b" * 40)[ARM64]
        swapped = configs()
        swapped[AMD64] = swapped[ARM64]
        for configuration in (bad, swapped, configs("b" * 40)):
            with (
                patch.object(release, "inspect", side_effect=[index(AMD64, ARM64), configuration]),
                self.assertRaises(ValueError),
            ):
                release.checked_index(f"{IMAGE}@{sha(3)}", REVISION)

    def test_assembly_uses_the_returned_index_and_verifies_each_child(self) -> None:
        for i, platform in enumerate(release.PLATFORMS):
            folder = self.work / f"digest-backend-{platform.replace('/', '-')}"
            folder.mkdir()
            (folder / "digest").write_text(sha(i + 2), encoding="utf-8")
        metadata = self.work / "backend.json"
        metadata.write_text(
            json.dumps(
                {"containerimage.descriptor": {"digest": sha(4), "mediaType": release.INDEX_MEDIA}}
            ),
            encoding="utf-8",
        )
        with (
            patch.object(release.subprocess, "run") as buildx,
            patch.object(
                release,
                "inspect",
                side_effect=[index(AMD64), index(ARM64), index(AMD64, ARM64), configs()],
            ) as lookup,
        ):
            result = release.assemble(IMAGE, "backend", self.work, REVISION)
            self.assertEqual(
                result,
                (
                    sha(4),
                    {
                        AMD64: release.PlatformManifests(sha(0), sha(10), 512, 256),
                        ARM64: release.PlatformManifests(sha(1), sha(11), 512, 256),
                    },
                ),
            )
            self.assertEqual(
                buildx.call_args.args[0][-2:], [f"{IMAGE}@{sha(2)}", f"{IMAGE}@{sha(3)}"]
            )
            self.assertEqual(lookup.call_args.args[0], f"{IMAGE}@{sha(4)}")
        for changed in (
            release.PlatformManifests(sha(0), sha(10), 513, 256),
            release.PlatformManifests(sha(0), sha(10), 512, 257),
            release.PlatformManifests(sha(5), sha(10), 512, 256),
            release.PlatformManifests(sha(0), sha(15), 512, 256),
        ):
            with (
                patch.object(release, "create_index", return_value=sha(4)),
                patch.object(release, "inspect", side_effect=[index(AMD64), index(ARM64)]),
                patch.object(release, "checked_index", return_value={**result[1], AMD64: changed}),
                self.assertRaises(ValueError),
            ):
                release.assemble(IMAGE, "backend", self.work, REVISION)

    def test_reuse_never_resolves_a_tag_and_preserves_bundle_results(self) -> None:
        output = self.work / "outputs"
        planned = {name: sha(i) for i, name in enumerate(release.SERVICES)}
        env = {
            "RUNNER_TEMP": str(self.work),
            "GITHUB_SHA": REVISION,
            "GITHUB_OUTPUT": str(output),
            "GITHUB_STEP_SUMMARY": str(self.work / "summary"),
            "IMAGE_PREFIX": IMAGE,
            "CONFIG_DIGEST": sha(4),
            "SPI_DIGEST": sha(5),
            "REUSED_MODULES": json.dumps(list(planned)),
            "PLANNED_DIGESTS": json.dumps(planned),
            "BUILD_MATRIX": "[]",
        }
        with patch.dict(os.environ, env), patch.object(release, "checked_index") as verify:
            release.release()
            values = dict(
                line.split("=", 1) for line in output.read_text(encoding="utf-8").splitlines()
            )
            expected = {**planned, "config": sha(4), "keycloak-spi": sha(5)}
            self.assertEqual(json.loads(values["digests"]), expected)
            summary = (self.work / "summary").read_text(encoding="utf-8")
            self.assertEqual(summary.count("(verified reuse)"), len(planned))
            for module, digest in expected.items():
                verify.assert_any_call(
                    f"{IMAGE}-{module}@{digest}", None if module in planned else REVISION
                )
            with (
                patch.dict(
                    os.environ, BUILD_MATRIX='[{"module":"backend","platform":"linux/amd64"}]'
                ),
                self.assertRaises(ValueError),
            ):
                release.release()
            for value in (
                {},
                {**planned, "backend": "sha256:invalid"},
                {**planned, "extra": sha(6)},
            ):
                with (
                    patch.dict(os.environ, PLANNED_DIGESTS=json.dumps(value)),
                    self.assertRaises(ValueError),
                ):
                    release.release()


if __name__ == "__main__":
    unittest.main()
