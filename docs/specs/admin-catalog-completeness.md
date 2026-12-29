> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.
> **Owner area:** ADMIN · **Related ADRs:** ADR-0102, ADR-0103, ADR-0293, ADR-0420

# Admin catalog pages — complete rendering, no silent truncation

## Context & goal

The admin reference-catalog pages (materials, locations, mission data, Spezialkommandos, UEX
data, ship data, and the admin-settings pickers) render the *whole* catalogue in one view and let the
admin narrow it with client-side filters. Historically each page fetched exactly one bounded
backend page (`size=1000` / `size=10000`) and presented that chunk as the complete list: rows
beyond the bound were invisible and uneditable in the admin UI, with no error, no pagination
control and no hint that anything was missing — and the UEX page even derived its summary
counts from the truncated lists, so the counts lied too. This spec pins the fix: every such
page assembles the complete catalogue by walking all backend pages, derives displayed totals
from the backend-reported `totalElements`, and — should the walk ever stop early at its safety
cap — says so loudly instead of pretending completeness.

The same defect class existed one layer down: the frontend's **cached** reference catalogues
(`CachedCatalog` / `BackendApiClient.getCached`, FE-CACHE-1 in
[`data-persistence.md`](data-persistence.md) REQ-DATA-007) pinned single bounded pages
(`size=1000` / `size=10000` / `size=100000`) for catalogues that pickers, the sidebar org-unit
switcher and client-side filtered grids consume as "the whole list" — amplified by the cache, which
would serve one truncated fetch app-wide for a whole TTL. REQ-ADMIN-003 extends the
no-silent-truncation rule to that layer (ADR-0103).

## Requirements

### REQ-ADMIN-001 — Admin catalog pages render the complete catalogue

An admin page that presents a reference catalogue as "the whole list" (no pagination UI, with
client-side filtering over the rendered rows) MUST fetch **every** row of that catalogue, not
one bounded page. The frontend assembles the complete set by walking the backend's pages until
the last page is reached (shared helper: `CatalogPages.fetchAll`), bounded only by a safety cap
against inconsistent backend page math. Covered surfaces: `/admin/materials` (materials),
`/admin/locations` (locations), `/admin/mission-data` (job types, squadrons, frequency types),
`/admin/special-commands` (Spezialkommandos), `/admin/settings` (the per-Staffel
order-processing toggles over the active squadrons, and the per-SK order-processing toggle over the
active Spezialkommandos; the intake-SK picker was removed with the anonymous order form, ADR-0149),
`/admin/uex-data` (cities, space stations, outposts, POIs, terminals),
`/ship-data` (manufacturers). Any *new* admin surface of this shape falls under this
requirement as well, and an existing surface later found to match the shape is converted when it
is next touched.

The material list on `/admin/materials`, the location list on `/admin/locations` and the ship-type
list on `/ship-data` paginate server-side instead (REQ-ADMIN-004, ADR-0293). What those pages still
need complete is walked under this requirement: every material for the refined-material dropdowns
and the create dialog, and every material, location and ship-type name for the search
suggestions.

Each ship-type row on `/ship-data` shows the type's status chip („Konzeptschiff", „Nicht im
Spiel") to every member. For administrators the row carries a chevron that opens a second row
below it with the concept-ship override „Automatisch · Konzeptschiff · Flugbereit", the sources
line („Matrix: gewährt Loaner" while the applied loaner matrix lists the type, „P4K-GUID: ja /
nein") and the chip „Widerspricht den Quellen" when the override disagrees with the sources
(REQ-P4K-081, REQ-HANGAR-032). The override row is part of the swapped list fragment
(REQ-ADMIN-004): a change, a page or search swap and a peer's change keep the rows an
administrator opened. Below the page head an administrator sees the banner „Loaner-Matrix wartet"
with the link „Zur Loaner-Matrix" while a revision of the loaner matrix waits; it re-renders in
place on every read, mapping and apply of the matrix (REQ-HANGAR-033).

Each ship-type row also shows every member the column „Loaner", read from the effective pairs of
the loaner matrix (REQ-HANGAR-038), hidden types included: a granting type shows „Gewährt" with a
chip per loaner, a loaner type „Loaner für" with a chip per granting type, any other type „–". A
member reads only the pairs that grant now, never the article's text or a pair's source. An
administrator sees every pair the tab „Paare" lists (REQ-HANGAR-040), each chip with its mark:
„Artikel", „eigener Eintrag", „abgeschaltet" (struck through) or „ruht" (a pair in force whose
types no longer meet the grant rule); the page head carries the action „Loaner-Matrix". The page
reads the pairs once per render of the list, never per row
(`GET /api/v1/ship-types/loaner-pairs`, `isAuthenticated()`, shaped by the caller's role in the
backend). A catalogue trigger announces `loaners` in the global catalogue room after its commit
when it can have changed the column, on which every open `/ship-data` page re-renders the list in
place (REQ-FE-010): an applied revision or rollback, a mapping write, a pair override and a
ship-type merge always, a concept-ship override and a P4K write when a grant or a ship type's
name, P4K GUID or retirement changed since the trigger's start (REQ-HANGAR-040). A ship type's or
a manufacturer's visibility change announces `catalogue` in the same room after its commit, on
which every open `/ship-data` page re-renders the list on its page and the manufacturer table
(`GET /ship-data?fragment=manufacturers`) in place, with the manufacturer search applied again;
while the focus is in either, the change waits behind the live-sync pill. Both tables listen to
the same `catalogue` room and track their pending updates separately. A successful visibility
toggle or concept override refreshes its own table immediately. Once that refresh replaces the
focused control, the other table applies its pending update if focus and edits permit. A failed
local refresh leaves both updates pending (REQ-FE-010, REQ-FE-015).

**Acceptance**

- [ ] With a catalogue larger than one backend page chunk, every row is rendered / selectable
  on the page (multi-page responses are concatenated in order).
- [ ] With a catalogue that fits one chunk, exactly one backend page request is made (no
  regression for the common case).
- [ ] A backend failure keeps each page's pre-existing error contract (error banner or
  degraded empty list) — the walk does not swallow or alter it.
- [x] `/ship-data` shows each ship type's status chip to every member, and the concept-ship
  override row to administrators only.
- [x] `/ship-data` shows every member the column „Loaner" in both directions, hidden types
  included, and administrators the mark of each pair and the head action „Loaner-Matrix"; a member
  reads no mark and no article text, and the list reads the pairs once.
- [x] Every catalogue trigger that can change the column announces `loaners` in the global
  catalogue room, and `/ship-data` re-renders its list on it; a P4K import's settlement that
  changed no grant and no ship type's name, P4K GUID or retirement announces nothing.
- [x] After a successful visibility toggle the administrator's own `/ship-data` re-renders the list
  or the manufacturer table at once, and the `catalogue` frame that follows does not wait behind
  the pill; a peer's page follows the frame.
- [x] A `catalogue` change arriving before the toggle completes reaches both tables once, preserving
  the ship-type page and manufacturer search. New focus in the other table keeps its update behind
  the pill (`:frontend:testShipDataLiveSyncJs`).

**Enforced by:** `CatalogPagesTest`, `AdminMaterialsPageControllerTest`,
`AdminLocationsPageControllerTest`, `AdminMissionDataPageControllerTest`,
`AdminSettingsPageControllerTest`, `AdminSettingsPageControllerMvcTest` (one SK toggle per active
Spezialkommando), `AdminSpecialCommandsPageControllerTest`,
`AdminUexPageControllerTest`, `ShipDataPageControllerTest`, `ShipDataLoanerColumnMvcTest`,
`ShipDataLoanerPairsIntegrationTest`, `ShipTypeConceptOverrideServiceTest`,
`CatalogueTriggerEffectsTest`, `P4kLoanerSettlementIntegrationTest`,
`LiveSyncSectionMapParityTest`, `:frontend:testShipDataLiveSyncJs` · **Code:** `frontend support.CatalogPages` + the seven admin page
controllers, `catalogue.model.ShipDataLoaners`, the backend `LoanerPairsService#shipDataPairs`,
`CatalogueLoanersLiveSync`, `CatalogueTriggerEffects` and `LoanerCatalogueSnapshot` · **Issues:** —

### REQ-ADMIN-002 — Truncation is loud, and counts are truthful

If a catalogue page walk stops at the safety cap (`CatalogPages.MAX_CATALOG_PAGES`) while the
backend still reports more pages, the page MUST render a prominent warning banner
(`admin.catalog.truncated`, DE + EN) — a partial list must never be presented as complete.
Displayed totals/summary counts MUST come from the backend-reported
`PageResponse.totalElements`, never from the size of the fetched list, so they stay truthful
even under truncation (the UEX summary chips are the canonical case). On pages whose catalogue
list is re-rendered through an AJAX fragment swap (mission-data's three `*-results` fragments,
special-commands' `results` fragment), the banner lives **inside** the swapped fragment — gated
by per-section flags where one page walks several catalogues — so a truncation that first
appears on the swap path (e.g. the include-inactive toggle enlarging the catalogue) is surfaced
without a full reload, and a stale banner clears the same way.

The column „Loaner" on `/ship-data` (REQ-ADMIN-001) is truthful the same way: when the read of
the loaner pairs fails, the swapped list fragment shows the warning `shipdata.loaners.unavailable`
(DE + EN) and leaves the column empty, never „–", so a failed read is not presented as types that
grant nothing.

**Acceptance**

- [ ] When the walk hits the cap, the truncation model flag (`catalogTruncated`, or the
  per-section `jobTypesTruncated` / `squadronsTruncated` / `frequencyTypesTruncated` on
  mission-data) is `true` and the warning banner renders on the affected page — on both the
  full-page and the fragment-swap render path.
- [ ] When the walk completes normally, no banner renders.
- [ ] The UEX summary-chip totals equal the backend `totalElements` of each catalogue, not the
  fetched list sizes.
- [x] A failed read of the loaner pairs on `/ship-data` shows the warning and no „–" in the column
  „Loaner".

**Enforced by:** `CatalogPagesTest`, `AdminUexPageControllerTest` (totalElements-derived
totals), `AdminSpecialCommandsPageControllerTest` and `AdminMissionDataPageControllerTest`
(cap-hit → truncation flags), `ShipDataLoanerColumnMvcTest` (failed pair read) · **Code:**
`frontend support.CatalogPages`, `AdminUexPageController`, `ShipDataPageController`, the shared
`fragments/components :: alert` banner in the seven admin templates · **Issues:** —

### REQ-ADMIN-003 — Cached reference catalogues are assembled complete inside the cache

A paged catalogue in the frontend's `CachedCatalog` allowlist whose consumers treat the cached
response as "the whole list" MUST be assembled by walking **every** backend page *inside* the
cached fetch — the cache key is the enum constant, so a walk outside `getCached` would cache only
page 0. Each constant declares its fetch mode (`Fetch.PAGE_WALK` / `Fetch.SINGLE`);
`getCached` walks a `PAGE_WALK` catalogue through the shared `CatalogPages.fetchAll`
(REQ-ADMIN-001's helper; the pinned URI's `size=` is the walk's chunk size) and caches one merged
`PageResponse`. The `Class`-typed `getCached` overloads MUST reject a `PAGE_WALK` constant, so no
public API can fetch a bounded single page of a walked catalogue. If the walk stops at the
`MAX_CATALOG_PAGES` safety cap, a WARN log line naming the catalogue MUST be emitted — these
catalogues feed pickers, sidebar fragments and advices with no page-level banner surface, so the
log (not a banner) is the sanctioned loudness here. Deliberate single-page probes are exempt and
pinned as such (`ITEM_CATALOG`, a `size=1` existence probe); non-paged list / subset / setting
endpoints are `SINGLE` by shape.

Covered page-walked catalogues: `SQUADRONS`, `SQUADRONS_UNSORTED`, `SPECIAL_COMMANDS`,
`JOB_TYPES_MISSION`, `JOB_TYPES_CREW`, `MATERIALS`, `MATERIALS_MATRIX`, `LOCATIONS`,
`SHIP_TYPES`, `SHIP_TYPES_SORTED`, `REFINING_METHODS`, `FREQUENCY_TYPES_ACTIVE`, `TERMINALS`,
`MANUFACTURERS`. A *new* paged `CachedCatalog` constant falls under this requirement unless it is
a deliberately-bounded probe documented on the constant.

**Acceptance**

- [ ] With a catalogue larger than one chunk, `getCached` issues `&page=0..n` requests and the
  cached `PageResponse.content()` contains every row in backend order; with a one-chunk
  catalogue exactly one request is made.
- [ ] The merged envelope's `totalElements` is the backend-reported total.
- [ ] A `Class`-typed `getCached` call on a page-walked constant fails fast without any backend
  request.
- [ ] A walk that hits `MAX_CATALOG_PAGES` logs a WARN naming the catalogue; a mid-walk backend
  failure propagates to the caller and caches nothing.

**Enforced by:** `FrontendCacheSplitTest` (per-constant fetch-mode + URI pins, `&page=`
appendability), `BackendApiClientHappyPathTest` (merge order, single-request common case,
`Class`-overload guard, cap-hit WARN), `CatalogPagesTest` · **Code:**
`frontend kernel.backend.CachedCatalog` (`Fetch` mode), `BackendApiClient.getCached` /
`fetchCompleteCatalog` · **Issues:** —

### REQ-ADMIN-004 — Long admin catalogue lists paginate server-side

The material list on `/admin/materials`, the location list on `/admin/locations` and the ship-type
list on `/ship-data` MUST render one server-side page at a time with the shared list footer
(`kernel/fragments/components :: listFoot`, `.pagination`) and page-size picker, 25, 50 or 100
rows per page (default 25), sorted by name. A missing or negative page becomes 0, an unsupported
size becomes 25. The search above each list MUST search server-side: the backend list endpoints
(`GET /api/v1/materials`, `/api/v1/locations`, `/api/v1/ship-types`) take an optional `query` that
matches names case-insensitively as a substring, treats `%` and `_` literally, honours
`includeHidden`, and is not cached. The search is kept in every page link.

Every page, page-size and search change MUST swap the list's `?fragment=results` fragment in place
through `krtFetch` and keep the address bar in step (REQ-FE-005). Row edits remain in place.
While typing, the input can differ from the query in the address bar. Only a successful
navigation changes the displayed query and page size. A failed search allows an immediate
retry with the same text. If a list read fails, the results fragment and the manufacturer
fragment preserve the backend error status through the central handler (REQ-FE-036). A missing
page or missing row list returns HTTP 502. A material fragment with rows also returns HTTP 502
if a page of refined material options or the category list is missing. An empty category list
is valid. A search with no matches returns HTTP 200 and shows the empty state without fetching
dropdown options. Full pages keep their error banners. A location fragment skips the full
page's search suggestions. A failed loaner read keeps the warning of REQ-ADMIN-002.

On `/ship-data`, a live update waits for the selected page or search to load, as does a refresh
after a successful ship-type edit. Each local read of the list covers earlier `catalogue` and
`loaners` changes together. Later changes apply to the page actually shown (REQ-FE-010).
The page-head count (and the ship-type section count on `/ship-data`) MUST show the
backend-reported `totalElements` and follow a swap through `data-list-total` /
`krt-list-count.js`. The manufacturer list on `/ship-data` stays complete and client-filtered
(REQ-ADMIN-001, ADR-0293).

**Acceptance**

- [x] With more rows than one page, the page shows one page, the footer range and page links, and
  the count shows the total.
- [x] A search reaches the backend as `query`, survives paging, and an unknown size snaps to 25.
- [x] A live update during typing or a manufacturer update during a search or page change keeps
  the selected ship list. Failed searches can be submitted again (`:frontend:testShipDataLiveSyncJs`).
- [x] Failed catalogue fragments leave the current rows and URL intact. Valid empty results still
  replace the rows (`CatalogueListFragmentTest`, `:frontend:testShipDataLiveSyncJs`).
- [x] `?fragment=results` renders the list without the page chrome; searching swaps it in place
  without a reload.
- [x] A name containing `%` or `_` matches only literally; `includeHidden=false` excludes hidden
  rows from a search.

**Enforced by:** `AdminMaterialsPageControllerTest`, `AdminLocationsPageControllerTest`,
`ShipDataPageControllerTest`, the three `…PageControllerMvcTest`s, `CatalogueListBackendClientTest`,
`CatalogueListFragmentTest`, `MaterialControllerTest`, `LocationControllerTest`, `ShipTypeControllerTest`,
`LikeEscapeCatalogRepositoriesDataTest`, `CatalogueListSearchInPlaceE2eTest`,
`AdminMaterialCreateInPlaceE2eTest` · **Code:** `frontend catalogue.web.CatalogueListPaging`, `catalogue.client.CatalogueListBackendClient`, the
three page controllers, `static/js/catalogue/catalogue-list.js`, the backend `MaterialController`,
`LocationController`, `ShipTypeController` · **Issues:** —

## Out of scope

- Server-side pagination for the other admin catalogue pages of REQ-ADMIN-001. Their interaction
  model (client-side filter over the full catalogue) is deliberate; ADR-0102 records why
  page-walking was chosen there, ADR-0293 why the three long lists of REQ-ADMIN-004 paginate.
- Non-admin list surfaces with real pagination (hangar, refinery orders, audit log, sync
  reports, blueprints) — those are governed by their own specs.
- The backend's `size` clamp itself (`PaginationUtil`, the kernel page policy of
  [`api-conventions.md`](api-conventions.md) REQ-API-005).

## Open questions

None.
