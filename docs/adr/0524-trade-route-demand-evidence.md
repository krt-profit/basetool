# ADR-0524 — Distinguish forecast demand from destination inventory

- **Status:** Accepted
- **Date:** 2027-01-01
- **Deciders:** Repository owner (@greluc)
- **Related:** [Trade routes](../specs/trade-routes.md) REQ-TRADE-035…037, #4659

## Context

The [UEX response](https://uexcorp.space/api/documentation/id/get_commodities_prices/) separates
the terminal's stock from the forecast quantity it will buy. A buyer can have stock even when
there is no positive forecast. A price margin cannot cover the resulting risk of unsold cargo.

## Decision

Use only a positive demand forecast as a market cap. A member can also report a remaining
quantity. Keep the grade, age and personal exclusions. Mark open quantities at the sale and qualify the repeat count. If every ordinary
answer relies on unknown demand, use the same search on the subset of offers with known amounts
to find one comparison on a different set of terminals from the winner. This pass shares the
job deadline and its flight times. Keep the winning plan and publish at most the configured
number of alternatives. The extra slot is a comparison, outside the ordinary profit ranking.

## Consequences

Crews can see how much cargo depends on an uncertain sale. A positive forecast is still an
estimate. A comparison can take extra search time and may be absent, for example when all allowed
destinations lack a forecast. The engine needs no new API fields or additional network round trip.

## Alternatives considered

Discarding every offer without a forecast would remove otherwise tradable destinations. Sorting
only the regular shortlist cannot recover a candidate that was already pruned.
