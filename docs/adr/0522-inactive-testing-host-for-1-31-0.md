# ADR-0522 — Confirm the production role alone for 1.31.0 while testing is inactive

- **Status:** Accepted · narrowed for 1.31.1 by [ADR-0530](0530-release-1-31-1-checks.md)
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Narrows:** [ADR-0418](0418-the-stable-promotion-stops-on-changed-host-scripts-until-confirmed.md) and
  [ADR-0440](0440-a-release-is-what-one-release-images-run-published.md) for the host script installation scope of 1.31.0
- **Related:** [REQ-OPS-045](../specs/deployment-delivery.md) · #4265 ·
  [production runbook](../RELEASE_1.31.0_PRODUCTION_RUNBOOK.md)

## Context

The 1.31.0 release can proceed while testing stays offline. A single confirmation for both hosts
would incorrectly attest to a role run on testing. The testing tags can still advance.

## Decision

For exactly `1.31.0`, allow the operator to set `testing_inactive_1_31_0=true` together with
`host_scripts_installed=true` after documenting the inactive host and its deployment block.
This confirms that the role from the tag ran on production and the installed scripts and
companions match. Reject the exception before resolving images for any other version or
without the production confirmation. Record the scope in the summary and approval. Keep the
manifest comparison, signature and provenance checks, and all host-side checks.

## Consequences

Keep testing protected against manual and automatic deployment, including on reboot. Before
its next deployment install and verify the scripts for the target, provision the pseudonym key,
verify a fresh backup and repeat the storage-place check. All other promotions, including a
rollback to 1.30.4, retain the two-host rule.

## Alternatives considered

- A single confirmation with a different meaning for 1.31.0 would leave the operator's choice
  invisible in the approval record.
- Skipping the manifest check would also remove the production safeguard.
