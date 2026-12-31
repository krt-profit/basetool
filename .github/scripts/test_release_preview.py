#!/usr/bin/env python3
"""Exercise the PR preview and publication with the actual release workflow steps."""

import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

import yaml
from extract_release_notes import image_and_sbom_footer

GITHUB = Path(__file__).resolve().parents[1]
TAG = "v1.2.3"
LIMIT = 65_536


class ReleasePreview(unittest.TestCase):
    """Keep long previews within GitHub's PR limit without losing published entries."""

    def setUp(self):
        """Isolate all workflow files and redirect the runner's temporary directory."""
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        scripts = self.root / ".github/scripts"
        scripts.mkdir(parents=True)
        shutil.copyfile(
            Path(__file__).with_name("extract_release_notes.py"),
            scripts / "extract_release_notes.py",
        )
        self.footer = image_and_sbom_footer("1.2.3", "registry", "team")

    def render(self, item, workflow="prepare"):
        """Run only the workflow step that renders the notes."""
        path = GITHUB / f"workflows/release-{workflow}.yml"
        definition = yaml.safe_load(path.read_text(encoding="utf-8"))
        notes = next(
            step
            for job in definition["jobs"].values()
            for step in job["steps"]
            if step.get("id") == "notes"
        )
        if workflow == "prepare":
            self.assertEqual(notes["env"]["BRANCH"], "${{ steps.ver.outputs.branch }}")
        changelog = self.root / "CHANGELOG.md"
        changelog.write_text(f"## [{TAG}]\n\n### Fixed\n\n- {item}\n", encoding="utf-8")
        output = self.root / "output"
        output.write_text("", encoding="utf-8")
        env = {
            "PATH": os.environ["PATH"],
            "TMPDIR": str(self.root),
            "TAG": TAG,
            "VERSION": "1.2.3",
            "BRANCH": f"release/{TAG}",
            "REGISTRY": "registry",
            "IMAGE_OWNER": "team",
            "GITHUB_SERVER_URL": "server",
            "GITHUB_REPOSITORY": "team/project",
            "GITHUB_OUTPUT": str(output),
        }
        subprocess.run(["bash", "-c", notes["run"]], env=env, cwd=self.root, check=True)
        key, path = output.read_text(encoding="utf-8").strip().split("=", 1)
        self.assertEqual(key, "path")
        return Path(path).read_text(encoding="utf-8")

    def test_preview_boundary_includes_instructions_footer_and_final_newline(self):
        """Retain the complete section up to the exact character limit."""
        single = self.render("ä")
        item = "ä" * (LIMIT - len(single) + 1)
        full = self.render(item)
        self.assertIn(item, full)
        self.assertEqual(len(full), LIMIT)
        compact = self.render(item + "x")
        self.assertLessEqual(len(compact), LIMIT)
        self.assertIn("server/team/project/blob/release/v1.2.3/CHANGELOG.md", compact)
        for body in (full, compact):
            self.assertIn("Merging this PR creates the v1.2.3 tag", body)
            self.assertTrue(body.endswith(self.footer + "\n"))

    def test_published_notes_keep_every_entry(self):
        """Publish the complete release even if the preview links to the changelog."""
        item = "ä" * LIMIT + "\n- Last entry"
        self.assertEqual(
            self.render(item, "publish"),
            f"## Fehlerbehebungen\n\n- {item}\n\n{self.footer}\n",
        )


if __name__ == "__main__":
    unittest.main()
