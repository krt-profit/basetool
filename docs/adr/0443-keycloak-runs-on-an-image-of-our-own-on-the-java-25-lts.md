# ADR-0443 — Keycloak runs on an image of our own, on the Java 25 LTS

- **Status:** Accepted
- **Date:** 2026-12-09
- **Deciders:** Repository owner (@greluc) — options "own image on a JDK with the hybrid groups",
  "release train", "UBI 10 Micro with the Temurin JRE", "two steps", "reuse like the app images",
  "Keycloak line from a label" and "the switch waits for `--force`", chosen 2026-12-09
- **Related:** spec REQ-OPS-070 ([`deployment-delivery.md`](../specs/deployment-delivery.md)),
  REQ-SEC-093 ([`security-and-access.md`](../specs/security-and-access.md)) · ADR-0442 (every
  internal handshake prefers the hybrid group) ·
  [ADR-0055](0055-keycloak-spi-jar-as-promotable-oci-artifact.md) (the provider JAR) ·
  [ADR-0398](0398-the-stack-leaves-the-java-25-lts-for-java-27.md) (the applications' Java) ·
  [ADR-0422](0422-the-licence-page-also-lists-the-third-party-layers-of-the-public-sandbox-images.md)
  (the licence page) · [ADR-0440](0440-a-release-is-what-one-release-images-run-published.md) (what
  a release is)

## Context

The official Keycloak image runs Keycloak on Red Hat's OpenJDK 21 on UBI 9 Micro. OpenJDK 21 has no
hybrid post-quantum TLS group, so every connection with Keycloak stays classical: the edge and the
applications to Keycloak, the provider to the backend, Keycloak to its database and Prometheus to
Keycloak's management port. Every other internal hop prefers `X25519MLKEM768` (ADR-0442), and the
key exchange is the part an adversary who records traffic today can break later.

Keycloak supports OpenJDK 17, 21 and 25 as runtimes; its image stays on 21 for FIPS mode, which the
project does not use. Temurin 25.0.5 offers `X25519MLKEM768` first by default. Java 27, the
applications' runtime, is not a release Keycloak supports.

## Decision

1. **`docker/keycloak-server/Dockerfile` builds Keycloak's image.** It copies the distribution
   from the pinned official image (Amendment 1 replaces a bundled library with a fixed finding) and runs it on the JRE of the pinned
   `eclipse-temurin:25-jre-ubi10-minimal`. The JRE stays on the Java 25 LTS until Keycloak supports
   a later one; Dependabot proposes no Temurin major there.
2. **The operating system is UBI 10 Micro**, upgraded to the UBI 10 repositories' current packages
   at build time, plus only what `kc.sh` calls beyond it (`grep`, `sed`, `findutils`) and the
   English locale, installed from the pinned UBI 10 image into the micro root. The runtime holds no
   package manager and no download tool, as the official image does not.
3. **The image runs like the official one**: user 1000 with group 0, upstream's owners and modes,
   `KC_RUN_IN_CONTAINER=true`, `kc.sh` as entrypoint, the same ports. The service's mounts, flags,
   health probes and the provider JAR mounted from its own artifact (ADR-0055) stay as they are.
4. **One Dockerfile has two targets.** `runtime`, the last and default stage, is the server image;
   `sandbox` builds on it and is the public sandbox Keycloak and the E2E stack's Keycloak, so every
   E2E sign-in runs on the server image's runtime.
5. **A check proves every change to the image**: the JDK version, the user, the absence of the
   tools, and that Keycloak negotiates `X25519MLKEM768` on its HTTPS and management ports with a
   client that offers it alone while falling back to X25519 (`scripts/check-keycloak-image.sh`).
6. **The image travels on the release train.** `release-images.yml` builds, signs and promotes it
   with backend, frontend and ingest, and the host verifies its signature and that it belongs to
   the one release (ADR-0440). Like theirs, it is rebuilt only when its Dockerfile or the release
   pipeline changes, on a release commit, or when its last build is older than seven days, and is
   re-tagged otherwise: every rebuild has a new digest, and a new digest restarts Keycloak.
7. **The gate against an unattended Keycloak upgrade (REQ-OPS-006) reads the Keycloak line from a
   label** the release pipeline sets from the Dockerfile's `FROM` tag, because the units name the
   image by its release tag. A new line waits for `deploy.sh --force`; a rebuild of the same line
   is applied. The release that moves Keycloak from the official image onto this one waits for
   `--force` as well: its units drop the official image's pin, which the existing gate stops.
8. **The weekly vulnerability scan reads the published image**, as it reads the pinned images of
   the other units.

Steps 6 to 8 are the second step; the first builds and proves the image and moves the sandbox and
the E2E stack onto it.

## Options considered

- **The official image.** Keeps every connection with Keycloak classical.
- **Temurin's UBI 10 minimal image as the runtime.** The simplest Dockerfile, but the runtime
  carries `microdnf`, `rpm`, `curl`, `wget` and `openssl`.
- **Red Hat's OpenJDK 25 package, as upstream builds its image.** The JDK's version follows the
  repository at build time instead of a digest, and whether RHEL's crypto policy offers the hybrid
  group first was not verified.
- **An image with its own cycle and a digest pin moved by a bot.** Keeps the tag-based gates as they
  are, but needs a second pull request for every update and a signing path of its own, and leaves
  the image outside the one-release check.
- **FIPS mode.** Not used; it is the reason the official image stays on OpenJDK 21.
- **A rebuild on every release run**, as the config and provider bundles have. Always the newest
  UBI packages, but Keycloak would restart with every deploy.
- **A gate on every new Keycloak digest.** The strictest gate, but with weekly rebuilds it asks for
  `--force` every week.

## Consequences

- The project maintains a Keycloak image. Each Keycloak, Temurin and UBI update arrives as a
  Dependabot pull request on `docker/keycloak-server`, proven by `keycloak-image.yml` and E2E.
- The packages of the micro root come from the UBI 10 repositories at build time; their versions
  follow that repository, not a digest, so an image is as patched as its build day, which the
  seven-day rebuild and the promotion's scan (REQ-OPS-024) rely on.
- Keycloak restarts with every release that rebuilds its image, so at least once in seven days.
- Keycloak trusts public TLS servers, such as Discord's, through Temurin's `cacerts` instead of
  RHEL's CA bundle; that list moves with each Temurin update.
- The public sandbox Keycloak, its licence entries and the E2E stack run on Temurin 25 from the first
  step on; the production Keycloak runs on it from the second.

## Amendment 1 (2026-12-10) — a bundled library with a fixed finding is replaced in the image

**Status:** accepted · **Approved by:** @greluc (explicit, in-chat, option "Guava im Image tauschen")
· **Spec:** `REQ-OPS-070`

Decision 1 copied the distribution unchanged. Once the image is a release artifact, the promotion
scans it (REQ-OPS-024), and the first promotion failed on a HIGH finding in a library Keycloak bundles
(Guava 33.6.0, CVE-2026-102554, fixed in 33.7.2) for which no Keycloak release existed yet.

- **A bundled library with a fixed HIGH or CRITICAL finding that the newest Keycloak release does not
  take up is replaced in the image** by a fixed release from Maven Central, pinned by its SHA-256 in
  the Dockerfile's `ADD --checksum`, under the file name the distribution ships, because Quarkus's
  `quarkus-application.dat` indexes the jar by that path. The replacement must have the shipped
  jar's package set, so the index still covers every class.
- **The build fails when the distribution no longer ships the replaced file exactly**, so the
  Dependabot pull request that bumps Keycloak drops the replacement instead of carrying it over a
  library Keycloak has updated itself.
- **Rejected:** promoting with `allow_vulnerable` (the finding stays in production until an
  upstream release) and holding the release for one (blocks every other change with it).
- **Consequence:** the replaced jar keeps an old version in its file name while its
  `pom.properties`, which the scanners read, carries the new one; `check-keycloak-image.sh`, E2E and
  the health gate prove Keycloak runs with it.
