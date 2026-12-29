"""Create and verify the signed release inventory without fetching upstream inputs."""

from __future__ import annotations

import argparse
import io
import json
import os
import re
import subprocess
import tempfile
import zipfile
from dataclasses import dataclass
from pathlib import Path

from evidence_inputs import BOMS, IMAGES, REPO, WORKFLOW, check_inputs, sha256
from maintenance_inputs import MAX_INVENTORY_BYTES, VERSION

INDEX = "release-evidence.json"
SIGNATURE = "release.sigstore.json"
MAX_ARCHIVE = 192 * 1024 * 1024
PUBLISH = ".github/workflows/release-publish.yml"


@dataclass(frozen=True)
class Release:
    """Identify a release using independent trusted Git coordinates."""

    tag: str
    merge: str
    object_id: str

    def __post_init__(self):
        if not self.tag.startswith("v") or not VERSION.fullmatch(self.tag[1:]):
            raise ValueError("Invalid release tag")
        if not all(re.fullmatch(r"[a-f0-9]{40}", value) for value in (self.merge, self.object_id)):
            raise ValueError("Invalid release revision")

    def index(self, files: dict[str, bytes]) -> bytes:
        """Bind every input to one source revision, reviewed workflow and release tag."""
        check_inputs(files, self.tag[1:])
        data = {
            "schema": 1,
            "repository": REPO,
            "tag": self.tag,
            "tag_object": self.object_id,
            "source": self.merge,
            "sha256": {name: sha256(value) for name, value in files.items()},
        }
        return json.dumps(data, sort_keys=True, indent=2).encode() + b"\n"


def verify_bundle(
    content: bytes, bundle: bytes, trust: Path, merge: str, workflow: str, ref: str
) -> list:
    """Require the exact hosted signer, protected source and SLSA predicate from a local bundle."""
    with tempfile.TemporaryDirectory() as work:
        artifact = Path(work) / "subject"
        proof = Path(work) / "proof.json"
        artifact.write_bytes(content)
        proof.write_bytes(bundle)
        response = subprocess.run(
            [
                "gh",
                "attestation",
                "verify",
                str(artifact),
                "--bundle",
                str(proof),
                "--custom-trusted-root",
                str(trust),
                "--repo",
                REPO,
                "--cert-identity",
                f"https://github.com/{REPO}/{workflow}@{ref}",
                "--source-ref",
                ref,
                "--source-digest",
                merge,
                "--deny-self-hosted-runners",
                "--predicate-type",
                "https://slsa.dev/provenance/v1",
                "--format",
                "json",
            ],
            check=True,
            stdout=subprocess.PIPE,
            env={
                "PATH": os.environ.get("PATH", os.defpath),
                "HOME": work,
                "GH_CONFIG_DIR": work,
                "GH_NO_UPDATE_NOTIFIER": "1",
                "GH_PROMPT_DISABLED": "1",
            },
        )
    (verified,) = json.loads(response.stdout)
    return verified["verificationResult"]["statement"]["subject"]


def verify_images(release: Release, files: dict[str, bytes], trust: Path) -> None:
    """Check all six signed OCI index bytes without a registry connection."""
    for module in IMAGES:
        blob = files[f"index-{module}/index.json"]
        bundle = files[f"index-{module}/index.sigstore.json"]
        subjects = verify_bundle(
            blob, bundle, trust, release.merge, WORKFLOW, f"refs/tags/{release.tag}"
        )
        if subjects != [
            {"name": f"ghcr.io/krt-profit/basetool-{module}", "digest": {"sha256": sha256(blob)}}
        ]:
            raise ValueError("Unexpected signed image identity")


def archive(files: dict[str, bytes]) -> bytes:
    """Serialize a canonical, bounded, uncompressed archive with no host metadata."""
    output = io.BytesIO()
    with zipfile.ZipFile(output, "w") as package:
        for name, value in sorted(files.items()):
            entry = zipfile.ZipInfo(name)
            entry.create_system = 3
            entry.external_attr = 0o100644 << 16
            package.writestr(entry, value)
    return output.getvalue()


def read_archive(data: bytes) -> dict[str, bytes]:
    """Never extract untrusted paths or expand compressed content."""
    if len(data) > MAX_ARCHIVE:
        raise ValueError("Oversized evidence archive")
    files = {}
    with zipfile.ZipFile(io.BytesIO(data)) as package:
        for entry in package.infolist():
            if (
                entry.filename in files
                or entry.compress_type != zipfile.ZIP_STORED
                or not 0 < entry.file_size <= MAX_INVENTORY_BYTES
                or entry.compress_size != entry.file_size
            ):
                raise ValueError("Duplicate or invalid evidence entry")
            files[entry.filename] = package.read(entry)
    if archive(files) != data:
        raise ValueError("Non-canonical archive")
    return files


def verify(data: bytes, release: Release, trust: Path) -> dict[str, bytes]:
    """Authenticate the inventory, rederive its digests, then verify every image proof."""
    files = read_archive(data)
    index = files.pop(INDEX)
    bundle = files.pop(SIGNATURE)
    subjects = verify_bundle(index, bundle, trust, release.merge, PUBLISH, "refs/heads/main")
    signed = sorted((Path(s["name"]).name, s["digest"]["sha256"]) for s in subjects)
    expected = [(Path(name).name, sha256(files[name])) for name in BOMS]
    if signed != sorted([*expected, (INDEX, sha256(index))]) or index != release.index(files):
        raise ValueError("Unexpected release inventory or provenance subjects")
    verify_images(release, files, trust)
    return files


def main() -> None:
    """Restore only the validated public files to a fresh directory."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--merge", required=True)
    parser.add_argument("--object", required=True)
    parser.add_argument("--trust", required=True, type=Path)
    parser.add_argument("--restore", type=Path)
    args = parser.parse_args()
    release = Release(args.tag, args.merge, args.object)
    if args.archive.stat().st_size > MAX_ARCHIVE:
        raise ValueError("Oversized release archive")
    files = verify(args.archive.read_bytes(), release, args.trust)
    if args.restore:
        args.restore.mkdir()
        for name, content in files.items():
            dest = args.restore / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(content)
    print(f"Verified {release.tag} at {release.merge} with {len(files)} public evidence files.")


if __name__ == "__main__":
    main()
