# Backup & disaster recovery — operator runbook

> **Doc type:** Runbook — the *how-to*. Last reviewed: 2026-12-23. The binding requirements (the
> *what-must-hold*) live in [`docs/specs/backup-recovery.md`](specs/backup-recovery.md)
> (`REQ-OPS-008..012`, `REQ-OPS-074`); the decision records are
> [ADR-0056](adr/0056-offsite-encrypted-backup-to-nextcloud.md) and
> [ADR-0496](adr/0496-backups-go-to-an-append-only-store-one-repository-per-month.md).
>
> **Runtime:** production runs **rootless Podman under Quadlet on Rocky Linux 10** since
> 2026-09-22 — the containers belong to the service user `basetool`, the operational units run as the
> `deploy` account. Every command below is written for that host. The scripts themselves are
> runtime-agnostic (they go through [`scripts/lib/container-runtime.sh`](../scripts/lib/container-runtime.sh)),
> so they still work on a Docker Compose host; the restore commands do not.

## What this does

A nightly job ([`scripts/backup.sh`](../scripts/backup.sh)) captures a consistent, full-restore
backup set and pushes it **client-side encrypted** with `restic` to the **backup store**, an
append-only `rest-server` on separate hardware, into **one repository per month**. A weekly restore
drill ([`scripts/restore-drill.sh`](../scripts/restore-drill.sh)) proves the backups are actually
recoverable. Everything is outbound-only — consistent with the pull-only host posture (`REQ-OPS-001`).

- **Schedule:** backup daily **04:15** (host-local, `basetool-backup.timer`), drill **Sunday 05:30**
  (`basetool-restore-drill.timer`, up to 5 min randomized delay). Both timers are `Persistent=true`.
- **Repositories:** `RESTIC_REPOSITORY` is a prefix. A run in January 2027 writes to
  `<prefix>-2027-01`; the Sunday metrics go to `<prefix>-metrics-2027-01`. The first run of a month
  creates its repository. `restic check` runs after every upload.
- **Retention:** the store deletes a month 120 days after its newest snapshot, the metrics after
  35 days ([`scripts/backup-store-expire.sh`](../scripts/backup-store-expire.sh)). The host deletes
  nothing: the store refuses it.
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
| Prometheus TSDB (Sundays only) | `prometheus-tsdb-snapshot.tar.gz` in the metrics repository | admin-API snapshot, requested by the host's `curl` in the rootless network namespace over mutual TLS 1.3 with Prometheus' own leaf |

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
  and, from `redis-session`, unconfirmed order-money drafts and change sets a member had opened but
  not confirmed; the application sends such a set again. Members sign in again and check the
  order's recorded outcome before resuming an interrupted money operation
  ([order-money workflow](specs/orders-auec.md)). Exchange and ingest Redis state is rebuilt from
  PostgreSQL where applicable or expires. Each instance's ACL file is backed up.
- **Logs** — `/var/log/basetool/{backend,frontend,ingest,keycloak}`.
- **The Loki log store** — a deliberate data-protection decision (ADR-0072): the backups' retention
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
4. only *then* opens the month's repository (`restic cat config`, one file, no lock), clears stale
   locks (`restic unlock` — a lock a crashed or refused run left behind; a live run's lock is never
   stale), and runs the slow `restic` encrypt + upload + `check`. It asks the store for months that
   should be deleted by now and writes `basetool_backup_last_success_timestamp`,
   `basetool_backup_duration_seconds` and `basetool_backup_overdue_repositories` into the
   node-exporter textfile directory (`/var/lib/basetool/textfile/backup.prom`);
5. uploads the weekly metrics to their own repository on Sundays. A failure here fails the unit, but
   the databases stay marked as backed up.

A repository is initialised **only** when restic reports that it does not exist (exit code 10).
Any other failure to open it — a `401` or `403` from the store, a wrong password, a lock — is `FATAL` with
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
everything that is not a secret: it installs `restic` (`10-packages.yml`), creates
`/etc/basetool/deploy` (`deploy:deploy 0700`) and the staging tree `/var/lib/basetool/backup` (`deploy:deploy 0700`),
installs `backup.sh` / `restore-drill.sh` under `/opt/basetool/scripts/`, the four
`basetool-{backup,restore-drill}.{service,timer}` units and their logrotate entries (`25-scripts.yml`),
and **enables** both timers without starting them. What remains is the backup store and the
host-only secret file with the store's certificate. Run the host commands below as root, from `/` —
`sudo -u deploy` keeps the working directory, and `deploy` cannot enter `/root`.

### 1. Set up the backup store

The store is a machine of its own on **separate hardware** from the production host, ideally at a
different site and provider — otherwise the off-site property is lost. It needs:

1. **[`rest-server`](https://github.com/restic/rest-server)** with `--append-only --private-repos --tls
   --tls-min-ver 1.3`, from a digest-pinned image or a verified binary. Its certificate must carry the
   address the host uses, as an IP or DNS name in the SAN; a self-signed one is fine, because the host
   verifies against exactly this certificate.
2. **A user of its own for the host** (`htpasswd -B`) with a long random password. With
   `--private-repos` it reaches only the path that starts with its name.
3. **No way in but this one.** The host reaches the store through a private network (a VPN) on port 8000
   and nothing else, not its SSH either. Nothing of it is reachable from the internet.
4. **Never the restic password.** The store sees encrypted blobs only, and so does every copy of it.
5. **The clean-up.** Install `scripts/backup-store-expire.sh`, `scripts/lib/common.sh` and
   `scripts/lib/backup-months.sh` in that layout, owned by root, and run the script daily after the
   backup as the user that owns the data directory:

   ```ini
   [Service]
   Type=oneshot
   User=<owner of the data directory>
   ExecStart=<directory>/backup-store-expire.sh <data directory>/<user> <name>
   ProtectSystem=strict
   ReadWritePaths=<data directory>/<user>
   PrivateNetwork=yes
   NoNewPrivileges=yes
   ```

   `--dry-run` shows what it would delete. It exits 1 while no database snapshot from the last
   48 hours is there, which is also the case before the first backup.
6. **Few copies.** Copies of the store (VM backups, for example) prolong the retention. Keep at most four
   weekly ones; more than that breaks the six months the privacy policy states (REQ-OPS-074). A rule that
   counts copies does not limit their age: every missed run keeps the oldest one a week longer, so a
   failed copy job has to be noticed and repeated.

### 2. Confirm the tools and directories

```bash
rpm -q restic                            # installed by the role; otherwise: sudo dnf install restic
stat -c '%U:%G %a %n' /etc/basetool/deploy /var/lib/basetool/backup   # expect deploy:deploy 700 for both
```

### 3. Create the backup secrets file

Put the store's certificate — never its key — at `/etc/basetool/deploy/backup-store.crt`, then write
`/etc/basetool/deploy/backup.env` (host-only, `REQ-OPS-012` — never in git, never in the config bundle)
with an editor, so that no secret reaches the shell history:

```bash
sudo install -o deploy -g deploy -m 0600 store.crt /etc/basetool/deploy/backup-store.crt
sudo install -o deploy -g deploy -m 0600 /dev/null /etc/basetool/deploy/backup.env
sudoedit /etc/basetool/deploy/backup.env
```

```ini
RESTIC_REPOSITORY=rest:https://STORE-ADDRESS:8000/STORE-USER/basetool
RESTIC_REST_USERNAME=STORE-USER
RESTIC_REST_PASSWORD=THE-PASSWORD-OF-THE-STORE-USER
RESTIC_CACERT=/etc/basetool/deploy/backup-store.crt
RESTIC_PASSWORD=A-LONG-RANDOM-REPOSITORY-PASSWORD
```

`RESTIC_REPOSITORY` is the prefix the month is appended to. Keep the login out of it: the scripts log it.
`RESTIC_PASSWORD_FILE` may be used instead of `RESTIC_PASSWORD`.

> **Keep `RESTIC_PASSWORD` safe and separate.** It is the *only* key to your backups — if you lose
> it, the encrypted repositories are unrecoverable. Store a copy in your password manager.

Prove that the store refuses a delete. The command asks for an object that does not exist, so it can
remove nothing; it must print `403`:

```bash
sudo -u deploy bash -c 'set -a; . /etc/basetool/deploy/backup.env; set +a
  printf "user = \"%s:%s\"\n" "$RESTIC_REST_USERNAME" "$RESTIC_REST_PASSWORD" |
    curl -K - -sS -o /dev/null -w "%{http_code}\n" --cacert "$RESTIC_CACERT" -X DELETE \
      "${RESTIC_REPOSITORY#rest:}-probe/data/$(printf "0%.0s" {1..64})"'
```

### 4. Start the timers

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
> the same repositories. A `backup.sh` run on a freshly built host — before its data was restored —
> pushes a snapshot of nothing and makes it `latest`. Run the **drill** on a new host to prove it
> can read the repository; leave the **backup** to the host that holds the data.

### 5. Verify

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
its subuid range, the `deploy` account and its sudoers rule, the directory tree, restic, the
operational units), and `/etc/basetool/deploy/{backup.env,backup-store.crt}` and the GHCR pull token are in place.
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
# No deploy may touch the host mid-restore, and no backup may run before the data is back (see the
# danger box above). Disabled, not only stopped: a reboot starts an enabled timer.
systemctl disable --now basetool-deploy.timer basetool-backup.timer
# returns once no deploy and no backup is running
while systemctl is-active basetool-deploy.service basetool-backup.service | grep -qx activating; do sleep 5; done
flock /run/lock/basetool-deploy.lock true
```

**A reboot before step 8 starts the containers by itself.** Stop the four services of step 5 again then,
set the shell variables above, `R` (step 1) and `reg` (step 6) again, and repeat steps 6 and 7 if the
backend ran on a half-restored database.

**Repeating a step** puts the snapshot's state back over whatever came after it:

- **Steps 1 and 5** can be repeated. For *another* snapshot empty `/var/lib/basetool/backup/restore` first,
  or `R` may name the old one, and repeat every step from 2 on.
- **Step 2** discards what was changed by hand in `basetool.env`, the secrets or the ACLs since. Repeat
  step 5 after it, which renders the services' environment from the file and restarts what still runs.
- **Step 3** puts older certificates and an older ACME state back. Once the edge has run on the restored
  ones, repeat it only when they are damaged.
- **Step 4** discards the silences and Grafana changes made since. A reboot has started both: stop
  `alertmanager.service` and `grafana.service` before their files are replaced.
- **Step 6** drops both databases with everything written since, the ids loaded in step 7 included, so
  step 7 always follows it. It adds to the saved erasure register and removes nothing from it. Do not repeat it once
  members have signed in after step 7 without taking a backup first.
- **Step 7** can be repeated.
- **Step 8** deletes the saved erasure register: only after step 7 is complete.

To stop halfway and run a release again: [*Giving the restore up*](#giving-the-restore-up).

1. **Fetch the snapshot** (by id when restoring a specific night; `latest` otherwise) from the
   repository of its month. After a suspected compromise take a night from before it: whoever held the
   host could add snapshots, so neither `latest` nor the times restic shows are proof. The file times
   under `snapshots/` at the store are, because the store wrote them:

   ```bash
   set -a; . /etc/basetool/deploy/backup.env; set +a
   REPOSITORIES="${RESTIC_REPOSITORY}"
   RESTIC_REPOSITORY="${REPOSITORIES}-YYYY-MM"      # the UTC month of the night to restore
   restic snapshots
   restic restore <snapshot-id> --target /var/lib/basetool/backup/restore
   R=$(dirname "$(find /var/lib/basetool/backup/restore -name krt_basetool.dump -print -quit)")   # the one timestamped directory
   ```

   `restic restore` **exits 1 on this host** although the payload is complete: it cannot strip the
   `security.selinux` xattr from the files it wrote and reports one `xattr.LRemove … permission
   denied` per entry. Verify the payload instead — every expected file present and non-empty, and
   `gzip -t` on each archive.

   **Which release wrote the snapshot?** When nobody noted it, the backend dump tells its schema: the
   highest migration that ran. Read it on the host:

   ```bash
   ${PODMAN} run --rm -i --network none docker.io/library/postgres:18-alpine \
     pg_restore -a -t flyway_schema_history -f - < "${R}/krt_basetool.dump" \
     | awk -F'\t' '$10 == "t" && $2 ~ /^[0-9]+$/ { print $2 }' | sort -n | tail -n 1
   ```

   Then, in a checkout of the repository on your workstation, list the releases with exactly that schema
   (about half a minute, newest first):

   ```bash
   git fetch --tags
   V=<the number>
   for t in $(git tag --sort=-creatordate --list 'v*'); do
     m=$(git ls-tree -r --name-only "$t" -- backend/src/main/resources/db/migration \
       | sed -n 's|.*/V\([0-9]*\)__.*|\1|p' | sort -n | tail -n 1)
     [ "$m" = "$V" ] && git log -1 --format="%cI  $t" "$t"
   done
   ```

   Take the newest one dated before the snapshot; `--tag` in step 5 wants it without the `v`. Several
   releases can share a schema, so it need not be the very one that ran, but the backend has nothing to
   migrate on the dump with any of them, and the newest is never older than the Keycloak that wrote
   `keycloak.dump`. With no line at all, the snapshot is from a build without a release tag: take the
   oldest release with a higher number, which migrates the dump when the backend starts.

   Step 6 needs `scripts/db-owner-migration.sql` and `scripts/db-runtime-role.sql` of the release that
   step 5 names, which no host script carries. Copy them from a checkout of that release tag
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

5. **Install the release that wrote the snapshot, and start nothing** (REQ-OPS-075). It brings the
   Quadlet units (`db-backend.service`, …) that a new host does not have yet, and holds the deploys:

   ```bash
   ${SYSTEMCTL} stop frontend.service ingest.service backend.service keycloak.service   # a new host has none: "not loaded"
   sudo -u deploy /opt/basetool/scripts/deploy.sh --tag <version> --install-only
   ```

   Go on only after `the release is installed and recorded, nothing was started`. When it refuses an older
   release because of the host scripts (`HOST SCRIPTS: […]`) or of another Keycloak line or PostgreSQL
   image, repeat it with `--force`; another PostgreSQL **major** first needs
   [`postgres-major-upgrade.md`](postgres-major-upgrade.md). A run that fails is repeated with the command it
   names. Do not run the Ansible role from an older tag before step 8, whatever a log line or an alert
   about the host scripts advises: the scripts of an older release know no hold, and the role enables
   the deploy timer again. From here until step 7 no `deploy.sh` run but `--reapply` starts the release: the
   timer does nothing, `--force` or a `--tag` alone is refused, and the weekly container cleanup removes
   nothing. A reboot does start the services: stop the four from above at once then.

   What still runs on this host (databases, Redis, edge, monitoring) holds the files and definitions from
   before steps 2 to 5, because a container keeps the file it was started with. Restart it;
   `try-restart` leaves everything that is stopped alone, and does nothing on a new host:

   ```bash
   find "/etc/containers/systemd/users/${BASETOOL_UID}" -maxdepth 1 -name '*.container' -printf '%f\n' \
     | sed 's/container$/service/' | xargs -r ${SYSTEMCTL} try-restart
   ${SYSTEMCTL} try-restart prometheus-podman-exporter.service
   systemctl try-restart alloy.service prometheus-node-exporter.service
   ${SYSTEMCTL} is-active frontend.service ingest.service backend.service keycloak.service   # none may say "active"
   ```

6. **Restore the databases**, with everything that talks to them stopped. First save the erasure
   register of the database you are about to replace — it knows the deletions made after the snapshot
   (REQ-DATA-048), and `dropdb` destroys it:

   ```bash
   ${SYSTEMCTL} start db-backend.service db-keycloak.service
   reg() { ${PODMAN} exec db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" psql -X -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 -d "$POSTGRES_DB" -Atc "$1"' sh "$1"; }
   ERASED=/var/lib/basetool/backup/erased-accounts.current.txt
   if (umask 077; reg 'SELECT id, erased_at FROM erased_account' > "${ERASED}.new") \
     && [ "$(reg 'SELECT count(*) FROM erased_account')" = "$(wc -l < "${ERASED}.new")" ]; then
     (umask 077; [ -e "${ERASED}" ] || : > "${ERASED}"
       sort -t'|' -k1,1 -u "${ERASED}" "${ERASED}.new" > "${ERASED}.all") && mv "${ERASED}.all" "${ERASED}" \
       && echo "SAVED: $(wc -l < "${ERASED}") deletions, go on"
   elif [ -e "${ERASED}" ]; then
     echo "KEPT: the register was not read; the file is from $(date -r "${ERASED}" '+%F %T'). Go on only if this is a repeat of THIS restore"
   else
     echo "NOT SAVED: the register was not read, stop here"
   fi
   rm -f "${ERASED}.new"
   ```

   **Go on after `SAVED`.** The block adds the database's register to the file and removes nothing from it.
   A repeat therefore keeps the deletions saved first, although the database then holds the snapshot's
   register without them, and a file that an earlier restore left behind cannot hide a newer deletion: the
   accounts it names are deleted ones too.

   **After `KEPT`** the register cannot be read, as after a restore that stopped between `dropdb` and
   `pg_restore`. Go on only when the time shown lies within this restore. An older file is an earlier
   restore's: move it away with `mv "${ERASED}" /var/lib/basetool/backup/erased-accounts.old.txt`, which
   step 8 deletes, and treat the answer as `NOT SAVED`.

   **After `NOT SAVED`**, as on a new host, where the table does not exist, collect the deletions from the
   other sources of step 7 first and write them to `${ERASED}`, one `id|time` per line, or create it empty
   when there are none. The block then says `KEPT` with the time of that file.

   ```bash
   # --force ends the sessions of the postgres exporters, which keep running
   ${PODMAN} exec db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" dropdb   -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 --if-exists --force "$POSTGRES_DB"'
   ${PODMAN} exec db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" createdb -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 "$POSTGRES_DB"'
   ${PODMAN} exec db-backend sh -c 'for f in /docker-entrypoint-initdb.d/*.sql; do PGPASSWORD="$POSTGRES_PASSWORD" psql -X -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 -d "$POSTGRES_DB" -f "$f" || exit 1; done'
   ${PODMAN} exec -i db-backend sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" pg_restore -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 --no-owner -d "$POSTGRES_DB"' < "${R}/krt_basetool.dump"
   ${PODMAN} exec -i db-backend sh -c 'psql -X -U "$POSTGRES_USER" -p 15432 -d "$POSTGRES_DB" -v owner="$DB_OWNER_USER" -v mode=apply -f -' \
     < /var/lib/basetool/backup/restore/db-owner-migration.sql
   ${PODMAN} exec -i db-backend sh -c 'psql -X -U "$POSTGRES_USER" -p 15432 -d "$POSTGRES_DB" -v owner="$DB_OWNER_USER" -v app="$DB_APP_USER" -v mode=apply -f -' \
     < /var/lib/basetool/backup/restore/db-runtime-role.sql
   # repeat for db-keycloak on port 15433 with keycloak.dump, without db-runtime-role.sql
   ```

   > **From here on a reboot puts deleted accounts online again**, until step 7 is done: it starts the
   > services by itself, the hold does not stop that, and the databases hold every account erased after
   > the snapshot. After a reboot stop the four services of step 5 at once, set the shell variables,
   > `R` (step 1), `ERASED` and `reg` (step 6) again, and go on with step 7, or with step 6 when it had
   > not finished.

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
   - `/var/lib/basetool/backup/erased-accounts.current.txt` from step 6;
   - when you restored an older snapshot than the newest, the newest snapshot's register: set
     `RESTIC_REPOSITORY="${REPOSITORIES}-YYYY-MM"` to the newest month, empty the folder with
     `rm -rf /var/lib/basetool/backup/newest`, since a repeat would find two snapshots in it,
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
   dump of the installed release. The backend's `erasure_register` job runs at startup: it deletes every registered account row
   again, with every module's part, and the account's Keycloak user (REQ-DATA-048). It is done when all
   three hold; `basetool_erasure_register_pending_count` alone proves nothing, since it starts at `0`:

   ```bash
   # the container is new at every start, so its log is this start's: the first line, none of the second
   ${PODMAN} logs backend 2>&1 | grep -E 'Erasure register:|Re-applying the deletion of account'
   reg 'SELECT count(*) FROM erased_account e JOIN app_user u ON u.id = e.id'   # 0
   ```

   On `Re-applying the deletion of account … failed`, fix the cause in that log line, `restart
   backend.service` and check again. Then start the rest, behind the health gate:

   ```bash
   sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply      # with --force where step 5 needed it
   ```

   Expected: `deploy successful`. A failure rolls nothing back: fix the unit it names and repeat it.

8. **Verify and clean up.** Compare the Flyway row count and latest version, and the realm's
   users/clients, against what you expect; confirm the `redis-requires-auth` and blackbox probes
   are green in Grafana. Then
   `rm -rf /var/lib/basetool/backup/{restore,newest,erased-accounts.current.txt,erased-accounts.old.txt}` — they hold plaintext
   secrets and PII. Only now enable the timers again: `systemctl enable --now basetool-deploy.timer basetool-backup.timer`.
   The next tick deploys what `:stable` names. To stay on the restored release, promote it first.

Sessions are not restored, so every member logs in again; that is expected.

### Giving the restore up

No deploy starts anything while the timers are disabled, so take the time for the order. From step 5 on
the hold refuses one as well; a restore given up before that has no hold. **A reboot does start the
services**, with or without the hold, and once step 6 has begun that puts accounts erased after the
snapshot online again. After a reboot stop the four services of step 5 at once and go on with the item
below you were at. In a new shell set the variables from above, `R` (step 1) and `ERASED` and `reg`
(step 6) again.

1. **Finish step 6 if it has dropped a database.** The data from before is gone, so every release from
   here on runs on the snapshot's.
2. **Check that `basetool.env`, the secrets and the ACLs fit the release that is to run.** Step 2 put the
   snapshot's in place.
3. **Install the release that is to run**, unless it is the one the host records: after a *failed*
   `--install-only` that is still the release from before the restore, after a *successful* one the
   installed one. Add `--force` where a refusal asks for it:
   `sudo -u deploy /opt/basetool/scripts/deploy.sh --tag <version> --install-only`.
4. **If step 6 has begun, do the whole of step 7 now, before anything else starts.** The databases hold
   every account deleted after the snapshot again, and `--reapply` puts the frontend online. Step 7 ends
   with that `--reapply`. The backend may migrate the databases first when the release is newer than the
   snapshot.
   If step 6 has *not* begun, only `sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply` is left.
5. **Do step 8**: delete `restore`, `newest`, `erased-accounts.current.txt` and `erased-accounts.old.txt`,
   which hold secrets and personal data, and enable the timers.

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
- the **GHCR pull token**, the store's login and the restic repository password (REQ-OPS-012). A
  repository keeps the password it was created with, and the host cannot remove a key from it. At the
  store, set this month's repositories aside (`mv -T <name>-YYYY-MM <name>-YYYY-MM-old`, the metrics
  alike), change `RESTIC_PASSWORD` in `backup.env`, and run the backup at once: it creates the month
  anew. The months set aside expire like the others (REQ-OPS-074). Keep the old password until the last
  month under it is deleted.

A restore with **no** compromise suspected keeps the restored secrets as-is.

## Routine operations

- **List / inspect a month.** Run restic as `deploy` and let that process read `backup.env` itself. The
  secrets then live only in restic's environment; the command line, which `sudo` logs to the auth log
  and auditd records with every `execve`, names the file and never a value. **Never** expand the file
  into the command line (`env $(… backup.env | xargs) restic …`): that writes the repository password
  into the auth log, the audit log and Loki. The first argument is the month, `metrics-YYYY-MM` for the
  metrics:

  ```bash
  sudo -u deploy bash -c 'set -a; . /etc/basetool/deploy/backup.env; set +a; RESTIC_REPOSITORY="${RESTIC_REPOSITORY}-$1"; shift; RESTIC_CACHE_DIR=/var/cache/basetool/restic exec restic "$@"' restic 2027-01 snapshots
  ```

- **Replace the store's login:** set a new password for the host's user at the store, then
  `RESTIC_REST_PASSWORD` in `/etc/basetool/deploy/backup.env`. A host compromise is contained by
  replacing this one login (`REQ-OPS-012`).
- **Replace the store's certificate** before it expires: put the new one into
  `/etc/basetool/deploy/backup-store.crt` beside the old one (the file may hold both), switch the
  store, then remove the old one.
- **A failed backup or drill** is alerted on, not just shown as `failed` in `systemctl`:
  `BackupStaleOrMissing` (no successful backup for 26 h, or the metric absent),
  `RestoreDrillStaleOrMissing` (8 days) and `RestoreDrillArtifactNotRestorable` (any
  `basetool_restore_drill_artifact_ok{artifact=…} == 0`) — all critical, in
  [`monitoring/prometheus/alerts/ops-automation.yml`](../monitoring/prometheus/alerts/ops-automation.yml).
  Treat a failed **restore drill** as a severe incident — it means the latest backup did not
  restore cleanly.
- **Expired months at the store** page `BackupRetentionNotApplied` (warning), see below.
- **Change the retention:** `BACKUP_KEEP_DAYS_CORE` and `BACKUP_KEEP_DAYS_METRICS` in
  [`scripts/lib/backup-months.sh`](../scripts/lib/backup-months.sh), on the host and on the store, and with
  them REQ-OPS-074 and section 17 of the privacy policy.
- **Change the schedule:** the timer's `OnCalendar`
  (a drop-in under `/etc/systemd/system/basetool-backup.timer.d/`, so the role's next run does not
  overwrite it).

## The store refuses or does not answer

`backup.log` carries restic's own error in front of the `FATAL` line:

| Error | Meaning | Do |
| --- | --- | --- |
| `401 Unauthorized` | the login is wrong, or the path does not start with the user's name | compare `RESTIC_REST_USERNAME`, `RESTIC_REST_PASSWORD` and `RESTIC_REPOSITORY` with the store |
| `certificate signed by unknown authority`, `certificate has expired`, `doesn't contain any IP SANs` | `backup-store.crt` is not the certificate the store serves, or it does not cover the address | compare the fingerprints; re-issue with the right SAN |
| `i/o timeout`, `connection refused`, `no route to host` | the private network or the service is down | check the VPN on both ends, then the service |
| `wrong password or no key found` | `RESTIC_PASSWORD` does not fit this month's repository | never `init` again; see *Rotate secrets* |
| `403 Forbidden` on a delete | somebody ran `forget` or `prune` from the host | expected: the store is append-only |
| `507`, `no space left on device` | the store is full | see *Expired months stay at the store*, then enlarge its disk |

Then start the backup by hand (`systemctl start basetool-backup.service`) and read its log. A lock the
failed run left behind is cleared by the run itself (`restic unlock`).

## Expired months stay at the store

**Symptom:** `BackupRetentionNotApplied`; `backup.log` says
`repositories past their retention still at the store: <n>`.

**Cause:** the clean-up on the store did not run, or it stopped with
`no database snapshot from the last 48 hours`.

**Do**, on the store: read the log of the clean-up's unit, run
`backup-store-expire.sh --dry-run <directory> <name>` as its user, fix the timer or the permissions, and
start the unit. The number is updated by the next nightly backup.
