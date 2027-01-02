# Profit Basetool — Deployment Runbook

> **Doc type:** Operator runbook — living, kept in sync with `main`. Last reviewed: 2026-11-21.
>
> **Written for the post-cutover host.** Since 2026-09-22 production runs Rocky
> Linux 10, rootless Podman, every container a Quadlet-generated systemd user unit of the service
> account `basetool`. The retired root-Docker-Compose host and its procedures (apt bootstrap, `docker
> compose` restarts, Nginx Proxy Manager, the Docker-bridge admin tunnel) are recorded in
> [`docs/archive/`](archive/README.md) — above all
> [`PODMAN_CUTOVER_RUNBOOK.md`](archive/PODMAN_CUTOVER_RUNBOOK.md) — and nowhere here.

Binding requirements behind this runbook: [`specs/deployment-delivery.md`](specs/deployment-delivery.md)
(`REQ-OPS-*`). The architecture view is [arc42 §7](arc42/07-deployment-view.md). Backups and
disaster recovery: [`backup.md`](backup.md). The monitoring plane:
[`monitoring/README.md`](../monitoring/README.md). Host provisioning:
[`ansible/README.md`](../ansible/README.md). Decisions:
[ADR-0049](adr/0049-config-as-promotable-oci-artifact.md) (config bundle),
[ADR-0055](adr/0055-keycloak-spi-jar-as-promotable-oci-artifact.md) (provider JAR),
[ADR-0075](adr/0075-host-side-cosign-signature-verification.md) (host cosign gate),
[ADR-0162](adr/0162-edge-is-native-nginx-with-a-separate-acme-client.md) (edge),
[ADR-0163](adr/0163-the-container-runtime-becomes-rootless-podman-on-debian-13.md) (rootless Podman),
[ADR-0439](adr/0439-internal-transport-is-mutual-tls-1-3-and-the-edge-serves-http-3-without-haproxy.md) (edge in the host network, internal mutual TLS),
[ADR-0188](adr/0188-the-host-bootstrap-is-an-ansible-role.md) (Ansible bootstrap),
[ADR-0189](adr/0189-stateful-containers-run-as-their-own-uid.md) /
[ADR-0190](adr/0190-every-container-but-keycloak-runs-read-only.md) (container posture),
[ADR-0194](adr/0194-the-weekly-cleanup-is-runtime-aware-and-drops-volume-pruning-on-podman.md) (cleanup),
[ADR-0196](adr/0196-a-rootless-host-aliases-its-own-public-names-to-the-container-gateway.md) (host aliases).

The layout and the realm name are decided in
[ADR-0319](adr/0319-the-host-follows-the-rhel-fhs-layout-and-the-product-carries-no-legacy-name.md).

> [!danger] For AI agents: reading the production host is free, writing to it is gated
> Every command below that changes the host — a restart, a file edit, a role run, a deploy — is a
> **write** under the production-host access rule in the repository `AGENTS.md`, and needs an
> explicit per-action yes from @greluc first. A recipe in this file is documentation, never approval.

---

## Overview

```
┌──────────────────────────────┐        ┌─────────────────────────────┐
│ GitHub Actions               │  push  │ GHCR  ghcr.io/krt-profit/   │
│  release-images.yml          ├───────►│  basetool-backend           │
│   build · scan · sign        │        │  basetool-frontend          │
│  promote.yml (approved)      ├───────►│  basetool-ingest            │
│   re-tag digest → :stable    │        │  basetool-keycloak          │
└──────────────────────────────┘        │  basetool-config            │
                                        │  basetool-keycloak-spi      │
                                        └──────────────┬──────────────┘
                                                       │ pull (read-only token)
┌──────────────────────────────────────────────────────▼──────────────┐
│ Production host  (Rocky 10, SELinux enforcing)                      │
│                                                                     │
│  basetool-deploy.timer (5 min) → deploy.sh  as user `deploy`        │
│     resolve :stable → digests · cosign verify · stage config bundle │
│     install units → /etc/containers/systemd/users/<basetool-uid>/   │
│     render env.d  → /etc/basetool/env.d/<svc>.env                   │
│     pin digests   → <svc>.container.d/10-digest-pin.conf            │
│     systemctl --user (as basetool) start/restart → wait for healthy │
│                                                                     │
│  :80/:443 ──nft redirect──► edge (host netns) :8080/:8443 tcp+udp   │
│  systemd user units for containers, networks and volumes            │
│  of `basetool`; alloy, node_exporter, podman-exporter on the host   │
└─────────────────────────────────────────────────────────────────────┘
```

- **Pull, never push, for delivery (REQ-OPS-001).** The host holds one read-only GHCR token. There
  is no webhook and no GitHub-issued credential that can run anything on the box. The operator's
  key-only SSH is the administrative entrance, not a delivery path.
- **Promotion is deliberate (REQ-OPS-002).** A `main` merge or a release publishes images; nothing
  moves `:stable` except an approved `promote.yml` run. `:stable` is the only tag production reads.
- **Configuration rides the image channel (REQ-OPS-004, ADR-0049).** The signed `basetool-config`
  bundle (`docker/config/Dockerfile`, `FROM scratch`) carries `docker-compose.yml`,
  `docker-compose.monitoring.yml`, `docker/maintenance`, `docker/edge`, `docker/acme`,
  `docker/postgres` (the database init scripts the two database units mount),
  `keycloak-theme`, `monitoring` and **`quadlet/`** — the unit files and their `env.d` templates.
  It is promoted in lock-step with the app images, the Keycloak image and the
  `basetool-keycloak-spi` JAR bundle (ADR-0055), so a promoted unit change reaches the host by the
  next tick. It also carries
  `host-scripts.sha256`, the hashes of the host scripts the role installs, which the host compares
  with its own copies (REQ-OPS-045, ADR-0247); `release-images.yml` generates it from the commit, and
  a local `docker build -f docker/config/Dockerfile .` needs
  `scripts/host-scripts-manifest.sh generate > docker/config/host-scripts.sha256` first.
- **The three app images are one Dockerfile (ADR-0209).** `docker/app/Dockerfile`, built with
  `--build-arg MODULE=backend|frontend|ingest` from the repository root. Each image carries a Java
  AOT cache its build verified; a host that starts one with a different
  `-XX:UseCompactObjectHeaders` (for instance the ADR-0180 rollback through `BASETOOL_EXTRA_JAVA_OPTS`)
  starts without the cache — slower, not broken — and `JvmStartupCacheRejected` says so.
- **Keycloak runs the project's own image (ADR-0443).** `docker/keycloak-server/Dockerfile` puts the
  pinned upstream distribution on the Temurin 25 JRE and UBI 10 Micro; `release-images.yml`
  publishes its `runtime` target as `basetool-keycloak`, and the host pins it by digest like the app
  images (REQ-OPS-070).
- **Provisioning is separate from delivery (ADR-0188).** Packages, users, directories, SELinux,
  firewall, the edge's nftables redirect and egress limit, the host monitoring services and the operational scripts and timers come from
  the Ansible role in [`ansible/`](../ansible/README.md), run by an operator. It never deploys a
  release.
- **Secrets never travel.** `basetool.env`, the keystore, the realm export, the Redis ACL and the monitoring
  secrets exist only on the host (REQ-OPS-005); the bundle is asserted secret-free in CI and again
  by `deploy.sh` before it is applied.

---

## The host

### Accounts and what runs where

| Who | What it is | What it owns |
|---|---|---|
| `root` | the operator's SSH login | the edge's nftables table, alloy, node_exporter, fail2ban, firewalld, the `basetool-*` system units |
| `deploy` | system account, `/sbin/nologin`, home `/var/lib/basetool/deploy` | runs `deploy.sh`, `backup.sh`, `restore-drill.sh`, `container-cleanup.sh`; owns `/var/lib/basetool/deploy`, `/var/lib/basetool/textfile`, `/var/cache/basetool/restic`, `/etc/basetool/deploy`, `/opt/basetool`, the unit directory |
| `basetool` | the rootless service user (lingering, subuid base 100000) | the container store and all 38 Quadlet units; the podman-exporter user unit |

`deploy` reaches `basetool`'s containers only through `/etc/sudoers.d/basetool-deploy`: the podman
sub-commands its scripts run (`basetool_host_deploy_podman_subcommands` in the role defaults —
`container prune`, `cp`, `create`, `exec`, `image inspect`, `image list`, `image prune`,
`image untag`, `info`, `inspect`, `login`, `network prune`, `ps`, `pull`, `rm`, `run`,
`system df`, `volume inspect`) and
`systemctl --user *` as `basetool`, plus `systemctl restart alloy.service` as root, nothing else
(`ansible/roles/basetool_host/tasks/22-deploy-user.yml`). A script that needs another sub-command
adds it to that list in the same PR — repo-lint's `check-deploy-podman-allowlist.py` fails
otherwise — and the role run that installs the script installs the rule. That is strictly narrower than the
`docker` group of the retired host, which was root-equivalent.

Every sudo call is recorded in the journal and `/var/log/secure` (in Loki through alloy), and only
there: no sudoers file sets a `logfile` (REQ-OPS-016). The four `deploy` units run under
`ProtectSystem=strict` and cannot write one, so a `Defaults logfile=…` line makes every bridge call
log `sudo: unable to open log file … Read-only file system` into `/var/log/basetool/*.log`. The
role's hardening step removes it from `/etc/sudoers` and fails on one anywhere else; the CIS rule
that adds it, `sudo_custom_logfile`, is deselected in the tailoring.

**Container uids are translated.** Container uid *N* is host uid `100000 + N − 1`: 10001 → 110000
(backend, frontend, ingest, loki, tempo), 1000 → 100999 (keycloak), 999 → 100998 (redis-session, redis-shared),
70 → 100069 (postgres), 101 → 100100 (edge), 472 → 100471 (grafana), 65534 → 165533 (prometheus,
alertmanager, exporters). Derive, never transcribe:
`B=$(grep '^basetool:' /etc/subuid | cut -d: -f2); echo $((B + 10001 - 1))`.

**The timers** (all system units, installed by the role; logs in `/var/log/basetool/*.log`, in Loki as
`{app="ops-*"}`):

| Timer | When | Runs |
|---|---|---|
| `basetool-deploy.timer` | every 5 min on the clock — :00, :05, :10 … — never in between, no catch-up after a boot | `deploy.sh` as `deploy` |
| `basetool-backup.timer` | daily 04:15 | `backup.sh` — see [`backup.md`](backup.md) |
| `basetool-restore-drill.timer` | Sun 05:30 | `restore-drill.sh` — see [`backup.md`](backup.md) |
| `basetool-container-cleanup.timer` | Sat 02:00 UTC | `container-cleanup.sh` — see [Weekly cleanup](#weekly-container-cleanup) |
| `basetool-cert-expiry.timer` | daily 03:40 | `cert-expiry-metrics.py` as root |
| `basetool-ci-metrics.timer` | every 30 min | `ci_metrics.py` as `deploy` — [policy monitoring](ci-policy-monitor.md) |
| `basetool-container-metrics.timer` | every 30 s | `cgroup-container-metrics.py` as root |
| `basetool-edge-firewall-metrics.timer` | every 60 s | `edge-firewall-metrics.py` as `deploy`, with `CAP_NET_ADMIN` alone (ambient) |

**Management access** is key-only SSH as the operator's personal account `greluc`, which becomes
root through `sudo` **with its password**; sshd refuses `root` and admits no other account
(REQ-OPS-052, [ADR-0308](adr/0308-operators-log-in-under-a-personal-account-and-root-never-over-ssh.md)).
Reading needs no password: the account is in `adm` and `systemd-journal`, and may run the
read-only `podman` sub-commands as `basetool`, `sshd -T` and `fail2ban-client status` without one. The
lockout is rolled out in two phases — [`ansible/README.md` → *Root's lockout*](../ansible/README.md#roots-lockout-two-phases).
If the key and the password are both lost, the way back is Hetzner's rescue system: root is
password-locked and the console accepts no login. There is **no VPN**: a read-only check on 2026-09-22 found no WireGuard interface
and no `/etc/wireguard` on the production host. fail2ban guards SSH — the `sshd` jail after 5
failures in 10 minutes, the `recidive` jail for a week on every port after 3 bans in a day — so a
burst of mistyped logins from your own address bans it too: unban with
`sudo fail2ban-client unban <address>` from another address, or through the provider's console.
firewalld is default-deny and opens SSH only, forwards nothing, and the kernel refuses ICMP
redirects (REQ-OPS-053). Ports 80/tcp and 443/tcp+udp reach the edge through the kernel redirect of
the `inet basetool_edge` table, which firewalld admits through its `ct status dnat accept`; the
edge's own ports 8080 and 8443 stay closed to direct access (ADR-0439); the provider's cloud firewall sits in front of it,
deliberately ([`PODMAN_HOST_BOOTSTRAP.md` §10](archive/PODMAN_HOST_BOOTSTRAP.md)).

### Shell conventions used below

Run from `/`, as root — `ssh greluc@<host>`, then `sudo -i`. `sudo -u <user>` keeps the caller's
working directory, and neither `deploy` nor `basetool` can enter `/root` — from there every rootless
call fails with `cannot chdir to /root: Permission denied`, which the runtime detection reports as "no lingering user could be found".
`deploy.sh` and `container-cleanup.sh` change to `/` themselves (deploy.sh since 2026-09-22), so for
them the `cd /` below is belt and braces; for the ad-hoc `${UCTL}` / `${UPOD}` commands it is not.

```bash
cd /
BASETOOL_UID=$(id -u basetool)                                                   # 994 on production
UCTL="sudo -u basetool XDG_RUNTIME_DIR=/run/user/${BASETOOL_UID} systemctl --user"
UPOD="sudo -u basetool podman"
```

**From the workstation, `sudo` asks for the operator's password.** `greluc` reads logs without one,
but `podman exec` and every root command need it, so `sudo -n` fails and a script piped into
`ssh` fights the password prompt for its stdin. Three rules keep a step from hanging:

- **A file for a container goes onto the host first**, byte-exact from the tag (PowerShell 7.4 or later
  and any POSIX shell pass the bytes between the two programs unchanged), and the container reads it
  there; `sudo -v` asks for the password before anything reads stdin:

  ```sh
  git show <tag>:scripts/<file>.sql | ssh <host> 'cat > /tmp/<file>.sql'
  ssh -t <host> 'sudo -v && cd / && sudo -u basetool podman exec -i db-backend sh -c "psql -X -U \$POSTGRES_USER -d \$POSTGRES_DB -p 15432 -f -" < /tmp/<file>.sql; rm -f /tmp/<file>.sql'
  ```

- **A line that asks for a password is pasted alone** — `sudo -i`, `\password`, kcadm's truststore
  and credentials. A prompt swallows the lines pasted after it or discards them.
- **A `podman exec -i` reads the terminal until end of file.** In a pipe or a `$( … )` that read
  stops the call (state `T`), and a stopped `podman exec` holds a lock every later podman call on
  that container waits for — the deploy timer included. Give every non-interactive call
  `</dev/null` (or drop `-i` when nothing is fed). A hung call is ended from a second session with
  `sudo pkill -CONT -f <pattern>` then `sudo pkill -TERM -f <pattern>`, never with Ctrl+Z, which
  stops it.

### Bootstrapping a host

1. **Create the machine** with a copy of
   [`ansible/cloud-init/hetzner-rocky10.yaml.example`](../ansible/cloud-init/hetzner-rocky10.yaml.example)
   that carries the two public keys ([`ansible/README.md`](../ansible/README.md)), and decide the
   disk layout at creation time.
2. **Run the role, without a tag limit**, from WSL or a Linux controller:
   [`ansible/README.md`](../ansible/README.md). Expect `failed=0`, then `changed=0` on a second run.
   The inventory must list the host's own public names in `basetool_host_public_name_aliases`
   (ADR-0196): a rootless container cannot reach the host through its public address, so without
   them the apps cannot load the OIDC issuer and never become healthy.
3. **Place the operator-provided files** in the next section. Podman refuses a missing bind-mount
   source outright (`statfs …: no such file or directory`), so every file in the table has to exist
   before the first deploy. `basetool.env` names each service's database login next to the
   superuser — `BACKEND_DB_USER` / `BACKEND_DB_PASSWORD`, `KEYCLOAK_DB_USER` /
   `KEYCLOAK_DB_PASSWORD` — and the first deploy refuses without them; on the empty data directories
   the database containers' init scripts create both owner roles from them
   ([Service database logins](#service-database-logins)).
4. **First deploy:**

   ```bash
   systemctl start basetool-deploy.service
   systemctl show basetool-deploy.service -p Result --value      # success
   tail -40 /var/log/basetool/deploy.log
   ```

   Expect `container runtime: podman`, five `signature OK`, the config bundle staged,
   `quadlet units: 38 installed/updated, 0 retired`, `applying`, `deploy successful`.

   > [!note] The first deploy has no rollback anchor
   > A health failure on a fresh host ends with `no previous pin available — manual intervention
   > required`: there is nothing to roll back to. Fix the cause and re-run with `--force` — the
   > failed attempt recorded a backoff for that target:
   > `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`.

5. **Check the front door.** The role loaded the kernel redirect in step 2, and the first deploy
   started the edge on its unprivileged ports; nothing else needs starting:

   ```bash
   nft list table inet basetool_edge | grep -E 'redirect to|jump edge_only'   # 3 redirects in each of 2 chains, 1 jump
   ss -tlnup '( sport = :8080 or sport = :8443 )'                            # the edge: tcp 8080, tcp+udp 8443, IPv4 and IPv6
   ```

   A request from outside that gets no answer while the edge is healthy points at the redirect or
   at the provider's cloud firewall, which must admit 80/tcp and 443/tcp+udp — see [The edge](#the-edge).
6. **Start the timers** (the role enables them for the next boot, it does not start them):
   `systemctl start basetool-deploy.timer basetool-backup.timer basetool-restore-drill.timer basetool-container-cleanup.timer`.

   > [!danger] On a host rebuilt for disaster recovery, not the backup timer — not yet
   > Every host writes to the same restic repositories and the restore takes `latest`. A backup from
   > a host whose data has not been restored yet becomes `latest` and is what the next restore
   > would bring back. Restore first ([`backup.md` → *Restoring*](backup.md#restoring-disaster-recovery)),
   > compare, then start `basetool-backup.timer`.
7. **Lock root out of SSH** in the two phases of
   [`ansible/README.md` → *Root's lockout*](../ansible/README.md#roots-lockout-two-phases).
8. **Accept the host** with the conformance suite, from a checkout on the workstation — with
   `--sudo`, or the container checks see an empty store:

   ```bash
   python scripts/check-conformance.py --ssh greluc@<host> --sudo
   ```

   It asks for the sudo password once and passes it to `sudo -S` on stdin.

   `client-address-visible` and the other external checks only mean something once DNS points at
   the host. `rate-limit-active` is opt-in (`--include-load`).

A unit a release adds later is enabled but not started until the next boot; `containers-running`
reports it as absent. Start it with `${UCTL} start <svc>.service`.

### Secrets and host-only files

Shapes and locations only. Values live on the host and in the off-site backup, never here.

The host keeps the stack in five trees: the release in `/opt/basetool` (delivered by `deploy.sh`),
configuration and secrets in `/etc/basetool`, data in `/var/lib/basetool` (databases, redis, backup
staging, monitoring state, the deploy account's state in `/var/lib/basetool/deploy`), logs in
`/var/log/basetool` and the restic cache in `/var/cache/basetool`. `/etc/basetool` itself is
`root:root 0755`; `/etc/basetool/deploy` holds the deploy account's tokens and is `deploy:deploy 0700`.

| Path | Owner / mode | What | Notes |
|---|---|---|---|
| `/etc/basetool/basetool.env` | `deploy:deploy 0640` | every environment value the stack reads | the role repairs owner/mode; `deploy.sh` reads it, `render-env-d.py` renders `env.d/` from it. Keep it **LF**: a CRLF file hands the pre-flight a path ending in `\r` (`required file missing` for a file that exists). |
| `/etc/basetool/env.d/<svc>.env` | `deploy:basetool 0640`, dir `2750` | per-service environment, one closed allow-list each | **generated** on every config change; never edit — edit `basetool.env` |
| `/etc/basetool/secrets/tls/` | `basetool:basetool 0755`; `<svc>.p12` `0640` (apps `root:110000` + ACL `u:basetool:r`, keycloak `root:root` + ACL `u:100999:r`, `u:basetool:r`); PEM keys `basetool:<reader gid> 0640`; `truststore.p12`, `ca.crt`, `*.crt` `root:root 0644` — [per file](#internal-tls-per-service-certificates-from-a-private-ca) | the per-service internal TLS material (REQ-SEC-070, REQ-SEC-093); the units mount `truststore.p12` in the three apps and in keycloak, whose Discord precheck trusts the backend through it (REQ-SEC-022), and the PEM pairs in PostgreSQL, Redis, their clients and exporters | minted on the owner's workstation with `scripts/workstation/mint-internal-tls-local.sh`, never on a host, so no CA key exists here; see [Internal TLS](#internal-tls-per-service-certificates-from-a-private-ca) |
| `/etc/basetool/realm-export.json` | `root:100999` + ACL `u:basetool:r` | Keycloak realm seed, bind-mounted into keycloak | only seeds an empty realm; the live realm is in `db-keycloak` |
| `/etc/basetool/redis/session-users.acl`, `/etc/basetool/redis/shared-users.acl` | `root:root 0644`, dir `root:root 0755` | the two Redis ACLs, one user per service, **rendered** by `render-redis-acl.py` (SHA-256 hashes, no password) and **with** a `user default …` line | without that line redis resets `default` to `nopass`; check `grep -c '^user default ' …` = 1 — see [The Redis ACL](#the-redis-acl). They live outside the instances' data directories, which each container owns and could otherwise rewrite for its next start |
| `/etc/basetool/deploy/ghcr-pull-token` | `deploy:deploy 0600`, dir `0700` | classic PAT, `read:packages` only | optional sidecar `ghcr-pull-token.expiry` (ISO date) |
| `/etc/basetool/deploy/backup.env`, `/etc/basetool/deploy/backup-store.crt` | `deploy`-readable | restic repository prefix and password, the store's login and certificate | [`backup.md`](backup.md) |
| `/etc/basetool/monitoring/secrets/*` | translated uids | Prometheus web auth, scrape password, Alertmanager routes; the monitoring leaves and `ca.crt` live in `secrets/tls` | [`monitoring/README.md`](../monitoring/README.md) |
| `/opt/basetool/keycloak/providers/keycloak-spi.jar` | `deploy`, `0644` | Discord SPI | delivered by `deploy.sh`; manual fallback [below](#keycloak-provider-jar) |
| volumes `edge-certs`, `edge-acme-state` | `basetool`'s store, files uid 100100 | public TLS certificates, the ACME account | **in no volume prune, ever** — see [Weekly cleanup](#weekly-container-cleanup) |
| `/var/lib/basetool/deploy/.docker/config.json` | `deploy 0700` | registry credential for `skopeo` and `cosign` | written by `deploy.sh`'s login every tick |

#### The Redis ACL

Two Redis instances run, cut along the services that reach them (ADR-0388, REQ-SEC-089):

| Instance | Holds | Reached by | Data | ACL file |
|---|---|---|---|---|
| `redis-session` | Spring Session (`basetool:session:*`) | frontend | `/var/lib/basetool/redis` | `/etc/basetool/redis/session-users.acl` |
| `redis-shared` | `exchange:*`, `ingest:*`, the live-sync and notification channels | frontend, backend, ingest | `/var/lib/basetool/redis-shared` | `/etc/basetool/redis/shared-users.acl` |

Each ACL file is the **only** authentication its instance has: `--requirepass` was removed on
2026-09-16, and once `--aclfile` is in play a file without a `default` entry makes Redis reset
`default` to `nopass ~* &* +@all` — the whole instance, for `redis-session` every OAuth2 refresh
token, open on its internal network (the 2026-07-10 defect).

Since REQ-SEC-068 / ADR-0207 the files are **rendered, never written by hand**:
[`scripts/render-redis-acl.py`](../scripts/render-redis-acl.py) fills
[`scripts/redis-session-users.acl.tmpl`](../scripts/redis-session-users.acl.tmpl) and
[`scripts/redis-shared-users.acl.tmpl`](../scripts/redis-shared-users.acl.tmpl) — the rules,
committed and reviewed — from `basetool.env`, with every password replaced by its SHA-256 (`#<hex>`),
so the files on disk and in every backup hold no credential. The role installs them next to
`render-env-d.py`. It refuses, writing nothing and naming variables only, when a variable is
missing — `REDIS_DEFAULT_USER` included, which has no default —, when two password variables of
either instance hold the same value, when the template grants an application user a key or channel
outside its instance's prefixes, or when the result lacks exactly one `default` line.

| Instance | User | Password in `basetool.env` | May do |
|---|---|---|---|
| both | `default` | `REDIS_SESSION_PASSWORD` / `REDIS_PASSWORD` | everything while `REDIS_DEFAULT_USER` is `on`; **nothing** once it is `off` (`check-conformance.py --only redis-default-user-off`) |
| both | `admin` | `REDIS_SESSION_PASSWORD` / `REDIS_PASSWORD` | everything — the operator's user for `ACL LOAD` and inspection; only that instance's own container environment carries it, as `REDIS_PASSWORD` |
| both | `monitoring` | `REDIS_SESSION_EXPORTER_PASSWORD` / `REDIS_EXPORTER_PASSWORD` | only the commands `redis-session-exporter` / `redis-shared-exporter` send (`PING`, `CLIENT SETNAME`/`SETINFO`, `COMMAND INFO`, `INFO`, `CONFIG GET`, `LATENCY LATEST`/`HISTOGRAM`); no key, no `SCAN` (a session key's name is a session id), no `CLIENT TRACKING`/`LIST`/`KILL`/`PAUSE`, no `SLOWLOG` |
| `redis-session` | `basetool-frontend` | `REDIS_SESSION_FRONTEND_PASSWORD` | `basetool:session:*`, the session-event and keyspace-event channels, `SCAN`, `INFO` |
| `redis-shared` | `basetool-frontend` | `REDIS_FRONTEND_PASSWORD` | `GETDEL` of `ingest:handoff:*`, publish/subscribe on `basetool:livesync:changed` and `:presence`, `INFO` |
| `redis-shared` | `basetool-backend` | `REDIS_BACKEND_PASSWORD` | `GET`/`SET` on `exchange:*` (the exchange registry mirror, ADR-0221), in an ACL selector of their own strings and sets on `traderoute:*` only (the route jobs, ADR-0473: `GET`, `SET`, `DEL`, `INCR`, `EXPIRE`, `PEXPIRE`, `SADD`, `SREM`, `SMEMBERS`), publish/subscribe on `basetool:livesync:changed` and `basetool:notify:published`, `INFO` |
| `redis-shared` | `basetool-ingest` | `REDIS_INGEST_PASSWORD` | strings, lists and sorted sets on `ingest:*` (`GET`, `SET`, `SETEX`, `PSETEX`, `INCR`, `INCRBY`, `DECRBY`, `RPUSH`, `LPOP`, `ZADD`, `ZRANGE`, `ZRANGEBYSCORE`, `ZREM`, `ZSCORE`, `ZCARD`, `EXPIRE`, `PEXPIRE`, `DEL`) and the optimistic transactions of the exchange's budget, quotas and idempotency lock (`WATCH`, `UNWATCH`, `MULTI`, `EXEC`, `DISCARD`, ADR-0389); read-only `GET` of `exchange:*`; `INFO`; no script (`EVAL`/`EVALSHA`), no channel, no `SCAN` |

The backend gives up on a Redis that does not answer after `SPRING_DATA_REDIS_TIMEOUT` per command and
`SPRING_DATA_REDIS_CONNECT_TIMEOUT` per connection, 2 s each (`spring.data.redis.timeout` and
`.connect-timeout`, at least 100 ms and at most 10 s; another value stops the start). Route jobs then
answer `503`; a subscription is no command and keeps waiting for messages.

`redis-session` knows no user of the backend or the gateway, and `redis-shared`'s frontend user
reaches no session key. No user on either instance may run a script or `CLIENT TRACKING`:
`redis-shared` only ever serves a gateway that runs the exchange's steps as transactions
(ADR-0389), and `ACL DRYRUN basetool-ingest EVAL "return 1" 0` answers with a refusal.

An application reaches Redis as its own user only when its `REDIS_<SVC>_USERNAME` is set; with it
empty it sends a password-only `AUTH` with that instance's admin password, which is the `default` user —
exactly the pre-rollout behaviour. The ingest gateway is the exception from the release after 1.12.0
on: under `prod` it refuses to start when `REDIS_INGEST_USERNAME` is empty or `default`
(`RedisUsernameGuard`, REQ-SEC-068). The server carries `--notify-keyspace-events Egx` itself, so the
frontend no longer needs `CONFIG`, and the unit's health probe is an unauthenticated `PING` that
accepts `NOAUTH`, so it does not care which users exist.

**On production the rollout is done** (2026-09-25, steps 2–5 at ~15:47–15:51 UTC with
`basetool-deploy.timer` stopped, exactly as below): six users, backend and frontend connected as their
own users (ingest connects on demand), `REDIS_DEFAULT_USER=off`. Verified: an unauthenticated
`PING` answers `NOAUTH`, a password-only `AUTH` answers `WRONGPASS … user is disabled`, the unit's
health check is healthy and the exporter reports `redis_up 1`. A release rollback now needs
`default` back **on** first (see *Rollback* below).

> [!note] A refused `CONFIG GET` per frontend start — on 1.11.0 only, verified gone on production after the v1.12.0 deploy, 2026-09-25
> On release 1.11.0 the frontend's `TolerantKeyspaceNotificationsAction` still runs Spring
> Session's `CONFIG GET notify-keyspace-events` at every start under its own user; the ACL refuses it
> by design and the action carries on. It shows in `ACL LOG` as `reason=command`,
> `context=toplevel`, object `config|get`, user `basetool-frontend` — measured on production
> 2026-09-25 at a count of **2 per frontend start** — and increments
> `redis_acl_access_denied_cmd_total`; `RedisAclDenials` did not fire for it that day. #2067
> (merged 2026-09-25) sends a `PING` instead under a named user, so from the release that carries it
> **no** refusal is expected at all — verified gone on production after the v1.12.0 deploy, 2026-09-25 (after the frontend's
> restarts at 17:43, 18:01 and 18:03 UTC `ACL LOG` gained no entry; the only two `config|get`
> refusals were more than an hour old, from 1.11.0). On 1.11.0 that one entry is benign; any other `ACL LOG` entry —
> another user, another command, a `key` or `channel` reason, an `auth` refusal — is a real finding.

**Render and apply** (as root, from `/`; `${UCTL}` / `${UPOD}` from
[Shell conventions](#shell-conventions-used-below)). The renderer writes a new file owner-only (`0600`, it holds password
hashes); rendering onto an existing file keeps that file's mode and owner:

```bash
cd /
# One instance per call: the container, its template and its live ACL file.
render_redis_acl() {
  [ -f "$3" ] && cp -p "$3" "$3.backup-$(date +%Y%m%d-%H%M%S)"
  # Render NEXT TO the live file, never onto it -- see "Why .new and cat" below.
  /opt/basetool/scripts/render-redis-acl.py --env /etc/basetool/basetool.env \
    --template "/opt/basetool/scripts/$2" --out "$3.new" || return 1
  grep -c '^user default ' "$3.new"          # must be 1
  grep -c '>' "$3.new"                        # must be 0: hashes only
  cat "$3.new" > "$3" && rm "$3.new"
  stat -c '%U:%G %a' "$3"                     # root:root 644, unchanged
  # live and atomic -- a malformed file is rejected and the running ACL stays
  ${UPOD} exec "$1" sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --user admin ACL LOAD'   # OK
  ${UPOD} exec "$1" sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --user admin ACL USERS'  # the users the render printed
}
render_redis_acl redis-session redis-session-users.acl.tmpl /etc/basetool/redis/session-users.acl
render_redis_acl redis-shared redis-shared-users.acl.tmpl /etc/basetool/redis/shared-users.acl
```

Each container's `REDIS_PASSWORD` is that instance's admin password (`REDIS_SESSION_PASSWORD` for
`redis-session`). `ACL LOAD` needs no restart and signs nobody out. A file rendered for the first
time is a new file: run `restorecon -F` on it before the unit first mounts it.
`check-conformance.py --only redis-requires-auth` still proves both instances refuse an
unauthenticated `PING`, and `--only redis-default-user-off` that both refuse a password-only `AUTH`
with their admin password while `admin` accepts it — the password stays inside the container.

**Why `.new` and `cat`**. Each unit mounts its single file
(`Volume=/etc/basetool/redis/session-users.acl:/etc/redis/users.acl:ro`), and a single-file bind mount follows
the **inode**, not the name. `render-redis-acl.py` writes atomically — a temporary file renamed over
the target, i.e. a **new** inode — so rendering straight onto the live path would leave the
container on the old inode, and `ACL LOAD` would quietly reload the **old** rules (the same reason
a re-minted leaf needs its holder restarted). Writing the checked result into the existing
file with `cat … >` keeps the inode, its owner, mode and SELinux label, so no `chown`/`restorecon`
is needed and the running container sees the new content. The `ACL USERS` line is the proof: if it
still lists the old set, the content did not reach the container — `${UCTL} restart
redis-session.service` (or `redis-shared.service`) then loads it from the mount; it also restarts
the service that `Requires=` it (`frontend` for `redis-session`, `ingest` for `redis-shared`), and
the data survive in the AOF.

> [!warning] Read the ACL log by field, never whole
> `redis-cli ACL LOG` answers what was refused and by whom — and its `object` field is the key or
> channel, which for a session key **is a session id**. Print the usernames and reasons only:
> `${UPOD} exec redis-session sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --user admin ACL LOG 20' | awk 'p{print; p=0} /^(username|reason|context)$/{printf "%s: ", $0; p=1}'`
> (and the same against `redis-shared`).

**No service is refused anything in normal operation — a restart included.** Under its own user
the frontend's startup check is a `PING` and it sends no `CONFIG`; only with an empty
`REDIS_FRONTEND_USERNAME` (i.e. as `default`) does it still run Spring Session's `CONFIG GET` /
`CONFIG SET`. So an `ACL LOG` entry, and every `RedisAclDenials`, is a finding to chase, never
restart noise. *(Since 2026-09-25: before that fix the frontend's `CONFIG GET` was refused on every
start under `basetool-frontend` — the `config|get` entries production's `ACL LOG` showed after the
rollout. They stop with the release carrying it; an older one still produces them, harmlessly.)*

**Rotating a password** is `basetool.env` + render of that instance (the `.new` + `cat` block above) + `ACL LOAD` + restarting the one service that uses it
(`render-env-d.py` first, so its `env.d` file carries the new value). Rotating an instance's admin
password (`REDIS_SESSION_PASSWORD` or `REDIS_PASSWORD`) touches its `default`/`admin` and the unit's
own environment: render, `ACL LOAD`, then restart that unit so the container sees the new
`REDIS_PASSWORD` for the next `ACL LOAD`.

##### After the split: the old ACL file

Both hosts run the two instances since v1.26.0. The one-time procedures that got them there — the
per-service ACL rollout and the session-store cut-over, with the rollback to a release before the
split — are archived in
[`REDIS_ACL_AND_SPLIT_ROLLOUT.md`](archive/REDIS_ACL_AND_SPLIT_ROLLOUT.md). Once no rollback to a
release before 1.26.0 is wanted, delete `/var/lib/basetool/redis/users.acl` and its
`users.acl.backup-*` copies on each host (a host write: needs the owner's yes).

---

## How the stack is laid out

### The units are generated, and CI keeps them honest

`docker-compose.yml` and `docker-compose.monitoring.yml` remain the **source**: the local and test
stacks run them directly, and [`scripts/generate-quadlet.py`](../scripts/generate-quadlet.py)
translates them into `quadlet/systemd/` (21 `.container`, 14 `.network`, 3 `.volume`) and
`quadlet/env.d/<svc>.env.tmpl`. Both are committed.

```bash
python scripts/generate-quadlet.py            # regenerate after any compose edit, commit the result
python scripts/generate-quadlet.py --check    # what CI runs: fail on drift
python scripts/generate-quadlet.py --list     # each service's disposition and why
```

`repo-lint.yml`'s `quadlet-drift` check runs `--check` and the translation self-test
(`generate-quadlet.test.sh`). A Dependabot compose bump regenerates the units on its own branch —
see [Dependabot image bumps](#dependabot-image-bumps). Dispositions: `node-exporter` and `alloy` become host services, the
podman exporter is a user unit the role installs; every other service is a container. (`cadvisor`
and `socket-proxy` were deleted by the translation and removed from the compose file on 2026-09-22.) The edge runs with
`Network=host` (ADR-0439); the generator refuses a `network_mode` other than `host` and a host-network
service that also declares ports, networks or host aliases.

What Quadlet cannot interpolate is resolved at generation time: every `*_HOST_PATH`,
`BASETOOL_IMAGE_NAMESPACE` and `BASETOOL_KEYCLOAK_HOST_ALIAS` is baked in at its default. Setting one of them
in the host `basetool.env` changes a Compose stack only; a Quadlet host needs a drop-in, which is what the
role writes for the public-name aliases (`<svc>.container.d/10-host-alias.conf`) and, on a host with
a privately signed edge, the JVM truststore (`20-jvm-truststore.conf`). `check-conformance.py`'s
`env-reaches-the-units` fails when `basetool.env` and the units disagree without a drop-in to explain it.

The aliases only work while pasta maps the addresses they point at. The role writes that mapping
(`basetool_host_pasta_map_guest_addrs`) as the drop-in
`~basetool/.config/containers/containers.conf.d/50-basetool.conf` and keeps no main
`~basetool/.config/containers/containers.conf`: Podman 6 reads only the main file with the highest
precedence, so a user's main file would stop the vendor `/usr/share/containers/containers.conf` from
being read. `check-conformance.py`'s `pasta-maps-host-aliases` reads the running pasta's arguments
and fails when an alias address (`host-gateway`, or a link-local or unique-local target outside every
container subnet) is not mapped to the host by pasta's rules: the last mapping per IP version, and
none for a version that pasta gives its own `-a` address. Under Podman 6 that rules out any IPv6
mapping, so `basetool_host_public_name_aliases_v6` points the public names at the host's own public
IPv6 address, which a container reaches directly (ADR-0196 Amendment 3). A changed drop-in takes effect when the rootless network restarts,
that is when every container of the service user has stopped, at the latest at the next reboot.

### On the host

| Path | Written by | Content |
|---|---|---|
| `/opt/basetool/` | `deploy.sh` (bundle) | compose files, `docker/{edge,acme,maintenance}`, `keycloak-theme/`, `monitoring/`, `quadlet/` |
| `/opt/basetool/scripts/` | the role | `deploy.sh`, `backup.sh`, `restore-drill.sh`, `container-cleanup.sh`, `lib/*.sh`, `render-env-d.py` with `env_file.py`, `host_companions.py` and `host-companions.json`, `render-redis-acl.py` and its two ACL templates, the two collectors and `host-updates-metrics.sh` — `root:root 0755`, so `deploy` cannot rewrite its own deployer |
| `/etc/containers/systemd/users/<basetool-uid>/` | `deploy.sh` | the 38 units, plus `<svc>.container.d/10-digest-pin.conf` (the release's digest; `backend-migrate` carries the backend's) and the role's host drop-ins |
| `/etc/basetool/env.d/` | `deploy.sh` via `render-env-d.py` | one rendered environment file per service |
| `/var/lib/basetool/deploy/` | `deploy.sh` | digest-pin record and its predecessor, `last-deployed.digests`, backoff records (`failed.digests` for a release, `reapply-failed.digests` for a re-apply of the deployed release, `health-restart.digests` for the heal), `config-stage/`, `config-previous/`, `config-blocked.marker`, `config-apply.incomplete` (only while a config apply is unfinished or could not be undone), `install-only.hold` (from `--install-only` until `--reapply` passes the health gate; it lists the units that still run on an old definition), `mixed-release.since` and `keycloak-unresolved.since` (a target set that is being waited out), `deploy-failure.target` (the target of the failure `DeployFailed` reports), `edge/` and `monitoring-reload/` snapshots |

The three **rollback anchors** in `/var/lib/basetool/deploy/` name the release *before* the deployed one, and
only a change of target moves them (REQ-OPS-003):

| Anchor | Rotated when | Left alone by |
|---|---|---|
| `previous-digest-pin.yml` | any run whose target differs from `last-deployed.digests` — copied from `current-digest-pin.yml` before the new pin is written | a re-apply: a drift re-apply (target = marker) or `deploy.sh --reapply` |
| `config-previous/` (the previous units inside it) | such a run whose config digest moved — a snapshot of the live tree before the mirror, unless `config-apply.incomplete` says the live tree is a mix | a re-apply, even one that re-delivers the config (the unit files are gone, or `--reapply`) |
| `keycloak-spi-previous.jar` | such a run whose provider-JAR digest moved **and** whose JAR differs byte for byte from the live one | a re-apply (`--reapply` puts the deployed JAR back over a live one that differs, and snapshots nothing), and a release whose JAR is identical to the live one (its bundle is rebuilt every release, so only the digest moved) |

Deleting `last-deployed.digests` makes the next run a **release** of the deployed digests: it rotates
the pin and config anchors onto the release that is already deployed; `keycloak-spi-previous.jar`
stays, because the deployed JAR is the live one. Use `deploy.sh --reapply` instead
([Manual deploy, rollback and checks](#manual-deploy-rollback-and-checks)).

`~basetool/.config/containers/systemd/` must stay **empty**: Quadlet searches it before the delivery
directory, so a unit of the same name there silently shadows every release.

**Networks** are 19 `.network` units, all but `net-monitoring-core`, `net-monitoring-redis` and the
IPv6-only `net-blackbox-v6` with a pinned `/24` subnet under `172.28.0.0/16` (IPv6 on the
ingress and frontend proxy networks; `Internal=true` on the proxy, database and Redis networks). `deploy.sh`
installs a changed `.network` unit and does not apply it: Quadlet creates networks with `--ignore`, so
an existing one keeps its settings until it is removed and recreated — see *Network changes are
installed, not applied* below, and verify with `${UPOD} network inspect <name>` afterwards.

### The runtime seam

Every container operation in `deploy.sh`, `backup.sh`, `restore-drill.sh` and
`container-cleanup.sh` goes through [`scripts/lib/container-runtime.sh`](../scripts/lib/container-runtime.sh)
(`rt_*`, ADR-0163), which detects the runtime by trying it: it finds the lingering user that owns
the containers and reaches it through the sudoers bridge. Under Podman: tags resolve with
`skopeo inspect`, images are pulled as `basetool`, "apply and wait" is `systemctl --user start` or
`restart` (restart for every service whose pin or unit this run changed — `start` on an active unit
re-reads nothing), and the wait is structural: `Notify=healthy` makes each unit `Type=notify`,
bounded by the unit's own `TimeoutStartSec=`. The seam carried a Docker branch beside each
Podman one until 2026-09-22; they were removed with the retired Docker host (OPS-SIMP-01), which keeps
its own copy of the old scripts on its own disk for the way back. [`lib/common.sh`](../scripts/lib/common.sh)
holds the `log`, `fail`, `read_env` and atomic textfile write the four scripts share, and the
monitoring units are derived from the unit directory rather than listed.

---

## Releases and promotion

For disputed inputs, signing identities, outages or incomplete evidence, follow the
[supply chain incident runbook](supply-chain-response.md) before publishing, retrying or promoting.

### Cutting a release

Two phases, PR-based; no hand-pushed tag, no tag ever moved.

1. **Prepare.** *Actions → Release · Prepare → Run workflow*, version without the `v` (e.g.
   `1.9.3`). It cuts `[Unreleased]` into a dated CHANGELOG section, folds the fragments of `changelog.d/`
   into it and deletes them (REQ-OPS-051), regenerates the CycloneDX SBOMs
   (`*/docs/*-bom.{json,xml}` — release-only artefacts), and opens a `chore(release): vX.Y.Z` PR.
   If the full description exceeds GitHub's limit, follow the preview link to the release branch
   and review the complete version section in `CHANGELOG.md`. Publication uses that entire section.
   The SBOMs are always a fresh generation: both SBOM tasks are untracked in the build conventions (`build-logic`) and
   the step passes `--no-build-cache`, so a restored Gradle cache cannot hand back an older
   component list, and each module's `verifyCyclonedxBom` fails the run unless its BOM lists
   exactly the resolved runtime classpath, project dependencies such as `logging-support` included
   (REQ-OPS-025).
2. **Merge that PR.** `release-publish.yml` creates the tag once at the merge commit.
   The tag push starts `release-images.yml`. After a successful image run, the publisher
   attests the eight SBOM files (backend, frontend, ingest, keycloak-spi — REQ-OPS-025)
   and the [release evidence inventory](release-evidence.md) together (REQ-OPS-023, REQ-OPS-088).
   Check all nine assets and their immutable publication before promotion.

The tag run **does not rebuild**: it cosign-verifies and re-tags the `:sha-<short>` digest `main`
already built, so `:X.Y.Z` and `:sha-<short>` are the same bytes (REQ-OPS-021, ADR-0137). Any doubt
falls back to a full build. A `main` push does the same, per image, for every image whose inputs it
did not change (ADR-0210) — so the three `:edge` / `:sha-<short>` images can carry different, earlier
commits' revision labels, and the frontend's version chip can name an earlier commit; the release
commit itself always builds all three, and `promote.yml` orders `:testing` against `:stable` by the
config bundle's revision, which always names the published commit. A `main`-push run whose commit
has been superseded by a newer `main` push before it starts skips entirely (green, "skipped —
superseded" in its summary), so a busy merge day no longer queues one full pipeline per merge; a
skipped commit has no `:sha-<short>` tag. A release commit's run never skips.
The checkout-free `tag` job uses the **`basetool-release` GitHub App** after the
`detect` job confirms a merged release PR on `main`. Its short-lived token creates the
version tag at the merge commit and triggers `release-images.yml`. The job resolves an existing
lightweight or annotated tag to the same merge. A failed lookup or different target stops
publication. Never move a conflicting tag. Only the release environment holds the tag credential after
cutover. The separate `publish` job attests and uploads the assets.

See the [CI runbook](ci-trust.md) for the restricted `maintenance` environment, federation,
release App isolation, secret retirement and recovery. The version ruleset reserves the
exception for the release App and the owner. Never add the maintenance App to that list.

Nothing is deployed yet: `:stable` still names the previous release.

### Retrying immutable publication

Keep [immutable releases](https://docs.github.com/en/code-security/concepts/supply-chain-security/immutable-releases)
enabled. Re-run the original **Release · Publish** workflow for the merged release PR after a
transient failure. A retry resolves the same tag and checks all nine file names, sizes, upload
states and SHA-256 digests. It verifies the original signed archive against the merge and
independent trust roots. A draft can be invisible to the read-only collector. When staging
artifacts have expired, the writer may proceed only with a verified archive from the draft.
It attests the same ZIP bytes separately and verifies that proof before changing the draft.
The job summary distinguishes an existing verified
release from a newly published one. A complete immutable release requires no writes.

Only a draft created by GitHub Actions for this workflow run with the expected title, generated
notes and run marker may be resumed. The writer addresses the draft by ID, uploads missing
files only, then reads back all nine and checks the tag again before publishing. It checks the
published files and immutable flag once more. A draft can remain after an interrupted upload.

Stop promotion on an unexpected draft, changed tag, incomplete published release, conflicting
file or missing digest. Preserve the workflow result and release ID for the owner. Check the
original merge and signed provenance. Resolve any settings drift before retrying. Never replace
a tag or file to force a retry. If the published artifact is wrong, prepare a new version through
the regular release PR process.

### Release index verification

In **Release Images**, compare the six indexes in the assembly summary with the publish
summary. Each new service index also lists its two scanned runtime digests. A reused
index must equal the corresponding digest in the verified plan. The two bundles always
come from this run. Inspect the signatures and GitHub provenance by digest as described
in [Verifying releases](../.github/SECURITY.md). The registry tag `:assembly` is temporary
Buildx workspace. Never select it for deployment.

If a platform, source revision or attestation is missing, leave the rolling tags untouched.
Check the failing job and the registry by digest. For a build or assembly error, rerun
the complete workflow from the reviewed ref. A manual run rebuilds all images.
If tag publication stops partway through, compare the affected tag and digest against the
signing summary and confirm no newer run owns the target. Retry the failed publication
only when the selected indexes are still the intended release. Keep promotion paused until
every destination agrees. A newer release takes precedence over a stale retry.

Inspect the `merge`, `sign` and `publish` conclusions in Actions. The release owner checks
these before a promotion. Verify one new build and one reuse run on protected refs after
a workflow change. Record the six digest matches, the two platform checks per service,
and the signature and provenance results. No host action is needed to validate publication.

### Before a promotion: the host scripts

Run playbook examples from `ansible/` using the [verified controller](../ansible/README.md#checking-the-role-and-obtaining-a-controller).
Set `CONTROLLER_DIGEST` from the signed controller workflow summary.

> [!danger] Mandatory, and a mismatch blocks the promotion
> The scripts under `/opt/basetool/scripts` reach a host **only** through the Ansible role, never the
> config bundle, so "released" does not mean "installed". On 2026-10-10 the v1.14.0 promotion took
> production down for about four minutes because `deploy.sh` and `backup.sh` on the host still started
> the edge after `ingest` and `frontend`; the fix had been released and never installed. The check
> below would have shown exactly those two of 14 files. It is a step of **every** promotion to
> production and to testing, not only of releases that touch a script (ADR-0247, REQ-OPS-045).

All read-only on the host. Hash on the host with `sha256sum`, and hash the tag with a byte-exact tool
locally (Git-Bash or WSL). **Never pipe file bytes through PowerShell**: it re-encodes them and adds
carriage returns, and the hashes then differ for a file that is identical. Only the hex text crosses
PowerShell here, and the comparison strips the carriage returns.

1. Hash every file under the scripts directory on the host (PowerShell; `<host>` is production or testing):

   ```powershell
   ssh greluc@<host> "cd /opt/basetool/scripts && find . -type f | cut -c3- | sort | xargs sha256sum" | Set-Content -Encoding ascii host.sha256
   ```

2. Hash the release tag locally, from a checkout that has the tag (`git fetch --tags origin`):

   ```bash
   scripts/host-scripts-manifest.sh generate --rev v1.15.0 > expected.sha256
   ```

   That prints one `sha256sum` line per file the role installs, read with `git show <tag>:scripts/<file>`,
   and one `host/etc/…` line per installed companion of `scripts/host-companions.json` (the units,
   timers, drop-ins, logrotate and tmpfiles files the role puts under `/etc`). The `20-service-user.conf`
   ordering drop-ins are hashed in their normalized form (comments dropped, the service uid replaced),
   so a plain `sha256sum` of the installed file never matches them; step 3 hashes them the same way.
   For a tag from before `scripts/host-scripts.list` existed, loop over the files that step 1 printed:
   `git show v1.14.0:scripts/<file> | sha256sum`.

3. Hash the companions on the host with the host's own `host_companions.py --inspect`, which normalizes
   an ordering drop-in for the `basetool` service user's uid and hashes every other file byte-exactly
   (PowerShell, in the directory of `expected.sha256`):

   ```powershell
   $etc = Select-String -Path expected.sha256 -Pattern '  host(/etc/\S+)$' | ForEach-Object { $_.Matches[0].Groups[1].Value }
   ```

   ```powershell
   ssh greluc@<host> ('u=$(id -u basetool); for f in ' + ($etc -join ' ') + '; do echo "$(python3 /opt/basetool/scripts/host_companions.py --inspect "$f" --service-uid "$u")  host$f"; done') | Set-Content -Encoding ascii host-etc.sha256
   ```

   A companion the host lacks, or a host whose role predates `host_companions.py`, prints an empty
   hash, which step 4 reports as a `<` line. When step 2 printed no `host/etc/…` line, skip this step.

4. Compare:

   ```bash
   cat host.sha256 host-etc.sha256 | tr -d '\r' | sort -k2 > host.sorted
   tr -d '\r' < expected.sha256 | sort -k2 > expected.sorted
   diff expected.sorted host.sorted
   ```

   Both sides lose their carriage returns: PowerShell adds them to the host files, and under Git-Bash
   the companion lines of step 2 come from a Windows Python that ends them with CRLF.

   No output is a match. A line starting `<` is a file the tag has and the host lacks or holds with other
   bytes: **that blocks the promotion**. A line starting `>` for a name that is not in the list is a
   leftover on the host (read it, it does not block); a `>` for a listed name is the other half of a
   `<`. The role's `scripts` tag removes the files it no longer installs (`redis-users.acl.tmpl`), so a
   `>` line for one of them only means that tag has not run since its release.

5. **On any `<` line, do not promote.** Run the role from a checkout **of that tag** (not `main`; the
   hashes must be the tag's), as an owner-approved production write:

   ```bash
   bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags deploy,scripts --check --diff
   bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags deploy,scripts
   ```

   then repeat steps 1 to 4 until `diff` prints nothing. `--tags observability` and `--tags updates`
   install the collectors and are only needed when their files differ.

`promote.yml` does the release half of this comparison itself (ADR-0418): before the approval, its
`host-scripts` job compares the manifest in `basetool-config:stable` with the promoted version's.
When a file changed or was added, or the two cannot be compared, it lists them with the role commands
in the run summary and stops; once the role has run from the tag on production and testing, dispatch
it again with `-f host_scripts_installed=true`. It cannot see the hosts, so steps 1 to 4 stay the
check of what a host actually has.

**1.31.0 only** (ADR-0522). Follow the [release runbook](RELEASE_1.31.0_PRODUCTION_RUNBOOK.md#hosts-in-scope)
on both paths. Stop if the state of testing is uncertain. With active testing, prepare and verify
both hosts and confirm them with `-f host_scripts_installed=true` alone. Only with documented
inactivity and protection against manual and automatic deployment may the owner add
`-f testing_inactive_1_31_0=true` after the tagged role run and comparison on production.
The summary and approval record then confirm production only. The workflow rejects the exception
for any other version or without the production confirmation. `sync-testing` can still advance the
tags. Keep testing blocked through the role run, which enables the deploy timer for the next boot,
until the target scripts, pseudonym key, verified backup and storage-place check are ready.

**1.31.0 to 1.31.1 only** ([ADR-0530](adr/0530-release-1-31-1-checks.md)). Record the owner's
confirmation that testing remains off and both manual and automatic deployment are blocked
even after reboot. Leave it untouched. Verify that stable is 1.31.0 and compare the entire
host manifests of both signed releases byte for byte, including removed paths. Complete
steps 1 to 4 on production. Stop on any difference, missing evidence or uncertainty about
testing. Dispatch with `version=1.31.1` alone. Record the scope in the production approval.
Testing tags may advance. The same prerequisites above apply before a testing deployment.
Apply the [licence reference check](ci-verification.md#licence-references-in-1311) before
publication and promotion.

Once a host runs a `deploy.sh` that has the check, the host does this itself: every tick logs
`host scripts: all N match the manifest of the deployed release` (or one `WARN` per file), writes
`basetool_host_scripts_drift`, and refuses a release whose apply path differs (see
[What happens on the host](#what-happens-on-the-host)). The manual check stays mandatory: it is the only
protection for a host that has not got the check yet, and it is how the first install is verified.

> [!note] The first install of the check comes through the role
> A `deploy.sh` without the check cannot police itself. Until the role has been run from a tag that
> contains it, the manual comparison above is the whole protection, and `HostScriptsCheckStale` fires
> on the absent metric once the release's alert rules are live. The refusal never blocks its own fix:
> the fix is the role, not `deploy.sh`, and the refusal records no backoff, so the first tick after the
> role run applies the release. A host that missed the first manifest (an older `deploy.sh` applied that
> bundle) gets it with `deploy.sh --reapply` after the role run.

### Promoting to production

> [!important] First: [the host scripts comparison](#before-a-promotion-the-host-scripts)
> It is mandatory, and a mismatch blocks the promotion.

> [!note] A release whose PRs need more than this path gets its own runbook
> Read the release-specific runbook before promoting when additional host steps are required. The
> next one is the [1.31.0 upgrade](RELEASE_1.31.0_PRODUCTION_RUNBOOK.md) from 1.30.4, whose data check
> comes days before the promotion.
> Executed ones are in [the archive](archive/README.md#one-time-runbooks), the latest being the
> [1.27.4 upgrade](archive/RELEASE_1.27.4_PRODUCTION_RUNBOOK.md) from 1.27.3.

> [!warning] The first release with ADR-0427 waits for the realm
> It grants `Admin` only to a token that attests the OTP, so it is promoted only after the
> provisioner and hardening run that adds the AMR mapper, and after the token check of
> [*Admin needs the second factor in the token*](#admin-needs-the-second-factor-in-the-token-adr-0427).

> [!warning] The first release with ADR-0439 needs its host steps
> It removes haproxy and requires mutual TLS on every internal link. Promote it only through
> [*Moving a host from haproxy to the host-network edge*](#moving-a-host-from-haproxy-to-the-host-network-edge),
> on testing first; a plain promotion leaves the public ports on haproxy and the services without
> their certificates.

```bash
gh workflow run promote.yml -f version=1.9.3
gh workflow run promote.yml -f version=1.9.3 -f host_scripts_installed=true   # after the role run, when the host-scripts job asked for it
```

The `resolve` job turns the version into the six artifacts' manifest digests once and lists them in
its summary; every gate below and the re-tag use exactly those digests, and the approval record
repeats them, so a tag moved during the run changes nothing (ADR-0155 Amendment 1).

Four gates protect the promotion (REQ-OPS-002, REQ-OPS-024, REQ-OPS-036, REQ-OPS-045).

1. **Vulnerability scan** of the three app images and the Keycloak image at the resolved digests, both
   architectures, failing on a fixed HIGH/CRITICAL finding. Break-glass: `-f allow_vulnerable=true`,
   which is announced in the approval record.
2. **Host scripts**, beside the scan: the manifest of `:stable` against the promoted version's. A
   changed or added host script stops the run until it is dispatched with
   `-f host_scripts_installed=true` after the role run (see
   [Before a promotion: the host scripts](#before-a-promotion-the-host-scripts)), which the approval
   record repeats.
3. **Signatures and provenance.** Verify all six signatures and require one release
   (REQ-OPS-036, ADR-0440). Both architectures must identify the same source per image.
   For each digest, check the GitHub build attestation from the protected release workflow at
   that source. Require another attestation from the selected release when it reuses an image.
   Check the six-artifact summary before approving. On a missing or invalid record, inspect the
   corresponding build and signing jobs and rerun verification after evidence is available.
   If a record is unavailable, rebuild through the trusted pipeline before promotion.
4. **Approval.** The required reviewer on the production environment authorizes moving the
   checked digests to `:stable` in a single job. The testing workflow requires the same evidence
   before its environment record and the move to `:testing`.

The host independently enforces release consistency. `deploy.sh` refuses a target set that is not one release (or
whose labels cannot be read) and the next timer tick retries, so a promotion that is half done never
reaches the stack. Its log names the release (`one release of <commit>`) and which images that
release's run re-tagged from an earlier build. A tick that lands while `promote` is still moving the six tags sees such a
set; it logs `is not one release yet … waiting`, applies nothing and does **not** count as a failed
deploy. Only the same mixed set standing past `BASETOOL_MIXED_RELEASE_GRACE` (900 s) fails and
raises `DeployFailed` — then the promotion was interrupted; a different mixed set starts the grace
anew. A missing label fails at once. Break-glass:
`BASETOOL_REQUIRE_ONE_RELEASE=false`. With `BASETOOL_COSIGN_VERIFY=false` the host cannot look the
signatures up and accepts only a set built from one commit, so a partially rebuilt `:testing` set
needs both switches. If a promotion dies after re-tagging some artifacts, re-run
`promote.yml` with the same version to finish it.

`promote.yml` must be dispatched **from `main`**: its first job fails on any other ref, and the
`production` environment accepts deployments from `main` only. The approval gate guards against a
mistaken promotion; the signature gate guards against a tampered image — neither stands in for the
other.

A production promotion also carries `:testing` forward whenever testing would otherwise fall behind
(`sync-testing`, decided by commit ancestry, never by timestamp).

### What happens on the host

Within about five minutes the timer fires `deploy.sh`, which:

1. logs in to GHCR (as `basetool` for the pull, as `deploy` for `skopeo`/`cosign`), resolves `:stable`
   for all six artifacts and compares the marker
   `backend|frontend|ingest|config|keycloak-spi|keycloak` with
   `/var/lib/basetool/deploy/last-deployed.digests` (the sixth field only when `:stable` has a
   `basetool-keycloak` image);
2. on a match, **compares the host's scripts with the deployed release's manifest** (one
   `host scripts:` line per differing or missing file, `basetool_host_scripts_drift`; a warning, never
   a failure at target) and **verifies the running stack** (REQ-OPS-013): each app service has a container that
   is running and healthy (or still starting) from the target digest. A converged stack is a no-op
   — plus the edge and monitoring reconciles below. A structural divergence (missing container,
   wrong image) is logged as `drift: …` and re-applied — a missing container is **started**, and
   nothing it requires is restarted. The re-apply puts back the release already deployed, so it
   takes steps 3–6 but rotates no rollback anchor, and if it fails it rolls nothing back (step 7
   does not apply): the release stays, the failure goes into the re-apply backoff
   (`reapply-failed.digests`: 300 s doubling to 1 h, the heal's durations, since 2026-09-26) and
   `DeployHealthRestartFailing` pages (since 2026-09-25). A successful re-apply stamps the
   stack-health heartbeat, not the deploy-success timestamp. `deploy.sh --reapply` takes this same
   path on request, over any stack. A sick container on the **right** image gets a targeted
   restart, never a release rollback (ADR-0083): since 2026-09-25 one `systemctl --user stop` of the
   sick service(s) — which takes down what `Requires=` them, and nothing they require — then a
   `start` of the stack in order, each unit waited for. `health drift resolved` is logged, and the
   healthy heartbeat stamped, only once all of them are up;
3. otherwise **cosign-verifies every digest** (REQ-OPS-015) — a failure aborts before anything is
   pulled or staged; then, if the provider-JAR digest moved, **extracts the JAR** into
   `/var/lib/basetool/deploy/keycloak-spi-stage.jar`, before anything on the host changes;
4. if the config digest moved: extracts the bundle, asserts it carries no secret, **compares the
   bundle's `host-scripts.sha256` with the host's scripts and refuses the release, changing nothing and
   recording no backoff, when `deploy.sh`, `lib/common.sh`, `lib/container-runtime.sh`, a
   `lib/deploy-*.sh`, `render-env-d.py` or `env_file.py` differ** (`HOST SCRIPTS:` in the log, `DeployFailed`; the fix is the role from the
   release's tag, then the next tick applies it; `--force` or `BASETOOL_REQUIRE_CURRENT_SCRIPTS=false`
   bypass it), applies the stateful-infra gate (below), **checks that `deploy` owns and can write every directory it is
   about to mirror into** (and the compose directory, the unit directory and `env.d/`), **checks
   that every host path a new or changed unit mounts exists** (`PRE-FLIGHT: required mount source
   missing: <path> (<unit>)` refuses the release before anything changes; a named volume and a path
   under `/opt/basetool` are not checked), snapshots
   the live tree to `config-previous/`, mirrors the new tree into `/opt/basetool`, **renders
   `env.d/`**, installs changed units and notes the units the release no longer names — they keep
   running, and keep their files, until step 5 retires them. A
   unit whose rendered `env.d/<svc>.env` differs from the file it replaced counts as **re-defined**,
   exactly like a changed unit file (`env.d: <svc>.env differs from the one it replaced → <svc> is
   re-defined …` in the log, and under `unit definitions […]`): a container reads its
   `EnvironmentFile=` only when it is created. `acme` is re-defined the same way when the delivered
   `docker/acme/` differs from the live tree (`docker/acme differs from the one it replaces → acme is
   re-defined …`), because its shell reads the loop only when the container starts (REQ-OPS-026);
5. writes the digest-pin record and the per-service pin drop-ins — after the config, so a release
   the stateful-infra gate holds back leaves no pin behind — pulls the three app images and the
   Keycloak image, swaps a
   moved provider JAR into `keycloak/providers/` when it differs byte for byte from the live one (the
   previous one kept as `keycloak-spi-previous.jar`; an identical JAR under a new bundle digest is
   dropped and keycloak is not restarted for it), logs `release parts: …`, and applies the release in **one restart
   window**: first each unit the release **retires** is stopped — while systemd still holds the
   definition it was started from, which takes what `Requires=` it down too — and its unit file
   removed once it is down (one already inactive or not loaded just loses its file; one that cannot
   be stopped keeps it and fails the release: `health gate: the retired unit(s) […] could not be
   stopped`, nothing of the release is reloaded or started, and step 7 rolls back); then the units
   are reloaded; a re-defined **edge** is restarted on its own (`the edge is re-defined: restarted on
   its own before the restart window opens, so the maintenance page answers throughout`) — an edge
   that does not come back fails the release here, with nothing else stopped; then one
   `systemctl --user stop` takes down every other unit it re-defined — re-pinned app services and
   keycloak, units
   the config replaced or whose `env.d` file changed, keycloak for a moved JAR — which takes what
   `Requires=` them down with them,
   then a `start` of every stack unit in dependency order, each waited for until healthy. The edge is
   never in that stop, so the maintenance page answers for the whole window (REQ-OPS-061,
   ADR-0397). The stack
   units are the **installed** ones (`config applied — stack units, from the installed units: […]`):
   `edge db-backend db-keycloak redis redis-session redis-shared keycloak backend frontend ingest
   acme` as far as the host has them — the frontend before ingest, which it does not require, so
   members do not wait for ingest's start (`redis` is the single instance a rollback to a release before
   ADR-0388 brings back), and an installed unit one of them `Requires=` right before
   the first unit that requires it; every other installed unit is a monitoring unit. A
   `Type=oneshot` unit — `backend-migrate`, the backend's migration step (REQ-DATA-051) — is
   neither stopped nor started on its own: the `start` of the backend runs it first, and a failed
   migration fails that start (`did not come up, in start order: [backend-migrate backend …]`). Keycloak
   comes up on the new JAR before backend starts, and one health gate covers everything (ADR-0213,
   since 2026-09-25 — until then the JAR was swapped only after this gate, and its keycloak restart
   took the app down a second time; see [Keycloak provider JAR](#keycloak-provider-jar));
6. on success logs `restart window closed after <n>s` (from the window's stop until every stack unit
   started) and writes it to `deploy-restart-window.prom`
   (`basetool_deploy_last_restart_window_seconds`, *Ops automation* dashboard; a heal does the same),
   writes the marker, clears the failure records, reconciles the monitoring units —
   a `restart` of each monitoring unit the release re-defined, its `env.d` file included, and a
   `start` of the others — and the edge (config drift or renewed certificates → `nginx reloaded in
   place` through `docker/edge/reload.sh`; a configuration nginx refuses keeps the running edge and
   raises `EdgeConfigNotLoaded`, any other reload failure recreates it), drops every digest name an
   image carries beyond one per repository (non-gating, REQ-OPS-064, [Superseded image
   names](#superseded-image-names)), and prunes dangling images older than 30 days;
7. on a health failure logs which units did not come up and what the release changed, restores the
   previous config tree, the previous units, the previous `env.d/` (rendered again from the previous
   tree's templates), the previous pin drop-ins **and the previous provider JAR** — together, never
   one without the other — stops and removes the units the release added, and applies the units the
   restored tree has the same way (`rollback: stack units, from the installed units: […]`, so a
   renamed unit comes back under its old name). A monitoring unit was not restarted, so it keeps the
   previous environment it is running on; with `BASETOOL_MONITORING_ENABLED=true` the rollback then
   `start`s the monitoring units, which brings back one the release had retired (non-gating). It records an
   exponential backoff for that target (600 s doubling, capped at 6 h; `--force` bypasses it) and
   exits non-zero — `DeployRolledBack` / `DeployFailed`. Only a new target gets here: a failed
   re-apply logs `health check failed … on a re-apply of the deployed release — not rolling back`,
   records the re-apply backoff against the deployed target (300 s doubling, capped at 1 h, in
   `reapply-failed.digests`), stamps `basetool_deploy_last_health_restart_failed_timestamp` and
   exits 1.

**Expected outage per release:** the units the release re-defined and everything that requires them
are down from the one `stop` until their start completes — for a release that moves an app image or
the JAR, about two minutes of maintenance page on production, **once**, whatever the release moves.
Each unit restarts once: until 2026-09-25 the apply restarted re-defined units one by one, and a
`restart` of backend followed by `restart`s of ingest and frontend restarted those two twice
([Driving the stack](#driving-the-stack) explains why a restart does that).

A failure in steps 3–5 **before** the health gate — the pre-flight, an extraction (the config bundle
or the provider JAR), a mirror, the `env.d` render, the unit install, the pull — is recorded the same
way: a `FATAL: deploy aborted
before the health gate — step '…' failed (exit N)` line, the previous config tree, units, pin and
provider JAR put back if this run had changed them, the same backoff record, and `basetool_deploy_last_failure_timestamp`
(`DeployFailed`). Nothing has been stopped or restarted at that point — a unit the release retires
is stopped only in step 5 — so the stack keeps running the previous release, and the restore removes
again the files of the units the release added, which systemd never loaded. If the restore itself fails the log says the tree is **INCONSISTENT**, and
`/var/lib/basetool/deploy/config-apply.incomplete` stays, which stops the next tick from snapshotting the
half-applied tree over `config-previous/`. On a re-apply (drift or `--reapply`) a failure here
restores nothing and leaves no marker — it mirrors the deployed release over itself, so the tree is
that release either way — and is recorded like a failed re-apply gate (step 7).

> [!warning] Until 2026-09-25 such a failure was silent
> A command failing under `set -e` ended the run with no FATAL line, no metric, no backoff and no
> restore. With v1.11.0 a root-owned `/opt/basetool/docker/acme` failed the acme mirror (`rsync …
> mkstemp … Permission denied (13)`, exit 23) on every tick from 12:25 to 12:35 after three other
> subtrees had already been mirrored; `deploy.prom` kept `basetool_deploy_last_failure_timestamp 0`,
> `DeployFailed` never fired, and production stayed on the old release until someone looked. The
> second of those ticks also snapshotted the half-mirrored tree as `config-previous/` and saved the
> first tick's new pin as the rollback anchor.

Read the result in `/var/log/basetool/deploy.log`, or off-host in Grafana → Explore → Loki with
`{app="ops-deploy"}`. **Not** `journalctl -u basetool-deploy.service`: the unit's `StandardOutput=append:`
replaces journald for the script's output, so the journal holds only systemd's start/stop records.

### Promoting to testing

```bash
gh workflow run promote-testing.yml -f version=sha-abc1234
```

Only needed to put testing **ahead** of production. Same signature gate and lock-step as
production, no required reviewer and no vulnerability gate (REQ-OPS-022). The testing host runs the
identical `deploy.sh` and timer with one override:

```ini
# /etc/systemd/system/basetool-deploy.service.d/override.conf
[Service]
ExecStart=
ExecStart=/opt/basetool/scripts/deploy.sh --tag testing
```

It serves its own domain from the same bundle: `BASETOOL_KEYCLOAK_HOSTNAME` in its `basetool.env` (with the
`/auth` path) moves Keycloak's hostname and the issuer the apps validate together (ADR-0167).
`APP_INSTANCE_TEST_SYSTEM=true` in its `basetool.env` puts the test-system marker into every footer
(REQ-UI-029); production leaves the line out. After adding it, render `env.d/` and restart the
frontend as in [Trusted Types](#trusted-types-report-then-enforce), with that line in place of the
Trusted Types one; `grep -c '^APP_INSTANCE_TEST_SYSTEM=true$' /etc/basetool/env.d/frontend.env`
prints `1`.

### Seeding and emptying the testing system

`scripts/seed-briefing.py` fills the testing system with the briefing's test data through the API;
`scripts/testing-reset.sh` empties its Basetool database again (REQ-OPS-050, ADR-0279). Neither
runs against production: the seed refuses a production URL, the provisioner refuses `--seed-client`
for a production origin, and the reset refuses a host whose `basetool.env` lacks
`APP_INSTANCE_TEST_SYSTEM=true`. Everything below is a write on the **testing** host only.

**Once per testing host**

1. Create the seed client with the realm provisioner, as in [Keycloak realm shape](#keycloak-realm-shape)
   (the kcadm session of `docs/keycloak/README.md`), adding `--seed-client`: dry run first, then
   `--apply`. Read the secret in the Admin Console → Clients → `basetool-seed` → Credentials and keep
   it in the password manager. It goes into no host `basetool.env`. The client carries the
   `kc-admin-api` default scope; without it Keycloak answers the seed's first account lookup with
   `401`. A seed client created before the provisioner assigned that scope gets it from the same
   `--seed-client` dry run and `--apply`. The client also carries the mapper `amr-hardcoded-otp`,
   a hardcoded `amr: ["otp"]` in its access tokens: the password grant runs no OTP Form, so without
   it `seed-admin` could not prove the second factor an admin's token is checked for (REQ-SEC-082).
   It exists only on this client, and so only on the testing host; a seed client created before the
   mapper gets it from the same dry run and `--apply`
   (`+ basetool-seed: mapper 'amr-hardcoded-otp' -> oidc-hardcoded-claim-mapper amr`).
2. Let the testing backend accept the client: set
   `BASETOOL_BACKEND_ACCEPTED_CLIENT_IDS=basetool-frontend,basetool-ingest-gateway,basetool-seed` in
   `/etc/basetool/basetool.env`, render `env.d/` and restart the backend as in
   [Trusted Types](#trusted-types-report-then-enforce). The backend logs
   `JWT azp check enforced; accepted client ids: [basetool-frontend, basetool-ingest-gateway, basetool-seed]`.
3. Make `seed-admin` the Basetool's bootstrap admin. Keycloak holds no Basetool role (ADR-0355), so
   the seed assigns every role through the Basetool's role API as `seed-admin`, which must hold
   Admin first. The first seed run creates the accounts and stops at the activation with
   `seed-admin is no Admin in the Basetool. Set APP_BOOTSTRAP_ADMIN_SUBS=<id>`; set exactly that in
   `/etc/basetool/basetool.env`, render `env.d/`, restart the backend and run the seed again. The
   grant applies while no other active admin exists, which is the case on an emptied testing
   database; the id stays valid until `purge` deletes the account.

**Before seeding an emptied database**

Run the P4K import and the UEX sync in the admin area first. A storage place sits on a starmap
object, which only the P4K import creates; without one the seed stops its catalogue step and seeds
nothing else. Ship types and the refinery location come from the UEX sync; without them the hangar and
refinery domains are reported as failed.

**Seeding**

The backend publishes no port, so the seed reaches it through a short-lived forwarder on its
network and an SSH tunnel:

```bash
sudo -u basetool podman run -d --rm --name seed-tunnel --network net-backend-frontend \
  -p 127.0.0.1:11299:11299 docker.io/alpine/socat TCP-LISTEN:11299,fork,reuseaddr TCP:backend:11261
```

On the workstation (PowerShell), one window holds the tunnel and a second one runs the seed:

```powershell
ssh -N -L 11299:127.0.0.1:11299 greluc@<testing-host>
```

```powershell
$env:SEED_CLIENT_SECRET = '<from the password manager>'
python scripts/seed-briefing.py seed --keycloak-url https://<testing-domain>/auth `
  --api-url https://127.0.0.1:11299 --api-insecure --participants 30 --out <folder outside the repo>
```

`--api-insecure` skips the certificate check for the tunnelled backend only, and only for a loopback
URL; Keycloak is checked as usual. The run prints one block per domain and ends with the paths of
`teilnehmer.csv` (the handout), `praesentation.csv` and `extractor-beispiel.json`; a failed domain is
listed at the end and the exit code is 1. Repeat a domain with `--only raffinerie,bank`. A second
plain run keeps the accounts and passwords and skips the data. Stop the forwarder afterwards:
`sudo -u basetool podman stop seed-tunnel`.

Two things stay manual: switch Ankauf off in the admin area if the run warns that it is on, and
connect the test application `briefing-test-app` once from a device-grant client as
`demo-mitglied`, so the profile demo has consent, activity and something to undo.

**Emptying**

Copy the script and its libraries to the testing host — they are not installed there (ADR-0279) —
and run it as root:

```bash
install -d -m 0700 /root/testing-reset
install -m 0700 testing-reset.sh /root/testing-reset/
install -d -m 0700 /root/testing-reset/lib
install -m 0600 lib/common.sh lib/container-runtime.sh /root/testing-reset/lib/
/root/testing-reset/testing-reset.sh --wipe-testing-database
```

It takes the deploy lock, stops `frontend`, `ingest` and `backend`, drops and recreates the Basetool
database, runs the database's init scripts on it again — which hand it to `BACKEND_DB_USER`, create
the extensions and grant `BACKEND_DB_APP_USER` its default privileges (REQ-DATA-050, REQ-DATA-051) —
and starts them again; the `backend-migrate` step rebuilds the schema as the owner role before the
backend starts. A failed hand-over leaves the writers stopped. Keycloak, Redis
and every other volume stay. Then delete the seed accounts from the workstation:

```powershell
python scripts/seed-briefing.py purge --keycloak-url https://<testing-domain>/auth
```

Delete the `--out` folder once the handout is no longer needed; it holds every seeded password.

### Manual deploy, rollback and checks

All as `deploy`, from `/`:

```bash
cd /
sudo -u deploy /opt/basetool/scripts/deploy.sh --check-only     # resolve + cosign-verify, apply nothing
sudo -u deploy /opt/basetool/scripts/deploy.sh                  # one tick now (or: systemctl start basetool-deploy.service)
sudo -u deploy /opt/basetool/scripts/deploy.sh --tag 1.9.2      # pin a version for THIS run only
sudo -u deploy /opt/basetool/scripts/deploy.sh --force          # bypass the backoffs and the stateful-infra gate
sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply        # re-apply the DEPLOYED release (no anchor rotates)
sudo -u deploy /opt/basetool/scripts/deploy.sh --tag 1.9.2 --install-only   # install a version, start nothing
```

`--tag` is not sticky: the next tick resolves `:stable` again. A durable rollback is a promotion:
`gh workflow run promote.yml -f version=1.9.2`.

**To force a full re-apply of the deployed release** (since 2026-09-26):

```bash
cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply
```

It reads the target from `/var/lib/basetool/deploy/last-deployed.digests` — not from `:stable`, which may already
name a newer release — verifies its signatures, re-delivers its config bundle and units, rewrites its
digest pin, re-stages its provider JAR (swapped in, restarting keycloak, only when the live one
differs), and passes the health gate. It rotates **no** rollback anchor. If it fails it rolls
nothing back, records a re-apply failure (`reapply-failed.digests`, retried automatically after
300 s, doubling to 1 h) and pages `DeployHealthRestartFailing`, exactly like a failed drift re-apply.
It does not wait out the re-apply backoff (it is the retry), and it leaves the release backoff and
the stateful-infra marker of another target alone. A successful run logs `deploy successful — the
deployed release is re-applied` and stamps the stack-health heartbeat, not the deploy-success
timestamp, so a `DeployRolledBack` or `DeployFailed` raised by a newer release keeps firing. A `DeployFailed`
ends when the failed run was one of the deployed release or an `--install-only`; `deploy-failure.target` in the
state directory names its target, and a withdrawn release's is ended by hand
([`incident-response.md`](../monitoring/incident-response.md#deployrolledback--deployfailed)). A refusal at a gate that changed nothing records nothing, because
the operator reads it; a signature that does not verify still raises `DeployFailed`. `--check-only --reapply`
verifies the deployed digests and applies nothing. It is refused — before anything is contacted,
recording nothing — on a host with no deployed release, together with `--tag`, while another run holds the
deploy lock, and when `current-digest-pin.yml` and the marker name different app digests. A missing container needs
none of this: the drift re-apply of the next tick brings it back the same way.

**To install a release without starting it** — for a restore, see
[`backup.md`](backup.md#restoring-disaster-recovery) — stop frontend, ingest, backend and keycloak first (`backend-migrate`, which only runs while the
backend starts, must have ended too):

```bash
cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --tag <version> --install-only
```

It ends with `the release is installed and recorded, nothing was started`. `last-deployed.digests` then
names that release, and `${UCTL} start <unit>.service` starts its units one by one. Until
`deploy.sh --reapply` has applied the release behind the health gate, the timer does nothing and every
other `deploy.sh` run that would start something, `--force` and `--tag` included, is refused (REQ-OPS-075). A reboot
does start the units. Another release is installed with `--tag <version> --install-only` again. When the
host's scripts are not that release's, both commands need `--force`.

> [!warning] Deleting the marker turns the deployed release into a new one
> Without `last-deployed.digests` the run cannot tell that its target is the deployed release, so it
> takes the release path: it copies the deployed pin over `previous-digest-pin.yml`, snapshots the
> deployed tree over `config-previous/` and the deployed JAR over `keycloak-spi-previous.jar` — all
> three anchors then name the deployed release, and a failed gate "rolls back" to it and fires
> `DeployRolledBack`. To force a full re-apply, use `--reapply`, which keeps the anchors.

> [!warning] Rolling production back past a host switch
> Some switches applied on production pin the releases that support them, and a rollback below
> them needs the switch undone **first**: to 1.11.0 or older, the internal-TLS step 4
> ([Step 4 → release rollback](archive/deployment-tls-network-cutovers.md#step-4--drop-the-old-certificate)); to 1.10.0 or older, additionally
> Redis `default` back on ([The Redis ACL](#the-redis-acl)) and the confidential frontend client
> back to public ([`OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md`](archive/OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md)).

> [!warning] 1.31.0 does not go back to 1.30.4 without a restore
> 1.31.0 drops, renames and retypes columns 1.30.4 reads, so 1.30.4 does not start on its schema and
> the automatic rollback of the health gate cannot bring it back either. Going back is a restore of
> the backup taken directly before the update ([`backup.md`](backup.md)); without it the way is a fix
> forward. The migrations, and what each loses, are the single-phase exceptions in the
> [migration rules](../backend/src/main/resources/db/migration/README.md).

`--check-only` doubles as the signature preflight in the real `deploy` context and writes no metric.

---

## Driving the stack

A restart **is** a recreate: the generated `ExecStart` carries `--replace`, and every unit applies
its digest-pin drop-in, so a hand-started service always runs the digest the last deploy pinned — the
2026-07-02 "outdated build from the local cache" failure cannot happen through `systemctl`.

```bash
${UCTL} list-units --all '*.service' --no-pager      # the stack as systemd sees it
${UPOD} ps --format '{{.Names}}\t{{.Status}}'        # the containers, with health
${UCTL} status backend.service
${UCTL} restart backend.service                      # blocks until healthy (Notify=healthy)
${UCTL} stop frontend.service
${UCTL} start frontend.service
${UPOD} exec -it db-backend sh                       # a shell in a running container
```

> [!warning] A restart travels along `Requires=` — `restart keycloak.service` is a full outage
> systemd restarts every unit that `Requires=` the one you restart. The units say:
> `keycloak` requires `db-keycloak`; `backend` requires `db-backend` and `keycloak`; `frontend`
> requires `backend`, `keycloak` and `redis-session`; `ingest` requires `backend` and `redis-shared`. So:
>
> | You restart | Also restarted |
> |---|---|
> | `keycloak.service` | backend, frontend, ingest — **the whole app** |
> | `db-keycloak.service` | keycloak, and through it backend, frontend, ingest |
> | `db-backend.service` | backend, frontend, ingest |
> | `backend.service` | frontend, ingest |
> | `redis-session.service` | frontend (sessions survive in the AOF) |
> | `redis-shared.service` | ingest |
>
> Measured on production 2026-09-25: a `restart keycloak.service` at 15:52:40 UTC took the app down
> until 15:54:50 — about **two minutes**, 175 maintenance-page 502/503/504 answers at the edge;
> frontend and ingest were briefly `failed` and came back by `Restart=always`. Treat every Keycloak
> restart as planned downtime, and do not restart the dependents again afterwards "to be sure".
>
> **The restart returns before the outage ends.** `restart keycloak.service` blocks until
> *keycloak* is healthy, not until the units that require it are. At that moment backend is still
> starting, and frontend and ingest are stopped — **no container at all** — with a start job queued
> behind backend (reproduced under systemd 255 on 2026-09-25; the same day `deploy.sh`'s provider-JAR
> step reported success in that window). To wait for the outage to end, **start** them — a start
> joins the queued job and returns when it is done, while a second `restart` would stop what just
> came up:
>
> ```bash
> ${UCTL} restart keycloak.service
> ${UCTL} start backend.service ingest.service frontend.service   # returns once all three are healthy
> ```
>
> **Restarting several units, restart none of them.** A `restart` of a unit whose start job is
> already running is not merged into it — systemd runs it again — so `restart backend` followed by
> `restart frontend` restarts frontend twice. Stop them all in one call, then start in order; a stop
> merges with anything pending, and each unit goes down and comes up once. This is what `deploy.sh`
> does for a release since 2026-09-25 (ADR-0213):
>
> ```bash
> ${UCTL} stop keycloak.service backend.service       # also stops ingest and frontend: Requires=
> ${UCTL} start keycloak.service backend.service frontend.service ingest.service
> ```

The application stack, in start order, is `edge db-backend db-keycloak redis-session redis-shared keycloak backend
frontend ingest`, plus `acme`; `backend-migrate` runs inside every start of `backend` and is never
started on its own. The monitoring units are `prometheus loki tempo grafana alertmanager
blackbox-exporter postgres-exporter-backend postgres-exporter-keycloak redis-session-exporter redis-shared-exporter`; `alloy` and
`prometheus-node-exporter` are system services (`systemctl restart alloy.service`).

**Planned downtime.** Stop the timer first — the drift check otherwise brings the stack back on the
next tick — and wait for an in-flight run, which holds the lock for its whole lifetime:

```bash
systemctl stop basetool-deploy.timer
flock /run/lock/basetool-deploy.lock true               # returns once no deploy is running
for s in edge frontend ingest backend keycloak redis-session redis-shared db-keycloak db-backend; do ${UCTL} stop "${s}.service"; done
# … maintenance …
systemctl start basetool-deploy.service                 # brings everything back to the pinned state
systemctl start basetool-deploy.timer
```

**Reboot.** `basetool` lingers and every unit is `WantedBy=default.target`, so the stack starts at boot
without a login; `basetool-edge-firewall.service` loads the kernel redirect and the edge's egress limit, and the timers are enabled. The first deploy tick follows five minutes
later. A backup, drill or cleanup that fell due while the host was down runs once at boot
(`Persistent=true`), waits for `basetool`'s manager and then for its startup, and succeeds; nothing else
runs at boot. Until #2069 all four `basetool-*` jobs ran at boot and failed — see *Host patching* in
[Updating the operational scripts and units](#updating-the-operational-scripts-and-units).

### Logs

| What | Where |
|---|---|
| container stdout/stderr | `${UPOD} logs --since 10m backend`, or as root `journalctl CONTAINER_NAME=backend --since -10m` (the units use `LogDriver=journald`); Loki `{app="backend-stdout"}` etc. |
| application file logs | `/var/log/basetool/{backend,frontend,ingest,keycloak}/`; Loki `{app="backend"}` etc. |
| unit lifecycle | `journalctl --user-unit=backend.service` as root |
| edge access and error log | the access log on the edge's stdout, the error log on its stderr with query values masked (`?***`) inside the container: `${UPOD} logs edge`; Loki `{app="edge"}` |
| operational scripts | `/var/log/basetool/{deploy,backup,restore-drill,container-cleanup}.log`; Loki `{app="ops-deploy"}`, `ops-backup`, `ops-restore-drill`, `ops-cleanup` |
| edge firewall | `journalctl -k --grep basetool-edge-egress-refused` (a refused outbound edge packet, at most six lines a minute); `systemctl status basetool-edge-firewall.service` |

The GHCR account name is masked in Loki (REQ-OBS-004); only the on-host log file carries it.

---

## Configuration changes that are not app releases

### Host-config and unit changes

A change to either compose file, `docker/edge`, `docker/acme`, `docker/postgres`, the maintenance
page, the Keycloak theme, `monitoring/` or `quadlet/` rides the same path as an app release:
regenerate the units if compose changed (`generate-quadlet.py`), merge, cut a release, promote.
The next tick stages the
bundle, installs the changed units, renders `env.d/` and restarts exactly the services whose
definition moved — a changed unit file, pin or rendered `env.d/<svc>.env` — the application services
in the release's gated restart window, the monitoring units in the non-gating monitoring apply after
it. A change to an `env.d` template alone (`quadlet/env.d/<svc>.env.tmpl`) therefore restarts that
one service, with no hand restart. Dependabot's image-pin bumps take this path too. A change to
`docker/postgres` restarts nothing: the init scripts run only on an empty data directory.

**Renaming or retiring a unit** rides it as well. The old unit keeps running through the pull and is
stopped in the release's restart window, its file removed once it is down; a failed release puts it
back and starts it again (step 7 of [What happens on the host](#what-happens-on-the-host)). Before
such a release:

- create every host path a new unit mounts (its data directory, an ACL file, a keystore): the deploy
  refuses a release whose new or changed unit mounts a missing one, and names it;
- a new **application** unit is part of the gated stack when a stack unit `Requires=` it, or when it
  is added to `RT_STACK_ORDER` in `scripts/lib/container-runtime.sh` (which fixes its place in the
  start order); any other new unit is treated as a monitoring unit and started after the gate,
  non-gating.

A change to `/etc/basetool/basetool.env` alone is not a release: no tick renders `env.d/` for it.
Render the environment as `deploy`, check the affected non-secret setting in its service file, and restart only the units that consume it:

```bash
sudo -u deploy /opt/basetool/scripts/render-env-d.py \
  --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
```

### Dependabot image bumps

Dependabot edits `docker-compose*.yml` only. `.github/workflows/dependabot-compose.yml` completes each
compose bump on its branch (ADR-0215, REQ-OPS-035): it re-resolves the digests the bump pins, moves
the `TestImages` digest constants (Redis, PostgreSQL) to the pins in `docker-compose.yml`, runs
`generate-quadlet.py` and `check-monitoring-image-pins.sh --fix`, and commits the changed files as
`basetool-maintenance[bot]`. The required checks then run again on that head and should be green.

Dependabot does not propose `node-exporter`: production runs the host's EPEL package, and its pin
moves by hand once the host runs a new version (REQ-OPS-032). An `alloy` bump is merged only after
the host package runs that version, testing host first. Nor does it propose a new `postgres` major:
that follows [the major-upgrade runbook](postgres-major-upgrade.md) in a release of its own
(REQ-OPS-063); digest refreshes of the current tag still arrive.

| What you see on the PR | What to do |
| --- | --- |
| A `basetool-maintenance[bot]` commit, checks green | Review the diff — the digest may differ from the PR title when the tag was rebuilt — and merge. |
| Unexpected PR or commit | Review branch ownership and the rejected commit. Ask Dependabot to recreate a mixed branch. |
| Maintenance token failed | Check the protected branch, environment ID, workflow, event and client ID in the [CI runbook](ci-trust.md). |
| A warning `could not resolve the tag` | The registry could not be read; the digest is Dependabot's. Re-resolve it by hand before merging: `docker buildx imagetools inspect <repo>:<tag> --format '{{json .Manifest}}'`. |
| A warning `pins … to 2 digests; leaving the TestImages constant` | `docker-compose.yml` pins one image to two digests; make them agree, then the constant follows on the next run. |
| No follow-up | Discovery runs at minutes 13 and 43 UTC or on dispatch from `main`. Check the PR author, source repository, target and branch prefix. |

Only the protected maintenance job may update the expected PR head, using a short-lived token.
A stale head requires a fresh run. The job never reads a Dependabot secret.

A `postgres` or `redis` digest bump recreates that stateful container on the next deploy tick after
promotion; merging such a PR is the operator's decision to take that restart.

The subtrees a release owns — `docker/` (edge, acme, maintenance), `keycloak-theme/`, `monitoring/`
and `quadlet/` under `/opt/basetool` — must be owned by `deploy` all the way down, because the mirror
(`rsync -rlpt --delete`) creates a temp file in every directory it updates and sets each directory's
mode and mtime. A directory created by hand as root blocks every config change. Since 2026-09-25
`deploy.sh` checks this before it changes anything and refuses with one line naming the directory
(`PRE-FLIGHT: … is not owned or not writable by deploy`); the fix is in
[Troubleshooting](#troubleshooting). The role's `--tags directories` reclaims exactly these four.

> [!note] Monitoring and `acme` units are restarted like the rest — fixed 2026-09-22
> Every unit a release re-defines is **restarted**, every other one merely **started**: the ten
> application services (`db-backend db-keycloak redis-session redis-shared keycloak backend ingest frontend edge acme`)
> in the gated apply, the ten monitoring units in the non-gating monitoring apply after it. A
> restarted monitoring unit is restarted once per release, not once per apply pass. Until
> 2026-09-22 this was a known gap (REQ-OPS-013): the monitoring apply only ever said
> `systemctl --user start`, a no-op on an active unit, and `acme` was in neither list, so a changed
> unit was installed and left running its old definition. Prometheus, Alloy and the blackbox
> exporter are additionally recreated when their *config files* change. To confirm a unit change
> landed: `${UPOD} container inspect <svc> --format '{{.ImageName}}'`.

A config-only change still needs a promotion — the
human gate is deliberate (REQ-OPS-002); cut a patch release if it cannot wait.

**A PostgreSQL `-c` flag change restarts the affected database unit.** Allow for downtime
of dependent services. In particular, `backend.service` requires `db-backend.service`.
The stateful infrastructure gate compares image tags, so a flag change alone follows the
regular deployment path. Schedule a monitored window, wait for the approved promotion to
finish successfully, then watch the regular deploy tick complete.

Confirm the new release and the health of the database and dependent services. Compare
`pg_settings_shared_buffers_bytes{database="basetool-backend"}` in Prometheus with
the deployed `db-backend` unit (805306368 bytes for `768MB`). Check the PostgreSQL dashboard
for the database size against the 80% line and verify that the alert resolves. Recheck
the container working set after the next catalogue import. If it exceeds 80% of 1536 MiB,
reopen the sizing review in REQ-OPS-020 before increasing any limit.

### The public catalogue switch and its pseudonym key

The anonymous catalogue route `/catalog/v1/public/**` (REQ-CATX-016, REQ-CATX-017, ADR-0467) is off
unless `BASETOOL_EXCHANGE_PUBLIC_CATALOG_ENABLED=true` in the host `basetool.env`. Switched on, the
gateway also needs `BASETOOL_INGEST_PUBLIC_CATALOG_PSEUDONYM_KEY`: at least 32 characters, made with
`openssl rand -hex 32`, held only in `basetool.env` and never shared with another service. The
gateway refuses to start with the route on and the key blank or shorter. The key salts the daily
network pseudonym the route's cap counts in Redis and writes to its access log; a new key starts
every network's count of the day afresh, so rotate it only around UTC midnight.

The route's limits have defaults and are changed only through the gateway's properties
(`app.exchange.public-catalog.per-ip-per-minute`, `global-per-minute`, `transfers-per-day`). To
cut the route off, set the switch to `false`, re-render `env.d` and restart `ingest.service`; the
runbook of `CataloguePublicRouteEnabledUnexpectedly` in
[`monitoring/incident-response.md`](../monitoring/incident-response.md) has the full cut-off.

### Session type allow-list: report, then enforce

The frontend reads a stored session value only if the class it names is on `SessionTypeAllowList`
(REQ-SEC-067, ADR-0206). It ships in **`enforce`** mode (the default since the report-first rollout ended); **`report`** is an explicit opt-in that reads every value as before and
only counts and logs a class outside the list. Switching a host between the two is a
`basetool.env` change plus a frontend restart: a production write, so it waits for the owner's yes.

> [!note] Applied on production 2026-09-25, 17:58 UTC — after ~5 hours of report data, not a week
> The owner chose to enforce the same day rather than wait out the week below. The evidence at the
> time: `basetool_session_type_refused_total` had not moved and the log had named no class since
> 1.11.0 went live (12:40 UTC) — about five hours of ordinary use, **not** the seven days the
> precondition asks for, so the classes that only a rarer path writes are covered by the parity
> test and the E2E suite (which runs `enforce`) rather than by production evidence. `basetool.env` had no
> `APP_SESSION_TYPE_ALLOW_LIST` line (the template then defaulted to `report`); one line
> `APP_SESSION_TYPE_ALLOW_LIST=enforce` was appended, the render changed only `frontend.env`, and
> the frontend logged `Session type allow-list mode: ENFORCE` with no refusal afterwards. **The
> watch that replaces the missing days:** `SessionTypeOutsideAllowList` and
> `SessionValueDropsSustained` — either firing names a class the list lacks; add it in a PR, or go
> back to `report` with the rollback below while it lands.

**Precondition** — since the release carrying the list went live, over at least a week of ordinary
use (logins, token refresh, a failed form, a refinery import, a live-sync page), the report counter
has stayed at zero and the log names no class:

```text
# Grafana → Explore → Prometheus: must return nothing
sum by (mode) (increase(basetool_session_type_refused_total[7d])) > 0
# Grafana → Explore → Loki, last 7 days: must return nothing
{app="frontend"} |= "not on the session type allow-list"
```

A hit names the class. If it is legitimate, add it to `SessionTypeAllowList` in a PR and restart the
week; do not enforce around it.

**Apply** (as root, from `/`; `${UCTL}` from [Shell conventions](#shell-conventions-used-below)):

```bash
cd /
cp -p /etc/basetool/basetool.env /etc/basetool/basetool.env.backup-$(date +%Y%m%d-%H%M%S)
"${EDITOR:-vi}" /etc/basetool/basetool.env      # as root; set APP_SESSION_TYPE_ALLOW_LIST=enforce (one line)
grep -c '^APP_SESSION_TYPE_ALLOW_LIST=' /etc/basetool/basetool.env       # 1
stat -c '%U:%G %a' /etc/basetool/basetool.env       # deploy:deploy 640; chown deploy:deploy and chmod 0640 when an editor changed it
sudo -u deploy /opt/basetool/scripts/render-env-d.py \
  --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
grep -c '^APP_SESSION_TYPE_ALLOW_LIST=enforce$' /etc/basetool/env.d/frontend.env   # 1
${UCTL} restart frontend.service                        # blocks until healthy; sessions live in Redis
journalctl CONTAINER_NAME=frontend --since -5m -o cat | grep 'Session type allow-list mode'   # ... mode: ENFORCE
```

**Reading the effective mode** (no write needed): Grafana → Explore → Prometheus,
`basetool_session_type_allow_list_mode == 1` returns one series per frontend instance whose `mode`
label is the mode the process runs with (`enforce`, `report` or `off`). The refusal counter cannot
show this, because it stays silent while nothing is refused. The same fact appears once per start as
the Loki line `Session type allow-list mode: …` (`{app="frontend"} |= "Session type allow-list mode"`).

**Expected effect:** none a member can see. Nobody is signed out by the restart, and every value the
parity test and the E2E suite (which runs `enforce`) cover reads identically. Watch for an hour:
`SessionTypeOutsideAllowList` and `SessionValueDropsSustained` stay silent, and
`sum by (mode) (increase(basetool_session_type_refused_total[1h]))` stays empty. Should a class
outside the list turn up after all, that one attribute is dropped once per session and repaired on
the same request (REQ-SEC-050) — the member keeps the login.

**Rollback:** edit the line to `APP_SESSION_TYPE_ALLOW_LIST=report` (deleting it now means `enforce`), render
`env.d/` again with the same command and `${UCTL} restart frontend.service`. No stored session is
touched either way: the mode governs reading only. `off` restores the pre-list validator exactly, for
the case where the reporting itself misbehaves.

#### The exact list of application types (D-10)

The release that narrows the application entry from the prefix `…frontend.model.` to the exact
`SessionTypeAllowList.SESSION_BOUND_TYPES` (21 forms, DTOs, nested types and enums; REQ-FE-027)
**ships in its own frontend release, before any frontend class moves to a per-domain package** (plan
§7.8 F2). It changes no configuration and needs no step beyond the ordinary frontend deploy; the
mode stays `enforce`.

**Sessions written by the previous release.** That release can only have stored types its own code
stores, and the list is derived from that same code, so nothing in a live session becomes unreadable
by the switch. If a value were refused anyway, it takes the ordinary `enforce` path: that one
attribute is dropped (`FaultTolerantSessionSerializer`), logged once by class name and repaired on
the same request (REQ-SEC-050). The security context and the authorized clients are Spring Security
and JDK types, still admitted, so **no member is signed out and login is unaffected**; the worst case
is one redirect's lost flash attributes (a toast or a re-shown form).

**Watch for an hour after the deploy** (read-only): `SessionTypeOutsideAllowList` and
`SessionValueDropsSustained` stay silent, and

```text
sum by (mode) (increase(basetool_session_type_refused_total[1h]))
{app="frontend"} |= "not on the session type allow-list"
```

return nothing. A hit names a class: if it is one of ours, add it to `SESSION_BOUND_TYPES` in a PR
(and teach `SessionBoundTypeClosureTest` why the derivation missed it). Until it lands, the rollback
is the previous frontend image, or `APP_SESSION_TYPE_ALLOW_LIST=report` as above — a production
write, so it waits for the owner's yes.

#### The per-domain package move (F4)

**Order: the F4 release ships only after a release carrying the exact list (F2, #2407) is in
production** (owner decision D-10). F4 moves every session-bound form and DTO into its domain's
package (`…frontend.model.form.ShipForm` is now `…frontend.hangar.model.ShipForm`), and
`SESSION_BOUND_TYPES` names the new classes. It changes no configuration and needs no step beyond
the ordinary frontend deploy.

**Sessions written by the previous release** still name the old classes in their stored flash maps.
The only application classes a session ever holds are flashed forms and DTOs (the closure test
derives that set), so the one attribute concerned is Spring's flash-map list. Its old type ids
resolve to no class, so the read fails before the allow-list is consulted: `FaultTolerantSessionSerializer`
drops that attribute, `SessionAttributeDiagnosticMapper` logs it once with the old class as
`typeId`, and it is removed on the same request (REQ-SEC-050). The security context and the
authorized clients are Spring Security and JDK types, so **no member is signed out and login is
unaffected**; the worst case is one pending redirect's flash values (a toast or a re-shown form) for
a member who was mid-redirect during the deploy (`FaultTolerantSessionSerializerTest` replays such a
value).

**Watch for an hour after the deploy** (read-only): `SessionTypeOutsideAllowList` stays silent — an
old name never reaches the allow-list — and `SessionValueDropsSustained` may show a small burst that
decays, which is that backlog being repaired. A drop that names a class outside `…frontend.model.`,
`…frontend.model.dto.` and `…frontend.model.form.`, or a rate that does not fall to zero, is not this
move:

```text
sum by (cause) (increase(basetool_session_value_dropped_total[1h]))
{app="frontend"} |= "Dropped an unreadable session value"
```

The move also renames the logger category of every frontend class but `FrontendApplication`: a
domain class moves to its domain package (`…frontend.controller.ClientErrorReportController` is now
`…frontend.shell.web.ClientErrorReportController`), a kernel class to its `kernel.*` package
(`…frontend.config.SessionTypeAllowList` is now `…frontend.kernel.session.SessionTypeAllowList`).
A level raised through `/actuator/loggers` before the deploy does not carry over; the log lines
the alerts and runbooks search for keep their wording, so no Loki query changes.

### Trusted Types: report, then enforce

The frontend sends the Trusted Types directives `require-trusted-types-for 'script'; trusted-types
krt-html krt-fragment` (REQ-SEC-064, REQ-FE-022, ADR-0239). It ships in **`report`** mode: the
directives travel in a `Content-Security-Policy-Report-Only` header, so a DOM sink written without
a policy value still works and the browser reports it, through the client-error beacon, as
`basetool_client_error_total{kind="csp_violation"}`. **`enforce`** moves them into the enforced
`Content-Security-Policy`, where such a write throws. The switch is `APP_SECURITY_TRUSTED_TYPES` in
`basetool.env` (`report` when unset, blank or mistyped) plus a frontend restart: a production write, so it
waits for the owner's yes.

> [!note] Applied on production 2026-11-10 (~07:00 UTC, #2568)
> The precondition held except for 13 `trusted-types` reports in seven days, all with
> `code_origin="other"`. That is foreign code creating a policy under another name. There were no
> `require-trusted-types-for` reports, so no sink of ours was unconverted. The owner decided to
> enforce anyway (recorded on #2568). The apply steps below ran unchanged. Afterwards the
> directives ended the enforced `Content-Security-Policy`, the report-only header was gone,
> `basetool_trusted_types_mode{mode="enforce"}` read 1, the frontend was healthy in 5.7 s, and
> no CSP report followed.

**Precondition** — over at least a week of ordinary use since the release carrying the report-only
policy went live, no CSP violation was reported, and the dialog page walk of the E2E suite
(`DialogA11yE2eTest`, which fails on any Trusted Types violation) is green on `main`:

```text
# Grafana → Explore → Prometheus: must return nothing
sum(increase(basetool_client_error_total{kind="csp_violation"}[7d])) > 0
```

A hit is a violation, not necessarily a Trusted Types one. The directive and the origin of the
violating code name it without a write:

```text
sum by (directive, code_origin) (increase(basetool_client_csp_violation_total[7d]))
```

(dashboard `07`, panel 85). `require-trusted-types-for` and `trusted-types` are this policy,
anything else is the enforced policy. `code_origin` comes from the violation's source file:

| `code_origin` | Meaning |
| --- | --- |
| `self` | Our page or a script on our origin is the named source: an inline script, style or style attribute in our page or inserted by our script. Ours, and the only origin `ClientErrorSpike` counts. |
| `extension` | A `chrome-extension:`, `moz-extension:`, `safari-web-extension:` or `webkit-masked-url:` script: a member's browser extension, not our code. |
| `inline` | The browser named no source file: a stylesheet or policy a browser extension or browser feature injected into the page. Not our code, which always names its source. |
| `other` | A script on another origin, or a report from a beacon older than this field. |

To name the sink, the policy or the blocked origin, raise
`de.greluc.krt.profit.basetool.frontend.shell.web.ClientErrorReportController` to DEBUG through
`/actuator/loggers` (REQ-OBS-016; a production write as well) and read `{app="frontend"} |= "Client
error reported [kind=csp_violation"`: a Trusted Types sink shows as `message=require-trusted-types-for
Element innerHTML` (the directive and the sink, never the markup), an unlisted policy as
`message=trusted-types <name>` (e.g. `trusted-types dompurify`; `trusted-types krt-html` is our own
policy created twice), and every line ends in `codeOrigin=<value>`. A `self` violation is ours:
convert the sink in a PR and restart the week; do not enforce around it. A violation with
`code_origin="extension"` is not our code and no PR of ours can convert it; whether it still holds
the switch back is the owner's decision on #2568, with the policy name from the DEBUG line as the
evidence.

**Apply** (as root, from `/`; `${UCTL}` from [Shell conventions](#shell-conventions-used-below)):

```bash
cd /
cp -p /etc/basetool/basetool.env /etc/basetool/basetool.env.backup-$(date +%Y%m%d-%H%M%S)
"${EDITOR:-vi}" /etc/basetool/basetool.env      # as root; set APP_SECURITY_TRUSTED_TYPES=enforce (one line)
grep -c '^APP_SECURITY_TRUSTED_TYPES=' /etc/basetool/basetool.env       # 1
stat -c '%U:%G %a' /etc/basetool/basetool.env       # deploy:deploy 640; chown deploy:deploy and chmod 0640 when an editor changed it
sudo -u deploy /opt/basetool/scripts/render-env-d.py \
  --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
grep -c '^APP_SECURITY_TRUSTED_TYPES=enforce$' /etc/basetool/env.d/frontend.env   # 1
${UCTL} restart frontend.service                        # blocks until healthy; sessions live in Redis
```

**Reading the effective mode** (no write needed): Grafana → Explore → Prometheus,
`basetool_trusted_types_mode == 1` returns one series per frontend instance whose `mode` label is the
mode the process runs with. From outside, `curl -sI https://profit-base.online/ | grep -i
'^content-security-policy'` shows the directives at the end of `Content-Security-Policy` under
`enforce`, and as the whole `Content-Security-Policy-Report-Only` header under `report`.

**Expected effect:** none a member can see. Watch for a day: `ClientErrorSpike` stays silent for
`csp_violation`, and `sum(increase(basetool_client_error_total{kind="csp_violation"}[1h]))` stays
empty. A violation under `enforce` means a page part silently stopped working (the write threw).

**Rollback:** edit the line to `APP_SECURITY_TRUSTED_TYPES=report` (deleting it also means
`report`), render `env.d/` again with the same command and `${UCTL} restart frontend.service`.

### Internal JWKS for the backend

`BASETOOL_BACKEND_KEYCLOAK_JWK_SET_URI=https://keycloak:18443/auth/realms/basetool/protocol/openid-connect/certs` makes the backend fetch signing keys over `net-backend-keycloak` with its `keycloak-trust` bundle. The decoder still validates the public issuer; the internal decoder accepts the asymmetric signature algorithm set (REQ-SEC-024). The ingest gateway uses the public issuer because its network cannot reach Keycloak.

Set the variable once in `/etc/basetool/basetool.env`, run the [environment renderer](#host-config-and-unit-changes) and verify `KEYCLOAK_JWK_SET_URI` in `env.d/backend.env`. Restart the backend. Sign in, load a page that calls the API and check for fresh 401, JWKS and PKIX failures. To return to issuer discovery, clear the variable, render and restart the backend. The [September cutover](archive/deployment-tls-network-cutovers.md#internal-jwks-for-the-backend) records the first switch.

### Internal Keycloak back-channel

Set `BASETOOL_KEYCLOAK_BACKCHANNEL_URI=https://keycloak:18443/auth/realms/basetool` for the frontend's token grants, JWKS and userinfo calls, plus the frontend and backend Keycloak health probes (REQ-SEC-087). These paths rely on the internal certificate naming `keycloak` and on the `keycloak-trust` bundle. Browser redirects, logout and issuer validation use the public address.

Render the environment as above and check `KEYCLOAK_BACKCHANNEL_URI` in both `env.d/frontend.env` and `env.d/backend.env`. Restart the backend and frontend. Verify both are healthy, the frontend logs `Keycloak back-channel is internal`, and a fresh sign-out/sign-in loads the mission list. The edge should see browser traffic and blackbox probes; the ingest gateway still fetches its own tokens and keys through the public host. On failure check for PKIX or hostname errors. To restore public discovery, clear the variable, render and restart both services; the public-name aliases must work. The [October cutover](archive/deployment-tls-network-cutovers.md#internal-keycloak-back-channel) records the paths, log queries and verification.

### Network changes are installed, not applied

Quadlet's `podman network create --ignore` keeps an existing network's settings when a release installs a changed `.network` unit. Recreating that network interrupts its members. Schedule a maintenance window, rehearse on testing and obtain the production approvals for each write.

1. Compare the installed unit with the [generated network units](../quadlet/systemd/). Under the service account, use `podman network inspect <network>` and `podman ps -a --filter network=<network>` to identify the current settings and every attached container. Record the original unit, active services and deploy-timer state for rollback.
2. Pause `basetool-deploy.timer`. Stop the affected application, exporter and stateful units in dependency order. Include all members reported by inspection. Leave unrelated networks and persistent volumes intact.
3. As the service user, run `podman network rm <network>` and `systemctl --user restart <network>-network.service`. Compare `podman network inspect <network>` against the desired subnet, gateway and `Internal` setting. On failure, restore the previous unit and recreate that network before starting its members.
4. Start the formerly active units, dependencies first. Verify their health, name resolution and exporter scrapes. For isolated data networks also verify absence of an outbound route in their database or Redis container. Run `python scripts/check-conformance.py --ssh <host>` from the workstation and restore the timer's previous state.

[September isolation cutover and recorded checks](archive/deployment-tls-network-cutovers.md#network-changes-are-installed-not-applied)

### Stateful-infra upgrades

A changed **`postgres:` or Keycloak image tag** in the compose file or the `.container` units is
operator-gated (REQ-OPS-006): `deploy.sh` logs `CARVE-OUT: postgres/Keycloak image pin changed`.
So is a **new Keycloak line** of the project's `basetool-keycloak` image, read from its
`de.greluc.krt.profit.basetool.keycloak.line` label because the units name that image by the
release tag: `CARVE-OUT: the Keycloak line of ghcr.io/…/basetool-keycloak changed`, followed by
`old: 26.8` and `new: 26.9` (`unknown` for an unreadable label). Either way `deploy.sh` writes
`/var/lib/basetool/deploy/config-blocked.marker`, exits 3 once (`DeployConfigBlocked`) and then
skips that target quietly. A same-tag **digest** refresh of `postgres:` and a rebuild of
`basetool-keycloak` on the pinned line are not gated and apply on the next tick.

To take a gated upgrade: do the component's upgrade work first, then
`cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`. For Keycloak that is checking the
provider JAR against the new version and that the keystore still carries `dns:keycloak`. A Keycloak
**minor** also migrates the `keycloak` database schema in place on its first start, and Keycloak does
not support rolling that back (upgrading guide, *Preparing for an upgrade*): take a fresh backup
first ([`backup.md`](backup.md)), and treat a rollback after the migration as a restore of that
dump, because moving the image back does not undo the migration. Logins that are in flight at the
restart must begin again, and the migration has a 30-minute timeout by default
(`--transaction-setup-timeout`). A **PostgreSQL major** follows
[`postgres-major-upgrade.md`](postgres-major-upgrade.md) (REQ-OPS-063, ADR-0399): each cluster is
dumped, restored into a fresh cluster of the new major beside the old data directory and checked
against it before `--force`, because the running cluster does not start on a newer major.

#### Moving Keycloak onto the project's image

The first release whose units run `basetool-keycloak` instead of `quay.io/keycloak/keycloak` changes
the Keycloak image's tag, so it is gated once on each host (REQ-OPS-070, ADR-0443). Keycloak stays
on the same line, so its database is not migrated; what changes is its JDK (Temurin 25) and its
operating system (UBI 10 Micro). On testing first, then on production:

1. Check that the host's GHCR token reads the new package: as `deploy`,
   `skopeo inspect --no-tags docker://ghcr.io/krt-profit/basetool-keycloak:stable` answers with a
   digest. If it is refused, grant the token's account read access to `basetool-keycloak` in the
   package settings, as for the other packages.
2. Take a fresh backup ([`backup.md`](backup.md)).
3. `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`. The health gate rolls the
   release back to the official image if Keycloak does not come up; the rollback removes the
   Keycloak pin, which the previous release did not have.

Without a resolvable `basetool-keycloak` for the target, `deploy.sh` refuses a unit that runs it
(`PRE-FLIGHT: the keycloak unit runs ghcr.io/…/basetool-keycloak, but … is not resolvable`) and
changes nothing, so the tag is never pulled unverified. A timer run first waits 900 s for the image to
resolve, so one failed lookup raises no alert. A release from before the move has no
`basetool-keycloak` image and cannot be promoted again; a rollback to it is a restore of the
previous units by hand.

When bumping a third-party image, re-check the container still starts under its unit's hardening
(`ReadOnly=true`, `DropCapability=ALL`, its own `User=`, REQ-OPS-014); the health gate rolls a
failure back, but catching it in review is cheaper.

### Service database logins

The services' databases are owned by roles that are not superusers (REQ-DATA-050, ADR-0428):
`BACKEND_DB_USER` owns `krt_basetool` on `db-backend`, `KEYCLOAK_DB_USER` owns `keycloak` on
`db-keycloak`, each with its database, its `public` schema and every object in it. Keycloak logs in
as its owner role; on `db-backend` only the one-shot migration step does, and the serving backend
logs in as a runtime role that owns nothing ([Backend runtime login and migration
step](#backend-runtime-login-and-migration-step)). The superuser of `POSTGRES_USER` /
`KC_POSTGRES_USER` stays for administration — the backup's `pg_dump`, a restore, a major upgrade,
the `monitoring` role — and no service logs in with it.

| `basetool.env` | Read by | Notes |
|---|---|---|
| `BACKEND_DB_USER`, `BACKEND_DB_PASSWORD` | backend-migrate (`SPRING_DATASOURCE_*`), `db-backend` (`DB_OWNER_*`) | required; the suggested name is `basetool_backend` |
| `KEYCLOAK_DB_USER`, `KEYCLOAK_DB_PASSWORD` | keycloak (`KC_DB_*`), `db-keycloak` (`DB_OWNER_*`) | required; the suggested name is `basetool_keycloak` |

The databases use their pair only in `docker/postgres/initdb/` (mounted read-only at
`/docker-entrypoint-initdb.d`), which runs on an empty data directory: it creates the role, sets
its password and hands it the database; in `db-backend` it also creates `pg_trgm`, `btree_gist` and
`pg_stat_statements`. On a **fresh host** that is all — the first deploy initialises both
databases with the roles in place.

An unset variable makes the `env.d` render refuse: `deploy.sh` logs
`FATAL: rendering /etc/basetool/env.d from the bundle's templates failed`, puts the previous config
tree back, stops nothing and leaves the running release up. On an existing host that refusal is the
rollout gate of the release that brings the owner roles: it applies only once the steps below have
run.

**Existing hosts — once, testing host first, then production.** Steps 1, 2, 4, 5, 7 and 8 are
writes and need the owner's per-action approval; steps 3, 6 and 9 only read. The SQL comes from the
release tag and goes onto the host as in [Shell conventions](#shell-conventions-used-below): copied
with `git show`, read there by the container, after `sudo -v`.

1. **The host scripts.** The release changes `scripts/lib/deploy-config.sh` (it mirrors
   `docker/postgres`), so [the host scripts comparison](#before-a-promotion-the-host-scripts) shows it
   and the role's `deploy,scripts` tags run from the tag first.
2. **A fresh backup:** `systemctl start basetool-backup.service`, then
   `tail -n 3 /var/log/basetool/backup.log` ends with `backup complete`.
3. **Dry run**, read-only, per database — the backend:

   ```sh
   git show <tag>:scripts/db-owner-migration.sql | ssh <host> 'cat > /tmp/db-owner-migration.sql'
   ssh -t <host> 'sudo -v && cd / && sudo -u basetool podman exec -i db-backend sh -c "psql -X -U \$POSTGRES_USER -d \$POSTGRES_DB -p 15432 -v owner=basetool_backend -f -" < /tmp/db-owner-migration.sql'
   ```

   and Keycloak, on `db-keycloak` with `-p 15433 -v owner=basetool_keycloak`. Each prints
   `pending|role|<role>|missing`, one `pending|<kind>|<object>|<owner>` line per object, then
   `summary|pending=<n>|foreign=0` and `password|role|<role>|unset: …`. A `foreign|…` line is an
   object of a third role: stop and find out why it exists before going on.
4. **Hand the databases over:** the same two commands with `-v mode=apply` added. Each prints
   `changed|role|<role>|missing`, a `changed|…` line per object and `summary|changed=<n>|foreign=0`
   with the `<n>` of step 3, in one transaction (`lock_timeout` 10 s: on a timeout nothing changed,
   run it again). The running release keeps working, because the superuser reaches every object
   whoever owns it.
5. **Set each role's password**, interactively, so it reaches neither the shell history nor the
   server log; generate it with `openssl rand -base64 32` and keep it in the password manager:

   ```sh
   ssh -t <host> 'cd / && sudo -u basetool podman exec -it db-backend sh -c "psql -X -U \$POSTGRES_USER -d \$POSTGRES_DB -p 15432 -c \"SET pg_stat_statements.track_utility = off\" -c \"\\password basetool_backend\""'
   ```

   and the same on `db-keycloak` (`-p 15433`, `\password basetool_keycloak`). One command per role:
   it asks for the sudo password, then twice for the role's, and nothing else is typed into psql.
   The `SET` runs in the same session and keeps even the password's hash out of `pg_stat_statements`.
6. **Report again** (step 3): `summary|pending=0|foreign=0` and no `password|` line, for both.
7. **Name the logins in `/etc/basetool/basetool.env`** (keep it LF, owner `deploy`):
   `BACKEND_DB_USER=basetool_backend`, `BACKEND_DB_PASSWORD=<step 5>`,
   `KEYCLOAK_DB_USER=basetool_keycloak`, `KEYCLOAK_DB_PASSWORD=<step 5>`.
8. **Deploy:** first do steps 3–6 of [Backend runtime login and migration
   step](#backend-runtime-login-and-migration-step) on a host that lacks the runtime role — the
   release requires its variables as well, and one deploy applies both. Then promote the release,
   or — when it was promoted before and the ticks were refused —
   `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`. Expect
   `env.d: db-backend.env differs from the one it replaced` (and `db-keycloak`, `backend`,
   `keycloak`): both databases restart once in the window. It ends with `deploy successful`.
9. **Verify:**
   - `python scripts/check-conformance.py --ssh greluc@<host> --sudo --only database-logins-unprivileged`
     passes and names `backend as basetool_backend_app; keycloak as basetool_keycloak`;
   - the backend logs `The backend's database login is not a superuser.`, and
     `basetool_database_login_superuser` reads `0` (`DatabaseLoginSuperuser` silent);
   - step 3 once more reports `summary|pending=0|foreign=0` for both databases, which also catches an
     object the previous release created between steps 4 and 8.

**Rollback.** Point a login back at the superuser: set `KEYCLOAK_DB_USER` / `KEYCLOAK_DB_PASSWORD`
to the `KC_POSTGRES_*` pair, or for the backend `BACKEND_DB_USER` / `BACKEND_DB_PASSWORD` (the
migration step) and `BACKEND_DB_APP_USER` / `BACKEND_DB_APP_PASSWORD` (the serving backend) to the
values of `POSTGRES_USER` / `POSTGRES_PASSWORD`, and run
`cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply`. The objects stay with the owner
role, which the superuser does not need; `DatabaseLoginSuperuser` fires until the login points at
an ordinary role again. Promoting the previous release works too: it ignores the new variables.

### Backend runtime login and migration step

The serving backend logs in to `db-backend` as `BACKEND_DB_APP_USER`, a runtime role that owns
nothing: it reads and writes rows and sequences of the owner role's objects, and default privileges
extend that to every object a later migration creates (REQ-DATA-051, ADR-0429). It may not create,
alter, truncate or drop anything, and it only validates the schema at startup — a schema that misses
a migration of its release stops it with `the backend-migrate step must run first`.

Flyway runs in `backend-migrate`: the backend image with the argument `migrate`, logged in as the
owner role of `BACKEND_DB_USER`. The unit is a `Type=oneshot` that `backend.container` `Requires=`,
so **every start of the backend runs it first** — a deploy, the runtime-health heal, a reboot, the
testing reset — and the start of the backend fails when a migration fails. `deploy.sh` pins it to the
backend's digest and never starts or stops it on its own; a failed run reads
`health gate: the migration step backend-migrate failed, so the backend never started` and rolls
the release back. Its log is the container's journal (`sudo journalctl CONTAINER_NAME=backend-migrate
-n 50`, in Loki `{app="backend-migrate-stdout"}`), where the line `The failed migration's hint: …` says what to do when the
migration has a hint; its start timeout is 600 s.

| `basetool.env` | Read by | Notes |
|---|---|---|
| `BACKEND_DB_APP_USER`, `BACKEND_DB_APP_PASSWORD` | backend (`SPRING_DATASOURCE_*`), `db-backend` (`DB_APP_*`) | required; the suggested name is `basetool_backend_app` |

`db-backend` uses the pair only in `docker/postgres/initdb/30-backend-runtime-role.sql`, which on an
empty data directory creates the role, sets its password and grants it `CONNECT`, `USAGE` on
`public` and the default privileges. On a **fresh host** that is all. An unset variable refuses the
deploy exactly like the owner roles' variables above, stopping nothing.

**Existing hosts — once, testing host first, then production.** The owner roles of [Service
database logins](#service-database-logins) come first; on a host without them, do its steps 1–7,
then these steps 3–6, then the one deploy. Steps 1, 2, 4, 5, 6 and 7 are writes and need the
owner's per-action approval; steps 3 and 8 only read. The SQL comes from the release tag and goes
onto the host as in [Shell conventions](#shell-conventions-used-below).

1. **The host scripts.** The release changes `scripts/deploy.sh` and `scripts/lib/container-runtime.sh`,
   so [the host scripts comparison](#before-a-promotion-the-host-scripts) shows them and the role's
   `deploy,scripts` tags run from the tag first.
2. **A fresh backup**, as in step 2 of *Service database logins*.
3. **Dry run**, read-only:

   ```sh
   git show <tag>:scripts/db-runtime-role.sql | ssh <host> 'cat > /tmp/db-runtime-role.sql'
   ssh -t <host> 'sudo -v && cd / && sudo -u basetool podman exec -i db-backend sh -c "psql -X -U \$POSTGRES_USER -d \$POSTGRES_DB -p 15432 -v owner=basetool_backend -v app=basetool_backend_app -f -" < /tmp/db-runtime-role.sql'
   ```

   It prints `pending|role|basetool_backend_app|missing`, the database's `CONNECT`, the schema's
   `USAGE`, one `pending|<kind>|<object>|<privileges>` line per table, view, sequence and routine,
   the three `default privileges` lines, then `summary|pending=<n>|foreign=0` and
   `password|role|basetool_backend_app|unset: …`. A `foreign|…` line is an object the runtime role
   owns or an indirect membership in the owner role: stop and find out why before going on.
4. **Grant:** the same command with `-v mode=apply`. It prints a `changed|…` line per item and
   `summary|changed=<n>|foreign=0` with the `<n>` of step 3, in one transaction (`lock_timeout`
   10 s). The running release keeps working; it does not use the role yet.
5. **Set the role's password** interactively, with the command of step 5 of *Service database logins*
   and `basetool_backend_app` as the role.
6. **Name the login in `/etc/basetool/basetool.env`:** `BACKEND_DB_APP_USER=basetool_backend_app`,
   `BACKEND_DB_APP_PASSWORD=<step 5>`.
7. **Deploy:** promote the release, or — when it was promoted before step 6 and the ticks were
   refused — `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`. Expect `env.d:
   db-backend.env differs` and `env.d: backend.env differs`, and the new unit among
   `quadlet units: … installed/updated`; `db-backend` restarts once in the window. It ends with
   `deploy successful`.
8. **Verify:**
   - step 3 reports `summary|pending=0|foreign=0` and no `password|` line;
   - the journal of `backend-migrate` ends with `The migration step applied <n> migration(s)`, and
     `systemctl --user status backend-migrate.service` as the service user shows
     `inactive (dead)` with `status=0/SUCCESS`;
   - the backend logs `The schema holds all <n> migrations of this release` and
     `The backend's database login owns nothing of its schema.`, and
     `basetool_database_login_owns_schema` reads `0` (`DatabaseLoginOwnsSchema` silent);
   - `python scripts/check-conformance.py --ssh greluc@<host> --sudo --only database-logins-unprivileged`
     passes and names `backend as basetool_backend_app`.

**Rollback.** Set `BACKEND_DB_APP_USER` / `BACKEND_DB_APP_PASSWORD` to the values of
`BACKEND_DB_USER` / `BACKEND_DB_PASSWORD` and run
`cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply`: the backend then serves as the
owner role again, the step keeps running before it, and `DatabaseLoginOwnsSchema` fires until the
login points at the runtime role again. Promoting the previous release works too: it ignores the new
variables, retires `backend-migrate` and migrates inside the backend as before. The runtime role and
its grants stay; they cost nothing while no login uses them.

### Keycloak provider JAR

Delivered automatically (REQ-OPS-007, ADR-0055, ADR-0213): when `basetool-keycloak-spi:stable`
moves, `deploy.sh` applies the new `keycloak-spi.jar` **as part of the release**, in the same restart
window as the app images the release moves:

1. before anything on the host changes, it extracts the JAR to `/var/lib/basetool/deploy/keycloak-spi-stage.jar`
   — a failure there is a recorded pre-gate failure (`FATAL … step 'extract the keycloak-spi provider
   JAR'`, backoff, `DeployFailed`) with nothing to undo;
2. as the last step before the apply, it compares the staged JAR with the live one. When they are
   byte-identical — the bundle is rebuilt in every release, so its digest moves even when the JAR
   does not — it drops the staged JAR, logs `the release's provider JAR is byte-identical to the
   live one (only its bundle digest moved) — not swapped, keycloak is not restarted for it`, and
   the release goes on without keycloak (`provider JAR: no`). Otherwise it copies the live JAR to
   `/var/lib/basetool/deploy/keycloak-spi-previous.jar` and installs the new one into
   `/opt/basetool/keycloak/providers/`;
3. the release apply stops keycloak together with every other re-defined unit — and, through
   `Requires=`, backend, frontend and ingest — in one `systemctl --user stop`, then starts the stack
   in order: keycloak on the new JAR first, then backend, ingest, frontend, each waited for. Only when
   every stack unit is healthy does it write the marker and log `deploy successful`.

If the gate fails, the previous JAR goes back **with** the previous app digests, config tree and
units, and the stack is applied once more the same way — one rollback, `DeployRolledBack`, backoff.
A JAR-only release is the same apply with only keycloak re-defined. The deploy log of a release
that moves the JAR and the images reads:

```text
keycloak-spi changed → staging ghcr.io/…/basetool-keycloak-spi@sha256:… (applied with this release, one restart, if its JAR differs from the live one)
…
provider JAR swapped in — keycloak restarts on it with this release
release parts: images [backend frontend ingest] · unit definitions [none] · config bundle: no · provider JAR: yes
one restart window: stopping [backend frontend ingest keycloak] and what requires them, then starting the stack in order
applying (timeout 180s)
keycloak-spi provider JAR applied with the release — keycloak and the application stack are healthy on it
deploy successful
```

and a failed gate, for example a keycloak that does not start on the new JAR:

```text
health check failed within 180s — rolling back
health gate: did not come up, in start order: [keycloak backend ingest frontend]
health gate: this release changed: images [backend frontend ingest] · unit definitions [none] · config bundle: no · provider JAR: yes
health gate: KEYCLOAK did not come up, and the provider JAR is the only part of this release that changed keycloak — the JAR is the likely cause; what failed after keycloak requires it
provider JAR restored to the previous one
rolled back to previous digest pin successfully — the previous app digests + provider JAR are live again and the stack is healthy
```

**Blame is weaker than it was, by decision** (ADR-0213). One gate covers the JAR and the images, so
when an **app** unit is the first that fails, the log says keycloak came up on the new JAR and that it
cannot tell a bad image from a bad JAR — a frontend that cannot log in through the new JAR fails the
same way as a broken frontend image. Read `${UPOD} logs --since 10m <unit>` for the unit it names. The
one case it narrows: keycloak itself failing when the JAR is its only change.

**Expected outage:** one keycloak start, then one backend start, then the slower of frontend and
ingest — about two minutes of maintenance page — **for the whole release**. Until ADR-0213 the JAR
was swapped only after the app apply had passed its gate, so a release that moved both paid this
**twice**: v1.12.0 on 2026-09-25 served maintenance-page 5xx from 17:39 to 17:43 UTC, about two
minutes of it the JAR step's. (That step also once logged `deploy successful` at 17:43:17 while
frontend and ingest still had no container — #2072 fixed the wait; ADR-0213 removed the second
restart.) The JAR is Java-21 bytecode for Keycloak's JVM. The Discord realm setup is a one-time step
in [`keycloak/DISCORD_KEYCLOAK_SETUP.md`](keycloak/DISCORD_KEYCLOAK_SETUP.md).

Manual fallback only:

```bash
./gradlew :keycloak-spi:jar                                   # on a build machine
install -o deploy -g deploy -m 0644 keycloak-spi-<version>.jar /opt/basetool/keycloak/providers/keycloak-spi.jar
restorecon -F /opt/basetool/keycloak/providers/keycloak-spi.jar
${UCTL} restart keycloak.service      # ~2 min full outage: restarts backend, frontend, ingest too
${UCTL} start backend.service ingest.service frontend.service   # waits until the outage is over
${UPOD} logs --since 2m keycloak | grep -iE 'error|exception|provider' | head
```

### Keycloak realm shape

The realm lives in `db-keycloak`. On a new realm, or when the testing realm drifts beyond
environment-specific settings, follow [Provision a realm](keycloak/README.md#provision-a-realm).
The release's provisioner manages the clients, scopes, role mappings and token settings
(REQ-OPS-033). Review its plan, including retirements, before applying it.

**Approving a browser extension** (ADR-0303) takes two production writes, each gated: the
provisioner `--apply` after the merge that adds the client to `external-clients.json` with its
`extensionOrigins` / `firefoxExtension` (its Keycloak Web Origins and its 14-day offline idle
timeout; `firefoxExtension` sets `*` on that client, which admits every web page to its sign-in
endpoints — ADR-0303), and the gateway's binding in the host `basetool.env`: for a Chromium build,
`<clientId>=chrome-extension://<id>` (the fixed id from the application) appended comma-separated to
`BASETOOL_EXCHANGE_CORS_EXTENSION_ORIGINS`, and for a Firefox build the client id appended to
`BASETOOL_EXCHANGE_CORS_FIREFOX_CLIENTS`; then `env.d` re-rendered and `ingest.service` restarted. The
gateway refuses an extension origin with another client's token (`403 ORIGIN_NOT_ALLOWED`), so a
missing or wrong binding shows up there.

**The catalogue scope transition** (REQ-CATX-028, ADR-0469) ends at
`BASETOOL_EXCHANGE_SCOPE_TRANSITION_END` in the host `basetool.env` (default
`2027-03-21T00:00:00Z`). The backend and the gateway read the same value; moving the end is a gated
write of that line, then `env.d` re-rendered and both `backend.service` and `ingest.service`
restarted. `ExchangeScopeTransitionEndingInUse` names the clients still relying on it.

**The frontend's client type** (public or confidential, ADR-0001) is changed only by
`--frontend-client public|confidential`; a run without it leaves the type as it is. The switch to
confidential is a two-step owner rollout with no login window — the frontend receives
`KEYCLOAK_FRONTEND_CLIENT_SECRET` first, then the provisioner flips Keycloak with the same value:
[`OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md`](archive/OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md). **Production
is confidential since 2026-09-25** (both steps applied), so every production provisioner run passes
`--frontend-client confidential` with the secret from `basetool.env`, and a release rollback to 1.10.0 or
older needs `--frontend-client public --apply` first — through a new provisioner session.

The backend refuses to start under `prod` without `BASETOOL_BACKEND_EXPECTED_AUDIENCES`, and the
frontend's token carries that audience only once the realm is in shape — so on a host whose realm
was never provisioned, **provision first, then set the variable**.

The ingest gateway likewise refuses to start under `prod` while `BASETOOL_INGEST_PUBLIC_BASE_URL` is blank
(REQ-INGEST-012, `PublicBaseUrlGuard`): it is the DPoP `htu` origin, written exactly as clients sign
it (`https://ingest.profit-base.online`, no trailing slash, no default port). Production has it set
since the extractor's DPoP rollout; a host that runs the `prod` profile without it — a testing host
included — must set it **before** deploying a release that carries the guard, or the gateway stays
down.

It refuses to start under `prod` as well while `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY` is blank or
shorter than 32 characters (REQ-CATX-014, `CatalogPseudonymKeyGuard`): it keys the member pseudonym of
the catalogue access log. Generate it once per host with `openssl rand -hex 32`, put it into the
host `basetool.env`, re-render `env.d` and keep it: a new key starts new pseudonyms, so the
log lines of one member before and after the change no longer match. Every host that runs the
`prod` profile — a testing host included — sets it **before** deploying a release that carries the
guard.

### Pre-cut report for the OFFICER retirement

The release that retires the Keycloak role `OFFICER` (ADR-0300, REQ-SEC-004) is promoted only when
`scripts/officer-cut-report.sql` shows no leadership seat holder without `KRT Member`. The script opens
a read-only session, runs SELECTs only and prints ids and coded words, never a name or an e-mail
address. It goes onto the host and into the container as in [Shell conventions](#shell-conventions-used-below),
so `$POSTGRES_USER` / `$POSTGRES_DB` expand inside the container:

```sh
git show <tag>:scripts/officer-cut-report.sql | ssh <host> 'cat > /tmp/officer-cut-report.sql'
ssh -t <host> 'sudo -v && cd / && sudo -u basetool podman exec -i db-backend sh -c "psql -qAt -U \$POSTGRES_USER -d \$POSTGRES_DB -p 15432 -f -" < /tmp/officer-cut-report.sql; rm -f /tmp/officer-cut-report.sql'
```

Every section prints a `count=` line, then one line per row:

| Section | Meaning | Before the cut |
| --- | --- | --- |
| `seat_without_krt_member` | a seat holder without `KRT Member`; loses reach and member rights at the cut | must be `count=0` |
| `officer_without_seat` | a hand-granted `OFFICER` without a seat; loses officer power at the cut | release note |
| `bank_view_grant_officer` | a special-account `GLOBAL_ROLE OFFICER` view grant the cut deletes | expected rows |
| `bank_approval_limit_officer` | a special-account `GLOBAL_ROLE OFFICER` approval limit the cut deletes | expected rows |
| `notification_rule_role_officer` | a `ROLE OFFICER` rule selector the cut moves to the seat holders | expected rows |

`user_roles` is the role mirror the reconciliation and every login refresh, so run the report after
the daily Keycloak user sync (`UserSyncTask`, 05:00 Europe/Berlin). A blocking row is resolved in Keycloak (grant `KRT Member`) or in the org
chart (vacate the seat); then run the report again. Attach only the `count=` lines to the release PR.

### Deleting the Officer realm role after the OFFICER retirement

The release carries migrations `V318`–`V320`; the realm role `Officer` is deleted afterwards by the
provisioner (ADR-0202 amendment 8), as a separate step that needs @greluc's explicit approval for
this host. Order: the release is live and the report above was clean, then the dry run, then the
apply.

```sh
python3 scripts/provision-keycloak-realm.py --realm basetool --public-origin <origin>            # dry run, writes nothing
python3 scripts/provision-keycloak-realm.py --realm basetool --public-origin <origin> --apply
```

The dry run lists exactly `- realm role 'Officer' deleted with its user mappings (retired with the
OFFICER role, ADR-0300)` and exits `2`; the apply re-plans and fails unless the second plan is
empty. A realm without the role receives no write.

**Rollback.** Re-creating the role restores nothing: the user mappings are gone with it. If the
release is rolled back past the cut, create the role again (`kcadm.sh create roles -r basetool -s
name=Officer`) and grant it to the accounts the report listed under `officer_without_seat` and to
the seat holders; the application mirror (`user_roles`) refreshes at the next login or user sync.

### Narrowing the web login's callbacks

`basetool-frontend` admits exactly `<origin>/login/oauth2/code/keycloak` as its redirect URI and
the bare `<origin>` as its post-logout target — what the frontend sends (ADR-0202 amendment 11,
REQ-SEC-091). The provisioner removes the retired `<origin>/*` from both wherever it finds it. On
production the owner approves this realm write for the host and runs it with the
[OTP realm step](#admin-otp-in-the-access-token-amr) **before promotion**. Both frontend releases
already send the exact login callback and bare post-logout origin. Pass the production flags
(`--frontend-client confidential` with the secret from `basetool.env`, and `--grafana-origin`).

```sh
python3 scripts/provision-keycloak-realm.py --realm basetool --public-origin <origin> ...           # dry run, writes nothing
python3 scripts/provision-keycloak-realm.py --realm basetool --public-origin <origin> ... --apply
```

The dry run lists exactly `- redirect URI <origin>/* withheld (the web login returns to its exact
callback only, ADR-0202 amendment 11)` and `~ attribute post.logout.redirect.uris:
<origin>/*##<origin> -> '<origin>'` for this client and exits `2`; the apply re-plans and fails
unless the second plan is empty. Afterwards a login and a logout on the web app work as before.

**Rollback.** Run the previous release's provisioner with `--apply`, which adds both back, or
re-add `<origin>/*` to the client's *Valid redirect URIs* and *Valid post logout redirect URIs* in
the Admin Console; this release's provisioner removes them again on its next run.

### Roles in the Basetool: keeping Admin in step with Keycloak

The five roles — `Admin`, `KRT Member`, `Bank Employee`, `Bank Management`, `Catalogue Curator` — are assigned in the
Basetool alone (ADR-0355, REQ-SEC-088); neither the login nor the roster sync writes a role. The
realm role `Admin` stays in Keycloak only as the condition of the admin OTP (REQ-SEC-082, ADR-0355
*Amendment 3*); the Basetool never reads it. The backend maps it itself (ADR-0355 *Amendments 5
and 6*): after every role change on the member page it maps or removes it, after the bootstrap
grant it maps it, and after every roster sync it maps it to every admin who lacks it, so nobody maps
it by hand. It works through each account's role mappings with `backend-service`'s `view-users` and
`manage-users`; it never lists the role's holders, which would need `view-realm`, so a mapping made
in the console for someone who is no admin stays until that member's next role change. When
`AdminOtpMarkerOutOfStep` fires, read the backend log for `Admin-OTP marker`, fix the cause
(Keycloak unreachable, `backend-service` lost `view-users` or `manage-users` — the log then says
`Forbidden` —, the realm role `Admin` missing) and press *Jetzt synchronisieren* on the member page;
`basetool_admin_otp_marker_drift` returns to 0 once every admin holds the marker. The alert clears
26 hours after the last failed call. The one-time switch to the role model is recorded in
[`RELEASE_1.23.0_PRODUCTION_RUNBOOK.md`](archive/RELEASE_1.23.0_PRODUCTION_RUNBOOK.md).

#### Admin needs the second factor in the token (ADR-0427)

The backend grants the stored `Admin` only to an access token whose `amr` claim lists `otp`
(REQ-SEC-082). Keycloak writes that claim only once the realm carries the AMR mapper on
`basetool-frontend` and the OTP references of the hardened admin flows, which the provisioner and
hardening run adds ([*Admin OTP in the access token*](#admin-otp-in-the-access-token-amr)).
**The first release carrying ADR-0427 reaches production only after that run.** Promoted before it, every admin keeps their member rights but
loses `Admin` and sees the step-up notice until the run is done; nothing else breaks.

Before promoting, verify that tokens carry the claim:

1. Read-only, on production: the frontend client's mappers list the AMR mapper with the access-token
   claim on —
   `kcadm.sh get clients -r basetool -q clientId=basetool-frontend --fields id`, then
   `kcadm.sh get clients/<id>/protocol-mappers/models -r basetool --fields name,protocolMapper,config`;
   expected: one entry with `"protocolMapper" : "oidc-amr-mapper"` and
   `"access.token.claim" : "true"`.
2. On the testing host, with the release promoted to testing first: sign in as a test admin with the
   OTP. The admin menu is there and no *Mit zweitem Faktor anmelden* notice shows — the backend saw
   `"amr":["otp"]`. A notice after an OTP sign-in means the token lacks the claim: fix the realm
   before promoting.

**After promoting**, sign in on production with the OTP and check the same: admin menu, no notice.
The panel *Admin role withheld for want of a second factor/hour* (Basetool operations dashboard,
`basetool_admin_second_factor_withheld_total`) stays flat while admins sign in with the OTP.
**Rollback:** the change carries no migration, so promoting the previous release restores the old
behaviour; running the realm step is the fix forward.

### Admin OTP in the access token (`amr`)

The realm puts a login's second factor into the access token's `amr` claim (REQ-SEC-082, ADR-0202
*Amendment 12*): the provisioner gives `basetool-frontend` the `amr` mapper, and hardening step 11
marks every OTP Form of `browser-admin-otp` and `post-broker-admin-otp` with the reference `otp`
for the SSO session's maximum lifespan. **Both run on the testing host and on production before the
release whose backend grants Admin only to an access token naming `otp` in `amr`**; without them
that release takes every admin's rights. On a testing host that keeps the seed client, the same
provisioner run with `--seed-client` gives it its hardcoded claim; on one without it the flag
creates the client, so it stays off unless the seed is wanted. Nothing is written without `--apply`, and
on production each `--apply` is a gated write that needs @greluc's yes for that write.

1. **Session and scripts.** Open a kcadm session as `basetool-provisioner` (`manage-clients`,
   `manage-realm`, the `kc-admin-api` default scope):
   [`keycloak/README.md` → *a kcadm session on the production container*](keycloak/README.md#runbook--a-kcadm-session-on-the-production-container),
   steps 1–2. Copy the release's `scripts/provision-keycloak-realm.py`,
   `scripts/harden-keycloak-realm.py` and `scripts/keycloak_kcadm.py` to `/root/kc-amr/` on the
   host, and `scripts/keycloak/session-windows.json` and `scripts/keycloak/external-clients.json` to
   `/root/kc-amr/keycloak/`; keep the directory `0700`.
2. **The provisioner**, dry run, then apply. Production:

   ```bash
   python3 /root/kc-amr/provision-keycloak-realm.py --realm basetool --public-origin https://profit-base.online \
       --grafana-origin https://grafana.profit-base.online --kcadm-command "$KCADM" --frontend-client confidential
   python3 /root/kc-amr/provision-keycloak-realm.py --realm basetool --public-origin https://profit-base.online \
       --grafana-origin https://grafana.profit-base.online --kcadm-command "$KCADM" --frontend-client confidential --apply
   ```

   On the testing host the same two commands carry its own `--public-origin` and its frontend
   client type, and `--seed-client` only where the seed client is kept (the flag creates a missing
   one, with its service-account roles). The dry run plans
   `+ basetool-frontend: mapper 'amr' -> oidc-amr-mapper` (on the testing host also
   `+ basetool-seed: mapper 'amr-hardcoded-otp' -> oidc-hardcoded-claim-mapper amr`) and exits `2`.
   If the realm still has the wildcard, the same plan also [narrows the callbacks](#narrowing-the-web-logins-callbacks):
   it removes `<origin>/*` from the redirect URIs and sets `post.logout.redirect.uris` to the bare
   `<origin>`. One apply covers both. Investigate any other change before applying. The apply
   ends with `Applied. A second run reports no changes.`
3. **Step 11**, dry run, then apply, with a **new** rollback file. `--apply` keeps an existing
   rollback file as it is, and the one from the first step-11 run records no OTP Form configs:

   ```bash
   python3 /root/kc-amr/harden-keycloak-realm.py --realm basetool --kcadm-command "$KCADM" --step 11 \
       --backup-file /root/kc-amr/hardening-amr.before.json
   python3 /root/kc-amr/harden-keycloak-realm.py --realm basetool --kcadm-command "$KCADM" --step 11 \
       --backup-file /root/kc-amr/hardening-amr.before.json --apply
   ```

   On a realm whose step 11 is in place, the dry run plans one line per OTP Form and exits `2`; the
   seconds are the `active` profile's `ssoSessionMaxLifespan`, and the first line names the
   second-factor sub-flow the copy brought along:

   ```text
     + browser flow: the OTP Form in 'browser-admin-otp Browser - Conditional OTP' has no amr reference, wanted otp for 15552000 s
     + browser flow: the OTP Form in 'Admin OTP (browser)' has no amr reference, wanted otp for 15552000 s
     + post-broker flow: the OTP Form in 'Admin OTP (post-broker)' has no amr reference, wanted otp for 15552000 s
   ```

   It may also plan `+ post-broker flow: sub-flow 'Admin OTP (post-broker)' is not the last entry
   of 'post-broker-admin-otp': …` when the first step-11 run left the block tied in priority with
   *Allow access*; the apply gives it a priority of its own.

   **If it prints `identity provider 'discord' not found`**, the post-broker half is skipped, and on
   a realm with a Discord login an admin's Discord sign-in would then prove no second factor. Tell
   the two cases apart with
   `eval "$KCADM get identity-provider/instances -r basetool --fields alias,enabled" </dev/null`:
   `[ ]` is a realm without brokered login, and the skip is right; an entry `discord` or a `403`
   means the session cannot read the provider — give `basetool-provisioner` the `realm-management`
   role `view-identity-providers` and run the dry run again. The apply writes the
   rollback file and ends with `[verify]` and `the selected steps are in shape`; a second dry run
   prints `No changes: the selected steps are in shape.`
4. **Clean up** as in the README's step 4 (`kcadm.config` holds a token), remove the scripts and
   `/root/kc-amr/keycloak/`, and disable or delete `basetool-provisioner`. Keep
   `/root/kc-amr/hardening-amr.before.json` (mode `0600`, no secret in it) until no rollback is
   wanted any more; the rollback below needs it.

**What an admin's token carries afterwards.** `otp` after a login that asked for the code, for the
rest of that SSO session: a later login by cookie and every refresh keep it. The login at which an
admin sets a device up carries none, because the required action completes no OTP Form; signing out
and in again gives the next one. The Admin Console shows no settings for an OTP Form; kcadm reads
them (`get authentication/flows/browser-admin-otp/executions`, then
`get authentication/config/<authenticationConfig>`).

**Rollback.** Step 11's references, with a session and the scripts as in step 1:

```bash
python3 /root/kc-amr/harden-keycloak-realm.py --realm basetool --kcadm-command "$KCADM" \
    --rollback /root/kc-amr/hardening-amr.before.json --apply
```

It removes the configs the run created and puts changed ones back; the bindings stay as they were
before the run. The provisioner deletes no mapper of `basetool-frontend`: remove `amr` in the console
(*Clients → `basetool-frontend` → Client scopes → `basetool-frontend-dedicated` → `amr` → Delete*).
Roll back neither while a release that grants Admin only with `otp` in `amr` is live: that takes
every admin's rights.

### Updating the operational scripts and units

`deploy.sh`, the other scripts and the `basetool-*` units are **not** in the config bundle — a deployer
that replaces itself mid-run is a self-update hazard. They change only through the role, as a
deliberate host change:

```bash
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags deploy,scripts --check --diff
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags deploy,scripts
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags observability   # the two collectors and their timers
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags updates         # dnf-automatic (REQ-OPS-032)
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags epel            # EPEL's branch (REQ-OPS-062)
```

**Host patching** is `dnf-automatic`, set up by the same role: security advisories daily at 07:00
(+ up to 15 minutes), the container runtime excluded, **never a reboot** (ADR-0199). A due reboot
raises `HostRebootRequired`; take it as a maintenance — the stack comes back on its own, because the
units are `WantedBy=default.target` and `basetool` lingers. The runtime (podman, crun, conmon, netavark,
aardvark-dns, containers-common, passt, skopeo) is updated by hand, testing host first:
`dnf upgrade --security podman crun conmon netavark aardvark-dns containers-common passt skopeo`.
Name skopeo every time: no package relation on EL pulls it along with podman (ADR-0199 Amendment 1).

**EPEL serves the host's own minor release** (`REQ-OPS-062`): the role writes
`/etc/yum.repos.d/epel.repo` with `epel-<VERSION_ID>`, so neither the packaged template nor a dnf
variable picks the branch. After a minor upgrade of the host (`dnf upgrade` to a new Rocky release),
run `--tags epel` on that host, testing first, then
`python scripts/check-conformance.py --ssh greluc@<host> --only epel-branch`. The check also names
every package dnf took from a later EPEL branch; fixing the branch does not downgrade it, and
`sudo dnf distro-sync <name>` returns it to the host's branch — a host change like any other.

> [!success] Fixed by #2069 (2026-09-25): four failed `basetool-*` units after a reboot
> Production was rebooted for kernel 6.12.0-211.58.1 on 2026-09-25 at 15:56 UTC; all 18 containers
> were back healthy by 15:59 and `basetool_host_reboot_required` went to 0. But at 15:57:30 the
> **services** `basetool-deploy`, `basetool-backup`, `basetool-restore-drill` and `basetool-container-cleanup` were
> started — their timers' `LastTrigger` did not move — and each failed within a second with
> `FATAL: podman is installed but no lingering user could be found that owns the containers (looked in /var/lib/systemd/linger)`.
> Two causes, both reproduced in a Rocky 10.2 / systemd 257 / podman 5.8.2 container
> (arc42 §7.4b):
>
> - **Why they ran at all:** every `basetool-*.timer` carried `Requires=<its service>`, which starts the
>   service whenever the *timer* starts — at every boot — without the timer elapsing. Nothing was
>   due; not a `Persistent=` catch-up. The timers no longer pull their service in.
> - **Why they failed:** the jobs run in a sandbox (`ProtectHome=read-only`, which covers `/run/user`
>   too). A job started before `user@<basetool uid>.service` mounted `/run/user/<uid>` never sees that
>   mount; one started just after sees it read-only and cannot reach a container until the manager's
>   first one runs (podman: `set sticky bit on: chmod /run/user/<uid>/libpod: read-only file system`).
>   The jobs are now ordered after the manager (`20-service-user.conf`, templated by the role), and
>   `rt_detect` waits, bounded, while that manager is still starting — and quotes podman when it
>   refuses.
>
> What a reboot looks like now is under **Reboot** in [Driving the stack](#driving-the-stack).
> **Starting a timer no longer runs its job.** `systemctl start basetool-backup.timer` arms it for 04:15;
> run a job now with `systemctl start basetool-backup.service`. `basetool-deploy.timer` too: it waits for the
> next five-minute mark of the clock. Reaches a host
> only through the role: `--tags scripts`.

Confirm by content, never by mtime, and before every promotion:
[Before a promotion: the host scripts](#before-a-promotion-the-host-scripts).

---

## The edge

```
client ──► :80/tcp, :443/tcp+udp ──nft redirect──► edge :8080, :8443 tcp+udp (host netns, v4+v6)
                                                    nginx, uid 101 (host 100100), read-only
edge ──mutual TLS 1.3──► 127.0.0.1: frontend 18081 · ingest 11262 · keycloak 18443 · grafana 3000
```

- **The kernel redirect** (ADR-0439, `ansible/roles/basetool_host/templates/basetool-edge.nft.j2`,
  loaded by `basetool-edge-firewall.service`) hands 80 and 443 to the edge's unprivileged ports, for
  traffic from outside (`redirect_inbound`) and from the host itself (`redirect_local`). The edge
  runs in the host's network namespace and sees every client's own address on IPv4 and IPv6; there
  is no front end and no PROXY header. `edge_egress` sends the edge's sockets (host uid 100100)
  through `edge_only`, which admits replies and new connections to the loopback ports above and
  the health port 8081 only, and counts and rejects anything else (`EdgeEgressRefused`). The role
  reads the table back after loading it; `edge-firewall-metrics.py` reports it every minute, with
  whoever listens on a redirect target (`EdgeFirewallNotLoaded`, `EdgeRedirectTargetForeign`).
  Before a merge, `scripts/check-edge-firewall.sh` (in `repo-lint.yml`) renders the template with
  the role's defaults, loads it in a container's kernel and runs the edge image behind it as the
  edge's host uid: HTTP/1.1, 2 and 3 through every redirect, and the refusals of the allow-list.
- **The edge serves** HTTP/1.1 and HTTP/2 over TLS 1.2 and 1.3 on 8443/tcp and HTTP/3 over QUIC on
  8443/udp, announced with `Alt-Svc: h3=":443"; ma=86400` (REQ-SEC-093). The provider's cloud
  firewall must admit 443/udp. `blackbox-edge-h2`, `blackbox-edge-h1-tls12` and
  `blackbox-edge-tls-legacy` watch the protocol matrix, and `edge-deny-probe.yml` checks HTTP/3 and
  the refusal of TLS 1.1 daily from outside.
- **The edge** is native nginx (ADR-0162). Its configuration is `docker/edge/` in the repository:
  `nginx.conf`, `conf.d/*.conf.template` (one per vhost, rendered at start by `render-and-run.sh`
  from `EDGE_HOST_FRONTEND`, `EDGE_HOST_INGEST`, `EDGE_HOST_GRAFANA` — it refuses to start with one
  unset) and `include/`. There is no `api` vhost since #2672: the backend is internal-only, and the
  edge no longer joins `net-proxy-api` (ADR-0268).
- **Changes** are made in the repository and arrive with a promotion; `deploy.sh`'s `reconcile_edge`
  reloads the running edge in place (`docker/edge/reload.sh`: render, `nginx -t`, `nginx -s reload`)
  whenever its on-disk config differs from the last applied snapshot, without a gap. A configuration
  nginx refuses is not loaded and not recreated — the edge keeps serving the one it has, and
  `EdgeConfigNotLoaded` fires after 30 minutes (REQ-OPS-061). Validate
  locally before merging with `scripts/check-edge-nginx.sh` (renders every vhost through
  `render-and-run.sh`, runs `nginx -t`, then starts the edge as production runs it behind an echo
  upstream; CI runs it in `repo-lint.yml`). A change to the edge's unit — its health command or a
  tmpfs — arrives as a recreate, not a reload.
- **The error log is redacted before it is written** (ADR-0426, REQ-OBS-010). `render-and-run.sh`
  starts nginx with its stderr on a FIFO that `error-log-filter.sh` reads through
  `redact-error-log.awk`, so `request:`, `upstream:` and `referrer:` keep their path and read `?***`
  in the journal, in `/var/log/messages` and in Loki alike; nginx stays PID 1. A filter that exits is
  restarted after a second (`edge: the error-log filter exited … - restarting it` on stderr). With no
  filter at all nginx keeps serving but writes no error line, and `healthcheck.sh` reports the
  container unhealthy (`ContainerUnhealthy`); restart the edge (`${UCTL} restart edge.service` —
  a gated production write).
- **Each location admits only the body its service accepts** (REQ-SEC-092): 2m for the frontend's
  pages, 1m for Keycloak, 9m for the ship and blueprint imports, 3m for the refinery import, 65m for
  the P4K import (streamed, not buffered), 4m for Grafana, 2m for ingest, 1m elsewhere. A larger
  body gets the edge's plain `413`. Buffered bodies go to the `/var/cache/nginx` tmpfs (`mode=1777`,
  so uid 101 can write it), never to `/tmp`. A new upload endpoint needs its own location in
  `conf.d/10-frontend.conf.template`.
- **Forwarding headers come from the edge alone** (REQ-SEC-091): `include/proxy-common.conf` sets
  `X-Forwarded-Host`, `-Proto` and `-For` itself and drops a client's `X-Forwarded-Port`, `-Prefix`,
  `-Ssl` and `Forwarded`; no vhost or location may set a `proxy_set_header` of its own, or it loses
  the whole set. The one exception is `include/catalog-public-proxy.conf`, which includes
  `upstream-ingest.conf` and, beside it, empties `Authorization`, `DPoP`, `Cookie` and
  `Accept-Language`; `check-edge-nginx.sh` admits exactly those four.
- **The public catalogue route** (`/catalog/v1/public/` on the ingest vhost,
  `include/catalog-public.conf`, REQ-SEC-023) admits `GET` and `HEAD` only (`403` otherwise), cuts
  the query string before the gateway and answers every other path below `/catalog/` with the
  edge's own `404`. Version pages (`…/<domain>/v/<version>/<page>`) are cached for one hour, keyed
  on host and path, in the `/var/cache/nginx-catalog` tmpfs (128m, `max_size=96m`; the edge's
  memory limit is 352M to hold it). Only `200` and `410` are kept, a `404` never; the gateway's
  `Cache-Control`, `Expires`, `X-Accel-Expires` and `Set-Cookie` are ignored and `Set-Cookie` is not
  passed on. A stale page stands in for an unreachable gateway (`error`, `timeout`, `502`, `504`)
  never for its `503` or `404`: once the route or the exchange is switched off, a page leaves the
  edge at the latest when its hour runs out (`${UCTL} restart edge.service` empties the cache at
  once — a gated production write).
  `X-Cache-Status` names `HIT`, `MISS` or `STALE`. The entry point `…/<domain>` is never cached. The
  cache is lost with the container; nothing needs to purge it, because a version's pages never
  change.
- **Compression happens at the edge only.** `nginx.conf` strips `Accept-Encoding` towards the
  upstreams and gzips on the way out: HTML plus the `gzip_types` list (CSS, both JavaScript
  labels, JSON, problem+json, the manifest, SVG, plain text), `gzip_vary on`, from 1 KB. The event
  streams are deliberately not in the list, because gzip would buffer them. Until 2026-09-23 the
  list was missing and only HTML left the edge compressed; `check-edge-nginx.sh` now asserts it.
- **Nothing on the edge reaches the backend**, and that is asserted rather than assumed
  (ADR-0268, REQ-OBS-012). The `api` vhost, its generated admission map and the `net-proxy-api`
  network were removed in #2672; `edge-deny-probe.yml` now checks every day, from a GitHub runner,
  that `api.profit-base.online` carries no address record, that `11261` and `11271` refuse a
  connection on the public address, and that no live edge hostname answers `/api/v1/**`. The
  `blackbox-api-absent` / `blackbox-api-absent-aaaa` jobs and `PublicApiHostResolvesAgain` carry
  the DNS half continuously, one job per record type.

  The DNS record is deleted at the provider (rollout step 2 of #2672), and both are green. Two stale
  certificate directories stay on the `edge-certs` volume — `api.<domain>` and the older
  `keycloak.<domain>` — renewed by nothing, because `acme` writes only what `ACME_HOSTS` names
  (arc42 §11.8).

### Moving a host from haproxy to the host-network edge

The first release carrying ADR-0439 removes haproxy, moves the edge into the host network and needs
every leaf of the [internal TLS table](#internal-tls-per-service-certificates-from-a-private-ca),
the new ones included. Do it on testing first, then on production, each in a maintenance window:
from the role's `edge` tag until the new edge starts, 80 and 443 are refused. Every step on a host
is a host write; on production each needs the owner's approval.

Before the window, nothing on the host changes:

1. Mint the host's material on the workstation with every option of the table, into a fresh
   directory and from a CA of its own per host.
2. Admit 443/udp in the provider's cloud firewall; nothing answers it before the redirect.
3. Compare [the host scripts](#before-a-promotion-the-host-scripts) as for every promotion.

In the window:

4. Stop the timer and wait for a running deploy: `systemctl stop basetool-deploy.timer`, then
   `flock /run/lock/basetool-deploy.lock true`.
5. Keep restorable copies of `/etc/basetool/secrets/tls/`, `/etc/basetool/basetool.env` and
   `/etc/basetool/monitoring/secrets/prometheus-web.yml` with their modes and ACLs, then install the
   new files with the owners, modes and ACLs of the table. Delete from `basetool.env` the variables
   nothing reads any more (`RETIRED_ENV` in `scripts/check-conformance.py`).
6. Run the role from a checkout of the tag, everything but the redirect:
   `bash controller.sh playbook "$CONTROLLER_DIGEST" --limit <host> --tags deploy,scripts,observability,firewall --check --diff`,
   then without `--check`. Alloy and node_exporter speak TLS from here on, so their pushes and
   scrapes fail until step 9; expect the alerts that follow.
7. Promote: `promote-testing.yml -f version=sha-…` for testing, or
   `promote.yml -f version=… -f host_scripts_installed=true` for production. The stopped timer
   keeps the host on its running release.
8. Run the `edge` tag the same way (`--tags edge --check --diff`, then without `--check`). It loads
   the redirect, closes 80 and 443 in firewalld and removes haproxy; 80 and 443 are refused from here.
9. `systemctl start basetool-deploy.service` applies the release and starts the edge in the host
   network, then `systemctl start basetool-deploy.timer`.
10. Put the release's TLS half in front of `prometheus-web.yml` and restart Prometheus
    ([`monitoring/README.md` → *Rebuilding*, step 1](../monitoring/README.md#rebuilding-the-monitoring-plane-on-a-new-host));
    until then Grafana and Tempo cannot reach Prometheus.

The host is through when:

- `scripts/check-conformance.py --ssh <host> --sudo` is green, `client-address-visible`,
  `edge-host-network`, `edge-firewall`, `internal-ca-key-absent`, `internal-tls-file-modes` and
  `prometheus-web-tls` included;
- from outside, `curl --http1.1`, `--http2` and `--http3-only` against the public names answer, a
  `openssl s_client -tls1_2` handshake succeeds and `-tls1_1` fails (`edge-deny-probe.yml` on
  production);
- a member can sign in and work, and Grafana signs in through Keycloak;
- every Prometheus target is up and `EdgeFirewallNotLoaded`, `EdgeEgressRefused`,
  `EdgeRedirectTargetForeign`, `EdgeClientProtocolRefused` and `EdgeLegacyTlsAccepted` stay quiet.

**Rollback:** restore the three copies of step 5, run
`systemctl disable --now basetool-edge-firewall.service` and `nft delete table inet basetool_edge`
(the previous role knows neither), run the role from a checkout of the previous tag, which
reinstalls haproxy, opens 80 and 443 and returns fail2ban to firewalld, and promote the previous
release.

### The edge verifies Grafana

The edge reaches Grafana on `127.0.0.1:3000` over TLS 1.3 and verifies Grafana's leaf `grafana.crt` against `ca.crt` and the name `grafana`, like every other upstream (REQ-OBS-008, ADR-0439). Grafana requires no client certificate; its OAuth login stays the access control. A verification error in the edge log and the maintenance `503` on Grafana's public host point at a Grafana leaf that is not from the current CA or lacks `DNS:grafana`:

```bash
openssl verify -CAfile /etc/basetool/secrets/tls/ca.crt /etc/basetool/secrets/tls/grafana.crt
openssl x509 -in /etc/basetool/secrets/tls/grafana.crt -noout -enddate -ext subjectAltName
```

Grafana's leaf is re-minted with every other leaf ([rotation](#internal-keystore-and-certificate-rotation)). The [cutover record](archive/deployment-tls-network-cutovers.md#the-edge-verifies-grafana) preserves the original pinned enablement.

### Maintenance page

`include/maintenance.conf` turns an upstream 502/503/504 into a `503` with `Retry-After: 60` — the
branded `maintenance.html` (auto-refreshes every 10 s) or, for an `Accept: application/json` caller,
RFC 7807 `maintenance.json`. The static files are `docker/maintenance/static/`, mounted into the
edge. It covers every vhost, including `/auth`: during a restart there is nothing to log in to.

### Edge rate limiting

`include/limits.conf` applies, on every vhost, **50 r/s with burst 150** (`nodelay`) and at most
**500 concurrent connections** per client, keyed by `$krt_limit_key` from `conf.d/00-maps.conf` —
the full IPv4 address or the IPv6 `/64` (REQ-SEC-023). Two locations of the frontend vhost count in
a zone of their own instead (ADR-0256): the static asset trees `/js/`, `/css/`, `/fonts/`,
`/images/` and `/logos/` (**200 r/s, burst 600**) and the token endpoint (**20 r/s, burst 10**).
The public catalogue route on the ingest vhost counts in the general zone **and** in
`krt_catalog_perip` (**2 r/s, burst 60**); its 429 is an `application/problem+json` document with
code `RATE_LIMITED`, `Retry-After: 1` and `Cache-Control: no-store`.
Rejections are **429**, never 503, or the maintenance intercept would answer a flood. Rejections
land in the edge log at `warn`; a sustained flood raises `EdgeRateLimitSpike`, which leaves the
public catalogue route out: that route's anonymous clients are expected to reach its limits.

A 429 on a hashed static asset in a member's browser console almost always means the browser cache
is off (DevTools *Disable cache*): with it on, an `immutable` asset is requested once per release.
The edge log shows it as the same hashed URL answered `200` again and again by one client.

The limiter is only as good as the client address: it keys on the peer address the edge sees in the
host's network namespace, so anything that put a proxy in front of the edge again would collapse it
onto one bucket. `check-conformance.py`'s `client-address-visible` is the check. To exercise the limit (a load test — decide deliberately):

```bash
for i in $(seq 1 300); do curl -s -o /dev/null -w '%{http_code}\n' https://profit-base.online/ & done | sort | uniq -c
# expect 200s and 429s, no 503
```

### Public certificates and ACME renewal

The `acme` container (lego, `docker/acme/publish-loop.sh`) runs every 12 hours: it renews the one
multi-SAN certificate for `ACME_HOSTS` (HTTP-01 through the edge's webroot) once it is within 30
days of expiry, and publishes it into the `edge-certs` volume for each host, readable by the edge's
uid (REQ-OPS-026). The certificate key is ECDSA P-384 (`--key-type EC384`). It needs `ACME_EMAIL`
and `ACME_HOSTS` in `basetool.env`; with `ACME_HOSTS` empty it idles. The certificate names exactly `ACME_HOSTS` (`LEGO_FORCE_CERT_DOMAINS` in the unit's
environment): after a host is removed from the list, the next deploy re-renders `acme.env`, restarts
`acme`, and its first pass issues a certificate without that name, whatever the remaining validity.
Remove a name from `ACME_HOSTS` **before** its DNS record — a name without an address record fails
the whole order. A release that changes `docker/acme/` restarts `acme` as well: its shell reads the
loop only when the container starts, so `deploy.sh` re-defines the unit whenever the delivered tree
differs from the live one, and again when a rollback puts the previous tree back. The edge cannot be
signalled by `acme`; `deploy.sh` fingerprints the served certificates through the edge every tick
and recreates it when they change, so a renewal is live within one tick. `AcmeRenewalFailing` and
`CertificateExpiringSoon` watch both halves.

```bash
${UPOD} logs --since 24h acme                     # the last renewal pass
${UCTL} restart acme.service                      # run a pass now
echo | openssl s_client -connect profit-base.online:443 -servername profit-base.online 2>/dev/null \
  | openssl x509 -noout -enddate                   # what the edge is serving right now
```

Let's Encrypt allows five duplicate certificates per week for one SAN set; do not re-issue
casually. `edge-certs` and `edge-acme-state` exist only in `basetool`'s volume store and in the backup.

### Keycloak Admin Console via SSH tunnel

The console, `https://profit-base.online/auth/admin`, is on the public vhost but locked to the host
itself: `location ^~ /auth/admin` in `docker/edge/conf.d/10-frontend.conf.template` allows only
`127.0.0.1` and `::1` (`docker/edge/include/admin-allow.conf`), then `deny all`.
`location ^~ /auth/realms/master` includes the same list, because the console signs in through the
`master` realm and nothing else uses it (ADR-0424). The edge runs in the host's network namespace,
so a connection that originates on the host arrives from loopback, and the kernel accepts a loopback
source only from a process already on the host. `EDGE_ADMIN_ALLOW` can add literal addresses, never
a prefix.

```bash
ssh -N -L 443:127.0.0.1:443 greluc@<production host>
```

**The local port must be 443**: Keycloak is hostname-strict and emits portless URLs, so any other
port ends in redirect loops and `Invalid parameter: redirect_uri`. If the host's sshd restricts
forwarding with `PermitOpen`, `127.0.0.1:443` has to be in it. Then map the name to the tunnel —
preferably in a throwaway browser profile, because since ADR-0166 the console shares its name with
the whole app:

```bash
chrome --host-resolver-rules="MAP profit-base.online 127.0.0.1:443" --user-data-dir=/tmp/kc-admin "https://profit-base.online/auth/admin"
```

A `127.0.0.1 profit-base.online` hosts entry works too, and sends the entire web app through the
tunnel while it is in place. A **403** means the allow-list and the arrival address disagree — read
the edge log for `access forbidden by rule, client: …`. The console still requires Keycloak's own
admin login; the lock-down keeps the login form off the internet. `edge-deny-probe.yml` checks
daily that the console and the `master` realm answer 403/404 from outside.

---

## Internal TLS: per-service certificates from a private CA

The backend, frontend, ingest and Keycloak each present a separate leaf from `/etc/basetool/secrets/tls/<service>.p12`; PostgreSQL, Redis and the clients that reach them use PEM leaves beside them. Every leaf serves both ends of mutual TLS 1.3 (REQ-SEC-093). Their shared `truststore.p12` and `ca.crt` contain the CA certificate. The Keycloak Discord precheck uses the same truststore, and every monitoring process and the edge mount `ca.crt` themselves; the edge presents its own leaf `edge.{crt,key}` to every upstream it proxies. The CA exists only while a mint runs on the owner's workstation: its key lives on the mint container's tmpfs and is destroyed at the end of the run, so no host and no disk ever holds it (REQ-SEC-070, ADR-0211, ADR-0439). Production and testing have separate CAs. `check-conformance.py --sudo --only internal-ca-key-absent` proves on a host that no private key under `/etc/basetool` belongs to a CA certificate there.

| File in `/etc/basetool/secrets/tls/` | Mint option | Owner, group, mode | Read by |
|---|---|---|---|
| `backend.p12`, `frontend.p12`, `ingest.p12` | `--service <name>=dns:<name>,dns:localhost,ip:127.0.0.1` | `root:110000 0640`, ACL `u:basetool:r` | the application (gid 10001) |
| `keycloak.p12` | `--service keycloak=dns:keycloak,dns:localhost,ip:127.0.0.1` | `root:root 0640`, ACL `u:100999:r`, `u:basetool:r` | Keycloak (uid 1000) |
| `truststore.p12`, `ca.crt` | written by every run | `root:root 0644` | every internal server and client |
| `db-backend.key`, `db-keycloak.key` | `--pem-service db-backend=dns:db-backend,dns:localhost,ip:127.0.0.1`, the same for `db-keycloak` | `basetool:100069 0640` | PostgreSQL (gid 70) |
| `redis-session.key`, `redis-shared.key` | `--pem-service redis-session=dns:redis-session,dns:localhost,ip:127.0.0.1`, the same for `redis-shared` | `basetool:100998 0640` | Redis (gid 999) |
| `db-backend-app.key` | `--pem-client db-backend-app=<BACKEND_DB_APP_USER>` | `basetool:110000 0640` | backend |
| `db-backend-owner.key` | `--pem-client db-backend-owner=<BACKEND_DB_USER>` | `basetool:110000 0640` | backend-migrate |
| `db-keycloak-owner.key` | `--pem-client db-keycloak-owner=<KEYCLOAK_DB_USER>` | `basetool:basetool 0640` | Keycloak (gid 0) |
| `db-monitoring.key` | `--pem-client db-monitoring=<PG_EXPORTER_USER>` | `basetool:165533 0640` | both PostgreSQL exporters (gid 65534) |
| `redis-exporter.key` | `--pem-service redis-exporter=dns:redis-session-exporter,dns:redis-shared-exporter,dns:localhost,ip:127.0.0.1` | `basetool:158999 0640` | both Redis exporters (gid 59000) |
| `postgres-exporter.key` | `--pem-service postgres-exporter=dns:postgres-exporter-backend,dns:postgres-exporter-keycloak,dns:localhost,ip:127.0.0.1` | `basetool:165533 0640` | both PostgreSQL exporters' scrape port (gid 65534) |
| `prometheus.key`, `alertmanager.key` | `--pem-service prometheus=dns:prometheus,dns:localhost,ip:127.0.0.1`, the same for `alertmanager` | `basetool:165533 0640` | Prometheus, Alertmanager (gid 65534) |
| `loki.key`, `tempo.key` | `--pem-service loki=dns:loki,dns:localhost,ip:127.0.0.1`, the same for `tempo` | `basetool:110000 0640` | Loki, Tempo (gid 10001) |
| `grafana.key`, `blackbox-exporter.key` | `--pem-service grafana=dns:grafana,dns:localhost,ip:127.0.0.1`, the same for `blackbox-exporter` | `basetool:basetool 0640` | Grafana (gid 0), blackbox (uid 0) |
| `alloy.key` | `--pem-service alloy=dns:alloy,dns:localhost,ip:127.0.0.1` | `basetool:alloy 0640` | the host's Alloy (bound to `/etc/tls` by the role's drop-in) |
| `node-exporter.key` | `--pem-service node-exporter=dns:node-exporter,dns:localhost,ip:127.0.0.1` | `basetool:prometheus 0640` | the host's node_exporter |
| `podman-exporter.key` | `--pem-service podman-exporter=dns:podman-exporter,dns:localhost,ip:127.0.0.1` | `basetool:basetool 0640` | the podman exporter (a user unit of `basetool`) |
| `edge.key` | `--pem-service edge=dns:edge` | `basetool:100100 0640` | the edge (gid 101), as the client certificate to its upstreams |
| `<name>.crt` beside each key | written with its key | `root:root 0644` | the key's holder |

A `--pem-client` leaf carries the database role as its common name, because PostgreSQL's `clientcert=verify-full` requires the two to match; take the role names from the host's `basetool.env`. A PEM key belongs to `basetool`, which is root inside the containers: PostgreSQL and the exporters' `lib/pq` accept a group-readable key only from root or the reader itself, and a file of host root appears inside as `nobody`. The group ids are the translated ids for the default subuid base 100000 (`container id + base − 1`, see [the uid arithmetic](../ansible/README.md#the-uid-arithmetic)); `podman unshare cat /proc/self/uid_map` shows the host's own base. The conformance check `internal-tls-file-modes` fails on a key that others can read or that `basetool` does not own.

## Internal keystore and certificate rotation

Schedule a maintenance window. Keep a restorable copy of the active leaves, truststore and PEM anchors, including their permissions and ACLs. The [table above](#internal-tls-per-service-certificates-from-a-private-ca) lists every file and its ownership. The [mint wrapper](../scripts/workstation/mint-internal-tls-local.sh) runs on the owner's workstation only, needs Docker and Git Bash, requires a fresh output directory and reads `TLS_STORE_PASSWORD` from its environment. Use the store passwords configured for the consumers without printing them. Copying the material to a host, installing it, restarting and rolling back are host writes: each needs the owner's per-action approval.

1. **Mint every leaf and a new CA together, on the workstation.** Never on a host: the role installs no mint tool and removes an old copy. In a fresh directory outside every repository, run `bash scripts/workstation/mint-internal-tls-local.sh --out <dir>` with every row of the table above: four `--service`, sixteen `--pem-service` and four `--pem-client` options. It mints in the JDK build image `docker/app/Dockerfile` pins, without a network, and keeps the CA key on a tmpfs that disappears with the container. Mint production and testing in separate runs, each with its host's role names, so each host gets its own CA. Keep the new CA-only truststore and `ca.crt` for the final switch. Verify each leaf's subject alternative names, expiry and chain before copying it to the host's staging directory, and delete the local directory once every file is installed.
2. **Trust both CAs before serving any new leaf.** On a service-user-owned working copy, import the old public CA into the new truststore under a separate alias with `keytool -importcert`, and concatenate the old and the new CA certificate into one PEM bundle. Install the dual truststore at the application and Keycloak mount source, and the bundle as `ca.crt`. Apply the table's ownership, read ACLs and SELinux contexts (`restorecon -RF`). A single-file bind mount keeps the inode it started with, so every holder needs a restart: PostgreSQL, Redis, the four services, then the monitoring containers (Prometheus, Alertmanager, Loki, Tempo, Grafana, blackbox and the PostgreSQL and Redis exporters), the `basetool` user unit `prometheus-podman-exporter.service`, the host's `alloy.service` and `prometheus-node-exporter.service`, and the edge, all still on their old leaves, so every server and client loads both anchors. Verify health and `up == 0` in Prometheus ([`monitoring/README.md`](../monitoring/README.md#querying-prometheus-on-the-host)) before replacing a leaf.
3. **Switch the leaves.** Install each new keystore and PEM pair at its existing mount source with the table's ownership, mode and ACL, and restart its holder: the databases and Redis first, then backend, frontend, ingest, Keycloak, the monitoring containers, the three host-side exporters named in step 2 and the edge. Each container healthcheck presents the holder's new leaf and verifies its server, so `podman healthcheck run <service>` must pass. Check each served application leaf against the new CA alone with `openssl s_client -connect <ip>:<port> -servername <service> -verify_hostname <service> -CAfile <new-ca.crt> -verify_return_error </dev/null` from the rootless network namespace: it prints `Verify return code: 0 (ok)` before the server ends the handshake for want of a client certificate. The backend, frontend, ingest and Keycloak listen on 11261, 18081, 11262 and 18443 respectively. Verify all four, the OIDC discovery endpoint, the exporter probes and the absence of fresh PKIX, hostname and certificate-refusal lines in the journal.
4. **Remove the old trust.** Install the new CA-only truststore and `ca.crt`. Restart every holder of step 2 again. Repeat the checks, run the certificate-expiry collector and verify its metrics. Discard temporary private material according to the host's backup and secret handling.
5. **Rollback.** While both CAs are trusted, restore the saved leaves and restart their holders. After narrowing, first reinstall both anchors and restart every server and client. Only then restore the leaves and their ACLs. Check the original CA and health before narrowing back to it. A release rollback into the shared-keystore era also needs the [release-specific prerequisites](archive/deployment-tls-network-cutovers.md#step-4--drop-the-old-certificate).

The archived [September TLS cutover](archive/deployment-tls-network-cutovers.md#internal-tls-per-service-certificates-from-a-private-ca) records production's switch to per-service leaves, the obsolete precheck truststore and the shared-keystore rollback procedure.

- <a id="step-0--tooling-on-the-host"></a>[Step 0 — tooling on the host](archive/deployment-tls-network-cutovers.md#step-0--tooling-on-the-host)
- <a id="step-1--check-the-names-independent-of-everything-else"></a>[Step 1 — check the names (independent of everything else)](archive/deployment-tls-network-cutovers.md#step-1--check-the-names-independent-of-everything-else)
- <a id="step-2--mint-the-material-and-widen-every-trust-anchor"></a>[Step 2 — mint the material and widen every trust anchor](archive/deployment-tls-network-cutovers.md#step-2--mint-the-material-and-widen-every-trust-anchor)
- <a id="step-2f--the-keycloak-spi-prechecks-truststore"></a>[Step 2f — the Keycloak SPI precheck's truststore](archive/deployment-tls-network-cutovers.md#step-2f--the-keycloak-spi-prechecks-truststore)
- <a id="step-3--serve-the-new-certificates"></a>[Step 3 — serve the new certificates](archive/deployment-tls-network-cutovers.md#step-3--serve-the-new-certificates)
- <a id="step-4--drop-the-old-certificate"></a>[Step 4 — drop the old certificate](archive/deployment-tls-network-cutovers.md#step-4--drop-the-old-certificate)
- <a id="one-time-cleanup-the-hand-built-precheck-truststore"></a>[One-time cleanup: the hand-built precheck truststore](archive/deployment-tls-network-cutovers.md#one-time-cleanup-the-hand-built-precheck-truststore)

## Signature verification (cosign)

Every artifact the host is about to run is cosign-verified on the host before it is pulled,
extracted or applied (REQ-OPS-015, ADR-0075) — the host half of the supply-chain seam whose CI half
is `promote.yml`. The host re-resolves `:stable` on every tick, so without this a `:stable` moved
out-of-band would be pulled unverified.

```
verifying image signatures (cosign keyless)
  backend: signature OK
  frontend: signature OK
  ingest: signature OK
  config: signature OK
  keycloak-spi: signature OK
```

- Identity `^https://github\.com/krt-profit/basetool/\.github/workflows/release-images\.yml@refs/(heads/main|tags/v[0-9]+\.[0-9]+\.[0-9]+)$`,
  issuer `https://token.actions.githubusercontent.com` — the same as `promote.yml`. A
  `workflow_dispatch` build off a feature branch is not trusted. **Anchored since 2026-09-22**: the
  earlier unanchored `…@refs/(heads/main|tags/v.+)` also matched `refs/heads/main-x` or
  `refs/tags/vfoo`. A host running a `deploy.sh` from before that date still verifies with the old
  regexp — `deploy.sh` reaches the host only through the Ansible role (`--tags scripts`), not through
  the promoted bundle.
- **Fail-closed**, with three attempts and doubling delay first (`BASETOOL_COSIGN_VERIFY_ATTEMPTS`,
  `BASETOOL_COSIGN_VERIFY_DELAY`), so a registry blip is not a security alarm; the abort quotes cosign's
  own error and records `DeployFailed`.
- **Break-glass**, only for a Sigstore outage that blocks every deploy, logged on every skip:
  `cd / && sudo -u deploy BASETOOL_COSIGN_VERIFY=false /opt/basetool/scripts/deploy.sh --force`.
- `BASETOOL_COSIGN_REPO`, `BASETOOL_COSIGN_IDENTITY_REGEXP`, `BASETOOL_COSIGN_OIDC_ISSUER` override the identity
  for a fork; `deploy.sh --help` lists every variable.

**The host cosign** is installed by the role (`15-cosign.yml`) from the upstream release, verified
against the sha256 pinned in `ansible/roles/basetool_host/defaults/main.yml`
(`basetool_host_cosign_version`, currently v3.1.6) — it is in no Rocky or EPEL repository. It is
the same release the CI signs and verifies with (`COSIGN_RELEASE`, see
[`dependency-pins.md`](dependency-pins.md)), and must never be an older major: cosign 2.x cannot
verify 3.x signatures, and the fail-closed gate would stop every deploy. To upgrade: change the CI
pins, the version and the checksum in `defaults/main.yml` in one reviewed commit, then
`bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags cosign`, then
`cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --check-only` as the proof.

---

## Token rotation

The GHCR pull token has to be a **classic** PAT: GitHub Packages does not accept fine-grained
tokens. Scope `read:packages` only, 90-day expiry, authorised for the organisation's SSO if
enforced. Its scope is account-wide, which the short expiry compensates for. The release workflows'
`basetool-release` App key (ADR-0201) is a separate CI secret and unrelated.

If the token expires, record the date in the sidecar: `deploy.sh` publishes it every tick as
`basetool_ghcr_token_expiry_timestamp`, and `GhcrPullTokenExpiring` (under 14 days) /
`GhcrPullTokenExpired` fire from it. No sidecar, no metric, no alert — deleting the sidecar removes
the metric on the next tick.

```bash
# 1. Create the new classic PAT in GitHub.
# 2. Install it without putting it in shell history or the process list.
read -rs TOKEN
printf '%s\n' "${TOKEN}" | install -m 0600 -o deploy -g deploy /dev/stdin /etc/basetool/deploy/ghcr-pull-token.new
unset TOKEN
mv /etc/basetool/deploy/ghcr-pull-token.new /etc/basetool/deploy/ghcr-pull-token
echo '2026-12-21' | install -m 0640 -o deploy -g deploy /dev/stdin /etc/basetool/deploy/ghcr-pull-token.expiry   # only if it expires
# 3. Prove it before revoking the old one.
cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --check-only && tail -n 20 /var/log/basetool/deploy.log
# 4. Revoke the old token in GitHub.
```

---

## Weekly container cleanup

`basetool-container-cleanup.timer` (Saturday 02:00 UTC) runs
[`scripts/container-cleanup.sh`](../scripts/container-cleanup.sh) as `deploy` through the runtime
seam: stopped containers older than 24 h, the superseded digest names of an image ([below](#superseded-image-names)),
unused images older than 14 days (outliving the deploy rollback anchor), unused networks older than
24 h. Each age is overridable with `BASETOOL_CLEANUP_*` (`--help`). While `install-only.hold` exists it
removes nothing and stamps no success, because no container uses the installed release's images and
networks yet (REQ-OPS-075); `--dry-run` still prints the plan.

**Two steps the Docker job had are gone, deliberately (ADR-0194).** `podman builder prune` is only an
alias for `image prune`. And **`podman volume prune` is never run**: unlike Docker's, it removes every
volume not currently attached — `edge-certs` and `edge-acme-state` included whenever the stack is
down. The anonymous-volume leak Docker's prune used to absorb is fixed at its source (`rt_rm_force`
removes a container with its anonymous volume). Never run `podman volume prune` by
hand on this host either. Everything under `/etc/basetool`, `/var/lib/basetool` and `/var/log/basetool` is bind-mounted and out of every prune's reach.

```bash
cd / && sudo -u deploy /opt/basetool/scripts/container-cleanup.sh --dry-run   # the plan and current usage
systemctl start basetool-container-cleanup.service && tail -f /var/log/basetool/container-cleanup.log
```

`ContainerCleanupStaleOrMissing` fires when the last success is over eight days old.

### Superseded image names

The stateful and monitoring images are pinned to an **index** digest. Upstream re-publishes an
index — new attestations, another platform added — without touching the linux/amd64 image, so a pin
bump can name a new index whose image is already in the store. Podman then adds the new
`repo@sha256:` name to that image instead of creating one, and keeps the old name beside it.
The podman exporter reports every name of an image as its own `podman_image_*` series with the
repository and the tag `<none>`, so two digest names of one repository are two identical series,
and every scrape logs `error gathering metrics: 3 error(s) occurred … was collected before with the
same name and label values` (#3518: redis `d8642290c6a4` after the pin moved from index
`71885d8c…` to `7958cfbb…`, both carrying the amd64 manifest `41ed50f5…`).

So a successful deploy and the weekly cleanup drop every digest name an image carries beyond one
per repository (`rt_drop_superseded_digest_names`, REQ-OPS-064). The name kept is the one whose
digest an installed unit's `Image=` pins, else the first podman lists, which is the most recently
added. Nothing is pulled or removed: a unit that still names the dropped digest — a rollback —
resolves to the same image through the digests the image records.

The exporter re-reads the image list on the untag event and stops reporting the dropped name
(ADR-0403). By hand on a host, after `podman image list --no-trunc --format '{{.ID}} {{.Names}}'`
showed the pair, as the operator:

```bash
cd / && sudo -u basetool XDG_RUNTIME_DIR=/run/user/$(id -u basetool) podman image untag <image id> <superseded repo@sha256:…>
```

---

## Open follow-up: decommission the retired Docker host

The old Ubuntu host was shut down after the cutover on 2026-09-22, with its `basetool-deploy.timer`
**disabled** so that bringing it back cannot pull anything promoted since. Until the owner decides
to delete it, [`PODMAN_CUTOVER_RUNBOOK.md` §2](archive/PODMAN_CUTOVER_RUNBOOK.md) is the way back:
shut the new host down, bring the old one up on the configuration it has, revert DNS — losing any
writes made on the new host since. Once it is deleted, that section stops applying and this entry
goes.

---

## Troubleshooting

| Symptom | Where to look | Common cause |
|---|---|---|
| Timer fires, nothing updates | `/var/log/basetool/deploy.log`, Loki `{app="ops-deploy"}` | `:stable` not promoted yet; or the target is in its backoff window (`in backoff window` in the log) |
| `login to ghcr.io failed` / `cannot resolve …:stable` | the same log | expired or revoked token, or `deploy` cannot read it — see [Token rotation](#token-rotation) |
| `SECURITY: cosign signature verification failed` | the same log, it quotes cosign | Sigstore/GHCR outage (it retried three times), or a genuinely untrusted digest — treat as a supply-chain incident until disproved |
| `no lingering user could be found` / `cannot chdir to /root` | the command's own output | run from `/`; `basetool` must linger (`ls /var/lib/systemd/linger`) |
| `no lingering user …; it never became visible to this process` | the job's log | the unit started before `basetool`'s manager and its sandbox cannot see `/run/user/<uid>`: the `20-service-user.conf` drop-in is missing — `systemctl show basetool-backup.service -p After` must name `user@<uid>.service`; re-run the role, `--tags scripts` |
| `no lingering user …; podman said: … /run/user/<uid>/libpod: read-only file system` | the job's log | `basetool`'s manager is up but no container of its has run since boot, so there is no podman pause process for the sandboxed job to join; start the stack (`systemctl --user start` as `basetool`) and run the job again |
| Health check fails, rollback | `${UPOD} ps`, `${UPOD} logs <svc>`, `${UCTL} status <svc>.service` | a broken release — inspect the rolled-back container's logs |
| Container never starts, `statfs …: no such file or directory` | `${UCTL} status <svc>.service` | a missing bind-mount source — see [Secrets and host-only files](#secrets-and-host-only-files) |
| keycloak cannot read `/run/secrets/keystore.p12` | `${UPOD} logs keycloak`, `getfacl -p /etc/basetool/secrets/tls/keycloak.p12` | check the read ACL for Keycloak’s translated uid and the backup helper against [Secrets and host-only files](#secrets-and-host-only-files) |
| backend/frontend/ingest die on the OIDC issuer (`Connect timed out`, `did not match`) | `${UPOD} logs backend` | missing public-name alias drop-in (ADR-0196), or `BASETOOL_KEYCLOAK_HOSTNAME` without its `/auth` path (ADR-0167) |
| every request logged from one address | `journalctl CONTAINER_NAME=edge --since -10m` | something answers in the edge's place or proxies to it: `ss -tlnup '( sport = :8080 or sport = :8443 )'` must show the edge alone; `EdgeRedirectTargetForeign` fires when it does not — see [The edge](#the-edge) |
| nothing answers on 80/443 | `nft list table inet basetool_edge`, `systemctl status basetool-edge-firewall.service`, `firewall-cmd --list-all` | the redirect is not loaded (`EdgeFirewallNotLoaded`), firewalld lost its `ct status dnat accept`, the edge is down, or the provider's cloud firewall — probe from a third machine |
| HTTP/3 unavailable while HTTP/1.1 and 2 work | `curl --http3-only -sv https://profit-base.online/` from outside, `ss -ulnp 'sport = :8443'` | the cloud firewall drops 443/udp, or the redirect lacks 443/udp — `edge-deny-probe.yml` fails on it |
| Stack comes back after a manual stop | `drift:` lines in the deploy log | the drift check (REQ-OPS-013); stop the timer first |
| `health drift: … did NOT restore health (attempt #N)`, with `health drift: did not come up, in start order: […]`; `DeployHealthRestartFailing` fires | `{app="ops-deploy"} \|~ "health drift"`, `${UCTL} status <first unit named>.service`, `${UPOD} logs --since 10m <first unit named>` | a runtime fault on the deployed release, not a release problem — nothing was rolled back. The heal stopped the unhealthy service(s) and what requires them once, then started the stack in order; the **first** unit named did not come up and the rest require it. Fix the cause, then `sudo -u deploy /opt/basetool/scripts/deploy.sh --force` to skip the heal backoff — or `${UCTL} start <units named>`, which joins anything still queued and restarts nothing. Do not `restart` backend or keycloak to "help": it takes what requires them down again (ADR-0083, amended 2026-09-25). *(Before 2026-09-25 the heal was a `restart` per service and could log `health drift resolved` while frontend and ingest had no container yet.)* |
| `drift: […] unhealthy on the target image — not part of this re-apply` and `stack-health heartbeat NOT stamped` | the deploy log | a tick found a missing container **and** an unhealthy one; the re-apply brought the missing one back and deliberately left the unhealthy one to the next tick's targeted heal (ADR-0083). Nothing to do unless the next tick's heal fails |
| `health check failed … on a re-apply of the deployed release — not rolling back` (or a `FATAL … step '…' failed` after `re-applying`), then `recorded re-apply failure #N`; `DeployHealthRestartFailing` fires, `DeployRolledBack` does not | the `drift:` and `health gate: did not come up, in start order: […]` lines, `${UPOD} logs --since 10m <first unit named>`, `${UCTL} status <that unit>.service` | the running stack drifted from the deployed release (a missing container, a wrong image) and putting that same release back did not bring it up. Nothing was rolled back and the anchors still name the release before it — correct, since the target *is* the deployed release (ADR-0083, amended 2026-09-25). Treat it as a runtime fault: read the unit's log, fix the cause, then `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply` to re-apply it now (or `--force`, which skips the backoff the same way). The automatic retry backs off 300 s, doubling, capped at 1 h — the heal's durations, from `reapply-failed.digests` (since 2026-09-26; 600 s doubling to 6 h from `failed.digests` before). If the deployed release itself is at fault, roll back by promotion (`promote.yml -f version=…`) |
| `FATAL: --reapply: no deployed release on this host`, `… cannot be combined with --tag`, or `… the host disagrees about what is deployed` | the command's output | `--reapply` was refused before anything was contacted or changed, and nothing was recorded. No marker: the host has never finished a deploy — run a normal one. `--tag`: drop one of the two. Disagreement: `current-digest-pin.yml` and `last-deployed.digests` name different app digests — find out which is running (`${UPOD} ps`, the drop-ins), then deploy that release with `--tag` |
| `--install-only has run on this host and no release has been applied since` at every tick, or as a `FATAL` of `deploy.sh --force` or `--tag`; `DeployHeartbeatStale` fires | the deploy log, `install-only.hold` in `/var/lib/basetool/deploy/` | a restore was not finished: the timer waits by design, and no `deploy.sh` run but `--reapply` starts the release. **A reboot does start the services**, and once step 6 of the restore has begun, accounts deleted since the snapshot are then online again. Check with `${UCTL} is-active frontend.service ingest.service backend.service keycloak.service`; if one runs, stop them at once: `${UCTL} stop frontend.service ingest.service backend.service keycloak.service`. Finish the restore ([`backup.md`](backup.md#restoring-disaster-recovery)), then `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply`. **To give the restore up**, follow [`backup.md` → *Giving the restore up*](backup.md#giving-the-restore-up): `--reapply` alone is right only while step 6 has not begun. After it, the accounts deleted since the snapshot are back and have to be deleted again before the frontend starts, and the restore's files hold secrets and personal data |
| `FATAL: --install-only: […] not stopped` | the units it names | nothing was changed; `${UCTL} stop` them and run it again |
| `FATAL: --install-only: the … set is not shown to be one release` | the images it names | nothing was installed; wait for a running promotion to end, or name a finished release with `--tag`, and run it again |
| `HOST SCRIPTS: [deploy.sh …] on this host are not the ones this release was built with`; `DeployFailed` fires | the deploy log, `{app="ops-deploy"} \|~ "host scripts:"` | the host's `deploy.sh`, `lib/` or `render-env-d.py` is older (or newer) than the release's — nothing was changed and no backoff recorded; run the role from the release's tag ([Before a promotion](#before-a-promotion-the-host-scripts)), and the next tick applies it. An `--install-only` or a `--reapply` during a restore raises no alert: repeat it with `--force` and leave the scripts alone |
| `host scripts: WARN … differs`; `HostScriptDrift` or `HostScriptsCheckStale` fires | the same log, `basetool_host_scripts_drift` | a script the role installs is not the deployed release's, or the host's `deploy.sh` has no such check — run the role from the release's tag, but not during a restore, before `install-only.hold` exists either ([`backup.md`](backup.md#restoring-disaster-recovery), step 5) |
| `CARVE-OUT: postgres/Keycloak image pin changed` or `CARVE-OUT: the Keycloak line of … changed` | the deploy log, `config-blocked.marker` | a gated upgrade — see [Stateful-infra upgrades](#stateful-infra-upgrades) |
| `PRE-FLIGHT: the keycloak unit runs …/basetool-keycloak, but … is not resolvable` | the deploy log; as `deploy`, `skopeo inspect --no-tags docker://ghcr.io/krt-profit/basetool-keycloak:stable` | the target has no Keycloak image the host can read — an unfinished promotion, or the token lacks read access to the package. One failed lookup only logs `… is not resolvable — waiting for it`; when it lasts for `BASETOOL_MIXED_RELEASE_GRACE` (900 s), the run fails and `DeployFailed` fires. That ends by itself once a tick resolves the image again and finds the deployed release in place; see [Moving Keycloak onto the project's image](#moving-keycloak-onto-the-projects-image) |
| `health gate: did not come up, in start order: […]` with `provider JAR: yes` in the `this release changed:` line; `DeployRolledBack` fires | the `health gate:` lines of the deploy log, `${UPOD} logs --since 10m <first unit named>`, `${UCTL} status keycloak.service backend.service frontend.service ingest.service` | one release moved the JAR (and possibly images), and the whole of it — pin, config, units, JAR — was rolled back together (ADR-0213); the target backs off. `KEYCLOAK did not come up … the JAR is the likely cause` narrows it to the JAR, `KEYCLOAK did not come up on its new image` to the Keycloak image; `keycloak is up on the new provider JAR; the first unit that did not come up is …` cannot tell a bad image from a bad JAR — read that unit's log. If it then says `rollback ALSO failed — did not come up: […]`, something outside the release is wrong — `${UCTL} start backend.service ingest.service frontend.service` waits for them without restarting anything. *(Before 2026-09-25 the JAR had its own post-gate step, logging `keycloak did not become healthy with the new provider JAR` and `DeployFailed`.)* See [Keycloak provider JAR](#keycloak-provider-jar) |
| `FATAL: deploy aborted before the health gate — step 'extract the keycloak-spi provider JAR' failed`; `DeployFailed` fires | the deploy log; `skopeo inspect docker://ghcr.io/<owner>/basetool-keycloak-spi:stable` as `deploy` | the promoted provider-JAR image could not be read or carries no `/providers/keycloak-spi.jar`; nothing on the host was changed and the target backs off. Until 2026-09-25 this failed after the gate and recorded nothing |
| Deploy stuck on a config apply: `PRE-FLIGHT: … is not owned or not writable by deploy`, or `FATAL: deploy aborted before the health gate — step 'mirror …' failed (exit 23)` after an `rsync: … mkstemp … Permission denied (13)`; `DeployFailed` fires, then `target failed Nx; in backoff window` | the deploy log, `find /opt/basetool/{docker,keycloak-theme,monitoring,quadlet} ! -user deploy` | a release-owned subtree (here `docker/acme`, 2026-09-25) was created or copied as root. Fix the owner — `chown -R deploy:deploy /opt/basetool/docker` (or the subtree named), or the role with `--tags directories` — then `sudo -u deploy /opt/basetool/scripts/deploy.sh --force` to skip the backoff. If the log also says **INCONSISTENT**, the restore failed too: the same fix, then `--force`; `config-previous/` was kept |
| `PRE-FLIGHT: required mount source missing: <path> (<unit>)`; `DeployFailed` fires, then `target failed Nx; in backoff window` | the deploy log, `ls -ld <path>` | a new or changed unit of the release mounts a host path the host does not have (a new service's data directory, an ACL file); nothing was changed. Create it with the owner and mode the unit needs ([Secrets and host-only files](#secrets-and-host-only-files)), then `sudo -u deploy /opt/basetool/scripts/deploy.sh --force` |
| `health gate: the retired unit(s) […] could not be stopped — their unit files are kept`; `DeployRolledBack` fires | `${UCTL} status <unit>.service`, `${UPOD} ps --filter label=PODMAN_SYSTEMD_UNIT=<unit>.service` | the release retires a unit whose `stop` failed (a stop job cancelled or timed out). Its file was kept so its container is not left running unmanaged, nothing of the release was started, and the release was rolled back. Find out why the unit does not stop and stop it (`${UCTL} stop <unit>.service`), then `--force` |
| A promoted unit change is ignored | `ls ~basetool/.config/containers/systemd/` | a hand-placed unit of the same name shadows the delivered one |
| Monitoring config changes never load | the deploy log (`BASETOOL_MONITORING_ENABLED != 'true'`) | set `BASETOOL_MONITORING_ENABLED=true` in `basetool.env`; `MonitoringReconcileDisabled` fires meanwhile |
| Users get no answer at all during a deploy, not even the maintenance page | the deploy log's `the edge is re-defined` line, `journalctl CONTAINER_NAME=edge --since -10m` | the edge restarting — about two to three seconds when the release re-defines it (REQ-OPS-061); a longer gap is an edge that did not come back, which fails the release with `[edge]` named. The applications' restart window never stops the edge |

---

## Why this design

- **Pull, not push.** The host accepts no connection from GitHub. A compromised workflow or a stolen
  `GITHUB_TOKEN` cannot run code on it; the token on the host can only read what was published.
- **Digest pin between resolution and apply.** `:stable` is resolved once per tick and written as
  per-service drop-ins; a tag flip mid-deploy is picked up on the next tick, never half-applied,
  and a hand-started unit runs the pinned digest too.
- **Verify before apply.** The host verifies every digest itself; `promote.yml`'s verify alone would
  leave a window between "verified at promotion" and "re-resolved on the host".
- **Health gate with auto-rollback.** `Notify=healthy` makes a unit's start the health check; the
  deployer keeps the previous pin, units and config tree and restores all three together.
- **Config rides the image channel.** One read-only credential delivers images, units, edge and
  monitoring configuration alike, content-addressed and signed; the config digest is part of the
  idempotence marker, so a config-only change is never skipped.
- **Rootless, with one narrow bridge.** The workload runs as an unprivileged user with no privileged
  group; the deployer reaches it through two named sudo commands instead of a root-equivalent
  socket, and every container runs read-only, capability-less and, for the stateful ones, as its
  own uid (ADR-0189, ADR-0190).
- **Provisioning stays out of the delivery path.** The role builds and changes the host on an
  operator's decision; it never ships a release, so the pull-only property cannot erode by
  convenience (ADR-0188).
- **No image holds a secret.** `.gitignore`, `.dockerignore`, the bundle's COPY allowlist, a CI
  assertion and `deploy.sh`'s own check keep keys, `basetool.env` and realm exports out of every artifact.

### Operational source and drift contracts

The role installs the scripts, focused `scripts/lib/deploy-*.sh` modules and the shared literal
`env_file.py` parser. Host environment files support single-line `KEY=value` assignments, optional
`export` plus whitespace, one matching quote layer, last-key-wins duplicates and CRLF. Values are
literal: dollar/hash characters and backslashes are not expanded; multiline values, escapes and
inline-comment interpretation are outside this grammar. The two configuration renderers and shell
`read_env` use this same parser and preserve restrictive output modes.

`scripts/host-companions.json` inventories operational units/timers, drop-ins, logrotate and tmpfiles
with their installed target/mode. The release's `host-scripts.sha256` includes these as `host/etc/...`;
normal script entries still use `sha256sum -c` from the scripts directory. Companion drift is reported
by the existing bounded file/kind metrics and alerts. Generated ordering-file comments and numeric
service uid are normalized; effective ordering must match. Drift checks never reconcile a host.
