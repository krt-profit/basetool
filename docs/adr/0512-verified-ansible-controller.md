# ADR-0512 — Verify one Ansible controller for CI and host provisioning

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** REQ-OPS-034 · [ADR-0188](0188-the-host-bootstrap-is-an-ansible-role.md) · #4572

## Context

A version alone cannot establish the bytes used by a controller. CI and provisioning must agree
on collection content, including transitive dependencies.

## Decision

Extract only the reviewed collections from a hash-locked distribution and verify their locked
manifests and file contents. Run role checks offline without the controller user's inventory or
credentials. Publish the exact checked image from protected main, attest the build and bind its
signature to the controller inputs. Require both the digest and that binding for provisioning.

## Consequences

The build needs the pinned base and wheel sources. Offline role checks and an already verified
controller are independent of Galaxy. Keep the matching checkout and signed digest together for
[rollback](../dependency-pins.md#ansible-controller).
