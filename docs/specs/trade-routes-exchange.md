> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-24.
> **Owner area:** TXCH · **Related ADRs:** [ADR-0475](../adr/0475-trade-routes-on-the-exchange.md),
> [ADR-0216](../adr/0216-the-exchange-api-is-a-separate-contract-on-the-ingest-gateway.md),
> [ADR-0219](../adr/0219-the-exchange-contract-grows-additively-under-a-path-major-version.md),
> [ADR-0354](../adr/0354-bank-resources-on-the-exchange.md) (the precedent of a route family of its
> own), [ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md),
> [ADR-0473](../adr/0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md)
> **Status:** Built. The decisions come from the
> wayfinder map
> [#3450](https://github.com/krt-profit/basetool/issues/3450); building them is the implementation
> epic [#4175](https://github.com/krt-profit/basetool/issues/4175).

# Trade routes on the exchange

## Context & goal

Members want to plan, keep and fly trade routes in a connected application such as VerseKit
without opening the Basetool. The exchange ([`external-exchange.md`](external-exchange.md)) carries
the route tool as its own route family, `/exchange/v1/trade-routes/**` on the ingest gateway and
`/api/v1/exchange/trade-routes/**` on the backend
([ADR-0475](../adr/0475-trade-routes-on-the-exchange.md)).

This spec is the single home of trade routes on the exchange. The route tool itself, its engine,
route jobs, editing, saved and shared routes, stop ratings and flights, stays in
[`trade-routes.md`](trade-routes.md); the exchange's gateway, registry, limits and error contract
stay in [`external-exchange.md`](external-exchange.md) and
[`docs/exchange/errors.md`](../exchange/errors.md).

The guiding rules:

- **Parity with the web, through the web's rules.** A client plans, edits, saves, rates and flies
  as the planner does; the exchange adds limits of its own and no rule of the route tool.
- **A computation is not a write.** Starting a route job costs a daily cap of its own, never the
  write quota; only stored state (saved routes, reports, the flight) is written.
- **The web keeps its share.** Exchange searches never take the last free search slot from the
  web, and a client's job never touches a job of another channel.
- **A client never sends a route.** Content is saved, edited and flown only from a route job's
  result or the member's flight; a client sends ids, a stop sequence and what changes.

## Requirements

### Route family and access

#### REQ-TXCH-001 — Trade routes are a route family of their own, behind the exchange's gates

- **The family.** `/exchange/v1/trade-routes/**` on the gateway, relayed to
  `/api/v1/exchange/trade-routes/**` on the backend, `GET` and `POST` only (REQ-XCH-001); every
  route listed one by one in `ExchangeRoutes` and the frozen seam (REQ-XCH-036, REQ-XCH-037), never a
  wildcard. A delete is a `POST …/delete`.
- **No switch of its own.** The gates are, in order: the global exchange switch (`503
  EXCHANGE_DISABLED`, REQ-XCH-003), the client's grant of the route's scope (`403 SCOPE_MISSING`,
  REQ-XCH-004) and the route tool's switch `traderoutes.enabled`. While the tool switch is off,
  every path at or below `/api/v1/exchange/trade-routes` answers `404 TRADE_ROUTES_DISABLED`,
  whether a route serves it or not, and the gateway passes it on. The registry mirror carries the
  switch as `tradeRoutesEnabled`, so the gateway answers the same itself; a mirror without the
  member reads it as off; stored saved routes, reports and
  flights stay. The refusal comes before the daily write quota and the daily route-job cap.
- **No anonymous route.** The family serves only an acting member's token; there is no public
  variant and nothing under `/catalog` (ADR-0467 covers the catalogue alone).
- **The member.** The acting member holds the route tool's gate, `KRT_MEMBER` or `ADMIN` among
  their stored roles, else `403 NOT_PERMITTED`. An administrator acts as a plain member
  (REQ-XCH-009): their own routes, ratings and flight only.
- **Out of the family:** unit routes and mission routes, mission flights, creating, listing and
  revoking shares, the admin reset of ratings and the tool switch itself. They stay in the web.

**Acceptance**

- [x] Every route of this spec is listed in `ExchangeRoutes` and the seam with its method and scope;
  on the gateway, a path below the prefix no route serves is `404 NOT_FOUND` while the tool switch
  is on.
  *`ExchangeRelaySeamParityTest`, `ExchangeRoutesContractTest`; the unserved path: `ExchangeGateTest` (gateway).*
- [x] With the tool switch off every family path answers `404 TRADE_ROUTES_DISABLED` on the gateway
  and in the backend gate, before the quota and the cap; the global switch wins with `503`.
  *`ExchangeGateTest` on both sides, `ExchangeRegistryMirrorIntegrationTest`,
  `AreaSwitchRoundTripTest`.*
- [x] A member without `KRT_MEMBER` and `ADMIN` gets `403 NOT_PERMITTED` on every route.
  *`ExchangeGateTest` (backend).*

#### REQ-TXCH-002 — Six scopes, each with its consent line

| Scope | What a client may do | Consent line (DE) |
| --- | --- | --- |
| `exchange.traderoutes.plan` | start, poll and stop route jobs (searches, edit steps, opening saved and shared routes), read the route catalogue and the member's stored stop overheads and convoy surcharges, and learn what kind of thing a share code opens (REQ-LXCH-009) | „Handelsrouten berechnen und bearbeiten, mit deinen gespeicherten Stopp-Zuschlägen" |
| `exchange.traderoutes.read` | read the member's saved routes | „Deine gespeicherten Handelsrouten lesen" |
| `exchange.traderoutes.write` | save routes, change their label, replace their content, delete them | „Deine gespeicherten Handelsrouten anlegen, ändern und löschen" |
| `exchange.traderoutes.fly` | read and write the member's personal flight and flight history | „Deinen laufenden Flug und deine Flüge lesen und fortschreiben" |
| `exchange.stopratings.read` | read the rating aggregates per place and terminal and the member's own reports | „Stopp-Bewertungen und deine eigenen Meldungen lesen" |
| `exchange.stopratings.write` | report a rating and delete the member's own report | „Stopp-Bewertungen melden und deine eigenen Meldungen löschen" |

- Each scope lives in `ExchangeCapability`, the `ck_exchange_client_capability` check, the
  provisioner's `EXCHANGE_SCOPES`, the sandbox and E2E realms, the consent screen (DE/EN), the admin
  client page and the client application form.
- **Pairs.** `exchange.traderoutes.write` is granted only with `exchange.traderoutes.read`, and
  `exchange.stopratings.write` only with `exchange.stopratings.read`; the registry refuses a grant
  that breaks a pair.
- **Routes needing two scopes.** Opening a saved route needs `.plan` and `.read`; an edit step whose
  base is the flight needs `.plan` and `.fly`; a ship list with a hangar ship also needs
  `exchange.hangar.read`; one that names a stored loadout, and a saved route or flight in which one
  counts, also `exchange.loadouts.read` (REQ-LXCH-010). The backend checks the second scope where the
  body decides it, with the same `403 SCOPE_MISSING`.
- **What the Basetool holds counts like what a client sends.** A job, a saved route, a flight and a
  history entry with a hangar ship or a counting loadout are closed without the further scope: to
  read, to change, to delete, to open, to save or fly from, and as the base of a step, also when the
  client sends ships of its own, since the answer shows the stored figures beside the new ones. A job
  computed from such a route keeps the mark through every further step, so ships named later open
  nothing. A saved route and a flight keep no comparison with the route they were edited from, and so
  no figures of a ship they do not name. The lists of saved routes and ended flights show such an
  entry with its stops and ship types and withhold its figures. One class of the backend hands out what is held, after this check.
- No client is granted a trade-route scope before its approval amendment in
  `docs/legal/approved-clients.md` (REQ-TXCH-019). The one exception is `sandbox-client` of the
  sandbox realm: it is nobody's approved client, runs only on a developer's own machine and holds
  every capability of the registry from the start (REQ-XCH-029).

**Acceptance**

- [x] The six scopes exist in the registry, the realm, the consent screen (DE/EN), the admin client
  page and the application form; no client but the sandbox's `sandbox-client` is granted them.
  *`ExchangeCapabilitySurfacesTest`, `AdminExchangeRegistryControllerTest`,
  `provision-keycloak-realm.test.sh`, `build-sandbox-realm.py --check`;
  `SandboxSeedCapabilitiesTest` holds the sandbox seed to the whole registry.*
- [x] A grant of a write scope without its read scope is refused.
  *`AdminExchangeRegistryControllerTest`.*
- [x] Opening a saved route without `.read`, a flight base without `.fly` and a hangar ship without
  `exchange.hangar.read` each answer `403 SCOPE_MISSING`.
  *`ExchangeTradeRouteOpeningTest`, `ExchangeTradeFlightsTest`, `ExchangeTradeRouteJobsTest`.*
- [x] Every operation on a held job, saved route, flight or history entry with a hangar ship or a
  stored loadout is refused without the further scope and changes nothing; the lists withhold its
  figures.
  *`ExchangeTradeRouteHoldingsTest` runs every operation of the family; `TradeRouteHoldingsRuleTest`
  lets no other class read them.*

#### REQ-TXCH-003 — A channel is one client; route jobs belong to the channel, stored state to the member

- A **channel** keeps its exchange meaning: the web, the app or one client (REQ-XCH-013).
- **Route jobs belong to their member and channel** (REQ-TRADE-039): a job is polled, stopped,
  saved from and used as an edit base only by its member through the channel that started it.
  Another member's job and a job of another channel answer like an unknown one
  (`404 TRADE_ROUTE_JOB_EXPIRED`).
- **Stored state belongs to the member** on every channel: saved routes, the member's reports, the
  one personal flight and its history. A flight started in the web is the same flight on every
  client.
- Every client write records its channel in `basetool.change_source` (REQ-XCH-013).

**Acceptance**

- [x] A job started through one client is `404` through another client and in the web.
  *`ExchangeTradeRouteJobsTest`.*
- [x] A flight started in the web is read and continued through a client.
  *`ExchangeTradeFlightsTest`.*

### Payload

#### REQ-TXCH-004 — A request references by id, never by name

- Terminals, systems, commodities, categories, ship types and quantum drives are referenced by their
  Basetool id (`bt`) or their UEX id; a jump connection by its two systems; a hangar ship by its
  exchange ship id (REQ-XCH-017); a saved route, a flight, a loading-job row and a report by their
  own ids.
- A name in a reference is never resolved; an unknown id answers
  `400 TRADE_ROUTE_UNKNOWN_REFERENCE` with the JSON Pointer of the first unknown one.
- A share code travels in the body only, never in a path or a query string, so it reaches no access
  log.

**Acceptance**

- [x] Each reference kind resolves by `bt` and by UEX id; a name in its place is `400`.
  *`TradeRouteReferenceReaderTest`, `CatalogueTradeReferenceReaderIntegrationTest`,
  `ExchangeTradeRouteJobsTest`, `ExchangeTradeRouteJobRouteTest`.*

#### REQ-TXCH-005 — An answer carries codes and numbers, no localised text and no member data

- Markers, warnings, statuses and reasons are enum codes; an unknown one reads `UNKNOWN`
  (REQ-XCH-026).
- A time is whole seconds with `estimated` (and its reason codes) or `unknown` (with its reason
  code); money is a JSON integer of whole aUEC. The duration of a route counts the estimated drives
  and holds of its ships as reasons as well (REQ-TRADE-016).
- Round the starting capital of each ship up to whole aUEC and add those amounts for the convoy
  (REQ-TRADE-200). If ship shares are absent, round up the route's required capital.
- Names are short names: UEX terminal, system, commodity and category names; ship type and quantum
  drive names; places as in REQ-TXCH-006. No description, lore, German text or other game text
  (REQ-XCH-050, ADR-0344), beside the one exception of REQ-TXCH-006.
- No member data beyond the acting member's own: no sharer, no rater, no other member's handle.
- Every leaf of the family's schemas is classified in the field ratchet (REQ-XCH-050 guard 2), and
  the gateway refuses an undeclared property (guard 3).

**Acceptance**

- [x] Every family schema passes the field ratchet; an answer with an undeclared property is `502`.
  *`ExchangeFieldRatchetTest`, `ExchangeTradeRouteRouteTest`.*
- [x] The duration of a route is an estimate with its reason when a ship flies with a substitute drive
  or a hold taken from its type. *`TradeRouteDurationTest`.*

#### REQ-TXCH-006 — A place carries its English starmap name

A place travels as a **trade place**: the `location-ref` leaves (curated name, `uex`, starmap
`guid`, REQ-XCH-017) plus `starmapName`, the English display name of the linked starmap object, or
`null` when the place is linked to none.

- The name is read through `CatalogueDisplayNameReader`, the one seam of
  [ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md), which
  this family joins ([ADR-0475](../adr/0475-trade-routes-on-the-exchange.md)); no other trade-route
  class reads a game text.
- `starmapName` is classed `DISPLAY_NAME` in the field ratchet. Descriptions and German texts never
  leave.
- It appears wherever a place does: stops, gateways, catalogue terminals, rating aggregates, saved
  routes and the flight.

**Acceptance**

- [x] A linked place carries the English name, an unlinked one `null`; no other game-text getter is
  reachable from the family (ArchUnit).
  *`TradeRoutePlacesTest`, `ArchitectureTest`.*

### Catalogue and stored settings

#### REQ-TXCH-007 — The route catalogue is one document under an `ETag` of its content

`GET /exchange/v1/trade-routes/catalog` under `exchange.traderoutes.plan` answers one document with
what the request form offers:

- the commodity terminals: `bt`, UEX id, UEX name, place as trade place, system, location kind,
  loading modes, maximum box size, refuelling, armistice, monitoring;
- the star systems and jump connections: system pair, gateways as trade places, largest ship size
  when known;
- the commodities: `bt`, UEX id, name, category, illegal and warning flags; the category tree;
- the ship types the route tool offers (REQ-TRADE-017): `bt`, name, SCU, default drive;
- the quantum drives: `bt`, name, size, class, grade.

No prices, stock or ratings. The document names its data version (REQ-TRADE-043), which does not
cover names, ship types and drives; the strong `ETag` is therefore a digest of the document, and
`If-None-Match` with it answers `304`. The read counts against the per-minute buckets (REQ-XCH-023).

**Acceptance**

- [x] The document holds exactly the listed fields; a matching `If-None-Match` answers `304`.
  *`ExchangeTradeRouteCatalogServiceTest`, `ExchangeTradeRouteRouteTest`.*
- [x] A client holding only another trade-route scope gets `403 SCOPE_MISSING`.
  *`ExchangeTradeRouteReadsTest`, `ExchangeTradeRouteRouteTest`.*

#### REQ-TXCH-008 — A client reads the member's stored stop overheads and convoy surcharges

`GET /exchange/v1/trade-routes/settings` under `exchange.traderoutes.plan` answers the member's stop
overheads and convoy surcharges per stop kind with their version (REQ-TRADE-027), the defaults
where the member set none. A client never writes them. A request that carries its own values
(`stopTimes`, 0 to 120 minutes per stop kind) uses those, otherwise the stored ones. Its own values
replace all stored ones: a kind it leaves out has the default. A flight keeps them; a saved route
stores none.

**Acceptance**

- [x] The answer equals what the web's form shows; no route writes the settings.
  *`ExchangeTradeRouteReadsTest`.*
- [x] A request with stop times of its own is computed with them, and the job shows them; one above
  120 minutes starts no job.
  *`ExchangeTradeRouteJobsTest`.*

### Route jobs

#### REQ-TXCH-009 — Starting a route job is a computation with a daily cap

- Every `POST /exchange/v1/trade-routes/jobs/…` that starts a job answers `202` with the job id
  and `Location`. It carries no `Idempotency-Key` and counts no unit of the daily write quota
  (REQ-XCH-020, REQ-XCH-023): a retry joins the identical running job or gets the finished one from
  the result cache (REQ-TRADE-040), with a handle of its own.
- **Daily cap.** The gateway counts every job start per client, member and UTC day in Redis
  (`ingest:xch:trq:<client>:<member>:<day>`, kept until the end of the following UTC day); over
  `app.exchange.limits.trade-route-jobs-per-day` (300, validated 1 to 5000) it answers
  `429 TRADE_ROUTE_DAILY_CAP` with `Retry-After` until the next UTC midnight, before the relay.
  Every job kind counts, a cache hit and a joined job included; polls and stops do not. A cap that
  cannot be counted is `503 SERVICE_UNAVAILABLE`, never a free pass.
- **Per-minute budget.** The member's route-job budget is shared by the web and every client
  (REQ-TRADE-042); beyond it the backend answers `429 TRADE_ROUTE_BUDGET_EXCEEDED` with
  `Retry-After`.

**Acceptance**

- [x] The 301st job start of a client and member in one UTC day is `429 TRADE_ROUTE_DAILY_CAP`;
  another client of the same member still starts jobs.
  *`ExchangeTradeRouteJobRouteTest`, `ExchangeLimitFilterTest`, `ExchangeQuotasTest`.*
- [x] A retried start joins the running job and counts once more against the cap only.
  *`RouteJobsTest`, `ExchangeTradeRouteJobRouteTest`.*

#### REQ-TXCH-010 — Exchange searches hold at most one search slot; one search per member and channel

- Exchange searches hold at most one of the search lane's two short slots, so the web always keeps
  one; when the exchange's share is taken a search answers `503 TRADE_ROUTE_SEARCH_BUSY` with
  `Retry-After`. The long slot is shared, web jobs first (REQ-TRADE-042); a full long-slot queue
  answers `503 TRADE_ROUTE_LONG_SLOT_FULL`, a full fast-lane queue `503 TRADE_ROUTE_FAST_LANE_BUSY`.
- **One search job per member and channel:** a client's new search or "optimise with pinned stops"
  discards that client's older search, never the web's or another client's.
- Fast-lane jobs of a channel run side by side within the budget and the cap.

**Acceptance**

- [x] With one exchange search running, a second client's search is `503 TRADE_ROUTE_SEARCH_BUSY`
  while a web search still starts.
  *`JobLaneTest`, `RouteJobsTest`.*
- [x] A client's new search discards its own older search and leaves the web's running.
  *`RouteJobsTest`.*

#### REQ-TXCH-011 — A client polls a job, stops it and reads it for 30 minutes

- `GET …/jobs/{id}` answers the status, the best intermediate result and `Retry-After: 2` while the
  job runs, the result when it ended.
- `POST …/jobs/{id}/stop` ends a search and keeps the best route found (REQ-TRADE-041); stopping an
  ended job answers its state.
- A job is readable 30 minutes after it ends. An unknown, expired or foreign job answers the same
  `404 TRADE_ROUTE_JOB_EXPIRED`.
- Polls and stops count against the per-minute buckets (a 60-second search costs about 30 of 120).

**Acceptance**

- [x] A running search answers intermediate results with `Retry-After: 2`; a stopped one keeps its
  best route.
  *`RouteJobsTest`, `ExchangeTradeRouteJobRouteTest`, `ExchangeTradeRouteJobsTest`.*
- [x] A job 31 minutes after its end is `404 TRADE_ROUTE_JOB_EXPIRED`, as is another member's.
  *`RouteJobsTest`, `ExchangeTradeRouteJobsTest`.*

#### REQ-TXCH-012 — A search request matches the web's form and validation

`POST …/jobs/search` carries every field of the web's form, validated as the web validates
(REQ-TRADE-017…031): the ship list (types with a count, or hangar ships; drive, reserve and starting
capital per ship; per hangar ship optionally the loadout: the active one, the default one or a stored
one by its id), n from 2 to the search limit, round trip, start and end terminal, the objective
with its time limit or minimum profit, the place and commodity filters, forced and excluded
terminals, avoided jump connections and systems, illegal and warning commodities, probably
available, the rating thresholds, planned runs and the safety margin (REQ-TRADE-200). The margin
must be a whole number from 0 to 25. The gateway checks the exact number before relaying a search
or a replacement request in an edit (REQ-TXCH-015). Even a fraction smaller than the precision
of a `double` fails with `400 SCHEMA_INVALID` and the field path. The scale limit of REQ-API-030
applies. The Exchange contract has no per-ship commodity count field and keeps unlimited
distinct commodities (REQ-TRADE-201). An omitted field of this contract takes the value of a fresh form
(REQ-TRADE-027), never the browser's last values. For the loadout that is the active one with
`exchange.loadouts.read` and the default one without (REQ-LXCH-010). A stored loadout of another ship
of the member is an unknown reference; one that is gone counts as the active one, as on the web.

**Acceptance**

- [x] Each validation of the web refuses the same request on the exchange with `400 SCHEMA_INVALID`
  or the named refusal of REQ-TXCH-021. A request of only a ship list plans as a fresh form
  with the distinct commodity limit set to zero.
  *`ExchangeTradeRouteJobsTest`, `ExchangeTradeRouteJobRouteTest`.*

#### REQ-TXCH-013 — A result carries what the web shows

A route result carries the best route and up to four alternatives (REQ-TRADE-037), each with its
stops as trade places with their terminals, the cargo plan per stop and per ship, the convoy total,
profit, duration, aUEC/h, the data version with the time of its last price sync (`dataAt`), the
price age per planned commodity, the rating aggregates at every stop, the detour markers with their
gateway sequence and extra time (REQ-TRADE-030), "demand unknown", runs covered and the deadline
hint, each route with its index
(0 for the best). It also carries how the ships load at a stop with the fee of automatic loading,
the place of a waiting job in its queue, the number of better results of a running one, and for an
opened route that cannot be computed the id that names nothing any more. It carries no member data.
Beside every expected figure and price it carries the cautious one of the safety margin (REQ-TRADE-200):
per route, ship and trade, for the figures before an edit, a candidate, the onward flight and an
alternative. Each alternative carries `cautiousPurchasePrice` and `cautiousSalePrice` alongside
`purchasePrice` and `salePrice`. Round each per-SCU price independently from the total profit.
Each trade tells its price range of today (REQ-TRADE-199), read with every answer, so a job, a
saved route and a flight tell it alike.
For a client with `exchange.loadouts.read` it carries per ship the marks that come from a stored loadout:
the loadout that counts, a chosen one that is gone, a drive with crafted values and the slots where the
factory part counts. For one without, it says that hangar ships count with their default loadout
(REQ-LXCH-010).

`frozenShipValues` says that a ship counts with the values it was shared with (REQ-TRADE-087), which
the shown request cannot carry; a client never sends such values. The request names the drive such a
ship flies with: the chosen one, otherwise the one it was shared with.

A saved route and a flight carry `dataAt` while the data they were computed on is in force.

**Acceptance**

- [x] For one request the exchange result and the web's result carry the same routes and figures.
  *`ExchangeTradeRouteJobsTest`.*
- [x] A result carries the cautious figures and prices of the web beside the expected ones.
  *`ExchangeTradeRouteJobsTest`, `ExchangeTradeRouteEditTest`.*
- [x] A job, a saved route and a flight tell how a price moved.
  *`ExchangeTradeFlightsTest`, `ExchangeSavedTradeRoutesTest`.*
- [x] A job, a saved route and a flight tell the last price sync of their data, and leave it out when
  nobody knows.
  *`ExchangeTradeFlightsTest`, `ExchangeSavedTradeRoutesTest`.*
- [x] Rebuilding the same travel geometry between planning and flight start leaves `dataAt`
  unchanged when the market data and last price sync stay the same. A flight on an obsolete
  data version omits it.
  *`ExchangeTradeFlightsTest`.*

### Opening and editing

#### REQ-TXCH-014 — Opening a saved or shared route re-plans its cargo on current data

- `POST …/jobs/open-saved` (`.plan` and `.read`) names a saved route; `POST …/jobs/open-shared`
  (`.plan`) carries a share code. Each starts a re-plan-cargo job on the stored stops with current
  data (fast lane), with the deviations against the stored snapshot marked, as the web opens them.
- An optional ship list replaces the stored one ("compute with my ship"); it changes no stop.
- The scopes are checked before a job starts: a refused opening leaves no job, and the route does not
  count as opened and keeps its snapshot. A route whose content was replaced between that check and
  the opening is refused with `409 VERSION_CONFLICT`.
- A saved route in which a stored loadout counts needs `exchange.loadouts.read` (REQ-LXCH-010), one
  with a hangar ship `exchange.hangar.read`, with a replaced ship list as well (REQ-TXCH-002).
- Opening a saved route refreshes its snapshot and "last opened" with the conditional write-back of
  REQ-TRADE-086; opening a shared route writes nothing.
- The share-code lookup budget is shared by the web and the exchange. An unknown or revoked code
  answers `404 TRADE_ROUTE_SHARE_NOT_FOUND`, an unknown or foreign saved route
  `404 TRADE_ROUTE_NOT_FOUND`.

**Acceptance**

- [x] Opening a saved route re-plans on current data and sets "last opened"; opening a shared route
  writes nothing; a revoked code is `404`.
  *`ExchangeTradeRouteOpeningTest`, `SharedRouteOpeningTest`.*

#### REQ-TXCH-015 — Edit steps are route jobs that name a base and send only what changes

Every building block of REQ-TRADE-044 and both marks are route jobs under
`exchange.traderoutes.plan`, each with a request schema of its own:
`POST …/jobs/replan` (re-plan cargo, full or in keep mode, with a replaced request, with taken
alternative commodities), `…/jobs/optimise` (optimise with pinned stops, search lane, the channel's
one search), `…/jobs/candidates` (candidates for a position, optionally for one commodity) and
`…/jobs/alternatives` (alternative commodities at a stop).

- **Base.** A step names a base: `{jobId, routeIndex}` of a readable route job of the same member
  and channel, or `{flightId, routeCounter}` of the member's flight (REQ-TXCH-018). It sends only
  what changes; the stop sequence with pins, the marks, a replaced request and taken alternative
  paths it leaves out come from the base. A client never sends a cargo plan.
- **Result.** A step's result is one route with index 0 and its last full cargo plan; it can be a
  base in turn. Candidate and alternative results are lists, neither a base nor saveable, and so is
  the result of an edit in flight, which holds what was really bought (REQ-TRADE-148).
- **Without a base.** Re-plan cargo runs from a full request and a stop sequence, with no diff and
  no kept plan; after `404 TRADE_ROUTE_JOB_EXPIRED` a client re-plans so. The **build start** is a
  candidates step without a base, from a full request with a start terminal and a one-stop sequence;
  taking a candidate is re-plan cargo without a base on the two-stop sequence.
- **Undo and redo** of a planning working state belong to the client: it takes an earlier result as
  its base while that result is readable.

**Acceptance**

- [x] A step on a base of another channel, an expired base and a list result as base are refused
  with the codes of REQ-TXCH-021.
  *`ExchangeTradeRouteEditTest`.*
- [x] A step's result serves as the next step's base and keeps its own last full cargo plan.
  *`ExchangeTradeRouteEditTest`, `RouteReplanTest`.*

#### REQ-TXCH-016 — A step sends the whole stop sequence, the marks as a list and the hold switch

- **Stop sequence.** A step that changes stops sends the whole new sequence, 2 to the route limit
  stops (REQ-TRADE-033), terminals by `bt` or UEX id, a round trip without its return. Each stop may
  carry `pinned`; left out, it keeps the base's state, and a terminal new against the base starts
  pinned. The server derives removed, inserted and moved stops and applies the web's rules (a
  removed forced, start or end terminal leaves the working request; an inserted excluded terminal
  leaves the exclusion list and is marked; each terminal once).
- **Marks** travel as a complete list (terminal, commodity, side, remaining SCU, default 0): a list
  replaces the base's marks, no list keeps them. A new mark takes effect as a keep-mode re-plan. A
  mark never sends an availability report; that is a rating write of its own (REQ-TXCH-017).
- **Taken alternatives** are keep-mode re-plans with the chosen buy-sell paths (commodity, buy stop,
  sell stop, SCU), checked against current data, hold and cash.
- **Hold switch.** The step that sends the stop sequence takes `priorCargo: HOLD | REPLAN`; `HOLD`
  is valid only when it appends exactly one stop at the end.
- **Append candidates** carry both keys ("up to here", "with onward flight"), 10 each, the reasons
  as codes and numbers (ids, never names), an estimate flag on the onward hop and the forced block.
- **Profits per ship.** The current route (`now`), each candidate (`figures`) and the route before an
  edit (`change.before`) carry `profitPerShip` and `cautiousProfitPerShip` in the ship order of the
  respective route.
- **Diff and kept plan.** Each buy-sell path carries `UNCHANGED`, `CHANGED`, `DROPPED`,
  `NOT_SELLABLE_AS_PLANNED` or `NEW` with its quantity before and after; profit, duration and aUEC/h
  before and after, per route and per ship; stop markers `INSERTED`, `PINNED`, `FAILS_FILTER`. A
  kept plan carries `keptPlan: true` and the line statuses `KEPT`, `REDUCED`,
  `NOT_SELLABLE_AS_PLANNED`.

**Acceptance**

- [x] A reordered sequence yields the moved stops and the web's derived changes; a mark list
  replaces the base's marks; `HOLD` on a step that inserts mid-route is refused.
  *`ExchangeTradeRouteEditTest`.*
- [x] Every diff and kept-plan code reaches the client; an unknown one reads `UNKNOWN`.
  *`ExchangeTradeRouteEditTest`, `RouteReplanTest`.*

### Stored state

#### REQ-TXCH-017 — Saved routes and stop ratings are single writes under the write quota

**Saved routes** (REQ-TRADE-080…086):

| Route | Scope | Body |
| --- | --- | --- |
| `GET …/saved-routes` | `.read` | summaries, at most 50: name, note, stop sequence, ship list in short, expected and cautious profit and aUEC/h, duration, data version, last opened, `labelVersion`, `contentVersion` |
| `GET …/saved-routes/{id}` | `.read` | the full request and snapshot |
| `POST …/saved-routes` | `.write` | `jobId`, `routeIndex`, name, note |
| `POST …/saved-routes/{id}/label` | `.write` | name, note, `labelVersion` |
| `POST …/saved-routes/{id}/content` | `.write` | `jobId`, `routeIndex`, `contentVersion` |
| `POST …/saved-routes/{id}/delete` | `.write` | `contentVersion` |

- **Content only from a job result.** A save or a content replacement names a job and a route index
  while the job is readable; the server takes request, stops and snapshot from it. This is also how
  a shared route opened by its code, an edited result (index 0) or a build becomes the member's.
- **Without `exchange.loadouts.read`** a saved route in which a stored loadout counts, and **without
  `exchange.hangar.read`** one with a hangar ship, stands in the list without figures; every other
  route on it, and a save from such a job, answers `403 SCOPE_MISSING` (REQ-LXCH-010, REQ-TXCH-002).
- The member's limit of 50 saved routes answers `409 TRADE_ROUTE_SAVED_LIMIT_REACHED`. Name and note are
  member free text and never enter audit details or logs.
- Audited in the `TRADE_ROUTE` domain with the client id (REQ-AUDIT-005).

**Stop ratings** (REQ-TRADE-115…128):

- `GET …/stop-ratings` (`exchange.stopratings.read`) answers the aggregates per place and terminal,
  the data of the stop ratings page; `GET …/stop-ratings/mine` the member's own reports. An
  aggregate of fewer than three members is absent here, in job results, saved routes, the flight and
  its history, and one of fewer than five has `null` as its `distribution` (REQ-TRADE-125).
- `POST …/stop-ratings/reports` (`.write`) reports one rating under the web's rules (same-day
  replacement, one member one vote); `POST …/stop-ratings/reports/{id}/delete` deletes one's own.
  One report per request, no batch.
- A report stores its **origin**, the client id; it is shown nowhere. Reports and their deletion
  write no audit row (the rating exception of REQ-AUDIT-001: ratings are anonymous to admins too).

**For every write of this requirement:** an `Idempotency-Key` (REQ-XCH-020), one unit of the daily
write quota (REQ-XCH-023), version checks in the body (`409 VERSION_CONFLICT`), no exchange journal
and no undo in „Verbundene Anwendungen" (REQ-XCH-022 does not apply; accepted risk: a faulty client
can delete saved routes with no undo), and the live update of the member's web pages through
`traderoutes:{userId}` (REQ-XCH-030).

**A save whose answer was lost is not recognised again.** After a `502` or no answer the gateway
holds no answer to replay (REQ-XCH-020), so the same save under the same key runs again and can
store the route a second time. The client pulls the saved routes before it repeats a save, and
[the exchange document](../exchange/resources/saved-trade-routes.md#writing) says so. The second
route is visible and the member can delete it.

**Acceptance**

- [x] A save from a readable job stores the job's route; a save naming an expired job is
  `404 TRADE_ROUTE_JOB_EXPIRED`; a body carrying stops or a plan is `400 SCHEMA_INVALID`.
  *`ExchangeSavedTradeRoutesTest`, `ExchangeSavedTradeRouteRouteTest`.*
- [x] The 51st saved route is `409 TRADE_ROUTE_SAVED_LIMIT_REACHED`; a stale version is `409
  VERSION_CONFLICT`; a saved-route write is audited with the client id, a report is not.
  *`ExchangeSavedTradeRoutesTest`, `ExchangeStopRatingsTest`.*
- [x] A report stores the client id as its origin; a second report on the same day replaces the
  first.
  *`ExchangeStopRatingsTest`.*

#### REQ-TXCH-018 — The member's personal flight and flight history at parity with the web

Under `exchange.traderoutes.fly`, for the member's personal flight
(REQ-TRADE-133…154):

| Route | Body or answer |
| --- | --- |
| `GET …/flight` | the active flight with a strong `ETag` over the whole answer, so its three counters (position, loading-job rows, route) move it, and so do `pricesChanged`, a new price range and a changed ship; `If-None-Match` answers `304`; no flight answers `404 TRADE_ROUTE_NO_FLIGHT` |
| `GET …/flight/history` | the ended flights, newest first, at most 100 |
| `POST …/flight` | start: `startId`, `jobId`, `routeIndex` |
| `POST …/flight/position` | `flightId`, `fromStep`, `toStep`, `stepCounter` |
| `POST …/flight/loading-jobs/{rowId}` | `ticked`, optional `actualScu` and `actualPrice`, row `version` |
| `POST …/flight/marks` | `flightId`, the complete mark list, `routeCounter` |
| `POST …/flight/undo`, `…/flight/redo` | `flightId`, `routeCounter` |
| `POST …/flight/finish`, `…/flight/abandon` | `flightId`, `routeCounter`; answers the history entry's id |
| `POST …/flight/history/{id}/delete` | an empty object |

- **One flight per member, on every channel.** A start while a flight runs answers
  `409 TRADE_ROUTE_FLIGHT_RUNNING`; a client abandons it first. Mission flights stay off the
  exchange.
- **A start lands once.** The client makes the `startId` of REQ-TRADE-135, one per wish of the
  member, and keeps it for every repeat, under any `Idempotency-Key` and also after a refusal. The
  id counts before the job, so a repeat finds its flight after the job expired. Once the flight
  with it has ended, the answer is `409 TRADE_ROUTE_FLIGHT_START_USED`.
- **A command that lands late changes nothing** after a repeat of it was taken back, since each
  names its state: the step counter, the row version, the route counter, the flight.
- Accepted limit: an `abandon` without an answer that lands late ends its flight, although the member
  flew on. It is what the member sent, and the flight stands in the history.
- **A flight in which a stored loadout counts** answers `403 SCOPE_MISSING` without
  `exchange.loadouts.read`, for reads, writes and its history entry (REQ-LXCH-010).
- **A flight with a hangar ship** needs `exchange.hangar.read` in the same places (REQ-TXCH-002).
  The history lists either kind with its ships by type and without figures.
- **Writes.** Each carries an `Idempotency-Key` and counts one unit of the daily write quota (a
  five-stop flight takes about 30 to 60); no exchange journal and no undo in „Verbundene
  Anwendungen". Versions travel in the body: a stale row version, step counter or
  route counter is `409 VERSION_CONFLICT`, the step counter also when the convoy is back at the step
  the request names (REQ-TRADE-138); a position step already taken answers `200` as done.
- **A write names the flight it means.** A `flightId` or loading-job row that is not the running
  flight's answers `404 TRADE_ROUTE_NO_FLIGHT`, so a client that still shows an ended flight never
  changes the next one, whose counters start anew.
- **Prices are whole aUEC** (REQ-TXCH-005). An `actualPrice` equal to the shown planned price counts
  as the planned one, fractions included, and re-plans nothing.
- **A deviating actual value** re-plans the rest at once, as in the web; the answer carries the
  flight with its diff.
- **Edits in flight** are the route jobs of REQ-TXCH-015 with the flight as base (`.plan` and
  `.fly`). The server applies the result to the flight when the job ends, if the route counter and
  the rows it changes are unchanged; otherwise the job ends `FLIGHT_CHANGED` and the client offers
  to run it again. What a stopped, replaced or aborted job does to the flight stands in
  REQ-TRADE-146; a client reads the flight again after every end of an edit. Undo and redo of edits in flight live on the server and are the two flight
  writes above.
- **Live.** Every flight write publishes the sections `flight` and `flight-history` of
  `traderoutes:{userId}`, so the member's web pages follow (REQ-XCH-030); clients poll.
- Personal flights and the history write no audit row (the flight exception of REQ-AUDIT-001).

**Acceptance**

- [x] A flight started through a client shows in the web and the other way round; a second start is
  `409 TRADE_ROUTE_FLIGHT_RUNNING`. *`ExchangeTradeFlightsTest`.*
- [x] Two clients ticking different rows both succeed; the same row twice gives one
  `409 VERSION_CONFLICT`; a repeated position step is `200`. *`ExchangeTradeFlightsTest`.*
- [x] A repeated start answers its running flight, also after its job expired, and is
  `409 TRADE_ROUTE_FLIGHT_START_USED` once that ended; one without `startId` is refused.
  *`ExchangeTradeFlightsTest`, `ExchangeTradeFlightRouteTest`.*
- [x] A tick, mark, undo, redo or edit that lands after it was repeated and taken back is refused and
  changes nothing. *`ExchangeTradeFlightsTest`.*
- [x] A position step that lands after the convoy went on and back is `409 VERSION_CONFLICT` and
  moves nothing, also under a new `Idempotency-Key`; one without `stepCounter` is refused.
  *`ExchangeTradeFlightsTest`, `ExchangeTradeFlightRouteTest`.*
- [x] Two starts at the same time leave one flight and one `409 TRADE_ROUTE_FLIGHT_RUNNING`.
  *`ExchangeTradeFlightsTest`.*
- [x] An edit job on a flight changed meanwhile ends `FLIGHT_CHANGED` and leaves the flight as it is.
  *`ExchangeTradeFlightsTest`, `FlightEditApplyTest`.*
- [x] Undo and redo through a client move the same server-held history the web uses.
  *`ExchangeTradeFlightsTest`.*
- [x] A flight in which a stored loadout counts is closed to every read and write of a client without
  the loadout scope; its history entry carries no figures.
  *`ExchangeTradeFlightsTest`, `ExchangeTradeRouteHoldingsTest`.*
- [x] A flight with a hangar ship answers `403 SCOPE_MISSING` without `exchange.hangar.read`, and a
  refused start leaves no flight.
  *`ExchangeTradeFlightsTest`, `ExchangeTradeRouteHoldingsTest`.*

### Contract and rollout

#### REQ-TXCH-019 — The family's contract, documentation and approval

- **Contract.** Additive within `v1` (REQ-XCH-026, ADR-0219): a JSON Schema per request and answer
  under `ingest/src/main/resources/exchange/v1/schemas/`, the routes in the gateway's OpenAPI
  document, fixtures and goldens in the frozen contract (REQ-XCH-036), every leaf in the field
  ratchet.
- **Documentation.** Resource pages under `docs/exchange/` (route catalogue and jobs, editing, saved
  routes, stop ratings, flights) and one entry in `docs/exchange/changelog.md`; the refusal codes of
  REQ-TXCH-021 in `docs/exchange/errors.md`.
- **Approval.** No client is granted a trade-route scope before its approval amendment in
  `docs/legal/approved-clients.md`; the VerseKit amendment and its registry grant follow the
  release, each with a per-action yes from the owner. The privacy notice „Verbundene Anwendungen"
  names the trade-route scopes.
- **Handoff.** The VerseKit author receives a client-facing summary of the family (operations,
  scopes, limits, the base and the refusal codes); the owner sees the text before it is posted.

**Acceptance**

- [x] The contract test pins every family schema; `:frontend:checkExchangeDocs` passes with the
  new pages. *`ExchangeContractTest`, `ExchangeFieldRatchetTest`, `ExchangeGoldenAnswerTest`.*

#### REQ-TXCH-020 — The family is observed through the exchange's per-client counters

- The generic per-client counters of REQ-XCH-028 cover the family; the daily cap and the busy
  exchange search slot are refusal reasons there (`daily_cap`, `exchange_slot_busy`). The family has
  no per-route meter of its own.
- Route jobs of a client count in the route-job metrics with `channel="exchange"`
  (REQ-TRADE-178).

**Acceptance**

- [x] A daily-cap refusal and a busy-slot refusal each count once, under their reason and client.
  *`ExchangeLimitFilterTest`, `ExchangeRelayTest`.*

#### REQ-TXCH-021 — The family's refusal codes

Besides the exchange's gate contract (`404 NOT_FOUND`, `403 SCOPE_MISSING`, `403 NOT_PERMITTED`,
`401` / `403` client and installation codes, `429 RATE_LIMITED` / `QUOTA_EXCEEDED`,
`503 EXCHANGE_DISABLED`, `400 SCHEMA_INVALID`, `409 VERSION_CONFLICT`), the family adds exactly:

| Code | HTTP | When |
| --- | --- | --- |
| `TRADE_ROUTES_DISABLED` | 404 | the route tool is switched off |
| `TRADE_ROUTE_DAILY_CAP` | 429 | the client's daily route-job cap for the member is used up |
| `TRADE_ROUTE_BUDGET_EXCEEDED` | 429 | the member's per-minute route-job budget, web and exchange together, is used up |
| `TRADE_ROUTE_SEARCH_BUSY` | 503 | the exchange's search slot is taken |
| `TRADE_ROUTE_LONG_SLOT_FULL` | 503 | the long slot's queue is full |
| `TRADE_ROUTE_FAST_LANE_BUSY` | 503 | the fast lane's queue is full |
| `TRADE_ROUTE_EDIT_LIMIT_REACHED` | 429 | two edit steps of the member wait or run already, web and exchange together |
| `TRADE_ROUTE_SAVED_LIMIT_REACHED` | 409 | the member keeps 50 saved routes already |
| `TRADE_ROUTE_JOB_EXPIRED` | 404 | a job or base job unknown, expired or of another member or channel |
| `TRADE_ROUTE_BASE_NOT_USABLE` | 409 | a list result or the result of an edit in flight named as base or saved, or a flight base whose counter moved |
| `TRADE_ROUTE_UNKNOWN_REFERENCE` | 400 | an id that names no terminal, system, commodity, category, ship type, drive or hangar ship |
| `TRADE_ROUTE_SHIP_NOT_OFFERED` | 400 | a chosen catalogue type left the pickers |
| `TRADE_ROUTE_SHIP_NO_SPACESHIP` | 400 | the vehicle is no spaceship |
| `TRADE_ROUTE_SHIP_NO_QUANTUM_DRIVE` | 400 | the ship has no quantum drive |
| `TRADE_ROUTE_SHIP_DRIVE_NOT_OFFERED` | 400 | the chosen drive is no longer offered |
| `TRADE_ROUTE_SHIP_DRIVE_NOT_FITTING` | 400 | the chosen drive does not fit the ship |
| `TRADE_ROUTE_SHIP_CARGO_UNKNOWN` | 400 | the ship's hold is not known |
| `TRADE_ROUTE_SHIP_NO_CARGO` | 400 | the ship has no hold for cargo |
| `TRADE_ROUTE_SHIP_RESERVE_ABOVE_CAPACITY` | 400 | the reserve is larger than the hold |
| `TRADE_ROUTE_DRIVE_UNKNOWN` | 400 | a ship's quantum drive is unknown under an objective that needs flight times |
| `TRADE_ROUTE_END_EXCLUDED` | 400 | the start or the end is excluded as well |
| `TRADE_ROUTE_TOO_MANY_TERMINALS` | 400 | the request names more terminals than the route has stops |
| `TRADE_ROUTE_STOPS_INVALID` | 400 | fewer than 2 or more than the route limit stops, a terminal twice, a round trip's return given |
| `TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT` | 400 | a search with n above the search limit, or "optimise the rest" on a route longer than it |
| `TRADE_ROUTE_SYSTEM_UNREACHABLE` | 400 | start, end and forced terminals that cannot all reach each other; `starSystems` names the systems out of reach (REQ-TRADE-029) |
| `TRADE_ROUTE_POSITION_INVALID` | 400 | a position outside the route; a flight step that is none, a tick away from the convoy's stop, an end before the last stop |
| `TRADE_ROUTE_MARK_INVALID` | 400 | a mark for a terminal not on the route |
| `TRADE_ROUTE_PATH_NOT_FITTING` | 409 | a taken buy-sell path without an offer on both sides in the current data; one that does not fit hold or cash ends the job with this code as its result's `refusal` |
| `TRADE_ROUTE_BUILD_START_INVALID` | 400 | a build start without a start terminal |
| `TRADE_ROUTE_HOLD_NOT_ALLOWED` | 400 | `priorCargo: HOLD` on a step that does more than append one stop |
| `TRADE_ROUTE_NOT_FOUND` | 404 | an unknown or foreign saved route |
| `TRADE_ROUTE_SHARE_NOT_FOUND` | 404 | an unknown or revoked share code |
| `TRADE_ROUTE_NO_FLIGHT` | 404 | no personal flight runs |
| `TRADE_ROUTE_FLIGHT_RUNNING` | 409 | a start while a personal flight runs |
| `TRADE_ROUTE_FLIGHT_START_USED` | 409 | a start whose `startId` belongs to an ended flight |
| `TRADE_ROUTE_TICK_OUT_OF_BOUNDS` | 400 | an actual quantity or price beyond the hold, the cash or the cargo aboard (REQ-TRADE-139) |

A hangar ship without `exchange.hangar.read` and a stored loadout without `exchange.loadouts.read` are
`403 SCOPE_MISSING`. A job outcome is not a refusal:
`FLIGHT_CHANGED`, `DEADLINE`, `STOPPED`, `DISCARDED` and `ABORTED` are statuses of the job answer.

**Acceptance**

- [x] Each code is registered in `docs/exchange/errors.md`, raised by its case and passed on by the
  gateway; no other code leaves the family. *`TradeRouteExchangeCodesTest`, `ExchangeRelayTest`.*

## Out of scope

- Unit routes, mission routes and mission flights; creating, listing and revoking shares; the admin
  reset of ratings; the tool switch.
- Writing the member's stop overheads and convoy surcharges.
- A change feed of saved routes or reports; a public or anonymous trade-route route.
