> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-23.
> **Owner area:** OPS · **Related ADRs:** [ADR-0056](../adr/0056-offsite-encrypted-backup-to-nextcloud.md) ·
> [ADR-0496](../adr/0496-backups-go-to-an-append-only-store-one-repository-per-month.md)

# Backup & disaster recovery

## Context & goal

The production host carries irreplaceable state — two PostgreSQL databases (the backend
`krt_basetool` and the Keycloak `keycloak` realm/users), the edge's TLS certificates and ACME
account, the monitoring plane's state, and a handful of host secrets — but until this spec there was **no automated
backup of any of it**. A lost or corrupted host, a bad migration, an accidental delete, or a
ransomware event would be unrecoverable.

This spec pins the binding requirements for an **automated, scheduled, client-side-encrypted,
off-site** backup of everything needed for a full restore, plus a recurring proof that those
backups are actually recoverable. The implementation is `scripts/backup.sh` /
`scripts/restore-drill.sh` driven by the `basetool-backup.{service,timer}` and
`basetool-restore-drill.{service,timer}` systemd units; the operator runbook (the *how-to*) lives in
[`docs/backup.md`](../backup.md). The decision records are
[ADR-0056](../adr/0056-offsite-encrypted-backup-to-nextcloud.md) (restic, what is captured, the online
dump) and [ADR-0496](../adr/0496-backups-go-to-an-append-only-store-one-repository-per-month.md) (the
append-only store, one repository per month).

These requirements continue the `REQ-OPS-*` series begun in
[`deployment-delivery.md`](deployment-delivery.md) (`REQ-OPS-001..007`).

## Requirements

### REQ-OPS-008 — Automated, scheduled, encrypted, off-site backups

A scheduled job captures the full-restore surface (REQ-OPS-010), encrypts it **client-side**,
and stores it on an **off-site** target that is independent of the production host. Encryption
is mandatory and non-negotiable: every backup contains host secrets (`basetool.env`, keystore) and
PII (the Keycloak user database), so the storage target must never see plaintext and never holds the
repository password. The default schedule is **daily at 04:15 host-local**, with a post-upload
**integrity check**; the retention is REQ-OPS-074. Delivery is **outbound-only** (the host pushes;
nothing is pulled or exposed), consistent with the pull-only host posture of REQ-OPS-001.

The target is **append-only for the host**: the host may add snapshots and must not be able to delete
or change one, so whoever takes the host over cannot take the backups with it.

**Acceptance**

- [ ] `basetool-backup.timer` fires `backup.sh` daily at 04:15; `Persistent=true` catches up a missed run.
  That catch-up is the only run at boot — the timer does not pull the service in — and it waits for
  the service user's manager instead of failing (REQ-OPS-016, since 2026-09-25).
- [ ] The repositories are restic repositories (client-side encrypted, deduplicated); the storage target
  (an append-only `rest-server`, TLS 1.3 against a pinned certificate) only ever receives encrypted
  blobs and answers every delete by the host with `403`, locks excepted.
- [ ] Every UTC month has its own repository: `<RESTIC_REPOSITORY>-YYYY-MM` for the databases and the
  host configuration, `<RESTIC_REPOSITORY>-metrics-YYYY-MM` for the weekly Prometheus snapshot
  (`scripts/container-runtime.test.sh`, `scripts/backup-store-expire.test.sh`).
- [ ] The job runs `restic check` after each upload and never `forget` or `prune`
  (`scripts/container-runtime.test.sh`).
- [ ] The metrics are uploaded after the databases. A failing metrics upload makes the unit `failed`
  (`SystemdUnitFailed`) and does not unmark the databases as backed up.
- [ ] The job initialises a repository only when restic reports that it does not exist (exit
  code 10). A store that refuses (`401`, `403`), a wrong password or a lock is `FATAL` with restic's own
  error in the log, never an `init` over an existing repository; stale locks are cleared with
  `restic unlock` before the upload.
- [ ] The job opens no listening socket and requires no inbound access to the host.
- [ ] A successful run writes `basetool_backup_last_success_timestamp`; `BackupStaleOrMissing`
  pages when it is older than 26 h or absent, so a failed or never-run backup is not silent.
- [ ] The helper container that reads the secrets, certificates and `basetool.env` (and the restore drill's
  throwaway Postgres) runs only from a **digest-pinned** image — `db-backend`'s own `@sha256:` pin or
  an override carrying one. An unreadable unit, an unpinned tag or an unpinned override makes
  `backup.sh` / `restore-drill.sh` abort with `FATAL` before any container starts and without
  writing the success metric (`scripts/container-runtime.test.sh`).
- [ ] That helper container runs with `--log-driver=none`. It streams the material it reads to its
  stdout, and the service user's default log driver under systemd is journald, so without the flag
  every byte — the keystore, the TLS keys, the monitoring secrets, `grafana.db`, the TSDB snapshot —
  is also stored in the host journal (`scripts/container-runtime.test.sh`).

**Enforced by:** `scripts/backup.sh` · `scripts/lib/restic-repo.sh` · `scripts/basetool-backup.{service,timer}` · **Runbook:** [`docs/backup.md`](../backup.md)

### REQ-OPS-009 — Consistency from one snapshot per database, with the stack serving

The backup must be **consistent**, and the nightly run takes **no downtime** for it. Each
`pg_dump` reads one transactionally consistent MVCC snapshot of its database: the committed state
at one instant, which is the state the application already has to survive after a crash at that
instant. The job therefore dumps **online**, with every service running ([ADR-0056](../adr/0056-offsite-encrypted-backup-to-nextcloud.md)
amendment 1). It holds the same `flock` as `deploy.sh` across the dumps, so no release and no Flyway
migration changes a schema mid-dump, and it dumps `krt_basetool` **before** `keycloak`.

The two dumps are seconds apart and not of one instant. The only link between the databases is the
user's Keycloak id: a Keycloak account created between the two dumps exists in the restored realm
without its backend row, which the next login creates. The reverse order would leave a backend row
whose Keycloak account is missing, and a second, pending account on the member's next sign-up
(ADR-0142); that is why the order is fixed. Roles live in the backend database (ADR-0355), and the
Keycloak sessions are not in the dump (REQ-OPS-010), so nothing else crosses.

An operator may still pass **`--quiesce`**: the writer services (`frontend`, `backend`, `ingest`)
are stopped for the dumps and restarted before the upload, so the backend database stands still
while Keycloak's is dumped. That costs about two minutes of maintenance page (stop, dumps and the
restart until healthy), and a `trap` restarts the writers on every failure path.

**Acceptance**

- [ ] A run without flags stops no service and dumps `krt_basetool` before `keycloak`
  (`scripts/container-runtime.test.sh`).
- [ ] `backup.sh` acquires the same `flock` (`/run/lock/basetool-deploy.lock`) as `deploy.sh` before
  the first dump and dumps nothing while a deploy holds it (`scripts/container-runtime.test.sh`); it
  releases the lock before the upload.
- [ ] With `--quiesce`, `frontend`/`backend`/`ingest` are stopped before the first dump and started
  after the last, before the restic upload begins (`scripts/container-runtime.test.sh`); a `trap`
  restarts them on any failure path.
- [ ] The scheduled start is 04:15 host time (UTC on production).

**Enforced by:** `scripts/backup.sh` (flock, dump order, opt-in quiesce + trap) ·
`scripts/container-runtime.test.sh` · **Runbook:** [`docs/backup.md`](../backup.md)

### REQ-OPS-010 — Defined backup surface and explicit exclusions

The backup set is exactly what a full restore needs, and exclusions are deliberate, not
accidental. **Captured:** `pg_dump -Fc` of `krt_basetool`; `pg_dump -Fc` of `keycloak` (the live
source of truth — **not** the sanitized `realm-export.json`) **without the rows** of
`event_entity`, `admin_event_entity`, `offline_user_session` and `offline_client_session`
(`--exclude-table-data`): the event store expires after 30 days and must not live for months in the
backups, and a restore that drops the sessions only makes members and connected apps sign in again
(privacy policy, section 17); the **edge's TLS material and ACME
account state** (the `edge-certs`, `edge-acme-state` and `edge-acme-webroot` volumes); and the host
secrets/config needed to stand the stack up (`basetool.env`, `keystore.p12`, `realm-export.json`,
`keycloak/providers`, and the **two Redis ACL files**, `session-users.acl` and `shared-users.acl`,
ADR-0388); and the monitoring plane (ADR-0072) — the
Grafana SQLite database, the rendered monitoring secrets/certs, the Alertmanager state, and a weekly
Prometheus TSDB snapshot. **Excluded by design:** the Redis data of both instances — `appendonlydir` and
`dump.rdb`: the sessions transparently re-login, and the shared instance's exchange and ingest
state is rewritten from Postgres or expires within the hour — logs, and the Loki log store (the backups' retention would
silently extend the approved 31-day IP retention, ADR-0072); Tempo traces and exporter data are
regenerable.

> [!warning] Two of those were added on 2026-09-18, and their absence was a live gap
> This paragraph named *"the nginx-proxy-manager state ([…] SQLite config + Let's
> Encrypt)"* — and NPM had been removed from the stack. Its successor keeps the same material in
> three **named volumes**, and the backup captured none of them while still capturing the retired
> proxy's directory. So production's certificates and ACME account key were not in any snapshot: a
> rebuilt host would have had to **re-issue**, against Let's Encrypt's limit of five duplicate
> certificates per week for this SAN set — and the Podman migration's cutover explicitly *seeds*
> the certificates from the old host rather than re-issuing.
>
> `users.acl` was the second. It is **access control, not session data** (ADR-0088): redis-server is
> started with `--aclfile` and refuses to start without the file that names, and an ACL file missing
> a `default` entry makes redis reset that user to `nopass ~* &* +@all` at load. Nothing generates
> it — it is host-provisioned — so a restore without it produces a redis that does not come up, and
> a hand-written replacement that omits one line produces one that is wide open.
>
> Neither gap was visible, because REQ-OPS-011's drill restored the two database dumps and nothing
> else. The drill now asserts the presence of all three artifacts and reports each through
> `basetool_restore_drill_artifact_ok{artifact=…}`, which `RestoreDrillArtifactNotRestorable`
> already alerts on without a label matcher — so a future omission is a **critical** alert rather
> than a paragraph nobody re-reads.

Because `keystore.p12` is delivered root-owned and **not** world-readable (mode `0640` + a uid-1000
POSIX ACL — REQ-OPS-016, #1018), the backup — which runs as the unprivileged `deploy` user — reads it
through a throwaway **helper container** (the same mechanism used for the edge volumes, the redis
ACL, `realm-export.json` and `grafana.db`; under rootless Podman it runs as the service user, whose
namespace root can read them), never a direct `cp`. A direct copy `EACCES`es and, under `set -e`, aborts
the *entire* run — the 2026-07-06 regression, where tightening the keystore mode silently killed the
whole off-site backup, DB dumps included. A keystore read failure is therefore logged and **skipped**,
never fatal, so the irreplaceable database dumps always reach the repo.

Because the host-config archive carries the live secrets (`basetool.env`, `keystore.p12`, `realm-export.json`,
the `keycloak/providers` JARs, the redis ACL), a restore that follows a **suspected host
compromise** (ransomware is a named DR driver, above) restores *potentially-exposed* secrets. Such a restore must therefore be
followed by **rotation** of the restored secrets — the DB/Redis/Keycloak-admin passwords, the OIDC
client secrets, the SPI shared secret, the internal keystore, and the GHCR pull token — not treated
as clean. A restore for hardware loss / accidental deletion (no compromise suspected) does not.

**Acceptance**

- [ ] A backup contains both database dumps, the three `edge-*` volume archives, the host config
  (including both Redis ACL files), and — where the monitoring stack runs — the monitoring artifacts.
- [ ] The Redis data of both instances and the Loki log store are **not** in the backup set.
- [ ] The Keycloak DB dump — not `realm-export.json` — is the documented restore source for
  realm/users/clients.
- [ ] The restore runbook documents that a **compromise-driven** restore must be followed by
  rotating the restored secrets; a non-compromise restore need not.
- [ ] The restore runbook states that a snapshot taken **before the host-layout migration** (ADR-0319)
  predates the current keys, paths and realm and is not restored with these steps: the pointer is
  `git show v1.20.2:docs/HOST_LAYOUT_MIGRATION_RUNBOOK.md`, § 8, and the tools of that tag.

**Enforced by:** `scripts/backup.sh` (capture list) · **Runbook:** [`docs/backup.md`](../backup.md) → *What is and isn't backed up*, *Rotate secrets after a compromise-driven restore*

### REQ-OPS-011 — Recoverability is proven, not assumed

A backup that has never been restored is unverified. A **weekly** restore drill pulls the latest
off-site snapshot, restores **both** database dumps into a **throwaway** PostgreSQL instance, and
requires `pg_restore --exit-on-error` to complete without an ignored failure, then verifies public
table floors, validated check/foreign-key constraints and representative data against the dump.
The backend compares exact nonzero counts for `flyway_schema_history` and `org_unit`; Keycloak
compares `realm` and `client`. Counts are read without logging row contents. The drill touches **no**
production state, and a failure makes the unit report `failed` so it is caught.

**The databases are not the whole claim.** A host whose dumps restore perfectly still does not
come up without the edge's TLS material or the Redis ACLs, and a drill that looked only at the
dumps would report green over a snapshot that held neither. It therefore also asserts the **presence** of the non-database artifacts REQ-OPS-010 names — presence only, never
content, so nothing it logs can carry a key — and reports each through
`basetool_restore_drill_artifact_ok{artifact=…}`.

**Acceptance**

- [ ] `basetool-restore-drill.timer` runs `restore-drill.sh` weekly.
- [ ] The drill reads this month's repository, and the month before only while this month has none yet
  (`scripts/container-runtime.test.sh`).
- [ ] The drill restores into an ephemeral container and tears it down; it never writes to a
  production database, volume, or the live stack.
- [ ] An empty/garbage restore (no `flyway_schema_history` rows, or table counts below the floor)
  exits non-zero (`failed`).
- [ ] A snapshot missing the edge certificates, the ACME state or either Redis ACL reports
  `artifact_ok=0` for that artifact (`redis_session_acl`, `redis_shared_acl`), which `RestoreDrillArtifactNotRestorable` pages on.
- [ ] Every run writes `basetool_restore_drill_last_success_timestamp` (bumped only when both
  dumps restored and passed their content/constraint checks); `RestoreDrillStaleOrMissing` pages when it is older than 8 days — one weekly drill
  missed, plus a day of slack — or absent. It said 35 days until 2026-09-22, which let four
  consecutive weekly drills fail before anyone was told.

**Enforced by:** `scripts/restore-drill.sh` · `scripts/basetool-restore-drill.{service,timer}` · **Runbook:** [`docs/backup.md`](../backup.md)

No restore diagnostic is classified as harmless by default. A failing COPY, constraint creation,
content query or representative count comparison fails the drill and preserves its previous success
timestamp, even when the schema and Flyway table exist. Synthetic regression fixtures include
missing and partially restored data with an otherwise plausible schema.

### REQ-OPS-012 — Backup credentials are host-only secrets

The restic repository password and the store's login are host-only secrets in
`/etc/basetool/deploy/backup.env`, readable only by the backup user. They are **never** committed to git
and **never** carried in the `basetool-config` OCI bundle — the same prohibition REQ-OPS-005 places on
`basetool.env`/keystore. The repository password is **never** on the store or in a copy of it
(REQ-OPS-008). The login is a user of its own at the store that reaches only its own path, so a host
compromise is contained by replacing that one login.

**Acceptance**

- [ ] `/etc/basetool/deploy/backup.env` is mode `0600`/owner-restricted and outside the repo.
- [ ] No store login and no restic password appears in git history or the config bundle.
- [ ] The login reaches the logs in no form: it is passed as `RESTIC_REST_USERNAME` /
  `RESTIC_REST_PASSWORD` and never as part of `RESTIC_REPOSITORY`, which the scripts log.
- [ ] The runbook gives the store a user of its own for the host, not a shared or anonymous access.
- [ ] Every manual restic call in the runbook reads `backup.env` inside the target process; no
  command line it gives carries a credential value, because `sudo` and auditd log command lines
  and both logs reach Loki (REQ-OBS-007 `host_credential_mask`).

**Enforced by:** `/etc/basetool/deploy/backup.env` (host) · `scripts/backup.sh` (sources it, never logs it) · **Runbook:** [`docs/backup.md`](../backup.md) → *Set up the backup store*

### REQ-OPS-074 — The store deletes expired months itself

Backups hold personal data and must not outlive the retention the privacy policy states (section 17):
**a deleted record is gone from every backup after about six months**. The deletion runs by itself, on
the store, and needs neither the repository password nor any right of the host.

- The databases and the host configuration of a month go **120 days** after the month's newest snapshot,
  the metrics after **35 days**.
- Copies of the store count towards the six months: at most four weekly copies are kept.
- Nothing is deleted while backups are not arriving.

**Acceptance**

- [ ] `scripts/backup-store-expire.sh` runs daily on the store and deletes only
  `<name>-YYYY-MM` and `<name>-metrics-YYYY-MM` directories past their limit, and those set aside for
  a new password as `…-old` (`scripts/backup-store-expire.test.sh`).
- [ ] The age is the time the store wrote the newest snapshot file; a snapshot time claimed by the host
  does not count.
- [ ] Without a database snapshot from the last 48 hours the run deletes nothing and exits non-zero.
- [ ] An interrupted delete leaves no half repository under a month's name and is finished by the next
  run.
- [ ] After each upload the host asks for the months that must be gone four days after their limit and
  writes their number as `basetool_backup_overdue_repositories`; more than zero pages
  `BackupRetentionNotApplied`. A store that gives no clear answer writes no number, never a zero
  (`scripts/restic-repo.test.sh`).

**Enforced by:** `scripts/backup-store-expire.sh` · `scripts/lib/backup-months.sh` ·
`scripts/backup.sh` · **Runbook:** [`docs/backup.md`](../backup.md) → *Set up the backup store*

## Out of scope

- **Point-in-time recovery (PITR / WAL archiving).** Logical `pg_dump` snapshots give a per-day
  recovery point, which fits this app's size and RPO. Continuous WAL archiving is deliberately not
  pursued (see ADR-0056 alternatives); promote to an ADR if a sub-day RPO is ever required.
- **Restoring/rebuilding the host OS, Podman, the service and `deploy` users, the directory tree,
  the operational units, and the GHCR pull token.** These are the bootstrap concern of the
  `basetool_host` Ansible role ([ADR-0188](../adr/0188-the-host-bootstrap-is-an-ansible-role.md),
  [`ansible/README.md`](../../ansible/README.md)) and [`docs/deployment.md`](../deployment.md); the
  restore runbook in [`docs/backup.md`](../backup.md) assumes a bootstrapped host and restores
  *data + config* onto it.

## Open questions

- Whether to add an occasional `restic check --read-data-subset` (full data re-read) beyond the
  structural nightly `restic check`, traded off against egress cost.
