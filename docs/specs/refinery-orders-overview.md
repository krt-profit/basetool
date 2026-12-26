> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-18.
> **Owner area:** REFINERY · **Related ADRs:** [ADR-0351](../adr/0351-refinery-orders-are-an-exchange-resource-with-direct-writes.md)
> (REQ-REFINERY-022, -027…029)

# Refinery-order overview list

## Context & goal

The refinery-order overview (`GET /refinery-orders`) shows one row per refinery order — id, owner,
end time, location, mission, materials — for the whole organisation (read-only for normal members),
with run segments, a search and a "Meine Aufträge" (own-orders) toggle. It used to fetch the entire order
set in a single unbounded `size=1000` response and render every row at once. As the order history
grows this is wasteful and unbounded; this spec pins the page down to a server-side page using the
shared pagination component, exactly like the blueprint availability overview (REQ-INV-013) and the
unit hangar overview (REQ-HANGAR-001).

## Requirements

### REQ-REFINERY-019 — Refinery-order list is paginated server-side

The refinery-order overview MUST fetch exactly one **server-side page** of orders for whatever it
lists (from `/api/v1/refinery-orders/all` or, when the own-orders toggle is on,
`/api/v1/refinery-orders/my-orders`). It MUST NOT pull a large or unbounded page (the former
`size=1000`) to filter, search, sort or page in memory — not for a segment, not for the search and
not for a counter. It renders the shared pagination component — the `.pagination` page-nav plus the
square `.page-btn` size picker from `kernel/fragments/pagination.html` — and adopts the shared page-size
contract (REQ-INV-013 / REQ-API-005): **page sizes {10, 50, 100} with a default of 50**; a
client-supplied `size` outside that set snaps back to the default before the backend call, and a
negative `page` clamps to 0.

**Segments.** The list is split by the `view` parameter into four segments, each one backend
request, so no segment is filtered in memory:

| `view` | Backend request | Sort |
| --- | --- | --- |
| `RUNNING` (default) | `status=OPEN,IN_PROGRESS` | `endsAt,asc` |
| `READY` | `status=OPEN,IN_PROGRESS&ready=true` | `endsAt,asc` |
| `COMPLETED` | `status=COMPLETED` | `startedAt,desc` |
| `ALL` | every status | `startedAt,desc` |

A legacy `status` filter without a `view` maps onto a segment: none or `OPEN`+`IN_PROGRESS` →
`RUNNING`, `COMPLETED` alone → `COMPLETED`, every status → `ALL`. Any other subset (e.g.
`CANCELED`) stays an **exact** filter, sorted `startedAt,desc`, and the `ALL` segment is shown as
selected. An order's end is `startedAt + durationMinutes`; an open order whose end has passed or is
unknown counts as ready, as `RefineryProgress` draws it.

**Search.** The toolbar search is sent to the backend as `q` and narrows the requested segment; the
backend matches it case-insensitively as a substring of the owner's display name or username, the
location name, the refining-method name, or an input or output material name of any of the order's
goods. Its LIKE wildcards are matched literally.

**Counters.** One authenticated `GET /api/v1/refinery-orders/counts?onlyMine=...` returns
`running`, `ready`, `completed` and `all` from one aggregate database query. The owner and
org-unit scope are identical to the selected list endpoint. Counters follow the place
(REQ-REFINERY-031) and ignore the search and exact-status filter; running includes `OPEN` and `IN_PROGRESS`, ready is that same set with an
unknown or elapsed end, completed counts `COMPLETED`, and all includes every status. A failed
aggregate leaves the counters unavailable instead of inventing zero totals.

**Backend list API.** `GET /api/v1/refinery-orders/all` (the caller's org-unit scope, unchanged)
and `GET /api/v1/refinery-orders/my-orders` (the caller's own orders) take, besides `page`, `size`
and the repeatable `status`:

- `q` — optional search as above. An order with several matching goods is one row and counts once
  in `totalElements`. The search never widens the endpoint's scope.
- `ready` — optional boolean; `true` keeps only orders whose end is unknown or at or before the
  server's current time. It combines with `status` as AND.
- `sort` — `field,asc|desc` over `startedAt`, `endsAt`, `durationMinutes`, `expenses` and `id`
  (`id` is appended as tiebreaker); without `sort` the backend orders by `startedAt` ascending.
  `endsAt` is computed by the database (`RefineryOrder.endsAt`, a read-only formula); orders with
  an unknown end sort last ascending.

Page and size links MUST preserve the active filter — the `view` (or the legacy exact `status`
params), the `onlyMine` toggle, the search `q` and the place `locationId` — and the pagination controls live **inside** the
`refineryOrdersResults` AJAX-swap fragment so an in-place filter change re-renders them.

**Acceptance**

- [ ] A result spanning more than one page renders the page-nav and the 10/50/100 size picker; a
  short result (≤ the smallest size, single page) renders neither.
- [ ] Every page-nav and size-picker link carries the active `view` (or exact `status`), `onlyMine`
  and `q` params; changing the size jumps back to page 0.
- [ ] Every segment, with or without a search, is exactly one backend page of the requested size;
  no request asks for `size=1000`.
- [ ] `RUNNING` and `READY` are ordered by end ascending, `COMPLETED` and `ALL` by start
  descending; `READY` sends `ready=true`.
- [ ] The search reaches the backend as `q`; the backend finds an order by each searched field,
  returns it once however many of its goods match, and keeps the caller's scope.
- [ ] `ready=true` keeps an order whose end is exactly now and drops one whose end is later.
- [ ] A `?size=` outside {10,50,100} falls back to 50; a negative `?page=` clamps to 0.
- [ ] Every list row carries `canEdit`, the verdict of `RefineryAccessPolicy.canEditRefineryOrder` for
  the caller, the same rule that gates the order's update, cancel and store (`PUT` and `DELETE` on
  `/api/v1/refinery-orders/{id}`, `POST /api/v1/refinery-orders/{id}/store`): the owner, a
  Logistician whose grant covers the order's unit in the active context (cascade included), or an
  admin whose scope covers that unit; an order without a unit is its owner's and an unpinned
  admin's. A plain member of the order's unit, or a Logistician of another unit, lists it with
  `canEdit = false` and is refused on every write. The list shows the store action only on an open
  row with `canEdit`; a row without it shows none.
- [x] Every row shows its owning unit — the unit's shorthand badge, or a muted dash for an order
  without a unit — so the own orders, which no active-unit pin narrows, say where each belongs
  (REQ-ORG-032, `RefineryOrdersListPatternRenderTest#marksEveryRowWithItsUnit`).

**Enforced by:** `RefineryOrderPaginationMvcTest`, `RefineryOrdersListPatternRenderTest`,
`RefineryOrderListViewResolutionTest`, `RefineryOrderDurationTest` (`testViewOrders_*`),
`RefineryOrderRepositoryListFilterTest`, `RefineryOrderControllerTest` (`ListFilterTests`),
`RefineryOrderQueryServiceTest`, `RefineryOrderMapperTest`, `RefineryProgressTest`,
`GrantCascadeAggregateAccessIntegrationTest`, `RefineryModuleContractTest`,
`RefineryAccessPolicyDifferentialTest`, `LogisticianPerUnitSurfacesTest` · **Code:**
`RefineryOrderPageController.viewOrders` /
`RefineryListRow`, `RefineryOrderMapper.toListDto`, `RefineryAccessPolicy.canEditRefineryOrder`,
`segmentQuery` / `orderPageUri` / `buildPaginationBaseUrl`, `templates/refinery/refinery-orders-index.html`,
`templates/kernel/fragments/pagination.html`, `RefineryOrderController` (`/all`, `/my-orders`),
`RefineryOrderQueryService.getAllRefineryOrders` / `getMyRefineryOrders`,
`RefineryOrderRepository.findFilteredScoped` / `findOwnedFiltered` / `LIST_FILTER` · **Issues:** #2
(performance audit)

### REQ-REFINERY-020 — A location counts as a refinery iff it hosts a refinery terminal

The set of locations offered as refineries — the create/edit form's location picker, and the
candidate set the screenshot import resolves its location read against — MUST be derived from the
presence of a **live UEX terminal with `type = 'refinery'`** at the location's city or space
station. It MUST NOT be derived from UEX's parent-level `has_refinery` boolean on
`city` / `space_station` / `outpost`.

The offered set MUST additionally exclude **hidden** locations (`location.hidden = true`), on the
same terms as every other location picker.

**Storage place (REQ-P4K-039):** a create, an update and the store set only a place a picker offers;
a hidden one is a `400` `LOCATION_NOT_OFFERED`. An entry whose place does not
change keeps it.

**Why:** UEX publishes both statements and they disagree. Measured against the live UEX API on
2026-07-28, 21 terminals carry `type = 'refinery'`, while the parent flag is wrong in *both*
directions:

|                Disagreement                |                              Locations                              |              Effect before this requirement               |
|--------------------------------------------|---------------------------------------------------------------------|-----------------------------------------------------------|
| Parent flag `0`, refinery terminal present | MIC-L5 Modern Icarus Station, ARC-L4 Faint Glen Station, Patch City | Missing from the picker although members can refine there |
| Parent flag `1`, no refinery terminal      | People's Service Station Alpha / Delta / Lambda / Theta             | Offered as refineries that do not exist in-game           |

The `type = 'refinery'` terminal is the same record UEX's own site renders its refinery list from,
so it is the signal to trust.

**How:** `terminal.type` mirrors the upstream discriminator verbatim. The derived truth lives in
`city.has_refinery_terminal` / `space_station.has_refinery_terminal`, recomputed from the live
refinery terminals by `UexUniverseSyncService.reconcileRefineryTerminalFlags()`. UEX's raw
`has_refinery` claim is kept untouched alongside it for diagnostics — the same "raw upstream value
next to the effective value" split `terminal.uex_has_loading_dock` already uses.

**Bootstrap and starvation — binding placement in the sweep.** The derived flags have no local
bootstrap: `terminal.type` is not derivable from anything already in the database, so until a sweep
has populated it every `has_refinery_terminal` is `FALSE` (the V226 default) and the picker resolves
to an **empty** list — not merely a shorter one, and the create/update gate then rejects every
location. The sweep repeats only every 24 h (`krt.uex.scheduler-delay`, default 86400000 ms; it does
start at boot via `initialDelay = 0`), so a tick that never reaches the terminal step costs the
refinery feature a full day. Two placement rules therefore bind:

1. **`syncTerminals()` MUST lead the sweep**, ahead of every step that can abort the tick. It is the
   one topology step with no FK into another — it writes only `terminal`, storing UEX's denormalised
   parent names — so nothing is lost by hoisting it. Behind the rest of the topology (its position
   as originally shipped) any single failing endpoint aborted the tick before terminals were ever
   fetched.
2. **`reconcileRefineryTerminalFlags()` MUST run from the sweep's `finally`**, not at the end of
   `syncTerminals()`. It matches terminals against `city` / `space_station` rows by name, so it has
   to run after those are synced; and in the `finally` a later step aborting the sweep no longer
   costs the flags, since the terminals it derives from are already committed. It performs no
   network call — a pure local derivation — so it is safe there even when the sweep aborted because
   UEX was unreachable. Its own failure is caught and logged rather than propagated, so it can
   neither replace the sweep's exception nor skip the master-data cache eviction sharing that block.

Storing the derived value rather than resolving it per read is **binding, not an optimisation**: the
create/update gate reads the flag off the already-loaded `Location` parent in memory. Issuing a query
there would auto-flush a transaction that is midway through rewriting the order and its goods, so the
goods `clear()` + re-add would race its own freshly written rows and fail with
`ObjectOptimisticLockingFailureException` (409).

The picker and the write-path gate MUST read the **same** flag, so the create/update gate accepts
exactly the locations the form offered — a stricter gate would reject a location the picker just
handed the user.

**Hidden locations.** `LocationRepository.findLocationsWithRefinery` was for the whole life of the
repository the only Location lookup that ignored the admin's `hidden` flag — `findAllReference`,
`searchReference`, `findByHiddenFalse` and `findByHomeLocationTrueAndHiddenFalseOrderByNameDesc`
all filter it, and the flag's documented meaning is that hidden entries "do not appear in trade
lists or selection fields". Hiding a refinery-hosting location therefore produced a dead end
*within a single page*: it stayed selectable as **Raffinerie** on the refinery-order form while
vanishing from the **Lagerort** picker of that same page's Einlagern dialog and from the Lager
Einbuchen picker, so a user could open an order at a location they could not then book the yield
into. Two consequences bind:

- The `AND` must be **parenthesised** against the two terminal branches
  (`hidden = false AND (city OR station)`). `AND` binds tighter than `OR`, so an unparenthesised
  predicate filters the city branch only and leaks every hidden station-backed refinery.
- The write-path gate `RefineryOrderService.validateLocationHasRefinery` deliberately does **not**
  mirror the `hidden` predicate; it stays keyed on the refinery flag alone. This makes the gate
  *more permissive* than the picker, which the same-flag rule above permits — it forbids a
  **stricter** gate, since only a stricter one can reject what the form just offered. The looser
  gate is what lets an order created before its location was hidden still be edited and saved. The
  detail page complements this by keeping the order's own location in the dropdown even when the
  backend omits it (`RefineryOrderPageController.withPreservedLocation`); without that the
  `required` select would render unselected and block every later save of a formerly valid order.

**Acceptance**

- [ ] A location whose parent carries `has_refinery = false` but hosts a live refinery terminal
  (MIC-L5, ARC-L4, Patch City) is offered by the picker and accepted by create/update.
- [ ] A location whose parent carries `has_refinery = true` but hosts no refinery terminal
  (People's Service Station Alpha/Delta/Lambda/Theta) is *not* offered and is rejected on create.
- [ ] A hidden location is not offered by the picker, whether its refinery terminal sits on its
  city or on its space station, and hiding one does not remove its still-visible siblings.
- [ ] An existing order whose location was hidden after creation still renders that location as the
  selected option on the detail page and can still be saved.
- [ ] A terminal that is not `type = 'refinery'` never flags its parent.
- [ ] A `type = 'refinery'` terminal with `is_available_live = false` never flags its parent, so a
  decommissioned refinery drops out on the next sweep.
- [ ] The sweep corrects a stale derived flag in both directions, and leaves the raw `has_refinery`
  claim unmodified.
- [ ] Editing a refinery order's location does not produce a 409.
- [ ] `syncTerminals()` still runs when an unrelated topology step throws, so one failing UEX
  endpoint cannot leave the picker empty until the next daily tick.
- [ ] The derived flags are still reconciled when a step downstream of the terminals aborts the
  sweep, and a failing reconciliation neither replaces the sweep's exception nor skips the
  master-data cache eviction.
- [ ] An environment with no UEX sweep (the E2E stack, which runs with
  `KRT_UEX_SCHEDULER_ENABLED=false`) seeds `has_refinery_terminal` itself — see
  `frontend/src/e2e/resources/uex-catalog-seed.sql`.

**Enforced by:** `UexUniverseSyncRefineryFlagTest`, `UexSchedulerTest`, `LocationRepositoryRefineryTest`,
`RefineryOrderServiceLifecycleTest` (`CreateRefineryOrderTests`), `RefineryOrderLocationDropdownTest`
· **Code:** `UexUniverseSyncService.reconcileRefineryTerminalFlags`,
`LocationRepository.findLocationsWithRefinery`, `RefineryOrderService.validateLocationHasRefinery`,
`RefineryOrderPageController.withPreservedLocation`, `Terminal.type`, migration `V226`

### REQ-REFINERY-022 — A stored refinery order is stored exactly once

> [!note] Amended 2026-11-14 (REQ-PATCH-033) — the store dialog starts at the home location
> Every item of the „Einlagern" dialog starts at the location of the member's profile setting „Meine
> Home Location", and at the order's refinery only without one
> ([REQ-PATCH-033](patch-change.md#req-patch-033--the-home-location-prefills-the-location-of-three-forms)).

Storing an order books its output as inventory rows and writes one `INVENTORY_RECEIVED_FROM_REFINERY`
event per row plus one `REFINERY_ORDER_STORED` event. It MUST happen at most once per order.

- The order carries a `storedAt` marker, set only by the store operation and never cleared. The store
  operation refuses an order with `storedAt` set, or with status `COMPLETED`, with
  `error.refinery_order.already_stored`.
- An update (`PUT`) of an order with `storedAt` set MUST NOT change its status; an attempt is refused
  with 400 `error.refinery_order.stored_status_locked`. Cancelling through `DELETE` stays possible and
  does not re-open storing.
- Create (`POST /api/v1/refinery-orders` and the user-scoped variant) ignores a client-supplied
  `status`, `storedAt`, `id`, `version` and `owner` where the caller may not set it: the order is always
  created `OPEN`, unstored, with the owner and org unit resolved server-side. The create form therefore
  offers no status choice. A `PUT` may set any status, as the edit form's status select does; this is
  deliberate (owner decision 2026-10-01) and only a stored order is locked. An order a `PUT` sets to
  `COMPLETED` without a store is accepted; it cannot be stored afterwards, so nothing is duplicated.
- Store refuses (400 `error.refinery_order.material_not_an_output`) an item whose material is not the
  output material of one of the order's goods; the store books nothing then. A good of another grade
  of the same material takes the item's amount when no good carries the item's grade.
- Store refuses (400) an item whose job order does not require the item's material, on the same terms
  as `POST /inventory` (REQ-ORDERS-018).
- Web store accepts an item's job order under the common current order readership used by
  `GET /api/v1/orders/lookup` (REQ-ORDERS-052); refinery and stock write authority remain
  independent. An unknown or unreadable target receives the same 404 before its requirements
  are read. External exchange pickup store lines retain their reduced tenancy check through
  `canSeeJobOrderInScope` (REQ-ORG-003), independently of common web readership; an unknown or
  disallowed target receives the same per-op `JOB_ORDER_INVALID` refusal.
- Migration `V259` adds the nullable column `refinery_order.stored_at` and backfills it for orders that
  are already `COMPLETED`.

A **client create** (REQ-XCH-052, `RefineryExchangeWrites`) sets its status, `OPEN` or
`IN_PROGRESS`, because a client reads running orders from the game. `COMPLETED` comes only from a
pickup and `CANCELED` only from a cancel or delete; `storedAt`, `id`, the owner and the counters stay
server-managed, and the web's create is unchanged. A client's **pickup without store lines**
(REQ-XCH-053, `RefineryExchangeWrites.pickUp`) sets `COMPLETED` without `storedAt`
(REQ-REFINERY-028): such an order stays editable like one a `PUT` completed, and the member may
reopen and then store it in the web.

A client's hard delete (REQ-XCH-055) refuses an order with `storedAt` set, so the record behind
booked stock is never deleted; the web keeps cancelling through `DELETE`.

A client's **pickup with store lines** (REQ-XCH-053) stores through the same store operation as
the web (`RefineryOrderStoreBooking`, shared with `RefineryOrderStoreService`), so it books exactly
once, writes the stored amounts back into the goods and sets `storedAt` with the client's pickup
marker; its lines are checked before the first row is booked, and a refused line refuses the whole
pickup and books nothing. Its receivers, units and job orders are decided by REQ-SEC-039's exchange
rule.

**Enforced by:** `RefineryOrderServiceLifecycleTest` (`UpdateRefineryOrderTests`, `clientSuppliedServerManagedFields_areIgnoredOnCreate`),
`RefineryOrderStoreServiceTest`, `RefineryOrderTest` (`storeRefusesAJobOrderOfAnotherSquadronLikeAnUnknownOne`),
`ExchangeRefineryStoreControllerTest`
· **Code:** `RefineryOrderService.updateRefineryOrderParts` / `RefineryOrderStoreService.storeRefineryOrder`,
`RefineryOrderStoreBooking`, `RefineryExchangeWrites.pickUp`,
`JobOrderVisibility`

### Write requests and settings (wave 6 of the API cut)

`POST /api/v1/refinery-orders` binds `RefineryOrderCreateRequest` and `PUT /api/v1/refinery-orders/{id}`
(and the per-target `POST /users/{userId}` and `PUT /users/{userId}/{orderId}`) bind
`RefineryOrderUpdateRequest`; neither carries an `id`, `owner`, `profit` or `owningSquadron`, so none of
them is a writable read field. The create request has no `status` and no `version` either: the order
starts `OPEN`, unstored. The update request keeps `status` (the edit form sets it) and `version`, and
an owner or org unit never changes on an update. A logistician who orders for another member posts to
`POST /api/v1/refinery-orders/users/{userId}`, whose gate reads the member from the path
(`canManageUserRefineryOrders`, REQ-SEC-005); the web create form picks that path when the owner it
shows differs from the signed-in member. The read DTO `RefineryOrderDto` is unchanged. The service
applies an update from its own payload, `RefineryOrderUpdate`, never from a transient order: an
absent `status` keeps the order's status, and absent goods keep the goods it holds.

`GET /api/v1/refinery-orders/settings` answers the refinery rounding mode that converts units to SCU
(`roundingMode`, a `java.math.RoundingMode` name, default `UP`) to every authenticated caller. The
web reads it instead of `GET /api/v1/settings/refinery.rounding.mode`; the admin page keeps reading and writing the
value through `/api/v1/settings/{key}`, which only ADMIN may read (REQ-SEC-083).

**Enforced by:** `RefineryOrderControllerTest` (`CreateMyRefineryOrderTests`, `UpdateRequestShapeTests`),
`RefineryOrderMapperTest`, `RefineryOrderGoodsTest`, `RefinerySettingsServiceTest`,
`SmallRestPathCutTest` · **Code:** `RefineryOrderCreateRequest`, `RefineryOrderUpdateRequest`,
`RefineryOrderUpdate`, `RefinerySettingsController`

### REQ-REFINERY-025 — The input amount of a good is optional

On the create and edit forms the input amount (units) of a material is optional. A left-empty input
amount is stored as `0`, which marks it as not entered: refining 0 units is impossible, so `0` cannot
be a real amount. The input material, the quality and the output amount stay required (quality
`0…1000`, output amount `≥ 1`). The API accepts `inputQuantity ≥ 0` and still requires the field; the
web form sends `0` for an empty one. The overview drops the units from a row whose input amount sums
to `0`. Required fields carry the orange asterisk, the duration and the materials column heads
included.

**Enforced by:** `RefineryOrderDtoValidationTest`, `RefineryOrderWriteControllerGoodsTest` · **Code:** `RefineryGoodDto`, `RefineryGoodForm`,
`RefineryOrderWriteController.goodsOf`, `refinery-orders-create.html`, `refinery-orders-details.html`,
`refinery-orders-index.html`

### REQ-REFINERY-026 — The yield badge shows the UEX 7- and 30-day averages

The refinery yield sync stores, per terminal and commodity, the current UEX yield bonus (`value` of
`GET /refineries_yields`) and its 7- and 30-day averages (`value_week`, `value_month`) in
`refinery_yield.yield_bonus`, `yield_bonus_week` and `yield_bonus_month`; an average UEX does not
send is stored as `NULL`. `GET /api/v1/locations/{locationId}/refinery-yields` returns, per input
material id, a `RefineryYieldBonusDto` with `percent`, `weekAveragePercent` and
`monthAveragePercent` (the averages `null` when unknown). The order's goods keep carrying the
current value alone as `yieldBonusPercent`.

On the create and edit forms the yield badge of a material row keeps showing the current bonus; its
tooltip lists, below the help text, one line per known average (`Ø 7 Tage: +4%`,
`Ø 30 Tage: +3%`) in the badge's sign format. A changed refinery or material re-renders the badge
and its tooltip in place (REQ-FE-001).

**Enforced by:** `UexClientTest`, `UexRefinerySyncServiceTest`, `RefineryOrderQueryServiceTest`,
`RefineryLocationYieldControllerTest`, `RefineryOrderMapperTest`, `RefineryBackendClientTest` ·
**Code:** `UexRefineryYieldDto`, `UexRefinerySyncService`, `RefineryYield`,
`RefineryYieldBonusDto`, `RefineryOrderQueryService`, `refinery-yield-badge.js`

### REQ-REFINERY-027 — An order shows the client that created it and the last change

Decided in [ADR-0351](../adr/0351-refinery-orders-are-an-exchange-resource-with-direct-writes.md)
(variant A of the prototype on `prototype/refinery-client-marker`). An order records the exchange
client that created it, or none for an order created in the web (a saved draft included), and the
source — the web or a named client — and time of its last change. The creator never changes; every
write that changes the order or its goods, from either channel, moves the last change. Nothing is
VerseKit-specific: the name shown is the client's display name from the registry (REQ-XCH-003).

- **List** (`/refinery-orders`): an order a client created carries an info chip (`.chip--info`)
  with the client's name next to its number; a picked-up order (REQ-REFINERY-028) shows „via
  <client>" after its status.
- **Detail head**: the same chip next to the status badge.
- **Assigned card**: „Erstellt von <client | Web>", which never changes, and „Zuletzt geändert:
  <client | Web>, <time>". A web edit keeps the chip and moves only the last change.
- Every label comes from the message bundles (DE/EN, umlauts as `\uXXXX`); a change made by a client
  reaches an open list or detail page live (REQ-XCH-030, REQ-FE-001…010).
- **Deleted by a client** (REQ-XCH-055): an open detail page of the order stays where it is, locks
  its forms, keeps what the member typed on screen and shows a notice that a connected application
  deleted the order, with a link to the list; no redirect. The page locks only after its presence
  read (`GET /refinery-orders/{id}/presence`) answers `404` or `403`; a readable order re-renders
  its sections instead. The `deleted` section is a signal section: a reconnect, a subscribe denial
  and an open dialog neither fire nor defer it, and the relay drops it from a browser's frame, so
  only the server publishes it. A later change of the order (an undo) re-renders the order and the
  store section together and lifts the lock.
- The exchange feed carries the creator as the client marker (REQ-XCH-051).
- **Storage:** migration `V369` adds `created_source` / `created_client`, `last_change_source` /
  `last_change_client`, `last_changed_at` and the pickup marker `picked_up_at` /
  `picked_up_client` to `refinery_order`; a `CLIENT` source always names its client id, a `WEB`
  source never does (check constraints), and existing orders read as web orders whose last change
  is their `updated_at`. The web's create, update, cancel and store record a web change. The read
  DTOs carry it as `provenance` with each client named by its registry display name, or by its id
  once the registry no longer holds it; a page of orders reads the names in one query.
- **Patch change** ([REQ-PATCH-006](patch-change.md#req-patch-006--the-refinery-effect-ends-the-running-orders-started-before-the-live-time)):
  when an admin's patch change ends the running orders started before its live time, each is
  cancelled as a web change (the admin acted in the web), advances its game-data counter
  (REQ-REFINERY-029) and keeps the patch change as its cancel reason
  (`refinery_order.canceled_by_patch_change`, migration `V420`), which any later status drops. The
  web shows only the status `CANCELED`; the exchange feed adds `canceledByPatch` (REQ-PATCH-007).
- **Privacy:** the member's data export lists the provenance and the pickup marker of each own
  order in `refineryOrdersOwned` (REQ-SEC-058). The sources are codes and the clients are registry
  client ids the server writes, so the Personensuche lists the five text columns as exempt
  (REQ-SEC-060).

**Acceptance**

- [x] An order a client created shows the chip in the list and the detail head and „Erstellt von
  <client>"; an order created in the web shows no chip and „Erstellt von Web".
- [x] A web edit of a client's order keeps the chip and shows „Zuletzt geändert: Web" with its
  time; a client's update of a web order shows that client as the last change and adds no chip.

**Enforced by:** `RefineryOrderProvenanceStampingTest`, `RefineryOrderStoreServiceTest`
(`aWebStoreIsTheLastChange`), `RefineryOrderProvenanceViewTest`, `ClientNamesTest`, `RefineryOrderProvenanceReadTest`,
`RefineryOrderMapperTest`, `RefineryOrdersListPatternRenderTest`,
`RefineryOrderDetailPatternRenderTest`, `ExchangeRefineryOrderControllerTest` (the feed's `createdBy`),
`DataExportEndStateTest`, `PersonSearchCoverageTest` ·
**Code:** `RefineryOrderProvenance`,
`RefineryOrderProvenanceView`, `ClientNames`, `RefineryOrderProvenanceDto`, `refinery-orders-index.html`,
`refinery-orders-details.html`, migration `V369`

**Status:** implemented — the web side and the feed's marker (#3166, #3167), and the client
writes that set a client source (#3168, `RefineryExchangeWrites`); the deleted notice (#3169,
`refinery-orders-details.js`)

### REQ-REFINERY-028 — A picked-up order is shown as „Abgeholt"

An order closed by an exchange `pickup` (REQ-XCH-053) carries `pickedUpAt` and the client that
reported it beside its status `COMPLETED`; the status enum is unchanged. An order in `COMPLETED`
with `pickedUpAt` and without `storedAt` gets its own label and progress step **„Abgeholt"**
(Läuft → Abholbereit → Abgeholt) and „via <client>"; with `storedAt` it stays „Eingelagert". Such an
order's status stays editable in the web, as for an order completed without a store
(REQ-REFINERY-022). The ready notice ignores it, since REQ-REFINERY-023 selects only open and
running orders without `storedAt`.

The web derives the label from the markers alone (`RefineryProgress.State.PICKED_UP`): an order
reopened to `OPEN` or `IN_PROGRESS`, or canceled, reads by its status again and shows no „via
<client>", and an order with `pickedUpAt` and `storedAt` shows „Eingelagert" with „via <client>". „via
<client>" shows only while the order is `COMPLETED`, in the list and on the detail page. A picked-up
order offers no store action, as for any `COMPLETED` order.

**Acceptance**

- [x] A pickup without store lines shows „Abgeholt via <client>" in the list and the detail page;
  a pickup with store lines shows „Eingelagert".
- [x] The labels come from the bundles in DE and EN.

**Enforced by:** `RefineryProgressTest` (`aPickupWithoutStoreIsItsOwnState`,
`aPickedUpRowIsClosed`), `RefineryOrdersListPatternRenderTest` (`rendersTheClientChipAndThePickup`,
`aReopenedOrCanceledPickupDropsTheViaClient`), `RefineryOrderDetailPatternRenderTest`
(`aReopenedPickupDropsTheViaClient`), `ExchangeRefineryOrderWriteControllerTest` (the pickup op
and its undo) · **Code:** `RefineryProgress.state`,
`RefineryOrderProvenanceDto.pickedUpWithoutStore`, `RefineryOrderProvenance.recordPickup`,
`RefineryExchangeWrites.pickUp`

The undo of a client's pickup (REQ-XCH-056) sets the status back and clears the marker
(`RefineryOrderProvenance.clearPickup`); a web reopen keeps it.

**Status:** marker and labels implemented (#3166); the pickup op without store lines and its undo
implemented (#3170)

### REQ-REFINERY-029 — An order is locked per section: game data and finances

An order's optimistic lock is two independent counters instead of one order version, as the
repository's fine-grained locking rule asks:

| Section | Fields |
| --- | --- |
| **game data** (`gameData`) | location, refining method, timer (`startedAt`, `durationMinutes`), status, goods, the pickup and store markers |
| **finances** (`finances`) | `expenses`, `otherExpenses`, `oreSales` |

A write echoes the counter of each section whose fields it changes and receives `409` if that
section changed since. A section it leaves as it is is not checked. Linked orders also follow
[REQ-MISSION-034](mission-detail-tabs.md#req-mission-034--a-missions-operation-link-follows-the-operations-rules):
mission-link and amount changes conflict while an affected operation has a current paid-out mark. Every applied write raises
the counter of each section it changed by one. The mission link and the owning unit belong to
neither section, so a mission edit collides with neither. The web's edit form, the store, the
cancel and every exchange op (REQ-XCH-052) use the same counters, and the read DTO and the
exchange feed carry both.

On `PUT /api/v1/refinery-orders/{id}` (and the logistician's per-target path) the request names the
parts it writes in `parts` (`GAME_DATA`, `FINANCES`, `MISSION_LINK`) and echoes `gameDataVersion` /
`financesVersion` for each section among them; the values of a part it does not name are not
applied. `parts` is required: a request without it is refused `400`, and there is no full-replace
update and no order `version` on the request. An empty `parts` writes nothing. The store and the
cancel raise the game-data counter without an echo. Every order write row-locks the order before it
reads it at all, the controller's owner and logistician checks included, so the check and the raise
of a counter cannot interleave with another writer and a writer that committed a section the
request does not touch never turns into a `409` (`RefineryOrderService.lockRefineryOrder`,
`RefineryOrderRepository.lockById`).

A game-data write keeps the goods' ids (the exchange contract, REQ-XCH-051): a good that carries
the id of a good the order holds changes that good in place, a good without an id is added, a held
good the request does not list is removed, and an id the order does not hold is refused `400`
(`error.refinery_order.good_unknown`). The edit form carries each row's good id in a hidden field.

The edit form tracks which of its parts the member changed and sends only those; an edit that
changed nothing sends no request. The page renders its three change flags as `true` and the page
script clears them on load, so a submit the script did not intercept writes every part (the no-JS
fallback of REQ-FE-006).

**Acceptance**

- [ ] A finance edit in the web and a concurrent timer update by a client both apply; two
  concurrent edits of the same section give one `409`. *(The web half holds; the client op comes
  with REQ-XCH-052.)*
- [x] A mission link change moves neither counter.
- [x] The edit form echoes both counters and a stale one of an unchanged section does not refuse
  the save.

**Enforced by:** `RefineryOrderSectionCounterTest`, `RefineryOrderWebLockOrderIntegrationTest`
(a save, cancel and store while another writer commits), `RefineryOrderControllerTest`,
`RefineryOrderServiceLifecycleTest` (goods kept in place), `RefineryOrderChangedPartsTest`,
`RefineryOrderDetailFragmentMvcTest` (flags and good ids rendered), `ExchangeRefineryOrderControllerTest`

**Status:** implemented for the web, the order API and the exchange feed — #3165, #3167; the
exchange ops follow with REQ-XCH-052.

### REQ-REFINERY-030 — A goods row of the edit form shows its stored input and its SCU amount

The goods rows of the detail form (`/refinery-orders/{id}`) show what the order holds, on load and
after every in-place re-render (REQ-FE-001):

- **Stored input material.** Each row renders the good's stored input material as its chosen
  option, also when the material catalogue does not list it: a hidden material
  (`isVisible = false`), or one the cached catalogue does not hold yet. The page takes these
  materials from the order itself, whose copy also carries the current visibility. A hidden one
  carries the design system's status hint under the picker (`.form-hint--status` with the muted
  chip „Ausgeblendet" and „Nicht mehr wählbar …"), tied to the picker through `aria-describedby`,
  for as long as the row holds it. The picker's search offers visible materials only, so a hidden
  material cannot be picked anew; a save sends the stored one unchanged unless another is picked,
  and the backend accepts it, as it checks an input only for being refinable (`RAW` or manual raw).
- **SCU amount.** The read-only SCU field shows the output units divided by 100 in the page's
  number format (`0,29` for 29 units on a German page) on load, after an in-place save, after a
  peer's change and, on the create form, after a screenshot import. A field a swap just inserted is
  already enhanced when the script writes the value (REQ-UI-037); a row a draft restore just cloned
  is not, so the script enhances both fields of the row before it reads and writes them.

**Acceptance**

- [x] A good whose stored input material is hidden renders it as the chosen option with the hidden
  hint; a game-data save keeps it; picking another material drops the hint.
- [x] A good with 29 output units shows `0,29` SCU on a German page, before and after an in-place
  save.

**Enforced by:** `RefineryOrderDetailFragmentMvcTest` (hidden and catalogue-missing stored inputs),
`RefineryInputMaterialsTest`, `RefineryOrderGoodsRowE2eTest` · **Code:** `RefineryInputMaterials`,
`RefineryOrderPageController.viewOrderDetail`, `refinery-orders-details.html`,
`refinery-hidden-input.js`, `refinery-good-scu.js`

### REQ-REFINERY-031 — The refinery list filters by location

`/api/v1/refinery-orders/all`, `/my-orders` and `/counts` take an optional `locationId` that keeps the
orders at that storage place, as AND with segment, search and owner. Unlike the search it narrows the
counters too. It has a control on the page, stays in page and size links, is remembered (REQ-UI-017)
and mirrored to the address, so the starmap links to it (REQ-MAP-034). It never widens the endpoint's
scope.

- **Offer.** The control offers the storage places of the orders the list can show, whatever their
  segment, from `GET /api/v1/refinery-orders/locations?onlyMine=…` (any authenticated caller, the
  owner and org-unit scope of `/counts`). Every swap of the list brings the current offer along; a
  chosen place no order is at any more stays chosen as „Gewählter Ort".
- **Remembered.** The place is part of `refinery_orders_filter` and changes as in REQ-HANGAR-045. An
  address that names a segment, a status, the own-orders switch, a search or a place is shown as it
  is. A remembered place that only the remembered own orders lie at is loaded with them.
- The control and its offer are shared with the hangar (REQ-HANGAR-045) and the personal inventory
  (REQ-INV-076).

**Acceptance**

- [x] List and counters agree for a filtered place, in every segment.
  *`RefineryOrderRepositoryListFilterTest`, `RefineryLocationFilterMvcTest`.*
- [x] A link with a `locationId` beats the remembered choice. *`refinery-orders-filter.test.mjs`.*
- [x] The remembered place survives a link that names another filter, a change of another filter and
  a list that does not offer it. *`refinery-orders-filter.test.mjs`.*

**Enforced by:** `RefineryOrderRepositoryListFilterTest`, `RefineryOrderQueryServiceTest`,
`RefineryOrderControllerTest`, `RefineryBackendClientTest`, `RefineryLocationFilterMvcTest`,
`RefineryOrderListViewResolutionTest`, `refinery-orders-filter.test.mjs` · **Code:**
`RefineryOrderFilter`, `RefineryOrderRepository#countSegments`,
`RefineryOrderRepository#findListLocations`, `RefineryOrderController#listLocations`,
`RefineryOrderPageController#viewOrders`, `LocationFilterView`,
`refinery/refinery-orders-index.js`, `kernel/krt-location-filter.js`

**Issues:** [#4349](https://github.com/krt-profit/basetool/issues/4349)

## Out of scope

- The order **detail**, **create**, **store**, **cancel** and screenshot-**import** flows — covered
  by [`refinery-screenshot-import.md`](refinery-screenshot-import.md) and the controller's other
  handlers; this spec governs the list view's pagination, the refinery locations, storing exactly
  once, the goods' input amount, the yield badge, an order's provenance, pickup marker and section
  counters (REQ-REFINERY-027…029) and what a goods row of the edit form shows (REQ-REFINERY-030).
  The store dialog's owner picker follows REQ-ORG-004 in [the tenancy spec](org-unit-tenancy.md).
  Its personal marker
  (booking refinery output straight into the receiver's private pool) is specified in
  [`inventory-lager.md`](inventory-lager.md) `REQ-INV-035`.
- User-chosen sort columns. The UI sorts each segment by the fixed order of REQ-REFINERY-019; the
  backend sort whitelist (`{startedAt, endsAt, durationMinutes, expenses, id}`) is not exposed as
  column headers.

## Open questions

None.
