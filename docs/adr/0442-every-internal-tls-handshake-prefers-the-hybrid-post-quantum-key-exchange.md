# ADR-0442 — Every internal TLS handshake prefers the hybrid post-quantum key exchange

- **Status:** Accepted
- **Date:** 2026-12-09
- **Deciders:** Repository owner (@greluc) — option "hybrid preferred, classical fallback" for the
  internal hops, chosen 2026-12-09
- **Related:** spec REQ-SEC-093 ([`security-and-access.md`](../specs/security-and-access.md)) ·
  [ADR-0439](0439-internal-transport-is-mutual-tls-1-3-and-the-edge-serves-http-3-without-haproxy.md)
  (internal mutual TLS 1.3) ·
  [ADR-0211](0211-each-internal-service-holds-its-own-leaf-from-a-private-ca.md) (internal
  certificates) · epic #3980

## Context

Traffic recorded today can be decrypted once a cryptographically relevant quantum computer exists.
The key exchange is what protects it; a signature cannot be forged retroactively, so certificates
and tokens are the later concern. TLS 1.3's hybrid group `X25519MLKEM768` combines X25519 with
ML-KEM-768 (FIPS 203), so a handshake is as strong as the stronger of the two.

What the deployment negotiated before this decision:

- Java 27 lists `X25519MLKEM768` first in its default named groups (JEP 527). The applications'
  connectors and every Java client — the JDK `HttpClient`, Netty, Lettuce, pgjdbc — use that default.
- nginx and Redis use OpenSSL 3.5's default groups, which lead with it; the Go programs of the
  monitoring plane use Go's, which lead with it since Go 1.24.
- PostgreSQL 18's default `ssl_groups` is `X25519:prime256v1`, so every database hop fell back to
  X25519 although the driver offered the hybrid group.
- The official Keycloak image runs on OpenJDK 21, which has no hybrid groups.
- No test asserted the negotiated group, so an image or JDK change could drop it silently.

## Decision

1. **Every internal TLS 1.3 handshake offers `X25519MLKEM768` first and keeps a classical group as
   fallback.** No internal server refuses a classical handshake.
2. **Library defaults carry the hybrid group where they already lead with it**: JDK 27, OpenSSL
   3.5 (nginx, Redis) and Go. No code or configuration sets named groups for them.
3. **PostgreSQL names it explicitly**: `ssl_groups=X25519MLKEM768:X25519:prime256v1` in
   `docker/postgres/tls-entrypoint.sh`, which starts both `db-backend` and `db-keycloak`.
4. **Tests prove it with a client that offers `X25519MLKEM768` alone** (`HybridKeyExchange` in
   `test-support`): PostgreSQL (`PostgresTlsTransportTest`), Redis (`RedisTlsIntegrationTest`) and
   an application port with its service allow-list (`ServiceAllowListSslImplementationTest`).
   `InternalTlsTest` pins the JDK's order: the hybrid group first, X25519 present.
   `scripts/check-edge-nginx.sh` proves the edge's listener over TLS 1.3 and QUIC, its X25519
   fallback, and the edge's offer to its upstreams, whose echo stand-in accepts the hybrid group
   alone.
5. **The public edge keeps OpenSSL's defaults**: the hybrid group for clients that offer it, a
   classical exchange for the rest and for every TLS 1.2 client. Measuring the share comes first
   (#3977).

## Consequences

- A base image or JDK that drops the hybrid group fails the tests above instead of falling back
  unnoticed. The monitoring plane is not covered yet (#3981).
- Keycloak's connections stay classical until it runs on a JDK with the hybrid groups (#3978).
- Each handshake carries about 2.3 kB more: the client's ML-KEM-768 encapsulation key and the
  server's ciphertext. The internal connections are pooled and long-lived, so the cost is
  negligible.
- Certificates and signatures stay ECDSA P-384 (REQ-SEC-070); post-quantum signatures are tracked
  in #3979.

## Alternatives considered

- **The hybrid group alone on every internal hop.** Rejected by the owner: a client or library
  without it would lose its hop, Keycloak on OpenJDK 21 among them; the preference plus the tests
  give the protection without that risk.
- **Set the named groups in code for every Java client and connector.** Rejected: the four client
  stacks and the connectors would each carry a copy of the order the JDK already has, and the tests
  catch a change of that default.
- **`SecP384r1MLKEM1024`, to match the P-384 keys.** Not chosen: no party offers it by default, so
  every client and server would need explicit configuration, while `X25519MLKEM768` is what all of
  them already negotiate.
