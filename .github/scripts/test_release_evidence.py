"""Exercise offline restoration with a disposable signing key and synthetic release."""

from __future__ import annotations

import base64
import io
import json
import os
import subprocess
import tempfile
import unittest
from contextlib import chdir, redirect_stdout
from http.client import IncompleteRead
from pathlib import Path
from unittest.mock import patch

import yaml
from collect_evidence import main as collect
from collect_evidence import successful_run
from evidence_inputs import ARCHIVE, BOMS, IMAGES, REPO, SOURCE, WORKFLOW, check_inputs, sha256
from maintenance_inputs import MODULES
from publish_release import Publication, prepare_evidence, public_inputs, stage_archive
from publish_release import main as publish
from release_evidence import INDEX, PUBLISH, SIGNATURE, Release, archive, main, verify
from test_publish_release import asset
from test_release_index import AMD64, ARM64, index

RELEASE = Release("v1.2.3", "a" * 40, "b" * 40)
IMAGE_REF = f"refs/tags/{RELEASE.tag}"
MAIN = "refs/heads/main"
RUN = subprocess.run


def encode(data) -> bytes:
    """Emit canonical test input."""
    return json.dumps(data, sort_keys=True).encode()


def subject(name: str, data: bytes) -> dict:
    """Bind a synthetic signed subject."""
    return {"name": name, "digest": {"sha256": sha256(data)}}


def fixture() -> dict[str, bytes]:
    """Represent an older schema-v1 release unrelated to any published version."""
    files = dict.fromkeys(SOURCE | BOMS, b"fixture")
    files[WORKFLOW] = b"env:\n  TRIVY_VERSION: v1.2.3\n"
    for module in MODULES:
        path = f"{module}/docs/{module}-bom"
        bom = encode(
            {
                "bomFormat": "CycloneDX",
                "specVersion": "1.6",
                "serialNumber": "fixture",
                "metadata": {"component": {"name": module, "version": "1.2.3"}},
                "components": [{"bom-ref": "fixture"}],
            }
        )
        files[path + ".json"] = bom
        files[path + ".xml"] = (
            '<bom xmlns="http://cyclonedx.org/schema/bom/1.6" serialNumber="fixture">'
            f"<metadata><component><name>{module}</name><version>1.2.3</version></component></metadata>"
            '<components><component bom-ref="fixture"/></components></bom>'
        ).encode()
        files[f"scan-{module}/counts.json"] = encode(
            {
                "trivy": "v1.2.3",
                "sha256": sha256(bom),
                "high": 1,
                "critical": 0,
            }
        )
    return files


class Restoration(unittest.TestCase):
    """Replace only the external Sigstore verifier with a local OpenSSL test authority."""

    def setUp(self):
        self.work = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.trust = self.work / "trusted-root.jsonl"
        self.key = self.work / "key"
        RUN(["openssl", "genpkey", "-algorithm", "ED25519", "-out", self.key], check=True)
        RUN(["openssl", "pkey", "-in", self.key, "-pubout", "-out", self.trust], check=True)
        self.files = fixture()
        for module in IMAGES:
            raw = encode(index(AMD64, ARM64) | {"annotations": {"module": module}})
            self.files[f"index-{module}/index.json"] = raw
            subjects = [subject(f"ghcr.io/krt-profit/basetool-{module}", raw)]
            self.files[f"index-{module}/index.sigstore.json"] = self.sign(
                WORKFLOW, IMAGE_REF, subjects
            )
        self.inputs = {
            name: data
            for name, data in self.files.items()
            if not name.startswith(("index-", "scan-"))
        }
        self.package = self.signed(self.files)
        self.enterContext(patch("release_evidence.subprocess.run", side_effect=self.local_verifier))

    def sign(self, workflow, ref, subjects):
        """Sign the fixture's policy and subjects with a per-test key."""
        statement = {
            "identity": f"https://github.com/{REPO}/{workflow}@{ref}",
            "source": RELEASE.merge,
            "ref": ref,
            "subject": subjects,
        }
        message = self.work / "message"
        message.write_bytes(encode(statement))
        result = RUN(
            ["openssl", "pkeyutl", "-sign", "-rawin", "-inkey", self.key, "-in", message],
            check=True,
            capture_output=True,
        )
        return encode(
            {"statement": statement, "signature": base64.b64encode(result.stdout).decode()}
        )

    def signed(self, files):
        manifest = RELEASE.index(files)
        subjects = [subject(Path(name).name, files[name]) for name in BOMS]
        signature = self.sign(PUBLISH, MAIN, [*subjects, subject(INDEX, manifest)])
        return files | {INDEX: manifest, SIGNATURE: signature}

    def local_verifier(self, command, **_):
        """Reject every network command and enforce the real verifier's policy flags."""
        self.assertEqual(command[:3], ["gh", "attestation", "verify"])
        self.assertIn("--deny-self-hosted-runners", command)

        def option(flag):
            return command[command.index(flag) + 1]

        self.assertEqual(option("--repo"), REPO)
        self.assertEqual(option("--predicate-type"), "https://slsa.dev/provenance/v1")
        self.assertEqual(option("--format"), "json")
        proof = json.loads(Path(option("--bundle")).read_bytes())
        claim = proof["statement"]
        message = self.work / "message"
        message.write_bytes(encode(claim))
        signature = self.work / "signature"
        signature.write_bytes(base64.b64decode(proof["signature"]))
        RUN(
            [
                "openssl",
                "pkeyutl",
                "-verify",
                "-rawin",
                "-pubin",
                "-inkey",
                option("--custom-trusted-root"),
                "-in",
                message,
                "-sigfile",
                signature,
            ],
            check=True,
            capture_output=True,
        )
        self.assertEqual(option("--source-ref"), claim["ref"])
        self.assertEqual(option("--cert-identity"), claim["identity"])
        if option("--source-digest") != claim["source"]:
            raise ValueError("Wrong source")
        return subprocess.CompletedProcess(
            command, 0, stdout=encode([{"verificationResult": {"statement": claim}}])
        )

    def test_restore_with_no_checkout_or_upstream(self):
        path = self.work / ARCHIVE
        path.write_bytes(archive(self.package))
        dest = self.work / "restored"
        args = [
            "verify",
            str(path),
            "--trust",
            str(self.trust),
            "--merge",
            RELEASE.merge,
            "--object",
            RELEASE.object_id,
            "--tag",
            RELEASE.tag,
            "--restore",
            str(dest),
        ]
        with patch("sys.argv", args), patch.dict(os.environ, {}, clear=True):
            main()
        self.assertEqual({name: (dest / name).read_bytes() for name in self.files}, self.files)

    def test_changed_subject_signature_or_source(self):
        for name in (
            INDEX,
            "gradle/verification-metadata.xml",
            "scan-backend/counts.json",
            "../secret",
        ):
            changed = self.package | {name: b"tampered"}
            with self.subTest(name=name), self.assertRaises(ValueError):
                verify(archive(changed), RELEASE, self.trust)
        for release in (
            Release("v1.2.4", RELEASE.merge, RELEASE.object_id),
            Release(RELEASE.tag, "d" * 40, RELEASE.object_id),
            Release(RELEASE.tag, RELEASE.merge, "c" * 40),
        ):
            with self.assertRaises(ValueError):
                verify(archive(self.package), release, self.trust)
        proof = json.loads(self.package[SIGNATURE])
        proof["statement"]["subject"].pop()
        with self.assertRaises(subprocess.CalledProcessError):
            verify(archive(self.package | {SIGNATURE: encode(proof)}), RELEASE, self.trust)
        moved = self.files | {
            "index-backend/index.sigstore.json": self.files["index-config/index.sigstore.json"]
        }
        with self.assertRaises(ValueError):
            verify(archive(self.signed(moved)), RELEASE, self.trust)

    def test_extra_scan_fields_and_archive_metadata_are_not_public(self):
        name = "scan-ingest/counts.json"
        report = json.loads(self.files[name])
        for extra in (
            {"logs": "private"},
            {"critical": True},
            {"sha256": "0" * 64},
            {"trivy": "other"},
        ):
            with self.assertRaises(ValueError):
                check_inputs(self.files | {name: encode(report | extra)}, "1.2.3")
        for pin in (b"v1.2.30", b"v1.2.3-rc1"):
            with self.subTest(pin=pin), self.assertRaises(ValueError):
                check_inputs(self.files | {WORKFLOW: b"env:\n  TRIVY_VERSION: " + pin}, "1.2.3")
        with self.assertRaises(ValueError):
            verify(archive(self.package) + b"hidden", RELEASE, self.trust)

    def test_native_image_requires_archived_rust_inputs(self):
        files = self.files | {
            "docker/app/Dockerfile": b"COPY healthcheck/Cargo.lock ./",
            "healthcheck/Cargo.toml": b"manifest",
            "healthcheck/Cargo.lock": b"lock",
            "healthcheck/oss-components.json": b"inventory",
            "scripts/healthcheck-notices.py": b"generator",
        }
        check_inputs(files, "1.2.3")
        del files["healthcheck/Cargo.lock"]
        with self.assertRaises(ValueError):
            check_inputs(files, "1.2.3")

    def test_validate_active_base_pins_offline(self):
        pin = {
            "digest": "sha256:" + "1" * 64,
            "scan": "sha256:" + "2" * 64,
            "inventory": "sha256:" + sha256(b"packages"),
            "sbom": "sha256:" + sha256(b"bom"),
        }
        record = {"digest": "sha256:" + "3" * 64, "platforms": {"amd64": pin, "arm64": pin}}
        lock = {"current": {"run": "123-4", "images": {"app": record, "keycloak": record}}}
        files = self.files | {
            "docker/base-images.json": encode(lock),
            ".github/workflows/base-images.yml": b"fixture",
        }
        for image in ("app", "keycloak"):
            for arch in ("amd64", "arm64"):
                files[f"base-{image}-{arch}-123-4/inventory.json"] = b"packages"
                files[f"base-{image}-{arch}-123-4/sbom.json"] = b"bom"
        check_inputs(files, "1.2.3")
        with self.assertRaises(ValueError):
            check_inputs(files | {"base-app-arm64-123-4/sbom.json": b"modified"}, "1.2.3")
        del files["base-keycloak-amd64-123-4/inventory.json"]
        with self.assertRaises(ValueError):
            check_inputs(files, "1.2.3")

    def test_new_publication_checks_the_staged_inputs_before_and_after_signing(self):
        publication = Publication(RELEASE.tag, RELEASE.object_id, RELEASE.merge, "notes", {})
        for name in self.files.keys() - self.inputs.keys():
            path = self.work / "proofs" / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(self.files[name])
        proof = self.work / SIGNATURE
        proof.write_bytes(self.package[SIGNATURE])
        with (
            chdir(self.work),
            patch("publish_release.public_inputs", return_value=self.inputs),
            patch("publish_release.find_release", return_value=None),
            patch("publish_release.Publication.verify_tag"),
            patch.dict(os.environ, {"PROVENANCE": str(proof), "STAGED": "false"}),
        ):
            with self.assertRaisesRegex(ValueError, "No signed archive or fresh evidence"):
                prepare_evidence(publication, RELEASE, self.work)
            os.environ["STAGED"] = "true"
            self.assertEqual(prepare_evidence(publication, RELEASE, self.work), ("new", True))
            self.assertEqual(Path(INDEX).read_bytes(), self.package[INDEX])
            stage_archive(RELEASE, self.work)
            self.assertEqual((self.work / ARCHIVE).read_bytes(), archive(self.package))
            (self.work / "proofs" / "scan-backend" / "counts.json").write_bytes(b"{}")
            with self.assertRaises(ValueError):
                stage_archive(RELEASE, self.work)

    def test_writer_requires_provenance_of_the_exact_staged_zip(self):
        data = archive(self.package)
        path = self.work / ARCHIVE
        path.write_bytes(data)
        proof = self.work / "zip.sigstore.json"
        notes = self.work / "release-notes"
        notes.write_text("notes", encoding="utf-8")
        env = {
            "GITHUB_REPOSITORY": REPO,
            "GITHUB_SHA": RELEASE.merge,
            "TAG_OBJECT": RELEASE.object_id,
            "VERSION": RELEASE.tag[1:],
            "RUNNER_TEMP": str(self.work),
            "NOTES": str(notes),
            "GITHUB_RUN_ID": "42",
            "GITHUB_STEP_SUMMARY": str(self.work / "summary"),
            "DRAFT_TARGET": "new",
            "ZIP_PROVENANCE": str(proof),
        }
        with (
            patch.dict(os.environ, env),
            patch("sys.argv", ["publish_release.py", "publish"]),
            patch("publish_release.public_inputs", return_value=self.inputs),
            patch("publish_release.inventory", return_value={}),
            patch("publish_release.Publication.publish", autospec=True) as write,
        ):
            expected = subject(ARCHIVE, data)
            for claims in (
                [subject(ARCHIVE, b"other bytes")],
                [subject("other.zip", data)],
                [expected, expected],
            ):
                proof.write_bytes(self.sign(PUBLISH, MAIN, claims))
                with self.assertRaises(ValueError):
                    publish()
                write.assert_not_called()
            proof.write_bytes(self.sign(PUBLISH, MAIN, [expected]))
            publish()
            write.assert_called_once()
            self.assertEqual(write.call_args.args[0].assets[ARCHIVE], data)

    def test_published_release_missing_proof_cannot_be_repaired(self):
        publication = Publication(RELEASE.tag, RELEASE.object_id, RELEASE.merge, "notes", {})
        with (
            patch("publish_release.public_inputs", return_value=self.inputs),
            patch(
                "publish_release.find_release",
                return_value={
                    "assets": [],
                    "tag_name": RELEASE.tag,
                    "prerelease": False,
                    "draft": False,
                    "immutable": True,
                },
            ),
            patch("publish_release.Publication.verify_tag"),
            self.assertRaisesRegex(ValueError, "lacks signed evidence"),
        ):
            prepare_evidence(publication, RELEASE, self.work)

    def test_truncated_release_listing_requires_archive_recovery(self):
        output = self.work / "collector-output"
        env = {"VERSION": RELEASE.tag[1:], "GITHUB_OUTPUT": str(output)}
        with (
            patch.dict(os.environ, env),
            patch("collect_evidence.find_release", side_effect=IncompleteRead(b"partial body")),
            redirect_stdout(io.StringIO()) as log,
        ):
            collect()
        self.assertIn("IncompleteRead", log.getvalue())
        self.assertNotIn("partial body", log.getvalue())
        self.assertEqual(output.read_text(encoding="utf-8"), "staged=false\n")

    def test_only_the_writer_can_see_a_draft_after_fresh_evidence_expires(self):
        output = self.work / "collector-output"
        env = {
            "VERSION": RELEASE.tag[1:],
            "GITHUB_SHA": RELEASE.merge,
            "RUNNER_TEMP": str(self.work),
            "GITHUB_OUTPUT": str(output),
        }
        with (
            patch.dict(os.environ, env),
            patch("collect_evidence.find_release", return_value=None),
            patch("collect_evidence.wait_for_images", return_value=42),
            patch("collect_evidence.collect", side_effect=subprocess.CalledProcessError(1, "gh")),
            redirect_stdout(io.StringIO()) as log,
        ):
            collect()
        self.assertIn("::warning::", log.getvalue())
        self.assertEqual(output.read_text(encoding="utf-8"), "staged=false\n")
        data = archive(self.package)
        publication = Publication(RELEASE.tag, RELEASE.object_id, RELEASE.merge, "notes", {})
        draft = {
            "id": 17,
            "assets": [asset(ARCHIVE, data) | {"id": 123}],
            "tag_name": RELEASE.tag,
            "name": RELEASE.tag,
            "body": "notes",
            "author": {"login": "github-actions[bot]"},
            "prerelease": False,
            "draft": True,
        }
        with (
            patch("publish_release.public_inputs", return_value=self.inputs),
            patch("publish_release.find_release", return_value=draft),
            patch.dict(os.environ, {"STAGED": "false"}),
            patch("publish_release.Publication.verify_tag"),
            patch("publish_release.subprocess", **{"run.return_value.stdout": data}),
            patch("publish_release.request") as request,
        ):
            self.assertEqual(prepare_evidence(publication, RELEASE, self.work), ("17", False))
            self.assertEqual((self.work / ARCHIVE).read_bytes(), data)
            draft["assets"].clear()
            with self.assertRaisesRegex(ValueError, "No signed archive or fresh evidence"):
                prepare_evidence(publication, RELEASE, self.work)
            request.assert_not_called()

    def test_published_retry_preserves_original_signature(self):
        data = archive(self.package)
        existing = asset(ARCHIVE, data) | {"id": 123}
        publication = Publication(RELEASE.tag, RELEASE.object_id, RELEASE.merge, "notes", {})
        with (
            patch("publish_release.public_inputs", return_value=self.inputs),
            patch(
                "publish_release.find_release",
                return_value={
                    "assets": [existing],
                    "tag_name": RELEASE.tag,
                    "prerelease": False,
                    "draft": False,
                    "immutable": True,
                },
            ),
            patch("publish_release.Publication.verify_tag"),
            patch("publish_release.subprocess", **{"run.return_value.stdout": data}),
        ):
            self.assertEqual(prepare_evidence(publication, RELEASE, self.work), ("complete", False))
            self.assertEqual((self.work / ARCHIVE).read_bytes(), data)
            existing["digest"] = "sha256:" + "0" * 64
            with self.assertRaises(ValueError):
                prepare_evidence(publication, RELEASE, self.work)


class ScanReport(unittest.TestCase):
    """Run the workflow's report reduction against the committed inventories."""

    @classmethod
    def setUpClass(cls):
        workflow = yaml.safe_load(Path(WORKFLOW).read_bytes())
        cls.version = workflow["env"]["TRIVY_VERSION"]
        steps = workflow["jobs"]["evidence-scan"]["steps"]
        cls.reduce = next(step["run"] for step in steps if "run" in step)

    def summarise(self, module, **fields):
        """Use an isolated report directory and the workflow's real pin."""
        self.bom = Path(module) / "docs" / f"{module}-bom.json"
        report = {
            "SchemaVersion": 2,
            "ArtifactName": self.bom.as_posix(),
            "Trivy": {"Version": self.version.removeprefix("v")},
        }
        work = Path(self.enterContext(tempfile.TemporaryDirectory()))
        (work / "report.json").write_bytes(encode(report | fields))
        self.counts = work / "counts.json"
        return subprocess.run(
            ["bash", "-c", self.reduce],
            env={"RUNNER_TEMP": str(work), "MODULE": module, "TRIVY_VERSION": self.version},
            check=False,
            capture_output=True,
        )

    def test_require_the_selected_bom_and_exact_scanner(self):
        for fields in (
            {"ArtifactName": "frontend/docs/frontend-bom.json"},
            {"ArtifactName": "./backend/docs/backend-bom.json"},
            {"Trivy": {"Version": self.version[1:] + "0"}},
            {"Trivy": {}},
        ):
            with self.subTest(fields=fields):
                self.assertNotEqual(self.summarise("backend", **fields).returncode, 0)

    def test_empty_provider_inventory_and_normal_findings(self):
        findings = [{"Severity": item} for item in ("HIGH", "HIGH", "CRITICAL")]
        for module, fields, high, critical in (
            ("keycloak-spi", {}, 0, 0),
            ("backend", {"Results": [{"Vulnerabilities": findings}]}, 2, 1),
        ):
            with self.subTest(module=module):
                result = self.summarise(module, **fields)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(
                    json.loads(self.counts.read_bytes()),
                    {
                        "sha256": sha256(self.bom.read_bytes()),
                        "trivy": self.version,
                        "high": high,
                        "critical": critical,
                    },
                )


class Collection(unittest.TestCase):
    """Ensure the collector accepts only the expected tag workflow."""

    def test_actual_checkout_includes_the_tool_revisions(self):
        files = public_inputs()
        for item in ("Cargo.toml", "Cargo.lock", "oss-components.json"):
            path = f"healthcheck/{item}"
            self.assertEqual(files.get(path), Path(path).read_bytes())
        for action in ("setup-jdk", "setup-jdk-gradle", "setup-buildx"):
            name = f".github/actions/{action}/action.yml"
            self.assertEqual(files.get(name), Path(name).read_bytes())

    def test_trusted_source_and_conclusion(self):
        run = {
            "head_branch": RELEASE.tag,
            "head_sha": RELEASE.merge,
            "head_repository": {"full_name": REPO},
            "event": "push",
            "path": WORKFLOW,
            "status": "completed",
            "conclusion": "success",
            "id": 12,
        }
        self.assertEqual(successful_run([run], RELEASE.merge, RELEASE.tag), 12)
        for other in (
            {"event": "pull_request"},
            {"head_branch": "main"},
            {"path": PUBLISH},
            {"head_repository": {"full_name": "another/repo"}},
            {"status": "queued"},
        ):
            self.assertIsNone(successful_run([run | other], RELEASE.merge, RELEASE.tag))
        for bad in ([run, run], [run | {"conclusion": "failure"}]):
            with self.assertRaises(ValueError):
                successful_run(bad, RELEASE.merge, RELEASE.tag)

    def test_only_readers_collect(self):
        jobs = yaml.safe_load(Path(PUBLISH).read_bytes())["jobs"]
        images = yaml.safe_load(Path(WORKFLOW).read_bytes())["jobs"]
        self.assertEqual(jobs["collect"]["permissions"], {"contents": "read", "actions": "read"})
        self.assertEqual(jobs["collect"]["needs"], ["detect", "tag"])
        self.assertIn("collect", jobs["publish"]["needs"])
        self.assertNotIn("actions", jobs["publish"]["permissions"])
        self.assertEqual(images["evidence-scan"]["permissions"], {"contents": "read"})
        self.assertEqual(images["evidence-scan"]["needs"], ["ref-guard", "plan"])
        self.assertIn(
            "github.event_name == 'push' && github.ref_type == 'tag'", images["evidence-scan"]["if"]
        )
        self.assertCountEqual(images["evidence-scan"]["strategy"]["matrix"]["sbom"], MODULES)
        self.assertCountEqual(images["sign"]["strategy"]["matrix"]["module"], IMAGES)


if __name__ == "__main__":
    unittest.main()
