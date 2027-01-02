# Architecture Decision Records (ADRs)

An ADR captures **one architecturally significant decision** — the context that forced a
choice, the decision itself, and the consequences we accept by making it. ADRs answer
*"why is it built this way?"* long after the people who decided have moved on.

Specs (in [`docs/specs/`](../specs/INDEX.md)) say *what must hold*. ADRs say *why we chose
this approach over the alternatives*. The two reference each other.

## When to write one

Write an ADR when a decision is **hard to reverse** or **non-obvious**: a framework or
protocol choice, a security posture, a data-model trade-off, a cross-cutting pattern (e.g.
the `…WithinTransaction` concurrency rule). Routine, easily-reversed choices do not need
one.

## Format

We use a lightweight [MADR](https://adr.github.io/madr/)-style format — copy
[`0000-template.md`](0000-template.md).

- **Numbering:** zero-padded, sequential, never reused — `0001`, `0002`, …
  **Claim the number against `origin/main` and the open PRs, at push time**, not against your local
  checkout: every branch's "next free number" is the same number, which is how `0154` came to name
  two accepted decisions on `main` for eleven days. Gaps are fine — an open PR often holds a number
  below main's tip. The `adr-numbering` check in
  [`repo-lint.yml`](../../.github/workflows/repo-lint.yml) fails a PR that duplicates a number or
  takes one the base already holds; run it locally with
  `ADR_BASE_REF=origin/main scripts/check-adr-numbering.sh`. It cannot see a branch nobody has
  pushed, so also check the open PRs for numbers held by work in
  flight — that is what caught `0169`. What the gate does and does not catch:
  [ADR-0171](0171-an-adr-number-is-claimed-against-the-base-branch.md).
- **Filename:** `NNNN-kebab-case-title.md`.
- **Index entry:** add `| [NNNN](NNNN-title.md) | short decision | status |` under [Index](#index).
  Keep each cell unpadded and escape a literal pipe as `\|`, even inside a code span.
  Link superseding decisions from the status cell. For an accepted decision with a later
  amendment, link the later ADR there and put the changed scope in the decision record.
  Keep evidence, qualifications, rollout history and alternatives in the individual ADR.
  The [registry check](../../scripts/check-adr-registry.sh) in
  [repository CI](../../.github/workflows/repo-lint.yml) requires three cells, one row per
  decision and a matching target file. In 2026 ADR-0123, ADR-0137 and ADR-0140 split into
  extra cells, and ADR-0192 through ADR-0194 shipped without rows. ADR-0139 was first indexed
  on 2026-09-15. The [expanded register before compaction](https://github.com/krt-profit/basetool/blob/9f5f76a7cabcca6165251ed1edd7b7056ad1c1e4/docs/adr/README.md#index)
  preserves the previous wording and rollout notes.
- **Immutable once Accepted.** Do not rewrite an accepted ADR to reflect a *new* decision.
  Write a new ADR that supersedes it, and set the old one's status to
  `Superseded by ADR-NNNN`. The record of *why it changed* is the whole point.

## Status lifecycle

| Status | Meaning |
| --- | --- |
| `Proposed` | Under discussion; not yet binding. |
| `Accepted` | The decision is in force (implementation may still be pending — note it). |
| `Superseded by ADR-NNNN` | Replaced by a later decision. |
| `Deprecated` | No longer applies; not directly replaced. |

A `Proposed` ADR whose change has merged to `main` is no longer under discussion — the code is
already binding — so move it to `Accepted` in the change that lands it. Nothing gates this, and on
2026-09-22 twenty-nine ADRs between `0060` and `0185` were found still
`Proposed` days to months after their implementation had shipped; their status lines were corrected
with the commit that proves it. A later ADR that supersedes, amends or narrows an earlier one says
so in its own header **and** in the earlier one's status line, so the chain can be walked from
either end.

## Index

| ADR | Decision | Status and later decisions |
| --- | --- | --- |
| [0001](0001-frontend-confidential-oauth2-client.md) | The frontend authenticates as a confidential OAuth2 client with PKCE and a client secret | Accepted |
| [0002](0002-whole-number-amounts.md) | Whole-number amounts: value-based validation, reject-not-round, display-only rounding | Accepted · partly superseded by [ADR-0205](0205-log-hygiene-lives-in-one-shipped-logging-support-module.md) |
| [0003](0003-inventory-append-only-group-on-read.md) | Inventory: append-only entries with group-on-read display | Accepted · amended by [ADR-0097](0097-inventory-piece-scu-stock-merge.md), [ADR-0098](0098-inventory-associations-as-to-many-quantity-splits.md) |
| [0004](0004-ownerless-leadership-missions.md) | Leadership missions may have no owning org unit | Accepted · amended by [ADR-0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) |
| [0005](0005-ownerless-leadership-operations.md) | Leadership operations may have no owning org unit | Accepted · amended by [ADR-0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) |
| [0006](0006-operation-participant-visibility.md) | Mission participants can read their operation across org-unit boundaries | Accepted · amended by [ADR-0150](0150-the-participant-escape-does-not-open-the-operation-ledger.md), [ADR-0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) |
| [0007](0007-client-side-vlm-screenshot-extraction.md) | Client-side VLM screenshot extraction with manual JSON upload | Accepted |
| [0008](0008-refinery-extract-json-contract.md) | `RefineryExtract` JSON as the frozen cross-repo contract | Accepted |
| [0009](0009-bank-postgresql-single-datastore.md) | PostgreSQL stays the single datastore for the Kartell bank | Accepted |
| [0010](0010-bank-double-entry-append-only-ledger.md) | Bank ledger: append-only double-entry with compute-on-read balances | Accepted · partly superseded by [ADR-0039](0039-bank-holder-ledger-decoupled-from-accounts.md) · amended by [ADR-0183](0183-a-granted-erasure-anonymises-the-handle-snapshots-in-place.md) |
| [0011](0011-bank-authorization-model.md) | Bank authorization combines role gates and account-specific grants | Accepted · amended by [ADR-0355](0355-roles-are-held-in-the-basetool-database.md) |
| [0012](0012-frontend-krtfetch-json-mutations-csrf-retry.md) | Standardize frontend mutations on krtFetch + JSON with session/meta CSRF + retry-on-403 | Accepted |
| [0013](0013-frontend-bfcache-history-restore-reload.md) | Refresh on bfcache history-restore with a global `pageshow` reload | Accepted |
| [0014](0014-notification-system-architecture.md) | Notification system: per-user inbox produced by after-commit domain events | Accepted |
| [0015](0015-notification-data-driven-rule-engine.md) | Notification recipients via a data-driven rule engine | Accepted |
| [0016](0016-notification-transport-polling-sse.md) | Notification delivery: in-app polling baseline, SSE push as enhancement | Accepted |
| [0017](0017-default-blueprints-admin-curated-materialized.md) | Admins curate default blueprints and materialize them for each member | Accepted · amended by [ADR-0343](0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md) |
| [0018](0018-desktop-ingest-gateway-device-grant.md) | Desktop one-click ingest: dedicated gateway + Keycloak device grant | Accepted · partly superseded by [ADR-0129](0129-ingest-gateway-is-a-trusted-subsystem-not-a-token-relay.md) · follow-up [ADR-0216](0216-the-exchange-api-is-a-separate-contract-on-the-ingest-gateway.md) |
| [0019](0019-frontend-reauth-on-client-authorization-required.md) | Frontend recovery from `client_authorization_required` + single-flight token refresh | Accepted |
| [0020](0020-bank-org-unit-aware-access-seam.md) | Org-unit officer/lead bank access via a single non-`Bank*` seam | Accepted · follow-up [ADR-0043](0043-bank-account-responsibility-and-visibility.md) · amended by [ADR-0357](0357-optional-auec-bank-effects-use-a-thin-composition-adapter.md) |
| [0021](0021-bank-off-ledger-booking-requests.md) | Confirm-before-post booking requests as a mutable, off-ledger aggregate | Accepted · amended by [ADR-0133](0133-editable-pending-booking-requests.md), [ADR-0357](0357-optional-auec-bank-effects-use-a-thin-composition-adapter.md) |
| [0022](0022-bank-booking-request-notifications-account-grant-selector.md) | Bank booking-request notifications via `ACCOUNT_GRANT` + `EVENT_RECIPIENT` selector kinds | Accepted · amended by [ADR-0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) |
| [0023](0023-manufacturer-uex-company-alias-merge.md) | Merge UEX duplicate companies onto one manufacturer via a company-id alias table | Accepted |
| [0024](0024-opt-in-global-blueprint-sharing.md) | Opt-in global blueprint sharing overrides org-unit scoping (read-only) | Accepted |
| [0025](0025-org-hierarchy-data-model.md) | Org hierarchy data model: Bereich + Organisationsleitung as org_unit kinds with a parent FK | Accepted |
| [0026](0026-cascading-scope-without-admin.md) | Cascading org-unit scope without admin rights, computed in one descent helper | Accepted · amended by [ADR-0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) |
| [0027](0027-bereich-ol-aggregate-ownership.md) | Bereich and Organisationsleitung as direct owners of org-unit-scoped aggregates | Accepted · amended by [ADR-0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) |
| [0028](0028-bank-bereich-ol-access-seam.md) | Bereich/OL bank access (AREA/CARTEL) via the OrgUnitBankAccessService seam | Accepted · follow-up [ADR-0043](0043-bank-account-responsibility-and-visibility.md) |
| [0029](0029-org-chart-visibility-decoupled-from-profit-eligibility.md) | Org chart visibility is decoupled from `is_profit_eligible` | Superseded by [ADR-0331](0331-the-org-chart-is-removed-and-the-leitung-view-becomes-the-leadership-module.md) |
| [0030](0030-discord-federation-first-login-membership-gate.md) | Discord federation via an owned Keycloak SPI with a fail-closed first-login membership gate | Accepted · partly superseded by [ADR-0036](0036-discord-link-recognised-from-federated-identity.md) |
| [0031](0031-live-mission-sync-over-presence-websocket.md) | Live multi-user mission sync over the presence WebSocket | Accepted · amended by [ADR-0094](0094-tool-wide-topic-room-live-sync-relay.md), [ADR-0505](0505-a-page-says-from-when-its-state-is-when-it-joins-a-room.md) |
| [0032](0032-frontend-single-resilience-pass-at-webclient-filter.md) | Single frontend resilience pass at the WebClient filter | Accepted |
| [0033](0033-scmdb-net-export-and-structural-tag-matching.md) | scmdb.net export as a fourth import shape + structural tag matching | Accepted |
| [0034](0034-anonymous-outsider-mission-visibility.md) | Anonymous outsider view of public missions is operational by design, minus payout and free-text comment | Superseded by [ADR-0159](0159-the-basetool-has-no-anonymous-or-guest-surface.md) |
| [0035](0035-blueprint-craftability-from-own-stock.md) | Blueprint craftability computed from the user's own stock | Accepted · partly superseded by [ADR-0046](0046-blueprint-craftability-bridges-piece-item-ingredients.md) |
| [0036](0036-discord-link-recognised-from-federated-identity.md) | Discord link recognised from the Keycloak federated identity, not the import-time attribute | Accepted · follow-up [ADR-0111](0111-admin-mediated-discord-registration-linking.md) |
| [0037](0037-shared-multi-domain-activity-audit-log.md) | Audited domains share an activity log, separate from the Bank trail | Accepted · amended by [ADR-0038](0038-admin-retention-purge-of-audit-logs.md), [ADR-0430](0430-the-audit-event-types-are-one-enum-per-audited-area-behind-a-sealed-interface.md) |
| [0038](0038-admin-retention-purge-of-audit-logs.md) | Admin-controlled retention purge of the audit logs | Accepted · amended by [ADR-0179](0179-both-audit-trails-are-swept-on-a-retention-ceiling.md) |
| [0039](0039-bank-holder-ledger-decoupled-from-accounts.md) | Bank: holder custody decoupled from accounts via a second append-only ledger | Accepted |
| [0040](0040-bank-staff-are-holders-and-employee-administration-access.md) | Bank staff are holders: auto-registration from bank roles + employee bank-administration access | Accepted · partly superseded by [ADR-0355](0355-roles-are-held-in-the-basetool-database.md) |
| [0041](0041-bank-in-game-transfer-fee.md) | Bank: factor the in-game transfer fee into holder-initiated transfers | Superseded by [ADR-0052](0052-bank-transfer-fee-borne-by-debited-account.md) |
| [0042](0042-unified-membership-rank-with-delegated-appointment.md) | Unified membership rank with a delegated appointment ladder | Accepted · amended by [ADR-0300](0300-officer-reach-is-derived-per-org-unit-and-the-keycloak-officer-role-is-retired.md), [ADR-0322](0322-a-kommandoleiter-needs-no-kommandogruppe.md) |
| [0043](0043-bank-account-responsibility-and-visibility.md) | Bank account responsibility: derived holder, configurable visibility, read-only drill-in & balance target | Accepted |
| [0044](0044-mission-ablauf-procedure-steps.md) | Mission Ablauf as a persisted ordered child with a section-version counter and shared per-step done state | Accepted |
| [0045](0045-bank-user-transfers-and-per-account-approval-limits.md) | Bank: view-based request eligibility, user-initiated transfers & per-account approval limits | Accepted · partly superseded by [ADR-0066](0066-krt-account-amount-tiered-approval-ladder.md) · amended by [ADR-0353](0353-an-over-limit-confirm-stays-an-attestation-that-names-the-approver.md) |
| [0046](0046-blueprint-craftability-bridges-piece-item-ingredients.md) | Blueprint craftability bridges PIECE-material ITEM ingredients | Accepted |
| [0047](0047-backend-package-acyclic-dependencies.md) | Backend packages form an acyclic dependency graph | Accepted |
| [0048](0048-ol-sees-every-ship-in-the-unit-overview.md) | OL sees every ship (incl. ownerless) in the hangar unit overview | Accepted |
| [0049](0049-config-as-promotable-oci-artifact.md) | Host configuration delivered as a promotable, signed OCI artifact | Accepted |
| [0050](0050-mission-owning-org-unit-reassignment.md) | An authorized user can reassign a mission's owning org unit | Accepted |
| [0051](0051-discord-first-login-account-existence-precheck.md) | Deny a colliding Discord first-login via a fail-open backend account-existence precheck | Accepted |
| [0052](0052-bank-transfer-fee-borne-by-debited-account.md) | Bank: the in-game transfer fee is added on top and borne by the debited account | Accepted · amended by [ADR-0358](0358-one-configured-transfer-fee-policy-serves-bank-and-orders.md) |
| [0053](0053-standardize-user-selection-on-searchable-combobox.md) | Standardize user-selection fields on the shared searchable combobox | Accepted · follow-up [ADR-0100](0100-catalog-pickers-search-server-side.md) |
| [0054](0054-bank-transaction-counterparty.md) | Bank: deposit/withdrawal counterparty (Einzahler / Empfänger + org unit) | Accepted |
| [0055](0055-keycloak-spi-jar-as-promotable-oci-artifact.md) | Deliver the Keycloak provider JAR as a separate promotable OCI artifact | Accepted · partly superseded by [ADR-0213](0213-a-release-that-moves-the-provider-jar-costs-one-outage.md) |
| [0056](0056-offsite-encrypted-backup-to-nextcloud.md) | Off-site encrypted backups to Nextcloud via restic over rclone WebDAV | Accepted — target and retention superseded by [ADR-0496](0496-backups-go-to-an-append-only-store-one-repository-per-month.md) |
| [0057](0057-mission-goals-classified-ordered-children.md) | Mission goals (Ziele) as classified, ordered children replacing the single objective | Accepted |
| [0058](0058-mission-custom-frequencies-dual-mode.md) | Custom mission-specific frequencies as a dual-mode MissionFrequency row | Accepted |
| [0059](0059-thymeleaf-sec-authorize-role-constants-via-spel-type-operator.md) | Thymeleaf `sec:authorize` role literals via the SpEL `T()` type operator | Accepted |
| [0060](0060-write-dto-convention-and-create-update-collapse.md) | Write-DTO convention: `…Request` in `model/dto`, collapse Create/Update into one `…WriteRequest` | Accepted |
| [0061](0061-mission-service-split-into-delegating-facade.md) | Split `MissionService` into focused services behind a delegating orchestration facade | Superseded by [ADR-0286](0286-the-mission-controller-calls-the-mission-section-services-directly.md) |
| [0062](0062-joborder-service-split-into-facade-and-collaborators.md) | Split `JobOrderService` into a facade + four focused collaborators | Accepted |
| [0063](0063-inventory-service-split-into-delegating-facade.md) | Split `InventoryItemService` into read + checkout services behind a delegating facade | Accepted |
| [0064](0064-transactional-email-delivery-channel.md) | Transactional e-mail as an opt-in, best-effort delivery channel | Accepted |
| [0065](0065-ownerscope-and-orgunitbank-service-split.md) | Split `OwnerScopeService` into a scope/gate/stamping trio and extract the org-unit-bank write mechanics | Accepted · amended by [ADR-0236](0236-each-domain-owns-an-access-policy-over-the-scope-kernel.md), [ADR-0266](0266-the-org-unit-bank-seam-and-the-live-sync-relay-split-by-responsibility.md) |
| [0066](0066-krt-account-amount-tiered-approval-ladder.md) | Bank: KRT-account amount-tiered 3-stage approval ladder, "Mitglieder des Bereichs" audience & members-only ALL_MEMBERS limits | Accepted · amended by [ADR-0109](0109-krt-middle-band-bankleitung-and-over-ceiling-auto-request.md) |
| [0067](0067-membership-controllers-service-returns-dto.md) | Move the org-unit-membership entity→DTO mapping into the service; retire the mapper-forced controller `@Transactional` | Accepted |
| [0068](0068-frontend-mega-controller-read-write-split.md) | Split the four mega frontend page controllers into read + write controllers | Accepted |
| [0069](0069-inline-js-page-module-extraction.md) | Extract inline template JavaScript into static page modules (bootstrap-dict + verbatim module) | Accepted |
| [0070](0070-bank-responsible-holder-change-audit.md) | Bank: audit a change of an account's derived responsible holder (Kontoverantwortliche/r) | Accepted |
| [0071](0071-client-side-per-section-write-serialization.md) | Client-side per-scope serialization of optimistic-locked writes | Accepted |
| [0072](0072-monitoring-stack-prometheus-grafana.md) | Monitoring stack: Prometheus + Grafana + Loki + Tempo + Alloy on an isolated monitoring plane | Accepted · follow-up [ADR-0076](0076-tempo-3x-monolithic-no-kafka.md) · partly superseded by [ADR-0163](0163-the-container-runtime-becomes-rootless-podman-on-debian-13.md) |
| [0073](0073-keycloak-jwt-validation-resilience.md) | Keycloak JWT-validation resilience: internal JWKS + retryable 503 on IdP outage | Accepted |
| [0074](0074-cache-invalidation-per-instance-caffeine.md) | Cache invalidation stays per-instance Caffeine + eviction-on-mutation; distributed eviction deferred | Accepted |
| [0075](0075-host-side-cosign-signature-verification.md) | Host-side cosign signature verification before apply | Accepted |
| [0076](0076-tempo-3x-monolithic-no-kafka.md) | Tempo 3.x stays monolithic (`-target=all`), no Kafka, local filesystem backend | Accepted |
| [0077](0077-frontend-breaker-ignores-4xx-client-errors.md) | Frontend circuit breaker + retry ignore 4xx client errors | Accepted |
| [0078](0078-mission-page-fragment-gated-reads-scale-hardening.md) | Mission-page fragment-gated reads + multi-user scale hardening | Accepted |
| [0079](0079-redis-session-store-aof-and-maxmemory-noeviction.md) | Redis session store: RDB+AOF hybrid persistence and an explicit maxmemory / noeviction ceiling | Accepted |
| [0080](0080-mission-section-lock-db-enforcement.md) | Mission section-lock counters DB-enforced; row `@Version` decoupled via `@DynamicUpdate` | Accepted |
| [0081](0081-operation-detail-read-shape-hardening.md) | Operation-detail read-shape: finance roll-up aggregate, lazy per-mission detail, slim payout toggle | Accepted |
| [0082](0082-materialboerse-offer-model.md) | Materialbörse offer model, visibility and live-read facts | Accepted · amended by [ADR-0086](0086-materialboerse-partial-offer-amount.md) |
| [0083](0083-deploy-bot-health-drift-targeted-restart.md) | Deploy-bot distinguishes runtime-health drift from release drift (targeted restart, not rollback) | Accepted · amended by [ADR-0213](0213-a-release-that-moves-the-provider-jar-costs-one-outage.md) |
| [0084](0084-readiness-health-group-excludes-external-keycloak-probe.md) | The container-gating readiness health group excludes the external Keycloak probe | Accepted |
| [0085](0085-scale-user-sync-and-stack-capacity-for-5000-accounts.md) | Scale the Keycloak user sync and stack capacity for 5000 accounts / 200 concurrent | Accepted · amended by [ADR-0221](0221-redis-grows-to-768-mb-and-holds-a-bounded-exchange-partition.md) |
| [0086](0086-materialboerse-partial-offer-amount.md) | Materialbörse: offered amount is an owner-chosen partial quantity, not live-read | Accepted |
| [0087](0087-materialboerse-item-offers.md) | Materialbörse item offers (blueprint products, stated quantity) | Accepted · partly superseded by [ADR-0108](0108-materialboerse-stock-backed-item-offers.md) · amended by [ADR-0343](0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md), [ADR-0372](0372-the-materialboerse-names-an-item-without-a-blueprint-by-its-catalogue-row.md) |
| [0088](0088-two-tier-session-idle-timeout.md) | Two-tier session idle timeout: short for anonymous, 30 days after login | Accepted |
| [0089](0089-dedicated-bank-user-search-endpoint.md) | Dedicated bank-audience user-search endpoint for the remoteSource picker switch | Accepted · follow-up [ADR-0100](0100-catalog-pickers-search-server-side.md) |
| [0090](0090-isolate-app-actuator-on-internal-management-port.md) | Isolate frontend + ingest actuator on an internal-only management port | Accepted · amended by [ADR-0265](0265-the-management-ports-require-the-scrape-credential.md) |
| [0091](0091-requesting-owner-redacted-limited-edit-job-order-access.md) | Requesting-owner redacted view + limited edit of job orders | Accepted · amended by [ADR-0356](0356-job-orders-use-profit-hierarchy-responsibility-and-participation.md) |
| [0092](0092-material-claim-pessimistic-aggregate-lock.md) | Material-claim no-overclaim invariant serialized by a pessimistic order-row lock | Accepted · amended by [ADR-0360](0360-material-promises-track-uncovered-demand-and-explicit-provision.md) |
| [0093](0093-eliminate-inline-style-attributes-csp-style-src-attr-none.md) | Eliminate inline `style=""` attributes so the CSP can pin `style-src-attr 'none'` | Accepted |
| [0094](0094-tool-wide-topic-room-live-sync-relay.md) | Tool-wide topic-room live sync over one multiplexed WebSocket with Redis pub/sub fan-out | Accepted · amended by [ADR-0407](0407-job-orders-on-the-exchange.md), [ADR-0505](0505-a-page-says-from-when-its-state-is-when-it-joins-a-room.md) |
| [0095](0095-ship-app-container-stdout-to-loki.md) | Ship the JVM apps' container stdout/stderr to Loki under distinct labels to capture native/JVM errors | Accepted |
| [0096](0096-notification-supersede-on-lifecycle-close.md) | Clear stale "action needed" notifications on lifecycle close via an event-declared supersede hook | Accepted |
| [0097](0097-inventory-piece-scu-stock-merge.md) | Inventory: write-time stock merge for PIECE (auto) and SCU (per-action opt-in) | Accepted · amended by [ADR-0098](0098-inventory-associations-as-to-many-quantity-splits.md) |
| [0098](0098-inventory-associations-as-to-many-quantity-splits.md) | Inventory associations as to-many quantity splits (Variante C / Modell G) | Accepted |
| [0099](0099-job-order-item-production-booking.md) | Job-order item production booking (Herstellung) consumes linked stock and gates delivery | Accepted |
| [0100](0100-catalog-pickers-search-server-side.md) | Catalog pickers search server-side; complete-list endpoints stay unbounded | Accepted |
| [0101](0101-inventory-game-item-rows.md) | Track game items as catalog-discriminated inventory rows | Accepted · amended by [ADR-0370](0370-the-lager-books-every-item-of-a-stocked-type-beside-blueprint-outputs.md) |
| [0102](0102-admin-catalog-page-walk-no-silent-truncation.md) | Admin catalog pages page-walk the complete catalogue instead of rendering one bounded page | Accepted · follow-up [ADR-0103](0103-cached-frontend-catalogues-page-walk-inside-cache.md) · amended by [ADR-0293](0293-long-admin-catalogue-lists-paginate-server-side.md) |
| [0103](0103-cached-frontend-catalogues-page-walk-inside-cache.md) | Cached frontend catalogues page-walk complete inside the cached fetch | Accepted |
| [0104](0104-no-silent-caps-on-complete-list-surfaces.md) | No silent caps on complete-list surfaces; pick the remedy per surface | Accepted |
| [0105](0105-materials-matrix-server-side-filtering.md) | Trade matrix: server-side filtering (over the ADR-0102/0103 page-walk) | Accepted |
| [0106](0106-bank-account-server-side-search-and-pagination.md) | Server-side bank-account search for the account pickers + real pagination for the management table | Accepted |
| [0107](0107-job-order-inventory-owner-redaction.md) | Requesting-side viewers of an SK-public order see redacted inventory owner/location | Superseded by [ADR-0350](0350-every-order-viewer-sees-the-linked-stock-owner-and-location.md) |
| [0108](0108-materialboerse-stock-backed-item-offers.md) | Materialbörse stock-backed item offers (released from item stock) | Accepted · amended by [ADR-0372](0372-the-materialboerse-names-an-item-without-a-blueprint-by-its-catalogue-row.md) |
| [0109](0109-krt-middle-band-bankleitung-and-over-ceiling-auto-request.md) | KRT middle-band approver is the Bankleitung, and an over-ceiling direct booking auto-files a request | Accepted |
| [0110](0110-ingest-handoff-consume-off-navigational-get.md) | The one-click ingest handoff is consumed off the navigational GET (prefetch-safe) | Accepted |
| [0111](0111-admin-mediated-discord-registration-linking.md) | Admin-mediated linking of a Discord registration to an existing account | Accepted |
| [0112](0112-edge-real-client-ip-restore-native-ipv6.md) | Restore the real client IP at the NPM edge via native IPv6 on the proxy bridge | Accepted · partly superseded by [ADR-0187](0187-the-edge-learns-the-client-address-from-a-proxy-protocol-front-end.md) |
| [0113](0113-frontend-sse-relay-request-thread-commit.md) | Frontend notification SSE relay self-commits its response on the request thread | Accepted |
| [0114](0114-frontend-reactive-redis-health-timeout.md) | Bound the frontend's reactive Redis health check so it cannot hang the readiness probe | Accepted |
| [0115](0115-frontend-oauth-token-pool-hardening.md) | Harden the OAuth2 token-endpoint connection pool against the Keycloak-hairpin PrematureClose | Accepted |
| [0116](0116-materialboerse-request-model.md) | Materialbörse requests (Gesuche) as a sibling aggregate | Accepted · amended by [ADR-0372](0372-the-materialboerse-names-an-item-without-a-blueprint-by-its-catalogue-row.md) |
| [0117](0117-frontend-oauth-token-client-phase-bounds.md) | Bound every phase of the OAuth2 token exchange (write/read handlers on the token client) | Accepted |
| [0118](0118-frontend-health-layer-redis-bound.md) | Bound the Redis health check at the health layer (wrapper indicator, not only the Lettuce timeout) | Accepted |
| [0119](0119-orgunit-polymorphic-loads-no-proxy-narrowing.md) | Load OrgUnit hierarchy rows polymorphically; never narrow a base-typed proxy | Accepted · amended by [ADR-0432](0432-no-association-is-typed-to-an-orgunit-subclass.md) |
| [0120](0120-per-browser-filter-selection-persistence.md) | Per-browser filter-selection persistence as an app-wide convention | Accepted |
| [0121](0121-item-order-edit-reconciles-lines-in-place.md) | Item-order edits reconcile lines in place; blueprint drift is detected, not auto-healed | Accepted |
| [0122](0122-session-authorization-state-is-ttl-refreshed.md) | Session-cached authorization state is TTL-refreshed, not session-pinned | Accepted |
| [0123](0123-responsible-holder-exempt-from-approval-limits.md) | The account's responsible holder is exempt from approval limits | Accepted |
| [0124](0124-bulk-rebook-skips-already-at-target-aborts-on-everything-else.md) | Bulk rebooking skips already-at-target rows and aborts on everything else | Accepted |
| [0125](0125-typed-javascript-via-checkjs-not-typescript.md) | Type-check the browser scripts with `checkJs` + JSDoc instead of migrating to TypeScript | Accepted · partly superseded by [ADR-0130](0130-own-openapi-dts-emitter-and-typescript-7.md) |
| [0126](0126-cross-instance-editor-presence-via-snapshot-gossip.md) | Make editor-presence dots cross-instance by gossiping per-origin snapshots | Accepted |
| [0127](0127-terms-consent-is-versioned-by-content-hash.md) | Terms-of-Use consent is versioned by a content hash, enforced in the backend | Accepted · amended by [ADR-0129](0129-ingest-gateway-is-a-trusted-subsystem-not-a-token-relay.md) |
| [0128](0128-gated-websocket-handshake-refused-with-a-terminal-close-code.md) | A consent-gated WebSocket closes with code `4003` after the handshake | Accepted |
| [0129](0129-ingest-gateway-is-a-trusted-subsystem-not-a-token-relay.md) | The ingest gateway is a trusted subsystem, not a token relay | Accepted · amended by [ADR-0216](0216-the-exchange-api-is-a-separate-contract-on-the-ingest-gateway.md) |
| [0130](0130-own-openapi-dts-emitter-and-typescript-7.md) | Emit the DTO declarations ourselves, and take TypeScript 7 | Accepted |
| [0131](0131-mobile-auth-refresh-only-dpop-binding.md) | The mobile client binds only its refresh token to DPoP | Accepted · amended by [ADR-0268](0268-the-backend-is-internal-only-and-ingest-is-the-single-public-api-entry-point.md) |
| [0132](0132-global-exception-handler-outranks-springs-problem-details-advice.md) | `GlobalExceptionHandler` outranks Spring's problem-details advice | Accepted |
| [0133](0133-editable-pending-booking-requests.md) | A pending booking request becomes editable, but only in part | Accepted |
| [0134](0134-backend-joins-the-management-port-isolation.md) | The backend joins the management-port isolation, and keeps its gated log-level write | Accepted · amended by [ADR-0265](0265-the-management-ports-require-the-scrape-credential.md), [ADR-0268](0268-the-backend-is-internal-only-and-ingest-is-the-single-public-api-entry-point.md) |
| [0135](0135-public-api-vhost-not-a-gateway.md) | The mobile API is exposed through a dedicated public vhost, not through a gateway | Superseded by [ADR-0268](0268-the-backend-is-internal-only-and-ingest-is-the-single-public-api-entry-point.md) · earlier amendment [ADR-0216](0216-the-exchange-api-is-a-separate-contract-on-the-ingest-gateway.md) |
| [0136](0136-external-contract-set-for-shipped-clients.md) | The endpoints a shipped client consumes are a frozen contract | Superseded by [ADR-0269](0269-the-frozen-external-contract-ends-with-its-only-client.md) |
| [0137](0137-one-image-build-per-commit-and-no-buildkit-layer-cache.md) | One image build per commit, and no BuildKit layer cache | Accepted · amended by [ADR-0210](0210-a-main-push-that-changes-no-image-input-re-tags-the-previous-build.md), [ADR-0316](0316-the-trivy-scan-runs-inside-the-image-build-job.md), [ADR-0508](0508-release-index-identity.md) |
| [0138](0138-terms-wording-is-a-backend-resource.md) | The Terms-of-Use wording is a backend resource, readable without a token | Accepted |
| [0139](0139-shared-committed-tls-material-for-the-test-stack.md) | The test stack's TLS material is committed and shared | Accepted |
| [0140](0140-rejected-registrations-are-reopened-not-re-decided.md) | A rejected registration is reopened, not re-decided | Accepted |
| [0141](0141-a-clients-role-claim-is-authoritative-only-if-its-scope-is-complete.md) | A client's role claim is authoritative only if its scope is complete | Superseded by [ADR-0355](0355-roles-are-held-in-the-basetool-database.md) |
| [0142](0142-one-user-identifier-named-user-id-with-the-sub-as-an-authentication-input.md) | One user identifier, named `user_id`, with the Keycloak `sub` as an authentication input | Accepted |
| [0143](0143-app-live-sync-bridge-over-backend-sse.md) | The app's live sync: a backend SSE stream and a client-published `changed` relay | Superseded by [ADR-0274](0274-the-backends-app-live-sync-bridge-ends-and-the-pwa-keeps-ws-sync.md) · the Redis startup addendum remains in force |
| [0144](0144-csrf-is-exempted-for-the-whole-bearer-only-api.md) | CSRF is exempted for the whole bearer-only API, not per endpoint | Superseded by [ADR-0271](0271-csrf-and-cors-are-off-on-the-main-chain-and-a-guard-pins-bearer-only.md) |
| [0145](0145-build-provenance-anchored-outside-the-registry.md) | Build provenance is anchored outside the registry, and release assets get provenance at all | Accepted · amended by [ADR-0508](0508-release-index-identity.md) |
| [0146](0146-the-notification-push-carries-what-arrived.md) | The notification push carries what arrived, per notification type | Superseded by [ADR-0273](0273-the-notification-push-carries-no-typed-signal.md) |
| [0147](0147-a-page-walk-census-is-identity-based-not-a-row-count.md) | A page-walk census counts identities, and a surplus is not a gap | Accepted |
| [0148](0148-an-inbound-mapping-binds-only-what-the-upstream-serves.md) | An inbound mapping binds only what the upstream serves, and a phantom field is deleted rather than left writing null | Accepted |
| [0149](0149-the-job-order-request-form-requires-a-login.md) | The job-order request form requires a login | Accepted |
| [0150](0150-the-participant-escape-does-not-open-the-operation-ledger.md) | The participant escape opens the operation, not its ledger | Accepted |
| [0151](0151-clients-are-told-their-authorisation.md) | Clients are told their authorisation instead of deriving it | Accepted · amended by [ADR-0269](0269-the-frozen-external-contract-ends-with-its-only-client.md) |
| [0152](0152-the-audit-row-records-which-client-a-mutation-came-through.md) | The audit row records which client a mutation came through | Accepted · amended by [ADR-0217](0217-third-party-clients-are-public-device-grant-clients-in-a-db-registry.md) |
| [0153](0153-the-bank-trail-records-the-client-through-the-same-seam.md) | The bank trail records the client through the same seam | Accepted |
| [0154](0154-a-container-written-final-session-value-gets-a-forced-type-id.md) | A container-written final session value gets a forced type id | Accepted |
| [0155](0155-vulnerability-findings-are-advisory-at-build-and-blocking-at-promotion.md) | A vulnerability finding is advisory at build time and blocking at promotion | Accepted |
| [0156](0156-the-app-carries-the-banks-direct-booking.md) | The app carries the bank's direct booking, and an exclusion may not cite a fact nobody re-checks | Accepted · amended by [ADR-0269](0269-the-frozen-external-contract-ends-with-its-only-client.md) |
| [0157](0157-a-dropped-session-value-is-repaired-on-the-request-that-found-it.md) | A dropped session value is repaired on the request that found it | Accepted |
| [0158](0158-a-relayed-request-parameter-is-bound-to-the-backends-own-type.md) | A relayed request parameter is bound to the backend's own type | Accepted |
| [0159](0159-the-basetool-has-no-anonymous-or-guest-surface.md) | The Basetool has no anonymous or guest surface; every account is a member | Accepted |
| [0160](0160-a-duplicate-account-stays-consolidatable-after-approval.md) | A duplicate account stays consolidatable after approval, on the member administration | Accepted |
| [0161](0161-rest-json-over-http-stays-the-wire-format.md) | REST/JSON over HTTP stays the wire format; gRPC is rejected as a migration | Accepted |
| [0162](0162-edge-is-native-nginx-with-a-separate-acme-client.md) | The edge is native nginx, configured from git, with ACME in a separate container | Accepted · follow-up [ADR-0163](0163-the-container-runtime-becomes-rootless-podman-on-debian-13.md), [ADR-0187](0187-the-edge-learns-the-client-address-from-a-proxy-protocol-front-end.md) |
| [0163](0163-the-container-runtime-becomes-rootless-podman-on-debian-13.md) | The container runtime becomes rootless Podman on Rocky Linux 10, on a rebuilt host | Accepted |
| [0164](0164-an-installable-web-app-without-a-service-worker.md) | The web app is installable, and deliberately has no service worker | Accepted |
| [0165](0165-the-frontend-layout-model-is-opt-in-not-every-handler.md) | The frontend's layout model is opt-in, not every-handler | Accepted |
| [0166](0166-identity-moves-onto-the-app-origin.md) | Identity moves onto the app origin, so the installed app can sign in | Accepted |
| [0167](0167-the-keycloak-hostname-is-the-issuers-single-source.md) | The Keycloak hostname is the issuer's single source, and a gate says so | Accepted |
| [0168](0168-the-static-resource-handler-serves-an-explicit-list-of-trees.md) | The static resource handler serves an explicit list of trees, not everything | Accepted |
| [0169](0169-the-e2e-concurrency-group-is-keyed-on-the-gates-own-verdict.md) | The E2E concurrency group is keyed on the gate's own verdict | Accepted · amended by [ADR-0317](0317-the-e2e-image-build-reads-a-registry-cache-that-only-main-writes.md) |
| [0170](0170-self-enrolment-carries-the-sign-up-sheets-answers.md) | Self-enrolment carries the sign-up sheet's answers, rather than borrowing the add-anybody endpoint | Accepted |
| [0171](0171-an-adr-number-is-claimed-against-the-base-branch.md) | An ADR number is claimed against the base branch, and a gate says so | Accepted |
| [0172](0172-the-phone-class-gets-its-own-layout-contract.md) | The phone class gets its own layout contract, and a guard that measures it | Accepted |
| [0173](0173-a-security-alert-watches-a-signal-the-deployment-cannot-produce-itself.md) | A security alert watches a signal the deployment cannot produce itself | Accepted |
| [0174](0174-the-authorities-cache-ttl-is-an-operational-knob.md) | The authorities cache TTL is an operational knob, defaulting to five minutes | Accepted |
| [0175](0175-jvm-garbage-collectors-are-set-explicitly.md) | JVM garbage collectors are set explicitly, never left to container ergonomics | Accepted |
| [0176](0176-layout-floors-are-defaults-that-controls-opt-out-of.md) | Layout floors are defaults a control opts out of, not lists a control must join | Accepted |
| [0177](0177-the-app-has-exactly-one-dialog-shape.md) | All frontend dialogs use the shared modal wrapper | Accepted |
| [0178](0178-a-refused-registration-is-purged-on-a-retention-window.md) | A refused registration is purged on a retention window, not kept forever | Accepted |
| [0179](0179-both-audit-trails-are-swept-on-a-retention-ceiling.md) | Both audit trails are swept on a retention ceiling, which is not the same act as a purge | Accepted |
| [0180](0180-compact-object-headers-on-java-25.md) | Compact object headers are enabled on Java 25, ahead of JDK 27's default | Accepted · amended by [ADR-0209](0209-the-images-ship-a-java-aot-cache-trained-eagerly-and-verified-at-build.md), [ADR-0398](0398-the-stack-leaves-the-java-25-lts-for-java-27.md) |
| [0181](0181-self-service-deletion-is-a-request-an-admin-executes.md) | Self-service deletion is a request an admin executes, and the admin's click does both halves | Accepted |
| [0182](0182-an-unfinished-account-deletion-is-measured-from-a-recorded-absence.md) | An unfinished account deletion is measured from a recorded absence, not inferred from an existing timestamp | Accepted |
| [0183](0183-a-granted-erasure-anonymises-the-handle-snapshots-in-place.md) | A granted erasure anonymises the handle snapshots in place, with a sentinel rather than NULL | Accepted |
| [0184](0184-the-person-search-is-a-checked-registry-not-a-schema-sweep.md) | The Personensuche is a written registry checked against the schema, not a schema sweep | Accepted |
| [0185](0185-the-data-export-excludes-third-parties-by-projection.md) | The data export excludes third parties by projection, and scrubs only where a projection cannot reach | Accepted |
| [0186](0186-an-unmappable-session-hash-reads-as-no-session.md) | An unmappable session hash reads as no session | Accepted |
| [0187](0187-the-edge-learns-the-client-address-from-a-proxy-protocol-front-end.md) | The edge learns the client address from a host-level PROXY-protocol front end | Superseded by [ADR-0439](0439-internal-transport-is-mutual-tls-1-3-and-the-edge-serves-http-3-without-haproxy.md) |
| [0188](0188-the-host-bootstrap-is-an-ansible-role.md) | The host bootstrap is an Ansible role, and provisioning stays separate from delivery | Accepted |
| [0189](0189-stateful-containers-run-as-their-own-uid.md) | The stateful containers run as their own uid, not as root that steps down | Accepted |
| [0190](0190-every-container-but-keycloak-runs-read-only.md) | Every container runs on a read-only root filesystem | Accepted |
| [0191](0191-touch-drags-the-crew-board-through-pointer-events.md) | Touch drags the crew board through Pointer Events, because native drag is a mouse gesture | Accepted |
| [0192](0192-lombok-and-the-jetbrains-annotations-apply-to-every-source-set.md) | Lombok and the JetBrains annotations apply to every module and every source set | Accepted |
| [0193](0193-one-logging-facade-enforced-with-keycloak-spi-excepted.md) | One logging facade, enforced, with `keycloak-spi` excepted on purpose | Accepted |
| [0194](0194-the-weekly-cleanup-is-runtime-aware-and-drops-volume-pruning-on-podman.md) | The weekly cleanup is runtime-aware, and it does not prune volumes on Podman | Accepted |
| [0195](0195-a-complete-residual-census-vouches-for-the-kind-passes-it-contains.md) | A complete residual census vouches for the kind passes it contains | Accepted |
| [0196](0196-a-rootless-host-aliases-its-own-public-names-to-the-container-gateway.md) | A rootless host aliases its own public names to the container gateway | Accepted |
| [0197](0197-shipped-dependencies-pass-a-gpl-compatible-licence-gate-and-are-listed-on-a-public-page.md) | Shipped dependencies pass a GPL-compatible licence gate and are listed on a public page | Accepted · amended by [ADR-0422](0422-the-licence-page-also-lists-the-third-party-layers-of-the-public-sandbox-images.md), [ADR-0423](0423-the-licence-page-lists-the-libraries-the-images-carry.md) |
| [0198](0198-sk-member-management-page-lives-outside-the-admin-area.md) | The SK member-management page lives outside the admin area, reached from „Leitung" | Accepted |
| [0199](0199-the-host-applies-security-updates-unattended-with-the-container-runtime-excluded.md) | The host applies security updates unattended, with the container runtime excluded | Accepted |
| [0200](0200-e2e-images-are-built-once-per-run-and-shared-as-an-artifact.md) | The E2E images are built once per run and shared as an artifact | Accepted · amended by [ADR-0317](0317-the-e2e-image-build-reads-a-registry-cache-that-only-main-writes.md) |
| [0201](0201-release-tags-and-release-prs-are-created-by-the-basetool-release-app.md) | Release tags and release PRs are created by the `basetool-release` GitHub App | Accepted · amended by [ADR-0507](0507-ci-trust-boundaries.md) |
| [0202](0202-a-realm-is-brought-to-the-production-shape-by-a-provisioner-that-never-deletes.md) | A realm is brought to the production shape by a provisioner that never deletes | Accepted · amended by [ADR-0268](0268-the-backend-is-internal-only-and-ingest-is-the-single-public-api-entry-point.md), [ADR-0300](0300-officer-reach-is-derived-per-org-unit-and-the-keycloak-officer-role-is-retired.md), [ADR-0355](0355-roles-are-held-in-the-basetool-database.md), [ADR-0426](0426-the-edge-redacts-its-error-log-bounds-each-body-and-forwards-only-its-own-headers.md) |
| [0203](0203-compose-stays-the-source-of-the-units-and-the-scripts-speak-podman-only.md) | The compose files stay the source of the units, and the operational scripts speak Podman only | Accepted |
| [0204](0204-backend-and-ingest-call-http-through-restclient-without-webflux.md) | The backend and ingest call HTTP through `RestClient` on the JDK client; WebFlux is removed | Accepted |
| [0205](0205-log-hygiene-lives-in-one-shipped-logging-support-module.md) | Log hygiene lives in one shipped `logging-support` module | Accepted |
| [0206](0206-a-session-value-may-name-only-an-allow-listed-class.md) | A session value may name only an allow-listed class | Accepted |
| [0207](0207-each-service-reaches-redis-as-its-own-acl-user.md) | Each service reaches Redis as its own ACL user | Accepted · amended by [ADR-0221](0221-redis-grows-to-768-mb-and-holds-a-bounded-exchange-partition.md), [ADR-0388](0388-the-session-store-gets-a-redis-the-ingest-gateway-cannot-reach.md), [ADR-0389](0389-the-ingest-gateway-runs-no-lua-in-redis.md) |
| [0208](0208-gradle-verifies-every-dependency-against-a-committed-sha-256.md) | Gradle verifies every dependency against a committed SHA-256; signatures are not verified yet | Accepted · amended by [ADR-0513](0513-dependency-review-verdict.md) |
| [0209](0209-the-images-ship-a-java-aot-cache-trained-eagerly-and-verified-at-build.md) | The images ship a Java AOT cache, trained on an eager context refresh and verified at build time | Accepted · amended ([JDK-8398809](https://bugs.openjdk.org/browse/JDK-8398809)) |
| [0210](0210-a-main-push-that-changes-no-image-input-re-tags-the-previous-build.md) | A main push that changes no image input re-tags the previous build | Accepted · amended by [ADR-0440](0440-a-release-is-what-one-release-images-run-published.md), [ADR-0508](0508-release-index-identity.md) |
| [0211](0211-each-internal-service-holds-its-own-leaf-from-a-private-ca.md) | Each internal service holds its own leaf from a private CA | Accepted |
| [0212](0212-every-stylesheet-sits-in-a-cascade-layer.md) | Every stylesheet sits in a cascade layer | Accepted |
| [0213](0213-a-release-that-moves-the-provider-jar-costs-one-outage.md) | A release that moves the Keycloak provider JAR costs one outage, not two | Accepted |
| [0214](0214-code-carries-no-comments-besides-javadoc.md) | Code carries documentation comments and short technical comments, no history | Accepted |
| [0215](0215-a-dependabot-compose-bump-carries-its-regenerated-units.md) | A Dependabot compose bump carries its regenerated units | Accepted · amended by [ADR-0507](0507-ci-trust-boundaries.md) |
| [0216](0216-the-exchange-api-is-a-separate-contract-on-the-ingest-gateway.md) | The exchange API is a separate, capability-scoped contract on the ingest gateway | Accepted · amended by [ADR-0257](0257-logisticians-read-and-write-their-units-shared-stock-through-the-exchange.md), [ADR-0354](0354-bank-resources-on-the-exchange.md), [ADR-0407](0407-job-orders-on-the-exchange.md), [ADR-0475](0475-trade-routes-on-the-exchange.md) |
| [0217](0217-third-party-clients-are-public-device-grant-clients-in-a-db-registry.md) | Third-party clients are public device-grant clients, bound by DPoP and consent, approved in a database registry | Accepted |
| [0218](0218-exchange-sync-semantics.md) | Exchange sync: direct writes, lots, tombstones, a journal with undo, and a mass-change guard | Accepted · amended by [ADR-0230](0230-an-exchange-stock-lot-is-everything-the-member-holds-at-its-quality.md) |
| [0219](0219-the-exchange-contract-grows-additively-under-a-path-major-version.md) | The exchange contract grows additively under a path major version | Accepted |
| [0220](0220-external-clients-see-only-anonymised-org-demand-and-the-location-list.md) | External clients see only the anonymised demand of the member's own units and the Lager's location list | Accepted · partly superseded by [ADR-0257](0257-logisticians-read-and-write-their-units-shared-stock-through-the-exchange.md) |
| [0221](0221-redis-grows-to-768-mb-and-holds-a-bounded-exchange-partition.md) | Redis grows to 768 MB and holds a bounded exchange partition | Accepted · amended by [ADR-0388](0388-the-session-store-gets-a-redis-the-ingest-gateway-cannot-reach.md), [ADR-0389](0389-the-ingest-gateway-runs-no-lua-in-redis.md) |
| [0222](0222-every-source-set-fails-on-a-misplaced-javadoc.md) | Every source set fails on a misplaced Javadoc | Accepted |
| [0223](0223-only-final-java-features-and-no-preview-flags.md) | Only final Java features, and no preview flags | Accepted |
| [0224](0224-the-change-feed-is-a-trigger-written-key-log.md) | The exchange change feed is a trigger-written key log, attributed per transaction | Accepted |
| [0225](0225-the-e2e-stack-runs-the-sandbox-keycloak-and-the-ingest-gateway.md) | The E2E stack runs the sandbox Keycloak and the ingest gateway | Accepted |
| [0226](0226-a-keycloak-admin-extension-ends-one-client-inside-a-shared-session.md) | A Keycloak admin extension ends one client inside a shared session | Accepted |
| [0227](0227-an-admin-undoes-one-client-for-every-member-in-the-background.md) | An admin undoes one client for every member, in the background, member by member | Accepted |
| [0228](0228-a-login-forms-provider-shows-the-device-code-on-the-consent-page.md) | A login forms provider shows the device code on the consent page | Accepted |
| [0229](0229-exchange-stock-writes-take-an-advisory-lock-per-lot.md) | Exchange stock writes take an advisory lock per lot, in key order | Accepted |
| [0230](0230-an-exchange-stock-lot-is-everything-the-member-holds-at-its-quality.md) | An exchange stock lot is everything the member holds, at its own quality | Accepted |
| [0231](0231-the-backend-becomes-a-modular-monolith-one-package-per-domain.md) | The backend becomes a modular monolith, one package per domain | Accepted · separate Bank and Exchange Gradle projects deferred |
| [0232](0232-modules-interact-through-commands-observers-and-after-commit-events.md) | Modules interact through commands, observers and after-commit events | Accepted |
| [0233](0233-module-boundaries-are-enforced-by-archunit-and-spring-modulith-in-test-scope.md) | Module boundaries are enforced by ArchUnit and by Spring Modulith in test scope | Accepted |
| [0234](0234-the-api-is-re-cut-by-hard-cut-with-a-forced-app-update.md) | The API is re-cut by hard cut, with a forced app update and a release-bound floor | Accepted · amended by [ADR-0269](0269-the-frozen-external-contract-ends-with-its-only-client.md) |
| [0235](0235-errors-are-a-sealed-kernel-of-kinds-and-per-module-problem-codes.md) | Errors are a sealed kernel of kinds plus per-module problem codes | Accepted |
| [0236](0236-each-domain-owns-an-access-policy-over-the-scope-kernel.md) | Each domain owns an access policy over the scope kernel | Accepted · implemented in part by [ADR-0287](0287-mission-and-job-order-each-edit-through-one-edit-module.md) |
| [0237](0237-error-prone-and-nullaway-check-the-nullness-annotations-at-compile-time.md) | Error Prone and NullAway check the nullness annotations at compile time | Accepted · amended by [ADR-0444](0444-chosen-error-prone-checks-fail-the-build.md) |
| [0238](0238-a-switch-over-a-project-enum-has-no-default.md) | A switch over a project enum has no `default` | Accepted |
| [0239](0239-the-browser-baseline-is-baseline-2025-and-trusted-types-follow.md) | The browser baseline is "Baseline 2025", and Trusted Types follow | Accepted |
| [0240](0240-navigation-is-a-structured-drawer-a-quick-access-and-a-phone-tab-bar.md) | Navigation is a structured drawer, a quick access and a phone tab bar | Accepted · partly superseded by [ADR-0297](0297-the-navigation-is-one-task-grouped-default-with-desktop-modes-a-configurable-tab-bar-and-a-scoped-entity-search.md) |
| [0241](0241-quality-tiers-are-a-catalogue-table.md) | Quality tiers are a catalogue table, and linked stock counts toward one bucket | Accepted |
| [0242](0242-page-patterns-a-to-c-and-the-design-system-update-2026-10.md) | Page patterns A–C and the design-system update 2026-10 | Accepted |
| [0243](0243-colours-and-stacking-layers-are-written-through-tokens.md) | Colours and stacking layers are written through tokens | Accepted |
| [0244](0244-a-notification-event-can-reconcile-a-notice-for-named-members.md) | A notification event can reconcile a notice for named members | Accepted |
| [0245](0245-group-recipients-time-based-notices-and-muting-extend-the-notification-engine.md) | Group recipients, time-based notices, per-recipient supersede and muting extend the notification engine | Accepted |
| [0246](0246-pull-requests-merge-through-a-merge-queue-not-the-strict-up-to-date-policy.md) | Pull requests merge through a merge queue, not through the strict up-to-date policy | Accepted · amended by [ADR-0313](0313-codeql-analyses-the-buildless-languages-in-one-job.md), [ADR-0315](0315-the-small-required-gates-run-as-one-job-and-for-real-in-the-merge-group.md) |
| [0247](0247-a-release-carries-the-hashes-of-the-host-scripts-and-the-host-checks-them.md) | A release carries the hashes of the host scripts, and the host checks them | Accepted · amended by [ADR-0418](0418-the-stable-promotion-stops-on-changed-host-scripts-until-confirmed.md) |
| [0248](0248-the-shared-build-conventions-are-precompiled-plugins-of-an-included-build.md) | The shared build conventions are precompiled plugins of an included build | Accepted |
| [0249](0249-an-applications-library-modules-are-named-app-name-and-the-build-reads-the-name.md) | An application's library modules are named `<app>-<name>`, and the build reads the name | Accepted |
| [0250](0250-scripts-are-es-modules-behind-a-per-page-import-map.md) | Scripts are ES modules behind a per-page import map | Accepted · amended by [ADR-0484](0484-three-js-is-the-frontends-first-third-party-library-minified-by-us-and-loaded-for-3d-only.md) and [ADR-0529](0529-trade-route-planner-loaders.md) |
| [0251](0251-four-eyes-for-every-bank-booking-request-admin-excepted.md) | Four-eyes for every bank booking request, admin excepted | Accepted |
| [0252](0252-stockcommands-gains-the-pool-and-donation-commands.md) | `StockCommands` gains the pool and donation commands | Accepted |
| [0253](0253-material-supply-and-purchasing-are-two-modules.md) | Material supply and purchasing are two modules | Accepted |
| [0254](0254-a-bank-booking-request-may-carry-an-opaque-purpose.md) | A bank booking request may carry an opaque purpose | Accepted · amended by [ADR-0357](0357-optional-auec-bank-effects-use-a-thin-composition-adapter.md) |
| [0255](0255-trade-delegates-are-an-in-app-appointment.md) | Trade delegates are an in-app appointment | Accepted |
| [0256](0256-the-edge-limits-static-assets-and-the-token-endpoint-in-zones-of-their-own.md) | The edge limits static assets and the token endpoint in zones of their own | Accepted |
| [0257](0257-logisticians-read-and-write-their-units-shared-stock-through-the-exchange.md) | Logisticians read and write their units' shared stock through the exchange, by name | Accepted |
| [0258](0258-a-ships-org-unit-has-its-own-optimistic-counter.md) | A ship's org unit has its own optimistic counter | Accepted · amended by [ADR-0261](0261-a-unit-rename-re-announces-its-ships-in-the-exchange-feed.md) |
| [0259](0259-the-design-system-submodule-follows-its-main.md) | The design-system submodule follows its `main` | Accepted |
| [0260](0260-the-unit-hangar-overview-listens-to-one-room-per-unit-and-one-for-all.md) | The unit hangar overview listens to one room per unit and one for all | Accepted |
| [0261](0261-a-unit-rename-re-announces-its-ships-in-the-exchange-feed.md) | A unit rename re-announces its ships in the Exchange feed | Accepted |
| [0262](0262-the-discord-provider-imports-username-and-e-mail-once.md) | The Discord provider imports username and e-mail once | Accepted |
| [0263](0263-a-logistician-moves-a-shared-entry-into-another-pool-of-its-holder.md) | A Logistician moves a shared entry into another pool of its holder | Accepted |
| [0264](0264-the-member-rank-follows-the-stored-keycloak-role.md) | The member rank follows the stored Keycloak role | Superseded by [ADR-0348](0348-the-member-rank-is-set-freely-by-the-admin.md) · premise replaced by [ADR-0355](0355-roles-are-held-in-the-basetool-database.md) |
| [0265](0265-the-management-ports-require-the-scrape-credential.md) | The management ports require the scrape credential, except for health | Accepted |
| [0266](0266-the-org-unit-bank-seam-and-the-live-sync-relay-split-by-responsibility.md) | The org-unit bank seam and the live-sync relay split by responsibility | Accepted |
| [0267](0267-a-size-ratchet-caps-java-files-and-methods-at-their-current-length.md) | A size ratchet caps Java files and methods at their current length | Accepted |
| [0268](0268-the-backend-is-internal-only-and-ingest-is-the-single-public-api-entry-point.md) | The backend is internal-only, and the ingest gateway is the single public API entry point | Accepted |
| [0269](0269-the-frozen-external-contract-ends-with-its-only-client.md) | The frozen external contract ends with its only client | Accepted |
| [0270](0270-the-backend-accepts-tokens-only-from-named-clients.md) | The backend accepts tokens only from named clients | Accepted |
| [0271](0271-csrf-and-cors-are-off-on-the-main-chain-and-a-guard-pins-bearer-only.md) | CSRF and CORS are off on the backend's main chain, and a guard pins bearer-only | Accepted |
| [0272](0272-forwarded-headers-are-trusted-only-from-the-frontend-and-ingest-networks.md) | Forwarded headers are trusted only from the frontend and ingest networks | Accepted |
| [0273](0273-the-notification-push-carries-no-typed-signal.md) | The notification push carries no typed signal | Accepted |
| [0274](0274-the-backends-app-live-sync-bridge-ends-and-the-pwa-keeps-ws-sync.md) | The backend's app live-sync bridge ends; the PWA keeps `/ws/sync` | Accepted |
| [0275](0275-the-plugin-classpath-resolves-from-the-portal-with-maven-central-behind-it.md) | The plugin classpath resolves from the portal with Maven Central behind it | Accepted · amended by [ADR-0401](0401-maven-central-is-read-through-googles-mirror-first.md) |
| [0276](0276-every-main-push-gets-its-own-ci-run-and-a-superseded-one-skips.md) | Every `main` push gets its own CI run, and a superseded one skips | Accepted · amended by [ADR-0310](0310-the-superseded-check-runs-only-on-a-main-push.md), [ADR-0499](0499-the-build-runs-in-two-jobs-and-only-ci-on-main-writes-the-gradle-caches.md) |
| [0277](0277-the-lager-publishes-the-personal-and-shared-rebooking-as-rebookcommands.md) | The Lager publishes the personal/shared rebooking as `RebookCommands` | Accepted |
| [0278](0278-members-share-their-own-stock-through-me-stock-not-org-stock.md) | Members share their own stock through `/me/stock`, not `/org-stock` | Accepted |
| [0279](0279-the-testing-system-is-seeded-through-its-api-and-emptied-by-a-database-wipe.md) | The testing system is seeded through its API and emptied by a database wipe | Accepted |
| [0280](0280-touch-ergonomics-follow-the-pointer-and-the-tablet-is-supported-in-both-orientations.md) | Touch ergonomics follow the pointer, and the tablet is supported in both orientations | Accepted |
| [0281](0281-a-resent-held-batch-gets-the-staged-confirmation-link-and-is-not-relayed.md) | A resent held batch gets the staged confirmation link and is not relayed | Accepted |
| [0282](0282-the-quick-access-loads-sub-pages-that-need-a-backend-read-on-demand.md) | The quick access loads sub-pages that need a backend read on demand | Superseded by [ADR-0329](0329-the-supply-and-purchasing-tabs-are-capability-flags-of-the-layout-read.md) · earlier amendment [ADR-0297](0297-the-navigation-is-one-task-grouped-default-with-desktop-modes-a-configurable-tab-bar-and-a-scoped-entity-search.md) |
| [0283](0283-a-game-items-size-grade-and-class-come-from-the-sc-wiki-only.md) | A game item's size, grade and class come from the SC Wiki only | Superseded by [ADR-0337](0337-the-p4k-catalogue-leads-a-game-items-attributes-and-the-sc-wiki-fills-gaps.md) |
| [0284](0284-the-lager-decides-each-stock-rule-once-and-the-web-and-the-commands-adapt-it.md) | The Lager decides each stock rule once, and the web and the commands adapt it | Accepted |
| [0285](0285-one-change-set-runner-for-the-exchange-writers-with-typed-journal-state.md) | One change-set runner for the exchange writers, with typed journal state | Accepted |
| [0286](0286-the-mission-controller-calls-the-mission-section-services-directly.md) | The mission controller calls the mission section services directly | Accepted |
| [0287](0287-mission-and-job-order-each-edit-through-one-edit-module.md) | Mission and job order each edit through one edit module | Accepted · amended by [ADR-0359](0359-orders-record-money-operations-and-replay-their-outcomes.md) |
| [0288](0288-the-live-sync-publisher-defers-to-after-commit-and-coalesces-per-transaction.md) | The live-sync publisher defers to after the commit and coalesces per transaction | Accepted |
| [0289](0289-one-page-section-module-owns-write-version-rerender-and-broadcast.md) | One page-section module owns write, version, re-render and broadcast | Accepted |
| [0290](0290-the-lager-filters-travel-as-one-value-on-both-sides.md) | The Lager filters travel as one value on both sides | Accepted |
| [0291](0291-a-page-reader-reads-a-job-order-pages-backend-data-above-the-typed-client.md) | A page reader reads a job-order page's backend data above the typed client | Accepted |
| [0292](0292-the-app-wears-the-website-palette-and-a-4px-radius.md) | The app wears the website palette and a 4 px radius | Accepted · partly superseded by [ADR-0294](0294-the-app-wears-the-measured-website-palette.md), [ADR-0371](0371-the-basetool-follows-the-websites-design-3-0.md) |
| [0293](0293-long-admin-catalogue-lists-paginate-server-side.md) | Long admin catalogue lists paginate server-side | Accepted |
| [0294](0294-the-app-wears-the-measured-website-palette.md) | The app wears the measured website palette | Accepted · partly superseded by [ADR-0371](0371-the-basetool-follows-the-websites-design-3-0.md) |
| [0295](0295-a-hangar-import-matches-ships-by-pledge-and-keeps-pledge-data-private.md) | A hangar import matches ships by pledge and keeps pledge data private | Accepted · amended by [ADR-0420](0420-a-concept-ship-may-be-held-but-never-flown.md) |
| [0296](0296-every-page-carries-the-fan-site-notice-of-the-cig-faq.md) | Every page carries the fan site notice of the CIG FAQ | Accepted · partly superseded by [ADR-0332](0332-the-fan-site-notice-lives-on-the-home-page-not-on-every-page.md) |
| [0297](0297-the-navigation-is-one-task-grouped-default-with-desktop-modes-a-configurable-tab-bar-and-a-scoped-entity-search.md) | The navigation is one task-grouped default with desktop modes, a configurable tab bar and a scoped entity search | Accepted |
| [0298](0298-navigation-preferences-live-server-side-in-a-navigation-module.md) | Navigation preferences live server-side in a navigation module | Accepted |
| [0299](0299-the-home-page-is-a-personalisable-widget-dashboard.md) | The home page is a personalisable widget dashboard | Accepted · amended by [ADR-0326](0326-the-backend-serves-the-dashboard-widget-catalogue-and-widget-fragments-share-one-controller-kind.md) |
| [0300](0300-officer-reach-is-derived-per-org-unit-and-the-keycloak-officer-role-is-retired.md) | Officer reach is derived per org unit and the Keycloak OFFICER role is retired | Accepted · amended by [ADR-0348](0348-the-member-rank-is-set-freely-by-the-admin.md), [ADR-0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) |
| [0301](0301-being-a-job-order-assignee-grants-read-visibility-of-the-order.md) | Being a job-order assignee grants read visibility of the order | Accepted |
| [0302](0302-minimum-stock-levels-allocate-free-stock-exclusively-top-tier-down.md) | Minimum stock levels allocate free stock exclusively, top tier down | Accepted |
| [0303](0303-browser-extensions-are-admissible-exchange-clients-under-conditions.md) | Browser extensions are admissible exchange clients under conditions | Accepted · amended by [ADR-0304](0304-extension-clients-are-bound-to-their-origin-and-reviewed-on-manifest-change.md), [ADR-0334](0334-an-extension-may-hold-a-loopback-host-permission-for-a-local-companion-app.md) |
| [0304](0304-extension-clients-are-bound-to-their-origin-and-reviewed-on-manifest-change.md) | Extension clients are bound to their origin and reviewed on every manifest change | Accepted |
| [0305](0305-amount-fields-format-the-display-and-keep-the-value-canonical.md) | Number fields format per language and keep the value canonical | Accepted |
| [0306](0306-changelog-entries-are-fragments-folded-at-the-release.md) | Changelog entries are fragments, folded into the release section at the release | Accepted |
| [0307](0307-uex-vehicles-reach-their-ship-type-through-a-curated-class-name-alias.md) | UEX vehicles reach their ship type through a curated class-name alias | Accepted |
| [0308](0308-operators-log-in-under-a-personal-account-and-root-never-over-ssh.md) | Operators log in under a personal account, and root never over SSH | Accepted |
| [0309](0309-blueprint-stat-base-values-come-from-the-sc-wiki-item-payload.md) | Blueprint stat base values come from the SC Wiki item payload | Accepted · partly superseded by [ADR-0342](0342-blueprint-stat-base-values-come-from-the-p4k-catalogue-and-the-sc-wiki-fills-gaps.md) |
| [0310](0310-the-superseded-check-runs-only-on-a-main-push.md) | The superseded check runs only on a `main` push | Accepted |
| [0311](0311-the-exchange-label-job-runs-only-on-events-that-can-change-its-verdict.md) | The exchange-label job runs only on events that can change its verdict | Accepted |
| [0312](0312-pull-requests-run-the-e2e-suite-on-two-device-classes.md) | Pull requests run the E2E suite on two device classes; the nightly run keeps all six | Superseded by [ADR-0498](0498-pull-requests-run-the-whole-e2e-suite-on-chromium-and-the-browser-sensitive-part-on-the-others.md) · amended by [ADR-0425](0425-the-e2e-suite-runs-in-two-shards-per-matrix-cell.md) |
| [0313](0313-codeql-analyses-the-buildless-languages-in-one-job.md) | CodeQL analyses the buildless languages in one job | Accepted |
| [0314](0314-codeql-extracts-java-from-the-main-sources-only.md) | CodeQL extracts Java from the main sources only | Accepted |
| [0315](0315-the-small-required-gates-run-as-one-job-and-for-real-in-the-merge-group.md) | The small required gates run as one job, and for real in the merge group | Accepted |
| [0316](0316-the-trivy-scan-runs-inside-the-image-build-job.md) | The Trivy scan runs inside the image build job | Accepted |
| [0317](0317-the-e2e-image-build-reads-a-registry-cache-that-only-main-writes.md) | The E2E image build reads a registry layer cache that only `main` writes | Accepted · amended by [ADR-0498](0498-pull-requests-run-the-whole-e2e-suite-on-chromium-and-the-browser-sensitive-part-on-the-others.md) |
| [0318](0318-the-frontends-keycloak-back-channel-runs-on-the-internal-connector.md) | The frontend's Keycloak back-channel runs on the internal connector | Accepted |
| [0319](0319-the-host-follows-the-rhel-fhs-layout-and-the-product-carries-no-legacy-name.md) | The host follows the RHEL/FHS layout and the product carries no legacy name | Accepted |
| [0320](0320-a-need-shows-its-linked-orders-stock-and-only-donations-and-purchases-cover-it.md) | A need shows its linked order's stock, and only donations and purchases cover it | Accepted |
| [0321](0321-opening-a-notification-marks-it-read-from-the-link-click.md) | Opening a notification marks it read from the link click | Accepted |
| [0322](0322-a-kommandoleiter-needs-no-kommandogruppe.md) | A Kommandoleiter needs no Kommandogruppe | Accepted |
| [0323](0323-the-start-page-opens-through-one-entry-point-and-the-full-reset-takes-no-version.md) | The start page opens through one entry point, and the full reset takes no version | Accepted |
| [0324](0324-the-dependency-scan-reads-a-cached-nvd-feed-refreshed-on-its-own-schedule.md) | The dependency scan reads a cached NVD feed, refreshed on its own schedule | Superseded by [ADR-0325](0325-dependencies-are-checked-against-the-github-advisory-database.md) |
| [0325](0325-dependencies-are-checked-against-the-github-advisory-database.md) | Dependencies are checked against the GitHub Advisory Database, not the NVD | Accepted · amended by [ADR-0499](0499-the-build-runs-in-two-jobs-and-only-ci-on-main-writes-the-gradle-caches.md) · amended by [ADR-0513](0513-dependency-review-verdict.md) |
| [0326](0326-the-backend-serves-the-dashboard-widget-catalogue-and-widget-fragments-share-one-controller-kind.md) | The backend serves the dashboard widget catalogue, and widget fragments share one controller kind | Accepted |
| [0327](0327-agents-md-is-the-vendor-neutral-agent-instructions.md) | AGENTS.md is the vendor-neutral agent instructions | Accepted |
| [0328](0328-the-admin-dashboard-widgets-listen-to-one-backend-published-admin-room.md) | The admin dashboard widgets listen to one backend-published admin room | Accepted |
| [0329](0329-the-supply-and-purchasing-tabs-are-capability-flags-of-the-layout-read.md) | The supply and purchasing tabs are capability flags of the layout read | Accepted |
| [0330](0330-the-promotion-system-is-removed.md) | Remove member promotions and their administration | Accepted |
| [0331](0331-the-org-chart-is-removed-and-the-leitung-view-becomes-the-leadership-module.md) | The org chart is removed and the Leitung view becomes the leadership module | Accepted |
| [0332](0332-the-fan-site-notice-lives-on-the-home-page-not-on-every-page.md) | The fan site notice lives on the home page, not on every page | Accepted |
| [0333](0333-the-backend-uses-guava-immutable-collections-for-constant-catalogues.md) | The backend uses Guava's immutable collections for constant catalogues | Accepted |
| [0334](0334-an-extension-may-hold-a-loopback-host-permission-for-a-local-companion-app.md) | An extension may hold a loopback host permission for a local companion app | Accepted |
| [0335](0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md) | The P4K import reads catalogue version 2 behind a synchronous LIVE-only gate and records every run | Accepted |
| [0336](0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md) | A complete P4K kind sweeps vanished rows behind a mass guard and every run keeps a change report | Accepted · amended by [ADR-0373](0373-an-admin-hides-a-game-item-as-not-obtainable-in-a-column-of-its-own.md) |
| [0337](0337-the-p4k-catalogue-leads-a-game-items-attributes-and-the-sc-wiki-fills-gaps.md) | The P4K catalogue leads a game item's attributes and the SC Wiki fills gaps | Accepted |
| [0338](0338-the-p4k-catalogue-leads-a-manufacturers-identity-name-and-description.md) | The P4K catalogue leads a manufacturer's identity, name and description | Accepted |
| [0339](0339-the-p4k-catalogue-leads-commodities-and-its-resource-groups-become-the-commodity-categories.md) | The P4K catalogue leads commodities and its resource groups become the commodity categories | Accepted |
| [0340](0340-the-p4k-catalogue-leads-blueprints-and-the-sc-wiki-blueprint-sync-fills-gaps.md) | The P4K catalogue leads blueprints and the SC Wiki blueprint sync fills gaps | Accepted |
| [0341](0341-the-p4k-catalogue-leads-a-ship-types-base-data-and-ship-types-match-by-class-name-before-name.md) | The P4K catalogue leads a ship type's base data and ship types match by class name before name | Accepted |
| [0342](0342-blueprint-stat-base-values-come-from-the-p4k-catalogue-and-the-sc-wiki-fills-gaps.md) | Blueprint stat base values come from the P4K catalogue and the SC Wiki fills gaps | Accepted |
| [0343](0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md) | A personal blueprint is keyed by its produced item's GUID | Accepted |
| [0344](0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md) | Game texts and game media never leave the Basetool to third parties | Accepted · internal storage scope amended by [ADR-0531](0531-private-starmap-media.md) |
| [0345](0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md) | The P4K starmap tree leads and UEX locations link to it | Accepted · partly superseded by [ADR-0480](0480-a-storage-place-and-its-starmap-object-share-one-id.md) |
| [0346](0346-catalogue-admin-activity-is-audited-in-its-own-domain.md) | Catalogue admin activity is audited in its own domain | Accepted |
| [0347](0347-p4k-shops-join-uex-terminals-by-place.md) | P4K shops join UEX terminals by place | Accepted |
| [0348](0348-the-member-rank-is-set-freely-by-the-admin.md) | The member rank is set freely by the admin | Accepted |
| [0349](0349-external-catalogue-identity-presence-and-application.md) | External catalogue identity, presence and application are separate contracts | Accepted |
| [0350](0350-every-order-viewer-sees-the-linked-stock-owner-and-location.md) | Every viewer of a job order sees the owner and location of its linked stock | Accepted |
| [0351](0351-refinery-orders-are-an-exchange-resource-with-direct-writes.md) | Refinery orders are an Exchange resource with direct writes | Accepted |
| [0352](0352-one-explicit-bank-access-policy.md) | Apply one explicit access policy to bank account reads and writes | Accepted · amended by [ADR-0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) |
| [0353](0353-an-over-limit-confirm-stays-an-attestation-that-names-the-approver.md) | An over-limit confirm stays an attestation that names the approver | Accepted |
| [0354](0354-bank-resources-on-the-exchange.md) | Expose scoped bank reads and booking requests through the Exchange | Accepted |
| [0355](0355-roles-are-held-in-the-basetool-database.md) | Roles are held in the Basetool database | Accepted |
| [0356](0356-job-orders-use-profit-hierarchy-responsibility-and-participation.md) | Job orders use Profit hierarchy responsibility and participation | Accepted |
| [0357](0357-optional-auec-bank-effects-use-a-thin-composition-adapter.md) | Optional aUEC Bank effects use a thin composition adapter | Accepted |
| [0358](0358-one-configured-transfer-fee-policy-serves-bank-and-orders.md) | One configured transfer-fee policy serves Bank and orders | Accepted |
| [0359](0359-orders-record-money-operations-and-replay-their-outcomes.md) | Orders record money operations and replay their outcomes | Accepted |
| [0360](0360-material-promises-track-uncovered-demand-and-explicit-provision.md) | Material promises track uncovered demand and explicit provision | Accepted |
| [0361](0361-a-wiki-manufacturer-follows-its-uuid-change-and-a-wiki-duplicate-becomes-an-alias.md) | A Wiki manufacturer follows its UUID change, and a Wiki duplicate becomes an alias | Accepted |
| [0362](0362-an-offer-write-and-a-lager-delete-take-turns-on-the-row-lock.md) | An offer write and a Lager delete take turns on the row lock | Accepted · amended by [ADR-0363](0363-a-lager-row-is-locked-in-one-statement-without-a-join.md) |
| [0363](0363-a-lager-row-is-locked-in-one-statement-without-a-join.md) | A Lager row is locked in one statement without a join | Accepted |
| [0364](0364-operational-scripts-share-explicit-source-and-failure-contracts.md) | Operational scripts share explicit source and failure contracts | Accepted |
| [0365](0365-domain-operations-and-http-families-have-focused-owners.md) | Domain operations and HTTP families have focused owners | Accepted |
| [0366](0366-shared-technical-algorithms-have-one-runtime-owner.md) | Shared technical algorithms have one runtime owner | Accepted |
| [0367](0367-role-sections-and-transaction-resources-have-independent-lifetimes.md) | Role sections and transaction resources have independent lifetimes | Accepted |
| [0368](0368-bank-export-snapshots-and-rendering-have-separate-lifetimes.md) | Bank export snapshots and rendering have separate lifetimes | Accepted |
| [0369](0369-frontend-operations-own-completion-and-wire-resources-are-derived.md) | Frontend operations own completion and wire resources are derived | Accepted |
| [0370](0370-the-lager-books-every-item-of-a-stocked-type-beside-blueprint-outputs.md) | The Lager books every item of a stocked type beside the blueprint outputs | Accepted · follow-up [ADR-0372](0372-the-materialboerse-names-an-item-without-a-blueprint-by-its-catalogue-row.md) |
| [0371](0371-the-basetool-follows-the-websites-design-3-0.md) | The Basetool follows the website's Design 3.0 | Accepted |
| [0372](0372-the-materialboerse-names-an-item-without-a-blueprint-by-its-catalogue-row.md) | The Materialbörse names an item without a blueprint by its catalogue row | Accepted |
| [0373](0373-an-admin-hides-a-game-item-as-not-obtainable-in-a-column-of-its-own.md) | An admin hides a game item as not obtainable, in a column of its own | Accepted |
| [0374](0374-the-active-org-unit-context-has-one-pin-rule-and-a-stored-choice.md) | The active org-unit context has one pin rule and a stored choice | Accepted |
| [0375](0375-operation-payout-inputs-freeze-while-paid.md) | Operation payout inputs freeze while any participant is marked paid | Accepted |
| [0376](0376-mission-templates-have-one-owner-and-revision.md) | Mission templates have one owner and revision | Accepted |
| [0377](0377-review-actions-validate-current-source-identities.md) | Review actions validate current source identities | Accepted |
| [0378](0378-navigation-and-list-surfaces-have-distinct-edges.md) | Navigation and list surfaces have distinct edges | Accepted |
| [0379](0379-a-wiki-vehicle-follows-its-p4k-guid-across-a-game-uuid-change.md) | A Wiki vehicle follows its P4K GUID across a game UUID change | Accepted |
| [0380](0380-the-patchchange-module-records-patch-changes-and-runs-their-effects.md) | The `patchchange` module records patch changes and runs their effects | Accepted |
| [0381](0381-the-live-time-decides-what-a-patch-change-touches.md) | The live time decides what a patch change touches | Accepted |
| [0382](0382-patch-effects-are-excepted-from-the-invalid-responsibility-gate.md) | Patch effects are excepted from the invalid-responsibility gate | Accepted |
| [0383](0383-a-patch-change-relocation-moves-stock-in-place.md) | A patch change's relocation moves stock and ships in place | Accepted |
| [0384](0384-the-currency-wipe-resets-the-bank-as-of-the-live-time.md) | The currency wipe resets the Bank as of the live time | Accepted |
| [0385](0385-session-gates-are-one-spi-the-domains-implement.md) | Session gates are one SPI the domains implement | Accepted |
| [0386](0386-the-coarse-ship-origin-is-exchanged.md) | The coarse ship origin is exchanged; purchase data still is not | Accepted |
| [0387](0387-mission-template-parts-are-optional-and-applied-by-choice.md) | Mission template parts are optional and applied by choice | Accepted |
| [0388](0388-the-session-store-gets-a-redis-the-ingest-gateway-cannot-reach.md) | The session store gets a Redis the ingest gateway cannot reach | Accepted |
| [0389](0389-the-ingest-gateway-runs-no-lua-in-redis.md) | The ingest gateway runs no Lua in Redis | Accepted |
| [0390](0390-every-formatter-runs-from-spotless-and-a-pre-push-hook-holds-every-agent-to-it.md) | Every formatter runs from `spotlessApply`, and a pre-push hook holds every agent to it | Accepted |
| [0391](0391-native-tool-versions-are-proposed-weekly-from-their-publishers-digests.md) | Native tool versions are proposed weekly from their publishers' digests | Accepted · amended by [ADR-0507](0507-ci-trust-boundaries.md) and [ADR-0515](0515-verify-ci-tool-origins.md) |
| [0392](0392-the-p4k-import-resolves-ship-identity-conflicts-itself.md) | The P4K import resolves ship identity conflicts itself | Accepted |
| [0393](0393-p4k-item-cases-open-only-where-an-admin-can-decide.md) | P4K item cases open only where an admin can decide something | Accepted |
| [0394](0394-the-p4k-import-resolves-manufacturer-families-and-borrowed-names-itself.md) | The P4K import resolves manufacturer families and borrowed names itself | Accepted |
| [0395](0395-the-p4k-import-links-starmap-objects-and-shops-by-more-keys-and-opens-no-case-without-a-counterpart.md) | The P4K import links starmap objects and shops by more keys and opens no case without a counterpart | Accepted |
| [0396](0396-the-p4k-import-keys-commodities-by-their-resource-type.md) | The P4K import keys commodities by their resource type | Accepted |
| [0397](0397-the-edge-restarts-outside-the-applications-restart-window.md) | The edge restarts outside the applications' restart window | Accepted |
| [0398](0398-the-stack-leaves-the-java-25-lts-for-java-27.md) | The stack leaves the Java 25 LTS for Java 27 | Accepted |
| [0399](0399-a-postgresql-major-moves-by-dump-and-restore-beside-the-old-cluster.md) | A PostgreSQL major moves by dump and restore beside the old cluster | Accepted |
| [0400](0400-a-material-handover-credits-lines-and-keeps-the-requested-amount.md) | A material handover credits its lines and keeps the requested amount | Accepted |
| [0401](0401-maven-central-is-read-through-googles-mirror-first.md) | Maven Central is read through Google's mirror first | Accepted · amended by [ADR-0436](0436-a-plugin-marker-only-maven-central-holds-is-read-through-the-mirror.md) |
| [0402](0402-per-interface-network-sysctls-are-set-by-glob-and-the-boot-is-checked-not-healed.md) | Per-interface network sysctls are set by glob, and the boot is checked, not healed | Accepted |
| [0403](0403-the-service-users-podman-writes-its-events-to-a-file.md) | The service user's podman writes its events to a file, not to the journal | Accepted |
| [0404](0404-only-a-ship-type-the-game-files-list-is-offered-and-set-anew.md) | Only a ship type the game files list is offered and set anew | Accepted · amended by [ADR-0420](0420-a-concept-ship-may-be-held-but-never-flown.md) |
| [0405](0405-a-fragment-swap-waits-for-a-press-inside-its-container-to-end.md) | A fragment swap waits for a press inside its container to end | Accepted |
| [0406](0406-the-job-order-feed-moves-on-a-fingerprint-of-the-carried-read.md) | The job-order feed moves on a fingerprint of the carried read | Accepted |
| [0407](0407-job-orders-on-the-exchange.md) | Expose scoped job-order reads and explicit aUEC order actions through the Exchange | Accepted |
| [0408](0408-job-order-commands-take-the-writer-rule-the-read-check-and-the-actor-as-parameters.md) | Job-order commands take the writer rule, the read check and the actor as parameters | Accepted |
| [0409](0409-every-file-export-follows-its-formats-current-standard.md) | Every file export follows its format's current standard; PDFs are PDF/A-4 | Accepted |
| [0410](0410-every-backend-pdf-is-tagged-pdf-ua-2-and-well-tagged-pdf.md) | Every backend PDF is tagged: PDF/UA-2 and Well-Tagged PDF through a layout layer of our own on OpenPDF | Accepted |
| [0411](0411-unsaved-create-form-input-is-kept-as-a-tab-scoped-draft.md) | Unsaved create-form input is kept as a tab-scoped draft in sessionStorage | Accepted |
| [0412](0412-the-data-export-decides-every-column-of-the-members-tables.md) | The data export decides every column of the member's tables and every table hanging off them | Accepted |
| [0413](0413-every-export-section-names-its-processing-and-the-export-carries-the-art-15-information.md) | Every export section names its processing, and the export carries the Art. 15(1) and (2) information | Accepted |
| [0414](0414-the-portability-marker-follows-the-lawful-basis-and-who-provided-the-rows.md) | The portability marker follows the lawful basis and who provided the rows | Accepted |
| [0415](0415-the-export-carries-the-members-own-acts-without-the-other-person.md) | The export carries the member's own acts, without the other person | Accepted |
| [0416](0416-an-erasure-register-keeps-account-deletions-in-force.md) | An erasure register keeps account deletions in force | Accepted |
| [0417](0417-the-json-columns-are-mapped-by-one-explicit-jackson-3-mapper.md) | The JSON columns are mapped by one explicit Jackson 3 mapper | Accepted |
| [0418](0418-the-stable-promotion-stops-on-changed-host-scripts-until-confirmed.md) | The stable promotion stops on changed host scripts until the role run is confirmed | Accepted · narrowed by [ADR-0522](0522-inactive-testing-host-for-1-31-0.md) · narrowed by [ADR-0530](0530-release-1-31-1-checks.md) |
| [0419](0419-the-rsi-loaner-article-is-the-only-loaner-source.md) | The RSI loaner article is the only loaner source | Accepted |
| [0420](0420-a-concept-ship-may-be-held-but-never-flown.md) | A concept ship may be held but never flown | Accepted · p4kx non-flight-ready dataset pending |
| [0421](0421-loaners-are-system-managed-ship-rows.md) | Loaners are system-managed ship rows | Accepted |
| [0422](0422-the-licence-page-also-lists-the-third-party-layers-of-the-public-sandbox-images.md) | The licence page also lists the third-party layers of the public sandbox images | Accepted |
| [0423](0423-the-licence-page-lists-the-libraries-the-images-carry.md) | The licence page lists the libraries the images carry | Accepted |
| [0424](0424-the-public-surface-names-only-what-its-operation-needs.md) | The public surface names only what its operation needs | Accepted |
| [0425](0425-the-e2e-suite-runs-in-two-shards-per-matrix-cell.md) | The E2E suite runs in two shards per matrix cell | Accepted · amended by [ADR-0498](0498-pull-requests-run-the-whole-e2e-suite-on-chromium-and-the-browser-sensitive-part-on-the-others.md) |
| [0426](0426-the-edge-redacts-its-error-log-bounds-each-body-and-forwards-only-its-own-headers.md) | The edge redacts its error log, bounds each body and forwards only its own headers | Accepted |
| [0427](0427-admin-rights-require-a-second-factor-the-identity-provider-attests-in-the-token.md) | Admin rights require a second factor the identity provider attests in the token | Accepted |
| [0428](0428-each-service-logs-in-to-its-database-as-a-non-superuser-owner-role.md) | Each service logs in to its database as a non-superuser owner role | Accepted |
| [0429](0429-the-backend-serves-as-a-dml-only-runtime-role-and-migrates-in-a-one-shot-step.md) | The backend serves as a DML-only runtime role and migrates in a one-shot step | Accepted |
| [0430](0430-the-audit-event-types-are-one-enum-per-audited-area-behind-a-sealed-interface.md) | The audit event types are one enum per audited area behind a sealed interface | Accepted |
| [0431](0431-global-blueprint-aliases-require-catalogue-evidence-or-review.md) | Global blueprint aliases require catalogue evidence or review | Accepted |
| [0432](0432-no-association-is-typed-to-an-orgunit-subclass.md) | No association is typed to an `OrgUnit` subclass | Accepted |
| [0433](0433-money-and-assignees-enroll-job-order-workers-automatically.md) | Money and assignees enroll job-order workers automatically | Accepted |
| [0434](0434-the-alert-rule-unit-tests-are-held-to-a-counted-cost-budget.md) | The alert rule unit tests are held to a counted cost budget | Accepted |
| [0435](0435-an-order-account-payout-leaves-the-custodian-to-bank-staff.md) | An order-account payout leaves the custodian to Bank staff | Accepted |
| [0436](0436-a-plugin-marker-only-maven-central-holds-is-read-through-the-mirror.md) | A plugin marker only Maven Central holds is read through the mirror | Accepted |
| [0437](0437-a-deposit-into-an-order-account-position-leaves-the-custodian-to-bank-staff.md) | A deposit into an order account position leaves the custodian to Bank staff | Accepted |
| [0438](0438-personal-holders-reach-the-bank-only-through-accounts.md) | Personal holders reach the Bank only through accounts | Accepted |
| [0439](0439-internal-transport-is-mutual-tls-1-3-and-the-edge-serves-http-3-without-haproxy.md) | Internal transport is mutual TLS 1.3 on P-384, and the edge serves HTTP/3 without haproxy | Accepted |
| [0440](0440-a-release-is-what-one-release-images-run-published.md) | A release is what one release-images run published, proven by its signature | Accepted · amended by [ADR-0509](0509-verify-promotion-provenance.md) · narrowed by [ADR-0522](0522-inactive-testing-host-for-1-31-0.md) |
| [0441](0441-the-public-repository-names-no-private-infrastructure.md) | The public repository names no private infrastructure, and gitleaks rules hold the line | Accepted |
| [0442](0442-every-internal-tls-handshake-prefers-the-hybrid-post-quantum-key-exchange.md) | Every internal TLS handshake prefers the hybrid post-quantum key exchange X25519MLKEM768 | Accepted |
| [0443](0443-keycloak-runs-on-an-image-of-our-own-on-the-java-25-lts.md) | Keycloak runs on an image of our own, on the Java 25 LTS | Accepted |
| [0444](0444-chosen-error-prone-checks-fail-the-build.md) | Chosen Error Prone checks fail the build | Accepted |
| [0445](0445-a-fix-is-checked-against-the-code-before-the-fix.md) | A fix is checked against the code before the fix: its new tests must fail there (informative) | Accepted |
| [0446](0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md) | The P4K import reads the reduced Basetool catalogue of p4kx 0.5 | Accepted |
| [0447](0447-stored-change-digests-share-one-canonical-encoding-in-the-kernel.md) | Stored change digests share one canonical encoding in the kernel | Accepted |
| [0448](0448-the-p4k-import-stores-each-values-origin-bound-to-the-value-by-a-digest.md) | The P4K import stores each value's origin, bound to the value by a digest | Accepted |
| [0449](0449-a-weapons-damage-and-fire-rate-are-stored-per-fire-mode-and-ammunition.md) | A weapon's damage and fire rate are stored per fire mode and ammunition | Accepted |
| [0450](0450-the-p4k-import-proposes-storage-places-and-an-admin-confirms-or-dismisses-them.md) | The P4K import proposes storage places, and an admin confirms or dismisses them | Accepted · amended by [ADR-0480](0480-a-storage-place-and-its-starmap-object-share-one-id.md) |
| [0451](0451-ship-types-carry-rsi-identities-from-p4kxs-curated-sources.md) | Ship types carry RSI identities from p4kx's curated sources | Accepted |
| [0452](0452-the-p4k-import-keeps-the-reputation-records-and-reads-the-contracts-in-part.md) | The P4K import keeps the reputation records and reads the contracts in part | Accepted |
| [0453](0453-catalogue-upkeep-is-a-permission-the-catalogue-curator-role-carries.md) | Catalogue upkeep is a permission the Catalogue Curator role carries | Accepted |
| [0454](0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md) | P4K corrections are an overlay on the parsed export | Accepted |
| [0455](0455-member-reputation-is-its-own-module-keyed-by-faction-and-scope.md) | Member reputation is its own module, keyed by faction and scope | Accepted |
| [0456](0456-scmdb-corrections-are-read-per-build-and-followed-at-apply.md) | scmdb corrections are read per build and followed at APPLY | Accepted |
| [0457](0457-an-items-own-default-loadout-is-stored-as-a-port-tree-beside-the-ships.md) | An item's own default loadout is stored as a port tree beside the ship's | Accepted |
| [0458](0458-a-loadout-fit-rule-judges-conservatively-and-trusts-the-factory-occupant.md) | A loadout fit rule judges conservatively and trusts the factory occupant | Accepted · amended by [ADR-0491](0491-a-loadout-stores-only-what-the-member-set.md) |
| [0459](0459-a-ships-container-sizes-are-derived-from-its-cargo-grids-in-any-orientation.md) | A ship's container sizes are derived from its cargo grids, in any orientation | Accepted |
| [0460](0460-a-code-scanning-category-names-the-scanned-image-never-its-version.md) | A code-scanning category names the scanned image, never its version | Accepted |
| [0461](0461-the-patch-change-trigger-holds-the-profit-hierarchy-exclusively.md) | The patch-change trigger holds the Profit hierarchy exclusively | Accepted |
| [0462](0462-the-basetool-follows-the-live-design-3-0-for-text-status-and-forms.md) | The Basetool follows the live Design 3.0 for text, status and forms | Accepted |
| [0463](0463-a-list-of-named-groups-with-their-own-fields-renders-as-group-bands.md) | A list of named groups with their own fields renders as group bands | Accepted |
| [0464](0464-values-by-crafting-quality-follow-the-p4kx-formula-contract.md) | Values by crafting quality follow the p4kx formula contract | Accepted · decision 5 replaced by [ADR-0493](0493-the-calculator-shows-evidenced-values-and-p4kx-owns-every-formula.md) |
| [0465](0465-the-catalogue-reaches-clients-in-a-member-and-a-public-variant.md) | The catalogue reaches exchange clients in a member and a public variant | Accepted |
| [0466](0466-catalogue-domains-are-delivered-as-versioned-snapshots.md) | Catalogue domains are delivered as versioned snapshots | Accepted |
| [0467](0467-the-catalogue-has-an-anonymous-public-route.md) | The catalogue has an anonymous public route | Accepted |
| [0468](0468-members-get-the-english-display-names-of-contracts-and-factions.md) | Members get the English display names of contracts and factions | Accepted · amended by [ADR-0475](0475-trade-routes-on-the-exchange.md) |
| [0469](0469-catalogue-routes-narrow-to-their-domain-scopes-after-a-transition.md) | Catalogue routes narrow to their domain scopes after a transition | Accepted |
| [0470](0470-trade-routes-run-on-an-own-engine-over-the-synced-uex-prices.md) | Trade routes run on an own engine over the synced UEX prices | Accepted |
| [0471](0471-route-durations-come-from-an-own-travel-time-model-on-p4k-drive-data.md) | Route durations come from an own travel-time model on P4K drive data | Accepted · amended by [ADR-0481](0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md) |
| [0472](0472-the-route-search-is-pure-java-without-a-native-solver.md) | The route search is pure Java without a native solver | Accepted · amended by [ADR-0523](0523-limit-distinct-commodities-per-ship.md) |
| [0473](0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md) | Route computations are Redis-held jobs with a shared result cache | Accepted |
| [0474](0474-convoy-routes-share-one-stop-sequence-with-cash-per-ship.md) | Convoy routes share one stop sequence with cash per ship | Accepted · amended by [ADR-0506](0506-rank-short-convoy-routes-by-each-ships-budget.md) and [ADR-0523](0523-limit-distinct-commodities-per-ship.md) |
| [0475](0475-trade-routes-on-the-exchange.md) | Trade routes on the exchange | Accepted |
| [0476](0476-shared-routes-are-frozen-copies-behind-a-member-only-share-code.md) | Shared routes are frozen copies behind a member-only share code | Accepted · amended by [ADR-0494](0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md) |
| [0477](0477-unit-and-mission-routes-are-independent-copies-with-a-binding-mission-plan.md) | Unit and mission routes are independent copies, and a mission route's stored plan is binding until a manager updates it | Accepted |
| [0478](0478-stop-ratings-are-anonymous-per-visit-reports-one-member-one-vote-decayed-by-half-life-organisation-wide.md) | Stop ratings are anonymous per-visit reports, one member one vote, decayed by half-life, organisation-wide | Accepted |
| [0479](0479-route-flights-are-server-held-copies-with-per-part-locking-and-one-shared-flight-per-mission-route.md) | Route flights are server-held copies with per-part locking and one shared flight per mission route | Accepted |
| [0480](0480-a-storage-place-and-its-starmap-object-share-one-id.md) | A storage place and its starmap object share one id | Accepted |
| [0481](0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md) | Travel geometry and the starmap are two modules, and stock reaches the map through an SPI | Accepted |
| [0482](0482-the-starmap-draws-three-views-from-one-scene.md) | The starmap draws three views from one scene | Accepted |
| [0483](0483-the-starmap-draws-stock-route-and-measurement-as-layers-that-supply-data-only.md) | The starmap draws stock, route and measurement as layers that supply data only | Accepted |
| [0484](0484-three-js-is-the-frontends-first-third-party-library-minified-by-us-and-loaded-for-3d-only.md) | three.js is the frontend's first third-party library, minified by us and loaded for 3D only | Accepted · amended by [ADR-0529](0529-trade-route-planner-loaders.md) |
| [0490](0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md) | The loadout module owns the loadouts of hangar ships | Accepted |
| [0491](0491-a-loadout-stores-only-what-the-member-set.md) | A loadout stores only what the member set | Accepted |
| [0492](0492-erkul-is-linked-and-never-read.md) | Erkul is linked and never read | Accepted |
| [0493](0493-the-calculator-shows-evidenced-values-and-p4kx-owns-every-formula.md) | The calculator shows evidenced values and p4kx owns every formula | Accepted |
| [0494](0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md) | Shared loadouts are live and one module owns every share code | Accepted |
| [0495](0495-loadouts-are-a-resource-of-their-own-on-the-exchange.md) | Loadouts are a resource of their own on the exchange | Accepted |
| [0496](0496-backups-go-to-an-append-only-store-one-repository-per-month.md) | Backups go to an append-only store, one repository per month | Accepted |
| [0497](0497-the-fan-kit-band-shows-one-trademark-attribution.md) | The Fan Kit band shows one trademark attribution | Accepted |
| [0498](0498-pull-requests-run-the-whole-e2e-suite-on-chromium-and-the-browser-sensitive-part-on-the-others.md) | Pull requests run the whole E2E suite on Chromium and only its browser-sensitive part on Firefox and WebKit | Accepted |
| [0499](0499-the-build-runs-in-two-jobs-and-only-ci-on-main-writes-the-gradle-caches.md) | The build runs in two jobs, and only CI on `main` writes the Gradle caches | Accepted · amended by [ADR-0502](0502-the-backends-tests-run-in-two-parallel-jobs.md) |
| [0500](0500-a-release-can-be-installed-without-starting-it.md) | A release can be installed without starting it, and the timer waits until it is applied | Accepted |
| [0501](0501-a-factory-part-without-an-item-keeps-its-values-by-game-guid.md) | A factory part without an item keeps its values by game GUID | Accepted |
| [0502](0502-the-backends-tests-run-in-two-parallel-jobs.md) | The backend's tests run in two parallel jobs | Accepted · amended by [ADR-0521](0521-bounded-main-build.md) |
| [0503](0503-the-backend-keeps-the-idempotency-key-of-a-write-that-only-adds.md) | The backend keeps the idempotency key of a write that only adds | Accepted |
| [0504](0504-trade-routes-count-with-average-prices-and-a-margin-and-show-ranges-as-a-hint.md) | Trade routes count with average prices and a margin, and show price ranges as a hint | Accepted |
| [0505](0505-a-page-says-from-when-its-state-is-when-it-joins-a-room.md) | A page says from when its state is when it joins a live-sync room | Accepted |
| [0506](0506-rank-short-convoy-routes-by-each-ships-budget.md) | Rank short convoy routes by each ship's budget | Accepted |
| [0507](0507-ci-trust-boundaries.md) | Separate dependency execution, maintenance and release tagging | Accepted |
| [0508](0508-release-index-identity.md) | Verify the image index before signing and release tagging | Accepted |
| [0509](0509-verify-promotion-provenance.md) | Verify release and origin attestations before approving promotion | Accepted |
| [0512](0512-verified-ansible-controller.md) | Verify one Ansible controller for CI and host provisioning | Accepted |
| [0513](0513-dependency-review-verdict.md) | Require an explicit dependency review verdict | Accepted |
| [0514](0514-allow-individual-action-repositories.md) | Review individual action repositories and their transitive references | Accepted |
| [0515](0515-verify-ci-tool-origins.md) | Verify CI tool origins before accepting updates | Accepted |
| [0516](0516-runner-egress.md) | Review runner egress before enforcing destination limits | Accepted |
| [0517](0517-reviewed-runtime-bases.md) | Review signed runtime bases as a pair | Accepted |
| [0518](0518-repository-policy-monitor.md) | Observe GitHub protections with a separate read-only identity | Accepted |
| [0519](0519-observe-supply-chain-evidence.md) | Measure supply chain verification independently of publication | Accepted · narrowed by [ADR-0530](0530-release-1-31-1-checks.md) |
| [0520](0520-immutable-release-evidence.md) | Retain signed evidence with the immutable release | Accepted |
| [0521](0521-bounded-main-build.md) | Bound concurrency during the main cache build | Accepted |
| [0522](0522-inactive-testing-host-for-1-31-0.md) | Confirm production alone for 1.31.0 while testing is inactive | Accepted · narrowed by [ADR-0530](0530-release-1-31-1-checks.md) |
| [0523](0523-limit-distinct-commodities-per-ship.md) | Limit distinct commodities per ship and leg | Accepted |
| [0524](0524-trade-route-demand-evidence.md) | Distinguish forecast demand from destination inventory | Accepted |
| [0525](0525-uex-market-observations.md) | Keep changes to public UEX quotes in receipt order | Accepted |
| [0526](0526-check-packing-after-route-selection.md) | Check packing after route selection | Accepted |
| [0527](0527-native-readiness-probe.md) | Use one native readiness probe for the three applications | Accepted |
| [0528](0528-version-public-drive-data.md) | Key public drive data by committed catalogue changes | Accepted |
| [0529](0529-trade-route-planner-loaders.md) | Load planner results, flight controls and small maps on demand | Accepted |
| [0530](0530-release-1-31-1-checks.md) | Limit two operational exceptions to the 1.31.1 release | Accepted |
| [0531](0531-private-starmap-media.md) | Restrict shared surface media to the private starmap | Accepted |
| [0532](0532-bind-surface-revisions-per-system.md) | Bind independently validated surface revisions per star system | Accepted |
