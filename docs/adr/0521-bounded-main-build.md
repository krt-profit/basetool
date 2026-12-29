# ADR-0521 — Bound concurrency during the main cache build

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Related:** [REQ-OPS-074](../specs/deployment-delivery.md) · amends the main job budget in [ADR-0502](0502-the-backends-tests-run-in-two-parallel-jobs.md)

## Context

A protected push can miss all or part of the merge group's build cache. Tests, analysis and
container services then compete on one runner. An interrupted runner can leave no Gradle
failure or final summary. A shutdown signal alone cannot identify memory exhaustion.

## Decision

Keep one writer and the complete build. Run it with project parallelism disabled and at most
two Gradle workers even after a successful handoff. Give only this job 120 minutes. Keep the
pull request and merge group jobs separate and their verdict unchanged.

[Gradle can execute isolated tasks concurrently](https://docs.gradle.org/current/userguide/configuration_cache.html)
despite `--no-parallel`. A main-only init script assigns every task in a build the same
[shared service](https://docs.gradle.org/current/userguide/build_services.html) with one permit.
This limits concurrent tasks on both new and restored graphs. Work within a task can still
use a second worker.

Stream elapsed seconds, available memory, free swap, free disk space and the kernel's cumulative
OOM kill count once a minute while Gradle runs. The sampler is optional and cannot decide the
build result.

## Consequences

The full build can take longer. The worker cap limits Gradle concurrency, not individual tool
heaps or container memory. A final interruption can still lose the last interval. Splitting
the cache writer would require reconciling multiple sets of outputs and encrypted state.
