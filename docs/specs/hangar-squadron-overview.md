> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.
> **Owner area:** HANGAR/UI · **Related ADRs:** [ADR-0048](../adr/0048-ol-sees-every-ship-in-the-unit-overview.md), [ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)

# Unit hangar overview (Org-Einheitsübersicht) — pagination, scope & server-side filter

> The overview lives at `/hangar/squadron` (route unchanged). Since 2026-10-03 it is the second tab
> **„Org-Einheit <Kürzel>"** of the one hangar page (`hangar/hangar.html`, `hangar.tab.unit`; the active
> unit's shorthand, or „Org-Einheit" alone when no unit is active); `/hangar` is the first tab
> „Meine Schiffe" and both routes render the same template with their tab active. Until then it was a
> page of its own titled „Org-Einheitsübersicht". It spans every org unit the caller can see — not a
> single Staffel. The "Org-" prefix deliberately sets these organisational units apart from the
> dynamic units created inside a mission (Einsatz).

## Context & goal

The unit hangar tab (`/hangar/squadron`, formerly the page „Org-Einheitsübersicht") aggregates the scoped fleet into one
row per ship type (count + fitted count, with a per-ship drill-down for callers with officer reach). The page
originally fetched up to 1000 rows in one request and filtered them client-side, which stops scaling
once a fleet grows past a screenful and silently truncates beyond the fetch cap. This spec pins the
listing contract after the rework to true server-side pagination: the table pages across **all**
entries that exist in the caller's scope, and the filter is applied by the backend so it spans the
whole fleet rather than the currently rendered rows. It also pins the **scope** of that "all" — the
cross-unit visibility and the OL widening (REQ-HANGAR-003).

The general OrgUnit scope triple, the cascade and the role-shaped owner drill-down are defined in
[`org-unit-tenancy.md`](org-unit-tenancy.md) and `HangarService`; REQ-HANGAR-003 below pins only how
this page selects its scope on top of them.

## Requirements

### REQ-HANGAR-001 — Squadron overview paginates and filters server-side

The squadron overview must be a true server-side paginated listing: page metadata counts
ship **types** (the grouped rows), the user chooses between 10, 50 and 100 entries per
page, and the optional ship-type filter is evaluated by the backend across every type in
scope. No fetch cap may silently truncate the fleet.

Ships a connected application writes through the exchange (REQ-XCH-017) are ordinary `Ship` rows
written by the Hangar's own create, update and delete, so they are counted here exactly like web
writes; the overview does not tell them apart.

**Acceptance**

- [ ] `GET /api/v1/hangar/squadron-overview` honours `page`/`size` and returns page
  metadata (`totalElements`/`totalPages`) that counts distinct ship types — never the
  underlying ships (a GROUP-BY count-query pitfall).
- [ ] The endpoint's optional `search` parameter filters case-insensitively on ship-type
  *or* manufacturer name; types without a manufacturer still match on their own name
  (LEFT-JOIN semantics). Blank input means "no filter".
- [ ] The frontend page offers exactly the page sizes 10 / 50 / 100 (shared
  `pageSizePicker` fragment, same trio and default 50 as the blueprint availability
  overview's REQ-INV-013); any other client-supplied `size` snaps back to the default
  before reaching the backend. The picker hides while the total fits the smallest size,
  where switching could never change anything.
- [ ] Changing the page size re-enters at page 0, and pagination/page-size links preserve
  an active search term — switching the size never silently drops the filter.
- [ ] The filter input filters server-side as you type (GET form, swapped in place); the page renders
  distinct empty states for "no ships in scope" vs. "no match for this search", and the filter
  stays clearable when a search yields nothing.
- [ ] Each ship type is one tree row — chevron, type and manufacturer, count, a readiness bar
  „fitted of total"; for a caller with officer reach (`canSeeHangarOwnerDetails`) the chevron opens
  indented owner rows (owner, readiness, location) without a table head of their own, listing only the
  ships of units in which the caller holds that reach (an admin sees all; a ship without a unit is
  admin-only). The tab count is the number of ship types in scope
  (`totalElements`; on this tab narrowed by an active search, on „Meine Schiffe" unsearched), because
  a ship total in scope has no backend read.
- [x] A concept ship type ([REQ-P4K-081](p4k-catalogue.md)) is no tree row: its ships count in no
  row, no „n von m", no readiness bar and not in `totalElements`, so neither the tab count nor the
  quick-access search (which reads this page) counts them.
- [x] A loaner ([REQ-HANGAR-035](hangar-loaners.md)) counts as a ship of its type in its own org
  unit: in the type row's count and in „n von m", fitted when its fitted mark is set, so an own
  Arrow and an Arrow loaner make 2× Arrow, and the tab count and the quick-access search follow the
  same aggregate. The type row's sub line adds „davon n Loaner" beside the manufacturer. A loaner
  its holder hid counts nowhere, neither in the type rows nor in the owner rows
  ([REQ-HANGAR-044](hangar-loaners.md)).
- [x] An owner row of a loaner carries the chip „Loaner" and never names the type that grants it.
- [x] Below the tree and its pagination the box „Nicht flugbereit" lists the held concept ships (see
  below); everyone who sees the tab sees it, and it is not paged. Each of its rows names the loaners
  its type grants, „gewährt …".
- [ ] The scope rules and the role-shaped owner drill-down of
  [`org-unit-tenancy.md`](org-unit-tenancy.md) are unaffected: filtered and paginated
  results pass through the same `ScopePredicate` as before.

**Enforced by:** `HangarIntegrationTest`, `HangarControllerTest`, `HangarUnitOverviewServiceTest`,
`ShipRepositoryUnitOverviewTest`, `HangarPageControllerMvcTest`, `HangarPagePatternRenderTest` ·
**Code:** `HangarController`, `HangarUnitOverviewService`, `ShipRepository#countShipsByType`,
`ShipRepository#countConceptShipsByType`, `catalogue.api.ConceptShipJpql`,
`catalogue.api.LoanerGrants`, `HangarPageController`,
`frontend/src/main/resources/templates/hangar/hangar.html` · **Issues:** —

The overview is the tab „Org-Einheit <Kürzel>" of `hangar/hangar.html`: `/hangar/squadron` renders
`hangar` and swaps its `squadronResults` fragment, the readiness bar reads „n von m", and the
chevron and the tab bar are the only disclosure and navigation (no „Details" disclosure, no
„Zurück zum Hangar" link).

**Loaners in the type rows.** A loaner is a ship of its type ([`hangar-loaners.md`](hangar-loaners.md)),
held beside an own ship of that type, so the type rows count it without a query of their own:
`ShipRepository#countShipsByType` stays one aggregate and adds the column `loanerCount`, which the
sub line shows as „davon n Loaner" (`loanerCount` in `SquadronShipOverviewDto`, absent at zero).
An owner row marks a loaner with the chip „Loaner" (`loaner` in `SquadronShipDetailDto`). The type
that grants a loaner is a pledge: no read of this page names it, and it leaves the hangar API only
for the own hangar and the admin member hangar.

**The box „Nicht flugbereit".** A concept ship is held but never flown, so it counts in no sum and
no readiness of the overview. Its ships show in a section of their own inside `squadronResults`,
below the type table and its pagination: the heading „Nicht flugbereit" with a count badge (the
number of concept ships in the box), the hint „Konzeptschiffe: nicht flugbereit, nicht in den
Summen, nicht zuteilbar." and one row per concept type with name, type chip, manufacturer, „gewährt
…" and count, and „zählt nicht zur Einsatzbereitschaft" in place of the readiness bar. „gewährt …"
names, in name order, the loaners the type grants under the applied loaner matrix
(`LoanerGrants#grantedBy`, REQ-HANGAR-034), from the catalogue alone: what the members hold plays no
part, and a type granting none shows no „gewährt". The rows come from a second
aggregate in one query, `GET /api/v1/hangar/squadron-concept-ships` (`HANGAR_READ` /
`HANGAR_WRITE` / admin, optional `search`), under the scope and the search of the type rows and
ordered by type name, with the grants of the listed types read once (`grants` in
`SquadronConceptShipDto`); the box is not paged, because the number of concept types bounds it. With
officer reach (`canSeeHangarOwnerDetails`) a row's chevron opens its owner rows as for ships, each
with „kein Einsatzstatus" in place of the readiness. Without a concept ship in scope the box does not
render, and a unit that holds only concept ships shows the box and no empty state. A failed read of
the box leaves it out and keeps the type rows.

### REQ-HANGAR-003 — Unit overview spans every unit the caller can see, OL sees all ships

The unit overview selects its scope through the dedicated
`RequestScopeResolver#currentUnitOverviewScope()` (not the bare `currentScopePredicate()`), so that —
with **no single unit pinned** — it shows ships across **all** the units the caller can see, not a
single Staffel:

- A **plain member** sees the ships of every org unit they belong to (all their Staffeln **and** all
  their SKs).
- A **Bereichsleitung** member additionally sees the ships of every subordinate unit of their Bereich
  (its Staffeln + SKs) — the REQ-ORG-015 cascade.
- An **OL** member sees **every** ship in the system, including the ownerless personal ships
  (`owningOrgUnit == null`) of members who belong to no unit at all — the owner-approved,
  read-only widening of REQ-ORG-015 recorded in
  [ADR-0048](../adr/0048-ol-sees-every-ship-in-the-unit-overview.md). The widening holds for
  two reads only, this overview and the reputation tab „Org-Einheit“ (REQ-REP-007), is read-only and
  grants no admin rights elsewhere.
- An **admin** keeps the unchanged admin-all / admin-pin behaviour.

An **active unit pin** still narrows the overview to the pinned unit for every caller (owner
decision) — the cross-unit/OL widening applies only when no unit is pinned, exactly like every other
scoped surface. The per-ship owner/location/fitted drill-down is gated by officer reach in the ship's owning
unit (REQ-SEC-015), so a member without it sees the complete counts but not the per-owner breakdown;
a Bereich or OL seat holder gets the breakdown for the units its reach covers. No other hangar read
hands that breakdown out: `/my-ships` serves the caller's own ships, `/admin/users/{userId}/ships`
an admin, and the hangar API has no list of every ship in scope.

A ship created through the exchange without a named unit (REQ-XCH-017) belongs to the member's only
stampable unit — a direct membership on an active unit, while the member holds the stored role
`KRT Member` (REQ-ORG-032) —, or to no unit for a member with none or several (owner decision
2026-09-27), and a ship without a unit is counted only by the OL widening and an admin until the
member assigns one. It then enters these scopes like a ship created in the web.

A loaner enters these scopes through its **own** org unit, never its granting ship's: the reconciler
presets it (REQ-HANGAR-036), and the member and an administrator change it like a ship's. A loaner
whose granting ship sits in another unit therefore counts only in the loaner's unit.

An owner row also leads to the ship's active loadout: a line with DPS and shield opens it in a window
(REQ-LOADOUT-033 to REQ-LOADOUT-035). Both have reads of their own under the same scope and the same
officer-reach check per ship, and need no further permission.

**Acceptance**

- [x] Without a pin, a multi-unit member's overview counts ships from every Staffel and SK they belong
  to; a Bereichsleitung's also from their Bereich's subordinate units.
- [x] Without a pin, an OL member's overview includes ships whose `owningOrgUnit` is `null` (members in
  no unit); a plain/BL member's never does.
- [x] The OL widening grants no `isAdmin()` and no `hasRole('ADMIN')` carve-out — every other scoped
  list / `can*` gate still routes OL through `currentScopePredicate()`. Only this overview, its
  live-update rooms and the reputation tab of REQ-REP-007 take the widened scope.
- [x] With a single unit pinned, every caller (incl. OL) sees only the pinned unit's ships.
- [x] Another member's owner, location and fitted leave the hangar API only through this
  drill-down and the admin member hangar; there is no list of every ship in scope.
- [x] The box „Nicht flugbereit" follows the same scope (pin, cascade, OL widening) and the same
  officer-reach drill-down as the type rows; who holds which concept ship leaves the hangar API only
  through its owner rows.
- [x] A loaner counts in the scope of its own unit; its owner row never names its granting type.
- [x] An active loadout leaves this overview only with the owner row it belongs to
  (`UnitLoadoutReadsTest`).

**Enforced by:** `HangarUnitOverviewReachIntegrationTest`, `ArchitectureTest`
(`onlyTheUnitOverviewsReadTheWidenedScope`), `ScopeKernelTest` (`CurrentUnitOverviewScopeTests`),
`HangarUnitOverviewServiceTest`, `ShipRepositoryUnitOverviewTest`,
`AuthorizationMatrixTest`, `HangarUserEndpointsSecurityTest` · **Code:**
`RequestScopeResolver#currentUnitOverviewScope`,
`HangarUnitOverviewService#getSquadronOverview`, `HangarUnitOverviewService#getConceptShips`,
`ShipRepository#countShipsByType`, `ShipRepository#countConceptShipsByType` · **ADR:**
[ADR-0048](../adr/0048-ol-sees-every-ship-in-the-unit-overview.md) · amends
[REQ-ORG-015](org-unit-tenancy.md) · **Issues:** —

### REQ-HANGAR-013 — The unit overview updates in place when a unit's ships change

The org-unit tab (`/hangar/squadron`) MUST show another member's ship change without a reload. The
backend announces every committed ship change that alters a unit's overview, after the commit and
never for a rolled-back write, so a change written without a browser (a connected application,
REQ-XCH-013 pattern) reaches the tab as well ([ADR-0260](../adr/0260-the-unit-hangar-overview-listens-to-one-room-per-unit-and-one-for-all.md)):

- **Rooms.** `hangar-unit:{orgUnitId}` per unit and one global `hangar-units`, both with the section
  `ships` (REQ-FE-015). The tab listens to the pinned unit's room, or to `hangar-units` when no unit
  is pinned, so the all-units view (a multi-unit member, BL, OL, an admin's „Alle Org-Einheiten")
  holds one subscription however many units it spans, and re-pulls its own scoped page.
- **Who may listen.** A unit's room opens for whoever sees that unit's ships in the overview
  (REQ-HANGAR-003): the web relay asks `GET /api/v1/hangar/units/{orgUnitId}/overview-access`
  (`HANGAR_READ` / `HANGAR_WRITE` / admin and the unit-overview scope; 204 or 403), the app bridge
  asks the same gate. `hangar-units` carries no data and admits any signed-in member.
- **What announces.** Create, an edit that changed a field, delete, empty, import, the fitted reset,
  the home location and every unit change (owner, admin, single, bulk) announce to the room of each
  unit the change touched — a move to both the old and the new unit — and once per transaction to
  `hangar-units`. A ship without a unit announces only to `hangar-units`. A member's account deletion
  announces the units their ships belonged to; an account merge announces the units of the ships it
  moves to the target, whose overviews then name the target as owner (REQ-HANGAR-041). A concept ship added, retyped or removed announces as
  every ship write does. A loaner is a ship row: the reconciler announces the unit of every loaner
  it adds and of every loaner it ends (REQ-HANGAR-036), whichever trigger reconciled, a member's
  write or a catalogue trigger, and a loaner's own unit, fitted or location change announces as a
  ship's does.
- **Catalogue triggers.** A ship type's status changing by a catalogue trigger (a concept mark set
  or lifted, REQ-P4K-081) moves its ships between the type rows and the box „Nicht flugbereit". The
  trigger hands the change to every `catalogue.api.ShipTypeStatusObserver` inside its transaction;
  the hangar's `HangarTypeStatusLiveSync` announces to the room of each unit that holds a ship of the
  type and once to `hangar-units`, and a type no ship holds announces nothing. The tab also listens
  to the global `catalogue` room, which such a change announces too. Every catalogue trigger that
  may change what concept ships grant (a concept mark, an override, a revision applied or rolled
  back, a mapping, a pair override, a ship-type merge, the settlement of a P4K import) hands itself
  to every `catalogue.api.LoanerGrantsObserver` with the concept types it regranted: it compares
  the loaners every concept type grants before and after it inside its transaction
  (`LoanerGrantsLock`, `ConceptShipGrants`), and a type whose loaners differ, or that became or
  stopped being a concept ship, counts. The P4K import's settlement compares with the grants read
  right before the import, since the import commits first (ADR-0421 amendment 1); when it cannot
  tell, because it is the daily repair run's or an earlier import's marks are still pending, every
  concept type counts. Besides the reconciler, the hangar's `HangarLoanerGrantsLiveSync` announces
  to the room of each unit that holds a concept ship of a regranted type, whose box names those
  grants, and once to `hangar-units`; a trigger that regrants no held concept type announces
  nothing from it. The daily loaner repair run (REQ-HANGAR-036) cannot tell which trigger left a
  member's loaners stale, a failed settlement of a P4K import that moved no mark included, so a
  member whose loaners it repairs announces to the room of each unit holding a concept ship of
  theirs, and once to `hangar-units`.
- **Receiver.** The tab re-pulls `#squadron-results`, the type rows and the box, with its current
  page, size and search, coalesced over 1.5 s like the own hangar. The owner rows that were open stay
  open. A live read waits for a pending search, reset or page change and uses the resulting address.
  The open loadout window (REQ-LOADOUT-035) follows the same room independently. A list read
  cannot consume the window's update, including on reconnect.

**Acceptance**

- [x] A ship moved into or out of a unit, singly or in bulk, by its owner or an admin, refreshes the
  open overview of both units in place.
- [x] A ship created, edited, deleted or imported in a unit, also through the exchange, refreshes the
  unit's open overviews in place.
- [x] A caller whose overview does not show a unit is refused its room (403 on the probe, refused on
  the app bridge).
- [x] The all-units view holds one subscription and still refreshes.
- [x] A type's concept mark set or lifted by the override refreshes the open overview of every unit
  holding a ship of the type, and the all-units view, in place.
- [x] A catalogue trigger refreshes the open overview of every unit a loaner came into or left, of
  every unit holding a concept ship whose grants it changed, and the all-units view, in place; a
  unit it leaves alone hears nothing.
- [x] A catalogue trigger that changes no held concept ship's grants, a P4K import's settlement
  included, refreshes no unit overview for those grants.
- [x] The owner rows of a type that were open are open again after the list was read anew.
- [x] Search and paging use the live list. A ship change or reconnect refreshes the open
  loadout window even while the list is loading. *`hangar-squadron.test.mjs`*
- [x] The repair run after a failed settlement of a P4K import that moved no mark refreshes the
  open overview of every unit holding a concept ship of a member whose loaners it repairs.

**Enforced by:** `HangarUnitLiveSyncTest`, `HangarTypeStatusLiveSyncTest`,
`HangarLoanerGrantsLiveSyncTest`, `LoanerUnitOverviewLiveSyncIntegrationTest`,
`ConceptShipGrantsTest`, `LoanerGrantsLockTest`, `P4kLoanerSettlementIntegrationTest`,
`LoanerRepairRunTest`, `ShipRepositoryUnitOverviewTest`,
`ShipTypeConceptOverrideServiceTest`, `HangarServiceTest`, `HangarShipOrgUnitServiceTest`,
`HangarFittedResetServiceTest`, `HangarUserErasureTest`,
`LiveSyncSubscriptionAuthorizerTest` (frontend),
`LiveSyncSectionMapParityTest`, `LiveSyncTopicRegistryParityTest`, `ExchangeShipWriteControllerTest`,
`HangarPageControllerMvcTest`, `AuthorizationMatrixTest`, `hangar-squadron.test.mjs` · **Code:**
`HangarUnitLiveSync`,
`HangarTypeStatusLiveSync`, `HangarLoanerGrantsLiveSync`, `LoanerHoldings`,
`LoanerGrantsLock`, `ConceptShipGrants`, `CatalogueTriggerEffects`,
`P4kLoanerSettlement#beforeApply`, `LoanerRepairRun`,
`catalogue.api.ShipTypeStatusObserver`, `catalogue.api.LoanerGrantsObserver`,
`HangarAccessPolicy#canSeeUnitHangar`,
`HangarController#unitOverviewAccess`, both `LiveSyncTopicClass` registries,
`HangarPageController#unitLiveSyncTopic`, `hangar/hangar-squadron.js`, `hangar/hangar-list.js` · **Issues:** #2606 (epic
#2595, #2581), #3847.

## Out of scope

- The personal hangar (`/hangar`) — its own server-side pagination/sort/filter contract is
  [`personal-hangar-overview.md`](personal-hangar-overview.md) (REQ-HANGAR-002) — and the admin
  per-user hangar, which keeps its own listing behaviour.
- The drill-down rendering mechanics (a hidden owner `tbody` per type, toggled by the chevron's
  `aria-expanded`) — a UI implementation detail.
- The shared pagination fragment's look — governed by the design system
  ([`ui-design-system.md`](ui-design-system.md)).

## Open questions

None.
