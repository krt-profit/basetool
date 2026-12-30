# Flyway Migration Conventions

This directory holds every schema change the backend has ever shipped. Flyway
applies the files in order of their version: in the container stacks in the
one-shot `backend-migrate` step, as the schema's owner role, before every start
of the backend, which then only validates (REQ-DATA-051); on every Spring Boot
start of the `test` profile and of `bootRun`. Hibernate's `ddl-auto` is **`validate`** in the
`dev`, `test` and `prod` profiles, so a schema that doesn't match the JPA entities fails the app
boot — there is no "auto-fix" path in production.

Read this file before you add a migration. It encodes promises we made to
ourselves after each production incident; the conventions below exist because
something broke once.

## Migration timeline — feature releases

- **V80–V93** — Multi-Squadron-Umbau (see [`MULTI_SQUADRON_PLAN.md`](../../../../../../docs/archive/MULTI_SQUADRON_PLAN.md)).
  Introduced `owning_squadron_id` on every staffel-scoped aggregate; tightened
  the NOT NULL constraint in V89; dropped the legacy `job_order.squadron`
  VARCHAR in V90.
- **V94–V96** — Main-line additions unrelated to the Spezialkommando work:
  - **V94** — `add_is_manual_entry_to_material` (admin-created manual materials). The
    column no longer exists: V116 moved the provenance into `material.source_systems`
    (`MaterialSourceSystem.MANUAL`) and V125 dropped `is_manual_entry` on 2026-06-01.
    Provenance is read from `source_systems` now.
  - **V95** — `backfill_material_quantity_type`.
  - **V96** — `add_mission_participant_user_unique_index` (DB-backstop against
    duplicate Einsatz-Anmeldungen).
- **V97–V105** — Spezialkommando-Erweiterung (see [`SPEZIALKOMMANDO_PLAN.md`](../../../../../../docs/archive/SPEZIALKOMMANDO_PLAN.md)).
  Introduces the `org_unit` parent table with a `kind` discriminator so SKs
  can coexist with Staffel as a second tenant kind. The releases land in
  stages:
  - **V97** — create `org_unit` with `kind IN ('SQUADRON','SPECIAL_COMMAND')`,
    copy every existing `squadron` row in as `kind='SQUADRON'`, add the
    promotion-only-for-Squadron CHECK.
  - **V98** — create `org_unit_membership` (composite PK, denormalised `kind`
    column kept in sync by a trigger, partial unique index `one Staffel per
    user`, `is_lead` CHECK that pins the Lead role to SK rows), backfill one
    Staffel membership per `app_user.squadron_id`.
  - **V99** — add nullable `owning_org_unit_id` columns + FKs + indexes on
    every staffel-scoped aggregate (`mission`, `operation`, `ship`,
    `inventory_item`, `refinery_order`) and `job_order` (`creating_org_unit_id`,
    `requesting_org_unit_id`); copy from the legacy columns. `promotion_topic`
    is intentionally **not** touched — promotion data may only be owned by
    Squadron rows per `SPEZIALKOMMANDO_PLAN.md` §3.3.
  - **V100** — one-way sync trigger that mirrors INSERT/UPDATE/DELETE on
    `org_unit` (for `kind='SQUADRON'` rows) into the legacy `squadron` table.
    Lets the application write through `org_unit` exclusively while the
    legacy FK constraints (still pointing at `squadron(id)`) keep resolving.
  - **V101** — promotion-topic SK-reject trigger (`guard_promotion_topic_owner_kind`)
    that refuses any INSERT/UPDATE of `promotion_topic.owning_squadron_id`
    pointing at a non-SQUADRON org_unit. DB-level defence-in-depth on top of
    the Java-typed Squadron field and ArchUnit rule §8.2.
- **V102–V105 (destructive cleanup, ships after dual-write soaks)** — final
  step of the SK rollout, irreversible without DB backup:
  - **V102** — tighten `owning_org_unit_id` to NOT NULL on every aggregate,
    drop NOT NULL on the legacy `owning_squadron_id` columns to unlock SK
    ownership (R8).
  - **V103** — drop the legacy `owning_squadron_id` / `creating_squadron_id` /
    `requesting_squadron_id` columns on every staffel-scoped aggregate +
    JobOrder (R9 step 2-3).
  - **V104** — drop `app_user.squadron_id` / `is_logistician` /
    `is_mission_manager` (the per-membership row is authoritative since R6.d
    + R6.e) (R9 step 4-5).
  - **V105** — retarget the three remaining FKs that still reference
    `squadron(id)` (`promotion_topic`, `mission_participant`,
    `job_order_handover`) to `org_unit(id)`, drop the V100 sync trigger and
    drop the legacy `squadron` table (R9 step 6).
- **V106–V116** — SC Wiki + UEX-Items sync (see [`SC_WIKI_SYNC_PLAN.md`](../../../../../../docs/archive/SC_WIKI_SYNC_PLAN.md)). Adds the
  Star Citizen Wiki API as a second catalogue source alongside UEX, joined on the
  shared in-game asset UUID. Additive throughout, one release phase at a time:
  - **V106–V109** (R1, foundation) — Wiki/UEX cross-ref columns plus
    `source_systems` and `is_visible` on `material`; cross-ref columns on
    `manufacturer`; the curated `material_external_alias` table (6 seeded rows);
    the `uex_category` reference table.
  - **V110–V112** (R2, UEX items) — `game_item`, the joint UEX + Wiki item entity
    keyed on `external_uuid`; the rich UEX/Wiki field set on `ship_type`; and the
    `created_at` / `updated_at` columns V109 had omitted. V112 exists as its own
    file precisely because V109 had already shipped — see hard rule 1.
  - **V113** (R3) — `external_sync_report`, the append-only per-run audit log both
    syncs write their findings to.
  - **V114** (R4) — the blueprint recipe graph: `blueprint`, `blueprint_ingredient`,
    `blueprint_dismantle_return`.
  - **V115** (R7) — `game_item_price`, the per-(item, terminal) UEX price matrix.
  - **V116** (R8) — data-only backfill, no schema change: `source_systems = 'MANUAL'`
    for every row that carried `is_manual_entry = TRUE`, so the provenance outlives
    the column drop in V125.
- **V117–V124** — main-line additions interleaved with the sync work:
  - **V117** — `add_comment_to_job_order` (optional free-text comment at creation).
  - **V118** — `make_job_order_material_min_quality_nullable`; NULL means "no
    quality floor".
  - **V119** — `add_mission_party_lead`, with its own `party_lead_version`
    section-scoped counter in the V77 family.
  - **V120–V121** — blueprint requirement groups and their stat modifiers, plus the
    value-segment table describing the non-linear curve a modifier interpolates over.
  - **V122** — `add_missing_fk_indexes_round2`, the second backfill of indexes on FK /
    filter columns after the V34 blanket sweep and the V92 first backfill.
  - **V123** — item job orders: the `job_order.type` discriminator (backfilled to
    `'MATERIAL'`, CHECK-constrained to `MATERIAL`/`ITEM`) plus the item, requirement
    and item-handover child tables.
  - **V124** — `mission_participant_org_unit`, replacing the single
    `mission_participant.squadron_id` FK with a join table over `org_unit`. Phase 1
    of a two-phase drop: the entity stops writing the column, the column stays.
- **V125 (destructive)** — SC Wiki sync R9 step 4 (see
  [`SC_WIKI_SYNC_DESTRUCTIVE_ROADMAP.md`](../../../../../../docs/archive/SC_WIKI_SYNC_DESTRUCTIVE_ROADMAP.md)), shipped 2026-06-01. Drops
  `material.is_manual_entry` and `ship_type.description`, whose readers had moved to
  `source_systems` and `description_en` / `description_de` one release earlier. It is
  the worked example for the two-phase DROP rule below.

- **V126–V248** — grouped by feature rather than listed file by file (the file names
  say the rest):
  - **Blueprints** — personal and default blueprints plus their alias tables:
    V126–V127, V157, V163, V176, V228.
  - **Job orders** — the responsible / requesting org-unit split (V129–V130), squadron
    material claims (V131), assignee notes (V147), requester updates, item production
    and the retired SK-intake setting (V128, V170, V191, V214, V219, V234).
  - **Ownerless personal aggregates** — `owning_org_unit_id` relaxed to nullable for
    the personal aggregates, `mission` and `operation`: V132, V144, V145.
  - **Two-phase PII drop** — `app_user` first/last name scrubbed (V133), then dropped
    one release later (V134).
  - **Org hierarchy and org chart** — Bereich / Organisationsleitung kinds and
    departments (V164–V166), membership roles replacing the boolean flags
    (V184, V187, V188, V190), and the org-chart tables (V136, V138, V167, V171,
    V185–V186, V215).
  - **P4K import lane** — V140–V141.
  - **Kartellbank** — the double-entry ledger and its accounts, holders, grants,
    booking requests, approval tiers and counterparties: V150–V154, V159–V161,
    V168, V180–V183, V189, V193–V194, V196–V198, V202–V203, V205, V222,
    V231–V232.
  - **Notifications** — the engine (V155–V156) and one seed migration per new rule
    (V160–V161, V174, V194, V211, V214, V225, V243).
  - **Discord login and account lifecycle** — Discord ids and nicknames, the approval
    queue and its decisions, Keycloak presence tracking: V172–V174, V178, V223,
    V230, V233, V241.
  - **Activity audit trail** — `audit_event` (V179) and the client id on both audit
    tables (V237–V238).
  - **Missions** — steps, objectives, meeting point, frequencies, the owning-org-unit
    section counter, unit responsibles and the ordering / uniqueness backstops: V149,
    V192, V195, V199–V201, V204, V206–V209.
  - **Materialbörse** — V210–V213, V221, V224–V225.
  - **Lager rework** — merged piece rows, allocation tables and game-item rows:
    V216–V218, V220.
  - **Identity columns** — foreign keys on the user identity columns and the
    `sub` → `user_id` rename: V235–V236.
  - **Members-only** — V177 added the guest edit token; V239 dropped it together with
    the guest role (the single-phase exception below).
  - **Data-subject rights** — terms acceptance (V229), deletion requests (V242–V243)
    and their query indexes (V244).
  - **Catalogue, inventory, promotion and housekeeping** — material / manufacturer
    aliases, home locations, terminal types, payout-preference default, the
    rank-requirement owner, rounding, indexes, the orphan purge and
    `pg_stat_statements`: V135, V137, V139, V142–V143, V146, V148, V158, V162, V175,
    V226–V227, V240.
  - **Foreign-key index gate** — V245 indexes the 38 foreign keys the catalogue sweep
    `db.ForeignKeyIndexCoverageTest` found uncovered; that test now fails any new FK
    without a leading index (REQ-DATA-017).
  - **Profile** — the optional RSI handle with its shape check and case-insensitive
    unique index (V246, REQ-SEC-072).
  - **Lager** — the „gestohlen“ marker on `inventory_item` (V247, REQ-INV-053).
  - **External exchange** — the client registry, its capabilities, the global switch and the
    mirror's revision sequence (V248, REQ-XCH-003); installations and client revocations (V249,
    REQ-XCH-007/-008).
  - **Promotion system removal** — V331 drops `promotion_topic`, `promotion_category`,
    `promotion_level_content`, `rank_requirement`, `member_evaluation`,
    `org_unit.is_promotion_enabled` with its CHECK `chk_org_unit_promotion_only_squadron`, and
    the `audit_event` rows of domain `PROMOTION`. The promotion objects V97, V99, V101, V105 and
    the rank-requirement-owner migration above name do not exist on a migrated schema.

This timeline is curated, not exhaustive: it groups the files up to V249, and
later ones appear only where a rule below needs them. `ls | sort -V | tail -1` in this directory is the only reliable
answer to "what is the current tip?".

## Skipped version numbers

No migration in `main` carries the numbers below, on purpose. Each was claimed by a pull
request that gave it up before merging, and a later migration had already taken a higher
number, so the free one could not be used any more (hard rule 1). The `flyway /` steps of
the `Commit & repo gates` CI check read this list: a gap in the sequence that is not listed here fails the build, and
so does an entry that a migration claims after all or that lies above the tip.

- **V87** — claimed by #134 for `tighten_squadron_id_not_null`; renumbered to V89 before
  merging so it ran after the V88 stop-write of #132.
- **V169** — a backfill linking the legacy AREA / CARTEL bank accounts to their Bereich / OL,
  added and dropped again within #711: the production hierarchy did not exist yet, so a
  run-once migration would have done nothing (ADR-0028 moved the step to an operator task).
- **V266** — first number of #2370 (`drop_superseded_quality_columns`); given up when
  #2436 took V267.
- **V268** — second number of #2370; given up when #2439 took V269.
- **V270** — third number of #2370; given up when V271–V281 had landed and the PR merged
  as V282.
- **V556** — kept free for the import of the P4K catalogue 0.5.6, which ended below it; the
  storage-place migrations of #4375 already started at V560.
- **V557** — kept free and given up with V556.
- **V558** — kept free and given up with V556.
- **V559** — kept free and given up with V556.
- **V566** — kept free below the starmap migrations of #4376, which start at V570, and not used.
- **V567** — kept free below the starmap migrations of #4376, which start at V570, and not used.
- **V568** — kept free below the starmap migrations of #4376, which start at V570, and not used.
- **V569** — kept free below the starmap migrations of #4376, which start at V570, and not used.
- **V574** — kept free for the starmap migrations of #4376, which ended below it; the measuring
  migrations already started at V590.
- **V575** — kept free and given up with V574.
- **V576** — kept free and given up with V574.
- **V577** — kept free and given up with V574.
- **V578** — kept free and given up with V574.
- **V579** — kept free and given up with V574.
- **V580** — kept free and given up with V574.
- **V581** — kept free and given up with V574.
- **V582** — kept free and given up with V574.
- **V583** — kept free and given up with V574.
- **V584** — kept free and given up with V574.
- **V585** — kept free and given up with V574.
- **V586** — kept free and given up with V574.
- **V587** — kept free and given up with V574.
- **V588** — kept free and given up with V574.
- **V589** — kept free and given up with V574.
- **V594** — kept free for the measuring migrations of #4377, which ended below it; the loadout
  migrations already started at V600.
- **V595** — kept free and given up with V594.
- **V596** — kept free and given up with V594.
- **V597** — kept free and given up with V594.
- **V598** — kept free and given up with V594.
- **V599** — kept free and given up with V594.
- **V623** — kept free for the loadout migrations of #2820, which ended below it; the trade-route
  migrations already started at V650.
- **V624** — kept free and given up with V623.
- **V625** — kept free and given up with V623.
- **V626** — kept free and given up with V623.
- **V627** — kept free and given up with V623.
- **V628** — kept free and given up with V623.
- **V629** — kept free and given up with V623.
- **V630** — kept free and given up with V623.
- **V631** — kept free and given up with V623.
- **V632** — kept free and given up with V623.
- **V633** — kept free and given up with V623.
- **V634** — kept free and given up with V623.
- **V635** — kept free and given up with V623.
- **V636** — kept free and given up with V623.
- **V637** — kept free and given up with V623.
- **V638** — kept free and given up with V623.
- **V639** — kept free and given up with V623.
- **V640** — kept free and given up with V623.
- **V641** — kept free and given up with V623.
- **V642** — kept free and given up with V623.
- **V643** — kept free and given up with V623.
- **V644** — kept free and given up with V623.
- **V645** — kept free and given up with V623.
- **V646** — kept free and given up with V623.
- **V647** — kept free and given up with V623.
- **V648** — kept free and given up with V623.
- **V649** — kept free and given up with V623.
- **V661** — kept free for the stop ratings of #4175, which needed only V660; the unit routes
  already took V662.
- **V664** — kept free for the trade-route migrations of #4175, which ended below it; the flight
  migrations of #4298 already started at V700.
- **V665** — kept free and given up with V664.
- **V666** — kept free and given up with V664.
- **V667** — kept free and given up with V664.
- **V668** — kept free and given up with V664.
- **V669** — kept free and given up with V664.
- **V670** — kept free and given up with V664.
- **V671** — kept free and given up with V664.
- **V672** — kept free and given up with V664.
- **V673** — kept free and given up with V664.
- **V674** — kept free and given up with V664.
- **V675** — kept free and given up with V664.
- **V676** — kept free and given up with V664.
- **V677** — kept free and given up with V664.
- **V678** — kept free and given up with V664.
- **V679** — kept free and given up with V664.
- **V680** — kept free and given up with V664.
- **V681** — kept free and given up with V664.
- **V682** — kept free and given up with V664.
- **V683** — kept free and given up with V664.
- **V684** — kept free and given up with V664.
- **V685** — kept free and given up with V664.
- **V686** — kept free and given up with V664.
- **V687** — kept free and given up with V664.
- **V688** — kept free and given up with V664.
- **V689** — kept free and given up with V664.
- **V690** — kept free and given up with V664.
- **V691** — kept free and given up with V664.
- **V692** — kept free and given up with V664.
- **V693** — kept free and given up with V664.
- **V694** — kept free and given up with V664.
- **V695** — kept free and given up with V664.
- **V696** — kept free and given up with V664.
- **V697** — kept free and given up with V664.
- **V698** — kept free and given up with V664.
- **V699** — kept free and given up with V664.
- **V710** — kept free for the flight migrations of #4298, which ended below it; the data jobs of
  #4300 already started at V750.
- **V711** — kept free and given up with V710.
- **V712** — kept free and given up with V710.
- **V713** — kept free and given up with V710.
- **V714** — kept free and given up with V710.
- **V715** — kept free and given up with V710.
- **V716** — kept free and given up with V710.
- **V717** — kept free and given up with V710.
- **V718** — kept free and given up with V710.
- **V719** — kept free and given up with V710.
- **V720** — kept free and given up with V710.
- **V721** — kept free and given up with V710.
- **V722** — kept free and given up with V710.
- **V723** — kept free and given up with V710.
- **V724** — kept free and given up with V710.
- **V725** — kept free and given up with V710.
- **V726** — kept free and given up with V710.
- **V727** — kept free and given up with V710.
- **V728** — kept free and given up with V710.
- **V729** — kept free and given up with V710.
- **V730** — kept free and given up with V710.
- **V731** — kept free and given up with V710.
- **V732** — kept free and given up with V710.
- **V733** — kept free and given up with V710.
- **V734** — kept free and given up with V710.
- **V735** — kept free and given up with V710.
- **V736** — kept free and given up with V710.
- **V737** — kept free and given up with V710.
- **V738** — kept free and given up with V710.
- **V739** — kept free and given up with V710.
- **V740** — kept free and given up with V710.
- **V741** — kept free and given up with V710.
- **V742** — kept free and given up with V710.
- **V743** — kept free and given up with V710.
- **V744** — kept free and given up with V710.
- **V745** — kept free and given up with V710.
- **V746** — kept free and given up with V710.
- **V747** — kept free and given up with V710.
- **V748** — kept free and given up with V710.
- **V749** — kept free and given up with V710.
- **V751** — kept free below the migration of the route view (#4315), which is V780, and not used.
- **V752** — kept free and given up with V751.
- **V753** — kept free and given up with V751.
- **V754** — kept free and given up with V751.
- **V755** — kept free and given up with V751.
- **V756** — kept free and given up with V751.
- **V757** — kept free and given up with V751.
- **V758** — kept free and given up with V751.
- **V759** — kept free and given up with V751.
- **V760** — kept free and given up with V751.
- **V761** — kept free and given up with V751.
- **V762** — kept free and given up with V751.
- **V763** — kept free and given up with V751.
- **V764** — kept free and given up with V751.
- **V765** — kept free and given up with V751.
- **V766** — kept free and given up with V751.
- **V767** — kept free and given up with V751.
- **V768** — kept free and given up with V751.
- **V769** — kept free and given up with V751.
- **V770** — kept free and given up with V751.
- **V771** — kept free and given up with V751.
- **V772** — kept free and given up with V751.
- **V773** — kept free and given up with V751.
- **V774** — kept free and given up with V751.
- **V775** — kept free and given up with V751.
- **V776** — kept free and given up with V751.
- **V777** — kept free and given up with V751.
- **V778** — kept free and given up with V751.
- **V779** — kept free and given up with V751.
- **V781** — kept free for the Exchange loadout migrations of #2821, which start at V790.
- **V782** — kept free and given up with V781.
- **V783** — kept free and given up with V781.
- **V784** — kept free and given up with V781.
- **V785** — kept free and given up with V781.
- **V786** — kept free and given up with V781.
- **V787** — kept free and given up with V781.
- **V788** — kept free and given up with V781.
- **V789** — kept free and given up with V781.

A pull request that gives up a number after a higher one has merged adds the number here,
with its reason, in the same change.

## Hard rules

1. **One file per change, `V<n>__<snake_case_description>.sql`.** Pick the next
   integer; never reuse a number that's already in `main`. Two developers
   racing to `V73` should rebase, not double-pick. Flyway treats the version
   tuple as an immutable identifier — once `V73__foo.sql` has run anywhere
   (a teammate's laptop, CI, staging) the file content **must not** change.
2. **One logical change per migration.** Splitting a "rename + backfill + add
   constraint" sequence across three migrations is fine; bundling unrelated
   changes ("add column X to table Y, drop column Z from table W") into one
   file is not.
3. **No `ddl-auto=update`. Never.** Schema changes go here, in a Flyway file,
   even if they're "obvious". `application*.yml` is set to `validate`
   specifically so a missing migration breaks the app boot loudly instead of
   silently drifting at runtime.
4. **Up-only.** We do not maintain undo scripts. A migration that turns out to
   be wrong is corrected by a *new* `V<n+1>__<description>.sql` that reverses
   the bad change. Rolling a database back across multiple environments is
   strictly more expensive than rolling forward, every time.
5. **PostgreSQL syntax only.** This project does not target any other database
   in production — and the tests run on the same engine: the test profile boots
   a Testcontainers PostgreSQL container and applies every Flyway migration to
   it (see the section "Tests" below). Postgres-specific syntax (JSONB, GIN,
   `ON CONFLICT`, `gen_random_uuid()`, …) is therefore fine *and* exercised by
   the test suite.

## Destructive operations (`DROP TABLE` / `DROP COLUMN`)

Dropping things in a live database is the most expensive class of migration.
Rules:

* **Two-phase drop.** Never delete a column or table in the same migration that
  removes the last reader. The first migration stops *writing* the column and
  removes it from the entity; only the *next* migration, ideally one release
  later, runs the `DROP COLUMN`. The grace period gives time to roll back the
  app deployment without losing the column.
  - Phase 1 (`V<n>__stop_writing_old_column.sql`): drop NOT NULL on the
    column, drop any constraints referencing it, leave the data in place.
    Update the entity at the same time so it no longer touches the column.
  - Phase 2 (`V<n+k>__drop_old_column.sql`): the actual `ALTER TABLE ... DROP
    COLUMN`. Land this in a *separate* release, after at least one production
    deploy with phase 1.
  - **Worked example: V125** (`drop_legacy_material_and_ship_type_columns`).
    Phase 1 was code-only (#275): every reader of `material.is_manual_entry` moved
    to `source_systems` (which V116 had backfilled) and every reader of
    `ship_type.description` moved to `description_en` / `description_de`, while both
    columns stayed in place through a soak. Phase 2 (#281, 2026-06-01) ran the two
    `DROP COLUMN`s **and** deleted the JPA fields `Material.isManualEntry` /
    `ShipType.description` in the same change — which is what keeps
    `ddl-auto=validate` green: during the soak both the field and the column existed,
    after V125 neither did, and at no point was there a field without its column.
  - **Owner-approved single-phase exception: V239** (`drop_guest_role_and_guest_edit_token`,
    2026-09-06, decision D10 of [`MEMBERS_ONLY_PLAN.md`](../../../../../../docs/archive/MEMBERS_ONLY_PLAN.md)). The `mission_participant`
    `guest_edit_token_hash` column is dropped in the same unit of work that removes its last
    reader, deliberately, because the column stored the **hash of a capability token**: leaving it
    through a soak would leave a credential-shaped artefact in the database with no code able to
    mint, rotate or check it, and the whole point of the change is that the capability no longer
    exists. The rule's own reason — room to roll the app back — is what the file's header states
    is being given up, and it names the forward fix (re-add nullable, let `DataInitializer`
    re-seed the role, replay the assignments from the migration's WARNING line) rather than a
    backward one. **This is the shape of exception the rule admits: a column whose *content* is
    the risk, approved by the repository owner in the plan, with the rollback written down.** It
    is not a precedent for dropping ordinary data a release early.
  - **Owner-approved single-phase exception: V332 / V333** (`drop_grand_admiral_display_name`,
    `drop_org_chart_position`, 2026-11-02, #2987, ADR-0331). The org chart was removed with every
    reader and writer of `org_chart_position` and `org_unit.grand_admiral_display_name`; the owner
    approved dropping both in the same change rather than keeping dormant personal data, and its
    privacy registrations, for a release. The data was descriptive only and granted nothing. A
    rollback to an application version with the org chart finds an empty chart and no free-text
    Grand Admiral; the forward fix is a migration that re-creates the table empty and the column
    nullable.
  - **Owner-approved single-phase exception: V344** (`key_personal_inventory_location_by_uuid`,
    2026-11-07, #3043, ADR-0345 decision 8). `personal_inventory_item.location_uex_id` and
    `location_type` are dropped in the same migration that moves every row onto `location_id`;
    the owner chose not to keep a dormant pair of external keys for a release. Every row whose city
    or station still exists resolves, through a reference-only `location` where none existed; a row
    that does not resolve keeps its `location_name_snapshot`. A rollback to a version that reads the
    UEX key meets missing columns; the forward fix is a migration that re-adds both nullable and
    fills them from `location.city_id` / `location.space_station_id`.
  - **Owner-approved single-phase exception: V463** (`drop_ship_production_status`, decided in
    #3670 and #3701, built in #3709, ADR-0420 decision 6). `ship.production_status` and its check
    `ck_ship_production_status` are dropped in the release that removes their last reader and
    writer: the ship type's status replaces the per-ship status, and keeping both is the
    disagreement ADR-0420 rejects. Before that deploy the owner reads the concept-ship override
    candidates from the column in a `READ ONLY` session
    ([`RELEASE_1.27.4_PRODUCTION_RUNBOOK.md`](../../../../../../docs/archive/RELEASE_1.27.4_PRODUCTION_RUNBOOK.md)).
    A rollback to a version that maps the column meets a missing column; the forward fix is a
    migration that re-adds it nullable with its check, and a member's next Hangar Extension JSON
    import on that version fills it again.
  - **Owner-approved single-phase exception: V562**
    (`give_a_storage_place_and_its_starmap_object_one_id`, ADR-0480 decision 5, #4361).
    `location.starmap_object_id` and `location.reference_only` are dropped in the migration that
    gives a storage place and its starmap object one id (REQ-P4K-115). Going back needs the backup
    taken before the release; the alternative is a forward migration.
  - **Owner-approved single-phase exception: V525** (`move_material_p4k_overrides_into_corrections`,
    2026-12-23, REQ-P4K-024/025). `material.resource_group_manual` and
    `material.refined_material_manual` are dropped in the migration that turns each manual override
    into a P4K correction. An override without a known author, or whose value has no P4K identity,
    becomes no correction and loses its flag. Going back to 1.30.4 needs the backup taken directly
    before the update; otherwise the way is a fix forward, a migration that re-adds both columns.
  - **Owner-approved single-phase exception: V650 / V651** (`material_price_inventory_grades`,
    `ship_type_container_sizes_list`, 2026-12-23, #4177, #4186). V650 renames
    `material_price.status_buy` and `status_sell` to `inventory_grade_buy` and
    `inventory_grade_sell` and turns them from Boolean into the UEX grade 0 to 7; V651 turns
    `ship_type.container_sizes` from text into a list of numbers. `true` became grade 1; what is lost
    is `false`, which stood for every other grade and became `NULL` until the next price sync, and a
    container-size text with an entry that is no number, which became `NULL` until the next vehicle
    sync. Going back to 1.30.4 needs the backup taken directly before the update; otherwise the way
    is a fix forward.
* **Drop-then-add in one file is allowed only on tables that did not yet ship
  to production**, i.e. for migrations younger than the most recently
  deployed version. Use sparingly and only during the very first iteration of
  a feature.
* **`DROP CONSTRAINT IF EXISTS`** before dropping the column it references, so
  the migration is robust against partially-applied state on developer
  databases. See [`V21__update_refinery_good.sql`](V21__update_refinery_good.sql)
  for the pattern.

If you are about to drop something and you are not 100 % sure no other code
path reads it, search the whole repository for the column / table name
(`Grep` across `backend/`, `frontend/`, `keycloak-theme/`, `realm-export.json`)
before merging.

## Data migrations

Schema-only migrations (pure `CREATE TABLE`/`ALTER TABLE`) are easy. Data
migrations are where things go subtly wrong.

* **Backfill in SQL inside the migration file.** Use `UPDATE ... WHERE ...`
  statements between the `ALTER TABLE ADD COLUMN` and the
  `ALTER TABLE ALTER COLUMN ... SET NOT NULL`. See
  [`V73__add_role_code.sql`](V73__add_role_code.sql) — it shows the canonical
  add-column → seed-known-rows → derive-the-rest → tighten-NOT-NULL sequence.
* **Don't backfill from Java.** A `DataInitializer`-style backfill happens
  *after* Spring's `EntityManagerFactory` validates the schema; if the column
  is `NOT NULL` at that point, validation has already failed. Putting the
  backfill in SQL inside the migration makes the constraint-tightening step
  atomic with the data fix.
* **Idempotent default values.** When a backfill sets a default ("everyone
  who joined before 2025 gets `is_active = true`"), the SQL must be
  idempotent so re-running on a partially-applied DB does not change the
  result. Prefer `WHERE column IS NULL` clauses, not `UPDATE ... SET ... ;`
  unconditional rewrites.
* **No side-effects to other tables.** A migration named
  `V73__add_join_date_to_user.sql` must not touch the `mission` table; if a
  cross-table change is needed, that is a separate migration in the same PR.

### P4K correction markers

V804 flags targets edited since their last APPLY. V805 reads the ordered `CORRECTED` rows of that
run for each record, including changes whose corrections have since been lifted. It sets
`replacement_pending` on a live correction if a later step replaced or removed its target or
an enclosing value. The report writes both index forms as `[n]`. Distinct fields and numeric positions
stay separate unless intervening removals can shift a nested entry into the same position.
The report lacks the positions of named selectors. A possible overlap waits for another APPLY.
V804 also adds `placement_path`. V805 fills it only for selected fields whose retained report
allows their position to be reused. A port replacement, an omitted container or a changed
selector can leave the position uncertain until the next APPLY.
The raw observations and import history stay intact
([REQ-P4K-108](../../../../../../docs/specs/p4k-catalogue.md)).

## Performance / locking

* `ALTER TABLE` on PostgreSQL acquires an `ACCESS EXCLUSIVE` lock for the
  duration of the statement. For tables with significant row count
  (`inventory_item`, `mission`, `job_order`, `material`) prefer
  `ADD COLUMN <name> <type>` *without* a default — that's an `O(1)` metadata
  update. If a default is required, ship it in two phases (add as NULL,
  backfill, set default + NOT NULL) to keep each lock short.
* `CREATE INDEX CONCURRENTLY` is **not** available inside a migration because
  Flyway runs each file in a transaction by default. Long-running index
  creation has to either:
  - run outside Flyway (manual DBA step, documented in the PR), or
  - live in a migration of its own that Flyway runs outside a transaction (a
    per-script configuration, `executeInTransaction=false` — confirm the mechanism
    against the Flyway version in `gradle/libs.versions.toml` before relying on it;
    there is no `${flyway:…}` placeholder that does this).
    Currently the codebase does not need this — V91–V93 and V122 build their indexes
    inside the transaction, and say so in their headers; if you do, see
    [`db.DatabaseIndexMigrationTest`](../../../../test/java/de/greluc/krt/profit/basetool/backend/db/DatabaseIndexMigrationTest.java)
    for how the existing test enforces what indexes ship.

## Tests

The test profile (`application-test.yml`) runs every `@SpringBootTest` against
a real PostgreSQL 18 container started on demand by Testcontainers' JDBC-URL
trick (`jdbc:tc:postgresql:18-alpine:///testdb`), with Flyway enabled
(`spring.flyway.enabled: true`) and `ddl-auto: validate`. The backend has no
H2 dependency at all. That
means the standard test suite **does** execute every migration in this
directory and then validates the resulting schema against the JPA entities —
the same contract as prod:

* `./gradlew :backend:test` is the primary check for a new migration. A
  migration with broken SQL, or one that drifts from the entity annotations,
  fails the suite at context startup with a Flyway or `ddl-auto=validate`
  error. (Pure Mockito unit tests don't load the Spring context and start no
  container, so they neither slow down nor validate anything here.)

* Optionally, you can additionally boot the dev Compose stack to see the
  migration run against a long-lived database (useful for eyeballing
  backfilled data or testing against pre-existing rows that the throwaway
  test container never has):

  ```bash
  docker compose --profile dev up -d db-backend-dev db-keycloak-dev keycloak-dev redis-session-dev redis-shared-dev
  ./gradlew :backend:bootRun
  ```

  This is extra verification, not the gate — the test suite already covers
  the apply-and-validate path.

* If you change the schema in a way that affects Hibernate's entity mapping
  (rename a column, change a type, add a constraint), update the entity in
  the **same** commit. A migration that ships without the entity change will
  break every `bootRun` on the next pull.

* If you add a column that is used by `DataInitializer`, also extend
  `BackendApplicationTests` (or a more focused integration test) to verify
  the seeded state.

## Where the *why* goes

A new migration file carries no history comment ([ADR-0214](../../../../../../docs/adr/0214-code-carries-no-comments-besides-javadoc.md)).
The reason for the change — the bug or feature request that motivated it,
and the answer to the obvious "why now?" — goes into the commit message and
the PR, where `git log -- V42__*` finds it. Durable facts about the schema
belong in the spec; a short `--` comment is acceptable only for something the SQL
cannot say itself, such as a non-obvious invariant.

Migrations that already shipped keep the header comments they were applied
with: editing a `V*.sql` changes its checksum and fails Flyway `validate` on
every existing database.

## Checklist before merging a migration

- [ ] Filename is `V<next-unused-integer>__<snake_case>.sql`.
- [ ] The commit message and PR explain *why*, not just what; the file itself
  carries no history or TODO comment (ADR-0214).
- [ ] No `DROP TABLE` / `DROP COLUMN` on data that's already in production
  without a phase-1 stop-writing predecessor in an earlier release.
- [ ] Backfill (if any) is idempotent and inside the same migration file.
- [ ] The matching JPA entity was updated in the same commit.
- [ ] `./gradlew :backend:test` passed — the suite applies the migration to a
  Testcontainers Postgres and validates the schema against the entities.
- [ ] A new foreign key comes with an index that leads with its column(s) —
  `ForeignKeyIndexCoverageTest` fails the build otherwise (REQ-DATA-017).
- [ ] If indexes were added, [`DatabaseIndexMigrationTest`](../../../../test/java/de/greluc/krt/profit/basetool/backend/db/DatabaseIndexMigrationTest.java)
  knows about them.
- [ ] A user-visible change has a [changelog fragment](../../../../../../changelog.d/README.md) with the appropriate category.
- [ ] Version numbering passes the `Commit & repo gates` CI check (no duplicate
  `V<n>`, new files numbered after the current tip on `main`, every gap listed
  under [Skipped version numbers](#skipped-version-numbers)). Run it
  locally before pushing:
  `FLYWAY_BASE_REF=origin/main scripts/check-flyway-migrations.sh`.

## Profit hierarchy authority

V379 retires the runtime `is_profit_eligible` field but preserves its ordinary column and values
for the phase-one rollback soak. It adds nullable verified original Profit provenance without
backfilling a guess, and preserves ended legacy promise rows. A unique Profit designation index
refuses contradictory roots; missing roots and invalid units require explicit organisational
resolution or authorised order transfer, never automatic reparenting. Dropping the obsolete flag
column belongs to a later release after the soak.

V379 preserves legacy promise facts when adding `ended_at`. Before the first application readiness,
`JobOrderEligibilityStartup` reconciles unchanged legacy units through the owning service under the
exclusive hierarchy lock. Ineligible active promises gain an end timestamp and normal audit events;
valid promises and unknown original Profit provenance stay intact. Repeated starts are idempotent.
