# ADR-0504 — Trade routes count with average prices and a margin, and show price ranges as a hint

- **Status:** Accepted
- **Date:** 2026-12-27
- **Deciders:** Repository owner (@greluc)
- **Related:** specs REQ-DATA-030 ([`data-persistence.md`](../specs/data-persistence.md)), REQ-TRADE-198, REQ-TRADE-199, REQ-TRADE-200 ([`trade-routes.md`](../specs/trade-routes.md)) · [ADR-0472](0472-the-route-search-is-pure-java-without-a-native-solver.md)

## Context

A route is planned with prices other players reported to UEX hours or days ago. In the game they move, so a
route that earns a little on paper can lose money on arrival. Three questions had to be answered together:
which price a route counts with, how it allows for a price that is worse, and what a member sees of how much
a price moves.

Measured over game version 4.10.3 on 7,181 predictions of the next report, the last price was off by 4.72 %
on average, UEX's average by 4.27 % and the median by 3.99 %; in the worst twentieth it was at least 20.0,
13.6 and 16.7 %. After a patch the game often gets other prices, and UEX starts its month anew row by row with
the first report of the new version. A row nobody reported since keeps the values of the old one.

## Decision

1. **One expected price for the whole Basetool: UEX's average of the side, else the last reported price**
   (`ExpectedPrice`). A side without a positive last price is not traded.
2. **No average of an older game version is stored.** The price run keeps none for a row last reported before
   the live version, so every reader falls back to the last price without a check of its own.
3. **The member sets a safety margin, 0 to 25 %, 5 % by default.** A purchase counts dearer and a sale cheaper
   by it. The search chooses, bounds and ranks by these cautious prices, and the starting capital has to last
   at them. Expected and cautious profit stand side by side.
4. **The range is a hint and enters no calculation, ranking or filter.** It joins UEX's month, the reports the
   hourly run saw and the prices members met on their flights, and never spans a patch.
5. **Members' prices are kept without the member:** per price row, side and day the lowest and highest one, for
   30 days, only up to 25 % off the last known price. Collect contributions on departure and on
   completion at the last stop. A separate audit event for the contribution would identify the
   member. Omit only that event and retain the mission flight audit (REQ-TRADE-173 and REQ-TRADE-175).
6. **Ranges are read when an answer is written.** They are not in the snapshot the engine computes on, so a new
   range starts no search anew, and a stored route shows today's.

## Consequences

- Routes show clearly lower profits than before, and some that earn at the expected price are not found; an
  empty answer names the margin.
- A single wild report moves a plan less. The jump still shows, because a stored route also compares its last
  reported price with today's.
- For the first weeks after a patch most ranges are unknown. The page says so once per route.
- Until UEX names a new version and the next price run has asked, about an hour, a range can still join old and
  new reports.
- UEX is asked about 84 times a day more: 15 calls every six hours and one an hour for the version.
- The database keeps an estimated 38,000 price reports, a constant size after the first month.

## Alternatives

- **The range's worst end instead of a margin.** Rejected: most ranges are unknown after a patch, and one
  outlier of a month would decide a route.
- **The median of the own reports.** Better in the middle but worse in the tail, which a cautious plan is
  about. The kept reports allow it later without a migration.
- **A check of the game version in every reader.** Rejected: five readers would repeat it, two of them inside
  a query.
- **Keeping who reported a price.** Rejected: the range needs no person, and the data would need an export and
  a deletion.
