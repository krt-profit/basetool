> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.
> **Owner area:** HANGAR/UI · **Related ADRs:** [ADR-0258](../adr/0258-a-ships-org-unit-has-its-own-optimistic-counter.md), [ADR-0295](../adr/0295-a-hangar-import-matches-ships-by-pledge-and-keeps-pledge-data-private.md), [ADR-0386](../adr/0386-the-coarse-ship-origin-is-exchanged.md), [ADR-0420](../adr/0420-a-concept-ship-may-be-held-but-never-flown.md)

# Personal hangar overview — pagination & server-side sort/filter

## Context & goal

The personal hangar (`GET /hangar`, "Meine Schiffe") lists the calling user's own ships. It
originally fetched the whole hangar in one unbounded `size=1000` response, sorted it client-side with
a rich multi-key comparator (manufacturer → ship type → insurance tier → insurance amount desc →
location → fitted → name), and filtered it in the DOM. As a fleet grows this is wasteful and
silently truncates beyond the fetch cap. This was the personal-hangar tail of the performance-audit
pagination work (the squadron overview is REQ-HANGAR-001, the order lists are REQ-ORDERS-020 /
REQ-REFINERY-019); it was deferred there because, unlike those, the hangar could not paginate without
backend work — the computed insurance-tier ordering is a bucket, not a column, so it cannot be
expressed as a plain `Sort`, and the text filter had to move server-side to span every page.

This spec pins the listing contract after the rework: one server-side page, the rich ordering and the
text filter applied by the backend across the user's whole fleet, and the shared pagination component
from `kernel/fragments/pagination.html`.

Who may see which ships (per-`sub` isolation — `/my-ships` derives the owner from the JWT, never the
URL) is unchanged; see [`security-and-access.md`](security-and-access.md), `HangarService` and the
per-ship gates of `HangarAccessPolicy` (`canSeeShip` / `canEditShip`, REQ-ORG-011).

## Requirements

### REQ-HANGAR-002 — Personal hangar paginates with server-side sort & search

> [!note] Amended 2026-11-14 (REQ-PATCH-033) — „Schiff hinzufügen" starts at the home location
> The add-ship dialog opens with the location of the member's profile setting „Meine Home Location"
> preselected; without one it opens empty as before
> ([REQ-PATCH-033](patch-change.md#req-patch-033--the-home-location-prefills-the-location-of-three-forms)).

The personal hangar MUST fetch one **server-side page** of the caller's ships from
`/api/v1/hangar/my-ships` (`page`/`size`/`search`/`fitted`) instead of the former unbounded `size=1000` pull,
and render the shared pagination component — the `.pagination` page-nav plus the square `.page-btn`
size picker from `kernel/fragments/pagination.html`. It adopts the shared page-size contract
(REQ-INV-013 / REQ-API-005): **page sizes {10, 50, 100} with a default of 50**; a client-supplied
`size` outside that set snaps back to the default before the backend call, and a negative `page`
clamps to 0.

The ordering and the filter MUST be applied by the **backend** so they span the user's whole fleet,
not just the current page — there is no client-side `SHIP_SORT` that would only reorder the rows
already in the DOM:

- The fixed order replays the former comparator verbatim: manufacturer name, ship-type name, the
  computed insurance tier (`LTI` < numeric < unset — a bucket, not a column), insurance amount
  descending within the numeric tier, location name, fitted-first, ship name, and the row id as a
  stable tiebreaker so pages never interleave. The amount key casts `insurance` to an integer, which
  is safe because `Ship.insurance` is `@Pattern`-constrained to `{0, 1–120, LTI}` and the `CASE`
  guards the cast against the three non-numeric cases.
- The optional `search` term filters case-insensitively on ship-type *or* manufacturer name (parity
  with the former client-side filter and the squadron overview, REQ-HANGAR-001); types without a
  manufacturer still match on their own name (LEFT-JOIN semantics). Blank input means "no filter".
- The optional `origin` (`PLEDGE` / `IN_GAME` / `UNKNOWN`) narrows the page and its count to the
  ships of that effective origin (REQ-HANGAR-017); absent means every origin.
- The optional `fitted` flag (`true` / `false`) narrows the page and its count to fitted or unfitted
  ships that count in a readiness; absent means every ship. A ship of a concept type
  (REQ-P4K-081) counts in no readiness, so the segment „Alle · Bereit · Nicht bereit" lists it only
  under „Alle". The page shows „n von m einsatzbereit" for the current search: n is the „Bereit"
  count and m the sum of „Bereit" and „Nicht bereit", so concept ships stay out; the tab count is
  the „Alle" count. Each count the listed page does not carry is read with one single-entry page
  request, never by counting rendered rows. A value other than `true` / `false` in the page's
  `fitted` query lists every ship instead of failing.
- **Concept ships.** A concept ship's row carries its type chip after the title („Konzeptschiff",
  warning; REQ-P4K-081), no production status of its own (REQ-HANGAR-015) and „–" in the status
  cell, titled „Ein Konzeptschiff hat keinen Einsatzstatus."; a type without a P4K GUID that is no
  concept ship keeps „Nicht im Spiel". The ship dialog's type picker offers the holdable types
  (`/api/v1/ship-types?holdable=true`, REQ-P4K-080) in two groups, „Flugbereit" and
  „Nicht flugbereit (immer gepledged)", each concept ship with its status as a suffix
  („Kraken · Konzeptschiff"). With a concept type chosen the dialog shows the hint „<chip> Nicht flugbereit: zählt nirgends mit und kann keinem Einsatz zugeteilt
  werden.", offers no fitted switch and shows the origin fixed on „Gepledged" with „Ein
  Konzeptschiff ist immer gepledged." (REQ-HANGAR-017). The admin member hangar shows the same
  (REQ-HANGAR-011).
- **Loaners.** The page lists the member's loaners with the ships ([REQ-HANGAR-042](hangar-loaners.md#req-hangar-042--a-loaner-shows-in-meine-schiffe-and-the-admin-member-hangar)): a type's
  loaner follows the member's own ships of that type in the fixed order, the optional `kind`
  (`SHIP` / `LOANER`) is the filter „Alle · Schiffe · Loaner" with a count on each of its two
  segments, the origin filter leaves loaners out, and the tab count and „n von m einsatzbereit"
  count a loaner as a ship and follow neither the fitted segment nor the kind filter. A loaner
  its holder hid is left out of the list and of every count, the switch „Ausgeblendete Loaner
  zeigen" lists it dimmed ([REQ-HANGAR-044](hangar-loaners.md#req-hangar-044--a-hidden-loaner-counts-nowhere-and-is-offered-nowhere)).
- `/my-ships` is per-user data and MUST stay **uncached** (never routed through the shared
  `getCached`); only the reference catalogs (ship types, locations, manufacturers) are cached.

Writes (add / edit / delete / import / home-location) re-render the `hangarResults` fragment in place
(REQ-FE-001/005) carrying the active `page`/`size`/`search` from the address bar, so a write never
bounces the user back to page 0 or drops the filter. The home-location and delete-all affordances act
on **all** the caller's ships whatever the list shows, so the dialog names the size of the whole
fleet, and both are disabled only when the hangar is empty. The tab count of „Meine Schiffe" is that
size as well. When it cannot be read, the dialog names no number and both stay enabled. The
home-location write advances every updated ship's `version`, so an edit form opened before it answers
`409`.

A connected application's ship writes (REQ-XCH-017) run through the Hangar's own create, update and
delete (`HangarService`), so the ships they create, change or remove appear in this list exactly
like web writes — same ordering, filter and counts. After the write commits, the member's open
hangar page is told through its live-sync room (`hangar:{member}`, REQ-XCH-013) and refreshes
without a reload.

**Acceptance**

- [ ] `GET /api/v1/hangar/my-ships` honours `page`/`size` and returns page metadata
  (`totalElements`/`totalPages`); the order matches the rich comparator across page boundaries.
- [ ] The optional `search` parameter filters case-insensitively on ship-type or manufacturer name;
  blank means "no filter". The filter spans the whole fleet, not the rows currently rendered.
- [ ] The optional `fitted` parameter narrows the page and `totalElements` to fitted or unfitted
  ships; the readiness counter follows the search, not the fitted segment, and updates in place after
  every swap.
- [x] A concept ship is listed only under „Alle" and counts in neither part of „n von m
  einsatzbereit"; its row shows the type chip and „–"; the dialog offers concept ships in their own
  group with the hint, without the fitted switch and with the origin fixed.
  *`ShipRepositoryPersonalHangarTest`, `HangarConceptShipIntegrationTest`,
  `HangarPagePatternRenderTest`, `MemberHangarPageControllerTest`.*
- [ ] The frontend offers exactly the page sizes 10 / 50 / 100 (shared `pageSizePicker` fragment,
  default 50); any other client-supplied `size` snaps back to the default before the backend call;
  a negative `page` clamps to 0. The size picker hides while the total fits the smallest size.
- [ ] Changing the page size re-enters at page 0, and pagination/page-size links preserve an active
  search term and fitted segment — switching the size never silently drops the filter. The
  pagination controls live **inside** the `hangarResults` AJAX-swap fragment.
- [ ] The page renders distinct empty states for "no ships in hangar" vs. "no match for this search",
  and the filter stays clearable when a search yields nothing.
- [ ] An add / edit / delete / import / home-location write re-renders the table in place keeping the
  active page/size/search.
- [x] Under a search and a place, also one no ship lies at, the home-location dialog, the tab count
  and the state of both menu entries go by the whole fleet. *`HangarLocationFilterMvcTest`,
  `hangar-page.test.mjs`.*

**Enforced by:** `HangarPaginationMvcTest`, `HangarPageControllerMvcTest`, `HangarPagePatternRenderTest`,
`ShipRepositoryPersonalHangarTest`, `HangarControllerTest`, `HangarPaginationE2eTest`,
`testListFilterJs` · **Code:**
`HangarController#getMyShips`, `HangarService#getMyShipsFiltered`,
`ShipRepository#findByOwnerIdFiltered`, `PaginationUtil#createUnsortedPageRequest`,
`HangarPageController#viewHangar`, `frontend/src/main/resources/templates/hangar/hangar.html`,
`frontend/src/main/resources/static/js/kernel/krt-list-filter.js`,
`frontend/src/main/resources/templates/kernel/fragments/pagination.html` · **Issues:** #773 (performance
audit item 10), #772 (orders/refinery pagination).

The page offers the `fitted` filter as the segment „Alle · Bereit · Nicht bereit" beside the search
with the readiness counter „n von m einsatzbereit", and the list is the first tab „Meine Schiffe (n)"
of the one hangar page whose second tab is the unit overview (REQ-HANGAR-001). The import,
„Home-Location für alle setzen" and „Hangar leeren …" sit in the page head (import as a ghost
button, the other two in the ⋯ menu).

### REQ-HANGAR-004 — Every hangar mutation is audited

> [!note] Amended 2026-11-14 (ADR-0383) — a patch change relocates ships and locks them until then
> After a patch change's home-location choice, the member's ships from before the live time take the
> chosen home location with a new `version`; the relocation records `PATCH_CHANGE_RELOCATED` in the
> patch-change trail, not one hangar event per ship
> ([REQ-PATCH-025](patch-change.md#req-patch-025--the-relocation-moves-in-place)). Until the member
> has chosen, an edit, a unit change or a delete of such a ship is refused for the member's exchange
> client with `409 RELOCATION_PENDING`
> ([REQ-PATCH-023](patch-change.md#req-patch-023--the-relocation-lock)); an officer's fitted reset
> leaves such ships fitted, and the unit overview and the admin member hangar mark them
> „Umzug ausstehend".
Every change to a hangar writes exactly one event to the **Hangar** audit area
(`AuditDomain.HANGAR`, REQ-AUDIT-001), whichever channel made it — the web, the app, an admin on
another member's hangar, the file or Fleetview import, the fitted reset of a caller with officer reach (limited to the units it reaches), or a connected
application through the exchange API (REQ-XCH-017), which writes through the same create, update and
delete and is recorded with its client. A run that changed nothing records nothing. The subject is the ship,
labelled by its ship type, never by its free-text name; details hold ids, counts and changed field
names, never values; an edit or a unit change of a loaner carries `loaner=true`, a bulk unit change
over loaners `loaners=n` (REQ-HANGAR-042). Deleting a ship first detaches it from mission units and records
`MISSION_UNIT_UPDATED` in the Missionen area for each; so does the account deletion for the
departing member's ships (REQ-DATA-008).

**Acceptance**

- [x] Create, edit (only with a changed field), delete, empty, import (only when ships were
  created or updated, REQ-HANGAR-015), fitted reset (only when a flag was cleared) and home
  location each record one event.
- [x] An origin change is recorded as an edit with the field name `origin`, never its value; a
  bulk origin change records one `HANGAR_SHIPS_BULK_ORIGIN_CHANGED` summary with counts only
  (REQ-HANGAR-017, -018). *`HangarServiceTest`, `HangarShipOriginIntegrationTest`.*
- [x] An edit that sets a concept type records the origin and the fitted mark the type rule
  changed among its field names (`changed=origin,fitted,shipType`), like any other edit
  (REQ-HANGAR-017). *`HangarConceptShipIntegrationTest`.*
- [x] A deleted ship's mission units are detached and each detachment is recorded.
- [x] The Hangar tab in the admin audit viewer lists, filters, exports and purges the area.
- [x] A connected application's create, update and delete record the same events.
  *`ExchangeShipWriteControllerTest`.*

**Enforced by:** `HangarServiceTest`, `HangarImportServiceTest`, `AuditReportServiceTest`,
`AdminAuditLogPageControllerTest`, `AuditReportProxyControllerTest`, `AuditPdfTitleKeysTest`,
`ExchangeShipWriteControllerTest`, `HangarModuleContractTest`,
`HangarShipOrgUnitChangeIntegrationTest` ·
**Code:** `HangarService`, `HangarImportService`, `AuditEventType.HANGAR_*` · **Issues:** #2098
(epic #2078).

### REQ-HANGAR-009 — The owner changes a ship's org unit afterwards

The owner of a ship MUST be able to change its owning org unit after creation, from the row action
„Einheit ändern" in „Meine Schiffe". The choice is one of the owner's **stampable units** or „Keine Einheit". Stampable units are
active direct memberships of any of the four kinds while the owner holds the stored `KRT Member`
role (REQ-ORG-004). The ship then appears in, or leaves, that unit's hangar overview
(REQ-HANGAR-001/003), and every row of „Meine Schiffe" shows its unit.

The change has its own endpoint, `PUT /api/v1/hangar/ships/{id}/org-unit` with `orgUnitId` (or
`null`) and the ship's `owningOrgUnitVersion`, and its own optimistic counter (ADR-0258): it never
bumps the ship's `version`, and an edit of name, type, insurance, location or fitted never bumps the
counter, so neither 409s nor overwrites the other. Leaving the unit unchanged writes nothing and
records nothing, even when the stored unit is one the owner has since left; the dialog then offers
that unit as the current choice instead of silently clearing it. A change records `HANGAR_SHIP_ORG_UNIT_CHANGED` (REQ-HANGAR-004) with `from` and
`to` as `kind:id` or `none`, no names. A connected application changes the unit under the same
rules through an `upsert` with `orgUnit` (REQ-XCH-017), audited with its client.

The table swaps in place and the owner's other open hangar pages refresh through the live-sync room
`hangar:{owner}` (REQ-FE-001/010). After the commit the backend announces the move to the unit-tab
rooms of the old and the new unit (`hangar-unit:{orgUnitId}`) and to the all-units room
(`hangar-units`), so every open unit overview adds or drops the ship in place (REQ-HANGAR-013,
ADR-0260). The create dialog keeps the „Zuordnen zu" picker; the edit dialog does not show it.

**Acceptance**

- [x] A ship without a unit is assigned to one of the owner's units from the row action and shows
  it in place; „Keine Einheit" removes it again.
- [x] Another member's ship → 403; a target outside the owner's stampable units → 400; a stale
  or missing `owningOrgUnitVersion` → 409 / 400.
- [x] A field edit with the old ship `version` succeeds after a unit change and keeps the unit, and
  a unit change with the old counter succeeds after a field edit; an edit flushed from a stale
  entity never overwrites a concurrent unit change.
- [x] An unchanged unit writes nothing and records no audit event.
- [x] A change is audited with `from` / `to` as `kind:id` or `none`; the Hangar filter of the audit
  viewer lists it in DE and EN.
- [x] The edit dialog hides the unit picker; the create dialog keeps it.

**Enforced by:** `HangarShipOrgUnitChangeIntegrationTest`, `HangarWriteAjaxControllerTest`,
`HangarBackendClientTest`, `HangarPagePatternRenderTest` · **Code:**
`HangarController#changeMyShipOrgUnit`, `HangarShipOrgUnitService#changeShipOrgUnit`,
`ShipRepository#changeOwningOrgUnitIfVersionMatches`,
`OrgUnitStampingService#resolveOwnerMembershipTarget`,
`HangarShipOrgUnitProxyController`, `hangar/hangar.html`, `hangar/hangar.js` ·
**Issues:** #2596 (epic #2595, #2581).

### REQ-HANGAR-010 — The owner changes the org unit of several ships at once

The owner MUST be able to select several ships in „Meine Schiffe" and move them to one of their
stampable units, or to „Keine Einheit", in one action (REQ-HANGAR-009 for the single ship). This
is the repair after a connected application created many ships without a unit.

- **Selection bar.** Each row has a checkbox, the list head a box that selects the shown page. While
  anything is selected, a sticky bar below the list shows the count, „Auswahl aufheben" and „Einheit
  ändern" (design system: the sticky form-actions bar, ghost / outline buttons, one CTA in the
  dialog). The selection holds only ships the list shows: a filter, page change or peer refresh drops
  the others.
- **Dialog.** The „Einheit ändern" dialog of REQ-HANGAR-009 names the number of selected ships and is
  preset to their unit when they all share one (a unit the owner has since left included), otherwise
  to „Keine Einheit".
- **Endpoint.** `POST /api/v1/hangar/ships/bulk-org-unit` with `shipIds` (1 – 1000) and `orgUnitId`
  (or `null`) answers the `changed` and `skipped` counts. The ships are locked pessimistically in
  ascending id order and carry no counters, like REQ-INV-036 / REQ-INV-052, so two bulk actions over
  overlapping selections queue instead of deadlocking. Every moved ship's `owningOrgUnitVersion`
  goes up (ADR-0258), so a single-ship dialog opened before the bulk action 409s.
- **Refusal as a whole.** An unknown ship → 404, another member's ship → 403, a target outside the
  owner's stampable units → 400; nothing changes. Ships already in the target are skipped and
  counted; a selection already wholly in the target writes nothing, records nothing and validates no
  target.
- **Audit.** One `HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED` summary (REQ-HANGAR-004) with `changed`,
  `skipped`, `from` (the distinct previous units, `kind:id` or `none`, comma-separated) and `to`; no
  names, no per-ship events.
- **Live update.** The list swaps in place, the bar hides, a toast names the counts, and the owner's
  other open hangar pages refresh through `hangar:{owner}` (REQ-FE-001/010). The open unit overviews
  of every unit a ship left or joined refresh in place, as in REQ-HANGAR-009 (REQ-HANGAR-013).

**Acceptance**

- [x] Selected ships move to a unit and back to „Keine Einheit" in one request each, in place.
- [x] A selection with a foreign or unknown ship is refused as a whole and changes nothing.
- [x] Ships already in the target are skipped; one summary event records the counts and from / to.
- [x] Two concurrent bulk actions over overlapping selections in opposite orders both finish.
- [x] A bulk change makes a stale single-ship change 409.

**Enforced by:** `HangarShipBulkOrgUnitChangeIntegrationTest`,
`HangarShipBulkOrgUnitConcurrencyIntegrationTest`, `HangarWriteAjaxControllerTest`,
`HangarBackendClientTest`, `HangarPagePatternRenderTest`, `HangarBulkUnitE2eTest` · **Code:**
`HangarController#bulkChangeMyShipsOrgUnit`, `HangarShipOrgUnitService#bulkChangeShipOrgUnit`,
`ShipRepository#lockAllByIdOrderById`, `HangarShipOrgUnitProxyController`, `hangar/hangar.html`,
`hangar/hangar.js` · **Issues:** #2599 (epic #2595, #2581).

### REQ-HANGAR-011 — An admin keeps a member's hangar on its own page

> [!note] Amended 2026-11-30 — the search of „Meine Schiffe"
> The list carries the ship-type / manufacturer search of „Meine Schiffe" (REQ-HANGAR-002) beside
> the kind filter, with the same box, pause and in-place swap.

An admin MUST be able to list, add, edit and delete the ships of one member on
`/admin/members/{id}/hangar`, through the admin endpoints of REQ-HANGAR-008
(`/api/v1/hangar/admin/users/{userId}/ships`), so the member is told about each change.

- **Access.** The page and its writes are `ROLE_ADMIN` only (frontend class gate, backend
  `hasRole('ADMIN')`); anyone else gets 403. The member edit page links to it in its page head, and
  only for an admin.
- **List.** The member's ships and loaners in the fixed order of „Meine Schiffe" (REQ-HANGAR-002,
  REQ-HANGAR-042), paginated (10 / 50 / 100), with the same columns and rows; the unit changes
  through its own action (REQ-HANGAR-012). A hint says that every change notifies the member, and
  every success toast says so too.
- **Search.** The toolbar carries the search of „Meine Schiffe" (REQ-HANGAR-002) before the kind
  filter: the same box and placeholder, `search` on `GET /api/v1/hangar/admin/users/{userId}/ships`
  filtering case-insensitively on ship-type or manufacturer name across the whole hangar, a swap
  in place 300 ms after the last keystroke, and the one script both pages share
  (`kernel/krt-list-filter.js`). The page count and the kind counts follow the search, the
  hidden-loaner count does not; paging, the size picker and the live re-pull keep it. An empty list
  under any active filter — the search, the kind filter or the switch „Ausgeblendete Loaner zeigen"
  — shows „Keine Treffer für diese Suche." with „Filter zurücksetzen", which clears the toolbar in
  place; both pages decide it from the same filter state (`HangarListFilter#active`).
- **Writes.** Add, edit and delete use the ship dialog of „Meine Schiffe" (design system: one CTA in
  the page head and one in the dialog, icon-only edit per row, quiet-danger delete behind a danger
  confirm). An added ship takes the unit picked from the member's stampable units; with more than
  one, the pick is required and starts empty, never preset from the admin's own active unit.
  Without a pick the backend stamps the member's only stampable unit — a direct membership on an
  active unit, while the member holds the stored role `KRT Member` (REQ-ORG-032) —, refuses a member
  with several (`400 OWNER_ORG_UNIT_REQUIRED`) and leaves the ship without a unit for a member with
  none; the admin's own pin never decides it. An edit echoes the ship's `version` and never changes
  the unit; a stale version is a 409 with the conflict dialog.
- **Live update.** Every write swaps the list and the count in place (REQ-FE-001) and tells the
  member's open „Meine Schiffe" pages through `hangar:{memberId}`; the page listens on the same room
  and re-pulls its list when the member, another admin or a connected application changes the hangar
  (REQ-FE-015, ADR-0260).
- **Loadouts** (specified, not implemented). Each ship shows the number of its loadouts and the active
  one; an admin reads all of them without notes and can delete one (REQ-LOADOUT-036).

**Acceptance**

- [x] An admin reaches the page from the member edit page; a non-admin gets 403 on the page and its
  writes.
- [x] Add, edit and delete go to the member's admin paths and update the list in place.
- [x] An edit carries the version and no unit; an add carries the picked unit and no version.
- [x] The backend takes the added ship's unit from the member's stampable units only: a pick
  outside them is a `400`; without a pick the member's only stampable unit is stamped, several need
  a pick, and none — a member without `KRT Member` included — leaves the ship without a unit; the
  admin's own active unit never decides it.
- [x] The search narrows the list, the page count and the kind counts, stays in the paging links
  and survives a live re-pull; it filters a pause after the last keystroke and in place, and a
  search without a match offers to clear the filter.
- [x] An empty list under the switch „Ausgeblendete Loaner zeigen" offers to clear the filter, as on
  „Meine Schiffe".

**Enforced by:** `MemberHangarPageControllerTest`, `HangarListFilterTest`,
`HangarBackendClientTest`, `HangarControllerTest`, `testListFilterJs`, `MemberHangarE2eTest`,
`MemberEditPageRenderTest`, `RouteGateSnapshotTest`, `HangarIntegrationTest`,
`HangarNoticeIntegrationTest`, `HangarServiceTest`, `ScopeKernelTest`
(`resolveOrgUnitForAdminOnBehalf_*`), `OrgUnitStampingStampableUnitsTest` · **Code:**
`MemberHangarPageController`, `HangarListFilter`,
`HangarBackendClient`, `HangarController#getUserShips`,
`OrgUnitStampingService#resolveOrgUnitForAdminOnBehalf`, `hangar/member-hangar.html`,
`hangar/member-hangar.js`, `kernel/krt-list-filter.js`, `identity/member-edit.html` ·
**Issues:** #2597 (epic #2595, #2581), #3848.

### REQ-HANGAR-012 — An admin changes the org unit of a member's ships

An admin MUST be able to change the owning org unit of a member's ships on the admin member hangar
(REQ-HANGAR-011), singly from the row action and in bulk from a selection bar, with the rules of
REQ-HANGAR-009 and REQ-HANGAR-010 applied to the **member**.

- **Targets.** The member's stampable units (all four kinds) or „Keine Einheit", never the
  admin's own: a unit only the admin belongs to is a 400. The dialog offers the member's units, and a
  unit the member has since left as the current choice.
- **Endpoints.** `PUT /api/v1/hangar/admin/users/{userId}/ships/{shipId}/org-unit` (`orgUnitId`,
  `owningOrgUnitVersion`; one conditional update on the ship's own counter, ADR-0258) and
  `POST /api/v1/hangar/admin/users/{userId}/ships/bulk-org-unit` (`shipIds` 1 – 1000, `orgUnitId`;
  pessimistic locks in ascending id order, `changed` / `skipped` counts). Both are
  `hasRole('ADMIN')`; anyone else gets 403. A ship of another member under the member's path is a
  403, an unknown ship in a selection a 404, a stale counter a 409. An unchanged unit writes,
  records and announces nothing.
- **Audit.** The events of REQ-HANGAR-009 / -010 with the admin as actor and the member as target
  user; the single event's subject is the ship. No names, no free text.
- **Notice.** The member hears one notice per action, after the commit: `HANGAR_CHANGED_BY_ADMIN`
  with `changeCode` `ORG_UNIT_CHANGED` and the ship type when one ship moved, and one summary
  `HANGAR_SHIPS_ORG_UNIT_CHANGED_BY_ADMIN` with the count when several did (seeded rule, V291,
  `EVENT_RECIPIENT`, actor excluded; [`hangar-notifications.md`](hangar-notifications.md)
  REQ-HANGAR-008). An admin acting on their own ships hears nothing.
- **UI.** The page gets the row action, the checkboxes, the sticky selection bar and the „Einheit
  ändern" dialog of „Meine Schiffe" (design system: icon-only row action, ghost / outline bar
  buttons, one CTA in the dialog, the conflict dialog on a 409). Every change swaps the list in place
  and clears the selection; a toast names the counts (REQ-FE-001). The member's open hangar pages
  and the affected unit overviews follow through live sync (REQ-HANGAR-011, REQ-HANGAR-013).

**Acceptance**

- [x] An admin moves one ship and several ships of a member; the admin page updates in place.
- [x] A target outside the member's stampable units → 400, even when the admin belongs to it.
- [x] A non-admin calling the admin endpoints → 403.
- [x] The member receives one notice per single or bulk change; an admin acting on their own ships
  hears nothing.
- [x] Audit events record the admin as actor and the member's ship(s) as subject, no free text.

**Enforced by:** `HangarShipAdminOrgUnitChangeIntegrationTest`, `HangarNoticeIntegrationTest`,
`SeededNotificationRulesIntegrationTest`, `MemberHangarPageControllerTest`,
`HangarBackendClientTest`, `NotificationPageControllerTest`, `MemberHangarE2eTest` · **Code:**
`HangarController#changeUserShipOrgUnit`, `#bulkChangeUserShipsOrgUnit`,
`HangarShipOrgUnitService#changeShipOrgUnitByAdmin`, `#bulkChangeShipOrgUnitByAdmin`,
`HangarNotices`,
`MemberHangarShipProxyController`, `hangar/member-hangar.html`, `hangar/member-hangar.js`,
`V291__seed_admin_ship_org_unit_notification_rule.sql` · **Issues:** #2601 (epic #2595, #2581).

### REQ-HANGAR-014 — An import never fails on the member's org units

„Schiffsliste importieren" offers no unit picker, so the import MUST NOT refuse a member who belongs
to several org units. The ships it creates go to the active org unit of the sidebar (the honoured
pin of REQ-ORG-032) when it is one of the member's stampable units, else to the member's only
stampable unit, else to no unit; the member assigns them afterwards with „Einheit ändern"
(REQ-HANGAR-009 / -010). The stampable units are the member's direct memberships on active units,
and none while the member lacks the stored role `KRT Member` (REQ-ORG-032). This is the rule of a
connected application's create (REQ-XCH-017) plus the pin, and an exception to REQ-ORG-017's „pin,
else choose", which needs a picker the import does not have.

**Acceptance**

- [x] A member of several units with „Alle meine Org-Einheiten" active imports successfully; the
  ships carry no unit.
- [x] With an active org unit among the member's stampable units, the ships carry that unit.
- [x] A member of exactly one unit, or of none, imports as before.
- [x] A deactivated unit is no stampable unit, and a member without `KRT Member` imports ships
  without a unit (`OrgUnitStampingStampableUnitsTest`).

**Enforced by:** `ScopeKernelTest` (`resolveOrgUnitForImport_*`),
`HangarImportIntegrationTest#importFleetview_memberOfSeveralUnitsWithoutPin_importsShipsWithoutUnit`,
`HangarImportServiceTest`, `OrgUnitStampingStampableUnitsTest` · **Code:**
`OrgUnitStampingService#resolveOrgUnitForImport`, `HangarImportService#importShips`.
### REQ-HANGAR-015 — The Hangar Extension export imports pledge data

„Schiffsliste importieren" MUST also accept the two exports of the browser extension „Star Citizen:
Hangar Extension": the fleet JSON (`my-fleet-*.json`) and the hangar CSV (`my-hangar-*.csv`). The
format is detected from the payload, like the other formats (REQ-HANGAR-014 keeps the unit rule).

- **Ships only.** Only ship types go into the hangar. From the JSON every record is a ship; from the
  CSV only the rows whose `Content Type` is `Ship` or `Included Ship`. Skins, equipment,
  components, hangar decorations, credits, coupons, insurance rows and rows without a type are
  dropped silently; an `Insurance` row only lends its insurance to the ships of the same pledge. A
  ship row that matches no ship type is listed under „Nicht erkannt", as for every format. A CSV
  name is matched without its leading manufacturer word first („Mirai Fury LX" as „Fury LX"), so
  the prefix does not make a model ambiguous with its shorter siblings, then in full.
- **No production status per ship.** The JSON's `status` is not read, and a ship stores no
  production status of its own: whether a ship is flight ready comes from its type alone
  (REQ-P4K-081, ADR-0420). „Meine Schiffe", the admin member hangar and the mission views show the
  type's chip („Konzeptschiff" or „Nicht im Spiel") and no status per ship; a concept ship cannot
  be assigned to a unit, so the mission views carry none.
- **Pledge data.** From the CSV, `Pledge ID`, `Pledge Date` (`October 15, 2026` or ISO),
  `Pledge Cost` (amount and currency, `15,000.00 USD`), `Meltable` and `Giftable` (`yes` / `no`)
  are stored per ship when present and readable; an unreadable value stores nothing instead of
  failing the import. The cost is the price of the whole pledge, shared by every ship in it. The
  row shows „Pledge #id · date · cost · schmelzbar / nicht schmelzbar · verschenkbar / nicht
  verschenkbar".
- **Insurance.** `LTI` and „Lifetime Insurance" become `LTI`, `<n>MI` and „<n> Month Insurance"
  become `n` months (0 – 120); a ship without readable insurance gets the default `0`. Each
  created ship takes its own entry's insurance.
- **Matching instead of duplicating.** Per ship type each upload entry is matched to one ship
  already in the hangar — first a ship with the same pledge id, then a ship without a pledge id
  (preferring one with the same insurance); only entries left over create ships. A ship whose
  origin is `IN_GAME` is never matched (REQ-HANGAR-017): a member who owns a pledged and an
  in-game ship of one type never sees the in-game one turned into a pledge. A loaner is never
  matched either, and the member's loaners follow the import at its end (REQ-HANGAR-036). A
  matched ship
  takes the entry's pledge data and keeps everything else (name, insurance, location, fitted,
  unit). So JSON then CSV, or the same file twice, never duplicates ships; ships missing from the
  upload are never deleted. The other formats follow the same matching and carry no pledge data.
  The importer's ships are locked in ascending id order for the run.
- **Concept ships.** Every format adds a holdable concept ship (REQ-P4K-080, REQ-P4K-081) through
  the name stages of REQ-HANGAR-019, created like any other ship: locked to `PLEDGE` and not fitted.
  The catalogue alone marks a concept ship; no cap beyond the entry limit applies to them.
- **Possible loaners (CCU Game Fleetview only).** After resolving names, the import sets aside at
  most one entry of each *possible loaner type*, preferring one without a name of its own, then
  matches and creates the rest as above. The possible loaner types are CCU Game's reading of the
  applied loaner matrix revision restricted to the file's own types: the loaner types of every
  resolved pair whose ship type the file lists (`PossibleLoanerTypes`, the same function as
  `possibleLoaners` of the matrix route, REQ-HANGAR-032), whatever the grant rule (REQ-HANGAR-034)
  and the pair overrides say, so a Mustang Alpha beside an Arena Commander ship counts too. CCU
  Game's hard-coded pairs (Carrack → URSA Rover and the like) are not copied; what they add imports
  as an own ship. A possible loaner creates nothing in the first run; the member may import it as
  an own ship with the choice of REQ-HANGAR-019. Nothing is remembered, so every run proposes
  afresh. No other format is recognised: Fleetyards lists loaners only when the member shows them.
- **Possible former loaners.** A candidate is an own ship (not `LOANER`, not `IN_GAME`) an import
  locked to `PLEDGE` that carries no pledge id and that no entry of the upload matched, of a type
  the upload set aside a possible loaner of, or of a loaner type the import's own reconcile
  (REQ-HANGAR-036) gave the member. The result dialog lists the run's candidates for every format;
  nothing is deleted automatically, and the member deletes one with the ordinary ship delete. Every
  other reconcile trigger tells the member instead (REQ-HANGAR-043).
- **Origin.** Every format reads only pledged ships, so every ship an import creates or matches is
  locked to the origin `PLEDGE` (REQ-HANGAR-017); a newly locked matched ship counts as updated.
- **Locking.** Pledge and origin-lock columns are written only by the import and lie outside the
  ship's `version` (ADR-0295): an import never 409s a concurrent edit, and an edit never
  overwrites imported data.
- **Privacy.** Pledge data are the owner's purchase data. They leave the backend only on the
  owner's own hangar endpoints (`/my-ships`, the owner's add / edit / unit change) and on the
  admin member hangar; every other `ShipDto` carries `pledge = null`, and a mission's
  ship has no such field (REQ-SEC-040).
- **Schema.** `V463` drops the column `ship.production_status` and its check: a JSON imported
  before it keeps its ships and pledge data, and the status it stored is gone. Before that
  release, the owner reads the concept-ship override candidates from the column
  ([`RELEASE_1.27.4_PRODUCTION_RUNBOOK.md`](../archive/RELEASE_1.27.4_PRODUCTION_RUNBOOK.md)).
- **Import dialog.** „Schiffsliste importieren" opens a dialog before the file is chosen. Its help
  block „Exporteinstellungen" names the export settings: CCU Game with „Apply: Saved CCU Chains"
  off, Fleetyards with „Loaner: Ausblenden", and that CCU Game lists loaners as ships, which the
  Basetool recognises and asks about.
- **Result.** The result dialog shows „Importiert", „Aktualisiert", „Nicht erkannt", „Nicht
  eindeutig" (REQ-HANGAR-019) and „Bereits im Hangar"; a possible loaner counts in none of them.
  A Fleetview run with possible loaners adds the figure „Mögliche Loaner (nicht importiert)" and
  the section „Mögliche Loaner"; a run whose reconcile added loaners shows the line „Neue Loaner
  durch diesen Import: …" with their types; a run with candidates shows the section „Im Hangar,
  vermutlich frühere Loaner", one tile per ship with name, type, location and unit and „Löschen"
  (the delete confirmation, the gap notice of REQ-HANGAR-006, the live update). The list refreshes
  in place when ships were created, updated or deleted. The audit event `HANGAR_IMPORTED`
  (REQ-HANGAR-004) is recorded when ships were created or updated, with the counts `created`,
  `updated`, `alreadyPresent`, `unmatched`, `ambiguous`, `possibleLoaners` (set aside),
  `possibleLoanersOwned` (chosen as own ships), `formerLoaners` (candidates listed) and
  `loanersAdded`, never pledge values or names. No metric counts possible loaners.

**Rationale.** Only two of the six formats can carry loaners: CCU Game's Fleetview export by
default, and the Fleetyards export when the member set its hangar filter „Loaner" to show them.
HangarXPLOR, StarJump / Hangar Link and the Hangar Extension read the RSI pledges page and carry
none. Neither of the two marks a loaner (CCU Game writes `type: "ship"` for every entry, Fleetyards'
schema has no loaner field), both list one entry per loaner type and never dedupe a loaner against
an own ship of the same type, so an own Mole plus the Mole loaner are two entries. Setting aside one
entry per type keeps the own one; asking instead of guessing keeps a real ship from being lost.
CCU Game's default export also applies saved CCU chains, listing chain targets as ships; nothing in
the file tells them apart, so the help block is the only remedy. An upload crafted to pass ships
off as loaners only keeps ships out of the member's own hangar: loaners come only from the grant
rule, and the import never matches or writes one.

**Acceptance**

- [x] The JSON creates one ship per record with its insurance; the CSV creates one ship per
  `Ship` / `Included Ship` row with its pledge data, and nothing for the other rows.
- [x] A re-import, and the CSV after the JSON, creates no ship and fills the existing ones; a
  re-import that changes nothing records no event.
- [x] A JSON's `status` is not read: a re-import with another `status` updates nothing, and no
  ship DTO carries a production status. *`HangarImportIntegrationTest#importHangarExtension_jsonStatus_isNotReadAndTheShipCarriesNone`,
  `HangarImportServiceTest#importShips_hangarExtensionJson_importedShip_aChangedStatusUpdatesNothing`.*
- [x] An imported concept ship shows its type's chip and no status of its own.
  *`HangarPagePatternRenderTest#rendersTheImportedPledgeAndOnlyTheTypeChip`.*
- [x] `V463` drops `ship.production_status` and its check and keeps the pledge columns.
  *`V463DropShipProductionStatusMigrationTest`.*
- [x] Pledge data appear on „Meine Schiffe" and the admin member hangar, never in a mission.
- [x] An import does not change a ship's `version`.
- [x] An import creates ships locked to `PLEDGE`, locks the ships it matches without moving their
  `version`, and never matches an `IN_GAME` ship. *`HangarImportServiceTest`
  (`importShips_createdShipsArePledgedAndLocked`, `…_matchedShipOfUnknownOrigin_…`,
  `…_neverMatchesAShipBoughtInGame`), `HangarShipOriginIntegrationTest`.*
- [x] An import adds a holdable concept ship, locked to `PLEDGE` and not fitted.
  *`HangarConceptShipIntegrationTest`.*
- [x] A Fleetview file with several entries of a possible loaner type sets aside one of them,
  preferring one without a name, and creates the rest; a possible loaner of a flight-ready row
  counts too, and nothing else counts it. *`HangarImportLoanersIntegrationTest`,
  `PossibleLoanerEntriesTest`.*
- [x] The candidates of both conditions are listed, never a ship added by hand, one with a pledge
  id or one an entry matched; the import itself sends no former-loaner notice.
  *`HangarImportLoanersIntegrationTest`.*
- [x] The import dialog shows the help block, and the result dialog renders the figure, the line
  and the two sections. *`HangarPagePatternRenderTest`.*
- [x] In the browser, a Fleetview file of a concept ship and its loaner imports the ship, names the
  loaner the reconcile added and lists the loaner under „Mögliche Loaner" preset to „Als Loaner
  überspringen"; the skip leaves the entry out, the next run of the file proposes it again, and
  „Auswahl importieren" imports it as an own ship in place while the run finds the ship the first
  one created. *`HangarImportLoanerChoiceE2eTest` (UC-48).*
- [x] An upload that is not JSON, or holds a record of the wrong shape, is refused as unparseable
  (`400`) and logged by class, position and property path, never with its content (REQ-OBS-001).
  *`FleetExportParserTest`.*

**Enforced by:** `HangarImportServiceTest` (`importShips_hangarExtension*`),
`HangarExtensionCsvParserTest`, `FleetExportParserTest`,
`HangarImportIntegrationTest#importHangarExtension_jsonThenCsv_fillsTheSameShipsWithoutDuplicates`,
`HangarImportLoanersIntegrationTest`, `PossibleLoanerEntriesTest`,
`ShipMapperTest`, `MissionPeerRedactorTest`, `HangarControllerTest`, `HangarPagePatternRenderTest`,
`HangarImportLoanerChoiceE2eTest` · **Code:** `FleetExportParser`, `FleetExportFormat`, `HangarExtensionCsvParser`,
`HangarImportService#importShips`, `ImportLoaners`, `PossibleLoanerEntries`, `FormerLoaners`,
`catalogue/api/PossibleLoanerTypes`, `hangar/hangar-import.js`,
`ShipRepository#lockAllOwnedByOrderById`, `ShipMapper#toOwnerDto`,
`V309__add_ship_pledge_and_production_status.sql`, `V463__drop_ship_production_status.sql`,
`hangar/fragments/ship-meta.html`, `hangar/fragments/ship-row.html`.

### REQ-HANGAR-016 — The readiness of the own hangar is served as one summary

`GET /api/v1/hangar/my-ships/readiness` returns `{ total, fitted }` for the calling member: the ships
they own that count in a readiness and how many of those are fitted („einsatzbereit"). It is the
read of the dashboard's „Hangar-Bereitschaft" widget (REQ-UI-034), which would otherwise page the
whole hangar.

- **Own ships only.** The owner comes from the JWT, never from the URL (as `/my-ships`); the counts
  come from one aggregate statement, and a member without ships reads `0` / `0`.
- **Concept ships.** A ship of a concept type (REQ-P4K-081) counts in neither figure and carries
  no fitted mark: every hangar write stores it unfitted (`ShipRepository#COUNTS_FOR_READINESS`).
- **Loaners.** A loaner counts as a ship: in the total, and as fitted while its mark is set
  (REQ-HANGAR-042).
- **Gate.** Any authenticated caller, like `/my-ships`: no hangar permission is needed.
- **Not cached.** The response is personal data and is served `no-store` with the rest of
  `/api/v1/hangar/**` (REQ-SEC-031).

**Acceptance**

- [x] The counts cover exactly the caller's ships; another member's ships never count.
- [x] A concept ship counts in neither figure. *`ShipRepositoryPersonalHangarTest`,
  `HangarConceptShipIntegrationTest`.*
- [x] A caller holding only `ROLE_KRT_MEMBER` (no hangar permission) is admitted.

**Enforced by:** `ShipRepositoryPersonalHangarTest` (`readinessOf_*`), `HangarServiceTest`
(`getMyReadiness_*`), `HangarControllerTest` (`getMyReadiness_*`), `HangarUserEndpointsSecurityTest`
(`testMyReadiness_*`), `DashboardSummaryWidgetsMvcTest` · **Code:** `HangarController#getMyReadiness`,
`HangarService#getMyReadiness`, `ShipRepository#readinessOf`, `ShipReadinessDto` · **Related:**
REQ-HANGAR-002, REQ-UI-034

### REQ-HANGAR-017 — Every ship is pledged, bought in-game or of unknown origin

Every ship MUST carry an origin: `PLEDGE` (bought on the RSI website), `IN_GAME` (bought with
in-game currency) or `UNKNOWN`. A patch wipe removes only unlocked `IN_GAME` ships created before
its live time, through the ordinary deletion path, and treats `UNKNOWN` like `PLEDGE`
([REQ-PATCH-015](patch-change.md#req-patch-015--in-game-ships-go-through-the-ordinary-deletion-path)).
Decisions #3250 and #3255; [ADR-0386](../adr/0386-the-coarse-ship-origin-is-exchanged.md).

- **Version.** The origin is part of the ship's `version`: an origin change is an ordinary edit, and
  a concurrent edit with the old `version` gets the 409 conflict dialog.
- **Lock.** A ship from any file import (REQ-HANGAR-015), or with a pledge id, is locked to
  `PLEDGE`: it reads `PLEDGE` everywhere, whatever origin it stores, and nobody can change it. The
  lock is a column of its own, written only by the import and outside the `version` (ADR-0295), so
  an import never 409s an edit. An edit naming another origin than `PLEDGE` for a locked ship is a
  `400`.
- **Concept types.** A ship of a concept type (REQ-P4K-081) is always `PLEDGE`, by the type rule
  of `ShipOriginRules` and without the lock (ADR-0420): a create or an edit stores `PLEDGE` and
  refuses another origin with `400`, also from a connected application and also when the edit
  retypes the ship to a concept type. `originLocked` stays as it is, so a ship retyped away from a
  concept type keeps `PLEDGE` and its origin is editable again. Every hangar write stores such a
  ship without a fitted mark (REQ-HANGAR-016). When a ship's type becomes a concept ship, the
  system sets a stored `IN_GAME` or `UNKNOWN` origin to `PLEDGE` and clears the fitted mark, also
  without the lock (REQ-P4K-081, REQ-HANGAR-030).
- **Loaners.** A fourth origin, `LOANER`, marks a loaner the system keeps from the member's ships
  ([REQ-HANGAR-035](hangar-loaners.md#req-hangar-035--a-loaner-is-a-ship-row-only-the-system-writes-into-existence)).
  Only the reconciler sets it, and it never changes: no create or edit, from the web, the admin
  member hangar or a connected application, names it (`400`), a loaner's edit names no origin
  (`400 HANGAR_LOANER_WRITE_REFUSED`), and `ShipOrigin#isChoice` excludes it. The patch wipe, the
  origin filter and the unknown-origin hint leave loaners out, and the bulk origin marks
  (REQ-HANGAR-018) skip them and count them as skipped.
- **Starting values.** `V418` starts every ship that held a pledge id or an imported production
  status as locked `PLEDGE` — only the Hangar Extension import set those — and every other ship as
  `UNKNOWN`; a later re-import locks the imported ones.
- **Create.** The add dialog of „Meine Schiffe" and of the admin member hangar requires a choice
  between „Gepledged" and „Ingame gekauft", with none preset; the frontend proxies refuse an add
  without one (`422 VALIDATION`) and the backend's web and admin create refuse it with `400`. A
  connected application's create without one stores `UNKNOWN` (REQ-XCH-057).
- **Edit.** The edit dialog shows the origin; a locked ship shows „Gepledged" fixed with a hint, an
  `UNKNOWN` one no choice. An edit without an origin keeps the stored one. The change is audited as
  `HANGAR_SHIP_UPDATED` with the field name `origin` and never the value, which counts as purchase
  data (REQ-HANGAR-004).
- **Visibility.** The origin is private like the pledge data: `ShipMapper#toOwnerDto` carries it
  as `origin {value, locked}` on the owner's hangar endpoints and the admin member hangar; the unit
  overview, `/ships`, the mission views and the mission peer redaction never do. Each row of
  „Meine Schiffe" and the admin member hangar shows it as a chip under the ship name: „Gepledged"
  (primary), „Ingame gekauft" (warning), „Herkunft unbekannt" (muted), and „Loaner" (info) on a
  loaner's row (REQ-HANGAR-042).
- **Hint and filter.** „Meine Schiffe" shows a hint with the number of the caller's ships of
  unknown origin (one single-entry read of `/my-ships?origin=UNKNOWN`, whole fleet) while it is
  above zero, and the switch „Herkunft unbekannt" in the toolbar, which filters the list in place
  through `/my-ships?origin=UNKNOWN` (REQ-HANGAR-002) and survives paging. There is no gate and no
  login prompt. The hint follows every in-place swap.

**Acceptance**

- [x] A web or admin create without `PLEDGE` or `IN_GAME` is refused; a client's create without an
  origin stores `UNKNOWN`. *`HangarServiceTest`, `HangarShipOriginIntegrationTest`,
  `HangarWriteAjaxControllerTest`, `MemberHangarPageControllerTest`.*
- [x] An origin edit moves the `version`, so a stale edit 409s; an edit without an origin keeps
  it; a locked ship refuses another origin. *`HangarShipOriginIntegrationTest`, `HangarServiceTest`.*
- [x] The owner DTO carries the effective origin and the lock; every other DTO carries none.
  *`ShipMapperTest`, `MissionPeerRedactorTest`.*
- [x] `V418` starts imported ships as locked `PLEDGE` and the rest as `UNKNOWN`.
  *`V418ShipOriginMigrationTest`.*
- [x] A ship of a concept type is created and edited as `PLEDGE` and unfitted, refuses another
  origin, and keeps `PLEDGE`, editable again, once retyped away. *`HangarConceptShipIntegrationTest`.*
- [x] The origin filter reads the effective origin; the page shows the chip, the hint with the
  count, the filter switch and the dialog choice. *`ShipRepositoryPersonalHangarTest`,
  `HangarPagePatternRenderTest`.*

**Enforced by:** `HangarServiceTest`, `HangarShipOriginIntegrationTest`, `V418ShipOriginMigrationTest`, `ShipMapperTest`,
`MissionPeerRedactorTest`, `ShipRepositoryPersonalHangarTest`, `HangarControllerTest`,
`HangarWriteAjaxControllerTest`, `MemberHangarPageControllerTest`, `HangarPagePatternRenderTest`,
`HangarBackendClientTest` · **Code:** `ShipOrigin`, `Ship#effectiveOrigin`, `ShipOriginRules`,
`HangarService#addShip`, `#updateShip`, `ShipRepository#findByOwnerIdFiltered`,
`ShipMapper#toOwnerDto`, `V418__add_ship_origin.sql`, `HangarPageController#viewHangar`,
`hangar/hangar.html`, `hangar/member-hangar.html`, `hangar/fragments/ship-origin-field.html`,
`hangar/fragments/ship-meta.html`, `hangar/ship-origin.js` · **Issues:** #3329 (epic #3328),
decisions #3250 and #3255

### REQ-HANGAR-018 — Owners and admins mark several ships as pledged or bought in-game at once

The owner MUST be able to mark a selection of „Meine Schiffe" as pledged or bought in-game in one
action, and an admin a selection of a member's ships on the admin member hangar (REQ-HANGAR-011),
with the selection bar of REQ-HANGAR-010 / -012.

- **Selection bar.** Beside „Einheit ändern" the bar offers „Als gepledged markieren" and „Als
  ingame gekauft markieren" (design system: outline buttons in the sticky bar). Each acts at once,
  without a dialog, since marking again undoes it.
- **Endpoints.** `POST /api/v1/hangar/ships/bulk-origin` (owner, `HANGAR_ACCESS` like the bulk unit
  change) and `POST /api/v1/hangar/admin/users/{userId}/ships/bulk-origin` (`hasRole('ADMIN')`) with
  `shipIds` (1 – 1000) and `origin` (`PLEDGE` or `IN_GAME`) answer the `changed` and `skipped`
  counts. The frontend proxies `/hangar/bulk-origin` and `/admin/members/{userId}/hangar/bulk-origin`
  refuse an empty selection or another origin with `422 VALIDATION`.
- **Locks.** The ships are locked pessimistically in ascending id order, as in REQ-HANGAR-010, and
  checked before the first write: an unknown ship refuses the whole selection with `404`, a ship of
  another member with `403`; `UNKNOWN` as the target is a `400`. Ships that already have the origin,
  ships an import locked to `PLEDGE`, loaners (REQ-HANGAR-035) and, for „Als ingame gekauft
  markieren", ships of a concept type, which are always `PLEDGE` (REQ-HANGAR-017), are skipped and
  counted; the toast names them
  among the skipped. Every changed ship's `version` goes up, so an edit dialog opened before the
  action 409s.
- **Audit.** One `HANGAR_SHIPS_BULK_ORIGIN_CHANGED` summary (REQ-HANGAR-004) with `changed` and
  `skipped`, never the origin, no names, no per-ship events; nothing when nothing changed.
- **Notice.** On the admin path the member hears one notice per action, after the commit (decided by the owner on the review of #3423, D2):
  `HANGAR_CHANGED_BY_ADMIN` with `changeCode` `UPDATED` and the ship type when one ship changed, a
  summary `HANGAR_SHIPS_ORIGIN_CHANGED_BY_ADMIN` with the count when several did (seeded rule
  `V419`, `EVENT_RECIPIENT`, actor excluded; [`hangar-notifications.md`](hangar-notifications.md)
  REQ-HANGAR-008); the notice never names the origin. An admin marking their own ships hears
  nothing.
- **Live update.** The list swaps in place, the selection clears, a toast names the counts, and the
  owner's other open hangar pages and the admin member hangar refresh through `hangar:{owner}`
  (REQ-FE-001/010). The unit overviews do not show the origin and are not told.

**Acceptance**

- [x] A selection changes in one request; the already marked and the locked ships are skipped and
  counted; one summary event records the counts without the origin.
  *`HangarShipOriginIntegrationTest`.*
- [x] A foreign or unknown ship, or `UNKNOWN` as the target, refuses the whole selection.
  *`HangarShipOriginIntegrationTest`.*
- [x] Marking a selection as bought in-game skips its concept ships and counts them as skipped.
  *`HangarConceptShipIntegrationTest`.*
- [x] A bulk change makes a stale edit 409. *`HangarShipOriginIntegrationTest`.*
- [x] Only an admin reaches the admin path; the member hears one notice per action, without the
  origin. *`HangarShipOriginIntegrationTest`, `HangarShipOriginServiceTest`,
  `SeededNotificationRulesIntegrationTest`.*
- [x] The proxies forward a valid selection and refuse an invalid one before the backend.
  *`HangarWriteAjaxControllerTest`, `MemberHangarPageControllerTest`, `HangarBackendClientTest`.*

**Enforced by:** `HangarShipOriginIntegrationTest`, `HangarShipOriginServiceTest`,
`HangarControllerTest`, `SeededNotificationRulesIntegrationTest`, `HangarWriteAjaxControllerTest`,
`MemberHangarPageControllerTest`, `HangarBackendClientTest`, `HangarPagePatternRenderTest` ·
**Code:** `HangarController#bulkChangeMyShipsOrigin`, `#bulkChangeUserShipsOrigin`,
`HangarShipOriginService`, `HangarAdminNotifier`, `HangarNotices#shipsOriginChanged`,
`V419__seed_admin_ship_origin_notification_rule.sql`, `HangarShipOriginProxyController`,
`MemberHangarShipProxyController#bulkChangeShipOrigin`, `hangar/hangar.js`,
`hangar/member-hangar.js`, `hangar/ship-origin.js` · **Issues:** #3329 (epic #3328), decision
#3250

### REQ-HANGAR-019 — The import matches names without the manufacturer word and lets the member choose

„Schiffsliste importieren" MUST resolve the bare model names the exports carry against catalogue
names that open with the manufacturer, and MUST offer every name that may mean several ships for
the member to choose in the result dialog instead of skipping it.

- **Manufacturer word.** The P4K import names a ship type by its in-game name, which opens with the
  manufacturer („Esperia Talon", „RSI Zeus Mk II ES", „C.O. Nomad"; REQ-P4K-032). The import's name
  stages also run on each catalogue name without its first word when that word names a
  manufacturer of the catalogue: the first word of the manufacturer's name, the initials of a name
  of two or more words („and", „of", „the" skipped), its nickname or its abbreviation. The words
  come from every manufacturer of the catalogue, so a ship type linked to the wrong manufacturer or
  to none still loses its word. The order is exact full name, exact short name, normalised full
  name, normalised short name, then the token subsets of the short name; the slug follows as
  before. „Talon" resolves to „Esperia Talon" instead of tying with „Esperia Talon Shrike". The key
  steps and the exchange's name step are unchanged.
- **One ship, several rows.** Catalogue rows whose names agree without the manufacturer word
  („Constellation Mk IV Andromeda" and „RSI Constellation Mk IV Andromeda") are one ship. Its
  entries go to the row the member's hangar already holds, else to the row whose name carries the
  manufacturer word, so a re-import never splits one ship across two rows.
- **Ambiguous names.** A name that still means several ships is never guessed. The result dialog
  counts it under „Nicht eindeutig" and lists it under „Nicht eindeutige Schiffe" with its number of
  entries and a selection of its ships, preset to „Nicht importieren". „Auswahl importieren" sends
  the same file again with the choices (multipart part `choices`, JSON `{choices: [{name,
  shipTypeId}]}`, at most 1000); the run imports every entry of a chosen name as that ship and
  reports the names left open again. A choice applies only when it names one of the name's current
  options. The import matches before it creates (REQ-HANGAR-015), so the repeated run finds the
  ships the first run created and creates only the chosen ones.
- **Possible loaners.** The section „Mögliche Loaner" of a CCU Game Fleetview run (REQ-HANGAR-015)
  lists each possible loaner per type with „Laut Matrix Loaner für …" (the file's types whose
  matrix row names it) and the segmented choice „Als Loaner überspringen" (preset) · „Als eigenes
  Schiff importieren". „Auswahl importieren" is enabled once a name has a ship or a possible loaner
  is set to import, and sends the same file with the second kind of choice in the same part:
  `{choices: [...], importAsOwned: [shipTypeId]}` (at most 1000, absent reads as none). The run
  matches and creates a chosen entry like any other. A forged part can only choose among the run's
  own possible loaners: a type that is none is ignored, and an invalid part (not a UUID, a `null`
  element) is a `400`.
- **Unknown names** that find no ship stay under „Nicht erkannt oder nicht im Spiel".
- **Only holdable ship types add ships** (REQ-P4K-080). The name stages run on the holdable ship
  types (offered, or a concept ship that is not hidden; REQ-P4K-081) and on those the member's
  importable hangar ships already have. A hidden concept type, and a type that is neither offered
  nor a concept ship, adds no ship: an entry matching an existing ship of such a type updates it,
  and one that would add a ship of it is listed under „Nicht erkannt oder nicht im Spiel" by its
  name.
- **Audit and live update.** `HANGAR_IMPORTED` (REQ-HANGAR-004) adds the count `ambiguous`, never a
  name. The list refreshes in place when the dialog closes after a run that created or updated
  ships (REQ-FE-001).

**Acceptance**

- [x] Catalogue names with the manufacturer word resolve the bare names of an upload, also for a
  ship type with a wrong or missing manufacturer link. *`ShipTypeMatcherTest`,
  `HangarImportServiceTest`.*
- [x] Two rows of one ship resolve as one ship; the entries go to the row the hangar holds, else to
  the row with the manufacturer word. *`ShipTypeMatcherTest`, `HangarImportServiceTest`.*
- [x] An ambiguous name is reported with its options and entry count; a choice imports every entry
  of the name as the chosen ship; a choice outside the options leaves the name ambiguous; an
  invalid `choices` part is a `400`. *`HangarImportServiceTest`, `HangarImportIntegrationTest`.*
- [x] The proxy relays the choices as a JSON part, and the dialog renders the section and the apply
  button. *`HangarImportProxyControllerTest`, `HangarBackendClientTest`,
  `HangarPagePatternRenderTest`.*
- [x] In the browser, the member chooses an ambiguous name's ship, the choice imports in place, and
  the list shows the ships after the dialog closes without a reload. *`HangarImportChoiceE2eTest`
  (UC-48).*
- [x] The index holds a concept ship that is not hidden; a hidden concept type and a type neither
  offered nor a concept ship add no ship, while an entry matching an existing ship of one updates
  it. *`HangarConceptShipIntegrationTest`.*
- [x] A possible loaner chosen as an own ship is imported, a choice of a type that is no possible
  loaner of the run is ignored, and an invalid part is a `400`.
  *`HangarImportLoanersIntegrationTest`, `HangarControllerTest`, `HangarBackendClientTest`,
  `HangarImportLoanerChoiceE2eTest`.*

**Enforced by:** `ShipTypeMatcherTest`, `HangarImportServiceTest`, `HangarImportIntegrationTest`,
`HangarImportLoanersIntegrationTest`,
`HangarControllerTest`, `HangarImportProxyControllerTest`, `HangarBackendClientTest`,
`HangarPagePatternRenderTest`, `HangarImportChoiceE2eTest`, `HangarImportLoanerChoiceE2eTest` · **Code:** `ShipTypeMatcher#resolveImport`, `ImportShipMatch`,
`ImportEntryResolver`, `HangarImportService#importShips`, `HangarController#importShips`,
`HangarImportProxyController`, `HangarBackendClient#importShips`, `hangar/hangar-import.js`,
`templates/hangar/hangar.html`

### REQ-HANGAR-020 — The ship dialogs offer only manufacturers that make an offered ship

The manufacturer filter of the ship dialog of „Meine Schiffe" and of the admin member hangar
(REQ-HANGAR-011) MUST offer only the manufacturers that make at least one ship type its ship-type
picker offers, ordered by name. The picker offers the holdable ship types: those the catalogue
lists as in the game and not hidden (REQ-P4K-013), and the concept ships that are not hidden
(REQ-P4K-080); a manufacturer of weapons, components or items with no such ship type
does not appear, and neither does a hidden manufacturer. Every manufacturer the filter offers
therefore leaves at least one ship type to choose. The Fan Kit marks beside the picker
(REQ-P4K-022) cover the same manufacturers, which include the maker of every offered ship type the
catalogue lists. Rebuilding the options MUST preserve the chosen ship type while it is still
offered, including when restoring a draft (REQ-FE-041). Excluding that type clears the selection.

**Acceptance**

- [x] A catalogue manufacturer without an offered ship type is left out, a ship type without a
  manufacturer adds none, and the rest are ordered by name ignoring case.
  *`ShipPickerManufacturersTest`.*
- [x] Both dialogs render only the manufacturers of the offered ship types.
  *`HangarPageControllerMvcTest`, `MemberHangarPageControllerTest`.*
- [x] Restoring the filter keeps the selected type even with several choices in the same group.
  Excluding it selects the empty option and sends one change event.
  *`HangarDialogDraftE2eTest`, `ship-type-picker.test.mjs`.*

**Enforced by:** `ShipPickerManufacturersTest`, `HangarPageControllerMvcTest`,
`MemberHangarPageControllerTest`, `HangarDialogDraftE2eTest`, `ship-type-picker.test.mjs` ·
**Code:** `ShipPickerManufacturers`, `hangar/ship-type-picker.js`,
`HangarPageController#viewHangar`, `MemberHangarPageController#viewMemberHangar`,
`templates/hangar/hangar.html`, `templates/hangar/member-hangar.html`

### REQ-HANGAR-045 — „Meine Schiffe" filters by location

`GET /api/v1/hangar/my-ships` takes an optional `locationId` that narrows the page, its count and the
readiness counter to the ships at that storage place. It combines with every other filter as AND and
has a control on the page. The choice is remembered (REQ-UI-017) and mirrored to the address, so the
starmap links to it (REQ-MAP-034). An unknown id lists no ship. A loaner follows its own location.

- **Counters.** `GET /api/v1/hangar/my-ships/readiness` takes the same `locationId`. On the page the
  list, the readiness and the kind counts follow the filter; the tab count, the count of ships of
  unknown origin and of the hidden loaners stay fleet-wide.
- **Offer.** The control offers the storage places the listed ships and loaners lie at, from
  `GET /api/v1/hangar/my-ships/locations` (`visibility` as on the list, own ships only, any
  authenticated caller). Every swap of the list brings the current offer along; a chosen place no
  ship lies at any more stays chosen as „Gewählter Ort".
- **Remembered.** The browser key is `hangar_filter`. An address that names another filter but no
  place is shown as it is; the remembered place does not narrow it. The page and its size are no
  filter. Only a choice at the control, a link that names a place and „Filter zurücksetzen" change
  the remembered place: another filter's change or a list that does not offer the place keeps it.
- The control, its offer and the remembering are shared with the personal inventory (REQ-INV-076)
  and the refinery list (REQ-REFINERY-031).

**Acceptance**

- [x] The filter spans the whole fleet, not the rendered page, and survives paging and a write.
  A live change to a ship or loadout waits for an in-flight filter or page change and reads
  the resulting list address. When a swap removes a focused link, recheck any newer hangar and
  catalogue changes held by that focus. A successful swap covers both kinds of changes that
  predate the request. A filter does not consume a signal for an open dialog.
  *`ShipRepositoryPersonalHangarTest`, `HangarLocationFilterMvcTest`,
  `krt-location-filter.test.mjs`, `hangar-page.test.mjs`.*
- [x] A link with a `locationId` beats the remembered choice. *`krt-list-filter.test.mjs`.*

**Enforced by:** `ShipRepositoryPersonalHangarTest`, `HangarServiceTest`, `HangarControllerTest`,
`HangarListFilterTest`, `HangarBackendClientTest`, `HangarLocationFilterMvcTest`,
`LocationFilterViewTest`, `krt-list-filter.test.mjs`, `krt-location-filter.test.mjs` · **Code:**
`ShipRepository#findByOwnerIdFiltered`, `ShipRepository#findLocationsByOwnerId`, `OwnShipFilter`,
`HangarController#getMyShips`, `HangarController#getMyShipLocations`, `HangarListFilter`,
`LocationFilterView`, `kernel/krt-list-filter.js`, `kernel/krt-location-filter.js`,
`templates/kernel/fragments/components.html`

**Issues:** [#4349](https://github.com/krt-profit/basetool/issues/4349)

## Out of scope

- The **squadron** hangar overview (`/hangar/squadron`) — REQ-HANGAR-001 — and the **admin per-user**
  hangar endpoint (`/api/v1/hangar/admin/users/{userId}/ships`), which keeps its existing `{name,
  insurance, fitted, id}` sort whitelist (its page is REQ-HANGAR-011, its unit actions
  REQ-HANGAR-012).
- New user-facing sortable columns. The personal hangar keeps its fixed rich order; the `/my-ships`
  endpoint no longer accepts a `sort` parameter (the order is server-fixed).
- The add / edit / delete / import / home-location flows themselves — this spec only governs the list
  view's pagination, ordering, filter and counts.
- The shared pagination fragment's look — governed by the design system
  ([`ui-design-system.md`](ui-design-system.md)).

## Open questions

None.
