# ADR-0508 — Verify the image index before signing and release tagging

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** [REQ-OPS-078](../specs/deployment-delivery.md#req-ops-078--sign-and-publish-exactly-the-selected-release-indexes), REQ-OPS-021, REQ-OPS-023, REQ-OPS-036

## Context

A service build emits an index per architecture that includes the runtime manifest and its
BuildKit evidence. The final index combines both architectures and has its own digest.
Resolving a tag after pushing leaves a gap between selecting the build result and signing it.
Bundle inspection also needs to follow the selected bytes. A job that builds an image can
leave runner state behind for subsequent steps.

## Decision

Use the Buildx result descriptor for assembly and the build outputs for both bundles.
The assembly job reads each candidate by digest and compares the two runtime children with
the scanned build outputs. It checks evidence associations and source revisions. Reused
indexes come directly from the plan with a signature tied to the selected main commit.
Keep the per-platform Trivy scan in the build job (ADR-0316).

Only a fresh, checkout-free matrix signs and records GitHub provenance. It receives the
validated indexes. A separate publisher applies the release tags after the matrix succeeds.
The publisher and promotions check each returned digest and verify the tag in the registry.

This amends ADR-0137 and ADR-0210 on assembly and ADR-0145 on the signing job. Release
membership follows ADR-0440.

## Consequences

The registry holds an intermediate assembly tag per service. Its value has no authority in
digest selection. Buildx must support metadata output for index creation. A separate publisher
adds a runner and serial registry writes. Publication across repositories is not atomic.
A mismatch stops the job and requires [reconciliation](../deployment.md#release-index-verification)
before promotion. No deployment credential or host software changes.
