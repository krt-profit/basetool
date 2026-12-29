# ADR-0520 — Retain signed evidence with the immutable release

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** REQ-OPS-088, [ADR-0145](0145-build-provenance-anchored-outside-the-registry.md), [ADR-0508](0508-release-index-identity.md)

## Context

Actions artifacts and logs expire independently of releases. Registry availability, scanner
databases and trust roots change. A later review needs the selected manifests and signatures
as they were at publication. Regenerating a signature on a retry changes its bytes.

## Decision

Keep a single public evidence archive beside the eight release SBOMs for the entire release
lifetime and at least three years. A read-only collector waits for the matching tag run.
The existing publisher independently verifies the signed OCI subjects and checked-in inputs,
then attests the inventory and SBOMs together. The archive contains the signed inventory,
the public bundles and only the selected evidence files. Attest the final ZIP separately
in GitHub's store and verify its exact bytes before any release write. This keeps the
archive's own signature outside its subject. Reuse an existing verified archive byte for
byte, including drafts hidden from the collector when staging data has expired.
Require independent trust roots and Git coordinates on restore.

## Consequences

The release now waits for registry publication and scan completion. The tag starts the image
workflow independently. Only the collector needs Actions read access. Failures are visible
in the two workflow results. No deployment credential, new signing service or permanent
workflow key is needed. Whole-release deletion still needs administrative controls.
The [runbook](../release-evidence.md) defines access, deletion, verification and recovery.
