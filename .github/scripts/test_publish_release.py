#!/usr/bin/env python3
"""Exercise release publication against an isolated GitHub fixture."""

import hashlib
import unittest
from copy import deepcopy
from unittest.mock import patch

from maintenance_inputs import INVENTORIES
from publish_release import Publication

MERGE = "a" * 40
OBJECT = "b" * 40
TAG = "v1.2.3"
PATH = "releases/17"


def asset(name, body):
    """Report GitHub's uploaded asset shape."""
    return {
        "name": name,
        "size": len(body),
        "digest": "sha256:" + hashlib.sha256(body).hexdigest(),
        "state": "uploaded",
    }


class PublicationTest(unittest.TestCase):
    """Check all allowed writes and the evidence required before each one."""

    def setUp(self):
        """Use synthetic bytes for every released SBOM."""
        self.files = {path.name: path.name.encode() for path in sorted(INVENTORIES)}
        self.files["release-evidence.zip"] = b"signed release evidence"
        self.assets = [asset(name, body) for name, body in self.files.items()]
        self.publication = Publication(TAG, OBJECT, MERGE, "Notes and run marker", self.files)
        self.object_id = OBJECT
        self.release = None
        self.writes = []
        self.enterContext(patch("publish_release.request", side_effect=self.api))

    def api(self, method, path, *, data=None, asset=None):
        """Implement only the expected GitHub requests."""
        if method == "GET":
            if path == f"git/ref/tags/{TAG}":
                return {"ref": f"refs/tags/{TAG}", "object": {"sha": self.object_id}}
            if path == "releases?per_page=100&page=1":
                return [deepcopy(self.release)] if self.release else []
            if path == PATH:
                return deepcopy(self.release)
        self.writes.append((method, path))
        if (method, path) == ("POST", "releases"):
            self.assertIsNone(self.release)
            self.assertIs(data["draft"], True)
            self.assertEqual(data["target_commitish"], MERGE)
            self.release = {
                **data,
                "id": 17,
                "author": {"login": "github-actions[bot]"},
                "assets": [],
                "prerelease": False,
                "immutable": False,
            }
            return deepcopy(self.release)
        if method == "POST" and path.startswith(f"{PATH}/assets?name="):
            self.assertIs(self.release["draft"], True)
            name = path.split("=")[1]
            self.assertEqual(asset, self.files[name])
            uploaded = next(entry for entry in self.assets if entry["name"] == name)
            self.release["assets"].append(deepcopy(uploaded))
            return deepcopy(uploaded)
        if (method, path) == ("PATCH", PATH):
            self.assertIs(self.release["draft"], True)
            self.assertEqual(data, {"draft": False})
            self.assertEqual(self.release["assets"], self.assets)
            self.release.update(draft=False, immutable=True)
            return deepcopy(self.release)
        self.fail(f"Unexpected operation {method} {path}")

    def publish(self):
        """Start with a published release and reset the write log."""
        self.publication.publish(self.publication.plan())
        self.writes.clear()

    def test_initial_publication_then_read_only_retry(self):
        """Attested bytes go into one draft before publication."""
        self.assertEqual(self.publication.plan(), "new")
        self.assertEqual(self.writes, [])
        self.publication.publish("new")
        self.assertEqual(
            self.writes,
            [
                ("POST", "releases"),
                *(("POST", f"{PATH}/assets?name={name}") for name in self.files),
                ("PATCH", PATH),
            ],
        )
        self.writes.clear()
        self.assertEqual(self.publication.plan(), "complete")
        with self.assertRaises(ValueError):
            self.publication.publish("complete")
        self.assertEqual(self.writes, [])

    def test_resume_only_missing_uploads_in_same_draft(self):
        """A partial upload never replaces an existing attachment."""
        self.publish()
        self.release.update(draft=True, immutable=False)
        last = self.release["assets"].pop()
        self.assertEqual(self.publication.plan(), "17")
        self.publication.publish("17")
        self.assertEqual(
            self.writes, [("POST", f"{PATH}/assets?name={last['name']}"), ("PATCH", PATH)]
        )

    def test_changed_digests_stop_all_writes(self):
        """A single conflicting digest blocks every upload and metadata change."""
        self.publish()
        for draft in (True, False):
            for index in range(len(self.assets)):
                with self.subTest(draft=draft, index=index):
                    assets = deepcopy(self.assets)
                    assets[index]["digest"] = "sha256:" + "0" * 64
                    self.release.update(assets=assets, draft=draft, immutable=not draft)
                    with self.assertRaises(ValueError):
                        self.publication.plan()
                    self.assertEqual(self.writes, [])

    def test_block_incomplete_or_unexpected_assets(self):
        """Reject missing published files, extra assets and unfinished uploads."""
        self.publish()
        for files in (
            self.assets[:-1],
            self.assets + self.assets[:1],
            [*self.assets, asset("unexpected", b"unapproved")],
            [dict(self.assets[0], state="starter"), *self.assets[1:]],
            [dict(self.assets[0], digest=None), *self.assets[1:]],
        ):
            self.release["assets"] = files
            with self.assertRaises(ValueError):
                self.publication.plan()
        self.assertEqual(self.writes, [])

    def test_foreign_draft_or_mutable_release(self):
        """A draft must belong to this exact automation run."""
        self.publish()
        self.release["immutable"] = False
        with self.assertRaises(ValueError):
            self.publication.plan()
        self.release["draft"] = True
        for changes in (
            {"name": "unrelated"},
            {"body": "another run"},
            {"author": {"login": "another-author"}},
            {"prerelease": True},
        ):
            with patch.dict(self.release, changes), self.assertRaises(ValueError, msg=str(changes)):
                self.publication.publish("17")
        self.assertEqual(self.writes, [])

    def test_changed_tag_or_draft_during_attestation(self):
        """Never follow a changed publication target."""
        self.publish()
        self.release.update(draft=True, immutable=False)
        target = self.publication.plan()
        self.object_id = "c" * 40
        with self.assertRaises(ValueError):
            self.publication.publish(target)
        self.object_id = OBJECT
        self.release["id"] = 18
        with self.assertRaises(ValueError):
            self.publication.publish(target)
        self.assertEqual(self.writes, [])

    def test_readback_blocks_a_missing_upload(self):
        """An upload response alone cannot authorize publication."""
        self.publish()
        self.release.update(draft=True, immutable=False)
        last = self.release["assets"].pop()

        def drop_upload(method, path, **kwargs):
            if method == "POST":
                return last
            return self.api(method, path, **kwargs)

        with (
            patch("publish_release.request", side_effect=drop_upload),
            self.assertRaises(ValueError),
        ):
            self.publication.publish("17")
        self.assertEqual(self.writes, [])


if __name__ == "__main__":
    unittest.main()
