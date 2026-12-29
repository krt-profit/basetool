# ADR-0506 — Rank short convoy routes by each ship's budget

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** Repository owner (@greluc)
- **Related:** [REQ-TRADE-033, REQ-TRADE-038 and REQ-TRADE-045](../specs/trade-routes.md) · amends [ADR-0474](0474-convoy-routes-share-one-stop-sequence-with-cash-per-ship.md), decision 5

## Context

A convoy can have cash on a ship with a small hold and space on another that cannot pay for
the cargo. Ranking orders by the pooled profit can discard the best route before a ship has to
pay. A separate loss occurs when every pair in a profitable three-stop route ranks below the
pairs the search grows. In one seeded market even the strongest pair ranked 35th or 36th,
depending on the fleet. The search grew 24.

## Decision

When a convoy has at least one limited budget and asks for maximum profit, keep the pooled
estimate for pruning. For orders of up to four stops that survive it, plan by ship before
ranking both the orders to extend and the candidates for answers. Reuse the split of the pooled
cargo when each ship can already pay. Grow an extra batch of starting pairs, the size of one
batch of trade pairs. The default width for these pairs is 48. Later lengths keep the normal
width. Choose by the length of the order being scored, regardless of the requested maximum.

Under a flight time limit, extend one more batch of pairs ranked by payable profit per second.
A pair can leave time to invest the proceeds at the next stop even when it ranks poorly by
profit alone. The time spent travelling puts a lower bound on the profit needed for this batch.
Keep the final objective unchanged. Rounding cargo to whole units and trimming it to the time
limit can both cost the pooled plan more than the plans for the individual ships. Cache only
a valid bound or the payable score. For short orders beyond pairs, price the split before
trimming the cargo so a weak pooled score cannot discard a better payable route.

For a one-way maximum-profit search with limited cash and no required stops, use the
initial pair bounds to join two trades at a common terminal. Keep the highest sum for
each middle stop, then try at most one batch of these orders. The sum only chooses what
to try. A sale can raise the later trade's profit above its initial estimate. This step
scans the sorted pairs twice so a return to the start cannot mask the next best onward
trade. It uses the original estimates even for a saved route that the convoy can no
longer afford as its first trade.

For every objective, rank pairs and, for limited convoys, three-stop orders by what
the ships can pay. Otherwise several trades no ship can start may fill the finalist
list even when the pooled plan trades at every stop. For the third stop also
extend a batch of pairs whose pooled plan a ship cannot pay. An earlier sale can fund that
purchase. A pair enters the answer list only with a payable plan. For profit per hour and
the fastest route, check detours that leave an optional stop idle in the pooled plan before
they take a finalist slot. Otherwise a single unaffordable purchase with many possible detours
could fill the list. Other orders keep the pooled scoring of ADR-0474.
All answers still use each ship's budget. A candidate counts once even when several detours
reduce to it. Shortening a candidate leaves the resulting route eligible for publication.

## Consequences

The extra per-ship plans cost CPU time at short lengths. Four stops for maximum profit and three
for `PROFIT_PER_HOUR` and `FASTEST` bound the size of these additional linear programs. The search
uses the existing deadline, interruption checks and partial results. The wider first step
also benefits longer requests. The search remains heuristic beyond two stops.

## Alternatives considered

- Raising only the finalist count cannot recover an order whose pairs were never extended.
- Solving every long order ship by ship would spend the time available for exploring further
  stops on increasingly large linear programs.
