# Incident response notes

Look up the alert and its rule description in the [generated catalogue](alerts.md). The notes below add site-specific checks, recovery procedures and exceptions. For service-account commands, inhibition, notification timing and production access, see the [monitoring runbook](README.md#alert-response-runbook-alert--first-actions).

For registry outages, unexpected dependency or signing changes and missing release evidence,
follow [supply chain incident response](../docs/supply-chain-response.md) before retrying.

## Targets, host and databases

### TargetDown

A **non-probe** scrape target is down. For a container: `${SYSTEMCTL} status <svc>.service`. For `node`, `alloy` or `podman-exporter`: the host service (`systemctl status prometheus-node-exporter alloy`, or `${SYSTEMCTL} status prometheus-podman-exporter`). Blackbox `/probe` jobs are deliberately excluded — there `up==0` is a scrape-timeout artifact; a real probe failure is `probe_success==0` and pages via `BlackboxProbeFailed` / `EdgeIpv6Unreachable` / `DnsResolutionFailed` / `CertificateExpiringSoon` instead. Only `blackbox-exporter` (self `/metrics`) firing here means the exporter itself is down.

### BlackboxProbeFailed

An HTTPS liveness probe failed. Curl the endpoint from outside and from the host; check the edge (`${SYSTEMCTL} status edge.service`), the kernel redirect of 80/443 to it (`systemctl status basetool-edge-firewall.service`, [`EdgeFirewallNotLoaded`](#edgefirewallnotloaded)), the certificate and upstream health. If it fails from inside only, check the public-name aliases (ADR-0196): a rootless container cannot reach its own host through the public address.

### EdgeIpv6Unreachable

A public vhost answers over IPv4 but not IPv6. Check the AAAA record, the edge's v6 listeners on `[::]:8443` and the redirect, which covers both families (`sudo nft list table inet basetool_edge`); `curl -6` from an IPv6-capable host. If it answers from outside, the probe path itself is broken: the v6 alias (`basetool_host_public_name_aliases_v6`), which under Podman 6 must name the host's own public IPv6 address (ADR-0196 Amendment 3).

### DnsResolutionFailed

The public DNS probe against 1.1.1.1 failed — the apex is not resolving its A/AAAA record. Check the zone (`dig A`/`dig AAAA profit-base.online @1.1.1.1`).

### HostDiskCritical / HostDiskWarning

Find the largest consumers (`du -xh /var/lib/basetool --max-depth 2`, `journalctl --disk-usage`, `sudo -u basetool podman system df`). Reclaim images with the cleanup job (`systemctl start basetool-container-cleanup.service`); **never** `podman volume prune` — it removes the named `edge-certs` / `edge-acme-state` volumes (ADR-0194). Critical = act now; the monitoring stores share `/var/lib/basetool` with both PGDATA directories.

### HostInodesCritical

**CRITICAL.** A filesystem has used more than 90 % of its inodes — writes fail with free space left. Look for directories with many small files (`find /var/lib/basetool -xdev -type d -size +1M`, the journal, container storage) and reclaim them the same way as disk space above.

### HostMemoryLow

Read dashboard `01-host` and the container memory panels on `02` to find the grower.

### HostCpuHigh / HostLoadHigh

CPU above 90 % busy, or a 15-minute load above twice the vCPU count, for 15 minutes — every co-located service slows. Find the workload on `02` (per-container CPU and throttling) before touching limits; a high load with idle CPU is I/O contention (`HostIoPressure`).

### HostClockDrift

The host clock is more than 0.25 s off NTP — JWT `iat`/`exp` checks and TLS handshakes start failing (spurious login errors). `chronyc tracking` and `systemctl status chronyd`.

### HostNetworkErrors

A physical interface keeps counting receive/transmit errors — a failing NIC or a saturated link. `dmesg`, `ip -s link show <device>` and the provider's network status.

### HostMemoryPressureStalled / HostCpuPressure / HostIoPressure

PSI pressure on the host; memory full-pressure is the earliest saturation signal before the OOM killer. Read dashboard `01-host`, then the container memory panels. If the panels are **empty**, PSI is off: `ls /proc/pressure` must exist — the role sets `psi=1` for the next boot and does not reboot (`grubby --info=DEFAULT` shows what the next boot will carry).

### PostgresDown / RedisDown

The exporter answers but cannot reach its database or Redis (`pg_up == 0` / `redis_up == 0`) for 2 minutes — `TargetDown` cannot see this, because the exporter itself is up. `sudo -u basetool XDG_RUNTIME_DIR=/run/user/$(id -u basetool) systemctl --user status db-backend.service` (or `db-keycloak` / `redis-session` / `redis-shared`) and `journalctl CONTAINER_NAME=<svc>`. `RedisDown` fires per instance (`redis` label): `redis-session` down stops sign-in and every session; `redis-shared` down leaves sign-in working but stops the exchange (`503 REGISTRY_UNAVAILABLE`), handoff staging and pickup, and the cross-replica live-sync and notification fan-out. A missing or unreadable ACL file — `/etc/basetool/redis/session-users.acl` or `/etc/basetool/redis/shared-users.acl` — keeps that instance from starting at all (ADR-0088). The nightly backup dumps both databases while they run, and its opt-in `--quiesce` stops only the writers, so neither fires for a backup.

### ContainerUnhealthy

A container has failed its **own** health check for 10 minutes (`podman_container_health == 1`, joined to `podman_container_info` for the name). deploy.sh restarts only backend/frontend/ingest; for every other container nothing restarts it. `sudo -u basetool XDG_RUNTIME_DIR=/run/user/$(id -u basetool) podman healthcheck run <name>` and `journalctl CONTAINER_NAME=<name>`.

### HostSecurityUpdatesFailing / HostSecurityUpdatesStale

`dnf-automatic` failed its last run, or has not finished one for over two days (or never recorded one). `journalctl -u dnf-automatic.service`, `systemctl list-timers dnf-automatic.timer`, and that `/etc/systemd/system/dnf-automatic.service.d/20-basetool-metrics.conf` exists (role `tasks/45-updates.yml`). REQ-OPS-032.

### HostRebootRequired

An installed update (kernel, glibc, systemd) has waited a day for a reboot (`needs-restarting -r`). dnf-automatic never reboots — it is an owner decision. The stack comes back on its own after a reboot; the boot unit `basetool-host-updates-metrics.service` clears the flag.

### PostgresConnectionsCritical

Connection pool near max. Check for a connection leak or runaway query; inspect HikariCP and `pg_stat_activity`.

### PostgresWraparoundCritical

XID wraparound age > 1.5 billion (the metric value is an XID count, not seconds). Autovacuum is not freezing; the DB nears a forced read-only shutdown. Check autovacuum progress and terminate long-idle transactions urgently.

### PostgresFatalOrPanic

**CRITICAL.** A PostgreSQL container logged a `PANIC` or a non-benign `FATAL` (the restart-lifecycle FATALs are excluded). Read `{app=~"postgres-.+"} \|~ "FATAL\|PANIC"` in Loki; a PANIC means the server restarted — check disk space on `/var/lib/basetool`, then `journalctl CONTAINER_NAME=db-backend` (or `db-keycloak`).

### DatabaseLoginSuperuser

The backend logs in to `db-backend` as a PostgreSQL superuser (`basetool_database_login_superuser == 1`, read once at startup; REQ-DATA-050). Compare `BACKEND_DB_APP_USER` in `/etc/basetool/basetool.env` with `POSTGRES_USER`, run `scripts/db-runtime-role.sql` in report mode, point the login at the runtime role and redeploy ([`deployment.md` → *Backend runtime login and migration step*](../docs/deployment.md#backend-runtime-login-and-migration-step)); it clears with the backend's restart. Keycloak's login: `check-conformance.py --only database-logins-unprivileged`.

### DatabaseLoginOwnsSchema

The backend serves requests with a login that owns, or may act as the owner of, its database, `public` or a table in it (`basetool_database_login_owns_schema == 1`, read once at startup; REQ-DATA-051), so a compromised backend could alter or drop the schema. Expected only during the documented rollback, where `BACKEND_DB_APP_USER` names the owner role of `BACKEND_DB_USER`. Otherwise run `scripts/db-runtime-role.sql` in report mode (a `pending\|membership\|…` or `foreign\|owned …` line is the cause), point `BACKEND_DB_APP_USER` at the runtime role and redeploy ([`deployment.md` → *Backend runtime login and migration step*](../docs/deployment.md#backend-runtime-login-and-migration-step)); it clears with the backend's restart.

### PostgresDeadlocks

The PostgreSQL log names the statement that was ended, not the other one, because `log_error_verbosity=terse` leaves out the detail that lists both; in the backend it is usually two transactions locking the same rows in opposite order — check the multi-step transaction rules in `docs/agents/backend-concurrency.md`. During a UEX or SC Wiki item sync or a P4K review, a statement on `game_item` points to an item merge that met another write: the write was refused with `409 PESSIMISTIC_LOCK` and stored nothing, or the merge rolled back and tries again. A single one needs no action.

### PostgresLongTransaction

Find it in `pg_stat_activity` (`state`, `xact_start`, `application_name`) and end it with `pg_terminate_backend(pid)` once you know what it is — a gated write on production.

### PostgresCacheHitLow

The buffer-cache hit ratio of one database stayed under 90 % for 30 minutes — queries read from disk. Check recent query or plan changes and `shared_buffers` against the container's memory.

### PostgresTempFiles

More than 1 GB of temp files in an hour — queries spill to disk (a bad plan or `work_mem` too small). Find the heavy queries by `temp_blks_written` in `pg_stat_statements` if it is loaded, else the PostgreSQL log.

### PostgresTableSeqScanHeavy

Sequential scans of one `db-backend` table of more than 2000 live rows read over 1000 rows/s for an hour — a full scan of a 15 000-row table every 15 seconds. The usual cause is a new or changed query filtering on a column without an index; it is not an outage yet, but the scans grow with the table. The PostgreSQL dashboard's *Rows read by sequential scans* panel shows when it began; line it up with the last deploy. In a `READ ONLY` session, find the statement with `SELECT calls, rows, total_exec_time, query FROM pg_stat_statements WHERE query ILIKE '%<table>%' ORDER BY total_exec_time DESC LIMIT 10`, then `EXPLAIN` it with representative parameters. The fix is a Flyway migration adding the index, verified against production-sized data ([`data-persistence.md`](../docs/specs/data-persistence.md), REQ-DATA-016). Smaller tables never fire: scanning them is cheaper than an index lookup.

### PostgresDatabaseOutgrowsSharedBuffers

The application database on disk is above 80 % of `shared_buffers` for an hour. REQ-DATA-016 sizes `db-backend` as fully cached: once the hot data no longer fits, reads go to disk and `PostgresCacheHitLow` follows. Find what grew with `SELECT relname, pg_size_pretty(pg_total_relation_size(relid)) FROM pg_statio_user_tables ORDER BY pg_total_relation_size(relid) DESC LIMIT 15` in a `READ ONLY` session and the 30-day growth panel of the PostgreSQL dashboard. Split each table into heap, TOAST and index (`pg_relation_size`, `pg_total_relation_size(reltoastrelid)`, `pg_indexes_size`) and set `n_tup_upd` beside `n_live_tup` from `pg_stat_user_tables`: a table updated dozens of times per row and much larger than its live rows holds freed space, not data — a sync rewriting unchanged rows (REQ-DATA-016). Then decide: prune data that a retention rule should already remove, stop a rewrite that bloats a table, or raise `shared_buffers` on the `db-backend` `command:` line, re-deriving the container's memory limit from the sizing ledger (REQ-OPS-020, *Postgres — anon under-reports a database* in [`README.md`](README.md)). Freed space is reused but the file does not shrink, so the alert clears only after a `VACUUM FULL` of the bloated tables or a larger `shared_buffers`. Each of these is a gated write on production.

### PostgresLockTableFilling

Held locks on `db-backend` have filled more than half of the shared lock table for five minutes. The table has room for `max_locks_per_transaction × (max_connections + max_prepared_transactions)` locks, 256 × 150 on the `command:` line (REQ-DATA-016), shared by every transaction; the one that asks for a lock while it is full fails with `out of shared memory` and rolls back. A stock action takes one advisory lock per stock lot it touches, so a long-running "Globales Lager leeren" over a very large Lager is the expected holder; a count that stays high after the action ended points to a leaked or idle-in-transaction session. In a `READ ONLY` session, find the holder with `SELECT pid, locktype, count(*) FROM pg_locks GROUP BY pid, locktype ORDER BY 3 DESC LIMIT 10` and read its `state`, `xact_start` and `query` in `pg_stat_activity`. Ending a session (`pg_terminate_backend`) is a gated write on production; raising `max_locks_per_transaction` needs a `db-backend` restart.

### RedisRdbStale

Redis has held **unsaved changes** for over an hour with no completed RDB snapshot — the snapshot fork is failing or blocked. AOF is the primary durability layer, so this is not a data-loss signal by itself; check disk space on the instance's data directory (`/var/lib/basetool/redis` for `redis-session`, `/var/lib/basetool/redis-shared` for `redis-shared`) and its log. It does **not** fire on an idle store: `--save "60 1"` snapshots only when a key changed (the unguarded rule paged twice on 2026-09-08 for exactly that).

### RedisRdbSaveFailing

`rdb_last_bgsave_status:err` — the background save itself failed. Usual causes: no disk space or no write permission on the instance's data directory (`/var/lib/basetool/redis` or `/var/lib/basetool/redis-shared`, owned by the translated uid of container uid 999), or a fork refused for memory.

### RedisAofWriteFailing

`aof_last_write_status:err` while AOF is enabled — the **primary** durability layer is not reaching disk. Check disk space and permissions on the instance's data directory and its log. On `redis-shared` a crash loses the unwritten tail: the backend's reconcile rewrites the exchange registry within 60 s, quotas, idempotency answers and handoffs restart empty.

### RedisMemoryHigh

An instance used >85% of its maxmemory (`maxmemory 384mb` in a 512M container on `redis-session`, `768mb` in 1024M on `redis-shared`). Under `noeviction` the ceiling refuses writes: on `redis-session` new logins/session writes fail; on `redis-shared` the exchange mirror, handoff staging and the gateway's quotas and idempotency answers fail while sign-in keeps working. Check for session growth, the exchange budget or a leak on the Redis dashboard.

### RedisEvictions

An instance evicted keys — impossible under `noeviction`, which both run. Someone changed `maxmemory-policy`: on `redis-session` that silently logs users out, on `redis-shared` it can drop a revocation and re-open access. Restore `noeviction` and find what changed the config.

### RedisConnectionsRejected

`maxclients` reached on the named instance — a connection leak or client storm. Check Lettuce pool usage and the Redis client list.

### RedisAclDenials

Redis refused an `AUTH` or a command under its ACL for five minutes (`acl_access_denied_auth/cmd/key/channel`). It fires per instance (`redis` label). With one ACL user per service (REQ-SEC-068) that is a service password not matching that instance's rendered ACL file (`/etc/basetool/redis/session-users.acl` from `scripts/redis-session-users.acl.tmpl`, `/etc/basetool/redis/shared-users.acl` from `scripts/redis-shared-users.acl.tmpl`), a template rule too narrow for what the service does, or a foreign client. Read `ACL LOG` by field only — its `object` can be a session id or a handoff id ([`docs/deployment.md`](../docs/deployment.md#the-redis-acl)). **Not a cause on release 1.11.0 only:** `basetool-frontend` refused `config\|get` (`reason=command`) twice per frontend start — its keyspace-notification check, refused by design; it did not fire the alert on 2026-09-25. From the release carrying #2067 the frontend sends a `PING` instead and no refusal is expected — verified gone on production after the v1.12.0 deploy, 2026-09-25.

## Certificates and containers

### CertificateExpiringSoon

A **served** certificate is near expiry. Public edge certificates: the `acme` unit renews them into the `edge-certs` volume and `deploy.sh`'s `reconcile_edge` reloads the edge in place within one tick (`EdgeConfigNotLoaded` when it cannot) — check `{app="acme"}` in Loki and `AcmeRenewalFailing`. Internal certificates (each service's leaf under `/etc/basetool/secrets/tls`): re-mint per [`docs/deployment.md` → Internal TLS](../docs/deployment.md#internal-tls-per-service-certificates-from-a-private-ca).

### CertificateFileExpiringSoon

A CA-issued certificate **file** under `/etc/basetool/secrets/tls` expires in under 14 days. No listener serves it, so no probe sees it; the labels name `path`, `subject` and `issuer`. Re-issue it, put the file in place, restart what reads it, then re-read with `sudo systemctl start basetool-cert-expiry.service`.

### SelfSignedCertificateExpiring

A **self-signed** certificate file expires in under 90 days — in practice `ca.crt`, the internal trust anchor. 90 days because its key was destroyed after the mint: replacing it means minting a new CA with every leaf it signs and rolling the anchor through every service, the edge and the monitoring plane together ([`docs/deployment.md` → Internal TLS](../docs/deployment.md#internal-tls-per-service-certificates-from-a-private-ca)). Start the rotation now.

### CertificateMetricsStale

The certificate collector stopped writing (newest sample >36h), or never wrote on a host whose node_exporter has been up 36h. `systemctl status basetool-cert-expiry.timer basetool-cert-expiry.service`; check `/var/lib/basetool/textfile/certificates.prom`.

### EdgeFirewallNotLoaded

**CRITICAL.** A chain of `inet basetool_edge` is missing, hooked wrongly or lost the rule that decides it. Without the redirect chains the public 80/443 reach nothing; without `edge_egress`/`edge_only` the edge may connect anywhere. `sudo nft list table inet basetool_edge`, `systemctl status basetool-edge-firewall.service`; reload with `sudo systemctl restart basetool-edge-firewall.service`. A table that keeps vanishing means something flushes the whole ruleset (`nft flush ruleset` by hand or a tool): find it in the journal. Afterwards run `check-conformance.py --sudo --only edge-firewall`.

### EdgeEgressRefused

**CRITICAL.** The edge's own sockets tried to reach a destination outside its health listener and its four loopback upstreams. The edge resolves no names and staples no OCSP, so there is no benign background source. `journalctl -k -g basetool-edge-egress-refused --since -30m` names each attempt (source, destination, port; at most six a minute). A destination on `127.0.0.1` with a port of ours means an upstream's loopback publish and `basetool_host_edge_upstream_ports` disagree: fix the inventory or the unit and re-run the role with `--tags edge`. Anything else — a public address, another loopback port, DNS — treat as a compromised edge: keep the evidence (`journalctl CONTAINER_NAME=edge` and the kernel journal), stop the edge and redeploy it from the release image before reopening.

### EdgeRedirectTargetForeign

**CRITICAL.** A socket on a port the kernel redirects 80/443 to belongs to a uid the egress limit does not name, so public traffic reaches something other than the limited edge. `sudo ss -tulpn 'sport = :8080 or sport = :8443'` names the process; `sudo nft list chain inet basetool_edge edge_egress` names the limited uid. Another process: stop it, it is answering the internet. The edge itself under another uid: the image or the unit changed its user — align `basetool_host_edge_container_uid` and re-run the role with `--tags edge`.

### EdgeFirewallMetricsStale

The edge-firewall collector stopped writing (newest sample >5m), or never wrote. The three alerts above are blind meanwhile. `systemctl status basetool-edge-firewall-metrics.timer basetool-edge-firewall-metrics.service`; a failing run prints why (`journalctl -u basetool-edge-firewall-metrics.service`); check `/var/lib/basetool/textfile/edge-firewall.prom`.

### ContainerRestartLoop

A container is crash-looping. `${SYSTEMCTL} status <svc>.service` and `journalctl _SYSTEMD_USER_UNIT=<svc>.service`, check the last deploy and the unit's `Memory=` / `PidsLimit=`; roll back if a bad image shipped. Reads `basetool:container:start_time_seconds` (the podman exporter's start time, one series per name across recreates; a container that has never started reports `-1` and is left out). Until 2026-09-22 it read cAdvisor's `container_start_time_seconds` and could not fire on the Podman host (REQ-OBS-014).

### ContainerMetricsMissing / CoreContainerMetricsMissing

Fewer containers report `basetool:container:present` than expected, so the cgroup-fed container alerts (working set, OOM, CPU throttle) are blind. Check the collector: `systemctl status basetool-container-metrics.timer`, `/var/lib/basetool/textfile/containers.prom`, and `ContainerCgroupCollectorStale` / `…FoundNothing`.

### ContainerStartTimeMissing

Fewer than 10 containers report `basetool:container:start_time_seconds` (or none), so `ContainerRestartLoop` cannot fire; a container that has never started does not count. The source is the podman exporter, not the cgroup collector: check the `prometheus-podman-exporter` user unit of `basetool` and its socket access, and `TargetDown`.

### ContainerCgroupCollectorStale / ContainerCgroupCollectorFoundNothing

The cgroup collector stopped writing (or never wrote — `absent()`, since 2026-09-22), or writes a fresh file matching **no** cgroup (a changed slice layout). Every container memory/OOM/CPU/pids alert has lost its input. `sudo /opt/basetool/scripts/cgroup-container-metrics.py --dry-run` shows what it would write; it finds containers as `user.slice/user-<uid>.slice/user@<uid>.service/app.slice/<name>.service` and reads each one's `libpod-payload-<id>` child, where podman puts the limits under Quadlet's `--cgroups=split` (the unit's own cgroup reads `memory.max max`); Podman's transient healthcheck units (`<64-hex id>-<hex>.service`) are skipped.

### HostServiceMetricsMissing

The cgroup collector stopped publishing `alloy` or `node-exporter`, the two host services it reads beside the containers. Either the service is down (`TargetDown` / `SystemdUnitFailed` say so) or its unit was renamed or moved out of `system.slice`, and its memory/OOM/pids alerts have lost their input. Compare `DEFAULT_HOST_SERVICES` in `scripts/cgroup-container-metrics.py` with `systemctl status alloy prometheus-node-exporter`.

### ContainerOomKilled

Check its `Memory=` limit and anon memory on dashboard `02`; on the memory-capped host confirm the OOM hit the intended sacrifice victim, not a core service.

### ContainerMemoryHigh

A container's anonymous (unreclaimable) memory is within 10 % of its `Memory=` limit for 10 minutes — the OOM early warning. Page cache is deliberately excluded; read [the memory-sizing guidance](README.md#why-containermemoryhigh-keys-off-anon-memory--decompose-before-you-size) before raising a limit.

### ContainerCpuThrottledHigh

A container is CPU-starved against its `--cpus` quota (>25% of CFS periods throttled). Read the throttled seconds, not only the ratio ([CPU sizing](README.md#cpu-limits--read-the-average-size-for-the-burst-937-2026-08-03)).

### ContainerPidsHigh

A container is within 20% of its **own** pids cap (cap-relative, so it covers the 512-capped monitoring services and the 2048-capped JVMs). Every task counts, so an unreaped-zombie or thread leak (2026-07-12 ingest native-thread OOM; 2026-07-26 grafana at 512/512 with 493 `ssl_client` zombies) exhausts it and the kernel refuses new tasks — usually first seen as a health check failing with `can't fork`. Confirm with `cat /sys/fs/cgroup/user.slice/user-$(id -u basetool).slice/user@$(id -u basetool).service/app.slice/<svc>.service/libpod-payload-*/pids.{current,max,events}` (the payload child — the unit's own `pids.max` is the user manager's default, not the container's cap) and count zombies with `ps -eo stat,ppid \| awk '$1 ~ /^Z/'`. Reap them (`--init`) or cap the leaking pool. Do NOT raise the cap.

### SystemdUnitFailed

A **system** unit failed (not `dnf-makecache.service`, a distribution timer that heals on its next run when a mirror answers 5xx; `dnf-automatic` and `HostSecurityUpdatesStale` cover patching) (`basetool-deploy`, `basetool-backup`, `basetool-restore-drill`, the collectors, `alloy`, …). `systemctl status <unit>` + `journalctl -u <unit>`. The application containers are **user** units and are not covered here — their state is `podman_container_state` / `podman_container_health` from the podman exporter.

## Business jobs and catalogue feeds

### BankLedgerIntegrityViolation

**CRITICAL.** Investigate the ledger before any further bank mutation. Reconcile balances and identify the divergent entry first.

### BankLedgerIntegritySweepStale

**CRITICAL.** The hourly bank integrity sweep stopped running — while stale the violations gauge is frozen and `BankLedgerIntegrityViolation` cannot fire. Restart the sweep / backend and confirm it succeeds before trusting a clean reading.

### JobOrderLinkedMoneyContradiction

A committed linked attempt disagrees with its effective order fact. Inspect the owning-domain audit and attempt history.

### JobOrderInvalidResponsibility

A writer for the current responsible unit must explicitly transfer it to an eligible unit before processing can continue.

### JobOrderIntegritySweepStale

The hourly job-order integrity sweep has not succeeded for 6 hours; while it is stale `JobOrderItemBlueprintDrift` cannot fire. Check the backend scheduler log for the `job_order_integrity` task and restore it before trusting a "no drift" reading.

### NotificationTimedStale

Timed reminders are late. Check the backend log for the `notification_timed` producer and whether another instance holds its advisory lock.

### UserSyncStale

The Keycloak → basetool user sync has not succeeded recently. Check the sync job logs and Keycloak reachability.

### ExternalSyncStale

A UEX/SC-Wiki catalogue sync has not succeeded in >48h. Check `/admin/sync-reports`, the upstream API and the backend sync logs; correlate with `ExternalFetchErrors` and `ScWikiStepFailing`. A fire that resolves on its own within minutes is not staleness: check `changes(process_start_time_seconds[1h])` for a restart.

### TradeRoutePriceSyncStale

The hourly UEX commodity price job (`uex_price_sync`, REQ-TRADE-002) has had no complete run for more than 3 hours, or none since a start longer ago than that, while the UEX scheduler is on. The stored prices stay; `/materials` and the route tool show them with their age. Open the UEX tab of `/admin/sync-reports` and read the latest `COMMODITY_PRICE` attempt: `FAILED` points to the UEX read (correlate with `ExternalFetchErrors{source="uex"}`), `PARTIAL` to an empty or cut-off price list, a price without a commodity or terminal id, or rows that could not be stored (backend log). A price of a terminal the catalogue lacks does not hold the run back: it is skipped, and the report names the terminal („Terminal nicht im Katalog“) until the daily sweep adds it. The job waits for a running UEX or SC Wiki sweep on the shared sync lock, so a sweep that hangs holds it back too (`CatalogueAttemptRunningTooLong`). Correct the cause; the next run follows within the hour.

### TradeRoutePriceRangeSyncStale

The read of UEX's price ranges (`uex_price_range_sync`, REQ-TRADE-198) has had no complete run for more than 15 hours, or none since a start longer ago than that, while the UEX scheduler is on. It runs every five to seven hours and again within the hour after an incomplete run, so several runs in a row failed. Only the hints on how far a price moved are affected: the stored ranges stay, and no price, search or profit depends on them. Open the UEX tab of `/admin/sync-reports` and read the latest `COMMODITY_PRICE_RANGE` attempt: `PARTIAL` without a stored row points to `/game_versions` or to empty answers of `/commodities_prices`, `PARTIAL` with stored rows to single calls of it that failed or came back empty (the backend log names their terminals at `UEX sent no price ranges`; correlate with `ExternalFetchErrors{source="uex"}`, which stays quiet for an empty answer), `FAILED` to the database. After a patch the terminals that were not read keep the mark "before the patch" until they are read or reported again. The job waits for a running UEX or SC Wiki sweep on the shared sync lock, so a sweep that hangs holds it back too (`CatalogueAttemptRunningTooLong`). Correct the cause; the next run follows within the hour.

### TradeRouteSnapshotStale

A backend replica has not been able to read the route data for more than 2 hours, or never was, while the route tool is on (REQ-TRADE-043, REQ-TRADE-179). It checks every minute and reads again after a sync and after 15 minutes at the latest, so every read since then failed. **When this alert fires, new searches and edit steps on this replica have already been failing for up to about 2 hours:** the tool never computes on outdated data, so they fail once the data is older than 15 minutes or a sync changed it, until a read succeeds. Two places show it earlier: the panel „Snapshot age per replica“ of the dashboard „Trade routes“, which stays below about 16 minutes while the reads succeed, and the backend log, which repeats `Could not build the route data` every minute and says why: the catalogue read (correlate with the PostgreSQL alerts) or the travel geometry. No job starts then, so `TradeRouteJobFailures` stays silent. Finished jobs stay readable. A backend restart does not help while the cause stands. If the cause takes longer to fix, switch the tool off on `/admin/trade-routes`: the members then see that it is off instead of errors, and the engine alerts fall silent.

### TradeRouteJobFailures

More than 5 % of the route jobs of the last 30 minutes ended as `failed` or `lease_expired` (REQ-TRADE-178). With few jobs a single failure is enough, so read the number of jobs on the dashboard „Trade routes" first. `failed`: the backend log has the exception at `Route computation … failed`. `lease_expired`: the replica that computed gave no sign of life for 15 seconds or shut down; correlate with a restart, with `RedisDown` and with a starved CPU. Members start such a job again by hand.

### TradeRouteSearchLaneSaturated

More than 20 searches over up to 5 stops were refused with `search_lane_full` in 15 minutes, for 15 minutes (REQ-TRADE-042). Two run at a time and four wait per replica. On the dashboard „Trade routes" compare the jobs per hour with the p95 duration: long durations point to the CPU of the backend, many jobs of `channel="exchange"` to a client that searches in a loop. `traderoute.jobs.short-queue` lengthens the queue, not the throughput.

### TradeRouteDeadlineHits

More than 25 % of the searches over up to 5 stops of the last hour were cut by the 60-second deadline (REQ-TRADE-041), out of at least 10; an hour with fewer raises no alert. The members get the best route found by then with a hint. Look at the p95 duration by type and at the CPU of the backend. If only the durations rose, compare with the last catalogue change: more terminals or commodities make every search larger.

### LoanerMatrixReadStale

The RSI loaner article (`source="RSI"`, `aggregate="LOANER_MATRIX"`) has had no complete read (`SUCCESS` or `UNCHANGED`) for more than 8 days, or none since a start longer ago than that, while the weekly read `loaner_matrix_sync` is enabled. The longest regular gap is 7.5 days plus up to an hour of waiting for the sync coordinator. The applied revision stays in force. Open the RSI tab of `/admin/sync-reports`: a `PARTIAL` attempt with `LOANER_MATRIX_RESHAPED` names the shape rule the article broke (REQ-HANGAR-022), a `FAILED` one points to the `LoanerArticleClient` WARN lines and `ExternalFetchErrors{source="rsi"}`. Once the cause is fixed, use „Jetzt lesen“ on `/admin/loaner-matrix`.

### LoanerMatrixRevisionWaiting

The newest kept revision of the RSI loaner article has waited more than 7 days since its first read (`basetool_loaner_matrix_revision_waiting_age_seconds`, REQ-HANGAR-031…033); the applied revision stays in force and members keep its loaners. `reason="open_texts"`: texts of it are neither confirmed nor ignored (`basetool_loaner_matrix_open_texts` counts them); confirm or ignore them on the tab „Revisionen" of `/admin/loaner-matrix`, and the revision applies on its own with the last one. `reason="row_threshold"`: every text is resolved, but it drops more than half of the applied revision's rows; compare „Neu" and „Entfällt" in its frame with the article, then apply it with „Diese Revision anwenden" or wait for the next revision. The administrators already got the notice „Loaner-Matrix wartet".

### LoadoutReportWaiting

The oldest open report about a loadout is older than 7 days (`basetool_loadout_report_oldest_open_seconds`, REQ-LOADOUT-041, REQ-LOADOUT-054). The reported share still runs, and nothing deletes an open report. An administrator lists the open reports (`GET /api/v1/loadouts/reported-shares`), then confirms or rejects them; ending the share and banning the member are steps of their own. The administrators already got the notice of the first report on each share.

### LoanerMassRemoval

Catalogue triggers removed more than 20 loaners within an hour (`basetool_loaner_changes_total{change="removed"}` with `trigger` `concept_mark`, `override`, `pair_override`, `revision`, `mapping` or `ship_type_merge`, REQ-HANGAR-036, REQ-HANGAR-041); the members' own writes, Exchange writes, account merges and erasures do not count. Members whose removed loaner sat in a mission unit got a gap notice. Find the trigger in the audit log: the `CATALOGUE_*` event carries `members`, `loanersAdded` and `loanersRemoved`, and each member's `HANGAR_LOANERS_RECONCILED` names the removed types. A revision that dropped many rows or was rolled back to, a remapped or ignored loaner text, a pair set to „Nicht gewähren“, a ship-type merge or a concept-ship override is the usual cause; correct the mapping, the pair override or the concept-ship override on `/admin/loaner-matrix` or `/ship-data` when it was not intended, or apply the revision before again, and the next reconcile gives the loaners back.

### LoanerDriftRepaired

The daily repair run `loaner_reconcile` added (`change="added"`) or removed (`change="removed"`) loaners within the last 24 hours (`basetool_loaner_repairs_total`, REQ-HANGAR-036). Every trigger reconciles inside its own transaction, so a member whose loaners differed from their ships is a defect, already repaired: a write path that changes ships without reconciling the member, or a reconcile that failed. Filter the audit log by `HANGAR_LOANERS_RECONCILED` with `trigger=REPAIR`: the target is the member, `added` / `removed` the loaner types. Read that member's hangar and catalogue events before it to find the write that left the difference, and open an issue for that path. A removed assigned loaner already released its mission unit with the gap notice.

### P4kLoanerSettlementMissed

Within 24 hours the settlement a P4K APPLY runs right after its commit failed (`source="apply"`), or the daily repair run `loaner_reconcile` had to settle concept marks an APPLY left pending or failed to (`source="repair"`; `basetool_p4k_loaner_settlements_total`, REQ-HANGAR-036, REQ-P4K-081). The committed APPLY stands; the marks it moved wait in `p4k_concept_mark_pending`, so until they are settled the ships of such a type keep their origin, fitted mark and mission units, and members keep or miss loaners the catalogue no longer or newly grants. Grep the backend log for `Settling the concept marks and loaners of P4K run` (the run id and the cause) or `Settling the pending P4K concept marks failed`. A `source="apply"` failure alone is repaired by the next run at 03:30 UTC (`CATALOGUE_P4K_LOANERS_SETTLED` with `settledBy=REPAIR` then appears); a `source="repair"` success without an apply failure means the follow-up never ran, typically a restart between the APPLY's commit and its settlement. A repeated failure is a defect: open an issue with the log lines.

### LoanerWritesRefused

More than 5 writes were refused with `409 HANGAR_LOANERS_BUSY` within 15 minutes, because another change held what they lock longer than the 1.5 s they wait (REQ-HANGAR-036): the loaner locks (`basetool_loaner_grants_wait_seconds_count{outcome="refused"}`) or a ship itself (`basetool_ship_lock_refusals_total`: a mission unit's ship, a loadout, a bulk change, a home location, a unit change, a loaner edit). Nothing was written; the members saw „Betroffene Schiffe oder Loaner sind gerade durch eine andere Änderung gesperrt …“ and retry. An admin's bulk undo of a connected application tries a locked member five times and so counts up to five for one member (REQ-XCH-034); no member was asked then. Find the long holder: a patch change holds the loaner locks of the members whose ships it wipes or whose active loadouts it clears until it commits (the latest `PATCH_CHANGE_*` events); a P4K APPLY that merges ship-type twins holds the lock from before its first ship-type write to its commit (the APPLY's `CATALOGUE_SHIP_TYPE_MERGED` events, the P4K import page); a revision, a mapping edit, a pair or concept-ship override or a ship-type merge holds it for its reconcile of every affected member (the latest `CATALOGUE_*` events). A holder of ships alone is one of these as well or a write of the member that hangs; look for it in the backend log and in `pg_stat_activity`. The panel „Ship or loaner writes refused“ tells the two apart, and „Members' loaner lock wait“ shows how long the waits for the loaner locks ran. `BackendWriteQueryTimeouts` counts other answers: such a refusal is never a `PESSIMISTIC_LOCK`. It clears once the holder commits.

### CatalogueAttemptIncomplete

The latest source or aggregate attempt remains `PARTIAL` or `FAILED` for ten minutes, including its first observed failure. Open `/admin/sync-reports` for its actual start/end, pinned build, row counters and census/cleanup decisions. Successful retry clears the state; startup restores the previous outcome. For the RSI loaner article, `PARTIAL` means a reshaped article and `FAILED` a failed read; neither changes a revision. For UEX, a slice fails only after its read failed in transit on every attempt (REQ-DATA-052); the backend log line `UEX read of <resource> failed in transit, attempt …` shows each repetition, and a read that failed without one was refused for good (a `4xx`, a `500`, the size cap or a body that does not decode). A failed slice fails the `CATALOGUE` sweep; the next run, 24 h after it ended or at the next backend start, clears both. A `SHIP_TYPE` `PARTIAL` whose skipped rows the report lists as conflicting source data is a ship type whose stored game UUID differs from the source's and is not the one its P4K GUID confirms; compare it with the latest P4K run's `CHANGED p4k_uuid` and `CHANGED external_uuid` rows for that ship (REQ-P4K-051, REQ-DATA-041). An edition whose class name only the UEX alias ties to its base's row is reported as covered by that base and does not count (REQ-DATA-026).

### CatalogueAttemptRunningTooLong

A complete source sweep (`CATALOGUE`) or the RSI loaner article read (`LOANER_MATRIX`) has remained active for over two hours. Check its durable attempt and outbound request timing before starting another apply; the source coordinator serializes catalogue writes.

### SyncZeroItems

A catalogue sync records successful runs but imported zero rows for 48h — an empty-200 upstream outage that `ExternalSyncStale` misses. Check the upstream API and `/admin/sync-reports`; correlate with `ExternalFetchErrors`.

### ExternalFetchErrors

The named catalogue client swallowed >3 fetch/parse errors (`reason="fetch"`) in 6h; incomplete SC-Wiki page walks (`reason="census"`, a standing floor of about two per run) are excluded and watched by `ScWikiCensusIncompleteStreak`. Check the upstream API and the backend WARN lines from `UexClient` / `ScWikiClient` / `LoanerArticleClient` (a UEX read counts only after `UexReadRetry` used up its attempts); for `source="rsi"` the reason is `fetch` for a failed read and `reshaped` for an article whose table broke a shape rule. Before blaming upstream: the counter resets on backend restart and `increase()` adds the pre-reset segment back (check `resets(...[6h])`), and a fixed count repeating every run is a client-side bug, not an outage (the 2026-08-03 false positive).

### ScWikiCensusIncompleteStreak

The SC-Wiki page walk came back INCOMPLETE on three consecutive daily runs. Since ADR-0195 that no longer implies the orphan sweep stood down — **ScWikiOrphanSweepStandingDown** is the one that means it stopped. Known permanent floor: `/api/vehicle-items` is incomplete on every run (ADR-0195), so treat a change in *which* endpoint fails as the signal. Grep the backend log for `INCOMPLETE` / `Skipping the`. Firing together with `ExternalFetchErrors` = an ordinary multi-day upstream outage; alone = a pagination-contract drift that needs a code fix. A *surplus* over `meta.total` is never what fires this (ADR-0147).

### ScWikiOrphanSweepStandingDown

`basetool_catalogue_orphan_sweep_skipped_total{reason="incomplete"}` rose at least three times in 72h: three daily syncs in a row stood the cross-kind `scwiki_deleted` sweep down, which since ADR-0195 needs the residual `/api/items` census itself to have failed, or a kind pass to have been served a row outside it. Grep the backend log for `Skipping cross-kind orphan sweep (reason=incomplete` and read the census WARNs above it.

### ScWikiItemClassUnknown

`basetool_catalogue_item_class_unknown_total` rose in the last 24h: the SC-Wiki item sync or a P4K APPLY stored items without a class because the source served a class value outside Military / Civilian / Industrial / Stealth / Competition. The sync succeeded; those components show no class chip in the Lager. Grep the backend log for `Unknown SC Wiki item class` or `Unknown P4K item class` and add the value to `ShipComponentClass` with its labels, a colour and a migration widening `ck_game_item_item_class` and `ck_game_item_p4k_item_class` (REQ-P4K-019, REQ-OBS-023).

### ScWikiItemStatsMissing

`max(basetool_catalogue_items_with_stats) == 0` for 48h: neither source (`source="P4K"`, `source="SCWIKI"`) holds a blueprint stat base value in `game_item_stat`, so the Mein-Inventar recipe view shows only the quality factors. Check that a P4K APPLY ran and its catalogue still carries `stats` (`P4kItemStatExtractor`); for the Wiki, fetch one blueprint output via `GET https://api.star-citizen.wiki/api/items/{uuid}` and compare its fields with `ScWikiItemStatExtractor` (REQ-P4K-030, REQ-OBS-023, ADR-0342).

### P4kWeaponFireModesMissing

`max(basetool_catalogue_weapons_with_fire_modes) == 0` for 48h while P4K stat base values exist: no weapon has a row in `game_item_weapon_mode`, so the recipe view falls back to one damage and one fire rate per weapon. Re-apply the current Build (REQ-P4K-004 allows it); if the rows stay missing, check that the export's `projections.weaponCombatBases` rows of model `nominalBullet` carry values and that `P4kReducedWeaponModes` reads them (REQ-P4K-030, REQ-OBS-023, ADR-0449).

### WeaponWithSeveralFireModes

`basetool_catalogue_weapons_several_fire_modes` is above 0: guns of the type `WeaponGun` have entries of more than one fire mode in `game_item_weapon_mode`, which the loadout calculator does not expect (REQ-LOADOUT-054). It counts the first mode and names the gun, so the sums are right for that mode only (REQ-LCALC-004). Several entries of one mode, such as one per ammunition, do not count, and neither do mining lasers and salvage heads. This read-only query names the guns:

```sql
SELECT i.name, count(DISTINCT m.mode_index)
FROM game_item_weapon_mode m JOIN game_item i ON i.id = m.game_item_id
WHERE i.p4k_type = 'WeaponGun'
GROUP BY i.id, i.name HAVING count(DISTINCT m.mode_index) > 1;
```

Compare them with the export of the last APPLY. If the modes are real, the calculator needs a choice of the fire mode: open an issue; the alert stays until then, so silence it in Alertmanager with the issue's number.

### P4kItemFactsMissing

`max(basetool_catalogue_items_with_facts) == 0` for 48h while P4K stat base values exist: no item has a row in `game_item_fact`, so the exchange catalogue's items carry no shield, quantum drive, armour or resource flow values. Re-apply the current Build (REQ-P4K-004 allows it); if the rows stay missing, check that the export's `configurations.shieldGenerators`, `configurations.quantumDrives`, `configurations.resourceComponents`, `configurations.vehicleArmor` and `definitions.damageResistanceMacros` rows still carry their fields and that `P4kReducedItemFacts` reads them (REQ-P4K-111, REQ-OBS-023).

### P4kItemPortsMissing

`max(basetool_catalogue_items_with_ports) == 0` for 48h while items with a stored fact exist: no item has a row in `game_item_port`, so the exchange catalogue's items carry no ports. The import writes them only while `configurations.itemPorts` is complete. Re-apply the current Build (REQ-P4K-004 allows it); if the rows stay missing, check that the export lists `configurations.itemPorts` with selection `all`, that the run reports no `UNKNOWN_VALUE` rows with the field `itemPorts`, and that `P4kReducedItemPorts` reads them (REQ-P4K-112, REQ-OBS-023).

### P4kWeaponFlightDistanceMissing

`basetool_catalogue_weapon_projectile_modes{flight_distance="stated"}` is 0 for 48h while entries with a projectile's damage exist (`flight_distance="unstated"` above 0): no projectile carries its flight distance, so the recipe view shows no range for a projectile weapon. Re-apply the current Build (REQ-P4K-004 allows it); if it stays missing, check that the export's `projections.weaponCombatBases` rows of model `nominalBullet` state `nominalFlightDistance` and that `P4kReducedWeaponModes` reads it (REQ-P4K-030, REQ-OBS-023, ADR-0449).

### ScheduledJobStale

A scheduled job has not succeeded in >26h, or has never succeeded since a restart longer ago than that while it is enabled. Check the backend scheduler and the job's logs.

### ScheduledJobFailureStreak

One scheduled job (`task` label) failed at least three times in an hour. Read its ERROR lines in the backend log; `ScheduledJobStale` follows if it never recovers.

### BusinessMetricsStale

The 60s business-metrics sampler wedged — the queue-depth gauges are frozen and the `*ApprovalOverdue` alerts read stale values. Check the backend log for the `BusinessMetricsCollector.refresh()` failure.

## Exchange clients and data feeds

### ExchangeRegistryChanged

An admin changed the third-party exchange registry or its global switch (`action` label; the bank switch's `bank_switch_on` / `bank_switch_off` fire **BankExchangeSwitchChanged** instead, the job-order switches' `job_order_switch_on` / `job_order_switch_off` / `job_order_writes_switch_on` / `job_order_writes_switch_off` fire **JobOrderExchangeSwitchChanged**). Expected to be rare and deliberate — confirm it in the „Verbundene Anwendungen“ audit tab (REQ-XCH-003).

### BankExchangeSwitchChanged

An admin switched the bank part of the exchange on or off (`action` label `bank_switch_on` / `bank_switch_off`); while it is off the gateway refuses every bank request with reason `bank_exchange_disabled`, the rest of the exchange keeps working. Expected to be rare and deliberate — confirm it in the „Verbundene Anwendungen“ audit log (event `BANK_EXCHANGE_SWITCH_CHANGED`) (REQ-OBS-024).

### JobOrderExchangeSwitchChanged

An admin switched job orders or their writes on the exchange on or off (`action` label `job_order_switch_on` / `job_order_switch_off` / `job_order_writes_switch_on` / `job_order_writes_switch_off`); while the job-order switch is off the gateway refuses every job-order path with reason `job_order_exchange_disabled`, while only the writes switch is off every job-order write with `job_order_writes_disabled`, and the rest of the exchange keeps working. Expected to be rare and deliberate — confirm it in the „Verbundene Anwendungen“ audit log (event `JOB_ORDER_EXCHANGE_SWITCH_CHANGED`). Switching the writes off is the first step of [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OBS-025).

### JobOrderExchangeFeedLagging

For 5 minutes the oldest job order marked for a fingerprint recomputation has waited more than 5 minutes (`basetool_exchange_job_order_dirty_oldest_age_seconds`), so connected applications see job-order changes late. The worker stopped (**JobOrderFingerprintWorkerStale**) or falls behind the marks (**JobOrderFingerprintChurn**): check the backlog and the worker runs in the „Job orders“ row of the Exchange dashboard and the backend log of `job_order_exchange_fingerprint`; if a client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-003, REQ-OBS-025).

### LoadoutStatusRecheckWaiting

For 5 minutes the oldest row of `loadout_status_recheck` has waited more than 30 minutes (`basetool_loadout_status_recheck_oldest_age_seconds`, REQ-LXCH-003). A P4K import, and every other change of what the catalogue offers, notes a row in its own transaction; right after its commit, and again every 5 minutes as `loadout_status_recheck`, the backend compares the loadouts saved meanwhile, writes their feed entries and removes the row in one transaction. While a row waits, connected applications miss that such a loadout has another status; the import, the loadouts and the pages are not affected. Grep the backend log for `Loadout status recheck` (the row's id) and the failed run of the job (**ScheduledJobFailureStreak**), and check whether the job runs at all (`basetool_scheduled_job_last_success_timestamp_seconds{task="loadout_status_recheck"}`). Once the cause is fixed, the next run settles every waiting row by itself; do not delete a row by hand. A row that fails again after a restart is a defect: open an issue with the log lines.

### JobOrderFingerprintWorkerStale

The job-order fingerprint worker (`task="job_order_exchange_fingerprint"`, every few seconds) last succeeded more than 10 minutes ago, or never since the start; no job-order change reaches the exchange feed meanwhile, even with nothing marked. Read the failing run in the backend log (**ScheduledJobFailureStreak**) and check the database; if a client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-003, REQ-OBS-025).

### JobOrderFingerprintChurn

For 2 hours more than 1000 job-order fingerprints an hour changed (`basetool_exchange_job_order_fingerprints_total{outcome="changed"}`). A hierarchy change is a single burst, so a sustained rate looks like a trigger loop or a bulk job rewriting carried fields over and over. Find the writes that keep marking orders; if a client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-003, REQ-OBS-025).

### JobOrderExchangeCapHit

For 30 minutes more than 10 job-order creates an hour were refused `409 JOB_ORDER_OPEN_ORDER_CAP` or `409 JOB_ORDER_DAILY_CREATE_CAP` (`basetool_exchange_job_order_refused_total`, reasons `open_order_cap` and `daily_create_cap`; 20 open client-created orders and 20 client creates a UTC day per member, `app.joborder.exchange.*`). A client creates without reading its `limits`, or loops on creates and cancels, which notifies the writers of both units each time. Check the refusals and the writes per client in the „Job orders“ row of the Exchange dashboard and contact the client's author; if one client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-009, REQ-OBS-025).

### JobOrderExchangeNotFoundSpike

More than 50 job-order writes of connected applications in an hour were answered `404 NOT_FOUND` (`basetool_exchange_job_order_refused_total{reason="not_found"}`): the order is unknown, deleted or outside the member's job-order set, which answer alike. A client keeps writing on orders it should have dropped, or a client or a member is probing order ids. Check the refusals and the writes per client in the „Job orders“ row of the Exchange dashboard and the gateway logs for the members behind them; if one client's writes cause it, follow [„Faulty release on job orders“](../docs/arc42/06-runtime-view.md#68-an-approved-client-syncs-through-the-exchange) (REQ-OXCH-005, REQ-OBS-025).

### BankExchangeNotFoundSpike

More than 50 bank exchange requests in an hour were answered `404` because the requested bank account was not found for the member (`basetool_exchange_bank_refused_total{reason="not_found"}`) — a client or a member probing bank account ids. Check the gateway logs per client and consider suspending the client under *Administration → Verbundene Anwendungen* (REQ-BXCH-006, REQ-OBS-024).

### ExchangeRegistryReconcileStale

The 60s mirror reconcile has not succeeded for 10 minutes, so a lagging mirror is not repaired. Only armed while `APP_EXCHANGE_MIRROR_ENABLED=true` (the job's enabled gauge).

### ExchangeRegistryMirrorStaleAtGateway

The ingest gateway's last successful read of `exchange:registry` is more than 5 minutes old (or it has not read it once since it started) for 10 minutes, while the backend's mirror is enabled. The gateway reads it every 30 s on its own, so this fires without any exchange traffic; `basetool_exchange_registry_mirror_age_seconds` on the Exchange dashboard shows the age. Same checks as the next row (REQ-XCH-003, REQ-XCH-028).

### ExchangeRegistryUnreadableAtGateway

The ingest gateway cannot read `exchange:registry` or the revocation keys and answers every exchange request `503 REGISTRY_UNAVAILABLE` (fail-closed). Check the backend's mirror writes, `redis-shared`, and the ingest ACL user's `~exchange:*` read grant (REQ-XCH-003). A new or emptied `redis-shared` holds no registry until the backend's 60-second reconcile has rewritten it.

### ExchangeBudgetHigh

The gateway's exchange data in `redis-shared` (the idempotency cache) uses more than 80 % of its 128 MiB budget; at 100 % exchange writes are refused `503 EXCHANGE_BUDGET_EXHAUSTED` while the registry mirror and revocations keep their room. Look for a client that writes in a loop (`ingest:xch:budget:c:*`) (REQ-XCH-023).

### ExchangeStoreStepsExhausted

One of the gateway's exchange store steps (`step` label: `budget`, `quota-add`, `quota-take`, `claim-release`, `catalog-version`, `catalog-resolve`, `catalog-refund`) gave up more than five times in ten minutes because its optimistic transaction on `redis-shared` met a changed key on every attempt for 2 s; each give-up answered `503`, never an overshot budget. Look for a client that retries in a tight loop, or more concurrent writes than one budget transaction at a time can carry (`basetool_ingest_exchange_store_conflicts_total`, ADR-0389).

### ExchangeRelayFailing

Admitted exchange requests keep ending in `502 BACKEND_RELAY_FAILED`: the backend answered 5xx, refused with a code outside the exchange error registry, or could not be reached at all (circuit open, no gateway token). Check the backend and its exchange layer and the gateway's `Exchange relay to` log lines (REQ-XCH-011).

### ExchangeAnswerContractBroken

The gateway refused a 2xx answer of the backend with `502 BACKEND_RELAY_FAILED` because it broke its v1 response schema or carried a property the schema does not declare (`client_id` label; fires on any one, REQ-XCH-050). Usually a new exchange DTO field missing from the published schema, possibly a game text on its way to a third party. The gateway's `Exchange answer breaks` log line names the schema, the route and the field path; declare the field in the schema with its class in the field ratchet, or drop it from the DTO.

### ExchangeLargeChangeSetsBusy

More than 30 change sets of over 100 ops were refused `503 RELAY_BUSY` in 15 minutes, for 15 minutes: the four slots of the gateway's `exchangeLargeChangeSets` bulkhead stay taken. Usual after a client release or on a launch day, when many members send a first sync at once; clients retry after 10 s and nothing is lost. Check the backend's CPU and the p99 of `POST /exchange/v1/me/stock/changes` (Exchange dashboard, *Relay capacity*); raise `resilience4j.bulkhead.instances.exchangeLargeChangeSets.max-concurrent-calls` only with headroom there (REQ-XCH-023).

### ExchangeClientRefusalsSpike

One registered client (`client_id`) was refused more than 30 times in 15 minutes for a reason other than its own limits (`rate_limited`, `quota_exceeded`, `idempotency_in_progress`, `relay_busy`) — typically a release below the minimum version, an ungranted capability, revoked keys or broken DPoP proofs. Check the per-client panel on the operations dashboard, then contact the client's author or suspend it under *Administration → Verbundene Anwendungen* (REQ-XCH-028).

### ExchangeCatalogSnapshotBuildFailing

The snapshot build of one catalogue domain (`domain`) failed at least twice in an hour; clients keep the last good version (REQ-CATX-012). The backend log names the cause in the ERROR line `Exchange catalogue snapshot build of <domain> failed`: a single row over the 1 MiB page cap fails every build until the row is fixed (a P4K correction) or the cap changes; a database error usually clears with the next fifteen-minute tick. The *Catalogue* row of the Exchange dashboard shows the builds by outcome.

### ExchangeCatalogSnapshotStale

The catalogue changed more than an hour ago (`basetool_exchange_catalog_source_changed_timestamp_seconds`: the later of the latest applied P4K import and the last P4K correction change), and no build of `domain` has finished without failing since (`basetool_exchange_catalog_snapshot_checked_timestamp_seconds`). Clients still read the snapshot from before the change. The build fails (**ExchangeCatalogSnapshotBuildFailing**), has stopped (**ScheduledJobStale** for `exchange_catalog_snapshot_build`), or keeps finding the catalogue locked: the INFO line `Exchange catalogue snapshot build skipped` in the backend log means a sync or import holds the catalogue lock across every tick (REQ-CATX-006). Silent until the first applied import.

### ExchangeCatalogPageNearRelayCap

The largest current page of `domain` is over 1.5 MiB, 75 % of the 2 MiB answer the ingest gateway relays (`app.ingest.max-payload-bytes`). The build caps a page at 1 MiB (`ExchangeCatalogPacker.MAX_PAGE_BYTES`), so this fires only when that cap was raised past the gateway's headroom; a page over 2 MiB is refused at the gateway and no client can finish the transfer. Lower the page cap again, or raise the gateway's cap in the same release (REQ-CATX-005).

### ExchangeCatalogLimitSustained

For two hours one registered client (`client_id`) had more than 10 catalogue reads an hour refused `429 RATE_LIMITED` or `429 QUOTA_EXCEEDED` (`basetool_ingest_exchange_catalog_requests_total{outcome=~"rate_limited|quota_exceeded"}`; 60 reads a minute per member, 600 per client, 10 transfers per member and domain a UTC day, REQ-CATX-014). A single burst, such as a first sync after a release, stays silent. Typical causes: a sync that ignores `Retry-After`, a client that fetches every page again instead of sending `If-None-Match` to the entry point, or one installation that scrapes the catalogue. Open the *Catalogue requests* row of the Exchange dashboard (refusals by reason, the share of `304`, transfers per client and domain) and the client's `catalog read` log lines in Loki (`client_id` structured metadata): the `userId` there is the member pseudonym `p:<16 hex>`, never the `sub`, so one member's reads group without naming them. The pseudonym is not reversible from the log; a member is only identified by computing the pseudonym of a known `sub` with the host's `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY`, and only when the cut-off needs it. Contact the client's author first. If it does not stop, cut it off with the narrowest step that ends it:

| Cut-off | Reaches | Where | The client then gets |
| --- | --- | --- | --- |
| Lower the client's catalogue limits | the one client | *Administration → Verbundene Anwendungen*, the client's catalogue limit overrides (REQ-CATX-014) | `429` sooner; everything else unchanged |
| Remove the catalogue scope | the one client, one domain | *Administration → Verbundene Anwendungen*, drop `exchange.catalog.items.read` or `exchange.catalog.manufacturers.read` from its capabilities (REQ-XCH-003) | `403 SCOPE_MISSING` on that domain; its other routes keep working |
| Suspend the client | the one client, every route | *Administration → Verbundene Anwendungen*, suspend (audited `EXCHANGE_CLIENT_SUSPENDED`) | `403 CLIENT_SUSPENDED` |
| Revoke an installation or a member's connection | one member of the client | the member disconnects the installation or the whole client (REQ-XCH-008) | `401 INSTALLATION_REVOKED` or `401 CLIENT_REVOKED` for that member |
| Switch the exchange off | every client | *Administration → Verbundene Anwendungen*, the global exchange switch (REQ-XCH-003) | `503 EXCHANGE_DISABLED` |

Restrictive registry changes reach the gateway before their commit, within its 5-second cache (REQ-XCH-003); the alert clears once the refusals stop.

### ExchangeClientDeviceLoginSurge

Members confirmed device codes for one client (`client_id`) more than three times as often in the last hour as in its busiest hour of the seven days before the last day, and at least 5 times. Evening peaks and a steadily growing audience raise that baseline and stay silent; a first promotion wave beyond anything the client saw that week still fires once, so silence the alert in Alertmanager while a known promotion runs. For a client with a browser-extension build its Keycloak Web Origins are `*`, so a page can drive its device flow in members' browsers (ADR-0303). Open the Exchange dashboard's *Keycloak sign-in events per client* panel and the connected-apps audit trail: new connections from members who did not ask for them point to phishing, so suspend the client under *Administration → Verbundene Anwendungen* and tell its developer; a client release or a promotion that brings many members at once is the harmless reading. A device flow that is only started or polled emits no Keycloak event, so this alert sees only confirmed codes.

### ExchangeClientTokenRequestSurge

Device-code redemptions and refreshes for one exchange client (`client_id`, first-party clients excluded) are more than three times its usual hourly rate, and at least 30 of them in the hour are more than its gateway traffic (relays and refusals) explains at three times the client's usual token requests per gateway request. More members or a busy evening raise both and stay silent, so the alert does not grow with the client's audience. What remains is a client release refreshing in a loop without calling the API (contact the developer, or set a minimum version) or someone driving the sign-in from browsers (ADR-0303). A loop whose calls are refused shows on **ExchangeClientRefusalsSpike** instead.

### KeycloakEventMetricsUntagged

Keycloak counts refresh events but none carries `client_id`, so the two surge alerts above match nothing. Check that the rendered `keycloak.env` still has `clientId` in `KC_EVENT_METRICS_USER_TAGS` and the `oauth2_device_*` events in `KC_EVENT_METRICS_USER_EVENTS` (the compose defaults); a host `basetool.env` override wins over them.

### ExchangeDpopProofsFailing

A misimplemented client or a replay attempt; nonce challenges do not count.

### IngestDpopReplayCacheFull

The DPoP `jti` replay cache of one path scope (`exchange` / `other`) holds its total cap (`app.exchange.limits.dpop-proofs-total`, 100 000) and refuses every new proof there — on `exchange` with `503 SERVICE_UNAVAILABLE` and `Retry-After` (which `IdentityProviderUnavailable` leaves out); on `other` with `401`. Each member is capped on its own (600 live proofs), so this takes many members at their cap — check `basetool_ingest_dpop_replay_refused_total{reason="member_cap"}` and the per-IP limiter before raising the cap (REQ-XCH-006).

### ExchangeRelayHeaderForged

`X-Exchange-Client` / `X-Exchange-Capabilities` keep arriving from something other than the gateway acting for a member on an exchange path — somebody is trying to borrow an external client's attribution or capabilities (REQ-XCH-010). The correlationId in the backend log names the request.

### ExchangeGateRefusing

The backend's `ExchangeGate` has refused exchange requests the gateway let through for 15 minutes (`reason` label). Gateway and backend disagree about the registry or a client revocation — check `ExchangeMirrorWriteFailed` and the gateway's registry cache; `revocations_unreadable` means the backend could not read the revocation mirror in `redis-shared` and answered `502`.

### ExchangeDepartureIncomplete

End the member's sessions and consents in Keycloak by hand (REQ-XCH-008).

### ExchangeBulkUndoFailed

An admin's bulk undo under *Administration → Verbundene Anwendungen* ended `FAILED`: the members it processed are undone, the others still carry the client's changes. Open the run's details on the admin page for the members marked as failed, check the backend log for the run id, and start the undo again once the cause is fixed — it only touches what is not undone yet. A member listed as not undone yet was only locked by another process, such as a P4K import; start the undo again once that has ended (REQ-XCH-034, ADR-0227).

### ExchangeRemoveSpike

One registered client (`client_id`) removed more than 100 blueprints, stock lots, ships or org-stock entries (each book-out, sale and move into another pool counts) across its members in an hour — the per-member guard does not catch a faulty release spread over many members. Suspend the client, then let the members undo (REQ-XCH-028).

### ExchangeOrgStockRejectionSpike

More than 50 org-stock ops of one client were rejected in an hour (`basetool_exchange_writes_total{resource="org_stock",outcome="rejected"}`): pools the member is no Logistician of, personal or foreign entries, stale versions, unknown holders, earmarked or offered stock, invalid earmarks. A client ignoring the per-op reasons or probing other pools; check its writes and consider suspending it (REQ-XCH-045).

### ExchangeGuardStorm

The mass-change guard held back more than 10 distinct change sets of one client in an hour, the org stock's held per writer and pool included; members get many confirmation links. Resends of a batch that still waits for the member are not counted here (ADR-0281). Check the client's writes and consider suspending it (REQ-XCH-021, REQ-XCH-046).

### ExchangeInstallationSurge

A growing audience raises the baseline, so only a wave beyond the client's recent peak fires; silence it in Alertmanager while a known promotion runs. Check the notifications and the admin page (REQ-XCH-007).

### CataloguePublicRouteEnabledUnexpectedly

The anonymous public catalogue route (`/catalog/v1/public/`, REQ-CATX-016, ADR-0467) answers while `basetool:catalog_public_route_expected` in `prometheus/alerts/business.yml` is `0`: either the gateway reports its switch on (`basetool_ingest_catalog_public_enabled` 1) or the `blackbox-public-catalog-off` probe no longer gets `404` from the internet while the gateway's contract document does. If the route was switched on deliberately, set the recording rule to `vector(1)` and drop the probe job in the same change; otherwise cut it off. Every step on the production host is a gated write ([`docs/agents/production-host-access.md`](../docs/agents/production-host-access.md)).

**Cut-off procedure**, in this order, each step on its own enough to stop new answers from the gateway:

1. **Switch the route off.** Set `BASETOOL_EXCHANGE_PUBLIC_CATALOG_ENABLED=false` in `/etc/basetool/basetool.env`, render `env.d` with `render-env-d.py` and `${UCTL} restart ingest.service`. Every `/catalog/**` request then answers `404` with `Cache-Control: no-store`; `basetool_ingest_catalog_public_enabled` reads `0` and the `disabled` outcome counts the refusals.
2. **The global exchange switch** under *Administration → Verbundene Anwendungen* is the second lever when the gateway cannot be restarted: the route then answers `503 EXCHANGE_DISABLED` — but so does every exchange client of every member, so use it only while step 1 is not possible.
3. **Purge the edge cache.** The edge keeps version pages it already fetched for up to an hour and serves them without asking the gateway. `${UCTL} restart edge.service` empties its tmpfs cache at once; it interrupts every vhost for the restart, so take it only when the pages must not be served for the rest of that hour.

Check afterwards: the probe `probe_success{job="blackbox-public-catalog-off"}` is `1` again and the Exchange dashboard's *Public catalogue* row shows no `ok` answers.

### CataloguePublicCapSustained

For two hours the public catalogue route refused more than 100 requests an hour at the per-network limits (`429 RATE_LIMITED`, 120 a minute) or the daily transfer cap (`429 QUOTA_EXCEEDED`, 50 transfers per network, domain and UTC day). A client that ignores `Retry-After`, re-downloads the entry point without `If-None-Match`, or a scraper rotating through its limits. Split `basetool_ingest_catalog_public_requests_total` by `outcome` and `domain` on the Exchange dashboard's *Public catalogue* row and read the source addresses of the 429s in `{app="edge"}` (the ingest vhost); the metrics carry no address. If it does not stop, cut the route off (**CataloguePublicRouteEnabledUnexpectedly** → *Cut-off procedure*).

### CataloguePublicBudgetExhausted

The route's global budget of 1200 requests a minute for all anonymous callers together ran out, and it answered `503 PUBLIC_CATALOG_BUSY` — to legitimate clients as well. The per-network limits did not stop it, so it is many networks at once: read them in `{app="edge"}`, compare with `rate_limited` on the *Public catalogue* row, and cut the route off if it does not stop (**CataloguePublicRouteEnabledUnexpectedly** → *Cut-off procedure*). Members' exchange routes are not affected; the budget is the public route's own.

### CataloguePublicCapUnavailable

The gateway could not read or count the daily transfer cap in `redis-shared` and answered `503 SERVICE_UNAVAILABLE`: the route fails closed and refuses every transfer until it can. Check `redis-shared` (**RedisDown**, **RedisMemoryHigh**, **RedisAclDenials**) and the ingest ACL user's grant on the counter keys `ingest:pubcat:*` (`INCR`, `EXPIRE`). Nothing needs to be cut off; the route recovers by itself once `redis-shared` answers.

## Notifications, identity and ingest

### NotificationExecutorRejected

The notification executor refused after-commit callbacks even after the 30 s wait for room, so those notices were never created (REQ-NOTIF-029). Read the ERROR lines `rejected a task` in the backend log; a stalled database keeping the four notification threads busy is the usual cause.

### UserSyncZeroItems

User sync succeeds but processes zero users (Keycloak returned an empty roster) — local accounts will drift. Check Keycloak reachability and the sync path.

### KeycloakSyncFetchFailing

The Keycloak Admin-API roster fetch threw in the last 6 hours and was swallowed into an empty roster: the user sync reports success with zero users while local roles drift — departed members keep access. Check Keycloak reachability from the backend and the sync log; pairs with `UserSyncZeroItems`.

### UserCallsignCollision

A login with an unknown subject met an existing account holding the same callsign, so a new pending registration was created. Resolve it in the registration queue (the row carries the duplicate-callsign marker) by an explicit merge — never by approving a second account for one member.

### IngestHandoffErrors

The ingest gateway is failing requests (`reason` label): `staging_unavailable` — `redis-shared` refused a staged draft or change set (see `IngestStagingUnavailable`); `internal` — an unexpected `500`, whose stack trace is in the gateway log. Relay failures to the backend are `ExchangeRelayFailing`'s.

### IngestStagingUnavailable

The gateway could not park a client's draft or held-back change set in `redis-shared`. Check the `redis-shared` unit and the gateway's Redis configuration — the backend itself is fine.

### IngestAudienceGateOff

The gateway's JWT audience check is off (`basetool_ingest_gate_enforcing{gate="audience"}` = 0), so any valid realm token passes its decoder. Set `BASETOOL_INGEST_EXPECTED_AUDIENCES=basetool-ingest` (**never** the backend's audience; the `exchange.*` client scopes stamp it) per `docs/archive/INGEST_KEYCLOAK_SETUP.md` step 7a, re-render `env.d`, restart `ingest`. The startup log's `Audience gate` line shows the posture.

### IngestServiceAccountTokenFailing

Check `BASETOOL_INGEST_SERVICE_ACCOUNT_CLIENT_ID` / `_SECRET` / `_TOKEN_URI` in the rendered `env.d/ingest.env` (without printing the secret) and Keycloak reachability from the gateway.

### IngestAuthFailureSpike

The gateway rejects presented tokens (`reason="invalid_token"`: expired, wrong issuer or audience, bad signature) at an elevated rate on one `path_scope` — `exchange` is the exchange routes, `other` every other path. Normally zero; possible token guessing, or a client sending stale tokens. Split with `sum by (reason, path_scope) (rate(basetool_ingest_auth_failures_total[5m]))`.

### IngestPayloadRejectedSpike

The gateway refuses oversized `/exchange` bodies (`413`) at an elevated rate — oversized-body probing against the public surface, or a misconfigured client. Read the source addresses in `{app="edge"}` for `ingest.profit-base.online` and check the fail2ban jails (`{app="host-fail2ban"}`).

### OnBehalfOfRefusedSpike

The backend keeps refusing an `X-Ingest-On-Behalf-Of` header from a caller that is not on the gateway allowlist (`reason="not_a_gateway"`). Either `BASETOOL_INGEST_GATEWAY_CLIENT_IDS` does not match the gateway's real client id — then uploads fail too — or somebody is probing for impersonation. Check the gateway's own token first, then the access log for the source.

### ActingMemberNotLiveRefused

The gateway keeps naming a member the backend will not act for — unknown locally, or gone from the last Keycloak roster. Usually an offboarded member's connected application still running: find them by the correlationId in the backend log. If the refused subjects vary, somebody is enumerating user ids; the source is in the access log.

### OnBehalfOfWithoutAuthenticatedCaller

For 30 minutes `ActingMemberFilter` refused on-behalf-of requests that reached it with no authenticated caller. If uploads fail too, suspect the security filter order (`SecurityConfig` against ADR-0129) or silent authentication failures; if they work, an unauthenticated caller is sending the header — check the access log.

### ApiUnknownClient

A token whose `azp` names no known client drove `/api/**` for 10 minutes. Either a first-party client was added to the realm without `app.monitoring.api-clients.known-client-ids`, or something unapproved uses the API — identify it from Keycloak's client sessions and the frontend's and gateway's access logs. The label stays `other` by design.

## Application runtime and backend calls

### OptimisticLockConflictSpike

Check recent deploys; look for a coarse lock or a missed `data-version` propagation on the affected surface.

### BackendWriteQueryTimeouts

The general query timeout (30 s) ended a statement of a request that can write; the user got `409 PESSIMISTIC_LOCK` and nothing was saved, so the 5xx rate does not show it. A single wait for a lock ends sooner and fires `BackendLockWaitsEnded`, so the statement waited for several locks one after the other or was slow itself. In Loki, the backend's WARN line `A write ran into the query timeout` names the route and the correlation id. A patch change, a catalogue import or another long transaction at that time points to locks: `basetool_loaner_grants_wait_seconds` and the audit log show it. If there was none, or the same route returns, the statement itself is slow: look at its plan and at the backend latency on dashboard `03`.

### BackendLockWaitsEnded

A request waited for a database lock until its bound ended it — the general lock timeout of 25 s (REQ-DATA-009), the patch-change trigger's 20 s, the 1.5 s of a write that names an item, the 0.5 s of an item merge in the P4K review (REQ-DATA-034) — or PostgreSQL ended a deadlock. The backend saved nothing and answered `409 PESSIMISTIC_LOCK`: an Exchange client gets that answer, a web user has usually seen the page's timeout message before, except after the two short bounds, where the page shows the answer. An account merge that finds the accounts still joining operations gives the same answer without a lock wait. A write refused because a patch change is being recorded gives it too, but is not counted here; its log line is `Patch-change history busy`. On the route `/api/v1/exchange/org-stock/changes` it can also be an Exchange client that repeated a change set while its own first request still ran; that repeat booked nothing. In Loki, the backend's WARN line `Pessimistic locking conflict` names the route and the correlation id; the audit log shows a patch change or a catalogue import at that time. A single one behind such a run needs nothing more. If it returns, find the session that holds the lock while it lasts: `pg_stat_activity` with `pg_blocking_pids(pid)` names it, and `HikariPoolPending` shows whether the pool runs short.

### IdentityProviderUnavailable

Check Keycloak reachability / DNS before 5xx surfaces to users. The ingest gateway's 503 for a full DPoP replay store is subtracted (its auth-failure reason `dpop_store_full`); `IngestDpopReplayCacheFull` covers that.

### Http5xxRateHigh / HttpLatencyP95High / LogbackErrorSpike

One application returns more than 1 % 5xx, answers its p95 slower than 2 s, or logs ERRORs above 0.2/s, for 10 minutes. Check the last deploy first, then the application's ERROR lines in Loki (the `level` label) and dashboard `03`; a matching `CircuitBreakerOpen` or `HikariPoolPending` names the dependency.

### NavigationEndpointsErroring

More than 5 % of the navigation preference and dashboard requests (`/api/v1/navigation/*` on the backend, `/navigation/*` and `/dashboard/*` on the frontend) failed with a 5xx for 10 minutes. Pages keep rendering with the defaults and the stars off, but favourites, hidden pages and the dashboard layout cannot be saved, and a failing widget shows its own error. `sum by (application, uri, status) (rate(http_server_requests_seconds_count{uri=~"/api/v1/navigation/.*\|/navigation/favourites\|/dashboard/.*", status=~"5.."}[10m]))` names the failing route; look in the backend log for the correlation id, then at the connection pool on dashboard `03`. The meters `basetool_navigation_preference_writes_total` (outcome `error`) and `basetool_navigation_personalised_accounts` are on dashboard `07`.

### JvmHeapHigh / JvmGcOverheadHigh

The heap has been above 90 % of its max, or GC pauses have taken more than 20 % of wall time, for 10 minutes — the collector is thrashing and latency degrades. Read the heap and allocation panels on `03`; a steady climb after a deploy is a leak, not a sizing problem.

#### Backend pause diagnostics

Read the [failure phase](../healthcheck/README.md#failure-phases) and UTC start and end
from the container health history. In Grafana Explore, select Loki and narrow the range
to the incident. Filter the backend JVM stream with this query.

```logql
{app="backend-stdout"} |~ "\\[safepoint|GC\\([0-9]+\\)"
```

Match a GC ID within one JVM using UTC and uptime. A reset of uptime starts a new timeline.
The GC summary gives pause duration. The CPU line gives user, system and elapsed seconds.
Divide user plus system by elapsed time to estimate the number of busy cores during that
pause. The safepoint line gives the JVM stop time in nanoseconds. Compare its end timestamp
and total duration with the check interval. A pause can sit inside the safepoint, so adding
the two durations double counts time. Use `backend-migrate-stdout` for the migration job.

### JvmThreadsHigh

More than 1638 live threads — 80 % of the JVM containers' `PidsLimit=2048`. At the cap the JVM cannot create native threads (`JvmNativeThreadExhaustion`). A steady climb is a thread leak: take a thread dump (`jcmd <pid> Thread.print` through `podman exec` — a gated write on production) or compare the thread-state panels on `03`.

### JvmNativeThreadExhaustion

**CRITICAL.** A JVM logged `pthread_create failed` / `unable to create native thread`: its container hit the pids cap and the app is failing. Restart the service to recover, then find the leak — `ContainerPidsHigh` and `JvmThreadsHigh` are the leading signals.

### HikariPoolPending / HikariConnectionTimeouts

Threads wait for a database connection, or a request waited ~30 s for one and failed. Look for a slow query holding connections (`pg_stat_activity`) before enlarging the pool; `PostgresLongTransaction` is often the cause.

### CircuitBreakerOpen

A Resilience4j circuit breaker (`application` / `name` labels — the frontend's backend client, or in `basetool-ingest` `exchange` for the exchange relay) is open: its downstream, usually the backend, is failing. Check the backend first; the breaker closes on its own once calls succeed.

### BulkheadNearSaturation

Check the `name` label and backend latency. The warning requires 10 minutes of sustained load.

- `catalogPublic` has at most one of four slots free. Check the *Public catalogue* row on the Exchange dashboard. At full capacity the gateway refuses new reads with `503 RELAY_BUSY`. **CataloguePublicBudgetExhausted** separately tracks the route's per-minute request budget (`503 PUBLIC_CATALOG_BUSY`).
- `exchangeLargeChangeSets` has its own **ExchangeLargeChangeSetsBusy** alert and is excluded here.
- Other bulkheads have fewer than five free slots. In the frontend, check concurrent load and page render times.

### PurchasingSettlementOverdue

A purchasing deal has been past its settlement date for 3 days (`basetool_purchasing_settlements_overdue` above 0). The delegate, the governing leadership and the bank management got the one-off notice; open the deal list filtered to overdue deals and chase the settlement (REQ-PUR-018). Warning severity, `keep_firing_for: 1h`.

### RetryRateElevated / BackendCallFailureSustained

Frontend→backend calls succeed only after a retry (above 0.2/s), or keep failing (above 0.5/s), for 10 minutes while the breaker may still be closed. Check backend health and the frontend→backend network path.

### FrontendBackendFanoutHigh

The frontend made more than 10 backend calls per inbound request for 15 minutes — a page or fragment lost its read gating. Check recent frontend controller changes for an ungated backend fan-out.

### HttpUriTagCapNear

An application reports 900 distinct `uri` values on `http.server.requests` or `http.client.requests` (`meter` label), 90 % of its `max-uri-tags` cap of 1000. Past the cap Micrometer drops every new route without a metric, so it silently leaves the 5xx and latency alerts. Raise `management.metrics.web.*.max-uri-tags` in the module's `application.yml` together with `UriTagCapacityTest`, or find the raw path leaking into the tag.

### CacheSizeEvictionsHigh / CacheHitRatioLow

A cache (`cache` label) evicts live entries at its size cap, or serves under 50 % hits at real traffic. Raise the cap or find the key explosion (an unbounded pageable-keyed cache); otherwise the database is re-hit.

### HealthContributorHanging

A Spring Boot health contributor took more than 10 s; readiness and the container health check (5 s timeout) fail while the app looks alive. The log line names the contributor — usually Redis or the database behind it.

## Member access, audit and data retention

### SecurityExpressionEvaluationFailed

Any `basetool_security_expression_failures_total` increase in 10 minutes: a `@PreAuthorize` expression could not be evaluated, so that operation answers `400 ILLEGAL_ARGUMENT` to every caller. `kind="evaluation"` is a bean or method the context lacks (a renamed security bean), `kind="other"` an expression without a decision. A deploy defect — the WARN line of the 400 names the expression (REQ-OBS-020).

### BackendAuthFailureSpike

The backend rejects presented tokens (`reason="invalid_token"`) at more than 0.05/s for 10 minutes — possible token guessing. Split with `sum by (reason) (rate(basetool_auth_failures_total{application="basetool-backend"}[5m]))`; `no_credentials` is the ordinary background and counts elsewhere.

### RateLimitRejectionSpike

One application rejects more than one request a second through its rate limiter for 10 minutes. Find the source (`{app="edge"}`) and decide whether it is abuse or a limit too tight for a real client; `RateLimitRejectionRatioHigh` gives the ratio.

### RequestBodyRejectedSpike

The backend refuses oversized JSON bodies (`413`) on a capped import path at an elevated rate — memory-DoS probing of the refinery import, or a client bypassing the frontend's proxy cap. Read the source in `{app="edge"}`.

### PendingApprovalBlockSpike

Pending-approval 403s at more than 0.2/s for 10 minutes — more than the occasional pending account; likely an authorities-converter or approval-sync regression leaving approved members with only `ROLE_PENDING_APPROVAL`. Check the last deploy and the user sync.

### AuditSilenceAnomaly

An audited area has gone unexpectedly quiet. Verify the audit pipeline is recording; a silent area may mean logging broke, not that activity stopped. Carries `keep_firing_for: 15m` so a restart window (a release, a heal, a `backup.sh --quiesce` run) does not produce a RESOLVED + FIRING pair.

### AuditDomainSilenceAnomaly

One audit domain recorded nothing for 30d while others stay active — it may have lost its audit wiring (REQ-AUDIT-001). Check the domain's `auditRecorder.record` calls. `ROLE`/`PERSONAL_INVENTORY`/`MARKET`/`HANGAR`/`BLUEPRINT`/`CONNECTED_APPS`/`SUPPLY`/`PURCHASING`/`CATALOGUE`/`PATCH_CHANGE`/`REPUTATION`/`TRADE_ROUTE`/`LOADOUT` are excluded; review their volume on the `07` per-domain tables. Same `keep_firing_for: 15m` hold.

### BankAuditSilenceAnomaly

The bank audit trail recorded nothing for 60d while the backend is up. Verify bank mutations still write `bank_audit_event` rows. Same hold.

### RegistrationApprovalOverdue / BankBookingApprovalOverdue

An approval queue is aging past SLA. Notify the approvers; clear the backlog.

### DeletionRequestOverdue

A member's Art. 17 erasure request has been pending more than 14 days. Art. 12(3) gives one month, so this is a warning with headroom: decide it in Administration -> Löschanträge. A refusal needs a written reason (REQ-SEC-061).

### UserDeletionUnfinished

An account has been gone from Keycloak for more than 7 days while its local row is still there. Finish it in Administration -> Mitglieder (REQ-SEC-059). Service-account rows (`service-account-%`) are excluded.

### AccountErasureKeycloakDeleteFailed / AdminAccountAutoActivated

An erasure deleted the local data and not the Keycloak account, or an account earned `Admin` at login as a bootstrap subject, with no admin's decision behind it. The remedy is manual; the paired audit row carries the account id the Keycloak console needs.

### AdminOtpMarkerOutOfStep

The backend could not map or remove the Keycloak realm role `Admin` (the admin-OTP marker), or the last roster sync left an admin without it; an admin without the marker is not asked for a second factor. Read the backend log for `Admin-OTP marker`: `Forbidden` means `backend-service` lacks `view-users` or `manage-users` of `realm-management`. Fix Keycloak's reachability, those two roles or the missing realm role, then press *Jetzt synchronisieren* (REQ-SEC-082). The alert clears 26 hours after the last failed call.

## Imports, orders and live updates

### P4kImportDue / P4kImportChannelRejected / P4kImportIncompleteExportRejected

Check the last successful APPLY, the upstream game version and the due signal. For a channel rejection check the uploaded file and select a LIVE export. For an incomplete-export rejection export the catalogue again with the archive key; the refused file's `source.archiveKey` or `source.encryptedEntriesUnread` shows why.

### PortTypeUnknown

`basetool_catalogue_port_types_unknown` is above 0: ship loadouts of the last APPLY name port types on neither list of REQ-LOADOUT-029, so members cannot fill these ports on the loadout page. The run's change report lists them as `UNKNOWN_VALUE` rows with the field `types`. Add each type to `LoadoutSlotKind` (a slot) or to the types left out in `LoadoutPortTypes`; the gauge falls to 0 with the next APPLY after that release.

### LoadoutCalculatorSlow

95 % of the calculations of a loadout should take at most 300 ms on the server (REQ-LCALC-007); for 15 minutes they took longer, with at least 20 of them in 15 minutes. The dashboard „Loadouts" shows the percentiles and the number of calculations. The time starts once the request holds a connection, so the cause is the database itself or the CPU of the backend; waits for the pool are `HikariPoolPending`. If only the number rose, look at the CPU and at the dashboard of PostgreSQL. If the duration rose at a steady number, compare with the last P4K import: more ports or parts per ship make every calculation larger.

### LoadoutCalculatorFailures

More than 5 % of the calculations of the last 30 minutes ended as `failed`, an unexpected error; a request that names a ship, item or slot it may not ends as `refused` and does not count (REQ-OBS-030). With few calculations a single failure is enough, so read their number on the dashboard „Loadouts" first. The backend log has the exception. If it began with a P4K import, a part or ship of that Build breaks the calculation: note its id for the issue. Nothing is lost, since a calculation stores nothing.

### P4kImportUnknownValues / P4kImportItemClassNullShareRose

Inspect `UNKNOWN_VALUE` entries in the change report for unmapped grades or classes. Compare the last two APPLY runs for a jump in missing classes.

### P4kReviewCaseStale

Open the oldest unresolved review group on `/admin/p4k-import` and inspect its source actions.

### P4kPledgeDatasetHeld

The mass guard held the pledge dataset in the last APPLY (REQ-P4K-087): it would have removed more than half of the pledge marks in force or newly marked more than five types holding a P4K GUID, so the run wrote none of its identities and marks. On `/admin/p4k-import` read the run's sweep line for `SHIP_PLEDGE` and its report rows. A real store change: import the catalogue again with the mass-guard override ticked. A broken dataset: fix it in p4kx and import a new export. The alert clears with the next APPLY that does not hold it.

### P4kScmdbReadFailed

A read of scmdb's list threw after the fetch, while it stored its outcome (REQ-P4K-097); the backend log carries the `scmdb_sync` failure with its cause, usually the database. Nothing of that read was stored, so the panel on `/admin/p4k-import` still shows the read before it and `P4kScmdbSetMismatch` cannot see the mismatch. Fix the cause, then press *Jetzt abrufen*. The alert clears an hour after the last failure.

### P4kScmdbSetMismatch

For more than seven days the scmdb list in force has not been the one for the imported build (REQ-P4K-097). The scmdb panel on `/admin/p4k-import` shows the build the last read looked for, its outcome and since when. `NO_FILE_FOR_BUILD`: scmdb has not published a list for that build yet; check `data/latest.json` in `KrovaxCode/SCMDB_DATA` and press *Jetzt abrufen* once it names the build. `FAILED`: read the backend log for `scmdb` and `basetool_external_fetch_errors_total{source="scmdb"}`; the backend reaches `raw.githubusercontent.com` directly. Until then the last list stays in force: disable an scmdb correction there that no longer fits the build. The alert clears with the first read that finds the build's list.

### StoragePlaceUnconfirmed

For more than seven days a live UEX city or space station has had no storage place (REQ-P4K-086), so members cannot store there. Open `/admin/starmap`. A place named by a proposal: create its storage place, or dismiss the proposal when it needs none. A place under *Wartet auf ein Kartenobjekt*: import the current P4K catalogue, or link it by hand under *UEX-Verknüpfungen* when the import does not match its name or its object left the game or was hidden. The alert clears once every place has a storage place or a dismissed proposal.

### StarmapObjectsMissing

The starmap shows no map objects, or over 20 % fewer than the day before (REQ-MAP-036). The panel *Map objects by kind* of the dashboard „Starmap" names the kinds that fell. After a P4K import read its report on `/admin/p4k-import`: objects that left the game are right to go, and the alert clears once the day before is as small. A broken export: fix it in p4kx and import again. Without an import look on `/admin/starmap` for objects an admin hid and for a star system without its UEX link. No objects at all right after a first installation: import the P4K catalogue.

### JobOrderStale / RefineryOrderStale / OperationStale

A work-queue item has been open past its baseline (job order > 180d, refinery order / operation > 90d). Close, reassign or cancel it.

### MailDeliveryFailing

Check the relay and the backend log.

### MailDroppedConfigDrift

Mail is enabled but going nowhere (`dropped_no_host` / `dropped_no_sender`). The deliberate `APP_MAIL_ENABLED=false` kill switch is excluded, so switching mail off on purpose never pages.

### SsePushChannelDead

Check the edge for response buffering on the stream endpoints and the relay.

### LiveSyncRelayDropsSustained

The live-sync relay dropped >3 frames/h on one `topic_class`/`reason`, sustained 15m. `throttled`/`topic_throttled` = a client or room over its bucket; `send_failed` = sockets breaking mid-write (edge WebSocket timeouts); `topic_cap` = a client subscribing past its cap; `authorize_saturated` = subscribes failing **open** — security-relevant.

### LiveSyncRedisFanoutBroken

The live-sync or notification fan-out has failed to publish to `redis-shared` for 10 minutes; cross-instance delivery silently degrades to single-instance. Check `redis-shared` reachability and the services' ACL channel grants for `basetool:livesync:changed` / `basetool:notify:published` ([`docs/deployment.md` → *The Redis ACL*](../docs/deployment.md#the-redis-acl)); `RedisAclDenials` fires beside it when the grant is the cause.

### FrontendLoginBroken

Repeated OAuth2 `provider_error`s with zero successes — login is likely broken at the token-exchange step. Check frontend logs and Keycloak reachability from the frontend. `invalid_state` / `other` dominating on dashboard `07` is bot noise.

### SseRelayPoolNearSaturation

The frontend holds more than 800 of its 1000 notification SSE relay slots for 10 minutes; past 1000 the next viewer's push is dropped without an error. Check the concurrent viewers and streams per user before raising the `frontend-sse-pool` size.

### SessionValueDropsSustained

Unreadable session values dropped at >20/15m for 30m. The frontend WARN from `SessionAttributeDiagnosticMapper` names the attribute and the type id. A decaying burst after a deploy is a backlog repairing itself; a held rate means something is still *writing* an unreadable value (REQ-SEC-049, REQ-SEC-050). Do **not** raise the threshold.

### SessionUnmappableSustained

More than 20 session hashes per 15 minutes lack a required field, for 30 minutes; those members are signed out. The frontend WARN from `SessionAttributeDiagnosticMapper` names the field. A burst after a `redis-session` restart, an AOF truncation or a session purge decays on its own; a climbing rate means hashes are lost in volume, and the whole active population at once means the session wire format broke (REQ-SEC-063).

### SessionTypeOutsideAllowList

A session value names a class outside `SessionTypeAllowList` (the frontend WARN names it once per lifetime). `mode=report`: nothing broke, but enforcing would drop it — add a legitimate class to the list and keep reporting until this stays silent. `mode=enforce`: the attribute was refused, correct for a foreign class and a defect for a legitimate one (REQ-SEC-067).

### ClientErrorSpike

The browser error beacon reports one `kind` at >20/h and >3x its 24h average; a `csp_violation` counts only with `code_origin` `self` (our own code, which always names its source file), so extension, browser-translation and injected code without a source file (`inline`) never wakes anyone. Check the last frontend deploy; raise `ClientErrorReportController` to DEBUG for the message and script URL (for `csp_violation` read `basetool_client_csp_violation_total` by `directive` and `code_origin` first, dashboard `07` panel 85 — `code_origin="extension"` is a browser extension, not our code; the DEBUG line then adds the blocked origin; a Trusted Types sink shows as `require-trusted-types-for Element innerHTML`, an unlisted policy as `trusted-types <name>`, ADR-0239).

### DiscordPrecheckUnauthorizedSpike / DiscordPrecheckDisabledOnProd

The Discord precheck is answering 401 at an elevated rate (secret guessing), or 503 with a blank secret (config drift — the SPI then fails open).

### RateLimitRejectionRatioHigh

More than 1% of rate-limit evaluations on one module/bucket are rejected. Check the source and whether the limit needs tuning.

### KeycloakLoginErrorSpike / KeycloakErrorRateHigh / KeycloakEventMetricsAbsent

The *Keycloak errors* panel and `KeycloakErrorRateHigh` read the severity after the timestamp and optional trace fields. To investigate a login event such as `IDENTITY_PROVIDER_LOGIN_ERROR` at another severity, search `{app="keycloak"} |= "IDENTITY_PROVIDER_LOGIN_ERROR"` in Loki.

Failed logins jumped, Keycloak is logging ERRORs (check the fail-open Discord SPI path first), or the event counter is missing while Keycloak serves token traffic (check `KC_METRICS_ENABLED=true` in `basetool.env` — the generated template defaults it to off). For the spike, `sum by (error) (rate(keycloak_user_events_total{event=~"login\|identity_provider_login", error!=""}[5m]))` names the cause: `invalid_user_credentials` points at password guessing, `cookie_not_found` at abandoned Discord logins (REQ-SEC-071), `identity_provider_error` with `invalidRequestMessage` in the log at incomplete Discord login links ([setup guide §5b](../docs/keycloak/DISCORD_KEYCLOAK_SETUP.md)). Keycloak has no `*_error` event names; a failure carries the base event name and a non-empty `error` label.

### KeycloakBackendTruststoreUnreadable

A Keycloak start could not load the truststore of the Discord account-existence precheck (`{app="keycloak"} \|= "Failed to load the backend truststore"`), so the precheck fails open and colliding first logins land PENDING (REQ-SEC-022). The line is written once per start, so the alert holds for 30 minutes. Check that `keycloak.container` mounts `/etc/basetool/secrets/tls/truststore.p12` at `/run/secrets/internal-truststore.p12` and that the file exists and opens with `INTERNAL_TLS_TRUSTSTORE_PASSWORD` (else `SERVER_SSL_KEY_STORE_PASSWORD`), then restart keycloak — a full-app restart. The wording is pinned in `scripts/check-loki-rule-signatures.py`: a change to the SPI's log message owes the recorded line there.

### KeycloakAccountExistenceProbeFailing

A Discord first login could not complete the account-existence precheck (`{app="keycloak"} \|= "Account-existence probe could not reach the backend"`), so it went through unchecked (REQ-SEC-022); fires for an hour. The line names the cause: `SSLHandshakeException` / `PKIX path building failed` means the truststore loaded but does not trust the backend's leaf — compare `/etc/basetool/secrets/tls/truststore.p12` with the CA that signed `backend.p12`; a timeout or refused connection during a backend restart is transient. Wording pinned in `scripts/check-loki-rule-signatures.py`.

### InternalClientCertificateRefused

A backend, frontend or ingest port ended a mutual-TLS handshake because the client leaf, issued by
the internal CA, names a service that port does not admit (`|= "Refused an internal client
certificate"`, REQ-SEC-093, ADR-0439). The line names the refused service. Read it with
`{app="<app>"} |= "Refused an internal client certificate"`, then:

1. Compare the named service with the port's allow-list (`ApiPort` and `ManagementPort` in the
   application's `InternalClientAllowListConfig`) and with the caller you expected on that port.
2. If a legitimate caller presents the wrong leaf, its unit mounts the wrong file: check the
   caller's `Volume=` lines and the file's subject alternative names with
   `openssl x509 -in /etc/basetool/secrets/tls/<leaf>.crt -noout -ext subjectAltName`.
3. If nothing explains the caller, treat the leaf's key as compromised: find the source in the edge
   or application access logs, and re-mint every leaf and the CA on the workstation
   ([rotation](../docs/deployment.md#internal-keystore-and-certificate-rotation)).

### JvmStartupCacheRejected

A backend, frontend or ingest JVM refused the AOT cache baked into its image and started without it (`{app=~"(backend\|frontend\|ingest)-stdout"} \|~ "Unable to use AOT cache"`). The service is up, only slower to start. The usual cause is a `-XX:UseCompactObjectHeaders` in `JAVA_TOOL_OPTIONS` / `BASETOOL_EXTRA_JAVA_OPTS` that differs from the image's (ADR-0180 rollback lever); expected while that lever is pulled on purpose, otherwise align the flag or rebuild the image (REQ-OPS-030, ADR-0209).

## Host security and public edge

### SshPasswordLoginOnKeyOnlyHost

**CRITICAL — possible compromise.** Treat as an intrusion: review auth logs, lock the account, rotate keys.

### SshFailedAuthSpike

Failed SSH auth surge, rejected keys (`authenticating user … [preauth]`) included. Check source IPs on the *SSH / host auth* dashboard; its fail2ban panels show whether the jail banned them.

### SshRootLoginAccepted

A successful **root** SSH login. Once root is locked (REQ-OPS-052) sshd refuses root, so this means the access policy was changed or bypassed — treat it as compromise (review auth logs and `ausearch -k sshd-config`, rotate keys). Before the lock it is the operator's own session.

### SudoAuthFailure

A `sudo` failure on the host: a wrong admin password, an account without a grant, or a command outside the deploy bridge. A mistyped password of your own lands here too; anything else — investigate the source and session.

### AuditdSshTamper

An auditd watch hit inside `/etc/ssh/sshd_config(.d)` or `/root/.ssh`. Confirm the acting `auid`/`comm` was you. The watches are directory-wide, so a `known_hosts` append by an outbound `ssh` lands here too — attribute it (`ausearch -k sshd-authkeys`) before treating it as tampering.

### EdgeServerErrorSpike / EdgeRateLimitSpike

Read `{app="edge"}` in Loki: upstream health and recent deploys for 5xx, source addresses for 429. If every line carries the same local address, the edge no longer sees the real client address — it must run in the host network namespace behind the kernel redirect, not published through a port forwarder (`check-conformance.py --only edge-host-network`, ADR-0439) — and the rate limiter sees one client. `EdgeRateLimitSpike` does not count 429s on the public catalogue route (`/catalog/v1/public/`): its anonymous clients are expected to reach that route's limits.

### EdgeActuatorDenyBroken

**CRITICAL.** A public app host no longer answers 404 on `/actuator/*`. The deny is `location /actuator { return 404; }` in `docker/edge/conf.d/*.conf.template`; check what the last release changed there and whether the running edge carries it.

### EdgeClientProtocolRefused

**CRITICAL.** One of the protocol paths clients rely on fails while plain HTTPS still works: `blackbox-edge-h2` (HTTP/2 over TLS 1.3 plus `Alt-Svc: h3=":443"`) or `blackbox-edge-h1-tls12` (HTTP/1.1 over TLS 1.2, for external clients that cannot negotiate more). Read the probe with `debug=true` from inside the blackbox container, then the running edge's `include/ssl.conf` and `include/vhost-listen.conf`; a missing Alt-Svc on one vhost is a `location` with its own `add_header`, which drops the inherited ones. HTTP/3 itself is tested daily from outside by `edge-deny-probe.yml`.

### EdgeLegacyTlsAccepted

**CRITICAL.** A client limited to TLS 1.0/1.1 completed a handshake on 443. `ssl_protocols` of the running edge drifted, or something other than the edge holds 8443 (`sudo ss -tlnp 'sport = :8443'`, [`EdgeRedirectTargetForeign`](#edgeredirecttargetforeign)). Restore the release's edge configuration.

### EdgePostQuantumKeyExchangeAbsent

For 30 minutes no edge access line ended with a hybrid post-quantum group (`X25519MLKEM768`) while TLS requests ended with classical ones (REQ-SEC-093). The blackbox probes offer the hybrid group on every request, so the edge has stopped offering it. From a client with OpenSSL 3.5 or newer, `openssl s_client -connect <host>:443 -servername <host> -groups X25519MLKEM768 -brief` must print `Negotiated TLS1.3 group: X25519MLKEM768`. If it fails, look for an `ssl_ecdh_curve` in the running edge (`nginx -T`) and at the OpenSSL version of the edge image (`nginx -V`), and restore the release's edge. If it succeeds, the alert reads the wrong field or the probes changed: `$ssl_curve` must be the last field of `krt_no_query` in `docker/edge/nginx.conf`, and a blackbox exporter whose Go TLS stack no longer offers the group turns every probe classical. The *Edge* dashboard shows the clients' groups.

### EdgeForceSslRedirectBroken

Port 80 of a public vhost stopped redirecting to HTTPS. Check the edge's port-8080 server block (`docker/edge/conf.d/05-default.conf`) and the kernel redirect of 80 to 8080 ([`EdgeFirewallNotLoaded`](#edgefirewallnotloaded)).

### EdgeHstsHeaderMissing

The first response lost its `Strict-Transport-Security` header. Check the app security config and the edge for a header-stripping change.

### EdgeMembersOnlyRedirectBroken

**CRITICAL.** `/missions`, `/operations` or `/orders` stopped redirecting an anonymous browser navigation to the login — member data may be public. Check the edge cache/`location` rules and the frontend's security chain.

### EdgePublicSurfaceNot200

A page that must stay public no longer answers 200 (REQ-SEC-052).

### KeycloakLoginNoticeBroken

The page a denied Discord login lands on no longer answers 403 with the membership text (REQ-SEC-016, ADR-0030 amendment 1). Open the probed URL: a 404 means Keycloak started without the `basetool-notice` resource, so check that the running provider JAR is the release's (`journalctl CONTAINER_NAME=keycloak | grep basetool-notice`); a 403 that shows `discordMembershipDenied` instead of the text means the deployed `krt-theme` lacks the message.

### AcmeRenewalFailing

Every pass of the `acme` unit in the last 26h failed, at least two of them (its `acme: run/renew failed` line); the next pass that logs `acme: run/renew succeeded` clears it. `scripts/check-loki-rule-signatures.py` pins both wordings. Read lego's `ERROR` line in `{app="acme"}`; `no valid A records found` for a name means it must leave `ACME_HOSTS`. The edge keeps serving the old certificate until it expires, and `CertificateExpiringSoon` is the backstop.

## Delivery, backup and monitoring

### DeployRolledBack / DeployFailed

A promoted release did not ship. Read why in Loki: `{app="ops-deploy"} \|~ "rolling back\|SECURITY: cosign\|health check failed\|FATAL"`, then widen to `{app="ops-deploy"}`. **Not** `journalctl -u basetool-deploy.service`: the unit appends its output to `/var/log/basetool/deploy.log`. Determine the cause before re-promoting.

**When `DeployFailed` ends.** `/var/lib/basetool/deploy/deploy-failure.target` names the release whose failure is reported: its digests in the order backend, frontend, ingest, config, provider JAR, Keycloak, then `release` or `installation` (an `--install-only`). An empty digest was not resolvable.

- A failure of the deployed release (the digests are those of `last-deployed.digests` beside it) ends with the next tick that finds the release in place, or with a completed `deploy.sh --reapply`.
- A failed `--install-only` ends with a completed `deploy.sh --reapply`.
- A failure of any other release ends only when a release ships (REQ-OPS-003). When that release is **withdrawn**, so that `:stable` names the deployed one again, nothing ships and the report stays until the next release does. A report without the file, from a `deploy.sh` that did not write it yet, stays in the same way.

**Ending the report of a withdrawn release by hand.** A host write, on production only with the owner's yes ([`production-host-access.md`](../docs/agents/production-host-access.md)):

1. Confirm that the release is withdrawn: the newest tick in `{app="ops-deploy"}` says `no change — already at target digests`. With any other line the release is not withdrawn or the stack is not in place, and the next failing tick would report it again.
2. Compare the two files. The first one is absent when an older `deploy.sh` reported the failure:

   ```bash
   cd / && sudo -u deploy cat /var/lib/basetool/deploy/deploy-failure.target /var/lib/basetool/deploy/last-deployed.digests
   ```
3. Set the failure's time to 0 and remove its target, under the deploy lock so that no run writes at the same moment:

   ```bash
   cd / && sudo -u deploy flock /run/lock/basetool-deploy.lock sh -c '
     sed -i "s/^basetool_deploy_last_failure_timestamp .*/basetool_deploy_last_failure_timestamp 0/" /var/lib/basetool/textfile/deploy.prom \
       && rm -f /var/lib/basetool/deploy/deploy-failure.target'
   grep '^basetool_deploy_last_failure_timestamp' /var/lib/basetool/textfile/deploy.prom   # 0
   ```

The alert resolves with the next scrape and evaluation, later runs keep the 0, and a new failure is reported as usual. To undo it, put the old value back.

### DeployHealthRestartFailing

The deployed release could not be restored: a container runs the target image but is unhealthy and the targeted restart will not stick, or (since 2026-09-25) a re-apply of the deployed release — a drift re-apply after a missing container or a wrong image, or (since 2026-09-26) an operator's `deploy.sh --reapply` — did not bring it up; it is retried after 300 s, doubling to 1 h. A runtime fault, deliberately not a rollback: the rollback anchors still name the release before it. `{app="ops-deploy"} \|~ "health drift\|re-appl\|did not come up"` names the service(s).

### DeployHeartbeatStale

No tick has found the stack at target and healthy for over an hour (or the heartbeat was never written): the deployer stopped, is stuck on its lock, aborts before writing, or is deliberately skipping. `systemctl list-timers basetool-deploy.timer`, `systemctl status basetool-deploy.service`, then `{app="ops-deploy"}` for the last tick. A gated stateful-infra change and a post-rollback backoff also stop it — `DeployConfigBlocked` / `DeployRolledBack` name those. So does a release installed with `deploy.sh --install-only` and not applied since (REQ-OPS-075): finish the restore, then `deploy.sh --reapply`, or give it up ([`docs/deployment.md`](../docs/deployment.md#troubleshooting), the row of `--install-only has run on this host`).

### DeployConfigBlocked

A deploy was blocked on a stateful-infra guard. `{app="ops-deploy"} \|~ "CARVE-OUT"` names the image pin or the Keycloak line that tripped it, with the old and the new value. Run the documented stateful-infra upgrade ([`docs/deployment.md`](../docs/deployment.md) → *Stateful-infra upgrades*; the move onto the project's Keycloak image is *Moving Keycloak onto the project's image*), then re-run `deploy.sh --force`.

### GhcrPullTokenExpired / GhcrPullTokenExpiring

The GHCR pull token's recorded expiry has passed or is <14d away; a lapsed token stops every deploy at the registry login. Rotate it and update the `.expiry` sidecar ([`docs/deployment.md`](../docs/deployment.md)). The account name in `{app="ops-deploy"} \|~ "logging in to"` is masked (REQ-OBS-004).

### BackupStaleOrMissing

No successful backup for 26h, or the metric is absent. `{app="ops-backup"} \|~ "FATAL\|WARN"` carries the abort reason; an empty stream means the unit never fired (`systemctl list-timers basetool-backup.timer`). See [`docs/backup.md`](../docs/backup.md). When the log names the store (`401`, a certificate error, a timeout), see *The store refuses or does not answer* there.

### BackupRetentionNotApplied

The store still holds monthly repositories it should have deleted. The host cannot delete them; the clean-up runs on the store (`backup-store-expire.sh`). Check its timer and log there — it deletes nothing while no database snapshot from the last 48 hours has arrived. See [`docs/backup.md`](../docs/backup.md) → *Expired months stay at the store*.

### RestoreDrillStaleOrMissing / RestoreDrillArtifactNotRestorable

No successful drill for 8 days (one weekly drill missed; 35 days until 2026-09-22), or one artifact did not restore. `{app="ops-restore-drill"} \|~ "FATAL\|WARN"`, filtered on the artifact from the alert label. A non-restorable artifact means backups are unverified — fix before relying on them. See the [monitoring restore drill](README.md#restore-drill-the-monitoring-artifacts).

### HostScriptDrift

A script the role installs under `/opt/basetool/scripts` is not the deployed release's (`differs`) or is absent (`missing`); the `file` label names it. `{app="ops-deploy"} \|~ "host scripts:"` lists them. Scripts reach a host only through the role: run it from the release's tag with `--tags deploy,scripts` ([`docs/deployment.md`](../docs/deployment.md) → *Before a promotion: the host scripts*). A stale `deploy.sh`, `lib/` or `render-env-d.py` also makes the next release be refused (`HOST SCRIPTS:`, `DeployFailed`). During a restore ([`docs/backup.md`](../docs/backup.md)), before `install-only.hold` exists too, leave the scripts alone: those of an older release know no hold.

### PrometheusTsdbApproachingCap

Prometheus TSDB nearing the 40GB / 180d cap. Verify retention and disk; investigate label cardinality if growth is abnormal.

### AlertmanagerNotificationsFailing

Check its log (`{app="mon-alertmanager"}`) and the receiver config. E-mail is the only alert channel, so when SMTP is what is broken this alert cannot reach you either; it then shows only in Grafana and in the Alertmanager UI, while the `Watchdog` heartbeat still proves the plane itself is alive.

### PrometheusConfigReloadFailed / AlertmanagerConfigReloadFailed / AlloyConfigReloadFailed / BlackboxConfigReloadFailed

A config load failed and the component runs the last-good config. Run the matching lint ([local validation](README.md#local-validation)) and re-deploy. **`alloy validate` exits 0 even when it fails** (1.19.2, measured 2026-09-20) — read its output, not `$?`.

### AlertmanagerConfigNotRendered

The running `alertmanager.yml` was not rendered from the template the deployed release carries, or the render was never stamped: `basetool_alertmanager_template_info` (written by `deploy.sh`) and `basetool_alertmanager_config_rendered_info` (written by the render recipe) name different hashes, or the second is missing. Routing, grouping and repeat intervals from git are not live. Re-render per [the Alertmanager render procedure](README.md#re-rendering-the-alertmanager-config); the recipe's last step writes the stamp.

### PrometheusConfigStale

The on-disk Prometheus config is newer than the last successful load, and `deploy.sh`'s self-heal is not converging. Check that `basetool-deploy.timer` runs and `BASETOOL_MONITORING_ENABLED=true`, then `${SYSTEMCTL} restart prometheus.service`.

### MonitoringReconcileDisabled

The monitoring units run but `BASETOOL_MONITORING_ENABLED` is not `true`, so config changes never reach them and `PrometheusConfigStale` cannot catch it. Set `BASETOOL_MONITORING_ENABLED=true` in `/etc/basetool/basetool.env` — `deploy.sh` reads that one key from it — or in an `Environment=` drop-in on `basetool-deploy.service`, which wins. To retire monitoring on a host instead, stop and disable the ten units so the gauge stops being written.

### PrometheusNotificationsDropped / LokiRulerNotificationsFailing

Check the Prometheus/Loki-ruler → Alertmanager link.

### NodeTextfileScrapeError

node_exporter could not parse a `.prom` file in `/var/lib/basetool/textfile` — an ops-automation, container or certificate metric may be stale.

### AlloyComponentUnhealthy

An Alloy component is unhealthy. `journalctl -u alloy.service --since -1h`; the component graph is on Alloy's UI at `:12345` (host-local only).

### TempoReceiverSilent / AlloyOtlpReceiverSilent

The apps report tracing on (`basetool_tracing_enabled=1`) and spans are not arriving. **Both** firing: the spans never reached the collector — on this host the usual cause is an app unit missing `AddHost=alloy:host-gateway` (the drop happens inside the app's OTLP exporter, which logs nothing). **Only `TempoReceiverSilent`**: Alloy accepts spans and cannot forward them — check `BASETOOL_ALLOY_TEMPO_ENDPOINT` in `/etc/sysconfig/alloy` and Tempo's loopback publish.

### TempoSpansRefused / TempoWritePathFailing

Right after a Tempo restart with no `ContainerOomKilled` / `HostDisk*` it is the ungraceful-shutdown WAL transient and heals itself; otherwise read `{app="mon-tempo"}`, the container's memory on `02` and disk space on `/var/lib/basetool`.

### TempoGeneratorRemoteWriteFailing

Tempo's metrics generator cannot remote-write service-graph samples to Prometheus for 10 minutes, so the service map goes stale. In order: the `grafana` web-auth credential Tempo sends matches the bcrypt hash in `/etc/basetool/monitoring/secrets/prometheus-web.yml`; both units were restarted after that file last changed (`${SYSTEMCTL} restart prometheus.service tempo.service` — a stale loaded hash gives `401` despite a correct password); Prometheus's remote-write receiver is on.

### LokiIngestSilent / LogStreamSilent / LokiWriteFailing / LokiDiscardingLines

Log shipping is broken or a tailed file is dead. `LogStreamSilent`'s `stream` label names the tail: `keycloak` (highest impact — the only signal for the fail-open Discord SPI gate), `backend` / `frontend` / `ingest`, `host-auth`, `host-auditd`, `host-fail2ban`, `ops-deploy`. It fires on absence of that path's `loki_source_file_file_bytes_total`, which Alloy keeps for as long as the tailer runs whether or not lines arrive, i.e. the file is not tailed at all; a quiet file does not fire it. Read the cause from Alloy first: `journalctl -u alloy.service --since -6h \| grep "final error sending batch"`, then check the drop-in binds (`systemctl cat alloy.service`), the file's group (`adm`) and `runuser -u alloy -- test -r <file>`. **`LokiIngestSilent` does not see partial silence**: if the *container* streams (`<svc>-stdout`, `edge`, `mon-*`) vanish while the file tails keep flowing, check that the journal is persistent (`ls /var/log/journal`) — the cutover-day failure. A persistent `LokiWriteFailing` with `reason="ingester_error"` naming one near-idle container is an entry older than Loki's 168h window; `stage.drop older_than = "167h"` in `container_mask` guards it — do **not** raise Loki's reject window.

### Watchdog

The dead-man's switch — it **always** fires and routes only to the external healthchecks.io heartbeat. If healthchecks.io goes red, the monitoring stack or the host is down.

### CiPolicyDrift / CiPolicyEvidenceMissing / CiPolicyEvidenceStale

The repository owner follows [policy monitoring](../docs/ci-policy-monitor.md#alerts-and-recovery).
Pause affected publication on unexplained drift. Restore complete fresh evidence and confirm
the resolved notification before clearing the incident.

### CiVerificationFailed / CiVerificationMissing / CiVerificationStale

The repository owner follows [supply chain verification](../docs/ci-verification.md#response).
Pause the affected publication, separate missing evidence from rejected subjects and require
a complete new result before clearing the incident.
