# ADR-0517 — Review signed runtime bases as a pair

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc

## Context

A pinned upstream digest can still need Alpine or UBI fixes. Resolving packages inside each
release build makes its OS contents depend on the date and mirror. A binary rollback must
still work after those mirrors change.

## Decision

Keep the two OS recipes as named BuildKit targets in the existing Dockerfiles. This preserves
the dependency update flow, licence checks and local architecture tests. Build the targets
independently on native runners. After the first pin, the production and sandbox stages consume
a public GHCR digest. [BuildKit skips unrelated stages](https://docs.docker.com/build/building/multi-stage/).
Public access keeps forks and local builds independent of installation credentials. Neither base
contains application code, private configuration, credentials or application images.

Assess both architectures before signing. Bind the release-independent base record to the
protected workflow identity. The maintenance App proposes only the lock and the two Dockerfiles.
The owner reviews the pair together, including its previous verified state for rollback. CI
warns on ageing pins and stops stale publication while the repair path remains open.

## Consequences

The first verified pair needs a separate generated pin PR after the new main workflow exists.
Package publication and pin adoption are separate decisions. CI periodically reads the registry
and scanner database. A daily check can fail without changing the last approved runtime. The
[runbook](../runtime-bases.md) covers escalation and recovery. REQ-OPS-024 and REQ-OPS-070 use
the base targets, and REQ-OPS-085 sets the refresh policy.
