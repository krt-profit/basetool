# Dependency sweep records

> **Archived.** These are the recorded dependency reviews of September–December 2026. For active holds, floors and version sources, see the [dependency reference](../dependency-pins.md).

## Proposals refused on the 2026-09-28 sweep


These refreshVersions proposals were first refused on the 2026-09-25 sweep, when the comments were
removed, and again unchanged on the 2026-09-28 sweep (#2248), with every reason re-checked. Refusing
one again on a later sweep needs no new row; a changed reason does.

The 2026-09-28 sweep took the two build-tooling patches it proposed: `spotbugs` (the
`com.github.spotbugs-base` plugin) 6.5.11 → 6.5.12 and `spotless` 8.10.2 → 8.10.3. Both are Gradle
plugins only, so neither reaches a runtime classpath or an image.

The 2026-10-19 sweep (#2772) took `flyway` 13.10.0 → 13.10.3 and `axeCorePlaywright` 4.13.0 →
4.14.0. Its `keycloak` 26.8.1 proposal is not refused: it moves only together with the image pin
(see the `keycloak` row above), in a change of its own.

The 2026-10-31 sweep took every stable release of the catalog, the Gradle wrapper, the actions, the
images, the Node.js LTS line and the npm and pip tooling, majors included, except the entries in
the table below; google-java-format 2.0.0 followed in a change of its own, which reformatted the code base. Boot 4.1.2 manages Tomcat 11.0.27 and Netty 4.2.19.Final, so the `tomcat.version`
and `netty.version` overrides are gone, and Lombok 1.18.48, so the keycloak-spi pin moved with it.
refreshVersions does not report every catalog entry (it missed `springBoot`, the plugin versions,
`googleJavaFormat`, `handlebars`, `kotlinGradlePlugin` and the Jackson keys); a sweep checks the
catalog against Maven Central and the plugin portal directly.

The 2026-11-09 sweep did the same and took everything stable again, except the entries in the table
below and the Java 25 and `ansible-core` holds under *Held behind upstream*. The Gradle 9.9.0
wrapper brings kotlin-gradle-plugin 2.4.21 itself, so the `kotlinGradlePlugin` floor is gone.

The 2026-11-19 sweep took every stable release published since: `playwright` 1.65.1, `errorprone`
2.53.0, `nullaway` 0.14.4, the rebuilt `postgres:18-alpine` and `redis:8-alpine` digests,
postgres-exporter v0.21.1, `actions/dependency-review-action` v5.0.1,
`actions/create-github-app-token` v3.4.0 and the npm lockfile patches. `ubuntu-latest` runs
ubuntu-26.04 with Python 3.14, so the `ansible-core` hold is gone (2.22.0) and every requirement
file is compiled for 3.14; the arm64 runner label is held (see *Held behind upstream*). Spring Boot
4.2.0, Spring Modulith 2.2.0, PostgreSQL 19 and the node-exporter v1.13.0 image were not yet
published as stable releases.

The 2026-11-29 sweep took every stable release published since: `openapiGenerator` 7.28.0,
`flyway` 13.13.0, `bucket4j` 8.23.0, `semver4j` 6.1.0, `springdocOpenapi` 3.2.1,
`axeCorePlaywright` 4.14.1, `zstdJni` 1.6.0-1 (zstd 1.6.0, CVE-2026-124851), `commonmark` 0.33.0,
the `spotbugs` plugin 6.5.15, `spotless` 8.12.0, keycloak-spi's `mockito` 5.25.0, `ruff` 0.17.6,
the Grafana 13.3.2, Loki and lokitool 3.7.11, Alertmanager v0.35.1, redis_exporter v1.99.0,
lego v5.8.1 and nginx 1.31.10 images, the rebuilt `postgres:18-alpine`, `redis:8-alpine` and
BuildKit digests, `github/codeql-action` v4.39.5, `sigstore/cosign-installer` v4.1.4, Redoc 3.2.0,
markdownlint-cli 0.50.1, zizmor 1.33.1, ansible-lint 26.11.1, PyYAML 6.0.4 and the npm lockfile
patches. springdoc 3.2.1 runs on swagger-core 3 and Jackson 3, so it no longer brings Jackson 2's
`jackson-datatype-jsr310`; the backend needs none, because its JSON columns are mapped by an
explicit Jackson 3 mapper (REQ-DATA-049, ADR-0417). The markdownlint
`minimatch` override and keycloak-spi's Byte Buddy flag are gone, their drop conditions met; the Guava and OpenTelemetry floors are recorded under *Security floors and
overrides*. Still held, each for its written reason: node-exporter v1.13 (both hosts run the EPEL
package 1.12.1, REQ-OPS-032), PostgreSQL 19 and the arm64 runner label (actionlint 1.7.12 is still
the newest release). Node.js 27 exists only as an alpha. Libraries the Spring Boot BOM manages
follow Boot 4.2.0, the newest release, except for the overrides recorded above.

The 2026-12-06 sweep took every stable release published since: `playwright` 1.65.2,
`checkstyle` 14.5.0 (its `google_checks.xml` is unchanged from 14.4.0), `commonsLang3` 3.22.0,
`plexusUtils` 4.3.0 with plexus-xml 3.1.2 beside it, `resteasy` 7.0.6.Final for the SPI tests,
`shfmt` 3.15.0, Node.js 26.14.0, the lego v5.9.0, blackbox-exporter v0.30.0 and node-exporter
v1.13.1 images, the rebuilt `redis:8-alpine`, `nginx-unprivileged:1.31.10-alpine` and `alpine:3`
digests, `actions/setup-node` v7.2.0, Trivy v0.77.0, Redoc 3.3.0, `ansible-core` 2.22.1,
`community.general` 14.1.0, globals 17.15.0, Prettier 3.10.2, Stylelint 18.2.0, glob 15.0.0
in the override, keycloak-spi's `protobuf` floor 4.36.2 and the lockfile patches. node-exporter
moved because both hosts now run the EPEL package 1.13.1 (REQ-OPS-032). glob 15 drops the
`globStream` the htmlhint command line calls, so `lintHtml` runs HTMLHint through its library API
(`frontend/scripts/lint-html.mjs`). The `protobuf` floor follows the 4.x line the Keycloak 26.8.2
image runs (protobuf-java 4.35.0 with grpc 1.81.0). plexus-utils 4 no longer carries
`org.codehaus.plexus.util.xml`, which the Maven 3 model of CycloneDX and licensee loads; plexus-xml
3.1.2 carries it, and 4.3.0 plus 3.1.2 hold every public class and member of 3.7.0. The SPI tests
run RESTEasy 7 (Jakarta REST 4.0) by @greluc's choice, while Keycloak 26.8.2 itself runs
6.2.19.Final (Jakarta REST 3.1). lego 5.9 defaults to ECDSA P-384 keys, as Let's Encrypt now
recommends; the publish loop names `--key-type EC384` (REQ-OPS-026). The frontend `buildscript`
gained the `commonsLang3` constraint, because OpenAPI Generator's Handlebars otherwise resolves
3.21.0 there while the root build classpath loads 3.22.0. Every floor under *Security floors and
overrides* still raises the version the tools request. Spring Boot 4.2.0, Spring Modulith 2.2.0,
Keycloak 26.8.2, Gradle 9.9.3, the Temurin 27 images and every other action and tool were already
the newest stable release. Not taken: PostgreSQL 19 (19.0 came out on 2026-11-19, Keycloak 26.8.2
supports up to 18, and @greluc chose to wait for 19.1 as the runbook says) and the `mapstruct`
betas. `ubuntu-24.04-arm` is the newest arm64 runner GitHub hosts, and the JWKS and userinfo
clients wait for a Spring Security API (spring-security#19027 is open), not a release; @greluc
chose not to replace them in this sweep.

The 2026-12-14 sweep took every stable release published since: `flyway` 13.14.0, `semver4j`
6.2.0, `springdocOpenapi` 3.3.0, `zstdJni` 1.6.0-2, `resteasy` 7.0.7.Final, keycloak-spi's
`protobuf` floor 4.37.0, `handlebars` 4.6.0, `jackson2` and `jackson2Plugins` 2.23.1, `jackson3`
3.3.1, keycloak-spi's `opentelemetry` floor 1.69.0, `ruff` 0.17.7, Node.js 26.15.0, Gradle 9.9.4,
the Prometheus v3.17.0, redis_exporter v1.100.0 and lego v5.10.2 images, the rebuilt
`postgres:18-alpine`, `redis:8-alpine`, BuildKit, `ubi10:10.3` and
`eclipse-temurin:25-jre-ubi10-minimal` digests, `gradle/actions` v6.5.0, hadolint 2.16.1, ESLint
10.17.0, Prettier 3.10.3, glob 15.0.3 in the override and the npm and pip lockfile patches. nginx
1.31.11 went out on its own as a security fix (#4057); Grafana 13.4.0, Tempo 3.1.2, Alloy v1.22.1
and `github/codeql-action` v4.39.6 came through Dependabot the same day. Spring Boot 4.2.0, Spring
Modulith 2.2.0, Keycloak 26.8.2, the Temurin 27 images, Loki and lokitool 3.7.11, Alertmanager
v0.35.1, blackbox-exporter v0.30.0, node-exporter v1.13.1, postgres-exporter v0.21.1, Trivy
v0.77.0, actionlint 1.7.12, gitleaks 8.30.1, cosign v3.1.6, Redoc 3.3.0, the Ansible collections,
the Python tools and every other action were already the newest stable release. The Compose
ecosystem of Dependabot had reached its limit of five open pull requests, so Prometheus and
redis_exporter came from the sweep, not from Dependabot. GitHub now hosts `ubuntu-26.04-arm`, so
the arm64 hold's revisit condition was met; the label moved in #4058.

The 2026-12-21 sweep took every stable release published since: Spring Boot 4.2.1, `flyway`
13.15.0, `playwright` 1.66.1, `pitestCore` 1.31.0, `errorprone` 2.54.0, Keycloak 26.8.3 (library
and image, a security release), keycloak-spi's `protobuf` floor 4.37.1 and `opentelemetry` floor
1.69.1, `handlebars` 4.6.1, `ruff` 0.17.8, Node.js 26.15.1, PyYAML 6.0.5, TypeScript 7.1.2, glob
15.0.9 in the override, `actions/create-github-app-token` v3.5.0, `github/codeql-action` v4.39.7,
`actions/upload-pages-artifact` v5.0.1, `peter-evans/create-pull-request` v8.1.4, hadolint 2.17.0,
cosign v3.1.7, Redoc 3.4.1, the rebuilt `ubi10:10.3`, `ubi10-micro:10.3`,
`eclipse-temurin:25-jre-ubi10-minimal`, `nginx-unprivileged:1.31.11-alpine`, `debian:trixie-slim`
and `alpine:3` digests and the npm and pip lockfile patches. Keycloak 26.8.3 ships
Guava 33.7.2, which fixes CVE-2026-102554, so the image no longer replaces the bundled Guava
(ADR-0443 Amendment 1). Error Prone 2.54.0 reports `MixedMutabilityReturnType` and
`IfChainToSwitch`; @greluc chose to fix their 54 findings in #4162 first. Alloy's pin follows
the host package (REQ-OPS-032, ADR-0199), and production ran 1.22.1; @greluc chose to take v1.23.0
and upgrade the hosts' package with it. The sweep merged with v1.23.0, but Grafana's RPM repository
still ended at 1.22.1 (last refreshed 2026-12-11, three days before the v1.23.0 release), so
`dnf upgrade` found no package; @greluc chose to set the pin back to v1.22.1 and take v1.23.0 once
the repository carries it. Gradle 9.9.4, the Temurin 27 images, PostgreSQL 18, Redis 8, lego
v5.10.3, the other monitoring images, Trivy v0.77.0, actionlint 1.7.12, gitleaks 8.30.1, lokitool
3.7.11, the Ansible collections and every other action were already the newest stable release.
Keycloak 26.8.4, a further security release published while the sweep sat in the merge queue,
followed in its own pull request; it bundles the same Guava, protobuf-java and grpc as 26.8.3.

Not taken:

- **PostgreSQL 19.0 for `db-backend`.** The full backend suite ran on `postgres:19-alpine`
  (13,086 tests); only the assertions that pin the major failed. postgres_exporter v0.21.1 scraped
  19 as it scrapes 18, losing only the `pg_settings_*` series of the two removed settings, and
  `pg_stat_statements`, `pg_trgm` and `btree_gist` installed. No incompatibility in the release
  notes' migration section touches the stack. @greluc chose to wait for 19.1 all the same: the move
  is a dump-and-restore release that holds back every later promotion until its window, and
  Keycloak 26.8 lists PostgreSQL 18 as its newest, so `db-keycloak` stays on 18 in any case.
- **plexus-xml 4.2.2.** The SBOMs and licensee reports of every module came out identical to
  3.1.2, but plexus-xml 4 depends on Maven 4's XML modules, which exist only as `4.0.0-rc-7`; it
  waits for Maven 4.0.0.
- **Keycloak on Java 27.** Keycloak supports JDK 17, 21 and 25; the image stays on 25
  ([ADR-0443](../adr/0443-keycloak-runs-on-an-image-of-our-own-on-the-java-25-lts.md)).
- **`mapstruct` 1.7.0.** Betas only.

| Entry | Refused proposals | Reason |
|---|---|---|
| `mapstruct` | 1.7.0.Beta1, 1.7.0.Beta2 | Betas only. |
