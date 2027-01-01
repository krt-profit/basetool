# How well does a trade plan survive the trip?

[REQ-TRADE-045](../specs/trade-routes.md#req-trade-045--a-seeded-corpus-gates-the-search-quality-a-benchmark-reports-run-times)
separates three questions. Can the search find a good route for fixed inputs? Does the market still
look the same at the time of trade? Can the pilot actually buy and sell the planned load? The seeded
search tests address the first. The offline comparison addresses the second. Only the flight check
can address the third.

## Replay changed public quotes

Use a private working directory **outside** the checkout. No market data or filled worksheet belongs
in a commit, pull request, CI log or shared test fixture. The comparison runs in the backend test
source set and reads one local file. It starts no Spring application, contacts no market service,
reads no member data and changes no route.

1. From an authorised **local** PostgreSQL copy with public market history, use the
   [read-only projection](trade-observations.sql) to export one JSON object per line. Supply only
   the local database name. This procedure grants no access to a host. Do not copy a production
   database or credentials for this exercise. Keep the export within the same 30-day retention
   limit as its source and remove it after the comparison.
2. Run the wrapper from the repository root with an absolute input path. Pick the time **to the
   kiosk** of the relevant action, including a delayed departure and any unloading before the sale.
   Repeat for different times and holds. These examples use 60 minutes to trade, a 15-minute matching
   window and 256 SCU, the task defaults. Enter whole minutes. The horizon must be positive and the
   tolerance can be zero. The task rejects durations and matching windows outside the supported
   range, including a window whose end would overflow after adding the tolerance.
3. Save only successful runs. The task writes JSON Lines to standard output. There is one record per
   series, side and age band with eligible offers, then one input summary. An empty export gives
   only a zero summary. Keep build output separate and discard incomplete results on failure.

```sh
psql -X -qAt -v ON_ERROR_STOP=1 -d local_market_copy \
  -f docs/research/trade-observations.sql -o "$WORK/quotes.jsonl"
./gradlew -q --console=plain :backend:compareRouteForecasts \
  -ProuteObservations="$WORK/quotes.jsonl" -ProuteEtaMinutes=60 \
  -ProuteToleranceMinutes=15 -ProuteHoldScu=256 > "$WORK/scores.jsonl"
```

The projection exports only public market fields and their local keys. Use UTF-8, numeric prices in
aUEC per SCU, whole SCU, ISO timestamps with UTC offset, explicit nulls and the exact field names.
Keep the SQL order of terminal, commodity, first receipt and observation ID. The ID breaks ties in
receipt time. An ordering violation fails the run. Only synthetic tests run in CI.

## What counts as a forecast

Each new report time after the last known one starts a decision at **receipt**. Rows missing either
the LIVE version or its cutover, undated rows, future reports, reports predating the cutover and
conflicting version tags are excluded. Changing terminal, commodity, version or cutover ends the
series. Different LIVE builds can share a version. Run separate exports for known build boundaries
when available. Do not attribute a change to a hotfix without evidence.

The source is eligible under the planner's default offer rules, including expiry at 15 days. This
comparison additionally requires a known trading grade and a positive last price in hundredths of an
aUEC. The planner's price ceiling of one billion aUEC per SCU also applies to the median and later
quotes. A higher price leaves the stock usable. The comparison keeps at most the five most recent
distinct report times per series. A backdated observation or a revision replaces or fills a slot
**only for future plans**. Its arrival cannot create another decision or replace an earlier outcome.
A repeat poll gives no new evidence.

The outcome is the first new report whose **report time** falls from the planned kiosk time through
the end of the tolerance, inclusive. For a report at 12:00 received at 12:20, a one-hour plan with
15 minutes of tolerance takes the first report from 13:20 through 13:35. A report at 13:10 is too
early even if received at 13:30. A report at 15:00 is too late. No match means missing evidence.
A matched report with a missing side leaves that side unscored. The scorer never searches farther
ahead for a more favourable value.

### Reading a group

Compare like for like by `terminal_id`, `material_id`, `live_version`, `live_since`, `side`,
`report_age` and `settings`. Age at planning has upper bounds of one hour, six hours, one day and
seven days, followed by older eligible offers. Times in settings are durations. For each group:

- `score.offers` counts decisions. Divide `matched` by `offers` for time coverage. End-of-file plans
  are unmatched too. Several decisions can share one outcome. Check `distinct_reports` and group
  uncertainty by market and time block. Adjacent forecasts do not constitute independent trials.
- `sparse_prices` and `sparse_supply` count decisions missing three usable values among the last five
  reports for that comparison. `missing_price` and `missing_supply` count matched decisions with
  enough history but no observed outcome for the respective quantity. Each rule's `samples` divided
  by `offers` gives its evaluated share. An empty group of rules has no score.
- Price rules use the planner's expected price at receipt, the last price and the median of the
  usable last prices. The median of an even count uses the middle pair rounded up to a hundredth.
  For each rule divide `absolute_cents` by `100 × samples` for mean absolute aUEC per SCU,
  `absolute_percent_sum` by `samples` for mean absolute percentage error relative to the later price,
  and `adverse_cents` by `100 × samples` for mean downside. A higher purchase or lower sale is worse.
  `margin_breaches` counts prices worse than the planner's default safety margin for that estimate.
  A quoted price can be measured even when the last unit is gone.
- Purchase rules cap the latest stock by the hold. Two challengers cap that plan again at the
  lower quartile (ascending rank rounded up from one quarter of the sample size) or minimum of
  usable stock values. Grade one means empty. Missing stock with no explicit empty grade stays
  unknown. `planned_scu` and `covered_scu` sum the plan and the smaller of plan and later stock.
  `missing_scu` and `shortfalls` count the missing volume and affected decisions. `unused_scu`
  totals what the hold and later stock would have allowed beyond the plan. Check `zero_plans`
  alongside shortfalls. A rule that carries nothing misses every opportunity to trade.
- On sale, `demand_unconfirmed` counts offers lacking a positive forecast. There is no score for
  sellable units. Neither a destination's inventory nor its forecast establishes actual acceptance.
- The final summary counts input `rows`, `excluded` rows and `revisions` (including backdated rows).
  An excluded report is no evidence for zero supply.

## Voluntary local flight check

Use a fresh private copy of the [empty worksheet](trade-flight.csv). The replay does not read it.
Do not collect names, account IDs, ship serials, server identifiers, screenshots or free text.
Even timing and location together can identify a trip. Keep details local, delete them after
evaluation and share only aggregates large enough to avoid singling out a trip.

1. Before leaving, record a local trial number, plan variant, build, broad region, ship type,
   stop order and **one row per planned trade**. Freeze the original ETA at the kiosk, price per
   SCU, quantity and market information visible then. Preserve an earlier plan when recalculating.
   Use UTC timestamps with dates. Leave unknown fields blank. Write zero only where observed.
2. At each stop record arrival, time at the kiosk and time of the transaction separately. Note the
   shown price, free SCU, available cash and the observed limit before trading. Use ordinary intended
   transactions. Record the chosen quantity, actual fill, subtotal before fees, fees, extra costs,
   remaining units of the commodity and cash after the trade. Use positive amounts in aUEC.
   For a retry increment `attempt` and repeat the step. Count its original plan only once.
3. Set `bound_kind` to `exact` for an explicit market maximum, `at_least` for a successful quantity,
   `below` for a rejected threshold only when the market caused the rejection, or `unknown`.
   Selling 32 SCU proves at least 32. It says nothing about whether 256 would have sold. A voluntary
   smaller order does not establish a shortage. Separate lack of stock or demand from insufficient
   funds, free space, box size, grid, loading mode, terminal failure and price changes in `reason`.
4. Keep skipped, failed and abandoned flights. An unattempted sale after a failed purchase gives
   no evidence of demand. Include waiting, diversion, further fees and recovery time. Record an
   alternative that was never attempted as unobserved.
5. On comparable ships and terminals, check the available loading modes, dock and lift, whole and
   partial boxes, repacking, free grids and actual fees. Compare the same commodity and quantity
   with manual and automatic loading where offered. Record the mix of boxes and any explicit limit.
   A failed transfer alone cannot identify the limiting factor.

### Decision before changing defaults

Preselect the rules, acceptable loss of usable volume, return and coverage, then reserve later
time blocks for evaluation. Compare short round trips with other markets, including less frequently
reported terminals, across builds, hold sizes and time to trade. Report the number of distinct
markets, time blocks and actual flights. Compare matched cases and document missing ones.

For each planned step sum retries. Track full, partial and failed fills, unattempted steps,
shortfalls in SCU and ETA errors. Value remaining cargo at cost and report its tied cash separately.
Calculate realised profit from sales minus cost of units sold and actual fees and expenses once.
Cross-check cash against purchases and sales. Include time spent on failed flights and recovery
when dividing total net earnings by total hours. Report forgone **observed** opportunities alongside
fewer failures. A lower shortfall from planning less can reduce overall earnings.

Keep the current defaults when evidence is sparse, losses are unexplained or improvements do not
hold outside the example markets. Changing a margin, ranking or hard exclusion requires a separate
owner decision. A replay alone cannot establish gameplay success.
