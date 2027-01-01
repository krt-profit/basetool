# ADR-0525 — Keep changes to public UEX quotes in receipt order

- **Status:** Accepted
- **Date:** 2027-01-01
- **Deciders:** Repository owner
- **Related:** [REQ-DATA-030](../specs/data-persistence.md#req-data-030--uex-price-averages-container-sizes-and-terminal-services-are-stored-typed), [REQ-TRADE-007](../specs/trade-routes.md#req-trade-007--the-data-basis-is-the-current-stock-without-restock), [#4660](https://github.com/krt-profit/basetool/issues/4660)

## Context

A destination's inventory and its forecast demand answer different questions. Either can change
while both prices stay constant. The price span in REQ-TRADE-199 counts a report once by source
time. That key cannot preserve two different quantities sent under the same timestamp. Applying
a later correction to an earlier route would also give an offline comparison information the
planner did not have.

## Decision

The hourly UEX price job records changes to the accepted public matrix in
`trade_market_observation`. The table starts empty. A price row in an existing database carries
no evidence of when this installation first received a particular quote.

- Each chunk locks existing prices in ID order, stores the matrix and the existing price reports,
  then appends changed states in the same transaction. Compare the whole typed state to the last
  retained one with null-safe equality. A failed chunk rolls back all three writes together.
  For a recoverable persistence failure the writer retries individual rows. Each recovered
  change counts once. A partial fetch supplies evidence only for accepted rows. Neither a missing row
  nor a sweep is evidence that a terminal ran out of goods.
- The price row owns the observation. Snapshot the terminal and material IDs, since a catalogue
  merge can change which material owns a price row (REQ-DATA-046). The initial receipt and
  subsequent changes include both sides of that row. Capture the averages the planner actually
  knew, including missing values after a version change. No range, account, pilot or flight data
  take part. Versions carry the evidence available at ingestion, including an unknown version.
- Read observations by `terminal_id`, `material_id`, then `first_seen_at` and `observation_id`.
  The receipt time records ingestion of a changed chunk. It cannot prove the exact time a member
  opened a snapshot. Restrict a comparison to what was known at its cutoff, including the then
  available live version and the version evidence of the individual price row.
  `reported_at` describes source age, may be missing and can move backwards. Treat a repeated
  report time as a revision when comparing distinct reports. A new source timestamp counts as
  a report even if the price and quantity stay the same. A version or average change alone
  adds a row for context without providing an independent measurement. An unknown quantity and zero
  have separate meanings. Keep `scu_sell_stock` distinct from `scu_sell`.
- The price range job expires observations older than 30 days by first receipt in its existing
  cleanup, before UEX calls. Filter the receipt window when reading, even if the job is late.
  After expiry the next accepted quote starts a new window. The price row's removal cascades.
  The observation table feeds no production calculation, price range, API or export of member data.

## Consequences

The existing jobs keep their audit and monitoring boundaries. A failure in recording or expiry
fails the associated work. Each chunk of up to 500 prices adds a single set-based insert with
one indexed latest-row lookup per price. The primary key starts with `material_price_id` for
that lookup and cascading deletes. An index on `first_seen_at` serves expiry.

A sizing run on PostgreSQL 18 with 2,619 synthetic price rows, 30 changes each, all numeric
columns populated, two version strings and seven box sizes per row used 20,799,488 bytes of
table storage and 5,177,344 bytes of indexes. The combined **24.8 MiB** corresponds to one
change per pair per day. Four changes per day project to about 99 MiB. A change to every pair
on every hourly poll would give 1,885,680 observations and about 595 MiB at the measured density.
Real write rates, box lists, index fill and dead rows can change these amounts.

The synthetic plans used a backward primary key lookup for each of 500 prices and the receipt
index to expire 2,619 rows. The sizing exercise measured a freshly populated relation. It excludes
WAL, backups, vacuum and concurrent load and gives no bound on production latency.

Check growth against the whole application database (REQ-DATA-016, REQ-OBS-026). At the
526.2 MiB baseline, the 80 % warning on a 768 MiB buffer allows 88.2 MiB of growth across
all tables. Before reducing the polling interval or expanding collection, compare actual
daily growth and capacity using the PostgreSQL dashboard and the following aggregate query.
The figures include retained physical space even after expiry. Reassess the capacity if the
projected total crosses the threshold.

```sql
SELECT pg_total_relation_size('trade_market_observation') AS bytes_with_indexes,
       pg_database_size(current_database()) AS database_bytes,
       pg_size_bytes(current_setting('shared_buffers')) AS buffer_bytes;
```

## Alternatives considered

- Reuse the price span table. A correction would overwrite evidence or inflate the number of
  reports behind a member's price range.
- Store a copy of every poll. Repeated reads of one cached response would dominate both the
  storage budget and the sample.
- Read UEX history on every search. This adds external calls and cannot recover the local
  first receipt time.
