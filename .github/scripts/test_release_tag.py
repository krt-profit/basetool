#!/usr/bin/env python3
"""Exercise the release workflow's tag resolution with an isolated GitHub CLI fixture."""

import json
import subprocess
import unittest
from pathlib import Path

import yaml

WORKFLOW = Path(__file__).resolve().parents[1] / "workflows" / "release-publish.yml"
MERGE = "a" * 40
OTHER = "b" * 40
ANNOTATION = "c" * 40
TAG = "v1.2.3"

CLI = """
gh() {
  case "$*" in
    *"git/matching-refs/tags/$TAG"*) echo "$REFS" ;;
    *"git/tags/$ANNOTATION"*) echo "$TAG_DATA" ;;
    *"POST"*"git/refs"*)
      echo "Create $*" >&2
      echo "$CREATED" ;;
    *) return 1 ;;
  esac
}
"""


def guarded_steps(job):
    """Read the actual operations between policy installation and cleanup."""
    steps = job["steps"]
    positions = {step.get("id"): index for index, step in enumerate(steps)}
    operations = steps[positions["egress"] + 1 : positions["egress_result"]]
    return [step for step in operations if step["name"] != "Measure the preceding egress interval"]


class ReleaseTag(unittest.TestCase):
    """Require the exact merge commit without replacing a tag."""

    @classmethod
    def setUpClass(cls):
        """Read the real checkout-free writer."""
        cls.jobs = yaml.safe_load(WORKFLOW.read_text(encoding="utf-8"))["jobs"]
        cls.step = guarded_steps(cls.jobs["tag"])[-1]

    def run_tag(self, target, *, annotated=False, unavailable=False):
        """Simulate matching refs, tag objects and creation responses."""
        ref = f"refs/tags/{TAG}"
        direct = {"type": "commit", "sha": target}
        obj = {"type": "tag", "sha": ANNOTATION} if annotated else direct
        refs = [{"ref": ref + "0", "object": {"type": "commit", "sha": OTHER}}]
        if target:
            refs.append({"ref": ref, "object": obj})
        return subprocess.run(
            ["/bin/bash", "--noprofile", "--norc", "-c", CLI + self.step["run"]],
            env={
                "GITHUB_REPOSITORY": "owner/project",
                "GITHUB_OUTPUT": "/dev/stdout",
                "MERGE_SHA": MERGE,
                "TAG": TAG,
                "ANNOTATION": ANNOTATION,
                "REFS": json.dumps([refs]) if not unavailable else "not JSON",
                "TAG_DATA": json.dumps({"sha": ANNOTATION, "object": direct}),
                "CREATED": json.dumps({"ref": ref, "object": {"type": "commit", "sha": MERGE}}),
            },
            capture_output=True,
            text=True,
            check=False,
        )

    def test_create_only_absent_tag_at_merge(self):
        """A longer matching prefix does not reserve the exact tag."""
        result = self.run_tag(None)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(f"ref=refs/tags/{TAG}", result.stderr)
        self.assertIn(f"sha={MERGE}", result.stderr)
        self.assertIn(f"object={MERGE}", result.stdout)
        self.assertIn("created=true", result.stdout)
        self.assertIn("steps.tag.outputs.created == 'true'", self.jobs["tag"]["steps"][-1]["if"])

    def test_existing_tags(self):
        """Preserve both forms and pass the pinned object to publication."""
        for annotated in (False, True):
            with self.subTest(annotated=annotated):
                result = self.run_tag(MERGE, annotated=annotated)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertNotIn("Create", result.stderr)
                self.assertNotIn("created=true", result.stdout)
                self.assertIn(f"object={ANNOTATION if annotated else MERGE}", result.stdout)

    def test_conflict_or_lookup_error(self):
        """No read failure or different target can fall through to tag creation."""
        for result in (
            self.run_tag(OTHER),
            self.run_tag(OTHER, annotated=True),
            self.run_tag(None, unavailable=True),
        ):
            self.assertNotEqual(result.returncode, 0)
            self.assertNotIn("Create", result.stderr)

    def test_release_merge_needs_protected_main(self):
        """Refuse a confirmed release before requesting the tagging environment."""
        step = self.jobs["detect"]["steps"][0]
        self.assertEqual(
            step["env"]["PROTECTED_MAIN"],
            "${{ github.ref == 'refs/heads/main' && github.ref_protected }}",
        )
        repo = "owner/project"
        pull = {
            "merged_at": "2026-01-01T00:00:00Z",
            "base": {"ref": "main"},
            "merge_commit_sha": MERGE,
            "head": {"repo": {"full_name": repo}, "ref": f"release/{TAG}"},
        }
        for protection in ("true", "false", ""):
            with self.subTest(protection=protection):
                result = subprocess.run(
                    ["/bin/bash", "-c", 'gh() { echo "$PULLS"; }\n' + step["run"]],
                    env={
                        "GITHUB_REPOSITORY": repo,
                        "GITHUB_OUTPUT": "/dev/stdout",
                        "PROTECTED_MAIN": protection,
                        "PULLS": json.dumps([pull]),
                        "SHA": MERGE,
                    },
                    capture_output=True,
                    text=True,
                    check=False,
                )
                self.assertEqual(result.returncode == 0, protection == "true")
                self.assertEqual(f"tag={TAG}" in result.stdout, protection == "true")

    def test_only_the_two_transfer_steps_can_fail_before_planning(self):
        """Only completed uploads and downloads may supply signing inputs."""
        collect = self.jobs["collect"]
        publish = self.jobs["publish"]
        self.assertEqual(publish["needs"], ["detect", "tag", "collect"])
        self.assertEqual(
            publish.get("if"),
            "${{ !cancelled() && needs.detect.result == 'success' && needs.tag.result == 'success' && needs.collect.result == 'success' }}",
        )
        self.assertEqual(collect["outputs"]["staged"], "${{ steps.handoff.outcome == 'success' }}")
        for job, allowed in ((collect, "handoff"), (publish, "fetch")):
            self.assertNotIn("continue-on-error", job)
            self.assertEqual(
                [step.get("id") for step in job["steps"] if step.get("continue-on-error")],
                [allowed],
            )
        upload = next(step for step in collect["steps"] if step.get("id") == "handoff")
        download = next(step for step in publish["steps"] if step.get("id") == "fetch")
        self.assertTrue(upload["uses"].startswith("actions/upload-artifact@"))
        self.assertTrue(download["uses"].startswith("actions/download-artifact@"))
        self.assertEqual(upload["if"], "steps.collect.outputs.staged == 'true'")
        self.assertEqual(download["if"], "needs.collect.outputs.staged == 'true'")
        plan = next(step for step in publish["steps"] if step.get("id") == "plan")
        self.assertEqual(plan["env"]["STAGED"], "${{ steps.fetch.outcome == 'success' }}")

    def test_attestation_precedes_only_planned_publication(self):
        """The checked tag and inventory must reach the same guarded steps."""
        publish = self.jobs["publish"]
        self.assertEqual(self.jobs["tag"]["outputs"]["object"], "${{ steps.tag.outputs.object }}")
        self.assertEqual(publish["env"]["TAG_OBJECT"], "${{ needs.tag.outputs.object }}")
        plan, attest, stage, package, write = guarded_steps(publish)
        self.assertEqual(plan["id"], "plan")
        self.assertEqual(write["id"], "release_write")
        self.assertIn("steps.release_write.outcome == 'success'", publish["steps"][-1]["if"])
        self.assertEqual(plan["run"], "python3 .github/scripts/publish_release.py plan")
        self.assertTrue(attest["uses"].startswith("actions/attest-build-provenance@"))
        self.assertCountEqual(
            attest["with"]["subject-path"].split(),
            [*publish["env"]["ASSETS"].split(), "release-evidence.json"],
        )
        self.assertEqual(attest["id"], "provenance")
        self.assertEqual(attest["if"], "steps.plan.outputs.attest == 'true'")
        self.assertEqual(stage["if"], attest["if"])
        self.assertEqual(stage["run"], "python3 .github/scripts/publish_release.py stage")
        self.assertEqual(stage["env"]["PROVENANCE"], "${{ steps.provenance.outputs.bundle-path }}")
        self.assertEqual(package["if"], write["if"])
        self.assertEqual(package["uses"], attest["uses"])
        self.assertEqual(package["with"]["subject-path"], "${{ runner.temp }}/release-evidence.zip")
        self.assertEqual(package["id"], "package")
        self.assertEqual(write["if"], "steps.plan.outputs.target != 'complete'")
        self.assertEqual(write["env"]["ZIP_PROVENANCE"], "${{ steps.package.outputs.bundle-path }}")
        self.assertNotIn("PROVENANCE", write["env"])
        for step in (plan, attest, stage, package, write):
            self.assertNotIn("continue-on-error", step)
        self.assertEqual(write["env"]["DRAFT_TARGET"], "${{ steps.plan.outputs.target }}")
        self.assertEqual(write["run"], "python3 .github/scripts/publish_release.py publish")

    def test_no_published_asset_replacement(self):
        """The release job cannot overwrite immutable assets or metadata."""
        publish = self.jobs["publish"]
        self.assertNotIn("--clobber", str(publish))
        self.assertNotIn("gh release edit", str(publish))


if __name__ == "__main__":
    unittest.main()
