# ADR-0470 — Trade routes run on an own engine over the synced UEX prices

- **Status:** Accepted
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-001…008) · #2824 ·
  #3451 · #3455

## Context

The roadmap item #2824 asks for trade routes beyond what UEX offers and for a recorded choice
between UEX's own route computation and our own. UEX's `/commodities_routes` is single-hop and
single-commodity, capped at 500 rows, knows no ship, capacity, budget or time, and ranks by an
undocumented score. UEX's `/commodities_prices_all` serves every price row with an inventory grade
0–7 per side, the reported stock and demand and the row's report time, without a token. UEX serves
no maximum stock, no restock rate and no "probably available" flag. Its API terms are silent on
caching and derived results; its site terms say non-commercial. The Basetool already syncs prices
and terminals into `material_price` and `terminal`.

## Decision

1. We compute trade routes with **our own engine on the locally synced UEX prices**. UEX
   `/commodities_routes` is neither synced nor used, not as a seed and not as a cross-check.
2. **No UEX call inside a request.** Prices sync hourly in a job of their own; everything else stays
   in the daily sweep. A computation reads local data only.
3. **No token.** Every endpoint the route tool needs answers token-free; the sync metrics show it
   if the undocumented token-free quota ever bites. No written confirmation is sought from UEX.
4. **The inventory grade replaces the Boolean** in `material_price`, per side.
5. **Age bands from UEX's report time:** fresh up to 7 days, stale up to 15, expired beyond; an
   expired price never enters a route. "Probably available" is a fresh row whose grade leaves room.
6. **Current stock only.** The engine estimates no restock; it says how many runs today's stock
   covers.

## Consequences

- Multi-stop routes, convoys, budgets and travel times rest on data we hold, and a route request
  never waits on, or fails with, UEX.
- Prices are at most an hour behind UEX plus UEX's own lag; the age bands make stale data visible.
- The hourly job adds 23 calls a day; the route tool stays within about 50 token-free calls a day.
- Restock remains unknown; a route that empties a terminal says so through "runs covered".

## Alternatives considered

- **UEX `/commodities_routes`:** single-hop, no ship, capacity or time, an opaque score; nothing of
  #2824 beyond A→B builds on it.
- **Live UEX calls per request:** couples every route to UEX's availability and quota.
- **A UEX token:** nothing the tool needs requires one, and a token is a secret to rotate.
- **Restock estimates from history or the P4K shop inventories:** the P4K values are offline design
  values, and no source states a restock rate.
