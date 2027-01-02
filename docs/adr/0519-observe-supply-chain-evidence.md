# ADR-0519 — Measure supply chain verification independently of publication

- **Status:** Accepted · narrowed for 1.31.1 by [ADR-0530](0530-release-1-31-1-checks.md)
- **Date:** 2026-12-29
- **Deciders:** @greluc

## Context

A stopped check can leave a previous result visible. A partial set of image proofs cannot
establish release integrity.

## Decision

A protected, read-only workflow checks the latest published subjects and the recent input
history independently of release and PR jobs. Export bounded category outcomes and verified
subject counts via the public CI status collector. Keep failures active through outages.

## Consequences

The monitor needs read access to packages, attestations and check results. No workstation
agent or extra host credential is required. The [operating procedure](../ci-verification.md)
covers the observation window, alert delivery and recovery.
