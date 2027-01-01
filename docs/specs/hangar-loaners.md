> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.
> **Owner area:** HANGAR · **Related ADRs:** [ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md), [ADR-0420](../adr/0420-a-concept-ship-may-be-held-but-never-flown.md), [ADR-0419](../adr/0419-the-rsi-loaner-article-is-the-only-loaner-source.md)

# Loaners — the member side

## Context & goal

RSI lends the holder of a ship that is not flight ready the ships its loaner matrix names. The
catalogue side ([`hangar-loaner-matrix.md`](hangar-loaner-matrix.md)) reads the matrix, keeps its
revisions, resolves its texts and applies a revision as a whole; it offers the narrow read
`LoanerGrants` (REQ-HANGAR-032). This spec is the member side: which loaners a member holds, the
rows the system keeps for them, the reconciler that keeps the rows equal to the grant rule at every
trigger, the dry run of a pending revision, the loaners through the account and
ship-type merges, the loaner entry of „Meine Schiffe" and the admin member hangar
(REQ-HANGAR-042), and the hide marks that take a loaner out of every count and offer
(REQ-HANGAR-044). The other surfaces that show and use loaners keep their rules in their own
specs: the unit overview ([`hangar-squadron-overview.md`](hangar-squadron-overview.md),
REQ-HANGAR-001, REQ-HANGAR-003), the mission units
([`mission-detail-tabs.md`](mission-detail-tabs.md), REQ-MISSION-006), the hangar import's
possible loaners ([`personal-hangar-overview.md`](personal-hangar-overview.md), REQ-HANGAR-015)
and the Exchange's loaner routes ([`external-exchange.md`](external-exchange.md),
REQ-XCH-058…060).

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
**ADR:** [ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)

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
- **Marked for every caller.** `loaner` is `true` for a loaner wherever a ship is read, in the
  hangar's `ShipDto` and in a mission's `MissionShipDto` (REQ-SEC-040). A mission unit takes a
  loaner like a ship (REQ-MISSION-006, REQ-HANGAR-005).
- **Kept away where loaners are not shown.** The Exchange's ship feed never carries a loaner:
  `trg_ship_exchange_change`, the re-announcements of a ship type's ships, of a unit's ships and of
  a location's ships skip `LOANER` rows, and `ShipRepository#EXCHANGE_SHIPS` excludes them. A ship
  change set naming a loaner's id is `rejected / IS_LOANER`, and `lockOwnedById` and the
  mass-change guard's denominator (`countOwnedBy`) never see one (REQ-XCH-017). The hangar import
  never matches a loaner (REQ-HANGAR-015).
- **Loadouts** (specified, not implemented). A loaner carries loadouts like a ship
  ([`hangar-loadouts.md`](hangar-loadouts.md), REQ-LOADOUT-014); the write guard does not refuse them.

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
[ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-036 — The reconciler keeps the loaners equal to the grant rule at every trigger

`LoanerHoldings`, internal to `hangar`, computes the held set of a set of members (`LoanerPlanner`)
and applies the difference to their loaner rows, synchronously in the transaction of the trigger.

- **A new loaner** is inserted with `INSERT … ON CONFLICT DO NOTHING` against the unique index at
  the member's „Meine Home Location" (REQ-PATCH-033), else without a location, and not fitted. Its
  unit is the one all its granting ships share (none when none of them has one); if they differ,
  the member's only stampable unit; else none (REQ-ORG-004).
- **A loaner no longer held** is deleted through `HangarShipRemoval`, which releases its mission
  units with the gap notice of REQ-HANGAR-006 and the cause `LOANER_ENDED`. A loaner that returns
  starts afresh. Its loadouts and their notes go with it (REQ-LOADOUT-019).
- **Granting types.** Every loaner row keeps the distinct types of the member's own ships that
  grant it (`ship.loaner_granting_types`), written with a new loaner. At every trigger the planner
  compares the stored types of each loaner it keeps with the ones it computes, and the reconciler
  rewrites those that differ, outside the row `version`; the rewrite brings the loaner into the
  exchange's loaner feed (REQ-XCH-058). The repair run rewrites stale ones too, without counting
  them as repairs.
- **Member triggers**, each reconciling the member it writes: a create, retype or delete in „Meine
  Schiffe" and the admin member hangar and „Hangar leeren" (`SHIP_WRITE`), the hangar import
  (`IMPORT`), an Exchange ship change set (`EXCHANGE`, once per batch) and the
  undo of a client's ship writes (`EXCHANGE_UNDO`, an administrator's bulk undo
  `EXCHANGE_BULK_UNDO`, once per member and undo), and a patch
  change that wipes in-game ships, once for every owner of a wiped ship (`PATCH_CHANGE`,
  REQ-PATCH-015). The account erasure deletes the member's loaners with the ships (`ERASURE`,
  counted, no reconcile).
- **Catalogue triggers**, each reconciling the members who own a ship (no loaner) of a type it
  regranted, a concept type whose loaners differ or that became or stopped being a concept ship
  (REQ-HANGAR-013), or of a type whose concept mark it moved, and nobody when there is none; no
  other member's loaners can change with it. A ship-type merge moves ships between types, which the
  comparison of grants cannot see, so it reconciles every member who holds a loaner or a ship of a
  type that grants one (REQ-HANGAR-041). The triggers: a concept mark moved by the P4K import,
  settled after the import's commit (below), or
  by a P4K review attaching a GUID (`CONCEPT_MARK`), a concept-ship override (`OVERRIDE`), a
  revision applied automatically, past
  the threshold or by a rollback (`REVISION`), a mapping edit (`MAPPING`), a pair override
  (`PAIR_OVERRIDE`, REQ-HANGAR-038) and a ship-type merge (`SHIP_TYPE_MERGE`, REQ-HANGAR-041). The
  catalogue announces each trigger once at its end through the `@ObserverSpi`
  `LoanerGrantsObserver`, after its `ShipTypeStatusObserver`s (`CatalogueTriggerEffects`).
- **The P4K import settles after its commit** (ADR-0421 amendment 1). Its own transaction notes
  every type whose concept mark its GUIDs moved in `p4k_concept_mark_pending`, with the state
  before the earliest unsettled import, and reconciles nothing. Right after its commit, still under
  the `SyncCoordinator` lock, a follow-up transaction (`P4kLoanerSettlement`) takes the
  loaner-grants lock, moves the pending marks with their consequences (REQ-P4K-081), reconciles
  from the committed state the owners of the types the import regranted since the grants read
  right before it, also when no mark moved, since the import's GUIDs decide which types are lent,
  and records `CATALOGUE_P4K_LOANERS_SETTLED`. A failed
  follow-up leaves the committed import and its pending marks as they are: it is logged, counted
  (`basetool_p4k_loaner_settlements_total{source="apply",outcome="failed"}`) and alerted, and the
  daily repair run settles the pending marks.
- **The account merge** reconciles the surviving account once the ships moved (`ACCOUNT_MERGE`,
  REQ-HANGAR-041).
- **The daily repair run** (`REPAIR`), a safety net: the scheduled job `loaner_reconcile`
  (`LoanerRepairTask`, daily at 03:30 UTC, `app.hangar.loaner-reconcile.cron`, switched off with
  `app.hangar.loaner-reconcile.enabled=false`) first settles the concept marks a P4K import left
  pending (above), counted as `source="repair"`, then reconciles every member who holds a loaner
  or a ship of a type that grants one; no other member's loaners can differ from the grant rule. It
  takes them member by member, each in a transaction of its own under the member-side locks below,
  waiting for a catalogue trigger as long as it runs, so it never holds the loaner-grants lock for
  longer than one member. Any loaner it adds or removes is a difference no trigger reconciled,
  hence a defect: it is repaired, audited as the system actor with `trigger=REPAIR`, counted and
  alerted (REQ-OBS-011). A removed assigned loaner leaves
  its unit with `LOANER_ENDED` as every removal does; the member gets no catalogue notice. A member
  whose repair fails, or a settlement of the pending marks that fails, is skipped and logged, and
  the run fails after the others. A member whose loaners it repairs also refreshes the overview of
  every unit holding a concept ship of theirs (REQ-HANGAR-013): the run cannot tell what left the
  loaners stale, a failed settlement of an import that moved no mark and so left nothing pending
  included, so it names every unit whose box „Nicht flugbereit" names the member's grants.
- **Locks.** Two advisory levels come before any ship row: the global loaner-grants lock (`LOAN`),
  taken exclusively by every catalogue trigger and in shared mode by every member-side write above,
  then the per-member loaner locks (`LNRM`), in ascending key order, the member's id hashed into
  the key. A member-side write takes both at its start, so a ship added or retyped while a concept
  mark is set reads the mark as the trigger commits it; the account erasure and the account merge
  take them before any row, the missions' and the accounts' included (`HangarUserErasureLock`,
  `HangarUserReassignment`; REQ-SEC-046). A write on „Meine Schiffe" or in a member's hangar, an
  Exchange change set and a member's own undo wait for both locks together at most 1.5 s, under a
  transaction-local `lock_timeout` they then put back (`LoanerLocks`, `LockWaitBound`), and are
  otherwise refused with `409 HANGAR_LOANERS_BUSY`: nothing is written, the page shows „Betroffene
  Schiffe oder Loaner sind gerade durch eine andere Änderung gesperrt …" after an in-place write
  and, as `error.hangar.loanersBusy`, in the form fallbacks of „Meine Schiffe"
  (`HangarFailureToasts`), and an Exchange client gets the same code.

  A write that locks ships without a loaner lock waits at most 1.5 s for each of them, not
  for all together, and is refused with the same code and message (`ShipLockWait`): the assignment
  of a ship to a mission unit, every write of a loadout, an Exchange loadout change set, the bulk changes of a hangar, a ship's
  change of unit, the edit of a loaner, the home location of all ships, the home-location choice
  after a patch change (REQ-PATCH-025) and the reset of the fitted marks. The choice first waits at
  most 1.5 s for the patch-change history and is refused there with `409 PESSIMISTIC_LOCK`
  (REQ-PATCH-064).

  The account erasure, the account merge, a patch change and the administrator's bulk undo have
  this bound for the grants lock alone and wait for another write of the member up to the general
  lock timeout (REQ-DATA-009), a patch change up to 20 s, the bulk undo 1.5 s, after which it tries the
  member again (REQ-XCH-034). The daily repair run waits for the grants
  lock up to the general lock timeout. A member the run could not repair fails the run, and the next
  one tries again. A patch change takes both for all members whose ships it wipes or
  whose active loadouts it clears, before its first ship (REQ-PATCH-065).
  An edit of a loaner's location, fitted mark or unit takes neither. A catalogue trigger takes no
  member lock and holds the grants lock exclusively for its own transaction: a revision, a mapping
  edit, a pair or concept-ship override, a ship-type merge and a P4K review attaching a GUID from
  their start, before their first ship-type write, to their commit, and the P4K import's settlement
  for its one short transaction after the import's commit. The P4K import's own transaction takes
  no grants lock, so a member-side write never waits for it, unless the run merges ship-type twins:
  then it takes the lock before its first ship-type write and holds it to its commit
  (REQ-HANGAR-041). A concept-ship override during an import waits only for a ship-type row the
  import wrote, and the import never waits for the lock, so the two never wait for each other.
- **Audit.** One `HANGAR_LOANERS_RECONCILED` per member and reconcile that changed something,
  target the member, no subject, details `trigger`, `added` and `removed` (ship-type ids) and
  `detachedUnits`; the actor is whoever started the trigger, `system` for an automatic revision
  and for the repair run.
  The causing catalogue event (`CATALOGUE_P4K_LOANERS_SETTLED` for the P4K import, whose
  `CATALOGUE_P4K_APPLIED` carries `conceptMarksPending` instead,
  `CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED`,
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
  `basetool_loaner_grants_wait_seconds{outcome}` times every bounded wait for the loaner locks,
  `acquired` or `refused`, `basetool_ship_lock_refusals_total` counts the writes refused behind a
  ship without a loaner lock, and `LoanerWritesRefused` fires on more than 5 refusals of both
  together within 15 minutes; `basetool_p4k_loaner_settlements_total{source,outcome}` counts the P4K import's
  settlements, and `P4kLoanerSettlementMissed` fires on a failed one or one the repair run had to
  make up for (REQ-OBS-022).
- **Live update.** Every member whose loaners changed, a rewrite of a kept loaner's granting types
  included, gets a refresh of `hangar:{member}` after the commit, and the units of the added and the
  ended loaners a refresh of their overviews, with `hangar-units` once per transaction (REQ-FE-001,
  REQ-HANGAR-013); a member the repair run repaired refreshes the units of their concept ships as
  well.

**Acceptance**

- [x] The first revision gives a member's loaners at the home location, tells the member once and
  records the reconcile and the revision's totals.
- [x] A member's create, retype and „Hangar leeren" bring the loaners in line without a catalogue
  notice; the summary counts the own ships only.
- [x] A mapping edit that ends an assigned loaner releases its unit with `LOANER_ENDED` and tells
  the member.
- [x] A catalogue trigger reconciles only the owners of the types it regranted or whose concept mark
  it moved: one that changes one concept type's loaners leaves a member who owns no ship of it
  alone, even with a drifted loaner, and one that changes none reconciles nobody; a ship-type merge
  reconciles every member who holds a loaner or a granting ship.
- [x] A P4K GUID arriving on a matrix-marked type ends its loaners with the cause `P4K`; one leaving
  brings them back.
- [x] A member's own write waits while a catalogue trigger holds the loaner-grants lock or another
  write the member's lock, at most 1.5 s for both together: past it the write is refused with
  `HANGAR_LOANERS_BUSY`, keeps its own `lock_timeout` otherwise, and every wait is timed; the repair
  run waits past the bound for the trigger, a patch change for the member's write.
- [x] A ship added while a patch change holds its owner's lock is refused and does not exist
  afterwards.
- [x] A unit with a ship, a shared loadout taken over, a loadout shared or its share ended, the home
  location, the home-location choice after a patch change, a ship's change of unit, the edit of a
  loaner, a bulk change and the reset of the fitted marks are refused with the same code while
  another write holds the ship, counted, and nothing of them is stored later.
- [x] A busy refusal shows its own message after an in-place write and in the form fallbacks of
  „Meine Schiffe" for add, edit and delete.
- [x] A member-side write runs beside a running P4K import; a concept-ship override during it waits
  only for the ship-type row the import wrote.
- [x] The settlement after the import's commit moves the marks the import noted and ends or grants
  the loaners, records `CATALOGUE_P4K_LOANERS_SETTLED` and counts itself; it waits for a trigger
  holding the grants lock. An import notes only the marks its GUIDs moved and reconciles nothing,
  and a mark flipped twice before a settlement settles to nothing.
- [x] A failed settlement leaves the committed import and its pending marks as they are and is
  counted; the repair run settles them first, and a failed settlement there fails the run after the
  members are repaired.
- [x] An import that merges ship-type twins takes the grants lock before its first ship-type write;
  one without twins and a preview take none.
- [x] `P4kLoanerSettlementMissed` and `LoanerWritesRefused` fire and stay silent as stated.
- [x] The repair run gives a drifted member a missing loaner and ends a stray one, releasing its
  unit with `LOANER_ENDED`, as the system actor with `trigger=REPAIR`, counted as repairs and as
  changes of the trigger `repair`, without a catalogue notice.
- [x] The repair run writes, counts and notifies nothing for a member whose loaners match.
- [x] After a failed settlement of an import that moved no mark, the repair run refreshes the unit
  of every concept ship of a member whose loaners it repairs, beyond the units of the loaners it
  adds and ends; a member whose loaners match refreshes none.
- [x] A member whose repair fails is skipped; the others are repaired and counted, then the run
  fails.
- [x] The run records as `loaner_reconcile` with the members it checked as items and publishes its
  enabled gauge; `ScheduledJobStale` and `LoanerDriftRepaired` fire and stay silent as stated.
- [x] A new loaner keeps its granting types; a ship write or a mapping edit that changes a kept
  loaner's granting types rewrites them and brings only that loaner into the loaner feed; a second
  ship of a type already granting changes nothing.

**Enforced by:** `LoanerReconcileIntegrationTest`, `CatalogueTriggerReconcileScopeIntegrationTest`,
`HangarCatalogueLoanersTest`, `LoanerRepairRunIntegrationTest`,
`LoanerRepairRunTest`, `LoanerRepairTaskTest`, `LoanerUnitOverviewLiveSyncIntegrationTest`,
`HangarLoanerGrantsLiveSyncTest`, `P4kConceptMarksIntegrationTest`,
`P4kConceptMarksLockOrderIntegrationTest`, `P4kLoanerSettlementIntegrationTest`,
`P4kShipTwinsLockTest`, `P4kImportJobRunnerTest`, `DomainProblemContractTest`,
`GlobalExceptionHandlerTest`, `HangarWriteAjaxControllerTest`,
`LoanerLocksIntegrationTest`, `LoanerMatrixApplyIntegrationTest`,
`ShipTypeConceptOverrideServiceTest`, `HangarChangedByCatalogueNoticeWordingTest`,
`ShipLeftMissionNoticeWordingTest`, `tests/loaner_mass_removal_test.yml`,
`tests/loaner_drift_repaired_test.yml`, `tests/scheduled_job_stale_loaner_reconcile_test.yml`,
`tests/p4k_loaner_settlement_missed_test.yml`, `tests/loaner_writes_refused_test.yml` ·
**Code:** `hangar/internal/LoanerHoldings`, `hangar/internal/LoanerPlanner`,
`hangar/internal/LoanerLocks`, `hangar/internal/MemberLoaners`,
`hangar/api/ShipsBusyException`, `hangar/internal/HangarCatalogueLoaners`,
`hangar/internal/LoanerRepairRun`, `hangar/internal/LoanerRepairTask`,
`hangar/internal/HangarLoanerGrantsLiveSync`,
`hangar/internal/LoanerMetrics`, `catalogue/api/LoanerGrantsObserver`,
`catalogue/api/PendingConceptMarks`, `catalogue/internal/CatalogueTriggerEffects`,
`catalogue/internal/P4kConceptMarks`, `catalogue/internal/P4kLoanerSettlement`,
`V476__p4k_concept_mark_pending.sql`, `frontend/.../hangar/web/HangarFailureToasts` · **ADR:**
[ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)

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
[ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-041 — A merge carries the loaners over, and a duplicate goes

The account merge (REQ-SEC-046) and the ship-type merge (REQ-DATA-042) carry a loaner over with
its location, fitted mark, unit and mission assignment. Where a merge would leave one member two
loaners of one type, which the partial unique index refuses, the loaner the member already holds
stays and the one the merge moves goes, before any row moves: it leaves its mission units with the
gap notice of REQ-HANGAR-006 and the cause `LOANER_ENDED`, and is recorded and counted as every
loaner the reconciler removes (`LoanerMerges`, `LoanerHoldings#dropDuplicates`). The hide marks
follow the merges by the same rule (REQ-HANGAR-044). A loaner carried over keeps its loadouts and
their active mark; a dropped one takes its loadouts with it (REQ-LOADOUT-019, REQ-LOADOUT-021).

- **Account merge.** `HangarUserReassignment` is a `PreparedUserReassignmentParticipant`: it
  takes the loaner-grants lock shared, both accounts' loaner locks and then their ships before the
  merge locks a mission or an account row. Before the ships move it drops the source's loaners of
  the types the target holds;
  the source's other loaners move with its ships. The merge moves the source's unit
  responsibilities only later (`MissionUserReassignment`), so a dropped loaner leaves its units
  through `ShipLeavesMissionsObserver#shipsLeave` with the merge's `AccountMerge`: a unit the source
  is responsible for addresses its gap notice to the target, any other unit to its responsible
  member as before, and the mission leadership is told as always. The target is reconciled
  afterwards (`ACCOUNT_MERGE`). A dropped duplicate is in `HANGAR_LOANERS_RECONCILED` against the source
  account, whose row it was, with `trigger=ACCOUNT_MERGE`; `USER_MERGED` counts the own ships moved
  under `ship.owner_id` and the loaners moved and dropped under `ship.owner_id.loaners` and
  `ship.owner_id.loaners.dropped`. When ships or loaners moved, the merge announces `ships` after
  its commit, once each, to `hangar:{source}`, `hangar:{target}`, the `hangar-unit:{unit}` of every
  unit holding a moved ship, read before the move, whose overview now names the target as its owner,
  and `hangar-units` (REQ-FE-015, REQ-HANGAR-013); the frames carry ids and the section only, and
  a rolled-back merge announces nothing. A merge that moves no ship announces no hangar room of its
  own; the dropped duplicates and the reconcile announce theirs as every reconcile does.
- **Ship-type merge.** The merge is a catalogue trigger: `ShipTypeMergeService` takes the
  loaner-grants lock exclusively before it locks a ship-type row; a P4K import that will merge
  twins takes it before its first ship-type write, decided from a plan that writes nothing, and
  holds it to its commit (`P4kShipTwins#lockBeforeMerging`). `HangarShipTypeReferences` drops the merged type's loaners whose
  member already holds one of the survivor and moves the rest onto the survivor, each in
  `HANGAR_SHIP_CATALOGUE_REASSIGNED` with `loaner=true`; a dropped one is in
  `HANGAR_LOANERS_RECONCILED` with `trigger=SHIP_TYPE_MERGE` and the merged type in `removed`.
  Once every module moved its references, the revision in force is read through the moved mappings
  (`LoanerMatrixApplications#shipTypesMerged`): the survivor takes the merged type's share of the
  concept mark (`loaner_matrix_grants`, REQ-HANGAR-032), a mark that moves is recorded with the
  cause `MATRIX` and moves the survivor's ships as REQ-P4K-081 does, and every member who holds a
  loaner or a granting ship is reconciled (`SHIP_TYPE_MERGE`), since the merged type's ships now
  grant what the survivor grants whether or not a concept type's loaners changed, and told once
  (REQ-HANGAR-030). `CATALOGUE_SHIP_TYPE_MERGED`
  carries the totals `members`, `loanersAdded` and `loanersRemoved` of that reconcile.
- **Monitoring.** Both count in `basetool_loaner_changes_total` (`ship_type_merge`,
  `account_merge`); `LoanerMassRemoval` counts the ship-type merge among the catalogue triggers and
  leaves the account merge out (REQ-OBS-011).

**Acceptance**

- [x] An account merge moves a loaner only the source held with its state and assignment, keeps the
  target's of a type both held and drops the source's, with the gap notice when it was assigned;
  the target is reconciled afterwards.
- [x] The gap notice of a dropped, assigned loaner whose unit the source is responsible for reaches
  the target account; a unit another member is responsible for tells that member.
- [x] `USER_MERGED` counts the loaners moved and dropped, and the dropped one is in
  `HANGAR_LOANERS_RECONCILED` with `trigger=ACCOUNT_MERGE`.
- [x] After an account merge commits, both accounts' own hangars, the overview of every unit holding
  a moved ship and `hangar-units` hear `ships` once; a unit holding only the target's ships hears
  nothing.
- [x] A ship-type merge moves a loaner of the merged type onto the survivor with its state and
  assignment, and drops it where the member holds one of the survivor, with the gap notice when it
  was assigned.
- [x] A merged granting type hands its matrix mark to the survivor, whose holders then hold its
  loaners.
- [x] Both merges take the loaner locks before any ship row.

**Enforced by:** `LoanerAccountMergeIntegrationTest`, `AccountMergeHangarLiveSyncIntegrationTest`,
`ShipTypeMergeLoanersIntegrationTest`, `tests/loaner_mass_removal_test.yml` · **Code:** `hangar/internal/LoanerMerges`,
`hangar/internal/HangarUserReassignment`, `hangar/internal/HangarShipTypeReferences`,
`hangar/internal/LoanerHoldings`, `catalogue/internal/ShipTypeMergeService`,
`catalogue/internal/loaner/LoanerMatrixApplications`,
`catalogue/internal/loaner/LoanerMatrixMarks` · **ADR:**
[ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-042 — A loaner shows in „Meine Schiffe" and the admin member hangar

„Meine Schiffe" (REQ-HANGAR-002) and the admin member hangar (REQ-HANGAR-011) list each held loaner
as an entry of its own, in one server-side page with the member's ships.

- **Row.** The type as title and the chip „Loaner" (`chip--info`) where a ship carries its origin
  chip. The sub line „Loaner für Hull D, Hull E" names every distinct type among the member's ships
  that grant it, never a ship's name; from three types on it reads „Loaner für Hull D, Hull E +1"
  with the full list in its tooltip. Insurance „–"; location, status and unit as for a ship. Row
  actions „Einheit ändern", edit and „Ausblenden" (REQ-HANGAR-044); no delete.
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
  granting ship and that it has no name, insurance or origin and can only be hidden; foot
  „Ausblenden" or „Einblenden" (REQ-HANGAR-044) and „Speichern", no delete. It writes
  `PUT /api/v1/hangar/loaners/{id}` (admin: `/admin/users/{userId}/loaners/{loanerId}`) with
  `locationId`, `fitted` and the required `version` (`HangarLoanerService`): a stale version is a
  `409`, another member's loaner a `403`, an id that names no loaner a `404`. Every other write a
  loaner does not take stays refused (REQ-HANGAR-035). A connected application writes the same edit
  and unit change, and hides and shows, through the loaner change sets of REQ-XCH-060
  (`hangar.api.LoanerCommands`).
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
**ADR:** [ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)

### REQ-HANGAR-044 — A hidden loaner counts nowhere and is offered nowhere

A loaner cannot be deleted (REQ-HANGAR-035); its holder or an administrator hides it instead, per
member and loaner type.

- **Mark.** `hangar_loaner_hidden (owner_id, ship_type_id)` (`LoanerHideMark`) is the only source of
  the mark. It is keyed by member and type, not by the loaner's row, so it survives the loaner
  leaving and returning, also through another granting ship, and „Hangar leeren"
  (REQ-HANGAR-036); the account erasure removes it with the account, and the deletion of its ship
  type with the type (both `ON DELETE CASCADE`). While held, a hidden loaner keeps its row, its
  location, fitted mark and unit; the reconciler keeps it like any other, since hiding adds
  nothing to the held set and takes nothing from it.
- **Readers.** Every reader of the loaner rows leaves hidden loaners out through the one JPQL
  fragment `ShipRepository#HIDDEN_LOANER` (`NOT_HIDDEN_LOANER`), as `EFFECTIVE_ORIGIN_FILTER` does
  for the origin; a reader added later applies it too:
  - „Meine Schiffe" and the admin member hangar list the own ships and the shown loaners
    (`visibility` absent or `SHOWN`); their tab count, the admin member hangar's head count, the
    readiness counter „n von m einsatzbereit", the segments „Bereit" and „Nicht bereit" and the
    summary of REQ-HANGAR-016 (`COUNTS_FOR_READINESS`) never count a hidden loaner;
  - the unit overview's per-type aggregate with its „davon n Loaner" and its owner rows
    (`ShipRepository#countShipsByType`, `#findByShipTypeInScoped`, REQ-HANGAR-001), and with them
    the tab count of „Org-Einheit" and the quick-access search;
  - the member's travel list (`ShipRepository#findShownMemberShips`, REQ-TRADE-072) reads just
    the ship id, type id and optional name in one query without loading entities,
    as checked by `HangarLoanerVisibilityIntegrationTest`.
  - the unit-ship picker (`ShipRepository#findShownByOwnerIdIn`, REQ-MISSION-006), whose hint names
    the participants' „eingeblendete Loaner"; a unit write naming a hidden loaner that is not the
    unit's current ship is a `400`;
  - the Exchange's ship resource never carries a loaner (REQ-HANGAR-035); its loaner feed serves a
    hidden loaner with `hidden: true` (REQ-XCH-058).
  The officer's fitted reset (REQ-HANGAR-007), „Home-Location für alle setzen" and the patch
  relocation are writes, not readers: they clear and move a hidden loaner like a shown one, so it
  shows again unfitted after a reset.
- **Hide and show.** `PUT /api/v1/hangar/loaners/{id}/visibility` with `{"hidden": true|false}`
  (admin: `/admin/users/{userId}/loaners/{loanerId}/visibility`) answers the loaner with
  `loanerHidden`; `POST /api/v1/hangar/loaners/bulk-visibility` with `shipIds` and `hidden` (admin:
  `/admin/users/{userId}/loaners/bulk-visibility`, up to 1000 entries) answers `changed` and
  `skipped`, the ships of the selection and the loaners already in the requested state skipped.
  Another member's loaner is a `403`, an id that names no loaner a `404`, a missing flag a `400`.
  `HangarLoanerVisibility` takes the member's loaner locks first (REQ-HANGAR-036), since the merges
  move the marks, then locks the loaner rows; the mark carries no version, since hiding and showing
  set a state. A write that changes no mark writes, records and tells nothing.
- **Missions.** Hiding counts as the loaner leaving: its mission units let go of it with the gap
  notice of REQ-HANGAR-006 and the cause `LOANER_HIDDEN`, keep their type and name, and exclude the
  actor; a finished mission's unit lets go of it without a notice. The loaner's row lock orders a
  hide and a unit write that assigns the loaner. A loaner shown again is not assigned again.
- **Merges.** The account merge (REQ-SEC-046) aligns the marks before it moves them onto the target
  (`hangar_loaner_hidden.owner_id`, the target's mark of a type kept): the source's mark on a type
  the target holds a loaner of goes, since the target's loaner keeps its state; the target's mark on
  a type only the source holds a loaner of goes when the source's loaner is shown, since the moving
  loaner keeps its state; the marks of types neither holds a loaner of are united. The ship-type
  merge (REQ-DATA-042) moves the merged type's marks onto the survivor by the same rule: a member
  holding a loaner of the survivor keeps its state, a member whose loaner of the merged type is
  carried over takes that loaner's mark, and a member holding neither keeps the mark on the
  survivor (`LoanerMerges`).
- **„Meine Schiffe" and the admin member hangar.** A shown loaner's row carries the action
  „Ausblenden" (eye-off icon), and the dialog „Loaner bearbeiten" „Ausblenden" in its foot. The
  switch „Ausgeblendete Loaner zeigen" (`hidden=true`, read as `visibility=ALL`) carries the number
  of hidden loaners as its count badge, which follows none of the filters, and lists the hidden
  loaners dimmed with the chip „Ausgeblendet" (`chip--muted`) and the action „Einblenden", the
  dialog then „Einblenden" in its foot; the chip and the actions stay undimmed. With the switch on,
  the kind filter's counts include the hidden loaners; the tab count, the readiness counter and the
  admin member hangar's head count do not. The switch counts as a filter: an empty list under it
  shows „Keine Treffer für diese Suche." with „Filter zurücksetzen" on both pages, decided by
  `HangarListFilter#active`. The selection bar gains „Ausblenden" and „Einblenden",
  each disabled while the selection holds no loaner it applies to. Every success toast says what
  changed and, on the admin member hangar, adds „Das Mitglied wird benachrichtigt."
- **Notices.** An administrator's hide or show tells the member (REQ-HANGAR-008):
  `HANGAR_CHANGED_BY_ADMIN` with the change code `HIDDEN` or `SHOWN` for one loaner, one
  `HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN` with the code and the `count` for several in one
  action. The member's own hide tells nobody beyond the gap notice.
- **Audit.** `HANGAR_LOANER_VISIBILITY_CHANGED` with `hidden=true|false`, subject the loaner type,
  target the member; a bulk action writes one `HANGAR_LOANERS_BULK_VISIBILITY_CHANGED` with
  `hidden`, `changed` and `skipped`, target the member, no subject. A hide adds `detachedUnits`
  (REQ-AUDIT-001).
- **Privacy.** The Art. 15 / Art. 20 export carries the marks in the section
  `hangarLoanerHideMarks`, the loaner type and when it was hidden (REQ-SEC-058).
- **Live update.** A hide or show refreshes the unit overviews of the loaners' units after the
  commit (REQ-HANGAR-013) and, through a released unit, its mission's crew board; the writing page
  swaps its list in place and tells the member's other open hangar pages and the admin member
  hangar through `hangar:{member}` (REQ-FE-001 / -010).

**Acceptance**

- [x] Hiding a loaner takes it out of the list, the kind count, the readiness and the tab count; the
  switch lists it marked; showing it brings it back; a write that changes nothing records nothing.
- [x] Another member's loaner is a `403`, a ship a `404`, a missing flag a `400`, also on the admin
  path of another member.
- [x] The bulk action hides the selected loaners, skips ships and loaners already hidden, and writes
  one audit event.
- [x] The unit overview and its owner rows leave a hidden loaner out.
- [x] The unit-ship picker leaves a hidden loaner out and a unit write refuses it; hiding an
  assigned loaner releases its unit with `LOANER_HIDDEN`, a finished mission's without a notice;
  showing it assigns it to no unit.
- [x] The mark survives the loaner leaving and returning and „Hangar leeren"; the account erasure
  removes it.
- [x] The account merge and the ship-type merge move the marks by the rule of the loaners.
- [x] An admin hiding one loaner tells the member with `HIDDEN`; a bulk show of several tells the
  member once with the count.
- [x] The export carries the marks.
- [x] Both pages render the switch with its count, the dimmed row with its chip and action, the bulk
  buttons and the dialog's toggle, and send the hides to their own backend paths.
- [x] On both pages an empty list under the switch offers to clear the filter.

**Enforced by:** `HangarLoanerVisibilityIntegrationTest`, `MissionLoanerIntegrationTest`,
`LoanerAccountMergeIntegrationTest`, `ShipTypeMergeLoanersIntegrationTest`,
`DataExportEndStateTest`, `UserReassignmentOrderTest`, `HangarLoanerPagesTest`,
`HangarListFilterTest`, `HangarPagePatternRenderTest`, `MemberHangarPageControllerTest`,
`LoanerChangedByAdminNoticeWordingTest`,
`ShipLeftMissionNoticeWordingTest` · **Code:** `hangar/internal/HangarLoanerVisibility`,
`hangar/internal/LoanerHideMark`, `hangar/internal/LoanerHideMarkRepository`,
`hangar/api/ShipRepository#HIDDEN_LOANER`, `hangar/api/LoanerVisibility`,
`hangar/internal/LoanerMerges`, `hangar/internal/HangarUserReassignment`,
`hangar/internal/HangarExportSections`, `hangar/web/HangarLoanerController`,
`mission/internal/MissionStructureService`, `V468__loaner_hide_marks.sql`,
`frontend/.../js/hangar/loaner-visibility.js`, `frontend/.../templates/hangar/fragments/loaner.html`
· **ADR:** [ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)
