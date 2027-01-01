# ADR-0523 — Limit distinct commodities per ship and leg

- **Status:** Accepted
- **Date:** 2027-01-01
- **Deciders:** Repository owner (@greluc)
- **Related:** [REQ-TRADE-034, REQ-TRADE-038 and REQ-TRADE-201](../specs/trade-routes.md) · #4654 · amends [ADR-0472](0472-the-route-search-is-pure-java-without-a-native-solver.md), decision 4, and [ADR-0474](0474-convoy-routes-share-one-stop-sequence-with-cash-per-ship.md)

## Context

A pilot can handle several boxes of one commodity more easily than the same volume of
different commodities. A ship with a limit of one may sell ore and buy gas at the same
stop. It cannot keep ore on board while taking gas. Counting purchases or restricting
the commodities for the whole trip would exclude valid trades.

Two ships holding nine and one SCU have ten SCU together. If each takes just one kind,
two lots of five SCU of different kinds cannot both fit. Splitting a pooled cargo plan
in proportion to capacity can therefore overstate the achievable profit.

## Decision

Count a commodity once on each ship from purchase up to but excluding sale. Carry
unsold freight forward, including commodities for which the market has no buyer.
A fresh web plan starts at three. Zero leaves the choice unrestricted, as do stored
filters without this field and the existing Exchange contract.

Keep the min-cost flow and linear programme when their allocations fit. Check the mix
before rounding. For a binding limit, use a binary variable in ojAlgo for each ship,
leg and commodity that can compete for a slot. Bound all paths for that commodity
together by the free space and available quantity. The number of active variables may
not exceed the slots left after fixed cargo. If a pilot lowers the limit below the
current load, minimise excess kinds across future departures before maximising profit.
The search over stop orders stays separate.

Use pooled cargo to estimate a convoy's profit. Accept a split only if each ship can pay
and carry its share. Otherwise evaluate the feasible per-ship plan. Apply the same
occupancy check to rounding, spare capacity, manual additions and onward flights.
When a fractional split strands units after rounding, compare the two passes in whole
SCU. Keep the fair split on a tie.

## Consequences

The extra optimisation costs time when many kinds compete. It uses the existing solver
and allocates space according to the market and itinerary, independent of the number
entered by a pilot. An unrestricted convoy keeps the pooled comparison in REQ-TRADE-038.

## Alternatives considered

- Dropping surplus kinds after planning can discard a high-volume trade in favour of
  a single unit with a higher margin.
- Counting kinds across the convoy would prevent two ships from each taking a
  different commodity at a limit of one.
