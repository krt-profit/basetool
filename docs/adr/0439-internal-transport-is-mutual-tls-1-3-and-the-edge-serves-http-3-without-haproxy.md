# ADR-0439 — Internal transport is mutual TLS 1.3 on P-384, and the edge serves HTTP/3 without haproxy

- **Status:** Accepted. [ADR-0527](0527-native-readiness-probe.md) supersedes the application probe implementation in decisions 5 and 8 and extends PKCS#12 access in decision 9.
- **Date:** 2026-12-06
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-SEC-093 ([`security-and-access.md`](../specs/security-and-access.md)) ·
  REQ-SEC-070 (internal certificates) · REQ-SEC-014 (Keycloak trust) · REQ-SEC-023 (rate limiter) ·
  supersedes [ADR-0187](0187-the-edge-learns-the-client-address-from-a-proxy-protocol-front-end.md)
  and the cleartext carve-out of [ADR-0072](0072-monitoring-stack-prometheus-grafana.md) ·
  amends [ADR-0139](0139-shared-committed-tls-material-for-the-test-stack.md),
  [ADR-0211](0211-each-internal-service-holds-its-own-leaf-from-a-private-ca.md) (where the CA is
  minted), [ADR-0196](0196-a-rootless-host-aliases-its-own-public-names-to-the-container-gateway.md),
  [ADR-0397](0397-the-edge-restarts-outside-the-applications-restart-window.md),
  [ADR-0162](0162-edge-is-native-nginx-with-a-separate-acme-client.md) (decision 4),
  [ADR-0265](0265-the-management-ports-require-the-scrape-credential.md) ·
  follow-up [#3953](https://github.com/krt-profit/basetool/issues/3953) (WebSockets over HTTP/2 and HTTP/3)

## Context

The owner set the target: every internal connection uses TLS 1.3 and HTTP/2 (HTTP/3 where
possible); users and external clients can use HTTP/1.1, 2 and 3 over TLS 1.2 and 1.3; the
self-issued internal certificates are ECDSA on NIST P-384; and nothing regresses. He then asked for
the most secure variant throughout: mutual TLS on every internal connection, each server admitting
only the services that call it, certificates valid for one year.

Before this decision the application hops already used TLS, but with TLS 1.2 allowed, HTTP/1.1 on
several clients, plaintext to PostgreSQL and Redis, plaintext in the monitoring plane, and only the
server authenticated. The edge sat behind a host haproxy that handed it the client address through
PROXY protocol (ADR-0187), which cannot carry QUIC: HTTP/3 is UDP, haproxy in `mode tcp` does not
forward it, and the rootless port forwarder loses the client address.

## Decision

1. **TLS 1.3 alone on every internal server and client**, ECDSA P-384 keys and SHA-384 signatures,
   HTTP/2 on every internal HTTP hop. PostgreSQL holds `ssl_min_protocol_version=TLSv1.3` and
   rejects every non-TLS network connection (`hostnossl … reject`); Redis serves TLS 1.3 on its
   only port.
2. **Mutual TLS on every internal connection.** Every leaf carries `serverAuth` and `clientAuth`;
   every server requires a client certificate issued by the internal CA, and every client presents
   its own service's certificate. Passwords, ACL users and tokens stay as the second factor.
3. **Each server admits only the services that call it**, by the client certificate's name, where
   the server can check it: PostgreSQL through `clientcert=verify-full`, which requires the
   certificate's CN to be the role that logs in; Prometheus and the exporters through
   `client_allowed_sans`; the applications through a service allow-list in the TLS handshake. Where
   a server can only check the CA (Redis, Loki, Tempo, Alloy, redis_exporter, Keycloak), the CA
   check, the second factor (Redis ACL password, token) and the network segmentation apply.
4. **Internal certificates are valid for one year, and the CA exists only during a mint on the
   owner's workstation.** The mint runs there alone, in the pinned JDK build image without a
   network; the CA key lives on the container's tmpfs and is destroyed at the end of the run, so no
   disk and no Basetool host ever holds it. Production and testing get separate CAs. A host receives
   the CA certificate and the leaves only; the role installs no mint tool, and the conformance check
   `internal-ca-key-absent` fails on any private key under `/etc/basetool` that belongs to a CA
   certificate there. A renewal re-issues the CA and every leaf and restarts every service; the
   certificate-expiry alert announces it. The committed test material (ADR-0139) keeps a long
   validity, so tests do not expire.
5. **Container health probes verify the server and present the container's own certificate**: a
   small Java probe per image replaces `wget --no-check-certificate`, so the management ports
   require a client certificate without exception. Alertmanager's `amtool` presents its leaf the
   same way, and Grafana's `curl` verifies Grafana against the internal CA.
6. **The edge runs in the host network namespace and haproxy is removed.** nginx sees client
   addresses directly on IPv4 and IPv6, serves HTTP/1.1, HTTP/2 and HTTP/3 (QUIC with address
   validation through `quic_retry`, announced through `Alt-Svc: h3=":443"; ma=86400` on every
   response) with TLS 1.2 and 1.3 (ECDHE with AEAD ciphers only for TLS 1.2), and reaches frontend,
   ingest, Keycloak and Grafana through ports those publish on host loopback only, presenting its
   own leaf `edge`. The PROXY-protocol listener, the address pins, `EDGE_TRUSTED_PROXY` and the
   edge's other retired variables go away; `check-conformance.py` fails on a host `.env` that still
   sets one.
7. **Ports 80 and 443 reach the rootless edge through an nftables redirect, and nftables bounds
   what the edge sends.** The table `inet basetool_edge`, loaded in one transaction by
   `basetool-edge-firewall.service`, redirects 80/tcp to 8080 and 443/tcp and udp to 8443 in
   PREROUTING and OUTPUT, for local destination addresses only; `ip_unprivileged_port_start` stays
   at its default. firewalld keeps only ssh open and admits the redirected connections through its
   own `ct status dnat accept`. The edge's sockets, matched by its host uid, may send replies and
   open connections to 127.0.0.1 on its health port and its four upstream ports, nothing else; a
   packet from a listener port whose connection the kernel no longer tracks is dropped uncounted,
   every other packet is logged at most six times a minute and rejected through a named counter.
   CI loads the rendered table in a kernel and drives the edge image through it
   (`scripts/check-edge-firewall.sh`).
8. **The three applications share the internal TLS code in the `tls-support` library**: the TLS
   1.3 / HTTP/2 client context, the handshake allow-list mechanism and the health probe. Each
   application declares which services its ports admit. `keycloak-spi` keeps its own client copy,
   compiled for Keycloak's Java 21 and loaded beside Keycloak's own classes.
9. **A PEM key on a host belongs to the service user, with the reader's group and mode 0640.**
   PostgreSQL and `lib/pq` accept a group-readable key only from root inside the container, and a
   file of host root appears there as `nobody`. PKCS#12 keystores, which only Java reads, stay
   owned by host root with read ACLs. The conformance check `internal-tls-file-modes` holds both.
10. **The monitoring plane follows the same rules.** Every Prometheus, Alertmanager, Loki, Tempo,
    Alloy, Grafana and exporter listener serves TLS 1.3 alone with a leaf of the internal CA, and
    every scrape, push, query and alert hop presents its sender's leaf. Grafana serves its leaf
    `grafana` from the mint instead of a self-signed certificate of its own. Keycloak exports its
    spans to Alloy through a named Quarkus TLS configuration (`docker/keycloak/quarkus.properties`),
    because Keycloak has no tracing TLS option of its own.
11. **Prometheus is asked from inside its own container, or with its own leaf.** Operators and
    `check-conformance.py` query it with `promtool` and `promtool-http.yml`, which presents
    Prometheus's leaf and reads the password from the mounted secret. The weekly backup's TSDB
    snapshot is a host `curl` run in the rootless network namespace with Prometheus's leaf; the
    deploy account's sudo allow-list admits `podman unshare` only as
    `unshare --rootless-netns /usr/bin/curl`.
12. **Prometheus's secret web configuration is the release's TLS half followed by the basic-auth
    user.** Prometheus reads one web configuration file, and the bcrypt hash stays a secret, so the
    release ships `monitoring/prometheus/web-tls.yml` and the operator assembles
    `prometheus-web.yml` from it. The conformance check `prometheus-web-tls` fails while the secret's
    TLS half differs from the release's, so a narrowed allow-list cannot stay unapplied unnoticed.
    For the files the release mounts directly, `deploy.sh` restarts every monitoring unit that
    mounts a changed file of `monitoring/tls` or `monitoring/alertmanager`.
13. **fail2ban bans through nftables** (`nftables-multiport`, and `nftables-allports` for the
    recidive jail) instead of firewalld, whose zones never see the redirected ports;
    `fail2ban-firewalld` is removed, so a recidive ban covers 443 over TCP and UDP.
14. **The host watches its front door every minute.** `edge-firewall-metrics.py`, run as `deploy`
    (the owner of the textfile directory) with `CAP_NET_ADMIN` alone, writes
    `basetool_edge_firewall_*`: whether each chain is loaded with its hook and deciding rule, the
    refused-packet counter, and whose sockets hold the ports 80 and 443 are redirected to. `EdgeFirewallNotLoaded`, `EdgeEgressRefused`, `EdgeRedirectTargetForeign` and
    `EdgeFirewallMetricsStale` alert on them; the conformance checks `edge-host-network` and
    `edge-firewall` hold the same posture at a host check.
15. **The external client protocols are probed.** The blackbox jobs `blackbox-edge-h2` (HTTP/2 over
    TLS 1.3 with the `Alt-Svc` header), `blackbox-edge-h1-tls12` and `blackbox-edge-tls-legacy`
    (which must fail) feed `EdgeClientProtocolRefused` and `EdgeLegacyTlsAccepted`. The blackbox
    exporter speaks no HTTP/3, so the daily `edge-deny-probe.yml` checks HTTP/1.1, 2 and 3 and the
    refused TLS 1.1 from outside, and that the edge's own ports answer nothing there.

## Exceptions

- **WebSockets stay on HTTP/1.1** (`/ws/sync`, Grafana Live), over TLS 1.3 on both legs. HTTP/2 and
  HTTP/3 carry WebSockets only through Extended CONNECT (RFC 8441/9220), which neither nginx nor
  Tomcat implements. Tracked in #3953.
- **Edge → Grafana is TLS 1.3 with server authentication, without a client certificate.** Grafana
  has no option to require one; its OAuth login stays the access control.
- **Loki and redis_exporter answer in HTTP/1.1**, over mutual TLS 1.3. Their HTTP servers (dskit's,
  and redis_exporter's own) negotiate no HTTP/2; every other monitoring listener does.
- **Inside a database container, the socket and loopback connections keep the image's `trust`
  lines.** Reaching them needs `podman exec`, which already grants the data directory itself.

## Alternatives considered

- **Keep haproxy and serve no HTTP/3.** Keeps the edge's network isolation but misses the
  requirement for HTTP/3 from outside.
- **Terminate QUIC in haproxy.** Moves certificates and TLS out of the edge, which ADR-0187 ruled
  out, and still needs a second trust hop.
- **The pasta port forwarder.** Absent on the host's Podman 5.8.2 and without IPv6 where it exists
  (ADR-0187).
- **`ip_unprivileged_port_start=80`.** Simpler, but lets every local user bind privileged ports.
- **CA-only client verification.** Any stolen leaf key would open every connection for which its
  holder also has the password or token.
- **A mTLS sidecar in front of Grafana.** Rejected by the owner in favour of the documented
  exception.
- **A long-lived CA, kept encrypted on the owner's workstation.** Would let one leaf be re-issued
  without touching the others and keep the anchor stable across renewals, but leaves a signing key
  that a compromised workstation could use. The owner chose the CA that exists only for the length
  of one mint.
- **Minting on the host.** The former procedure: the CA key existed on the host's disk for the
  length of the run, and a deleted file is not reliably gone from it.

## Consequences

- The edge loses its own internal networks: a compromised nginx sits in the host network namespace.
  It stays rootless, confined by SELinux, without capabilities, on a read-only root, and its
  outbound traffic is limited by nftables to its upstream ports.
- The four upstreams publish one port each on host loopback. Any local process on the host can
  connect to them, but only with a client certificate the server admits.
- The health probe is a short-lived JVM: about 0.6 s and at most 45 MB of anonymous memory every
  30 s inside the probed container, where `wget` needed about 1 MB. `ingest` rises from 512M to
  576M with its heap unchanged in absolute terms, so its worst case stays under 80 % of the limit;
  the owner accepted the larger sum of limits (ADR-0085).
- Alertmanager's healthcheck is `amtool` with Alertmanager's own leaf, because the image's busybox
  `wget` has no TLS 1.3. At 48M the container then thrashed its page cache under alert traffic
  (about 922 000 file refaults in 10 minutes, no OOM kill); at 64M it never reached the limit. The
  owner accepted 64M and the larger sum of limits (ADR-0085).
- An assembled Prometheus web configuration is one more manual step at a host rebuild and whenever
  a release changes `web-tls.yml`; until it is done, Grafana, Tempo and Prometheus's self-scrape
  are refused and `TargetDown{job="prometheus"}` fires.
- A renewal is a planned full restart once a year; a lost or mismatched certificate stops the
  service that holds it rather than degrading silently.
- The haproxy unit, its template, its SELinux port label, its alert and its log rules are removed;
  the restart gap ADR-0397 accepted for haproxy no longer exists.
