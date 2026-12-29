# ADR-0507 — Separate dependency execution, maintenance and release tagging

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** REQ-OPS-023, 034, 035, 054, 059, 077 · #4571 · [CI runbook](../ci-trust.md)

## Context

A version alone cannot establish the bytes used by a controller. CI and provisioning must agree
on collection content. An update job can execute proposed tools, and a dependency graph job
executes the build. Later steps on the same runner inherit its filesystem and process state.
GitHub accepts skipped required jobs, including those skipped after a prerequisite fails.

## Decision

Lock the controller dependency closure and test it offline. Require a signed image by digest
and matching build inputs for provisioning. Generate proposals and dependency snapshots with
read-only access. Fresh jobs validate expected data before narrowly scoped writes. A separate
required job evaluates every dependency outcome, including intended event-specific skips.

Use workload federation for a private maintenance App without a tag exception. Bind trust to
the four named workflows, approved events, protected branch and maintenance environment.
Schedule Compose discovery on the default branch and read PR input as data. Reserve the existing
tag exception for the release App in a checkout-free job. Keep publication separate.

This amends ADR-0201 and ADR-0215 on bot identity and trigger, ADR-0391 on tool execution,
ADR-0208 on graph verification and ADR-0325 on the final required result.

## Consequences

The controller build needs the pinned base and wheel sources. Offline role checks and an
already available verified controller are independent of Galaxy. Compose follow-up may wait
for the next scheduled run. An environment recreation requires updating its federation
policies. A missing snapshot, unreadable input or policy mismatch stops the affected operation.
The first controller publication and first authenticated write require a protected main run.
