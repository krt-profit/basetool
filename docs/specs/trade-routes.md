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
monitoring follow in their own sections of this file; the exchange contract lives in its own spec.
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
  in the exchange spec.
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
- A new search, "Route berechnen" or "Neu suchen", discards every edit of every tab after the
  confirmation "Alle Bearbeitungen verwerfen".
- A newer edit of a tab cancels an older edit job of that tab still running.
- While a search or "Rest optimieren" runs, every edit control is disabled; "Suche stoppen" ends it
  first.

**Acceptance**

- [ ] A reload restores the working state with its history; another browser tab starts without it.
- [ ] A new search with an edited tab asks first and then discards all edits.
- [ ] No request reaches the server for a working state before save, share or flight start.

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

- [ ] Undo and redo restore each earlier result unchanged and start no job.
- [ ] The 51st step drops the oldest one and the status line names it.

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

- [ ] An edit on an expired base re-plans without a base and shows neither a diff nor a kept plan.
- [ ] A kept plan after several steps is computed from the last step's own full plan.

#### REQ-TRADE-051 — A re-planned step shows its diff to the plan before it

- Above the key figures, three tiles Gewinn, Dauer and Pro Stunde show the new value, "vorher" and
  the change absolute and in percent, captioned with the step.
- A grouped change list: "Nicht wie geplant verkaufbar", "Weggefallen", "Geändert" (n → m SCU),
  "Neu im Plan", each line as commodity · buy place → sell place; the count of unchanged lines as a
  hint; "Frachtplan unverändert" when nothing changed.
- In the timeline, cargo lines carry "neu" or "geändert" with "vorher n SCU"; a dropped or no longer
  sellable line stays struck through at its stops with its reason.
- In a convoy a line "Pro Schiff" shows each ship's profit before and now.

**Acceptance**

- [ ] Each change kind lands in its group and marks its timeline line; an unchanged plan says so.

#### REQ-TRADE-052 — Removing a stop re-plans the cargo on the remaining stops

- Removing a stop re-plans the cargo on the remaining stops in their order, with the diff. Filling
  the gap is a step of its own: insert a stop or "Rest optimieren".
- A route keeps at least two different terminals: A→B→A offers no removal.

**Acceptance**

- [ ] The remove control is absent on a route of two different terminals.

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

- [ ] A named terminal outside a filter is inserted and marked; a terminal on the route cannot be
  chosen.
- [ ] An inserted stop starts pinned.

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
- In a convoy a hint says that the onward estimate uses the combined hold and cash while "Bis hier"
  is exact per ship.
- A head line shows the route now: Gewinn · Dauer · aUEC/h · n Stopps.

**Acceptance**

- [ ] The two keys return their own top 10; the dialog opens on "Mit Weiterflug".
- [ ] A round trip, an end terminal and the append that fills the route limit show one key with
  its hint.
- [ ] Under a time limit a candidate over it ranks last and is marked.

#### REQ-TRADE-055 — A candidate line shows its figures first and its reasons on expanding

- A line shows rank, terminal with its marks and place line, the rank value ("≈ mit Weiterflug" or
  "bis hier" with its unit; under "Mit Weiterflug" the line "Weiter ≈ +Gewinn → Ort" or "kein
  lohnender Weiterflug"), Δ Gewinn, Δ Dauer, aUEC/h (Gewinn where the rank value is already aUEC/h),
  danger and bugs as means ("?" below the minimum count), "Anhängen" and an expand toggle.
- Marks: erzwungen, verletzt Filter, über Zeitlimit, erreicht Mindestgewinn, "Preis veraltet · n
  Tage" or "Preis abgelaufen", "Verfügbarkeit n % · Ware" below 75 %.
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

- [ ] The onward hop is marked as an estimate; the reasons match the cargo plan the choice yields.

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

- [ ] Under "Halten" no loading job before the former last stop changes.
- [ ] The switch keeps its value across appends in the same browser tab.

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

**Acceptance**

- [ ] Moving a stop and back yields the original plan.
- [ ] A path whose sale precedes its purchase is struck through, never re-planned silently.

#### REQ-TRADE-058 — Pinned stops hold while "Rest optimieren" searches the others

- Every stop tile carries a toggle "Fest / Frei"; a fixed tile has an orange left edge. Inserted
  and appended stops start fixed; every other stop starts free.
- Above the timeline "n von m Stopps fest" and "Rest optimieren", disabled when every stop is fixed.
- "Rest optimieren" runs optimise with pinned stops (REQ-TRADE-044) under the working request, up
  to the greater of n and the current stop count ("bis n Stopps", and "lange Suche" above 5). It
  shows the search's progress, "n s / 60 s" and "Suche stoppen" (a stop keeps the best found). The
  result is an edit step; when the free stops are already the best, the step says so.
- Above the search limit it is disabled with the hint that it searches at most the search limit
  while editing and inserting go on up to the route limit.
- Opening a saved route offers the same action.

**Acceptance**

- [ ] Fixed stops keep their positions in the result.
- [ ] On a route longer than the search limit the action is disabled with its hint.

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

- [ ] A mark with remaining quantity 0 removes the line and every sale that depended on it.
- [ ] No availability report is sent without the click; a saved route carries no mark.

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

- [ ] Taken alternatives never exceed the freed hold or cash; the rest of the plan stays unchanged.
- [ ] Sell-side insert candidates all buy the unsold commodity.

#### REQ-TRADE-061 — Forced terminals not yet on the route lead every candidate list

- Forced terminals of the working request not yet on the route lead every candidate list in a block
  "Erzwungen · fehlt noch", with their values even when they rank lower, an orange left edge and a
  pin instead of a rank; they keep their rank in the list below too.
- The route carries the warning "n erzwungene Terminals fehlen noch: …" above the key figures until
  they are on it; saving, sharing and flying stay possible.
- Excluded terminals and filters apply as for every candidate list.

**Acceptance**

- [ ] A missing forced terminal heads the list and the route warns until it is inserted.

#### REQ-TRADE-062 — Changing the request beside a result offers a new search or a cargo re-plan

- Changing the request while a result is shown marks it with the bar "Anfrage geändert" and two
  actions:
  - **"Neu suchen":** the full search; edits are discarded after the confirmation.
  - **"Nur Fracht neu planen":** re-plans the cargo on the stops shown with the changed request, as
    an edit step with undo. The stop sequence never changes: a stop that now fails the request (a
    place filter, an exclusion, the shape of n, round trip, start or end terminal) stays and is
    marked with what it violates; a forced terminal missing from it raises the warning of
    REQ-TRADE-061.
- This is also "compute with my ships" on a unit or shared route and swapping one ship of a convoy.

**Acceptance**

- [ ] "Nur Fracht neu planen" keeps the stop sequence and marks every violation.

#### REQ-TRADE-063 — Edits beat the working request; a round trip's return follows its first stop

- Removing a forced, start or end terminal drops it from the working request's lists; "Rest
  optimieren" does not bring it back.
- Inserting an excluded terminal takes it off the working request's exclusion list; it is marked.
- A round trip's return belongs to the first stop and has no controls of its own. Moving or removing
  the first stop moves the return with it: A→B→C→A with B moved up becomes B→A→C→B.

**Acceptance**

- [ ] The worked example of the round trip holds; a removed forced terminal stays out after "Rest
  optimieren".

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

- [ ] No edit yields a route above the route limit; the controls are disabled at it.
- [ ] The confirmation names n when the shown route is longer.

#### REQ-TRADE-065 — A convoy edit re-plans every ship's share

Every edit of a convoy route re-plans the per-ship cargo plan with its fairness pass
(REQ-TRADE-038); the diff and the kept plan show each ship.

**Acceptance**

- [ ] After an edit every ship's shopping list matches the per-ship plan.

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

**Acceptance**

- [ ] No edit in a flight changes a done stop or a ticked loading job.
- [ ] Every re-plan sells the cargo aboard on the remaining stops and does not pay for it again.

#### REQ-TRADE-067 — An edited route writes back to its source by the member's right

- A source bar names a saved, shared, unit or mission route; a computed or built result keeps
  "Speichern", "Losfliegen", "Teilen" and "Für Einheit".
- The save actions follow the source and the member's right: "update saved route" and "save as new"
  for a saved route; only "save as my saved route" for a received share; "update unit route" for its
  contributor while a member of the unit and for officer reach and Mission Managers of the unit,
  otherwise a new unit route or an own saved route; "update mission route" with
  `canManageMission`, whose crews edit a copy. Each target's rules are in its own section.
- An update stores the whole content: the working request, the stops and the snapshot; it has no
  undo on the server.
- A `409` on an update opens "Inzwischen geändert": the working state is kept, "Neu laden" discards
  the steps, "Als neue speichern" keeps both.

**Acceptance**

- [ ] Each source shows exactly the save actions its member's right allows.
- [ ] A conflicting update keeps the working state and offers both ways out.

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

- [ ] Building without a start terminal starts no job and shows the field error.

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

- [ ] The start screen's candidates come from a job without a base; nothing can be saved or flown
  from it.
- [ ] With an end terminal the first route has start and end.

#### REQ-TRADE-070 — A built route keeps its history back to the start screen

- The tab "Eigene Route" has no alternatives and no "bearbeitet" mark; appended stops start pinned
  and carry "angehängt", the end "Ziel". "Rest optimieren" stays disabled until a stop is freed.
- The history starts at the start screen: undoing the choice of the second stop returns to the
  start terminal with its candidate list. A built tab offers no "Berechnete Route wiederherstellen";
  the work bar shows "n Schritte seit dem Start".
- The status reads "Bearbeitet · Schritt n von m: <Terminal> angehängt · bisherige Fracht gehalten"
  (or "· Fracht neu geplant").

**Acceptance**

- [ ] Undo from a two-stop built route returns to the start screen with its candidates.

#### REQ-TRADE-071 — A finished flight offers to build on from its last terminal

The end screen of a finished personal flight carries "Weiterfliegen?" with "Ab hier weiterbauen":
the planner opens the start screen with the flight's last terminal as start terminal and the
flight's ship list and request. Nothing carries over: by plan the hold is empty at the route's end,
and a toast says so. Flying the new route is a flight of its own.

**Acceptance**

- [ ] "Ab hier weiterbauen" opens the start screen at the flight's last terminal with no cargo.

### The planner

The planner page follows the DAS KARTELL design system and updates in place (REQ-FE-001…010); every
label is in both message bundles. Phone means up to 768 px.

#### REQ-TRADE-072 — The planner page puts the request beside the result

- Page head: eyebrow "Handel", title "Routenplaner", ghost actions "Gespeicherte Routen" with the
  count and "Code öffnen"; no CTA in the head.
- From 1025 px two columns: the request box (400 px, 340 px up to 1180 px) sticky beside the result.
  Up to 1024 px the request box sits above the result, collapsed to a one-line summary with
  "Aufklappen".
- Nothing scrolls sideways at any width.

**Acceptance**

- [ ] The layout switches at 1025 px and the collapsed summary names the request.

#### REQ-TRADE-073 — The request box groups every parameter of the request

- Head "Anfrage" with "Zurücksetzen" and "Einklappen"; foot with the CTA "Route berechnen", the
  outline button "Stopp für Stopp bauen" (sharing the row, wrapping where narrow) and "Meine
  Stoppzeiten" below.
- Eight collapsible groups, each head with a one-line summary of its values: Schiffe, Route, Ziel,
  Orte, Terminals, Sprungpunkte, Waren, Daten & Bewertungen; the first three open by default.
- **Ships:** one tile per entry (name, hangar ship or catalogue type, SCU, "≈ Antrieb geschätzt"
  for a substitute drive), the drive select, reserve and starting capital, a count for a type, "+
  Katalogtyp", "+ Hangarschiff", "n von höchstens 10 Schiffen", and "Konvoi: eine Stoppfolge für
  alle" from two ships.
- **Stops:** "Stopps, höchstens" as one segment per value from 2 to the search limit, 3 in a fresh
  form; a lowered search limit removes the segments above it. Above 5 the hint says that this is a
  long search on its own slot, up to 60 s; it always says that inserting later reaches the route
  limit.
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

- [ ] Every request parameter of REQ-TRADE-017…027 has its control, and each group's summary
  matches its values.
- [ ] The stop-count segments end at the configured search limit.

#### REQ-TRADE-074 — The status line reports the route job

- While a job runs: a spinner, the phase ("2-Stopp-Durchgang", "Zwischenergebnis", "Verbessert";
  "lange Suche · bis n Stopps" for a long job), a progress bar, "n s / 60 s", the intermediate count
  and "Suche stoppen". Intermediate results replace the tabs and the route in place.
- Waiting for the long slot: "Wartet auf den Platz für lange Suchen · vor dir: n Suchen" with
  "Abbrechen".
- Long slot full (`503`): a danger status that long searches are busy and to try again in n s (n
  from `Retry-After`), that searches up to 5 stops are unaffected, and "Erneut versuchen".
- Afterwards: "abgeschlossen in n s", "gestoppt nach n s" or "Frist erreicht nach 60 s", the number
  of routes ("lange Suche" for a long job) and the data version's time.
- After a price sync an info line "Neue Preise seit …" with "Route prüfen" (REQ-TRADE-008).

**Acceptance**

- [ ] A `503` for the long slot shows the wait from `Retry-After`; a waiting long job shows its
  queue position.

#### REQ-TRADE-075 — The result shows tabs, a route card, key figures and warnings

- Tabs "Beste Route", "Alternative 1…4", each with aUEC/h, duration and stop count; on phones only
  the name and "n Stopps".
- The route card: the stop sequence as title (REQ-TRADE-079), the ship or "Konvoi · n Schiffe", and
  the actions CTA "Speichern" (then "Gespeichert"), outline "Losfliegen", ghost "Teilen", ghost "Für
  Einheit". Their dialogs and pages are in the saved, shared, unit-route and flight sections.
- Six key-figure tiles: Gewinn (with revenue), Pro Stunde, Dauer (with "n Stopps" and round trip),
  Kapital nötig (peak outlay), Bestand reicht ~n× (with planned runs), Datenstand (age of the oldest
  price, "ältester Preis veraltet"). The objective's tile is accented; "≈" prefixes an estimated
  value. On phones two tiles per row.
- A warning list under the tiles: detours with their total extra time, high danger (mean ≥ 3.5 from
  the minimum count), sales with unknown demand, stale prices, warning commodities aboard, the
  estimated duration with its reasons, active marks, missing forced terminals, and the deadline or
  stop hint.
- In a convoy a per-ship table (capital needed, revenue, profit, aUEC/h) with the convoy total.

**Acceptance**

- [ ] Each warning kind appears exactly when its condition holds.

#### REQ-TRADE-076 — The stop timeline shows each stop, its cargo and each leg

- Numbered stop tiles; between two tiles the leg and "+ Stopp einfügen".
- A stop tile: terminal name; kind · body · system ("zurück zum Start" on a round trip's return);
  "Bewerten", ↑, ↓, remove and the pin toggle; symbols for the fastest allowed loading mode,
  refuelling, armistice and monitoring, struck through where absent; the forced marker; danger and
  bugs with mean, members and age of the newest report, "wenige Meldungen" below the minimum; the
  member's own reports ("n eigene Meldungen").
- Cargo lines, sales first: side (Verkauf, Kauf), commodity with its markers, SCU, aUEC/SCU, sum,
  price age, availability with members, and the mark action. In a convoy each line shows the split
  per ship and the stop adds a shopping list per ship ("fliegt mit, lädt nichts" for a ship without
  a job).
- The stop time with its parts: overhead + loading by mode + convoy surcharge × further loading
  ships; the auto-load fee "nicht abgezogen".
- A leg: duration ("≈" when estimated, the reason as tooltip), Gm, jumps with the crossing constant,
  aboard / hold, the gateway sequence of a cross-system leg, and the detour box (REQ-TRADE-030).
- On phones a cargo line stacks in three rows (side and commodity; SCU, price, sum; age,
  availability, action).
- Tablet and desktop show every stop tile as it is, up to the route limit.

**Acceptance**

- [ ] A 10-stop route renders on a 360 px phone without sideways scrolling.

#### REQ-TRADE-077 — Markers share one label shape with a tint per meaning

Markers are labels with a tinted frame: "≈ geschätzt" and "Nachfrage unbekannt" in the info tint;
"veraltet", "⚠ <reason>" for a warning commodity and "verletzt Filter" in the warning tint;
"erzwungen" in the light accent; "wenige Meldungen" muted; "ausverkauft (nur deine Route)" and an
illegal commodity in the danger tint; "neu", "geändert", "gekürzt", "eingefügt", "angehängt",
"Start" and "Ziel" as edit markers.

**Acceptance**

- [ ] Every marker of this file uses the shared label shape and its stated tint.

#### REQ-TRADE-078 — A stop index on phones jumps to any stop of a long route

- On phones, from 6 stops, a sticky bar directly under the tabs (under the running-flight bar while
  it shows) holds one chip per stop number across the card's width.
- A pinned stop's chip carries the orange left edge; one dot at the top right shows the strongest
  signal at that stop: red a mark, yellow a warning (a filter violation, cargo no longer sellable as
  planned), blue a change of the last step.
- The chip of the stop at the top of the visible timeline is tinted and underlined and follows
  scrolling; a tap jumps at once and places the tile below the bar.
- In "Route anpassen" the bar sits under the progress segments; done stops are greyed, the current
  stop framed.
- A chip's accessible name reads "Stopp n: <terminal>" with "erledigt" / "aktueller Stopp", "fest"
  and its signal.

**Acceptance**

- [ ] The index shows from 6 stops on phones only; a tap brings the tile below the bar.
- [ ] Each chip's accessible name carries its state and signal.

#### REQ-TRADE-079 — Stop sequences as text shorten by one rule

- The full sequence joined with "→" while it fits the budget; otherwise "first → second → … (+n) →
  last"; when that still does not fit, "first → … (+n) → last". n counts the names that drop out; a
  place repeated at consecutive stops counts once; a name is never cut.
- Budgets: 255 characters for the audit subject label of saved, shared and unit routes; 80 for the
  save dialog's prefilled name, the route lists (saved, unit, shared, "Meine Flüge"), the planner's
  route title and the flight head.

**Acceptance**

- [ ] Both fallbacks hold at their budgets and no output cuts a name.
