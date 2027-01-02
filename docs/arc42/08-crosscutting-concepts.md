# 8. Cross-cutting concepts

> **JobOrder implementation scope:** [Shared access and hierarchy](../specs/orders-core.md) apply to every kind. The [material contribution contract](../specs/orders-material-claims.md) owns MATERIAL/ITEM provision. The [aUEC contract](../specs/orders-auec.md) owns operation recovery, financial corrections and holder and recipient identity. [Synchronous Bank coordination](../specs/orders-auec-bank.md) applies the submitted attempt and both domains' audit in the Bank transaction. Live updates and grouped notices follow commit.

These rules hold across modules. Each names its authority; this section exists to make them
findable from one place, not to restate them.

## 8.1 Security and access

Keycloak is the only identity provider; the applications never handle a credential. The backend is
an OAuth2 **resource server**, the frontend an OAuth2 **client**. Authorisation is centralised on
`@PreAuthorize` so the permission model can be read off the code, and ArchUnit tests enforce the
invariants that keep it that way. The five application roles are assigned in the Basetool and held
in `user_roles` with a per-user role-set counter. The backend derives authorities from those roles
and org-unit memberships. The frontend refreshes its roles from the backend. Keycloak authenticates
the member and uses a synchronised `Admin` realm role to prompt for OTP (REQ-SEC-088, ADR-0355). The
stored `Admin` confers only to a token whose `amr` claim attests the OTP step, which ties the one
role Keycloak's flows guard to what the login actually proved (REQ-SEC-082, ADR-0427). The
ArchUnit tests select by role and class literal rather than by package or name, assert a selection
floor and are each proven able to fail on a planted fixture, so moving or renaming a class fails
the build instead of quietly leaving a gate (REQ-SEC-073).
Where a gate can still live in more than one place — a `SecurityConfig` URL rule, a controller
annotation, a service annotation — the backend's authorization matrix pins all three for every
operation in one reviewed file, so a move that drops one shows up as a diff (REQ-SEC-074).
For the Mission and Job Order edits the business gate has moved off the annotation: one edit
module per aggregate (`MissionEditor`, `JobOrderEditor`) loads the aggregate, decides the access
on it through the module's policy, checks the version, and records the audit event, so a caller
without an HTTP request meets the same gate; the controller keeps a coarse role gate (REQ-SEC-085,
ADR-0287).
The bank goes one step further: every bank access rule sits behind `BankAccessPolicy`, which
decides for an explicit `BankActor` read from the database and never reads the security context;
the web beans and the exchange only build the actor and ask (ADR-0352).
Job orders take the authority as parameters instead of a policy object: every job-order command
takes a writer rule, a read check and an actor (`JobOrderCaller`), so the web and the exchange run
one code path with their own refusal order
([ADR-0408](../adr/0408-job-order-commands-take-the-writer-rule-the-read-check-and-the-actor-as-parameters.md),
[REQ-OXCH-005](../specs/orders-exchange.md#req-oxch-005--shared-rules-of-the-job-order-writes)).

Related access controls include the following.

- **Contextual grants** — LOGISTICIAN and MISSION_MANAGER rights, and SK-lead grants, depend on the
  caller's relationship to the object, not only on an application role.
- **Per-`sub` isolation** — personal data (inventory, blueprints, hangar) is keyed on the Keycloak
  subject, so it is invisible to everyone else regardless of role.
- **Field redaction for partial viewers** — some surfaces return a reduced projection rather than
  refusing, so a page can exist for a caller who may see *some* of it: a member below Logistician
  reading a peer's mission (`MissionPeerRedactor`, guarded by an ArchUnit rule), independently hidden mission facts inside an otherwise complete order view (`REQ-ORDERS-052`). There is no anonymous or guest tier any more — ADR-0159
  removed both audiences.
- **The session store is not a trust boundary** — a session value names its own class, so the
  frontend reads only classes on `SessionTypeAllowList` (REQ-SEC-067, ADR-0206). Shipped in
  `report` mode, enforced in the E2E stack; production switches to `enforce` by one `basetool.env` value,
  and has run `enforce` since 2026-09-25; `enforce` is also the code default. The types the
  frontend can put into a session are derived from its bytecode, and the list names exactly those
  application types, by class name — no application package is admitted by prefix (REQ-FE-027,
  D-10, since 2026-10-04).
- **The public surface names only what its operation needs** — a caller without an account learns
  neither the running version (the frontend sends an opaque build id) nor Grafana's runtime, the
  `master` realm shares the admin console's allow-list, and the edge owns HSTS and answers its own
  refusals neutrally (ADR-0424, REQ-SEC-052, REQ-SEC-064, REQ-OBS-012).
- **The frontend's security checks key on what it serves, not on packages** — a committed
  route/gate snapshot pins every mapping with its effective `@PreAuthorize`, every handler carries a
  gate of its own or its class's (nine public handlers excepted), and the template `T(…)`
  references and view names resolve statically (REQ-FE-025, REQ-FE-026). A package move must leave
  the snapshot byte-identical.
- **Each service reaches Redis as its own ACL user** — `basetool-frontend`, `-backend` and `-ingest`,
  each confined to its own keys and channels, with `default` switched off at the end of the rollout
  (REQ-SEC-068, ADR-0207). The ACL is rendered from a committed template with hashes, never
  passwords, and the E2E stack runs against it. Production completed the rollout on 2026-09-25.
  The sessions have a Redis of their own that only the frontend reaches, so the internet-facing
  gateway shares no process with a session token (REQ-SEC-089, ADR-0388).
- **Internal TLS: mutual TLS 1.3 everywhere, one leaf per process, the caller named** — a private
  CA that exists only while a mint runs on the owner's workstation signs a one-year ECDSA P-384 leaf
  for every application, database, Redis instance, monitoring process and the edge. Every internal
  connection is TLS 1.3 with both ends authenticated, HTTP/2 on every internal HTTP hop, and each
  server admits only the services that call it where it can check a name: PostgreSQL by the role in
  the certificate's CN, Prometheus and the exporters by `client_allowed_sans`, the applications by a
  service allow-list in the TLS handshake (`tls-support`). Clients verify the server's name
  (REQ-SEC-070, REQ-SEC-093, ADR-0211, ADR-0439). The exceptions — WebSockets on HTTP/1.1, Grafana
  without client-certificate checks, Loki and redis_exporter on HTTP/1.1 — are listed in ADR-0439.
  Every handshake prefers the hybrid post-quantum key exchange `X25519MLKEM768` with X25519 as
  fallback, at the edge as well as inside (ADR-0442). Production readiness also verifies
  the exact mounted service leaf before signing with the client key
  ([ADR-0527](../adr/0527-native-readiness-probe.md)).
- **Forwarded headers are one family, and the edge writes all of it** — the edge sends
  `X-Forwarded-Host`, `-Proto` and `-For` from what it derived itself and drops a client's
  `X-Forwarded-Port`, `-Prefix`, `-Ssl` and `Forwarded` (REQ-SEC-091, ADR-0426); only that family is
  read: by the frontend's `ForwardedHeaderFilter` and the ingest's `RemoteIpValve`, each set to it
  explicitly; a standard `Forwarded` header and `X-Forwarded-Prefix` are never applied, and the
  backend reads none (REQ-SEC-011, REQ-INGEST-005, ADR-0272). A `Location` Tomcat writes stays
  relative (`server.tomcat.servlet.use-relative-redirects: true` in all three apps, the Spring Boot
  4.2 default, chosen deliberately); behind the edge the frontend's filter resolves it against the
  public origin first.

- **Approved external clients act with less than the member** — a client reaches only
  `/exchange/v1/**` on the ingest gateway, with consent per capability and DPoP-bound tokens;
  behind the relay (`ActingMemberFilter`, an explicit list of exchange routes, gated by
  `@exchangeGate`) the member holds a reduced exchange authentication, never their stored roles,
  and every write is journaled, undoable and bounded by a mass-change guard (§8.13).
- **A step a member must take is a session gate** ([ADR-0385](../adr/0385-session-gates-are-one-spi-the-domains-implement.md))
  — accepting the Terms of Use (REQ-SEC-028) and choosing a home location after a patch change
  (REQ-PATCH-020) are gates of one SPI on each side: the backend platform's `SessionGate` with one
  `SessionGateAccessFilter`, the frontend kernel's `SessionGate` with the ordered `SessionGates`
  and one `SessionGateFilter`. The domains implement them; the kernel and the platform name none.
  A gate leaves open the pages and endpoints of every earlier gate, answers each kind of request
  in its own idiom (redirect, AJAX header, SSE event, `4003` socket close), and a backend refusal
  discards the frontend's cached verdict; a socket handshake never reuses that verdict and asks
  every gate afresh. Every gate refusal carries the problem property `sessionGate: true`; the
  frontend kernel tells it by that mark, never by a code, and hands it off also when a page
  section, a handler's fallback or own catch arm, or the AJAX relay `BackendErrorResponses` meets
  it (`SectionFallback#rethrowHandOff`; `SessionGateHandOffArmTest` fails the build on a domain
  catch arm that answers it itself), except on a gate's own page or a legal page, which render the
  layout the gate refuses and so fall back and keep the browser; the layout chrome degrades
  everywhere (`GateExemptPageChromeMvcTest`). The
  scripts' header and event lists are pinned against the gate beans. A gate may leave its repair
  open to an admin it holds (`adminExemptPaths`, `adminPages`); for the admin such a page is a gate
  page, and the browser is never handed off from a page the layout marks as one (REQ-PATCH-063).
- **A security expression is code the compiler cannot check** — every `@bean.method(…)` in a
  `@PreAuthorize` is resolved against the running context in a test, the security beans carry
  explicit names, the SpEL stays constant (REQ-SEC-075), no class calls its own gated method past
  the proxy (REQ-SEC-076), and one that still fails at runtime stays a fail-closed 400 that is
  counted and alerted (REQ-OBS-020).
- **Path-keyed controls check themselves against the real mappings** (guard G-07) — the `no-store`
  classification of every API family, the rate-limit rules and the pending, terms and acting-member
  exemptions are all keyed on paths, so a moved path would lose them silently. Tests over the real
  handler mappings fail on a mapping outside `/api`, `/internal` and the actuator, an unclassified
  family, a rule that names no operation, and an exemption that is not an exact list of real paths
  (REQ-SEC-031, REQ-SEC-078…080).
- **The bearer-only posture is a test, not a path list** ([ADR-0271](../adr/0271-csrf-and-cors-are-off-on-the-main-chain-and-a-guard-pins-bearer-only.md)).
  CSRF and CORS are off on the backend's main chain in every profile, which is safe for exactly one
  reason: the chain accepts nothing but a bearer JWT and creates no session, so there is no ambient
  credential for a cross-site request to ride. `SecurityChainBearerOnlyTest` asserts that cause —
  no form login, no HTTP basic, no remember-me, no OAuth2 login, no session — instead of the
  exemption list it replaces (REQ-SEC-044). The Prometheus scrape chain is HTTP basic by design and
  keeps Spring's CSRF default (ADR-0265).
- **Cross-origin access exists only for browser extensions on the exchange**
  ([ADR-0303](../adr/0303-browser-extensions-are-admissible-exchange-clients-under-conditions.md)).
  The gateway's CORS admits the approved `chrome-extension://<id>` origins and `moz-extension://*`
  on `/exchange/**` and nothing elsewhere, never with credentials; the web UI and Keycloak share
  `profit-base.online`, so an extension gets no host permission there and reaches Keycloak through
  its Web Origins (REQ-XCH-027): the exact Chromium origins, and `*` per client — never realm-wide —
  for a client with a Firefox build, which admits every web page to that client's sign-in endpoints
  (risk in §11.7a). A loopback host permission for a local companion app is admissible and carries
  nothing of the Basetool's ([ADR-0334](../adr/0334-an-extension-may-hold-a-loopback-host-permission-for-a-local-companion-app.md)).
- **A token is accepted only from a named client** ([ADR-0270](../adr/0270-the-backend-accepts-tokens-only-from-named-clients.md)).
  `aud` says the token was minted for this API; `azp` says which client asked for it, and only
  `basetool-frontend` and `basetool-ingest-gateway` are accepted. The check is a validator on the
  decoder, so it refuses before an authentication exists, and a blank list aborts the start under
  `prod` (REQ-SEC-024). Adding a client to the realm no longer grants API access — which matters
  because the realm is converged by a provisioner that never deletes (ADR-0202).

Authority: [`security-and-access.md`](../specs/security-and-access.md) (`REQ-SEC-*`),
[`ROLES_AND_PERMISSIONS.md`](../../ROLES_AND_PERMISSIONS.md), `ArchitectureTest`.

## 8.2 Multi-org-unit tenancy

The tenant is the **OrgUnit**. Scoping happens in the service layer through the scope kernel (`RequestScopeResolver`, `AccessGateService`),
and the aggregates genuinely differ: strict-Staffel scoping for most, a public escape for
non-internal Missions, and a separate responsible/requesting pair for Job Orders. Creation stamps
ownership according to a documented matrix, the admin area is an explicit carve-out,
and `orgUnitId` travels in the MDC and in a relay header so the active context is visible in logs
and across the module boundary.

The active context has one rule for every surface (REQ-ORG-032): the backend honours the relayed
unit only when the caller may select it and reports the effective context (one unit, all of the
member's units, every unit, or none), which is all the web displays. The member's choice is stored
and restored at the next sign-in (REQ-ORG-031), and other tabs of the same browser follow a switch.
Reads, writes, role powers and create-time stamping follow the context, an admin's included; a
target without an owning unit passes a role gate only for an admin without a pin. Whether a
membership confers anything rests on one check of `KRT Member` (`AuthHelperService`, REQ-SEC-015).

A scoped aggregate says so in its own code: it carries `@TenantScoped`, naming its owning or
responsible unit, and the tenancy guards select by that marker and by what a controller writes,
never by class names, so a split or moved controller stays under the scope-gate rule (REQ-ORG-028).
Request bodies are kept apart from what the server manages by the same kind of structural rule
(REQ-SEC-077).

Authority: [`org-unit-tenancy.md`](../specs/org-unit-tenancy.md) (`REQ-ORG-*`).

## 8.3 Persistence and schema

Flyway owns the schema; Hibernate runs `ddl-auto=validate` in **every** profile, including tests, so
a drift between entity and column fails at start-up rather than at runtime. Seeding is explicit
(`DataInitializer`). N+1 queries are treated as defects, and three things fail the build on the
common shapes of one: statement-count tests over the hot reads, Hibernate refusing a paged query it
would have to page in memory, and a catalogue sweep that rejects any foreign key without a leading
index. Every to-one association is `LAZY` (an ArchUnit rule refuses an eager one); a read fetches
what it maps deliberately, a list load does not join the wide catalogue rows its lines repeat, and a
cache holds the mapped record, never the entity (`REQ-DATA-003`, BE-PERF-11). The JSON columns are written and read by one Jackson 3 mapper the
backend builds in code (`JsonColumnFormatConfig`), not by whichever mapper Hibernate finds on the
class path; instants are stored as ISO-8601 strings (`REQ-DATA-049`, ADR-0417).

Each service database is owned by a non-superuser owner role, so Flyway and Liquibase migrate
inside one database and a compromised service cannot create roles or run programs in the database
container; the bootstrap superuser only administers, and a superuser login is alerted on
(`REQ-DATA-050`, ADR-0428). Keycloak logs in as its owner role. The backend's owner role logs in only
in the one-shot `backend-migrate` step, which runs Flyway before every start of the backend; the
serving backend is a runtime role that owns nothing, holds data privileges only and validates the
schema instead of migrating it, and a login that owns the schema is alerted on (`REQ-DATA-051`,
ADR-0429).

Authority: [`data-persistence.md`](../specs/data-persistence.md) (`REQ-DATA-*`),
[`db/migration/README.md`](../../backend/src/main/resources/db/migration/README.md).

An external catalogue sync never holds a transaction across an HTTP call: it fetches with none open
and writes through `SyncChunkWriter` — short chunk transactions, a failed chunk replayed row by row —
so one refused row costs only itself (`REQ-DATA-005`).

Every writing transaction names its writer. The backend's transaction manager
(`ChangeSourceTransactionManager`) sets the transaction variable `basetool.change_source` at the
start of each transaction that is not read-only — `web`, `app`, `client|<id>|<installation key>` for
a relayed exchange client, otherwise `system` — and the exchange change feed's triggers read it, so
a change reaches the feed with its writer whatever path made it, a bulk path included (ADR-0224,
`REQ-XCH-013`).

Job orders reach the exchange feed through a fingerprint of their carried read instead, which a
worker recomputes from trigger-set dirty marks and a nightly window run ages out
([ADR-0406](../adr/0406-the-job-order-feed-moves-on-a-fingerprint-of-the-carried-read.md),
[REQ-OXCH-003](../specs/orders-exchange.md#req-oxch-003--snapshot-and-feed-of-the-job-order-set)).
That fingerprint and the P4K import's loadout tree digest are both the kernel's `CanonicalDigest`:
one type-tagged encoding whose bytes never change, because each compares a fresh digest against
one it stored
([ADR-0447](../adr/0447-stored-change-digests-share-one-canonical-encoding-in-the-kernel.md)).
The P4K import binds the origin it keeps per catalogue value (unencrypted files only or not) to the
value by the same digest, so a value another writer stores later carries no origin
([ADR-0448](../adr/0448-the-p4k-import-stores-each-values-origin-bound-to-the-value-by-a-digest.md),
[REQ-P4K-085](../specs/p4k-catalogue.md)).

Every table has exactly one owning module of the target cut, recorded in a table-ownership map that
a test holds against the migrated schema; a trigger or native statement reaches another module's
table only through a listed crossing, and every column a trigger function names must resolve,
because PostgreSQL would otherwise only notice a renamed column on the next insert
(`REQ-DATA-020`). Every column that references a member has a disposition in the erasure, the
Art. 15 export and the account merge (`REQ-DATA-021`). Every account deletion is registered in the
identity module's erasure register for 12 months, so no token, roster sync or restore brings the
account back, and a daily job re-applies a deletion that something undid (`REQ-DATA-048`,
ADR-0416). A master-data cache shares one instance
between every reader, so no mutator may edit an instance a cache handed out; the catalogue's
caches hold read models (the wire records), and the identity and org-unit caches that still return
an entity are a list that may only shrink (`REQ-DATA-022`). An eviction also keeps out what was read
before it, and a write evicts before it announces its change (`REQ-DATA-007`, `REQ-DATA-011`, ADR-0074
Amendment 1). The drive catalogue also checks a committed database revision before reusing
public drive data across requests ([ADR-0528](../adr/0528-version-public-drive-data.md)).

## 8.4 Concurrency — the landmine field

Optimistic locking with `@Version`, surfaced as HTTP 409, with the **finest granularity the data
allows** (§4.5, §6.3). The specific traps — the `kernel.OptimisticLock` helper family, Mission's
manual per-section counters and their DB-enforced atomic bump (also a ship's org-unit counter,
ADR-0258), pessimistic locking for bulk
reorders and bulk selections (locked in ascending id order), the Lager row lock that a
Materialbörse offer write and a Lager delete take turns on (ADR-0362), a pessimistic lock taken in
its own join-free statement rather than as Hibernate follow-on locking (ADR-0363), the `…WithinTransaction`
pattern, bulk updates inside loops, and the find-or-create retry
— are enumerated in [`backend-concurrency.md`](../agents/backend-concurrency.md). **Read that before touching any
multi-step transaction.** The frontend half — propagating the new version to every DOM element that
carries it — is in [`frontend/AGENTS.md`](../../frontend/AGENTS.md).

Transaction-bound live-sync flushes and read memos follow suspension and resumption, so inner
`REQUIRES_NEW` outcomes and cached state remain independent of their outer transaction
([REQ-DATA-040](../specs/data-persistence.md#req-data-040--transaction-resources-follow-suspension-and-resumption)).
Role permissions and descriptions use independent row-locked section counters
([REQ-SEC-088](../specs/security-and-access.md#req-sec-088--the-four-application-roles-are-assigned-in-the-basetool)).
A job order's comment carries its own row-locked revision beside the one that guards its contact
([REQ-ORDERS-066](../specs/orders-auec.md#req-orders-066--narrow-edit-scopes-protect-shared-financial-invariants)).

Account consolidation and Discord registration linking share a reservation for both account IDs
through the Keycloak calls, separate database commit and any compensation
([ADR-0160](../adr/0160-a-duplicate-account-stays-consolidatable-after-approval.md)).

Operation payout marks and input writes share a transaction lock per operation. The settlement
rule and the retained fee and attendance basis live in [ADR-0375](../adr/0375-operation-payout-inputs-freeze-while-paid.md).

Loaners are ship rows only the system writes into existence: a catalogue trigger holds the global
loaner-grants advisory lock exclusively for its own short transaction (a P4K import only for its
settlement after its commit), and every write that can change a member's loaners takes it shared,
then the members' loaner locks in ascending key order, before any ship row; a member's own write
waits at most 1.5 s for both before it is refused with `409 HANGAR_LOANERS_BUSY`; a partial unique
index keeps one loaner per member and type. A member's hide mark on a loaner type lives in a
table of its own and outlives the loaner; every reader leaves a hidden loaner out through one shared
query fragment ([REQ-HANGAR-035, -036 and -044](../specs/hangar-loaners.md),
[ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md)).

## 8.5 API conventions

The [surface transfer design](../adr/0532-bind-surface-revisions-per-system.md) reserves
binary bodies for bounded upload parts and individual PNG attachments. Structured messages
continue to follow [REQ-API-011](../specs/api-conventions.md).

Bank statement and management PDFs separate repeatable-read query snapshots from rendering and
stream request-owned file resources. Chunked tables and viewport-bounded charts keep their data
working sets independent of ledger length; the response lifecycle owns cleanup
([REQ-BANK-014/015](../specs/bank.md), [ADR-0368](../adr/0368-bank-export-snapshots-and-rendering-have-separate-lifetimes.md)).

Every file export follows the current standard of its format: downloads are RFC 6266 attachments,
every backend PDF is PDF/A-4 on PDF 2.0 and validated by veraPDF in the build, JSON follows RFC 8259
and the CSV export RFC 4180 ([`api-file-exports.md`](../specs/api-file-exports.md),
[ADR-0409](../adr/0409-every-file-export-follows-its-formats-current-standard.md)). Every backend
PDF is also tagged PDF/UA-2 and Well-Tagged PDF: `KrtPdfDocuments` (`platform.api.pdf`) opens a
document of blocks only, and `platform.internal.pdf` draws and tags each block in the PDF 2.0
namespace with a structure tree written row by row; the file-level PDF/A-4 and PDF/UA-2 claims
come from OpenPDF's conformance modes
([ADR-0410](../adr/0410-every-backend-pdf-is-tagged-pdf-ua-2-and-well-tagged-pdf.md)).

Versioned `/api/v1` paths changed by hard cut (ADR-0234, no deprecation machinery), DTO-only boundaries (records + MapStruct +
Jakarta validation), `@Valid` on every write, RFC 7807 `problem+json` for every error,
`Pageable`/`PageResponse` with whitelisted sort fields and a kernel page ceiling of 1 000 (eight
reviewed catalogue lists opt out to 100 000), UTC everywhere, and a committed
`openapi.json` per REST-serving module — generated with sorted keys by each module's
`OpenApiGeneratorTest`, and CI fails a pull request whose committed document differs from the one
its build generated. The backend's generator splits the exchange relay surface (`/api/v1/exchange/**`)
off into its own internal document, `exchange-relay.openapi.json`, with the same staleness check;
`openapi.json` is what the frontend reads, the relay document is read only by the contract guards
and served to no one (REQ-XCH-039, ADR-0216).

`/api/v1` is **evolvable in place**: an operation consumed solely by the in-repo frontend may change
its response shape, because frontend and backend ship from one repository and promote as one digest
set (REQ-API-001). The hard-cut machinery that narrowed that carve-out — contract tiers, the frozen
set, the app call lists, the declared-break ledger, the release-bound app floor and the retired-path
`410` — ended with the client it was built for
([ADR-0269](../adr/0269-the-frozen-external-contract-ends-with-its-only-client.md), #2673;
REQ-API-016/017/020/021, superseded). A per-domain re-cut wave
([ADR-0231](../adr/0231-the-backend-becomes-a-modular-monolith-one-package-per-domain.md)) is now an
ordinary atomic deploy: an old path answers `404`, not an update wall.

Two compatibility constraints outlive it and are named rather than framed. The **exchange relay
operations** are frozen where their external clients consume them, on the gateway, under a
path-major version (ADR-0216, ADR-0219, REQ-XCH-039) — not a second time here. And
`POST /internal/discord/account-existence` is called by the **Keycloak SPI**, whose provider JAR is a
separately promotable artifact (ADR-0055), so backend and caller do not deploy atomically and a
shape change there can break a login while both artifacts look healthy. That one operation is the
only genuine cross-artifact contract the backend has, and the machinery never covered it: the tiers
were keyed to the OpenAPI document, which does not describe `/internal/**`.

Every operation of the document carries one domain tag (`x-domain`, 25 domains) and every schema
name belongs to one Java type (REQ-API-018); `CommittedOpenApi` and the committed `openapi.json`
stay, because they are the input the frontend's generated DTO types and the DTO mirror tests read
(REQ-API-007) — drift between our own two modules, not a promise to a third party.

Authority: [`api-conventions.md`](../specs/api-conventions.md) (`REQ-API-*`).

## 8.6 Frontend behaviour

Two binding rules shape every UI change:

- **The design system is binding** — the DAS KARTELL design system, delivered as a git submodule
  that the `SessionStart` hook fast-forwards to the design system's `main` (ADR-0259), must be
  populated before any UI work. UI built against an absent design system is not "no design
  system applies"; it is unreviewed.
- **Live update is binding** — every create/update/delete/toggle/reorder/filter/paginate updates
  the DOM in place via `krtFetch`, with no full-page reload on success, and on shared surfaces a
  peer's change propagates without a manual reload. A fragment swap waits for a press inside its
  container to end, so a re-render never removes the control under a press (REQ-FE-038,
  ADR-0405), and keeps the scroll position it finds at its write, so a scroll made while the
  fragment loaded stays (REQ-FE-039).
- **Two browser-side safety rules are lint-enforced, not review-enforced** (2026-09-22): any
  `fetch` or `XMLHttpRequest` outside the transport fails `:frontend:lintJs` — writes go through
  `krtFetch.write` / `submitForm` (REQ-FE-002), reads through `krtFetch.get` / `getJson`, which
  hand a lost session to the login and refuse a redirected answer (REQ-FE-031, since 2026-10-04) —
  and so does any HTML or script sink outside the two Trusted Types helpers (REQ-FE-022, since
  2026-10-04).
- **Every DOM sink takes a Trusted Types policy value** (ADR-0239, 2026-10-04). Markup built in
  script goes through the tagged-template builder `krtHtml` (policy `krt-html`, escaping every
  interpolation) and `krtHtml.set`; a server fragment through `krtFetch.setTrustedHtml` /
  `replaceWithTrustedHtml` / `parseTrustedDocument` (policy `krt-fragment`); a clear is
  `replaceChildren()`. No `default` policy exists. The CSP carries `require-trusted-types-for
  'script'; trusted-types krt-html krt-fragment`, report-only by default and enforced by
  `APP_SECURITY_TRUSTED_TYPES=enforce`; violations reach the client-error beacon as `csp_violation`
  with the sink or policy name and whether the code came from our origin or a browser extension
  (REQ-SEC-064). The dialog page walk fails on any violation. Production runs `enforce` since
  2026-11-10.
- **Scripts are ES modules behind a per-page import map** (ADR-0250). Every script except the
  error beacon is a module. Imports use absolute paths within the domain or the kernel. A domain
  may also import the vendored library (ADR-0484). Only the globe and three trade route planner
  loaders use `import()` ([ADR-0529](../adr/0529-trade-route-planner-loaders.md)).
  [REQ-FE-035](../specs/frontend-ajax-mutations.md#req-fe-035--scripts-are-es-modules-behind-a-per-page-import-map)
  lists the permitted pairs. The head's nonced import map gives every import, including the
  dependencies of on-demand modules, its content-hashed URL under the same CSP.
- **The browser baseline is "Baseline 2025"**: Chrome 122, Firefox 131, Safari / iOS 18.4; the type
  check and ESLint run at ES2025 (ADR-0239, REQ-FE-018).
- **An ETag only where it pays** (FE-PERF-03, 2026-09-22; assets out 2026-09-23). The frontend's
  `ShallowEtagHeaderFilter` covers only the web app manifest — publicly cacheable and not
  content-hashed — and the star systems of the starmap (`/starmap/systems/*`), which a browser keeps
  privately and revalidates; its ETags are weak, so Tomcat still compresses. The static assets are hashed, `immutable` and revalidate by
  `Last-Modified`; everything else is `no-store`, where no ETag can be issued. So assets, pages,
  fragments and the SSE relay all leave unbuffered. A new cacheable, non-hashed route
  joins `EtagConfig.ETAG_URL_PATTERNS` (ADR-0161).
- **The layout model costs one backend read, and only where it can be rendered** (FE-PERF-01,
  2026-09-23). The three layout advices share one `GET /api/v1/me/layout` per request through
  `LayoutContextLoader`; a handler that writes its own body and reads no `ModelAttribute` pays
  nothing, even inside a view controller. New JSON handlers go into a `@RestController`
  (REQ-FE-020, ADR-0165, ratchet in `ArchitectureTest`).
- **A page ships no developer text and no inline page CSS** (FE-PERF-02, 2026-09-23). Templates
  emit no plain HTML comments (ADR-0214), page CSS lives in `static/css/pages/<domain>/<page>.css`
  linked where its `<style>` block stood; the icon sprite stays inline by measurement (2.4 KB gzip).
  A page is 33–42 % smaller raw and about half the size gzipped (REQ-UI-023,
  `TemplateCommentHygieneTest`).
- **Every script is deferred; an inline script is data only** (FE-PERF-05, 2026-09-23; ADR-0069
  finished 2026-10-04). Only `krt-client-error.js` stays synchronous and first. Page modules keep
  their order behind the head scripts. An inline script is a `th:inline="javascript"` bootstrap of
  literals that hands Thymeleaf values to its module; all page logic is in linted, type-checked
  files. The one exception is the head-side `krtEvents` stub, whose watchdog throws into the
  client-error beacon when `event-delegation.js` never ran (REQ-FE-023, `InlineScriptLoadOrderTest`,
  `InlineScriptDataOnlyTest`, `ScriptLoadOrderE2eTest`).
- **Only data forms arm the unsaved-changes guard** (2026-10-02). `unsaved-changes.js` warns before
  a link leaves a page with an edited form; a form marked `no-track` or with `method="get"` is a
  query and never arms it, and a submit triggered by the same edit clears it (REQ-FE-024,
  `UnsavedChangesGuardE2eTest`). Each edited form also carries its own `data-krt-unsaved` mark until
  a successful save or a reset clears it; live sync holds back a section that holds a marked form,
  so a reconnect after a deploy never overwrites unsaved input (REQ-FE-010, REQ-FE-015). A form that
  opts in keeps that input as a draft in the tab's `sessionStorage`, under an opaque per-member key,
  and offers it back after a reload or a re-authentication (REQ-FE-041, ADR-0411). An edit form's
  draft keeps the lock versions its edits were made against, so a restored save is refused rather
  than overwriting a change a peer saved meanwhile.
- **Every backend call the frontend makes names an operation the backend has** (2026-10-03). A test
  parses the frontend sources, folds every call site's URI into a template and matches verb and
  path against the committed `openapi.json`; the live-sync probe templates must be existing `GET`s.
  The few sites it cannot fold are listed by name (REQ-FE-028, `BackendCallExistenceTest`).
- **One dialog contract on native `<dialog>`s** (FE-SIMP-04/04b, 2026-09-23). Every
  `.krt-modal-overlay` is a `<dialog>` opened by `window.krtModal` with `showModal()`: top layer,
  inert page, Escape, focus in and back. Transient overlays go into the open dialog
  (`krtModal.layerRoot()`). Every dialog is rendered by `fragments/modal-wrapper :: modal` (one
  shell: `<h2>` and ✕; the page supplies the body), and `DialogA11yE2eTest` runs the contract on
  every dialog it can reach. (REQ-UI-013, ADR-0177, `SingleModalShapeTest`.)
- **Coloured text takes the accessible tints** (2026-09-25). The canonical danger, info and Grau 2
  hues fail WCAG AA as text on the dark surfaces; text uses their `-text` tints, and
  `AccessibleTextTintTest` fails the build on a stylesheet or script that sets one of the canonical
  hues as a text colour (REQ-UI-006).
- **The cascade layer decides, not the load order** (FE-MOD-02, 2026-09-23). Every stylesheet
  declares `@layer base, components, page, utilities;` and keeps its rules inside its layer: page
  CSS beats the design system without specificity bumps, and the two state classes (`is-hidden`, the
  dialog's `is-open`) win outright (REQ-UI-024, ADR-0212, `CascadeLayerOrderTest`). The `migration`
  layer went with `inline-migration.css` on 2026-10-04 (REQ-UI-027 phase 4, `NoMigrationClassTest`).
- **One navigation chrome, rendered once** (2026-10-03). Every app page includes
  `kernel/fragments/header.html` and `kernel/fragments/sidebar.html`; what a domain shows below the
  header is its own `HeaderSlot` bean (REQ-FE-033); the drawer is also the phone menu sheet, and
  the `Ctrl`/`⌘` + `K` quick access indexes the links the server rendered into it and into the
  palette's own source lists, so the server alone decides which pages a member is offered; tabs
  whose visibility needs a backend decision are gated on capability flags of the layout read
  (ADR-0329), and entities come from domain
  `QuickAccessSearchContributor`s through `GET /quick-access/search`, asked in parallel, each scoped
  by the backend list its page uses and failing closed on its own; the term stays a query parameter,
  never a log line, MDC field or label (REQ-UI-026, REQ-UI-033, ADR-0240, ADR-0297, ADR-0329,
  `NavigationRenderMvcTest`, `NavigationE2eTest`, `QuickAccessSearchE2eTest`). The drawer, the phone tab bar and the quick
  access's own pages and actions are rendered from one entry registry (`navigation.web
  .NavigationRegistry`), every link under its stable entry key (`data-entry-key`), so a change of
  the navigation edits the registry, not the fragments (`NavigationEntryKeyRenderMvcTest`).
- **Navigation personalisation is a per-user store, not a shared surface.** Favourites, hidden
  pages, order, tab bar, appearance and the dashboards live server-side in the `navigation` module,
  one version counter per section and one per widget instance, so an edit in one never 409s another;
  a stale write is dropped and only that section reloads. Entries are keyed by stable entry keys,
  never URLs, and the frontend, which knows each key's permission, asks for the deletion of keys the
  user may no longer see. Nothing is pushed live to other tabs, and nothing is audited (REQ-UI-032,
  REQ-UI-034, ADR-0298, ADR-0299, `NavigationPreferencesServiceTest`).
- **Work pages follow three patterns, built from fragments** (2026-10-03). A list (A), the
  overview of the home page (B) or a form (C): one page head with at most one primary action and an
  overflow menu, a toolbar with live filters and removable filter chips, a list table that stacks on
  phones, a sectioned form with a sticky action bar. The markup lives in `fragments/page-head` and
  `fragments/components`, driven by two global scripts; breakpoints are only 768, 1024 and 1440 px,
  enforced by Stylelint (REQ-UI-027, REQ-UI-009, ADR-0242, `PagePatternFragmentsRenderTest`).
- **Layout follows the width, touch ergonomics follow the pointer** (2026-10-17). Columns, the tab
  bar and the drawer change at the width classes; the 44px floor, checkbox and label sizing and 16px
  text entry apply under `(width <= 1024px), (pointer: coarse)`, so a tablet held landscape is as
  usable as one held portrait. The phone is supported portrait (REQ-UI-009, ADR-0280,
  `TouchClassLayoutE2eTest` with a 1180×820 touch class).
- **Colours and stacking layers go through tokens** (2026-10-04). A colour token's value is written
  only in its declaration on `:root` — alpha variants are `color-mix()` of the token — and every
  page-level `z-index` is a step of the ascending `--z-*` scale beside it; every `var()` must name a
  declared property (REQ-UI-001, ADR-0243, `ColourTokenCopyTest`, `ZIndexScaleTest`,
  `CustomPropertyExistenceTest`).
- **Surfaces and radii follow the website's Design 3.0** (2026-11-11). A box, a lighter tile
  inside it and a sunken third level, each with the `#2A3038` frame; zebra and row hover follow the
  surface a table sits on; boxes, tiles, controls and inner elements take 10, 8, 6 and 4 px, and a
  child that fills a box corner takes the box's inner radius instead of being clipped. Where
  the website would fail WCAG, the app departs from it: controls keep their 3:1 border and
  department tags stay filled (REQ-UI-003, REQ-UI-007, ADR-0371).
- [ADR-0378](../adr/0378-navigation-and-list-surfaces-have-distinct-edges.md) governs how tab
  strips, list panels and dialogs meet their content (REQ-UI-007, REQ-UI-013, REQ-UI-028).

Authority: [`ui-design-system.md`](../specs/ui-design-system.md),
[`frontend-ajax-mutations.md`](../specs/frontend-ajax-mutations.md) (`REQ-FE-*`),
ADR-0012/0013/0031/0094.

## 8.7 Resilience of the frontend → backend call

`BackendCallPolicy` wraps each complete `BackendApiClient` operation through body consumption and
decoding, over the centrally configured transports. Bounded binary transfers share that policy and
never retry after output could be visible. The canonical lifetime and failure contracts are
[REQ-FE-029](../specs/frontend-ajax-mutations.md) and
[ADR-0369](../adr/0369-frontend-operations-own-completion-and-wire-resources-are-derived.md), which
amends ADR-0032's header-filter placement.

**The backend clients stay in the kernel and address only the backend** (REQ-FE-029, 2026-10-03).
`WebClientConfig` builds four clients: `webClient` and the anonymous `termsDocumentClient` run through
the complete-operation policy, while the SSE relay's `sseWebClient` and the live-sync probe's
`liveSyncAuthWebClient` deliberately do not. Only `WebClientConfig` builds a client, and only the
kernel holds one — `BackendApiClient`, and `BackendSideChannels` for the SSE relay and the probe
(`WebClientConfinementTest`); a controller calls its domain's typed client in
`frontend.<domain>.client`, a thin service over `BackendApiClient` (plan F3,
`TypedBackendClientTest`). `BackendErrorMapper` maps every failed `BackendApiClient` call in one
exhaustive switch and `GlobalExceptionHandler` answers it; a `web` handler adds no catch-all of its
own, a page section that may fail alone goes through `SectionFallback`, which lets a lost session
reach the login and a session gate's refusal reach the gate — so does a remaining custom fallback
or catch arm through `SectionFallback#rethrowHandOff` (`SessionGateHandOffArmTest`) and the AJAX
relay `BackendErrorResponses` — and the broad catch clauses that
remain are frozen per file and only shrink (REQ-FE-036, `BroadCatchRatchetTest`). A runtime value enters a backend URI only as a template variable, for every
verb (REQ-SEC-051, `WriteUriTemplateTest` and `ReadUriTemplateTest`). The first filter of all four refuses any request whose scheme, host
and port differ from `app.backend-url`, before the OAuth2 filter can attach the member's bearer —
an absolute URL handed to a client would otherwise carry the token to that host. Future
HTTP-interface clients are created over the same `webClient` bean and take no `URI`,
`UriBuilderFactory` or `@CookieValue` parameter, name no absolute URL and carry no cache
annotation.

**Reactor context propagation is mandatory** for anything that must be visible inside an exchange
filter: `WebClient.exchange()` runs on a Reactor-Netty worker thread and a plain `ThreadLocal` is
not copied there. The accessors that exist cover the active-OrgUnit pin, the correlation id, the
user locale and the client IP. Forgetting one is silent — the holder is simply empty on the worker
thread. `ParallelPageLoader`, which runs a page's independent backend reads on virtual threads,
restores a snapshot of the same registry on each worker, so a registered accessor reaches those
sections too (REQ-FE-030, 2026-10-03; until then the loader copied the holders by hand and missed
the locale).

**This is a frontend rule only.** The backend and the ingest call HTTP through blocking
`RestClient`s on the JDK HTTP client (ADR-0204): no WebFlux, no Reactor Netty, and the call runs on
the thread that holds the MDC. Each module builds its clients in one `RestClientConfig` (backend
`config`, ingest `relay`), wires the observation registry by hand (neither ships Boot's
`spring-boot-restclient`), pins HTTP/1.1 and caps the response body with a
`ResponseSizeLimitInterceptor`; a new outbound call in either module goes through those clients
rather than a fresh `RestClient.builder()`, or it is neither observed nor bounded. The backend's
clients for third parties come from the external builder, which refuses loopback, private and
link-local addresses and follows no redirect (REQ-SEC-081). In the ingest,
`ConcernPackageRulesTest` fails on an outbound HTTP client outside `relay` (REQ-INGEST-014).

In the ingest the exchange relay runs on `exchangeRestClient` (30 s) under its own breaker
`exchange` and, for change sets of more than 100 ops, a four-slot bulkhead (ADR-0204 amendment 2,
REQ-XCH-023). *(The extractor's handoff relay on `backendRestClient` with its `backend` breaker was
removed with the `/v1` routes on 2026-09-28.)*

## 8.8 Audit

Nineteen audited areas (Bank, Lager, Aufträge, Raffinerie, Mein Inventar, Missionen, Operationen,
Rollen, Materialbörse, Hangar, Blueprints, Verbundene Anwendungen, Bedarf & Spenden, Ankauf,
Katalog, Patchwechsel, Ruf, Handelsrouten, Loadouts) log **every** state-mutating activity to an append-only trail. Adding a
mutation to an audited area without its audit event is an incomplete change — including the event
type, the recording call, the viewer's per-area filter, the DE/EN labels and the coverage list. No
user free text and no personal data in the details payload.

Audit is a direct, synchronous call inside the business transaction, never an event: no
after-commit or asynchronous method records an audit row, no listener reads the request-bound scope
or security context, and an observer SPI implementation (`@ObserverSpi`) joins the caller's
transaction as `MANDATORY` (`REQ-AUDIT-007`).

The area Handelsrouten (`TRADE_ROUTE`) of the route tool comes with six documented exceptions
— route jobs, reading, personal settings, single rating reports, personal flights and anonymous
contributions to the shared price range
([`trade-routes.md`](../specs/trade-routes.md), REQ-TRADE-170…175). The area Loadouts (`LOADOUT`) has
three exceptions: writes of private notes, making a report, and reading
([`hangar-loadouts.md`](../specs/hangar-loadouts.md), REQ-LOADOUT-045, REQ-LOADOUT-046).

Authority: [`audit.md`](../specs/audit.md) (`REQ-AUDIT-001`, `REQ-AUDIT-007`).

## 8.9 Observability

One access-log line per request; MDC carrying `correlationId`, `userId` and `orgUnitId`, propagated
across module boundaries; JSON logging in production. Business metrics are `basetool_*` with
bounded labels. **Never log names, e-mail addresses or tokens** — unconditionally.

The MDC is a `ThreadLocal`, so it is bound per **dispatch**, not per request: a servlet async
dispatch (an SSE stream's completion, a `DeferredResult`) runs on another container thread, and
the filters that own the fields re-bind there what the initial dispatch resolved, from request
attributes, without resolving anything afresh (since 2026-09-25, `REQ-OBS-001`).

Monitoring moves with every feature: a new scheduled job needs task metrics, a new audited area its
event counter, a new status enum its queue gauge, a new public surface its probe. A renamed or
removed metric that breaks a dashboard or an alert rule is an incomplete change.

A feature behind a switch guards its engine alerts with a gauge of the switch, while its data jobs
stay watched whatever the switch; the route tool is the example (REQ-OBS-028).

Authority: [`observability.md`](../specs/observability.md) (`REQ-OBS-*`), `monitoring/`.

## 8.10 Internationalisation

Every user-visible string comes from `messages.properties` / `_de` / `_en` — labels, buttons,
tooltips, errors, flash messages, placeholders, titles. No hardcoded text in HTML, JS or Java.
The German source is `messages_de.properties`; Gradle derives the identical packaged default
bundle (REQ-FE-037, ADR-0369).
Inside `.properties` files German umlauts are `\uXXXX`-escaped; everywhere else they are literal
UTF-8.

A browser script gets its wording from the page, never from a literal: a `th:inline` bootstrap
dictionary (`bookOutI18n`, `ORDER_HANDOVER_I18N`, …, declared in `types/thymeleaf-bootstrap.d.ts`
and the module's `/* global */` header), a `window.krt*I18n` object from `kernel/fragments/head.html`, or
`data-*` attributes on an element the fragment renders. The last primary literals — the book-out
terminal picker, the order handover row and file name, the special-command modal titles, the admin
chip — moved into the bundles on 2026-09-23 (FE-SIMP-03).

**A missing string fails visibly, never silently** (owner decision 2026-09-23). There are no literal
defaults after `||` any more: a script passes each string through `window.krtI18nText(value, key)`
(installed by `krt-client-error.js`, the first script of every page). A string the page did not
provide renders as its key name (`DICT.property` / `data-attribute`) and is reported once per page
view as an `i18n_missing` client error, counted in `basetool_client_error_total`. The defaults
`krtFetch` applies when a caller passes no toast or conflict text come from `window.krtFetchI18n`
in `kernel/fragments/head.html`. `I18nDictionaryCoverageTest` fails the build when a key a script names
is missing from the pages that declare its dictionary, and when a literal fallback comes back.

## 8.11 Configuration

Type-safe `@ConfigurationProperties` with `@Validated` for anything that matters, so a
misconfiguration fails at start-up rather than at first use. In the backend they are immutable
records with `@DefaultValue` (BE-MOD-04), registered by `@ConfigurationPropertiesScan`; a unit test
binds one through `BoundProperties`, so an unset key keeps its production default. On the host, `env.d` files are
*rendered* from `basetool.env` by `render-env-d.py`; the compose environment blocks are closed allow-lists,
so a variable not named there cannot be pulled in from `basetool.env` by accident.

## 8.12 Testing

Every feature ships with tests, and Gradle is the only sanctioned test path. **Never a production
credential in a test or a local stack** — dedicated test artifacts exist for exactly this
(`.env.test`, the committed throwaway TLS material of [ADR-0139](../adr/0139-shared-committed-tls-material-for-the-test-stack.md),
a stripped realm export). Deliberately publishing a worthless artefact and leaking a real one are
opposite acts; one is not licence for the other.

**A test waits for a condition, never for a fixed time** (REQ-OPS-072): Awaitility polls with a
bound, and `RedisSubscriptions.awaitLive` (test-support) asks the Redis server whether a
subscription is live. `scripts/check-test-sleeps.py` fails `repo-lint.yml` on any other sleep in
the test sources; a wait that is itself the behaviour under test is listed with its reason in
`config/test-sleeps.txt`.

**Mutation testing runs weekly for all three applications** (`pitest.yml`: backend, frontend and
ingest, each with its own job timeout). A job passes only when PIT finished and left a non-empty
report (`scripts/check-pit-result.sh`). The backend and frontend mutate their `service` package; the
ingest mutates every concern package that holds a gate or its state — `auth`, `contract`, `edge`,
`gate`, `handoff`, `idempotency`, `limits`, `observability`, `registry`, `relay`, `store` — all but
the wiring (`assembly`, `config`), `problem` and `web` (`ingest/build-settings.properties`, REQ-OPS-037). No module declares a mutation threshold yet.

**A fix's own test is checked against the code before the fix** (`fail-before.yml`, REQ-OPS-073,
[ADR-0445](../adr/0445-a-fix-is-checked-against-the-code-before-the-fix.md)): its added or changed
unit test classes run once more with every non-test file of the pull request reset to the merge
base, and the job warns when none fails there. It is informative until a decision makes it block.

The reverse direction holds too: **nothing test-only ships.** The `test` profile lives in each
module's `src/test/resources` and the `jar`/`bootJar` tasks fail on a jar that carries one; the
shared test helpers in `test-support` reach no runtime classpath. And a test runs against what
production runs where that is cheap to arrange: the Redis integration tests start the production
image by digest (`TestImages.REDIS`, guarded against the compose file and the Quadlet unit), and
the backend's Testcontainers PostgreSQL is one container per test JVM (`TC_DAEMON=true`) of the
production image by digest (`TestImages.POSTGRES`, substituted for the JDBC URL's tag by
the backend's test `PinnedPostgresImageSubstitutor`).

Backend module coupling is measured in tests too. An ArchUnit `modules()` rule over the domain map
lets a module depend only on lower-ranked modules and its same-rank `allow` rows; today's violations
are frozen in `backend/src/test/resources/architecture/module-baseline/` and may only shrink — a new
edge fails, a fixed one must be removed from the committed file. Spring Modulith runs beside it in
test scope only, with explicitly annotated module detection: every module package declares itself
in its `package-info` (only the annotations are on the main compile classpath, `compileOnly`), its
`api` package tree is its one named interface, and its allowed dependencies are derived from the
domain map's ranks, so the two tools state one layering. **Only coupling is ever frozen;** a
security or structural rule stays a hard rule
([`module-boundaries.md`](../specs/module-boundaries.md), REQ-MOD-003…006).

**A quality gate never falls back to a default, and a guard never narrows in silence.** Each module
declares its test heap, coverage floors and PIT targets in its own `build-settings.properties`, and
configuration fails without them (REQ-OPS-037); the conventions that read them are plugins of the
`build-logic` included build that a module applies explicitly (REQ-OPS-046); a module script names
repository files from the settings directory, never through `rootProject` (REQ-OPS-047). Guards that find their subject by a path or a
listing fail when they stop seeing it — build-script input paths, recursive content scans, the DTO
mirror pairing, and a counted context shape per application (REQ-OPS-038) — so moving files or
packages cannot switch a gate off.

**The build sets the `test` profile, once.** Every Gradle `Test` task activates it, and no test class
repeats it with `@ActiveProfiles("test")`: the annotation is part of Spring's test-context cache key,
so it only splits contexts that are otherwise identical (REQ-OPS-039, guarded by a
`TestProfileConventionTest` per application).

**Test classes share their application contexts.** A test reuses a plain `@SpringBootTest` or, in
the backend, `@LeafServiceMockTest` with its one agreed set of leaf-service mocks, rather than
declaring a mock set or property of its own; security beans stay real in a shared context
(`LeafServiceMockSecurityTest`). `TestContextBudgetTest` computes every class's context-cache key
without starting a context and holds each application to a budget (REQ-OPS-041).

## 8.13 The external client exchange

Three rules hold for every exchange route, and each new resource or capability inherits them:

- **One write path.** An exchange write goes through the web's own service path — the Blueprints
  add and delete, the Lager's book-in, book-out and marking, the Hangar's create, update and
  delete — so validation, the audit event (naming the client), Materialbörse offer effects and live
  sync follow as for a web edit. It is never a second write logic. Each written entry is journaled
  in the same transaction, the guard is asked first, and the change feed's triggers catch every
  path, bulk ones included (§8.3; REQ-XCH-013, -021, -022, ADR-0218, ADR-0224).
- **Reduced authentication, own data only.** On `/api/v1/exchange/**` the acting member holds
  `ROLE_EXCHANGE_MEMBER` and the relayed capabilities, never their roles, contextual grants or an
  admin pin, and reads and writes only their own rows. The `X-Exchange-*` headers count only from
  the gateway's identity. The member's controls (`/api/v1/connected-apps/**`) answer only the
  member's browser session, so a client can never confirm, undo or revoke (REQ-XCH-001, -009, -010;
  ArchUnit rules in `ArchitectureTest`).
- **Tolerant reader, additive v1.** Within `/exchange/v1` a change only adds: unknown fields are
  ignored and reported as `UNKNOWN_FIELD` warnings, unknown enum values read as `UNKNOWN`, schemas
  stay open, a published `$id` never changes, and identifiers and cursors are opaque. A breaking
  change is `v2`, served beside `v1` for at least twelve months. The contract test fails a schema
  that shrank since the last release (REQ-XCH-026, ADR-0219).
- **Frozen across the relay, pinned at build time.** The backend surface the gateway relays to
  keeps its behaviour byte-identical (D-05). Every identifier the modules share — relay paths,
  headers, capability scopes, gate codes, the registry mirror document, the revocation and handoff
  keys — is declared once in `test-support`'s `ExchangeSeam` and each module asserts its side
  against it; the backend's answers are validated against the published schemas, every gateway
  route has a committed golden answer, the gateway's security filter order is pinned, and a pull
  request touching the exchange path needs the `e2e` label (REQ-XCH-036…-038).
- **Game-text display** follows [REQ-P4K-023](../specs/p4k-catalogue.md#req-p4k-023--every-page-shows-english-catalogue-source-text)
  across server and client rendering.
- **Game texts and game media stay with members.** A column holding a game text carries
  `@GameText` (`@GameMedia` for archive media), by content, whichever writer
  fills it. Three guards keep them from third parties: an ArchUnit rule forbids the exchange to call
  such a field's getter, a ratchet (`ExchangeFieldRatchetTest`) gives every published schema
  property a green class and walks every exchange DTO along its schema, and the gateway answers a
  backend answer with an undeclared property `502` and counts it `answer_contract_broken`
  (REQ-XCH-050, REQ-P4K-033, ADR-0344). A new outbound integration joins the first two. The one
  exception: the English display names of contracts and reputation records reach the member
  catalogue through `CatalogueDisplayNameReaderService`, the only class the rule exempts
  (ADR-0468).
- **Private surface media** have a separate admin import and member-only 3D display boundary
  under [ADR-0531](../adr/0531-private-starmap-media.md). Its handling rules include native colour,
  optical profiles, derivatives and restored backups. Neither catalogue variant may contain them.
- **The catalogue leaves in two variants, decided per value.** A catalogue domain is built as a
  `member` and a `public` variant (ADR-0465). `public` takes a value only when the P4K import
  attested it `UNENCRYPTED` for the value the column holds now (REQ-P4K-085), so a UEX or SC Wiki
  value, or one another writer replaced, never goes public; `member` adds encrypted-origin values,
  SC Wiki values and English display names. The ratchet carries each catalogue leaf's `ORIGIN`
  (ADR-0344 amendment 1); the snapshots are versioned and immutable (ADR-0466,
  [`catalogue-exchange.md`](../specs/catalogue-exchange.md)).

- **Job orders read through their own read set.** The acting member reads the job orders of the
  active units they directly belong to and their own assignee entries, decided from the database on
  every request — never the web's Profit-wide read, the cascade, a grant or the administrator's
  scope. One set of JPQL predicates (`JobOrderScope`) serves the snapshot through
  `JobOrderExchangeReadSet` and the writes' read check `JobOrderReadCheck.OWN_RELATION`; the read
  serves the fingerprint's projection unchanged plus the member's own part (REQ-OXCH-001,
  REQ-OXCH-002, ADR-0407).
- **A client creates job orders through the web's create.** The exchange calls the one create
  command (`JobOrderCreateCommand`) and the one create-options projection with the writer rule
  `DIRECT_LOGISTICIAN` — a unit the member directly belongs to and is a Logistician of, requesting
  side only — and an actor carrying the member and the client (ADR-0408), so the locks, checks,
  notices, queue frame and audit cannot drift between the channels. Unlike the bank raise, whose
  key lives on the bank's request, the create's `Idempotency-Key` lives on the order with the
  creating client and member, unique per member, client and key, and the lookup runs under a
  per-member advisory lock that the caps share; a client's create records its own audit type
  (REQ-OXCH-004, REQ-OXCH-005, ADR-0407).
- **A client's job-order writes stay visible in the web.** The shared commands record the client
  from the actor they are given — the creator on the order, the client of the comment's last write
  and of each target change — and the read DTOs name each client by its registry display name,
  read once per transaction; the created, need-change and cancel notices name the application
  through a template variant a coded parameter picks, captured when the notice is published
  ([REQ-ORDERS-078](../specs/orders-core.md), REQ-NOTIF-028).

Authority: [`external-exchange.md`](../specs/external-exchange.md) (`REQ-XCH-*`), ADR-0216 …
ADR-0221, ADR-0224 … ADR-0228, ADR-0344, and for job orders
[`orders-exchange.md`](../specs/orders-exchange.md) (`REQ-OXCH-*`), ADR-0406 and ADR-0407; the
third-party view is published from `docs/exchange/`.

## 8.14 Domain modules

The backend is cut into domain modules inside its one Gradle module (plan
[`DOMAIN_MODULARISATION_PLAN.md`](../archive/DOMAIN_MODULARISATION_PLAN.md)); every domain class lies
in a module package, and the domain map declares 35 modules
([`module-boundaries.md`](../specs/module-boundaries.md)). Five rules hold for every module:

- **One package per domain, with a rank.** A module depends only on lower ranks or on what its
  declaration allows; `kernel` and `platform` carry no domain meaning; inside a module, `api` is the
  only thing another module may use, `internal` holds the rest, and `web` holds controllers and REST
  DTOs without transactions, repositories or entities
  ([ADR-0231](../adr/0231-the-backend-becomes-a-modular-monolith-one-package-per-domain.md)).
- **Three ways to interact.** A command or query API whose writes are `MANDATORY`; an observer SPI
  owned by the lower module and called in the same transaction; an after-commit event only where the
  reaction may happen later or fail on its own. Only the owner writes its aggregate, and audit is
  always a direct synchronous call, never an event
  ([ADR-0232](../adr/0232-modules-interact-through-commands-observers-and-after-commit-events.md)).
- **Enforced by tests, not review.** ArchUnit keeps the security rules, re-keyed so a move cannot
  disarm them, and a frozen module baseline that may only shrink; security rules are never frozen;
  Spring Modulith verifies the modules in test scope only
  ([ADR-0233](../adr/0233-module-boundaries-are-enforced-by-archunit-and-spring-modulith-in-test-scope.md)).
- **Access is a policy per domain** that owns both the per-row gate and the JPQL scope fragment
  ([ADR-0236](../adr/0236-each-domain-owns-an-access-policy-over-the-scope-kernel.md)); errors are a
  sealed kernel of kinds plus per-module problem codes
  ([ADR-0235](../adr/0235-errors-are-a-sealed-kernel-of-kinds-and-per-module-problem-codes.md)).
- **Guards before moves.** No class, controller, template, script or path moves before the Phase 0
  guards are green and each is proven able to fail once; a move pull request is mechanical and
  keeps the authorization matrix byte-identical (plan §6).

The REST API follows the modules by hard cut
([ADR-0234](../adr/0234-the-api-is-re-cut-by-hard-cut-with-a-forced-app-update.md), §8.5); with the
app discontinued, a cut is an ordinary atomic deploy (ADR-0269). The Gradle extraction of the
exchange and the bank is struck (plan §5.8). The debt this closed is §11.9.

### External source identity and evidence

Source presence, successful local application and player relevance have independent completeness
states. An incomplete fetch or a rejected local row cannot prove absence. Strong identity
conflicts suppress the affected cleanup; aliases and names never override an existing different
UUID. Duplicate convergence archives both original records, delegates user references to their
owning modules, and retains retired local ids through persistent redirects.

Enrichment records distinguish physical/cargo/UI geometry, micro-SCU/SCU, source build and
requested relationship state. They remain game-source evidence under the area's decided P4K
precedence. [REQ-DATA-032…038](../specs/data-persistence.md) and
[ADR-0349](../adr/0349-external-catalogue-identity-presence-and-application.md) are canonical.

The MATERIAL/ITEM workspace uses the shared reader contract of
[orders-core.md](../specs/orders-core.md). Its paged query and counts, concrete reads and live-room
probe use the same audience. Observed unit relationships retain concrete history reading through
current legitimate unit reach; [ADR-0356](../adr/0356-job-orders-use-profit-hierarchy-responsibility-and-participation.md)
owns that boundary. The producer panel and reduced external Exchange remain separate.

## 8.15 Material contribution consistency

Current stock coverage, outstanding promises and historical contribution credit are separate
facts. Inventory owns the physical quantity and its current grants; JobOrder owns the explicit
unit credit and capacity reconciliation. All affected material scopes are planned before
physical lot/row locks, including initially empty sets and connected corrections. The normal
stock or demand action applies credit before any necessary reduction and projects its final
state. Independent materials and personal notes retain independent edit scopes.

[REQ-ORDERS-024](../specs/orders-material-claims.md) and
[ADR-0360](../adr/0360-material-promises-track-uncovered-demand-and-explicit-provision.md) own the
rules; [data persistence](../specs/data-persistence.md), [audit](../specs/audit.md) and
[observability](../specs/observability.md) own their respective contracts. Retained credited-subset
history is not evidence of a complete original provision or its actual quality. The shared
read gate and Inventory write gate stay independent; no money/Bank workflow is implied.

## 8.16 The live time of a patch change

A patch change's effects touch only what was created or started before its live time; anything
later is a post-patch fact and stays
([ADR-0381](../adr/0381-the-live-time-decides-what-a-patch-change-touches.md)). The creation time
of a stock row is that criterion, so no write may blur it: from the latest live time on, the
write-time merge skips every older row (REQ-PATCH-004), and the Lager learns the cutoff through the
SPI `inventory.api.StockMergeCutoff` the `patchchange` module implements. The trigger itself is one
transaction that takes the history's advisory lock first and lets each effect lock its own rows in
id order ([ADR-0380](../adr/0380-the-patchchange-module-records-patch-changes-and-runs-their-effects.md)).
Right after the history it holds the Profit hierarchy's lock exclusively, so no order write runs
beside it, every path that locks a row the trigger also locks takes the hierarchy first, and the
effects run in one fixed order
([ADR-0461](../adr/0461-the-patch-change-trigger-holds-the-profit-hierarchy-exclusively.md)).
The stock wipe is the transaction's one stock plan and follows the common resource order of every
stock write, its lots needing no lock under the exclusive hold; it is a game fact, so an earmarked
order with invalid responsibility does not refuse it
([ADR-0382](../adr/0382-patch-effects-are-excepted-from-the-invalid-responsibility-gate.md)).
For money the same criterion reads the ledgers: the Bank reset offsets the balances from the
postings before the live time and the aUEC orders book what the facts before it still hold, so
both keep every later booking
([ADR-0384](../adr/0384-the-currency-wipe-resets-the-bank-as-of-the-live-time.md)). An earlier
wipe's reset and shortages count at that wipe's live time, so a later wipe never takes the same
money twice; after a standalone Bank reset since the live time the Bank reset offsets nothing,
because that reset already zeroed the money of the live time. The currency wipe takes the order guards and the purchasing deals before the Bank's
request locks, and every account and then every holder last, the order every Bank decision
follows (REQ-BANK-063).
A relocation is the one write that changes a row's location in place: it keeps every earmark,
pledge and offer, advances the row's version, and runs once per member under the history's shared
lock, the hierarchy lock and the lot locks in ascending order; until it ran, the member's rows and
ships from before the live time are locked against everyone but the member and admins
([ADR-0383](../adr/0383-a-patch-change-relocation-moves-stock-in-place.md)).
The contract lives in [`patch-change.md`](../specs/patch-change.md).
