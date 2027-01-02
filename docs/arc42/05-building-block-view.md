# 5. Building block view

> **JobOrder implementation scope:** All order kinds use the existing Profit hierarchy and shared workspace. [REQ-ORDERS-024](../specs/orders-material-claims.md) owns material contribution verification. The JobOrder module owns [aUEC operation identity, ledger effects and corrections](../specs/orders-auec.md) and uses `admin.api.TransferFeePolicy` for exact fees. The [optional Bank adapter](../specs/orders-auec-bank.md) joins `JobOrderBankPort` and `JobOrderBankEffects` with Bank's public linked-payment interfaces in the existing application composition.

## 5.1 Level 1 — the whitebox of the whole system

```
  internet ── :80/tcp, :443/tcp+udp ──► kernel redirect (nftables)
                                 │ → :8080 / :8443 in the host network namespace
                                 ▼
      ┌──────────────────────────────────────────────────────────────────┐
      │ edge (nginx-unprivileged) — TLS 1.2/1.3, HTTP/1.1 · 2 · 3        │
      └───┬──────────────────┬────────────────┬────────────────────────┬─┘
          │ mutual TLS 1.3 to the loopback publishes of each upstream
          │ profit-base      │ profit-base    │ ingest.*               │ grafana.*
          │ .online          │ .online/auth   │                        │
          ▼                  ▼                ▼                        ▼
    ┌──────────┐      ┌─────────────┐    ┌────────┐               ┌─────────┐
    │ frontend │      │  keycloak   │    │ ingest │               │ grafana │
    └────┬─────┘      │ SPI · theme │    └───┬────┘               └─────────┘
         │ WebClient  └──────┬──────┘        │ service            + prometheus · loki · tempo
         │ + bearer          │ OIDC · SPI    │ token                alertmanager · blackbox
         ▼                   ▼               ▼                      exporters — the monitoring plane
    ┌─────────────────────────────────────────────────────────────────┐
    │ backend                                                         │
    └──────┬──────────────────────────┬───────────────────────────────┘
           ▼                          ▼
    ┌────────────┐             ┌────────────┐              ┌─────────────┐
    │ db-backend │             │   redis    │              │ db-keycloak │
    └────────────┘             └────────────┘              └─────────────┘

    acme (lego): writes edge-certs, answers HTTP-01 from edge-acme-webroot
```

The drawing shows the request path only; `redis` stands for `redis-shared`. Beside it: the frontend and ingest use `redis-shared` too, and the frontend alone uses `redis-session` for its sessions; the
frontend and backend reach keycloak (OIDC, the admin API) and keycloak's SPI calls the backend back;
keycloak alone owns `db-keycloak`.

The connections behind the edge run over **fourteen** container networks, each named for what it
joins (`net-db-*`, `net-redis-*`, `net-backend-*`, `net-acme-egress`, `net-monitoring-core`,
`net-monitoring-scrape`, `net-monitoring-redis`, `net-blackbox-v6`). The edge itself joins none: it
reaches frontend, ingest, Keycloak and Grafana on ports they publish on host loopback, and every
internal connection is mutual TLS 1.3 with per-service P-384 leaves (REQ-SEC-093). Apart
from `net-monitoring-core` and `net-monitoring-scrape` each joins a small named set — usually one
pair, plus a data store's exporter; `net-monitoring-redis` holds Prometheus and the two Redis
exporters alone — and a
container reaches exactly the containers it shares a network with. The units are in
[`quadlet/systemd/`](../../quadlet/systemd/).

| Building block | Responsibility | Deliberately does **not** |
| --- | --- | --- |
| **kernel redirect** (`inet basetool_edge`, host nftables) | Hand `:80`/tcp and `:443`/tcp+udp to the edge's unprivileged ports, and limit the edge's own outbound traffic to its upstreams' loopback ports (ADR-0439) | Terminate TLS, hold a key or rewrite the client address |
| **edge** (nginx-unprivileged) | TLS 1.2/1.3 termination for three vhosts plus Keycloak under `/auth`, HTTP/1.1, HTTP/2 and HTTP/3, per-vhost rate limits, deny rules, header rewriting, the `X-Forwarded-*` family from the peer address it sees itself | Hold any application logic or state |
| **acme** (lego) | Issue and renew the certificates the edge serves | Serve traffic |
| **frontend** | Render the UI, hold session state, drive live update | Talk to PostgreSQL or the Keycloak Admin API; contain business rules |
| **backend** | The whole domain: REST API, persistence, authorisation, scheduled work | Serve HTML; be reachable from the internet at all — its callers are the frontend, the ingest gateway and the Keycloak SPI (ADR-0268) |
| **ingest** | Gate, limit and relay the exchange API for approved clients (§5.5); stage a returned draft in Redis for a one-time browser pickup | Own a database or save anything itself |
| **keycloak** | Identity, OIDC tokens, the Discord provider and guild/role gate, the KRT theme, the device-grant consent for exchange clients and the `basetool-exchange` admin extension | Store domain data |
| **db-backend / db-keycloak** | Two separate PostgreSQL instances | Share a cluster — a Keycloak upgrade must not be able to touch domain data |
| **redis-session** | The Spring Session store, reached by the frontend alone on its own network (ADR-0388); beside the sessions it keeps, under the same prefix and with an expiry of their own, what a member has yet to confirm: order-money drafts and held change sets of an application | Hold anything another service reads |
| **redis-shared** | The live-sync and notification pub/sub fanout, the ingest handoffs, the exchange registry mirror and the gateway's byte-bounded exchange partition (ADR-0221) — one instance on three separate networks | Be a cache of record for anything that matters |

## 5.2 Level 2 — inside `backend`

The [surface design](../adr/0532-bind-surface-revisions-per-system.md) assigns optional private
materials to `starmap`. It obtains Build and object facts through `catalogue.api` and keeps
upload staging, revision management and channel reads separate from the catalogue. The design
remains disabled pending implementation and acceptance.

Layered, with the direction enforced by ArchUnit rather than by convention:

`controller` → `service` → `repository` → `model`

| Package | What lives there |
| --- | --- |
| `controller` | REST endpoints, `@PreAuthorize`, `@Valid`, RFC 7807 problem responses |
| `service` | Business rules, transactions, audit recording; the **scoping** kernel (`RequestScopeResolver`, `AccessGateService`) lives in the `scope` module since P4-6 |
| `repository` | Spring Data JPA; fetch strategies that keep the no-N+1 rule |
| `model` | JPA entities, `@Version`, the OrgUnit hierarchy |
| `dto` / `mapper` | Records on the boundary, MapStruct between them and entities |
| `task` | Scheduled jobs |
| `integration` | Outbound third parties — `UexClient`, `scwiki`, the RSI loaner article's `LoanerArticleClient`, scmdb's `ScmdbDataClient` — on the blocking `RestClient` from `platform.api.RestClientConfig` (JDK HTTP client, no WebFlux; ADR-0204), through its external builder that refuses non-external addresses (REQ-SEC-081); the primary builder is `KeycloakService`'s |
| `metrics` / `health` / `logging` | `basetool_*` business metrics, health indicators, MDC enrichment |
| `filter` / `annotation` / `validation` / `util` / `web` / `exception` / `config` | The usual Spring surface |

These layer packages were cut into domain modules (the
[domain modularisation plan](../archive/DOMAIN_MODULARISATION_PLAN.md), §5.1); since 2026-10-12 every domain
class lies in a module package and the table above describes the roles the layers had. The business gauges are published per module (`platform.api.BusinessGaugeSource`, one `…BusinessGauges` bean in each owning module's `internal`); `app.internal.BusinessMetricsCollector` only schedules them. The
**domain map** [`backend/src/test/resources/architecture/domain-map.txt`](../../backend/src/test/resources/architecture/domain-map.txt)
is the source of truth for its target module and that module's rank: every class is assigned there
by the first matching rule, and a class no rule assigns fails the build
([`module-boundaries.md`](../specs/module-boundaries.md), REQ-MOD-001/002).

The first module package is `audit.api`, the audit module's published interface (plan §5.3): the
`AuditRecorder` every other module records through, and the vocabulary `AuditEventType` (one enum
per area behind a sealed interface, [ADR-0430](../adr/0430-the-audit-event-types-are-one-enum-per-audited-area-behind-a-sealed-interface.md)),
`AuditDomain` and `AuditDetails`. Recording stays a direct call inside the business transaction
(`MANDATORY`), never an event. The recorder's implementation `AuditService`, the `AuditEvent`
entity, its repository, the viewer and the retention purge lie in the module's `api`, `internal` and
`web` packages (umbrella step 2).

The domain events live in their publisher's `<module>.api.events` package (plan §5.2, §5.3); there
is no central `event` package. Every listener runs after commit (`@TransactionalEventListener`),
so the reaction may happen later or fail on its own, and none records an audit row for the mutation
that published the event (REQ-AUDIT-007). Sixteen modules publish today:

| Package | Events |
| --- | --- |
| `notification.api.events` | `NotificationEvent`, the contract every notification-producing event implements, the `OrgUnitRef` it carries, `NoticeEvent`, the plain event the newer producers build from their parts, and the `ActorRef` that names who acted |
| `identity.api.events` | `DiscordRegistrationPendingEvent`, `DiscordRegistrationDecidedEvent`, `UserApprovalDecidedEvent`, `MemberDepartedEvent` (consumed by the exchange departure) |
| `privacy.api.events` | the three `AccountDeletionRequest…Event`s (transitional module, plan §7.6) |
| `bank.api.events` | `BankBookingRequestEvent` and its created, updated, confirmed, rejected, cancelled and notices-reconciled records; `BankAccountResponsibleAssignedEvent`; and `BankNotices`, the factory of the approval, grant, direct-booking and holder notices (REQ-BANK-057…060) |
| `joborder.api.events` | `JobOrderCreatedEvent`, `JobOrderUpdatedByRequesterEvent`, `JobOrderClosedEvent`, and `JobOrderNotices`, the factory of the reassigned, finished, assignee and withdrawn-claim notices (REQ-ORDERS-041…044) |
| `supply.api.events` | `SupplyNotices`, the factory of the donation pledged, received, declined and withdrawn notices (REQ-SUP-016) |
| `purchasing.api.events` | `PurchasingNotices`, the factory of the need released / closed, delivery recorded / decided, settlement overdue, pause / resume and delegate appointed / revoked notices (REQ-PUR-024) |
| `materialexchange.api.events` | `MaterialExchangeInterestRegisteredEvent`, `MaterialRequestFulfillmentSignalledEvent`, and `MarketNotices`, the factory of the offer-gone and request-withdrawn notices (REQ-MARKET-021, -022) |
| `exchange.api.events` | `ExchangeInstallationConnectedEvent`, `ExchangeBulkUndoAppliedEvent`, and `ExchangeNotices`, the factory of the suspended, activated, update-required and capability-removed notices and the entity id and coded parameter of every switch notice (REQ-XCH-040, -041) |
| `mission.api.events` | `MissionNotices`, the factory of the mission notices: rescheduled, cancelled, deleted, reminder, started, checked in, participant added / removed / left, never ended, end recorded, responsibility assigned (REQ-MISSION-021…027), a route's plan changed (REQ-TRADE-176), a unit's ship assigned or unassigned (REQ-HANGAR-005), a ship leaving a unit with its cause (REQ-HANGAR-006) |
| `operation.api.events` | `OperationNotices`, the factory of the payout paid out / unmarked and operation completed notices (REQ-MISSION-028, -029) |
| `inventory.api.events` | `InventoryTransferredToUserEvent`, `InventoryTransferredFromUserEvent` and the `TransferredLot` they list (REQ-INV-055), and `InventoryNotices`, the factory of the booked-out-by-somebody-else notice (REQ-INV-056) and of the low-stock notice a timed producer raises (REQ-NOTIF-030) |
| `orgunit.api.events` | `OrgNotices`, the factory of the seat-holder-without-KRT-Member and member-departed notices (REQ-ORG-029, -030) |
| `admin.api.events` | `HangarNotices`, the factory of the hangar and blueprint notices: fitted marks reset, hangar or blueprints changed by an admin (REQ-HANGAR-007, -008), loadouts lost with a ship (REQ-LOADOUT-055) |
| `loadout.api.events` | `LoadoutNotices`, the factory of the notice that a patch change cleared active loadouts (REQ-LOADOUT-047) |
| `refinery.api.events` | `RefineryNotices`, the factory of the order-ready, order-ready-cleared and changed-by-somebody-else notices (REQ-REFINERY-023, -024) |

An event either notifies, supersedes the notices of its entity (REQ-NOTIF-018), or reconciles one notice for named members (REQ-NOTIF-023, ADR-0244); a new notice may replace its recipient's unread one of the same type and entity (REQ-NOTIF-017, ADR-0245). The publishing services and the listeners sit in their modules' `internal` packages. `OrgUnitRef` stays with the
notification contract rather than the kernel, because it carries the org-unit module's
`OrgUnitKind`.

The Phase 1 re-homings (plan §7.3) added three more: `kernel` (handle anonymisation, the handle
scrubber and the generic `FuzzyNameMatcher`), `orgunit.api` (`BereichLeadershipRole`) and
`orgunit.web` (the Bereich-leader and Grand-Admiral request bodies). The org-unit services report
no leadership change to another module: the rank is the only record of a seat (REQ-ROLE-006). The
exchange's row records are nested in the
repositories that produce them, the catalogue's `ShipTypeMapper` maps ship types, and
`AuthHelperService` no longer delegates to `OwnerScopeService`: callers ask the scope API
directly.

The former `support` package is gone (plan §7.3, P1-9). Its domain-free helpers are kernel
types (`OptimisticLock`, `StringNormalization`, `LikePatterns`, `Quality`, `RequestMemo`,
`FirstAtCommit`, which retires in-memory state ahead of every other step of a commit, `Roles`,
`Permissions`, `ProblemResponseFactory` and its `AppProblemProperties`); the access core and the
request settings form the `platform` module (`platform.api`: `AuthenticatedSubject`,
`SubjectAuthentication`, `OrgUnitContextualAuthority`, `ClientAttribution`, the refused-subject
window, the resilient Redis listener container and the shared rate-limit, role-scope and
authorities-cache settings, and `DatabaseMigrationCommand`, the backend's second entry point:
`BackendApplication` started with the argument `migrate` runs only Flyway in a context of its own
and exits, which is the one-shot migration step of REQ-DATA-051; `platform.internal`: the metric
client list, the body limit and the schema's one Flyway configuration);
every other helper sits in `<module>.internal`, or in `<module>.api` when another module uses it
(for example `inventory.api.StockRow`, `livesync.api.LiveSyncTopic`,
`catalogue.api.QuantityTypeRounding`, `orgunit.api.StaffelMembershipResolver`). `mission`
publishes one command (`MissionCommands`); its section-version counters and peer redaction are
internal, and the mapper's viewer-access seam `MissionViewerAccess` sits beside `MissionMapper` in
`mapper`. The helpers stay
dependency leaves — they may use only each other, the entity model and the repositories
(`ArchitectureTest.LEAF_HELPER_CLASSES`).

Phase 2 (plan §7.4) moves whole domains out of the layer packages, each into
`<module>.api` (what other modules use), `<module>.internal` (entities, repositories, services,
mappers no other module needs) and `<module>.web` (controllers and their REST DTOs):

| Module | `api` | `internal` | `web` |
| --- | --- | --- | --- |
| `dashboard` | — (publishes nothing) | `Announcement`, `AnnouncementRepository`, `AnnouncementService` | `AnnouncementController`, `AnnouncementDto`, `AnnouncementMapper` |
| `admin` | `SystemSettings` (setting read, system flag write), `TransferFeePolicy` with immutable `RateSnapshot` (ADR-0358) | `ConfiguredTransferFeePolicy` (one rate parser, explicit-basis whole-aUEC fees), `SystemSetting`, its repository, `SystemSettingService`, `SystemSettingMapper`, the setting records | `SystemSettingController`, `SystemController`, `PingResponse` |
| `exchange` | `ActingMemberAuthorities`, `IngestGatewayProperties`, the problem codes and the two events | the relay services, gates, mirrors and feed readers, the 17 entities and 17 repositories, `ActingMemberFilter`, the change-source transaction manager, the sandbox guard, the retention tasks, the job-order fingerprint worker and window run; the relay wire records in `internal.dto` | the eight relay controllers under `/api/v1/exchange`, the registry and bulk-undo administration, `ConnectedAppsController` |
| `personalinventory` | — (publishes nothing; the account deletion reaches the module through its `UserErasureParticipant`) | `PersonalInventoryItem`, `PersonalInventoryLocationType`, the repository (with the selectable-location queries of REQ-P4K-039), `PersonalInventoryItemService`, the mapper and records, `PersonalInventoryLocationOption` | `PersonalInventoryController`, `AdminPersonalInventoryController` |
| `navigation` | — (a leaf: publishes nothing, since the frontend reaches it over REST; the account deletion reaches the rows through the `app_user` cascade) | `NavigationPreferences` (the per-member root), the repository, `NavigationPreferencesService` and its transactional `Writer`, the metrics and gauge, the export section and merge participant, the request and response records | `NavigationPreferencesController` |
| `bank` | `BankConflictException`, `BankProblemCode`, `BankAmounts`, `BankBookingRequestType`, the booking-request events, `BankLinkedPayments` and `BankLinkedEffectHandler` ([ADR-0357](../adr/0357-optional-auec-bank-effects-use-a-thin-composition-adapter.md)), the access policy `BankAccessPolicy` with `BankActor`, `BankActors` and its decision types (ADR-0352), and `BankPatchLabels` (the label port `patchchange` implements) | the Kartellbank (entities, ledger, booking requests, audit trail, PDF formats, ledger task), the policy's implementation `BankAccessRules`, and the org-unit side behind `OrgUnitBankAccessService` | the eight Kartellbank controllers, `OrgUnitBankController` |
| `supply` | the need and donation status enums, `SupplyProblemCode` and its exception, `NeedPriceAudience` (the SPI `purchasing` implements), `SupplyPatchLabels` (the label port `patchchange` implements) and the notices | `SupplyNeed`, `SupplyDonation`, `SupplyUnitSetting`, their repositories, the need, donation, settings, unit-setting and stats services, `SupplyAccessPolicy`, `SupplyMapper`, `SupplyBusinessGauges` and the export, erasure, merge and person-search participants | `SupplyNeedController`, `SupplyDonationController`, `SupplyStatsController`, `SupplyStateController`, `SupplyAdminController` |
| `purchasing` | the deal, tranche, delivery, partner, risk-class and pause vocabulary, `PurchasingProblemCode` and its exception, and the notices | the settings, delegate, partner, pause, deal, tranche, delivery, settlement, state and report services, `PurchasingAccessPolicy`, `PurchasingDealAssembler`, the nine entities and their repositories, the bank and need observers, `SettlementOverdueNoticeProducer`, `PurchasingBusinessGauges` and the export, merge and person-search participants | the deal, partner, delegate, report, state and admin controllers under `/api/v1/purchasing` |
| `materialexchange` | the two after-commit events | the offer and request entities, repositories and DTOs, the board services, `MaterialExchangeOfferRatchet` (the Lager's `StockChangeObserver`) and `MaterialExchangeStockOfferLookup` (its `StockOfferLookup`) | `MaterialExchangeController`, `MaterialRequestController` |
| `refinery` | `RefineryDraftBuilder` (the exchange's refinery draft), the screenshot-extract and draft records, the problem codes | `RefineryOrderService` (create, update and cancel), `RefineryOrderQueryService` (the reads, also the blueprint craftability's `CraftabilityYieldSource`), `RefineryOrderStoreService` (completion), `RefineryImportService`, `RefineryAccessPolicy`, the import settings and the store requests, `RefineryMissionFinance` (the mission's `MissionFinanceContributor`), `MissionRefineryOrderRelease` (the mission's `MissionDeletionObserver`) and `RefineryOrderMissionCache` (the per-transaction memo behind `mapper.RefineryOrderMissionLookup`) | `RefineryOrderController`, `RefineryImportController` |
| `traderoute` (rank 10) | `RouteRequest` with its parts and vocabulary, and `TradeRouteProblemCode` with its exception, the SPI `LatestPatchChange`, which the patch-change module implements, and `MissionRouteOverviews`, from which the operation reads the routes of its missions | the framework-free engine core `internal.engine` with its `RouteQuery` and the admission rules; `RouteDataKeeper`, which keeps one `RouteData` per data version (offers, terminals and the geometry of `travel`) while the switch is on, read through `catalogue.api.TradeCatalogueReader`; `RouteRequestResolver` and `RouteShipResolver`, which turn a request into the query or refuse it; `internal.job`, which runs route jobs in lanes and keeps them in the shared store (ADR-0473); `internal.edit`, which turns an edit of a route into such a job (REQ-TRADE-044); `internal.saved`, `internal.shared`, `internal.unit` and `internal.mission`, the routes of a member, a share code, an org unit and a mission, where `mission.api` hands over the mission and its crew board; `internal.flight`, the route a member or a mission's fleet flies, with its progress, edits and history (ADR-0479), which hands the prices met on the way to `catalogue.api.MemberTradePrices`; `AnswerPriceRanges`, which adds today's price ranges from `catalogue.api.TradePriceRanges` to every answer with a route (ADR-0504); `internal.rating`, the members' reports about stops, which follow a moved starmap object through `catalogue.api.StarmapObjectReassignmentParticipant`; `TradeRouteProperties` (its settings); `TradeRouteSwitch`, which reads `traderoutes.enabled` and owns the setting (`admin.api.ModuleOwnedSettings`), and `TradeRouteSettingsService` | `TradeRouteGate`, which closes every controller of the module while the switch is off unless it carries `@AnswersWhileSwitchedOff`; the state, the admin side, the member's stop overheads, the route jobs and the flights |
| `travel` (rank 3) | `TravelGeometrySource`, which hands out the current `TravelGeometry`; the geometry answers the `TravelLeg` between two `TravelPlace`s; `ShipDrives`, the effective drive of a ship; the SPIs `StoredShipDrives`, which the loadout module implements, and `MemberShips`, which the hangar implements | `TravelGeometryKeeper`, which builds, versions and replaces the geometry from `catalogue.api.TravelCatalogueReader`; the framework-free `internal.geometry` (paths, distances, and the search over the jump tunnels past what is avoided or too small) and `internal.time` (the two-stage model); `internal.drive` (the drive table and the fit rule); `TravelProperties` | — |
| `joborder` | the problem codes, `ProductionAllocationException`, `JobOrderAuditLabel`, the order events, the exchange read ports `JobOrderExchangeReads` and `JobOrderExchangeReadSet` with `JobOrderRelation` (REQ-OXCH-001…003), the create port `JobOrderCreateCommand`, which creates a client's aUEC order at most once per key (REQ-OXCH-004) and within the caps it refuses with `JobOrderClientCreateCapException`, the caps port `JobOrderClientCreateCaps` with the member's figures against them (REQ-OXCH-009), the creator retention `JobOrderCreatorRetention`, which clears a client create's member and key once the order left the client set (REQ-OXCH-010) | the order, item, production, handover, claim (also the stock projection's `ClaimBucketSource`) and demand services, `JobOrderEditor` (common order edits, ADR-0287), material promise/provision coordination and authorized provision-choice projection ([REQ-ORDERS-024](../specs/orders-material-claims.md)), Bank-free money commands, ledger and identity history ([REQ-ORDERS-057…067](../specs/orders-auec.md)), `JobOrderAccessPolicy` (also the Lager's `EarmarkTargetPolicy`), the integrity task, its own repositories and the request DTOs | `JobOrderController`, `JobOrderHandoverController`, `JobOrderMaterialController`, `JobOrderSupportController`, `MaterialClaimController`, `MaterialContributionController`, `MaterialCollectionController`, `JobOrderItemStockController`, the order money controllers |
| `mission` | `MissionCommands` (`detachFromOperation`), the read SPI `OperationSummaryProvider` (the operation module implements it), `MissionFinanceContributor` and `MissionDeletionObserver` (the refinery module implements them), `MissionReferences` (the refinery reads a mission's reference through it), `MissionLoadoutReader` (the ships of an unfinished mission with the chosen or else the active loadout, REQ-MISSION-040) | the mission, structure, participant, timeline and finance services, `MissionLoadoutChoiceService` (the choice of a loadout for a unit, REQ-MISSION-040), `MissionCircle` with `MissionCircleRooms` (who reads a mission's loadouts and hears of them; they implement `loadout.api.MissionCircleShips` and `MissionCircleLiveSync`), `MissionEditor` (the edit module every timeline, roster and structure edit runs through, ADR-0287), `MissionAccessPolicy`, the viewer-access service, the section counters, the peer redaction, the hangar's `ShipLeavesMissionsObserver` and the catalogue's `JobTypeDesignationObserver` implementations, `MissionOperationSummaryCache` (the per-transaction memo behind `mission.api.MissionOperationLookup`), its own repositories and the request DTOs | `MissionController` (calls the mission, timeline, participant and structure services for their sections, ADR-0286), `MissionUnitLoadoutController`, `MissionFinanceEntryController`, `MissionTemplateController` |
| `reputation` (rank 7, [ADR-0455](../adr/0455-member-reputation-is-its-own-module-keyed-by-faction-and-scope.md)) | `ReputationPatchReset` with its `ReputationResetCount`, the patch change's reputation reset (REQ-PATCH-019); it publishes no event, it reads the ladders through `catalogue.api.ReputationLadders` and the unit reach through `scope.api` and `orgunit.api`, hears `AccountErasedEvent` and `OrgUnitMembershipChangedEvent` (REQ-ORG-033), and the account deletion reaches the rows through the `app_user` cascade | `MemberReputation`, its repository, `MemberReputationService` (the member's and the admin's reads and writes, REQ-REP-002, REQ-REP-003), `ReputationUnitOverviewService` (the unit overview, REQ-REP-007), `MemberReputationSharings` (the Kartell-wide sharing, REQ-REP-008), `ReputationUnitLiveSync` (the `reputation-units` broadcast), `ReputationPatchResetService`, the request and response records, `ReputationBusinessGauges`, the export section and merge participant | `MemberReputationController` (`/api/v1/reputation/me`), `ReputationUnitOverviewController` (`/api/v1/reputation/units/overview`), `MemberReputationSharingController` (`/api/v1/reputation/me/sharing`), `AdminMemberReputationController` (`/api/v1/reputation/admin/users/{userId}`) |
| `loadout` (rank 8, [ADR-0490](../adr/0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md)) | `LoadoutProblemCode` and its exception `LoadoutRefusedException`, and `LoadoutPatchReset` with its `LoadoutResetCount`, the patch change's reset of the active marks (REQ-LOADOUT-023); `ShipOutfitReader` with `LoadoutChoice` and `ShipOutfit`, the drive and cargo of up to ten ships (REQ-LOADOUT-044); `LoadoutChoiceGuard`, which checks and locks a chosen loadout for the mission module, and the interfaces that module implements: `ChosenLoadoutObserver` (what a deletion ends, REQ-MISSION-040), `MissionCircleShips` (who reads the loadouts of a mission's ships, REQ-LOADOUT-033) and `MissionCircleLiveSync` (REQ-LOADOUT-048) | `Loadout`, its repository, `LoadoutService`, `ActiveLoadoutService` and `LoadoutEquipmentService` (every write locks the ship first through `LoadoutShips`, REQ-LOADOUT-001, REQ-LOADOUT-002, REQ-LOADOUT-005), `LoadoutResolver`, the one resolution against the port tree (REQ-LOADOUT-024), `LoadoutSwapService` and `LoadoutMoveService` for parts carried between slots (REQ-LOADOUT-006, REQ-LOADOUT-018), `LoadoutNoteService` for the private notes (REQ-LOADOUT-009), `LoadoutCalculationService` with its value groups for the calculator (REQ-LCALC-003 to REQ-LCALC-005), `LoadoutItemReassignment` for item merges, `LoadoutConditions` and `LoadoutImportObserver` for what an import made stale (REQ-LOADOUT-022), `ShipLoadoutEffects` for the hangar's ship changes (REQ-LOADOUT-019, REQ-LOADOUT-026), the requests and records, `LoadoutBusinessGauges` and the export, erasure and person-search participants | `LoadoutController` (`/api/v1/loadouts`), `LoadoutSlotController` (`/api/v1/loadouts/{loadoutId}`), `LoadoutCalculationController` (`/api/v1/loadouts/ships/{shipId}/calculation`), `LoadoutNoteController` (`/api/v1/loadouts/{loadoutId}/notes`), and one controller each for the candidates of a slot, the comparison, the marks of the hangar, the loadouts of a unit's overview, of a mission and of the member hangar, the share, the shared loadout, both kinds of reports and the sharing bans |
| `sharing` (rank 4, [ADR-0494](../adr/0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md)) | `ShareCodes` (starts, reads and ends a share of a target known by `ShareKind` and id, and refuses a banned member with `SharingProblemCode`), `SharingBans` (sets, lifts and lists the sharing bans), `ShareLookup` (opens a code within the member's budget), `ShareCode`, and the interface `ShareKindOwner` that the module of a kind implements (REQ-TRADE-088, REQ-TRADE-090, REQ-LOADOUT-037) | `Share`, its repository, `ShareCodeGenerator` (`SecureRandom`), `ShareCodeService`, `ShareLookupService` with `ShareLookupMetrics`, `SharingProperties`, `SharingBanService`, the gauge of the bans, the export sections and the merge participants | `ShareCodeController` (`/api/v1/share-codes/lookup`) |
| `starmap` (rank 4, [ADR-0481](../adr/0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md)) | the stock-source SPI `MapStockSource` with its sections, rows and pages (REQ-MAP-020) | `StarmapService`, which builds the star systems' map objects from `catalogue.api.MapCatalogueReader` and the jump connections from `SystemGraphSource`; their kinds (`MapObjectKind`), standing and marks (`MapObjectStanding`) and bodies (`BodyGroups`); `StarmapStockService`, which combines the stock sources at a place and names the places with stock (REQ-MAP-020, REQ-MAP-021); `StarmapOfferService`, which ranks the places that trade a commodity or item (REQ-MAP-024); `StarmapProperties` (REQ-MAP-009…011); `measure.MeasurementService` with its budget and metrics (REQ-MAP-001…007) | `StarmapController` (`/api/v1/starmap`), `StarmapMatchController` (its filters, within the budget of REQ-SEC-033), `MeasurementController` (`/api/v1/starmap/measurements`) |
| `leadership` | — (publishes nothing) | `LeitungViewService` and the Leitung DTOs (ADR-0331) | `LeitungController` (`/api/v1/leadership`) |
| `patchchange` (rank 12, [ADR-0380](../adr/0380-the-patchchange-module-records-patch-changes-and-runs-their-effects.md)) | `PatchChangeWrites` (marks a trigger's and a relocation's writes for the exchange feed), `PatchChangeLabels` (the label lookup the feeds read), the home-location gate `HomeLocationGate` (a `platform.api.SessionGate`, [ADR-0385](../adr/0385-session-gates-are-one-spi-the-domains-implement.md)) and its `HomeLocationGateCheck`, the exchange resource's ports `PatchChangeExchangeReader` / `PatchChangeExchangeWriter` with their `PatchChangeExchangeView`, the codes `HOME_LOCATION_REQUIRED` / `RELOCATION_PENDING` and the choice's `HomeLocationChoiceRefusedException` (REQ-PATCH-050…053); the `exchange` reaches it through one `allow` row | the `PatchChange` record with its options and effect counts, the trigger with its all-or-nothing transaction and the `PatchEffect` seam (today `RefineryCancellationEffect`, which drives `refinery.api.RefineryPatchCancellation`, `StockWipeEffect`, which drives `inventory.api.StockPatchWipe`, `materialexchange.api.MaterialExchangePatchWipe`, `supply.api.SupplyPatchWipe` and `joborder.api.JobOrderPatchWipe`, `ShipWipeEffect`, which drives `hangar.api.ShipPatchWipe`, `CurrencyWipeEffect`, which drives `joborder.api.JobOrderCurrencyWipe` and then `bank.api.BankCurrencyWipe`, [ADR-0384](../adr/0384-the-currency-wipe-resets-the-bank-as-of-the-live-time.md), `ReputationResetEffect`, which drives `reputation.api.ReputationPatchReset`, `LoadoutResetEffect`, which drives `loadout.api.LoadoutPatchReset`, and `HomeLocationPromptEffect`), the wipe groups over catalogue types with their exceptions (`WipeGroupTypes`, `WipeSelection`) and the preview's survey, the history and label correction, `PatchChangeMergeCutoff` (the Lager's `StockMergeCutoff`, [ADR-0381](../adr/0381-the-live-time-decides-what-a-patch-change-touches.md)), `PatchChangeLabelDirectory` (also the order history's `JobOrderPatchLabels`, the donation lists' `SupplyPatchLabels` and the booking-request views' `BankPatchLabels`), the home-location phase (`HomeLocationPhases`, `HomeLocationPhaseEnd`), the once-only in-place relocation `MemberRelocations` over `inventory.api.StockRelocation` and `hangar.api.ShipRelocation`, the relocation lock `RelocationLocks` (the Lager's `StockRelocationLock` and the hangar's `ShipRelocationLock`, [ADR-0383](../adr/0383-a-patch-change-relocation-moves-stock-in-place.md)), the pending-relocation gauge and the live sync of the admin room | `AdminPatchChangeController` (`/api/v1/patch-changes/admin`), `HomeLocationController` (`/api/v1/patch-changes/me/home-location`) |

The ship picker uses `ShipOutfitReader.cargoOf` to check stored cargo without resolving drives
when the active and factory outfits both lack room (REQ-TRADE-017).

The route module adds loading advice after ranking. `RouteLoadingChecks` compares the actual
lots with the market, ship and freight grid data. The in-app stop carries the advice
([ADR-0526](../adr/0526-check-packing-after-route-selection.md)).

The Leitung DTOs stay in `internal`, because its service returns them: a moved domain's `web`
depends on its `internal`, never the reverse ([`module-boundaries.md`](../specs/module-boundaries.md),
REQ-MOD-006).

The exchange is the first module whose lower neighbours had to stop naming it: the security
configuration takes the acting-member filter from `platform.api.ActingMemberFilterProvider`, the
blueprint upload preview hands the exchange envelope to `blueprint.api.BlueprintEnvelopeReader`, and the
token converter, the account deletion and the blueprint source names ask
`platform.api.ClientDirectory`; all three SPIs are implemented in `exchange.internal`. The relay
headers are platform vocabulary (`platform.api.ActingMemberHeader`). The relay surface itself is
frozen (D-05): `exchange-relay.openapi.json` and the wire records did not change.

The mission module also owns the org-unit template aggregate and its lifecycle, described in
[REQ-MISSION-035 and REQ-MISSION-037](../specs/mission-templates.md) and [ADR-0376](../adr/0376-mission-templates-have-one-owner-and-revision.md).

`operation` followed: `OperationController` in `operation.web`; the operation, finance and payout
services, the payout-status entity and repository, the finance and payout DTOs and
`OperationAccessPolicy` in `operation.internal`. The policy (bean `operationAccessPolicy`) is the
first access policy taken out of the scope hub (ADR-0236): the operation endpoints, the operation
live-sync room and the payout ledger check ask it instead of `OwnerScopeService`. Deleting an
operation detaches its missions through the mission module's first published command,
`mission.api.MissionCommands#detachFromOperation` (`MANDATORY`), instead of writing `Mission`
rows itself. Since P3-8a `Mission` references its operation by id (`Mission.operationId`, the
same `operation_id` column and foreign key): what a mission DTO shows of the operation, its id and
name only (REQ-MISSION-034), comes through the mission-owned read SPI
`mission.api.OperationSummaryProvider`, which `operation.internal.OperationSummaryReader`
implements with one projection query, and the per-transaction memo `MissionOperationSummaryCache`.
The SPI's record `MissionOperationReferenceDto` and the memo's interface `MissionOperationLookup`
sit in `mission.api`, because the mapper reads them. So a page of missions costs one statement for
its operations whatever its size. The SPI also tells whether the caller may link a mission to an
operation, by the operation's edit rule (REQ-MISSION-034). `Operation.missions` is a read-only
join-column view. The mission DTOs carry that record as `operation` without a further mapping, so
the `Operation` entity, its status, repository, mapper and DTOs sit in `operation.internal` and
`OperationAccessPolicy` owns the JPQL scope fragment of the operation queries; the OpenAPI document
describes the mission's `operation` with the operation lookup's `OperationReferenceDto` schema.

The refinery side follows the same pattern since P3-8b. `RefineryOrder` references its mission by id
(`RefineryOrder.missionId`, the same `mission_id` column and foreign key) and `Mission` no longer
holds its orders. What an order shows of its mission comes from the mission module's read API
`mission.api.MissionReferences` through the per-transaction memo `RefineryOrderMissionCache`, so a
page of orders costs one statement for its missions whatever its size. What the mission's finance
totals take from the orders comes through the mission-owned `MissionFinanceContributor`, which
`RefineryMissionFinance` implements, and deleting a mission releases its orders through the mission's
`MissionDeletionObserver` (`MANDATORY`). Since P4-3 the refinery's entities, repository, mapper
and request records sit in `refinery.internal` and the order DTOs in `refinery.api`. The
operation, which ranks above the refinery, reads the orders for its finance and payout views
through the refinery-owned `refinery.api.RefineryOrderFinanceReader` (the orders' figures and DTOs,
and the profit per mission), implemented by `RefineryOrderFinanceReads` with the repository and
mapper it always used; `MissionFinanceSummaryDto` lives in `operation.internal`. The catalogue asks
whether a location is in use through its own `catalogue.api.LocationUsage`, which the hangar (ships)
and the refinery (orders) implement, so it names neither repository. `RefineryAccessPolicy` owns
the JPQL scope fragment of the order queries.

The catalogue moved in part since P4-5 (plan §7.6). Its thirteen cached services map the entity
to its wire record inside their own read-only transaction and cache that record, so no cache holds
an entity of the catalogue. The six records no model class embeds (`CityDto`, `OutpostDto`,
`PoiDto`, `TerminalDto`, `StarSystemDto`, `RefiningMethodDto`) and the two name helpers other
modules call (`BlueprintNameNormalizer`, `MaterialNameCanonicalizer`) sit in `catalogue.api`; the
sync infrastructure (`SyncCoordinator`, `SyncChunkWriter`, `SyncReportService`), the UEX, SC Wiki
and P4K feed records (`catalogue.internal.uex`, `.scwiki`, `.p4k`), the sync report entity and its
repository and the integration properties sit in `catalogue.internal`. The P4K import there is an
orchestrator (`P4kImportService`) that hands the kinds in dependency order to `P4kReconcilers`, one
reconciler per catalogue kind sharing `P4kRowMatcher` over the rows each kind loads once into a
`P4kRowIndex`, behind the upload gate `P4kUploadGate`, followed by the paint links and the ship
loadout trees of ships and of items (`LoadoutTrees`, `ShipLoadoutTrees`, `ItemLoadoutTrees`),
which point at the rows the base kinds matched (the loadouts streamed in a second pass,
REQ-P4K-040, REQ-P4K-041, REQ-P4K-101, ADR-0457), and the orphan sweep `P4kSweeper`; `P4kImportReportService` and `P4kReviewService` serve the run list, the change
reports and the review list; its model of the catalogue is `catalogue.internal.p4k`
(REQ-P4K-001…016), and the streaming reader of p4kx's reduced Basetool catalogue, the one format
the import reads, is `catalogue.internal.p4k.reduced` (REQ-P4K-082, ADR-0446). Beside the stat
base values, `P4kItemStatReconciler` writes an item's shield, quantum drive, suit and vehicle armour and resource flow facts through `GameItemFactWriter` into `game_item_fact` (REQ-P4K-111). The lists of an item follow one rule in `P4kItemListReconciler` (REQ-P4K-003): `P4kFireModeReconciler` stores a weapon's values per fire mode and ammunition in `game_item_weapon_mode` (REQ-P4K-030, ADR-0449), `P4kDefaultMountReconciler` the default mounts in `game_item_default_mount` (REQ-P4K-084) and `P4kItemPortReconciler` the ports an item's definition declares in `game_item_port` (REQ-P4K-112). The grouped review workspace and per-kind proposal providers are described in REQ-P4K-049. The starmap tree (`StarmapObject`) is imported by `P4kStarmapReconciler`,
with the player storage the game registers for each object (`P4kReducedStorage`, REQ-P4K-083),
`P4kStarmapLinker` links the nine UEX location tables to it through `StarmapPlaceRows`, each row as
`StarmapLinkRun` and `StarmapCandidates` decide (REQ-P4K-060 names the rows that open no case), and
`StarmapAdminService` serves the admin's visibility overrides and manual links (REQ-P4K-034…038).
`StarmapStorageProposals` lists the storage places those registrations and the live UEX cities and
stations (`UexStoragePlaceRows`) propose and records an admin's final dismissal; an admin confirms
one by creating the place, and neither the UEX sync nor the import creates one (REQ-P4K-086,
REQ-P4K-036, ADR-0450, ADR-0480). Both write one thing of a place, its reference to a city and a
station: the import through `P4kStoragePlaceFollower`, the sync through `UexScheduler`, each by the rule
of `UexStoragePlaceRows` (REQ-P4K-036). When the game changes the GUID of a place's object,
`StarmapGonePlaces` finds the new object beyond doubt and `StarmapObjectMover` moves its GUID and game
data onto the place's row and redirects the absorbed one (REQ-P4K-116).
`P4kStoragePlaceReview` opens a review case for a storage place whose player storage the game no
longer offers, and its hide hides the places through `LocationService` (REQ-P4K-088).
`catalogue.internal.correction` holds the corrections of single P4K values: `P4kCorrectionOverlay`
applies the live ones to the parsed catalogue before `P4kReconcilers` reads it, which knows nothing
of them, `P4kCorrectionRunSettlement` records what each did and settles its review cases, and
`P4kCorrectionService` serves the curators' writes (REQ-P4K-091…095, ADR-0454).
The catalogue supplies member pages with applied correction markers. The blueprint module
reads corrected recipes through `catalogue.api.BlueprintCorrectionReader`. The overview groups
by variant family and a personal entry resolves its exact product (REQ-INV-012, REQ-P4K-108).
`catalogue.internal.correction.scmdb` reads scmdb's list for the imported build through
`ScmdbDataClient`, the fourth outbound client, keeps the list in force (`ScmdbSync`), maps it onto
`SCMDB` corrections at every APPLY before the overlay (`ScmdbCorrections`, `ScmdbMapper`) and serves
the curators' disables (`ScmdbService`, REQ-P4K-096…099, ADR-0456).
`GameItemAdminService` serves the admin's hide of a game item as not obtainable, a state of its own
that the item pickers and `SelectableGameItems` read beside the P4K retirement (REQ-P4K-048,
ADR-0373). `OfferedShipTypes` is the one rule which ship types the pickers offer (a P4K GUID, neither
hidden nor retired, no concept ship) and which a member may hold (offered, or a concept ship that
is not hidden); `ConceptShips` gives the concept mark and the type status (REQ-P4K-080, -081,
ADR-0404, ADR-0420). The shops
(`Shop`, `ShopItem`) are imported by `P4kShopReconciler`, `P4kShopLinker` links each to a UEX
terminal at or around its place (`ShopPlaces`) by name, tie-break or alias (`ShopTerminalNames`,
`ShopTerminalTieBreaks`, `ShopTerminalAliases`), and `ShopAdminService` serves the admin's
manual links; `ItemCatalogueDetailsService` shows an item's shops as "available at"
(REQ-P4K-042…044). After the faction reputations, `P4kFactionLinker` links each to a UEX faction
by its name, else by the name of a game faction that rates it (`UexFactionMatches`), and
`FactionLinkAdminService` serves the admin's manual links (REQ-P4K-110). `P4kDefaultMountReconciler` stores an item's editable and fixed default mounts
per vehicle (`GameItemDefaultMount`), which the Lager's turret group reads (REQ-P4K-084,
REQ-INV-029). `P4kFuelCapacityReconciler` stores each fuel tank's capacity
(`GameItemFuelCapacity`, REQ-P4K-100), and `P4kShipFuels` sums a ship's hydrogen and quantum fuel
over the tanks of its default loadout before the ships are reconciled (REQ-P4K-031).
`P4kMiningLaserReconciler` stores each mining laser's throttle minimum and modifiers
(`GameItemMiningLaser`, REQ-P4K-105), which a mining laser blueprint's recipe shows.
`P4kLoadoutValueReconciler` keeps one table per kind of value a ship loadout adds up, such as a
cargo grid's capacity (`GameItemCargoGrid`, REQ-P4K-119), each through a `P4kItemValueReconciler`.
`P4kFactoryPartReconciler` keeps the same values for the parts player ships mount that are no
`game_item` (`LoadoutFactoryPartRow`, REQ-P4K-123, ADR-0501).
`P4kReducedCargoGrids` derives the container sizes a ship's cargo grids take from the grids it
mounts and the freight containers `P4kCargoContainers` picks from the space the cargo items occupy
(`P4kCargoBox`, REQ-P4K-104, ADR-0459).
`P4kBlueprintPoolReconciler` stores the blueprint pools with their slots, total weight and the
contracts that draw from them (`BlueprintPool`, REQ-P4K-106).
`P4kContractReconciler` and `P4kContractScenarioReconciler` store the contracts and sub contracts
with their texts, rules and lists, and the contract scenarios with their reward tiers
(`GameContract`, `GameContractScenario`, REQ-P4K-109).
`P4kResourceTypeReconciler` stores the resource types with their default cargo containers
(`ResourceType`, REQ-P4K-113).
`P4kCargoLoadingReconciler` stores the game's cargo loading times and fees (`CargoLoadingRule`,
REQ-P4K-120).
`P4kItemTagReconciler` stores the tags of each item's attachment (`GameItemTags`), and the loadout
ports keep the tags they offer beside those they require (REQ-P4K-102).
These three keep one row per item and share `P4kItemRowReconciler`, which owns the unknown-value
report, the completeness guard, the comparison, the writes and the sweep of unlisted items; each
supplies its table, how it reads an item's value (`P4kItemReading`) and how a row holds it.
`LoadoutFitRule` judges a catalogue item against a ship's loadout port by type, size and tags, and
`ShipLoadoutService` serves a ship type's ports by path and the items each port takes, for the
hangar loadouts (REQ-P4K-103, ADR-0458).
`P4kReputationReconciler` imports the game's reputation standings, scopes, contexts
and faction reputations (`ReputationStanding`, `ReputationScope`, `ReputationContext`,
`FactionReputation`), each kind through `P4kGuidRows`, which matches by GUID and resolves the links
between them, and keeps the scopes released contracts grant each faction; the reader reads only
those fields of `projections.contracts` (REQ-P4K-089, ADR-0452). It hands the perk lists and the
game's factions (`ReputationPerkList`, `GameFaction`) to `P4kPerkListReconciler` and
`P4kGameFactionReconciler` (REQ-P4K-090). The loaner matrix lives in
`catalogue.internal.loaner`: the weekly read of the
RSI loaner article through `LoanerArticleClient`, the third outbound client; the kept revisions
with their texts, the administrators' mappings and pair overrides; and the application of a
revision as a whole with the matrix's share of the concept mark. The hangar reads the revision in
force only through `catalogue.api.LoanerGrants` and `PossibleLoanerTypes`
([`hangar-loaner-matrix.md`](../specs/hangar-loaner-matrix.md),
[ADR-0419](../adr/0419-the-rsi-loaner-article-is-the-only-loaner-source.md)). The kernel types
`AbstractEntity` and `PageResponse` lie in `kernel` since 2026-10-12, and the catalogue's entities,
enums, DTOs, repositories and validation types followed (P4-5 part 2): 69 in `catalogue.api`, which
publishes the entities as the foundation modules do (§5.2 of the plan), and 32 in
`catalogue.internal`; whatever an `api` type depends on lies in `api` too, because the layers inside
a module must stay acyclic. The module is whole since P4-5 part 3: the 21 controllers sit in
`catalogue.web`, the services, mappers and the two HTTP clients (`UexClient`, `ScWikiClient`) in
`catalogue.internal` (the ones other modules call, such as `MaterialMapper`, `LocationMapper` and
`QualityTierService`, in `catalogue.api`). Three platform types left the layer packages for
`platform.api` on the way: `CentralMapperConfig`, `ResponseSizeLimitInterceptor` and
`AuthHelperService`.

The inventory (the Lager) moved since P4-1: `InventoryItemController` sits in `inventory.web`, and
`inventory.internal` holds the Lager services (item, aggregation, allocation, checkout, org-unit
change, stolen mark), `InventoryAccessPolicy` (also the `BookInPolicy`), `InventoryStockCommands` (the `StockCommands`
implementation), `InventoryStockReads` (the `StockReads` implementation), `InventoryEarmarkTargetCache`,
`StockViewerAccessService`, `InventoryStockDecisions` (each stock rule of a book-out, an Umbuchung, a
split and a lot rebooking as a pure function returning a refusal value, which the web services and the
published commands both adapt; REQ-INV-065, ADR-0284), `LotRows` (the one primitive that splits a
part off a row and lowers or deletes the source, keeping the earmarks, donations and the
Materialbörse observer in step; REQ-MARKET-013),
`InventoryCraftableStock` (the blueprint's `CraftableStockSource`),
`InventoryOrgUnitReconciler` (the org-unit module's `FirstMembershipObserver`), its GDPR participants, the
three repositories, `InventoryItemMapper`, `InventoryItemCatalogService` (the `StockItemCatalogue`) and the
request and read DTOs. `inventory.api` publishes what other modules use: `StockCommands`,
`RebookCommands` (a member's own lot between personal and a pool, implemented by
`InventoryRebookCommands`; REQ-INV-060, ADR-0277), `StockReads`
(the exchange's lots, the stock earmarked to a job order as `LinkedStockRow` or Lager DTOs, the rows the
Materialbörse offers), `StockItemCatalogue`, `InventoryItemDto` with its two allocation DTOs and the
projection rows. The other modules see a Lager row as `StockRow`, a read-only live view of the managed row (getters, the two reservation sums and the order slice), and change it only through `StockCommands`, which take the row's id and act on the managed instance the caller already holds, so locks, the persistence context and the optimistic version are the row's own. The three entities (`InventoryItem`, which implements `StockRow`, and the two allocations) lie in `inventory.internal` with `InventoryAllocations` and `InventoryAuditLabels` (P4-1 part 3, option A2, confirmed by the owner 2026-10-12; `StockWriteOwnershipTest`, `StockRowViewCharacterisationTest`, `ExchangeStockWritePathCharacterisationTest`). Four more
seams lie in `inventory.api` as well: `StockViewerAccess` (inventory row authority, read by `InventoryItemMapper`), `OrderLinkedStockRows` (the material rows
the job order's stock projection reads), and the records the job-order and mission repositories return, `JobOrderEarmark` and `MissionEarmark`.

The blueprint controllers, including the catalogue administrator’s alias review queue, sit in `blueprint.web`, and
`blueprint.internal` holds the personal and default blueprint services, the command service behind
`PersonalBlueprintCommands`, the import and its [alias review](../specs/blueprint-import-name-matching.md), the craftability, the product resolution and the variant
families, `BlueprintAccessPolicy`, the default-blueprint grant observer and provisioning task, the two
mappers, the default-blueprint and alias entities and repositories, the DTOs only the blueprint
controllers use, and its four GDPR participants. No layer class names any of them, so the move closed
no package cycle. `PersonalBlueprint`, `PersonalBlueprintRepository`, `BlueprintSource`, the import
preview, entry, suggestion and status DTOs, the create request and response and `BlueprintOwnerProduct` lie in
`blueprint.api` (umbrella step 10), because the exchange (feed, write, undo and demand services, the draft and resolve
services) and the job order's blueprint-owner service read them directly; the repository is published there rather than
behind a read API (plan §7.6).

The scope kernel moved in part since P4-6 (plan §7.6). `scope.api` holds the request-scope kernel and
the scope hub: `RequestScopeResolver`, `ScopePredicate`, `OrgUnitStampingService`,
the scope kernel's JPQL fragments no longer live here: each aggregate's fragment sits beside its repository in the module's `api` (`MissionScope`, `ShipScope`, `JobOrderScope`, `InventoryScope`) or in its access policy (refinery, operation), and `ScopeFragmentsGoldenTest` pins all six, `OwnerScopeService` (bean `ownerScopeService`) and `AccessGateService`,
beside the problem codes. `scope.internal` holds `ScopeActiveOrgUnitProvider`, which implements the
`platform.api.ActiveOrgUnitProvider` SPI for the logging MDC, and the member's stored choice of the
active org unit (`ActiveOrgUnitChoices`, table `member_active_org_unit`, REQ-ORG-031), which
`scope.web.ActiveOrgUnitChoiceController` serves. `OrgUnitCascadeService` moved to
`orgunit.api` as a prerequisite, because the scope kernel calls it. `CustomJwtGrantedAuthoritiesConverter`
stays in `service` until the identity module takes `UserReconciliationService`, which the converter
calls to reconcile the user behind each token.

The identity module moved in part since P4-7 slice a (plan §7.6). `identity.api` publishes the Keycloak
client (`KeycloakService`, `KeycloakTrustSupport`, `KeycloakUserDto`), the access filter
`SecurityConfig` registers (`PendingApprovalAccessFilter`), the consent gate `TermsAcceptanceGate`
(a `platform.api.SessionGate` the platform's `SessionGateAccessFilter` runs, ADR-0385) and the
registration request and result records beside the events; `identity.web` holds the role, terms and
Discord-existence controllers, `identity.internal` their services, mappers and DTOs. The member's
profile setting „Meine Home Location“ (`member_home_location`) is the identity module's too: the
patch-change relocation sets it through `identity.api.HomeLocationPreference`, and the frontend's
stock booking, refinery store and add-ship dialog read it as their default location
([REQ-PATCH-030…033](../specs/patch-change.md)). `RestClientConfig`
lies in `platform.api`, which `KeycloakTrustSupport` needs. `UserService`, `UserRegistrationService`,
`UserReconciliationService` now lie in `identity.api` (P4-7 slice c); `User`, `Role`, their repositories and `UserDto` / `UserReferenceDto`
followed with the org-unit module (umbrella steps 6 and 7). The calls out of the identity module are inverted through identity-owned SPIs:  `UserService` reaches the org-unit
membership services only through `identity.api.MembershipOperations`, which
`orgunit.internal.OrgUnitMembershipOperations` implements as a pass-through (it also sets the initial flags of a
new Spezialkommando member; the seam names no org-unit type and has no type parameter),
`identity.api.AccountErasure` (the registration flow's deletion, implemented by the GDPR orchestrator),
`identity.api.ErasedAccountRegister` (the erasure register the deletion writes and the
reconciliation reads, REQ-DATA-048), `platform.api.AccountPresence` (which actor ids have no account
left, implemented by `identity.internal.UserAccountPresence`, REQ-DATA-047) and
`identity.api.CallerUserProjection` (what of a user the caller may see, implemented by
`AdminOrSelfUserProjection`); the user queries themselves carry no unit scope, since the member
directory is organisation-wide (REQ-ORG-017). `CustomJwtGrantedAuthoritiesConverter` lies in `scope.api`, because the exchange calls it.

The org-unit module (rank 4) owns the Staffeln, Spezialkommandos, Bereiche, the Organisationsleitung, Kommandogruppen and the memberships:
the entities, repositories, DTOs and services other modules call lie in `orgunit.api`, the departure notifier, the membership operations
and the recipient directory in `orgunit.internal`, the eight controllers in `orgunit.web`. Two placements follow the dependency direction
rather than the names: `UserMapper` lies in `orgunit.api` (it reads memberships, and `orgunit` may depend on `identity`, not the reverse),
and `OrgUnitKind` and `SquadronReferenceDto` lie in the kernel, which lets `notification` and `identity` name them. `MeController` lies in the composition root (`app.web`), which may depend on every module it reads; the former `UserController` is split by the module that owns the data (`UserProfileController` and `MemberMembershipController` in `orgunit.web`, the announcement read marker in `dashboard.web`, the bank member searches in `bank.web`, the payout preference in `mission.web`, the blueprint sharing in `blueprint.web`, the account removal in `privacy.web`, the identity-only rest in `identity.web`), with the shared searches in `orgunit.api.UserDirectoryService` and `identity.api.UserReferenceSearchService`; the registration queue (`DiscordRegistrationAdminController`) lies in `identity.web` and the rejected-registration retention in `identity.internal`, which deletes accounts through the `AccountErasure` SPI; only the merge endpoint (`DiscordRegistrationMergeController`) lies in `privacy.web`. The module baseline is empty. `privacy.api` holds the GDPR services, the deletion-request entity and the data-export and person-search
types; the module is dissolved into `identity` with the GDPR SPIs, not before.

The platform modules reach the domains only through SPIs they own and the domains implement
(plan §5.3); Spring injects the implementations, so the platform names no domain class:

| SPI (owner) | Asked for | Implemented by |
| --- | --- | --- |
| `audit.api.ActorHandleResolver` | the actor handle an audit row snapshots | identity (`UserActorHandleResolver`) |
| `audit.api.RetentionParticipant` | the audit trails outside the audit module that the retention run also purges, after the activity domains | bank (`BankAuditService`) |
| `notification.api.RoleRecipientDirectory` | global-role holders, role holders within an org unit, the catalogue spelling of a role code | identity (`UserRoleRecipientDirectory`) |
| `notification.api.OrgUnitRecipientDirectory` | org-unit appointments, leadership and current functional writers | orgunit (`OrgUnitMembershipRecipientDirectory`) |
| `notification.api.NotificationCauseGuard` | whether an actionable event and its cleanup still apply before grouped Inbox delivery ([ADR-0245](../adr/0245-group-recipients-time-based-notices-and-muting-extend-the-notification-engine.md)) | joborder (`JobOrderActionNoticeGuard`) |
| `notification.api.AccountRecipientDirectory` | grant holders and responsible holders of a bank account | bank, org-unit side (`OrgUnitBankRecipientDirectory`) |
| `platform.api.ActiveOrgUnitProvider` (platform) | the org unit for the `orgUnitId` MDC field | scope (`ScopeActiveOrgUnitProvider`) |
| `platform.api.ClientDirectory` | whether a client id is a configured ingest gateway or a registered exchange client, for the bounded client label | exchange (`ExchangeClientDirectory`) |
| `platform.api.UserReassignmentParticipant` | a module's part of the admin account merge: the member-referencing columns it holds, those that follow the member (with their unique-key remainder) and those that stay with the act; it can refuse the merge, and the rows it moves feed the `USER_MERGED` audit row in participant order | inventory, hangar, refinery, personalinventory, navigation, blueprint, orgunit (two), orgchart, mission, joborder, materialexchange, bank, supply, notification, exchange; audit, operation, identity declare staying columns only |
| `orgunit.api.FirstMembershipObserver` | a member's first org-unit membership gained or last one lost, inside the membership change | inventory (`InventoryOrgUnitReconciler`, which re-stamps the member's shared Lager rows) |
| `bank.api.BookingRequestPurposeObserver` | how a purpose-bound booking request ended (confirmed, rejected, cancelled), inside the bank's transaction (REQ-BANK-063) | purchasing (`PurchasingRequestObserver`) |
| `supply.api.NeedLifecycleObserver` | a need released for purchase, withdrawn or fulfilled, inside the supply transaction | purchasing (`PurchasingNeedObserver`) |
| `supply.api.NeedPriceAudience` | who may read a need's maximum price and purchase progress beyond the raising unit | purchasing (`PurchasingNeedPriceAudience`) |
| `catalogue.api.LocationUsage` | whether any row of a module still references a location, so the catalogue refuses to delete it; the first usage by position that says yes names the refusal | hangar (`ShipLocationUsage`), refinery (`RefineryLocationUsage`) |
| `catalogue.api.ShipTypeStatusObserver` | a ship type's status changed by a catalogue trigger (a concept mark set or lifted, REQ-P4K-081), inside the trigger's transaction | hangar (`HangarTypeStatusLiveSync`, which refreshes the open unit overviews), exchange (`ExchangeShipTypeStatusFeed`, which re-announces the type's ships in the ship feed, REQ-XCH-017) |
| `catalogue.api.ItemSelectabilityObserver` | items a catalogue write outside an import started or stopped offering (an admin's hide, a review, a merge, an SC Wiki or UEX sync), once per write and inside its transaction (REQ-LXCH-003) | loadout (`LoadoutItemSelectability`, which announces the loadouts that hold them and refreshes their owners' pages) |
| `catalogue.api.LoanerGrantsObserver` | a catalogue trigger (concept mark, override, revision, mapping, pair override, ship-type merge) moved the loaner grants, after the status observers and inside the trigger's transaction, with the concept types it regranted since its lock (`LoanerGrantsLock`); the totals it returns go into the trigger's own audit event (REQ-HANGAR-036) | hangar (`HangarCatalogueLoaners`, which reconciles the owners of the regranted and the moved types through `LoanerHoldings`, every member a ship-type merge may concern, and sends one notice per member; `HangarLoanerGrantsLiveSync`, which refreshes the open unit overviews of every unit holding a concept ship of a regranted type, REQ-HANGAR-013) |
| `catalogue.api.LoanerImpactPreview` | what applying a waiting loaner matrix revision would do to the members' loaners, for the dry run (REQ-HANGAR-037) | hangar (`HangarLoanerPreview`) |
| `platform.api.UserErasureParticipant` | a module's part of the account deletion: its rows removed, reassigned to the fallback admin or unlinked, by phase (`DELETE`, `REASSIGN`, `UNLINK`) and position, inside the deletion's one transaction; the counts it returns feed the deletion's audit rows | materialexchange, inventory, hangar, personalinventory, blueprint, notification (`DELETE`); mission, refinery (`REASSIGN`); mission, joborder, supply (`UNLINK`) |
| `platform.api.HandleAnonymisationParticipant` | a module's part of the granted Art. 17 handle anonymisation: the handle snapshots of its tables replaced by the sentinel, by position, inside the anonymisation's one transaction; the counts it returns feed the marker rows, and a participant records its own marker | audit (`AuditHandleAnonymisation`), bank (`BankHandleAnonymisation`), joborder (`JobOrderHandleAnonymisation`) |
| `platform.api.PersonalDataExportSection` | a module's part of the Art. 15 / Art. 20 data export: the `Section` records (position, key, the data subject's right marker, ADR-0414, statement, scrubbed and exempted columns, and the processing — activity, retention rule, sources — the export's Art. 15(1) information is built from, ADR-0413) that select the member's own rows and the member's own acts on other members' or the organisation's records, without the other person (ADR-0415); `PersonalDataExportRegistry` (privacy) orders them by position and `DataExportService` runs them; `PersonalDataExportColumnCoverageTest` holds every column of the member's tables to a section or a reason (ADR-0412) | identity, orgunit, scope, catalogue, inventory, hangar, exchange, personalinventory, navigation, blueprint, notification, mission, operation, refinery, joborder, materialexchange, bank, supply, purchasing, patchchange, audit (`*ExportSections`; the acts of bank and purchasing in `*ActExportSections`) |
| `platform.api.PersonMentionSource` | a module's part of the admin person search: the text columns of its tables that can name a person (`Target`: area, table, column, id column, link kind) and the ones it exempts; `PersonMentionRegistry` (privacy) orders the union and `PersonSearchService` builds its one statement from it | every module that owns a text column (`*MentionSource`), and the platform's `SchemaHistoryMentionSource` |

> **The `navigation` module** (ADR-0298, map #2800). It holds a user's deliberate navigation and
> dashboard choices under one root row per member and a version counter per section, in
> `navigation.internal` and `navigation.web` and without an `api` package (REQ-UI-032,
> REQ-UI-034). It stores the favourites, the hidden pages, the order, the appearance (desktop mode, shortcut switch and the start page per mode), the phone tab bars and the member and the admin dashboard (two tables per mode: the layout with its version and the instances with their option versions), and it resets all of it in one transaction that moves every version on (`NavigationResetWriter`). It depends
> on no domain module: it stores entry keys and checks only their format, while the frontend's
> entry registry knows each key's permission and asks for the deletion of keys the user may no
> longer see. Account deletion removes the rows through the `app_user` foreign key
> (`ON DELETE CASCADE`) of the root, not through `identity` or a `UserErasureParticipant`; it takes
> part in the data export and the account merge as a `PersonalDataExportSection` and a
> `UserReassignmentParticipant` (REQ-SEC-058, REQ-SEC-046), both in `platform.api`. Access is
> owner-only and not audited. Its declaration follows REQ-MOD-006
> ([`module-boundaries.md`](../specs/module-boundaries.md)).

> **The `traderoute` module** (rank 10) validates requests, plans and edits routes, and manages the
> member's stop overheads, saved, shared, unit and mission routes, stop ratings, personal and
> mission flights, and the gauges. The planner limits distinct commodities aboard each ship
> on each leg ([ADR-0523](../adr/0523-limit-distinct-commodities-per-ship.md)). Its engine is a framework-free
> core of the module, fed by an in-memory snapshot per data version and run as Redis-held route jobs
> in a search lane and a fast lane ([`trade-routes.md`](../specs/trade-routes.md), REQ-TRADE-032,
> REQ-TRADE-039…044; [ADR-0472](../adr/0472-the-route-search-is-pure-java-without-a-native-solver.md),
> [ADR-0473](../adr/0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md)). Its
> data jobs, its audit domain `TRADE_ROUTE`, its switch and its live-sync rooms are REQ-TRADE-165…186;
> the exchange family is [`trade-routes-exchange.md`](../specs/trade-routes-exchange.md).

> **The module `travel`** (rank 3) holds the positions, obstructions and waypoints of the starmap
> objects and the system graph in the memory of each replica (`TravelGeometrySource`), rebuilt after
> the commit of a change that `catalogue` announces (`TravelDataChangedEvent`); trade routes and the
> starmap compute on it. **The module `starmap`** (rank 4) serves the map objects, their details,
> trade and shops and the filters, measures the way between them on that geometry, each under a
> request budget of its own (`SubjectBudget`, REQ-SEC-033), and reads stock through an SPI that `inventory`, `personalinventory`, `hangar` and `refinery` implement
> ([`starmap.md`](../specs/starmap.md);
> [ADR-0481](../adr/0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md)).

> **The `loadout` module** (rank 8, above `hangar` and `blueprint`) owns hangar ship loadouts, their
> entries, private notes and active mark, the calculator, sharing, reports and the views for the two
> circles in REQ-LOADOUT-033. It reads a unit's ships through `hangar.api.UnitOverviewShips` and
> updates open overviews through `UnitOverviewLiveSync`. Trade routes and the exchange read loadouts
> through `loadout.api`
> ([`hangar-loadouts.md`](../specs/hangar-loadouts.md), REQ-LOADOUT-025, REQ-LOADOUT-026;
> [ADR-0490](../adr/0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md)).

> **The `sharing` module** (rank 4) owns the share codes, their lookup budget and the sharing ban.
> Both `loadout` and `traderoute` implement `sharing.api.ShareKindOwner` to resolve their own targets
> and end a member's shares
> ([ADR-0494](../adr/0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md)).

## 5.3 Level 2 — inside `frontend`

Mission writes use focused participant, leadership, unit/crew, frequency, plan and core adapters.
`BackendApiClient` owns complete-operation resilience and bounded binary transfers; the wire-record
and default-message pilots are deterministic build outputs. Canonical contracts: REQ-FE-029,
REQ-FE-032, REQ-FE-037 and [ADR-0369](../adr/0369-frontend-operations-own-completion-and-wire-resources-are-derived.md).

The frontend is packaged by domain (plan §5.9, F4, REQ-FE-032): each of the 21 domains of the
evidence table plus `shell` (landing, legal pages, manifest, client-error beacon, licence report)
has up to three packages, and the kernel has nine. `DomainPackageLayoutTest` fails on a main class
anywhere else.

| Package | What lives there |
| --- | --- |
| `<domain>.web` | The domain's Thymeleaf page and fragment endpoints, AJAX mutation endpoints that return fragments, and its view shaping (`MissionDetailModelBuilder`, `BankDashboardViewAssembler`, view rows such as `RefineryListRow`); every controller lives here |
| `<domain>.model` | The domain's hand-mirrored DTO records, marked `@DtoMirror` so the DTO contract tests find them wherever they live, its form objects and view models |
| `<domain>.client` | One typed backend client per domain (`AuditBackendClient`, `NotificationBackendClient`, …): a thin `@Service` over `BackendApiClient` that owns its domain's backend paths, passes every runtime value as a URI-template variable and returns typed records; a controller reaches the backend only through its domain's client (plan F3, `TypedBackendClientTest`) |
| `<domain>.web` page reader | Pilot in `joborder.web` (`JobOrderPageReader`, ADR-0291): one read per page above the typed client, returning an immutable page record with the defaults, the logged `SectionFallback` fallbacks and the parallel load inside; the controller only maps the record into the model (`REQ-FE-036`) |
| `kernel.backend` | The backend seam — `BackendApiClient` with its catalogue cache and URI-template verbs for every verb, `BackendErrorMapper` (the one mapping of a failed call, a sealed `Outcome`), `BackendSideChannels` (the SSE relay and the live-sync probe), `CatalogueCacheEviction`, `WebClientConfig` with Resilience4j, the outbound relays (org unit, client IP, locale, logging), Reactor context propagation, `ParallelPageLoader`, the ingest handoff |
| `kernel.security` | `SecurityConfig`, the access gates (role sync, terms gate), `Roles`, CSP, Trusted Types and security headers, the login and logout handlers, the monitoring and management port security |
| `kernel.session` | `RedisSessionConfig`, `SessionTypeAllowList`, the fault-tolerant serializer and same-request repair, session metrics and cookie settings — all on the auto-configured connection to the session store |
| `kernel.redis` | `SharedRedis`, the frontend's second connection, to the shared Redis that carries live sync and the ingest handoff (ADR-0388) |
| `kernel.layout` | `UsesLayoutModel`, `LayoutContextLoader`, the layout advices and `ModuleImportMap`, which renders each page's import map of content-hashed module URLs (REQ-FE-035) |
| `kernel.web` | `GlobalExceptionHandler`, `BackendErrorResponses`, `RelayParams`, binding and string normalisation, the request contexts (correlation id, client IP, active org unit), MVC and locale configuration, the template beans `moneyFormat`, `relativeDays`, `markdown` and `handles` |
| `kernel.livesync` | `/ws/sync`, the handler, the Redis fanout and presence |
| `kernel.observability` | Request logging, log masking, the startup banner, metric names, tracing and observation filters |
| `kernel.model` | `PageResponse`, `PayoutPreference`, the ingest handoff types, `BackendEnumAsString`, `DtoMirror` and the reference DTOs several domains share (`UserReferenceDto`, `SquadronReferenceDto`, `MaterialReferenceDto`, …) |

The `navigation` domain holds the entry registry (`NavigationRegistry`, the one list of pages, tabs
and groups with their gates), the personalisation reads and relays, the phone tab-bar and start-page
resolvers and the redirects of the former URLs; the `dashboard` domain holds the frontend's mirror of the backend's widget catalogue (ADR-0326),
the board reader and one fragment endpoint per widget, declared with `kernel.web`'s
`@FragmentController` (REQ-UI-026, REQ-UI-032, REQ-UI-034).

The `starmap` domain serves the page and hands out the backend's map system by system; the map itself
is drawn in the browser by `/js/starmap/` ([ADR-0482](../adr/0482-the-starmap-draws-three-views-from-one-scene.md),
[ADR-0483](../adr/0483-the-starmap-draws-stock-route-and-measurement-as-layers-that-supply-data-only.md)). Dependencies
point one way: `starmap.js` (page) → `starmap-area.js` (input and views) → `starmap-navigator.js`
(level, selection, cursor) and `starmap-stage.js` → `starmap-scene.js`, which composes what a view
(`starmap-view-top.js`, `starmap-view-schema.js`, `starmap-view-globe.js`) placed and what the layers
(`starmap-layers.js`) supplied, its paths placed by `starmap-ways.js` → `starmap-svg.js`. The view
*3D* adds a canvas behind the SVG with the spheres, rings and stars, drawn by `starmap-globe.js` with
three.js; `starmap-globe-loader.js` loads both on demand ([ADR-0484](../adr/0484-three-js-is-the-frontends-first-third-party-library-minified-by-us-and-loaded-for-3d-only.md)).
Layout, scene, navigator, views and layers know no DOM and are tested directly in Node. Measuring
(REQ-MAP-001…008) stands beside the map: `starmap-measurement.js` holds the chain and its values and
knows no page, `starmap-measuring.js` connects it to the map, the list and the details,
`starmap-measure-layer.js` supplies its line, and `starmap-measure-ports.js` asks the backend.
A trade route on the map (REQ-TRADE-188…196) belongs to the `traderoute` domain and reaches the map only
through its layer interface: `starmap-route.js` adds it to the page, `map-route.js` opens a stored route
(`map-route-stored.js`), the computed ones of the tab (`map-route-tab.js`) or the member's flight
(`map-flight.js`), `map-route-layer.js` supplies the line, numbers and signs, and `map-route-list.js`
renders the list beside it. `route-maps.js` draws the small maps on the route pages with the same layer.
The planner links `starmap/planner-map-loader.js` to load the small map in the starmap domain.
The results and flight loaders belong to `traderoute` ([ADR-0529](../adr/0529-trade-route-planner-loaders.md)).

The kernel still reaches into three domains in ten places, frozen by `KernelDomainReachTest` in a
list that may only shrink (§11.9): the layout advices and loader read `orgunit.model`
(`SquadronDto`, `OrgUnitMembershipOptionDto`), the access gates read `identity.model` (`UserDto`,
`RegistrationStatusDto`, `TermsStatusDto`), `BackendApiClient` reads `TermsDocumentDto` and
`QualityTierCatalog` reads `catalogue.model.QualityTierDto`.

The frontend has no layer packages; view shaping lives in `<domain>.web` and view models in
`<domain>.model` (plan F4).

**The page chrome is one template fragment** (plan F5, REQ-FE-033, 2026-10-11). Each of the 90
Thymeleaf page templates that carry the chrome hands `fragments/layout :: page` its title, its own
stylesheet links, its content and its tail, and the layout supplies the `<html>` element and the
`head`, `sidebar`, `header` and `toast` fragments around them; the variants (a toast, no app shell,
the hangar's body attribute) are parameters of the layout. No page calls those fragments itself
(`PageLayoutCompositionTest`), and `PageChromeSnapshotTest` pins the rendered chrome of every page.

**One trap lives here and is worth naming in an architecture document**, because it is invisible
from the code that suffers from it: `WebClient.exchange()` runs on a Reactor-Netty worker thread,
not the servlet thread, so a plain `ThreadLocal` is not visible inside an exchange filter. Anything
that has to cross that boundary — the active-OrgUnit pin, the correlation id — needs a registered
`ThreadLocalAccessor`. Forgetting it does not fail; the value simply arrives empty.

## 5.4 Level 2 — the other modules

- **`ingest`** — a gateway in front of the exchange API: DPoP authentication (`REQ-INGEST-012`,
  REQ-XCH-006), the registry gate, per-IP and per-client limits, payload size limits, idempotency,
  a relay to the backend under the gateway's own service identity, and the single-use Redis handoff
  (§5.5). Its contract is the committed `exchange-v1.openapi.json`; it has no springdoc and no
  generated document since the extractor's `/v1` routes were removed on 2026-09-28. Its two
  outbound calls — the relay and its own token grant — are blocking `RestClient`s on the JDK HTTP
  client (`relay.RestClientConfig`, ADR-0204); the module has no WebFlux and no Reactor Netty, so
  the worker-thread trap of §5.3 does not exist there. It is packaged by concern (table below).
  Specification: [`desktop-ingest.md`](../specs/desktop-ingest.md).
- **`keycloak-spi`** — a provider JAR, deliberately free of the application stack: no Spring Boot,
  Java-21 bytecode for the Keycloak JVM, its own Lombok pin, `@JBossLog` rather than `@Slf4j`. It
  holds the Discord identity provider and its mappers, the guild/role gate authenticator, the
  guild-nickname reader, the backend account checker, the public `basetool-notice` page that
  shows the gate's denials (ADR-0030 amendment 1, REQ-SEC-016), the `basetool-exchange` admin
  extension that ends one client inside a member's shared sessions (ADR-0226, REQ-XCH-008), and the
  `krt-freemarker` login forms provider that hands a device login's user code to the consent page
  and keeps the language links of an expired Discord login working
  (ADR-0228, REQ-XCH-005, REQ-SEC-071); every Discord call
  goes through one shared HTTP client, and a first login reads the guild-member object once. Analysed by SpotBugs +
  FindSecBugs and held to its own JaCoCo floor like the applications (since 2026-09-22;
  `build-settings.properties`, REQ-OPS-037). Shipped as its
  own signed artifact (ADR-0055). Four sub-packages by concern: `discord` (the identity provider,
  its two mappers, the shared Discord client and the nickname reader), `gate` (the first-login
  authenticator, the membership checker and the backend account precheck with its truststore),
  `notice` (the denial notice page) and `exchange` (the `basetool-exchange` admin extension and the
  `krt-freemarker` login forms); `gate` uses `discord` and `notice`, nothing else crosses.
  `ServiceRegistrationsTest` pins the seven
  `META-INF/services` registrations, and `repo-lint.yml` ties the compile version to the image
  (REQ-OPS-040).
- **`keycloak-theme/krt-theme`** — not a Gradle module: the `login` and `account` themes in the
  organisation's design, shipped inside the config bundle.
- **`technical-support`** — a small shipped library for identical string normalization, the limit
  on inbound decimal numbers, exact integer binding and observation request-target privacy.
  The three applications retain bean and binding adapters and depend inward on this library.
  It owns no domain or security wiring ([ADR-0366](../adr/0366-shared-technical-algorithms-have-one-runtime-owner.md)).
- **`tls-support`** — a small shipped library for the internal mutual-TLS contract: the TLS 1.3 /
  HTTP/2 client context, the TLS 1.3 restriction of the OTLP span exporter
  (`OtlpExportTlsConfiguration`), the service allow-list each application port checks in the handshake
  (`InternalService`, `ServiceAllowListSslImplementation`, the management-port wiring) and the
  development health probe (`HealthProbe`, run by `/app/healthcheck-dev`). The three applications declare
  their ports' allow-lists and depend inward on it; `keycloak-spi` keeps its own Java-21 copy of
  the client side ([ADR-0439](../adr/0439-internal-transport-is-mutual-tls-1-3-and-the-edge-serves-http-3-without-haproxy.md),
  REQ-SEC-093).
- **`healthcheck`** — the Rust executable shared by the three application images for production
  readiness over mutual TLS 1.3 and HTTP/2. It verifies the local service against the same
  mounted credentials as the application ([ADR-0527](../adr/0527-native-readiness-probe.md)).
- **`logging-support`** — a plain library, **shipped** inside the three application JARs: the
  one `LogSafe`, the PII maskers every `logback-spring.xml` names and `ParseFailures`, which logs a
  parse failure by class, position and property path instead of its message (ADR-0205). Closed to
  domain meaning — no DTO, no validation rule, no bean — so it cannot become the shared-code module
  the frontend/backend split deliberately avoids.
- **`test-support`** — a test-only library, never shipped: endpoint enumeration and the frontend
  page-route inventory behind the backend and frontend anonymous-surface sweeps, and behind ingest's
  `IngestEndpointSurfaceTest`, which pins the gateway's routed surface to the exchange route table
  and fails on any mapping under `/v1`; `ContextShape`, the bean count each application's
  `ContextShapeTest` ratchets (REQ-OPS-038); and `LogLines`, which renders a captured log event
  with its whole throwable chain for the tests that keep input out of the logs (REQ-OBS-001).
- **`build-logic`** — an included build, not a module of the product and never shipped: the
  `basetool.*` precompiled convention plugins (toolchain, annotation wiring, test and compile
  conventions, Checkstyle, Spotless, JaCoCo, PIT, SpotBugs, CycloneDX, Licensee, Spring Boot and
  dependency management, Error Prone) that every module applies by id, the root project's formatter
  conventions with the verified Ruff and shfmt binaries (REQ-OPS-058), the typed `basetool { }`
  extension and the reader of each module's `build-settings.properties` (REQ-OPS-046, ADR-0248). It is
  the place a Gradle module extracted later (plan §5.8) gets its conventions from. A library module of
  an application is named `<app>-<name>`: the image plan, the SBOM check and the application's JaCoCo
  floors read that name (REQ-OPS-047, ADR-0249).

### Inside `ingest`

The gateway is packaged by concern, not by kind (REQ-INGEST-013). The table is in dependency
order: each package uses only packages listed before it. `ConcernPackageRulesTest` fails on a
package cycle and on a class outside these packages, on an outbound HTTP client outside `relay` and
on Redis outside `registry`, `store` and `handoff` (REQ-INGEST-014); the order itself is not
pinned beyond being cycle-free.

| Package | What lives there |
| --- | --- |
| `config` | The `@ConfigurationProperties` records (`app.ingest`, `app.exchange.*`, `app.logging`, `app.rate-limit`, the service account, the scrape credentials); they use nothing else |
| `contract` | The committed contract: the route table (`ExchangeRoutes`), the v1 schemas and the served documents |
| `registry` | Reading the registry mirror and the revocations the backend writes to Redis; fails closed |
| `observability` | Metric names, the refusal counter and its codes, the exchange MDC fields, the mirror-age gauge, the `userId` MDC filter, the observation privacy filter, the tracing and Resilience4j meters |
| `problem` | The one RFC 7807 builder, the filter-level writer and the two exceptions mapped to problems |
| `edge` | The servlet filters ahead of Spring Security (bot protection, correlation id, access log, payload cap, per-IP buckets) and the exchange path scope |
| `auth` | The token gate, DPoP nonces, proof validation and replay stores, the `htu` converter, the IdP-unavailable filter and the 401/403 problem handler |
| `gate` | The registry gate filter, the client-version check and the admitted request's context |
| `store` | The gateway's own Redis state under `ingest:xch:*`: the byte budget, the daily write quotas and the idempotency cache (ADR-0221) |
| `limits` | The limit filter (per-minute buckets, the daily quota check) |
| `idempotency` | The idempotency filter |
| `relay` | Every outbound HTTP call: the relay to the backend, the service-account token grant, the two `RestClient`s, the Keycloak trust, the size cap and the call log |
| `handoff` | The single-use browser handoffs in Redis |
| `web` | The exchange and document controllers and the global exception handler |
| `assembly` | The three security filter chains, the startup guards, the gate-posture gauge and the startup banner |

## 5.5 Level 2 — the external client exchange

Four modules share it (ingest, backend, frontend, keycloak-spi); the contract, the routes and
every rule are in [`external-exchange.md`](../specs/external-exchange.md) (`REQ-XCH-*`), the
decisions in ADR-0216 … ADR-0221 and ADR-0224 … ADR-0228. The refinery-order resource
(REQ-XCH-051…056, ADR-0351, epic #3163) adds a feed, a write service and a journal
of its own to the backend rows below, writing through the refinery module's services.

| Where | Building block | Responsibility |
| --- | --- | --- |
| ingest | `ExchangeTokenGateFilter` | DPoP-bound token with a proof and a server nonce, the `basetool-ingest` audience checked in code |
| ingest | `ExchangeGateFilter` (`ExchangeRoutes`, `ExchangeRegistryReader`, `ExchangeRevocationReader`) | Deny-by-default route table; global switch, the area switches (`AreaSwitch`: the bank for `/exchange/v1/bank/**`, REQ-BXCH-006; job orders and their writes, REQ-OXCH-009), client status, revocations (read uncached), route scope ∩ registry grant, minimum client version; fail-closed on an unreadable mirror |
| ingest | `ExchangeCatalogAccessFilter`, `CatalogMemberPseudonyms` | One pseudonymous `catalog read` log line and the per-client request, transfer and byte counters of every catalogue read (REQ-CATX-014) |
| ingest | `ExchangeLimitFilter`, `ExchangeQuotas`, `ExchangeBudget` | Per-minute buckets in-process, the daily write quota and the hard byte budget in Redis (`ingest:xch:*`) |
| ingest | `ExchangeIdempotencyFilter` | `Idempotency-Key` on every write, answers cached per client, member and key |
| ingest | `web.ExchangeController`, `web.ExchangeChangeSetController`, `web.ExchangeDraftController`, `web.ExchangeBankController`, `ExchangeRelayResponses`, `ExchangeHandoffStaging`, `ExchangeSchemas`, `ExchangeRelay` | Schema check of request and answer, relay under the gateway's service identity naming member, client, capabilities and installation; the change sets of the member's resources and the org stock; the blueprint and refinery drafts; staging of drafts and of a held mass change (`HandoffKind.MASS_CHANGE`) for the browser within the byte budget |
| backend | Registry (`ExchangeRegistryService`, `AdminExchangeRegistryController`, `ExchangeRegistryMirrorSync`, `ExchangeRegistryReconcileTask`) | `exchange_client` and every switch (one `ExchangeSwitch` constant each), `ADMIN` only; the Redis mirror written restrictive-first, reconciled every 60 s |
| backend | `exchange.internal.ActingMemberFilter`, `ExchangeGate`, `ExchangeInstallationService`, `ExchangeConnectionRetentionTask` | The acting member's reduced authentication, `@exchangeGate` re-checking every capability, installations, revocations and departures; disconnected installations and revocations deleted after 90 days (REQ-XCH-035) |
| backend | Change feed (`V252`, `ChangeSourceTransactionManager`, `ExchangeFeedReader`) | Trigger-written key log with the writer, tombstones, cursors, the 90-day retention (ADR-0224) |
| backend | Journal (`V253`, `ExchangeJournalService`) | Every written entry before and after, 90 days |
| backend | `ExchangeChangeSetRunner`, write services for blueprints, stock, ships and the org stock (ship links `V254`) | The runner plans a change set through the resource's write service, asks `ExchangeMassChangeGuard`, counts every op and builds the result (ADR-0285); the write service writes and journals each entry; `ExchangeLiveSync` after commit. Ships and blueprints are written through the hangar's and the blueprint domain's own services; stock takes the Lager's lot locks through `InventoryItemRepository` and books out through the Lager's book-out, but books in by creating the `InventoryItem` row and its audit event itself |
| backend | `ExchangeUndoService`, the resource journals (`ExchangeBlueprintJournal`, `ExchangeStockJournal`, `ExchangeShipJournal`, `ExchangeOrgStockJournal`), `ExchangeMassChangeService` | The member's undo, dispatched to the journal class that owns each resource's typed journal state and restores it (ADR-0285), and the confirmation of a held mass change |
| backend | Bulk undo (`ExchangeBulkUndoService`, `ExchangeBulkUndoRunner`, `ExchangeBulkUndoStep`, `AdminExchangeBulkUndoController`, `V256`) | An admin's undo of one client for every member: suspends the client, then one member per transaction on the single-thread `exchangeBulkUndoExecutor`; runs and skipped entries kept 90 days (ADR-0227) |
| backend | `ExchangeBankReadService`, `ExchangeBankController` → `bank.api.BankAccountReads`, `BankActors#withoutAdmin` | The bank reads (REQ-BXCH-002): the actor without Admin, every decision by the bank access policy (ADR-0352), the allow-listed accounts, bookings and balance series, the shared `404` |
| backend | `ExchangeBankQueueService`, `ExchangeBankQueueController` → `bank.api.BankStaffQueueReads`, `BankActors#withoutAdmin` | The read-only staff queue (REQ-BXCH-005): `open` and `toApprove` decided by the bank access policy on every call, `403 NOT_BANK_STAFF`, a link to the request's page (REQ-BANK-068) |
| backend | `ExchangeBankRequestService`, `ExchangeBankRequestController` → `bank.api.BankOwnRequestReads`, `V365` | The member's own booking requests (REQ-BXCH-003): a snapshot and the `BANK_REQUEST` change feed keyed by the requester, written by the `bank_booking_request` and `bank_account` triggers; no staff, counterparty or purpose fields |
| backend | `ExchangeBankRequestWriteService`, `ExchangeBankRequestController` → `bank.api.BankOwnRequestWrites`, `V366` | Raising, correcting and cancelling the member's own booking requests (REQ-BXCH-004) through the web's validation and `OrgUnitBankRequestService` for the exchange actor; the shared `404`, the open-request cap and the client column (REQ-BANK-067) |
| backend | `ExchangeTradeRoute*Controller` (reads, jobs, opening, editing), `ExchangeSavedTradeRouteController`, `ExchangeStopRatingController`, `ExchangeTradeFlightController` → `traderoute.api.TradeRouteCatalogueReader`, `MemberStopMinutesReader`, `RoutePlanning`, `MemberSavedRoutes`, `MemberStopRatings`, `MemberFlights`, `catalogue.api.CatalogueTradeReferenceReader` | Trade routes for a client (REQ-TXCH-001…018): `TradeRouteReferenceReader` resolves ids and points at the first unknown one, `TradeRouteRequestMapper` maps the web's request, `TradeRouteMapper` the web's result; the job channel is the client |
| ingest | `web.ExchangeTradeRouteController`, `web.ExchangeTradeRouteJobController`, `web.ExchangeSavedTradeRouteController`, `web.ExchangeStopRatingController`, `web.ExchangeTradeFlightController`, `contract.TradeRouteRefusal`, `relay.RefusalHints` | The trade-route relay: the catalogue and the flight under a digest of their content as `ETag`, job starts with `Location` behind the daily cap (`ExchangeLimitFilter`, `ingest:xch:trq:*`), the family's refusals with pointer, star systems and `Retry-After` (REQ-TXCH-007…018, REQ-TXCH-021) |
| ingest | `web.ExchangeCatalogSnapshotController` | A catalogue domain's entry point and pages: answer checked against `catalog-entry` / `catalog-page`, the version as ETag and `304`, the cache headers (REQ-CATX-004, REQ-CATX-005) |
| ingest | `web.PublicCatalogController`, `assembly.PublicCatalogSecurityConfig`, `edge.PublicCatalogSwitchFilter`, `relay.PublicCatalogRelay` | The anonymous public catalogue route `/catalog/v1/public/**` on its own filter chain, behind its switch (off by default); relays as the gateway's own identity and checks each answer against the public schemas (REQ-CATX-016, ADR-0467) |
| ingest | `limits.PublicCatalogLimitFilter`, `limits.PublicCatalogTransferCap`, `edge.PublicCatalogAccessLogFilter`, `edge.PublicCatalogPseudonyms`, `edge.ClientNetworks`, `observability.PublicCatalogMetrics` | The public route's limits: per network (IPv4, IPv6 `/64`) and globally per minute in memory, the daily entry-point transfers per day-salted network pseudonym in Redis (`ingest:pubcat:*`, fail-closed), one access-log line and the `basetool_ingest_catalog_public_*` meters per request, never the address (REQ-CATX-017, REQ-OBS-027) |
| backend | `exchange.internal.catalog` (`ExchangeCatalogSnapshotBuilder`, the row sources per domain, `ExchangeCatalogSnapshotScheduler`, `ExchangeCatalogRetentionTask`, `ExchangeCatalogSnapshotController`, `V528`) | Builds each catalogue domain's `member` and `public` variant every 15 minutes under the catalogue's sync lock, reading only `catalogue.api`; stores a new version only when the content changed; serves the entry point and the pages; deletes versions 7 days after they were superseded (ADR-0465, ADR-0466) |
| backend | `ExchangeResolveService`, `ExchangeDemandService`, `ExchangeDraftService` | Catalogue resolve through the web import's matching, the anonymised org demand, review drafts |
| frontend | „Verbundene Anwendungen" (`/connected-apps`, `/connected-apps/confirm`) | The member's clients, installations and activity; disconnect, undo, confirm a mass change — over `/api/v1/connected-apps`, member session only |
| frontend | Admin „Verbundene Anwendungen" (`/admin/exchange-clients`) | The registry, the global switch and the area switches (`ExchangeAreaSwitch`); a client's undo for every member with its runs |
| keycloak-spi | `ExchangeClientSessionResourceProviderFactory` (`basetool-exchange`) | Ends one client inside a member's shared user sessions when the member disconnects it (ADR-0226, REQ-XCH-008) |
| keycloak-spi | `DeviceConsentLoginFormsProviderFactory` (`krt-freemarker`) | Hands a device login's user code to the consent page, beside the phishing warning (ADR-0228, REQ-XCH-005), and points the language links of an expired Discord login at its last step (REQ-SEC-071) |

The stock book-in is the one exchange write that does not go through the domain's own services: it
is a second write path into the Lager, routed through the inventory module's command API
([domain modularisation plan](../archive/DOMAIN_MODULARISATION_PLAN.md) §5.3, §7.5).

## 5.6 The monitoring plane

Generated from its own compose file (`docker-compose.monitoring.yml`); it reaches the application
through `net-monitoring-scrape` and the exporters' data-store networks, and is reached from outside
only through the edge's `net-proxy-grafana`: **prometheus**, **grafana**, **loki**, **tempo**,
**alertmanager** (one instance, HA cluster off), **blackbox-exporter**, two
**postgres-exporters** and two **redis-exporters** as containers — and **node-exporter**, **alloy** and
**podman-exporter** as *host* services. §7.3 says why those three are not containers, and what was
deleted instead of being carried across. Every container that shares a network with an application
reaches its management port, so health there is open and everything else answers only to the scrape
identity Prometheus sends (ADR-0265, REQ-OBS-005). Rules, dashboards and probes:
[`monitoring/`](../../monitoring/README.md).

### External catalogue reconciliation

`catalogue.internal.ItemReconciliationIndex` holds scalar source identity candidates;
`ItemReconciliationService` validates and locks a verified pair and calls the owner-implemented
`catalogue.api.GameItemReassignmentParticipant` SPI. Inventory, job orders, blueprints, supply,
purchasing, the Materialbörse and the loadouts update only their own references and emit their own
audit/live events; the loadouts' move leaves no row of its own beside the catalogue's. The catalogue archives both original item/price/stat sets in `game_item_redirect` before
retiring the duplicate. `UexItemTwins` and `UexItemTwinMerger` hand it the UEX-only rows without a
game UUID that belong to a game row, whether UEX still lists them or not; the game row keeps a live
UEX listing of its own or takes a live twin's over, and the redirect keeps the listing left without
a row (REQ-DATA-044).
Repository identity lookups resolve retained ids, while preloaded canonical ids have a separate
reference seam for bulk reads. The same modules answer
`catalogue.api.GameItemReferenceParticipant`, so the P4K import hides a seeded item only when no
member row references it (REQ-P4K-056). Inventory, job orders, supply, purchasing, the
Materialbörse and the refinery answer `catalogue.api.MaterialReferenceParticipant`, and the
catalogue reads its own references beside them, so the P4K import hides a UEX commodity no game
source knows only when nothing references it (REQ-P4K-075) and retires a leftover seeded, admin or
Wiki-only twin only when no member uses it (REQ-P4K-076…078). The same SPI moves those references
when `MaterialMergeService` merges a material a second UEX listing keeps into the material holding
the P4K GUID; `UexCommodityTwins` and `UexCommodityTwinMerger` find the pairs in the UEX commodity
sync, and `material_redirect` keeps the merged id and its UEX commodity id (REQ-DATA-046).

`ScWikiRequestExecutor` owns pacing/retry transport, `ScWikiClient` owns the scoped game build,
`UexReadRetry` repeats a UEX read that failed in transit (REQ-DATA-052), and `SyncChunkWriter`
owns isolated application transactions. `SyncRunService` persists attempt
outcomes separately from anomaly reports; the frontend's sync report reader joins those views.
Typed API enrichment records keep source units and relationship loading state at the boundary.
See [ADR-0349](../adr/0349-external-catalogue-identity-presence-and-application.md) and
[REQ-DATA-032…038](../specs/data-persistence.md).

The JobOrder hierarchy foundation uses `orgunit.api.ProfitHierarchyService` for actual eligibility
and shared/exclusive transaction coordination. `OrgUnitEligibilityObserver` synchronously maintains
promise eligibility under organisational changes. Inventory owns `OrderLinkedStockWriteObserver`;
JobOrder supplies its responsibility prerequisite without moving stock ownership or granting order
editing rights. [REQ-ORDERS-050/-053/-055](../specs/orders-core.md) and
[ADR-0356](../adr/0356-job-orders-use-profit-hierarchy-responsibility-and-participation.md) own the rules.

`joborder.internal.JobOrderEligibilityStartup` performs the initial pre-readiness reconciliation in
bounded order-ID/claim pages through the same audited maintenance. Order projections expose distinct
processing, requester-edit, fulfillment and recovery decisions through `JobOrderAuthority`. The
editor checks the current action authority under the order's write locks. Lifecycle and
responsibility have separate observed versions.

The participation service and claim commands share the same order/Staffel enrollment. The workspace
projects the eligible participation and claim choices for each action. Remaining-need edits retain
line identities and booked delivery or manufacture.

Material contribution coordination keeps the domain direction unchanged. Inventory owns physical
quantity provenance, `StockQuantityCorrections` and `OrderLinkedStockWriteObserver`; JobOrder
implements the observer and owns `MaterialPromiseCoordinator`, provision credit and contribution
history. Complete stock resource plans precede physical locks. Ordinary provision and connected
false-fact corrections join the same transaction through those narrow APIs, without moving
Inventory authority into JobOrder. [REQ-ORDERS-024](../specs/orders-material-claims.md) and
[ADR-0360](../adr/0360-material-promises-track-uncovered-demand-and-explicit-provision.md) own
quantity, correction and evidence rules.
