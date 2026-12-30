> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-10-03.
> **Owner area:** INV/UI · **Related ADRs:** [ADR-0017](../adr/0017-default-blueprints-admin-curated-materialized.md), [ADR-0024](../adr/0024-opt-in-global-blueprint-sharing.md), [ADR-0035](../adr/0035-blueprint-craftability-from-own-stock.md), [ADR-0046](../adr/0046-blueprint-craftability-bridges-piece-item-ingredients.md), [ADR-0343](../adr/0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md), [ADR-0464](../adr/0464-values-by-crafting-quality-follow-the-p4kx-formula-contract.md); planned: [ADR-0342](../adr/0342-blueprint-stat-base-values-come-from-the-p4k-catalogue-and-the-sc-wiki-fills-gaps.md)

# Personal inventory — "Meine Blueprints" master-detail (V3)

## Context & goal

The personal blueprint collection (`/personal-inventory/blueprints`) uses the **master-detail
layout (V3)** approved in the design system. Binding sources: this spec and the canonised
components in the design-system submodule's `krt-components.css` (`.master-detail`, `.master-list`,
`.master-row(.is-active)`, `.detail-pane`, `.quality-block`/`.quality-row`/`.quality-affects`,
`.empty-state`, `.tab-nav`, `.krt-modal*`), shown on the specimens `components/MasterDetail/`,
`components/TabNav/` and `components/Modal/` (`preview.html` each) under
`.claude/skills/das-kartell-design/`.

The rebuild is a pure presentation restructure: every endpoint, form, and behaviour of the
previous table layout is preserved.

## Requirements

### REQ-INV-008 — Master-detail structure, deeplink, and page head

The page head is the shared page head: eyebrow „Persönlich", title „Mein Inventar" (the same head
as the Items tab, REQ-INV-011), a ghost **„Importieren"** button (the JSON import, tooltip „JSON
importieren"), the primary action **„Blueprints hinzufügen"** and a ⋯ menu holding **„SC Extractor
laden"** (REQ-INV-038) and the danger item **„Alle löschen …"** (REQ-INV-023). „Blueprints
hinzufügen" opens a dialog with the catalogue typeahead („Im Katalog suchen"); staged selections
render as compact chips under „Auswahl", the dialog's „Hinzufügen" CTA stays disabled until
something is staged, and a successful add closes the dialog. The PI tabs (Items | Blueprints) render
as a `.tab-nav`, both with a `.tab-count`.

Below the tabs one toolbar carries the page's **only** search („In meinen Blueprints suchen …", an
instant client-side row filter over the owned set), the segment **„Alle n · Craftbar n"**, a
category filter (REQ-FE-021) and, on
the right, the `.krt-switch` **„Raffinerie einrechnen"** with its explanation as `title` and `.scu-hint`
(REQ-INV-048). Submitting the search re-applies the client filter; a `?q=` in the address still
narrows the server render. The collection renders as `.master-detail`, as frameless panes inside
the list panel (`.master-detail--panes`, REQ-UI-007): left a `.master-list`, one
`.master-row` per blueprint (a craft-status dot, product name, ✎ marker when a note exists, the
craftable count „3×"); right a permanent `.detail-pane`. When the active filters hide every
row, an `.empty-state` „Keine Treffer" stands in the list. The active row syncs with a `?bp={id}`
URL parameter (deeplink); without one the first visible row is selected. ↑/↓/Home/End move the
selection (listbox semantics: `role="listbox"`/`option`, `aria-selected`). Empty collection and
no-selection states use `.empty-state`. On viewports ≤1024px the layout collapses to list → detail
navigation with a back button in the pane.

The category of each output comes from its catalogue type, subtype, classification and kind.
Both lists use the same output categories (`BlueprintOutputCategory`) independently of the
recipe's own P4K category (`BlueprintCategory`, REQ-P4K-027).
Sights, magazines and other attachments are distinct, as are personal weapons, tools, quantum
drives, vehicle weapons, other vehicle components, armor, clothing and consumables. Explicit catalogue types
identify gadgets, ground vehicle missile launchers, food, drinks, bottles and other consumables
even for generic items. When the catalogue cannot classify a product, the eight exact starter
names (REQ-INV-017) retain their
curated weapon, magazine or armor category in both lists. All remaining unclassified products
appear under **Other**. The list reads these facts in bulk without
loading recipes. Choosing a category narrows the search and craftability results immediately.
Catalogue changes refresh the list and the selected recipe and corrections without a broadcast.
A focused list defers the swap, including when focus enters during the read. The selection
survives list swaps. With a saved craftability filter, the page waits for fresh counts before
selecting a linked row. A hidden selection moves to the first match or clears
when no match remains. Removing the category chip keeps the other controls unchanged.

The list loads the caller's **complete** owned set in one render — there is **no** server-side page
cap (issue #823). The page controller pages the backend in chunks and concatenates until the last
page, so the `.tab-count`, the segment's „Alle n" / „Craftbar n" counts and the instant client-side
filter all cover **every** owned blueprint, never a truncated first page. Loading the full set never blocks
the render because the heavy per-row work stays off the critical path: the recipe is lazy per
selection (REQ-INV-009) and craftability is one bulk async fetch (REQ-INV-048) — so "all are listed
and searchable, only what you open / what the craftability pass covers is computed".

Manual acquisition and import construct owned rows through `PersonalBlueprintFactory`, stamping
one resolved product, canonical lazy output-item reference, acquisition time, note and explicit
source. Ownership, duplicate handling, source-client attribution and audit remain with each
caller; construction itself writes nothing.

### REQ-INV-009 — Detail pane on the existing lazy recipe endpoint, calculation unchanged

The detail pane shows the product name with two chips — „Erhalten <Datum>" (UTC → local date,
date and time as tooltip) and the source (REQ-INV-054) —, note edit ✎ and remove 🗑 as icon buttons
(`title`+`aria-label`, reusing the existing modal flows; remove is absent for a default blueprint),
then the craftability block of REQ-INV-048 (key figure and the ingredients table), and under
**„Stat-Beitrag nach Zutat-Qualität"** one `.quality-block` per requirement group from the
existing lazy endpoint (`GET /personal-inventory/blueprints/{id}/recipe`, cached per id): source
slot, material + quantity (SCU/units) + min. quality, ONE quality slider spanning the group's
effective band (`aria-label` "Qualität {material}", `aria-valuetext`), and the group's affected
stats as chips with **live factors** — and, where the crafted item's base value is known, the live
value (REQ-INV-069). The factor interpolation is the pre-existing
implementation, kept verbatim (`computeModifierValue`: ordered segments — interpolated when
`linear`, held constant for stepped forms — else linear interpolation across the effective
band); the mock's `1 + (max−1)·q/1000` formula is explicitly NOT used. Slider state is
view-only (no persistence). Blueprints without requirement groups fall back to the flat
ingredient list with a dash. The note renders below the recipe only when present. The recipe
response carries each group's and modifier's `recipePosition` (REQ-P4K-027), the key its
ingredient quality belongs to; a group the SC Wiki wrote has none. The values combined over every
position at the sliders' qualities show in their own block (REQ-INV-075).

### REQ-INV-010 — No regression of functions

All previous functions stay: typeahead search + staging + batch add (in the „Blueprints
hinzufügen" dialog); JSON import (file pick, preview modal „Import-Vorschau" with
„Alle auswählen" / „Auswahl aufheben" / „Anwenden", per-row search/notes); `?q=` server filter on
load; note edit
modal (optimistic-locking `version`, hidden `acquiredAt`, maxlength 2000); remove confirm
(danger `.krt-modal--danger` with `.btn-danger`, naming the product); per-blueprint recipe data;
UTC→local "Erhalten am"; CSRF hidden inputs; CSP nonces. Modals use the `.krt-modal*` frame
(one filled CTA, ghost cancel, Esc).

### REQ-INV-011 — Items page on the shared DS components

The personal inventory **items** page (`/personal-inventory`) uses the same shell as the
blueprints page: the shared page head (eyebrow „Persönlich", title „Mein Inventar", primary action
„Eintrag anlegen"), the PI tabs as the shared `.tab-nav` (Items active, both tabs with a
`.tab-count` — the Blueprints count is one single-entry read of `/api/v1/personal-blueprints`, and
the Blueprints page reads the Items count the same way; a failed read leaves the count out), a
toolbar with one search („In meinem Inventar suchen …") that filters through `?q=` as you type and
swaps the list in place, the list as a `.data-table` in a flush card, an empty collection
(optionally filtered via `?q=`) as an `.empty-state` instead of an empty table row, and both modals
(create/edit form, delete confirm) in the `.krt-modal*` frame — the delete confirm as
`.krt-modal--danger` with a `.btn-danger` CTA naming the entry. Everything else is unchanged: table
columns, per-row edit/delete icon buttons with the optimistic-locking `data-version` payload, UEX
location typeahead, quantity sanitizing, CSRF hidden inputs, CSP nonces, and the inline re-render of
the form modal on validation errors (`showItemModal`).

### REQ-INV-076 — „Mein Inventar" filters by location

The items page takes an optional `locationId` beside `q` that keeps only the caller's items at that
storage place, asked from the backend and combined with the search as AND. It has a control in the
toolbar that offers the places the caller's items name. The choice is remembered (REQ-UI-017) and
mirrored to the address, so the starmap links to it (REQ-MAP-034).

- `GET /api/v1/personal-inventory` takes the `locationId`; an unknown id lists nothing.
  `GET /api/v1/personal-inventory/item-locations` names the places of the caller's items. An item
  whose place no longer resolves has none and shows only without the filter.
- The control, its offer and the remembering are those of REQ-HANGAR-045; the browser key is
  `personal_inventory_filter`.
- A filtered list without an entry says „Keine Treffer" and offers „Filter zurücksetzen".

**Acceptance**

- [x] The filter swaps the list in place, survives a write and combines with the search.
  *`PersonalInventoryItemRepositoryTest`, `PersonalInventoryPageControllerMvcTest`,
  `krt-list-filter.test.mjs`, `krt-location-filter.test.mjs`,
  `personal-inventory-writes.test.mjs`.*
- [x] A link with a `locationId` beats the remembered choice. *`krt-list-filter.test.mjs`.*

**Enforced by:** `PersonalInventoryItemRepositoryTest`, `PersonalInventoryItemServiceTest`,
`PersonalInventoryControllerTest`, `PersonalInventoryBackendClientTest`,
`PersonalInventoryPageControllerMvcTest`, `krt-list-filter.test.mjs`,
`krt-location-filter.test.mjs` · **Code:** `PersonalInventoryItemRepository#findOwnedFiltered`,
`PersonalInventoryItemRepository#findItemLocations`, `PersonalInventoryController`,
`PersonalInventoryPageController`, `LocationFilterView`, `kernel/krt-list-filter.js`,
`kernel/krt-location-filter.js`, `templates/personalinventory/personal-inventory.html`

**Issues:** [#4349](https://github.com/krt-profit/basetool/issues/4349)

### REQ-INV-016 — Default blueprints are auto-granted to every user and non-removable

A small set of crafting blueprints is unlocked by default on every Star Citizen account (the
starter pistol, rifle, their magazines, and the Field Recon Suit pieces). These can no longer be
earned in-game and therefore never appear in an SCMDB / Basetool Blueprint Extractor import, so the
basetool MUST grant them itself.

The system MUST maintain, for **every** user, an owned `personal_blueprint` row for each entry in
the admin-managed default set (REQ-INV-017). Provisioning MUST be idempotent and MUST cover both
existing and future users:

- a brand-new user receives the defaults synchronously when their `app_user` row is first created
  — on whichever path creates it: the per-login `UserReconciliationService#syncUser(Jwt)` or the
  scheduled Keycloak directory sync `UserReconciliationService#syncUser(KeycloakUserDto)`. The grant
  runs in that same transaction, so the rows are committed before the first request returns;
- a deploy / drift is reconciled by a startup backfill (`DefaultBlueprintBootstrap`) and a periodic
  sweep (`DefaultBlueprintProvisioningTask`, job metrics under
  `ScheduledJob.DEFAULT_BLUEPRINT_PROVISIONING`), both one bulk `INSERT … SELECT` over every user
  still present in Keycloak (`in_keycloak = true`). A `NOT EXISTS` anti-join hands the insert only
  the pairs of user and default the user does not own yet, so a run with nothing missing attempts
  no row; `ON CONFLICT (owner_user_id, product_key) DO NOTHING` absorbs a pair a concurrent run
  inserted first, so a re-run never duplicates;
- adding a new default grants it to all existing users at once (REQ-INV-017).

Granting MUST use the same `product_key` (REQ-INV-070) the rest of the blueprint feature uses, so a
granted default lines up with the catalog, the product search "owned" flag, the availability
overview (REQ-INV-012/013) and the job-order coverage view — i.e. a default counts as genuinely
owned everywhere, for every user.

A default blueprint MUST NOT be removable by the user: the personal-blueprint list **hides** the
delete control for it (driven by a non-visible `removable` flag on the response, never a visible
badge), and the delete endpoint MUST refuse a default product server-side
(`error.personalBlueprint.defaultNotRemovable` → 409). Removing a product from the default set
(REQ-INV-017) does NOT revoke the rows users already hold — they simply become ordinary, removable
owned blueprints. `APP_DEFAULT_BLUEPRINTS_PROVISIONING_ENABLED` (default `true`) switches off the
startup seed + backfill and the periodic sweep per environment — the first-creation grant still
runs; the sweep interval is `APP_DEFAULT_BLUEPRINTS_PROVISIONING_INTERVAL` (default `PT1H`). The
hard account deletion ([REQ-DATA-008 in `data-persistence.md`](data-persistence.md)) removes a departing user's rows **including** the defaults.

**Acceptance criteria:**

- [ ] Given a user with no default blueprints, when provisioning runs, then a `personal_blueprint`
  row exists for each default and a re-run inserts nothing further.
- [ ] Given every active user owns every default, when the sweep runs, then its insert attempts no
  row (no conflicting tuple) and no `BLUEPRINT_DEFAULTS_GRANTED` event is recorded.
- [ ] Given a default blueprint in a user's list, then the list renders no delete control for it,
  and a direct `DELETE` of it returns 409 with code `BUSINESS_CONFLICT`.
- [ ] Given an admin removes a product from the default set, then users keep the rows they already
  hold and those rows become removable.

**Code links:** [`DefaultBlueprintProvisioningService`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/DefaultBlueprintProvisioningService.java),
[`PersonalBlueprintRepository#grantDefaultBlueprintsToAllUsers`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/api/PersonalBlueprintRepository.java),
[`UserReconciliationService#syncUser`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/identity/api/UserReconciliationService.java),
[`DefaultBlueprintKeyService`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/DefaultBlueprintKeyService.java)
(cached default-key set behind the `removable` flag and the delete guard),
[`DefaultBlueprintProvisioningTask`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/DefaultBlueprintProvisioningTask.java),
[`PersonalBlueprintService#requireRemovable`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/PersonalBlueprintService.java).

### REQ-INV-017 — Admin curation of the default-blueprint set

The default set lives in the `default_blueprint` table and is curated by administrators, so it can
follow CIG's starter loadout without a code deploy. The set is **seeded once** on first boot by the
`DefaultBlueprintBootstrap` `CommandLineRunner` (in the `service` package) from a curated starter
list (`DefaultBlueprintCatalog`, eight products), guarded by a `defaultBlueprints.seeded`
`SystemSetting` flag so a later admin removal is never resurrected; each starter name is resolved
against the live blueprint catalog to stamp the canonical key / name / output item, and an
unresolved name is still seeded (degraded) so the default is granted regardless.

Administrators MUST be able to list the set, add a product (picked from the blueprint catalog
type-ahead, resolved to a `product_key` + name + output item), and remove an entry, through an
ADMIN-gated surface (`/api/v1/blueprints/admin/defaults`, class-level
`@PreAuthorize(Roles.HAS_ROLE_ADMIN)`). A duplicate add MUST return 409. Adding MUST immediately
grant the new default to all existing users (REQ-INV-016). An entry keeps the adding admin's
`app_user.id` as text in `created_by` (`system` for the seed) as evidence of the act; it outlives the
account without a name, which the privacy policy states in section 19 and the data export lists
as `defaultBlueprintsAdded` (REQ-SEC-058).

The admin UI is the ADMIN-gated page `/admin/default-blueprints` ("Standard-Blueprints" in the admin
sidebar; `AdminDefaultBlueprintsPageController`): a blueprint-product type-ahead that stages picks
into an add form, the current set, and a remove-confirm modal.

The admin page (`/admin/default-blueprints`) performs both mutations **in place** (REQ-FE-001,
ADR-0012): the add sends every staged product key in one `krtFetch.write` to the
`X-Requested-With`-routed `POST /admin/default-blueprints/add` twin, which relays one backend add per
key and answers `200` with `{added, skipped, failedKeys}` — a key that is already a default (the
backend's 409) counts as skipped, any other failure is reported per key and the rest still go
through. The page toasts the outcome, keeps only the failed keys staged for a retry, and re-renders
the list from `GET /admin/default-blueprints?fragment=rows`. The remove goes through the confirm
modal to the `POST /admin/default-blueprints/{id}/delete` twin (a backend failure is relayed as
`problem+json`) and re-renders the same fragment. The type-ahead's „Bereits Standard" marking is read
back from the swapped rows, so it cannot drift from the list on screen. The fragment read re-throws a
backend failure rather than rendering an empty set, so a failed refresh toasts and leaves the list
standing. The classic POST → redirect handlers remain as the fallback when `krtFetch` did not load.
The page has no live-sync room: like most admin screens it is not a shared working surface, and a
second admin sees another's change on the next refresh after their own write.

**Acceptance criteria:**

- [ ] Given a fresh database with the catalog populated, when the app boots, then the starter
  defaults are seeded once and granted to all users, and a reboot does not re-seed.
- [ ] Given an admin adds a catalog product as a default, then it appears in the set and every user
  gains the owned row; adding the same product again returns 409.
- [ ] Given a non-admin calls the default-blueprint admin endpoints, then the request is rejected
  with 403.
- [ ] Given an admin adds or removes a default on `/admin/default-blueprints`, then the list updates
  in place with no page reload, and a partially failed add leaves exactly the failed keys staged.

**Enforced by:** `DefaultBlueprintServiceTest`, `AdminDefaultBlueprintControllerTest`,
`AdminDefaultBlueprintsPageControllerMvcTest` (the XHR twins, the `rows` fragment, the redirect
fallback), `DefaultBlueprintsE2eTest` (in-place remove, no-reload marker).

**Code links:** [`DefaultBlueprintService`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/DefaultBlueprintService.java),
[`AdminDefaultBlueprintController`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/web/AdminDefaultBlueprintController.java),
[`DefaultBlueprintBootstrap`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/DefaultBlueprintBootstrap.java),
[`DefaultBlueprintCatalog`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/DefaultBlueprintCatalog.java),
[`V157__create_default_blueprint.sql`](../../backend/src/main/resources/db/migration/V157__create_default_blueprint.sql),
[`AdminDefaultBlueprintsPageController`](../../frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/blueprint/web/AdminDefaultBlueprintsPageController.java),
[`blueprint/admin/default-blueprints.html`](../../frontend/src/main/resources/templates/blueprint/admin/default-blueprints.html),
[`admin-default-blueprints.js`](../../frontend/src/main/resources/static/js/blueprint/admin-default-blueprints.js),
[`AdminDefaultBlueprintsPageControllerMvcTest`](../../frontend/src/test/java/de/greluc/krt/profit/basetool/frontend/blueprint/web/AdminDefaultBlueprintsPageControllerMvcTest.java).

### REQ-INV-018 — Opt-in global blueprint sharing

By default a user's owned `personal_blueprint` rows count toward the leadership
blueprint-availability overview (REQ-INV-012) and the item-order blueprint-coverage view
(REQ-ORDERS-015) **only for the org units the user is a member of**. A user MAY opt in, via a
toggle on their profile page, to share their blueprints **globally**: while
a `member_blueprint_sharing` row with `share_globally = true` exists for the user (before `V283`: `app_user.share_blueprints_globally`), the user is counted in **both** views for
**every** org unit, even when org-unit membership would otherwise exclude them — so a Staffel
member's blueprint can satisfy an SK order's coverage across org-unit boundaries.

This is a deliberate, user-controlled carve-out to the org-unit scoping ([ADR-0024](../adr/0024-opt-in-global-blueprint-sharing.md));
it preserves the surrounding guarantees:

- **Opt-in only**, default off (`NOT NULL DEFAULT FALSE`); nothing changes for users who do not
  enable it.
- It widens **whose** blueprints are counted, never **who may open** the views — the
  viewer-access gates (`BlueprintAccessPolicy.canAccessBlueprintOverview`,
  `canSeeJobOrderBlueprintOwners`) are unchanged, so a non-member still cannot open either view.
- **Read-only** exposure by **display name only** (`User.getEffectiveName()`, never the `sub` or
  e-mail); it grants no edit rights on the owner's blueprints.
- In both views, an owner shown **only** via this opt-in (not a member of the relevant org unit) is
  marked with a **discreet "not a unit member" hint**, so leadership can tell a cross-unit volunteer
  apart from their own members at a glance. In the admin "all org units" overview scope — where no
  single unit applies — no owner is marked.

The flag is self-service: the user reads / sets it through `GET` / `PUT
/api/v1/blueprints/me/sharing` (JWT-scoped, optimistic-locked), saved in place on the
profile page (REQ-FE-001) next to the payout preference. The two aggregations union the opted-in
users' `owner_user_id`s into their org-unit member set before counting; an owner who is both a member
and a global sharer is counted once.

**Acceptance criteria:**

- [ ] Given a user enables the toggle and owns a required blueprint, when the coverage view of an
  order whose responsible org unit they are **not** a member of is built, then they are counted
  and appear as an owner row.
- [ ] Given the same user, then they appear in the availability overview of a leadership viewer
  who oversees an org unit the user does not belong to.
- [ ] Given the user disables the toggle, then they are removed from both views again.
- [ ] The opt-in never lets a viewer open a view they could not already open (the access gates
  are unchanged), and the owner is exposed by display name only.
- [ ] An owner shown only via global sharing is rendered with a discreet "not a unit member"
  marker in both the availability drill-down and the order-coverage view; a genuine member of the
  relevant unit is not marked. On the availability overview the owner is a chip, and the marker is
  a dashed grey chip whose tooltip carries the explanation and whose screen-reader text carries
  „kein Einheitsmitglied" — the words are not printed visibly there.
- [ ] Given a user who never opts in, then they are counted only in their own org units
  (unchanged behaviour).

**Code links:** [`MemberBlueprintSharings`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/api/MemberBlueprintSharings.java),
[`MyBlueprintSharingController`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/web/MyBlueprintSharingController.java) (`/me/blueprint-sharing`),
[`PersonalBlueprintOverviewService`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/PersonalBlueprintOverviewService.java),
[`JobOrderItemBlueprintOwnersService`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/joborder/internal/JobOrderItemBlueprintOwnersService.java),
[`V163__add_share_blueprints_globally_to_user.sql`](../../backend/src/main/resources/db/migration/V163__add_share_blueprints_globally_to_user.sql) and [`V283__create_member_payout_setting_and_blueprint_sharing.sql`](../../backend/src/main/resources/db/migration/V283__create_member_payout_setting_and_blueprint_sharing.sql);
[`V440__drop_legacy_app_user_member_settings.sql`](../../backend/src/main/resources/db/migration/V440__drop_legacy_app_user_member_settings.sql)
dropped the old `app_user` column.

### REQ-INV-048 — Craftability of own blueprints from "My Inventory" stock

> **Renumbered 2026-09-22:** this requirement was `REQ-INV-019` until 2026-09-22; that id also named the structural tag match for the scmdb.net export in [`blueprint-import-name-matching.md`](blueprint-import-name-matching.md), which keeps it.

The blueprint view annotates each of the caller's owned blueprints with whether and how many times
it can be crafted **right now** from the caller's own stock, the output stats that stock's quality
would deliver, and what is missing — answering "what can I craft now, how often, with what stats,
and what's short?" without opening every recipe by hand ([ADR-0035](../adr/0035-blueprint-craftability-from-own-stock.md), issue #781).

It is **strictly owner-scoped** (JWT `sub`): owned blueprints, stock, and refinery yield all come
from the caller — no other user's data is ever read. It is **read-only** (no migration), computed
over existing data via `GET /api/v1/personal-blueprints/craftability?includeRefinery={false|true}`.

- **Stock source.** The caller's "My Inventory" / "Mein Lager" entries (`InventoryItem` where
  `user == me`, i.e. the `/inventory/my` set — both personal and shared rows the user owns), pooled
  **per material across all storage locations**. This is NOT the free-text personal-inventory
  feature; matching is by the real `Material` FK, so it is exact.
- **Ingredient scope.** **RESOURCE** (commodity) ingredients are evaluated, and so are the **ITEM**
  ingredients the wiki counts in pieces but that resolve to a shared `material` by name — a hand-mined
  gem such as Hadanite or Beradom the wiki models as a non-craftable game item. Such an ITEM is
  **bridged** to its PIECE material (the same bridge the job-order path applies in
  `JobOrderItemService.bridgedMaterial`, so a craftability figure and the order requirement consume
  the identical `material` row) and evaluated as that requirement. A **craftable** ITEM (the output of
  another blueprint — a genuine sub-assembly) and an unresolved ITEM carry no material and are marked
  "not evaluated"; a recipe with no evaluable material requirement at all is reported as not
  assessable ([ADR-0046](../adr/0046-blueprint-craftability-bridges-piece-item-ingredients.md)). The
  bridge is resolved once for the caller's whole owned set (one craftable-output query, one game-item
  load, one material-by-name query) so the cost stays bounded.
- **Qualifying stock.** Only stock at or above a per-material **quality floor** counts toward
  availability **and** the effective quality. The floor is the stricter of (a) the ingredient's
  `min_quality` and (b) the **no-degradation floor**: the lowest quality at which none of the slot's
  stat modifiers would *worsen* the output. Worsening is defined on the multiplier (the only datum
  available — there is no absolute base stat): below neutral (×1.0) for a `higher`-is-better stat,
  above neutral for a `lower`-is-better stat. A modifier that worsens across its entire band imposes
  no floor (it is treated as inherently penalised and ignored) so a recipe never silently becomes
  uncraftable.
- **Craftable count.** Per material the recipe's RESOURCE lines are aggregated into one required
  amount per craft; `N = floor( min over materials of ( qualifying available / required ) )`. The
  binding ("limiting") material is named. A recipe whose groups are a choose-n selection
  (`required_group_count`, REQ-P4K-027) counts only the `n` option groups the caller's inventory
  covers best — most crafts from that group alone first, then the smallest shortfall for one craft,
  then recipe order — so it is craftable when `n` options are covered, and the material breakdown
  and shortfall list only those groups' materials. An optional group (`is_optional`) never counts.
  The inventory-only and the refinery-inclusive figures each select their `n` groups against their
  own stock; the breakdown lists the materials either selection counts, and each row's `counted` /
  `countedWithRefinery` flag says which figures it belongs to, so the page shows and limits by only
  the rows of the current refinery setting. A row's refinery-inclusive figures (shortfall, crafts,
  effective quality) use the refinery-inclusive selection's requirement of that material, which
  can differ from the inventory-only one. The selection is `catalogue.api.RecipeGroupSelection`,
  which the item-order derivation shares (REQ-ORDERS-025).
- **Quantity unit (SCU vs Stück).** A RESOURCE ingredient may resolve to a material whose
  `QuantityType` is `PIECE` rather than `SCU`, and a bridged ITEM ingredient is always a PIECE
  material counted in whole units. The computation is done in the material's **own unit**
  on both sides — `InventoryItem.amount` and the folded-in refinery yield are already piece counts
  for a PIECE material, and the per-craft requirement is **rounded to a whole piece** (the same
  rounding the job-order path applies, the shared `catalogue.api.QuantityTypeRounding.roundForQuantityType`),
  so a recipe never
  demands a fractional piece and the count stays in step with the rest of the app. The breakdown
  carries each material's `quantityType`, so the UI labels every amount "SCU" or "Stück" and formats
  pieces as whole numbers (matching the inventory views); SCU materials keep their fractional amount.
- **Effective quality & projected stats.** The effective ingredient quality is the **SCU-weighted
  average of the best-quality qualifying stock consumed first**, over one craft's requirement. Each
  build slot's stat slider in the detail pane **defaults to** that effective quality (instead of the
  band maximum), so the chips show the stats the user's own material would actually deliver; the
  slider still lets the user explore other qualities. Stat projection reuses the existing modifier
  model verbatim (`computeModifierValue`: ordered segments honoured, else linear across the band).
- **Refinery fold-in.** A view toggle, **default OFF**, folds in the yield of the caller's own
  `OPEN` + `IN_PROGRESS` refinery orders ("not yet completed or cancelled"); the refinery yield's
  quality participates in the effective-quality calculation. Every figure is produced **twice**
  (inventory alone, and with refinery), so the toggle switches client-side without a refetch. A
  blueprint craftable only thanks to the refinery counts as craftable with a caveat (below).
- **UI.** The craftability of every owned blueprint is read once on load (one bulk call) and
  classifies each row into one of four states: **craftable** (count > 0 under the current refinery
  setting), **craftable with a caveat** („Craftbar mit Einschränkung" — the count exists only or
  partly thanks to the refinery, or the recipe has unevaluated ITEM ingredients), **not craftable**
  (count 0) and **not evaluable** („Nicht bewertbar" — no resolved recipe or no evaluable material
  requirement). The master row shows the state as a dot (craftable green, with a caveat the light
  accent colour, the other two grey) and the count as „3×" (a dash when not craftable or not
  evaluable), with the state's name as tooltip. The detail pane opens with a key-figure block — the
  count „3×", „Craftbar" / „Nicht craftbar" / the not-evaluable reason, and a line „limitiert durch
  <Material>, <Material>" naming every material whose own count equals the blueprint's count, plus „Raffinerie eingerechnet" / „nur dank Raffinerie" / the ITEM hint where they
  apply, its edge green, the accent colour, or grey by state — followed by the ingredients table
  „Material · Bedarf · Vorrat · Qualität": the per-craft need, the qualifying stock (marked short or
  limiting, every limiting material alike; a short cell adds „fehlt n“ beneath the stock), and the effective quality as a bar on 0–1000 with its value (the column head explains
  „SCU-gewichtete Qualität deines qualifizierenden Vorrats"). The toolbar's switch **„Raffinerie
  einrechnen"** is the refinery fold-in, and its segment **„Alle n · Craftbar n"** is the
  **"show only craftable" view filter** — client-side, default „Alle", hiding every master row that
  is neither craftable nor craftable with a caveat; the „Craftbar" count is recomputed whenever the
  data or the refinery switch changes. It is a pure view filter over the already-fetched craftability
  data (no refetch), honours the refinery switch (a refinery-only craftable blueprint passes the
  filter iff the switch is on) and combines (AND) with the search; like the switch it lives outside
  the swapped list fragment, so its state survives an add / import / remove re-render. Both are
  remembered per browser (`localStorage` `personal_blueprints_toggles`). Follows the DAS KARTELL
  master-detail design, responsive across all four device classes, all strings via i18n (de + en +
  fallback). The missing amount of a short stock cell is in the material's unit.

**Acceptance criteria:**

- [ ] Given the caller owns a blueprint and enough qualifying RESOURCE stock, then the row and
  detail show „N×" with `N = floor(min over materials of available/required SCU)`, pooled across
  all locations.
- [ ] Given a material has stock spread over several quality tiers, then the reported effective
  quality is the SCU-weighted average of the best-quality stock consumed first over one craft, and
  the slot slider defaults to it.
- [ ] Given stock below an ingredient's `min_quality` or below the no-degradation floor, then that
  stock does not count toward availability or the effective quality.
- [ ] Given a not-fully-craftable blueprint, then the detail's ingredients table marks the short
  materials with the missing amount („fehlt n“) and the row shows a grey dot and a dash.
- [ ] Given a RESOURCE ingredient that resolves to a `PIECE`-quantity material, then its required /
  available / missing amounts are computed in whole pieces and the required and available ones are
  displayed labelled "Stück" (the per-craft requirement rounded to a whole piece), not as fractional
  SCU; the missing amount („fehlt n“) is printed in the same unit.
- [ ] Given the refinery switch is on, then the caller's `OPEN` + `IN_PROGRESS` refinery yield is
  added (quantity and quality), counts are recomputed, and a blueprint craftable only or more often
  via refinery is shown as craftable with a caveat („nur dank Raffinerie" when it needs the refinery
  at all).
- [ ] Given the segment stands on „Craftbar", then the list shows only rows currently craftable
  (with or without a caveat); not-craftable and not-evaluable rows are hidden, the filter combines
  with the search text, and turning the refinery switch on additionally reveals the refinery-only
  craftable rows.
- [ ] Given a recipe with a non-craftable PIECE-material ITEM ingredient (a hand-mined gem such as
  Hadanite or Beradom), then it is bridged to that material and evaluated like a RESOURCE PIECE
  requirement (required / available in whole "Stück", and it can be the limiting material);
  a craftable sub-assembly or an unresolved ITEM is marked "not evaluated", and a recipe with no
  evaluable requirement reports as not assessable.
- [ ] Everything is owner-scoped by JWT `sub`; no other user's blueprints, stock, or refinery
  orders are visible.

**Code links:** [`BlueprintCraftabilityService`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/BlueprintCraftabilityService.java),
[`BlueprintModifierMath`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/BlueprintModifierMath.java),
[`PersonalBlueprintController#craftability`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/web/PersonalBlueprintController.java),
[`InventoryCraftableStock#ownedStockSlices`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/inventory/internal/InventoryCraftableStock.java)
(the blueprint's `CraftableStockSource`),
[`RefineryOrderQueryService#pendingYieldSlices`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/refinery/internal/RefineryOrderQueryService.java),
[`BlueprintCraftabilityDto`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/BlueprintCraftabilityDto.java),
[`PersonalInventoryBlueprintsPageController#craftability`](../../frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/blueprint/web/PersonalInventoryBlueprintsPageController.java),
[`personal-inventory-blueprints-recipe.js`](../../frontend/src/main/resources/static/js/personalinventory/personal-inventory-blueprints-recipe.js).

### REQ-INV-049 — Import preview: auto-selected top suggestion, honest include checkbox

> **Renumbered 2026-09-22:** this requirement was `REQ-INV-021` until 2026-09-22; that id also named the seeded aliases for localised (German-suffix) client names in [`blueprint-import-name-matching.md`](blueprint-import-name-matching.md), which keeps it.

In the JSON-import preview modal (REQ-INV-010) every parsed row carries an **include checkbox** that
is the single source of truth for what "Anwenden" imports: a row is imported **iff** its checkbox is
ticked **and** it has resolved to a product. The two states must never disagree — a ticked row always
carries a resolved `product_key`, an unresolved row is never ticked. The preview groups rows by match
status:

- **Auto-matched** (exact / alias / structural tag — REQ-INV-006/047/019 of
  [`blueprint-import-name-matching.md`](blueprint-import-name-matching.md)) — carry their resolved
  product and render ticked.
- **Suggestions** (a fuzzy candidate set, no exact match) — **auto-select their top suggestion**: the
  row resolves to the highest-ranked candidate (the name already displayed) and renders ticked, so a
  plain "Anwenden" imports the suggested match with no extra confirm click. The user may pick a
  different suggestion / search hit (which re-points the row's product and keeps it ticked) or untick
  the row to skip it. A suggestion-less row (none offered) resolves to nothing and stays unticked.
- **Unmatched** — resolve to nothing and render unticked; the row becomes ticked only after the user
  picks a product via the inline search.
- **Already owned** — rendered disabled, never re-imported.

*Why:* the previous preview pre-ticked suggestion rows but left them unresolved, so "Anwenden"
silently skipped them unless the user first clicked the suggestion button — even though the suggested
name was already shown (issue #824). Tying the checkbox to a resolved product, and defaulting a
suggestion to its top candidate, makes "ticked ⇒ will be imported as shown" always true. "Anwenden"
still learns a `blueprint_external_alias` for every resolved pick (REQ-INV-020 in
[`blueprint-import-name-matching.md`](blueprint-import-name-matching.md)), so a confirmed
suggestion auto-matches on the same member's next import. Other members receive a global alias after catalogue review (REQ-INV-014).

**Acceptance**

- [ ] A suggestion row renders ticked with `data-key` set to the top suggestion's product key, and
  "Anwenden" with no further interaction imports it as that product.
- [ ] Picking a different suggestion / search hit re-points the row's product and leaves it ticked;
  unticking excludes it from "Anwenden".
- [ ] An unmatched row (no suggestion) renders unticked with no product key and is excluded from
  "Anwenden" until the user resolves it; a suggestion-less suggested row likewise stays unticked.
- [ ] No row is ever submitted while ticked-but-unresolved or unticked-but-resolved (checkbox ⇔
  resolved product).

**Enforced by:** manual Preview verification (no JS unit-test harness in CI; the JS is lint-gated by
eslint/prettier and the server-side apply contract — blank/unresolvable picks skipped — by
`BlueprintImportServiceTest`) · **Code:**
[`personal-inventory-blueprints-import.js`](../../frontend/src/main/resources/static/js/personalinventory/personal-inventory-blueprints-import.js)
(`renderRow`, `apply`),
[`BlueprintImportService#applyImport`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/BlueprintImportService.java)
· **Issues:** [#824](https://github.com/krt-profit/basetool/issues/824)

### REQ-INV-022 — Admin twin shares the member page's design-system surface

The ADMIN-gated twin `/admin/personal-blueprints` (`AdminPersonalBlueprintsPageController`) — which
lets an administrator pick a member and manage that member's owned blueprints — MUST render on the
same DAS KARTELL design-system components as the member page (REQ-INV-008…010), not the legacy
table/dialog markup it had drifted to. Specifically:

- the owned-blueprint list renders on the DS `.data-table` (shared canonical table treatment), with
  the empty result as a centred `.krt-pi-empty` cell;
- the note-edit, remove-confirm and JSON-import dialogs use the `.krt-modal*` frame (head / body /
  foot, icon close with `aria-label`, exactly one filled CTA + ghost cancel, Esc) — never native
  `.modal` / `.modal-content` / `.close (×)`; the remove confirm is `.krt-modal--danger` with a
  `.btn-danger` CTA naming the product (no `.krt-danger !important`);
- the multi-select staging tokens render as DS `.chip.chip--primary` (the shared `renderStaging`
  emits one chip path for both pages); and
- the ADMIN-mode banner is a flat primary tint — no gradient, which the DS reserves for the greeting
  banner.

The admin-only member `<select>` is the one extra element and intentionally stays a full reload
(switching the member changes the per-user endpoints embedded in the inline script, which a fragment
swap cannot refresh); the owned-list `?q=` filter is an in-place fragment swap of `#bp-results`
(REQ-FE-002), and the edit / remove / import flows reuse the member page's wiring verbatim
(`data-trigger`, IDs, optimistic-lock `version`, CSRF hidden inputs, CSP nonces).

*Why:* the twin was the largest remaining design-system gap between the two pages (legacy
`.krt-table`, `.modal`+`.close (×)` dialogs, `.btn krt-danger !important`, the bespoke `.krt-bp-chip`
and a gradient banner). Putting it on the shared components removes that gap and keeps a single chip
implementation rather than a second bespoke one.

**Acceptance**

- [ ] The owned-blueprint list renders as a `.data-table`; no `.krt-table` / `.krt-pi-table` remains
  on the page.
- [ ] All three dialogs use `.krt-modal-overlay` / `.krt-modal`; the remove confirm is
  `.krt-modal--danger` with a `.btn-danger` CTA, and no `.modal` / `.close (×)` / `.krt-danger`
  remains.
- [ ] Staged selections render as `.chip.chip--primary`; the admin banner has no gradient.
- [ ] The member `<select>`, the `#bp-results` filter swap (REQ-FE-002), and the edit / remove /
  import flows keep working unchanged.

**Enforced by:** [`AdminPersonalBlueprintsPageControllerMvcTest`](../../frontend/src/test/java/de/greluc/krt/profit/basetool/frontend/blueprint/web/AdminPersonalBlueprintsPageControllerMvcTest.java)
(admin gate + `fragment=results` swap target), the frontend lint gates
(`htmlhint` / `stylelint` / `eslint` / `prettier`) and `MessageBundleConsistencyTest` (DE/EN/default
i18n) · **Code:**
[`blueprint/admin/personal-blueprints.html`](../../frontend/src/main/resources/templates/blueprint/admin/personal-blueprints.html),
[`personal-inventory-blueprints.js`](../../frontend/src/main/resources/static/js/personalinventory/personal-inventory-blueprints.js)
(`renderStaging`), [`personal-inventory.css`](../../frontend/src/main/resources/static/css/personalinventory/personal-inventory.css)

### REQ-INV-023 — "Delete all my blueprints" one-click clear

The blueprint page (`/personal-inventory/blueprints`) offers a single control that clears the
caller's **entire removable owned-blueprint set** in one action, so a user who wants to start over
(e.g. before a fresh SCMDB import) does not have to remove blueprints one by one.

- **Scope = removable only.** The clear preserves the auto-granted **default blueprints**
  (REQ-INV-016) exactly as the per-row remove guard (`requireRemovable`) does: it deletes every owned
  row whose `product_key` is **not** in the `default_blueprint` set and leaves the defaults intact
  (they would only be re-provisioned anyway). A set of only defaults (or an empty set) clears nothing.
- **Owner-scoped, from the token.** `DELETE /api/v1/personal-blueprints` derives the owner from the
  token (`@CurrentUserId`, the caller's `app_user.id`), never the request, and removes only that
  caller's rows. It returns the number of removed blueprints (`PersonalBlueprintBulkDeleteResult`)
  so the UI can confirm the outcome. Implemented as one set-based bulk delete
  (`PersonalBlueprintRepository#deleteRemovableByOwnerUserId`) — no per-row `@Version` churn.
- **Guarded, in-place, no reload.** The control opens a `.krt-modal--danger` confirm that names the
  consequence ("removes all your blueprints; defaults are kept; cannot be undone"). On confirm the
  form write goes through `krtFetch.submitForm` (the form-write standard, REQ-FE-002) and the
  collection card re-renders in place (REQ-FE-001/005) with a "{n} Blueprints entfernt" toast — no
  full-page reload; the classic `POST → redirect` is the no-JS fallback. The control is the danger
  item „Alle löschen …" in the page head's ⋯ menu; it hides itself once nothing removable remains (it lives outside the swapped
  fragment, so `recountAndSync` re-toggles it on every list swap).
- **Not audited.** Personal blueprints are not part of the audited `PERSONAL_INVENTORY` area (which
  covers `PersonalInventoryItem` stock only); like the existing single remove, the bulk clear logs at
  INFO and records no audit event.

**Acceptance criteria:**

- [ ] Given a user owns removable blueprints plus defaults, when they confirm "delete all", then the
  removable rows are gone, the defaults remain, and the toast/return count equals the number removed.
- [ ] Given a user owns only defaults (or nothing), then the control is hidden and a direct `DELETE`
  removes nothing (count `0`).
- [ ] The clear is owner-scoped: another user's blueprints are never touched.
- [ ] On success the list re-renders in place (no full-page reload); the no-JS path redirects with a
  success toast.

**Code links:** [`PersonalBlueprintController#deleteAll`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/web/PersonalBlueprintController.java),
[`PersonalBlueprintService#deleteAllOwn`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/PersonalBlueprintService.java),
[`PersonalBlueprintRepository#deleteRemovableByOwnerUserId`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/api/PersonalBlueprintRepository.java),
[`PersonalInventoryBlueprintsPageController#deleteAll`](../../frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/blueprint/web/PersonalInventoryBlueprintsPageController.java),
[`personal-inventory-blueprints.js`](../../frontend/src/main/resources/static/js/personalinventory/personal-inventory-blueprints.js)
(`submitDeleteAll`).

### REQ-INV-024 — Admin "delete all users' blueprints" global purge

The admin blueprint surface (`/admin/personal-blueprints`) offers a **global purge** that clears the
removable owned blueprints of **every** user at once — a maintenance/reset tool for administrators.

- **Scope = removable only, all owners.** Like REQ-INV-023 it preserves the auto-granted defaults
  (REQ-INV-016), deleting every user's owned rows whose `product_key` is not in the `default_blueprint`
  set, so the purge never fights the default-provisioning sweep. One set-based bulk delete
  (`PersonalBlueprintRepository#deleteAllRemovable`); the removed count is returned.
- **ADMIN-gated.** `DELETE /api/v1/personal-blueprints/admin`, `@PreAuthorize("hasRole('ADMIN')")`; a
  non-admin is rejected with 403. The service logs the purge at WARN.
- **Explicit-warning guard (wipe-reset-grade).** Because it removes data across all users, the control
  is a distinct danger zone (always visible, independent of the member picker) whose **type-to-confirm**
  modal keeps the submit disabled until the administrator types the confirmation token (`LOESCHEN`),
  mirroring the Kartellbank wipe-reset hurdle. On confirm the form write goes through
  `krtFetch.submitForm` (the form-write standard, REQ-FE-002) with a
  "{n} Blueprints entfernt" toast; if a member's owned list is on screen it re-renders that fragment in
  place (REQ-FE-002) — no full-page reload; the classic `POST → redirect` is the no-JS fallback.
- **Not audited** (see REQ-INV-023).

**Acceptance criteria:**

- [ ] Given several users own removable blueprints plus defaults, when an admin confirms the purge,
  then every user's removable rows are gone, all defaults remain, and the returned/toasted count
  equals the total removed.
- [ ] The purge submit stays disabled until the exact token is typed; a non-admin call returns 403.
- [ ] After the purge, a member's owned-list fragment re-renders in place (no full-page reload); the
  no-JS path redirects with a success toast.

**Code links:** [`AdminPersonalBlueprintController#deleteAllForAllUsers`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/web/AdminPersonalBlueprintController.java),
[`PersonalBlueprintService#deleteAllForAllUsers`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/internal/PersonalBlueprintService.java),
[`PersonalBlueprintRepository#deleteAllRemovable`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/blueprint/api/PersonalBlueprintRepository.java),
[`AdminPersonalBlueprintsPageController#deleteAllUsers`](../../frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/blueprint/web/AdminPersonalBlueprintsPageController.java),
[`admin-personal-blueprints-purge.js`](../../frontend/src/main/resources/static/js/personalinventory/admin-personal-blueprints-purge.js).

### REQ-INV-038 — VerseKit link beside the import

The desktop **Basetool SC Extractor** is discontinued and its repository archived; **VerseKit**
offers its features and syncs blueprints with the Basetool. The page head therefore carries the way
to VerseKit directly next to the import trigger, so a member does not have to leave the tool and
search for it.

- Renders as `<a id="krt-bp-versekit-link" class="overflow-menu__item" role="menuitem">` with the
  `#krt-icon-download` glyph and an external-link mark, as the **first item of the page head's ⋯
  menu**, directly beside the „Importieren" button and above the delete-all danger item, so import
  and "get the importer" stay one reach apart.
- Targets `https://versekit.xharig.com/`. The URL is hardcoded in the template, matching the
  existing external-link pattern of [`kernel/fragments/footer.html`](../../frontend/src/main/resources/templates/kernel/fragments/footer.html)
  (handbook / repository links) — no configuration property, no backend round-trip.
- Opens in a new tab (`target="_blank"` with `rel="noopener noreferrer"`), so the collection, the
  staged selection and any open detail pane survive the click.
- Lives in the page head **outside** the swapped `#krt-bp-list` fragment, so it is unaffected by
  every batch-add / import / remove re-render (REQ-FE-005). It carries no state and triggers no
  mutation, so there is nothing to live-update and nothing to audit.
- Label and tooltip come from the **shared** bundle keys `versekit.link.button` /
  `.title` (DE + EN) rather than a page-scoped key: the refinery create page carries the same
  control next to its screenshot import (`REQ-REFINERY-021`,
  [`refinery-screenshot-import.md`](refinery-screenshot-import.md)), and the two must not
  drift apart in wording or target URL.

**Acceptance criteria:**

- [ ] The Blueprints page renders the link as the first item of the page head's ⋯ menu, pointing at
  `https://versekit.xharig.com/`.
- [ ] The link opens in a new tab and carries `rel="noopener noreferrer"`.
- [ ] After an in-place list re-render the link is still present and unchanged.

**Code links:** [`blueprint/personal-inventory-blueprints.html`](../../frontend/src/main/resources/templates/blueprint/personal-inventory-blueprints.html),
[`PersonalInventoryBlueprintsPageControllerMvcTest`](../../frontend/src/test/java/de/greluc/krt/profit/basetool/frontend/blueprint/web/PersonalInventoryBlueprintsPageControllerMvcTest.java).

### REQ-INV-051 — Every blueprint mutation is audited

Every change to blueprints writes exactly one event to the **Blueprints** audit area
(`AuditDomain.BLUEPRINT`, REQ-AUDIT-001), whichever channel made it — the web, the app, an admin on
another member's set, the import, the sharing opt-in, the default set and its provisioning, and a
connected application's writes through the exchange API (REQ-XCH-015), attributed to that client
(REQ-AUDIT-005). A run that changed nothing records nothing; provisioning writes
one summary event per run, never one per granted row. The subject is the blueprint labelled by its
catalogue product name; the details hold the product key, counts and changed field names, never the
member's note.

**Acceptance**

- [x] Add, batch add, edit, remove, remove all, import, sharing change, global purge, default add and
  remove and provisioning each record one event, and only when they changed something.
- [x] The Blueprints tab in the admin audit viewer lists, filters, exports and purges the area.
- [x] An exchange add and remove each record one event carrying the client's id.
  *`ExchangeBlueprintWriteControllerTest`.*

**Enforced by:** `PersonalBlueprintServiceTest`, `BlueprintImportServiceTest`,
`ExchangeBlueprintWriteControllerTest`,
`DefaultBlueprintServiceTest`, `DefaultBlueprintProvisioningServiceTest`, `UserServiceTest`,
`AuditReportServiceTest`, `AdminAuditLogPageControllerTest`, `AuditReportProxyControllerTest` ·
**Code:** `PersonalBlueprintService`, `BlueprintImportService`, `DefaultBlueprintService`,
`DefaultBlueprintProvisioningService`, `UserService#updateUserShareBlueprintsGlobally` · **Issues:**
#2098 (epic #2078).

### REQ-INV-054 — Every owned blueprint records where it came from

An owned blueprint carries its **source** — `LOG`, `MANUAL`, `IMPORT`, `DEFAULT` or `OTHER` — and,
when an exchange client added it, that client's id (`personal_blueprint.source`,
`source_client_id`, `V255`). Every write path sets it: an add or batch add in the web, the app or by
an admin is `MANUAL`, the file import's apply `IMPORT`, the default provisioning `DEFAULT`, and an
exchange `add` the source its `provenance` names (`log`, `manual`, `import`; `default`, anything else
and none are `OTHER`, since a default grant is the server's alone). Rows older than the record keep
no source, except default products, which the migration marks `DEFAULT`. The source is never
changed afterwards. „Meine Blueprints" shows it in the detail pane as a chip beside the name
(„Spiel-Log · VerseKit", the full line „Herkunft: Spiel-Log über VerseKit" as its tooltip; amended
2026-10-03, website overhaul phase 3 — it was a line of text before), the exchange feed publishes it
as `provenance.source` (REQ-XCH-015), and the member's
responses carry `source`, `sourceClientId` and `sourceClientName`.

**The client is shown by its name.** `sourceClientName` is the client's registry display name
(`exchange_client.display_name`), read live, so a renamed client shows its new name. It is absent
when no client added the entry, and also when the client id is no longer registered; the server does
not fall back, so the field only ever holds a name. A reader shows the name and falls back to
`sourceClientId` when it is absent („über versekit"). No name is kept on the row. The same field is
in every response that carries the entry: the member's and the admin's list
(`/api/v1/personal-blueprints/admin/{userId}`), the single add and the update. A list resolves the
names of all its rows in one registry query, and none when no row came from a client.

**Acceptance**

- [x] A hand add, a batch add, an import and a default grant record `MANUAL`, `MANUAL`, `IMPORT` and
  `DEFAULT`. *`PersonalBlueprintProvenanceTest`.*
- [x] An exchange add records the client and the named source, a client's `default` as `OTHER`.
  *`ExchangeBlueprintWriteControllerTest`.*
- [x] The feed publishes a recorded source and leaves an unrecorded one out.
  *`ExchangeBlueprintControllerTest`.*
- [x] The add, the update, the member's list and the admin's list name a registered client, and
  leave the name out for an unregistered client, a client removed from the registry, and an entry
  no client added. *`PersonalBlueprintProvenanceTest`.*
- [x] A list names all its clients with one registry query, and makes none without a client.
  *`PersonalBlueprintServiceTest`.*
- [x] The page carries the name beside the id and leaves it out when it is absent.
  *`PersonalInventoryBlueprintsPageControllerMvcTest`.*

**Code:** `BlueprintSource`, `PersonalBlueprintService#add`, `BlueprintImportService`,
`PersonalBlueprintRepository#grantDefaultBlueprintsTo…`, `ExchangeBlueprintWriteService`,
`ExchangeBlueprintFeedService`, `ExchangeClientRepository#findDisplayNamesByClientIdIn`,
`personal-inventory-blueprints-recipe.js` `describeSource` / `sourceChipText` · **Issues:** #2084 (epic #2078), #2231.

### REQ-INV-069 — The stat contribution shows the crafted item's values, not only the factor

The recipe's stat chips (REQ-INV-009) show, for every stat whose crafted-item base value is stored
(REQ-P4K-030), the base value and the value the slider's quality yields — „Integrity 550 → 605"
with the factor's change „+10 %" beside it in grey. A stat without a stored base value shows that
change alone.

- **The data.** The recipe endpoint (`GET /api/v1/personal-blueprints/{id}/recipe`) carries
  `baseStats`: the representative recipe's crafted item's base values, each with its `propertyKey`,
  `baseValue`, `unit` (`NONE`, `PERCENT`, `CELSIUS`, `METER`, `METER_PER_SECOND`,
  `ROUNDS_PER_MINUTE`) and `source` (`P4K`, `SCWIKI`; REQ-P4K-030); empty when none is stored or
  the recipe names no crafted item. A chip finds its value by the modifier's `propertyKey`.
- **The value.** The value at a quality is the base value times the factor
  `computeModifierValue` yields (REQ-INV-009, unchanged), for every unit alike: a negative base —
  the lowest tolerated temperature — moves away from zero as the factor grows, which is the
  direction the factor means. It updates live with the slider; without a slider band the chip shows
  the value at the maximum factor.
- **The text.** The unit stands once, after the value („-61 → -67,1 °C", „30 → 36 %",
  „650 → 683 Schuss/min"); a percentage is a fraction scaled to 0–100. A number is whole from 100,
  has one decimal from 10, two from 1 and three significant digits below. The chip's tooltip adds
  „Grundwert → Wert bei der gewählten Qualität" and the value's source, „Quelle: P4K" or „Quelle:
  SC Wiki", to the better-direction hint; no build stamp stands beside the values. Unit labels and
  the tooltip come from the DE/EN bundles.
- **The factor.** Every factor in the recipe — beside a value, alone on a chip, and in the hint
  „(1000 → +5 %)" — reads as the signed change it makes: `1.1` is „+10 %", `0.95` „-5 %", `1`
  „±0 %", with at most one decimal.
- **The summand.** A P4K modifier whose `valueKind` is `ADDITIVE` (REQ-P4K-027) carries summands,
  not factors: its value is the base value plus the summand („3 → 4"), its change the signed summand
  in the stat's unit when the base value names one („+1", „-0,5", „+2 °C"; a percentage scaled to
  0–100), never a percentage factor; the admin blueprint page shows it as „+1" instead of „×1.00".
  The contract gives a summand no unit of its own. A Wiki modifier (`valueKind` `null`) and a
  `MULTIPLIER` one carry factors.
- **Fire modes.** The recipe endpoint also carries `weaponModes`: the crafted weapon's entries per
  fire mode and ammunition in list order (REQ-P4K-030,
  [ADR-0449](../adr/0449-a-weapons-damage-and-fire-rate-are-stored-per-fire-mode-and-ammunition.md)),
  empty when none is stored. When an entry states a damage, the `weapon_damage` chip shows its
  change alone, and below the block's chips one labelled chip line per entry shows the values at
  the slider's quality; the same holds for `weapon_firerate` and the fire rate. The line's key
  names the mode by its number from 1 and its kind, the ammunition when the weapon fires more than
  one, and the projectiles per discharge when more than one („Modus 1 · Bedingt · Primärmunition ·
  8 Projektile"). A damage shows per projectile and per discharge („Schaden je Projektil 5,75 →
  6,9", „Schaden je Schuss 46 → 55,2"), or once for one projectile; a beam's damage shows per
  second („Schaden je Sekunde 3150 → 3465"), without a fire rate, followed by its damage ranges,
  which no quality changes („Voller Schaden bis 60 m", „Kein Schaden ab 180 m", or „Reichweite
  10 m" when both are equal; an unstated range is left out); a fire rate shows in Schuss/min. A
  tool beam's line shows its own values, which no quality changes: a salvage or repair beam's
  („Bergen/Reparieren") „Reparaturrate", „Schadensbild-Reparatur" and „Materialeffizienz", a
  healing beam's („Heilen") „Dosis" in mSCU/s and a gathering beam's („Sammeln") „Sammelrate"; a
  tractor beam's line reads „Traktorstrahl". A crafted mining laser's values (`miningLaser`,
  REQ-P4K-105) follow the entries in a line of their own, keyed „Laser", which no quality changes:
  „Mindestleistung" as a share of full power („10 %") and each stated modifier as a signed change
  („Instabilität +10 %", „Optimales Ladefenster +60 %", „Optimale Laderate +20 %", „Widerstand
  -30 %", „Splitterschaden", „Clusterfaktor", „Katastrophale Laderate", „Inertes Material -40 %").
  The quality applies to every entry alike: the value per projectile or per second is the base
  value times the factor (plus the summand), the value per discharge that times the projectiles. An
  entry that states none of the block's values keeps its line with „kein Wert im Katalog". A weapon
  without entries, or whose entries state neither value, keeps the single value of `baseStats`.
  A projectile entry's line also shows its base values as the p4kx weapon projection derives them
  (`alpha`, `nominalDps`, `flightDistance`; REQ-P4K-030): „Alpha 46", „DPS 295" and „Flugweite
  600 m", each stated value only, before any ingredient quality, with the tooltip „Basiswert ohne
  Zutat-Qualität" and the source. A burst, charged, beam or tool entry shows none of them. A sequence
  shows „DPS der Abfolge", the damage per second of all its steps, on each of its entries, with the
  mark „geschätzt" and the assumption of REQ-LCALC-001; without a value by REQ-LCALC-004 it shows none.

*Amended (#2927, #3040;
[ADR-0342](../adr/0342-blueprint-stat-base-values-come-from-the-p4k-catalogue-and-the-sc-wiki-fills-gaps.md)):*
a base value comes from the P4K catalogue, or from the SC Wiki where the catalogue has none
(REQ-P4K-030), and the tooltip names that source.

**Acceptance**

- [x] The recipe response carries the crafted item's base values with their source, sorted by
  property key, and none without a crafted item. *`BlueprintProductServiceTest`.*
- [x] The value is base times factor; the text is unit-aware and scales a percentage; a missing
  factor shows „?"; a factor reads as a signed percentage, a summand as a signed value in the
  stat's unit. *`blueprint-stats.test.mjs` (`:frontend:testBlueprintStatsJs`).*
- [x] The frontend mirror follows the contract. *`FrontendDtoContractTest`.*
- [x] The recipe response carries the crafted weapon's fire-mode entries in list order.
  *`BlueprintProductServiceTest`.*
- [x] A weapon's entries replace the single damage or fire rate; each entry gets a line keyed by
  mode, kind, ammunition and projectiles, with the damage per projectile and per discharge, a beam's
  damage per second and the fire rate at a quality, a beam's damage ranges beside its damage, a tool
  beam's own values, and an entry without values names that.
  *`blueprint-weapon-modes.test.mjs`
  (`:frontend:testBlueprintWeaponModesJs`).*
- [x] The recipe response carries a crafted mining laser's values, and a laser line with its
  throttle minimum and signed modifiers follows the entries; a laser without values adds none.
  *`BlueprintProductServiceTest`, `blueprint-weapon-modes.test.mjs`.*
- [x] A projectile entry's line shows its base alpha, damage per second and flight distance in
  metres; a charged entry without them shows none. *`blueprint-weapon-modes.test.mjs`,
  `BlueprintWeaponModeDtoTest`.*

**Code:** `BlueprintStatBaseDto`, `BlueprintWeaponModeDto`, `BlueprintMiningLaserDto`,
`BlueprintProductService#resolveRecipe`,
`personal-inventory-blueprint-stats.js`, `personal-inventory-blueprint-weapon-modes.js`,
`personal-inventory-blueprints-recipe.js` `renderQualityBlock` / `appendModifierAffects` /
`showChipValue` · **Decision:** ADR-0309, ADR-0342, ADR-0449 · **Issues:** #4005, #4129

### REQ-INV-070 — A personal blueprint is keyed by its produced item's GUID

A member owns a **product** — what a blueprint produces — not a single recipe record. Its key is
the DataForge GUID of the produced item, which the P4K import stores as `producedItemGuid` on the
`blueprint` row, so the key does not depend on a matched `game_item` row. Only the DataForge GUID
counts, never a Wiki UUID. A name is used only to resolve to that key.

- **Game.log resolution.** The name chain stays — scmdb `tag`, normalised name, alias, pack-tag
  strip, fuzzy — and ends at a GUID. A name that resolves to several GUIDs is `SUGGESTED` with the
  candidates; the member picks, and the pick is learned as a personal alias. No match stays `UNMATCHED` /
  `SUGGESTED`.
- **Existing rows.** A backfill maps `product_key` → `blueprint.output_name` → produced-item GUID. A
  row that resolves to no GUID or to several keeps its name key as a fallback, goes on the review
  list of the P4K change report
  ([ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md)),
  and is upgraded by a later P4K run that resolves it.
- **Fallback meets GUID.** When a member holds a fallback row and the same product arrives by GUID,
  the two merge into one GUID row: the earliest `acquired_at`, the note kept, the fallback row
  removed. The merge is audited in the Blueprints area (REQ-INV-051).
- **One key.** `blueprint_external_alias`, `default_blueprint`, the material exchange's
  `item_product_key`, the exchange change feed's entity key and journal, and the audit details move
  to the GUID key in the same step; there is no translation layer. The exchange carries the key as
  `guid` and deprecates `bt` (REQ-XCH-015).

**Acceptance**

- [x] A name that resolves to one GUID is stored under that GUID; one that resolves to several is
  `SUGGESTED` with the candidates, and the pick is learned as a personal alias.
- [x] The backfill keys every resolvable row by GUID and keeps the name key, with a review case, for
  the others; a later run that resolves such a row upgrades it.
- [x] A fallback row and a GUID row of the same product merge into one GUID row with the earliest
  date and the note, and the merge writes one audit event.

`product_key` holds the GUID's lower-case text for a GUID-keyed product and the normalised name
for a fallback row (`ProductKeys`). The backfill runs inside every P4K APPLY, after the
reconcilers and the sweep (`PersonalBlueprintKeyUpgrade`, behind the catalogue's
`ProducedItemGuidFollower`): a name key held by a member, the default set, an alias, a
Materialbörse offer or request, or the exchange feed and journal moves when exactly one active
product carries that name and a GUID. The merge keeps the GUID row's note, or the fallback row's
when the GUID row has none. "The audit details move" means every event from the move on carries the
GUID key; the audit history is append-only, so events written before a move keep the key they
recorded, and the
move itself is audited (`BLUEPRINT_PRODUCT_KEYS_UPGRADED` per run, `BLUEPRINT_PRODUCT_MERGED` per
merge). The key is the produced item's GUID, not a `game_item` id, so a Wiki/UEX item merge and
its `game_item_redirect` leave it untouched.

**Enforced by:** `PersonalBlueprintKeyBackfillTest`, `BlueprintImportServiceTest`,
`ProductKeysTest` · **Code:** `ProductKeys`, `PersonalBlueprintKeyUpgrade`,
`BlueprintProductService#productsByNameKey` · **Issues:** #2893

### REQ-INV-074 — Values by crafting quality follow p4kx formula version 1

The Basetool computes a crafted item's values at the chosen ingredient qualities itself, by the
p4kx formula contract `docs/catalog-combat-quality.md`, `formulaVersion` 1
([ADR-0464](../adr/0464-values-by-crafting-quality-follow-the-p4kx-formula-contract.md)), so that
it and VerseKit show the same numbers.

- **Input.** One tier of a blueprint with its branch chosen:
  - its active recipe positions (REQ-P4K-027);
  - the modifiers of those positions, in depth-first cost order and authored modifier order, each
    bound to the value it changes;
  - the values an unchosen branch could change;
  - the chosen qualities per position.
- **Quality.** A quality is an integer from 0 through 1000. An active position without one takes
  500, which is evaluated like any other quality, not as the factory value.
  - A quality that is no such integer is `invalidQuality`.
  - Two qualities for one position are `duplicateSlot`.
  - A quality for a position that is not active is `unknownSlot`.
  - Each of these yields no crafted values at all.
- **Range.**
  - The first segment with both quality bounds whose upper bound is at least the quality is used.
    Once reached, the last readable segment is used.
  - A step takes its start value, else its end value.
  - A linear segment interpolates with `t` clamped to 0…1, and `t` is 0 for a segment of zero
    width.
  - Without segments, the band is interpolated linearly, even for a step.
  - A chosen segment missing a value, or a list with no readable segment, is `unsupportedRange`.
  - A fractional endpoint written by the catalogue is narrowed to binary32 again; an integral one
    stays exact.
- **Combination.** Per value, in order:
  - Factors start at 1, and each adds `v − 1`; the base is multiplied once.
  - Summands are each rounded to the nearest integer, ties to even, then summed exactly and added
    once. A sum with no exact binary64 value is `unsupportedNumeric`.
  - Factors and summands on one value, or different properties on one value, are
    `unsupportedOverlap`.
  - A value an unchosen branch could change is `selectionRequired`.
  - A value no modifier names keeps its base (`unchanged`).
  - An unstated base is `missingInput`.
  - A result that is not finite is `invalidTargetValue`.
- **Weapon values.** Per damage channel:
  - alpha is `(d × n) × m`;
  - the damage per second is `(alpha × r) / 60`;
  - the flight distance is speed times lifetime;
  - each is computed from the adjusted inputs, with its own outcome: an unstated input is
    `missingInput`, an input outside its domain is `invalidInput`, a result that is not finite is
    `invalidTargetValue`;
  - a fire-rate error leaves alpha and the flight distance available;
  - a fire sequence has the damage per second of all its steps by `formulaVersion` 3, computed as the
    loadout calculator computes it (REQ-LCALC-004): each step's alpha at the quality over the delays.
    A damage quality changes it, a fire-rate quality does not, since the formula leaves the delays as
    they are.
- **Arithmetic.** Plain binary64, without fused multiply-add or display rounding.
- **Other modules** ask `blueprint.api.CraftedItemValues` for the values of the item a blueprint
  crafts, at a branch and qualities per recipe position. The answer is that of the recipe view
  (REQ-INV-075), with the assumptions of every value. They can also ask for the effects themselves
  and apply them to values of their own, as the loadout calculator does (REQ-LCALC-003).

**Acceptance**

- [x] Every part of every case of the p4kx vectors `catalog-combat-quality-v1.json` (vendored from
  p4kx `v0.5.7`) yields its expected factory and crafted values. The loadout sums of a ship are
  not compared. *`QualityFormulaParityTest`.*
- [x] Two factors of 1.10 on one value give 1.20; two summands of 0.5 give 0, of 1.5 give 4, and of
  −1.5 give −4. *`QualityFormulaTest`.*
- [x] An active position without a quality is evaluated at 500; a recipe without modifiers leaves
  the base value. *`QualityFormulaTest`.*
- [x] Each rejection and each unavailable outcome is returned for its case, and a value no
  modifier names keeps its base beside an adjusted one. *`QualityFormulaTest`.*

- [x] Another module gets an item's values at given qualities from the stored base values; a blueprint
  that does not exist gives none. *`CraftedItemValueServiceTest`.*

**Enforced by:** `QualityFormulaParityTest`, `QualityFormulaTest`, `CraftedItemValueServiceTest` ·
**Code:** `CraftedItemValues` (`blueprint.api`), `QualityFormula`,
`QualityCurve`, `CurveSegment` (`blueprint.internal.quality`), `NominalProjectile`
and `SequenceDps` (`catalogue.api`, also the base alpha and DPS of REQ-P4K-030) · **Decision:** ADR-0464 ·
**Issues:** #4127

### REQ-INV-075 — The recipe view shows the values combined over every recipe position

The recipe view (REQ-INV-009) shows, above the requirement groups, a block **„Werte bei den
gewählten Qualitäten"** whose values the backend computes by REQ-INV-074 from the representative
recipe, at the view's branch and slider qualities
(`POST /api/v1/personal-blueprints/{id}/recipe/quality`, proxied at
`/personal-inventory/blueprints/{id}/recipe/quality`; it only reads and records no audit event).

- **One formula.** The view asks the backend; it carries no copy of the formula, so the numbers
  equal the p4kx vectors the backend is pinned by
  ([ADR-0464](../adr/0464-values-by-crafting-quality-follow-the-p4kx-formula-contract.md),
  Amendment 1).
- **Qualities.** A group's slider sets the quality of every recipe position of its modifiers; the
  recipe-wide block's slider that of the recipe-wide modifiers. A position without a slider takes
  500.
- **Branch.** A choose-n recipe (`requiredGroupCount`, now in the recipe response) shows „Wähle n
  von m Optionen" and a toggle on each option group; once n are chosen, the others are disabled.
  An optional group has a toggle that includes it. Until the choice is made, the stats an unchosen
  option could change show „erst Optionen wählen" (`selectionRequired`). A position outside the
  branch sends no quality.
- **Stats.** Each stat the branch changes shows its base and combined value, or the combined
  change without a stored base, or its outcome text (REQ-INV-074) when no value is available.
- **Fire modes.** Each projectile mode shows its alpha and nominal DPS computed from the damage and
  fire rate at the qualities (REQ-P4K-030). A sequence shows „DPS der Abfolge" instead, the same
  value the loadout page shows for the gun, and none while the damage has no value or the formula gives
  none.
- **Estimated.** The DPS of a sequence always carries the mark „geschätzt", for a personal weapon as
  well. For a ship weapon, a fire rate that a quality changes and the DPS computed from it
  carry the mark „geschätzt" with the assumption (REQ-LCALC-001), since the contract shows the effect
  for personal weapons only. The mark also stands on the fire rate of the per-group chips and
  fire-mode lines (REQ-INV-069); a note above the values states each assumption without a tooltip. A
  value the qualities leave as it is, by a factor of 1.0 for example, carries no mark. The
  backend names the assumptions (`ValueAssumption`): an item counts as a ship weapon by its kind
  `VEHICLE_WEAPON` or its type `WeaponGun`.
- **Live update.** A slider or toggle recomputes in place after 150 ms of rest; a response a later
  request overtook is dropped (REQ-FE-001). The per-group chips keep showing that group's own
  change.

**Acceptance**

- [x] Two positions on one stat give one combined value; with no quality sent every position is
  evaluated at 500, not left at the base value. *`RecipeQualitiesTest`.*
- [x] A fire mode's alpha and DPS follow the damage and fire-rate qualities. *`RecipeQualitiesTest`.*
- [x] The DPS of a sequence is that of the loadout page, follows a damage quality, stays at a fire-rate
  quality and is estimated; it is absent while the timing is not stored or the damage needs a choice.
  *`WeaponValuesTest`, `RecipeQualitiesTest`, `BlueprintWeaponModeDtoTest`, `blueprint-evidence.test.mjs`.*
- [x] Each line at the qualities names its own entry, also where one fire mode has two ammunitions.
  *`blueprint-evidence.test.mjs`.*
- [x] A choose-n recipe without a choice yields `selectionRequired`; a chosen option counts alone;
  a quality of an unchosen option or a malformed slot path is `unknownSlot`.
  *`RecipeQualitiesTest`.*
- [x] The view sends a quality only for the positions of its branch. *`blueprint-quality-request.test.mjs`.*
- [x] The changed fire rate and DPS of a ship weapon carry the mark; its alpha and a personal weapon do
  not. *`RecipeQualitiesTest`, `blueprint-evidence.test.mjs`.*
- [x] Only the owner reaches the endpoint, which records no audit event.
  *`BlueprintModuleContractTest`.*

**Enforced by:** `RecipeQualitiesTest`, `BlueprintRecipePositionDtoTest`,
`BlueprintModuleContractTest`, `PersonalBlueprintRecipeQualityControllerTest`,
`blueprint-quality-request.test.mjs`, `blueprint-evidence.test.mjs` · **Code:** `RecipeQualities`,
`QualityAssumptions`, `QualityRecipes`,
`PersonalBlueprintController#recipeQuality`, `PersonalBlueprintRecipeQualityController`,
`personal-inventory-blueprint-quality.js`,
`personal-inventory-blueprint-quality-request.js` · **Decision:** ADR-0464 · **Issues:** #4128
