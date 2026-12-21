> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-21.
> **Owner area:** TRADE · **Related ADRs:** [ADR-0470](../adr/0470-trade-routes-run-on-an-own-engine-over-the-synced-uex-prices.md),
> [ADR-0471](../adr/0471-route-durations-come-from-an-own-travel-time-model-on-p4k-drive-data.md),
> [ADR-0472](../adr/0472-the-route-search-is-pure-java-without-a-native-solver.md),
> [ADR-0473](../adr/0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md),
> [ADR-0474](../adr/0474-convoy-routes-share-one-stop-sequence-with-cash-per-ship.md)
> **Status:** Specified, not implemented. The decisions come from the wayfinder map
> [#3450](https://github.com/krt-profit/basetool/issues/3450); building them is the implementation
> epic under the roadmap item [#2824](https://github.com/krt-profit/basetool/issues/2824).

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

Configurable values below are Spring properties of the `traderoute` module, bound and validated at
startup; a value given here is the default.

## Requirements

### Data basis

#### REQ-TRADE-001 — The route tool computes on the synced UEX prices with its own engine

Routes are computed by the Basetool's own engine on the locally synced UEX commodity prices
(`material_price`) and terminals ([ADR-0470](../adr/0470-trade-routes-run-on-an-own-engine-over-the-synced-uex-prices.md)).

- UEX `/commodities_routes` is neither synced nor used.
- A route request, an edit step or a recomputation never calls UEX; it reads local data only.
- Every UEX endpoint the route tool needs is called without a token.

**Acceptance**

- [ ] No code path of the `traderoute` module reaches the UEX client; an ArchUnit rule holds it.

#### REQ-TRADE-002 — Commodity prices sync hourly

Commodity prices have a sync job of their own, hourly by default (`traderoute.prices.interval`):
one `/commodities_prices_all` call that replaces the price step of the daily UEX sweep. Every other
UEX dataset keeps its daily schedule. A failed run keeps the last stored prices.

**Acceptance**

- [ ] The price job runs on its own interval and the daily sweep no longer writes prices.
- [ ] A failed price run leaves the stored prices and the data version unchanged.

#### REQ-TRADE-003 — A price row stores UEX's inventory grade per side

`material_price` stores UEX's inventory grade 0–7 for the buy side and for the sell side (current
value only), replacing the Boolean that maps `status == 1` to "sells". Grade 0 means the side is not
traded at that terminal. The buy side is the side where the member buys and the terminal sells.

**Acceptance**

- [ ] A synced row keeps both grades; a buy-side grade 1 reads as out of stock, not as "sells".

#### REQ-TRADE-004 — A price is fresh, stale or expired by its UEX report time

A price's age is UEX's report time of the row (`date_modified`, stored as `uexUpdatedAt`), not the
sync time.

| Band | Age | Effect |
| --- | --- | --- |
| Fresh | up to 7 days (`traderoute.prices.fresh-days`) | used |
| Stale | over 7 up to 15 days (`traderoute.prices.expire-days`) | used and marked at the stop |
| Expired | over 15 days | never enters a route |

**Acceptance**

- [ ] A row is classified by `uexUpdatedAt` at both limits; an expired row never reaches the engine.

#### REQ-TRADE-005 — "Probably available" is a fresh row whose grade leaves room

A price row is probably available when it is fresh and its grade leaves room: buy side grade at
least 3, sell side grade at most 5 (`traderoute.availability.min-buy-grade`,
`traderoute.availability.max-sell-grade`).

**Acceptance**

- [ ] The predicate holds at both grade limits and rejects a stale row.

#### REQ-TRADE-006 — Sold out and no demand come from the data or from the member

A planned purchase is **sold out**, and a planned sale has **no demand**, when:

- the data says so whenever a route is opened or rechecked: buy grade 1, stock below the planned
  quantity, or the price row gone; mirrored on the sell side (grade 7, demand below the plan, row
  gone). Stock or demand below the plan shows "~X SCU left" instead;
- or the member marks the stop so on their own route. The mark is route-local; it is never shared
  with other members or sent to UEX.

Both open the alternatives of the editing section.

**Acceptance**

- [ ] Each data case marks the stop; a lower stock shows the remaining quantity instead.
- [ ] A member's mark appears only on that member's route.

#### REQ-TRADE-007 — The data basis is the current stock, without restock

The engine uses the current stock and demand only (`scu_buy`; `scu_sell_stock` / `scu_sell`). It
estimates no maximum stock and no restock rate; the offline shop inventories of the P4K are not
used for stock.

**Acceptance**

- [ ] No route figure depends on a restock assumption.

#### REQ-TRADE-008 — A route shows the age of its prices and offers a recheck

Each planned commodity at a stop shows its price age, stale ones marked as on the material detail
page. The route header shows the time of the last successful price sync. After a price sync an open
route page receives a live-sync hint "new prices – check route"; the route never changes by itself,
the recheck runs on the member's click.

**Acceptance**

- [ ] A price sync during an open route shows the hint without changing the route.

### Travel and loading time

The model is recorded in [ADR-0471](../adr/0471-route-durations-come-from-an-own-travel-time-model-on-p4k-drive-data.md).

#### REQ-TRADE-009 — A route's duration is the sum of its stops, legs and crossings

Route duration = Σ stops (unloading + loading + stop overhead, plus the convoy terms of
REQ-TRADE-038) + Σ legs (jump overheads + quantum travel) + Σ jump-tunnel crossings. Every time is
shown as an estimate ("≈") with its breakdown.

**Acceptance**

- [ ] The duration equals the sum of its shown parts on a route with a crossing and a convoy.

#### REQ-TRADE-010 — Distances come from starmap positions, then from UEX orbit distances

- A leg's distance is the straight line between **P4K starmap positions** (`starmap_object`, metres
  in the system frame). A place's position is that of its nearest linked ancestor: terminal → space
  station / city / outpost → moon / planet (REQ-P4K-035).
- **Fallback:** UEX `/orbits_distances`, synced by a daily job of one call per ordered pair of
  systems. It serves a leg whose end has no position: one jump over the orbit-to-orbit distance in
  whole Gm, no obstruction check, marked estimated. Two stops in one orbit (0 Gm) get no quantum
  time, only their overheads. `/terminals_distances` is not used.
- With neither source the leg, and the route's duration, are **unknown**. The review case for an
  unlinked place (REQ-P4K-035) closes the gap.

**Acceptance**

- [ ] A leg uses the position chain, else the orbit distance marked estimated, else stays unknown.

#### REQ-TRADE-011 — Quantum travel follows the two-stage model of the effective drive

- In-flight time follows the two-stage model: constant acceleration `stageOneAccelRate` up to
  `engageSpeed`, then an acceleration rising linearly to `stageTwoAccelRate` as the speed reaches
  `driveSpeed`, cruise, and a mirrored deceleration; a jump too short to reach cruise turns at half
  distance (bisection). Accelerations are m/s² and speeds m/s by p4kx's convention.
- The first jump of a leg adds `spoolUpTime` plus the alignment and calibration allowance
  (`traderoute.time.alignment`); each further jump adds `max(cooldownTime, spoolUpTime)` plus the
  allowance.
- The drive values come from the P4K import of the drive's item.

**Acceptance**

- [ ] The model reproduces reference times for a short, a medium and a long jump.
- [ ] A leg of two jumps adds both overheads.

#### REQ-TRADE-012 — A jump line avoids obstruction spheres over quantum-travel waypoints

- A jump line must not cross a body's obstruction sphere; otherwise the leg takes the shortest path
  over quantum-travel waypoints (`validQuantumTravelDestination`), each extra jump with its own
  acceleration, deceleration and overhead.
- The radii (`obstructionRadius`, `arrivalRadius`, `adoptionRadius` of
  `definitions.starmapObjects.rows[].quantumTravelData`) are metres, compared directly with the
  system-frame distances. A radius counts only when present and finite; an explicit zero is kept;
  a body without a stated obstruction radius is no obstacle and its legs carry no detour.
- An object flagged `ignoreAsRoutingObstacle` never obstructs; one flagged `blockTravel` is never a
  waypoint.
- A surface stop's own body does not obstruct its legs; ascent and descent belong to the stop
  overhead. Orbital (spline) jumps are not modelled.

**Acceptance**

- [ ] A leg through a planet takes a waypoint; a leg past a body without a radius goes straight.

#### REQ-TRADE-013 — A jump-tunnel crossing costs one global constant

A crossing costs `traderoute.time.crossing` (5 min: approach, tuning, tunnel, exit). There is no
per-connection value; queues at a jump point are not modelled.

#### REQ-TRADE-014 — A stop costs an overhead per stop kind, which a member may override

The stop overhead covers ship retrieval, take-off, ATC, atmosphere and landing, arrival and
departure together, loading excluded. Its default is set per stop kind
(`traderoute.time.stop-overhead.*`: space station 4 min, outpost 5 min, city 10 min, other 5 min).
A member may override each kind for their own routes (REQ-TRADE-027). Two terminals of one place in
a row cost their loading only, no second overhead.

**Acceptance**

- [ ] A member's override replaces the default in their own routes only.

#### REQ-TRADE-015 — Loading time follows the loading mode; the auto-load fee is shown, not deducted

- **Auto-load:** per loading job, the base time plus the seconds per box from the game's cargo
  loading record (`cargoLoadingGlobals` of the P4K import; 120 s base, 2 s for a 1 SCU box up to
  18 s for a 32 SCU box in 4.10.0), the same for unloading. Unloading and loading at one stop are two
  jobs and add up.
- **Box mix:** the largest box size that both the terminal (`max_container_size`) and the ship
  allow, filled largest first. An unknown terminal size falls back to the ship's largest box; a ship
  without a box-size list takes the terminal's maximum, marked estimated.
- **Freight elevator:** `traderoute.time.elevator-per-box` (20 s) with the same box mix.
- **Loading dock:** `traderoute.time.dock-per-transfer` (5 min) per transfer.
- The time of a stop uses the fastest allowed loading mode its terminal offers (REQ-TRADE-023).
- **Auto-load fee:** shown at each auto-load job from `shopCommodityGlobals` (base price plus the
  price per box size). It is not deducted from the profit and plays no part in the optimisation.

**Acceptance**

- [ ] An auto-load job's time matches the record for a mixed box set.
- [ ] The fee is shown and the route's profit does not change by it.

#### REQ-TRADE-016 — A gap is estimated and marked; a missing distance stays unknown

- One marker, **estimated**, on the route and on the affected leg or stop, with its reason: UEX
  orbit distance, substitute drive, default loading values, missing box-size list.
- A drive missing one of the model fields, or failing the plausibility check (`engageSpeed ≥
  driveSpeed`, an acceleration of 0), is replaced by the **median of the complete drives of the same
  size**.
- Loading values not imported fall back to configured defaults with the 4.10.0 values.
- A route with an unknown leg has an unknown duration: the time objectives skip it, maximum profit
  without a time limit shows it with "time unknown". Estimated routes compete normally.
- A route shows the game version of its drive data.

**Acceptance**

- [ ] Each gap reason sets the marker; an implausible drive is replaced by the size median.

### Ships

#### REQ-TRADE-017 — A route request carries a list of one to ten ships

- A request carries a **ship list** of 1 to 10 ships. An entry is a catalogue ship type with a count
  ("3× Caterpillar") or one of the member's own hangar ships; each ship has its own effective drive
  (REQ-TRADE-019), reserved SCU and optional starting capital. A count of k means k identical ships,
  each with the entry's starting capital. Two or more ships make a convoy (REQ-TRADE-038).
- Other members' hangar ships enter only through a mission route's route fleet.
- A hangar ship counts as its type, plus its stored loadout once hangar loadouts exist (#2820). Its
  location neither sets nor presets the start.
- **Offered types:** spaceships (`vehicle_kind = SPACESHIP`) with a cargo capacity above 0
  (REQ-TRADE-018) and a quantum drive. Quantum-capable means the type's default port tree has a
  `QuantumDrive` port; a type without a port tree falls back to UEX `is_quantum_capable`.

**Acceptance**

- [ ] A list of 11 ships, another member's hangar ship or a type without a quantum drive is refused.

#### REQ-TRADE-018 — Cargo capacity is the P4K freight, minus the reserve

- The capacity of a type is P4K `cargo.freight.scu` when the freight total is complete. Otherwise it
  is `ship_type.scu` (REQ-P4K-031), and a type UEX flags `is_mining` and not `is_cargo` is not
  offered, since UEX lists its ore capacity as `scu`.
- The route plans with the capacity minus the ship's **reserved SCU** (0 by default, at most the
  capacity).
- A stored loadout whose cargo modules change the capacity replaces the type's value (#2820).
- Box sizes exclude nothing; they only shape the loading time (REQ-TRADE-015). `ship_type.container_sizes`
  is parsed into a list like `material_price.container_sizes`.
- Neither the loading dock nor the landing-pad size is derived from the ship.

**Acceptance**

- [ ] A complete freight total wins; an incomplete one falls back with the mining exclusion.
- [ ] The reserve lowers the planned capacity and cannot exceed it.

#### REQ-TRADE-019 — The effective drive is the request's, else the loadout's, else the default

- **Precedence:** the drive chosen in the request > the stored loadout's drive of the chosen hangar
  ship, with a crafted drive's instance values over the item's (#2820) > the type's default drive
  (the default item of its `QuantumDrive` port).
- **Choice:** only fitting drives, by p4kx's advisory fit rule: type and subtype match ignoring
  case, an empty or `UNDEFINED` item subtype fits any subtype, the size lies within the port's
  minimum and maximum (item size 0 is not held against it, a maximum of 0 means none); tags are not
  checked. The type's default drive always fits.
- A known port whose default item is missing or lacks a model field takes the size median of
  REQ-TRADE-016, marked estimated. A type without a port tree has an unknown duration until the
  member picks a drive; the picker then offers every size without a fit check, with a note.

**Acceptance**

- [ ] The precedence holds; a non-fitting drive is refused; a missing default takes the median.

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
  with a start terminal returns to it.

**Acceptance**

- [ ] n outside 2…search limit, and a round trip with an end terminal, fail validation.

#### REQ-TRADE-021 — The objective is maximum profit, profit per hour or fastest

- **Maximum profit**, with an optional time limit.
- **Profit per hour** (the default).
- **Fastest**, with a mandatory minimum profit.
- A route with an unknown duration is skipped under profit per hour, fastest and maximum profit
  with a time limit. While a ship of the list has no known drive, the time objectives and the time
  limit are disabled.
- Profit and duration are those of the whole list: the convoy total and the convoy duration.

**Acceptance**

- [ ] "Fastest" without a minimum profit fails validation; unknown durations are skipped as stated.

#### REQ-TRADE-022 — Each ship pays from its own cash at hand

A ship's optional starting capital in aUEC (empty: unlimited) funds its purchases. Every purchase
is paid from that ship's cash at hand at the stop: its capital minus its purchases plus its sales so
far. One ship's money never funds another ship's purchase. No member balance presets the field.

**Acceptance**

- [ ] A route whose later purchase needs an earlier sale is planned only when the sale comes first.

#### REQ-TRADE-023 — Place filters limit where stops lie

- **Systems** (multi-select, empty: all) limit where stops lie, not which systems a leg crosses.
- **Location kinds:** space station, city, outpost, other; all by default. The kind is derived from
  the terminal's place: a terminal linked under a space station (jump-point stations included), a
  city or an outpost takes that kind; any other terminal (directly under a planet, moon, orbit or
  point of interest) is "other". Where the starmap link is missing, UEX's `space_station_name`,
  `city_name` and `outpost_name` decide in that order.
- **Allowed loading modes:** auto-load, loading dock, freight elevator; all by default. A stop needs
  one allowed mode its terminal offers.
- **Refuelling:** "only stops with refuelling", off by default; reads `terminal.is_refuel`, else the
  place's `has_refuel`; unknown counts as no.
- **Armistice:** "only armistice stops", off by default. **Monitoring:** any / monitored only /
  unmonitored only, any by default. Both read the place's UEX `is_armistice` and `is_monitored`.
- Every stop shows its refuelling, armistice and monitoring symbols whatever the filters.

**Acceptance**

- [ ] Each filter removes exactly the terminals it names; the kind derivation covers every branch.

#### REQ-TRADE-024 — Exclusions beat everything; forced terminals beat the place filters

- An **excluded terminal** is never a stop and beats every other setting.
- A **forced terminal** must be a stop, at a position the engine picks. It holds even when it fails
  a place filter, and is marked.
- A place can be added to either list with all its terminals in one step.
- Forced terminals plus start and end terminal are at most n; otherwise validation fails.

**Acceptance**

- [ ] A forced terminal outside the filters is a marked stop; an excluded one never appears.

#### REQ-TRADE-025 — Commodity filters: categories, include, exclude, illegal and warning

- **Categories:** a multi-select over the P4K resource-group tree (REQ-P4K-025); a group includes
  its subgroups; empty means all. A commodity without a group enters only when no category is chosen.
- **Only these commodities** overrides the categories; **excluded commodities** beat every other
  setting.
- **Illegal** commodities are off by default ("allow illegal commodities"); allowed ones are marked.
  The engine does not assess scan risk.
- **Warning commodities** (`is_volatile_qt`, `is_volatile_time`, `is_explosive`, `is_buggy`) are
  off by default; allowed ones carry their warning symbol with the reason.
- A commodity on the include list holds despite the category, illegal and warning settings and is
  marked.

**Acceptance**

- [ ] Each setting removes or admits exactly the commodities it names, in the stated precedence.

#### REQ-TRADE-026 — Data quality and rating thresholds narrow the offers

- **Probably available** (REQ-TRADE-005) is a switch, off by default. On, only probably available
  rows enter; off, stale rows and tight grades enter too, marked. Expired rows never enter.
- **Rating thresholds**, all off by default: at most danger X, at most bugginess Y (per place or
  terminal), at least availability Z (per commodity at a terminal and side). A threshold excludes
  only where the aggregate reached its minimum number of members; the ratings are always shown.
  Thresholds move in half steps. The ratings themselves are specified in the stop-ratings section.

**Acceptance**

- [ ] A threshold leaves an object with too few ratings in the route.

#### REQ-TRADE-027 — Stop overheads are stored per member; the form is kept per browser

- A member's stop overheads and convoy surcharges per stop kind (REQ-TRADE-014, REQ-TRADE-038) are
  stored server-side in their own table with their own version counter. The engine uses them for
  web requests, exchange requests and recomputations of that member's routes.
- The form's last values (ships, drives, reserves, filters, lists, objective) are kept per browser
  (REQ-UI-017).
- A fresh form: profit per hour, up to 3 stops, no round trip, no start or end terminal; all
  systems, location kinds and loading modes; refuelling, armistice, illegal commodities, warning
  commodities and probably available off; monitoring any; no budget; reserve 0; planned runs 1; no
  rating thresholds; no avoided connections or systems. The ship list is required and has no preset.

**Acceptance**

- [ ] A stale overhead version answers `409`; the defaults of a fresh form match the list.

### Systems and jump connections

#### REQ-TRADE-028 — The system graph comes from UEX jump points

- The graph is read from UEX `/jump_points` in the daily UEX sync. Each directed edge is bound to
  the synced orbits by its two gateway orbit ids; an edge with an unknown orbit is skipped and
  counted. A failed sync keeps the last graph; a change is a new data version (REQ-TRADE-043).
- A **jump connection** is the pair of edges between the same two gateways, named by its systems.
- When the P4K catalogue projects jump connections, they lead and UEX fills only the connections
  they lack; a disagreement is logged and counted. Under p4kx format version 1 the projection is
  empty, so UEX is the source.

**Acceptance**

- [ ] The graph is replaced only by a successful sync; an edge with an unknown orbit is skipped.

#### REQ-TRADE-029 — A leg takes the fastest path past the member's avoided connections and systems

- A leg between stops in different systems flies stop → gateway → tunnel → gateway (→ through a
  transit system to its next gateway → tunnel → gateway) → stop. It takes the fastest path for its
  ships over the graph without avoided connections, avoided systems and connections closed by ship
  size. Without a known drive it takes the fewest crossings, then the shortest distance. A leg
  between two stops in one system never leaves it.
- An **avoided jump connection** closes its tunnel in both directions and takes both gateways out
  of every route: no terminal of a gateway station is a stop and no gateway is a waypoint. Their
  terminals count as excluded terminals.
- An **avoided system** is neither a stop nor crossed. It beats the systems filter and every other
  place setting.
- When start, end and forced terminals cannot all reach each other, validation fails and names the
  unreachable system. Otherwise the engine never places two mutually unreachable terminals in a row.
- Both lists are kept per browser like the rest of the form and enter the fingerprint
  (REQ-TRADE-040).
- No jump connection carries a risk value; risk enters only through the two lists.

**Acceptance**

- [ ] An avoided connection reroutes through the third system; an unreachable forced terminal fails
  validation with the system's name.

#### REQ-TRADE-030 — A detoured leg tells the pilot which way not to fly

- A leg whose fastest path without the member's avoidances would use an avoided connection or cross
  an avoided system carries a **detour marker**: the instruction ("do not take Nyx – Stanton; fly via
  Pyro"), the gateway sequence and the extra time against the unrestricted path (the extra distance
  without a known drive). A connection closed by ship size gives the same marker with that reason.
- The route shows the number of detoured legs and the total extra time.
- Every cross-system leg shows its gateway sequence.

**Acceptance**

- [ ] A detoured leg shows the instruction, the sequence and the extra time.

#### REQ-TRADE-031 — Gateways are positioned by the distance chain; large ships may find a tunnel closed

- A gateway's position is, in order: the P4K position of the jump-point starmap object linked to
  the gateway orbit; else the gateway station's position; else UEX `/orbits_distances` with the
  gateway orbit as an end, marked estimated; else the leg is unknown.
- When both are known, a jump point's `largestShipSizeCode` is compared with each ship's `pad_type`
  (XS < S < M < L < XL). A larger ship closes the tunnel, not the gateway stations, for the request;
  in a convoy the largest ship decides. A missing value leaves the tunnel open.

**Acceptance**

- [ ] Each step of the chain is taken in order; an XL ship at an L gate gets the closure marker.

### Engine

The search is recorded in [ADR-0472](../adr/0472-the-route-search-is-pure-java-without-a-native-solver.md),
the jobs in [ADR-0473](../adr/0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md).

#### REQ-TRADE-032 — The engine is a framework-free core of the `traderoute` module

The backend has a Modulith module `traderoute` (`api`, `internal`, `web`). The engine core is a
package inside it without Spring, JPA or Redis, fed through a snapshot port; an ArchUnit rule holds
it. The engine is stateless: every input arrives with the call.

**Acceptance**

- [ ] The ArchUnit rule fails on a Spring, JPA or Redis import in the core package.

#### REQ-TRADE-033 — A search plans up to the search limit; a route holds up to the route limit

- Two limits, both 10 (`traderoute.limits.search`, `traderoute.limits.route`): the search limit is
  the most stops a search plans; the route limit the most stops any route holds, through editing,
  stored or flown. Startup fails when the search limit exceeds the route limit. Lowering the search
  limit keeps every stored route valid.
- A round trip's return does not count; a flight's frozen part does.
- **2 stops:** exhaustive over all ordered terminal pairs, exact.
- **3 up to the search limit:** beam search, then local search (insert, remove, relocate, swap,
  replace a terminal) up to a local optimum; deterministic, no restarts. The beam scores a prefix
  independently of n, so the result is monotone in n.
- A terminal appears at most once per route, except a round trip's return. Different terminals of
  one place may follow each other.

**Acceptance**

- [ ] Startup refuses a search limit above the route limit.
- [ ] The same request gives the same route on every run.

#### REQ-TRADE-034 — The cargo plan is exact for a fixed stop order

- For a fixed stop order the cargo plan is a min-cost flow with whole SCU, cargo staying aboard
  across any number of stops. When a starting capital binds, it is a small LP solved with ojAlgo,
  rounded down to whole SCU per buy-sell path.
- The price is constant per SCU (the UEX point price).
- Several commodities per stop follow from the model; the hold is filled as fully as is profitable.
- The cargo plan always maximises profit for its stop order; the objective chooses among stop
  orders. Under the time objectives a clean-up pass drops a loading job that lowers the aUEC/h or
  breaks the time limit; under fastest the hold is still filled for profit.

**Acceptance**

- [ ] On reference instances the plan equals an independent LP's optimum.

#### REQ-TRADE-035 — Stock caps purchases, reported demand caps sales

- Buy side: `scu_buy` is a hard cap; a row without it does not enter a route.
- Sell side: the reported demand is a cap where present; where it is missing only the hold caps the
  sale and the stop is marked **demand unknown**.
- Buy grade 1 and sell grade 7 never enter a route.

**Acceptance**

- [ ] A sale without reported demand is capped by the hold and marked.

#### REQ-TRADE-036 — A route says how often today's stock covers it, and plans for k runs

- Every route shows **runs covered**: the minimum over its purchases (stock ÷ quantity) and its
  sales with known demand (demand ÷ quantity); "unknown" without data.
- An optional request field **planned runs** k (1 by default) makes the engine plan with stock ÷ k
  and known demand ÷ k. No restock is assumed.

**Acceptance**

- [ ] With k = 3 every quantity fits three runs on today's stock.

#### REQ-TRADE-037 — A search returns the best route and up to four alternatives

- Up to 4 alternatives (`traderoute.search.alternatives`). An alternative differs from every
  better-ranked route in its set of stop terminals.
- **Ties** on the rounded objective value: the other main measure (shorter duration under profit
  per hour and maximum profit, higher profit under fastest), then fewer stops, then less capital
  spent, then fresher prices, then the terminal ids. Stale prices carry no other penalty.

**Acceptance**

- [ ] No two returned routes share their set of stop terminals; ties resolve reproducibly.

#### REQ-TRADE-038 — A convoy flies one stop sequence, each ship with its own cash

Recorded in [ADR-0474](../adr/0474-convoy-routes-share-one-stop-sequence-with-cash-per-ship.md).

- **One stop sequence** for all ships; every ship flies every leg. A leg lasts as long as the
  slowest ship's leg time.
- **Stop duration** = the stop overhead once + the **convoy surcharge** × the ships beyond the first
  that load or unload there + the longest loading of any one ship. The surcharge is set per stop
  kind (`traderoute.time.convoy-surcharge.*`: space station 1 min, outpost 1 min, city 2 min, other
  1 min), overridable per member like the stop overhead, and not applied between two terminals of
  one place.
- **Cargo plan:** an LP over ship × commodity × buy stop × sell stop with each ship's capacity minus
  reserve on every leg and each ship's cash flow; stock and demand shared by the convoy; whole SCU
  per ship and path, rounded down. A first pass maximises the convoy total; a second, holding that
  total, brings each ship's profit as close as its budget allows to its share of the effective
  capacity.
- **Search:** a stop order is scored with the combined hold and the summed budgets as one pool;
  the beam's candidates and the alternatives are then re-planned with the exact per-ship LP and
  ranked again. Only exact plans are shown.
- The result shows per ship the shopping list per stop, the capital it needs (peak outlay),
  revenue, profit and aUEC/h (its profit ÷ the convoy duration), and the convoy total.
- A ship with an unknown leg time makes that leg unknown; an estimated ship makes the route
  estimated, with the reason per ship.

**Acceptance**

- [ ] No ship's purchase is funded by another ship's sale.
- [ ] Without budgets the relaxed and the exact profit agree; with budgets the exact one is not
  higher.

### Route jobs

#### REQ-TRADE-039 — Every computation is a route job held in Redis

- A search or an edit step starts a **route job**: `202` with a job id. The job lives in Redis with
  its owner, channel, status, input fingerprint, data version, result and intermediate results; it
  expires 30 minutes after it ends. The worker holds a lease; when a backend dies, the lease
  expires and the job ends as "aborted, start again".
- A job is read, stopped and saved from only by its member, through the channel that started it
  (the web, or one exchange client).

**Acceptance**

- [ ] Another member, or the same member through another channel, gets `404` for the job.
- [ ] An expired lease ends the job as aborted.

#### REQ-TRADE-040 — Finished jobs are a result cache shared across members

- A request whose fingerprint and data version match a finished job of the last 10 minutes gets its
  result at once; one that matches a running job joins it with a handle of its own.
- The fingerprint covers every effective input: the ship list with types, effective drive values,
  capacities minus reserves and starting capitals; filters and lists; avoided connections and
  systems; objective; stop overheads and convoy surcharges; planned runs; rating thresholds; the
  edit step's base and changes. A route holds no member data, so the cache is shared.

**Acceptance**

- [ ] Two members with identical effective inputs get one computation.
- [ ] Changing any listed input changes the fingerprint.

#### REQ-TRADE-041 — A job reports its progress and ends at completion, deadline or stop

- A live-sync topic per member signals every status change; the page fetches the job state with
  `krtFetch` and polls every 2 s while the socket is down.
- A search publishes **intermediate results**: the first after the exact 2-stop pass, then each
  improvement, at most one per second; the page replaces the route in place.
- A job ends at completion, at the **deadline** of 60 s (`traderoute.jobs.deadline`, web and
  exchange alike), or when the member stops it and keeps the best found so far. A route cut by the
  deadline carries a hint.

**Acceptance**

- [ ] A search cut by the deadline returns its best route with the hint.

#### REQ-TRADE-042 — Jobs run in a search lane and a fast lane, with one search per member and channel

- **Search lane:** full searches and "optimise with pinned stops"; two slots for short jobs and one
  slot for **long jobs** (a search over more than 5 stops; the boundary is one constant). In the long
  slot's queue web jobs go ahead of exchange jobs. Exchange searches hold at most one of the two
  short slots. A full queue answers `503` with `Retry-After` and its reason (short lane busy,
  exchange share busy, long slot full).
- **Fast lane:** re-plan cargo, candidates for a position and alternative commodities at a stop; its
  own executor of 2 threads with a short queue. Fast-lane jobs neither count as a search nor cancel
  one.
- **One search job per member and channel:** a new search of a channel replaces its older one.
- A Bucket4j budget per member for route jobs of both lanes, web and exchange together (30 per
  minute, `traderoute.jobs.budget`); `429` beyond it. Exchange clients have a daily cap of their own
  ([REQ-TXCH-009](trade-routes-exchange.md#req-txch-009--starting-a-route-job-is-a-computation-with-a-daily-cap)).
- Each job runs single-threaded.

**Acceptance**

- [ ] A second web search of the member cancels the first; a fast-lane job does not.
- [ ] A waiting web long job starts before an earlier waiting exchange long job.

#### REQ-TRADE-043 — The engine computes on an in-memory snapshot per data version

- Each backend replica builds a snapshot per **data version**: offers by terminal and commodity,
  terminal attributes, the system graph and the leg geometry per terminal pair (distances, jump
  segments, obstruction detours), and the rating aggregates. It is rebuilt after a price sync, a P4K
  import, the distance or jump-point job, the hourly rating aggregation or an admin change to
  terminals. A computation sees one consistent data version.
- Drive-dependent leg times are computed per request from the geometry; avoided connections and
  systems change the cross-system paths per request.

**Acceptance**

- [ ] A job started before a rebuild finishes on its own data version.

#### REQ-TRADE-044 — Four stateless building blocks serve every edit

Each block is a route job on **current** data and returns one route with its last full cargo plan.
A block names a **base** (the job id and route index of a readable route job of the same member and
channel, or a flight) and sends only what changes; the job layer resolves the base and feeds the
engine.

1. **Re-plan cargo** for a given stop order, with a diff against the base's plan naming what can no
   longer be sold as planned. A **keep mode** bounds each buy-sell path by the base's last full plan.
   Without a base it runs from a request and a stop sequence. Fast lane.
2. **Optimise with pinned stops:** stops held at given positions; free positions and forced
   terminals are searched up to the greater of n and the current stop count. Search lane; disabled
   above the search limit.
3. **Candidates for a position:** the 10 best terminals for a stop inserted at position i,
   optionally for one commodity. Without a base it runs from a request and a start terminal (the
   build start). For the last position it adds the **onward estimate**: the best single hop from the
   candidate with a full hold and the cash at hand after it, and ranks under both keys ("up to here"
   and "with onward flight"). Under fastest it ranks by profit per hour. Fast lane.
4. **Alternative commodities at a stop:** fills the hold and cash a mark freed with new buy-sell
   paths to later planned stops while the rest of the plan stays fixed. Fast lane.

Every block takes the member's sold-out and no-demand marks (closed offers and remaining
quantities) and an optional **fixed prefix**: done stops and loading jobs with actual quantities and
prices, cargo aboard and cash at hand (a flight's frozen part, or the hold mode of building stop by
stop). In a convoy, candidates are first scored with the combined hold, the best 20 re-planned
exactly, the best 10 shown.

**Acceptance**

- [ ] A block on an expired base fails with "unknown or expired job"; re-plan cargo then runs
  without one.
- [ ] The fixed prefix is never changed by a block.

#### REQ-TRADE-045 — A seeded corpus gates the search quality; a benchmark reports run times

- Seeded synthetic instances shaped like the real data (about 160 terminals, the offer
  distribution), single ships and convoys of 2–3 ships; no UEX data in the repository.
- Up to 4 stops an exhaustive search on a reduced instance is the reference: the heuristic reaches
  at least 99 % of the optimum on every instance and the optimum on at least 90 %.
- **Monotonicity:** for every instance, up to n stops is never worse than up to n − 1, n = 3…10.
- A benchmark task on a locally fetched live snapshot reports n = 2…10 and every building block on a
  10-stop route, with one ship and with a 10-ship convoy, the build start and the onward estimate. It
  reports and does not gate CI.

**Acceptance**

- [ ] The quality and monotonicity gates run in `./gradlew check`.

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

- [ ] An import stores each value; an absent radius stays unknown, an explicit zero stays zero.

#### REQ-TRADE-047 — The trading lists filter and group commodities by their category

The commodity × terminal matrix `/materials/overview` (REQ-UI-014) and the single-hop calculator
filter commodities by P4K resource group, a group including its subgroups, and group their rows by
it. The selection persists per browser with the other filters (REQ-UI-016, REQ-UI-017).

**Acceptance**

- [ ] Choosing a group shows only its commodities and its subgroups' commodities, grouped.
