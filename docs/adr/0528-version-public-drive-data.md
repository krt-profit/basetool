# ADR-0528 — Key public drive data by committed catalogue changes

- **Status:** Accepted
- **Date:** 2027-01-01
- **Deciders:** Basetool maintainers
- **Related:** [REQ-TRADE-017 and REQ-TRADE-019](../specs/trade-routes.md), [REQ-DATA-011](../specs/data-persistence.md), #4679

## Context

The planner needs quantum-capable ship types and preferred drive ports for every visit.
Scanning the imported trees for each batch of ships repeats work across members. An import can
replace trees or correct a drive without changing the displayed patch version. Price updates
can change the route data version while every drive stays the same.

## Decision

Cache one immutable projection of capable type ids, selected ports (including the marker for a
tree without a drive) and drive facts per revision in the backend. Resolve ship metadata,
eligibility for the picker, loadouts, drive precedence, version labels and member access at
read time. Only read-only transactions use the projection. The first lookup pins it until the
transaction ends. The resolver checks each ship's drive support against this same projection.
The Exchange route catalogue also requires a matching drive revision for reuse and bypasses
its cache if the caller has no pinned revision. Competing misses on the drive projection share
the lookup and build on each backend.

A statement trigger on each input table advances a counter once per writing transaction. The
counter row belongs to the writer's [PostgreSQL backend slot](https://www.postgresql.org/docs/18/monitoring-stats.html#MONITORING-STATS-FUNCTIONS).
Concurrent sessions have separate slots and the server reuses them. The sum of visible counters
advances in commit order, even when writers finish in reverse order. Rollback undoes both the
change and the increment. Readers compare this sum before and after the scalar projections.
A mismatch discards the build and the caller reads the requested data directly.

## Consequences

Each read-only transaction pays for one small revision query on a hit. It borrows no second
database connection. A cache entry holds no entities, market data, personal ships, loadouts,
settings or permissions. Caffeine limits retained projections by weight and age. The normal
UEX, SC Wiki and P4K eviction paths also clear the cache. Eviction or an oversized projection
can require another build. Writes to unrelated items on the same input tables can cause an
extra refresh. A new source of drive facts must participate in revision tracking.

## Alternatives considered

- A cache keyed by the patch label misses corrections within the same patch.
- Application events alone do not reach all replicas or cover direct database changes.
- A single counter row would serialize writers throughout imports and introduce a shared lock
  across unrelated write paths.
