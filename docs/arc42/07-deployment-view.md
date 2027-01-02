# 7. Deployment view

> **This section describes production as it has run since the Podman cutover of 2026-09-22.** The
> Docker-era shape and the migration itself are history, recorded in the archived
> [`PODMAN_MIGRATION_PLAN.md`](../archive/PODMAN_MIGRATION_PLAN.md) and
> [`PODMAN_CUTOVER_RUNBOOK.md`](../archive/PODMAN_CUTOVER_RUNBOOK.md).

## 7.1 One host, three privilege levels

Production is a single Rocky Linux 10.3 host with SELinux enforcing, rootless Podman 6 and systemd.
There is no cluster, no orchestrator and no standby — a deliberate consequence of the
one-maintainer constraint (§2). Two other machines exist around it: a **testing host** built by the
same role and fed by its own `:testing` channel (`REQ-OPS-022`), and the **retired Docker host**,
shut down on cutover day but not yet decommissioned (§7.7). Addresses are deliberately not recorded here.

The host is provisioned by the Ansible role in [`ansible/`](../../ansible/README.md) (ADR-0188):
packages (EPEL fixed to the host's own minor release, `REQ-OPS-062`), the accounts below and the
subuid range, directory ownership, SELinux contexts,
a `containers.conf` drop-in, the CIS level-1 scan, firewalld and fail2ban, the edge's nftables redirect and egress limit, the host half of the
monitoring plane, and unattended **security** updates (`dnf-automatic`, the container runtime
excluded, never rebooting — `REQ-OPS-032`, since 2026-09-22). It provisions and never delivers — nothing it does ships a unit, an image or a
configuration bundle.

| Runs as | What | Why at that level |
| --- | --- | --- |
| **system services** (system systemd) | `basetool-edge-firewall` (the `inet basetool_edge` nftables table: the `:80`/`:443` redirect and the edge's egress limit, ADR-0439), `node-exporter`, `alloy`; the `basetool-cert-expiry` and `basetool-container-metrics` collectors as `root`, `basetool-edge-firewall-metrics` as `deploy` with `CAP_NET_ADMIN` alone | They need the kernel's packet filter or host-level access — journal, `/var/log`, the cgroup tree, `/run/systemd/private` |
| **`deploy`** (unprivileged) | `deploy.sh`, `backup.sh`, `restore-drill.sh`, `container-cleanup.sh` | Runs the automation; can read `basetool.env` and the registry token, cannot administer the host |
| **`basetool`** (unprivileged, lingering enabled) | **Every container**, as rootless Podman Quadlet units under its *user* systemd instance, plus `prometheus-podman-exporter` as a user unit | A container escape lands on an account that owns nothing but the containers |
| **`greluc`** (the operator's login) | Every SSH session and every Ansible run; root only through `sudo` with its password, reads without one | The only account sshd admits — `root` never logs in over SSH (`REQ-OPS-052`, ADR-0308) |

**The host follows the RHEL/FHS layout.** The release the deployer rewrites lives in
`/opt/basetool`, host configuration and secrets in `/etc/basetool` (the deploy account's tokens in
`/etc/basetool/deploy`), data in `/var/lib/basetool` (the deploy account's state in
`/var/lib/basetool/deploy`), logs in `/var/log/basetool` and the restic cache in
`/var/cache/basetool`. Separating configuration from the release is what keeps the host `basetool.env`
out of every config-tree swap ([`docs/deployment.md`](../deployment.md)). SELinux follows the same
split (`ADR-0319`): everything a container bind-mounts is `container_file_t`, the scripts `bin_t`, the
deploy account's credentials and state `etc_t` / `var_lib_t`, and the host-script logs stay `var_log_t`
so logrotate can rotate them — do not "fix" `/var/log/basetool` to a single label. The move from the
former single tree was a one-time migration (the tag `v1.20.2` still carries its tools); this section
describes the host as it is now.

**The uid translation is the fact that surprises everyone.** A rootless container's uid *N* appears
on the host as `subuid_base + N − 1`. With a base of 100000 that makes nginx's 101 → `100100`,
Grafana's 472 → `100471`, Redis's 999 → `100998`, Postgres's 70 → `100069`, and nobody-style 65534
→ `165533`. Every file a container must read has to be owned by the *translated* uid, and a file
copied in as the host's uid 101 is owned by an unrelated account as far as the container is
concerned. This is why volume data is restored with `podman unshare tar`, which extracts *inside*
the user namespace ([`docs/backup.md`](../backup.md)) — and why both the destination directory
**and the source archive** have to be readable in there.

## 7.2 Containers are systemd units

Bank exports use the backend's writable JVM temporary filesystem for private request-lived
snapshots and completed PDF files. They are removed after response completion or failure and
are not backup artifacts; the storage, transaction and capacity contracts are canonical in
[REQ-BANK-014/015](../specs/bank.md) and
[ADR-0368](../adr/0368-bank-export-snapshots-and-rendering-have-separate-lifetimes.md).

Quadlet `.container`, `.network` and `.volume` files — twenty-one containers, nineteen networks and
three volumes, plus one `env.d` template per container — are generated from the compose files by
[`scripts/generate-quadlet.py`](../../scripts/generate-quadlet.py), committed under
[`quadlet/`](../../quadlet/), kept honest by the `quadlet-drift` CI job — a Dependabot compose bump
regenerates them on its own branch (ADR-0215) — and shipped in the config bundle; `systemd` renders them into services. The generator refuses to emit anything it cannot
translate faithfully rather than quietly dropping it — an unrecognised compose key or a service with
no recorded disposition is an error, not a warning. The compose files stay the source, and the local
and test stacks still run on them.

Consequences worth stating:

- **`systemctl --user` is the operator interface for containers**, and a container's state is a
  unit state. `node_systemd_unit_state` therefore covers the application, which it could not under
  Docker.
- **Every container runs on a read-only root filesystem with every capability dropped**, `acme`
  alone getting `CHOWN` back (ADR-0190, `REQ-OPS-014`). The stateful ones — both PostgreSQL
  instances and Redis — start as their own uid instead of as root that steps down, so they need no
  capability back (ADR-0189).
- **Named volumes are pinned** (`VolumeName=edge-certs`), so a volume seeded by hand is *adopted*
  rather than shadowed by a `systemd-` prefixed twin.
- **A container is stopped with its own grace.** Compose's `stop_grace_period` becomes two keys:
  `StopTimeout=` (what Quadlet's `podman rm -f` waits before `SIGKILL`) and `TimeoutStopSec=` fifteen
  seconds longer (what systemd waits for podman). Until 2026-09-22 only the second was generated,
  and podman killed every container after its 10 s default — the JVMs mid-shutdown, Loki and Tempo
  mid-drain, PostgreSQL mid-checkpoint.
- **The config tree is mounted read-only.** Every bind mount from `/opt/basetool` — what the deployer
  rewrites on each release — carries `:ro`, and the generator refuses one that does not (`REQ-OPS-014`).
- **The data networks have no egress.** `net-db-*` and `net-redis-*` are `Internal=true` in the
  units, so the two databases and the two Redis instances, which sit on nothing else, cannot reach the internet
  (ADR-0162, extended 2026-09-22). Compose keeps them non-internal for the local `-dev` twins, which
  publish their ports there. *Applied on production on 2026-09-25 (the networks recreated, a
  ~2.5-minute maintenance); the testing host still runs the old, non-internal networks.*
- **The session store is a Redis of its own.** `redis-session` holds Spring Session,
  short-lived order money drafts and opened confirmations. Only the frontend and the exporter
  join `net-redis-session`. The shared exchange and ingest keys and the pub/sub channels live
  in `redis-shared` on the three other `net-redis-*` networks, so the
  internet-facing gateway has no route to a session (REQ-SEC-089, ADR-0388).
- **Each Redis ACL is rendered, not written.** `/etc/basetool/redis/session-users.acl` and
  `/etc/basetool/redis/shared-users.acl` come from `scripts/redis-session-users.acl.tmpl` and
  `scripts/redis-shared-users.acl.tmpl` through `render-redis-acl.py` (installed by the role), one
  user per service and SHA-256 hashes only, and are applied live with `ACL LOAD` (REQ-SEC-068,
  ADR-0207).
  The backend writes the `exchange:*` family (the client registry mirror) and ingest may only read
  it (ADR-0221); the mirror is written only once `APP_EXCHANGE_MIRROR_ENABLED=true`, which must
  wait until the rendered ACL carries that grant. *On production both since the go-live of
  2026-09-28: the ACL rendered with the `exchange:*` grants, the mirror on, and ingest serving
  `/exchange/v1/**` as the internet-facing exchange endpoint.*
  The backend alone reads and writes the `traderoute:*` family, the route jobs every replica shares
  (REQ-TRADE-039, ADR-0473); until the rendered ACL grants it, route jobs answer `503`.
  `redis-session`'s unit carries `--notify-keyspace-events Egx`, and both units an unauthenticated
  `PING` health probe, so neither depends on which ACL users exist.
- **Each service mounts its own keystore and an internal truststore** — `/run/secrets/keystore.p12`
  from `BASETOOL_<SERVICE>_KEYSTORE_HOST_PATH`, `/run/secrets/internal-truststore.p12` from
  `BASETOOL_INTERNAL_TRUSTSTORE_HOST_PATH` (REQ-SEC-070, ADR-0211); keycloak's is read by its
  Discord precheck (REQ-SEC-022). The generator bakes all five to
  `/etc/basetool/secrets/tls/`, which the owner mints on the workstation with
  `scripts/workstation/mint-internal-tls-local.sh` (the CA key on a tmpfs, never on a host; ADR-0439); the release before that baked them
  to the shared `/etc/basetool/secrets/keystore.p12`. `deploy.sh` refuses a release whose units mount any
  PKCS#12 the host lacks. The shared keystore stays on the host as the rollback of that release;
  no unit of it mounts the file — the REQ-OPS-022 JVM-truststore mount moved to the CA-only
  `/etc/basetool/secrets/tls/truststore.p12` as well. Production minted the material on 2026-09-25 (rollout step 2); the
  flip (#2036) reached it with v1.12.0 the same day (step 3), and step 4 left the CA as the only
  anchor.
- **Hand-installed drop-ins live beside the generated units.** `deploy.sh` never touches a
  `<unit>.container.d/` under `/etc/containers/systemd/users/<uid>/`, so what the operator puts there
  survives every release — and is in no bundle and no backup. Keycloak needs none: its Discord
  precheck trusts the backend through the internal truststore the generated unit mounts
  (REQ-SEC-022, ADR-0051 amendment), not through a drop-in, because a lost drop-in fails that guard
  open with no outage to notice it by.
- **Keycloak finishes bootstrap before opening its ports.** Dependent services still wait for
  the management probe to confirm `/health/ready` (REQ-OPS-007).
- **A restart travels along `Requires=`.** `backend` requires `db-backend`, `backend-migrate` and
  `keycloak`, `frontend` requires `backend`, `keycloak` and `redis-session`, `ingest` requires
  `backend` and `redis-shared` — so restarting keycloak restarts the whole app (about two minutes,
  measured 2026-09-25), restarting `redis-session` restarts the frontend and restarting
  `redis-shared` the gateway, while login keeps working.
- **The backend's migration step is a one-shot unit.** `backend-migrate` runs the backend image with
  the argument `migrate` as the database's owner role (`restart: "no"` becomes `Type=oneshot` with a
  600-second start timeout and no `RemainAfterExit`). Because `backend` requires it, every start of
  the backend runs Flyway first, and a failed migration fails that start; the deployer pins it to the
  backend's digest and never starts or stops it on its own. The serving backend logs in as a runtime
  role that owns nothing (REQ-DATA-051, ADR-0429).
- **Podman features go through Quadlet keys, not raw arguments** — `RunInit=`, `Ulimit=` and the
  network's `Options=` since 2026-09-22. Only `--cpus` and `--oom-score-adj`, which have no Quadlet
  key, remain `PodmanArgs=`.
- **The edge runs in the host's network namespace** (`Network=host`, ADR-0439), unprivileged as
  uid 101 (host 100100): a kernel redirect hands it `:80` and `:443`, it sees each client's own
  address, and nftables admits its outbound connections to its upstreams' loopback ports only
  (§11.5c).
- **The edge's error log is redacted inside the container** (ADR-0426): nginx stays PID 1 with its
  stderr on a FIFO, and a small filter (`error-log-filter.sh`, `redact-error-log.awk`) masks query
  values before the journal sees a line; the unit's health command (`healthcheck.sh`) checks the
  filter beside the loopback health listener. Buffered request bodies use the second tmpfs,
  `/var/cache/nginx` (`mode=1777`), never `/tmp`. A third, `/var/cache/nginx-catalog` (128m),
  holds the public catalogue's version pages for an hour; it is why the edge's limit is 352M
  ([deployment runbook](../deployment.md#the-edge), REQ-SEC-023).
- **No vhost reaches the backend.** The edge's egress limit admits only the loopback publishes of
  frontend, ingest, Keycloak and Grafana; the backend publishes nothing on the host, so there is no
  route from the edge to its `11261` connector or its `11271` management port (ADR-0268, ADR-0439). The edge's generated admission map went with it (REQ-OPS-042, superseded), and
  the daily `edge-deny-probe.yml` run asserts the absence from a GitHub runner — the name does not
  resolve, both ports refuse a connection on the public address, and no live hostname answers
  `/api/v1/**` (REQ-OBS-012).

## 7.3 What moved out of containers, and what was deleted

The cutover did not carry the observability plane across unchanged. Three components could not keep
working as rootless containers, and two had no reason to exist any more:

| Component | Now | Why |
| --- | --- | --- |
| **node-exporter** | **host service** | Mounts `/run/systemd/private` for its systemd collector, which a rootless container cannot reach — and that collector is exactly the signal this migration gains. It also owns the textfile directory. |
| **alloy** | **host service** | Reads `/var/log` and needs real supplementary groups (`adm`) for `root:adm` files such as `auth.log`. A rootless container's supplementary groups are *namespace* groups, not host groups. |
| **podman-exporter** | **host service** (a *user* unit of the service user) | Has no compose counterpart at all. A system-level one would talk to the root podman and see nothing. Its image list follows podman's image events, which the service user's podman writes to a file, because the system account cannot read the journal (ADR-0403). |
| **cadvisor** | **deleted** | Its rootless-Podman support is closed as not-planned upstream. Its series return from `prometheus-podman-exporter` plus `scripts/cgroup-container-metrics.py`, normalised by the `basetool:container:*` recording rules that dashboards and alerts read. The exporter labels by `id` alone, so the network and start-time rules join `podman_container_info` to recover the container name. |
| **socket-proxy** | **deleted** | It existed only to hand cAdvisor and Alloy a read-only view of the Docker socket. There is no Docker socket. Both services were removed from `docker-compose.monitoring.yml` on 2026-09-22 (OPS-SIMP-02), and the cAdvisor legs of the recording rules with them. |

Becoming host services cost node-exporter and alloy two things the container shape gave them for
free, and both came back on 2026-09-22: a **memory ceiling** (a role-written `20-resources.conf`
drop-in per unit, `MemoryMax` + `GOMEMLIMIT` at the container budgets) and **being watched** — the
cgroup collector now reads their unit cgroups under `system.slice` and publishes them under their old
container names, so the container memory, OOM and pids alerts cover them as before. See
REQ-OBS-014.

Because those names belong to *host* services, the Quadlet units carry
`AddHost=<name>:host-gateway` aliases (`alloy` for the JVMs and Keycloak; `node-exporter`, `alloy`
and `podman-exporter` for Prometheus). The alias lives in the generated unit rather than in
`prometheus.yml`, so the scrape configuration keeps saying *what* it scrapes and the one
runtime-specific fact stays in the one file that is generated per runtime. The same mechanism, as a
role-written drop-in, points the host's **own public names** at `host-gateway` for the containers
that dial them, because a rootless container cannot hairpin to the host's public address
(ADR-0196, §11.5a). Such a hairpin reaches the edge with the host's own public address as its
source. The frontend and the backend need it only while `BASETOOL_KEYCLOAK_BACKCHANNEL_URI` is empty:
set, their Keycloak calls stay on `net-backend-keycloak` (ADR-0318). The ingest gateway, Grafana
and the blackbox exporter keep dialling the public names.

Alloy also changed *how* it reads container logs: it reads the **journal**, keyed on
`__journal_container_name`, instead of the Docker API. A host running a newer config bundle on the
Docker runtime would therefore lose its container-stdout streams — which is why the retired host's
deploy timer is **disabled**, not merely stopped (§7.7).

That path has **two** host-side preconditions, and both are stated rather than inherited, because
neither is a default one can rely on:

- every `.container` carries **`LogDriver=journald`** — Podman's rootless default resolved to
  `k8s-file` on the production host, which writes where Alloy never looks;
- the host has a **persistent journal** (`/var/log/journal`, `Storage=persistent`), and the role
  restarts journald **and flushes it**, because journald moves to persistent storage only on a
  flush — measured 2026-09-22, when four restarts left the directory empty.

Either one missing is silent in the same way: Alloy is `active`, its scrape target is up, and Loki
simply never gains `<svc>-stdout`, `mon-*`, `postgres-*`, `edge` or `ops-cleanup` — while
`log-streams` stays green, because the file-based streams alone keep Loki's ingest rate up. Both
were missing on cutover day; the fix ships with v1.9.2 (§11.6).

## 7.4 The operational timers

The Ansible role installs these timers from [`scripts/`](../../scripts/), plus the
distribution's own `dnf-automatic.timer` with a role drop-in; none rides the config bundle.

| Timer | Schedule | Runs as | Does |
| --- | --- | --- | --- |
| `basetool-deploy` | every 5 min on the clock (:00, :05 …) | `deploy` | Pull, Cosign-verify, reconcile (§6.6) |
| `basetool-backup` | daily 04:15 | `deploy` | The restic backup to the backup store (§6.7) |
| `basetool-restore-drill` | Sunday 05:30 | `deploy` | Restore the latest snapshot into a throwaway Postgres and score eight artifacts |
| `basetool-cert-expiry` | daily 03:40, and at boot | `root` | Write `basetool_certificate_expiry_timestamp_seconds` for the certificate *files* |
| `basetool-ci-metrics` | every 30 min | `deploy` | Export public [policy evidence](../ci-policy-monitor.md) without credentials |
| `basetool-edge-firewall-metrics` | every 60 s | `deploy` | Export edge firewall status |
| `basetool-container-metrics` | every 30 s | `root` | The cgroup textfile collector that replaces part of cAdvisor |
| `basetool-container-cleanup` | Saturday 02:00 UTC | `deploy` | Weekly prune of stopped containers, superseded image names, unused images and networks — never volumes (§7.4a) |
| `dnf-automatic` | daily 07:00 (+ up to 15 min) | `root` | Security advisories only, container runtime excluded, never reboots; each run records itself for `HostSecurityUpdates*` / `HostRebootRequired` (`REQ-OPS-032`) |

The application's own scheduled jobs are no host timers: they run inside the backend as
`ScheduledJob`s with task metrics (REQ-OBS-011). The route tool adds six of them, which run
whatever its switch: `uex_price_sync`, `uex_price_range_sync`, `uex_jump_point_sync`, `uex_distance_sync`,
`stop_rating_cleanup` and `traderoute_flight_cleanup` ([`trade-routes.md`](../specs/trade-routes.md), REQ-TRADE-169, REQ-TRADE-177).

### 7.4a The weekly cleanup never prunes volumes

`basetool-container-cleanup` (ADR-0194) runs `container-cleanup.sh` through `lib/container-runtime.sh`
as the rootless service user, and what it does **not** prune is the part worth knowing:

| what | weekly cleanup |
| --- | --- |
| stopped containers, unused images, unused networks | pruned |
| a digest name an image carries beyond one per repository | untagged, here and after every successful deploy — the one a unit pins stays ([REQ-OPS-064](../specs/deployment-delivery.md#req-ops-064--an-image-carries-one-digest-name-per-repository)) |
| build cache | not run — `podman builder prune` is an alias for `image prune`, which already ran |
| volumes, anonymous or named | **never** |

> [!danger] `podman volume prune` would take the edge's certificates with it
> It removes every volume not currently owned by a container — *"Note all data will be
> destroyed"* — and its only filter is `label=`. Measured on the production host,
> `podman volume ls --filter dangling=true` listed **`edge-certs` and `edge-acme-state`**: the TLS
> material and the ACME account. They are "dangling" whenever the stack is down, which is exactly
> when a maintenance job runs — and although the nightly backup carries both, a prune would still
> take the live copy and the edge with it.
>
> The one producer of anonymous volumes — the restore drill's throwaway Postgres, 156 MB per run,
> measured — was fixed at its source instead: `rt_rm_force` removes a container together with its
> anonymous volume.

History — the job's Docker form (five steps, volume pruning included) and why
two steps did not survive the move: ADR-0194, `docs/archive/PODMAN_MIGRATION_PLAN.md` and git.

### 7.4b What the timers wait for after a boot, and what they deliberately do not

The four units that reach the containers -- `basetool-deploy`, `basetool-backup`, `basetool-restore-drill`,
`basetool-container-cleanup` -- run as the deploy account, in a sandbox (the drop-in
`10-deploy-account-sandbox.conf` the role installs beside each, OPS-SIMP-03), and reach the stack
through the rootless service user. They used to be ordered on `docker.service`, which on this host
does not exist: inert, and read as if it ordered them on their runtime, so nothing noticed that
nothing did.

Two reboots showed what that costs. On 2026-09-22 the backup, drill and cleanup ran eleven seconds
after boot, one second before `user@<uid>.service`; on 2026-09-25 all four ran in the same second as
it. Every one failed in runtime detection with "no lingering user could be found", sat `failed`
until its next scheduled run and could page `SystemdUnitFailed`. The first was attributed to a
`Persistent=true` catch-up and answered with a wait for the runtime directory to appear; the second
could not have been a catch-up — nothing was due, and no timer's `LastTrigger` moved — and the wait
did not engage. Both causes were reproduced on 2026-09-25 in a systemd container on the production
versions (Rocky 10.2, systemd 257, podman 5.8.2):

- **Why the jobs ran at boot.** Every `basetool-*.timer` carried `Requires=<its service>`. A timer
  started by `timers.target` then starts that service at once, without elapsing — the service ran
  3 ms after its timer while `OnBootSec=5min` and `LastTrigger` stood still. It also turned
  `systemctl start <timer>` into "run the job now". The six timers now carry only `Unit=`.
- **Why they could not see the stack.** `ProtectHome=read-only` covers `/run/user` as well as
  `/home`. A mount namespace built **before** `user-runtime-dir@<uid>` mounts the runtime tmpfs never
  receives the mount: the job sees the bare, root-owned mount point for its whole life, and podman
  fails with `lstat /run/user/<uid>/libpod: permission denied`. One built **after** sees the runtime
  read-only, so podman there cannot set up its user namespace and can only *join* the pause process
  the manager's first container creates; until then `set sticky bit on: chmod
  /run/user/<uid>/libpod: read-only file system` — the 2026-09-25 line, reproduced verbatim.

Three things now hold the jobs back, each on the signal it can actually see:

| what | who | on what | bound |
| --- | --- | --- | --- |
| `20-service-user.conf` (role template) | all four | `After=systemd-logind.service user@<uid>.service` — so the sandbox is built after the runtime is mounted. After= only: a Wants= would let a tick start a manager an operator stopped | — |
| `rt_detect` | all four | the runtime becoming **visible** (the directory owned by the service user, not the bare mount point — podman is not run before), then, if podman refuses while the manager is `initializing`/`starting`/silent, its first container. A refusal from a `running` or `degraded` manager is answered at once, quoting podman | 120 s |
| `rt_wait_for_startup` | backup, drill, cleanup | the user manager's `is-system-running` leaving `starting` -- `running` or `degraded` | 600 s |

The last exists because the others are not enough. `user@<uid>.service` reports ready as soon as
the manager runs; measured on the 2026-09-22 boot that was 16:26:03, while the manager's own startup
finished at 16:27:33. The ordering makes detection possible; it would still have let the backup dump
from, or with `--quiesce` stop, a backend that was still starting.

> [!success] Fixed 2026-09-25 (#2069): the waits did not cover the 2026-09-25 reboot
> Rebooted for a kernel at 15:56 UTC, production started all four services at 15:57:30 (their timers'
> `LastTrigger` unchanged) and all four failed within a second:
> `FATAL: podman is installed but no lingering user could be found that owns the containers (looked in /var/lib/systemd/linger)`.
> The two causes above explain it; the table is what replaced the old single wait for the runtime
> directory, which waited for something that was already there and could never become the runtime.
> Reproduced on a real reboot of the container with the change applied: the job was held until the
> manager was up, waited 12 s for the first container, and succeeded; with the timer fixed, nothing
> ran at boot at all.

> [!warning] A sandboxed podman must never be the first podman after a boot
> In one reproduction a `podman ps` run from the sandbox while the runtime was not visible set up
> podman's user namespace itself, from the sandbox's read-only view of `/home`. The pause process it
> left behind was what the manager's containers then joined, and they failed with
> `storage.lock: read-only file system` — a probe that broke the stack it probed. That is why
> `rt_detect` runs no podman until the runtime is visible (and, with the ordering, read-only, so
> podman can only join). Not observed on production.

**`basetool-deploy` does not wait for startup, on purpose.** A stack stuck in `starting` because a unit
will not come up may be exactly what the next release exists to fix, and a deployer that refused to
act until startup finished could never deliver it. It does wait, bounded, for the first container
to exist — without one there is nothing it could reach. Since the timer lost its `Requires=`, its
first run is five minutes after boot, when that is long done. `container-runtime.test.sh` asserts
the three calls, the one absence, the timers and the ordering drop-in.

The [Ansible controller](../../ansible/README.md#checking-the-role-and-obtaining-a-controller)
is a signed provisioning tool. It runs outside the deployed application (ADR-0512).

## 7.5 Delivery

Signing and publication on disposable hosted runners use the
[reviewed egress policy](../ci-egress.md). Observation precedes per-job enforcement.
The job discards raw destination metadata with its VM
([ADR-0516](../adr/0516-runner-egress.md)).

[ADR-0507](../adr/0507-ci-trust-boundaries.md) separates dependency execution, maintenance
proposals and release tagging. See the [CI runbook](../ci-trust.md) for identities and checks
and [CI tool verification](../dependency-pins.md#verifying-ci-tools) for the Python environments
and native release evidence.
The [immutable release procedure](../deployment.md#retrying-immutable-publication) binds the
attested SBOMs to the verified tag and publishes only a complete draft. The read-only
collector waits for the matching image run. The publisher separately attests the final
[release evidence archive](../release-evidence.md), verifies its exact bytes before any
draft write and retains it for offline recovery.

```
  git push ──► GitHub Actions ──► GHCR
                 │                 ├── basetool-backend / frontend / ingest   (images)
                 │                 ├── basetool-keycloak                      (Keycloak on Temurin 25)
                 │                 ├── basetool-config                        (config bundle: compose,
                 │                 │                                           Quadlet units, monitoring,
                 │                 │                                           Keycloak theme, database
                 │                 │                                           init scripts)
                 │                 └── basetool-keycloak-spi                  (provider JAR)
                 │                        │
                 │   promote.yml  ────────┤  moves :stable to a chosen digest (production)
                 │   promote-testing.yml ─┘  moves :testing (the testing host)
                 │   (each a deliberate act)
                 ▼
            Cosign signatures + SLSA provenance + SBOM attestations
                                          │
                        basetool-deploy.timer ─┴─► verify → pull → render env.d → reconcile units
```

Only `main` and a `vMAJOR.MINOR.PATCH` tag on a commit already on `main` may sign (the `ref-guard`
job in `release-images.yml`), and only the jobs that sign hold the OIDC token that signing needs;
the jobs that run the build do not. `promote.yml`, `promote-testing.yml` and `deploy.sh` trust the
same anchored signer identity (REQ-OPS-015). [ADR-0508](../adr/0508-release-index-identity.md)
binds the two platform manifests to each index before the checkout-free signing job.
[Publication](../deployment.md#release-index-verification) checks the selected digest
against each destination after all six signatures and attestations succeed.
Both promotion workflows additionally verify GitHub build provenance for every origin
and release commit before approval (ADR-0509). The host needs no GitHub credentials for this check.

The [Actions inventory](../action-policy.md) limits workflow dependencies, including nested
references, to reviewed repositories at immutable revisions (ADR-0514).

**Everything above starts at a push to `main`, and `main` is advanced only by the GitHub merge
queue** (REQ-OPS-044, ADR-0246): a `merge_queue` rule in the `main` ruleset merges one pull request
(merge commit) per group after building `main` plus the pull request, so the strict up-to-date policy is off and a
PR is never behind. Every required check runs on the `merge_group` event — both CodeQL analyses
without an upload, and DCO and gitleaks over the group's commit range (ADR-0315); the E2E suite never
runs in a group. The push to `main` that follows takes over the group's build cache and is the one
run that writes the Gradle caches and receives the configuration-cache encryption key (REQ-OPS-074,
ADR-0499). The full cache build limits project concurrency and Gradle workers
([ADR-0521](../adr/0521-bounded-main-build.md)).
One PR per group keeps one merge commit per push, which the release and
image workflows inspect. The queue exists only while the repository is public.

**The three app images come from one Dockerfile** (`docker/app/Dockerfile`, since 2026-09-23), with
`MODULE` selecting the Gradle project, the training stubs and a per-module tail stage for the port and
the development healthcheck. Each production unit calls the same statically linked
`/app/healthcheck` built in a separate Rust stage. The executable shares the application's
quota and reads the service keystore and CA-only truststore on every check
([ADR-0527](../adr/0527-native-readiness-probe.md)). The container health history records a
[failure phase](../../healthcheck/README.md#failure-phases). The backend and migration units
send GC and safepoint timings to their [container streams](../../monitoring/incident-response.md#backend-pause-diagnostics).
The build runs `:<module>:bootJar` — exactly the artefact that ships, none of the
`check` gates, which CI runs — and bakes a Java **AOT cache** (`/app/app.aot`) from a training start
that refreshes the whole Spring context against stubs for the database, Keycloak and Redis. A
training run that does not complete, a cache a JVM with the image's object layout would refuse, or a
cache that holds machine code (it would crash a host with another CPU than the build runner's), fails
the image build; a deployment whose `JAVA_TOOL_OPTIONS` layout differs starts without the cache
and trips `JvmStartupCacheRejected` (REQ-OPS-030,
[ADR-0209](../adr/0209-the-images-ship-a-java-aot-cache-trained-eagerly-and-verified-at-build.md)).
The entrypoint is `java` itself, in exec form — no shell between the runtime and the JVM.

**Keycloak runs an image of the project's own** (`docker/keycloak-server/Dockerfile`, ADR-0443): the
upstream distribution, with a bundled library replaced only while it has a fixed finding upstream
has not taken up (REQ-OPS-070), on the Temurin 25 JRE and UBI 10 Micro, so its TLS handshakes
prefer the hybrid post-quantum group like the other internal hops (REQ-SEC-093). It rides the
release train as a fourth image: built, scanned, signed, promoted and pinned by digest with the app
images, rebuilt only when its Dockerfile or the pipeline changes, on a release commit or after
seven days. The host gates a new Keycloak line, read from the image's label, like a stateful-infra
tag change (REQ-OPS-006, REQ-OPS-070).

**A push builds only the images it changes.** The release-tag run re-tags what `main` built for
the same commit (ADR-0137). A `main` push rebuilds an image only when its range touches that image's
own inputs (`<module>/src/main`) or a shared one (build scripts, catalog, logging-support, the
Dockerfile, `.dockerignore`, the release workflow and its BuildKit and version inputs), and re-tags
each other image from the previous `main` build after verifying its signature, both architectures and
an age of at most seven days (ADR-0210, REQ-OPS-021). Release commits rebuild every image. The images of
one `main` tag can therefore come from different builds; `promote.yml` orders environments by the
config bundle's revision for that reason. The run signs every digest it tags, so the one-release
gates of both promotions and `deploy.sh` take a set as one release when each artifact is built from
the run's commit or signed by that run (REQ-OPS-036,
[ADR-0440](../adr/0440-a-release-is-what-one-release-images-run-published.md)). A `main`-push run whose commit is no longer the tip when
it starts skips entirely — except a release commit's — and the next run reuses from the newest
ancestor that has images (ADR-0137/ADR-0210 amendments, 2026-09-23).

`deploy.sh` and the host's own `basetool-*` units are **not** part of the config bundle: a bundle cannot
rewrite the thing that applies bundles, so they arrive with the Ansible role. The Quadlet units do
ride the bundle. What the bundle *does* carry about those scripts is their hashes
(`host-scripts.sha256`, generated from the commit, including the installed operational companions
from `scripts/host-companions.json`): every tick compares the host's copies with the
deployed release's, exports `basetool_host_scripts_drift`, and a release whose apply-path scripts
(`deploy.sh`, `lib/*`, `render-env-d.py`) differ from the host's is refused before anything changes
(`REQ-OPS-045`, ADR-0247). `promote.yml` compares the manifests of `:stable` and the promoted version
before the approval and stops on a changed host script until the operator confirms the role ran
on both hosts. [ADR-0522](../adr/0522-inactive-testing-host-for-1-31-0.md)
limits the production-only role confirmation to 1.31.0.
[ADR-0530](../adr/0530-release-1-31-1-checks.md) covers the separate comparison
for 1.31.1 with identical manifests and the reviewed licence references.
Provider JARs are barred from the config bundle and get their own promotable,
signed artifact (ADR-0055). The SPI's compile version and the Keycloak distribution it is loaded by
are pinned in different files — the catalog's `keycloak` and the Keycloak server Dockerfile — and
`repo-lint.yml` (`keycloak-version`) fails when they name different Keycloak lines or when the
compose file or the Quadlet unit runs anything but `basetool-keycloak` (REQ-OPS-040). Requirements:
[`deployment-delivery.md`](../specs/deployment-delivery.md).

**A value that must roll back with the release lives in the image, not in `basetool.env`.** `env.d` is
rendered from the host `basetool.env`, which no rollback touches, so a value the API depends on would
survive a rollback of the API it was set for; such a value is a reviewed literal in the module's
`application.yml` (the reasoning REQ-API-020 recorded). A variable the templates stop passing
simply stops reaching the container; its stale `basetool.env` line stays for the older releases a rollback
may still render.

**The Keycloak realm is the one piece of the deployment no artifact carries.** It lives in
`db-keycloak` on each host, so delivery keeps images, units and provider JAR in lock-step across
production and testing while the two realms were free to diverge — and did: on 2026-09-22 the
testing realm lacked three of the Basetool's clients, both audience scopes and the DPoP policy.
Its Basetool-owned part is therefore code too, applied by an operator rather than by the timer:
`scripts/provision-keycloak-realm.py` converges a realm to production's shape, additively except
for one named retirement — it deletes the Android app's client and its DPoP policy and profile
where they remain (ADR-0202, amended 2026-10-17) — and
`scripts/keycloak-config-snapshot.sql` is the diff that shows whether two realms still agree
(`REQ-OPS-033`, ADR-0202). The provisioner also assigns the version-required Admin API scope to
`backend-service`; [the service-account contract](../keycloak/README.md#backend-service-service-account-roles-admin-api)
keeps the owned client and generated test realms aligned with Keycloak's audience check.

**The testing host deliberately differs in one client and one setting.** Its realm carries the
seed client `basetool-seed` (`--seed-client`) and its `basetool.env` lets the backend accept that client, so
`scripts/seed-briefing.py` can fill it with briefing data through the API; `scripts/testing-reset.sh`,
copied to the host for the run and installed by no role, empties its Basetool database again
(`REQ-OPS-050`, ADR-0279). Production has neither.

## 7.6 Backups leave the host

`restic` to an append-only `rest-server` on the operator's own hardware, one repository per month, with
the repository password and the store's login in `/etc/basetool/deploy/backup.env` — readable by `deploy`
only. The store holds no key, refuses every delete by the host and removes expired months itself
(ADR-0496). Deliberately separate from the host's provider, so that losing one does not lose both.
Procedure: [`docs/backup.md`](../backup.md).

A PostgreSQL major moves through the same dump: each cluster is restored into a fresh cluster of the
new major beside its old data directory, which stays untouched until the new one is verified, backed
up and drilled (REQ-OPS-063, ADR-0399). Procedure:
[`docs/postgres-major-upgrade.md`](../postgres-major-upgrade.md).

## 7.7 The retired Docker host

The Docker Compose host that served production until 2026-09-22 is **shut down, not
decommissioned**. Its deploy timer is disabled, so powering it back on would serve the configuration
it had at the cutover and pull nothing newer — that is the way back the archived cutover runbook
describes, and the only reason the machine still exists. It runs **its own copy** of the operational
scripts, which is why the repository's no longer carry a Docker branch (OPS-SIMP-01, 2026-09-22): a
release never reaches that host, and a way back that depended on today's scripts would not be one. It still holds a full copy of the
production data and secrets as of that day; §11.6 carries it as an open risk until it is wiped and
deleted.

## Runtime base refresh

The [base-image runbook](../runtime-bases.md) describes the two signed OS bases, the
automated pin PR, age policy and rollback. [ADR-0517](../adr/0517-reviewed-runtime-bases.md)
defines their boundary with the release pipeline.

## Repository policy observations

A dedicated protected workflow compares GitHub settings using a read-only App. The host timer
consumes only public conclusions through the node exporter textfile collector. One known null
can accompany the exact approved App inventory. All seven policy checks still run. See
[ADR-0518](../adr/0518-repository-policy-monitor.md) and the [operating procedure](../ci-policy-monitor.md).

The [verification monitor](../ci-verification.md) uses the same public collector to report
input changes, required checks and independent image evidence (ADR-0519). The two workflows
use [staggered schedules](../ci-policy-monitor.md#monitor-schedules) on protected main.
