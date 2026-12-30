"""Verify the origin of native release digests before using them as Gradle pins."""

from __future__ import annotations

import hashlib
import subprocess
import tempfile
from collections.abc import Callable
from pathlib import Path

RUFF = "astral-sh/ruff"
SHFMT = "mvdan/sh"
NODE_KEYRING = (
    "https://raw.githubusercontent.com/nodejs/release-keys/"
    "aa9c60e03ede6da1e133786ee621a6083b3a5e71/gpg-only-active-keys/pubring.kbx"
)
NODE_KEYRING_SHA256 = "1a27df3b391ebb75841536d27cc649c2baca2b8ad6588eb035b42e492c7bfab7"
VERIFY_SECONDS = 90
Fetch = Callable[[str], bytes]


class UpdateError(Exception):
    """A lookup, verification or edit that cannot produce a correct proposal."""


def _verify(*command: str) -> bytes:
    """Fail closed on missing tools, unsupported options and invalid or missing signatures."""
    try:
        return subprocess.run(
            command,
            check=True,
            timeout=VERIFY_SECONDS,
            stdin=subprocess.DEVNULL,
            capture_output=True,
        ).stdout
    except (OSError, subprocess.SubprocessError) as error:
        verifier = " ".join(command[:3]) if command[0] == "gh" else command[0]
        raise UpdateError(f"{verifier} could not verify the release evidence") from error


def github_asset(fetch: Fetch, repo: str, version: str, name: str, digest: str) -> None:
    """Bind the downloaded bytes to the release tag and the publisher's verification policy."""
    if repo not in (RUFF, SHFMT):
        raise UpdateError(f"no approved release verification policy for {repo}")
    tag = f"v{version}" if repo == SHFMT else version
    archive = fetch(f"https://github.com/{repo}/releases/download/{tag}/{name}")
    if hashlib.sha256(archive).hexdigest() != digest:
        raise UpdateError(f"{name} differs from its published SHA-256")
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory, name)
        path.write_bytes(archive)
        _verify("gh", "release", "verify-asset", tag, str(path), "--repo", repo)
        if repo == RUFF:
            _verify(
                "gh",
                "attestation",
                "verify",
                str(path),
                "--repo",
                repo,
                "--signer-workflow",
                f"{repo}/.github/workflows/release.yml",
                "--predicate-type",
                "https://slsa.dev/provenance/v1",
            )


def node_manifest(fetch: Fetch, url: str) -> str:
    """Read only the manifest authenticated by Node's reviewed active release keys."""
    keys = fetch(NODE_KEYRING)
    if hashlib.sha256(keys).hexdigest() != NODE_KEYRING_SHA256:
        raise UpdateError("Node.js release keyring differs from the reviewed digest")
    with tempfile.TemporaryDirectory() as directory:
        keyring = Path(directory, "pubring.kbx")
        signature = Path(directory, "SHASUMS256.txt.asc")
        keyring.write_bytes(keys)
        signature.write_bytes(fetch(f"{url}.asc"))
        contents = _verify(
            "gpgv",
            "--homedir",
            directory,
            "--keyring",
            str(keyring),
            "--output",
            "-",
            str(signature),
        )
        if not contents or contents.splitlines() != fetch(url).splitlines():
            raise UpdateError("Node.js checksums differ from the signed manifest")
        return contents.decode("utf-8")
