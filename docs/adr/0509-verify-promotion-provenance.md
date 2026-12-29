# ADR-0509 — Verify release and origin attestations before approving promotion

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** REQ-OPS-036 · [ADR-0440](0440-a-release-is-what-one-release-images-run-published.md) · #4576

## Context

Cosign establishes the release signer. Reviewers also need independent GitHub build evidence
for each digest, including images built on a different commit and reused in the selected release.

## Decision

Resolve once. Require identical source labels on both platforms. Bind each subject to GitHub
SLSA provenance signed by the release workflow for the original build and selected release.
Pass the verified digests through the environment gate. Keep all GitHub API calls off the hosts.
This extends ADR-0440 for the two promotion workflows.

## Consequences

The GitHub attestation store must be reachable before approval. Missing historical evidence can
require a trusted rebuild. Existing deployed images and host-side signature checks are unchanged.
