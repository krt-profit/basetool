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

The owner permits the [temporary installation exception](../ci-policy-monitor.md#temporary-installation-exception)
in REQ-OPS-086. The independently reviewed inventory matches every visible grant, but GitHub
returns one additional null record. Separate the bounded workflow decision from evidence
coverage. Require an independent owner check for publication. Keep the missing evidence
warning and any existing installation alarm until a complete observation resolves them.

## Consequences

The App can see installation metadata across the organization. Repository access remains
scoped to this project. A revision is an indirect signal for hidden bypass changes. A public
API outage or partial result causes a coverage alert. The [runbook](../ci-policy-monitor.md)
describes response, review and expiration.
