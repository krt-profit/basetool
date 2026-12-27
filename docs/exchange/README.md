# Profit Basetool — Exchange API

The Exchange API lets **approved** third-party applications sync member data and work with the
units, job orders and bank accounts the member may access. Each client is approved publicly and
case by case. Members choose which capabilities to grant.

## At a glance

| | |
| --- | --- |
| Base URL | `https://ingest.profit-base.online/exchange/v1` |
| Sign-in | OAuth 2.0 device authorization grant against `https://profit-base.online/auth/realms/basetool`, public client, no secret — [authentication](authentication.md) |
| Proof of possession | DPoP (RFC 9449, ES256) on token requests and authenticated exchange calls. The schema and OpenAPI reads are public. |
| Formats | JSON Schema 2020-12. From the gateway, `GET /exchange/v1/openapi.json` returns the contract and `GET /exchange/v1/schemas/{name}.schema.json` returns a schema. |
| Reference | [OpenAPI reference](reference/) · [OpenAPI document](reference/exchange-v1.openapi.json) · [schemas](schemas/) |
| Errors | RFC 9457 problem+json with a stable `code` — [error registry](errors.md) |
| Versioning | additive within `v1` — [versioning](versioning.md) |

## Capabilities

A capability is an OAuth scope. A request passes only when the route's scope is in the token **and**
the registry grants it to the client.

| Scope | Allows |
| --- | --- |
| `exchange.connect` | the service document, labelling the installation, the account check |
| `exchange.blueprints.read` / `.write` | reading and changing the member's blueprints |
| `exchange.stock.read` / `.write` | reading and setting the member's stock lots, personal and shared |
| `exchange.hangar.read` / `.write` | reading and changing the member's own ships and loaners; reading the loaner matrix |
| `exchange.loadouts.read` | reading the member's own loadouts, and choosing and seeing the loadout a trade route or flight counts with; only with `exchange.hangar.read` |
| `exchange.loadouts.write` / `.notes` / `.share` | changing the member's own loadouts, reading and changing their private notes, and sharing them by code; each only with `exchange.loadouts.read` |
| `exchange.demand.read` | the anonymous open demand of the member's units |
| `exchange.demand.details` | with `.read`, the single orders of units where the member is a Logistician |
| `exchange.orgunits.read` | the org units the member directly belongs to |
| `exchange.orgstock.read` | the shared warehouse stock of those units, one pool per unit |
| `exchange.orgstock.details` | with `.read`, the single named entries in the pools of units where the member is a Logistician |
| `exchange.orgstock.write` | booking stock into and out of the pools of units where the member is a Logistician, and those units' rosters |
| `exchange.refinery.read` / `.write` | reading the member's own refinery orders, and creating, updating, picking up, cancelling and deleting them and their goods |
| `exchange.refinery.store` | booking a picked-up refinery order's yield into stock, and reading the store choices |
| `exchange.drafts.blueprints` / `.refinery` | staging blueprints or refinery orders for review in the browser |
| `exchange.bank.read` | reading accessible accounts, bookings, balance series and the member's own requests |
| `exchange.bank.request` | raising, correcting and cancelling the member's own booking requests |
| `exchange.bank.queue` | reading the bank-staff queue within the member's bank authority |
| `exchange.joborders.read` | reading orders the member relates to through their units or as an assignee |
| `exchange.joborders.write` | reading create options and creating, cancelling, retargeting or commenting on aUEC orders within the member's authority |
| `exchange.patch.read` / `.write` | reading the latest patch change with its wipe list and the member's home-location prompt, and making the member's home-location choice; `.write` only with `.read` |
| `exchange.traderoutes.plan` | searching trade routes and reading the catalogue and the member's stop times for them; also tells what kind of thing a share code opens |
| `exchange.traderoutes.read` / `.write` | reading the member's saved trade routes, and saving, renaming, replacing and deleting them; `.write` only with `.read` |
| `exchange.traderoutes.fly` | reading, starting, changing and ending the trade route the member flies, and reading and deleting from their flight history |
| `exchange.stopratings.read` / `.write` | reading the stop ratings and the member's own reports, and reporting and deleting one's own; `.write` only with `.read` |

`catalog/locations` needs `exchange.catalog.starmap.read` and `catalog/resolve` the read scope of
the catalogue domain its `kind` resolves; until the [transition](resources/catalog.md#scopes) ends,
any exchange scope still passes.

## Pages

- [Quick start](quickstart.md) — from the sandbox to a first synced blueprint in about fifteen
  minutes.
- [Authentication](authentication.md) — the device login, DPoP proofs, the server nonce,
  refreshing, disconnecting, and the [DPoP reference implementation](dpop-reference/README.md).
- [Formats](formats.md) — item references, quantities, qualities, places, provenance, the offline
  file envelope.
- [Errors](errors.md) — every `code`, its status and what a client does about it.
- [Versioning](versioning.md) — the stability promise and how the contract grows.
- [Client security requirements](client-security.md) — sign-in, DPoP, token storage, releases.
- [Becoming an approved client](onboarding.md) — how to apply and what approval means.
- [Local sandbox](sandbox.md) — the Basetool on your own machine, with a test client and synthetic
  members, to build and test a client against: requirements, test scenarios, troubleshooting.
- [Conformance fixtures](examples/README.md) — valid and invalid examples for every schema.
- [Sync guide](sync-guide.md) — pull before push, baselines, tombstones, conflicts, idempotency, the
  mass-change guard, rate limits and back-off. Read it before writing a sync.
- [Changelog](changelog.md) — contract changes, dated.

## Resources

- [Connect](resources/connect.md) — the service document, labelling the installation, the account
  check.
- [Catalogue](resources/catalog.md) — resolving item references, the warehouse locations.
- [Blueprints](resources/blueprints.md) — the blueprint feed and blueprint changes.
- [Stock](resources/stock.md) — stock lots, setting quantities, what a book-out does.
- [Ships](resources/ships.md) — the ship feed, links, upserts and removals.
- [Loaners](resources/loaners.md) — the feed of the loaners the Basetool keeps from the member's
  ships, and the loaner matrix.
- [Loadouts](resources/loadouts.md) — the feed of the member's loadouts: slots, paint, weapon
  assignment and how each entry stands against the current Build, the change sets for
  them, and the private notes.
- [Org demand](resources/org-demand.md) — the anonymous open demand of the member's units.
- [Org units](resources/org-units.md) — the org units the member directly belongs to.
- [Org stock](resources/org-stock.md) — the shared warehouse stock of the member's units, and
  booking it in and out as a Logistician.
- [Refinery orders](resources/refinery-orders.md) — the feed of the member's own refinery orders,
  creating, updating, picking up and storing them.
- [Store choices](resources/store-choices.md) — the receivers and job orders a pickup's store
  lines name.
- [Drafts](resources/drafts.md) — blueprint and refinery drafts reviewed in the browser.
- [Bank](resources/bank.md) — the Kartellbank accounts the member views, their bookings and
  balance series.
- [Patch change](resources/patch-change.md) — the latest patch change with its wipe list, and the
  member's home-location choice after it.
- [Job orders](resources/job-orders.md) — the job orders of the member's units and those the member
  works on, with their progress, and creating, cancelling, retargeting and commenting on aUEC orders
  as a Logistician; switched on with the first grant of each scope.
- [Trade routes](resources/trade-routes.md) — searching the best trade routes for a ship list, with
  the catalogue and the member's stop times.
- [Editing trade routes](resources/trade-route-editing.md) — re-planning, better stops, further
  stops and more cargo on a computed route.
- [Saved trade routes](resources/saved-trade-routes.md) — the member's saved routes: reading,
  saving, renaming, replacing and deleting them.
- [The flown trade route](resources/trade-route-flight.md) — the member's running flight: reading,
  ticking, marking, editing and ending it, and the flight history.
- [Stop ratings](resources/stop-ratings.md) — danger, bugs and availability as the members report
  them, and the member's own reports.

## Support

Questions about an application or an approved client go to the issue tracker of
[krt-profit/basetool](https://github.com/krt-profit/basetool/issues). Report a security problem
privately as its [security policy](https://github.com/krt-profit/basetool/security/policy)
describes, never in a public issue.
