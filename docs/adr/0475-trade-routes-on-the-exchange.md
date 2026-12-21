# ADR-0475 — Trade routes on the exchange

- **Status:** Accepted
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** amends [ADR-0216](0216-the-exchange-api-is-a-separate-contract-on-the-ingest-gateway.md)
  (the exchange's resource allow-list) and
  [ADR-0468](0468-members-get-the-english-display-names-of-contracts-and-factions.md) (the starmap
  name) · spec [`trade-routes-exchange.md`](../specs/trade-routes-exchange.md) `REQ-TXCH-*` ·
  [`trade-routes.md`](../specs/trade-routes.md) · [`external-exchange.md`](../specs/external-exchange.md)
  (REQ-XCH-009, REQ-XCH-020, REQ-XCH-022, REQ-XCH-023, REQ-XCH-050) ·
  [ADR-0354](0354-bank-resources-on-the-exchange.md) (the precedent of a family of its own) ·
  [ADR-0469](0469-catalogue-routes-narrow-to-their-domain-scopes-after-a-transition.md) ·
  [ADR-0473](0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md) · decided in
  [#3466](https://github.com/krt-profit/basetool/issues/3466),
  [#3472](https://github.com/krt-profit/basetool/issues/3472),
  [#3475](https://github.com/krt-profit/basetool/issues/3475),
  [#3489](https://github.com/krt-profit/basetool/issues/3489),
  [#3490](https://github.com/krt-profit/basetool/issues/3490) and
  [#3469](https://github.com/krt-profit/basetool/issues/3469)

## Context

The route tool ([`trade-routes.md`](../specs/trade-routes.md)) plans, edits, saves and flies trade
routes in the web. Members want the same in a connected application such as VerseKit. Two things
set it apart from the exchange's other resources:

- a route is a **computation**, often a minute of CPU on a backend replica with three cores, not a
  stored record a client syncs; a client in a loop can starve the web's planner;
- the route tool's stored state (saved routes, stop ratings, the personal flight) is written from
  computed results, so a client that sent its own route would bypass the engine and its checks.

## Decision

1. **A route family of its own without a switch of its own**: `/exchange/v1/trade-routes/**` on
   the gateway, `/api/v1/exchange/trade-routes/**` on the backend, `GET` and `POST` only, routes
   listed one by one. The global exchange switch, the per-client grants and the route tool's switch
   `traderoutes.enabled` (`404 TRADE_ROUTES_DISABLED`) are its gates. No anonymous route.
2. **Six scopes**: `exchange.traderoutes.plan` (route jobs, the route catalogue, the stored stop
   overheads), `.read` and `.write` (saved routes), `.fly` (the personal flight and its history),
   `exchange.stopratings.read` and `.write`. Each write scope is granted only with its read scope.
   The route catalogue answers under `.plan` only, as ADR-0469 asks catalogue data to be read under
   the scope that needs it.
3. **Starting a route job is a computation, not a write**: no `Idempotency-Key`, no unit of the
   daily write quota; a retry joins the running job or reads the result cache. A **daily cap of 300
   job starts per client and member** (UTC day) and the member's per-minute budget, shared with the
   web, bound it.
4. **Exchange searches hold at most one of the two short search slots**, so the web always keeps
   one; the long slot is shared with web jobs first. **One search job per member and channel**: a
   client's search never discards the web's or another client's.
5. **Delivery by polling**: `202` with the job id, a job readable 30 minutes after it ends, and only
   by its member through the channel that started it.
6. **Edit steps name a base**: the job id and route index of a readable job of the same member and
   channel, or the member's flight with its route counter, and send only what changes. The
   route-job layer resolves the base for the stateless engine.
7. **Saved routes, rating reports and flight writes are single writes**: each under an
   `Idempotency-Key` and one unit of the daily write quota, version-checked in the body, **without
   an exchange journal and without undo** in „Verbundene Anwendungen". Undo and redo of edits in
   flight are flight writes on the server-held history the web uses.
8. **Content comes only from a job result or the flight.** A save, a content replacement and a
   flight start name a job and a route index; a client never sends stops, a cargo plan or a
   snapshot.
9. **A place carries its English starmap name** in this family, members only, read through
   ADR-0468's one seam `CatalogueDisplayNameReader` and classed `DISPLAY_NAME`. This extends
   ADR-0468 decision 1 to the trade-route family; descriptions and German texts stay out.

## Consequences

- A client can do what the web planner does without a second engine, and the web keeps a search
  slot whatever clients do.
- Route jobs are bounded per client and member by the daily cap, and per member by the shared
  budget; a cache hit still counts against the cap, so a client cannot poll the cache for free.
- A faulty client can delete saved routes and change the flight with no undo in „Verbundene
  Anwendungen" (accepted risk); saved-route writes are audited with the client id and a report
  stores the client as its origin, so its writes can be found.
- The game-text exception of ADR-0468 now covers two consumers through the same single class; a
  further game text on the exchange still needs a decision.
- A client that needs a refusal reason reads a code: the family registers its own codes in
  `docs/exchange/errors.md`.

## Alternatives considered

- **Routes under `/me/…`** beside the member's other resources: mixes a computation with synced
  records and leaves no prefix to switch or count the tool by.
- **Job starts as writes** under the write quota: a planning session of a few dozen steps would eat
  the quota that saves and flight ticks need; a cache hit or a retry would cost a write.
- **First-come search slots**: a busy client could hold both slots and lock the web out.
- **Saved routes as a synced resource with journal and undo**: a feed and a journal for a list of at
  most 50 routes the member edits through computed content; the cost is out of proportion.
- **Client-sent snapshots or route content**: would store a route the engine never computed.
- **The working state sent by value**, with client-sent cargo plans, for edit steps: the server
  would have to re-verify every plan it did not compute.
- **A signed route token** carrying the working state: large tokens on every step, and a token
  outlives the data version it was signed on.
- **No starmap names**, as the map first decided: a client would need the `starmap` catalogue domain
  and its scope to show a route's places by name; the owner chose the names in the family.
