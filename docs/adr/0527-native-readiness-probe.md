# ADR-0527 — Use one native readiness probe for the three applications

- **Status:** Accepted
- **Date:** 2027-01-01
- **Deciders:** Repository owner (shared Rust probe with `keystore-pkcs12`)
- **Related:** REQ-SEC-070, REQ-SEC-093, REQ-INGEST-001, REQ-OBS-005, REQ-OPS-019,
  REQ-OPS-025, REQ-OPS-054, REQ-OPS-088, REQ-UI-021. Amends ADR-0439 decisions 5, 8 and 9.
  Keeps the key exchange policy in ADR-0442 and the JVM licence gate in ADR-0197.

## Context

The short-lived JVM that probes each Spring application shares its CPU quota with the
server. Even a low average CPU load can hide frequent bursts above the quota, particularly
for ingest at 1.5 CPUs. Each container must still prove that its real management listener
can serve readiness over the authenticated transport. A second long-lived service would
need its own supervision and credential rotation.

## Decision

Build one statically linked Linux Rust program per architecture from a locked Cargo graph
and copy it into the three application images. Keep the existing production command, UID,
quota, port, interval, startup policy and retries. The development launcher is separate,
requires the dev profile and never runs as a retry of the native client. The independently
configured frontend check of backend readiness, Keycloak and the Java server-side service
allow-lists stay in place.

- Resolve exactly one of three HTTPS URLs to IPv4 loopback. Use the original localhost
  authority and SNI. Re-read the service key and the CA-only store on each invocation.
  Restrict the input to the JDK mint profile, including both authenticated archives,
  the explicit Java trust entry, duplicate issuer and local key ID. Check the full
  structure and bound all work factors before derivation. Use `keystore-pkcs12` for
  the MAC, algorithm metadata and Java attributes. Use AWS-LC for the existing PBES2
  operations in clearing buffers and for TLS. Never export a key or print a diagnostic
  containing input, response data or credentials.
- Require the P-384 certificate profile, validity, key correspondence, both EKUs,
  digital signature usage and the CA's signing authority. Keep rustls WebPKI verification
  and additionally match the server leaf and service name before client signing.
  Several services have a localhost SAN. A trusted chain and localhost alone cannot
  distinguish them. Verify actual client signing and negotiated HTTP/2 before the GET.
  The server remains responsible for requiring the client certificate.
- Use TLS 1.3, hybrid key exchange preferred, X25519 fallback, no resumption, no
  early data. Complete one HTTP/2 GET within bounded time and response size.
  Only status 200 and a cleanly completed response succeed. A process watchdog bounds
  synchronous operations independently of the async runtime. Preserve exit codes 0 and 1.
  Success is silent. One fixed stderr token identifies a failing phase for the container
  health history. Keep dynamic error details out of the diagnostic. A timeout identifies
  the pending operation and cannot establish why the server was slow.
- Keep the Cargo licence review scoped to the native graph. Permit the permissive
  [ISC licence](https://spdx.org/licenses/ISC.html) required by the TLS stack with
  its copyright and permission notices preserved. For SPDX alternatives require
  an approved option for every conjunct. Keep the complete upstream expressions
  and texts in the images and list crates on the public licence page. The build
  compares the inventory for both target architectures against frozen metadata.
  Retain the manifest and lock for scanning, rollback and signed release evidence.

## Consequences

The [operational contract](../../healthcheck/README.md) is deliberately narrow.
A different mint profile requires a reviewed change and new fixture tests. Switching
the leaf or CA out of step fails closed until the mounted files and running listener
agree. Keep the previous signed images for rollback. Capacity limits remain unchanged.
Rust, AWS-LC and their toolchain add build, update and auditing obligations.

Application-owned password, plaintext and derived key buffers are cleared on drop.
The environment, provider internals and the MAC library's internal password copies
do not provide a complete memory-erasure guarantee. The process is short-lived,
writes no credentials and leaves no reusable session. The container's secret file
permissions and process isolation remain necessary.

## Alternatives considered

- A JVM per check preserves interoperability but repeats class loading and TLS setup.
- A TCP check cannot establish application readiness or peer identity.
- A generic HTTP command adds redirect, trust and protocol choices outside the service
  contract. Exporting PEM keys would create another secret lifecycle.
- The tested `p12-keystore` release pulled two pre-release crates. The alternative
  `picky` parser did not expose a comparable pre-derivation work limit.
