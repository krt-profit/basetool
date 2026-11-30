# ADR-0426 — The edge redacts its error log, bounds each body and forwards only its own headers

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** @greluc (the decided fixes of three edge findings: 07, 09 and 11)
- **Related:** spec REQ-OBS-010, REQ-SEC-011, REQ-SEC-091, REQ-SEC-092, REQ-FE-009, REQ-OPS-019,
  REQ-OPS-033 · ADR-0162 · ADR-0187 · ADR-0202 amendment 11 · runbook `docs/deployment.md` →
  *The edge* and *Narrowing the web login's callbacks*

## Context

Three findings on the native edge (ADR-0162), each a default nobody had chosen:

- **07 — query values in the host journal.** `error_log /dev/stderr warn` wrote every error line
  with nginx's own `request: "<method> <uri?query> …"`, `upstream: "<url?query>"` and
  `referrer: "<url?query>"` fields, and every `proxy_pass` carries `$request_uri`. Podman's journald
  log driver keeps the edge's stderr for 31 days and rsyslog copies it to `/var/log/messages`; the
  Alloy masks (REQ-OBS-010) cut the query only on the way to Loki. The queries hold person searches
  (`q=`), handoff ids, the OIDC `code` and `state` and the logout's `id_token_hint`. The access log
  never wrote a query (`krt_no_query`).
- **09 — the edge admitted 2000 MB.** `client_max_body_size 2000m` at `http` level, only ingest set
  2m, and nginx buffered every body to `/tmp/client_body` on the 64 MiB `/tmp` tmpfs that also holds
  the pid file and the rendered configuration (`/tmp/edge-conf.d`). The largest real upload is the
  P4K catalogue import (`UPLOAD_LIMIT` 64,000,000 bytes, real files about 4 MB); one admin
  blueprint import relay read any upload into memory unchecked. `/var/cache/nginx` was a second
  tmpfs nginx could not write: Docker and Podman mount a tmpfs root-owned with the image's mode
  (`775`), and the edge runs as uid 101.
- **11 — client forwarding headers passed through.** `include/proxy-common.conf` set `Host` and
  `X-Forwarded-Proto` but left `X-Forwarded-Host`, `-Port`, `-Prefix`, `-Ssl` and `Forwarded` to the
  client, and `include/proxy.conf` appended the client's own `X-Forwarded-For`. The frontend's
  `ForwardedHeaderFilter` builds `{baseUrl}` — the OAuth `redirect-uri` and the post-logout target —
  from `X-Forwarded-Host`/`-Port` and takes the first `X-Forwarded-For` entry as the remote address.
  The realm admitted `{origin}/*` as a redirect URI and as a post-logout target for
  `basetool-frontend`.

## Decision

1. **The edge redacts its error log before the first durable write, inside its container.**
   `render-and-run.sh` tests the configuration with the container's stderr, then starts nginx with
   its stderr on a FIFO (`/tmp/edge-error.fifo`) that `error-log-filter.sh` reads through
   `redact-error-log.awk` (BusyBox `awk`, one `fflush()` per line) onto the container's stderr. The
   filter keeps path and `?` and turns the rest of the query in `request:`, `upstream:` and
   `referrer:` into `***` — the shape the Alloy masks produce, which stay as the second line of
   defence. `error_log stderr warn` makes nginx write to its inherited stderr and never reopen a
   path, so a reload cannot block on the FIFO. nginx stays PID 1 (`exec`), receives the container's
   signals and reaps the filter's processes (REQ-OPS-019 is unaffected: the probe is plain HTTP). A
   filter that exits is started again after a second, and says so on stderr. nginx inherits an
   ignored `SIGPIPE`, so without any reader a write fails with `EPIPE` and nginx keeps serving; the
   healthcheck (`healthcheck.sh`) then turns unhealthy, which `ContainerUnhealthy` reports.
2. **Each location admits the body its service accepts, and buffers outside `/tmp`.** `http` 1m;
   frontend vhost 2m (Tomcat's form limit); the Keycloak locations 1m; the 8 MiB file relays 9m, and
   with them the blueprint applies, which send back a previewed export's resolution list; the
   2 MiB refinery extract 3m; the P4K import 65m with `proxy_request_buffering off`, streamed to the
   frontend; Grafana 4m; ingest 2m. Every carved-out location includes the same
   `include/upstream-frontend.conf` as `location /`. The temp paths move to `/var/cache/nginx`,
   whose tmpfs is mounted `mode=1777`. The admin blueprint import relay gets the member relay's
   8 MiB cap through one shared `BlueprintExportUploadGate`.
3. **Every proxied request carries forwarding metadata the edge derived itself.** One include,
   `proxy-common.conf`, sets `X-Forwarded-Host $host` (a name a `server_name` accepted),
   `X-Forwarded-For` and `X-Real-IP` to `$remote_addr` (the PROXY-protocol client, ADR-0187), and
   sends no `X-Forwarded-Port`, `X-Forwarded-Prefix`, `X-Forwarded-Ssl` or `Forwarded`, so the
   upstream derives port 443 from the scheme. No vhost or location sets a `proxy_set_header` of
   its own, which would drop the whole inherited set there.
   `basetool-frontend` admits exactly `{origin}/login/oauth2/code/keycloak` and the bare `{origin}`
   it sends after logout; the provisioner removes the retired wildcard (ADR-0202 amendment 11).

`scripts/check-edge-nginx.sh` asserts all three: the filter against recorded line shapes, and an
edge started as production runs it (uid 101, read-only, the compose tmpfs) behind an echo upstream —
forwarding headers per location, each body limit from both sides, masked error lines on stderr,
a killed filter restarted, a reload, a missing filter turning the healthcheck red, and a failed start
explaining itself.

## Consequences

- No query value of an edge error line reaches the journal, rsyslog or Loki; the dashboards and
  alerts read the same `?***` shape as before.
- The edge has two processes beside nginx. A filter that cannot start leaves error lines
  unwritten until it can, and loud: one stderr line per second. The lines a dying container is
  still writing when PID 1 exits can be lost; a configuration error is caught by the test before.
- An upload above its location's limit gets the edge's plain-text 413, not the frontend's localised
  problem body; the margin above each relay cap keeps a file just over the cap on the localised
  path. A new upload endpoint needs its own location, or it is limited to 2m.
- A buffered body can fill only `/var/cache/nginx`; config rendering, the pid file and reloads keep
  working.
- A client can no longer choose the host, port, prefix or address an upstream sees, and the realm
  no longer admits a callback the frontend never uses. The production realm narrows on the owner's
  next provisioner apply.
- The first deploy recreates the edge: its unit changes (health command, tmpfs mode).

## Alternatives considered

- **Mask only in Alloy** — leaves 31 days of query values in the journal and in `/var/log/messages`.
- **`error_log` to the FIFO's path** — every open of the path (`nginx -t`, a reload, `USR1`) blocks
  while no filter reads it.
- **`error_log syslog:` to a local socket** — nginx then also opens its compiled-in error log at
  `error` level, which is `/dev/stderr` in this image, unredacted; and the only reader in the image,
  BusyBox `syslogd`, rewrites every line with a header of its own.
- **An init as PID 1** — nginx would no longer receive the container's stop signal directly.
- **One frontend-wide 72 MB limit** — every page and relay would keep admitting the P4K import's
  size.
- **Keeping `X-Forwarded-Port` set to 443** — a literal the scheme already implies.
