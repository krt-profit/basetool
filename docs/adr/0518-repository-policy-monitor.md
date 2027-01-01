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

Accept the [known null](../ci-policy-monitor.md#known-null-in-the-installation-list) under
REQ-OPS-086. Independent owner review accounted for the five visible installations. GitHub
returns one additional null whose identity cannot be verified. Accept that residual risk only
while the fixed inventory, reviewed baseline, release identity and every other check match.
Warn on the run and require all seven checks for recovery. Never derive a baseline from this
response. A change to the approved set requires separate review of this rule.

## Consequences

The App can see installation metadata across the organization. Repository access remains
scoped to this project. A revision is an indirect signal for hidden bypass changes. A public
API outage or any other incomplete result causes a coverage alert. The [runbook](../ci-policy-monitor.md)
describes response, review and expiration.
