# ADR-0526 — Check packing after route selection

- **Status:** Accepted
- **Date:** 2027-01-01
- **Deciders:** Repository owner (@greluc)
- **Related:** [REQ-TRADE-015 and REQ-TRADE-018](../specs/trade-routes.md) · #4661 · [ADR-0471](0471-route-durations-come-from-an-own-travel-time-model-on-p4k-drive-data.md)

## Context

A 48 SCU purchase fits two boxes of 24 SCU. Taking the largest box first can leave
16 SCU when both terminals list only 24 and 32 SCU. The time model fills remainders
with smaller boxes, down to 1 SCU. The terminals may not supply or accept those boxes.
Likewise, two ships with the same capacity may have different freight grids. A dock
flag alone cannot establish what loading service a pilot can use in the game.

## Decision

Check the selected routes when describing them. Preserve the search, times, fees,
ranking and available choices. For each ship's share of each lot, intersect the
reported sizes of both offers and the ship with both terminal limits and the known
freight grid sizes. A missing constraint stays unknown. Never assume repacking.

Find the largest volume up to the planned quantity that whole boxes can fill.
The smallest reachable volume per residue modulo the smallest box suffices. Adding
that box reaches all larger volumes with the same residue. Work per check therefore
depends on the range of box sizes even for large holds.

At each stop sum the separate lots' whole-box quantities per ship and commodity.
Only auto-load and freight elevator transfers use the box mix to estimate time.
Dock transfers have a fixed duration.

When the individual grids cover the hold, check the space available for the cargo
aboard each leg. For each group of compatible sizes, sum the maximum whole-box
capacity over grids for those sizes. Also check how many boxes of each size in the
time estimate can fit. These bounds can reveal a contradiction. They cannot confirm
a physical arrangement or the rules for moving boxes in the game.

Check dock information only for ships actually loading or unloading at the dock.
Put advice at the affected stops of the in-app plan. Leave the Exchange representation
unchanged. Include the anonymous loading evidence in the route cache key.

Read factory grids together when planning. A flight summary requires no grid lookup.
Use individual grids from a mission's visible outfits within the planning call only.
Frozen ship values keep the hold and box sizes. Flag the missing individual layout
when the crew edits the flight or opens a copy without current grid evidence.

## Consequences

Members can compare plans, verify availability in the game and adjust quantities or
loading methods themselves. Saved plans without these checks can still be read.
More accurate handling times or hard exclusions require evidence from flights.

## Alternatives considered

Rejecting a lot for an incomplete report could hide a viable trade. A three-dimensional
packing solver would require reliable geometry and handling rules for each ship.
