# Backup & disaster recovery — operator runbook

> **Doc type:** Runbook — the *how-to*. Last reviewed: 2026-11-25. The binding requirements (the
> *what-must-hold*) live in [`docs/specs/backup-recovery.md`](specs/backup-recovery.md)
> (`REQ-OPS-008..012`); the decision record is
> [ADR-0056](adr/0056-offsite-encrypted-backup-to-nextcloud.md).
>
> **Runtime:** production runs **rootless Podman under Quadlet on Rocky Linux 10** since
> 2026-09-22 — the containers belong to the service user `basetool`, the operational units run as the
> `deploy` account. Every command below is written for that host. The scripts themselves are
> runtime-agnostic (they go through [`scripts/lib/container-runtime.sh`](../scripts/lib/container-runtime.sh)),
> so they still work on a Docker Compose host; the restore commands do not.

## What this does

A nightly job ([`scripts/backup.sh`](../scripts/backup.sh)) captures a consistent, full-restore
backup set and pushes it **client-side encrypted** to a **Nextcloud** target via `restic` over an
`rclone` WebDAV remote. A weekly restore drill ([`scripts/restore-drill.sh`](../scripts/restore-drill.sh))
proves the backups are actually recoverable. Everything is outbound-only — consistent with the
pull-only host posture (`REQ-OPS-001`).

- **Schedule:** backup daily **04:15** (host-local, `basetool-backup.timer`), drill **Sunday 05:30**
  (`basetool-restore-drill.timer`, up to 5 min randomized delay). Both timers are `Persistent=true`.
- **Retention (GFS):** keep 7 daily, 4 weekly, 6 monthly, applied per host and tag
  (`restic forget --group-by host,tags`) — every run backs up from its own timestamped staging
  path, so restic's default grouping by path would keep every snapshot; `restic check` after every
  upload.
- **Downtime:** none. The databases are dumped while the stack serves; only Grafana stops for
  about 30 s for its SQLite copy. See *How consistency works* below.

## What is and isn't backed up

**Captured** (the full-restore surface, `REQ-OPS-010`) — each item lands in the snapshot under the
staging directory `…/staging/<UTC timestamp>/`:

|              Item              |              In the snapshot              |                                                            How                                                             |
|--------------------------------|-------------------------------------------|----------------------------------------------------------------------------------------------------------------------------|
| Backend DB `krt_basetool`      | `krt_basetool.dump`                       | `pg_dump -Fc` inside the `db-backend` container                                                                            |
| Keycloak DB `keycloak` | `keycloak.dump` | `pg_dump -Fc` in `db-keycloak` captures realm, users and clients. The dump omits the data in `event_entity`, `admin_event_entity`, `offline_user_session` and `offline_client_session`. |
| Edge TLS material + ACME state | `edge-certs.tar.gz`, `edge-acme-state.tar.gz`, `edge-acme-webroot.tar.gz` | `tar` of the three named volumes through a helper container; a volume that does not exist is logged as skipped |
| Host secrets/config            | `config/dotenv`, `config/keystore.p12`, `config/internal-tls.tar`, `config/realm-export.json`, `config/providers.tar.gz`, `config/session-users.acl`, `config/shared-users.acl` | `basetool.env`, the keystore, the **per-service internal TLS material** (`/etc/basetool/secrets/tls`, only once rolled out — REQ-SEC-070), the realm export, `keycloak/providers`, and the **two Redis ACLs** (access control, not session data — neither instance starts without its file; ADR-0388) |
| Monitoring plane (ADR-0072)    | `monitoring/grafana.db`, `monitoring/secrets.tar.gz`, `monitoring/alertmanager.tar.gz` | Grafana SQLite (brief `grafana` stop for a consistent copy), `/etc/basetool/monitoring/secrets`, Alertmanager silences + notification log |
| Prometheus TSDB (Sundays only) | `monitoring/prometheus-tsdb-snapshot.tar.gz` | admin-API snapshot, requested by the host's `curl` in the rootless network namespace over mutual TLS 1.3 with Prometheus' own leaf |

**The Keycloak SPI's truststore needs nothing of its own:** the Discord duplicate-account precheck
trusts the backend through the internal `truststore.p12`, which `config/internal-tls.tar` captures
with the rest of `/etc/basetool/secrets/tls`, and the release's keycloak unit mounts it
([`DISCORD_KEYCLOAK_SETUP.md` §7.3](keycloak/DISCORD_KEYCLOAK_SETUP.md#73-truststore-for-the-backend-certificate)).
The hand-built `backend-truststore.p12` and its `keycloak.container.d` drop-in are obsolete and need
no restore.

Root-owned files and named volumes are read through a throwaway **helper container**
(`BASETOOL_BACKUP_HELPER_IMAGE`, default: the digest pin of `db-backend`'s own unit). **The helper never
falls back to an unpinned image**: when no `@sha256:` pin is readable in `db-backend.container`, or
an override lacks one, `backup.sh` (and `restore-drill.sh` with `BASETOOL_DRILL_IMAGE`) abort with
`FATAL` before starting a container and write no success metric, so `BackupStaleOrMissing` keeps
counting. If you override it, **qualify it fully and pin the digest**: rootless Podman on Rocky enforces short-name resolution and refuses a short
name without a TTY, and every helper read then fails as a best-effort `WARN` — the backup reports
success over a snapshot missing the certificates, the ACL and the keystore.

**Excluded by design:**

- **Redis data** (`appendonlydir`, `dump.rdb`) of both instances. Restoring drops frontend sessions
  and unconfirmed order-money drafts from `redis-session`. Members sign in again and check the
  order's recorded outcome before resuming an interrupted money operation
  ([order-money workflow](specs/orders-auec.md)). Exchange and ingest Redis state is rebuilt from
  PostgreSQL where applicable or expires. Each instance's ACL file is backed up.
- **Logs** — `/var/log/basetool/{backend,frontend,ingest,keycloak}`.
- **The Loki log store** — a deliberate data-protection decision (ADR-0072): its GFS retention
  would silently extend the approved 31-day IP retention. Tempo traces and exporter/textfile data
  are regenerable and excluded too.

## How consistency works (`REQ-OPS-009`)

Each `pg_dump` reads one transactionally consistent MVCC snapshot of its database, so the job dumps
**online**, with every service running ([ADR-0056](adr/0056-offsite-encrypted-backup-to-nextcloud.md)
amendment 1). It:

1. acquires the **same `flock`** `deploy.sh` uses (`/run/lock/basetool-deploy.lock`), so no release
   recreates containers or runs a Flyway migration mid-dump;
2. dumps `krt_basetool`, **then** `keycloak` — in that order, so a Keycloak account created between
   the two dumps gets its backend row on its next login — and captures the edge volumes, the two
   Redis ACLs and the host config to local staging (about 10 s);
3. captures the monitoring plane (Grafana stops for about 30 s for a consistent SQLite copy), then
   **releases the lock**;
4. only *then* opens the repository (`restic cat config`, one file, no lock), clears stale locks
   (`restic unlock` — a lock a crashed or refused run left behind; a live run's lock is never
   stale), and runs the slow `restic` encrypt + upload + `forget --prune` + `check`. It writes
   `basetool_backup_last_success_timestamp`, `basetool_backup_duration_seconds`,
   `basetool_backup_snapshots` and `basetool_backup_retention_limit` into the node-exporter
   textfile directory (`/var/lib/basetool/textfile/backup.prom`).

The repository is initialised **only** when restic reports that it does not exist (exit code 10).
Any other failure to open it — a `403` from the store, a wrong password, a lock — is `FATAL` with
restic's own error in the log, never an `init` over an existing repository.

The plaintext staging directory is removed on every exit.

The two dumps are seconds apart, not of one instant: Keycloak keeps running in every mode. Pass
`--quiesce` to stop the writers (`frontend`, `backend`, `ingest`) for the dumps, so the backend
database stands still while Keycloak's is dumped. That costs about two minutes of maintenance page
(the stop with its graceful drains, the dumps, the restart until healthy); a writer slow to report
healthy is logged as a `WARN` and the run continues, and a `trap` restarts the writers on every
failure path.

---

## One-time setup

The host bootstrap ([`ansible/`](../ansible/README.md), role `basetool_host`) already does
everything that is not a secret: it installs `restic` and `rclone` (`10-packages.yml`), creates
`/etc/basetool/deploy` (`deploy:deploy 0700`) and the staging tree `/var/lib/basetool/backup` (`deploy:deploy 0700`),
installs `backup.sh` / `restore-drill.sh` under `/opt/basetool/scripts/`, the four
`basetool-{backup,restore-drill}.{service,timer}` units and their logrotate entries (`25-scripts.yml`),
and **enables** both timers without starting them. What remains is the Nextcloud target and the
two host-only secret files. Run the host commands below as root, from `/` — `sudo -u deploy` keeps
the working directory, and `deploy` cannot enter `/root`.

### 1. Set up the Nextcloud target (secured, dedicated account — not a public link)

Use an **authenticated dedicated account + app password + private folder**, never a public/
anonymous share link.

1. **Dedicated user.** As a Nextcloud admin: *Users → New user*, e.g. `basetool-backup`, with a
   long random password and **no** admin rights (optionally a `backups` group). Set a **storage
   quota** (e.g. 50 GB) to bound damage and surface "disk full" early.
2. **Private folder.** As `basetool-backup`, create a folder `Basetool-Backups` (restic creates its
   encrypted repo inside). **Share it with no one.**
3. **App password.** As `basetool-backup`: *Settings → Security → Devices & sessions → create a new
   app password* (name it `basetool-restic`). **Copy the token now** (shown once). Only this token
   goes on the server — never the account password. It is individually revocable.
4. **2FA** on the interactive login of this account (and your admin). App passwords intentionally
   bypass 2FA for the automated WebDAV access; the web login stays protected.
5. **Server hardening.** Valid TLS certificate (so rclone verifies strictly — avoid
   `--no-check-certificate`); built-in brute-force protection on; trusted domains correct; keep
   Nextcloud updated. Server-side encryption is optional — the real protection is restic's
   **client-side** encryption. If an intrusion-prevention layer (CrowdSec, fail2ban) sits in front
   of the Nextcloud, **allowlist the production host's address there**: restic reads hundreds of
   distinct files in a burst, which a crawler scenario bans (see *The store's edge blocks the
   host* below).
6. **Independence.** The Nextcloud instance must be on **separate hardware** from the basetool prod
   host (different machine, ideally different site/provider) — otherwise the off-site property is
   lost.

WebDAV URL for rclone: `https://YOUR-NEXTCLOUD/remote.php/dav/files/basetool-backup/` →
restic target folder `Basetool-Backups`.

### 2. Confirm the tools and directories

```bash
rpm -q restic rclone                     # installed by the role; otherwise: sudo dnf install restic rclone
stat -c '%U:%G %a %n' /etc/basetool/deploy /var/lib/basetool/backup   # expect deploy:deploy 700 for both
```

### 3. Configure the rclone WebDAV remote

Create `/etc/basetool/deploy/rclone.conf` (the app password goes here, obscured by rclone):

```bash
sudo -u deploy rclone config create nextcloud webdav \
  url   "https://YOUR-NEXTCLOUD/remote.php/dav/files/basetool-backup/" \
  vendor nextcloud \
  user  "basetool-backup" \
  pass  "PASTE-THE-APP-PASSWORD" \
  --config /etc/basetool/deploy/rclone.conf
sudo chown deploy:deploy /etc/basetool/deploy/rclone.conf && sudo chmod 0600 /etc/basetool/deploy/rclone.conf
```

### 4. Create the backup secrets file

`/etc/basetool/deploy/backup.env` (host-only, `REQ-OPS-012` — never in git, never in the config bundle):

```bash
sudo tee /etc/basetool/deploy/backup.env >/dev/null <<'EOF'
RESTIC_REPOSITORY=rclone:nextcloud:Basetool-Backups
RESTIC_PASSWORD=GENERATE-A-LONG-RANDOM-RESTIC-REPO-PASSWORD
RCLONE_CONFIG=/etc/basetool/deploy/rclone.conf
# Optional retention overrides (defaults shown):
# BASETOOL_KEEP_DAILY=7
# BASETOOL_KEEP_WEEKLY=4
# BASETOOL_KEEP_MONTHLY=6
EOF
sudo chown deploy:deploy /etc/basetool/deploy/backup.env && sudo chmod 0600 /etc/basetool/deploy/backup.env
```

`RESTIC_PASSWORD_FILE` may be used instead of `RESTIC_PASSWORD`.

> **Keep `RESTIC_PASSWORD` safe and separate.** It is the *only* key to your backups — if you lose
> it, the encrypted repo is unrecoverable. Store a copy in your password manager, **separately**
> from the Nextcloud app password.

### 5. Initialize the repository

Run restic as `deploy` and let that process read `backup.env` itself. The secrets then live only in
restic's environment; the command line, which `sudo` logs to the auth log and auditd records with
every `execve`, names the file and never a value. **Never** expand the file into the command line
(`env $(… backup.env | xargs) restic …`): that writes the repository password into the auth log,
the audit log and Loki.

```bash
sudo -u deploy bash -c 'set -a; . /etc/basetool/deploy/backup.env; set +a; RESTIC_CACHE_DIR=/var/cache/basetool/restic exec restic "$@"' restic init   # one-time (backup.sh inits only a repository that does not exist)
```

### 6. Start the timers

The role enabled them for the next boot; start them now so they fire without one:

```bash
sudo systemctl start basetool-backup.timer basetool-restore-drill.timer
systemctl list-timers 'basetool-*'            # confirm next fire times
```

On a host **not** built by the role, install the units by hand from `/opt/basetool/scripts/`
(`basetool-backup.{service,timer}`, `basetool-restore-drill.{service,timer}` → `/etc/systemd/system/`,
`basetool-backup.logrotate` / `basetool-restore-drill.logrotate` → `/etc/logrotate.d/`), then
`systemctl daemon-reload` and `systemctl enable --now` both timers.

> [!danger] Never run a backup from a host that has no data
> `restore-drill.sh` and a disaster restore both read `latest` by default, and every host writes to
> the same repository. A `backup.sh` run on a freshly built host — before its data was restored —
> pushes a snapshot of nothing and makes it `latest`. Run the **drill** on a new host to prove it
> can read the repository; leave the **backup** to the host that holds the data.

### 7. Verify

```bash
sudo systemctl start basetool-backup.service          # run a backup now
sudo -u deploy /opt/basetool/scripts/backup.sh --dry-run   # show plan + snapshots
sudo systemctl start basetool-restore-drill.service   # prove a restore works
```

After a release that changes the backup helper's image handling (S-09 did), run the drill once by
hand and read the `drill image:` line: it must carry an `@sha256:` digest. Expected output and the
rollback: [`OWNER_STEPS_2026-10.md` § 3](archive/OWNER_STEPS_2026-10.md#3-the-restore-drill-s-09).

The units append stdout/stderr to `/var/log/basetool/backup.log` and `/var/log/basetool/restore-drill.log`
(not to the journal); Alloy ships them to Loki as `{app="ops-backup"}` and
`{app="ops-restore-drill"}`. In the backup log, confirm the captures that are best-effort and
easy to miss:

```
  edge-certs: captured
  edge-acme-state: captured
  capturing the redis-session ACL (/etc/basetool/redis/session-users.acl)
  capturing the redis-shared ACL (/etc/basetool/redis/shared-users.acl)
  capturing host config (basetool.env, keystore, realm-export, providers)
```

---

## Restoring (disaster recovery)

Assumes a **bootstrapped host**: the `basetool_host` Ansible role has run (service user `basetool` with
its subuid range, the `deploy` account and its sudoers rule, the directory tree, restic/rclone, the
operational units), and `/etc/basetool/deploy/{backup.env,rclone.conf}` and the GHCR pull token are in place.
This restores *data + config* onto it. Run the steps as root, from `/`
([`deployment.md` → *Shell conventions*](deployment.md#shell-conventions-used-below)).
A snapshot taken before the host-layout migration (ADR-0319) predates the current keys, paths and realm
and is not restored with these steps: read
`git show v1.20.2:docs/HOST_LAYOUT_MIGRATION_RUNBOOK.md`, § 8 (*Restoring a backup taken before the
migration*), and use the tools of that tag.

> [!important] Container uids are translated on disk
> Under rootless Podman a container's uid `N` is stored on the host as `100000 + N - 1` (container
> root is the `basetool` user itself). A restored file that a container must read therefore gets the
> **translated** owner, never the old Docker host's literal value. The arithmetic is in
> [`ansible/README.md` → *The uid arithmetic*](../ansible/README.md#the-uid-arithmetic).

```bash
cd /    # sudo -u keeps the working directory, and neither deploy nor basetool can enter /root
BASETOOL_UID=$(id -u basetool)
PODMAN="sudo -u basetool XDG_RUNTIME_DIR=/run/user/${BASETOOL_UID} podman"
SYSTEMCTL="sudo -u basetool XDG_RUNTIME_DIR=/run/user/${BASETOOL_UID} systemctl --user"
# No deploy tick may bring stopped services back mid-restore, and no backup may run before the
# data is back (see the danger box above).
systemctl stop basetool-deploy.timer basetool-backup.timer
flock /run/lock/basetool-deploy.lock true      # returns once no deploy is running
```

1. **Fetch the snapshot** (by id when restoring a specific night; `latest` otherwise):

   ```bash
   set -a; . /etc/basetool/deploy/backup.env; set +a
   restic snapshots
   restic restore <snapshot-id> --target /var/lib/basetool/backup/restore
   R=$(dirname "$(find /var/lib/basetool/backup/restore -name krt_basetool.dump -print -quit)")   # the one timestamped directory
   ```

   `restic restore` **exits 1 on this host** although the payload is complete: it cannot strip the
   `security.selinux` xattr from the files it wrote and reports one `xattr.LRemove … permission
   denied` per entry. Verify the payload instead — every expected file present and non-empty, and
   `gzip -t` on each archive.

   Step 6 needs `scripts/db-owner-migration.sql` and `scripts/db-runtime-role.sql` of the deployed
   release, which no host script carries. Copy them from a checkout of that release tag
   (`scp scripts/db-owner-migration.sql scripts/db-runtime-role.sql greluc@<host>:`), then
   `install -m 0644 /home/greluc/db-owner-migration.sql /home/greluc/db-runtime-role.sql /var/lib/basetool/backup/restore/`.

2. **Restore host config** from `${R}/config/`:

   ```bash
   install -o deploy -g deploy -m 0640 "${R}/config/dotenv" /etc/basetool/basetool.env
   install -o basetool -g basetool -m 0640 "${R}/config/realm-export.json" /etc/basetool/realm-export.json
   tar -C /opt/basetool/keycloak -xzf "${R}/config/providers.tar.gz"
   chown -R deploy:deploy /opt/basetool/keycloak/providers   # deploy.sh stages the SPI JAR here
   # keystore: gid 10001 (backend/frontend/ingest) -> 110000, Keycloak uid 1000 -> 100999
   install -o root -g 110000 -m 0640 "${R}/config/keystore.p12" /etc/basetool/secrets/keystore.p12
   setfacl -m u:100999:r /etc/basetool/secrets/keystore.p12
   # per-service internal TLS (REQ-SEC-070, REQ-SEC-093) -- only when the snapshot carries it;
   # ownership per file as in deployment.md "Internal TLS" (group ids for subuid base 100000)
   if [ -s "${R}/config/internal-tls.tar" ]; then
     T=/etc/basetool/secrets/tls
     install -d -o basetool -g basetool -m 0755 "${T}"
     tar -C "${T}" -xf "${R}/config/internal-tls.tar" --no-same-owner
     chown root:root "${T}"/*.crt "${T}"/*.p12
     chmod 0644 "${T}"/*.crt "${T}/truststore.p12"
     chown root:110000 "${T}/backend.p12" "${T}/frontend.p12" "${T}/ingest.p12"
     chmod 0640 "${T}/backend.p12" "${T}/frontend.p12" "${T}/ingest.p12" "${T}/keycloak.p12"
     setfacl -m u:basetool:r "${T}/backend.p12" "${T}/frontend.p12" "${T}/ingest.p12"
     setfacl -m u:100999:r,u:basetool:r "${T}/keycloak.p12"
     chown basetool:100069 "${T}/db-backend.key" "${T}/db-keycloak.key"
     chown basetool:100998 "${T}/redis-session.key" "${T}/redis-shared.key"
     chown basetool:110000 "${T}/db-backend-app.key" "${T}/db-backend-owner.key" "${T}/loki.key" "${T}/tempo.key"
     chown basetool:basetool "${T}/db-keycloak-owner.key" "${T}/grafana.key" \
       "${T}/blackbox-exporter.key" "${T}/podman-exporter.key"
     chown basetool:165533 "${T}/db-monitoring.key" "${T}/postgres-exporter.key" \
       "${T}/prometheus.key" "${T}/alertmanager.key"
     chown basetool:158999 "${T}/redis-exporter.key"
     chown basetool:alloy "${T}/alloy.key"
     chown basetool:prometheus "${T}/node-exporter.key"
     chown basetool:100100 "${T}/edge.key"
     chmod 0640 "${T}"/*.key
     restorecon -RF "${T}"
   fi
   # the two Redis ACLs: plain root-owned files, outside every directory a container writes to
   install -d -o root -g root -m 0755 /etc/basetool/redis
   install -o root -g root -m 0644 "${R}/config/session-users.acl" /etc/basetool/redis/session-users.acl
   install -o root -g root -m 0644 "${R}/config/shared-users.acl" /etc/basetool/redis/shared-users.acl
   restorecon -F /etc/basetool/basetool.env /etc/basetool/realm-export.json /etc/basetool/secrets/keystore.p12 \
     /etc/basetool/redis/session-users.acl /etc/basetool/redis/shared-users.acl
   grep -c '^user default ' /etc/basetool/redis/session-users.acl /etc/basetool/redis/shared-users.acl   # MUST print 1 each
   ```

   The keystore ACL is re-applied by hand because restic does not carry POSIX ACLs; verify with
   `getfacl -p` (`group::r--`, `user:100999:r--`, a `mask::r--` that does not mask them away). An
   ACL file without a `default` line makes its instance come up with **no authentication** (the
   2026-07-10 defect) — the `grep` must answer `1`.

3. **Restore the edge volumes** — as the service user, *inside* its user namespace, so the
   archived container uids land translated:

   ```bash
   chown basetool:basetool "${R}"/edge-certs.tar.gz "${R}"/edge-acme-state.tar.gz   # the namespace must be able to read them
   for v in edge-certs edge-acme-state; do
     ${PODMAN} volume create "${v}" 2>/dev/null || true
     ${PODMAN} unshare tar -C "$(${PODMAN} volume inspect "${v}" --format '{{.Mountpoint}}')" \
       -xzf "${R}/${v}.tar.gz"
   done
   ```

   The Quadlet `.volume` units declare `VolumeName=edge-certs` / `edge-acme-state`, so they adopt
   these volumes rather than creating new ones. `edge-acme-webroot` is the http-01 challenge root
   and empty between validations; it need not be restored.

4. **Restore the monitoring secrets** from `${R}/monitoring/secrets.tar.gz` into
   `/etc/basetool/monitoring`; an older archive's `certs/` directory is left out, since nothing reads
   it (Grafana's leaf and the CA certificate are part of `/etc/basetool/secrets/tls`, step 2). The
   files are owned by container uid 65534 (`165533` on the host), mode `600`, then
   `restorecon -RF /etc/basetool/monitoring/secrets`. To recover Alertmanager's silences and notification log
   or Grafana's local database (including operator accounts), restore `alertmanager.tar.gz` and
   `grafana.db` into their respective directories under `/var/lib/basetool/monitoring` with
   their translated owners before monitoring starts. Dashboards are provisioned from the config bundle.

5. **If the stack has never been deployed on this host, deploy it first.** The Quadlet units
   (`db-backend.service`, …) only exist after the first deploy generates them:
   `systemctl start basetool-deploy.service`. It starts everything against empty databases, which is
   harmless — step 6 replaces them. `realm-export.json` and `keycloak/providers` from step 2 are
   start prerequisites for that deploy.

6. **Restore the databases**, with everything that talks to them stopped. First save the erasure
   register of the database you are about to replace, when it is still readable (a rollback or a
   corruption rather than a lost disk) — it knows the deletions made after the snapshot
   (REQ-DATA-048):

   ```bash
   ${SYSTEMCTL} stop frontend.service backend.service ingest.service keycloak.service
   ${SYSTEMCTL} start db-backend.service db-keycloak.service
   ${PODMAN} exec -i db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" psql -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 -d "$POSTGRES_DB" -Atc "SELECT id, erased_at FROM erased_account"' \
     > "${R}/erased-accounts.current.txt" || echo "current database unreadable -- use the other sources of step 7"
   ${PODMAN} exec -i db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" dropdb   -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 --if-exists "$POSTGRES_DB"'
   ${PODMAN} exec -i db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" createdb -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 "$POSTGRES_DB"'
   ${PODMAN} exec -i db-backend sh -c 'for f in /docker-entrypoint-initdb.d/*.sql; do PGPASSWORD="$POSTGRES_PASSWORD" psql -X -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 -d "$POSTGRES_DB" -f "$f" || exit 1; done'
   ${PODMAN} exec -i db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" pg_restore -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 --no-owner -d "$POSTGRES_DB"' < "${R}/krt_basetool.dump"
   ${PODMAN} exec -i db-backend sh -c 'psql -X -U "$POSTGRES_USER" -p 15432 -d "$POSTGRES_DB" -v owner="$DB_OWNER_USER" -v mode=apply -f -' \
     < /var/lib/basetool/backup/restore/db-owner-migration.sql
   ${PODMAN} exec -i db-backend sh -c 'psql -X -U "$POSTGRES_USER" -p 15432 -d "$POSTGRES_DB" -v owner="$DB_OWNER_USER" -v app="$DB_APP_USER" -v mode=apply -f -' \
     < /var/lib/basetool/backup/restore/db-runtime-role.sql
   # repeat for db-keycloak on port 15433 with keycloak.dump, without db-runtime-role.sql
   ```

   > Restore Keycloak from **`keycloak.dump`**, not `realm-export.json` — the dump is the source of
   > truth (live client secrets + users); the export only seeds an empty realm.

   The migration step and Keycloak use the database owner roles (REQ-DATA-050). The init scripts,
   run again on the recreated database, make the role of `BACKEND_DB_USER` / `KEYCLOAK_DB_USER` its owner
   with the password from the restored `basetool.env` (and create the backend's extensions); the
   restore runs as the superuser, so `db-owner-migration.sql` then hands it every restored object. It
   ends with `summary|changed=<n>|foreign=0`; without it the backend's Flyway and Keycloak's
   Liquibase fail on objects they do not own. Run it again without `-v mode=apply` to see
   `summary|pending=0|foreign=0`. The serving backend logs in as the runtime role of
   `BACKEND_DB_APP_USER` (REQ-DATA-051), which the init scripts recreate with the restored password
   but which holds no grant on the restored objects: `db-runtime-role.sql` gives them, again ending
   with `summary|changed=<n>|foreign=0`, and without it the backend refuses to start.

7. **Re-apply the deletions made since the snapshot** before any member can sign in. The privacy
   policy promises it (section 17), and both restored databases still hold every account deleted
   after the snapshot. Collect the ids of those deletions from the newest source you have:
   - `${R}/erased-accounts.current.txt` from step 6;
   - when you restored an older snapshot than the newest, the newest snapshot's register:
     `restic restore latest --target /var/lib/basetool/backup/newest`, then
     `pg_restore -a -t erased_account -f - <newest>/krt_basetool.dump` prints its rows;
   - for the hours after the newest snapshot, the backend log in Loki (31 days):
     `{app="backend"} |= "deleted: purged"` — each line names the deleted account's id.

   Load the ids into the restored register (one `VALUES` row per id; the time is the deletion's,
   `now()` when unknown), then start Keycloak and the backend **only**:

   ```bash
   ${PODMAN} exec -i db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" psql -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 -d "$POSTGRES_DB"' <<'SQL'
   INSERT INTO erased_account (id, erased_at) VALUES
     ('00000000-0000-0000-0000-000000000000', now())   -- replace with the collected ids
   ON CONFLICT (id) DO NOTHING;
   SQL
   ${SYSTEMCTL} start keycloak.service backend.service
   ```

   The backend's start runs the `backend-migrate` step first, which finds nothing to migrate on a
   dump of the deployed release. The backend's `erasure_register` job runs at startup: it deletes every registered account row
   again, with every module's part, and the account's Keycloak user (REQ-DATA-048). Wait for the
   backend log line `Erasure register: … deleted again` and for
   `basetool_erasure_register_pending_count` to read `0` (or
   `SELECT count(*) FROM erased_account e JOIN app_user u ON u.id = e.id` to answer `0`), then
   start the rest:

   ```bash
   ${SYSTEMCTL} start ingest.service frontend.service
   ```

8. **Verify and clean up.** Compare the Flyway row count and latest version, and the realm's
   users/clients, against what you expect; confirm the `redis-requires-auth` and blackbox probes
   are green in Grafana. Then `rm -rf /var/lib/basetool/backup/restore` — it holds plaintext secrets and
   PII. Only now start the timers again: `systemctl start basetool-deploy.timer basetool-backup.timer`.

Sessions are not restored, so every member logs in again; that is expected.

### Rotate secrets after a compromise-driven restore

The host-config archive restores the **live secrets** (`basetool.env`, `keystore.p12`, `realm-export.json`,
the provider JARs, the two Redis ACLs). If this restore is the recovery from a **suspected host
compromise** (ransomware, intrusion — as opposed to hardware loss or an accidental delete), those
secrets must be assumed exposed: **rotate them once the stack is back up** (REQ-OPS-010). At
minimum —

- the backend/Keycloak **database passwords** (`POSTGRES_PASSWORD`, `KC_POSTGRES_PASSWORD`, the
  owner roles' `BACKEND_DB_PASSWORD`, `KEYCLOAK_DB_PASSWORD` and the backend runtime role's
  `BACKEND_DB_APP_PASSWORD`, set in the database with `\password` as in [`deployment.md` → *Service
  database logins*](deployment.md#service-database-logins)) and the
  **Redis passwords** (`REDIS_SESSION_PASSWORD`, `REDIS_SESSION_EXPORTER_PASSWORD`,
  `REDIS_SESSION_FRONTEND_PASSWORD`, `REDIS_PASSWORD`, `REDIS_EXPORTER_PASSWORD` and the per-service
  `REDIS_FRONTEND_PASSWORD` / `_BACKEND_` / `_INGEST_`) in `/etc/basetool/basetool.env`,
  applied to the DBs — and to the two ACL files, which is where Redis actually reads them:
  re-render both with `render-redis-acl.py` and `ACL LOAD` ([`deployment.md` → *The Redis
  ACL*](deployment.md#the-redis-acl)). The captured ACL itself holds SHA-256 hashes, not passwords,
  since REQ-SEC-068;
- the **Keycloak admin** bootstrap password and the **OIDC client secrets**
  (`KEYCLOAK_ADMIN_CLIENT_SECRET`) and the **SPI shared secret** (`KRT_DISCORD_SPI_SHARED_SECRET`);
- the internal **`keystore.p12`** (regenerate per [`deployment.md` → *Internal keystore and certificate rotation*](deployment.md#internal-keystore-and-certificate-rotation) — it must
  carry `dns:keycloak`) and re-apply its translated ownership and ACL (step 2) — or, once the
  per-service material is rolled out, **re-mint the whole of `/etc/basetool/secrets/tls`** with
  `scripts/workstation/mint-internal-tls-local.sh` on the owner's workstation (same section); its CA
  key no longer exists, so no single file can be re-issued on its own;
- the **monitoring secrets** (`scrape_password`, `prometheus_web_password`, the Alertmanager
  receiver credentials);
- the **GHCR pull token** and the **backup** repo password + Nextcloud app password (REQ-OPS-012).

A restore with **no** compromise suspected keeps the restored secrets as-is.

## Routine operations

- **List / inspect** (the file is read inside the `deploy` process, as in step 5 of the setup):
  `sudo -u deploy bash -c 'set -a; . /etc/basetool/deploy/backup.env; set +a; RESTIC_CACHE_DIR=/var/cache/basetool/restic exec restic "$@"' restic snapshots`.
- **Rotate the Nextcloud credential:** create a new app password in Nextcloud, update
  `/etc/basetool/deploy/rclone.conf`, revoke the old token. A host compromise is contained by revoking this one
  token (`REQ-OPS-012`).
- **A failed backup or drill** is alerted on, not just shown as `failed` in `systemctl`:
  `BackupStaleOrMissing` (no successful backup for 26 h, or the metric absent),
  `RestoreDrillStaleOrMissing` (8 days) and `RestoreDrillArtifactNotRestorable` (any
  `basetool_restore_drill_artifact_ok{artifact=…} == 0`) — all critical, in
  [`monitoring/prometheus/alerts/ops-automation.yml`](../monitoring/prometheus/alerts/ops-automation.yml).
  Treat a failed **restore drill** as a severe incident — it means the latest backup did not
  restore cleanly.
- **More snapshots than the retention allows** pages `BackupRetentionNotApplied` (warning): the
  repository grows every night and every run reads more from the store.
- **Change retention/schedule:** edit `/etc/basetool/deploy/backup.env` (retention) or the timer's `OnCalendar`
  (a drop-in under `/etc/systemd/system/basetool-backup.timer.d/`, so the role's next run does not
  overwrite it).

## The store's edge blocks the host

**Symptom:** a run gets through some requests, then rclone reports `403 Forbidden` for everything
(`read metadata failed`, `mkParentDir failed`, deletes refused) and restic turns that into `500`
retries, `couldn't list files` or `repository contains errors`. A `403` with an **empty body** came
from a proxy in front of Nextcloud, not from Nextcloud, which answers with XML or HTML.

**Cause:** an intrusion-prevention layer at the Nextcloud's edge banned the host's address.
restic over WebDAV reads many distinct files in a short burst — `restic check` without a cache
reads every index, snapshot and tree pack — which a crawler scenario counts as scraping (the
CrowdSec `http-crawl-non_statics` bucket holds 40 distinct GETs and drains one every 0.5 s). The
ban outlasts the run (four hours by default), so the next run fails too, often before it uploads
anything.

**Do:**

1. Do **not** probe the repository again while it is banned: every `restic snapshots` is another
   burst and extends the ban.
2. Have the edge's operator lift the ban and **allowlist the production host's address** for the
   Nextcloud host. That is the fix; a rate limit alone does not keep `restic check` under the
   threshold.
3. Optionally slow rclone down in `/etc/basetool/deploy/backup.env` — rclone reads any flag from an
   `RCLONE_<FLAG>` variable and `backup.sh` exports the file, e.g. `RCLONE_TPSLIMIT=1.5`. It
   makes a run take much longer and is a supplement to the allowlist, not a replacement.
4. Start the backup by hand (`systemctl start basetool-backup.service`) and read its log. A lock the
   refused run left behind is cleared by the run itself (`restic unlock`).
