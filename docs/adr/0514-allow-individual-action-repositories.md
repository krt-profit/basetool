# ADR-0514 — Review individual action repositories and their transitive references

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** REQ-OPS-034 · #4580 · [Policy and recovery](../action-policy.md)

## Context

An owner pattern permits unrelated actions. A composite dependency can introduce further
repositories even when the direct revision stays immutable.

## Decision

Use repository-specific permissions and SHA enforcement together. Apply the version-controlled
policy to GitHub-owned and third-party references, including nested composite calls. Check
public metadata without credentials. Keep policy administration outside the workflows.

## Consequences

The verification job depends on the public manifest service. Unknown sources and incomplete
metadata block the gate. Pin updates within an approved repository keep the normal PR flow.
A maintainer can recover with the prior reviewed settings while keeping SHA checks active.
