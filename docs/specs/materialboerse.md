> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-13.
> **Owner area:** MARKET · **Related ADRs:** [ADR-0082](../adr/0082-materialboerse-offer-model.md),
> [ADR-0086](../adr/0086-materialboerse-partial-offer-amount.md),
> [ADR-0087](../adr/0087-materialboerse-item-offers.md),
> [ADR-0094](../adr/0094-tool-wide-topic-room-live-sync-relay.md),
> [ADR-0101](../adr/0101-inventory-game-item-rows.md),
> [ADR-0108](../adr/0108-materialboerse-stock-backed-item-offers.md),
> [ADR-0116](../adr/0116-materialboerse-request-model.md) · **Plans (historical, shipped):**
> [`materialboerse_PLAN.md`](../archive/materialboerse_PLAN.md),
> [`DESIGN_ITEM_INVENTORY.md`](../archive/DESIGN_ITEM_INVENTORY.md) (§8 = stock-backed item offers)

# Materialbörse — material-exchange trade board

## Context & goal

The Materialbörse (Flotte & Logistik, `/materialboerse`) is a central, org-wide-visible marketplace
for things a player releases for trade. It shows **only** which player offers what, in which quality
and quantity; negotiation and handover happen off-tool between the players. It carries two kinds of
offer:

- a **material offer** — a thin overlay on the existing Lager (`InventoryItem`): a member releases one
  of their own stock rows — offering the whole row or only a **part** of its stock (ADR-0086) — with a
  free-form Markdown remark ("was suchst du im Gegenzug?"); material and quality are read **live** from
  the item, and the offered amount is the owner's stored, clamped-to-stock choice (REQ-MARKET-002);
- an **item offer** (#1185, REQ-MARKET-012) — an item the Lager books: a **blueprint product**, or a
  stocked item no active blueprint produces, named by its **catalogue row** (ADR-0372). It comes in
  two flavours: a **free-stated** offer (no Lager row, the member states the
  quantity, craft-on-demand) and a **stock-backed** offer (REQ-MARKET-014, ADR-0108) released from a
  game-item Lager row, whose quantity is read/clamped against that row's stock exactly like a material
  offer. Either way an item offer has no quality.

Either way other members register interest and the anbieter takes the negotiation from there. The
page is built on the DAS KARTELL design system's locked master-detail layout (`.master-detail` /
`.master-list` / `.master-row` / `.detail-pane`, specimen
`.claude/skills/das-kartell-design/components/MasterDetail/preview.html`) as this spec describes it,
as frameless panes inside the list panel (`.master-detail--panes`, REQ-UI-007).
Data model + visibility decisions are recorded in ADR-0082 (offer model), ADR-0086 (partial offers),
ADR-0087 (item offers) and ADR-0372 (items without a blueprint).

The board also carries the **inverse** listing — a **request (Gesuch)**: instead of releasing owned
stock, a member advertises what they **want** — a material or an item, with a free-form
Markdown description, an optional minimum quality (0–1000, for both kinds) and a desired quantity
(SCU or Stück). A request has **no backing Lager row** (it is closest to a free-stated item offer),
so none of the offer's stock-derived rules apply (no clamp-on-read, no ratchet, no
one-active-per-row). Other members signal "Ich kann liefern" and the requester is notified; the
supplier names stay owner-only exactly like the interessenten of an offer. Requests live on the same
`/materialboerse` page as the second of two views („Angebote" / „Gesuche"), each narrowed by the
scope segment „Alle · Meine", and the page head's one create menu reads „Angebot erstellen" (entries
„Material anbieten" / „Item anbieten") on the Angebote and „Gesuch erstellen" („Material suchen" /
„Item suchen") on the Gesuche (REQ-MARKET-009/-018). The request model is a **sibling aggregate** (`MaterialExchangeRequest`, its
own table) rather than a discriminator on the offer, recorded in ADR-0116; the requirements are
REQ-MARKET-015…020.

## Requirements

### REQ-MARKET-001 — Org-wide, member-only board

Every `ACTIVE` offer is visible to every real member (`KRT_MEMBER`) regardless of the offer's owning
org unit — the board is a single org-wide marketplace, not staffel-scoped. An authenticated account
below member does **not** see the board (both the `/materialboerse` page and the
`/api/v1/material-exchange` / `/api/v1/material-exchange/requests` APIs are gated on `KRT_MEMBER`). The board shows per offer: material, quality (0–1000), quantity in
the material's own unit (SCU for bulk materials, Stück/piece for `PIECE` materials — never a
hardcoded SCU), the anbieter (username) followed by their org-unit affiliation badges, when it was
released, and the interessenten count.

The affiliation badges are derived from the **anbieter's own memberships**, not from the offer's
stored owning org unit (which is `null` for an ownerless-personal Lager row and would leave the
badge blank): there is **no "primary" Staffel** — a member who belongs to several Staffeln, Spezial-
kommandos and/or Bereiche surfaces **all** of them, rendered **after** the username, Staffel(n) first
(brand badge) then Spezialkommando(s) and Bereich(e) (neutral `squadron-badge-sk` badge), each group
name-sorted. Only the three badge kinds `SQUADRON` / `SPECIAL_COMMAND` / `BEREICH` are surfaced — the
Organisationsleitung is deliberately not shown as a badge. The badges are batch-resolved (one
membership query + one org-unit query per board page) so the board stays free of the per-offer N+1
(REQ-DATA-003).

**Acceptance**
- [ ] A `KRT_MEMBER` sees offers from every squadron; an account below member is refused on
`/materialboerse` (`403`, or `NO_ROLE` when it holds no role at all — REQ-SEC-053).
- [ ] The board read applies no OrgUnit scope filter.
- [ ] The anbieter's every Staffel, Spezialkommando and Bereich membership renders as a badge after
the username (Staffel first, then SK, then Bereich, each name-sorted); an Organisationsleitung
membership is not badged; an anbieter with no such membership shows no badge, and a
legacy/ownerless-stamped offer still shows the anbieter's badges.
- [ ] A `PIECE` material's quantity renders as an integer count in the piece unit, an SCU material's
with the SCU unit — the amount unit follows `Material.quantityType`, matching the Lager
(#1182).

**Enforced by:** `MaterialExchangeServiceTest`, `MaterialboersePageControllerMvcTest` · **Code:**
`MaterialExchangeBoardService#board`, `MaterialExchangeController`, `MaterialboersePageController`

### REQ-MARKET-002 — Release a Lager row (whole or partial, with a Markdown remark)

A member releases one of **their own** Lager rows via the "Für Börse freigeben" checkbox on Mein
Lager or the "Material anbieten" entry of the board's „Angebot erstellen" menu. Release opens the offer dialog: a read-only fact
strip (material · quality as a plain number), an **editable offered-quantity field** ("Menge
anbieten" in the material's own unit — SCU or Stück/piece, #1182 — defaulting to the row's full stock
with an "Alles" shortcut) + a Markdown textarea (≤ 20 000 characters, live counter). When started
from the board CTA ("Material anbieten") rather than a specific Lager checkbox, the dialog leads with
a **searchable material/item picker** — the shared searchable combobox (`.krt-combobox`,
`krt-searchable-select.js`) the job-order, Lager and refinery forms use, fed by the relay search —
whose dropdown list is **closed on open** and reveals itself only when the member clicks into, types
in or presses an arrow key in the picker input — it is never force-opened as the modal appears — and
closes again on a selection, a blur, or Escape (Escape on an open list closes only the list, not the
dialog). Each option names the row's material or item, its quality (materials only), its stock, its
location and the "bereits auf der Börse" / „Gestohlen" markers, so rows of the same material stay
apart. The item picker of the "Item anbieten" dialog (REQ-MARKET-012) and both pickers of the request
dialog (REQ-MARKET-015) are the same combobox. Above that picker a **Material/Item switch**
(`.krt-segmented--block`, default Material, REQ-UI-028) narrows the combobox to one row kind — the
release picker otherwise lists **both** the caller's material rows and their stock-backed game-item
rows (REQ-MARKET-014). The chosen kind is
applied **server-side** (`/releasable-items?kind=MATERIAL|ITEM`, gated inside the DB query
<em>before</em> its row cap) rather than by filtering the returned list, so a row of the wanted kind
past the cap is never silently hidden — the same reachability guarantee the picker's server-side name
search protects. Switching kind clears any row already picked. Material and
quality are read **live** from the linked `InventoryItem`; the **offered quantity is the owner's
choice** — the whole row or only a part of it (ADR-0086), validated server-side to be **positive and
at most the item's current amount** (the client never sets material/quality). Releasing an item that
already has an active offer re-activates/updates its offered amount and remark rather than duplicating
(one active offer per item). The board **never advertises more than is in stock**: the effective
quantity shown, filtered and sorted is `min(offeredAmount, current stock)`, so the offer shrinks as
the row is partially booked out (ADR-0086, clamp-on-read). A **fully** booked-out row is deleted by
the inventory book-out paths (delete-on-depletion), which cascade-deletes the offer (V210 `ON DELETE
CASCADE`) — so a dead, zero-stock offer never lingers; no separate "hide depleted" pass is needed.

The Lager **stock merge** (REQ-INV-026, ADR-0097) **never** touches an offer: a row that backs any
offer is excluded from the merge — it is never folded away (which would cascade-delete the offer) and
never a survivor whose amount changes — so a merge never alters the offered quantity or the offer's
live-read material/quality.

**Acceptance**
- [ ] Releasing another member's item is rejected (403).
- [ ] The offer's quality always equals the item's current quality.
- [ ] A stock merge never changes an offer: a row backing an offer is left out of the merge and its
offered quantity is unchanged.
- [ ] Offering a part of the row stores that part; offering more than the item's current stock is
rejected (400).
- [ ] The board never shows more than the item's current stock: after part of the row is booked out,
the offer's shown/filtered/sorted amount drops to the remaining stock; when the row is fully booked
out it is deleted and its offer cascade-removed (no lingering zero-stock offer).
- [ ] A remark over 20 000 characters is rejected (400).
- [ ] The board-CTA release dialog opens with the material/item picker dropdown **closed**; the list
appears only when the picker input is clicked or typed into, and dismisses on a selection, a blur,
or Escape, which leaves the dialog open.
- [ ] The board-CTA release dialog carries a Material/Item `.krt-segmented--block` switch (default
Material), not radio buttons; picking Item
lists only the caller's stock-backed game-item rows, Material only material rows. The filter is
applied server-side (`releasable-items?kind=…`) inside the DB query, so a matching row past the
picker's row cap is still reachable; switching kind clears any already-picked row.

**Enforced by:** `MaterialExchangeServiceTest`, `MaterialExchangeRepositoryDataTest`,
`InventoryItemCatalogQueryDataTest`, `MaterialExchangeControllerTest`,
`MaterialboardReleaseModalOpensE2eTest`, `MaterialboardItemStockOfferE2eTest`,
`MaterialboardOfferedAmountFieldE2eTest`, `MaterialboardPickerServerSearchE2eTest` · **Code:**
`MaterialExchangeService#release/updateOffer`, `MaterialExchangeBoardService#myReleasableItems`
(50-row picker cap), `InventoryItemRepository#findReleasableForUser`, `MaterialExchangeReleaseRequest`,
`MaterialExchangeOfferUpdateRequest`, `materialexchange/fragments/materialboerse-modal.html`,
`materialboerse-release.js`, `exchange-picker.js`, `V212` offered-amount column, `V210` partial-unique index,
`V216` (historical PIECE merge skips offer-backed rows)

### REQ-MARKET-013 — Stock decrease ratchets the offer down (persisted); an increase never changes it

When the Lager row backing an **active** offer is **reduced** — book-out (consume / sell / transfer),
personal rebooking, job-order handover / item delivery, or job-order production booking — and the
stored offered quantity is no longer
covered, it is **persisted down** to the row's new stock **in the same transaction as the decrement**,
via an atomic conditional update (`ACTIVE` offers only; only when the stored value `> newStock`). This
is **kind-aware** (REQ-MARKET-014, ADR-0108): a **material** offer clamps its `offeredAmount`
(`MaterialExchangeOfferRepository.clampOfferedAmountToStock`), a **stock-backed item** offer clamps its
whole-unit `itemQuantity` (`clampItemQuantityToStock`). Every decrement site runs both through one
component, `MaterialExchangeOfferRatchet#lower`, which the decrement sites reach only through the
Lager's observer SPI `inventory.api.StockChangeObserver` (plan §5.3): every Lager path that splits a
part off a row and lowers or deletes the source — a book-out, transfer or rebooking, moving a part
into another pool, marking a part stolen, a connected application's transfer into a pool — goes
through the one Lager primitive `LotRows`, which copies the lot identity, checks the rest still carries
the earmarks, refuses deleting a row with a pledged donation and calls the observer; besides those, a
**material** handover (`JobOrderHandoverService`), an **item** delivery
(`JobOrderItemHandoverService`, REQ-ORDERS-030), booking production against an item order
(`JobOrderItemProductionService`, REQ-ORDERS-025), and a connected application's stock write
(REQ-XCH-016); a row holds offers of one kind only, so the other clamp is a no-op. There is no direct
amount-edit path on a Lager row: the former
`PUT /api/v1/inventory/{id}` and its `clampOffersToStock` seam were removed (d03a9238b, 2026-07-14;
the unused seam itself on 2026-09-22). This is the *persisting* counterpart to the display-time
clamp-on-read
(REQ-MARKET-002/014, ADR-0086): the board already never *shows* more than is in stock, but without
persisting the reduction the stored value would silently **recover** on a later stock increase.

An **increase** of the backing row never changes the offer — the conditional update is a no-op when
stock rises, so offering more stays an explicit owner decision (the owner raises the offered amount
themselves). A **full** book-out deletes the row and cascade-removes the offer (V210), so no clamp is
needed there. A patch change's wipe ends every active offer on a row it deletes with the usual
„stock gone“ notice and removes it before the row goes; the Materialbörse trail records one summary
event per trigger (`MARKET_OFFERS_ENDED_BY_PATCH`) instead of one `MARKET_OFFER_REMOVED` per offer
([REQ-PATCH-013](patch-change.md#req-patch-013--what-depends-on-a-wiped-row-goes-with-it),
`MaterialExchangePatchWipeService`). The offer's `@Version` is intentionally left untouched by the ratchet; a concurrent
owner edit is guarded independently by the release/edit `offeredAmount <= current stock` validation.

**Both effects are audited** (REQ-MARKET-008, REQ-AUDIT-001). Every offer the ratchet lowers records
`MARKET_OFFER_REDUCED` (`kind`, `from`, `to`, `reason`); every active offer on a row that is about to
be deleted records `MARKET_OFFER_REMOVED` (`kind`, `reason`), read **before** the delete because the
cascade leaves nothing to read afterwards. That covers each delete path: a depleting book-out,
transfer or rebooking, the bulk checkout, a bulk rebooking (which deletes every moved row), the global
wipe of the shared Lager, a depleting handover, item delivery or production booking, a connected
application emptying a lot, and the purge of a deleted member's rows. The `reason` names the path:
`checkout`, `bulk-checkout`, `transfer`, `rebook`, `wipe`, `handover`, `production`, `stock`,
`user-deletion`. The stock-merge fold never deletes an offer-backed row, so it needs neither.

**The row lock serializes the read and the offer writes** (ADR-0362). Every delete path holds the
rows' `PESSIMISTIC_WRITE` locks before it reads their offers: the single-row paths, the bulk
checkout and the bulk rebooking lock each row first, the wipe locks every shared row in its scope
and deletes exactly those, and the account deletion locks the member's rows. A release, and a
deactivation of a stock-backed offer, lock the Lager row before they read it. So an offer released
on a row a delete holds waits for the delete and is then refused as not found, an offer released
first is read and audited as removed, and an offer deactivated first is not reported as removed.
The stock merge checks the offers of its locked group again after the lock, so it does not fold a
row an offer was released on while it waited.

**Acceptance**
- [ ] Reducing a backing row below its active offer's `offeredAmount` persists `offeredAmount` down to
the new stock (book-out, transfer, rebooking, handover / item delivery, production booking).
- [ ] Increasing the backing row leaves the offer's `offeredAmount` unchanged (no auto-expand).
- [ ] A deactivated offer is not touched by the ratchet.
- [ ] A fully booked-out row's offer is cascade-removed (unchanged from REQ-MARKET-002).
- [ ] Each lowered offer records one `MARKET_OFFER_REDUCED` and each cascade-removed active offer one
`MARKET_OFFER_REMOVED`, on every path above, with the path's `reason`.
- [ ] With a release and a delete of the same row in two concurrent transactions, the offer either
records its `MARKET_OFFER_REMOVED` or the release is refused as not found; an offer deactivated
while the delete waits records no `MARKET_OFFER_REMOVED`.

**Enforced by:** `MaterialExchangeOfferClampDataTest`, `MaterialExchangeOfferRatchetTest`,
`MaterialExchangeOfferRatchetDataTest`, `MaterialExchangeStockLinksDataTest`,
`MaterialExchangeOfferDeleteRaceIntegrationTest`, `InventoryStockMergeTest`,
`InventoryItemServiceBookOutTest`, `LotRowsTest` · **Code:** `StockChangeObserver`, `LotRows`,
`StockOfferLookup`, `StockRowLocks`, `MaterialExchangeService`,
`MaterialExchangeOfferRatchet`, `MaterialExchangeOfferRepository#clampOfferedAmountToStock` /
`#clampItemQuantityToStock`, `InventoryCheckoutService#bookOutInventoryItem` / `#rebookPersonal` /
`#bulkCheckout` / `#bulkRebook` / `#deleteAllGlobalInventory` / transfer path,
`UserDeletionService#deleteUser`, `JobOrderHandoverService#createHandover`,
`JobOrderItemHandoverService#createItemHandover` (item-delivery decrement, REQ-ORDERS-030),
`JobOrderItemProductionService` (production consumption, REQ-ORDERS-025) · **Issues:** #1182

> [!note] „Gestohlen“ — since WP 1.3 (REQ-INV-053)
> An offer of stock marked „gestohlen“ is allowed and **labelled**: a danger chip in the list, the
> search results, the detail and the release picker, and a board filter „ohne gestohlene“
> (`excludeStolen`). The marker is read live off the Lager row; a free-stated item offer has none.
> Splitting a marker off an offered row may not leave the row below the offered amount.

### REQ-MARKET-003 — Signal-only

Releasing, deactivating, or registering interest **never** moves inventory. The board is a discovery
+ signalling surface; the trade itself is off-tool.

**Acceptance**
- [ ] No Materialbörse write path mutates an `InventoryItem` amount/owner.

**Enforced by:** `MaterialExchangeServiceTest` · **Code:** `MaterialExchangeService`

### REQ-MARKET-004 — Location is never exposed

The source item's `location` (Standort/Übergabeort) is **never** read into any board query, DTO, log
line, audit payload, or live-sync broadcast. It stays private on the owner's Lager only.

**Acceptance**
- [ ] No board query joins `InventoryItem.location`; no Materialbörse DTO carries a location field.

**Enforced by:** `MaterialExchangeRepositoryDataTest`, code review · **Code:**
`MaterialExchangeOfferRepository`, `MaterialExchangeOfferDto`

### REQ-MARKET-005 — No category; quality as a plain number

The board and detail show quality as a **plain 0–1000 number** (no "/ 1000" gauge suffix in the
facts) and carry **no "Kategorie" field**.

**Acceptance**
- [ ] The detail facts show `Qualität` as a bare integer and no category field exists.

**Enforced by:** `MaterialboersePageControllerMvcTest` · **Code:** `materialexchange/materialboerse.html`,
`MaterialExchangeOfferDto`

### REQ-MARKET-006 — Interessenten anonymity

The interessenten names are disclosed **only** to the offer's owner. Every other viewer sees only the
count ("N Interessenten" / "Keine Interessenten"). Registering interest lets the anbieter open the
negotiation; a member cannot register interest in their own offer. Registration is idempotent.

**Acceptance**
- [ ] A non-owner detail response never contains interessent names, only the count.
- [ ] An owner detail response contains the names.
- [ ] A duplicate interest registration is a no-op (unique `(offer, user)`).

**Enforced by:** `MaterialExchangeServiceTest`, `MaterialExchangeRepositoryDataTest` · **Code:**
`MaterialExchangeBoardService#detail`, `MaterialExchangeService#registerInterest`,
`MaterialExchangeInterest`

### REQ-MARKET-007 — Offer lifecycle (edit / deactivate), owner-only, optimistic-locked

Only the owner may edit an offer's **offered amount and remark** ("Angebot bearbeiten",
version-guarded via `kernel.OptimisticLock`, 409 on mismatch; a raised amount is re-validated
against the item's current stock, 400 if it exceeds it) or deactivate it (from the board detail or
by un-checking the Lager checkbox). A deactivated offer is retained for the audit trail but never
listed.

**Acceptance**
- [ ] A non-owner edit/deactivate is rejected (403); a stale-version edit is a 409.
- [ ] Editing the offered amount above the item's current stock is rejected (400).

**Enforced by:** `MaterialExchangeServiceTest` · **Code:** `MaterialExchangeService`

### REQ-MARKET-008 — Audited area

Every state-mutating Materialbörse activity (offer release `MARKET_OFFER_RELEASED`, offer edit
`MARKET_REMARK_UPDATED` — amount and/or remark, offer deactivate `MARKET_OFFER_DEACTIVATED`, interest
register `MARKET_INTEREST_REGISTERED`, interest withdraw `MARKET_INTEREST_WITHDRAWN`, and the
offer effects of a stock change on any channel — `MARKET_OFFER_REDUCED` / `MARKET_OFFER_REMOVED`,
REQ-MARKET-013) writes exactly
one `audit_event` row under `AuditDomain.MARKET`, in the
business transaction, with a PII-free `key=value` details payload (kind/ids/quality/offered
amount/stock/remark **length** only — never the remark body, never usernames). Item offers
(REQ-MARKET-012) **reuse** the same five `MARKET_*` event types with a kind-aware details payload
(`kind`/`product` key or catalogue row `gameItem`/`qty` instead of the material `q`/`amt`/`stock`);
the subject label is the material name for a material offer or the item's display name for an item
offer (both non-personal game-asset names). A catalogue reconciliation that moves an item offer or
request named by a retired catalogue row to the surviving row writes `MARKET_CATALOGUE_REASSIGNED`
per moved entry (ADR-0372). The unified audit viewer has a Materialbörse tab, whose event-type filter
also carries that event and the area's generic `MARKET_AUDIT_EXPORTED` / `MARKET_AUDIT_PURGED`
events. See [`audit.md`](audit.md) (REQ-AUDIT-001/002).

**Acceptance**
- [ ] Each mutation records its `MARKET_*` event; no name or remark body appears in `details`.

**Enforced by:** `docs/specs/audit.md` coverage · **Code:** `MaterialExchangeService`,
`MaterialExchangeOfferRatchet`, `AuditEventType`, `AuditDomain`, `AdminAuditLogPageController`

### REQ-MARKET-009 — UI: locked master-detail, live update, DS-only

`/materialboerse` renders the locked master-detail layout of the design proposal (lean list left,
full offer right) using only design-system classes/tokens; `materialboerse.css` and
`pages/materialboerse.css` are page composition only. The page head (REQ-UI-027) carries **one**
create action, an outline menu button „Angebot erstellen ▾" whose overflow-menu panel offers
„Material anbieten" and „Item anbieten" (in the Gesuche view the same slot is „Gesuch erstellen ▾",
REQ-MARKET-018). The toolbar opens with the view segment „Angebote (n)" / „Gesuche (n)" (board
totals, filter-independent) and the scope segment „Alle n · Meine n" (the active view's totals),
followed by the always-visible search (material or player). The „Filter" popover contains min.
quality, min. quantity (on the **effective** amount = offered, capped at current stock) and
„Ohne gestohlene" — each active one
shown as a removable chip with „Alle zurücksetzen" — and, on the right, a compact sort menu (Qualität
↓ · Menge ↓ · Name A–Z · Neueste zuerst — no "nur ohne Interessenten"). A master row shows the name,
the anbieter with affiliation badges, „Q <quality>" and the quantity right-aligned; the detail shows
three figures (Qualität — „Art: Item" for an item offer —, Menge, Interessenten), the remark, the
owner-only names, and the action „Interesse anmelden" with the privacy note beside it. The view and
scope are addressable as `?view=offers|requests&scope=all|mine` and written back to the address bar
on every switch; the older `mode=requests` / `tab=mein` parameters are honoured when the new ones are
absent, so existing links keep working. The release/edit modal
carries the editable "Menge anbieten" field (default = full stock, "Alles" shortcut, client-bounded
by the item's amount and server-validated) so a member can offer only a part of a row. Every
interaction updates the DOM in place through `krtFetch` (no full-page reload on success), the remark
renders server-side via the `@markdown` bean into `.markdown-content`, and there are no native
dialogs (KRT modal + `showKrtConfirm` + toasts).
Complies with `docs/specs/frontend-ajax-mutations.md` (REQ-FE-001…014).
On a wide screen the detail pane shows the first entry until the member picks one. At 1024 px and
below, where list and detail share one column, the board opens on the **list**: the detail replaces
it only for an entry the member picked (a row tap or a `selected` id that is in the list), and
„Liste" returns to the list and drops that pick, so a later refresh keeps the list in view. This
holds on both views.

**Acceptance**
- [ ] Filter, view, scope and sort changes and writes never trigger a full-page reload.
- [ ] `?view=requests&scope=mine` opens the own requests; `?mode=requests&tab=mein` opens the same
  view when `view`/`scope` are absent.
- [ ] The page head holds exactly one create menu for the active view. Its entries open the existing
  release / item / request dialogs.
- [ ] The remark is server-rendered Markdown; the CTA/modal use no `confirm/alert/prompt`.
- [ ] Master-list rows are native `<button>`s stripped of UA button chrome — no light `buttonface` fill on unselected rows and no beveled/white border around entries (#1184).
- [x] Without a picked entry the board renders without `has-sel`, so a phone or tablet opens on the
  list; a `selected` id in the list renders `has-sel` (both views).

**Enforced by:** `MaterialboersePageControllerMvcTest`, `MaterialboersePatternRenderTest`, CI
Playwright (e2e) · **Code:** `MaterialboersePageController#board`, `materialexchange/materialboerse.html`,
`materialexchange/fragments/materialboerse-modal.html`, `materialboerse.js`, `materialboerse-release.js`,
`materialboerse.css`, `pages/materialboerse.css`

### REQ-MARKET-010 — Live multi-user board sync

Because the board is a surface several members see at once, a peer's release / deactivate / interest
change propagates to other viewers without a manual reload, over the shared tool-wide multiplexed
live-sync relay — the global `materialboard` topic room on `/ws/sync` (REQ-FE-015, ADR-0094), into
which the former dedicated Materialbörse presence relay (ADR-0082, decision D4) was folded so the
board no longer forks its own single-instance socket. It mirrors the REQ-FE-010 three-mirror-point
contract (acting-client broadcast ↔ server relay accept-list ↔ receiving-client apply map): the
`board` section key is broadcast by `krtLiveSync.sendChanged('materialboard', ['board'])`, whitelisted
by `LiveSyncTopicClass.MATERIALBOARD`, and applied by the `materialboerse.js` `krtLiveSync.subscribe`
receiver. Only opaque section keys cross the socket; each peer re-pulls its own authorization-checked
fragment. Behaviour is unchanged from the dedicated relay — the same debounced, modal-skipping list
refresh (no deferred-refresh pill) — only the transport is now shared. The pre-rollout
`/ws/materialboerse/board` alias (kept one release for tabs opened before the migration) was
removed in #1236; every board tab now rides the `materialboard` room on `/ws/sync`.

The `board` key is also sent from **outside** the board, by every Lager write that can change an
offer: the Mein-Lager item-leaf "Für Börse freigeben" toggle (`inventory-materialboerse.js`) and the
stock-reducing book-out / bulk check-out / (bulk) Umbuchen flows on Mein Lager (`inventory-my.js`)
and the Einheitslager (`inventory-admin.js`), because those reductions ratchet or cascade-remove
offers (REQ-MARKET-013, #1309). Both pages send that poke through the Lager module they share,
`inventory-common.js` (`broadcastBoardChanged`, FE-SIMP-03).

**Acceptance**
- [ ] A release/deactivate/interest by one member refreshes the board of another member viewing it,
with no location or interessent identity crossing the socket.
- [ ] A stock-reducing Lager write refreshes open board views.

**Enforced by:** `LiveSyncSectionMapParityTest` (every `materialboard` key sent by the
materialboerse / Lager modules is whitelisted), code review, CI Playwright (e2e) · **Code:** the
shared `LiveSyncWebSocketHandler` + `LiveSyncTopicClass.MATERIALBOARD` + `materialboerse.js`
receiver (`window.krtLiveSync`), `inventory-materialboerse.js`, `inventory-common.js` (used by
`inventory-my.js` and `inventory-admin.js`)

### REQ-MARKET-011 — Notify the owner when a member registers interest

When a member registers interest in an offer (REQ-MARKET-006), the offer's owner (the Anbieter)
receives an in-app notification so they learn about the interested party without polling the board
(#1187). This reuses the data-driven notification engine (REQ-NOTIF-007, ADR-0015) exactly like the
bank booking-request decision (REQ-NOTIF-011): the interest-registration path publishes a
`MaterialExchangeInterestRegisteredEvent` carrying the owner as the directed recipient
(`contextRecipientUserId`), and a seeded default rule (V211) resolves it through a single
`EVENT_RECIPIENT` selector with `exclude_actor = TRUE`. The notification is emitted **only** on a
genuinely new registration — a duplicate/idempotent registration (REQ-MARKET-006) emits nothing — and
after the registration transaction commits (REQ-NOTIF-002), so a rolled-back registration produces no
phantom notification. The interessent's name is carried as a render parameter: this is a permitted
disclosure because the notification reaches **only** the owner, consistent with REQ-MARKET-006's
owner-only interessenten anonymity, and no location or interessent identity crosses the board
live-sync socket (REQ-MARKET-010). The rule stays admin-editable/-deletable at runtime; adding the
`MATERIAL_EXCHANGE_INTEREST_REGISTERED` event/notification types needs no schema migration (open
enums, REQ-NOTIF-003).

**Acceptance**
- [ ] Registering interest in an active offer notifies the offer owner (after commit), excluding the
registering member.
- [ ] A duplicate registration emits no second notification; withdrawing and re-registering emits a
fresh one.
- [ ] The notification renders via `notifications.type.MATERIAL_EXCHANGE_INTEREST_REGISTERED` (DE +
EN + base bundles, `{interessent}`/`{material}` placeholders).

**Enforced by:** `MaterialExchangeServiceTest`, `RuleEvaluationServiceTest`,
`MessageBundleConsistencyTest` · **Code:**
`MaterialExchangeService#registerInterestInNewTransaction`,
`materialexchange/api/events/MaterialExchangeInterestRegisteredEvent`, `notification/api/NotificationEventType`,
`notification/api/NotificationType`, `db/migration/V211__seed_material_exchange_interest_notification_rule.sql`

### REQ-MARKET-012 — Offer an item with a stated quantity

> This requirement describes the **free-stated** item offer (no backing Lager row). Since
> [design §8](../archive/DESIGN_ITEM_INVENTORY.md) shipped, a member may instead release an item offer **from item stock** — a **stock-backed** item
> offer whose quantity is read/clamped against a game-item Lager row exactly like a material offer
> (REQ-MARKET-014, ADR-0108). The two are flavours of the one `ITEM` kind; everything below still holds
> for the free-stated flavour, and the free-stated flavour remains fully supported.

A member may list an **item** on the board via the "Item anbieten" entry of the
„Angebot erstellen" menu (beside "Material anbieten"). Offerable are the items the Lager books
(REQ-INV-029), each named by **exactly one** identity (ADR-0372; both or neither is a `400`):

- a **blueprint product** — an item an active blueprint produces, named by its normalized
  `productKey`, which must resolve through `BlueprintProductService.resolveByProductKey(...)`
  (#1185, `404` otherwise);
- a **stocked item no active blueprint produces**, named by its catalogue row (`gameItemId`). The
  row must be listed (REQ-P4K-013) and covered by a stocked item group the Lager books — by type,
  or for a turret while a shop sells it or an offered ship type mounts it on an editable port
  (`StockItemCatalogue#isStockedByGroup`, ADR-0370 Amendments 2 and 3), else
  `400`. A catalogue row an active blueprint
  produces is stored under its product key, so one item never lists under two identities.

The item picker (`/materialboerse/item-options`) searches the blueprint products and the stocked
items without a blueprint (`GET /api/v1/game-items?withoutBlueprint=true`) and lists both in one
name order. Because a free-stated item offer has **no** backing Lager row, the member **states the
quantity** (a whole number ≥ 1) — unlike a material offer, whose amount is read live — and there is
**no quality** and **no location**. The offer is a discriminated kind of the same
`MaterialExchangeOffer` aggregate (`kind ∈ {MATERIAL, ITEM}`, ADR-0087): it stores the resolved
`productKey` or `gameItemId` (the V407 kind check keeps exactly one), the canonical display name
snapshotted at release, and the quantity; owner + squadron badge are stamped from the acting
member. Free-stated item offers are **not** de-duplicated (a member may list the same item several
times) — their `inventory_item_id` is `NULL`, distinct under the V210 one-active-offer-per-Lager-row
partial-unique index, which governs material offers and stock-backed item offers (REQ-MARKET-014). On
the board, an item offer
renders its item name, an "Item" marker and its quantity (Stück) — no quality; a non-zero
min-quality filter therefore excludes item offers. Every state-mutating item-offer activity reuses
the `MARKET_*` audit events with a kind-aware, PII-free `kind`/`product` or `gameItem`/`qty` details
payload (REQ-MARKET-008), lands on the same live-synced board (REQ-MARKET-010, reusing the `board`
section key), and honours the location-never-exposed / interessenten-anonymity rules unchanged
(REQ-MARKET-004/006).

The shared release/edit modal carries the item-quantity field (`[data-mb-qty-block]`, "Menge
(Stück)") and the material offered-amount field (`[data-mb-amount-block]`, "Menge anbieten",
REQ-MARKET-002) as **mutually exclusive** inputs — exactly one is shown per offer kind, toggled via
the `hidden` attribute by `materialboerse-release.js` (mode `'item'` → item field, otherwise → amount
field). Because `.mb-modal-qty` sets an author `display:flex`, the item field **must** carry the
`.mb-modal-qty[hidden]` CSS guard, or the UA `[hidden] { display:none }` rule loses to the class and
the item-quantity field leaks into every material release (the shipped #1252 defect).

**Acceptance**
- [ ] "Item anbieten" lists an item with a stated quantity; a `productKey` no active blueprint
produces is rejected (404), and nothing is persisted.
- [ ] A stocked item no active blueprint produces is listed under its `gameItemId`; a catalogue row
of a type the Lager does not book is rejected (400), as is a release naming both identities or
neither.
- [ ] The item picker lists the blueprint products and the stocked items without a blueprint in one
name order.
- [ ] An item offer carries no quality and no location; the board renders its name + quantity, and a
min-quality filter excludes it.
- [ ] The same member may hold several active offers for the same item.
- [ ] Item-offer release/deactivate/remark/interest record `MARKET_*` events whose details never
contain the display name or remark body.
- [ ] The shared modal shows exactly one quantity field per kind: a material release shows only "Menge
anbieten" (item field hidden), an item offer only "Menge (Stück)" (amount field hidden) — never both.

**Enforced by:** `MaterialExchangeServiceTest`, `MaterialExchangeRepositoryDataTest`,
`MaterialExchangeCatalogueRowDataTest`, `InventoryBookableItemsTest`, `GameItemControllerTest`,
`ExchangeItemOptionTest`, `MaterialboersePageControllerMvcTest`,
`MaterialboardQuantityFieldExclusivityE2eTest` · **Code:**
`MaterialExchangeService#releaseItem`, `ExchangeItemSubjects`, `ExchangeItemSubject`,
`MaterialExchangeItemReleaseRequest`, `MaterialExchangeOffer` (`kind`/`itemProductKey`/
`itemGameItemId`/`itemName`/`itemQuantity`), `MaterialExchangeOfferRepository#findBoard`,
`StockItemCatalogue#findBookableItemsWithoutBlueprint`/`#isStockedByGroup`,
`db/migration/V213__add_material_exchange_item_offers.sql`,
`db/migration/V407__name_exchange_items_by_catalogue_row.sql`, `materialexchange/materialboerse.html`,
`materialexchange/fragments/materialboerse-modal.html` (the shared modal),
`MaterialboersePageController#itemOptions`, `ExchangeItemOption`, `exchange-item-options.js`,
`materialboerse-release.js`, `materialboerse.css`

### REQ-MARKET-014 — Release an item offer from item stock (stock-backed item offer)

Once game items are trackable as Lager stock rows (REQ-INV-029, ADR-0101), an item offer can be
released **from item stock, analogous to a material offer** (design §8, ADR-0108) — the second flavour
of the `ITEM` kind beside the free-stated offer (REQ-MARKET-012). The Materialbörse release picker
("Material anbieten") returns **both** the caller's material rows and their game-item rows; picking a
game-item row releases a **stock-backed item offer**: a `MaterialExchangeOffer` of `kind = ITEM` that
**carries** the `inventory_item_id` (the physical stock), with:

- **Quantity `<=` stock, at release and edit.** The offered `itemQuantity` is a whole number, positive
  and at most the row's current stock — the item sibling of the material `requireOfferableAmount`
  (REQ-MARKET-002). It is clamped to the row's stock **on read** (the board never advertises more than
  is in stock, mirroring ADR-0086) and **ratcheted down** on every stock decrement (REQ-MARKET-013).
- **Identity derived from the row's game item.** A stock row keys on a `GameItem`, an offer on the
  blueprint `product_key` (ADR-0087). The release derives `itemProductKey`/`itemName` from the row's
  game item via its blueprint product (`BlueprintProductService.resolveByGameItem`) — the same identity
  a free-stated offer of that item carries. A row whose item no active blueprint produces — the Lager
  books those through their stocked item group (REQ-INV-029, ADR-0370) — is offered under its
  catalogue row (`itemGameItemId`, ADR-0372), whatever its type; only a retired item is refused
  (REQ-P4K-013).
  The `inventory_item_id` is the physical truth, so the product-key↔item fuzziness stays a display
  concern only.
- **One active offer per row.** The V210 partial-unique index applies as-is (the row's non-null FK), so
  re-releasing a game-item row re-activates its offer instead of duplicating; a full book-out deletes
  the row and cascade-removes the offer (V210 `ON DELETE CASCADE`), so no zero-stock item offer lingers.
- **No new schema table.** Migration V221 only **relaxes** the V213 branch-exclusivity `CHECK` so the
  `ITEM` branch may carry `inventory_item_id` (only that half loosens; `offered_amount IS NULL` on
  `ITEM` and the `MATERIAL` branch are unchanged) — a two-phase-safe loosening.
- **No quality, no location.** Like every item offer, the board shows the item name + quantity (Stück),
  no quality; a non-zero min-quality filter excludes it (a stock-backed row carries no quality either).

**Two entry points.** A stock-backed item offer is released either from the board's "Material
anbieten" picker (which lists the caller's game-item rows alongside their material rows) or from the
**Mein-Lager Items view**, whose item leaf carries the same per-row "Für Börse freigeben" toggle as
the material leaf (REQ-MARKET-002) — the item sibling of the material Lager checkbox. Both post the
same `release` (the backend detects the game-item row and creates the `ITEM` offer); un-checking the
toggle deactivates the row's active offer (`POST /api/v1/material-exchange/offers/deactivate?inventoryItemId=`). The item leaf's
checked / "Auf Börse" state comes from the batch `released-item-ids` lookup, which is kind-agnostic
(it keys on the inventory row, not its catalog kind). The toggle is **owner-only** and lives on the
personal Lager only — the global (`/inventory/all`) item view has none, exactly as the material leaf.

`MaterialExchangeService.updateOffer` is **kind-aware** (fixing the pre-existing defect where it
dereferenced a null `inventoryItem` on any item offer): a material offer validates `offeredAmount` vs
stock, a stock-backed item offer `itemQuantity` vs stock, a free-stated item offer `itemQuantity ≥ 1`.
The board's edit CTA is enabled for stock-backed item offers; free-stated offers stay edit-remark-only
in the UI. Every state-mutating stock-backed item-offer activity reuses the `MARKET_*` audit events
with a kind-aware, PII-free `kind`/`item`/`product`/`qty`/`stock` details payload (REQ-MARKET-008), and
the location-never-exposed / interessenten-anonymity / live-sync rules are unchanged
(REQ-MARKET-004/006/010).

**Acceptance**
- [ ] The release picker returns the caller's game-item rows as well as material rows; releasing a
game-item row creates an `ITEM` offer with `inventory_item_id` set, `itemQuantity` ≤ the row's stock,
and `itemProductKey` (or, for an item no active blueprint produces, `itemGameItemId`) and `itemName`
derived from the row's game item.
- [ ] Releasing a quantity above the row's stock is rejected (400); a whole-number rule is enforced.
- [ ] A second active release for the same game-item row re-activates the one offer (V210), never a
duplicate.
- [ ] Reducing a game-item row below its active offer's quantity ratchets `itemQuantity` down
(book-out / transfer / rebooking); a full book-out cascade-removes the offer.
- [ ] The board shows a stock-backed item offer's name + quantity clamped to current stock, no quality.
- [ ] Editing an item offer works (was impossible — the pre-fix `updateOffer` NPEd on the null Lager
row); a stock-backed edit re-validates the new quantity against current stock (400 if it exceeds it).
- [ ] The free-stated item offer (REQ-MARKET-012) remains fully supported.
- [ ] The Mein-Lager Items-view item leaf carries the "Für Börse freigeben" toggle; checking it
releases the row's stock-backed item offer and un-checking deactivates it, exactly like the material
leaf (owner-only; the global item view has no toggle). Its checked state comes from the kind-agnostic
`released-item-ids` lookup the item stack-entries endpoint now runs.

**Enforced by:** `MaterialExchangeServiceTest`, `MaterialExchangeOfferClampDataTest`,
`InventoryItemCatalogQueryDataTest`, `MaterialboersePageControllerMvcTest`,
`InventoryPageControllerMvcTest` (item-leaf toggle) · **Code:**
`MaterialExchangeService#release`/`#releaseFromItemStock`/`#updateOffer`,
`ExchangeItemSubjects#stocked`, `BlueprintProductService#resolveByGameItem`,
`MaterialExchangeOfferRepository#clampItemQuantityToStock`/`#findBoard`,
`InventoryItemRepository#findReleasableForUser`, `MaterialExchangeBoardService` (effective item
quantity + releasable picker), `InventoryCheckoutService#ratchetBoardOffersToStock`,
`InventoryPageController#viewMyGameItemStackEntries` (item-leaf `releasedItemIds`),
`db/migration/V221__relax_material_exchange_item_offer_stock_link.sql`, `materialexchange/materialboerse.html`,
`materialexchange/fragments/materialboerse-modal.html`, `inventory/fragments/inventory-stack-entries.html`,
`inventory-materialboerse.js`,
`materialboerse-release.js`

### REQ-MARKET-015 — Post a request (Gesuch) for a material or item

A `KRT_MEMBER` posts a wanted-listing via the "Material suchen" / "Item suchen" entries of the
„Gesuch erstellen" menu (shown in the Gesuche view). A request is one of two kinds (`MaterialExchangeRequestKind` ∈
`{MATERIAL, ITEM}`, a **sibling aggregate** to the offer, ADR-0116): a **material** request names a
catalogue `Material` (picked from the material-catalogue type-ahead, not the caller's Lager) and a
desired quantity in the material's own unit (SCU or Stück per `Material.quantityType`); an **item**
request names an item by its blueprint product or, for a stocked item no active blueprint produces,
by its catalogue row — validated exactly like a free-stated item offer (REQ-MARKET-012, ADR-0372) —
and a whole-piece quantity. **Either kind** may carry an optional **minimum quality** (0–1000) — a stated
requester preference, kept even for an item request although items have no intrinsic quality — plus a
free-form Markdown description (≤ 20 000 chars). There is **no backing Lager row**: owner + org unit
are stamped from the acting member (like a free-stated item offer), so none of the offer's
stock-derived rules apply (no clamp-on-read, no ratchet, no one-active-per-row — a member may post
several requests for the same subject). The board is org-wide and member-only, and renders each
request's subject, the requester's affiliation badges, the desired quantity, the min quality when
set, when it was posted, and the supplier count — the same shape as REQ-MARKET-001. `Standort` is
never exposed (REQ-MARKET-004 holds verbatim), and posting is signal-only (REQ-MARKET-003).

The request dialog picks the kind with a Material/Item `.krt-segmented--block` switch (REQ-UI-028)
and the subject with the shared searchable combobox of REQ-MARKET-002: closed on open, a server-side
search per typed fragment, Escape on an open list closes only the list. Switching kind drops the
pick.

**Acceptance**
- [ ] The request dialog shows a Material/Item segmented switch, not radio buttons, and one
searchable combobox for the chosen kind; its list opens only on a click into or typing in it.
- [ ] A material request stores its material id, desired amount and optional min quality; an item
request resolves + snapshots the blueprint product (404 if the key resolves to no active blueprint)
or the catalogue row of a stocked item without a blueprint (400 for a type the Lager does not book)
and stores the whole-piece quantity + optional min quality. Neither carries a Lager row.
- [ ] A min quality outside 0–1000 is rejected (400, `@Min(0) @Max(1000)` on the request DTOs,
backed by the `ck_material_exchange_request_min_quality` DB `CHECK`); a non-positive amount /
non-whole item quantity is rejected (400).
- [ ] An account below member is refused; a `KRT_MEMBER` sees requests from every squadron.

**Enforced by:** `MaterialRequestServiceTest`, `MaterialExchangeRequestRepositoryDataTest`,
`MaterialExchangeCatalogueRowDataTest`, `MaterialRequestControllerTest`,
`MaterialgesuchPageControllerMvcTest`, `MaterialboardRequestModalE2eTest` · **Code:**
`MaterialRequestService#createMaterialRequest/#createItemRequest`, `ExchangeItemSubjects`,
`MaterialExchangeRequest`, `MaterialRequestCreateRequest`, `MaterialItemRequestCreateRequest`,
`MaterialRequestController`, `db/migration/V224__add_material_exchange_request.sql`,
`db/migration/V407__name_exchange_items_by_catalogue_row.sql`,
`materialexchange/fragments/materialgesuch-modal.html`, `materialgesuch-modal.js`,
`exchange-picker.js`

### REQ-MARKET-016 — Request lifecycle (edit / deactivate), owner-only, optimistic-locked

Only the owner may edit a request's **desired quantity, minimum quality and description** ("Gesuch
bearbeiten", version-guarded via `kernel.OptimisticLock`, 409 on mismatch; a material request
re-validates the amount as positive, an item request as a positive whole number) or deactivate it
("Gesuch zurückziehen"). A deactivated request is retained for the audit trail but never listed. The
subject (material / item) itself is fixed once posted — an edit changes only quantity/quality/remark.

**Acceptance**
- [ ] A non-owner edit/deactivate is rejected (403); a stale-version edit is a 409.
- [ ] Deactivating an already-deactivated request records no second audit event.

**Enforced by:** `MaterialRequestServiceTest` · **Code:** `MaterialRequestService#updateRequest`/
`#deactivate`, `MaterialRequestUpdateRequest`

### REQ-MARKET-017 — Fulfilment interest ("Ich kann liefern"), owner-only supplier anonymity

Any member who can supply a request signals it ("Ich kann liefern"); the requester (owner) alone
sees the supplier names, every other viewer sees only the count — the request-side mirror of
REQ-MARKET-006. A member cannot signal on their own request; the signal is idempotent and guarded by
a unique `(request, user)` constraint through the non-transactional find-or-create retry of
[`backend-concurrency.md`](../agents/backend-concurrency.md)
(`ObjectProvider<Self>` self-proxy, `REQUIRES_NEW` inner method, catch `DataIntegrityViolationException`).
Withdrawing removes the signal (idempotent). Supplier identities never cross the live-sync socket.

**Acceptance**
- [ ] A non-owner request-detail response carries only the supplier count, never names; an owner
response carries the names.
- [ ] Signalling on one's own request is rejected (403); a duplicate signal is a no-op; a concurrent
duplicate is an idempotent success, never a 500.

**Enforced by:** `MaterialRequestServiceTest`, `MaterialExchangeRequestRepositoryDataTest` · **Code:**
`MaterialRequestService#signalFulfillment`/`#withdrawFulfillment`, `MaterialRequestBoardService#detailDto`,
`MaterialExchangeRequestInterest`

### REQ-MARKET-018 — UI: one board, view and scope segments, mode-aware create menu, live update, live multi-user sync

`/materialboerse` renders offers and requests as two views of **one** master-detail board. In its
toolbar, the segment „Angebote (n)" / „Gesuche (n)" picks the view and „Alle n · Meine n" the scope, so
the former four combinations stay reachable (`?view=offers|requests&scope=all|mine`, REQ-MARKET-009).
The board counts are filter-independent, and the scope segment shows the active view's totals.
In the Gesuche view the page head's create menu reads „Gesuch erstellen" with the entries „Material
suchen" / „Item suchen". One toolbar serves both views (search, min quality on the request's
stated floor, min desired quantity, sort). „Ohne gestohlene" is available in the offers view.
Each view keeps its own stored filters (REQ-UI-017), written back into the shared toolbar when the
view changes. A request row shows the subject, the requester with badges, „Q≥ <min quality>" when
set and the desired quantity. The detail shows when it was posted, three figures (Min. Qualität, Menge,
Lieferanten) and „Ich kann liefern". The
create/edit modal carries the Material/Item radio, the catalogue pickers
(material search + item search, REQ-MARKET-012), the optional min-quality field (both kinds) and the desired
quantity (SCU/Stück, no stock cap). Every interaction updates the DOM in place through `krtFetch`
(REQ-FE-001…014, no full-page reload); the description renders server-side via `@markdown`; no native
dialogs. Because several members see the board at once, a peer's request create / deactivate /
fulfilment change propagates over the shared `materialboard` `/ws/sync` room (REQ-FE-015, ADR-0094)
on a **new `requests` section key** beside the offers' `board` key — wired at all three
mirror points at once (acting-client broadcast ↔ `LiveSyncTopicClass.MATERIALBOARD` accept-list ↔
receiving-client apply map, REQ-FE-010) and pinned by `LiveSyncSectionMapParityTest`. The receiver
refreshes only the visible board (the `requests` key never re-pulls the offers list and vice-versa).

**Acceptance**
- [ ] View and scope switches, filters, sorting and writes update the board in place.
  The create menu follows the active view.
- [ ] A request create/deactivate/fulfilment by one member refreshes the Gesuche board of another
member viewing it, with no description body, supplier identity or location crossing the socket.
- [ ] The `MATERIALBOARD` whitelist is exactly `{board, requests}` and every `sendChanged` key across
the materialboerse modules is whitelisted (parity test).

**Enforced by:** `MaterialgesuchPageControllerMvcTest`, `MaterialboersePatternRenderTest`,
`LiveSyncSectionMapParityTest`, `MaterialboardRequestModalE2eTest`, CI Playwright · **Code:** `materialexchange/materialboerse.html`,
`materialexchange/fragments/materialgesuch-board.html`, `materialexchange/fragments/materialgesuch-modal.html`, `materialboerse.js`,
`materialgesuch-modal.js`, `LiveSyncTopicClass.MATERIALBOARD`

### REQ-MARKET-019 — Audited area (requests)

Every state-mutating request activity (create, edit, deactivate, fulfilment signal, fulfilment
withdraw) writes exactly one `audit_event` row under `AuditDomain.MARKET`, in the business
transaction, with a PII-free `key=value` details payload (`kind` / material-id, product-key or
catalogue row /
`minQuality` / `amt` or `qty` / description **length** only — never the description body, never
usernames, never location). The subject label is the material name or the item's display name. The
new event types are `MARKET_REQUEST_CREATED` / `MARKET_REQUEST_UPDATED` / `MARKET_REQUEST_DEACTIVATED`
/ `MARKET_REQUEST_INTEREST_SIGNALLED` / `MARKET_REQUEST_INTEREST_WITHDRAWN`; the unified audit viewer's
Materialbörse tab lists them (no new domain). See `docs/specs/audit.md` (REQ-AUDIT-001/002).

**Acceptance**
- [ ] Each request mutation records its `MARKET_REQUEST_*` event; no description body or handle
appears in `details`.

**Enforced by:** `MaterialRequestServiceTest`, `docs/specs/audit.md` coverage · **Code:**
`MaterialRequestService`, `AuditEventType`, `AdminAuditLogPageController`

### REQ-MARKET-020 — Notify the requester when a member signals fulfilment

When a member signals they can supply a request (REQ-MARKET-017), the request's owner receives an
in-app notification (the request-side mirror of REQ-MARKET-011). This reuses the data-driven engine
(REQ-NOTIF-007, ADR-0015): the signal path publishes a `MaterialRequestFulfillmentSignalledEvent`
carrying the owner as the directed recipient (`contextRecipientUserId`), and a seeded default rule (V225)
resolves it through a single `EVENT_RECIPIENT` selector with `exclude_actor = TRUE`. The notification
is emitted only on a genuinely new signal, after commit (REQ-NOTIF-002). The supplier's name is a
render parameter — a permitted disclosure because the notification reaches only the owner
(REQ-MARKET-017 owner-only supplier anonymity). Adding the `MATERIAL_REQUEST_FULFILLMENT_SIGNALLED` event /
notification types needs no schema migration (open enums, REQ-NOTIF-003).

**Acceptance**
- [ ] Signalling fulfilment on an active request notifies the owner (after commit), excluding the
signalling member; a duplicate signal emits nothing.
- [ ] The notification renders via `notifications.type.MATERIAL_REQUEST_FULFILLMENT_SIGNALLED` (DE +
EN + base bundles, `{lieferant}`/`{material}` placeholders).

**Enforced by:** `MaterialRequestServiceTest`, `MessageBundleConsistencyTest` · **Code:**
`MaterialRequestService#signalFulfillmentInNewTransaction`,
`materialexchange/api/events/MaterialRequestFulfillmentSignalledEvent`, `notification/api/NotificationEventType`,
`notification/api/NotificationType`,
`db/migration/V225__seed_material_exchange_request_fulfillment_notification_rule.sql`

### REQ-MARKET-023 — Item offers and requests show a component's type, size, grade and class

An item offer and an item request show the Lager chips beside the item's name, in the board row and
in the detail, e.g. `FR-66 [SCHILD] [S1 · A] [MILITÄR]`, so a member sees which variant is offered
or wanted.

- The chips follow the Lager rules (REQ-INV-061, REQ-INV-062): only a ship component gets the
  type, size/grade and class chips; every other item shows its category chip. A material row and an
  item whose product names no catalogued game item render as before, with the plain name only.
- `MaterialExchangeOfferDto` and `MaterialRequestDto` carry a `gameItem` reference
  (`GameItemReferenceDto`), resolved from the row's blueprint product key to the product's output
  item, or from the row's catalogue row itself (ADR-0372), following the redirect of a row a
  catalogue merge retired. The flat `itemName` stays the displayed name.
- A board page resolves all its item rows in at most three queries (`ExchangeItemReferences`): one
  scan of the active blueprint products, skipped for a page without product keys, one batch load of
  the game items, and the redirect lookup only for an id the batch load missed. A page without an
  item row issues none, so no read adds a query per row.
- The chips sit in the list and detail fragments the live refresh fetches (REQ-MARKET-001), so a
  peer's change keeps them. The change is read-only; the `MARKET` audit trail is unchanged.

**Acceptance**

- [x] An item offer and an item request for FR-66 show `[SCHILD] [S1 · A] [MILITÄR]` in the row and
  the detail, also after an in-place refresh of the list.
- [x] Material offers and requests render as before.
- [x] The game items of a board page resolve in one batch.
- [ ] An item offer or request named by its catalogue row shows the same chips as one named by its
  product.

**Enforced by:** `MaterialboersePatternRenderTest` chip cases, `ExchangeItemReferencesTest`,
`MaterialExchangeServiceTest` and `MaterialRequestServiceTest` game-item cases,
`BlueprintProductServiceTest#outputItemIdsByProductKey_*` · **Code:**
`ExchangeItemReferences`, `BlueprintProducts#outputItemIdsByProductKey`,
`MaterialExchangeBoardService`, `MaterialRequestBoardService`, `materialexchange/materialboerse.html`,
`materialexchange/fragments/materialgesuch-board.html`, `kernel/fragments/item-chips.html` ·
**Issues:** #2725

## Monitoring

Active offers and active requests are exported as the gauges
`basetool_material_exchange_active_count` / `basetool_material_request_open_count`
(`BusinessMetricsCollector`; REQ-OBS-011 in [`observability.md`](observability.md)). The `MARKET`
audit domain is deliberately excluded from the `AuditDomainSilenceAnomaly` alert
(`monitoring/prometheus/alerts/business.yml`, a 30-day window) because board traffic is bursty.

## Out of scope

- Moving inventory / recording the actual handover (off-tool, REQ-MARKET-003).
- Pricing, escrow, or aUEC settlement.
- A "nur ohne Interessenten" filter (deliberately dropped from the final design).

## Open questions

- Whether to surface a lightweight per-offer "kontaktieren" shortcut (Discord handle) later — parked.
