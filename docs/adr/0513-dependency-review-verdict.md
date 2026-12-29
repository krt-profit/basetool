# ADR-0513 — Require an explicit dependency review verdict

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** REQ-OPS-034, REQ-OPS-054 · #4574 · [Dependency review guide](../dependency-review.md)

## Context

A dependency resolver executes the build. Giving it write access couples dependency intake to
publication. A failed prerequisite can leave the review job skipped, which GitHub may accept.

## Decision

Resolve with strict verification and read-only access. Validate the submitted snapshot on
a fresh runner. Compare only complete snapshots on internal PRs. Require an explicit verdict
for every event, including manifest review for forks and intentional skips in the merge queue.
This amends ADR-0208 on graph verification and ADR-0325 on the final required result.

## Consequences

The graph plugin and metadata must move together. Missing evidence and unexpected skips
block the check. The required status context stays the same.
