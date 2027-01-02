# ADR-0530 — Limit two operational exceptions to the 1.31.1 release

- **Status:** Accepted
- **Date:** 2027-01-02
- **Deciders:** @greluc
- **Narrows:** [ADR-0418](0418-the-stable-promotion-stops-on-changed-host-scripts-until-confirmed.md),
  [ADR-0519](0519-observe-supply-chain-evidence.md) and
  [ADR-0522](0522-inactive-testing-host-for-1-31-0.md) for this upgrade
- **Related:** [REQ-OPS-045 and REQ-OPS-087](../specs/deployment-delivery.md)

## Context

The owner confirmed that testing remains off and protected against manual and automatic
deployment, including after a reboot. The candidate carries the same host files as 1.31.0.
Separately, the verification monitor reported three new references in the offline licence
generator. The input review identified two inventory links and a source identity assertion.

## Decision

For the upgrade from 1.31.0 to 1.31.1 only, allow the
[production comparison](../deployment.md#before-a-promotion-the-host-scripts) with testing
inactive and the complete host manifests identical. Neither host confirmation is set.
Keep the normal workflow, production comparison and approval. Stop if any prerequisite fails.

For publication and promotion of 1.31.1 only, accept the
[exact reviewed references](../ci-verification.md#licence-references-in-1311) during their
original observation window. Keep the failed signal visible. Require all other checks,
including completeness, checksums and provenance. Stop if the delta differs.

## Consequences

The operator records both decisions and the evidence. The testing tags can advance.
Testing stays blocked until its own preparation and comparison. The owner tracks the
alert through a successful protected check and confirmed resolution delivery.
No other release or rollback inherits either exception.

## Alternatives considered

Reusing the 1.31.0 input would attest a role run that did not occur. Suppressing a
monitor result would hide unrelated changes. Waiting for the observation window to
expire alone would leave the input review incomplete.
