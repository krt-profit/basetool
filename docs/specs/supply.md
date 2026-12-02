> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-14.
> **Owner area:** SUP · **Related ADRs:** [ADR-0252](../adr/0252-stockcommands-gains-the-pool-and-donation-commands.md),
> [ADR-0253](../adr/0253-material-supply-and-purchasing-are-two-modules.md),
> [ADR-0320](../adr/0320-a-need-shows-its-linked-orders-stock-and-only-donations-and-purchases-cover-it.md),
> [ADR-0374](../adr/0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md)

# Bedarf & Spenden (supply)

## Context & goal

The Bereich Profit's concept „Handelsbeauftragte" asks the tool to record what a unit needs and what
members donate, so the pilot's abort criterion — falling willingness to donate — can be measured. This
spec governs the first half of [`SUPPLY_AND_PURCHASING_PLAN.md`](../archive/SUPPLY_AND_PURCHASING_PLAN.md): the
module `supply` (rank 11 of the domain map) with the needs of the raising units and the material
donations of the members. It handles no money; the second half, `purchasing`, builds on it and lives in
[`purchasing.md`](purchasing.md). Tracked in krt-profit/basetool#2573.

## Requirements

### REQ-SUP-001 — Feature switch

The supply surface is enabled by the runtime system setting `supply.enabled`, default off. While it is
off, every supply endpoint except `GET /api/v1/supply/state` and the admin endpoints answers `404`
(`SUPPLY_DISABLED`), and the sidebar shows no supply entry. An admin switches it on the page
`/admin/supply`; the change is audited (`SUPPLY_SETTINGS_CHANGED`).

**Acceptance**

- [x] With the switch off a need list answers 404 `SUPPLY_DISABLED`.
- [x] The state endpoint answers while the switch is off.

**Enforced by:** `SupplyNeedServiceTest`, `SupplySettingsServiceTest` · **Code:**
`supply/internal/SupplySettingsService`, `supply/web/SupplyStateController`, frontend
`SupplyFeatureState`

### REQ-SUP-002 — Unit settings

An admin marks any active org unit as `may_raise_needs` and / or `accepts_donations`. No unit is
hardcoded; a unit without a setting does neither. Changes are audited (`SUPPLY_UNIT_SETTING_CHANGED`)
and carry the setting's own version. The admin page is an administration tool and lists and changes
every unit under any active org unit (REQ-ORG-032); the manage flag it returns for a unit follows
REQ-SUP-003.

**Enforced by:** `SupplyUnitSettingServiceTest` · **Code:** `supply/internal/SupplyUnitSettingService`,
`supply/web/SupplyAdminController`

### REQ-SUP-003 — Raising a need

The minimum-stock shortcut links a shortage to this form ([ADR-0302](../adr/0302-minimum-stock-levels-allocate-free-stock-exclusively-top-tier-down.md)).
A Logistician of a unit with `may_raise_needs`, the lead included, and an admin raise a need: a
material xor a game item, an amount above zero (whole units for pieces and game items), a quality
tier for a material (the base tier when omitted), a priority and an optional job order of that unit.
A responsibility transfer keeps the existing link and uses the new responsible unit in coverage
notices (REQ-SUP-023, REQ-SUP-024).
Any other caller receives 403. The catalogue entry and the tier of a need are fixed; a different one
is a new need. A game item the P4K retired cannot be raised, and a need that holds one cannot be
edited, only withdrawn (`CATALOGUE_ITEM_RETIRED`, REQ-P4K-013). A unit's leadership seat always confers the contextual Logistician authority of that
unit (`hasRoleInOrgUnit(unit, LOGISTICIAN)`), so the lead is no separate case and no gate evaluates
the two differently.

Who manages a unit follows the active org unit (REQ-ORG-032): with a unit selected, the caller
manages that unit only, and only when they hold the grant there; under „Alle meine Org-Einheiten"
every unit they manage. An admin manages every unit while no unit is selected and only the selected
unit while one is. One rule decides it on every manager surface of the module and on every flag that
offers one: raising and editing needs and the need form's job-order picker, the incoming donations
and their unit choice, receiving, declining and recording donations, the manage flag of each unit
the forms offer, and the units whose statistics a manager reads (REQ-SUP-013). The write gates ask
`SupplyAccessPolicy#canManageUnit` (`hasRoleInOrgUnit`), the flags and lists
`SupplyAccessPolicy#managedUnits`, and both answer alike. The open needs every member reads, the
organisation-wide reads of the governing leadership, to which every admin belongs, and the admin
page of REQ-SUP-002 do not depend on it.

The tabs „Eingehende Spenden" and „Statistik" do not depend on it either (ADR-0329): a tab flag that
reads false deletes the member's stored favourite, phone slot and start page of that tab
(REQ-UI-032). Both read `SupplyAccessPolicy#managedUnitsInAnyContext`, the units the caller manages
whatever unit is selected (every unit for an admin, otherwise the units they lead or are a
Logistician of): „Eingehende Spenden" is offered while one of them is an active unit that accepts
donations (`SupplyTabAccessService`), „Statistik" by the statistics gate
`SupplyAccessPolicy#canReadStats` (REQ-SUP-013). The pages themselves follow the active org unit:
„Eingehende Spenden" lists only the units the caller manages there, an empty page and never a `403`
under a unit they do not manage, which then points to the switcher
(`supply.incoming.noUnitInContext`, `SupplyIncomingEmptyStateRenderTest`).

The need form offers the job order as a picker: the open and in-progress orders of the units the
caller manages (every raising unit for an admin while no unit is selected), filtered to the selected
unit (`GET /api/v1/supply/needs/job-orders`). A newly linked order must belong to the need's unit and be
`OPEN` or `IN_PROGRESS`; a link to an order that has closed since survives an edit unchanged, and an
edit sends the link back instead of clearing it (ADR-0320).

The „Bedarf anlegen" shortcut of a low minimum stock level (REQ-INV-068) uses the same gate and
opens the form prefilled from the `needUnit`, `needMaterial` (or `needItem` and its display name
`needItemName` for a game item), `needTier` and `needAmount` query parameters of `/supply/needs`.

**Item picker.** The need form, the pledge dialog (REQ-SUP-007) and the recorded-donation dialog
(REQ-SUP-011) pick a game item from the items the Lager books (REQ-INV-029) through the
server-searched picker `remote-game-items` (REQ-FE-016); no item list is preloaded, so none is cut
off. A form set to an item asks for one before it sends, and opening a form clears its pickers.

**Acceptance**

- [x] An admin with a unit selected gets the manage flag, the job-order link, the receive action, the
  unit choices and the job-order picker only for that unit, and the write gates refuse every other
  unit.
- [x] For every caller the manage flag of a unit agrees with the write gate of its actions.
- [x] A lead or Logistician who selects a unit they do not manage keeps both tabs and manages no
  unit there, so „Eingehende Spenden" lists none; an admin with any unit selected keeps both tabs.

**Enforced by:** `SupplyNeedServiceTest` (`leadRaisesNeedAsLogistician`,
`aNeedForAGameItemTheP4kRetiredIsRefused`), `SupplyNeedOrderRenderTest`, `SupplyItemPickerE2eTest`,
`SupplyAccessPolicyTest`, `SupplyManagedUnitsTest`, `SupplyMapperTest`,
`SupplyUnitSettingServiceTest`, `SupplyTabAccessServiceTest`
· **Code:** `supply/internal/SupplyNeedService`, `supply/internal/SupplyAccessPolicy`,
`supply/internal/SupplyManagedUnits`, `supply/internal/SupplyTabAccessService`, `supply/needs.html`,
`static/js/supply/supply-needs.js` · **Related:** REQ-INV-068, REQ-ROLE-002, REQ-ORG-032,
REQ-UI-026, ADR-0329

### REQ-SUP-004 — Purchasable flag

A need is purchasable only when the raising unit sets `purchasable` with a reason code
(`HIGH_FARM_EFFORT`, `RARE_SOURCE`, `TIME_CRITICAL`, `OTHER`) and a maximum unit price above zero in
whole aUEC. Without the flag no deal may reference the need (REQ-PUR-010).

**Enforced by:** `SupplyNeedServiceTest` · **Code:** `supply/internal/SupplyNeedService`

### REQ-SUP-005 — Need lifecycle

A need moves `OPEN` → `PAUSED` ⇄ `OPEN` → `FULFILLED` | `WITHDRAWN`. It becomes `FULFILLED` in the
statement that adds the covering amount; `FULFILLED` and `WITHDRAWN` are terminal. The covered amount is
added by single `UPDATE` statements that leave the need's version alone (REQ-SUP-019).

**Enforced by:** `SupplyNeedServiceTest` · **Code:** `supply/internal/SupplyNeedService#credit`,
`supply/internal/SupplyNeedRepository`

### REQ-SUP-006 — Need visibility and redaction

The same scoped need projection decides purchase-field visibility for list, detail and
mutation responses.

Every member sees the `OPEN` needs; the managers of a unit, the governing leadership and an admin see
every state of the unit's needs. The maximum unit price, the purchased amount and the UEX reference
price are returned only to the raising unit's lead and Logisticians, the governing leadership (the
governing Bereich's Bereichsleiter, the Organisationsleitung, admin) and a trade delegate (through the
`NeedPriceAudience` SPI the purchasing module implements); for everyone else the properties are absent
from the response, not null-filled by the client.

The needs list takes an optional `coverage` filter: `UNCOVERED` keeps the open needs nothing is
credited to, `PARTIAL` the open needs credited in part. The page total counts the filtered set
(the „Bedarf & Spenden“ dashboard widget, REQ-UI-034).

**Enforced by:** `SupplyMapperTest`, `NeedCoverageDataTest` · **Code:** `supply/internal/SupplyMapper`,
`supply/internal/SupplyAccessPolicy`, `supply/internal/NeedCoverage`

### REQ-SUP-007 — Pledge

Any member pledges a donation of a material or a game item, a quality and an amount above zero to a
unit with `accepts_donations`, optionally credited to one of that unit's open needs and optionally from
one of the member's own Lager rows, picked in the dialog (REQ-SUP-025). A pledge credited to a need
takes the unit and the catalogue entry from the need and must satisfy its tier. A pledge or a
recorded donation (REQ-SUP-011) of a game item the P4K retired is refused, whichever of the request,
the need or the Lager row names it (`CATALOGUE_ITEM_RETIRED`, REQ-P4K-013).

**Enforced by:** `SupplyDonationServiceTest` · **Code:** `supply/internal/SupplyDonationService#pledge`

### REQ-SUP-008 — Earmark

A pledge from a Lager row earmarks the pledged amount on the row in the same transaction
(REQ-INV-057, REQ-INV-058). The earmarked amount cannot be sold, discarded, transferred or pledged again
until the pledge is received, declined or withdrawn. The pledge takes the row's lot lock first, then
the row's lock; a row deleted while that lock waits is a `404` „Stock row not found" (REQ-INV-071).
The personal Lager row offers „Spenden" (a dialog for the receiving unit, the amount up to the free
remainder) and shows the pledged slice as a chip (REQ-INV-058).

**Enforced by:** `SupplyDonationServiceTest`, `InventoryPoolCommandsTest`, `InventorySupplyRenderTest`,
`SupplyPledgeReceiveE2eTest`, `SupplyDonationStockLockRaceIntegrationTest` · **Code:** `supply/internal/SupplyDonationService`,
`supply/internal/SupplyDonationEarmarks`, `inventory/api/StockCommands`, `static/js/supply/supply-lager.js`

### REQ-SUP-009 — Receive

The lead or a Logistician of the receiving unit, or an admin, confirms a pledge with a received amount
between zero and the pledged amount and a location; who manages the unit follows the active org unit
(REQ-SUP-003). In the same transaction the received amount moves into the unit's pool — from the
earmarked row by `transferToPool`, otherwise by `bookIntoPool` — the donation becomes `RECEIVED` or
`PARTIALLY_RECEIVED`, and the credited need's progress includes it.
The receipt transfers from the live earmark carrier at its current quality and stolen marker.
If that carrier disappears while the receipt waits for its lock, a fresh transaction rechecks the
pledge and the absence of any carrier, then books the received amount into the pledge's
destination with its original catalogue facts (REQ-INV-071). The same fallback applies when the
original row is already absent and no live earmark exists before and after planning.

**Storage place (REQ-P4K-039):** the receipt books into only a place a picker offers; a hidden or
reference-only one is a `400` `LOCATION_NOT_OFFERED`.

**Enforced by:** `SupplyDonationServiceTest`, `SupplyDonationStockLockRaceIntegrationTest` ·
**Code:** `supply/internal/SupplyDonationService#receive`

### REQ-SUP-010 — Decline and withdraw

The receiving unit declines a pledge with a reason code (`WRONG_ITEM`, `NOT_NEEDED`,
`QUALITY_TOO_LOW`, `DONOR_ABSENT`, `OTHER`); the donor withdraws an unreceived pledge. Both release the
earmark.

A patch change's wipe withdraws every pledge earmarked on a row it deletes
([REQ-PATCH-013](patch-change.md#req-patch-013--what-depends-on-a-wiped-row-goes-with-it)): the
pledge is withdrawn as its donor would withdraw it, with the usual notice, and keeps the patch
change as its reason (`supply_donation.withdrawn_by_patch_change`, V423), which only a withdrawn
donation holds; the earmark goes with the row. The supply trail records one summary event per
trigger (`DONATIONS_WITHDRAWN_BY_PATCH`).

„Meine Spenden" and „Eingehende Spenden" show that reason: beneath the status „Zurückgezogen" such a
pledge names the patch change by its current label („Patchwechsel 4.4"); a pledge its donor
withdrew shows the status alone. The donation DTO carries the label (`withdrawnByPatchLabel`),
which the mapper reads once per page through `supply.api.SupplyPatchLabels`, a port the
patch-change module implements. The lists refresh in place through the rooms the wipe publishes
(REQ-SUP-018, REQ-PATCH-018).

**Enforced by:** `SupplyDonationServiceTest`, `SupplyPatchWipeServiceTest`,
`PatchChangeWipeIntegrationTest`, `SupplyMapperTest`, `SupplyWithdrawalReasonRenderTest` ·
**Code:** `supply/internal/SupplyDonationService`, `supply/internal/SupplyPatchWipeService`,
`supply/internal/SupplyMapper`, `supply/api/SupplyPatchLabels`,
`templates/supply/fragments/status-chip.html`

### REQ-SUP-011 — Recorded donation

The lead or a Logistician of a receiving unit records a donation already received, for a named member or
without a donor, and books it into the pool in the same transaction. The page picks the donor from the
member search or leaves it empty.

**Storage place (REQ-P4K-039):** the recorded donation books into only a place a picker offers; a
hidden or reference-only one is a `400` `LOCATION_NOT_OFFERED`.

**Enforced by:** `SupplyDonationServiceTest`, `SupplyPledgeReceiveE2eTest` · **Code:** `supply/internal/SupplyDonationService#record`

### REQ-SUP-012 — Donor visibility

A donation has no anonymous mode: the receiving unit has to know in the game who hands the goods over.
The donor's name is returned to the donor, the lead and the Logisticians of the receiving unit, the
governing leadership and an admin, and to nobody else. The audit row names the donor as its target.

**Enforced by:** `SupplyMapperTest` · **Code:** `supply/internal/SupplyMapper`

### REQ-SUP-013 — Statistics

Per month and receiving unit the module reports the number of received donations, the distinct donors
and the received amount per material or item. A member sees their own totals; the managers of a unit
see their unit; the governing leadership sees every unit and the per-donor list.

Who reads the unit statistics does not depend on the selected org unit
(`SupplyAccessPolicy#canReadStats`: the governing leadership and the lead or a Logistician of at
least one unit in any context, ADR-0329). Whose figures a lead or Logistician outside the governing
leadership reads follows it: the units they manage in the active context (REQ-SUP-003), none under
a unit they do not manage.

**Enforced by:** `SupplyStatsServiceTest`, `SupplyAccessPolicyTest` · **Code:**
`supply/internal/SupplyStatsService`, `supply/internal/SupplyAccessPolicy`

### REQ-SUP-014 — No free text

A donation and a need carry no free text. Every text column is a code, so no person can be named in
them, and the person search lists them as exempt.

**Enforced by:** `PersonSearchCoverageTest` · **Code:** `supply/internal/SupplyMentionSource`

### REQ-SUP-015 — Transfer notice

A donation that changes a Lager row's owner produces the donation notices (REQ-SUP-016) and neither the
owner-change notices of REQ-INV-055 nor the booked-out-by-other notice of REQ-INV-056:
`StockCommands#transferToPool` publishes no event.

**Enforced by:** `InventoryPoolCommandsTest` · **Code:** `inventory/internal/InventoryStockCommands`

### REQ-SUP-016 — Notifications

A pledge tells the receiving unit's lead and Logisticians (`SUPPLY_DONATION_PLEDGED`, cleared when the
pledge is received, declined or withdrawn); a received or partially received donation and a declined one
tell the donor (`SUPPLY_DONATION_RECEIVED`, `SUPPLY_DONATION_DECLINED`). After commit, actor excluded,
mutable (REQ-NOTIF-027), no free text. The pledge notice carries the donor's name.

**Enforced by:** `NotificationRuleEngineIntegrationTest`, `NotificationTypeMessageCoverageTest` ·
**Code:** `supply/api/events/SupplyNotices`, `V286__seed_supply_notification_rules.sql`

### REQ-SUP-017 — Audit

Every supply mutation records its `SUPPLY` audit event in the same transaction (REQ-AUDIT-001): the
event types `NEED_RAISED`, `NEED_UPDATED`, `NEED_PAUSED`, `NEED_RESUMED`, `NEED_WITHDRAWN`,
`NEED_FULFILLED`, `DONATION_PLEDGED`, `DONATION_RECEIVED`, `DONATION_DECLINED`, `DONATION_WITHDRAWN`,
`DONATION_RECORDED`, `SUPPLY_UNIT_SETTING_CHANGED` and `SUPPLY_SETTINGS_CHANGED`. Stock movements
additionally record their `INVENTORY` events.

**Enforced by:** `SupplyNeedServiceTest`, `SupplyDonationServiceTest` · **Code:**
`audit/api/AuditEventType`

### REQ-SUP-018 — Live update

Every supply write updates the page in place through `krtFetch` and propagates to peers on the topics
`supply-needs` (sections `needs`, `mine`, `stats`) and `supply-donations:{unitId}` (section
`donations`).

**Enforced by:** `LiveSyncTopicRegistryParityTest`, `LiveSyncSectionMapParityTest` · **Code:**
`static/js/supply/supply-common.js`, `kernel/livesync/LiveSyncTopicClass`

### REQ-SUP-019 — Locking

A need and a donation each carry their own `version`; the unit setting carries its own. What a donation
or a delivery covers is added by single statements that leave the need's version alone, so editing a
need does not conflict with a concurrent donation to it.

**Enforced by:** `SupplyNeedServiceTest` · **Code:** `supply/internal/SupplyNeed`

### REQ-SUP-020 — Privacy

Donations are part of the donor's data export. On erasure the donor is detached and the donation kept; a
pledge that was never received is withdrawn first. The account merge moves the donations to the
surviving account.

**Enforced by:** `GdprParticipantCoverageTest`, `PersonalDataExportCatalogueTest`,
`UserReassignmentOrderTest` · **Code:** `supply/internal/SupplyExportSections`,
`supply/internal/SupplyUserErasure`, `supply/internal/SupplyUserReassignment`

### REQ-SUP-021 — List tables

The supply tables keep their column headers visible below the sticky page header while the page
scrolls, and above 768 px a row's actions sit side by side on one line. The tables do not clip their
content, so a row's „⋯" menu is never cut off by the table; it opens upwards when it does not fit
below (REQ-UI-027).

The needs table wraps long material and item names, including names without spaces. At tablet
width it reduces horizontal cell padding and lets headings and badges wrap so the table fits the
content area without horizontal page scrolling (REQ-UI-009).

**Enforced by:** `SupplyNeedsTableLayoutE2eTest` · **Code:** `static/css/pages/supply/supply.css`,
`static/js/kernel/krt-overflow-menu.js`, `static/js/kernel/common-handlers.js`

### REQ-SUP-022 — Needs and donations show a component's type, size, grade and class

A need and a donation for a game item show the Lager chips beside the item's name on the needs list,
„Meine Spenden" and „Eingehende Spenden", e.g. `FR-66 [SCHILD] [S1 · A] [MILITÄR]`.

- The chips follow the Lager rules (REQ-INV-061, REQ-INV-062): only a ship component gets the
  type, size/grade and class chips; every other item shows its category chip. A material need or
  donation renders as before.
- `NeedDto.gameItem` and `DonationDto.gameItem` are a `GameItemReferenceDto`
  (`GameItemReferenceDto.of`), read from the `game_item` row the list reads already fetch, so no
  read adds a query per row.
- The chips sit in the result fragments the live refresh fetches (REQ-SUP-018). The change is
  read-only; the `SUPPLY` audit trail is unchanged.

**Acceptance**

- [x] A need, the caller's own donation and an incoming donation for FR-66 show `[SCHILD] [S1 · A] [MILITÄR]`,
  also in a refreshed result fragment.
- [x] Material needs and donations render as before.

**Enforced by:** `SupplyItemChipsRenderTest`, `SupplyMapperTest` game-item cases · **Code:**
`SupplyMapper`, `supply/needs.html`, `supply/my-donations.html`, `supply/incoming-donations.html`,
`kernel/fragments/item-chips.html` · **Issues:** #2725

### REQ-SUP-023 — A linked need shows its order's stock

A link may be created only while the order is the raising unit's responsibility (REQ-SUP-003).
The link stays when responsibility moves to another unit. The raising unit can still follow the
order under REQ-ORDERS-052. Coverage notices go to the raising unit and name the order's current
responsible unit.

For the managers of the raising unit (an admin among them by the rule of REQ-SUP-003), an `OPEN` or
`PAUSED` need linked to a job order shows that order's number and, when the order is open or in
progress and requires the need's material at the need's tier, the order-linked stock attributed to
that requirement next to the requirement —
„Auftrag #42: 12,4 von 12,4 SCU im Bestand" — with an „Auftrag gedeckt" chip once the stock reaches
it. The figures are those of the material-demand overview for that order (REQ-ORDERS-034), read
through `joborder.api.JobOrderMaterialCoverage` in one batch per page (REQ-DATA-003).

- The coverage is a hint. It never adds to the need's covered amount, never fulfils it and is not
  audited; only received donations and accepted deliveries cover a need (REQ-SUP-005, ADR-0320).
- Any other caller receives neither the `jobOrder` nor the `jobOrderId` property on the need, on
  every read that returns needs, the Lager's donation targets (REQ-SUP-026) included; the order's
  own visibility is not widened.
- The hint is computed when the need list renders and refreshes with it (REQ-SUP-018).

**Enforced by:** `JobOrderMaterialCoverageTest`, `SupplyMapperTest`, `SupplyNeedOrderRenderTest` ·
**Code:** `joborder/api/JobOrderMaterialCoverage`, `supply/internal/SupplyMapper`,
`supply/internal/NeedOrderDto`, `supply/needs.html`

### REQ-SUP-024 — The unit is told when a linked order is covered

When the job order linked to an `OPEN` material need has order-linked stock that reaches the order's
requirement for the need's material and tier (the figures of REQ-SUP-023), the raising unit's lead and
Logisticians receive `SUPPLY_NEED_ORDER_COVERED` once: „Auftrag #42 von ARGON hat Stileron im Bestand –
der Bedarf ist noch offen". It opens the needs page with that need's row focused (REQ-NOTIF-032).

- The `supply_order_covered` timed producer (REQ-NOTIF-026) raises it while the supply surface is
  switched on. `supply_need.order_covered_notified_at` (V312) marks the need by an atomic update that
  leaves its version alone; only the run whose update changed the row publishes.
- Changing or removing the link clears the marker, so a newly linked order is announced again.
- Fulfilling or withdrawing the need publishes `SUPPLY_NEED_CLOSED`, which clears its covered-order
  notices.
- The notice changes nothing on the need (ADR-0320); it carries names and the order number only, no
  free text. Mutable, like every supply notice.

**Enforced by:** `SupplyOrderCoveredNoticeProducerTest`, `SupplyNeedServiceTest`,
`SeededNotificationRulesIntegrationTest`, `NotificationTypeMessageCoverageTest` · **Code:**
`supply/internal/SupplyOrderCoveredNoticeProducer`, `supply/api/events/SupplyNotices`,
`V312__add_supply_need_order_covered_marker.sql`

### REQ-SUP-025 — The pledge dialog picks the stock from the member's Lager

The „Spende anmelden" dialog, for a need and for a free pledge, offers „Aus meinem Lager": the caller's
own Lager rows of the need's entry at the need's tier, or of the chosen material or game item, that are
not marked stolen and still have an amount not pledged yet, best quality first, each labelled with its
location, quality and free amount (`GET /api/v1/supply/me/donation-sources`).

- Choosing a row pledges from it (REQ-SUP-008): the quality comes from the row, the dialog shows the
  free amount, and the stock moves only when the unit receives the donation (REQ-SUP-009).
  „Nicht aus dem Lager" keeps the free pledge.
- The picker reloads when the material, the item or the kind changes; an answer a later change has
  overtaken is dropped.
- The read returns only the caller's own rows and changes nothing.

**Enforced by:** `SupplyDonationServiceTest`, `SupplyPledgeSourceRenderTest`,
`SupplyBackendClientTest` · **Code:** `supply/internal/SupplyDonationService#sources`,
`inventory/api/StockReads#donatableRows`, `supply/fragments/pledge-modal.html`,
`static/js/supply/supply-common.js`

### REQ-SUP-026 — A Lager rebook can become a pledge for a need

The Umbuchen dialog of „Mein Lager" offers a third mode, „Als Spende für einen Bedarf", while the
supply surface is on and the row can be pledged (it is not marked stolen). Choosing it rebooks nothing:
it closes the Umbuchen dialog and opens the Lager's donation dialog for the same row (REQ-SUP-008).

- That dialog offers „Für Bedarf": the open needs of the row's material or game item whose tier the
  row's quality reaches, of units that accept donations, oldest first, each labelled with the unit,
  the tier and the open amount (`GET /api/v1/supply/me/donation-targets?rowId=`). A chosen need sets
  the receiving unit; „Ohne Bedarf" keeps the unit choice.
- The pledge earmarks the row and credits the chosen need; the stock moves only when the unit
  receives the donation (REQ-SUP-009), and only then counts toward the need.
- The read needs the caller's own unstolen row and changes nothing.

**Enforced by:** `SupplyDonationServiceTest`, `InventorySupplyRenderTest`,
`SupplyPledgeSourceRenderTest`, `SupplyBackendClientTest` · **Code:**
`supply/internal/SupplyDonationService#targets`, `supply/fragments/lager-pledge-modal.html`,
`static/js/supply/supply-lager.js`, `inventory/inventory-my.html`, `static/js/inventory/inventory-my.js`

## Out of scope

Money, deals and partners ([`purchasing.md`](purchasing.md)); profit medals; any `/exchange/v1`
surface.

## Open questions

None; the decisions E-01 … E-12 and F-1 … F-4 are recorded in the plan.
