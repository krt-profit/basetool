# Technical and organisational measures (Art. 32 GDPR)

> **Doc type:** Living document — kept in sync with `main`. Last reviewed: 2026-11-22.

Art. 32 requires measures appropriate to the risk. This document does not restate them in the
abstract; each measure names **where it is enforced**, so a reader can check the claim rather than
trust it, and so a measure that is removed from the code becomes a visible contradiction here.

The processing is of moderate risk: no special categories under Art. 9, no criminal-offence data
under Art. 10, no payment data, no first or last names, and a population in the low hundreds. The
measures below are accordingly proportionate rather than exhaustive.

---

## Confidentiality

### Access control — who can reach the system

- **Single sign-on only.** Authentication runs through Keycloak (OIDC); the backend is a resource
  server, the frontend a confidential OAuth2 client. There is no local password store in the
  application (REQ-SEC-*, [`security-and-access.md`](../specs/security-and-access.md)).
- **Membership gate.** A Discord registration is admitted only if the account is a member of the
  organisation's guild with the required role; the check lives in the Keycloak SPI, before an account
  exists.
- **Admission is explicit.** A new non-admin registration is `PENDING` and holds **no** authorities
  until an admin approves it — fail-safe by construction, and independent of detecting any token
  claim (REQ-SEC-017).
- **Application roles come from the Basetool database.** The role gate refuses protected access
  for an account with no stored role (REQ-SEC-053/-088).
- **Administrative authority requires a second factor** attested by Keycloak in the token
  (REQ-SEC-082).

### Access control — what an authenticated caller may reach

- **Authorization is centralised** in `@PreAuthorize` on the controller layer, with the role
  hierarchy in [`ROLES_AND_PERMISSIONS.md`](../../ROLES_AND_PERMISSIONS.md). ArchUnit tests fail the
  build if an endpoint is added without a gate.
- **Per-subject isolation.** Personal aggregates are scoped to the caller's own subject in the
  service layer, not in the UI.
- **Org-unit tenancy.** Squadron-scoped data is filtered through the scope kernel (`RequestScopeResolver`, `AccessGateService`), with
  ArchUnit guards against an endpoint that forgets the scope
  ([`org-unit-tenancy.md`](../specs/org-unit-tenancy.md)).
- **Field-level redaction.** Members below the relevant role have sensitive fields stripped in the
  controller layer rather than merely hidden in the template (REQ-SEC-007).
- **No direct security-context access** outside the auth-helper seam — ArchUnit-enforced, so the
  "who is the caller" answer has exactly one source.
- **Connected applications** reach only the exchange routes on the ingest gateway, with
  DPoP-bound tokens and approved, member-consented capabilities. Database checks govern access
  to personal records and permitted unit stock, demand, refinery recipients, Bank and job-order
  records. Revoking an installation takes effect on its next request. The 90-day journal supports
  undo for eligible writes. Bank requests and job-order writes have their own correction or
  cancellation paths. See [Exchange access](../specs/external-exchange.md),
  [Bank requests](../specs/bank-exchange.md) and [job orders](../specs/orders-exchange.md).

### Encryption in transit

- **HTTPS everywhere**, terminated at the edge (native nginx, ADR-0162); the certificate is renewed
  automatically and a renewed certificate is not delivered until the edge can actually open it
  (REQ-OPS-026).
- **The internal hops are TLS as well** — the backend serves HTTPS, and the SMTP transport (when
  enabled) requires STARTTLS and fails rather than falling back to plaintext.
- **Session cookie** is `Secure`, `HttpOnly`, `SameSite=Lax` (REQ-SEC-025, pinned by
  `SessionCookieAttributesTest`). `Lax` is the deliberate value, because the login and links
  opened from other sites need the cookie on a cross-site top-level navigation.

### Encryption at rest

- **Backups are client-side encrypted** before leaving the host; the storage target only ever
  receives encrypted blobs (REQ-OPS-008). This is the copy that leaves the controller's own
  infrastructure, so it is the one that must be encrypted regardless of the target.
- **The TLS keystores stay with the service account**: each of the four services that serve TLS has
  its own keystore under `/etc/basetool/secrets/tls`, signed by the internal CA (REQ-SEC-070), owned
  by the unprivileged account the containers run as, and mounted read-only into that service's
  container alone (`quadlet/systemd/{backend,frontend,ingest,keycloak}.container`).

### Confidentiality of the operational record

- **Names, e-mail addresses and tokens are masked at the logging layer** — every sink, including the
  JSON appender, goes through `PiiMaskingPatternLayout` / `PiiMaskingLogstashEncoder`. This is a
  mechanism, not a convention: a developer who logs a user object does not defeat it.
- **Streams the application does not write are masked in the log shipper.** Keycloak's log
  (`username=`, `ipAddress=`), the raw container stdout of the three apps and the operator-script logs
  pass through masking stages in `monitoring/alloy/config.alloy` before they reach Loki; the stages
  themselves are gated by `scripts/check-alloy-log-masking.py` in CI (REQ-OBS-007). The edge access
  log and the host authentication and security logs keep client IPs deliberately, for 31 days
  (ADR-0072); the access log carries no query string, and every host-side file copy is held inside
  the same 31 days (REQ-OBS-010). No application log line carries a client IP (REQ-OBS-004).
- **Metrics and traces carry no personal data.** `ObservationPrivacyFilter` cuts query strings and
  reduces UUID and numeric path segments to placeholders before they can become metric tags or span
  attributes (REQ-OBS-006/-009).
- **The audit details payload is bounded** to ids, counts and non-personal labels — never user free
  text (REQ-AUDIT-001).
- **Monitoring surfaces are admin-only.**

---

## Integrity

- **Optimistic locking** on every write, with concurrent modification surfacing as HTTP 409 rather
  than a silent overwrite; fine-grained per-section counters where a coarse lock would force
  unrelated edits to collide.
- **An append-only audit trail** for every state-changing action in the audited areas, written in the
  same transaction as the business write, so the trail has no silent gaps (REQ-AUDIT-001).
- **Schema changes are migrations**, applied by Flyway with `ddl-auto = validate` in every profile —
  the schema can never drift from the entities without failing startup.
- **Ledger integrity is swept**, hourly, with a critical alert if the sweep stops running.
- **Input validation** at the boundary (Jakarta validation on write DTOs), and bounded free-text
  fields so an authenticated caller cannot store an unbounded blob.

---

## Availability and resilience

- **Automated, scheduled, encrypted, off-site backups**, daily, with a post-upload integrity check
  and a **weekly restore drill** — a backup nobody has restored is a hypothesis, not a backup
  (REQ-OPS-008, [`backup-recovery.md`](../specs/backup-recovery.md)).
- **Backups are consistent**, each database dumped from one transactionally consistent snapshot
  while the deploy lock keeps schema changes out (REQ-OPS-009).
- **Health-gated deploys with automatic rollback** on a failed health check (REQ-OPS-003).
- **Resilience4j** (timeout, retry, circuit breaker, bulkhead) around every backend call from the
  frontend, so a partial outage degrades rather than cascades.
- **Rate limiting** per subject and per client address, evaluated in memory, rejecting with HTTP 429.
- **Monitoring and alerting** across the stack, including alerts that fire when a *guard itself*
  stops running — a silent monitor is the failure mode that hides every other one.

---

## Runtime hardening

- **Rootless containers.** Since 2026-09-22 production runs on **rootless Podman** under a dedicated
  unprivileged account, on Rocky Linux 10 with **SELinux enforcing**; no container daemon runs as
  root (ADR-0163). The host itself is built by an Ansible role that sets SELinux to enforcing and
  scans the host against the OpenSCAP CIS Server Level 1 profile, with remediation opt-in (ADR-0188,
  `ansible/roles/basetool_host/tasks/60-hardening.yml`).
- **Every production container** is a generated Quadlet unit (`scripts/generate-quadlet.py` →
  `quadlet/systemd/`) with `NoNewPrivileges=true`, `DropCapability=ALL` (the ACME client alone adds
  back `CHOWN`), a `PidsLimit`, and a **read-only root filesystem** (ADR-0190). The stateful services
  run as their own uid rather than starting as root (ADR-0189); the application services run as a
  fixed non-root uid binding only high ports (REQ-OPS-014).
- **The deploy path is confined** by a systemd sandbox — `ProtectSystem=strict`, kernel and
  control-group protections, a capability **deny-list** that removes the capabilities able to
  reconfigure the host, load kernel code or read another process's memory, a seccomp allow-list
  (`@system-service @mount`), and a narrow set of writable paths (`scripts/basetool-deploy.service`,
  REQ-OPS-016). It reaches the service account through a sudoers rule naming two commands and one
  target user.
- **Pull-only delivery**: the host pulls; nothing is pushed into it and no inbound access is required
  (REQ-OPS-001). Backups are outbound-only for the same reason.
- **Artifacts are digest-pinned and signature-verified** on the host before they are applied
  (REQ-OPS-015), and a promotion is gated on the promoted digest's vulnerability scan (REQ-OPS-024).
- **No secrets in the delivered bundle** (REQ-OPS-005).

---

## Secure development

- **Static analysis in CI** — Checkstyle, SpotBugs, secret scanning (gitleaks), CodeQL, a
  dependency review on every pull request and a Trivy scan of the SBOMs, both failing on a HIGH or
  CRITICAL advisory.
- **An SBOM per shipped module** (REQ-OPS-025) and build provenance anchored outside the registry
  (REQ-OPS-023).
- **ArchUnit tests encode the security invariants** so they fail the build rather than a review.
- **Never real credentials in tests or local stacks** — a hard project rule with dedicated throwaway
  material, on the reasoning that anything entering a worktree, a CI log or a container volume has to
  be assumed leaked (ADR-0139).
- **Requirements move with the code**: a behaviour change without its spec change is incomplete, which
  is what keeps this document from going stale.

---

## Data protection by design and by default (Art. 25)

- **Minimisation by construction**: no first or last name is collected; the login flow takes what
  authentication needs and no more.
- **Sharing is opt-in, not opt-out**: the cross-org-unit blueprint visibility defaults to off and, when
  enabled, exposes the owner by display name only — never the subject id or e-mail.
- **Pseudonymous operational record**: logs carry an internal account id, not a name.
- **Deletion is designed, not improvised**: the deletion path enumerates every foreign key and states
  for each whether the row is purged, reassigned or unlinked, so what survives an erasure is a
  documented decision rather than an accident (REQ-DATA-008).
- **Retention windows are configuration with finite defaults**, swept automatically, rather than an
  admin remembering to clean up.

---

## Organisational measures

- **Production writes require explicit, per-action approval** by the repository owner; reading is
  permitted but never of secrets. This is the strictest rule in the project's contributor guidance
  and it outranks every convenience argument, including during an incident.
- **Admin access is limited** to the small group that needs it. Keycloak single sign-on and a
  verified second factor gate administrative authority.
- **Every administrative action in the audited areas is attributable** through the audit trail.
- **A documented process exists** for data-subject requests
  ([`data-subject-requests.md`](data-subject-requests.md)) and for personal-data breaches
  ([`data-breach-runbook.md`](data-breach-runbook.md)).

---

## Known limitations

Stated deliberately, because a measures document that lists only strengths is not a useful one.

- **Database storage is not separately encrypted at rest** beyond the host's own protections. The
  copy that leaves the infrastructure — the backup — is encrypted; the volume on the host is not.
  Accepted for the risk level, and revisited if the data categories change.
- **The deploy sandbox is looser than it was under Docker.** Rootless Podman needs user namespaces,
  the mount syscalls and a working `sudo`, so the unit keeps `RestrictNamespaces` off, widens the
  seccomp set by `@mount` and uses a capability deny-list instead of an empty bounding set — each
  measured and recorded in `scripts/basetool-deploy.service`. The trade is deliberate: the root-equivalent
  `docker` group membership it replaced was the larger exposure.
- **An erasure request is not applied to existing backups.** The data leaves as the snapshots expire,
  within roughly six months; re-erasure after a restore is part of the restore procedure.
- **The project is run voluntarily**, so availability is explicitly not warranted — stated in the
  terms of use rather than implied.
