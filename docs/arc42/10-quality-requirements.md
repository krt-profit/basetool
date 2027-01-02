# 10. Quality requirements

> **JobOrder acceptance:** The shared requirements track [access and lifecycle](../specs/orders-core.md) and [material contributions](../specs/orders-material-claims.md). The [aUEC acceptance matrix](../specs/orders-auec.md#req-orders-068--both-operating-modes-have-verifiable-end-to-end-evidence) links the worked examples and both browser journeys. [Bank integration acceptance](../specs/orders-auec-bank.md#req-orders-076---integration-preserves-access-evidence-and-external-boundaries) tracks rollback, authority, notices and the Exchange boundary.

## 10.1 The quality tree

```
Profit Basetool
├── Confidentiality  ── no surface without a login · per-member isolation · no PII in logs
├── Correctness      ── no lost update · ledger integrity · schema validated at start-up
├── Recoverability   ── restorable off-site backup, proven by a drill, not by a green job
├── Operability      ── one person can deploy, diagnose and restore it
├── Auditability     ── every mutation in an audited area is on an append-only trail
└── Responsiveness   ── shared surfaces update in place; a slow dependency degrades, not blanks
```

## 10.2 Quality scenarios

Each scenario is written so it could be *falsified*. The right-hand column names what would notice —
because a quality goal nobody measures is a preference, and a gate that cannot fail is decoration.

| # | Scenario | What notices |
| --- | --- | --- |
| Q1 | An unauthenticated request reaches any URL other than the landing page or the legal pages and receives content. | `blackbox-members-only` and `blackbox-public-surface` probes; ADR-0159 |
| Q2 | Two members edit the same aggregate; the later write silently overwrites the earlier. | Optimistic locking → HTTP 409; the section-counter tests |
| Q3 | Two members edit *unrelated sections* of the same aggregate and one gets a 409. | Treated as a defect: per-section counters (§8.4) |
| Q4 | A member's name, e-mail or a token appears in a log line. | The unconditional logging rule; the Alloy masking gate (`alloy-log-masking` CI job) |
| Q5 | The nightly backup reports success while its snapshot cannot actually be restored. | `restore-drill.sh` scores **eight** artifacts from the restored snapshot; `RestoreDrillArtifactNotRestorable` |
| Q6 | A public name's certificate is within 14 days of expiry. | `CertificateExpiringSoon` on `probe_ssl_earliest_cert_expiry`; the certificate *files* are covered separately by the `basetool-cert-expiry` collector and `CertificateFileExpiringSoon` |
| Q7 | A deploy applies an image whose signature does not verify. | `deploy.sh` Cosign-verifies every digest *before* pulling; fail-closed |
| Q8 | A scheduled job silently stops running. | Per-timer `last_success_timestamp` metrics with staleness alerts |
| Q9 | Keycloak advertises an issuer the applications do not validate, and all three die at start-up. | The `keycloak-issuer` CI gate renders every stack through `docker compose config` and compares them |
| Q10 | A new mutation lands in an audited area with no audit event. | `REQ-AUDIT-001` coverage list; review |
| Q11 | A metric is renamed and a dashboard or alert rule silently breaks. | The monitoring-moves-with-the-change rule; the dashboard and rule gates |
| Q12 | A backend call hangs and the page blanks instead of degrading. | Resilience4j Timeout/CircuitBreaker with logged transitions; `REQ-FE-*` |
| Q13 | A read's statement count starts growing with its row count, or a new foreign key ships without an index. | Hibernate `Statistics` statement-count tests (`BankReadNoNPlusOneTest`, `UserMappingNoNPlusOneTest`); `fail_on_pagination_over_collection_fetch`; `ForeignKeyIndexCoverageTest` over the live catalogue (`REQ-DATA-003`, `REQ-DATA-017`) |
| Q14 | A release is applied by older host scripts than it was built with (the 2026-10-10 v1.14.0 outage). | The bundle's `host-scripts.sha256` against the host every tick (`HostScriptDrift`, `HostScriptsCheckStale`); `deploy.sh` refuses a release whose apply-path scripts differ; the mandatory pre-promotion comparison (`REQ-OPS-045`) |
| Q15 | A material quantity receives credit twice after relocation/relinking, a connected correction leaves false credit, or concurrent demand/stock/promise writes exceed uncovered demand. | Public PostgreSQL integration and race checks against [REQ-ORDERS-024](../specs/orders-material-claims.md), quantity provenance tests and shared-view browser checks; the canonical requirement records actual acceptance. |
| Q16 | Changing a slot on a large ship makes the editor wait for the calculation. | [Largest-ship load test](../research/loadout-calculator-latency.md), statement budgets, the Loadouts dashboard and the `LoadoutCalculatorSlow` warning (REQ-LCALC-007, REQ-LOADOUT-054). |
| Q17 | A replacement host is offered a release with a missing image, an unexpected signer, incomplete revision evidence or changed scripts. | The [rebuild rehearsal](../supply-chain-rehearsal.md) checks refusal and recovery with services stopped (REQ-OPS-089). |
| Q18 | A route looks safer when it simply leaves more of the hold empty. | [Offline market comparison and flight protocol](../research/trade-route-comparison.md) track covered cargo and missed opportunities alongside shortfalls (REQ-TRADE-045). |

The pending [private surface design](../adr/0532-bind-surface-revisions-per-system.md)
sets intake, staging, rollback and rendering budgets. Its synthetic pack measures encoding and
transport sizes. Worker and device acceptance must measure the implemented path separately.

## 10.3 What operationalises them

- **306 alert rules** in six rule files — `apps`, `business`, `containers-runtime`,
  `infrastructure`, `meta`, `ops-automation` — with `promtool` unit tests beside them, plus 18
  LogQL alerts in the Loki ruler. The `meta`
  rules are the ones that matter most and are easiest to forget: they alert on the *monitoring
  itself* being silent, which is the failure mode that makes every other alert useless.
- **Eighteen Grafana dashboards** — host, containers, Spring apps, PostgreSQL, Redis, Keycloak,
  Basetool operations, edge, SSH host authentication, logs and errors, ops automation, P4K
  catalogue, meta monitoring, tracing, exchange (per client), trade routes, starmap, loadouts.
- **A large blackbox probe fleet** — not just liveness: the deny rules, the members-only boundary,
  the public surface, HSTS, forced SSL, internal TLS, IPv6 and DNS (A and AAAA) for both public
  names.
- **CI gates** that assert things review cannot: ADR numbering and registry, Flyway numbering,
  monitoring image pins, Grafana dashboards, Prometheus rules and the cost of their unit tests
  (REQ-OPS-069), the Prometheus, Alertmanager, Alloy
  and Loki configuration files (each checked by its own tool in the pinned image), log masking, the Keycloak issuer,
  Quadlet drift (which also checks the edge's trusted-address pins), the container runtime, the
  logging facade, PID-1 reaping, build-script input paths, ansible-lint, shellcheck,
  actionlint, zizmor, hadolint, gitleaks, SBOM coverage and freshness (each BOM proved against the resolved runtime classpath), the completeness of the E2E matrix, the sandbox and E2E Keycloak realms against their generator and the production provisioner (ADR-0225), the E2E SQL seeds and the E2E seeder's JDBC statements against the migrated schema (REQ-OPS-067), and the cosign
  signer identity (every copy anchored and identical).
- **A conformance suite** ([`check-conformance.py`](../../scripts/check-conformance.py)) that
  asserts invariants against a **running host** rather than against configuration — the recurring
  defect class here is a configuration that is correct on disk and not in force in the process.

## 10.4 The quality goal with no automated gate

**Auditability of the documentation itself.** Specs, ADRs, the README, the role matrix and the wiki
are all required to move with the change — and nothing in CI can enforce the wiki half, because it
is a separate repository. That is a known, accepted gap, mitigated only by writing the rule into
every place a contributor or an agent starts.

### Catalogue failure isolation and convergence

The catalogue acceptance scenarios include copied UUIDs, both source arrival orders, partial
nonempty payloads, an invalid row between valid rows, wrong-identity detail responses, filtered
known assets, old-id reads, bounded bulk lookup queries, and complete rollback of reference
reassignment. Real PostgreSQL tests verify archive contents, every current FK owner, optimistic
versions, quantities and per-owner audit events. Deterministic HTTP fixtures verify pinned
versions, retries and exact durable counters; Prometheus rule tests cover incomplete, failed,
recovered and hung attempts. See [REQ-DATA-032…038](../specs/data-persistence.md).
