> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.
> **Owner area:** HANGAR · **Related ADRs:** [ADR-0420](../adr/0420-loaners-are-system-managed-ship-rows.md), [ADR-0419](../adr/0419-a-concept-ship-may-be-held-but-never-flown.md), [ADR-0418](../adr/0418-the-rsi-loaner-article-is-the-only-loaner-source.md)

# Loaners — the member side

## Context & goal

RSI lends the holder of a ship that is not flight ready the ships its loaner matrix names. The
catalogue side ([`hangar-loaner-matrix.md`](hangar-loaner-matrix.md)) reads the matrix, keeps its
revisions, resolves its texts and applies a revision as a whole; it offers the narrow read
`LoanerGrants` (REQ-HANGAR-032). This spec is the member side: which loaners a member holds, the
rows the system keeps for them, the reconciler that keeps the rows equal to the grant rule at every
trigger, the dry run of a pending revision, the loaners through the account and
ship-type merges, and the loaner entry of „Meine Schiffe" and the admin member hangar
(REQ-HANGAR-042). The other surfaces that show and use loaners (the unit overview, the
missions, the import, the Exchange's loaner routes) join this spec with their slices;
until then a loaner row reads there as a ship of its type with the origin `LOANER`.

## Requirements

### REQ-HANGAR-034 — A member holds a loaner of each type their concept ships grant, once

A member holds a loaner of type L when at least one of their own ships has a type that is a concept
ship (REQ-P4K-081) and whose effective pairs grant L under the current mappings and the
administrators' pair overrides: `LoanerGrants#grantedBy`, the effective pairs (REQ-HANGAR-038)
whose ship type is a concept ship and whose loaner type is a flight-ready game type
(`LoanerTargets`, REQ-HANGAR-032). Nothing is held before the first applied revision.

- **No stacking.** At most one loaner of each type, however many of the member's ships grant it.
- **Beside an own ship.** An own ship of type L does not suppress the loaner; both are held.
- **No chains.** Only a member's own ship grants; a loaner never grants.
- **Hiding and order decide nothing.** A ship of a hidden concept type keeps granting; the position
  of a loaner in its row and RSI's game-package requirement play no part.

**Acceptance**

- [x] Two ships of one granting type give one loaner of each type their row grants.
- [x] An own ship of a loaner's type stays beside the loaner.
- [x] A loaner row of a granting type grants nothing and ends; a hidden concept type grants.

**Enforced by:** `LoanerReconcileIntegrationTest` · **Code:** `hangar/internal/LoanerPlanner`,
`catalogue/internal/loaner/LoanerGrantRule`, `catalogue/internal/loaner/AppliedLoanerMatrix` ·
**ADR:** [ADR-0420](../adr/0420-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-035 — A loaner is a ship row only the system writes into existence

A held loaner is a row of `ship` with `origin = LOANER`, a value only the reconciler sets and that
never changes (REQ-HANGAR-017).

- **Columns.** Its type, location, fitted mark, `version`, owner and org unit with its own counter
  (ADR-0258) are the ship's columns; name, insurance, the pledge columns and the origin lock stay
  empty (`ck_ship_loaner_fields`). `ck_ship_origin` admits `LOANER`, and the partial unique index
  `uq_ship_loaner_per_owner_and_type` on `(owner_id, ship_type_id) WHERE origin = 'LOANER'` backs
  one loaner of each type per member.
- **Origin.** `ShipOrigin#isChoice` excludes `LOANER`; `ShipOriginRules` refuses a write that sets
  it or leaves it.
- **Write guard.** `LoanerWriteRules`, beside `ShipOriginRules`, refuses with `400
  HANGAR_LOANER_WRITE_REFUSED` every write a loaner does not take: a name, an insurance, another
  type, an origin, and its deletion („Meine Schiffe", the admin member hangar and every caller of
  `ShipCommands`). The pledge data are written only by the hangar import, which never matches a
  loaner. Its location, fitted mark and unit stay writable under the ship's rules.
- **Bulk origin marks** (REQ-HANGAR-018) skip loaners and count them as skipped.
- **Marked for every caller.** `ShipDto.loaner` is `true` for a loaner wherever a ship is read; the
  peer redaction keeps it, since a loaner carries no pledge data or origin to withhold. A mission
  unit takes a loaner like a ship (REQ-MISSION-006, REQ-HANGAR-005).
- **Kept away where loaners are not shown.** The Exchange's ship feed never carries a loaner:
  `trg_ship_exchange_change`, the re-announcements of a ship type's ships, of a unit's ships and of
  a location's ships skip `LOANER` rows, and `ShipRepository#EXCHANGE_SHIPS` excludes them. A ship
  change set naming a loaner's id is `rejected / IS_LOANER`, and `lockOwnedById` and the
  mass-change guard's denominator (`countOwnedBy`) never see one (REQ-XCH-017). The hangar import
  never matches a loaner (REQ-HANGAR-015).

**Acceptance**

- [x] A new loaner has no name, insurance, pledge data or origin lock and is not fitted.
- [x] A name, an insurance, another type or an origin on a loaner, and its deletion, answer `400
  HANGAR_LOANER_WRITE_REFUSED`; its fitted mark stays writable.
- [x] The Exchange's ship reads, the change log and the guard's denominator see no loaner.
- [x] The unit-ship picker and the mission views mark a loaner, for a peer too.

**Enforced by:** `LoanerReconcileIntegrationTest`, `ExchangeShipWriteControllerTest`,
`ErrorModelShapeTest`, `MissionLoanerIntegrationTest`, `MissionPeerRedactorTest` · **Code:**
`hangar/api/ShipOrigin`, `hangar/api/ShipDto`, `hangar/internal/ShipOriginRules`,
`hangar/internal/LoanerWriteRules`, `hangar/api/LoanerWriteRefusedException`,
`hangar/api/ShipRepository`, `V465__loaner_ship_rows.sql` · **ADR:**
[ADR-0420](../adr/0420-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-036 — The reconciler keeps the loaners equal to the grant rule at every trigger

`LoanerHoldings`, internal to `hangar`, computes the held set of a set of members (`LoanerPlanner`)
and applies the difference to their loaner rows, synchronously in the transaction of the trigger.

- **A new loaner** is inserted with `INSERT … ON CONFLICT DO NOTHING` against the unique index at
  the member's „Meine Home Location" (REQ-PATCH-033), else without a location, and not fitted. Its
  unit is the one all its granting ships share (none when none of them has one); if they differ,
  the member's only stampable unit; else none (REQ-ORG-004).
- **A loaner no longer held** is deleted through `HangarShipRemoval`, which releases its mission
  units with the gap notice of REQ-HANGAR-006 and the cause `LOANER_ENDED`. A loaner that returns
  starts afresh.
- **Member triggers**, each reconciling the member it writes: a create, retype or delete in „Meine
  Schiffe" and the admin member hangar and „Hangar leeren" (`SHIP_WRITE`), the hangar import
  (`IMPORT`), an Exchange ship change set and its undo (`EXCHANGE`, once per batch). The account
  erasure deletes the member's loaners with the ships (`ERASURE`, counted, no reconcile).
- **Catalogue triggers**, each reconciling every member who holds a loaner or a ship of a type that
  grants one: a concept mark moved by the P4K import or by a P4K review attaching a GUID
  (`CONCEPT_MARK`), a concept-ship override (`OVERRIDE`), a revision applied automatically, past
  the threshold or by a rollback (`REVISION`), a mapping edit (`MAPPING`), a pair override
  (`PAIR_OVERRIDE`, REQ-HANGAR-038) and a ship-type merge (`SHIP_TYPE_MERGE`, REQ-HANGAR-041). The
  catalogue announces each trigger once at its end through the `@ObserverSpi`
  `LoanerGrantsObserver`, after its `ShipTypeStatusObserver`s (`CatalogueTriggerEffects`).
- **The account merge** reconciles the surviving account once the ships moved (`ACCOUNT_MERGE`,
  REQ-HANGAR-041).
- **The daily repair run** (`REPAIR`), a safety net: the scheduled job `loaner_reconcile`
  (`LoanerRepairTask`, daily at 03:30 UTC, `app.hangar.loaner-reconcile.cron`, switched off with
  `app.hangar.loaner-reconcile.enabled=false`) reconciles every member who holds a loaner or a ship
  of a type that grants one; no other member's loaners can differ from the grant rule. It takes
  them member by member, each in a transaction of its own under the member-side locks below, so
  it never holds the loaner-grants lock for longer than one member. Any loaner it adds or removes
  is a difference no trigger reconciled, hence a defect: it is repaired, audited as the system
  actor with `trigger=REPAIR`, counted and alerted (REQ-OBS-011). A removed assigned loaner leaves
  its unit with `LOANER_ENDED` as every removal does; the member gets no catalogue notice. A member
  whose repair fails is skipped and logged, and the run fails after the others.
- **Locks.** Two advisory levels come before any ship row: the global loaner-grants lock (`LOAN`),
  taken exclusively by every catalogue trigger and in shared mode by every member-side write above,
  then the per-member loaner locks (`LNRM`), in ascending key order, the member's id hashed into
  the key. A member-side write takes both at its start and waits, so a ship added or retyped while
  a concept mark is set reads the mark as the trigger commits it; the account erasure and the
  account merge take them before the account rows (`PreparedUserErasureParticipant`,
  `PreparedUserReassignmentParticipant`). An edit of a loaner's location, fitted mark or unit takes
  neither. A catalogue trigger takes no member lock; the P4K import takes the global lock at its
  end, after its GUID writes, and reads the marks fresh, unless a ship-type merge of the run took it
  earlier (REQ-HANGAR-041).
- **Audit.** One `HANGAR_LOANERS_RECONCILED` per member and reconcile that changed something,
  target the member, no subject, details `trigger`, `added` and `removed` (ship-type ids) and
  `detachedUnits`; the actor is whoever started the trigger, `system` for an automatic revision
  and for the repair run.
  The causing catalogue event (`CATALOGUE_P4K_APPLIED`, `CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED`,
  `CATALOGUE_LOANER_REVISION_APPLIED`, the `CATALOGUE_LOANER_TEXT_*` events of a mapping write,
  `CATALOGUE_LOANER_PAIR_OVERRIDE_SET` and `_CLEARED`, `CATALOGUE_SHIP_TYPE_MERGED`) carries the
  totals `members`, `loanersAdded` and `loanersRemoved`; every text of one confirmation by
  selection carries the totals of its one reconcile. The trigger's outcome also counts the mission
  units the removed loaners left, which the administrator's toast names (REQ-HANGAR-040).
- **Notice.** Each member a catalogue trigger touched hears once, with `HANGAR_CHANGED_BY_CATALOGUE`
  naming the loaners added and removed beside the types now concept ships or flight ready
  (REQ-HANGAR-030). The first applied revision tells every member holding concept ships their new
  loaners. A member's own write, an Exchange write and an administrator's write send no such
  notice. Every trigger but the hangar import tells a member who newly holds loaner types of which
  they own import-locked ships without a pledge id, probably former loaners, with
  `HANGAR_POSSIBLE_FORMER_LOANERS` (REQ-HANGAR-043); the import lists them in its result
  (REQ-HANGAR-015).
- **Monitoring.** `basetool_loaner_changes_total{trigger,change}` counts every loaner added or
  removed; the alert `LoanerMassRemoval` fires when catalogue triggers remove more than 20 loaners
  within an hour. `basetool_loaner_repairs_total{change}` counts what the repair run repaired, and
  `LoanerDriftRepaired` fires on any repair; the run joins `ScheduledJobStale` (REQ-OBS-011).
- **Live update.** Every member whose loaners changed gets a refresh of `hangar:{member}` after the
  commit, and the units of the added and the ended loaners a refresh of their overviews, with
  `hangar-units` once per transaction (REQ-FE-001, REQ-HANGAR-013).

**Acceptance**

- [x] The first revision gives a member's loaners at the home location, tells the member once and
  records the reconcile and the revision's totals.
- [x] A member's create, retype and „Hangar leeren" bring the loaners in line without a catalogue
  notice; the summary counts the own ships only.
- [x] A mapping edit that ends an assigned loaner releases its unit with `LOANER_ENDED` and tells
  the member.
- [x] A P4K GUID arriving on a matrix-marked type ends its loaners with the cause `P4K`; one leaving
  brings them back.
- [x] A member-side write waits while a catalogue trigger holds the loaner-grants lock.
- [x] The repair run gives a drifted member a missing loaner and ends a stray one, releasing its
  unit with `LOANER_ENDED`, as the system actor with `trigger=REPAIR`, counted as repairs and as
  changes of the trigger `repair`, without a catalogue notice.
- [x] The repair run writes, counts and notifies nothing for a member whose loaners match.
- [x] A member whose repair fails is skipped; the others are repaired and counted, then the run
  fails.
- [x] The run records as `loaner_reconcile` with the members it checked as items and publishes its
  enabled gauge; `ScheduledJobStale` and `LoanerDriftRepaired` fire and stay silent as stated.

**Enforced by:** `LoanerReconcileIntegrationTest`, `LoanerRepairRunIntegrationTest`,
`LoanerRepairRunTest`, `LoanerRepairTaskTest`, `P4kConceptMarksIntegrationTest`,
`LoanerLocksIntegrationTest`, `LoanerMatrixApplyIntegrationTest`,
`ShipTypeConceptOverrideServiceTest`, `HangarChangedByCatalogueNoticeWordingTest`,
`ShipLeftMissionNoticeWordingTest`, `tests/loaner_mass_removal_test.yml`,
`tests/loaner_drift_repaired_test.yml`, `tests/scheduled_job_stale_loaner_reconcile_test.yml` ·
**Code:** `hangar/internal/LoanerHoldings`, `hangar/internal/LoanerPlanner`,
`hangar/internal/LoanerLocks`, `hangar/internal/MemberLoaners`,
`hangar/internal/HangarCatalogueLoaners`, `hangar/internal/LoanerRepairRun`,
`hangar/internal/LoanerRepairTask`, `hangar/internal/LoanerMetrics`,
`catalogue/api/LoanerGrantsObserver`, `catalogue/internal/CatalogueTriggerEffects`,
`catalogue/internal/P4kConceptMarks` · **ADR:**
[ADR-0420](../adr/0420-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-037 — A waiting revision shows what applying it would do to the loaners

The waiting revision's frame on the tab „Revisionen" of „Loaner-Matrix" (REQ-HANGAR-033) gains the
line „Wirkung": the reconciler's computation evaluated against the candidate revision under the
current mappings, concept-ship overrides and pair overrides (`LoanerImpactPreview`,
`LoanerRevisionImpacts`), compared with the current loaners. It shows the members touched, the
loaners added and removed, and how many of the removed ones a mission unit carries. It is computed
whenever the tab is read, stores and writes nothing, and is labelled with the time it was
computed; the audit details of the apply carry the actual counts. The danger confirmation of a
rollback shows the same dry run against the revision it puts in force again (REQ-HANGAR-039).

**Acceptance**

- [x] The dry run of a waiting revision equals the totals its apply records.
- [x] The dry run writes nothing.

**Enforced by:** `LoanerReconcileIntegrationTest`, `AdminLoanerMatrixPageControllerMvcTest` ·
**Code:** `catalogue/api/LoanerImpactPreview`, `hangar/internal/HangarLoanerPreview`,
`catalogue/internal/loaner/LoanerMatrixOverviewService`,
`frontend/.../templates/catalogue/fragments/loaner-revisions.html` · **ADR:**
[ADR-0420](../adr/0420-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-041 — A merge carries the loaners over, and a duplicate goes

The account merge (REQ-SEC-046) and the ship-type merge (REQ-DATA-042) carry a loaner over with
its location, fitted mark, unit and mission assignment. Where a merge would leave one member two
loaners of one type, which the partial unique index refuses, the loaner the member already holds
stays and the one the merge moves goes, before any row moves: it leaves its mission units with the
gap notice of REQ-HANGAR-006 and the cause `LOANER_ENDED`, and is recorded and counted as every
loaner the reconciler removes (`LoanerMerges`, `LoanerHoldings#dropDuplicates`). The hide marks
follow the merges with the slice that brings them.

- **Account merge.** `HangarUserReassignment` is a `PreparedUserReassignmentParticipant`: it
  takes the loaner-grants lock shared and both accounts' loaner locks before the merge locks the
  account rows. Before the ships move it drops the source's loaners of the types the target holds;
  the source's other loaners move with its ships. The target is reconciled afterwards
  (`ACCOUNT_MERGE`). A dropped duplicate is in `HANGAR_LOANERS_RECONCILED` against the source
  account, whose row it was, with `trigger=ACCOUNT_MERGE`; `USER_MERGED` counts the own ships moved
  under `ship.owner_id` and the loaners moved and dropped under `ship.owner_id.loaners` and
  `ship.owner_id.loaners.dropped`.
- **Ship-type merge.** The merge is a catalogue trigger: `ShipTypeMergeService` takes the
  loaner-grants lock exclusively before it locks a ship-type row, so a P4K import that merges twins
  holds it from its first merge on. `HangarShipTypeReferences` drops the merged type's loaners whose
  member already holds one of the survivor and moves the rest onto the survivor, each in
  `HANGAR_SHIP_CATALOGUE_REASSIGNED` with `loaner=true`; a dropped one is in
  `HANGAR_LOANERS_RECONCILED` with `trigger=SHIP_TYPE_MERGE` and the merged type in `removed`.
  Once every module moved its references, the revision in force is read through the moved mappings
  (`LoanerMatrixApplications#shipTypesMerged`): the survivor takes the merged type's share of the
  concept mark (`loaner_matrix_grants`, REQ-HANGAR-032), a mark that moves is recorded with the
  cause `MATRIX` and moves the survivor's ships as REQ-P4K-081 does, and every affected member is
  reconciled (`SHIP_TYPE_MERGE`) and told once (REQ-HANGAR-030). `CATALOGUE_SHIP_TYPE_MERGED`
  carries the totals `members`, `loanersAdded` and `loanersRemoved` of that reconcile.
- **Monitoring.** Both count in `basetool_loaner_changes_total` (`ship_type_merge`,
  `account_merge`); `LoanerMassRemoval` counts the ship-type merge among the catalogue triggers and
  leaves the account merge out (REQ-OBS-011).

**Acceptance**

- [x] An account merge moves a loaner only the source held with its state and assignment, keeps the
  target's of a type both held and drops the source's, with the gap notice when it was assigned;
  the target is reconciled afterwards.
- [x] `USER_MERGED` counts the loaners moved and dropped, and the dropped one is in
  `HANGAR_LOANERS_RECONCILED` with `trigger=ACCOUNT_MERGE`.
- [x] A ship-type merge moves a loaner of the merged type onto the survivor with its state and
  assignment, and drops it where the member holds one of the survivor, with the gap notice when it
  was assigned.
- [x] A merged granting type hands its matrix mark to the survivor, whose holders then hold its
  loaners.
- [x] Both merges take the loaner locks before any ship row.

**Enforced by:** `LoanerAccountMergeIntegrationTest`, `ShipTypeMergeLoanersIntegrationTest`,
`tests/loaner_mass_removal_test.yml` · **Code:** `hangar/internal/LoanerMerges`,
`hangar/internal/HangarUserReassignment`, `hangar/internal/HangarShipTypeReferences`,
`hangar/internal/LoanerHoldings`, `catalogue/internal/ShipTypeMergeService`,
`catalogue/internal/loaner/LoanerMatrixApplications`,
`catalogue/internal/loaner/LoanerMatrixMarks` · **ADR:**
[ADR-0420](../adr/0420-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-042 — A loaner shows in „Meine Schiffe" and the admin member hangar

„Meine Schiffe" (REQ-HANGAR-002) and the admin member hangar (REQ-HANGAR-011) list each held loaner
as an entry of its own, in one server-side page with the member's ships.

- **Row.** The type as title and the chip „Loaner" (`chip--info`) where a ship carries its origin
  chip. The sub line „Loaner für Hull D, Hull E" names every distinct type among the member's ships
  that grant it, never a ship's name; from three types on it reads „Loaner für Hull D, Hull E +1"
  with the full list in its tooltip. Insurance „–"; location, status and unit as for a ship. Row
  actions „Einheit ändern" and edit; no delete.
- **Granting ship.** Its row gains the line „→ Loaner: Idris-P · MPUV Cargo" below its chips, in the
  info tint. With a concept type chosen, the ship dialog's hint of REQ-HANGAR-002 adds „Gewährt
  Loaner: …" (`GET /api/v1/hangar/loaner-grants`).
- **Relation.** The tag and the granting line are computed per page and never stored, from two batch
  reads: the ship types of the member's hangar and `LoanerGrants` for its concept ship types
  (`HangarLoanerLinks`, carried as `ShipDto.loanerLinks`). A granting pair whose loaner the member
  does not hold is left out.
- **Order.** By the type in the fixed order of REQ-HANGAR-002, a type's loaner after the member's
  own ships of that type; the admin member hangar lists in the same order.
- **Toolbar.** The search matches a loaner by its own type and manufacturer name. The filter
  „Alle · Schiffe · Loaner" (`kind=SHIP|LOANER`) narrows the list and its count; its two segments
  show their counts under the other filters. The origin filter and the unknown-origin hint
  (REQ-HANGAR-017) leave loaners out; the fitted segment includes them. The tab count, the
  readiness counter „n von m einsatzbereit" and the summary of REQ-HANGAR-016 count a loaner as a
  ship (fitted when its mark is set) and follow neither the fitted segment nor the kind filter.
- **Dialog „Loaner bearbeiten".** The facts Typ and „Loaner für" (every granting type), the
  location and the fitted switch, a hint that the system grants it while the member holds a
  granting ship and that it has no name, insurance or origin; foot „Speichern", no delete. It writes
  `PUT /api/v1/hangar/loaners/{id}` (admin: `/admin/users/{userId}/loaners/{loanerId}`) with
  `locationId`, `fitted` and the required `version` (`HangarLoanerService`): a stale version is a
  `409`, another member's loaner a `403`, an id that names no loaner a `404`. Every other write a
  loaner does not take stays refused (REQ-HANGAR-035).
- **Unit.** „Einheit ändern", single and bulk, under REQ-HANGAR-009 / -010 with the loaner's own
  counter: a unit outside the member's stampable units is a `400`, another member's loaner a `403`.
  The dialog's bulk message counts the loaners of the selection, and its hint says that a loaner
  keeps its unit when the granting ship changes units.
- **Bulk and whole-hangar actions.** Loaners are selectable. The two origin marks skip them and
  count them as skipped (REQ-HANGAR-018); the officer's fitted reset clears and counts them like
  ships (REQ-HANGAR-007); „Home-Location für alle setzen" sets their location; the patch change
  relocates them with the ships under its relocation lock and counts them apart (REQ-PATCH-023 /
  -025); „Hangar leeren" deletes the ships and the loaners leave with them (REQ-HANGAR-036).
- **Admin member hangar.** The same rows, actions and dialog under the admin chrome, with the info
  line that the member is told of every change; every success toast adds „Das Mitglied wird
  benachrichtigt." The member hears each edit and unit change in the loaner wording of
  REQ-HANGAR-008.
- **Audit.** The loaner's edit and unit change record `HANGAR_SHIP_UPDATED` and
  `HANGAR_SHIP_ORG_UNIT_CHANGED` with the detail `loaner=true`, the subject the loaner's row labelled
  by its type; a bulk unit change's `HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED` carries `loaners=n` when
  the selection held loaners.
- **Live update.** The writing page swaps its list in place and tells the member's other open
  hangar pages and the admin member hangar through `hangar:{member}`; the reconciler's changes,
  those of the catalogue included, reach the same room (REQ-HANGAR-036, REQ-FE-001 / -010).

**Acceptance**

- [x] A loaner follows the own ships of its type, names its granting types (two, then „+n"), and a
  granting ship names its loaners; the filter, the search and the origin filter treat loaners as
  above.
- [x] The member and an admin change a loaner's location and fitted mark; the edit is audited with
  `loaner=true`, a stale version answers `409`, another member's loaner `403`, a ship `404`; the
  admin's edit tells the member in the loaner wording.
- [x] A loaner changes its own unit, single and in bulk, audited as a loaner; a foreign unit is a
  `400`.
- [x] The readiness counts a loaner; the officer's reset clears and counts it; the home location
  for all and the patch relocation move it.
- [x] Both pages render the row, the tag, the granting line, the filter with its counts and the
  dialog, and send the loaner edit to their own backend path.

**Enforced by:** `HangarLoanerEntriesIntegrationTest`, `ShipRepositoryPersonalHangarTest`,
`HangarLoanerPagesTest`, `LoanerChangedByAdminNoticeWordingTest`, `HangarListFilterTest`,
`HangarBackendClientTest` · **Code:** `hangar/internal/HangarLoanerLinks`,
`hangar/internal/HangarLoanerService`, `hangar/internal/LoanerAuditMarks`,
`hangar/web/HangarLoanerController`, `hangar/api/ShipRepository#findByOwnerIdFiltered`,
`frontend/.../hangar/web/HangarLoanerProxyController`,
`frontend/.../templates/hangar/fragments/loaner.html`, `frontend/.../js/hangar/loaner-dialog.js` ·
**ADR:** [ADR-0420](../adr/0420-loaners-are-system-managed-ship-rows.md)
