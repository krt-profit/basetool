# ADR-0507 — Separate dependency execution, maintenance and release tagging

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** REQ-OPS-023, 035, 059, 077 · #4571 · [CI runbook](../ci-trust.md)

## Context

An update job may execute proposed tools. Later steps on the same runner inherit its
filesystem and process state. A credential used to maintain dependencies must not grant
the authority to create protected release tags.

## Decision

Generate proposals with read-only access. Fresh jobs validate expected data before narrowly
scoped writes. Use workload federation for a private maintenance App without a tag exception.
Bind trust to the four named workflows, approved events, protected branch and maintenance
environment. Schedule Compose discovery on the default branch and read PR input as data.
Reserve the existing tag exception for the release App in a checkout-free job.
Keep publication separate.

This amends ADR-0201 and ADR-0215 on bot identity and trigger and ADR-0391 on tool execution.

## Consequences

Compose follow-up may wait for the next scheduled run. Recreating the environment requires an
update to its federation policies. Verify the first authenticated write on protected main
before retiring any overlapping permissions.
