# Native readiness probes for backend, frontend and ingest

Experiment log, 2027-01-01. The [decision](../adr/0527-native-readiness-probe.md)
and [operational contract](../../healthcheck/README.md) govern the implementation.
The early experiments below describe disposable prototypes.

## Spring Boot comparison with phase diagnostics

Two isolated Linux x86-64 stacks ran the same three application images and backend
GC and safepoint logging settings. One stack used the Java probe, the other the
native executable with fixed failure tokens. Each launched 100 fresh processes per
service at 30-second intervals, 50 idle and 50 with ten additional HTTP/2 management
requests per second per service. All 600 probes succeeded. All 90,000 additional
requests returned HTTP 200.

| Service | Mean Java probe CPU (ms) | Mean Rust probe CPU (ms) |
| --- | ---: | ---: |
| Backend | 969.86 | 43.72 |
| Frontend | 976.79 | 43.97 |
| Ingest | 987.83 | 43.14 |

The ingest cgroup recorded throttling during 89 of 100 Java probes and 3 of 100
Rust probes. These counts describe overlap with a probe, not the percentage of CPU
time lost. None of the 41 recorded backend safepoints overlapped a scheduled
backend probe. A 982 ms G1 pause coincided with a 994 ms backend load request.
The earlier backend failure did not recur and its cause remains undetermined.

## Spring Boot comparison before phase diagnostics

The measured Rust client is the stripped x86-64 musl release binary (5,140,136 bytes,
SHA-256 `8fd7d283907ac76f5807123e9e61c3c376ea012c428f0715890052c697415fd6`).
The Docker release stage produced the same bytes. Each of the nine Rust windows
recorded that digest. The reference was the Java launcher and JAR in the cached
`e2e-basetool-24f716de` application images. A prior Rust pilot is excluded.

### What ran

- Full backend, frontend and ingest ran together in an isolated Linux Docker Compose
  project with PostgreSQL, Keycloak, Redis, a synthetic realm, test credentials and
  no published ports. The same application processes served both clients. The native
  executable was copied into those containers to keep the workload constant.
  The comparison did not require a rollout or a production connection.
- Backend and ingest used dev configuration. A derived benchmark profile let the frontend
  present its certificate when its readiness indicator reached the backend. The test
  configuration enabled the production management ports, TLS 1.3, client authentication,
  service allow-lists and HTTP/2. Every port refused both an anonymous client and the
  trusted but disallowed edge identity. A permitted identity received HTTP/2 200.
- Docker healthchecks were disabled to prevent duplicate work. The CPU quotas were
  3 / 2 / 1.5 CPUs with 100 ms periods and 2048 / 1792 / 576 MiB respectively.
  The three services ran in parallel within a phase. Each row for idle or load represents
  100 fresh processes at 1.5-second scheduled intervals over about 150 seconds.
  The separate cadence windows had three starts 30 seconds apart over 90 seconds.
- A separate JVM per service generated ten authenticated readiness GETs per second over
  reused HTTP/2 in the load phases. Requests 20 through 1519 of 1540 scheduled calls
  form the central sample. This is controlled management traffic. It does not simulate
  exchange uploads or other user operations. No application restarted or ran out of memory.
- A parent recorded monotonic duration, CPU and peak RSS with `wait4`. CPU is mean child
  user plus system time per start. RSS is median peak per child. Throttling is the
  whole-container delta of `nr_throttled` over `nr_periods` during each window.
  The active period count can differ in idle windows. Percentiles use nearest ranks.
  All 1,218 timed probes and all 9,000 measured background GETs succeeded.

### Results

| Service | Phase | Probe | CPU ms | Peak RSS MiB | Wall p50 / p95 / p99 ms | Throttled periods | Throttled ms |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: |
| backend | idle | java | 777.8 | 65.19 | 795.4 / 1147.4 / 1250.8 | 0/1228 | 0.0 |
| backend | idle | rust | 63.6 | 4.56 | 114.9 / 429.7 / 1102.2 | 0/944 | 0.0 |
| backend | load | java | 1015.2 | 65.12 | 953.9 / 1297.3 / 1884.8 | 6/1505 | 457.2 |
| backend | load | rust | 49.3 | 4.61 | 107.6 / 167.1 / 258.9 | 0/1504 | 0.0 |
| frontend | idle | java | 772.3 | 65.11 | 793.2 / 1212.0 / 1283.5 | 5/1133 | 257.6 |
| frontend | idle | rust | 62.6 | 4.57 | 121.4 / 499.2 / 792.8 | 1/824 | 156.0 |
| frontend | load | java | 1008.5 | 65.04 | 962.3 / 1277.8 / 1904.8 | 38/1511 | 1547.0 |
| frontend | load | rust | 49.9 | 4.62 | 113.6 / 182.4 / 335.9 | 0/1510 | 0.0 |
| ingest | idle | java | 768.5 | 65.16 | 799.1 / 1170.7 / 1348.5 | 249/1089 | 2506.5 |
| ingest | idle | rust | 62.6 | 4.58 | 113.4 / 480.0 / 772.9 | 4/713 | 72.9 |
| ingest | load | java | 1001.8 | 65.08 | 978.5 / 1473.4 / 1745.8 | 361/1509 | 6144.6 |
| ingest | load | rust | 51.2 | 4.56 | 106.7 / 139.2 / 268.3 | 2/1509 | 12.4 |

Under concurrent traffic, probe CPU fell by about 95% across the services. For ingest the
measured periods affected fell from 361 of 1,509 to 2 of 1,509. Of those, 353 and 1
respectively coincided with probe processes. In the idle ingest window the corresponding
counts were 249 and 3. Other code in a container can still exhaust its quota.

| Service | Mean CPU ms at 30 s, Java → Rust | Throttled periods at 30 s, Java → Rust | Background GET p95 / p99 ms under load, Java → Rust |
| --- | ---: | ---: | ---: |
| backend | 1224.2 → 51.7 | 0/534 → 0/529 | 8.1 / 26.8 → 6.6 / 13.0 |
| frontend | 1256.9 → 59.7 | 0/462 → 0/500 | 22.3 / 47.3 → 16.9 / 31.1 |
| ingest | 1251.8 → 53.9 | 6/316 → 0/309 | 11.0 / 23.1 → 4.7 / 8.0 |

Java and Rust windows ran sequentially under changing host load, including other local
builds. Scheduled starts were sometimes late by up to 1.43 seconds. The higher idle
tail latency for Rust than in the load window illustrates this variation. The short
30-second cadence sample cannot establish a long-term incident rate. Repeat with
representative application traffic and dedicated capacity for production estimates.

### Additional checks of the earlier executable

An independent Java 27 and Tomcat 11.0.30 test minted a second P-384 CA and a backend
leaf using disposable credentials. Both complete generations passed. A server still
using the other generation, a mismatched CA store in either direction, TLS 1.2 only,
missing certificate requests and missing HTTP/2 all failed silently before any GET.
The nine combinations returned exactly 0 or 1. A separate blocked file open in the
Linux builder exited with status 1 after 4.047 seconds, within the outer five seconds.

## Earlier feasibility work

### Initial hypothesis

Use one short-lived Rust executable for the next integration trial in all three images.
Start with `keystore-pkcs12` 1.0.0 and `keystore-core` 1.0.0. Both tested stable adapters
remove the two pre-release dependencies. The first preserves Java attributes, has a built-in
iteration limit and used less memory. Security and integration gates remain open. Keep the existing
`/app/healthcheck https://localhost:<port>/actuator/health/readiness` interface and the
application's readiness group. Build the executable once per target architecture from the same
source. Keep the three Spring Boot processes, their TLS configuration, the service allow-lists
and the container quotas unchanged. Do not extend this change to Keycloak or the frontend's
separate check of backend readiness.

In an approximately 80-second sample of the ingest container, all 12 increments of
`nr_throttled` occurred during three short-lived processes at intervals of 31.2 and 31.4 seconds.
Their windows accounted for 2.82 of 3.27 CPU seconds, including the server's own work.
Two overlapping process samples identified Java at about 0.90 CPU seconds each. This is a
baseline for ingest only. Production CPU savings and effects on application latency remain
unmeasured. The [collector](../../scripts/cgroup-container-metrics.py) reads
[Linux cgroup counters](https://docs.kernel.org/admin-guide/cgroup-v2.html#cpu) and the
[dashboard](../../monitoring/grafana/dashboards/02-containers.json) uses five-minute rates.

## Synthetic Linux container benchmark

All 2,721 timed probe launches succeeded across the three experiments below. Both stable Rust variants used about 96% less **probe CPU time** than
Java across the accelerated cases. This does not estimate savings for the entire application.
The server also spends CPU on each handshake and readiness request.

### Setup and interpretation

- Local Docker Desktop Linux x86-64, cgroup v2, cached Basetool Alpine E2E images tagged
  `e2e-basetool-24f716de`, Temurin 27.0.1.1+4. The three launchers matched the checkout
  (SHA-256 `567eb3ad73a0a1390b64fb335568b9969ac5f7ee28ac4fb7d5150ddb2a057991`).
  The three images had the same `tls-support.jar`
  (`934a693abe856bbe754ca93b07f96876ad2b35f0848459210f8454de2d125a16`).
  Quotas were 3 / 2 / 1.5 CPUs with 100 ms periods and 2048 / 1792 / 576 MiB for
  backend / frontend / ingest respectively. The containers ran as UID 10001, read-only,
  without external networking or capabilities, with no-new-privileges and an init process.
- Gradle drove embedded Tomcat 11.0.30 on the three production port numbers. Each
  synthetic readiness endpoint required mTLS, the corresponding client leaf and HTTP/2.
  It returned two bytes. Only [throwaway material](../../docker/test-tls/README.md) was
  mounted. No Spring Boot, service filter chain, database, Redis or application workload
  was included. This measures client process cost and the synthetic peer's interactions.
- A fresh process ran the image's Java launcher or a stripped static musl Rust executable
  from container tmpfs. The Rust client also read the separate CA store. All Rust variants
  used the same compiler, TLS stack and HTTP/2 client as the Windows experiment below.
  Only the PKCS#12 adapter and its dependencies differed. The build used
  `rust:1.101.0-alpine` with digest
  `sha256:8d4d01b8a90fa378730b35ca7a07c6dae02c95a3b4ca5e4905807206f26ae997`.
- A parent measured monotonic elapsed time from spawn to exit and collected child
  [user + system CPU and peak RSS](https://man7.org/linux/man-pages/man2/getrusage.2.html)
  using `wait4`. RSS includes mapped pages. Wall times are nearest-rank percentiles.
  [Cgroup CPU counters](https://docs.kernel.org/admin-guide/cgroup-v2.html#cpu) cover all
  processes in that container. Affected checks have a positive delta in `nr_throttled`
  between spawn and exit. A check can cover multiple periods or no period boundary.
  Summed `throttled_usec` is neither wall time lost by the probe nor an HTTP error rate.

### Accelerated comparison for all three images

Each service ran in its own container. Two warmups per variant preceded 100 rounds per phase.
The starting variant rotated each round. The load phase added a sequential in-container
HTTP/2 client scheduled every 50 ms over a reusable mTLS connection. The target was
20 requests/s. All load requests completed without reported errors. Costs from one probe
can carry into the next quota period. Completion-based latency samples are unevenly
distributed because Java runs longer. Use the separate control run below for latency.

CPU and RSS are per-process means. The wall column gives p50 / p95 / p99 in ms. The final
columns count affected launches out of 100, throttled periods and total throttled ms
within probe windows. `p12-keystore` is the Rust reference with two pre-release dependencies.

| Image | Traffic | Client | CPU ms | Peak RSS MiB | Wall ms | Affected | Periods | Throttled ms |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| backend | idle | java | 983.7 | 65.1 | 972 / 1132 / 1251 | 0 | 0 | 0.0 |
| backend | idle | keystore-pkcs12 | 41.8 | 4.0 | 70 / 97 / 100 | 1 | 1 | 42.3 |
| backend | idle | p12-keystore | 40.1 | 4.6 | 64 / 100 / 106 | 0 | 0 | 0.0 |
| backend | idle | picky | 41.9 | 5.0 | 53 / 97 / 100 | 1 | 1 | 0.0 |
| backend | load | java | 1391.3 | 64.9 | 1176 / 1499 / 1551 | 11 | 11 | 120.1 |
| backend | load | keystore-pkcs12 | 50.6 | 4.0 | 97 / 150 / 182 | 17 | 17 | 1140.9 |
| backend | load | p12-keystore | 48.2 | 4.6 | 94 / 110 / 122 | 1 | 1 | 22.0 |
| backend | load | picky | 49.5 | 5.0 | 96 / 123 / 148 | 7 | 7 | 603.5 |
| frontend | idle | java | 983.1 | 65.1 | 990 / 1140 / 1184 | 5 | 11 | 401.7 |
| frontend | idle | keystore-pkcs12 | 41.0 | 4.0 | 83 / 98 / 105 | 0 | 0 | 0.0 |
| frontend | idle | p12-keystore | 39.8 | 4.6 | 80 / 95 / 101 | 1 | 1 | 7.8 |
| frontend | idle | picky | 42.3 | 5.0 | 54 / 97 / 114 | 0 | 0 | 0.0 |
| frontend | load | java | 1404.8 | 65.0 | 1200 / 1492 / 1630 | 32 | 67 | 2655.3 |
| frontend | load | keystore-pkcs12 | 49.9 | 4.0 | 100 / 173 / 187 | 17 | 18 | 1960.8 |
| frontend | load | p12-keystore | 48.4 | 4.6 | 94 / 110 / 133 | 0 | 0 | 0.0 |
| frontend | load | picky | 51.9 | 5.0 | 98 / 151 / 220 | 6 | 8 | 646.9 |
| ingest | idle | java | 977.2 | 65.1 | 984 / 1154 / 1191 | 91 | 253 | 3726.2 |
| ingest | idle | keystore-pkcs12 | 41.2 | 4.0 | 65 / 100 / 135 | 5 | 5 | 295.5 |
| ingest | idle | p12-keystore | 40.0 | 4.6 | 56 / 96 / 101 | 2 | 2 | 18.2 |
| ingest | idle | picky | 42.3 | 5.0 | 57 / 98 / 108 | 2 | 2 | 67.2 |
| ingest | load | java | 1353.3 | 64.9 | 1218 / 1558 / 1593 | 100 | 532 | 14473.2 |
| ingest | load | keystore-pkcs12 | 50.6 | 4.0 | 97 / 231 / 290 | 29 | 35 | 4972.9 |
| ingest | load | p12-keystore | 49.1 | 4.6 | 94 / 117 / 130 | 5 | 5 | 94.2 |
| ingest | load | picky | 49.3 | 5.0 | 96 / 165 / 205 | 17 | 20 | 2368.2 |

### Ingest at a 30-second interval

A second run used three separate containers with one warmup, seven scheduled executions
each and no concurrent HTTP client. The host also ran the accelerated jobs. This short
sample tests spacing and does not establish a long-term throttling rate.

| Client | Mean CPU ms | Median wall ms | Max wall ms | Mean peak RSS MiB | Affected | Throttled periods | Throttled ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| java | 1249.9 | 1194.8 | 1393.7 | 65.2 | 7/7 | 19 | 484.2 |
| keystore-pkcs12 | 54.9 | 99.4 | 165.8 | 4.0 | 3/7 | 3 | 96.8 |
| picky | 61.7 | 89.7 | 171.6 | 4.9 | 1/7 | 1 | 8.5 |

### Ingest under load with independent containers

The rotating run showed high tail latency in some short measurement windows. To remove
carryover between clients, four separate ingest containers ran on the same host. Each
had the same CPU and memory limits and a dedicated 20 requests/s load generator.
One had no probe. The others ran one warmup, then 100 scheduled probes at two-second
intervals. Each window began after ten seconds of traffic following the warmup.
The initial load connection exceeded two seconds on a cold start during setup.
The successful run allowed 15 seconds for that initial traffic connection only.
All timed background requests retained a two-second timeout.

The tables distinguish child measurements from **whole-window** cgroup counters.
Traffic percentiles measure elapsed time from sending a request to completing the response.
They exclude time waiting to be scheduled. This is a single synthetic run with an
accelerated interval. It cannot establish a production latency improvement.

| Client | Mean CPU ms | Mean / max peak RSS MiB | Wall p50 / p95 / p99 ms | Affected checks |
| --- | ---: | ---: | ---: | ---: |
| java | 1098.2 | 65.02 / 65.84 | 1037.4 / 1345.4 / 1444.9 | 100/100 |
| keystore-pkcs12 | 42.8 | 4.02 / 4.10 | 79.4 / 99.9 / 107.4 | 1/100 |
| picky | 43.7 | 5.01 / 5.19 | 63.6 / 106.7 / 109.3 | 0/100 |

| Client | Container CPU s | Throttled periods | Throttled ms | Background GETs | GET p95 / p99 / max ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| control | 19.68 | 0/2000 | 0.0 | 4001 | 3.59 / 5.53 / 27.59 |
| java | 134.66 | 520/2000 | 10813.7 | 4000 | 3.42 / 6.41 / 253.09 |
| picky | 27.75 | 0/2000 | 0.0 | 4000 | 3.25 / 4.79 / 12.04 |
| keystore-pkcs12 | 27.46 | 2/2000 | 75.6 | 4000 | 3.40 / 5.01 / 29.51 |

All 300 probes and 16,001 measured background GETs succeeded. Java consumed about
1.10 CPU seconds per start. The stable clients consumed about 43 ms, a reduction of
roughly 96% per check. The Java container was throttled in 26% of all periods in this
accelerated experiment. Both native clients were near the control. The difference between
zero and two periods does not establish a winner. The seven slower-cadence samples above
show that occasional throttling remains possible with both.

### Functional checks on Linux

All 126 outcomes matched expectations across the three identities. Nine checks covered
the Java baseline and 117 exercised the three Rust adapters. All accepted 200 and rejected
503 and 302. Each Rust adapter also rejected a server without a client certificate request,
missing HTTP/2, TLS 1.2 only, another service's certificate under the same CA, the wrong
password, a query parameter, a trust-only file in place of the key store, a swapped
service file and a 20,000-byte response exceeding the 16 KiB test bound. Restoring the
fixtures restored success.

The Linux verifier delegated chain, name and signature validation to rustls, checked the
service SAN as well as localhost and compared the exact service leaf during
[server certificate verification](https://docs.rs/rustls/latest/src/rustls/client/tls13.rs.html).
All nine wrong-service handshakes failed before a client signature was generated.
Tomcat received zero GETs for these cases. Success traces showed TLS 1.3, HTTP/2 and
`X25519MLKEM768` for every Rust adapter and service. These are prototype results.
The harness used fixed fixture paths, a shared test password and diagnostic exit codes.
Production needs independent configuration, sanitized output and a single failure code.

## Prior Windows feasibility experiment

An isolated Gradle wrapper build ran a temporary Windows x86-64 release executable against
the [published fixtures](../../docker/test-tls/README.md). The experiment used Rust 1.101.0,
`p12-keystore` 0.4.4 without PBES1, `rustls` 0.23.49 with `aws-lc-rs` 1.20.0,
`tokio-rustls` 0.26.6, Tokio 1.55.1 on one thread and `h2` 0.4.21. These are the tested
versions, subject to review before adoption.

1. For each of backend, frontend and ingest, Rust decoded the service file and CA-only store,
   required the PKCS#12 MAC, matched the Java aliases and key IDs, checked both CA copies
   against the separate root and verified the private key against the leaf. An in-memory
   rustls pair negotiated TLS 1.3, ALPN `h2` and `X25519MLKEM768` by default, negotiated X25519
   with an X25519-only server and rejected a missing client certificate on a mandatory server.
2. Temurin 27 and embedded Tomcat 11.0.30 served a synthetic readiness route on IPv4 loopback
   with each service's fixture. The servlet required HTTP/2 and the expected single client
   leaf. A fresh Rust process made each request. All three identities negotiated hybrid TLS
   and HTTP/2, accepted 200 and reported 503 as unhealthy. Substituting another service under
   the same CA or disabling client authentication stopped the client before the GET.
   The Windows experiment compared leaf DER after the handshake. The Linux probe above
   moved that check into server certificate verification.
3. On the running Tomcat fixture, wall time covered process launch through exit after
   the functional checks. Each sample includes both PKCS#12 reads, TLS, a GET and a two-byte
   response. The columns use nearest ranks from 20 sequential successful calls per identity.

| Test identity | Median | p95 | Maximum |
| --- | ---: | ---: | ---: |
| Backend | 206.5 ms | 246.6 ms | 277.5 ms |
| Frontend | 188.8 ms | 217.7 ms | 265.3 ms |
| Ingest | 175.3 ms | 201.2 ms | 217.6 ms |

These are Windows elapsed times. The 0.90 s production observation measures CPU time on
Linux. Comparing them as a speedup would be misleading. The experiment ran no Spring Boot
application, production allow-list, Podman quota or Alpine binary. The fixture program was
disposable. Repeat the checks in the project test suite before shipping.

## What must remain true

[REQ-SEC-093](../specs/security-and-access.md),
[ADR-0439](../adr/0439-internal-transport-is-mutual-tls-1-3-and-the-edge-serves-http-3-without-haproxy.md)
and [ADR-0442](../adr/0442-every-internal-tls-handshake-prefers-the-hybrid-post-quantum-key-exchange.md)
govern production. The [launcher](../../docker/app/healthcheck.sh) starts a separate JVM.
[HealthProbe](../../tls-support/src/main/java/de/greluc/krt/profit/basetool/tls/HealthProbe.java)
uses the server's PKCS#12 file for both identity and trust and accepts exactly status 200.
[InternalTls](../../tls-support/src/main/java/de/greluc/krt/profit/basetool/tls/InternalTls.java)
restricts TLS to 1.3. The JDK [HTTP version setting](https://docs.oracle.com/en/java/javase/26/docs/api/java.net.http/java/net/http/HttpClient.Builder.html#version(java.net.http.HttpClient.Version))
is a preference. The Java probe does not check the actual response version.

| Image | Production management port | Image default for development | CPU quota | Start period |
| --- | ---: | ---: | ---: | ---: |
| [Backend](../../quadlet/systemd/backend.container) | 11271 | 11261 | 3.0 | 90 s |
| [Frontend](../../quadlet/systemd/frontend.container) | 18091 | 18081 | 2.0 | 90 s |
| [Ingest](../../quadlet/systemd/ingest.container) | 11272 | 11262 | 1.5 | 60 s |

Keep the [Compose](../../docker-compose.yml) interval of 30 s, 5 s startup interval, 5 s outer
timeout and three retries. Keep the Quadlet startup notification, PID 1 reaping, read-only filesystem and dropped
capabilities. Keep UID/GID 10001 in the [application image](../../docker/app/Dockerfile).

## Proposed production path at the time of the feasibility study

1. Accept only the exact known HTTPS readiness URL. Map its port to the expected service.
   Dial the corresponding loopback socket directly, preserve `localhost` as the host in the HTTP
   authority and TLS server name, and disable proxies and redirects. No arbitrary host, path, user
   information, query, fragment, DNS lookup or proxy environment. Use a fresh connection per run.
2. Load the mounted `SERVER_SSL_KEY_STORE` and password in memory. Accept the existing plain
   filesystem path and `file:` spelling. No password in arguments, no key export, no temporary
   PEM files, no TLS key log and no response bodies or raw errors in output. Validate a single
   matching key and leaf, P-384, SHA-384 certificate signatures, validity, digital signature
   usage, both client and server EKUs and the expected service and localhost SANs.
3. For production use the already mounted CA-only `INTERNAL_TLS_TRUSTSTORE` and its own
   configured password. Require one valid internal CA matching the issuer in the key store.
   Use an empty rustls `RootCertStore` populated solely with this root. Reject absent,
   inconsistent or ambiguous material. Do not fall back to system roots. Check the
   [Compose fallback paths](../../README.md) because a shared key store is not a CA-only store.
4. Use the [rustls AWS-LC provider](https://docs.rs/rustls/latest/src/rustls/crypto/aws_lc_rs/mod.rs.html)
   with TLS 1.3 only. Keep its default groups under ADR-0442. Assert hybrid first and X25519
   present on each update. Exercise negotiated groups against both hybrid and classical peers.
   Disable session resumption and early data. Offer only `h2`.
5. Require the standard [WebPkiServerVerifier](https://docs.rs/rustls/latest/rustls/client/struct.WebPkiServerVerifier.html)
   chain, name and signature checks. Add exact DER equality with the current local leaf in
   [server verification](https://docs.rs/rustls/latest/rustls/client/danger/trait.ServerCertVerifier.html),
   forwarding every verification method to the standard implementation. Do not construct
   verification assertions directly. Several services have a localhost SAN. Read the local
   leaf on every run so rotation needs no compiled pin. Exercise wrong-service rejection
   before client certificate transmission in a handshake-level regression test.
6. Send only the service leaf. Record successful ECDSA P-384/SHA-384 signing in a
   connection-local [Signer](https://docs.rs/rustls/latest/rustls/sign/trait.Signer.html)
   wrapper around the provider. A [resolver call alone](https://docs.rs/rustls/latest/src/rustls/client/common.rs.html)
   cannot prove the signature was made. Require this evidence, TLS 1.3 and negotiated
   [ALPN](https://docs.rs/rustls/latest/rustls/client/struct.ClientConnection.html) before
   passing the stream to [h2](https://docs.rs/h2/latest/h2/client/fn.handshake.html).
   A server requesting an optional certificate can also pass. Retain the three
   `client-auth: need` checks and test server rejection separately.
7. Require a completed HTTP/2 GET and status 200. Bound headers, consume a bounded body
   through EOF and reject truncated or oversized responses. Preserve the two-second connect
   and request budgets within the container timeout, including key loading and handshake
   in the total deadline. Return 0 only for success, 1 for every failure. No internal retries.

## Compatibility findings

The [mint](../../scripts/workstation/mint-internal-tls.sh) imports the CA and installs a signed
chain. Inspection of the three [committed test PKCS#12 files](../../docker/test-tls/README.md)
found one encrypted key bag, the service leaf first, and two byte-identical copies of the test
CA, one carrying the Java trust attribute. Each leaf has a distinct service SAN alongside
localhost and both EKUs. No production key material was read.

### Stable PKCS#12 choices

The [p12-keystore 0.4.4 manifest](https://github.com/ancwrd1/p12-keystore/blob/8d4bf1bb62433fc1730bcdc87f44f913751cd22a/Cargo.toml)
requires `pkcs12 ^0.2.0-rc.0` and `cms ^0.3.0-rc.2`. The available stable
[pkcs12 0.1.0](https://docs.rs/pkcs12/latest/pkcs12/) and
[cms 0.2.3](https://docs.rs/cms/latest/cms/) are outside those ranges.
Forcing them in a lockfile cannot meet the manifest. Switching the PKCS#12 adapter removes
both dependencies from the probe. Retain the same TLS provider and protocol checks.

| Tested adapter | Linux normal + build dependencies | Pre-releases | Stripped bytes |
| --- | ---: | ---: | ---: |
| `p12-keystore` 0.4.4 without default features | 113 | 2 | 5,811,968 |
| `keystore-pkcs12` and `keystore-core` 1.0.0 | 119 | 0 | 5,402,176 |
| `picky` 7.0.1, only feature `pkcs12` | 118 | 0 | 6,415,552 |

Counts use unique dependency/version pairs from the locked Linux musl graph. The comparison
manifest included all adapters as optional features. Separate manifests and fresh offline
lockfiles for each stable choice confirmed zero pre-release packages even outside the target
graph. Ship only one adapter. Version stability alone gives no maintenance or security guarantee.

- [keystore-pkcs12](https://docs.rs/keystore-pkcs12/latest/keystore_pkcs12/) preserves
  raw bag attributes and unknown entries. This lets the caller enforce the Java trusted
  `ca` entry including its usage value and reject secret or unrecognized bags. The inspected
  [PBE](https://github.com/rodroidmods/keystore-rs/blob/6d64ee31c8e3d896a07d75f1384ec13775517e85/crates/keystore-pkcs12/src/pbe.rs)
  and [MAC](https://github.com/rodroidmods/keystore-rs/blob/6d64ee31c8e3d896a07d75f1384ec13775517e85/crates/keystore-pkcs12/src/mac.rs)
  paths cap individual iteration counts at 5,000,000. Review the young project and its
  dependency graph. It includes legacy algorithms such as DES, RC2 and SHA-1 even though
  the probe only needs the modern JDK profile. Enforce an explicit allowed profile.
- [picky 7.0.1](https://github.com/Devolutions/picky-rs/blob/491687563857b94f4d34cc01d5e35c4cb99f9267/picky/src/pkcs12/mod.rs#L158-L248)
  worked with explicit BMP alias decoding and an exact check of the custom Java trust
  attribute and value. The reviewed parsing API exposes no comparable pre-derivation
  iteration budget. Resolve that before adoption.
- With either parser require a present, verified MAC on both files. Only the trusted
  `ca` may anchor the chain. Match it against the separate store and permit its
  DER-identical chain copy. Match the `basetool` private key to the leaf by local key ID
  and require success from
  [CertifiedKey::keys_match](https://docs.rs/rustls/latest/rustls/sign/struct.CertifiedKey.html#method.keys_match).
  Reject duplicate or ambiguous identities, unrelated certificates and unsupported bags.
  Bound bytes before allocating, total KDF work across bags and files, and execution time.
  An [async timeout](https://docs.rs/tokio/latest/tokio/time/fn.timeout.html) cannot
  preempt synchronous parsing. Verify clearing of passwords and decrypted material,
  including parser-owned copies. Keep raw parser errors out of logs.

### Development and test policies

[REQ-OBS-005](../specs/observability.md) keeps Actuator on the application port for dev,
test and E2E. Supply the strict production binary only with its known management URLs.
Select a separate development probe through explicit image targets or Compose overrides.

- [Test Compose](../../docker-compose.test.yml) mounts only the per-service key store.
  Provide the committed CA-only truststore explicitly in isolated stacks that exercise the
  strict production path. Verify every volume override. Development application ports may
  omit the client-certificate request. Keep their policy explicit and separate.
- [Frontend E2E](../../docker-compose.e2e.yml) explicitly disables HTTP/2.
  [Sandbox load](../../docker-compose.sandbox-load.yml) uses management port numbers in
  development without the production client-auth setting. Port numbers alone cannot select
  the policy. Prefer bringing these test listeners to parity where compatible. Otherwise use
  a dedicated test-only probe target or overlay excluded from production images. Never relax
  production checks in response to a failed handshake or an environment flag. Assert the
  rendered production commands and the release image contain no test-only override.

## Build and dependency review

The [AWS-LC bindings](https://docs.rs/aws-lc-rs/latest/aws_lc_rs/) bring native code into
the build. Use a digest-pinned builder with a compatible C toolchain for each Linux target.
Repeat musl linkage, CPU compatibility and shared-library checks for each target on its
actual Alpine base. Only Linux x86-64 was exercised here. Keep first-party Rust safe, follow the
[Google Rust Style Guide](https://google.github.io/styleguide/rustguide.html) and expose the
locked build, rustfmt, Clippy and tests through Gradle. Check in `Cargo.lock`, use
[locked builds](https://doc.rust-lang.org/cargo/commands/cargo-build.html#option-cargo-build---locked)
and include the provider, toolchain and transitive dependencies in licensing, SBOM, scanning
and update workflows.

## Original acceptance and rollout plan

- Use the Gradle wrapper to drive fixture, executable and image tests. Port the existing
  [HealthProbeTest](../../tls-support/src/test/java/de/greluc/krt/profit/basetool/tls/HealthProbeTest.java)
  cases to the binary. Exercise the actual management connectors of all three applications
  in an isolated stack with throwaway credentials. Test hybrid preference and X25519-only
  fallback, certificate renewal and mismatched rotation. Require failure for TLS 1.2,
  missing ALPN, HTTP/1.1, wrong SAN, wrong service with localhost SAN, expired or foreign
  credentials, tampered store, wrong password, missing client request, redirect, non-200,
  timeout and incomplete response. Independently prove servers reject absent and disallowed
  client identities. Verify the probe never sends a request after a failed identity check.
- In the real isolated application stack, compare at least 100 checks per application and
  variant at production quotas and intervals under idle and representative load. Record CPU per check, peak memory, p50/p95/p99 duration,
  cgroup throttling deltas, readiness failures and concurrent request latency. Report startup
  separately. Keep the Java version if security parity or a material cost reduction is missing.
- Copy only the executable into the runtime. Update the [image reuse gate](../../.github/scripts/image_reuse_plan.py)
  and the [sandbox plan](../../.github/scripts/sandbox_image_plan.py) to rebuild all three
  images on changes to the probe or dependency inputs. Include them in the
  [release evidence](../../.github/scripts/evidence_inputs.py).
- Before replacing the named Java implementation obtain owner agreement and update
  REQ-SEC-093, REQ-OBS-005, [REQ-INGEST-001](../specs/desktop-ingest.md),
  [REQ-OPS-019](../specs/deployment-delivery.md), ADR-0439, the
  [architecture map](../arc42/05-building-block-view.md) and related build and operations
  documentation. Retire only the superseded probe, launcher and symlink. Keep the shared
  TLS library. Reverting to the previous signed images restores the Java probe without a
  certificate migration. Any production action needs separate approval.
