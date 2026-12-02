> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-02.
> **Owner area:** ORDERS · **Related ADRs:** ADR-0301, ADR-0433

# Job-order assignee notes and the assignee grant

## Context & goal

A job order (Auftrag) tracks its **Bearbeiter** — the users who signed up to work on it.
Beyond just being listed, an assignee often needs to communicate *context* to the rest of
the team: when they will work on the order, or which part they take. This spec governs the
optional free-text **note** attached to each assignee entry, who may change it, and the read
visibility an assignee entry grants (REQ-ORDERS-047).

Before this feature the assignee link was a pure many-to-many join with no extra data; the
note promoted that link to a first-class edge (`JobOrderAssignee`) carrying the note and its
own optimistic-lock version. The whole Bearbeiter section is driven by AJAX fragment swaps,
so enrolling, unenrolling and editing notes refresh the list in place without a page reload.

## Requirements

### REQ-ORDERS-013 — Per-assignee note

Each assignee entry on a job order of any kind (`MATERIAL`, `ITEM`, `AUEC`) MAY carry one optional free-text note, at most
**500 characters**. The note is plain text, stored HTML-escaped-on-render, never logged, and
visible to **everyone who can see the order**. A note may be created, replaced, or cleared
independently of the rest of the order. Editing a note bumps only the assignee edge's own
`@Version`, never the parent order's version, so a note edit never collides with an
order-level write; a stale note edit surfaces as HTTP 409. The entry is personal and separate from
a Staffel participation or a money-holder identity ([orders-core.md](orders-core.md)).

**Acceptance**

- [ ] A user with a note set sees it rendered under their name in the Bearbeiter list.
- [ ] Setting a note over 500 characters is rejected at the API boundary (HTTP 400).
- [ ] A blank/whitespace note clears the value.
- [ ] Two concurrent note edits: the second, version-stale edit returns HTTP 409.
- [ ] Editing a note does not change the parent order's `version`.
- [ ] Setting a note is audited as `JOB_ORDER_ASSIGNEE_NOTE_SET` (only the note's length, never its
  text), clearing it as `JOB_ORDER_ASSIGNEE_NOTE_CLEARED` (REQ-AUDIT-001).

**Enforced by:** `JobOrderServiceAssigneeAndListTest` (AssigneeNoteTests), `JobOrderMapperTest`
· **Code:** `JobOrderAssigneeService.updateAssigneeNote` / `deleteAssigneeNote` (reached through
the `JobOrderService` facade), `JobOrderAssigneeController.setAssigneeNote` / `deleteAssigneeNote`
(`PUT` / `DELETE /api/v1/orders/{id}/assignees/{userId}/note`), frontend
`JobOrderWriteController` + `orders-detail.js` · **Issues:** —

### REQ-ORDERS-014 — Who may change an assignee note

A user may create, edit, or delete the note **only on their own assignee entry**. A
**Logistician of the order** — a caller holding the Logistician grant of the order's processing
unit (own or seat-derived; an Admin always) within the order's edit scope — may change the note on
**any** entry. A Logistician grant in another unit never qualifies, also not for a member of the
order's unit. The order detail and the assignee writes carry the answer as `canManageAssignees`. This is the same
self-or-logistician rule that gates adding and removing assignees
(`verifyAssigneeAccess` on `@jobOrderAccessPolicy.canManageAssignees`, behind
`@jobOrderAccessPolicy.canSeeJobOrder`) — no new permission concept. Reading an order only through
an assignee entry (REQ-ORDERS-047) never qualifies for someone else's entry. The 403 decision lives
in the controller, not the service, so business logic stays free of `SecurityContextHolder` reads
(ArchUnit invariant).

**Acceptance**

- [ ] A non-logistician editing their own note succeeds without consulting the role helper.
- [ ] A non-logistician editing another user's note is rejected (HTTP 403); the service is
  never called.
- [ ] A logistician of the order editing another user's note succeeds.
- [x] A Logistician who reads the order only as its assignee editing another user's entry is
  rejected (HTTP 403).
- [x] A Logistician of unit A who is a plain member of the order's unit B assigns nobody else and
  gets no picker (HTTP 403).

**Enforced by:** `JobOrderAssigneeControllerTest` (set/deleteAssigneeNote auth tests),
`JobOrderAccessPolicyTest` (`canManageAssignees_*`), `JobOrderAssigneeGrantIntegrationTest`
· **Code:** `JobOrderAssigneeController.verifyAssigneeAccess`, `JobOrderAccessPolicy.canManageAssignees`
· **Issues:** —

### REQ-ORDERS-047 — Being an assignee grants read visibility of that order

An assignee entry (`JobOrderAssignee`) is the only meaning of „assigned to me"; there is no separate
responsible person. Current responsible-unit writers enroll accounts, and effective money on an aUEC
order enrolls the account behind it (REQ-ORDERS-080). Existing assignees remove themselves and
maintain their own notes; membership or Profit reading alone grants no enrollment (REQ-ORDERS-014). The entry additionally grants its holder **read
visibility of that one order**, an exception to org-unit tenancy (REQ-ORG-003, ADR-0301).

- **Who may be assigned.** A Logistician of the order may assign **any active account** (approved,
  present and enabled in Keycloak), including members of units outside the Profit hierarchy; an
  inactive account answers `400`. The assignee picker
  (`GET /api/v1/orders/{id}/assignee-candidates?query=`, gated like assigning someone else) is a
  handle search over all active accounts, at most 20 hits: direct members of the processing
  (responsible) unit first, every other hit marked with its primary unit, no further personal data.
- **What the grant shows.** An assignee who reaches the order only through the grant reads its
  detail **in full** (materials, progress, assignees, notes, linked-stock drill-downs) with the
  owner panels redacted as for any viewer outside the unit and the mission slices of its linked
  stock anonymised wherever the mission itself is unreadable to them (REQ-ORDERS-029), and finds it
  in the „Alle" list (`ALL`) of the overview, also without profit access — there the list holds only
  the assigned orders, narrowed by the display filters. The „Ich bearbeite" segment (`assignedToMe=true`, REQ-ORDERS-040) lists the entries
  without profit access. „Zu bearbeiten" (`TO_PROCESS`) keeps the normal tenancy scope, where a
  Staffel that follows its assignee into the support (REQ-ORDERS-080) brings the order as any
  supporting Staffel does, and the grant widens no other list — not the reference lookup of the
  Lager pickers, not the material board.
- **What the grant allows.** Such an assignee may edit their own note (REQ-ORDERS-013) and remove
  themselves, nothing else. Status, priority, lines, claims, handovers and production stay with the
  processing unit; any other write answers `403`. The order's `canEdit` flag reads `false` for
  them, and the detail page renders read-only apart from the own note and the self-removal, both
  updated in place (REQ-FE-001).
- **How long it lasts.** As long as the entry exists, whatever the order's status. Leaving the unit
  does not end it; removing the entry does. Account erasure removes the entries
  (`JobOrderMemberUnlink`, REQ-DATA-008); no membership observer is added. Adding or removing an
  entry and editing a note leave the order's `version` unchanged.
- **Audit.** Adding or removing an assignee who is not a direct member of the processing unit
  records `JOB_ORDER_EXTERNAL_ASSIGNEE_ADDED` / `JOB_ORDER_EXTERNAL_ASSIGNEE_REMOVED` in the
  Aufträge area instead of `JOB_ORDER_ASSIGNEE_ADDED` / `_REMOVED`, also when the order is visible
  to them anyway (as a member of the Profit hierarchy). The assignee is the target user; the details carry no
  handle, unit name or free text (REQ-AUDIT-001). The removal by account erasure keeps its existing
  summary event. An automatic entry records `JOB_ORDER_ASSIGNEE_AUTO_ADDED` instead, its details
  saying whether the assignee is external (REQ-ORDERS-080).
- **Notice.** The assignment notice of REQ-ORDERS-043 applies; an automatic entry's text names its
  cause (REQ-ORDERS-080).

**Acceptance**

- [x] An assignee outside every visible unit opens the order's detail and sees it in full; a
  unit-mate of that assignee who holds no entry still cannot open it.
- [x] Such an order appears in the assignee's „Alle" list, and never in „Zu bearbeiten" through the
  grant alone.
- [x] Such an order appears in the assignee's „Ich bearbeite" list, also for an assignee without
  profit access, who then sees „Aufträge" in the navigation with only that segment (REQ-ORDERS-040).
- [x] Such an assignee edits their own note and removes themselves; a status write, an assignment
  of someone else or a picker search answers `403`.
- [x] The grant survives a status change and the assignee leaving their unit, and ends with the
  entry.
- [x] A note edit and the self-removal leave the order's `version` unchanged.
- [x] Adding and removing a non-member of the processing unit records the two external event types;
  a direct member records the existing ones.
- [x] The picker lists the processing unit's members first, marks every other hit with its unit and
  leaves inactive accounts out.

**Enforced by:** `JobOrderAccessPolicyTest` (`assigneeGrant_*`, `canManageAssignees_*`),
`JobOrderAssigneeGrantIntegrationTest`, `JobOrderScopeQueryIntegrationTest` (`assigneeGrant_*`),
`JobOrderServiceAssigneeAndListTest` (`externalAssignee_*`, inactive accounts),
`JobOrderPageReaderTest`, `JobOrderPageControllerNoReloadMvcTest` (grant-only assignee, Logistician of another unit),
`AuthorizationMatrixTest`, `AdminAuditLogPageControllerTest` · **Code:**
`JobOrderAccessPolicy.canSeeJobOrder` / `canSeeJobOrderInScope` / `canManageAssignees`,
`JobOrderRepository.findScopedJobOrders`, `JobOrderAssigneeService`,
`JobOrderAssigneeCandidateService`, `JobOrderAssigneeController`, `AuditEventType`, frontend `JobOrderPageReader`,
`JobOrderAssigneeCandidateProxyController`, `joborder/orders-detail.html` · **Related:**
REQ-ORDERS-013, REQ-ORDERS-014, REQ-ORDERS-040, REQ-ORDERS-043, REQ-ORG-003, REQ-AUDIT-001 ·
**Decision:** ADR-0301

### REQ-ORDERS-048 — Job orders are found by number

`GET /api/v1/orders/by-number?number=<digits>&limit=<n>` (`isAuthenticated()`) returns the orders
whose `displayId` starts with the one to nine digits, by ascending number, at most `limit` (1–20,
default 5), each as `JobOrderNumberHitDto {id, displayId, status, createdAt}`. Any other `number`
is a 400.

- The result is exactly what the caller may open from the order list: for a non-admin caller inside
  the order workflow every order (the Profit-wide readership of [orders-core.md](orders-core.md),
  REQ-ORDERS-052), and for every other caller the common readable set of
  `JobOrderScope.READ_PREDICATE` — orders of their requesting, responsible, read-history and
  supporting units, their assignee entries (REQ-ORDERS-047) and their linked aUEC holder/payee
  relationships. An unidentified caller finds none. A hit grants no further access and carries no
  private Bank, blueprint or mission detail.
- The quick access (REQ-UI-033) is the only consumer; it shows the number only.

**Enforced by:** `JobOrderScopeQueryIntegrationTest` (scope, prefix, assignee grant),
`JobOrderQueryServiceNumberLookupTest`, `JobOrderNumberLookupControllerTest`, `authorization-matrix.txt` ·
**Code:** `JobOrderNumberLookupController.findByNumber`, `JobOrderQueryService.findByNumberPrefix`,
`JobOrderRepository.findVisibleByNumberPrefix` · **Related:** REQ-ORDERS-047, REQ-UI-033

### REQ-ORDERS-080 — Money makes an assignee, and an assignee brings their Staffel

Two automatic steps keep an order's Bearbeiter and its Staffel support in line with who works on it
and who pays for it.

- **The Staffel follows a new assignee.** Whenever an assignee entry is added — by a
  responsible-unit writer, for themselves or someone else, or by the money rule below — and the
  order is active, the account's direct active memberships are matched against the Staffeln that
  may support the order: an eligible Profit Staffel other than the responsible unit
  (REQ-ORDERS-051). When exactly one matches, that Staffel becomes an active supporter, as an
  enrollment of REQ-ORDERS-051 would. None or several leave the support as it is; a Staffel that
  already supports the order counts towards several and is not enrolled again. Re-adding an existing
  entry changes nothing.
- **Money makes an assignee.** On an aUEC order an account becomes an assignee when
  1. the Kartellbank posts or authorises a deposit of new provision that names it as the depositor
     (REQ-ORDERS-074) — not at submission, never for a rejected or cancelled request, and not for a
     collection or requester-return deposit;
  2. it records or revises a unit's money commitment (REQ-ORDERS-059).

  A written name, a plain holder without Bank and an inactive account never become an entry, and an
  account already assigned stays as it is.
- **Transaction and concurrency.** Both steps run in the trigger's transaction and commit or roll
  back with it. Every assignee add holds the shared Profit hierarchy lock and the order row
  (`FOR NO KEY UPDATE`), so two adds of one account never race the entry's unique key; the manual
  add takes the order's material scopes before the row, in the order of a support edit, and the
  money triggers run on aUEC orders, which have none. The Staffel step takes the participation lock
  below the row lock and keeps one active participation per Staffel (REQ-ORDERS-051).
- **Audit.** An automatic entry records `JOB_ORDER_ASSIGNEE_AUTO_ADDED`, an automatic Staffel
  enrollment `JOB_ORDER_PARTICIPATION_AUTO_ENROLLED`, both in the Aufträge area with the assignee as
  target user. The details carry the cause (`BANK_DEPOSIT`, `MONEY_COMMITMENT`) and whether the
  assignee is external, or the participation and Staffel ids — no handle, name or free text
  (REQ-AUDIT-001).
- **Notices.** An automatic entry tells its assignee through `JOB_ORDER_ASSIGNED` unless they are the
  actor, so a commitment's recorder is never told, with the text of its cause; an automatic Staffel
  enrollment tells the Staffel's writers through the support notice of REQ-ORDERS-044. Both join the
  order revision's cause, or the Bank decision's cause for a deposit (REQ-ORDERS-043).
- **Live update.** Peers see the Bearbeiter list (section `assignees`) and the support panel
  (`participations`) update in place (REQ-FE-001…010).
- **Monitoring.** `basetool_job_order_auto_enrollments_total{kind}` counts committed automatic
  entries (`assignee_bank_deposit`, `assignee_money_commitment`) and Staffel enrollments (`staffel`),
  every series registered at zero (REQ-OBS-011).

**Acceptance**

- [x] Assigning an account that belongs to exactly one eligible Staffel enrolls that Staffel once and
  audits `JOB_ORDER_PARTICIPATION_AUTO_ENROLLED`; re-assigning it changes nothing.
- [x] An account of two eligible Staffeln enrolls none; a Staffel already supporting the order is not
  enrolled again.
- [x] The Staffel that follows its assignee brings the order into its members' „Zu bearbeiten".
- [x] A deposit naming an account assigns nobody at submission; its posting assigns the depositor
  once, also across a second posted deposit, and brings their Staffel.
- [x] A rejected deposit assigns nobody.
- [x] Recording and revising a money commitment assigns the recorder once.
- [x] A manual entry holds the order's material scopes, then the order row, before it reads the
  entries.
- [x] Only a committed enrollment counts in the metric.

**Enforced by:** `JobOrderAutoEnrollmentIntegrationTest`, `JobOrderBankDepositAssigneeIntegrationTest`,
`JobOrderAssigneeGrantIntegrationTest` (`theOneStaffelFollowingItsAssignee*`),
`JobOrderServiceAssigneeAndListTest` (`newEntry_*`, idempotency), `JobOrderAutoEnrollmentMetricsTest`,
`AdminAuditLogPageControllerTest` · **Code:** `JobOrderAssigneeService.addAssignee`,
`JobOrderAssigneeEntries`, `JobOrderAssigneeSupport`, `JobOrderMoneyAssignees`,
`JobOrderParticipationCommands.enrollForAssignee`, `JobOrderLinkedMoneyEffects`,
`JobOrderMoneyCommitmentCommands`, `JobOrderAutoEnrollmentMetrics`, `JobOrderNotices.assigneeAdded` ·
**Related:** REQ-ORDERS-043, REQ-ORDERS-044, REQ-ORDERS-047, REQ-ORDERS-051, REQ-ORDERS-059,
REQ-ORDERS-074, REQ-AUDIT-001, REQ-OBS-011 · **Decision:** ADR-0433

## Out of scope

- The manual assignee enroll/unenroll rules themselves (who may add/remove a Bearbeiter) — covered
  by the existing self-or-logistician rule in [`security-and-access.md`](security-and-access.md).
- Notes on any other aggregate (missions, operations, inventory). This is job-order only.
- Rich text / markdown — the note is plain text by design.

## Open questions

None.
