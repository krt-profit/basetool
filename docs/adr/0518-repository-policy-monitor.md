# ADR-0518 — Observe GitHub protections with a separate read-only identity

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc

## Context

A normal workflow token cannot inspect all repository and organization protections. A missing
observation can look as quiet as a healthy one.

## Decision

Separate the read-only App and its protected workflow from all writers. Compare canonical
fingerprints with a reviewed baseline and expose only a fixed set of conclusions. Monitor
freshness independently through public run status and the existing node exporter path.
Require a ruleset administrator to review hidden bypasses and the associated revisions.

## Consequences

The App can see installation metadata across the organization. Repository access remains
scoped to this project. A revision is an indirect signal for hidden bypass changes. A public
API outage or partial result causes a coverage alert. The [runbook](../ci-policy-monitor.md)
describes response, review and expiration.

## Amendment of 2026-12-30 approved by @greluc

The owner reconciled the visible grants independently. GitHub counts a null record that
cannot be identified. Accept the residual publication risk for the fixed 30 days in
[REQ-OPS-086](../specs/deployment-delivery.md#req-ops-086--observe-the-repository-security-policy)
while awaiting private clarification. Separate this decision from evidence of recovery.
Pin the approved installation fingerprint independently so a baseline edit cannot transfer
the exception to a different inventory. Retain the coverage warning and all confirmed drift.
The [procedure](../ci-policy-monitor.md#temporary-installation-exception) defines expiry
and early withdrawal.
