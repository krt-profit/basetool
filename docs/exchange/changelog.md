# Changelog

Changes to the Exchange API contract, newest first. Every change within `v1` is additive, except
the one narrowing on a transition named in [versioning](versioning.md).

## 2026-12-27

- **Added: safety margin of trade routes.** A request may carry `safetyMarginPercent`, 0 to 25; left
  out, it is 5. Routes, candidates and alternatives are chosen and ranked by prices that much worse
  than expected. The results carry both: `cautious` beside the figures, `cautiousPrice` beside
  `price`, `cautiousProfit` and `cautiousPlanned`
  ([searching](resources/trade-routes.md#searching),
  [the result](resources/trade-routes.md#the-result)).
- **Changed: `capital` of a trade route is planned at the cautious prices.** The starting capital
  lasts even when the purchases are dearer by the margin. Send `safetyMarginPercent: 0` for the
  former figure.
- **Added: `priceRange` of a trade.** Between which prices an offer moved since the last patch, as a
  hint ([the result](resources/trade-routes.md#the-result)).
- **Changed: `price` of a trade is the average, not the last reported price.** The latter is
  `lastPrice` beside it, also in the deviations of an opened route
  ([the result](resources/trade-routes.md#the-result)).
- **New: trade routes with the member's loadouts.** With `exchange.loadouts.read` a hangar ship of a
  route counts with its active, its default or a stored loadout, the active one when `loadout` is left
  out. Jobs, saved routes and flights in which a stored loadout counts open with that scope, and
  `ships[].loadout` tells what it means: the loadout, `chosenGone`, `craftedDrive` and `standIns`
  ([trade routes](resources/trade-routes.md#the-result)). Additive: one optional field.
- **Changed: two refusals of trade routes.** Without `exchange.loadouts.read` a job whose chosen
  loadout is gone answers `403 SCOPE_MISSING`, like one whose loadout exists; it was readable before.
  A step, a save or a flight start on a job without a route answers `403 SCOPE_MISSING` instead of
  `409 TRADE_ROUTE_BASE_NOT_USABLE` when the client may not read a ship or loadout of the job, so also
  without `exchange.hangar.read`.
- **Changed: `POST /exchange/v1/share-codes/open` also opens with `exchange.traderoutes.plan`.** Without
  `exchange.loadouts.read` the answer names the kind only, also for a loadout
  ([sharing by code](resources/loadouts.md#sharing-by-code)).
- **Clarified: a loadout change set and a take-over can answer `409 PESSIMISTIC_LOCK`.** They wait at
  most 1.5 seconds for a part or paint that another change, such as a catalogue import, holds, a
  change set also for the active marks of its ships, and are then refused; nothing was written. Retry
  the same request under the same key
  ([loadout errors](resources/loadouts.md#errors)). No schema changes.

## 2026-12-26

- **New: sharing loadouts by code.** `POST /exchange/v1/me/loadouts/{id}/share` and `…/share/end` start
  and end the share of a loadout under `exchange.loadouts.share`.
  `POST /exchange/v1/share-codes/open` answers what a code opens under `exchange.loadouts.read`, and
  `POST /exchange/v1/me/loadouts/take-over` copies a shared loadout onto a ship of the member under
  `exchange.loadouts.write`. A code travels in a body only. Opening and taking over share a budget
  of 30 lookups a minute with the member's web session. The member's undo ends the shares a client
  started. A take-over keeps its `Idempotency-Key` with the copy, so a retry after a lost answer
  copies nothing twice; no answer of it is cached, so a retry tells the present state, and one after
  `409 VERSION_CONFLICT` can succeed under the same key.
  Additive: four routes, the schema `loadout-share` and the codes `SHARING_BANNED`, `SHARE_NOT_FOUND`,
  `SHIP_TYPE_MISMATCH` and `SHARE_NOT_COPYABLE`; `LOADOUT_LIMIT` and `NAME_NOT_ALLOWED` now also
  answer a whole request ([sharing by code](resources/loadouts.md#sharing-by-code)).
- **Clarified: a change set whose answer was lost.** After a `502` the set may have been applied, and
  its retry under the same key runs again, except for org stock. The guide lists what each op
  answers when it had been applied
  ([when the answer was lost](sync-guide.md#when-the-answer-was-lost)). Nothing behaves differently.
- **Fixed: a repeated org-stock change set is booked once.** Until now a repeat under the same
  `Idempotency-Key` could book a second time when the first answer was lost on the way or timed
  out. The server now keeps the key of a change set that applied at least one op for 7 days with its
  result and answers the repeat with it, also after the member confirmed the set in the browser.
  Another change set under the key is `422 IDEMPOTENCY_KEY_REUSED`. No schema changes
  ([org stock](resources/org-stock.md#a-repeated-change-set)).
- **Changed: `HANGAR_LOANERS_BUSY` covers every change that locks the member's ships and loaners.**
  A ship or loaner change set that meets a patch change or another write of the same member waits at
  most 1.5 seconds and is then refused, as behind a catalogue update; it waited longer before.
  Retry it the same way ([errors](errors.md#request-errors)). No schema changes.
- **Fixed: a change set beside a patch change answers `409 PESSIMISTIC_LOCK`.** A stock, org-stock,
  ship or loaner change set that arrived while a patch change was being recorded got `502
  BACKEND_RELAY_FAILED`, which left open whether anything was written. Nothing is: retry the same
  request under the same key ([errors](errors.md#request-errors)). A stock set that only raises
  materials counted in SCU still goes through. No schema changes.
- **Changed: a home-location choice can answer `409 PESSIMISTIC_LOCK` and `409 HANGAR_LOANERS_BUSY`.**
  `POST /exchange/v1/me/patch-change/home-location` waits at most 1.5 seconds while a patch change
  is being recorded (`PESSIMISTIC_LOCK`) and at most 1.5 seconds for a ship another change holds
  (`HANGAR_LOANERS_BUSY`) and is then refused; nothing moved. It waited longer before and could end
  in a `5xx`. Retry the same request under the same key
  ([patch change](resources/patch-change.md#errors)). No schema changes.

## 2026-12-25

- **Fixed: the mass-change guard judges a stock lot by what the batch leaves it with.** Several ops
  on one lot count once, by the lot's quantity before the batch and after its last op, so a cut in
  steps counts like one cut and a rise the batch takes back covers no other lot's fall
  ([the mass-change guard](sync-guide.md#the-mass-change-guard)). No schema changes.

## 2026-12-24

- **New: the loadout feed.** `GET /exchange/v1/me/loadouts` answers the member's loadouts as a
  snapshot and a change feed with tombstones, under `exchange.loadouts.read`, at most 100 a page. A
  loadout carries the slots the member set with how each part was got, its qualities and a `status`
  against the current Build, the paint, the weapon assignment, three counters and whether it is
  active, shared or dormant ([loadouts](resources/loadouts.md)). Additive: a new route, the schema
  `loadout` and the page definition `loadoutPage`; the sandbox seeds a loadout
  ([sandbox](sandbox.md)).
- **New: one loadout resolved.** `GET /exchange/v1/me/loadouts/{id}/resolved` answers every slot of
  the ship with the part that counts, why a factory part stands in, and who fires which mount, under
  `exchange.loadouts.read`. A dormant loadout answers `409 LOADOUT_DORMANT`. Additive: a new route,
  the schema `resolved-loadout` and one error code ([loadouts](resources/loadouts.md)).
- **New: changing loadouts.** `POST /exchange/v1/me/loadouts/changes` links, creates, changes,
  activates and deletes loadouts under `exchange.loadouts.write`, at most 100 ops and 2,000 slot
  changes a set. An op names only what it changes; one refused slot refuses the op, and the result
  item names every slot concerned in the new optional field `slots`. Deletes count for the
  mass-change guard. Any set can answer `409 HANGAR_LOANERS_BUSY`. Additive: a
  new route, the change set `loadoutChangeSet`, one optional result field and twelve per-op reasons
  ([changing loadouts](resources/loadouts.md#changing-loadouts--post-exchangev1meloadoutschanges)).
- **New: private notes on loadouts.** `GET /exchange/v1/me/loadouts/{id}/notes` answers the notes of
  one loadout, and `POST /exchange/v1/me/loadouts/{id}/notes/changes` sets and deletes them, at most
  100 ops a set, both under `exchange.loadouts.notes`. Deletes count for the mass-change guard; no
  undo brings a text back. A change set can answer `409 HANGAR_LOANERS_BUSY`. Additive: two
  routes, the schema `loadout-notes`, the change set `loadoutNoteChangeSet` and the reason
  `NOTE_TOO_LONG` ([loadouts](resources/loadouts.md)).
- **New: four scopes for the member's loadouts.** `exchange.loadouts.read`, granted only with
  `exchange.hangar.read`, and `exchange.loadouts.write`, `.notes` and `.share`, each granted
  only with `exchange.loadouts.read` ([capabilities](README.md#capabilities)). No client has
  them yet; apply for the ones your client needs ([onboarding](onboarding.md)).
- **New: `slotKind` on the ports of `items` and `loadouts`.** For members, a port of
  `defaultLoadout[]` and `ports[]` names the kind of loadout slot it is, such as `WEAPON_GUN`; a
  port without it is not offered as a slot
  ([catalogue domains](resources/catalog-domains.md)). Additive: one optional field.
- **New: the cargo of a ship by purpose.** Rows of the catalogue domain `ships` carry
  `installedScu` (every cargo grid together), `craftingScu` (workbenches and fabricators) and
  `miningScu` (mined material) beside `cargoScu`
  ([catalogue domains](resources/catalog-domains.md)). Additive: new fields of `catalog-ships`.
- **Fixed: `cargoScu` of `ships` is the normal cargo hold only.** It could hold the installed
  total, workbench storage included, such as 14 instead of 12 SCU for the Clipper. It is `null`
  while only that total is known. `cargoContainerScu` lists the sizes of the freight grids only.
- **Added: trade routes.** The new route family `/exchange/v1/trade-routes` lets a client compute
  trade routes as the Basetool's route tool does ([trade routes](resources/trade-routes.md)). It
  answers `404 TRADE_ROUTES_DISABLED` until the tool is switched on, and no client holds its scopes
  before its approval names them.
  - `GET …/catalog` and `GET …/settings`: the catalogue a request is built from, with an `ETag`,
    and the member's stop times.
  - `POST …/jobs/search`, `GET …/jobs/{id}` and `POST …/jobs/{id}/stop`: a search as a job to poll.
    A start takes no `Idempotency-Key`; a client starts at most 300 jobs per member and UTC day.
  - `POST …/jobs/open-saved` and `…/jobs/open-shared`: a saved route, or a shared one by its code,
    planned anew on today's data, with its deviations.
  - `POST …/jobs/replan`, `…/optimise`, `…/candidates` and `…/alternatives`:
    [edit steps](resources/trade-route-editing.md) on an earlier result of the client.
  - `GET …/saved-routes`, `GET …/{id}`, `POST …/saved-routes` and `POST …/{id}/label`,
    `…/content` and `…/delete`: the member's saved routes
    ([saved trade routes](resources/saved-trade-routes.md)).
  - `GET` and `POST …/flight`, `…/flight/position`, `…/loading-jobs/{id}`, `…/marks`, `…/undo`,
    `…/redo`, `…/finish`, `…/abandon`, `GET …/flight/history` and `POST …/history/{id}/delete`: the
    route the member flies. Edit jobs take the flight as `base`, and a job can end with status
    `FLIGHT_CHANGED` ([the flown trade route](resources/trade-route-flight.md)).
  - `GET …/stop-ratings`, `GET …/stop-ratings/mine`, `POST …/stop-ratings/reports` and
    `POST …/reports/{id}/delete`: what members report about stops. An aggregate is absent while
    fewer than three members report the object, and its `distribution` is `null` while fewer than five
    do ([stop ratings](resources/stop-ratings.md)).
  - A request may carry `stopTimes`, the minutes a stop costs, in place of the member's own
    ([searching](resources/trade-routes.md#searching)).
  - `dataAt` in a job result, a saved route and the flight tells when the prices were last synced.
  - `reasons` of a duration may hold `FACTORY_DRIVE_ASSUMED`: the ship counts with the factory drive
    of its type ([the result](resources/trade-routes.md#the-result)).
  - `frozenShipValues` in a job and in a saved route tells that its ships keep values of a shared
    route, which `request` cannot carry ([the result](resources/trade-routes.md#the-result)).
  - A problem may carry `starSystems`, and `errors` also with `TRADE_ROUTE_UNKNOWN_REFERENCE`.

## 2026-12-23

- **Fixed: the standings of a scope in `factions` come lowest first.** The schema
  `catalog-factions` promises that order, but a ladder the game files list highest first, such as
  Wikelo Emporium's, was delivered in that order. No schema changes
  ([catalogue domains](resources/catalog-domains.md)).

## 2026-12-22

- **Clarified: a starmap object is identified by its `guid`.** In the catalogue domain `starmap`
  a `bt` may come to carry another `guid` in a later version, and the entry point's `redirects`
  may name merged objects; it is empty for now. Key stored starmap objects by `guid` and apply
  `redirects` as for the other domains ([catalogue domains](resources/catalog-domains.md)). No
  schema changes.

## 2026-12-21

- **Changed: `catalog/resolve` counts against the domain of every kind.** A resolve of
  `BLUEPRINT`, `MATERIAL` or `SHIP_TYPE` now costs one transfer of `blueprints`,
  `commodities` or `ships` per started block of 500 references, as `ITEM` already did for
  `items` ([limits](resources/catalog-domains.md)).
- **Deprecated: `catalog/resolve` and `catalog/locations` under any exchange scope.**
  `GET /exchange/v1/catalog/locations` now requires `exchange.catalog.starmap.read`, and
  `POST /exchange/v1/catalog/resolve` the read scope of the catalogue domain its `kind` resolves:
  `exchange.catalog.blueprints.read`, `.items.read`, `.commodities.read` or `.ships.read`
  ([catalogue](resources/catalog.md#scopes)). Until the end of the transition, which the service
  document names as the `sunset` of its `deprecations` entry, a token with any other exchange
  scope keeps working. From that date it gets `403 SCOPE_MISSING`. Request the catalogue scopes
  now. This is the one narrowing within `v1` that runs on a transition instead of a `v2`
  ([versioning](versioning.md)).
- **New: the catalogue domains `starmap` and `shops`.**
  `GET /exchange/v1/catalog/starmap` and its pages deliver one row per starmap object with its
  type, parent, star system, position and storage registration, for members with its English
  name and whether the Basetool's starmap shows it, behind the scope
  `exchange.catalog.starmap.read`. `GET /exchange/v1/catalog/shops` and its pages deliver one row
  per shop with its entity, location, kind, brand, starmap object and item list, without prices,
  to members only, behind the scope `exchange.catalog.shops.read`
  ([catalogue domains](resources/catalog-domains.md)).
  Additive: new routes, the new schemas `catalog-starmap` and `catalog-shops`, and the page
  definitions `starmapPage`, `starmapPublicPage` and `shopsPage`.
- **New: the catalogue domains `ships` and `loadouts`.**
  `GET /exchange/v1/catalog/ships` and its pages deliver one row per ship and vehicle type with
  its manufacturer, vehicle kind, variant group, size, crew, mass, hull health, cargo, tags and
  the paints that fit it, for members with its English name, role and career, behind the scope
  `exchange.catalog.ships.read`. `GET /exchange/v1/catalog/loadouts` and its pages deliver the
  default loadout of each type, keyed by the type's ids, behind the scope
  `exchange.catalog.loadouts.read` ([catalogue domains](resources/catalog-domains.md)).
  Additive: new routes, the new schemas `catalog-ships` and `catalog-loadouts`, and the page
  definitions `shipsPage`, `shipsPublicPage`, `loadoutsPage` and `loadoutsPublicPage`.
- **New: the catalogue domains `contracts`, `contract-scenarios` and `factions`.**
  `GET /exchange/v1/catalog/contracts` and its pages deliver one row per contract and sub contract
  with its identity, factions, standing band, release flags, cooldowns, layered rules, places,
  location queries and prerequisites and rewards, and for members its English title,
  contractor, mission type and place names; `GET /exchange/v1/catalog/contract-scenarios` and
  its pages one row per contract scenario with its tiers; both behind the scope
  `exchange.catalog.contracts.read`.
  `GET /exchange/v1/catalog/factions` and its pages deliver one row per faction reputation with
  its allies, enemies, the scopes and standing ladders of its reputation context, its perk lists
  and the game factions that use it, for members with their English names, behind the scope
  `exchange.catalog.factions.read`
  ([catalogue domains](resources/catalog-domains.md)). Additive: new routes, the new schemas
  `catalog-contracts`, `catalog-contract-scenarios` and `catalog-factions`, and the page
  definitions `contractsPage`, `contractsPublicPage`, `contractScenariosPage`,
  `contractScenariosPublicPage`, `factionsPage` and `factionsPublicPage`.
- **New: the catalogue domains `blueprints`, `blueprint-pools` and `commodities`.**
  `GET /exchange/v1/catalog/blueprints` and its pages deliver one row per blueprint with its
  produced item, category, craft and dismantle values, its recipe and its dismantle returns;
  `GET /exchange/v1/catalog/blueprint-pools` and its pages one row per blueprint pool with every
  slot; both behind the scope `exchange.catalog.blueprints.read`.
  `GET /exchange/v1/catalog/commodities` and its pages deliver one row per commodity with its
  type, density, resource type with its default cargo containers, refining target and resource
  group path, behind the scope `exchange.catalog.commodities.read`
  ([catalogue domains](resources/catalog-domains.md)). Additive: new routes, the new schemas
  `catalog-blueprints`, `catalog-blueprint-pools` and `catalog-commodities`, the page definitions
  `blueprintsPage`, `blueprintsPublicPage`, `blueprintPoolsPage`, `blueprintPoolsPublicPage`,
  `commoditiesPage` and `commoditiesPublicPage`, and a `domain` in `catalog-entry` and
  `catalog-page` that may now contain hyphens.
- **New: the three domains on the public catalogue route.** `GET`/`HEAD
  /catalog/v1/public/blueprints`, `/catalog/v1/public/blueprint-pools` and
  `/catalog/v1/public/commodities` and their pages deliver each domain's public variant without a
  token, as the route does for `manufacturers` and `items`
  ([catalogue domains](resources/catalog-domains.md#public-route)). Additive: new routes.
- **New: `contracts`, `contract-scenarios` and `factions` on the public catalogue route.**
  `GET`/`HEAD /catalog/v1/public/contracts`, `/catalog/v1/public/contract-scenarios` and
  `/catalog/v1/public/factions` and their pages deliver each domain's public variant without a
  token ([catalogue domains](resources/catalog-domains.md#public-route)). Additive: new routes.
- **New: `ships` and `loadouts` on the public catalogue route.**
  `GET`/`HEAD /catalog/v1/public/ships` and `/catalog/v1/public/loadouts` and their pages deliver
  each domain's public variant without a token
  ([catalogue domains](resources/catalog-domains.md#public-route)). Additive: new routes.
- **New: `starmap` on the public catalogue route.**
  `GET`/`HEAD /catalog/v1/public/starmap` and its pages deliver the domain's public variant
  without a token; `shops` is members-only and has no public route
  ([catalogue domains](resources/catalog-domains.md#public-route)). Additive: new routes.

## 2026-12-20

- **New: the anonymous public catalogue route.** `GET`/`HEAD /catalog/v1/public/<domain>` and its
  pages `…/v/<version>/<n>` deliver the public variant of each catalogue domain without a token,
  cached publicly; the route is switched off until the Basetool announces it
  ([catalogue domains](resources/catalog-domains.md#public-route)). The member entry point now
  refers to `catalog-entry#/$defs/member`. Additive: new routes, the definitions `member` and
  `public` of `catalog-entry`, and `variant` pinned in each page definition.
- **New: limits of the public catalogue route.** 120 requests per minute per network,
  1200 per minute for the whole route (`503 PUBLIC_CATALOG_BUSY`) and 50 entry-point transfers per
  network, domain and UTC day (`429 QUOTA_EXCEEDED`); a `304` is free
  ([public route limits](resources/catalog-domains.md#public-route-limits)). Additive: the new code
  `PUBLIC_CATALOG_BUSY` and the `429` answers of the public routes.
- **New: markers of corrected catalogue values.** Every catalogue row carries `corrections`, one
  entry per delivered value a curator or scmdb corrected: where the row holds it, where the game
  files hold it, their raw value and whether it changed since; the member variant adds the reason,
  evidence, source and confirming build ([catalogue domains](resources/catalog-domains.md)).
  Additive within the unreleased catalogue routes: the required field `corrections` of
  `catalog-row` and the new schema `catalog-correction`.
- **New: an item's declared ports and tags.** A row of the catalogue domain `items` carries
  `ports`, the ports the item's definition declares with their sizes, types, flags and tags, and
  `tags` and `requiredTags`, the item's own tags; the public variant leaves out the flags and every
  value the unencrypted game files do not attest ([catalogue domains](resources/catalog-domains.md)).
  Additive: new fields of `catalog-items` and the definitions `portDefinition` and
  `portDefinitionPublic`.
- **New: the catalogue domain `items`.** `GET /exchange/v1/catalog/items` and its pages deliver one
  row per game item with its values, stat base values, default loadout ports and default mounts,
  behind the scope `exchange.catalog.items.read`
  ([catalogue domains](resources/catalog-domains.md)). Additive: new routes, the new schema
  `catalog-items` and the page definition `itemsPage`.
- **New: catalogue domains as snapshots.** `GET /exchange/v1/catalog/<domain>` names the current
  version of a catalogue domain with its pages, freshness, attribution and redirects; its pages
  `…/v/<version>/<n>` are immutable. The first domain is `manufacturers`, behind the scope
  `exchange.catalog.manufacturers.read` ([catalogue domains](resources/catalog-domains.md)).
  Additive: new routes, new schemas `catalog-entry`, `catalog-page`, `catalog-row`,
  `catalog-manufacturers` and `attribution`, and the codes `CATALOG_VERSION_EXPIRED` and
  `CATALOG_NOT_READY`.

## 2026-12-13

- **New: a ship type resolves by RSI's store name.** An `item-ref` takes the optional field
  `rsiName`, tried after `locKey` and before `name`. For `SHIP_TYPE` it is compared, ignoring case,
  with the store names of the ship types' RSI identities, which the Basetool reads from a curated
  pledge dataset, so it also finds a concept ship no game file lists; a store name several types
  share is `ambiguous`. `catalog/resolve` and the ship change sets' `shipType` take it, and every
  other kind ignores it ([catalogue](resources/catalog.md), [formats](formats.md),
  [ships](resources/ships.md)). Additive: one optional field of `item-ref`, and a reference with
  only `rsiName` is valid.

## 2026-12-04

- **Clarified: a ship type's `name` keeps its manufacturer word.** `catalog/resolve` and the ship
  change sets compare a `SHIP_TYPE` `name` with the type's full in-game name, such as
  `Anvil Carrack`. Unlike the Basetool's hangar import they never drop the manufacturer word, so a
  bare `Carrack` answers `ambiguous`; send the name as the game spells it
  ([catalogue](resources/catalog.md)). No schema or behaviour changes.
- **New: a change a client must act on is posted on its application issue first.** A new issuer or
  sign-in endpoint, a minimum-version bump or an answer that changes for a request that succeeded
  before is posted on the application issue of every client it concerns, an open application
  included, before it reaches production, and the changelog's history is an Atom feed
  ([versioning](versioning.md#where-changes-are-announced), [onboarding](onboarding.md)). No schema
  changes.
- **Clarified: a tombstone's `key` in the ship and loaner feeds.** In `GET /exchange/v1/me/ships`
  it is the `shipId` of the ship that is gone, in `GET /exchange/v1/me/loaners` the `loanerId` of
  the loaner that ended ([ships](resources/ships.md#reading-the-ships--get-exchangev1meships),
  [loaners](resources/loaners.md#reading-the-loaners--get-exchangev1meloaners)). No schema changes.

## 2026-12-02

- **Fixed: a retired twin no longer makes an item's name `ambiguous`.** For `ITEM`, an item the
  game no longer has, or one the Basetool hid, counts under `scRecord`, `scGuid`, `uexId`, `locKey`
  and `name` only when no current item carries the same value, so a name that one current item and
  such a twin share resolves to the current item ([catalog](resources/catalog.md)). A value only
  such items carry still resolves. No schema changes.
- **Fixed: the service document answers a member's refusal instead of leaving out
  `installationId`.** When the Basetool refuses the installation lookup with a code a client may
  see — above all `403 TERMS_NOT_ACCEPTED` after new terms of use take effect, or
  `PENDING_APPROVAL`, `NO_ROLE` and `ACTING_MEMBER_REFUSED` — `GET /exchange/v1` answers that
  refusal, as every other route does, instead of a `200` without `installationId`
  ([connect](resources/connect.md#service-document--get-exchangev1), [errors](errors.md)).
  `installationId` is now absent only when the lookup failed. No schema changes.

## 2026-12-01

- The OpenAPI reference now lists the bank, job-order and patch-change scopes as valid alternatives
  for both [catalogue lookups](resources/catalog.md), matching the gateway's existing grants.

- **Fixed: a lock conflict or a pending relocation is retried, not replayed.**
  `409 PESSIMISTIC_LOCK` and `409 RELOCATION_PENDING` are no longer cached for their
  `Idempotency-Key`, so the same change set retried under the same key, as the answer asks, runs
  again instead of getting the refusal back for an hour
  ([sync guide](sync-guide.md#idempotency-keys), [errors](errors.md)). No schema changes.

## 2026-11-30

- **New: the error `HANGAR_LOANERS_BUSY`.** A ship or loaner change set that meets a catalogue
  update holding the member's loaners for longer than 1.5 seconds answers `409 HANGAR_LOANERS_BUSY`
  and writes nothing. The answer is never cached for its `Idempotency-Key`: retry the same request
  under the same key after a few seconds ([errors](errors.md#request-errors),
  [ships](resources/ships.md), [loaners](resources/loaners.md)). Additive: a new code.
- **New: loaner change sets.** `POST /exchange/v1/me/loaners/changes` under `exchange.hangar.write`,
  whose label now reads "Change the ships and loaners in the hangar"; existing consents cover it.
  An `update` writes a loaner's `location` as sent, its `fitted` mark and its unit; `hide` and
  `show` set or clear the member's mark. A `loanerId` the member never held is `unmatched`, one no
  longer held `rejected` with `REMOVED_ELSEWHERE`, and the id of an own ship `rejected` with the new
  reason `IS_SHIP`; a `hide` counts for the mass-change guard, and every write is journaled and
  undoable. Ship change sets gain two optional counters, `loanersAdded` and `loanersRemoved`, and
  `detachedFromMissions` also counts the units loaners left because of the batch
  ([loaners](resources/loaners.md#changing-loaners--post-exchangev1meloanerschanges),
  [ships](resources/ships.md), [errors](errors.md)). Additive: a new route, the change-set
  definition `loanerChangeSet` and two optional fields of `change-result`.
- **New: the loaner matrix.** `GET /exchange/v1/loaner-matrix` answers, under
  `exchange.hangar.read`, the loaner matrix the Basetool applies, the same for every member:
  `items`, the pairs the Basetool grants, for showing which loaners a ship type grants, and
  `possibleLoaners`, every pair of the RSI article as CCU Game's Fleetview export reads it, for
  recognising loaner entries in third-party exports before writing ships. Both are grouped by
  granting `shipType` with its `loaners`, sorted by name, without paging, a source per pair or a
  date; read the matrix once per session. The member's held loaners still come only from
  `/me/loaners` ([loaners](resources/loaners.md#the-loaner-matrix--get-exchangev1loaner-matrix),
  [sync guide](sync-guide.md#ships-loaner-entries-in-third-party-exports)). Additive: a new route
  and the schema `loaner-matrix`; the sandbox serves it ([sandbox](sandbox.md)).
- **New: the loaner feed.** `GET /exchange/v1/me/loaners` answers the member's loaners as a
  snapshot and a change feed with tombstones, under `exchange.hangar.read`, whose label now reads
  "Read the ships and loaners in the hangar"; existing consents cover it. Each loaner carries
  `loanerId`, `version`, its `shipType`, the distinct types of the member's ships that grant it
  (`grantedBy`), `location`, `fitted`, `orgUnit` with `orgUnitVersion` and `hidden`, and no name,
  insurance, origin or purchase data. A loaner is in the feed again when its granting types, place,
  unit or hide mark change; one that ends is a tombstone, and one granted again is a new entry
  ([loaners](resources/loaners.md), [sync guide](sync-guide.md#ships-loaners-are-not-ships)).
  Additive: a new route, the schema `loaner` and the page definition `loanerPage`; the sandbox seeds
  a loaner ([sandbox](sandbox.md)).
- **New: loaners stay out of ship change sets.** The Basetool now keeps the loaners a member's ships
  grant. They are never in `GET /exchange/v1/me/ships`, and a `link`, an `upsert` with `shipId` or a
  `remove` naming a loaner's id is `rejected` with the new reason `IS_LOANER`. The mass-change
  guard counts only the member's own ships. A change set that creates, retypes or removes a ship can
  change the member's loaners ([ships](resources/ships.md), [errors](errors.md)). No schema
  changes.

## 2026-11-29

- **Changed: concept ships in ship change sets.** A create, or a change of a ship's type, may name
  every ship type `catalog/resolve` answers with `holdable: true`, a concept ship the Basetool does
  not hide included. One case moves: an `upsert` that would create a ship of, or change a ship to, a
  type with `holdable: false` was `unmatched` `UNMATCHED` and is now `rejected` with the new reason
  `SHIP_TYPE_NOT_HOLDABLE`. A ship of a concept type is always `PLEDGE`: an `upsert` without
  `origin` stores `PLEDGE` for it, and `IN_GAME` or `UNKNOWN` for it is `rejected` with the new
  reason `ORIGIN_SET_BY_TYPE`, which comes before `ORIGIN_LOCKED`. A change to a concept type
  detaches the ship from the units of planned and active missions, counted in
  `detachedFromMissions`. Never send loaners as ships ([ships](resources/ships.md),
  [errors](errors.md)). No schema changes beyond descriptions.
- **New: the status of a ship type.** A ship type that `catalog/resolve` answers, as `ref` and as
  each candidate, carries `holdable` (whether a member may hold a ship of it) and `typeStatus`
  (`FLIGHT_READY`, `IN_CONCEPT`, `IN_PRODUCTION`, `CONCEPT_SHIP` or `NOT_IN_GAME`), for every
  exchange scope ([catalogue](resources/catalog.md)). Every ship of `GET /exchange/v1/me/ships`
  carries its type's `typeStatus` and is in the feed again when that status changes; at this
  release every ship is in the feed once, so a client holding a cursor learns the statuses without a
  new snapshot ([ships](resources/ships.md#a-ship)). A ship of a concept type is an ordinary entry
  and reads `PLEDGE`. Additive: two optional fields of `item-ref` and one of `ship`; the sandbox
  seeds a concept ship type and a ship of it ([sandbox](sandbox.md)).

## 2026-11-24

- **New: job orders.** The job orders of all three kinds that the member relates to, and writes on
  aUEC orders, under the new scopes `exchange.joborders.read` and `exchange.joborders.write`
  ([job orders](resources/job-orders.md)). Every route lies below `/exchange/v1/job-orders`.
  - **Reads.** `GET /exchange/v1/job-orders` answers a snapshot and a change feed with tombstones:
    active orders, closed ones for up to 7 days after closing, and aUEC orders while their
    settlement is open. New schemas `job-order`, `job-order-material`, `job-order-item` and
    `job-order-auec`, and the page definition `jobOrderPage`. The answers are job-order data: at
    most 7 days, outside cloud-synced folders, never in backups or diagnostics.
  - **Create options and create.** `GET …/create-options` lists the units the member may pair, the
    Profit area to preselect, whether writes are on and the member's own `limits`;
    `POST /exchange/v1/job-orders` creates an aUEC order on the member's explicit action, a write
    with a mandatory `Idempotency-Key`, within an open-order cap and a daily create cap. New schemas
    `job-order-create-options` and `job-order-write`.
  - **Writes on an existing order.** `POST …/{id}/cancel` before any money moved,
    `POST …/{id}/target` above what was handed over, and `POST …/{id}/comment` under the comment's
    own version, each a write with a mandatory `Idempotency-Key`.
  - **Error codes.** `503 JOB_ORDER_EXCHANGE_DISABLED` and `JOB_ORDER_WRITES_DISABLED` with
    `Retry-After: 300`, `400 JOB_ORDER_UNITS_NOT_OFFERED`, and `409 JOB_ORDER_OPEN_ORDER_CAP`,
    `JOB_ORDER_DAILY_CREATE_CAP`, `JOB_ORDER_RESPONSIBILITY_INVALID`, `JOB_ORDER_CLOSED`,
    `JOB_ORDER_MONEY_STARTED` and `JOB_ORDER_TARGET_TOO_LOW` ([errors](errors.md)).
  - **Sandbox.** A `sandbox-logistician` account, seeded aUEC orders and both job-order switches
    on, with scenarios for every route and refusal ([sandbox](sandbox.md)).
- **Approved: the job-order scopes for VerseKit.** `exchange.joborders.read` and
  `exchange.joborders.write` join VerseKit's row in the [approved-clients list][approved] from
  Basetool 1.27.0, under both job-order [criteria](onboarding.md#criteria). VerseKit keeps all
  job-order data, its own orders included, in memory only. The family stays switched off until an
  administrator grants the read scope in the registry; the writes switch goes on only after the
  write grant.

## 2026-11-22

- **Changed: a ship type the Basetool does not offer creates no ship.** An `upsert` that would
  create a ship of a ship type the game files do not list, such as a concept ship, or of one the
  Basetool hid or retired, or that would change a ship to such a type, is `unmatched` `UNMATCHED`.
  An `upsert` of a ship that keeps its current type still applies ([ships](resources/ships.md)).
  No schema changes.

## 2026-11-20

- **New: `name` on a transfer's `targetAccount`.** The destination account of a transfer carries its
  display `name` beside `id` and `no`, in the member's own requests and in the staff queue, as the
  request's `account` already did ([bank](resources/bank.md#own-requests)). New in
  `bank-request.schema.json` and `bank-queue.schema.json`: the optional `targetAccount.name`.

## 2026-11-18

- **Fixed: a merged material's id resolves again.** The `bt` of a material the Basetool merged into
  another, such as "Party Favors" into "Fireworks", resolves to the material that stays, in
  `catalog/resolve` and in every op that names a material, as it already did for items and ship
  types. It answered `unmatched` before ([catalogue](resources/catalog.md)). No schema changes.
- **New: per-op reason `MATERIAL_RETIRED`.** A material the game no longer has, or one the Basetool
  hid, such as a commodity no game source knows, is no longer booked in: a stock rise of its lot that
  the batch's falls of it do not cover, and an org-stock `book-in` of it, are `rejected`
  `MATERIAL_RETIRED`. Falls, moves, shares and unshares still apply
  ([stock](resources/stock.md#what-a-change-books), [errors](errors.md)).
  No schema changes.

## 2026-11-14

- **Fixed: a long catalogue name no longer fails a read.** `catalog/locations` and
  `catalog/resolve` cut a location's, item's, material's or ship type's `name` to the 200 characters
  `location` and `item-ref` allow, as the feeds already did. A longer name failed the whole answer
  with `502 BACKEND_RELAY_FAILED` ([catalogue](resources/catalog.md)). No schema changes.
- **Fixed: a cut name finds its place or method again.** A write that names a location, or a
  refinery order's refining method, by the `name` a read cut to 200 characters now reaches the entry
  it came from when no entry bears that name exactly and only one entry's name cuts to it. Several
  such entries answer `LOCATION_UNKNOWN` for a place and `AMBIGUOUS` for a method
  ([formats](formats.md#place--location-ref), [refinery orders](resources/refinery-orders.md)).
  No schema changes.
- **Changed: home locations carry their full name.** In the patch-change read and the
  home-location choice's answer, a home location's `name` and `system` take up to 255 characters,
  the length the catalogue stores, so a long curated name no longer fails the read. A preview's
  `location` and a wipe exception's `entry` stay named as the stock feed names them
  ([patch change](resources/patch-change.md#the-members-home-location)). In
  `patch-change.schema.json`: `maxLength` 255 on `#/$defs/homeLocation` `name` and `system`.
- **New: `cancelledByPatch` on bank requests.** A request that a patch change's currency wipe
  cancelled carries `cancelledByPatch: {id, label}`, the patch change with its current label; every
  other request leaves the field out ([bank](resources/bank.md#own-requests)). New in
  `bank-request.schema.json`: the optional `cancelledByPatch`.
- **New: the relocation after a patch change.** When a patch change asks the members for a new home
  location, the Basetool moves each member's lots and ships from before the patch's live time to the
  chosen home once the member has chosen. A relocated lot arrives as a tombstone for the old key and
  an item for the new key, both from the channel `patch` with the patch change's `id`; a moved ship
  arrives with its new location and a new `version` ([patch changes](sync-guide.md#patch-changes)).
- **New: the error `RELOCATION_PENDING`.** Until the member has chosen, a change set that writes one
  of those lots or ships answers `409 RELOCATION_PENDING` and writes nothing, from the member's own
  client and from another member's client on a pool lot the member holds; reads and new stock still
  work ([errors](errors.md#request-errors)). No schema changes.
- **New: the patch-change resource.** `GET /exchange/v1/me/patch-change` (scope
  `exchange.patch.read`) answers the latest patch change with its `id`, label, kind, live time and
  options: every wipe group with the keys of its catalogue types and whether it was wiped, the
  exceptions, the refinery option, the currency wipe and the home-location prompt. Beside it the
  member's state in the latest home-location phase, the chosen home location and when, the home
  locations on offer and, while the member is pending, what would move from each current location
  ([patch change](resources/patch-change.md)). New: `patch-change.schema.json`.
- **New: the home-location choice.** `POST /exchange/v1/me/patch-change/home-location` (scope
  `exchange.patch.write`, granted only with `exchange.patch.read`) makes the member's choice with the
  web's rules and relocates the member in the same request; it counts one write. The body names the
  location and, in `patchChange`, the phase the member saw; while another phase is open the choice
  answers `409 HOME_LOCATION_PHASE_CHANGED`. A second choice answers
  `409 HOME_LOCATION_ALREADY_CHOSEN`, a choice without an open phase asking the member
  `409 HOME_LOCATION_NOT_ASKED`, a location not on offer `400 HOME_LOCATION_NOT_OFFERED`
  ([choosing](resources/patch-change.md#choosing-the-home-location--post-exchangev1mepatch-changehome-location)).
  New: `#/$defs/homeLocationChoice` and `#/$defs/homeLocationChosen`.
- **New: `results[].patchChange` on `REMOVED_ELSEWHERE`.** A stock op against a lot a patch change
  emptied is refused `REMOVED_ELSEWHERE` whatever its `expectedQuantity`, and a ship `upsert` of a
  ship a patch change wiped likewise; the result item names the patch change `{id, label}`
  ([pushing against what a patch change removed](resources/patch-change.md#pushing-against-what-a-patch-change-removed)).
  New in `change-result.schema.json`: the optional `results[].patchChange`.
- **New: `results[].patchChange` on `VERSION_CONFLICT`.** A stale stock op against a lot a patch
  change moved in part, and a stale ship `upsert` or `remove` of a ship it moved, stay
  `VERSION_CONFLICT`; when the lot's or the ship's last change came from a patch change, the
  result item now names it in the same optional `patchChange`
  ([pushing against what a patch change removed](resources/patch-change.md#pushing-against-what-a-patch-change-removed)).
  No schema change beyond the description.
- **New: org-stock refusals name the patch change.** An org-stock op on an entry a patch change
  wiped was `NOT_PERMITTED` and is now `REMOVED_ELSEWHERE`. A stale op on an entry a patch change
  moved stays `VERSION_CONFLICT`. Both name the patch change in the optional `results[].patchChange`
  when the entry's own last change in its pool was the patch change's. Every other gone entry stays
  `NOT_PERMITTED`
  ([org stock](resources/org-stock.md#the-result)). No schema change beyond the description.
- **Fixed: the sandbox client has the bank scopes.** The sandbox registry grants `sandbox-client`
  `exchange.bank.read`, `exchange.bank.request` and `exchange.bank.queue`, as the sandbox page
  promised, and the seed switches the bank on ([sandbox](sandbox.md#clients)). Nothing changes
  outside the sandbox.
- **Changed: deleted wipe exceptions stay in the patch-change read.** An exception whose item or
  material was removed from the catalogue since is no longer left out: its `entry` keeps its `bt`
  and carries no `name` ([patch change](resources/patch-change.md)). No schema change.

## 2026-11-13

- **New: the ship's `origin`.** Every ship in `GET /exchange/v1/me/ships` carries `origin`:
  `PLEDGE`, `IN_GAME` or `UNKNOWN` ([ships](resources/ships.md#a-ship)). An `upsert` may send it;
  leaving it out keeps the ship's origin, and a new ship without it is `UNKNOWN`. A ship from a
  hangar file import, or with a pledge id, is locked to `PLEDGE`: it always reads `PLEDGE` and
  refuses any other value with the new reason `ORIGIN_LOCKED`. A ship is in the feed again when an
  import locks it. This coarse origin is the one exception to "purchase data is never exchanged";
  pledge ids, dates and prices stay out. Additive: a reader that ignores `origin` keeps working.
- **New: the `patch` change source.** When an admin records a Star Citizen patch change, the
  changes its trigger makes reach the feeds from the new channel `patch`. A tombstone's `removedBy`
  then carries `patchChange: {id, label}`; the `id` names every entry one patch change caused
  ([sync guide](sync-guide.md#tombstones-and-never-re-adding)). New in
  `tombstone.schema.json`: the channel value `patch` and the optional `removedBy.patchChange`.
- **New: `canceledByPatch` on refinery orders.** A running order the patch change ended arrives
  with the status `CANCELED` and `canceledByPatch: {id, label}`
  ([orders a patch ended](resources/refinery-orders.md#orders-a-patch-ended)). New in
  `refinery-order.schema.json`: the optional `canceledByPatch`.

## 2026-11-09

- **New: refinery orders.** A client reads and writes the member's own refinery work orders and
  books a collected yield into stock ([refinery orders](resources/refinery-orders.md)). All of it is
  additive within `v1`.
  - **Scopes.** `exchange.refinery.read` to read, `exchange.refinery.write` to write, and
    `exchange.refinery.store` for store lines and the store choices.
  - **The feed.** `GET /exchange/v1/me/refinery-orders` serves a snapshot of the open and running
    orders and a feed of every change of every own order, completed and cancelled ones included. A
    deleted order and one moved to another member leave a tombstone, which carries the order's
    `clientKey` for the client that created it; a cancel is a status change. New:
    `refinery-order.schema.json`, `#/$defs/refineryOrderPage` and the optional `clientKey` in
    `tombstone.schema.json`.
  - **The change set.** `POST /exchange/v1/me/refinery-orders/changes` applies the ops `create`,
    `update`, `good-add`, `good-update`, `good-remove`, `cancel`, `delete` and `pickup`
    (`#/$defs/refineryOrderChangeSet`). An op names its order by `id` or by the client's own
    `clientKey`, echoes the counters of the sections it touches, and is decided in order; the set
    counts once against the daily write quota, and only a `delete` counts for the mass-change
    guard. A change result gains the optional `orders` and `results[].id` in
    `change-result.schema.json`
    ([change set](resources/refinery-orders.md#changing-orders--post-exchangev1merefinery-orderschanges)).
  - **Pickup and store.** A `pickup` closes an open or running order as collected in the game:
    `COMPLETED` with `pickedUpAt`. With `lines` (`#/$defs/refineryStoreLine`) it books the yield
    into stock as the web's store dialog does, all or nothing, and sets `storedAt`
    ([store lines](resources/refinery-orders.md#store-lines)).
  - **Store choices.** `GET /exchange/v1/me/store-choices/receivers` and
    `GET /exchange/v1/me/store-choices/job-orders?material=` list the members a store line may book
    onto and the job orders it may earmark to, with the schemas
    `store-choice-receivers.schema.json` and `store-choice-job-orders.schema.json`
    ([store choices](resources/store-choices.md)).
  - **Per-op reasons.** `NOT_A_REFINERY`, `MATERIAL_NOT_RAW`, `ORDER_UNKNOWN`, `GOOD_UNKNOWN`,
    `GOODS_REQUIRED`, `ALREADY_EXISTS`, `PRECEDING_OP_REJECTED`, `ORDER_STORED`,
    `ORDER_CANCELED`, `MATERIAL_NOT_AN_OUTPUT`, `RECEIVER_UNKNOWN`, `ORG_UNIT_NOT_ALLOWED` and
    `JOB_ORDER_INVALID`; `NOT_A_MEMBER`, `LOCATION_UNKNOWN`, `UNIT_MISMATCH` and `VERSION_CONFLICT`
    refuse refinery-order ops too ([errors](errors.md)).
  - **Limits and locks.** An order keeps at least one good; `durationMinutes` is at most 525600 (one
    year); a field an op's kind does not use is reported `UNKNOWN_FIELD` and ignored. A set that
    cannot lock an order it names answers `409 PESSIMISTIC_LOCK` and applied nothing; retry it.
- **Changed: the refinery draft points at the direct writes.** The
  [refinery draft](resources/drafts.md#refinery-draft--post-exchangev1medraftsrefinery-orders)
  stays for an order the member reviews in the browser; to write orders directly, send a change set
  to `POST /exchange/v1/me/refinery-orders/changes`. The draft itself is unchanged.
- **New: `openRequestCap` on the own bank requests.** Every page of
  `GET /exchange/v1/bank/requests` carries the most pending requests the member may hold, so a
  client can tell before raising that the next raise would answer `409 BANK_OPEN_REQUEST_CAP`
  ([bank](resources/bank.md#own-requests)). Additive: a reader that ignores it keeps working.
- **Approved: the bank scopes for VerseKit.** `exchange.bank.read`, `exchange.bank.request` and
  `exchange.bank.queue` join VerseKit's row in the [approved-clients list][approved], under the
  bank-scope [criterion](onboarding.md#criteria). VerseKit uses them from 5.3.0 and keeps all bank
  data, its own requests included, in memory only. An administrator grants them in the registry
  with VerseKit 5.3.0; the bank switch stays off until then.
- **New: raising, correcting and cancelling bank requests.** `POST /exchange/v1/bank/requests`,
  `POST …/requests/{id}/correction` and `POST …/requests/{id}/cancel` under the scope
  `exchange.bank.request`, each a write with a mandatory `Idempotency-Key`
  ([bank](resources/bank.md#raising-correcting-and-cancelling-a-request)). A raise answers
  `201 { id, status, version, amount }`. New schema `bank-request-write` and error codes
  `409 BANK_OPEN_REQUEST_CAP`, `BANK_JUSTIFICATION_REQUIRED`, `BANK_SELF_TRANSFER`,
  `BANK_REQUEST_NOT_PENDING` and `BANK_REQUEST_ALREADY_APPROVED` ([errors](errors.md)). The own
  requests and the staff queue now fill `client`.
- **New: the bank-staff queue.** `GET /exchange/v1/bank/queue` under the scope
  `exchange.bank.queue`: the pending requests of the member's staff queue (`open`, with
  `mayConfirm`) and those waiting for the member's approval (`toApprove`), oldest first, with a
  link into the Basetool for each ([bank](resources/bank.md#staff-queue)). New schema
  `bank-queue` and error code `403 NOT_BANK_STAFF` ([errors](errors.md)). The answer is foreign
  bank data: memory only, for at most 7 days.
- **New: the member's own bank requests.** `GET /exchange/v1/bank/requests` under
  `exchange.bank.read`: every booking request the member raised, in the Basetool or through any
  client, as a snapshot and a change feed with tombstones ([bank](resources/bank.md)). New schema
  `bank-request` and the page definition `bankRequestPage`. The answers are the member's own
  data: a client may persist them.
- **New: the bank reads.** `GET /exchange/v1/bank/accounts`, `…/accounts/{id}/bookings` and
  `…/accounts/{id}/balance-series` under the new scope `exchange.bank.read`: the accounts the
  member views with balance, target, 30-day trend, whether they may raise a request and their
  own limit, the redacted bookings newest first, and a daily balance series of at most 365
  days ([bank](resources/bank.md)). New schemas `bank-account`, `bank-booking` and
  `bank-balance-series`, and the page definitions `bankAccountPage` and `bankBookingPage`.
  The answers are foreign bank data: memory only, for at most 7 days.
- **New: scopes `exchange.bank.request` and `exchange.bank.queue`.** They exist in the
  registry and on the consent screen; their routes follow.
- **Changed: `NOT_FOUND` comes from the backend too.** A bank account that does not exist, is
  closed or is hidden from the member answers `404 NOT_FOUND` ([errors](errors.md)).

## 2026-11-08

- **New: error code `BANK_EXCHANGE_DISABLED`.** The bank area of the exchange, every path below
  `/exchange/v1/bank`, can be switched off on its own while the exchange stays on. It then answers
  `503 BANK_EXCHANGE_DISABLED` with `Retry-After: 300`; pause the bank area only and keep syncing
  every other area ([errors](errors.md)). No bank route is published yet, and the switch starts off.

## 2026-11-07

- **New: per-op reason `ITEM_RETIRED`.** An item the game no longer has, or one the Basetool hid,
  cannot be booked in: an org-stock `book-in` of it, and a stock rise of it that the batch's falls
  of the same item do not cover, are `rejected` with this reason. Falls, moves, stolen markings,
  shares and every org-stock op on an existing entry still apply
  ([stock](resources/stock.md#what-a-change-books), [errors](errors.md)). No schema changes: a
  reason has always been any code of the v1 pattern, so a tolerant client already handles it.
- **New: warehouse locations carry `guid`.** A location linked to a starmap object, itself or
  through its city or space station, carries the object's DataForge GUID as `guid` in
  `catalog/locations` and in the `location` of the stock, org-stock and ship feeds. A `location` in
  a change set accepts `guid`, tried before `uex` and `name`; an unknown GUID falls back to them
  ([formats](formats.md#place--location-ref)). `uex` stays and is not deprecated; `name` stays the
  warehouse's own name. `location.schema.json` and `location-ref.schema.json` gain the optional
  `guid`.
- **New: a changed location brings its entries back into the feeds.** When the `name`, `uex` or
  `guid` of a warehouse location changes, the stock, org-stock and ship feeds deliver every lot and
  ship at that location again, each under its unchanged key, so replace the `location` you hold. No
  schema changes.
- **Changed: a `SHIP_TYPE` name several ship types share is `ambiguous`.** It resolved to one of
  them before; it now answers `ambiguous` with at most ten candidates, so let the member pick one or
  send a key field. No schema changes: `ambiguous` with its candidates has always been a possible
  answer in `v1`, so a tolerant client already handles it ([catalogue](resources/catalog.md)).
- **New: more `SHIP_TYPE` keys resolve.** `scGuid` also matches the game-file GUID, the `scRecord`
  of a variant without a ship type of its own resolves to its group's base, and `uexId` falls back
  to the curated class-name alias ([catalogue](resources/catalog.md)).
- **New: blueprints carry `guid`.** A blueprint product is keyed by the DataForge GUID of the
  item it produces. The blueprint feed, `catalog/resolve` and its candidates answer it as
  `ref.guid`, and an item reference accepts `guid`, which wins over every other field
  ([formats](formats.md)). Once the Basetool moves a product onto its GUID, its feed `key`
  becomes the GUID: the feed removes the old key and adds the new one.
- **Deprecated: `bt` on blueprint references.** A blueprint's `bt`, including a name key stored
  earlier, keeps resolving for 90 days from the release that adds `guid`; a later entry here
  announces its removal with the date. Switch to `guid`. `bt` of items, materials and ship
  types is unchanged.
- **Changed: an `Idempotency-Key` is replayed for 1 hour instead of 24.** A retry under the same
  key later than that runs as a new write; retry within the hour, or re-read and send what is still
  missing ([sync guide](sync-guide.md#idempotency-keys)). A member's periodic sync no longer fills
  its byte budget.
- **Changed: `EXCHANGE_BUDGET_EXHAUSTED` waits as long as it must.** Its `Retry-After` is no longer
  capped at 3600; it is never shorter than the time until the write fits the budget as it stands
  ([errors](errors.md)).
- **Fixed: an item is no longer refused `AMBIGUOUS` because a material's name resembles it.** A
  stock or org-stock op's `material` resolves as an exact material, else as an exact item, and only
  then as `AMBIGUOUS` or `UNMATCHED`, whether the item is sent by `name` alone or with `bt` or
  `scRecord` ([stock](resources/stock.md#how-material-resolves)).

## 2026-11-05

- **New: `Date` is readable cross-origin.** The gateway exposes `Date` to approved extensions on
  `/exchange/**`, so an extension can measure its clock offset for the DPoP `iat`
  ([authentication](authentication.md)).
- **New: a loopback host permission for a local companion app.** An extension may also name
  `http://127.0.0.1/*`, `http://localhost/*` and `http://[::1]/*` to send what it read to an
  application on the member's computer; no token, key or Basetool data goes there
  ([client security](client-security.md#browser-extensions)).

## 2026-10-25

- **Changed: the issuer moved to `https://profit-base.online/auth/realms/basetool`.** The identity
  realm was renamed; the discovery document, the device authorization, token and revocation
  endpoints moved with it, and the old realm answers `404`. Pin the new issuer, take the endpoints
  from its discovery document and use the new token endpoint as the DPoP `htu`
  ([authentication](authentication.md)). Tokens of the old realm are refused, so a refresh ends in
  `invalid_grant` and every installation signs in once more. The sandbox issuer is
  `http://host.docker.internal:18080/auth/realms/basetool` from the 1.20.0 sandbox images on
  ([sandbox](sandbox.md)). Client ids, scopes, the token audience and every route are unchanged.

## 2026-10-20

- **New: an extension's origin is bound to its client.** A request whose `Origin` is another
  client's extension id, a Firefox extension for a client without a Firefox build, or a web page is
  refused with `403 ORIGIN_NOT_ALLOWED` ([errors](errors.md)). Requests without `Origin` are
  unchanged.
- **New: browser-extension clients sign in again after 14 idle days.** Their offline session ends
  after 14 days without a refresh instead of 30 ([client security](client-security.md#browser-extensions)).
- **New: a manifest change is reviewed again.** A release that changes the manifest's host
  permissions, optional host permissions, content-script matches or `permissions` is reviewed
  before it ships to members ([onboarding](onboarding.md)).
- **New: browser extensions as clients.** Extensions for Chrome, Edge and Firefox on Manifest V3 can
  be approved under the [browser-extension requirements](client-security.md#browser-extensions):
  a non-extractable WebCrypto DPoP key, the refresh token in `storage.local`, host permissions only
  for the pages read and the exchange host. The gateway answers cross-origin requests on
  `/exchange/**` from an approved extension's fixed origin — from a manifest `key` or a store; no
  listing or signing is required — and from Firefox extensions, without
  credentials, and exposes `DPoP-Nonce`, `WWW-Authenticate`, `RateLimit`, `RateLimit-Policy`,
  `Retry-After`, `Idempotency-Replayed` and `X-Correlation-Id`.
- **New: `Exchange-Client-Agent`.** A client that cannot set its `User-Agent` sends the same value
  in this header; the minimum-version check reads it first
  ([versioning](versioning.md#minimum-client-version)).
- **Clarified: no pledge ids in `externalId`.** An `externalId` never carries a purchase identifier
  such as an RSI pledge id; derive it, for example as a hash ([ships](resources/ships.md#links)).

## 2026-10-18

- **New: the member's Logistician units on the org stock.** Every unit in `units` of an org-stock
  page carries `logistician`: whether the member is a Logistician of exactly that unit
  ([org stock](resources/org-stock.md#the-answer)). Use it to decide where to offer writes, the
  roster and the targets, instead of probing `/org-stock/members` per unit. No new scope;
  `org-unit.schema.json` gains the optional `logistician`.
- **New: ship component data.** A game item that is a ship component carries the optional
  `component`: `componentType`, `size`, `grade` and `itemClass` as stable codes. It sits beside
  `material` on the lots of `/me/stock` and `/org-stock`, and beside `item` on the item lines of
  `/me/org-demand` and its orders ([stock](resources/stock.md#component)). No new scope. New
  `component.schema.json`; `stock-lot`, `org-stock-lot` and `org-demand` gain `component`.
- **Fixed: a share takes all of `split.personal`.** A `share` also takes the member's shared stock
  outside any unit, after the personal stock, so a share up to `split.personal` no longer fails
  with `INSUFFICIENT_STOCK` ([stock](resources/stock.md#sharing-into-a-units-pool)).
- **Clarified: an identical resend of a held batch keeps its link.** While a batch held for the
  member's confirmation still waits, resending it byte for byte from the same installation answers
  the same `409 MASS_CHANGE_CONFIRMATION_REQUIRED` with the same `confirmationUrl`, instead of
  holding it again under a new link that replaced the one the member was shown
  ([sync guide](sync-guide.md#the-mass-change-guard)). Do not resend held batches all the same.

## 2026-10-17

- **New: taking stock back from a unit's pool.** `POST /exchange/v1/me/stock/changes` gains the op
  `unshare`, the reverse of `share`: it moves part of the member's own stock in the pool of
  `orgUnit` back to personal, also from a unit the member has left
  ([stock](resources/stock.md#taking-stock-back-from-a-units-pool)).
  `change-set.schema.json#/$defs/stockOp` gains the `unshare` variant.
- **New: sharing stock into a unit's pool.** `POST /exchange/v1/me/stock/changes` gains the op
  `share`, which moves part of a lot's personal stock into the pool of a unit the member directly
  belongs to, named in `orgUnit` ([stock](resources/stock.md#sharing-into-a-units-pool)). New
  per-op reasons `NOT_A_MEMBER` and `QUANTITY_ABOVE_EXPECTED`.
  `change-set.schema.json#/$defs/stockOp` gains the `share` variant.
- **New: a stock lot's split.** Every `/me/stock` lot carries the optional `split`: the member's
  personal amount and their own amount in each unit's pool, a pool of a unit they have left
  included. A rebooking between personal and shared, or to another pool, now brings the lot into
  the feed with the same `key` and `quantity` ([stock](resources/stock.md#split)).
  `stock-lot.schema.json` gains `split`.

## 2026-10-16

- **New: order details in the org demand.** Under the new scope `exchange.demand.details`, in
  addition to `exchange.demand.read`, a Logistician of a unit gets `orders`: the unit's open and
  in-progress orders with number, type, status, priority, responsible and requesting unit, requester
  handle, comment and open lines, never an assignee
  ([org demand](resources/org-demand.md#order-details)). `org-demand.schema.json` gains the optional
  `orders`.
- **New: the mass-change guard and the undo for org-stock writes.** A change set that takes too
  much out of one pool answers `409 MASS_CHANGE_CONFIRMATION_REQUIRED` and waits for the member's
  confirmation; the member's and the administrator's undo now set back org-stock writes too
  ([org stock](resources/org-stock.md#the-mass-change-guard)).
- **New: org-stock earmarks and targets.** `POST /exchange/v1/org-stock/changes` gains the ops
  `allocation-add`, `allocation-change` and `allocation-remove`, each naming one `jobOrder` or
  `mission` of an entry; `GET /exchange/v1/org-stock/targets?unit=&material=` lists the job orders
  and missions an entry of the unit's pool may be earmarked to
  ([org stock](resources/org-stock.md#the-targets)). New: `org-stock-targets.schema.json`.
- **New: org-stock sale, moves, note and stolen.** `POST /exchange/v1/org-stock/changes` gains the
  ops `sell` (with `terminal` and `proceeds`, mission shares booked as in the Basetool),
  `move-location`, `move-holder` (to a member of a unit the member is a Logistician of, with
  `toUnit`), `move-pool` (into another pool of the entry's holder), `note` and `stolen` (the whole
  entry or a part)
  ([org stock](resources/org-stock.md#writing)); new per-op reason `STOCK_OFFERED`.
- **New: org-stock writes.** Under the new scope `exchange.orgstock.write`, a Logistician of a unit
  books stock into the unit's pool for a member of the unit (`book-in`) and books an entry out
  (`book-out`) through `POST /exchange/v1/org-stock/changes`; `GET /exchange/v1/org-stock/members`
  lists the unit's roster to name the holder from. Each op counts against the daily write quota, a
  dry run once
  ([org stock](resources/org-stock.md#writing)). New: `change-set.schema.json#/$defs/orgStockChangeSet`
  and `org-stock-members.schema.json`; new per-op reasons `NOT_PERMITTED`, `HOLDER_UNKNOWN`,
  `INSUFFICIENT_STOCK`, `OVER_ALLOCATION` and `EARMARK_TARGET_INVALID`.
- **New: org-stock entries.** Under the new scope `exchange.orgstock.details`, in addition to
  `exchange.orgstock.read`, every lot of a pool in which the member is a Logistician of the unit
  carries `entries`: holder name and a per-client `ref`, amount, note and the job-order and mission
  earmarks of each single entry. A holder who withholds their name is `{withheld: true}` without
  name, `ref` or note. Name, withholding and mission-name changes reach the feed
  ([org stock](resources/org-stock.md#entries)). `org-stock-lot.schema.json` gains the optional
  `entries`.
- **New: the org-stock feed.** The feed cursor on the last page of `GET /exchange/v1/org-stock`
  now resumes a change feed instead of answering `410 CURSOR_EXPIRED`: each changed lot once, its
  current state or a tombstone, with the units the member reads on every page. A member who joins a
  unit receives its pool through the feed ([org stock](resources/org-stock.md#following-changes)).
  No schema changes.

## 2026-10-15

- **New: the org stock.** `GET /exchange/v1/org-stock` under the new scope `exchange.orgstock.read`
  serves the shared warehouse stock of the units the member directly belongs to, one pool per unit:
  lots summed over every holder, with the amounts earmarked to job orders and missions, and on every
  page the units the member reads ([org stock](resources/org-stock.md)). A snapshot only for now:
  reading with the feed cursor of its last page is `410 CURSOR_EXPIRED`. New schema
  `org-stock-lot.schema.json` and the
  `orgStockPage` definition in `page.schema.json`.
- **New: an upsert sets a ship's org unit.** An `upsert` in `POST /exchange/v1/me/ships/changes`
  may carry `orgUnit`, one of the member's units or `null` for none, and with `shipId` the ship's
  `orgUnitVersion`. Without `orgUnit` nothing changes: a create still gets the member's only unit,
  an update keeps the ship's. New reasons `ORG_UNIT_NOT_ALLOWED` and `ORG_UNIT_VERSION_CONFLICT`
  reject only their own op
  ([ships](resources/ships.md#changing-ships--post-exchangev1meshipschanges)).
  `change-set.schema.json` gains both fields, optional.
- **New: a ship's org unit.** A ship in `GET /exchange/v1/me/ships` carries `orgUnit`, its unit's
  `{id, name, shorthand, kind}` (absent when it has none), and `orgUnitVersion`, the unit's own
  counter. A change of the unit, or a rename of it, brings the ship back into the feed
  ([ships](resources/ships.md)). `ship.schema.json` gains both fields, optional.
- **New: the member's org units.** `GET /exchange/v1/me/org-units` under the new scope
  `exchange.orgunits.read` lists the units the member directly belongs to, with id, name,
  shorthand and kind, so a client can offer them as a choice ([org units](resources/org-units.md)).
  New schemas `org-unit.schema.json` and `org-unit-list.schema.json`; the service document lists
  the scope once the registry grants it. Nothing else changes.

## 2026-10-03

- **Corrected: a refinery draft carries at least one order.** `refinery-draft.schema.json` now
  requires one to five `orders`, as the [drafts](resources/drafts.md) page always said; the
  fixture with an empty list moves to `refinery-draft/invalid/no-orders.json`. An empty list never
  succeeded: it was answered `400 SCHEMA_INVALID` before and still is, so this is a correction, not
  a breaking change ([versioning](versioning.md)). The gateway now refuses it itself, with
  `errors[]` naming `/orders` and the detail of its other schema refusals, instead of relaying it
  to the Basetool.
- **Corrected: every refinery-draft order carries at least one good and one source image.**
  `refinery-draft.schema.json` now requires one to 100 `goods` and one to 50 `sourceImages` per
  order; the fixtures `refinery-draft/invalid/no-goods.json` and `invalid/no-source-images.json`
  show the refused shapes. An order with either list empty never succeeded, so this too is a
  correction, not a breaking change. The gateway refuses it itself, with `errors[]` naming the
  list.

## 2026-09-28

- **`LEGACY_ENDPOINT_GONE` is retired.** It answered the SC Extractor's old `/v1/*` routes, which
  were never part of the exchange and are now removed; the code stays in the registry so it is never
  reused ([errors](errors.md)). Nothing under `/exchange/v1` changes.
- **`EXCHANGE_BUDGET_EXHAUSTED` tells when to retry and costs no write.** Its `Retry-After` is now
  the seconds until enough of the full budget expires, at most 3600, instead of a fixed 60 that a
  full budget never kept; and the refused write no longer counts against the daily write quota, so
  a client that honours `Retry-After` keeps its writes ([errors](errors.md),
  [sync guide](sync-guide.md#rate-limits-quota-and-back-off)).
- **New code `RELAY_BUSY`, and large change sets are relayed at most four at a time.** A change set
  of more than 100 ops that arrives while the gateway already relays four such sets, over all
  clients, is answered `503 RELAY_BUSY` with `Retry-After: 10` and not relayed; retry it under the
  same key; the refused set costs no write of the daily quota. Sets of at most 100 ops are
  unaffected. The gateway also waits up to 30 s for the Basetool instead of 15 s, so a slow large
  set is answered rather than failed with
  `502 BACKEND_RELAY_FAILED` after it was written ([errors](errors.md),
  [sync guide](sync-guide.md#batches)).
- **A connection without `offline_access` ends after 90 days too.** Its online session now ends
  after 30 days without use and after 90 days at the latest, as an offline session always did,
  instead of after the browser session's 180 days. A client that requests `offline_access`, as it
  must, is unaffected; one that omits it signs in again at the latest after 90 days
  ([authentication](authentication.md)).
- **Clarified: one code per situation, whichever side refuses.** The Basetool behind the gateway
  checks the switch, the registry, the revocations and the capabilities of every request again.
  Right after a change, while the gateway's registry cache still admits a request, that second
  check used to refuse it as `403 NOT_PERMITTED`, or `502 BACKEND_RELAY_FAILED` when it could not
  read the revocations. It now answers with the code, status, `Retry-After` and `detail` the gateway
  gives the same situation: `CLIENT_SUSPENDED`, `CLIENT_NOT_ALLOWED`, `EXCHANGE_DISABLED`,
  `INSTALLATION_REVOKED`, `CLIENT_REVOKED`, `SCOPE_MISSING`, `REGISTRY_UNAVAILABLE`; the service
  document answers such a refusal as well ([errors](errors.md)). No code is new, and the contract
  always documented these codes for these situations.
- **The org demand is withheld with `reason: NOT_PERMITTED`.** A member who may not see their
  organisation's job orders in the Basetool — no unit of theirs takes part in the profit sharing —
  now gets `200` with two empty lists and `"reason": "NOT_PERMITTED"` instead of their units' demand;
  a member whose unit leaves the profit sharing stops seeing it at once
  ([org demand](resources/org-demand.md#whose-demand)). `org-demand.schema.json` gains the optional
  `reason`, absent whenever the demand is shown. A client that does not read it shows an empty
  demand, as it already did for a member of no unit; the sandbox shows both answers.
- **Every refusal carries a registered code.** A body that is not a JSON document is
  `400 SCHEMA_INVALID` with one error at the pointer `""` instead of `400 BAD_REQUEST`, and it is no
  longer cached for its `Idempotency-Key`, so the corrected request under the same key runs. A body
  sent without `Content-Type: application/json` gets the new code `415 UNSUPPORTED_MEDIA_TYPE`
  instead of a `415` without `code`. A method other than `GET`, `POST`, `HEAD` or `OPTIONS` on an
  exchange path is `404 NOT_FOUND` like any unknown route instead of a bare `405`, and a query
  parameter without a name is `400 SCHEMA_INVALID` at `/` instead of a bare `400`. The registry
  now also lists `500 INTERNAL_ERROR`, the generic fallback ([errors](errors.md)). New codes are
  additive; a client handles them by their status.
- **Documented: the per-IP limit.** 120 requests a minute per source IP address, over all members
  and clients, are checked before the token is read; every client behind one address shares them.
  Its `429 RATE_LIMITED` carries no `RateLimit` headers and no `DPoP-Nonce`
  ([sync guide](sync-guide.md#rate-limits-quota-and-back-off)). The limit existed before.
- **Corrected: which answers carry `DPoP-Nonce`, and when the nonce challenge comes.** The answers
  given before the token is read — the per-IP `429`, `413 PAYLOAD_TOO_LARGE`, the identity
  provider's `503`, a refused method, path or query — carry no nonce; keep the last one. The
  challenge comes before the proof's claim checks, but a proof that cannot be parsed or verified is
  refused `invalid_dpop_proof` without a challenge
  ([authentication](authentication.md#the-server-nonce)). The behaviour is unchanged.
- **Corrected: smaller statements.** `NOT_FOUND` also means an unknown route or method, checked
  right after the token's audience; `IDEMPOTENCY_KEY_REUSED` means another route or another body
  under the key, and `IDEMPOTENCY_KEY_MISSING` also a malformed key; `RATE_LIMITED` also covers the
  hourly account check and the per-IP limit; `LOC_KEY_UNRESOLVED` is added whenever the key fields,
  the `locKey` included, resolve to no single entry; the schema check runs before the relay, after
  the gates; the installation label must not start with a space; only the gates' refusals are
  counted as metric reasons.
- **A full proof store answers `503 SERVICE_UNAVAILABLE`.** When all members together hold the
  gateway's 100 000 live DPoP proofs, a proof is no longer refused like a replayed one
  (`401 DPOP_INVALID`) but with `503 SERVICE_UNAVAILABLE` and `Retry-After`, the seconds until the
  earliest live proof no longer counts ([errors](errors.md),
  [authentication](authentication.md#live-proofs-per-member)). A client already handles the code
  by its status: wait `Retry-After`, then retry.
- **New approval criteria: back-off and sync cadence numbers.** "A few seconds" and "every few
  minutes" are replaced by binding numbers: retries back off from 5 seconds, doubling up to at most
  5 minutes, with random jitter and never less than `Retry-After`; a client syncs on start and after
  a local change, and a timed sync runs at most every 5 minutes
  ([sync guide](sync-guide.md#back-off-and-sync-cadence), [client security](client-security.md)).
- **A `formatVersion` major other than 1 is refused.** A blueprint draft whose `formatVersion` is not
  a `1.x` gets `400 SCHEMA_INVALID` with `errors[]` at `/formatVersion` ("unsupported major
  version"), and the web import refuses such a file; every `1.x` is still read
  ([formats](formats.md#offline-file--envelope), [drafts](resources/drafts.md#errors)). The schema
  is unchanged; its description states the rule. Until now the field was not read, and `2.0` was
  read as `1.0`.

## 2026-09-27

- **New code `429 DPOP_PROOF_LIMIT`.** A proof whose member already holds 600 live proofs is no
  longer refused like a replayed one (`401 DPOP_INVALID`) but with `429 DPOP_PROOF_LIMIT` and
  `Retry-After`, the seconds until the member's earliest live proof no longer counts
  ([errors](errors.md), [authentication](authentication.md#live-proofs-per-member)). A new code is
  additive in `v1`; a client that does not know it handles it by its status, `429`.
- **More approval criteria.** An application is now also checked for: a Linux fallback key
  file in a `0700` directory; baseline, ship links and cursors kept per installation and random
  idempotency keys; showing `detachedFromMissions`, `offersReduced` and `offersRemoved` to the
  member; and every ship `upsert` sending the current `name` and `location`
  ([client security](client-security.md)). A sandbox run before applying is recommended, not
  required.
- **Corrected: `Retry-After` per code.** The pages said every Redis failure answers
  `Retry-After: 60`. The gateway sends 30 with `EXCHANGE_DISABLED`, `REGISTRY_UNAVAILABLE` and a
  `SERVICE_UNAVAILABLE` whose daily write quota cannot be counted; 60 with
  `EXCHANGE_BUDGET_EXHAUSTED` and a `SERVICE_UNAVAILABLE` for a store it cannot reach; 5 when the
  identity provider cannot be reached ([errors](errors.md)). The behaviour is unchanged.
- **Clarified: the change result's `cursor` is reserved.** `change-result.schema.json` declares an
  optional `cursor`, which the server has never sent. It stays in the schema, since `v1` never
  removes a field, and is marked reserved; read the feed after a push for the new position.
- **Corrected: `UNAUTHENTICATED` is answered by a refresh.** The error registry said to start a
  device login again; as the authentication page says, refresh once, and start a device login only
  after the refresh answers `invalid_grant` and the member asks.
- **Corrected: the `docsUrl` example.** The service document's example and its fixture showed
  `https://krt-profit.github.io/basetool/exchange/`, which does not exist. The gateway sends the
  site root, `https://krt-profit.github.io/basetool/`.
- **Documented: the cap on live DPoP proofs.** A member holds at most 600 live proofs over all
  clients ([authentication](authentication.md#live-proofs-per-member)). The cap existed before;
  only the page is new.
- **Documented: the problem fields.** The [error registry](errors.md#the-problem-document) lists
  which fields a problem carries and when, and the `X-Correlation-Id` header. `retryAfterSeconds` is
  reserved and not sent. `problem.schema.json` allows a `correlationId` of up to 128 characters
  instead of 64, because the gateway echoes a client's own id of that length.
- **Clarified: `confirmationUrl` is a secret.** Like a draft's `frontendUrl`, it carries a one-time
  handoff id; never log or share it ([sync guide](sync-guide.md#the-mass-change-guard)). The
  fixture now has the real shape, `/connected-apps/confirm?handoff=…`.
- **Corrected: draft slots.** The drafts page said a member's ten live drafts are shared with the SC
  Extractor's uploads. Each client holds ten per member in slots of its own, and staging an eleventh
  drops only that client's oldest. A draft item's `provenance` is not read; the review records
  `import`.
- **Documented: offline files.** The web import takes a file of at most 8 MiB, checks only
  `format` and the items, and does not read `formatVersion` ([formats](formats.md#offline-file--envelope)).
- **Clarified: SCU decimals.** `quantity.schema.json` read like a limit of three decimals, which
  nothing checks. An SCU amount may carry any number; the server rounds it half-up to three before
  storing or comparing it ([formats](formats.md#quantity--quantity)).
- **Clarified: sandbox `htu`.** The sandbox gateway compares `htu` with the called URL, port
  included, so `localhost` and `127.0.0.1` both work when the proof names the address the request
  went to ([sandbox](sandbox.md#addresses)).
- **Clarified: which answers are replayed.** `409 IDEMPOTENCY_IN_PROGRESS`, `422
  IDEMPOTENCY_KEY_REUSED`, `400 IDEMPOTENCY_KEY_MISSING` and `413` are never cached, and an answer
  the server could not store is not replayed ([sync guide](sync-guide.md#idempotency-keys)).
- **Clarified: the label's hyphen and the tombstone channels.** The installation label allows only
  the ASCII hyphen-minus; `VerseKit – Windows` with an en dash is refused
  ([connect](resources/connect.md#label-the-installation--post-exchangev1meinstallation)). A
  tombstone's `removedBy.channel` is `web`, `app`, `client` or `system`
  ([sync guide](sync-guide.md#tombstones-and-never-re-adding)).
- **Clarified: after `CLIENT_SUSPENDED`.** A client cannot learn when a suspension ends, so it tries
  again at its next start or when the member asks, never on a timer.
- **One held mass change per client.** A newer held batch replaces only your client's older one for
  that member; another client's held batch no longer displaces yours.
- **Show the bare `verification_uri`.** A client shows the `user_code` and `verification_uri` and
  lets the member type the code; it no longer opens `verification_uri_complete`, which skips the
  page that warns about device-code phishing. The device response is unchanged.
- **`CLIENT_REVOKED` counts from the sign-in.** After the member disconnects a client, a token
  without `offline_access` is refused while its `auth_time` lies before the disconnect, also when it
  was refreshed afterwards; a client that requests `offline_access`, as it must, is unaffected.
- **Store outages.** A store the exchange cannot reach answers `503 SERVICE_UNAVAILABLE` with
  `Retry-After: 60` on every exchange route. A lost Redis connection while staging a draft
  answered with the extractor upload's `Retry-After: 5`, and a store failure outside the staging
  could answer `500`.
- **Oversize drafts.** A draft or a held-back change set whose staged form exceeds the cap answered
  `400 BAD_REQUEST`, a code outside the registry, and the answer was replayed for its key. It now
  answers `413 PAYLOAD_TOO_LARGE` (draft) or `413 BATCH_TOO_LARGE` (change set), which is not
  cached.
- **Overlong unknown field names.** A request whose undeclared field has a JSON Pointer longer than
  200 characters is refused with `400 SCHEMA_INVALID` (`errors[]` names its parent) instead of being
  written and answered `502 BACKEND_RELAY_FAILED`.
- **Fixed `detail` texts.** A refusal the Basetool raises behind the gateway arrives with its code
  and a fixed English `detail` per code, no longer with the Basetool's own, possibly localised text
  ([errors](errors.md)).
- **OpenAPI document matches the gateway.** The `Idempotency-Key` takes 8 to 128 characters of
  `[A-Za-z0-9._~-]`; `POST /exchange/v1/me/installation` needs none; `catalog/resolve` and
  `catalog/locations` accept any exchange scope, `exchange.connect` included.
- **`VERSION_CONFLICT` at request level.** A write that meets a concurrent change the row locks did
  not already turn into a per-op `VERSION_CONFLICT` now answers `409 VERSION_CONFLICT` instead of
  `502 BACKEND_RELAY_FAILED`.
- **Drafts.** `POST /exchange/v1/me/drafts/blueprints` and `…/drafts/refinery-orders` stage a
  `basetool.blueprints` envelope or a refinery extract for the member's review and answer the
  `draft-result`. A draft too large to hand off is `413 PAYLOAD_TOO_LARGE`; a draft the Basetool
  refuses as malformed is `400 SCHEMA_INVALID` without `errors[]`.
- **Offline blueprint files.** The web's blueprint import reads the `basetool.blueprints` envelope.
- **Provenance.** A blueprint `add` records its `provenance.source`, and the blueprint feed answers
  it for every blueprint whose source was recorded.
- **Stock.** A change set that lowers a lot and raises its stolen or not-stolen twin marks the stock
  instead of booking it out and in; a lowered lot counts as moved for the mass-change guard only when
  the batch's rises of the same material cover all of it.

## 2026-09-26

- **v1 published.** The schemas, the OpenAPI document, the error registry and the conformance
  fixtures.
- **`installationId`** in the installation response and the service document — the value a
  tombstone's `removedBy.installationId` carries.

[approved]: https://github.com/krt-profit/basetool/blob/main/docs/legal/approved-clients.md
