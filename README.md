# Profit Basetool

The Profit Basetool is the squadron-management web app for the
"[DAS KARTELL](https://das-kartell.org/)" organization in *Star Citizen*.
It provides a central platform for mission planning, hangar and inventory tracking,
refinery and material logistics, an organization bank, terminal data and member
administration — backed by single-sign-on via Keycloak and a clear role and
permission model.

This README is the developer overview: what the app does, how it is put together, and
how to build, run and test it. The binding detail lives in the docs linked below —
requirement specs (`REQ-<AREA>-NNN`), ADRs, the role matrix and the deployment
runbook. Individual features, plans and decisions are **not** re-documented here.

---

## Overview

### What the application provides

| Area | What members and staff can do | Details |
| --- | --- | --- |
| Missions and operations | Plan from reusable templates, manage participants, crews and procedures, group missions and settle payouts. | [Mission detail](docs/specs/mission-detail-tabs.md), [templates](docs/specs/mission-templates.md), [payouts](docs/specs/mission-payout-preference.md) |
| Job orders | Track material, item and aUEC orders in one queue. Coordinate requesting and responsible units, promises, partial deliveries and handovers. Money actions offer Kartellbank and Bank-free handling. | [Order lifecycle and access](docs/specs/orders-core.md), [contributions and corrections](docs/specs/orders-material-claims.md), [aUEC](docs/specs/orders-auec.md), [Bank handling](docs/specs/orders-auec-bank.md) |
| Hangar, Lager and refinery | Manage ships and loaners, personal and unit stock, reservations, minimum levels, refinery orders and material prices. Filter personal and unit blueprints by the category of the crafted item and check who can craft it. | [Ship selection and drafts](docs/specs/personal-hangar-overview.md#req-hangar-020--the-ship-dialogs-offer-only-manufacturers-that-make-an-offered-ship), [hangar and loaners](docs/specs/hangar-loaners.md), [warehouse](docs/specs/inventory-lager.md), [refinery](docs/specs/refinery-orders-overview.md), [blueprints](docs/specs/personal-inventory-blueprints.md) |
| Trade and supply | Offer or request materials and items, pledge donations against unit needs, and commission purchases through appointed delegates. | [Materialbörse](docs/specs/materialboerse.md), [Bedarf & Spenden](docs/specs/supply.md), [Ankauf](docs/specs/purchasing.md) |
| Starmap | Find the game's places in three views, by name, kind, equipment, commodity or item. See prices, shops and the own and unit stock at each place, measure the distance and flight time over up to ten points, follow a trade route or a running flight, and open a place from the pages that name it. The map uses generated graphics. Optional [private 3D surfaces](docs/adr/0531-private-starmap-media.md) remain disabled pending acceptance. | [Starmap](docs/specs/starmap.md) |
| Kartellbank | Manage accounts, grants, approvals and statements on an append-only double-entry ledger. Basetool bank roles and account grants govern staff access. | [Bank](docs/specs/bank.md), [role matrix](ROLES_AND_PERMISSIONS.md) |
| Loadouts | Plan up to ten loadouts per hangar ship and see the calculated damage, shields, power, cooling, cargo and travel values. Keep acquisition, crafting qualities and private notes, compare, share by code and take over. Missions and unit officers read the loadout that counts. | [Loadouts](docs/specs/hangar-loadouts.md), [calculator](docs/specs/loadout-calculator.md) |
| Catalogue and game patches | Review source evidence from P4K, UEX and SC Wiki. Expand a correction on an item, material, ship type or blueprint to see the raw value, source and reason. Game text appears in English. A patch change can move or reset affected holdings, faction standings and active loadouts and prompt members for a home location. | [Catalogue](docs/specs/p4k-catalogue.md), [patch changes](docs/specs/patch-change.md) |
| Organisation and personal workspace | Manage unit memberships and leadership, record in-game faction standings and see the standings of the unit's members and of members who share theirs with the whole Kartell, open a personalised dashboard, find accessible pages through quick search, and receive live updates and notifications. The UI defaults to German and also supports English. | [Ranks and permissions](docs/specs/role-model.md), [faction standings](docs/specs/member-reputation.md), [navigation and dashboards](docs/specs/ui-design-system.md), [notifications](docs/specs/notifications.md) |
| Accounts and privacy | Sign in through Keycloak, optionally via Discord. Members can export their data and request erasure. Administrators review requests, registrations and activity logs. | [Access](docs/specs/security-and-access.md), [audit](docs/specs/audit.md), [privacy records](docs/privacy/README.md) |
| Connected applications | Approved clients such as VerseKit exchange data through the ingest gateway with each member's consent. Members review connections and can undo supported changes. The page waits up to 80 seconds for a large undo. The SC Extractor is archived. The installable web app serves mobile users. | [Exchange guide](docs/exchange/README.md), [client onboarding](docs/exchange/onboarding.md), [approved clients](docs/legal/approved-clients.md) |

Basetool stores five application roles (`Admin`, `KRT Member`, `Bank Employee`, `Bank Management`, `Catalogue Curator`). Unit memberships, leadership and account grants govern access within each feature. Administrative access also requires a second factor. See the [permission matrix](ROLES_AND_PERMISSIONS.md) and [feature specifications](docs/specs/INDEX.md).

### High-level architecture

```
   Browser                                                 VerseKit
      │                                                  (approved exchange clients)
      │ HTTPS                                                         │ HTTPS, DPoP-bound tokens
      ▼                                                               ▼
┌─────────────────────────────────────────────────────────────────────────────────────────┐
│ edge — nginx: TLS 1.2/1.3, HTTP/1.1, 2 and 3, a vhost per name, rate limits, deny rules │
└─────┬─────────────────────────────────────────────────┬─────────────────┬───────────────┘
      │ profit-base.online                              │ ingest.         │ /auth
      ▼                                                 ▼                 ▼
┌─────────────┐   WebClient    ┌──────────────┐  relay   ┌──────────────┐  ┌─────────────┐
│  Frontend   │ ─── bearer ──► │   Backend    │ ◄─────── │    Ingest    │  │  Keycloak   │
│ (Thymeleaf) │                │ (REST, JPA)  │ internal │ exchange API │  │ OIDC · SPI  │
└─────────────┘                └──────┬───────┘          └──────────────┘  │ KRT theme   │
                                      │                                    └──────┬──────┘
                              ┌───────┴──────┐                                    │
                              ▼              ▼                                    ▼
                       ┌────────────┐  ┌────────────┐                      ┌─────────────┐
                       │ PostgreSQL │  │   Redis    │ ◄── frontend,        │ PostgreSQL  │
                       │ db-backend │  │            │     ingest           │ db-keycloak │
                       └────────────┘  └────────────┘                      └─────────────┘
```

The drawing shows the request path. Beside it, the frontend, backend and ingest reach Keycloak for the login, token validation and their own service tokens, and the backend alone uses the Keycloak Admin API. The building blocks are described in [arc42 §5](docs/arc42/05-building-block-view.md), and their deployment in [§7](docs/arc42/07-deployment-view.md).

- **Edge** — the rootless nginx `edge` runs in the host's network namespace; the kernel redirects ports 80 and 443 to its unprivileged listeners, and an nftables egress limit lets it reach only its upstreams' loopback ports (ADR-0439). nginx terminates TLS 1.2 and 1.3 for `profit-base.online` (with Keycloak under `/auth`), `ingest.` and `grafana.profit-base.online`, serves HTTP/1.1, HTTP/2 and HTTP/3, and applies per-vhost rate limits and deny-by-default rules. Behind it, every internal connection is mutual TLS 1.3 with per-service P-384 certificates. There is no `api.` vhost: the backend is internal-only (ADR-0268). An `acme` (lego) container renews the certificates.
- **Frontend** — the Thymeleaf-rendered UI. It calls the backend via a centrally-configured, Resilience4j-wrapped WebClient with the member's bearer token and keeps its sessions in Redis. Live updates reach the browser over `/ws/sync` and an SSE stream. No business logic of its own, and no direct database or Keycloak Admin API access.
- **Backend** — REST API only (`/api/v1/...`), Spring Boot on Java 27, JPA / Flyway / PostgreSQL. It never serves HTML and is the only component with the domain database. It fetches game data from [UEX](https://uexcorp.space/) and the Star Citizen wiki, and scmdb's list of corrections to it. The frontend, ingest gateway and Keycloak SPI reach it over internal networks. The edge exposes no backend vhost (ADR-0268). The ingest gateway is the system's single public API entry point. The existing admin module owns the shared transfer-fee parser and immutable rate snapshots ([ADR-0358](docs/adr/0358-one-configured-transfer-fee-policy-serves-bank-and-orders.md)); Bank keeps its own payer and fee-mode rules.
- **Ingest** — the internet-facing gateway for approved client software. The exchange API `/exchange/v1/**` offers reads, writes and drafts ([`docs/specs/external-exchange.md`](docs/specs/external-exchange.md)). The extractor's former `/v1` routes were removed on 2026-09-28. The gateway owns no database. It relays token-authenticated requests to the backend over the internal network under its own service identity, so no client ever reaches the backend itself. **Restricted interface:** only client software explicitly approved by the basetool developer (@greluc) may use it. This is enforced technically through the client registry at the gateway (`REQ-XCH-002/-003`) and binds users through section 4 of the Terms of Use (`REQ-SEC-027`, [`docs/specs/security-and-access.md`](docs/specs/security-and-access.md)). The [approved-client list](docs/legal/approved-clients.md) records each client's permitted capabilities. The member authorises the requested permissions and can use only the data and actions their unit or bank access allows.
- **Keycloak** — the OAuth2 / OIDC identity provider, with its own PostgreSQL, the KRT theme and a `keycloak-spi` provider JAR. The SPI provides the Discord login and its guild/role gate with the public `basetool-notice` page that shows a denial, the `basetool-exchange` admin extension that ends one client inside shared sessions (ADR-0226), and the `krt-freemarker` login forms that show the device code on the consent page (ADR-0228). Exchange clients sign in with the device grant, per-capability consent and DPoP-bound tokens.
- **Redis** — Spring Session store (sessions survive frontend restarts), the live-sync and notification pub/sub, the ingest handoffs, the exchange registry mirror and the gateway's byte-bounded exchange partition (ADR-0221). The two stores have separate networks (ADR-0388). The frontend alone uses `redis-session` for sessions, short-lived order money drafts and opened change sets pending confirmation. The frontend, backend and ingest use `redis-shared` for the other data. Every service has its own ACL user on each instance it reaches.
- **Monitoring** — Prometheus, Alertmanager, Loki, Tempo, Grafana (the only monitoring component with a public route) and the blackbox and data-store exporters, plus Alloy and node-exporter as host services ([`monitoring/`](monitoring/)).
- **Runtime** — production runs every container as rootless Podman under Quadlet units on a single host ([`quadlet/`](quadlet/)), pulling signed images promoted from GitHub Container Registry. Local development and the test stacks use Docker Compose.

The tenant unit is the **OrgUnit** — a Staffel (`SQUADRON`), Spezialkommando (`SPECIAL_COMMAND`), Bereich (`BEREICH`) or Organisationsleitung (`ORGANISATIONSLEITUNG`), the latter two stacked above the Staffeln/SKs. Staffel-scoped aggregates (Mission, Operation, Ship, InventoryItem, RefineryOrder) carry an `owning_org_unit_id` (nullable for deliberate *ownerless* rows). New ownership assignments require an active unit. Existing rows in a deactivated unit can still be edited or moved to an active unit by callers with the corresponding permissions. Mission templates always have an explicit owning unit. Job orders distinguish the processing unit (`responsible_org_unit_id`) from the requesting unit (`requesting_org_unit_id`). Eligible Profit members and people or units involved in an order can read it. Write permissions depend on the action and the caller’s involvement. See [order access](docs/specs/orders-core.md#req-orders-052--permitted-readers-see-the-complete-order) and the [per-aggregate scope model](docs/specs/org-unit-tenancy.md).

---

## Documentation

Use the German wiki for member instructions, the role matrix for access questions and the
specification index to find a feature's contract and acceptance criteria.

| Document | Purpose |
|:---|:---|
| [CHANGELOG.md](CHANGELOG.md) | Release notes and every user-visible change; unreleased entries wait as fragments in [`changelog.d/`](changelog.d/README.md). |
| [CONTRIBUTING.md](CONTRIBUTING.md) / [CLA.md](CLA.md) / [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) | Contribution workflow and style guide, Contributor License Agreement, community standards. |
| [.github/SECURITY.md](.github/SECURITY.md) | Security policy, supported versions, release verification (Cosign, SLSA provenance, GitHub attestations, SBOM). |
| [.github/CODEOWNERS](.github/CODEOWNERS) | Review routing — who is auto-requested on a PR, and which surfaces count as high-risk. Grants no permissions. |
| [ROLES_AND_PERMISSIONS.md](ROLES_AND_PERMISSIONS.md) | The full role and permission matrix, and the public pages and technical endpoints. |
| [Exchange API documentation](https://krt-profit.github.io/basetool/) | Developer documentation for approved third-party clients, published on GitHub Pages from [`docs/exchange/`](docs/exchange/README.md): quick start, authentication (device grant, DPoP), formats, errors, the sync guide, the local sandbox, the rendered OpenAPI reference and the schemas. English only. |
| [docs/specs/INDEX.md](docs/specs/INDEX.md) | Registry of the binding requirement specs (`REQ-<AREA>-NNN`) — security, tenancy, persistence, API, observability, UI and the per-feature specs. |
| [docs/privacy/README.md](docs/privacy/README.md) | The data-protection records: processing activities (Art. 30), technical and organisational measures (Art. 32), processors (Art. 28), the data-subject-request procedure (Art. 12–21), the breach runbook (Art. 33) and the DPIA threshold assessment (Art. 35). |
| [docs/arc42/README.md](docs/arc42/README.md) | Architecture documentation along the arc42 template — context, building blocks, runtime, deployment (as of **after the Podman cutover**), cross-cutting concepts, quality and known debt. |
| [docs/adr/README.md](docs/adr/README.md) | Architecture Decision Records. |
| [docs/archive/README.md](docs/archive/README.md) | Implemented plans and executed one-time runbooks, frozen as historical records (the Podman cutover, the multi-squadron and members-only rollouts, …). Not current procedure. |
| [docs/ci-verification.md](docs/ci-verification.md) | Supply chain monitoring and release verification. |
| [docs/ci-policy-monitor.md](docs/ci-policy-monitor.md) | Repository protections, evidence freshness and operational alerts. |
| [docs/deployment.md](docs/deployment.md) | Production deployment runbook — host bootstrap, releases, rollback, troubleshooting. |
| [backend/.../db/migration/README.md](backend/src/main/resources/db/migration/README.md) | Flyway migration conventions. |
| [docs/e2e-test/README.md](docs/e2e-test/README.md) | End-to-end test use cases, one per functional flow. |
| [AGENTS.md](AGENTS.md) | Instructions for AI coding agents (Claude Code, Codex, …) — build/run/test, architectural invariants, conventions; the full rules are in `docs/agents/`, linked from the applicable instruction file. |
| [.claude/skills/das-kartell-design/README.md](.claude/skills/das-kartell-design/README.md) | The DAS KARTELL design system (source of truth for colors, typography, components); a submodule of [`krt-profit/design-system`](https://github.com/krt-profit/design-system). |
| [Profit Basetool Wiki](https://github.com/krt-profit/basetool/wiki) | German end-user handbook, one page per feature area. |

For signed-in users, the shared footer links to the Basetool changelog and discussion thread in the DAS KARTELL forum.
On phones with the tab bar, those links are at the end of the menu.

---

## Development & testing

### Prerequisites

- [Java 27](https://adoptium.net/) — required for local Gradle builds.
- [Docker](https://www.docker.com/) and Docker Compose — for the dependency stack and the dev/test stacks.
- Access to a Keycloak server — the Docker Compose stack ships one.
- [gitleaks](https://github.com/gitleaks/gitleaks) on `PATH` — required to push: the `pre-push` hook scans every pushed commit with it (REQ-SEC-094).

Use the Gradle 9 wrapper (`./gradlew` or `.\gradlew.bat` on Windows) for builds and tests.
Dependency versions live in [the catalog](gradle/libs.versions.toml). For dependency updates,
verification and configuration-cache checks, see [the build guide](docs/agents/build.md).

### Local development (apps from Gradle)

Run each application in its own terminal. Set up a dedicated local Keycloak realm and throwaway
database, Redis and TLS credentials first. For a seeded checkout that handles this setup for you,
use the [local test stack](#running-the-local-test-stack).

```bash
# 1. Start dependencies after preparing .env.test and realm-export.json as described below.
docker compose -p basetool-smoke-01 --env-file .env.test -f docker-compose.yml \
    --profile dev up -d db-backend-dev db-keycloak-dev keycloak-dev redis-session-dev redis-shared-dev

# 2. Run the backend (dev profile, HTTPS) — https://localhost:11261
./gradlew :backend:bootRun

# 3. Run the frontend (dev profile, HTTPS) — https://localhost:18081
./gradlew :frontend:bootRun

# 4. Run ingest for Exchange development — https://localhost:11262
./gradlew :ingest:bootRun
```

Compose publishes the frontend on `18081`, backend on `11261`, ingest on `11262`, Keycloak on
`18080`, the two databases on `15432` and `15433`, and shared/session Redis on `6379`/`6380`.

Keycloak runs the project's own image `ghcr.io/krt-profit/basetool-keycloak` (ADR-0443), whose
package needs a GHCR login with read access. Without one, add `-f docker-compose.build.yml` after
`docker-compose.yml` and `--build` to step 1: Compose then builds the image from
`docker/keycloak-server/Dockerfile` as `:local`.

A host JVM needs its own environment. Point `KEYCLOAK_ISSUER_URI` at the issuer advertised by
the local realm (`http://localhost:18080/auth/realms/basetool` with the dependency command and `.env.test` below).
For the backend, set `KEYCLOAK_ADMIN_URL=http://localhost:18080/auth`. Set each JVM's
`SERVER_SSL_KEY_STORE` to a `file:` URL for its [throwaway keystore](docker/test-tls/README.md)
and `SERVER_SSL_KEY_STORE_PASSWORD` to that keystore's password. For backend `bootRun`,
set `SPRING_DATASOURCE_URL` to
`jdbc:postgresql://localhost:15432/<database>` and supply the local schema owner's username
and password as `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` for Flyway.
Set `KEYCLOAK_ADMIN_CLIENT_SECRET` to the local realm's `backend-service` secret.
Backend and ingest use the shared Redis password as `REDIS_PASSWORD`. The frontend needs
`BACKEND_URL=https://localhost:11261`, the session password as `REDIS_PASSWORD` and the shared
password as `REDIS_SHARED_PASSWORD`. A confidential frontend client also needs its realm's
`KEYCLOAK_FRONTEND_CLIENT_SECRET`. Set `FRONTEND_URL=https://localhost:18081` for ingest links.
The backend serves `/v3/api-docs` to admins in dev/test. Ingest
publishes the [Exchange contract](docs/exchange/README.md) in every profile.

### Full stack via Docker Compose

The [local test stack](#running-the-local-test-stack) supports both a seeded build of this checkout (`:frontend:previewStackUp`) and a manual smoke check with the published images. For a manual build, use the same test project, throwaway files and Compose command as the smoke check, add `-f docker-compose.build.yml` after the test overlay, set `BASETOOL_VERSION=local` in `.env.test` and use `up -d --build`.

For developing an Exchange API client, the **local sandbox** provides a dedicated Compose stack with a provisioned realm, a test client, synthetic members and seed data in one command (`scripts/sandbox.sh up` / `scripts/sandbox.ps1 up`, `reset`, `down`) — see [Local sandbox](https://krt-profit.github.io/basetool/sandbox) in the [Exchange API documentation](https://krt-profit.github.io/basetool/) (source: [`docs/exchange/sandbox.md`](docs/exchange/sandbox.md)).

### Tests

Tests force `spring.profiles.active=test`, so no test class repeats it with `@ActiveProfiles("test")` (REQ-OPS-039). Test classes reuse an existing context configuration — a plain `@SpringBootTest` or, in the backend, `@LeafServiceMockTest` — and `TestContextBudgetTest` holds each application to a budget of distinct Spring contexts (REQ-OPS-041). Both `Test` and `BootRun` set `--enable-native-access=ALL-UNNAMED`; `Test` additionally attaches the Mockito agent.

```bash
./gradlew test                                              # all modules' standard test tasks
./gradlew :backend:test                                     # backend only
./gradlew :frontend:test                                    # frontend only (produces a JaCoCo report)
./gradlew :backend:test --tests "FullyQualifiedClassName"   # single test class
./gradlew :backend:test --tests "ClassName.methodName"      # single test method
```

ArchUnit rules in each module's `ArchitectureTest.java` (`backend`, `frontend`, `ingest`) enforce architectural invariants (no `SecurityContextHolder` outside the auth-helper service, every `@RestController` carries at least one `@PreAuthorize`, controllers never return JPA entities, the frontend never depends on Spring Data JPA). A violation fails `./gradlew test`.

### Linting, static analysis and SBOM

```bash
./gradlew check                                             # full sweep: Checkstyle + SpotBugs + tests + Spotless
./gradlew :backend:checkstyleMain :backend:spotbugsMain     # backend lint only
./gradlew spotlessApply                                     # run every formatter (Java, Kotlin, JSON, Python, shell, CSS/JS) — before every push
./gradlew :backend:cyclonedxBom :frontend:cyclonedxBom      # SBOM on demand into <module>/docs/
./gradlew :ingest:cyclonedxBom :keycloak-spi:cyclonedxBom   # the other two shipped modules (REQ-OPS-025); each self-verifies
./gradlew :backend:licensee                                 # third-party licence gate (runs in check, ADR-0197)
```

The four checked-in JSON/XML SBOM pairs describe the release version recorded in their metadata. Dependencies on the working branch can already differ. For an inventory of this checkout, run the four `cyclonedxBom` tasks above. Each verifies the generated inventory against its resolved runtime classpath. See the [release preparation workflow](.github/workflows/release-prepare.yml). Each immutable release retains [signed evidence for offline verification](docs/release-evidence.md).

Checkstyle runs with `maxWarnings = 0` and Spotless is wired into `check` — any unformatted file or new Checkstyle warning fails CI. `spotlessApply` and `spotlessCheck` run every formatter of the repository: google-java-format, ktfmt and Gson through Spotless, Ruff for Python and shfmt for shell scripts as verified release binaries, and Prettier for the CSS/JS (REQ-OPS-058, ADR-0390). Turn on the push gate once per clone with `git config core.hooksPath .githooks`: its `pre-push` hook refuses a push while `spotlessCheck` fails. The frontend additionally runs strict asset gates in `check` that no formatter covers — Stylelint (`:frontend:lintCss`, `:frontend:lintCssInline`), ESLint (`:frontend:lintJs`, `:frontend:lintProbeJs`) and HTMLHint (`:frontend:lintHtml`); run `spotlessApply` **and** those before pushing changes under `src/main/resources/static/**` or `templates/**`. The task list and the auto-fix recipe are in the [`lint-gate`](.claude/skills/lint-gate/SKILL.md) skill.

The frontend's browser scripts are also statically type-checked by `:frontend:typecheckJs` (strict, in `check`). TypeScript runs there as a **checker only** — `tsc --noEmit`, no compilation, no bundle, no renamed files; the sources stay JavaScript, every script is checked (`checkJs`, `noImplicitAny`), and a ratchet (`frontend/typecheck-ratchet.json`, `:frontend:testTypecheckRatchet`) keeps it that way. Backend DTO types are generated from `backend/src/main/resources/api/openapi.json` by `:frontend:generateApiTypes` on every build and are never committed, so the frontend's view of a DTO cannot drift from the published contract. See [ADR-0125](docs/adr/0125-typed-javascript-via-checkjs-not-typescript.md), REQ-FE-018, and the archived [`TYPESCRIPT_MIGRATION_PLAN.md`](docs/archive/TYPESCRIPT_MIGRATION_PLAN.md) for why the sources are not converted to TypeScript.

### End-to-end (E2E) tests

Playwright-Java drives the real frontend through a browser. The suite lives in the `frontend` module's `e2e` source set and is **not** wired into `check` (it needs Docker and a downloaded browser).

```bash
./gradlew :frontend:e2eTest                              # full destructive flows (@Tag("e2e"))
./gradlew :frontend:smokeTest                            # non-destructive page-load checks (@Tag("smoke"))
./gradlew :frontend:e2eTest -Pe2e.browser=firefox        # engine: chromium (default), firefox, webkit
```

By default the suite builds the app images, brings up an ephemeral stack with throwaway credentials, seeds the minimal data, runs and tears down. Set `E2E_BASE_URL` to target an already-running disposable test deployment. CI runs a Chromium/Firefox/WebKit matrix — see [`e2e.yml`](.github/workflows/e2e.yml) and the per-flow use cases under [`docs/e2e-test/`](docs/e2e-test/README.md). There the images are built once per run and loaded into every matrix cell (`-Pe2e.prebuilt=true` boots them with `--no-build`), and `-Pe2e.browser` makes `playwrightInstall` fetch only that engine. Each cell runs as two shard jobs with their own stacks; `-Pe2e.shard=<index>/<total>` runs one shard of the classes locally too (REQ-OPS-066).

---

## Deployment

For signing and publication on GitHub Actions, see the
[runner egress policy, trial procedure and rollback](docs/ci-egress.md).

> [!IMPORTANT]
> **Never ship placeholder credentials into production.** Generate strong values
> (`openssl rand -base64 32`) for every secret and rotate them before the first
> deployment — the Keycloak bootstrap admin in particular is the realm-master account.

For a regular deployment, copy [`.env.example`](.env.example) to the environment file for that deployment and replace every `CHANGE_ME`. For local Compose, use `.env` in the project root or pass the filename with `--env-file`. Required `${VAR:?...}` values are checked during interpolation. The production host keeps it at `/etc/basetool/basetool.env`, and the deployer renders it into one closed allow-list env file per service (`scripts/render-env-d.py`, from the `quadlet/env.d/*.env.tmpl` templates), refusing the same missing variables. The essential keys:

```env
POSTGRES_USER / POSTGRES_PASSWORD            # backend DB superuser (administration only)
BACKEND_DB_USER / BACKEND_DB_PASSWORD        # backend schema owner: only the one-shot backend-migrate step logs in with it
BACKEND_DB_APP_USER / BACKEND_DB_APP_PASSWORD  # backend's runtime DB login: reads and writes rows, owns nothing
KC_POSTGRES_USER / KC_POSTGRES_PASSWORD      # Keycloak DB superuser (administration only)
KEYCLOAK_DB_USER / KEYCLOAK_DB_PASSWORD      # Keycloak's own DB login, a non-superuser owner role
KC_BOOTSTRAP_ADMIN_USERNAME / KC_BOOTSTRAP_ADMIN_PASSWORD  # Keycloak master-realm bootstrap admin
KEYCLOAK_ADMIN_CLIENT_SECRET                 # backend → Keycloak admin API
KEYCLOAK_FRONTEND_CLIENT_SECRET              # optional: set = the frontend logs in as a confidential client (ADR-0001)
SERVER_SSL_KEY_STORE_PASSWORD                # PKCS12 keystore password
BASETOOL_KEYSTORE_HOST_PATH                       # host path of keystore.p12 (bind-mounted read-only)
REDIS_SESSION_PASSWORD                       # Redis session store (admin)
REDIS_PASSWORD                               # shared Redis (admin)
ACME_EMAIL                                   # Let's Encrypt contact address when ACME_HOSTS is set
EDGE_HOST_FRONTEND                           # the three vhost names the edge serves — no defaults,
EDGE_HOST_INGEST                             # the edge refuses to start without them
EDGE_HOST_GRAFANA
ACME_HOSTS                                   # hosts acme obtains a certificate for; EMPTY = none
```

The optional SMTP channel sends registration notices and decisions. Discord login has its own
[Keycloak setup](docs/keycloak/DISCORD_KEYCLOAK_SETUP.md). The ingest gateway serves approved
clients on its configured vhost and forwards requests over the internal network.
See [Exchange onboarding](docs/exchange/onboarding.md) and [realm configuration](docs/keycloak/README.md).

**CI permissions.** The [CI runbook](docs/ci-trust.md) describes the restricted maintenance
identity and the separate release tag authority.

**Production runtime.** Production runs on a single Rocky Linux 10 host as **rootless Podman + Quadlet** units: every container is a systemd user unit of an unprivileged service account, generated from the compose files by [`scripts/generate-quadlet.py`](scripts/generate-quadlet.py) into [`quadlet/`](quadlet/) and shipped in the config bundle. The host itself is bootstrapped by the Ansible role under [`ansible/`](ansible/README.md); the internet-facing edge is the nginx container under [`docker/edge/`](docker/edge/). The Compose files stay the source of those units and remain the way local, test and E2E stacks run.

**Provisioning.** [Ansible](ansible/README.md) runs syntax checks offline and requires a
signed controller digest for provisioning.

**Runtime bases.** The [base-image workflow](docs/runtime-bases.md) refreshes and verifies the Alpine JRE and UBI Micro root independently. A reviewed pin PR selects the pair for application builds.

**Production release loop.** Hosts do not build images. [`release-images.yml`](.github/workflows/release-images.yml) builds, scans, signs (Cosign) and pushes the backend/frontend/ingest and Keycloak images, the `keycloak-spi` provider bundle and a `basetool-config` bundle to GHCR. A separate signing job covers all six [verified indexes](docs/deployment.md#release-index-verification) before release tagging. [`promote.yml`](.github/workflows/promote.yml) re-tags a verified digest as `:stable` (and [`promote-testing.yml`](.github/workflows/promote-testing.yml) as `:testing`); the host's `basetool-deploy.timer` polls `:stable` every five minutes and `scripts/deploy.sh` applies new digests with health-check-gated rollback. While an upstream cycles, the edge serves a branded maintenance page. The full runbook — including manual rollback, backups & disaster recovery, and the admin-only monitoring stack — is in [**docs/deployment.md**](docs/deployment.md), with the deployment view in [arc42 §7](docs/arc42/README.md) and binding requirements under [`docs/specs/`](docs/specs/INDEX.md).

**The Keycloak realm is not delivered.** It lives in each host's database, so a new host's realm — or a testing realm that has fallen behind — is brought to production's shape (the Basetool's clients, audience scopes, service-account roles, token settings) by [`scripts/provision-keycloak-realm.py`](scripts/provision-keycloak-realm.py): dry run by default. Review its proposed changes, including withheld scopes, client-level mappers and the retired Android client. See [Provision a realm](docs/keycloak/README.md#provision-a-realm) for the managed objects and procedure.

For Keycloak 26.8.2, the provisioner assigns the built-in `kc-admin-api` scope to `backend-service`;
its tokens need both the Admin API audience and scope for user synchronization and connected-app
disconnects. With `--seed-client` the testing-only `basetool-seed` client gets the same scope, which
the briefing seed creates its accounts with. See [the service-account contract](docs/keycloak/README.md#backend-service-service-account-roles-admin-api).

### Running the local test stack

For a signed-in browser, run `./gradlew :frontend:previewStackUp`. It builds this checkout,
starts Compose under a checkout-specific project, loads the synthetic realm, seeds data and
prints the accounts. Open `https://localhost:18081`. When finished, run
`./gradlew :frontend:previewStackDown` to remove its containers and volumes.
See the [preview guide](docs/agents/ui-preview.md) for ports, certificates and sign-in.

For a manual Compose smoke check, prepare the throwaway files below and choose a unique
project name for this checkout. Use the same name for teardown. Host ports must be free.
The test overlay advertises `host.docker.internal` for its container clients. Use the managed
preview above for browser sign-in with its loopback issuer.

```bash
docker compose -p basetool-smoke-01 --env-file .env.test \
    -f docker-compose.yml -f docker-compose.test.yml --profile dev up -d
# ... verify at https://localhost:18081 ...
docker compose -p basetool-smoke-01 --env-file .env.test \
    -f docker-compose.yml -f docker-compose.test.yml --profile dev down --volumes
```

Compose binds the committed [throwaway per-service keystores](docker/test-tls/README.md).
The dev databases and Redis use project-scoped named volumes. If the stored passwords belong to
a previous disposable run, tear down that project with `down --volumes` before reinitialising it.
Use only synthetic credentials, including the realm, as required by the [testing rules](docs/agents/testing.md).

**1. `.env.test`.** Every variable the base compose marks required, with throwaway values:

```bash
SERVER_SSL_KEY_STORE_PASSWORD=throwaway-test-pw
POSTGRES_DB=krt_basetool
POSTGRES_USER=basetool_test
POSTGRES_PASSWORD=throwaway-test-pw
BACKEND_DB_USER=basetool_backend_test
BACKEND_DB_PASSWORD=throwaway-test-owner-pw
BACKEND_DB_APP_USER=basetool_backend_app_test
BACKEND_DB_APP_PASSWORD=throwaway-test-app-pw
KC_POSTGRES_DB=keycloak_test
KC_POSTGRES_USER=keycloak_test
KC_POSTGRES_PASSWORD=throwaway-test-pw
KEYCLOAK_DB_USER=basetool_keycloak_test
KEYCLOAK_DB_PASSWORD=throwaway-test-owner-pw
KC_BOOTSTRAP_ADMIN_USERNAME=test-admin
KC_BOOTSTRAP_ADMIN_PASSWORD=throwaway-test-pw
KEYCLOAK_ADMIN_CLIENT_SECRET=throwaway-test-secret
BASETOOL_KEYCLOAK_HOSTNAME=http://localhost:18080/auth
REDIS_SESSION_PASSWORD=throwaway-test-session-pw
REDIS_PASSWORD=throwaway-test-pw
BASETOOL_VERSION=stable
```

`SERVER_SSL_KEY_STORE_PASSWORD` is still required — the base compose marks it mandatory, so interpolation fails without it — but its value is irrelevant to the test stack: `docker-compose.test.yml` pins the committed keystore's own password per service.

Database init scripts create the schema owner (`BACKEND_DB_USER`), the runtime login
(`BACKEND_DB_APP_USER`) and Keycloak's database owner (`KEYCLOAK_DB_USER`). The one-shot
`backend-migrate-dev` applies Flyway migrations as schema owner. The serving backend uses
the runtime login and validates the schema. See [the init scripts](docker/postgres/initdb).

**2. `realm-export.json`.** For a basic manual stack, provide a synthetic realm named
`basetool` in this ignored file. Configure the clients for the flows you want to test and
match `backend-service`'s secret to `KEYCLOAK_ADMIN_CLIENT_SECRET`. Keycloak imports it on the
first start with an empty database. The managed preview above handles the frontend login,
provider JAR, OTP claim for test admins and matching credentials together. Its
[realm fixture](frontend/src/e2e/resources/realm-export.e2e.json) is generated from the
[test realm base](scripts/keycloak/test-realm-base.json).

---

## Technical details

### Tech stack

- **Language / framework** — Java 27, Spring Boot 4.2
- **Build** — Gradle 9 (Kotlin DSL), versions in the `gradle/libs.versions.toml` catalog, updates surfaced by refreshVersions and, for Ruff, shfmt and Node.js, proposed weekly by `native-tool-updates.yml`
- **Database** — PostgreSQL 18, schema owned by Flyway (Hibernate `ddl-auto=validate`)
- **Session store** — Redis 8 (`spring-session-data-redis`)
- **Security** — Spring Security with OAuth2 / OIDC (Keycloak 26.8)
- **Frontend** — Thymeleaf + Spring Security OAuth2 Client, WebClient wrapped with Resilience4j (Timeout, Retry, CircuitBreaker, Bulkhead)
- **Outbound HTTP in backend and ingest** — blocking `RestClient` on the JDK HTTP client; neither module carries WebFlux (ADR-0204)
- **API docs** — SpringDoc / OpenAPI; each REST-serving module ships its committed contract as its documentation artifact — `backend/src/main/resources/api/openapi.json` (beside it the internal `exchange-relay.openapi.json`, the backend operations the gateway relays the exchange to, served to no one), and for ingest `exchange-v1.openapi.json` (the exchange contract, also served anonymously at `/exchange/v1/openapi.json`)
- **DTO mapping** — MapStruct
- **Containerization** — Docker Compose for local, test and E2E stacks; rootless Podman + Quadlet (generated from the compose files) in production; images published to GHCR, Cosign-signed with SLSA provenance + SBOM attestations, and additionally attested to GitHub's attestation store so provenance survives a registry-side rewrite (`gh attestation verify`, REQ-OPS-023)

### Project structure

- **`backend`** — REST API only. A modular monolith: one package per domain (`mission`, `inventory`, `bank`, …) with `api` (what other modules use), `internal` and `web` (controllers), layered `web` → `internal` services → repositories → JPA entities, with `dto` records and MapStruct mappers ([`docs/specs/module-boundaries.md`](docs/specs/module-boundaries.md)).
- **`frontend`** — Thymeleaf UI. Typed domain clients use `kernel.backend.BackendApiClient` for API calls, with dedicated side channels for SSE and live-sync probes; Redis holds persistent session state. When a page first joins a live-sync room, the relay checks for changes since the page was read. The page refreshes affected sections while preserving unsaved edits ([ADR-0505](docs/adr/0505-a-page-says-from-when-its-state-is-when-it-joins-a-room.md)). Live updates wait for a local save to refresh the same section ([REQ-FE-010](docs/specs/frontend-ajax-mutations.md#req-fe-010--live-multi-user-mission-updates-over-the-presence-websocket)).
- **`ingest`** — internet-facing gateway for approved Exchange clients; owns no database, relays to the backend internally. The exchange API (`/exchange/v1`, `REQ-XCH-*`) is a published contract for clients approved one by one, not an open integration API — the interface is **restricted to approved clients** (`REQ-XCH-002`), and unapproved callers are refused `403 CLIENT_NOT_ALLOWED`.
- **`keycloak-spi`** — Keycloak provider JAR: the Discord identity provider, the guild/role login gate and its `basetool-notice` denial page (ADR-0030), the `basetool-exchange` admin extension that ends one client inside shared sessions (ADR-0226) and the `krt-freemarker` login forms that show the device code on the consent page (ADR-0228).
- **`keycloak-theme/krt-theme`** — custom Keycloak login + account UI theme.
- **`logging-support`** — the one `LogSafe`, PII-masking layout/encoder and parse-failure descriptor (`ParseFailures`) all three applications ship and log through (ADR-0205).
- **`technical-support`** — shared input normalization, decimal limits, exact integer binding and observation privacy (ADR-0366).
- **`tls-support`** — the internal TLS 1.3 / HTTP/2 client, port-specific service allow-lists and Java development probe (REQ-SEC-093, ADR-0439).
- **[`healthcheck`](healthcheck/README.md)** — one Rust readiness probe for the three production application containers. Compare its [failure phase](healthcheck/README.md#failure-phases) with [backend GC and safepoint timings](monitoring/incident-response.md#backend-pause-diagnostics). Run `./gradlew healthcheckCheck` with Docker to verify it ([ADR-0527](docs/adr/0527-native-readiness-probe.md)).
- **`test-support`** — test-only helper library shared by the backend and frontend anonymous-surface sweeps; never shipped.
- **`scripts`** — server-side operations layer (deploy, env rendering, Quadlet generation, backup and restore drill, cleanup, host metrics) plus their systemd/logrotate units, and the CI gate scripts (`check-*`) with their self-tests.
- **`quadlet`** — the generated Quadlet units (`systemd/`) and per-service env templates (`env.d/`); regenerate with `scripts/generate-quadlet.py`, never edit by hand.
- **`ansible`** — the host bootstrap role for the production and testing hosts ([`ansible/README.md`](ansible/README.md)).
- **`monitoring`** — Prometheus, Alertmanager, Loki, Tempo, Alloy and Grafana configuration ([`monitoring/README.md`](monitoring/README.md)).
- **`docs` / `config` / `docker` / `design`** — specs, ADRs & arc42, static-analysis config, the edge (nginx) and ACME configuration, the maintenance page, the one Dockerfile all three app images are built from (`docker/app/Dockerfile`), the `basetool-config` and `keycloak-spi` bundle Dockerfiles and the committed test TLS material, and brand font sources.

The frontend's DTOs retain their OpenAPI parity gates. The `generateWireRecords` pilot derives `PurchasingVersionRequest` directly from the contract; the other models remain manual. `generateDefaultMessages` derives the packaged German fallback bundle from `messages_de.properties`. Complete backend operations and bounded Bank/audit downloads share the central resilience policy; see [ADR-0369](docs/adr/0369-frontend-operations-own-completion-and-wire-resources-are-derived.md).

### Configuration (common env vars)

Compose and Quadlet map host inputs to the application environment. For a JVM started directly,
use the application variable where its name differs. Defaults below identify the applicable runtime.

| Variable | Description | Default |
|:---|:---|:---|
| `KEYCLOAK_ISSUER_URI` | Application issuer URL. For Compose or Quadlet, use `BASETOOL_KEYCLOAK_ISSUER_URI` or its derived default below. | `https://profit-base.online/auth/realms/basetool` |
| `BACKEND_URL` | Frontend and ingest backend API URL. Compose supplies the service name. Use `https://localhost:11261` for a frontend started from Gradle. | `https://backend:11261` (Compose and frontend), `https://localhost:11261` (ingest dev JVM) |
| `APP_HTTP_BACKEND_PROTOCOL` | (Frontend) wire protocol to the backend: `H2` negotiates HTTP/2 by ALPN, `HTTP11` restores the pre-2026-09-10 behaviour. The SSE relay stays on HTTP/1.1 either way (ADR-0161 §8.1). | `H2` |
| `APP_HTTP_MAX_CONCURRENT_STREAMS` | (Frontend) HTTP/2 streams per backend connection before the pool opens another. 20 mirrors Tomcat's own per-connection execution limit; raising it caps backend concurrency rather than lifting it. | `20` |
| `APP_HTTP_CODEC` | (Frontend) what backend reads are asked for: `CBOR` (`application/cbor`, falling back to JSON) or `JSON`. Request bodies and RFC 7807 problems stay JSON either way (REQ-API-011). | `CBOR` |
| `APP_SESSION_TYPE_ALLOW_LIST` | (Frontend) which classes a stored session value may name (REQ-SEC-067): `enforce` (default) refuses a class outside the list, dropping that one attribute; `report` reads everything as before and counts/logs it (opt-in, to watch a new class via `basetool_session_type_refused_total`); `off` is the old permissive validator — see [`docs/deployment.md`](docs/deployment.md#session-type-allow-list-report-then-enforce). | `enforce` |
| `APP_SECURITY_TRUSTED_TYPES` | (Frontend) where the Trusted Types directives of the CSP go (REQ-SEC-064, ADR-0239): `report` (default; also for a blank or unknown value) sends them as a `Content-Security-Policy-Report-Only` header, so a DOM sink without a policy value is reported to the client-error beacon as `csp_violation` and still works; `enforce` adds them to the enforced `Content-Security-Policy`, where such a write throws. Effective mode: `basetool_trusted_types_mode` — see [`docs/deployment.md`](docs/deployment.md#trusted-types-report-then-enforce). | `report` |
| `APP_INSTANCE_TEST_SYSTEM` | (Frontend) `true` on the test system: every footer shows a warning-yellow „Testsystem" marker (REQ-UI-029). Production leaves it unset. | `false` |
| `BASETOOL_VERSION` | Image tag a Compose stack pulls. The deployer does not read it: it applies the digest behind `:stable` (production) or `:testing`, and the Quadlet units carry the `stable` default. | `stable` |
| `BASETOOL_KEYCLOAK_HOSTNAME` | Public Keycloak **base URL** (`KC_HOSTNAME`) — a full URL **including the `/auth` path**, e.g. `https://basetool.example/auth`, not a bare hostname (ADR-0166: a full URL without the path makes Keycloak serve `/auth` while advertising root issuer links, and the apps then die on an issuer mismatch). Only for a non-production domain, and **the one value to set**: the issuer below and Grafana's three OIDC URLs are all derived from it (ADR-0167). The Prometheus probe targets are the exception — that file is static, so the CI gate compares them instead. | `https://profit-base.online/auth` |
| `BASETOOL_KEYCLOAK_ISSUER_URI` | Issuer the three apps validate against. **Normally leave unset** — it is derived as `${BASETOOL_KEYCLOAK_HOSTNAME}/realms/basetool`, and `scripts/check-keycloak-issuer.py` gates that (REQ-OPS-022). Set it only where the advertised issuer genuinely differs from `KC_HOSTNAME`; it then overrides, and opts that deployment out of the agreement check. | `https://profit-base.online/auth/realms/basetool` |
| `BASETOOL_KEYCLOAK_HOST_ALIAS` | `name:ip` entry so the apps resolve the public issuer name to the local proxy where NAT does not hairpin. Since ADR-0166 that is the WEB host — identity has no hostname of its own. Compose only: a Quadlet host sets the alias as an `AddHost=` drop-in. | `localhost:127.0.0.1` (no-op) |
| `BASETOOL_AUTHORITIES_CACHE_TTL` | How long the backend reuses a member's resolved roles and permissions before reading them from the database again (`REQ-SEC-056`, ADR-0174). A committed role change evicts that member's cached entries. The frontend refreshes roles separately on its 60-second sync. Use a positive ISO-8601 duration up to `PT15M`. | `PT5M` |
| `BASETOOL_BACKEND_EXPECTED_AUDIENCES` | JWT `aud` the backend accepts (normally `basetool-backend`, REQ-SEC-024). **Required in production:** the `prod` profile refuses to start while it is blank (APPSEC-08); the standard dev/test profiles do not require it. | — |
| `BASETOOL_BACKEND_KEYCLOAK_JWK_SET_URI` | Internal JWKS URL for the backend (`KEYCLOAK_JWK_SET_URI`, REQ-SEC-024): fetch the token-signing keys from `https://keycloak:18443/auth/realms/basetool/protocol/openid-connect/certs` over the pinned `keycloak-trust` bundle instead of through the edge. Empty = issuer-location discovery, as before. Runbook: [`deployment.md` → *Internal JWKS for the backend*](docs/deployment.md#internal-jwks-for-the-backend). | empty |
| `BASETOOL_KEYCLOAK_BACKCHANNEL_URI` | Internal Keycloak realm base for frontend and backend (`KEYCLOAK_BACKCHANNEL_URI`, REQ-SEC-087), e.g. `https://keycloak:18443/auth/realms/basetool`: the frontend's token, JWKS and userinfo calls and both Keycloak health probes use it over the pinned `keycloak-trust` bundle instead of the edge; browser redirects and the `iss` check stay public. Empty = discovery against the public issuer, as before. Runbook: [`deployment.md` → *Internal Keycloak back-channel*](docs/deployment.md#internal-keycloak-back-channel). | empty |
| `APP_RATE_LIMIT_SUBJECT_EXPORT_CAPACITY`, `APP_RATE_LIMIT_SUBJECT_EXPORT_REFILL_PERIOD` | Per-account budget for the export, statement, report and PDF endpoints (REQ-SEC-033 carve-out, APPSEC-10); over it the backend answers `429`. | `10`, `1m` |
| `BASETOOL_EXTRA_JAVA_OPTS` | Appended to `JAVA_TOOL_OPTIONS`; used to select a non-default trust store where the issuer is self-signed. Because it is appended last, it also overrides a base flag — e.g. `-XX:-UseCompactObjectHeaders` disables the object layout of ADR-0180, at the cost of the baked AOT cache (the JVM starts without it, and the Loki alert `JvmStartupCacheRejected` says so). | *(empty)* |
| `BASETOOL_TRUSTSTORE_HOST_PATH` | Host path mounted at `/run/secrets/truststore.p12`. Build it from the JVM anchors plus your cert. | same file as the keystore (the Quadlet units: the CA-only `/etc/basetool/secrets/tls/truststore.p12`, REQ-SEC-070) |
| `BASETOOL_KEYSTORE_HOST_PATH` | Shared Compose fallback for the three application keystores, Keycloak's HTTPS keystore and both truststore mounts. The test overlay binds its own per-service application keystores. | `./keystore.p12` |
| `BASETOOL_BACKEND_KEYSTORE_HOST_PATH` / `BASETOOL_FRONTEND_KEYSTORE_HOST_PATH` / `BASETOOL_INGEST_KEYSTORE_HOST_PATH` / `BASETOOL_KEYCLOAK_KEYSTORE_HOST_PATH` | Each service's own keystore, mounted at `/run/secrets/keystore.p12` (REQ-SEC-070). The generated Quadlet units mount `/etc/basetool/secrets/tls/<service>.p12` ([`deployment.md` → *Internal TLS*](docs/deployment.md#internal-tls-per-service-certificates-from-a-private-ca)). | `BASETOOL_KEYSTORE_HOST_PATH` |
| `BASETOOL_INTERNAL_TRUSTSTORE_HOST_PATH` | CA-only store for internal SSL, the production readiness probes and Keycloak's Discord precheck. Quadlet mounts `/etc/basetool/secrets/tls/truststore.p12` at `/run/secrets/internal-truststore.p12`. Production Compose must set the separate CA-only file explicitly. | Compose falls back to `BASETOOL_KEYSTORE_HOST_PATH`, which fails the production probe if it contains a key. |
| `BASETOOL_INTERNAL_TLS_HOST_DIR` | Directory of the PEM leaves and `ca.crt` the databases, Redis, the edge, the monitoring processes and the database clients mount for mutual TLS 1.3 (REQ-SEC-093); file names as in [`deployment.md` → *Internal TLS*](docs/deployment.md#internal-tls-per-service-certificates-from-a-private-ca). The Quadlet units mount `/etc/basetool/secrets/tls`. | `./tls` |
| `INTERNAL_TLS_TRUSTSTORE` / `INTERNAL_TLS_TRUSTSTORE_PASSWORD` | Spring resource and password for the internal TLS bundles in `prod`. | Compose/Quadlet: `file:/run/secrets/internal-truststore.p12`. Standalone: `SERVER_SSL_KEY_STORE` or `classpath:keystore.p12`. Password: `SERVER_SSL_KEY_STORE_PASSWORD` |
| `INTERNAL_TLS_VERIFY_HOSTNAME` | `true` makes the frontend's backend client, its readiness probe and the ingest relay verify the backend's hostname on top of the pinned anchor (REQ-SEC-070). Host `.env`, rendered into `env.d`; `dev`/`test` ignore it. | `true` in compose, the units and both jars (the ingest `dev` profile opts out) |
| `REDIS_SESSION_PASSWORD` | Password of the session store's (`redis-session`) `default` and operator `admin` users; its ACL file holds the SHA-256 (REQ-SEC-068, ADR-0388). | *(required)* |
| `REDIS_SESSION_FRONTEND_PASSWORD` | The frontend's `basetool-frontend` password on `redis-session` (REQ-SEC-089). A host cannot render the session store's ACL without it; a local Compose stack, which runs Redis with `--requirepass` and no ACL file, falls back to `REDIS_SESSION_PASSWORD`. | *(required on a host)* |
| `REDIS_SESSION_EXPORTER_PASSWORD` | Password for the `monitoring` user in the host's session-store ACL and for `redis-session-exporter`. | *(required to render the host ACL)* |
| `REDIS_PASSWORD` | Password of the shared Redis's (`redis-shared`) `default` user until the per-service rollout, and of its operator `admin` user always; the ACL file holds its SHA-256 (REQ-SEC-068). | *(required)* |
| `REDIS_FRONTEND_USERNAME` / `_PASSWORD`, `REDIS_BACKEND_USERNAME` / `_PASSWORD`, `REDIS_INGEST_USERNAME` / `_PASSWORD` | Each service's own ACL user on `redis-shared` (`basetool-frontend`, `-backend`, `-ingest`; REQ-SEC-068); `REDIS_FRONTEND_USERNAME` also names the frontend's user on `redis-session`. When the username is unset, local Compose uses the `default` user. Leave the service-specific password unset too to use the store's `REDIS_PASSWORD` (session store: `REDIS_SESSION_PASSWORD`). Ingest under `prod` requires a named user other than `default`. Rollout: [`docs/deployment.md` → *The Redis ACL*](docs/deployment.md#the-redis-acl). | *(unset)* |
| `REDIS_DEFAULT_USER` | `on` or `off`: whether the rendered ACLs leave the `default` user usable. `off` once all three services use their own users, `on` only during that rollout; `check-conformance.py --only redis-default-user-off` proves it. Read by `render-redis-acl.py` only, which refuses to render while it is unset — as it does when two Redis password variables, on one instance or across both, hold the same value, or a template grants an application user a key or channel outside its instance's prefixes. | *(required on a host)* |
| `ACME_EMAIL` | Contact address Let's Encrypt registers for the edge certificates. Read by the `acme` container when it manages certificates (ADR-0162). | *(required when `ACME_HOSTS` is nonempty)* |
| `ACME_HOSTS` | Space-separated hosts `acme` obtains ONE multi-SAN certificate for; the first becomes the CN. **Empty is valid and meaningful** — an environment whose certificate is provided rather than issued (a test host behind a proxy, where HTTP-01 cannot reach anything) sets nothing, and the container idles instead of exiting. | *(empty = no ACME)* |
| `APP_BOOTSTRAP_ADMIN_SUBS` | Comma-separated Keycloak subjects (UUIDs) that receive the `Admin` role at login while no active admin exists, the emergency access of REQ-SEC-088; every such grant is audited. A value that is not a UUID aborts the start. | empty |
| `BASETOOL_BACKEND_ACCEPTED_CLIENT_IDS` | Host setting for the backend's `APP_SECURITY_JWT_ACCEPTED_CLIENT_IDS`. The `azp` claim must name an accepted client. A directly configured blank application value is invalid under `prod`. Testing can add `basetool-seed` (ADR-0270/0279, REQ-SEC-024). | `basetool-frontend,basetool-ingest-gateway` |
| `APP_INVENTORY_STOLEN_MARKING_ENABLED` | Lets members book stock in as „gestohlen“ and mark or unmark it (REQ-INV-053). The Android release this waited for never shipped and the app is discontinued, so the switch is a plain feature flag, on by default; `false` switches it off. | `true` |
| `APP_TRADEROUTE_JOBS_REDIS_ENABLED` | Keeps the route jobs of the trade-route planner in Redis under `traderoute:*`, so every backend replica reads and stops the same jobs (REQ-TRADE-039). It needs the rendered Redis ACL that grants `basetool-backend` these keys; without the grant every route job answers `503`. `false` keeps the jobs in the memory of one backend and fits a single replica only. | `true` (`false` outside `prod`) |
| `SPRING_DATA_REDIS_TIMEOUT`, `SPRING_DATA_REDIS_CONNECT_TIMEOUT` | How long an application waits for an answer of Redis, and for a connection to it. The backend refuses to start with less than 100 ms or more than 10 s. Not in the compose/`env.d` allow-list, so the default applies on Compose and Quadlet hosts. | `2s` |
| `APP_EXCHANGE_MIRROR_ENABLED` | Mirrors the exchange client registry into Redis under `exchange:registry` for the ingest gateway (REQ-XCH-003). Switch it on only once the rendered Redis ACL grants `basetool-backend` the `exchange:*` keys. While it is off the gateway refuses every exchange request: a start with it off switches off a registry document an earlier run left in Redis (`503 EXCHANGE_DISABLED`). `APP_EXCHANGE_MIRROR_RECONCILE_INTERVAL` (default `PT60S`) paces the reconcile; it is not in the compose/`env.d` allow-list, so the default applies on Compose and Quadlet hosts. | `false` |
| `BASETOOL_EXCHANGE_SCOPE_TRANSITION_END` | ISO-8601 instant at which `catalog/resolve` and `catalog/locations` stop admitting a client that lacks the catalogue domain's read scope; before it such uses pass, are counted per client and are announced in the service document (REQ-CATX-028, ADR-0469). Sets `APP_EXCHANGE_SCOPETRANSITION_END` for the backend and the gateway together. | `2027-03-21T00:00:00Z` |
| `APP_GRAFANA_OPERATIONS_DASHBOARD_URL` | Frontend: the `https` URL of the Grafana operations dashboard the admin page *Verbundene Anwendungen* links to for the error rate per client (REQ-XCH-028). Blank shows the hint without a link. Not in the compose/`env.d` allow-list, so the default applies on Compose and Quadlet hosts. | `https://grafana.profit-base.online/d/basetool-operations` |
| `BASETOOL_INGEST_PUBLIC_BASE_URL` | The gateway's public origin, which a DPoP proof's `htu` is compared with (REQ-INGEST-012). Required under `prod`: the gateway refuses to start without it. | *(empty; required under `prod`)* |
| `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY` | The secret the ingest gateway keys the member pseudonym of the catalogue access log with (HMAC-SHA256, REQ-CATX-014); generate it with `openssl rand -hex 32` and keep it stable, since a new key starts new pseudonyms. Required under `prod` with at least 32 characters: the gateway refuses to start without it. Elsewhere a blank value draws a random key per process. | *(empty; required under `prod`)* |
| `APP_DB_QUERY_TIMEOUT_MS` | Backend: milliseconds after which a database query is cancelled, counted in whole seconds (REQ-DATA-009). | `30000` |
| `APP_DB_LOCK_TIMEOUT_MS` | Backend: milliseconds a statement waits for a database lock at most (REQ-DATA-009). The backend starts only when it is below `APP_DB_QUERY_TIMEOUT_MS`, counted in whole seconds. | `25000` |
| `APP_LOGGING_SLOW_REQUEST_THRESHOLD_MS` | Minimum duration in milliseconds for a WARN access log. The frontend and backend notification streams are excluded. | `2000` |
| `EDGE_HOST_FRONTEND`, `EDGE_HOST_INGEST`, `EDGE_HOST_GRAFANA` | The host name each edge vhost answers to. Keycloak has none: since ADR-0166 it answers at `/auth` on `EDGE_HOST_FRONTEND`, so identity is same-origin with the app. `EDGE_HOST_API` is gone with the API vhost (ADR-0268, #2672): the backend is internal-only and the ingest gateway is the single public API entry point. nginx has no variables in `server_name`, and one promoted bundle serves every environment, so these are substituted into the vhost templates at container start. The certificate directory is derived from the same name (`/etc/nginx/certs/<host>/`). **No defaults:** an unset one would render `server_name ;`, and the edge refuses to start rather than serve a half-configured vhost (ADR-0162). | *(required)* |

[`.env.example`](.env.example) lists baseline settings and selected deployment options. The complete set a host can set — Keycloak JWKS, Discord login/precheck, SMTP, the ingest and exchange switches, and the monitoring scrape/tracing gates — is the closed allow-list in `docker-compose.yml` and `quadlet/env.d/*.env.tmpl`, described in the specs under [`docs/specs/`](docs/specs/INDEX.md); a variable outside it never reaches a container. Type-safe settings live in `@ConfigurationProperties` classes with `@Validated`, so misconfiguration is caught at startup.

### Bank export storage

Bank statement and management exports use private request-lived snapshots in the JVM temporary
directory. The canonical Spring property `app.bank.exports.directory` selects another absolute
writable parent directory; it is not an additional compose/Quadlet host environment setting.
Database snapshots close before PDF rendering, and response completion or failure removes the
private files. Complete export history is retained in the PDF without buffering every posting or
the entire PDF in application heap ([REQ-BANK-014/015](docs/specs/bank.md#req-bank-014--account-statement-pdf-kontoauszug)).

### Wiki sync policy

The backend's canonical Spring properties below control the versioned Wiki transport and matching.
Deployment environment variables remain subject to the compose/Quadlet allow-list above.

| Property | Default | Contract |
| --- | --- | --- |
| `krt.scwiki.game-version` | API default | Resolve once per run; reuse for lists, details and statistics. |
| `krt.scwiki.vehicles-page-size` | `50` | Vehicle pages accept `1`–`50`; other Wiki pages use their own configured limit. |
| `krt.scwiki.requests-per-second` | `5` | Shared pacing for every request, including retries and detail calls (`1`–`20`). |
| `krt.scwiki.max-attempts` | `3` | Total bounded attempts per request (`1`–`5`). |
| `krt.scwiki.retry-delay-millis` | `1000` | Initial exponential retry delay (`1`–`30000` ms). |
| `krt.scwiki.max-retry-delay-millis` | `30000` | Maximum retry/cooldown wait (`1`–`60000` ms). |
| `krt.scwiki.reconcile-uuidless-by-name` | `true` | Link only unique compatible current source claims; archive verified existing duplicates and preserve their old local ids. |

Failed or partial source evidence never authorizes absence cleanup. The sync report distinguishes
the latest attempt from the last complete source apply. See the [Wiki snapshot and cleanup requirements](docs/specs/data-persistence.md#req-data-032--one-wiki-snapshot-context-governs-every-request-of-a-sync-run).

### UEX reads

A UEX read that failed in transit — an I/O failure or read timeout, or a `502`/`503`/`504` — is
repeated before its slice records `PARTIAL` or `FAILED`; any other failure is final at once
([REQ-DATA-052](docs/specs/data-persistence.md#req-data-052--a-uex-read-that-failed-in-transit-is-repeated-bounded)).
These canonical Spring properties bound it and time the price job
([REQ-TRADE-002](docs/specs/trade-routes.md#req-trade-002--commodity-prices-sync-hourly)) and the
travel-data jobs:

| Property | Default | Contract |
| --- | --- | --- |
| `krt.uex.max-attempts` | `3` | Total attempts per read, the first one included (`1`–`5`). |
| `krt.uex.retry-delay-millis` | `2000` | Pause before the first repetition; doubles before each further one (`1`–`10000` ms). |
| `traderoute.prices.interval` | `PT1H` | Pause between two runs of the commodity price job; at least five minutes. |
| `traderoute.prices.initial-delay` | `PT1M` | Wait after the boot before the first price run, which then waits for the boot's UEX sweep. |
| `traderoute.price-ranges.interval` | `PT6H` | Time from one complete read of UEX's price ranges to the next; at least one hour. |
| `traderoute.price-ranges.spread` | `PT1H` | Largest random shift of that read, either way; shorter than half the interval. |
| `krt.uex.travel-data-initial-delay` | `600000` | Wait after the boot before the first run of the daily travel-data jobs (the jump points and the orbit distances), so the UEX sweep has stored the orbits they bind to (ms). |

### Trade routes

The planner opens the request form first. It loads the editor for a new or restored route,
the flight controls when opening a flight and the small map when it comes into view.
If loading fails, try the action again or reload the page
([ADR-0529](docs/adr/0529-trade-route-planner-loaders.md)).

When neither a positive forecast nor a member's quantity mark is available, the planner shows
how much cargo depends on unconfirmed demand. The destination's inventory cannot establish
demand. If all ordinary results rely on such sales, the planner uses the remaining search time
to look for an alternative with reported quantities for every sale
([ADR-0524](docs/adr/0524-trade-route-demand-evidence.md)).

The route tool is off until an admin switches it on under *Handelsrouten*
(`/admin/trade-routes`, [REQ-TRADE-167](docs/specs/trade-routes.md#req-trade-167--the-switch-traderoutesenabled-is-a-system-setting-off-by-default)).
The planner checks which hangar ships can carry cargo on opening. It loads saved outfits when
you select a ship or restore a draft. If that read fails, retry it on the ship's tile.
At each stop the planner flags possible issues with box sizes, freight grid space and
loading docks. Verify the cargo and loading time before flying. These checks leave
route ranking unchanged ([ADR-0526](docs/adr/0526-check-packing-after-route-selection.md)).
The web planner defaults to three distinct commodities aboard each ship at a time.
Set the limit to zero for unlimited variety. Selling the last unit frees a slot for another
commodity at the same stop ([REQ-TRADE-201](docs/specs/trade-routes.md#req-trade-201--a-pilot-can-limit-distinct-commodities-aboard-each-ship)).
For maximum profit, a convoy with a cash limit compares short routes using each ship's budget
before choosing which routes to extend ([REQ-TRADE-038](docs/specs/trade-routes.md#req-trade-038--a-convoy-flies-one-stop-sequence-each-ship-with-its-own-cash)).
The backend reuses public ship capabilities, drive ports and drive facts across visits.
It checks the committed catalogue revision on each visit and reads personal ships and loadouts
separately ([ADR-0528](docs/adr/0528-version-public-drive-data.md)).
The catalogue retains changes to public UEX quotes for 30 days for offline comparison.
These observations have no effect on route ranking or the prices shown to members
([ADR-0525](docs/adr/0525-uex-market-observations.md)).
The trade-route module checks these canonical Spring properties at startup and refuses to start on a
value outside its contract:

| Property | Default | Contract |
| --- | --- | --- |
| `traderoute.limits.search` | `10` | Most stops a search plans; at least 2 and at most the route limit ([REQ-TRADE-033](docs/specs/trade-routes.md#req-trade-033--a-search-plans-up-to-the-search-limit-a-route-holds-up-to-the-route-limit)). |
| `traderoute.limits.route` | `10` | Most stops any route holds, through editing, stored or flown; at least 2. |
| `traderoute.search.alternatives` | `4` | Most routes a search shows beside the best one (`0`–`9`). |
| `traderoute.jobs.deadline` | `PT1M` | How long a route job computes before it ends with the best route so far; one second to ten minutes ([REQ-TRADE-041](docs/specs/trade-routes.md#req-trade-041--a-job-reports-its-progress-and-ends-at-completion-deadline-or-stop)). |
| `traderoute.jobs.budget` | `30` | How many route jobs a member may start per clock minute; at least 1. |
| `traderoute.jobs.short-queue`, `.long-queue`, `.fast-queue` | `4`, `2`, `16` | How many searches of up to 5 stops, longer searches and edit steps may wait on a replica; not negative. |
| `traderoute.prices.fresh-days` | `7` | Up to which age in days a price is fresh; at least 1 and at most the expiry. |
| `traderoute.prices.expire-days` | `15` | Up to which age in days a price counts; an older one enters no route, shows muted on the starmap and is never a best price there; at least 1. |
| `traderoute.availability.min-buy-grade` | `3` | Lowest UEX stock grade at which goods are probably there (`1`–`7`). |
| `traderoute.availability.max-sell-grade` | `5` | Highest UEX stock grade at which goods are probably taken (`1`–`7`). |
| `traderoute.deviation.price-change-percent` | `10` | From which change in percent a price is highlighted beside the one a route was stored with (`1`–`100`; [REQ-TRADE-085](docs/specs/trade-routes.md#req-trade-085--deviations-stand-old-beside-new-and-mark-hard-ones-per-stop)). |
| `traderoute.ratings.half-life.danger`, `.bugs`, `.availability` | `P14D`, `P30D`, `P7D` | After which time a report about a place, a terminal or a commodity weighs half; at least one hour ([REQ-TRADE-121](docs/specs/trade-routes.md#req-trade-121--a-report-weighs-less-with-age-by-its-scales-half-life)). |
| `traderoute.ratings.lifetime-half-lives` | `4` | After how many half-lives a report stops counting (`1`–`20`). |
| `traderoute.ratings.min-members.value`, `.distribution` | `3`, `5` | From how many members on a stop rating and its distribution are shown; not below 3 and 5, which the privacy policy names ([REQ-TRADE-125](docs/specs/trade-routes.md#req-trade-125--below-the-minimum-count-there-is-no-aggregate-anywhere-and-for-nobody)). |
| `traderoute.ratings.report-budget` | `60` | How many reports a member may make within an hour; at least 1. |
| `traderoute.ratings.cleanup-cron` | `0 40 3 * * *` | When the daily deletion of ended reports starts, in UTC; `-` switches it off. |
| `traderoute.flight.expiry` | `P7D` | After which time without a write a running flight ends as expired; at least one hour ([REQ-TRADE-149](docs/specs/trade-routes.md#req-trade-149--a-flight-ends-finished-abandoned-or-expired)). |
| `traderoute.flight.history-retention` | `P90D` | How long an ended flight stays in its member's history; at least one day. |
| `traderoute.flight.cleanup-cron` | `0 50 3 * * *` | When the daily job ends expired flights and deletes old history entries, in UTC; `-` switches it off. |
| `traderoute.snapshot.max-age` | `PT15M` | How long a replica computes on its data before it reads them again without an announced change; at least one second. |
| `traderoute.snapshot.check-interval` | `PT1M` | Pause between two checks whether the data in memory is current and the switch is on. |
| `traderoute.time.stop-overhead.space-station`, `.outpost`, `.city`, `.other` | `4`, `5`, `10`, `5` | Minutes a stop costs beside the loading, per kind of place, unless the member sets their own (`0`–`120`). |
| `traderoute.time.convoy-surcharge.space-station`, `.outpost`, `.city`, `.other` | `1`, `1`, `2`, `1` | Minutes each further loading ship of a convoy adds (`0`–`120`). |
| `traderoute.time.elevator-per-box` | `PT20S` | What a box takes at a freight elevator; one second to one hour. |
| `traderoute.time.dock-per-transfer` | `PT5M` | What a job takes at a loading dock; one second to one hour. |
| `traderoute.time.auto-load.base-seconds`, `.base-fee` | `120`, `150` | Seconds and aUEC of an automatic loading job while the game's values are not imported; not negative. |
| `traderoute.time.auto-load.box-seconds` | `2,3,5,8,12,15,18` | Seconds per box of 1, 2, 4, 8, 16, 24 and 32 SCU; exactly seven values. |
| `traderoute.time.auto-load.box-fees` | `30,55,100,190,360,495,680` | aUEC per box of the same sizes; exactly seven values. |

### Travel model

Each backend replica keeps the positions, obstructions and system graph of the starmap in memory
([REQ-TRADE-043](docs/specs/trade-routes.md#req-trade-043--the-engine-computes-on-an-in-memory-snapshot-per-data-version))
and computes distances and flight times on it. These canonical Spring properties set it up:

| Property | Default | Contract |
| --- | --- | --- |
| `travel.geometry.max-age` | `PT15M` | How long a replica uses a geometry before it reads the data again without an announced change; at least one second. |
| `travel.time.alignment` | `PT10S` | Allowance per quantum jump for alignment and calibration ([REQ-TRADE-011](docs/specs/trade-routes.md#req-trade-011--quantum-travel-follows-the-two-stage-model-of-the-effective-drive)); not negative. |
| `travel.time.crossing` | `PT5M` | What one jump tunnel costs from approach to exit ([REQ-TRADE-013](docs/specs/trade-routes.md#req-trade-013--a-jump-tunnel-crossing-costs-one-global-constant)); not negative. |

### Starmap

The starmap groups places by celestial body
([REQ-MAP-011](docs/specs/starmap.md#req-map-011--places-belong-to-the-nearest-body-and-the-map-has-four-levels))
and measures the way between them
([REQ-MAP-007](docs/specs/starmap.md#req-map-007--measuring-is-a-direct-request-that-works-whatever-the-trade-route-switch-says)):

| Property | Default | Contract |
| --- | --- | --- |
| `starmap.grouping.max-distance` | `100000` | How far a place may lie from the centre of a planet or moon to belong to it, in kilometres; above zero. |
| `starmap.measure.max-points` (`STARMAP_MEASURE_MAX_POINTS`) | `10` | The most points of a measurement, from two to ten. The frontend keeps the limit for up to six hours, so restart it together with the backend after a change. |
| `starmap.measure.budget` (`STARMAP_MEASURE_BUDGET`) | `60` | How many measurements one member may send per minute; at least one. Over it the backend answers `429` with `Retry-After`. |
| `starmap.shops.old-after-days` | `30` | Age in days from which on an item price is marked as old at a shop; above zero. |
| `starmap.filter.budget` (`STARMAP_FILTER_BUDGET`) | `120` | How often one member may ask per minute for the places with stock or with a commodity or item; at least one. Over it the backend answers `429` with `Retry-After`. |

The starmap judges the age of a commodity price by `traderoute.prices.fresh-days` and
`traderoute.prices.expire-days` of the trade routes
([REQ-TRADE-004](docs/specs/trade-routes.md#req-trade-004--a-price-is-fresh-stale-or-expired-by-its-uex-report-time)).

### Loaner matrix read

The backend reads the RSI Knowledge Base article "Loaner Ship Matrix" through the anonymous Zendesk
Help Center API from `support.robertsspaceindustries.com` only and keeps every revision of it
([ADR-0419](docs/adr/0419-the-rsi-loaner-article-is-the-only-loaner-source.md),
[`hangar-loaner-matrix.md`](docs/specs/hangar-loaner-matrix.md)). The host and the locale are fixed;
these canonical Spring properties control the rest:

| Property | Default | Contract |
| --- | --- | --- |
| `krt.loaner-matrix.article-id` | `360003093114` | Article identifier (1–20 decimal digits). |
| `krt.loaner-matrix.interval` | `P7D` | Time from one read attempt, "read now" included, to the next; at least one hour. |
| `krt.loaner-matrix.spread` | `PT12H` | Largest random shift of the next read either way, fixed per attempt; shorter than half the interval. |
| `krt.loaner-matrix.scheduler-enabled` | `true` | `false` switches the scheduled read off; "read now" on `/admin/loaner-matrix` still works. |

When the computed instant has passed (after downtime or before the first read), the read follows
a random 5 to 60 minutes after the start (REQ-HANGAR-024).

### Loaner repair run

A daily run reconciles the loaners of every member who holds a loaner or a granting ship as a
safety net; any loaner it has to add or remove is a defect and fires `LoanerDriftRepaired`
([`hangar-loaners.md`](docs/specs/hangar-loaners.md), REQ-HANGAR-036). Before the members it
settles the concept marks a P4K import left pending because the import's own settlement after its
commit failed; that fires `P4kLoanerSettlementMissed`.

| Property | Default | Contract |
| --- | --- | --- |
| `app.hangar.loaner-reconcile.cron` | `0 30 3 * * *` | When the run starts, in UTC. |
| `app.hangar.loaner-reconcile.enabled` | `true` | `false` switches the run off; `ScheduledJobStale` then stays silent for it. |

### Loadout status recheck

Compares loadouts saved while a P4K import or another catalogue change was open once more, when the
comparison right after the change failed ([`loadouts-exchange.md`](docs/specs/loadouts-exchange.md),
REQ-LXCH-003). A note that waits longer than 30 minutes fires `LoadoutStatusRecheckWaiting`.

| Property | Default | Contract |
| --- | --- | --- |
| `app.loadouts.status-recheck.interval` | `PT5M` | Pause between two runs. |
| `app.loadouts.status-recheck.enabled` | `true` | `false` switches the run off; waiting notes then reach the alert. |

### scmdb corrections read

Before every P4K APPLY the backend reads scmdb's LIVE list of known errors in the game data for the
imported build from `raw.githubusercontent.com/KrovaxCode/SCMDB_DATA` only and turns its entries
into corrections with source `SCMDB`; without a list for the build the last one stays in force
([ADR-0456](docs/adr/0456-scmdb-corrections-are-read-per-build-and-followed-at-apply.md),
[`p4k-catalogue.md`](docs/specs/p4k-catalogue.md), REQ-P4K-096…099). The host and the path are
fixed; the P4K import page shows the list in force and reads it again on demand.

| Property | Default | Contract |
| --- | --- | --- |
| `krt.scmdb.read-before-apply` | `true` | `false` skips the read before an APPLY; the list in force still applies and the page still reads on demand. The E2E, localtest and sandbox stacks set `KRT_SCMDB_READ_BEFORE_APPLY=false`, so no APPLY there reads from the internet. |

### API conventions

- **Errors** — RFC 7807 Problem Details (`application/problem+json`) with `type`, `title`, `status`, `detail`, `instance`, `code` and `correlationId`. Validation problems include both the `errors` field map and the `fieldErrors` array.
- **Versioning** — internal `/api/v1` operations may change in place. The public Exchange contract and the Keycloak SPI precheck have separate compatibility guarantees. See [REQ-API-001](docs/specs/api-conventions.md#req-api-001--versioned-uri-paths).
- **Pagination & sorting** — list endpoints take Spring's `Pageable` and return a `PageResponse`; sort fields are whitelisted in the service layer (never passed straight to `Sort`).
- **Time** — stored and processed as UTC `Instant`/`OffsetDateTime`; timezone conversion happens in the display layer only.

### Request correlation & logging

The frontend and backend log application requests, skipping static resources and Actuator routes. Ingest logs requests to the Exchange surface. Their request logs carry MDC fields `correlationId` (echoed in the response header and propagated to outbound backend calls) and `userId` (the OIDC/JWT `sub`, or `anonymous`); backend and frontend additionally carry `orgUnitId` (the active org-unit pin, or `none`), which the ingest gateway has no use for. Names, emails and tokens are never logged, and a PII-masking layout scrubs JWTs, e-mail-shaped strings and token keywords as a safety net. Every client-supplied string a logger receives — search terms, filter values, relayed keys — additionally passes through `LogSafe` (one class in the shared `logging-support` module), which strips control characters and caps the length so a pasted newline cannot forge a second log line. A parse failure is logged by its class, position and property path, never by the message that quotes the input, and the ingest relay logs a backend path without its query. Scheduled jobs get a per-run correlation id so a nightly sweep reads as one unit, and each module logs a startup banner naming its effective runtime configuration (secrets sanitised). In all three applications, the `prod` profile activates the structured JSON file appender in Logback. `APP_LOGGING_STRUCTURED_ENABLED` only affects the value in the startup banner.

**Levels carry meaning.** A failure is logged exactly once, at the level its status warrants: anything a client or an attacker can trigger at will sits at DEBUG (an open circuit breaker, a 401, a rate-limit rejection, a type-ahead keystroke, an SSE broken pipe), an operator-actionable fault at WARN, and a once-per-run summary at INFO. Logback's own faults are not exempt — a `statusListener` reports a self-disabled appender on `System.err`, which is shipped even when the file appender is dead ([`observability.md`](docs/specs/observability.md) REQ-OBS-017). Browser-side JavaScript errors and Content-Security-Policy violations, previously invisible server-side, are reported by a small beacon to `POST /internal/client-error` (authenticated, DEBUG-only, a bounded `{message, source, line, column, kind}` payload — never a stack trace; a CSP violation sends only the directive and the blocked origin) and counted as `basetool_client_error_total{kind}`.

In production, a backend administrator can change a log level until the next restart with `POST /actuator/loggers/<logger>` and `{"configuredLevel":"DEBUG"}`. The frontend and ingest expose read-only logger information on their internal management ports. See [runtime logging access](docs/specs/observability.md#req-obs-016--log-levels-are-changeable-at-runtime).

### Keycloak theme

The custom theme under `keycloak-theme/krt-theme/` has two FreeMarker families — `login/` (parent `keycloak`) and `account/` (parent `keycloak.v3`), both `de` (default) / `en`. `docker-compose.yml` bind-mounts the directory into the container, so theme-only edits need no build — just restart the Keycloak container and hard-reload the page.

---

## Star Citizen Fan Content

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/fankit/MadeByTheCommunity_White.png">
    <img alt="Star Citizen — Made by the Community" src="docs/images/fankit/MadeByTheCommunity_Black.png" width="150" height="150">
  </picture>
</p>

Profit Basetool is an unofficial, non-commercial fan project for the *Star Citizen*
community. It is **not affiliated with, endorsed, sponsored, or approved by** Cloud
Imperium Rights LLC, Cloud Imperium Rights Ltd., or Roberts Space Industries.

This project makes use of assets from the official
[Star Citizen Fankit](https://robertsspaceindustries.com/fankit). Those materials are
published for fan use and may only be used as explained by the terms of the **Fankit
Agreement**, the **Fan Style Guide**, and the
[Roberts Space Industries Terms of Service](https://robertsspaceindustries.com/tos) —
specifically the section on User Generated Content (UGC).

> **Star Citizen®, Roberts Space Industries® and Cloud Imperium® are registered
> trademarks of Cloud Imperium Rights LLC.**

All other Star Citizen content, artwork, names, logos and trademarks are the property of
their respective owners. © 2025 Cloud Imperium Rights LLC and Cloud Imperium Rights Ltd.

---

## License

Profit Basetool is released under the [GNU General Public License v3.0](LICENSE.md).

Every third-party library a shipped module carries must be GPL-3.0-compatible: each of `backend`, `frontend`, `ingest` and `keycloak-spi` runs [Licensee](https://github.com/cashapp/licensee) against its runtime classpath in `check`, with one allow-list in `build-logic` (`OssLicensePolicy`) ([ADR-0197](docs/adr/0197-shipped-dependencies-pass-a-gpl-compatible-licence-gate-and-are-listed-on-a-public-page.md)). The running app lists every shipped component and its licence on the public page `/licenses` („Open-Source-Lizenzen“, linked in the footer), generated from the same reports on every build and narrowed to the jars the images carry; a carried jar without a Licensee entry fails the build (REQ-UI-021, [ADR-0423](docs/adr/0423-the-licence-page-lists-the-libraries-the-images-carry.md)). Non-Maven components — the Lato font, the base layers of every published image, the public sandbox Keycloak image's Keycloak and Red Hat UBI layers included — are kept in `frontend/oss-bundled-components.json`, and each row that names a base image must match the `FROM` of its Dockerfile ([ADR-0422](docs/adr/0422-the-licence-page-also-lists-the-third-party-layers-of-the-public-sandbox-images.md)).

Operational script contracts and host companion drift are documented in
[`docs/deployment.md`](docs/deployment.md#operational-source-and-drift-contracts); the role and release
checks share the installed-file inventory.

The `technical-support` runtime library owns shared input normalization, decimal limits, exact
integer binding and observation privacy. Each application registers its own adapters (ADR-0366). The internal
mutual-TLS client and the handshake allow-lists live in the `tls-support` runtime library.
Each application decides which services its ports admit (ADR-0439). The shared Rust readiness
probe checks the production management connectors (ADR-0527).
