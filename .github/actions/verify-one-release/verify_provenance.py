"""Verify the GitHub provenance of each promoted image at build and release time."""

import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

MODULES = ("backend", "frontend", "ingest", "keycloak", "config", "keycloak-spi")
REPO = "krt-profit/basetool"
PREDICATE = "https://slsa.dev/provenance/v1"
IDENTITY = (
    rf"^https://github\.com/{REPO}/\.github/workflows/release-images\.yml"
    r"@refs/(heads/main|tags/v[0-9]+\.[0-9]+\.[0-9]+)$"
)


def download_history(digest, destination):
    """Stream every page to a fresh JSON Lines bundle for source-specific verification."""
    command = [
        "gh",
        "api",
        f"repos/{REPO}/attestations/{digest}?per_page=100",
        "--paginate",
        "--jq",
        ".attestations[].bundle",
    ]
    with destination.open("xb") as file:
        subprocess.run(command, stdout=file, stderr=subprocess.PIPE, check=True, timeout=90)
        if file.tell() == 0:
            raise ValueError("No attestations")


def verify_subject(image, digest, commit, bundle):
    """Match one exact subject in a provenance statement with a trusted source certificate."""
    command = [
        "gh",
        "attestation",
        "verify",
        f"oci://{image}@{digest}",
        "--bundle",
        str(bundle),
        "--repo",
        REPO,
        "--cert-identity-regex",
        IDENTITY,
        "--source-digest",
        commit,
        "--deny-self-hosted-runners",
        "--predicate-type",
        PREDICATE,
        "--format",
        "json",
    ]
    response = subprocess.run(command, capture_output=True, check=True, timeout=90)
    results = json.loads(response.stdout)
    expected = {"name": image, "digest": {"sha256": digest.removeprefix("sha256:")}}
    for result in results:
        statement = result["verificationResult"]["statement"]
        if statement["predicateType"] == PREDICATE and expected in statement["subject"]:
            return
    raise ValueError("No matching verified subject")


def verify_release(digests, origins, revision):
    """Return a summary only when both the original and selected release are attested."""
    if set(digests) != set(MODULES) or set(origins) != set(MODULES):
        raise ValueError("Expected the six release artifacts")
    if not all(re.fullmatch(r"[a-f0-9]{40}", sha) for sha in [revision, *origins.values()]):
        raise ValueError("Invalid source revision")
    if origins["config"] != revision or origins["keycloak-spi"] != revision:
        raise ValueError("The two bundles must originate from the selected release")
    for module in MODULES:
        if not re.fullmatch(r"sha256:[a-f0-9]{64}", digests[module]):
            raise ValueError("Invalid image digest")
    reused = 0
    for module in MODULES:
        image = f"ghcr.io/krt-profit/basetool-{module}"
        with tempfile.TemporaryDirectory() as work:
            bundle = Path(work) / "history.jsonl"
            download_history(digests[module], bundle)
            for commit in dict.fromkeys((origins[module], revision)):
                print(f"Checking {module} at {commit}", flush=True)
                verify_subject(image, digests[module], commit, bundle)
        reused += origins[module] != revision
    return f"GitHub provenance verified for all six artifacts of {revision}, including {reused} reused."


def main():
    """Fail the promotion on incomplete, inconsistent or unavailable evidence."""
    try:
        summary = verify_release(
            json.loads(os.environ["DIGESTS"]),
            json.loads(os.environ["ORIGINS"]),
            os.environ["REVISION"],
        )
    except (ValueError, KeyError, TypeError, OSError, subprocess.SubprocessError) as error:
        print(f"::error::Release provenance failed ({type(error).__name__})", file=sys.stderr)
        return 1
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as output:
        print(f"\n{summary}", file=output)
    return 0


if __name__ == "__main__":
    sys.exit(main())
