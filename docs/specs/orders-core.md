> **Doc type:** Living spec. Last reviewed: 2026-11-18.
> **Owner area:** ORDERS · **Related ADRs:** ADR-0356, ADR-0359, ADR-0360

# Shared JobOrder model

## Context & goal

MATERIAL, ITEM and aUEC procurement use one Auftragssystem. This is the canonical shared
organisation, participation, access and lifecycle contract. Accepted Wayfinder decisions
[responsibility](https://github.com/krt-profit/basetool/issues/3193),
[access](https://github.com/krt-profit/basetool/issues/3197) and
[shared scope](https://github.com/krt-profit/basetool/issues/3200) replace conflicting legacy
rules. Money operations follow the aUEC specs.

Kind-specific homes remain [production](orders-item-production.md),
[material promises](orders-material-claims.md), [money](orders-auec.md) and
[optional Bank integration](orders-auec-bank.md).

Job orders on the connected-applications exchange, with their switches, live in
[`orders-exchange.md`](orders-exchange.md) (`REQ-OXCH-*`).

## Requirements

### REQ-ORDERS-049 — Every order has exactly one kind

An order is exclusively MATERIAL, ITEM or aUEC procurement. Material/item demand and money demand
cannot be mixed. aUEC holdings, financial promises, recipients, movements and optional order/Bank
coupling belong only to aUEC orders. Common organisation, participation, reading, unit authority,
navigation and invalid-hierarchy handling apply to all three kinds.

**Acceptance**

- [ ] Each kind exposes only its applicable demand and processing actions.

**Enforced by:** `JobOrderMoneyIntegrationTest` and `ExchangeDemandDetailsControllerTest` cover
the aUEC kind, stock-kind gates and external demand exclusion. **Issues:** #3200, #3203

The initial aUEC kind can be created through the same unit writer gate and appears in the common
workspace. Its stock-facing writes and the Inventory, Supply and external Exchange stock pickers
exclude it. Use [the money contract](orders-auec.md) for its separate provision and target scope.

### REQ-ORDERS-050 — Responsibility follows the actual Profit hierarchy

MATERIAL and ITEM use the designated Profit hierarchy for current responsibility. Current writers
of either proposed unit can create an order. A valid transfer takes effect immediately and preserves
observed unit relationships, booked work and the original Profit boundary when it is known.
Responsibility, lifecycle, need, participation and personal note versions belong to their respective
edits.

The Kartell has exactly one Profit Bereich, identified by the organisational domain identity
Department.PROFIT, not a display name or an independent eligibility flag. Enforce that there
cannot be a second Profit designation. The active Profit Bereich itself and its active subordinate
Staffeln and Spezialkommandos are eligible responsible units. Retire isProfitEligible as an
independent eligibility/access setting for Staffeln and SKs throughout the Auftragssystem.

Every responsible-unit picker offers exactly these eligible units. The create form opens only with
at least one of them (REQ-ORDERS-053). When the item editor's picker has none, the form says that
no active unit of the Profit hierarchy can be chosen and names no setting, because no setting
outside the hierarchy can make a unit eligible.

The Profit Bereich may be directly responsible; it is not merely an intake address. A writer
of the current responsible unit may transfer responsibility immediately and unilaterally to a
valid target within the order's original Profit hierarchy boundary. No target acceptance is
required. The same order, requester, number and complete provenance remain. A transfer does not
itself move stock, holdings or payments. The requesting OrgUnit is a separate customer and need
not belong to Profit.

On the order detail page the transfer is an edit action, not part of the summary: a holder of the
transfer capability opens the "Verantwortung umschreiben" dialog from the header's overflow menu,
which shows the current responsible unit and the eligible targets. The entry stays available for
every order kind, after handovers and while the responsibility is invalid, because the transfer is
the recovery path then. The transfer submits the responsibility version the live header carries.

**Acceptance**

- [ ] Profit Bereich, its active Staffel and SK can each be directly responsible; an independent
  flag cannot admit an outside unit or exclude a unit within the actual eligible hierarchy.
- [ ] Reassignment takes effect without target approval and retains requester/history.
- [ ] The detail page offers the transfer only through its dialog and only with the capability.
- [ ] A responsible-unit picker without an eligible unit names the missing Profit unit and no
  per-unit setting.

**Enforced by:** The MATERIAL/ITEM foundation is covered by
`JobOrderHierarchyAuthorityIntegrationTest`, `ProfitHierarchyIntegrationTest`,
`ProfitHierarchyWriteRaceIntegrationTest`, `ProfitHierarchyStartupIntegrationTest`,
`ProfitHierarchyNoticeIntegrationTest` and `V379ProfitHierarchyMigrationTest`; the detail-page
dialog by `OrdersDetailPatternRenderTest` and `JobOrderResponsibilityRecoveryMvcTest`; the empty
responsible-unit picker by `OrdersCreateFormPatternRenderTest`.
The aUEC workflow follows its own implementation slice.
**Issues:** #3193, #3197, #3200

### REQ-ORDERS-051 — One Staffel participation carries support and promises

An eligible Profit Staffel may support an order responsible to the Bereich, an SK or another
Staffel. At most one active participation per order/Staffel exists. Its optional material
promises (REQ-ORDERS-024) or aUEC promise belong to that participation; creating a first promise
also enrolls it. There is no parallel helper registration. Multiple Staffeln may participate.

Responsible-unit writers may enroll/remove supporting Staffeln; writers of a supporting Staffel
may enroll/remove their own Staffel and maintain its own promises. A new assignee also enrolls
their one eligible Staffel automatically (REQ-ORDERS-080). A responsible Staffel cannot
also support itself. Eligible Staffeln can enroll while the order is active. Withdrawal uses the
observed participation version. Making a supporter responsible removes it from active support while
preserving its contribution lines and history under its responsibility. This role transition is
not a withdrawal of its contributions. The former responsible Staffel is not automatically enrolled
as a supporter. The effect on its outstanding money commitment follows
[REQ-ORDERS-059](orders-auec.md#req-orders-059--unit-commitments-are-planning-with-one-time-provision-attribution).
Withdrawing support ends its open promises and preserves past contributions. REJECTED, COMPLETED and
CANCELLED end open promises. Reopening leaves them historical. An empty promise leaves support active.

The order detail page shows the participations in a collapsible "Staffelunterstützung" panel in its
own box below the tabbed workspace, so on an aUEC order it follows the Bearbeiter directly; the
aUEC money commitments share that box. Its header lists the shorthands of the active supporting
Staffeln; expanded, it lists every participation with its withdraw action and the enrollment row.
The panel starts collapsed and remembers the viewer's open state in the browser across live
refreshes and visits. The box is not shown while it has neither a panel nor commitments.

**Acceptance**

- [ ] Concurrent enrollment/promise creation produces one active Staffel participation.
- [ ] The support panel renders collapsed and names only the active Staffeln in its header.
- [ ] The support panel renders below the tabbed workspace, outside the order summary.
- [ ] A helper becoming responsible retains history without duplicate active roles.
- [ ] Reopening or replenishing a former need does not revive ended promises.

**Enforced by:** `JobOrderHierarchyAuthorityIntegrationTest` and `MaterialClaimConcurrencyTest`
cover MATERIAL/ITEM participation and role conversion; `OrdersDetailPatternRenderTest` covers the
support panel. The aUEC promise workflow follows its
own implementation slice. **Issues:** #3193, #3200, #3207

### REQ-ORDERS-052 — Permitted readers see the complete order

**Implemented MATERIAL/ITEM workspace:** queue/count, number search, detail, linked reads,
material demand and persisted handover reports use the same complete permitted audience.
Requester reduction and its DTO flag are removed; processing and requester capabilities remain
separate. Current contextual writers receive the concrete workspace capability even without a
direct membership. Independent producer, mission, unrelated Inventory, Bank and reduced Exchange
gates remain. V381 retains only observed order/unit relationships: current parties and retained
claim facts migrate; authorised creates and edits retain their observed before/after parties.
Current unit reach is required, and a former individual's lost membership grants nothing.
Current and ended participations provide observed supporting-unit readership; only active support
enters the unit-work filter, independently of open promised quantities. Money-linked readers
follow their owning implementation slice.

The full order is readable by members of the requesting, responsible and active supporting units,
leadership with existing reach over those units, personal Bearbeiter, members of actual
eligible Profit units, and administrators. aUEC additionally admits explicitly account-linked
holders and recipients; their personal involvement/history read survives zero balance and
completion. A membership or account link is an authority relationship; a written player name is
not. Former units retain only the authorized read of their concrete historical orders; past
involvement is not a global Profit grant or a lasting unit write role.

This common full view includes progress, identities, individual order movements, contributions,
handover history and linked-stock owner/location. It replaces the reduced requester view.
Independent personal-blueprint/factory-panel access (REQ-ORDERS-016), unreadable missions,
unrelated inventory and Bank accounts retain their own gates. Order reading confers no general
Bank or personal-blueprint permission. Lists, number lookup, existing order-view representations
and live-room admission follow the same permitted order set. The exchange keeps its separate
reduced, capability-based surface.

**Acceptance**

- [ ] Requesters and other admitted readers see the same order facts without requester redaction.
- [ ] Linked holders retain personal order/history read after disposal of their balance.
- [ ] Common read does not expose an independently private blueprint, mission or Bank account.

**Enforced by:** `JobOrderHierarchyAuthorityIntegrationTest`,
`JobOrderSupportReadIntegrationTest`, `V381JobOrderUnitReadingMigrationTest`, `JobOrderAssigneeGrantIntegrationTest`,
`JobOrderScopeQueryIntegrationTest`, `JobOrderLinkedStockReadNoNPlusOneTest` and the frontend
order render tests cover the implemented workspace. `JobOrderMoneyIntegrationTest` covers the
currently linked holder through workspace capability, detail, list count and number lookup;
recipient designation belongs to the handover workflow.
**Issues:** #3197, #3200, #3201

### REQ-ORDERS-053 — Writing uses current contextual and personal authority

A unit writer is authorized unit leadership or a contextual Logistician under the existing
unit-specific grants and leadership reach rules, or an administrator. Mere membership is read authority. Either a writer of the requesting unit
or a writer of the proposed responsible unit may create an order on behalf of those units.

The creation affordance and form for all three kinds use the current backend `canCreateJobOrders` and
`GET /api/v1/orders/create-options` projection. Options carry per-unit writer flags and one
currently permitted proposed pair. The projection also carries the canonical active Profit area
as the aUEC responsible suggestion when available among the eligible choices. It uses the
same writable requester and falls back to the generic responsible suggestion if the root is
unavailable in the choices. The frontend consumes the projected suggestions and writer flags.
The backend revalidates the selected pair when creating. The create command and the projection
take the writer rule and the actor as parameters, and every kind's create runs one create path;
the web passes its contextual authorities with the honoured pin and the requesting member
(ADR-0408). All create transports consume the returned order identity and open its central detail
page. A reader without a permitted pair gets
no create action and cannot open the form. Workspace and unit-work view capabilities remain
independent of creation and individual action rights.

**Through a client** the rule is narrower ([REQ-OXCH-001](orders-exchange.md#req-oxch-001--scopes-and-the-one-decision-point),
[REQ-OXCH-004](orders-exchange.md#req-oxch-004--create-options-and-the-create-of-an-auec-order)):
the exchange passes the writer rule `DIRECT_LOGISTICIAN` — a unit the member directly belongs to
and is a Logistician of, decided from the database, with an administrator as a plain member — and
only the requesting side counts. A client therefore creates only aUEC orders on behalf of one of
the member's own writer units, for any eligible Profit unit; a writer of the responsible unit
creates on behalf of another unit only in the web. The same create path and the same projection
serve both, so every pair a client may create is one the web permits.


| Actor | Order write scope |
| --- | --- |
| Responsible-unit writer | Processing, acceptance/rejection, responsibility transfer, Bearbeiter/support management and kind-specific processing, subject to financial and stock gates. |
| Requesting-unit writer | Need, target, contact/comment, recipients, cancellation and reopening a cancellation; their own requester handovers/returns under the money rules. No arbitrary internal holdings. |
| Supporting-Staffel writer | Its own support and promises, plus specifically authorized contribution recording. |
| Personal Bearbeiter | Own note and self-removal; the entry grants no general money write authority. |
| Personally linked holder/recipient | Their own financial involvement under the money rules. |
| Any full reader | May provide their own money, creating their own explicitly linked holder. Read alone does not grant assignee enrollment. |

Current authority is rechecked on each action. The status, target and information commands take
the writer rule, the read check and the actor as parameters, like the create command
(REQ-ORDERS-054, REQ-ORDERS-066, ADR-0408). A genuine own transfer may introduce a new
counterparty with exactly that transfer's credit, not fabricate provision for another holder.
Active account search is scoped to the permitted action. Display names alone grant no rights.
Requesters may safely edit MATERIAL requested amounts and ITEM quantities after partial work,
within the handed-over credit (REQ-ORDERS-077) and the booked-production/delivery lower bounds;
recorded facts are not discarded.

**Acceptance**

- [ ] Creation works through either side's unit writer; ordinary membership alone cannot create.
- [ ] External assignees can maintain their own note without arbitrary money rights.
- [ ] Requester edits after partial work preserve production, delivery and historical facts.

**Enforced by:** `JobOrderCreateOptionsIntegrationTest`, `JobOrderCreationWorkspaceMvcTest` and
`JobOrderAssigneeGrantIntegrationTest` cover current creation and personal-entry capabilities.
`JobOrderAuecCreateAuthorityIntegrationTest` pins who may create an aUEC order in the web, and
`JobOrderDirectLogisticianRuleIntegrationTest` the database writer rule at the create seam and
that every pair it permits is one the web permits for the same member.
`JobOrderHierarchyAuthorityIntegrationTest` covers safe MATERIAL and ITEM requester edits
after booked work. `ExchangeJobOrderCreateTest` pins the requester-only create through a client.
The money workflow follows its own implementation slice. **Issues:** #3197, #3200, #3640, #3641,
#3646

### REQ-ORDERS-054 — Lifecycle distinguishes kind-specific fulfillment

Orders start OPEN. aUEC acceptance or first posted money causes IN_PROGRESS; completion follows
the strict money fulfillment contract. MATERIAL and ITEM retain automatic completion on their
complete final handover and permit responsible-unit manual early completion. Their other
ordinary status changes remain responsible-unit writes. Both requesting and responsible writers
may cancel an active order and explicitly reopen a cancellation to OPEN. Each status write uses
the observed lifecycle version. The status command takes the writer rule, the read check and the
actor as parameters, and decides them with the responsibility gate under the order locks; the web
passes its contextual authorities with the honoured pin, its complete-order read and the
requesting member, and a status change answers an invalid responsibility before the read check,
the writer and the version (ADR-0408). Through a client the status write is narrower
([REQ-OXCH-006](orders-exchange.md#req-oxch-006--cancel-an-auec-order)): only a direct Logistician
of the requesting unit cancels, only an active aUEC order and only before its first accepted money
operation, and no client reopens a cancellation; the client's command decides the exchange's order
of refusals (read set, writer, version, responsibility, status, money) under the same locks, while
the web keeps its own. A client's information write is narrower as well
([REQ-OXCH-008](orders-exchange.md#req-oxch-008--change-the-comment-of-an-auec-order)): it changes
the comment of an aUEC order alone, under the comment's own version, never the contact, and keeps
the web's status rule that a cancelled order takes no comment. MATERIAL and ITEM need edits
preserve the current lifecycle, including manual completion and cancellation. aUEC target-change
effects follow its money spec.

Cancelling MATERIAL/ITEM stops ordinary fulfillment and releases order stock earmarks without
deleting physical stock, booked
production or history. It ends open promises. A new stock earmark requires reopening a cancelled order. aUEC cancellation, residual money, corrections,
returns and reopening follow its own spec. A completed MATERIAL/ITEM may therefore truthfully
show unmet quantities; the UI must not imply full physical delivery.
Lifecycle changes refresh a peer's support actions on the order page, including when the order has
no open promises.

Every order records its closing instant (`job_order.closed_at`). The transition from OPEN or
IN_PROGRESS into COMPLETED, CANCELLED or REJECTED sets it, whatever causes it: a status write, the
final MATERIAL or ITEM handover, or an aUEC handover, target change or correction. A change between
terminal statuses keeps the first closing instant: a MATERIAL or ITEM status write between
COMPLETED and REJECTED, and a final handover that completes an order already REJECTED. Every
reopen clears it, including an aUEC return, target raise or correction that reopens a completed
order. A database `CHECK` holds it present exactly while the status is terminal, so a write path
that misses it fails. Orders already terminal when the column was added carry their last change.
The web does not show it.

**Acceptance**

- [ ] Manual early MATERIAL/ITEM completion remains; aUEC cannot complete below its threshold.
- [ ] Cancellation releases MATERIAL/ITEM earmarks and open promises without deleting history.
- [ ] Need edits do not silently reopen manual completion or cancellation.
- [ ] A peer sees the material handover action return in place after explicit reopening.
- [ ] Every transition into a terminal status records the closing instant for all three kinds, a
      change between terminal statuses keeps it, and every reopen clears it.

**Enforced by:** `JobOrderHierarchyAuthorityIntegrationTest` covers MATERIAL and ITEM lifecycle
rights, cancellation and the preservation of historical promises and booked work. The ITEM
early-completion case reads back the unmet need and original handover after a responsible-unit
writer closes the order. `JobOrderStatusE2eTest` covers early MATERIAL completion.
`JobOrderSharedWorkspaceE2eTest` covers the peer handover action after reopening without a reload.
`JobOrderStatusQueueRaceIntegrationTest` covers terminal queue changes. The Bank-free completion,
return and settlement cases are part of the
[money lifecycle contract](orders-auec.md#req-orders-063--auec-lifecycle-follows-effective-net-handover).
The closing instant is covered by `JobOrderClosingInstantTest` (the entity rule),
`V443JobOrderClosedAtMigrationTest` (backfill and `CHECK`), the MATERIAL and ITEM status writes in
`JobOrderHierarchyAuthorityIntegrationTest`, the final handovers in
`JobOrderHandoverCompletionIntegrationTest` and `JobOrderItemHandoverPlanningIntegrationTest`, and
the aUEC handover, target changes and status writes in `JobOrderMoneyIntegrationTest`.
`JobOrderWebWriteCommandsIntegrationTest` pins who changes an aUEC order's status in the web,
the order of the refusals, the audit event and the notices without the actor, and
`JobOrderWriteRuleIntegrationTest` the database writer rule at the status command and that every
status write it permits is one the web permits for the same member. `ExchangeJobOrderCancelTest`
covers a client's cancel and its order of refusals, `ExchangeJobOrderCommentTest` a client's
comment change and its order of refusals.
**Issues:** #3195, #3200, #3201, #3637, #3641, #3650, #3652

### REQ-ORDERS-055 — Invalid responsibility permits reading and valid transfer only

> [!note] Amended 2026-11-14 (ADR-0383) — a patch change's relocation is excepted
> A patch change's relocation still takes the shared hierarchy lock before its lot and row locks,
> but validates no linked job order: it is a game fact and no order write, and it leaves every
> earmark as it is ([REQ-PATCH-026](patch-change.md#req-patch-026--one-all-or-nothing-transaction-per-member-exactly-once)).

The hierarchy foundation applies this prerequisite inside existing order and Inventory-owned
linked-stock writes. All Inventory write transactions acquire the shared hierarchy lock before
lot/row locks; organisational changes acquire its exclusive counterpart before the change and
synchronous promise maintenance. Both coordination statements are declared on the owning
`OrgUnitRepository`; `TableOwnershipTest` verifies their repository boundary. Priority maintenance
leaves invalid orders' stored slots unchanged.
Ended legacy promises retain quantity and attribution with an ending instant; reactivation does not
revive them. The obsolete ordinary eligibility column remains during the required phase-one soak.

If the responsible unit ceases to satisfy the fixed original Profit boundary and active hierarchy,
retain the order and history, flag clarification, and permit only existing authorized reading
and transfer to a valid responsible unit. Existing current-unit/leadership/admin recovery authority
keeps this transfer usable even when the former unit no longer passes the general Profit gate. This applies to all statuses, including completed or
cancelled orders. The Bank-free writer checks this gate for settlement, financial correction and
identity maintenance on every affected order. Coupled Bank operations have the same prerequisite.
Once valid responsibility is restored, ordinary rules apply.

**Patch-change exception** ([REQ-PATCH-014](patch-change.md#req-patch-014--the-wipe-is-excepted-from-the-invalid-responsibility-gate),
[ADR-0382](../adr/0382-patch-effects-are-excepted-from-the-invalid-responsibility-gate.md)): a patch
change's stock wipe is a game fact, not an order write. It takes the shared hierarchy lock and every
material, lot and row lock as an ordinary stock write does, and the affected orders must exist, but
an order with invalid responsibility does not refuse it (`beforeGameFactStockLoss`,
`assertGameFactMaterialLoss`). The order keeps its history and its invalid responsibility; the loss
of its earmarked stock is genuine (ADR-0360).

A supporting Staffel that becomes ineligible immediately loses active support and open promises;
past contributions remain. Existing orders and legacy flags are not silently reparented.
Migration preserves verifiable provenance, flags unresolved cases and does not invent an original
Profit boundary or deleted contribution history. Unknown original history does not block an
authorized explicit transfer into the actual Profit hierarchy: retain the missing past as unknown
and record the new transfer completely. Concrete linked personal history remains readable
where authorized; historical names alone do not create access.

**Patch change (amendment, [REQ-PATCH-040](patch-change.md#req-patch-040--the-currency-wipe-follows-the-game-in-the-bank-and-the-auec-orders)).**
A patch change's currency wipe is an explicit exception to this gate, because a patch change
is a game fact: it cancels the waiting Bank attempts, books the real shortages and ends the
commitments on an order with invalid responsibility as well. The order's responsibility and
clarification stay as they are.

**Acceptance**

- [ ] Invalid responsibility blocks every user mutation and coupled financial effect except a valid responsibility transfer; mandatory automatic eligibility maintenance still ends ineligible support and promises.
- [ ] Ineligible support ends without deleting past contributions or reviving promises.
- [ ] Migration cannot infer missing provenance solely from the current responsible unit.

**Enforced by:** `JobOrderHierarchyAuthorityIntegrationTest`,
`ProfitHierarchyWriteRaceIntegrationTest`, `InventoryJobOrderScopeIntegrationTest`,
`StockRowViewCharacterisationTest`, `JobOrderModuleContractTest`,
`JobOrderAssigneeGrantIntegrationTest`, `ProfitHierarchyStartupIntegrationTest`,
`ProfitHierarchyNoticeIntegrationTest` and `V379ProfitHierarchyMigrationTest` cover current
MATERIAL/ITEM mutations, linked stock, recovery and retained legacy history. The Bank-free writes
use the same hierarchy and order edit guards.
**Issues:** #3193, #3197, #3200

### REQ-ORDERS-056 — One shared overview leads to a central detail

**Shared workspace:** a server-side kind filter narrows every scope and its
database page count. The browser remembers kind, scope, status and unit selections; an unset scope
defaults to ALL for every permitted reader. Current responsible
and active-support unit work are independent of command authority, and creation opens the central
created-order identity. A managed Chromium journey uses distinct requester and processor accounts:
it rejects an unrelated live room, observes peer queue updates without reload, preserves an open
personal-note draft and its independent version, then saves and applies the deferred detail update.
The same workspace supports aUEC creation, reported amounts, money movements, target and
information edits, and submitted-operation recovery.

All kinds share the overview and a type filter. The overview displays the localized Orders heading.
Its scopes are Meine (requesting units),
Ich bearbeite (personal Bearbeiter), Zu bearbeiten (responsible or supporting own units under
current context/reach), and Alle (all permitted orders, including personal holder/recipient access).
Remember the selection; default to Alle. Every filter narrows the permitted read set.

Creation leads to the central detail. Kind-specific progress stays truthful without a mandatory
setup wizard. Peer updates propagate automatically, preserve open input and recheck changed
dependencies before saving; unrelated sections do not conflict. Submitted money operations have
reload-safe identity and outcome lookup. There is no durable manager of unsubmitted drafts.
Notification preferences, recipient deduplication and privacy gates remain; see
[notifications](orders-notifications.md) and the [money journey](orders-auec.md).

A new order reaches every open overview without a reload, whichever channel created it. The shared
create command of every kind publishes the `orders` room from the backend after the commit: the
`queue` section, and for MATERIAL and ITEM also `demand`, since the new order adds to the material
demand. A refused or rolled-back create publishes nothing. The frontend publishes no frame of its
own for a create, so each create is announced exactly once.

**Acceptance**

- [ ] Scopes/type filters work across all kinds and preserve the permitted order set.
- [ ] Creation opens the detail; peer updates preserve an open edit.
- [ ] A create of every kind publishes one `orders` frame after its commit, `queue` plus `demand`
  for MATERIAL and ITEM and `queue` for aUEC; a peer's open overview gains the order without a
  reload, and the creator's open overview receives no second frame.
- [ ] Retry after an unknown submitted money outcome cannot duplicate its effects.

**Enforced by:** `JobOrderSupportReadIntegrationTest`, `JobOrderHierarchyAuthorityIntegrationTest`,
`OrdersListPatternRenderTest`, `JobOrderCreationWorkspaceMvcTest`, `JobOrderCreateE2eTest` and
`JobOrderSharedWorkspaceE2eTest` cover the MATERIAL/ITEM workspace. The initial aUEC create and
recovery journey is covered by `JobOrderMoneyE2eTest`. `JobOrderServiceTest` covers the create's
frame per kind, `JobOrderCreationWorkspaceMvcTest` that a web create publishes no frame of its own
and `JobOrderQueueLiveSyncE2eTest` the peer's overview and the single frame. **Issues:** #3201,
#3202, #3639

### REQ-ORDERS-078 — An order shows the application behind its creation, target and comment

Decided in [#3617](https://github.com/krt-profit/basetool/issues/3617), after the model of
REQ-REFINERY-027 and REQ-BANK-067. A job-order write through a connected application
([orders-exchange](orders-exchange.md)) leaves a visible origin on the order. Nothing is specific to
one application: the name shown is the registry's display name of the client (REQ-XCH-003), or the
client id once the registry no longer holds it.

- **Creator chip.** An order a client created (`job_order.created_by_client_id`, REQ-OXCH-004)
  carries an info chip (`.chip--info`) "über <App>" next to its number in the overview row and next
  to the status badge in the detail head. It never changes; an order created in the web has none.
- **Target history.** Each target change records the client it came through
  (`job_order_money_target_change.client_id`); an entry written through a client reads
  "Erfasst von: <name> über <App>", a web entry "Erfasst von: <name>".
- **Comment.** The comment records the client of its last write beside its revision
  (`job_order.comment_client_id`): a client's write sets it, a client's create with a comment
  included, and a web write of the comment clears it; a write that leaves the text as it is moves
  neither. While it is set the comment shows "über <App>", so a client's comment on a web order is
  never shown without its origin.
- **No marker for a cancel.** A client's cancel shows no marker on the page, as a web cancel names
  nobody; the audit carries it (REQ-AUDIT-001).
- **One write path.** The shared status, target and information commands write the markers from the
  actor they are given (`JobOrderActor#clientId`, ADR-0408), so every client write of these parts
  records its origin through the same code as the web.
- **Live.** The overview chip renders in the results the `orders/queue` frame refreshes, the comment
  marker in the `header` section and the target-history line in the `money` section their frames
  refresh (REQ-XCH-030); the detail head's chip never changes.
- **One query.** The read DTOs carry the names (`JobOrderDto.createdClient`, `commentClient`,
  `JobOrderMoneyTargetChangeView.client`); a transaction reads the names of every client the orders
  of its persistence context carry in one registry query through the platform's `ClientNames`, as
  the refinery's provenance does (REQ-DATA-003).
- **Notices.** A client's create, need-change and cancel notices name the application
  (REQ-NOTIF-008, REQ-NOTIF-017, REQ-ORDERS-042, REQ-NOTIF-028).
- **Storage and privacy.** V450 adds both client columns; they hold registry client ids the server
  writes, so the Personensuche lists them as exempt (REQ-SEC-060).

Every label comes from the message bundles (DE/EN, umlauts as `\uXXXX`).

**Acceptance**

- [x] An order a client created names the client on the chip in the overview row and the detail
  head; a web order carries no chip.
- [x] A client's target change records the client and its history entry names it; a web change
  names the member alone.
- [x] A client's comment write marks the comment; a web write of the comment clears the marker and
  keeps the chip.
- [x] A page of orders names its clients in one registry query.

**Enforced by:** `JobOrderCommentTest`, `JobOrderClientNamesTest`, `ClientNamesTest`, `JobOrderMapperTest`,
`JobOrderClientOriginIntegrationTest` (backend) · `OrdersListPatternRenderTest`,
`OrdersDetailPatternRenderTest`, `JobOrderClientOriginE2eTest` (frontend) ·
`joborder/fragments/order-origin` · V450 · **Related:** REQ-OXCH-004, REQ-REFINERY-027,
REQ-BANK-067, REQ-XCH-030 · **Issues:** #3617, #3648

### REQ-ORDERS-079 — A handover names the member of the processing unit who handed it over

A MATERIAL or ITEM handover records, besides the recipient, the member of the processing unit who
handed the goods over in the game. It is a different fact from the member who recorded the handover
in the web (`executing_user_id`), which a handover keeps as before.

- **A required choice.** Both handover dialogs carry a select "Übergebender (bearbeitende
  Einheit)" listing the active direct members of the order's responsible org unit, ordered by
  handle, and preselect the caller when they are one of them. A handover cannot be saved without
  one; the PDF preview of a material handover requires it as well. When the unit has no such member,
  the dialog says so.
- **Checked on write.** `POST …/handovers` and `POST …/item-handovers` take `handingOverUserId`
  (required). The backend accepts only an active account (approved, present and enabled in
  Keycloak) that is a direct member of the order's responsible org unit at that moment, otherwise
  400 `error.job_order.handover.handing_over_not_member`. The list comes from
  `GET /api/v1/orders/{id}/handover-givers`, gated like recording a handover.
- **Stored as identity and snapshot.** V452 adds `handing_over_user_id` (FK `app_user`,
  `ON DELETE SET NULL`) and the handle snapshot `handing_over_handle` to `job_order_handover` and
  `job_order_item_handover`; a `CHECK` keeps a handle beside every named user. Handovers recorded
  before the field existed name nobody and show a dash.
- **Shown everywhere a handover is.** Both handover tables of the detail page gain a column
  "Übergebender", and both protocol PDFs a row "ÜBERGEBENDER (HANDLE)" above the recipient; an
  erased handle renders as `general.anonymisedHandle`.
- **Audit.** `JOB_ORDER_HANDOVER_CREATED` and `JOB_ORDER_ITEM_HANDOVER_CREATED` carry the named
  member as `target_user_id` (REQ-AUDIT-001); no name enters the details.
- **Privacy.** The handle snapshot is a registered Personensuche column (REQ-SEC-060), anonymised by
  `handing_over_user_id` on a granted erasure (REQ-SEC-062) and replaced by the sentinel by the name
  retention (REQ-DATA-047). An account merge leaves the user id with the act.

**Acceptance**

- [x] Both dialogs list the active direct members of the processing unit and preselect the caller
  who is one of them; saving without a choice is impossible.
- [x] A handover naming a non-member, an inactive account or an unknown user is refused with 400
  before any stock or line changes.
- [x] The tables and both PDFs show the member; an older handover shows a dash.
- [x] Erasure, name retention and the Personensuche cover the new snapshot.

**Enforced by:** `JobOrderHandoverGiversTest`, `JobOrderHandoverServiceTest`,
`JobOrderItemHandoverServiceTest`, `JobOrderHandoverReportServiceTest`,
`JobOrderItemHandoverReportServiceTest`, `HandleErasureCoverageTest`,
`HandleAnonymisationCoverageTest`, `GdprParticipantCoverageTest`, `UserReassignmentOrderTest`
(backend) · `OrdersDetailPatternRenderTest`, `JobOrderPageControllerReaderTest`,
`JobOrderPageControllerHandoverMvcTest`, `JobOrderBackendClientTest`, `JobOrderHandoverE2eTest`
(frontend) · V452 ·
**Related:** REQ-ORDERS-035, REQ-SEC-060, REQ-SEC-062, REQ-DATA-047

## Out of scope

Automatic in-game payments, reading/verifying full player wallets, mixed-kind orders, money
processing on MATERIAL/ITEM, production reversal and extra approval/workflow steps beyond the
accepted decisions. Bank internals remain in the Bank specs.

## Open questions

None for this shared contract. See the requirements above for shared workflow verification.
