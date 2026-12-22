# ADR-0490 — The loadout module owns the loadouts of hangar ships

- **Status:** Accepted (specified, not implemented)
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`hangar-loadouts.md`](../specs/hangar-loadouts.md) (REQ-LOADOUT-025,
  REQ-LOADOUT-026) · [`module-boundaries.md`](../specs/module-boundaries.md) (REQ-MOD-001,
  REQ-MOD-003, REQ-MOD-006) · ADR-0231 · ADR-0233 · #4329 · #4316

## Context

A loadout hangs on a hangar ship, but what uses it lies all over the domain: a calculator computes
from it, missions and the unit overview show it, trade routes plan by its quantum drive and cargo,
and connected applications sync it. The backend's modules depend on lower ranks only
(REQ-MOD-003). `hangar` and `blueprint` share rank 7, and the calculator needs both: the ship from
one, the crafting-quality formula from the other.

`hangar` already carries ships, loaners, imports, wipes and the unit overview.

## Decision

1. **A new Modulith module `loadout`, rank 8,** owns loadouts, slot entries, notes, shares of
   loadouts and the calculator. It depends on `hangar`, `blueprint` and `catalogue` and on the
   platform modules below them.
2. **`mission`, `traderoute` and `exchange` depend on `loadout`,** never the other way round. They
   read through `loadout.api`.
3. **The hangar reports what happens to a ship** (a type change, a concept mark, a deleted,
   restored or merged ship, a wipe) through observer SPIs that `loadout` implements, inside the
   hangar's transaction, as `ShipLeavesMissionsObserver` does for missions.
4. **The hangar does not know loadouts.** „Meine Schiffe" reads their marks in a second request to
   the module.

## Consequences

- `hangar` stays as it is, apart from the SPIs it publishes.
- „Meine Schiffe" makes one more request, and the marks can arrive after the list.
- The account merge, the erasure, the data export and the audit get a new participant from the
  first stored row on.
- A second same-rank edge, which an `allow` row would have to excuse, is avoided.

## Alternatives considered

- **Inside `hangar`:** the calculator would need `hangar → blueprint`, two modules of one rank, and
  the hangar would grow a third large responsibility.
- **The model in `hangar`, the calculator in a module above:** every reader would have to join the
  two, and a stored entry and the factory part that counts in its place would be decided in two
  modules.
