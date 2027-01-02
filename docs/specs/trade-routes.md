> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-22.
> **Owner area:** TRADE · **Related ADRs:** [ADR-0470](../adr/0470-trade-routes-run-on-an-own-engine-over-the-synced-uex-prices.md),
> [ADR-0471](../adr/0471-route-durations-come-from-an-own-travel-time-model-on-p4k-drive-data.md),
> [ADR-0472](../adr/0472-the-route-search-is-pure-java-without-a-native-solver.md),
> [ADR-0473](../adr/0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md),
> [ADR-0474](../adr/0474-convoy-routes-share-one-stop-sequence-with-cash-per-ship.md),
> [ADR-0476](../adr/0476-shared-routes-are-frozen-copies-behind-a-member-only-share-code.md),
> [ADR-0477](../adr/0477-unit-and-mission-routes-are-independent-copies-with-a-binding-mission-plan.md),
> [ADR-0478](../adr/0478-stop-ratings-are-anonymous-per-visit-reports-one-member-one-vote-decayed-by-half-life-organisation-wide.md),
> [ADR-0479](../adr/0479-route-flights-are-server-held-copies-with-per-part-locking-and-one-shared-flight-per-mission-route.md)
> **Status:** Implemented. The tool is off by default (REQ-TRADE-167).
> [#3450](https://github.com/krt-profit/basetool/issues/3450) records the decisions for
> [#2824](https://github.com/krt-profit/basetool/issues/2824).
> [#4313](https://github.com/krt-profit/basetool/issues/4313) tracks activation after release.

# Trade routes

## Context & goal

Members plan trade runs: where to buy which commodity, where to sell it, in which order, with
which ship, and how long the run takes. UEX already answers a single hop; the route tool plans up
to ten stops, several commodities per stop, a convoy of several ships, round trips, forced and
avoided places, a budget with cash flow and a duration from the ship's own quantum drive
(#2824). The single-hop calculator `/materials/profit-calculation` stays beside it.

This file holds the computation: the data a route rests on, the time model, the ship list, the
route request, the system graph, the engine and its route jobs. Editing a route, the planner's
surfaces, saved, shared, unit and mission routes, stop ratings, flights, permissions, audit and
monitoring follow in their own sections of this file; the exchange contract lives in its own spec,
[`trade-routes-exchange.md`](trade-routes-exchange.md).
The terms are in [arc42 §12.10](../arc42/12-glossary.md#1210-trade-routes).

Configurable values below are Spring properties, bound and validated at startup; a value given here
is the default. `traderoute.*` belongs to the module `traderoute`, `travel.*` to the module `travel`,
which holds the distances, paths and drive times that routes share with measuring on the starmap
([ADR-0481](../adr/0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md),
[`starmap.md`](starmap.md)).

## Requirements

### Data basis

#### REQ-TRADE-001 — The route tool computes on the synced UEX prices with its own engine

Routes are computed by the Basetool's own engine on the locally synced UEX commodity prices
(`material_price`) and terminals ([ADR-0470](../adr/0470-trade-routes-run-on-an-own-engine-over-the-synced-uex-prices.md)).

- UEX `/commodities_routes` is neither synced nor used.
- A route request, an edit step or a recomputation never calls UEX; it reads local data only.
- Every UEX endpoint the route tool needs is called without a token.

**Acceptance**

- [x] No code path of the `traderoute` module reaches the UEX client; an ArchUnit rule holds it.

**Enforced by:** `TradeRouteArchitectureTest`

#### REQ-TRADE-002 — Commodity prices sync hourly

Commodity prices have a sync job of their own, hourly by default (`traderoute.prices.interval`):
one `/game_versions` call for the live game version (REQ-TRADE-199) and one `/commodities_prices_all` call
that replaces the price step of the daily UEX sweep. Without the live version the run stores the prices all the
same and stays complete; the failed call counts in `basetool_external_fetch_errors_total`. Every other
UEX dataset keeps its daily schedule. A failed run keeps the last stored prices. The first run starts
`traderoute.prices.initial-delay` (1 minute) after the boot and waits for the sweep the boot starts;
the interval is at least 5 minutes, so the job cannot flood UEX.

A complete price list clears the stored prices it no longer holds; an empty, cut-off or partly stored
one clears none and leaves the run `PARTIAL`. A row of a terminal the catalogue lacks matches no
stored price: it is counted as skipped, and the run stays complete. The UEX sync report names each
such terminal (`UNKNOWN_TERMINAL`) and holds those of the last run only, so the hourly job does not
push the daily sweeps out of its retention.

**Acceptance**

- [x] The price job runs on its own interval and the daily sweep no longer writes prices.
- [x] A failed price run leaves the stored prices and the data version unchanged.
- [x] A run whose version call fails stores the prices and is complete.
- [x] A row of an unknown terminal is skipped and named, vanished prices are still cleared and the run
      succeeds; an empty or cut-off list clears nothing.

**Enforced by:** `UexCommodityPriceSchedulerTest`, `UexCommodityPriceSyncServiceTest`,
`UexCommodityPriceRunIntegrationTest`, `UexClientTest`, `SyncReportServiceTest`, `UexSchedulerTest` · **Code:** `UexCommodityPriceScheduler`, `UexCommodityPriceSyncService`,
`CommodityPriceProperties`

#### REQ-TRADE-003 — A price row stores UEX's inventory grade per side

`material_price` stores UEX's inventory grade 0–7 for the buy side and for the sell side (current
value only), replacing the Boolean that maps `status == 1` to "sells". Grade 0 means the side is not
traded at that terminal. The buy side is the side where the member buys and the terminal sells.

**Acceptance**

- [x] A synced row keeps both grades; a buy-side grade 1 reads as out of stock, not as "sells".

**Enforced by:** `UexCommodityPriceSyncServiceTest`, `UexValuesTest`, `MaterialMatrixQueryDataTest`,
`V650MaterialPriceInventoryGradesMigrationTest` · **Code:** `MaterialPrice`,
`UexCommodityPriceSyncService`, `UexValues`, V650

#### REQ-TRADE-198 — UEX's price range of each row is read about every six hours

`material_price` stores for each side the lowest and highest price UEX holds for the last month, the
game version of the row's last report, and the first report of that version known here. The range is a
hint for the member (REQ-TRADE-199); no price, search or profit is computed from it.

- One run asks `/game_versions` for the live version and `/commodities_prices` for every terminal with
  a price, ten terminals a call and a random one to three seconds between two calls: 15 calls in all.
- The next run falls six hours after the last complete one (`traderoute.price-ranges.interval`), up to
  one hour earlier or later at random (`traderoute.price-ranges.spread`, shorter than half the
  interval). When that moment has passed, after downtime or an incomplete run, it follows after a
  random 5 to 60 minutes. The interval is at least one hour.
- The scheduler places the next firing while a run still goes. A firing therefore runs the job only when a
  run is due and no earlier firing still waits or runs, and checks again that it is due once it holds the
  sync lock. When the last complete run cannot be read, the next firing follows within the hour.
- A failed or empty call leaves the run `PARTIAL`. Discard every row in an incomplete response,
  preserving each terminal's ranges, game versions and version start times. Without the live
  version the run reads no price. In a complete response a side without a range or with a
  contradictory range stores none.
- The attempt records the live version as soon as UEX names it. A price call that fails says nothing
  against it, so the version counts as the live one even while no run reads every terminal. The log names the
  terminals of a call without a row.
- At a terminal that lists a commodity twice, the range of a merged listing yields to that of the
  commodity's own (REQ-DATA-046).
- UEX starts lowest, highest and average anew with the first report of a new game version. A row nobody
  reported since a patch keeps its old version and range, so its range counts only while its version is
  the live one.
- The run changes no price and no data version (REQ-TRADE-008).

**Acceptance**

- [x] A run stores the range of both sides and records the live game version with its attempt.
- [x] The first report of a version stays its start until the row gets another version.
- [x] A failed or empty call keeps the stored ranges and leaves the run incomplete; the live version the run
  got counts all the same.
- [x] The range of a merged listing does not replace that of the commodity's own.
- [x] The terminals are asked ten at a time with a pause between two calls.
- [x] The next run falls five to seven hours after the last complete one, an overdue one within the hour,
  on a scheduler that asks for it while the run still goes.
- [x] A failed read of the last run does not end the job.
- [x] When a batch covers several priced terminals, only matching rows in the answer receive
  a range. *`UexPriceRangeRunIntegrationTest`*

**Enforced by:** `UexPriceRangeRunIntegrationTest`, `UexPriceRangeSyncServiceTest`,
`UexPriceRangeSchedulerTest`, `AttemptJobTest`, `UexClientTest` · **Code:** `UexPriceRangeScheduler`,
`AttemptJob`, `UexPriceRangeSyncService`, `PriceRangeProperties`, `MaterialPrice`, V800

#### REQ-TRADE-199 — A price range spans UEX's month and the prices kept here, never a patch

`trade_price_report` keeps every report of a commodity price the hourly price run saw: the price row, its
report time and both prices, for 30 days. A report without a price is not kept. The reports go with their
price row, and each range run first deletes those older than 30 days, whether UEX answers or not.

`trade_price_member_day` keeps the prices members met on their flights: per price row, side and UTC day only
the lowest and the highest one. It names no member, no flight, no time and no number of prices.

- When the convoy leaves a stop (REQ-TRADE-138) or finishes the flight at its last stop
  (REQ-TRADE-149), each ticked job there whose price differs from the plan contributes to the day's
  range in the same transaction. Abandoning a flight contributes nothing from the current stop.
  Earlier contributions remain in the range.
- It counts when it lies at most 25 % below or above the last known price of the row; any other, and one
  without a last known price, is left out and only counted in
  `basetool_trade_price_member_reports_total{outcome}` (`counted`, `out_of_bounds`), once the step or completion commits.
- The spans go with their price row and 30 days after their day began, with the kept reports.

`TradePriceRanges` answers for some terminals, per commodity and side, between which prices the side moved:

- UEX's range (REQ-TRADE-198) counts while the game version of the row is the live one, which is the one the
  last price or range run named, complete or not. The live version was first seen by the first of the runs
  that name it without another version in between; a version UEX names too early and again later counts
  from the later time.
- A kept report counts when it names a price and is not older than the latest of: 30 days ago, the time the
  last recorded patch went live and the row's first dated report of its game version. If the row has
  another version or lacks that date, also apply the time the live version was first seen.
  A later dated report fills a missing start time without moving an established one.
- So from the first price or range run after UEX names a new version, prices from before the patch no longer
  count, whether an admin has recorded it or not.
- **Known limit:** the old version counts as the live one until UEX names the new one and the next price run
  has asked, about one hour later, and longer while UEX does not answer. In that time a row keeps UEX's old
  range, a new report joins with the kept ones from before the patch to one range, and no row says that it is
  from before the patch. An admin who records the patch change ends this for the kept reports at once.
- A day of members' prices counts when all of it lies after the same time, so the day of a patch does not.
- The range goes from the lowest to the highest price of all three sources. Members' prices widen it and are
  no report, so they never make a price `UNMOVED`.

| State | When | Range |
| --- | --- | --- |
| `MOVED` | lowest and highest differ | both |
| `UNMOVED` | they are equal and at least three kept reports count | both |
| `UNKNOWN` | otherwise: no range, or one price reported too rarely to call it unmoved | none |

- A row is current when its last known version is the live one or when it was reported since the live version
  was first seen; every other row is from **before the patch**. That is the safe side in the one case nobody
  can decide: a row reported between the last run of the old version and the first of the new one whose
  terminal has not been read since. The next read of the terminal or the next report settles it.
- Before the first run that names one no live version is known: the kept reports count alone, and no row is from before
  a patch.
- The ranges are read when asked for. They are not part of the snapshot, so a new range changes no data
  version and starts no search anew.
- Every answer of the web pages and of the exchange with a route that can still be flown tells today's range
  at each trade: a job's routes and candidates, a running flight, and saved, unit, opened and mission routes. One read
  answers for all terminals of an answer. A trade whose price row is gone has none. A route of an ended
  flight, or of a mission that is over, has none either: it shows what was planned then.

**Acceptance**

- [x] The same report is kept once, a later one beside it, and none older than 30 days.
- [x] UEX's range and the kept reports join to one range.
- [x] A price at most 25 % off the last known one can widen the range on departure or completion
  at the last stop. Abandoning the flight skips that stop. Prices from a patch day do not count.
- [x] A day of members' prices keeps one lowest and one highest price per side and goes after 30 days.
- [x] Storing a member's price requires the caller's transaction. The test rolls back its catalogue
  entries before checking that a call without a transaction fails (`StoredMemberTradePricesTest`).
- [x] Reports from before the recorded patch, from before the live version and older than 30 days do not count.
- [x] A version that was named too early and again later counts from the later time.
- [x] A price is called unmoved from the third kept report on.
- [x] A row nobody reported since the patch has no range and says that it is from before it; the first report
  after the patch ends that before the next range run.
- [x] One call that keeps failing after a patch does not hold the old version as the live one.
- [x] A price run names a new live version itself; when its version call fails, the last known one stays.
- [x] A running flight tells how a price moved; the ended flight and the route of a mission that is over do
  not.

**Enforced by:** `StoredTradePriceRangesTest`, `LiveGameVersionTest`, `TradePriceReportsTest`,
`UexCommodityPriceRunIntegrationTest`, `UexPriceRangeSyncServiceTest`, `AnswerPriceRangesTest`,
`PriceRangeAdviceTest`, `FlightsControllerTest`, `StoredMemberTradePricesTest`, `FlightsTest` · **Code:**
`TradePriceRanges`, `StoredTradePriceRanges`, `MemberTradePrices`, `StoredMemberTradePrices`, `FlownPrices`,
`TradePriceReports`, `TradePriceReportRepository`, `LiveGameVersions`, `LiveGameVersionCheck`, `AnswerPriceRanges`, `PriceRangeAdvice`,
V801

#### REQ-TRADE-004 — A price is fresh, stale or expired by its UEX report time

A price's age is UEX's report time of the row (`date_modified`, stored as `uexUpdatedAt`), not the
sync time.

| Band | Age | Effect |
| --- | --- | --- |
| Fresh | up to 7 days (`traderoute.prices.fresh-days`) | used |
| Stale | over 7 up to 15 days (`traderoute.prices.expire-days`) | used and marked at the stop |
| Expired | over 15 days | never enters a route |

**Acceptance**

- [x] A row is classified by `uexUpdatedAt` at both limits; an expired row never reaches the engine.

**Enforced by:** `TradePriceLimitsTest`, `RouteOffersTest`

#### REQ-TRADE-005 — "Probably available" is a fresh row whose grade leaves room

A price row is probably available when it is fresh and its grade leaves room: buy side grade at
least 3, sell side grade from 1 to at most 5 (`traderoute.availability.min-buy-grade`,
`traderoute.availability.max-sell-grade`). Grade 0, a side that is not traded (REQ-TRADE-003), and an
unknown grade never are.

**Acceptance**

- [x] The predicate holds at both grade limits and rejects a stale row, grade 0 and an unknown grade.

**Enforced by:** `PriceRulesTest`, `TradeRoutePropertiesTest`

#### REQ-TRADE-006 — Sold out and no demand come from the data or from the member

A planned purchase is **sold out**, and a planned sale has **no demand**, when:

- the data says so whenever a route is opened or rechecked: buy grade 1, stock below the planned
  quantity, or the price row gone; mirrored on the sell side (grade 7, demand below the plan, row
  gone). Stock or demand below the plan shows "~X SCU left" instead;
- or the member marks the stop so on their own route. The mark is route-local; it is never shared
  with other members or sent to UEX.

Both open the alternatives of the editing section.

**Acceptance**

- [x] Each data case marks the stop; a lower stock shows the remaining quantity instead.
- [x] A member's mark appears only on that member's route.

**Enforced by:** `RouteDeviationsTest`; **(the mark):** `RouteReplanTest`, `RouteJobsTest`, `SavedRouteServiceTest`

#### REQ-TRADE-007 — The data basis is the current stock, without restock

The engine uses current stock and forecast demand only (`scu_buy` and `scu_sell`).
It estimates no maximum stock and no restock rate. P4K offline shop inventories contribute no stock.

The catalogue keeps changes to the public UEX matrix for 30 days for offline comparison
(REQ-DATA-030). These observations enter neither the route calculation nor its price ranges.

**Acceptance**

- [x] No route figure depends on a restock assumption.
- [x] A repeat poll of the same state within 30 days adds no market observation.

**Enforced by:** `StoredTradeCatalogueIntegrationTest`, `RoutePlanTest`, `TradePriceReportsTest`

#### REQ-TRADE-008 — A route shows the age of its prices and offers a recheck

Each planned commodity at a stop shows its price age, stale ones marked as on the material detail
page. The route header shows the time of the last successful price sync. After a price sync an open
route page receives a live-sync hint "new prices – check route"; the route never changes by itself,
the recheck runs on the member's click.

**Acceptance**

- [x] A price sync during an open route shows the hint without changing the route.

A result carries when the last successful price sync of its data finished (`dataAt`). It is read with
the data from the recorded sync runs, so it is never later than the prices, the same on every
replica and unchanged by a restart; a sync that confirms every price moves it. Without a recorded
run the page says "unbekannt". A result that a page restores from an older data version shows the
hint at once.

**Enforced by:** `RouteDataKeeperTest`, `StoredTradeCatalogueIntegrationTest`,
`UexCommodityPriceRunIntegrationTest` (an unknown terminal or commodity keeps the run a successful
one), `RouteFingerprintTest`, `:frontend:testRoutePlannerJs`

### Travel and loading time

The model is recorded in [ADR-0471](../adr/0471-route-durations-come-from-an-own-travel-time-model-on-p4k-drive-data.md).

#### REQ-TRADE-009 — A route's duration is the sum of its stops, legs and crossings

Route duration = Σ stops (unloading + loading + stop overhead, plus the convoy terms of
REQ-TRADE-038) + Σ legs (jump overheads + quantum travel) + Σ jump-tunnel crossings. The duration
is shown with its breakdown. "≈" stands before a route's duration and rate (REQ-TRADE-075) and before
every leg's time (REQ-TRADE-076); an unknown time has none. A round trip's return belongs to the
first stop: it adds its unloading, with the convoy surcharge, and no second overhead, since the
overhead covers arrival and departure together.

**Acceptance**

- [x] The duration equals the sum of its shown parts on a route with a crossing and a convoy.

**Enforced by:** `RoutePlanTest`, `RouteDescriberTest`

#### REQ-TRADE-010 — Distances come from starmap positions, then from UEX orbit distances

- A leg's distance is the straight line between **P4K starmap positions** (`starmap_object`, metres
  in the system frame). A place's position is that of its nearest linked ancestor: terminal → space
  station / city / outpost → moon / planet (REQ-P4K-035).
- **A position taken from the moon, planet or orbit around a place** is not the place's own: the leg
  is marked estimated with a reason of its own. Two ends are the same place only when they share
  the same real place; two places known only by the same body take the fallback below.
- **A terminal and a starmap object of the same place have one position.** An object
  without a position takes that of the placed station, city or outpost around it, then that of the moon,
  planet or orbit: those UEX names for the places linked to it, as far as they agree. The terminals
  linked to it count only where no place says anything. Its orbit is found the same way.
- **Two places on the surface of the same body** are joined by the **arc over its surface**; that arc
  is the leg's distance, for its length and its time. The time is marked estimated, since jumps
  around a body are not modelled. A surface place is an object of the types outpost, landing zone or
  point of interest whose position lies at a body; the arc's radius is the mean distance of its two
  ends from the body's centre. A place lies at the nearest planet or moon of its system whose
  `arrivalRadius` (else `obstructionRadius`) holds its position, whichever body the starmap tree
  names; a place inside a station lies at none.
- **Fallback:** UEX `/orbits_distances`, synced by a daily job of one call per ordered pair of
  systems. It serves a leg whose end has no position: one jump over the orbit-to-orbit distance in
  whole Gm, no obstruction check, marked estimated. Two stops in one orbit (0 Gm) get no quantum
  time, only their overheads, the one of the jump included. `/terminals_distances` is not used.
- **The job** (`UexTravelDataScheduler.syncOrbitDistances`) asks for every ordered pair of the systems
  that are open in the live game, a system with itself included, and stores the answers in
  `orbit_distance` in one transaction. A pair that could not be read, and a run without a single
  distance between known orbits, keep every stored distance and fail the run; a pair answered with
  an empty list keeps its own. A row with an unknown orbit or without a distance is skipped and
  counted.
- With neither source the leg, and the route's duration, are **unknown**; that holds as well for two
  places known only by the same body in an unknown orbit. The review case for an
  unlinked place (REQ-P4K-035) closes the gap.

**Acceptance**

- [x] A leg uses the position chain, else the orbit distance marked estimated, else stays unknown.
- [x] Two outposts on opposite sides of a moon are half its circumference apart, not its diameter,
  and the time is marked estimated.
- [x] Two unplaced outposts of one moon are never 0 m and 0 s apart without a mark.
- [x] A leg between two terminals equals the leg between their starmap objects, placed or not.

**Enforced by:** `LegWithinSystemTest`, `StoredTravelCatalogueIntegrationTest`; the job by
`UexOrbitDistanceSyncServiceTest`, `UexTravelDataSchedulerTest`

#### REQ-TRADE-011 — Quantum travel follows the two-stage model of the effective drive

- In-flight time follows the two-stage model: constant acceleration `stageOneAccelRate` up to
  `engageSpeed`, then an acceleration rising linearly to `stageTwoAccelRate` as the speed reaches
  `driveSpeed`, cruise, and a mirrored deceleration; a jump too short to reach cruise turns at half
  distance (bisection). Accelerations are m/s² and speeds m/s by p4kx's convention.
- The first jump of a leg adds `spoolUpTime` plus the alignment and calibration allowance
  (`travel.time.alignment`, 10 s); each further jump adds `max(cooldownTime, spoolUpTime)` plus the
  allowance.
- The drive values come from the P4K import of the drive's item.

**Acceptance**

- [x] The model reproduces reference times for a short, a medium and a long jump.
- [x] A leg of two jumps adds both overheads.

**Enforced by:** `QuantumTravelModelTest`, `TravelTimesTest`

#### REQ-TRADE-012 — A jump line avoids obstruction spheres over quantum-travel waypoints

- A jump line must not cross a body's obstruction sphere; otherwise the leg goes over quantum-travel
  waypoints (`validQuantumTravelDestination`), each extra jump with its own acceleration,
  deceleration and overhead.
- **With known drives the leg takes the path of the least travel time**, overheads included, so the
  path depends on the drives; in a convoy the time of its slowest ship counts. Of equally fast
  paths the shorter one is taken, of equally long ones the one with fewer jumps. **Without a ship,
  or with one whose drive is unknown,** the path of the least distance is taken, then the one with
  fewer jumps. Between systems REQ-TRADE-029 decides the same way.
- The radii (`obstructionRadius`, `arrivalRadius`, `adoptionRadius` of
  `definitions.starmapObjects.rows[].quantumTravelData`) are metres, compared directly with the
  system-frame distances. A radius counts only when present and finite; an explicit zero is kept;
  a body without a stated obstruction radius is no obstacle and its legs carry no detour.
- An object flagged `ignoreAsRoutingObstacle` never obstructs; one flagged `blockTravel` is never a
  waypoint.
- A surface stop's own body does not obstruct its legs, nor does a sphere that holds an end of the
  leg; ascent and descent belong to the stop overhead. Orbital (spline) jumps are not modelled.
- A waypoint is a visible object with a position outside every obstruction sphere. A leg no waypoint
  leads past the bodies in its way is unknown.

**Acceptance**

- [x] A leg through a planet takes a waypoint; a leg past a body without a radius goes straight.
- [x] From Security Post Awala to the comm array `Stanton2_comm001` (4.10.0) a Beacon drive takes
  the one waypoint of 173.4 Mm and 47.7 s, not the two of 171.0 Mm and 72.3 s; without a ship the
  leg is the one of 171.0 Mm.

**Enforced by:** `FastestWayTest`, `JumpCostTest`, `DetourTest`, `SphereTest`,
`StoredTravelCatalogueIntegrationTest`

#### REQ-TRADE-013 — A jump-tunnel crossing costs one global constant

A crossing costs `travel.time.crossing` (5 min: approach, tuning, tunnel, exit). There is no
per-connection value; queues at a jump point are not modelled. A crossing adds no distance and is no
quantum jump: the first jump after it counts as a further one when the leg has jumped before.

**Enforced by:** `TravelTimesTest`, `TravelPropertiesTest`, `CrossSystemLegTest`

#### REQ-TRADE-014 — A stop costs an overhead per stop kind, which a member may override

The stop overhead covers ship retrieval, take-off, ATC, atmosphere and landing, arrival and
departure together, loading excluded. Its default is set per stop kind
(`traderoute.time.stop-overhead.*`: space station 4 min, outpost 5 min, city 10 min, other 5 min).
A member may override each kind for their own routes (REQ-TRADE-027). Two terminals of one place in
a row cost their loading only, no second overhead.

**Acceptance**

- [x] A member's override replaces the default in their own routes only.
- [x] A second terminal of the same place adds no overhead.

**Enforced by:** `StopOverheadsTest`, `MemberStopOverheadsServiceTest`, `RoutePlanTest`

#### REQ-TRADE-015 — Loading time follows the loading mode; the auto-load fee is shown, not deducted

- **Auto-load:** per loading job, the base time plus the seconds per box from the game's cargo
  loading record (`cargoLoadingGlobals` of the P4K import; 120 s base, 2 s for a 1 SCU box up to
  18 s for a 32 SCU box in 4.10.0), the same for unloading. Unloading and loading at one stop are two
  jobs and add up.
- **Box mix:** a `max_container_size` of 0 or less states nothing and counts as unknown. The
  largest box size that both the terminal (`max_container_size`) and the ship
  allow, filled largest first, each commodity in boxes of its own. An unknown terminal size falls
  back to the ship's largest box; a ship without a box-size list takes the terminal's maximum, marked
  estimated; without either the largest box of the game counts, marked estimated too.
- **Freight elevator:** `traderoute.time.elevator-per-box` (20 s) with the same box mix.
- **Loading dock:** `traderoute.time.dock-per-transfer` (5 min) per transfer.
- The time of a stop uses the fastest allowed loading mode its terminal offers (REQ-TRADE-023). A
  forced terminal that offers none of the allowed modes uses its own; one without a known mode trades
  nothing.
- **Auto-load fee:** shown at each auto-load job from `shopCommodityGlobals` (base price plus the
  price per box size). It is not deducted from the profit and plays no part in the optimisation.
- **Loading advice** ([ADR-0526](../adr/0526-check-packing-after-route-selection.md)).
  After ranking, the planner checks each ship's share of each lot against the sizes reported for
  the commodity at both ends, both terminal limits, the ship and the known freight grids
  (REQ-TRADE-018). Check whole boxes of any combination. Do not silently add a 1 SCU box or
  assume the crew can repack. Cargo already aboard has no known original packaging.
  At affected stops, distinguish missing data, incompatible sizes, a quantity needing a partial
  box, a box mix that may change the handling time and insufficient grid space. Sum the
  whole-box quantities of separate lots per ship and commodity at a stop. Only auto-load and
  freight elevator times depend on the box mix. When the selected
  loading or unloading mode is the dock and the ship's `is_loading_dock` is false or unknown,
  advise checking dock service and the time. This flag alone never forbids a mode.
  These checks leave route availability, ranking, fees and estimated times intact. Advice belongs
  to the in-app plan. The Exchange contract stays unchanged.

**Acceptance**

- [x] An auto-load job's time matches the record for a mixed box set.
- [x] The fee is shown and the route's profit does not change by it.
- [x] A 48 SCU lot fits two 24 SCU boxes even when 32 SCU boxes are also available. A 462 SCU
  lot restricted to 8 and 16 SCU warns about the 6 SCU remainder. Two ships must each be able
  to carry their own share.
- [x] Two 6 SCU sales in 4 SCU boxes yield 4 whole SCU per sale and a combined 8 of 12 SCU at
  purchase. Different box mixes at two docks alone never trigger a loading time warning.

**Enforced by:** `LoadingTimesTest`, `BoxSizesTest`, `BoxRateTest`, `CatalogueLoadingRulesTest`,
`StoredTradeCatalogueIntegrationTest`, `RoutePlanTest`, `RouteLoadingChecksTest`, `:frontend:testRouteResultJs`

#### REQ-TRADE-016 — A gap is estimated and marked; a missing distance stays unknown

- One marker, **estimated**, on the route and on the affected leg or stop, with its reason: UEX
  orbit distance, the position of the body around a place, the arc over a surface (REQ-TRADE-010),
  substitute drive, default loading values, missing box-size list, a factory part
  standing in for a stale loadout entry (names the slot), no drive in the loadout, a cargo grid
  without a readable capacity. A ship's reason marks the whole route and stands with the ship.
  A page shows a reason it has no words for as "anderer Grund", never as its code.
- A drive missing one of the model fields, or failing the plausibility check (`engageSpeed ≥
  driveSpeed`, an acceleration of 0), is replaced by the **median of the complete drives of the same
  size**, each value by its own median. Only a drive a new reference may take counts for it.
- Loading values not imported fall back to configured defaults with the 4.10.0 values
  (`traderoute.time.auto-load.*`). The loading and unloading times are taken together or not at all,
  the fee on its own. Only an auto-load job is then estimated; a missing box-size list makes a job
  at an elevator or by auto-load an estimate, not one at a loading dock.
- A route with an unknown leg has an unknown duration: the time objectives skip it, maximum profit
  without a time limit shows it with "time unknown". Estimated routes compete normally.
- A route shows the game version of its drive data: the patch version of the latest applied import of
  the game files (REQ-P4K-005), kept with the drive in every stored and copied route. Another
  version alone makes no drive another one. A reader who may not see a drive (REQ-TRADE-104) sees no
  version for it.
- On the page an estimated drive marks the ship and, with its reason, every leg with a time. The "≈"
  before a leg's time needs no reason. A cargo grid without a
  readable capacity and a factory part that may change the hold mark the ship's hold, and a warning
  names the ships whose hold nobody can read. The part is named by its ship, the kind of its slot and
  the reason: the part is retired, it no longer fits, or the drive slot is empty. Two slots of a kind
  with the same reason are named once with their number. The form marks the same; the stored plan of
  a mission route marks an estimated drive and hold.
- Whoever may not see a loadout learns that a drive is estimated and only the reason "factory drive
  assumed" (REQ-TRADE-104).

**Acceptance**

- [x] Each gap reason sets the marker; an implausible drive is replaced by the size median.
- [x] A stand-in for the drive or the hold of one ship marks the route. *`RouteDescriberTest`,
  `RouteFingerprintTest`.*
- [x] A route names the game version of its drive data, and a new version with the same values
  changes no fleet.

**Enforced by (the marker):** `RouteDescriberTest`, `:frontend:testRouteResultJs`,
`:frontend:testMissionRoutesPageJs`; **(the median):** `DriveTableTest`,
`QuantumDriveFactsIntegrationTest`; **(the loading):** `LoadingTimesTest`,
`CatalogueLoadingRulesTest`; **(the ways):** `LegWithinSystemTest`; **(the loadout):**
`EffectiveShipDrivesTest`, `RouteShipResolverTest`, `ShipChoicesTest`; **(the version):**
`EffectiveShipDrivesTest`, `FleetBoardsTest`, `:frontend:testRouteResultJs`

### Ships

#### REQ-TRADE-017 — A route request carries a list of one to ten ships

- A request carries a **ship list** of 1 to 10 ships. An entry is a catalogue ship type with a count
  ("3× Caterpillar") or one of the member's own hangar ships; each ship has its own effective drive
  (REQ-TRADE-019), reserved SCU and optional starting capital. A count of k means k identical ships,
  each with the entry's starting capital. Two or more ships make a convoy (REQ-TRADE-038).
- Other members' hangar ships enter only through a mission route's route fleet.
- A hangar ship counts as its type with a **loadout** (REQ-LOADOUT-044). The active loadout is preset,
  the default loadout when none is active; per ship the member can pick another stored loadout or
  the default one. A chosen loadout that exists no more is replaced by the active one, and the answer
  says so; another member's loadout answers exactly the same. A loadout of another ship of the
  member is refused. A request names a hangar ship at most once. Its location neither sets nor
  presets the start. A catalogue ship type never has a loadout.
- **A hangar ship is offered by its effective cargo capacity,** not by its type's: with cargo modules
  a ship is offered whose type has no cargo space, and one whose loadout leaves 0 SCU is greyed out
  with the reason.
- **Offered types:** spaceships (`vehicle_kind = SPACESHIP`) with a cargo capacity above 0
  (REQ-TRADE-018) and a quantum drive. Quantum-capable means the type's default port tree has a
  `QuantumDrive` port; a type without a port tree falls back to UEX `is_quantum_capable`.
- Read-only visits reuse the public set of capable types, selected ports and drive facts for the
  committed catalogue revision ([ADR-0528](../adr/0528-version-public-drive-data.md)). The shared
  data excludes prices, personal ships, loadouts, preferences and permissions. A change to a type,
  port or drive is visible on the next visit, including an import or a correction within a patch.
- A catalogue type must also be one the pickers offer (REQ-P4K-080); a hangar ship stays usable
  after its type left them. Another member's hangar ship answers like an unknown one.
- An entry with a type may carry **explicit values**: the whole hold, the box sizes and the drive.
  They count instead of the catalogue's, also after the type left the pickers; a drive the member
  chooses wins over theirs. A copy of a route holds its ships this way (REQ-TRADE-087). Values from a
  request are only bounded (hold at most 200,000 SCU, finite flight times), since they change nothing
  but the caller's own computation.

**Acceptance**

- [x] A list of 11 ships, another member's hangar ship or a type without a quantum drive is refused.
- [x] A Retaliator with cargo modules is offered; a hangar ship with 0 SCU is refused with the reason.
- [x] A loadout of another ship of the member is refused; another member's answers like one that does
  not exist.
- [x] A type with explicit values counts with them; values outside the bounds, or on a hangar ship,
  are refused.
- [x] A chosen loadout that is gone is marked on the form, which shows the hold and the drive of the
  active one, and named on the result with what counts instead.

The choices name the hold and how well the drive is known for the active, the default and every
stored loadout of a hangar ship; the form shows and judges the ship by the loadout picked.

The planner asks for `GET /api/v1/trade-routes/choices/ships?summary=true`. The unqualified read
still returns all outfits. The summary includes the active and factory outfits. For a ship with
stored variants it leaves `loadouts` empty and sets `loadoutSummary.hasRoom` from all choices.
When both the active and factory outfits lack room, the check reads only the stored variants'
cargo until it finds a usable hold, including a cargo module on an otherwise empty ship.

Selecting a ship with deferred choices or restoring it in a draft starts
`GET /api/v1/trade-routes/choices/ships/{shipId}`. This reads one complete ship from the current
member's visible hangar under the same role and feature gates. An absent, hidden, foreign or
ineligible ship answers 404. Removing the ship discards its detail and any late response. A
failed read offers retry for that ship. Until details arrive, a stored choice keeps its id and
the form neither marks it missing nor substitutes the active drive or its objective restrictions.
Active and factory choices stay usable throughout.

Opening a saved route or a past flight holds back the previous draft's ship reads. They run
only if opening fails. A late detail refreshes the ship's name and preserves focused input.
When the drive forces a different objective or removes a limit, the planner keeps the corrected
draft and flags a difference from the result's request (REQ-TRADE-062).

`RouteChoicesControllerTest` checks membership, ownership, visibility and the feature switch
on the detail read.

**Enforced by:** `RouteRequestValidationTest`, `RouteShipResolverTest`,
`StoredQuantumDriveCatalogueTest`, `QuantumDriveReuseIntegrationTest`, `ShipChoicesTest`, `:frontend:testRouteFormJs`,
`:frontend:testRouteResultJs`

#### REQ-TRADE-018 — Cargo capacity is the P4K freight, minus the reserve

- The capacity of a type is the P4K's confirmed freight (`freight_scu`), workbench and mining storage
  left out. Without one it is the normal cargo capacity of REQ-P4K-031, unknown for a type of which
  only the installed total is known, and a type UEX flags `is_mining` and not `is_cargo` is not
  offered, since UEX lists its ore capacity as `scu`.
- A ship of unknown capacity is refused as unknown, never as a ship without cargo space.
- The route plans with the capacity minus the ship's **reserved SCU** (0 by default, at most the
  capacity).
- For a hangar ship, a loadout that changes a part with a cargo grid replaces the type's value by the
  **effective cargo capacity** (REQ-LOADOUT-044); its container sizes replace the type's as well. When
  a grid has no readable capacity, the type's value counts, marked estimated. Grids known to take no
  container of 1 SCU or more are no cargo space.
- A hangar ship whose capacity nothing states, neither its type nor its loadout, is refused as
  unknown, not as a ship without cargo space.
- Box sizes shape the loading time and the advice in REQ-TRADE-015. They exclude nothing.
  A type's known P4K grid sizes supplement `ship_type.container_sizes` for the check. A changed
  hold uses its effective sizes instead. A fallback hold supplies no evidence for a size
  conflict. Where the complete individual freight grids are known,
  compare cargo aboard on each leg with an upper bound on the space those grids offer for these
  box sizes. The absence of a conflict does not guarantee a physical fit.
- A current mission plan uses anonymous grids from visible loadouts. Frozen ship values,
  including the values used to edit a flight, carry no individual grid layout. Flag the
  missing information when checking the cargo. A summary of the flight needs no grid lookup.
- The terminal and the member's selection determine the loading modes. The ship's dock flag is
  advisory only. The ship does not determine the landing-pad size.

**Acceptance**

- [x] A confirmed freight wins; without one the type falls back with the mining exclusion, and an
  installed total is never the capacity.
- [x] A ship of unknown capacity and a ship without cargo space are refused with a reason of their own.
- [x] The reserve lowers the planned capacity and cannot exceed it. A ship whose whole hold is
  reserved trades nothing.
- [x] A loadout that changes no cargo grid leaves the type's value, its fallback included.

#### REQ-TRADE-019 — The effective drive is the request's, else the loadout's, else the default

- **Precedence:** the drive chosen in the request > the drive of the hangar ship's loadout > the
  type's default drive (the default item of its `QuantumDrive` port).
- **A drive is** a catalogue item whose type in the game files is `QuantumDrive`. Type, subtype and
  size come from the Wiki only where the game files state none.
- **A crafted drive** in a loadout changes the model's top speed, computed by p4kx's formula; when a
  size median stands in for it, it no longer counts as crafted. A drive whose fit is unverified counts
  like a fitting one.
- **A withdrawn drive** (REQ-P4K-080) named in the request is refused like a withdrawn ship type. One
  fitted in a stored loadout is a stale entry (REQ-LOADOUT-016): the factory drive counts, and the
  answer names it as such.
- **A stale drive entry or an empty drive slot** counts as the factory drive, marked estimated with
  its own reason (REQ-TRADE-016).
- **Choice:** only fitting drives, by p4kx's advisory fit rule: type and subtype match ignoring
  case, an empty or `UNDEFINED` item subtype fits any subtype, the size lies within the port's
  minimum and maximum (item size 0 is not held against it, a maximum of 0 means none); tags are not
  checked. The type's default drive always fits.
- A known port whose default item is missing or lacks a model field takes the size median of
  REQ-TRADE-016, marked estimated; without a default item the size is the port's largest. Of several
  drive ports the one with a default item counts. A type without a port tree has an unknown duration
  until the
  member picks a drive; the picker then offers every size without a fit check, with a note.

**Acceptance**

- [x] The precedence holds; a non-fitting drive is refused; a missing default takes the median.
- [x] A withdrawn drive is refused in the request.
- [x] A drive that only the game files describe counts in a stored loadout
  (`QuantumDriveFactsIntegrationTest`, `ShipOutfitServiceTest`).
- [x] A stale entry and an empty slot each use the factory drive and name their reason.

**Enforced by:** `EffectiveShipDrivesTest`, `DrivePortFitTest`, `RouteShipResolverTest`,
`StoredQuantumDriveCatalogueTest`

### Route request

#### REQ-TRADE-020 — A route has up to n stops, optionally a round trip, start and end

- A request asks for **up to n stops**, n from 2 to the search limit (REQ-TRADE-033). The engine
  may return fewer stops when that serves the objective better.
- **Round trip** is a switch: the route ends at its first stop and sells there; the return does not
  count towards n. A→B is "up to 2", A→B→A is "up to 2, round trip".
- A **stop** is one commodity terminal. Prices, stock, loading modes, maximum box size and
  refuelling belong to the terminal; location kind, armistice and monitoring to its place.
- An optional **start terminal** and **end terminal** are the forced first and last stop and count
  towards n. There are no empty legs. Round trip and an end terminal exclude each other; a round trip
  with a start terminal returns to it. Without a round trip the end is another terminal than the
  start.

**Acceptance**

- [x] n outside 2…search limit, and a round trip with an end terminal, fail validation.

**Enforced by:** `RouteRequestValidationTest`, `RouteRequestResolverTest`

#### REQ-TRADE-021 — The objective is maximum profit, profit per hour or fastest

- **Maximum profit**, with an optional time limit.
- **Profit per hour** (the default).
- **Fastest**, with a mandatory minimum profit.
- Only maximum profit takes a time limit, only fastest a minimum profit; a request that gives one to
  another objective fails validation.
- A route with an unknown duration is skipped under profit per hour, fastest and maximum profit
  with a time limit. While a ship of the list has no known drive, the time objectives and the time
  limit are disabled, and a request that names no objective means maximum profit.
- Profit and duration are those of the whole list: the convoy total and the convoy duration.

**Acceptance**

- [x] "Fastest" without a minimum profit fails validation; unknown durations are skipped as stated.

**Enforced by:** `RouteRequestValidationTest`, `RouteRequestResolverTest`, `RouteSearchTest`,
`TwoStopSearchTest`

#### REQ-TRADE-022 — Each ship pays from its own cash at hand

A ship's optional starting capital in aUEC (empty: unlimited) funds its purchases. Every purchase
is paid from that ship's cash at hand at the stop: its capital minus its purchases plus its sales so
far, both at the cautious prices (REQ-TRADE-200). One ship's money never funds another ship's purchase.
No member balance presets the field.

**Acceptance**

- [x] A route whose later purchase needs an earlier sale is planned only when the sale comes first.

**Enforced by:** `CargoPlannerTest`

#### REQ-TRADE-023 — Place filters limit where stops lie

- **Systems** (multi-select, empty: all) limit where stops lie, not which systems a leg crosses.
- **Location kinds:** space station, city, outpost, other; all by default. The kind is derived from
  the terminal's place, which is its own starmap link, else that of its nearest linked UEX parent
  (REQ-P4K-043). A place at or under a space station (jump-point stations included), a city or an
  outpost takes the kind of the nearest one up the starmap tree; any other place (a planet, moon,
  orbit or point of interest) is "other", even when UEX names an outpost for the terminal. Only
  where the starmap link is missing altogether, on the terminal and on every UEX parent, do UEX's
  `space_station_name`, `city_name` and `outpost_name` decide in that order.
- **Allowed loading modes:** auto-load, loading dock, freight elevator; all by default. A stop needs
  one allowed mode its terminal offers; a terminal without a known mode is no stop.
- **Refuelling:** "only stops with refuelling", off by default. A stop has refuelling when
  `terminal.is_refuel` or the place's `has_refuel` says yes; unknown on both counts as no. The
  symbol follows the same rule.
- **Armistice:** "only armistice stops", off by default. **Monitoring:** any / monitored only /
  unmonitored only, any by default. Both read the place's UEX `is_armistice` and `is_monitored`. A
  place whose value is unknown, as that of a planet or moon always is, is neither an armistice stop,
  nor monitored, nor unmonitored.
- Every stop shows its refuelling, armistice and monitoring symbols whatever the filters.

**Acceptance**

- [x] Each filter removes exactly the terminals it names; the kind derivation covers every branch.

**Enforced by:** `TerminalAdmissionTest`, `TradePlacesTest`, `StoredTradeCatalogueIntegrationTest`

#### REQ-TRADE-024 — Exclusions beat everything; forced terminals beat the place filters

- An **excluded terminal** is never a stop and beats every other setting.
- A **forced terminal** must be a stop, at a position the engine picks. It holds even when it fails
  a place filter, and is marked.
- A place can be added to either list with all its terminals in one step.
- Forced terminals plus start and end terminal are at most n, each terminal counted once; otherwise
  validation fails.
- A forced terminal that is also excluded is only excluded. An excluded start or end terminal fails
  validation, since the route would have no such end.
- An excluded terminal or commodity the catalogue knows but does not offer any more (hidden, no
  longer live, dropped from the pickers) has no effect and is ignored, since the browser keeps the
  lists (REQ-TRADE-027). An id the catalogue does not know is refused, as is any other named
  terminal or commodity that is not offered (REQ-TXCH-021).

**Acceptance**

- [x] A forced terminal outside the filters is a marked stop; an excluded one never appears.

**Enforced by:** `TerminalAdmissionTest`, `RouteRequestResolverTest`,
`StoredTradeCatalogueIntegrationTest`, `RouteSearchTest`, `RouteMarketTest`

#### REQ-TRADE-025 — Commodity filters: categories, include, exclude, illegal and warning

- **Distinct commodities aboard** (`commodities.maxDistinctCommodities`, REQ-TRADE-201)
  limits how many different commodities each ship may carry at once.
- **Categories:** a multi-select over the P4K resource-group tree (REQ-P4K-025); a group includes
  its subgroups; empty means all. A commodity without a group enters only when no category is chosen.
- **Only these commodities** overrides the categories; **excluded commodities** beat every other
  setting. One that is not offered any more is ignored (REQ-TRADE-024).
- **Illegal** commodities are off by default ("allow illegal commodities"); allowed ones are marked.
  The engine does not assess scan risk.
- **Warning commodities** (`is_volatile_qt`, `is_volatile_time`, `is_explosive`, `is_buggy`) are
  off by default; allowed ones carry their warning symbol with the reason.
- A commodity on the include list holds despite the category, illegal and warning settings and is
  marked.

**Acceptance**

- [x] Each setting removes or admits exactly the commodities it names, in the stated precedence.

**Enforced by:** `CommodityAdmissionTest`, `StoredTradeCatalogueIntegrationTest`

#### REQ-TRADE-026 — Data quality and rating thresholds narrow the offers

- **Probably available** (REQ-TRADE-005) is a switch, off by default. On, only probably available
  rows enter; off, stale rows and tight grades enter too, marked. Expired rows never enter.
- **Rating thresholds**, all off by default: at most danger X (per place), at most bugs Y (per
  terminal), at least availability Z (per commodity at a terminal and side). A threshold excludes
  only where there is an aggregate (REQ-TRADE-125); an aggregate is shown whatever the thresholds.
  Danger and bugs move in half steps, availability in steps of 10 % (REQ-TRADE-128).

**Acceptance**

- [x] A threshold leaves an object with too few ratings in the route.

**Enforced by (the threshold):** `RatingAdmissionTest`, `TerminalRulesTest`, `RouteRequestValidationTest`

#### REQ-TRADE-027 — Stop overheads are stored per member; the form is kept per browser

- A member's stop overheads and convoy surcharges per stop kind (REQ-TRADE-014, REQ-TRADE-038) are
  stored server-side in their own table with their own version counter. The engine uses them for
  web requests, exchange requests and recomputations of that member's routes. A value is a whole
  number of minutes from 0 to 120; a kind without one takes the default.
  `GET`/`PUT /api/v1/trade-routes/stop-overheads` reads and replaces the caller's own.
- The form's last values (ships, drives, reserves, filters, lists, objective) are kept per browser
  (REQ-UI-017).
- A fresh form: profit per hour (maximum profit while a ship has no known drive), up to 3 stops, no
  round trip, no start or end terminal; all
  systems, location kinds and loading modes; refuelling, armistice, illegal commodities, warning
  commodities and probably available off; monitoring any; no budget; reserve 0; planned runs 1; no
  rating thresholds; no avoided connections or systems; safety margin 5 %; at most 3 distinct
  commodities aboard each ship at a time. The ship list is required and
  has no preset.

**Acceptance**

- [x] A stale overhead version answers `409`; the defaults of a fresh form match the list.

### Systems and jump connections

#### REQ-TRADE-028 — The system graph comes from UEX jump points

- The graph is read from UEX `/jump_points` by a daily job of its own (REQ-TRADE-169). Each directed edge is bound to
  the synced orbits by its two gateway orbit ids; an edge with an unknown orbit is skipped and
  counted, one with an unknown star system, with a system its orbit does not lie in or from an orbit to
  itself likewise. The graph holds one edge per ordered pair of orbits. A failed, incomplete or empty
  answer and one without a single usable edge keep the last graph and fail the run; a change is a
  new data version (REQ-TRADE-043).
- The graph is stored in `jump_point_edge` and read through `catalogue.api.SystemGraphSource`. The
  job is `UexTravelDataScheduler.syncJumpPoints`; its first run starts
  `krt.uex.travel-data-initial-delay` (default 10 minutes) after the boot, because it needs the
  orbits of the daily UEX sweep.
- **A gateway lies in the star system of its orbit.** The graph takes the system from there, whatever a
  stored edge says, so one wrong edge never stops the geometry; an edge at an orbit in no known system
  is left out and logged.
- A **jump connection** is the pair of edges between the same two gateways, named by its systems.
- When the P4K catalogue projects jump connections, they lead and UEX fills only the connections
  they lack; a disagreement is logged and counted. Under p4kx format version 1 the projection is
  empty, so UEX is the source.

**Acceptance**

- [x] The graph is replaced only by a successful sync; an edge with an unknown orbit is skipped.
- [x] An edge that puts a gateway into another system than its orbit is refused by the job; one stored
  already gives the gateway of the orbit's system.

**Enforced by:** `UexJumpPointSyncServiceTest`, `StoredSystemGraphIntegrationTest`,
`SystemGraphTest`, `UexTravelDataSchedulerTest`

#### REQ-TRADE-029 — A leg takes the fastest path past the member's avoided connections and systems

- A leg between stops in different systems flies stop → gateway → tunnel → gateway (→ through a
  transit system to its next gateway → tunnel → gateway) → stop. It takes the fastest path for its
  ships over the graph without avoided connections, avoided systems and connections closed by ship
  size. Without a known drive it takes the fewest crossings, then the shortest distance. A leg
  between two stops in one system never leaves it.
- A path with an unknown part (REQ-TRADE-010) is taken for none; when no other one is left, the leg
  is unknown. A leg to a system the open connections do not lead to is **unreachable** and names the
  closures on the ways that take the fewest closed tunnels; when no known connection leads there at
  all, it is unknown.
- An **avoided jump connection** closes its tunnel in both directions and takes both gateways out
  of every route: no terminal of a gateway station is a stop and no gateway is a waypoint. Their
  terminals count as excluded terminals.
- An **avoided system** is neither a stop nor crossed. It beats the systems filter and every other
  place setting.
- When start, end and forced terminals cannot all reach each other, validation fails and names the
  unreachable system (`TRADE_ROUTE_SYSTEM_UNREACHABLE`). Otherwise the engine never places two
  mutually unreachable terminals in a row. A forced terminal at an avoided gateway is dropped like
  any other excluded one; one in an avoided system is unreachable, at a gateway as well.
- The request names an avoided connection by the orbits of its two gateways. A connection or system
  the graph does not hold is passed over.
- Both lists are kept per browser like the rest of the form, under a key of their own that the
  starmap reads too (REQ-MAP-005), and enter the fingerprint (REQ-TRADE-040). The job says how many
  of the named connections and systems no longer exist, so that the form can say that they have no
  effect; its stored request holds only the others.
- No jump connection carries a risk value; risk enters only through the two lists.

**Acceptance**

- [x] An avoided connection reroutes through the third system; an unreachable forced terminal fails
  validation with the system's name.

**Enforced by:** `CrossSystemLegTest`, `TunnelRouteSearchTest`, `RouteReachabilityTest`,
`AvoidingRouteRequestTest`, `RouteRequestValidationTest`

#### REQ-TRADE-030 — A detoured leg tells the pilot which way not to fly

- A leg whose fastest path without the member's avoidances would use an avoided connection or cross
  an avoided system carries a **detour marker**: the instruction ("do not take Nyx – Stanton; fly via
  Pyro"), the gateway sequence and the extra time against the unrestricted path (the extra distance
  without a known drive). A connection closed by ship size gives the same marker with that reason.
- The route shows the number of detoured legs and the total extra time.
- Every cross-system leg shows its gateway sequence.

**Acceptance**

- [x] A detoured leg shows the instruction, the sequence and the extra time.

#### REQ-TRADE-031 — Gateways are positioned by the distance chain; large ships may find a tunnel closed

- **The end of a path at a gateway** is, in order: the placed gateway station players see (a space
  station in the gateway orbit linked to a starmap object); else the placed jump point, if players see
  it; else no object but the known position of one they do not see. A path never carries the id of an
  object hidden on the starmap (REQ-TRADE-189). Without any position UEX `/orbits_distances` steps in
  with the gateway orbit as an end, marked estimated; else the leg is unknown.
- **The jump point of a gateway** is, in order:
  1. the jump point the gateway orbit is linked to (REQ-P4K-035), if it lies in the
     gateway's star system;
  2. the placed `JumpPoint` object of the star system whose English game name reads
     *system – destination Jump Point*. The class name does not count: `JumpPoint_Nyx_Castra` leads to
     Stanton;
  3. the placed `JumpPoint` object at most 200 km from the gateway station.

  Two that fit one step equally well are none, and the tunnel stays open for every ship.
- Measured on the LIVE export of 2026-12-23, UEX links taken by name: of the six gateways of the three
  tunnels no link names a jump point, step 2 finds five, step 3 the sixth (Stanton to Nyx, whose jump
  point still reads *Stanton – Magnus*). Every gateway station lies 39 to 52 km from its jump point and
  at least 632 km from any other.
- When both are known, a jump point's `largestShipSizeCode` is compared with each ship's `pad_type`
  (TINY < XS < S < M < L < XL). A larger ship closes the tunnel, not the gateway stations, for the
  request; in a convoy the largest ship decides. No ship has the pad type `TINY`, so a `TINY` tunnel is
  closed to every ship. A missing value leaves the tunnel open.

**Acceptance**

- [x] Each step of the chain is taken in order; an XL ship at an L gate gets the closure marker, and
  so does every ship at a `TINY` gate.
- [x] A tunnel closes by the size of a jump point no link names, and the path ends at the visible
  station.

**Enforced by:** `CrossSystemLegTest`, `StoredTravelCatalogueIntegrationTest`

### Engine

The search is recorded in [ADR-0472](../adr/0472-the-route-search-is-pure-java-without-a-native-solver.md),
the jobs in [ADR-0473](../adr/0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md).

#### REQ-TRADE-032 — The engine is a framework-free core of the `traderoute` module

The backend has a Modulith module `traderoute` (`api`, `internal`, `web`; rank 10 of the domain
map). The engine core is the package `internal.engine` inside it without Spring, JPA or Redis; an
ArchUnit rule holds it to the JDK, the request vocabulary of `traderoute.api` and itself. The engine is stateless: every input arrives with the
call.

Distances, obstructions, waypoints, the system graph, the effective drive and the drive times
(REQ-TRADE-010…013, REQ-TRADE-019, REQ-TRADE-028, REQ-TRADE-029, REQ-TRADE-031) are computed by the
module `travel` (ADR-0481), which `traderoute` calls and which knows no price, rating or switch.
Stops, loading and cargo stay in `traderoute`.

**Acceptance**

- [x] The ArchUnit rule fails on a Spring, JPA or Redis import in the core package.
- [x] A leg between two terminals and a measurement between their places give the same path, distance
  and time for the same drive and avoidances.

**Enforced by:** `TradeRouteArchitectureTest`, `ModularityTest`, `DomainMapTest`,
`MeasurementServiceTest`

#### REQ-TRADE-033 — A search plans up to the search limit; a route holds up to the route limit

- Two limits, both 10 (`traderoute.limits.search`, `traderoute.limits.route`): the search limit is
  the most stops a search plans; the route limit the most stops any route holds, through editing,
  stored or flown. Startup fails when the search limit exceeds the route limit. Lowering the search
  limit keeps every stored route valid.
- A round trip's return does not count; a flight's frozen part does.
- **2 stops:** exhaustive over all ordered terminal pairs, exact, for the best route and its
  alternatives alike. A pair is left out only when a bound of its value proves that it cannot be
  among them. With limited cash "exact" means the cargo plan of REQ-TRADE-034; in a convoy with
  limited cash the pairs are compared as REQ-TRADE-038 says.
- **3 up to the search limit:** beam search, then local search (insert, remove, relocate, swap,
  replace a terminal) up to a local optimum; deterministic, no restarts. The beam holds whole stop
  orders and grows them, at any position, by one terminal or by a purchase and its sale together;
  with one named terminal those pairs join it from length 3 on. It scores an order independently of n
  and every length is searched like a request of that length, so the result is monotone in n. An
  order whose flights and overheads alone take longer than the time limit or, under fastest, than the
  worst answer kept is not grown, since a further stop takes time as well.
  A forced terminal, the start and the end are in every order from the beginning.
- **Which searches reach the deadline of 60 s** (REQ-TRADE-041): measured on one thread of a busy
  workstation with 160 terminals and 90 commodities, one ship is done in 30 s at every length and
  objective. Ten ships are done in 40 s under maximum profit and in 2 s under fastest. Ten ships
  under profit per hour are done in 23 s with 6 stops and need 120 s with 8 and 402 s with 10 stops
  when cash is short, 27 s and 146 s when it is not. Such a search ends at the deadline with the
  best route found so far, marked as not complete; a longer one is no promise of the local optimum.
- A stop the member did not name and at which nothing is traded is left out, also when it only turns
  out idle once each ship of a convoy pays for its own cargo.
- A terminal appears at most once per route, except a round trip's return. Different terminals of
  one place may follow each other.

**Acceptance**

- [x] Startup refuses a search limit above the route limit.
- [x] The same request gives the same route on every run.

**Enforced by:** `TradeRoutePropertiesTest`, `RouteSearchTest`, `TwoStopSearchTest`,
`SearchQualityTest`

#### REQ-TRADE-201 — A pilot can limit distinct commodities aboard each ship

Recorded in [ADR-0523](../adr/0523-limit-distinct-commodities-per-ship.md).

- A fresh web plan allows three distinct commodities per ship. Zero means unlimited. The
  internal request accepts non-negative whole numbers through 2,147,483,647. A high limit
  needs no storage proportional to its value.
- Count the distinct commodity IDs carried on each leg by each ship after its sales and
  purchases at the departure stop. A purchase of the same commodity adds no new kind.
  Selling the last unit frees its slot immediately. A lot passing through still counts.
- Apply the limit during the search, to alternatives and edits, and when replanning cargo.
  A convoy may use different commodities on each ship. Keep cargo already aboard a flight.
  An unavailable buyer does not free a slot. If a pilot lowers the limit mid-flight,
  count only future departures when deciding where to sell existing cargo. Minimise
  any unavoidable excess before optimising profit. In keep mode (REQ-TRADE-044 and
  REQ-TRADE-057), planned sales of onboard cargo that still have a buyer stay fixed.
  Only replacement sales can move. A full replan may move every open sale. Neither
  mode may add another kind to a ship already over the limit.
- Keep the choice with the request when saving, sharing and reusing a plan. A stored
  commodity filter without this field means unlimited. The frozen Exchange request keeps
  its unlimited behaviour.

**Acceptance**

- [x] With limit one a ship may switch from ore to gas at a stop that buys all its ore.
- [x] A ship carrying ore past that stop cannot add gas at limit one, but can add more ore.
- [x] A full replan sells ore at the next stop if that is the only way for a ship
  carrying ore and gas to respect a limit of one. Keep mode preserves two valid
  planned sales at the destination and sells ore earlier if its planned buyer is lost.
- [x] Two ships with limit one can carry one different commodity each. Zero allows both
  commodities on either ship.

**Enforced by:** `CargoKindsTest`, `UnderwayRouteTest`, `RouteSearchTest`,
`RouteRequestValidationTest`, `SavedRouteServiceTest`, `TradeRoutesE2eTest`

#### REQ-TRADE-034 — The cargo plan is exact for a fixed stop order

- For a fixed stop order the cargo plan is a min-cost flow with whole SCU, cargo staying aboard
  across any number of stops. When a starting capital binds, it is a small LP solved with ojAlgo,
  rounded down to whole SCU per buy-sell path; what the rounding leaves free is filled again as far
  as hold, cash, stock and demand allow.
- The price is constant per SCU: the cautious one of the offer (REQ-TRADE-200).
- Several commodities per stop follow from the model; the hold is filled as fully as is profitable.
- If the distinct commodity limit binds, optimise over admissible cargo mixes. All purchases of
  the same commodity share a slot on a leg. Only a departure with cargo of that kind uses a slot.
  The constraint applies during optimisation and when filling spare capacity after rounding.
- The cargo plan always maximises profit for its stop order; the objective chooses among stop
  orders. Under aUEC/h and under a time limit a clean-up pass then leaves cargo behind whose loading
  costs more than it is worth: a whole trade, everything loaded or unloaded at a landing, by all
  ships or by one, or the smallest boxes of a trade. When the time limit is missed, a trade is also
  reduced to the number of boxes that still fits, the largest boxes first. The pass takes what helps
  most first and never leaves behind what pays for a later purchase. Under fastest the hold is still
  filled for profit.

**Acceptance**

- [x] Without a binding capital the plan equals the optimum exactly.
- [x] With a binding capital it is never above the LP's optimum, and the gap stays below what the
  rounding costs: per buy-sell path the LP uses, and per ship of a convoy, the profit of one SCU,
  times what that money could still grow by on the rest of the route. Rounding one path down can
  leave a whole SCU of a later one unpaid, so a path the LP fills with whole SCU counts as well.
- [x] A route that misses the time limit with a full hold is offered with the boxes that fit.

**Enforced by:** `CargoPlannerTest`, `LinearProgramTest`

#### REQ-TRADE-035 — Stock caps purchases, reported demand caps sales

- Buy side: `scu_buy` is a hard cap; a row without it does not enter a route.
- Sell side: only a positive demand forecast (`scu_sell`) caps a sale on the market side.
  The terminal's own inventory (`scu_sell_stock`) says nothing about the amount it will take.
  A missing or nonpositive forecast on a tradable side leaves demand unknown. Keep the opportunity
  subject to cargo, cash and member marks, and flag the quantity at risk at the destination.
  A flight shows this warning before the current step, including after a replan. Count only open
  sales from the current or next landing onward for the displayed ships.
  See [ADR-0524](../adr/0524-trade-route-demand-evidence.md).
- Buy grade 1 and sell grade 7 never enter a route, nor does a side of grade 0, which the terminal
  does not trade (REQ-TRADE-003), whatever price UEX still lists for it.

**Acceptance**

- [x] A side of grade 0 is no offer though it has a price.
- [x] A sale without a positive forecast stays marked even if the destination has inventory.

**Enforced by:** `CargoPlannerTest`, `RouteOffersTest`, `RoutePlanTest`

#### REQ-TRADE-036 — A route says how often today's stock covers it, and plans for k runs

- Every route shows **runs covered**: the minimum over its purchases (stock ÷ quantity) and its
  sales with known demand (demand ÷ quantity). Show "unknown" without data. If a sale has no
  forecast, label the count as covering known quantities only.
- An optional request field **planned runs** k (1 by default, at most 100) makes the engine plan with
  stock ÷ k and known demand ÷ k, rounded down. No restock is assumed.

**Acceptance**

- [x] With k = 3 every quantity fits three runs on today's stock.

**Enforced by:** `RoutePlanTest`, `RouteRequestValidationTest`

#### REQ-TRADE-037 — A search returns the best route and up to four alternatives

- Up to 4 alternatives (`traderoute.search.alternatives`). An alternative differs from every
  better-ranked route in its set of stop terminals.
- Keep the best route under the chosen objective. If all returned routes rely on unknown demand
  and alternatives are enabled, look for one distinct alternative with a forecast or a member's
  reported amount for every sale. Search only offers with known quantities, with the same
  request, conditions and remaining job time. Reserve the last slot for this comparison when found.
  It can replace an ordinary alternative with the same set of terminals. Never replace the winner,
  add a duplicate set, extend the deadline or change a single-route optimisation.
- **Ties** on the rounded objective value: the other main measure (shorter duration under profit
  per hour and maximum profit, higher profit under fastest), then fewer stops, then less capital
  spent, then fresher prices, then the terminal ids. Of two routes the one whose **oldest** price is
  younger has the fresher prices. Stale prices carry no other penalty.

**Acceptance**

- [x] No two returned routes share their set of stop terminals; ties resolve reproducibly.
- [x] An alternative with demand forecasts can appear even when the ordinary shortlist has none.

**Enforced by:** `RouteSearchTest`, `RoutePlanTest`, `TwoStopSearchTest`, `RouteComputationTest`

#### REQ-TRADE-038 — A convoy flies one stop sequence, each ship with its own cash

Recorded in [ADR-0474](../adr/0474-convoy-routes-share-one-stop-sequence-with-cash-per-ship.md).

- **One stop sequence** for all ships; every ship flies every leg. A leg lasts as long as the
  slowest ship's leg time.
- **Stop duration** = the stop overhead once + the **convoy surcharge** × the ships beyond the first
  that load or unload there + the longest loading of any one ship. The surcharge is set per stop
  kind (`traderoute.time.convoy-surcharge.*`: space station 1 min, outpost 1 min, city 2 min, other
  1 min), overridable per member like the stop overhead. Terminals of one place in a row are one
  visit: it costs the surcharge once, for the terminal at which the most ships load or unload.
- **Cargo plan:** an LP over ship × commodity × buy stop × sell stop with each ship's capacity minus
  reserve on every leg and each ship's cash flow; stock and demand shared by the convoy; whole SCU
  per ship and path, rounded down. A first pass maximises the convoy total and a second, holding that
  total, brings each ship's profit as close as its budget allows to its share of the effective
  capacity. When every ship can pay for its share of the best cargo of the combined hold, that cargo
  is divided by capacity instead, provided that each ship can carry its share within its
  distinct commodity limit (REQ-TRADE-201). Otherwise plan with the limits of each ship.
  When rounding a fair share costs profit with an active commodity limit, keep the more
  profitable of the two feasible whole-SCU allocations.
- **Search** ([ADR-0506](../adr/0506-rank-short-convoy-routes-by-each-ships-budget.md)). The combined hold
  and summed budgets give a first estimate. Pairs are ranked by what the ships can pay.
  To find a three-stop route the search also extends promising pairs whose pooled plan a ship
  cannot pay at the start. A sale at an earlier stop may fund the purchase. With limited
  cash, all three-stop orders are ranked by ship for every objective.
  For maximum profit with at least one limited budget,
  the search compares orders of up to four stops by what each ship can pay before choosing the
  orders to extend and the candidates for answers. It extends an extra batch of starting pairs.
  On a one-way route with no required terminals it joins promising trades at distinct middle
  stops before either trade can fall out of the selection. This includes purchases the
  convoy cannot afford even once before its first sale.
  With a flight time limit, the search also extends pairs that earn the most per second.
  A short trade may leave time for a second one. A rounded or time-limited pooled plan is
  never a ceiling on what the ships can earn separately. The selection depends on the order
  length, regardless of the requested maximum.
- Other orders use the pooled score for selection. For the fastest route and profit per hour,
  a stop idle in the pooled plan stays eligible only when planning by ship finds a trade there or
  the stop is required. With a minimum profit, a route must meet it with each ship paying its own
  way to qualify.
  Candidates are ranked again by the exact per-ship plans. Only these plans are shown.
- A stop order counts once even when several detours reduce to it. Dropping an idle stop leaves
  the shorter route eligible as an answer.
- The result shows per ship the shopping list per stop, the capital it needs (peak outlay),
  revenue, profit and aUEC/h (its profit ÷ the convoy duration), and the convoy total.
- A ship with an unknown leg time makes that leg unknown; an estimated ship makes the route
  estimated, with the reason per ship.

**Acceptance**

- [x] No ship's purchase is funded by another ship's sale.
- [x] Without budgets or a binding commodity limit the relaxed and exact profits agree.
  With either constraint, an unrestricted pooled optimum is only an upper bound.
  The result uses the feasible cargo of each ship.

**Enforced by:** `ConvoyCargoTest`, `RoutePlanTest`, `StopOverheadsTest`

#### REQ-TRADE-200 — A route is planned with a safety margin and told with both profits

The decision and the measurements behind it are in
[ADR-0504](../adr/0504-trade-routes-count-with-average-prices-and-a-margin-and-show-ranges-as-a-hint.md).

- A request carries a **safety margin** in whole percent, 0 to 25; left out it is 5. Every channel,
  stored route and edit counts with the margin of its request.
- The **expected price** of an offer is UEX's average of its side, or the last reported price while there
  is no average of the live game version (REQ-DATA-030), in hundredths of an aUEC. The **cautious
  price** is dearer by the margin for a purchase and cheaper by it for a sale, rounded to the hundredth of
  an aUEC against the member: a purchase up, a sale down.
- The engine plans with the cautious prices alone: whether a trade earns, the cargo plan, the cash of
  each ship and the capital it needs, the minimum profit, the objective and every ranking. A pair of offers
  that earns nothing at them is no trade.
- An answer tells the expected and the cautious earnings of the same cargo: for the route, each ship and
  each candidate's route, for an alternative commodity and for an onward flight, and at each trade both
  prices. Prices, revenue and profit without a further word are the expected ones; the capital is the cash
  needed at the cautious prices. The form accepts whole aUEC, so the web and Exchange round each
  ship's peak outlay up to the next whole amount and add those amounts for the convoy. The engine
  still computes in hundredths. Figures for the plan before an edit, the current plan and each
  candidate give both profits per ship in the order of the ships on that route. The edit comparison
  shows both when they differ and flags a cautious loss. Each alternative shows both pairs of unit
  prices when they differ.
- **In a flight** the margin counts only for what is still to be traded. A traded job is exact, so with every
  tick the cautious profit comes closer to the expected one (REQ-TRADE-139).
  A replan adds up the peak outlay of each ship over the whole flight. At each stop a ship
  sells before it buys, with actual prices for ticked jobs and cautious prices for the rest.
- The form offers the margin first under "Daten & Bewertungen", keeps it per browser like the filters
  (REQ-TRADE-027), and the summaries name it when it is not 5.
- The lists of saved, shared, unit and mission routes and the data export hold both profits. A route stored
  without the cautious figures was planned at the expected prices, which stand for both.
- What is already paid or received is exact: cargo aboard counts with what it cost, whatever the margin
  (REQ-TRADE-066).
- With a margin of 0 both prices are equal.
- Each trade also keeps the **last reported price** of the moment the route was computed. No plan counts
  with it; it is compared with today's when the route is opened (REQ-TRADE-085).
  Ticking a job at a different price leaves that report and its time unchanged.
- The age of a price stays that of its last report (REQ-TRADE-004), whatever reports the average holds.

**Acceptance**

- [x] An offer counts with the average of its side and without one with the last reported price; a side
  without a positive last reported price is no offer.
- [x] The profit calculator and an offer count with the same price.
- [x] A purchase is rounded up and a sale down.
- [x] With 1,000,000 aUEC and 10,000 aUEC per SCU a margin of 4 % buys 96 SCU, not 100.
- [x] A trade that gains 10 % is planned at 4 % and not at 5 %.
- [x] The margin can make another route the best one.
- [x] Cargo aboard keeps its cost.
- [x] Alternatives and onward flights are ranked by the cautious profit and tell both.
- [x] Web and Exchange requests reject a margin below 0, above 25 or with a fractional part. A whole
  value such as 5.0 is valid. An omitted margin means 5 %. *`RouteProxyControllerTest`,
  `RouteRequestValidationTest`, `ExchangeTradeRouteJobsTest`*
- [x] The form accepts `5.0` and `5,0` as 5 and keeps `1.5` and `1,5` visible for correction.
  A blank margin uses 5. *`TradeRoutesE2eTest`, `:frontend:testRouteFormJs`*
- [x] The form keeps a margin of 0 as 0. On a phone a new search at zero updates the capital and
  hides the duplicate profit for the same cargo. *`TradeRoutesE2eTest`*
- [x] A search with a margin finds the routes of a market whose expected prices are the cautious ones.
- [x] A route tells both earnings, of all ships and of each one.
- [x] Two ships that each need 106.05 aUEC show 107 each and 214 in total. *`TradeRouteCapitalTest`,
  `:frontend:testRouteResultJs`*
- [x] A ticked job takes its margin out of the flight's cautious profit, at the paid price.
- [x] A route stored without the cautious figures tells the expected ones for both, also in its list.

**Enforced by:** `RouteOffersTest`, `OutdatedAverageIntegrationTest`, `RouteOfferTest`,
`RoutePlanTest`, `UnderwayRouteTest`, `RouteEditorTest`, `FlightEditTest`,
`CandidateSearchTest`, `SearchQualityTest`, `RouteRequestValidationTest`, `RouteRequestResolverTest`,
`RouteFingerprintTest`, `RouteDescriberTest`, `FlightsTest`, `TradeRouteTest`, `SavedRouteServiceTest`,
`V802CautiousProfitMigrationTest`, `:frontend:testRouteRequestJs`, `:frontend:testRouteResultJs`,
`:frontend:testRouteChangesJs`, `:frontend:testRouteEditDialogsJs` ·
**Code:** `RouteOffer`, `RouteRequestResolver`, `RoutePlans`,
`ShipResult`, `CautiousEarnings`, `FlownRoute`, V802

### Route jobs

#### REQ-TRADE-039 — Every computation is a route job held in Redis

- A search or an edit step starts a **route job**: `202` with a job id. The job lives in Redis with
  its owner, channel, status, input fingerprint, data version, result and intermediate results; it
  expires 30 minutes after it ends. The worker renews a lease of 15 seconds every second, on a
  thread that does nothing else, so a slow database or a large result ends no healthy job; when a
  backend dies, the lease expires and the job ends as "aborted, start again". A backend that shuts
  down stops every computation first and then stores their ends, up to the first one Redis does not
  take; the leases of the others run out.
- A pause of Redis costs no result: the worker repeats the storing of a start and of an end for as
  long as a lease lives. Only a computation that fails itself ends as aborted at once. Every storing
  renews the lease first and is left out once it has expired, so nothing follows a stored end. When
  several backends end one computation, one end takes effect, and each backend knows whether it was
  its own.
- **Every** computation is a job, a taken alternative included. Before a job starts, only checks
  without a computation refuse a request.
- A member keeps the 40 newest jobs (`traderoute.jobs.kept`), web and exchange together; a further
  one ends the oldest, which then reads as expired.
- The keys carry the backend's version and build time. An update reads nothing an earlier version
  wrote: jobs of before the update read as expired. An entry that cannot be read counts as gone.
- Without Redis no job starts, is read or stopped: `503`, after 2 s at most per command when Redis
  does not answer (`spring.data.redis.timeout`).
- A start stores everything about its job before the computation begins. When Redis interrupts it,
  the answer is `503` and nothing computes or writes for it; what Redis still holds of it ends as
  aborted with its lease.
- A job is read, stopped and saved from only by its member, through the channel that started it
  (the web, or one exchange client).

**Acceptance**

- [x] Another member, or the same member through another channel, gets `404` for the job.
- [x] An expired lease ends the job as aborted.
- [x] A computation that ends while Redis pauses is stored once it answers again.
- [x] A backend that shuts down without Redis asks it once, not once per job.
- [x] Of two ends of a computation the first takes effect, also when its backend repeats it.
- [x] A result that takes longer than the lease to describe ends no job.
- [x] A Redis that accepts connections and never answers gives `503` within the limit.
- [x] A start that Redis interrupts at any step computes and writes nothing, and the next equal
  request computes on its own.
- [x] A job beyond the limit ends the member's oldest one and no other member's.
- [x] An unreadable entry reads as an expired job, and the next equal request computes anew.

**Enforced by:** `RouteJobsTest`, `RouteJobStoreTest`, `RouteJobsOutageTest`,
`RouteJobsControllerTest`, `RedisSharedStoreIntegrationTest`, `SharedStoreConfigTest`,
`SilentRedisTest`, `StoredRouteTest`, `RouteJobTargetTest`

#### REQ-TRADE-040 — Finished jobs are a result cache shared across members

- A request whose fingerprint and data version match a finished job of the last 10 minutes gets its
  result at once; one that matches a running job joins it with a handle of its own. Neither happens
  once a price the result uses, or for a running job any price of its data, has changed its age band
  since: the next request judges it anew (REQ-TRADE-043). A stopped, discarded or aborted job answers
  nobody else, one cut by the deadline does.
- The fingerprint covers every effective input: the ship list with types, effective drive values,
  whether a stand-in makes them an estimate, capacities minus reserves, container sizes and
  starting capitals; the rule for deriving sale quantities (REQ-TRADE-035); filters and lists; avoided
  connections and systems; objective; stop overheads and convoy surcharges; planned runs; the safety margin;
  rating thresholds; the
  edit step's base and changes. An absent danger or bug limit is a value of its own, for no limit of
  the allowed range lets every rating pass. A route holds no member data, so the cache is shared.
- Marks and hints that come from a loadout are added to each member's answer and are not part of the
  shared result.

**Acceptance**

- [x] Two members with identical effective inputs get one computation.
- [x] Changing any listed input changes the fingerprint.
- [x] A cached result shows a second member no mark from the first one's loadout.

**Enforced by:** `RouteFingerprintTest`, `RouteJobsTest`

#### REQ-TRADE-041 — A job reports its progress and ends at completion, deadline or stop

- A live-sync topic per member signals every status change; the page fetches the job state with
  `krtFetch`. While it shows an unfinished job, it also asks by itself 2 s after the last answer, so a
  lost socket or a backend that died leaves no job running on the page: it shows it as aborted. The
  backend that gives a computation up, because its lease expired, signals that as well.
- A search publishes **intermediate results**: the first after the exact 2-stop pass, then each
  improvement, at most one per second; the page replaces the route in place. One that could not be
  stored is published with the next second unless a better one came.
- A job ends at completion, at the **deadline** of 60 s (`traderoute.jobs.deadline`, web and
  exchange alike), or when the member stops it and keeps the best found so far. A route cut by the
  deadline carries a hint. At a stop or deadline the search keeps a better candidate whose
  per-ship plan is ready, without running another cargo calculation once it has an answer.

**Acceptance**

- [x] A search cut by the deadline returns its best route with the hint.
- [x] A stopped search keeps the best route found so far.
- [x] A computation given up for its lease is signalled to the members who wait for it.
- [x] The page finds out by itself, after the deadline, that a job's backend died.

**Enforced by:** `RouteJobsTest`, `RouteJobsOutageTest`, `LocalRunTest`, `:frontend:testRouteJobJs`

#### REQ-TRADE-042 — Jobs run in a search lane and a fast lane, with one search per member and channel

- **Search lane:** full searches and "optimise with pinned stops"; two slots for short jobs and one
  slot for **long jobs** (a search over more than 5 stops; the boundary is one constant). In the long
  slot's queue web jobs go ahead of exchange jobs. At most one exchange job is in the short lane,
  running or waiting; a further one is refused, not queued, unless it replaces the same client's
  search of the same member. A full queue answers `503` with its reason and `Retry-After`: 10 s for
  the short lane and the exchange share, 30 s for the long slot, 2 s for the fast lane.
- **Queues** are per replica: 4 short searches, 2 long ones and 16 edit steps may wait
  (`traderoute.jobs.short-queue`, `.long-queue`, `.fast-queue`). A job takes at most the deadline of
  60 s, so with two short slots and one long slot nobody waits longer than two full runs.
  An edit step takes about 3 s at most (ten ships, nine stops, 160 terminals), so a full fast lane is
  worked off in under half a minute.
- **Fast lane:** re-plan cargo, candidates for a position and alternative commodities at a stop; its
  own executor of 2 threads with a short queue. Fast-lane jobs neither count as a search nor cancel
  one. At most two edit steps of a member wait or run on a replica at a time, web and exchange
  together, so that one member cannot fill the lane; a further one answers `429`
  (`TRADE_ROUTE_EDIT_LIMIT_REACHED`) with `Retry-After` 2 s. An edit step honours a stop and the
  deadline like a search and then answers with what it has.
- **One search job per member and channel:** a new search of a channel replaces its older one. The
  older one leaves before the new one takes its place, so a start that Redis interrupts never leaves
  two searches side by side.
- A budget per member for route jobs of both lanes, web and exchange together, counted across the
  replicas (30 per clock minute, `traderoute.jobs.budget`); beyond it `429` with `Retry-After` up to
  the next minute. Exchange clients have a daily cap of their own
  ([REQ-TXCH-009](trade-routes-exchange.md#req-txch-009--starting-a-route-job-is-a-computation-with-a-daily-cap)).
- Each job runs single-threaded.
- A waiting job says how many jobs run before it in its lane (`ahead`), as of the moment it was read; a
  running one says how many intermediate results it published (`improvements`).

**Acceptance**

- [x] A second web search of the member cancels the first; a fast-lane job does not.
- [x] A waiting web long job starts before an earlier waiting exchange long job.
- [x] A member's third edit step is refused while another member's is taken.

**Enforced by:** `JobLaneTest`, `RouteJobsTest`, `JobBudgetTest`

#### REQ-TRADE-043 — The engine computes on an in-memory snapshot per data version

- Each backend replica keeps the **geometry** of the module `travel` in memory whatever the switch:
  positions, obstructions and waypoints per map object, and the system graph. It is rebuilt after a
  P4K import, the distance or jump-point job or an admin change to a place's link or visibility, on
  the replica that made the change at once and on every other one after `travel.geometry.max-age`
  (15 minutes) at the latest. The replica that made the change hands out no older geometry once it
  announces the change to the open starmaps (REQ-DATA-011). Its version is a digest of the data, so
  equal data has equal versions on every replica, and a rebuild that finds nothing new keeps the geometry.
- While the switch is on, each replica builds a snapshot per **data version**: offers by terminal and
  commodity, terminal attributes, the ends of the legs taken from `travel`, and the rating
  aggregates. It is rebuilt after a price
  sync, a new geometry, the hourly rating aggregation or an admin change to terminals. A computation
  sees one consistent data version, geometry included. A replica that did not make a change follows
  after `traderoute.snapshot.max-age` (15 minutes) at the latest; every
  `traderoute.snapshot.check-interval` (1 minute) a replica brings its snapshot up to date and drops
  it once the switch is off. Equal data has equal versions on every replica, and a rebuild that finds
  nothing new keeps the version and announces none.
- The version is a digest of the rows as stored and of the age and grade limits, never of the time: a
  price that ages changes no version. Age, expiry and availability of a price are judged when a
  request is computed, once for the whole computation.
- The path of a leg depends on the drives and the avoidances, so legs are computed per request from
  the geometry. A leg may be kept only together with its drives, avoidances and ship size.

**Acceptance**

- [x] A job started before a rebuild finishes on its own data version.
- [x] A price that turns stale or expired changes no version, and the next request judges it anew.
- [x] With the switch off the geometry is kept and rebuilt, and no offer is held in memory.
- [x] The geometry is rebuilt after each listed change commits, and a geometry already handed out
      keeps its data and its version.
- [x] A failed rebuild fails no change, and the next caller gets a geometry of the committed data or
      an error, never the outdated one.
- [x] An object without a position is neither an obstruction nor a waypoint.

#### REQ-TRADE-044 — Four stateless building blocks serve every edit

Each block is a route job on **current** data and returns one route with its last full cargo plan.
A block names a **base** (the job id and route index of a readable route job of the same member and
channel, or a flight) and sends only what changes; the job layer resolves the base and feeds the
engine. The web calls are `POST /api/v1/trade-routes/jobs/{replan,optimise,candidates,alternatives}`.

1. **Re-plan cargo** for a given stop order, with a diff against the base's plan naming what can no
   longer be sold as planned. A **keep mode** bounds each buy-sell path by the base's last full plan.
   Without a base it runs from a request and a stop sequence. Fast lane.
2. **Optimise with pinned stops:** stops held at given positions; free positions and forced
   terminals are searched up to the greater of n and the current stop count. An n above today's
   search limit is lowered to it, and the result keeps the lowered n as the number it was searched
   with. Search lane; a route longer than that limit is refused.
3. **Candidates for a position:** the 10 best terminals for a stop inserted at position i,
   optionally for one commodity. Without a base it runs from a request and a start terminal (the
   build start). For the last position it adds the **onward estimate**: the best single hop from the
   candidate with a full hold and the cash at hand after it, and ranks under both keys ("up to here"
   and "with onward flight"). Under fastest it ranks by profit per hour. Fast lane.
4. **Alternative commodities at a stop:** fills the hold and cash a mark freed with new buy-sell
   paths to later planned stops while the rest of the plan stays fixed. Fast lane.

A terminal at which the longer route would trade nothing is no candidate, unless its onward flight
is worth it or it is a missing forced terminal (REQ-TRADE-061). Alternatives a member takes are added
to the plan in full or the step is refused (`TRADE_ROUTE_PATH_NOT_FITTING`): with `409` when the
data holds no offer for it any more, otherwise as the job's result, which then holds that code and no
route.

A block refuses, before it starts a job: an unknown or expired base (`404`); a base that is a list or
has no route at the index, a missing base where cargo is kept, and kept cargo of another number of
ships (`TRADE_ROUTE_BASE_NOT_USABLE`); fewer than two stops, more than the route limit or a terminal
named twice (`TRADE_ROUTE_STOPS_INVALID`); a position off the route; a given mark off the route (the
marks of a stop an edit removes go with it); a build start without a start terminal.

Every block takes the member's sold-out and no-demand marks (closed offers and remaining
quantities) and an optional **fixed prefix**: done stops and loading jobs with actual quantities and
prices, cargo aboard and cash at hand (a flight's frozen part, or the hold mode of building stop by
stop). In a convoy, candidates are first scored with the combined hold, the best 20 re-planned
exactly, the best 10 shown. When such a comparison is stopped or reaches the deadline, the best 3 of
each ranking are still planned exactly, so the answer holds what was found.

**Acceptance**

- [x] A block on an expired base fails with "unknown or expired job"; re-plan cargo then runs
  without one.
- [x] A convoy's comparison stopped at any point answers with exactly planned candidates.
- [x] The fixed prefix is never changed by a block.

**Enforced by:** `EditedCargoTest`, `RouteEditorTest`, `CandidateSearchTest`, `RouteReplanTest`,
`RouteChoicesTest`, `FlightEditTest`, `RouteJobsControllerTest` · **Code:** `RouteEdits`,
`EditPreparation`, `RouteEditComputation`

#### REQ-TRADE-045 — A seeded corpus gates the search quality; a benchmark reports run times

- Seeded synthetic instances shaped like the real data (about 160 terminals, the offer
  distribution), single ships and convoys of 2–3 ships; no UEX data in the repository.
- Up to 4 stops among 10 terminals and 3 stops among 60, with start, end, forced stops, planned runs
  and round trips, trying every order is the reference: the heuristic reaches at least 99 % of the
  optimum on every instance and the optimum on at least 90 %. Convoys short of cash whose best
  route many orders beat with the common purse are among the instances.
- A second reference shares no code with the engine: every order with every cargo in whole 32 SCU
  boxes, for one ship and convoys, every loading mode, limited cash and time limits. The heuristic
  reaches at least 99 % of it, and the profit and duration it states are recomputed from its trades.
  Where time counts, the ships of a convoy are equal there and carry the same (REQ-TRADE-038).
- With a safety margin (REQ-TRADE-200) a search finds exactly the routes of a market whose expected
  prices are the cautious ones.
- **Monotonicity:** for every instance, up to n stops is never worse than up to n − 1, n = 3…10. A
  search publishes its answers after every length, which are those of a request for that length.
- A benchmark task (`:backend:measureRouteSearch`, `-ProuteMarket=<folder>` with the stored UEX
  answers `terminals.json` and `commodities_prices_all.json`, a seeded market of the same size without
  it, `-ProuteMargin=<percent>` for a safety margin) on a locally fetched live snapshot reports n = 2…10 and every building block on a
  10-stop route, with one ship and with a 10-ship convoy, the build start and the onward estimate. It
  reports and does not gate CI.
- The [offline market comparison](../research/trade-route-comparison.md) tests forecasts against
  later reports, separately from search quality. It reads a local export of public observations
  in first-seen order per terminal and commodity. Separate live version and cutover, side, age of
  the last report and time to the planned trade. Use only information available at planning time.
  Keep a correction for subsequent decisions without replacing earlier forecasts or outcomes.
- Compare the expected price (REQ-DATA-030), last price and short median on the same samples.
  Compare the latest available supply with additional lower-quartile and minimum caps on three
  to five distinct reports. Show adverse price errors, missing and covered SCU, skipped plans,
  observed outcomes and gaps in coverage. A destination forecast never proves a sale.
- The [local flight worksheet](../research/trade-flight.csv) is voluntary and separate from the
  comparison. Measure time, costs, partial fills and remaining cargo in the game before proposing
  a change to the planner. Neither task changes ranking, margins, exclusions or the live service.

**Acceptance**

- [x] The quality and monotonicity gates run in `./gradlew check`.
- [x] The exhaustive comparison covers cash-limited convoys whose best route loses the pooled
  ranking or whose two-stop trades fall outside the ordinary beam. Linked-trade examples
  also cover a purchase beyond the whole starting budget and unaffordable hourly finalists.
- [x] Synthetic comparisons isolate late corrections, missing quantities, sparse reports, patch
  boundaries and different horizons. Replaying a market calls no external service.

**Enforced by:** `SearchQualityTest`, `RouteSearchTest`, `SearchCeilingTest`, `MarketComparisonTest`

### Inputs and trading lists

#### REQ-TRADE-046 — The P4K import supplies the route tool's game data

The P4K import reads, beyond what it stores today:

- `quantumTravelData` of every starmap object with its radii and the flags
  `validQuantumTravelDestination`, `ignoreAsRoutingObstacle` and `blockTravel`;
- `cargoLoadingGlobals` (loading times per box size) and `shopCommodityGlobals` (auto-load fees);
- `cargo.freight` of every ship type with its completeness;
- `largestShipSizeCode` of the jump-point configurations.

Each value keeps its provenance (REQ-P4K-085).

**Acceptance**

- [x] An import stores each value; an absent radius stays unknown, an explicit zero stays zero.

#### REQ-TRADE-047 — The trading lists filter and group commodities by their category

The commodity × terminal matrix `/materials/overview` (REQ-UI-014) and the single-hop calculator
filter commodities by P4K resource group, a group including its subgroups, and group their rows by
it. The selection persists per browser with the other filters (REQ-UI-016, REQ-UI-017).

- **The choice.** One select offers the groups that hold a commodity a visible terminal trades, in
  the group itself or in a subgroup, each followed by its subgroups and indented below it. A group
  the P4K sweep removed or hid (REQ-P4K-013) is not offered; its subgroups move up in its place.
- **The filter runs in the backend.** `GET /api/v1/materials/matrix` and
  `GET /api/v1/materials/profit-calculation` take an optional `categoryId`, which stands for the
  group and every subgroup, at any depth; `GET /api/v1/material-categories/trading` lists the
  choice.
- **Grouping.** The matrix groups by its existing switch (REQ-UI-010). The calculator has the same
  switch, on by default: each category's rows stand under one head row, the categories in the order
  of their best row under the chosen sort (REQ-UI-030).

**Acceptance**

- [x] Choosing a group shows only its commodities and its subgroups' commodities, grouped.

**Enforced by:** `MaterialCategoryTreeTest`, `MaterialMatrixQueryDataTest`,
`ProfitCalculationServiceTest`, `:frontend:testTableSort`, `:frontend:testCategoryFilterJs`

### Editing a route

Every edit runs one of the building blocks of REQ-TRADE-044 as a route job. The flight's storage of
its edits, its server-held undo and its conflict rule are in the flights section; the stored update
of a saved, unit or mission route is in the sections of those routes.

#### REQ-TRADE-048 — A route being edited is a working state held in the browser tab

- Every route opens in the planner as a **working state**: a computed result, a built route, or a
  saved, shared, unit or mission route. The working state holds the working request, the stops,
  the cargo plan, the marks, the history and its **source**.
- An edit changes the route of the tab shown ("Beste Route", "Alternative n"); that tab carries the
  marker "bearbeitet".
- The working state lives in the browser tab (`sessionStorage`) with the results and their job ids:
  it survives a reload, not a change of device. The server holds nothing of it until the member
  saves, shares or starts a flight.
- The tab keeps no combined rating (REQ-TRADE-125). After a reload the stops show the ratings of
  today, a violated rating limit only beside the rating that says so, and nothing until they are read.
- A new search, "Route berechnen" or "Neu suchen", discards every edit of every tab after the
  confirmation "Alle Bearbeitungen verwerfen".
- A newer edit of a tab cancels an older edit job of that tab still running.
- From the press on "Suchen" or "Rest optimieren" until the result is there, every edit control and the
  button about newer prices are disabled with the reason in their title; "Suche stoppen" ends it
  first. When the hint about another request hides while it holds the focus, the
  status line gets it.

**Acceptance**

- [x] A reload restores the working state with its history; another browser tab starts without it.
- [x] A reload shows no rating that too few members stand for by now, and the ratings of today otherwise.
- [x] A new search with an edited tab asks first and then discards all edits.
- [x] No request reaches the server for a working state before save, share or flight start.

**Enforced by:** `:frontend:testRouteRequestJs`, `:frontend:testRoutePlannerJs`

#### REQ-TRADE-049 — Every change is an edit step with undo, redo and restore

- Every change is one **edit step**. Each tab keeps its own history with "Rückgängig",
  "Wiederholen" and "Berechnete Route wiederherstellen"; restoring is an edit step of its own.
- Undo brings the earlier result back as it was, without recomputing; newer prices show through the
  hint of REQ-TRADE-008.
- A history holds the last 50 steps of its tab (`traderoute.edit.history-steps`); an older step
  drops out and the status line says so.
- The status line reads "Bearbeitet · Schritt n von m: <step>" with how the step was computed
  ("Fracht neu geplant in … s", "Restplan" or "ohne Neuberechnung") and the note that the working
  state lives in this browser tab until it is saved, shared or flown. A work bar in the route card
  carries the three actions and the tab's step count.

**Acceptance**

- [x] Undo and redo restore each earlier result unchanged and start no job.
- [x] The 51st step drops the oldest one and the status line names it.

**Enforced by:** `:frontend:testRouteHistoryJs`, `:frontend:testRouteEditorJs`

#### REQ-TRADE-050 — An edit step names a readable route job as its base

- An edit call names its **base**, the job id and route index of a still readable route job, and
  sends only what changes: the whole stop sequence with pins, the complete mark list, a replaced
  request or the alternative paths taken (REQ-TRADE-044). The web and the exchange share this
  contract.
- An edit from a result whose job has expired, an undo to an older result included, re-plans the
  cargo without a base from the working request and the stops shown, with no diff and no kept plan.
- Every step's result carries its own last full cargo plan, so the kept plan never depends on an
  older job.
- Saving a result whose job has expired first re-plans the cargo on the stops shown and marks the
  deviations.

**Acceptance**

- [x] An edit on an expired base re-plans without a base and shows neither a diff nor a kept plan.
- [x] A kept plan after several steps is computed from the last step's own full plan.
- [x] Checking, saving or sharing a route whose job has expired plans it anew first.

The request of the shown route counts, not what the form says meanwhile. The other ways for a trade
need the plan itself, so they wait until the route is planned anew.

**Enforced by:** `RouteReplanTest`, `:frontend:testRoutePlannerJs`,
`:frontend:testRouteStoredPageJs`

#### REQ-TRADE-051 — A re-planned step shows its diff to the plan before it

- Above the key figures, the tiles "Gewinn", "Dauer" and "Pro Stunde" show the new value, "vorher"
  and the change in absolute terms and in percent where defined. A fourth tile "Vorsichtig" compares
  the cautious profits when either plan's cautious profit differs from its expected profit
  (REQ-TRADE-200). The step captions the comparison.
- A grouped change list: "Nicht wie geplant verkaufbar", "Weggefallen", "Geändert" (n → m SCU),
  "Neu im Plan", each line as commodity · buy place → sell place; the count of unchanged lines as a
  hint; "Frachtplan unverändert" when nothing changed.
- In the timeline, cargo lines carry "neu" or "geändert" with "vorher n SCU"; a dropped or no longer
  sellable line stays struck through at its stops with its reason.
- When either plan is a convoy, "Anteil je Schiff" shows each ship's expected profit and any
  different cautious profit. With the same ships in the same order, it shows the change per ship.
  When ships change or move, it lists the two plans separately, each in its own order.
  Repeated catalogue types can only be compared by position if the budget, reserve, planned
  hold, container sizes and drive selection and performance also match. A hangar ship keeps
  its identity across loadout changes. If the previous step has dropped out of the history,
  the earlier profits carry ship numbers alone.

**Acceptance**

- [x] Each change kind lands in its group and marks its timeline line; an unchanged plan says so.
- [x] A changed fleet keeps the earlier profits with their own ships, even when only one ship
  remains. Undo and redo compare the shown step with its immediate predecessor.

**Enforced by:** `:frontend:testRouteChangesJs`, `:frontend:testRouteEditorJs`

#### REQ-TRADE-052 — Removing a stop re-plans the cargo on the remaining stops

- Removing a stop re-plans the cargo on the remaining stops in their order, with the diff. Filling
  the gap is a step of its own: insert a stop or "Rest optimieren".
- A route keeps at least two different terminals: A→B→A offers no removal.

**Acceptance**

- [x] The remove control is absent on a route of two different terminals.

**Enforced by:** `:frontend:testRouteStopsJs`

#### REQ-TRADE-053 — Inserting a stop offers ranked candidates and a terminal search in a dialog

- "Stopp einfügen" between two stops and "Stopp anhängen" after the last (never behind a round
  trip's return, and before a fixed end terminal) open a dialog that names the position ("zwischen
  A und B", "nach C", "vor dem Ziel C").
- The dialog lists the 10 best candidates for that position, ranked by the objective of the whole
  route with its cargo re-planned; each with terminal (kind · body · system), Δ Gewinn, Δ Dauer,
  aUEC/h, danger and bugs, and "Einfügen". Below it, "Oder ein Terminal nennen": a terminal search.
- Candidates follow the working request's filters. A named terminal holds even when it fails a
  filter and is marked "verletzt Filter: <filter>" in the search and on its stop tile.
- A terminal already on the route is greyed out in both lists ("schon auf der Route").
- An inserted stop starts pinned and carries "eingefügt"; the cargo is re-planned with the diff.

**Acceptance**

- [x] A named terminal outside a filter is inserted and marked; a terminal on the route cannot be
  chosen.
- [x] An inserted stop starts pinned.

**Enforced by:** `RouteReplanTest`,
`:frontend:testRouteAddStopJs`

#### REQ-TRADE-054 — Appending ranks candidates up to here and with the onward flight

- Wherever a stop is appended (a computed or built route, "Route anpassen", a flight) the dialog
  ranks under two keys, 10 each, and opens on "Mit Weiterflug":
  - **"Bis hier":** the exact value of the route with the candidate as its last stop;
  - **"Mit Weiterflug":** that value plus the onward estimate (REQ-TRADE-044); under profit per hour
    (profit + onward profit) ÷ (duration + onward duration).
- One key only, with a hint saying why: with a round trip or an end terminal (the next leg is
  already in the exact value), and when the append fills the route limit ("Bis hier", no onward
  estimate; in a flight the done stops count). Inserting between two stops keeps the single exact
  ranking.
- **Objective:** maximum profit with a time limit ranks a candidate whose route "bis hier" breaks
  the limit last, marked "über Zeitlimit", and counts the onward hop only when it fits the remaining
  time; the dialog shows "Zeitlimit … · bisher …". Under fastest, candidates rank by profit per
  hour; the dialog shows "Mindestgewinn: x von y aUEC", then "Mindestgewinn erreicht", and marks
  candidates that reach it "erreicht Mindestgewinn".
- In a convoy a hint explains that "Bis hier" is exact per ship. With a distinct commodity limit,
  the displayed onward estimate also respects each ship's hold and cash. With zero, it uses the
  combined hold and cash.
- A head line shows the route now: Gewinn · Dauer · aUEC/h · n Stopps.

**Acceptance**

- [x] The two keys return their own top 10; the dialog opens on "Mit Weiterflug".
- [x] A round trip, an end terminal and the append that fills the route limit show one key with
  its hint.
- [x] Under a time limit a candidate over it ranks last and is marked.

**Enforced by:** `CandidateSearchTest`; the figures and the keys by `RouteChoicesTest`,
`:frontend:testRouteAddStopJs`

#### REQ-TRADE-055 — A candidate line shows its figures first and its reasons on expanding

- A line shows rank, terminal with its marks and place line, the rank value ("≈ mit Weiterflug" or
  "bis hier" with its unit; under a margin "vorsichtig …" first, as the list ranks
  by it, then "erwartet …"; under "Mit Weiterflug" the line "Weiter: ≈ Gewinn → Ort" or "kein
  lohnender Weiterflug"), Δ Gewinn, Δ Dauer, aUEC/h (Gewinn where the rank value is already aUEC/h),
  danger and bugs as means ("?" while too few members reported, REQ-TRADE-125), "Anhängen" and an
  expand toggle.
- Marks: erzwungen, verletzt Filter, über Zeitlimit, erreicht Mindestgewinn, "Preis veraltet · n
  Tage" with the age of the oldest stale price, "Preis abgelaufen", "Verfügbarkeit n % · Ware" below
  75 %. An expired price never enters a route
  (REQ-TRADE-004), so "Preis abgelaufen" stands at a missing forced terminal whose every price is
  expired.
- Expanded:
  - **"Verkauft hier":** each commodity from the hold the plan sells there, with SCU, price,
    revenue, "Nachfrage unbekannt" and availability;
  - **"Kauft hier für weiter ≈ Schätzung"** under "Mit Weiterflug": the onward hop with commodity,
    SCU, target terminal, profit and duration, and one sentence on what the estimate is; with an end
    terminal "Kauft hier für <Ziel>" from the exact plan;
  - **effect on the earlier cargo:** under "halten" the sales that move from the former last stop
    and the purchases added there; under "neu planen" how many loading jobs at earlier stops change.
- From about 820 px of list width one row; narrower the figures wrap under the name; on phones the
  buttons sit under the figures.

**Acceptance**

- [x] The onward hop is marked as an estimate; the reasons match the cargo plan the choice yields.
- [x] An outdated price names its days, an availability below 75 % its commodity, and a forced
  terminal with nothing but expired prices says so.

**Enforced by:** `RouteChoicesTest`, `:frontend:testRouteCandidatesJs`,
`:frontend:testRouteAddStopJs`

#### REQ-TRADE-056 — Appending holds the earlier cargo by default

- The append dialog carries "Bisherige Fracht: Halten | Neu planen", default "Halten", remembered
  per browser tab. It shows once there is something to hold (from the third stop's append on); its
  hint names the stops planned.
  - **Halten:** every loading job up to and including the second-to-last stop stays as it is; the
    engine takes them as a fixed prefix (REQ-TRADE-044). The former last stop and the new stop are
    planned: sales at the former last stop may move to the new stop, purchases there for the new
    leg are added. Before an end terminal every loading job before the former last free stop holds.
  - **Neu planen:** the whole cargo plan is re-planned.
- The candidate ranking follows the switch.
- The work-bar action "Fracht ganz neu planen" re-plans the whole cargo plan of the shown route at
  any time, on every tab, as an edit step with the diff.
- In a flight the frozen part holds by itself; the dialog shows a hint instead of the switch.

**Acceptance**

- [x] Under "Halten" no loading job before the former last stop changes.
- [x] The switch keeps its value across appends in the same browser tab.

**Enforced by:** `EditedCargoTest`, `RouteReplanTest`, `RouteChoicesTest`,
`:frontend:testRouteAddStopJs`

#### REQ-TRADE-057 — Reordering shows the kept plan before the commodities are recomputed

- ↑ and ↓ on a stop tile reorder in two steps:
  1. The **kept plan**: the last full cargo plan in the new order, cut to what still works (keep
     mode of REQ-TRADE-044). A buy-sell path whose sale now lies before its purchase is struck
     through as "nicht wie geplant verkaufbar"; quantities shrink where hold or cash would overflow
     on a leg ("gekürzt · vorher n SCU"). The key figures are the kept plan's. A dashed banner reads
     "Restplan nach dem Umstellen … n nicht wie geplant verkaufbar · m gekürzt" with the action
     "Waren neu berechnen".
  2. "Waren neu berechnen" re-plans the cargo on the new order, with the diff.
- The kept plan always refers to the last full cargo plan, so moving a stop away and back restores
  it. The kept plan is a valid route: it can be saved, shared or flown.
- In flight, too, the flight keeps the last full plan of its cargo: the plan it started with or the
  last one computed anew. Of that plan only what can still be carried comes back: cargo a ship did
  not load at a done stop is not aboard, and sold cargo is gone. Undoing an edit brings the plan
  before it back as well.

**Acceptance**

- [x] Moving a stop and back yields the original plan.
- [x] Moving an open stop of a flight away and back yields the cargo planned before, also with cargo
  aboard.
  *`FlightEditTest`, `FlightEditApplyTest`.*
- [x] A path whose sale precedes its purchase is struck through, never re-planned silently.

**Enforced by:** `RouteReplanTest`, `:frontend:testRouteEditorJs`

#### REQ-TRADE-058 — Pinned stops hold while "Rest optimieren" searches the others

- Every stop tile carries a toggle "Fest / Frei"; a fixed tile has an orange left edge. Inserted
  and appended stops start fixed; every other stop starts free.
- Above the timeline "n von m Stopps fest" and "Rest optimieren", disabled when every stop is fixed.
- "Rest optimieren" runs optimise with pinned stops (REQ-TRADE-044) under the working request, up
  to the greater of n and the current stop count ("bis n Stopps", and "lange Suche" above 5). It
  shows the search's progress, "n s / 60 s" and "Suche stoppen" (a stop keeps the best found). An n of an
  earlier request above today's search limit is lowered to it. The
  result is an edit step; when the free stops are already the best, the step says so.
- Above the search limit it is disabled with the hint that it searches at most the search limit
  while editing and inserting go on up to the route limit.
- Opening a saved route offers the same action.

**Acceptance**

- [x] Fixed stops keep their positions in the result.
- [x] On a route longer than the search limit the action is disabled with its hint.

**Enforced by:** `RouteSearchTest`, `SearchQualityTest`, `RouteChoicesTest`, `:frontend:testRouteEditorJs`,
`:frontend:testRouteSourceJs`

#### REQ-TRADE-059 — Sold-out and no-demand marks take the missing quantity out of the plan

- "Ausverkauft" on a buy line and "Keine Nachfrage" on a sell line open a dialog in two steps:
  1. The remaining quantity ("Noch verfügbar" / "Nur so viel abgenommen", default 0) and
     "Markieren". The mark takes the missing quantity, and what depends on it, out of the plan at
     once; the key figures follow.
  2. The report offer "Melden: nichts da / weniger", prefilled for that commodity and side and sent
     only on the member's click; then the alternatives of REQ-TRADE-060.
- A marked line shows "ausverkauft / keine Nachfrage · noch n SCU" with "Alternativen" and
  "Aufheben". Active marks also appear in the route's warning list.
- Marks belong to the working state or the flight; a saved route never keeps them, and they are
  never shared or sent to UEX (REQ-TRADE-006).
- In a convoy the remaining quantity is the terminal's total for the whole convoy; the per-ship
  plan spreads what is left.

**Acceptance**

- [x] A mark with remaining quantity 0 removes the line and every sale that depended on it.
- [x] No availability report is sent without the click; a saved route carries no mark.

**Enforced by:** `MarkedOffersTest`, `RouteReplanTest`, `SavedRouteServiceTest`,
`:frontend:testRoutePlannerJs`

#### REQ-TRADE-060 — A mark offers alternative commodities or other buyers

- **Buy side:** the alternative commodities at that stop (building block 4): commodities that fit
  the freed hold and cash and sell at a later planned stop, each with SCU, buy price, sell place
  with price and Δ Gewinn, ranked by profit, under the working request's commodity filters, the
  rest of the plan fixed. The member takes one or several with checkboxes while hold and cash allow
  ("Übernehmen (n)"); the hint shows the freed hold. Beside it "Fracht ab hier neu planen"
  re-plans the cargo with the offer closed and may change other stops.
- **Sell side, "Wohin mit der Ware?":** the unsold cargo stays aboard. Listed are the later planned
  stops that buy it with their price ("Dort verkaufen"), and the best terminals buying it that can
  be inserted right after this stop ("Einfügen", candidates restricted to that commodity). A choice
  re-plans the cargo.

**Acceptance**

- [x] Taken alternatives never exceed the freed hold or cash; the rest of the plan stays unchanged.
- [x] A taken alternative that does not fit ends the job with the refusal and without a route.
- [x] Sell-side insert candidates all buy the unsold commodity.

**Enforced by:** `EditedCargoTest`, `CandidateSearchTest`, `RouteChoicesTest`

#### REQ-TRADE-061 — Forced terminals not yet on the route lead every candidate list

- Forced terminals of the working request not yet on the route lead every candidate list in a block
  "Erzwungen · fehlt noch", with their values even when they rank lower, an orange left edge and a
  pin instead of a rank; they keep their rank in the list below too.
- The route carries the warning "n erzwungene Terminals fehlen noch: …" above the key figures until
  they are on it; saving, sharing and flying stay possible.
- Excluded terminals and filters apply as for every candidate list.

**Acceptance**

- [x] A missing forced terminal heads the list and the route warns until it is inserted.

**Enforced by:** `RouteChoicesTest`, `RouteDescriberTest`, `:frontend:testRouteCandidatesJs`,
`:frontend:testRouteResultJs`

#### REQ-TRADE-062 — Changing the request beside a result offers a new search or a cargo re-plan

- Changing the request while a result is shown marks it with the bar "Anfrage geändert" and two
  actions:
  - **"Neu suchen":** the full search; edits are discarded after the confirmation.
  - **"Nur Fracht neu planen":** re-plans the cargo on the stops shown with the changed request, as
    an edit step with undo. The stop sequence never changes: a stop that now fails the request (a
    place filter, an exclusion, the shape of n, round trip, start or end terminal) stays and is
    marked with what it violates; a forced terminal missing from it raises the warning of
    REQ-TRADE-061. A stop in an avoided star system can no longer be reached: the step is refused
    like a search for it (REQ-TRADE-029).
- This is also "compute with my ships" on a unit or shared route and swapping one ship of a convoy.

**Acceptance**

- [x] "Nur Fracht neu planen" keeps the stop sequence and marks every violation.

**Enforced by:** `RouteReplanTest`, `StopViolationsTest`, `TerminalAdmissionTest`

#### REQ-TRADE-063 — Edits beat the working request; a round trip's return follows its first stop

- Removing a forced, start or end terminal drops it from the working request's lists.
- "Rest optimieren" never brings back a terminal the member took off the route, forced or not, even
  as the best stop. The route carries these terminals from step to step (`removedTerminalIds`); one
  leaves them when the member inserts it, when the request names it or when the edit sends the list
  without it. "Neu suchen" starts without them, and a candidate list still offers them.
- Inserting an excluded terminal takes it off the working request's exclusion list; it is marked.
- A round trip's return belongs to the first stop and has no controls of its own. Moving or removing
  the first stop moves the return with it: A→B→C→A with B moved up becomes B→A→C→B.

**Acceptance**

- [x] The worked example of the round trip holds; a removed forced terminal stays out after "Rest
  optimieren".

**Enforced by:** `RouteReplanTest`, `RouteChoicesTest`

#### REQ-TRADE-064 — Edits keep a route within the route limit

- Inserting and appending reach the route limit (REQ-TRADE-033) regardless of the request's n; at
  the limit every "Stopp einfügen" and "Stopp anhängen" is disabled (title "Routengrenze: höchstens
  10 Stopps") and one hint closes the timeline: remove a stop to insert another; in a flight it adds
  that done stops count.
- Removing, reordering, re-planning, both marks, alternative commodities and "Nur Fracht neu planen"
  work at every length and never lengthen a route.
- "Neu suchen" and "Route berechnen" ask first when a tab is edited or the shown route has more
  stops than n, and say how many stops the new search plans at most.

**Acceptance**

- [x] No edit yields a route above the route limit; the controls are disabled at it.
- [x] The confirmation names n when the shown route is longer.

**Enforced by:** `:frontend:testRouteStopsJs`, `:frontend:testRouteAddStopJs`,
`:frontend:testRoutePlannerJs`

#### REQ-TRADE-065 — A convoy edit re-plans every ship's share

Every edit of a convoy route re-plans the per-ship cargo plan with its fairness pass
(REQ-TRADE-038); the diff and the kept plan show each ship.

**Acceptance**

- [x] After an edit every ship's shopping list matches the per-ship plan.

**Enforced by:** `EditedCargoTest`, `RouteReplanTest`

#### REQ-TRADE-066 — In a flight, edits work on the part after the current stop

- The done stops and ticked loading jobs, with their actual quantities and prices, are the
  **frozen part**; no edit changes it. Cargo aboard and cash at hand enter every re-plan as fixed:
  the cargo aboard must be sold at the remaining stops, its purchase is already paid.
- The flight view offers both marks with their alternatives at the current stop. "Route anpassen"
  opens the flight's timeline: done stops greyed and marked "erledigt · eingefroren", the current
  stop "aktueller Stopp" without move or remove, everything after it editable as in the planner,
  with the diff, the warnings and the line "Verdient + noch geplant = <total> aUEC".
- At the last planned stop the flight view offers "Nächsten Stopp anhängen" beside "Route
  abschließen": the append dialog of REQ-TRADE-054 with the frozen part as fixed prefix; sales at
  the current stop not yet ticked may move to the new stop. It is disabled at the route limit, done
  stops counted, with a hint that "Ab hier weiterbauen" follows after finishing.
- The edited route is the flight's route from then on; its source stays untouched unless someone
  updates it explicitly (REQ-TRADE-067).
- Each edit runs on the flight as its base and is applied by the server (REQ-TRADE-145,
  REQ-TRADE-146); its undo is held on the server (REQ-TRADE-147).

**Acceptance**

- [x] No edit in a flight changes a done stop or a ticked loading job.
  *`FlightEditTest`, `FlightsTest`, `flight-adjust.test.mjs`.*
- [x] Every re-plan sells the cargo aboard on the remaining stops and does not pay for it again.
  *`FlightEditTest`, `UnderwayRouteTest`.*

#### REQ-TRADE-067 — An edited route writes back to its source by the member's right

- A source bar names a saved, shared, unit or mission route; a computed or built result keeps
  "Speichern", "Losfliegen", "Teilen" and "Für Einheit".
- The save actions follow the source and the member's right: "update saved route" and "save as new"
  for a saved route; only "save as my saved route" for a received share; "update unit route" for its
  contributor while a member of the unit and for officer reach and Mission Managers of the unit,
  otherwise a new unit route or an own saved route; "update mission route" with
  `canManageMission`, whose crews edit a copy. Each target's rules are in its own section; the
  update itself is REQ-TRADE-106.
- An update stores the whole content: the working request, the stops and the snapshot; it has no
  undo on the server.
- A `409` on an update opens "Inzwischen geändert": the working state is kept, "Neu laden" discards
  the steps, "Als neue speichern" keeps both.

**Acceptance**

- [x] Each source shows exactly the save actions its member's right allows.
- [x] A conflicting update keeps the working state and offers both ways out.

**Enforced by:** `:frontend:testRouteSourceJs`, `:frontend:testMissionRoutesPageJs`

### Building a route stop by stop

Building is no mode of its own: it is an entry into the planner plus the append dialog. A built
route is a working state like any other.

#### REQ-TRADE-068 — "Stopp für Stopp bauen" starts from the request's start terminal

- The request box offers "Stopp für Stopp bauen" beside "Route berechnen". Ship list, filters,
  objective, budget, lists and thresholds come from the form, as for a search.
- Without a start terminal the request box expands, the group "Route" opens and scrolls to the
  start field, whose error says that building needs a start terminal because the route begins
  there. Choosing a start clears it; a shown result stays.
- Building replaces the shown result as a new search does, with the same confirmation when a tab is
  edited.
- The request's n does not limit building; a built route grows to the route limit. n stays in the
  working request for "Neu suchen" and "Rest optimieren".

**Acceptance**

- [x] Building without a start terminal starts no job and shows the field error.

**Enforced by:** `:frontend:testRouteBuildJs`

#### REQ-TRADE-069 — The start screen offers the second stop; the first choice makes the first route

- The planner shows one tab "Eigene Route" ("Start · noch keine Route") with the start terminal,
  pinned and marked "Start", and directly below it the panel "Zweiten Stopp wählen · ab <Terminal>":
  a candidates job without a base (REQ-TRADE-044) under both keys, without the hold switch, each
  with "Als 2. Stopp". "Speichern" and "Losfliegen" are disabled ("Erst mit zwei Stopps").
- Taking a candidate re-plans the cargo without a base on [start, candidate]; that result is the
  first route and the first base. No route has fewer than two terminals.
- With an end terminal there is no start screen: start and end are the first route, and the append
  row reads "Stopp vor dem Ziel anhängen". With a round trip, building appends before the return.

**Acceptance**

- [x] The start screen's candidates come from a job without a base; nothing can be saved or flown
  from it.
- [x] With an end terminal the first route has start and end.

**Enforced by:** `:frontend:testRouteBuildJs`, `:frontend:testRoutePlannerJs`

#### REQ-TRADE-070 — A built route keeps its history back to the start screen

- The tab "Eigene Route" has no alternatives and no "bearbeitet" mark; appended stops start pinned
  and carry "angehängt", the end "Ziel". "Rest optimieren" stays disabled until a stop is freed.
- The history starts at the start screen: undoing the choice of the second stop returns to the
  start terminal with its candidate list. A built tab offers no "Berechnete Route wiederherstellen";
  the work bar shows "n Schritte seit dem Start".
- The status reads "Bearbeitet · Schritt n von m: <Terminal> angehängt · bisherige Fracht gehalten"
  (or "· Fracht neu geplant").

**Acceptance**

- [x] Undo from a two-stop built route returns to the start screen with its candidates.

**Enforced by:** `:frontend:testRouteBuildJs`

#### REQ-TRADE-071 — A finished flight offers to build on from its last terminal

The end screen of a finished personal flight carries "Weiterfliegen?" with "Ab hier weiterbauen":
the planner opens the start screen with the flight's last terminal as start terminal and the
flight's ship list and request, without its end and its forced terminals. Nothing carries over: by plan the hold is empty at the route's end,
and a toast says so. Flying the new route is a flight of its own. The end screen is in
REQ-TRADE-160.

**Acceptance**

- [x] "Ab hier weiterbauen" opens the start screen at the flight's last terminal with no cargo.
  *`flight-end.test.mjs`.*

### The planner

The planner page follows the DAS KARTELL design system and updates in place (REQ-FE-001…010); every
label is in both message bundles. Phone means up to 768 px.

#### REQ-TRADE-072 — The planner page puts the request beside the result

- Page head: eyebrow "Handel", title "Routenplaner", ghost actions "Gespeicherte Routen" with the
  count and "Code öffnen"; no CTA in the head.
- From 1025 px two columns: the request box (400 px, 340 px up to 1280 px) sticky beside the result.
  Up to 1024 px the request box sits above the result, collapsed to a one-line summary with
  "Aufklappen". A box whose search started on a wide page collapses when the page gets narrow,
  unless the member works in it again.
- Nothing scrolls sideways at any width.
- `GET /api/v1/trade-routes/choices` gives the page what a request can name on the current data version,
  with the limits of a request; `GET /api/v1/trade-routes/choices/ships` the ship types and the member's
  hangar ships with their hold and drive, a ship that cannot fly with its reason. Both are the caller's
  own view. Drive selection reads the candidate ports and at most one other port per tree to
  distinguish a missing loadout from one without a quantum drive slot.
- The planner's first module requests both lists in parallel as soon as its dependencies load,
  ahead of unrelated shared modules, the map and the editor. The result is busy from the first
  request. If either read fails, retry requests both lists again. The terminal pickers share
  their labels but keep separate selections.
- Within one ship list request, the active outfit also supplies the matching default or saved
  loadout. If a ship disappears during a read, the list omits the incomplete entry.
  When no eligible hangar ships remain, the planner skips the member's saved loadouts
  and still offers the catalogue types.

**Acceptance**

- [x] The layout switches at 1025 px and the collapsed summary names the request.
- [x] Opening sends one request per list. A failed read offers a fresh attempt.
- [x] An empty planner opens without the result editor, flight controls or map renderer. A saved
  route, a resumed job or a manual build loads its controls when needed. A map loads on first
  visibility. Errors allow another attempt without mounting the form or sending an action twice.
- [x] If a drive restriction changes the objective or its limits while the first search or manual
  build waits for the editor, cancel that action and tell the member to review the request and retry.
  Opening or continuing a flight remains independent of the draft.
- [x] Eleven ships with factory outfits and no saved variants take two outfit reads.

**Enforced by:** `TradeRoutesE2eTest`, `route-planner.test.mjs`, `route-form.test.mjs`,
`ShipChoicesTest`, `HangarOutfitsTest`

#### REQ-TRADE-073 — The request box groups every parameter of the request

- Under "Waren", show the per-ship limit and explain that it applies at the same time and
  zero means unlimited (REQ-TRADE-201). An empty field uses three. An invalid number
  prevents planning and stays visible for correction (REQ-UI-037).
- Head "Anfrage" with "Zurücksetzen" and "Einklappen"; foot with the CTA "Route berechnen", the
  outline button "Stopp für Stopp bauen" (sharing the row, wrapping where narrow) and "Meine
  Stoppzeiten" below.
- Eight collapsible groups, each head with a one-line summary of its values: Schiffe, Route, Ziel,
  Orte, Terminals, Sprungpunkte, Waren, Daten & Bewertungen; the first three open by default.
- **Ships:** one tile per entry (name, hangar ship or catalogue type, SCU, "≈ Antrieb geschätzt"
  for a substitute drive, "Antrieb unbekannt" without one; the marks follow the chosen drive, else
  the one a shared route froze, else the ship's, and wrap inside the tile), the drive select, reserve
  and starting capital, a
  count for a type, "+ Katalogtyp", "+ Hangarschiff", "n von höchstens 10 Schiffen", and "Konvoi:
  eine Stoppfolge für alle" from two ships.
- **Stops:** "Stopps, höchstens" as one segment per value from 2 to the search limit, 3 in a fresh
  form; a lowered search limit removes the segments above it. Above 5 the hint says that this is a
  long search on its own slot, up to 60 s; it always says that inserting later reaches the route
  limit.
- A stop count or a time limit of an earlier request above today's limit is cut to it, as is a typed
  number above the limit of its field. The field shows the new value, and a line below it names the
  limit until the member changes the value; on a phone the collapsed box shows it, too.
- A whole safety margin above 25 is capped on entry or restore. A negative, fractional or
  malformed margin remains visible with an error. It leaves the last valid draft intact and
  blocks search, building a route and re-planning with the changed request until corrected
  (REQ-TRADE-200, REQ-UI-037).
- Switches for round trip, refuelling, armistice, illegal, warning commodities and probably
  available; segmented controls for monitoring and the objective, with the time limit or the
  minimum profit below it; toggle buttons for systems, location kinds, loading modes, categories,
  avoided connections and avoided systems; search pickers with removable chips for start, end,
  forced and excluded terminals and the two commodity lists. The terminal picker offers "Ganzer Ort"
  and shows kind, system, danger and bugs per option; under a round trip the end picker gives way to
  "zurück zum Start". Thresholds are selects in half steps and 10 % steps with the hint on their
  minimum member counts.
- "Meine Stoppzeiten" edits the member's stop overheads and convoy surcharges per location kind
  (REQ-TRADE-027) with "Speichern" and "Standard".

**Acceptance**

- [x] Every request parameter of REQ-TRADE-017…027 has its control, and each group's summary
  matches its values.
- [x] The stop-count segments end at the configured search limit.
- [x] A number above today's limit is cut to it, and the form says so.

**Enforced by:** `:frontend:testRouteFormJs`, `:frontend:testRouteRequestJs`

#### REQ-TRADE-074 — The status line reports the route job

- While a job runs: a spinner, the phase ("2-Stopp-Durchgang", "Zwischenergebnis", "Verbessert";
  "lange Suche · bis n Stopps" for a long job), a progress bar, "n s / 60 s", the intermediate count
  and "Suche stoppen". Intermediate results replace the tabs and the route in place.
- Waiting for the long slot: "Wartet auf den Platz für lange Suchen · vor dir: n Suchen" with
  "Abbrechen".
- Long slot full (`503`): a danger status that long searches are busy and to try again in n s (n
  from `Retry-After`), that searches up to 5 stops are unaffected, and "Erneut versuchen".
- Afterwards: "abgeschlossen in n s", "gestoppt nach n s" or "Frist erreicht nach 60 s", the number
  of routes ("lange Suche" for a long job) and the time of the last successful price sync
  (REQ-TRADE-008).
- After a price sync an info line "Neue Preise seit …" with "Route prüfen" (REQ-TRADE-008).
- While the route tool is switched off, a warning line instead of the phase says so and that the page
  keeps asking (REQ-TRADE-111).

**Acceptance**

- [x] A `503` for the long slot shows the wait from `Retry-After`; a waiting long job shows its
  queue position.

A refused search leaves the one that runs on the page. The counted seconds are not announced, and a
new state changes only what differs, so the focus and opened parts stay (REQ-FE-038).

**Enforced by:** `:frontend:testRouteResultJs`, `:frontend:testRoutePlannerJs`

#### REQ-TRADE-075 — The result shows tabs, a route card, key figures and warnings

- Tabs "Beste Route", "Alternative 1…4", each with aUEC/h (expected, then "vorsichtig …"), duration
  and stop count; on phones only
  the name and "n Stopps".
- The route card: the stop sequence as title (REQ-TRADE-079), the ship or "Konvoi · n Schiffe", and
  the actions CTA "Speichern" (then "Gespeichert"), outline "Losfliegen", ghost "Teilen", ghost "Für
  Einheit". Their dialogs and pages are in the saved, shared, unit-route and flight sections.
- Six key-figure tiles: Gewinn and Pro Stunde (each expected, below it "vorsichtig …"), Dauer (with
  "n Stopps" and round trip), Kapital nötig (peak outlay, "mit Sicherheitsaufschlag" under one),
  Bestand reicht ~n× (with planned runs), Älteste Meldung (its age, with
  "veraltet" when it is stale; the status line above names the time of the last price sync as
  Datenstand). The objective's tile is accented; "≈" prefixes every duration and every rate of a
  route, here as in the mission tab, on the operation and in the lists of routes. On phones two tiles
  per row.
- A warning list under the tiles: detours with their total extra time, high danger (mean ≥ 3.5 from
  the minimum count), sales with unknown demand and their SCU at each destination, stale prices,
  warning commodities aboard, the
  estimated duration with its reasons, a chosen loadout that is gone with what counts instead (an
  opened route names both among its deviations), factory parts standing in, an estimated hold, active
  marks, missing forced terminals, and the deadline or stop hint.
- A table per ship (capital needed, revenue, profit, cautious profit, aUEC/h), for a convoy with its
  total.
- An expected value stands first and large, the cautious one beside or below it, always with its word;
  a cautious loss has the warning tint. Where both are equal, as with a margin of 0, only the expected
  one stands there (REQ-TRADE-200).
- A search with a margin that finds nothing names the margin and that a smaller one may help.

**Acceptance**

- [x] Each warning kind appears exactly when its condition holds.
- [x] Without a margin no cautious value shows. A cautious loss is tinted in the summary, each ship row and the convoy total.

#### REQ-TRADE-076 — The stop timeline shows each stop, its cargo and each leg

- Numbered stop tiles; between two tiles the leg and "+ Stopp einfügen".
- A stop tile: terminal name; kind · body · system ("zurück zum Start" on a round trip's return);
  "Bewerten", ↑, ↓, remove and the pin toggle; symbols for the fastest allowed loading mode,
  refuelling, armistice and monitoring, struck through where absent; the forced marker; danger and
  bugs with mean, members and age of the newest report, "Noch zu wenige Meldungen" below the minimum
  count; the member's own reports ("n eigene Meldungen").
- Cargo lines, sales first: side (Verkauf, Kauf), commodity with its markers, SCU, the expected
  aUEC/SCU, sum; then, muted, the last reported price with its age ("zuletzt 3.900 · vor 2 Tagen", the
  age alone when the plan counts with that price), the cautious price, a known range ("Schwankung
  3.700–3.900", "bisher unverändert", REQ-TRADE-199) and "Preis von vor dem Patch"; then stock or
  demand, availability with members, and the mark action. In a convoy each line shows the split
  per ship and the stop adds a shopping list per ship ("fliegt mit, lädt nichts" for a ship without
  a job).
- Unknown ranges are told once per route, above the timeline: "Schwankung noch für keinen Preis
  bekannt" or "Schwankung bei 3 von 8 Preisen bekannt"; nothing while all are known. A stop never
  says that its range is unknown.
- The stop time with its parts: overhead + loading by mode + convoy surcharge × further loading
  ships; the auto-load fee "nicht abgezogen".
- A leg: duration with "≈" (REQ-TRADE-009) and, where the reader may know a reason, the marker
  "≈ geschätzt" with the reason as tooltip, Gm, jumps with the crossing constant,
  aboard / hold, the gateway sequence of a cross-system leg, and the detour box (REQ-TRADE-030).
- On phones a cargo line stacks: side and commodity; SCU, price, sum; the price facts one below the
  other; stock, availability, action.
- Tablet and desktop show every stop tile as it is, up to the route limit.

**Acceptance**

- [x] A 10-stop route renders on a 360 px phone without sideways scrolling.
- [x] A known range shows at its stop, unknown ones once for the route.

**Enforced by:** `TradeRoutesE2eTest`, `:frontend:testRouteResultJs`

#### REQ-TRADE-077 — Markers share one label shape with a tint per meaning

Markers are labels with a tinted frame: "≈ geschätzt" and "Nachfrage unbekannt" in the info tint;
"veraltet", "⚠ <reason>" for a warning commodity and "verletzt Filter" in the warning tint;
"erzwungen" in the light accent; "ausverkauft (nur deine Route)" and an
illegal commodity and an expired price in the danger tint; "neu", "geändert", "gekürzt",
"eingefügt", "angehängt", "Start" and "Ziel" as edit markers. The markers of a candidate, a stop and a
mission route, and the ships of a mission route, wrap inside their box, however long a name is. The
button that takes a terminal stands below its text where there is no room beside it, so an ordinary
word stays on one line.

**Acceptance**

- [x] Every marker of this file uses the shared label shape and its stated tint.
- [x] On a phone neither the markers and the unfolded reasons of a candidate nor the ships of a mission
  route leave their box or make the page scroll sideways, also with a name of one very long word.
- [x] A candidate and a hit of the terminal search break no ordinary word, on a phone and on a desktop,
  at the usual text size and at 125 %.

**Enforced by:** `:frontend:testRouteResultJs`, `RouteMarksLayoutE2eTest`

#### REQ-TRADE-078 — A stop index on phones jumps to any stop of a long route

- On phones, from 6 stops, a sticky bar directly under the tabs (under the running-flight bar while
  it shows) holds one chip per stop number across the card's width.
- A pinned stop's chip carries the orange left edge; one dot at the top right shows the strongest
  signal at that stop: red a mark, yellow a warning (a filter violation, cargo no longer sellable as
  planned), blue a change of the last step.
- The chip of the stop at the top of the visible timeline is tinted and underlined and follows
  scrolling; a tap jumps at once and places the tile below the bar. The chip of a stop so near the end
  that the page cannot bring it up stays marked after its tap until the page scrolls on.
- In "Route anpassen" the bar sits under the progress segments; done stops are greyed, the current
  stop framed.
- A chip's accessible name reads "Stopp n: <terminal>" with "erledigt" / "aktueller Stopp", "fest"
  and its signal.

**Acceptance**

- [x] The index shows from 6 stops on phones only; a tap brings the tile below the bar.
- [x] Each chip's accessible name carries its state and signal.

**Enforced by:** `:frontend:testRouteResultJs`, `TradeRoutesE2eTest`

#### REQ-TRADE-079 — Stop sequences as text shorten by one rule

- The full sequence joined with "→" while it fits the budget; otherwise "first → second → … (+n) →
  last"; when that still does not fit, "first → … (+n) → last". n counts the names that drop out; a
  place repeated at consecutive stops counts once; a name is never cut, so the second form stands
  even where two long names exceed the budget.
- Budgets: 255 characters for the audit subject label of saved, shared and unit routes; 80 for the
  save dialog's prefilled name, the route lists (saved, unit, shared, "Meine Flüge"), the planner's
  route title and the flight head.

**Acceptance**

- [x] Both fallbacks hold at their budgets and no output cuts a name.

**Enforced by:** `StopSequenceTextTest`

### Saved routes

A saved route is personal. Its list, its dialogs and the deviation view are in the section on the
routes page and route pages below.

#### REQ-TRADE-080 — A saved route keeps the route request and a route snapshot

- A **saved route** holds the **route request** as the member entered it and a **route snapshot**
  of the chosen route: the stops in order, the cargo plan per ship, the prices, the duration and
  the data version it was computed on. Recomputing needs the request and the stops; marking
  deviations needs the snapshot.
- Its content comes only from a readable route-job result of the member (job id and route index,
  REQ-TRADE-039) or, for a copy, from a stored route the member may read; the server takes request,
  stops and snapshot from there. No client sends a snapshot. A result whose job has expired is
  re-planned first (REQ-TRADE-050).
- The ship list stays as entered, hangar ships included, each with its loadout choice: "the active
  one", "the default one" or a loadout by its id. The member's sold-out and no-demand marks
  are not saved; they belong to the working state (REQ-TRADE-059).
- One list per member, ordered by last opened, with no favourite flag, star or manual order. The
  navigation's favourites (REQ-UI-032) are another thing.

**Acceptance**

- [x] A save without a readable job result of the member, or with a snapshot in the body, is
  refused.
- [x] The stored snapshot equals the job result it was saved from.

**Enforced by:** `SavedRouteServiceTest`, `SavedRoutesControllerTest`

#### REQ-TRADE-081 — A saved route has a name, an optional note and a limit of 50

- A **name** is required, prefilled with the stop sequence (REQ-TRADE-079), at most 80 characters,
  not unique. An optional **note** of at most 500 characters is member free text: it never enters
  audit details, logs, metrics or traces.
- The person search (REQ-SEC-060) finds the name like any other text. A hit in the note names the
  member and leaves the text out, as with a loadout's note (REQ-LOADOUT-051).
- At most **50 saved routes** per member, a named constant; saving at the limit is refused with a
  hint. A merge of two accounts keeps the routes of both, also beyond 50; a new one is refused until
  fewer than 50 are left.
- Deleting asks first and is then immediate and final; the route's shares stay (REQ-TRADE-092).

**Acceptance**

- [x] The 51st save is refused and stores nothing.
- [x] A name over 80 or a note over 500 characters is refused.
- [x] A hit of the person search in a note carries no excerpt.
- [x] A deleted saved route's shares still open.

**Enforced by:** `SavedRouteServiceTest`, `SavedRoutesControllerTest`, `SavedRouteMentionTest`,
`SharedRouteServiceTest`

#### REQ-TRADE-082 — A saved route locks its label and its content apart

- Two version counters: the **label** (name, note) and the **content** (request, stops, snapshot).
  A rename echoes the label version; a content update and a delete echo the content version. A
  stale echo answers `409`.
- "Zuletzt geöffnet" is written outside both counters.

**Acceptance**

- [x] A rename and a concurrent content update both succeed.
- [x] A content update or a delete on a stale content version answers `409` and changes nothing.

**Enforced by:** `SavedRouteServiceTest`

#### REQ-TRADE-083 — A saved route belongs to its member alone

- A saved route is keyed by its member, without an org-unit stamp; only that member reads, opens,
  changes or deletes it. Another member's id answers `404`.
- It goes with the account: `ON DELETE CASCADE` to `app_user` (REQ-DATA-008).

**Acceptance**

- [x] Another member's saved route answers `404` on every verb.
- [x] Deleting an account deletes its saved routes.

**Enforced by:** `SavedRouteServiceTest`, `SavedRoutesControllerTest`

#### REQ-TRADE-084 — Opening a saved route re-plans its cargo with the request resolved again

- Opening runs **re-plan cargo** (fast lane, REQ-TRADE-044) on the stored stops in their order, on
  current data, and marks the deviations against the snapshot (REQ-TRADE-085). "Mit diesen
  Einstellungen neu suchen" and "Mit festen Stopps optimieren" sit beside it.
- The stored request is **resolved again**. Explicit choices stay: drives, reserves, starting
  capitals, filters, lists, objective, planned runs, avoided connections and systems. References
  resolve to today's state: a ship type's values, a hangar ship with the loadout its stored choice
  names, the member's current stop overheads and convoy surcharges.
- When a loadout changed a ship's drive or capacity, the ship shows "Loadout geändert" with the old
  value beside the new. What counts is the hold, its box sizes, the drive's item, its "crafted" mark,
  and the drive's values as long as the same game version states them. Values of another game version,
  or of one nothing states, are new game data and no change of the member's. A picked loadout that is
  gone counts as the active one, with a hint.
- A hangar ship that no longer exists, or no longer belongs to the member, falls back to its type,
  marked "Hangarschiff fehlt · als Typ gerechnet".
- An avoided connection or system no longer in the system graph is passed over and named in a hint;
  the stored request keeps it until the route is updated. A leg whose detour changed shows its
  detour marker (REQ-TRADE-030) and the hint "Umleitung geändert".
- The type that stands in for such a hangar ship may have left the pickers, as long as its hold and its
  quantum drive are known. When either is not, the reason is named like any other.
- A reference that is gone and has no such fallback, such as a terminal, a category or a drive, makes
  the route "nicht berechenbar" (REQ-TRADE-085). The opening still answers with a job; its result is
  the old snapshot with the **reason**, so the route can be edited from there. The reason is always
  given, as a code of its own per case, and the ship it concerns is marked:

  | Code | Reason |
  | --- | --- |
  | `TRADE_ROUTE_UNKNOWN_REFERENCE` | an id names nothing any more; the result says which one |
  | `TRADE_ROUTE_SHIP_NOT_OFFERED` | a chosen catalogue type left the pickers |
  | `TRADE_ROUTE_SHIP_NO_SPACESHIP` | the vehicle is no spaceship |
  | `TRADE_ROUTE_SHIP_NO_QUANTUM_DRIVE` | the ship has no quantum drive |
  | `TRADE_ROUTE_SHIP_DRIVE_NOT_OFFERED` | the chosen drive is no longer offered |
  | `TRADE_ROUTE_SHIP_DRIVE_NOT_FITTING` | the chosen drive does not fit the ship |
  | `TRADE_ROUTE_SHIP_CARGO_UNKNOWN` | the ship's hold is not known |
  | `TRADE_ROUTE_SHIP_NO_CARGO` | the ship has no hold for cargo |
  | `TRADE_ROUTE_SHIP_RESERVE_ABOVE_CAPACITY` | the reserve is larger than the hold |
  | `TRADE_ROUTE_DRIVE_UNKNOWN` | a drive is unknown under an objective that needs flight times, or on a stand-in that left the pickers |
  | `TRADE_ROUTE_END_EXCLUDED` | the start or the end is excluded as well |
  | `TRADE_ROUTE_TOO_MANY_TERMINALS` | the request names more terminals than the route has stops |

  A new search or edit is refused with the same codes.
- The opened route is a working state in the planner with the saved route as its source
  (REQ-TRADE-048).

**Acceptance**

- [x] Opening starts one fast-lane job on the stored stops and no search.
- [x] A deleted hangar ship is computed as its type with the marker.
- [x] A deleted picked loadout falls back to the active one and says so.
- [x] Other box sizes, a crafted drive of the same item and other values of one game version show
  "Loadout geändert"; the values of a new game version alone do not.
- [x] An avoidance gone from the graph yields a hint, and the stored request still holds it.
- [x] Each case that keeps the route from being computed names its code.
- [x] A hangar ship's type that only left the pickers still computes; one with an unknown drive or
  hold names that.

**Enforced by:** `RouteReopeningTest`, `RouteDeviationsTest`, `RouteShipValuesTest`,
`RouteShipResolverTest`, `RouteRequestResolverTest`, `SavedRoutesControllerTest`

#### REQ-TRADE-085 — Deviations stand old beside new and mark hard ones per stop

- Profit, duration and aUEC/h always stand old beside new, absolute and in percent.
- **Hard deviations** are marked at their stop: sold out (buy grade 1, sell grade 7, or the
  member's own mark in the working state, REQ-TRADE-006), a commodity no longer sellable as planned,
  a terminal missing or disabled, a stop no longer reachable, a price stale or expired, a trade the
  request's own filters keep out, stock or demand no longer covering the planned quantity, a hangar
  ship gone.
- **Filtered out** covers the request's commodity, price-age and availability filters. Such a trade
  still stands in the market and is named as filtered out, not as missing.
- Stock and demand are compared with the amount of **one run**, the one the plan holds: an offer that is
  shared over the planned runs covers a run with its share.
- A purchase whose planned sale is no longer possible is marked at the stop that buys: its commodity
  is no longer sellable as planned. An unknown demand is no deviation.
- **A hangar ship left with 0 SCU by its loadout**, or with less than its reserve, is a hard deviation
  of the whole route: the old snapshot stays, the route is "nicht berechenbar", and the ship does not
  drop out of its convoy. A ship that cannot fly for another reason (REQ-TRADE-084) is one as well.
- A trade's expected price is compared with today's expected one and its last reported price with
  today's last reported one, never one with the other. A route stored without the last reported price
  compares the price it was planned with.
- A **price change** is highlighted when one of the two changed by 10 %
  (`traderoute.deviation.price-change-percent`); a smaller one shows as numbers only. The mission
  list's largest price change takes the larger of both as well, since an average damps a jump.
- New cargo lines, passed-over avoidances and changed detours are hints.
- Saved, shared, unit and mission routes share this comparison; each compares with its own stored
  snapshot or plan.

**Acceptance**

- [x] Each hard case marks its stop; a ship with 0 SCU makes the route "nicht berechenbar".
- [x] A 9 % price change shows as numbers only; a 10 % change is highlighted.
- [x] A jump of the last reported price is highlighted though the average hardly moved, and the other
  way round.
- [x] A trade the member's own filters keep out is named as filtered out.
- [x] An offer that covers one run of the plan is no deviation.

**Enforced by:** `RouteDeviationsTest`, `RouteReopeningTest`

#### REQ-TRADE-086 — Opening refreshes a saved route's snapshot unless its content changed meanwhile

- The snapshot is the baseline for deviations and is refreshed on every open, so the baseline is
  always the last open.
- Only the snapshot of the unchanged stops under the stored request is refreshed. When a stop
  cannot be computed (terminal gone, unreachable), the old snapshot stays and the route is marked
  "nicht berechenbar · alte Momentaufnahme".
- The refresh is written only while the content version is the one read when the open started, and
  bumps no counter. When the content changed meanwhile, the newer save wins and the refresh is
  dropped.
- A computation that was stopped or ran into its deadline refreshes nothing. An opening that
  refreshes the snapshot shares no computation with one that does not, such as an opening with other
  ships.
- Opening also sets "Zuletzt geöffnet" and stores how much of the route still stood, for the marker
  of the list (REQ-TRADE-107). Its answer carries the content version the open read, even when the
  content changed meanwhile, so a later update meets the conflict (REQ-TRADE-106).
- Edits after opening enter the saved route only through "Gespeicherte Route aktualisieren" or "Als
  neue speichern" (REQ-TRADE-106).

**Acceptance**

- [x] A second open compares with the result of the first.
- [x] A content update between an open's start and its write-back stays, and the refresh is
  dropped.
- [x] A refresh leaves both counters unchanged.

**Enforced by:** `RouteReopeningTest`, `SavedRouteServiceTest`

### Shared routes

Recorded in [ADR-0476](../adr/0476-shared-routes-are-frozen-copies-behind-a-member-only-share-code.md).

#### REQ-TRADE-087 — Sharing creates a frozen copy without member data

- "Teilen" on a computed result, saved or not, or on a saved, unit or mission route creates a
  **shared route**: a frozen copy, independent of its source. A later update or deletion of the
  source leaves it as it is. Every "Teilen" creates a new copy and a new code.
- It carries the request, the stops, the snapshot and a **name** (prefilled with the source's name
  or the stop sequence, editable when sharing, at most 80 characters). It carries no note, no
  sharer name and no member data.
- Each ship travels as its type with its effective drive (REQ-TRADE-019) and its capacity
  (REQ-TRADE-018) as explicit values, crafted ones included, never as a hangar ship and never with
  the id, name, notes, acquisition or link of a loadout. An estimated hold or drive stays marked, and
  the reason names no loadout (REQ-TRADE-104).
- The **starting capital** stays with the sharer. The frozen stops and amounts stay as they are; a
  recipient plans without a money limit until they enter their own amount, and the field is empty.
- The content comes from a job result or a stored source, as in REQ-TRADE-080.
- A member under a sharing ban (REQ-LOADOUT-042) cannot share. Once the share is refused, the dialog says
  why in place of its form. Opened again, it asks anew, so it shares as soon as the ban has ended.

**Acceptance**

- [x] A share made from a convoy with a hangar ship holds only types with their effective values.
- [x] Updating or deleting the source leaves the share unchanged.
- [x] A recipient's response carries no sharer, note or hangar ship.
- [x] A recipient learns that a drive is estimated but no reason that speaks of a loadout, also when
  today's data cannot compute the route.
- [x] A recipient's response carries no starting capital, whatever the share was made from.
- [x] A share refused for a ban shows the reason in place of the form, and another refusal keeps the form.

The backend shares a job result or a saved route (`POST /api/v1/trade-routes/shared`); unit and
mission routes join with their sections. The refusal of a member under a sharing ban comes with the ban
itself (REQ-LOADOUT-042).

**Enforced by:** `RouteContentTest`, `RouteReopeningTest`, `SharedRouteServiceTest`,
`SharedRoutesControllerTest`, `RouteShipResolverTest`, `:frontend:testRoutePlannerJs`

#### REQ-TRADE-088 — A share code of ten Crockford Base32 characters opens a shared route

The module `sharing` owns the code, its lookup and its masking (REQ-TRADE-088 to REQ-TRADE-090) for
shared routes and shared loadouts alike ([ADR-0494](../adr/0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md)).

- The **share code** has 10 characters of Crockford Base32 from `SecureRandom` (about 50 bits) and
  is unique across shared routes and shared loadouts. It shows in three groups (`R7KQ-2M9X-PD`);
  input ignores case, hyphens and spaces and reads I and L as 1, O as 0.
- The link `/trade-routes/code/<code>` opens a route, `/loadouts/code/<code>` a loadout. "Code öffnen"
  on the planner, on the routes page and in „Meine Schiffe" takes the code of either and opens the
  matching page; a link of the other kind leads there as well.
- The link goes through sign-in like every page (ADR-0159, REQ-SEC-052): a signed-out recipient
  reaches the route after signing in.
- The frontend sends the code to the backend in the request body only, never in a path or a query
  string.
- "Link kopieren" and "Code kopieren" write to the clipboard under the frontend's
  `clipboard-write=(self)` (REQ-SEC-064).

**Acceptance**

- [x] Codes are unique, ten characters long and from the Crockford alphabet.
- [x] A code typed in lower case, with hyphens or spaces, or with I, L or O opens the same route.
- [x] A signed-out visitor of a link reaches the route after sign-in.
- [x] A loadout's code entered on the planner opens the loadout.
- [x] A route's code entered in „Meine Schiffe" or on the page of a lost loadout leads to the route's
  link.

`issued_share_code` keeps every code ever handed out, without a member or a target, so an ended code
never comes back. The code is stored as it is, because its owner sees it again.

**Tests:** `ShareCodeTest`, `ShareCodeGeneratorTest`, `ShareCodeServiceTest`, `ShareCodeConcurrencyTest`,
`ShareCodeProxyControllerTest`, `HangarLoadoutWaysMvcTest`, `open-code.test.mjs`,
`route-stored-page.test.mjs`, `TradeRoutesE2eTest`

> Built: "Code öffnen" in „Meine Schiffe" and on the page of a lost loadout. The form is the fragment
> `sharing/open-code`, and `kernel/krt-share-code.js` alone turns a kind into its address.

#### REQ-TRADE-089 — A share code reaches no log, trace or audit detail

- Every log line and trace attribute that records a request path or query (the edge's and the
  frontend's access logs, REQ-OBS-001 and REQ-OBS-010; the MDC; the spans of REQ-OBS-009) masks the
  code segment of `/trade-routes/code/…` and `/loadouts/code/…`.
- No log line, metric, trace or audit detail carries a code.

**Acceptance**

- [x] Opening a link leaves no code in the edge log, the frontend's access log or its span.

The edge masks in `00-maps.conf` and `redact-error-log.awk`; every log line and MDC value of the three
applications passes `PiiMasker`, every URL attribute `ObservationPrivacy`.

**Tests:** `check-edge-nginx.sh`, `PiiMaskerTest`, `PiiMaskingLogstashEncoderTest`,
`RequestLoggingFilterTest`, `ObservationPrivacyFilterTest`, `TechnicalContractsTest`

#### REQ-TRADE-090 — Any signed-in member opens a shared route under a lookup budget

- Any member who may use the route tool opens a shared route by its code, across all org units; a shared
  loadout opens for every signed-in member (REQ-LOADOUT-037).
- Every lookup, found or not, spends one call of a budget per member: at most 30 within any 60
  seconds (`app.sharing.lookup-budget`), shared by both kinds of share, the web and the exchange. A
  call comes back exactly one period after it was made. Beyond the budget the answer is `429` with
  `Retry-After`; a refused lookup spends nothing.
- An unknown and a revoked code answer alike: `404`, and the page "Signal verloren – Dieser Code
  wurde widerrufen oder ist unbekannt." with a code field and the way back to "Zum Routenplaner" or, on
  a loadout's link, to the hangar. The page is titled "Code öffnen", since an unknown code does not say
  what it was for.

**Acceptance**

- [x] The 31st lookup within a minute answers `429`, both kinds and web and exchange lookups counted
  together.
  *`ShareLookupServiceTest`, `ExchangeTradeRouteOpeningTest`.*
- [x] A revoked and an unknown code give the same answer.

The web's lookup of both kinds and the exchange's lookup call the same `sharing.api.ShareLookup` and
spend one budget. A malformed code spends a call and answers as an unknown one.

**Tests:** `ShareLookupServiceTest`, `ShareCodeControllerTest`, `KeyedWindowBudgetTest`,
`ShareCodeProxyControllerTest`, `SharedLoadoutMvcTest`

#### REQ-TRADE-091 — A recipient re-plans a shared route and writes nothing back

- Opening re-plans the cargo on the shared stops with current data and the recipient's own stop
  overheads and convoy surcharges, and marks the deviations against the shared snapshot. Nothing is
  written back.
- Actions: "Als meine Route speichern" (counts towards the recipient's 50), "Im Planer bearbeiten"
  (the recipient's own working state, whose only write-back is saving as their own,
  REQ-TRADE-067), "Mit meinem Schiff berechnen", "Für Einheit" and "Losfliegen" (flights section).
- A recipient's saved copy is independent of the share.

**Acceptance**

- [x] Opening a shared route changes nothing stored.
- [x] A recipient's saved copy stays after the share is revoked.

`POST /api/v1/trade-routes/shared/open` takes the code in its body, spends one lookup
(REQ-TRADE-090) and answers with the route's name, when it was shared and a job. A loadout's code answers there like an
unknown one.

**Enforced by:** `SharedRoutesControllerTest`, `SharedRouteServiceTest`, `SharedRouteOpeningTest`

#### REQ-TRADE-092 — Shares never expire, and their member revokes them at once

- A share has no expiry and no count limit.
- "Von mir geteilt" lists the member's shares. "Teilen widerrufen" deletes a share at once after a
  confirmation, so no cleanup job exists. A revoke does not touch a recipient's open page.
- Only the sharer lists or revokes a share. Shares go with the sharer's account
  (`ON DELETE CASCADE`, REQ-DATA-008). A sharing ban by an admin ends all of them (REQ-LOADOUT-042).

**Acceptance**

- [x] A revoked code answers `404` at once.
- [x] Every code of a banned member answers `404` at once.
- [x] Deleting an account deletes its shares; the recipients' saved copies stay.
- [x] Another member's share id answers `404` to a revoke.

**Enforced by:** `SharingBanOnRoutesTest`, `SharedRouteServiceTest`, `SharedRoutesControllerTest`

### Unit routes

Recorded in
[ADR-0477](../adr/0477-unit-and-mission-routes-are-independent-copies-with-a-binding-mission-plan.md).

#### REQ-TRADE-093 — A unit route is an independent copy in its unit's route list

- A **unit route** holds the request, the stops and a snapshot as a saved route does, with a
  required name and an optional note under the rules of REQ-TRADE-081, and the two counters of
  REQ-TRADE-082.
- Its source is a computed result, a saved, shared or mission route ("Für Einheit"), or the route
  the member flies. Changing or deleting the source, or the contributor leaving the unit, leaves it
  as it is.
- It holds a plan, never what a pilot really bought or paid (REQ-TRADE-148).
- Its ship list holds types with their effective values and no starting capital, as a share does
  (REQ-TRADE-087); "Mit meinem Schiff berechnen" sits beside it. A mission route keeps the starting
  capital, because the mission's manager sets it there.
- At most **100 unit routes** per org unit, a named constant; saving at the limit is refused with a
  hint.

**Acceptance**

- [x] A unit route made from a saved route with a hangar ship holds its type with the effective
  values.
- [x] A unit route carries no starting capital of its contributor.
- [x] The 101st unit route of a unit is refused.

**Enforced by:** `UnitRoutesControllerTest`

#### REQ-TRADE-094 — A unit route belongs to one org unit and is seen down the cascade

- One **owning org unit**, picked when saving and fixed afterwards: `@TenantScoped("owningOrgUnit")`,
  stamped and checked as mission templates are (REQ-MISSION-035).
- Visible to the members of that unit and, by the downward cascade, to the leadership above it
  (REQ-ORG-015, REQ-ORG-016), under the pin rule (REQ-ORG-032). There is no organisation-wide
  switch: beyond its unit, a route travels as a share.
- The list shows the routes of the units the caller reads; an active unit narrows it to exactly that
  unit (REQ-ORG-032).

**Acceptance**

- [x] A member of a sibling unit gets `404`; the leadership above the unit reads the route.
- [x] No request changes the owning unit.

**Enforced by:** `UnitRoutesControllerTest`

#### REQ-TRADE-095 — Every unit member contributes; officers and mission managers manage every entry

- A member saves into a unit where they are a member or hold officer reach (`canActAsOfficerIn`) or
  Mission Manager reach (`canManageMissionsOf`).
- The **contributor** is recorded and shown. While a member of the unit, they rename, update and
  delete their own entries. Officer reach and the unit's Mission Managers manage every entry. This
  is deliberately wider than the mission-template gate.
- Deleting the contributor's account clears the contributor (`ON DELETE SET NULL`, REQ-DATA-008);
  the route stays with the unit.

**Acceptance**

- [x] A contributor who left the unit can no longer change their entry; an officer of the unit can.
- [x] Deleting the contributor's account keeps the route without a contributor.

**Enforced by:** `UnitRoutesControllerTest`

#### REQ-TRADE-096 — Opening a unit route uses the opener's stop times and writes nothing back

- Opening re-plans the cargo on the stored stops with the stored ship types and the opener's own
  stop overheads and convoy surcharges, and marks the deviations against the stored snapshot.
- Nothing is written back: the snapshot changes only through "Einheitsroute aktualisieren" by
  someone who may manage the entry (REQ-TRADE-106).
- The version the answer carries is never newer than the content the job computes, so an update
  cannot overwrite a change the opener did not see.

**Acceptance**

- [x] Opening a unit route changes neither its content nor its counters.
- [x] A change during the opening never gives the old content the new version.

**Enforced by:** `UnitRoutesControllerTest`, `UnitRouteOpeningTest`

### Mission routes

Recorded in
[ADR-0477](../adr/0477-unit-and-mission-routes-are-independent-copies-with-a-binding-mission-plan.md).

#### REQ-TRADE-097 — A mission holds up to ten mission routes, each an independent copy

- A mission holds up to **10 mission routes**, a named constant. Each is pulled in from a computed
  result, a saved or unit route, a share code, or a search for the fleet (REQ-TRADE-101), and is an
  independent copy whose source may change or vanish.
- Read: whoever sees the mission (`canSeeMission`). Write, plan and search: whoever sees and manages it
  (`canSeeMission` and `canManageMission`). An owner or co-manager who no longer sees an internal
  mission is refused as in the reading, before anything is computed or stored.
- Each mission route is its own row, deleted with its mission, with two counters: the **label**
  (name, note) and the **content** (request, stops, stop overheads and convoy surcharges, route
  fleet, plan).
- Its stop overheads and convoy surcharges are those the source was computed with; a saved, unit or
  shared route carries none and takes the puller's own. A mission manager may change them. A
  viewer's own never apply.
- A mission that is over takes no further route (REQ-TRADE-197).
- The **starting capital** a member set stays with them, as in REQ-TRADE-087: a route without a route
  fleet carries none, whatever it was pulled in from, and the planned amounts stay as they are. The
  mission manager sets the mission's own amounts per fleet entry (REQ-TRADE-099).
- Mission templates carry no routes; a recurring run applies the template and pulls a unit route
  in. A route shows the planned profit; earnings are booked as mission finance entries.

**Acceptance**

- [x] The 11th route of a mission is refused.
- [x] Deleting a mission deletes its routes.
- [x] A route pulled in without a fleet shows no reader a starting capital.
- [x] A reader who does not manage the mission is refused every write.
- [x] A manager who no longer sees the mission is refused every write, plan and search.

**Enforced by:** `MissionRoutesControllerTest`

#### REQ-TRADE-098 — A mission's route order is a section with its own counter

- The order is set by hand (drag or ↑ ↓) and is a mission section with its own counter in the
  `MissionSectionVersions` family, on the pattern of `stepsVersion`; adding, removing and
  reordering echo it.
- Editing one route's label or content collides neither with a reorder nor with another route's
  edit.
- A reorder and a removal lock every route of the mission, ordered by id, after the order's counter
  and before they write a position. An edit locks its own route only, so the two wait for each other
  and never in a circle.

**Acceptance**

- [x] A reorder and a concurrent content update of one route both succeed.
- [x] A removal and a concurrent content update of another route both succeed.
- [x] Of two concurrent reorders, one answers `409`.

**Enforced by:** `MissionRoutesControllerTest`, `RouteLockOrderIntegrationTest`

#### REQ-TRADE-099 — The route fleet fills a mission route's ship list

- A mission manager selects the **route fleet**: the mission units that carry cargo on the route,
  at most 10. Preselected are the units whose ship the route tool offers (REQ-TRADE-017); a unit
  without a ship or with one the tool does not offer cannot be selected and shows why, so escorts
  stay out of the timetable.
- A selected unit brings its assigned hangar ship, otherwise its ship type. The hangar ship counts
  with the loadout its owner chose for this mission, else the active one (REQ-MISSION-040). The
  mission manager picks no loadout.
- Once the owner has left the roster, the ship counts as its type from the next re-plan on. In a
  completed or cancelled mission every ship counts as its type.
- A ship in several units flies in each with the loadout chosen there.
- The mission manager sets each fleet entry's starting capital, reserve and drive; pilots have no
  write path into a mission route.
- What a fleet ship is today is read when the route is read, until the mission is over
  (REQ-TRADE-197); what the stored plan used stays with the plan.
- While no fleet is selected, the ship list the source brought applies, marked "keine Flotte
  gewählt".
- A mission unit may sit in the fleets of several routes of one mission.
- Changing the fleet, a fleet entry or the stop overheads re-plans the cargo on the stored stops
  (fast lane) and stores the plan (REQ-TRADE-100).

**Acceptance**

- [x] A unit without a ship, or with a mining ship, cannot be selected.
- [x] A fleet ship uses the owner's choice for the mission, and its type after the owner left.
- [x] A fleet change stores a re-planned plan and bumps the content counter.

**Enforced by:** `FleetBoardsTest`, `MissionRoutesControllerTest`

#### REQ-TRADE-100 — A mission route's stored plan is binding until a manager updates it

- The stored plan (stops, cargo per ship, times) is the briefing and looks the same to every
  reader.
- Opening computes a plan on current data and the current fleet and only marks the deviations
  against the stored one: price change, sold out, ship swapped, mission unit gone. Nothing is
  written. In a mission that is over opening shows the stored plan alone (REQ-TRADE-197).
- A mission manager adopts the recomputation with "Route aktualisieren"; other readers see that a
  manager decides. The adoption echoes the content version the recomputation started from. When the
  plan changed since, the page offers to compute it anew instead.
- A manager's unsaved fleet choice survives a change by somebody else: the page says that the plan
  changed, and the choice is used only after the manager has discarded it and chosen on the new plan.
- A recomputation whose stored fleet has no unit left is refused with `409`
  `TRADE_ROUTE_FLEET_CHANGED` and leaves the plan; the manager chooses a new fleet.
- Every change of the stored plan (an adopted recomputation, a fleet or stop-time change, an adopted
  fleet search, a write-back from the planner) sends the "Routenplan geändert" notice through
  `MissionNotices` to the registered participants of the units of the old and the new fleet together
  (the hangar-ship owners and the crew), on the pattern of `HANGAR_SHIP_ASSIGNED` (REQ-HANGAR-005).
  Guests without an account get none. The notice type is REQ-TRADE-176.

**Acceptance**

- [x] Opening a mission route never changes its stored plan.
- [x] Adopting stores the recomputed plan and notifies each registered fleet participant once.
- [x] A recomputation started on an older plan is computed anew and never overwrites the newer plan.
- [x] A recomputation for a fleet without any unit left is refused and changes nothing.

**Enforced by:** `MissionRoutesControllerTest`, `:frontend:testMissionRoutesPageJs`

#### REQ-TRADE-101 — A mission manager searches routes for the fleet

- "Für die Flotte optimieren" runs the full route search with the fleet as the ship list and the
  mission route's request (filters, objective, lists), for an existing route, pinned stops allowed,
  or for a new one. The stops of the stored route can be fixed beside the fleet; with a fixed stop
  the search works as in REQ-TRADE-058, without one the whole route is searched anew. The search
  counts with the stored stop times, which the form says beside them.
- A stored request for more stops than a search plans today is lowered to today's limit, with and
  without a fixed stop. The tile then names that limit beside the fixed stops.
- The result replaces the stored plan only when the manager adopts it ("In den Einsatz
  übernehmen"); the notice of REQ-TRADE-100 follows.

**Acceptance**

- [x] A fleet search changes nothing stored until it is adopted.
- [x] A fleet search keeps the fixed stops of the stored route at their positions.
- [x] A fleet search for a route whose request lies above today's limit starts, and the tile names the
  limit.

**Enforced by:** `MissionRoutesControllerTest`, `MissionRouteJobsTest`, `RouteChoicesTest`,
`:frontend:testMissionRoutesPageJs`

#### REQ-TRADE-102 — Crew-board changes mark the fleet changed and recompute nothing

- Deleting a mission unit, or swapping, removing or deleting its hangar ship, marks each route whose
  fleet holds it "Flotte geändert" and recomputes nothing. A deleted mission unit leaves the fleet;
  a new mission unit joins no fleet by itself.
- A loadout that gives a fleet ship another drive, capacity or container sizes than the stored plan
  used marks the route in the same way, compared when the route is read. A drive is another one when
  its item or its values differ, not when only the reason it counts for does. Readers who may not see
  the drive (REQ-TRADE-104) get the mark for a changed capacity only.
- "Flotte übernehmen" by a mission manager re-plans and stores the plan.
- Once the mission is over nothing is compared and no route is marked (REQ-TRADE-197).

**Acceptance**

- [x] Deleting a fleet unit removes it from the fleet, marks the route and leaves the plan as it
  was.
- [x] A changed loadout with the same drive, capacity and container sizes marks nothing.

**Enforced by:** `MissionRoutesControllerTest`, `FleetBoardsTest`, `MissionRouteViewsTest`

#### REQ-TRADE-103 — A route chain shows each ship's transfer legs

- A mission unit in several fleets flies their routes in the mission's route order: its **route
  chain**. For each ship the tool shows the **transfer leg** from the last stop of one route to the
  first stop of the next, computed with the travel-time model and that ship's drive, and the
  chain's total duration.
- Information only: nothing is optimised, and the next route need not start where the last ended.

**Acceptance**

- [x] A ship in two routes shows one transfer leg with its duration and the chain's total.

**Enforced by:** `RouteChainsTest`

#### REQ-TRADE-104 — Every reader sees all of a mission's routes

- Every reader of the mission sees all its routes in full: stops, fleet, cargo per ship. A fleet
  names hangar ships and their owners only as far as the reader's view of the mission's crew board
  does (`MissionPeerRedactor`).
- **What comes from a loadout** follows who may see it (REQ-LOADOUT-033). Capacity, cargo and times are
  for every reader. The loadout's drive, its "crafted" mark and the reasons of a factory part standing
  in are for admins, for the ship's owner, and for managers and registered participants. Managers and
  participants see them until the mission is `COMPLETED` or `CANCELLED`, and only while the owner is on
  the roster and the unit still carries the ship; after that a stored plan and a copy of it tell them
  no more than everybody else. The owner sees those of their own ship, and of no other, also once they
  left the roster, the unit got another ship or the mission ended. A plan stores which ship it counts
  with, so its owner is the owner of that ship and is never read off the ship the unit carries today.
  A ship deleted from the hangar has no owner any more, so only admins see its drive. Seeing one's own
  ship here presupposes seeing the mission. An admin who narrowed their view to a unit counts as an
  admin here only where they may manage the mission from there (REQ-ORG-032). A drive the mission
  manager chose is part of the plan and for everyone.
  A route made from a saved, unit or shared route has no fleet and no owner to ask. The drive of a
  loadout in it is for admins, and for managers and registered participants until the mission ends;
  everybody else gets the route as with a concealed drive.
- **Everybody else** may learn that a figure is estimated, never a reason that speaks of a loadout. The
  mark "Frachtraum geschätzt" is for every reader: the capacity is public, and an unmarked figure would
  claim too much. A drive's reason reads "Werksantrieb angenommen", and a ship that its loadout leaves
  no room reads "kein Frachtraum".
- **The mark of an estimate gives no concealed drive away.** For a reader who does not get the
  drive, the route is marked estimated (REQ-TRADE-016) only for another reason: a hold, a stop, a
  leg or the drive of another ship. The answer tells that reason. The "≈" stands before every duration
  of a route or a leg and before every rate for every reader (REQ-TRADE-009), so it says nothing of a
  drive.
- **A stored plan speaks of the ships it is stored for.** What it says of a unit's hold and loadout is
  what the ship the unit has at that moment brings, also when the route was computed while the unit had
  another ship that holds and flies the same; for a ship that does not, the plan is refused. Where a
  drive was chosen, no stored plan and no stored copy keeps anything of the drive the ship brought.
  Without a fleet that drive is unknown once the choice is taken back.
- **Accepted limit: the times are for every reader.** The participants need them. From the time and
  the length of a few legs a reader outside the circle can work out how fast the slowest ship flies
  and, compared with the catalogue, probably which drive it has and whether that is a crafted one.
- A crew member of a fleet unit sees their part highlighted (REQ-TRADE-113).
- An operation shows the routes of its linked missions read only, under the operation's visibility
  (REQ-ORG-027); it has no routes of its own. A mission the reader may not see is left out, name
  included, and a mission without a route is not listed. The list shows the stored figures: name,
  stop sequence, number of ships, expected and cautious profit, duration and profit per hour.

**Acceptance**

- [x] A fleet shows the same redaction as the crew board for the same reader.
- [x] A reader outside the circle gets no field for the loadout's drive or its marks, with a fleet
  and without one, in the list, the opened route, the flight and its history, and learns neither which
  loadout counts nor which parts stand in.
  *`MissionRouteViewsTest`, `MissionFlightDrivesTest`, `MissionRouteWithoutFleetTest`.*
- [x] A manager or participant sees no drive of a ship whose owner left the roster or that its unit no
  longer carries, neither in the stored plan and the opened route nor in a copy; the ship's
  owner and an admin do.
- [x] An owner outside the circle sees the drive of their own ship in the stored plan, in the opened
  route and in a copy, and of no other ship; also where today's fleet has fewer ships and the route
  cannot be computed.
- [x] Nobody is in the circle of a mission they may not see, and an admin whose narrowed view does not
  let them manage it sees only their own ships' loadouts. *`LoadoutCircleTest`.*
- [x] A stored plan names no drive behind a chosen one, neither opened nor copied, with a fleet or
  without, also after a flight took over the ships of today and was written back.
  *`ChosenDriveKeepingTest`.*
- [x] A plan computed for one ship and stored after the unit got another tells the new ship's owner
  nothing of the first one's drive.
- [x] Where the concealed drive is the only estimate, the route, a job and the flight are marked
  estimated within the circle alone, and the history, which conceals it from everybody, not at all.
  *`TradeRouteTest`, `MissionRouteWithoutFleetTest`, `MissionFlightDrivesTest`.*
- [x] A reader outside the circle sees "≈" at the duration of a withheld drive, and no reason.
- [x] A stored route and the route of a flight are marked as an estimate only for a reason their ships
  tell, already where they are written, so also for a connected application and in the member's data
  export. *`RouteContentTest`, `FlightTest`, `ExchangeSavedTradeRoutesTest`, `SavedRouteServiceTest`.*
- [x] A reader outside the circle sees an estimated hold marked, and neither a drive's reason nor a ship
  without room names a loadout to them.
- [x] An operation lists its missions' routes and offers no write.

**Enforced by:** `RouteContentTest`, `FleetPlanTest`, `MissionRouteViewsTest`, `MissionRouteJobsTest`,
`MissionRouteWithoutFleetTest`, `MissionFlightDrivesTest`, `LoadoutDriveReadersTest`,
`ChosenDriveKeepingTest`, `ConcealedDrivesTest`, `RouteEchoTest`, `RouteReopeningTest`,
`TradeRouteTest`, `LoadoutSightTest`, `LoadoutCircleTest`,
`MissionRouteBoardServiceTest`, `MissionRoutesControllerTest`, `OperationRoutesServiceTest`,
`:frontend:testMissionRoutesPageJs` · **Code:** `LoadoutCircle`, `LoadoutSight`, `ConcealedDrives`,
`TradeRoute.toldWith`

#### REQ-TRADE-105 — A route copied out of a mission turns hangar ships into types

Any reader saves a unit or mission route as their own saved route, into a unit, or shares it. A
copy out of a mission turns each hangar ship into its type with its effective drive and capacity. For
a reader who may not see the loadout's drive (REQ-TRADE-104), the copy has the type's default drive and
a recomputed duration; the capacity stays. The copy carries no stop times of the mission; its
reader's own apply. A copy out of a mission that is over starts from the ships of the stored plan, not
from today's (REQ-TRADE-197). Once stored, it says why a drive is estimated as REQ-TRADE-104 tells it
outside the circle, whoever stores it, since it leaves the mission. A member's own flight on a mission
route (REQ-TRADE-137) is such a stored copy.

**Acceptance**

- [x] A copy out of a mission holds no hangar ship.
- [x] A stored copy names no reason of another member's loadout, and no drive behind a chosen one;
  neither does the member's data export (REQ-SEC-058).
- [x] A member's own flight on a mission route names no drive behind a chosen one, neither running nor
  ended, planned again, saved, exported or read by a client. *`OwnFlightOfMissionRouteTest`.*
- [x] A copy by a reader outside the circle holds neither the loadout's drive nor its duration, with
  a fleet and without one. *`MissionRouteJobsTest`, `MissionRouteWithoutFleetTest`.*

**Enforced by:** `MissionRoutesControllerTest`, `MissionRouteJobsTest`, `RouteContentTest`,
`SavedRouteServiceTest`, `OwnFlightOfMissionRouteTest`

#### REQ-TRADE-197 — The routes of a mission that is over are frozen

Decided by the owner on 2026-12-26, for the ratings on 2026-12-27.

- While a mission is `COMPLETED` or `CANCELLED`, its routes show only what was planned then: stops,
  cargo, times and fleet as stored, units and ship types as the plan names them. Nothing is compared
  with today's ships, loadouts or prices, and there is neither "Flotte geändert" nor "Preis geändert",
  also for a ship whose loadout nobody reads any more (REQ-LOADOUT-033).
- Their stops show no ratings either, neither those of today nor those of the time of planning: no
  danger, bugs or availability, no violation of a rating limit, no warning or sign on the starmap or a
  small map, and neither the member's own report nor "Bewerten". The answer with the plan holds none and
  says that the mission is over. The page of the place and the place details of the starmap keep the
  ratings and the report. A copy of the route and a flight that still runs show ratings as any other.
- Reading, renaming, reordering and removing a route stay possible, as does copying it into one's own
  routes, into a unit or a share. The copy starts from the ships of the stored plan.
- Opening on today's data, planning another fleet or other stop times, a fleet search, adopting a plan,
  a write-back, adding a route and starting its flight answer `409` `TRADE_ROUTE_MISSION_FINISHED` and
  change nothing. This holds as well for a computation that started before the mission was over:
  adopting a plan and adding a route hold the mission's row, and starting a flight holds the route's,
  which the end of the mission locks as well, so the end and the change never cross.
- What a reader sees of a loadout follows REQ-TRADE-104 for the frozen plan and for its copy as well:
  once the mission is over, the drive out of a loadout is for its owner and admins only.
- Completing, cancelling and reopening a mission publishes the section `routes` (REQ-TRADE-185). An open
  tab then drops a running computation, its result, a running fleet search and what the manager typed
  and did not store, closes the dialog that adds a route, and shows the stored plan alone with a line
  that says why. The ratings go with the same signal, on an open starmap too. Reopening brings computing,
  the marks, the ratings and adding back, for an opened plan at once.
- A transfer leg of a route chain (REQ-TRADE-103) is stored nowhere. It is computed from the stored
  stops and drives on the current map.

**Acceptance**

- [x] A route of a completed or cancelled mission shows no mark and names its units as the plan does,
  whatever became of the ships since, also when it was planned with a ship and its loadout.
- [x] Opening, planning, searching, adopting, adding and flying are refused; reading, renaming, reordering,
  removing and copying are not.
- [x] A plan computed before the mission was over is not stored after it, also when both happen at
  the same time.
- [x] A copy flies the ships of the stored plan and names a reader outside the circle no drive of a
  loadout.
- [x] A tab that is open while the mission ends leaves its computation, closes the dialog that adds a
  route and shows the stored plan alone; once the mission is opened again it computes again.
- [x] No stop of a route of a mission that is over shows a rating, on the open mission page and on the
  open starmap, whatever the page itself read; once the mission is opened again they return
  (`MissionRouteViewsTest`, `mission-routes-page.test.mjs`, `route-ratings-on-map.test.mjs`).

**Enforced by:** `MissionRouteViewsTest`, `MissionRouteJobsTest`, `MissionRouteFreezeTest`,
`MissionRoutesControllerTest`, `RouteLockOrderIntegrationTest`, `MissionNotificationPublisherTest`,
`MissionEndFleetTest`, `MissionEndLiveSyncTest`, `MissionFlightsTest`,
`:frontend:testMissionRoutesPageJs`, `:frontend:testMissionRoutesJs`, `:frontend:testRouteSourceJs`,
`:frontend:testRoutePlannerJs`, `:frontend:testRouteRatingsOnMapJs`

### Writing back an edited route

This completes REQ-TRADE-067 with each target's update.

#### REQ-TRADE-106 — An update replaces a stored route's content on its content version

- An update takes its content from the working state's current job result (REQ-TRADE-080):
  "Gespeicherte Route aktualisieren" by its member; "Einheitsroute aktualisieren" by the contributor
  while a member of the unit, officer reach or the unit's Mission Managers; "Einsatzroute
  aktualisieren" with `canManageMission`, followed by the notice of REQ-TRADE-100.
- A mission route opens in the planner with its fleet as the ship list and its stop overheads and
  convoy surcharges. The fleet's units stay as selected; starting capital, reserve and drive changed
  in the planner enter the fleet entries. Crews edit a copy.
- An update echoes the content version the working state was opened or last saved with. A match
  stores the content, bumps the counter and gives the working state the new version.
- A `409` opens "Inzwischen geändert" (REQ-TRADE-067): "Neu laden" opens the stored route anew and
  discards the steps; "Als neue speichern" keeps both, as a new saved route, a new unit route of
  the same unit or a new mission route of the same mission, under that target's limit and right,
  and otherwise as the member's own saved route.
- A target deleted meanwhile answers `404`: the dialog reads "Inzwischen gelöscht" and offers only
  "Als neue speichern".
- A mission that is over refuses the update with `409` `TRADE_ROUTE_MISSION_FINISHED`. That is no
  conflict of the content: the page says so and keeps the working state, which can be saved as the
  member's own route (REQ-TRADE-197).
- A received share is never updated.

**Acceptance**

- [x] An update on the working state's version succeeds, and the next update needs the new
  version.
- [x] A conflicting update keeps the working state; "Als neue speichern" adds a second route of the
  same kind beside the changed one.
- [x] An update of a deleted target offers only saving as new.

**Enforced by:** `:frontend:testRouteSourceJs`, `:frontend:testRoutePlannerJs`

### Routes page and route pages

Each page follows the DAS KARTELL design system and updates in place (REQ-FE-001…010); every label is
in both message bundles. Phone means up to 768 px.

#### REQ-TRADE-107 — One page "Routen" lists saved, unit and shared routes and the flights in tabs

- Page head: eyebrow "Handel", title "Routen", ghost "Code öffnen", CTA "Neue Route" (to the
  planner). The planner's "Gespeicherte Routen" leads here.
- Tabs "Gespeichert n/50", "Einheitsrouten n" and "Von mir geteilt n", each a list table whose whole
  row opens the route.
- **Gespeichert:** last opened first; name, stop sequence (REQ-TRADE-079) and note; a marker when the
  last open could not compute a stop or a hangar ship fell back to its type; ships; aUEC/h as of the
  last open with the cautious one below; last opened. Row actions Teilen, Umbenennen and Löschen.
  "n von 50 Plätzen", a warning at 50.
- **Einheitsrouten:** unit badge, "eingetragen von" ("(du)" for the viewer's own, "ehemaliges
  Mitglied" without a contributor), ships as types, aUEC/h with the cautious one below and the snapshot's age.
  Every reader gets
  "Als meine Route speichern" and Teilen; whoever may manage the entry also Umbenennen and Löschen.
  "n von 100" per unit, and the rights as a hint line.
- **Von mir geteilt:** name, stop sequence, code, ships, shared at; "Link kopieren", "Code kopieren"
  and "Teilen widerrufen".
- A fourth tab "Meine Flüge n" holds the flight history (REQ-TRADE-163).
- A name, a note or a contributor written as one long word wraps inside its cell on every width;
  the column keeps room for an ordinary word.

**Acceptance**

- [x] Each tab shows its count, and each row's actions match the viewer's right.
  *`TradeRoutePageRenderTest`, `UnitRoutesControllerTest`.*
- [x] A list stays in its card with the longest name as one word. *`LongContentLayoutE2eTest`.*

#### REQ-TRADE-108 — An own saved route opens in the planner; unit and shared routes on a route page

- An own saved route opens in the planner (REQ-TRADE-072): the stored request in the request box,
  above the result a source bar with "Gespeicherte Route", name, note and "Alle gespeicherten".
- A unit or shared route opens on a **route page**: eyebrow back to "Routen" (to the planner for a
  code); the name as title with its kind as a chip and the unit badge; a left column with the facts
  (unit, contributor, note, ships, snapshot time; or code, shared at and "Eingefrorene Kopie ohne
  Notiz und ohne Namen") and the request as read-only one-line summaries; foot "Im Planer
  bearbeiten". The route page carries no edit control.
- In the planner a unit or shared route keeps a source bar with "Zur Routenseite".
- On phones the route page's left column sits above the result.

**Acceptance**

- [x] "Im Planer bearbeiten" opens a working state whose source is the route.

**Enforced by:** `:frontend:testRouteStoredPageJs`

#### REQ-TRADE-109 — An opened route's result shows its deviation view

- A status "Fracht auf den n Stopps neu geplant · schnelle Spur · Datenstand <time>" says what
  happens to the snapshot: "jetzt auf diesem Stand" (saved), "nichts zurückgeschrieben" (unit),
  "verglichen mit dem Stand beim Teilen" (shared).
- Three tiles Gewinn, Dauer and Pro Stunde: the new value, "vorher" and the change absolute and in
  percent, green when better. A figure that is unknown now or was before shows no change.
- A deviation box: "Harte Abweichungen" in the danger tint, "Preise ab 10 % geändert" in the
  warning tint, "Hinweise"; "Keine Abweichungen" in the success tint.
- In the timeline a stop with a hard deviation has a danger frame; a cargo line shows "vorher
  <price> · ±n %" (bold in the warning tint from 10 %) and "vorher <SCU>"; a removed line is struck
  through with its reason, a new one reads "neu im Plan", an expired price "abgelaufen".

**Acceptance**

- [x] Each deviation kind lands in its group of the box and on its timeline line.

#### REQ-TRADE-110 — An opened route's actions follow its source

- **Saved:** CTA Losfliegen, Teilen, Für Einheit, "Mit diesen Einstellungen neu suchen" and "Mit
  festen Stopps optimieren", which works like "Rest optimieren" (REQ-TRADE-058) and is disabled for
  the same reasons; after an edit CTA "Gespeicherte Route aktualisieren" and "Als neue speichern".
- **Unit:** CTA Losfliegen, "Als meine Route speichern", "Mit meinem Schiff berechnen", "Im Planer
  bearbeiten" and Teilen; after an edit CTA "Einheitsroute aktualisieren" for whoever may manage the
  entry, "Als neue Einheitsroute speichern" and "Als meine Route speichern" for everyone.
- **Shared:** CTA "Als meine Route speichern", Losfliegen, "Im Planer bearbeiten", "Mit meinem
  Schiff berechnen" and Für Einheit; after an edit only "Als meine Route speichern".
- "Losfliegen" stays after an edit and flies the current step (REQ-TRADE-134). A mission route opened in
  the planner is not flown from there but from its mission (REQ-TRADE-162).
- "Mit meinem Schiff berechnen" opens the planner with the ship group open.

**Acceptance**

- [x] Each source shows exactly the actions of the viewer's right, before and after an edit.

**Enforced by:** `:frontend:testRouteSourceJs`

#### REQ-TRADE-111 — Dialogs save, rename, share, open a code and copy into a unit or mission

- **Speichern:** the name prefilled (REQ-TRADE-079), a private note, "n von 50 Plätzen".
- **Umbenennen:** name and note, with the hint that only the label changes.
- **Teilen:** the frozen-copy hint (no note, no sharer name, hangar ships become types), the
  editable name, then the code in three groups, the link, "Link kopieren" and CTA "Code kopieren";
  "Teilen widerrufen" as a quiet danger action.
- **Code öffnen:** one code field, CTA "Öffnen".
- **Für Einheit:** the unit (membership or reach, "n von 100", fixed later), name and a note the
  unit sees, with the hint that the unit gets an independent copy with ship types and the member
  stays shown as contributor.
- **Route hinzufügen** (mission): from saved routes, unit routes, a share code or a new search for
  the fleet, with the hint that the mission gets an independent copy with the source's stop times.
- A route goes to a mission on the order the member was shown when the dialog opened, from the planner
  and from the mission alike. When that changed meanwhile, nothing is stored: the dialog keeps the
  texts, names in a line of its own every route that is new since it opened, and can be sent again,
  so a second press after a lost answer never stores a route twice unseen. The planner's dialog also
  shows today's "n von 10". When the dialog is closed by then, a message says that the route was not
  added.
- No connection, a timeout and every 5xx, a 503 included, are a **lost answer**: the message says that
  nobody knows whether the write worked, and never that nothing changed. This holds for every write of
  the route tool. The message stands in a line of the dialog or, without a dialog, of the page, which
  the maintenance mode does not mute (REQ-FE-040). The line of the page comes to the middle of the
  window as far as the page scrolls, clear of the banner of that mode.
- After a lost answer the page reads whether what was sent holds: the route, the share or the report is
  gone; the name, the note, the order, the stop times or the switch is the sent one; the report of
  today has the sent value; the stopped search ended. Then the write ends like an answered one. The
  reset of ratings has nothing to compare; the page draws the ratings of today.
- The new content of a stored route counts only with a newer version, however much the old one looks
  like it. For a saved route the stop sequence and the figures, including expected and cautious
  profit, must match. A missing cautious profit on an older route equals its expected profit. For a mission
  route the stops with their jobs, the ship types and, for each ship, the unit, the starting capital,
  the reserve and the drive must be as well, and so must the stop times. Several members may change a
  unit route and its list does not tell who did, so its update stays open and the page keeps the
  version it knows.
- A `404` or `409` is a refusal and is told as one. It is read after only when an earlier request for
  the same change got no answer, and only for a stale version or a missing object, because then the
  earlier request may have done the work.
- A `409 PESSIMISTIC_LOCK` is no stale version: another write holds the entry, nothing was saved, and
  the same press may work a moment later. The page tells it as a refusal, keeps what was typed and
  neither reads nor asks to reload (REQ-FE-003, ADR-0012 Amendment 1).
- A refusal with `Retry-After` says once when to try again, on every page of the route tool, the
  settings page included: in seconds, from two minutes on in minutes. The time stands in place of the
  server's "shortly" or "later". A `503` with a problem code of the route tool, such as a full queue,
  refuses an edit of a flight; it is no lost answer.
- A 404 TRADE_ROUTES_DISABLED tells nothing about a route or a computation: the page does not call
  either gone. It goes on asking for a running computation however long the tool is off, with pauses
  that grow from 2 to 30 seconds, and says that the tool is switched off: in the status line, in the
  dialog that waits, or in the line of the page while a fleet is applied. Once the tool answers, the
  computation shows as it is then.
- A dialog that adds a route to a mission, a unit or the saved routes, or shares one, reads that list
  after a lost answer, also when it is closed by then. A new route is the member's when its name, its
  note and its content are the sent ones. The content is the stop sequence and the figures a list
  shows, in a mission also the stops with their jobs and the ship types when the page computed the
  route; a peer's mission route that equals it in all of that counts as well. Any other new route is
  named, and the dialog keeps its texts. On a list the page could not read before, and for a route
  added by its share code, a new route is only named. Before a list without an order version takes the
  route again, the dialog reads it and names what is new.
- An answer that comes after its dialog was closed or opened anew changes nothing in the dialog. It
  makes the stored copy the source of the shown route, or closes the mission's search, only while the
  route it was made from still shows.
- Deleting, revoking and removing from a mission use the confirm dialog that names the consequence:
  shares stay; code and link stop at once while recipients' copies stay; the route leaves the
  briefing.

**Acceptance**

- [x] Each dialog's limit counter matches the stored count.
- [x] Each confirmation names its consequence.
- [x] A route sent on an older order of the mission is not stored, and the texts stay.
- [x] A write without an answer says that its outcome is unknown.
- [x] The maintenance mode mutes no message about a lost answer.
- [x] A write whose answer is lost counts as done once a read shows what was sent, and only then.
- [x] A route that differs from the sent one in its content is named and never taken for it.
- [x] An update that was not stored is never told as stored because the route looked like it before.
- [x] A refusal is told as one unless an earlier request for the same change got no answer.
- [x] While the route tool is off, the page calls no route and no computation gone.
- [x] A late answer changes no other opening of its dialog and no other route or search.

**Enforced by:** `:frontend:testRoutePlannerJs`, `:frontend:testRouteListPagesJs`,
`:frontend:testMissionRoutesPageJs`, `:frontend:testRouteStoredPageJs`,
`:frontend:testRouteWriteJs`, `:frontend:testRouteJobJs`, `TradeRoutesE2eTest`

#### REQ-TRADE-112 — A mission tab "Routen" holds the mission's routes in order

- A tab "Routen n" after "Finanzen & Auszahlung"; head "Routen des Einsatzes", "n von 10" and the
  note that the stored plan is the briefing; for a mission manager "Route hinzufügen".
- A **route tile**: order number, name, stop sequence, the fleet as unit badges with ships, Gewinn
  with the cautious one, Dauer and aUEC/h of the stored plan, markers ("Preis geändert −n %", "Flotte
  geändert", "keine
  Flotte gewählt"); for managers ↑ and ↓; "Plan anzeigen".
- **Expanded:** the stored plan and the recomputation as two tabs with the tiles and the deviation
  box,
  "Route aktualisieren" for managers and the note that a manager decides for everyone else; the
  route fleet as a table of all mission units (checkbox, unit, hangar ship with its owner or the
  type, starting capital, reserve, drive; a unit that cannot be selected greyed with its reason; a
  "Flotte geändert" or "Keine Flotte gewählt" line); "Stoppzeiten dieser Route", collapsible,
  editable for managers; one button "Flotte und Stoppzeiten übernehmen" for both; the flight action
  of REQ-TRADE-162 ("Losfliegen
  (mein Teil)" for a fleet crew or manager), "Als meine Route speichern", Für Einheit and Teilen;
  the key figures, the per-ship table and the timeline with per-ship lists; for managers "Im Planer bearbeiten", "Für die Flotte
  optimieren" and "Aus dem Einsatz entfernen".
- Besides the fleet table and the stop times the plan carries no edit control.
- Of several plans, searches, dialogs or pages asked for while the page still reads, only the last one
  opens, and that once; a dialog that needs no read, an edit, another route of the result and a removal
  count as the later press as well. A plan or a search that was closed meanwhile starts no job and opens
  no dialog, and a read whose press no longer counts fails without a message. The planner and the page
  of a stored route do the same.
- A dialog stores the route that showed when it was asked for. When the job of that route expired, its
  cargo is planned anew first; every press on this route shares that renewal, and none on another one
  does. When another result took the place of the route by then, when an edit gave it other stops, or when
  another route of the result is being computed, a message says so and nothing opens, whichever answer
  came first. The dialog names the route and the stored route as they were at the press.
- Writing back ("Aktualisieren", "Übernehmen") runs beside a waiting press, but not once its plan was
  closed. An expired route that no longer shows is not written, and a message says so. A refusal asks what
  to do with the updated route. When another one shows by then, a message says that nothing was updated and nothing opens; while
  another dialog is open it is a message, too, and the next "Aktualisieren" asks.
- "Erneut versuchen" does the whole of what the status line is about: a refused search or build takes the
  place of the opened route as its first press would have, and a refused edit is tried on the route it was
  for, or a message says that this route is gone.
- A computed route is stored for the fleet, on the version of the plan and with the changes of the form it
  was computed for. Beside a search that is still asked for or was refused, the route of today stays the one
  of today. Storing a plan leaves a search that was asked for since the press on the page. A route that
  is not the stored plan keeps the name of its tab and its ships when another fleet is stored. When
  every search asked for while the plan was still being read is refused, the route of today is computed
  after all.
- A dialog that marks, replans, extends or settles the shown route belongs to that route, and a report
  goes to the terminal the dialog names. When another plan or another route of the result shows by the
  time of a press in it, or when the ways it offers arrive, the dialog closes, a message says so and
  nothing is sent. The answer to a dialog that was closed changes no later opening, the answers chosen in
  it included, and opens no page.
- An edit that still runs when another result takes the place of its route ends with the same message.
- About a route the manager took out of the mission, a plan that is still being stored or computed says
  nothing any more. A removal that fails leaves the messages as they are.
- A refresh or another order leaves the opened plan, the field in use and what is typed on the page.
  When the page itself stores a plan, what the plan does not hold (stop times beside an adopted
  search, a value typed meanwhile, the chosen fixed stops) stays an unsaved change of the new plan.
  After a change by somebody else the unsaved changes stay too, but the form says that they are based
  on the old plan and stores none of them until the manager shows the new one.

**Acceptance**

- [x] A reader who does not manage the mission sees no write control.
- [x] A price sync or a peer's reorder takes neither the focus nor a typed value from the opened plan.
- [x] Storing the route of today or a fleet loses nothing the manager typed and did not store.
- [x] A value that is stored while its field has the focus stays there and is stored again as it is.
- [x] Two presses before the page has read open one plan, one search or one dialog.
- [x] However presses and answers follow each other, only the last press opens something, and once.
- [x] The dialog stores the route the press meant, from a job that has not expired as far as the page
  knows. Otherwise a message says why none opens.
- [x] However edits, searches and answers follow each other, a dialog acts for the route and the terminal
  it was opened for, or a message says that the route is gone.
- [x] A search and a better order lock every edit control from the press on, each time, and an edit whose
  route a result replaces is not lost without a word.
- [x] An update that is refused once another route shows asks nothing and stores nothing.
- [x] However searches, plans and answers follow each other, a plan is stored for the fleet and the version
  its route was computed for.
- [x] A build that is tried again after a refusal never replaces the opened route.
- [x] Storing or computing the plan of a route that was removed meanwhile ends without a message.

**Enforced by:** `:frontend:testMissionRoutesJs`, `:frontend:testMissionRoutesPageJs`,
`:frontend:testRouteLastPressJs`, `:frontend:testRouteEditDialogsJs`,
`:frontend:testMissionRouteRunsJs`, `MissionRoutesTabRenderTest`

#### REQ-TRADE-113 — A crew's part is a card above the mission's routes

A card "Dein Teil · <unit> <ship>" above the routes shows, per route in mission order, the stops
with what the own ship buys and sells and "Losfliegen"; the transfer legs ("Leerflug A → B · ≈ n min
· n Gm"); the chain's total and the note that the chain is not optimised. The own ship is
highlighted in the plans.

- The **own ship** is that of a unit the member flies, by the rule of the write (REQ-TRADE-137):
  whoever is responsible for the unit, without an entry the ship's owner, and its crew
  (`ships[].aboard`, `units[].aboard`). An owner whose unit names somebody else has no card for it.
- The rule decides neither what a reader sees of a ship (REQ-TRADE-104) nor who is told of a new
  plan (REQ-TRADE-176); there the owner stays included.

**Acceptance**

- [x] A crew member in two fleets sees both routes in order with the transfer leg between them.
- [x] The own ship is the same for the card and for the write, with and without a responsible
  member. *`MissionFlyersTest`.*
- [x] The card offers the flight action of its route and opens the flight on the ship of its unit.
  *`mission-flight.test.mjs`.*

**Enforced by:** `:frontend:testMissionRoutesJs`, `RouteChainsTest`, `MissionFlyersTest`

#### REQ-TRADE-114 — The route pages fit a phone

Up to 768 px the lists stack as list tables, and the route page, the mission tiles and the crew card
go to one column.

**Acceptance**

- [x] Each page of this section renders on a 360 px phone without sideways scrolling.

**Enforced by:** `TradeRoutesE2eTest`

### Stop ratings

Members rate what they meet at a stop: how dangerous a place is, how often a terminal's kiosk
fails, and whether the stock or demand UEX shows was really there. The decision is
[ADR-0478](../adr/0478-stop-ratings-are-anonymous-per-visit-reports-one-member-one-vote-decayed-by-half-life-organisation-wide.md).
Who may report and reset (REQ-TRADE-166), the audit of the reset and the cleanup (REQ-TRADE-170,
REQ-TRADE-175), the metrics (REQ-TRADE-177) and the live-sync rooms (REQ-TRADE-183, REQ-TRADE-186)
follow below; the exchange contract reports under the same rules (REQ-TXCH-017 of the exchange
spec).

#### REQ-TRADE-115 — Three scales rate a place, a terminal and a commodity on one side

| Scale | Rates | Values |
| --- | --- | --- |
| **Gefahr** (danger) | a place (REQ-TRADE-116); every commodity terminal of the place shares it | 1 sicher · 2 gering · 3 mittel · 4 hoch · 5 sehr hoch |
| **Bugs** | a commodity terminal | 1 funktioniert · 2 seltene Probleme · 3 häufige Probleme · 4 meist Probleme · 5 unbenutzbar |
| **Verfügbarkeit** (availability) | one commodity at one terminal on one side: the stock on the buy side, the demand on the sell side | wie angezeigt oder mehr · weniger als angezeigt · nichts da |

- The bug scale is named "Bugs" in both languages. The warning-commodity reason for UEX's
  `is_buggy` (REQ-TRADE-025) reads "Fehlerhafte Ware" / "Faulty commodity", so the two never read
  alike.
- Availability is reported only for a side the terminal trades (its grade is not 0).

**Acceptance**

- [x] A report outside its scale's values, or availability on an untraded side, is refused with
  `400`.
- [x] The `is_buggy` reason and the bug scale carry different labels in both bundles.

**Enforced by:** `StopRatingsControllerTest`, `StopRatingServiceTest`, `:frontend:testRouteRatingsJs`

#### REQ-TRADE-116 — A place is the starmap object of a terminal's station, city, outpost or POI

- A terminal's **place** is a starmap object (REQ-P4K-035): the terminal's own starmap link, else
  the link of its UEX space station, city, outpost or POI, nearest first. A star system, planet,
  moon or orbit is never a place, so the danger of one station never spreads over a whole body.
- A terminal without such a link has **no place**: it shows "Ort nicht verknüpft" instead of a
  danger rating, takes no danger report, and no danger threshold excludes it. An admin's starmap
  link (REQ-P4K-035) gives it one.
- Danger reports belong to the place, not the terminal: a relinked terminal shows its new place's
  danger.

**Acceptance**

- [x] Two terminals of one station show one danger aggregate.
- [x] A terminal whose station is unlinked shows "Ort nicht verknüpft" and stays in a route with a
  danger threshold.

**Enforced by:** `StoredTradeCatalogueIntegrationTest`, `TerminalRulesTest`,
`:frontend:testRouteRatingsJs` · **Code:** `TerminalPlaceObjects.placeByTerminal`

#### REQ-TRADE-117 — A rating report is one member's observation on one visit

- A **rating report** holds the object, the scale, the value, the member, the time and the
  **origin** (web, app or the exchange client's id). It carries no route context and no free text.
  No surface shows the origin; it finds the reports of a misbehaving client.
- A member reports the same object and scale as often as they visit. A second report of the same
  member on the same object, scale and side on the same **UTC calendar day** replaces the first: an
  upsert on that key, so two concurrent reports of one member end as one row. What the replaced report
  counted at the last full hour goes on counting until the next one (REQ-TRADE-127).
- A member reports at most 60 times an hour, on the web and through clients together
  (`traderoute.ratings.report-budget`); beyond it `429` with `Retry-After`. A report that is refused,
  for example for an unknown object, counts against that budget as well. A client's report also takes
  a unit of the exchange write quota.
- `basetool_traderoute_stop_reports_total{scale,outcome}` counts the reports of the web and of the
  clients, `scale` = `danger`, `bugs`, `availability`, `outcome` = `stored` (a replacement included,
  counted once its transaction has committed), `budget` (refused by the hourly budget); every pair
  exists at zero. A report that is refused as invalid or could not be stored is not counted.
- Reports go with the account (`ON DELETE CASCADE` to `app_user`, REQ-DATA-008) and with their
  object: a deleted place, terminal or commodity takes its reports with it. A hidden terminal keeps
  its reports until they end.

**Acceptance**

- [x] A second report on the same UTC day replaces the first; one on the next UTC day adds a row.
- [x] The 61st report within an hour answers `429`.
- [x] A client's reports and those of the web use up the same hour.
- [x] Deleting a member deletes their reports.

**Enforced by:** `StopRatingServiceTest`, `StopRatingTransactionTest`

#### REQ-TRADE-118 — Ratings are one organisation-wide pool, anonymous to everyone

- One pool across all org units; there is no unit view and no rating scope in the result cache
  fingerprint (REQ-TRADE-040).
- Other members, officers and admins see only aggregates, and those only from the minimum number of
  members on (REQ-TRADE-125); an admin sees no more than any other member. No read returns another
  member's report or member id; the member id is kept for the weighting and the member's own list.
- A report's age shows in whole days ("heute", "vor 2 Tagen"), so a visit's time cannot be read off
  the newest report.

**Acceptance**

- [x] No response of the rating reads, the stop ratings page or the route result holds a member id
  or a single foreign report.
- [x] Two members of different org units see the same aggregate.

**Enforced by:** `StopRatingsControllerTest`, `StopRatingServiceTest`

#### REQ-TRADE-119 — A member lists their counting reports and deletes single ones

- "Meine Meldungen" lists the member's **counting** reports (REQ-TRADE-121, -122): object, when,
  scale, value, how much it still weighs and until when it counts. Only the member sees the list.
- The member deletes a single report after a confirmation; there is no editing. A new report on the
  same day replaces the old one, as the list's hint says.

**Acceptance**

- [x] A member cannot read or delete another member's report; a foreign id answers `404`.
- [x] A report that stopped counting is gone from the list.

**Enforced by:** `StopRatingServiceTest`, `StopRatingsControllerTest`

#### REQ-TRADE-120 — An admin resets all reports of one object on one scale

- The admin reset deletes every report of one object on one scale (for availability: one commodity
  on one side at one terminal), e.g. after a hotfix or a rebuild of a place. Nobody learns who
  reported; the page says that the reports are deleted, without their number.
- **The number of removed reports is told only when at least three members had made them** (the
  minimum of REQ-TRADE-125 for a value). Otherwise neither the endpoint's answer nor the activity log
  names one: the answer holds `null`, and the log entry says only that the object was reset. The
  members are counted from the reports the reset deletes, in its transaction.
- **Every reset is in the activity log, also one that finds no report.** An entry without a number
  therefore stands for no, one or two members.
- It sits on the place page (REQ-TRADE-129) behind the confirm dialog that names the consequence.
  The aggregate is gone with the next read (REQ-TRADE-125).
- A reset also reaches an object that has left the catalogue.
- The open list "Meine Meldungen" of each member who loses a report follows without a reload.

**Acceptance**

- [x] A reset removes exactly the reports of its object and scale.
- [x] A reset leaves the same answer and the same log entry, both without a number, whether no, one
  or two members had reported; with three members both hold the number. *`StopRatingServiceTest`,
  `StopRatingsControllerTest`.*
- [x] A reset tells each member whose list loses a report, once, and nobody else.
- [x] A non-admin sees no reset and is refused by the backend.

**Enforced by:** `StopRatingServiceTest`, `StopRatingsControllerTest`,
`TradeRoutePageRenderTest`

### Rating aggregate

#### REQ-TRADE-121 — A report weighs less with age by its scale's half-life

- A report weighs `0.5^(age / half-life)`, its age counted from its report time to the aggregate's
  build. Half-lives: danger 14 days, bugs 30 days, availability 7 days
  (`traderoute.ratings.half-life.danger`, `.bugs`, `.availability`).
- After 4 half-lives (`traderoute.ratings.lifetime-half-lives`; weight below 1/16: danger 56, bugs
  120, availability 28 days) a report stops counting.

**Acceptance**

- [x] A danger report 14 days old weighs half of a new one; one 57 days old does not count.

**Enforced by:** `RatingLifeTest`

#### REQ-TRADE-122 — A patch change ends bug and availability reports, not danger

- Bug and availability reports made before the live time (REQ-PATCH-003) of the latest patch
  change whose live time has passed stop counting from that moment. A patch rebuilds kiosks and
  restocks; a place's danger outlasts it and only decays.

**Acceptance**

- [x] After a patch change goes live, a bug report from before it no longer counts; a danger report
  from before it still does.

**Enforced by:** `RatingLifeTest`, `StopRatingServiceTest`

#### REQ-TRADE-123 — A daily job deletes the reports that stopped counting

- `stop_rating_cleanup`, a daily `ScheduledJob`, deletes the reports past their lifetime and the
  bug and availability reports ended by a patch change, and counts each kind. It runs whatever the
  tool switch, so the pool is clean when the tool is switched on.

**Acceptance**

- [x] A run deletes exactly the reports that stopped counting and reports both counts.

**Enforced by:** `StopRatingServiceTest`

#### REQ-TRADE-124 — One member, one vote

- A member's value on an object and scale is the decay-weighted mean of their counting reports.
- The member weighs with the weight of their newest counting report.
- The aggregate is the weighted mean of the members' values; its **member count** is the number of
  members with a counting report.
- The distribution spreads each member's weight over the values of their counting reports in
  proportion to the reports' weights.
- Availability maps "wie angezeigt oder mehr" to 100, "weniger" to 50 and "nichts da" to 0; its
  aggregate is the **reliability** in percent.
- A merge of two accounts keeps one report per object, scale and day. When a member reports an object
  in the moment their account is merged, the database can refuse one of the two with `409`
  (`PESSIMISTIC_LOCK`) and rolls it back whole; it can be repeated. There is no automatic retry.

**Acceptance**

- [x] Ten reports of one member and one report of another weigh alike when their newest reports are
  equally old.
- [x] A member's shares in the distribution sum to the member's weight.

**Enforced by:** `RatingAggregationTest`

#### REQ-TRADE-125 — Below the minimum count there is no aggregate, anywhere and for nobody

- An aggregate needs **three** members with a counting report, on every scale
  (`traderoute.ratings.min-members.value`, never below 3). Below it no answer gives the mean, the
  distribution, the member count or the age: not the web pages, not the Exchange API, not a job's
  routes and candidates, not a stored copy (saved, shared, unit and mission routes, flights and their
  history), and not the data export, which leaves the aggregates out of the member's routes.
- Its **distribution** needs **five** (`traderoute.ratings.min-members.distribution`, never below 5).
  With three or four members the same answers give the mean, the member count and the age, and the
  distribution is `null`; the web pages say from how many members on it is shown.
- **"Too few" and "none" are one state:** the aggregate is absent. Told apart, "too few" would state
  that one or two members reported, and a member who reported it themselves would learn whether
  anybody else did. An admin's reset does not tell them apart either (REQ-TRADE-120).
- **The counts are read anew with every answer.** An aggregate is given only while the object still
  has enough members with a counting report (REQ-TRADE-121, -122) and the aggregate itself was made
  of as many; the same holds for its distribution. A deletion, an admin reset, a lapse of time, a
  patch change or a deleted account therefore takes it out of every answer, stored copies included,
  with the next read. The violation of a danger or bugs threshold (REQ-TRADE-128) goes with the
  aggregate that caused it.
- **The planner knows no value below the minimum.** The data version holds no such aggregate, so
  nothing is excluded, weighed or marked by it. It follows a lost member with the next build, which
  is due after a quarter of an hour at the latest (REQ-TRADE-127).
- **Two traces last a little longer than the value.** What a threshold decided with it stays until
  the next build, and in a computed job as long as that can be read: the exclusion, the order of
  the candidates and the mark `FILTERED_OUT`. It tells at most that the value was beyond the
  reader's own threshold, never the value. And a repeated Exchange write under the same
  `Idempotency-Key` gets its first answer again for up to an hour (REQ-XCH-020), with the aggregate
  it held; only the client and member who already had it get it.
- A member always sees their own reports.

**Acceptance**

- [x] With enough members the pages and the Exchange answers show the aggregates of a rated stop.
  *`RatingDisclosureIntegrationTest`, `ExchangeRatingDisclosureTest`.*
- [x] One member less, by deletion, reset, expiry or account deletion, and none of them shows one, to
  a member or an admin.
  *`RatingDisclosureIntegrationTest`, `ExchangeRatingDisclosureTest`, `RatingDisclosureAdviceTest`.*
- [x] On every scale the third member brings the aggregate and the fifth its distribution.
  *`RatingAggregationTest`.*
- [x] With one of five members gone every page and Exchange answer keeps the value and has no
  distribution. *`RatingDisclosureIntegrationTest`, `ExchangeRatingDisclosureTest`.*
- [x] The application does not start with fewer than three members for a value or fewer than five
  for a distribution. *`TradeRoutePropertiesTest`.*
- [x] Two members' danger reports make no aggregate and exclude nothing.
  *`RatingAggregationTest`, `TerminalRulesTest`.*
- [x] The member who reported still reads their own reports. *`RatingDisclosureIntegrationTest`.*
- [x] The data export of a stored route holds no aggregate. *`DataExportEndStateTest`.*

**Enforced by:** `RatingAggregationTest`, `StopRatingServiceTest`, `RatingDisclosureTest`,
`RatingDisclosureAdviceTest`, `RatingDisclosureIntegrationTest`, `ExchangeRatingDisclosureTest`,
`TerminalRulesTest`, `TradeRoutePropertiesTest`, `DataExportEndStateTest`,
`:frontend:testRouteRatingsJs`

#### REQ-TRADE-126 — Danger and bugs show a mean; availability a reliability

- Danger and bugs: the mean with one decimal, the member count and the age of the newest report
  ("3,4 · 5 Mitglieder · vor 2 Tagen"); the detail shows the distribution over the five steps in
  whole percent, from five members on (REQ-TRADE-125).
- Availability: the reliability in percent with the member count and age; the detail shows the
  three shares as a stacked bar, in whole percent, from five members on.

**Acceptance**

- [x] The shown mean, count and age match the aggregate of the data version.

**Enforced by:** `RatingAggregationTest`, `RouteDescriberTest`

#### REQ-TRADE-127 — Aggregates are built hourly into the data version

- The aggregates stand for the last full hour, so every replica gets the same ones, and belong to
  the data version (REQ-TRADE-043), so routes, the stop ratings page and the result cache see the same
  values. A build follows within a quarter of an hour, so a report enters them after about 1 h 16 min
  at the latest.
- A report that replaces one of the same day enters at the next full hour. Until then the value that
  counted at the last one stays in place with its time, so a correction takes no vote away.
- A member's own new report shows at once beside the aggregate as "deine Meldung"; it enters the
  aggregate with the next build. A route result carries the aggregates of its data version at every
  stop and trade, as far as they may still be shown (REQ-TRADE-125).

**Acceptance**

- [x] A new report changes no aggregate before the next build and shows at once as "deine Meldung".
- [x] Correcting a report on the same day leaves the aggregates of the hour as they are, member count
  included.

**Enforced by:** `StopRatingServiceTest`, `RouteDataKeeperTest`

#### REQ-TRADE-128 — Rating thresholds exclude by place, terminal or commodity side

- "Höchstens Gefahr X" and "höchstens Bugs Y" from 1 to 4.5 in half steps, compared with the mean
  **as shown**, rounded to one decimal;
  "mindestens Verfügbarkeit Z" from 10 % to 90 % in steps of 10 %. All off by default (REQ-TRADE-026).
- An object below the minimum count has no aggregate (REQ-TRADE-125), so no threshold excludes it.
- Danger excludes every terminal of the place, bugs the terminal, availability that commodity on
  that side at that terminal; the terminal stays for its other offers.

**Acceptance**

- [x] A danger threshold of 3 excludes both terminals of a place with danger 3.5 from 3 members.
- [x] An availability threshold removes only the one commodity side, not the terminal.
- [x] The form offers exactly the limits a request may name.

**Enforced by:** `TerminalRulesTest`, `RouteMarketTest`, `RouteChoicesTest`,
`:frontend:testRouteFormJs`

### Rating surfaces

#### REQ-TRADE-129 — The stop ratings page lists places and holds a page per place

- Navigation group "Handel", page "Stoppbewertungen" with the tabs "Orte n" and "Meine Meldungen n".
- **Orte:** toggles for system and location kind; a list table sortable by place, danger and bugs;
  a row is the place (kind · body · system) with its danger aggregate and its terminals with their
  bug aggregates, and opens the place page. A hint line on anonymity, the half-lives, one vote per
  member and from how many members on a value and its distribution show.
- **Place page:** eyebrow back to "Stoppbewertungen", the place as title, a facts bar (kind,
  body · system, armistice, monitored). A card "Gefahr am Ort": the aggregate, "Gefahr melden", the
  member's last report and the distribution as bars. A card per commodity terminal: its bug
  aggregate, "Bugs melden", the distribution, and per commodity and side the reliability, the
  stacked bar, members, age and "Melden"; "Verfügbarkeit melden". Every commodity and side the
  terminal trades has its line. The lines that carry a value or a report of the member stand in the
  card; the others stand in a closed fold "Alle Waren (n)", n being all lines of the terminal. A
  terminal without such a line says "Noch zu wenige Meldungen" above the fold. "Verfügbarkeit melden"
  stands outside the fold and offers every commodity and side. Admins get "Zurücksetzen" per object
  and scale that shows a value (REQ-TRADE-120).
- **With a value but without its distribution** (REQ-TRADE-125) the place page shows "Verteilung ab 5
  Mitgliedern" in the place of the bars.
- **Below the minimum count** (REQ-TRADE-125) the danger and the bugs of a stop, the list of places
  and the place page show the one text "Noch zu wenige Meldungen", without a value, a count or a
  distribution. A suggestion shows "?" with that text for a screen reader. A cargo line and the
  terminal search leave the rating out. All of it is the same without any report, so nobody can read
  off that somebody reported.
- **Fold:** an open fold stays open when new data swaps the page in place, and the focus stays at
  its line. A line the member reports moves out of the fold and takes the focus with it.
- **Meine Meldungen:** the list of REQ-TRADE-119 with "Löschen" per row.
- A new data version swaps the aggregates in place; the page does not reload.

**Acceptance**

- [x] Sorting by danger puts places without a value last.
- [x] A report from the place page shows at once as "deine Meldung" without a reload.
- [x] A terminal's card lists every commodity side it trades, each with "Melden".
- [x] A line without a value or an own report stands in the fold, whose count names every line of the
  terminal; with one it stands outside, and an open fold and the focus survive the change.
- [x] An object below the minimum count shows "Noch zu wenige Meldungen" and no figure.

**Enforced by:** `:frontend:testRouteRatingsJs`, `:frontend:testRouteListPagesJs`,
`TradeRoutePageRenderTest`

#### REQ-TRADE-130 — The report dialog offers the scales of what is reported

- **"Melden"** on the place page: the scale's steps; for availability the commodity and the side
  ("Kauf · Bestand", "Verkauf · Nachfrage").
- **"Stopp bewerten"** at a route stop: the place's danger (five labelled steps), the terminal's
  bugs (five) and the availability of each planned commodity on its side (three), each optional;
  the anonymity hint; CTA "Melden" sends one report per filled scale.
- The sold-out and no-demand mark (REQ-TRADE-059) offers "Melden: nichts da / weniger", prefilled
  for that commodity and side; only the member's click sends it. The mark itself stays unshared.
- After every report the page says that it was saved and that the shared value is to be seen once
  enough members have reported, in the same words whether or not a value shows.

**Acceptance**

- [x] "Stopp bewerten" with two scales filled sends two reports.
- [x] Setting a mark sends nothing until the member clicks the offer.
- [x] The confirmation of a report says when the shared value shows.

**Enforced by:** `:frontend:testRouteRatingsJs`, `:frontend:testRoutePlannerJs`

#### REQ-TRADE-131 — Every route stop and the terminal picker show the ratings

- Every route stop in every route view (planner, saved, unit, shared and mission route, running
  flight) shows the place's danger, the terminal's bugs and the availability of each planned commodity
  on its side, with "Bewerten" and "Alle Bewertungen" (to the place page); a mission's stored plan
  shows the same ratings and carries "Bewerten" only (REQ-TRADE-112). A stop shows the value, the
  members and the age; the distribution stands on the place page only. The routes of a mission that is
  over show none of this (REQ-TRADE-197).
- A stored route that is shown without being computed anew, a mission's stored plan or one that is
  "nicht berechenbar", carries **today's** ratings, not those it was stored with. What its stops
  break of the request by danger and bugs is judged with them; every other violation stays as stored.
- A route view, an open flight included, reads the ratings again once its connection is back and when
  the member reports from another page or device. An open flight also does so with each new version of
  the data.
- Of the ratings a route came with and those the page read, the set counts whose request began last, as
  a whole: a missing aggregate as much as a shown one, and an equal value of a later request is a later
  answer. The page numbers its requests for that, and all its views share what was read. A computed
  route has the number of the request that started its job, which stays the same when the member goes
  back to it by an undo, another route of the result or another tab. A route from before the page was
  opened is older than every read. The version of the data tells equal data only, not which is newer. This
  holds while the page holds what it read: once it dropped its ratings, as the starmap does with outdated
  ones nobody looks at, a route or flight shows its own until the next read.
- A flight carries the ratings it was planned with, so a later state of the flight that repeats them is
  no newer than its first one. Once a state misses one that the flight showed before, too few members
  stand for it: that one rating counts from the request of this state on, until the flight shows it
  again, and the others do not change. It stays so while its stop or trade is off the route. When another
  plan of the route brought the loss, as an undo does, enough members may stand for it all the same: the
  open flight, also the one on the starmap, then reads the ratings once more.
- A member the server refuses the ratings, for want of the right or while the tool is off, sees none on any
  view of the page: neither what was read nor what a route or flight brought that was asked for before the
  refusal came. What the server sends after it shows again.
- In a mission's stored plan a violation of a rating limit may be missing until the next new version of
  the data, as the plan does not carry the limits it is judged by.
- The terminal picker of the request (forced and excluded terminals, REQ-TRADE-073) shows danger and
  bugs per option and links to the place page.
- The price pages under `/materials/…` stay as they are.

**Acceptance**

- [x] Each route view shows the same aggregates for one stop on one data version.
- [x] A stored plan and a route that cannot be computed show today's ratings.
- [x] A stop's violation of a rating threshold never contradicts the mean beside it.
- [x] The planner, a mission's stored plan, the route computed on today's data and an open flight drop
  an aggregate the last answer no longer holds. *`route-ratings.test.mjs`, `route-planner.test.mjs`,
  `mission-routes-page.test.mjs`, `flight-view.test.mjs`, `mission-flight.test.mjs`.*
- [x] An open flight drops an aggregate with the first read that no longer holds it, and an ended flight
  shows none. *`flight-view.test.mjs`, `flight-adjust.test.mjs`, `mission-flight.test.mjs`,
  `flight-entry.test.mjs`.*
- [x] No older route, plan or flight brings back an aggregate the last read no longer holds, not even when
  the next read fails. *`route-ratings.test.mjs`, `route-planner.test.mjs`, `mission-routes-page.test.mjs`,
  `flight-view.test.mjs`.*
- [x] A new version of the data makes an open flight read once, and a closed one never.
  *`flight-view.test.mjs`.*

**Enforced by:** `RouteDescriberTest`, `RouteReopeningTest`, `MissionRouteViewsTest`,
`:frontend:testRouteRatingsJs`, `:frontend:testMissionRoutesPageJs`

#### REQ-TRADE-132 — The rating pages fit a phone

Up to 768 px the place list stacks as a list table, the place page goes to one column, and the
report dialog's steps wrap.

**Acceptance**

- [x] The stop ratings page, the place page and the report dialog render on a 360 px phone without
  sideways scrolling.

**Enforced by:** `TradeRoutesE2eTest`

### Flights

A flight follows a route stop by stop, with its progress held on the server so that every device
and channel shows the same state. The decision is recorded in
[ADR-0479](../adr/0479-route-flights-are-server-held-copies-with-per-part-locking-and-one-shared-flight-per-mission-route.md).

#### REQ-TRADE-133 — A flight is a server-held, independent copy of a route with its progress

- A **flight** holds the request, the stops, the cargo plan per ship, the key figures and the data
  version of the route it follows, plus its **progress**: the position, the loading-job rows, the
  marks and the edits. A source changed or deleted later leaves it as it is. It keeps no comparison
  with the route it was edited from: those figures may come from a hangar ship or a loadout the
  flight does not name (REQ-TXCH-002).
- It remembers its **source**: the kind and the id of a saved or unit route for the write-back offers
  (REQ-TRADE-148). For the head (REQ-TRADE-155) it keeps a copy only of the name of the member's own
  saved route, as it was at the start. A unit or mission route's name is somebody else's text: it is
  read when the flight is read, and is empty when the unit route is gone or the member may no longer
  read it.
- A **personal flight** belongs to one member; a **mission flight** to one mission route
  (REQ-TRADE-136).
- A hangar ship stays a hangar ship in the flight; one deleted during the flight shows as its type,
  marked.
- **Drive, capacity and container sizes are frozen at the start** and stay when the loadout or the ship
  changes or is deleted. When the loadout changed, a hint offers to take over the new values and
  re-plan the rest; it is refused when the cargo aboard no longer fits. A refusal names its reason and
  leaves flight and hint as they are. In a mission flight REQ-TRADE-104
  decides who sees the drive and the hint.
  A ship has changed when its capacity, its container sizes,
  its drive or the drive's values differ; where the drive comes from, a reason of an estimate and the
  game version of the data are no change.
- The flown route stays within the route limit, done stops counted (REQ-TRADE-033, REQ-TRADE-064).

**Acceptance**

- [x] Changing or deleting the source of a running flight changes nothing in the flight.
  *`FlightsTest`.*
- [x] A flight started from a unit route names it as its source, shows the name the route has now and
  stores none; it shows none once the route is gone or the member may not read it. A unit route the
  member cannot read answers like none.
  *`UnitRoutesControllerTest`.*
- [x] Deleting a hangar ship of a running flight shows its type, marked, in the flight, with the
  frozen values.
  *`FlightsTest`; the view: `flight-edits.test.mjs`.*
- [x] Taking over a smaller capacity than the cargo aboard is refused and changes nothing.
  *`FlightsTest`; the reason in the view: `flight-edits.test.mjs`, `flight-store.test.mjs`.*
- [x] Another reason of an estimate with the same values gives no hint. *`FlightsTest`,
  `RouteShipValuesTest`.*

#### REQ-TRADE-134 — "Losfliegen" starts a flight from a job result or a mission route's plan

- "Losfliegen" names a readable route-job result of the member (job id and route index,
  REQ-TRADE-039), as saving does; no client sends a plan. A working state flies the result of its
  current step; a saved, unit or shared route the result of its opening re-plan. When that job has
  expired, starting first re-plans the cargo on the stops shown (REQ-TRADE-050).
- A **mission route** flies its **stored plan**, the binding briefing (REQ-TRADE-100), read by the
  server from the route, with its deviations against current data marked.
- A route with fewer than two stops cannot be flown; a route with missing forced terminals can, with
  the warning (REQ-TRADE-061).

**Acceptance**

- [x] A start with a plan in the body, or with another member's job, is refused.
  *`FlightsControllerTest`.*
- [x] A mission flight starts with the stored plan, not with a recomputation.
  *`MissionFlightsTest`.*

#### REQ-TRADE-135 — A member holds at most one personal flight

- The planner checks for a running personal flight with `GET /api/v1/trade-routes/flight`.
  An authorised read with no current flight returns `204 No Content`. The Exchange API keeps
  `404 TRADE_ROUTE_NO_FLIGHT`. Requests to change a missing flight still fail.
- "Losfliegen" while a personal flight runs asks "Laufenden Flug abbrechen?" first; confirming
  ends the running flight as abandoned and starts the new one in one request that names the running
  flight. A start without that name while one runs answers `409` and changes nothing.
- A second press on "Losfliegen" does nothing until the flight of the first one shows, also while the
  page that shows it still loads, so a double tap never asks about the flight it just started. Where no flight
  shows, a press works again at once, and 10 s after a change of the page that did not happen.
- **A start lands once.** The page or client makes an id for each start (`startId`) and sends the
  same one when it repeats the request, also with another route. While the flight with that id runs, the answer is
  that flight and nothing changes, whatever else the request says; `startedFrom` names the job and
  the route the flight was started with, so the page can tell which request landed. Once it has
  ended, the answer is `409 TRADE_ROUTE_FLIGHT_START_USED` and nothing starts, also while another
  flight runs. A request that lands late so starts no flight nobody asked for. The id counts for its
  member only and stays with the flight and its history entry.
- Accepted limit: once the history entry is gone (deleted by its member, over 90 days old or beyond
  the 100 kept), its id is forgotten, and a request that still carries it starts a flight.
- A mission flight counts towards nobody's personal flight.
- Outside missions a flight is never shared: no invitation and no code. In a personal convoy flight
  its member ticks every ship.
- A personal flight started on any channel is the same flight on every channel; each write records
  its channel (`basetool.change_source`).

**Acceptance**

- [x] A second start without naming the running flight answers `409`; naming it ends the old flight
  as abandoned and starts the new one.
  *`FlightsTest`.*
- [x] A repeated start answers its running flight unchanged, and `409` once that ended, also when two
  requests come at once or the flight ends beside the request.
  *`FlightStartIdTest`, `FlightsControllerTest`.*
- [x] A second press on "Losfliegen" while the first one starts its flight or opens it asks nothing and
  starts nothing; after a refusal, a lost answer, a "no" and a page change that did not happen it works again.
  *`flight-take-off.test.mjs`, `flight-start.test.mjs`.*
- [x] A member flying a mission flight still starts a personal flight.
  *`MissionFlightsTest`.*

#### REQ-TRADE-136 — A mission route has at most one mission flight, flown by its whole fleet

- The first "Losfliegen (mein Teil)" of a fleet crew or a mission manager starts the **mission
  flight**; a start while one runs opens the running flight instead. Every ship of the route fleet
  flies in it.
- **Its start lands once too.** The request carries a `startId` as a personal one does
  (REQ-TRADE-135), checked per mission route. While a flight runs, the answer is that flight, whoever
  started it, and `startId` in it tells the page whether it was this request. Once the flight with
  that id has ended and none runs, the answer is `409 TRADE_ROUTE_FLIGHT_START_USED`: nothing starts
  for the crew and nothing is announced. The mission and the right to fly are checked before the id,
  so a repeat after the mission ended answers its `409` and one from a member who left the fleet
  `403`.
- Accepted limit: a request that was answered with somebody else's flight leaves no trace, so a
  duplicate of it that lands after that flight ended starts one. An id goes with its ended flight,
  when the mission route is removed.
- It can start while the mission is neither `COMPLETED` nor `CANCELLED`. When the mission becomes
  either, a running mission flight ends as abandoned.
- **One convoy position** for the whole fleet: one stop sequence, each leg as long as the slowest
  ship. **Loading jobs per ship.** **Marks for all**: a terminal's remaining quantity is the
  convoy's total.
- The flight counts with the fleet it started with. A unit that later flies another hangar ship is
  marked, as a deleted hangar ship is (REQ-TRADE-133), also once the flight has forgotten that ship
  (REQ-TRADE-154).
- While a mission flight runs, "Aus dem Einsatz entfernen" on its mission route answers `409` with
  the hint to finish or abandon the flight first. A fleet or stop-time change of the mission route
  changes the stored plan, not the running flight.

**Acceptance**

- [x] Two concurrent starts of one mission route end with one running mission flight.
- [x] A repeated start shows its flight without a second announcement; one that lands after that
  flight ended answers `409`, starts nothing and announces nothing.
- [x] Cancelling the mission ends its running mission flight as abandoned.
- [x] Removing a mission route with a running mission flight answers `409` and removes nothing.

**Enforced by:** `MissionFlightsTest`

#### REQ-TRADE-137 — Fleet crews fly a mission flight, managers end it, every reader watches

- The planner's internal read of the current mission flight returns `204 No Content` when
  the reader has access and no flight is running. Access checks still apply before this answer.
- A **fleet crew** (the responsible users, without an entry the ship's owner, and the crews of the
  fleet's mission units) and every
  mission manager ticks any ship's loading jobs, sets the position, marks, edits, appends, undoes
  and finishes at the last stop.
- **Abandoning** a mission flight needs `canManageMission`.
- Writing the flight's route back into the mission route needs `canManageMission` (REQ-TRADE-148).
- Every reader of the mission (`canSeeMission`) watches the mission flight live, read-only. A
  mission member outside the fleet flies the stored plan as a personal flight ("Als eigene Kopie
  fliegen"), its hangar ships turned into types (REQ-TRADE-105).
- A ticked loading job shows who ticked it; a deleted account leaves the tick without a name
  (`ON DELETE SET NULL`).
- Who flies is asked anew at every write, and once more when an edit job stores its result; a member
  who left the crew meanwhile stores nothing. A flight of a mission the caller may not see answers
  like none.
- **Nobody holds a mission flight.** It belongs to its mission route, not to the member who started
  it. Several fliers write at the same time; the row lock on the flight puts their writes in order,
  and the locks of REQ-TRADE-143 decide each one:

  | Write | Who | Two at the same time | The later one gets |
  | --- | --- | --- | --- |
  | Start | crew, manager | one flight; a start while it runs opens it, for a reader as well | the running flight |
  | Step | crew, manager | the same step moves the convoy once | done; from another step `409` |
  | Tick, change, untick | crew, manager, for any ship | different loading jobs both succeed | on the same row `409`; refused once the convoy moved on |
  | Mark, undo, redo | crew, manager | one wins on the route counter | `409` |
  | Edit, append, take over ships | crew, manager | one wins on the route counter | an edit job ends as "Flug inzwischen geändert" (REQ-TRADE-146), any other write gets `409` |
  | Finish at the last stop | crew, manager | one end | no flight; after a route change `409` |
  | Abandon | manager | one end | no flight; after a route change `409` |
  | Write back into the mission route | manager | the flight stands still until the route is stored | `409` on a stale route counter or a stale plan version of the mission route |
  | End of the mission | whoever completes, cancels or deletes it | waits for a write or a start under way, then ends the flight | no flight; a start is refused |

- **When a flier leaves.** The flight goes on with its frozen fleet, whoever started it:

  | What happens | The flight | The member's next write | What the others see |
  | --- | --- | --- | --- |
  | Leaves the crew, still sees the mission | goes on | refused as a reader's | the same flight, their ticks with their name |
  | May no longer see the mission | goes on | answers like no flight | the same |
  | Leaves the crew, or the mission's owner and co-managers, while an edit job of theirs runs | takes nothing from the job | the job ends as "Flug inzwischen geändert" | no change |
  | Loses a role that let them manage the mission while an edit job of theirs runs | takes the job's result | refused, unless they are in the crew | the change, audited under their account |
  | Their account is deleted | goes on; a tick that waited for the deletion is refused and stores nothing | – | their ticks without a name |
  | Their account is merged into another | goes on; the surviving account takes the place in the crew. A tick stored before moves along, one that waited for the merge is refused | from the emptied account: refused, unless a role of its own still lets it manage the mission; such a tick names the emptied account | their ticks with the surviving account's name |
  | Nobody is left in the crews | goes on until a manager ends it, the mission ends or it expires (REQ-TRADE-149) | – | the same flight |

  A write that passed the check before the member left still counts; only a tick, which stores who
  made it, asks again before it ends. A role taken away can still count for a while: in a request on
  another replica, or by a change no event announces, until the cached rights run out
  (`app.security.authorities-cache.ttl`, REQ-SEC-056), and for an edit job started with it until the
  job's wait in the queue and `traderoute.jobs.deadline` (REQ-TRADE-041) are over. The audit names
  the member either way.
- **When a manager changes the mission route it came from.** The flight keeps the plan, the fleet and
  the stop times it started with:

  | What happens to the mission route | The flight | What follows |
  | --- | --- | --- |
  | New plan or stop times | goes on unchanged | a write-back on the plan version seen before answers `409`; one on the new version replaces the new plan by the flown route |
  | Other units in the fleet | goes on with the units it started with; who flies is still asked of those units | a write-back answers `409` (`TRADE_ROUTE_FLEET_CHANGED`) |
  | New name, note or place in the order | goes on unchanged | – |
  | Removal from the mission | goes on: the removal answers `409` (`TRADE_ROUTE_FLIGHT_RUNNING`) and removes nothing | possible once the flight ended; its ended flights go with it |
  | The mission is deleted | ends with the mission | goes with the mission route, its ended flights included |

- **What the others see.** Every change is announced to the mission's room (REQ-TRADE-144), and each
  page reads the flight again with its own rights: a flier can write, only a manager can abandon and
  write back, a reader watches. A drive that comes from a loadout shows only to whoever may see the
  mission's equipment (REQ-TRADE-104). A flier outside that circle gets it neither in the answer of
  an edit job, a candidate list or an alternative, nor in a copy: a saved or unit route from the flight
  then plans with the drive of the type (REQ-TRADE-105), or with the one the mission manager chose.
  They may learn that a duration is an estimate, never a reason that speaks of somebody's loadout.
- The exchange shows and changes no mission flight.

**Acceptance**

- [x] A reader outside the fleet flies the stored plan as a flight of their own, and the mission
  flight goes on untouched. *`MissionFlightsTest`.*
- [x] A reader outside the fleet who does not manage the mission is refused every flight write.
  *`MissionFlightsTest`.*
- [x] A fleet crew's abandon is refused; a mission manager's succeeds. *`MissionFlightsTest`.*
- [x] A crew member who left the fleet's units is refused the next write. *`MissionFlightsTest`.*
- [x] An exchange client gets a mission flight neither to read nor to write. *`MissionFlightsTest`.*
- [x] A flier who may not see the loadouts gets no drive of one and no reason out of it, neither from
  the flight, an edit job and an ended flight nor in a copy, also when the fleet flies another drive
  that the mission manager chose. *`MissionFlightDrivesTest`, `MissionFlightChosenDriveTest`.*
- [x] A start beside the end of its mission leaves no running flight, whichever comes first.
  *`MissionFlightsTest`.*
- [x] A first tick beside a merge of its member's account names the surviving account or is refused;
  beside a deletion it is refused. *`MissionFlightAccountLocksTest`.*
- [x] A new plan of the mission route changes nothing in the running flight. *`MissionFlightsTest`.*
- [x] The end of a mission never deadlocks beside the merge or deletion of an account that ticked in
  its flights, also when that member owns or leads the mission, nor beside a new order of its routes.
  *`MissionEndLocksTest`.*
- [x] The page draws the rights of each viewer from the flight: a reader gets no control, only a
  manager gets to abandon it and to write it back, and a change of the crew takes effect in the open view.
  *`mission-flight.test.mjs`.*
- [x] A ticked loading job names who ticked it. *`mission-flight.test.mjs`.*

**Enforced by:** `MissionFlightsTest`, `MissionFlightAccountLocksTest`, `:frontend:testMissionFlightJs`

### Flight progress

#### REQ-TRADE-138 — The position moves one step at a time, and a step already taken is done

- The **position** is the current step: a stop, or the leg after it. "Angekommen" and "Stopp
  erledigt" move one step on; "Zurück" on a leg returns to the stop just left, whose loading jobs
  become editable again.
- A step names the step it moves from and the flight's `stepCounter`, which every step raises, on or
  back, and nothing else. A step whose target is already the position answers as done and changes
  nothing; one from another step or on an older counter answers `409`. So a request that lands late
  moves nobody, also when the convoy is back at the step it names.

**Acceptance**

- [x] Two devices sending the same "Angekommen" both succeed and move the position once.
  *`FlightsTest`.*
- [x] A step repeated after the convoy went on and back answers `409` and moves nothing.
  *`FlightStepCounterTest`.*
- [x] "Zurück" on a leg makes the stop's loading jobs editable again.
  *`FlightsTest`.*

#### REQ-TRADE-139 — A loading job is ticked with an actual quantity and an optional actual price

- A **loading job** is one purchase or sale of one commodity by one ship at one stop. Its tick
  carries the **actual quantity**, prefilled with the planned one and changeable, also above the
  plan, and an optional **actual price** per SCU, prefilled with the planned price.
- A purchase is bounded by the ship's free hold and the cash at hand, a sale by that commodity's
  cargo aboard; a price is positive. An out-of-bound value is refused.
- Loading jobs are ticked and unticked at the current stop only.
- Actual quantities and prices give the **cargo aboard**, the **cash at hand** and the **earned
  profit**: the margin of the ticked sales; cargo still aboard earns nothing yet.

**Acceptance**

- [x] A sale above the commodity's cargo aboard is refused.
  *`FlightsTest`.*
- [x] The earned profit counts ticked sales only.
  *`FlightLedgerTest`.*

#### REQ-TRADE-140 — A deviating actual value re-plans the rest at once, as one step with its tick

- A tick whose actual quantity or price differs from the plan re-plans the rest (re-plan cargo,
  fast lane) with the frozen part, the cargo aboard and the cash at hand fixed, and shows the diff.
- The tick and its re-plan are one step: unticking at the stop takes both back. When another loading
  job changed since, unticking plans the rest anew instead, so that no cargo aboard loses its sale.
- A tick at a stop the convoy went back to, of which the route in force plans nothing any more, plans
  the rest anew also without a difference, so that what it loads gets a sale.
- A purchase below the plan also offers "Ausverkauft markieren" with its alternatives
  (REQ-TRADE-059).

**Acceptance**

- [x] A purchase 10 SCU below plan re-plans the later sales; unticking restores the earlier plan.
  *`FlightsTest`.*
- [x] Unticking it after another loading job was ticked keeps a sale for what that one loaded.
  *`FlightsTest`.*

#### REQ-TRADE-141 — Marks and the new-prices recheck work in a flight as flight state

- Sold-out and no-demand marks (REQ-TRADE-059) and their alternatives (REQ-TRADE-060) work at the
  current stop and after it; in a flight they are flight state and reach every device. Setting or
  lifting one keeps the plan. Goods that are aboard already get no list of other buyers; the mark
  dialog offers the re-plan and a further stop instead.
- After a price sync the flight view shows "Neue Preise – Route prüfen" (REQ-TRADE-008); a click
  re-plans the rest as an edit step (REQ-TRADE-145). The flight never changes by itself.

**Acceptance**

- [x] A mark set on one device shows on the member's other devices.
  *`flight-edits.test.mjs`.*
- [x] A price sync during a flight changes nothing until the click.
  *`FlightsTest`.*

#### REQ-TRADE-142 — A flight shows earned plus planned profit

The money line reads "Verdient + noch geplant = <total> aUEC", "vorsichtig …" under a margin, with "Ladung an
Bord: n aUEC
Einkaufswert" beside it.

**Acceptance**

- [x] After every tick the total equals the earned profit plus the planned profit of the rest.
  *`FlightLedgerTest`.*

### Flight locking and live update

#### REQ-TRADE-143 — Position, loading-job rows and route are locked apart

- **Position:** compare-and-set on the step index and the step counter (REQ-TRADE-138).
- **Loading-job rows:** one version per row; a write echoes the row's version.
- **Route:** the stops, the plan, the marks and the edits share one route counter; an edit, mark or
  re-plan echoes it.
- A stale echo answers `409` and changes nothing. A tick and its immediate re-plan
  (REQ-TRADE-140) bump the row and the route together.

**Acceptance**

- [x] Ticking two different loading jobs from two devices at once both succeed.
  *`ExchangeTradeFlightsTest`.*
- [x] A position step and a concurrent mark both succeed, and so do a tick and a step.
  *`ExchangeTradeFlightsTest`, `FlightStepCounterTest`.*
- [x] Two writes of one loading-job row on one version: one answers `409`.
  *`FlightsTest`.*

#### REQ-TRADE-144 — A flight's change reaches every viewing device in place

- A personal flight publishes to the live-sync room `traderoutes:{userId}`, sections `flight` and
  `flight-history`; a mission flight to `mission:{id}`, section `flight`, and for its start and its end
  the section `routes` as well (REQ-TRADE-185). A page replaces the changed part in place
  (REQ-FE-001…010) and shows a toast for another device's change.
- A page that holds a flight reads it again when the member returns to the tab and once the browser has a
  connection again, a mission flight like a personal one.
- Exchange clients poll the flight.

**Acceptance**

- [x] A tick on the phone updates the open flight view on the desktop without a reload.
  *`flight-ticks.test.mjs`, `TradeFlightE2eTest`.*

### Edits in flight

#### REQ-TRADE-145 — An edit job in flight names the flight as its base

- An edit in flight runs a building block of REQ-TRADE-044 whose base is the flight (flight id and
  route counter) instead of a job. The job layer reads the flight's route, its frozen part (done
  stops and ticked loading jobs with actual quantities and prices), the cargo aboard and the cash at
  hand, and feeds the engine. REQ-TRADE-066 says what an edit may change.
- "Nächsten Stopp anhängen" is such an edit: the append dialog over the frozen part; it is disabled
  at the route limit, done stops counted.
- Candidate and alternative lists are never applied; taking an entry runs the re-plan that is.

**Acceptance**

- [x] An edit job on a flight sees the actual quantities of the ticked loading jobs.
  *`FlightEditTest`.*
- [x] An append is refused when the flown route holds the route limit.
  *`FlightEditTest`.*

#### REQ-TRADE-146 — The server applies an edit result unless the flight changed meanwhile

- When an edit job ends, the server applies its result to the flight if the route counter is
  unchanged and no loading-job row the result changes was changed meanwhile; this bumps the route
  counter.
- Otherwise the job ends as **"Flug inzwischen geändert"** and applies nothing; the device names
  what changed and offers "Erneut ausführen" and "Verwerfen".
- No device sends an apply call.
- **What an end does to the flight.** An edit that ran to its end or to the deadline is applied. A
  stopped one keeps the best found (REQ-TRADE-058): the flight gets exactly the route the stopped job
  shows, or the job shows that the flight changed. A replaced or aborted one is never applied.
- A computation writes only while a job still waits for it and it counts as alive, both asked of the
  shared store after the flight is locked; when the store does not answer, it does not write. Of two
  equal edits that share a computation each is judged on its own: once one is stopped and applied, the
  other finds the flight changed.
- **Each job gets one end.** Its computation, about to write, and the call that takes the job off it
  both try to decide the job's end in the shared store; the first one decides for every replica. The
  decision never replaces the questions asked under the flight lock. It binds no longer than the
  deciding computation gives signs of life: the job of a dead one shows as aborted.
- **States.** The store's steps are atomic one by one and need no lock; the flight lock is the row
  lock on the flight.

  | What | State | Goes to | Who changes it | Under |
  | --- | --- | --- | --- | --- |
  | Job | undecided: shows the computation it was started with | decided for that computation | its worker, just before it writes | flight lock, first decision in the store |
  | Job | undecided | decided for a computation of its own | the first stop or replacement | first decision in the store |
  | Job | decided | nothing else; a further stop answers with what it shows | nobody | – |
  | Computation | waiting, running | running | its worker | lease in the store |
  | Computation | running | writing: no job leaves it any more, except one dropped beyond the kept jobs (REQ-TRADE-039) | its worker, still leased and not cancelled | flight lock |
  | Computation | writing | completed or deadline; aborted when no job was decided for it or its writer refuses | its worker | lease, first end in the store |
  | Computation | waiting, running, writing | aborted | whoever reads it after its lease ran out | first end in the store |
  | Computation of a stopped edit | running with its own lease | stopped with what the write answered; aborted when it fails or the lease runs out before the write | the stop that split it off | flight lock for the write, first end in the store |
  | Holder | on a computation | also on the job's own computation | the stop, before the decision | – |
  | Holder | on both | only on the decided one | the stop, after the decision | – |
  | Flight | running | changed, route counter one higher | a route write, or a computation that is asked for and leased | flight lock, counter compared |
  | Flight | running | ended | finish, abandon, a confirmed new start, expiry, account merge | flight lock; start, merge and account deletion take the member's start lock before it |

- An edit's result is also refused when the convoy went back before the stop the edit planned from.
  Going on, a mark, undo and redo never remove an open loading job of a stop that the route in force
  no longer plans: the job stays until it is ticked or the stop is planned anew.
- **The flight is the truth, the job is not:** a device reads the flight again after every end of an
  edit. A stop that comes while the result is written changes nothing; the job then ends with that
  result, and until then the stop answers a job that still runs. One window is accepted: a replica or
  the store can fail between the write and the stored end, and the job then shows as aborted. The
  result of a refused write is given to no later request.

**Acceptance**

- [x] An edit job whose base route counter moved meanwhile applies nothing.
  *`FlightEditApplyTest`.*
- [x] A tick of an unrelated loading job during an edit job does not stop its apply; one with a
  deviating quantity does.
  *`FlightEditApplyTest`.*
- [x] A replaced edit writes nothing and the newer one is applied; a stopped one writes exactly what
  it shows, or shows that the flight changed; the deadline applies the best found.
  *`RouteJobTargetTest`.*
- [x] A computation that lost its job or its lease to another replica writes nothing.
  *`RouteJobTargetTest`, `FlightEditApplyTest`.*
- [x] When a stop and the end of the computation decide at the same moment, either order gives one
  write and one end.
  *`RouteJobTargetTest`.*
- [x] Of two stops of one edit the second answers what the first stored; a stop during the write
  leaves the write's result; a failing write ends the job aborted, as does one whose process died.
  *`RouteJobTargetTest`.*
- [x] An edit is refused once the convoy went back before the stop it planned from, and no open
  loading job disappears without a tick.
  *`FlightEditApplyTest`, `FlightsTest`.*
- [x] Starting or ending a flight beside an account merge or deletion of its member never deadlocks.
  *`FlightAccountLocksTest`.*

#### REQ-TRADE-147 — Undo in a flight lives on the server until the next tick

- The flight keeps the edit steps since the last tick, at most 50 (a named constant).
  "Rückgängig" and "Wiederholen" work from any device and, in a mission flight, for every fleet crew;
  each is a route write on the route counter.
- A tick clears the history; unticking does not restore it. Unticking that plans the rest anew clears
  it as well, since the kept routes count on what was ticked.

**Acceptance**

- [x] An edit made on the desktop is undone from the phone.
  *`flight-adjust.test.mjs`, `FlightsTest`.*
- [x] After a tick, and after an untick that plans the rest anew, "Rückgängig" has nothing to undo.
  *`FlightsTest`.*

#### REQ-TRADE-148 — Write-back from a flight takes its content from the flight

Write-back follows REQ-TRADE-067 and REQ-TRADE-106 with the flight's route as content instead of a
job result: "Gespeicherte Route aktualisieren" and "Als neue gespeicherte Route speichern"; a unit
route under its rights; a shared route only "Als meine Route speichern"; a mission route only with
`canManageMission`, followed by the notice of REQ-TRADE-100, and not once the mission is over
(REQ-TRADE-197). The flight goes on unchanged. The ways
stand below the timeline of "Route anpassen"; an update names the route and asks first, since a flight
does not know what became of its source. It stores the plan with its stops and
the figures of the moment of storing, never what was really bought, sold or paid, and the page says so
beside the buttons. Storing plans the route anew: it shows that it runs and cannot be started twice.
When today's data cannot plan the stops (`TRADE_ROUTE_FLIGHT_NOT_PLANNABLE`) or the budget of
REQ-TRADE-042 is used up, nothing is stored, the page names the reason and the dialog stays open. For the
budget it also says when to try again, from `Retry-After`. A flight that changed meanwhile is read again,
and the dialog says so.

A stored route holds a **plan**, never what a pilot really bought or paid; one rule for saved, unit
and mission routes:

- As soon as anything of the flight is done, the write-back plans the cargo of all its current stops
  anew, as if nothing had been loaded: with the ships as the flight counts with them and its starting
  capital, without its marks and ticks. Before that, the route is stored as it stands.
- The figures are those of the moment of storing: today's prices and stock, not those of the start.
- The starting capital only limits the quantities. A unit route does not store the amount
  (REQ-TRADE-093).
- When today's data cannot plan the stops, or the plan has no cargo at all, nothing is stored:
  `409 TRADE_ROUTE_FLIGHT_NOT_PLANNABLE`. The stored route and the flight stay as they are, and a
  later try can succeed.
- Planning counts as a job start of the member (REQ-TRADE-042) and has 5 seconds. Neither the stored
  route nor the flight is locked meanwhile; when one of them changed, the write is refused with
  `409` and stores nothing.
- The result of an edit job in flight holds what was really bought. It is only shown: storing,
  sharing or flying it and naming it as the base of another job are refused with
  `409 TRADE_ROUTE_BASE_NOT_USABLE`.

**Acceptance**

- [x] After a tick with another quantity and price, a saved, a unit and a mission route take the
  planned quantities and today's prices. The stored unit route omits the hangar ship, starting
  capital and actual purchase price, even when a terminal name includes the digits of the capital.
  *`FlightWriteBackTest`, `MissionFlightsTest`.*
- [x] Stops without any cargo, or a stop that is gone, replace no stored route and leave the flight;
  the same write works once the data allows it.
  *`FlightWriteBackTest`.*
- [x] The result of an edit job in flight can be neither stored nor flown nor edited as a job.
  *`FlightWriteBackTest`.*
- [x] A flight or a stored route that changes while the plan is made refuses the write.
  *`FlightWriteBackTest`, `MissionFlightsTest`.*

- [x] A unit route takes the content of the caller's flight under its own rights; another member's
  flight and a stale route counter change nothing.
  *`UnitRoutesControllerTest`.*
- [x] A fleet crew without `canManageMission` cannot update the mission route from the flight.
  *`MissionFlightsTest`.*
- [x] Storing shows that it runs until the answer is there, and a used-up budget says when to try again.
  *`flight-write-back.test.mjs`.*

### Ending a flight and the flight history

#### REQ-TRADE-149 — A flight ends finished, abandoned or expired

- **Finished:** "Route abschließen" at the last stop. **Abandoned:** "Flug abbrechen" after a
  confirmation, a new personal flight confirmed over it (REQ-TRADE-135), or a mission flight whose
  mission ends (REQ-TRADE-136). **Expired:** no write for 7 days (`traderoute.flight.expiry`).
- An ended flight takes no write; its entry follows (REQ-TRADE-150, REQ-TRADE-152). Finishing and
  abandoning a personal flight answer with the id of that entry.
- Accepted limit: steps and planned ticks do not move the route counter, so a "Flug abbrechen" whose
  answer got lost and that lands late ends the flight, although its member flew on.
- The flight books nothing: route profit stays outside the ledger.
- Mission-flight state changes are audited in `MISSION` (REQ-TRADE-173); personal flights and the
  history are a documented exception to REQ-AUDIT-001 (REQ-TRADE-175).

**Acceptance**

- [x] Ending a flight answers with the id of its history entry.
  *`FlightsControllerTest`.*
- [x] A write to an ended flight is refused.
  *`FlightsTest`.*
- [x] A flight without a write for 7 days ends as expired at the next cleanup.
  *`FlightsTest`.*

#### REQ-TRADE-150 — Ended personal flights stay in "Meine Flüge" for 90 days, at most 100

- Every ended personal flight leaves a **flight history** entry: the stop sequence, the ship list,
  the final plan with actual quantities and prices, the source kind, the outcome ("abgeschlossen",
  "abgebrochen an Stopp n", "abgelaufen an Stopp n"), the earned profit beside the planned one and
  the date it ended. It holds **no stop, leg or duration times**.
- An entry is kept 90 days (`traderoute.flight.history-retention`), at most 100 per member (a named
  constant; the oldest goes), also after two accounts were merged. Its member deletes it at once.
- Only its member reads an entry; another member's id answers `404`.

**Acceptance**

- [x] The 101st entry deletes the oldest.
  *`FlightsTest`, `FlightUserReassignmentTest`.*
- [x] An entry holds no stop, leg or duration time.
  *`FlightsTest`, `UntimedRouteTest`.*

#### REQ-TRADE-151 — A history entry is flown again through the planner or saved as a route

- **"Nochmal fliegen"** re-plans the cargo on the entry's stops with its request and ships on
  current data and opens the result in the planner as a working state; the flight starts there with
  "Losfliegen".
- **"Als Route speichern"** saves the stops of the entry's final route as a saved route, under the
  limit of REQ-TRADE-081. Its cargo is planned anew, and refused, as in REQ-TRADE-148.

**Acceptance**

- [x] A saved history entry holds a plan and not what was bought.
  *`FlightWriteBackTest`.*
- [x] "Nochmal fliegen" starts no flight by itself.
  *`flight-entry.test.mjs`, `FlightsTest`.*

#### REQ-TRADE-152 — An ended mission flight stays with its mission route

An ended mission flight leaves its entry with its mission route (the fields of REQ-TRADE-150, per
ship); it enters no pilot's history and is deleted with its mission route or its mission. The entry
names no drive that came from a loadout, since every reader sees it (REQ-TRADE-104).

**Acceptance**

- [x] An ended mission flight shows on its mission route and in no member's "Meine Flüge".
  *`MissionFlightsTest`; its line and its details: `mission-flight.test.mjs`.*

#### REQ-TRADE-153 — Flights go with the account and hide while the switch is off

- A personal flight and its member's history go with the account (`ON DELETE CASCADE` to
  `app_user`, REQ-DATA-008).
- While `traderoutes.enabled` is off, flights and the history answer `404 TRADE_ROUTES_DISABLED`
  and stay stored; the mission page hides its flights with its "Routen" tab.

**Acceptance**

- [x] Deleting an account deletes its personal flight and history.
  *`FlightsTest`.*
- [x] With the switch off, a running flight answers `404` and is there again once it is on.
  *`FlightsControllerTest`.*

#### REQ-TRADE-154 — A daily job ends expired flights, deletes old entries and forgets gone ships

The scheduled job `traderoute_flight_cleanup` runs daily, whatever the switch: it ends the flights
past their expiry and deletes the history entries past their retention. Then it forgets the hangar
ships that left the hangar: a mission route's fleet and its running flight name another member's
ship by its id, and the run deletes the id of a ship that no longer exists, whatever removed it.

- The fleet keeps that the plan counts with a loadout, noted when the plan is stored. So the drive
  stays hidden (REQ-TRADE-104) and the marks for another or a deleted ship read as before
  (REQ-TRADE-100, REQ-TRADE-133).
- It moves no counter, does not count as a write to the flight and tells nobody.
- The hangar is asked once for all ships. Each route is written in a transaction of its own, the
  route first and its flight after it.

A flight or a mission route that cannot be written holds up nothing else; the run then counts as
failed. Its monitoring is REQ-TRADE-177.

**Acceptance**

- [x] One run ends every expired flight and deletes every entry older than 90 days.
  *`FlightsTest`.*
- [x] A flight that cannot be ended holds up neither the others nor the entries, and the run fails.
  *`FlightCleanupTest`.*
- [x] A ship that left the hangar is gone from the mission route and its flight after the run; every
  reader sees the same as before, and no counter has moved.
  *`MissionGoneShipsTest`, `MissionRouteViewsTest`.*
- [x] A mission route that cannot be written holds up no other, and the run fails.
  *`GoneMissionShipsTest`, `FlightCleanupTest`.*

### Flight surfaces

Each surface follows the DAS KARTELL design system and updates in place (REQ-FE-001…010); every
label is in both message bundles. Phone means up to 768 px.

#### REQ-TRADE-155 — The flight view is a full-screen layer with its head and progress

- "Losfliegen", "Fortsetzen" and "Mitfliegen" open a full-screen layer. Head: "Flug · <source> ·
  seit <time>" or "Einsatzflug · <mission>", the route name (REQ-TRADE-079), "Route anpassen" and
  "Schließen"; the progress segments, one per stop. `<source>` is the name of the saved or unit
  route as REQ-TRADE-133 gives it, and the kind of source where the flight has no name for it.
- In a convoy "Ansicht für" shows the whole convoy or one ship's share; a crew's view opens preset to
  its ship.
- The money line of REQ-TRADE-142.
- Of several presses the last one alone opens something, as in REQ-TRADE-112: "Losfliegen" starts nothing
  when the page took another press while it read whether a flight runs. A mission flight whose start was
  sent runs, but its view stays closed then.
- When the plan of a mission route and a crew card ask for the same flight, or for the same own copy, the
  button pressed last counts: its unit's share shows and it says why nothing opens.
- An opening another press took back leaves the address without the flight at once, so "Fortsetzen" works
  again.
- An ended flight, the units a route can go to and the actions of a mission route's plan wait ten seconds
  for each answer. Then the page says that nothing could be read, and the button works again. A
  computation may run longer, as long as the server tells its state.
- A new step, "Route anpassen" and "Zurück zum Flug" show from their top with the focus on their heading. The
  reason why a change did not count goes with the next change of the route.
- In a window up to 500 px high the route name, "Route anpassen", the progress and the money line scroll
  with the step. The step buttons stay at the lower edge, whole and pressable, down to 270 px. A message has its
  button beside the text there, so that the loading jobs stay in reach above it.
- A reader's view reads "Live · nur ansehen", with disabled checkboxes and no step buttons.
- It shows the small map (REQ-TRADE-195) and "Auf der Sternenkarte" (REQ-TRADE-188).
- A page shows one flight view at a time. Asking again while it opens waits for the same view; one that
  opens while another is open takes its place, and nothing late of the earlier one touches it. Another
  flight also takes the place of an opening that is under way.
- Whoever leaves what they opened the view from while it opens cancels it: by closing the route on the
  starmap, by starting a measurement there, by leaving the flight's address in the planner, by closing the
  plan of a mission route or by leaving the tab "Routen" of the mission. Closing a plan leaves what a crew
  card opens, and leaving the tab leaves a plan that opens in it. A flight whose start already reached the
  server stays started. An opening waits 10 seconds for an answer, then the page says that it could not
  load the flight, unless the opening was cancelled.

**Acceptance**

- [x] A reader's flight view carries no enabled write control.
  *`flight-view.test.mjs`.*
- [x] Two presses open one flight view, on the planner and on the starmap.
  *`flight-layer.test.mjs`, `flight-on-map.test.mjs`.*
- [x] Closing the route on the starmap while the view opens leaves it closed.
  *`flight-on-map.test.mjs`.*
- [x] Closing the plan of a mission route or leaving its tab while the view opens leaves it closed.
  *`mission-flight.test.mjs`.*
- [x] A flight, an ended flight or a dialog that waits for a read stays closed once the page took another
  press.
  *`flight-start.test.mjs`, `flight-entry.test.mjs`, `flight-write-back.test.mjs`, `mission-flight.test.mjs`.*
- [x] A press nobody answers for says so and can be repeated. *`flight-entry.test.mjs`,
  `mission-flight.test.mjs`.*
- [x] "Route anpassen" and the way back show from their top, pressed with a finger, a mouse or a key, and a
  new edit takes the last reason away. *`flight-adjust.test.mjs`.*
- [x] At 667 x 270 and 568 x 320 every step button lies whole in the window and can be pressed, and the step
  and its last control can be scrolled to. *`TradeFlightE2eTest`.*

#### REQ-TRADE-156 — At a stop the flight view lists the loading jobs to tick

- "Stopp n von m", the terminal large, its symbols and the ratings of REQ-TRADE-131 with "Stopp
  bewerten" (REQ-TRADE-130).
- The loading jobs, sales first, as large checkboxes of the chosen ship: one tap takes the planned
  quantity and price; "Menge/Preis" opens "Ist-Menge" and "Ist-Preis", prefilled, with "Abhaken". A
  ticked job reads "Ist n SCU à p · abgehakt von <who>", a deviation in the warning tint ("statt
  …"). In a personal flight, which one member ticks, the name is left out.
- The server is the truth: without a connection a tick is refused with "Nicht gespeichert, keine
  Verbindung", and nothing is queued for later. A write that is not confirmed, whether refused, failed
  or without an answer within 10 seconds, is followed by a read: it counts when the flight is as the
  member wanted it, else the view says why.
- **A write without an answer stays open,** as it may still arrive: the view says that this is unclear,
  never that it is not saved. The same rules hold for a tick, a step, a mark, an undo, an end, a start
  and an edit of the route whose job got lost. An edit counts once the route changed and has the
  terminals and the fixed stops ahead that the edit asked for and the marks it had. A job the server no
  longer has is no lost answer: that edit counts when the flight shows it, else it is over. A write whose
  end only a read can tell stays open while that read fails. The next state of the flight, or a refusal
  that comes late, ends an open write with a word:

  | What the flight shows | What the page says |
  | --- | --- |
  | It is as the write wants it. For an end another flight tells the same, as an ended one never comes back. | "Doch gespeichert", no toast about another device; for an end "Der Flug ist beendet", whoever ended it, and the end screen |
  | It changed otherwise, or the write was refused late. | The flight has changed, and its current state shows whether the change still counts; another device's change is told as such |
  | Its flight is over, whether another one runs or none. | One toast that this flight is over, however many writes to it were under way |
  | Nothing new at the first successful read a minute after the write was sent; the page asks for that read itself, and again while nobody answers. | It has not arrived so far: the current state does not show the change |

  **A write that has not arrived so far is not over.** Nothing bounds how long a request or the job of an
  edit takes, so every later state of the flight and a late answer still tell its end by the same rules:
  it is "Doch gespeichert" when it lands, also after the member put the word away or another write
  counted. That it can no longer count is told only while the word stands.

  **"Doch gespeichert" is said only where the flight tells whose write it was,** or shows the concrete state
  the write asked for. "Optimieren" leaves the stops to the server and an added alternative leaves them as
  they are, so another change of the route looks like such an edit: the page says once "Die Route wurde
  geändert", also when the read that closes the edit shows it already. A mission flight somebody else
  started reads "Es läuft jetzt ein Flug". That a flight is over tells nothing about who ended it.

  A step names the step counter it was made on (REQ-TRADE-138), so a step that lands after the convoy moved
  on and back is refused, and the page tells it like every write a change overtook.

  Of two writes to one address the page speaks about the later one. The earlier one is told only when it
  counts.

  **While a write is unclear and its read fails, the page asks again,** after 5 seconds and then after twice
  as long each time, at most a minute apart. It stops while nobody can see the page, whose return reads
  anyway. The same holds after the answer that a flight is over whose read failed, so a flight another
  device started meanwhile shows by itself. That answer is about its own flight alone: another one the page
  shows already stays.

  "Nicht gespeichert" is said only of a write the server refused and one that was not sent. After a lost
  answer the page cannot know whether a write counted before the flight changed
  or ended. One that did count is told like that: an undo after which a tick emptied the steps. An edit
  counts with one more fixed stop than it asked for, as the server fixes the stop the convoy was at itself.

  What the page says about such a write stands until the member puts it away, the server confirms the
  next write, an edit of the route included, or the flight is over. Another write that counts does not
  take away that one is unclear. A flight that is over takes everything the page says about it along: the
  view and the bar of the next flight say nothing about it.
- **A start tells its own end above the route,** whatever became of other writes. The page makes an id for
  one attempt to start and sends it with every repeat, also for another route, after a refusal and after a
  reload of the tab, until the server answered it with a flight or a flight with that id was seen
  (REQ-TRADE-135, REQ-TRADE-137). So one attempt starts one flight at most, however late a request arrives.
  - Only a flight with that id is the member's own start. Any other one is told as the change of another
    device, and above the route as a flight that did not come from this start, which has not arrived so far.
  - Without an answer for a minute the page says that no new flight has started so far, and that the member
    can start again.
  - The flight the page knew before tells nothing about a start, as it may be over: only a read after the
    start does.
  - When an earlier request of the attempt already flies another route, the page says that this flight runs
    and does not open it. When its flight is over already, the page says that, and the next start is an
    attempt of its own.
- **Why a write does not count, and that nobody knows, stands in the page,** as error toasts stay away while
  the server is out of reach (REQ-FE-040): above the footer of the flight view, also when it opens again, in
  the bar of the running flight (REQ-TRADE-161), in the dialog
  that stores a route, above the route whose "Losfliegen" got no answer and above the lists for an entry of
  "Meine Flüge". No connection, a 5xx and the maintenance answer of the edge are a lost answer, never a
  refusal; an edit of the route whose job got lost counts among them.
- **A flight the server no longer shows the member** is none for the page, and its view closes. After a 403,
  as when they lost the right to see its mission, the page says "Du kannst diesen Flug nicht mehr sehen"
  where it shows the flight or waits for the end of a write to it, and waits for none any more. A write to a
  mission flight is answered alike whether the flight is over or hidden (REQ-TRADE-137). While the read after
  it fails, the page says that same sentence, which holds for both, and nothing about the end. It says it
  once for all writes that were under way. A 404 reads
  like the answer that no flight runs, whether the flight, its route or its mission is gone (REQ-TRADE-137).
  While the route tool is switched off, and after a 5xx, the page keeps what it knows, and an edit under way
  says that the tool is switched off until it answers again (REQ-TRADE-111). A write the server
  refused keeps the server's reason, and the refusal of a write to a flight that is over holds whatever the
  read after it says.
- While a tick is under way its row says so, and so does the button of a step or an
  end.
- "Ausverkauft" per buy job and "Keine Nachfrage" per sell job open the mark dialog with its report
  offer (REQ-TRADE-059, REQ-TRADE-130). The stop time shows.
- Opened from the starmap for its open loading jobs (REQ-TRADE-194), the flight view lies over the map
  and closes back to it.
- Footer CTA "Stopp erledigt (n offen)"; "Flug abbrechen" as quiet danger with a confirmation, for a
  mission flight only for managers. While a step is under way and for half a second after its buttons
  began to do something else, the footer takes no tap, so a double tap takes one step and one on
  "Zurück zum Flug" or on what opens the view none.

**Acceptance**

- [x] One tap ticks a loading job with the planned quantity and price.
  *`flight-ticks.test.mjs`.*
- [x] A double tap on "Stopp erledigt" takes one step, one on "Zurück zum Flug" none.
  *`flight-seen.test.mjs`.*
- [x] A tick the server stored counts although its answer was an error or got lost.
  *`flight-store.test.mjs`, `flight-seen.test.mjs`.*
- [x] Without a connection, on a 502 and on the maintenance answer of the edge the page itself says that a tick,
  an edit, a start or storing the route is unclear.
  *`flight-outage.test.mjs` on the real transport, maintenance mode and toasts, `flight-write-back.test.mjs`,
  `flight-entry.test.mjs`.*
- [x] A write that arrives after its error or its time counts as the member's own, and a late end shows
  the end screen.
  *`flight-store.test.mjs`, `flight-seen.test.mjs`, `flight-outage.test.mjs`.*
- [x] A write that lands after the page said that it had not arrived counts as the member's own, also when
  that word was put away; so does a start.
  *`flight-store.test.mjs`, `flight-outage.test.mjs`, `flight-start.test.mjs`.*
- [x] Every repeat of a start sends the id of the first one until a flight came of it, also after a refusal
  and a reload of the tab; the next start has another one.
  *`flight-start.test.mjs`, `flight-store.test.mjs`, `mission-flight.test.mjs`.*
- [x] A second start on another route that meets the flight of the first says so, and so does one whose
  first flight is over already.
  *`flight-start.test.mjs`.*
- [x] A flight another device started is not taken for the start that is open.
  *`flight-start.test.mjs`, `mission-flight.test.mjs`, `flight-random.test.mjs`.*
- [x] A lost edit that asks for no other stops is told as a changed route, not as the member's own change.
  *`flight-store.test.mjs`.*
- [x] A step without an answer is over once the convoy moved on and came back.
  *`flight-store.test.mjs`, `flight-random.test.mjs`.*
- [x] An earlier write to the same address still counts when it lands.
  *`flight-store.test.mjs`, `flight-random.test.mjs`.*
- [x] An open write that another device's change overtook, that is refused late, whose flight is gone or
  that did not arrive within a minute ends with a word, and the view and the bar say the same.
  *`flight-store.test.mjs`, `flight-outage.test.mjs`.*
- [x] An edit whose closing read fails stays open and is told as the member's own once the flight shows it.
  *`flight-outage.test.mjs`.*
- [x] An edit that meets the switched-off route tool says so and ends once the tool answers.
  *`flight-edits.test.mjs`.*
- [x] While nobody answers, the page asks again in growing pauses and not while it is hidden; a flight that
  runs after an unreadable end shows by itself, and one that shows already is not dropped.
  *`flight-store.test.mjs`, `flight-random.test.mjs`.*
- [x] Every toast about a write or the flight is true and comes once.
  *`mission-flight.test.mjs`, `flight-random.test.mjs`, `mission-random.test.mjs`.*
- [x] The next flight shows no notice, banner, new plan or chosen ship of the one before.
  *`flight-outage.test.mjs`, `flight-start.test.mjs`, `flight-seen.test.mjs`.*
- [x] In random sequences of writes over a net that loses them and delays them by up to five minutes,
  with and without a second device, the page ends on the flight of the server with nothing left unclear,
  says of no write that it counts, does not count or has not arrived where the flight can tell otherwise,
  ends every open write with a word and tells the change of another device as such.
  *`flight-random.test.mjs`.*

#### REQ-TRADE-157 — On a leg the flight view shows the way and what follows

- "Fliege zu <terminal>", the duration, the distance in Gm and the cargo aboard; a detour as a large
  warning box (REQ-TRADE-030); the gateway sequence as numbered steps. Footer "Zurück" and CTA
  "Angekommen", the same steps as on the starmap (REQ-TRADE-194).
- Under the current step "Danach" lists the next 3 stops with number, terminal and loading jobs,
  then "+n weitere anzeigen", which expands the rest in place; "Weniger anzeigen" closes it.

**Acceptance**

- [x] On a 10-stop route "Danach" shows 3 stops and expands to the rest.
  *`flight-view.test.mjs`.*

#### REQ-TRADE-158 — The re-plan card and the conflict banner explain what changed

- After an immediate re-plan (REQ-TRADE-140) the card "Rest neu geplant" shows the step, profit
  before → now and the changed lines; unsold cargo moves to a later buyer as a new line or stays as
  "kein Abnehmer auf dem Rest der Route". A purchase below plan offers "Ausverkauft markieren"; the
  card says that unticking brings the earlier plan back, or plans the rest anew once another loading
  job was ticked (REQ-TRADE-140).
- The card belongs to the device that ticked and is gone after a reload, after the next step of the
  convoy and after the next change of the route. Another device gets the new plan and the toast of
  REQ-TRADE-144.
- Every write to a flight names the kind of device by its width class, up to 768 px `PHONE`, else
  `DESKTOP`, in the header `X-Flight-Device`; the browser tells nothing else about the device.
- **Every control and every dialog writes what the member saw:** the flight, the step, the loading job
  with its version, the terminal and the route counter they were drawn with. What another device
  changed since refuses the write and is never aimed at something else.
- **"Erneut ausführen" repeats what was asked for,** not the old list of stops: moving, removing,
  fixing, inserting, marking or taking an alternative is about its terminals and runs on the route as
  it is now. Where the terminal is gone or already reached the view says so and asks for nothing. While
  another write of the route is under way both buttons wait, and the edit stays, as it does without a
  connection. A member who lost the right to fly a mission flight can only put the edit away.
- "Flug inzwischen geändert" (REQ-TRADE-146) is a danger banner that names what changed and on which
  device ("Dein Handy hat … abgehakt, während deine Änderung lief.") and the step not applied, with
  "Erneut ausführen" and "Verwerfen". An exchange client is named by its name, a device nobody knows
  as "Ein anderes Gerät"; the toast of REQ-TRADE-144 names it the same way. In a mission flight that is "Ein
  anderes Mitglied oder Gerät".
- The banner stands above the step and the timeline and comes into view once for each edit it reports.
  The focus returns to the button of the edit, or to the heading when that button is gone. A later
  redraw leaves the place the member scrolled to. The next edit takes the banner away while it runs.
  Where no change can be named, the banner shows no list.
- **After a lost answer the banner claims nothing** about the edit or the marks: "Keine Bestätigung für:
  …. Ob es noch gilt, siehst du am aktuellen Stand." stands where "Nicht ausgeführt: …" stands for an
  edit the server refused.
- The page names the kind of its device with every write of a flight, `PHONE` or `DESKTOP` in the
  header `X-Flight-Device`, and a member's own flight shows the kind behind its last change
  (`lastDevice`) or the exchange client (`lastClient`). The server reads nothing else about the
  device; a missing or an unknown word leaves the kind empty and is no error. An edit job keeps the
  kind it was started on.
- A mission flight keeps no device, since its other fliers would read it; who ticked a loading job
  stands there (REQ-TRADE-137).

**Acceptance**

- [x] The flight shows the kind of device its last change came from.
  *`FlightsTest`, `FlightsControllerTest`.*
- [x] A conflicting edit job shows the banner and leaves the flight unchanged.
  *`flight-edits.test.mjs`, `FlightEditApplyTest`.*
- [x] The banner of a refused edit comes into view once, in the column of the flight, and shows no
  empty list. *`flight-edits.test.mjs`, `FlightColumnTest`.*
- [x] An edit and marks whose answer got lost are not called "Nicht ausgeführt" when the flight changed.
  *`flight-outage.test.mjs`.*
- [x] "Erneut ausführen" keeps the stops another device added, and says when its own stop is gone.
  *`flight-seen.test.mjs`.*
- [x] A step, a tick, a mark and the end of a flight are about what was drawn, whatever changed since.
  *`flight-seen.test.mjs`, `flight-store.test.mjs`.*
- [x] Every write to a flight and every edit of it tells the backend the kind of device.
  *`flight-edits.test.mjs`, `FlightDeviceRelayTest`.*

#### REQ-TRADE-159 — "Route anpassen" opens the flight's timeline with the server-held undo

- The timeline of REQ-TRADE-066 with the diff block, the warnings and the money line; on phones the
  stop index (REQ-TRADE-078) with done stops greyed.
- A work bar with "Rückgängig (n)" and "Wiederholen", the note that undo is held on the server for
  every device (in a mission flight for every fleet crew, whose edits it takes back too) and that ticking
  clears it, and CTA "Zurück zum Flug".

**Acceptance**

- [x] The undo count equals the server's edit steps since the last tick on every device.
  *`flight-adjust.test.mjs`, `flight-focus.test.mjs`, `FlightsTest`.*
- [x] A redraw keeps the focus and what is typed; the button of an edit has the focus again after it.
  *`flight-focus.test.mjs`, `krt-patch.test.mjs`.*

#### REQ-TRADE-160 — The last stop offers the next stop, finishing and building on

- At the last planned stop a dashed note "Letzter geplanter Stopp …" and in the foot "Nächsten
  Stopp anhängen" (outline) beside the CTA "Route abschließen" (REQ-TRADE-066); at the route limit
  the button is disabled and the note points to "Ab hier weiterbauen". The return of a round trip is
  such an end as well. With open loading jobs "Route abschließen" names their number and asks first.
- The **end screen** shows the outcome, earned beside planned at the start, the hint on "Meine
  Flüge" (or the mission route), "Nochmal fliegen", "Als Route speichern" and "Schließen"; after a
  finished personal flight the card "Weiterfliegen?" with "Ab hier weiterbauen" (REQ-TRADE-071). After a
  mission flight, which stays with its mission route, only "Schließen" is offered.

**Acceptance**

- [x] At the route limit "Nächsten Stopp anhängen" is disabled and the note names the next step.
  *`flight-end.test.mjs`.*

#### REQ-TRADE-161 — A running-flight bar shows on every page while a personal flight runs

While a personal flight runs and its view is closed, a sticky bar under the header reads "Flug
läuft", the route name, "Stopp n von m · <terminal>" or "unterwegs nach <terminal>", with CTA
"Fortsetzen", which opens the flight on the planner page. The stop index sits under it where it shows
(REQ-TRADE-078). A page asks for the flight when it loads, when the member comes back to it and after
a reconnect; it hears the member's room while a flight runs.

**Acceptance**

- [x] Ending the flight on another device removes the bar in place.
  *`flight-start.test.mjs`, `TradeFlightE2eTest`.*

**Enforced by (the header):** `TradeRoutePageRenderTest` · **Code:** `FlightBarSlot`

#### REQ-TRADE-162 — The mission tab shows a running and the last mission flight

- The expanded plan of a mission route shows the small map (REQ-TRADE-195) and "Auf der Sternenkarte"
  (REQ-TRADE-188). The card and the flight view of the running mission flight lead to that flight on the
  starmap, and its flight view shows the small map too.
- On the "Routen" tab (REQ-TRADE-112) a route tile with a running mission flight carries "Einsatzflug
  läuft"; its expanded plan shows the card "Einsatzflug läuft · Konvoi an Stopp n von m ·
  <terminal>" with the progress segments, per fleet ship "n von m Ladeaufträgen", the last activity
  and the earned amount, and for managers the note that "Route aktualisieren" changes the stored
  plan, not the running flight.
- Fleet crews and managers get "Losfliegen (mein Teil)" while none runs and "Mitfliegen (mein Teil)"
  while one runs; readers get "Live ansehen"; a mission member outside the fleet gets "Als eigene
  Kopie fliegen" (REQ-TRADE-137). The crew card (REQ-TRADE-113) carries the same action.
- The list of the routes tells the page which action fits. `flies` per route is the answer the write
  gives: of the units the running flight started with while one runs, else of the route's fleet.
  `frozen` says that the mission is completed or cancelled; then no start and no joining is offered, while
  watching a running flight and flying an own copy stay.
- Every rule for the writes to a personal flight holds for a mission flight (REQ-TRADE-144, REQ-TRADE-156):
  the page follows the flight while its view or its plan is open and while a write to it may still count.
  With the view closed the plan says what became of that write, with the plan closed the crew card or, for
  a member without one, the tile of the route.
- The texts of a mission flight speak of the fleet, never of the member's own flight, hangar or "Meine
  Flüge". Abandoning it says that it ends for the whole fleet and that the entry stays with the mission
  route (REQ-TRADE-152).
- A signal of the flight reads the flights that show or are waited for, also while the list of the routes
  cannot be read, and leaves that list alone. The list shows only the start and the end of a flight, which
  the server announces to it (REQ-TRADE-185), so every open page shows them at once.
- An ended mission flight: "Letzter Einsatzflug: <outcome> <date> · verdient n von geplant m aUEC"
  with "Details" (stop, side, commodity, planned and actual quantity, actual price).

**Acceptance**

- [x] Each viewer sees the flight action that matches their part in the mission, and none starts or joins
  one once the mission is over. *`mission-flight.test.mjs`.*
- [x] The opened plan shows where the convoy is and how far each ship is, and follows the flight without a
  reload. *`mission-flight.test.mjs`.*
- [x] The running mission flight opens on the starmap from its card and its flight view.
  *`mission-flight.test.mjs`, `mission-flight-on-map.test.mjs`.*
- [x] A start nobody confirmed opens no flight that ended before it. *`mission-flight.test.mjs`.*
- [x] The end of a mission flight that shows says nothing about the next flight. *`mission-flight.test.mjs`.*
- [x] A start and an end by others show at once on every open page, and a tick reads no list.
  *`mission-flight.test.mjs`, `MissionFlightAuditTest`, `TradeRouteLiveSyncTest`,
  `TradeFlightE2eTest`.*
- [x] A write without an answer is told with the view and the plan closed, and a flight the member may no
  longer see closes. *`mission-flight.test.mjs`, `mission-random.test.mjs`.*
- [x] A mission flight shows no text that speaks of the member's own flight. *`mission-flight.test.mjs`.*
- [x] `flies` equals what the write allows for every kind of viewer, also after units joined and
  left the fleet during the flight. *`MissionFlyersTest`.*

#### REQ-TRADE-163 — "Meine Flüge" is the fourth tab of the routes page

The tab "Meine Flüge n" (REQ-TRADE-107) lists the member's history entries, newest first: stop
sequence and source kind, outcome, ships, earned with "geplant", ended; "n von 100", the hint on 90
days, on no times kept except the end and that only the member sees it. Row actions "Nochmal
fliegen", "Als Route speichern" and "Löschen"; a row opens the entry's detail.

**Acceptance**

- [x] Deleting an entry removes the row in place on every open device.
  *`flight-entry.test.mjs`, `route-lists-page.test.mjs`; the backend's signal:
  `TradeRouteLiveSyncTest`.*
- [x] With the tool switched off a deletion says so and leaves the row. *`flight-entry.test.mjs`.*

#### REQ-TRADE-164 — The flight surfaces fit a phone

Up to 768 px the flight head stacks, the actual-value fields go two per row with the button below,
the running-flight bar wraps, "Nächsten Stopp anhängen" and "Route abschließen" share the width,
and the mission-flight card goes to one column.

In a window up to 500 px high the running-flight bar is one line as high as its button, 44 px, at every
width. The route name shortens with an ellipsis down to 4 rem, then the place. What became of a write
without an answer keeps a line of its own below, over the whole width.

**Acceptance**

- [x] The flight view, the end screen and "Meine Flüge" render on a 360 px phone without sideways
  scrolling, and the running-flight bar stays inside the page header. *`TradeFlightE2eTest`.*
- [x] On a phone held sideways, 844 x 390 and 667 x 375 px, the bar is one line, and the button of the
  next step shows on the starmap without scrolling the page. *`TradeRoutesE2eTest`.*

### Access and the tool switch

The rows of these rules stand in the role matrix, area "Handelsrouten" of
[`ROLES_AND_PERMISSIONS.md`](../../ROLES_AND_PERMISSIONS.md), and the gates in the authorization
golden `authorization-matrix.txt` (REQ-SEC-074).

#### REQ-TRADE-165 — The route tool is a member tool without a role of its own

- Every surface of the route tool is gated `hasAnyRole('KRT_MEMBER','ADMIN')`, the gate of
  `/materials/profit-calculation`: the planner and its route jobs, saved routes, shares and opening
  a code, unit and mission routes, stop ratings and the stop ratings page, flights and the flight
  history, and the exchange family `/exchange/v1/trade-routes/**` (on top of its scopes,
  REQ-TXCH-002). An account without `KRT_MEMBER`, e.g. with bank roles only, has no access.
- No new role and no new grant. Creating a share has no rate budget; the lookup budget of
  REQ-TRADE-090 stays.

**Acceptance**

- [x] An account with bank roles only is refused every route-tool endpoint, web and exchange.
- [x] The authorization golden lists every route-tool endpoint with this gate or a narrower one.

**Enforced by (the golden):** `AuthorizationMatrixTest`; **(bank roles, web):**
`TradeRouteGateTest`, `TradeRouteRolesTest`, `OperationRoutesControllerTest`; **(bank roles,
exchange):** `ExchangeTradeRouteGateTest`

#### REQ-TRADE-166 — Unit routes, mission routes, flights and the rating reset narrow the member gate

On top of REQ-TRADE-165:

- **Unit routes:** a member of the unit saves into its list and edits or deletes their own entries;
  officer reach in the unit (`canActAsOfficerIn`) and its Mission Managers (`canManageMissionsOf`)
  manage every entry (REQ-TRADE-095).
- **Mission routes:** read with `canSeeMission`, write with `canSeeMission` and `canManageMission`
  (REQ-TRADE-097).
- **Mission flights:** the fleet crews fly and edit, `canManageMission` abandons and writes back,
  every reader with `canSeeMission` watches (REQ-TRADE-137).
- **Personal flights and the history:** their member alone (REQ-TRADE-135, REQ-TRADE-150).
- **Stop ratings:** every member reports and deletes their own reports; the admin reset
  (REQ-TRADE-120) is `ADMIN` only, since the pool is organisation-wide and no unit owns it.

**Acceptance**

- [x] A unit member who did not contribute an entry is refused its update and its deletion.
- [x] A member without `ADMIN` is refused the rating reset by the backend.

**Enforced by:** `UnitRoutesControllerTest`, `StopRatingsControllerTest`

#### REQ-TRADE-167 — The switch `traderoutes.enabled` is a system setting, off by default

- `traderoutes.enabled` is a runtime system setting on the pattern of `supply.enabled`
  ([ADR-0253](../adr/0253-material-supply-and-purchasing-are-two-modules.md)), **off by default**,
  with its own version; no migration turns it on.
- The state read `GET /api/v1/trade-routes/state` answers whatever the switch. It also carries how
  many saved routes a member may keep (REQ-TRADE-080), for the list of saved routes.
- An admin flips it on the page "Handelsrouten" (`/admin/trade-routes`, group "Betrieb", `ADMIN`):
  the switch "Handelsrouten einschalten" with what off means and the current state, CTA
  "Speichern"; switching off asks first in the confirm dialog that names the consequence. Below, the
  card "Datenjobs" lists the price, distance and jump-point jobs and the rating and flight cleanups
  (REQ-TRADE-177) with interval, status, last run and result, and notes that the route snapshot is
  built only while the switch is on. The card follows the section `sync-status` of the room
  `admin-dashboard` (REQ-FE-015), so a finished run shows without a reload. A cleanup shows the
  schedule and the status its cron expression gives it, and a failed run shows no count.
- A flip reaches every other open admin page in place through the section `switch` of the global room
  `traderoutes-admin`, authorized by a local check for `ADMIN` and published after the commit
  whatever the switch; only the backend publishes it. An edit in progress, also one begun while the
  update loads, is never overwritten: the page keeps the choice and the version it began on, shows
  the pill of REQ-FE-010, and its save answers `409`. An update that stores the edited choice ends
  the edit.
- Every flip is audited (`TRADE_ROUTE_SETTINGS_CHANGED`, REQ-TRADE-170). The general settings
  endpoint `PUT /api/v1/settings/{key}` therefore refuses the key.

**Acceptance**

- [x] A fresh database starts with the switch off.
- [x] A flip records one audit event; a save without a change records none.
- [x] A stale version of the setting answers `409`.
- [x] A flip by one admin shows on another admin's untouched page without a reload, and leaves an
  edit in progress alone.

**Enforced by:** `TradeRouteGateTest`, `TradeRouteSettingsServiceTest`, `TradeRouteLiveSyncTest`,
`LiveSyncSubscriptionAuthorizerTest`, `LiveSyncWebSocketHandlerTest`, `LiveSyncTopicTest`,
`LiveSyncSectionMapParityTest`, `SystemSettingServiceTest`,
`StoredTradeDataJobsTest`, `RouteDataJobsTest`, `TradeRouteAdminPageRenderTest`, `TradeRouteBackendClientTest`,
`trade-route-admin.test.mjs` · **Code:** `TradeRouteSwitch`,
`TradeRouteSettingsService`, `ModuleOwnedSettings`, `RouteDataJobs`, `/admin/trade-routes`, V655,
V750

#### REQ-TRADE-168 — While the switch is off the route tool answers `404` and hides, and its data stays

- Every route-tool endpoint except the state read and the admin endpoints answers
  `404 TRADE_ROUTES_DISABLED`: route jobs, saved, shared, unit and mission routes, stop ratings,
  flights and the history, web and exchange (REQ-TXCH-001). One guard before every controller of the
  module decides this, so a new endpoint is closed unless it is marked to answer. A controller of
  another module that shows the tool's data, as the routes of an operation, is marked to close.
- The web pages have the same guard before every controller of their domain. The web app remembers the
  switch for 30 seconds, so a flip reaches every running copy within that time, and a remembered
  switch keeps answering through an outage.
- While the switch is neither remembered nor readable, every page of the tool answers with the outage
  page, never with "nicht eingeschaltet" and never with an empty planner; the navigation hides the
  tool. A caller the backend refuses the switch sees that refusal (`403`), and one a session gate
  holds goes to the page of that gate; neither answer is remembered for others.
- The navigation group "Handel" shows none of the route tool's pages, the quick access included;
  the mission page shows no tab "Routen"; no running-flight bar shows.
- Every route-tool address shows "Signal verloren – Der Routenplaner ist derzeit nicht
  eingeschaltet." with "Zurück zur Basis", as the supply surface does. While the state cannot be
  read, the navigation hides the pages, and their addresses show the outage page.
- Stored routes, shares, reports, flights and the history stay; switching on shows them again.
- Measuring on the starmap (REQ-MAP-007) is no route-tool surface and works whatever the switch.
- "Auf der Sternenkarte", the small maps and the ratings on the starmap are missing. A starmap link
  that names a route or flight opens the map without it, with the note "Der Routenplaner ist derzeit
  nicht eingeschaltet."

**Acceptance**

- [x] With the switch off a saved-route list answers `404 TRADE_ROUTES_DISABLED`, the state read
  answers, and the navigation shows no route-tool entry.
- [x] Switching off and on again keeps every stored route, report and flight.
  *`SavedRoutesControllerTest`, `SharedRouteServiceTest`, `UnitRoutesControllerTest`,
  `MissionRoutesControllerTest`, `StopRatingsControllerTest`, `FlightsControllerTest`.*
- [x] With the switch off a starmap link with a route or flight opens the map and its note, and
  measuring works. *`route-on-map.test.mjs`, `mission-flight-on-map.test.mjs`.*

**Enforced by (the backend):** `TradeRouteGateTest`, which calls every endpoint of the module and
finds a route-tool path another module serves ungated, and `TradeRouteSwitchDataTest` for saved
routes, shares and reports · **Enforced by (the web pages):** `TradeRoutePageGateTest`,
`TradeRouteAdminPageRenderTest` (the page "Signal verloren"), `NavigationTradeRoutesTest`,
`TradeRouteNavigationAdviceTest`, `NavigationRegistryTest`, `TradeRoutePageRenderTest`,
`TradeRouteFeatureStateTest`, `RememberedAnswerTest` · **Code:** `TradeRouteGate`,
`TradeRoutePageGate`, `TradeRouteFeatureState`, `RememberedAnswer`, `AnswersWhileSwitchedOff`,
`ClosesWithRouteTool`

#### REQ-TRADE-169 — The data jobs run whatever the switch; the snapshot is built only while it is on

- The hourly price job (REQ-TRADE-002, it also serves `/materials`), the price range job
  (REQ-TRADE-198), the daily orbit-distance job
  (REQ-TRADE-010), the daily jump-point job (REQ-TRADE-028), the rating cleanup (REQ-TRADE-123) and
  the flight cleanup (REQ-TRADE-154) run whatever the switch, so the data is current the moment the
  tool is switched on.
- The geometry of `travel` (REQ-TRADE-043) is kept whatever the switch, since the starmap measures on
  it (REQ-MAP-007).
- The route snapshot (REQ-TRADE-043) and with it the hourly rating aggregation (REQ-TRADE-127) are
  built and monitored only while the switch is on; switching on builds the first one.

**Acceptance**

- [x] With the switch off the price job still runs and stores prices, and no snapshot is built.
- [x] Switching on builds a snapshot before the first route job runs.

**Enforced by:** `UexCommodityPriceRunIntegrationTest#thePriceJobStoresPricesWhileTheRouteToolIsOff`,
`RouteDataKeeperTest#nothingIsBuiltByAChangeOrTheCheckWhileTheToolIsOff`,
`RouteDataKeeperTest#theCheckBuildsTheFirstDataOnceTheToolIsOn`

### Audit

These rules are the trade-route part of REQ-AUDIT-001's coverage list
([`audit.md`](audit.md#the-trade-route-area-req-trade-170)).

#### REQ-TRADE-170 — Saved, shared and unit routes, the switch and the rating admin are audited in `TRADE_ROUTE`

A new `AuditDomain` `TRADE_ROUTE` ("Handelsrouten"), `ADMIN` only like every area, with its enum
`TradeRouteAuditEventType` (ADR-0430):

| Event type | When | Details beyond the subject |
| --- | --- | --- |
| `SAVED_ROUTE_CREATED`, `SAVED_ROUTE_LABEL_CHANGED`, `SAVED_ROUTE_CONTENT_REPLACED`, `SAVED_ROUTE_DELETED` | a saved route is created, renamed or given a new note, given new content (REQ-TRADE-106), deleted | stop and ship counts; the version written |
| `SHARED_ROUTE_CREATED`, `SHARED_ROUTE_REVOKED` | a share is created, revoked | stop and ship counts; for a revoke by a sharing ban, that cause (REQ-LOADOUT-042); never the code (REQ-TRADE-089) |
| `UNIT_ROUTE_CREATED`, `UNIT_ROUTE_LABEL_CHANGED`, `UNIT_ROUTE_CONTENT_REPLACED`, `UNIT_ROUTE_DELETED` | a unit route is created, relabelled, given new content, deleted | the owning unit as `kind:id`; stop and ship counts; the version written |
| `TRADE_ROUTE_SETTINGS_CHANGED` | the switch is flipped (REQ-TRADE-167) | `enabled` before and after |
| `STOP_RATINGS_RESET` | an admin resets one object on one scale (REQ-TRADE-120) | `scale`, `objectKind`, `side` for availability, the object's ids, `removed` only when at least three members had reported |
| `STOP_RATING_CLEANUP_FINISHED` | a cleanup run deleted reports (REQ-TRADE-123), actor `system` | `endedByAge`, `endedByPatch` |
| `TRADE_ROUTES_PURGED_ON_USER_DELETION` | an account's deletion removed its saved routes and shares and cleared it as contributor of unit routes, one summary per account | `savedRoutes`, `shares`, `unitRoutesUncredited` |
| `TRADE_ROUTE_AUDIT_EXPORTED`, `TRADE_ROUTE_AUDIT_PURGED` | the area's export and purge, as every area | as every area |

- The subject of a route event is the route or the share; of a reset the rated object, labelled by
  its catalogue name; the cleanup and the purge summary have none.
- A cleanup run that deleted nothing records nothing. The purge summary counts before the rows go
  and is written in the erasure's transaction.
- An account's deletion and a merge lock the saved, shared and unit routes of their members, each kind
  ordered by id, before the account rows (REQ-SEC-046), and the flights after the routes. An edit
  locks its route before it references the account, so neither waits for the other in a circle. Only
  a route added after these locks and before those of the flights stays unlocked: a write of the same
  member to it in that moment can end one of the two transactions, which stores nothing by halves.
- A client's write carries the client id (REQ-AUDIT-005, REQ-TXCH-017).
- The viewer offers every type in the area's event-type filter with DE/EN labels
  (`admin.audit.domain.TRADE_ROUTE`, `admin.audit.event.*`, `pdf.audit.title.TRADE_ROUTE`); both
  exhaustive domain switches carry the case. The area is exempt from `AuditDomainSilenceAnomaly`,
  since the switch is off by default.

**Acceptance**

- [x] Each write of the table records exactly one event of its type, in the transaction of the write.
  *`SavedRouteServiceTest`, `SharedRouteServiceTest`, `UnitRoutesControllerTest`,
  `TradeRouteSettingsServiceTest`, `StopRatingServiceTest`, `AuditReportServiceTest`,
  `AuditServiceTest`, `AuditEventTypeTest`, `AuditQueryIntegrationTest`.*
- [x] A saved-route write from a client records its event with the client id.
  *`ExchangeSavedTradeRoutesTest#aDeletedRouteIsGone_andEveryWriteIsAuditedWithTheClient`.*
- [x] A cleanup run that deleted nothing records no event.
- [x] Deleting an account with saved routes and shares records one purge summary with both counts.
- [x] The Handelsrouten tab offers every type of the area with a label in both languages.
- [x] An edit of a saved, shared or unit route and the merge or deletion of its member's account both
  complete.

**Enforced by:** `SavedRouteServiceTest`, `SharedRouteServiceTest`, `UnitRoutesControllerTest`,
`TradeRouteSettingsServiceTest`, `StopRatingServiceTest`, `RouteLockOrderIntegrationTest` (the
writes), `AuditEventTypeTest`, `AuditReportServiceTest`, `AdminAuditLogPageControllerTest`,
`audit_domain_silence_alerts_quiet_month_test.yml` (the vocabulary, the tab and the alert exclusion)

#### REQ-TRADE-171 — A route's subject label is its stop sequence; no member free text enters a row

- The subject label of a saved, shared or unit route is its stop sequence of UEX terminal names,
  shortened by REQ-TRADE-079 to 255 characters; never the route's name.
- A route's name and note, a share code and a recipient never enter a row. Details carry ids,
  counts, enums, versions and amounts only.

**Acceptance**

- [x] A route named with a member's handle records no handle in its label or details.

**Enforced by:** `SavedRouteServiceTest`

#### REQ-TRADE-172 — Mission routes are audited in `MISSION`

`MissionAuditEventType` gains:

| Event type | When | Details |
| --- | --- | --- |
| `MISSION_ROUTE_ADDED` | a route is pulled into a mission (REQ-TRADE-097) | the mission route's id, its `source` kind, stop and ship counts |
| `MISSION_ROUTE_LABEL_CHANGED` | its name or note changes | the mission route's id, the label version |
| `MISSION_ROUTE_PLAN_UPDATED` | its stored plan changes (REQ-TRADE-100) | the mission route's id, `cause` (`RECOMPUTATION`, `STOP_OVERHEADS`, `FLEET_SEARCH`, `WRITE_BACK`), the content version |
| `MISSION_ROUTE_FLEET_CHANGED` | the route fleet or a fleet entry changes (REQ-TRADE-099) | the mission route's id; per fleet entry the mission unit's id, starting capital, reserve and drive values as numbers and ids |
| `MISSION_ROUTES_REORDERED` | the route order changes (REQ-TRADE-098) | the route ids in their new order |
| `MISSION_ROUTE_REMOVED` | a route is removed from the mission | the mission route's id |

- The subject is the mission, labelled as every mission event; the mission route's name and note
  never enter a row.
- The "fleet changed" marker of a crew-board change (REQ-TRADE-102) is no event of its own; the
  crew-board change is audited already. Deleting a mission records no per-route event.

**Acceptance**

- [x] Each mission-route write records exactly one event of its type with the mission as subject.
- [x] A crew-board change records no mission-route event.

**Enforced by:** `MissionRoutesControllerTest`

#### REQ-TRADE-173 — Every state change of a mission flight is audited in `MISSION`

`MissionAuditEventType` gains:

| Event type | When | Details |
| --- | --- | --- |
| `MISSION_FLIGHT_STARTED` | a mission flight starts (REQ-TRADE-136) | flight and mission route ids, stop and ship counts |
| `MISSION_FLIGHT_POSITION_STEPPED` | the position moves (REQ-TRADE-138) | flight id, from and to step |
| `MISSION_FLIGHT_LOADING_JOB_CHANGED` | a loading-job row is ticked, changed or unticked (REQ-TRADE-139) | flight id, stop index, commodity id, side, actual quantity and price |
| `MISSION_FLIGHT_MARK_SET`, `MISSION_FLIGHT_MARK_CLEARED` | a sold-out or no-demand mark (REQ-TRADE-141) | flight id, stop index, commodity id, mark kind |
| `MISSION_FLIGHT_EDIT_APPLIED` | an edit result is applied, an append included (REQ-TRADE-146) | flight id, the building block or `SHIPS` for ships taken over anew, stop count after |
| `MISSION_FLIGHT_EDIT_UNDONE`, `MISSION_FLIGHT_EDIT_REDONE` | the server-held undo or redo (REQ-TRADE-147) | flight id, stop count after |
| `MISSION_FLIGHT_ENDED` | the flight ends (REQ-TRADE-149) | flight id, `outcome` (`FINISHED`, `ABANDONED`, `EXPIRED`, `MISSION_ENDED`), the stop reached, earned and planned amount |

- One request that changes several marks records one event per mark.
- The subject is the mission, as above; the actor of an expiry is `system`, of `MISSION_ENDED` the
  one who ended the mission.
- A write-back from a mission flight records `MISSION_ROUTE_PLAN_UPDATED` with cause `WRITE_BACK`.

**Acceptance**

- [x] Each mission-flight write records exactly one event of its type; an expiry records one with
  the system as actor.
  *`MissionFlightsTest`.*

#### REQ-TRADE-174 — The trade data jobs record their runs in `CATALOGUE`

Every finished run of the price, price range, orbit-distance and jump-point jobs (REQ-TRADE-169)
records one `CATALOGUE_SYNC_RUN_FINISHED`, as each UEX sync run does, with the detail `job` =
`prices`, `price_ranges`, `distances` or `jump_points` beside the existing details. About 30 rows a day, under the 730-day
ceiling of REQ-AUDIT-006.

**Acceptance**

- [x] An hourly price run records one `CATALOGUE_SYNC_RUN_FINISHED` with `job=prices`.

**Enforced by:** `SyncRunServiceTest`, `UexCommodityPriceSchedulerTest`,
`AdminAuditLogModalRenderMvcTest` (the detail in the viewer's catalogue tab)

#### REQ-TRADE-175 — Route jobs, reading, personal settings, single reports, personal flights and anonymous price contributions are not audited

Each is a documented exception of REQ-AUDIT-001:

- **Route jobs** of every lane and channel (searches, edit steps, building, candidates): they are
  computations, as the profit calculation is; the metrics count them. So are a working state's edits
  and marks.
- **The automatic snapshot refresh and "last opened"** of an opened saved route (REQ-TRADE-086): a
  consequence of reading.
- **A member's stop overheads and convoy surcharges** (REQ-TRADE-027): personal settings, like the
  navigation preferences.
- **Single rating reports** (a report, its same-day replacement, deleting one's own), from the web
  or a client: an audit row stores the actor's handle, and ratings are anonymous to everyone, admins
  included (REQ-TRADE-118). A report's stored origin finds a misbehaving client's reports.
- **Personal flights and the flight history** (ticks, marks, edits, ends, deletions): a member's own
  working state, where a trail would record personal habits; the metrics count them.
- **Only the anonymous contribution to the shared price range** (REQ-TRADE-199) has no separate
  audit row because that would identify the contributor. Mission flight ticks, including prices,
  departures and completions remain audited under REQ-TRADE-173.

**Acceptance**

- [x] A search, a report and a personal flight's tick each record no audit row.
  *`RouteJobsControllerTest`, `ExchangeStopRatingsTest`, `FlightsTest`.*

**Enforced by (the search and the stop overheads):** `TradeRouteUnauditedActionsTest` · **(the
reports):** `StopRatingServiceTest`

### Notice

#### REQ-TRADE-176 — "Routenplan geändert" tells the fleet's participants of a new plan

- Every change of a mission route's stored plan (REQ-TRADE-100) raises the notification event type
  `MISSION_ROUTE_PLAN_CHANGED` through `MissionNotices`, on the pattern of `HANGAR_SHIP_ASSIGNED`
  (REQ-HANGAR-005).
- Its seeded rule of the same name is on by default; recipients are the registered participants of
  the units of the route's fleet before and after the change, each once (`EVENT_RECIPIENTS`, the
  hangar-ship owners and the crew); guests without an account get none. A new notice replaces the recipient's unread one of the same mission route
  (REQ-NOTIF-017).
- The notice names the mission and the route's position in its order, never the route's name, and
  opens `/missions/{id}?tab=routes`. Its subject is the mission route, so that only a notice of the
  same route is replaced; the mission's id travels in the stored parameters.
- A plan notice goes stale with its route: cancelling or deleting the mission clears the open plan
  notices of every route of the mission (REQ-MISSION-021), removing a route those of that route. They
  are stored under the route, so the routes' ids are read before the rows go.

**Acceptance**

- [x] Adopting a recomputation notifies each registered participant of the fleet's units once; a
  guest without an account gets nothing.
- [x] A changed fleet is told to the units that left it and to those that joined.
- [x] A second plan change replaces the unread first notice.
- [x] Cancelling a mission clears the open plan notices of all its routes (REQ-MISSION-021).
- [x] Deleting a mission clears them too, although its routes are gone when the notice is raised.
- [x] Removing a route from a mission clears that route's open plan notices and no other route's.

**Enforced by:** `MissionRoutesControllerTest`, `MissionNoticeIntegrationTest`, `MissionNotificationPublisherTest`

### Monitoring

These rules are the trade-route part of the business metrics
([`observability.md`](observability.md#req-obs-028--the-route-tool-is-measured-and-alerted),
REQ-OBS-028). No metric carries a member, unit, mission, route, flight or job id as a label
(REQ-OBS-006).

#### REQ-TRADE-177 — Six scheduled jobs report through `TaskMetrics`

| `ScheduledJob` | Schedule | Items |
| --- | --- | --- |
| `uex_price_sync` | hourly (`traderoute.prices.interval`) | price rows stored |
| `uex_price_range_sync` | about every six hours (`traderoute.price-ranges.interval`, `.spread`) | price rows whose range was stored |
| `uex_distance_sync` | daily | orbit distances stored |
| `uex_jump_point_sync` | daily | jump edges stored |
| `stop_rating_cleanup` | daily (`traderoute.ratings.cleanup-cron`, UTC) | reports deleted |
| `traderoute_flight_cleanup` | daily (`traderoute.flight.cleanup-cron`, UTC) | flights ended, history entries deleted and mission routes that forgot a ship |

Each reports executions, duration, last success, items, step failures and `enabled` through
`TaskMetrics`. The price step leaves `uex_sync`. The cron expression `-` switches a cleanup
off: it then publishes no `enabled`, so `ScheduledJobStale` does not expect it. The alert allows
26 hours between two runs, so a cleanup that runs less often than daily fires it. A finished run
whose row for the admin page cannot be stored stays a success and is logged.

**Acceptance**

- [x] Each job publishes its executions, duration, items and enabled gauge after its first run.

**Enforced by (the sync jobs):** `UexCommodityPriceSchedulerTest`, `UexPriceRangeSchedulerTest`,
`UexTravelDataSchedulerTest` ·
**(the cleanups):** `StopRatingCleanupTaskTest`, `FlightCleanupTaskTest`, `JobScheduleTest`,
`RouteDataJobsTest`

#### REQ-TRADE-178 — Route jobs are counted by lane, building block, length, channel and outcome

- `basetool_traderoute_jobs_total{lane,type,length,channel,outcome}`:
  - `lane` = `search`, `fast`;
  - `type` = `search`, `optimise_pinned`, `replan_cargo`, `candidates`, `alternatives` (the
    building block, REQ-TRADE-044); the build start and an append run under `candidates`, an edit
    job in flight under its block, and the cargo a reader outside the circle gets under
    `replan_cargo`;
  - `length` = `short` (2–5 stops), `long` (6–10), by the stops the job plans, the boundary being
    the long-job constant of REQ-TRADE-042;
  - `channel` = `web`, `exchange`;
  - `outcome` = `completed`, `deadline`, `stopped`, `discarded` (replaced by a newer job of the
    member, channel or tab), `not_fitting` (the edit was refused with a reason instead of a route,
    REQ-TRADE-044), `lease_expired`, `failed`, `cache_hit`, `joined`.
  - Every job counts once. A job that an equal computation serves counts at its start as `joined` or
    `cache_hit` and not again at its end. The job that started the computation counts at its end;
    when a stop and the end meet, the first one to claim the job in the shared store counts it. A
    job that left a shared computation counts by its own end, and a stopped job whose result cannot
    be written counts as `failed`.
  - A job whose replica shuts down counts as `lease_expired`; one whose replica died does so once
    somebody reads it.
  - A job pushed out by the member's newer ones is counted then, unless it was counted already: as
    `discarded` while its computation still runs, else by its end.
  - Three gaps are accepted: a job whose replica died and that nobody reads again is not counted, and
    neither is an end whose storing or claim Redis never confirmed; and one start counts twice, as
    `discarded` and as `joined` or `cache_hit`, when a newer search of the member replaces it in the
    moment it loses the shared computation to an equal request.
- `basetool_traderoute_job_duration_seconds{lane,type,length}`, a timer with bounded histogram
  buckets up to the deadline. It times computations, not jobs; one that a stop cut short or that
  failed is left out.
- `basetool_traderoute_job_refusals_total{reason}`, `reason` = `search_lane_full`,
  `long_slot_full`, `exchange_slot_busy`, `fast_lane_full`, `edit_limit` (a member's third edit step
  at a time), `budget`; every reason registered at zero. A replica that shuts down refuses without
  counting. The gateway refuses a client's jobs beyond the day's cap before the relay (REQ-TXCH-009)
  and counts them in `basetool_ingest_exchange_refused_total{reason="daily_cap"}` (REQ-TXCH-020).
- Exchange clients count here with `channel="exchange"` and in the generic per-client counters of
  REQ-XCH-028 (REQ-TXCH-020); the family has no per-route meter of its own.

**Acceptance**

- [x] A web search cut by the deadline counts once with `outcome="deadline"` and `length` by its n.
- [x] Each refusal of REQ-TRADE-042 counts once under its reason, a client's daily cap at the
  gateway; every reason of the backend exists at zero.

**Enforced by:** `RouteJobMetricsTest`, `RouteJobsCountedTest`, `JobBudgetTest`,
`ExchangeLimitFilterTest`

#### REQ-TRADE-179 — Gauges show the switch, the snapshot's age and the prices' freshness

- `basetool_traderoute_enabled`, `1` while the switch is on, else `0`; the guard of the engine
  alerts.
- `basetool_traderoute_snapshot_age_seconds`, per replica, the age of the data version it computes
  on, grown at each scrape since the last good read, so it also grows while the database is away;
  published only while the switch is on.
- `basetool_uex_price_rows{freshness}`, `freshness` = `fresh`, `stale`, `expired` by
  REQ-TRADE-004.
- `basetool_uex_price_ranges{side,state}`, the priced sides (`buy`, `sell`) by what UEX's range
  tells (REQ-TRADE-198): `moved`, `flat` (lowest equals highest), `none`, or `outdated` for a last
  report of an earlier game version; counted after each range run and at the start.

**Acceptance**

- [x] Every priced side counts once under its state, and a state without a side reads `0`.
- [x] With the switch off the enabled gauge reads `0` and no snapshot age is published.

**Enforced by:** `TradeRouteGaugesTest`, `RouteDataKeeperTest`, `StoredTradeCatalogueIntegrationTest`,
`PriceRangeGaugesTest`

#### REQ-TRADE-180 — Flights are counted by kind and outcome, their conflicts by part

- `basetool_traderoute_flights_total{kind,outcome}`, `kind` = `personal`, `mission`, `outcome` =
  `started`, `finished`, `abandoned`, `expired`, counted once they are committed.
- `basetool_traderoute_flight_conflicts_total{part}`, `part` = `position`, `loading`, `route`, one
  per `409` of REQ-TRADE-143 and REQ-TRADE-146.
- No new alert.

**Acceptance**

- [x] A stale tick counts one conflict with `part="loading"`.
  *`FlightsTest`.*

#### REQ-TRADE-181 — Warnings watch the data jobs and, while the switch is on, the engine

All `warning`, each with a promtool rule test that fires and stays silent.

- **Data jobs**, each guarded by its own `basetool_scheduled_job_enabled`, independent of the tool
  switch:
  - `TradeRoutePriceSyncStale`: no successful `uex_price_sync` for 3 hours. `ExternalSyncStale` no
    longer covers prices.
  - `TradeRoutePriceRangeSyncStale`: no complete `uex_price_range_sync` for 15 hours, two runs at
    their latest. Only the ranges are old then.
  - `uex_distance_sync`, `uex_jump_point_sync`, `stop_rating_cleanup` and
    `traderoute_flight_cleanup` join `ScheduledJobStale`.
- **Engine**, only while `basetool_traderoute_enabled == 1`:
  - `TradeRouteSnapshotStale`: a replica's snapshot older than 2 hours, or a replica without one,
    for 10 minutes. New searches and edit steps have by then been failing there for up to about
    2 hours: from 15 minutes after the last good read on at the latest (REQ-TRADE-043), without a
    job that could count as failed. The panel of the snapshot age and the backend log show it
    earlier; the alert's text and its notes say so.
  - `TradeRouteJobFailures`: `failed` plus `lease_expired` above 5 % of all route jobs over
    30 minutes.
  - `TradeRouteSearchLaneSaturated`: more than 20 `search_lane_full` refusals in 15 minutes,
    sustained for 15 minutes.
  - `TradeRouteDeadlineHits`: more than 25 % of the `length="short"` searches ending at the
    deadline over 1 hour, with at least 10 such searches in that hour.
- Long jobs raise no alert; their deadline share and the long slot's refusals show on the dashboard.

**Acceptance**

- [x] Every engine alert stays silent while the switch is off, whatever its metrics.
- [x] `TradeRoutePriceSyncStale` and `TradeRoutePriceRangeSyncStale` stay silent while their job is
  disabled.

**Enforced by:** `trade_route_price_sync_stale_test.yml`,
`trade_route_price_range_sync_stale_test.yml`,
`scheduled_job_stale_trade_route_cleanups_test.yml` (the data jobs),
`trade_route_snapshot_stale_test.yml`, `trade_route_job_failures_test.yml`,
`trade_route_search_lane_saturated_test.yml`, `trade_route_deadline_hits_test.yml` (the engine)

#### REQ-TRADE-182 — The dashboard `16-trade-routes` shows jobs, route jobs and data age

`monitoring/grafana/dashboards/16-trade-routes.json`, with the rows:

- **Data jobs:** last success, duration and items of the six jobs.
- **Route jobs:** rate by type and outcome, split by length and channel; p95 duration by type and
  length; deadline share and cache hits.
- **Refusals:** by reason, the long slot's apart.
- **Data:** snapshot age per replica, price rows by freshness, price ranges by state, the switch.
- **Stop ratings:** reports by scale and outcome (REQ-TRADE-117).
- **Flights:** flights by kind and outcome, conflicts by part and reports of prices entered
  by members (REQ-TRADE-199).

**Acceptance**

- [x] Every panel queries a metric of REQ-TRADE-117, REQ-TRADE-177…180 or REQ-TRADE-199.

**Enforced by:** `TradeRouteMonitoringTest`

### Live update

Each room below is in the frontend's `LiveSyncTopicClass` with its section keys, and in the
backend's registry where the backend publishes, under the section-map parity of REQ-FE-015.

#### REQ-TRADE-183 — `traderoutes:{userId}` carries a member's own route-tool state

- Sections: `jobs` (route-job status, REQ-TRADE-041), `saved` (the saved-route list), `shares`
  ("meine geteilten Routen"), `overheads` (stop overheads and convoy surcharges), `reports` ("Meine
  Meldungen"), `flight` and `flight-history` (REQ-TRADE-144).
- Authorized by a local subject check: the member whose id it is.
- A client's write publishes here as a web write does (REQ-XCH-030).

**Acceptance**

- [x] Saving a route in one tab adds it to the open list of another tab of the member in place.
- [x] Another member's subscribe to the room is refused.

**Enforced by (the room):** `LiveSyncSubscriptionAuthorizerTest`, `LiveSyncTopicTest`,
`LiveSyncTopicRegistryParityTest`, `TradeRouteLiveSyncTest`; **(the list):** `:frontend:testRouteListPagesJs`

#### REQ-TRADE-184 — `traderoutes-unit:{orgUnitId}` and `traderoutes-units` carry the unit route lists

- `traderoutes-unit:{orgUnitId}`, section `list`: authorized by probing the backend's unit-route list
  read, on the pattern of `mission-templates:{orgUnitId}`.
- `traderoutes-units` (global), section `list`: one room for whoever reads every unit, since a socket
  holds only 16 rooms (`REQ-FE-010`). Authorized by `GET /api/v1/trade-routes/unit/reach`, which
  answers `everyUnit` for the caller's active context and names no unit; anybody else is denied, so
  the room tells nobody that a unit they may not see changed something.
- A change of a unit's route is published to both rooms. The page "Routen" subscribes to the one
  room when its member reads every unit, otherwise to one room per unit it shows.
- When a room is denied, the page says that not every unit updates by itself.

**Acceptance**

- [x] A member who reads only some units is denied the room of all units.
- [x] A denied room shows its hint.
- [x] A unit route saved by one member appears in place in another member's open unit list.

**Enforced by:** `LiveSyncSubscriptionAuthorizerTest`, `TradeRouteLiveSyncTest`,
`:frontend:testRouteListPagesJs`

#### REQ-TRADE-185 — `mission:{id}` gains the sections `routes` and `flight`

- `routes`: a mission's routes, their order and fleets (REQ-TRADE-112), and whether they are frozen
  (REQ-TRADE-197); `flight`: its mission flights (REQ-TRADE-144). Authorized as the room is.
- The start and the end of a mission flight announce both sections to the mission's room, as the list of the
  routes shows whether a route is flown. Every other change of a flight announces `flight` alone.
- A change of `routes` also reaches `operation:{id}` with its section `missions` when the mission
  belongs to an operation, so the operation's list follows (REQ-TRADE-104).

**Acceptance**

- [x] A reorder by one manager reorders the open "Routen" tab of every viewer in place.

**Enforced by:** `TradeRouteLiveSyncTest`, `MissionFlightAuditTest`, `:frontend:testMissionRoutesPageJs`

#### REQ-TRADE-186 — `traderoutes-data` announces a new data version

- A global room with the section `data`, published when a replica builds a new data version
  (prices, geometry, rating aggregates). Authorized by a local role check (`KRT_MEMBER` or
  `ADMIN`). Only the backend publishes it; the relay drops a browser's frame.
- An open route page shows "new prices – check route" and changes nothing by itself
  (REQ-TRADE-008); the stop ratings page swaps its aggregates in place.
- A shared route is a frozen copy and has no room; a revoke does not touch a recipient's open page.
- While the switch is off nothing publishes into these five rooms' trade-route sections.

**Acceptance**

- [x] A price sync shows the hint on an open route page and swaps the aggregates on an open stop
  ratings page.
- [x] A browser's frame for the room reaches nobody.

**Enforced by (the room):** `LiveSyncWebSocketHandlerTest`, `LiveSyncSubscriptionAuthorizerTest`,
`TradeRouteLiveSyncTest`

**Enforced by:** `TradeRouteLiveSyncTest`, `:frontend:testRoutePlannerJs`,
`:frontend:testRouteListPagesJs`

### Route on the starmap

#### REQ-TRADE-187 — Every leg carries its path as starmap objects

- A route result carries for each leg its **leg path**: the ordered starmap objects the engine
  computed the leg over, from the object that gives the departure stop its position
  (REQ-TRADE-010) over the quantum-travel waypoints (REQ-TRADE-012) and the gateways
  (REQ-TRADE-029) to the object of the next stop. A round trip's return is a leg like the others.
  The travel model computes it once per leg, with its duration; the result takes both together.
- The leg path is the one the leg's duration was computed on, so a map draws it without computing a
  path of its own.
- Between two surface places of one body the leg path names both places and marks the leg as an
  **arc** (REQ-TRADE-010), and a map draws it as one.
- An end or gateway without a linked starmap object stands in the path as a gap that names its
  terminal, or the orbit at its end of the jump connection. The map draws it as REQ-TRADE-190 says.
- **A path never names a hidden object for a terminal or a gateway.** A terminal whose place players
  do not see on the starmap stands in the path as such a gap too. Distance and time keep the position
  of the hidden place, and two terminals at it are still one place.
- The route snapshot keeps the leg paths (REQ-TRADE-080), so stored routes and flights carry them.
- The exchange result does not carry them (REQ-TXCH-013).
- The starmap (`starmap.md`) draws it as the route view (REQ-TRADE-188 to 194) and the small map
  (REQ-TRADE-195).

**Acceptance**

- [x] A leg around a planet names its waypoint, a cross-system leg its gateways in order (`DetourTest`,
  `CrossSystemLegTest`).
- [x] Within one system, the distances between the objects of a leg path, less the radius of a body at an
  end, add up to the distance the leg's duration was computed on; for an arc the leg carries the arc's
  length instead (`DetourTest`, `LegWithinSystemTest`).
- [x] A stop without a linked starmap object leaves a gap that names its terminal, not a missing leg
  (`RouteDescriberTest`).
- [x] A leg to a terminal at a hidden place keeps its distance and leaves such a gap
  (`LegWithinSystemTest`, `CrossSystemLegTest`).

#### REQ-TRADE-188 — A route opens on the starmap from every place that shows one

- Every route view offers "Auf der Sternenkarte"; the map leads back with "Zur Route", and "Route
  schließen" ends the route view. **Sources:** a computed result with its alternatives and edits,
  saved, shared, unit and mission routes, the member's running flight and a running mission flight.
  Entries of "Meine Flüge" have no such action.
- From a route page the map shows exactly the state shown there, edits included.
- An opened saved or unit route shows its page's state in the same tab, without a link, like a computed
  result; the lists of saved and unit routes carry the link to the stored state (REQ-TRADE-193). A
  mission route always opens with its link, so with its binding plan.
- The map grants no right of its own: whoever may read the route or watch the flight sees it.
- **One route at a time.** The short list of REQ-TRADE-189 switches between the alternatives of a
  result or the routes of a mission. Another route of a mission takes the place of the open one once it
  is read; when it is gone, the open one stays. A route chain with its transfer legs is not drawn.
- Route and stop-rating pages show the map symbol of REQ-MAP-034 behind their place names.

**Acceptance**

- [x] Each source opens on the map with the stops and state of its page, and leads back to it
  (`route-sources-on-map.test.mjs`, `TradeRoutePageRenderTest`).
- [x] A member who may not read a unit route does not see it on the map either
  (`UnitRoutesControllerTest`, `route-on-map.test.mjs`).
- [x] The stops of a result and of a mission's stored plan, the list and the page of the rated places and
  the member's report on a place carry the symbol behind the name, and a redraw keeps it
  (`route-planner.test.mjs`, `mission-routes-page.test.mjs`, `route-lists-page.test.mjs`).

#### REQ-TRADE-189 — The route view shows numbered stops, the flown path, warnings and a short list

- The route view is a map layer (REQ-MAP-031) and works in all three views.
- **On the map:** each leg as a solid light blue line (`--color-info-text`) with its direction, stops
  with a number badge at the corner of their symbol, quantum waypoints as small dots, the gateways used,
  a warning sign at a stop with a high danger rating or an active mark and at a leg with a detour.
- Several stops at one place share a badge: "1 · 5", from four on "1 · 5 · +2". A way there and back
  runs as two parallel lines, each on the right in flight direction.
- The line ends at the visible gateway station, not at its hidden jump point; without a station a small
  waypoint names the jump connection. Two surface places of one body are joined by the arc.
- **Short list:** per stop its name and what is bought and sold, per leg its duration and distance in
  Gm. Prices and loading times stay on the route page. The list is the way for keyboard and screen
  reader.
- Every number comes from the route result; the map computes none.

**Acceptance**

- [x] A route that visits a place twice shows one badge with both numbers and two lines
  (`route-on-map.test.mjs`, `starmap-ways.test.mjs`).
- [x] The short list names every stop and leg the map draws, and every one it cannot draw
  (`route-on-map.test.mjs`).

#### REQ-TRADE-190 — A stop without a position stands at its body, or the drawing breaks off there

- If UEX names the planet or moon of a stop without a position, its number stands dashed at that body
  with a dashed line and "genaue Position unbekannt". Otherwise the line breaks off before it and starts
  again at the next stop that has a position.
- The same holds for a stop whose place the map does not show to the caller. The route result names the
  starmap object of the body, only a visible one. A state stored without it shows such a stop as one
  without a body.
- A leg without a known way (REQ-TRADE-012) is one dashed line between its stops.
- The short list names the stop in both cases.

**Acceptance**

- [x] A stop known to lie on a moon stands dashed there; a stop without any body leaves a break
  (`StoredTradeLabelsIntegrationTest`, `route-on-map.test.mjs`).

#### REQ-TRADE-191 — A route across systems shows its part in each system

- The overview shows the chain of systems with the stop numbers in each. A system shows its own part;
  at the gateway the line ends in a mark such as "weiter nach Pyro · Stopp 3", which leads there.
- A route within one system opens in that system, any other in the overview. Where the address names an
  object, or the member moved or began to measure while the route was read, the level stays theirs.
- *Schema* draws direct arrows from stop to stop with duration and Gm, leaves waypoints out and names
  the number of jumps; gateways stay. In *3D* lines and stop numbers shine faintly through the globe,
  and choosing a stop turns the globe to it.

**Acceptance**

- [x] A route through two systems can be followed from the first to the last stop by the marks alone
  (`route-on-map.test.mjs`, `starmap-ways.test.mjs`).

#### REQ-TRADE-192 — Beside a route the rest of the map steps back but stays usable

- Places off the route are drawn at 45 % opacity and without names, and can still be chosen. Celestial
  bodies keep their names. Orange stays with the selection.
- Stops, waypoints and gateways of the route are never grouped and no filter hides them. Filters, search
  and stock work as usual and are not changed by the route.
- Measuring (REQ-MAP-008) started while a route is open comes to the front as a dashed white line with
  letters, and the route steps back; stops can be measuring points. "Beenden" brings the route back.
  Opening a route ends a measurement that ran before; one the member starts while the route is read
  stays. A reload and a step back or forward in the browser open nothing anew, also on an entry the
  member left before the route was there: level and measurement stay as they are.

**Acceptance**

- [x] Opening and closing a route leaves filters, layers and selection as they were
  (`route-on-map.test.mjs`).
- [x] Opening a route, a computed one too, ends the measurement from before and leaves one the member
  starts meanwhile (`route-on-map.test.mjs`).

#### REQ-TRADE-193 — A stored route or flight has a map link, a computed or shared one has none

- The map's address (REQ-MAP-033) names a saved, unit or mission route or a flight by kind and id, a
  mission route with the id of its mission too. The flight of a mission route is named by the mission and
  that route, so its link shows whichever flight runs there; without one it answers like a flight that does
  not exist. The link shows the **stored** state with its age, starts
  no route job and writes nothing; a saved route does not count as opened. A mission route shows its
  binding plan. The age counts from the time request and stops were stored; for a saved route from
  before that time was kept, from when it was last opened.
- A stored route that others change or delete follows on the open map without a reload, and level and
  selection stay (REQ-FE-010). When the open mission route is deleted while the member waits for another
  one of the mission, that one still takes its place; only without it does the route view close.
- A computed or shared route lives in the browser tab: it survives a reload and has no link, so a new
  tab opens the starmap without it. A share code never appears in the map's address (REQ-TRADE-089).
- The map warns of a dangerous stop by the rating that counts by the order of requests (REQ-TRADE-131), on
  every route and flight but the routes of a mission that is over (REQ-TRADE-197). What the map read
  counts for the details of the place too (REQ-TRADE-196). Until a rating is read, a stored route or a
  flight shows the danger the server sent with it, and a computed or shared one none, as the tab keeps it
  without combined ratings (REQ-TRADE-125). A refusal takes the danger away until the server sends one
  again, with the ratings or with a route that is read later (REQ-TRADE-131).
- A route the caller may not read and one that does not exist answer alike: the map opens with „Route
  nicht gefunden". This holds for mission routes on the map too, although their API tells `403` from
  `404`: a link may come from anyone, and the map must not confirm that a mission exists.
- While the tool is switched off, a link opens the map with the note of REQ-TRADE-168 instead.

**Acceptance**

- [x] A foreign and a deleted route id give the same answer (`route-on-map.test.mjs`).
- [x] A link to a stored route starts no job and does not count as opening it
  (`SavedRouteServiceTest`, `route-on-map.test.mjs`).
- [x] No address of the map contains a share code (`route-on-map.test.mjs`).
- [x] A computed or shared route survives a reload of the map and is gone once it is closed
  (`route-on-map.test.mjs`).
- [x] A route on the map warns of danger by the ratings of today, and says the same as the details of the
  place after new data. The tab stores no combined rating (`route-ratings-on-map.test.mjs`).

#### REQ-TRADE-194 — A running flight moves on the map and can be stepped there

- Done legs are muted, the current stop or leg is highlighted, and a ship sign stands at the stop or in
  the middle of the leg, beside the warning sign of a detour. It marks the step, not the ship's real
  position. The list says "Hier bist du" there, and "Hier ist der Konvoi" for the flight of a mission,
  whose reader need not be aboard.
- The view changes in place through the rooms of REQ-TRADE-144. An open unit or mission route shows the
  hint "Route geändert" instead.
- Whoever may fly the flight (REQ-TRADE-137) gets "Angekommen", "Zurück" and "Stopp erledigt" on the map.
  With open loading jobs the last reads "Ladeaufträge abhaken (n)" and opens the flight view over the
  map, as at the last stop. Ticks, marks, abandoning and finishing stay in the flight view.
- The buttons use the existing calls with the rule for repeated and outdated steps (REQ-TRADE-138) and
  the flight's own audit rules; the map adds no event. A reader watches without buttons, and the buttons
  come and go with the member's part in the crew.
- The running flight of a mission route leads to the map from its card in the opened plan and from its
  flight view. The map follows it through the room of the mission and tells changes of others, both from
  when the route shows until the flight ends or the route is closed, and as long as the flight view over
  the map shows a flight, not its end page. When the room lets a member go who lost access, the map reads
  the flight once more. After the route was closed the map still says when a step without an answer counts
  after all, or when its flight is over or no longer visible to the member; the return to the page reads
  that flight as well. That such a step did not arrive shows only while the route is open.
- The flight view over the map closes with its route, as when the member goes back in the browser. After an
  ended flight it stays with the end page or turns to the next flight.
- The convoy takes one step at a time: the buttons rest until a step is answered and for the moment
  after it (REQ-TRADE-156), so a double tap takes one step. A button is about the step it was drawn for.
- The buttons of the flight stand over the end of the list, which scrolls the current stop or leg clear of
  them and of the notice beside them. The entry stays in view when the list loses room, unless the member
  scrolled it away, and the focus on a button does not move the list. Behind the details of a place, a
  search, a measurement or a lowered sheet the list keeps its place; a step taken meanwhile is scrolled to
  once the list shows again. On a phone held sideways the half-open sheet may have room for the buttons
  alone; the bar of the running flight names the stop there, and the sheet at full height shows the entry.
  "Zur Route" and "Route schließen" follow at the end of the list.
- After a step the keyboard focus stands on the row of the buttons, so a second Enter does nothing and
  Tab finds the first one.
- Why a step does not count stands beside the buttons until the flight moves on or the next step is
  answered, also when the member may not step the flight any more and the buttons are gone. On a phone
  held sideways the reason why a step was refused shares their row, so both show in the half-open sheet.
- What became of a write without an answer (REQ-TRADE-156) stands in the bar of the running flight
  (REQ-TRADE-161). A mission flight has no bar, so there it stands above the buttons with "Ausblenden",
  before the reason why a later step does not count; on a phone held sideways the member may have to scroll
  to it.
- When the flight ends, also with its deleted mission, the route stays with "Flug beendet", without buttons
  and without the link to the flight. Another flight of the member does not take its place.
- A flight the member may no longer see leaves the map, which says so once. One that was gone or hidden
  before the map opened reads "Route nicht gefunden". While the route tool is off or the server does not
  answer, the flight stays as it was read last, and a step says why it does not count. A step the server
  answers as over or hidden alike, whose read then fails (REQ-TRADE-156), takes the flight off the map too.
- A member who comes back to the page has the shown flight read again.

**Acceptance**

- [x] A step on the map reaches the open flight view of another crew member in place, and the reverse
  (`mission-flight-on-map.test.mjs`).
- [x] Two devices that take the same step move the flight once (`flight-on-map.test.mjs`).
- [x] A second Enter after a step does nothing (`flight-on-map.test.mjs`).
- [x] A list that loses room keeps the entry of the step in view (`flight-on-map.test.mjs`), and the focus
  on a button leaves the list where it is (`TradeRoutesE2eTest`).
- [x] A list the member scrolled is where they left it after the details of a stop
  (`flight-list-in-view.test.mjs`, `TradeRoutesE2eTest`), and shows a step taken behind them or under a
  lowered sheet (`flight-list-in-view.test.mjs`).
- [x] A reader's map carries no step button (`mission-flight-on-map.test.mjs`).
- [x] A step without an answer gets its word from the next states of the flight, and who left the crew
  reads why their step does not count (`mission-flight-on-map.test.mjs`).
- [x] A closed or ended route tells no change of its flight (`mission-flight-on-map.test.mjs`).
- [x] The flight view over the map follows the next flight after the end on the map, and closes with its
  route. Its end page tells nothing of the next flight (`mission-flight-on-map.test.mjs`).
- [x] The return to the page tells what became of a step whose route was closed
  (`mission-flight-on-map.test.mjs`).
- [x] A flight that is opened again, as by going back and forward, tells the end of its step once
  (`mission-flight-on-map.test.mjs`).
- [x] A deleted mission ends its flight on the map and a hidden one takes it off, at a signal and at a step,
  also with the flight view over the map (`mission-flight-on-map.test.mjs`).
- [x] A step answered as over or hidden takes the flight off the map only while no read tells which, with one
  sentence (`mission-flight-on-map.test.mjs`).

#### REQ-TRADE-195 — A small map accompanies each route

- The planner's result, the route page, the expanded plan of a mission route and the flight view show a
  small map: the top view of the route view without controls. Choosing it opens the starmap with the
  route.
- A route across systems has one field per system flown through, in flight order; choosing a field opens
  that system. On a phone the fields lie side by side, about 130 px high, and scroll sideways with the
  next one showing at the edge.
- It loads only once it is visible, and its failure leaves the page usable: the field then says so and
  still leads to the starmap. It reads only the star systems the route touches.
- In the flight view it stands below the next stops and marks the step like the starmap; the timeline
  of "Route anpassen" and the flight view over the starmap go without it.
- In the expanded plan of a mission route the map belongs to the stored plan, not to the route computed
  on today's data beside it, because the starmap shows the stored one.

**Acceptance**

- [x] A page whose small map stays off screen requests no map data (`route-maps.test.mjs`).
- [x] A route across systems shows one field per system flown through, in flight order
  (`route-maps.test.mjs`).

#### REQ-TRADE-196 — The place details of the starmap show the ratings

- The head of a place shows its danger rating; *Handel* shows the bug rating of each terminal and the
  availability per commodity and side, each with the value, the members and the age of
  REQ-TRADE-126; the distribution stands on the place page only. Too few reports and none read alike,
  "Noch zu wenige Meldungen", without a value or a count (REQ-TRADE-125).
- "Melden" at a terminal opens the dialog of REQ-TRADE-130 with the place's danger, the terminal's bugs
  and the availability of a commodity and side picked there, each optional. A link in the head leads to
  the place's page (REQ-TRADE-129).
- The member's own newest report stands beside each aggregate (REQ-TRADE-127). A place without a
  commodity terminal has no ratings. An object that stands in for the unlinked place of a terminal, such
  as a planet or a jump point, is no rated place (REQ-TRADE-116): it shows no danger and offers no
  danger report. A terminal the route tool does not know, such as one that only buys raw ore, shows no
  ratings and offers no report. The answer with the ratings lists the rated places and terminals, by
  the rule a report is checked with. Without an answer the details stand as they are.
- The map holds the ratings once for all it shows. It reads them again when a place or a route opens, with
  new data, after a report of the member, on the return to the page and, while nobody answers, after a pause
  as in REQ-TRADE-156. What it holds shows until the answer comes. While neither a place nor a route shows
  them it reads none and drops what it holds, unless a flight view is open over the map. That view reads
  its ratings again on the same occasions (REQ-TRADE-131), and shows what the map reads at once. A member
  who was refused them is asked for again only with new data and on the return to the page.
- A route of a mission that is over shows no ratings (REQ-TRADE-197), so the map reads none for it until
  the mission is opened again.
- They show to whoever may use the route tool (REQ-TRADE-165), and only while the switch is on
  (REQ-TRADE-168). The map requests no ratings for a viewer outside the permitted roles.
  When the tool was unavailable on page load or a read is refused, the map checks the switch
  before requesting ratings again, including on return, reconnection or a route data update.
  The web proxy exposes only the switch to permitted roles and marks the answer `no-store`.

**Acceptance**

- [x] A member without access to the route tool, and any member while the switch is off, sees no rating
  on the map (`route-ratings-on-map.test.mjs`).
- [x] A sent report shows at once as "deine Meldung" (`route-ratings-on-map.test.mjs`).
- [x] The map reads the ratings for a mission route only while its mission is not over
  (`route-ratings-on-map.test.mjs`).
- [x] Ratings whose first read failed show after a later one (`route-ratings-on-map.test.mjs`).
- [x] The map offers a report only for a place and a terminal the server takes one for
  (`route-ratings-on-map.test.mjs`, `StopRatingRulesTest`).
