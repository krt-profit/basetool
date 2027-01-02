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
  [`docs/deployment.md`](../docs/deployment.md#superseded-image-names)). Three collector timers write into node_exporter's textfile directory
  `/var/lib/basetool/textfile`: `basetool-container-metrics.timer` (every 30 s,
  [`scripts/cgroup-container-metrics.py`](../scripts/cgroup-container-metrics.py) — the replacement
  for cAdvisor), `basetool-cert-expiry.timer` (daily 03:40,
  [`scripts/cert-expiry-metrics.py`](../scripts/cert-expiry-metrics.py)) and
  `basetool-edge-firewall-metrics.timer` (every 60 s,
  [`scripts/edge-firewall-metrics.py`](../scripts/edge-firewall-metrics.py) — the kernel redirect of
  80/443 to the edge, the edge's egress limit and who holds the redirected ports, ADR-0439). `deploy.sh`, `backup.sh`,
  `restore-drill.sh` and `container-cleanup.sh` write their own textfile metrics there too; `deploy.sh` also writes `host-scripts.prom` (`basetool_host_scripts_drift`, REQ-OPS-045).

**How the two halves reach each other.** Container-to-host: Prometheus reaches the three host
services through `AddHost=node-exporter|alloy|podman-exporter:host-gateway`, and the backend,
frontend, ingest and Keycloak units reach Alloy's OTLP receiver through `AddHost=alloy:host-gateway`
(`PODMAN_HOST_ALIASES` in the generator). Host-to-container: rootless networks live in a user
namespace the host has no route into, so Loki (`127.0.0.1:3100`) and Tempo's OTLP port
(`127.0.0.1:4327`) are published on loopback for the host-native Alloy (`PODMAN_LOOPBACK_PUBLISH`,
`BASETOOL_ALLOY_LOKI_ENDPOINT` / `BASETOOL_ALLOY_TEMPO_ENDPOINT` in `/etc/sysconfig/alloy`). The host services
bind all interfaces and are kept off the internet by the default-deny `firewalld` zone. Every one of
these connections, in both directions and on every container network, is mutual TLS 1.3 against the
internal CA (REQ-SEC-093, ADR-0439): each process holds its own leaf from `/etc/basetool/secrets/tls`
at `/etc/tls`, and a client names the server it expects (`server_name loki` on the loopback
publish). Prometheus, Alertmanager and the exporter-toolkit exporters (blackbox, both PostgreSQL
exporters, node_exporter, the podman exporter) admit only the client leaves their
`client_allowed_sans` lists; Loki, Tempo, Alloy and redis_exporter can only check the CA, and network
segmentation narrows who reaches them. Grafana, which the edge reaches, takes no client certificate
(ADR-0439).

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
| Alloy | host service (`alloy.service`, rpm.grafana.com) | `27-observability.yml` + `alloy.service.d/10-log-sources.conf`, `15-tls.conf` (its leaf at `/etc/tls`), `20-resources.conf` (512M, `GOMEMLIMIT=360MiB`) |
| node_exporter | host service (`prometheus-node-exporter.service`, EPEL) | `27-observability.yml` (`basetool_host_node_exporter_flags`) + `prometheus-node-exporter.service.d/20-resources.conf` (64M, `GOMEMLIMIT=48MiB`) |
| prometheus-podman-exporter | user unit of `basetool` (EPEL) | `27-observability.yml` |
| container metrics collector | `basetool-container-metrics.timer` (root, read-only) | `scripts/cgroup-container-metrics.py` — the container cgroups plus the two host services above |
| certificate expiry collector | `basetool-cert-expiry.timer` (root, read-only) | `scripts/cert-expiry-metrics.py` |
| edge firewall collector | `basetool-edge-firewall-metrics.timer` (root, `CAP_NET_ADMIN` alone, to list the nftables table) | `scripts/edge-firewall-metrics.py` |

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

### Alloy RPM check

Before upgrading Alloy or rebuilding a host, check the
[current hold](../docs/dependency-pins.md#held-behind-upstream).
Use a disposable EL10 environment matching the host architecture with `systemd-journal-remote`
and the verified candidate RPM. Run `bash scripts/check-alloy-journal.sh /usr/bin/alloy`
in an isolated network namespace with loopback available. No host journal or credentials
are needed. The test writes a temporary compressed journal, reads it through
`loki.source.journal` and checks the full message at a local echo sink. A crash or
missing message blocks rollout even when container configuration validation passes.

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
- **`prometheus/tests/*_test.yml`** — `promtool test rules` unit tests for the rules above, held
  to a CI cost budget (see *What a rule test costs* below).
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
- **The mutual-TLS 1.3 web configurations** (REQ-SEC-093): `prometheus/web-tls.yml` (the TLS half
  of the secret `prometheus-web.yml`; admits the leaves of Prometheus, Grafana and Tempo),
  `alertmanager/web.yml` (Prometheus, Loki and Alertmanager's own healthcheck), `tls/web-scraped.yml`
  (every container exporter; Prometheus alone), and the client files `prometheus/promtool-http.yml`
  and `alertmanager/amtool-http.yml`, which the in-container queries and healthchecks use. The host
  exporters get theirs from the role's `exporter-web.yml.j2`. `scripts/check-monitoring-tls.py`
  (CI: repo-lint) fails a listener without client verification, a client without its leaf, or
  anything below TLS 1.3.
- **`grafana/provisioning/{datasources,dashboards}`** + **`grafana/dashboards/*.json`** — 17
  dashboards, provisioned **read-only** (see the sandbox-export workflow below). `15-exchange.json`
  („Exchange") is the per-client view of the third-party exchange, with a `client_id` variable
  that filters its metrics and its gateway log panel, a row „Hangar" for the hangar reads (see
  *Dashboard 15: the Hangar row* below) and a row „Public catalogue" for the anonymous catalogue
  route, which that variable does not filter; the operations dashboard keeps its cross-client
  exchange panels. `12-p4k-catalogue.json` („P4K catalogue") shows whether a P4K
  import is due, the last APPLY run, the stamped rows, the open review cases, the items an admin hid
  as not obtainable (REQ-P4K-048), the open storage-place proposals (panel 28, REQ-P4K-086), the
  refused uploads (REQ-OBS-022) and, in its row „Loaner", the
  loaner and concept-ship panels (see *Dashboard 12: the Loaner row* below). `16-trade-routes.json`
  („Trade routes") shows the route tool's data jobs, route jobs, refusals, data age, stop reports and
  flights (REQ-TRADE-182). `17-starmap.json`
  („Starmap") shows the map objects by kind, the requests, errors and answer times of the map, the
  cache of the star systems, the refused filter requests (REQ-MAP-036), and the measurements by
  outcome, their duration and those over the budget (REQ-OBS-029). `18-loadouts.json`
  („Loadouts") shows the calculator's durations and outcomes, the loadouts by state, the share
  codes, the reports, and the guns and port types the calculator does not expect (REQ-OBS-030).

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
| `tls/**` | automatically | `deploy.sh` restarts every monitoring unit that mounts a file of it |
| `alertmanager/{web,amtool-http}.yml` | automatically | `deploy.sh` restarts `alertmanager.service` on any change under `alertmanager/` |
| `grafana/dashboards/**` | automatically | Grafana file-provisioning |
| `loki/rules/**` | automatically | the Loki ruler polls its rule directory |
| a unit definition (image, limit, env) | automatically | `deploy.sh` installs changed units, renders `env.d`, restarts what changed |
| `alertmanager/alertmanager.yml.tmpl` | **never on its own** | re-render by hand, then restart `alertmanager.service`; `AlertmanagerConfigNotRendered` fires until the render is stamped |
| `prometheus/web-tls.yml` | **never on its own** | re-assemble the secret `prometheus-web.yml` (*Rebuilding*, step 1); `check-conformance.py --sudo --only prometheus-web-tls` fails until it is |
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

Find the firing alert in the [alert catalogue](alerts.md). Each name links to the rule with the full description sent by Alertmanager. The recovery column links to [incident response notes](incident-response.md) where an operator needs additional commands, exclusions or local context. Check the matching Grafana dashboard before acting. Alert e-mails never contain user data. `${SYSTEMCTL}` is the service user's `systemctl --user`.

Edit the Prometheus or Loki rule's `annotations.summary` to change what the catalogue says. Run `python scripts/monitoring-alert-catalog.py --write` from the repository root with [PyYAML](../.github/requirements/pyyaml.txt) installed. A recovery note is optional. Give it a level-three heading with its alert name, or related names separated by ` / `. CI checks the generated catalogue, duplicate names and references to retired rules.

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
| 21 Loaner changes by trigger | `sum by (trigger, change) (increase(basetool_loaner_changes_total[1h]))` | The loaners the reconciler added and removed per hour, by trigger (`ship_write`, `import`, `exchange`, `exchange_undo`, `exchange_bulk_undo`, `concept_mark`, `revision`, `mapping`, `override`, `pair_override`, `erasure`, `ship_type_merge`, `account_merge`, `patch_change`, `repair`; REQ-HANGAR-036, REQ-HANGAR-041, REQ-PATCH-015); a rollback counts as `revision`. A spike of catalogue removals above 20 an hour is `LoanerMassRemoval`. |
| 22 Loaner repairs (24h) | `sum by (change) (increase(basetool_loaner_repairs_total[24h]))` | The loaners the daily repair run `loaner_reconcile` added and removed within a day. Red from 1, when `LoanerDriftRepaired` fires: any repair is a difference no trigger reconciled (REQ-HANGAR-036). |
| 23 Ship or loaner writes refused (1h) | `sum(increase(basetool_loaner_grants_wait_seconds_count{outcome="refused"}[1h]))`, `sum(increase(basetool_ship_lock_refusals_total[1h]))` | Writes refused with `HANGAR_LOANERS_BUSY` within an hour, because another change held the loaner locks or a ship past the 1.5 s bound. Orange from 1, red from 6; `LoanerWritesRefused` fires above 5 of both together within 15 minutes (REQ-HANGAR-036). |
| 24 P4K loaner settlements (24h) | `sum by (source, outcome) (increase(basetool_p4k_loaner_settlements_total[24h]))` | The settlements of what a P4K APPLY left for after its commit: `apply` right after the commit, `repair` by the daily repair run for a failed or lost one; a `failed` or a `repair` series above 0 is `P4kLoanerSettlementMissed` (REQ-HANGAR-036, REQ-P4K-081). |
| 25 Longest P4K APPLY (30d) | `max(max_over_time(basetool_p4k_apply_duration_seconds_max{outcome="succeeded"}[30d]))` | The longest committed APPLY transaction of 30 days. Members' writes do not wait for it, since the APPLY takes no loaner-grants lock unless it merges ship-type twins (REQ-OBS-022). |
| 26 Members' loaner lock wait | p95 of `basetool_loaner_grants_wait_seconds_bucket` and max of `basetool_loaner_grants_wait_seconds_max`, over 5 minutes | How long the members' writes waited for the loaner locks; near zero while no catalogue trigger and no patch change runs, and 1.5 s only for a refused write (REQ-HANGAR-036). |

## Dashboard 15: the Hangar row

The row „Hangar" of `15-exchange.json` watches the hangar reads of connected applications
(REQ-XCH-017, REQ-OBS-011). Its panel carries no alert: refusals stay with
`basetool_exchange_gate_refused_total`.

| Panel | Query | Reads as |
| --- | --- | --- |
| 46 Hangar reads/hour per client and route | `basetool_exchange_hangar_reads_total` by `client_id`, `route` | Snapshot and feed pages of the member's ships (`ships`) loaners (`loaners`) and loadouts (`loadouts`), and single resolved loadouts (`loadout_resolved`), the private notes of one loadout (`loadout_notes`), and reads of the loaner matrix (`loaner_matrix`). A step after a concept mark, a P4K GUID arriving or a matrix revision is expected, since the type's ships or the touched loaners of every member come into the feed again; a steady climb of one client is a client re-reading the snapshot instead of following the feed, or reading the matrix more than once per session. |
| 67 Loadout refusals/hour per client and reason | `basetool_exchange_write_refusals_total` by `client_id`, `reason`, resources `loadout` and `loadout_note` | Refused slots and ops of loadout change sets by error code. A steady `SLOT_NOT_OFFERED` or `ITEM_DOES_NOT_FIT` of one client means it judges by an outdated catalogue version; `VERSION_CONFLICT` and `NAME_TAKEN` come with normal use. |
| 68 Loadout status rechecks | `basetool_loadout_status_recheck_oldest_age_seconds`, `basetool_scheduled_job_executions_total{task="loadout_status_recheck"}` | How long the oldest catalogue change waits for its loadouts to be compared once more, and the runs of the job that repeats a failed comparison. Above 30 minutes `LoadoutStatusRecheckWaiting` fires (REQ-LXCH-003). |

## Dashboard 15: the Public catalogue row

The row „Public catalogue" of `15-exchange.json` watches the anonymous public catalogue route
`/catalog/v1/public/` (REQ-CATX-016, REQ-OBS-027). The route is anonymous, so the `client_id`
variable does not filter it, and no metric carries an address.

| Panel | Query | Reads as |
| --- | --- | --- |
| 61 Public catalogue requests/min by outcome | `basetool_ingest_catalog_public_requests_total` by `outcome` | Every answer of the route. `rate_limited` and `quota_exceeded` sustained above 100 an hour are `CataloguePublicCapSustained`, any `busy` is `CataloguePublicBudgetExhausted`, any `unavailable` is `CataloguePublicCapUnavailable`; `disabled` is the switch or the exchange's global switch off. |
| 62 Public catalogue transfers/hour by domain | `basetool_ingest_catalog_public_transfers_total` by `domain` | `200` answers on a domain's entry point; a `304` is free. |
| 63 Public catalogue bytes/hour by domain | `basetool_ingest_catalog_public_bytes_total` by `domain` | Response bytes of the gateway's `200` answers; pages the edge serves from its cache are not counted. |
| 64 Public catalogue route switch | `basetool_ingest_catalog_public_enabled` beside `basetool:catalog_public_route_expected` | The switch against its expectation; on while expected off is `CataloguePublicRouteEnabledUnexpectedly`. |
| 65 Public catalogue edge cache hit ratio | `{app="edge"}` version-page lines, `HIT` over every cache status | The share of version pages the edge served from its page cache in the hour. Repeat reads of a version should mostly be hits; a ratio near zero while pages are read means the cache does not hold them (tmpfs full, edge restarted). |
| 66 Public catalogue page answers/hour by cache status | `{app="edge"}` version-page lines by the cache status field | `HIT`, `MISS`, `EXPIRED`, `STALE` (the gateway was unreachable) and `UPDATING`. |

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

Prometheus publishes no host port, the host has no route into the rootless networks, and Prometheus
admits only mutual TLS 1.3 with the leaf of Prometheus, Grafana or Tempo plus the `grafana` password
(REQ-SEC-093). So ask it from **inside** its own container with `promtool`, whose client
configuration `promtool-http.yml` presents Prometheus's own leaf and reads the password from the
container's mounted secret — neither crosses into the shell. This is what
`scripts/check-conformance.py` does:

```bash
q() {
  ${PODMAN} exec prometheus promtool query instant \
    --http.config.file=/etc/prometheus/promtool-http.yml https://localhost:9090 "$1"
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
- Prometheus publishes no host port, entering the rootless network as `greluc` needs sudo, and
  Prometheus demands a client leaf of the internal CA (see above), so a Prometheus user is not
  reachable from a workstation anyway.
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
Invoke-RestMethod -Headers ${ Authorization = "Bearer $token" } `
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
| `/etc/basetool/monitoring/secrets` and `/var/lib/basetool/monitoring` (owned by `basetool`), `/var/lib/basetool/textfile` (owned by `deploy`, 0755) | role, `30-directories.yml` |
| the per-service data dirs with **translated** owners — `data/{prometheus,alertmanager}` → 65534, `data/grafana` → 472, `data/{loki,tempo}` → 10001 | role, `basetool_host_container_owners` |
| node_exporter, alloy (+ its log-source drop-in and `/etc/sysconfig/alloy`), the podman exporter, the three collector timers, the persistent journal, `psi=1`, rsyslog/auditd `adm` readability | role, `27-observability.yml` |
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
  { cat /opt/basetool/monitoring/prometheus/web-tls.yml
    printf 'basic_auth_users:\n  grafana: %s\n' "${BCRYPT}"; } > prometheus-web.yml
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

- **`prometheus-web.yml` is the release's TLS half followed by the user.** Its first part is
  `monitoring/prometheus/web-tls.yml` of the running release — mutual TLS 1.3, admitting the leaves
  of Prometheus, Grafana and Tempo — and `basic_auth_users` follows (REQ-SEC-093). A restored file,
  a file from a release before REQ-SEC-093, or one older than the release's `web-tls.yml` gets the
  current half in front of its existing user; `check-conformance.py --sudo --only prometheus-web-tls`
  says when it is due. Prometheus checks the result with its own leaf before it goes live:

  ```bash
  cd /etc/basetool/monitoring/secrets
  { cat /opt/basetool/monitoring/prometheus/web-tls.yml
    sed -n '/^basic_auth_users:/,$p' prometheus-web.yml; } > prometheus-web.yml.new
  grep -c '^basic_auth_users:' prometheus-web.yml.new          # expect 1
  chown "$(own 65534):$(own 65534)" prometheus-web.yml.new
  chmod 600 prometheus-web.yml.new && restorecon -F prometheus-web.yml.new
  ${PODMAN} run --rm --network none --entrypoint promtool \
    -v /etc/basetool/monitoring/secrets/prometheus-web.yml.new:/etc/prometheus/web.yml:ro \
    -v /etc/basetool/secrets/tls/prometheus.crt:/etc/tls/tls.crt:ro \
    -v /etc/basetool/secrets/tls/prometheus.key:/etc/tls/tls.key:ro \
    -v /etc/basetool/secrets/tls/ca.crt:/etc/tls/ca.crt:ro \
    "$(sed -n 's/^Image=//p' "/etc/containers/systemd/users/${BASETOOL_UID}/prometheus.container")" \
    check web-config /etc/prometheus/web.yml                   # expect SUCCESS
  mv prometheus-web.yml.new prometheus-web.yml
  ${SYSTEMCTL} restart prometheus.service
  q 'up{job="prometheus"}'                                     # expect 1
  ```

**2. The monitoring leaves.** Every monitoring container and host exporter presents its own leaf
from `/etc/basetool/secrets/tls` and trusts the `ca.crt` beside it (REQ-SEC-093): `prometheus`,
`alertmanager`, `loki`, `tempo`, `grafana`, `blackbox-exporter`, `postgres-exporter`,
`redis-exporter` and `db-monitoring`, and on the host `alloy`, `node-exporter` and
`podman-exporter`. The backup carries the whole directory. A host without a usable backup gets the
material from a workstation mint, never from a mint on the host; the
[table](../docs/deployment.md#internal-tls-per-service-certificates-from-a-private-ca) names each
file's mint option, owner, group and mode. Before the first deploy, check that each leaf is there and
chains to the CA:

```bash
cd /etc/basetool/secrets/tls
for leaf in prometheus alertmanager loki tempo grafana blackbox-exporter postgres-exporter \
    redis-exporter db-monitoring alloy node-exporter podman-exporter; do
  if openssl verify -CAfile ca.crt "${leaf}.crt" >/dev/null 2>&1 && [[ -s "${leaf}.key" ]]; then
    echo "${leaf}: ok"
  else
    echo "${leaf}: MISSING or not issued by ca.crt"
  fi
done
```

During a planned CA rotation, install the trust bundle for the current phase; see
[internal certificate rotation](../docs/deployment.md#internal-keystore-and-certificate-rotation).

**3. The PostgreSQL `monitoring` roles.** The exporters log in as `monitoring` with only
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

**4. Verify.** After the first deploy with `BASETOOL_MONITORING_ENABLED=true`:

```bash
${SYSTEMCTL} is-active prometheus grafana loki tempo alertmanager blackbox-exporter \
  postgres-exporter-backend postgres-exporter-keycloak redis-session-exporter redis-shared-exporter \
  prometheus-podman-exporter
systemctl is-active alloy prometheus-node-exporter basetool-container-metrics.timer basetool-cert-expiry.timer \
  basetool-edge-firewall-metrics.timer
ls /proc/pressure /var/log/journal >/dev/null && echo "psi + persistent journal ok"
q 'basetool_edge_firewall_chain_loaded == 0 or basetool_edge_firewall_redirect_listeners{owner="other"} > 0'   # expect an empty result
q 'up == 0'                                   # expect an empty result
q 'count(basetool:container:present)'         # expect every running container
systemctl start basetool-cert-expiry.service
grep -c '^basetool_certificate_expiry_timestamp_seconds' /var/lib/basetool/textfile/certificates.prom
ls /etc/basetool/secrets/tls/*.crt | wc -l    # the count above must match: one series per certificate file
python3 scripts/check-conformance.py --ssh <host> --sudo   # from a workstation; covers scrape-targets-up, container-metrics, log-streams, prometheus-web-tls, edge-firewall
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

Follow the [internal certificate rotation procedure](../docs/deployment.md#internal-keystore-and-certificate-rotation).
The monitoring leaves rotate with the application leaves: every scrape, push and query hop is
mutual TLS 1.3, so a monitoring service left on a leaf of the old CA is refused once the old trust is
removed. Afterwards check that no target is down (`q 'up == 0'` answers nothing), every
`blackbox-internal-tls*` target has `probe_success == 1`, Grafana's three datasources answer
(Administration → Data sources → *Test*), and `sudo systemctl start basetool-cert-expiry.service`
has re-read the files — the collector otherwise reports the **old** CA's expiry until the next 03:40.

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
| `monitoring_secrets` | `monitoring/secrets.tar.gz` (the monitoring secrets) is readable |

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

Check the [generated alert catalogue](alerts.md) with `python scripts/monitoring-alert-catalog.py --check`. Lint the configs with ephemeral containers before committing (from the repo root, on a Docker
workstation). CI runs the structural gates in `repo-lint.yml`:

```bash
# All four configuration files at once -- Prometheus (+ the rule files it loads), Alertmanager
# (rendered with dummy values the way the runbook renders it), Alloy (fmt, validate gated on EMPTY
# OUTPUT, and journald-shaped lines through the container pipeline, which must lose the journal's
# trailing newline) and Loki -- in the digest-pinned images docker-compose.monitoring.yml names. This is
# the CI gate (repo-lint, since 2026-09-22); the .test.sh breaks each file once and must see it fail.
scripts/check-monitoring-configs.sh
scripts/check-monitoring-configs.test.sh

# Prometheus scrape config by hand. The --entrypoint is required: the image's entrypoint is
# /bin/prometheus, so passing `promtool` as the first argument fails with "unexpected promtool".
# Mount where the unit mounts: `rule_files: /etc/prometheus/alerts/*.yml` is an absolute glob, and
# with the directory elsewhere it matches nothing and promtool silently checks no rule file at all.
docker run --rm --entrypoint promtool \
  -v "$PWD/monitoring/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro" \
  -v "$PWD/monitoring/prometheus/alerts:/etc/prometheus/alerts:ro" prom/prometheus:v3.17.0 \
  check config /etc/prometheus/prometheus.yml
# Rule syntax and every alert-rule unit test use the compose image's exact digest.
./gradlew testPrometheusRules
# What the unit tests cost: the rule evaluations promtool runs, against the CI budget.
python3 scripts/check-promtool-test-cost.py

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
  prom/blackbox-exporter:v0.30.0 --config.file=/etc/blackbox/blackbox.yml
docker logs bb-lint 2>&1 | grep -E "Loaded config file|level=ERROR"
for m in dns_apex_a dns_apex_aaaa dns_api_absent dns_api_absent_aaaa; do
  echo "$m: $(curl -s "http://localhost:19115/probe?module=$m&target=1.1.1.1" \
    | awk '/^probe_success /{print $2}')"   # expect 1; add &debug=true to see the failing RR
done
docker rm -f bb-lint

# Alloy — format check + validate. `validate` exits 0 even on failure: read its output.
docker run --rm -v "$PWD/monitoring/alloy:/cfg" grafana/alloy:v1.22.1 \
  fmt --test /cfg/config.alloy
docker run --rm -v "$PWD/monitoring/alloy:/cfg" grafana/alloy:v1.22.1 \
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

### What a rule test costs

promtool evaluates every rule a test file's `rule_files` load once per `evaluation_interval`, from
the start of each test group up to its latest `eval_time`. A group that runs to 170 hours at the
default `1m` evaluates `business.yml` 10,201 times. `scripts/check-promtool-test-cost.py` sums these
rule evaluations over all files and fails `Container checks` above its budget, listing the costliest
files (REQ-OPS-069, ADR-0434).

A long test gets cheaper with a coarser `evaluation_interval`, and its result stays exact, within the
limits below, when:

- the interval divides every `eval_time` in the file and the `for:` and `keep_firing_for:` of each
  alert the file tests, which the cost check verifies;
- the tested alert reads no recorded series (`basetool:*`), which the coarser grid would record
  more sparsely, unless the recording rule stands before the alert in the same rule group;
- every test group sets its own input `interval:`, which otherwise follows `evaluation_interval` and
  would thin out the input series.

The surge tests, for example, evaluate at `5m` or `15m`, the length of their alerts' `for:`.

Exact holds in one direction, and only for an alert without `keep_firing_for:`: what is silent on
the coarse grid is silent on the fine one. An alert that fires on the coarse grid need not fire on
the fine one, because a gap between two grid points that resets `for:` is not seen. A silent check
pins `for:` only to within one grid step, so a check that is there to hold `for:` in place needs a
step well below it. A file on a coarser grid than one minute, above all one whose alert has a
`keep_firing_for:`, also has to pass at `30s`, production's interval; run it once with that value.

A grid finer than a group's input `interval:` also evaluates between two input samples. There an
instant selector (a gauge, `up`, a timestamp) finds no sample once the samples lie more than 5
minutes apart, Prometheus' lookback, and the alert drops out of that evaluation. Such a group takes
inputs at most `5m` apart. The audit-domain silence, loaner-matrix and never-succeeded-sentinel
tests evaluate at `15m` or `10m`, and their groups whose alert reads an instant selector take inputs
every `5m`.

Three more ways to keep a test short without losing a case:

- a group that only waits for an age (`time() - <gauge> > 8d`) starts shortly before the check:
  `start_timestamp` sets the group's clock in seconds, and every `eval_time` counts from there. An
  alert with a range such as `increase(...[7d])` still needs the whole range as input;
- cases of one alert over the same long timeline share a group, one `client_id` or `domain` per
  case; `exp_alerts` is the exact set that fires, so a silent case fails by its label;
- a long group moves out of a file whose other groups need a fine grid.

## Repository policy

The [policy monitor](../docs/ci-policy-monitor.md) feeds the Ops automation dashboard through
`basetool-ci-metrics.timer` every 30 minutes. Check both availability and observation age before
interpreting the category results.

[Supply chain monitoring](../docs/ci-verification.md) uses this collector to show verification
failures, age and the number of verified release subjects out of six.
