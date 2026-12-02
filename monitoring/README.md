# Profit Basetool — Monitoring Plane

The living operator document for the observability stack that watches the Profit Basetool
deployment (host, containers, apps, edge, business signals): what runs where, how configuration
reaches the host, what to do when an alert fires, and the procedures that recur — rebuilding the
plane on a new host, re-rendering the Alertmanager config, re-checking a log signature after a JVM
bump, and the monitoring half of the restore drill.

The binding rules (what is collected, what may be labelled, what must be alerted) are
[`docs/specs/observability.md`](../docs/specs/observability.md) (`REQ-OBS-*`). The one-time rollout
of 2026-07 and the Podman cutover of 2026-09-22 are historical records in
[`docs/archive/MONITORING_ROLLOUT_RUNBOOK.md`](../docs/archive/MONITORING_ROLLOUT_RUNBOOK.md) and
[`docs/archive/PODMAN_CUTOVER_RUNBOOK.md`](../docs/archive/PODMAN_CUTOVER_RUNBOOK.md); everything from
them that recurs lives here.

> [!important] Production is rootless Podman under Quadlet since 2026-09-22
> There is no Docker, no cAdvisor, no docker-socket-proxy and no Nginx Proxy Manager on the
> production host (ADR-0162, ADR-0163). `docker-compose.monitoring.yml` is still the **source** the
> Quadlet units are generated from and still runs on a Docker workstation, so Docker commands in
> this file are for local validation only. Any production command below runs on the Rocky host; on
> production, reading is standing-permitted and **every write needs @greluc's explicit per-action
> approval** (`docs/agents/production-host-access.md`).

## Overview

**What runs where.** The monitoring plane is two halves on one host:

- **Ten Quadlet container units** of the rootless service user `basetool`, generated from
  `docker-compose.monitoring.yml` by [`scripts/generate-quadlet.py`](../scripts/generate-quadlet.py)
  into [`quadlet/systemd/`](../quadlet/systemd/) and installed by `deploy.sh` into
  `/etc/containers/systemd/users/<uid>/`: `prometheus`, `grafana`, `loki`, `tempo`, `alertmanager`,
  `blackbox-exporter`, `postgres-exporter-backend`, `postgres-exporter-keycloak`,
  `redis-session-exporter`, `redis-shared-exporter`. The two Redis exporters scrape one instance
  each, `redis-session` and `redis-shared` (ADR-0388), and the `redis` scrape job labels every
  series `redis="session"` or `redis="shared"`, which every Redis alert and the Redis dashboard
  carry.
  Each is a `systemctl --user` unit of `basetool`, and its environment is rendered from the host `basetool.env`
  into `/etc/basetool/env.d/<svc>.env` by [`scripts/render-env-d.py`](../scripts/render-env-d.py).
- **Host services** installed and configured by the Ansible role
  ([`ansible/roles/basetool_host/tasks/27-observability.yml`](../ansible/roles/basetool_host/tasks/27-observability.yml)),
  because a rootless container cannot do their job: `node_exporter` (`:9100`; needs the systemd
  dbus socket), `alloy` (`:12345`; needs the real `adm` and `systemd-journal` groups), and
  `prometheus-podman-exporter` (`:9882`, a **user** unit of `basetool`, so it sees the rootless
  containers). It re-reads its `podman_image_*` series on every podman image event, which the
  service user's podman writes to a file (`containers.conf.d/60-events.conf`, ADR-0403): under the
  journald default the system account `basetool` cannot read its own events, and the series stay
  the list the exporter read at start. `check-conformance.py --only podman-exporter-images-current`
  says whether the list follows the store. Two exporter processes after a boot are libpod's rootless
  re-exec into the user namespace, not a second instance. An image with
  two digest names of one repository makes every scrape log `… was collected before with the same
  name and label values`; deploy and the weekly cleanup drop the extra name, and the exporter drops
  its series with the untag event (REQ-OPS-064,
  [`docs/deployment.md`](../docs/deployment.md#superseded-image-names)). Two collector timers write into node_exporter's textfile directory
  `/var/lib/basetool/textfile`: `basetool-container-metrics.timer` (every 30 s,
  [`scripts/cgroup-container-metrics.py`](../scripts/cgroup-container-metrics.py) — the replacement
  for cAdvisor) and `basetool-cert-expiry.timer` (daily 03:40,
  [`scripts/cert-expiry-metrics.py`](../scripts/cert-expiry-metrics.py)). `deploy.sh`, `backup.sh`,
  `restore-drill.sh` and `container-cleanup.sh` write their own textfile metrics there too; `deploy.sh` also writes `host-scripts.prom` (`basetool_host_scripts_drift`, REQ-OPS-045).

**How the two halves reach each other.** Container-to-host: Prometheus reaches the three host
services through `AddHost=node-exporter|alloy|podman-exporter:host-gateway`, and the backend,
frontend, ingest and Keycloak units reach Alloy's OTLP receiver through `AddHost=alloy:host-gateway`
(`PODMAN_HOST_ALIASES` in the generator). Host-to-container: rootless networks live in a user
namespace the host has no route into, so Loki (`127.0.0.1:3100`) and Tempo's OTLP port
(`127.0.0.1:4327`) are published on loopback for the host-native Alloy (`PODMAN_LOOPBACK_PUBLISH`,
`BASETOOL_ALLOY_LOKI_ENDPOINT` / `BASETOOL_ALLOY_TEMPO_ENDPOINT` in `/etc/sysconfig/alloy`). The host services
bind all interfaces and are kept off the internet by the default-deny `firewalld` zone.

**Networks** (Quadlet `.network` units): `net-monitoring-scrape` (Prometheus, the other exporters,
the app management ports), `net-monitoring-redis` (internal; Prometheus and the two Redis exporters
alone, because an exporter's `/scrape?target=` connects to any address it is given),
`net-monitoring-core` (Prometheus, Alertmanager, Loki, Tempo, Grafana — never an application
container), `net-blackbox-v6` (the blackbox exporter's own IPv6 egress for the v6 probes), plus the
app data networks the exporters bridge into.

**Grafana is the only UI**, published by the native edge (`docker/edge/conf.d/40-grafana.conf.template`)
behind Keycloak OIDC and restricted to the client role `grafana-admin` of the `grafana` client (REQ-OBS-008).

| Component | Runs as | Defined in |
| --- | --- | --- |
| Prometheus | Quadlet unit | `docker-compose.monitoring.yml` → `quadlet/systemd/prometheus.container` |
| Grafana (OSS) | Quadlet unit | same pattern |
| Loki | Quadlet unit | same pattern |
| Tempo | Quadlet unit | same pattern |
| Alertmanager | Quadlet unit | same pattern |
| blackbox_exporter | Quadlet unit | same pattern |
| postgres_exporter ×2 | Quadlet units | same pattern |
| redis_exporter ×2 | Quadlet units | same pattern |
| Alloy | host service (`alloy.service`, rpm.grafana.com) | `27-observability.yml` + `alloy.service.d/10-log-sources.conf`, `20-resources.conf` (512M, `GOMEMLIMIT=360MiB`) |
| node_exporter | host service (`prometheus-node-exporter.service`, EPEL) | `27-observability.yml` (`basetool_host_node_exporter_flags`) + `prometheus-node-exporter.service.d/20-resources.conf` (64M, `GOMEMLIMIT=48MiB`) |
| prometheus-podman-exporter | user unit of `basetool` (EPEL) | `27-observability.yml` |
| container metrics collector | `basetool-container-metrics.timer` (root, read-only) | `scripts/cgroup-container-metrics.py` — the container cgroups plus the two host services above |
| certificate expiry collector | `basetool-cert-expiry.timer` (root, read-only) | `scripts/cert-expiry-metrics.py` |

**Versions are deliberately not listed here.** A hand-maintained version column went stale on the
next Dependabot bump (it was wrong on 8 of 12 rows before it was removed), and it answers the wrong
question anyway, because the *running* process can differ from the committed pin. Ask the sources:

```bash
# Intended (committed) versions — the compose file is where a version is chosen:
grep -E '^\s+image:' docker-compose.monitoring.yml
grep -h '^Image=' quadlet/systemd/{prometheus,grafana,loki,tempo,alertmanager,blackbox-exporter}.container

# Actually running on the host — the one that matters during an incident:
sudo -u basetool podman ps --format '{{.Names}} {{.Image}}'
rpm -q alloy node-exporter prometheus-podman-exporter     # the host services
```

The two host packages are not pinned by the role: `alloy` and `node-exporter` resolve to the
versions the compose file pins (measured 2026-09-18), and a second pin would be a drift source.
Whether they still do is checked, not assumed: `python scripts/check-conformance.py --ssh <host>
--only host-exporter-versions` compares each running `*_build_info` with the compose pin and fails
on any difference (OPS-SEC-06, 2026-09-22). When the host package moves — an advisory applied by
`dnf-automatic` or a manual `dnf upgrade` — the pin follows in a reviewed commit once
`config.alloy` passes `fmt --test` and `validate` against the new image (REQ-OPS-032, ADR-0199);
the host package is not rolled back to the pin.
Tags quoted inside runnable commands in this repository *are* pinned, and
[`scripts/check-monitoring-image-pins.sh`](../scripts/check-monitoring-image-pins.sh) (CI,
`repo-lint.yml`) fails the build if any of them drifts from the compose file. It scans every tracked
text file, including the promtool test headers under `prometheus/tests/`; a file whose tags are
deliberately not pins opts out with an `image-pin-gate: ignore-file` marker in its first ten lines.

## Config tree map

- **`prometheus/prometheus.yml`** — scrape configuration. Retention (180d / 40GB), the admin API and
  the remote-write receiver are **not** in this file (`--web.enable-lifecycle` was removed on
  2026-09-22 — nothing used it); they are flags in
  the Prometheus service's `command:` in the compose file, carried into `prometheus.container`'s
  `Exec=` line.
- **`prometheus/alerts/*.yml`** — alerting and recording rules by concern: `infrastructure.yml`,
  `containers-runtime.yml` (the `basetool:container:*` recording rules every container alert and
  `02-containers.json` read, plus the collector-liveness alerts), `apps.yml`, `business.yml`,
  `ops-automation.yml`, `meta.yml`.
- **`prometheus/tests/*_test.yml`** — `promtool test rules` unit tests for the rules above.
- **`loki/loki-config.yml`** — Loki: 744h (31d) compactor retention for every stream, ingest rate
  caps, `reject_old_samples_max_age: 168h`, 64 MiB gRPC messages so a logs panel of stack traces
  loads.
- **`loki/rules/fake/basetool-log-alerts.yml`** — the LogQL ruler alerts evaluated by Loki.
- **`tempo/tempo.yaml`** — Tempo 3.x, monolithic, 14d trace retention.
- **`alloy/config.alloy`** — log shipping (file tails, the journal for container stdout), OTLP →
  Tempo forwarding, and the per-stream masks. One file, true for both the container and the host
  shape (REQ-OBS-019). The app JSON streams index only `level`; the ingest gateway's exchange
  lines additionally carry `client_id` and `route` as Loki **structured metadata** (not labels),
  so `{app="ingest"} | client_id="versekit"` filters by client without parsing (REQ-XCH-028).
- **`blackbox/blackbox.yml`** — blackbox_exporter modules.
- **`alertmanager/alertmanager.yml.tmpl`** — **template**, rendered by hand on the host (see
  *Re-rendering the Alertmanager config* below). The rendered file carries secrets and is never
  committed.
- **`grafana/provisioning/{datasources,dashboards}`** + **`grafana/dashboards/*.json`** — 15
  dashboards, provisioned **read-only** (see the sandbox-export workflow below). `15-exchange.json`
  („Exchange") is the per-client view of the third-party exchange, with a `client_id` variable
  that filters its metrics and its gateway log panel, and a row „Hangar" for the hangar reads (see
  *Dashboard 15: the Hangar row* below); the operations dashboard keeps its cross-client exchange
  panels. `12-p4k-catalogue.json` („P4K catalogue") shows whether a P4K
  import is due, the last APPLY run, the stamped rows, the open review cases, the items an admin hid
  as not obtainable (REQ-P4K-048), the refused uploads (REQ-OBS-022) and, in its row „Loaner", the
  loaner and concept-ship panels (see *Dashboard 12: the Loaner row* below).

> **Client attribution of relayed exchange calls (operator note).** `basetool_api_client_requests_total`
> counts a call the ingest gateway relays for an exchange client under that client's registered id
> (`client_id="versekit"`), not under the gateway's own id; a relayed id the registry does not hold
> counts as `other` and raises `ApiUnknownClient`. Since the legacy extractor relays were removed
> (#2092 step 9, 2026-09-28) the gateway's own series stays flat, and a series per client appears on
> the operations dashboard's per-client panel once a client goes live — expected, not an incident.
> The audit trail follows the same rule (REQ-AUDIT-005, REQ-XCH-010): exchange writes name the
> client in the viewer's client filter, and rows written before keep what they recorded — nothing
> is backfilled.

### How a config change reaches the running process

The config bundle is mirrored to `/opt/basetool` on every release. What happens next depends on the
component:

| Change to | Reaches the process | How |
| --- | --- | --- |
| `prometheus/**` | automatically | `deploy.sh` restarts `prometheus.service` |
| `alloy/**` | automatically | `deploy.sh` restarts the host `alloy.service` (one named sudoers entry) |
| `blackbox/**` | automatically | `deploy.sh` restarts `blackbox-exporter.service` |
| `grafana/dashboards/**` | automatically | Grafana file-provisioning |
| `loki/rules/**` | automatically | the Loki ruler polls its rule directory |
| a unit definition (image, limit, env) | automatically | `deploy.sh` installs changed units, renders `env.d`, restarts what changed |
| `alertmanager/alertmanager.yml.tmpl` | **never on its own** | re-render by hand, then restart `alertmanager.service`; `AlertmanagerConfigNotRendered` fires until the render is stamped |
| `loki/loki-config.yml`, `tempo/tempo.yaml` | on the next restart | restart the unit by hand |

`deploy.sh` diffs each reconciled subtree against a persisted snapshot of what the process was last
started with and restarts it on any drift, on **every** healthy tick — the release apply and the
steady-state no-op alike — so a missed apply self-heals on the next tick. A `SIGHUP` is deliberately
not used: the configs are single-file bind mounts, the mirror writes a fresh inode, and a reloaded
process would re-read the old one. The reconcile runs only while `BASETOOL_MONITORING_ENABLED=true`
(read from the host `basetool.env`; see **MonitoringReconcileDisabled** below). Manual restarts:

```bash
SYSTEMCTL="sudo -u basetool XDG_RUNTIME_DIR=/run/user/$(id -u basetool) systemctl --user"
${SYSTEMCTL} restart alertmanager.service       # or loki / tempo / prometheus / grafana
sudo systemctl restart alloy.service            # the host-native shipper
```

## Privacy / retention at a glance

- **Metrics — 180d.** No PII; bounded labels only (REQ-OBS-006).
- **Logs — 31d, for every stream.** The edge access/error log (`app="edge"`), SSH/host-auth,
  host-auditd (config / `authorized_keys` tamper) and host-fail2ban streams retain client IPs /
  usernames (owner-approved, covered by the privacy policy — REQ-OBS-010). **Both** Keycloak streams
  are masked in the shipper (`username=` / `ipAddress=`): the file log (`app="keycloak"`) and the
  container console (`app="keycloak-stdout"`). The `<svc>-stdout`, `mon-grafana` and
  `mon-alertmanager` streams are masked in the shipper as well. The four ops-automation streams
  (`ops-deploy` / `ops-backup` / `ops-cleanup` / `ops-restore-drill`) carry no end-user identity; the
  shipper masks JWTs, e-mail addresses, bearer-token keywords and the GHCR account name in them as
  defence in depth. Every mask is gate-checked by `scripts/check-alloy-log-masking.py` (REQ-OBS-007).
- **Loki is excluded from backups**, so its retention window cannot be extended by restoring an old
  snapshot.
- **Traces — 14d.**
- **Grafana is admin-only** (Keycloak client role `grafana-admin` of the `grafana` client).

## Alert-response runbook (alert → first actions)

Every alert rule in `prometheus/alerts/` and the Loki ruler has a row, alone or grouped with its
siblings; a new rule gets one in the same change. Every rule's own `description` carries the rest,
and that text is what reaches the mailbox. **Alert e-mails never contain user data.** Confirm the signal in the
matching Grafana dashboard, then act. `${SYSTEMCTL}` is the service-user `systemctl --user` from the
section above.

| Alert | First actions |
| --- | --- |
| **TargetDown** | A **non-probe** scrape target is down. For a container: `${SYSTEMCTL} status <svc>.service`. For `node`, `alloy` or `podman-exporter`: the host service (`systemctl status prometheus-node-exporter alloy`, or `${SYSTEMCTL} status prometheus-podman-exporter`). Blackbox `/probe` jobs are deliberately excluded — there `up==0` is a scrape-timeout artifact; a real probe failure is `probe_success==0` and pages via `BlackboxProbeFailed` / `EdgeIpv6Unreachable` / `DnsResolutionFailed` / `CertificateExpiringSoon` instead. Only `blackbox-exporter` (self `/metrics`) firing here means the exporter itself is down. |
| **BlackboxProbeFailed** | An HTTPS liveness probe failed. Curl the endpoint from outside and from the host; check the edge (`${SYSTEMCTL} status edge.service`), the host front end (`systemctl status haproxy`), the certificate and upstream health. If it fails from inside only, check the public-name aliases (ADR-0196): a rootless container cannot reach its own host through the public address. |
| **EdgeIpv6Unreachable** | A public vhost answers over IPv4 but not IPv6. Check the AAAA record and the front end's v6 listener; `curl -6` from an IPv6-capable host. If it answers from outside, the probe path itself is broken: the v6 alias (`basetool_host_public_name_aliases_v6`), which under Podman 6 must name the host's own public IPv6 address (ADR-0196 Amendment 3). |
| **DnsResolutionFailed** | The public DNS probe against 1.1.1.1 failed — the apex is not resolving its A/AAAA record. Check the zone (`dig A`/`dig AAAA profit-base.online @1.1.1.1`). |
| **PublicApiHostResolvesAgain** | The retired API host `api.profit-base.online` carries an address record again while the apex resolves (ADR-0268). Check the zone at the DNS provider, then `docker/edge/conf.d` for a re-added vhost and the backend's networks for a re-joined edge network. |
| **HostDiskCritical / HostDiskWarning** | Disk filling. Find the largest consumers (`du -xh /var/lib/basetool --max-depth 2`, `journalctl --disk-usage`, `sudo -u basetool podman system df`). Reclaim images with the cleanup job (`systemctl start basetool-container-cleanup.service`); **never** `podman volume prune` — it removes the named `edge-certs` / `edge-acme-state` volumes (ADR-0194). Critical = act now; the monitoring stores share `/var/lib/basetool` with both PGDATA directories. |
| **HostInodesCritical** | **CRITICAL.** A filesystem has used more than 90 % of its inodes — writes fail with free space left. Look for directories with many small files (`find /var/lib/basetool -xdev -type d -size +1M`, the journal, container storage) and reclaim them the same way as disk space above. |
| **HostMemoryLow** | Under 10 % of host memory available for 10 minutes; the next spike risks the OOM killer, which sacrifices Grafana/Tempo first by design. Read dashboard `01-host` and the container memory panels on `02` to find the grower. |
| **HostCpuHigh / HostLoadHigh** | CPU above 90 % busy, or a 15-minute load above twice the vCPU count, for 15 minutes — every co-located service slows. Find the workload on `02` (per-container CPU and throttling) before touching limits; a high load with idle CPU is I/O contention (`HostIoPressure`). |
| **HostClockDrift** | The host clock is more than 0.25 s off NTP — JWT `iat`/`exp` checks and TLS handshakes start failing (spurious login errors). `chronyc tracking` and `systemctl status chronyd`. |
| **HostNetworkErrors** | A physical interface keeps counting receive/transmit errors — a failing NIC or a saturated link. `dmesg`, `ip -s link show <device>` and the provider's network status. |
| **HostMemoryPressureStalled / HostCpuPressure / HostIoPressure** | PSI pressure on the host; memory full-pressure is the earliest saturation signal before the OOM killer. Read dashboard `01-host`, then the container memory panels. If the panels are **empty**, PSI is off: `ls /proc/pressure` must exist — the role sets `psi=1` for the next boot and does not reboot (`grubby --info=DEFAULT` shows what the next boot will carry). |
| **PostgresDown / RedisDown** | The exporter answers but cannot reach its database or Redis (`pg_up == 0` / `redis_up == 0`) for 2 minutes — `TargetDown` cannot see this, because the exporter itself is up. `sudo -u basetool XDG_RUNTIME_DIR=/run/user/$(id -u basetool) systemctl --user status db-backend.service` (or `db-keycloak` / `redis-session` / `redis-shared`) and `journalctl CONTAINER_NAME=<svc>`. `RedisDown` fires per instance (`redis` label): `redis-session` down stops sign-in and every session; `redis-shared` down leaves sign-in working but stops the exchange (`503 REGISTRY_UNAVAILABLE`), handoff staging and pickup, and the cross-replica live-sync and notification fan-out. A missing or unreadable ACL file — `/etc/basetool/redis/session-users.acl` or `/etc/basetool/redis/shared-users.acl` — keeps that instance from starting at all (ADR-0088). The nightly backup dumps both databases while they run, and its opt-in `--quiesce` stops only the writers, so neither fires for a backup. |
| **ContainerUnhealthy** | A container has failed its **own** health check for 10 minutes (`podman_container_health == 1`, joined to `podman_container_info` for the name). deploy.sh restarts only backend/frontend/ingest; for every other container nothing restarts it. `sudo -u basetool XDG_RUNTIME_DIR=/run/user/$(id -u basetool) podman healthcheck run <name>` and `journalctl CONTAINER_NAME=<name>`. |
| **HostSecurityUpdatesFailing / HostSecurityUpdatesStale** | `dnf-automatic` failed its last run, or has not finished one for over two days (or never recorded one). `journalctl -u dnf-automatic.service`, `systemctl list-timers dnf-automatic.timer`, and that `/etc/systemd/system/dnf-automatic.service.d/20-basetool-metrics.conf` exists (role `tasks/45-updates.yml`). REQ-OPS-032. |
| **HostRebootRequired** | An installed update (kernel, glibc, systemd) has waited a day for a reboot (`needs-restarting -r`). dnf-automatic never reboots — it is an owner decision. The stack comes back on its own after a reboot; the boot unit `basetool-host-updates-metrics.service` clears the flag. |
| **PostgresConnectionsCritical** | Connection pool near max. Check for a connection leak or runaway query; inspect HikariCP and `pg_stat_activity`. |
| **PostgresWraparoundCritical** | XID wraparound age > 1.5 billion (the metric value is an XID count, not seconds). Autovacuum is not freezing; the DB nears a forced read-only shutdown. Check autovacuum progress and terminate long-idle transactions urgently. |
| **PostgresFatalOrPanic** | **CRITICAL.** A PostgreSQL container logged a `PANIC` or a non-benign `FATAL` (the restart-lifecycle FATALs are excluded). Read `{app=~"postgres-.+"} \|~ "FATAL\|PANIC"` in Loki; a PANIC means the server restarted — check disk space on `/var/lib/basetool`, then `journalctl CONTAINER_NAME=db-backend` (or `db-keycloak`). |
| **DatabaseLoginSuperuser** | The backend logs in to `db-backend` as a PostgreSQL superuser (`basetool_database_login_superuser == 1`, read once at startup; REQ-DATA-050). Compare `BACKEND_DB_APP_USER` in `/etc/basetool/basetool.env` with `POSTGRES_USER`, run `scripts/db-runtime-role.sql` in report mode, point the login at the runtime role and redeploy ([`deployment.md` → *Backend runtime login and migration step*](../docs/deployment.md#backend-runtime-login-and-migration-step)); it clears with the backend's restart. Keycloak's login: `check-conformance.py --only database-logins-unprivileged`. |
| **DatabaseLoginOwnsSchema** | The backend serves requests with a login that owns, or may act as the owner of, its database, `public` or a table in it (`basetool_database_login_owns_schema == 1`, read once at startup; REQ-DATA-051), so a compromised backend could alter or drop the schema. Expected only during the documented rollback, where `BACKEND_DB_APP_USER` names the owner role of `BACKEND_DB_USER`. Otherwise run `scripts/db-runtime-role.sql` in report mode (a `pending\|membership\|…` or `foreign\|owned …` line is the cause), point `BACKEND_DB_APP_USER` at the runtime role and redeploy ([`deployment.md` → *Backend runtime login and migration step*](../docs/deployment.md#backend-runtime-login-and-migration-step)); it clears with the backend's restart. |
| **PostgresDeadlocks** | Deadlocks in the last 15 minutes. The PostgreSQL log names both statements; in the backend it is usually two transactions locking the same rows in opposite order — check the multi-step transaction rules in `docs/agents/backend-concurrency.md`. |
| **PostgresLongTransaction** | A transaction has been open for over an hour and blocks autovacuum (bloat, XID age). Find it in `pg_stat_activity` (`state`, `xact_start`, `application_name`) and end it with `pg_terminate_backend(pid)` once you know what it is — a gated write on production. |
| **PostgresCacheHitLow** | The buffer-cache hit ratio of one database stayed under 90 % for 30 minutes — queries read from disk. Check recent query or plan changes and `shared_buffers` against the container's memory. |
| **PostgresTempFiles** | More than 1 GB of temp files in an hour — queries spill to disk (a bad plan or `work_mem` too small). Find the heavy queries by `temp_blks_written` in `pg_stat_statements` if it is loaded, else the PostgreSQL log. |
| **RedisRdbStale** | Redis has held **unsaved changes** for over an hour with no completed RDB snapshot — the snapshot fork is failing or blocked. AOF is the primary durability layer, so this is not a data-loss signal by itself; check disk space on the instance's data directory (`/var/lib/basetool/redis` for `redis-session`, `/var/lib/basetool/redis-shared` for `redis-shared`) and its log. It does **not** fire on an idle store: `--save "60 1"` snapshots only when a key changed (the unguarded rule paged twice on 2026-09-08 for exactly that). |
| **RedisRdbSaveFailing** | `rdb_last_bgsave_status:err` — the background save itself failed. Usual causes: no disk space or no write permission on the instance's data directory (`/var/lib/basetool/redis` or `/var/lib/basetool/redis-shared`, owned by the translated uid of container uid 999), or a fork refused for memory. |
| **RedisAofWriteFailing** | `aof_last_write_status:err` while AOF is enabled — the **primary** durability layer is not reaching disk. Check disk space and permissions on the instance's data directory and its log. On `redis-shared` a crash loses the unwritten tail: the backend's reconcile rewrites the exchange registry within 60 s, quotas, idempotency answers and handoffs restart empty. |
| **RedisMemoryHigh** | An instance used >85% of its maxmemory (`maxmemory 384mb` in a 512M container on `redis-session`, `768mb` in 1024M on `redis-shared`). Under `noeviction` the ceiling refuses writes: on `redis-session` new logins/session writes fail; on `redis-shared` the exchange mirror, handoff staging and the gateway's quotas and idempotency answers fail while sign-in keeps working. Check for session growth, the exchange budget or a leak on the Redis dashboard. |
| **RedisEvictions** | An instance evicted keys — impossible under `noeviction`, which both run. Someone changed `maxmemory-policy`: on `redis-session` that silently logs users out, on `redis-shared` it can drop a revocation and re-open access. Restore `noeviction` and find what changed the config. |
| **RedisConnectionsRejected** | `maxclients` reached on the named instance — a connection leak or client storm. Check Lettuce pool usage and the Redis client list. |
| **RedisAclDenials** | Redis refused an `AUTH` or a command under its ACL for five minutes (`acl_access_denied_auth/cmd/key/channel`). It fires per instance (`redis` label). With one ACL user per service (REQ-SEC-068) that is a service password not matching that instance's rendered ACL file (`/etc/basetool/redis/session-users.acl` from `scripts/redis-session-users.acl.tmpl`, `/etc/basetool/redis/shared-users.acl` from `scripts/redis-shared-users.acl.tmpl`), a template rule too narrow for what the service does, or a foreign client. Read `ACL LOG` by field only — its `object` can be a session id or a handoff id ([`docs/deployment.md`](../docs/deployment.md#the-redis-acl)). **Not a cause on release 1.11.0 only:** `basetool-frontend` refused `config\|get` (`reason=command`) twice per frontend start — its keyspace-notification check, refused by design; it did not fire the alert on 2026-09-25. From the release carrying #2067 the frontend sends a `PING` instead and no refusal is expected — verified gone on production after the v1.12.0 deploy, 2026-09-25. |
| **CertificateExpiringSoon** | A **served** certificate is near expiry. Public edge certificates: the `acme` unit renews them into the `edge-certs` volume and `deploy.sh`'s `reconcile_edge` reloads the edge in place within one tick (`EdgeConfigNotLoaded` when it cannot) — check `{app="acme"}` in Loki and `AcmeRenewalFailing`. Internal certificates (`keystore.p12` on the apps and Keycloak, Grafana's own leaf): rotate per [`docs/deployment.md`](../docs/deployment.md) (keystore rotation). |
| **CertificateFileExpiringSoon** | A CA-issued certificate **file** under `/etc/basetool/monitoring/certs` expires in under 14 days. No listener serves it, so no probe sees it; the labels name `path`, `subject` and `issuer`. Re-issue it, put the file in place, restart what reads it, then re-read with `sudo systemctl start basetool-cert-expiry.service`. |
| **SelfSignedCertificateExpiring** | A **self-signed** certificate file expires in under 90 days — in practice `basetool-ca.crt`, the internal trust anchor. 90 days because replacing a root means re-issuing everything it signed and rolling the anchor through the edge's `proxy_ssl_trusted_certificate` and the blackbox `https_internal` module together. Start the rotation now. Grafana's self-signed leaf lands here too and is a one-file job. |
| **CertificateMetricsStale** | The certificate collector stopped writing (newest sample >36h), or never wrote on a host whose node_exporter has been up 36h. `systemctl status basetool-cert-expiry.timer basetool-cert-expiry.service`; check `/var/lib/basetool/textfile/certificates.prom`. |
| **ContainerRestartLoop** | A container is crash-looping. `${SYSTEMCTL} status <svc>.service` and `journalctl _SYSTEMD_USER_UNIT=<svc>.service`, check the last deploy and the unit's `Memory=` / `PidsLimit=`; roll back if a bad image shipped. Reads `basetool:container:start_time_seconds` (the podman exporter's start time, one series per name across recreates; a container that has never started reports `-1` and is left out). Until 2026-09-22 it read cAdvisor's `container_start_time_seconds` and could not fire on the Podman host (REQ-OBS-014). |
| **ContainerMetricsMissing / CoreContainerMetricsMissing** | Fewer containers report `basetool:container:present` than expected, so the cgroup-fed container alerts (working set, OOM, CPU throttle) are blind. Check the collector: `systemctl status basetool-container-metrics.timer`, `/var/lib/basetool/textfile/containers.prom`, and `ContainerCgroupCollectorStale` / `…FoundNothing`. |
| **ContainerStartTimeMissing** | Fewer than 10 containers report `basetool:container:start_time_seconds` (or none), so `ContainerRestartLoop` cannot fire; a container that has never started does not count. The source is the podman exporter, not the cgroup collector: check the `prometheus-podman-exporter` user unit of `basetool` and its socket access, and `TargetDown`. |
| **ContainerCgroupCollectorStale / ContainerCgroupCollectorFoundNothing** | The cgroup collector stopped writing (or never wrote — `absent()`, since 2026-09-22), or writes a fresh file matching **no** cgroup (a changed slice layout). Every container memory/OOM/CPU/pids alert has lost its input. `sudo /opt/basetool/scripts/cgroup-container-metrics.py --dry-run` shows what it would write; it finds containers as `user.slice/user-<uid>.slice/user@<uid>.service/app.slice/<name>.service` and reads each one's `libpod-payload-<id>` child, where podman puts the limits under Quadlet's `--cgroups=split` (the unit's own cgroup reads `memory.max max`); Podman's transient healthcheck units (`<64-hex id>-<hex>.service`) are skipped. |
| **HostServiceMetricsMissing** | The cgroup collector stopped publishing `alloy` or `node-exporter`, the two host services it reads beside the containers. Either the service is down (`TargetDown` / `SystemdUnitFailed` say so) or its unit was renamed or moved out of `system.slice`, and its memory/OOM/pids alerts have lost their input. Compare `DEFAULT_HOST_SERVICES` in `scripts/cgroup-container-metrics.py` with `systemctl status alloy prometheus-node-exporter`. |
| **ContainerOomKilled** | A container was OOM-killed. Check its `Memory=` limit and anon memory on dashboard `02`; on the memory-capped host confirm the OOM hit the intended sacrifice victim, not a core service. |
| **ContainerMemoryHigh** | A container's anonymous (unreclaimable) memory is within 10 % of its `Memory=` limit for 10 minutes — the OOM early warning. Page cache is deliberately excluded; read *Why `ContainerMemoryHigh` keys off anon memory* below before raising a limit. |
| **ContainerCpuThrottledHigh** | A container is CPU-starved against its `--cpus` quota (>25% of CFS periods throttled). Read the throttled seconds, not only the ratio (sizing section below). |
| **ContainerPidsHigh** | A container is within 20% of its **own** pids cap (cap-relative, so it covers the 512-capped monitoring services and the 2048-capped JVMs). Every task counts, so an unreaped-zombie or thread leak (2026-07-12 ingest native-thread OOM; 2026-07-26 grafana at 512/512 with 493 `ssl_client` zombies) exhausts it and the kernel refuses new tasks — usually first seen as a health check failing with `can't fork`. Confirm with `cat /sys/fs/cgroup/user.slice/user-$(id -u basetool).slice/user@$(id -u basetool).service/app.slice/<svc>.service/libpod-payload-*/pids.{current,max,events}` (the payload child — the unit's own `pids.max` is the user manager's default, not the container's cap) and count zombies with `ps -eo stat,ppid \| awk '$1 ~ /^Z/'`. Reap them (`--init`) or cap the leaking pool. Do NOT raise the cap. |
| **SystemdUnitFailed** | A **system** unit failed (not `dnf-makecache.service`, a distribution timer that heals on its next run when a mirror answers 5xx; `dnf-automatic` and `HostSecurityUpdatesStale` cover patching) (`basetool-deploy`, `basetool-backup`, `basetool-restore-drill`, the collectors, `alloy`, …). `systemctl status <unit>` + `journalctl -u <unit>`. The application containers are **user** units and are not covered here — their state is `podman_container_state` / `podman_container_health` from the podman exporter. |
| **BankLedgerIntegrityViolation** | **CRITICAL.** Investigate the ledger before any further bank mutation. Reconcile balances and identify the divergent entry first. |
| **BankLedgerIntegritySweepStale** | **CRITICAL.** The hourly bank integrity sweep stopped running — while stale the violations gauge is frozen and `BankLedgerIntegrityViolation` cannot fire. Restart the sweep / backend and confirm it succeeds before trusting a clean reading. |
| **JobOrderItemBlueprintDrift** | The integrity sweep found ordered-item lines whose blueprint no longer produces the ordered item — an SC-Wiki re-sync re-pointed it after the order was placed, so those orders show a foreign recipe. The backend log names each order; re-saving an affected order re-derives its lines. |
| **JobOrderLinkedMoneyContradiction** | A committed linked attempt disagrees with its effective order fact. Inspect the owning-domain audit and attempt history. |
| **JobOrderIntegritySweepStale** | The hourly job-order integrity sweep has not succeeded for 6 hours; while it is stale `JobOrderItemBlueprintDrift` cannot fire. Check the backend scheduler log for the `job_order_integrity` task and restore it before trusting a "no drift" reading. |
| **UserSyncStale** | The Keycloak → basetool user sync has not succeeded recently. Check the sync job logs and Keycloak reachability. |
| **ExternalSyncStale** | A UEX/SC-Wiki catalogue sync has not succeeded in >48h. Check `/admin/sync-reports`, the upstream API and the backend sync logs; correlate with `ExternalFetchErrors` and `ScWikiStepFailing`. A fire that resolves on its own within minutes is not staleness: check `changes(process_start_time_seconds[1h])` for a restart. |
| **LoanerMatrixReadStale** | The RSI loaner article (`source="RSI"`, `aggregate="LOANER_MATRIX"`) has had no complete read (`SUCCESS` or `UNCHANGED`) for more than 8 days, or none since a start longer ago than that, while the weekly read `loaner_matrix_sync` is enabled. The longest regular gap is 7.5 days plus up to an hour of waiting for the sync coordinator. The applied revision stays in force. Open the RSI tab of `/admin/sync-reports`: a `PARTIAL` attempt with `LOANER_MATRIX_RESHAPED` names the shape rule the article broke (REQ-HANGAR-022), a `FAILED` one points to the `LoanerArticleClient` WARN lines and `ExternalFetchErrors{source="rsi"}`. Once the cause is fixed, use „Jetzt lesen“ on `/admin/loaner-matrix`. |
| **LoanerMatrixRevisionWaiting** | The newest kept revision of the RSI loaner article has waited more than 7 days since its first read (`basetool_loaner_matrix_revision_waiting_age_seconds`, REQ-HANGAR-031…033); the applied revision stays in force and members keep its loaners. `reason="open_texts"`: texts of it are neither confirmed nor ignored (`basetool_loaner_matrix_open_texts` counts them); confirm or ignore them on the tab „Revisionen" of `/admin/loaner-matrix`, and the revision applies on its own with the last one. `reason="row_threshold"`: every text is resolved, but it drops more than half of the applied revision's rows; compare „Neu" and „Entfällt" in its frame with the article, then apply it with „Diese Revision anwenden" or wait for the next revision. The administrators already got the notice „Loaner-Matrix wartet". |
| **LoanerMassRemoval** | Catalogue triggers removed more than 20 loaners within an hour (`basetool_loaner_changes_total{change="removed"}` with `trigger` `concept_mark`, `override`, `pair_override`, `revision`, `mapping` or `ship_type_merge`, REQ-HANGAR-036, REQ-HANGAR-041); the members' own writes, Exchange writes, account merges and erasures do not count. Members whose removed loaner sat in a mission unit got a gap notice. Find the trigger in the audit log: the `CATALOGUE_*` event carries `members`, `loanersAdded` and `loanersRemoved`, and each member's `HANGAR_LOANERS_RECONCILED` names the removed types. A revision that dropped many rows or was rolled back to, a remapped or ignored loaner text, a pair set to „Nicht gewähren“, a ship-type merge or a concept-ship override is the usual cause; correct the mapping, the pair override or the concept-ship override on `/admin/loaner-matrix` or `/ship-data` when it was not intended, or apply the revision before again, and the next reconcile gives the loaners back. |
| **LoanerDriftRepaired** | The daily repair run `loaner_reconcile` added (`change="added"`) or removed (`change="removed"`) loaners within the last 24 hours (`basetool_loaner_repairs_total`, REQ-HANGAR-036). Every trigger reconciles inside its own transaction, so a member whose loaners differed from their ships is a defect, already repaired: a write path that changes ships without reconciling the member, or a reconcile that failed. Filter the audit log by `HANGAR_LOANERS_RECONCILED` with `trigger=REPAIR`: the target is the member, `added` / `removed` the loaner types. Read that member's hangar and catalogue events before it to find the write that left the difference, and open an issue for that path. A removed assigned loaner already released its mission unit with the gap notice. |
| **P4kLoanerSettlementMissed** | Within 24 hours the settlement a P4K APPLY runs right after its commit failed (`source="apply"`), or the daily repair run `loaner_reconcile` had to settle concept marks an APPLY left pending or failed to (`source="repair"`; `basetool_p4k_loaner_settlements_total`, REQ-HANGAR-036, REQ-P4K-081). The committed APPLY stands; the marks it moved wait in `p4k_concept_mark_pending`, so until they are settled the ships of such a type keep their origin, fitted mark and mission units, and members keep or miss loaners the catalogue no longer or newly grants. Grep the backend log for `Settling the concept marks and loaners of P4K run` (the run id and the cause) or `Settling the pending P4K concept marks failed`. A `source="apply"` failure alone is repaired by the next run at 03:30 UTC (`CATALOGUE_P4K_LOANERS_SETTLED` with `settledBy=REPAIR` then appears); a `source="repair"` success without an apply failure means the follow-up never ran, typically a restart between the APPLY's commit and its settlement. A repeated failure is a defect: open an issue with the log lines. |
| **LoanerWritesRefused** | More than 5 member writes that can change loaners were refused with `409 HANGAR_LOANERS_BUSY` within 15 minutes (`basetool_loaner_grants_wait_seconds_count{outcome="refused"}`, REQ-HANGAR-036): a catalogue trigger held the loaner-grants lock longer than the 1.5 s a member's write waits. Nothing was written; the members saw „Der Katalog wird gerade aktualisiert …“ and retry. Find the long holder: a P4K APPLY that merges ship-type twins holds the lock from before its first ship-type write to its commit (the APPLY's `CATALOGUE_SHIP_TYPE_MERGED` events, the P4K import page); a revision, a mapping edit, a pair or concept-ship override or a ship-type merge holds it for its reconcile of every affected member (the latest `CATALOGUE_*` events). The panel „Members' loaner lock wait“ shows how long the waits ran. It clears once the holder commits. |
| **CatalogueAttemptIncomplete** | The latest source or aggregate attempt remains `PARTIAL` or `FAILED` for ten minutes, including its first observed failure. Open `/admin/sync-reports` for its actual start/end, pinned build, row counters and census/cleanup decisions. Successful retry clears the state; startup restores the previous outcome. For the RSI loaner article, `PARTIAL` means a reshaped article and `FAILED` a failed read; neither changes a revision. |
| **CatalogueAttemptRunningTooLong** | A complete source sweep (`CATALOGUE`) or the RSI loaner article read (`LOANER_MATRIX`) has remained active for over two hours. Check its durable attempt and outbound request timing before starting another apply; the source coordinator serializes catalogue writes. |
| **SyncZeroItems** | A catalogue sync records successful runs but imported zero rows for 48h — an empty-200 upstream outage that `ExternalSyncStale` misses. Check the upstream API and `/admin/sync-reports`; correlate with `ExternalFetchErrors`. |
| **ExternalFetchErrors** | The named catalogue client swallowed >3 fetch/parse errors (`reason="fetch"`) in 6h; incomplete SC-Wiki page walks (`reason="census"`, a standing floor of about two per run) are excluded and watched by `ScWikiCensusIncompleteStreak`. Check the upstream API and the backend WARN lines from `UexClient` / `ScWikiClient` / `LoanerArticleClient`; for `source="rsi"` the reason is `fetch` for a failed read and `reshaped` for an article whose table broke a shape rule. Before blaming upstream: the counter resets on backend restart and `increase()` adds the pre-reset segment back (check `resets(...[6h])`), and a fixed count repeating every run is a client-side bug, not an outage (the 2026-08-03 false positive). |
| **ScWikiCensusIncompleteStreak** | The SC-Wiki page walk came back INCOMPLETE on three consecutive daily runs. Since ADR-0195 that no longer implies the orphan sweep stood down — **ScWikiOrphanSweepStandingDown** is the one that means it stopped. Known permanent floor: `/api/vehicle-items` is incomplete on every run (ADR-0195), so treat a change in *which* endpoint fails as the signal. Grep the backend log for `INCOMPLETE` / `Skipping the`. Firing together with `ExternalFetchErrors` = an ordinary multi-day upstream outage; alone = a pagination-contract drift that needs a code fix. A *surplus* over `meta.total` is never what fires this (ADR-0147). |
| **ScWikiOrphanSweepStandingDown** | `basetool_catalogue_orphan_sweep_skipped_total{reason="incomplete"}` rose at least three times in 72h: three daily syncs in a row stood the cross-kind `scwiki_deleted` sweep down, which since ADR-0195 needs the residual `/api/items` census itself to have failed, or a kind pass to have been served a row outside it. Grep the backend log for `Skipping cross-kind orphan sweep (reason=incomplete` and read the census WARNs above it. |
| **ScWikiItemClassUnknown** | `basetool_catalogue_item_class_unknown_total` rose in the last 24h: the SC-Wiki item sync or a P4K APPLY stored items without a class because the source served a class value outside Military / Civilian / Industrial / Stealth / Competition. The sync succeeded; those components show no class chip in the Lager. Grep the backend log for `Unknown SC Wiki item class` or `Unknown P4K item class` and add the value to `ShipComponentClass` with its labels, a colour and a migration widening `ck_game_item_item_class` and `ck_game_item_p4k_item_class` (REQ-P4K-019, REQ-OBS-023). |
| **ScWikiItemStatsMissing** | `max(basetool_catalogue_items_with_stats) == 0` for 48h: neither source (`source="P4K"`, `source="SCWIKI"`) holds a blueprint stat base value in `game_item_stat`, so the Mein-Inventar recipe view shows only the quality factors. Check that a P4K APPLY ran and its catalogue still carries `stats` (`P4kItemStatExtractor`); for the Wiki, fetch one blueprint output via `GET https://api.star-citizen.wiki/api/items/{uuid}` and compare its fields with `ScWikiItemStatExtractor` (REQ-P4K-030, REQ-OBS-023, ADR-0342). |
| **ScheduledJobStale** | A scheduled job has not succeeded in >26h, or has never succeeded since a restart longer ago than that while it is enabled. Check the backend scheduler and the job's logs. |
| **ScheduledJobFailureStreak** | One scheduled job (`task` label) failed at least three times in an hour. Read its ERROR lines in the backend log; `ScheduledJobStale` follows if it never recovers. |
| **BusinessMetricsStale** | The 60s business-metrics sampler wedged — the queue-depth gauges are frozen and the `*ApprovalOverdue` alerts read stale values. Check the backend log for the `BusinessMetricsCollector.refresh()` failure. |
| **ExchangeRegistryChanged** | An admin changed the third-party exchange registry or its global switch (`action` label; the bank switch's `bank_switch_on` / `bank_switch_off` fire **BankExchangeSwitchChanged** instead, the job-order switches' `job_order_switch_on` / `job_order_switch_off` / `job_order_writes_switch_on` / `job_order_writes_switch_off` fire **JobOrderExchangeSwitchChanged**). Expected to be rare and deliberate — confirm it in the „Verbundene Anwendungen“ audit tab (REQ-XCH-003). |
| **BankExchangeSwitchChanged** | An admin switched the bank part of the exchange on or off (`action` label `bank_switch_on` / `bank_switch_off`); while it is off the gateway refuses every bank request with reason `bank_exchange_disabled`, the rest of the exchange keeps working. Expected to be rare and deliberate — confirm it in the „Verbundene Anwendungen“ audit log (event `BANK_EXCHANGE_SWITCH_CHANGED`) (REQ-OBS-024). |
| **JobOrderExchangeSwitchChanged** | An admin switched job orders or their writes on the exchange on or off (`action` label `job_order_switch_on` / `job_order_switch_off` / `job_order_writes_switch_on` / `job_order_writes_switch_off`); while the job-order switch is off the gateway refuses every job-order path with reason `job_order_exchange_disabled`, while only the writes switch is off every job-order write with `job_order_writes_disabled`, and the rest of the exchange keeps working. Expected to be rare and deliberate — confirm it in the „Verbundene Anwendungen“ audit log (event `JOB_ORDER_EXCHANGE_SWITCH_CHANGED`). Switching the writes off is the first step of [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OBS-025). |
| **JobOrderExchangeFeedLagging** | For 5 minutes the oldest job order marked for a fingerprint recomputation has waited more than 5 minutes (`basetool_exchange_job_order_dirty_oldest_age_seconds`), so connected applications see job-order changes late. The worker stopped (**JobOrderFingerprintWorkerStale**) or falls behind the marks (**JobOrderFingerprintChurn**): check the backlog and the worker runs in the „Job orders“ row of the Exchange dashboard and the backend log of `job_order_exchange_fingerprint`; if a client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-003, REQ-OBS-025). |
| **JobOrderFingerprintWorkerStale** | The job-order fingerprint worker (`task="job_order_exchange_fingerprint"`, every few seconds) last succeeded more than 10 minutes ago, or never since the start; no job-order change reaches the exchange feed meanwhile, even with nothing marked. Read the failing run in the backend log (**ScheduledJobFailureStreak**) and check the database; if a client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-003, REQ-OBS-025). |
| **JobOrderFingerprintChurn** | For 2 hours more than 1000 job-order fingerprints an hour changed (`basetool_exchange_job_order_fingerprints_total{outcome="changed"}`). A hierarchy change is a single burst, so a sustained rate looks like a trigger loop or a bulk job rewriting carried fields over and over. Find the writes that keep marking orders; if a client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-003, REQ-OBS-025). |
| **JobOrderExchangeCapHit** | For 30 minutes more than 10 job-order creates an hour were refused `409 JOB_ORDER_OPEN_ORDER_CAP` or `409 JOB_ORDER_DAILY_CREATE_CAP` (`basetool_exchange_job_order_refused_total`, reasons `open_order_cap` and `daily_create_cap`; 20 open client-created orders and 20 client creates a UTC day per member, `app.joborder.exchange.*`). A client creates without reading its `limits`, or loops on creates and cancels, which notifies the writers of both units each time. Check the refusals and the writes per client in the „Job orders“ row of the Exchange dashboard and contact the client's author; if one client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-009, REQ-OBS-025). |
| **JobOrderExchangeNotFoundSpike** | More than 50 job-order writes of connected applications in an hour were answered `404 NOT_FOUND` (`basetool_exchange_job_order_refused_total{reason="not_found"}`): the order is unknown, deleted or outside the member's job-order set, which answer alike. A client keeps writing on orders it should have dropped, or a client or a member is probing order ids. Check the refusals and the writes per client in the „Job orders“ row of the Exchange dashboard and the gateway logs for the members behind them; if one client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-005, REQ-OBS-025). |
| **BankExchangeNotFoundSpike** | More than 50 bank exchange requests in an hour were answered `404` because the requested bank account was not found for the member (`basetool_exchange_bank_refused_total{reason="not_found"}`) — a client or a member probing bank account ids. Check the gateway logs per client and consider suspending the client under *Administration → Verbundene Anwendungen* (REQ-BXCH-006, REQ-OBS-024). |
| **BankExchangeOpenRequestCapHit** | For 30 minutes more than 10 bank requests an hour were refused `409 BANK_OPEN_REQUEST_CAP` (20 pending requests per member). Either the approvals fall behind (**BankBookingApprovalOverdue**) or a client files requests without waiting for the decision; check the pending queue and the bank request writes per client on the Exchange dashboard's *Bank* row (REQ-OBS-024). |
| **ExchangeMirrorWriteFailed** | The backend could not write the registry mirror `exchange:registry` to `redis-shared`. `phase=pre_commit` means an admin's restriction was refused; any other phase means the mirror lags until the reconcile succeeds. Check `redis-shared` and the `basetool-backend` ACL user's `~exchange:*` grant. |
| **ExchangeRegistryReconcileStale** | The 60s mirror reconcile has not succeeded for 10 minutes, so a lagging mirror is not repaired. Only armed while `APP_EXCHANGE_MIRROR_ENABLED=true` (the job's enabled gauge). |
| **ExchangeRegistryMirrorStaleAtGateway** | The ingest gateway's last successful read of `exchange:registry` is more than 5 minutes old (or it has not read it once since it started) for 10 minutes, while the backend's mirror is enabled. The gateway reads it every 30 s on its own, so this fires without any exchange traffic; `basetool_exchange_registry_mirror_age_seconds` on the Exchange dashboard shows the age. Same checks as the next row (REQ-XCH-003, REQ-XCH-028). |
| **ExchangeRegistryUnreadableAtGateway** | The ingest gateway cannot read `exchange:registry` or the revocation keys and answers every exchange request `503 REGISTRY_UNAVAILABLE` (fail-closed). Check the backend's mirror writes, `redis-shared`, and the ingest ACL user's `~exchange:*` read grant (REQ-XCH-003). A new or emptied `redis-shared` holds no registry until the backend's 60-second reconcile has rewritten it. |
| **ExchangeBudgetHigh** | The gateway's exchange data in `redis-shared` (the idempotency cache) uses more than 80 % of its 128 MiB budget; at 100 % exchange writes are refused `503 EXCHANGE_BUDGET_EXHAUSTED` while the registry mirror and revocations keep their room. Look for a client that writes in a loop (`ingest:xch:budget:c:*`) (REQ-XCH-023). |
| **ExchangeClientBudgetHigh** | One client's exchange data in `redis-shared` uses more than 80 % of that client's 64 MiB budget (`client_id` label). When it is full every write of every member of that client is refused `503 EXCHANGE_BUDGET_EXHAUSTED` — while one client exists, long before **ExchangeBudgetHigh** can fire, since a client's budget is half of the total. It frees as cached answers expire, within about an hour. Check on the Exchange dashboard whether the client pushes its whole list every sync or keeps re-sending conflicting change sets, and contact its author (REQ-XCH-023). |
| **ExchangeStoreStepsExhausted** | One of the gateway's exchange store steps (`step` label: `budget`, `quota-add`, `quota-take`, `claim-release`) gave up more than five times in ten minutes because its optimistic transaction on `redis-shared` met a changed key on every attempt for 2 s; each give-up answered `503`, never an overshot budget. Look for a client that retries in a tight loop, or more concurrent writes than one budget transaction at a time can carry (`basetool_ingest_exchange_store_conflicts_total`, ADR-0389). |
| **ExchangeRelayFailing** | Admitted exchange requests keep ending in `502 BACKEND_RELAY_FAILED`: the backend answered 5xx, refused with a code outside the exchange error registry, or could not be reached at all (circuit open, no gateway token). Check the backend and its exchange layer and the gateway's `Exchange relay to` log lines (REQ-XCH-011). |
| **ExchangeAnswerContractBroken** | The gateway refused a 2xx answer of the backend with `502 BACKEND_RELAY_FAILED` because it broke its v1 response schema or carried a property the schema does not declare (`client_id` label; fires on any one, REQ-XCH-050). Usually a new exchange DTO field missing from the published schema, possibly a game text on its way to a third party. The gateway's `Exchange answer breaks` log line names the schema, the route and the field path; declare the field in the schema with its class in the field ratchet, or drop it from the DTO. |
| **ExchangeLargeChangeSetsBusy** | More than 30 change sets of over 100 ops were refused `503 RELAY_BUSY` in 15 minutes, for 15 minutes: the four slots of the gateway's `exchangeLargeChangeSets` bulkhead stay taken. Usual after a client release or on a launch day, when many members send a first sync at once; clients retry after 10 s and nothing is lost. Check the backend's CPU and the p99 of `POST /exchange/v1/me/stock/changes` (Exchange dashboard, *Relay capacity*); raise `resilience4j.bulkhead.instances.exchangeLargeChangeSets.max-concurrent-calls` only with headroom there (REQ-XCH-023). |
| **ExchangeClientRefusalsSpike** | One registered client (`client_id`) was refused more than 30 times in 15 minutes for a reason other than its own limits (`rate_limited`, `quota_exceeded`, `idempotency_in_progress`, `relay_busy`) — typically a release below the minimum version, an ungranted capability, revoked keys or broken DPoP proofs. Check the per-client panel on the operations dashboard, then contact the client's author or suspend it under *Administration → Verbundene Anwendungen* (REQ-XCH-028). |
| **ExchangeClientDeviceLoginSurge** | Members confirmed device codes for one client (`client_id`) more than three times as often in the last hour as in its busiest hour of the seven days before the last day, and at least 5 times. Evening peaks and a steadily growing audience raise that baseline and stay silent; a first promotion wave beyond anything the client saw that week still fires once, so silence the alert in Alertmanager while a known promotion runs. For a client with a browser-extension build its Keycloak Web Origins are `*`, so a page can drive its device flow in members' browsers (ADR-0303). Open the Exchange dashboard's *Keycloak sign-in events per client* panel and the connected-apps audit trail: new connections from members who did not ask for them point to phishing, so suspend the client under *Administration → Verbundene Anwendungen* and tell its developer; a client release or a promotion that brings many members at once is the harmless reading. A device flow that is only started or polled emits no Keycloak event, so this alert sees only confirmed codes. |
| **ExchangeClientTokenRequestSurge** | Device-code redemptions and refreshes for one exchange client (`client_id`, first-party clients excluded) are more than three times its usual hourly rate, and at least 30 of them in the hour are more than its gateway traffic (relays and refusals) explains at three times the client's usual token requests per gateway request. More members or a busy evening raise both and stay silent, so the alert does not grow with the client's audience. What remains is a client release refreshing in a loop without calling the API (contact the developer, or set a minimum version) or someone driving the sign-in from browsers (ADR-0303). A loop whose calls are refused shows on **ExchangeClientRefusalsSpike** instead. |
| **KeycloakEventMetricsUntagged** | Keycloak counts refresh events but none carries `client_id`, so the two surge alerts above match nothing. Check that the rendered `keycloak.env` still has `clientId` in `KC_EVENT_METRICS_USER_TAGS` and the `oauth2_device_*` events in `KC_EVENT_METRICS_USER_EVENTS` (the compose defaults); a host `basetool.env` override wins over them. |
| **ExchangeDpopProofsFailing** | Exchange clients keep presenting DPoP proofs the gateway refuses — invalid, replayed or for another key (REQ-XCH-006). A misimplemented client or a replay attempt; nonce challenges do not count. |
| **ExchangeDpopProofLimitSustained** | For 15 minutes the gateway refused more than 3 exchange proofs a minute with `429 DPOP_PROOF_LIMIT` — a member's clients keep 600 live proofs (about 20 requests a second); a single burst cannot fire it. The refusal carries no client, so find it by `sum by (client_id) (rate(basetool_ingest_exchange_refused_total{reason="rate_limited"}[10m]))` and the Exchange dashboard's per-client panels; contact the author, and suspend the client under *Administration → Verbundene Anwendungen* if it does not stop (REQ-XCH-028). A suspected stolen token: suspend first, then ask the member to disconnect the installation. Raise `app.exchange.limits.dpop-proofs-per-member` only for a client with a registry `requestsPerMinute` far above the default (REQ-XCH-006). |
| **IngestDpopReplayCacheFull** | The DPoP `jti` replay cache of one path scope (`exchange` / `other`) holds its total cap (`app.exchange.limits.dpop-proofs-total`, 100 000) and refuses every new proof there — on `exchange` with `503 SERVICE_UNAVAILABLE` and `Retry-After` (which `IdentityProviderUnavailable` leaves out); on `other` with `401`. Each member is capped on its own (600 live proofs), so this takes many members at their cap — check `basetool_ingest_dpop_replay_refused_total{reason="member_cap"}` and the per-IP limiter before raising the cap (REQ-XCH-006). |
| **ExchangeRelayHeaderForged** | `X-Exchange-Client` / `X-Exchange-Capabilities` keep arriving from something other than the gateway acting for a member on an exchange path — somebody is trying to borrow an external client's attribution or capabilities (REQ-XCH-010). The correlationId in the backend log names the request. |
| **ExchangeGateRefusing** | The backend's `ExchangeGate` has refused exchange requests the gateway let through for 15 minutes (`reason` label). Gateway and backend disagree about the registry or a client revocation — check `ExchangeMirrorWriteFailed` and the gateway's registry cache; `revocations_unreadable` means the backend could not read the revocation mirror in `redis-shared` and answered `502`. |
| **ExchangeDepartureIncomplete** | A departed member's exchange access could not be fully ended — a revocation, a consent removal or the Keycloak logout failed, and the step is not retried. End the member's sessions and consents in Keycloak by hand (REQ-XCH-008). |
| **ExchangeBulkUndoFailed** | An admin's bulk undo under *Administration → Verbundene Anwendungen* ended `FAILED`: the members it processed are undone, the others still carry the client's changes. Open the run's details on the admin page for the members marked as failed, check the backend log for the run id, and start the undo again once the cause is fixed — it only touches what is not undone yet (REQ-XCH-034, ADR-0227). |
| **ExchangeRemoveSpike** | One registered client (`client_id`) removed more than 100 blueprints, stock lots, ships or org-stock entries (each book-out, sale and move into another pool counts) across its members in an hour — the per-member guard does not catch a faulty release spread over many members. Suspend the client, then let the members undo (REQ-XCH-028). |
| **ExchangeOrgStockRejectionSpike** | More than 50 org-stock ops of one client were rejected in an hour (`basetool_exchange_writes_total{resource="org_stock",outcome="rejected"}`): pools the member is no Logistician of, personal or foreign entries, stale versions, unknown holders, earmarked or offered stock, invalid earmarks. A client ignoring the per-op reasons or probing other pools; check its writes and consider suspending it (REQ-XCH-045). |
| **ExchangeGuardStorm** | The mass-change guard held back more than 10 distinct change sets of one client in an hour, the org stock's held per writer and pool included; members get many confirmation links. Resends of a batch that still waits for the member are not counted here (ADR-0281). Check the client's writes and consider suspending it (REQ-XCH-021, REQ-XCH-046). |
| **ExchangeHeldBatchResent** | One client resent a held batch more than 10 times in an hour while it still waited for the member. The gateway answers each resend with the same confirmation link and relays nothing; the client ignores the contract. Tell its author (REQ-XCH-021, ADR-0281). |
| **ExchangeInstallationSurge** | More than 20 new installations of one client in an hour, and more than three times its busiest hour of the seven days before the last day — a release day or a promotion, or a device-code phishing wave / leaked client. A growing audience raises the baseline, so only a wave beyond the client's recent peak fires; silence it in Alertmanager while a known promotion runs. Check the notifications and the admin page (REQ-XCH-007). |
| **ExchangeUnknownClient** | The gateway keeps refusing valid tokens of a Keycloak client the registry does not list (`client_id="unregistered"`): register it deliberately or remove it from Keycloak (REQ-XCH-003). |
| **NotificationExecutorRejected** | The notification executor refused after-commit callbacks even after the 30 s wait for room, so those notices were never created (REQ-NOTIF-029). Read the ERROR lines `rejected a task` in the backend log; a stalled database keeping the four notification threads busy is the usual cause. |
| **NotificationCreationFlood** | More than 2000 inbox rows in 15 minutes. `sum by (notification_type)(increase(basetool_notification_created_total[15m]))` names the type, `basetool_notification_timed_produced_total` the timed producer, if one is flooding (REQ-NOTIF-029). |
| **UserSyncZeroItems** | User sync succeeds but processes zero users (Keycloak returned an empty roster) — local accounts will drift. Check Keycloak reachability and the sync path. |
| **KeycloakSyncFetchFailing** | The Keycloak Admin-API roster fetch threw in the last 6 hours and was swallowed into an empty roster: the user sync reports success with zero users while local roles drift — departed members keep access. Check Keycloak reachability from the backend and the sync log; pairs with `UserSyncZeroItems`. |
| **UserSyncPerUserFailure** | The user sync skipped accounts that threw during reconciliation; they keep their last local roles until a run succeeds. The backend log names the account id and the cause; a repeating id is permanent — a duplicate Discord identity is the known cause (`UserDiscordLinkCollision`). |
| **UserDiscordLinkCollision** | One Discord identity is reachable from two accounts, so the link could not be written to the second — one member has two accounts. Consolidate them in the member administration (the duplicate folds into the survivor). Repeats every sync until then; the log names both account ids. |
| **UserCallsignCollision** | A login with an unknown subject met an existing account holding the same callsign, so a new pending registration was created. Resolve it in the registration queue (the row carries the duplicate-callsign marker) by an explicit merge — never by approving a second account for one member. |
| **IngestHandoffErrors** | The ingest gateway is failing requests (`reason` label): `staging_unavailable` — `redis-shared` refused a staged draft or change set (see `IngestStagingUnavailable`); `internal` — an unexpected `500`, whose stack trace is in the gateway log. Relay failures to the backend are `ExchangeRelayFailing`'s. |
| **IngestStagingUnavailable** | The gateway could not park a client's draft or held-back change set in `redis-shared`. Check the `redis-shared` unit and the gateway's Redis configuration — the backend itself is fine. |
| **IngestAudienceGateOff** | The gateway's JWT audience check is off (`basetool_ingest_gate_enforcing{gate="audience"}` = 0), so any valid realm token passes its decoder. Set `BASETOOL_INGEST_EXPECTED_AUDIENCES=basetool-ingest` (**never** the backend's audience; the `exchange.*` client scopes stamp it) per `docs/archive/INGEST_KEYCLOAK_SETUP.md` step 7a, re-render `env.d`, restart `ingest`. The startup log's `Audience gate` line shows the posture. |
| **IngestServiceAccountTokenFailing** | The gateway's own client-credentials grant against Keycloak has failed for 10 minutes: every exchange relay fails, and the client cannot tell the member why. Check `BASETOOL_INGEST_SERVICE_ACCOUNT_CLIENT_ID` / `_SECRET` / `_TOKEN_URI` in the rendered `env.d/ingest.env` (without printing the secret) and Keycloak reachability from the gateway. |
| **IngestAuthFailureSpike** | The gateway rejects presented tokens (`reason="invalid_token"`: expired, wrong issuer or audience, bad signature) at an elevated rate on one `path_scope` — `exchange` is the exchange routes, `other` every other path. Normally zero; possible token guessing, or a client sending stale tokens. Split with `sum by (reason, path_scope) (rate(basetool_ingest_auth_failures_total[5m]))`. |
| **IngestUnauthenticatedFlood** | More than 60 credential-less requests a minute on one `path_scope` for 15 minutes — scanning or a looping client, not credential guessing. Check `basetool_bot_blocked_total` and the per-IP rate limiter before widening anything. |
| **IngestPayloadRejectedSpike** | The gateway refuses oversized `/exchange` bodies (`413`) at an elevated rate — oversized-body probing against the public surface, or a misconfigured client. Read the source addresses in `{app="edge"}` for `ingest.profit-base.online` and check the fail2ban jails (`{app="host-fail2ban"}`). |
| **OnBehalfOfRefusedSpike** | The backend keeps refusing an `X-Ingest-On-Behalf-Of` header from a caller that is not on the gateway allowlist (`reason="not_a_gateway"`). Either `BASETOOL_INGEST_GATEWAY_CLIENT_IDS` does not match the gateway's real client id — then uploads fail too — or somebody is probing for impersonation. Check the gateway's own token first, then the access log for the source. |
| **ActingMemberNotLiveRefused** | The gateway keeps naming a member the backend will not act for — unknown locally, or gone from the last Keycloak roster. Usually an offboarded member's connected application still running: find them by the correlationId in the backend log. If the refused subjects vary, somebody is enumerating user ids; the source is in the access log. |
| **OnBehalfOfWithoutAuthenticatedCaller** | For 30 minutes `ActingMemberFilter` refused on-behalf-of requests that reached it with no authenticated caller. If uploads fail too, suspect the security filter order (`SecurityConfig` against ADR-0129) or silent authentication failures; if they work, an unauthenticated caller is sending the header — check the access log. |
| **ApiUnknownClient** | A token whose `azp` names no known client drove `/api/**` for 10 minutes. Either a first-party client was added to the realm without `app.monitoring.api-clients.known-client-ids`, or something unapproved uses the API — identify it from Keycloak's client sessions and the frontend's and gateway's access logs. The label stays `other` by design. |
| **OptimisticLockConflictSpike** | A likely locking regression. Check recent deploys; look for a coarse lock or a missed `data-version` propagation on the affected surface. |
| **IdentityProviderUnavailable** | The app is re-mapping unreachable-Keycloak-JWKS failures to 503. Check Keycloak reachability / DNS before 5xx surfaces to users. The ingest gateway's 503 for a full DPoP replay store is subtracted (its auth-failure reason `dpop_store_full`); `IngestDpopReplayCacheFull` covers that. |
| **Http5xxRateHigh / HttpLatencyP95High / LogbackErrorSpike** | One application returns more than 1 % 5xx, answers its p95 slower than 2 s, or logs ERRORs above 0.2/s, for 10 minutes. Check the last deploy first, then the application's ERROR lines in Loki (the `level` label) and dashboard `03`; a matching `CircuitBreakerOpen` or `HikariPoolPending` names the dependency. |
| **QuickAccessSearchSlow** | The quick access's entity search (`/quick-access/search`) answered slower than 1 s at p95 for 10 minutes. Each entity type is asked in parallel and capped at 2 s, so one slow backend list read drags the answer: `sum by (kind, outcome) (rate(basetool_quick_access_search_total[10m]))` names the type that times out or fails; check that type's list endpoint on dashboard `03`. |
| **NavigationEndpointsErroring** | More than 5 % of the navigation preference and dashboard requests (`/api/v1/navigation/*` on the backend, `/navigation/*` and `/dashboard/*` on the frontend) failed with a 5xx for 10 minutes. Pages keep rendering with the defaults and the stars off, but favourites, hidden pages and the dashboard layout cannot be saved, and a failing widget shows its own error. `sum by (application, uri, status) (rate(http_server_requests_seconds_count{uri=~"/api/v1/navigation/.*\|/navigation/favourites\|/dashboard/.*", status=~"5.."}[10m]))` names the failing route; look in the backend log for the correlation id, then at the connection pool on dashboard `03`. The meters `basetool_navigation_preference_writes_total` (outcome `error`) and `basetool_navigation_personalised_accounts` are on dashboard `07`. |
| **JvmHeapHigh / JvmGcOverheadHigh** | The heap has been above 90 % of its max, or GC pauses have taken more than 20 % of wall time, for 10 minutes — the collector is thrashing and latency degrades. Read the heap and allocation panels on `03`; a steady climb after a deploy is a leak, not a sizing problem. |
| **JvmThreadsHigh** | More than 1638 live threads — 80 % of the JVM containers' `PidsLimit=2048`. At the cap the JVM cannot create native threads (`JvmNativeThreadExhaustion`). A steady climb is a thread leak: take a thread dump (`jcmd <pid> Thread.print` through `podman exec` — a gated write on production) or compare the thread-state panels on `03`. |
| **JvmNativeThreadExhaustion** | **CRITICAL.** A JVM logged `pthread_create failed` / `unable to create native thread`: its container hit the pids cap and the app is failing. Restart the service to recover, then find the leak — `ContainerPidsHigh` and `JvmThreadsHigh` are the leading signals. |
| **JvmFileDescriptorsHigh** | More than 85 % of the file-descriptor limit for 10 minutes — an FD leak (unclosed sockets or files). Investigate before the JVM starts failing to open sockets. |
| **HikariPoolPending / HikariConnectionTimeouts** | Threads wait for a database connection, or a request waited ~30 s for one and failed. Look for a slow query holding connections (`pg_stat_activity`) before enlarging the pool; `PostgresLongTransaction` is often the cause. |
| **CircuitBreakerOpen** | A Resilience4j circuit breaker (`application` / `name` labels — the frontend's backend client, or in `basetool-ingest` `exchange` for the exchange relay) is open: its downstream, usually the backend, is failing. Check the backend first; the breaker closes on its own once calls succeed. |
| **BulkheadNearSaturation** | A bulkhead (`name` label) has had fewer than 5 free slots for 10 minutes; in the frontend, page renders are about to queue behind the parallel backend fan-out. Check backend latency and concurrent load. The gateway's `exchangeLargeChangeSets` bulkhead is left out: it has four slots by design and alerts as **ExchangeLargeChangeSetsBusy**. |
| **PurchasingSettlementOverdue** | A purchasing deal has been past its settlement date for 3 days (`basetool_purchasing_settlements_overdue` above 0). The delegate, the governing leadership and the bank management got the one-off notice; open the deal list filtered to overdue deals and chase the settlement (REQ-PUR-018). Warning severity, `keep_firing_for: 1h`. |
| **RetryRateElevated / BackendCallFailureSustained** | Frontend→backend calls succeed only after a retry (above 0.2/s), or keep failing (above 0.5/s), for 10 minutes while the breaker may still be closed. Check backend health and the frontend→backend network path. |
| **FrontendBackendFanoutHigh** | The frontend made more than 10 backend calls per inbound request for 15 minutes — a page or fragment lost its read gating. Check recent frontend controller changes for an ungated backend fan-out. |
| **HttpUriTagCapNear** | An application reports 900 distinct `uri` values on `http.server.requests` or `http.client.requests` (`meter` label), 90 % of its `max-uri-tags` cap of 1000. Past the cap Micrometer drops every new route without a metric, so it silently leaves the 5xx and latency alerts. Raise `management.metrics.web.*.max-uri-tags` in the module's `application.yml` together with `UriTagCapacityTest`, or find the raw path leaking into the tag. |
| **CacheSizeEvictionsHigh / CacheHitRatioLow** | A cache (`cache` label) evicts live entries at its size cap, or serves under 50 % hits at real traffic. Raise the cap or find the key explosion (an unbounded pageable-keyed cache); otherwise the database is re-hit. |
| **HealthContributorHanging** | A Spring Boot health contributor took more than 10 s; readiness and the container health check (5 s timeout) fail while the app looks alive. The log line names the contributor — usually Redis or the database behind it. |
| **FrontendKeycloakBackchannelFailing** | The frontend logs a sustained rate of `PrematureCloseException` against Keycloak's token endpoint — refresh grants are lost and logins may fail. Check the frontend→Keycloak path (the internal alias, the edge) and the re-auth rate on `07`. |
| **AccessDeniedSpike** | 403 access-denied at an elevated rate — possible authorization probing or a permission gate broken by a deploy. |
| **SecurityExpressionEvaluationFailed** | Any `basetool_security_expression_failures_total` increase in 10 minutes: a `@PreAuthorize` expression could not be evaluated, so that operation answers `400 ILLEGAL_ARGUMENT` to every caller. `kind="evaluation"` is a bean or method the context lacks (a renamed security bean), `kind="other"` an expression without a decision. A deploy defect — the WARN line of the 400 names the expression (REQ-OBS-020). |
| **BackendAuthFailureSpike** | The backend rejects presented tokens (`reason="invalid_token"`) at more than 0.05/s for 10 minutes — possible token guessing. Split with `sum by (reason) (rate(basetool_auth_failures_total{application="basetool-backend"}[5m]))`; `no_credentials` is the ordinary background and counts elsewhere. |
| **BackendUnauthenticatedFlood** | More than 18 credential-less requests a minute on the backend for 15 minutes; its floor is 2 a minute from the internal TLS probe. The backend is internal-only, so this is the frontend or ingest looping without a token. Find the caller in `basetool_api_client_requests_total` and check whether `basetool_ratelimit_rejections_total` is already absorbing it. |
| **RateLimitRejectionSpike** | One application rejects more than one request a second through its rate limiter for 10 minutes. Find the source (`{app="edge"}`) and decide whether it is abuse or a limit too tight for a real client; `RateLimitRejectionRatioHigh` gives the ratio. |
| **RequestBodyRejectedSpike** | The backend refuses oversized JSON bodies (`413`) on a capped import path at an elevated rate — memory-DoS probing of the refinery import, or a client bypassing the frontend's proxy cap. Read the source in `{app="edge"}`. |
| **PendingApprovalBlockSpike** | Pending-approval 403s at more than 0.2/s for 10 minutes — more than the occasional pending account; likely an authorities-converter or approval-sync regression leaving approved members with only `ROLE_PENDING_APPROVAL`. Check the last deploy and the user sync. |
| **NoRoleBlockSpike** | More than three distinct accounts refused with `403 NO_ROLE` in 15 minutes (REQ-SEC-053). One or two is an admin who has not assigned a role yet; more is a mass withdrawal or lost role rows — check the role audit trail and `basetool_user_role_changes_total` (REQ-SEC-088). |
| **TermsConsentRolloutStalled** | At least three members have been refused by the consent gate for an hour and nobody accepted in two hours — the consent path is broken and they are locked out of the tool and the extractor. Check `/admin/terms` and the frontend log for failures on `POST /terms/accept`. |
| **AuditSilenceAnomaly** | An audited area has gone unexpectedly quiet. Verify the audit pipeline is recording; a silent area may mean logging broke, not that activity stopped. Carries `keep_firing_for: 15m` so a restart window (a release, a heal, a `backup.sh --quiesce` run) does not produce a RESOLVED + FIRING pair. |
| **AuditDomainSilenceAnomaly** | One audit domain recorded nothing for 30d while others stay active — it may have lost its audit wiring (REQ-AUDIT-001). Check the domain's `auditRecorder.record` calls. `ROLE`/`PERSONAL_INVENTORY`/`MARKET`/`HANGAR`/`BLUEPRINT`/`CONNECTED_APPS`/`SUPPLY`/`PURCHASING`/`CATALOGUE`/`PATCH_CHANGE` are excluded; review their volume on the `07` per-domain tables. Same `keep_firing_for: 15m` hold. |
| **BankAuditSilenceAnomaly** | The bank audit trail recorded nothing for 60d while the backend is up. Verify bank mutations still write `bank_audit_event` rows. Same hold. |
| **RegistrationApprovalOverdue / BankBookingApprovalOverdue** | An approval queue is aging past SLA. Notify the approvers; clear the backlog. |
| **DeletionRequestOverdue** | A member's Art. 17 erasure request has been pending more than 14 days. Art. 12(3) gives one month, so this is a warning with headroom: decide it in Administration -> Löschanträge. A refusal needs a written reason (REQ-SEC-061). |
| **UserDeletionUnfinished** | An account has been gone from Keycloak for more than 7 days while its local row is still there. Finish it in Administration -> Mitglieder (REQ-SEC-059). Service-account rows (`service-account-%`) are excluded. |
| **DeletedAccountsBack** | Accounts in the erasure register have an account row again for 30 minutes, usually after a database restore, and the `erasure_register` job has not deleted them. Check the job's log and `ScheduledJobStale`; keep frontend and ingest stopped after a restore until the gauge reads 0 (REQ-DATA-048, `docs/backup.md`). |
| **AccountErasureKeycloakDeleteFailed / AdminAccountAutoActivated** | An erasure deleted the local data and not the Keycloak account, or an account earned `Admin` at login as a bootstrap subject, with no admin's decision behind it. The remedy is manual; the paired audit row carries the account id the Keycloak console needs. |
| **AdminOtpMarkerOutOfStep** | The backend could not map or remove the Keycloak realm role `Admin` (the admin-OTP marker), or the last roster sync left a mismatch it could not repair; an admin without the marker is not asked for a second factor. Read the backend log for `Admin-OTP marker`, fix Keycloak's reachability, `backend-service`'s `manage-users` or the missing realm role, then press *Jetzt synchronisieren* (REQ-SEC-082). |
| **P4kImportStuck / P4kImportRunningStuck / P4kImportFailed** | A P4K import has been PENDING > 6h (the worker is wedged), RUNNING > 3h (the worker is wedged or the job's end could not be recorded; a restart marks it FAILED), or reached FAILED in the last 24h. Check the backend log and the job list. |
| **JobOrderStale / RefineryOrderStale / OperationStale** | A work-queue item has been open past its baseline (job order > 180d, refinery order / operation > 90d). Close, reassign or cancel it. |
| **MailDeliveryFailing** | Outgoing SMTP mail is failing (>2/h). Check the relay and the backend log. |
| **MailDroppedConfigDrift** | Mail is enabled but going nowhere (`dropped_no_host` / `dropped_no_sender`). The deliberate `APP_MAIL_ENABLED=false` kill switch is excluded, so switching mail off on purpose never pages. |
| **SsePushChannelDead** | Zero live SSE connections while the frontend serves real page traffic — the notification push channel is down. Check the edge for response buffering on the stream endpoints and the relay. |
| **LiveSyncRelayDropsSustained** | The live-sync relay dropped >3 frames/h on one `topic_class`/`reason`, sustained 15m. `throttled`/`topic_throttled` = a client or room over its bucket; `send_failed` = sockets breaking mid-write (edge WebSocket timeouts); `topic_cap` = a client subscribing past its cap; `authorize_saturated` = subscribes failing **open** — security-relevant. |
| **LiveSyncRedisFanoutBroken** | The live-sync or notification fan-out has failed to publish to `redis-shared` for 10 minutes; cross-instance delivery silently degrades to single-instance. Check `redis-shared` reachability and the services' ACL channel grants for `basetool:livesync:changed` / `basetool:notify:published` ([`docs/deployment.md` → *The Redis ACL*](../docs/deployment.md#the-redis-acl)); `RedisAclDenials` fires beside it when the grant is the cause. |
| **LiveSyncSectionKeySkew** | A section key is broadcast that the relay's accept-list does not know (REQ-FE-010). Check what the last frontend deploy changed; raise `LiveSyncWebSocketHandler` to DEBUG to see the rejected key. |
| **FrontendLoginBroken** | Repeated OAuth2 `provider_error`s with zero successes — login is likely broken at the token-exchange step. Check frontend logs and Keycloak reachability from the frontend. `invalid_state` / `other` dominating on dashboard `07` is bot noise. |
| **SseRelayPoolNearSaturation** | The frontend holds more than 800 of its 1000 notification SSE relay slots for 10 minutes; past 1000 the next viewer's push is dropped without an error. Check the concurrent viewers and streams per user before raising the `frontend-sse-pool` size. |
| **SessionEvictionSpike** | More than 3 concurrent-session evictions per hour, sustained — a session registry holding dead sessions against the cap. Compare the registry against the live keys in `redis-session` and correlate with `ActiveSessionsRunaway`. |
| **SessionValueDropsSustained** | Unreadable session values dropped at >20/15m for 30m. The frontend WARN from `SessionAttributeDiagnosticMapper` names the attribute and the type id. A decaying burst after a deploy is a backlog repairing itself; a held rate means something is still *writing* an unreadable value (REQ-SEC-049, REQ-SEC-050). Do **not** raise the threshold. |
| **SessionUnmappableSustained** | More than 20 session hashes per 15 minutes lack a required field, for 30 minutes; those members are signed out. The frontend WARN from `SessionAttributeDiagnosticMapper` names the field. A burst after a `redis-session` restart, an AOF truncation or a session purge decays on its own; a climbing rate means hashes are lost in volume, and the whole active population at once means the session wire format broke (REQ-SEC-063). |
| **SessionTypeOutsideAllowList** | A session value names a class outside `SessionTypeAllowList` (the frontend WARN names it once per lifetime). `mode=report`: nothing broke, but enforcing would drop it — add a legitimate class to the list and keep reporting until this stays silent. `mode=enforce`: the attribute was refused, correct for a foreign class and a defect for a legitimate one (REQ-SEC-067). |
| **RedisFanoutUnsubscribed** | A cross-instance pub/sub container (`fanout="notifications"` on the backend, `fanout="livesync"` on the frontend) has not been listening for 10 minutes; the service stays healthy while cross-instance delivery is dead. Check the `redis-shared` unit and the service's `net-redis-*` network. |
| **CsrfRejectionSpike** | CSRF rejections >0.1/s for 15m — likely a CSRF-wiring regression. Check recent security/template changes. |
| **ClientErrorSpike** | The browser error beacon reports one `kind` at >20/h and >3x its 24h average; a `csp_violation` counts only with `code_origin` `self` (our own code, which always names its source file), so extension, browser-translation and injected code without a source file (`inline`) never wakes anyone. Check the last frontend deploy; raise `ClientErrorReportController` to DEBUG for the message and script URL (for `csp_violation` read `basetool_client_csp_violation_total` by `directive` and `code_origin` first, dashboard `07` panel 85 — `code_origin="extension"` is a browser extension, not our code; the DEBUG line then adds the blocked origin; a Trusted Types sink shows as `require-trusted-types-for Element innerHTML`, an unlisted policy as `trusted-types <name>`, ADR-0239). |
| **DiscordPrecheckUnauthorizedSpike / DiscordPrecheckDisabledOnProd** | The Discord precheck is answering 401 at an elevated rate (secret guessing), or 503 with a blank secret (config drift — the SPI then fails open). |
| **RateLimitRejectionRatioHigh** | More than 1% of rate-limit evaluations on one module/bucket are rejected. Check the source and whether the limit needs tuning. |
| **KeycloakLoginErrorSpike / KeycloakErrorRateHigh / KeycloakEventMetricsAbsent** | Failed logins jumped, Keycloak is logging ERRORs (check the fail-open Discord SPI path first), or the event counter is missing while Keycloak serves token traffic (check `KC_METRICS_ENABLED=true` in `basetool.env` — the generated template defaults it to off). For the spike, `sum by (error) (rate(keycloak_user_events_total{event=~"login\|identity_provider_login", error!=""}[5m]))` names the cause: `invalid_user_credentials` points at password guessing, `cookie_not_found` at abandoned Discord logins (REQ-SEC-071). Keycloak has no `*_error` event names; a failure carries the base event name and a non-empty `error` label. |
| **KeycloakBackendTruststoreUnreadable** | A Keycloak start could not load the truststore of the Discord account-existence precheck (`{app="keycloak"} \|= "Failed to load the backend truststore"`), so the precheck fails open and colliding first logins land PENDING (REQ-SEC-022). The line is written once per start, so the alert holds for 30 minutes. Check that `keycloak.container` mounts `/etc/basetool/secrets/tls/truststore.p12` at `/run/secrets/internal-truststore.p12` and that the file exists and opens with `INTERNAL_TLS_TRUSTSTORE_PASSWORD` (else `SERVER_SSL_KEY_STORE_PASSWORD`), then restart keycloak — a full-app restart. The wording is pinned in `scripts/check-loki-rule-signatures.py`: a change to the SPI's log message owes the recorded line there. |
| **KeycloakAccountExistenceProbeFailing** | A Discord first login could not complete the account-existence precheck (`{app="keycloak"} \|= "Account-existence probe could not reach the backend"`), so it went through unchecked (REQ-SEC-022); fires for an hour. The line names the cause: `SSLHandshakeException` / `PKIX path building failed` means the truststore loaded but does not trust the backend's leaf — compare `/etc/basetool/secrets/tls/truststore.p12` with the CA that signed `backend.p12`; a timeout or refused connection during a backend restart is transient. Wording pinned in `scripts/check-loki-rule-signatures.py`. |
| **JvmStartupCacheRejected** | A backend, frontend or ingest JVM refused the AOT cache baked into its image and started without it (`{app=~"(backend\|frontend\|ingest)-stdout"} \|~ "Unable to use AOT cache"`). The service is up, only slower to start. The usual cause is a `-XX:UseCompactObjectHeaders` in `JAVA_TOOL_OPTIONS` / `BASETOOL_EXTRA_JAVA_OPTS` that differs from the image's (ADR-0180 rollback lever); expected while that lever is pulled on purpose, otherwise align the flag or rebuild the image (REQ-OPS-030, ADR-0209). |
| **SshPasswordLoginOnKeyOnlyHost** | **CRITICAL — possible compromise.** Treat as an intrusion: review auth logs, lock the account, rotate keys. |
| **SshFailedAuthSpike** | Failed SSH auth surge, rejected keys (`authenticating user … [preauth]`) included. Check source IPs on the *SSH / host auth* dashboard; its fail2ban panels show whether the jail banned them. |
| **SshRootLoginAccepted** | A successful **root** SSH login. Once root is locked (REQ-OPS-052) sshd refuses root, so this means the access policy was changed or bypassed — treat it as compromise (review auth logs and `ausearch -k sshd-config`, rotate keys). Before the lock it is the operator's own session. |
| **SudoAuthFailure** | A `sudo` failure on the host: a wrong admin password, an account without a grant, or a command outside the deploy bridge. A mistyped password of your own lands here too; anything else — investigate the source and session. |
| **AuditdSshTamper** | An auditd watch hit inside `/etc/ssh/sshd_config(.d)` or `/root/.ssh`. Confirm the acting `auid`/`comm` was you. The watches are directory-wide, so a `known_hosts` append by an outbound `ssh` lands here too — attribute it (`ausearch -k sshd-authkeys`) before treating it as tampering. |
| **EdgeServerErrorSpike / EdgeRateLimitSpike** | 5xx or 429 spike at the edge. Read `{app="edge"}` in Loki: upstream health and recent deploys for 5xx, source addresses for 429. If every line carries the same bridge address, the edge has lost the real client address (the PROXY-protocol trust list, ADR-0187) and the rate limiter sees one client. |
| **EdgeActuatorDenyBroken** | **CRITICAL.** A public app host no longer answers 404 on `/actuator/*`. The deny is `location /actuator { return 404; }` in `docker/edge/conf.d/*.conf.template`; check what the last release changed there and whether the running edge carries it. |
| **EdgeForceSslRedirectBroken** | Port 80 of a public vhost stopped redirecting to HTTPS. Check the port-80 server blocks in the edge templates and the front end. |
| **EdgeHstsHeaderMissing** | The first response lost its `Strict-Transport-Security` header. Check the app security config and the edge for a header-stripping change. |
| **EdgeMembersOnlyRedirectBroken** | **CRITICAL.** `/missions`, `/operations` or `/orders` stopped redirecting an anonymous browser navigation to the login — member data may be public. Check the edge cache/`location` rules and the frontend's security chain. |
| **EdgePublicSurfaceNot200** | A page that must stay public no longer answers 200 (REQ-SEC-052). |
| **AcmeRenewalFailing** | Every pass of the `acme` unit in the last 26h failed, at least two of them (its `acme: run/renew failed` line); the next pass that logs `acme: run/renew succeeded` clears it. `scripts/check-loki-rule-signatures.py` pins both wordings. Read lego's `ERROR` line in `{app="acme"}`; `no valid A records found` for a name means it must leave `ACME_HOSTS`. The edge keeps serving the old certificate until it expires, and `CertificateExpiringSoon` is the backstop. |
| **DeployRolledBack / DeployFailed** | A promoted release did not ship. Read why in Loki: `{app="ops-deploy"} \|~ "rolling back\|SECURITY: cosign\|health check failed\|FATAL"`, then widen to `{app="ops-deploy"}`. **Not** `journalctl -u basetool-deploy.service`: the unit appends its output to `/var/log/basetool/deploy.log`. Determine the cause before re-promoting. |
| **DeployHealthRestartFailing** | The deployed release could not be restored: a container runs the target image but is unhealthy and the targeted restart will not stick, or (since 2026-09-25) a re-apply of the deployed release — a drift re-apply after a missing container or a wrong image, or (since 2026-09-26) an operator's `deploy.sh --reapply` — did not bring it up; it is retried after 300 s, doubling to 1 h. A runtime fault, deliberately not a rollback: the rollback anchors still name the release before it. `{app="ops-deploy"} \|~ "health drift\|re-appl\|did not come up"` names the service(s). |
| **DeployHeartbeatStale** | No tick has found the stack at target and healthy for over an hour (or the heartbeat was never written): the deployer stopped, is stuck on its lock, aborts before writing, or is deliberately skipping. `systemctl list-timers basetool-deploy.timer`, `systemctl status basetool-deploy.service`, then `{app="ops-deploy"}` for the last tick. A gated stateful-infra change and a post-rollback backoff also stop it — `DeployConfigBlocked` / `DeployRolledBack` name those. |
| **DeployConfigBlocked** | A deploy was blocked on a stateful-infra guard. `{app="ops-deploy"} \|~ "CARVE-OUT"` names the image pin that tripped it. Run the documented stateful-infra upgrade ([`docs/deployment.md`](../docs/deployment.md)), then re-run `deploy.sh --force`. |
| **GhcrPullTokenExpired / GhcrPullTokenExpiring** | The GHCR pull token's recorded expiry has passed or is <14d away; a lapsed token stops every deploy at the registry login. Rotate it and update the `.expiry` sidecar ([`docs/deployment.md`](../docs/deployment.md)). The account name in `{app="ops-deploy"} \|~ "logging in to"` is masked (REQ-OBS-004). |
| **BackupStaleOrMissing** | No successful backup for 26h, or the metric is absent. `{app="ops-backup"} \|~ "FATAL\|WARN"` carries the abort reason; an empty stream means the unit never fired (`systemctl list-timers basetool-backup.timer`). See [`docs/backup.md`](../docs/backup.md). If the log shows `403 Forbidden` from rclone, the store's edge has blocked the host — see *The store's edge blocks the host* there. |
| **BackupRetentionNotApplied** | The repository holds more snapshots than `BASETOOL_KEEP_DAILY + BASETOOL_KEEP_WEEKLY + BASETOOL_KEEP_MONTHLY`, so `restic forget` is not removing what it should and every run reads more from the store. `{app="ops-backup"} \|~ "retention\|snapshots kept"`; `backup.sh --dry-run` lists the snapshots and their paths. |
| **RestoreDrillStaleOrMissing / RestoreDrillArtifactNotRestorable** | No successful drill for 8 days (one weekly drill missed; 35 days until 2026-09-22), or one artifact did not restore. `{app="ops-restore-drill"} \|~ "FATAL\|WARN"`, filtered on the artifact from the alert label. A non-restorable artifact means backups are unverified — fix before relying on them. See the restore-drill section below. |
| **HostScriptDrift** | A script the role installs under `/opt/basetool/scripts` is not the deployed release's (`differs`) or is absent (`missing`); the `file` label names it. `{app="ops-deploy"} \|~ "host scripts:"` lists them. Scripts reach a host only through the role: run it from the release's tag with `--tags deploy,scripts` ([`docs/deployment.md`](../docs/deployment.md) → *Before a promotion: the host scripts*). A stale `deploy.sh`, `lib/` or `render-env-d.py` also makes the next release be refused (`HOST SCRIPTS:`, `DeployFailed`). |
| **HostScriptsCheckStale** | No tick compared the host scripts with a release manifest for 12h, or the metric is absent — on a host with a deployed release that means its `deploy.sh` predates the check and is stale. Run the role from the release's tag. Also absent while the deployed release carries no `host-scripts.sha256`, and stale while the deploy timer is stopped. |
| **EdgeConfigNotLoaded** | The edge configuration or a certificate changed and `deploy.sh` could not load it: nginx refused the rendered configuration (the edge keeps serving the one it has loaded), or the fallback recreate failed. `{app="ops-deploy"} \|~ "edge:"` quotes nginx. Fix the configuration in the repository and promote it; do not recreate the edge by hand while nginx refuses it — a new edge would not start (REQ-OPS-061). |
| **ContainerCleanupStaleOrMissing** | The weekly cleanup job is overdue. `{app="ops-cleanup"}` over 10d shows the last run; an empty stream means the timer never fired. |
| **PrometheusTsdbApproachingCap** | Prometheus TSDB nearing the 40GB / 180d cap. Verify retention and disk; investigate label cardinality if growth is abnormal. |
| **AlertmanagerNotificationsFailing** | Alertmanager cannot deliver. Check its log (`{app="mon-alertmanager"}`) and the receiver config. E-mail is the only alert channel, so when SMTP is what is broken this alert cannot reach you either; it then shows only in Grafana and in the Alertmanager UI, while the `Watchdog` heartbeat still proves the plane itself is alive. |
| **PrometheusConfigReloadFailed / AlertmanagerConfigReloadFailed / AlloyConfigReloadFailed / BlackboxConfigReloadFailed** | A config load failed and the component runs the last-good config. Run the matching lint (Local validation below) and re-deploy. **`alloy validate` exits 0 even when it fails** (1.19.2, measured 2026-09-20) — read its output, not `$?`. |
| **AlertmanagerConfigNotRendered** | The running `alertmanager.yml` was not rendered from the template the deployed release carries, or the render was never stamped: `basetool_alertmanager_template_info` (written by `deploy.sh`) and `basetool_alertmanager_config_rendered_info` (written by the render recipe) name different hashes, or the second is missing. Routing, grouping and repeat intervals from git are not live. Re-render per *Re-rendering the Alertmanager config* below; the recipe's last step writes the stamp. |
| **PrometheusConfigStale** | The on-disk Prometheus config is newer than the last successful load, and `deploy.sh`'s self-heal is not converging. Check that `basetool-deploy.timer` runs and `BASETOOL_MONITORING_ENABLED=true`, then `${SYSTEMCTL} restart prometheus.service`. |
| **MonitoringReconcileDisabled** | The monitoring units run but `BASETOOL_MONITORING_ENABLED` is not `true`, so config changes never reach them and `PrometheusConfigStale` cannot catch it. Set `BASETOOL_MONITORING_ENABLED=true` in `/etc/basetool/basetool.env` — `deploy.sh` reads that one key from it — or in an `Environment=` drop-in on `basetool-deploy.service`, which wins. To retire monitoring on a host instead, stop and disable the ten units so the gauge stops being written. |
| **PrometheusRuleEvaluationFailures / LokiRuleEvaluationFailures** | A rule fails to evaluate, so its alerts cannot fire. Check the named group for a bad expression. |
| **PrometheusNotificationsDropped / LokiRulerNotificationsFailing** | Firing alerts may not reach Alertmanager. Check the Prometheus/Loki-ruler → Alertmanager link. |
| **PrometheusTsdbProblems** | WAL corruption or a failed compaction. Check disk health/space on `/var/lib/basetool` and the Prometheus log. |
| **NodeTextfileScrapeError** | node_exporter could not parse a `.prom` file in `/var/lib/basetool/textfile` — an ops-automation, container or certificate metric may be stale. |
| **AlloyComponentUnhealthy** | An Alloy component is unhealthy. `journalctl -u alloy.service --since -1h`; the component graph is on Alloy's UI at `:12345` (host-local only). |
| **TempoReceiverSilent / AlloyOtlpReceiverSilent** | The apps report tracing on (`basetool_tracing_enabled=1`) and spans are not arriving. **Both** firing: the spans never reached the collector — on this host the usual cause is an app unit missing `AddHost=alloy:host-gateway` (the drop happens inside the app's OTLP exporter, which logs nothing). **Only `TempoReceiverSilent`**: Alloy accepts spans and cannot forward them — check `BASETOOL_ALLOY_TEMPO_ENDPOINT` in `/etc/sysconfig/alloy` and Tempo's loopback publish. |
| **TempoSpansRefused / TempoWritePathFailing** | Tempo refused spans at its receiver, or its live store failed to complete or flush blocks — traces are lost. Right after a Tempo restart with no `ContainerOomKilled` / `HostDisk*` it is the ungraceful-shutdown WAL transient and heals itself; otherwise read `{app="mon-tempo"}`, the container's memory on `02` and disk space on `/var/lib/basetool`. |
| **TempoGeneratorRemoteWriteFailing** | Tempo's metrics generator cannot remote-write service-graph samples to Prometheus for 10 minutes, so the service map goes stale. In order: the `grafana` web-auth credential Tempo sends matches the bcrypt hash in `/etc/basetool/monitoring/secrets/prometheus-web.yml`; both units were restarted after that file last changed (`${SYSTEMCTL} restart prometheus.service tempo.service` — a stale loaded hash gives `401` despite a correct password); Prometheus's remote-write receiver is on. |
| **TempoGeneratorSeriesLimited** | The metrics generator dropped series at its `max_active_series` cap in the last hour, so the service graph is incomplete. Raise the cap or add service-graph `filter_policies` in `tempo/tempo.yaml`. |
| **LokiIngestSilent / LogStreamSilent / LokiWriteFailing / LokiDiscardingLines** | Log shipping is broken or a tailed file is dead. `LogStreamSilent`'s `stream` label names the tail: `keycloak` (highest impact — the only signal for the fail-open Discord SPI gate), `backend` / `frontend` / `ingest`, `host-auth`, `host-auditd`, `host-fail2ban`, `ops-deploy`. It fires on absence of that path's `loki_source_file_file_bytes_total`, which Alloy keeps for as long as the tailer runs whether or not lines arrive, i.e. the file is not tailed at all; a quiet file does not fire it. Read the cause from Alloy first: `journalctl -u alloy.service --since -6h \| grep "final error sending batch"`, then check the drop-in binds (`systemctl cat alloy.service`), the file's group (`adm`) and `runuser -u alloy -- test -r <file>`. **`LokiIngestSilent` does not see partial silence**: if the *container* streams (`<svc>-stdout`, `edge`, `mon-*`) vanish while the file tails keep flowing, check that the journal is persistent (`ls /var/log/journal`) — the cutover-day failure. A persistent `LokiWriteFailing` with `reason="ingester_error"` naming one near-idle container is an entry older than Loki's 168h window; `stage.drop older_than = "167h"` in `container_mask` guards it — do **not** raise Loki's reject window. |
| **Watchdog** | The dead-man's switch — it **always** fires and routes only to the external healthchecks.io heartbeat. If healthchecks.io goes red, the monitoring stack or the host is down. |

**Root-cause inhibition.** Alertmanager suppresses derived warnings under their root cause so an
outage pages once: a `TargetDown` on an app scrape suppresses that app's `application`-scoped
warnings, a `BlackboxProbeFailed` suppresses that endpoint's `CertificateExpiringSoon` / `Edge*`
posture alerts, `HostDiskCritical` suppresses `HostDiskWarning` for the same mountpoint, a
`ContainerRestartLoop` suppresses that container's resource-pressure warnings (joined on `name`),
and a `TargetDown` suppresses every `instance`-scoped warning derived from that dead target.
Notifications are grouped by `alertname` only. If an expected warning is missing during an incident,
check whether its root-cause critical is firing.

**Notification cadence — e-mail only.** Alertmanager has no "acknowledged" state, so a
still-firing alert is re-sent every `repeat_interval` forever. A **warning** is one mail when it
starts and, with `send_resolved: true`, one when it clears (`repeat_interval: 720h`). A **critical**
is mailed at once and repeated **once every 24h** while it stays open, every affected target in the
same mail. E-mail is the only channel; the `Watchdog` heartbeat goes to healthchecks.io. To mute an
alert before it resolves, create a time-boxed **Silence** in the Alertmanager UI; do not shorten
`repeat_interval`.
`repeat_interval` is bounded from below by `--data.retention` (default 120h), which the unit pins at
`744h` — raise both or neither. And a merged change to the routing only takes effect after the
template is re-rendered (below): on 2026-09-10 mails arrived exactly `4h + 5m` apart because the
running process still held the retired `4h`, and in November 2026 one expiring certificate sent a
mail per blackbox job every `1h + 5m` from a file rendered before `group_by` and the 720h cadence
existed. `AlertmanagerConfigNotRendered` now says so: `deploy.sh` exports the deployed template's
sha256, the render recipe stamps the one it rendered from, and the alert fires an hour after they
differ.

**One instance, no HA cluster.** The unit starts Alertmanager with an empty
`--cluster.listen-address=`, which turns its gossip cluster off. A single instance has no peer; with
clustering on it queued broadcasts nobody received and logged
`dropping messages because too many are queued` (`component=cluster`). Running a second instance
would need a listen address and `--cluster.peer` on both.

**One edge assertion runs outside this stack**: the daily
[`edge-deny-probe`](../.github/workflows/edge-deny-probe.yml) GitHub Action asserts from a genuinely
external vantage point that the Keycloak Admin Console (`/auth/admin/`) and the `master` realm are
not reachable from the internet, that the `/actuator` and Grafana denies answer 404, and that each
host sends exactly one HSTS header (REQ-OBS-012). The internal blackbox exporter
cannot carry that signal — its traffic never arrives from a public address, and the admin allow-list
names exactly the container-network gateways. A failing run notifies via GitHub's workflow-failure
e-mail, not Alertmanager.

## Dashboard 07: navigation and quick access

Panels 92 to 96 and 108 of `07-basetool-operations.json` watch the navigation, the quick access and
the active org unit switcher (REQ-UI-032, REQ-UI-033, REQ-ORG-031, REQ-OBS-011).
`NavigationEndpointsErroring` and `QuickAccessSearchSlow` alert on the navigation and the quick
access; the switches are a usage trend without an alert.

| Panel | Query | Reads as |
| --- | --- | --- |
| 92 Navigation preference writes/hour | `basetool_navigation_preference_writes_total` by `section`, `outcome` | Writes of favourites, hidden pages, order, appearance and tab bars; a `conflict` is a stale section version, an `error` a failed write. |
| 93 Personalised navigation accounts | `basetool_navigation_personalised_accounts` by `section` | Accounts holding an entry in a section. |
| 94 Navigation endpoints 5xx rate | `http_server_requests_seconds_count` on `/api/v1/navigation/*`, `/navigation/*`, `/dashboard/*` | Server errors of the preference and dashboard routes. |
| 95 Quick-access searches/hour | `basetool_quick_access_search_total` by `kind`, `outcome` | Entity searches per type; `error` failed closed, `timeout` missed the 2 s cap. |
| 96 Quick-access search p95 | `http_server_requests_seconds_bucket` on `/quick-access/search` | 95th percentile of the entity search. |
| 108 Active org unit switches/hour | `basetool_active_org_unit_choice_writes_total` by `target` | Stored changes of the active org unit, to one unit (`unit`) or to all of a member's units (`all`); counted, not audited. |
| 111 Admin role withheld for want of a second factor/hour | `basetool_admin_second_factor_withheld_total` | Authority assemblies that left out a stored Admin role because the token's `amr` lacked `otp` (REQ-SEC-082); after the realm carries the AMR mapper, a count means an admin without the OTP step or a realm that lost the mapper. |

## Dashboard 12: the Loaner row

The row „Loaner" of `12-p4k-catalogue.json` watches the concept ships and loaners (REQ-P4K-081,
REQ-OBS-022). Its panels carry no alert of their own.

| Panel | Query | Reads as |
| --- | --- | --- |
| 17 Concept-ship overrides contradicting the sources | `basetool_catalogue_concept_overrides_contradicted` | Ship types whose concept-ship override on `/ship-data` forces a verdict their sources do not give. A deliberate administrator decision, so no alert; the P4K import report names them (`CONCEPT_OVERRIDE_CONTRADICTED`). A number that only grows means overrides set as a stopgap were never handed back to *Automatic*. |
| 18 Flagged loaner matrix states | `max by (kind) (basetool_loaner_matrix_flags)` | The states the page „Loaner-Matrix“ flags, by kind. `mapping_resting`: confirmed loaner texts that rest because a type they map to left the game files, retired or became a concept ship (REQ-HANGAR-027); open `/admin/loaner-matrix/texts`, filter „Ruht“, and map the text to a flight-ready type or wait for the type to qualify again. `pair_resting`: pairs in force on the tab „Paare“ whose loaner is not flight ready or whose granting type is no concept ship; `override_covered`: own entries the applied revision names by now; `override_no_longer_applies`: switched-off pairs the applied or the waiting revision no longer names (REQ-HANGAR-038); open `/admin/loaner-matrix/pairs` and set the flagged pair back to „Automatisch“ once it is not needed. No alert. A rise right after a P4K import names the types the import retired. |
| 19 Waiting loaner matrix revision | `max by (reason) (basetool_loaner_matrix_revision_waiting_age_seconds)` | How long the newest kept revision has waited since its first read, on the series of its reason (`open_texts`, `row_threshold`); 0 while none waits. Red past 7 days, when `LoanerMatrixRevisionWaiting` fires (REQ-HANGAR-033). |
| 20 Open loaner matrix texts | `basetool_loaner_matrix_open_texts` | The waiting revision's texts that are neither confirmed nor ignored. At 0 the revision applies on its own unless it waits past the half-rows threshold (REQ-HANGAR-031). |
| 21 Loaner changes by trigger | `sum by (trigger, change) (increase(basetool_loaner_changes_total[1h]))` | The loaners the reconciler added and removed per hour, by trigger (`ship_write`, `import`, `exchange`, `concept_mark`, `revision`, `mapping`, `override`, `pair_override`, `erasure`, `ship_type_merge`, `account_merge`, `repair`; REQ-HANGAR-036, REQ-HANGAR-041); a rollback counts as `revision`. A spike of catalogue removals above 20 an hour is `LoanerMassRemoval`. |
| 22 Loaner repairs (24h) | `sum by (change) (increase(basetool_loaner_repairs_total[24h]))` | The loaners the daily repair run `loaner_reconcile` added and removed within a day. Red from 1, when `LoanerDriftRepaired` fires: any repair is a difference no trigger reconciled (REQ-HANGAR-036). |
| 23 Loaner writes refused (1h) | `sum(increase(basetool_loaner_grants_wait_seconds_count{outcome="refused"}[1h]))` | Member writes refused with `HANGAR_LOANERS_BUSY` within an hour, because a catalogue trigger held the loaner-grants lock past the 1.5 s bound. Orange from 1, red from 6; `LoanerWritesRefused` fires above 5 within 15 minutes (REQ-HANGAR-036). |
| 24 P4K loaner settlements (24h) | `sum by (source, outcome) (increase(basetool_p4k_loaner_settlements_total[24h]))` | The settlements of what a P4K APPLY left for after its commit: `apply` right after the commit, `repair` by the daily repair run for a failed or lost one; a `failed` or a `repair` series above 0 is `P4kLoanerSettlementMissed` (REQ-HANGAR-036, REQ-P4K-081). |
| 25 Longest P4K APPLY (30d) | `max(max_over_time(basetool_p4k_apply_duration_seconds_max{outcome="succeeded"}[30d]))` | The longest committed APPLY transaction of 30 days. Members' writes do not wait for it, since the APPLY takes no loaner-grants lock unless it merges ship-type twins (REQ-OBS-022). |
| 26 Members' loaner lock wait | p95 of `basetool_loaner_grants_wait_seconds_bucket` and max of `basetool_loaner_grants_wait_seconds_max`, over 5 minutes | How long the members' writes waited for the shared loaner-grants lock; near zero while no catalogue trigger runs, and 1.5 s only for a refused write (REQ-HANGAR-036). |

## Dashboard 15: the Hangar row

The row „Hangar" of `15-exchange.json` watches the hangar reads of connected applications
(REQ-XCH-017, REQ-OBS-011). Its panel carries no alert: refusals stay with
`basetool_exchange_gate_refused_total`.

| Panel | Query | Reads as |
| --- | --- | --- |
| 46 Hangar reads/hour per client and route | `basetool_exchange_hangar_reads_total` by `client_id`, `route` | Snapshot and feed pages of the member's ships (`ships`) and loaners (`loaners`), and reads of the loaner matrix (`loaner_matrix`). A step after a concept mark, a P4K GUID arriving or a matrix revision is expected, since the type's ships or the touched loaners of every member come into the feed again; a steady climb of one client is a client re-reading the snapshot instead of following the feed, or reading the matrix more than once per session. |

## Operating procedures

Every command here runs on the host as root unless it says otherwise. The container uid `N` is
stored on disk as `subuid_base + N - 1` under rootless Podman; derive it, never transcribe it:

```bash
BASETOOL_UID=$(id -u basetool)
SUB=$(grep '^basetool:' /etc/subuid | cut -d: -f2)          # 100000 on both hosts today
own() { echo $(( SUB + $1 - 1 )); }                     # own 65534 -> 165533, own 472 -> 100471
SYSTEMCTL="sudo -u basetool XDG_RUNTIME_DIR=/run/user/${BASETOOL_UID} systemctl --user"
PODMAN="sudo -u basetool podman"
```

### Querying Prometheus on the host

Prometheus publishes no host port and the host has no route into the rootless networks, so ask it
from **inside** its own container, reading the password from the container's own mounted secret — it
never crosses into the shell. This is what `scripts/check-conformance.py` does:

```bash
q() {   # percent-encode on the host, so the shell fragment carries no quotes or spaces
  local enc; enc=$(python3 -c 'import sys,urllib.parse; print(urllib.parse.quote(sys.argv[1], safe=""))' "$1")
  ${PODMAN} exec prometheus sh -c "p=\$(cat /etc/prometheus/secrets/web_password); \
    a=\$(printf grafana:%s \"\$p\" | base64 -w0); \
    wget -q -O- --header=\"Authorization: Basic \$a\" 'http://127.0.0.1:9090/api/v1/query?query=${enc}'"
}
q 'up == 0'
```

For anything longer than a one-liner, use Grafana → Explore.

### Read-only API access through a Grafana service account

To query Prometheus or Loki from a workstation, for example as an agent analysing an alert, use a
**Grafana service account with the role Viewer**. Do not use a second Prometheus user:

- Prometheus' basic auth has no roles, and the unit starts it with `--web.enable-admin-api`. Every
  Prometheus user can therefore also delete series, so a "read-only" Prometheus user is read-only by
  convention only.
- Prometheus publishes no host port, and entering the rootless network as `greluc` needs sudo
  (see above), so a Prometheus user is not reachable from a workstation anyway.
- A Viewer service account can query every provisioned datasource through Grafana's datasource
  proxy and cannot change anything. Grafana's login runs through Keycloak, but service accounts are
  Grafana's own: they need no Keycloak account and authenticate with a bearer token.

**Create it** (once, as a Grafana server admin: a Keycloak user with the `grafana-admin` role):

1. Open `https://grafana.profit-base.online`; Grafana forwards straight to the Keycloak sign-in.
2. **Administration → Users and access → Service accounts → Add service account**: display name
   `claude-readonly` (or the agent's name), role **Viewer**, **Create**.
3. **Add service account token**: a name for the purpose, an **expiration** (a few days for one
   analysis), **Generate token**. Grafana shows the `glsa_…` token once.
4. Paste it into a file on the workstation, never into a chat, an issue or a shell command line,
   for example `D:\Coding\Agents\Temp\<agent>\grafana-ro\token.txt`. Clear the clipboard afterwards.

**Use it.** The token goes into a request header read from that file, so it never appears on a
command line or in output. The datasource uids are `prometheus`, `loki` and `tempo`
(`grafana/provisioning/datasources/datasources.yaml`):

```powershell
$token = (Get-Content -Raw D:\Coding\Agents\Temp\claude\grafana-ro\token.txt).Trim()
$query = [uri]::EscapeDataString('sum by (directive, code_origin) (increase(basetool_client_csp_violation_total[2h]))')
Invoke-RestMethod -Headers @{ Authorization = "Bearer $token" } `
  -Uri "https://grafana.profit-base.online/api/datasources/proxy/uid/prometheus/api/v1/query?query=$query&time=2026-11-09T22:30:00Z"
Remove-Variable token
```

`query_range` works the same way (`start`, `end`, `step`). Loki is reached at
`/api/datasources/proxy/uid/loki/loki/api/v1/query_range`.

**Remove it** when the analysis is done: delete the token (or the whole service account) under
**Service accounts**, and delete the token file. An expired token stops working on its own.

### Rebuilding the monitoring plane on a new host

The Ansible role and the first deploy do most of it; four things stay manual because they are
secrets or per-host material. [`docs/backup.md`](../docs/backup.md) → *Restoring* is the parent
procedure; this is its monitoring half.

**Automatic — verify, do not redo:**

| What | Done by |
| --- | --- |
| `/etc/basetool/monitoring/{certs,secrets}` and `/var/lib/basetool/monitoring` (owned by `basetool`), `/var/lib/basetool/textfile` (owned by `deploy`, 0755) | role, `30-directories.yml` |
| the per-service data dirs with **translated** owners — `data/{prometheus,alertmanager}` → 65534, `data/grafana` → 472, `data/{loki,tempo}` → 10001 | role, `basetool_host_container_owners` |
| node_exporter, alloy (+ its log-source drop-in and `/etc/sysconfig/alloy`), the podman exporter, both collector timers, the persistent journal, `psi=1`, rsyslog/auditd `adm` readability | role, `27-observability.yml` |
| the ten Quadlet units and their `env.d` files (from `basetool.env`) | the first `deploy.sh` run |
| `basetool.env` (all `MONITORING_*`, `PROMETHEUS_WEB_PASSWORD`, `PG_EXPORTER_*`, `REDIS_EXPORTER_PASSWORD`, `REDIS_SESSION_EXPORTER_PASSWORD`, `GRAFANA_*`, `KC_METRICS_ENABLED`, `BASETOOL_MONITORING_ENABLED`), both Redis ACL files with their `monitoring` user, the Keycloak `grafana` client | the backup restore |

Podman refuses to start a unit whose bind source is missing (it does not create it the way Docker
did), so the files below must exist **before** the first deploy starts the monitoring units.

**1. The four secrets** — `/etc/basetool/monitoring/secrets/{scrape_password, prometheus_web_password,
prometheus-web.yml, alertmanager.yml}`, owner `own 65534`, mode 600.

- **From a backup** (the normal case): restore `monitoring/secrets.tar.gz` per
  [`docs/backup.md`](../docs/backup.md) step 4. The restored values match the restored `basetool.env` by
  construction — do not mint new ones next to a restored `basetool.env`.
- **Without a usable backup:** mint them. `alertmanager.yml` cannot be minted — it carries the SMTP
  credential and the healthchecks.io ping URL — so re-render it (next section).
  `scrape_password` is the password the three `basetool-*` scrape jobs send to the management ports
  (ADR-0265).

  ```bash
  cd /etc/basetool/monitoring/secrets
  openssl rand -base64 36 | tr -d '\n' > scrape_password
  openssl rand -base64 36 | tr -d '\n' > prometheus_web_password
  WEB_PW="$(cat prometheus_web_password)"
  BCRYPT="$(${PODMAN} run --rm docker.io/library/httpd:2.4-alpine htpasswd -nbBC 10 "" "${WEB_PW}" | tr -d ':\n')"
  printf 'basic_auth_users:\n  grafana: %s\n' "${BCRYPT}" > prometheus-web.yml
  unset WEB_PW BCRYPT
  chown "$(own 65534):$(own 65534)" scrape_password prometheus_web_password prometheus-web.yml
  chmod 600 scrape_password prometheus_web_password prometheus-web.yml
  restorecon -RF /etc/basetool/monitoring/secrets
  ```

  Then set the **same** values in `basetool.env`: `PROMETHEUS_WEB_PASSWORD` (read by Grafana's datasource
  and Tempo's remote write — a mismatch makes every panel 401 and fires
  `TempoGeneratorRemoteWriteFailing`) and `MONITORING_SCRAPE_PASSWORD`, with
  `MONITORING_SCRAPE_USER=monitoring` (a mismatch makes the three `basetool-*` targets 401 and fires
  `TargetDown`). The hash must start with
  `$2y$`; if the shell ate the `$` signs, re-run it.

**2. `certs/basetool-ca.crt`** — the public half of the shared keystore, which Prometheus pins for
the four app scrapes and the blackbox `https_internal` module trusts. From a backup it arrives with
`secrets.tar.gz`. Otherwise export it (openssl prompts for the keystore password; never pass it on
the command line):

```bash
openssl pkcs12 -in /etc/basetool/secrets/keystore.p12 -clcerts -nokeys \
  | openssl x509 -out /etc/basetool/monitoring/certs/basetool-ca.crt
# add -legacy after `pkcs12` if OpenSSL 3.x rejects the keytool-made p12
chmod 644 /etc/basetool/monitoring/certs/basetool-ca.crt && restorecon -F /etc/basetool/monitoring/certs/basetool-ca.crt
openssl x509 -in /etc/basetool/monitoring/certs/basetool-ca.crt -noout -subject -ext subjectAltName
```

Once the per-service internal TLS is rolled out (REQ-SEC-070) the file is the **internal CA**
instead — `install -m 0644 /etc/basetool/secrets/tls/ca.crt /etc/basetool/monitoring/certs/basetool-ca.crt`
— and the steps above no longer apply: the per-service keystores hold leaves, not the anchor. Every
consumer (Prometheus `server_name`, the blackbox module, the edge's `proxy_ssl_name`) already checks
the service's name, so nothing in their configuration changes; during the rollout the file briefly
holds the CA **and** the old shared certificate, so either side verifies — production's does since
2026-09-25 (rollout step 2), until step 4
([`deployment.md` → *Internal TLS*](../docs/deployment.md#internal-tls-per-service-certificates-from-a-private-ca)).

**3. `certs/grafana.{crt,key}`** — Grafana's own **self-signed, per-host** leaf. `grafana.container`
will not start without it. **Never restore it from another host's backup** (the archive carries the
old host's pair — extract around it, or re-mint afterwards); nothing verifies that leaf, so a wrong
one fails quietly — **unless the edge verifies it**, as production's has since 2026-09-25 (`EDGE_GRAFANA_UPSTREAM_VERIFY=on`,
[`deployment.md` → *The edge verifies Grafana*](../docs/deployment.md#the-edge-verifies-grafana)):
then the edge pins this exact file, and after re-minting it **restart the edge as well as
Grafana**, or the Grafana host answers `503`.

```bash
cd /etc/basetool/monitoring/certs
GH="$(sed -n 's/^EDGE_HOST_GRAFANA=//p' /etc/basetool/basetool.env | tr -d '"')"; GH="${GH:-grafana.profit-base.online}"
openssl req -x509 -newkey rsa:2048 -nodes -keyout grafana.key -out grafana.crt \
  -subj "/CN=grafana" -addext "subjectAltName=DNS:grafana,DNS:${GH}" -days 825
chown "$(own 472):$(own 472)" grafana.crt grafana.key
chmod 640 grafana.key && chmod 644 grafana.crt && restorecon -F grafana.crt grafana.key
```

**4. The PostgreSQL `monitoring` roles.** The exporters log in as `monitoring` with only
`pg_monitor`. A `pg_dump` restore does **not** carry roles (they are cluster-wide, not part of a
database dump), so on a host restored from dumps check `pg_up` for both `postgres-*` jobs after the
first deploy and, where it is `0` with `role "monitoring" does not exist`, create the role in that
cluster. The services' owner roles and the backend's runtime role need no such step: the databases'
init scripts create them from `basetool.env` (REQ-DATA-050, REQ-DATA-051); `monitoring` stays a
hand-made role because nothing but the exporters uses it. `\password` keeps the value out of shell history and the server log; it must equal
`PG_EXPORTER_BACKEND_PASSWORD` / `PG_EXPORTER_KEYCLOAK_PASSWORD` in `basetool.env`:

```bash
${PODMAN} exec -it db-backend sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -p 15432'
#   CREATE USER monitoring;  GRANT pg_monitor TO monitoring;  \password monitoring
${PODMAN} exec -it db-keycloak sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -p 15433'
#   the same, with PG_EXPORTER_KEYCLOAK_PASSWORD
```

**5. Verify.** After the first deploy with `BASETOOL_MONITORING_ENABLED=true`:

```bash
${SYSTEMCTL} is-active prometheus grafana loki tempo alertmanager blackbox-exporter \
  postgres-exporter-backend postgres-exporter-keycloak redis-session-exporter redis-shared-exporter \
  prometheus-podman-exporter
systemctl is-active alloy prometheus-node-exporter basetool-container-metrics.timer basetool-cert-expiry.timer
ls /proc/pressure /var/log/journal >/dev/null && echo "psi + persistent journal ok"
q 'up == 0'                                   # expect an empty result
q 'count(basetool:container:present)'         # expect every running container
systemctl start basetool-cert-expiry.service
grep -c '^basetool_certificate_expiry_timestamp_seconds' /var/lib/basetool/textfile/certificates.prom   # expect 2
python3 scripts/check-conformance.py --ssh <host>   # from a workstation; covers scrape-targets-up, container-metrics, log-streams
```

In Grafana, confirm the Keycloak login lets a holder of `grafana-admin` in and refuses anyone else, and that
Explore shows one trace in Tempo, one `{app="edge"}` line and one `{app="host-auth"}` line in Loki.
healthchecks.io must go green within minutes (the `Watchdog` heartbeat).

### Re-rendering the Alertmanager config

Needed after any change to `alertmanager/alertmanager.yml.tmpl` — `AlertmanagerConfigNotRendered`
says when — and after rotating an SMTP credential or the healthchecks.io ping URL. Nothing does it
automatically. The template's placeholders are `SMTP_SMARTHOST`, `SMTP_FROM`, `SMTP_AUTH_USERNAME`,
`SMTP_AUTH_PASSWORD`, `ALERT_EMAIL_TO` and `HEARTBEAT_URL`; none may render empty. Export them in a
root shell without echoing them (e.g. `read -rs SMTP_AUTH_PASSWORD; export SMTP_AUTH_PASSWORD`),
then:

```bash
TEMPLATE=/opt/basetool/monitoring/alertmanager/alertmanager.yml.tmpl
TEMPLATE_SHA256="$(sha256sum < "${TEMPLATE}" | cut -d' ' -f1)"
envsubst < "${TEMPLATE}" > /etc/basetool/monitoring/secrets/alertmanager.yml.new
grep -n '\${' /etc/basetool/monitoring/secrets/alertmanager.yml.new | grep -v '^[0-9]*:[[:space:]]*#'   # expect no output: nothing left unrendered
chown "$(own 65534):$(own 65534)" /etc/basetool/monitoring/secrets/alertmanager.yml.new
chmod 600 /etc/basetool/monitoring/secrets/alertmanager.yml.new
${PODMAN} run --rm -v /etc/basetool/monitoring/secrets/alertmanager.yml.new:/cfg.yml:ro \
  --entrypoint amtool quay.io/prometheus/alertmanager:v0.35.1 check-config /cfg.yml
mv /etc/basetool/monitoring/secrets/alertmanager.yml.new /etc/basetool/monitoring/secrets/alertmanager.yml
restorecon -F /etc/basetool/monitoring/secrets/alertmanager.yml
${SYSTEMCTL} restart alertmanager.service \
  && printf '# HELP basetool_alertmanager_config_rendered_info The sha256 of the Alertmanager config template the running alertmanager.yml was rendered from.\n# TYPE basetool_alertmanager_config_rendered_info gauge\nbasetool_alertmanager_config_rendered_info{template_sha256="%s"} 1\n' \
    "${TEMPLATE_SHA256}" > /var/lib/basetool/textfile/.alertmanager-rendered.prom.new \
  && chmod 644 /var/lib/basetool/textfile/.alertmanager-rendered.prom.new \
  && mv -f /var/lib/basetool/textfile/.alertmanager-rendered.prom.new /var/lib/basetool/textfile/alertmanager-rendered.prom \
  && restorecon -F /var/lib/basetool/textfile/alertmanager-rendered.prom
unset SMTP_SMARTHOST SMTP_FROM SMTP_AUTH_USERNAME SMTP_AUTH_PASSWORD ALERT_EMAIL_TO HEARTBEAT_URL TEMPLATE TEMPLATE_SHA256
```

Do not ship a file `amtool` rejects — a bad config means alerts silently do not route. The file is a
single-file mount, so Alertmanager is restarted, never reloaded. The stamp is written only after
the restart succeeded, with the hash of the template that was rendered;
`AlertmanagerConfigNotRendered` resolves once Prometheus has scraped it. Confirm
`AlertmanagerConfigReloadFailed` stays at 0 afterwards.

### Rotating the monitoring secrets

After a compromise-driven restore ([`docs/backup.md`](../docs/backup.md) → *Rotate secrets*) or on
suspicion: mint new `scrape_password` / `prometheus_web_password` / `prometheus-web.yml` as in step 1
above, put the same values into `basetool.env`, then restart **everything that holds the old value** —
`prometheus`, `tempo` and `grafana` (the last two authenticate to Prometheus with the shared
`grafana` credential and can wedge on a cached 401) — and let the next deploy re-render `env.d`, or
run `deploy.sh --force`. Rotate the Alertmanager receiver credentials at their providers and
re-render. The PostgreSQL / Redis exporter passwords live in the databases and the two Redis ACL files as
well as in `basetool.env`, and have to move in both places at once.

### Keystore and certificate rotation

The procedure is [`docs/deployment.md`](../docs/deployment.md) (keystore rotation); it owns the
monitoring-side steps too. Afterwards, from here: all four app targets and `keycloak` are `up`
(`q 'up{job=~"basetool-.*|keycloak"}'`), every `blackbox-internal-tls*` target has
`probe_success == 1`, and `sudo systemctl start basetool-cert-expiry.service` has re-read the files — the
collector otherwise reports the **old** CA's expiry until the next 03:40.

### After a Temurin bump: re-check the JvmNativeThreadExhaustion signature

`JvmNativeThreadExhaustion` (`loki/rules/fake/basetool-log-alerts.yml`) matches
`pthread_create failed|unable to create native thread` in the `<svc>-stdout` streams. That wording is
written by HotSpot and glibc outside logback and is **JVM-version-dependent**, so every bump of the
`eclipse-temurin:27-jre-alpine` runtime digest in `docker/app/Dockerfile` owes a re-check — otherwise
the rule keeps parsing, keeps deploying and can never fire again. It was verified on
`…@sha256:28db6fdf…` (2026-08-29), **re-verified on `…@sha256:3137541d…` (Temurin 25.0.4+7) on
2026-09-22** (steps 1–3 below, plus the stream check on production:
`{app=~"(backend|frontend|ingest)-stdout"}` present in Loki under the Podman journald path) and
**again on `…@sha256:2ca9adf4…` on 2026-09-25**, the digest `docker/app/Dockerfile` pins since #2035
(steps 1–5; the #2035 bump itself had skipped it) and **again on `…@sha256:3c0a9084…` (Temurin
25.0.4.1+1) on 2026-10-04** (steps 1–3 and 5; wording unchanged) and **again on
`…@sha256:a0f3b523…` (Temurin 27.0.1.0.2+1) on 2026-11-19** (steps 1–3 and 5; wording unchanged, the
recorded lines re-recorded from it) and **again on `…@sha256:51f686a5…` (Temurin 27.0.1.1+4) on
2026-11-20**, the digest `docker/app/Dockerfile` pins now (steps 1–3 and 5; wording unchanged). The
next digest bump owes it again.

On a workstation, never on production:

1. Reproduce the line on the **new** digest under a pids cap well below what a thread-spawning class
   needs — for example a class that starts threads in a loop, run with
   `docker run --rm --pids-limit 60 eclipse-temurin:27-jre-alpine@sha256:<new> java Spawn.java`.
2. Compare what it prints with the filter and with the verbatim lines recorded in
   `scripts/check-loki-rule-signatures.py`. If the wording changed, widen the filter so it matches
   both, and replace the recorded lines.
3. Confirm the three masking replaces in `alloy/config.alloy`'s `container_mask` cannot touch either
   phrase (they match a JWT, an e-mail address and a bearer/token/session-id keyword), and that the
   only `stage.drop` is still `older_than = "167h"`.
4. Record the verified digest and date in the paragraph above and in REQ-OBS-007
   (`docs/specs/observability.md`), and run `scripts/check-loki-rules.sh`.
5. The same bump owes `JvmStartupCacheRejected` its re-check (same file, same stream): build an app
   image on the new digest, start it with `JAVA_TOOL_OPTIONS=-XX:-UseCompactObjectHeaders` (the
   image's cache is trained with the flag on), and compare the `[aot]` lines it prints with the
   filter. Any re-recorded line goes into `scripts/check-loki-rule-signatures.py`, which also holds
   the recorded lines of step 2 — run it after either change.

For an end-to-end check, provoke it on the isolated test stack (`.env.test`, lowered `pids` limit on
one app service), confirm the line appears in Loki under `{app="<svc>-stdout"}` and not only in the
container log, then restore the limit and tear the stack down with `down --volumes`.

### After a Temurin bump: re-check the AOT-cache class-loader defect

Since JDK 26+17 an AOT cache with class linking loses the built-in class loaders' parallel-capable
registration, so every start of `backend`, `frontend` and `ingest` logs one
`Registration of org.apache.catalina.loader.ParallelWebappClassLoader as capable of loading classes in parallel failed`
([ADR-0209](../docs/adr/0209-the-images-ship-a-java-aot-cache-trained-eagerly-and-verified-at-build.md)
Amendment 3, upstream [JDK-8398809](https://bugs.openjdk.org/browse/JDK-8398809) via
[adoptium/adoptium-support#1597](https://github.com/adoptium/adoptium-support/issues/1597), tracked in
#3893). The warning is expected and not suppressed. Verified present on `…@sha256:51f686a5…`
(Temurin 27.0.1.1+4) on 2026-12-01; JDK 28 early-access builds still have it. The fix version on
JDK-8398809 names the release to expect it in. Every bump of the runtime digest in
`docker/app/Dockerfile`, a move to the next JDK included, re-checks it, on a workstation:

1. Take an ingest image built on the **new** digest — the E2E harness's
   `ghcr.io/krt-profit/basetool-ingest:e2e-*` from the bump's branch, or
   `docker build -f docker/app/Dockerfile --build-arg MODULE=ingest -t basetool-ingest:temurin-check .`.
2. Refresh its context under the image's cache with the training stubs and keep the start line and
   the warning:

   ```bash
   docker run --rm --entrypoint java basetool-ingest:temurin-check \
     -XX:AOTCache=/app/app.aot -XX:+UseCompactObjectHeaders \
     -Dspring.context.exit=onRefresh -Dserver.ssl.enabled=false \
     -Dspring.security.oauth2.resourceserver.jwt.issuer-uri= \
     -Dspring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://aot-training.invalid/certs \
     -jar /app/app.jar 2>&1 | grep -E 'Starting IngestApplication|capable of loading classes in parallel failed'
   ```

3. The start line and the warning: the defect is still there — record the digest and date above.
   The start line alone: it is fixed — record the Temurin version in ADR-0209 Amendment 3 and
   REQ-OPS-030, close #3893 and remove this section. No start line: the check did not run; in Git
   Bash, `MSYS_NO_PATHCONV=1` keeps it from rewriting `/app/…` into a Windows path.

### Restore drill: the monitoring artifacts

`basetool-restore-drill.timer` runs [`scripts/restore-drill.sh`](../scripts/restore-drill.sh) weekly
(Sunday 05:30, REQ-OPS-011). Besides the two databases it restores the monitoring artifacts from the
latest snapshot and reports each on its own — they never gate the database proof:

| `artifact` label | Proves |
| --- | --- |
| `grafana_sqlite` | `monitoring/grafana.db` restores as a valid SQLite file |
| `monitoring_secrets` | `monitoring/secrets.tar.gz` (secrets **and** certs) is readable |

The drill also reports `edge_certs`, `acme_state`, `redis_session_acl` and `redis_shared_acl`. On a **new host**, run one backup
before the first drill, or the drill restores a snapshot without the monitoring artifacts and fires
`RestoreDrillArtifactNotRestorable` on a false negative:

```bash
systemctl start basetool-backup.service            # capture a snapshot that contains them
systemctl start basetool-restore-drill.service
grep '^basetool_restore_drill' /var/lib/basetool/textfile/restore_drill.prom
# expect every basetool_restore_drill_artifact_ok{artifact="…"} at 1, and a fresh last_success timestamp
```

A `0` on a monitoring artifact means that half of a host rebuild would fail today: read
`{app="ops-restore-drill"} |~ "WARN"` for which file, and check the backup log
(`{app="ops-backup"} |~ "monitoring"`) for whether `grafana` was running when the backup ran — the
capture is skipped when it is not.

## Container sizing — how to measure before you tune

**Never size a container from a percentage — size it from a measured budget.** Take one
*time-aligned* snapshot (pass a `time=` while the alert was firing; an instant query resolves each
series within a 5 min lookback), then solve `heapCeiling + overhead <= ~80% of limit`. Read the
container side from the normalised `basetool:container:*` names — the only ones that exist on this
host:

```promql
basetool:container:memory_working_set_bytes{name=~"backend|frontend|ingest"}
sum by (application,area) (jvm_memory_committed_bytes)
sum by (application) (jvm_memory_used_bytes{area="heap"})
```

> [!note] Names in the dated measurements below
> Everything measured before 2026-09-22 was read on the Docker host from cAdvisor. The mapping is
> one-to-one: `container_memory_rss` → `basetool:container:memory_anon_bytes`,
> `container_memory_working_set_bytes` → `…memory_working_set_bytes`,
> `container_memory_mapped_file` → `…memory_mapped_file_bytes`,
> `container_spec_memory_limit_bytes` → `…memory_limit_bytes`,
> `container_cpu_cfs_{periods,throttled_periods,throttled_seconds}_total` →
> `…cpu_{periods,throttled_periods,throttled_seconds}_total`, `container_threads{,_max}` →
> `…pids{,_max}`. The limits themselves are now `Memory=` / `PodmanArgs=--cpus=` / `PidsLimit=` in
> the generated units, derived from the compose file.

Since **2026-09-15** all three JVMs run `-XX:+UseCompactObjectHeaders` (ADR-0180), so every heap
figure recorded before that date was taken on a different object layout — exactly as every
pre-2026-09-13 frontend/ingest figure was taken on a different collector (ADR-0175). A
re-measurement under the new layout is owed (`REQ-OPS-030`) and no limit may be re-derived from the
older numbers. The cutover to Podman is a third such boundary for anything cgroup-derived.

Three traps, all of which have produced a wrong fix here (the measured figures are in the REQ-OPS-020
[sizing ledger](../docs/specs/deployment-delivery.md#sizing-ledger)):

- **`working_set != heap + nonheap`.** A third term — JVM-internal native memory that no JVM metric
  reports (G1 auxiliary structures sized off *max* heap, JIT scratch, glibc malloc arenas) — was
  **226 MB on the frontend**, more than its entire nonheap. Derive it as
  `working_set - (heap_committed + nonheap_committed)` and budget it explicitly. Rule out the innocent
  explanations first: page cache via `memory.stat` (`file`), direct buffers via
  `jvm_buffer_memory_used_bytes`, thread stacks via `jvm_threads_live_threads`.
- **Do not `sum by (name)` over a multi-day window.** Every recreation starts a new series
  generation under the same `name`, and overlapping lives add up — that is how you get a "peak" of
  2183 MB in a 2048 MB container. Use `max by (name) (max_over_time(...))`, or snapshot one instant.
- **A percentage cannot fix a container whose floor already exceeds the target.** Check
  `heap_used + overhead` against the limit *before* tuning. Raising the limit alone never helps a
  JVM, because `MaxRAMPercentage` scales the heap ceiling with it.

Cheap host-side cross-check without Prometheus (working set ≈ `anon` + active file pages), and
confirmation that a changed limit actually **reached** the running container — a stale limit was
the real root cause of a recurring working-set alert in July 2026:

```bash
CG=/sys/fs/cgroup/user.slice/user-${BASETOOL_UID}.slice/user@${BASETOOL_UID}.service/app.slice
# libpod-payload-<id> is the container itself; frontend.service above it reads memory.max "max"
grep -E '^(anon|file|file_mapped|kernel_stack|slab) ' ${CG}/frontend.service/libpod-payload-*/memory.stat
cat ${CG}/frontend.service/libpod-payload-*/memory.max
${PODMAN} inspect --format '{{.Name}} limit={{.HostConfig.Memory}}' frontend backend ingest
```

> [!note] The host-native Alloy and node_exporter — limited and watched since 2026-09-22
> On the Podman host `alloy` and `node_exporter` are system services, not containers. Until
> 2026-09-22 they had no limit at all (`MemoryMax=infinity`, no `GOMEMLIMIT`, measured on
> production) and no alert watched their memory, because the container alerts only saw containers.
> The Ansible role now writes a `20-resources.conf` drop-in for each — Alloy **512M /
> `GOMEMLIMIT=360MiB`**, the budget `docker-compose.monitoring.yml` carried; node_exporter **64M /
> 48MiB**, double the container's 32M because the host service also runs the systemd collector —
> and `scripts/cgroup-container-metrics.py` reads their unit cgroups under the names `alloy` and
> `node-exporter`, so `ContainerMemoryHigh`, `ContainerOomKilled` and `ContainerPidsHigh` and
> dashboard `02` cover them as before the cutover. `HostServiceMetricsMissing` says so if that
> coverage disappears. Read them with `systemctl show alloy prometheus-node-exporter -p MemoryMax
> -p MemoryCurrent` and `go_memstats_*{job="alloy"}`. Measured before the change: alloy anon
> 105 MiB (plus 208 MiB file pages, 170 MiB of them its mapped binary), node_exporter anon 15 MiB.

### Go services (Prometheus, Alloy, Loki, Tempo, the exporters)

Same budget rule, different metrics — and one extra failure mode. A Go process that is **not** given
`GOMEMLIMIT` does not know its cgroup limit exists: the GC sizes the heap off `GOGC` alone (target 2×
live heap) and the scavenger returns arena pages only lazily, so every concurrency spike ratchets the
resident set **up and it never comes back down**. The symptom is a container pinned near its limit
whose *live* heap is a fraction of it — which reads like a leak and is not one:

```promql
go_memstats_heap_alloc_bytes{job="<svc>"}   # live heap — the number that matters
go_memstats_next_gc_bytes{job="<svc>"}      # GC target; ~2x live under default GOGC
go_goroutines{job="<svc>"}                  # flat baseline + spikes = pile-ups, not a leak
go_memstats_sys_bytes - go_memstats_heap_released_bytes   # resident — what GOMEMLIMIT bounds
```

**Do not compare `go_memstats_sys_bytes` against the limit.** It is *reserved address space* and
still counts pages the scavenger has handed back: on Tempo the gap was 164 MiB (436.8 reserved vs a
272.6 MiB working set at the same instant).

> **`GOMEMLIMIT` = 75 % of the container limit**, cross-checked to sit well above the measured live
> heap — every service here is at ≥3.7×. Re-derive it whenever a limit changes.

**Take every reading time-aligned** (the same `time=` for all queries). Mixing a multi-day
`max_over_time` working set with an instant `go_*` reading once produced a *negative* overhead here.

### Why `ContainerMemoryHigh` keys off anon memory — decompose before you size

This trap cost four Alloy limit bumps. Until 2026-08-02 the alert was `ContainerWorkingSetHigh`,
dividing the working set by the limit — and the working set is `anon + ACTIVE file pages (+ kernel)`.
The file-page term includes the service's **own memory-mapped binary**: clean, file-backed and
reclaimable, so it can never cause an OOM, yet it counted fully toward the ratio. Page cache also
**expands to fill whatever limit it is given**, so raising a limit can never resolve such an alert.

Always split the reading first:

```promql
basetool:container:memory_anon_bytes{name="<svc>"}          # anonymous — this is what predicts OOM
basetool:container:memory_mapped_file_bytes{name="<svc>"}   # the mapped binary — reclaimable
```

Measured 7-day peaks on the Docker host, 2026-08-02 — anon vs. what the old alert reported:

| service | anon | working set | mapped binary |
| --- | --- | --- | --- |
| `blackbox-exporter` | **95.3 %** | ~100 % | 16.0 MiB |
| `alertmanager` | 48.3 % | 95.0 % | 24.5 MiB |
| `alloy` | 40.5 % | 94.8 % | 183.9 MiB |
| `node-exporter` | 33.4 % | 83.8 % | 13.5 MiB |
| `loki` | 68.0 % | 80.2 % | 90.9 MiB |
| `postgres-exporter-backend` | 42.4 % | 77.9 % | 9.5 MiB |
| `redis-exporter` | 40.0 % | 77.2 % | 9.5 MiB |

On the metric that predicts OOM, **`blackbox-exporter` was the only service anywhere near its
limit**; everything else was reporting its binary. Three cases:

- **High anon, live heap far below it** → the runtime is hoarding arena; `GOMEMLIMIT` is the fix and
  the limit usually need not move (this was `blackbox-exporter`).
- **High working set, low anon** → mapped binary or page cache; not an OOM risk, do **not** raise the
  limit (this was `alloy` and all four small exporters). Page cache is charged to the cgroup that
  *first faults a page in*, so after a fresh image pull the container running the new binary is
  billed for it — `alloy`'s jump on 2026-07-31 was the v1.18.0 binary, re-attributed.
- **Anon climbing monotonically, or goroutines never returning to baseline** → a real leak; more RAM
  only postpones it.

### CPU limits — read the *average*, size for the *burst* (#937, 2026-08-03)

```promql
# how OFTEN a container is stopped mid-period — peak of a 5m ratio over 7 days
max by (name) (max_over_time((rate(basetool:container:cpu_throttled_periods_total[5m])
  / clamp_min(rate(basetool:container:cpu_periods_total[5m]), 1))[7d:5m]))
# the same thing averaged over the whole window — the sustained tax
sum by (name) (increase(basetool:container:cpu_throttled_periods_total[7d]))
  / clamp_min(sum by (name) (increase(basetool:container:cpu_periods_total[7d])), 1)
# how MUCH time was actually lost — the number to argue from
sum by (name) (increase(basetool:container:cpu_throttled_seconds_total[7d]))
```

**Take all three.** The peak ratio and the average disagree by two orders of magnitude (frontend:
66.7 % peak vs 0.725 % average); **the absolute throttled seconds are** the decision input (frontend:
1506 s/week ≈ 25 minutes of stalled rendering). Three things make CPU different from memory:

- **A quota is a burst ceiling, not a reservation.** Unused quota costs nothing; overcommitting the
  sum past the physical core count is normal.
- **Throttling is per-cgroup against its OWN quota**, not a contention signal. There is no culprit
  neighbour to look for.
- **5-minute averages hide the workload that gets clipped.** JIT compilation, TLS handshakes and a
  WebClient fan-out exceed a 1.0 quota for tens of milliseconds without moving a 5m average. Low
  average plus high throttle seconds is the signature — widen the ceiling.

Measured on the Docker host 2026-08-03, 7 days, for reference (the `npm` row is NPM, retired since):

| service | quota | 5m-peak cores | peak ratio | avg ratio | throttled s |
| --- | --- | --- | --- | --- | --- |
| `frontend` | 1.0 | 0.18 | 66.7 % | **0.725 %** | **1506** |
| `redis` | 0.5 | 0.015 | 3.3 % | 0.661 % | 545 |
| `ingest` | 1.0 | 0.10 | **76.7 %** | 0.245 % | 452 |
| `keycloak` | 2.0 | 0.28 | 53.0 % | 0.106 % | 417 |
| `backend` | 2.0 | 0.51 | 47.0 % | 0.168 % | 284 |
| `db-backend` | 1.5 | 0.096 | 6.0 % | 0.104 % | 164 |
| `npm` | 0.5 | 0.030 | 20.0 % | 0.056 % | 121 |
| `db-keycloak` | 1.0 | 0.018 | 1.5 % | 0.132 % | 23 |

Host context then: 21 containers averaging 0.256 cores together, `load15` 0.36. The four raises #937
made (`frontend` 1.0→2.0, `ingest` 1.0→1.5, `redis` 0.5→1.0, `npm` 0.5→1.0) bought latency, not
throughput.

### Postgres — anon under-reports a database, and the textbook bound is wrong

**Anon under-reports Postgres.** `shared_buffers` is shared memory and lands in the cgroup's file
term, not in `anon`: `db-backend` read **6.96 %** of its limit on anon while its working set was
295 MB. This is the one place the "size from anon" rule is wrong — **read a DB container from
`basetool:container:memory_working_set_bytes`.**

**Do not size a DB container from `max_connections × work_mem`.** That product presumes every pooled
connection runs a `work_mem`-sized sort at once — an analytics shape this OLTP app does not have:

```promql
sum by (job) (increase(pg_stat_database_temp_files[7d]))   # 0 = work_mem never overflowed
sum by (job) (pg_database_size_bytes)                      # how big the data ACTUALLY is
sum by (job) (rate(pg_stat_database_blks_hit[7d]))
  / clamp_min(sum by (job) (rate(pg_stat_database_blks_hit[7d]))
            + sum by (job) (rate(pg_stat_database_blks_read[7d])), 1)   # cache hit ratio
```

2026-08-03: 107.7 MB / 39.4 MB of data, 99.990 % / 99.998 % hit ratio, 0 temp files on both. Size
from `pg_database_size_bytes`, and let `temp_files` — not arithmetic — say whether `work_mem` is big
enough.

## Grafana sandbox-export workflow

Dashboards are provisioned with **`allowUiUpdates: false`**, so the prod Grafana UI is **read-only**.
To change a dashboard:

1. Open it in a **throwaway / sandbox Grafana** (or a local copy) and edit there.
2. **Share → Export → "Export for sharing externally" OFF**, then save the JSON model.
3. Commit the file under [`monitoring/grafana/dashboards/`](grafana/dashboards/).

It ships with the next config bundle and is re-provisioned. **Never hand-edit dashboards on the prod
Grafana** — changes are not persisted. A panel that is empty *by design* (a lazily created counter, a
single-replica fan-out row) says so in its own description; keep it that way for new ones
(REQ-OBS-014).

## Local validation

Lint the configs with ephemeral containers before committing (from the repo root, on a Docker
workstation). CI runs the structural gates in `repo-lint.yml`:

```bash
# All four configuration files at once -- Prometheus (+ the rule files it loads), Alertmanager
# (rendered with dummy values the way the runbook renders it), Alloy (fmt, and validate gated on
# EMPTY OUTPUT) and Loki -- in the digest-pinned images docker-compose.monitoring.yml names. This is
# the CI gate (repo-lint, since 2026-09-22); the .test.sh breaks each file once and must see it fail.
scripts/check-monitoring-configs.sh
scripts/check-monitoring-configs.test.sh

# Prometheus scrape config by hand. The --entrypoint is required: the image's entrypoint is
# /bin/prometheus, so passing `promtool` as the first argument fails with "unexpected promtool".
# Mount where the unit mounts: `rule_files: /etc/prometheus/alerts/*.yml` is an absolute glob, and
# with the directory elsewhere it matches nothing and promtool silently checks no rule file at all.
docker run --rm --entrypoint promtool \
  -v "$PWD/monitoring/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro" \
  -v "$PWD/monitoring/prometheus/alerts:/etc/prometheus/alerts:ro" prom/prometheus:v3.16.0 \
  check config /etc/prometheus/prometheus.yml
# Rule syntax and every alert-rule unit test use the compose image's exact digest.
./gradlew testPrometheusRules

# Loki ruler rules — every file parses and every expr is valid LogQL (CI: repo-lint)
scripts/check-loki-rules.sh

# Alertmanager — check a RENDERED alertmanager.yml, not the .tmpl, from the directory holding it.
docker run --rm --entrypoint amtool -v "$PWD:/cfg" quay.io/prometheus/alertmanager:v0.35.1 \
  check-config /cfg/alertmanager.yml

# Blackbox — no `check-config` subcommand, so start it on the config and assert it logs
# "Loaded config file". Then run the DNS modules against the LIVE zone: their regexps assert the
# answer section's real shape, and a CNAME'd query name answers with an alias RR next to the address
# RR — how the 2026-08-18 DnsResolutionFailed false alarm shipped. `dns_api_absent` is the inverted
# one: it asserts api.profit-base.online carries no address record, so it answers 1 only once that
# record is gone (ADR-0268).
docker run --rm -d --name bb-lint -p 19115:9115 \
  -v "$PWD/monitoring/blackbox/blackbox.yml:/etc/blackbox/blackbox.yml:ro" \
  prom/blackbox-exporter:v0.29.1 --config.file=/etc/blackbox/blackbox.yml
docker logs bb-lint 2>&1 | grep -E "Loaded config file|level=ERROR"
for m in dns_apex_a dns_apex_aaaa dns_api_absent dns_api_absent_aaaa; do
  echo "$m: $(curl -s "http://localhost:19115/probe?module=$m&target=1.1.1.1" \
    | awk '/^probe_success /{print $2}')"   # expect 1; add &debug=true to see the failing RR
done
docker rm -f bb-lint

# Alloy — format check + validate. `validate` exits 0 even on failure: read its output.
docker run --rm -v "$PWD/monitoring/alloy:/cfg" grafana/alloy:v1.22.0 \
  fmt --test /cfg/config.alloy
docker run --rm -v "$PWD/monitoring/alloy:/cfg" grafana/alloy:v1.22.0 \
  validate /cfg/config.alloy
# The shipper-side masks (CI: repo-lint -> alloy-log-masking)
python3 scripts/check-alloy-log-masking.py

# Compose source — syntax/interpolation check; then the generated units must match it
docker compose -f docker-compose.monitoring.yml config -q
scripts/generate-quadlet.test.sh

# Dashboards — JSON validity, unique dashboard uids, unique panel ids (collapsed rows walked), and
# every referenced datasource uid provisioned. Each fails SILENTLY in Grafana. CI: repo-lint ->
# grafana-dashboards; the .test.sh runs first so the gate cannot pass vacuously.
python3 scripts/check-grafana-dashboards.py
scripts/check-grafana-dashboards.test.sh
```
