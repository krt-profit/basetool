"""Exercise the base policy, platform evidence and urgent refresh without network access."""

from __future__ import annotations

import copy
import io
import json
import os
import runpy
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import base_evidence as evidence
import base_policy as policy
import refresh_bases as refresh
import yaml

NOW = 1_800_000_000
RUN = "700-1"
REVISION = "a" * 40


def workflow_jobs(name: str) -> dict:
    """Load the job graph and resolve reusable step anchors."""
    path = Path(f".github/workflows/{name}.yml")
    return yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)["jobs"]


def digest(value: str) -> str:
    """Derive deterministic, distinct digests for synthetic evidence."""
    return policy.checksum(value.encode())


def record(run=RUN, issued=NOW):
    """Build a complete synthetic pair with two native manifests per index."""
    return {
        "revision": REVISION,
        "run": run,
        "issued": issued,
        "inputs": policy.recipe_inputs(),
        "images": {
            name: {
                "digest": digest(name + run),
                "platforms": {
                    arch: {
                        key: digest(name + arch + run + key)
                        for key in ("digest", "inventory", "scan", "sbom")
                    }
                    for arch in policy.ARCHES
                },
            }
            for name in policy.RECIPES
        },
    }


def scan_report(ref="example", arch="amd64", findings=()):
    """Return one Trivy OS package result with optionally fixable findings."""
    return {
        "ArtifactName": ref,
        "Metadata": {"ImageConfig": {"os": "linux", "architecture": arch}},
        "Results": [
            {
                "Class": "os-pkgs",
                "Packages": [{"Name": "sample", "Version": "1.0", "Arch": arch}],
                "Vulnerabilities": list(findings),
            }
        ],
    }


class RuntimeBaseTest(unittest.TestCase):
    def setUp(self):
        capture = patch("sys.stdout", new_callable=io.StringIO)
        self.log = capture.start()
        self.addCleanup(capture.stop)
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        declared = json.loads(policy.LOCK.read_bytes())
        local = {}
        for name, path in policy.RECIPES.items():
            local[name] = self.root / name
            text = path.read_text(encoding="utf-8")
            self.assertIn(policy.pin(name, declared["current"]), text.splitlines())
            text = text.replace(policy.pin(name, declared["current"]), policy.pin(name, None))
            local[name].write_text(text, encoding="utf-8")
        files = patch.dict(policy.RECIPES, local)
        files.start()
        self.addCleanup(files.stop)
        new_lock = patch.object(policy, "LOCK", self.root / "lock.json")
        new_lock.start()
        self.addCleanup(new_lock.stop)
        self.empty = {"current": None, "previous": None}
        self.first = record()
        policy.select(self.empty, self.first)
        self.lock = json.loads(policy.LOCK.read_bytes())

    def test_exact_native_coverage(self):
        platforms = self.first["images"]["app"]["platforms"]
        images = [
            {"platform": {"architecture": arch, "os": "linux"}, "digest": platform["digest"]}
            for arch, platform in platforms.items()
        ]
        evidence.check_index({"manifests": list(reversed(images))}, platforms)
        for incomplete in (
            images[:1],
            images + images,
            [images[0], images[0]],
            [images[0], images[1] | {"digest": digest("wrong")}],
            [images[0], images[1] | {"platform": {"architecture": "arm64", "os": "other"}}],
        ):
            with self.subTest(manifests=incomplete), self.assertRaises(ValueError):
                evidence.check_index({"manifests": incomplete}, platforms)

    def test_inventory_and_sbom(self):
        image = digest("app")
        data = scan_report(f"{policy.repository('app')}@{image}")
        (self.root / "scan.json").write_text(json.dumps(data), encoding="utf-8")
        (self.root / "inventory.json").write_text(
            json.dumps(evidence.packages(data)), encoding="utf-8"
        )
        sbom = {
            "bomFormat": "CycloneDX",
            "metadata": {"component": {"type": "container", "name": data["ArtifactName"]}},
            "components": [{"name": "sample"}],
        }
        path = self.root / "sbom.json"
        path.write_text(json.dumps(sbom), encoding="utf-8")
        report = evidence.inspect_scan("app", "amd64", image, self.root)
        self.assertEqual(report["digest"], image)
        with self.assertRaises(ValueError):
            evidence.inspect_scan("app", "arm64", image, self.root)
        with self.assertRaises(ValueError):
            evidence.inspect_scan("keycloak", "amd64", image, self.root)
        with self.assertRaises(ValueError):
            evidence.packages({"Results": []})
        for name in ("inventory", "sbom"):
            file = self.root / f"{name}.json"
            original = file.read_bytes()
            file.write_text("[]", encoding="utf-8")
            with self.assertRaises((ValueError, TypeError)):
                evidence.inspect_scan("app", "amd64", image, self.root)
            file.write_bytes(original)
        sbom["metadata"]["component"]["name"] = "unrelated"
        path.write_text(json.dumps(sbom), encoding="utf-8")
        with self.assertRaises(ValueError):
            evidence.inspect_scan("app", "amd64", image, self.root)

    @patch.dict(os.environ, GITHUB_SHA=REVISION)
    @patch("refresh_bases.time.time", return_value=NOW)
    @patch("refresh_bases.publish_index")
    @patch("refresh_bases.subprocess.run")
    def test_signing_covers_both_indexes_and_every_platform(self, run, publish, _clock):
        publish.side_effect = list(self.first["images"].values())
        with self.assertRaises(ValueError):
            refresh.build_record(RUN, NOW - policy.DAY, self.root)
        publish.assert_not_called()
        result = refresh.build_record(RUN, NOW, self.root)
        self.assertEqual(result, self.first)
        commands = [entry.args[0] for entry in run.call_args_list]
        expected = {
            f"{policy.repository(name)}@{subject['digest']}"
            for name, image in result["images"].items()
            for subject in (image, *image["platforms"].values())
        }
        for action in ("sign", "verify"):
            subjects = [cmd[-1] for cmd in commands if cmd[:2] == ["cosign", action]]
            self.assertCountEqual(subjects, expected)
        for command in commands:
            self.assertIn(policy.binding(result), command)

    @patch("base_policy.subprocess.run")
    def test_immutable_pair(self, run):
        policy.check_lock(self.lock, NOW)
        self.assertEqual(run.call_count, 2)
        for entry in run.call_args_list:
            command = entry.args[0]
            self.assertEqual(command[:2], ["cosign", "verify"])
            self.assertIn(policy.SIGNER, command)
            self.assertIn(policy.binding(self.first), command)
            self.assertIn("@sha256:", command[-1])
            self.assertTrue(entry.kwargs["check"])
        mutated = copy.deepcopy(self.first)
        mutated["images"]["app"]["platforms"]["arm64"]["inventory"] = digest("tampered")
        self.assertNotEqual(policy.binding(self.first), policy.binding(mutated))
        mutated["images"]["app"]["platforms"].pop("arm64")
        with self.assertRaises(ValueError):
            policy.check_record(mutated, NOW)
        with self.assertRaises(ValueError):
            policy.check_record(self.first, NOW - 1)
        with self.assertRaises(ValueError):
            policy.check_transition(self.lock, self.empty)
        with self.assertRaises(ValueError):
            policy.check_lock(self.empty, NOW)

    @patch("base_policy.verify")
    def test_stale_publication_only(self, verify):
        policy.check_lock(self.lock, NOW + policy.RENEW - 1)
        self.assertNotIn("::warning::", self.log.getvalue())
        policy.check_lock(self.lock, NOW + policy.RENEW)
        self.assertIn("::warning::Runtime bases need renewal", self.log.getvalue())
        policy.check_lock(self.lock, NOW + policy.MAX_AGE, publication=True)
        policy.check_lock(self.lock, NOW + policy.MAX_AGE + 1)
        self.assertEqual(verify.call_count, 4)
        with self.assertRaises(ValueError):
            policy.check_lock(self.lock, NOW + policy.MAX_AGE + 1, publication=True)

    @patch("base_policy.verify")
    def test_reproducible_consumption(self, verify):
        recipes = {name: path.read_bytes() for name, path in policy.RECIPES.items()}
        for name, path in policy.RECIPES.items():
            text = path.read_text(encoding="utf-8")
            instruction = "apk upgrade --no-cache" if name == "app" else "dnf upgrade -y"
            self.assertIn(instruction, text.partition(policy.pin(name, self.first))[0])
            self.assertNotIn(instruction, text.partition(policy.pin(name, self.first))[2])
        policy.select(self.empty | {"current": self.first}, self.first)
        self.assertEqual(
            recipes, {name: path.read_bytes() for name, path in policy.RECIPES.items()}
        )
        policy.check_lock(self.lock, NOW)
        verify.assert_called_once_with(self.first)
        app = policy.RECIPES["app"]
        with app.open("a", encoding="utf-8") as file:
            file.write("FROM runtime-base AS unexpected\n")
        with self.assertRaises(ValueError):
            policy.check_lock(self.lock, NOW)
        app.write_bytes(recipes["app"])
        with app.open("a", encoding="utf-8") as file:
            file.write("RUN apk upgrade --no-cache\n")
        with self.assertRaises(ValueError):
            policy.check_lock(self.lock, NOW)

    @patch.dict(os.environ, GITHUB_SHA=REVISION)
    @patch("refresh_bases.verify")
    @patch("refresh_bases.scan")
    def test_urgent_patch_and_rollback(self, scan, verify):
        clean = scan_report()
        vulnerable = scan_report(findings=[{"Severity": "CRITICAL", "FixedVersion": "1.1"}])
        scan.side_effect = [clean, clean, clean, vulnerable]
        reason = refresh.refresh_reason(self.first, NOW, False, self.root)
        self.assertEqual(reason, "fix")
        self.assertEqual(scan.call_count, 4)
        self.assertEqual(refresh.refresh_reason(self.first, NOW, True, self.root), "manual")
        self.assertEqual(
            refresh.refresh_reason(self.first, NOW + policy.RENEW, False, self.root), "renewal"
        )
        updated = record("701-1", NOW + 60)
        with self.assertRaises(ValueError):
            refresh.propose(self.lock, updated, RUN, NOW + 60)
        refresh.propose(self.lock, updated, "701-1", NOW + 60)
        promoted = json.loads(policy.LOCK.read_bytes())
        policy.check_transition(self.lock, promoted)
        self.assertEqual(promoted["current"], updated)
        verify.assert_called_with(updated, platforms=True)
        with self.assertRaises(ValueError):
            refresh.rollback(self.lock, NOW + 60)
        refresh.rollback(promoted, NOW + 60)
        verify.assert_called_with(self.first, platforms=True)
        restored = json.loads(policy.LOCK.read_bytes())
        policy.check_transition(promoted, restored)
        self.assertEqual(restored["current"], self.first)
        self.assertEqual(restored["previous"], updated)
        for name, path in policy.RECIPES.items():
            self.assertIn(policy.pin(name, self.first), path.read_text(encoding="utf-8"))

    @patch.dict(os.environ, GITHUB_REPOSITORY="owner/project")
    @patch("refresh_bases.verify")
    @patch("refresh_bases.scan")
    @patch("refresh_bases.subprocess.check_output")
    def test_no_duplicate_pending_review(self, metadata, scan, verify):
        head = {
            "repo": {"full_name": "owner/project"},
            "ref": "chore/base-images-700-1",
            "sha": REVISION,
        }
        pr = {"user": {"login": "basetool-maintenance[bot]"}, "head": head}
        metadata.side_effect = [json.dumps([[pr]]), json.dumps(self.lock)]
        scan.return_value = scan_report()
        self.assertTrue(refresh.awaiting_review(self.empty, NOW, self.root))
        verify.assert_called_once_with(self.first)
        self.assertEqual(scan.call_count, 4)

    def test_review_uses_the_merged_recipe(self):
        updated = record("701-1", NOW + 60)
        promoted = {"current": updated, "previous": self.first}
        rollback = {"current": self.first, "previous": updated}
        recipe = policy.RECIPES["app"]
        recipe.write_text(
            recipe.read_text(encoding="utf-8").replace(
                "apk upgrade --no-cache", "apk upgrade --no-cache --available"
            ),
            encoding="utf-8",
        )
        policy.check_transition(self.lock, self.lock)
        policy.check_transition(promoted, rollback)
        for old, new in ((self.empty, self.lock), (self.lock, promoted)):
            with self.subTest(previous=old["current"] is not None), self.assertRaises(ValueError):
                policy.check_transition(old, new)
        updated["inputs"] = policy.recipe_inputs()
        policy.check_transition(self.lock, promoted)

    @patch("base_policy.verify")
    @patch("refresh_bases.time.time", return_value=NOW + policy.DAY)
    def test_publication_deadline_comes_from_the_approved_pair(self, _clock, verify):
        output = self.root / "output"
        with (
            patch.object(refresh, "LOCK", policy.LOCK),
            patch.dict(os.environ, GITHUB_OUTPUT=str(output)),
            patch("sys.argv", ["refresh_bases.py", "publication"]),
        ):
            refresh.main()
            verify.assert_called_once_with(self.first)
            self.assertEqual(
                output.read_text(encoding="utf-8").strip(), f"base_deadline={NOW + policy.MAX_AGE}"
            )
            output.unlink()
            verify.side_effect = ValueError("unverified")
            with self.assertRaises(ValueError):
                refresh.main()
            self.assertFalse(output.exists())
            for name, recipe in policy.RECIPES.items():
                text = recipe.read_text(encoding="utf-8")
                recipe.write_text(
                    text.replace(policy.pin(name, self.first), policy.pin(name, None)),
                    encoding="utf-8",
                )
            policy.LOCK.write_text(json.dumps(self.empty), encoding="utf-8")
            refresh.main()
            self.assertEqual(output.read_text(encoding="utf-8").strip(), "base_deadline=bootstrap")

    def test_publication_requires_a_successful_non_superseded_plan(self):
        jobs = workflow_jobs("release-images")
        steps = jobs["plan"]["steps"]
        decision = next(i for i, step in enumerate(steps) if step.get("id") == "decide")
        check = next(
            i
            for i, step in enumerate(steps)
            if "refresh_bases.py publication" in step.get("run", "")
        )
        self.assertEqual(
            steps[decision]["env"]["SOURCE_TAG"], "${{ steps.source-tag.outputs.version }}"
        )
        self.assertGreater(check, decision)
        self.assertEqual(steps[check]["if"], "steps.decide.outputs.skip == 'false'")
        for name, job in jobs.items():
            if name in ("ref-guard", "plan"):
                continue
            with self.subTest(job=name):
                self.assertIn("needs.plan.result == 'success'", job["if"])
                self.assertIn("needs.plan.outputs.skip == 'false'", job["if"])

    def test_every_registry_write_checks_the_original_deadline(self):
        release = {
            "build": "docker/build-push-action@",
            "build-config": "docker/build-push-action@",
            "build-keycloak-spi": "docker/build-push-action@",
            "merge": "release_index.py",
            "sign": "cosign sign",
            "publish": "retag-verified-digest/publish.sh",
        }
        sandbox = {"build": "push-by-digest=true", "publish": "docker buildx imagetools create"}
        for workflow, source, writes in (
            ("release-images", "plan", release),
            ("sandbox-images", "ref-guard", sandbox),
        ):
            jobs = workflow_jobs(workflow)
            output = jobs[source]["outputs"]["base_deadline"]
            self.assertEqual(output, "${{ steps.bases.outputs.base_deadline }}")
            bases = next(step for step in jobs[source]["steps"] if step.get("id") == "bases")
            self.assertIn("refresh_bases.py publication", bases["run"])
            if workflow == "sandbox-images":
                self.assertEqual(bases["if"], "env.PUBLISH == 'true'")
            for name, command in writes.items():
                with self.subTest(workflow=workflow, job=name):
                    self.assertIn(source, jobs[name]["needs"])
                    steps = jobs[name]["steps"]
                    index = next(
                        i
                        for i, step in enumerate(steps)
                        if command in step.get("uses", "") + step.get("run", "")
                    )
                    guard = steps[index - 1]
                    self.assertEqual(
                        guard["env"]["BASE_DEADLINE"],
                        "${{ needs." + source + ".outputs.base_deadline }}",
                    )
                    self.assertEqual(
                        guard.get("if"),
                        "env.PUBLISH == 'true'" if workflow == "sandbox-images" else None,
                    )
                    self.assertEqual(guard["shell"], "python")
                    self.check_deadline(guard["run"])

    @patch("time.time", return_value=NOW)
    def check_deadline(self, code, _clock):
        """Run the actual workflow step against a clock fixed at the rerun instant."""
        script = self.root / "check.py"
        script.write_text(code, encoding="utf-8")
        for value in ("bootstrap", str(NOW)):
            with patch.dict(os.environ, BASE_DEADLINE=value):
                runpy.run_path(str(script))
        for value in ("", "invalid", str(NOW - 1)):
            with (
                patch.dict(os.environ, BASE_DEADLINE=value),
                self.assertRaises(SystemExit) as failure,
            ):
                runpy.run_path(str(script))
            self.assertNotEqual(failure.exception.code, 0)

    def test_job_permissions(self):
        path = Path(".github/workflows/base-images.yml")
        workflow = yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
        self.assertEqual(set(workflow["on"]), {"workflow_dispatch", "schedule"})
        self.assertEqual(workflow["permissions"], {})
        jobs = workflow["jobs"]
        self.assertEqual(jobs["propose"]["environment"], "maintenance")
        self.assertEqual(jobs["scan"]["needs"], ["plan", "build"])
        self.assertEqual(jobs["sign"]["needs"], ["plan", "scan"])
        self.assertEqual(jobs["propose"]["needs"], ["plan", "sign"])
        for name, job in jobs.items():
            with self.subTest(name=name):
                permissions = job["permissions"]
                self.assertEqual(permissions["contents"], "read")
                self.assertEqual(
                    permissions.get("id-token") == "write", name in ("sign", "propose")
                )
                self.assertEqual(permissions.get("packages") == "write", name in ("build", "sign"))
                self.assertEqual("maintenance-token" in json.dumps(job), name == "propose")
                self.assertNotIn("continue-on-error", json.dumps(job))


if __name__ == "__main__":
    unittest.main()
