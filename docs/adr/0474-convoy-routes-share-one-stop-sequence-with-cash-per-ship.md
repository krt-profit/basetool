# ADR-0474 — Convoy routes share one stop sequence with cash per ship

- **Status:** Accepted · decision 5 amended by [ADR-0506](0506-rank-short-convoy-routes-by-each-ships-budget.md)
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-017, REQ-TRADE-022,
  REQ-TRADE-038) · #3457 · #3464 · #3489

## Context

The owner's scope includes routes for several ships flown together, in a unit's route list as well
as in a mission. The ship list enters stored routes and the additive-only exchange schema, so its
shape is hard to reverse. Members pay from their own wallets. Ships differ in drive, capacity and
loading time, and share the stock and demand of each terminal.

## Decision

1. **Every route request carries a ship list** of 1 to 10 ships (types with a count, the member's
   own hangar ships); one ship is the ordinary route, there is one engine path for both.
2. **One stop sequence for all ships.** Every ship flies every leg; a leg lasts as long as the
   slowest ship; a stop costs its overhead once, a surcharge per further loading ship and the
   longest single loading.
3. **Cash per ship:** each ship pays its purchases from its own capital and sales.
4. **A fair LP split:** the cargo plan is an LP over ship, commodity and buy-sell path; it first
   maximises the convoy total, then, holding the total, brings each ship's profit towards its share
   of the effective capacity.
5. **Relaxed search, exact result:** the search scores with the combined hold and summed budgets;
   candidates and alternatives are re-planned exactly and ranked again.

## Consequences

- A unit route can hold a recurring convoy run, and a group can plan one without a mission.
- The per-ship LP and the re-rank cost run time; the benchmark reports a 10-ship convoy.
- Ships that want other stops need another route.

## Alternatives considered

- **Convoys only inside missions:** no unit route could hold one and no group could plan without a
  mission.
- **Ships skipping stops or splitting and meeting again:** sub-routes per ship break the search
  model.
- **One shared cash pool:** members pay from their own wallets.
- **A proportional split of every commodity:** the tightest budget would limit every ship.
