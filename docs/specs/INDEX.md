# Specs Index — canonical requirements registry

This folder is the home for the project's **durable, canonical specifications** — the
long-lived statement of *what the software must do and why*, as distinct from the *work*
of building it (GitHub Issues / Projects / Milestones) and the *history* of how it
shipped (`CHANGELOG.md`, commits).

A spec is **docs-as-code**: it lives in the repository, is versioned in Git, and changes
only through a reviewed pull request. Every requirement then has a diff, a `git blame`,
and a single place to look — instead of being scattered across closed issues nobody
re-reads.

> **This file is a registry, not a container.** Some canonical specs predate this folder
> and still live at the repo root or in `docs/agents/`. That is fine — they are
> listed here so there is *one catalog*. Do not relocate a heavily-referenced spec just
> to move it under `docs/specs/`; register it in place.

## Registry

The linked document owns the requirements, acceptance criteria and amendment history. The owner
column names the responsible area. Historical rows identify a successor or a recorded outcome
where one exists. Architecture decisions have a separate [ADR register](../adr/README.md).

### Platform, access and organisation

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [Roles and permissions](../../ROLES_AND_PERMISSIONS.md) | AUTH | Current |
| [Functional ranks and permissions](role-model.md) | ROLE | Current |
| [Security and access control](security-and-access.md) | AUTH/SEC | Current |
| [Organisation tenancy and scope](org-unit-tenancy.md) | ORG | Current |
| [Retired organisation chart and reserved IDs](org-chart.md) | ORG | Retired · REQ-ORG-021 moved to [tenancy](org-unit-tenancy.md) · [ADR-0331](../adr/0331-the-org-chart-is-removed-and-the-leitung-view-becomes-the-leadership-module.md) |
| [Discord login, membership and approval](discord-integration.md) | AUTH/SEC | Current |
| [Discord and Keycloak setup](../keycloak/DISCORD_KEYCLOAK_SETUP.md) | AUTH/SEC | Current runbook · [#721](https://github.com/krt-profit/basetool/issues/721) |
| [Frontend confidential OAuth2 client](../adr/0001-frontend-confidential-oauth2-client.md) · [runbook](../archive/OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md) | AUTH | Accepted · migration complete |
| [Data protection records and procedures](../privacy/README.md) | SEC | Current |
| [Activity audit logs and unified viewer](audit.md) | AUDIT | Current |

### Client APIs, gateway and exchange

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [API conventions](api-conventions.md) | API | Current |
| [File exports and download headers](api-file-exports.md) | API | Current |
| [Desktop import handoff and gateway](desktop-ingest.md) | INGEST | Current · REQ-INGEST-007 has an open divergence |
| [Original ingest client setup](../archive/INGEST_KEYCLOAK_SETUP.md) | INGEST | Archived · [current provisioning](../keycloak/README.md#provision-a-realm) |
| [Exchange API for approved clients](external-exchange.md) | XCH | Current |
| [Catalogue exchange: domains, variants and snapshots](catalogue-exchange.md) | CATX | Current |
| [Kartellbank through the Exchange](bank-exchange.md) | BXCH | Current · [#3112](https://github.com/krt-profit/basetool/issues/3112) |
| [Job orders through the Exchange](orders-exchange.md) | OXCH | Implemented · [#3607](https://github.com/krt-profit/basetool/issues/3607) |
| [Trade routes on the exchange](trade-routes-exchange.md) | TXCH | Implemented · [#4175](https://github.com/krt-profit/basetool/issues/4175) |

### Catalogue, stock and blueprints

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [Data and persistence](data-persistence.md) | DB/DATA | Current |
| [P4K catalogue import](p4k-catalogue.md) | P4K | Implemented |
| [Starmap](starmap.md) | MAP | [Base map](https://github.com/krt-profit/basetool/issues/2827) implemented · [Private surfaces](https://github.com/krt-profit/basetool/issues/4681) pending |
| [Shared stock entries, grouping and allocations](inventory-lager.md) | INV | Current |
| [Game items in stock](inventory-items.md) | INV/ORDERS | Current |
| [Material quantities (SCU and pieces)](inv-material-quantities.md) | INV | Current |
| [Whole-number currency and counts](whole-number-amounts.md) | MISSION/ORDERS/INV | Current |
| [Materialbörse offers and requests](materialboerse.md) | MARKET | Current |
| [Blueprint import — product name matching](blueprint-import-name-matching.md) | INV | Current |
| [Blueprint availability and drilldown](blueprint-availability-overview.md) | INV/UI | Current |
| [Material category grouping](materials-overview-grouping.md) | UI | Current |
| [Complete material lists and matrix filtering](materials-pages-completeness.md) | UI | Current |
| [Complete admin catalogues](admin-catalog-completeness.md) | ADMIN | Current |
| [Personal blueprints](personal-inventory-blueprints.md) | INV/UI | Current |

### Jobs, purchasing, supply and bank

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [Shared job-order model](orders-core.md) | ORDERS | Current |
| [aUEC procurement orders](orders-auec.md) | ORDERS | Current |
| [Optional bank integration for aUEC orders](orders-auec-bank.md) | ORDERS/BANK | Current |
| [Job-order assignee notes](orders-assignee-notes.md) | ORDERS | Current |
| [Item-order blueprint coverage](orders-item-blueprint-coverage.md) | ORDERS | Current |
| [Material requirements on the order overview](orders-overview-materials.md) | ORDERS/UI | Current |
| [Requesting unit’s access to job orders](orders-requester-access.md) | ORDERS | Current |
| [Mission and job-order edit modules](aggregate-edit-modules.md) | SEC/ORDERS/MISSION | Current |
| [Material promises and provision credit](orders-material-claims.md) | ORDERS | Current |
| [Item-order production and order-detail tabs](orders-item-production.md) | ORDERS/UI | Current |
| [Cross-order material demand](orders-material-demand.md) | ORDERS/UI | Current |
| [Quality tiers and stock allocation](orders-quality-tiers.md) | ORDERS/DATA | Current |
| [Kartellbank accounts, ledger and audit](bank.md) | BANK | Implemented |
| [Bedarf & Spenden — needs and donations](supply.md) | SUP | Current |
| [Ankauf — purchasing and bank settlement](purchasing.md) | PUR | Current |

### Trading

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [Trade routes](trade-routes.md) | TRADE | Implemented, off by default · [#2824](https://github.com/krt-profit/basetool/issues/2824) |

### Missions, hangar and refinery

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [Upcoming missions on the home page](mission-next-banner.md) | MISSION | Current |
| [Mission detail tabs](mission-detail-tabs.md) | MISSION/UI | Current |
| [Mission templates](mission-templates.md) | MISSION/UI | Current |
| [Mission payout preference](mission-payout-preference.md) | MISSION | Current |
| [Loaner matrix and RSI article revisions](hangar-loaner-matrix.md) | HANGAR | Current |
| [Member loaners and visibility](hangar-loaners.md) | HANGAR | Current |
| [Unit hangar, scope and pagination](hangar-squadron-overview.md) | HANGAR/UI | Current |
| [Personal hangar pagination](personal-hangar-overview.md) | HANGAR/UI | Current |
| [Refinery screenshot import](refinery-screenshot-import.md) | REFINERY | Current |
| [Refinery-order pagination and refinery locations](refinery-orders-overview.md) | REFINERY | Current |
| [Loadouts of hangar ships](hangar-loadouts.md) | LOADOUT | In progress · [#2820](https://github.com/krt-profit/basetool/issues/2820) |
| [Loadout calculator](loadout-calculator.md) | LCALC | In progress · [#2820](https://github.com/krt-profit/basetool/issues/2820) |
| [Loadouts on the exchange](loadouts-exchange.md) | LXCH | Implemented · [#2821](https://github.com/krt-profit/basetool/issues/2821) |
| [Game patches, wipes and home locations](patch-change.md) | PATCH | Current · [#3328](https://github.com/krt-profit/basetool/issues/3328) |
| [Member faction reputation](member-reputation.md) | REP | Current · [#3601](https://github.com/krt-profit/basetool/issues/3601) |

### Notifications

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [Notifications and alerting](notifications.md) | NOTIF | Current |
| [Connected application notifications](connected-app-notifications.md) | XCH | Current |
| [Hangar and blueprint notifications](hangar-notifications.md) | HANGAR | Current |
| [Organisation notifications](org-notifications.md) | ORG | Current |
| [Bank notifications](bank-notifications.md) | BANK | Current |
| [Materialbörse and Lager notifications](market-stock-notifications.md) | MARKET/INV | Current |
| [Refinery order notifications](refinery-notifications.md) | REFINERY | Current |
| [Job order notifications](orders-notifications.md) | ORDERS | Current |
| [Mission notifications](mission-notifications.md) | MISSION | Current |

### User interface, architecture and operations

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [UI and design system](ui-design-system.md) · [design skill](../../.claude/skills/das-kartell-design/README.md) | UI | Current |
| [In-place frontend updates](frontend-ajax-mutations.md) | FE/UI | Current |
| [Java conventions, Lombok and nullability](../agents/java-conventions.md) | BUILD/BE/FE | Current |
| [Backend module boundaries](module-boundaries.md) | MOD | Current |
| [Flyway migrations](../../backend/src/main/resources/db/migration/README.md) | DB | Current |
| [Observability and logging](observability.md) | OBS | Current |
| [Deployment runbook](../deployment.md) | OPS | Current runbook |
| [Supply chain incident response](../supply-chain-response.md) | OPS | Current runbook |
| [Deployment delivery and promotion](deployment-delivery.md) | OPS | Current |
| [Backup and disaster recovery](backup-recovery.md) | OPS | Current |
| [Backup and restore runbook](../backup.md) | OPS | Current runbook |
| [PostgreSQL major upgrade runbook](../postgres-major-upgrade.md) | OPS | Current runbook |
| [Dependency pins and their release conditions](../dependency-pins.md) | OPS | Current reference |

### Archives and decision records

| Subject and source | Owner area | Status |
| --- | --- | --- |
| [Archive catalogue](../archive/README.md) | Cross-project | Historical records |
| [Wire-protocol evaluation](../archive/WIRE_PROTOCOL_EVALUATION.md) | API/BE/FE/SEC/OBS | Archived · [ADR-0161](../adr/0161-rest-json-over-http-stays-the-wire-format.md) · REQ-API-011 · three measurements open |
| [Erkul loadout import proposal](../archive/ERKUL_LOADOUT_IMPORT_PLAN.md) | HANGAR | Archived · never built · [current loadout spec](hangar-loadouts.md) |
| [Kartellbank implementation plan](../archive/BANK_PLAN.md) | BANK | Archived · [current bank spec](bank.md) |
| [Refinery screenshot import plan](../archive/REFINERY_SCREENSHOT_IMPORT_PLAN.md) | REFINERY | Archived · [current import spec](refinery-screenshot-import.md) |
| [SC Wiki and UEX catalogue sync plan](../archive/SC_WIKI_SYNC_PLAN.md) | DATA | Archived · R1–R6 shipped |
| [Catalogue sync rollout](../archive/SC_WIKI_SYNC_DEPLOYMENT_RUNBOOK.md) | DATA | Archived · rollout complete |
| [Catalogue sync R9 cleanup](../archive/SC_WIKI_SYNC_DESTRUCTIVE_ROADMAP.md) | DATA | Archived · R9 executed |
| [Catalogue sync implementation brief](../archive/SC_WIKI_SYNC_AGENT_PROMPT.md) | DATA | Archived · referenced by `V106MigrationTest` |
| [SC Extractor design](../archive/DESIGN_SC_EXTRACTOR.md) | REFINERY | Archived · extractor discontinued |
| [Keycloak realm hardening](../archive/KEYCLOAK_HARDENING_RUNBOOK.md) | AUTH/SEC | Archived · status at cutover · [ADR-0159](../adr/0159-the-basetool-has-no-anonymous-or-guest-surface.md) |
| [TypeScript migration plan](../archive/TYPESCRIPT_MIGRATION_PLAN.md) | FE/UI | Archived · [current frontend spec](frontend-ajax-mutations.md) |
| [Domain modularisation plan](../archive/DOMAIN_MODULARISATION_PLAN.md) · [appendices](../archive/modularisation/) | BE/FE/API/SEC | Archived · [current boundaries](module-boundaries.md) · phase 0 [#2350](https://github.com/krt-profit/basetool/issues/2350)–[#2353](https://github.com/krt-profit/basetool/issues/2353) |

## Conventions

### 1. Living vs. historical

Every spec / plan document declares its lifecycle in a header block so a reader (human or
AI) instantly knows whether it is *current truth* or a *frozen artifact*:

```markdown
> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-06-06.
```

or

```markdown
> **Doc type:** Historical plan — frozen after implementation.
> Current behaviour: see <link to the living spec or the code>. Do not edit to track new changes.
```

A **living spec** is updated in the same PR that changes the behaviour it describes. A
**historical plan** (e.g. a `*_PLAN.md` written before a feature existed) is frozen once
shipped: it keeps its value as the record of intent, but must point at the living truth so
nobody mistakes a stale plan for the current contract. Once finished, a plan (or an executed
one-time runbook) moves to [`docs/archive/`](../archive/README.md) with an **Archived** banner — which
is where `SPEZIALKOMMANDO_PLAN.md` went once the org-unit feature was live. Registry rows for such
documents carry the type **Historical — archived**.

### 2. Requirement IDs (traceability anchors)

Give load-bearing requirements a stable ID so they can be referenced from issues, PRs, and
tests — in both directions:

```
REQ-<AREA>-<NNN>     e.g. REQ-MOD-002, REQ-SEC-088
```

`<AREA>` is drawn from the same vocabulary as the issue "Affected Area" and the labels:
`AUTH`, `SEC`, `ORG`, `ORDERS`, `INV`, `MISSION`, `REFINERY`, `HANGAR`, `BANK`,
`ADMIN`, `UEX`, `UI`, `BE`, `FE`, `I18N`, `DATA`, `OPS`, `OBS`, `API`, `NOTIF`, `INGEST`,
`AUDIT`, `ROLE`, `MARKET`, `XCH` (the external client exchange), `BXCH` (the Kartellbank on the exchange), `OXCH` (job orders on the exchange), `SUP` (Bedarf & Spenden), `PUR` (Ankauf), `MOD` (backend module boundaries), `P4K` (the P4K catalogue import), `PATCH` (the patch change), `REP` (the members' faction reputation), `TRADE` (trade routes), `TXCH` (trade routes on the exchange), `MAP` (the starmap), `LOADOUT` (loadouts of hangar ships), `LCALC` (the loadout calculator), `LXCH` (loadouts on the exchange). Numbers are never reused, even
after a requirement is removed — mark it superseded instead: keep the heading, suffix it with
`*(superseded)*` and open the body with a dated callout naming what replaced it (the convention
`security-and-access.md` uses for REQ-SEC-018 / REQ-SEC-021). `REQ-APP-*` (e.g. `REQ-APP-SYNC-*`)
is the retired Android app's namespace and lives in the `basetool-android` repository, not here.

Name the requirement in the test's documentation. For example, searching the repository for
`REQ-MOD-002` finds the module-boundary requirement and `DomainMapTest`. Use the same ID in
related issues and pull requests so readers can find them on GitHub.

#### Renumbered ids (2026-09-22)

Each id below had come to name two different requirements in two specs. On 2026-09-22 they were
renumbered once, on the owner's decision: the side with more references kept the number, the other
got the next free id of its area, and every reference in code, tests, specs, and ADRs was rewritten. `CHANGELOG.md`, `docs/archive/` and the Flyway migrations are historical and
keep the old ids — read them with this table.

| Old id | Kept by | New id | For |
| --- | --- | --- | --- |
| `REQ-DATA-006` | `discord-integration.md` (Discord account link) | `REQ-DATA-017` | covering indexes (`data-persistence.md`) |
| `REQ-DATA-008` | `data-persistence.md` (user-deletion FK handling) | `REQ-DATA-018` | Discord guild nickname (`discord-integration.md`) |
| `REQ-INV-001` | `inventory-lager.md` (append-only entries) | `REQ-INV-042` | SCU amounts (`inv-material-quantities.md`) |
| `REQ-INV-002` | `inventory-lager.md` (group-on-read) | `REQ-INV-043` | PIECE amounts (`inv-material-quantities.md`) |
| `REQ-INV-003` | `inv-material-quantities.md` (server-side enforcement) | `REQ-INV-044` | actions operate per entry (`inventory-lager.md`) |
| `REQ-INV-004` | `inventory-lager.md` (org-unit reconcile) | `REQ-INV-045` | personal-inventory quantity (`whole-number-amounts.md`) |
| `REQ-INV-006` | `blueprint-import-name-matching.md` (normalized-name match) | `REQ-INV-046` | "Mein Lager" personal filters (`inventory-lager.md`) |
| `REQ-INV-007` | `inventory-lager.md` (personal-marker rebooking) | `REQ-INV-047` | curated `output_name` correction (`blueprint-import-name-matching.md`) |
| `REQ-INV-019` | `blueprint-import-name-matching.md` (structural tag match) | `REQ-INV-048` | craftability (`personal-inventory-blueprints.md`) |
| `REQ-INV-021` | `blueprint-import-name-matching.md` (localised aliases) | `REQ-INV-049` | import preview (`personal-inventory-blueprints.md`) |
| `REQ-MISSION-012` | `mission-next-banner.md` (home tile grid) | `REQ-MISSION-019` | mission goals (`mission-detail-tabs.md`) |
| `REQ-ORG-010` | `org-chart.md` (descriptive, ADMIN-edited chart) | `REQ-ORG-024` | active-context surfacing (`org-unit-tenancy.md`) |
| `REQ-ORG-011` | `org-unit-tenancy.md` (owner retains see/edit) | `REQ-ORG-025` | Kommandoleiter (`org-chart.md`) |
| `REQ-ORG-018` | `org-unit-tenancy.md` (mission owning-OrgUnit reassignment) | `REQ-ORG-026` | multi-Bereich chart (`org-chart.md`) |
| `REQ-ORG-021` | `org-unit-tenancy.md` (Grand Admiral, moved from the retired `org-chart.md`) | `REQ-ORG-027` | participant escape (`org-unit-tenancy.md`) |
| `REQ-REFINERY-019` | `refinery-orders-overview.md` (list pagination) | `REQ-REFINERY-021` | SC Extractor release link (`refinery-screenshot-import.md`) |
| `REQ-SEC-019` | `discord-integration.md` (Discord-link indicator) | `REQ-SEC-065` | mission finance-entry writes (`security-and-access.md`) |
| `REQ-UI-010` | `materials-overview-grouping.md` (category grouping toggle) | `REQ-UI-022` | action-button icons (`ui-design-system.md`) |

> **Next free ID per area.** Search the specs on current `main` and the open pull requests for
> allocations in that area. Take the next number above the highest allocated ID, including retired
> IDs. `REQ-ORG-022` stays unused. The `PROMO` namespace is retired (ADR-0330).

### 3. Acceptance criteria are the testable contract

Write acceptance criteria as checkable statements (Given/When/Then maps onto the project's
test convention). "Done" means each criterion is a green test, not an opinion. Link the
spec to the test class that enforces it.

### 4. The traceability chain

```
Spec (docs/specs, REQ-ID, acceptance criteria)
  └─ Epic issue ──┬─ Phase issue        (references the REQ-ID)
                  │     └─ PR            ("Closes #NNN", links the spec)
                  │           ├─ Commit (Conventional Commits)
                  │           └─ Test   (references the REQ-ID)
                  │
                  └─ Milestone           (which release shipped it)
                        └─ CHANGELOG     (the user-visible realisation)
```

## Adding a new spec

1. Copy [`TEMPLATE.md`](TEMPLATE.md) to `docs/specs/<area>-<short-name>.md`.
2. Fill in the header block, the requirements (with `REQ-<AREA>-<NNN>` ids), and the
   acceptance criteria.
3. Link the spec in its subject group with its owner area and lifecycle. Keep decisions, exceptions,
   acceptance criteria and implementation history in the linked document.
4. Open it as a PR — a spec change is reviewed like a code change.
5. When you implement it, reference the REQ-ids from the issue, the PR, and the tests.
