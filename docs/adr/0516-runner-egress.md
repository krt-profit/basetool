# ADR-0516 — Review runner egress before enforcing destination limits

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** [REQ-OPS-084](../specs/deployment-delivery.md#req-ops-084--limit-egress-during-signing-and-publication), [ADR-0508](0508-release-index-identity.md)

## Context

Signing and publication need GitHub, registry and identity services. A static cloud address
range grants access to unrelated tenants. Endpoint rotation, artifact redirects and runner
control traffic make an untested deny rule capable of interrupting publication.

## Decision

Use the disposable Linux VM's existing IPv4 and IPv6 packet filters during the sensitive
steps. Resolve only the reviewed service names at startup. Keep normal runner sessions,
loopback and the configured resolvers available. Scope the two private chains to new traffic
owned by the runner user. Keep destination metadata on the runner. Only fixed categories,
counts and pass or fail status go into Actions.

The workflow verifies the policy file against a literal digest before installing and
removing the rules. Start in observation mode. Enforcement needs a separate operator
decision for each job and a successful, complete observation on main with the same digest.
See the [rollout and recovery procedure](../ci-egress.md).

## Consequences

There is no telemetry vendor or additional trusted action. Setup and cleanup add runner
time and DNS lookups. A reviewed trial can expire, and an address change can require a new
trial. Existing connections, other users and shared addresses limit the assurance available
on a hosted runner with administrator privileges. Signing identities, artifact checks and
the permission boundaries remain necessary.
