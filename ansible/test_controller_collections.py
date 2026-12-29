"""Check the real locked wheel before it can enter the controller image."""

import json
import unittest
from pathlib import Path
from unittest.mock import patch
from zipfile import ZipFile

from controller_collections import LOCK, install


class CollectionTests(unittest.TestCase):
    """Refuse inconsistent pins, missing dependencies and modified payloads."""

    def setUp(self) -> None:
        self.lock = json.loads(LOCK.read_bytes())
        self.wheel = Path("wheels") / f"ansible-{self.lock['wheel']['version']}-py3-none-any.whl"
        self.destination = Path("unexpected-output")

    def refuse(self, error: str) -> None:
        with self.assertRaisesRegex(ValueError, error):
            install(self.wheel, self.lock, self.destination)
        self.assertFalse(self.destination.exists())

    def test_changed_wheel(self) -> None:
        self.lock["wheel"]["sha256"] = "0" * 64
        self.refuse("SHA-256 mismatch for ansible-")

    def test_changed_manifest(self) -> None:
        self.lock["collections"]["community.general"]["manifest_sha256"] = "0" * 64
        self.refuse("SHA-256 mismatch.*MANIFEST.json")

    def test_changed_module(self) -> None:
        original = ZipFile.read

        def read(archive, path):
            return (
                b"changed"
                if path.endswith("/plugins/modules/selinux.py")
                else original(archive, path)
            )

        with patch.object(ZipFile, "read", read):
            self.refuse("SHA-256 mismatch.*selinux.py")

    def test_missing_dependency(self) -> None:
        del self.lock["collections"]["community.library_inventory_filtering_v1"]
        self.refuse("Missing or incompatible pin")

    def test_mismatched_version(self) -> None:
        self.lock["collections"]["ansible.posix"]["version"] = "0.0.0"
        self.refuse("Unexpected collection identity")
