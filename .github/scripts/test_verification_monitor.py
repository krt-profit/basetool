"""Verify input changes and the release and check evidence boundaries offline."""

import json
import subprocess
import unittest
from pathlib import Path
from unittest.mock import patch

import input_observation as source
import verification_monitor as monitor

NOW = 1_800_000_000
TIME = "2026-01-02T03:04:05Z"
HEAD = "a" * 40


def release(name="release-images"):
    """Build a completed first-party observation."""
    return {
        "id": 42,
        "head_sha": HEAD,
        "head_repository": {"full_name": monitor.REPO},
        "head_branch": "main",
        "path": f".github/workflows/{name}.yml",
        "status": "completed",
        "conclusion": "success",
        "event": "push" if name == "release-images" else "schedule",
        "created_at": TIME,
    }


def jobs():
    """Report each of the six concrete signing jobs."""
    names = [f"Sign and attest ({item})" for item in monitor.MODULES]
    names.extend(["Publish the signed release indexes", "Validate the six image indexes"])
    return {
        "total_count": len(names),
        "jobs": [{"name": item, "conclusion": "success"} for item in names],
    }


def read(path):
    if path.startswith("actions/workflows/"):
        return {"workflow_runs": [release(path.split("/")[2].removesuffix(".yml"))]}
    if path.startswith("actions/runs/"):
        return jobs()
    if path.startswith("pulls?"):
        return [{"head": {"sha": HEAD}, "created_at": TIME, "draft": False}]
    if path.startswith("commits/"):
        rows = [
            {
                "name": name,
                "app": {"id": 15368},
                "head_sha": HEAD,
                "conclusion": "success",
                "started_at": TIME,
            }
            for name in monitor.REQUIRED
        ]
        return {"total_count": len(rows), "check_runs": rows}
    if path == "releases/latest":
        names = [
            f"{name}-bom.{ext}"
            for name in ("backend", "frontend", "ingest", "keycloak-spi")
            for ext in ("json", "xml")
        ]
        return {
            "tag_name": "v1.2.3",
            "immutable": True,
            "assets": [
                {"name": name, "size": 128, "digest": "sha256:" + "a" * 64, "state": "uploaded"}
                for name in [*names, "release-evidence.zip"]
            ],
        }
    raise ValueError("Unexpected path")


class InputTest(unittest.TestCase):
    def test_publisher_changes(self):
        before = "https://github.com/company/tool/releases/v1"
        self.assertEqual(
            source.changes("tool.sh", before, before.replace("v1", "v2")), (False, False)
        )
        for after in ("https://example.invalid/a", before.replace("company/", "other/")):
            self.assertEqual(source.changes("tool.sh", before, after), (True, False))

    def test_same_version_changes(self):
        first = "a" * 64
        for path, body in (
            (".github/workflows/ci.yml", f"  TOOL_VERSION: 1.0\n  TOOL_SHA256: {first}\n"),
            (
                "ansible/collections.lock.json",
                json.dumps({"wheel": {"version": "1.0", "sha256": first}, "collections": {}}),
            ),
            (
                "frontend/package-lock.json",
                json.dumps({"packages": {"pkg": {"version": "1.0", "integrity": first}}}),
            ),
            (".github/requirements/test.txt", f"tool==1.0 \\\n   --hash=sha256:{first}\n"),
            (
                "gradle/wrapper/gradle-wrapper.properties",
                f"distributionUrl=https\\://example.invalid/gradle-1.0.zip\ndistributionSha256Sum={first}",
            ),
            (
                "gradle/verification-metadata.xml",
                f'<root><component group="g" name="n" version="1.0"><artifact name="a"><sha256 value="{first}"/></artifact></component></root>',
            ),
        ):
            with self.subTest(path=path):
                replaced = body.replace(first, "b" * 64)
                self.assertEqual(source.changes(path, body, replaced), (False, True))
                self.assertEqual(
                    source.changes(path, body, replaced.replace("1.0", "1.1")), (False, False)
                )

    def test_publisher_integrity_in_pinned_tools(self):
        for path, key in (
            (".github/actions/setup-jdk/action.yml", "TEMURIN_LINUX_X64_SHA256"),
            (".github/workflows/exchange-docs.yml", "REDOC_INTEGRITY"),
        ):
            with self.subTest(path=path):
                text = (Path(__file__).resolve().parents[2] / path).read_text(encoding="utf-8")
                (value,) = (
                    line.split()[-1]
                    for line in text.splitlines()
                    if line.strip().startswith(key + ":")
                )
                self.assertEqual(
                    source.changes(path, text, text.replace(value, "changed")), (False, True)
                )

    def test_only_real_inputs_contribute_download_origins(self):
        def observe_path(path):
            def history(command, *args):
                if command == "log":
                    return f"{HEAD} {NOW}\n{'b' * 40} 1"
                if command == "diff":
                    return f"A\0{path}\0"
                return "https://example.invalid/tool"

            return source.observe(history, lambda: NOW)["origins"]

        self.assertFalse(observe_path(".github/scripts/test_verification_monitor.py"))
        self.assertTrue(observe_path(".github/scripts/verification_monitor.py"))

    def test_short_history_is_unknown(self):
        with self.assertRaises(ValueError):
            source.observe(lambda *_: f"{HEAD} {NOW}", lambda: NOW)
        self.assertFalse(any(source.observe(lambda *_: f"{HEAD} 1", lambda: NOW).values()))


class VerificationTest(unittest.TestCase):
    def test_stale_and_missing_base_job(self):
        run = release("base-images")
        created = NOW - monitor.age(run, NOW)
        self.assertEqual("ok", monitor.bases(read, created + 1))
        self.assertEqual("unknown", monitor.bases(read, created + monitor.BASE_MAX_AGE + 1))
        self.assertEqual("unknown", monitor.bases(lambda _: {"workflow_runs": []}, NOW))
        self.assertEqual(
            "failed",
            monitor.bases(
                lambda _: {"workflow_runs": [{**run, "conclusion": "failure"}]}, created + 10
            ),
        )

    def test_required_check_names_and_identity(self):
        self.assertEqual(monitor.checks(read, NOW), "ok")
        for value in (
            {"conclusion": "failure"},
            {"conclusion": "skipped"},
            {"app": {"id": 1}},
            {"head_sha": "b" * 40},
        ):

            def modified(path, updates=value):
                data = read(path)
                if "check_runs" in data:
                    data["check_runs"][0].update(updates)
                return data

            self.assertEqual(monitor.checks(modified, NOW), "failed")

    @patch("input_observation.git", return_value="verifier")
    def test_immutable_complete_archive(self, _):
        self.assertEqual(monitor.archive(read, NOW), "ok")
        metadata = read("releases/latest")
        self.assertEqual(monitor.archive(lambda _: {**metadata, "immutable": False}, NOW), "failed")
        metadata["assets"].pop()
        self.assertEqual(monitor.archive(lambda _: metadata, NOW), "failed")

    def test_unrelated_run_cannot_hide_a_missing_or_failed_check(self):
        for state in (None, "failure"):

            def recent(path, conclusion=state):
                data = read(path)
                if "check_runs" in data:
                    row = data["check_runs"].pop()
                    if conclusion:
                        data["check_runs"].append({**row, "conclusion": conclusion})
                    data["check_runs"].append(
                        {**row, "name": "Unrelated", "started_at": "2027-01-15T07:59:59Z"}
                    )
                    data["total_count"] = len(data["check_runs"])
                return data

            self.assertEqual(monitor.checks(recent, NOW), "failed")

    @patch("input_observation.git", return_value="verifier")
    def test_publication_failure_and_unavailable_registry(self, _):
        def failed(path):
            if path.startswith("actions/workflows/release-images"):
                return {"workflow_runs": [{**release(), "conclusion": "failure"}]}
            return read(path)

        def unavailable(name, sha, folder):
            if name == "backend":
                raise subprocess.TimeoutExpired("docker", 45)
            if name == "config":
                raise subprocess.CalledProcessError(1, ["gh", "api"])

        def incomplete(path):
            if "/jobs?" in path:
                data = jobs()
                data["jobs"].pop(0)
                data["total_count"] -= 1
                return data
            return read(path)

        for response in (failed, incomplete):
            result = monitor.observe(response, NOW, Path("."), unavailable, dict)
            self.assertEqual(result["publication"], "failed")
            self.assertTrue(all(result[name] == "unknown" for name in monitor.MODULES))
        result = monitor.observe(read, NOW, Path("."), unavailable, dict)
        self.assertEqual(result["backend"], "unknown")
        self.assertEqual(result["config"], "unknown")
        self.assertEqual(result["keycloak"], "ok")

    @patch("input_observation.git", return_value="verifier")
    def test_other_checks_survive_unavailable_image_verification(self, _):
        def clean():
            return {"origins": False, "checksums": False}

        def unexpected(*_):
            self.fail("Registry inspection without login")

        result = monitor.observe(read, NOW, Path("."), unexpected, clean, registry=False)
        self.assertEqual(result["publication"], "ok")
        self.assertEqual(result["required"], "ok")
        self.assertTrue(all(result[key] == "unknown" for key in monitor.MODULES))
        with (
            patch("subprocess.check_output", return_value=b"sha256:" + b"a" * 64),
            patch.object(monitor, "download_history"),
            patch.object(monitor, "verify_subject") as verifier,
        ):
            for error, status in (
                (subprocess.CalledProcessError(1, ["gh", "attestation", "verify"]), "unknown"),
                (subprocess.TimeoutExpired("gh", 90), "unknown"),
                (ValueError("No matching verified subject"), "failed"),
            ):
                verifier.side_effect = error
                result = monitor.observe(read, NOW, Path("."), inputs=clean)
                self.assertEqual(result["backend"], status)

    def test_pending_checks_never_report_success_before_the_deadline(self):
        def pending(path):
            data = read(path)
            if "check_runs" in data:
                data["check_runs"][0]["conclusion"] = None
            return data

        start = NOW - monitor.age(release(), NOW)
        self.assertEqual(monitor.checks(pending, start + 1), "pending")
        self.assertEqual(monitor.checks(pending, start + monitor.PR_GRACE), "failed")

    def test_incomplete_release(self):
        self.assertEqual(monitor.published_revision(read), HEAD)
        for missing in monitor.MODULES:
            data = jobs()
            data["jobs"] = [
                row for row in data["jobs"] if row["name"] != f"Sign and attest ({missing})"
            ]
            data["total_count"] -= 1
            with self.assertRaises(ValueError):
                monitor.published_revision(
                    lambda path, batch=data: batch if "/jobs?" in path else read(path)
                )

    @patch("input_observation.git", return_value="verifier")
    def test_partial_and_recovered_digest_coverage(self, _):
        def inspect(name, sha, folder):
            if name == "ingest":
                raise ValueError("No matching verified subject")

        def signals():
            return {"origins": True, "checksums": False}

        results = monitor.observe(read, NOW, Path("."), inspect, signals)
        self.assertEqual(results["ingest"], "failed")
        self.assertEqual(results["origins"], "failed")
        self.assertEqual(sum(results[key] == "ok" for key in monitor.MODULES), 5)
        recovered = monitor.observe(read, NOW, Path("."), lambda *_: None, signals)
        self.assertTrue(all(recovered[key] == "ok" for key in monitor.MODULES))
        partial = monitor.observe(lambda _: {}, NOW, Path("."), inspect, dict)
        self.assertEqual(set(partial.values()), {"unknown"})


if __name__ == "__main__":
    unittest.main()
