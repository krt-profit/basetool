# Archive — implemented plans and executed one-time runbooks

This folder collects the documents whose work is **done**: plans that have shipped, and runbooks
that were written to be carried out **once** (a rollout, a migration, a cutover) and have been.
Each one is a frozen historical record. It is kept because it explains *why* something was built
the way it was, and because code, migrations, alert rules and scripts still cite it by name or by
section number, not because it describes the system today.

> [!important] Nothing in here is current
> The banners on archived documents and the README of each evidence collection point to the
> current sources. Start with the [specs](../specs/INDEX.md),
> the decisions in [`docs/adr/`](../adr/README.md), the architecture in
> [`docs/arc42/`](../arc42/README.md), and the living runbooks listed at the end of this page. A
> command in an archived runbook describes the host as it was then — several of them were written
> for the retired Docker/NPM host and do not work on the rootless Podman host.

## Rules for this folder

- **Archived documents are not edited to track new changes.** Only three kinds of edit are allowed:
  the Archived banner, fixing a link that moved, and removing something that must never be in the
  repository at all (a secret, personal data, a retired contact address, a private network or
  workstation detail, the open-item status of production's hardening).
- **A plan moves here in the PR that finishes it**, or as soon as it is found to be finished. So does
  a one-time runbook once it has been executed. It gets the Archived banner, an entry below, and
  every inbound link is re-pointed to `docs/archive/<NAME>.md` in the same change.
- **A procedure that is repeated in normal operations does not belong here**, even if it began life
  inside a rollout runbook. Move that part into a living document first, then archive the rest.
- The monitoring image-pin gate (`scripts/check-monitoring-image-pins.sh`) skips this folder: an
  archived runbook naming an old image tag is a record, not drift.

## Plans

| Document | What it planned | Outcome |
| --- | --- | --- |
| [`MULTI_SQUADRON_PLAN.md`](MULTI_SQUADRON_PLAN.md) | Several squadrons in one tool (German) | Shipped May 2026 (V80–V93); restored 2026-09-22 |
| [`SPEZIALKOMMANDO_PLAN.md`](SPEZIALKOMMANDO_PLAN.md) | Special commands as a second OrgUnit kind | Shipped May 2026 (R1–R9); restored 2026-09-22 |
| [`R8_DESTRUCTIVE_ROADMAP.md`](R8_DESTRUCTIVE_ROADMAP.md) | Dropping the legacy squadron columns and table | Executed 2026-05-23 (V100–V105); restored 2026-09-22 |
| [`SC_WIKI_SYNC_PLAN.md`](SC_WIKI_SYNC_PLAN.md) | The SC Wiki + UEX item sync | Shipped (R1–R9) |
| [`SC_WIKI_SYNC_AGENT_PROMPT.md`](SC_WIKI_SYNC_AGENT_PROMPT.md) | The implementation briefing for the sync | Shipped |
| [`SC_WIKI_SYNC_DESTRUCTIVE_ROADMAP.md`](SC_WIKI_SYNC_DESTRUCTIVE_ROADMAP.md) | Dropping the sync's legacy columns | Executed 2026-06-01 (V125) |
| [`SUPPLY_AND_PURCHASING_PLAN.md`](SUPPLY_AND_PURCHASING_PLAN.md) | Material supply (needs, donations) and purchasing (trade delegates, bank-paid deals) | Shipped 2026-10-14 (B1, S1 … S6; V284–V289; #2573) |
| [`REFINERY_SCREENSHOT_IMPORT_PLAN.md`](REFINERY_SCREENSHOT_IMPORT_PLAN.md) | Refinery orders from game screenshots | v1 shipped 2026-06-10 |
| [`BANK_PLAN.md`](BANK_PLAN.md) | The Kartellbank | Shipped 2026-06-13 (epic #556) |
| [`materialboerse_PLAN.md`](materialboerse_PLAN.md) | The Materialbörse | Shipped |
| [`DESIGN_ITEM_INVENTORY.md`](DESIGN_ITEM_INVENTORY.md) | Item stock beside material stock | Shipped |
| [`ANDROID_API_EXPOSURE_PLAN.md`](ANDROID_API_EXPOSURE_PLAN.md) | Exposing `/api/v1` to the Android app | Shipped 2026-08-21 |
| [`MEMBERS_ONLY_PLAN.md`](MEMBERS_ONLY_PLAN.md) | Removing every anonymous and guest access | Shipped 2026-09-06 |
| [`WIRE_PROTOCOL_EVALUATION.md`](WIRE_PROTOCOL_EVALUATION.md) | Whether to leave REST/JSON (an analysis) | Decided 2026-09-10 → ADR-0161 |
| [`domain-modularisation-audit-2026-09/`](domain-modularisation-audit-2026-09/README.md) | The raw evidence of the domain modularisation audit (reports, finding data, scripts) | Frozen 2026-10-01; the plan built from it is [`DOMAIN_MODULARISATION_PLAN.md`](DOMAIN_MODULARISATION_PLAN.md), itself frozen 2026-10-13 |
| [`DOMAIN_MODULARISATION_PLAN.md`](DOMAIN_MODULARISATION_PLAN.md) | The backend cut into domains (modular monolith) | Frozen 2026-10-13; P5-c and P5-d not implemented |
| [`modularisation/`](modularisation/) | The plan's appendices: evidence, previous audits, the REST API cut and its waves | All six waves merged October 2026 (#2475 … #2504); archived 2026-11-21 |
| [`audit-3267.md`](audit-3267.md) + [`audit-3267-review.md`](audit-3267-review.md) | The implementation record and review of the whole-codebase audit #3267 | Merged 2026-11-11 (#3325); archived 2026-11-21 |
| [`TYPESCRIPT_MIGRATION_PLAN.md`](TYPESCRIPT_MIGRATION_PLAN.md) | Type-checking the browser scripts, and a costed option to convert them to TypeScript | Checker done 2026-10-13 (every script under `checkJs` + `noImplicitAny`); ES modules came without a build step (ADR-0250); the conversion is not pursued |
| [`DESIGN_SC_EXTRACTOR.md`](DESIGN_SC_EXTRACTOR.md) | The binding design of the SC Extractor GUI (epic #439) | Implemented 2026-06-10; archived 2026-10-13 |
| [`design/`](design/README.md) | The offline design prototype of the SC Extractor GUI | Extractor discontinued; archived 2026-11-21 |
| [`PODMAN_MIGRATION_PLAN.md`](PODMAN_MIGRATION_PLAN.md) | Rootless Podman under Quadlet on a rebuilt host | Cut over 2026-09-22 |
| [`PODMAN_HOST_BOOTSTRAP.md`](PODMAN_HOST_BOOTSTRAP.md) | The host bootstrap, step by step | Superseded by the Ansible role (ADR-0188) |
| [`PODMAN_QUADLET_TRANSLATION.md`](PODMAN_QUADLET_TRANSLATION.md) | Translating Compose into Quadlet units | Superseded by `quadlet/` + `scripts/generate-quadlet.py` |
| [`ERKUL_LOADOUT_IMPORT_PLAN.md`](ERKUL_LOADOUT_IMPORT_PLAN.md) | Filling a hangar loadout from an Erkul share link | Never built; replaced 2026-12-22 by a plain link (ADR-0492) |

## One-time runbooks

| Document | What it carried out | Executed |
| --- | --- | --- |
| [Internal TLS and network cutovers](deployment-tls-network-cutovers.md) | Data-network isolation, Grafana upstream verification and per-service TLS | Production cutovers recorded September–October 2026; recurring maintenance is in the [deployment runbook](../deployment.md). |
| [Dependency sweeps](dependency-sweeps.md) | Reviewed and refused upgrade candidates | Decisions through November 2026; active conditions are in the [dependency reference](../dependency-pins.md). |
| [`SK_ROLLOUT_RUNBOOK.md`](SK_ROLLOUT_RUNBOOK.md) | The staged special-command rollout | May 2026; restored 2026-09-22 |
| [`SC_WIKI_SYNC_DEPLOYMENT_RUNBOOK.md`](SC_WIKI_SYNC_DEPLOYMENT_RUNBOOK.md) | Enabling the SC Wiki sync phase by phase | June 2026 |
| [`LIVESYNC_ROLLOUT_RUNBOOK.md`](LIVESYNC_ROLLOUT_RUNBOOK.md) | The Redis fan-out for live sync | Closed 2026-07-11 (epic #1102) |
| [`API_VHOST_ROLLOUT_RUNBOOK.md`](API_VHOST_ROLLOUT_RUNBOOK.md) | The public API vhost and its allow-list, phase by phase | Phases A–Y, 2026-08-21 → 2026-09-09 |
| [`MONITORING_ROLLOUT_RUNBOOK.md`](MONITORING_ROLLOUT_RUNBOOK.md) | The Prometheus/Grafana/Loki/Tempo stack | Closed 2026-08-28 (epics #936, #1041) |
| [`EDGE_CUTOVER_RUNBOOK.md`](EDGE_CUTOVER_RUNBOOK.md) | Nginx Proxy Manager → native nginx | 2026-09-12 |
| [`PODMAN_CUTOVER_RUNBOOK.md`](PODMAN_CUTOVER_RUNBOOK.md) | Docker host → rootless Podman host | 2026-09-22 |
| [`EXCHANGE_GO_LIVE_RUNBOOK.md`](EXCHANGE_GO_LIVE_RUNBOOK.md) | The External Client Exchange go-live, with the coupled Android and SC Extractor release | 2026-09-28 |
| [`RELEASE_1.11.0_PRODUCTION_RUNBOOK.md`](RELEASE_1.11.0_PRODUCTION_RUNBOOK.md) | The production rollout of v1.11.0 | 2026-09-25 |
| [`RELEASE_1.14.0_PRODUCTION_RUNBOOK.md`](RELEASE_1.14.0_PRODUCTION_RUNBOOK.md) | The production rollout of v1.14.0 | 2026-10 |
| [`RELEASE_1.17.0_PRODUCTION_RUNBOOK.md`](RELEASE_1.17.0_PRODUCTION_RUNBOOK.md) | The production rollout of v1.17.0, the internal-only backend (#2638) | 2026-10-17 |
| [`RELEASE_1.23.0_PRODUCTION_RUNBOOK.md`](RELEASE_1.23.0_PRODUCTION_RUNBOOK.md) | The production rollout of v1.23.0: roles in the Basetool, P4K catalogue version 2, bank and refinery orders on the exchange | 2026-11 |
| [`RELEASE_1.25.0_PRODUCTION_RUNBOOK.md`](RELEASE_1.25.0_PRODUCTION_RUNBOOK.md) | The production rollout of v1.25.0: the patch change, the ship origin, Grafana's Keycloak-only sign-in | 2026-11-15 |
| [`RELEASE_1.26.0_PRODUCTION_RUNBOOK.md`](RELEASE_1.26.0_PRODUCTION_RUNBOOK.md) | The rollout of v1.26.0 on both hosts: the Redis split and Rocky 10.3 with Podman 6 | 2026-11-18 |
| [`INGEST_KEYCLOAK_SETUP.md`](INGEST_KEYCLOAK_SETUP.md) | The Keycloak side of the ingest gateway, including onboarding an approved ingest client | Applied 2026-06 → 2026-09; archived 2026-10-13 |
| [`KEYCLOAK_HARDENING_RUNBOOK.md`](KEYCLOAK_HARDENING_RUNBOOK.md) | The twelve realm hardening steps (WP-K2) | Archived 2026-10-13; per-step state as of that date |
| [`OWNER_STEPS_2026-10.md`](OWNER_STEPS_2026-10.md) | The owner-only host and realm steps of October 2026 | Archived 2026-10-13 |
| [`OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md`](OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md) | The frontend as a confidential OAuth2 client (ADR-0001) | Production 2026-09-25; archived 2026-11-21 |
| [`REDIS_ACL_AND_SPLIT_ROLLOUT.md`](REDIS_ACL_AND_SPLIT_ROLLOUT.md) | One Redis ACL user per service (REQ-SEC-068), then the session store as its own instance (ADR-0388) | 2026-09-25 and 2026-11-18 (v1.26.0); archived 2026-11-21 |
| [`RELEASE_1.27.4_PRODUCTION_RUNBOOK.md`](RELEASE_1.27.4_PRODUCTION_RUNBOOK.md) | The upgrade from 1.27.3: database owner and runtime logins, the second factor in the token, the realm key rotation, the override candidates before `V463` | 2026-12-02 on both hosts; production received 1.27.5 |
| [`RELEASE_1.28.0_PRODUCTION_RUNBOOK.md`](RELEASE_1.28.0_PRODUCTION_RUNBOOK.md) | The rollout of v1.28.0 on both hosts (ADR-0439, #3962): mutual TLS 1.3 on P-384 for every internal connection, the edge in the host network with HTTP/3, haproxy removed | 2026-12-07 on both hosts; production runs with tracing off until #3970 |

The three documents marked *restored* had been deleted from the repository in May 2026. They were
brought back from git history on 2026-09-22 because some 40 Java sources and Flyway migrations
still cite them — and a Flyway migration's comment can never be edited, since its checksum is
recorded in every database it has run against.

## Living runbooks and plans (not archived)

These are still in use and stay in [`docs/`](../):

- [`deployment.md`](../deployment.md) — production deployment and operations
- [`backup.md`](../backup.md) — backup, restore and the restore drill
- [`postgres-major-upgrade.md`](../postgres-major-upgrade.md) — the PostgreSQL major upgrade
- [`keycloak/DISCORD_KEYCLOAK_SETUP.md`](../keycloak/DISCORD_KEYCLOAK_SETUP.md) — the Discord login,
  its verification and secret rotation
- [`privacy/data-breach-runbook.md`](../privacy/data-breach-runbook.md) — the GDPR breach procedure
