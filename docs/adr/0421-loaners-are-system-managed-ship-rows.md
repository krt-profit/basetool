# ADR-0421 — Loaners are system-managed ship rows

- **Status:** Accepted; decision 4 and the P4K import's part of it are amended by Amendment 1
  below (a P4K APPLY settles after its commit, a member's write waits a bounded time), decision 5
  by Amendment 2 (a trigger names the concept types it regranted), decisions 3 and 5 by Amendment
  3 (a trigger reconciles the owners of what it regranted and refreshes the loaner pages only when
  it can have changed them, the repair run announces what it repairs)
- **Date:** 2026-11-30
- **Deciders:** @greluc
- **Related:** REQ-HANGAR-034 · REQ-HANGAR-035 · REQ-HANGAR-036 · REQ-HANGAR-037 · REQ-HANGAR-041 ·
  REQ-HANGAR-044 · REQ-P4K-081 · REQ-OBS-022 ·
  REQ-HANGAR-017 · REQ-HANGAR-006 · REQ-XCH-017 · REQ-XCH-058 · ADR-0017 · ADR-0258 · ADR-0386 ·
  ADR-0419 · ADR-0420 ·
  `hangar.internal.LoanerHoldings` · `catalogue.api.LoanerGrants` ·
  `catalogue.api.LoanerGrantsObserver`

## Context

The RSI loaner matrix (ADR-0419) names, for each ship RSI sells but no player can fly yet, the
ships a member may fly in its place. A member holds a loaner of type L when at least one of their
own ships is of a concept type (ADR-0420) whose row in the applied revision grants L: one loaner of
each type however many ships grant it, beside an own ship of type L, never through a loaner, and a
hidden concept type keeps granting.

Every held loaner has state the member edits and that lives only while it is held: a location, a
fitted mark and an org unit with its own counter (ADR-0258). The moment a loaner stops being held
is observable: a mission unit that carries it loses it with a gap notice, and a loaner that returns
starts afresh. The held set changes at once with any of its inputs: a ship created, retyped or
deleted by the member, an administrator, the hangar import, an Exchange client or the account
erasure; a concept mark moved by the P4K import or an override; a revision applied; a mapping edit.

ADR-0017 rejected "virtual ownership" of default blueprints because 27 read paths would have had to
learn a second kind of entry.

## Decision

1. **A loaner is a `ship` row with `origin = LOANER`**, a fourth `ShipOrigin` value that only the
   system sets and that never changes. Location, fitted, `version` and the org unit with its own
   counter are the existing columns; name, insurance, the pledge columns and the origin lock stay
   empty (`ck_ship_loaner_fields`). `ck_ship_origin` admits `LOANER`, and the partial unique index
   `(owner_id, ship_type_id) WHERE origin = 'LOANER'` backs one loaner of each type per member.
   `ShipOrigin#isChoice` excludes it and `ShipOriginRules` refuses setting or leaving it.
2. **A hide mark per member and loaner type** lives in a table of its own,
   `hangar_loaner_hidden (owner_id, ship_type_id)`, the only source of the mark; readers filter
   loaner rows through one shared JPQL fragment (`ShipRepository#HIDDEN_LOANER`). It outlives the
   held set, and the merges move it by the rule of the loaners (REQ-HANGAR-044).
3. **One synchronous reconciler, `LoanerHoldings` in `hangar`**, keeps the rows equal to the grant
   rule inside the transaction of every trigger. It is split into computing the held set for a set
   of members (`LoanerPlanner`, read only) and applying the difference: a new loaner is inserted
   with `INSERT … ON CONFLICT DO NOTHING` at the member's home location, not fitted, in the unit
   its granting ships share, else the member's only stampable unit, else none; a loaner no longer
   held is deleted through `HangarShipRemoval` with the leave cause `LOANER_ENDED`. Each member it
   changes gets one `HANGAR_LOANERS_RECONCILED`; every change is counted in
   `basetool_loaner_changes_total{trigger,change}`. A daily run reconciles every member as a
   safety net and counts what it repairs.
4. **Two advisory lock levels before any ship row.** The global loaner-grants lock is taken
   exclusively by a catalogue trigger and in shared mode by every member-side write that can
   change loaners; the per-member loaner locks follow, in ascending key order (the member's id
   hashed into the key). Such a write takes both at its start and waits; an edit of a loaner's
   location, fitted mark or unit takes neither. The lock order becomes history → Profit hierarchy →
   material scopes → lots → rows → loaner grants → member loaners → ships. A catalogue trigger
   holds the global lock exclusively, so it takes no member lock, and takes it before its first
   ship-type write, the P4K import and a P4K review attaching a GUID included; a concept-ship
   override, which takes the lock and then writes a ship type, thus never waits for a ship-type
   row a running import holds while the import waits for the lock.
5. **The `catalogue` / `hangar` seam stays one-way.** `catalogue` (rank 2) holds the matrix, its
   revisions and mappings, the concept mark and its override. It offers the narrow read
   `LoanerGrants` and announces every trigger once, at its end, through the `@ObserverSpi`
   `LoanerGrantsObserver`, after its `ShipTypeStatusObserver`s, inside the trigger's transaction
   (`CatalogueTriggerEffects`). `hangar` (rank 7) holds the rows and the reconciler and tells each
   member a catalogue trigger touched once, with `HANGAR_CHANGED_BY_CATALOGUE`. The causing
   catalogue event carries the totals `members`, `loanersAdded` and `loanersRemoved`.
6. **The dry run uses the same computation.** The pending revision's line „Wirkung" evaluates the
   planner against the candidate revision under the current mappings and overrides
   (`LoanerImpactPreview`, implemented in `hangar`) and compares it with the current loaners; it
   stores and writes nothing.
7. **Loaners stay out of the Exchange's ship resource.** The ship feed, its change-log triggers,
   `lockOwnedById` and the mass-change guard's denominator never see a `LOANER` row; a ship op
   naming one is `rejected / IS_LOANER`. ADR-0386 stays unchanged.
8. **Loaners have a change feed of their own, kept fresh by the rows.** The ship trigger logs a
   loaner row under the change-log resource `LOANER`, and the unit, location and hide-mark
   triggers do the same (REQ-XCH-058). Each loaner row keeps the distinct types of the member's
   own ships that grant it (`ship.loaner_granting_types`); the planner compares them with the
   ones it computes at every trigger, and the reconciler rewrites those that changed, outside the
   row `version`, so the rewrite itself brings the loaner into the feed. The stored types are the
   feed's change detector and its source of `grantedBy`, kept in step by the one reconciler and
   repaired by its daily run; the hangar pages still compute the relation per page. A catalogue
   trigger offers no point before it changes the matrix, so a comparison of types captured before
   each trigger would miss them.

## Consequences

- The overviews, the mission assignment, the fitted mark and the location keep working on loaners
  as on ships; how each surface shows them is in its spec, reached from
  [`hangar-loaners.md`](../specs/hangar-loaners.md).
- Every hangar write that can change loaners pays two advisory locks and one reconcile of the
  member: a handful of queries. A catalogue trigger reconciles every member who holds a loaner or a
  granting ship, a few hundred at most.
- The members' hangar writes wait while a catalogue trigger runs, a long P4K import included,
  since it holds the loaner-grants lock from its first ship-type write to its commit.
- A loaner row in a ship-type merge or an account merge needs its own rule, since the unique index
  would otherwise fail the merge: the loaner the member already holds stays and the moving one goes
  (REQ-HANGAR-041).
- The undo of an Exchange ship write is a reconcile trigger like the write.

## Alternatives considered

- **Deriving loaners on read:** still needs a state table for location, fitted mark and unit, plus a
  reconciler for the observable end of a loaner, and adds a second kind of entry to every reader.
- **A table `hangar_loaner` with a second `mission_unit` foreign key,** or a `hangar_entry`
  supertype with joined inheritance: migrates every ship and breaks `PessimisticLockShapeTest`.
- **A `kind` column beside the origin,** or a mirrored `hidden` column on the row: two sources of
  one fact.
- **Reconciling after the commit, or without the daily run:** a crash between the commit and the
  reconcile would leave the rows wrong until the next trigger.
- **Member locks only, or a `409` instead of waiting:** a member write could read a matrix a
  revision is changing, and a member could not save while a catalogue trigger runs.
- **A `loaner` module of its own, or the matrix in `hangar`:** the dependencies would no longer
  point one way.
- **Storing the relation between a loaner and its granting ships for the hangar pages:** a third
  copy of the grant rule that the reconciler would have to keep in step; it is computed per page
  instead. Only the granting types, which the loaner feed must announce when they change, are kept
  on the row (decision 8).

## Amendment 1 (2026-11-30) — a P4K APPLY settles after its commit, and a member's write waits a bounded time

**Context.** Measured on production (#3854): a P4K APPLY ran 830 s and 848 s, and since it took
the loaner-grants lock right after reading its payload, it held the lock for nearly all of that.
Every loaner-affecting member write waited up to 14 minutes on a database connection; the frontend
gave up after its 3 s socket read timeout, but the write still committed after the APPLY, so a
retried "add ship" created a second ship.

**Decision** (owner):

1. **Settle after commit.** The APPLY takes no loaner-grants lock for its GUID writes. It notes
   the GUID holders at its start and, at its end, every type whose concept mark its GUIDs moved in
   `p4k_concept_mark_pending`, keeping the state before the earliest unsettled APPLY, then commits.
   Still under the `SyncCoordinator` lock, one short follow-up transaction (`P4kLoanerSettlement`)
   takes the lock exclusively, moves the pending marks with their consequences (REQ-P4K-081:
   ships to `PLEDGE`, out of planned and active mission units, gap notices, the mark events with
   `cause=P4K`), reconciles every affected member's loaners from the committed state, and records
   `CATALOGUE_P4K_LOANERS_SETTLED` with the loaner totals. `CATALOGUE_P4K_APPLIED` keeps its place
   in the APPLY's transaction and carries `conceptMarksPending` instead of the totals. A failed
   follow-up leaves the committed APPLY and its pending marks as they are; it is logged, counted
   and alerted, and the daily repair run settles the pending marks before it repairs the members.
   The pending table also covers a restart between the commit and the follow-up, which an
   in-memory hand-off would lose and the repair run could not reconstruct.
2. **The lock order.** The APPLY's GUID writes take ship-type row locks and no loaner-grants lock.
   A concept-ship override takes the lock and then updates its ship-type row; during an APPLY it
   waits for that row until the APPLY commits, and the APPLY never waits for the lock, so the two
   cannot wait for each other. The follow-up takes the lock after the commit and before its first
   ship-type write, the order of every catalogue trigger: `SyncCoordinator` → loaner grants →
   ship-type rows → ships. An APPLY that merges ship-type twins is the exception: a merge is a
   catalogue trigger, so the APPLY decides from a read-only plan whether it will merge and then
   takes the lock before its first ship-type write and holds it to its commit
   (`P4kShipTwins#lockBeforeMerging`). A review resolution that attaches a GUID keeps lock, rows
   and settlement in its one short transaction.
3. **Bounded wait.** A member's write takes the shared lock under a transaction-local
   `lock_timeout` of 1.5 s and then puts the transaction's own setting back; past it the write is
   refused with `409 HANGAR_LOANERS_BUSY` and a DE/EN message, and its transaction rolls back, so
   a retry never duplicates. 1.5 s stays well under the frontend's 3 s socket read timeout and its
   5 s response budget, leaving at least 1.5 s for the member lock and the write itself, so the
   refusal reaches the member before the frontend gives up, and it is long enough for a member's
   write to ride out the short exclusive holders (a matrix apply, a mapping edit, an override, a
   merge) in the common case; `LoanerWritesRefused` reports when they hold longer. `409` rather than
   `503`: the frontend's resilience layer takes a 4xx as an answer, so it neither retries nor opens
   its circuit breaker, as for the patch-change history's busy refusal (REQ-PATCH-064). Exchange
   clients get the same code, which the gateway never caches for its `Idempotency-Key`. The daily
   repair run, which no one waits for, waits as long as a trigger runs.
4. **Monitoring.** `basetool_p4k_apply_duration_seconds{outcome}`,
   `basetool_loaner_grants_wait_seconds{outcome}` (a histogram from 1 ms to 2 s) and
   `basetool_p4k_loaner_settlements_total{source,outcome}`; the alerts
   `P4kLoanerSettlementMissed` and `LoanerWritesRefused` (REQ-OBS-022).

**Consequences.** The consequence that the members' writes wait while a catalogue trigger runs is
replaced: they wait at most 1.5 s and are then refused, and a P4K APPLY no longer makes them wait,
unless it merges twins, which refuses them for the rest of that APPLY. Between the APPLY's commit
and its settlement, a few seconds, a member's own write already reconciles from the committed
state; the concept-mark consequences of the other members follow with the settlement. For the
APPLY, the alternative "reconciling after the commit" is now chosen, with the pending marks and
the daily run closing the gap it names; "a 409 instead of waiting" now applies after the bound.

**Alternatives considered.** Keeping the settlement in the APPLY's transaction holds the lock for
the whole APPLY. A try-lock loop with a deadline polls, is not a lock wait the database queues
fairly or shows, and needs a sleep on a pooled connection. A bound near the frontend's timeout
would let a slow write commit after the frontend gave up.

### Amendment 1a (2026-12-26) — the bound covers the member lock as well

**Context.** Decision 3 bounds the wait for the grants lock alone. A patch change holds the loaner
locks of all members whose ships it wipes or whose active loadouts it clears for its whole run, so
a write of such a member waited without a bound: the frontend gave up, the write committed once the
patch change was through, and a retry added the ship a second time.

**Decision.** A write someone waits for takes both loaner locks within the one bound of 1.5 s
(`LockWaitBound#MEMBER_WRITE`) and is refused with `409 HANGAR_LOANERS_BUSY` past it, whichever of
the two is busy. The account erasure, the account merge, the patch change and the administrator's
bulk undo wait longer for a member lock, up to the 20 s of the patch change's own bound or the 25 s
of the general lock timeout (REQ-DATA-009): refusing them for one member's short write would make
an administrator repeat the whole action. ADR-0227 Amendment 1 replaces the long wait of the bulk undo
by short ones it repeats.

A write that locks ships without a loaner lock has the same bound for each ship it waits for, not
for all together, and the same refusal (`ShipLockWait`): a unit's ship assignment, the writes of a
loadout, the bulk changes, a ship's change of unit, the edit of a loaner, the home location, the
home-location choice after a patch change and the reset of the fitted marks. Two of them would
otherwise be stored twice by a retry, a unit with a ship and a shared loadout taken over. The
home-location choice takes the patch-change history before its ships, with the same bound and `409
PESSIMISTIC_LOCK`, because a patch change holds that lock to its commit: without the bound the choice
would wait there and never reach the bounded ships. It waits up to 3 s when it meets both. The ships'
refusals have a counter of their own, `basetool_ship_lock_refusals_total`, so the wait timer keeps
describing the loaner locks alone; `LoanerWritesRefused` adds the two.

**Consequences.** Two writes of one member at the same moment still queue, since each lasts far
less than the bound. The message names no catalogue update any more, because the cause can be a
patch change or another write.

## Amendment 2 (2026-11-30) — a catalogue trigger names the concept types it regranted

**Context.** Every catalogue trigger handed itself to the `LoanerGrantsObserver`s without saying
what it changed, so the unit overviews' observer (REQ-HANGAR-013) announced every unit holding a
concept ship on every trigger: on each P4K APPLY's settlement, also when no mark moved, and on
mapping writes and revisions that left every held concept type's loaners alone (#3847).

**Decision.**

1. **The lock notes where the trigger starts.** Every catalogue trigger takes the exclusive
   loaner-grants lock through `LoanerGrantsLock#lock`, which, on the transaction's first lock,
   also reads the concept-ship grants: every concept type with the loaner types it grants, a type
   granting none included (`ConceptShipGrants`). It is held in the transaction, since the
   triggers reach their settlement through many paths. The lock comes before the trigger reads the
   matrix, a text or a mark, so the read sees the state the trigger starts from.
2. **The settlement compares.** `CatalogueTriggerEffects` reads the grants again at each
   settlement, hands the observers the concept types whose loaners differ, or that became or
   stopped being a concept ship, and makes the grants it read the start of the transaction's next
   settlement. `LoanerGrantsObserver#loanerGrantsChanged` takes them as its third argument.
3. **The P4K settlement compares with the grants before the APPLY.** The APPLY commits its GUIDs
   before its settlement takes the lock, so the runner reads the grants right before the APPLY
   (`P4kLoanerSettlement#beforeApply`) and hands them to the settlement, an in-memory hand-off.
   Where that start is not known, the settlement counts every concept type: the daily repair
   run's settlement, a settlement that finds an earlier APPLY's marks still pending, and a
   transaction that settles without the lock's note. The cost of not knowing is the coarse
   announcement, never a missed one.

**Consequences.** A trigger that changes no held concept type's loaners refreshes no unit
overview for them, and the APPLY's settlement announces the concept types whose loaners its GUIDs
changed, those whose loaner type gained or lost lendability included. Every trigger reads the
grants once more at its start: two queries and the matrix read through the mappings, a few
hundred rows. An admin trigger and an APPLY that change one concept type's loaners in opposite
directions at the same time can leave that unit's overview a step behind until its next refresh,
since the APPLY holds no lock. Decision 8 keeps the stored granting types: they are the loaner
feed's source of `grantedBy` and outlive a restart, which the transaction's note does not.

**Alternatives considered.** Passing the start through every trigger's call path touches a dozen
signatures and leaves the follow-up settlements of a mapping write (a revision applying in the
same transaction) to thread it again. Noting the regranted types in a table for the P4K
settlement adds a migration for a refresh hint the coarse fallback already covers. Announcing
only the units of moved marks misses a concept type whose loaner type became flight ready.

## Amendment 3 (2026-12-01) — a trigger reconciles and refreshes only what it changed, and the repair run announces what it repairs

**Context.** An APPLY whose settlement fails and whose GUIDs moved no concept mark leaves nothing
in `p4k_concept_mark_pending`, so the repair run's settlement never runs for it and no trigger
hands its regranted types to the unit overviews; the run reconciled the members and announced only
the units of the loaners it added and ended (#3881). Every catalogue trigger reconciled every
member who holds a loaner or a granting ship, although amendment 2 lets it tell which concept
types it regranted (#3879). And every trigger refreshed the loaner matrix pages and the column
„Loaner" of `/ship-data` (#3880). The grant comparison alone cannot narrow that refresh: the tab
„Paare" and the column also show each named type's name, its status chip (from its concept mark
and its P4K GUID) and whether a pair rests (from the GUID and its retirement), which a P4K APPLY
changes without changing a grant.

**Decision.**

1. **A repaired member refreshes the units of their concept ships.** When the daily repair run
   changes a member's loaners, it also announces the room of every unit holding a concept ship of
   that member, whose box „Nicht flugbereit" names what those ships grant
   (`HangarLoanerGrantsLiveSync#memberRepaired`, REQ-HANGAR-013). The run cannot tell which
   trigger left the loaners stale, so it names every such unit of the member.
2. **A trigger reconciles the owners of what it regranted.** `HangarCatalogueLoaners` reconciles
   the members who own a ship, no loaner, of a regranted type or of a type whose concept mark the
   trigger moved (`LoanerHoldings#reconcileHoldersOf`); a member's held loaners depend only on the
   grants of their own ships' types and on those ships, which no other catalogue trigger changes.
   The moved types are named because a trigger without a known start lists only the concept types
   as they stand, which leaves out a type that just stopped being one. A ship-type merge moves the
   merged type's ships onto the survivor, which the comparison of grants cannot see, so it still
   reconciles every member who holds a loaner or a granting ship
   (`LoanerGrantTrigger#retypesShips`). The daily repair run stays a full repair of every such
   member.
3. **The loaner pages refresh when the trigger can have changed them.** The lock notes, beside
   the concept-ship grants, every ship type's name, P4K GUID presence and retirement
   (`LoanerCatalogueSnapshot`, `ShipTypeRepository#findShownShipTypes`), and the P4K settlement
   gets that snapshot from before the APPLY. `CatalogueTriggerEffects` announces the matrix
   sections and `loaners` when the trigger writes the matrix's own pairs, settings or names (a
   revision, a mapping, a pair override, a ship-type merge) or when the snapshot at the settlement
   differs from the start; an unknown start always differs. Together with the matrix's own writes
   that is everything the pages show.

**Consequences.** Amendment 2's "never a missed one" holds for a failed settlement that left
nothing pending, as far as a member's loaners show the regrant: a unit whose concept ships'
grants changed but whose members' loaners did not stays a step behind until its next refresh. A
repair is a defect being made up for, so its few extra frames cost nothing in the common case.
The consequence that a catalogue trigger reconciles every member who holds a loaner or a granting
ship is replaced: it reconciles the owners of its regranted and moved types, nobody when there is
none, and a ship-type merge everyone as before. A drifted loaner of a member the trigger does not
reach stays until the daily repair run ends it, which counts and alerts it as before. A P4K APPLY
that changed no grant and no ship type's name, GUID or retirement refreshes neither the matrix
pages nor the column; one that did, most do, refreshes them as before. Every trigger reads every
ship type's four columns twice more, a few hundred rows.

**Alternatives considered.** Noting every APPLY in the pending table, also one that moved no mark,
adds a row for a refresh hint. Announcing every unit holding a concept ship on every run refreshes
every unit overview daily for nothing. Folding the merge's survivor into its regranted types would
also announce the survivor's unit overviews and stretch what "regranted" means; a merge is rare.
Refreshing the pages only when a grant changed leaves a renamed type, a chip or a resting flag
stale after an APPLY. Comparing the rendered tab „Paare" itself reads the matrix and every
override twice more per trigger; the snapshot reads one table.
