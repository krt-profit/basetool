> **Doc type:** Living spec — requirements accepted by the owner, built except where a status line
> says otherwise (epic [#2078](https://github.com/krt-profit/basetool/issues/2078)). Last reviewed:
> 2026-11-13.
> **Owner area:** XCH · **Related ADRs:** [ADR-0216](../adr/0216-the-exchange-api-is-a-separate-contract-on-the-ingest-gateway.md),
> [ADR-0217](../adr/0217-third-party-clients-are-public-device-grant-clients-in-a-db-registry.md),
> [ADR-0218](../adr/0218-exchange-sync-semantics.md),
> [ADR-0219](../adr/0219-the-exchange-contract-grows-additively-under-a-path-major-version.md),
> [ADR-0220](../adr/0220-external-clients-see-only-anonymised-org-demand-and-the-location-list.md),
> [ADR-0221](../adr/0221-redis-grows-to-768-mb-and-holds-a-bounded-exchange-partition.md),
> [ADR-0257](../adr/0257-logisticians-read-and-write-their-units-shared-stock-through-the-exchange.md),
> [ADR-0344](../adr/0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md),
> [ADR-0341](../adr/0341-the-p4k-catalogue-leads-a-ship-types-base-data-and-ship-types-match-by-class-name-before-name.md),
> [ADR-0343](../adr/0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md),
> [ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md),
> [ADR-0351](../adr/0351-refinery-orders-are-an-exchange-resource-with-direct-writes.md),
> [ADR-0386](../adr/0386-the-coarse-ship-origin-is-exchanged.md)
> **The bank on the exchange:** its route family, switch, limits and refusal codes live in
> [`bank-exchange.md`](bank-exchange.md) (`REQ-BXCH-*`, [ADR-0354](../adr/0354-bank-resources-on-the-exchange.md)).
> **Job orders on the exchange:** their route family, the two switches and their codes live in
> [`orders-exchange.md`](orders-exchange.md) (`REQ-OXCH-*`).

# External client exchange

## Context & goal

[Approved external clients](../legal/approved-clients.md) let a member keep
blueprints, their stock in the Lager and their ships in step between that program and the
Basetool, and read what their own units still need. A Logistician of a unit can also read and keep
that unit's shared stock (REQ-XCH-042…046, ADR-0257), and a client can create, change, pick up,
cancel and delete the member's own refinery orders and book a pickup's yield into stock
(REQ-XCH-051…056, ADR-0351, epic #3163). It does so only through the **exchange API**
on the ingest gateway, never through the backend API. This spec states what must hold; the ADRs
above say why. The work is tracked in epic #2078; each requirement names the work package (WP) and
sub-issue that implements it.

> [!note] Each requirement's own status line is authoritative
> Each requirement carries its work package; its status line says what is built and what remains,
> and moves in the PR that lands the change, together with its **Enforced by** test. The exchange
> is live since 2026-09-28 (WP 6, #2092). Requirements of other specs that this one changes state it
> in their own text; a callout there marks only what is still planned. The end-to-end runs — an
> installation revoke, a reconnect, a departure, the account check, the corpus round trip, a
> confirmed mass change and an admin suspension — run on the E2E stack
> (`ExchangeConnectionsE2eTest`, `ExchangeSyncE2eTest`, `ExchangeDepartureE2eTest`).

## Requirements

### REQ-XCH-001 — One exchange surface on the ingest gateway

> [!note] Amended 2026-11-12 (ADR-0268, ADR-0269) — no allowlist to stay off
> The backend is internal-only, so the exchange layer and the member controls have no `api.*`
> allowlist to stay off, and the test that held them off it
> (`ExternalContractTest.theExchangeStaysOffTheApiVhost`) went with the app. The route paragraph and
> the acceptance line say so; git keeps the text.

The exchange API is served by the ingest gateway at `/exchange/v1/**`
(`https://ingest.profit-base.online/exchange/v1`). The table covers the routes outside the bank.
The [bank contract](bank-exchange.md) specifies its accounts, bookings, requests and staff queue.

| Method & path | Scope | Purpose |
| --- | --- | --- |
| `GET /exchange/v1` | `exchange.connect` | service document: API version, capabilities granted to this token, limits, deprecations, docs URL (the documentation site, `app.exchange.docs-url`, default `https://krt-profit.github.io/basetool/`), minimum client version |
| `GET /exchange/v1/openapi.json` | anonymous | the committed OpenAPI 3.1 document, served as a static file; its `servers` names the production gateway only (ADR-0424) |
| `GET /exchange/v1/schemas/<name>.schema.json` | anonymous | the committed JSON Schemas, served at their `$id` (REQ-XCH-011) |
| `POST /exchange/v1/me/installation` | `exchange.connect` | label this installation (REQ-XCH-007) |
| `POST /exchange/v1/me/account-check` | `exchange.connect` | RSI-handle check (REQ-XCH-031) |
| `POST /exchange/v1/catalog/resolve` | the read scope of the catalogue domain its `kind` resolves (REQ-CATX-028) | resolve item references (REQ-XCH-012) |
| `GET /exchange/v1/catalog/locations` | `exchange.catalog.starmap.read` (REQ-CATX-028) | the Lager's non-hidden locations (REQ-XCH-018) |
| `GET /exchange/v1/catalog/<domain>` · `…/v/<version>/<n>` | `exchange.catalog.<domain>.read` | a catalogue domain's snapshot entry point and pages (REQ-CATX-001…027, [catalogue-exchange.md](catalogue-exchange.md)) |
| `GET /exchange/v1/loaner-matrix` | `exchange.hangar.read` | the loaner pairs the Basetool grants and the possible loaners (REQ-XCH-059) |
| `GET /exchange/v1/me/blueprints` · `POST …/changes` | `exchange.blueprints.read` / `.write` | REQ-XCH-015 |
| `GET /exchange/v1/me/stock` · `POST …/changes` | `exchange.stock.read` / `.write` | REQ-XCH-016 |
| `GET /exchange/v1/me/ships` · `POST …/changes` | `exchange.hangar.read` / `.write` | REQ-XCH-017 |
| `GET /exchange/v1/me/loaners` · `POST …/changes` | `exchange.hangar.read` / `.write` | REQ-XCH-058, REQ-XCH-060 |
| `GET /exchange/v1/me/loadouts` · `GET …/{id}/resolved` | `exchange.loadouts.read` | REQ-LXCH-003, REQ-LXCH-004 |
| `POST /exchange/v1/me/loadouts/changes` | `exchange.loadouts.write` | REQ-LXCH-006 |
| `GET /exchange/v1/me/loadouts/{id}/notes` · `POST …/notes/changes` | `exchange.loadouts.notes` | REQ-LXCH-007 |
| `POST /exchange/v1/me/loadouts/{id}/share` · `POST …/share/end` | `exchange.loadouts.share` | REQ-LXCH-009 |
| `POST /exchange/v1/share-codes/open` | `exchange.loadouts.read` or `exchange.traderoutes.plan` | REQ-LXCH-009 |
| `POST /exchange/v1/me/loadouts/take-over` | `exchange.loadouts.write` | REQ-LXCH-009 |
| `GET /exchange/v1/me/refinery-orders` · `POST …/changes` | `exchange.refinery.read` / `.write` (+ `exchange.refinery.store` for store lines) | REQ-XCH-051, REQ-XCH-052, REQ-XCH-053 |
| `GET /exchange/v1/me/store-choices/receivers` · `…/job-orders?material=` | `exchange.refinery.store` | REQ-XCH-054 |
| `GET /exchange/v1/me/org-demand` | `exchange.demand.read` (+ `exchange.demand.details`) | REQ-XCH-018, REQ-XCH-047 |
| `GET /exchange/v1/me/org-units` | `exchange.orgunits.read` | REQ-XCH-048 |
| `GET /exchange/v1/me/patch-change` · `POST …/home-location` | `exchange.patch.read` / `.write` (`.write` granted only with `.read`) | REQ-PATCH-050…053 ([patch-change.md](patch-change.md)) |
| `GET /exchange/v1/org-stock` | `exchange.orgstock.read` (+ `exchange.orgstock.details`) | REQ-XCH-042, REQ-XCH-043 |
| `POST /exchange/v1/org-stock/changes` | `exchange.orgstock.write` | REQ-XCH-045 |
| `GET /exchange/v1/org-stock/members?unit=` · `…/targets?unit=&material=` | `exchange.orgstock.write` | REQ-XCH-045 |
| `POST /exchange/v1/me/drafts/blueprints` · `…/drafts/refinery-orders` | `exchange.drafts.blueprints` / `.refinery` | REQ-XCH-019 |
| `GET /exchange/v1/job-orders` | `exchange.joborders.read` | REQ-OXCH-002, REQ-OXCH-003 ([orders-exchange.md](orders-exchange.md)) |
| `GET /exchange/v1/job-orders/create-options` · `POST /exchange/v1/job-orders` | `exchange.joborders.write` | REQ-OXCH-004, REQ-OXCH-005 ([orders-exchange.md](orders-exchange.md)) |
| `POST /exchange/v1/job-orders/{id}/cancel` | `exchange.joborders.write` | REQ-OXCH-005, REQ-OXCH-006 ([orders-exchange.md](orders-exchange.md)) |
| `POST /exchange/v1/job-orders/{id}/target` | `exchange.joborders.write` | REQ-OXCH-005, REQ-OXCH-007 ([orders-exchange.md](orders-exchange.md)) |
| `POST /exchange/v1/job-orders/{id}/comment` | `exchange.joborders.write` | REQ-OXCH-005, REQ-OXCH-008 ([orders-exchange.md](orders-exchange.md)) |
| `GET /exchange/v1/trade-routes/catalog` · `…/settings` | `exchange.traderoutes.plan` | REQ-TXCH-007, REQ-TXCH-008 ([trade-routes-exchange.md](trade-routes-exchange.md)) |
| `POST /exchange/v1/trade-routes/jobs/search` · `GET …/jobs/{id}` · `POST …/jobs/{id}/stop` | `exchange.traderoutes.plan` (+ `exchange.hangar.read` for a hangar ship, + `exchange.loadouts.read` for a stored loadout) | REQ-TXCH-009…013 ([trade-routes-exchange.md](trade-routes-exchange.md)) |
| `POST /exchange/v1/trade-routes/jobs/open-saved` · `…/open-shared` | `exchange.traderoutes.plan` (+ `exchange.traderoutes.read` for a saved route, + `exchange.hangar.read` for a hangar ship, + `exchange.loadouts.read` for a stored loadout) | REQ-TXCH-014 ([trade-routes-exchange.md](trade-routes-exchange.md)) |
| `POST /exchange/v1/trade-routes/jobs/replan` · `…/optimise` · `…/candidates` · `…/alternatives` | `exchange.traderoutes.plan` (+ `exchange.hangar.read` for a hangar ship, + `exchange.loadouts.read` for a stored loadout) | REQ-TXCH-015, REQ-TXCH-016 ([trade-routes-exchange.md](trade-routes-exchange.md)) |
| `GET /exchange/v1/trade-routes/saved-routes` · `GET …/{id}` | `exchange.traderoutes.read` | REQ-TXCH-017 ([trade-routes-exchange.md](trade-routes-exchange.md)) |
| `POST /exchange/v1/trade-routes/saved-routes` · `POST …/{id}/label` · `…/content` · `…/delete` | `exchange.traderoutes.write` | REQ-TXCH-017 ([trade-routes-exchange.md](trade-routes-exchange.md)) |
| `GET /exchange/v1/trade-routes/flight` · `GET …/flight/history` · `POST …/flight` · `…/flight/position` · `…/flight/loading-jobs/{id}` · `…/flight/marks` · `…/flight/undo` · `…/flight/redo` · `…/flight/finish` · `…/flight/abandon` · `…/flight/history/{id}/delete` | `exchange.traderoutes.fly` | REQ-TXCH-018 ([trade-routes-exchange.md](trade-routes-exchange.md)) |
| `GET /exchange/v1/trade-routes/stop-ratings` · `GET …/stop-ratings/mine` | `exchange.stopratings.read` | REQ-TXCH-017 ([trade-routes-exchange.md](trade-routes-exchange.md)) |
| `POST /exchange/v1/trade-routes/stop-ratings/reports` · `POST …/reports/{id}/delete` | `exchange.stopratings.write` | REQ-TXCH-017 ([trade-routes-exchange.md](trade-routes-exchange.md)) |

The three `org-stock` rows are built: the read, as a snapshot and a feed (REQ-XCH-042), with
`exchange.orgstock.details` (REQ-XCH-043), the writes `book-in`, `book-out`, `sell`,
`move-location`, `move-holder`, `move-pool`, `note`, `stolen` and the earmark ops, the roster and
the targets (REQ-XCH-045). `exchange.demand.details` adds the orders of the member's Logistician
units to the org demand (REQ-XCH-047).

The refinery-order rows are built: the read (REQ-XCH-051), the change set with `create`,
`update`, the goods ops (REQ-XCH-052), `pickup` with and without store lines (REQ-XCH-053),
`cancel` and `delete` (REQ-XCH-055), and the two store-choice reads (REQ-XCH-054).

The job-order rows are built for the snapshot of the member's job-order set (REQ-OXCH-003), for
the create options and the create of an aUEC order (REQ-OXCH-004), for its cancel (REQ-OXCH-006),
for its target change (REQ-OXCH-007) and for its comment change (REQ-OXCH-008); their backend
paths `/api/v1/exchange/job-orders`, `/api/v1/exchange/job-orders/create-options`,
`/api/v1/exchange/job-orders/{id}/cancel`, `/api/v1/exchange/job-orders/{id}/target` and
`/api/v1/exchange/job-orders/{id}/comment` are on the acting list, the job-order family switch
gates them and the writes switch the create, the cancel, the target change and the comment change
(REQ-OXCH-009).

The trade-route rows are built; their backend paths lie below `/api/v1/exchange/trade-routes`, are
listed one by one on the acting list, and the route tool's switch gates them (REQ-TXCH-001).

Every route is deny-by-default, uses only `GET` or `POST` (the ingest bot filter admits nothing
else), and no route path collides with a prefix or suffix the bot filter blocks. The backend's
exchange layer (`/api/v1/exchange/**`) is reachable only from the gateway's service identity; the
member controls (`/api/v1/connected-apps/**`) only from the member's own browser session. Neither
has a public route of its own, because the backend is internal-only (ADR-0268), and nothing of the
exchange lives under `/api/v1/me/`.

**Acceptance**

- [x] `IngestEndpointSurfaceTest` pins the exchange routes and methods; a test checks every route
  against `BotProtectionFilter`'s method, prefix and suffix lists (`ExchangeRouteBotCompatibilityTest`,
  every route of the committed OpenAPI document and every schema URL).
- [x] A test proves the gateway identity cannot reach `/api/v1/connected-apps/**`, and a browser
  session cannot reach `/api/v1/exchange/**` (`ConnectedAppsControllerTest`: the gateway and the app
  are refused; `ExchangeCatalogControllerTest`: an `ADMIN` browser session is refused, and so is the
  gateway without an acting member).
- [x] ~~The `api.*` allowlist test fails if an exchange or connected-apps path is added
  (`ExternalContractTest.theExchangeStaysOffTheApiVhost`).~~ — moot: the API vhost and its
  allowlist are gone (ADR-0268), and the test with them (ADR-0269).

**Status:** built — WP 3.2 (#2082), WP 3.1 (#2083)

### REQ-XCH-002 — A client is approved publicly, for capabilities, case by case

A client is approved by a public issue plus a PR that adds it to `docs/legal/approved-clients.md`
(created with WP 4.6); the merge is the approval. The
criteria are applied case by case (closed source possible): token storage per REQ-XCH-027, DPoP
per REQ-XCH-006, a published privacy statement and a security contact. Code signing of releases is
recommended, not required. A reported token-handling flaw must be fixed within **7 days**, or the
client is suspended. The list document sits outside the terms' consent hash, so list changes
need no new consent (REQ-SEC-028).

**Acceptance**

- [x] `docs/legal/approved-clients.md` exists, is linked from the terms clause (REQ-SEC-027) and
  lists client id, product, maintainer contact, capabilities and the approval issue and PR.
  *The terms clause links it since the go-live (2026-09-28, #2092), and its first entry is the SC
  Extractor, `basetool-sc-extractor`, from 2.10.0 with `connect`, `drafts.*` and `blueprints.*`
  (owner decision 2026-09-28). At go-live the platform included the then-supported Android app;
  ADR-0268 retired it. The web interface, including its installed PWA, belongs to the platform
  under REQ-SEC-027. The list records the approved capabilities separately from the registry's
  runtime state.*
- [x] An approval may hold from a Basetool release instead of a client version. *VerseKit's
  job-order scopes are approved from Basetool 1.27.0, under both job-order criteria, and name no
  VerseKit version; VerseKit uses them once it ships its job-order area (owner decision 2026-11-24,
  #3655).*
- [x] `docs/exchange/onboarding.md` states the criteria, the issue template and the fix deadline.
  *The template is `.github/ISSUE_TEMPLATE/exchange-client-application.yml`.*
- [x] In both languages, section 13 of the privacy notice (`privacy.s13.*`) describes the data an
  approved client receives on the member's device, the privacy statement of a third-party provider,
  and how to disconnect and undo. Consent covers all displayed permissions together. The notice
  distinguishes ending a share in the hangar from undo under Connected applications and names
  booking requests and job-order changes among the exclusions from the journal and undo
  (REQ-XCH-022). Section 18 gives the retention periods for disconnected installations
  and revoked clients. Section 14 (`privacy.s14.b1`) describes the operator's discontinued SC Extractor
  for members who still use an approved installation, including draft review and the optional direct
  blueprint sync. The [approval record](../legal/approved-clients.md) identifies the provider and
  approved versions. For loadouts the notice explains access to private notes, opening a code,
  ending a share and retention of client links. See `PrivacyControllerTest` methods
  `rendersTheConnectedApplicationsSection` and `namesWhatAConnectedApplicationDoesWithLoadouts`
  and [processing activities A10 and A11](../privacy/processing-activities.md).

The third-party pages are `docs/exchange/`, published on GitHub Pages at
`https://krt-profit.github.io/basetool/` for developers only, and entirely in English — no German at
all (owner decision 2026-09-27): Basetool pages and controls go by the English web app's names
(„Verbundene Anwendungen" is *Connected applications*, the Lager the *warehouse*, the Materialbörse
the *Material Exchange*), and German test data stays only in the conformance fixtures under
`examples/`. `.github/workflows/exchange-docs.yml`, on every change to the pages, the OpenAPI
document or the schemas, checks that each relative link stays on the site and resolves — an anchor
to one of the target page's headings, with the id kramdown's GFM parser gives it — and that no
umlaut, sharp s or German low quotation mark appears in the site's sources, the OpenAPI document or
the schemas outside those fixtures (`check_exchange_docs_links.py`), lints the Markdown, renders the OpenAPI document into a
static reference from the committed schemas (`prepare_exchange_reference.py` and the Redoc bundle of
a pinned `redoc` release, checked against its npm integrity), copies the document and the schemas
beside it, builds the site with Jekyll, whose edit links point at `docs/exchange/` on `main`, and
opens the built reference in headless Chrome, failing unless the document's title and a menu entry
for each of its tags are drawn (`check_exchange_reference_render.py`); a pull request builds, only
`main` deploys, and only the deploy job holds `pages: write` and `id-token: write`. The same
checks, the Jekyll build and the browser check aside, run locally in `./gradlew check` as `:frontend:checkExchangeDocs`
(the link and German-text check and its self-test, markdownlint from the same lockfile through the
frontend's Node, the DPoP reference's tests and the reference preparation with its self-test; Python
on `PATH` as `python3`, `python` on Windows, or `-PpythonExecutable`), so a page that would fail the
workflow fails the build first.

The site wears the DAS KARTELL design system (REQ-UI-001, REQ-UI-003, REQ-UI-019), not a stock
Jekyll theme: its own layouts under `docs/exchange/_layouts/` put every page — the generated schema
index and the reference included — under one header with the Basetool mark and links to the docs,
the reference and the repository, a section navigation from `docs/exchange/_data/navigation.yml`
(a sidebar on wide screens, a „Contents" drawer from 1024 px down), heading anchors and scrollable
tables, and a footer with „Improve this page" (hidden on generated pages), the licence, the security
policy and the issue tracker. It is dark-only and loads nothing from another origin: the Lato WOFF2
files and the `basetool-*` marks are copied from the frontend at build time, so the repository holds
one copy of each. The reference is a Jekyll page (`layout: reference`) that loads Redoc 3 as an ES
module (`docs/exchange/assets/js/reference.js`), with its telemetry off and only the copy action of
its page actions, and sets Redoc's CSS variables from the stylesheet's design tokens
(`docs/exchange/assets/css/reference.css`). Its Content Security Policy admits the site's own origin
only, so the bundle cannot fetch from Redocly's hosts either; when the bundle does not load, the
page says so and links the OpenAPI document and the schemas.
**One owner-approved deviation from REQ-UI-004** (@greluc, 2026-09-27): code blocks (`pre`) and
Redoc's JSON and code samples use the generic system `monospace` (the `--font-code` token), because
column-aligned code does not read in a proportional face; inline code and everything else stay
Lato. `check_exchange_docs_links.py` also fails a navigation entry whose page does not exist, and the
preparation script's self-test fails when the reference layout stops loading the bundle or the theme
reads a token no stylesheet defines; the browser check fails when the theme sets a variable the
bundle does not use.

**Status:** the list, the onboarding page, the application template and the documentation site with
its overview, formats, errors, versioning, changelog and authentication pages, and the MIT-licensed
DPoP reference `docs/exchange/dpop-reference/` (stdlib Python, CNG and OpenSSL 3 through `ctypes`,
its tests run by `exchange-docs.yml`), the resource pages, the sync guide, the sandbox page and the
quick start are built — WP 4.6 (#2090), WP 2.3 (#2099); the terms link, the SC Extractor's list
entry and the privacy notice — WP 6 (#2092), in force from 2026-09-28

### REQ-XCH-003 — The client registry lives in the backend database and is mirrored fail-closed

The registry (`exchange_client`: client id, display name, status `ACTIVE`/`SUSPENDED`, granted
capabilities, minimum client version, rate-limit overrides, contact URL, `version`) and the global
exchange switch are stored in the backend database and managed by `ADMIN` only. The backend
mirrors them into Redis under `exchange:*` with a version and a timestamp, rewrites the mirror on
startup and reconciles it every 60 s. Restrictive changes (suspend, capability removal, global
switch off, revocations) are written to Redis **before** the database commit and fail the action if
the mirror write fails; permissive changes are written **after** the commit. The gateway reads the
mirror through a cache of at most 5 s and refuses every exchange request when it cannot read it or
the revocations (`503 REGISTRY_UNAVAILABLE`) or when the switch is off (`503 EXCHANGE_DISABLED`),
each with `Retry-After: 30`. Within that cache's five seconds the gateway may still admit a request
for a client just suspended, unregistered or cut off by the switch; the backend's `@exchangeGate`
then refuses it with the **same** code and status the gateway would have answered
(`403 CLIENT_SUSPENDED`, `403 CLIENT_NOT_ALLOWED`, `503 EXCHANGE_DISABLED`), and the gateway relays
it unchanged (REQ-XCH-025), so a client never sees one situation under two codes. *Corrected
2026-09-28: the backend answered these as a generic `403`, which reached the client as
`NOT_PERMITTED` (E2E run 36388920243).*

**How the backend keeps the mirror** (WP 3.1). The tables are `exchange_client`,
`exchange_client_capability` and the single-row `exchange_settings` (`V248`); the switch starts
**off**. The mirror is **one JSON document** under `exchange:registry`:
`{schemaVersion: 1, revision, writtenAt, enabled, clients: {<clientId>: {displayName, status,
capabilities[], minClientVersion, requestsPerMinute, writesPerDay, catalogMemberRequestsPerMinute,
catalogClientRequestsPerMinute, catalogTransfersPerDay}}}`, the capabilities as their
scope strings, sorted. `revision` comes from the database sequence `exchange_registry_revision_seq`,
so it grows across restarts. Every registry change and every mirror write first takes the row lock
on `exchange_settings`, so a mirror write never overtakes an open change. A change that takes
access away writes the **restrictive combination** of before and after (switch on only if on in
both, a client suspended in either is suspended, capabilities intersected, a new client left out)
before its commit; a failed write fails the change with `502` and changes nothing. After the
transaction completes — committed or rolled back — the committed state is written again; a failure
there is counted and left to the reconcile, which compares the content (not `revision` and
`writtenAt`) at startup and every 60 s (`app.exchange.mirror.reconcile-interval`) and rewrites a
differing, missing or unreadable document — always **after** it has repaired the revocation mirror
(REQ-XCH-008), and not at all when that repair failed, so an emptied Redis never holds a registry
without the deny list and revocations it must enforce (`ExchangeRegistryReconcileTaskTest`). The mirror is written only while
`APP_EXCHANGE_MIRROR_ENABLED=true`. While it is off nothing is mirrored, and a start switches off a
document an earlier run left behind (`ExchangeRegistryMirrorClosure`, once when the application is
ready): the document has no expiry, so it would otherwise keep admitting clients. It is rewritten
with the same clients, `enabled: false` and a new revision, through the backend user's own `GET` and
`SET`, so the gateway refuses every exchange request `503 EXCHANGE_DISABLED` — or `503
REGISTRY_UNAVAILABLE` when there never was a document. A failed attempt is counted as
`basetool_exchange_mirror_writes_total{phase="switched_off",outcome="failed"}`
(`ExchangeMirrorWriteFailed`) and does not stop the start. A document's age is no signal here: the
backend rewrites it only when the registry changes, so `writtenAt` can be days old on a healthy
mirror, and the gateway's `basetool_exchange_registry_mirror_age_seconds` measures its last
successful read instead. The backend's own gate needs none of this: it reads the switch, the
client, the installation and the client revocations from the database (REQ-XCH-008). *Corrected
2026-09-28 (security review G5, L2): this said the gateway refuses every exchange request while
mirroring is off, which held only until a document had once been written.*

**What a registry entry may hold** (security review 2, L6). The display name reaches Keycloak's
consent page, the member page and the connection notification, so it is Latin letters, ASCII digits,
the plain space and the punctuation `.,:;!?'&()+/_-`, starts with a letter or digit and is already in
NFKC form — no control, format (`Cf`) or bidi character, no foreign-script look-alike, no full-width
letters — and it never contains „Basetool", compared without case, accents, spaces or punctuation
(`400`, „Der Anzeigename darf nicht „Basetool" enthalten …"). `requestsPerMinute` is at most **1200**
and `writesPerDay` at most **5000**, ten times the gateway defaults of 120 and 500 (REQ-XCH-023);
`catalogMemberRequestsPerMinute`, `catalogClientRequestsPerMinute` and `catalogTransfersPerDay` are
at most **600**, **6000** and **100**, ten times the catalogue defaults (REQ-CATX-014); the
admin form carries the same bounds. A client id equal to one of the Basetool's own clients, as the
backend is configured with them — the ingest gateway (`app.security.ingest-gateway.client-ids`), the
web login (`app.exchange.connected-apps.web-client-ids`, `app.exchange.change-source.web-client-ids`),
the app (`app.exchange.change-source.app-client-ids`, `app.security.partial-role-scope.client-ids`) and
the backend's Keycloak admin client (`app.keycloak.sync.client-id`) — is refused `400` (the
provisioner reserves the same ids). The SC Extractor's `basetool-sc-extractor` is deliberately not
reserved: it joins the exchange as a registry client of its own at the go-live.

**Acceptance**

- [x] The display-name rules, the limit bounds and the first-party ids are refused with a localized
  `detail` (`ExchangeDisplayNamesTest`, `FirstPartyClientIdsTest`,
  `AdminExchangeRegistryControllerTest`).
- [x] Tests for both write orders, a failed mirror write, the reconcile healing a divergence, and
  the gateway's fail-closed read. *Backend: `ExchangeRegistryMirrorIntegrationTest` against a real
  Redis under the backend's ACL user, and `ExchangeRegistrySnapshotTest` (WP 3.1). Gateway:
  `ExchangeRegistryReaderTest` — a missing document, an unknown `schemaVersion`, garbage and an
  unreachable Redis all fail closed, a failed read is not cached — and `ExchangeGateTest`, which
  answers them `503 REGISTRY_UNAVAILABLE` with `Retry-After` (WP 3.2).*
- [x] A start with mirroring off switches off a document left behind, keeping its clients, under
  the backend's ACL user; a missing or already switched-off document is left alone, and a refused
  read is counted without failing the start. *`ExchangeRegistryMirrorClosureTest` (security review
  G5, L2).*
- [x] Every registry change writes an audit event in „Verbundene Anwendungen" and fires the
  `ExchangeRegistryChanged` alert.
- [x] The admin page *Administration → Verbundene Anwendungen* (`/admin/exchange-clients`)
  registers, edits, suspends and activates clients and flips the switch in place; suspending, either
  direction of the switch and granting a client more capabilities each ask for confirmation first.
  *`AdminExchangeClientsPageControllerMvcTest`, `AdminExchangeClientsE2eTest`; that the gateway
  follows — `403 CLIENT_SUSPENDED` after a suspension on the page, answered again after the
  reactivation — `ExchangeConnectionsE2eTest.anAdminSuspensionAndReactivationReachTheGateway`,
  which requires the first refusal and every refusal until the reactivation reaches the gateway
  to be `403 CLIENT_SUSPENDED`, whichever side gave it.*
- [x] Each confirmation on the page labels its button with the action it confirms — „Erweitern",
  „Sperren", „Ausschalten", „Einschalten", „Zurücknehmen" (EN: Grant, Suspend, Turn off, Turn on,
  Undo) — from its own `admin.exchangeClients.*.ok` key; none reads „Löschen", since none deletes.
  *`AdminExchangeClientsPageControllerMvcTest.eachConfirmationNamesItsOwnAction`,
  `AdminExchangeClientsE2eTest`.*
- [x] The registry table fits the page width on a desktop screen — its headers wrap and a row's
  actions stack — and every capability checkbox in the form keeps one size, however long its
  label. *Page stylesheet `admin-exchange-clients.css`; not gated by a test.*
- [x] The backend's gate refuses a suspended or unregistered client and a switched-off exchange
  with the gateway's code and status, and the gateway relays them unchanged. *Backend
  `ExchangeGateTest`, `ExchangeCatalogControllerTest`; gateway `ExchangeRelayTest`,
  `ExchangeControllerTest`.*
- [x] Each client shows its connected members and last activity, counted over live installations
  only (`GET /api/v1/connected-apps/admin/clients/usage`: not revoked, and not seen last before the
  member disconnected the client); the error rate per client is linked in Grafana
  (`APP_GRAFANA_OPERATIONS_DASHBOARD_URL`, owner decision 2026-09-27). *`AdminExchangeClientUsageTest`,
  `AdminExchangeClientsPageControllerMvcTest`.*
- [x] Every switch is one `ExchangeSwitch` constant in the backend (its mirror member, its audit
  event, notice and metric action, and for an area switch its `ExchangeSettingsRepository` write and
  its admin path `/api/v1/connected-apps/admin/settings/<segment>`) and one `ExchangeSwitchRefusal`
  the backend's `ExchangeGate` checks in the constants' order (the requests it covers, its gate
  refusal reason, its `503` code and its family's refusal counter); every area switch is also one
  `AreaSwitch` in the gateway (its mirror member, the routes it stops, its `503` code and detail)
  and one `ExchangeAreaSwitch` on the admin page (its relay path
  `/admin/exchange-clients/settings/<segment>`, its card and its bundle keys). The mirror document
  carries one boolean per switch, `enabled` first, in declaration order; a document without one
  reads that switch as off. Each constant round-trips its mirror member, its endpoint and the
  snapshot. *`ExchangeSwitchRoundTripTest`, `AdminExchangeRegistryControllerTest`,
  `AreaSwitchOpenApiTest`, gateway `AreaSwitchRoundTripTest`,
  `AdminExchangeClientsPageControllerMvcTest`.*

**Enforced by:** `ExchangeRegistryMirrorIntegrationTest`, `ExchangeRegistryMirrorClosureTest`,
`ExchangeRegistrySnapshotTest`, `ExchangeSwitchRoundTripTest`, `AreaSwitchRoundTripTest`,
`AdminExchangeRegistryControllerTest`, `AdminExchangeClientsE2eTest`, `ExchangeConnectionsE2eTest`,
`RedisAclBackendIntegrationTest`,
`RedisAclIngestIntegrationTest`, `monitoring/prometheus/tests/exchange_registry_alerts_test.yml` ·
**Code:** `ExchangeRegistryService`, `ExchangeRegistryMirrorSync`, `RedisExchangeRegistryMirror`,
`ExchangeRegistryReconcileTask`, `AdminExchangeRegistryController` · **Status:** registry, admin
API and mirror built — WP 3.1 (#2083); the gateway's read — `ExchangeRegistryReader`, a
five-second cache (`app.exchange.registry-cache-ttl`, validated to lie between 0 and 5 s so a
configuration cannot stretch a suspension's delay, `ExchangeGatewayPropertiesTest`) of the
`app.exchange.registry-key` document — built with WP 3.2 (#2082); the admin page built — WP 4.5 (#2087)

### REQ-XCH-004 — Capabilities are OAuth scopes, enforced at the gateway and re-checked at the backend

The capabilities are `exchange.connect` (base: service document, installation label, account
check), `exchange.blueprints.read` / `.write`, `exchange.stock.read` / `.write`,
`exchange.hangar.read` / `.write`, `exchange.demand.read` / `.details`, `exchange.orgunits.read`,
`exchange.orgstock.read` / `.details` / `.write`, `exchange.refinery.read` / `.write` / `.store`,
`exchange.drafts.blueprints` and `exchange.drafts.refinery`. A `.details` capability only widens the answer of its `.read` route and
needs it; it opens no route of its own. A request passes only if the route's scope is in the token **and**
granted to the client in the registry (`403 SCOPE_MISSING`); the backend's exchange layer checks
the relayed capabilities again (`@PreAuthorize("@exchangeGate.allows(…)")`). Each scope stamps the
`basetool-ingest` audience, and the gateway enforces that audience on exchange routes in code, not
only by property.

`exchange.refinery.store` is no `.details` capability: it gates the two store-choice reads of its
own (REQ-XCH-054) and is required, beside `.write`, for every change set that holds a `pickup` with
store lines (REQ-XCH-053).

Loadouts add `exchange.loadouts.read` / `.write` / `.notes` / `.share`;
`.read` is granted only with `exchange.hangar.read`, the other three only with `.read`
([REQ-LXCH-002](loadouts-exchange.md#req-lxch-002--four-scopes-each-with-its-consent-line)).

Trade routes add `exchange.traderoutes.plan` / `.read` / `.write` / `.fly` and
`exchange.stopratings.read` / `.write`. No client but the sandbox's `sandbox-client` is
granted them; each `.write` is granted only with its `.read`
([REQ-TXCH-002](trade-routes-exchange.md#req-txch-002--six-scopes-each-with-its-consent-line)).

**Acceptance**

- [x] Gate tests for a scope missing from the token, a scope not granted in the registry, and a
  wrong audience with the audience property blank. *The gateway requires `aud` ∋ `basetool-ingest`
  on exchange routes in code (`ExchangeDpopGateTest`); a route passes only when its capability is
  both in the token and granted in the registry; `catalog/resolve` needs the scope of its `kind`,
  and until the catalogue scope transition ends `catalog/resolve` and `catalog/locations` also
  pass a client with any other such capability (REQ-CATX-028; `ExchangeGateTest`,
  `CatalogScopeTransitionTest`). `ExchangeRoutes` holds the route table,
  `ExchangeRoutesContractTest` pins it to the committed OpenAPI document route for route and scope
  for scope, and a path or method it does not list is `404 NOT_FOUND`.*
- [x] ArchUnit: every exchange controller method carries the exchange gate
  (`ArchitectureTest.everyExchangeControllerMethodCarriesTheExchangeGate`).

**How the backend checks** (WP 3.1). `@exchangeGate.allows('<scope>', authentication)` — or
`allowsInTransition('<scope>', authentication)` and `allowsResolve(kind, authentication)` for
the two routes of the catalogue scope transition (REQ-CATX-028) — passes only an acting member
relayed for an external client whose authorities hold `ROLE_EXCHANGE_MEMBER`, while the global
switch is on, the client is in the registry and `ACTIVE`, neither the installation nor — after the
token was issued — the client is disconnected (REQ-XCH-008), and the scope was both relayed (the
`XCH_CAPABILITY:<scope>` authority) and granted to the client. Every refusal is counted as
`basetool_exchange_gate_refused_total{reason}`. A relayed request it refuses is answered as an
`ExchangeProblemException` with the code and status the gateway's `ExchangeGateFilter` gives the
same situation — `503 EXCHANGE_DISABLED`, `403 CLIENT_NOT_ALLOWED`, `403 CLIENT_SUSPENDED`,
`401 INSTALLATION_REVOKED`, `401 CLIENT_REVOKED`, `403 SCOPE_MISSING`, and `503
REGISTRY_UNAVAILABLE` for revocations it cannot read (REQ-XCH-025); only a caller that is not a
relayed acting member gets the generic `403`.

**Status:** built — the scopes (WP 2.2, #2081), the registry's per-client grants
(`ExchangeCapability`, WP 3.1) and the backend's `ExchangeGate` (WP 3.1, #2083), and the gateway
check (`ExchangeGateFilter`, WP 3.2, #2082)

### REQ-XCH-005 — Every third-party client is a public, consent-gated device-grant client

Each product has its own public Keycloak client: device grant only, `consentRequired`,
`fullScopeAllowed` off, no PII protocol mappers and none of the realm's default `profile`, `email`
or `roles` scopes, `exchange.connect`, `offline_access` and every capability scope optional, the
device code living 600 s at a pinned polling interval, and `dpop.bound.access.tokens` on. Clients
request `offline_access`, because a device login joins the member's browser SSO session and a web
logout would otherwise disconnect every client (owner decision 2026-09-26). Every session of such a
client, offline or online, ends after 30 days without use and 90 days at the latest: the provisioner
pins `client.offline.session.*` and `client.session.*` on the client, so a client that omits
`offline_access` does not inherit the realm's 180-day SSO session (owner decision 2026-09-28,
ADR-0217 amendment). An offline token needs the member to hold the `offline_access` realm role
within the client's scope, and these clients have `fullScopeAllowed` off: the realm's default role
`default-roles-basetool` therefore carries `offline_access` as a composite, and the `offline_access`
client scope maps the role, both converged by the provisioner (owner decision 2026-09-28, ADR-0202
amendment 5). Without the composite the device grant's token request answers `400 not_allowed`.
Of the first-party clients only `basetool-sc-extractor` is offered `offline_access`; the provisioner
withholds it from the others and from the realm's default client scopes, so the realm-wide role
opens offline sessions to the exchange clients alone (owner decision 2026-09-28).
Consent is shown in German, per capability; the three bank scopes carry the consent lines of
REQ-BXCH-001 and the job-order scopes those of REQ-OXCH-001, each with a chip label on the admin
page. Every catalogue domain scope (`exchange.catalog.<domain>.read`) shares one consent line,
`xchConsentCatalogRead`, shown once however many of them a client requests (REQ-CATX-001). The
markers of corrected catalogue values travel with the rows and need no scope or consent line of
their own (REQ-CATX-015). The consent and device
pages use the Basetool theme; the device page warns to enter only codes created on one's own PC.
A `verification_uri_complete` link skips the device page, so for a device login the consent page
carries the same warning and shows the user code for the member to compare with the one on their PC,
and clients show only the bare `verification_uri` (REQ-XCH-027; owner decision 2026-09-27, security
review 2 of #2092, M1). The page after a successful device login does not end the member's way:
it offers „Zum Basetool" to the public origin and „Tab schließen", and when the browser refuses to
close a tab no script opened, it says to close it by hand (owner decision 2026-09-28). The clients
are created by `scripts/provision-keycloak-realm.py`, never by hand.

The first-party SC Extractor is held to the same shape once it has migrated (security finding H1,
owner decision 2026-09-27): its client `basetool-sc-extractor` requires consent, binds access and
refresh tokens to DPoP, carries only `basic` by default and offers only its exchange scopes and
`offline_access`. It loses both ingest scopes, so no extractor token carries `aud=basetool-backend`
any more; before, a phished device code yielded an unbound, refreshable bearer token the backend API
accepted. The provisioner applied this on production only **after** the legacy switch-off
(REQ-XCH-033), because released extractors up to 2.9.1 still needed `extractor-ingest-only` on
`/v1/*`; the go-live did it at S15, and the `/v1` routes are removed since (2026-09-28).

**Acceptance**

- [x] The provisioner's self-test covers the third-party template (withheld scopes removed from an
  existing client too, 30/90-day offline session, owner decision 2026-09-26) and the SC Extractor's
  exchange scopes (`scripts/provision-keycloak-realm.test.sh`, sections 13–15). The extractor
  requests `offline_access` too and gets the same 30/90-day offline session pinned on its client
  (owner decision 2026-09-27). Both clients' online sessions are pinned at 30/90 days as well, and
  section 13 fails without the pin (owner decision 2026-09-28).
- [x] Every member can be issued an offline token by these clients: the provisioner plans, applies
  and verifies `offline_access` as a composite of `default-roles-basetool` and as the role mapped on the
  `offline_access` client scope, and sends neither write to a realm holding both (self-test section
  18, which fails without it; owner decision 2026-09-28, ADR-0202 amendment 5). *Production lacked
  the composite until the owner added it by hand on 2026-09-28, after SC Extractor 2.10.0's sign-in
  was refused `400 not_allowed`; the scope mapping was already there.*
- [x] Neither `basetool-sc-extractor` nor a third-party client keeps a client-level protocol mapper:
  the provisioner plans and applies the removal of any it finds, so the verify pass cannot pass with
  a hand-added `basetool-backend` audience mapper in place (owner decision 2026-09-28, G5-L4 of
  #2092, ADR-0202 amendment 4; self-test section 17).
- [x] The extractor client loses `extractor-ingest` once the extractor has migrated (WP 5.1 / go-live).
  *`basetool-sc-extractor` requires consent, has DPoP-bound tokens, only `basic` by default and
  withholds both ingest scopes and every non-exchange scope; section 16 of the self-test converges a
  client in the former production shape to it. Applied on production with the go-live's provisioner
  run after the legacy switch-off (S15, #2092, 2026-09-28).*
- [x] The theme renders the device page with the phishing warning
  (`login-oauth2-device-verify-user-code.ftl`).
- [x] The success page of a device login offers „Zum Basetool" (`krtHomeUrl`, `/`) and „Tab
  schließen" (`info.ftl`, `js/krt-close-tab.js`, no inline handler); the button stays hidden without
  script, and the hand-close hint appears only when the tab is still open after the click. The E2E
  device login asserts the link, the visible button and the hidden hint on every exchange connection.
- [x] For a device login the consent page shows the phishing warning and the user code, asserted on
  both pages by a theme test. *Keycloak 26.7.4 hands the consent page no user code
  (`OAuthGrantBean` holds the session code, the client and the scopes), so `keycloak-spi`'s login
  forms provider `krt-freemarker` adds it as `krtDeviceUserCode` (ADR-0228,
  `DeviceConsentLoginFormsProviderTest`); `scripts/sandbox-smoke.py` asserts the warning on both
  pages and the code on the consent page against the sandbox Keycloak image, and the same run was
  made through a `verification_uri_complete` link on 2026-09-27.* The E2E device login
  (`ExchangeE2eSupport.approveOnTheDevicePage`) opens the bare `verification_uri`, types the
  `user_code` as a member does, and asserts `#krt-device-phishing-warning` on the code page and
  `#krt-device-consent-warning` with exactly that code in `#krt-device-user-code` on the consent
  page, on every exchange E2E connection (G5-I5 of #2092).
- [x] The consent page starts at its heading, which names the application and which the language switch
  does not cover. The warning and the code below it can be reached by scrolling, and so can the warning of
  the code page. The page does not scroll sideways, also when the name is one very long word. This holds
  on a phone of 360 × 640 px and in a window of 1280 × 720 px, however many permissions the page lists.
  The warning beside the code has the text colour of the box, not a dimmed one. *Every device login of the
  E2E suite, with the permissions of its test client: `ExchangeE2eSupport.approveOnTheDevicePage`.*
- [x] The code page and the consent page show their heading once. *`KeycloakThemeHeadingTest`.* The
  phone flow through sign-in, consent and loadout undo runs on Chromium, Firefox and WebKit in
  pull requests. *`ExchangeConnectionsE2eTest.undoingLoadoutsOnAPhoneNamesTheOneTheMemberShared`.*
- [x] The consent page's intro claims only what the page lists („Die Anwendung erhält nur die unten
  aufgeführten Rechte."), never that the application does not learn name, e-mail or roles, which
  the template cannot know for every client (owner decision 2026-09-28, G5-L1 of #2092, ADR-0228
  amendment 1).
- [x] The client documentation tells clients to show the bare `verification_uri` with the
  `user_code` and never `verification_uri_complete` (`docs/exchange/authentication.md`,
  `client-security.md`, `quickstart.md`, the application template).
- [x] Keycloak 26.7.4's behaviour is observed (WP 0.4, 2026-09-26, a throwaway local Keycloak of the
  pinned image, owner decision to observe locally): a device login joins the browser SSO session
  (same `sid`); a web logout ends it and the next refresh fails `invalid_grant` unless the client
  holds an offline session; removing the consent removes the client from the session, or deletes
  its offline session, at once; an admin logout makes offline tokens stale; the device flow shows
  the consent page on every login, also when consent exists; access and refresh tokens carry
  `cnf.jkt`, and a refresh without a DPoP proof is refused.

**Status:** behaviour observed — WP 0.4; template, scopes and theme pages — WP 2.2 (#2081); the extractor's `extractor-ingest` removal — provisioner and extractor built (#2201, basetool-sc-extractor #69–#71), production apply with WP 6 (#2092); the consent page's warning and user code — built (#2092, M1, ADR-0228)

### REQ-XCH-006 — DPoP is required on every exchange route

A request to an exchange route without a valid DPoP proof bound to the token's `cnf.jkt` is refused
(`401 DPOP_REQUIRED` / `401 DPOP_INVALID`). *(The legacy `/v1/*` routes, which accepted a bearer
token too, are removed since 2026-09-28, REQ-XCH-033.)*

Spring's proof verifier checks `htm`, `htu`, `iat` (30 s skew), the binding to `cnf.jkt`, `ath` and
a replayed `jti`. On exchange routes the gateway also requires a **server nonce** (RFC 9449 §8): a
proof without a current one is answered `401 DPOP_INVALID` with `WWW-Authenticate: DPoP …,
error="use_dpop_nonce"` and a fresh `DPoP-Nonce`, and the client retries once with it. Every answer
past the authentication filter carries the current nonce (`ExchangeTokenGateFilter`, and
`SecurityProblemResponseHandler` for a refused token or proof); the answers written before it — the
bot filter's, the per-IP `429 RATE_LIMITED`, `413 PAYLOAD_TOO_LARGE` and the identity provider's
`503` — and the anonymous contract documents carry none. The nonce check runs after Spring's proof
decoder has parsed the proof and verified its header and signature, and before every claim check: a
proof with a wrong `typ`, an unsupported `alg`, a missing or private `jwk` or a bad signature is
`invalid_dpop_proof` without a challenge. A nonce is stateless — a
five-minute window and its HMAC under a key drawn at startup — and holds for its window and the
next; a restart invalidates them all, which costs a client one retry. A bearer-scheme request, or a
token without `cnf.jkt`, is `401 DPOP_REQUIRED` with the DPoP challenge.

**Which proofs need the nonce.** Only a proof whose target has a readable path outside `/exchange` —
a path the gateway does not serve — skips it; an unparseable target, a target without a path and `/exchange`
itself count as exchange routes (fail closed). A proof without the nonce is refused before the replay
check, so it takes no room in the `jti` cache.

**The `jti` replay cache is partitioned.** Spring's default is one in-memory cache per process of
100 000 entries, shared with the legacy routes, which a hundred member tokens proofing a thousand
times a minute could fill so that every DPoP request was refused (security review 2, L10). The
gateway instead keeps one `DpopProofReplayStore` for the exchange routes and one for every other
path (`path_scope="other"`; `legacy` until the `/v1` routes were removed on 2026-09-28), and inside each counts the live proofs per member (the access token's `sub`; a token without
one by its proof key). A member holds at most `app.exchange.limits.dpop-proofs-per-member` (**600**)
live proofs, a store at most `app.exchange.limits.dpop-proofs-total` (**100 000**). A proof is kept
until its `iat` plus 30 s, so a client at the default 120 requests a minute holds about 60 at once
and 600 covers several clients of one member; filling a store takes more than 160 members at their
cap. A registry `requestsPerMinute` far above the default may need a larger per-member cap.

Capacity checks and proof admission are atomic across members. A duplicate or expired proof
cannot leak or double-release capacity. Expiry indexes remove only expired entries; refusing a
full store with no expired proof does not scan its live entries to determine `Retry-After`.

**The cap has its own answer** (owner decision 2026-09-27). On an exchange route a member over its
cap gets `429 DPOP_PROOF_LIMIT` with `Retry-After`: the whole seconds until the member's earliest
live proof no longer counts, rounded up and at least 1. Before checking the cap, the store drops
that member's expired proofs, so the answer is exact and does not wait for the ten-second sweep.
The refused proof takes no room. The seam: the store's member view remembers why it refused a
proof, and `ExchangeDpopProofValidation.capRefusals` turns Spring's generic replay error into a
`DpopProofLimitError` when that reason is the cap; `SecurityProblemResponseHandler` finds it in the
cause chain.

**A full store has its own answer too** (owner decision 2026-09-28). On an exchange route a proof
refused because the store holds its total cap gets `503 SERVICE_UNAVAILABLE` with `Retry-After`:
the whole seconds until the store's earliest live proof no longer counts, rounded up and at least 1,
read after a sweep of the expired proofs. The refused proof takes no room. It travels the same seam
as a `DpopProofStoreFullError`. A replayed proof stays `401 DPOP_INVALID` with
`error="invalid_dpop_proof"`; every other path, which the exchange error registry does not govern,
keeps that answer for both caps. Refusals are counted as
`basetool_ingest_dpop_replay_refused_total{path_scope,reason}` (`replayed`, `member_cap`, `full`)
and shown on the Exchange and operations dashboards; `IngestDpopReplayCacheFull` fires on any
`full`. The auth-failure counter records the exchange cap as `dpop_proof_limit` and the full store
as `dpop_store_full`, apart from `invalid_dpop_proof`, so `ExchangeDpopProofsFailing` fires on
neither. Sustained cap refusals raise `ExchangeDpopProofLimitSustained` (warning, owner decision
2026-09-28): more than 3 a minute over 10 minutes, for 15 minutes, which a single burst cannot
reach.

**Acceptance**

- [x] Tests for a bearer token, an unbound token, a proof for another key, a replayed proof and a
  missing nonce, and that the retry with the nonce passes (`ExchangeDpopGateTest`,
  `ExchangeDpopNoncesTest`).
- [x] A member at the cap is refused while another member and the other path scope still pass; a
  proof without the nonce stores nothing; an unreadable or pathless target needs the nonce
  (`DpopProofReplayStoreTest`).
- [x] Through the whole gateway, a member over the cap gets `429 DPOP_PROOF_LIMIT` with
  `Retry-After`, a replayed proof still gets `401 DPOP_INVALID`, and another member still passes
  (`ExchangeDpopMemberCapTest`); the store answers the seconds until the member's earliest proof
  expires, drops the member's expired proofs before the cap check and takes no room for a refused
  proof (`DpopProofReplayStoreTest`).
- [x] A full store answers the seconds until its earliest proof expires and takes no room, the
  verifier reports it as `DpopProofStoreFullError` while a replay stays `invalid_dpop_proof`
  (`DpopProofReplayStoreTest`), and the entry point writes `503 SERVICE_UNAVAILABLE` with that
  `Retry-After`, the nonce and no challenge (`SecurityProblemResponseHandlerTest`).

**Enforced by:** `ExchangeDpopGateTest`, `DpopProofReplayStoreTest`, `ExchangeDpopMemberCapTest`, `SecurityProblemResponseHandlerTest` · **Status:** built — WP 3.2
(#2082); the partitioned replay cache and the fail-closed nonce scope — security review 2 (#2092)

### REQ-XCH-007 — Installations are identified by their DPoP key and labelled by the client

An installation is one client on one PC, identified by the thumbprint of its DPoP key. A client
labels it with `POST /exchange/v1/me/installation {label}`. The label has at most 40 characters of
letters, digits, space, `-`, `_` and `.`, is never logged and never written to audit details, and
is always shown after the registered client name. The backend keeps `exchange_installation`
(client, member, thumbprint, label, first and last seen) and gives each installation an opaque id —
never the thumbprint — which the installation response and the service document return, so a
client recognises its own removals in a tombstone's `removedBy.installationId` (asked by the VerseKit
author, owner decision 2026-09-26).

**How it is built** (WP 3.1). The gateway relays the verified key thumbprint as
`X-Exchange-Installation` (honoured like the other relay headers; an exchange call without a
well-formed one is refused as `exchange_installation_invalid`). The backend creates
`exchange_installation` on first sight, moves `last_seen_at` forward at most every five minutes after
each admitted exchange request, and serves `GET` / `POST /api/v1/exchange/me/installation` (the
opaque `installationId`, never the thumbprint). Leading and trailing spaces and controls are trimmed
by the global JSON normalisation; what is left must match the schema's rule after NFC. Homoglyph-only
labels are letters and are accepted: the label is always shown after the registered client name.

**Acceptance**

- [x] Label validation tests, including control, bidi and homoglyph-only input
  (`ExchangeInstallationControllerTest`).
- [x] Log-capture test: the label never appears in any log line (`ExchangeInstallationControllerTest`).
- [x] The installation response and the service document carry the same `installationId`, and a
  tombstone written by that installation names it. *The gateway half is in: `POST
  /exchange/v1/me/installation` checks the label against `installation.schema.json` before the relay
  (a rule-breaking label never reaches the backend), and the service document takes
  `installationId` from the backend's installation of the relayed key (`ExchangeControllerTest`).*
- [x] When the backend refuses the installation lookup with a code a client may see, such as
  `TERMS_NOT_ACCEPTED`, the service document answers that refusal instead of a document without
  `installationId`; only a failed lookup leaves the id out
  (`ExchangeControllerTest.theServiceDocumentAnswersTheMembersRefusalInsteadOfLeavingOutTheInstallation`).
  *The backend keeps the id across first sight and labelling
  (`ExchangeInstallationControllerTest.theInstallationIsCreatedOnFirstSightAndKeepsItsIdWhenLabelled`),
  the service document names it
  (`ExchangeControllerTest.theServiceDocumentNamesTheGrantsLimitsAndInstallation`), and a tombstone's
  `removedBy.installationId` is the removing installation's id
  (`ExchangeBlueprintControllerTest.theFeedAnswersAnAdditionAndATombstoneNamingTheRemovingInstallation`).
  Ticked 2026-09-28.*

**Status:** built — gateway routes WP 3.2 (#2082), the backend's installations WP 3.1 (#2083),
tombstones WP 3.3 (#2083)

### REQ-XCH-008 — Revocation takes effect on the next request

Disconnecting **one installation** puts its key thumbprint on a persistent deny list (database,
mirrored to Redis, kept 90 days — longer than any session of an exchange client can live, online or
offline, since both are capped at 90 days, REQ-XCH-005, ADR-0217 amendments); every token bound to that
key is refused (`401 INSTALLATION_REVOKED`) whatever its `iat`, and reconnecting needs a new key.
Disconnecting **a whole client** removes the member's Keycloak consent for it — which ends its
offline sessions and, for a client with consent, its online sessions — deletes the member's online
sessions that hold only that client, ends the client inside the sessions it shares with other
clients without signing the member out of those, and **then** stores a revocation timestamp per
(client, member),
read after Keycloak answered. A token of an earlier connection is refused (`401 CLIENT_REVOKED`): an
offline token (scope `offline_access`) issued at or before the timestamp, and any other token whose
`auth_time` — the sign-in it descends from, which a refresh keeps — is at or before it, or which
carries no `auth_time`. A new connection afterwards works at once — the member's disconnect
answers only once the backend clock has passed the revocation's second, so a connection started
after it carries a later token time (ADR-0217 amendment of 2026-09-28) — and one without `offline_access`
needs a sign-in after the disconnect, because a device login that joins an older browser session
keeps that session's `auth_time`. When a member leaves the org (disabled, deleted, membership lost), their exchange
sessions and consents end — an admin logout, which also makes offline tokens stale — and then
revocations are written at once, not at the next roster sync. The
gateway reads the deny list and the timestamps per request, bypassing its cache. *Corrected
2026-09-28: the deny list was said to be kept „as long as a client session can live", but only the
offline session was capped at 90 days; the online session of a client without `offline_access` could
live the realm's 180 days, so a denied key could be refreshed past its 90-day mirror entry.*

**How it is built** (WP 3.1). A revoked installation row is the deny-list entry for its key; a
member's disconnect of a whole client is a row in `exchange_client_revocation` (V249). Both reach the
Redis mirror before the commit — `exchange:deny:<thumbprint>` and
`exchange:revoked:<clientId>:<member>`, each holding the revocation's epoch second and expiring 90 days
after it — and a failed write fails the disconnect with `502`. Disconnecting a client first removes
the member's Keycloak consent for it, which revokes its offline tokens (Keycloak does so with or
without a consent, and ends the client's online sessions only when a consent existed), then deletes
every online session of the member whose only client it is. A session the client shares with
another, such as the member's web login, cannot be ended alone through the stock Admin API, so the
`keycloak-spi` adds (ADR-0226) the admin extension `DELETE /admin/realms/{realm}/basetool-exchange/users/{id}/
clients/{client}/sessions`: it detaches the client from every online session of the member, which
fails its refresh tokens, and revokes its offline sessions, while the member's other clients stay
signed in; it needs `manage-users` over the member, which `backend-service` already holds. A
Keycloak without the extension answers `404`, which the backend logs and passes over, leaving the
shared sessions to the gateway's `auth_time` check. Any other Keycloak failure fails the disconnect
with `502` before anything
is written, and the timestamp is read only after Keycloak answered, so no token refreshed in between
carries a later `iat`. The 60-second reconcile writes
back any enforced entry the mirror lacks, before it touches the registry mirror. The backend's `@exchangeGate` refuses a revoked installation
itself (`installation_revoked`), and re-checks the client revocation the way the gateway does, so a
gateway that missed it is caught behind it (security review 2026-09-27): the gateway relays the
connection time it compared — an offline token's `iat`, any other token's `auth_time`
(`ExchangeGateFilter.connectionTime`) — as `X-Exchange-Connected-At` (honoured like the other relay
headers, REQ-XCH-010), the gate reads `exchange:revoked:<client>:<member>` from the mirror **and**
the member's row in `exchange_client_revocation` on every exchange request and refuses a connection
made at or before the later of the two seconds (`client_revoked`); a request relayed without a
connection time counts as connected before it, as a token without the claim does at the gateway.
Both sides therefore compare the same time, and the stored row keeps the check working while the
mirror is off or behind. A mirror the
backend cannot read fails closed: the request is refused `503 REGISTRY_UNAVAILABLE`
(`revocations_unreadable`), as the gateway refuses revocations it cannot read, with the gateway's
`Retry-After: 30`. Every refusal of the backend's gate carries the gateway's code for the same
situation — `401 INSTALLATION_REVOKED`, `401 CLIENT_REVOKED` — and passes the gateway unchanged
(REQ-XCH-025). The backend's Redis user already holds `GET` on
`exchange:*`. The member's controls are `/api/v1/connected-apps` (list,
`DELETE /{clientId}`, `DELETE /installations/{id}`), reachable only from the member's own web session.

**Acceptance**

- [x] A revoked installation is refused after a token refresh; another installation of the same
  client keeps working. *Backend: `ExchangeInstallationControllerTest`,
  `ExchangeRevocationMirrorIntegrationTest`. Gateway: it reads `exchange:deny:<jkt>` on every
  request, bypassing its cache, and refuses a listed key `401 INSTALLATION_REVOKED` whatever the
  token's `iat` (`ExchangeGateTest`). End to end:
  `ExchangeConnectionsE2eTest.revokingOneInstallationLeavesTheOtherWorking` — the member disconnects
  one of two installations on „Verbundene Anwendungen" in place, the gateway refuses that key on
  the next request and again after a token refresh, and the other installation keeps working.*
- [x] A revoked client is refused, and a fresh connection right after works. *The gateway half is
  in: it reads `exchange:revoked:<client>:<member>` per request and refuses `401 CLIENT_REVOKED` an
  offline token issued at or before that second and any other token signed in at or before it or
  without `auth_time` — so a token refreshed after the disconnect from an older sign-in is refused —
  while an offline token issued after it and a token of a later sign-in pass (`ExchangeGateTest`).
  The backend removes the consent, deletes the client's own sessions and ends the client inside
  shared ones before it reads the time, and writes nothing when Keycloak fails
  (`ConnectedAppsServiceTest`, `KeycloakServiceTest`); the extension leaves the member's other
  clients signed in and needs `manage-users` over the member (`ExchangeClientSessionResourceTest`).
  The backend re-checks it from the relayed connection time against the later of the stored row and
  the mirror, so a disconnect the mirror lacks is still refused, and refuses an unreadable mirror
  (backend `ExchangeGateTest`, `ExchangeCatalogControllerTest`; the compared time in the gateway's
  `ExchangeGateTest`, the relay header in `ExchangeRelayTest`). The disconnect answers only in a
  second after the revocation's, holding no transaction
  (`ExchangeRevocationSecondTest`, `ConnectedAppsControllerTest`), so a device login finished in
  the revocation's own second is not refused `401 CLIENT_REVOKED`, while the `<=` comparison still
  refuses a refresh of the old session in that second. End to end:
  `ExchangeConnectionsE2eTest.aNewConnectionAfterAWholeClientDisconnectWorksAtOnce` — after the
  member disconnects the client on „Verbundene Anwendungen", the gateway refuses it `401
  CLIENT_REVOKED` on the next request, and the first call of a new device login with
  `offline_access` is answered.*
- [x] A departed member is refused on the next request. *The backend half is in (WP 3.1): the roster
  sync publishes `MemberDepartedEvent` when an active member is disabled in or disappears from
  Keycloak, and the role write publishes it when an admin withdraws KRT Member in the Basetool
  (REQ-SEC-088); `ExchangeDepartureService` then — after that commit, only while the registry holds
  a client — removes the member's consent for each client and
  logs them out of every session, and only then reads the time and writes a revocation for every
  client (mirror and database), also when a Keycloak step failed, so no token refreshed meanwhile
  carries a later `iat`; it audits `EXCHANGE_MEMBER_DEPARTED`. A failed step is counted and alerts
  (`ExchangeDepartureIncomplete`) instead of failing the sync or the role write
  (`ExchangeDepartureServiceTest`, `ExchangeDepartureIntegrationTest`,
  `UserReconciliationServiceTest`, `UserRoleControllerIntegrationTest`).
  The gateway refuses the member through the per-client revocations those steps write
  (`ExchangeGateTest`). End to end: `ExchangeDepartureE2eTest` — an admin withdraws the member's
  KRT Member role in the Basetool, the departure follows from that write, and the client's next
  request is refused `401 CLIENT_REVOKED`. The roster sync's trigger is covered by
  `UserReconciliationServiceTest`; the E2E run leaves it alone because it reconciles every account
  of the shared stack.*

**Status:** built — WP 3.1 / 3.3 (#2083), WP 3.2 (#2082), WP 4.5 (#2087); end to end on the E2E
stack (`ExchangeConnectionsE2eTest`, `ExchangeDepartureE2eTest`)

### REQ-XCH-009 — The acting member holds a reduced authentication and sees own data only

On `/api/v1/exchange/**` the acting member holds an exchange role and the relayed capability
authorities — never their stored roles, permissions or contextual grants. Exchange reads and
writes touch only the member's own blueprints, own Lager rows (personal and shared, ADR-0230), own
ships and own org-unit memberships (REQ-XCH-048); they never
use the admin all-scope or an admin pin. The membership, pending-approval and terms gates apply
unchanged. No exchange response carries personal data of
anyone.

Two surfaces are the deliberate exception (ADR-0257): the org stock (REQ-XCH-042…046) reads the
shared rows of the member's units and, for a Logistician of the unit, names their holders and
writes them; the demand details (REQ-XCH-047) carry the orders' Auftraggeber and comment. Both
decide from the database, never from a stored role and never with the admin all-scope or pin, and
the org stock names no member who withholds their name (REQ-XCH-044).

A third exception are the refinery store choices (ADR-0351): a pickup's store lines (REQ-XCH-053)
may book onto another member, and the receivers read (REQ-XCH-054) names the members the member may
book onto. Both decide from the database by the rule of REQ-SEC-039 for exchange requests, never
from a stored role and never with the admin all-scope or pin, and name no member who withholds
their name.

The fourth exception is the bank family (REQ-BXCH-001…005): it reads the accounts the member may
view, their bookings with the counterparty names and the requests the member raised or approves,
and raises and corrects the member's own requests. It decides through the bank's access policy from
the database (ADR-0352), without an active-org-unit pin, since the exchange carries no active
context (REQ-ORG-032).

The fifth exception are job orders (REQ-OXCH-001, ADR-0407): a client reads the orders of all three
kinds to which the member has a current own relation — a unit the member directly belongs to
requests the order, is responsible for it or actively supports it, or the member holds an assignee
entry — with the assignees' names under per-client refs (REQ-XCH-043) and without the members who
withhold them (REQ-XCH-044); a Logistician of the requesting unit writes them. Both decide from the
database on every request, never from a stored role, a contextual grant, the leadership cascade, the
admin all-scope or a pin, and nothing of the responsible side, no money and no Bank effect goes
through a client.

**How it is built** (WP 3.1). `ActingMemberFilter` keeps an explicit list of exchange routes
next to the two ingest routes. On an exchange route the member gets
`ActingMemberAuthorities.exchangeAuthoritiesFor`: `ROLE_EXCHANGE_MEMBER` plus one
`XCH_CAPABILITY:<scope>` per relayed known scope, and for a member who holds `KRT Member` the
marker `XCH_KRT_MEMBER`, and nothing else; a member the approval or role gate refuses keeps exactly
that gate's marker, so the gates refuse as they do for the web. The marker is no role and matches no
`hasRole(...)` gate: it only tells the scope kernel that the member's memberships confer their
reach (REQ-SEC-015, REQ-ORG-032), so a member without `KRT Member` reaches no unit on the exchange
either (`RequestScopeResolver`, `DatabaseActingMemberAuthoritiesTest`). The demand feed reads the
member's memberships itself (`ExchangeDemandService`, REQ-XCH-018).

**Acceptance**

- [x] An `ADMIN` member reads and writes only own rows and holds no admin authority on exchange
  paths. *The authority half: `ExchangeCatalogControllerTest` — an `ADMIN` member's exchange
  request holds only `ROLE_EXCHANGE_MEMBER` and the relayed capabilities. The own-rows half:
  `ExchangeAdminActingMemberTest` — an `ADMIN` acting through the exchange, with an admin pin on
  the request, reads only their own blueprints, stock lots and ships beside another member's; a
  blueprint `remove` of the other's product is `unchanged`, a `set-quantity` on a lot only the
  other holds is `VERSION_CONFLICT`, and a ship `remove` or `upsert` of the other's ship is
  `unmatched`, each leaving the other's rows as they were.*
- [x] ArchUnit: exchange services never call an admin-gated method or the admin scope predicate;
  exchange controllers call exchange services only; exchange DTOs stay in the exchange layer
  (`ArchitectureTest`).

**Status:** relay and reduced authentication built — WP 3.1 (#2083); the data routes built with
WP 3.3 and WP 4.1–4.4; the `ADMIN` own-rows test built (`ExchangeAdminActingMemberTest`)

### REQ-XCH-010 — The relay names the external client, and only the gateway may

The gateway relays under ADR-0129 (service account plus `X-Ingest-On-Behalf-Of`) and adds
`X-Exchange-Client` and `X-Exchange-Capabilities`. The backend honours both only from the
gateway's service identity and refuses and counts them from any other caller. The acting
authentication carries the external client, so audit rows and client metrics name it (for example
`versekit`) instead of `none`; the known-client vocabulary comes from the registry. This attribution
is live before the first registry entry exists.

**How it is built** (WP 3.1). `X-Exchange-Client` / `X-Exchange-Capabilities` — and with them
`X-Exchange-Installation` and `X-Exchange-Connected-At` (REQ-XCH-007, REQ-XCH-008) — are honoured only
when the gateway acts for a member on an exchange route; from anyone else — or from the gateway on
an ingest route — the request is refused with `403 ACTING_MEMBER_REFUSED` and counted as
`basetool_on_behalf_of_refused_total{reason="forged_exchange_header"}`, and an exchange call without
a well-formed client as `exchange_client_invalid`. On the exchange layer (`/api/v1/exchange/…`) the
refusal's title and `detail` speak of an exchange request that could not be attributed to a valid
member and application, elsewhere of an import (`ActingMemberFilterRefusalTextTest`); every reason
still yields the same body per route kind. The acting authentication carries the client;
`ClientAttribution` names it when the registry holds it (else `other`), for the audit row and —
read from the header before the identity swap, for the gateway only — for
`basetool_api_client_requests_total`. The audit viewer offers the registry's clients by their
product names.

**Acceptance**

- [x] Forged-header tests from a browser session and from the app (`ActingMemberFilterChainTest`).
- [x] An exchange write's audit row carries the external client id. *`ClientAttributionTest`;
  `ExchangeBlueprintWriteControllerTest`, `ExchangeStockWriteControllerTest` and
  `ExchangeShipWriteControllerTest` read the client from the written audit rows.*

**Status:** built — WP 3.1 (#2083)

### REQ-XCH-011 — The v1 data formats are published JSON Schemas

The formats are JSON Schema 2020-12 files. Their source is
`ingest/src/main/resources/exchange/v1/schemas/`; the gateway serves each one anonymously at its
permanent `$id`, `https://ingest.profit-base.online/exchange/v1/schemas/<name>.schema.json` (owner
decision 2026-09-26), and a `$id` is never changed once published. The schemas are:
`item-ref` (precedence `guid` › `bt` › `scRecord` › `scGuid` › `uexId` › `locKey` › `rsiName` › `name` + `nameLocale`),
`quantity` (`{amount, unit: SCU|PIECE}`, PIECE whole; an SCU amount is not limited in its decimals — the backend rounds it half-up to three, and so does every comparison with `expectedQuantity`), `quality` (integer
0–1000, stored as sent for every material), `location-ref`, `provenance` (`log|manual|import|default|other`,
`observedAt`), `material-kind` (`RAW|REFINED|NO_REFINE` plus `commodity`, and the optional UEX
flags `mineral`, `harvestable`, `raw`, `refined`, `buyable`, `sellable`), `blueprint`, `stock-lot`
(material, location, quality, `stolen`, quantity — no org unit, no row id), `ship` (with required
`version`), `refinery-order` (with the required section counters `versions`), `org-demand`, `org-unit` and `org-unit-list`, `store-choice-receivers` and `store-choice-job-orders`, `location`, `installation`, `account-check`, `change-set` (at most 500
ops), `change-result` (compact: counts, the ops not applied and, for refinery orders, one entry per
applied op but a delete; an answer above 32 KiB is delivered but not kept for an
`Idempotency-Key` replay, REQ-XCH-020; its optional `cursor` is reserved and never sent in
v1 — a client reads the feed after a push), `page`, `service-document`, `problem` and the
offline-file `envelope` (`format`, `formatVersion`, `generator`, `generatedAt`, `items`,
`extensions`; no handle, player, source folder or file path). One OpenAPI 3.1 document,
`ingest/src/main/resources/api/exchange-v1.openapi.json`, is authoritative for the exchange routes.

**Acceptance**

- [x] CI validates every conformance fixture in `docs/exchange/examples/v1/` against its schema, and
  every schema the OpenAPI document names exists and has valid and invalid fixtures.
- [x] A test fails when a served route and the OpenAPI document diverge: `ExchangeRoutesContractTest`
  holds the gate's route table equal to the document, route for route and scope for scope, and
  `IngestEndpointSurfaceTest` fails for any served exchange route outside that table.

The gateway checks each request body against its schema before relaying it and answers a violation
`400 SCHEMA_INVALID` with `errors[]` (JSON Pointer and the violated keyword, at most 50); it checks
the backend's answer against the response schema too, and an answer that breaks it is `502
BACKEND_RELAY_FAILED`, never passed on (`ExchangeSchemas`, `ExchangeSchemasTest` over every
conformance fixture, `ExchangeControllerTest`). The validator is `com.networknt:json-schema-validator`,
the library the contract test already used, without its YAML module.

The gateway serves both anonymously and unchanged, with `Cache-Control: public, max-age=3600`:
`GET /exchange/v1/openapi.json` and `GET /exchange/v1/schemas/<name>.schema.json` (as
`application/schema+json`; an unknown name is `404 NOT_FOUND`). The extractor's own OpenAPI document
does not list them.

**Enforced by:** `ExchangeContractTest`, `ExchangeDocumentsControllerTest` · **Status:** schemas,
OpenAPI document and fixtures committed and validated — WP 0.2 (#2080); served by the gateway since
WP 3.2 (#2082)

### REQ-XCH-012 — Names resolve through the web import's own matching

`catalog/resolve` answers `resolved`, `ambiguous` or `unmatched` per reference. `scRecord` is
compared case-insensitively with `blueprint.scwiki_key`, which is not unique; `scGuid` is matched
against blueprint records and output items, and duplicates resolve `ambiguous`. Names resolve
through `BlueprintImportService.resolve()` — REQ-INV-006, REQ-INV-019, REQ-INV-021, REQ-INV-050 —
never through a second logic. `locKey` is compared case-insensitively with the catalogue's
`name_key` — the `global.ini` name key without its `@`, which the P4K import stores for items,
materials and ship types (migration `V250`; `LOC_` placeholders are not stored), and which a
blueprint takes from its output item; a `locKey` that resolves to no single entry falls through to
the name with a warning. `rsiName` counts for `SHIP_TYPE` only: it is compared case-insensitively
with the store names of the type's RSI identities (`ship_type_rsi_identity.store_name`,
REQ-P4K-087), and a store name several ship types share resolves `ambiguous`; every other catalogue
ignores it. Places resolve against the Lager's `location` table; a place without a row is
`LOCATION_UNKNOWN`.

A reference takes the first of its fields, in the order `guid`, `bt`, `scRecord`, `scGuid`,
`uexId`, `locKey`, `rsiName`, `name`, that resolves to exactly one entry; if none does, the first that resolved to
several is the answer, so an ambiguous `scRecord` still yields to a name that resolves. `ambiguous`
lists at most ten candidates as `{bt, name}`; fuzzy suggestions are always `ambiguous`, even when
there is only one, because they are never taken without the member. `LOC_KEY_UNRESOLVED` points at
`/refs/<i>/locKey` of every reference that carries a `locKey` and whose keys, `locKey` included, did
not resolve; a response carries at most 50 warnings. The `name` of every entry, resolved or a
candidate, is cut to the 200 characters `item-ref` allows (REQ-XCH-026). Per catalogue:

| `kind` | `bt` | `scRecord` | `scGuid` | `uexId` | `locKey` | `rsiName` | `name` |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `BLUEPRINT` | the product key (the produced item's GUID, else the normalized output name), or a name key a client stored before its product moved to the GUID (deprecated) | `blueprint.scwiki_key` | the blueprint's Wiki or game-file UUID, or its output item's | the output item's UEX id | the output item's `name_key` | — | the web import's chain: exact, alias, pack-tag strip, fuzzy |
| `ITEM` | the item id, or the id of an item merged into it | `class_name` | Wiki or game-file UUID | UEX item id | `name_key` | — | exact, case-insensitive; listed items before retired ones; duplicates `ambiguous` |
| `MATERIAL` | the material id, or the id of a material merged into it (REQ-DATA-046) | `scwiki_key` | Wiki or game-file UUID | UEX commodity id | `name_key` | — | exact, canonical (`MaterialNameCanonicalizer`), external alias, fuzzy — visible materials only |
| `SHIP_TYPE` | the ship type id, or the id of a ship type merged into it (REQ-DATA-042) | `class_name`, else the `variantOf` group base | P4K GUID or Wiki UUID | UEX vehicle id, then the ADR-0307 alias | `name_key` | `ship_type_rsi_identity.store_name`, case-insensitive; retired types only where no live type holds it; duplicates `ambiguous` | `ShipTypeMatcher#resolveName` on the full name, manufacturer word included: exact, normalised, token subsets; duplicates `ambiguous` |

**A retired item counts only where no listed item matches.** Under every `ITEM` key but `bt` —
`scRecord`, `scGuid`, `uexId`, `locKey` and `name` — an item the P4K import swept or hid
(REQ-P4K-013) counts only when no item the P4K still lists carries the same key, so a retired twin
of the same name never makes a listed item `ambiguous`. A key that only retired items carry still
resolves to them, so a member can book out or report a fall of a retired item they hold; booking
one in stays refused with `ITEM_RETIRED` (REQ-XCH-016). `bt` names one item and resolves to it,
retired or not.

Ship types resolve through `ShipTypeMatcher`, which the hangar import shares (REQ-P4K-032,
[ADR-0341](../adr/0341-the-p4k-catalogue-leads-a-ship-types-base-data-and-ship-types-match-by-class-name-before-name.md)):
the P4K GUID (`ship_type.p4k_uuid`) or Wiki UUID and the class name first, then the UEX vehicle id
and the curated class-name alias of ADR-0307, then the name as the last step. The name step compares
the full catalogue name, the in-game name that opens with the manufacturer word (REQ-HANGAR-019):
exact ignoring case, then normalised, then by token subsets in both directions. It runs none of the
hangar import's stages on the name without that word, so `Talon` stays `ambiguous` between
`Esperia Talon` and `Esperia Talon Shrike`, which the import resolves to the first; `catalog.md`
tells clients to send the name with its manufacturer word. A step that finds several ship types
answers `ambiguous` with at most ten `{bt, name}` candidates, never the first duplicate. A class name resolves to the ship type that carries exactly that class name; when none
does and the catalogue lists the class name as a variant (`ship_type_p4k_variant`, written by the
P4K import from `variantOf`), it resolves to the ship type of its group base. Variants are never
merged. Narrowing what `name` resolves is a behaviour change within `v1` that changes no schema;
`docs/exchange/changelog.md` records it (REQ-XCH-026, ADR-0219).

**A ship-type entry tells whether a member may hold it and its status.** Every `SHIP_TYPE` entry
the resolver answers, as `ref` and as each candidate, carries `holdable` and `typeStatus`, for every
exchange scope as `resolve` itself; an entry of another kind carries neither. Each reads the
catalogue's one rule: `holdable` is `OfferedShipTypes#isHoldable` (offered, or a concept ship that
is not hidden, REQ-P4K-080), `typeStatus` is `ConceptShips#typeStatus` (REQ-P4K-081), whose values
the ship feed carries too (REQ-XCH-017). `resolve` still answers `resolved` for every ship type,
holdable or not. The published enum of `typeStatus` is `FLIGHT_READY`, `IN_CONCEPT`,
`IN_PRODUCTION`, `CONCEPT_SHIP` and `NOT_IN_GAME`: `IN_CONCEPT` and `IN_PRODUCTION` name a concept
ship whose RSI production status the Basetool holds, `CONCEPT_SHIP` one without it, so while the
catalogue holds no production status every concept ship reads `CONCEPT_SHIP`. A client reads the
Basetool's mark here in place of UEX's `is_concept`, which decides nothing (ADR-0420). Additive in
`v1` (REQ-XCH-026): two optional `item-ref` fields, `item-ref.schema.json#/$defs/typeStatus`
holding the enum.

A blueprint reference carries `guid`: the DataForge GUID of the produced item, the key of a
personal blueprint (REQ-INV-070), never a Wiki UUID. It is the first field tried, matched against
the products' keys; the other catalogues ignore it. Every blueprint entry the resolver answers
carries it when the product is GUID-keyed ([ADR-0343](../adr/0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md)).

The backend answers on `POST /api/v1/exchange/catalog/resolve` under the read scope of the domain
its `kind` resolves (REQ-CATX-028); the
gateway reports unknown request fields as `UNKNOWN_FIELD` warnings (WP 3.2).

**Acceptance**

- [x] The anonymised corpus fixture
  (`backend/src/test/resources/fixtures/blueprint-corpus/game-log-corpus-v1.json`) resolves the same
  through the exchange and through the web import (`ExchangeResolveCorpusTest`).
- [x] The `bt` of a material or ship type merged into another resolves to the one it was merged
  into, and a stock op naming a merged material books onto that material
  (`ExchangeResolveServiceTest`, `ExchangeStockWriteControllerTest`).
- [x] A ship-type entry, resolved or a candidate, carries `holdable` and `typeStatus` for a
  flight-ready, a hidden, a retired, a concept, a hidden concept and a not-in-game type, and an
  entry of another kind carries neither; the answer matches the published schema.
  *`ExchangeResolveControllerTest`, `ExchangeSchemasTest` (fixtures `resolve-response/*`).*
- [x] The name step keeps the manufacturer word: a bare model name the hangar import resolves to one
  ship type stays `ambiguous` between the types whose names contain it.
  *`ShipTypeMatcherTest#theHangarImportMatchesACatalogueNameWithoutItsManufacturerWord`.*
- [x] An `rsiName` resolves a ship type by the store name of its RSI identity ignoring case, in
  `catalog/resolve` and in a ship change set; a store name two types hold is `ambiguous`, a retired
  type never makes a live one's store name `ambiguous`, `locKey` is tried before it, and every other
  kind ignores it.
  *`ExchangeResolveServiceTest`, `SandboxSeedConceptShipTest`.*

**Enforced by:** `ExchangeResolveCorpusTest`, `ExchangeResolveServiceTest`,
`ExchangeResolveControllerTest`, `ExchangeStockWriteControllerTest`, `ShipTypeMatcherTest`,
`SandboxSeedConceptShipTest`, `ExchangeSchemasTest` · **Status:** backend built — WP 3.1 (#2083);
served by the gateway with WP 3.2 (#2082); ship-type order of ADR-0341 built (#3042); `rsiName`
built (#3729)

### REQ-XCH-013 — Each resource has a snapshot and a database-sequenced change feed

`GET /exchange/v1/me/<resource>` returns a snapshot or, with `cursor`, the changes since it. The
feed is sequenced at the database level, so writes that bypass the services — default-grant
provisioning, „delete all", admin purge, user deletion, org re-stamping, owner reassignment and a
change of the default blueprint set — appear in it. Removals leave tombstones with `removedBy`
(`web`, `app`, `client` with client id and installation id, `system`, and `patch` with the patch
change `{id, label}`, [REQ-PATCH-007](patch-change.md#req-patch-007--the-exchange-feeds-name-the-patch-change-behind-a-change))
and `removedAt`, kept 90 days and purged nightly. A cursor older than the tombstones answers
`410 CURSOR_EXPIRED`. The job-order feed is the one exception: its tombstones are
`{ key, removedAt }` without `removedBy`, so a lost relation, the end of the window and a deletion
look alike ([REQ-OXCH-003](orders-exchange.md#req-oxch-003--snapshot-and-feed-of-the-job-order-set)).

The sequence is `exchange_change` (ADR-0224): an `AFTER` row trigger on every synced table records
`(member, resource, key)` with its writing transaction's id and a sequence number, and the feed reads
each changed key's current state, or a tombstone when it is gone. A feed position is `(transaction id,
seq)`, and a reader passes only transactions below the oldest one still running, so an entry committed
late can never land behind a position a client has already passed. Who wrote it comes from the transaction variable
`basetool.change_source`, which the backend's transaction manager sets at the start of every writing
transaction (`web`, `app`, `client|<id>|<installation key>`, `patch|<patch change id>` for a patch
change's trigger, otherwise `system`); a `patch` entry keeps the patch change in
`exchange_change.source_patch_change` (`V421`), and the feed reads its current label. A nightly job
(`exchange_change_retention`, 03:30 UTC) purges entries older than 90 days and records the highest
purged position as the horizon, below which a cursor has expired. The same job purges the kept
org-stock keys after 7 days (REQ-XCH-045).

The feeds are `ExchangeFeedResource`, whose constants are the `exchange_change.resource` values
`ck_exchange_change_resource` allows: `BLUEPRINT`, `STOCK`, `SHIP`, `ORG_STOCK`, `REFINERY_ORDER`
(REQ-XCH-051) and the read-only `BANK_REQUEST` (REQ-BXCH-003) and `JOB_ORDER` (REQ-OXCH-003). The
resources a client writes are the separate `ExchangeResource` (REQ-XCH-022), each of which names its
feed, so a switch over either type covers only the values it applies to. Loadouts add the feed
`LOADOUT` and, for the clients that may read the private notes, `LOADOUT_NOTE`, both keyed by
loadout id, read by `GET /exchange/v1/me/loadouts` (REQ-LXCH-003). The feed names each loadout once, whichever of the two changed last. A loadout that
goes with its ship is announced by a `BEFORE DELETE` trigger on `ship`, because the cascade has
removed it before an `AFTER` trigger could read it.

`ORG_STOCK` entries name a unit (`exchange_change.org_unit_id`) instead of a member, and a
`JOB_ORDER` entry names a unit or a member: a changed job-order fingerprint is logged for the
order's units and assignees, old and new, memberships and a unit's activation announce its orders
per member, and a feed page reads the entries of the member's current direct units and the member's
own entries and resolves every key against the member's current set (ADR-0406, REQ-OXCH-003).

**Acceptance**

- [x] A test fails for any write path to the synced tables that bypasses the sequence.
  *`ExchangeChangeFeedTriggerIntegrationTest` pins the synced tables — `personal_blueprint`,
  `default_blueprint`, `inventory_item` (the member's rows, personal and shared, keyed by lot, and
  the shared rows of a pool, keyed by unit lot), both allocation tables and `org_unit_membership`
  (the org stock of REQ-XCH-042), `app_user`, `exchange_name_withholding` and `mission` (a holder's
  name, its withholding and an earmarked mission's name in the details of REQ-XCH-043), `ship` and
  `org_unit` (the ships and lots of a renamed unit), `refinery_order` and `refinery_good`
  (an order and its goods, once per order and transaction, REQ-XCH-051), and `location`, `city`, `space_station` and
  `starmap_object` (the entries at a place whose reference changed, REQ-XCH-018, refinery orders included),
  and `exchange_job_order_fingerprint` and `job_order_assignees` (a changed job-order fingerprint
  per unit and member, and an assignee's own note; `org_unit_membership` with `DELETE`, `org_unit`
  with its activation, `app_user` and `exchange_name_withholding` announce job orders too,
  REQ-OXCH-003), and `ship_loadout`, `ship_active_loadout`, `ship_loadout_note` and `share_code`
  (a member's loadouts, which a ship's deletion, new owner or new type announces too,
  REQ-LXCH-003) — to their
  triggers and runs bulk deletes,
  owner reassignment, a move to another place, a rebooking between personal and shared or between
  pools that keeps the lot's key and changes its split (`V304`), and user deletion through them.
  `V260` announced every lot holding shared rows once, as a `system` change, so a cursor taken
  before it still sees them (ADR-0230).*
- [x] A default-set change emits entries for every affected member.
  *`ExchangeChangeFeedTriggerIntegrationTest`.*
- [x] Every writing transaction is attributed to its channel. *`ChangeSourceTransactionManagerIntegrationTest`.*
- [x] A writer that commits after a later one stays ahead of the readers' watermark.
  *`ExchangeChangeWatermarkIntegrationTest`.*

A snapshot pages by row id and ends with the feed cursor it was taken at, so nothing written during
it is lost. A feed page answers each key changed after the cursor once, with its current state or a
tombstone whose `installationId` is the removing installation's id. A feed page that reaches the end
moves the cursor up to the watermark, so an idle client's cursor never falls behind the horizon.
Cursors are `s1.<tx>.<seq>.<id>` and `f1.<tx>.<seq>` and stay opaque to clients; one the server did not
issue also answers `CURSOR_EXPIRED`.

Once an exchange write has committed, the backend raises the live-sync frames the member's web
pages listen on, so they refresh without a reload: `hangar:{member}` after a ship write,
`blueprints:{member}` after a blueprint write, `inventory` after a stock write and `materialboard`
when that write lowered or removed an offer (REQ-FE-015). A rolled-back write raises none.

**Status:** sequence, attribution and retention built for blueprints, stock and ships — WP 3.3
(#2083); the blueprint, stock and ship feeds and their gateway routes built — WP 4.1 (#2084), WP 4.2
(#2085), WP 4.4 (#2086)

### REQ-XCH-014 — A client never re-adds what the member removed elsewhere

An `add` of an entry that has a live tombstone is refused per op with `REMOVED_ELSEWHERE`,
whichever installation or channel removed it. A client may send `override: true` only after asking
the member; the override is journaled.

A lot or ship a patch change moved or wiped is refused the same way whatever the op's
`expectedQuantity`, and the result item names the patch change (amendment, REQ-PATCH-053).

**Acceptance**

- [x] One installation removes, another tries to re-add: refused; with override: applied and
  journaled.

A tombstone is live while the key's latest change-log entry — its removal — is within the
retention; the same installation may re-add what it removed itself. *`ExchangeBlueprintWriteControllerTest`
also covers a removal in the web.*

**Status:** built for blueprints, stock and ships — WP 4.1 (#2084), WP 4.2 (#2085), WP 4.4 (#2086)

### REQ-XCH-015 — Blueprints sync as a set

Ops are `add` and `remove` of products. Default-granted blueprints cannot be removed
(`DEFAULT_NOT_REMOVABLE`). A blueprint's `note` is read-only in v1. Writes are audited in the
Blueprints domain with the external client. An `add` records the client and the source its
`provenance` names, and the feed publishes a recorded source as `provenance.source` (REQ-INV-054).

A blueprint's `key` and its `ref.bt` are the same value: the product key, or `h:` and its SHA-256
in hex when that is longer than 128 characters. The display name is cut to 200. The resolver
(REQ-XCH-012) answers a blueprint with the same `bt` and accepts it back.

A personal blueprint is keyed by its produced item's DataForge GUID (REQ-INV-070, [ADR-0343](../adr/0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md)),
and its `ref` carries that GUID as `guid`, additive in the v1 schemas (REQ-XCH-026). A blueprint's
`bt` is deprecated: it keeps resolving, a name key a client stored before the product moved to
its GUID included (in a reference and as a remove op's `key`), for 90 days from the release that
adds `guid`; `docs/exchange/changelog.md` announces it, and
`basetool_exchange_blueprint_bt_refs_total` counts the references that still carry it
(REQ-OBS-011). Its removal is a later change that the changelog dates. When a product moves to
its GUID, the earlier change-feed entries and the journal move with the member's rows, so a
removal elsewhere stays a live tombstone of the GUID key; the move itself appears in the feed as
the name key's removal and the GUID key's arrival, so a client converges without a translation
layer.

**Acceptance**

- [x] Round trip: the corpus fixture added through the exchange appears in „Meine Blueprints" and
  in the feed of another installation.
  *`ExchangeSyncE2eTest.theCorpusReachesMeineBlueprintsAndTheFeedOfAnotherInstallation` on the E2E
  stack: every name of `game-log-corpus-v1.json` is resolved in one call against the twelve
  products `ExchangeResolveCorpusTest` uses (`exchange-corpus-e2e-seed.sql`), the resolved ones are
  added through one installation, and each appears in the feed of a second installation, read on
  from its snapshot cursor, and on „Meine Blueprints" with the client as its source.*
- [x] The feed marks default-granted blueprints and follows a change of the default set.
  *`ExchangeBlueprintControllerTest`.*

The backend applies a change set at `POST /api/v1/exchange/me/blueprints/changes`
(`exchange.blueprints.write`) in one transaction: it resolves every reference in one resolver call,
plans the ops in order — an add of an owned product and a remove of a missing one are `unchanged`, a
remove of a default `rejected DEFAULT_NOT_REMOVABLE`, an add against another's tombstone `rejected
REMOVED_ELSEWHERE` — then asks the mass-change guard, and writes through the web's own add and
delete, so the Blueprints audit names the client; each written entry is journaled. `dryRun` plans
only. `basetool_exchange_writes_total{resource,outcome}` counts the ops. The change sets of every
resource — blueprints, stock, ships and the org stock — run through one runner
(`ExchangeChangeSetRunner`, ADR-0285) with the resource's write service as its adapter: a dry run
counts nothing, a held change set counts one `held` and writes nothing, and the result lists every
op that was not applied, alike for every resource. *`ExchangeChangeSetRunnerTest`.*

**Status:** read and write sides built in the backend, and the gateway's read route (`GET
/exchange/v1/me/blueprints`) and write route (`POST …/changes`) — WP 4.1 (#2084); the corpus round
trip built on the E2E stack (`ExchangeSyncE2eTest`)

### REQ-XCH-016 — Stock syncs as lots, booked like the web

A lot is material + location + quality + stolen over **every row the member holds, personal and
shared**, across org-unit pools — what the member's „Mein Lager" shows (ADR-0230). `set-quantity`
carries `expectedQuantity`; the server compares under row locks and answers `409 VERSION_CONFLICT`
on a difference, otherwise books the delta in or out through the Lager's services. Book-ins are
personal rows without an org unit (REQ-ORG, own stamping path); book-outs take the personal rows
first, then rows without a unit, then the oldest, and never the part of a row reserved for a job
order or mission. Linked Materialbörse offers follow a book-out as in the web; the result reports
`offersReduced` and `offersRemoved`, and each change writes its `MARKET_*` audit event. **Every
material lot keeps the quality the client sends**, whatever the material's kind; an item lot has
quality 0. `materialKind` classifies a material for the client's own lists — `type`, `commodity`
(listed in UEX's commodity catalogue, ores and refined metals included) and the UEX flags
`mineral`, `harvestable`, `raw`, `refined`, `buyable`, `sellable` where UEX knows them — and never
decides the quality. An item lot of a ship component carries `component` (REQ-XCH-049). Writes are
audited in the Lager domain with the external client.

A lot's `material` reference resolves in a fixed order (`ExchangeLotCatalogue`): an exact material
match (any key, exact, canonical or alias name) wins; else an exact item match (any key or exact
name); else `ambiguous` `AMBIGUOUS` when either catalogue matched several entries or the material
names only came close (fuzzy suggestions); else `unmatched` `UNMATCHED`. A fuzzy material
suggestion never hides an exact item, whichever key the op sends beside `name`. `set-quantity`,
`share`, `unshare` and the org-stock `book-in` (REQ-XCH-045) share this order; the generic
`catalog/resolve` answers stay as they are.

A lot of an item the P4K retired (swept or hidden, REQ-P4K-013) takes no new stock: a
`set-quantity` that raises it is `rejected` `ITEM_RETIRED`, after the version and `unchanged`
checks, unless the batch's falls of the same item cover the rise — a move between places or a
stolen marking, which the web allows on a held entry too. A lot of a material that is not
selectable (retired, or hidden as a commodity no game source knows, REQ-P4K-075) takes no new stock
by the same rules, refused as `rejected` `MATERIAL_RETIRED`. Every fall of the batch counts from the
start, whichever comes first; a fall the plan refuses gives its amount back, an applied rise uses
its amount up (`ExchangeRetiredStockCover`). Falls, shares and unshares of a retired item or
material stay open, and so does an undo, which restores what the member held. Both reasons are
additive in v1: the `change-result` schema has always allowed any reason of its pattern.

A lot carries an additive `split` (`exchange.stock.read`, no new scope): `personal`, the member's
personal rows, and `pools`, one entry `{orgUnit: {id}, quantity}` per unit in whose pool the
member holds shared rows of the lot, ordered by unit id — only the member's own rows, and a pool of
a unit the member has left stays while they hold rows in it. Each amount is rounded like
`quantity` on its own, so the parts may differ from `quantity` in the last decimal. A
shared row without a unit (the web's membershipless rebooking, REQ-INV-007) counts as personal,
so `personal` plus the pools add up to `quantity`. A rebooking between personal and shared, or
of a shared row to another pool, changes the lot's split but never its key or total, and brings the
lot into the change feed whichever channel wrote it.
Older clients that ignore `split` keep working (REQ-XCH-026).

A `share` op on the same change set moves part of a lot's personal stock into the pool of a unit
the member directly belongs to, the member staying the holder (ADR-0278, `exchange.stock.write`,
no new scope). It is addressed by lot like `set-quantity` and always names `orgUnit` `{id}`: there
is no automatic choice of a sole membership and no shared row without a unit. The unit must be one
of the member's own direct memberships, the set `GET /me/org-units` returns; an admin role or a
leadership seat adds nothing (`NOT_A_MEMBER`). `expectedQuantity` is the lot's `split.personal` as
the earlier ops of the batch leave it, compared under the lot lock (`VERSION_CONFLICT`); a
`quantity` above it is refused (`QUANTITY_ABOVE_EXPECTED`), and a fraction of a piece is
`UNIT_MISMATCH`. The rows are those the Lager's `RebookCommands` takes (REQ-INV-060): the
personal rows first, then the member's shared rows without a unit, so everything `split.personal`
shows can be shared; the batch's ledger reads the Lager's `StockRow.countsAsPersonal`, and the
split's query counts the same rows. Its
refusals are answered per op as `INSUFFICIENT_STOCK`, `STOCK_EARMARKED` and `STOCK_OFFERED`. A
share is audited by the Lager under the client, `INVENTORY_ITEM_DEPERSONALIZED` for the part from
personal rows and `INVENTORY_POOL_CHANGED` for the part from shared rows without a unit, journaled as
`STOCK_SHARE` under the lot's key, never counted as a removal by the mass-change guard, and
decided without a write by `dryRun`. An undo moves the shared amount back to personal, then sets
the lot's quantity back; a pool that no longer holds it leaves the lot skipped as `GONE`.

An `unshare` op is the reverse of `share` with the same fields and rules (ADR-0278 amendment 1):
it moves part of the member's own shared stock of a lot in the pool of `orgUnit` back to personal,
never another member's rows in that pool, and the pool may belong to a unit the member has left.
`expectedQuantity` is that pool's amount in the lot's `split` as the earlier ops of the batch leave
it (`VERSION_CONFLICT`); once an earlier `set-quantity` of the batch books out more than the lot's
personal stock, a later unshare of that lot is `VERSION_CONFLICT`. A `quantity` above the expected
amount is `QUANTITY_ABOVE_EXPECTED`, a fraction of a piece `UNIT_MISMATCH`, and earmarked stock
`STOCK_EARMARKED`, as in the web; `INSUFFICIENT_STOCK` and `STOCK_OFFERED` come from the Lager as
for a share. Once the Lager refuses a share or unshare, every later share or unshare of that lot in
the batch is `VERSION_CONFLICT`, since the batch counted the refused move. An unshare is audited by `INVENTORY_ITEM_PERSONALIZED` under the client, journaled as
`STOCK_UNSHARE`, never a removal for the mass-change guard, and decided without a write by
`dryRun`. An undo nets a lot's shares and unshares per pool, moves each net amount back, all or
nothing, then sets the lot's quantity back; stock cannot go back into the pool of a unit the member
has left, which leaves the lot skipped as `GONE`.

**Acceptance**

- [x] Concurrent `set-quantity` on one lot: one applies, the other gets `VERSION_CONFLICT`, for a
  lot with rows and for an empty one. *`ExchangeStockWriteConcurrencyIntegrationTest` (PostgreSQL):
  two installations send the same rise while the first holds its locks; `ExchangeStockWriteControllerTest`:
  an optimistic-lock failure a write meets anyway reaches the client as `409 VERSION_CONFLICT`, not
  as a relay failure. Corrected 2026-09-28 (load test, finding 7): the row locks alone let the
  second rise apply too — it did not see the row the first booked in, and an empty lot had no row
  to lock — so a lot set `5 → 6` twice ended at 7.*
- [x] Two installations of one member sending sets over the same lots in opposite orders both
  finish; neither deadlocks. *`ExchangeStockWriteConcurrencyIntegrationTest` (PostgreSQL).
  Corrected 2026-09-28 (load test, finding 1): the lots were locked in the order the ops arrived,
  and such sets deadlocked (`40P01`).*
- [x] Each op's two lookups stay index lookups however long the member's history is: the latest
  change-log entry of the lot key (`idx_exchange_change_user_key`, V258) and the lock of the lot's
  rows (the stack-key index on every column, quality compared as stored). *`ExchangeStockLookupPlanIntegrationTest`
  (PostgreSQL plans). Corrected 2026-09-28 (load test, finding 2): both filtered a member's whole
  journal or every row of the material at the place, and a 500-op set slowed from 1.5 s to 5 s as
  the history grew.*
- [x] A book-out below an offered amount lowers the offer and records the audit event.
  *`ExchangeStockWriteControllerTest`.*
- [x] A lot sums the member's personal and shared rows across pools, leaves other members' rows
  out, and becomes a tombstone when its rows are gone. *`ExchangeStockControllerTest`. Amended
  2026-10-02 (ADR-0230): the lot left shared rows out, and a rebooking to the shared pool was a
  tombstone.*
- [x] Every lot carries its `split`: the personal amount, shared rows without a unit included, and
  the member's own amount in each pool, a pool of a unit the member has left included, another
  member's shared rows never counted.
  *`ExchangeStockControllerTest`.*
- [x] A rebooking between personal and shared — in place, or the web's `personal-rebook` — and a
  shared row moved to another pool bring the lot into the feed with the same key and total and the
  new `split`; restamping the unit of a personal row does not. *`ExchangeStockControllerTest`,
  `ExchangeChangeFeedTriggerIntegrationTest`. Amended 2026-10-17 (#2695): a rebooking left the lot
  unchanged and out of the feed.*
- [x] A material lot is stored at the quality the op sends, a UEX commodity included; three
  qualities of one material stay three lots; a lot booked in the web is written at its own quality.
  *`ExchangeStockWriteControllerTest`.*
- [x] A fall takes personal rows before shared ones and never the reserved part of a row, which
  answers `STOCK_EARMARKED` when the free stock is short. *`ExchangeStockWriteControllerTest`.*
- [x] `materialKind` carries the UEX flags the material has and leaves the unknown ones out.
  *`ExchangeStockControllerTest`.*
- [x] A share with a matching `expectedQuantity` into a direct membership moves exactly
  `quantity`, the target unit's personal rows first, then those without a unit; the lot keeps its
  `key` and total, its `split` and feed show the move, and the rows' holder is the member.
  *`ExchangeStockShareControllerTest`.*
- [x] A share is refused with nothing written for a unit the member is not a direct member of, also
  for an admin and for an area leader naming a squadron below their area, for a stale
  `expectedQuantity`, a `quantity` above it, earmarked stock, a move below a Materialbörse offer
  and a fraction of a piece. *`ExchangeStockShareControllerTest`.*
- [x] Shares and `set-quantity` in one change set are decided in order; `dryRun` writes nothing; a
  share of every lot is never held back as a mass change. *`ExchangeStockShareControllerTest`.*
- [x] An undo takes a share back to personal and sets the lot back; a share whose pool stock is
  gone is skipped as `GONE`. *`ExchangeUndoControllerTest`.*
- [x] On a lot holding personal, pooled and shared rows without a unit, a share of the whole
  `split.personal` succeeds, its part beyond the personal rows taken from the rows without a unit
  and audited as a pool change; one more is refused; `dryRun` decides the same without writing; an
  undo restores `split.personal`. *`ExchangeStockShareControllerTest`, `ExchangeUndoControllerTest`
  (#2731).*
- [x] An unshare with a matching `expectedQuantity` moves exactly `quantity` of the member's own
  rows in the pool back to personal; the lot keeps its `key` and total, its `split` and feed show
  the move, and it is audited under the client and journaled as `STOCK_UNSHARE`.
  *`ExchangeStockUnshareControllerTest`.*
- [x] An unshare from the pool of a unit the member has left succeeds; another member's rows in the
  pool are never touched, and an unshare of more than the member's own amount there is refused.
  *`ExchangeStockUnshareControllerTest`.*
- [x] An unshare is refused with nothing written for a stale `expectedQuantity`, a `quantity` above
  it, earmarked stock and a fraction of a piece; without `orgUnit` the change set is invalid.
  *`ExchangeStockUnshareControllerTest`.*
- [x] A share and an unshare of one lot in one change set are decided in order; a rebooking after
  one the Lager refused on the same lot is `VERSION_CONFLICT`; `dryRun` writes nothing; an unshare
  of every lot is never held back as a mass change.
  *`ExchangeStockUnshareControllerTest`.*
- [x] An undo shares an unshare back into its pool and reverses a share and unshares of one lot
  together; an unshare from a unit the member has left is skipped as `GONE`.
  *`ExchangeUndoControllerTest`.*
- [x] Moving stock to the lot's stolen twin marks the rows — a part split off, a whole lot flipped —
  and a piece book-in joins the existing row. *`ExchangeStockWriteControllerTest`.*
- [x] A rise of a retired item's lot is `ITEM_RETIRED` and books nothing, a fall of it applies, a
  move of it applies whichever op comes first but not beyond its fall, and a refused fall covers no
  later rise. *`ExchangeStockWriteControllerTest`.*
- [x] A rise of a lot of a material hidden as a commodity no game source knows is
  `MATERIAL_RETIRED` and books nothing, while a fall and a move of it apply.
  *`ExchangeStockWriteControllerTest`.*

The feed's lot key is the one the change log records, `m:<material>|l:<location>|q:<quality>|s:<0|1>`
or `i:<item>|…`; a snapshot pages lots by their lowest row id. The material reference carries the
material's or item's id as `bt`, an item lot has quality 0 and counts whole pieces, and an SCU amount
is rounded to three decimals. The backend bounds every `quantity` and `expectedQuantity` amount to 0…10⁹
like `quantity.schema.json`, so a change set that bypasses the gateway's schema check is still
refused `400` (`ExchangeStockChangeSetValidationTest`, `ExchangeStockWriteControllerTest`). Game items stay in the stock sync beside materials (owner decision
2026-09-27).

The backend applies a change set at `POST /api/v1/exchange/me/stock/changes`
(`exchange.stock.write`) in one transaction. Each op resolves its material — a material first, an
item otherwise — and its place, its starmap `guid` first, then the UEX link, then the exact name of
a non-hidden location, then the name the exchange cut its longer name to (REQ-XCH-026), a value
that matches nothing falling through to the next (`LOCATION_UNKNOWN`; REQ-XCH-018), checks both
units against the material's (`UNIT_MISMATCH`);
then every lot the batch names is locked before any op compares `expectedQuantity` (`VERSION_CONFLICT`): first a
transaction-scoped advisory lock per member and lot key, all of them in ascending order of the
lock key, then the lots' rows in the order of the lots' keys, each lot's rows in id order
(ADR-0229). So two sets of one member over the same lots never deadlock whatever order their ops
come in, and the one that waited sees what the other booked, an empty lot included. A material
lot is addressed at the quality the op sends. A
lot emptied by another channel or installation is refilled only with `override`
(`REMOVED_ELSEWHERE`); stock reserved for a job order or mission is never taken (`STOCK_EARMARKED`,
owner decision 2026-09-27; the reservations sit on the lot's shared rows, and a book-out takes
from each row only what its reservations leave free);
a stolen lot is refused while `APP_INVENTORY_STOLEN_MARKING_ENABLED` is `false`
(`STOLEN_MARKING_DISABLED`). The
mass-change guard counts a lot set to 0 or cut to a tenth of what it held when the client's window
opened, unless the batch's rises of the same material cover the whole fall (REQ-XCH-021). A fall and
a rise of the lot's stolen or not-stolen twin — same material, place and quality — are a marking,
not a book-out and a book-in: as much as both allow is marked through the Lager's own marking
(REQ-INV-053, a part split off as a new row, `INVENTORY_STOLEN_MARKED` / `_UNMARKED`), leaving
out rows backing a Materialbörse offer and the earmarked part of a row; the rest is booked (owner
decision 2026-09-27). A book-in is a new personal row without an org unit
(`INVENTORY_ITEM_CREATED`), which piece-counted stock then joins to the existing row as a book-in in
the Lager does (REQ-INV-026, owner decision 2026-09-27); a book-out runs the Lager's own
`DISCARD` book-out over the personal rows first, then the rows without an org unit, then the
oldest, and every offer it
lowers or removes is audited by that book-out (`MARKET_OFFER_REDUCED`, `MARKET_OFFER_REMOVED`,
`reason=stock`, REQ-MARKET-013) and counted in
`offersReduced` / `offersRemoved`. Each changed lot is journaled.

**Status:** read and write sides built in the backend, and the gateway's read route (`GET
/exchange/v1/me/stock`) and write route (`POST …/changes`) — WP 4.2 (#2085)

### REQ-XCH-017 — Ships sync with a link step before the first create

`link` attaches a client ship to an existing server ship; `upsert` and `remove` carry the ship's
`version`. A client links before it creates, so a Fleetview import is never duplicated. Purchase
data is never sent; the one exception is the coarse ship origin (REQ-XCH-057, ADR-0386).
Detaching a ship from a mission by removal is reported in `detachedFromMissions` and audited (`MISSION_UNIT_UPDATED`). Writes are audited in the Hangar domain
with the external client. A ship's `name` is optional and up to 255 characters, as in the web: an
unnamed ship is sent without it, and an upsert may leave it out (owner decision 2026-09-27). An
`upsert` sets the ship as sent: a `name` or `location` it leaves out is cleared, and only an absent
`fitted` keeps its value. An `upsert` may name the ship's org unit as `orgUnit`, one of the member's
stampable units of any kind or `null` for none (#2602, REQ-ORG-004). A create without it puts the ship in the
member's only stampable unit — a direct membership on an active unit, while the member holds the
stored role `KRT Member` (REQ-ORG-032) —, or in none when the member has none or several, and the
member can assign it later in the web with „Einheit ändern" (REQ-HANGAR-009, ADR-0258; owner
decision 2026-09-27, `HangarService.addShipForClient`,
`OrgUnitStampingService#resolveOrgUnitForClientCreate`). An update without `orgUnit` keeps the
stored unit, so an older client never clears a unit set in the web; an update that changes it also
sends the ship's `orgUnitVersion` and goes through the Hangar's unit change, which never moves the
ship's `version`; naming the stored unit writes nothing, even when the member has since left it. A
unit outside the member's stampable units rejects that op with `ORG_UNIT_NOT_ALLOWED`, and a
missing or stale `orgUnitVersion` with `ORG_UNIT_VERSION_CONFLICT`; the rest of the batch still
applies.

**Acceptance**

- [x] First sync against a Fleetview-imported hangar creates no duplicate.
  *`ExchangeShipWriteControllerTest`.*
- [x] A batch naming another member's ship never locks its row: the owner's concurrent edit does not
  hold it up. *`ExchangeShipWriteControllerTest`.*
- [x] A batch naming ships in descending id order and the member's own bulk change over the same
  ships both finish. *`ExchangeShipBatchLockOrderTest`.*
- [x] The feed carries the member's own ships only, without purchase data beyond the coarse origin
  (REQ-XCH-057), and answers a ship given to another member as a tombstone keyed by its `shipId`.
  *`ExchangeShipControllerTest`.*
- [x] A ship carries its org unit and `orgUnitVersion`, a ship without one no `orgUnit`; a change
  of a ship's unit, and a rename of a unit, bring its ships into the next delta pull and no other
  ship. *`ExchangeShipControllerTest`, `ExchangeWireContractTest`.*
- [x] A member of two units creates a ship in the unit the `upsert` names; a create without
  `orgUnit` is stamped as before; an update without it keeps the stored unit; `"orgUnit": null`
  with the right counter clears it without moving the ship's `version`, audited
  `HANGAR_SHIP_ORG_UNIT_CHANGED` with the client; a foreign unit and a stale counter reject only
  their own op. *`ExchangeShipWriteControllerTest`, `ExchangeShipChangeSetJsonTest`,
  `ExchangeSchemasTest`.*
- [x] A create without `orgUnit` counts only the member's active units and only while the member
  holds `KRT Member`: a deactivated second unit leaves the other one stamped, and a member without
  the role gets the ship without a unit. *`OrgUnitStampingStampableUnitsTest`.*
- [x] Every ship carries its type's `typeStatus` — flight ready, concept ship (hidden or not), not
  in the game — and the answer matches the published schema. *`ExchangeShipControllerTest`,
  `ExchangeSchemasTest` (fixtures `ship/*`).*
- [x] A concept mark set and lifted through the override brings every ship of the type, of every
  member, into the feed with its new `typeStatus`, and no ship of another type; a P4K GUID arriving
  and leaving does the same, while a GUID replaced by another, a hidden type and another edit of the
  type announce nothing. *`ExchangeShipControllerTest`.*
- [x] `V462` writes every ship into the feed once. *`V462ShipTypeStatusMigrationTest`.*
- [x] A re-announcement after a client's write makes the undo skip that ship as
  `CHANGED_AFTERWARDS`. *`ExchangeUndoControllerTest`.*
- [x] Every ship page served counts on `basetool_exchange_hangar_reads_total{route="ships"}`.
  *`ExchangeShipControllerTest`.*
- [x] A create or retype to a concept type that is not hidden applies and stores `PLEDGE`, also
  without `origin` and over a stored `UNKNOWN` or `IN_GAME`; a create or retype to a type no member
  may hold (a hidden concept type, a type without a P4K GUID that is no concept ship) is `rejected
  / SHIP_TYPE_NOT_HOLDABLE`, and an upsert keeping such a current type applies.
  *`ExchangeShipWriteControllerTest`.*
- [x] `IN_GAME` or `UNKNOWN` for a ship of a concept type, on a create, an update or a retype to
  one, is `rejected / ORIGIN_SET_BY_TYPE`, also on an import-locked ship; the rest of the batch
  still applies; a ship retyped away keeps `PLEDGE` and takes another origin again.
  *`ExchangeShipWriteControllerTest`.*
- [x] A retype of an assigned ship to a concept type releases it from the units of unfinished
  missions and counts them in `detachedFromMissions`; a `dryRun` reports 0 and writes nothing.
  *`ExchangeShipWriteControllerTest`.*
- [x] A `link`, an `upsert` with `shipId` and a `remove` naming a loaner are `rejected /
  IS_LOANER` and leave it as it is; the guard's denominator counts no loaner; the ship feed and its
  change log carry none. *`ExchangeShipWriteControllerTest`, `LoanerReconcileIntegrationTest`.*
- [x] The mass-change guard's denominator counts the member's concept ships, and an upsert
  renaming a ship to a concept type counts as a removal. *`ExchangeShipWriteControllerTest`.*
- [x] The undo restores a ship with its current or a holdable type; one restored with a concept
  type reads `PLEDGE` whatever its journaled origin held and counts as restored.
  *`ExchangeJournalStateTest`, `ExchangeUndoControllerTest`.*
- [x] A batch creating a ship that grants loaners counts them in `loanersAdded`; one removing the
  granting ship counts them in `loanersRemoved` and the mission unit a removed loaner left in
  `detachedFromMissions`; a `dryRun` reports 0 for each. *`ExchangeShipLoanerCountsIntegrationTest`.*

The ship feed keys a ship by its id and sends its `version`, the ship type's id as `shipType.bt`,
insurance as `LTI` or a number of months, and the location when it has one. A ship stored without
insurance, which the web's validation does not allow, reads as zero months. It sends the ship's org
unit as `orgUnit` `{id, name, shorthand, kind}`, absent when the ship has none, and always the
unit's own counter as `orgUnitVersion` (ADR-0258), which a unit change moves and `version` does
not. A change of the ship's unit is a ship change in the feed; a change of a unit's name or
shorthand re-announces every ship of that unit, attributed to whoever renamed it (trigger
`trg_org_unit_exchange_change`, V293, ADR-0261), so a client never keeps a stale unit. The unit is
the ship's as it is now, not necessarily one of the member's memberships (REQ-XCH-048).

**Every ship carries its type's `typeStatus`, never stale.** The feed sends the status of the
ship's type (`ConceptShips#typeStatus`, REQ-P4K-081) with the values of REQ-XCH-012, read for all
types of a page in one query; the server always sends it, it stays optional in `v1`, and hiding a
type does not change it. A ship whose type is merged away between the two reads of a page goes out
without it, and the merge's move of the ship brings it into the feed again (REQ-DATA-042). A ship of a
concept type is an ordinary entry and reads `PLEDGE`: the Hangar stores it so (REQ-HANGAR-017,
REQ-P4K-081). A change of a type's status brings every ship of that type, of every member, into
the feed again, in the transaction of the change:

- a concept mark set or lifted, by the override and by every later catalogue trigger that moves
  it, reaches the exchange through `catalogue.api.ShipTypeStatusObserver`, which
  `ExchangeShipTypeStatusFeed` implements;
- a P4K GUID arriving on a type or leaving it, which moves it between `NOT_IN_GAME` and
  `FLIGHT_READY`, re-announces through the trigger `trg_ship_type_exchange_change` (V462), whatever
  path writes the GUID; another edit of the type, its hiding included, announces nothing.

Both call `exchange_record_ship_type_ships`, which announces a ship at most once per writing
transaction and is attributed like every change of the feed (REQ-XCH-013). `V462` writes every ship
into the feed once, so a client holding a cursor learns the statuses without a new snapshot. A
re-announcement is a change of the ship's entry like a unit rename, so the undo of a client write
made before it skips the ship as `CHANGED_AFTERWARDS` (REQ-XCH-022).

The backend applies a change set at `POST /api/v1/exchange/me/ships/changes`
(`exchange.hangar.write`) in one transaction; the feed carries each ship's `externalId` for the
calling installation. A link belongs to one **installation** (owner decision 2026-09-27): each
installation links its own ids, so two installations with separate local databases never mistake
each other's ids, and a server ship is linked at most once per installation (`LINK_TARGET_TAKEN`);
re-linking an id moves it. `link` needs the member's own ship; `upsert` without `shipId` creates the
ship through the Hangar's own create and links it, unless the id is already linked, which answers
`VERSION_CONFLICT` so the client pulls first; `upsert` with `shipId` requires the ship's `version`
(`VERSION_CONFLICT`), writes through the Hangar's own update and links the id if it is not yet. An
`upsert` naming a ship the server no longer has brings it back as a new ship only when the calling
installation removed it or with `override` after asking the member (`REMOVED_ELSEWHERE`, owner
decision 2026-09-27); a ship the member never had is `unmatched`. `remove` requires the `version`,
detaches the ship from its mission units through the Hangar's delete (`MISSION_UNIT_UPDATED`) and
reports the count as `detachedFromMissions`. The ship type resolves through `catalog/resolve`, the
place like a stock lot's; an absent `fitted` keeps the ship's. Every write is audited in the Hangar
area with the client and journaled. Only the member's own ships are row-locked
(`ShipRepository.lockOwnedById`, owner in the `WHERE`): a ship id of another member, like an
unknown one, is `unmatched` and its row is never locked, so a batch cannot hold up other members'
web edits.

**Concept ships in a change set** (REQ-P4K-080, REQ-P4K-081, ADR-0420). The plan reads the
resolver's own `holdable` and `typeStatus` of each `shipType` (`ExchangeShipTypeResolution`), so a
change set refuses exactly the types `catalog/resolve` answers `holdable: false`:

- *Types.* A create, or a retype, may name a concept type that is not hidden. One that names a type
  no member may hold (a hidden concept type, a stale twin, an edition or module, a hidden or retired
  type) is `rejected / SHIP_TYPE_NOT_HOLDABLE`; an upsert keeping the ship's current type applies,
  whatever that type has become.
- *Origin.* An upsert without `origin` stores `PLEDGE` for a concept type, also when it retypes a
  ship to one. `IN_GAME` or `UNKNOWN` for a ship of a concept type (a create, an update, or a retype
  to one) is `rejected / ORIGIN_SET_BY_TYPE`, decided before the import lock, so it wins over
  `ORIGIN_LOCKED`, which stays for the import lock alone (REQ-XCH-057). Retyping away from a concept
  type keeps `PLEDGE`, editable again. A ship of a concept type is never fitted (REQ-HANGAR-016), so
  a `fitted: true` for it changes nothing.
- *Retype of an assigned ship.* It applies; the Hangar's update releases the ship from the units of
  planned and active missions with the gap notice (REQ-HANGAR-006, `HangarService#updateShip`
  returns how many it released), and `detachedFromMissions` counts them beside the units the
  removals detached; a `dryRun` reports 0.
- *Mass-change guard.* The denominator counts the member's own ships, concept ships included,
  loaners excluded (`ShipRepository#countOwnedBy`). The rule for an upsert changing both name and
  type is unchanged, also to or from a concept type.
- *Loaners.* A loaner (REQ-HANGAR-035) is no ship of the member: the ship feed, its change log and
  its snapshot never carry one, and a `link`, an `upsert` with `shipId` or a `remove` naming a
  loaner's id is `rejected / IS_LOANER`; no ship op locks (`lockOwnedById`), changes or counts a
  `LOANER` row. All ships of the member are locked in ascending id order before the first op is
  planned (`OwnedShipLocks#lockIdsOwnedBy`), and the mission units that carry one of them in
  ascending id order before the first op of a change set with a removal or a retype is applied
  (`ShipCommands#lockMissionUnits`), so a batch and a bulk change in the web queue instead of
  deadlocking, whatever order the client names the ships in and whichever loaners end with them; the
  undo of a ship or loaner change set takes the same locks before its first group. A change set's creates, retypes and removals change the member's loaners once,
  after the batch (REQ-HANGAR-036); so does its undo, and a loaner that returns starts afresh with a
  new `loanerId`; no undo restores a loaner itself. A client reads the loaners from their own feed,
  `GET /exchange/v1/me/loaners` (REQ-XCH-058), and changes them through their own change sets
  (REQ-XCH-060).
- *Result.* Two optional counters, `loanersAdded` and `loanersRemoved`, count the loaners the
  batch's reconcile added and removed (`ShipCommands#settleLoaners`), and `detachedFromMissions`
  also counts the mission units a loaner left because the batch removed or retyped its granting
  ship. Each counts only what is written: a `dryRun` reports 0. A loaner that leaves as a
  consequence of the batch is no removal for the mass-change guard.
- *Undo.* The undo restores a ship with its current or a holdable type. A ship restored with a
  concept type reads `PLEDGE`, whatever its journaled origin held, and counts as restored.

Additive in `v1` (REQ-XCH-026): three per-op reasons, two optional result counters, and `rejected
/ SHIP_TYPE_NOT_HOLDABLE` in place of `unmatched / UNMATCHED` for a type no member may hold,
recorded in the Exchange changelog.
A client never sends the loaners it reads from the RSI hangar as ships: the server cannot tell a
pushed loaner from a bought ship, so each would become an own ship of the member. The member's
loaners come from `GET /exchange/v1/me/loaners` (REQ-XCH-058).

**Status:** built in the backend, and the gateway's read route (`GET /exchange/v1/me/ships`) —
WP 4.4 (#2086), and its write route (`POST …/changes`); concept ships in change sets (#3725)

### REQ-XCH-018 — Org demand is anonymised and membership-scoped; locations are the non-hidden list

`GET /exchange/v1/me/org-demand` lists the open demand of the units the member belongs to, never
units the member merely oversees or administers: `materials[]` (material, `rawRefs[]`, open
quantity per `minQuality`, `source: material-order|item-order`) and `items[]` (item, open quantity,
`craftableByMe`), plus `updatedAt`. It carries no requester, assignee, order title, free text or
per-order breakdown and no low-count suppression; a client may cache it for up to 7 days. A client
approved for `exchange.demand.details` adds a per-order breakdown for the member's Logistician
units (REQ-XCH-047, ADR-0257); without it the answer is exactly as described here.
`GET /exchange/v1/catalog/locations` lists the non-hidden `location` rows with their UEX link and
their starmap `guid`, each `name` cut to the 200 characters `location` allows (REQ-XCH-026).

The backend serves the location list as `GET /api/v1/exchange/catalog/locations` (under
`exchange.catalog.starmap.read`, REQ-CATX-028), one query, a city link winning over a space-station link.

**A place linked to a P4K starmap object carries that object's `guid`** (REQ-P4K-037,
[ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md) decision 7):
the `p4k_uuid` of the starmap object it shares its id with (REQ-P4K-115), in lower-case canonical
form; a place whose object is stamped or hidden by an admin carries no `guid`. It is
additive in the v1 schemas `location` and `location-ref` (REQ-XCH-026) and appears wherever a
place does: the location list and the `location` of the stock, org-stock and ship feeds. `uex:
{kind, id}` stays and is not deprecated. The name a place carries is `location.name`, the curated
name, never the P4K name of the starmap object, which is a game text (ADR-0344). The write resolver
(`ExchangeLocationResolver`, REQ-XCH-016, REQ-XCH-017, REQ-XCH-042) tries `guid`, then `uex`, then
the exact name, then the name the exchange cut a longer name to (REQ-XCH-026), always among the
non-hidden places; a value that matches nothing falls through to the next. One `guid` names at most
one place (REQ-P4K-115).

**A change of what a place's reference serialises to re-announces the entries that carry it.**
When the `name`, `uex` or `guid` of a place changes — its curated name, its city or space station,
that city's or station's UEX id, or the GUID its object gives (a move to a new GUID, REQ-P4K-116 and
REQ-P4K-117, the sweep's stamp, an admin's hiding or un-hiding) — the
ship, stock and org-stock feeds re-announce every ship, stock lot and org-stock lot at that place,
so a client never keeps a stale reference. A change that leaves `{name, uex, guid}` as it was (a
city's display name, a starmap object's game text, the migration to the shared id) announces
nothing. The triggers of `V359` on `location`, `city`, `space_station` and `starmap_object` compare
the reference before and after (`exchange_location_ref`) and write the entries set-based through
`exchange_record_location_entries`, which skips an entry the writing transaction already announced:
an APPLY that relinks, hides and renames many places in one transaction announces each entry once.
The stock lots read the place's GUID through `LocationRepository.EXCHANGE_GUID`, so a lot carries no
GUID of a stamped or hidden object, like the location list and the ship feed.

The backend serves the demand as `GET /api/v1/exchange/me/org-demand` (`exchange.demand.read`): the
open and in-progress orders a unit of the member's memberships is responsible for. A material line
is the gap per material, quality floor (650 for „gut", else 0) and source, computed exactly as the
Materialbedarf computes it: required and booked are summed over the orders of one responsible unit,
each rounded to the material's precision, and the difference is clamped at 0 once — so stock booked
beyond one order's need offsets another order's gap in that unit — then the units are added up
(owner decision 2026-09-27; `ExchangeDemandParityTest`). `rawRefs` are the materials whose refined material it is. An item
line sums `max(0, ordered − delivered − earmarked)` per game item, and `craftableByMe` matches the
member's blueprints the way the order's blueprint coverage does (variant family when the order counts
variants). Lines with nothing open are left out; `bt` is the material's or game item's id.

Only a member who passes the web's job-order gate gets the demand: `ExchangeDemandService` asks
`RequestScopeResolver.canViewJobOrders()` — the same rule that opens the Aufträge area and the
Materialbedarf (REQ-ORDERS-034) — before reading any order. Any other member gets `200` with two
empty lists and `reason: "NOT_PERMITTED"`; a permitted member's answer carries no `reason`, even
when nothing is open. The exchange uses reduced authorities (REQ-XCH-009). The member qualifies
through membership in the active Profit area or one of its active squadrons or special commands,
including reach granted by a leadership seat. The rule runs on every request, so losing the last
qualifying unit withholds the feed even while orders stay open. A permitted member sees the demand of every
unit they belong to (owner decision 2026-09-28, #2095). `reason` is an optional field of
`org-demand.schema.json` with the one value `NOT_PERMITTED`; the gateway refuses any other value as
a relay failure.

**Acceptance**

- [x] A member who fails `canViewJobOrders` gets empty lists with `reason: NOT_PERMITTED` and no
  order is read; a member who passes it gets the demand without a `reason`; losing the last
  qualifying unit withholds the feed. *`ExchangeDemandServiceTest`,
  `ExchangeDemandControllerTest` (against the real gate and database), `ExchangeDemandParityTest`
  (the web's Materialbedarf is withheld by the same gate); `ExchangeOrgDemandRouteTest` relays the
  withheld answer and refuses an unknown `reason`; fixtures for both shapes under
  `docs/exchange/examples/v1/org-demand/`.*
- [x] An overseer who is not a member of a unit does not see its demand.
  *`ExchangeDemandServiceTest` — only the member's own units are asked.*
- [x] The feed's open quantities equal the Materialbedarf's gaps for the same orders.
  *`ExchangeDemandParityTest`.*
- [x] The response schema admits no name or free-text field outside the detailed orders of
  REQ-XCH-047. *`ExchangeOrgDemandRouteTest` pins the schema's field sets and the `reason` enum;
  outside `orders` the only names are catalogue names.*
- [x] A place carries its starmap object's `guid`
  and its curated name in the location list and the feeds; one whose object is stamped carries no `guid`; a
  write's `guid` wins over `uex`, and an unknown `guid` falls back to `uex` and the name.
  *`ExchangeCatalogControllerTest.aLinkedPlaceCarriesItsStarmapGuidAndCuratedName`,
  `ExchangeLocationGuidIntegrationTest`; the schemas' fixtures
  `location-ref/valid/by-guid.json` and `location-ref/invalid/guid-upper-case.json`.*
- [x] A rename, a UEX relink, a starmap relink and a stamped or hidden starmap object each
  re-announce exactly the ships, stock lots and org-stock lots at the places whose reference
  changed; a change that leaves the reference as it was announces nothing; an APPLY that relinks,
  hides and renames 200 places in one transaction announces each of their entries once.
  *`ExchangeLocationReannounceIntegrationTest`; a hidden object's GUID leaves the stock feed —
  `ExchangeLocationGuidIntegrationTest.theStockFeedCarriesNoGuidOfAHiddenStarmapObject`.*

**Status:** the backend location list is built — WP 3.1 (#2083); the backend's demand and the
gateway's demand route (`GET /exchange/v1/me/org-demand`) are built — WP 4.3 (#2095); the
job-order gate with `reason: NOT_PERMITTED` is built (#2095 follow-up)

### REQ-XCH-019 — Drafts keep review-before-commit

`drafts/blueprints` and `drafts/refinery-orders` stage an upload for review in the browser, as
REQ-INGEST-004 requires today; nothing is written until the member confirms.

**Acceptance**

- [ ] The SC Extractor's draft flows pass unchanged through the exchange routes. *As of 2026-09-28
  both sides are merged — the server routes (#2175) and the extractor's exchange client
  (basetool-sc-extractor #69–#71); the box closes with the extractor's 2.10.0 release at the go-live
  (#2088, #2092).*
- [x] A draft is checked against its schema, relayed, staged and answered with its handoff; a
  refused one stages nothing. *`ExchangeDraftRouteTest`.*
- [x] A client's drafts evict only its own oldest drafts for that member, never the extractor's
  uploads or another client's drafts. *`HandoffStagingServiceTest`.*
- [x] The backend previews a blueprint draft as an upload would and writes nothing; each draft
  needs its own capability. *`ExchangeDraftControllerTest`.*
- [x] A blueprint envelope of a `formatVersion` major other than 1 is refused by the gateway with
  `errors[]` at `/formatVersion` before the relay, and by the backend on the draft route and in the
  web import; any `1.x` passes. *`ExchangeDraftRouteTest`, `ExchangeDraftControllerTest`.*

The gateway checks a draft against `blueprint-draft.schema.json` or `refinery-draft.schema.json`
(`SCHEMA_INVALID`). **A blueprint envelope's `formatVersion` must have the major `1`** (owner
decision 2026-09-28): every `1.x` is read, a later minor only adds optional fields, and any other
major — the part before the dot must be exactly `1` — is refused. The schema is not narrowed, since
narrowing a `pattern` would break the v1 promise that schemas only grow; its description states the
rule, and the gateway checks it right after the schema, answering `400 SCHEMA_INVALID` with
`errors[{pointer:"/formatVersion", message:"unsupported major version"}]` before anything is
relayed. The backend checks it again: `ExchangeBlueprintDraftDto.formatVersion` carries
`@Pattern("^1\.[0-9]+$")` (a relayed refusal reaches the client as `SCHEMA_INVALID`), and the web
import refuses a well-formed other major with the localised
`error.personalBlueprint.formatVersionUnsupported` (REQ-INV-014). The gateway relays the draft to `POST /api/v1/exchange/me/drafts/blueprints` or
`…/refinery-orders` (`exchange.drafts.blueprints` / `exchange.drafts.refinery`). The backend builds
exactly what the extractor's upload builds: for blueprints it resolves each `ref` as
`catalog/resolve` does and previews a resolved ref under its product's name and any other under the
name sent — or its first key when it has none — so it lands among the unmatched rows for a manual
pick; repeats collapse to the earliest `acquiredAt`. For refinery orders it is the refinery import's
draft. A draft the backend refuses as malformed is `400 SCHEMA_INVALID`. The gateway stages the
answer as a handoff (`HandoffKind.BLUEPRINT` / `REFINERY`, at most `app.ingest.max-handoff-bytes`,
measured as the staged value with its handoff wrapper; a larger one is `413 PAYLOAD_TOO_LARGE`,
checked before staging and never cached), counts it against the exchange's byte budget and answers
`draft-result` with the `frontendUrl` of the blueprint import review or the refinery create form.
The handoffs sit in slots of their own per client and member — at most
`app.exchange.store.max-drafts-per-client-member` (10) live drafts, the oldest evicted — so a client
with a drafts scope can never evict another client's drafts (security review 2026-09-27). *(The
legacy extractor uploads' per-member slots they were kept apart from are removed since
2026-09-28.)* A draft that cannot be staged is `503 SERVICE_UNAVAILABLE` and counted as
`basetool_ingest_handoff_errors_total{reason="staging_unavailable"}` (`IngestStagingUnavailable`). As
write routes they take an `Idempotency-Key` and count against the daily quota.

The web blueprint import reads the same `basetool.blueprints` envelope as an upload, so a client's
offline file and its draft end in the same review (owner decision 2026-09-27, REQ-INV-014).

**Code:** `ExchangeDraftController` (backend and gateway), `ExchangeDraftService`,
`ExchangeHandoffStaging`, `HandoffStagingService#stageDraft` · **Status:** built in the backend and
the gateway — WP 3.2 (#2082); the extractor's side is WP 5.1 (#2088)

### REQ-XCH-020 — Writes are idempotent per client and member

Every write carries an `Idempotency-Key` (`400 IDEMPOTENCY_KEY_MISSING`), kept 1 h
(`app.exchange.store.idempotency-ttl`, owner decision 2026-11-07, ADR-0221 amendment 3) and keyed per
(client, member, key); a retry under the key after that runs as a new write, except where the
backend keeps the key itself: org-stock change sets (REQ-XCH-045), bank raises (REQ-BXCH-004),
job-order creates (REQ-OXCH-004) and take-overs of a shared loadout (REQ-LXCH-009).
Authentication, gates and rate limits run before the lookup; only results produced after them are
cached — never `401`, `403`, `429`, `503`,
`MASS_CHANGE_CONFIRMATION_REQUIRED`, `PESSIMISTIC_LOCK`, `HANGAR_LOANERS_BUSY`,
`RELOCATION_PENDING` or a `5xx`. A duplicate in flight gets `409 IDEMPOTENCY_IN_PROGRESS`; a reused key with a different request —
another method, path or body — `422 IDEMPOTENCY_KEY_REUSED`.
These two and `400 IDEMPOTENCY_KEY_MISSING` are the filter's own answers about the key, written
before anything is claimed, and are never cached; the cached statuses below are those of the route
behind the filter (`ExchangeIdempotencyFilter.cacheable`). An answer above
`app.exchange.store.max-result-bytes` (32 KiB), one the byte budget cannot take or one whose store
write fails is not cached, and a retry under its key runs again, except where the
backend keeps the key. The same holds for a write that outlasts the relay's read timeout
(REQ-XCH-023): it answers `502`, the backend can still commit it, and the repeat
then meets its own write instead of the lost answer. A repeated org-stock set gets its first
result (REQ-XCH-045), a refinery `create` is `ALREADY_EXISTS`, a refinery `delete` `ORDER_UNKNOWN`, and any
other op `unchanged` or `VERSION_CONFLICT`. A client connection that breaks loses nothing: the answer is stored and the repeat gets it.

The key is 8 to 128 characters of `[A-Za-z0-9._~-]` and is stored only as a hash, under
`ingest:xch:idem:<client>:<member>:<sha256>`; a request's fingerprint is the SHA-256 of method, path
and body. The same request under a known key is answered from the cache with `Idempotency-Replayed:
true`. Cached are the answers `2xx`, `400`, `404`, `409`, `410` and `422`, and never a staged mass
change, a `409 PESSIMISTIC_LOCK`, a `409 HANGAR_LOANERS_BUSY`, a `409 RELOCATION_PENDING` or the
backend's `422 IDEMPOTENCY_KEY_REUSED` (`ExchangeIdempotencyFilter.NOT_CACHED_CODES`): a cached
refusal would keep the request the key stands for from its own result; a lock conflict, a busy hangar
and a pending relocation applied nothing and tell the client to retry the same request — after a short
wait, or once the member
has chosen the home location — so the retry under its key must reach the backend again. Nor is
the `400 SCHEMA_INVALID` for a body that is not a JSON document cached: `GlobalExceptionHandler` marks that request `ExchangeIdempotencyFilter.NOT_REPLAYABLE`,
since a truncated body retried whole under its key must run, not meet `422`. The share of a loadout and
the take-over of a shared one carry the same mark: the first answers with a code, and the backend keeps
the key of the second with the copy (REQ-LXCH-009). A body of another
media type is `415
UNSUPPORTED_MEDIA_TYPE`, which is not cached either. The lock of a key in flight lives two minutes,
so a crashed request cannot block a key for the day. A store Redis cannot reach is `503
SERVICE_UNAVAILABLE`, never an unguarded write. That holds on every exchange route and for every
kind of Redis failure — a lost connection, a timeout, a refused command while staging a draft or a
mass change, or a store failure escaping a route — each answers `503 SERVICE_UNAVAILABLE` with
`Retry-After: 60`, never a `500`. Two Redis reads answer otherwise: an unreadable registry or
revocation mirror is `503 REGISTRY_UNAVAILABLE` (REQ-XCH-003) and a write quota that cannot be
counted is `503 SERVICE_UNAVAILABLE` (REQ-XCH-023), both with `Retry-After: 30`; a full byte budget
is `503 EXCHANGE_BUDGET_EXHAUSTED` with a `Retry-After` read from the budget (REQ-XCH-023).

The lock is `ingest:xch:idem-lock:<client>:<member>:<sha256>`, taken with `SET NX` and a random
per-request token. Holding it, the gateway reads the cache again: a duplicate that looked before the
first request stored its answer and took the lock after it was released replays that answer (or is
refused with `422` for another body) instead of running the write twice. The lock is released by a
compare-and-delete in one optimistic transaction (ADR-0389) only while it still holds the request's
own token, so a request that
outlived the two minutes never frees the lock of the request that took the key after it.

**Acceptance**

- [x] Replay, cross-member key, in-flight duplicate, uncached `429`. *The gates, limits and quota run
  before the cache, so a refused request never reaches it (`ExchangeIdempotencyFilterTest`: replay,
  reused key, in-flight duplicate, the cached and uncached statuses, a store that fails; the namespace
  holds the client and member, so one member's key can never answer another's).*
- [x] A duplicate that raced the first request's answer replays it; a lock is freed only by its
  holder. *`ExchangeIdempotencyFilterTest` (the lookup under the lock, replay and `422`);
  `ExchangeStoreRedisIntegrationTest` against a real Redis under the ingest ACL user: a duplicate held
  between its lookup and its lock replays instead of writing again, sixteen parallel duplicates run
  the write once per key, and an expired holder's token does not release the next holder's lock.*
- [x] A `409 PESSIMISTIC_LOCK` is not cached: the same change set retried under the same key reaches
  the backend again and gets its new answer, not a replay. *`ExchangeRefineryOrderRouteTest`,
  `ExchangeChangeRouteTest`.*
- [x] A `409 RELOCATION_PENDING` is not cached: the same stock change set retried under the same key
  reaches the backend again and gets its new answer, not a replay. *`ExchangeChangeRouteTest`.*

**Enforced by:** `ExchangeIdempotencyFilterTest`, `ExchangeStoreRedisIntegrationTest`,
`ExchangeChangeRouteTest` (a body that is no JSON, one of another media type and a pending
relocation are never cached),
`ExchangeRefineryOrderRouteTest` (a lock conflict is retried, not replayed) ·
**Status:** built — WP 3.2 (#2082)

An admitted body already buffered by the payload limit is fingerprinted through an independent
read-only byte-buffer cursor, including when other servlet wrappers surround it. It is not read
into another full-body array. Replay response size is checked before copying or decoding its
body; an oversized answer is delivered normally and its reservation is released without caching.
`ExchangeBufferedBodyTest` covers wrapper preservation and oversized delivery; byte-exact
fingerprints, claims and replay budgets retain their existing contract.

### REQ-XCH-021 — Mass changes are confirmed by the member in the browser

Per client, member and resource over a rolling 24 h, a batch that takes the window above 25
removals, or above 20 % of (current count + entries removed in the window) with at least 5, is
staged and answered with `MASS_CHANGE_CONFIRMATION_REQUIRED` and a confirmation URL under
„Verbundene Anwendungen". Removals are `remove`, a quantity set to 0, a lot's reductions
accumulated to ≥ 90 % within the window, and a ship update that changes name and type; a move
within one batch is not a removal. Only the member's browser session can confirm. The org stock
counts per client, writer and pool instead, with its own removals (REQ-XCH-046). For refinery
orders only a `delete` is a removal; `cancel` and `good-remove` never count (REQ-XCH-055). For
loaners a `hide` is a removal, counted against the member's shown loaners, and an `update` or a
`show` never is (REQ-XCH-060); a held-back loaner batch is confirmed like a ship batch, under the
resource name `loaners`. No job-order write counts for the guard: each is a single route on one
order and none removes it (REQ-OXCH-005). For loadouts and for their notes only a delete counts,
each against its own number (REQ-LXCH-008); a held-back batch is confirmed under the resource name
`loadouts` or `loadout-notes`.

**Acceptance**

- [x] One test per counting rule, including repeated 89 % cuts and a move. *The thresholds
  (`ExchangeMassChangeGuardTest.theWindowTripsAbove25OrAboveAFifthWithAtLeastFive`), the 24 h window
  (`…theWindowIsTheLast24HoursOfTheClientsRemovals`), `remove`
  (`ExchangeBlueprintWriteControllerTest.aBatchThatRemovesTooMuchIsHeldBackWholly`), a quantity set to 0
  and the exempt move (`ExchangeStockWriteControllerTest.emptyingEveryLotIsHeldBackButAMoveIsNot`),
  repeated cuts — 100 → 50 → 11 passes, → 10 trips
  (`…repeatedCutsCountOnlyOnceTheyReachNinetyPercentOfTheWindowStart`) — and a ship's name-and-type
  change (`ExchangeShipWriteControllerTest.anUpdateThatChangesNameAndTypeCountsAsARemoval`). A ship's
  `remove` has no test of its own; it shares `ExchangeShipWriteService.isRemoval` with the name-and-type
  case. Ticked 2026-09-28.*
- [x] A batch is not confirmed after the client or installation was disconnected, or the client
  suspended, since its staging, nor past its 30-minute staging lifetime. After that neither the
  session nor Redis holds its text. The expiry in session Redis matches the absolute staging
  deadline to the millisecond, including after a confirmation refused with `409`.
  *`ExchangeMassChangeControllerTest`,
  `ConnectedAppsConfirmRelayControllerTest`, `HeldMassChangeStoreTest`, `HeldMassChangeIntegrationTest`,
  `MassChangeExpiryTest`, `RedisAclIngestIntegrationTest`.*
- [x] A held batch replaces only the same client's older held batch for that member, never another
  client's or an extractor draft. *`HandoffStagingServiceTest`, `ExchangeChangeRouteTest`.* The
  confirmation page keeps consumed batches by handoff id and the backend confirms each on its own,
  so neither needed a change.
- [x] While a held batch waits unopened, a byte-identical resend of it by the same installation to the
  same resource gets the same `confirmationUrl`, is neither relayed nor staged again, and counts as a
  repeat, not as a held batch (ADR-0281).
  *`ExchangeChangeRouteTest.aResentHeldMassChangeGetsTheStagedLinkWithoutBeingRelayedOrStagedAgain`,
  `HandoffStagingServiceTest.shouldFindTheLiveMassChangeOfARecordedDigestUntilItIsConsumed`,
  `RedisAclIngestIntegrationTest.theMassChangeDigestRunsUnderTheIngestUser`.*
- [x] A confirmation the backend refuses with `409` can be repeated and applies once; one whose
  outcome is open cannot.
  *`ConnectedAppsConfirmRelayControllerTest.aConfirmationRefusedByAnotherWriteCanBeRepeated`,
  `….aConfirmationWhoseOutcomeIsOpenIsNotRepeated`, `connected-apps-confirm.test.mjs`.*
- [x] The confirmation page says for each resource what of the change can be taken back, and says of
  loadout notes that nothing can; a resource without a text of its own fails the build.
  *`ConnectedAppsConfirmControllerMvcTest.thePageSaysForEveryResourceWhatCanBeTakenBack`,
  `….theTextOfAResourcePromisesNoMoreThanItsUndoKeeps`, `connected-apps-confirm.test.mjs`.*
- [x] The summary names removals as such. *`ExchangeOpSetTest`, `ExchangeMassChangeControllerTest`,
  `connected-apps-confirm.test.mjs`.*

The counting rule is `ExchangeMassChangeGuard`: over the journal's live removals of the client,
member and resource in the last 24 hours plus the batch's, a batch trips above 25, or when that total
is at least 5 and more than a fifth of the current count plus the window's removals. Each resource's
write service decides what in its batch is a removal.

A stock lot is judged once per batch, by what it held before the batch and what the batch leaves it with. It
counts as removed when it is set to 0 or cut to at most a tenth of what it held when the
client's window opened, taken from the lot's first journal entry in the window. A fall is a move and
does not count when the batch's rises of the same material or item still cover all of it, the falls
taken in the batch's order — a single piece added elsewhere does not hide an emptied lot (owner
decision 2026-09-27).

A ship counts as removed by `remove`, and by an `upsert` that changes both its name and its type.
Nothing compares a ship with its state when the window opened, so a batch that retypes every ship,
or clears every name and location, counts no removal. The owner kept that rule on 2026-09-27
(security review 2 of #2092, L2) and accepted the gap: the journal records every such write and the
member's undo restores it; the threat model lists it as an accepted risk.

The gateway sets an absolute expiry in shared Redis when it stages a batch. Unopened batches
expire at `stagedAt` plus the configured handoff lifetime, capped at 30 minutes. A delayed
write cannot extend that deadline. If the deadline passes while settling the budget or
recording the digest, the gateway returns `503 SERVICE_UNAVAILABLE` without a confirmation
link. This counts as a staging failure. A resend after expiry is evaluated anew.

The shared index for a client and member keeps only handoff IDs. Each push renews the
index for the full capped lifetime so a delayed update cannot shorten the slot of a newer
batch. This leaves each document and its digest on their original deadline.

When the backend answers `MASS_CHANGE_CONFIRMATION_REQUIRED`, the gateway stages the change set with
its client, installation, resource and `stagedAt` (the gateway's clock) in the handoff staging
(`HandoffKind.MASS_CHANGE`, one slot per client and member, `ingest:handoff-index:mass:<client>:<sub>`,
apart from the drafts — a client's newer held batch replaces its own older one, never another
client's (owner decision 2026-09-27) — at most `app.exchange.store.max-mass-change-bytes`,
512 KiB, counted against the exchange's Redis budget) and answers `409` with a `confirmationUrl` to
`/connected-apps/confirm?handoff=<id>`. A change set too large to hold — measured, like a draft, as
the staged value with its wrapper — is `413 BATCH_TOO_LARGE`, checked before staging and never
cached.

A client that resends a held batch must not evict the link the member was just shown (ADR-0281).
Beside the staged batch the gateway records `ingest:handoff-digest:mass:<client>:<sub>` for the
handoff's lifetime: the SHA-256 of the installation's key thumbprint, the resource and the change set
as the gateway serializes it, with the handoff id and the guard's `detail`. Before relaying a change
set that is not a dry run, after the quota count, the gateway compares its digest; when it matches and
the handoff is still staged (not yet opened by the member), the answer is the same `409` with the same
`confirmationUrl` and `detail`, nothing is relayed or staged, the answer is not cached, and the resend
counts `basetool_ingest_exchange_mass_changes_repeated_total{client_id}` instead of the backend's
`outcome="held"`. Any other change set, the same one from another installation, or one sent after the
member opened the link or it expired, is relayed as before. The gateway skips recording the
digest if the handoff has expired during budget settlement. It reads the digest with `GET` and sets it
with `SET` using the handoff's absolute expiry. A failed digest lookup or write leaves the next
request subject to a fresh evaluation.

The confirmation link opens `/connected-apps/confirm?handoff=…`. As ADR-0110 requires, loading the
page consumes nothing: its script strips the id from the address bar and consumes the staged batch
with an explicit request, after which the batch waits in a key of its own in `redis-session`
(`basetool:session:mass-change:<sub>:<handoff id>`, `HeldMassChangeStore`) and the browser names it
only by its handoff id, so it cannot alter the batch or its client. The key ends with what is left of
the staging lifetime, never with a fresh one, and is deleted on „Bestätigen“ and „Verwerfen“.
Redis gets the absolute expiry time. A reply received at or after that instant cannot make the
batch available for preview or confirmation. The member's session holds the handoff id alone,
and only that session gets at the batch. The staged
entry is keyed by the member's subject (`ingest:handoff:<sub>:<id>`), so only that member can open
it; the developer site still tells a client to treat the link like a draft's `frontendUrl`, as a
secret it never logs or shares (`docs/exchange/sync-guide.md`). The change set, its `stagedAt`
and the request's `idempotencyKey` (used for the org stock, REQ-XCH-045)
come only from the gateway's staged entry and travel from there through the frontend to the backend;
no browser request field is read for any of them (the endpoints take a handoff id alone,
`ConnectedAppsConfirmRelayControllerTest.aBrowserSuppliedChangeSetOrStagingTimeIsNeverBelieved`),
and the backend's `/api/v1/connected-apps/**` answers only the web client's own token
(`ConnectedAppsGate`), which the member never holds. The batch
carries its `stagedAt` through the frontend to the backend, and the staging lifetime of 30 minutes
counts from it everywhere: the frontend neither loads nor applies a batch older than that (`404`),
and the backend refuses it (`403`; a `stagedAt` more than a
minute ahead of its clock is `400`). The backend re-checks what the gateway checked — the global
switch, the client active with the write capability, the client not suspended since `stagedAt`
(an `EXCHANGE_CLIENT_SUSPENDED` audit event at or after it refuses even a client active again), the
client not disconnected by the member at or after `stagedAt`, the installation not disconnected —
then previews the batch as a dry run and, on „Bestätigen", applies it without asking the guard
again, in one transaction recorded in the change log as the installation's own write and audited as
`EXCHANGE_MASS_CHANGE_CONFIRMED` (`POST /api/v1/connected-apps/mass-changes/preview|confirm`,
member session only). „Verwerfen" drops it; a batch confirmed or dropped once is gone. A `409` of the
confirmation wrote nothing — another write held a row of the batch or changed one — so the frontend
keeps the batch for the rest of its staging lifetime and the member can confirm it again: the page keeps its
preview, and on `OPTIMISTIC_LOCK` loads it anew. After an answer that never came (a timeout, a `5xx`)
the outcome is open and the batch is gone. The preview
of a loaner batch lists the loaner types it hides in a chip line „Blendet aus" below its summary,
one data chip per type with the number of the member's loaners of it, in name order
(`hiddenLoaners`, REQ-XCH-060).

**The page promises only what the undo keeps.** The summary says „entfernen“ when every applied op takes
an entry away, and names the number of removals beside other changes (`removed`,
`ExchangeOpSet.removes`): a blueprint, ship, refinery order, loadout or note that is removed, and a
lot whose target quantity rounds to zero in its unit (REQ-XCH-016). Hidden loaners stand in
their own chip line instead. A line below it says what the undo
(REQ-XCH-022) does not bring back:

| Resource | Not brought back |
| --- | --- |
| blueprints | nothing |
| stock | notes and Materialbörse offers |
| org-stock | notes, Materialbörse offers and sale proceeds |
| ships | notes and shares of their loadouts, loadouts on loaners that go, mission assignments |
| loaners | mission assignments |
| loadouts | notes, shares and the choice for a mission |
| refinery-orders | a yield already booked into stock, which the member takes back in the warehouse |
| loadout-notes | everything: deleted and overwritten notes are gone for good (REQ-LXCH-008) |

The preview and the confirmation run as long as the gateway's relay of the same batch may take:
the frontend calls both within a 30-second budget (`ExchangeBackendClient.MASS_CHANGE_RESPONSE_BUDGET`,
the gateway's exchange read timeout) instead of its default backend time limit, so a held batch of
up to 500 ops is previewed rather than timed out. The page never stays on „Wird geladen …": a
preview the backend refuses with `404` or `403` shows the expired or refused state, and any other
failure — a timeout, an unavailable backend, a lost connection — shows a retryable message with
„Erneut versuchen". A repeated load of a handoff this session already consumed previews the batch
kept for it, within its staging lifetime; another session gets `404`
(`ConnectedAppsConfirmRelayControllerTest.aRepeatedLoadPreviewsTheChangeSetThisSessionKeeps`).

**Status:** built — WP 3.3 (#2083), WP 4.1 (#2084), WP 4.2 (#2085), WP 4.4 (#2086), WP 3.2 (#2082),
WP 4.5 (#2087)

### REQ-XCH-022 — Every exchange write is journaled and can be undone

Each exchange write is journaled for 90 days. The member can undo a client's writes since a point
in time from „Verbundene Anwendungen" — the org-stock writes they made as a Logistician included
(REQ-XCH-046); undo is version-checked, skips and reports rows the member
changed afterwards or a merge removed, and does not restore Materialbörse offers. An admin can run
the same undo for every member of one client at once (REQ-XCH-034). Refinery-order writes are
journaled and undone section by section (REQ-XCH-056). Bank requests (ADR-0354) and job-order
writes (REQ-OXCH-005, ADR-0407) are the two exceptions: they are neither journaled nor undone, and a
wrong job-order write is repaired in the web, found through the audit viewer's client filter.
Both undo pages say so: the member's names bank requests and job orders as not undone, and the
admin's bulk undo names both with the audit viewer's client filter (REQ-OXCH-005). **The question
is short on both pages, so that it can be read on a phone:** at most two sentences, the second for
these two exceptions, and a list of at most four points. They name what others changed since, which
shares end, what a loaner that goes takes along, and what the undo does not set back: notes,
Materialbörse offers and sale proceeds. The member sees the period selector before the list.
At 360 × 780 CSS pixels the last warning is visible without scrolling. On shorter screens the
member can scroll through the warnings while the actions remain visible.
When another undo is running and the browser loses focus on the disabled button, the selector
takes focus in the open dialog. Neither page grows wider than a phone: an application's
permissions and names without a blank wrap
(`ExchangeConnectionsE2eTest.undoingLoadoutsOnAPhoneNamesTheOneTheMemberShared`). Loadout writes
are journaled and undone, notes journaled without their text and never undone (REQ-LXCH-008). An undo
ends the shares the client made. **Undos of one member run one after the
other**, the member's own and an administrator's: the second one finds what the first set back closed, so
a removed entry comes back once. Each undo takes the member's undo lock before it reads the journal and
before every other lock; a bulk undo undoes each member in a transaction of its own and holds one of
these locks at a time (REQ-XCH-034). The member's own undo waits for the lock at most 500 ms
(`ExchangeUndoLock`). It is then refused with `409 EXCHANGE_UNDO_RUNNING` and a message in the member's
language, and it changes nothing, also not later. An administrator's run waits 1.5 s and tries the
member again (REQ-XCH-034). An undo that sets stock or refinery orders back or ends shares then waits for the
Profit hierarchy up to the general lock timeout, 25 s (`APP_DB_LOCK_TIMEOUT_MS`, REQ-DATA-009), and holds
nothing but its undo lock meanwhile. **For each later lock every undo waits at most 1.5 s**
(`LockWaitBound#MEMBER_WRITE`), because a patch change waits for the hierarchy it holds. Past that the
member's own undo answers `409 PESSIMISTIC_LOCK`, or `409 HANGAR_LOANERS_BUSY` for the loaner locks, and
nothing is undone. The frontend gives the member's undo 80 seconds to return its result
(`ConnectedAppsPageControllerMvcTest#anUndoIsRelayedAndItsResultComesBack`), inside the edge's
90-second response limit. A full first sync can take longer to undo than the ordinary five-second budget
(`ExchangeBackendClientTest`). The backend client does not retry the write. An undo that waits for the hierarchy
or for several locks in a row can still outlast the page's request and commit. The page then says the outcome
is open and that the member should check their data once the Basetool answers again (`undoOutcomeUnknown`).
It offers no reload, which would lose the page while the server does not answer. This notice and the result
of an undo stand in the same place on the page and get the focus, since the button that opened the dialog is
gone with the refreshed list.

A stock journal without recoverable physical quantity identity still supports the same ordinary
quantity undo. Its restored unknown portion contributes to current stock coverage, but cannot
create new Staffel contribution credit; exact known composition remains preserved when available
([REQ-ORDERS-024](orders-material-claims.md), ADR-0360). This adds no member action and changes no
existing skip, authority or version rule.

New internal personal-stock journal states may retain the actual admitted operation step in both
the before and after facts. Use that ordering only for matching states inside the same database
transaction and server batch; it does not reorder independent groups or other batches. Complete
quantity composition is optional: missing historical proof is distinct from known empty quantity.
A known before-boundary must come from the actual coherent operation sequence, never UUID order,
timestamps or an inferred physical identity. This metadata adds no Exchange request field or member
action and preserves the existing public skip reasons.

**Acceptance**

- [x] Undo after a later web edit skips that row and reports it. *`ExchangeUndoControllerTest`.*
- [x] An undo started while a client write of the same lot runs waits for it and skips the lot as
  `CHANGED_AFTERWARDS`. *`ExchangeStockWriteConcurrencyIntegrationTest` (PostgreSQL). Corrected
  2026-09-28: the undo checked before it locked, and set the lot back over the write.*
- [x] A loaner goes back to its location, fitted mark, unit and hide mark while the member still
  holds it and nothing changed it since; one changed afterwards is `CHANGED_AFTERWARDS`, one no
  longer held `GONE`; the admin's bulk undo limited to `LOANER` shows a hidden loaner again.
  *`ExchangeLoanerWriteControllerTest`, `ExchangeBulkUndoControllerTest`.*
- [x] Of two undos of the same span at once a removed ship comes back once: an administrator's run waits
  for the member's undo and finds nothing left, and the member's own is refused with
  `409 EXCHANGE_UNDO_RUNNING`. *`ExchangeUndoControllerTest`.*
- [x] The undo question of the member and of the admin is two sentences and four points, in German and
  English. *`ConnectedAppsPageControllerMvcTest`, `AdminExchangeClientsPageControllerMvcTest`,
  `JobOrderConnectedAppsTextsTest`.*
- [x] The page of an undo without an answer says that the outcome is open, and offers no reload. This
  notice and the result of an undo have the focus. *`connected-apps-undo-outcome.test.mjs`,
  `ConnectedAppsPageControllerMvcTest`,
  `ExchangeConnectionsE2eTest.undoingLoadoutsOnAPhoneNamesTheOneTheMemberShared`.*
- [x] Several writes of one change set to one entry are taken back to the state before the first.
  *`ExchangeLoadoutUndoTest`.*
- [x] An entry without a change-log entry is skipped, the reach follows the configured retention, a
  removed ship of a member of several units comes back without a unit, and a replaced link is not
  put back on another member's ship. *`ExchangeUndoControllerTest`.*
- [x] A client's unit change is undone through the Hangar's unit change without moving the ship's
  `version`, a removed ship comes back in its earlier unit, an earlier unit the member has left is
  not restored and does not fail the undo, and an entry journaled without `orgUnit` leaves the unit
  alone. *`ExchangeUndoControllerTest`.*
- [x] Each resource's journal state is written and read back by one class, a snapshot reads back as
  the state it was taken from, and an entry in the shape an earlier writer journaled still undoes.
  *`ExchangeJournalStateTest`.*

The journal is `exchange_journal`: one row per written entry with the client, installation, change
set, resource, key, action, whether it counts as a removal, the entry before and after as JSON, the
writing transaction's id, the time and a sequence number. An undo walks the entries in the order
they were written, which the sequence number alone holds. An entry the undo closed also keeps how far
the undo moved a ship's active mark (REQ-LXCH-008). Each resource's state is a typed
record that one class per resource writes, reads back and restores (`ExchangeBlueprintJournal`, `ExchangeStockJournal`,
`ExchangeShipJournal`, `ExchangeOrgStockJournal`, `ExchangeRefineryOrderJournal`,
`ExchangeLoanerJournal`, `ExchangeLoadoutJournal`; ADR-0285), in the same JSON keys for every version
of the writer. It is written in the write's own transaction, purged with the
change feed after 90 days by `exchange_change_retention`, exported under Art. 15, stays with the
source account on a merge, and its states are searched by the Personensuche.
The journaled resources are `ExchangeResource` — blueprints, stock, ships, org stock, refinery
orders, loaners, loadouts and loadout notes (REQ-LXCH-008) — the same ones the mass-change guard
and, but for the notes, the undo cover; a bank booking request
has a feed but no journal and no undo (ADR-0354).

A loaner (`LOANER`, keyed by its `loanerId`, REQ-XCH-060) journals its type, location, fitted mark,
unit and hide mark (`LOANER_UPDATE`, `LOANER_HIDE`, `LOANER_SHOW`). Its undo takes the member's
loaner locks (REQ-HANGAR-036) and puts the location and fitted mark back through the Hangar's loaner
edit, the unit through the unit change behind its counter (only to one of the member's stampable
units or none) and the hide mark, while the member still holds the loaner and those four fields read
as the client's last write left them; one whose location, fitted mark, unit or hide mark changed
since is `CHANGED_AFTERWARDS`, one no longer held, or whose earlier place is gone, is `GONE`. A
change of the loaner's granting types (REQ-HANGAR-036), which brings it into the loaner feed, does
not block the undo. No undo creates or removes a loaner: a ship undo brings the
loaners in line with the restored ships, and a loaner that returns gets a new `loanerId`.

The member undoes from „Verbundene Anwendungen" with `POST /api/v1/connected-apps/{clientId}/undo
{since}` (member session only), reaching back at most as far as the configured journal and
change-log retention (`app.exchange.change-retention.max-age`, 90 days by default). Each entry the
client wrote in the span goes back to its state before the client's first write there — a blueprint
added or removed, a lot set back through the Lager's own book-in and book-out, a ship deleted,
updated back or recreated under a new id without its mission units — unless the entry's latest
change-log entry is not the client's last write, or is missing, then it is skipped as
`CHANGED_AFTERWARDS`: without the change-log entry nothing proves that nobody changed the entry
since. One that no longer belongs to the member or names something gone is skipped as `GONE`. A
ship is locked only when it is still the member's; one given to another member is skipped without
locking its row. The originally declared lots are locked like a stock write's (ADR-0229) before
restoration, in the order of their keys, so an undo meeting a running write waits for it
and then skips its lot as `CHANGED_AFTERWARDS`. After evidence-guard waits and again after the
complete lot-lock wait, apply the existing skip and authority checks before resimulating accepted
restorations. Each selection may only drop unchanged declarations from the preceding selection in
their original order; the complete initial resource and evidence plan and final restoration proofs
still govern every retained operation. A ship also goes back to the org unit its journaled
earlier state names (`orgUnit`, none included): one that still exists moves there through the
Hangar's unit change behind its current unit counter (REQ-HANGAR-009, ADR-0258, audited
`HANGAR_SHIP_ORG_UNIT_CHANGED`, its `version` untouched), and a recreated one is created in it. An
earlier unit outside the member's stampable units leaves an existing ship in its current unit and
the entry still counts as restored (REQ-ORG-004). A recreated ship whose unit is not restored, or whose
journaled state has no `orgUnit` key, is stamped like a client's create (REQ-XCH-017): the member's
only stampable unit, or none for a member with none or several; an existing ship whose state has no
`orgUnit` key keeps its unit. Links the client made are taken back, and a
link one of them replaced is put back only while the ship is still the member's. The restored
entries' journal rows are marked undone, the undo is audited as `EXCHANGE_CHANGES_UNDONE` (restored
and skipped counts) and counted in `basetool_exchange_undo_total{resource,outcome}`, and the
member's pages refresh live.

**Status:** journal and undo built — WP 3.3 (#2083), WP 4.1 (#2084), WP 4.2 (#2085), WP 4.4 (#2086),
WP 4.5 (#2087)

### REQ-XCH-023 — Rate limits, quotas and a hard Redis budget

Per-minute buckets per (client, member) and per client run in-process; daily write quotas live in
Redis (`ingest:xch:quota:*`). All gateway-written exchange data in Redis is bounded to 4 MiB per
client and member, 64 MiB per client and 128 MiB in total (owner decision 2026-11-07, ADR-0221
amendment 3), counted per stored value with a fixed
per-entry overhead (an estimate of Redis's own bookkeeping, not a measurement of its memory — see
*The byte budget* below); above a limit the gateway
answers `503 EXCHANGE_BUDGET_EXHAUSTED` with a `Retry-After` of when enough of the budget expires
(below) and gives the write's daily quota count back. A batch holds at most 500 ops (`413 BATCH_TOO_LARGE`).
Responses carry `RateLimit` and `Retry-After` headers. The account check has its own tight limit.

**The limits** (owner decision 2026-09-27; `app.exchange.limits.*`):

| Limit | Default | Where |
| --- | --- | --- |
| requests per client and member | 120 per minute — a registry client's `requestsPerMinute` overrides it, at most 1200 | in-process bucket |
| requests per client, over all its members | 1200 per minute | in-process bucket |
| account checks per client and member | 10 per hour | in-process bucket |
| catalogue requests per client and member (`catalog-member-per-minute`) | 60 per minute — `catalogMemberRequestsPerMinute` overrides it, at most 600 | in-process bucket, the only per-minute bucket of the catalogue domains' entry points and pages (REQ-CATX-014) |
| catalogue requests per client, over all its members (`catalog-client-per-minute`) | 600 per minute — `catalogClientRequestsPerMinute` overrides it, at most 6000 | in-process bucket |
| catalogue transfers per client, member and domain (`catalog-transfers-per-day`) | 10 per UTC day — `catalogTransfersPerDay` overrides it, at most 100 | Redis, `ingest:xch:catq:<client>:<member>:<domain>:<variant>:<day>` and the counted version's mark `ingest:xch:catv:<client>:<member>:<domain>:<variant>:<version>:<day>`; kept until the end of the following UTC day (REQ-CATX-014) |
| write requests per client and member | 500 per UTC day — `writesPerDay` overrides it, at most 5000 | Redis, `ingest:xch:quota:<client>:<member>:<day>`, created with its expiry by `SET NX EX`, then `INCR`; kept until the end of the following UTC day |
| trade-route job starts per client and member (`trade-route-jobs-per-day`) | 300 per UTC day, validated 1 to 5000 | Redis, `ingest:xch:trq:<client>:<member>:<day>`, written as the write quota's counter; `429 TRADE_ROUTE_DAILY_CAP` before the relay (REQ-TXCH-009) |
| live DPoP proofs per member (`dpop-proofs-per-member`) | 600, per path scope | in-process `jti` replay cache (REQ-XCH-006) |
| live DPoP proofs in total (`dpop-proofs-total`) | 100 000, per path scope | in-process `jti` replay cache (REQ-XCH-006) |
| change sets of more than 100 ops relayed at once, over all clients and members | 4 | in-process bulkhead `exchangeLargeChangeSets` (`resilience4j.bulkhead.instances.…max-concurrent-calls`) |

The write routes are the seven `…/changes` and `…/drafts/…` routes, the three bank request
writes of REQ-BXCH-004 and the job-order create of REQ-OXCH-004, one unit each (`ExchangeRoutes`); the org
stock's change set counts once more for every op after its first (REQ-XCH-045). The write routes of the loadouts and of
their notes count one unit each (REQ-LXCH-006, REQ-LXCH-007), as do sharing, ending a share and taking
one over; opening a code counts none, since it writes nothing (REQ-LXCH-009). The refinery-order
change set (REQ-XCH-052) counts **once per request**, however many
ops it holds, as the blueprint, stock and ship sets do (ADR-0351). A request over
a per-period limit is `429 RATE_LIMITED`, over the quota `429 QUOTA_EXCEEDED`, each with
`Retry-After` (the quota's until the next UTC day); a quota that cannot be counted is `503
SERVICE_UNAVAILABLE` with `Retry-After: 30`, never a free pass. Every attempt at a write route
counts, retries, replays and refusals included, except a `503 EXCHANGE_BUDGET_EXHAUSTED`: the
limit filter notes the counter on the request (`ExchangeQuotas.COUNTED`) and a budget refusal gives
that one count back (a `GET` and a `DECRBY` in one optimistic transaction that never goes below
zero or creates a counter, ADR-0389). Before, a client that honoured the refusal's `Retry-After` burned its 500 writes in
about eight hours of refusals (load test of 2026-09-28, finding 5). Every admitted answer carries
`RateLimit-Policy: <limit>;w=60` and `RateLimit: limit=…, remaining=…, reset=…` for the member's
bucket — on a catalogue domain's entry point or page the member's catalogue bucket, which
replaces the general buckets there (REQ-CATX-014). The in-process buckets live per gateway
instance and are bounded (least recently used out).

**The relay's capacity** (load test of 2026-09-28, finding 3). The exchange relay has its own JDK
client, circuit breaker (`exchange`) and bulkhead. *(They were kept apart from the extractor's
handoff relay — `BackendImportClient`, breaker `backend` — which is removed since 2026-09-28.)* A change set of more than 100 ops takes one of four slots while it is
relayed; without a free slot it is not relayed but answered `503 RELAY_BUSY` with
`Retry-After: 10`, counted as `relay_busy`, and — a `5xx` — never cached for its key; like a
budget refusal it gives its daily write-quota count back (owner decision 2026-09-28). A set of at
most 100 ops needs no slot. The relay's read timeout is **30 s** (the removed extractor relay's was
15 s): a
500-op stock set took up to 10.6 s at p99 with four in flight on a member with about 15 000
journal rows (4.2 s on fresh data), and past the timeout the gateway answered `502` while the
backend still committed, so the client's retry met `VERSION_CONFLICT` on its own write. The
timeout stays below the idempotency claim's two minutes and the edge proxy's 90 s. Why four:
one to four concurrent 500-op sets kept the p50 at 2.1 s, eight rose to 2.9 s (and on a member
with history reached the old 15 s timeout), sixteen collapsed to 12.4 s with the backend at its
3-CPU limit. The breaker's and the bulkhead's meters, `ExchangeLargeChangeSetsBusy` and the
Exchange dashboard's *Relay capacity* row watch it (REQ-XCH-028).

**In front of them**, before the token is read, the ingest-wide per-IP bucket
(`RateLimitingFilter`, REQ-INGEST-005; `app.rate-limit.ip-capacity` / `ip-refill-tokens`, 120 a
minute) covers every `/v1` and `/exchange` request, the anonymous schema reads included. Its
`429 RATE_LIMITED` carries `Retry-After` but no `RateLimit` headers and no `DPoP-Nonce`, and every
member and client behind one address shares it, so the per-client 1200 a minute cannot be reached
from a single address.

**Per instance, not per deployment.** The three in-process buckets — requests per client and member,
per client, and the ten account checks an hour — and Spring's DPoP `jti` replay cache (REQ-XCH-006)
are held in each gateway process's memory. A second gateway instance behind the edge would therefore
multiply every per-minute and per-hour limit by the number of instances and let a proof replayed to
the other instance pass its `jti` check within the 30-second `iat` window; the nonce key is drawn per
process too, so instances would also reject each other's nonces. The daily write quota, the
idempotency keys and the byte budget live in Redis and hold across instances. **Production runs
exactly one gateway**: one `ingest.container` Quadlet unit (`ContainerName=ingest`) and one `ingest`
compose service (`container_name: ingest`) with no replicas, checked 2026-09-27. Scaling it out
needs these moved to Redis first — or accepted as a new risk — and this requirement changed with it.

**The byte budget** (`app.exchange.store.*`): every value the gateway stores for the exchange
registers `<key>|<charge>` in three sorted sets — `ingest:xch:budget:m:<client>:<member>`,
`…:c:<client>` and `…:all` — scored by its expiry, and each set keeps its running total beside it
(`ingest:xch:budget-sum:m:…`, `…:c:…`, `…:all`). An entry's charge is the value's bytes plus a fixed
512 bytes for its three set members and the key's own bookkeeping in Redis. Each step runs as one
optimistic transaction (ADR-0389): it watches the three sets and their totals, prunes up to 1000
expired entries per set (subtracting them from the total), checks all three limits and records the
entry between `MULTI` and `EXEC`, and runs again when another write changed one of those keys in
between — so parallel writes cannot overshoot a budget, and no step reads a whole set. A step that
leaves every scope as it found it writes nothing, so a refused reservation never aborts another
write. A step that meets a changed key on 32 attempts in a row, or for 2 s, fails like an
unreachable Redis and is counted in `basetool_ingest_exchange_store_conflicts_total`. The gateway
runs every Redis command at most once: its connections are never re-established and replayed, an
attempt that fails closes its connection, and every command times out after 2 s. A total that is
missing or garbled is rebuilt from its set once; the sets and totals expire together, never before
their longest entry.

Before a write runs, the gateway reserves the largest cacheable answer (32 KiB) plus its lock against
all three budgets under the lock's key and refuses with `503 EXCHANGE_BUDGET_EXHAUSTED` when one
would overflow, so a full budget stops writes before they reach the backend. A cacheable answer then
takes the reservation's place in one step, or is not cached when it does not fit; otherwise the
reservation is freed. A staged draft or mass change reserves its exact staged size under an
`ingest:xch:pending:<uuid>` name before it is written and is settled on its handoff key afterwards.
For a held change set, both entries use the absolute expiry of the handoff. If the batch expires
before settlement, the gateway releases the pending reservation. A late settlement cannot
charge the member for an additional window. *`ExchangeChangeRouteTest`,
`ExchangeStoreRedisIntegrationTest`.*
A quota counter is recorded on every write, before the counter is touched and without a limit check
— the write still needs its own reservation. Its entry has a fixed name and expiry, so recording it
again counts it once; the counter itself is created with that expiry in one command (`SET NX EX`)
and only then incremented, so no crash between two commands can leave it without an expiry or
outside the budget. `basetool_ingest_exchange_budget_used_ratio` reports the total's use and
`ExchangeBudgetHigh` fires above 80 % of it;
`basetool_ingest_exchange_client_budget_used_ratio{client_id}` reports each registry client's use
of its own budget and `ExchangeClientBudgetHigh` fires above 80 % of that. The second is the one that warns with a single client: its 64 MiB are
half of the total, so the total's gauge reads 50 % at most while that client's writes are all
refused (load test of 2026-09-28, finding 4). Both are the value at the last write.

**Why these sizes.** A client that follows the sync guide's 5-minute cadence writes a stock and a
ships change set per cycle, 24 an hour. Under the 1-hour replay window a member therefore holds
about 24 cached answers, at most 24 × 32.5 KiB ≈ 0.8 MiB even when every answer is the largest
cacheable one, beside one 32.5 KiB reservation — well inside 4 MiB, which leaves room for staged
drafts and mass changes. With the former 24 h window and 1 MiB, 576 answers a day filled the
member's budget once an answer averaged about 1.3 KiB (#3061).

The refinery orders (REQ-XCH-051…056) fit the same sizes (estimate of #3149, owner
decision #3162). With about six ops per order — a create with its goods, three timer updates, a
goods correction and a pickup — each sent as a change set of its own, a typical member (3 to 10
orders a day) writes 18 to 60 change sets a day, 4 to 12 % of the 500, and a heavy one (30 orders)
about 180, 36 %; a set holds 1 to 8 ops, far from the 500-op cap, the 2 MiB body and the 100-op
bulkhead. The busiest hour holds about 25 KiB of the member's 4 MiB in practice and at most about
0.6 MiB when every answer is the largest cacheable one. Reads count against the per-minute buckets
only; the busiest burst, a pickup with its job-order lookups, is about 11 requests of 120 a minute.
Counting every op instead, as the org stock does, would take a heavy member to 78 % of the quota on
refinery alone, which is why the set counts once. The quota is one counter per client and member
over every write route: a heavy member whose client also syncs stock and ships reaches about 420 of
500 in the worst case. The default therefore stays, and a client that syncs all three gets a
registry `writesPerDay` override instead — VerseKit 2000, set in the production registry after the
release under the owner's per-action approval and recorded in
[`approved-clients.md`](../legal/approved-clients.md).

The job orders (REQ-OXCH-001…005) fit the same sizes too ([How much traffic does a job-order sync
put on the exchange budgets?](https://github.com/krt-profit/basetool/issues/3634), research
`research/job-order-sync-traffic.md` on branch `research/job-order-sync-traffic`, commit `bc172e2`).
A sync pass reads the job-order feed once whatever the member writes, about 10 % more requests per
pass than VerseKit sends today, and `create-options` is read when the create form opens, not on every
pass. A typical to heavy member writes 2 to 20 job orders a day, 0.4 % to 4 % of the 500; each write
is one request and one unit, and a write the job-order switches refuse counts none (REQ-OXCH-009).
A cached create answer takes about 1 KiB for the hour; the order keeps the create's key in
PostgreSQL. The buckets, the default quota and the byte budgets therefore stay as they are.
Two caps of their own bound a member's client creates below the quota (REQ-OXCH-009): at most
20 open orders created through clients (`409 JOB_ORDER_OPEN_ORDER_CAP`) and at most 20 client
creates a UTC day, cancelled ones included (`409 JOB_ORDER_DAILY_CREATE_CAP` with `Retry-After`
until the next UTC midnight). A cap refusal counts its unit like every write attempt; the caps
refuse creates only, so they answer `409` and not the quota's `429`.

**When a refused write may retry.** The sets are scored by expiry, so the refusal's
`Retry-After` is read from them: for every scope the write's charge would overflow, the gateway
reads up to 1000 entries in expiry order, without a transaction since the answer is a hint, until
the bytes expiring cover the overflow, and
the longest such wait is the answer, in whole seconds rounded up and at least 1. When the entries
read never free enough, the scope's latest expiry stands in — the moment the scope is empty — so
`Retry-After` is never shorter than the time until the write fits the budget as it stands. It
has no upper cap: a client that honours it is not refused again for the entries held now. It is
60 when Redis cannot be read or an overflowing scope holds no entry.

What the budget counts, and what stays an estimate:

| Counted | How |
| --- | --- |
| a write in flight | its 32 KiB reservation plus its lock, recorded (not only checked) under the lock's key |
| a cached answer | its serialized value and key, replacing the reservation |
| a staged draft or mass change | the staged value with its handoff wrapper, the same size the cap is checked against |
| a quota counter | its key plus 20 bytes for the number |
| the sorted sets and totals themselves | the fixed 512 bytes per entry — an estimate, not measured |

The budget therefore bounds the exchange's data within a known margin of Redis's real memory use;
it is not a byte-exact measurement of it.

The ingest ACL user runs these steps with `WATCH`, `MULTI` and `EXEC` and sends no script; Redis
checks every command, `WATCH` included, against the same user's key patterns and commands
(REQ-SEC-068, ADR-0389).

**Acceptance**

- [x] A load test fills one member's budget, then one client's; sessions and other members keep
  working. *`ExchangeStoreRedisIntegrationTest` fills one member's and then one client's budget in a
  real Redis under the ingest ACL user; other members and clients keep fitting, and expired entries
  free their bytes. Sessions live under keys the ingest user cannot reach at all. End to end through
  the gateway, `scripts/sandbox-load.py budget` fills the member budget at its 4 MiB default and the
  client and total budgets lowered to 2.5 MiB, checking every admission against the live sets
  (REQ-XCH-029).*
- [x] The exchange relay does not share the extractor relay's breaker, and more than four large
  change sets at once are refused before the backend. *`ExchangeRelayTest` (an open `backend`
  breaker leaves the relay working; a busy bulkhead refuses `RELAY_BUSY` without calling the
  backend; a failed set frees its slot), `ExchangeChangeRouteTest` (101 ops take a slot, 100 do
  not; `RELAY_BUSY` carries `Retry-After: 10`, is not cached and gives its quota count back, a
  relayed set keeps it), `RestClientConfigTest` (the
  exchange client waits past 15 s; its timeout ends within the claim),
  `Resilience4jMetricsConfigTest`, `exchange_relay_capacity_alerts_test.yml`.*
- [x] Parallel writes never overshoot a budget. *`ExchangeStoreRedisIntegrationTest`: sixteen
  parallel reservations on one member admit exactly what fits, and across two clients exactly what
  the total holds; a reservation settles on its value or stays when the value does not fit; a missing
  total is rebuilt. `RedisAclIngestIntegrationTest`: a script under the ingest user reaches no key the
  user could not.*
- [x] A budget refusal gives its quota count back and says when enough of the budget expires; each
  client's use is a gauge with its own alert. *`ExchangeStoreRedisIntegrationTest` under the
  ingest ACL user: a refusal restores the counter and answers `Retry-After: 600` when the blocking
  answer expires in ten minutes; the wait is the expiry that frees enough bytes; a refund keeps the
  counter's expiry, stops at zero and creates nothing; each client's gauge reads its scope.
  `ExchangeIdempotencyFilterTest`, `ExchangeChangeRouteTest`, `ExchangeDraftRouteTest`;
  `exchange_client_budget_alert_test.yml`.*

**Status:** built — WP 3.2 (#2082); the production Redis size and ACL follow with the go-live,
WP 2.1 (#2092)

### REQ-XCH-024 — A minimum client version can be enforced

The registry holds a minimum version per client. A request whose `User-Agent`
(`<Product>/<semver> (+url)`) names an older version is refused with
`403 CLIENT_VERSION_UNSUPPORTED`. The gate is cooperative: it stops honest old releases, not a
client that lies.

A missing or unparseable `User-Agent` counts as older, and a pre-release of the minimum itself
(`2.4.0-beta.1` against `2.4.0`) is below it, while build metadata (`2.4.0+7`) is not.

A client that cannot set its `User-Agent` — a Chromium browser extension — sends the same value in
`Exchange-Client-Agent`; when that header holds text the gate reads it instead of `User-Agent`
(ADR-0303).

**Enforced by:** `ClientVersionsTest`, `ExchangeGateTest` · **Status:** built — WP 3.2 (#2082);
`Exchange-Client-Agent` with ADR-0303

### REQ-XCH-025 — Errors are problem+json with a stable code

> [!note] Amended 2026-12-02 (REQ-XCH-007) — the service document answers every refusal it relays
> The service document answers every refusal of its installation lookup that the relay passes on —
> a gate code or a member's code such as `403 TERMS_NOT_ACCEPTED` — instead of a document
> (`ExchangeRelay.passesThrough`); only a failed lookup leaves `installationId` out of a document.
> Before, a member's refusal was answered as a `200` without `installationId`, which told the client
> nothing it could act on.

> [!note] Amended 2026-11-30 (REQ-HANGAR-036) — `HANGAR_LOANERS_BUSY` passes through, never cached
> A ship or loaner change set, or a member's undo, that waits longer than the backend's 1.5 s bound
> for the shared loaner-grants lock and the member's loaner lock, which a catalogue update, a patch
> change or another write holds, is refused with `409 HANGAR_LOANERS_BUSY` and nothing is written,
> as is a home-location choice that waits that long for a ship (REQ-PATCH-052), while one that waits
> that long for a patch change being recorded is refused with `409 PESSIMISTIC_LOCK`;
> the relay passes the code with its fixed detail (`ExchangeRelay.DETAILS`), the idempotency filter
> never caches it, so the same request under the same key runs again
> (`ExchangeIdempotencyFilter.NOT_CACHED_CODES`), and the registry names it.

> [!note] Amended 2026-11-23 (REQ-OXCH-007) — the target that is too low
> A client's target change of a job order to an amount at or below its net handover is refused by
> the backend with `409 JOB_ORDER_TARGET_TOO_LOW` after the shared refusals of REQ-OXCH-005; the
> relay passes it with its fixed detail (`ExchangeRelay.DETAILS`), and the registry names it
> ([REQ-OXCH-007](orders-exchange.md#req-oxch-007--change-an-auec-orders-target)).

> [!note] Amended 2026-11-23 (REQ-OXCH-005, REQ-OXCH-006) — the refusals of a write on an existing job order
> A client write on an existing job order is refused by the backend, in the order of REQ-OXCH-005,
> with `404 NOT_FOUND` (an unknown, hidden or deleted order alike), `403 NOT_PERMITTED` (a reader who
> does not write, a MATERIAL or ITEM order), `409 VERSION_CONFLICT` (a stale section version),
> `409 JOB_ORDER_RESPONSIBILITY_INVALID`, `409 JOB_ORDER_CLOSED` and, for the cancel,
> `409 JOB_ORDER_MONEY_STARTED`; the relay passes the three job-order codes with their fixed detail
> (`ExchangeRelay.DETAILS`), and the registry names them and widens the meaning of the three generic
> codes ([REQ-OXCH-005](orders-exchange.md#req-oxch-005--shared-rules-of-the-job-order-writes)).

> [!note] Amended 2026-11-23 (REQ-OXCH-009) — the job-order caps pass through
> A job-order create at a cap on client creates is refused by the backend with
> `409 JOB_ORDER_OPEN_ORDER_CAP` or `409 JOB_ORDER_DAILY_CREATE_CAP`; the relay passes both with
> their fixed detail (`ExchangeRelay.DETAILS`), and the gateway adds `Retry-After` with the seconds
> until the next UTC midnight to the daily cap's answer (`ExchangeRelay.retryAfterSeconds`), since
> the relay carries no backend header
> ([REQ-OXCH-009](orders-exchange.md#req-oxch-009--the-job-order-switches-and-caps)).

> [!note] Amended 2026-11-23 (REQ-OXCH-004) — `JOB_ORDER_UNITS_NOT_OFFERED` passes through
> A job-order create whose pair the create options do not offer is refused by the backend with
> `400 JOB_ORDER_UNITS_NOT_OFFERED`, one code for every side; the relay passes it with its fixed
> detail (`ExchangeRelay.DETAILS`), and the registry names it
> ([REQ-OXCH-004](orders-exchange.md#req-oxch-004--create-options-and-the-create-of-an-auec-order)).

> [!note] Amended 2026-12-24 (REQ-TXCH-001) — `TRADE_ROUTES_DISABLED` is a gate code
> The route tool's own switch closes the trade-route family: `404 TRADE_ROUTES_DISABLED` joins the
> codes the backend's `@exchangeGate` re-checks with the gateway's own code and status. The gateway
> answers it after the client and its scope are checked, without a `Retry-After`
> ([REQ-TXCH-001](trade-routes-exchange.md#req-txch-001--trade-routes-are-a-route-family-of-their-own-behind-the-exchanges-gates)).

> [!note] Amended 2026-11-23 (REQ-OXCH-009) — the job-order switch codes are gate codes
> `503 JOB_ORDER_EXCHANGE_DISABLED` and `503 JOB_ORDER_WRITES_DISABLED` join the codes the backend's
> `@exchangeGate` re-checks with the gateway's own code and status; the relay passes each only with
> `503` (`ExchangeRelay.GATE_STATUSES`), with the gateway gate's detail and `Retry-After: 300`, as
> it does `BANK_EXCHANGE_DISABLED` ([REQ-OXCH-009](orders-exchange.md#req-oxch-009--the-job-order-switches-and-caps)).

> [!note] Amended 2026-11-14 (REQ-PATCH-023) — `RELOCATION_PENDING` passes through
> A change set that writes a stock lot or ship a pending relocation locks is refused by the backend
> with `409 RELOCATION_PENDING` and nothing is written; the relay passes the code with its fixed
> detail (`ExchangeRelay.DETAILS`), and the registry and the sync guide name it
> ([REQ-PATCH-023](patch-change.md#req-patch-023--the-relocation-lock)).
Every error is RFC 9457 problem+json with a `code` from the registry in `docs/exchange/errors.md`,
each with its HTTP status and the client action it requires. Codes are never reused or repurposed.
The gateway's gates count their refusals on `basetool_ingest_exchange_refused_total` with the code
as the `reason` label (`ExchangeRefusals.CODES`); the routes' own answers (`SCHEMA_INVALID`,
`BATCH_TOO_LARGE`, `PAYLOAD_TOO_LARGE`, `CURSOR_EXPIRED`, `BACKEND_RELAY_FAILED`, a staging store's
`503`) and those written before the token is read are not counted there; `RELAY_BUSY`, the relay's
refusal of a large change set without a free slot (REQ-XCH-023), is, as `relay_busy`.

No answer on an exchange route falls outside the registry. A body that is not a JSON document is
`400 SCHEMA_INVALID` with one error at the pointer `""` (on any other path it stays `BAD_REQUEST`); a body of another media type is `415 UNSUPPORTED_MEDIA_TYPE`; the bot filter
answers an exchange path it blocks with `404 NOT_FOUND`, as the gate answers an unknown route or
method, and a query parameter without a name with `400 SCHEMA_INVALID` at `/`; an unexpected
failure is the generic `500 INTERNAL_ERROR`.

A backend refusal reaches a client with its registry code and a **fixed English detail per code**
(`ExchangeRelay.DETAILS`); the backend's own `detail` is never relayed. The backend's
`@exchangeGate` re-checks what the gateway's registry gate checked and refuses with the
gateway's own codes (`EXCHANGE_DISABLED`, `CLIENT_NOT_ALLOWED`, `CLIENT_SUSPENDED`,
`INSTALLATION_REVOKED`, `CLIENT_REVOKED`, `SCOPE_MISSING`, `REGISTRY_UNAVAILABLE`); the relay
passes each of them only with the status the gateway's gate answers it with
(`ExchangeRelay.GATE_STATUSES`, a `503` included), with the gateway gate's `detail` and, for the
two `503`s, its `Retry-After: 30`. The service document answers every refusal of its installation
lookup that the relay passes on — such a gate code or a member's code like `TERMS_NOT_ACCEPTED` —
instead of a document. Any other status for such a code, and any other `5xx`, stays `502
BACKEND_RELAY_FAILED`. A `401` or `403` without a passed-through code refuses the gateway's own
service-account token (ADR-0129): it is answered `502 BACKEND_RELAY_FAILED` too, and the relay
drops the cached token so the next call mints a fresh one (owner decision 2026-09-28). So a request the gateway admitted from its five-second registry cache and
the backend refused reads exactly as the gateway's own refusal (security of REQ-XCH-003/-008). The security review of
2026-09-27 audited what the backend puts there on the passed-through codes. The gate filters
(`TERMS_NOT_ACCEPTED`, `PENDING_APPROVAL`, `NO_ROLE`, `ACTING_MEMBER_REFUSED`), `ACCESS_DENIED`,
`VALIDATION_FAILED`, `OPTIMISTIC_LOCK` and the exchange layer's own `ExchangeProblemException` codes
write fixed or bundle texts, and every exchange-reachable throw site found wrote a fixed text or a
message key. But nothing makes that hold: `GlobalExceptionHandler` answers an `AppException` of
kind `BAD_REQUEST` — which relays as `SCHEMA_INVALID` — with the exception's message verbatim
whenever it is no bundle key, a `ResponseStatusException` with its reason, and a Spring
`ErrorResponseException` with a body that names request parameters and headers. The exchange writes
run through the Hangar, Lager and Blueprint services, whose messages can grow a name, an id or a
value at any time, so the gateway replaces the detail rather than trusting every present and future
message. `ExchangeRelayTest` feeds each passed-through and translated code a detail with a name,
another member's id, SQL and a class name and checks none of it arrives.

**The fields** (`Problems.of`, `problem.schema.json`, listed in `docs/exchange/errors.md`): `status`,
`code`, `title` and `detail` always; `correlationId` always, equal to the `X-Correlation-Id` response
header, which `CorrelationIdFilter` takes from the request when it is 1–128 characters of
`[A-Za-z0-9._-]` and mints as a UUID otherwise; `instance` (the path, set by
`ProblemInstanceAdvice` where a handler leaves it empty) on the answers the routes build, not on the
filters'; `errors` with the gateway's `SCHEMA_INVALID`; `confirmationUrl` with
`MASS_CHANGE_CONFIRMATION_REQUIRED`. `type` and `retryAfterSeconds` are never sent — the schema
reserves the latter, and `Retry-After` is the header. The schema allowed a `correlationId` of at most
64 characters while the gateway echoes one of up to 128; the schema was widened to 128 on
2026-09-27 (widening is compatible within v1, REQ-XCH-026).

**Enforced by:** `ExchangeContractTest` (the registry's codes are unique and carry error statuses,
and every code the gateway answers on its own is registered), `ExchangeRelayTest` (no backend detail
reaches a client; the gate codes pass with their status only), backend `ExchangeGateTest` and
`ExchangeCatalogControllerTest` (the backend's gate answers the gateway's codes), `ExchangeControllerTest`
(the service document answers a relayed gate or member refusal instead of a document), `ExchangeChangeRouteTest` and `BotProtectionFilterTest` (the unreadable body, the
media type and the bot filter's answers on exchange paths) · **Status:** registry published — WP 0.2
(#2080); the gateway's refusal metrics carry the codes as `reason` labels (`ExchangeRefusals`) — WP
3.2 (#2082)

### REQ-XCH-026 — The contract grows additively under `/exchange/v1`

Within `v1` only additive changes are allowed; a breaking change is `v2`, served in parallel for at
least 12 months with `Deprecation` and `Sunset` headers. Readers are tolerant both ways (unknown
fields ignored and reported as `warnings`, unknown enum values `UNKNOWN`), published schemas stay
open, extensions are namespaced, identifiers and cursors are opaque (ADR-0219).

The gateway finds the fields a request body carries that its schema does not declare — at any
depth, following `$ref`, `allOf`, `anyOf` and `oneOf`, and leaving objects that accept any field
(`extensions`) alone — and reports each as an `UNKNOWN_FIELD` warning with its JSON Pointer in answers
that carry `warnings` (the resolve and change results); elsewhere they are ignored. A warning's
pointer holds at most 200 characters, so a body whose undeclared field's pointer is longer is
refused before the relay with `400 SCHEMA_INVALID`, `errors[]` naming the field's parent — otherwise
a write the backend had committed would have ended in a `502` for an answer breaking its own schema,
and never been cached. Every `errors[]` pointer is likewise shortened to its longest ancestor of at
most 200 characters.

Change-set sanitization removes every undeclared field independently of the fifty-warning
reporting cap. Unknown fields in later operations are removed too. The pointer-length check
examines all undeclared fields before relay, including fields beyond the warning cap.

**No answer carries a string longer than its v1 schema allows.** A schema is never widened to fit
what the database stores; the backend cuts the value instead. Every display name of a place or a
catalogue entry — a location, an item, a material, a ship type, a blueprint product, a refining
method — and of a holder, a mission earmark or a client is cut to the 200 characters `location`,
`item-ref` and the other v1 schemas allow, never inside a surrogate pair (`ExchangeNames.cut`), in
the location list, the resolver, every feed and the patch-change read. The database stores those
names with up to 255 characters, and one longer name would otherwise fail the whole answer at the
gateway with `502 BACKEND_RELAY_FAILED`. Every other bounded string an answer carries is stored with
at most its schema's length.

**A cut name a client sends back finds the entry it was cut from.** Where a read gives a client a
cut name as the only key it can write back — a place without starmap `guid` or `uex` link, a
refining method without `code` — a write tries the exact name first and then, for a name of 200
characters (199 where the cut stopped before a surrogate pair), the one entry whose longer name cuts
to it (`ExchangeNames.cutTo`; `ExchangeLocationResolver`, `ExchangeRefineryOrderReferences`). When
several entries cut to the name, the step finds none: a place answers `LOCATION_UNKNOWN` and a
method `AMBIGUOUS`, their resolvers' answers for an unknown place and for several methods; when no
entry does, `LOCATION_UNKNOWN` and `UNMATCHED` as before. No other write resolves a name the reads
cut: every item, material, ship-type and blueprint reference a read sends carries its `bt` (and a
blueprint its `guid`), which the resolver tries before the name, and missions, holders and org
units are written by id or `ref`.

**Every contract change is dated, and a change a client must act on is told to it first.**
`docs/exchange/changelog.md` lists every contract change under the date it is merged; production
receives it with a later release, and `versioning.md` names the file's Atom feed on GitHub. A change
a client must act on — a new issuer or sign-in endpoint, a minimum-version bump, or an answer that
changes for a request that succeeded before — is also posted on the application issue of every
approved client it concerns and of every client whose application is open, before it reaches
production and naming the release that brings it; in a security emergency the notice comes with
the change. The approval comment names the production issuer the client pins, and the application
template's issuer checkbox carries it.

**One narrowing of a route's scope runs on a configured transition instead of `v2`.**
`catalog/resolve` and `catalog/locations` moved from any exchange scope to the catalogue domains'
read scopes within `v1` (REQ-CATX-028, [ADR-0469](../adr/0469-catalogue-routes-narrow-to-their-domain-scopes-after-a-transition.md)):
the old admission runs until `app.exchange.scope-transition.end` (90 days by default), every use of
it is counted per client, and the service document lists it under `deprecations` with that end as
`sunset`. The 12-month parallel run above stays the rule for every other breaking change.

**The release baseline is mandatory in CI.** The *Fetch the previous release's exchange schemas*
step of `ci.yml` (`.github/scripts/fetch_exchange_baseline.sh`) copies the newest `vX.Y.Z` tag's v1 schemas to `ingest/build/exchange-baseline/`,
which `ingest/build.gradle.kts` passes to the tests as `-Dexchange.baseline`. The step fails the job
when it finds no such tag, cannot fetch it or finds no schema in it, so a green build has compared
the schemas with the last release. The tag is read anonymously from the public repository, which
works for a fork's pull request too, so a failed fetch is a transient error to re-run, never a
reason to skip. A local build fetches no baseline, and the comparison skips.

**Acceptance**

- [x] A contract test fails a change that removes or narrows anything in a v1 schema:
  `ExchangeContractTest.theSchemasOnlyGrewSinceThePreviousRelease` compares the release baseline
  with the current schemas through `SchemaCompatibility`, whose rules `SchemaCompatibilityTest`
  pins.
- [x] CI cannot skip the comparison: the fetch step fails on a missing release tag, a failed fetch
  and a tag without schemas.
- [x] A narrowing the owner accepts as a correction is listed by its exact comparison message, with
  its reason, in `ExchangeContractTest.ACCEPTED_NARROWINGS`; any other narrowing still fails, and the
  entry is proven to match exactly what the comparison reports for it.
- [x] A location, item, material or ship-type name of 255 characters reaches the client cut to 200
  from the location list and from `catalog/resolve`, and the answer matches its published schema;
  the cut never splits a surrogate pair. *`ExchangeCatalogControllerTest`,
  `ExchangeResolveControllerTest`, `ExchangeNamesTest`; `ExchangeControllerTest` relays a location
  list at the bound and refuses one beyond it with `502 BACKEND_RELAY_FAILED`.*
- [x] A write that names a place without `guid` or `uex` link, or a refining method without code,
  by the cut name of its longer name reaches that entry; two entries cutting to one name are
  refused, a place with `LOCATION_UNKNOWN` and a method with `AMBIGUOUS`; an exact name wins.
  *`ExchangeStockWriteControllerTest`, `ExchangeRefineryOrderWriteControllerTest`,
  `ExchangeNamesTest`.*
- [x] `docs/exchange/versioning.md` names the changelog, its Atom feed and the notice on the
  application issue; `docs/exchange/onboarding.md` states that the approval comment names the
  production issuer, and `.github/ISSUE_TEMPLATE/exchange-client-application.yml` carries it.

> [!note] 2026-10-03 — `refinery-draft` requires at least one order
> `refinery-draft.schema.json` gains `"minItems": 1` on `orders`, and the fixture
> `refinery-draft/valid/minimal.json` (`"orders": []`) moves to `invalid/no-orders.json`. This
> narrowing aligns the published schema with behaviour the backend has always had: its extract
> carries `@NotEmpty` on `orders`, so no request with an empty `orders` ever succeeded — it was
> answered `400`, relayed to the client as `SCHEMA_INVALID`. It is therefore not treated as a
> breaking change and does not open `v2`. Decided by the owner on 2026-10-03. The client still gets
> `400 SCHEMA_INVALID`; the refusal now comes from the gateway before the relay, with `errors[]`
> naming `/orders`, instead of the backend's relayed refusal without `errors[]`.
>
> The same decision covers the two lists inside an order: `goods` and `sourceImages` gain
> `"minItems": 1`, because the backend's order carries `@NotEmpty` on both, so an order with either
> list empty never succeeded either. `refinery-draft/invalid/no-goods.json` and
> `invalid/no-source-images.json` pin the refusal; the backend refuses all three invalid fixtures
> with `400 VALIDATION_FAILED` (`ExchangeWireContractTest`), and all three narrowings are listed in
> `ACCEPTED_NARROWINGS`.

**Enforced by:** `ExchangeContractTest`, `SchemaCompatibilityTest`, the
*Fetch the previous release's exchange schemas* step of `ci.yml`, `ExchangeNamesTest` ·
**Status:** implemented — WP 0.2 (#2080)

### REQ-XCH-027 — Approved clients meet the client security requirements

A client stores tokens only in the platform's secret store (Windows Credential Manager / DPAPI;
Linux Secret Service, with a `0600` file fallback in a `0700` directory and a visible hint; for a
browser extension, as below), keeps the DPoP private key
non-exportable where the platform allows, never writes a token into logs, backups, diagnostics or a
problem-report channel, pins the production issuer and allows another only through a developer
environment variable, shows the device login's `user_code` with the bare `verification_uri` and
never opens, shows or sends `verification_uri_complete` (owner decision 2026-09-27, security review
2 of #2092, M1), and sends a descriptive `User-Agent`. It also syncs as the sync guide
requires: each resource an opt-in, pull before push, an add-only first sync, removals only from a
diff, no re-add of what the member removed elsewhere without asking, ships linked before created,
and the account check before a new game account's first sync. Three more are approval criteria
(owner decision 2026-09-27, from the review of the VerseKit requirements, #2089): the baseline, the
ship links and the cursors are kept per installation and idempotency keys are random; the member
is shown `detachedFromMissions`, `offersReduced` and `offersRemoved` when a sync reports them; and
every ship `upsert` sends the ship's current `name` and `location`, since an omitted one is cleared.
Two numbers are binding too (owner decision 2026-09-27): a retry backs off from **5 s**, doubling up
to at most **5 min**, with random jitter, and never waits less than the answer's `Retry-After`; a
client syncs on start and after a local change, and a timed sync runs at most every **5 min**.
A sandbox demonstration is recommended, not a criterion. The checklist is
`docs/exchange/client-security.md`; the application template asks for each point.

**Browser extensions** (Chrome, Edge and Firefox, Manifest V3) are admissible under these
conditions (owner decision 2026-10-20, ADR-0303):

- **Credential storage.** The DPoP key is an ES256 WebCrypto key generated non-extractable and kept
  in the extension's IndexedDB; the refresh token is kept in `storage.local`, never in
  `storage.sync`. For an extension this is the platform secret store. Tokens and the key are used
  only in the service worker or an extension page, never in or passed to a content script.
- **Minimal host permissions.** Host permissions, optional host permissions and content-script
  matches name only the RSI pages the extension reads and `https://ingest.profit-base.online/*`:
  nothing on `profit-base.online` or a wildcard covering it, since the web UI and Keycloak share
  that origin (ADR-0166) and a permission there would let the extension ride the member's web and
  SSO sessions; no `<all_urls>`, no `cookies`, `webRequest` or `debugger`, no Basetool origin in
  `externally_connectable`. The exchange host is a separate origin whose gateway reads no cookie.
  Keycloak is reached through CORS. The manifest is checked at application time and for every
  release that changes its permissions.
- **Loopback for a local companion app.** Host permissions and optional host permissions may also
  name `http://127.0.0.1/*`, `http://localhost/*` and `http://[::1]/*`, for a companion
  application on the member's own computer that the member picks as a target. No token, no DPoP
  key and no data read from the Basetool is sent there, and no content script matches a loopback
  origin (owner decision 2026-11-05, ADR-0334).
- **Disconnect and uninstall.** "Disconnect" revokes the refresh token (RFC 7009) and deletes the
  token and the key. Where a browser API lets the extension act on uninstall, it revokes there too;
  an uninstall URL never carries a token or an id.
- **Shorter idle timeout.** A client with a browser-extension build idles out after 14 days instead
  of 30 (`client.offline.session.idle.timeout` and `client.session.idle.timeout`, set by the
  provisioner from `external-clients.json`); the 90-day maximum stays (ADR-0304).
- **Review on every manifest change.** A release whose `manifest.json` changes the host
  permissions, optional host permissions, content-script matches or `permissions` is
  admission-relevant: it is reviewed again before it ships to members, and the applicant links that
  release's manifest each time (ADR-0304).
- **Version header.** A Chromium extension sends its `<Product>/<semver> (+url)` in
  `Exchange-Client-Agent` (REQ-XCH-024), to the exchange host only.
- **A fixed extension id.** Each Chrome or Edge build is approved by its fixed extension id,
  named in the application with a link to the release's `manifest.json`; the id may come from a
  `key` in the manifest (unpacked or self-distributed) or from a store. A store listing,
  publication and code signing are not criteria; the owner requires only a stable id.
- The 7-day fix rule applies unchanged. Store-account two-factor authentication and reproducible
  builds are not criteria.

The gateway admits extensions cross-origin on `/exchange/**` only: each approved Chromium build's
fixed `chrome-extension://<id>`, bound to its client as `<clientId>=chrome-extension://<id>`
(`app.exchange.cors.extension-origins`, from `BASETOOL_EXCHANGE_CORS_EXTENSION_ORIGINS`), and
`moz-extension://*` while one client has a Firefox build (`app.exchange.cors.firefox-clients`, from
`BASETOOL_EXCHANGE_CORS_FIREFOX_CLIENTS`), for `GET`, `POST` and `OPTIONS`, with `Authorization`, `DPoP`, `Content-Type`,
`Accept`, `Accept-Language`, `Idempotency-Key`, `X-Correlation-Id`, `User-Agent` and
`Exchange-Client-Agent`, never with credentials, and exposes `DPoP-Nonce`, `WWW-Authenticate`,
`RateLimit`, `RateLimit-Policy`, `Retry-After`, `Idempotency-Replayed`, `X-Correlation-Id` and
`Date`, the last for the DPoP clock offset (ADR-0334). Every other path keeps the empty allowlist.
**The origin is bound to the client** (ADR-0304): the
registry gate refuses with `403 ORIGIN_NOT_ALLOWED` a request whose `Origin` is a
`chrome-extension://` origin bound to another client than the token's `azp`, a `moz-extension://`
origin for a client without a Firefox build, or any other browser origin; a request without
`Origin`, as a desktop client sends it, is unchanged. The refusal is counted on
`basetool_ingest_exchange_refused_total` as `origin_not_allowed` under the client's label. An
extension's Keycloak client lists each approved Chromium origin as a Web Origin. A client with a
Firefox build gets `*`, set per client and never realm-wide, because Keycloak matches Web Origins
only exactly or by `*` and refuses an unlisted `Origin` with `403 Invalid origin`, while Firefox
sends a random `moz-extension://<uuid>` per installation. `*` admits every origin, web pages
included: any page can call that client's device authorization, token and revocation endpoints
from a browser. Tokens stay DPoP-bound, no endpoint acts on cookies, and the verification page
keeps its phishing warning; the accepted remaining risk is a phishing page that drives that
client's device flow in the victim's browser (ADR-0303, arc42 §11.7a).

**Enforced by:** `SecurityConfigTest`, `ExchangeCorsTest`, `ExchangeCorsPropertiesTest` (the
gateway CORS), `ExchangeGateTest` (the origin binding); the conditions on the extension itself are checked at application.

**Status:** the checklist `docs/exchange/client-security.md` is written — WP 4.6 (#2090); the
clients' implementations with WP 5.1 (#2088), WP 5.2 (#2089); browser-extension admission and the
gateway CORS built with ADR-0303

### REQ-XCH-028 — The exchange is observable per client

The gateway and the backend export per-client request, error, write and budget metrics under
bounded labels (REQ-OBS-011), alert on a registry change, on 80 % of the Redis budget and on error
spikes per client, and a blackbox probe checks `GET /exchange/v1` for `401`. The nightly purge of
tombstones and journal reports task metrics.

- [x] The gateway's refusal and relay counters carry a `client_id` bounded by the registry, the
  operations dashboard shows them per client, and `ExchangeClientRefusalsSpike` alerts on one client's
  refusals outside its own limits. *`ExchangeRefusalsTest`, `ExchangeGateTest`,
  `exchange_gateway_alerts_test.yml`.* The admin page links there instead of showing an error rate
  itself (owner decision 2026-09-27).
- [x] Registry changes and the Redis budget alert (`ExchangeRegistryChanged`, `ExchangeBudgetHigh`,
  and per client `ExchangeClientBudgetHigh`).
- [x] A blackbox probe checks `GET /exchange/v1` for exactly `401` (`blackbox-http-401`, module
  `http_401`; `BlackboxProbeFailed` covers it).
- [x] The same probe checks the member catalogue route `GET /exchange/v1/catalog/manufacturers` for
  exactly `401`, so a catalogue page never answers without a token.
- [x] The catalogue snapshots alert on a domain whose build fails at least twice in an hour
  (`ExchangeCatalogSnapshotBuildFailing`), on a domain not rebuilt for over an hour after the
  catalogue changed (`ExchangeCatalogSnapshotStale`) and on a page above 75 % of the gateway's
  2 MiB relay cap (`ExchangeCatalogPageNearRelayCap`), and the Exchange dashboard shows them in the
  row „Catalogue" (REQ-CATX-012). *`ExchangeCatalogSnapshotSchedulerTest`,
  `exchange_catalog_snapshot_alerts_test.yml`.*
- [x] Per-client write metrics with the WP 3.3 journal, and the tombstone and journal purge task
  metrics. *The writes, undo, confirmation, removal and installation counters carry `client_id`;
  `ExchangeRemoveSpike`, `ExchangeGuardStorm`, `ExchangeHeldBatchResent`, `ExchangeInstallationSurge`
  and `ExchangeUnknownClient` alert on them (`exchange_write_alerts_test.yml`); `exchange_change_retention` purges feed and
  journal under `ScheduledJobStale`.*
- [x] Every gateway log line of an exchange request carries the registry-bounded client label and
  the route template (`exchangeClientId`, `exchangeRoute`; Loki structured metadata `client_id`,
  `route`). *`ExchangeGateTest`, `CorrelationIdFilterTest`.*
- [x] `basetool_exchange_clients{status}` counts the registry clients per status from the snapshot
  the mirror sync reads, without a query per scrape. *`ExchangeClientGaugesTest`,
  `ExchangeRegistryMirrorIntegrationTest`.*
- [x] `basetool_exchange_registry_mirror_age_seconds` is the time since the gateway's last good read
  of the mirror, which it reads every 30 s; `ExchangeRegistryMirrorStaleAtGateway` alerts above
  5 minutes while the mirror is enabled. The document's `writtenAt` is not used, because the backend
  rewrites the mirror only on a change. *`ExchangeRegistryReaderTest`,
  `exchange_mirror_age_alerts_test.yml`.*
- [x] A dedicated Grafana dashboard „Exchange" (`15-exchange.json`) shows all of the above per
  client, with the gateway's log lines filtered by client.
- [x] Sign-ins per client from Keycloak's own event metrics: `KC_EVENT_METRICS_USER_TAGS` carries
  `clientId` and `KC_EVENT_METRICS_USER_EVENTS` the `oauth2_device_*` events, so
  `keycloak_user_events_total` has a `client_id` label (bounded by the realm's clients, `unknown`
  for any other). `ExchangeClientDeviceLoginSurge` fires when members confirm device codes for one
  client more than three times as often in an hour as in its busiest hour of the seven days before
  the last day (at least 5), so evening peaks and steady growth stay silent while a wave beyond
  anything the client saw that week fires and keeps firing through its first day;
  `ExchangeClientTokenRequestSurge` fires when device-code redemptions and refreshes of an exchange
  client are more than three times its average hour of the past week and at least 30 of them in the hour are more than the
  client's gateway traffic explains at three times its usual token requests per gateway request (so
  a growing audience or an evening peak, which raise both, stays silent), and
  `KeycloakEventMetricsUntagged` when the
  tag goes missing; the „Exchange" dashboard shows the events per client. A device flow that is only
  started or polled emits no Keycloak event (verified against 26.8: `DeviceEndpoint` raises
  `OAUTH2_DEVICE_AUTH` for errors only), so the signal is the confirmed code, not the start
  (ADR-0303). *`exchange_signin_surge_*_test.yml`; the cases of a surge alert share one week-long
  timeline, one client per case.*
- [x] Catalogue reads are counted per client, domain and outcome, with their charged transfers and
  body bytes (`basetool_ingest_exchange_catalog_requests_total`, `…_transfers_total`,
  `…_bytes_total`), and logged in one `catalog read` line under a member pseudonym, never the `sub`;
  `ExchangeCatalogLimitSustained` alerts on a client that keeps hitting the catalogue limits, and the
  „Exchange" dashboard's *Catalogue requests* row shows them (REQ-CATX-014).
  *`ExchangeCatalogAccessFilterTest`, `UserIdMdcFilterTest`, `ExchangeLimitFilterTest`,
  `exchange_catalog_alerts_test.yml`.*
- `basetool_ingest_gate_enforcing` is not extended to the exchange gates, since they cannot be
  switched off (owner decision 2026-09-27).

**Status:** built — WP 3.3 (#2083), #2091 (the monitoring extras of 2026-09-27 included).

### REQ-XCH-029 — Third parties get a local sandbox

Public sandbox images and a `sandbox` compose profile run the ingest gateway, the backend and a
Keycloak realm with a test client and seeded data on a developer's machine. The sandbox issuer is
`http://host.docker.internal:18080/auth/realms/basetool`. No production credential or artefact enters it.

The sandbox is `docker-compose.sandbox.yml` on the test stack, started, reset and stopped by
`scripts/sandbox.sh` / `scripts/sandbox.ps1`, with the committed throwaway values of
`docker/sandbox/sandbox.env` and the committed test TLS. Its realm is generated by
`scripts/build-sandbox-realm.py` from the shared test realm base
(`scripts/keycloak/test-realm-base.json`) and the production provisioner's scopes, realm settings,
ingest gateway client and third-party template (`sandbox-client`, `sandbox-suspended-client`,
synthetic members with fixed ids), and `repo-lint.yml` fails when the committed realm is stale. A
one-shot `sandbox-seed` applies `docker/sandbox/seed.sql` after the backend is healthy,
idempotently. It seeds an active Profit area with Sandbox Squadron as a child and IRIDIUM outside
the hierarchy. The two smoke-test accounts exercise the permitted and withheld org-demand
responses. It publishes loopback ports only ([`docs/exchange/sandbox.md`](../exchange/sandbox.md)).

The seed also carries the job-order family: the account `sandbox-logistician`, a member of IRIDIUM
with the Logistician flag; an in-progress aUEC order of IRIDIUM with a requester handover and an
assignee note of `sandbox-member`; an aUEC order closed relative to the seed time, which every seed
run moves along so it stays inside the 7-day window; and both job-order switches on.

The seed carries a concept ship as well: the ship type Sandbox Concept Cruiser, without a P4K GUID
and marked by the administrator's override „Konzeptschiff", and the ship SBX Concept Cruiser One of
`sandbox-member`, stored `PLEDGE`, so `catalog/resolve` answers `holdable` and `typeStatus` for a
concept type beside a flight-ready one and the ship feed carries `CONCEPT_SHIP` (REQ-XCH-012,
REQ-XCH-017). Its scenario in `sandbox.md` moves the mark on `/ship-data` and reads the
re-announced ship; a second one creates a ship of the concept type, answers `ORIGIN_SET_BY_TYPE`
to `IN_GAME` for SBX Concept Cruiser One and, with the mark lifted, `SHIP_TYPE_NOT_HOLDABLE` to the
create (`SandboxSeedConceptShipTest`).

The seed carries the loaner family too: the flight-ready loaner type Sandbox Loaner Fighter, an
applied loaner matrix revision with one pair of Sandbox Concept Cruiser and one row of the
flight-ready Sandbox Hauler, which grants nothing, and `sandbox-member` holding the concept ship's
loaner as the reconciler keeps it, so the loaner feed answers it with `grantedBy` Sandbox Concept
Cruiser (REQ-XCH-058). Its scenario in `sandbox.md` reads the loaner, hides and shows it, and ends
and regrants it through the concept-ship setting (`SandboxSeedLoanerTest`); a second one changes it
through the loaner change sets, refuses a ship's id as `IS_SHIP` and reads the loaner counters of
a ship change set (REQ-XCH-060, REQ-XCH-017).

The same revision serves the loaner matrix (REQ-XCH-059): `items` holds Sandbox Concept Cruiser
with Sandbox Loaner Fighter, `possibleLoaners` that pair and the Sandbox Hauler row, so the two
lists differ. Its scenario in `sandbox.md` reads both and lifts the concept mark, which empties
`items` and leaves `possibleLoaners` as it is (`SandboxSeedLoanerTest`).

The E2E stack runs the same Keycloak image and the ingest gateway (ADR-0225): the same generator
writes the E2E realm (`frontend/src/e2e/resources/realm-export.e2e.json`) from the same base with the
E2E accounts, production's realm settings and login theme, and the third-party client
`e2e-exchange-client`; `E2eStackExtension` starts `ingest-dev` beside the other six services, and
`ExchangeRoundTripE2eTest` runs the exchange round trip of REQ-XCH-032 on Chromium in every run of
`e2e.yml` and on all three engines every night (ADR-0498). `ExchangeConnectionsE2eTest` (installation revoke, reconnect, account check,
admin suspension), `ExchangeSyncE2eTest` (corpus round trip, confirmed mass change) and
`ExchangeDepartureE2eTest` run the same way, each as its own account (`test-exchange-2`,
`test-exchange-3`, `test-exchange-departed`), with the steps they share in `ExchangeE2eSupport`.

- [x] Profile, provisioned realm, seed, one command and the docs page — WP 2.3 part 1.
- [x] The public sandbox images, their publishing pipeline and secret scan.
      *`.github/workflows/sandbox-images.yml` builds `basetool-sandbox-{backend,frontend,ingest}`
      from the unchanged `docker/app/Dockerfile` plus the marker `docker/sandbox/SANDBOX`
      (`docker/sandbox/app.Dockerfile`) and `basetool-sandbox-keycloak` from the `sandbox` target
      of `docker/keycloak-server/Dockerfile` (REQ-OPS-070), all four through `docker buildx bake` on
      `docker-compose.sandbox-build.yml`, for `linux/amd64` and `linux/arm64`, each natively on
      its own runner. Before publishing it proves, on each platform's image, that an application
      image refuses the `prod` profile (`SandboxProfileGuard`, which fails the start of any image
      carrying the marker under `prod`) and fails on any secret Trivy finds. Every image carries
      `org.opencontainers.image.revision` (the commit) and `org.opencontainers.image.created`; the
      publish step joins both platforms under one tag and fails unless both carry the run's
      commit. It publishes `edge` on every push to `main` that changes what the images contain
      (a newer run cancels an older one), the version and `latest` on a release tag, and by hand
      from either; the production packages stay private and untouched. The packages' public
      visibility is set once by the owner. Both internal and fork pull requests run the same image
      checks with only `contents: read`. Only a protected `main` or release tag can reach a job
      with `packages: write`. Its `ref-guard` job, which every build waits for,
      refuses to publish from a tag that is not `vMAJOR.MINOR.PATCH` or whose commit is not on
      `main`, the same gate as `release-images.yml` (security review G5, L3).*
- [x] An image built from a checkout (`--build`) is built like the published one and refuses
      `prod` too. *`docker-compose.sandbox-build.yml` builds each application image from
      `docker/sandbox/app.Dockerfile` on top of a build-only `<module>-base` service
      (`additional_contexts: service:`), the same file CI builds from.*
- [x] Every refusal a client must handle can be provoked in the sandbox. *The sandbox gateway
      allows 6000 requests a minute per address (`APP_RATE_LIMIT_IP_CAPACITY` /
      `APP_RATE_LIMIT_IP_REFILL_TOKENS` in `docker-compose.sandbox.yml`; production keeps 120),
      so one member's flood reaches `429 DPOP_PROOF_LIMIT`; the seed puts the Basetool's eight
      default blueprints into the catalogue, so removing one by name answers
      `DEFAULT_NOT_REMOVABLE` instead of `UNMATCHED` (by its feed key it already did). The smoke
      test checks both (`--proof-limit` for the flood).*
- [x] The sandbox Keycloak image refuses to run as anything but `start-dev`, since its realm
      carries published throwaway secrets (security review 2, L4). *Its entrypoint
      `docker/sandbox/keycloak/entrypoint.sh` passes only `start-dev …` on to `kc.sh` and ends
      every other command — `start`, `start --optimized`, `build` — with exit code 64 and a message
      naming the reason; the image's default command is `start-dev --import-realm --cache=local`,
      which the sandbox compose passes too. `sandbox-images.yml` proves the refusal before
      publishing. An explicit `--entrypoint` override is outside what an image can prevent.*
- [x] The CI job that pulls them anonymously and runs the conformance fixtures and the
      device-grant + DPoP smoke test.
      *`.github/workflows/sandbox-smoke.yml` runs after every publish (called by
      `sandbox-images.yml`), weekly and by hand, with `contents: read` only, so every image is
      pulled without a registry login. It starts the sandbox with `scripts/sandbox.sh up` and runs
      `scripts/sandbox-smoke.py`: device login with DPoP through the sandbox Keycloak, a token bound
      to the key (`cnf.jkt`) for `basetool-ingest`, the service document, the installation, every
      read resource, a resolve per kind, one blueprint, stock and ship sync, the refused removal of
      a default blueprint, with `--conformance` every change-set fixture of
      `docs/exchange/examples/v1` (valid ones as dry runs accepted, invalid ones refused) and with
      `--proof-limit` a flood until `429 DPOP_PROOF_LIMIT`; then the same without the fixtures and
      the flood as the second member, whose org demand must be withheld (`--demand withheld`);
      then, as `sandbox-logistician` with `--job-orders`, the job-order snapshot and create options
      against the seed. Because that job runs only after a merge, `repo-lint.yml` loads
      `sandbox-smoke.py` and `sandbox-load.py` with `--help` on every pull request, so a script
      that no longer imports fails before the merge, and runs `sandbox-smoke.py --selftest`, which
      checks the job-order seed checks on the conformance examples and that every
      `change-set--<kind>` fixture folder has a concrete route. `--conformance` reads each kind's
      path from the POST of `ingest/…/exchange-v1.openapi.json` whose body is that `$defs` entry
      of the change-set schema. For both valid and invalid loadout-note fixtures it binds `{id}`
      to the seeded Sandbox Escort loadout of `sandbox-member` before signing the request.
      Both checks reject missing routes and unbound path parameters before sending any fixture.
      Both scripts take the DPoP reference's keys from `scripts/sandbox_client.py`,
      the one module that puts the reference on `sys.path`.*
- [x] The E2E stack with the sandbox Keycloak and the ingest gateway, and the exchange round trip on
      it. *`E2eStackExtension`, `docker-compose.e2e.yml`, `ExchangeRoundTripE2eTest`, the
      `build-stack` job of `e2e.yml`; `E2ePrebuiltImageParityTest`, `build-sandbox-realm.py
      --selftest` / `--check` (ADR-0225).*
- [x] A load test of the gateway and its Redis budget runs against the sandbox, never production
      (#2092). *The realm and the seed carry sixteen synthetic members `sandbox-load-01` …
      `sandbox-load-16` without data. `scripts/sandbox-load.py throughput` signs them in and drives
      snapshots in cursor pages, feed pages and change sets up to the 500-op cap and near the 32 KiB
      result cap at a set rate, and reports latency percentiles, status and code counts, the
      exchange metrics, Redis memory and the budget totals; `budget --scope member|client|total`
      fills one budget and checks every admission against the live budget sets. The device login
      and the DPoP-signed call it shares with the smoke test live in `scripts/sandbox_client.py`.
      `docker-compose.sandbox-load.yml` adds the management ports, which the metrics need, and
      makes the budget and the answers' lifetime settable.*
- [x] The seed grants `sandbox-client` every capability the registry knows, the bank scopes
      included, and switches the exchange and the bank route family on (REQ-BXCH-006).
      *`SandboxSeedCapabilitiesTest` compares the seeded capabilities with `ExchangeCapability`.*
- [x] Third parties try the whole job-order family, writes included (REQ-OXCH-001…010). The realm
      and the seed carry `sandbox-logistician` (`5a4d0000-0000-4000-8000-000000000004`), a member
      of IRIDIUM with the Logistician flag, so its create options offer IRIDIUM as requesting and
      the eligible Profit units as responsible; `sandbox-member` and `sandbox-member-2` keep their
      roles and get empty create options. The seed adds two aUEC orders requested by IRIDIUM for
      the Profit area: one in progress with a provision and a handover to the requester, so
      `netHandedOver` and `remaining` are not trivial and a cancel answers
      `JOB_ORDER_MONEY_STARTED`, on which `sandbox-member` is an assignee with a note; and one
      cancelled a day before the seed runs, so it lies inside the 7-day window after every fresh
      seed. It switches the job-order family and its writes on; `sandbox-client` holds both
      job-order scopes since it holds every capability. *`SandboxSeedJobOrdersTest` applies the seed
      to the migrated schema in a rolled-back transaction and checks the create options, the aUEC
      read, the assignee's own note, the window, two refusals and a second run;
      `SandboxSeedCapabilitiesTest` checks both switches; the backend `test` task declares the seed
      as an input, so a change to the seed alone reruns these tests;
      `build-sandbox-realm.py --check` holds the realm to its generator, which lists the account
      among the device-grant accounts.*

**Status:** built — local sandbox, the image pipeline, its smoke job and the E2E stack with the
gateway, WP 2.3 (#2099); the job-order account, seed and switches (#3653)

### REQ-XCH-030 — Exchange writes appear live

> [!note] Amended 2026-10-17 (ADR-0274, #2673) — the publisher moved, the frames did not
> `ExchangeLiveSync` now announces through `livesync.api.LiveSyncPublisher` instead of the removed
> `LiveSyncRelayService`, and the rooms it publishes into are the only ones the backend's
> `LiveSyncTopicClass` still declares. The frames, their topics and their section keys are
> unchanged, and `LiveSyncTopicRegistryParityTest` still holds the backend's registry to a subset of
> the frontend's — which is what keeps an exchange write reaching the member's open pages.

After each committed exchange write the backend publishes live-sync frames on the topics and
sections the web pages and the app listen on (Lager, Blueprints, Hangar, and the Materialbörse when
offers changed) — `ExchangeLiveSync`, see REQ-XCH-013. The member's own Hangar room is built
only by the hangar module: `ExchangeLiveSync` announces it through `hangar.api.HangarLiveSync`, as
every hangar write does (`HangarOwnLiveSyncTest`, `ExchangeLiveSyncTest`).

**Refinery orders** (ADR-0351, epic #3163). A committed refinery-order write — every op
of REQ-XCH-052…055, its confirmation and its undo — publishes, after the commit, into the rooms the
frontend already has: `refinery` with the section `queue` (the list) and `refinery-order/{id}` with
the sections `order` and `store` (the detail page), and `deleted` when a client deletes the order. A pickup with store lines also publishes the
Lager's room, as a stock change set does. `livesync.api.LiveSyncTopicClass` gains both rooms, and
`LiveSyncTopicRegistryParityTest` and `LiveSyncSectionMapParityTest` hold them in step with the
frontend. A page with unsaved input shows the "updates available" notice it shows for any peer's
change and overwrites nothing; a later save is decided by the order's section counters
(REQ-REFINERY-029). When a client deletes an order whose detail page is open, the page stays where
it is, locks its forms and shows a notice that the client deleted the order, with a link to the
list — no redirect and no silent loss of input; the section `deleted` of its room carries that
news (`refinery-orders-details.js`). The page locks only once its presence read (`GET
/refinery-orders/{id}/presence`) answers `404` or `403`; a readable order re-renders its sections
instead. `deleted` is a signal section: a reconnect's resync, a subscribe denial and an open dialog
neither fire nor defer it, and the relay drops it from a browser's `changed` frame
(`LiveSyncTopicClass.serverOnlySections`), so only the server publishes it; browser frames for a
topic the browser did not subscribe to stay allowed, since all that is left of them triggers
re-fetches (ADR-0094). A later frame of the order, after the member's undo, re-renders the order
and the store section together and lifts the lock. A client learns of a web change only from the feed
(REQ-XCH-051); no push channel to clients exists.

The bank family takes part too (REQ-BXCH-004): every applied raise, correction and cancel of a
booking request announces `bank/requestQueue` and `orgunit-bank/orgUnitBank`, exactly what the
web's request forms announce, so the staff queue, „Anträge an unsere Konten" and the request page
(REQ-BANK-068) update in place; a refused write announces nothing.

- [x] An applied bank write announces both rooms, a refused one neither (`ExchangeLiveSyncTest`,
  `ExchangeBankRequestWriteLiveSyncTest`, `LiveSyncTopicRegistryParityTest`).

The job-order family takes part through the web's own commands (REQ-OXCH-004, ADR-0407): a client's
create runs the shared create command, which publishes `orders/queue` from the backend after the
commit for the web and the exchange alike (REQ-ORDERS-056), so an open overview shows the new order
without a reload; the frontend announces no create of its own. A replay under a known key and a
refused create announce nothing. The cancel, target and comment writes follow with their slices.

- [x] A client's create refreshes the order overview after the commit (`ExchangeJobOrderCreateTest`,
  `JobOrderServiceTest`).

**Status:** built for the web pages — `ExchangeLiveSync`, the frames of REQ-XCH-013 — WP 3.3
(#2083), WP 4.1 (#2084), WP 4.2 (#2085), WP 4.4 (#2086); the refinery-order frames built for the
writes, cancels, deletes and pickups without store lines (#3168, #3169, #3170) and the pickups with
store lines (#3171)

### REQ-XCH-031 — The account check answers match, mismatch or unknown — never the handle

`POST /exchange/v1/me/account-check {handle}` compares the handle with the optional RSI handle on
the member's profile (REQ-SEC-072, stored since WP 1.4), case-insensitively, and answers `match`, `mismatch` or `unknown` (no handle
stored). It never returns or logs the stored handle and is rate-limited tightly.

The backend answers the relayed call at `POST /api/v1/exchange/me/account-check` under
`exchange.connect`, validates the handle with the profile's own pattern (`^[A-Za-z0-9_-]{3,60}$`,
`400` otherwise, without echoing it) and counts every answer in
`basetool_exchange_account_checks_total{outcome}`.

The gateway checks the body against `account-check-request.schema.json` — a value that is no RSI
handle is `400 SCHEMA_INVALID` naming only the pointer, never the value — relays it to the backend's
`POST /api/v1/exchange/me/account-check`, and passes on only an answer that matches
`account-check-response.schema.json`. The route is no write: it needs no `Idempotency-Key` and does
not count against the daily quota, but it has its own limit of ten per hour per client and member
(REQ-XCH-023).

- [x] Match, mismatch and unknown, the match case-insensitive; the stored handle is in no answer and
  neither handle in a log line. *`ExchangeAccountCheckControllerTest`.*
- [x] The gateway relays the route inside its own hourly limit; a value that is no handle is neither
  relayed, echoed nor logged. *`ExchangeControllerTest`, `ExchangeLimitFilterTest`.*
- [x] End to end on the E2E stack, which runs the sandbox Keycloak and the gateway (ADR-0225).
  *`ExchangeConnectionsE2eTest.theAccountCheckAnswersUnknownMatchAndMismatchWithoutTheHandle`:
  `unknown` before the member stores a handle on the profile, a case-insensitive `match` and a
  `mismatch` after, each answer carrying `result` only.*

**Status:** backend and gateway relay built — WP 3.4 (#2106); end to end on the E2E stack
(`ExchangeConnectionsE2eTest`)

### REQ-XCH-032 — „Verbundene Anwendungen" shows and controls every connection

The web page „Verbundene Anwendungen" lists the member's connected clients with their capabilities,
installations (label, first and last seen) and recent activity, and lets the member disconnect one
installation or a whole client, undo, and confirm a staged mass change. Every new connection or
installation raises a notification and stays highlighted until seen. The page links the public
list of approved clients (REQ-XCH-002, REQ-SEC-027). `ADMIN` manages the registry on an admin page
with a suspend switch. The page is web-only; the app links to it.

The page is `/connected-apps` (the drawer's personal menu *Persönlich*, REQ-UI-026, every member),
over `/api/v1/connected-apps`.
A line directly under its page head links `docs/legal/approved-clients.md` on GitHub
(`https://github.com/krt-profit/basetool/blob/main/docs/legal/approved-clients.md`) in a new tab,
the address the developer site's onboarding page links as well.
An installation is always named as `‹client name› – „‹label›"`, the client-supplied label escaped
and never first, so a label cannot pose as the Basetool. Both disconnects ask first and re-swap the
`connected-apps :: apps` fragment; the page is the member's own and joins no peer sync.
Both pages wear the page head of REQ-UI-027 — the confirmation page with „Verbundene
Anwendungen" as its back link — and each client is a card with its capabilities as chips; the
installation table shows label, first and last seen (first seen as the row's sub-line).

The notification is the rule-engine event `EXCHANGE_INSTALLATION_CONNECTED` (seed `V251`,
`EVENT_RECIPIENT`), published when the installation upsert reports that it created the row, so two
concurrent first calls announce one installation once. It names the client by its registry display
name only: the client-supplied label arrives with a later call and could pose as the Basetool. An
installation counts as unseen while its notification is unread, and `GET /api/v1/connected-apps`
says so per installation (`unseen`). Opening the page marks nothing: the row stays highlighted, under
a warning to disconnect a connection the member did not start, until the member acknowledges that
row with „Gesehen" (`POST /api/v1/connected-apps/installations/{id}/seen`, which marks only that
installation's notification read) or reads the notification — a notification change only, not
audited.

- [x] List the clients with their capabilities and installations (label, first and last seen), and
  disconnect one installation or a whole client. *`ConnectedAppsPageControllerMvcTest`.*
- [x] The admin registry page. *See REQ-XCH-003.*
- [x] The page links the public list of approved clients, opening in a new tab.
  *`ConnectedAppsPageControllerMvcTest.thePageLinksThePublicListOfApprovedApplicationsInANewTab`.*
- [x] A new installation notifies its member once, by the client's name; the list reports it
  unseen until marked seen. *`ExchangeInstallationServiceTest`, `ExchangeInstallationControllerTest`,
  `ConnectedAppsControllerTest`.*
- [x] The page highlights an unseen installation („Neu") with a warning and reports it seen only
  when the member acknowledges its row („Gesehen"), one installation at a time; loading the page
  marks nothing. *`ConnectedAppsPageControllerMvcTest`, `ConnectedAppsControllerTest`.*
- [x] Undo a client's changes since a chosen span, with the skipped entries listed.
  *`ConnectedAppsPageControllerMvcTest`, `ExchangeUndoControllerTest`.*
- [x] Confirm or discard a staged mass change. *`ExchangeMassChangeControllerTest`,
  `ConnectedAppsConfirmRelayControllerTest`; end to end
  `ExchangeSyncE2eTest.aHeldMassRemovalAppliesOnlyOnceTheMemberConfirmsIt` — a batch emptying five
  lots is answered `409 MASS_CHANGE_CONFIRMATION_REQUIRED` and writes nothing until the member
  confirms it on the page its `confirmationUrl` opens.*
- [x] Recent activity: each client's last ten writes to the member's data, newest first, named by
  blueprint, material or item, or ship type, undone ones marked. *`ConnectedAppsControllerTest`,
  `ConnectedAppsPageControllerMvcTest`.*
- [x] Every action of the change log has a name of its own in both languages, the writes to a unit's
  shared stock included. *`ExchangeActivityActionMessageCoverageTest`.*
- [x] The end-to-end run: a client connects through the device grant, syncs a blueprint and a
  stock lot, and the member sees it with its installation, the „Neu" highlight and its activity,
  undoes both writes and disconnects it in place, after which the gateway answers `401
  CLIENT_REVOKED`. *`ExchangeRoundTripE2eTest` on the E2E stack with the sandbox Keycloak and the
  gateway (ADR-0225).*

Each client in `GET /api/v1/connected-apps` carries `activity`: its last ten journal rows for the
member, newest first, each with the time, resource, action, the entry's name (read in one lookup per
catalogue) and whether it was undone.

**Status:** built — WP 4.5 (#2087); end to end on the E2E stack — WP 2.3 (#2099),
`ExchangeConnectionsE2eTest`, `ExchangeSyncE2eTest`

### REQ-XCH-033 — The legacy extractor endpoints end at the go-live

> **Amended 2026-09-28 — removed (#2092 step 9, owner decision of the same day).** Production ran
> with the switch off from the go-live (S14), and extractor 2.10.0 uses only `/exchange/v1`. The
> routes are now removed entirely, **without** a `410` stub: `LegacyEndpointGoneFilter`, the flag
> `app.ingest.legacy-endpoints.enabled` (`BASETOOL_INGEST_LEGACY_ENDPOINTS_ENABLED`),
> `LegacyClientGateGuard`, the client-identity gate of REQ-INGEST-011 and the two metrics are gone.
> A request under `/v1` gets what any unknown path of the gateway gets — `404` with a token the
> decoder accepts, `401` with one it refuses, `403` from the CSRF filter without a token
> (`RemovedExtractorRoutesTest`) — so a 2.9.1 extractor shows its generic send error, not the German
> update hint. `LEGACY_ENDPOINT_GONE` stays in the error registry as retired, never to be reused. The
> go-live runbook's S14 rollback („Legacy flag back") is impossible from this release on; going
> back to `/v1` means rolling the gateway back to a release before it. The text below is the
> record.

Behind `app.ingest.legacy-endpoints.enabled` (default `true`), `/v1/refinery-extract` and
`/v1/blueprint-preview` answer `410 LEGACY_ENDPOINT_GONE` with a German update hint once the flag is
`false` at the go-live. While it is `true` their behaviour is unchanged, and under `prod` the gateway
refuses to start with an empty or audit-only client-id allowlist, so an exchange client's token can
never reach these relays, which run with the member's stored authorities (REQ-INGEST-011,
`LegacyClientGateGuard`; production sets the allowlist and enforces it, so the next deploy is
unaffected). The routes also refuse every client the exchange registry lists unless the allowlist
names it too (`exchange_client`, review 2 L1); a registry that cannot be read skips that check.

The switch is `BASETOOL_INGEST_LEGACY_ENDPOINTS_ENABLED` on the host. The refusal runs before the security
chain, so an outdated extractor sees the hint (*„Diese Schnittstelle wurde abgeschaltet. Bitte
aktualisiere den SC Extractor auf die neueste Version."*) whether or not its token is still
accepted. `basetool_ingest_legacy_endpoints_enabled` reports the switch and
`basetool_ingest_legacy_gone_total` counts the refusals.

**Acceptance**

- [x] With the flag off both legacy routes answered `410 LEGACY_ENDPOINT_GONE` with the German
  hint, before authentication (`LegacyEndpointGoneFilterTest`, removed with the routes).
- [x] The flag was switched off on production at the go-live (S14, 2026-09-28).
- [x] The routes, the flag and the stub are removed; nothing under `/v1` is routed
  (`IngestEndpointSurfaceTest`, `RemovedExtractorRoutesTest`).

**Status:** switch built — WP 3.2 (#2082); switched off with WP 6 (#2092, S14); removed with #2092
step 9 (2026-09-28)

### REQ-XCH-034 — An admin can undo one client's writes for every member

An `ADMIN` undoes one client's writes since a chosen time for **all** members at once — after a
malicious or faulty release — from *Administration → Verbundene Anwendungen*. The run first
suspends the client through the registry's own path, then undoes member by member with the
member's undo semantics (REQ-XCH-022), lists what it left alone, notifies every member whose data
it changed, and is audited and instrumented. Re-activating the client stays a separate admin action
(owner decisions 2026-09-27; ADR-0227). The scope preview takes focus after the check.
The times in the preview and installation selector follow the page language. Editing the
scope or reopening the dialog invalidates the previous check, including a pending preview
or confirmation. A late reply cannot replace the current installations or enable a different
scope. Start sends only the checked client and scope. No second confirmation can open while
a start is awaiting an answer. *`AdminExchangeClientsE2eTest`,
`connected-apps-undo-outcome.test.mjs`.*

**Acceptance**

- [x] Starting suspends an active client through `ExchangeRegistryService.suspendClient` (mirror
  first, audited as `EXCHANGE_CLIENT_SUSPENDED`), then undoes every member's writes in scope with the
  member's undo semantics: an entry changed afterwards is skipped as `CHANGED_AFTERWARDS` and listed.
  *`ExchangeBulkUndoControllerTest`.*
- [x] A run can be limited to one installation and/or one resource, the loaners included; the rest
  stays untouched. *`ExchangeBulkUndoControllerTest`.*
- [x] A member that cannot be undone rolls back only its own transaction; the run ends `FAILED`, the
  other members stay undone, and `ExchangeBulkUndoFailed` alerts. *`ExchangeBulkUndoControllerTest`,
  `exchange_write_alerts_test.yml`.*
- [x] A member something of whom stays locked is tried again in a new transaction and undone once, with one
  audit row and one count; the Profit hierarchy is free between the attempts. Still locked at the last one,
  the member is listed as `BUSY`, and a later run undoes it. *`ExchangeBulkUndoBusyTest`, `BusyRetryTest`.*
- [x] One run per client at a time (`409`); a run a restart cut short is marked `FAILED` at the next
  start. *`ExchangeBulkUndoControllerTest`.*
- [x] A run the executor refuses is ended `FAILED` at once and counted as a failed run, the start
  answers `409`, and the client stays suspended. *`ExchangeBulkUndoRejectionTest`.*
- [x] Each member whose data the run changed gets one notification per run; the admin page lists the
  runs, refreshes while one runs and shows a run's skipped entries.
  *`ExchangeBulkUndoControllerTest`, `AdminExchangeClientsPageControllerMvcTest`.*
- [x] A loadout that came back inactive counts as restored only, and the run lists it apart from the skipped
  entries. *`ExchangeLoadoutUndoMarkTest`, `AdminExchangeClientsPageControllerMvcTest`.*
- [x] Another admin's open page follows a start and every registry write through the page's
  `exchange-clients` live-sync room, and then the run's progress and end (REQ-FE-015).
  *`LiveSyncSectionMapParityTest`, `LiveSyncTopicTest`, `LiveSyncTopicRegistryParityTest`.*

**The scope.** `POST /api/v1/connected-apps/admin/clients/{id}/undo {since, installationId?, resource?}`
(`ADMIN`, answers `202` with the run) undoes the client's journal entries recorded at or after
`since`, clamped to the configured retention (`app.exchange.change-retention.max-age`), that are not
undone yet, the org-stock writes of every writer included (REQ-XCH-046); `resource` is `BLUEPRINT`,
`STOCK`, `SHIP`, `ORG_STOCK`, `REFINERY_ORDER`, `LOANER` (REQ-XCH-060) or `LOADOUT`,
`installationId` one installation of that client. Entries of loadout notes stay out of the preview's counts, the installations and the skipped entries, so that an
admin does not learn of them (REQ-LXCH-008). A `since` in the future is `400`. `…/undo/preview` answers the members and entries in scope
and whether the client is still active, writing nothing; `…/undo/installations?since=` lists the
client's installations with writes in the span (member name, last seen, disconnected, count — never
the member-given label), at most 500, for choosing one. `GET /api/v1/connected-apps/admin/undo-runs` lists
the last twenty runs, `…/{runId}` one run with its first 200 skipped entries, failed members first, and its
first 200 loadouts that came back inactive (REQ-LXCH-008).

**The run.** Starting checks that no run of the client is `RUNNING` (also a partial unique index),
suspends the client unless it is suspended already, records the run with the members in scope and
audits `EXCHANGE_BULK_UNDO_STARTED` (run, since, resource, installation, members). The run then works
on a single-thread executor (`exchangeBulkUndoExecutor`) under the starting admin's authentication,
so every write, the change log (`web`) and the audit name that admin. Each member is one
transaction: `ExchangeUndoService.undoWithinRun` restores the member's entries in scope exactly as
the member's own undo would, audits `EXCHANGE_CHANGES_UNDONE` for that member with the run id, keeps
the skipped entries by journal id and reason (no entry name is copied) and, beside them, the loadouts that
came back inactive as `ACTIVE_LOADOUT_CHANGED`, which count as restored only, adds the member's counts to
the run with one atomic update, and publishes `EXCHANGE_BULK_UNDO_APPLIED` when it changed anything.
A member whose undo throws is rolled back alone and recorded as `FAILED`. **A member something of whom stays
locked** past the bounds of REQ-XCH-022 is rolled back as well and tried again in a new transaction, five times
in all, with pauses of 50 to 400 ms in which the run holds no lock (`BusyRetry`). Only then is the member
recorded, as `BUSY`: the run's details say that a later run can undo it. Both count as failed members. An
attempt that was rolled back leaves no audit row, notice or skipped entry and does not count in
`basetool_exchange_undo_total`. At the end the run is
`COMPLETED`, or `FAILED` when a member failed, and `EXCHANGE_BULK_UNDO_FINISHED` records the status
and the totals. A run left `RUNNING` by a restart is marked `FAILED` (`interrupted=true`) at the next
start; the admin starts it again, which touches only what is not undone yet. A run the executor
refuses because its queue of ten is full is ended `FAILED` at once (`EXCHANGE_BULK_UNDO_FINISHED`,
`interrupted=false`), counted as a failed `exchange_bulk_undo` run (`ExchangeBulkUndoFailed`) and
answered `409` with a localized detail; the client stays suspended until an admin activates it, and
the page reloads the registry and the run list in place. There is no admin notification for bulk
undo runs, so the answer and the alert are the signal (owner decision 2026-09-28; security review
G5, I2 — until then such a run stayed `RUNNING` and blocked every new run of the client until a
restart).

**Notification.** The rule-engine event `EXCHANGE_BULK_UNDO_APPLIED` (seed `V257`, selector
`EVENT_RECIPIENT`) tells each member once per run how many entries the administration took back and
names the client by its registry display name only. For org-stock writes the member told is the
writer under whom they are journaled; the holders of the entries are not notified (REQ-XCH-046).

**Retention.** Runs and their skipped entries are purged with the exchange change feed and journal,
90 days after they ended; the skipped entries are part of the member's Art. 15 export
(`exchangeBulkUndoSkips`).

**Observability.** The run is the on-demand job `exchange_bulk_undo` of `TaskMetrics`
(`basetool_scheduled_job_executions_total{task,outcome}`, duration, items = members processed); its
outcome counters are registered at zero so the first failure is an increase, and
`ExchangeBulkUndoFailed` alerts on any failed run within the hour. The restored and skipped entries
count in `basetool_exchange_undo_total{client_id,resource,outcome}` like a member's undo. The
„Exchange" dashboard shows the runs per day by outcome.

**Status:** built (#2092 follow-up)

### REQ-XCH-035 — Disconnected installations and client revocations are deleted after 90 days

A disconnected installation — with the label the member gave it — and a member's whole-client
revocation are kept **90 days** after the disconnect and then deleted, not for the life of the
account (owner decision 2026-09-28, storage limitation, Art. 5(1)(e) GDPR). 90 days is as long as
any session of an exchange client can live, online or offline (REQ-XCH-005, ADR-0217), and as long as
the Redis deny and revocation entries already live (REQ-XCH-008), so no token issued before a
disconnect outlives the entry that refuses it. A live installation is never touched.

**How it is built.** The nightly job `exchange_connection_retention` (`ExchangeConnectionRetentionTask`,
03:45 UTC) calls `ExchangeConnectionRetentionService.purgeBefore(now − max-age)`, which deletes in one
transaction and in this order:

1. every installation revoked on its own before the cutoff (`revoked_at < cutoff`);
2. every installation not revoked on its own that a whole-client disconnect before the cutoff ended —
   one last seen at or before that revocation. A whole-client disconnect marks no installation; the
   member's page and the client gauges hide such an installation only through the revocation row,
   so deleting the revocation alone would show it as connected again;
3. then every client revocation older than the cutoff.

The retention is `app.exchange.connection-retention.max-age` (`ExchangeConnectionRetentionProperties`,
default `P90D`, a floor of 90 days — the session cap — below which the backend does not start;
`…enabled` turns the job off). The job also refuses to start when it is shorter than
`app.exchange.change-retention.max-age`, so an installation outlives the journal and change-feed
entries that name it: the admin bulk undo's per-installation filter (REQ-XCH-034) and a tombstone's
`removedBy.installationId` (REQ-XCH-007) still resolve. Nothing references a deleted row by key:
`exchange_bulk_undo_run.installation_id` is `ON DELETE SET NULL`, and the journal, the change feed and
the ship links hold the installation's key as a string; a staged mass change of a deleted installation
is refused like a revoked one (REQ-XCH-021).

**Audit.** A run that deleted at least one row records one `EXCHANGE_CONNECTIONS_PURGED` in
„Verbundene Anwendungen" with the installation and revocation counts and the cutoff — no subject, no
target, no label, no user id; a run that deletes nothing records nothing.

**Observability.** The job's `TaskMetrics` series carry `task="exchange_connection_retention"` (items =
installations plus revocations deleted), and `ScheduledJobStale` watches it in both halves (stopped
succeeding, never succeeded).

**Acceptance**

- [x] An installation disconnected 91 days ago is deleted, one disconnected 89 days ago kept; a client
  revocation made 91 days ago is deleted with the installations it ended, one made 89 days ago kept
  with them; a live installation, an installation reconnected after an old revocation and another
  member's installation of the same client stay; the member's page shows no ended installation again;
  a second run deletes and records nothing. *`ExchangeConnectionRetentionServiceTest`.*
- [x] A run that deleted rows records one audit event with the counts only.
  *`ExchangeConnectionRetentionServiceTest`.*
- [x] The cutoff is the configured retention before now; a failure is counted and swallowed; a
  retention shorter than the change retention, or than 90 days, refuses to start.
  *`ExchangeConnectionRetentionTaskTest`, `BackendPropertiesValidationTest`.*
- [x] `ScheduledJobStale` fires for the job when it stopped or never succeeded.
  *`scheduled_job_never_succeeded_*_test.yml`.*

**Status:** built (#2092)

### REQ-XCH-036 — The frozen exchange is pinned at build time

The exchange contract and the backend surface the gateway relays to keep their behaviour
byte-identical (D-05 of the domain modularisation plan): the 107 relay operations on 102 backend
paths (with the refinery-order feed, change set and store choices of REQ-XCH-051…056, the three
bank reads of REQ-BXCH-002, the own requests of REQ-BXCH-003, their writes of REQ-BXCH-004,
the staff queue of REQ-BXCH-005, the job-order snapshot of REQ-OXCH-003, the job-order create
options and create of REQ-OXCH-004, the job-order cancel of REQ-OXCH-006, the job-order target
change of REQ-OXCH-007 and the job-order comment change of REQ-OXCH-008), their parameters,
request and answer shapes, the relayed codes
and statuses, and the
gateway's security filters. Four build-time guards hold it, so a drift fails a build instead of
surfacing in production as a `502 BACKEND_RELAY_FAILED` or a `400 SCHEMA_INVALID` for a body the
contract allows.

- **Backend wire contract.** `ExchangeWireContractTest` sends every published `valid/` request
  fixture of a relayed route to the backend as the gateway relays it and expects `200`; every
  answer, and the answers of every read on seeded data (one blueprint, one stock lot at a UEX city,
  one ship, and the tombstones after their removal), must validate against the published schema
  the gateway checks it with. Every published answer fixture survives a round trip through the
  backend's answer type. One named exception is pinned, not hidden: the gateway's own `warnings`
  and the reserved `cursor` of a change result are members the backend never writes. The published
  `refinery-draft/invalid/no-orders.json` (`"orders": []`), which the schema refuses, is refused
  by the backend too, with `400 VALIDATION_FAILED`. Of `GET /api/v1/exchange/me/installation` the gateway takes only
  `installationId` into the service document, so only that member is checked. The bank
  reads answer only with the bank switched on and a seeded bank world; `ExchangeBankReadsTest`,
  `ExchangeBankRequestsTest` and `ExchangeBankQueueTest` check their answers against the published
  schemas on one. The job-order read answers only with the job-order switch on;
  `ExchangeJobOrderSnapshotTest` checks its answers against the published schema on a seeded world.
  The job-order create options and create answer only with both job-order switches on and a member
  who writes for a unit; `ExchangeJobOrderCreateTest` sends them on a seeded world.
- **Golden answers.** `ExchangeGoldenAnswerTest` records, for every `/exchange/v1` route and for a
  relayed refusal, a translated code, a relay failure, an answer that breaks its schema, a draft
  its schema refuses before the relay and a staged mass change, the client's request, the backend request the relay sent with every header,
  and the status, every header and the body the client got — under a fixed backend stub answering
  with the published fixtures — and compares it byte for byte with the committed goldens under
  `ingest/src/test/resources/exchange/golden/`. Only named volatile values are normalised (DPoP
  key thumbprint, connection time, correlation id, DPoP nonce, idempotency key, trace context,
  the rate-limit counters). A difference writes the observed answer under
  `ingest/build/exchange-golden/` for review; a deliberate change replaces the golden in the same
  pull request. The test also asserts that the backend stub received exactly the 34 relay
  operations.
- **Security filter order.** `SecurityFilterChainOrderTest` and
  `SecurityFilterChainProductionShapeTest` pin, through `FilterChainProxy`, the gateway's chains in
  their order, each chain's matcher and the exact ordered list of its filters — the exchange gates
  `ExchangeTokenGateFilter`, `ExchangeGateFilter`, `ExchangeLimitFilter` and
  `ExchangeIdempotencyFilter` after authentication — in the test profile and with the management
  port and the scrape credentials set.
- **The `e2e` label.** A pull request that changes the exchange path — anything in the backend's
  `exchange` module package (its controllers, services, DTOs, `ActingMemberFilter`,
  `ExchangeProblemException`, `ExchangeCapability`), the relay header vocabulary
  `platform.api.ActingMemberHeader` and `platform.api.ActingMemberFilterProvider`, the ingest's
  `src/main`, the published
  fixtures or the shared seam definition — fails the `Exchange changes carry the e2e label` job of
  `e2e.yml` until it carries the `e2e` label, so the full E2E suite runs on it
  (`.github/scripts/check_exchange_e2e_label.py`, self-tested in `repo-lint.yml`). The job runs on
  `opened`, `synchronize`, `reopened` and when `e2e` is added; adding any other label afterwards
  reports it as `skipped`, which can hide an earlier failure until `e2e` is added or the next push
  (ADR-0311).

Every guard is proven able to fail by a planted violation in its own test.

**Acceptance**

- [x] Every published request fixture of a relayed route is accepted by the backend; every backend
  answer validates against its published schema.
  *`ExchangeWireContractTest`.*
- [x] Every `/exchange/v1` route answers byte for byte as recorded, and the relay sends exactly the
  seam's 36 operations. *`ExchangeGoldenAnswerTest`.*
- [x] The gateway's security filter chains hold exactly the pinned filters in order.
  *`SecurityFilterChainOrderTest`, `SecurityFilterChainProductionShapeTest`.*
- [x] A pull request touching the exchange path without the `e2e` label fails.
  *`check_exchange_e2e_label.py --selftest`.*

**Enforced by:** the tests above · **Status:** implemented (plan guard G-18)

### REQ-XCH-037 — Backend, gateway and frontend share one seam definition

Every identifier the modules exchange on the relay seam is declared once, in
`test-support`'s `ExchangeSeam`, and each module's parity test asserts its own declarations against
it, so a rename on one side alone fails that side's build:

- the 107 relay operations with their gateway route, backend path, capability, paging and published
  schemas — against the backend's twenty-three exchange controllers and their `@exchangeGate`
  expressions, `ActingMemberFilter`'s 102 paths (each exact but for a whole `{id}` segment, as in
  the bank reads), the gateway's `ExchangeRoutes` and its relay
  prefix (`ExchangeRelaySeamParityTest` in both modules), and the paths the relay actually calls
  (`ExchangeGoldenAnswerTest`);
- the five relay headers, the forty-five capability scopes (`exchange.orgstock.details` and
  `exchange.demand.details` the two that gate no route of their own), the gate codes with their statuses, the
  codes the gateway passes through (the shared `NOT_FOUND` of REQ-BXCH-002 and `NOT_BANK_STAFF` of REQ-BXCH-005 among them) and the
  four backend codes it translates;
- the registry mirror document: the backend's writer must produce the seam's sample document, and
  the gateway's reader must read every member of it — renaming any member it reads changes what it
  returns, so a rename can no longer fall back silently (`writtenAt` is the one member the gateway
  does not read) (`ExchangeMirrorSeamParityTest`, `ExchangeRelaySeamParityTest`);
- the revocation keys `exchange:deny:<thumbprint>` and `exchange:revoked:<client>:<member>` with the
  epoch second as value, the handoff key `ingest:handoff:<member>:<id>`, the staged handoff's
  members and kinds and the members of a staged mass change (`IngestHandoffSeamParityTest` in the
  frontend).

**Acceptance**

- [x] Each module's parity test passes on today's code and fails on a planted rename.
  *`ExchangeRelaySeamParityTest` (backend and ingest), `ExchangeMirrorSeamParityTest`,
  `IngestHandoffSeamParityTest`.*

**Enforced by:** the tests above · **Status:** implemented (plan guard G-18)

### REQ-XCH-038 — The refinery draft route has its own request type

`POST /api/v1/exchange/me/drafts/refinery-orders` binds `ExchangeRefineryDraftRequest`, not the web
import's `RefineryExtractDto`, so a change to the web import cannot change the frozen exchange
route. Its JSON shape, types, nullability and constraints are those of the web import's extract
today; `ExchangeDraftService` copies it field by field into the extract the import builds the
draft from. A later change of the web import's extract adapts that copy and leaves the exchange
request as it is.

**Acceptance**

- [x] Both records declare the same components, types and constraints; every published refinery
  draft fixture and every one-field mutation of it reads to the same JSON, the same validation
  outcome and the same extract through both types; the committed `openapi.json` describes both
  request bodies alike. *`ExchangeRefineryDraftRequestIdentityTest`.*

**Enforced by:** `ExchangeRefineryDraftRequestIdentityTest` · **Status:** implemented (plan guard
G-18)

### REQ-XCH-039 — The relay surface has its own internal OpenAPI document

> [!note] Amended 2026-11-12 (ADR-0268, ADR-0269) — no release comparison reads the relay document
> The contract tiers and the previous-release comparison of the backend documents (REQ-API-017)
> ended with the Android app (ADR-0269), the API vhost with ADR-0268. Nothing compares the relay
> document with a release any more, and CI no longer fetches one. What holds the relay operations
> to their clients is the exchange contract on the gateway: every backend answer validates against
> the published v1 schemas (`ExchangeWireContractTest`, REQ-XCH-036), and those schemas only grow
> from one release to the next (REQ-XCH-026). The tier, release-comparison and vhost lines leave
> this requirement, the app leaves the readers of `openapi.json`, and the opening paragraph counts
> the 31 relay operations `ExchangeFence.RELAY_OPERATIONS` holds, not 20; git keeps the text.

The backend operations the gateway relays to — the 36 operations under `/api/v1/exchange/**` —
are described in their own committed document,
`backend/src/main/resources/api/exchange-relay.openapi.json`, and in no other (ADR-0216, amendment
of 2026-10-02). The published `openapi.json`, which the frontend generates its test types from,
holds every other operation, so a per-domain diff, the frontend's generated types
and `DtoOpenApiContractTest` never see the relay surface. The relay document is internal: it is
never served to a client. The external contract stays the gateway's `exchange-v1.openapi.json`
(REQ-XCH-011).

- **One model, split.** `OpenApiGeneratorTest` fetches the one document springdoc generates and
  splits it (`ExchangeFence`): the relay document takes the relay paths, every component they reach
  and the security scheme; `openapi.json` keeps every other path and every component those still
  reach. A component both reach is in both, identical. The runtime `/v3/api-docs` is unchanged: it
  still describes the full model, ADMIN-only, and is switched off in production.
- **Its own assertions.** Before writing, the generator requires of the relay document exactly the
  97 relay operations, all of the `exchange` domain, none anonymous, the `bearer-jwt` scheme and
  requirement, and no dangling reference; of `openapi.json` no relay path and no dangling reference
  (REQ-API-018).
- **Its own staleness check.** Each document is compared with its committed file, line ends
  ignored. Outside CI a stale file is rewritten; in CI (`CI=true`) the generator fails, naming the
  file. CI's `git diff` step covers both files as well.
- **The whole-surface checks read both.** The anonymous-operation check
  (`OpenApiAnonymousOperationsTest`), the 429 header check (`ProblemCodeRegistryTest`) and the
  schema-name check (`OpenApiSchemaNamesTest`) read the two documents joined
  (`CommittedOpenApi.merged()`).

**Acceptance**

- [x] The relay document holds exactly the 41 relay operations and 168 schemas; `openapi.json` holds
  none of them and the 129 schemas only they reach left it; the union of both is the generated
  model. *`ExchangeFenceTest`, `OpenApiDocumentAssertionsTest`.*
- [x] A stale relay document fails the generator in CI and is rewritten outside it — proven by
  editing the committed file and running the generator with `CI=true`.
  *`OpenApiGeneratorTest`, `ExchangeFenceTest.aStaleDocumentFailsOrIsRewritten`.*
- [x] Each guard proven able to fail: planted documents with a relay path in `openapi.json`, a
  foreign path, a foreign domain, an anonymous operation, a missing operation and a dangling
  reference in the relay document, and two documents that disagree on a schema.

**Enforced by:** `OpenApiGeneratorTest`, `ExchangeFenceTest`, `OpenApiDocumentAssertionsTest` ·
**Status:** implemented (plan step 0.7, the exchange fence)

### REQ-XCH-042 — Org stock is the shared stock of the member's own units, as lots per pool

`GET /exchange/v1/org-stock` (`exchange.orgstock.read`; backend `GET /api/v1/exchange/org-stock`)
serves the **org stock**: the shared (`personal = false`) Lager rows whose owning org unit is a unit
the member is a **direct** member of, of any of the four kinds. A unit the member only oversees —
a Bereich rank's child units, the Organisationsleitung's reach — is not served, although the web's
Einheitslager shows it (ADR-0257). Personal rows of any member, ownerless shared rows and rows of
other units never appear; the admin all-scope and pin never apply.

- **Pool and lot.** Each unit is a **pool**. A lot is unit + material or game item + location +
  quality + „gestohlen", summed over every holder's shared rows in that pool; its key is
  `u:<unit>|` followed by the stock lot key of REQ-XCH-016. A lot carries the unit (id and name),
  the material or item reference with `materialKind` as in REQ-XCH-016, location, quality,
  „gestohlen", the amount and, per dimension, the amount earmarked to job orders and to missions.
- **Units.** Every snapshot page and feed page lists the units the member currently reads. A unit
  that is no longer listed — the member left it — is gone for the client with all its lots; a
  departure takes effect on the next request. Each listed unit carries `logistician`, whether the
  member is a Logistician of exactly that unit by the rule of REQ-XCH-043, read at that request
  and independent of the client's scopes, so a client learns where the writes, the roster and the
  targets of REQ-XCH-045 are open without probing them.
- **Feed.** Org stock is its own feed resource, keyed by unit instead of by member, with the
  cursor, tombstone, 90-day retention and `410 CURSOR_EXPIRED` rules of REQ-XCH-013. Its entries are
  `ORG_STOCK` rows of `exchange_change` that carry the unit (`org_unit_id`) and no member, and a feed
  page reads only the units the member belongs to at that request, so changes of other units' rows
  never reach it. The entries are written by triggers on every change that alters a lot or the
  details of REQ-XCH-043: an `inventory_item` insert or delete, a change of its amount, holder,
  material, item, location, quality, „gestohlen", personal flag, owning org unit or note, an insert,
  update or delete on either allocation table, a holder's name change or name withholding
  (REQ-XCH-044), which announces every lot the holder has an entry in, and the rename of a mission
  an entry is earmarked to, which announces those entries' lots (`V297`). A rebooking between personal
  and shared therefore shows up here although it changes no `/me/stock` lot. Joining a unit
  announces every lot of its pool, so a member whose cursor predates the join receives the pool
  through the feed, and a rename of the unit announces them for the lots' `unit.name`. `V296`
  announced every shared lot once, as a `system` change, so a cursor taken before it resumes
  without a gap.
- **Gates.** The pending-approval, role and terms gates of REQ-XCH-009 apply. A client may cache
  org stock for up to 7 days.
- **Wire shape.** The answer is `page.schema.json#/$defs/orgStockPage`: the page members of
  REQ-XCH-013 plus `units[]` of `org-unit.schema.json` with its optional `logistician` always
  set, its lots `org-stock-lot.schema.json` with
  `unit` `{id, name}` and `earmarked` `{jobOrders, missions}` as quantities in the lot's unit. A
  snapshot pages by each lot's lowest row id, as `/me/stock` does, and its last page carries the
  feed cursor it was taken at (REQ-XCH-013); a feed page answers each changed lot once, with its
  current state or a tombstone keyed like the lot. A tombstone's `installationId` names only an
  installation of the reading member; another member's removal carries the channel and client
  alone. The backend counts each page served, snapshot or feed, as
  `basetool_exchange_org_stock_pages_total{client_id}`.

**Acceptance**

- [x] A member reads the shared lots of each unit they are a direct member of, one pool per unit,
  and nothing of a unit they only oversee, of another member's personal rows or of ownerless rows.
  *`ExchangeOrgStockControllerTest`.*
- [x] An `ADMIN` member, with or without a pin, reads only the pools of their own memberships.
  *`ExchangeOrgStockControllerTest`.*
- [x] The same material at the same place in two of the member's units is two lots.
  *`ExchangeOrgStockControllerTest`.*
- [x] A client without `exchange.orgstock.read` granted and consented gets `403 SCOPE_MISSING`
  from the gateway before the relay, and the backend refuses a relayed request the same way.
  *`ExchangeOrgStockRouteTest`, `ExchangeOrgStockControllerTest`.*
- [x] Rebooking an entry from personal to shared, changing its unit, editing its note and adding an
  earmark each produce an org-stock feed entry for the lot concerned, attributed to the writing
  channel; changes of other units' rows do not reach the member's feed.
  *`ExchangeChangeFeedTriggerIntegrationTest`, `ExchangeOrgStockControllerTest`.*
- [x] After the member leaves a unit, the next page no longer lists the unit or its lots; after
  joining one, the feed delivers its pool. *`ExchangeOrgStockControllerTest`.*
- [x] Every listed unit carries `logistician`, `true` exactly for the units the member is a
  Logistician of, with or without `exchange.orgstock.details` and also for an empty pool.
  *`ExchangeOrgStockControllerTest`.*
- [x] A holder's name change or name withholding announces their lots (with REQ-XCH-043/-044).
  *`ExchangeOrgStockDetailsControllerTest`.*

**Code:** `ExchangeOrgStockController`, `ExchangeOrgStockService`, `StockReads#exchangeOrgLots` /
`#exchangeOrgLotsByKeys`, `ExchangeFeedReader#orgChanges`, the `V296` and `V297` triggers,
`ExchangeController#orgStock` · **Status:** implemented — the snapshot, the capability (`V295`, the
provisioner's `xchConsentOrgStockRead`), the schemas, the docs and the page counter (#2586), the
feed (#2587), the name and mission-name announcements (#2588)

### REQ-XCH-043 — A Logistician of the pool sees the single entries by name

With `exchange.orgstock.details` in addition to `.read`, every lot of a pool in which the member is
a **Logistician of the unit** carries `entries[]`; in any other pool a lot carries none.

- **Logistician of a unit.** The member's membership in exactly that unit carries `is_logistician`
  or a leadership rank — `SK_LEAD`, `STAFFELLEITER`, `KOMMANDOLEITER`, `STELLV_KOMMANDOLEITER`,
  `ENSIGN`, `BEREICHSLEITER`, `BEREICHSKOORDINATOR`, `BEREICHSOPERATOR` or `OL_MEMBER`. The rule is
  read from the database by one method that the web's `CustomJwtGrantedAuthoritiesConverter` uses
  for its own-unit contextual `LOGISTICIAN` authority too. Only that membership counts: the cascade
  of a Bereich or Organisationsleitung grant to the units below it (REQ-SEC-005) does not, so a
  Logistician of a Bereich, by flag or rank, who is a plain member of a unit below it is no
  Logistician of that unit here (ADR-0257; owner decision of 2026-11-24, "Doku gilt"). The
  `OFFICER` realm role plays no part. The same rule decides the writes, the roster, the targets and
  the writer's undo (REQ-XCH-045, REQ-XCH-046) and the demand details (REQ-XCH-047).
- **An entry** carries its id and `version`, the holder, the amount, the note, the job-order
  earmarks (order id, `number` = `displayId`, amount, delivered) and the mission earmarks (mission
  id, name, amount) with the unearmarked rest per dimension (`free`) — what the web's entry row
  shows. Amounts are quantities in the lot's unit; entries are ordered by row id. Donation earmarks
  are not served.
- **The holder** is the name the web shows (`effectiveName`) and a `ref`: the unpadded base64url
  HMAC-SHA256 of the user id's 16 bytes under a 32-byte random salt the backend stores with the
  client in `exchange_client.holder_ref_salt`. The salt is created with the client's row (`V297`
  gave every existing client one), is not mapped by the entity, never leaves the backend and is
  never mirrored, so the same member has a different `ref` at every client and the same `ref` at
  every request of one.
- A holder who withholds their name (REQ-XCH-044) appears with `withheld: true` and neither name,
  `ref` nor note.
- **The capability** gates no route of its own: a request without it is answered without entries,
  never refused. Like every capability it admits the routes any capability serves. A membership that
  starts or stops making its member a Logistician of the unit (the flag or the rank changes)
  announces that unit's pool in the feed (`V297`), so the entries appear or vanish without a new
  snapshot. A pool below a Bereich or the Organisationsleitung is not announced, since no entry
  there changes (`V451`). The capability itself is the client's: a client whose token gains it
  reads a new snapshot, and one whose token loses it drops the entries it kept.

**Acceptance**

- [x] A member with `is_logistician` in a unit, and one holding any leadership rank there without
  the flag get entries for that unit's pool; a plain member gets none; a Bereich rank or a Bereich
  Logistician flag gets entries for the Bereich's own pool and none for a unit below it in which
  the member is a plain member, and that unit is listed with `logistician: false`.
  *`ExchangeOrgStockDetailsControllerTest`.*
- [x] Without `exchange.orgstock.details` granted and consented, no lot carries entries.
  *`ExchangeOrgStockDetailsControllerTest`.*
- [x] The converter and the exchange answer "Logistician of this unit" through the same method; a
  test pins every `MembershipRole` against it. *`OrgUnitMembershipTest`;
  `OrgUnitMembershipQueryService#findLogisticianOrgUnitIdsByOwnMembership` reads it for the org
  stock and the demand details, without the cascade, only for a `KRT Member` and only on active
  units (`OrgUnitMembershipQueryServiceTest`, `RetainedSeatWithoutKrtMemberIntegrationTest`,
  `DeactivatedOrgUnitConfersNothingIntegrationTest`).*
- [x] One member's `ref` is stable across requests of one client and differs between two clients;
  every client holds its own 32-byte salt. *`ExchangeOrgStockDetailsControllerTest`,
  `ExchangeHolderRefsTest`.*
- [x] Editing a note, adding an earmark, renaming a holder and renaming an earmarked mission each
  produce a feed entry whose lot carries the new details. *`ExchangeOrgStockDetailsControllerTest`.*
- [x] Joining a Bereich as its Logistician, or gaining the Logistician flag in a Bereich or the
  Organisationsleitung, announces that unit's own pool and no pool below it.
  *`ExchangeChangeFeedTriggerIntegrationTest`.*

**Code:** `ExchangeOrgStockService`, `ExchangeOrgUnitService#logisticianUnitsByOwnMembership`,
`OrgUnitMembershipQueryService#findLogisticianOrgUnitIdsByOwnMembership`, `ExchangeHolderRefs`,
`ExchangeGate#holds`, `StockReads#exchangeOrgEntries`, `org-stock-lot.schema.json#/$defs/entry`,
`V297`, `V451` ·
**Status:** implemented (#2588); the rule `OrgUnitMembership#isLogisticianOfOwnUnit` (#2584)

### REQ-XCH-044 — A member can withhold their name from connected applications

A profile setting „Meinen Namen nicht an verbundene Anwendungen weitergeben" is off by default.
While it is on, the member's entries in the org stock carry no name, `ref` or note
(REQ-XCH-043) and the member is left out of the roster (REQ-XCH-045) and cannot be chosen as a
holder. In the bank's bookings the member's `counterpartyHandle` and in the staff queue their
`requesterHandle` are `null` (REQ-BXCH-007); the booking and the request themselves stay. In a job order's
`assignees` the member is left out entirely, in their own client too, while the order itself stays
(REQ-OXCH-002). Their entries stay in the lots
and stay writable by id. Switching it takes effect on the next request and announces the affected
lots in the feed. The setting is part of the member's data export; the privacy notice
(„Verbundene Anwendungen") and the records of processing state which names reach a connected
application and how to withhold them.

The setting is the member's own row in `exchange_name_withholding` with its own version, read and
written only from the member's browser session (`GET`/`PUT /api/v1/connected-apps/name-withholding`,
like the other connected-apps controls), saved in place from the profile and audited in
„Verbundene Anwendungen" as `EXCHANGE_NAME_WITHHOLDING_CHANGED` when it changes.

**Acceptance**

- [x] The member switches the setting on the profile without a reload; it survives a reload, is
  part of the data export, is audited on a change, and no connected application can read or change
  it (`ExchangeNameWithholdingsTest`, `ExchangeNameWithholdingControllerTest`,
  `ProfileNameWithholdingInPlaceE2eTest`, `DataExportEndStateTest`).
- [x] With the setting on, no org-stock entry or roster answer carries the member's name, `ref` or
  note, and no book-in can name them; with it off, they do. *`ExchangeOrgStockDetailsControllerTest`,
  `ExchangeOrgStockWriteControllerTest`.*
- [x] Switching it produces feed entries for every lot the member has an entry in.
  *`ExchangeOrgStockDetailsControllerTest`.*
- [x] With the setting on, no bank booking carries the member's handle as counterparty, and the
  booking is still listed. *`ExchangeBankReadsTest`.*
- [x] With the setting on, no job-order read lists the member among the assignees, and the order
  is still listed; the profile setting and the privacy notice say the name is then missing from the
  assignees of job orders. *`ExchangeJobOrderSnapshotTest`, `JobOrderConnectedAppsTextsTest`,
  `PrivacyControllerTest`.*
- [x] The privacy notice section „Verbundene Anwendungen" states the named data and the setting.

**Status:** the setting, its export, audit and privacy text built; the org stock's entries honour
it (#2588), the roster and the book-in too (#2589)

### REQ-XCH-045 — A Logistician of the pool writes the org stock as in the web

`POST /exchange/v1/org-stock/changes` (`exchange.orgstock.write`) applies a batch of ops in one
transaction under an idempotency key (REQ-XCH-020), within the batch cap of `/me/stock`. Every op
names its pool, and the writer must be a Logistician of that unit by their own membership in it
(REQ-XCH-043, no cascade from a Bereich or the Organisationsleitung); any other op is refused
`NOT_PERMITTED`. An op that names an entry carries its `version`, and
a stale one is refused `VERSION_CONFLICT` for that op (see *Per op* below). Only shared rows of the named pool are ever touched.

- **Ops** — each through the Lager service the web uses for it, with its rules:
  - `book-in`: a new shared entry in the pool for a holder given by `ref` from the roster, with
    material or item, location, quality, „gestohlen", amount, optional note, optional earmarks and
    the SCU merge opt-in of REQ-INV-026;
  - `book-out` and `sell` of an entry, with the deduct-from plans of REQ-INV-027; a `sell` names its
    terminal and proceeds, and each mission the plan takes from gets its share of the proceeds as in
    the web (booked only when the writer takes part in the mission);
  - `move-location`: a transfer to another location, same holder and pool;
  - `move-holder`: a transfer to a holder who is a direct member of one of the writer's Logistician
    units and does not withhold their name, into that unit's pool (`toUnit`, the holder by `ref`
    from its roster); a move to the entry's own holder at its own place is `unchanged`, one into
    another pool of the same holder is `NOT_PERMITTED` (that is `move-pool`). Both moves carry the
    earmarks the plan takes along and merge as the web's transfer does (`mergeScu` for an SCU
    material);
  - `move-pool`: the Lager's pool change of REQ-INV-059 into `toUnit`, another Logistician unit of
    the writer that the holder directly belongs to (`HOLDER_UNKNOWN` otherwise) — the whole entry
    with its earmarks (`STOCK_EARMARKED` with a donation pledge), or a `quantity` from its free stock;
    its own pool is `unchanged`;
  - `allocation-add`, `allocation-change`, `allocation-remove` on an entry, naming one `jobOrder`
    or one `mission` and, to add or change, a `quantity`: the Lager's allocation writes of
    REQ-INV-027 with their rules — a job order that needs the material or item, a readable
    mission for a new earmark and none for an item, no second earmark to the same target and one to change
    (`EARMARK_TARGET_INVALID`), per dimension no more than the entry holds (`OVER_ALLOCATION`).
    Each op advances the entry's version by one, so a later op of the batch names the next one; a
    change to the amount it has, a removal of an earmark it does not have and an amount that rounds to
    nothing are `unchanged`;
  - `note` and `stolen` on an entry: `note` sets or, absent or blank, clears the note; `stolen` sets
    or removes the marker of the whole entry or, with a `quantity`, of a part that becomes an entry
    of its own (REQ-INV-053). A `note`, `stolen` or move that finds the entry as it asks is
    `unchanged`.
- **Roster.** `GET /exchange/v1/org-stock/members?unit=<unit>` (backend
  `GET /api/v1/exchange/org-stock/members`) lists the unit's direct members with `ref` and name,
  ordered by name, without those who withhold their name, as `org-stock-members.schema.json`; a unit
  the member is not a Logistician of by their own membership is `403 NOT_PERMITTED`. The unit is a query
  parameter so that every acting path stays literal (REQ-SEC-080).
- **Targets.** `GET /exchange/v1/org-stock/targets?unit=<unit>&material=<bt>` (backend
  `GET /api/v1/exchange/org-stock/targets`) lists the job orders and missions the web's
  „+ Zuordnen" picker offers for that unit, as the web shows them with the unit as the active one,
  for the material or item `material` names — the `material.bt` of the org stock's lots, which
  names a material or a game item. Job orders are the open and in-progress ones that need it and
  that the unit, a Spezialkommando or no unit is responsible for, only for a member who passes the
  web's job-order gate (REQ-XCH-018), with id, `number` and status; missions are those of the
  Lager's mission picker for the unit, with id, name and status, and none for an item. The picker
  uses the selected pool's context. A new earmark write checks mission visibility for the reduced
  acting member, whose Exchange request carries no web pin (REQ-XCH-009). An id that
  names neither answers empty lists; a unit the member is not a Logistician of by their own
  membership is `403 NOT_PERMITTED`. The answer is `org-stock-targets.schema.json`.
- **Side effects as in the web.** Reservations are protected (`STOCK_EARMARKED`, `OVER_ALLOCATION`),
  Materialbörse offers follow, the web's notifications are sent, peers see the change live
  (REQ-XCH-030), and the Lager audit records each op with the writer and the external client.
- **Once per key.** A book-in adds stock without a natural key, so the backend keeps the request's
  `Idempotency-Key` itself (`exchange_keyed_write`, `V593`, ADR-0503); the gateway relays it as
  `X-Exchange-Idempotency-Key`. A repeat of the same change set by the same client for the same
  member gets the first result and writes nothing: no entry, no audit event, no notification, no
  journal row. The key is kept in the transaction of the ops, when at least one of them was applied;
  a set that was held back, failed or applied nothing keeps no key, and a dry run neither reads nor
  keeps one. A set the member confirms in the browser (REQ-XCH-021) runs under the key it was
  staged with, so neither a second confirmation nor a repeat by the client books again. A repeat
  counts `basetool_exchange_writes_total{resource="org_stock", outcome="replayed"}` once and no op,
  and a second confirmation does not count as confirmed again.
  - This protection starts with keyed writes on 1.31.0. A confirmation
    staged on 1.30.4 carries no key, even when opened after the update. Check the bookings and
    current stock before sending any missing changes. Do not retry an uncertain booking.
    *`ExchangeOrgStockRepeatTest.aSetWithoutAKeyIsBookedAndNotKept`*
  - The result is the one of the first request, also after an undo, after the entries changed or were
    removed, and after the member lost the unit or the right to write to its pool; what the pool holds
    is read from the entries.
  - The gateway answers the repeat of a set that applied nothing from its own cache for its hour
    (REQ-XCH-020), when it holds that answer; otherwise, and under a new key, the set is evaluated
    again.
  - A repeat that arrives while the first request still runs waits for it on an advisory lock per
    member, client and key. A wait that reaches the database's lock timeout is `409
    PESSIMISTIC_LOCK`, below the gateway's 30 s, and keeps nothing.
  - Another change set under the key is `422 IDEMPOTENCY_KEY_REUSED` and writes nothing. Bank raises
    and job-order creates differ: their backend answers a known key with what it created first,
    whatever the content. The refusal's text sends a client that meant a repeat to the entries first.
  - The hash leaves out absent fields and sorts the rest by name, so a release that adds an optional
    field to an op still recognises a repeat of a request sent before it.
  - Kept are the member, the client, the key, a SHA-256 of the ops and the result without the
    client's op ids, which the repeat brings along: counts, positions, outcomes, reason codes and a
    refusal's patch change, and so no note, name or amount. The rows go after 7 days
    (`app.exchange.change-retention.keyed-write-max-age`) with the nightly
    `exchange_change_retention` run, and with the account; an account merge moves them to the kept
    account.
  - A request without a relayed key is booked as it is and kept nowhere.
- Each op counts toward the client's writes per day (REQ-XCH-023): the gateway counts the write
  once at the limit filter and, unless it is a `dryRun`, every further op once the change set
  matches its schema; a change set that does not fit into the day's rest is `429 QUOTA_EXCEEDED`
  with the further ops given back.
- **Per op, as for ships.** The ops run in their order, each on its own: an op that is refused is
  reported in the change result as `rejected` with its reason and changes nothing, and the rest of the
  batch still applies. The reasons are `NOT_PERMITTED`, `HOLDER_UNKNOWN` (a `book-in` holder not on
  the unit's roster, and a `move-holder` holder not on the roster of `toUnit`), `VERSION_CONFLICT`,
  `INSUFFICIENT_STOCK`, `STOCK_EARMARKED` (what the deduct-from plan does not cover lies in an
  earmark or a donation pledge; without a plan only the free part can be booked out, sold or moved;
  a partial `stolen` or `move-pool` would leave less than the entry's earmarks; a whole `move-pool`
  of a pledged entry), `STOCK_OFFERED` (a partial `stolen` or `move-pool` would leave less than the
  entry offers on the Materialbörse), `OVER_ALLOCATION`,
  `EARMARK_TARGET_INVALID`, `ITEM_RETIRED` (a `book-in` whose `material` resolves to an item the
  P4K retired, REQ-P4K-013; the ops on an existing entry of such an item stay open),
  `MATERIAL_RETIRED` (the same for a material that is not selectable), and those of
  REQ-XCH-016 for the material, the place and the unit. The Lager decides its own refusals
  (`PoolEntryCommands`); every holder lot the batch touches takes its advisory lock first, then all
their rows are locked in ascending id order (ADR-0229). `dryRun`
  checks every op without writing. An op on an entry a patch change wiped is `REMOVED_ELSEWHERE`
  instead of `NOT_PERMITTED`. Such an op, and a `VERSION_CONFLICT` on an entry whose own last
  change was a patch change's, name the patch change in `patchChange` (amendment, REQ-PATCH-057).
- **Wire shape.** `change-set.schema.json#/$defs/orgStockChangeSet`; the answer is
  `change-result.schema.json`. Ids of units, entries, job orders and missions are the ones the org
  stock serves.

**Acceptance**

- [x] A Logistician of the pool books in for another member of the unit — with a note, earmarks and
  the SCU merge opt-in — and books another member's entry out; the row, the Lager audit event
  (`INVENTORY_ITEM_CREATED`, `INVENTORY_ITEM_CONSUMED`, naming the writer and the client) and the
  holder's notification are those of the web's action. *`ExchangeOrgStockWriteControllerTest`.*
- [x] A Logistician sells another member's entry — the mission's share of the proceeds booked as
  in the web —, moves an entry to another location and to a member of another of their Logistician
  units, moves it into another pool of its holder, edits the note and „gestohlen" of the whole entry
  or a part; the rows, the Lager audit events (`INVENTORY_ITEM_SOLD`, `INVENTORY_ITEM_TRANSFERRED`,
  `INVENTORY_POOL_CHANGED`, `INVENTORY_ITEM_NOTE_UPDATED`, `INVENTORY_STOLEN_MARKED`, naming the
  writer and the client), the holders' notifications and the org-stock feed are those of the web's
  action. *`ExchangeOrgStockWriteControllerTest`.*
- [x] A Logistician adds, changes and removes earmarks of another member's entry, several ops on
  the same entry in one batch; the slices, the Lager audit events (`INVENTORY_ALLOCATION_ADDED`,
  `_CHANGED`, `_REMOVED`, naming the writer and the client), the journal and the org-stock feed are
  those of the web's action; an over-allocation is `OVER_ALLOCATION`, a duplicate, wrong or unknown
  target `EARMARK_TARGET_INVALID`, a personal entry `NOT_PERMITTED`.
  *`ExchangeOrgStockWriteControllerTest`.*
- [x] An op on a pool where the writer is not a Logistician, on a personal row or on a row of
  another pool is refused `NOT_PERMITTED` and changes nothing. *`ExchangeOrgStockWriteControllerTest`.*
- [x] A Logistician of a Bereich or of the Organisationsleitung is refused the ops
  (`NOT_PERMITTED`), the roster and the targets (`403`) of a unit below it that they do not belong
  to or belong to only as a plain member, as one query of the units whose own membership makes the
  writer a Logistician decides for the reads, the roster, the targets and the ops; a Staffel rank
  in that unit still writes its pool. *`ExchangeOrgStockWriteControllerTest`.*
- [x] A `book-in` naming a member who withholds their name, or who is not a member of the unit, is
  refused `HOLDER_UNKNOWN`, and so is a `move-holder` to such a member; a `move-holder` into a unit
  the writer is not a Logistician of is `NOT_PERMITTED`. *`ExchangeOrgStockWriteControllerTest`.*
- [x] A `book-in` of an item the P4K retired is refused `ITEM_RETIRED` and books nothing, and the
  gateway relays the refusal as the backend answers it. *`ExchangeOrgStockWriteControllerTest`,
  `ExchangeGoldenAnswerTest` (ingest).*
- [x] A `book-in` of a material hidden as a commodity no game source knows is refused
  `MATERIAL_RETIRED` and books nothing. *`ExchangeOrgStockWriteControllerTest`.*
- [x] A stale version is `VERSION_CONFLICT`, earmarked stock is protected unless the book-out names
  the earmark, and a replayed idempotency key returns the first result (the gateway's filter, as for
  every write). *`ExchangeOrgStockWriteControllerTest`, `ExchangeIdempotencyFilterTest`.*
- [x] A change set sent again under its key after its answer was lost gets the first result; the
  stock, the Lager audit and the journal hold it once. The same holds for a set with a refused op
  beside an applied one. *`ExchangeOrgStockRepeatTest`.*
- [x] A repeat sent while the first request's transaction is open waits for it and gets its result;
  one that waits past the lock timeout is `409 PESSIMISTIC_LOCK`, keeps nothing, and books when it
  is sent again after the first one rolled back. *`ExchangeOrgStockRepeatTest`, with two real
  transactions.*
- [x] Another change set under the key is `422 IDEMPOTENCY_KEY_REUSED` and books nothing; the same key
  of another client or another member books on its own. The gateway passes the refusal on and does not
  cache it; the confirmation page says that nothing was changed.
  *`ExchangeOrgStockRepeatTest`, `ExchangeChangeRouteTest`, `connected-apps-confirm.test.mjs`.*
- [x] The hash of a sparse change set and of one with every field is pinned, and a field the latter
  leaves out fails the test; an added optional field and another order of the fields leave a hash as
  it is. *`ExchangeKeyedWritesTest`.*
- [x] A repeat after the member undid the write, and one after the member lost the Logistician flag, get
  the first result and book nothing. *`ExchangeOrgStockRepeatTest`.*
- [x] The gateway answers the repeat of a set that applied nothing from its cache, and a new key has it
  evaluated again. *`ExchangeChangeRouteTest`.*
- [x] A set that was held back, applied nothing or was rolled back, a dry run and a set without a key
  keep nothing. *`ExchangeOrgStockRepeatTest`.*
- [x] A held set confirmed in the browser runs under its key: a second confirmation and a repeat by
  the client get its result, the audit holds one `EXCHANGE_MASS_CHANGE_CONFIRMED`, and it counts as
  confirmed once and as replayed twice.
  *`ExchangeOrgStockRepeatTest`, `ExchangeChangeRouteTest`,
  `ConnectedAppsConfirmRelayControllerTest`.*
- [x] The kept result holds no note, name, amount, op id or id of a pool, holder, material or place,
  and the repeat still gets its op ids. *`ExchangeOrgStockRepeatTest`,
  `ExchangeOrgStockKeptResultTest`.*
- [x] A key is purged after 7 days and goes with the account; a merge moves it.
  *`ExchangeOrgStockRepeatTest`, `UserAccountMergeEndStateTest`.*
- [x] The gateway relays the key of an org-stock change set of any size, and none for a set of the
  member's own resources. *`ExchangeChangeRouteTest`, `ExchangeRelayTest`.*
- [x] Every op counts toward the writes per day, a dry run once; a change set over the quota is
  refused with its further ops given back. *`ExchangeChangeRouteTest`, `ExchangeStoreRedisIntegrationTest`.*
- [x] The roster leaves out members who withhold their name and refuses a unit the writer is not a
  Logistician of. *`ExchangeOrgStockWriteControllerTest`, `ExchangeOrgStockRouteTest`.*
- [x] The targets are the open job orders that need the material and the missions the web's picker
  offers for the unit, leave out other units' orders and internal missions, and refuse a unit the
  writer is not a Logistician of. *`ExchangeOrgStockWriteControllerTest`,
  `ExchangeOrgStockRouteTest`, `ExchangeWireContractTest`.*

**Code:** `ExchangeOrgStockWriteService`, `ExchangeOrgStockRoster`, `ExchangeOrgStockTargets`,
`ExchangeLotCatalogue`, `PoolEntryCommands` / `InventoryPoolEntryCommands`,
`InventoryAllocationService#writeAllocationForPool`, `ExchangeOrgStockController#orgStockChanges` /
`#orgStockMembers` / `#orgStockTargets`, `ExchangeChangeSetController#orgStockChanges`,
`ExchangeController#orgStockMembers` / `#orgStockTargets`, `ExchangeQuotas#countFurtherOps`,
`ExchangeKeyedWrites`, `V298`, `V299`, `V301`, `V593` · **Status:** the
capability, the roster, `book-in` and `book-out` built (#2589); `sell`, the moves, `note` and
`stolen` built (#2590); the earmark ops and the targets built (#2591)

The org-stock operation names have one typed `Operation` representation at the adapter boundary.
Wire validation uses the same supported-name enum and keeps the existing `op` property and
validation refusal shape. Planning dispatch is exhaustive; the gateway schema retains the same
eleven wire spellings and the internal discriminator is absent from serialized payloads.

### REQ-XCH-046 — Org-stock writes are journaled, undoable and guarded per writer and pool

Every org-stock op is journaled under the writer (REQ-XCH-022) with the before and after of each
entry it changed. The writer can undo their own client writes from „Verbundene Anwendungen"; an
undo that meets an entry changed since is refused for that entry as a conflict. The admin's bulk
undo of a client (REQ-XCH-034) includes org-stock writes. The writes notify the holders of the
entries as in the web; the holders cannot undo the writer's changes. The mass-change guard
(REQ-XCH-021) counts book-outs, sales and moves out of a pool per writer and pool with its own
window rules; a batch over the threshold is held for confirmation in the writer's browser.

*Journal (#2589, #2590, #2591).* Every applied op writes one `exchange_journal` row per Lager entry it
changed (`resource = ORG_STOCK`, actions `ORG_STOCK_BOOK_IN`, `ORG_STOCK_BOOK_OUT`,
`ORG_STOCK_SELL`, `ORG_STOCK_MOVE_LOCATION`, `ORG_STOCK_MOVE_HOLDER`, `ORG_STOCK_MOVE_POOL`,
`ORG_STOCK_NOTE`, `ORG_STOCK_STOLEN`, `ORG_STOCK_EARMARK_ADD`, `ORG_STOCK_EARMARK_CHANGE`,
`ORG_STOCK_EARMARK_REMOVE`, keyed by the entry id) under the writer, with the entry's
holder, pool, lot key, amount, version and earmarks before and after — not the holder's note; the
writer's data export shows these rows without the holder; a move or a stolen split also journals the
entry it created, and a merge each entry it folded away. The entry a book-out, a sale, a
`move-pool` or a `move-holder` into another pool takes stock from counts as a removal
(`basetool_exchange_removals_total{resource="org_stock"}`).

*Undo (#2592).* The writer's undo (`POST /api/v1/connected-apps/{clientId}/undo`, REQ-XCH-022) and
the admin's bulk undo (REQ-XCH-034, `resource = ORG_STOCK` or all) take the journal rows a client
wrote under the writer. Each entry goes back to its journaled state before the client's first write
in the span, through the Lager's `PoolEntryCommands.restore`, whatever op wrote it: an entry the
writes created is removed, one they emptied or merged away is recreated under its own id (version
0, no note), and an existing one gets back its holder, pool, location, quality, „gestohlen", amount
and job-order and mission earmarks. An entry is restored only while it is exactly as the client's
last write left it — the journaled state after that write, version included, or absent when the
write removed it; otherwise it is skipped as `CHANGED_AFTERWARDS`. One whose earlier state names a
material, item, location, pool, holder or earmark target that is gone, or a holder who no longer
directly belongs to the pool, is skipped as `GONE`, and so is, in the writer's own undo, an entry
of a pool whose unit the writer is no longer a Logistician of by their own membership
(REQ-XCH-043); the admin's run
restores every pool. An entry's writes are taken in the order of their transactions and, within
one change set, of the versions they started from. Every lot an entry lies in and goes back to, and
the writer's own lots the same undo sets back, take their advisory locks in one ascending pass
before any row, then the entries' rows in ascending id order (ADR-0229). Each changed entry is
audited in the Lager as `INVENTORY_ITEM_RESTORED` (amount afterwards, whether it was removed;
naming the actor — the writer, or the admin of a bulk run — and the holder), the undo as
`EXCHANGE_CHANGES_UNDONE`, and it is counted in `basetool_exchange_undo_total{resource="org_stock"}`.
The undo restores neither the holder's note, which is not journaled, nor donation pledges,
Materialbörse offers or the mission proceeds a sale booked; an offer above a lowered amount is
lowered with it; an entry whose donation pledges the restore would remove or exceed is skipped as
`CHANGED_AFTERWARDS`. It notifies no holder — the web has no counterpart — and the org-stock feed and
the peers' pages follow as for every Lager change. The holders' own undo reaches only the journal
rows written under them, so it never touches the writer's changes.

*Guard (#2592).* Before an org-stock change set that is not a dry run is applied, the guard counts,
per pool, its ops that take stock out of that pool — `book-out`, `sell`, `move-pool` and
`move-holder` into another pool; a move within the pool, a note, a marking and an earmark op do not
count — and the removals the client's journal holds for the same writer and pool in the last 24
hours, not undone. The pool's current count is its shared entries. The rule is REQ-XCH-021's: a
pool trips above 25 removals, or when they are at least 5 and more than a fifth of the current
count plus the window's removals. Each op counts once, whatever amount it takes; there is no
90-percent rule. A batch that trips one pool is answered `409 MASS_CHANGE_CONFIRMATION_REQUIRED`,
writes nothing, is counted `held`, and the gateway stages it as `org-stock`; the writer previews
and confirms it in the browser as REQ-XCH-021 describes, and the confirmed batch is applied without
the guard (`ExchangeOrgStockWriteService#applyConfirmed`).

**Acceptance**

- [x] An undo restores the entries a write changed for every op type — of a `note`, everything but
  the note's text, which is not journaled — refuses an entry changed since, and is audited.
  *`ExchangeOrgStockUndoControllerTest`.*
- [x] A batch that books out more of one pool than the guard allows is held and applies only after
  the writer confirms it; the guard counts per pool, and a note or a move within the pool does not
  count. *`ExchangeOrgStockUndoControllerTest`, `ExchangeMassChangeGuardTest`,
  `exchange_write_alerts_test.yml`.*
- [x] The admin's bulk undo of a client restores its org-stock writes for every writer.
  *`ExchangeOrgStockUndoControllerTest`.*
- [x] The holders of the entries cannot undo the writer's changes, and a writer who is no longer a
  Logistician of the pool cannot undo its entries. *`ExchangeOrgStockUndoControllerTest`.*
- [x] A writer who left the pool's unit, or stays in it only as a plain member, and reaches it only
  as a Logistician of a Bereich or of the Organisationsleitung above it cannot undo its entries
  either (`GONE`), as the writer's undo takes the same Logistician units as the ops.
  *`ExchangeOrgStockUndoControllerTest`.*

**Code:** `ExchangeUndoService`, `PoolEntryCommands#restore` / `InventoryPoolRestorer`,
`ExchangeMassChangeGuard#requiresPoolConfirmation`, `ExchangeOrgStockWriteService#applyConfirmed`,
`ExchangeMassChangeService`, `ExchangeJournalRepository#countPoolRemovals`, `V302` · **Status:** the
journal built (#2589); the undo and the guard built (#2592)

### REQ-XCH-047 — The demand details name orders for a Logistician of the responsible unit

With `exchange.demand.details` in addition to `.read`, `GET /exchange/v1/me/org-demand` adds
`orders[]` for the open and in-progress orders whose responsible unit is one of the member's
Logistician units — the units whose own membership makes the member a Logistician, without the
cascade of a Bereich or Organisationsleitung grant (REQ-XCH-043): order id, number
(`#displayId`), type, status, priority, the responsible unit (`unit`), the requesting unit, the
Auftraggeber (`handle`), the comment and the open lines. The `handle` and the comment are free text the order's author typed, not a member
account, so REQ-XCH-044 does not apply to them; no assignee is named. The summed `materials[]` and
`items[]` are unchanged, and orders of the member's other units stay summed only. The job-order
gate of REQ-XCH-018 applies first.

Like `exchange.orgstock.details` the capability gates no route: the controller asks
`ExchangeGate#holds` after the gate admitted `.read`, and without it the answer carries no
`orders`, never a `403`. `orders` is present only when the member is a Logistician of at least one
unit they belong to, then possibly empty; for every other member, and in a withheld answer, it is
absent, so their answer is exactly REQ-XCH-018's. The orders keep the demand's order, by number.
An order's open material lines are, per material and quality floor, its requirement less the stock
booked to it, each rounded to the material's precision and clamped at zero on their own — unlike
the summed lines, stock booked beyond one order's need does not offset another order; for an item
order they are what its items resolve to. Its item lines are ordered less delivered less earmarked
per game item. Lines with nothing open are left out. The published schema (`org-demand.schema.json`,
`$defs/order`) carries no assignee field.

**Acceptance**

- [x] A Logistician of a unit (the flag or a leadership rank) gets the orders of that unit with
  number, Auftraggeber and comment; a plain member and a client without `exchange.demand.details`
  (not relayed, or not granted) get the answer of REQ-XCH-018 unchanged, and the orders of the
  member's other units stay summed only. *`ExchangeDemandDetailsControllerTest`,
  `ExchangeDemandServiceTest`.*
- [x] A Logistician of a Bereich gets no orders of a unit below it in which they are a plain
  member; those orders stay summed only, while a unit below in which they carry the flag gives its
  orders. *`ExchangeDemandDetailsControllerTest`.*
- [x] The job-order gate of REQ-XCH-018 applies first, and the capability alone opens no route.
  *`ExchangeDemandDetailsControllerTest`, `ExchangeDemandServiceTest`.*
- [x] No answer names an assignee; the schema pins the field set. *`ExchangeDemandDetailsControllerTest`
  (an assigned order's answer carries neither the assignee nor the assignee's note),
  `ExchangeOrgDemandRouteTest`; fixtures under `docs/exchange/examples/v1/org-demand/`.*

**Code:** `ExchangeDemandService#demand`, `ExchangeDemandController`, `ExchangeDemandOrderDto`,
`V303` · **Status:** built (#2593)

### REQ-XCH-048 — A client reads the org units the member directly belongs to

`GET /exchange/v1/me/org-units` (`exchange.orgunits.read`) lists the org units the member is a
direct member of, so a client can offer them as a choice — for example the owning unit of a ship.
It answers `org-unit-list.schema.json`: `items[]` of `org-unit.schema.json`, each with `id`,
`name`, `shorthand` and `kind` (`SQUADRON`, `SPECIAL_COMMAND`, `BEREICH`, `ORGANISATIONSLEITUNG`),
ordered Organisationsleitung, Bereich, Staffel, Spezialkommando and then by name. All four kinds
count; the leadership cascade does not, so a leader sees only the units they are a direct member of,
not the ones below them. A member without memberships gets `items: []`. The answer names no other
member and is the member's own data (REQ-XCH-009).

The backend serves it as `GET /api/v1/exchange/me/org-units` (`ExchangeOrgUnitController`,
`ExchangeOrgUnitService`), reading the direct memberships through
`OrgUnitMembershipQueryService.listDirectMembershipOptions` — the same list the hangar's unit picker
offers (REQ-HANGAR-009). The capability is additive within `v1` (ADR-0219, REQ-XCH-026): the
registry's check constraint gains the scope (`V292`), and the provisioner creates its consent scope
`xchConsentOrgUnitsRead` and offers it to every registry client.

**Acceptance**

- [x] A token with `exchange.orgunits.read` gets the member's direct memberships of all four kinds;
  a member without memberships gets an empty list. *`ExchangeOrgUnitControllerTest`,
  `ExchangeOrgUnitsRouteTest`.*
- [x] Without the scope the gateway answers `403 SCOPE_MISSING` before the relay, and the backend
  refuses a relayed request the same way. *`ExchangeOrgUnitsRouteTest`,
  `ExchangeOrgUnitControllerTest`.*
- [x] The consent page and „Verbundene Anwendungen" name the scope in German and English.
  *`ConnectedAppsPageControllerMvcTest`, `AdminExchangeClientsPageControllerMvcTest`, the theme's
  `xchConsentOrgUnitsRead`.*
- [x] Schemas, fixtures, wire contract and goldens hold the route. *`ExchangeContractTest`,
  `ExchangeWireContractTest`, `ExchangeGoldenAnswerTest`.*

**Enforced by:** the tests above · **Code:** `ExchangeOrgUnitController`, `ExchangeOrgUnitService`,
`ExchangeController#orgUnits` · **Status:** built (#2598)

### REQ-XCH-049 — Ship components carry their type, size, grade and class

A game item that is a ship component carries the optional, output-only `component`
(`component.schema.json`) beside its item reference: `componentType`, `size`, `grade` and
`itemClass`. It appears on the lots of `GET /exchange/v1/me/stock` and `GET /exchange/v1/org-stock`
beside `material`, and on the item lines of `GET /exchange/v1/me/org-demand` and of its detailed
orders (REQ-XCH-047) beside `item`. The rule is the Basetool's own (REQ-INV-061, REQ-INV-062,
`GameItemReferenceDto.of`): `component` is present once the item's SC Wiki type is a
`ShipComponentType`, a material or another item carries none, and a key the item does not know is
left out — a blank grade included. The values are stable codes, never labels: `componentType` is
the `ShipComponentType` name, `itemClass` the `ShipComponentClass` name, `size` an integer and
`grade` a string of at most 32 characters. The schema lists both code sets; a new value is
additive within `v1` (ADR-0219, REQ-XCH-026) and a reader maps an unknown one to `UNKNOWN`.

The field comes with the existing read scopes, as `split` did (REQ-XCH-016); no scope is added. The
shared `item-ref` schema is unchanged, so change sets and resolve requests are unaffected. The stock
and org-stock reads take the four columns from the `game_item` row their native query already
joins, and the demand reads them from the game items its orders already load, so no read adds a
query per lot or line.

**Acceptance**

- [x] An S1 grade A military shield lot in `/me/stock` and `/org-stock` carries
  `{componentType: SHIELD, size: 1, grade: A, itemClass: MILITARY}`.
  *`ExchangeStockControllerTest`, `ExchangeOrgStockControllerTest`.*
- [x] An open org-demand item line and a detailed order's item line of that shield carry the same
  object. *`ExchangeDemandServiceTest`.*
- [x] Material lots and other items carry no `component`; a component with an unknown class carries
  the other keys. *`ExchangeStockControllerTest`, `ExchangeComponentDtoTest`.*
- [x] The schema's code lists equal `ShipComponentType` and `ShipComponentClass`, so the gateway
  never refuses a component the backend writes. *`ExchangeComponentSchemaParityTest`.*
- [x] Schemas, fixtures, wire contract, goldens and the relay OpenAPI hold the field.
  *`ExchangeContractTest`, `ExchangeWireContractTest`, `ExchangeGoldenAnswerTest`,
  `OpenApiGeneratorTest`.*

**Enforced by:** the tests above · **Code:** `ExchangeComponentDto`, `ExchangeStockFeedService`,
`ExchangeOrgStockService`, `ExchangeDemandService`, `InventoryItemRepository#EXCHANGE_LOTS` and
`#EXCHANGE_ORG_LOTS` · **Status:** built (#2748)

### REQ-XCH-050 — Game texts and game media never leave the Basetool to third parties

Decided in [ADR-0344](../adr/0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md).
No exchange DTO or schema carries a description, `displayType`, lore, image or URL field, and the
exchange queries (`EXCHANGE_LOTS`, `ExchangeShipRow`) select no description column; the three
guards below keep it so.

Data is classified **by content, per column**; a column has exactly one class, whichever writer
fills it (P4K import, SC Wiki, UEX, admin):

- **`@GameText`** (yellow) marks every description column — `GameItem.description_en` /
  `description_de`, `ShipType.description_en` / `description_de`, `Manufacturer.description` /
  `description_de`, `Material.description` — and `displayType` should it ever be persisted. The
  classification rule itself is in [`p4k-catalogue.md`](p4k-catalogue.md).
- **`@GameMedia`** (red) covers archive media, including all private surface fields under
  [REQ-P4K-033](p4k-catalogue.md). The UEX link and image columns (`uex_screenshot`, `url_photo`,
  `url_video`, `url_store`, …) stay unmarked UEX data.

Neither class ever reaches a third party. The rule covers every outflow to third parties; three
guards hold it for the exchange, and every new outbound integration (the VerseKit sync, #2821)
joins the first two:

1. **Getter rule.** An ArchUnit rule fails the build when code of an outbound integration — today
   the backend's `exchange` module — calls the getter of a `@GameText` or `@GameMedia` field
   (`getX()`, `isX()` or a record-style `x()` of a field `x` in the owner or a superclass).
   **Owner-approved exception** ([ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md)):
   English display names reach the **member** variant of the catalogue domains `contracts`,
   `contract-scenarios` and `factions` through one seam, `CatalogueDisplayNameReaderService`,
   the only class exempt, and only for the getters of `name`, `title`, `contractor` and
   `missionType`. Descriptions and German texts never leave; no public variant carries a
   display name. The trade-route family receives a place's English starmap name through the same
   class ([REQ-TXCH-006](trade-routes-exchange.md#req-txch-006--a-place-carries-its-english-starmap-name),
   [ADR-0475](../adr/0475-trade-routes-on-the-exchange.md)).
2. **Field ratchet.** A ratchet test lists every leaf property of the published v1 schemas and the
   inline schemas of the OpenAPI document by its JSON Pointer
   (`backend/src/test/resources/exchange/field-classes.txt`), each with a green class (identifier,
   short name, fact value, member free text, client data); a container property is classified
   through its leaves. It walks every backend exchange DTO, recursively, along the schema that
   publishes it, and every record of the exchange DTO packages is published or named internal. An
   unlisted property fails the build, a yellow or red class is refused, and a DTO field missing from
   its schema fails it, so a new DTO field is declared in its v1 schema — and classified — in the
   same pull request. Model: `CredentialFieldRatchetTest`.
3. **Fail-closed gateway.** A backend answer that carries a property its response schema does not
   declare is answered `502 BACKEND_RELAY_FAILED` like a schema violation (REQ-XCH-011), never passed
   on. The content of a declared free-form map (`extensions`, `additionalProperties` with a schema)
   passes verbatim. This changes the frozen exchange path (REQ-XCH-036): goldens record both cases
   and the pull request carries the `e2e` label.

The job-order read (REQ-OXCH-002) is under all three guards: its schemas per kind list every leaf in
the ratchet, its materials and items carry their display names only, and an answer that put a field
of another kind on an order — a contact on an aUEC order, say — fails closed at the gateway.

The loaner feed (REQ-XCH-058) is under all three guards: `loanerId`, `version` and
`orgUnitVersion` are identifiers, `fitted` and `hidden` fact values, and its ship types, granting
types, location and unit are classified through the leaves of `item-ref`, `location-ref` and
`org-unit`. A loaner answer carrying a ship field such as `origin`, `insurance` or `name` fails
closed at the gateway.

The loaner matrix (REQ-XCH-059) is under all three guards: it holds nothing but `item-ref` leaves,
its ship types' `bt` and `name`, and no text of the RSI article. A matrix answer carrying a source,
a setting or a stamp beside a pair fails closed at the gateway.

The Wiki/UEX catalogue evidence follows the same rule: `game_item_redirect.retired_snapshot` and
`game_item.wiki_metadata` are on no exchange or relay surface, and a material's `miningData` travels
only on the backend relay of a refinery draft preview, which the ingest stages for the member and
never returns to the client.

The catalogue snapshots (REQ-CATX-010) are under all three guards. Their row DTOs live in
`exchange.internal.catalog` and read the catalogue through its `api` only. Every leaf of a
`catalog-*` schema carries its `ORIGIN` beside its class, and two member-only green classes join:
`DISPLAY_NAME` (a game display name, English only) and `CURATOR_TEXT` (text a curator wrote for
publication). A `public` row schema holds neither, and no leaf of origin `ENCRYPTED`
(ADR-0344 amendment 1).

**Monitoring.** `basetool_ingest_exchange_relay_total` gains the outcome `answer_contract_broken`
for an answer refused by guard 3 or by its response schema; a usable answer counts once, as `ok` or
`answer_contract_broken`, after the gateway checked it. `ExchangeAnswerContractBroken` fires on
any one. The WARN line names the schema, the route and the field paths, never a value (REQ-OBS-004,
REQ-OBS-011).

**Acceptance**

- [x] A call from the `exchange` module to the getter of a `@GameText` field fails the ArchUnit
  rule (planted violation). *`ArchitectureTest`, `ArchitectureRuleFailureTest`.*
- [x] A new DTO field or schema property without a listed green class, a yellow or red class, and a
  DTO field missing from its schema each fail the ratchet. *`ExchangeFieldRatchetTest`.*
- [x] The retired-row snapshot and the Wiki item metadata reach neither the relay nor the published
  exchange, and `miningData` reaches only the relay, on `MaterialDto`.
  *`ExchangeCatalogueEvidenceFenceTest`.*
- [x] A backend answer with an undeclared property is answered `502` and counted
  `answer_contract_broken`; a declared free-form map passes unchanged. *`ExchangeSchemasTest`,
  `ExchangeControllerTest`, `ExchangeRelayTest`, `ExchangeGoldenAnswerTest` (goldens
  `failed-ships-answer-carries-undeclared-property`, `route-get-ships-with-extensions`).*
- [x] The alert on `answer_contract_broken` has a promtool rule test.
  *`exchange_gateway_alerts_test.yml`.*

**Enforced by:** the tests above · **Code:** `GameText`, `GameMedia`,
`ExchangeSchemas#answerBreaches`, `ExchangeAnswers`, `ExchangeRelay` · **Status:** built (#3041)

### REQ-XCH-051 — A client reads the member's refinery orders as a feed

Decided in [ADR-0351](../adr/0351-refinery-orders-are-an-exchange-resource-with-direct-writes.md).
`GET /exchange/v1/me/refinery-orders` (`exchange.refinery.read`) serves every refinery order whose
owner is the member, whatever created it — the web, a draft, this or another client — keyed per
owner as the hangar feed is, with the snapshot, cursor, paging and tombstone semantics of
REQ-XCH-013.

- **Snapshot** (no `cursor`): only the orders in `OPEN` or `IN_PROGRESS`, paged by order id and
  ending with the feed cursor.
- **Feed** (with `cursor`): every change to every own order since the cursor, whatever its status,
  old `COMPLETED` and `CANCELED` orders the client never saw included; completing, cancelling and a
  reopening in the web arrive as ordinary changes.
- **Key**: the order's Basetool id, the same id the write ops name (REQ-XCH-052).
- **Content**: every field but the owner, who is always the member — the location, the refining
  method, `startedAt`, `durationMinutes`, `endsAt`, the status, `pickedUpAt`, `storedAt`, the goods
  with their row ids, `expenses`, `otherExpenses`, `oreSales`, the mission as an id only, the owning
  org unit as an id, the client marker (the creating client's name, or none for an order the web
  created) and the two section counters `gameData` and `finances` (REQ-REFINERY-029).
  `clientKey` is carried only to the client that created the order; every other client sees the
  marker without it. An order a patch change cancelled carries `canceledByPatch` `{id, label}`
  ([REQ-PATCH-006](patch-change.md#req-patch-006--the-refinery-effect-ends-the-running-orders-started-before-the-live-time),
  REQ-PATCH-007).
- **Tombstones**: on a hard delete (REQ-XCH-055) and when the order moves to another owner (user
  deletion, `REFINERY_ORDERS_REASSIGNED`), with the usual `removedBy` and `removedAt`, and the
  `clientKey` for the creating client. A cancel is a status change, not a tombstone. A change of the
  order's location reference or of its owning unit re-announces it under the same key.
- **Triggers**: `AFTER` row triggers on `refinery_order` and on its goods record the order in
  `exchange_change` (ADR-0224), so a write that bypasses the services still appears, and the
  changes of one order and its goods appear once per feed page.

The read reveals nothing beyond what the web shows the member about their own orders; the mission
is named by id only.

**Acceptance**

- [x] A snapshot holds the member's open and running orders and no other member's; a feed read from
  its cursor carries a completed, a cancelled and a reopened order as changes.
  *`ExchangeRefineryOrderControllerTest`.*
- [x] An order created in the web, by a draft and by another client appears with its marker; only
  the creating client sees its `clientKey`, on the order and on its tombstone.
  *`ExchangeRefineryOrderControllerTest`, `ExchangeRefineryOrderWriteControllerTest`.*
- [x] A hard delete and an owner reassignment leave a tombstone; a cancel does not; a location
  reference change re-announces the order. *`ExchangeRefineryOrderControllerTest`,
  `ExchangeChangeFeedTriggerIntegrationTest`.*
- [x] A goods row change announces its order once; a bulk write bypassing the services appears in
  the feed. *`ExchangeChangeFeedTriggerIntegrationTest` (`V367`).*
- [x] Without the scope the gateway answers `403 SCOPE_MISSING` and the backend refuses a relayed
  request the same way. *`ExchangeRefineryOrderRouteTest`, `ExchangeRefineryOrderControllerTest`.*

**Enforced by:** `ExchangeRefineryOrderControllerTest`, `ExchangeChangeFeedTriggerIntegrationTest`,
`ExchangeRefineryOrderRouteTest`, `ExchangeWireContractTest` · **Code:**
`ExchangeRefineryOrderFeedService`, `RefineryExchangeReader`, `V367`, `V370` · **Status:**
implemented — #3167 (scopes, triggers, read); `versions` carries the two section counters of
#3165, `createdBy` and `pickedUpAt` the provenance of #3166, and `clientKey` the link table of
#3168 (`exchange_refinery_order_link`, one row per order, kept without a foreign key to the order
so a tombstone still names it; a later create that takes the key over retires the old row instead
of removing it, `V374`)

### REQ-XCH-052 — A client writes the member's refinery orders in one change set

`POST /exchange/v1/me/refinery-orders/changes` (`exchange.refinery.write`) applies a change set of
1 to 500 ops with an `Idempotency-Key` (REQ-XCH-020) and an optional `dryRun`, through the shared
runner (ADR-0285): the ops are decided in order, one result per op, with no shared rollback. A
`dryRun` decides every op exactly as the real run would and writes nothing: each op is decided
against the order as the earlier ops of the set would leave it — its status, counters, goods and
their outputs — so a cancel then a pickup, a second cancel or pickup, and a pickup's store lines on
an order the set creates answer as they would for real. The set counts **once** against the daily
write quota
(REQ-XCH-023). Every write goes through the refinery module's own services, so its rules, its
audit under the client (REQ-AUDIT-005) and its notices (REQ-REFINERY-023, -024) apply as in the
web.

- **Ops.** `create`, `update`, `good-add`, `good-update`, `good-remove`, `pickup` (REQ-XCH-053),
  `cancel` and `delete` (REQ-XCH-055). A field an op's kind does not use is ignored: the gateway
  reports it as an `UNKNOWN_FIELD` warning and does not relay it (REQ-XCH-026), and the backend
  reads only the fields of the op's kind.
- **Locking.** Before the first op runs, the set takes a transaction lock on every `clientKey` its
  creates use, in ascending order, then row-locks every order of the member it names by `id` or key,
  in ascending id order; an order of another member is neither read nor locked. A concurrent create
  under the same key therefore waits and then finds the order (`ALREADY_EXISTS`), and two sets over
  the same orders queue instead of deadlocking. A lock that cannot be had answers `409
  PESSIMISTIC_LOCK` for the whole set, which the gateway passes through and does not cache for its
  `Idempotency-Key` (REQ-XCH-020); nothing was applied, so a retry under the same key runs again.
- **Addressing.** Every op but `create` names its order by `id` or by the client's own
  `clientKey`, so an order created earlier in the same set can be changed or picked up at once. An
  order of another owner, and a `clientKey` another client set, is unknown to the caller
  (`ORDER_UNKNOWN`).
- **Client key.** A `create` carries a `clientKey` of at most 128 characters, unique per owner and
  client among the orders it names now. A `create` whose key already names an order of the member is
  refused `ALREADY_EXISTS`; outside a dry run its result names the existing order's id, so the
  client adopts it, and nothing is overwritten. A second `create` under the key of a `create` the
  set refused is `PRECEDING_OP_REJECTED`. A key whose order is gone may be used again: the new order
  takes it over, and the removed order's tombstone keeps naming it (REQ-XCH-051).
- **References.** The location, the refining method and a good's material are `ref`s resolved
  **exactly**, as the stock ops resolve theirs (REQ-XCH-016): a location by starmap `guid`, UEX id,
  exact name or the name the exchange cut its longer name to, a method by its code, exact name or
  cut name (REQ-XCH-026), a material by `bt`, `scGuid`, `uexId` or exact name. Nothing is matched
  fuzzily, because no member reviews a direct write: an unknown reference is
  `UNMATCHED`, one naming several entries `AMBIGUOUS`, a place without a location
  `LOCATION_UNKNOWN`. The location must be a refinery the web's picker offers (REQ-REFINERY-020),
  else `NOT_A_REFINERY`; a good's input material must be `RAW` or manual-raw, else
  `MATERIAL_NOT_RAW`. Two references that name one material alike, such as `{bt}` and
  `{bt, name}`, both resolve to it. A good the order already holds keeps its materials while an op
  leaves its input as it is, even when that input is no longer refinable; only a newly named input
  must be.
- **`create`.** The owning org unit `orgUnit` `{id}` is required and must be one of the member's
  direct memberships, the set `GET /me/org-units` returns (`NOT_A_MEMBER`); the server never picks
  one. The status is `OPEN` or `IN_PROGRESS` (REQ-REFINERY-022); the order carries the client as its
  creator (REQ-REFINERY-027). At least one good is required (`GOODS_REQUIRED`), as the web's form
  requires one; `expenses`, `otherExpenses` and `oreSales` are optional.
- **Timer.** `endsAt` is written, `durationMinutes` (0 to 525600, one year) is optional: the
  server stores `startedAt = endsAt − durationMinutes`; without a duration `durationMinutes` is the
  rest from the time of the write until `endsAt`, rounded up to whole minutes, and `startedAt`
  follows from it, so the stored end stays `endsAt`. `endsAt` is taken to the microsecond the
  database keeps, so a resent end is `unchanged`. A create without `endsAt` starts at the write
  without a duration, as in the web. A changed start re-arms the ready notice as a web edit does
  (REQ-REFINERY-023).
- **`update`.** Partial: it carries only the fields it changes — location, method, timer, status,
  `expenses`, `otherExpenses`, `oreSales` — and leaves every absent field as it is. The status is
  `OPEN` or `IN_PROGRESS`; `COMPLETED` comes only from a pickup and `CANCELED` only from a cancel or
  delete. A stored order's status is locked (`ORDER_STORED`, REQ-REFINERY-022). The mission link and
  the owning unit stay web-only.
- **Goods ops.** `good-add` adds one row and returns its id; `good-update` and `good-remove` name a
  row by its existing id, and a row of another order is `GOOD_UNKNOWN`. A `good-remove` of the
  order's last good is `GOODS_REQUIRED`. A good stored without its materials is neither served nor
  removed by a goods op; a quantity or quality stored as none reads as 0.
- **Input amount.** A good's `inputQuantity` is required and at least 0; `0` marks an input amount
  the client does not know, as the web's empty input does (REQ-REFINERY-025). `outputQuantity` is
  at least 1. The published contract states both.
- **Section counters.** An op echoes the counter of each section it touches (REQ-REFINERY-029):
  `gameData` for the location, method, timer, status, the goods ops, `pickup` and `cancel`;
  `finances` for `expenses`, `otherExpenses` and `oreSales`; both for `delete`. A stale counter is
  `VERSION_CONFLICT` for that op only. Within one set the expected counter is what the earlier ops
  left: every applied op that touches a section raises its counter by one.
- **Follow-on refusals.** Once an op on an order is refused, every later op on the same order in
  the set is refused `PRECEDING_OP_REJECTED`.
- **Result.** An applied op but a `delete` answers the order id, the ids of the goods rows it
  created and the new section counters, so a client writes on without reading the feed first; a
  `create` lists its new goods rows in the order of its `goods`. An applied `delete` is counted in
  `applied` and has no entry, since its order is gone; a set whose only applied ops are deletes has
  no `orders`, and only `dryRun` tells a dry run.
- **Refusal reasons**, per op in the change result: `UNMATCHED`, `AMBIGUOUS`, `LOCATION_UNKNOWN`,
  `NOT_A_REFINERY`, `MATERIAL_NOT_RAW`, `NOT_A_MEMBER`, `ORDER_UNKNOWN`, `GOOD_UNKNOWN`,
  `GOODS_REQUIRED`, `ALREADY_EXISTS`, `VERSION_CONFLICT`, `PRECEDING_OP_REJECTED`, `ORDER_STORED`,
  and those of REQ-XCH-053 and REQ-XCH-055. Each is additive within `v1` (REQ-XCH-026) and listed
  in `docs/exchange/errors.md`.

**Acceptance**

- [x] A create with a client key, an update of the timer and a goods add in one set apply in order;
  the result carries the order id, the new row id and the counters; the order carries the client as
  its creator. *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] A second create with the same key is `ALREADY_EXISTS` naming the existing order; another
  client's key and another owner's order are `ORDER_UNKNOWN`.
  *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] An unknown reference is refused, a location that is not an offered refinery is
  `NOT_A_REFINERY`, a refined input material `MATERIAL_NOT_RAW`, a unit the member is not a direct
  member of `NOT_A_MEMBER`. *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] An update after a web edit of the other section applies; after a web edit of its own section
  it is `VERSION_CONFLICT`, and every later op on that order in the set is `PRECEDING_OP_REJECTED`.
  *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] `dryRun` decides every op and writes nothing; the set counts once against the quota.
  *`ExchangeRefineryOrderWriteControllerTest`, `ExchangeRefineryOrderRouteTest`.*
- [x] A `dryRun` answers a cancel then a pickup, a second cancel and a second pickup as the real run
  does, and checks a pickup's store lines against the goods a create earlier in the set gives the
  order. *`ExchangeRefineryOrderWriteControllerTest`, `ExchangeRefineryStoreControllerTest`.*
- [x] A key a create takes over after a delete still names the deleted order's tombstone, and
  addresses the new order. *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] Two references that name one material alike resolve, and a create lists its new goods rows in
  the order of its goods. *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] A create without goods and a removal of an order's last good are `GOODS_REQUIRED`.
  *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] A good with `inputQuantity: 0` is written and read back as 0; a yield of 0 is `400`.
  *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] A set never locks another member's order; a create waits for a concurrent create under its
  key and then answers `ALREADY_EXISTS` with that order's id; a second create under a refused
  create's key is `PRECEDING_OP_REJECTED`. *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] A field an op's kind does not use changes nothing; a run longer than a year is `400`; a resent
  end beyond the microsecond is `unchanged`; a held good whose input is no longer refinable stays
  writable in the dry run and the real run alike; a good stored without its yield, quality or output
  breaks neither the feed nor a write. *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] An undeclared field of an op's kind is reported `UNKNOWN_FIELD` and not relayed.
  *`ExchangeSchemasTest`.*

The result lists each applied op but a `delete` in `orders` (index, `opId`, order id, created goods
row ids, counters) and names the existing order of an `ALREADY_EXISTS` refusal in its `results`
item's `id`; both are additive fields of `change-result.schema.json`. Each applied write publishes, after the
commit, into the `refinery` room (section `queue`) and the order's `refinery-order` room (section
`order`; also `store` when a pickup booked the yield, and `deleted` when a delete or an undo removed
the order) (REQ-XCH-030).

**Enforced by:** `ExchangeRefineryOrderWriteControllerTest`, `ExchangeRefineryOrderRouteTest`,
`ExchangeWireContractTest`, `ExchangeGoldenAnswerTest` · **Code:**
``ExchangeRefineryOrderWriteService`, `ExchangeRefineryOrderRun`, `ExchangeRefineryOrderState`,
`ExchangeRefineryOrderReferences`, `RefineryExchangeWriter`/`RefineryExchangeWrites`,
`ExchangeChangeSetController` (gateway), `V370`, `V374` · **Status:** implemented
for `create`, `update` and the goods ops — #3168, `cancel` and `delete` — #3169, and `pickup`
without store lines — #3170

### REQ-XCH-053 — A pickup closes an order and books stock only with store lines

A `pickup` op reports that the member collected an order's yield in the game. It sets the status
`COMPLETED` with `pickedUpAt` and the reporting client (REQ-REFINERY-028), and echoes `gameData`.

- **Precondition.** An `OPEN` or `IN_PROGRESS` order is closed, also before its `endsAt`, because
  the game is the truth and `endsAt` is only derived. A pickup without store lines of an order
  already `COMPLETED`, stored or not, is `unchanged`. A `CANCELED` order is refused
  `ORDER_CANCELED`. Store lines on an order that is `COMPLETED` or stored are `ORDER_STORED`: its
  yield counts as handled, as the web's store refuses a completed order.
- **Retries.** The status decides before the counter, for a `pickup` as for a `cancel`
  (REQ-XCH-055): a pickup resent with the counter it first echoed answers as the first one left the
  order — `unchanged` without lines, `ORDER_STORED` with them.
- **Without store lines** nothing is booked, for a client whose own stock sync books the goods. The
  order's status stays editable in the web as for an order completed without a store, and the web
  may store it later; a double booking beside the client's stock sync is the member's accepted risk.
- **With store lines** the op carries the lines of the web's store dialog — material, location,
  quality, amount, receiving member, personal, job order, org unit, note — and the server stores the
  order exactly as the web does (`RefineryOrderStoreService`), so REQ-REFINERY-022 applies in full:
  `storedAt` is set, each line books an inventory row with its
  `INVENTORY_RECEIVED_FROM_REFINERY` event, the amounts of the lines booked onto one good are
  summed into that good's yield, and the order is stored exactly once. A dry run writes the same
  yields into the goods it decides the later ops against. **All or nothing**: when one line is
  refused, the whole op is refused with that line's reason and nothing changes.
- **Rules of a line.** Its material must be an output material of one of the order's goods
  (`MATERIAL_NOT_AN_OUTPUT`), named by an `item-ref` that resolves exactly (`UNMATCHED`,
  `AMBIGUOUS`); its `quantity` in the material's own unit (`UNIT_MISMATCH`; one that rounds to zero
  is `400`); its location one the Lager offers (`LOCATION_UNKNOWN`); its receiver, absent for the
  member, named by a `ref` of the receivers read (REQ-XCH-054) and allowed by REQ-SEC-039's
  exchange rule (`RECEIVER_UNKNOWN`); its org unit a direct membership of the receiver or a unit in which the
  member may book for others (`ORG_UNIT_NOT_ALLOWED`); its job order active, visible to the member
  and requiring the line's material (`JOB_ORDER_INVALID`, one answer for all three, so a refusal
  reveals no foreign order). A receiver with several memberships needs the unit named: an exchange
  request has no active-context pin. A receiver without a membership takes no unit. A line that is
  `personal` takes no job order (the schema refuses it, REQ-INV-035). An order already stored is
  `ORDER_STORED`.
- **Scope.** A change set that holds a `pickup` with store lines while the client lacks
  `exchange.refinery.store` is refused as a whole with `403 SCOPE_MISSING`, before any op runs. A
  pickup without lines needs only `exchange.refinery.write`. A set the mass-change guard held is
  checked again when the member previews or confirms it: `403 SCOPE_MISSING` when the client lost
  `exchange.refinery.store` since, and its lines are decided under the member's reduced exchange
  authorities, without the browser session's roles or active-context pin (REQ-XCH-021).
- **Notices.** A pickup suppresses the ready notice without more, because REQ-REFINERY-023 selects
  only `OPEN` and `IN_PROGRESS` orders without `storedAt`.

**Acceptance**

- [x] A pickup without lines closes a running order before its end, books nothing and leaves the
  status editable in the web; the web shows „Abgeholt" with the client.
  *`ExchangeRefineryOrderWriteControllerTest`, `RefineryProgressTest`.*
- [x] A pickup of a completed order is `unchanged`; of a cancelled one `ORDER_CANCELED`.
  *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] A pickup with lines stores as the web's store does and locks the order through `storedAt`; one
  refused line refuses the op and books nothing. *`ExchangeRefineryStoreControllerTest`.*
- [x] A line whose material is no output, whose receiver or unit the rule refuses, or whose job
  order is unknown, invisible or does not need the material, is refused with its reason.
  *`ExchangeRefineryStoreControllerTest`.*
- [x] A set with store lines and without `exchange.refinery.store` is `403` and writes nothing,
  also when the member confirms it after the guard held it.
  *`ExchangeRefineryStoreControllerTest`, `ExchangeRefineryOrderWriteControllerTest`.*
- [x] Several lines on one good write their sum into its yield, and a dry run decides the later ops
  on those yields as the real run does; store lines on a completed order are `ORDER_STORED`.
  *`ExchangeRefineryStoreControllerTest`.*
- [x] A held set's job orders are decided as the relay decides them, not under the confirming
  browser session's admin role or pin. *`ExchangeRefineryStoreControllerTest`.*

The lines book through the web's store operation (`RefineryOrderStoreBooking`, shared with
`RefineryOrderStoreService`), so each line is audited `INVENTORY_RECEIVED_FROM_REFINERY`, the order
`REFINERY_ORDER_STORED` under the client with `pickup=true`, and a line onto another member tells
that member (REQ-REFINERY-024). Each stored pickup publishes, after the commit, also into the Lager
room (section `stock`), beside the refinery rooms of REQ-XCH-052.

**Enforced by:** `ExchangeRefineryOrderWriteControllerTest`, `ExchangeRefineryStoreControllerTest`,
`ExchangeRefineryOrderRouteTest` · **Code:** `ExchangeRefineryOrderRun.pickup`,
`ExchangeRefineryStoreLines`, `ExchangeStoreChoices`, `RefineryExchangeWrites.pickUp`,
`RefineryOrderStoreBooking`, `V372` · **Status:** implemented — #3170 (pickup without store lines),
#3171 (store lines)

### REQ-XCH-054 — A client reads the store choices under its own scope

`exchange.refinery.store` grants two reads a client needs to offer the web's store choices, and is
required for every pickup that carries store lines (REQ-XCH-053). Locations come from
`GET /exchange/v1/catalog/locations` and the member's own units from `GET /exchange/v1/me/org-units`
(REQ-XCH-018, -048); both reads keep every acting path literal (REQ-SEC-080). They form a resource
of their own, the store choices, so a later warehouse book-in can reuse them; today
`exchange.refinery.store` is the only scope that grants them.

- **Receivers.** `GET /exchange/v1/me/store-choices/receivers` lists the members the member may
  book onto, decided from the database by REQ-SEC-039's exchange rule: the member themselves, and
  for a member who may book for others, the members that rule admits: the direct members of every
  unit the member is a Logistician of. Each receiver is a client-scoped `ref` (the HMAC pseudonym of
  REQ-XCH-043) with the name the web shows, `self`, and the receiver's direct memberships in the
  shape of `org-unit.schema.json` (`id`, `name`, `shorthand`, `kind`). Members who withhold their
  name (REQ-XCH-044) are left out; the member themselves is always listed, first.
- **Job orders.** `GET /exchange/v1/me/store-choices/job-orders?material=<bt>` lists the active
  job orders the member can see that require the material, as the web's `/orders/lookup` filters
  the store dialog's picker (the job-order gate of REQ-XCH-018 and the tenancy read scope of the
  member's memberships, REQ-ORG-003), with id, `number` and status. A material that names nothing
  answers an empty list. A client may keep the answer for its session.

**Acceptance**

- [x] A plain member's receivers list holds only the member; a member who may book for others also
  gets the members the rule admits, with their direct memberships, and never one who withholds their
  name. *`ExchangeRefineryStoreControllerTest`.*
- [x] The job-order read lists the visible active orders that need the material and none of another
  unit the member cannot see. *`ExchangeRefineryStoreControllerTest`.*
- [x] Without `exchange.refinery.store` both reads are `403 SCOPE_MISSING` at the gateway and the
  backend. *`ExchangeRefineryOrderRouteTest`, `ExchangeRefineryStoreControllerTest`.*

**Enforced by:** `ExchangeRefineryStoreControllerTest`, `ExchangeRefineryOrderRouteTest`,
`ExchangeWireContractTest`, `ExchangeGoldenAnswerTest` · **Code:** `ExchangeStoreChoiceController`,
`ExchangeStoreChoices` · **Status:** implemented — #3171

### REQ-XCH-055 — A client cancels or hard-deletes an order; only a delete counts as a removal

- **`cancel`** sets `CANCELED` through the refinery's own cancel, audited
  `REFINERY_ORDER_CANCELED`; it echoes `gameData`. A cancelled order is `unchanged`, decided before
  the counter, so a cancel resent with the counter it first echoed is `unchanged`, not
  `VERSION_CONFLICT`. A stored order can be cancelled, as in the web.
- **`delete`** removes an own order without `storedAt`, whatever created it: also an order picked up
  without store lines and an order linked to a mission, which then drops out of that mission. It
  echoes `gameData` and `finances`. A stored order is refused `ORDER_STORED`, because it is the
  record behind booked stock; cancelling it stays possible. The order's goods rows go with it;
  booked stock is untouched, since inventory rows carry no reference to the order. The delete is
  audited `REFINERY_ORDER_DELETED` in the Raffinerie trail under the client (REQ-AUDIT-005), with
  the order id, its last status, its location and the number of goods rows — no free text. The feed
  carries the tombstone of REQ-XCH-051.
- **The web** keeps cancel as its only removal; a hard delete exists only through the exchange.
- **Mass-change guard.** Only `delete` counts as a removal (REQ-XCH-021), once per distinct order
  of the member that exists and is not stored; a delete that names no such order counts nothing.
  `cancel` and `good-remove` never count. A set above the guard's rule is held for the member's
  confirmation as for every resource.

- **Within a set** a `cancel` of a cancelled order is `unchanged`, and every op after a
  `delete` of the same order is `ORDER_UNKNOWN`; a `create` may then reuse the deleted
  order's `clientKey`. A held set comes back through `ExchangeMassChangeService` as the
  resource `refinery-orders` and applies without asking the guard again.

**Acceptance**

- [x] A cancel sets `CANCELED` and keeps the order in the feed as a change.
  *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] A delete removes an open, a picked-up and a mission-linked order with its goods, leaves the
  member's stock as it was, is audited `REFINERY_ORDER_DELETED` under the client and leaves a
  tombstone; a stored order is `ORDER_STORED`. *`ExchangeRefineryOrderWriteControllerTest`;
  stock is untouched by construction, since inventory rows carry no reference to the order.*
- [x] A set that deletes more orders than the guard allows is held and applies only after the
  member confirms it; cancels, goods removals and deletes that remove nothing never trip it; a
  cancel resent with its first counter is `unchanged`.
  *`ExchangeRefineryOrderWriteControllerTest`, `ExchangeRefineryOrderRouteTest`.*
- [x] An open detail page of a deleted order locks its forms and shows the notice with the link to
  the list, after the server confirmed the order is gone; a reconnect never locks it and a browser
  cannot publish `deleted`. *`RefineryOrderDetailPatternRenderTest` (the notice),
  `LiveSyncSectionMapParityTest` (the `deleted` section), `RefineryOrderPresenceControllerTest`,
  `LiveSyncWebSocketHandlerTest` (the server-only section), `krt-live-sync.test.mjs` (signal
  sections).*

**Enforced by:** `ExchangeRefineryOrderWriteControllerTest`, `ExchangeRefineryOrderRouteTest`,
`RefineryOrderDetailPatternRenderTest` · **Code:** `ExchangeRefineryOrderWriteService`,
`RefineryExchangeWriter`/`RefineryExchangeWrites`, `ExchangeMassChangeService`, `V371` ·
**Status:** implemented — #3169

### REQ-XCH-056 — Refinery-order writes are journaled and undone by section

Every applied op is journaled (REQ-XCH-022) under its own `ExchangeJournalAction` with a typed
refinery journal state (ADR-0285): the fields a client writes — location, method, timer, status,
`expenses`, `otherExpenses`, `oreSales` —, the goods with their ids and both section counters,
before and after; a `delete` adds what the order held beyond them — the client marker, the unit,
the mission link, the creation time and the pickup and ready-notice markers. The
`clientKey` stays in `exchange_refinery_order_link`, which keeps it after the order is gone. The
journal actions are `REFINERY_CREATE`, `REFINERY_UPDATE`, `REFINERY_GOOD_ADD`,
`REFINERY_GOOD_UPDATE` and `REFINERY_GOOD_REMOVE` (`V370`), `REFINERY_CANCEL` and
`REFINERY_DELETE` (`V371`), and `REFINERY_PICKUP` (`V372`); a delete is journaled as a removal for
the guard. Writes of one change set share their
transaction and time, so the undo orders an order's writes by its counters, which every write
raises; a `REFINERY_DELETE` entry is always the order's last write, wherever the journal lists it.
A section's restore is guarded by its counter: from the client's first write to the section on,
every later write of the client must find the section as the client's previous write left it, and
the order (or, for a delete, the deleted order) must still show the counter the client's last write
left; otherwise the order is skipped `CHANGED_AFTERWARDS`, so the undo never reverts a write made
in the web or by another client in between. Each touched section goes back to its state before the
client's first write to that section. The member's undo and the admin's bulk undo (REQ-XCH-034)
restore it as follows:

- **`delete`** — the order is recreated under its old id, its goods under their old ids, with its
  `clientKey`, client marker and every field; the mission link only while that mission still
  exists, the owning unit only while it is one of the member's stampable units (REQ-ORG-004).
  Otherwise the order is recreated without an owning unit. Both
  counters come back one above the deleted order's, so a client's stale echo is refused. Sections
  the client's earlier writes in the span touched go back under the counter check above, also when
  those writes are in the delete's own change set; an order the client also created in the span
  stays gone. When the restored run differs from the deleted one, the ready marker is cleared, so
  the restored run is announced (REQ-REFINERY-023). The key names the order again: a link a later
  create of the key left on an order that is gone, or that this undo removes, is retired. The feed
  shows it again under the same key. The restore is audited `REFINERY_ORDER_RESTORED`; the undo
  itself stays `EXCHANGE_CHANGES_UNDONE`.
- **`create`** — the order is removed with its goods, audited `REFINERY_ORDER_DELETED`, while
  neither section counter moved since; otherwise it is skipped `CHANGED_AFTERWARDS`. Its key is
  retired and goes back to the latest earlier order of that key that still exists. The feed carries
  a tombstone with the `clientKey` for the creating client.
- **`update`, goods ops and `cancel`** — the sections the client's writes touched go back, goods
  rows under their old ids, under the counter check above. A section the client did not touch is
  left as it is, and a location the restore would not change is not written again, so an order whose
  station has lost its refinery since is still restored. The undo of a cancel sets the status back
  also on a stored order, since the cancel changed it there too.
- **`pickup`** — without store lines the status goes back and `pickedUpAt` is cleared, under the
  same counter check; with store lines it is skipped `STOCK_BOOKED`, because the booked stock is the
  member's to take back in the Lager.

An order no longer the member's, or whose restore names a location, method or material that is
gone or may no longer be written (an earlier location that is no offered refinery any more, a
material that may not be refined), is skipped `GONE`; the rest of the undo goes on.

A key's link outlives its order for the tombstone and the undo: the nightly
`exchange_change_retention` run deletes a link whose order is gone once no journal entry and no
change-feed entry refers to that order any more (owner decision 2026-11-09). On an account merge
(REQ-SEC-045), of two live links of one key the one whose order still exists is kept; retired
links move.

**Acceptance**

- [x] An undo recreates a deleted order under its old ids with its client key and marker, and the
  feed shows it again; it is audited `REFINERY_ORDER_RESTORED`. An undo of a cancel reopens the
  order. *`ExchangeRefineryOrderWriteControllerTest`
  (`anUndoRecreatesADeletedOrderUnderItsIdsWithItsKeyMarkerAndMission`,
  `aCancelSetsCanceledAsAChangeIsUnchangedTheSecondTimeAndIsUndoneBySection`).*
- [x] An undo recreates orders that one change set updated, cancelled or added a good to and then
  deleted, whatever order the journal lists the writes in.
  *`ExchangeRefineryOrderWriteControllerTest`
  (`anUndoRecreatesOrdersTheSameSetWroteAndThenDeletedWhereverTheJournalListsTheDelete`).*
- [x] An undo removes an unchanged create and skips one changed in the web; it brings a removed
  good back under its id and rolls back the finances of the same order.
  *`ExchangeRefineryOrderWriteControllerTest`
  (`anUndoRemovesAnUnchangedCreateAndRollsBackAGoodsOpButSkipsAnOrderChangedInTheWeb`,
  `anUndoOfAGoodRemovalBringsTheRowBackUnderItsIdAndRestoresTheFinances`).*
- [x] An undo skips `CHANGED_AFTERWARDS` an order whose section the web wrote between two of the
  client's writes, before the client's first write to that section.
  *`ExchangeRefineryOrderWriteControllerTest`
  (`anUndoSkipsAnOrderWhoseGameDataTheWebMovedBetweenTwoOfTheClientsWrites`,
  `anUndoSkipsAnOrderWhoseFinancesTheWebChangedBeforeTheClientsFirstFinancesWrite`).*
- [x] An undo sets back the run of an order whose station lost its refinery, keeping its location,
  together with the member's other orders. *`ExchangeRefineryOrderWriteControllerTest`
  (`anUndoSetsBackTheRunOfAnOrderWhoseStationLostItsRefineryAndKeepsItsLocation`).*
- [x] An undo of a delete and of the create that took its key over gives the key back to the
  recreated order; an undo of a delete that restores an earlier run clears the ready marker.
  *`ExchangeRefineryOrderWriteControllerTest`
  (`anUndoOfADeleteAndOfACreateThatTookItsKeyOverGivesTheKeyBackToTheDeletedOrder`,
  `anUndoOfADeleteThatRestoresAnEarlierRunClearsTheReadyMarker`).*
- [x] An undo of a pickup without lines reopens the order and clears `pickedUpAt`.
  *`ExchangeRefineryOrderWriteControllerTest`.*
- [x] An undo of a pickup with lines is skipped `STOCK_BOOKED`. *`ExchangeRefineryStoreControllerTest`.*
- [x] The retention deletes the key of a gone order only once nothing refers to it; a merge keeps
  the moving order's key where the kept account's key names a gone order.
  *`ExchangeRefineryOrderWriteControllerTest`
  (`theRetentionDeletesTheKeyOfAGoneOrderOnlyOnceNothingRefersToTheOrder`),
  `UserAccountMergeEndStateTest`.*

The journal state records whether the order is stored (`stored`), so the undo tells a pickup that
booked stock from one that did not; `V373` admits `STOCK_BOOKED` as a skip reason of the admin's
bulk undo. `ExchangeRefineryOrderStateTest` pins the journal state's JSON shape.

**Enforced by:** `ExchangeRefineryOrderWriteControllerTest`, `ExchangeRefineryStoreControllerTest`,
`UserAccountMergeEndStateTest`, `ExchangeRefineryOrderStateTest` · **Code:**
`ExchangeRefineryOrderJournal`, `ExchangeRefineryOrderKeys`, `ExchangeUndoService`,
`ExchangeUserReassignment`, `ExchangeChangeRetentionTask`, `V370`, `V371`, `V372`, `V373` ·
**Status:** implemented — #3168 (journal, undo of create, update and goods ops), #3169 (undo of
cancel and delete), #3170 (undo of a pickup without store lines), #3171 (undo of a pickup with
store lines)

### REQ-XCH-057 — The member's own client reads and writes a ship's coarse origin

Every ship of `GET /exchange/v1/me/ships` carries `origin`: `PLEDGE`, `IN_GAME` or `UNKNOWN`, the
ship origin of REQ-HANGAR-017 as the ship reads it. A ship locked to `PLEDGE` — one from a hangar
file import or with a pledge id — always reads `PLEDGE`, whatever was chosen before. The narrow
exception to "purchase data is never sent" (REQ-XCH-017) is this one value: a pledge id, a purchase
date or a price never leaves the Basetool (ADR-0386, which narrows ADR-0295).

- **Write.** An `upsert` may send `origin`. Leaving it out keeps the stored origin, and a create
  without it stores `UNKNOWN` (#3250); for a concept type, and a retype to one, it stores `PLEDGE`
  (REQ-XCH-017). A change of the origin goes through the Hangar's own update,
  is part of the ship's `version` like a web edit, and is audited as `HANGAR_SHIP_UPDATED` with the
  field name `origin` and the client, never the value (REQ-HANGAR-004).
- **Lock.** On a locked ship another value than `PLEDGE` rejects that op with `ORIGIN_LOCKED`; the
  rest of the batch still applies. `PLEDGE` changes nothing. `IN_GAME` or `UNKNOWN` for a ship of a
  concept type is `ORIGIN_SET_BY_TYPE` instead, also on a locked ship: the type rule's reason wins.
- **Feed.** The lock is written outside the ship's `version` (ADR-0295), but the import's write
  brings the ship into the feed, so a client learns the new `PLEDGE` without a new snapshot.
  `V418` writes every ship once, so each ship is in the feed again with its origin. A ship of a
  concept type reads `PLEDGE`, and its `typeStatus` says so (REQ-XCH-017).
- **Journal and undo.** The ship journal state records the origin (REQ-XCH-022); an undo restores
  it, except on a ship an import locked since, and an older state without it keeps the stored one.
  A ship restored with a concept type reads `PLEDGE` whatever the state recorded.
- **Scope.** No new scope: `exchange.hangar.read` reads it and `exchange.hangar.write` writes it.
  Additive in `v1` (REQ-XCH-026), with one dated entry in the Exchange changelog.

**Acceptance**

- [x] The snapshot and the feed carry `origin`; a locked ship reads `PLEDGE` and comes into the
  feed when an import locks it, without a new `version`. *`ExchangeShipControllerTest`.*
- [x] A create takes the sent origin or `UNKNOWN`; an origin change moves the `version`, and an
  update without `origin` keeps it. *`ExchangeShipWriteControllerTest`.*
- [x] A locked ship rejects another origin with `ORIGIN_LOCKED` and takes `PLEDGE` as no change.
  *`ExchangeShipWriteControllerTest`.*
- [x] The journal state records the origin; an undo restores it except on a ship locked since.
  *`ExchangeJournalStateTest`.*
- [x] `origin` is published in `ship.schema.json` and the ship `upsert` of
  `change-set.schema.json`, with its field class. *`ExchangeFieldRatchetTest`,
  `ExchangeSchemasTest`.*

**Enforced by:** `ExchangeShipControllerTest`, `ExchangeShipWriteControllerTest`,
`ExchangeJournalStateTest`, `ExchangeFieldRatchetTest` · **Code:** `ExchangeShipFeedService`,
`ExchangeShipWriteService`, `ExchangeShipJournal`, `ShipRepository#EXCHANGE_SHIPS`,
`ship.schema.json`, `change-set.schema.json`, `V418__add_ship_origin.sql` · **Docs:**
[`docs/exchange/resources/ships.md`](../exchange/resources/ships.md) · **Issues:** #3329 (epic
#3328), decisions #3250 and #3255

### REQ-XCH-058 — A client reads the member's loaners as a feed of their own

`GET /exchange/v1/me/loaners` answers the member's loaners (REQ-HANGAR-035): without `cursor` a
snapshot, with one the changes since it, with the same cursor, `limit`, paging and tombstones as
the ships (REQ-XCH-013, REQ-XCH-017). Only the member's own loaners; a loaner is never in the ship
feed (REQ-XCH-017).

- **Entry.** `loanerId` (the loaner row's id), `version`, `shipType` `{bt, name}` (always a
  flight-ready game type), `grantedBy` `[{bt, name}]`, `location` (when set), `fitted`, `orgUnit`
  (when set) with `orgUnitVersion`, and `hidden`. `grantedBy` holds the distinct types of the
  member's own ships that grant the loaner, sorted by name, never a ship id or a ship's name. No
  name, insurance, origin or purchase data; the Exchange `origin` enum gains no `LOANER`
  (ADR-0386 unchanged).
- **Hidden loaners** are served with `hidden: true`, as the own hangar shows them behind its
  switch (REQ-HANGAR-044).
- **Change log.** The loaners have a change-log resource of their own, `LOANER`
  ([`data-persistence.md`](data-persistence.md)):
  - the ship trigger logs a loaner row under `LOANER` and an own ship under `SHIP`;
  - a rename or a new shorthand of the loaner's unit and a change of its location's `name`, `uex`
    or `guid` log it, as for a ship;
  - setting, clearing or moving a hide mark logs the member's loaner of that type when one is held.
- **`grantedBy` is never stale.** The reconciler keeps each loaner's granting types on its row
  and, after every trigger (REQ-HANGAR-036), rewrites the ones that changed, which logs the loaner.
  The rewrite moves no `version`.
- **Tombstones.** A loaner that stops being held is a tombstone whose `key` is its `loanerId`; one
  that returns is a new entry with a new `loanerId`. An account merge moving a loaner gives the
  source a tombstone and the target an entry (REQ-HANGAR-041); a ship-type merge carrying a loaner
  over brings it with the survivor's `shipType`.
- **Scope.** `exchange.hangar.read`, no new capability; its label reads „Schiffe und Loaner im
  Hangar lesen" / "Read the ships and loaners in the hangar". Existing consents keep covering it:
  the loaners reveal nothing beyond the concept ships the ship feed already carries. Every page
  served counts on `basetool_exchange_hangar_reads_total{route="loaners"}`; reads are not audited.
- **Compatibility.** Additive in `v1` (REQ-XCH-026): a new route, with one dated entry in the
  Exchange changelog.

**Acceptance**

- [x] The snapshot carries the member's loaners in the contract shape, hidden ones with their
  mark, and never another member's; it pages by loaner and ends at the feed.
  *`ExchangeLoanerControllerTest`.*
- [x] The feed answers an edited loaner, a tombstone keyed by its `loanerId` for one no longer held
  and a new entry for one that returns; a rename of its place or unit and a hide or show bring it
  in; a move to another account is a tombstone for one and an entry for the other; a ship-type
  merge brings the survivor's type. *`ExchangeLoanerControllerTest`.*
- [x] Loaners stay out of the ship feed and ships out of the loaner feed.
  *`ExchangeLoanerControllerTest`.*
- [x] A new loaner keeps its granting types; a ship write, a mapping edit, an account merge and a
  ship-type merge that change them rewrite them and log only that loaner.
  *`LoanerReconcileIntegrationTest`, `LoanerAccountMergeIntegrationTest`,
  `ShipTypeMergeLoanersIntegrationTest`.*
- [x] The gateway relays the page with its cursor, needs `exchange.hangar.read` and answers `502`
  for a loaner its schema does not allow. *`ExchangeLoanerRouteTest`, `ExchangeGoldenAnswerTest`.*
- [x] A read counts against the member's per-minute bucket (REQ-XCH-023): past it the gateway
  answers `429 RATE_LIMITED` with `Retry-After` without relaying. *`ExchangeLimitFilterTest`.*
- [x] Every page served counts on `basetool_exchange_hangar_reads_total{route="loaners"}`.
  *`ExchangeLoanerControllerTest`.*

**Enforced by:** `ExchangeLoanerControllerTest`, `LoanerReconcileIntegrationTest`,
`LoanerAccountMergeIntegrationTest`, `ShipTypeMergeLoanersIntegrationTest`,
`ExchangeChangeFeedTriggerIntegrationTest`, `ExchangeLoanerRouteTest`, `ExchangeLimitFilterTest`,
`ExchangeFieldRatchetTest`
· **Code:** `ExchangeLoanerFeedService`, `ExchangeLoanerController`,
`LoanerExchangeRepository`, `LoanerPlanner`, `LoanerHoldings`, `loaner.schema.json`,
`V469__exchange_loaner_feed.sql` · **Docs:**
[`docs/exchange/resources/loaners.md`](../exchange/resources/loaners.md) · **Issues:** #3726,
decisions #3678, #3681 and #3684

### REQ-XCH-059 — A client reads the loaner matrix

`GET /exchange/v1/loaner-matrix` answers the loaner matrix the Basetool applies
([`hangar-loaner-matrix.md`](hangar-loaner-matrix.md), REQ-HANGAR-032), the same for every member:
no member data and no paging. It holds two lists of the same shape.

- **`items`** are the effective pairs (REQ-HANGAR-038), exactly what a member sees in the loaner
  column of `/ship-data` (REQ-ADMIN-001): the applied revision's pairs without those set to *Do not
  grant*, plus those set to *Grant*, under the grant rule (REQ-HANGAR-034). No source per pair, no
  resting or switched-off pair, no row of a flight-ready ship and no raw article text. Hidden
  types are in it, since hiding governs only the pickers. The route reads the effective pairs of
  every concept ship through `LoanerGrants`, as the reconciler reads them.
- **`possibleLoaners`** are every resolved pair of the applied revision as the Fleetview import
  reads it (`PossibleLoanerTypes`, REQ-HANGAR-032, REQ-HANGAR-015): rows of flight-ready ships and
  hidden types are in it; the grant rule, resting mappings and the pair overrides do not apply.
  They serve to recognise loaner entries in third-party exports before writing ships. The member's
  held loaners come only from `GET /exchange/v1/me/loaners` (REQ-XCH-058); the docs say so.
- **Shape.** Each list groups its pairs by granting type, `{shipType: {bt, name}, loaners:
  [{bt, name}]}`; both levels are sorted by name ignoring case, then by `bt`, and a list holds only
  types with at least one pair. `loaner-matrix.schema.json` sets `maxItems` 1000 on both levels.
  Names are cut to the 200 characters `item-ref` allows (REQ-XCH-026). Both lists are empty before
  the first applied revision. The entries carry no `typeStatus`: a client looks a type up through
  `catalog/resolve` (REQ-XCH-012).
- **No stamp, no `ETag`.** Neither the article's "Last Updated" date nor an `updatedAt`: an
  administrator's correction changes the matrix between two article revisions, so a stamp would
  claim a source and a freshness it does not have. The docs say the matrix changes rarely and one
  read per session is enough; the per-minute buckets of REQ-XCH-023 bound polling.
- **Scope.** `exchange.hangar.read` only; a token without it is `403 SCOPE_MISSING`. The path sits
  beside `me/` and `catalog/`: not under `me/`, which holds the member's own data, and not under
  `catalog/`, whose routes serve the catalogue domains. Every read counts on
  `basetool_exchange_hangar_reads_total{route="loaner_matrix"}`; reads are not audited.
- **Compatibility.** Additive in `v1` (REQ-XCH-026): a new route and the schema `loaner-matrix`,
  with one dated entry in the Exchange changelog. ADR-0386 is unchanged.

**Acceptance**

- [x] `items` holds the effective pairs: a pair set to *Do not grant* leaves it, one set to *Grant*
  joins it, a resting pair and a flight-ready ship's row grant nothing, and hidden types are in it;
  `possibleLoaners` holds every resolved pair, the flight-ready row and the resting pair included,
  with no override applied. *`ExchangeLoanerMatrixControllerTest`.*
- [x] Both levels are sorted by name ignoring case, names are cut to 200 characters, both lists are
  empty before the first applied revision, and the answer matches `loaner-matrix.schema.json` and
  carries no `ETag`. *`ExchangeLoanerMatrixControllerTest`.*
- [x] The backend refuses a relay without `exchange.hangar.read`; the gateway answers
  `403 SCOPE_MISSING` without relaying, and `502` for a list above `maxItems` or a pair with an
  undeclared field. *`ExchangeLoanerMatrixControllerTest`, `ExchangeLoanerMatrixRouteTest`.*
- [x] On the sandbox seed, `items` holds the concept type's pair and `possibleLoaners` the Sandbox
  Hauler row as well; lifting the concept mark empties `items` only. *`SandboxSeedLoanerTest`.*
- [x] Every read counts on `basetool_exchange_hangar_reads_total{route="loaner_matrix"}`.
  *`ExchangeLoanerMatrixControllerTest`.*

**Enforced by:** `ExchangeLoanerMatrixControllerTest`, `ExchangeLoanerMatrixRouteTest`,
`SandboxSeedLoanerTest`, `ExchangeGoldenAnswerTest`, `ExchangeFieldRatchetTest` · **Code:**
`ExchangeLoanerMatrixService`, `ExchangeLoanerMatrixController` (backend and gateway),
`AppliedLoanerMatrix`, `loaner-matrix.schema.json` · **Docs:**
[`docs/exchange/resources/loaners.md`](../exchange/resources/loaners.md) · **Issues:** #3728,
decisions #3680, #3683 and #3684

### REQ-XCH-060 — A client changes the member's loaners in a change set of their own

`POST /exchange/v1/me/loaners/changes` changes the member's loaners (REQ-HANGAR-042,
REQ-HANGAR-044) with an `Idempotency-Key`, 1 to 500 ops and `dryRun`, decided in order in one
transaction through the same runner as the other change sets (`ExchangeChangeSetRunner`); a batch
changes a loaner only once, a later op on it is `rejected / VERSION_CONFLICT`. No op creates,
retypes or removes a loaner: the member holds them by the grant rule alone (REQ-HANGAR-034).

- **Ops.** `loanerId` is the only key; the loaner entry carries no `externalId` and there are no
  links.
  - `update` carries the loaner's `version` and optionally `location`, `fitted`, `orgUnit` and
    `orgUnitVersion`. `location` is written as sent (absent clears it), `fitted` is kept when
    absent, and the unit changes as for a ship (REQ-XCH-017): absent keeps it, a change needs
    `orgUnitVersion` and goes through the Hangar's unit change, which does not move `version`. An
    update that changes nothing is `unchanged`. It writes through the Hangar's loaner edit
    (`LoanerCommands#updateLoaner`), audited `HANGAR_SHIP_UPDATED` / `HANGAR_SHIP_ORG_UNIT_CHANGED`
    with `loaner=true` and the client.
  - `hide` and `show` set or clear the member's hide mark of the loaner's type, `unchanged` when it
    already is so; they carry no `version`, since the mark lies outside the row's version. They
    write through the Hangar's hide marks (`LoanerCommands#setLoanerHidden`), audited
    `HANGAR_LOANER_VISIBILITY_CHANGED` with the client. Hiding an assigned loaner releases its
    mission units with the gap notice (`LOANER_HIDDEN`, REQ-HANGAR-006), counted in the result's
    `detachedFromMissions`; a `dryRun` reports 0.
- **Reasons.** A `loanerId` the member never held, another member's, or no id at all is
  `unmatched / UNMATCHED`, and its row is never locked. One the member no longer holds (a
  tombstone in the member's loaner feed) is `rejected / REMOVED_ELSEWHERE`, naming the patch change
  when one ended it (REQ-PATCH-053), with no `override`. An id of one of the member's own ships is
  `rejected / IS_SHIP`. As for a ship: `VERSION_CONFLICT` (naming the patch change behind the
  loaner's last change, REQ-PATCH-054), `LOCATION_UNKNOWN`, `ORG_UNIT_NOT_ALLOWED` and
  `ORG_UNIT_VERSION_CONFLICT`. The relocation lock holds a loaner from before the open phase's live
  time as it holds a ship (REQ-PATCH-023): an `update` of such a loaner refuses the whole change set
  with `409 RELOCATION_PENDING`.
- **Locks.** The plan takes the member's loaner locks first (REQ-HANGAR-036,
  `ShipCommands#lockLoaners`), since a hide or a show moves the member's marks, then the
  member's loaners the ops name, in ascending id order (`ExchangeNamedLoanerLocks`), and before the
  first op is applied the mission units of the loaners it hides. Loaner locks that stay busy past
  the 1.5 s bound refuse the whole set with `409 HANGAR_LOANERS_BUSY`, as they do a ship change set.
- **Journal and undo.** The journaled resource `LOANER` (REQ-XCH-022, ADR-0285) with one journal
  class, `ExchangeLoanerJournal`, kept 90 days and undone from „Verbundene Anwendungen" and by the
  administrator's bulk undo (REQ-XCH-034). A `hide` is journaled as a removal. The undo judges a
  loaner changed afterwards by the fields it restores (location, fitted mark, unit, hide mark), so
  a rewrite of the loaner's granting types alone does not block it (REQ-XCH-022).
- **Mass-change guard.** A `hide` counts as a removal against the member's shown loaners
  (`ShipRepository#countShownLoanersOf`); an `update` and a `show` never count. A held-back batch is
  staged under the resource `loaners` and confirmed by the member like a ship batch (REQ-XCH-021);
  its preview and confirmation name the loaner types the batch hides, in name order
  (`hiddenLoaners`).
- **Scope.** `exchange.hangar.write`, no new capability; its label reads „Schiffe und Loaner im
  Hangar ändern" / "Change the ships and loaners in the hangar", on the consent page as well.
  Existing consents keep covering it: a loaner write can do less than a ship write already may.
  Rate limits, quotas and the Redis budget hold as for every exchange write (REQ-XCH-023); a set
  counts once against the daily write quota. The member's hangar pages refresh live (REQ-XCH-030).
- **Monitoring.** The write, undo, removal and mass-change metrics carry `resource="loaner"`
  (REQ-XCH-028); the Exchange dashboard's writes by resource show it.
- **Compatibility.** Additive in `v1` (REQ-XCH-026): a new route and the reason `IS_SHIP`, with
  one dated entry in the Exchange changelog.

**Acceptance**

- [x] An `update` writes the location as sent, keeps an absent fitted mark, moves `version` and is
  audited with `loaner=true`; a unit change moves only the unit counter; an update that changes
  nothing is `unchanged`. *`ExchangeLoanerWriteControllerTest`.*
- [x] A stale `version`, an unknown place, a foreign unit, a stale unit counter and a second op on
  the same loaner reject only their own op; an `update` without `version` is `400`.
  *`ExchangeLoanerWriteControllerTest`.*
- [x] `hide` and `show` set and clear the mark, `unchanged` when it already is so; hiding an
  assigned loaner releases its unit and counts it, a `dryRun` reports 0 and writes nothing.
  *`ExchangeLoanerWriteControllerTest`.*
- [x] An own ship's id is `IS_SHIP`, another member's loaner and an unknown id are `UNMATCHED`, a
  loaner no longer held is `REMOVED_ELSEWHERE`. *`ExchangeLoanerWriteControllerTest`.*
- [x] The guard holds back a batch of hides against the shown loaners, never one of updates; the
  member previews it with the hidden loaner types and confirms it under `loaners`.
  *`ExchangeLoanerWriteControllerTest`, `ExchangeMassChangeControllerTest`.*
- [x] The undo puts a loaner back, skips one changed afterwards and one no longer held; a rewrite
  of its granting types does not block it. *`ExchangeLoanerWriteControllerTest`,
  `ExchangeBulkUndoControllerTest`.*
- [x] A batch naming loaners in descending id order and the member's own bulk change over the same
  loaners both finish. *`ExchangeShipBatchLockOrderTest`.*
- [x] The relocation lock refuses the exchange's edit and unit change of a loaner from before the
  live time; the member on the web may write. *`HomeLocationRelocationIntegrationTest`.*
- [x] The gateway relays the change set to its backend route under `exchange.hangar.write`, refuses
  an `update` without `version` before the relay and stages a held-back batch under `loaners`.
  *`ExchangeChangeRouteTest`, `ExchangeGoldenAnswerTest`.*
- [x] A change set counts against the member's per-minute bucket and, whatever its number of ops,
  once against the daily write quota (REQ-XCH-023): past them the gateway answers
  `429 RATE_LIMITED` or `429 QUOTA_EXCEEDED` with `Retry-After` without relaying.
  *`ExchangeLimitFilterTest`, `ExchangeChangeRouteTest`.*

**Enforced by:** `ExchangeLoanerWriteControllerTest`, `ExchangeMassChangeControllerTest`,
`ExchangeBulkUndoControllerTest`, `HomeLocationRelocationIntegrationTest`, `ExchangeChangeRouteTest`,
`ExchangeLimitFilterTest`, `ExchangeFieldRatchetTest`, `ExchangeResourceTest`,
`ExchangeShipBatchLockOrderTest` · **Code:**
`ExchangeLoanerWriteService`, `ExchangeLoanerJournal`, `ExchangeLoanerController`,
`ExchangeChangeSetController` (gateway),
`LoanerCommands`, `HangarLoanerCommands`, `change-set.schema.json#/$defs/loanerChangeSet`, `V470__exchange_loaner_write.sql` · **Docs:**
[`docs/exchange/resources/loaners.md`](../exchange/resources/loaners.md) · **Issues:** #3727,
decisions #3679, #3681 and #3683

## Threat model

| Threat | Countered by |
| --- | --- |
| Stolen refresh or access token | DPoP binding of both (REQ-XCH-005/-006); tokens only in the platform secret store (REQ-XCH-027) |
| Filling the DPoP `jti` replay cache to lock every client out | one cache per path scope, a per-member cap and a total cap; the nonce is checked first (REQ-XCH-006) |
| Device-code phishing (RFC 8628 §5.4) | the warning on the device page and, with the user code to compare, on the consent page an attacker's `verification_uri_complete` link leads to (ADR-0228); clients showing only the bare `verification_uri`; notification and a highlight of every new connection until the member acknowledges it; 600 s code lifespan (REQ-XCH-005/-027/-032) — countered, not prevented |
| A revoked installation refreshing its way back | persistent `jkt` deny list (REQ-XCH-008) |
| A member who leaves keeping access | departure revocations (REQ-XCH-008) |
| Malicious client update, compromised maintainer account | capability scoping, own-data-only, journal and undo, guard, suspension, and the admin's undo of the client for every member at once; signing recommended (REQ-XCH-002/-009/-021/-022/-034) — accepted residual risk. |
| Compromised admin account (no capability ceiling) | audit area „Verbundene Anwendungen", `ExchangeRegistryChanged` alert, suspension; display names that cannot pose as the Basetool, bounded limits, no first-party client ids (REQ-XCH-003) — accepted risk (ADR-0217) |
| An admin's client running with admin authority | reduced exchange authentication and ArchUnit rule (REQ-XCH-009) |
| Confused deputy on the relay hop; forged `X-Exchange-*` headers | headers honoured only from the gateway identity; explicit relay route list (REQ-XCH-010, REQ-XCH-001) |
| Replay and cross-member idempotency replay | idempotency keyed per client and member, gates before cache (REQ-XCH-020) |
| Enumeration through resolve or account check | resolve returns catalogue data only; account check never returns the handle and is tightly limited (REQ-XCH-012/-031) |
| DoS against Redis (shared with sessions, `noeviction`) or the backend | hard byte budgets, quotas, batch cap, larger Redis (REQ-XCH-023, ADR-0221) |
| Guard evasion by batching, near-zero cuts or overwriting stock updates | window counting rules against each lot's state at window start (REQ-XCH-021) |
| Guard evasion by overwriting ship updates (retyping every ship, clearing names and locations) | counted only when one `upsert` changes both name and type, with no comparison to the window start; journal and undo restore the ships (REQ-XCH-021/-022) — accepted risk (owner decision 2026-09-27) |
| A malicious release changing many members' data at once | journal and each member's own undo, suspension, and the admin's audited undo of the client for every member at once, which suspends it first (REQ-XCH-022/-034); Materialbörse offers and mission units it removed stay reported, not undone (rows below). |
| A single open order recognisable in the org demand feed | withheld unless the member passes the web's job-order gate (`canViewJobOrders`, under the reduced authorities); membership-only scope, catalogue fields only, no requester, title or free text; no low-count suppression, 7-day client cache (REQ-XCH-018) — accepted risk (ADR-0220 and its 2026-09-28 amendment); the per-order details go only to a Logistician of the responsible unit under their own capability (REQ-XCH-047, ADR-0257) |
| Members' names and notes on a third-party program's PC | only for a Logistician of the pool, under `exchange.orgstock.details`, membership-only scope, 7-day client cache; each member can withhold their name; a per-client pseudonym instead of the user id (REQ-XCH-043/-044) — accepted (ADR-0257) |
| A faulty or malicious client release changing other members' shared stock | only a Logistician of the pool, only shared rows of that pool, through the Lager's services with web rules; journal, the writer's and the admin's undo, the guard per writer and pool, audit naming writer and client (REQ-XCH-045/-046) — accepted (ADR-0257) |
| A client learning which of the member's ships were bought with real money | only the coarse `origin`, never a pledge id, date or price; the member's own ships under their own capability and consent (REQ-XCH-057) — accepted (ADR-0386) |
| A client reading other members' ships through a loaner's granting ship | `grantedBy` carries only ship types derived from the member's own hangar, never a ship id or name; the loaner feed is the member's own, under the same capability and consent as the ships (REQ-XCH-058) — accepted |
| A client treating a loaner as an owned purchase | a loaner is never in the ship feed and has a schema of its own with no origin, insurance or purchase data (REQ-XCH-017/-058) |
| Bulk scraping of the loaner matrix, or redistributing RSI's article through it | public data of a few KB, readable only under consent to `exchange.hangar.read` and bounded by the per-minute buckets; no raw article text and no stamp leave the Basetool, only its own type references (REQ-XCH-059) — accepted |
| A client deriving loaners from the matrix and pushing them as ships | the docs point to `GET /exchange/v1/me/loaners` for held loaners and name `possibleLoaners` as pairs the Basetool does not grant; whatever is pushed becomes an own ship the member can see and remove (REQ-XCH-017/-059) — accepted |
| A mirroring client hiding the member's loaners in bulk | a ship op naming a loaner is `IS_LOANER`; a bulk `hide` asks the mass-change guard against the shown loaners; every loaner write is journaled and undoable (REQ-XCH-017/-060) |
| Hiding an assigned loaner to dodge a mission | the unit is released with the gap notice as for a deleted ship, and the hide is audited (REQ-XCH-060, REQ-HANGAR-006) |
| Another member's loaner or a forged loaner id | `UNMATCHED` without locking the row; no op creates, retypes or removes a loaner (REQ-XCH-060) |
| A client learning which units a member belongs to | the member's own direct memberships only, under their own capability and the member's consent; unit names and kinds, no other member, no roles or flags (REQ-XCH-048) — accepted |
| Correlating members across clients | the holder `ref` is an HMAC under a per-client salt that never leaves the backend (REQ-XCH-043) |
| Silent removal of Materialbörse offers by a sync book-out | reported and audited, not undoable — accepted (REQ-XCH-016/-022) |
| A ship removal through the exchange detaching the ship from its mission units, which are org data | reported (`detachedFromMissions`) and audited (`MISSION_UNIT_UPDATED`), not undoable: undo recreates the ship under a new id without its mission units — accepted (REQ-XCH-017/-022) |
| A ship change ends a loaner with loadouts of the member's own | The loadouts and their shares are lost even if undo restores the loaner. The confirmation and undo dialogs warn of the loss. No extra confirmation is required (REQ-LXCH-008) — accepted. |
| A client deletes a loadout selected for a mission | Undo recreates the loadout under a new id. The member must select it again for each mission, independently of the active mark. The confirmation and undo dialogs explain this limitation (REQ-LXCH-008) — accepted. |
| The version gate bypassed by a manipulated client | cooperative by design — accepted (REQ-XCH-024) |
| Data poisoning of org-wide views | outside the org stock's writes (REQ-XCH-045) own rows only, validated through the domain services; a client books in only personal rows, so it can add nothing to an org-wide view, and lowers the member's own shared rows only as far as their reservations allow, journaled and undoable (REQ-XCH-009/-016/-021/-022, ADR-0230) |
| A client booking out shared stock the org counts on | the member's own rows only, as the member may in the web; reserved stock never taken (`STOCK_EARMARKED`); offers lowered and audited; mass-change guard, journal and undo (REQ-XCH-016/-021/-022) — accepted (owner decision 2026-10-02, ADR-0230) |
| Token leakage via backups, diagnostics or a problem-report webhook | client security requirements (REQ-XCH-027) |
| A switchable issuer used for phishing | only through a developer environment variable, never in the UI (REQ-XCH-027) |
| The installation label as a spoofing channel or PC-name leak | length and character limits, always after the client name, never logged or audited (REQ-XCH-007) |
| A faulty or malicious client release deleting or rewriting the member's refinery orders | own orders only; a stored order cannot be deleted; section counters refuse a write over a web edit; journal, the member's and the admin's undo, a deleted order restored under its old ids; the guard counts every delete; audit naming the client (REQ-XCH-052/-055/-056) — accepted (ADR-0351) |
| A client booking a pickup's yield onto other members | only with its own capability `exchange.refinery.store`; receivers and units decided from the database by the web's rule, never from a stored role; all or nothing, stored exactly once; names withheld on request (REQ-XCH-053/-054, REQ-SEC-039) — accepted (ADR-0351) |
| Game texts or game media reaching a third party through a new field | classification by content (`@GameText`, `@GameMedia`), the getter rule, the field ratchet over DTOs and v1 schemas, and the fail-closed gateway that answers an undeclared property `502` (REQ-XCH-050, ADR-0344) |

## Out of scope

- The backend API for the web and the app ([`api-conventions.md`](api-conventions.md)).
- Recipes, mining, shops, selling and salvage data — reference data on both sides; only identifiers
  must agree.
- A client's own data that has no Basetool counterpart (VerseKit's mission log, wish list, overlay
  settings).

## Open questions

None; every decision of epic #2078 §8 is taken.
