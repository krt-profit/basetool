# Activity audit logs — the unified admin audit trail

> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.

Area: `AUDIT` · Related: [`bank.md`](bank.md) (the bank's own audit trail, REQ-BANK-012),
[`observability.md`](observability.md) (the log-stream PII rule), [ADR-0037](../adr/0037-shared-multi-domain-activity-audit-log.md).

## Context

The Kartell bank already keeps an immutable, admin-only audit trail (REQ-BANK-012). The same
guarantee is extended to the eighteen areas of `AuditDomain` — **Lagerverwaltung** (`InventoryItem`),
**Auftragsverwaltung** (`JobOrder`), **Raffinerieverwaltung** (`RefineryOrder`), **Mein
Inventar** (`PersonalInventoryItem`), **Missionen** (`Mission`, `MissionTemplate`), **Operationen** (`Operation`),
**Rollen & Mitglieder** (`org_unit_membership`, epic #800), **Materialbörse** (`MaterialExchangeOffer` /
`MaterialExchangeInterest`), **Hangar** (`Ship`), **Blueprints** (`PersonalBlueprint`,
`DefaultBlueprint`), **Verbundene Anwendungen** (`ExchangeClient`, `ExchangeSettings`), **Bedarf & Spenden** (`SupplyNeed`, `SupplyDonation`), **Ankauf**
(`PURCHASING`), **Katalog** (`CATALOGUE`), **Patchwechsel** (`PATCH_CHANGE`), **Ruf**
(`REPUTATION`), **Handelsrouten** (`TRADE_ROUTE`) and **Loadouts** (`LOADOUT`). Every
activity in each area is captured into a separate, admin-only
log; all nineteen logs (the eighteen here plus the bank's) are read on one page with a tab switcher, and
each can be exported as a PDF or JSON for a chosen period.

The generic areas share **one** physical table (`audit_event`) with a `domain` discriminator; the
bank keeps its own `bank_audit_event` table (it has bank-specific reference columns and shipped
first). The storage choice and the unified-viewer architecture are recorded in
[ADR-0037](../adr/0037-shared-multi-domain-activity-audit-log.md).

---

### REQ-AUDIT-001 — Immutable, complete, admin-only activity audit log

The Exchange rollout ([#2078](https://github.com/krt-profit/basetool/issues/2078)) extended audit coverage to hangar and blueprint changes.
[ADR-0301](../adr/0301-being-a-job-order-assignee-grants-read-visibility-of-the-order.md) specifies the external job-order assignee events.

> **JobOrder audit scope:** The order records settlement, corrections, holder maintenance and
> reciprocal order movements with the financial write. The activity filter and both locales
> include the event types. Participant history is scoped to permitted order readers. Linked
> Bank outcomes and clarification follow their owning audit rules. See the [aUEC order
> contract](orders-auec.md) and [optional Bank contract](orders-auec-bank.md).
>
> **Bank audit scope:** Final debit-equivalent authority records `FUNDS_AUTHORISED` in the Bank
> trail, with the funding account, authorisation reference and amount. A requested authorisation
> also records the staff decision in the existing request audit. These entries commit with their
> effects and use the existing Bank activity filter. Private staff and approval notes stay in
> the Bank request or booking.
>
> The existing paragraphs and verification references below describe the current implementation baseline.

> **Status: shipped** (ADR-0298, ADR-0300, ADR-0302, map #2800) for the coverage additions of the
> amendment at the end of this requirement.

Every state-mutating activity in the generic areas writes exactly **one** row to an **append-only**
audit table (`audit_event`, modeled after `bank_audit_event` — no `@Version`, never updated except
by the Art. 17 handle anonymisation of REQ-SEC-062, which overwrites the name snapshots in place;
rows are deleted only by the admin purge, REQ-AUDIT-004, and the retention ceiling, REQ-AUDIT-006,
which share one code path) **in the same transaction as the business write**. An audit-insert
failure rolls the mutation back, so the trail has **no
silent gaps**. `AuditService.record` is `@Transactional(propagation = MANDATORY)`, which is what
makes "same transaction" a guard rather than a convention: a call with no transaction in progress
throws instead of quietly opening one of its own.

**The handful of audited *reads* are the deliberate exception, and they are not a relaxation of the
rule.** A read has no business write for the row to be atomic with (see
[REQ-SEC-058](security-and-access.md) exports and
[REQ-SEC-060](security-and-access.md) person search — reads of everything the
system holds about a person, whose misuse would otherwise leave no trace). Those call sites get
their own short **writable** transaction in the service that owns the operation —
`DataExportService#recordExport`, `PersonSearchService#recordSearch` — separate from the
`readOnly = true` transaction that served the read, because Spring marks a read-only transaction's
JDBC connection read-only and Postgres refuses the `INSERT` on it. What the separation costs is the
case where the row is written and the response never reaches the caller: an access recorded that
nobody received, which errs towards over-recording and is the safe direction for this trail.

**A controller must never call `record` itself.** A request handler has no transaction
(`open-in-view` is `false`, and nothing wraps the handler), so the call throws
`IllegalTransactionStateException` and the endpoint returns 500. This is gate-enforced by
`ArchitectureTest#controllerLayerMustNotWriteAuditRowsDirectly`, matched on the call site rather
than the package dependency — `AuditAdminController` legitimately injects `AuditService` to *query*
the trail for the viewer. Each event stores: timestamp (UTC), the acting user's id (FK `ON
DELETE SET NULL`) **plus** a denormalized actor-handle snapshot (the trail must survive user
deletion), the `domain`, the event type, the affected subject's id + a denormalized subject-label
snapshot, an optional target-user reference, a compact details payload, and the bounded
originating-client label of [REQ-AUDIT-005](#req-audit-005--the-trail-records-which-client-a-mutation-came-through).

Coverage is **complete**, including the cross-area writers and the system/automatic mutations.
A write a connected application makes through the exchange (REQ-XCH-015…-017, and a Logistician's
org-stock writes of REQ-XCH-045, earmarks included) records the same
events in the Blueprints, Lager, Materialbörse, Hangar and Missionen areas as the same write in the
web, naming its client (REQ-AUDIT-005):

- **Lager** — create (a booking of several entries records one create per entry, REQ-INV-073) /
  note / book-out (consume, transfer, sell — a mission-earmarked `SELL`
  books the seller-chosen per-mission `INCOME` attributions, REQ-INV-027) / **quantity-split
  assignment** (add / change amount / remove a job-order or mission allocation —
  `INVENTORY_ALLOCATION_ADDED` / `INVENTORY_ALLOCATION_CHANGED` / `INVENTORY_ALLOCATION_REMOVED`,
  including each actual job-order slice removal in single and bulk implicit releases,
  Variante C, REQ-INV-027) / personal-marker rebooking (Umbuchung — `INVENTORY_ITEM_DEPERSONALIZED`
  for personal→shared, `INVENTORY_ITEM_PERSONALIZED` for shared→personal, REQ-INV-007) / write-time
  stock merge (`INVENTORY_ITEM_MERGED` — `PIECE` automatically, `SCU` on the per-action opt-in,
  REQ-INV-026) / per-(entry, job-order) delivery-toggle (`INVENTORY_ITEM_DELIVERY_TOGGLED` —
  `delivered` lives on the job-order allocation since Variante C, REQ-INV-027) / bulk-checkout /
  **bulk rebooking** (Massen-Umbuchen — `INVENTORY_BULK_REBOOKED`, one summary event per action
  carrying the mode and the moved/skipped counts, REQ-INV-036; the individual moves are not audited
  separately, and a run that moved nothing records no event because it mutated no state) /
  a personal row's org-unit change (`INVENTORY_ORG_UNIT_CHANGED`, from / to as `kind:id` or `none`;
  a selection writes one `INVENTORY_BULK_ORG_UNIT_CHANGED` summary; an unchanged unit records
  nothing, REQ-INV-052) /
  a shared row's pool change by a Logistician of both units (`INVENTORY_POOL_CHANGED`, from / to as
  `kind:id`, the amount and whether it split; naming the row's own pool records nothing,
  REQ-INV-059; also a lot rebooking's move of a shared row without a unit into a pool, from `none`,
  REQ-INV-060) /
  the „gestohlen“ marker (`INVENTORY_STOLEN_MARKED` / `INVENTORY_STOLEN_UNMARKED` per row or split,
  with the amount and whether it split; a selection writes one `INVENTORY_BULK_STOLEN_CHANGED`
  summary; an unchanged row records nothing, REQ-INV-053) /
  connected false original material quantity corrections (`INVENTORY_QUANTITY_CORRECTED`, with
  provision identity, old/new quantity and bounded reason; ordinary true later loss stays distinct)
  and explicitly selected current-quality corrections (`INVENTORY_QUALITY_CORRECTED` per actually
  changed connected source portion, with provision identity, old/new quality, affected quantity and
  actual surviving row identity; a physical quality no-op emits neither a correction row nor a
  routine notice; the independent historical correction stays in JobOrder audit and fact history) /
  an exchange client's stock write (REQ-XCH-016: a book-in `INVENTORY_ITEM_CREATED`, a book-out the
  Lager's own `DISCARD` book-out, `INVENTORY_ITEM_CONSUMED`, a stolen flip the marker events above, each under the client's id) /
  the undo of a client's org-stock writes (`INVENTORY_ITEM_RESTORED` per shared row it removed,
  recreated or set back, with the amount afterwards and whether it was removed; an entry already as
  restored records nothing, REQ-XCH-046) /
  a unit's minimum stock levels (REQ-INV-068: `MIN_STOCK_LEVEL_SET` on create,
  `MIN_STOCK_LEVEL_CHANGED` only when minimum, target or tier changed, with from / to of all three,
  `MIN_STOCK_LEVEL_REMOVED` on delete; the subject is the level, labelled by the material or item name,
  the details carry the unit as `kind:id`, the material or game-item id, tier codes and amounts) /
  global wipe; plus the cross-area writers (refinery store → `INVENTORY_RECEIVED_FROM_REFINERY`,
  job-order handover — material handover **and** item delivery consuming the order's earmarked item
  stock, REQ-ORDERS-030 → `INVENTORY_HANDED_OVER`, job-order item-production consumption →
  `INVENTORY_CONSUMED_BY_PRODUCTION`, job-order item-production book-in →
  `INVENTORY_RECEIVED_FROM_PRODUCTION`, REQ-INV-032), the org-unit re-stamp on membership change,
  and the purge of a deleted member's warehouse rows and hangar
  (`INVENTORY_PURGED_ON_USER_DELETION`, REQ-DATA-008 — a summary event carrying the affected-row
  counts, since the set-based DELETE exposes no per-row ids). Two legacy types are retained for
  historical rows but no longer emitted: `INVENTORY_OWNER_REASSIGNED` (user deletion now purges
  instead of reassigning) and `INVENTORY_ITEM_UPDATED` (the whole-row edit endpoint went away with
  Variante C; an edit is now an allocation, note or rebooking event above).
- **Aufträge** — create (material/item) / edit / status / priority / blueprint-coverage variant-counting
  toggle / delete / completion (a single funnel — manual and auto-completion via handover both record
  exactly one `JOB_ORDER_COMPLETED`) / reassign / assignee add/remove/note / inventory unlink /
  material+item handover / item-production booking (`JOB_ORDER_PRODUCTION_BOOKED` — recording
  manufactured units and consuming the linked inventory, REQ-ORDERS-025) / claim upsert+withdraw /
  quality-tier catalogue create, update, deactivate and delete (`QUALITY_TIER_*`, REQ-ORDERS-036). A requesting-owner edit (REQ-ORDERS-023) reuses the
  existing `JOB_ORDER_UPDATED` or `JOB_ORDER_ITEM_UPDATED` event with a bounded
  `byRequester=true` details flag. Removing a material uses the order update event.
  `JOB_ORDER_MATERIAL_UNLINKED` remains available in the viewer for historical rows.
  Cancellation and reopening record `JOB_ORDER_STATUS_CHANGED` with the previous and next states.
  Active Staffel support starts with `JOB_ORDER_PARTICIPATION_ENROLLED` and ends with
  `JOB_ORDER_PARTICIPATION_ENDED`, with safe participation and unit ids and a bounded reason.
  Support a new assignee's one eligible Staffel starts automatically records
  `JOB_ORDER_PARTICIPATION_AUTO_ENROLLED` instead, the assignee as target user (REQ-ORDERS-080).
  An accepted money provision records `JOB_ORDER_MONEY_PROVIDED` in the same transaction as the
  durable operation, with its logical operation ID and exact amount. Linked provision and
  movement also correlate the decision to the exact attempt. The deciding employee is the actor
  when the Bank decision comes later. `JOB_ORDER_MONEY_BANK_DECIDED` records pending, refused,
  withdrawn and reversed linked outcomes using the order operation ID, attempt ID and state.
  A Bank-free movement records
  `JOB_ORDER_MONEY_MOVED` with its logical operation ID, purpose, net amount, exact fee and explicit
  new funds. A requester return, release, shortage or beneficiary payment uses the same event with
  its own purpose. A confirmed deposit from a holder or requester into an order's Bank account
  position uses it too, with zero fee and the attempt ID. `JOB_ORDER_MONEY_REASSIGNED` records each order's purpose leg in the same
  transaction. `JOB_ORDER_MONEY_CORRECTED` links a correction to its original operations, with one
  record per affected order. `JOB_ORDER_MONEY_HOLDER_IDENTITY_CHANGED` records the identity action
  and holder references. `JOB_ORDER_MONEY_RECIPIENT_CHANGED` records the designation ID and whether
  it is active, or the original and replacement IDs for a correction. These details carry no names
  or free text.
  `JOB_ORDER_MONEY_TARGET_CHANGED` records the previous and new target. An information edit uses
  `JOB_ORDER_UPDATED`. Automatic completion uses `JOB_ORDER_COMPLETED` in the same transaction.
  Matching replays and pre-submission refusals record no activity audit.
  `JOB_ORDER_MONEY_COMMITMENT_CHANGED` records the unit, commitment occurrence, before and
  outstanding amounts, and reason. Credit and correction add the logical operation ID. The same
  transaction records the affected occurrence and its order-visible history.
  A patch change's currency wipe records one summary event per trigger instead of per order
  (`JOB_ORDER_MONEY_CURRENCY_WIPED`, subject the patch change with its label, details `orders`,
  `shortages`, `shortageTotal`, `attemptsCancelled`, `commitmentsEnded` and `patchChange`,
  [REQ-PATCH-046](patch-change.md#req-patch-046--preview-audit-and-live-update-of-the-currency-wipe));
  its shortages, cancelled attempts and ended commitments carry no event of their own.
  Adding or removing an assignee who is not a direct member of the processing unit (REQ-ORDERS-047)
  records `JOB_ORDER_EXTERNAL_ASSIGNEE_ADDED` / `JOB_ORDER_EXTERNAL_ASSIGNEE_REMOVED` in place of
  `JOB_ORDER_ASSIGNEE_ADDED` / `_REMOVED`, also when the assignee reads the order anyway as a member
  of the Profit hierarchy; the assignee is the
  target user, and the details carry only `assignee=<id>` — no handle, unit name or free text.
  An assignee that money on an aUEC order made automatically (REQ-ORDERS-080) records
  `JOB_ORDER_ASSIGNEE_AUTO_ADDED` instead, the details carrying `assignee=<id>`, the bounded
  `cause` (`BANK_DEPOSIT`, `MONEY_COMMITMENT`) and `external`; the actor is the Bank employee whose
  decision posted the deposit, or the commitment's recorder.
  A member's create of an aUEC order through a connected application records
  `JOB_ORDER_CREATED_VIA_CLIENT` instead of `JOB_ORDER_CREATED`, one row per create, with
  `requestingOrgUnit`, `responsibleOrgUnit` (each `id(KIND)`) and `target`, and the client in
  `client_id` as on every row (REQ-AUDIT-005); the contact and the comment are never recorded, and
  an idempotent replay and a refused create record nothing
  ([REQ-OXCH-004](orders-exchange.md#req-oxch-004--create-options-and-the-create-of-an-auec-order),
  ADR-0407).
  A member's cancel of an aUEC order through a connected application records
  `JOB_ORDER_CANCELLED_VIA_CLIENT` with `previousStatus` instead of `JOB_ORDER_STATUS_CHANGED`, one
  row per cancel, with the client in `client_id`; a refused cancel records nothing
  ([REQ-OXCH-006](orders-exchange.md#req-oxch-006--cancel-an-auec-order)).
  A member's target change of an aUEC order through a connected application records
  `JOB_ORDER_TARGET_CHANGED_VIA_CLIENT` with `previousTarget` and `target` instead of
  `JOB_ORDER_MONEY_TARGET_CHANGED`, one row per change, with the client in `client_id`; a refused
  change records nothing
  ([REQ-OXCH-007](orders-exchange.md#req-oxch-007--change-an-auec-orders-target)).
  A member's comment change of an aUEC order through a connected application records
  `JOB_ORDER_COMMENT_CHANGED_VIA_CLIENT` without details instead of `JOB_ORDER_UPDATED`, one row per
  change, with the client in `client_id`; the text is never recorded, and a refused or unchanged
  comment records nothing
  ([REQ-OXCH-008](orders-exchange.md#req-oxch-008--change-the-comment-of-an-auec-order)).
- **Raffinerie** — order create / update / cancel / store; refining-method reference CRUD; the
  scheduled UEX sync (one summary event per run and catalogue — `REFINERY_METHODS_SYNCED` /
  `REFINERY_YIELDS_SYNCED`, actor `system`); owner-reassignment on user deletion
  (`REFINERY_ORDERS_REASSIGNED`); a refinery good moved onto the material its own was merged into
  (`REFINERY_CATALOGUE_REASSIGNED`, REQ-DATA-046); a patch change's cancellation of the running
  orders started before its live time, one summary event per trigger (`REFINERY_ORDERS_CANCELED_BY_PATCH`, subject
  the patch change with its label, details `canceled` and `patchChange`,
  [REQ-PATCH-006](patch-change.md#req-patch-006--the-refinery-effect-ends-the-running-orders-started-before-the-live-time)). An exchange client's refinery-order writes (REQ-XCH-052)
  record the same events under the client's id: a create `REFINERY_ORDER_CREATED`, an update
  and a goods op `REFINERY_ORDER_UPDATED`, a cancel `REFINERY_ORDER_CANCELED` (the previous
  status, as the web's cancel), and a pickup without store lines (REQ-XCH-053)
  `REFINERY_ORDER_UPDATED` with the status change and `pickup=true`. The removal of an order with
  its goods is `REFINERY_ORDER_DELETED` (order id, last status, location and the number of goods
  rows; no free text), written by the client's hard delete (REQ-XCH-055) and by the undo of a
  client's create (REQ-XCH-056) beside the undo's own `EXCHANGE_CHANGES_UNDONE`. The undo's
  recreation of a deleted order is `REFINERY_ORDER_RESTORED` (order id and the number of goods rows
  restored). Both are in the viewer's Raffinerie event-type filter with their DE/EN labels. A
  pickup with store lines (REQ-XCH-053) records `REFINERY_ORDER_STORED` under the client with the
  number of lines, the status change and `pickup=true`, beside one
  `INVENTORY_RECEIVED_FROM_REFINERY` per line, as the web's store does.
- **Mein Inventar** — create / update / delete (admin-on-behalf carries the target user); and the
  purge of a deleted member's personal stores — "Mein Inventar", personal blueprints,
  notifications and notification-rule selectors — as a single summary event
  (`PERSONAL_DATA_PURGED_ON_USER_DELETION`, REQ-DATA-008) carrying the four row counts.
- **Missionen** — mission create (incl. sub-mission; `operation` is its linked operation id or `none`;
  any goals/steps seeded on the create form each record their own `MISSION_OBJECTIVE_ADDED` /
  `MISSION_STEP_ADDED`, REQ-MISSION-015. Create-time unit plans record `MISSION_UNIT_ADDED`.
  A rejected template revision produces no mission or child audit event, REQ-MISSION-037) /
  edit (core, schedule, flags; changing the core link records `fromOperation` and `toOperation`
  as ids or `none`) / delete;
  participant add / remove / edit / check-in / check-out (the manager's check-in / check-out of
  everyone records one event per stamped row with `bulk=true`, REQ-MISSION-032); unit add / edit / remove; crew add / edit /
  remove; frequency change / remove (typed and custom mission-specific channels alike,
  REQ-MISSION-014); owner change; owning-org-unit reassignment (REQ-ORG-018, from/to
  org-unit `kind:id` refs only); party-lead change; manager add / remove; finance
  entry create / edit / delete; Ablauf step add / edit / remove / reorder / done-toggle; goal (Ziel)
  add / edit / remove / reorder (the goal's non-personal `kind` enum may appear in the details). Free-text
  (mission/external participant names beyond the snapshot label, notes, **step titles and
  time/place hints, goal
  titles, and custom-frequency labels**) is never written to the details payload — only ids, counts,
  the goal kind enum and the non-personal mission name snapshot. Template create / update / delete
  record `MISSION_TEMPLATE_CREATED`, `MISSION_TEMPLATE_UPDATED` and `MISSION_TEMPLATE_DELETED`
  with the template and owning org-unit IDs only (REQ-MISSION-035, REQ-AUDIT-007).
- **Operationen** — create / edit (incl. status change) / delete (missions are unlinked, not
  deleted); per-participant payout toggle, including reversal of a mark without a current payout
  row with the opaque `orphanedMark` status id and no former participant identity.
- **Rollen & Mitglieder** (`org_unit_membership` + `kommando_group`, epic #800) — every org-unit
  membership / role mutation: membership grant + revoke (SK join/leave, Staffel assign/move/remove);
  leadership-rank grant / change / revoke (Bereichsleitung, OL, SK-Lead and the squadron ranks
  Staffelleiter / Kommandoleiter / stellv. / Ensign, including seats vacated by deleting their SK
  or Staffel membership); Grand Admiral designation / vacation
  (`ROLE_CHANGED` carrying a `grandAdmiral` boolean, REQ-ORG-021); Logistician / Mission-Manager
  capability-flag changes; **role permission-set changes** (`ROLE_PERMISSIONS_CHANGED` — the admin
  role editor's permission grid, previously the one mutation in this area that left no trace);
  role description edits (`ROLE_DESCRIPTION_CHANGED`, role code as subject and only the new
  numeric `sectionVersion` in details, never the description text);
  the admin's change of a member's numeric member rank 1–20 (`MEMBER_RANK_CHANGED`, recorded only
  when the rank differs from the stored one; subject and target are the member, details
  `from=<old|null> to=<new>`, REQ-ROLE-007); the assignment and withdrawal of one of the four
  application roles in the Basetool (`USER_ROLE_ASSIGNED` / `USER_ROLE_WITHDRAWN`, subject and target
  the member, details the `role` code and, for the login-time bootstrap grant, `source=bootstrap`;
  the KRT Member an approval grants is recorded as the approving admin's assignment, REQ-SEC-088); and
  Kommandogruppe create / rename+reorder / delete; and every **org-structure** write on the
  `org_unit` rows themselves — Staffel, SK, Bereich and Organisationsleitung create
  (`ORG_UNIT_CREATED`, details `kind`, `parent` as `kind:id` or `none`, and a Bereich's
  `department`), name / shorthand / description edit (`ORG_UNIT_UPDATED`, details name the changed
  fields, never their values), soft-delete and reactivation (`ORG_UNIT_DEACTIVATED` /
  `ORG_UNIT_REACTIVATED`), the Job-Order processor flag (`ORG_UNIT_PROFIT_ELIGIBILITY_CHANGED`,
  `from` / `to` booleans) and the hierarchy's parent edge (`ORG_UNIT_PARENT_CHANGED`, REQ-ORG-014,
  `from` / `to` as `kind:id` or `none`). The subject is the org unit with its shorthand-or-name
  snapshot and there is no target user; a write that leaves the recorded state unchanged records
  nothing. For membership/rank events the
  subject is the org unit (its shorthand/name snapshot) and the affected user is the target
  reference; for Kommandogruppe events the subject is the group (its name snapshot). For a
  permission change the subject is the **role's stable `code`** carried as the subject *label* with a
  `null` `subjectId`: `Role.id` is a `Long` while `AuditEvent.subjectId` is a `UUID`, so the code is
  the only usable subject key. Its details payload renders
  `added=… removed=… unknownAdded=N unknownRemoved=N`: the two named sides are filtered through the
  closed `Permissions` vocabulary and rendered `-` when empty. The write endpoint refuses
  unknown permissions (REQ-SEC-088), so a successful edit always records `unknownAdded=0`.
  `unknownRemoved` counts removed stored values outside the vocabulary without naming them.
  `RoleServiceTest` verifies that every declared permission can be audited by name.
  The details payload carries only the rank/kind enum names, the two flag booleans and the squadron
  label —
  never a user handle or free text (the group name is a non-personal structure label, like an order
  title). Account deletion by an admin records `USER_DELETED` here (REQ-DATA-008): the
  deletion mutates several audited areas at once, so this marker is written unconditionally and
  anchors the per-area purge events above; its payload holds row counts and ids only. The admin
  account merge records `USER_MERGED` here the same way (REQ-SEC-046) — one marker for an operation
  that moves rows across two dozen tables, naming **both** account ids and the per-table counts, and
  never the callsign: a shared username is what makes a merge necessary, so writing it into the
  payload would put a member's handle in the trail.
- **Materialbörse** (`MaterialExchangeOffer` / `MaterialExchangeInterest`, `AuditDomain.MARKET`,
  REQ-MARKET-008) — every trade-board mutation: offer release (`MARKET_OFFER_RELEASED`), offer
  edit — offered amount + remark (`MARKET_REMARK_UPDATED`), offer deactivate
  (`MARKET_OFFER_DEACTIVATED`), interest register (`MARKET_INTEREST_REGISTERED`) and interest withdraw
  (`MARKET_INTEREST_WITHDRAWN`); and every stock change on any channel that lowers an offer
  (`MARKET_OFFER_REDUCED`, details `kind`, `from`, `to`, `reason`) or deletes the row it stands
  on, which cascade-removes it (`MARKET_OFFER_REMOVED`, details `kind`, `reason`), REQ-MARKET-013.
  `reason` names the path — `checkout` (discard or sale), `bulk-checkout`, `transfer`, `rebook`
  (single or bulk rebooking), `wipe` (the global wipe), `handover` (material handover or item
  delivery), `production`, `stock` (a connected application, REQ-XCH-016) or `user-deletion`
  (the purge of REQ-DATA-008). Both offer **kinds** reuse these events (REQ-MARKET-012). The
  subject is the offer, labelled by the **material name** for a material offer or the **item name** for
  an item offer (both non-personal game-asset values); the anbieter is the target reference. The
  details payload carries only bounded facts — the offer `kind`, plus for a material offer the item id
  / quality / **offered amount** (and the item's current stock on release) / re-release flag and for an
  item offer the blueprint `product` key or the catalogue row `gameItem` (ADR-0372) / `qty`, and
  always the remark **length** — **never** the remark body, the anbieter/interessent handle, or the
  item's location. **Requests (Gesuche)** on the
  same board (REQ-MARKET-015…020) add five sibling event types under the same domain: request post
  (`MARKET_REQUEST_CREATED`), request edit (`MARKET_REQUEST_UPDATED`), request deactivate
  (`MARKET_REQUEST_DEACTIVATED`), fulfilment signal (`MARKET_REQUEST_INTEREST_SIGNALLED`) and its
  withdrawal (`MARKET_REQUEST_INTEREST_WITHDRAWN`), listed in the same Materialbörse viewer tab. Their
  details carry only bounded facts — the request `kind`, the material id, blueprint `product` key or
  catalogue row `gameItem`, the `minQuality`, the desired `amt` / `qty`, and the description
  **length** — never the description body, the requester/supplier handle, or any location. A
  catalogue reconciliation that moves an item offer or request to the surviving catalogue row writes
  `MARKET_CATALOGUE_REASSIGNED` (see "Catalogue duplicate reconciliation" below).
- **Hangar** (`Ship`, `AuditDomain.HANGAR`, every channel — web, app and the exchange) — ship
  create (`HANGAR_SHIP_CREATED`), edit (`HANGAR_SHIP_UPDATED`, only when a field changed; the
  details name the changed fields, never their values — an origin change names `origin`,
  REQ-HANGAR-017; a ship whose type became a concept ship writes it too, with `changed=` the
  origin set to `PLEDGE` and the cleared fitted mark and `cause=CONCEPT_MARK`, the actor of the
  catalogue trigger and the owner as target, REQ-P4K-081), origin change of a selection (`HANGAR_SHIPS_BULK_ORIGIN_CHANGED`,
  REQ-HANGAR-018, one summary only when a ship changed; the `changed` / `skipped` counts, never the
  origin), org-unit change
  (`HANGAR_SHIP_ORG_UNIT_CHANGED`, REQ-HANGAR-009, only when the unit changed; `from` / `to` as
  `kind:id` or `none`, never a name), org-unit change of a selection
  (`HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED`, REQ-HANGAR-010, one summary only when a ship moved; the
  `changed` / `skipped` counts, the distinct `from` units and `to`, never a name) — both also when an
  admin changes a member's ships (REQ-HANGAR-012: the admin is the actor, the member the target
  user) —; an edit or a unit change of a loaner writes these ship events with the detail
  `loaner=true`, its subject the loaner's row labelled by its type, and a selection holding loaners
  adds `loaners=n` to the bulk summary (REQ-HANGAR-042); delete (`HANGAR_SHIP_DELETED`, with the
  number of mission units detached), empty own hangar (`HANGAR_EMPTIED`), import of a hangar or
  Fleetview export (`HANGAR_IMPORTED`, only when it created or updated ships; created / updated /
  already present / unmatched / ambiguous counts and the loaner counts `possibleLoaners`,
  `possibleLoanersOwned`, `formerLoaners` and `loanersAdded`, never pledge values or names —
  REQ-HANGAR-015, REQ-HANGAR-019), the officer's fitted reset (`HANGAR_FITTED_RESET`, only when it cleared a
  flag; count and whether all units were in scope), a member's home location for every ship
  (`HANGAR_HOME_LOCATION_SET`, subject the location) and a reconcile that changed a member's
  loaners (`HANGAR_LOANERS_RECONCILED`, REQ-HANGAR-036: target the member, no subject, details
  `trigger` — `SHIP_WRITE`, `IMPORT`, `EXCHANGE`, `EXCHANGE_UNDO`,
  `EXCHANGE_BULK_UNDO`, `CONCEPT_MARK`, `OVERRIDE`, `REVISION`,
  `MAPPING`, `PAIR_OVERRIDE`, `SHIP_TYPE_MERGE`, `ACCOUNT_MERGE`, `PATCH_CHANGE` (a patch change's
  wipe of in-game ships) or `REPAIR` (the daily repair run) — and `added` / `removed` as ship-type
  ids and `detachedUnits`; the actor is whoever
  started the trigger, `system` for an automatically applied revision and for the repair run; a
  merge records the duplicate loaner it drops the same way, against the account whose row it was,
  REQ-HANGAR-041), a loaner type hidden or shown (`HANGAR_LOANER_VISIBILITY_CHANGED`,
  REQ-HANGAR-044: subject the loaner type, labelled by its name, target the member, details
  `hidden=true|false`, a hide also `detachedUnits`) and a selection of loaners hidden or shown
  (`HANGAR_LOANERS_BULK_VISIBILITY_CHANGED`: target the member, no subject, details `hidden`,
  `changed`, `skipped`, a hide also `detachedUnits`). The admin paths on another member's hangar
  write the same events, and so does a connected application's loaner change set (REQ-XCH-060):
  an `update` as `HANGAR_SHIP_UPDATED` / `HANGAR_SHIP_ORG_UNIT_CHANGED` with `loaner=true`, a
  `hide` or `show` as `HANGAR_LOANER_VISIBILITY_CHANGED`, each naming the client. The subject is the ship, labelled by its **ship-type name** — never the
  ship's own name, which is free text — and the owner is the target. Detaching a ship that leaves
  a mission unit, deleted, of a type that became a concept ship or retyped to a concept type
(REQ-HANGAR-006), additionally
  writes `MISSION_UNIT_UPDATED` in the **Missionen** area, one per unit, which closed a gap in that
  area's coverage; the account deletion writes the same row for every unit it releases from the
  departing member's ships (REQ-DATA-008).
- **Blueprints** (`PersonalBlueprint`, `DefaultBlueprint`, `AuditDomain.BLUEPRINT`, every channel) —
  add (`BLUEPRINT_ADDED`), batch add (`BLUEPRINT_BATCH_ADDED`, only when it added one), edit of the
  acquisition date or note (`BLUEPRINT_UPDATED`, only when a field changed; the details name the
  fields, never the note), remove (`BLUEPRINT_REMOVED`), „delete all mine" (`BLUEPRINT_ALL_REMOVED`,
  REQ-INV-023), import apply (`BLUEPRINT_IMPORTED`, REQ-INV-049, only when it added a blueprint,
  saved a personal alias or moved an acquisition date; counts only), catalogue review of proposed
  import names (`BLUEPRINT_ALIAS_APPROVED`, `BLUEPRINT_ALIAS_REJECTED`, `BLUEPRINT_ALIAS_RETARGETED`,
  REQ-INV-014; the proposal identifier, catalogue target and affected count, with no imported name), the global-sharing opt-in
  (`BLUEPRINT_SHARING_CHANGED`, REQ-INV-018, only when the value changed), the admin's purge of
  every member's set (`BLUEPRINT_PURGED_ALL_USERS`, REQ-INV-024), a default-set change
  (`BLUEPRINT_DEFAULT_ADDED` / `_REMOVED`, REQ-INV-017) and default-grant provisioning
  (`BLUEPRINT_DEFAULTS_GRANTED`, one summary event per run — per member at the roster sync,
  across all members at startup, on the nightly task and after a default was added — never one
  per granted row), and the move of the product keys onto the produced items' GUIDs after a P4K
  APPLY (`BLUEPRINT_PRODUCT_KEYS_UPGRADED`, one summary event per run with counts, and
  `BLUEPRINT_PRODUCT_MERGED`, one per member whose fallback row merged into the GUID row, the
  details naming the old and the new key; REQ-INV-070). Events written before such a move keep
  the key they recorded. The admin paths on another member's set write the same events. The subject is
  the owned or default blueprint, labelled by its **catalogue product name**; the owner is the
  target; the details hold the product key and counts, never the note.
- **Verbundene Anwendungen** (`ExchangeClient`, `ExchangeSettings`, `AuditDomain.CONNECTED_APPS`,
  `ADMIN` only, REQ-XCH-003) — registering a client (`EXCHANGE_CLIENT_CREATED`, the granted
  scopes), editing it (`EXCHANGE_CLIENT_UPDATED`, only when a field changed; the details name the
  changed fields and the added and removed scopes), suspending and activating it
  (`EXCHANGE_CLIENT_SUSPENDED` / `_ACTIVATED`, only on a change) and the global exchange switch
  (`EXCHANGE_SWITCH_CHANGED`, the new state), the bank switch of the exchange
  (`BANK_EXCHANGE_SWITCH_CHANGED`, the new state, REQ-BXCH-006),
  the two job-order switches of the exchange (`JOB_ORDER_EXCHANGE_SWITCH_CHANGED`, the switch
  `family` or `writes` and the new state, REQ-OXCH-009), and a member disconnecting a whole client
  (`EXCHANGE_CLIENT_DISCONNECTED`) or one installation (`EXCHANGE_INSTALLATION_DISCONNECTED`,
  REQ-XCH-008; the installation's label never enters the row), and the system ending a departed
  member's exchange access (`EXCHANGE_MEMBER_DEPARTED`: the reason, the number of clients, and
  whether every step succeeded), and a member undoing a client's writes (`EXCHANGE_CHANGES_UNDONE`:
  the restored and skipped counts, REQ-XCH-022; the entries themselves are audited in their own
  areas), an admin undoing one client's writes for every member (`EXCHANGE_BULK_UNDO_STARTED`: the
  run, the span, the resource and installation it is limited to and the member count;
  `EXCHANGE_BULK_UNDO_FINISHED`: the status, whether a restart interrupted it and the totals; one
  `EXCHANGE_CHANGES_UNDONE` per member with the run id and the admin as actor, and the preceding
  suspension as `EXCHANGE_CLIENT_SUSPENDED`, REQ-XCH-034) or confirming a change set the mass-change
  guard held back
  (`EXCHANGE_MASS_CHANGE_CONFIRMED`: the resource and the applied count, REQ-XCH-021), and the
  nightly sweep deleting disconnected installations and client revocations past their 90 days
  (`EXCHANGE_CONNECTIONS_PURGED`: the installation and revocation counts and the cutoff, one event per
  run that deleted anything, with no subject, target, label or user id, REQ-XCH-035), and a
  member turning the withholding of their name from connected applications on or off
  (`EXCHANGE_NAME_WITHHOLDING_CHANGED`: the new state, the member as target, only on a change,
  REQ-XCH-044). The subject is the registry client
  or the installation, labelled by the **client id**; a member's disconnect names the member as
  target, a registry change names none. A change that failed because the mirror could not be
  written rolls back and records nothing.
- **Datenschutz / Betroffenenrechte** (`AuditDomain.ROLE`, REQ-SEC-058 / -060 / -061 / -062) — the
  data-subject-rights surfaces, added 2026-09-16. Eight event types, and two of them audit a
  **read** (the deliberate exception above). This sentence said "Six" while listing seven
  until 2026-09-17, which is the kind of count a reader checks a coverage list against:
  - `PERSONAL_DATA_EXPORTED` — one row per served Art. 15 / Art. 20 export. The payload names the
    `format` (`json` / `pdf`), the `rows` count and `bySelf`, which is the distinction the trail
    exists to make answerable: a member reading their own record is unremarkable, an admin reading
    somebody else's is not. Nothing about the export's *contents* goes in.
  - `PERSON_SEARCH_PERFORMED` — one row per admin Personensuche. The payload carries the term's
    **length**, the hit count and the truncation flag, and **never the term**: the term is somebody's
    name, and a trail of every name an admin searched for would be a second store of exactly the
    data the search exists to help remove.
  - `ACCOUNT_DELETION_REQUESTED` / `ACCOUNT_DELETION_REQUEST_WITHDRAWN` /
    `ACCOUNT_DELETION_REQUEST_DECLINED` / `ACCOUNT_DELETION_REQUEST_EXECUTED` — the four
    states of an Art. 17 request. All four carry a `null` subject **label**; the member is identified
    by `actor_user_id` and `target_user_id` only. That is not a style choice: a name in the label
    survived the erasure for the full 24-month retention, because the erasure rewrites
    `actor_handle` and the label sat on the same row untouched.
  - `ACCOUNT_DELETION_KEYCLOAK_DELETE_FAILED` — the local half of an erasure committed and
    the Keycloak account could not be deleted. Written in its own transaction **after** the
    business transaction, because there is nothing left to attach it to: the `app_user` row and
    the request have already gone. That is also why the deleted id sits in `subject_id` with a
    `null` `target_user_id` — the target column is a foreign key to a row that no longer
    exists. The payload carries the request id and the exception's **class name**, never its
    message, which can echo Keycloak's own description of the account.
  - `HANDLE_SNAPSHOTS_ANONYMISED` — the receipt for a granted erasure, written to **both** trails
    *after* the updates so the marker is not scrubbed by them. The payload carries the per-table row
    counts and the number of spellings matched, and never the name that was removed — writing it
    back would undo the erasure in the very row that records it.
  - `NAME_RETENTION_APPLIED` — the daily name retention (REQ-DATA-047) removed names and free
    texts past three years. Written only when a row changed, so an idle day leaves no row; the
    payload carries the cutoff and the per-area row counts, never a removed text.
  - `ERASURE_REGISTER_APPLIED` — the erasure register's daily job (REQ-DATA-048) deleted an
    account row or a Keycloak user of a deleted account again, or let register entries expire.
    Written only when something changed; the payload carries the counts and the cutoff, never an
    id.

  The bank trail gains the same `HANDLE_SNAPSHOTS_ANONYMISED` marker, `NAME_RETENTION_APPLIED` when the
  name retention cleared booking requests or the names of deleted accounts in the booking history
and the holder register (counts and cutoff only), and
  `CARTEL_APPROVAL_TIERS_CLEARED` for the unrelated approval-tier reset.
- **Bedarf & Spenden** (`SupplyNeed`, `SupplyDonation`, `SupplyUnitSetting`, `AuditDomain.SUPPLY`,
  REQ-SUP-017) — `NEED_RAISED`, `NEED_UPDATED`, `NEED_PAUSED`, `NEED_RESUMED`, `NEED_WITHDRAWN`,
  `NEED_FULFILLED` (written in the statement that covers the need), `DONATION_PLEDGED`,
  `DONATION_RECEIVED`, `DONATION_DECLINED`, `DONATION_WITHDRAWN`, `DONATION_RECORDED`,
  `SUPPLY_UNIT_SETTING_CHANGED` (the flags before and after) and `SUPPLY_SETTINGS_CHANGED` (the
  switch and the number of governing Bereiche). The details carry ids, enums, amounts and tier codes, never a
  name; the donor of a donation is its target user. The stock movement of a receipt additionally
  audits in the Lager area through `StockCommands`.
- **Ankauf** (`PurchasingDeal`, `PurchasingPartner`, `PurchasingDelegate`, `PurchasingSetting`,
  `AuditDomain.PURCHASING`, REQ-PUR-025) — `DEAL_CREATED`, `DEAL_UPDATED`, `DEAL_CANCELLED`,
  `DEAL_TRANCHE_REQUESTED`, `DEAL_TRANCHE_FUNDED`, `DEAL_TRANCHE_REFUSED`, `DEAL_DELIVERY_RECORDED`,
  `DEAL_DELIVERY_ACCEPTED`, `DEAL_DELIVERY_REJECTED`, `DEAL_DELIVERY_CLOSED`,
  `DEAL_SETTLEMENT_RECORDED`, `DEAL_SETTLED`, `DEAL_FAILED`, `PARTNER_CREATED`, `PARTNER_UPDATED`,
  `PARTNER_BLOCKED`, `PARTNER_UNBLOCKED`, `PARTNER_ERASED`, `DELEGATE_APPOINTED`, `DELEGATE_REVOKED`,
  `DELEGATE_LIMIT_CHANGED`, `PURCHASING_PAUSED`, `PURCHASING_RESUMED`, `PURCHASING_SETTINGS_CHANGED` and
  `RISK_CLASSES_CHANGED`. The details carry ids, enums, amounts and quality, never a partner name, handle or
  note. The money of a tranche audits in the bank's own trail; the stock movement of an accepted delivery
  audits in the Lager area through `StockCommands` (reason `PURCHASE`).

The audit table is **business data, not logging** — the [`observability.md`](observability.md) rule
(never write names, emails or tokens to the **log stream**) is unaffected and still applies. User
**free text** (inventory/assignee notes, handover recipient handles) is **never** written into the
details payload — only ids, counts and lengths (the actor handle and the subject label are
snapshotted, exactly as the bank trail snapshots holder handles).

> [!warning] Corrected 2026-09-16 — `details` is typed `CharSequence`, so the rule is not enforced
> Nothing routes a caller of `AuditService.record` / `BankAuditService.record` through the
> `AuditDetails` builder: the last parameter is a bare `CharSequence`, and two bank call sites
> concatenate a handle straight into it (`BankHolderService` records `HOLDER_REGISTERED` with the
> holder's handle **as** the payload; `BankLedgerService` writes `"+<amount> aUEC @<handle>"` on
> every booking). The person-search registry had exempted both `details` columns from the person search
> **on the strength of this rule**, which made the exemption false. Both columns are searched now
> (REQ-SEC-060) and a granted erasure rewrites them in place (REQ-SEC-062). The rule stands as a
> rule; it is simply not a guarantee, and the two registries no longer assume it is.
>
> [!warning] Corrected 2026-09-16 — `subject_label` is **not** reliably non-personal
> This paragraph used to give "a material name or order title" as examples of *non-personal*
> subject labels. The order title is not non-personal: the job-order trails snapshot
> `#<displayId> '<handle>'`, and that handle is the order's **contact person**
> (`orders.create.handle` — "Handle des Ansprechpartners"), often an outsider with no account.
> `ACCOUNT_DELETION_REQUEST_EXECUTED` likewise snapshots the member's own effective name. The
> snapshot itself is correct and stays — the trail has to survive the aggregate — but the column is
> a person-name surface in the person-mention sources (REQ-SEC-060) and the Art. 15 export deliberately
> does **not** select it (REQ-SEC-058). The wrong wording here is what left the export unguarded,
> so it is corrected rather than quietly dropped.
>
> [!note] A detail *value* may be renamed; the rows already written are not rewritten — 2026-09-07
> `MISSION_PARTICIPANT_ADDED` writes `type=user|external` and `MISSION_PARTY_LEAD_CHANGED`
> `kind=user|external|cleared`. Both said `guest` until ADR-0159 renamed the tier (decision D4), and
> the audit trail was the last place still writing the old word. **Rows written before that release
> keep `guest`**, deliberately: the viewer renders `details` verbatim, no query filters the column
> and no i18n key is derived from it, so both spellings are simply readable — while back-dating an
> audit payload to a vocabulary that did not exist when the row was written would make the trail
> claim something that never happened. An admin searching the log for one tier must know to read
> both words, which is why it is written down here rather than left to be discovered.

**Details payload format & the `AuditDetails` builder (S8, #914).** The common `details` shape is a
space-separated list of `key=value` pairs (e.g. `section=full status=PLANNED`). Those payloads are
composed through the shared [`audit.api.AuditDetails`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/audit/api/AuditDetails.java)
builder — `AuditDetails.of("section", "full").with("status", status)` — instead of being
hand-concatenated at each call site. The builder fixes the one-space separator and the `key=value`
grammar in one place and validates that keys carry no `=` or whitespace, so a copy-paste can no
longer silently fuse two pairs or drift the format. It stringifies every value through
`String.valueOf` — byte-identical to the Java `+` it replaced (an enum renders as its name, a
`UUID`/number/boolean/`null` as its `toString()`), so the emitted trail is unchanged. The builder is
the **type-level seam**: `AuditService.record(...)` / `BankAuditService.record(...)` take the
`details` argument as `CharSequence` (which `AuditDetails` implements), so a call site hands the
composed builder directly — no trailing `.toString()` — and `record` renders it before persistence.
It deliberately does **not** throw on value *content*: `record(...)` runs inside the business
transaction and must never roll it back (it truncates rather than throws), so the "no free text / no
PII in a value" rule above remains a review-time discipline — the uniform `key=value` structure
simply makes a stray free-text value obvious. A minority of details strings are not `key=value` at
all (a bare token such as an account number, or a free-form `'old' -> 'new'` label on the bank
trail); those keep their bespoke composition and, being plain strings (also a `CharSequence`), pass
through `record` unchanged without the builder.

The log is readable **only by admins**: the `/api/v1/audit/**` URL matcher requires
`hasRole('ADMIN')`, the controller carries a matching method-level `@PreAuthorize`, and the
`/admin/audit-log` page is admin-gated. Audit rows are never exposed through any non-admin endpoint.

Reference columns are plain UUIDs (no FKs) so audit rows **outlive** every referenced aggregate
(job orders are hard-deleted, inventory rows are depleted) without delete-ordering constraints.
`audit_event.target_user_id` and `bank_audit_event.target_user_id` are the two deliberate exemptions
from ADR-0142 point 3's "every user-id column carries a foreign key" rule, and V235 states that in a
`COMMENT ON COLUMN` rather than leaving it as an absence: a foreign key would either delete the
evidence with the member or block the deletion outright. Both tables snapshot a `NOT NULL` handle
beside the id, so a dangling target still renders. `actor_user_id` is *not* exempt — it carries a
foreign key on both tables.

**Acceptance**

- [ ] For a representative mutation in each area a test asserts exactly one matching audit event
  (domain, type, actor, subject).
- [ ] Audit write failures fail the business transaction (same TX — no silent gaps); the optimistic-
  locking landmine paths (book-out, handover, store, delete, completion, claim) record without a 409.
- [ ] Every audited endpoint is exercised by at least one test that wires the **real** `AuditService`
  and asserts both the success status and the written row. A test that replaces the bean with
  `@MockitoBean` also removes its transactional proxy, so it cannot see a `MANDATORY` violation —
  which is exactly how five endpoints shipped into review returning 500
  (`DataSubjectRightsAuditIntegrationTest`).
- [ ] No controller calls `record(...)` on either audit service (`ArchitectureTest`). The rule covers
  `BankAuditService` too, which carries the same `MANDATORY` propagation — no controller calls it
  today, which is the moment to fence it rather than after a second occurrence.
- [ ] Non-admin access to `/api/v1/audit/**` and `/admin/audit-log`: 403; the sidebar link is hidden.

A new event type is only half-wired until the viewer can filter for it: the per-area event-type list
in `AdminAuditLogPageController.EVENT_TYPES_BY_DOMAIN` and the `admin.audit.event.<TYPE>` label
(`admin.bank.audit.event.<TYPE>` for the bank trail's `BankAuditEventType`) in all three message
bundles are the two mirror points, and `AdminAuditLogPageControllerTest` pins them
by reading the `AuditEventDto.eventType` enum out of the committed `openapi.json` and asserting that
**every** produced type is offered by one of the tabs *and* carries a label, and that every type a
non-bank tab offers is still produced, so a removed type leaves the filter in the same change. In the
other direction it asserts that every type the bank tab offers is a `BankAuditEventDto.eventType`,
and that every offered type of every tab has its label under that tab's prefix in the German and the
English bundle, so no dropdown entry renders as an unresolved key.

**Enforced by:** `AuditServiceTest`, `AuditQueryIntegrationTest`, `AuditAdminControllerSecurityTest`,
`RoleServiceTest`, `AdminAuditLogPageControllerTest`,
per-domain emission assertions in the service tests (for the external assignee
`JobOrderServiceAssigneeAndListTest` `externalAssignee_*` and `JobOrderAssigneeGrantIntegrationTest`),
`AuditEventTypeTest`, `AuditAdminControllerEventTypeBindingTest`
· **Code:** `audit/api/AuditRecorder`,
`audit/api/AuditService`, `audit/api/AuditEvent`, `audit/api/AuditDomain`, `audit/api/AuditEventType`
with the area enums `audit/api/*AuditEventType`, `audit/api/AuditEventTypeConverter`,
`audit/web/AuditEventTypeFormatter`,
`audit/web/AuditEventTypeOpenApi`, `audit/web/AuditAdminController`,
`db/migration/V179` · **Decision:** [ADR-0037](../adr/0037-shared-multi-domain-activity-audit-log.md),
[ADR-0430](../adr/0430-the-audit-event-types-are-one-enum-per-audited-area-behind-a-sealed-interface.md)

#### Amendment (ADR-0430) — one enum per area

The event types are one closed vocabulary, `AuditEventType`, declared area by area: each
`AuditDomain` has its own enum (`InventoryAuditEventType` … `PatchChangeAuditEventType`), and the
enum fixes the domain of every type it declares. A new type goes into its area's enum. A row stores
the type's constant name, which is unique across all areas; the viewer's `eventType` filter, the
JSON export, `AuditEventDto.eventType` and the string enum of `openapi.json` carry the same names.
An empty `eventType` filters on nothing, and a name no area declares is a 400.

#### Amendment (ADR-0298, ADR-0300, ADR-0302)

The coverage list gains:

- **Lager** — minimum stock levels (REQ-INV-068): `MIN_STOCK_LEVEL_REMOVED_BY_CASCADE` (one per
  level the deletion of its material removed), and the write events above for game-item levels. The subject
  is the level, labelled by the material or item name; the details carry ids, the unit as
  `kind:id`, tier codes and amounts.
- **Bank trail** (`bank_audit_event`) — the one-time removal of the `GLOBAL_ROLE` view-grant and
  approval-limit buckets on special accounts (`OFFICER`, then `LOGISTICIAN` and `MISSION_MANAGER`;
  REQ-BANK-037, ADR-0300) wrote one
  `BALANCE_VISIBILITY_REVOKED` per grant and one `APPROVAL_LIMIT_CLEARED` per limit, with the
  system as actor. Those rows come from the SQL migration and are not counted by
  `basetool_bank_audit_events_total`.

The new Lager types join the viewer's per-area event-type list and the DE/EN labels, and are
counted by `basetool_audit_events_total{domain}` (REQ-OBS-011).

**Deliberately not audited:** navigation preferences (favourites, hidden entries, order, tab-bar
slots, display mode) and the home dashboard (widgets, options, start page), including their resets,
and a member's stored choice of the active org unit (REQ-ORG-031, ADR-0374). They are an account's
own presentation choices, owner-only and read by nobody else (ADR-0298); a trail of them would
record personal habits, such as who looked at which unit when, without serving any oversight. The
active org unit only narrows what its member sees and may do, and every act in it is audited in its
own area. They are counted, not audited (`basetool_navigation_preference_writes_total`,
`basetool_active_org_unit_choice_writes_total`, REQ-OBS-011).
Reading the starmap, its stock and filters, and measuring on it are not audited either
(REQ-MAP-007, REQ-MAP-035): they change no data and show a caller nothing their other pages would not.

**Enforced by:** `StockLevelIntegrationTest`, `OfficerCutMigrationTest`,
`SonderkontoBucketRetirementMigrationTest`, `AdminAuditLogPageControllerTest`

#### The catalogue admin area (ADR-0346)

The coverage list holds the **Katalog** area
([ADR-0346](../adr/0346-catalogue-admin-activity-is-audited-in-its-own-domain.md)):

- **Katalog** (`AuditDomain.CATALOGUE`, `ADMIN` only) — every state-mutating activity of the
  catalogue admin area, one event type per entity kind and verb in the style of the other areas:
  - the P4K import ([`p4k-catalogue.md`](p4k-catalogue.md)): `CATALOGUE_P4K_PREVIEW_ENQUEUED` when
    an admin uploads a catalogue (subject the PREVIEW job, label the Build version, details
    `branch` and `change`), and `CATALOGUE_P4K_APPLIED` in the APPLY's own transaction (subject the
    run, label the Build version, details `branch`, `change`, `createItemsAndShips`, the counts per
    kind, `ingredientsResolved`, `conceptMarksPending`, the concept marks it left for its
    settlement, and `unmatchedRowsDropped`, the earlier runs' `UNMATCHED` report rows its own
    list replaced, REQ-P4K-014; `massGuardIgnored` names why a ticked mass-guard box did not
    count, or not everywhere, REQ-P4K-012). The background job acts under the enqueuing admin's
    authentication, so the APPLY names that admin as actor. `CATALOGUE_P4K_LOANERS_SETTLED` records the
    settlement of those marks
    and of the members' loaners in its own transaction after the APPLY's commit (REQ-HANGAR-036,
    ADR-0421 amendment 1): subject the run, label its Build version, details `settledBy` (`APPLY`
    under the APPLY's admin, `REPAIR` as `system` when the daily loaner repair run makes up for a
    failed settlement, then naming the newest run it settles), `marks` (the concept marks it moved)
    and the loaner totals `members`, `loanersAdded` and `loanersRemoved`;
  - `CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN`, one event per kind whose sweep ran on the admin's "apply
    marking anyway" override, with the kind, the rows the admin confirmed and their share in percent
    and, when some of them took a new object over instead of being stamped (REQ-P4K-116), their number
    as `moved` (for the
    pledge dataset `SHIP_PLEDGE`, the marks it removes and their share of the marks in force,
    REQ-P4K-087), and one per earlier hold the applied preview named and that override ended
    although the run did not judge every row, with the kind, the `dataset` of a table and
    `endedHoldOf`, the rows it measured against (REQ-P4K-012);
    `CATALOGUE_P4K_BUILD_REAPPLIED`, one event per APPLY that ran on the admin's override although
    the newest applied run carries the same Build, with subject the new run, label its Build version
    and details `branch` and `change` (REQ-P4K-107); and the resolution of a review
    case, `CATALOGUE_P4K_REVIEW_KEPT`, `CATALOGUE_P4K_REVIEW_HIDDEN` or, for a
    material without a resource group, `CATALOGUE_P4K_REVIEW_GROUP_ASSIGNED` (with `groupId`,
    REQ-P4K-025), or, for a resource that joins no single commodity,
    `CATALOGUE_P4K_REVIEW_MATERIAL_ASSIGNED` (REQ-P4K-024), or, for a correction's case, the
    keep above or `CATALOGUE_P4K_REVIEW_LIFTED` (with `correctionId`, REQ-P4K-095); the hide of a
    storage case
    (`STORAGE_REGISTRATION_GONE` or `STORAGE_PLACE_OBJECT_GONE`) carries `placesHidden`, and each place it hides records its own
    `CATALOGUE_LOCATION_UPDATED` naming `hidden` (REQ-P4K-088), and
    `CATALOGUE_P4K_REVIEW_APPLIED` and
    `CATALOGUE_P4K_REVIEW_REPAIR_QUEUED` and `CATALOGUE_P4K_REVIEW_REPAIR_CANCELLED` (REQ-P4K-049), one event per decision; the APPLY event carries `adminCategoriesRetired`. The types exist; the sweep and review flows of REQ-P4K-012 and REQ-P4K-016
    record them;
  - the P4K corrections ([ADR-0454](../adr/0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md),
    REQ-P4K-093): `CATALOGUE_CORRECTION_CREATED`, `CATALOGUE_CORRECTION_CHANGED` and
    `CATALOGUE_CORRECTION_LIFTED` when a curator makes, changes or lifts a correction of one P4K
    value (subject the correction, label its record GUID and field, details `kind`, `fieldPath`,
    `listIndex`, `source`, `reasonDeLength`, `reasonEnLength`, `evidence` and, on a change,
    `changed`, the fields it changed; never a reason's text or the evidence link). An APPLY that
    follows scmdb's set records the same three types for the scmdb corrections it makes, changes
    or lifts, with `source` `SCMDB` (REQ-P4K-098);
  - the scmdb set ([ADR-0456](../adr/0456-scmdb-corrections-are-read-per-build-and-followed-at-apply.md),
    REQ-P4K-097, REQ-P4K-099): `CATALOGUE_SCMDB_READ` for each read of scmdb's set (subject the
    state row, label the applied set's version, details `outcome`, `buildChangeNumber`,
    `setChangeNumber` and the entries per section), `CATALOGUE_SCMDB_DISABLED` and
    `CATALOGUE_SCMDB_ENABLED` when a curator disables or enables an scmdb address (subject the
    disable, label its record GUID and field, details `kind`, `fieldPath` and `reasonLength`; never
    the reason's text);
  - the starmap ([ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md),
    REQ-P4K-035…038): `CATALOGUE_STARMAP_LINK_SET`, `CATALOGUE_STARMAP_LINK_CLEARED` and
    `CATALOGUE_STARMAP_LINK_RELEASED` when an admin links, unlinks or hands back to the import the
    starmap link of a UEX location (subject the UEX row, label its UEX name, details `kind`,
    `starmapObjectId` and `previousStarmapObjectId`, and for a set link the storage place left behind
    as `leftStoragePlaceId` and the row's own as `storagePlaceId`, the ids of the other rows these
    places took as `leftStoragePlaceTakenBy` and `storagePlaceTakenBy`, and the rows a place gave up
    for a live one as `replacedRowIds`, each when there is one);
    `CATALOGUE_STARMAP_VISIBILITY_OVERRIDDEN`
    (subject the starmap object, label its class name, `visibility=VISIBLE|HIDDEN|RULE`); and
    `CATALOGUE_STORAGE_PLACE_CREATED` when an admin creates a storage place on a starmap object
    (subject the location, details `starmapObjectId` and `hidden`), and
    `CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED` when an admin dismisses a storage-place
    proposal for good (subject the starmap object, label its class name, details `guid`,
    REQ-P4K-086); `CATALOGUE_STORAGE_PLACE_GUID_MOVED` when an APPLY moves a storage place to its
    station's new GUID (REQ-P4K-116), and `CATALOGUE_STORAGE_PLACE_RELINKED` when an admin moves one
    to another object by relinking its station (REQ-P4K-117), both with the location as subject and
    `guid` and `previousGuid` as details; and `CATALOGUE_STARMAP_SURFACE_TYPE_CHANGED` when an admin
    sets how a planet or moon is drawn (REQ-P4K-118, subject the starmap object, label its class
    name, details `surfaceType` and `previousSurfaceType`);
  - the shops ([ADR-0347](../adr/0347-p4k-shops-join-uex-terminals-by-place.md), REQ-P4K-043):
    `CATALOGUE_SHOP_LINK_SET`, `CATALOGUE_SHOP_LINK_CLEARED` and `CATALOGUE_SHOP_LINK_RELEASED` when
    an admin links, unlinks or hands back to the import the UEX terminal link of a shop (subject the
    shop, label its entity name, details `terminalId` and `previousTerminalId`);
  - the faction reputations' UEX faction links (REQ-P4K-110): `CATALOGUE_FACTION_LINK_SET`,
    `CATALOGUE_FACTION_LINK_CLEARED` and `CATALOGUE_FACTION_LINK_RELEASED` when an admin links,
    unlinks or hands back to the import the UEX faction link of a faction reputation (subject the
    faction reputation, label its class name, details `uexFactionId` and `previousUexFactionId`);
  - the game items' obtainability
    ([ADR-0373](../adr/0373-an-admin-hides-a-game-item-as-not-obtainable-in-a-column-of-its-own.md),
    REQ-P4K-048): `CATALOGUE_GAME_ITEM_OBTAINABILITY_CHANGED` when an admin hides an item as not
    obtainable in the game or offers it again (subject the item, label its name,
    `obtainable=true|false`); an unchanged state records nothing;
  - `CATALOGUE_SYNC_REPORTS_DELETED`, the manual delete of sync reports, with `source` (`UEX`,
    `SCWIKI`, `P4K`, `RSI` or `ALL`), `olderThanDays` and the `deleted` count (the automatic
    `pruneRuns` stays a log line);
  - `CATALOGUE_SYNC_RUN_FINISHED`, one summary per finished UEX, SC Wiki or RSI loaner article sync
    run (each durable `external_sync_run` attempt of a source and catalogue slice; the RSI read is
    `source=RSI`, `aggregate=LOANER_MATRIX`, REQ-HANGAR-023), actor `system` for a scheduled run and
    the administrator for a "read now", subject the run
    id, recorded in the transaction that stores the run's outcome, with `source`, `aggregate`,
    `status`, the committed counts (`fetched`, `applied`, `skipped`, `failed`) and `sweep`, and for
    the UEX jobs with a schedule of their own `job` (`prices`, `price_ranges`, `distances`,
    `jump_points`, REQ-TRADE-174); the detail stays in `external_sync_report`;
  - `CATALOGUE_LOANER_MATRIX_READ_REQUESTED`, an administrator's "read now" of the RSI loaner
    article (REQ-HANGAR-025), no target user, recorded after the read with `outcome`
    (`NEW_REVISION`, `UNCHANGED`, `RESHAPED` or `FAILED`); when the read kept or confirmed a
    revision, the subject is that revision, labelled by its "Last Updated" stamp (plain text from the
    article, at most 200 characters), and the details add `revision` and `rows`. A "read now" the
    sync coordinator refuses records nothing;
  - `CATALOGUE_LOANER_TEXT_CONFIRMED`, `CATALOGUE_LOANER_TEXT_REMAPPED`,
    `CATALOGUE_LOANER_TEXT_IGNORED` and `CATALOGUE_LOANER_TEXT_UNIGNORED`, an administrator's act on
    a text of the loaner matrix (REQ-HANGAR-027, REQ-HANGAR-028): confirming an open text, changing
    a confirmed one's ship types, setting a text to ignore and mapping an ignored one. One event per
    text, a confirmation by selection included; no target user; the subject is the text, labelled by
    its RSI text (plain text from the article, at most 200 characters, never an administrator's free
    text); the details carry `kind` (`SHIP` or `LOANER`), `from` (the ship type ids it mapped to
    before, absent for none) and `to` (the ids it maps to after, absent for none), each list sorted
    and comma-separated. A write that changes nothing records nothing;
  - `CATALOGUE_LOANER_REVISION_APPLIED`, a kept loaner matrix revision coming into force
    (REQ-HANGAR-031), no target user, subject the revision, labelled by its "Last Updated" stamp;
    details `mode` (`AUTOMATIC`, `PAST_THRESHOLD` or `ROLLBACK`, REQ-HANGAR-039), `rows`, `added`
    and `dropped` (the row counts against the revision in force before) and `previous` (that
    revision's id, absent for the first), then the loaner totals `members`, `loanersAdded` and
    `loanersRemoved` of the reconcile the apply runs (REQ-HANGAR-036); the mapping writes'
    `CATALOGUE_LOANER_TEXT_*` events, the pair overrides' `CATALOGUE_LOANER_PAIR_OVERRIDE_*`
    events, the override's `CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED` and
    `CATALOGUE_P4K_LOANERS_SETTLED` end with the same three totals, every text of one confirmation by
    selection with the totals of its one reconcile. The actor is `system` for an automatic apply,
    also when an administrator's last confirmation or "read now" started it, and the administrator
    for a release past the half-rows threshold and a rollback;
  - `CATALOGUE_LOANER_PAIR_OVERRIDE_SET` and `CATALOGUE_LOANER_PAIR_OVERRIDE_CLEARED`, an
    administrator setting a loaner pair to *Grant* or *Do not grant*, or back to *Automatic*
    (REQ-HANGAR-038), no target user; the subject is the pair's override row, labelled like
    „Kraken → Polaris" from the two ship type names; the details carry `shipType` and `loanerType`
    (the ids), `from` and `to` (the settings) and the loaner totals `members`, `loanersAdded` and
    `loanersRemoved` of its reconcile. A write that repeats the pair's setting records nothing;
  - `CATALOGUE_MANUFACTURER_MERGED`, one event per manufacturer row only UEX created that the UEX
    sync merges into the row of its brand holding the P4K GUID (REQ-DATA-045), actor `system`,
    subject the surviving row, labelled by its name, recorded in the merge's transaction with
    `retiredManufacturer`, `rule` (`NAME` or `WIKI_NAME`), `uexCompanyId`, `items` and
    `shipTypes`, the moved references;
  - every catalogue master-data mutation: materials and material external aliases
    (`CATALOGUE_MATERIAL_*`, `CATALOGUE_MATERIAL_ALIAS_*`: created, updated, deleted; the material
    categories are the P4K resource groups, written only by the P4K APPLY of
    `CATALOGUE_P4K_APPLIED`, REQ-P4K-025, and `CATALOGUE_MATERIAL_CATEGORY_*` labels only earlier
    entries of the retired admin editor); a material's resource group and refined material
    change only through a P4K correction (REQ-P4K-024/025), and
    `CATALOGUE_MATERIAL_P4K_OVERRIDE_SET` / `CATALOGUE_MATERIAL_P4K_OVERRIDE_RELEASED` label only
    earlier entries of the retired manual overrides; a P4K APPLY's hide of a UEX commodity no game
    source knows, and its lift (`CATALOGUE_MATERIAL_SOURCELESS_VISIBILITY_CHANGED`, subject the
    material, `hidden=`, `run=`, REQ-P4K-075); a P4K APPLY's retirement of a leftover material no
    member uses, hidden or deleted once its twin took its identity
    (`CATALOGUE_MATERIAL_LEFTOVER_RETIRED`, subject the retired material,
    `rule=SEEDED_NOT_CREATABLE|MANUAL_TWIN|WIKI_TWIN`, `deleted=`, `twin=` the material that took
    its identity when there is one, `run=`, REQ-P4K-076…078); the UEX commodity sync's merge
    of a material a second UEX listing keeps into the material holding the P4K GUID
    (`CATALOGUE_MATERIAL_MERGED`, actor `system`, subject the surviving material, labelled by its
    name, `retiredMaterial=`, `rule=UEX_WIKI_KEY`, `uexCommodityId=`, `references=`,
    REQ-DATA-046); manufacturer,
    ship-type and terminal visibility
    (`*_VISIBILITY_CHANGED`, `hidden=`); a ship type's concept-ship override
    (`CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED` with `from=` and `to=` the override,
    REQ-P4K-081) and, when it moves the type's concept mark,
    `CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED` with `cause=OVERRIDE`, `from=` and `to=` the type
    status and the counts `shipsSetToPledge=` and `fittedCleared=` of the type's ships the mark
    changed, both with the administrator as actor. A mark the loaner matrix moves records
    `CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED` with `cause=MATRIX` and the same details, one per
    type, under the trigger's actor: the administrator for a mapping edit of the revision in force
    and for a release past the threshold, `system` for an automatic apply (REQ-HANGAR-031,
    REQ-HANGAR-032); a mark a P4K GUID moves, in an import or a review resolution, records it with
    `cause=P4K` under the import's or the resolving administrator's actor (REQ-P4K-081); the admin choice of a manufacturer's primary SC Wiki entry
    among its Wiki duplicates (`CATALOGUE_MANUFACTURER_WIKI_PRIMARY_CHANGED` with `from=` and `to=`
    the Wiki UUIDs, ADR-0361); locations (`CATALOGUE_LOCATION_*`); the loading-dock
    overrides on terminals, cities, outposts, POIs and space stations
    (`CATALOGUE_<KIND>_LOADING_DOCK_OVERRIDDEN` with `hasLoadingDock=`,
    `CATALOGUE_<KIND>_LOADING_DOCK_OVERRIDE_CLEARED`) and the terminal auto-load override
    (`CATALOGUE_TERMINAL_AUTO_LOAD_OVERRIDDEN` with `autoLoad=`, `..._OVERRIDE_CLEARED`); star systems
    (`CATALOGUE_STAR_SYSTEM_*`); frequency types (created, updated, deactivated, activated, and
    `CATALOGUE_FREQUENCY_TYPES_REORDERED` with the `count`); job types (created, updated,
    deactivated, activated);
  - `CATALOGUE_AUDIT_EXPORTED` and `CATALOGUE_AUDIT_PURGED`, as every area records its export and
    purge (REQ-AUDIT-003, REQ-AUDIT-004).

  The subject is the row's UUID, or the run or job id for the P4K import, labelled by the row's
  display name at event time; there is no target user. An update event names only the changed
  fields (`changed=name,category`) and is not recorded when nothing changed; values appear only for
  enums and switches (`type=RAW`, `hidden=true`, `autoLoad=true`). Admin-entered free text never
  enters the details payload. Refining methods and the UEX refinery sync stay in **Raffinerie**,
  quality tiers in **Aufträge**. `p4k_import_change` stays the detail record of a run
  beside the trail; only a kind's `UNMATCHED` list is replaced by a later complete run
  (REQ-P4K-014).

The types are offered by the viewer's per-area event-type list and labelled in DE/EN
(`admin.audit.domain.CATALOGUE`, `admin.audit.event.*`, `pdf.audit.title.CATALOGUE`), both exhaustive
domain switches (purge marker, export marker) carry the case, and `basetool_audit_events_total{domain}`
counts them (REQ-OBS-011).

**Acceptance**

- [x] For a representative mutation of each built activity above a test asserts exactly one
  `CATALOGUE` event (type, subject, label, details); an update names changed fields only
  (`CatalogueAuditTest`, `P4kImportAuditTest`, `P4kImportJobServiceTest`, `P4kImportJobRunnerTest`,
  `SyncRunServiceTest`, `ManufacturerWikiIdentityServiceTest`).
- [x] Every `CATALOGUE` event type is offered by the Katalog tab and carries a label
  (`AdminAuditLogPageControllerTest`).
- [x] A concept-ship override change records its event, and a concept mark it moves its own
  (`ShipTypeConceptOverrideControllerTest`).
- [x] Each finished UEX or SC Wiki sync run records one `CATALOGUE_SYNC_RUN_FINISHED` summary with
  its committed outcome (`SyncRunServiceTest`); so does each read of the RSI loaner article, with
  `source=RSI` (`LoanerMatrixReaderIntegrationTest`).
- [x] An administrator's "read now" of the RSI loaner article records one
  `CATALOGUE_LOANER_MATRIX_READ_REQUESTED` with its outcome, and a refused one records nothing
  (`LoanerMatrixReadNowTest`).
- [x] Confirming, remapping, ignoring and mapping an ignored loaner matrix text each record their
  own event with the types before and after, one per text in a confirmation by selection
  (`LoanerTextMappingsIntegrationTest`).
- [x] Setting and clearing a loaner pair override record their events with the settings and the
  loaner totals, and a repeated setting records nothing (`LoanerPairOverridesIntegrationTest`); a
  rollback records `CATALOGUE_LOANER_REVISION_APPLIED` with `mode=ROLLBACK` under the
  administrator (`LoanerMatrixRollbackIntegrationTest`).
- [x] Each merged UEX manufacturer twin records one `CATALOGUE_MANUFACTURER_MERGED` event with the
  moved references (`ManufacturerUexTwinSyncIntegrationTest`).
- [x] Each merged UEX commodity twin records one `CATALOGUE_MATERIAL_MERGED` event, and each moved
  member row its owner-domain reassignment event (`MaterialMergeIntegrationTest`).
- [x] The starmap links, the visibility overrides and the storage places on a starmap object record
  their events (`P4kStarmapLinkTest`, `StarmapVisibilityTest`, `LocationStarmapNodeTest`).
- [x] The shop link records its event (`P4kShopTerminalLinkTest`).

#### The patch-change area (REQ-PATCH-009)

The coverage list holds the **Patchwechsel** area
([REQ-PATCH-009](patch-change.md#req-patch-009--the-audit-area-patchwechsel)):

- **Patchwechsel** (`AuditDomain.PATCH_CHANGE`, `ADMIN` only) — `PATCH_CHANGE_TRIGGERED` at the
  trigger (subject the patch change, labelled by its patch label; details `kind`, `liveAt`,
  `wipeGroups`, `refinery`, `currency`, `homeLocation` and one count per effect kind) and
  `PATCH_CHANGE_LABEL_CORRECTED` with `from` and `to`; `PATCH_CHANGE_PHASE_ENDED` when an admin ends
  a home-location phase early (subject the patch change; details `pending`, the members still to
  relocate); `PATCH_CHANGE_RELOCATED` per member after the home-location choice (subject and target
  the member; details `patchChange`, `label`, `location`, `rows`, `ships` (the own ships), `loaners`
  (REQ-PATCH-025, REQ-HANGAR-042) and `chosenBy` `SELF`, `ADMIN` or `CLIENT`, REQ-PATCH-027); `HOME_LOCATION_PREFERENCE_SET` when the member's profile
  setting "my home location" changes (subject and target the member; details `location` and
  `source` `PROFILE` or `RELOCATION`, REQ-PATCH-032); `PATCH_CHANGE_AUDIT_EXPORTED` and
  `PATCH_CHANGE_AUDIT_PURGED` as every area records its export and purge. Only the relocation and
  the home-location setting have a target user, and the details carry enums, instants, booleans,
  ids, the curated location name and counts only (`wipeExceptions` is the number of exceptions); a
  relocation records no event in the Lager's or the hangar's trail. Each affected area records one summary event of the trigger in its
  own trail: the refinery's and the job orders' above, the Bank's own `WIPE_RESET_EXECUTED` naming
  the patch change, the live time and the cancelled requests
  ([REQ-PATCH-046](patch-change.md#req-patch-046--preview-audit-and-live-update-of-the-currency-wipe)),
  and the wipe's areas
  ([REQ-PATCH-017](patch-change.md#req-patch-017--one-summary-event-per-affected-area)) these:
  - **Lager** — `INVENTORY_WIPED_BY_PATCH` (details `rows`, `members`, `jobOrders`, `missions`, `patchChange`
    and the rows per wipe group, `WIPE_EXCEPTIONS` for the rows a wiping exception selects);
  - **Hangar** — `HANGAR_SHIPS_WIPED_BY_PATCH` (`ships`, `owners`, `detachedUnits`, `patchChange`);
  - **Bedarf & Spenden** — `DONATIONS_WITHDRAWN_BY_PATCH` (`withdrawn`, `patchChange`);
  - **Materialbörse** — `MARKET_OFFERS_ENDED_BY_PATCH` (`offers`, `patchChange`);
  - **Aufträge** — `JOB_ORDERS_STOCK_WIPED_BY_PATCH` (`jobOrders`, `patchChange`);
  - **Ruf** — `REPUTATION_STANDINGS_RESET_BY_PATCH` (`cleared`, `members`, `patchChange`) of the
    reputation reset ([REQ-PATCH-019](patch-change.md#req-patch-019--the-reputation-reset-clears-the-standings-stored-before-the-live-time)).
  Each has the patch change as its subject, labelled by its patch label; single rows, ships, offers
  and pledges are not audited one by one.

The types are offered by the viewer's per-area event-type list and labelled in DE/EN
(`admin.audit.domain.PATCH_CHANGE`, `admin.audit.event.*`, `pdf.audit.title.PATCH_CHANGE`); both
exhaustive domain switches carry the case. The area is exempt from `AuditDomainSilenceAnomaly`.

**Acceptance**

- [x] A trigger records one `PATCH_CHANGE_TRIGGERED` and the refinery's one summary event; a label
  correction records `PATCH_CHANGE_LABEL_CORRECTED` (`PatchChangeTriggerIntegrationTest`).
- [x] A wipe records each area's one summary event and no per-offer or per-ship event
  (`PatchChangeWipeIntegrationTest`).

#### The reputation area (REQ-REP-004)

The coverage list holds the **Ruf** area
([REQ-REP-004](member-reputation.md#req-rep-004--the-audit-area-ruf)):

- **Ruf** (`AuditDomain.REPUTATION`, `ADMIN` only) — `REPUTATION_STANDING_SET` when a member or an
  admin stores or changes a faction standing and `REPUTATION_STANDING_CLEARED` when one is removed
  (subject the stored row, labelled „faction · scope“; target the member; details `faction`,
  `scope`, `standing` and, on a set, `previous`, all catalogue row ids);
  `REPUTATION_SHARING_CHANGED` when a member switches the Kartell-wide sharing on or off
  ([REQ-REP-008](member-reputation.md#req-rep-008--kartell-wide-sharing); no subject, target the
  member, details `enabled`); `REPUTATION_STANDINGS_RESET_BY_PATCH` once per patch change whose
  reputation reset runs (subject the patch change, labelled by its patch label; no target;
  details `cleared`, `members`, `patchChange`, REQ-PATCH-019); `REPUTATION_AUDIT_EXPORTED` and
  `REPUTATION_AUDIT_PURGED` as every area records its export and purge. Storing the standing or
  the sharing already stored records nothing.

The types are offered by the viewer's per-area event-type list and labelled in DE/EN
(`admin.audit.domain.REPUTATION`, `admin.audit.event.*`, `pdf.audit.title.REPUTATION`); both
exhaustive domain switches carry the case. The area is exempt from `AuditDomainSilenceAnomaly`.

**Acceptance**

- [x] A change records one `REPUTATION_STANDING_SET`, a clear one `REPUTATION_STANDING_CLEARED`,
  each with the member as target (`MemberReputationServiceTest`); a sharing change records one
  `REPUTATION_SHARING_CHANGED` (`MemberReputationSharingsTest`); a patch change's reset records
  one `REPUTATION_STANDINGS_RESET_BY_PATCH` and no per-standing event
  (`ReputationPatchResetServiceTest`, `PatchChangeTriggerIntegrationTest`).

#### The trade-route area (REQ-TRADE-170)

> **Status: built** ([`trade-routes.md`](trade-routes.md), REQ-TRADE-170…175).

The coverage list gains the **Handelsrouten** area and entries in two existing areas:

- **Handelsrouten** (`AuditDomain.TRADE_ROUTE`, `ADMIN` only, every channel) — saved routes
  (`SAVED_ROUTE_CREATED`, `SAVED_ROUTE_LABEL_CHANGED`, `SAVED_ROUTE_CONTENT_REPLACED`,
  `SAVED_ROUTE_DELETED`), shares (`SHARED_ROUTE_CREATED`, `SHARED_ROUTE_REVOKED`), unit routes
  (`UNIT_ROUTE_CREATED`, `UNIT_ROUTE_LABEL_CHANGED`, `UNIT_ROUTE_CONTENT_REPLACED`,
  `UNIT_ROUTE_DELETED`, the owning unit as `kind:id`), the tool switch
  (`TRADE_ROUTE_SETTINGS_CHANGED`), the admin reset of stop ratings (`STOP_RATINGS_RESET`: scale,
  object, number removed when at least three members had reported), the daily
  rating cleanup as a system summary (`STOP_RATING_CLEANUP_FINISHED`: ended by age, by patch change;
  a run that deleted nothing records nothing), one summary per deleted account (`TRADE_ROUTES_PURGED_ON_USER_DELETION`: saved routes,
  shares, unit routes left without a contributor), and `TRADE_ROUTE_AUDIT_EXPORTED` /
  `TRADE_ROUTE_AUDIT_PURGED`. The subject label of a route is its stop sequence of UEX terminal names,
  never its name; name, note and share code never enter a row (REQ-TRADE-171). A client's write names
  its client (REQ-AUDIT-005). The area is exempt from `AuditDomainSilenceAnomaly`, since its switch is
  off by default.
- **Missionen** — mission routes added, relabelled, plan updated (with its cause), fleet changed,
  reordered and removed (`MISSION_ROUTE_*`, `MISSION_ROUTES_REORDERED`, REQ-TRADE-172), and every
  state change of a mission flight (`MISSION_FLIGHT_*`, the expiry with the system as actor,
  REQ-TRADE-173). Ids, quantities and amounts only; the crew-board's "fleet changed" marker is no
  event of its own.
- **Katalog** — `CATALOGUE_SYNC_RUN_FINISHED` of the hourly price job, the price range job and the
  daily orbit-distance and jump-point jobs carries the detail `job` (`prices`, `price_ranges`,
  `distances`, `jump_points`, REQ-TRADE-174).

**Deliberately not audited** (REQ-TRADE-175): route jobs of every lane and channel, with a working
state's edits and marks — computations, counted by their metrics; a saved route's automatic snapshot
refresh and "last opened" — a consequence of reading; a member's stop overheads and convoy
surcharges — personal settings, like the navigation preferences; **single rating reports** (a
report, its same-day replacement, deleting one's own; web and exchange) — a row stores the actor's
handle, and ratings are anonymous to everyone, admins included; a report's stored origin names a
client; **personal flights and the flight history** — a member's own working state, where a trail
would record personal habits. **Anonymous contributions to the shared price range** (REQ-TRADE-199)
have no separate audit row because that would identify the contributor. All mission flight events,
including the tick with its price, the departure and completion, retain their audit entries.

The types join the viewer's per-area event-type lists and the DE/EN labels
(`admin.audit.domain.TRADE_ROUTE`, `admin.audit.event.*`, `pdf.audit.title.TRADE_ROUTE`); both
exhaustive domain switches carry the new case.

**Acceptance**

- [ ] Each audited trade-route write records exactly one event of its type, a client's with its
  client id.
- [ ] A search, a single rating report and a personal flight's tick record no row.

#### The loadout area (REQ-LOADOUT-045)

> **Status: in progress** ([`hangar-loadouts.md`](hangar-loadouts.md), REQ-LOADOUT-045,
> REQ-LOADOUT-046). Recorded today: `LOADOUT_CREATED`, `LOADOUT_DELETED`, `LOADOUT_LABEL_CHANGED`,
> `LOADOUT_EQUIPMENT_CHANGED`, `LOADOUT_ACTIVE_CHANGED`, `LOADOUT_ACTIVE_CLEARED_BY_PATCH` (`ships`, `members`, `patchChange`),
> `LOADOUT_SHARED`, `LOADOUT_SHARE_ENDED` (`endedBy`: `OWNER`, `ADMIN`, `BAN` or `UNDO`), `LOADOUT_REPORTS_CLOSED` (`kind`, `outcome`, `reports`, and `value` for a value of the calculator), `LOADOUT_REPORT_CLEANUP_FINISHED` (`reports`), `SHARING_BAN_SET` (`loadoutShares`, `routeShares`), `SHARING_BAN_LIFTED`, `LOADOUTS_PURGED_ON_USER_DELETION` and the area's export and purge. A connected
> application's change set records the same events, each naming the client, and an undo those of the
> writes it makes; what it writes to private notes records none (REQ-LXCH-006 to REQ-LXCH-008). Every other event joins with the
> write it records.

The coverage list gains the **Loadouts** area and entries in three existing areas:

- **Loadouts** (`AuditDomain.LOADOUT`, `ADMIN` only, every channel): creating, relabelling, changing and
  deleting a loadout, its active mark, sharing and its end, closed reports, the sharing ban, and the
  summaries of a patch change, the report cleanup and an account's deletion. The subject label is the
  ship type. The area is exempt from `AuditDomainSilenceAnomaly`.
- **Missionen**: the owner's choice of a loadout for a mission (`MISSION_UNIT_LOADOUT_CHOSEN`).
- **Handelsrouten**: `SHARED_ROUTE_REVOKED` names a sharing ban as its cause.
- **Hangar**: events that change, delete or end a ship or loaner carry the numbers of loadouts, active
  marks and shares concerned: `loadouts`, `activeMarks` and `shares` on `HANGAR_SHIP_UPDATED` (a type change or a
  concept mark), `HANGAR_SHIP_DELETED`, `HANGAR_EMPTIED`, `HANGAR_SHIPS_WIPED_BY_PATCH` and
  `HANGAR_LOANERS_RECONCILED`, only when a loadout is concerned.

**Deliberately not audited** (REQ-LOADOUT-046): writes of private notes (`LoadoutNoteService`), since a row would tell admins
that they exist; making a report, since a row would outlive it with the reporter's name; an
item merge in the catalogue, which moves entries and paints onto the surviving item and has a record of its own
(the sync report for a sync, the P4K review's event for the review); calculating, reading and opening a code.

### REQ-AUDIT-002 — Unified admin audit viewer

All nineteen logs are read on **one** admin page (`/admin/audit-log`) with a **tab switcher**
(Bank · Lager · Aufträge · Raffinerie · Mein Inventar · Missionen · Operationen · Rollen ·
Materialbörse · Hangar · Blueprints · Verbundene Anwendungen · Bedarf & Spenden · Ankauf · Katalog ·
Patchwechsel · Ruf · Handelsrouten · Loadouts) built from the design-system `.tab-nav` component. The bank tab reads
the existing `/api/v1/bank/admin/audit` endpoint; the generic area tabs read `/api/v1/audit/{domain}`;
both DTO
shapes are adapted into one uniform row view so a single
template renders every tab. Each tab is paginated and filterable by **period** (the
`datetime-split-group` picker), **actor**, **event type** (the per-area type list) and
**originating client** (REQ-AUDIT-005, on every tab — both trails record it), which also renders as
its own column. Filtering and
paging swap **in place** (`krtFetch`, the epic #571 pattern); the legacy `/admin/bank-audit` URL
redirects here with the bank tab preselected.

Like every other area, the **Katalog** tab (`domain=CATALOGUE`, ADR-0346) is read, exported and
purged by admins only, and the global 730-day ceiling of REQ-AUDIT-006 sweeps it through
`AuditRetentionTask` with no retention of its own. `CATALOGUE` is one of the low-traffic exclusions
of `AuditDomainSilenceAnomaly` (REQ-OBS-011); sync outages are reported by the sync monitoring.

**Acceptance**

- [ ] An admin sees one tab per audited area (nineteen); switching a tab loads that area's log; filtering/paging stays in place.
- [ ] `/admin/bank-audit` redirects to `/admin/audit-log?domain=BANK`.
- [x] The client filter is offered on **every** tab, the bank included; selecting it reaches the
  backend as a query parameter and survives paging.

**Enforced by:** `AdminAuditLogPageControllerTest`, `AuditLogE2eTest` · **Code:**
`audit/web/AdminAuditLogPageController`, `templates/audit/admin/audit-log.html`, `static/js/audit/audit-log.js`

### REQ-AUDIT-003 — Per-area period export (PDF + JSON)

For each tab, an admin can export that log for a **user-selected period** (from/to) in two formats:

- **PDF** — generated backend-side with OpenPDF through the shared tagged PDF layer
  (`KrtPdfDocuments`, REQ-API-029) and `AuditLogPdfFormat`, following the KRT design system (dark page background, KRT orange
  `#E77E23`, **embedded Lato**, A4, footer + logo) exactly like the bank statement/report PDFs. The
  document prints the **raw, language-neutral event code** (the on-screen viewer shows the localized
  label) so the trail stays unambiguous and the backend bundle is not duplicated. The
  `X-User-Time-Zone` header localizes the document timestamps.
- **JSON** — the period's events as the same DTOs the viewer consumes, delivered as a downloadable
  `*.json` attachment (UTC instants verbatim, no time-zone header).

Both are admin-gated and delivered via the established `ResponseEntity<…>` + frontend-proxy +
fetch/blob download pattern (no native dialogs; period validation + failures render inline). Each
export is itself audit-logged (`*_AUDIT_EXPORTED`, and the bank's `AUDIT_LOG_EXPORTED`), with the
chosen `format=pdf|json` in the details. The export queries are **unpaged** (one document per
period), so a period whose row count would exceed a generous cap (100 000) is **rejected with 400**
rather than risking an out-of-memory render — the admin narrows the period or purges older entries
(REQ-AUDIT-004). The proxy validates the `domain` path segment against the known tabs before
forwarding (defense-in-depth).

**Acceptance**

- [ ] Each area's PDF export renders the period's events, pinned by a `PdfTextExtractor` test, and
  the JSON export returns the period's DTOs; both write one matching `*_AUDIT_EXPORTED` audit event.
- [ ] An inverted period is rejected (400); both export endpoints are admin-gated.

**Enforced by:** `AuditReportServiceTest`, `BankAuditReportServiceTest`, `AuditAdminControllerSecurityTest`
· **Code:** `audit/api/AuditReportService`, `bank/internal/BankAuditReportService`,
`audit/api/AuditLogPdfFormat`, `audit/web/AuditReportProxyController`

### REQ-AUDIT-004 — Admin retention purge (delete entries older than a cutoff)

Each log can be **pruned** by an admin: a per-log action deletes that log's entries **older than an
admin-chosen cutoff** (`occurredAt < before`). It is available **separately for every log**,
including the bank — the generic areas via `DELETE /api/v1/audit/{domain}`, the bank via
`DELETE /api/v1/bank/admin/audit`, both gated to `hasRole('ADMIN')` at the URL matcher (and a
method-level `@PreAuthorize` on the generic controller). The purge is scoped to the selected log
only — purging one area never touches another.

The deletion is **irreversible**, so the UI **warns the admin to export a PDF/JSON backup
(REQ-AUDIT-003) first** before confirming: a prominent warning in the design-system delete modal (no
native dialogs). The backend does **not** force a prior export — the warning is advisory.

The purge **is itself audit-logged**: it writes one `*_AUDIT_PURGED` event (the bank's
`AUDIT_LOG_PURGED`) carrying the deleted count and the cutoff in its details. That marker's timestamp
is newer than the cutoff, so it survives its own purge — a deletion always leaves a trace. The
endpoints return the deleted count, which the page reports back to the admin.

This purge is the **deliberate, admin-chosen** cutoff and stays exactly as described. It is not the
only deletion path any more: since 2026-09-15 an automatic sweep enforces an outer *ceiling* on both
trails ([REQ-AUDIT-006](#req-audit-006--automatic-retention-ceiling-on-both-audit-trails)). The two
are complementary — an admin purges to a cutoff of their choosing, the sweep only stops
"indefinitely" from being the default — and they share one code path, so they can never diverge in
what they remove. Earlier revisions of this requirement stated that there was "no automatic retention
sweep"; that was true when written and is no longer.

**Acceptance**

- [ ] An admin purges one log older than a cutoff: older rows are gone, newer rows remain, the other
  logs are untouched, and exactly one `*_AUDIT_PURGED` marker (with count + cutoff) is written.
- [ ] The delete modal shows the backup-recommended warning; non-admins get 403 on every purge
  endpoint.
- [ ] The purge modal tells the admin that an automatic ceiling also applies, and names it, so rows
  vanishing without a manual purge do not read as data loss.

**Enforced by:** `AuditServiceTest`, `BankAuditServiceTest`, `AuditAdminControllerSecurityTest` ·
**Code:** `audit/api/AuditService#purgeBefore`, `bank/internal/BankAuditService#purgeBefore`,
`audit/web/AuditAdminController`, `bank/web/BankAdminController`, `audit/api/AuditPurgeResultDto`,
`templates/audit/admin/audit-log.html`, `static/js/audit/audit-log.js` · **Decision:**
[ADR-0038](../adr/0038-admin-retention-purge-of-audit-logs.md)

### REQ-AUDIT-005 — The trail records which client a mutation came through

Every row **either** audit trail writes carries the **originating client**: which client software
the request that caused the mutation was made from, stored in `audit_event.client_id` and
`bank_audit_event.client_id` in the same transaction as the row itself.

**Why the actor is not enough.** "Who did this" and "from where" are two questions, and the second
one only became askable when a second first-party client appeared. While one client could reach a
given mutation, its answer was implied by the row's own domain. It is not implied any more: the
member's stored Basetool roles and the client's endpoint and capability gates decide which mutations
are available. A mutation can arrive from either client when both clients' gates admit it. The case this exists for is
narrower than "an app row looks like a browser row": an **access token replayed inside its
lifetime** acts with its member's full authority, so its rows would be indistinguishable from the
same person working in the browser — and "which client did this" is the first question of the review
that follows.

**The value is the token's `azp`, mapped through a bounded allowlist.** `azp` is a claim Keycloak
signs and a client cannot set — the same handle `IngestGatewayProperties` uses for the far more
dangerous on-behalf-of decision (ADR-0129) — so recording it introduces no new trust. It is
**never written verbatim**:

|                                        Recorded value                                         |                                                                                     Means                                                                                     |
|-----------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| a configured client id (`basetool-frontend`, `basetool-android`, a configured ingest gateway) | that client                                                                                                                                                                   |
| a registered exchange client (relayed by the gateway, REQ-XCH-010)                            | that connected application, named by the gateway's `X-Exchange-Client` and held in the client registry (see below)                                                          |
| `other`                                                                                       | an authenticated caller whose `azp` names no client this deployment knows                                                                                                     |
| `none`                                                                                        | a caller with **no token at all** (a scheduled job — the row's actor handle then reads `system`), or a token carrying no `azp` (a Keycloak mapper regression)                 |
| `NULL`                                                                                        | **only** a row written before the column existed (V237 for `audit_event`, V238 for `bank_audit_event`) — see below, and note the two tables' nulls do not mean the same thing |

The bound is not decoration. The claim's *content* is trustworthy; its *range* is not, because a
client id exists in the realm the moment somebody registers one. Writing it unbounded would put an
unreviewed, externally-chosen string into the one table whose value rests on carrying none — the
same instinct as the "no user free text, no PII in the details payload" rule above — and would grow
an unbounded metric label on the other consumer (REQ-OBS-006).

**One mapping, two consumers.** The bounded vocabulary is `platform.api.ClientAttribution`, shared with
the `client_id` label of `basetool_api_client_requests_total` (REQ-OBS-018). They must agree: an
operator who sees a burst on that counter and then filters the audit log for the same client is
joining two answers that only mean the same thing if one rule produced both. Two copies of the
mapping is exactly how that stops being true. The two are complements, not duplicates — the counter
finds the window, the column attributes the act; a counter can never say that *this* role grant came
from the app.

**A connected application is named by the gateway.** On an exchange route the acting member's
authentication carries the client the gateway asserted in `X-Exchange-Client` (REQ-XCH-010,
ADR-0217), and the row records that client when the registry holds it, `other` when it does not.
The viewer's client filter offers the registry's clients by their product names. The extractor's
relay hop carries no client and keeps recording `none`; rows written before keep theirs.

**`NULL` means different things on the two tables, and the difference matters.** Neither is
backfilled — the claim was never stored, so there is nothing to backfill *from*, and an audit trail
that guesses is no longer evidence. But a reader must not treat the two alike:

- **`audit_event`** (pre-V237): the nulls are **unambiguous anyway**. While those rows were written,
  the authority they record could come from one client only, so the row's own domain implies the
  answer.
- **`bank_audit_event`** (pre-V238): the nulls mean **not recorded**. During that period, the
  mobile client's tokens could carry the bank roles, so two clients could reach the same bank
  mutations. The actor cannot identify the originating client on those rows.

Each migration states its own case in a `COMMENT ON COLUMN`, so the distinction survives without
this document. New rows on both tables always carry a value; `none` is an answer, not an absence.

**Both trails, one seam.** The bank keeps a physically separate table (ADR-0037), but not a separate
rule: `BankAuditService.record(...)` stamps the column through the same `ClientAttribution` and the
same bounded vocabulary. A filter that meant something different per tab would be a defect rather
than a feature, so the viewer offers the identical list everywhere.

**Acceptance**

- [x] On **both** trails: a mutation made with a known client's token records that client id
  verbatim; an unregistered client records `other`; a caller with no token, and a token-less
  authentication, record `none` — never `null`, and never by throwing (the write is inside the
  business transaction).
- [x] On **both** trails: two rows differing only in their client are separable by the viewer's
  filter, and a blank filter value means "no filter" rather than "matches nothing".
- [x] The bounded vocabulary is the same object the `client_id` metric label uses.
- [x] The filter is offered on every tab and every offered value carries a DE/EN label.
- [x] A write through a connected application records that client: the gateway's
  `X-Exchange-Client` is honoured only from the gateway and only for a registered client, `other`
  otherwise. *`ClientAttributionTest#labelOf_namesTheExternalClientOfAnActingMember`,
  `#relayedLabelOf_namesARegisteredClientOnlyFromTheGateway`, `ExchangeBlueprintWriteControllerTest`
  (the `BLUEPRINT_ADDED` / `BLUEPRINT_REMOVED` rows carry the client id).*

**Enforced by:** `AuditServiceTest`, `BankAuditServiceTest`, `ClientAttributionTest`,
`AuditQueryIntegrationTest`, `BankAuditQueryIntegrationTest`, `AdminAuditLogPageControllerTest`,
`AdminAuditLogModalRenderMvcTest`, `ApiClientMetricsFilterTest`, `AuditLogE2eTest` · **Code:**
`platform/api/ClientAttribution`, `audit/api/AuditService#record`, `bank/internal/BankAuditService#record`,
`audit/api/AuditEvent#clientId`, `bank/internal/BankAuditEvent#clientId`, `audit/web/AuditAdminController`,
`bank/web/BankAdminController`, `audit/web/AdminAuditLogPageController`,
`db/migration/V237`, `db/migration/V238` · **Decision:**
[ADR-0152](../adr/0152-the-audit-row-records-which-client-a-mutation-came-through.md),
[ADR-0153](../adr/0153-the-bank-trail-records-the-client-through-the-same-seam.md) ·
**Source:** private security advisory GHSA-2vq5-8p8w-5r64

### REQ-AUDIT-006 — Automatic retention ceiling on both audit trails

Both audit trails are swept on a schedule: rows whose `occurredAt` is older than a configured
maximum age are deleted, across **every** activity domain and the bank trail, without an admin
acting. The default window is **730 days** (two years), configurable per deployment.

**Why an audit log needs a ceiling at all.** Every row carries a denormalised snapshot of the
actor's handle and, where one exists, the target member's — deliberately, because the FK is
`ON DELETE SET NULL` and a trail that forgets who acted records "an action by nobody"
(REQ-AUDIT-001). That same design makes an unbounded trail a permanent record of a named person
which outlives their account: deleting a member leaves their handle in the log forever. Nothing
obliges the organisation to keep it, so "forever" was not a retention decision — it was the absence
of one, and REQ-AUDIT-004's manual purge is not a retention period because nobody is required to
run it.

**The number is a judgement, not a derivation.** No statute sets it. Two years is chosen to outlast
the organisation's own operating cycles, so an old dispute stays reconstructible, and to stop there.

**It reuses the manual purge.** The sweep calls `AuditService#purgeBefore` and
`BankAuditService#purgeBefore` rather than issuing its own deletes, so the two paths cannot diverge
in what they remove, and an automatic purge leaves the same `*_AUDIT_PURGED` marker a deliberate one
does — an automatic deletion is exactly as visible in the trail as an admin's.

**Each domain is asked first whether it holds anything that old, and skipped when it does not.**
That guard is not an optimisation and must not be removed. `purgeBefore` writes its marker event
*unconditionally*, which is right for an admin who purged deliberately and found nothing, and wrong
for a job that runs daily: without the guard the sweep would mint ten marker rows a day forever,
growing the very table it exists to bound.

**One domain cannot cost the run.** Each domain is purged in its own transaction (`purgeBefore`
opens one per call) with its own `try`/`catch`, so a domain that deadlocks is logged and left for
the next sweep while the others commit.

**Configuration** — `app.audit.retention.*`: `enabled` (default `true`, forced `false` under the
`test` profile so the sweep never races assertions), `max-age` (default `P730D`), `interval`
(default `PT24H`). Expressed in days because `Duration` has no month unit; the precision is
irrelevant at a retention boundary.

**Lower bounds (2026-09-22, BE-MOD-03).** The keys bind through the validated
`AuditRetentionProperties` record, and the context refuses to start when `max-age` is under
**`P30D`** or `interval` under **`PT1M`**. Before, they were plain `@Value` durations: a mistyped
`P0D` put the cutoff at "now" and a negative value put it in the future, so the next sweep would have
deleted the entire trail, irreversibly. The floor guards against that slip; it is not a retention
policy — the policy is the two-year default, and a deliberately shorter window down to 30 days stays
possible.

**Observability** — the sweep publishes the `audit_retention` scheduled-job metrics through
`TaskMetrics` and is covered by the `ScheduledJobStale` alert (REQ-OBS-008). Failures are recorded
and swallowed there, so the scheduler thread survives a bad run.

> [!warning] First run after deploy
> Enabling this on an existing deployment deletes every audit row older than two years on the first
> sweep, irreversibly. Set `APP_AUDIT_RETENTION_ENABLED=false` before deploying if any of it must be
> kept, and export it (REQ-AUDIT-003) first.

**Acceptance**

- [x] Every `AuditDomain` value and the bank trail are swept in one run.
- [x] A domain holding no row older than the cutoff is skipped, and mints no `*_AUDIT_PURGED`
  marker.
- [x] A domain whose purge throws is logged and the remaining domains — and the bank trail — are
  still purged.
- [x] The bank trail joins the sweep as an `audit.api.RetentionParticipant` that the bank module
  implements; every participant is purged after the activity domains, and a failing one is logged
  without stopping the others.
- [x] The cutoff is `now - max-age`; the job reports the deleted count as its `items` metric.
- [x] The sweep is disabled under the `test` profile.
- [x] A `max-age` under `P30D` (including `P0D` and negative values) or an `interval` under `PT1M`
  refuses to start the context; exactly `P30D` binds.

**Enforced by:** `AuditRetentionServiceTest`, `AuditRetentionTaskTest`,
`BackendPropertiesValidationTest` (the floors) · **Code:**
`audit/internal/AuditRetentionService`, `audit/api/RetentionParticipant`, `audit/internal/AuditRetentionTask`, `audit/internal/AuditRetentionProperties`, `platform/api/ScheduledJob#AUDIT_RETENTION`,
`audit/api/AuditEventRepository#existsByDomainAndOccurredAtBefore`,
`bank/internal/BankAuditService#holdsRowsBefore`,
`bank/internal/BankAuditEventRepository#existsByOccurredAtBefore`, `templates/audit/admin/audit-log.html` ·
**Decision:** [ADR-0179](../adr/0179-both-audit-trails-are-swept-on-a-retention-ceiling.md),
amending [ADR-0038](../adr/0038-admin-retention-purge-of-audit-logs.md) ·
**Record:** [`docs/privacy/processing-activities.md`](../privacy/processing-activities.md)

### REQ-AUDIT-007 — Audit is never an event; listeners never read the request; observers join the transaction

> **JobOrder transactions:** The JobOrder composition adapter coordinates synchronous Bank and
> stock effects in the owning business transaction. Financial mutations and their audit records
> commit together. The transaction publishes or registers the data needed for live updates and
> notifications. Delivery follows a successful commit. See the [aUEC order contract](orders-auec.md)
> and [optional Bank contract](orders-auec-bank.md).

REQ-AUDIT-001 holds only while the audit row is written **inside the transaction of the mutation it
records**: an audit-insert failure must roll the mutation back. Three rules keep a well-meant
"event" from breaking that ([plan §5.3](../archive/DOMAIN_MODULARISATION_PLAN.md)):

1. **No after-commit or asynchronous method records an audit row.** A method annotated
   `@TransactionalEventListener` or `@Async` (or on an `@Async` class), or one that hands a step to
   `FirstAtCommit`, never calls
   `AuditService.record` or `BankAuditService.record`, directly or through any method of its own
   class it reaches, lambdas and method references included. Audit stays a direct, synchronous,
   `MANDATORY` call from the business transaction.
2. **No listener reads the request.** A method annotated `@TransactionalEventListener`,
   `@EventListener` or `@Async` never touches `SecurityContextHolder`, `RequestContextHolder`,
   `RequestMemo`, `RequestScopeResolver`, or any `AuthHelperService` member except `runAs`, through
   any method of its own class it reaches. It runs after the request, on another thread or at
   startup; what it needs travels in the event, or it binds an explicit principal with `runAs`.
3. **Observer SPI implementations are `MANDATORY`.** An observer SPI — an interface a lower module
   owns and a higher one implements, called synchronously in the caller's transaction — carries
   `@ObserverSpi`, and every interface whose simple name ends in `Observer` must carry it. Every
   method implementing an observer SPI method is `@Transactional(propagation = MANDATORY)`, on the
   method or its class. No observer SPI exists yet, so the rule's selection floor is zero by
   design; the planted fixtures prove it fails.

**The one listed exception to rule 1:** `ExchangeDepartureService.onDeparture` (REQ-XCH-008) audits
the departure work it performs itself — Keycloak consent and session removal, revocations — in its
own `REQUIRES_NEW` transaction after the roster sync has committed. It records no mutation of the
publishing transaction. Its row's actor is `system`, because `AuditService.record` itself reads the
current principal and no request is bound.

**Acceptance**

- [x] An after-commit or asynchronous method reaching an audit recorder fails the build, unless
  listed; a listed method that no longer records fails.
- [x] A listener reaching a request-bound helper fails the build; `runAs` is allowed.
- [x] An unmarked `*Observer` interface, and an observer implementation that is not `MANDATORY`,
  fail the build.
- [x] Proven able to fail on `ListenerAndObserverFixtures`: direct, helper and lambda audit calls;
  the request scope, the current user and the security context read by listeners; an unmarked
  observer interface; a `REQUIRED` and an unannotated observer implementation — each reported, and
  the compliant twins (`runAs`, `MANDATORY` on method or class) not. Selection floors: 8
  after-commit or asynchronous methods, 14 listener methods, 0 observer SPIs.

**Enforced by:** `ListenerAndObserverRulesTest` · **Code:** `platform/api/ObserverSpi`,
`audit/api/AuditService`, `bank/internal/BankAuditService`

### Catalogue duplicate reconciliation in existing audit areas

REQ-AUDIT-001 also covers automatic reference reassignment during the archived reconciliation of
REQ-DATA-034. Each changed row is audited in its owning transaction and existing domain:
`INVENTORY_ITEM_CATALOGUE_REASSIGNED`, `MIN_STOCK_LEVEL_CATALOGUE_REASSIGNED`,
`JOB_ORDER_ITEM_CATALOGUE_REASSIGNED`, `BLUEPRINT_CATALOGUE_REASSIGNED`,
`SUPPLY_CATALOGUE_REASSIGNED`, `PURCHASING_CATALOGUE_REASSIGNED` and
`MARKET_CATALOGUE_REASSIGNED` (an item offer or request named by its catalogue row, ADR-0372).
Details contain canonical/retired ids and fixed tokens; duplicate stock-floor reconciliation
also records numeric before/after minimum and target settings. No note or member free text is
copied into details. Unchanged rows and rolled-back attempts emit no mutation event. These
owner-domain events do not implement or replace the planned catalogue-admin audit domain.

A ship-type merge (REQ-DATA-042) works the same way: `HANGAR_SHIP_CATALOGUE_REASSIGNED` per hangar
ship, with `loaner=true` for a loaner it carries over, and `MISSION_CATALOGUE_REASSIGNED` per
mission unit or mission template, with the retired and surviving ship-type ids and a fixed subject
token; the catalogue records the merge itself as `CATALOGUE_SHIP_TYPE_MERGED`, with the retired id,
the evidence token, the number of moved references and the loaner totals `members`,
`loanersAdded` and `loanersRemoved` of the reconcile that follows it. A loaner it drops because the
member holds one of the survivor is in `HANGAR_LOANERS_RECONCILED` with `trigger=SHIP_TYPE_MERGE`
(REQ-HANGAR-041). The account merge's `USER_MERGED` counts the loaners it moves and drops under
`ship.owner_id.loaners` and `ship.owner_id.loaners.dropped`.

The merge of a UEX-only item into the game row of the same item (REQ-DATA-044) moves the twin's
references through the same owner-domain events and records the merge itself as
`CATALOGUE_ITEM_MERGED`, actor `system`, subject the surviving item, with `retiredItem`, the rule
token (`GAME_UUID`, `UNIQUE_NAME`, `GS_RECORD`), the twin's `uexItemId`, `listed` (whether the
complete UEX fetch still listed it), `takeover` (whether the game row, holding no live UEX listing
of its own, took the twin's over) and the number of moved `references`.

The merge of a commodity UEX lists twice (REQ-DATA-046) moves the twin's member references through
the same owner-domain events, with `retiredMaterial`, `survivorMaterial` and the table as `subject`:
stock entries, stock floors, job-order material lines, item-order material lines, handovers, claims
and provision credits (`JOB_ORDER_ITEM_CATALOGUE_REASSIGNED`), supply, purchasing and Materialbörse
requests, and refinery goods as `REFINERY_CATALOGUE_REASSIGNED` in the Raffinerie area. It records
the merge itself as `CATALOGUE_MATERIAL_MERGED`, actor `system`, subject the surviving material,
with `retiredMaterial`, the rule token (`UEX_WIKI_KEY`), the merged `uexCommodityId` and the number
of moved `references`.

The hierarchy foundation records every automatic ending of an ineligible legacy material promise
as `JOB_ORDER_CLAIM_WITHDRAWN` with safe claim/unit identities and bounded reason `UNIT_INELIGIBLE`.
An actual active-to-ended Staffel participation is recorded once as
`JOB_ORDER_PARTICIPATION_ENDED`, including when it has no open promise. Details carry the
participation and unit identities and the applicable reason `UNIT_INELIGIBLE`, `WITHDRAWN` or
`BECAME_RESPONSIBLE`. Explicit enrolment and first-promise enrolment record
`JOB_ORDER_PARTICIPATION_ENROLLED`; the enrolment that follows a new assignee records
`JOB_ORDER_PARTICIPATION_AUTO_ENROLLED` with reason `NEW_ASSIGNEE`. Existing contribution facts survive the participation
transition. Replayed maintenance adds no second ending event.
Responsibility transfer uses `JOB_ORDER_REASSIGNED`, preserving from/to identities and whether the
original Profit boundary remains unknown, plus the observed valid `profitOrgUnit` identity.
New creation records the verified root too; an unknown legacy original is never filled from it.
Initial reconciliation uses a system actor through the same ending/audit path.
`ORG_UNIT_PROFIT_ELIGIBILITY_CHANGED` and its labels
remain readable for historical audit rows; no runtime mutation emits that retired switch event.

Observed JobOrder unit-read relationships are retained in the same authorised create/edit
transaction as its existing order audit event. They preserve the concrete requesting/responsible
unit facts already observed by that command; they are not reconstructed from audit text and create
no separate user action, financial movement or broadcast. A failed or refused edit retains no new
relationship.
