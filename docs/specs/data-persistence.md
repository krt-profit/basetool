> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.
> **Owner area:** DB/DATA · **Migration conventions:** [`db/migration/README.md`](../../backend/src/main/resources/db/migration/README.md)

# Data & persistence

## Context & goal

The schema is owned by Flyway and validated (never auto-generated) against the entities, so
prod and test run identical, reviewed DDL. Queries avoid N+1 by construction.

> **Concurrency note.** The locking rules are **deliberately kept in the agent guidance** rather
> than here, because they are "read this before you touch multi-step transactions" guidance that
> must load where an agent starts: the two cross-cutting rules (`@Version` echo, lock as
> fine-grained as the data allows) in the root `AGENTS.md` → "Concurrency", and the full landmine
> list in [`backend-concurrency.md`](../agents/backend-concurrency.md) — the `kernel.OptimisticLock` helpers
> (`check` / `checkOptionalClient` / `checkRequired`), `Mission`'s DB-enforced section counters
> ([ADR-0080](../adr/0080-mission-section-lock-db-enforcement.md)), pessimistic locking for bulk
> reorders, the `…WithinTransaction` pattern, bulk-updates-inside-loops and the find-or-create
> retry. They are data-integrity requirements; treat both as part of this spec's contract.

## Requirements

### REQ-DATA-001 — Flyway owns the schema; `ddl-auto = validate`

Every schema change is a new `V<n>__<description>.sql` in
`backend/src/main/resources/db/migration`. **Hibernate `ddl-auto` is `validate`
everywhere — never `update` or `create`.** Full conventions (destructive-ops two-phase
rule, data-migration patterns, performance/locking, test caveats, pre-merge checklist) live
in [`db/migration/README.md`](../../backend/src/main/resources/db/migration/README.md) — read
it before adding a migration.

**One schema, one Flyway location, one `V<n>` sequence.** The backend is the only module that
migrates: `spring.flyway.locations` is `classpath:db/migration` in every profile, and the numbering
is one global line across every domain, so a migration is never named for the module that owns its
tables (that is REQ-DATA-020's map). A Gradle module extracted later (exchange, bank; plan §5.8)
puts its migrations into that same location on the backend's class path, not into a location of its
own, and the backend stays the application that runs Flyway. The CI job *Check migration version
numbering* refuses a duplicate or out-of-order version, and a gap in the sequence that the
migration README does not list under *Skipped version numbers* with its reason.

### REQ-DATA-002 — Startup seeding

`DataInitializer` runs on every startup in every profile and is idempotent: it creates the five
baseline roles by `code` (`KRT_MEMBER`, `OFFICER`, `ADMIN` with their baseline permissions;
`BANK_EMPLOYEE`, `BANK_MANAGEMENT` with none) only when missing — so an admin's rename or permission
change survives a restart — and the canonical IRIDIUM squadron at `Squadron.IRIDIUM_ID` when neither
that id nor the `IRI` shorthand exists (Flyway `V80` seeds the same row). Other reference data
ships as Flyway migrations, not here.

### REQ-DATA-003 — No N+1

The leadership overview resolves visible unit identifiers before batch-loading their rosters
and command groups. These reads have a fixed query count as the number of visible units grows;
they do not fetch multiple sibling collections in a cartesian join.

Prefer `JOIN FETCH`, `@EntityGraph`, or Spring Data projections over lazy-load fan-out. Replace a
`findById`-in-a-loop with one `findAllById` keyed into a map (e.g.
`MissionService.resolveMembershipOrgUnits`, `BankLedgerService` wipe-reset / reversal holders), and
memoise a request-constant lookup or verdict on the `HttpServletRequest` — or derive both projections
from a single load — so repeated per-row / per-resolver reads collapse to one (e.g.
`RequestScopeResolver.currentCallerMemberships()` backs the blueprint-overview gate plus the cascading
and own-level oversight scopes from one membership read). Dead unbounded eager finders
(`SELECT i FROM InventoryItem i` with no caller) are deleted, not kept as a foot-gun.

A **paged list** must not fan a per-row query out across the page: enrich the whole page from a
single batched query keyed by the page's ids and join it in memory, mirroring
`OperationFinanceService.getOperationFinances` (`findAllByMissionIdIn` + `Collectors.groupingBy`).
The job-order list follows this — `JobOrderService.getAllJobOrders` loads every order's linked
stock via `InventoryItemRepository.findMaterialStockRowsByJobOrderIds` and every SK order's claims
via `MaterialClaimRepository.findByJobOrderIdInOrderByCreatedAtDesc` once per page, then sums each
material bucket at its own quality floor in memory, instead of one `SUM` per material per order plus
one claim query per SK order. The single-order write paths keep the per-order queries (a bounded
handful) via a shared resolver-parameterised projection.

A business association held as an **id** (plan §5.6) is read through the owning module's read SPI and
a per-transaction memo whose first miss loads everything the persistence context needs in one
statement. The mission's operation is the case: `Mission.operationId` is resolved by
`MissionOperationSummaryCache` over `mission.api.OperationSummaryProvider`, so a page of missions
costs one statement for its operations whatever its size (`MissionOperationReadNoNPlusOneTest`).
The refinery order's mission is the second case: `RefineryOrder.missionId` is resolved by
`RefineryOrderMissionCache` over `mission.api.MissionReferences`, so a page of orders costs one
statement for its missions whatever its size (`RefineryOrderReadNoNPlusOneTest`). A mission the
caller may not read (`mission.api.MissionVisibility`, REQ-MISSION-008) is returned by
`MissionReferences` without name and planned start. Deleting a mission
clears the link through `mission.api.MissionDeletionObserver`, which updates each order as an
entity, so its row version moves.

**Writes are batched** (BE-PERF-04, 2026-09-22). `hibernate.jdbc.batch_size=50`, the driver's
`reWriteBatchedInserts` (a Hikari data-source property, so no URL change is needed), and
`in_clause_parameter_padding`. A 100-recipient notification fan-out reaches the database as two
batched statements, not a hundred (`NotificationFanOutBatchingTest`, which fails with batching off).
Statements keep the order the persistence context queued them in: **`order_inserts` and
`order_updates` stay off**. `order_updates` would change the order row locks are taken in, and
`order_inserts` broke a real write path when it was tried — it regroups inserts using only the
associations Hibernate knows, `org_unit_membership` names its org unit through a plain id in its
embedded key, and the V95 kind trigger then refused memberships inserted ahead of the org unit
created in the same flush (`HangarIntegrationTest`).

A **request-constant verdict or lookup** consulted more than once per request (e.g. per row) must be
memoised on the `HttpServletRequest` so it resolves once: `RequestScopeResolver.canViewJobOrders()` and
`currentMemberOrgUnitIds()` cache on a request attribute, and `UserMapper` memoises the per-user
Staffel-membership lookup so its three derived-field resolvers share one query (falling back to a
direct query outside an HTTP request). The delegated appointment verdicts
(`OrgRoleManagementSecurityService`) read the caller's membership rows once per request the same way,
because the Leitung view asks them for every Bereich, Staffel and Spezialkommando (BE-PERF-15).
Every such memo goes through **`kernel.RequestMemo`** with a typed `RequestMemo.Key<T>` (BE-SIMP-09,
2026-09-23): `get(request, key, supplier)` on a request the caller holds, `getIfBound(key, supplier)`
on the thread-bound one (answering `null` outside a request). The one unchecked cast lives in the
key; a new memo does not hand-roll a request attribute.

**Every embedded `UserDto` of a list or aggregate is primed in two queries** (BE-PERF-01, 2026-09-22).
Mapping one user costs up to three statements — its Staffel memberships and the Staffel entities for
`squadrons` and again for the primary `squadron` — so the membership memo alone still left a
30-participant mission detail at ~70 statements. `UserMapper` therefore also memoises the resolved
Staffel references per user, and `primeStaffelMemberships(users)` seeds both memos for a whole page
with one `findAllByIdUserIdInAndKindIn` and one `findAllById`. Every surface that maps many users
primes first: the full mission DTO (a `@BeforeMapping` in `MissionMapper` over participants and unit
ship owners), the job-order Bearbeiter lists (per page in `JobOrderStockProjectionService`, per order
in `JobOrderMapper`) and the user lists and searches.

**Every to-one association is `LAZY`** (BE-PERF-11, 2026-09-23). A `@ManyToOne` / `@OneToOne`
without an explicit `fetch` is EAGER by the JPA default, and 38 of them were: every load of the owner
dragged its whole reachable graph along whether the caller read it or not — a price-sync chunk
pulled each material's refined material and category, a ship list every owner with its roles. All
are declared `fetch = FetchType.LAZY` now, and `ArchitectureTest.toOneAssociationsAreDeclaredLazy`
fails the build on a new one that is not. A read that needs an association fetches it on purpose:
an `@EntityGraph` on the finder (`MissionRepository.findById` graphs `participants` with their user
and both job types; `RefineryOrderRepository.findById` the four to-ones and the goods with their
materials), a `JOIN FETCH` into the current persistence context
(`MissionRepository.fetchAssignedUnitGraph` for the mission detail's units), or the batch loader
inside the caller's transaction. With `open-in-view` off, no mapping may happen after the
transaction that loaded the entity — every controller that maps these aggregates runs in its own
`@Transactional`. **A Caffeine cache holds a record, never an entity**: a cached catalogue service maps the entity
to its wire record inside its own read-only transaction (the mapper walks `Material`'s whole
`refinedMaterial` chain with categories, `Location`, `ShipType` and `JobType` while the session is
open), so no lazy association outlives its session and nothing needs initialising first.
`LazyToOneReadPathsTest` drives the hot reads through the real HTTP stack without a test
transaction, twice (cold and from the caches), and asserts that none costs more statements for
twelve rows than for three.

**No collection is `EAGER`** (D-20, 2026-10-11). `MissionParticipant.orgUnits` was the one
`@ManyToMany(fetch = EAGER)` — every participant load dragged its affiliated org units along, in a
follow-up batch select per page of participants — and it is `LAZY` now.
`ArchitectureTest.toManyAssociationsAreNeverFetchedEagerly` fails the build on any `@OneToMany` /
`@ManyToMany` declared `EAGER`. The reads that map the roster fetch the collection on purpose:
`MissionRepository.findById` graphs `participants.orgUnits` next to the participant's to-ones, and
`MissionParticipantRepository.findById` graphs `orgUnits` for the single-participant endpoints, so
the mission detail, the unassigned roster, the peer-redacted detail and the participant update each
cost one statement less than before, and the same number for 3 and for 25 participants
(`MissionParticipantOrgUnitsReadNoNPlusOneTest`). Only `MissionMapper.toDto(MissionParticipant)`
dereferences the collection, and every controller that calls it runs in its own `@Transactional`.

**A foreign-key target is resolved without its graph.** `UserRepository.findById` graphs `roles` and
`roles.permissions` for the authentication path and `/users/me`; a service that needs the user only
as a foreign-key target or for a scalar uses `findPlainById` (an `EntityManager.find` fragment, the
same shape as `findByIdForAuthorization` below) and lets `roles` stay lazy (BE-PERF-12).

A **by-id aggregate load must never fetch-join two sibling collections.** `@EntityGraph` on a `findBy`
that graphs two `@OneToMany`s produces a `|childA| × |childB|` cartesian result — every parent scalar
(including any TEXT column) repeated across the row product. Graph at most one collection and let the
other batch-load under `hibernate.default_batch_fetch_size` (`MissionRepository.findById` graphs only
`participants`; `assignedUnits` batch-loads — #1138).

**A list load does not join the catalogue rows its lines repeat.** A job order's item lines and
their derived material rows reference game items, blueprints and materials, and those rows are wide:
a game item carries kilobytes of TOASTed wiki text. Joined into a list load, each is detoasted and
sent once per joined row, not once per distinct row — about 2 MB per active-order lookup on
production data. The job-order list loads (`JobOrderRepository.findAllActiveWithMaterials`,
`findReadableActiveWithMaterials`, `findOpenForExchangeDemand`, `findRequestedBy`,
`findAllWithMaterialRequirements`, `findScopedOrdersWithMaterialRequirements`) therefore graph the
orders' own lines only. A caller that needs only a catalogue id reads it from the uninitialised proxy
without a statement; a caller that reads more loads each catalogue type in one batched statement,
once per distinct row (`JobOrderListLoadCatalogueRowsTest`).

**A paged query fetches no collection** (BE-PERF-02, 2026-09-22). Its rows are the page; any
`@OneToMany` / `@ManyToMany` the mapper reads batch-loads under `default_batch_fetch_size`. The paged
`User`, `Role`, `Mission` and `JobOrder` finders were brought into line (the job-order list fetch-joined
four collections), a paged result that is cached past its transaction initialises its collections
before it leaves (`RoleService.getAllRoles`), and `hibernate.query.fail_on_pagination_over_collection_fetch`
is on in the base configuration, so a paged collection fetch that Hibernate would page in memory
fails instead of warning.

Under Hibernate 7.4 on PostgreSQL a collection fetch-join on a paged query does not in general force
in-memory pagination (`HHH000104` / `HHH90003004`): Hibernate pushes the `OFFSET`/`LIMIT` into a
derived table whenever the query shape allows it, and falls back to paging in memory only for the
shapes it cannot push down (e.g. ordering by the fetched collection before its owner). The rule
holds because every page row is multiplied by the collection's size, and by the product of the
sizes when several are fetched; the fail flag catches the fallback. `PagedFindersNoCollectionFetchTest`
proves the flag live on a shape that cannot be pushed down, because a plain collection fetch
passes it silently.

An **authorization gate must not load the aggregate its decision does not read.** A `@PreAuthorize`
gate that inspects only a couple of `@ManyToOne`s / a small association (mission `owningOrgUnit` /
`parent` chain, or `owner` / `managers`) resolves the entity through an `EntityManager.find`
repository fragment (`MissionRepository.findByIdForAuthorization`) — no collection graph, so the
roster is never loaded, and `em.find` (unlike a JPQL query) is first-level-cache aware and never
auto-flushes, so the gate never re-runs the heavy aggregate query it would otherwise pay twice per
request (gate + handler transaction, #1139). A **point write** that mutates a single child row
likewise resolves that child directly and reads the parent's scalars through the child's `@ManyToOne`
rather than loading the parent aggregate to stream it (`MissionParticipantService.checkIn` / `checkOut`
/ `updatePayoutPreference` via `getParticipant` + `participant.getMission()`, #1140).

**Acceptance**: `JobOrderServiceAssigneeAndListTest` (one batched stock query per page with no per-
material `SUM` on the list path, plus the in-memory sum reproducing the native per-bucket semantics
at each quality floor), `JobOrderMaterialStockRowQueryDataTest` (the batched projection runs on the
real Postgres schema, returns only order-linked rows, and its floor sum equals the native
`sumAmountByMaterialAndJobOrderAndMinQuality` aggregate), `ScopeKernelTest` (profit-eligibility
count runs once across repeated `canViewJobOrders()`), `UserMapperTest` (one membership lookup per
user within a request, direct-query fallback without one), `MissionServicePayoutTest` (check-in/out/
payout resolve the participant without an aggregate load), `UserMappingNoNPlusOneTest` (a
30-participant mission detail and a 50-user page map in the same statement count as a 5-participant
mission and a 10-user page), `UserMapperTest` (the primer seeds a page in two queries and the
Staffel entities load once per user), `PagedFindersNoCollectionFetchTest` (every formerly graphed
paged finder leaves its collection uninitialised; the fail flag is live; the cached role page arrives
initialised), `UserPlainLookupIntegrationTest` (`findPlainById` leaves `roles` lazy and a request
path using it still returns the roles, without a test transaction), `HangarImportServiceTest` (one
grouped per-type count per import), `OrgRoleManagementSecurityServiceTest` (one membership read per
request across verdicts), `OrgUnitBankResponsibilityServiceTest` (one statement for every Profit
Bereich), `JobOrderListLoadCatalogueRowsTest` (every job-order list load leaves the game items,
blueprints and materials of its lines uninitialised with readable ids, and reading them costs one
statement per type).

### REQ-DATA-004 — UEX duplicate companies of one brand merge onto a single manufacturer; the sync is per-company resilient

`manufacturer.abbreviation` is a short display code, **not** an identity key, and is therefore
**not UNIQUE** (dropped in `V158`). Identity lives on the UNIQUE `uex_company_id` / `scwiki_uuid`
and the UNIQUE human-canonical `name`.

UEX ships several **distinct** `/companies` records for the **same real-world brand** — different
ids, frequently different names, and the item-side vs. vehicle-side records split a brand's catalogue
across them. Observed in prod (v0.5.9): `87 "Esperia"` carried 43 items while `278 "Esperia
Incorporation"` carried the 7 ships + 15 more items; likewise `70 "Denim Manufacture Corporation"` /
`287 "DMC"` and `62 "Covalex Shipping"` / `293 "Covalex"`. `V158` stopped the original
abbreviation-`UNIQUE` crash by letting each such company keep its own row, but that **split the
brand**: the item sync resolves the manufacturer by `id_company` and the vehicle sync by
`id_company` too, yet the two surfaces reference *different* ids for the same brand, so no single row
keyed on one `uex_company_id` could serve both.

A manufacturer therefore **may own many UEX company ids** via the `manufacturer_uex_company` alias
table (one `uex_company_id` → one `manufacturer`). The item and vehicle syncs resolve the
manufacturer **through that alias table** (ADR-0023), so every id-variant of a brand reunites on one
row.

Consequences that must hold:

- The UEX manufacturer sync upserts **each company in its own `REQUIRES_NEW` transaction** (via the
  `self`-proxy `…WithinTransaction` pattern — see [`backend-concurrency.md`](../agents/backend-concurrency.md)), so one row that fails
  rolls back only itself and the remaining companies still commit. A bad row may be counted as
  *skipped*; it may never roll back the batch.
- The feed is processed in **ascending `id` order**. The **canonical** company of a brand — the
  lowest `uex_company_id` — owns the row's display identity (`name` / `abbreviation` /
  `uex_company_id`). Every other company of the brand (matched by name or shared abbreviation)
  **merges** into that row: it registers its id in the alias table and only OR-s the
  `is_item_manufacturer` / `is_vehicle_manufacturer` flags; it **never** overwrites the canonical
  identity (this is what keeps the result ping-pong-free across runs). A row still unclaimed
  (`uex_company_id IS NULL`, a legacy hand-seeded / P4K-only row) is adopted as canonical by the
  first matching UEX company.
- A company that no alias, name or code places joins the row holding a P4K GUID its name names,
  and a row UEX created beside such a row is merged into it (REQ-DATA-045).
- Any lookup of a manufacturer by abbreviation must be duplicate-tolerant (deterministic
  `findFirst … ORDER BY created_at`), never a bare `Optional` derived query that would throw
  `IncorrectResultSizeDataAccessException` once a P4K- or hand-seeded row shares a code.
- `V162` is the one-time reconciliation: it creates the alias table, collapses the existing
  duplicate rows onto the lowest-id canonical (repointing the `ship_type` / `game_item` FKs, carrying
  the SC Wiki / P4K links over, OR-ing the flags) and seeds the alias table.

**Acceptance** (`UexManufacturerServiceTest`, `V162MigrationTest`): two companies sharing an
abbreviation merge onto one row with both ids aliased to it and the flags OR'd; the canonical
identity is not hijacked by the duplicate; a single failing company does not abort the rest of the
batch; the abbreviation fallback still adopts a legacy short-named row; the `V162` dedup repoints
child FKs and carries cross-source links onto the surviving canonical row.

### REQ-DATA-005 — the UEX syncs isolate each row (or chunk) in its own transaction

Each universe-catalogue chunk batch-reads existing UEX identities and name fallbacks once.
Lookup count scales with chunks rather than DTOs. Terminal name fallback still adopts only an
unclaimed row in stable local-id order. A failed chunk rebuilds every index in each isolated
row-recovery transaction; no managed entity crosses transaction boundaries.

UEX assigns the **same in-game `uuid`** to several distinct item ids (a base item and its
skins/variants — e.g. ids `879`/`5457`/`5458` all carry the MaxLift tractor-beam uuid). `game_item`
keeps `external_uuid` `UNIQUE` (the cross-source join key), so such a row can collide with
`uk_game_item_external_uuid`. The UEX item sync therefore upserts **each item in its own
`REQUIRES_NEW` transaction** (the `self`-proxy `…WithinTransaction` pattern), so a colliding row
rolls back only itself and the rest of the catalogue still commits.

The reason this is mandatory: when the whole `syncItems()` run was a single transaction, the *first*
`external_uuid` violation poisoned the shared Hibernate session, and every subsequent item's
autoflush re-threw the dead insert — the entire run rolled back (observed in prod: 3376 cascade
failures, no `Finished` line, the item catalogue frozen for weeks).

Per-item isolation keeps the catalogue healthy but does not stop a sibling that shares a uuid from
failing *every* run on its own. So the upsert also **declines a colliding backfill**: a row resolved
by `uex_item_id` whose `external_uuid` is still null is given the incoming uuid only when no other
row already owns it; otherwise `external_uuid` stays null, the row keeps its `uex_item_id` key, and
every other UEX column still syncs. Without this guard the loser sibling (e.g. UEX item `4752`, the
"Pulse Greycat Laser Pistol" skin) logged a `uk_game_item_external_uuid` ERROR on each sync and never
updated any of its own columns.

A declined backfill is the **expected, permanent steady state** for a shared-uuid sibling, not a
fault: no admin action can make two rows own one UNIQUE `external_uuid`. It is therefore logged at
`DEBUG` (not `WARN`) so a production run at `INFO` stays clean, and the run instead reports a single
aggregate `sharedUuidDeclined` count on both the `Finished …` summary line and the
`SYNC_RUN_SUMMARY` event — one number per run rather than one warning per sibling per sync (#1205).

**Acceptance** (`UexItemSyncServiceTest`): each item upsert runs through the `self` proxy; the
per-item `catch` keeps the run going past a failure so the remaining items still persist; an incoming
uuid already owned by another row leaves the row's `external_uuid` null instead of throwing; and the
run summary carries the `sharedUuidDeclined` count of such rows.

**Extended to every UEX sync on 2026-09-22 (BE-PERF-09).** The item sync was the only one isolated;
every other UEX sync held one read-write transaction around its HTTP fetch and all of its rows — the
commodity sync around two fetches and the whole price matrix — so a pooled connection idled while
UEX answered, each row paid up to three lookups plus an auto-flush of the growing context, and one
row the database refused rolled the entire catalogue back. Now:

- **No transaction spans an HTTP call.** Every UEX sync method is `Propagation.NOT_SUPPORTED`; the
  fetch runs with no transaction open, and a bulk statement that needs one (an orphan sweep, the
  stale-price sweep, an audit summary) gets its own.
- **Rows are written by `SyncChunkWriter`**: chunks of 500, each in its own `REQUIRES_NEW`
  transaction; a chunk that fails is rolled back and replayed row by row, so the refused row fails
  alone and its siblings commit. Counts come from the per-row results, never from side effects,
  because a replayed chunk runs its rows twice.
- **The matrices resolve against preloaded id maps** (`UexMatrixLookups`): the commodity-price,
  item-price and refinery-yield syncs read the parent, terminal and existing-row ids once per run —
  one query each — and load a chunk's existing rows with one `findAllById`; the item sync reads its
  manufacturer and ship-type ids the same way. The maps hold ids, never entities (the 2026-09-06
  lesson: an entity does not survive its transaction), and a row created during the run is recorded
  in them so a later chunk or a replay updates it instead of inserting a duplicate.
- The small topology catalogues (cities, factions, planets, …, star systems, categories, vehicles)
  keep their per-row lookups — each row needs its own entity for the update anyway, and the tables
  are a few hundred rows — but write through the same chunk writer.

**Acceptance** (`SyncChunkWriterTest`, `UexItemPriceSyncServiceTest`, `UexCommodityServiceTest`,
`UexRefinerySyncServiceTest`, `UexItemSyncServiceTest`, `UexSyncNotModifiedTest`): one transaction
per chunk on the happy path; a failing row rolls back alone while its siblings commit, in the chunk
writer and in both price syncs; no per-row parent / terminal / existing-row lookup on the matrix
paths; a pair repeated in the feed updates one row; the 304 and empty-feed paths are unchanged.

### REQ-DATA-017 — every hot predicate and foreign key has a covering index

> **Renumbered 2026-09-22:** this requirement was `REQ-DATA-006` until 2026-09-22; that id also named the Discord account link on the user in [`discord-integration.md`](discord-integration.md), which keeps it.

A query predicate on the read path, and every foreign-key column, must be backed by an index;
falling back to a sequential scan on a growing table is a defect. New indexes ship as a Flyway
`V<n>` migration (indexes are access paths only, so they do not affect `ddl-auto=validate`) and
get a spot-check assertion in `DatabaseIndexMigrationTest` (the canary that proves Flyway ran and
produced the DDL). Prefer a **partial index** when the hot set is a small slice of a large table
(status/lifecycle filters), so the index stays proportional to the live set rather than the
history.

`V175` is the round-three backfill (after the V34 / V92 / V122 sweeps) and adds:

- `idx_job_order_assignees_user_id` — the V147 composite `UNIQUE (job_order_id, user_id)` leads
  with `job_order_id` and cannot serve a `user_id`-only lookup.
- `idx_bank_posting_holder_id` — the V153 `(account_id, holder_id)` index leads with `account_id`,
  so the holder-distribution / `holderTotal` aggregate scanned the unbounded append-only ledger.
- `idx_bank_transaction_initiated_by`, `idx_app_user_approved_by_id` — foreign keys with no
  covering index (user-deletion integrity / approver back-references).
- `idx_app_user_pending_approval` — partial `WHERE approval_status = 'PENDING'` on `created_at`,
  matching `findByApprovalStatusOrderByCreatedAtAsc` (filter + oldest-first order, no sort).
- `idx_job_order_active_priority` — partial `WHERE status IN ('OPEN','IN_PROGRESS')` on
  `(priority ASC NULLS LAST, display_id DESC)`, matching `findAllActiveWithMaterials` so the active
  board stays constant-cost as terminal orders accumulate.

**Acceptance** (`DatabaseIndexMigrationTest`): each `V175` index is present in the live Postgres
test schema, and the two partial indexes additionally have their `WHERE` predicate and key ordering
pinned (via `pg_indexes.indexdef`) so a later migration cannot silently narrow the predicate or flip
a sort while keeping the index name.

**The foreign-key half is a gate since 2026-09-22** (BE-PERF-10). `ForeignKeyIndexCoverageTest` reads
every foreign key of the Flyway-built schema from `pg_constraint` and fails for any whose columns are
not the **leading** columns of a valid index on the referencing table — non-partial, or partial on
exactly `<column> IS NOT NULL` (every constraint and "children of" lookup is `column = ?`, which
implies that predicate). A composite index led by another column does not count, and neither does a
partial index with a business predicate: those two shapes are how 38 foreign keys escaped the
migration-reading sweeps (V34 / V92 / V122 / V175). `V245` indexes all 38 — a partial `IS NOT NULL`
index for a nullable key, a plain one otherwise. An exception goes into the test's allow-list with a
written reason; it is empty.

**Acceptance** (`ForeignKeyIndexCoverageTest`, `DatabaseIndexMigrationTest`): the sweep reports no
uncovered foreign key, its canary proves it reads the schema (more than a hundred foreign keys,
`ship.owner_id` among them), and one `V245` index per shape is pinned by name and definition.

**An index must be reachable from the predicate.** An `OR` across arms that need different
indexes, or a cast on the indexed column, locks every index out. The restore path's
quantity-evidence lookup (`InventoryRestoreQueries.findQuantityEvidenceRowIds`) is therefore a
`UNION` of two arms. The first probes `idx_inventory_item_quantity_provenance` with one `@>` per
wanted origin or journal reference. The second is a primary-key lookup for an empty-provenance row
named by its own id, and an origin that is no UUID matches no row.

**Acceptance** (`InventoryQuantityEvidenceLookupIntegrationTest`): with sequential scans off, the
GIN index serves the origin and journal-reference arms, and the empty-row arm reads exactly one
primary-key entry per wanted part. The lookup returns overlapping intervals only, keeps an empty
row within its stored amount, and returns each id once, ordered by id.

`V486` fits the catalogue's hot reads, measured in production `pg_stat_statements`, and removes
indexes that only cost writes:

- `idx_game_item_uex_game_version_seen` — partial `WHERE uex_game_version_seen IS NOT NULL`, so the
  per-minute "P4K import due" gauge (`findDistinctUexGameVersions`) reads a handful of index entries
  instead of the whole `game_item` heap.
- `idx_game_item_stat_source_item` — `(source, game_item_id)`, matching the per-source
  stat-coverage gauge (`countItemsWithStatsBySource`).
- `idx_game_item_name_lower` — `lower(name)`, so every key of the exchange's item lookup
  (`findExchangeKeyRows`, REQ-XCH-012) has an index. That lookup compares class names as
  `UPPER(class_name)`, the expression of `idx_game_item_class_name_upper`; one `LOWER` arm without
  an index turns the whole `OR` into a sequential scan.
- Fourteen indexes whose key leads a primary key, unique constraint or wider index of the same
  table are dropped, and six that no query reads through: no predicate matches their expression, or
  their table stays too small for the planner to choose an index.

**Acceptance** (`DatabaseIndexMigrationTest`, `ExchangeItemKeyLookupPlanIntegrationTest`): the three
indexes are pinned by definition; the dropped ones are absent, and each redundant key still leads
an index without a predicate; with sequential and plain index scans disabled, the exchange's item
lookup scans the index behind every one of its seven keys and still finds an item by its class name
in any case.

**A query must keep the index usable.** An index the query shape keeps the planner from using is as
much a defect as a missing one. The alias-resolving batch lookups of the catalogue
(`GameItemIdentityReferencesImpl`, `MaterialIdentityReferencesImpl`,
`ShipTypeIdentityReferencesImpl`) take the requested ids and the redirect targets as one
`IN (… UNION …)` over the primary key, without `DISTINCT`: the semi-join returns no entity twice. An
`OR` between a plain `IN` and a sub-select scans the whole table. So does a `DISTINCT` over every
column, which the planner answers with a hash join over a full read.

**Acceptance** (`IdentityReferencesPrimaryKeyLookupTest`): on an analyzed fixture of 500 entity and
500 redirect rows, with sequential scans disabled, each batch lookup and each single-id lookup of
a game item or ship type scans the entity's and the redirect table's primary keys. It reads at most
two rows of either table per requested id from the heap and every index together. It still
resolves a retired id to its survivor.

### REQ-DATA-007 — Slow-changing global catalogues are served from the frontend per-domain caches

A backend list that is **global** (no per-principal variance) and **slow-changing** is fetched through
`BackendApiClient.getCached(...)` — a per-domain Caffeine cache — not a plain `get(...)` on every render.
The canonical case is the **squadron catalogue** (`GET /api/v1/squadrons?size=1000&sort=name,asc`): it is
read on **every** authenticated render by `OrgUnitContextAdvice.availableSquadrons()` and by the page
controllers that cache the identical catalogue, so it is fetched at most once per TTL app-wide.

**Type-safe allowlist (FE-CACHE-1).** `getCached` takes a `CachedCatalog` enum constant, **not** a raw
URI string — the `getCached(String, …)` overloads were removed. Each constant pins its exact request URI
and its invalidation domain; the cache key is the constant and the number of evictions of its domain.
This makes the unsafe state **unrepresentable**: a per-principal URI (`/api/v1/users/me`, `/api/v1/me/capabilities`,
`/api/v1/org-units/me/active`, `/api/v1/org-units/me/switchable`) cannot be cached because no constant names it, and adding one is a
reviewable, spec-gated act. Every `CachedCatalog` is verified global (no `sub` / role /
`X-Active-Org-Unit-Id` / redaction variance). Each constant also declares its **fetch mode**: a
paged catalogue consumed as "the whole list" is marked `Fetch.PAGE_WALK` and assembled complete by
a page walk *inside* `getCached` before the single cache write, so the cache can never serve a
silently truncated catalogue app-wide (REQ-ADMIN-003 in
[`admin-catalog-completeness.md`](admin-catalog-completeness.md), ADR-0103).
`FrontendCacheSplitTest` pins the URIs **and** fetch modes so a refactor cannot silently change a
cache target or re-truncate a walked catalogue.

**Per-domain split (FE-CACHE-2).** Catalogues no longer share one `staticData` cache that any admin
mutation dropped wholesale (a squadron toggle cold-starting the 10 000-row terminal list, the material
lists, …). Each `CacheDomain` (`squadronCatalogue`, `orgUnitCatalogue`, `materialCatalogue`,
`terminalCatalogue`, …) is its own named Caffeine cache, routed by `CatalogCacheResolver`; a mutation
calls `backendApiClient.evict(CacheDomain…)` with the domain(s) it changed, so eviction blast-radius is
one domain, not all. The shared `AdminMissionDataPageController.okOrRelay` AJAX helper and the
settings writer keep the coarse `clearStaticDataCache()` (→ `evictAllCatalogues()`) fallback: where the
changed domain set is not cleanly known at the call site, **over-eviction is always safe, whereas a
wrong narrow evict would strand stale data**. Single-domain admin writers whose changed domain _is_
cleanly known (material, location, terminal, P4K-import apply, …) instead call the precise
`evict(CacheDomain…)`. Every domain cache keeps `recordStats()`, so the
`cache_*` Prometheus meters and monitoring panels light up per domain (REQ-OBS-005/-006). Each domain
carries its **own** `expireAfterWrite` TTL (`CacheDomain.getTtl()`): **6 h** for pure reference
catalogues (materials, locations, ship types, terminals, …) and **2 h** for the org-structure catalogues
(squadrons, org-unit pickers) and settings. The TTL is only a backstop — freshness comes from the
per-mutation evict, so the longer TTLs trade a negligible staleness risk (bounded by the TTL only if an
evict is missed, or by a future >1-replica deployment per CACHE-DIST-01) for far fewer refetches of the
large catalogues.

Invariants that must hold:

- **Cacheability is gated on eviction.** A catalogue may be cached **only** if every admin mutation of
  it evicts its domain cache — via `evict(CacheDomain…)` for the precise domain(s), or the coarse
  `clearStaticDataCache()` fallback where the domain set is not cleanly known — so no user sees a list
  more stale than the last mutation. Squadron lifecycle changes (`AdminMissionDataPageController` coarse;
  `SquadronAdminProxyController` precise `evict(SQUADRON, ORG_UNIT)`) evict, so the squadron catalogue is
  cacheable.
- **An eviction also covers a read that is under way.** Every eviction of a domain changes the cache
  keys of its catalogues, so an answer the backend gave before the change is never served to a later
  read (`CatalogueEvictionDuringReadTest`).
- **The same rule enrols the job-order age thresholds.** `GET /api/v1/orders/settings` (`ageYellowDays`,
  `ageRedDays`, one cached entry `SETTINGS_JOB_ORDER`) holds two global, slow-changing settings read
  through `getCached` on the orders list and detail renders (`JobOrderPageController`). The typed read
  replaced the two reads of `GET /api/v1/settings/{key}` in wave 6 of the API cut; that key store stays
  the admin page's read and write path (`SettingsBackendClient`), with the optimistic-lock versions;
  both of its reads are ADMIN-only (REQ-SEC-083). Their sole writer is `AdminSettingsPageController`, which
  calls the coarse `clearStaticDataCache()` on every save — on **both** the classic redirect handler and the
  AJAX twin, in a `finally` around the per-setting PUTs so even a **partial save** (an early setting PUT
  lands, a later one throws) still drops the cache rather than stranding the persisted threshold until
  the TTL. Caching them is therefore allowed under the eviction gate above.
- **Every SpecialCommand lifecycle mutation evicts precisely**: `AdminSpecialCommandsPageController`'s
  create / update / soft-delete / re-activate (classic **and** AJAX twins) call
  `evict(SQUADRON, ORG_UNIT)`, because an SK's name / shorthand / active fields feed the cached
  org-unit pickers below.
  Member-roster mutations (add / remove / flags / lead) change none of those fields, so they deliberately
  do **not** evict. The admin switcher no longer reads an SK catalogue at all: since ADR-0151 it asks the
  per-principal `GET /api/v1/org-units/me/switchable`, which is never cached.
- **The active-org-unit owner pickers (`/api/v1/org-units/active`, `/api/v1/org-units/active-all-kinds`)
  are cached.** Both return a **global** catalogue (all active org units, no per-principal / per-active-
  org-unit-header / redaction variance — the endpoints do no scope filtering), so the URI-keyed cache is
  safe. `/active` (Staffel + SK) is read on every mission-detail render (`MissionPageController`) and
  every Job-Order render (`JobOrderPageController.fetchActiveOrgUnitOptions`); `/active-all-kinds`
  (+ Bereich + OL) on every bank-management render (`BankManagePageController`) and the authenticated
  Job-Order requesting picker. Their eviction gate is complete: Squadron writes
  (`AdminMissionDataPageController` coarse, `SquadronAdminProxyController` `evict(SQUADRON, ORG_UNIT)`),
  SK writes (`evict(SQUADRON, ORG_UNIT)`, above) **and** Bereich/OL writes
  (`AdminOrgStructurePageController` create-Bereich / create-OL / re-parent, `evict(ORG_UNIT)`) all drop
  the `ORG_UNIT` domain, so a picker never shows an org unit more stale than the last mutation.
- **The reference catalogues cached for the pickers evict their own domain on every admin write.** Each
  single-purpose admin write path calls the precise `evict(CacheDomain…)` for the one domain it changes,
  so a stale list never survives the mutation: `AdminMaterialsPageController`'s create and field-edit AJAX
  writers evict `MATERIAL` **unconditionally on every `updateType`** — a former `updateType` guard skipped
  `CATEGORY` / `REFINED` / `QUANTITY_TYPE` edits and stranded those lists until the TTL;
  `AdminLocationsPageController`'s visibility / home-location toggles (classic **and** AJAX) and
  `AdminStarmapController`'s writes evict `LOCATION` and `STARMAP`; `AdminUexPageController`'s
  terminal-visibility toggle (classic **and** AJAX) evicts `TERMINAL` and `STARMAP`, a shop's terminal
  link (`AdminShopsController`) `STARMAP`. The async P4K import
  (`AdminP4kImportPageController.applyJob`) evicts the five domains its apply rewrites —
  `evict(MATERIAL, MANUFACTURER, SHIP_TYPE, ITEM_CATALOG, STARMAP)` — at **apply-enqueue** time:
  the apply runs as an async backend job, so the eviction is deliberately eager; the brief window in which
  a concurrent read could re-cache pre-apply data is bounded by the domain TTL and the action is rare and
  admin-only. The ship-type and manufacturer visibility toggles of `/ship-data` (classic **and** AJAX)
  evict through the backend instead: `ShipTypeService` and `ManufacturerService` announce the global
  `catalogue` room after the commit (`CatalogueChange`), and the Redis consumer of every frontend
  instance evicts `SHIP_TYPE` and `MANUFACTURER` with the other source catalogues below.
- **The starmap's objects are a catalogue of their own** (`STARMAP`, `starmapCatalogue`, REQ-MAP-013).
  One entry holds all systems and is handed out per system. A P4K APPLY, a UEX sync that changes places,
  terminals or jump connections, and an admin's change to a map object, link, storage place, shop or
  terminal evict it. It holds no price and no stock.
- **Per-principal calls are never URI-cached.** `/api/v1/users/me`, `/api/v1/me/capabilities`,
  `/api/v1/org-units/me/active`, `/api/v1/org-units/me/switchable` and `/api/v1/me/layout` share a URI across users; a URI-keyed cache would cross-contaminate
  them, so they remain plain `get(...)`.
- **The eviction guarantee holds only under single-instance deployment (CACHE-DIST-01).** Caffeine is
  per-JVM: both the frontend catalogue caches and the backend master-data caches evict only the local
  JVM's copy. This "no user sees a list more stale than the last mutation" guarantee is airtight
  **because prod runs exactly one frontend and one backend container** — each is a single Quadlet unit
  with a fixed `ContainerName=` (`quadlet/systemd/{frontend,backend}.container`, generated from the fixed
  `container_name` in `docker-compose.yml`), and `scripts/deploy.sh` restarts it in place rather than
  scaling out. **Scaling either module to more than one replica breaks this**: a peer would serve entries up to
  the TTL stale after another replica's mutation. Horizontal scale-out is therefore gated on first
  replacing the eviction-sensitive caches with a shared / broadcast eviction scheme (preferred: a Redis
  pub/sub evict-broadcast keeping Caffeine as the local read path) — see
  [ADR-0074](../adr/0074-cache-invalidation-per-instance-caffeine.md), deferred and **not** built while
  the topology is single-instance.

**Acceptance** (`OrgUnitContextAdviceTest`): `availableSquadrons()` routes the squadron catalogue
through `getCached`, never a plain `get`; the switcher asks `/api/v1/org-units/me/switchable` and touches neither
the squadron nor the SpecialCommand catalogue. (`AdminSpecialCommandsPageControllerMvcTest`): every
SK lifecycle mutation — create / update / delete / activate (classic and AJAX) — evicts `SQUADRON`
and `ORG_UNIT`, while a member-roster mutation does not. (`AdminSettingsPageControllerMvcTest`): every settings save — classic
and AJAX, including a partial save where a later PUT throws — clears the catalogue caches.
(`AdminMaterialsPageControllerTest`): a material create and a field-edit AJAX write — including a
`QUANTITY_TYPE` edit that the former `updateType` guard skipped — evict `MATERIAL`, while a rejected
create does not. (`AdminLocationsPageControllerTest`): the visibility / home-location toggles evict
`LOCATION` and `STARMAP`. (`AdminUexPageControllerTest`): the terminal-visibility toggle (classic and
AJAX) evicts `TERMINAL` and `STARMAP`. (`AdminShopsControllerMvcTest`): a changed shop link evicts
`STARMAP`, a refused one does not. (`AdminP4kImportPageControllerTest`): an apply evicts
`MATERIAL, MANUFACTURER, SHIP_TYPE, ITEM_CATALOG, STARMAP`. (`CatalogueVisibilityLiveSyncTest`): a committed
ship-type or manufacturer visibility change announces the `catalogue` room, a rolled-back one does
not. (`RedisLiveSyncFanoutTest`): that frame evicts `SHIP_TYPE` and `MANUFACTURER`.

A committed source catalogue change invalidates `MATERIAL`, `LOCATION`, `SHIP_TYPE`,
`REFINING_METHOD`, `TERMINAL`, `MANUFACTURER`, `ITEM_CATALOG` and `STARMAP` in the frontend Redis consumer
before browser rooms receive the notification. Org-structure and unrelated settings caches stay
intact. The same ordering applies after a changed P4K APPLY and after a ship-type or manufacturer
visibility change; preview and no-op runs emit no data change. `FrontendCacheSplitTest` and Redis
fanout tests verify both the cache scope and ordering.

### REQ-DATA-008 — User deletion reassigns or clears every `app_user` FK that lacks an `ON DELETE` clause

`UserDeletionService.deleteUser(userId)` removes an ex-member (only users already gone from Keycloak).
**The precondition is verified twice**: against the persisted `in_keycloak` flag *and*, because that
flag is only a cached mirror that a swallowed sync error can leave stale at `false`, against Keycloak
itself via `KeycloakService.userExists`. That probe is **fail-closed** — only a clean `404` counts as
"gone"; an unreachable Keycloak, an expired admin token or a `5xx` propagates and aborts the
deletion. Without the second check a single swallowed sync error was enough for an admin to
irreversibly hard-delete an **active** member, which matters more now that the operation purges
rather than reassigns. Two callers skip only the live probe: the configured ingest gateway's service
account, whose two views disagree by construction, and account consolidation, which removes the
Keycloak user itself afterwards (`KeycloakPresenceCheck.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER`,
#1827). Before the terminating `userRepository.delete(user)`, **every foreign key
referencing `app_user(id)` that carries no `ON DELETE` clause (Postgres default `NO ACTION`) must be
explicitly reassigned or nulled in code** — otherwise the delete FK-fails with `SQLSTATE 23503`.
Foreign keys that declare their own `ON DELETE CASCADE` / `SET NULL` are handled DB-side and need no
code. The reassignment target is a surviving admin (never the user being deleted; resolved from
`findAllAdmins`, falling back to the current admin caller).

**The deletion is an orchestrator over participants** (plan §7.6). `UserDeletionService` checks the
preconditions, resolves the fallback admin, runs every `platform.api.UserErasureParticipant`
inside its one transaction — by phase (`DELETE`, then `REASSIGN`, then `UNLINK`), then by
position within the phase — clears the member's approval trail, registers the account in the
erasure register (REQ-DATA-048), writes the deletion's audit rows from the counts the participants
return and removes the account row. Each module that holds
member data owns its participant: `HangarUserErasureLock`, `MissionUserErasureLock` and
`JobOrderUserErasureLock` erase nothing and only take their locks, in that order, loaners and ships
first, before the locks on routes and flights (REQ-SEC-046); `MaterialExchangeOfferErasure`,
`InventoryUserErasure`,
`HangarUserErasure`, `PersonalInventoryErasureService`, `PersonalBlueprintUserErasure`
and `NotificationUserErasure` purge; `TradeRouteUserErasure` records how many saved and shared routes go with the
account; `LoadoutUserErasure` records how many loadouts go with the member's ships (`ship_loadout` cascades with
`ship`, REQ-LOADOUT-045), deletes the reports about them and takes name and text from the member's open reports
(REQ-LOADOUT-050);
`MissionOwnerReassignment` and `RefineryOwnerReassignment` hand shared aggregates to the
fallback admin; `OperationPayoutMemberUnlink`, `MissionMemberUnlink`, `JobOrderMemberUnlink`,
`MaterialAliasAuthorUnlink` and `SupplyUserErasure` clear back-references.
`BlueprintAliasAuthorUnlink` deletes the account’s private import mappings and unlinks its
attribution on choices it submitted for another account. Every
participant is `MANDATORY` (an `@ObserverSpi`, REQ-AUDIT-007). The order of statements is part of
the contract: the Materialbörse audits the offers on the member's Lager rows before those rows
go, and two participants of a phase never share a position. The audit rows
(`INVENTORY_PURGED_ON_USER_DELETION`, `PERSONAL_DATA_PURGED_ON_USER_DELETION`,
`REFINERY_ORDERS_REASSIGNED`, `USER_DELETED`) stay with the orchestrator, unchanged in type,
details and order (REQ-AUDIT-001).

Concrete handling, in order:

- **Purged** (the account's own data): `inventory_item.user_id` and `ship.owner_id` — the departing
  member's warehouse stock and hangar are deleted, not reassigned, so a leaving member's holdings
  leave with them instead of accumulating on an admin account. The three child tables of
  `inventory_item` (`inventory_job_order_allocation`, `inventory_mission_allocation`,
  `material_exchange_offer`) declare `ON DELETE CASCADE`, so the job-order and mission links and any
  open Materialbörse offer go with the row; `job_order_handover_item.inventory_item_id` is
  `ON DELETE SET NULL` (V58) so the handover history survives with its snapshot. Mission units
  survive without their ship: before the ships go, `HangarUserErasure` calls
  `ShipLeavesMissionsObserver#beforeOwnerShipsDelete`, and the mission module clears
  `mission_unit.ship_id` on every unit that carries one of them in one statement that bumps the
  unit's `version`, records `MISSION_UNIT_UPDATED` per unit and tells an unfinished mission's
  leadership (REQ-HANGAR-006). It reads the units as a projection and loads no ship or unit,
  because a managed entity that references the member aborts the deletion's flush. The column's
  `ON DELETE SET NULL` (V51) stays as the database's own guarantee. **Consequence, accepted deliberately:** `inventory_item.personal = false` is the shared
  squadron pool, in which `user_id` marks only the contributor — so this removes stock the org unit
  may still physically hold. That is the intended semantics as of this release; a member's
  contribution is not inherited by the squadron.
- **Purged** (the four identity columns): `personal_inventory_item.owner_user_id`,
  `personal_blueprint.owner_user_id`, `notification.recipient_user_id` and
  `notification_rule_selector.user_id` (named `*_sub` until V236 renamed them — ADR-0142 point 1, #1640). **Since V235 each carries a
  foreign key to `app_user(id)` with `ON DELETE CASCADE`** (ADR-0142 point 3, issue #1638), so the
  database removes them with the account. The explicit deletes stay: PostgreSQL reports no row count
  for a cascade, and those counts are what the `PERSONAL_DATA_PURGED_ON_USER_DELETION` audit event
  records. **The constraint is the guarantee; the statement is the number.**
  Until V235 none of them declared a foreign key, so nothing cascaded and no retention job
  reached them — the notification sweep only reaps *read* rows. Left in place they survived the
  account indefinitely (free-text notes included), became undiscoverable because every lookup is
  keyed by a subject no roster can still offer, and were silently re-adopted if the same Keycloak
  subject returned. The rule selectors additionally kept *manufacturing* new orphans: the engine
  returns the dead subject with no existence check and mints a notification row for it on every
  subsequent matching event. V227 purged what earlier deletions had already leaked; V235 re-runs
  that purge before adding the constraints (`ADD CONSTRAINT` validates the whole table, and a
  surviving orphan would abort the deploy) and recasts the `VARCHAR(64)` columns
  `personal_blueprint.owner_user_id` and `personal_inventory_item.owner_user_id` to `UUID` so they
  can reference the key at all. All four now hold `app_user.id` natively.
  `notification_rule_selector.user_id` also gained the partial index the cascade needs
  (`idx_notification_rule_selector_user`); the other three already led one.
  **A new user-identity column without a foreign key fails the build**:
  `UserIdentityColumnForeignKeyTest` sweeps `information_schema` for every column named `user_id`,
  `*_user_id` or `*_sub` and requires a foreign key to `app_user(id)`, a recorded exemption, or —
  for `app_user.discord_user_id`, which holds a Discord snowflake — a recorded statement that it is
  not a user id at all.
- **Purged by the database** (the exchange's member data, REQ-XCH-007/-008/-013/-017/-022/-034):
  the installations (a revoked one is the deny-list entry for its key), the client revocations, the
  change sequence, the write journal, the ship and loadout links, which client started a share, the
  keys of its loadout take-overs, the writes kept under their idempotency key (REQ-XCH-045) and an
  admin bulk undo's per-member skips —
  `exchange_installation`, `exchange_client_revocation`, `exchange_change`, `exchange_journal`,
  `exchange_ship_link`, `exchange_loadout_link`, `exchange_share_origin`, `exchange_loadout_take_over`,
  `exchange_refinery_order_link`, `exchange_keyed_write`,
  `exchange_bulk_undo_skip` (`V249`, `V252`–`V254`, `V256`, `V370`, `V593`, `V792`, `V798`) — each reference
  `app_user(id)` with `ON DELETE CASCADE` and go with the account; `UserIdentityColumnForeignKeyTest`
  holds them to it like every other `user_id` column. The bulk-undo run itself stays and keeps its
  counts; its `requested_by` is `ON DELETE SET NULL` (`V256`).
- **Reassigned to the admin** (shared aggregates that must outlive the member):
  `refinery_order.owner_id`, `mission.owner_id`, and — paired with the last — the 1:1 companion
  `mission_ownership.owner_id`. These are not account data: they carry operation finances and
  mission history that stay readable after the member leaves. The companion (V63, FK-less
  `owner_id`) **must follow `mission.owner`**: the mission survives the delete (its owner moved to
  the admin), so the `ON DELETE CASCADE` on `mission_ownership.mission_id` never fires to clear the
  row, and a dangling `owner_id` would FK-fail. It is reassigned (not nulled / row-deleted) so the
  companion keeps mirroring `mission.owner`; the bulk update must not bump
  `mission_ownership.version` (the owner association is excluded from the parent's optimistic lock).
- **Unlinked / cleared** (reversible or audit-only references): `mission_managers` and
  `job_order_assignees` via the join-table deletes (`removeManager` / `removeAssignee`, also
  `ON DELETE CASCADE`); `mission_participant.user_id` and the member's own `comment` via
  `unlinkUser` (both set null; the participant row with its times, job wishes and payout
  preference survives for the payout split); `material_claim.claimed_by_user_id` (V131, FK-less,
  audit-only) via `unlinkClaimedByUser` (set null — re-pointing it at the admin would falsely
  attribute the claim, and the claim is a live independent aggregate that must survive).
- **Re-keyed** (identity held as text, no foreign key): `operation_payout_status.participant_key`
  holds a member's id as text. `OperationPayoutMemberUnlink` runs before `MissionMemberUnlink`
  and moves each such mark to `deleted_<participantId>` of the member's first participation in the
  operation's missions — the key the payout calculation gives that participation once the link is
  gone, so a paid mark stays on its row — or to `deleted_<statusId>` when the operation holds no
  participation of the member. `MaterialAliasAuthorUnlink` clears the account id in
  `material_external_alias.created_by` so the alias keeps resolving. Personal blueprint choices
  are deleted with the account. Approved global mappings have their own rows (REQ-INV-014).

**The deleted-user placeholder.** A participant row whose `user_id` was nulled by `unlinkUser`
carries no name: `guest_name` — the column that holds an **external** participant's free-text name
(ADR-0159 decision D4; the column keeps its name, the concept is no longer a "guest") — is populated
only on that branch of sign-up, never for a user-linked row. `user_id IS NULL AND guest_name IS NULL`
is therefore an unambiguous marker for "this was a deleted account", and every render site resolves
it to `mission.participant.deleted` ("Gelöschter Nutzer" / "Deleted user") instead of an empty cell.
Two behaviours hang off the same discriminator: the roster's "Extern" chip and the edit/delete
actions available on an external row are both narrowed to `guest_name != null`, so a deleted account
is neither mislabelled as external nor made editable by everyone. `OperationPayoutCalculator.participantKey` returns
`deleted_<participantId>` for such a row — without it the key was `null`, the row dropped out of the
payout breakdown entirely, and the percentages and aUEC of an **already-settled historical**
operation silently recomputed whenever some unrelated member was deleted, redistributing expenses
the deleted member had advanced onto everyone else.

> [!danger] A null `participantName` is a **contract value** — every comparison over it must be
> null-safe
> Giving the row a key put it back into the payout breakdown, and its name is `null` by design:
> `OperationPayoutDto` documents that as the signal the clients render their deleted-user
> placeholder from. `OperationPayoutService` then sorted the rows with
> `String.CASE_INSENSITIVE_ORDER`, which throws on null — so **one** deleted account inside an
> operation returned `500` from `GET /operations/{id}/payouts` for every caller. The Operation
> detail builds its head from that read, so both the web and the app showed an empty screen naming
> no cause (found in production, 2026-09-08; fixed with `Comparator.nullsLast`, deleted rows last).
>
> The rule this leaves behind is not "avoid the null" — filling it in would break the placeholder
> the render sites depend on. It is that a nullable-by-contract field must never be handed to a
> comparator, collator or `Map.Entry` sort that assumes otherwise.

**Audit.** The deletion records `USER_DELETED` (domain `ROLE`) unconditionally as the marker for an
operation that mutates several audited areas at once, plus the per-area summary events
`INVENTORY_PURGED_ON_USER_DELETION`, `PERSONAL_DATA_PURGED_ON_USER_DELETION` and
`REFINERY_ORDERS_REASSIGNED` when their row counts are non-zero (REQ-AUDIT-001). Payloads carry ids
and counts only. `INVENTORY_OWNER_REASSIGNED` is retained as `@Deprecated` but no longer emitted:
`audit_event.event_type` stores the enum name, so removing the constant would make historical rows
unreadable.

**A DB-side `ON DELETE CASCADE` row must not be loaded into the persistence context before the
delete.** The cascade is executed by PostgreSQL, and Hibernate never learns about it — so any entity
whose row the cascade removes stays *managed* and keeps its `@ManyToOne User` reference pointing at
the just-removed user. The flush that follows `userRepository.delete(user)` then aborts with
`TransientPropertyValueException` before a single statement reaches the database, which surfaces as a
plain HTTP 500 and looks nothing like the `23503` this requirement otherwise guards against. Any
collaborator invoked between the reassignments and the delete must therefore resolve what it needs
through a **bare-id projection**, never by loading the cascade-owned entity. The live instance is
`OrgUnitBankResponsibilityService.snapshotResponsibleHoldersForUser`, which takes the REQ-BANK-034
responsible-holder snapshot immediately before the delete and resolves the user's org units via
`OrgUnitMembershipRepository.findOrgUnitIdsByUserId` (projection) rather than `findAllByIdUserId`
(entities). Loading them was the production regression: deleting any user who still held an org-unit
membership — nearly every user — returned 500.

`mission_finance_entry` carries **no** direct `app_user` FK (the V40 `user_id`/`fk_mfe_user`
`ON DELETE RESTRICT` pair was dropped in V41 in favour of `mission_participant_id`
`ON DELETE CASCADE`); it reaches a user only through `mission_participant.user_id`, already nulled by
`unlinkUser`. The approval self/audit FKs added in V173 carry no `ON DELETE` clause either and are
cleared before the delete: the subject's own `user_approval_event` rows are deleted, rows the account
decided keep their audit but lose `decided_by_id`, and other users' `app_user.approved_by_id`
back-pointers to it are nulled (REQ-SEC-017 in [`discord-integration.md`](discord-integration.md)).

**Acceptance**: `UserDeletionServiceTest` (Mockito) verifies the companion reassignment and the
material-claim unlink are invoked, and that both run before `userRepository.delete`;
`UserDeletionForeignKeyIntegrityTest` (real Postgres) deletes a user who owns a mission and stamped a
material claim and asserts no `23503`, the mission + its companion are reassigned to the same admin,
and the claim survives with a null stamp. The same class additionally deletes a user who still holds
an org-unit membership and asserts the flush raises no `TransientPropertyValueException` and that the
DB cascade removed the membership row. `UserDeletionEndStateTest` (real Postgres) deletes a member
who owns rows in every store next to a second member whose rows must stay, and pins the end state
of every table and the audit rows with their order and exact details;
`UserDeletionShipReleaseIntegrationTest` (real Postgres) deletes a member who owns a mission and
whose ships sit in units of an open and a completed mission, and asserts the flush succeeds, every
such unit loses its ship with a `version` bump and a `MISSION_UNIT_UPDATED` row, another member's
unit is untouched, and only the open mission's units are announced, never to the member;
`UserErasureOrderTest` pins
the participants' run order and the uniqueness of the positions; `UserDeletionServiceTest` runs
fake participants through the orchestrator (phase and position order, summed counts, audit
details, refusals run none); each participant has a unit test.

**Enforced by:** `UserDeletionService.deleteUser` (explicit ordered reassignment),
the `UserErasureParticipant` implementations (`platform.api`),
`MissionOwnershipRepository.updateOwner`, `MaterialClaimRepository.unlinkClaimedByUser`,
`db/migration/V63` (companion table without auto-cascade on `owner_id`),
`OrgUnitMembershipRepository.findOrgUnitIdsByUserId` (projection-only snapshot seam),
`ShipLeavesMissionsObserver#beforeOwnerShipsDelete` with `MissionUnitRepository.findShipReleasesByShipOwnerId`
(projection) and `#releaseShipsOfOwner` (set-based release of the member's ships),
`GdprParticipantCoverageTest` (every non-cascading foreign key to `app_user` is a step the
deletion is checked to call, REQ-DATA-021).

### REQ-DATA-009 — A global query timeout and a lock timeout bound every query and every lock wait (finding SEC-03)

Every Hibernate-issued query — JPQL, Spring-Data derived, `@Query` (including `nativeQuery`),
`@Modifying` bulk updates, and pessimistic-lock waits — is bounded by a global execution timeout
(`spring.jpa.properties.jakarta.persistence.query.timeout`, default **30 s**, overridable via
`APP_DB_QUERY_TIMEOUT_MS`). Without it a single heavy request can hold one of the Hikari pool's
connections for the query's full duration — the Hikari timeouts only bound pool *acquisition*, not
query *execution* — so a handful of concurrent heavy reads can exhaust the pool and stall the API
(SEC-03). This is the complement to the `PaginationUtil` page ceiling (REQ-API-005: 1 000 by
default, 100 000 on the reviewed opt-outs such as the material × terminal price matrix
`/api/v1/materials/matrix?size=100000`): the opt-outs legitimately "load all" in one request, so the
*time* a fetch may run — not only the *number of rows* it may ask for — is the enforceable bound.

The query timeout is a **Hibernate** property, so it reaches Hibernate's queries only: not the
`INSERT`, `UPDATE` and `DELETE` of a flush, nor the statements of a `JdbcTemplate`. The value is
generous so legitimate load-all reads and batch syncs never trip it; environments with deliberately
long batch queries raise it via the env override.

**Every single wait for a lock ends as well.** Each connection of the serving backend's pool carries
PostgreSQL's `lock_timeout` (`app.database.lock.timeout`, default **25 s**, overridable in
milliseconds via `APP_DB_LOCK_TIMEOUT_MS`; `DatabaseLockTimeoutConfig`). It bounds row, table and
advisory locks alike, whatever sent the statement, so a write whose row another transaction holds
gives its pool connection back instead of waiting as long as the holder runs. A request whose
Hibernate statement runs into it is answered `409 PESSIMISTIC_LOCK` (alert
`BackendLockWaitsEnded`, REQ-OBS-011). A scheduled job records the failure in its own metric and
repeats with its next run; a P4K import ends as failed and is started again by an administrator. The
bound counts per wait, so a statement that waits for several locks one after the other can take
longer.

**A request that can write and meets the query timeout** rolls back whole and is answered
`409 PESSIMISTIC_LOCK` as well, which asks to try again; a read that meets it is answered `500`. The
write may have waited for several locks or been slow itself, so each one is counted and reported
apart from the lock waits (`BackendWriteQueryTimeouts`, REQ-OBS-011).

- **A transaction may set its own bound** with a transaction-local `lock_timeout` (the patch-change
  trigger 20 s, REQ-PATCH-005; a member write's wait for the loaner locks or for a ship 1.5 s,
  REQ-HANGAR-036, and for an item it names 1.5 s, an item merge 500 ms, REQ-DATA-034); the general one
  is back when it ends.
- **It is shorter than the query timeout**, so a single lock wait inside a query ends as one; the
  query timeout still ends a query whose waits and own work together reach it.
  A lock timeout that is not below the query timeout, which Hibernate rounds to whole seconds,
  fails the startup, so an environment that lowers `APP_DB_QUERY_TIMEOUT_MS` to less than 25.5 s
  lowers `APP_DB_LOCK_TIMEOUT_MS` as well.
- **A host sets both in `basetool.env`.** `docker-compose.yml` and the generated
  `backend.env.tmpl` pass them on with the application's defaults; an empty value is the default.
- **A timeout below one millisecond fails the startup**, because PostgreSQL reads `0` as no bound.
- **Migrations are bound by neither timeout.** Flyway connects outside the serving pool, in the
  one-shot step (REQ-DATA-051) as in the backend itself, so a long migration is never killed and
  waits for a lock as long as it takes.

**Acceptance**

- [x] A query that runs longer than the configured timeout is cancelled and surfaces as a
  `jakarta.persistence.QueryTimeoutException` rather than pinning the connection until it completes.
- [x] The `UPDATE` and `DELETE` of a flush, the flush at a commit, a `JdbcTemplate` statement, a row
  lock and an advisory lock each end after the lock timeout while another session holds the lock;
  the API answers what Hibernate throws then `409 PESSIMISTIC_LOCK`, also when a service flushed
  the `EntityManager` itself.
- [x] A write the query timeout ended is answered `409 PESSIMISTIC_LOCK`, counted, logged at WARN
  and reported by an alert; a read is answered `500`.
- [x] A transaction's own `lock_timeout` holds until it ends; the general one applies again after it.
- [x] Flyway's connections carry no lock timeout, and a timeout of zero is refused.
- [x] The startup fails unless the lock timeout is below the query timeout in whole seconds.
- [x] The backend's generated environment passes both timeouts with the application's defaults.

**Enforced by:** `QueryTimeoutConfigTest` (real Postgres `pg_sleep` exceeding a short configured
timeout), `DatabaseLockTimeoutConfigTest`, `GlobalExceptionHandlerTest`,
`PatchChangeQueryTimeoutTest` · **Code:** `ConcurrencyProblemHandlers#handleQueryTimeout`,
`spring.jpa.properties.jakarta.persistence.query.timeout` and `app.database.lock.timeout` in
`backend/src/main/resources/application.yml`, `DatabaseLockTimeoutConfig`, `DatabaseLockProperties`,
`DatabaseMigrationConfig`, `PaginationUtil.MAX_PAGE_SIZE` · **Security:** SEC-03

### REQ-DATA-010 — Shared repository abstractions for verbatim-duplicated query shapes (S5, #911)

Two query shapes were hand-copied across the repository layer rather than shared: the
case-insensitive-unique `name` exists-pair (16 declarations across 8 lookup-table repositories) and
the org-unit scope-predicate triple (the `:isAdminAllScope` / `:activeOrgUnitId` /
`:memberOrgUnitIds` clause from REQ-ORG-002, copy-pasted across the 6 aggregate repositories that
enforce it — Operation, Mission, Ship, RefineryOrder, InventoryItem, JobOrder). Both are now
centralised:

- **`repository.LookupTableRepository<T, IdT>`** (`@NoRepositoryBean`) declares
  `existsByNameIgnoreCase(String)` / `existsByNameIgnoreCaseAndIdNot(String, IdT)`; the 8 repositories
  whose exists-pair return type never varies (`StarSystem`, `ShipType`, `SpecialCommand`, `Squadron`,
  `Location`, `Manufacturer`, `JobType`, `Bereich`) extend it instead of `JpaRepository` directly and
  drop their own copies — Spring Data resolves the inherited derived query per concrete entity, so the
  generated SQL is unaffected. `findByNameIgnoreCase` stays declared per-repository (not lifted):
  its return type diverges (`Optional<T>` for a unique name, `List<GameItem>` for
  `GameItemRepository`, whose `name` is not unique), and a base interface method can only declare one
  return type.
- **One shared HQL scope predicate per aggregate, beside the aggregate's repository** (since 2026-10-12, option B1 confirmed by the owner): `mission.api.MissionScope#PREDICATE`, `hangar.api.ShipScope#TRIPLE`, `joborder.api.JobOrderScope#READ_PREDICATE` and `inventory.api.InventoryScope#TRIPLE` (the Materialbörse's offer repository splices the Lager's, so it is published), and `RefineryAccessPolicy#REFINERY_ORDER_SCOPE_TRIPLE` and `OperationAccessPolicy#OPERATION_SCOPE_PREDICATE` inside their access policies (their repositories are `internal`). The mission predicate is paired with a recursive query prefix that excludes descendants of unreadable ancestors before pagination (REQ-MISSION-008). `ScopeSpecifications` is gone. The fragments are
  referenced from each repository's `@Query` value via compile-time constant-expression concatenation
  (JLS 15.28/4.12.4 — the same technique REQ-SEC-002a's `Roles.X` constants use inside
  `@PreAuthorize`, since an annotation value cannot invoke a method). The alias is baked into each
  constant (`o`/`m`/`s`/`r`/`i`) rather than parameterized — a compile-time constant cannot accept a
  runtime substitution — so this is a handful of named per-aggregate constants, not one generic
  template. Operation and Mission carry their aggregate-specific scope conditions in their own
  constants. Ship, RefineryOrder and InventoryItem use the strict unit triple. The shared JobOrder
  read predicate follows [the order workspace rules](orders-core.md), including current personal
  holder and recipient links under [the aUEC contract](orders-auec.md). The list query and
  per-row gate cite the same aggregate scope.

The lookup and scope extractions preserve the wire format. Scoped repository queries use the
aggregate's hand-written `@Query` fragment.

**Acceptance**: `LookupTableRepository`'s exists-pair is exercised by every existing
`*RepositoryTest`/service test that already covered the 8 migrated repositories' duplicate-name
checks. The six scope fragments are pinned byte for byte by `ScopeFragmentsGoldenTest` against
`scope/scope-fragments.txt`, which records the current approved fragments. For each of the six aggregates a parity test
(`ShipScopeParityTest`, `InventoryScopeParityTest`, `RefineryScopeParityTest`, `OperationScopeParityTest`, `MissionScopeParityTest`,
`JobOrderScopeParityTest`) runs the list query against the real schema and the row gate over the nine callers of the access-policy
differential tests (`ScopeParityCallers`): the list never shows a row the gate refuses, and the two agree on every row another member
owns in a unit (for Mission, Operation and JobOrder on every row). `RefineryOrderRepositoryScopedTest` and `ScopeKernelTest` still cover the scoped queries.

**Code:** `backend/src/main/java/.../backend/catalogue/api/LookupTableRepository.java`,
`mission/api/MissionScope.java`, `hangar/api/ShipScope.java`, `joborder/api/JobOrderScope.java`, `inventory/api/InventoryScope.java`

### REQ-DATA-011 — Background sync sweeps evict the master-data caches they rewrite (CACHE-SYNC-EVICT-001)

The backend serves quasi-static reference data from per-cache Caffeine caches (backend `CacheConfig`,
master-data TTL 12 h). The admin CRUD services evict their own cache on every user-facing write, but
three background writers bulk-write directly to the repositories behind those caches — bypassing the
`@CacheEvict` hooks: the periodic **UEX** (`UexScheduler`) and **SC Wiki** (`ScWikiScheduler`) sync
sweeps, and the async **P4K catalog apply** (`P4kImportJobRunner`, off the request thread on the import
executor). Before this rule a freshly-synced material / manufacturer / ship-type / star-system / city /
location / terminal / POI / outpost / refining-method / the blueprint variant-family index stayed
invisible for up to the TTL — a window the deliberately long master-data TTL makes large, which is
exactly why these writers must **evict** rather than rely on the TTL.

Each writer therefore evicts the caches it can make stale **on completion**, through
`MasterDataCacheEvictionService`:

- The eviction runs in a `finally` around the work, so every step that **did** commit is reconciled
  even when a later step aborts (UEX is fail-fast except for a partially applied vehicle slice; SC
  Wiki swallows per step). The P4K apply gates its
  eviction on the reconcile transaction having actually committed (`appliedMasterData`), so a
  rolled-back apply and every PREVIEW run correctly evict nothing.
- **P4K writes announce through `P4kCatalogueChange`.** Every committed APPLY, whatever it
  changed, and every review resolution that hides a row or assigns a resource group or material
  (REQ-P4K-016, REQ-P4K-024, REQ-P4K-025) evict the P4K set after the commit and then publish the
  global `CATALOGUE` live-sync event, on which the frontend evicts its catalogue caches and open
  views refresh; a keep and a rolled-back write announce nothing. An administrator's concept-ship
  override (REQ-P4K-081) evicts the ship-type cache and publishes the same event after its commit.
- **An eviction also covers the reads that are under way.** This holds for what `@Cacheable` methods
  store, whoever evicts. A value read before an eviction is not stored after it. A transaction that has
  evicted stores nothing in that cache, and its eviction clears again when it ends, before the change is
  announced. Every other read fills the cache, also inside a caller's transaction
  (`CatalogueCachedReadsTest`). `@Cacheable(sync = true)` and `@CachePut` are refused, because they store past this guard.
  Three cases stay open: a read in a transaction or persistence context that still sees the rows from
  before the change, a write that reads its own change through the cache and fails before it evicts, and
  a value stored on the cache itself, such as by `Cache.get` with a loader
  (`CacheEvictionDuringReadTest`, `CacheGuardRulesTest`).
- **A write evicts before it announces.** The ship-type and manufacturer toggles, the concept-ship
  override, and an admin's change of a terminal, a storage place, a place link or an object's
  visibility do both through `CatalogueChange`, inside their transaction. The commodity price job
  evicts after its last row and then announces the stored prices. `@CacheEvict` evicts only after
  the transaction, when the announcement is out, so a method that carries it must not announce the
  catalogue, neither itself nor through what it calls. It may tell the `catalogue-admin` room, which
  evicts nothing, but not by a method that names the `catalogue` room too, as those for map objects,
  place links and shop links do (`CatalogueAnnouncementOrderTest`, `CacheGuardRulesTest`). The travel
  geometry and the route data (REQ-TRADE-043) and a member's cached authorities (REQ-SEC-088) follow
  the same order through `kernel.FirstAtCommit`: they are stale from the commit on, ahead of the
  announcement. A job that holds no transaction, such as the syncs of prices, jump points and orbit
  distances, retires them the moment it announces (`FirstAtCommitTest`). A
  `@TransactionalEventListener` runs only after every announcement and after the listeners before it,
  so it may build the next value but not retire the old one (`TravelGeometryRefreshIntegrationTest`,
  `RouteDataAnnouncementOrderTest`, `RightsAtTheCommitTest`).
- The three per-writer cache-name sets (`UEX_SYNCED_CACHES`, `SCWIKI_SYNCED_CACHES`, `P4K_SYNCED_CACHES`)
  are the **single source of truth** for "this writer can make these stale". **A new cache added over a
  written table MUST be added to the matching set(s)**, or it silently lags the TTL again after a
  sync / apply. The 12 h TTL is only the backstop, never the primary freshness mechanism for synced
  data. (The UEX set covers the universe catalogues it rewrites — cities, star systems, locations,
  terminals, POIs, outposts — alongside the commodity / manufacturer / ship-type / refining-method
  caches; the P4K set covers the material / manufacturer / ship-type / blueprint-family caches its
  apply reconciles, and the locations, which carry their starmap objects' P4K names.)
- This is also the sole scheduler evict hook for `BLUEPRINT_FAMILY_INDEX_CACHE`, which has no per-write
  hook of its own (CACHE-DIST-03); it is rebuilt by the SC Wiki blueprint sync and the P4K blueprint
  apply, so evicting it on their completion is both necessary and sufficient.

The `quantumDrives` cache also keys its immutable read model by the sum of the counters in
`quantum_drive_revision` ([ADR-0528](../adr/0528-version-public-drive-data.md)). A transaction
that writes `ship_type`, `ship_type_loadout_port`, `game_item`, `game_item_stat` or `game_item_fact`
advances its PostgreSQL backend slot's counter once. This covers direct corrections and bulk
imports across replicas. Read-only transactions reuse a stable snapshot. A reader that sees
the revision move during the build discards the result. Writers bypass the shared snapshot.
`QuantumDriveReuseIntegrationTest` verifies commit order, rollback, cold concurrency and repeat reads.

Related, the material caches are split so a paged-list read and a single-entity read cannot evict each
other under a shared size budget (**CACHE-02**): `getMaterial(id)` caches in `MATERIAL_BY_ID_CACHE`
while the list reads stay in `MATERIALS_CACHE`; **every material write and every sync sweep evicts
both**, so a single-entity entry can never survive a rename/delete while the list entry is dropped.

**Acceptance**: `MasterDataCacheEvictionServiceTest` (each writer clears exactly its cache set; a missing
cache is tolerated; the three sets are pinned so a written-table cache cannot be silently dropped);
`UexSchedulerTest` / `ScWikiSchedulerTest` (the sweep evicts on completion **and** after a mid-sweep
failure, and does not evict when the cross-scheduler gate skips the sweep); `P4kImportJobRunnerTest`
(a committed APPLY evicts the P4K set and publishes the catalogue event, a PREVIEW and a
rolled-back APPLY do neither); `P4kCatalogueChangeTest` (evict, then publish, after the commit);
`P4kReviewServiceTest` (a hide evicts on commit, a keep does not);
`MaterialServiceCachingTest` (`getMaterial` populates only the by-id cache, the list reads only the list
cache, and a write evicts both); `TerminalServiceCachingTest` / `PoiServiceCachingTest` /
`OutpostServiceCachingTest` (each read populates its cache and every override mutator evicts it).
The terminal page cache also works alongside unrelated rows without a version. The cache test
creates its own terminals in a transaction and leaves the rest of the catalogue alone.

**Enforced by:** `MasterDataCacheEvictionService`, `UexScheduler.runAllSyncSteps`,
`ScWikiScheduler.runAllSyncSteps`, `P4kImportJobRunner.run` (APPLY-committed evict), `P4kCatalogueChange` (APPLY and review resolution),
`MaterialService` / `TerminalService` / `PoiService` / `OutpostService` (`@Cacheable` reads + `@CacheEvict`
mutators).


**Cache admission follows retained value shape, rather than one entry count for every shape.**
`CacheConfig` keeps the TTLs, write/sync invalidation and statistics above, and assigns each cache a
Caffeine `maximumWeight` budget. `CacheValueWeight` traverses immutable DTO records, pages,
collections, indexes, strings and scalar values iteratively with identity tracking. It counts shared
references once per entry, rejects unsupported/inaccessible value shapes and refuses oversized
entries without failing the underlying read. Admission arithmetic saturates and a cyclic/deep graph
cannot overflow the Java stack. Known catalogue, role and squadron DTO families have admission
coverage.

| Cache group | Conservative estimated-value budget per cache |
| --- | --- |
| `terminals`, `blueprintFamilyIndex` | 16 MiB |
| `materials`, `shipTypes`, `pois` | 8 MiB |
| `cities`, `locations`, `outposts`, `manufacturers`, `materialById` | 4 MiB |
| `quantumDrives`, `frequencyTypes`, `jobTypes`, `materialCategories`, `refiningMethods`, `starSystems`, `squadrons`, `roles` | 2 MiB |

The 18 budgets total 92 MiB of admission weights. These are conservative model estimates, not a JVM
retained-heap limit: cache bookkeeping, collector layout and cross-entry sharing differ. Large pages
and complete indexes consume proportionally more budget and a load-all value above its cache's
budget is returned without being retained. Existing hit/miss/eviction metrics keep their names and
label keys. The drive cache adds the fixed cache name `quantumDrives` to the same meters.

`CacheValueWeightTest` covers all cached DTO families, large-page rejection, eviction statistics,
unknown shapes and cyclic/deep graphs. `:backend:characterizeCacheBudgets` records synthetic real
`TerminalDto` shapes, approximate retained-heap deltas and the same fixed mixed-locality request
trace for entry-count and weighted policies. The method and evidence limits live in
[`audit-3267-cache-budgets.md`](../research/audit-3267-cache-budgets.md). No production heap or latency
improvement is inferred from a synthetic result.

### REQ-DATA-012 — Operation-detail + job-order read-shape hardening (operation-side ADR-0078, #1109)

The operation-detail page (`/operations/{id}`) is the operation-aggregate mirror of the mission-page
scale hardening (ADR-0078, REQ-DATA-003): under many concurrent viewers it must not scan and
materialize an operation's whole finance / refinery ledger under a held Hikari connection.

- **Finance roll-up via a grouped SQL aggregate, not a ledger load-all.** The operation-detail
  overview (the "Ergebnis je Einsatz" bars + the Gesamtergebnis) reads `GET
  /api/v1/operations/{id}/finance-summary` — one grouped finance aggregate
  (`aggregateFinanceByMissionIds`) plus one grouped refinery-profit aggregate
  (`aggregateProfitByMissionIds`), per-mission `SUM`med in the DB — instead of `findAllByMissionIdIn`
  over every child mission. The per-mission breakdown is capped (`MAX_FINANCE_SUMMARY_MISSIONS = 500`,
  `truncated` flag surfaced in the UI — never a silent cap). The full-detail endpoint `GET
  .../finances` (with the embedded per-entry lists) survives for API consumers but is off the render
  path.
- **Per-mission entry detail loads lazily.** Each finance-tab `<details>` fetches its own mission's
  entry / refinery breakdown on first expand via `GET /api/v1/operations/{id}/finances/{missionId}`
  (operation-scoped `canSeeOperation` authz), so the initial render never materializes every entry.
  A child mission the caller may not see (REQ-MISSION-008) is returned anonymised: amount kept, no
  name, entries or orders.
- **Parallel + fragment-gated operation reads.** The four independent operation-detail reads
  (operation, missions page, finance-summary, payouts) run concurrently via `ParallelPageLoader`; the
  `fragment=missions` pager swap fetches neither finance-summary nor payouts (the regression fence is a
  MockMvc `never()` guard, mirroring ADR-0078).
- **Payout toggle stays O(1).** `PUT .../payouts/paid-out` returns only the participant's paid-out
  status block (`OperationPayoutStatusDto`) and validates the key against the bounded participant
  graph — it never re-runs the full per-participant payout computation (double ledger load-all + money
  math) just to hand back one row.
- **Operation-picker reference lookup is status / recency-bounded.**
  `OperationRepository.findAllEditableReference` (the operations the caller may edit,
  REQ-MISSION-034) returns PLANNED / ACTIVE always but COMPLETED / CANCELED only within the last 3
  months (by `createdAt`), and the mission-detail controller fetches it only on
  a full render (not on fragment refetches) — the operation analogue of the mission
  `findAllActiveReference` bound.
- **Job-order detail reads no user list.** The assignee picker searches its candidates on demand
  (`GET /api/v1/orders/{id}/assignee-candidates`, at most 20 hits, REQ-ORDERS-047), so neither the
  full page nor an in-place section swap loads the members.

**Acceptance**: `OperationFinanceServiceTest` (grouped per-mission totals; lazy per-mission detail;
404 for a foreign mission); `MissionFinanceEntryRepositoryIntegrationTest` (the grouped finance /
refinery / picker JPQL execute against real Postgres); `OperationPayoutServiceTest` (the payout
toggle validates the key via the participant graph and returns the slim status DTO without
re-computing);
`OperationPageControllerMvcTest` (the missions fragment issues no finance-summary / payout read; the
per-mission finance fragment renders the breakdown and an error state).

**Enforced by:** `OperationFinanceService.getOperationFinanceSummary` / `getMissionFinanceDetail`,
`OperationController` (`/finance-summary`, `/finances/{missionId}`), `OperationPageController`
(`ParallelPageLoader` + lazy `operationMissionFinance`), `OperationPayoutService.setPayoutStatus`
(`OperationPayoutStatusDto`), `OperationRepository.findAllEditableReference` (status / recency
bound), `JobOrderPageController.viewOrderDetail` (users gated to the full render). See ADR-0081.

### REQ-DATA-013 — OrgUnit hierarchy rows load polymorphically, never subclass-typed (ADR-0119, ADR-0432)

A row of the single-table `OrgUnit` hierarchy (`Squadron` / `SpecialCommand` / `Bereich` /
`Organisationsleitung`) must not be loaded through a **subclass-typed** repository or
`em.find(Subclass, id)` on any path where the same id can already sit in the persistence context as
a **base-typed lazy proxy** — fourteen aggregates hold LAZY `@ManyToOne OrgUnit` associations
(`Mission.owningOrgUnit`, `JobOrder.responsibleOrgUnit`, `InventoryItem.owningOrgUnit`, …), so on
service paths that touch such an aggregate this is the normal case, not the exception. A
subclass-typed load then forces Hibernate to *narrow* the proxy (`HHH000179 Narrowing proxy to
class …Squadron/SpecialCommand — this operation breaks ==`), minting a second instance for the same
row and breaking `==` identity within the session.

Instead, load through the polymorphic `OrgUnitRepository` (`findById` / one `findAllById` batch,
which reuses the tracked instance) and dispatch on `getKind()` — or, where the concrete subtype is
required (a `Squadron`-typed result, an `instanceof` filter), unproxy it via
`Hibernate.unproxy(ou, OrgUnit.class)` and pattern-match; a base proxy is never `instanceof` a
subclass, so the unproxy step is mandatory before any type test. The in-Java kind check replaces the
subclass repository's SQL discriminator filter 1:1. Pure non-loading queries on subclass
repositories (`existsById`, `findAllByActiveTrue` list screens, count/aggregate queries) remain
fine.

No JPA association targets an `OrgUnit` subclass (ADR-0432): resolving one while the session holds
a base-typed proxy of the same row narrows that proxy just as a subclass-typed load does, and no
call site can rule the proxy out. The executing-Staffel snapshots of `JobOrderHandover` and
`JobOrderItemHandover` are therefore `OrgUnit` associations; the stamping writes a unit of kind
`SQUADRON` only, and the response keeps the `SquadronReferenceDto` shape. A job-order priority
change, which loads every order's units as base proxies before its refresh loads the moved order's
item handovers, emits no `HHH000179`.

**Enforced by:** `ArchitectureTest.associationsAreNeverTypedToAnOrgUnitSubclass`,
`OrgUnitStampingService.resolveOrgUnitForPickerOutputNullable` /
`resolveOrgUnitForUnitOwnedAggregate` / `resolveOrgUnitForAdminOnBehalf`
(one polymorphic load replacing the Squadron→SK→base probe chain),
`RequestScopeResolver.currentSquadron`, `StaffelMembershipResolver.resolveNameSortedStaffeln`,
`OrgUnitMembershipQueryService.listOptionsForUser` / `findAllMembershipsForUser` (batched, also
de-N+1-ing the sort comparator), `JobOrderHandoverService` / `JobOrderItemHandoverService`
(executing-Staffel stamp), with `JobOrderOrgUnitResolver` as the pre-existing canonical pattern.
Covered by `StaffelMembershipResolverTest`, `ScopeKernelTest`,
`OrgUnitMembershipQueryServiceTest`, `JobOrderPriorityProxyNarrowingIntegrationTest`.

### REQ-DATA-014 — an external-catalogue tombstone sweep runs only on an identity-verified census (ADR-0147, ADR-0195)

A sweep that soft-deletes every local row **missing from** a fetched upstream list (the SC-Wiki
`scwiki_deleted` sweeps, and any future sweep of that shape) may run only when the page walk that
produced the list can be shown to have enumerated the whole feed. "Shown" means counted, and the
thing counted is **distinct row identities** — never the merged row count:

- **A repeated row voids the census.** A walk over a feed that is being written to is served some
  rows twice and never sees others: an upstream insert or delete shifts every later row across the
  page boundaries. A row-count comparison cannot see this — one duplicate cancels one omission in
  the total — so the rows that were never fetched would be tombstoned for it.
- **A shortfall against the upstream's stated total voids the census**, measured against the
  distinct count. This is the direction that gets live rows tombstoned.
- **A surplus does not.** More distinct rows than the upstream's own total claims cannot hide a row
  from the sweep: those rows were seen. An upstream count query may under-report its own paginator
  (`GET /api/items` answers 12 331 distinct rows for a stated 12 283) and rows appended mid-walk
  look the same, so a surplus is reported at `INFO` and the census stands.
- **A feed that announces more pages by the end of the walk than it did on page 1 voids the
  census** — the loop bound was fixed when page 1 answered, so the tail was never requested. This is
  what allows the surplus rule above without letting a growing feed through with it.
- Row-count baselines come from **page 1**; the page count is re-read from every page. On a
  shrinking feed a fresher, lower total would hide exactly the rows a mid-walk deletion pushed out
  of the pagination window before the walk reached them.

**A list assembled from several walks is complete when *it* is, not when every walk is** (ADR-0195).
The SC-Wiki item sweep accumulates one cross-kind `seen` set from seven per-kind passes plus the
residual `/api/items` catch-all, and requiring every pass to vouch for itself is stricter than the
sweep's own safety condition — which is only that `seen` holds every item the upstream serves. The
kind endpoints are filtered views over the pool the residual pass enumerates unfiltered, so a kind
pass that could not vouch for its own census cannot hide a row from a residual pass that did. The
sweep therefore runs when `seen` is non-empty and **either** every pass returned a complete census
**or** the residual pass returned one *and* enumerated every UUID the run saw.

This matters because the strict form was not merely conservative, it was unsatisfiable:
`/api/vehicle-items` orders on a non-unique key, ties straddle a page boundary, and the pass is
INCOMPLETE on **every** run with no client-side remedy — so the item sweep stood down permanently
and nothing removed from the Wiki was ever tombstoned. The relaxation is **verified per run, never
assumed**: each pass reports the UUIDs it was served (kept apart from `seen`, which records which
pass *claimed* a row and so under-reports what a later pass saw), and a pass served a row the
residual census does not contain withdraws the relaxation with a `WARN` and hands the decision back
to the strict gate. A residual pass that stops being complete withdraws it by itself — which is what
a per-endpoint carve-out could not have done.

**The same refusal applies to a fetch that is not a page walk.** `UexClient.FetchResult` carries a
`complete()` flag for the same reason: its item sync makes one call per category, every failure mode
(transport, non-2xx, decode, a non-`ok` envelope `status`) degrades to an **empty list**, and two UEX
item categories are legitimately empty — so the rows alone cannot tell "UEX dropped these" from "we
never asked". One 5xx on one of ~50 per-category calls therefore soft-deleted that entire category
(up to ~500 rows) until the next healthy run re-upserted them. A run in which **any** category fetch
came back incomplete skips the sweep entirely. A `data: null` under an `ok` status is *not*
incomplete — that is the upstream answering "nothing matches", and treating it as a failure would
suppress orphan detection forever, which is exactly how the SC-Wiki census bug behaved.

**A sweep's bind-parameter count must not scale with the feed.** The stale-price sweeps expressed
themselves as one `WHERE id NOT IN :seenIds` statement, binding a parameter per row the feed had just
returned: 23 770 for `items_prices_all` today, which Spring Boot's IN-clause parameter padding rounds
up to 32 768 against PostgreSQL's hard limit of 65 535. The next padding step crosses that line, so
at ~38% growth the sweep would have begun failing with a protocol error — invisibly, because stale
prices simply keep being served. The sweep is therefore inverted: ask which rows still hold a price,
subtract the seen ids in Java, and clear the remainder in fixed-size chunks
(`StalePriceSweep.CHUNK_SIZE`), which keeps the per-statement parameter count flat however large the
matrix grows.

Every voided census also keeps its own `WARN` and contributes to
`basetool_external_fetch_errors_total{source,reason="census"}` at most once per client call (REQ-OBS-011): the
skipped sweep touches no meter of its own, so that counter is the only signal that orphan detection
stood down.

The identity is a compile-time requirement, not a convention: `ScWikiClient`'s page walk bounds its
payload type on `ScWikiRow` (`UUID uuid()`), so a paginated DTO without an identity is a build
failure rather than a census check that silently degrades to comparing sizes. Rows the upstream
serves without a UUID each count as their own row, so an id-less feed does not read as one row
repeated N times.

The P4K import is a file import, not a page walk, so this census does not fit it: its sweep follows
[REQ-P4K-011](p4k-catalogue.md#req-p4k-011--a-complete-kind-sweeps-the-rows-it-no-longer-lists-on-a-valid-census-only)
(a complete kind, at least one record, no repeated GUID, and the mass guard of REQ-P4K-012).

**Acceptance** (`UexItemSyncServiceTest`): a run in which one category fetch comes back incomplete
ingests the other categories but runs no sweep; a run in which a category answers *completely* with
zero rows still sweeps. (`StalePriceSweepTest`): the same rows are cleared as the `NOT IN` form
cleared, no statement is issued when nothing is stale, and the ids arrive in bounded batches.

**Item and vehicle feeds are walked in `class_name` order.** The Wiki's default order has ties, so
on `/api/items` and `/api/vehicle-items` the same rows land on both sides of a page boundary and as
many never arrive, identically on every walk. Every endpoint in
`ScWikiProperties.classNameSortedEndpoints()` (items, vehicles, the item-kind endpoints) is walked
with `sort=class_name`, a key unique and non-null in those feeds. Blueprints, commodities and
manufacturers carry no `class_name` and keep the source order, which enumerates them completely.

**Acceptance** (`ScWikiClientTest`): a walk whose distinct rows exceed `meta.total` stays
`complete`, does not `WARN` and does not count; a walk in which one row arrives on two pages is
`INCOMPLETE` **even when the merged size matches `meta.total` exactly**; a distinct-row shortfall is
`INCOMPLETE`; a second page announcing a third page is `INCOMPLETE`; id-less rows do not read as
duplicates; a walk exhibiting two symptoms of one break still increments the fetch-error counter
once; and an item feed is requested with `sort=class_name` while a blueprint feed is not.

**Acceptance** (`ScWikiItemSyncServiceBackfillTest`): a run in which one kind pass is INCOMPLETE but
the residual `/api/items` pass returns a complete census containing every row that pass saw **does**
sweep and registers no stand-down counter; the same run with one of those rows absent from the
residual census does **not** sweep and counts `reason="incomplete"`; and a run whose kind passes are
all clean but whose residual pass is INCOMPLETE does not sweep either.

**Enforced by:** `ScWikiClient.fetchAllPagesResult` (`countDistinctRows`, `FetchResult.complete()`)
and `ScWikiItemSyncService.residualVouchesForPool` (the cross-pass clause)
· **Callers:** `ScWikiItemSyncService` (Mode-B cross-kind orphan sweep),
`ScWikiCommoditySyncService` / `ScWikiBlueprintSyncService` / `ScWikiVehicleSyncService` /
`ScWikiManufacturerSyncService` (inline sweeps) · **Repository:**
`GameItemRepository.markScwikiDeletedExcept` (gated on `scwiki_synced_at IS NOT NULL`, so UEX-only
rows are never stamped) · See ADR-0147 and ADR-0195.

### REQ-DATA-015 — an inbound catalogue mapping binds only fields the upstream serves (ADR-0148)

A DTO that binds an external feed must map a field **only if the live payload carries it**, and a
sync must never write a column it has no value for.

Every inbound catalogue record is `@JsonIgnoreProperties(ignoreUnknown = true)`, which is correct for
a third-party feed and silent about the inverse mistake: a component bound to an absent name decodes
to `null` on every row of every run, and the sync writes that `null` onto its entity. The failure is
invisible — no exception, no warning, just a column that never holds a value, and, where a second
source writes the same column, a value that is erased once per cycle.

- **A phantom component is deleted, together with its write** — not kept "in case it comes back". A
  component that decodes to `null` on every row is not a placeholder; it is an instruction to erase.
- **Not writing is how another source's value survives.** `ship_type.vehicle_inventory_scu` and
  `description_en` are filled by the SC-Wiki vehicle sync and were blanked by the UEX one on its next
  run, every cycle, because UEX serves neither field.
- **Where the data exists in another shape, re-derive it.** UEX serves the crew complement as the
  compact `crew` string (`"1"`, `"1,2"`), not as `crew_min` / `crew_max`; `UexValues.parseCrew`
  splits it back into the two bounds.
- **The columns stay.** Dropping the now-unwritten ones is a migration that buys nothing and
  forecloses a future source; the ADR records why they are empty.

**Acceptance** (`ExternalCatalogueMappingTest`): every inbound catalogue record's bound JSON names
are a subset of the key set its endpoint last returned. One direction only — upstream fields that are
deliberately not bound are an ever-growing choice, not a defect. A failure means "re-capture the key
set against the live payload and fix the mapping"; it never means "add the field".

**Enforced by:** `ExternalCatalogueMappingTest` · **Fixed instances (2026-08-28):**
`ScWikiDimensionDto` (`x/y/z` → `width/height/length`, so `game_item.dimension_x/y/z` holds values
for the first time), `UexVehicleDto` (eleven phantom components; the crew range re-derived from
`crew`), `UexFactionDto` / `UexJurisdictionDto` / `UexOutpostDto` / `UexPoiDto` /
`UexSpaceStationDto` (`code`), `UexCommodityDto` (`slug`, `type`) · See ADR-0148.

### REQ-DATA-016 — `db-backend` is tuned as a small, fully-cached OLTP database, and it is observable

The application database peaked at **526.2 MiB** in the seven days through 31 December 2026 UTC.
The catalogue import populated contracts, pickup places, item facts and ports. Exchange also
retains versioned catalogue pages. Together these data outgrew the 512 MiB buffer.
The 768 MiB `shared_buffers` budget leaves room for the database and further growth (REQ-OPS-020).
The database size measures capacity pressure. The buffer hit ratio measures how often PostgreSQL
can serve page requests from shared buffers.
`PostgresDatabaseOutgrowsSharedBuffers` warns when the database passes 80 % of `shared_buffers`, and
`PostgresTableSeqScanHeavy` when a table needs the index its size has so far made unnecessary
(REQ-OBS-026).

Two rules keep the catalogue from growing faster than its data. The daily UEX and Wiki syncs stamp
every catalogue row they read (`uex_synced_at`, `scwiki_synced_at`), about 20 000 updates a day;
`GameItem` and `Blueprint` are `@DynamicUpdate`, so such an update writes only the changed columns,
and their `wiki_metadata` JSON, stored out of line, is not written to the TOAST table again. A
full-row update stored it anew every time, and the freed space kept `game_item` at 112 MB for
14 612 rows (57 MB of it TOAST, 2026-12-18). And a P4K APPLY keeps a kind's `UNMATCHED` report rows
only under the latest run that read the kind completely (REQ-P4K-014). Space freed inside a table
is reused, but the file does not shrink; a one-time `VACUUM FULL` on production gives it back.

Three settings shipped at values that contradicted that, and are set explicitly on the `db-backend`
`command:` line in `docker-compose.yml` — which `scripts/generate-quadlet.py` carries into the `Exec=`
line of the production unit `quadlet/systemd/db-backend.container`:

|              Setting              | Value |                                                                                             Why                                                                                              |
|-----------------------------------|-------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `max_parallel_workers_per_gather` | `0`   | A parallel plan wants three processes against a CPU quota that is a small multiple of one. Parallelism cannot pay off on a small, fully cached set, and it is a direct throttling source.    |
| `random_page_cost`                | `1.1` | `4` is the spinning-disk default; the host is NVMe. It inflated index-scan cost, biased the planner toward sequential scans, and inflated total plan cost with it.                           |
| `jit`                             | `off` | PostgreSQL JIT-compiles a plan once its cost exceeds 100 000. Inflated costs make that reachable, and LLVM compilation then adds tens of milliseconds to a query that should take under one. |

`work_mem` stays at 8 MB — only **two** temp files have ever been written — and `max_connections`
stays at 150 against a 100-connection Hikari ceiling.

`max_locks_per_transaction` is **256** instead of the default 64. It sizes the shared lock table
every transaction draws on, at least `max_locks_per_transaction × (max_connections +
max_prepared_transactions)` locks, and a stock action holds one transaction-scoped advisory lock per
stock lot it touches (ADR-0229): "Globales Lager leeren" touches every lot of the Lager. At 64 the
table held about 9 600 locks, and a Lager of that many lots would make the action fail with
`out of shared memory`; at 256 it holds 38 400, for 13.7 MiB more shared memory. The stock wipe of a
patch change takes no lot lock: it holds the Profit hierarchy exclusively (ADR-0461, REQ-PATCH-065).
`PostgresLockTableFilling` warns when held locks stay above half the table (REQ-OBS-026).

**`pg_stat_statements` is installed** (migration `V240`), so "which statement burns the CPU" is a
measurement rather than a reconstruction. Until 2026-09-13 it was absent, and the whole analysis
behind this requirement and `REQ-SEC-056` had to be inferred from `pg_stat_user_tables` scan
counters and their ratios. The inference held, but the next question should not have to repeat it.

Two properties of that installation are deliberate. The extension is created by a **Flyway
migration**, because an `docker-entrypoint-initdb.d` script only runs on a fresh data directory and
would never reach the production volume, while a manual step would reach production and no other
environment. And the migration **catches its own failure and downgrades it to a `WARNING`**:
`CREATE EXTENSION` needs superuser and the contrib library, and a diagnostic must never be the
reason the backend refuses to start. The extension alone collects nothing — `shared_preload_libraries`
must name it, which the `command:` / `Exec=` line does, taking effect on the next server restart.
Since the backend's migration step logs in as the non-superuser owner role (REQ-DATA-050,
REQ-DATA-051), `V240` running as that role
finds the extension present where the superuser created it — on a cluster initialised by
`docker/postgres/initdb/20-backend-extensions.sql`, or where the superuser ran `V240` before the
hand-over — and warns elsewhere, as designed.

**Acceptance**

- [x] `max_parallel_workers_per_gather=0`, `random_page_cost=1.1` and `jit=off` are set on the
  server and readable back from `pg_settings`.
- [x] `shared_preload_libraries` names `pg_stat_statements`, and `V240` creates the extension.
- [x] `V240` does not fail the migration chain when the extension cannot be created; it raises a
  `WARNING` naming the reason.
- [x] `V240` creates no schema object, so `ddl-auto=validate` is unaffected and no JPA entity can
  drift against it.
- [x] `shared_buffers=768MB` is set on the `command:` and `Exec=` lines, sized from the database in
  the sizing ledger of REQ-OPS-020.
- [x] `max_locks_per_transaction=256` is set on the `command:` and `Exec=` lines, and the sizing
  ledger of REQ-OPS-020 records the lock table it gives.
- [x] A sync that stamps a `game_item` or `blueprint` row and hands it equal Wiki evidence keeps the
  row's stored `wiki_metadata` value.

**Enforced by:** the Flyway migration chain running in every `@SpringBootTest` and the E2E stack,
`SyncStampKeepsStoredMetadataTest` ·
**Code:** `V240__enable_pg_stat_statements.sql`, `docker-compose.yml` (db-backend `command:`),
`quadlet/systemd/db-backend.container` (generated `Exec=`), `GameItem`, `Blueprint` ·
**Decision:** [ADR-0174](../adr/0174-the-authorities-cache-ttl-is-an-operational-knob.md) (the
investigation this came out of)

### REQ-DATA-019 — a user search fragment matches literally in a JPQL `LIKE`

A user-supplied search fragment is passed through `LikePatterns.escape` before it is bound into a
`LIKE`, **and** the JPQL predicate carries an explicit `ESCAPE '\'`. The second half is
load-bearing: Hibernate renders a `LIKE` without an `ESCAPE` clause on PostgreSQL as
`like … escape ''`, which switches the escape character off, so an escaped `\%` then matches a
literal backslash and the search finds nothing. `ILIKE` behaves the same way and takes the same
clause. Every JPQL `LIKE`/`ILIKE` whose caller escapes follows both halves: the blueprint-backed
catalogue searches, the Lager item picker, the location, material, user, mission, operation and ship searches, the
squadron ship overview, the Materialbörse offer and request boards, and the releasable-stock picker.
`BankAccountRepository` is the one deliberate exception (REQ-BANK, `bank.md`): its caller does not
escape, so `%` and `_` act as wildcards on that bank-employee-gated read, and it carries no
`ESCAPE`. Native `ILIKE` in `PersonSearchService` and Spring Data derived `…Containing…` finders
are unaffected, because they do not go through the HQL `like` rendering.

**Acceptance**

- [x] `%` and `_` in a blueprint product, orderable-item or bookable-item search match literally
  (`BlueprintRepositoryLikeEscapeTest`, `InventoryBookableItemsTest`); the three service callers
  escape their input.
- [x] The same holds for every other escaping JPQL query, and an ordinary fragment still matches:
  `LikeEscapeCatalogRepositoriesDataTest` (location, material picker and price overview, mission,
  operation), `UserDirectoryQueriesDataTest`, `ShipRepositoryPersonalHangarTest` (own hangar and
  squadron overview), `MaterialExchangeRepositoryDataTest` (offer board, releasable picker) and
  `MaterialExchangeRequestRepositoryDataTest`.

**Code:** `LikePatterns`, the `…Repository` queries named above, `BlueprintProductService`,
`JobOrderItemService`, `InventoryItemCatalogService`, `HangarService`

### REQ-DATA-020 — every table has one owning module, and SQL reaches a foreign table only through a listed crossing

Every base table of the schema (except Flyway's `flyway_schema_history`) has **exactly one owning
module** of the target architecture ([plan §5.1, §5.6](../archive/DOMAIN_MODULARISATION_PLAN.md)). The
owner is the module whose aggregate the table stores; foreign keys between modules stay, they are
integrity, not coupling. A **trigger** or a **native statement** (a repository's
`@Query(nativeQuery = true)` or `@NativeQuery`, an entity's `@Formula`) names another module's table
only through a reviewed crossing listed with its reason in `TableOwnershipTest`, and SQL that no
repository declares runs only in the classes listed there: the three GDPR registries'
executors (`DataExportService`, `PersonSearchService` and the merge's `OwnedRowsMover`, which runs
the tables the modules' `UserReassignmentParticipant`s declare), `ChangeSourceTransactionManager`,
`StarmapPlaceRows`, `StarmapObjectMover` and the startup reads of the database login
(`DatabaseLoginSuperuserMetric`,
REQ-DATA-050; `DatabaseLoginOwnershipMetric`, REQ-DATA-051). The mission, participant and finance guards read the
operation's paid-out marks. The refinery guard follows the linked mission to those marks.
These crossings protect the same settlement across every writer (REQ-MISSION-034, ADR-0375).

Every table and column a trigger function names — `NEW.x`, `OLD.x`, `alias.x`, an `INSERT` column
list, and every table, through every schema function the trigger calls — **resolves against
today's schema**. PostgreSQL checks a PL/pgSQL body only when it runs, so a column renamed under
the change feed of [ADR-0224](../adr/0224-the-change-feed-is-a-trigger-written-key-log.md) would
pass the migration and fail every later write to `personal_blueprint`, `default_blueprint`,
`inventory_item` or `ship`; the migration that renames a column recreates the functions that name
it.

The machine-readable ownership map is
`backend/src/test/resources/architecture/table-ownership.txt`, which the test reads; a new table is
added to both, and the table below lists exactly the map's tables, each once under its owner, with
each row's count matching its list. `deletion_request` sits with identity, as do the GDPR classes
once the transitional `privacy` module dissolves (plan §7.6).

| Module | Tables | Tables owned |
| --- | ---: | --- |
| `identity` | 9 | `app_user`, `deletion_request`, `erased_account`, `member_home_location`, `role`, `role_permissions`, `terms_acceptance`, `user_approval_event`, `user_roles` |
| `audit` | 1 | `audit_event` |
| `notification` | 5 | `notification`, `notification_cause_receipt`, `notification_mute`, `notification_rule`, `notification_rule_selector` |
| `catalogue` | 129 | `blueprint`, `blueprint_category`, `blueprint_dismantle_return`, `blueprint_former_name`, `blueprint_ingredient`, `blueprint_modifier_segment`, `blueprint_pool`, `blueprint_pool_reward_source`, `blueprint_pool_slot`, `blueprint_requirement_group`, `blueprint_requirement_modifier`, `blueprint_summary_property`, `cargo_loading_rule`, `city`, `external_sync_report`, `external_sync_run`, `faction`, `faction_reputation`, `faction_reputation_ally`, `faction_reputation_earned_scope`, `faction_reputation_enemy`, `faction_reputation_perk_list`, `frequency_type`, `game_contract`, `game_contract_blueprint_reward`, `game_contract_fixed_reward`, `game_contract_offer_place`, `game_contract_pickup_place`, `game_contract_reputation_gain`, `game_contract_scenario`, `game_contract_scenario_tier`, `game_contract_standing_requirement`, `game_faction`, `game_faction_ally`, `game_faction_enemy`, `game_faction_friendly_fire`, `game_item`, `game_item_cargo_grid`, `game_item_default_mount`, `game_item_fact`, `game_item_flight_controller`, `game_item_fuel_capacity`, `game_item_loadout_digest`, `game_item_loadout_port`, `game_item_mining_laser`, `game_item_missile`, `game_item_pilot_control`, `game_item_port`, `game_item_price`, `game_item_redirect`, `game_item_resource_output`, `game_item_signature`, `game_item_stat`, `game_item_tags`, `game_item_unstated_draw`, `game_item_weapon_mode`, `job_type`, `jump_point_edge`, `jurisdiction`, `loaner_matrix_application`, `loaner_matrix_revision`, `loaner_matrix_row`, `loaner_matrix_row_loaner`, `loaner_matrix_text`, `loaner_matrix_text_ship_type`, `loadout_factory_part`, `loaner_pair_override`, `location`, `manufacturer`, `manufacturer_p4k_alias`, `manufacturer_redirect`, `manufacturer_scwiki_identity`, `manufacturer_uex_company`, `material`, `material_category`, `material_external_alias`, `material_occurrence`, `material_price`, `material_redirect`, `moon`, `orbit`, `orbit_distance`, `outpost`, `p4k_concept_mark_pending`, `p4k_correction`, `p4k_correction_reason_history`, `p4k_import_change`, `p4k_import_job`, `p4k_import_job_payload`, `p4k_import_run`, `p4k_import_run_kind`, `p4k_review_case`, `p4k_scmdb_disable`, `p4k_scmdb_state`, `planet`, `poi`, `quality_tier`, `quantum_drive_revision`, `refinery_yield`, `refining_method`, `reputation_context`, `reputation_context_scope`, `reputation_perk`, `reputation_perk_list`, `reputation_scope`, `reputation_scope_standing`, `reputation_standing`, `resource_type`, `resource_type_cargo_container`, `ship_type`, `ship_type_loadout_digest`, `ship_type_loadout_port`, `ship_type_p4k_variant`, `ship_type_paint`, `ship_type_redirect`, `ship_type_rsi_identity`, `ship_type_uex_alias`, `shop`, `shop_item`, `space_station`, `star_system`, `starmap_object`, `starmap_object_redirect`, `starmap_storage_proposal_dismissal`, `terminal`, `trade_market_observation`, `trade_price_member_day`, `trade_price_report`, `uex_category` |
| `orgunit` | 3 | `kommando_group`, `org_unit`, `org_unit_membership` |
| `scope` | 1 | `member_active_org_unit` |
| `admin` | 1 | `system_setting` |
| `dashboard` | 1 | `announcement` |
| `personalinventory` | 1 | `personal_inventory_item` |
| `navigation` | 8 | `navigation_appearance`, `navigation_dashboard_layout`, `navigation_dashboard_widget`, `navigation_favourite`, `navigation_hidden`, `navigation_order`, `navigation_preferences`, `navigation_tab_bar` |
| `hangar` | 2 | `hangar_loaner_hidden`, `ship` |
| `blueprint` | 4 | `blueprint_external_alias`, `default_blueprint`, `member_blueprint_sharing`, `personal_blueprint` |
| `reputation` | 2 | `member_reputation`, `member_reputation_sharing` |
| `loadout` | 9 | `loadout_disputed_value`, `loadout_share_report`, `loadout_status_recheck`, `loadout_value_report`, `ship_active_loadout`, `ship_loadout`, `ship_loadout_entry`, `ship_loadout_note`, `ship_loadout_weapon_assignment` |
| `sharing` | 3 | `issued_share_code`, `share_code`, `sharing_ban` |
| `inventory` | 6 | `inventory_item`, `inventory_item_donation_allocation`, `inventory_item_job_order_allocation`, `inventory_item_mission_allocation`, `inventory_stock_level`, `member_sale_value_setting` |
| `mission` | 19 | `member_payout_setting`, `mission`, `mission_crew`, `mission_crew_job_types`, `mission_finance_entry`, `mission_frequency`, `mission_managers`, `mission_objective`, `mission_ownership`, `mission_participant`, `mission_participant_org_unit`, `mission_step`, `mission_template`, `mission_template_frequency`, `mission_template_objective`, `mission_template_step`, `mission_template_unit`, `mission_unit`, `mission_unit_loadout_choice` |
| `refinery` | 2 | `refinery_good`, `refinery_order` |
| `joborder` | 27 | `job_order`, `job_order_assignees`, `job_order_handover`, `job_order_handover_credit`, `job_order_handover_item`, `job_order_item`, `job_order_item_handover`, `job_order_item_handover_entry`, `job_order_item_material`, `job_order_linked_money_attempt`, `job_order_material`, `job_order_money_account_holding`, `job_order_money_commitment`, `job_order_money_commitment_change`, `job_order_money_correction_entry`, `job_order_money_holder`, `job_order_money_holder_change`, `job_order_money_operation`, `job_order_money_recipient`, `job_order_money_refused_attempt`, `job_order_money_target`, `job_order_money_target_change`, `job_order_participation`, `job_order_unit_read_history`, `material_claim`, `material_provision_credit`, `material_provision_fragment` |
| `materialexchange` | 4 | `material_exchange_interest`, `material_exchange_offer`, `material_exchange_request`, `material_exchange_request_interest` |
| `operation` | 2 | `operation`, `operation_payout_status` |
| `bank` | 12 | `bank_account`, `bank_account_approval_limit`, `bank_account_grant`, `bank_account_view_grant`, `bank_audit_event`, `bank_authorisation`, `bank_booking_request`, `bank_holder`, `bank_holder_posting`, `bank_linked_attempt`, `bank_posting`, `bank_transaction` |
| `supply` | 3 | `supply_donation`, `supply_need`, `supply_unit_setting` |
| `purchasing` | 11 | `purchasing_deal`, `purchasing_deal_delivery`, `purchasing_deal_settlement`, `purchasing_deal_tranche`, `purchasing_delegate`, `purchasing_partner`, `purchasing_risk_class`, `purchasing_setting`, `purchasing_setting_allowed_tier`, `purchasing_setting_governing_area`, `purchasing_unit_pause` |
| `exchange` | 21 | `exchange_bulk_undo_run`, `exchange_bulk_undo_skip`, `exchange_catalog_page`, `exchange_catalog_version`, `exchange_change`, `exchange_client`, `exchange_client_capability`, `exchange_client_revocation`, `exchange_feed_horizon`, `exchange_installation`, `exchange_job_order_dirty`, `exchange_job_order_fingerprint`, `exchange_journal`, `exchange_keyed_write`, `exchange_loadout_link`, `exchange_loadout_take_over`, `exchange_name_withholding`, `exchange_refinery_order_link`, `exchange_settings`, `exchange_share_origin`, `exchange_ship_link` |
| `patchchange` | 5 | `patch_change`, `patch_change_effect_count`, `patch_change_relocation`, `patch_change_wipe_exception`, `patch_change_wipe_group` |
| `traderoute` | 11 | `trade_route_data_job`, `trade_route_flight`, `trade_route_flight_history`, `trade_route_flight_loading`, `trade_route_flight_plan`, `trade_route_mission`, `trade_route_saved`, `trade_route_shared`, `trade_route_stop_overheads`, `trade_route_stop_rating`, `trade_route_unit` |

The listed crossings:

| Crossing | Foreign tables | Why |
| --- | --- | --- |
| The four V252/V260 change-feed triggers on `personal_blueprint`, `default_blueprint`, `inventory_item`, `ship` | `exchange_change` (write), `app_user` (read) | The exchange's key log is written with the row (ADR-0224) |
| The V293 change-feed trigger `trg_org_unit_exchange_change` on `org_unit` | `exchange_change` (write), `app_user`, `ship`, `inventory_item` (read) | A renamed unit re-announces its ships and, since V296, the lots of its pool in the exchange's key log (REQ-XCH-017, REQ-XCH-042, ADR-0261) |
| The V296 org-stock triggers on `inventory_item` (extended), both allocation tables and `org_unit_membership` | `exchange_change` (write), `org_unit`, `inventory_item` (read) | A change of a pool's shared rows, an earmark or a join is written to the org-stock feed keyed by unit (REQ-XCH-042, ADR-0257) |
| The V297 org-stock triggers on `app_user`, `exchange_name_withholding` and `mission` | `exchange_change` (write), `inventory_item`, `inventory_item_mission_allocation`, `org_unit` (read) | A holder's rename or name withholding, or the rename of an earmarked mission, re-announces the lots whose entries show it (REQ-XCH-043, REQ-XCH-044) |
| The V791 loadout feed triggers on `ship`, `ship_loadout`, `ship_active_loadout`, `ship_loadout_note` and `share_code`, and its function `exchange_record_loadouts` | `exchange_change` (write), `app_user`, `ship`, `ship_loadout` (read) | Every write of a loadout, its ship, active mark, share or notes is sequenced for the ship's owner. An import, and an item that starts or stops being offered, change how loadouts stand without writing them, so the backend announces those by their ids (REQ-LXCH-003) |
| The V462 change-feed trigger `trg_ship_type_exchange_change` on `ship_type` | `exchange_change` (write), `app_user`, `ship` (read) | A ship type gaining or losing its P4K GUID changes its `typeStatus`, so every ship of the type is re-announced to its owner through `exchange_record_ship_type_ships`, which the exchange's `ShipTypeStatusObserver` calls for a concept mark too; V462 runs it once for every type, so every ship is in the feed once (REQ-XCH-017) |
| The V359 change-feed triggers on `location`, `city`, `space_station` and `starmap_object` | `exchange_change` (write), `app_user`, `ship`, `inventory_item`, `org_unit`, since V367 `refinery_order` (read) | A change of what a place's location reference serialises to re-announces the ships, stock lots, refinery orders and org-stock lots at that place (REQ-XCH-018, REQ-XCH-051) |
| The V445 dirty-mark triggers `trg_<table>_exchange_dirty` on `job_order`, its material and item lines, assignees, support, claims and order-money tables, on `inventory_item_job_order_allocation` and `inventory_item`, and on `org_unit` | `exchange_job_order_dirty` (write), `job_order`, `exchange_job_order_fingerprint` (read) | A source write marks its job order for the exchange fingerprint worker; a Profit hierarchy change marks every order of the client set (REQ-OXCH-003, ADR-0406) |
| The V447 job-order log triggers on `exchange_job_order_fingerprint` and `job_order_assignees`, and the V447 extensions of the change-feed triggers on `org_unit_membership`, `org_unit`, `app_user` and `exchange_name_withholding` | `exchange_change` (write), `job_order`, `job_order_participation`, `job_order_assignees`, `exchange_job_order_fingerprint`, `org_unit`, `app_user` (read) | A changed fingerprint announces its order per unit and per assignee, old and new; a membership, a unit's activation, a unit's or an assignee's name, a name withholding and an assignee's own note announce the job orders they touch (REQ-OXCH-003, ADR-0406) |
| The V367 change-feed triggers on `refinery_order` and `refinery_good` | `exchange_change` (write), `app_user` (read) | An order and its goods announce the order to its owner, once per writing transaction (REQ-XCH-051) |
| The V469 change-feed trigger `trg_hangar_loaner_hidden_exchange_change` on `hangar_loaner_hidden` | `exchange_change` (write), `app_user`, `ship` (read) | A hide mark that is set, cleared or moved announces the member's loaner of its type under `LOANER` when one is held (REQ-XCH-058) |
| The V296/V297 org-stock trigger functions as V429 replaced them | `exchange_change` (write), `org_unit`, `inventory_item`, `inventory_item_mission_allocation` (read) | A shared row's own write, or the write of its earmarks, names the row in `exchange_change.org_entry_id` (partial index `idx_exchange_change_org_entry`, only the row id, purged with the feed); a lot-level re-announce leaves it `NULL` (REQ-PATCH-057) |
| `InventoryItemRepository#findExchangeLots`, `#findExchangeLotsByKeys`, `#findExchangeOrgLots`, `#findExchangeOrgLotsByKeys` | `city`, `game_item`, `location`, `material`, `space_station`, `starmap_object` (read) | Catalogue names and the place's starmap GUID joined into the exchange's stock lots |
| The data export sections `loadouts`, `loadoutSlots`, `loadoutNotes` and `loadoutWeaponAssignments` of `loadout` | `ship`, `ship_type`, `game_item` (read) | A loadout has no member column; its rows and those of its slots, notes and weapon assignments reach the member through the ship's owner (REQ-LOADOUT-050, listed in `PersonalDataExportOwnershipTest`) |
| The data export section `missionLoadoutChoices` of `mission` | `ship`, `ship_type`, `ship_loadout` (read) | A choice has no member column; it reaches the member through the ship's owner (REQ-LOADOUT-050, listed in `PersonalDataExportOwnershipTest`) |
| `PersonalBlueprintRepository#grantDefaultBlueprintsToAllUsers` | `app_user` (read) | Grants the default set to every active account in one statement |
| `OperationPayoutStatusRepository#rekeyDeletedMember` | `mission`, `mission_participant` (read) | Re-keys a deleted member's payout marks to the key of the member's participation (REQ-DATA-008) |

**Acceptance**

- [x] A table without an owner, a table owned twice, an owner that is not a module and an owned
  table that no longer exists each fail the build.
- [x] A trigger or native statement naming a foreign table outside the list fails, and so does a
  listed crossing that no longer happens; a class running SQL outside a repository fails unless it
  is listed.
- [x] Every table and column a trigger function names exists; the five change-feed triggers are
  among those checked.
- [x] A table of the map missing from the module table, listed under another module or listed
  twice, and a row whose count differs from its list each fail the build.
- [x] Each rule is proven able to fail: a table created, a cross-module trigger attached, a change-feed
  column and the change-feed table renamed — each inside a rolled-back transaction — and a planted
  repository and SQL caller are all reported. The selection floors, the fewest tables, triggers and
  native statements a sweep must see, are `TableOwnershipTest`'s `TABLE_FLOOR`, `TRIGGER_FLOOR` and
  `NATIVE_STATEMENT_FLOOR`.

**Loaner rows in `ship`** (V465, REQ-HANGAR-035). `ck_ship_origin` admits `PLEDGE`, `IN_GAME`,
`UNKNOWN` and `LOANER`; `ck_ship_loaner_fields` keeps a `LOANER` row without name, insurance,
pledge data or origin lock; the partial unique index `uq_ship_loaner_per_owner_and_type` on
`(owner_id, ship_type_id) WHERE origin = 'LOANER'` holds one loaner of each type per member. The
change-feed functions V465 replaces (`exchange_ship_changed`, `exchange_record_ship_type_ships`,
`exchange_record_location_entries`, `exchange_org_unit_changed`) leave `LOANER` rows out of the
ship resource, so the exchange's ship feed never names a loaner (REQ-XCH-017).

**The loaner change log** (V469, REQ-XCH-058). `ck_exchange_change_resource` admits `LOANER`.
`exchange_ship_feed(origin)` names the resource of a `ship` row — `LOANER` for a loaner, `SHIP`
for an own ship, which never changes since a row's origin never does — and the ship trigger, the
location re-announcement (`exchange_record_location_entries`) and the unit re-announcement
(`exchange_org_unit_changed`) log each row under it. `exchange_record_ship_type_ships` stays on
`SHIP` only: a loaner carries no `typeStatus`. `ship.loaner_granting_types uuid[]` holds the
distinct types of the owner's own ships that grant the loaner, as the reconciler last computed
them; `ck_ship_granting_types_of_loaner` keeps it empty on every other row. Only the reconciler
writes it, by its own statement outside the row `version`, and a rewrite logs the loaner through
the ship trigger (REQ-HANGAR-036).

**Loaner hide marks** (V468, REQ-HANGAR-044). `hangar_loaner_hidden (owner_id, ship_type_id,
hidden_at)`, keyed by both ids, is the only source of a member's mark on a loaner type; it is
not keyed by the loaner's row, so it outlives the loaner. Both foreign keys cascade: the
account erasure removes a member's marks with the account, the deletion of a ship type its
marks. The account merge and the ship-type merge move the marks (REQ-SEC-046, REQ-DATA-042).
V469's trigger announces the member's loaner of the mark's type in the loaner feed whenever a mark
is set, cleared or moved (REQ-XCH-058).

**Enforced by:** `TableOwnershipTest`, `TableOwnershipSpecTableTest`,
`TriggerColumnResolutionTest` · **Code:**
`architecture/table-ownership.txt`, `SchemaCatalog`, `SqlReferences` (test sources)

### REQ-DATA-021 — every column that references a member has a disposition in each GDPR registry

A column **references a member** when it carries a foreign key to `app_user`, or when it is a `uuid`
named `user_id`, `owner_id`, `*_user_id`, `*_by`, `*_by_id` or `*_sub` (99 columns today, eight of
them without a foreign key). Each such column has a disposition in all three registries, or is
listed with its reason:

- **Erasure** (REQ-DATA-008, `UserDeletionService`): its foreign key cascades or nulls on delete;
  or the deletion resolves it before the account row goes, listed as a step the orchestrator or one
  of its participants is checked to call (11 columns: reassigned, nulled or purged); or it outlives the account by design
  (`audit_event.target_user_id`, `bank_audit_event.target_user_id`, REQ-AUDIT-001; and
  `p4k_import_job.created_by`, the enqueuing admin's id on an import job, pruned to seven days
  after every import run; `p4k_import_run.created_by`, the applying admin's id on a run, which
  is never pruned, REQ-P4K-005; `p4k_review_case.resolved_by`, the admin who resolved a review
  case, never pruned, REQ-P4K-016, and `p4k_review_case.ship_repair_by`, the administrator who
  queued a pending identity repair, moved to `resolved_by` when the import applies it, REQ-P4K-049;
  `p4k_correction.created_by` and `lifted_by` and `p4k_correction_reason_history.replaced_by`, the
  curators who made, lifted or re-reasoned a P4K correction, never pruned, REQ-P4K-091, REQ-P4K-093;
  and `patch_change.triggered_by` and `patch_change.phase_ended_by`, the admins who triggered a
  patch change and ended its home-location phase, never pruned, REQ-PATCH-001).
- **Export** (REQ-SEC-058, the `PersonalDataExportSection` participants of the modules): a
  section selects the member's rows by it, or it is listed as not exported. Today 100 columns are
  exported and 2 are not, each of which mirrors an exported record: `app_user.approved_by_id`, the
  admin of the latest approval, which `user_approval_event` records as an event, and
  `mission_ownership.owner_id`, the concurrency companion of `mission.owner_id`. A column that names
  the member as the actor on somebody else's or the organisation's record has a section of the
  member's own acts, without the other person (REQ-SEC-058, ADR-0415). The eight columns that held data about the member without a section
  (`bank_account_approval_limit.grantee_user_id`, `bank_account_grant.user_id`,
  `bank_booking_request.counterparty_user_id`,
  `material_exchange_request_interest.interested_user_id`, `mission.party_lead_user_id`,
  `mission_unit.responsible_user_id`, `org_unit.grand_admiral_user_id`, `user_roles.user_id`)
  each have one since 2026-10-03 (REQ-SEC-058), and the not-exported list no longer admits a
  column that holds data about the member. The other columns of the member's tables and the
  tables hanging off them are held to a decision of their own (REQ-SEC-058, ADR-0412,
  `PersonalDataExportColumnCoverageTest`); a key condition may compare a text column with
  `CAST(:userId AS VARCHAR)`.
- **Merge** (REQ-SEC-046, `UserAccountMergeService`): it follows the member or stays with the act,
  as the union of the modules' `UserReassignmentParticipant` declarations; only
  `p4k_import_job.created_by`, `p4k_import_run.created_by`, `p4k_review_case.resolved_by`,
  `p4k_review_case.ship_repair_by`, `p4k_correction.created_by`, `p4k_correction.lifted_by`,
  `p4k_correction_reason_history.replaced_by`, `patch_change.triggered_by` and
  `patch_change.phase_ended_by` are listed as not merged. `UserAccountMergeCoverageTest` holds the
  foreign-key columns as before; this requirement adds the ones without a key.

**Acceptance**

- [x] A new member-referencing column without a disposition fails in each registry; a listed
  column that no longer exists fails; a column listed as not exported that a section exports fails.
- [x] Every listed deletion step is a call `UserDeletionService` or an `UserErasureParticipant`
  makes.
- [x] The export check reads the union of the sections every `PersonalDataExportSection` declares,
  found by scanning: a section a participant declares counts, a column no participant declares
  fails, and each section sits in the module that owns the table it filters
  (`PersonalDataExportOwnershipTest`).
- [x] Proven able to fail: a table with a non-cascading foreign key to `app_user` and an
  unregistered `*_by` column, created in a rolled-back transaction, is reported by all three
  registries; a deletion step the service never calls is reported. Selection floor: 56 columns.

**Enforced by:** `GdprParticipantCoverageTest`, `UserAccountMergeCoverageTest`,
`UserIdentityColumnForeignKeyTest` · **Code:** `UserDeletionService`, the `UserErasureParticipant`
implementations, the `PersonalDataExportSection`
implementations, `UserAccountMergeService`, the `UserReassignmentParticipant` implementations

#### The navigation module (ADR-0298)

> **Status: shipped** (ADR-0298, ADR-0299, map #2800). The root table, the favourites, the hidden
> pages, the order, the appearance (desktop mode, shortcut switch, start pages), the phone tab bars
> and the dashboards (`navigation_dashboard_layout` per mode with its version, and
> `navigation_dashboard_widget` per instance with its option version) are stored.

The `navigation` module keeps one root row per member, `navigation_preferences`, which references
`app_user (id)` with `ON DELETE CASCADE` and carries the version counter of every section. Every
further preference table (today `navigation_favourite`, `navigation_hidden`, `navigation_order`, `navigation_appearance`, `navigation_tab_bar` and `navigation_dashboard_layout`,
whose instances `navigation_dashboard_widget` reference the layout) references that root, never `app_user`,
with `ON DELETE CASCADE`, in a column that is not named like a member column. The root takes a
disposition in all three registries: **erasure** by the cascade; **export** in the one section
`navigationPreferences` (REQ-SEC-058); **merge** as the column
`navigation_preferences.user_id`, which follows the member, with the navigation-specific overlap
rule of REQ-SEC-046. None is listed as not exported or not merged. Every write, a prune included,
takes the member's root lock (a version bump or a pessimistic read of the root, or of the dashboard
layout) before it reads the values it decides on, so a write never acts on a snapshot older than a
committed change, and root-before-child is the one lock order.

**Enforced by:** `GdprParticipantCoverageTest`, `UserAccountMergeCoverageTest`,
`UserIdentityColumnForeignKeyTest`, `NavigationUserReassignmentTest` · **Related:** REQ-SEC-046,
REQ-SEC-058, ADR-0298

### REQ-DATA-022 — a cached instance is never edited; caches move to read models

The master-data caches are Caffeine caches that hold object references, so every reader shares the
instance a `@Cacheable` method returned. **No mutator may edit that instance**: a write loads the
entity from the repository inside its own transaction. Today's catalogue mutators are safe only
because they call their own `@Cacheable` getter through self-invocation, which bypasses the cache
proxy; a query/command split would route the same call through the proxy, edit the shared
instance, and — since `@CacheEvict` does not run when the write throws — leave the edit in the
cache after a failed write.

A cache holds read models, never an `@Entity` (plan §5.6, Phase 4). The thirteen catalogue
services switched on 2026-10-12: a cached method maps the entity to its existing wire record
(`CityDto`, `LocationDto`, `MaterialDto`, …) in its own read-only transaction and caches that
immutable record; cache names, keys, TTLs and evict triggers are unchanged and so is the JSON, and
a mutator loads the entity through a private `require…` method, never through its cached getter.
Role and squadron reads also cache detached scalar records; role permissions are copied into
unmodifiable sets. No entity-cache exception remains. Their existing wire representations, cache
keys, TTLs and write invalidation remain compatible.

**Acceptance**

- [x] For every service with a `@Cacheable` method, every mutating method (an evicting annotation,
  or a non-read-only transaction) has a case that reads through the cache, runs the mutator through
  its proxy, and finds every field of every returned instance unchanged; the case list must equal
  the discovered mutators (45 today).
- [x] No method calls another class's `@Cacheable` method and a setter on the entity it returns.
- [x] No new `@Cacheable` method returns an entity or a container of entities.
- [x] Proven able to fail: a planted query/command split, as beans of the invariant test, is
  caught editing the cached instance; the same split and a planted entity cache are reported by
  the structural rules. Selection floor: 33 `@Cacheable` methods.
- [x] Each directly cached catalogue response is pinned through its controller against real Postgres: cold it
  shows the seeded row field by field, warm it loads no entity and prepares no statement beyond
  the controller transaction's change-source stamp, and answers the same JSON; the mutators evict
  it (`CatalogueCachedReadsTest`).
- [x] The ship picker composes its response from public drive data and live reads. Its controller
  shows the seeded type field by field against real Postgres, returns the same JSON on a warm
  read with the same choices and reflects a committed port correction on the next call.
  A warm drive projection costs exactly one revision query across capability, support, port
  and drive reads. Type metadata, the member's hangar, outfits and the patch label stay outside
  that projection (`QuantumDriveReuseIntegrationTest`).

**Enforced by:** `CachedCatalogueEntityInvariantTest`, `CacheableEntityRulesTest`,
`CatalogueCachedReadsTest`, `QuantumDriveReuseIntegrationTest` · **Code:** `CacheConfig`,
`QuantumDriveReads`, the catalogue `…Service` classes

### REQ-DATA-023 — every quality lies in 0–1000

Every material quality and every quality floor the system stores lies in **0 to 1000 inclusive**:
`inventory_item.quality`, `refinery_good.quality`, `job_order_handover_item.quality`,
`blueprint_ingredient.min_quality`, the `quality_min` /
`quality_max` bounds of `blueprint_requirement_modifier` and `blueprint_modifier_segment`,
`material_exchange_request.min_quality` and `quality_tier.min_quality`. The bound holds in three
places, so no path can slip past it:

- **The database** checks it (`ck_*_quality_range`, V265; `ck_quality_tier_min_quality`, V261;
  `ck_material_exchange_request_min_quality`, V224).
- **Input from members and clients** is refused with a 400: every write DTO carrying a quality uses
  the shared `@QualityValue` constraint (`Quality.MIN` / `Quality.MAX`), not its own `@Min` / `@Max`.
  The one deliberate exception is a **refinery extraction** (`RefineryExtractGoodDto`, web import
  and exchange draft): the SC extractor sends `-1` for a grade it could not read, so the draft
  carries the value with an `OUT_OF_RANGE_QUALITY` warning instead of failing the whole screenshot,
  and the range is enforced when the member saves the corrected order (`RefineryGoodDto`).
- **External catalogue data** (SC Wiki and P4K blueprints) is **clamped** to the range with a
  warning in the log (`Quality.clampImported`), because one out-of-range value must not abort a whole
  sync.

Production held no value outside the range when the checks were added (read-only count,
2026-10-03).

**Acceptance**

- [x] A quality tier with floor 1001 is refused by the database; the seven `ck_*_quality_range`
  constraints exist (`V261QualityTierMigrationTest`).
- [x] Every quality-carrying write DTO uses `@QualityValue`; 1000 passes, 1001 is a 400.
- [x] An imported ingredient minimum or modifier bound above 1000 is stored as 1000.

**Enforced by:** `V261QualityTierMigrationTest`, `QualityTierServiceTest` · **Code:** `Quality`,
`QualityValue`, V265, `ScWikiBlueprintSyncService`, `P4kImportService`

### REQ-DATA-024 — a game item's size, grade and class come from the SC Wiki only (ADR-0283) *(superseded)*

> [!warning] Superseded 2026-11-05 by
> [REQ-P4K-017…019](p4k-catalogue.md#req-p4k-017--the-p4k-leads-a-game-items-attributes-and-the-sc-wiki-fills-only-its-gaps)
> / [ADR-0337](../adr/0337-the-p4k-catalogue-leads-a-game-items-attributes-and-the-sc-wiki-fills-gaps.md)
> — kept for the reasoning. The P4K catalogue leads size, grade and class and the SC Wiki fills
> only its gaps; the rule below holds until those requirements are implemented.

A `game_item` row carries a ship component's **size** (`size_class`), **grade** (`grade`) and
**class** (`item_class`). All three are written by the SC Wiki item sync and by nothing else: the
P4K import and the UEX sync leave them alone.

- **Class.** The sync binds the payload's top-level `class` key and maps it to
  `ShipComponentClass` (`MILITARY`, `CIVILIAN`, `INDUSTRIAL`, `STEALTH`, `COMPETITION`), matched
  trimmed and case-insensitively. The column is a fixed value set: a CHECK constraint
  (`ck_game_item_item_class`, V307) admits exactly the enum's names or `NULL`.
- **An unknown class value** is stored as no class. The sync logs it once per value and backend process
  (WARN; values compared case-insensitively, at most 32 distinct ones remembered, each
  length-capped), increments `basetool_catalogue_item_class_unknown_total` once per affected item,
  and carries on — one new in-game class never fails a sync, and it never disappears silently.
- **An absent field keeps the stored value.** A payload whose `size`, `grade` or `class` is missing
  or blank leaves the column as it is; only a present value overwrites it. A present but
  non-numeric `size` still clears `size_class`, and a present but unknown `class` still clears
  `item_class`.
- The binding stays inside the captured key set of REQ-DATA-015: `class` is part of the
  `/api/items` key set already.

**Acceptance**

- [x] After a wiki item sync, a payload with `class: "Military"` stores `MILITARY`.
- [x] An unknown class leaves the column empty, increments the counter once per item, and the item
  is still written.
- [x] A payload without `size`, `grade` and `class` keeps the three stored values.
- [x] The CHECK constraint holds exactly the enum's values (`V307MigrationTest`).

**Enforced by:** `ShipComponentClassTest`, `ScWikiItemSyncServiceClosureTest` class cases,
`V307MigrationTest`, `ExternalCatalogueMappingTest` · **Code:** `ShipComponentClass`,
`ScWikiItemSyncService#applyWikiFields`, V307 · **Issues:** #2720

### REQ-DATA-025 — a P4K description is stored with real line breaks *(moved)*

> [!note] Moved 2026-11-05 to
> [REQ-P4K-045](p4k-catalogue.md#req-p4k-045--a-p4k-description-is-stored-with-real-line-breaks)
> in [`p4k-catalogue.md`](p4k-catalogue.md), the spec of the P4K import. The id stays reserved here.

### REQ-DATA-026 — a UEX vehicle reaches its ship type through a curated alias when nothing else ties them (ADR-0307)

UEX serves some vehicles without the in-game UUID and under a name that differs from the in-game
one (`San tok.Yāi` / `San'tok.yāi`, `Ares Inferno Starfighter` / `Ares Star Fighter Inferno`). The
UEX vehicle sync then finds no row and seeds a `UEX_ONLY` ship type, and the SC Wiki sync and the
P4K import seed a second one for the same ship. Both halves live on; hangar ships, mission units
and items bind to either.

The `ship_type_uex_alias` table ties such a UEX vehicle id to the game class name of its ship type
(one row per vehicle, the class name unique ignoring case). The table is curated by migration; no
request and no sync writes it.

- **The UEX vehicle sync** resolves by `external_uuid`, then `uex_vehicle_id`, then the aliased
  class name when exactly one ship type carries it, then the name and the full name
  (REQ-DATA-041), then the one ship type holding an RSI identity whose slug is the last path
  segment of the vehicle's store URL (REQ-P4K-087), and only then seeds. A store slug the store URLs
  of several fetched vehicles end in is no identity evidence, as a shared game UUID is not
  (REQ-DATA-033): UEX files some concept ships under the store page of another ship
  (`Starlancer BLD` under `Starlancer-TAC`, `CSV-FM` under `CSV-SM`).
- **The SC Wiki vehicle sync** resolves by `external_uuid`, then the ship type whose `p4k_uuid` is
  the Wiki vehicle's UUID, then the ship type that holds the UEX vehicle id aliased to its class
  name, then the name or the in-game name when only one Wiki vehicle carries it (ADR-0379,
  REQ-DATA-041). A Wiki
  vehicle whose name several Wiki vehicles share (`AEGS_Hammerhead` / `AEGS_Hammerhead_GS`) and a
  stored ship type already holds stays unlinked and is reported as `SOURCE_IDENTITY_CONFLICT`; it
  never seeds a second row of that name, which `ship_type.name`'s unique key would refuse. When the
  holding row's game UUID or P4K GUID belongs to a vehicle of the same census, the variant counts
  as covered and leaves the census complete, so the REQ-DATA-014 sweep still runs; a holder without
  a game UUID or with one the census lacks keeps the run incomplete, with these exceptions:
  - **A game UUID change follows the P4K GUID.** A ship type found through its `p4k_uuid` whose
    `external_uuid` the census no longer carries moves to the Wiki vehicle's UUID, reported as
    `VEHICLE_RELINKED`. A game UUID the census still carries is never moved; that stays a conflict.
  - **A name held by a departed vehicle of another class** — the holder's game UUID is absent from
    the census and its class name differs from the Wiki vehicle's — is reported as
    `SOURCE_IDENTITY_CONFLICT` and leaves the Wiki vehicle unlinked, but keeps the census complete.
    Without both class names, or with equal ones, it stays a blocking conflict.
  - **A name shared by a base and its variants goes to the base.** When exactly one of the Wiki
    vehicles carrying the name has a class name that every other carrier's class name extends by an
    underscore suffix (`RSI_Galaxy` for `RSI_Galaxy_TEMP_Cargo` and `RSI_Galaxy_TEMP_Medical`), that
    base vehicle links the holding row by name and the others are reported as covered siblings, so
    the census stays complete. Without such a base the shared name stays a blocking conflict. A
    variant never seeds a row under a name its base carries. A row a variant of the same census
    already holds, with no P4K GUID, moves to the base (`RSI_Skylark_Display` to `RSI_Skylark`): it
    takes the base's game UUID and class name, reported as `VEHICLE_RELINKED`. This is the one move
    of a game UUID the census still carries. A row the P4K ties to the variant stays with it.
  - **A vehicle of a ship type merged away belongs to its survivor.** A Wiki vehicle no step places
    whose game UUID a ship type merged away held (REQ-DATA-042), such as a vanished edition the Wiki
    still lists, seeds no row: it is reported as `SOURCE_IDENTITY_CONFLICT` and keeps the census
    complete.
  - **An edition whose aliased class name leads to its base's row belongs to that base.** A Wiki
    vehicle that finds a ship type with another game UUID only through the UEX alias of its class
    name (`KRIG_S65_Stingray_BALLISTIC`), where a vehicle of the same census links that row and the
    vehicle's class name extends the row's by an underscore suffix (`KRIG_S65_Stingray`), seeds
    nothing: it is reported as `SOURCE_IDENTITY_CONFLICT` and keeps the census complete. Any other
    alias hit on a row with another game UUID stays a blocking conflict.
- **The P4K import** resolves by `external_uuid`, then the class name, and when no row carries the
  class name, the ship type that holds the aliased UEX vehicle id, then the name.
- A row matched through the alias keeps its own `name`; each source writes only its own columns, as
  for any other match.
- **V310** created the table, curated the twelve pairs found in production and merged each pair
  whose UEX half is `UEX_ONLY` without a class name and whose class name is unique. The other half
  survives with its in-game name and takes the UEX columns, the UEX vehicle id and every `ship`,
  `mission_unit` and `game_item` reference; each moved row's `version` is bumped, and the UEX half
  is deleted.

**Acceptance**

- [x] A UEX vehicle whose alias names a single ship type updates that row instead of seeding one; an
  alias naming several rows falls through to the name.
- [x] A Wiki vehicle and a P4K ship whose class name is aliased link the UEX row instead of seeding
  a twin.
- [x] A Wiki vehicle sharing its name with another Wiki vehicle links nothing by name; when the name
  is already stored, it is reported as an identity conflict and no insert reaches the database.
- [x] A variant whose shared name a sibling of the same census holds does not block the sweep; a
  holder outside the census does.
- [x] A ship type whose game UUID left a complete census follows the Wiki vehicle carrying its P4K
  GUID, and a variant sharing its name counts as covered in either order; a P4K GUID match never
  moves a game UUID the census still carries.
- [x] A name held by a departed vehicle of another class is reported without blocking the sweep;
  the same class name still blocks it.
- [x] The base of a shared name links the stored row whatever the census order, its variants count
  as covered and the sweep runs; carriers without a base among them still block it.
- [x] The base of a shared name takes over the row a variant holds, in either census order, and a
  second run moves nothing; a variant listed first seeds no row of its own; a row whose P4K GUID is
  the variant's stays with the variant.
- [x] A Wiki vehicle whose ship type was merged away seeds no row and keeps the census complete; an
  edition merged into a survivor without a Wiki identity leaves its Wiki UUID behind unless that
  UUID is the survivor's P4K GUID (`ScWikiVehicleSyncServiceTest`, `ShipTypeMergeServiceTest`).
- [x] An edition whose aliased class name finds the row its base of the same census links counts as
  covered in either census order and the sweep runs; an alias hit on a covered row of an unrelated
  class still blocks it (`ScWikiVehicleSyncServiceTest`).
- [x] The V310 merge moves every reference onto the survivor, carries the UEX columns over, bumps
  the versions and deletes the UEX half; a half that is not `UEX_ONLY`, or an ambiguous class name,
  merges nothing.
- [x] A vehicle whose store slug another fetched vehicle's store URL also ends in finds no ship type
  by it and seeds a row of its own (`UexVehicleServiceUuidMatchTest`).

**Enforced by:** `UexVehicleServiceUuidMatchTest`, `ScWikiVehicleSyncServiceTest`,
`P4kImportServiceTest`, `V310MigrationTest` · **Code:** `ShipTypeUexAlias`, the three
`ShipTypeRepository#findBy…UexAlias…` queries, `UexVehicleService`, `ScWikiVehicleSyncService`,
`P4kImportService`, V310

### REQ-DATA-027 — a crafted item's blueprint stat base values come from the SC Wiki item payload (ADR-0309) *(superseded)*

> [!warning] Superseded 2026-11-05 by
> [REQ-P4K-030](p4k-catalogue.md#req-p4k-030--a-crafted-items-blueprint-stat-base-values-come-from-the-p4k-and-the-sc-wiki-fills-gaps)
> / [ADR-0342](../adr/0342-blueprint-stat-base-values-come-from-the-p4k-catalogue-and-the-sc-wiki-fills-gaps.md)
> — kept for the reasoning. The P4K catalogue leads the stat base values and the SC Wiki fills
> gaps (REQ-P4K-030, implemented in #3040); every stored value names its `source`.

A blueprint modifier names the stat it changes by its SC Wiki `property_key` (`health_maxhealth`,
`weapon_damage`, `armor_temperaturemin`, …) and gives only the factor a quality applies. The value
the factor multiplies is the crafted item's own stat. `game_item_stat` stores it: one row per game
item and stat (`BlueprintStatProperty`), the base value in the stat's unit, unique per item and stat.

- **Source.** The SC Wiki item sync writes the rows from the item payload — the detail response of
  `GET /api/items/{uuid}` or a row of a kind list endpoint (`/api/weapons`, `/api/vehicle-items`,
  `/api/armor`, …), which carry the same stat blocks; the residual `/api/items` list carries none.
  `BlueprintStatProperty` maps each of the 21 known property keys to its field (ADR-0309 lists them);
  a property key it does not list — today the three recoil keys — has no base value.
- **Craftable items only.** Only a payload with `is_craftable = true` writes rows.
- **Units.** A damage mitigation is stored as the fraction the armour absorbs
  (`1 − damage_resistance.physical.multiplier`), a salvage extraction efficiency as a fraction, a
  temperature in °C; every other stat as the Wiki serves it.
- **No zero, no wipe.** A missing, non-numeric or zero value writes no row, since a factor cannot
  change a zero base. A payload with values replaces the item's rows — updated in place, the stats
  it no longer carries deleted; a payload without any value leaves the stored rows alone, so a list
  row never wipes what a detail fetch stored.
- **Completion.** After the kind passes of a full run (`sync-all-items=true`), the sync fetches the
  detail of every item an active blueprint crafts that still has no row. The closure mode fetches
  every item's detail anyway.
- **Monitoring.** The gauge `basetool_catalogue_items_with_stats` counts the items with a row after
  each run; the alert `ScWikiItemStatsMissing` fires when it stays at zero.

**Acceptance**

- [x] Each of the 21 properties is read from its field; a mining laser's laser power wins over its
  zero damage per shot; the armour mitigation is `1 − multiplier`.
- [x] A zero, non-numeric or missing value yields no row; a payload without values, or one of an item
  that is not craftable, writes nothing.
- [x] Stored rows are updated in place, and a stat the payload no longer carries is deleted.
- [x] A full run fetches the detail of every blueprint output without a row and sets the gauge.

**Enforced by:** `ScWikiItemStatExtractorTest`, `GameItemStatWriterTest`,
`ScWikiItemSyncServiceClosureTest`, `ScWikiItemSyncServiceBackfillTest` · **Code:**
`BlueprintStatProperty`, `GameItemStat`, `GameItemStatRepository`, `ScWikiItemStatExtractor`,
`GameItemStatWriter`, `ScWikiItemSyncService`, V311

### REQ-DATA-028 — a UEX item id that moved to another item follows the UUID

UEX documents its item `id` as one that "may change during website updates". The item sync still
resolves by `uex_item_id` first, because UEX also serves wrong UUIDs on correct ids (copied items
inherited another item's in-game code until UEX added a duplicate check). An id match is
overridden only when both signals agree that the id moved:

- the row holding the incoming `uex_item_id` stores a **different** `external_uuid`, **and**
- another `game_item` row already stores the incoming UUID.

Such an item is held back until every category has been fetched. If its UUID occurs exactly once in
the run, the sync clears `uex_item_id` on the old row in its own transaction (the column is
`UNIQUE`) and then upserts the item, which now resolves by UUID; two swapped ids therefore end on the
right rows. If the UUID occurs more than once in the run, it is ambiguous and the id match stands.
The run summary reports the number of released ids as `idsReassigned`.

An id match that stands while the row stores a different UUID keeps the stored UUID and is counted
in `uuidMismatches`. Two UEX defects explain most of them, and neither is reported: a UUID UEX serves
on several item ids (a variant that inherited its base item's UUID), and a row whose stored UUID
is its P4K GUID (`external_uuid = p4k_uuid`), which the game data confirms. Any other mismatch — a
UUID only this item carries in a complete fetch, on a row no P4K GUID confirms — may be a wrong
match of ours: it is recorded as a `SOURCE_IDENTITY_CONFLICT` in the UEX sync report, with the UEX
id and both UUIDs, and counted as `uuidConflicts`.

**Acceptance**

- [x] Two items whose UEX ids are swapped keep their rows; each row ends with its new id.
- [x] A UUID served twice in one run never moves an id.
- [x] An id whose row stores another UUID that no row knows yet keeps its row and its stored UUID.
- [x] A kept mismatch is a `SOURCE_IDENTITY_CONFLICT` only when UEX serves its UUID on that item
  alone and the row's UUID is not its P4K GUID.

**Enforced by:** `UexItemSyncServiceTest` · **Code:** `UexItemSyncService`,
`GameItemRepository.findExternalUuidRefs`

### REQ-DATA-029 — a ship type's cargo capacity keeps its fraction

UEX serves cargo capacities below one SCU for small vehicles (0.8 SCU on the ATLS variants).
`ship_type.scu` is `NUMERIC(10, 3)` and the whole path — `UexVehicleDto`, `ShipType`, `ShipTypeDto`
and its frontend mirror — carries a `BigDecimal`, so no capacity is truncated to an integer. The
profit calculation multiplies by the exact capacity, and the ship picker prints it without trailing
zeros. While a ship's capacity is unknown (REQ-P4K-031), the calculation states the figures per SCU
and leaves those of a full load open.

**Acceptance**

- [x] A UEX payload with `"scu": 0.8` decodes to 0.8.
- [x] The ship picker of the profit calculation lists a ship with a fractional capacity.
- [x] A ship of unknown capacity gets no cost and no profit of a full load, not 0.

**Enforced by:** `UexClientTest`, `ProfitCalculationServiceTest`,
`ProfitCalculationPageControllerMvcTest` · **Code:** `UexVehicleDto`, `ShipType`, `ShipTypeDto`,
`ProfitCalculationService`, V334

### REQ-DATA-030 — UEX price averages, container sizes and terminal services are stored typed

The UEX sync stores these fields of UEX API 2.0, inside the key sets of REQ-DATA-015:

- **`GET /commodities_prices_all` → `material_price`.** `status_buy` and `status_sell` as
  `inventory_grade_buy` and `inventory_grade_sell`, UEX's inventory grade 0–7 of each side as an
  `INTEGER` (REQ-TRADE-003); a value outside the scale, and a row the sweep cleared, is `NULL`. The
  price lists show a row when either side is traded, which is a grade above 0, or has a positive
  price. `price_buy_avg` and `price_sell_avg` as `NUMERIC` like `price_buy`; `scu_buy_avg`,
  `scu_sell_avg` and `scu_sell_stock_avg` as `BIGINT` like `scu_buy`, `scu_sell` and
  `scu_sell_stock`, since UEX delivers SCU figures beyond the `INTEGER` range; `container_sizes` as
  `INTEGER[]` in UEX order. A blank or partly non-numeric list (`UexValues.parseContainerSizes`) is
  stored as `NULL`, never half-parsed.
- **Changes to the public price matrix.** In the same chunk as the price rows, keep the first
  state and each change of the accepted terminal and commodity pair in `trade_market_observation`
  ([ADR-0525](../adr/0525-uex-market-observations.md)). Copy the pair's IDs at receipt, both
  sides' prices, averages, supply, forecast demand, destination stock, grades, box sizes and the
  report time. Preserve zero and missing values separately. Record the row's known game version
  and start, the live version and start known to the price job, and when this state first became
  available here. The hourly feed alone does not establish a build for each report.
  A correction under the same report time adds a state. Comparing to the last state in receipt
  order also keeps a return to a previous value. An unchanged poll adds nothing up to and
  including 30 days after first receipt. After that the next accepted quote starts a new
  window even if the range job has yet to remove the expired state.
  Unusable rows and the sweep of missing listings contribute no observation. A partial import
  keeps only committed chunks. No member, flight, account or reporter data enter this history.
  The range job removes states first received more than 30 days ago before its network calls.
  Deleting the price row removes its states. Price spans keep their separate report-time rule
  (REQ-TRADE-199).
- **`GET /commodities_prices?id_terminal=…` → `material_price`** (REQ-TRADE-198).
  `price_buy_min_month`, `price_buy_max_month`, `price_sell_min_month` and `price_sell_max_month` as
  `range_buy_low`, `range_buy_high`, `range_sell_low` and `range_sell_high`, `NUMERIC`; a side is
  `NULL` when UEX sends 0 or a lowest price above the highest. `game_version` as text and the first
  report of that version as `game_version_since`.
- **`GET /vehicles` → `ship_type`.** `container_sizes` as `INTEGER[]`, parsed like the list of a
  price row (REQ-TRADE-018).
- **`GET /terminals` → `terminal`.** `max_container_size` as `INTEGER`; `is_refinery`, `is_refuel`
  and `is_repair` as nullable `BOOLEAN` (an absent flag stays `NULL`); `game_version` as text, a
  blank value as `NULL`. `is_refinery` is UEX's claim for the location and is set on terminals of
  every type; the refinery kiosk itself stays `type = 'refinery'` (REQ-REFINERY-020).
- **Where they show.** The material detail price list (`MaterialPriceDto`) carries the five averages
  and the container sizes: the page shows a positive average price below each price, the positive
  SCU averages as the price cell's tooltip and the container range (`1–32`, full list as tooltip)
  in its own column; a zero average is UEX's "no data" and is not shown. `TerminalDto` carries the
  terminal fields; the admin UEX terminal tables show the largest container, the services as chips
  and the game version.
- **Averages of an older game version are not stored.** A price run stores both average prices as
  `NULL` for a row that counts as last reported before the live game version (REQ-TRADE-199), so every
  reader falls back to the last reported price without a check of its own. The average is back with the
  first price run after a new report, or after the price range run has found that the row is of the live
  version (REQ-TRADE-198). The first price run that knows a live version thus stores no average until the
  first price range run and the price run after it are through, about two hours at the longest. While no
  live version is known, every average is stored. The average amounts are stored as UEX sends them; no
  figure is computed from them.
- **Expected price.** Whatever compares terminals or values an amount takes a side's *expected
  price*: UEX's average, or the last reported price while the average is missing, zero or negative.
  A side without a positive last reported price is not traded there and has no expected price, even
  while the row still stores an average. The rule has one home, `ExpectedPrice`; no query, script or
  other class repeats it. It serves the material page's figures (REQ-UI-015), the price overview's
  cells, rings and „Spanne" (REQ-UI-014), the material cards (REQ-UI-039), the Lager's sale value
  (REQ-INV-072), the profit calculator (REQ-UI-027) and the commodity filter of the star map with
  the best prices of its area (REQ-MAP-024, REQ-MAP-019), and the trade routes (REQ-TRADE-200). On a tie the
  sale value, the profit
  calculator and the material page take the terminal first by name, ignoring case; the star map takes
  the later report. `MaterialPriceDto` and `MaterialMatrixItemDto` carry it as `expectedPriceBuy`
  and `expectedPriceSell` beside the last reported prices, `StarmapOfferDto` as `price` beside
  `lastPrice`. The price table of the material page, the terminal choice when stock is booked out as
  sold and the trade tab of a place on the star map (REQ-MAP-017) show the last reported price.
  Decided by the owner on 2026-12-27: over 7,181 reports the average missed the next reported price by 4.3 % on average
  and by 13.6 % at the 95th percentile, the last reported price by 4.7 % and 20.0 %.

**Acceptance**

- [x] A price sync writes both inventory grades, the five averages and the parsed container sizes; a
  terminal sync writes the services, the container limit and the game version.
- [x] Repeat polls, quantity-only changes, same-time corrections and version boundaries retain
  distinct states in receipt order. Incomplete imports and cleanup preserve the history contract.
  *`TradePriceReportsTest`, `UexCommodityPriceRunIntegrationTest`, V806.*
- [x] `container_sizes` round-trips through PostgreSQL in UEX order via the detail price query.
- [x] A vehicle sync writes a ship type's container sizes as a list; the texts stored before became
  the same lists.
- [x] The material detail page and the admin UEX terminal table render the values, and dashes where
  UEX has none.
- [x] The expected price is the average, else the last reported price, and absent for a side without
  a positive last reported price. *`ExpectedPriceTest`.*
- [x] After a patch the trade routes, the profit calculator, the sale value, the price overview and the
  star map count a row with its last reported price, and with the average again once it was reported.
  *`OutdatedAverageIntegrationTest`.*

**Enforced by:** `ExpectedPriceTest`, `OutdatedAverageIntegrationTest`, `ExternalCatalogueMappingTest`,
`UexValuesTest`,
`UexCommodityPriceSyncServiceTest`, `UexUniverseSyncServiceTest`, `MaterialMatrixQueryDataTest`, `MaterialTerminalPricesTest`,
`MaterialsPageControllerMvcTest`, `AdminUexPageControllerMvcTest`,
`V650MaterialPriceInventoryGradesMigrationTest`, `UexVehicleServiceUuidMatchTest`,
`V651ShipTypeContainerSizesMigrationTest` · **Code:** `MaterialPrice`, `ShipType`, `Terminal`,
`UexCommodityPriceSyncService`, `UexVehicleService`, `UexUniverseSyncService`,
`MaterialTerminalPrices`, `ExpectedPrice`, `TradePrice`, V335,
V650, V651

### REQ-DATA-031 — a material's UEX locations are a join to the location tables, replaced on every complete commodity sync

UEX `GET /commodities` names where a commodity can be found in five comma-separated id lists:
`ids_star_systems`, `ids_planets`, `ids_moons`, `ids_orbits` and `ids_poi`. The backend stores them
as `material_occurrence` rows, never as the CSV string: one row per material and location, a foreign
key to exactly one of `star_system`, `planet`, `moon`, `orbit` or `poi` (a check constraint holds
it), unique per material and location.

- **Source.** `UexCommodityService` hands every non-empty commodity catalogue to
  `UexCommodityOccurrenceSync` after the commodity upsert, which runs after the universe sync, so
  the material and the location ids resolve. An empty catalogue changes nothing.
- **Replace.** For each commodity of the catalogue whose material resolves, the stored set becomes
  exactly the listed locations: rows still listed stay, rows no longer listed are deleted, new ones
  are inserted, in chunk transactions (REQ-DATA-005). An absent or blank list means no location of
  that kind. A material the catalogue does not carry keeps its rows.
- **Unknown ids.** A listed id with no local location row, and a non-numeric entry, is skipped; the
  run's log line counts the skipped ids.
- **Read.** `GET /api/v1/materials/{id}/occurrences` (any signed-in user) lists the material's
  locations by kind (star system, planet, moon, orbit, point of interest), then by name, each with
  its star system and the body it belongs to; an unknown material yields an empty list. No page
  shows them yet.
- **Deletion.** Deleting a material or a location deletes its rows (`ON DELETE CASCADE`).
- **Monitoring.** The phase runs inside the UEX sync job and is covered by its job metrics and
  alerts; it adds no metric of its own.

**Acceptance**

- [x] Listed locations with a local row are inserted, unknown ids skipped; a location no longer
  listed is deleted, one still listed is kept; empty lists clear the set.
- [x] A commodity without a local material touches nothing; an empty catalogue does not run the
  phase.
- [x] The schema rejects a row with no location, with two locations, and a repeated location.
- [x] The read lists each kind with its star system and parent body, ordered by kind and name.

**Enforced by:** `UexCommodityOccurrenceSyncTest`, `MaterialOccurrenceRepositoryTest`,
`MaterialOccurrenceServiceTest`, `UexValuesTest`, `UexCommodityServiceTest` · **Code:**
`MaterialOccurrence`, `MaterialOccurrenceRepository`, `UexCommodityOccurrenceSync`,
`MaterialOccurrenceService`, `MaterialController#getMaterialOccurrences`, V337

## Out of scope

**Material-amount SCU-scale storage and rounding** (the `@PrePersist`/`@PreUpdate` HALF_UP-to-three-
decimals rule on the amount entities, plus the `> 0` / `PIECE`-integer validation) lives in its own
spec — [`inv-material-quantities.md`](inv-material-quantities.md) (REQ-INV-003) — which owns the
SCU/PIECE quantity rules end-to-end. It is a persistence-boundary rule, but kept with its sibling
input rules for one place to look.

Optimistic/pessimistic locking and the `…WithinTransaction` patterns — documented in the root `AGENTS.md` and
[`backend-concurrency.md`](../agents/backend-concurrency.md) (see the concurrency note above).


### REQ-DATA-032 — one Wiki snapshot context governs every request of a sync run

[ADR-0349](../adr/0349-external-catalogue-identity-presence-and-application.md) covers
REQ-DATA-032 through REQ-DATA-038, from source identity to the recorded outcome of a sync.

A Wiki sync resolves its configured game version, or the API's default game build, once before
applying any rows. Lists, single-resource details, and follow-up item statistics use that same
version. Nested sync scopes reuse the outer context; concurrent runs do not share a mutable
version. Failure to resolve the version records a failed attempt and applies nothing.

Every request uses one bounded transport policy: shared pacing for first pages, later pages and
details; bounded retries for 429 and transient gateway/server failures; `Retry-After` seconds and
HTTP dates; interruption preservation. A page-level validator never authorizes skipping a whole
collection. A failed local apply can fetch and replay the same unchanged upstream payload.

The requested relevance filter is part of the snapshot scope. A complete player-relevant list is
not proof that an asset excluded by that filter no longer exists. Scope changes and failed
identity checks cannot silently authorize tombstoning previously imported records. An all-asset
identity census is fetched only when known records are omitted; it must contain the relevant
census, never seeds internal assets, and restores known false tombstones in bounded batches.

**Acceptance:** version consistency and nested scopes, independently paced concurrent callers,
bounded retry/cooldown, interrupted waits, and replay after unchanged upstream data are tested
with deterministic local HTTP fixtures, never a live network dependency in an application test.

### REQ-DATA-033 — conflicting source identity claims never overwrite another entity

An upstream UUID is usable as a cross-source key only when it identifies one compatible source
record. Distinct UEX item or vehicle ids sharing a UUID remain distinct; a first-seen sibling
cannot take an existing row's UEX id, name or capabilities. A verified UEX-id reassignment retains
the protections of REQ-DATA-028. UUID-less name and slug candidates must be unambiguous in both
source censuses and compatible in kind and manufacturer; the UEX item sync weighs a listing against
the Wiki row of its name with the exceptions of REQ-DATA-044. Vehicle aliases remain curated.

Every Wiki alias, exact-name and canonical-name fallback rejects a different existing non-null
game/Wiki UUID before applying attributes. Material canonical candidates are revalidated in the
write transaction. A repeated canonical core in the Wiki feed is not a unique match. Conflicts
are reported as `SOURCE_IDENTITY_CONFLICT` or `MULTI_MATCH_AMBIGUOUS`; they do not rebind a row.
Original UEX and Wiki names are retained separately from the canonical item name.

A Wiki manufacturer name or code that several census rows share is ambiguous only while an
unclaimed local row carries it. A local row whose P4K or Wiki UUID names another row of the same
census belongs to that sibling, whichever key matched it: the Wiki row becomes an alias of the
local row (`MANUFACTURER_DUPLICATE` on first sight). A key no local row carries leaves the Wiki row
unmatched; neither case blocks the manufacturer census. Every Wiki row that resolves to a
manufacturer is kept in `manufacturer_scwiki_identity`; the one named by `scwiki_uuid` is the
primary link, the others are aliases, and the Wiki item sync resolves an item's manufacturer
through all of them. An admin chooses the primary link on `/admin/sync-reports/scwiki`; the choice
is versioned by the manufacturer's `@Version`, audited and kept by later runs. A row linked to a
Wiki UUID that a complete census no longer carries moves to a known alias, or to the Wiki row whose
name equals its name and whose code equals its stored `scwiki_code`, both unique in the census
(`MANUFACTURER_RELINKED`); any other differing link stays a `MANUFACTURER_MISMATCH` and blocks the
census. A complete census deletes the identities it no longer carries
([ADR-0361](../adr/0361-a-wiki-manufacturer-follows-its-uuid-change-and-a-wiki-duplicate-becomes-an-alias.md),
`ScWikiManufacturerSyncServiceTest`, `ManufacturerWikiIdentityServiceTest`,
`AdminSyncReportsPageControllerMvcTest`).

A Wiki blueprint aspect's `selection_group` is a group key or a reference object to its
`aspect_groups` entry; both store the key (`ScWikiClientTest`).

UEX gives an item and a commodity terminal of one location the same name. The terminal sync adopts
a row by name only while no UEX terminal claims it, so each UEX terminal keeps a row of its own and
every commodity price resolves its terminal (`UexTerminalNameCollisionTest`).

### REQ-DATA-034 — equivalent existing catalogue rows converge without breaking references

UEX-first and Wiki-first arrivals produce the same verified source link. Repairing already
persisted equivalent rows runs atomically, locks both catalogue identities in deterministic
order, and delegates reference changes to each owning module through its catalogue SPI.
The catalogue row locks fence concurrent FK inserts. Reconciliation acquires stock advisory
locks and the rows of the loadouts that name a retired item without waiting while holding that fence. A merge gives way to a write it has to wait for: it
waits at most 500 ms for one lock, from its first statement to the end of its transaction, so a write
that holds a row the merge needs and names one of its items goes on instead of ending as a deadlock
victim, but for a narrow case. A write that holds nothing the merge needs waits for the merge. Where
it holds the item before it names it, a new entry then takes the surviving item, under the same
checks as the chosen one, and an item order is refused as changed; elsewhere the write is refused
with `409 DATA_INTEGRITY_VIOLATION` and nothing is stored. A new Lager, stock level, supply,
purchasing or Materialbörse entry, an item order and a write of a loadout wait for a held item, also
behind a P4K APPLY, at most as long as a member's write waits for a lock
(`LockWaitBound#MEMBER_WRITE`; a loadout write's wait for its ship counts towards it, except in a
change set of a connected application, REQ-LXCH-006), which is
shorter than the frontend waits for the answer; past it the answer is `409 PESSIMISTIC_LOCK` and
nothing is stored, so the member can safely repeat the write (`SupplyDonationBusyItemTest`). The
concurrency guide names the narrow case and the writers of each kind
(`docs/agents/backend-concurrency.md`). A busy lot or loadout, a lock not granted in time or a
deadlock rolls the whole merge back. The two item syncs
then retry it in fresh transactions, five attempts in all with growing pauses. Exhaustion counts as a
failed item of that sync and leaves the pair to its next run; the SC Wiki sync then also skips its
cleanup, while the UEX sync still runs its own, which goes by the listings UEX sent. A merge an administrator confirms in the P4K review is
tried once; past the bound the answer is `409 PESSIMISTIC_LOCK`, nothing is stored, and the page
shows the message of a held entry (REQ-FE-003; `ItemMergeLockOrderTest`, `UexItemTwinMergerTest`,
`ScWikiItemSyncServiceBackfillTest`).
Stock, order, allocation, ownership and location records retain their ids and quantities.
Both original item rows and their complete price/statistic sets are archived before active
duplicates are removed. A colliding price keeps the newer source timestamp (the merge of a second
UEX listing into a game row holding a live listing keeps the game row's own, REQ-DATA-044); a
colliding statistic
keeps the Wiki survivor value, with both originals retained in the archive.
Every changed user row keeps optimistic-lock and audit semantics. Duplicate minimum-stock
settings of one unit retain the greater minimum and target; the notification is re-armed.

Retired local ids remain resolvable through a persistent redirect for `findById`, `findAllById`
and `getReferenceById`. Blueprint picking, inventory filters, stack reads and donation-source
queries normalize retained ids at their read boundary; unknown filter ids remain restrictive.
Batch normalization uses at most 500 ids per alias lookup. Verified preloaded canonical ids have
a separate reference seam so price matrices and blueprint bulk imports add no query per row. Real-database tests cover every FK owner, collisions,
rollback, audit records, source arrival order, legacy ids and repeated idempotent reconciliation.

### REQ-DATA-035 — destructive cleanup uses source identities, not successful writes

Every absence-based cleanup requires a complete, validated census of its exact source scope.
Collect fetched source identities before writing. A local constraint, optimistic-lock or decode
failure is never evidence of upstream removal. Nonempty partial UEX responses may upsert known
rows but never tombstone vehicles/items or clear prices outside their subset. Unresolved
identities or failed writes suppress any cleanup whose census cannot independently protect
the affected existing rows. Empty responses never wipe a catalogue or price matrix.

Commodity occurrence replacement honors its complete-fetch contract and remains scoped to the
commodities actually supplied. Existing prices survive an update failure. Tests use previously
persisted items and prices, not only newly inserted rows, and distinguish fetched from applied
counts. This extends REQ-DATA-014 to all destructive external writers.

### REQ-DATA-036 — external HTTP never spans a catalogue write transaction

All external fetch orchestrators suspend database transactions. Writes run in short isolated
transactions; a failed chunk is rolled back before its rows are retried individually.
Callbacks do not carry managed entities across transaction boundaries, swallow database
exceptions inside an aborted transaction, or count uncommitted work as applied. A real constraint
failure between two valid rows must leave both valid rows committed.

### REQ-DATA-037 — source enrichment has explicit units, semantics and provenance

Wiki vehicle `vehicle_inventory` is micro-SCU and is normalized to SCU at the inbound boundary.
Refreshes derive their value from the current source payload; no migration blindly divides
historical values whose provenance is unknown. Hull/shield values retain fractional precision;
medical tiers are parsed explicitly. Inventory, ore capacity, medical tier, hull/shield health,
the P4K import's hydrogen and quantum fuel capacity in SCU (REQ-P4K-031), the container sizes its
cargo grids take (REQ-P4K-104) and source build are available through the ship catalogue
projection.

Physical dimensions, cargo dimensions, UI dimensions and volume are distinct values. Explicit
physical dimensions lead the physical axes; a UI/cargo box never silently substitutes for them.
Current nested tractor fields lead deprecated aliases. Mining properties, supported cargo box
sizes, commodity groups, acquisition methods and typed Wiki location references are retained as
immutable source enrichment. Material summaries stay light; material details expose enrichment.

Item snapshots retain source/build and requested-relationship state, variants, compatibility
ports/tags, lootability, images and related items/vehicles. Wiki-derived UEX information is marked
`UEX_VIA_SC_WIKI` and is not an independent price authority. Enrichment never changes canonical
identity or the per-area P4K precedence. Blueprint resource UUID and ore UUID remain distinct
source facts; unlocking missions and loaded recipe sections retain their provenance.

The Wiki serialises an empty object field as `[]` (for example a blueprint modifier's
`quality_range`); the Wiki client reads such a field as absent. A Wiki commodity's `tier` is a
rarity label stored as tier 1 (`common`) to 5 (`legendary`); an unknown label stores no tier and
never fails the commodity page (`ScWikiClientTest`).

### REQ-DATA-038 — every attempted source sync has a durable, accurate outcome

Each source sweep and aggregate attempt is persisted even when it emits no anomaly event or
applies no changed row. Store actual start/end, source build where known, fetched/valid/applied/
skipped/failed counts, census validity and sweep decision. Outcomes are `RUNNING`, `SUCCESS`,
`PARTIAL`, `FAILED`, `UNCHANGED`. An interrupted attempt becomes failed after restart without
inventing its unknown finish time. Recovery and metric hydration run once per process before
the first new attempt is recorded; a refresh-only cache-training context makes no database call.
An aggregate success cannot conceal a failed source sweep.

The run view displays outcomes, counters and the last fully successful source sweep separately
from the most recent attempt; a source's sweep is the aggregate its whole read is recorded under,
`CATALOGUE` for UEX, SC Wiki and P4K and `LOANER_MATRIX` for the RSI loaner article
(REQ-HANGAR-023). Existing anomalies stay queryable. Metrics, alerts and dashboards
follow the same bounded source/aggregate/status vocabulary. A clean run without events and a
failed run before the first event both appear in history.

### REQ-DATA-039 — Announcement reads do not create state

The announcement table enforces at most one current row through a unique partial index on its
current-row discriminator. Migration selects the latest nonblank banner, otherwise the latest
row, and retains every non-current row. Public and administrator GETs perform no writes; an
absent administrator view has version zero. Only the write path initializes the row and its
conflict-safe insertion serializes concurrent first writes before checking the expected version.
Deleting the current banner lets the next banner obtain a fresh UUID, so a previous dismissal
cannot suppress it. Content, blank-banner visibility and optimistic conflicts retain their
existing contracts.

### REQ-DATA-040 — Transaction resources follow suspension and resumption

Inventory, mission, refinery, job orders and the platform's client names (`ClientNames`) use
`TransactionMemo` for transaction binding and typed persistence-context scans. The inventory memo keeps caller-visible mission details separate
from the lookup for existing allocations (REQ-INV-027).

Live-sync flushes and transaction-local mission, inventory and refinery memos unbind when their
own transaction is suspended and rebind when it resumes. A `REQUIRES_NEW` transaction cannot
read or append to the suspended transaction's resources. Inner notifications follow the inner
commit independently of the outer outcome, and every completion releases its own resources.
These are infrastructure guarantees; the regression tests do not establish a production user
flow that previously exercised a conflicting nested resource.

### REQ-DATA-041 — a ship type keeps its UEX and Wiki vehicle after the P4K renamed or re-identified it

The P4K import names a ship type by its in-game name, `Anvil Carrack` (REQ-P4K-031). UEX serves
that name as `name_full` and the SC Wiki as `game_name`; their `name` is the short `Carrack`. A
sync whose name step tried only the short name would no longer find a renamed row and would seed a
twin under the short name. So each name step tries the short name first, then the in-game name:

- **The SC Wiki vehicle sync** looks a vehicle up by `name`, then by `game_name`. A name counts as
  shared when another vehicle of the census carries it as either; a variant sharing the in-game
  name of a base the census covers is reported as covered (REQ-DATA-026) and seeds nothing.
- **The UEX vehicle sync** looks a vehicle up by `name`, then by `name_full`, each only while no
  other vehicle of the feed carries that name under either field.
- **A game UUID several UEX vehicles carry** is no identity evidence: it neither links a row nor
  conflicts with the `external_uuid` of the row a UEX vehicle id found (REQ-DATA-033).
- **A game UUID the P4K GUID confirms outranks UEX's.** When a game build gives a vehicle a new
  UUID, the SC Wiki and the P4K carry it while UEX may still serve the old one. A row whose
  `external_uuid` equals its `p4k_uuid` is written and keeps its UUID, whichever resolution step
  found it; the UEX one is reported as a `P4K_DISAGREEMENT` (REQ-P4K-031). This also holds after
  the Wiki sync moved the row to the new UUID (REQ-DATA-026), and for a listing UEX gave a new id.
  A P4K move of the row to its base or successor takes a game UUID that was the GUID it left along,
  so the row stays confirmed (REQ-P4K-051). A game UUID the P4K does not confirm still blocks the
  write, and so does a confirmed one on a row another listing of the fetch holds, unless a merge
  into that row left this vehicle's id behind (REQ-DATA-043).

**Acceptance**

- [x] A Wiki variant sharing the in-game name of a renamed base is covered and seeds no row; a Wiki
  vehicle whose name no row carries links the row holding its in-game name
  (`ScWikiVehicleSyncServiceTest`).
- [x] A UEX vehicle finds the row holding its full name; a full name two UEX vehicles carry matches
  nothing; the rows of two UEX ids sharing a game UUID are both written without a conflict
  (`UexVehicleServiceUuidMatchTest`, `UexIdentityCensusTest`).
- [x] A stale UEX game UUID neither replaces nor blocks a row whose UUID its P4K GUID confirms and is
  reported, whether the vehicle's own id, its full name or a new UEX id for it finds the row; an
  unconfirmed differing UUID, and a confirmed one on a row another fetched listing holds, still
  block the write, as does a partial fetch for a row holding an unlisted id
  (`UexVehicleServiceUuidMatchTest`).

### REQ-DATA-042 — two ship types of one game ship merge without breaking references

A ship type created a second time for the same game ship is merged into the one that stays, in
the caller's transaction. Both rows are locked in id order first, which fences new references. Each
module moves its own references through `ShipTypeReassignmentParticipant`: hangar ships, mission
units, mission template units and the items the catalogue links to a vehicle. It works on the
managed rows, so every changed row keeps its optimistic lock, and audits it in its own area:
`HANGAR_SHIP_CATALOGUE_REASSIGNED`, `MISSION_CATALOGUE_REASSIGNED`. The catalogue records the merge
as `CATALOGUE_SHIP_TYPE_MERGED` with the merged id, the evidence and the number of moved
references. The open hangar and template views hear of the change through live sync. The participants
run in the order of their `@Order`, so the ships are locked before the mission units that carry them.
A P4K APPLY that merges several ship types locks the ships of all of them first, those of
the surviving types included, in ascending id order (`ShipTypeShipLocks`).

The loaner matrix moves its mappings the same way (`LoanerTextShipTypeReferences`, REQ-HANGAR-027):
a text that maps to the merged type maps to the survivor instead, once even when it named both, and
its own counter moves, so an administrator's stale edit of it is refused with `409`. The moved texts
count among the merge's references, and the open matrix page hears of the change through live sync.
Its pair overrides move too (`LoanerPairOverrideShipTypeReferences`, REQ-HANGAR-038): an override
naming the merged type on either side names the survivor instead; where the survivor carries a
setting other than *Automatic* for the same pair, the survivor's stays and the merged one's goes,
and a pair that would name the survivor on both sides goes. Every changed or removed override counts
among the merge's references.

A merge is a loaner catalogue trigger (REQ-HANGAR-041): it takes the loaner-grants lock
exclusively before it locks the two rows, and a P4K APPLY that will merge twins takes it before its
first ship-type write. A loaner of the merged type moves onto the survivor with
its state and assignment (`HANGAR_SHIP_CATALOGUE_REASSIGNED` with `loaner=true`); where its member
already holds a loaner of the survivor, the partial unique index `uq_ship_loaner_per_owner_and_type`
would refuse the move, so that one stays and the moving one goes first, with the gap notice when it
was assigned. Once every reference moved, the revision in force is read through the moved mappings,
the survivor takes the merged type's `loaner_matrix_grants` (REQ-HANGAR-032) and the members'
loaners are reconciled; `CATALOGUE_SHIP_TYPE_MERGED` carries their totals. The loaner hide
marks of the merged type move onto the survivor by the rule of the loaners, before the ships
move, and count among the merge's `references` (REQ-HANGAR-044).

The survivor takes the Wiki identity of the merged row when the merged row's Wiki UUID is the P4K
GUID the survivor holds once the caller's run is through, or when it has none and the merged row is
no vanished edition (`EDITION_OF_BASE`); it takes the UEX identity when it has none and the merged
row is no vanished edition. An edition's Wiki and UEX listings stay listings of their own
(REQ-DATA-026, REQ-DATA-043). Both rows are kept as JSON in `ship_type_redirect`, with
the merged row's UEX vehicle id when the survivor did not take it. The merged id stays
resolvable through `findById`, `existsById`, `findAllById` and `getReferenceById` of
`ShipTypeRepository`. The exchange resolves it as a `bt` reference and names journal entries by it;
the append-only journal keeps the merged id. A row holding a P4K GUID is merged away only when its
record left the catalogue (REQ-P4K-053); otherwise it never is (REQ-P4K-007).

**Enforced by:** `ShipTypeMergeServiceTest`, `LoanerTextMappingsIntegrationTest`,
`ShipTypeMergeLoanersIntegrationTest`, `P4kShipTwinsLockOrderTest` · **Code:**
`ShipTypeMergeService`, `ShipTypeIdentityReferences`, `ShipTypeReassignmentParticipant` and its
implementations, `ShipTypeShipLocks` · **ADR:**
[ADR-0392](../adr/0392-the-p4k-import-resolves-ship-identity-conflicts-itself.md)

### REQ-DATA-043 — a ship UEX lists twice keeps one listing

UEX lists some ships twice: under two ids sharing a game UUID (149 Prowler and 262 Prowler Utility),
under a base and a variant name for one game ship (166 Retaliator and 167 Retaliator Bomber), or
twice under the same name (290 and 291 Sabre Raven EX). When a resolution step of the UEX vehicle
sync finds a row that holds another listing of the same fetch, one of the two keeps the row:

1. the listing whose game UUID, carried by no other listing, is the row's P4K-confirmed
   `external_uuid` (REQ-DATA-041);
2. else the listing whose `name` or `name_full` is the row's name while the other's is not.

A listing that keeps the row takes it over; the other listing then finds its own row by its own
name. A listing that does not is a **secondary listing**: it writes nothing and creates no row. So
is a listing no step places whose `name` or `name_full`, carried by another listing too, is the
name of a row holding such a listing, and a listing no step places whose id a ship-type merge left
behind (REQ-DATA-042), such as the edition 48 Constellation Phoenix Emerald merged into the
Phoenix. A secondary listing is no rejected write: it neither marks the census incomplete nor
suppresses the orphan sweep (REQ-DATA-035). A row holding a UEX id a partial fetch did not list is
still not written.

A vanished edition merged into its ship's row always leaves its UEX listing behind, whatever order
the merges of one run take (REQ-DATA-042). A survivor can still hold another listing than its own
ship's when an earlier merge handed it over, as the Phoenix held the Emerald's 48 while its own 47
was left behind. A listing whose id a merge into the row it finds left behind counts as that row's
own listing: when it takes the row over by the order above, it is written as if found by its own
id (REQ-DATA-041), and the merge then keeps the listing the row gives up as left behind, or none
when the row held none.

A partially applied vehicle slice does not stop the UEX sweep: the item, price and refinery slices
still run, and the sweep then fails naming the vehicle slice. An item whose vehicle no ship type
holds links none until that vehicle is applied.

**Acceptance**

- [x] A listing whose full name is the row's name takes the row from another ship's listing, and
  that listing then finds its own row, in either order, without a conflict
  (`UexVehicleServiceUuidMatchTest`).
- [x] A second listing of a row whose other listing's game UUID confirms its P4K GUID writes nothing,
  creates no row and leaves the sweep running (`UexVehicleServiceUuidMatchTest`).
- [x] A second listing of a shared name creates no row (`UexVehicleServiceUuidMatchTest`).
- [x] A listing a merge left behind takes its row back from an edition's listing despite a stale
  UEX game UUID, in either order; the edition's listing is then left behind and creates no row;
  without the merge's mark the listing is still refused (`UexVehicleServiceUuidMatchTest`,
  `ShipTypeMergeServiceTest`).
- [x] An edition merged before its ship's row leaves its listing behind, and the ship's own listing
  reaches the survivor (`ShipTypeMergeServiceTest`).
- [x] A partially applied vehicle slice lets the later UEX slices run and fails the sweep; a
  partial slice before it, or a vehicle slice that throws, still stops the sweep
  (`UexSchedulerTest`).

**Code:** `UexVehicleService`, `UexVehicleListings`, `ShipTypeRedirectRepository`,
`ShipTypeMergeService`, `UexScheduler` · **ADR:** ADR-0392

### REQ-DATA-044 — a UEX-only twin of a game item keeps one row

An item's **game row** is a row holding a P4K GUID, or an external UUID on a row the SC Wiki or the
P4K wrote. A **twin** is a `UEX_ONLY` row holding a UEX item id but neither a P4K GUID nor an
external UUID. A twin stands beside the game row when UEX lists the item twice, one listing on the
game row and one on the twin, and when the item's only live UEX listing sits on the twin: a listing
older than the game row's P4K import, or one UEX re-listed under a new id without a game UUID while
the game row kept the old id. Members saw both rows, member stock landed on either, UEX prices went
to the twin, the SC Wiki item sync reported the pair as `MULTI_MATCH_AMBIGUOUS` every day, and the
Exchange resolver answered the item's name `ambiguous`. A twin whose listing UEX deleted stood
beside its game row the same way. After every complete UEX item fetch (REQ-DATA-014) the UEX item
sync merges each twin whose listing the fetch holds into the game row the first matching rule
names, each only on a single candidate:

1. **Game UUID** (`GAME_UUID`): the twin's listing carries a game UUID that exactly one row holds as
   `p4k_uuid` or `external_uuid`, and that row is a game row carrying the listing's name as its
   `name` or `uex_name` (compared by `UexIdentityCensus.nameKey`). A game UUID held by a row of
   another name, by several rows or by no game row merges nothing, by no rule: UEX copies a UUID
   onto the wrong listing.
2. **Unique name** (`UNIQUE_NAME`): no row holds the listing's game UUID, or it carries none, and
   exactly one visible game row (`GameItem#isSelectable`, REQ-P4K-057) carries its name.
3. **`_GS` record** (`GS_RECORD`): two visible game rows carry its name, and one's class name is the
   other's plus `_GS`; the twin goes into the `_GS` row, as ADR-0392 does for ships.

A name rule also needs the twin's UEX facts to agree with the game row's
(`ItemIdentityCompatibility#matchesUexListing`): kind, manufacturer and engine class, each only
where both rows know it. UEX often files an item under its shop, a sister brand or a broader kind,
so three disagreements are no counter-evidence:

- **The game files' manufacturer wins.** A game row whose manufacturer comes from the game files
  (`p4k_manufacturer_id` set) disagrees with no UEX manufacturer. UEX names Makau Clothing Stores
  for Hardin Tactical clothing, Broad & Rabiee for RSI flight blades and Shubin Interstellar for
  Musashi mining modules.
- **"Unknown" is no manufacturer.** The game's placeholder manufacturer "Unknown" on either row
  counts as none: the manufacturer row holding the P4K GUID of the game record
  `scitemmanufacturer/unkn` (`587a3cae-5e66-4f22-b0fc-1a47d41cafef`, code `UNKN`).
- **Two kind pairs agree.** UEX's `CLOTHING` agrees with the game row's `ARMOR` (undersuits,
  exploration suits) and UEX's `VEHICLE_WEAPON` with `VEHICLE_ITEM` (bomb racks), only in that
  direction.

The merged row keeps the manufacturer the game files set and otherwise takes the twin's, so the
placeholder gives way to UEX's brand. UEX's placeholder in turn never replaces a known
manufacturer, in the merge or in any UEX item sync; it fills only a row without one
(`GameItemManufacturerPrecedence`). The merged row's kind follows `GameItemKind#mergeMoreSpecific`, so a bomb
rack becomes `VEHICLE_WEAPON` and an armour piece stays `ARMOR`. The UEX item sync's name match
(REQ-DATA-033) weighs a uuid-less listing against the Wiki row of its name the same way, so such a
listing attaches to that row at once and creates no twin. The SC Wiki merge of REQ-DATA-034 and the
P4K review keep the strict comparison (`ItemIdentityCompatibility#matches`). A referenced twin is
merged too.

An **unlisted twin**, a twin whose own UEX item id the complete fetch no longer lists because UEX
deleted the listing, merges after the same fetch by the name rules alone, compared by its
`uex_name`, else its `name`: without a listing it carries no game UUID. Once its UEX deletion is
stamped it counts as sourceless (REQ-P4K-057); the merge also moves its references to the game row.
One no name rule places stays as it is.

A game row holding a UEX item id of its own that the same fetch lists **keeps its listing**. A game
row holding none, or one the fetch no longer lists, **takes the twin's listing over**: it takes the
twin's UEX item id and UEX columns, as the uuid-less merge of REQ-DATA-034 does. It takes a listing
over only from the one twin of the fetch that names it; when several twins name it, none of them
merges. An unlisted twin has no listing to hand over: the game row keeps its own, live or not.

The merge runs per pair in a transaction of its own, under the row locks of REQ-DATA-034, and
reuses its steps: both rows are archived in `game_item_redirect`, every module moves its
references through `GameItemReassignmentParticipant` and audits them in its own area, recipes,
loadout ports, paints, shop rows and stats move, and the twin is deleted. At a terminal both rows
list, a game row that keeps its listing keeps its own price, and one that takes the listing over
keeps the newer one; the twin's other prices move to it. The redirect keeps the UEX item id the
merge leaves without a row (`game_item_redirect.uex_item_id`): the twin's when the game row keeps
its listing, the game row's former one when it takes the listing over. So the merged id still
resolves through `GameItemRepository#findById`, and no UEX listing of the item creates a row again.
Each merge is reported as `SOURCE_RECORDS_MERGED` and audited as `CATALOGUE_ITEM_MERGED` with the
merged id, the rule, the twin's UEX item id, whether the fetch listed it (`listed`), whether the
game row took the listing over (`takeover`) and the number of moved references.

A fetched listing no resolution step places whose id is such a merged id (`isMergedUexItemId`)
writes nothing and creates no row; it is no rejected write, so it neither marks the census
incomplete nor suppresses the orphan sweep (REQ-DATA-035). A merged listing whose game UUID finds
the game row while the row's own listing left a complete fetch takes the row over.
The UEX item-price sync resolves a merged listing to its game row: its price at a terminal the
game row's own listing also lists in the fetch is dropped, its other prices are written there, and
it counts as a known item for the stale-price sweep (REQ-DATA-005).

**Acceptance**

- [x] Each rule merges its twin into the game row and moves a reference; a game UUID on a row of
  another name merges nothing (`UexItemTwinsTest`, `UexItemTwinMergeIntegrationTest`).
- [x] A game row holding a live listing keeps it and its price at a shared terminal and takes the
  twin's other prices; the merge keeps the twin's UEX item id and is audited
  (`ItemReconciliationServiceTest`, `UexItemTwinMergeIntegrationTest`).
- [x] A game row holding no UEX item id, or one the fetch no longer lists, takes the twin's listing
  and the newer price over and leaves its former id on the redirect; beside a second visible game
  row of the name it does so only through the game UUID (`UexItemTwinsTest`,
  `ItemReconciliationServiceTest`, `UexItemTwinMergeIntegrationTest`).
- [x] A game row without a live listing that two twins name takes neither (`UexItemTwinsTest`,
  `UexItemTwinMergeIntegrationTest`).
- [x] An unlisted twin merges by its UEX name into the single visible game row, or the `_GS` row of
  two, whatever that row lists; it hands over no listing, its UEX item id stays on the redirect, and
  one without a single visible namesake stays (`UexItemTwinsTest`,
  `ItemReconciliationServiceTest`, `UexItemTwinMergeIntegrationTest`).
- [x] An unlisted twin whose UEX manufacturer differs from the one the game files set merges, and
  the game row keeps its own (`UexItemTwinMergeIntegrationTest`).
- [x] A name rule refuses a twin whose kind, manufacturer or engine class contradicts the game row,
  and no twin merges into a row that is no game row (`ItemReconciliationServiceTest`,
  `ItemIdentityCompatibilityTest`).
- [x] A name rule merges a twin whose UEX manufacturer differs from the one the game files set, and
  the game row keeps its own (`ItemIdentityCompatibilityTest`, `ItemReconciliationServiceTest`,
  `UexItemTwinMergeIntegrationTest`).
- [x] The placeholder manufacturer "Unknown" on either row counts as none, and the merged row takes
  the twin's manufacturer (`ItemIdentityCompatibilityTest`, `UexItemTwinMergeIntegrationTest`).
- [x] UEX's placeholder never replaces a known manufacturer and fills an empty one; UEX never
  writes over a manufacturer the game files set (`GameItemManufacturerPrecedenceTest`,
  `UexItemSyncServiceTest`).
- [x] UEX's `CLOTHING` merges into an `ARMOR` game row and `VEHICLE_WEAPON` into `VEHICLE_ITEM`,
  never the other way round; the strict comparison refuses all three exceptions
  (`ItemIdentityCompatibilityTest`, `UexItemTwinMergeIntegrationTest`).
- [x] The UEX item sync attaches a uuid-less listing to the Wiki row of its name whose kind and
  game-file manufacturer UEX files differently, and the row keeps both (`UexItemSyncServiceTest`).
- [x] A merged listing writes nothing, creates no row and leaves the sweep running; a complete fetch
  hands its listings to the twin merge (`UexItemSyncServiceTest`).
- [x] A merged listing's price yields to the game row's own at a terminal both list and keeps the
  stale-price sweep running (`UexItemPriceSyncServiceTest`).

**Enforced by:** `UexItemTwinsTest`, `UexItemTwinMergeIntegrationTest`,
`ItemReconciliationServiceTest`, `ItemIdentityCompatibilityTest`,
`GameItemManufacturerPrecedenceTest`, `UexItemSyncServiceTest`, `UexItemPriceSyncServiceTest` ·
**Code:** `UexItemTwins`, `UexItemTwinMerger`, `ItemReconciliationService#mergeUexTwin`,
`ItemIdentityCompatibility`, `GameItemManufacturerPrecedence`, `UexItemSyncService`, `UexItemPriceSyncService`,
`V435__game_item_redirect_uex_item_id.sql` ·
**ADR:** [ADR-0393](../adr/0393-p4k-item-cases-open-only-where-an-admin-can-decide.md)

### REQ-DATA-045 — a manufacturer UEX names differently merges into its P4K row

UEX names some brands differently from the game files, so the UEX manufacturer sync created a
second row beside the row holding the P4K GUID: "Musashi Industrial and Starflight Concern" beside
"Musashi Industrial & Starflight Concern", "Vanduul Clans" beside "Vanduul", `Grey&apos;s Market`
beside "Grey's Market". Items and ship types then split between the two rows (REQ-DATA-004 merges
only companies of one UEX name or code).

A row is a **UEX twin** of a row holding a P4K GUID when it holds a UEX company and no P4K GUID, no
SC Wiki UUID, no Wiki identity and no reviewed P4K alias, and its folded name names exactly one row
holding a P4K GUID: that row's folded name, or the folded Wiki name of one of that row's Wiki
identities. Folding decodes HTML entities (`&apos;`, `&amp;`), reads `&` as "and", turns every run
of characters that are neither letters nor digits into one blank and ignores case. A name that
names two such rows names none.

- After the upsert loop of a sync whose company fetch was complete and in which every company
  carried its id and name, every twin is merged into the row it names, each in its own transaction
  that reads the rule again first. The merge is the one an admin confirms for a review case
  (REQ-P4K-016), without a case: items (both manufacturer roles), ship types, P4K aliases, UEX
  companies and Wiki identities move to the row holding the P4K GUID, which takes the twin's UEX
  company as its own when it holds none or a higher one; open review cases naming the twin follow
  it; the twin is deleted. The twin's UEX company id stays mapped to the surviving row in
  `manufacturer_uex_company`, so the next sync resolves the company to it. A merge that fails is
  logged and tried again by the next sync.
- A company that no alias, name or code places and whose name names a row holding a P4K GUID by
  the same rule joins that row instead of creating a twin.
- Each merge records `CATALOGUE_MANUFACTURER_MERGED` (REQ-AUDIT-001), actor `system`, subject the
  surviving row, with the merged row's id, the evidence (`NAME` or `WIKI_NAME`), the UEX company id
  and the number of moved items and ship types.

**Acceptance**

- [x] Over the production rows the rule finds exactly the twelve twins and no near miss ("Crusader
  Security", "Garrity Arms", "Stegman's", "United Planets Of Earth" …); a row holding another
  identity is no twin; a name two rows carry names none (`ManufacturerUexTwinsTest`).
- [x] A twin merges with its item, ship-type and UEX references and is audited, and a second sync
  creates no row; a new company naming a P4K row joins it (`ManufacturerUexTwinSyncIntegrationTest`).
- [x] A partial fetch or a company without id merges nothing; a company placed by name never asks
  the rule (`UexManufacturerServiceTest`).
- [x] An admin's review-case merge still moves the references and leaves the applied case alone
  (`P4kManufacturerPrecedenceTest`).

**Enforced by:** `ManufacturerUexTwinsTest`, `ManufacturerUexTwinSyncIntegrationTest`,
`UexManufacturerServiceTest` · **Code:** `ManufacturerUexTwins`, `ManufacturerUexTwinService`,
`ManufacturerReviewMerge`, `UexManufacturerService` · **ADR:**
[ADR-0394](../adr/0394-the-p4k-import-resolves-manufacturer-families-and-borrowed-names-itself.md)

### REQ-DATA-046 — a commodity UEX lists twice keeps one material

UEX lists some commodities twice, and each listing kept a material of its own: "Fireworks" (UEX
commodity 30) holds the P4K GUID of the record `PartyFavors`, whose in-game name is "Fireworks",
while "Party Favors" (UEX 54) holds the SC Wiki UUID of that record's `ResourceType` and every
terminal price. Members saw both, and stock could be split between them.

A material is a **twin** of the material holding a P4K GUID when it holds a UEX commodity id but no
P4K GUID, and its SC Wiki UUID is the stored `p4k_subtype_uuid` of exactly one other material, the
`ResourceType` the SC Wiki keys the commodity by (REQ-P4K-070); that material holds the P4K GUID of
a record still in the catalogue, a UEX commodity id of its own and no SC Wiki UUID
(`MaterialMergeRule.UEX_WIKI_KEY`). After the upsert loop of a sync whose commodity fetch was
complete and wrote every listing, and before the locations are replaced (REQ-DATA-031), the UEX
commodity sync merges every twin into that material when the fetch lists both UEX commodity ids,
each in a transaction of its own (`UexCommodityTwinMerger`). On the rows of 2026-11-17 the rule finds Party
Favors / Fireworks and no other pair: the seeded twins of REQ-P4K-076 hold no UEX listing, the
admin and Wiki-only twins of REQ-P4K-077/078 hold no UEX listing either, and the material matched
for "Carinite" and "Construction Pieces" holds both the P4K GUID and the SC Wiki UUID itself.

The merge (`MaterialMergeService`) locks both rows in id order, reads the rule again, and keeps
both rows and their prices as JSON. Each member module moves its references through
`MaterialReferenceParticipant#reassignMaterial` on the rows themselves, bumping their versions, and
audits each moved row in its own area: stock entries and stock floors (a floor both materials hold
for an org unit and quality tier keeps the higher minimum and target), job-order material lines,
item-order material lines, handovers, claims and provision credits, supply needs and donations,
purchasing deals, Materialbörse requests and refinery goods (`REFINERY_CATALOGUE_REASSIGNED`). The
catalogue moves recipe ingredients, dismantle returns, refinery yields, terminal prices, external
aliases, refined-from links and locations; where both materials hold a price or yield at one
terminal or the same location, the surviving material's row stays. Open commodity review cases
naming the twin follow it, and the twin is deleted. The survivor keeps its name, its UEX listing
and every value it holds; it takes the twin's SC Wiki identity (and turns `BOTH`), the Wiki,
group, German name, description and refined-from values it lacks, and the job-order and raw-material
flags either row set. A merge a unique key refuses, such as two claims of one unit on one order
line, rolls back alone, is counted as failed and is tried again by the next sync.

`material_redirect` (V438) keeps the twin's id and its UEX commodity id, so the merged id still
resolves through `findById`, `existsById`, `findAllById` and `getReferenceById` of
`MaterialRepository`. The exchange resolves it as a `bt` reference, in `catalog/resolve` and in
every op that names a material (REQ-XCH-012), and the P4K import counts the redirect as a
catalogue reference of the survivor (REQ-P4K-076). A fetched listing whose id only such a redirect holds writes nothing,
adopts no row by name and creates none, and counts as written, so it neither marks the catalogue
incomplete nor stops the location replacement. The commodity-price sync resolves it to the
survivor: its price at a terminal the survivor's own listing prices in the same fetch is dropped,
its other prices are written there, and no placeholder material is created for it. Each merge is
reported as `SOURCE_RECORDS_MERGED` (aggregate `commodity`) and audited as
`CATALOGUE_MATERIAL_MERGED`, actor `system`, subject the survivor, with the merged id, the rule, the
merged UEX commodity id and the number of moved references.

**Acceptance**

- [x] The rule finds Party Favors / Fireworks and refuses a seeded row without a listing, a material
  holding the GUID and the Wiki key itself, a game row with a Wiki UUID of its own, a listing the
  fetch lacks, a `ResourceType` two materials hold, a record that left the catalogue and a twin
  holding a P4K GUID (`UexCommodityTwinsTest`).
- [x] A merge moves the stock, supply, purchasing, Materialbörse, recipe, alias and refined-from
  references, keeps the survivor's price at a shared terminal and takes the twin's other prices,
  hands over the Wiki identity, keeps the merged id resolvable and its UEX id known, repoints an
  older redirect and is audited; a shared stock floor keeps the higher settings; a pair the rule no
  longer holds for merges nothing (`MaterialMergeIntegrationTest`).
- [x] Each twin merges in its own transaction, a failing one is counted and the next still merges
  (`UexCommodityTwinMergerTest`).
- [x] A complete catalogue hands its listings to the twin merge before the locations; a merged
  listing writes nothing and keeps the catalogue complete; its price yields to the survivor's own
  listing at a shared terminal and goes to the survivor elsewhere (`UexCommodityServiceTest`).

**Enforced by:** `UexCommodityTwinsTest`, `MaterialMergeIntegrationTest`,
`UexCommodityTwinMergerTest`, `UexCommodityServiceTest`, `UexCommodityPriceSyncServiceTest` ·
**Code:** `MaterialMergeRule`,
`UexCommodityTwins`, `UexCommodityTwinMerger`, `MaterialMergeService`, `MaterialMergeIdentity`,
`MaterialReferenceParticipant` and its implementations, `CatalogueMaterialReassignmentRepository`,
`MaterialIdentityReferences`, `UexMergedListings`, `UexCommodityService`,
`UexCommodityPriceSyncService`,
`V438__create_material_redirect.sql` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-DATA-047 — names and free texts expire three years after the event

The privacy policy states that names and free texts in long-lived records go three years after the
event, while the records themselves stay. `NameRetentionTask` (privacy module, daily,
`app.privacy.name-retention`, `max-age` default `P1095D`, at least one year) asks every
`platform.api.NameRetentionParticipant` to remove them before the cutoff. Each participant runs in a
transaction of its own; an area that fails is logged with its label and fails the run after the
other areas have finished, so `ScheduledJobFailureStreak` sees it and the rest is not held back.
One `NAME_RETENTION_APPLIED` audit row (domain `ROLE`) records the cutoff and the rows changed per
area, written only when a row changed.

| Area | Participant | What goes | The event |
| --- | --- | --- | --- |
| `approval_reasons` | `ApprovalReasonRetention` | `user_approval_event.reason` | `created_at` |
| `external_names` | `ExternalNameRetention` | `mission_participant.guest_name` of external participants, `mission.party_lead_guest_name` | the mission's actual end, else its planned end, else its creation |
| `booking_requests` | `BookingRequestNameRetention` | `bank_booking_request.note`, `reject_reason`, `justification`, `staff_note` cleared; the four handle snapshots set to `HandleAnonymisation.SENTINEL`; recorded as `NAME_RETENTION_APPLIED` in the bank's own trail as well | `decided_at`; a pending request stays |
| `job_orders` | `JobOrderNameRetention` | in closed orders (`COMPLETED`, `CANCELLED`, `REJECTED`): `job_order.handle`, accountless holder and recipient names, holder-change names and handover recipients set to the sentinel; submitted and linked-attempt names cleared; the orders locked `FOR NO KEY UPDATE` and their live-sync topics published | the order's last change (`updated_at`) |
| `bank_ledger` | `BankLedgerNameRetention` | the name snapshot of a deleted account: `bank_transaction.counterparty_handle` where `counterparty_user_id` is null, and `bank_holder.handle` where `user_id` is null, set to `HandleAnonymisation.SENTINEL`; recorded as `NAME_RETENTION_APPLIED` in the bank's own trail as well | the booking's `created_at`; for a holder its last change and its last posting |
| `catalogue_acts` | `CatalogueActorNameRetention` | the id of a deleted admin or curator: `p4k_import_run.created_by`, `p4k_review_case.resolved_by` and `ship_repair_by`, `p4k_correction.created_by` and `lifted_by`, `p4k_correction_reason_history.replaced_by` set to `HandleAnonymisation.SENTINEL_ID` (the nil UUID) | `applied_at`, `resolved_at`, the case's `updated_at`, the correction's `created_at` and `lifted_at`, `replaced_at` |
| `patch_changes` | `PatchChangeActorNameRetention` | the id of a deleted admin: `patch_change.triggered_by` and `phase_ended_by` set to `SENTINEL_ID` | `triggered_at`, `phase_ended_at` |
| `default_blueprints` | `DefaultBlueprintActorNameRetention` | the id of a deleted admin, as text: `default_blueprint.created_by` set to `SENTINEL` | `created_at` |

The four areas that remove an actor's id ask `platform.api.AccountPresence`, which the identity
module answers, which of the candidate ids no longer belong to an account; an id that still has one
stays. The bookings, the holders, the imports, the cases, the patch changes and the defaults stay.

An external participant whose name goes renders as the deleted-account placeholder of REQ-DATA-008;
on a settled operation the participant trigger moves the paid mark to `deleted_<participantId>`
(V441, REQ-MISSION-034), so the split stays. A row already cleared is left alone, so a later run
changes nothing and the change feed of a booking request is not re-announced every day.

**Acceptance**

- [x] The task asks every participant with the same cutoff, records the audit row only when a row
  changed, and a failing area fails the run after the others ran (`NameRetentionTaskTest`).
- [x] Reasons and external names older than the cutoff go, newer ones stay, and a paid mark on a
  settled operation follows the removed name (`NameRetentionIntegrationTest`).
- [x] A booking request decided before the cutoff loses its texts and handles, a newer or pending
  one keeps them, and a second run changes nothing (`BookingRequestNameRetentionTest`).
- [x] A closed order last changed before the cutoff loses its requester, holder and handover names,
  a newer or open one keeps them, and a second run changes nothing (`JobOrderNameRetentionTest`).
- [x] `ScheduledJobStale` covers `name_retention` (`scheduled_job_never_succeeded_12`, `_13`).
- [x] The name of a deleted account on a booking or holder older than the cutoff goes, a linked or
  newer one stays; the id of a deleted admin on an import, a case, a patch change or a default older
  than the cutoff becomes the sentinel, a living admin's id or a newer act stays
  (`DeletedActorRetentionIntegrationTest`).

**Enforced by:** `NameRetentionTaskTest`, `NameRetentionIntegrationTest`,
`BookingRequestNameRetentionTest`, `JobOrderNameRetentionTest`,
`DeletedActorRetentionIntegrationTest` · **Code:**
`NameRetentionTask`, `NameRetentionProperties`, `NameRetentionParticipant`,
`ApprovalReasonRetention`, `ExternalNameRetention`, `BookingRequestNameRetention`, `JobOrderNameRetention`,
`BankLedgerNameRetention`, `CatalogueActorNameRetention`, `PatchChangeActorNameRetention`,
`DefaultBlueprintActorNameRetention`, `AccountPresence`, `UserAccountPresence`

### REQ-DATA-048 — the erasure register keeps every account deletion in force

Every account deletion (REQ-DATA-008) enters the deleted account's former id into
`erased_account` (identity module, `ErasedAccountRegister`, migration V454) inside the deletion's
transaction; only the stray row of a configured gateway's service account, whose Keycloak user
stays, is left out. The register holds the id and the time, nothing else, and keeps an entry 12
months (`app.privacy.erasure-register.max-age`, default `P365D`, at least 200 days), longer than the
backups (about six months, REQ-OPS-008). It is pseudonymous personal data kept on Art. 6(1)(c) with
Art. 17 GDPR, to make the erasure stick (ADR-0416).

- **No re-creation from a token or the roster.** `UserReconciliationService.syncUser(Jwt)` refuses a
  token whose subject has no row and is registered (`ErasedAccountException`, a `DisabledException`,
  so the request is unauthenticated), and `syncUser(KeycloakUserDto)` skips such a Keycloak user.
  `AccountErasedEvent` drops the account's cached authorities after the commit, and an assembly that
  overlapped the deletion does not cache its result, so a still-valid access token (300 s) cannot
  ride on them.
- **The deletion stays in force.** `ErasureRegisterTask` (privacy module, `erasure_register`, at
  startup and then every `interval`, default `PT24H`) deletes the account row of every registered id
  again (`ErasureReapplication`, through `UserDeletionService` as the original deletion did) and then
  its Keycloak user, never a configured gateway's service account. That covers a Keycloak delete
  that failed (REQ-SEC-059) and a database restore that brought accounts back (`docs/backup.md`).
  It drops the entries older than the window, writes one `ERASURE_REGISTER_APPLIED` audit row with
  the counts when anything changed, and fails the run when a deletion could not be re-applied.
- **Observable.** `basetool_erasure_register_pending_count` counts the registered ids that have a
  row again; `DeletedAccountsBack` fires when it stays above zero for 30 minutes, and
  `ScheduledJobStale` covers `erasure_register`.
- **The member's sessions end.** The frontend reads the account's sign-in name before an admin
  deletes it, carries out its erasure request or dissolves it into another account, and deletes its
  stored sessions once the backend confirmed (`DeletedMemberSessions`, `PrincipalSessionTerminator`).

**Acceptance**

- [x] A deletion registers the id, a gateway service account's stray row does not
  (`UserDeletionServiceTest`).
- [x] A token or a Keycloak user of a registered id re-creates nothing
  (`UserReconciliationServiceTest`).
- [x] The task deletes a returned row and a surviving Keycloak user, spares a gateway service
  account, lets old entries expire, audits only when something changed and fails after trying every
  id (`ErasureRegisterTaskTest`); a restored account is deleted with every module's part
  (`ErasureRegisterIntegrationTest`).
- [x] Deleting, carrying out a request or dissolving an account ends its sessions
  (`DeletedMemberSessionsTest`, `PrincipalSessionTerminatorTest`).
- [x] `DeletedAccountsBack` and `ScheduledJobStale` fire as stated (`deleted_accounts_back_test`,
  `scheduled_job_never_succeeded_14`, `_15`).

**Enforced by:** the tests above · **Code:** `ErasedAccountRegister`, `ErasedAccountRegisterService`,
`ErasedAccountRepository`,
`ErasedAccountException`, `AccountErasedEvent`, `UserReconciliationService`, `UserDeletionService`,
`ErasureRegisterTask`, `ErasureReapplication`, `ErasureRegisterProperties`,
`IdentityBusinessGauges`, frontend `DeletedMemberSessions`, `PrincipalSessionTerminator` ·
**Decision:** [ADR-0416](../adr/0416-an-erasure-register-keeps-account-deletions-in-force.md)

### REQ-DATA-049 — every JSON column is mapped by one explicit Jackson 3 mapper

Every entity attribute mapped with `@JdbcTypeCode(SqlTypes.JSON)` is written and read by the one
Jackson 3 `JsonMapper` that `JsonColumnFormatConfig` (platform module) builds and hands to Hibernate
as `hibernate.type.json_format_mapper`. Hibernate detects nothing on the class path and the mapper
registers no module, so a dependency that joins or leaves the backend cannot change what is stored
(ADR-0417). An attribute typed `String` passes through as it is.

- **The stored form.** An `Instant` is an ISO-8601 UTC string exactly as `Instant.toString()` prints
  it — `"2026-11-30T10:15:30.123456789Z"`, the fraction in groups of three digits, none for a whole
  second. An enum is its name, never its `toString()`.
- **Reading.** An `Instant` stored as decimal epoch seconds — the form of the Jackson 2 mapper, nine
  fraction digits — reads as the same instant to the nanosecond. An explicit `null` for a primitive
  reads as its default; a property the target type does not declare is refused unless the type
  declares `@JsonIgnoreProperties(ignoreUnknown = true)`.
- **One form per column.** V455 rewrote every numeric instant the Jackson 2 mapper had stored —
  `game_item.wiki_metadata` (`sourceUpdatedAt`, `uexPriceEvidence[].updatedAt`),
  `material_claim.changes[].recordedAt` and `material_provision_credit.fact_history[].recordedAt` —
  into that string, and left every other value as it was.
- **No Jackson 2 for persistence.** The backend's build declares no Jackson 2 module; Jackson 2
  may still arrive transitively and has no effect on the JSON columns.

**Acceptance**

- [x] The mapper writes a contribution change with its instant as an ISO string, prints the
  fraction in groups of three, reads decimal epoch seconds and a fact change Jackson 2 stored, keeps
  an enum by name whatever its `toString()`, reads an explicit `null` primitive as its default,
  refuses an undeclared property and registers no module (`JsonColumnFormatConfigTest`).
- [x] Hibernate uses a Jackson 3 mapper, stores a game item's instants as ISO strings and reads a
  row stored in the Jackson 2 form (`JsonColumnFormatIntegrationTest`).
- [x] V455 rewrites the top-level and listed instants of the Wiki evidence and the recorded instants
  of claim changes and provision facts in order, leaves strings, `null`s and absent keys alone,
  drops its helper functions and changes nothing on a second run
  (`V455JsonColumnInstantsMigrationTest`).

**Enforced by:** the tests above · **Code:** `JsonColumnFormatConfig`,
`V455__json_column_instants_as_iso_strings.sql` ·
**Decision:** [ADR-0417](../adr/0417-the-json-columns-are-mapped-by-one-explicit-jackson-3-mapper.md)

### REQ-DATA-050 — each service logs in to its database as a non-superuser owner role

The backend and Keycloak each log in to their own PostgreSQL instance as a role of their own —
`BACKEND_DB_USER` on `db-backend`, `KEYCLOAK_DB_USER` on `db-keycloak` — with `NOSUPERUSER
NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS LOGIN`. That role **owns** the service's database,
its `public` schema and every object in it, so Flyway (in the backend's one-shot migration step,
REQ-DATA-051) and Liquibase (in Keycloak) migrate as it and reach nothing outside that database.
The serving backend logs in as a runtime role of its own instead (REQ-DATA-051). The bootstrap superuser of `POSTGRES_USER` /
`KC_POSTGRES_USER` serves administration only: the container's initialisation, `pg_dump`, a restore,
a major upgrade and the exporters' `monitoring` role.

- **Required.** `BACKEND_DB_USER`, `BACKEND_DB_PASSWORD`, `KEYCLOAK_DB_USER` and
  `KEYCLOAK_DB_PASSWORD` are required in every stack. On a host, an unset one makes the `env.d`
  render refuse, and `deploy.sh` stops nothing and keeps the running release.
- **A fresh or recreated database** is handed to the role by `docker/postgres/initdb/`, which both
  database units and every compose stack mount read-only into `/docker-entrypoint-initdb.d`:
  `10-service-owner.sql` creates the role from `DB_OWNER_USER` / `DB_OWNER_PASSWORD`, sets its
  password without printing it and with `pg_stat_statements.track_utility` off, and makes it the
  owner of the database and `public`; `20-backend-extensions.sql` creates `pg_trgm`, `btree_gist`
  and `pg_stat_statements` as the superuser in `db-backend`. Both are idempotent; the restore, the
  testing reset and the major upgrade run them again after a `createdb`.
- **An existing database** is handed over once by `scripts/db-owner-migration.sql`, run as the
  superuser: `mode=report` (read-only) lists every object of a non-system schema that the role does
  not own, `mode=apply` creates a missing role, removes any of the five attributes, and transfers
  in one transaction everything a superuser owns. Extension members stay with the extension's owner;
  objects of another role are listed as `foreign` and never moved; a second apply changes nothing.
  A restore with `pg_restore --no-owner` as the superuser runs it afterwards.
- **Visible.** The backend publishes `basetool_database_login_superuser` (1 while its login is a
  superuser, read once at startup, REQ-OBS-011), and `DatabaseLoginSuperuser` (warning, 5 min)
  fires while it is 1. The conformance check `database-logins-unprivileged` reads the role of every
  JDBC session in both database containers and fails on a superuser.

**Acceptance**

- [x] On a cluster initialised by the shipped init scripts, the owner role runs every Flyway
  migration, owns the database, `public` and every object, is no superuser, and is refused
  `CREATE ROLE`, `CREATE DATABASE`, `COPY … TO PROGRAM` and `ALTER SYSTEM`; its password reaches
  no statement statistics (`DatabaseOwnerRoleIntegrationTest`).
- [x] On a cluster migrated by the superuser, the migration script reports every pending object,
  transfers them, reports none afterwards and changes nothing on a second run; Flyway then
  validates and migrates as the owner role (`DatabaseOwnerRoleIntegrationTest`).
- [x] The gauge reports 0 for the owner role and 1 for a superuser (`DatabaseOwnerRoleIntegrationTest`,
  `DatabaseLoginSuperuserMetricTest`); `DatabaseLoginSuperuser` fires after 5 minutes at 1 and
  clears after a restart onto the owner role (`database_login_superuser_test`).
- [x] An unset required variable refuses the deploy before any unit stops
  (`deploy.test.sh`); the testing reset hands the new database to the owner role before the
  writers start (`testing-reset.test.sh`); the conformance check fails on a superuser login, on a
  missing session and on a missing container (`check-conformance.test.sh`).

**Enforced by:** the tests above · **Code:** `docker/postgres/initdb/`, `scripts/db-owner-migration.sql`,
`DatabaseLoginSuperuserMetric`, `docker-compose.yml` (`x-db-owner-init`), `quadlet/systemd/db-*.container`,
`scripts/testing-reset.sh`, `scripts/check-conformance.py` ·
**Runbooks:** [`deployment.md` → *Service database logins*](../deployment.md#service-database-logins),
[`backup.md`](../backup.md), [`postgres-major-upgrade.md`](../postgres-major-upgrade.md) ·
**Decision:** [ADR-0428](../adr/0428-each-service-logs-in-to-its-database-as-a-non-superuser-owner-role.md)

### REQ-DATA-051 — the backend serves as a DML-only runtime role and migrates in a one-shot step

The backend serves requests as `BACKEND_DB_APP_USER`, a runtime role with `NOSUPERUSER NOCREATEDB
NOCREATEROLE NOREPLICATION NOBYPASSRLS LOGIN` that owns nothing in `db-backend` and is no member of
the owner role of REQ-DATA-050. Flyway runs only in a one-shot migration step that logs in as that
owner role, before every start of the backend, so the long-running backend holds no owner
credential and cannot alter, truncate or drop its schema.

- **Privileges.** The runtime role holds `CONNECT` on the database, `USAGE` on `public`, `SELECT,
  INSERT, UPDATE, DELETE` on the owner's tables and views (`SELECT` on a materialized view),
  `USAGE, SELECT, UPDATE` on its sequences and `EXECUTE` on its routines — and, through `ALTER
  DEFAULT PRIVILEGES FOR ROLE <owner> IN SCHEMA public`, the same on every object a later migration
  creates. It holds no `TRUNCATE`, `REFERENCES`, `TRIGGER` or `MAINTAIN`. The backend's runtime SQL
  needs nothing beyond these: data statements, `nextval`, the `pg_advisory_xact_lock` family,
  `set_config` and `pg_current_snapshot`.
- **Required.** `BACKEND_DB_APP_USER` and `BACKEND_DB_APP_PASSWORD` are required in every stack; on
  a host an unset one makes the `env.d` render refuse, and `deploy.sh` stops nothing. The serving
  backend's environment holds them and no owner credential; the step's holds the owner's login and
  nothing else of the backend's.
- **A fresh or recreated database** gets the role from `docker/postgres/initdb/30-backend-runtime-role.sql`,
  which only `db-backend` mounts: it runs after `10-service-owner.sql`, creates the role from
  `DB_APP_USER` / `DB_APP_PASSWORD`, sets its password without printing it and with
  `pg_stat_statements.track_utility` off, and grants `CONNECT`, `USAGE` and the default privileges.
  It is idempotent.
- **An existing database** gets it once from `scripts/db-runtime-role.sql`, run as the superuser
  after `db-owner-migration.sql`: `mode=report` (read-only) lists a missing role, wrong attributes,
  a direct membership in the owner role, every missing grant on the owner's objects in `public` and
  every missing default privilege; `mode=apply` fixes them in one transaction. Objects the runtime
  role owns and an indirect membership are listed as `foreign` and never changed; a second apply
  changes nothing. A restore runs it after the owner migration.
- **The migration step** is the backend image started with the argument `migrate`
  (`DatabaseMigrationCommand`): a context that holds only `DatabaseMigrationStep`, which applies
  every pending migration with `spring.datasource.*` and ends the process with exit code 0, or
  fails it. It connects through a Hikari pool bound from `spring.datasource.hikari.*` like the
  serving backend's, so the `prod` profile's driver properties reach its login too: TLS 1.3 with
  `verify-full` and the owner role's client certificate (REQ-SEC-093); `PostgresTlsTransportTest`
  runs it against `db-backend`'s TLS entrypoint and `pg_hba.conf`. Compose runs it as `backend-migrate` / `backend-migrate-dev` (`restart: "no"`, the
  backend depends on `service_completed_successfully`); Quadlet as `backend-migrate.container`
  (`Type=oneshot`, no `RemainAfterExit`, `TimeoutStartSec=600`), which `backend.container`
  `Requires=` and orders `After=`, so every start of the backend runs it first and a failed migration
  fails that start. `deploy.sh` pins the step to the backend's digest; the deployer starts and stops
  no `Type=oneshot` unit on its own and names a failed one first in the health gate, which rolls the
  release back.
- **The serving backend validates.** With `app.database.migration-mode=validate` it runs Flyway's
  validation instead of the migration and refuses to start, naming the step, when the schema misses
  a migration of its release; a newer schema validates, so the previous release still starts after a
  rollback. An unset mode migrates, which `bootRun` and the test profile use; an unknown one fails the
  startup.
- **Visible.** The backend publishes `basetool_database_login_owns_schema` (1 while its login is, or
  is a member of, the owner of its database, `public` or an object in it — a superuser included;
  read once when the application is ready, so the image's AOT training run, which only refreshes
  the context, needs no database; REQ-OBS-011), and `DatabaseLoginOwnsSchema` (warning, 5 min)
  fires while it is 1. `basetool_database_login_superuser` of REQ-DATA-050 is read at the same
  point. The conformance check `database-logins-unprivileged` fails when a JDBC session of
  `db-backend` belongs to such a role.
- **Keycloak** keeps its owner role: Liquibase migrates inside Keycloak at every start.

**Acceptance**

- [x] On a cluster initialised by the shipped init scripts, the migration step migrates as the owner
  role and exits 0; the runtime role validates the schema, owns nothing, works on rows and
  sequences and is refused `CREATE TABLE`, `DROP`, `ALTER`, `TRUNCATE`, `CREATE INDEX`, `CREATE
  SCHEMA` and `SET ROLE` to the owner; its password reaches no statement statistics
  (`DatabaseRuntimeRoleIntegrationTest`).
- [x] A table a later migration creates is covered by the default privileges, and the previous
  release validates against the newer schema; on a schema the step has not migrated, the runtime
  role refuses to start and cannot migrate (`DatabaseRuntimeRoleIntegrationTest`).
- [x] On a database set up before the runtime role, `db-runtime-role.sql` reports every pending item,
  applies them, reports none afterwards, changes nothing on a second run and revokes a direct
  membership in the owner role (`DatabaseRuntimeRoleIntegrationTest`).
- [x] The mode binds case-insensitively, defaults to migrating and refuses an unknown value;
  validating never migrates and names the step on a schema that is behind
  (`DatabaseMigrationModeTest`); only the first argument `migrate` selects the step, the generated
  one-shot unit passes it and the backend's unit requires it (`DatabaseMigrationCommandTest`); the
  step refuses without its login and is no component (`DatabaseMigrationStepTest`).
- [x] The gauge reports 0 for the runtime role and 1 for the owner role and a superuser
  (`DatabaseRuntimeRoleIntegrationTest`, `DatabaseLoginOwnershipMetricTest`);
  `DatabaseLoginOwnsSchema` fires after 5 minutes at 1 and clears after a restart onto the runtime
  role (`database_login_owns_schema_test`).
- [x] The generator turns `restart: "no"` into a `Type=oneshot` unit with a start timeout, refuses one
  with a healthcheck, and writes the step's and the backend's logins (`generate-quadlet.test.sh`);
  the deployer runs the step inside the backend's start, pins it to the backend's digest, names a
  failed step first and rolls back, and an unset runtime login refuses the deploy before any unit
  stops (`deploy.test.sh`, `container-runtime.test.sh`); the conformance check fails on a backend
  session that owns the schema (`check-conformance.test.sh`).

**Enforced by:** the tests above · **Code:** `DatabaseMigrationCommand`, `DatabaseMigrationStep`,
`DatabaseMigrationMode`, `DatabaseMigrationProperties`, `DatabaseMigrations`,
`DatabaseMigrationConfig`, `DatabaseLoginOwnershipMetric`, `DatabaseLoginSuperuserMetric`, `BackendApplication`, `docker/postgres/initdb/30-backend-runtime-role.sql`,
`scripts/db-runtime-role.sql`, `docker-compose.yml` (`x-backend-migrate`), `quadlet/systemd/backend-migrate.container`,
`scripts/generate-quadlet.py`, `scripts/lib/container-runtime.sh`, `scripts/deploy.sh`,
`scripts/check-conformance.py` ·
**Runbooks:** [`deployment.md` → *Backend runtime login and migration step*](../deployment.md#backend-runtime-login-and-migration-step),
[`backup.md`](../backup.md), [`postgres-major-upgrade.md`](../postgres-major-upgrade.md) ·
**Decision:** [ADR-0429](../adr/0429-the-backend-serves-as-a-dml-only-runtime-role-and-migrates-in-a-one-shot-step.md)

### REQ-DATA-052 — a UEX read that failed in transit is repeated, bounded

A UEX read is repeated when it failed in transit: an I/O failure while connecting, waiting for the
answer or reading its body — the read timeout of `RestClientConfig` included, which can close a
body mid-transfer — or a `502`, `503` or `504` answer. The read runs at most
`krt.uex.max-attempts` times (default 3, at most 5), the first pause is `krt.uex.retry-delay-millis`
(default 2000 ms, at most 10 000 ms) and doubles before each further attempt. A body past the size
cap, an address the external filter refuses, any other status — `429` included — and a body that
does not decode fail at once, because repeating them gets the same answer.

A read that succeeds on a repetition is a complete fetch: it counts no fetch error, and its slice
applies as if the first attempt had answered. Only a read that is still failed after the last
attempt falls into the fail-soft empty result and counts on
`basetool_external_fetch_errors_total{source="uex"}`; its slice records `PARTIAL` or `FAILED` as
before (REQ-DATA-038). Each repetition logs one `WARN` naming the read, the attempt and the cause
and counts on `basetool_external_fetch_retries_total{source="uex"}` (REQ-OBS-011).

**Acceptance**

- [x] A body cut off in transit is read again and the second answer applies with no fetch error; a
  gateway status followed by a healthy answer is a complete fetch (`UexClientTest`).
- [x] A read failing in transit on every attempt reads `max-attempts` times and counts one fetch
  error; one configured attempt reads once (`UexClientTest`).
- [x] A body past the size cap, a `4xx`, a `500` and a body that does not decode are read once
  (`UexClientTest`); the body closed by the read timeout, a transport failure before the answer and
  the three transient statuses are failures in transit, the size cap, a refused address, `400`,
  `404`, `429`, `500` and a decode failure are not (`UexReadRetryTest`).

**Enforced by:** the tests above · **Code:** `UexReadRetry`, `UexClient`, `UexProperties`,
`ResponseSizeLimitInterceptor` · **Related:** REQ-DATA-014, REQ-DATA-032, REQ-DATA-038,
REQ-OBS-011, REQ-SEC-081
