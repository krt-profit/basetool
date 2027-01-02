# Dependency pins, holds and floors

> **Doc type:** Living reference.

Use this record to decide whether to move a dependency or drop an override. The current version lives in its owning file. A change to a hold, advisory or removal criterion updates this record in the same PR. The [archived dependency sweeps](archive/dependency-sweeps.md) retain the earlier versions and decisions.

| Version source | What it owns |
| --- | --- |
| [Gradle catalog](../gradle/libs.versions.toml) and [conventions](../build-logic/src/main/kotlin/) | JVM libraries, plugins, native build tools, dependency resolution and Java toolchain |
| [Gradle wrapper](../gradle/wrapper/gradle-wrapper.properties) and [root settings](../settings.gradle.kts) | Gradle distribution and opt-in refreshVersions plugin |
| [Application Compose](../docker-compose.yml), [monitoring Compose](../docker-compose.monitoring.yml) and [sandbox Compose](../docker-compose.sandbox.yml) | Image tags and digests, including Keycloak and PostgreSQL. [Generated Quadlet units](../quadlet/systemd/) follow Compose. |
| [Frontend npm manifest](../frontend/package.json) and [Markdown lint tooling](../.github/tools/markdownlint/package.json) | npm overrides and the lockfile in each directory |
| [GitHub workflows](../.github/workflows/), [CI requirements](../.github/requirements/) and [Ansible collections](../ansible/collections.lock.json) | CI release assets, Python tools and host provisioning |

[Dependabot](../.github/dependabot.yml) covers Actions, Docker/Compose images, npm and the locked Python requirements (uv compiles each adjacent `.in` using the flags in the lockfile). Keycloak's library and image move together. refreshVersions proposes Gradle updates; [native tool updates](../.github/workflows/native-tool-updates.yml) handle `ruff`, `shfmt` and `node`. Verify the catalog against Maven Central and the plugin portal on a full sweep because refreshVersions can miss plugin, BOM and catalog entries.

Use the final MapStruct 1.7.0 release in preference to its Beta1, Beta2 and RC1 proposals. Keep the runtime annotations and the processor on one catalog version.

## Held behind upstream

| Entry | Reason | Revisit when |
| --- | --- | --- |
| Alloy 1.22.1 | The 1.23.0 RPM crashes on compressed journal fields on EL10 ([upstream issue](https://github.com/grafana/alloy/issues/8046)). | A stable release includes the [journal fix](https://github.com/grafana/alloy/pull/8129) or equivalent and passes the [RPM check](../monitoring/README.md#alloy-rpm-check) and REQ-OPS-032 rollout checks. |
| `resteasy` | Keep the stable Keycloak-compatible line. Both 8.0.0.Alpha1 and 8.0.0.Alpha2 are previews. | A stable release is compatible with the Keycloak runtime. |
| `postgres:` image major (`docker-compose.yml`, `docker-compose.sandbox.yml`, `TestImages.POSTGRES`, the backend's Testcontainers URL) | The backend uses 19. Keycloak remains on 18 until its support matrix includes 19. Each major upgrade needs a dedicated dump-and-restore release. Digest refreshes continue. [Upgrade procedure](postgres-major-upgrade.md) | Keycloak lists PostgreSQL 19. |
| Pinned JWKS and userinfo HTTP clients | Spring Security's JWKS builder and `DefaultOAuth2UserService` accept only `RestOperations` for the custom TLS client. The frontend's ID-token JWKS and userinfo clients and the ingest's JWKS decoder use `RestTemplate` despite its removal warning (REQ-SEC-024/-087; #3564, #3565). The backend, whose `compileJava` fails on any warning (ADR-0444), fetches its JWK set through `RestClientJwkSetSource` behind Nimbus's cache instead. | Spring Security ships a `RestClient` successor ([spring-security#19027](https://github.com/spring-projects/spring-security/issues/19027)); the backend then moves back to Spring Security's builder and drops `RestClientJwkSetSource`. |

## Pinned to match another component

| Entry | Must match | Check or revisit when |
| --- | --- | --- |
| `lombok` (keycloak-spi only) | Boot-managed Lombok; every module reads the same `lombok.config`. | On a Boot update run `./gradlew :backend:dependencyInsight --configuration compileClasspath --dependency org.projectlombok:lombok`. |
| `keycloak` (keycloak-spi `compileOnly` SPI artifacts) | The runtime image's minor and latest corresponding patch. | Move library and image together; [Keycloak version check](../scripts/check-keycloak-version.py) enforces minor parity. |
| `plexusXml` (an `implementation` dependency of `build-logic/build.gradle.kts`) | The Maven 3 line: CycloneDX's maven-core 3.10 and licensee's maven-model-builder load `org.codehaus.plexus.util.xml`, which plexus-utils 4 no longer carries. plexus-xml 4 is built on Maven 4's `maven-api-xml` and `maven-xml`, which exist only as release candidates; with 4.2.2 the SBOMs and licensee reports came out identical, but the release candidates would join the build classpath. Remove it together with the `plexusUtils` floor, or the XML classes are on the classpath twice. | Maven 4.0.0 is released (then take plexus-xml 4 and compare the SBOMs and licensee reports), or CycloneDX and licensee move to Maven 4. |
| [SPI bytecode target](../keycloak-spi/build.gradle.kts) | The JDK in the Keycloak runtime image. | Inspect the image's JDK before raising `javaRelease`. Newer bytecode cannot be loaded. |
| `checkstyle` | The upstream tag for [google_checks.xml](../config/checkstyle/google_checks.xml). | Re-copy the matching release, strip its XML comments and keep `EmptyCatchBlock.exceptionVariableName` as `^(ignored\|expected\|_)$` in place of `commentFormat` (ADR-0214). |

## Security floors and overrides

| Entry and scope | Reason | Advisories | Drop when |
| --- | --- | --- | --- |
| `jackson-2-bom.version` and `jackson-bom.version` Boot BOM properties (`build-logic`, `basetool.dependency-management-conventions`, values from `jackson2` and `jackson3`) | Override both BOM properties where the dependency-management plugin applies, including support modules. Constraints conflict with the BOM's strict entries; Gradle properties alone are overwritten. Jackson 3 ships in all apps, Jackson 2 only in the backend. | CVE-2026-68497 (GHSA-q4xh-88c3-wmh7), CVE-2026-19032 (GHSA-wjgm-6hv5-3cvf), CVE-2026-83557 (GHSA-gx83-3vf8-gh7j); Dependabot #20, #23, #26; CVE-2026-91776 (GHSA-wv8q-qhhj-9h54), CVE-2026-91777 (GHSA-cxp5-3px4-pw24); Dependabot #33, #35, #36, #37; jackson-core CVE-2026-89425 (GHSA-7hhh-6rmp-j9qf), CVE-2026-89407 (GHSA-p6pp-m3f8-5c89), fixed in 2.21.7 and 3.1.7 | The Boot BOM manages ≥ 2.22.3 and ≥ 3.2.3. |
| `springdocOpenapi` | Caps the per-locale OpenAPI cache under `Accept-Language` and prevents header leakage between requests. | — (not named individually) | Never go below 3.1.1. |
| `protobuf` (keycloak-spi, `platform(libs.protobuf.bom)`) | The Maven graph the SPI compiles and tests against resolves protobuf-java 3.25.1 through Keycloak → vertx-grpc, and that graph is what the dependency submission and Dependabot read; without the floor the scan reports CVE-2024-7254. Skip 5.38.0-RC1. The floor follows the 4.x line the Keycloak image runs (26.8.4 ships protobuf-java 4.35.0 with grpc 1.81.0). The SPI JAR excludes the dependency. | CVE-2024-7254, Dependabot #12 | `keycloak` resolves protobuf-java ≥ 3.25.5 on its own. |
| `jackson2Plugins` (`buildscript` constraint on jackson-databind in the root and the frontend, and a constraint of `build-logic/build.gradle.kts`) | Align Jackson 2 for CycloneDX, node-gradle and OpenAPI Generator on the root and frontend build classpaths with `jackson2`. | CVE-2026-68497, CVE-2026-19032, CVE-2026-83557; Dependabot #22, #25, #28; CVE-2026-91776, CVE-2026-91777; Dependabot #34, #38; CVE-2026-89425, CVE-2026-89407 (jackson-core 2.22.3) | These plugins bring jackson-databind ≥ 2.22.3 themselves. |
| `jackson3` (`buildscript` constraint in the frontend, and a constraint of `build-logic/build.gradle.kts`) | Boot's buildpack plugin brings Jackson 3 onto the build classpath. Keep aligned with the runtime BOM override. | CVE-2026-68497, CVE-2026-19032, CVE-2026-83557; Dependabot #20, #23, #26; CVE-2026-91776, CVE-2026-91777; Dependabot #35, #37; CVE-2026-89425, CVE-2026-89407 (jackson-core 3.1.7) | `springBoot` brings tools.jackson ≥ 3.2.3 itself, with the Boot bump that drops `jackson-bom.version`. |
| `handlebars` (frontend `buildscript` constraint) | OpenAPI Generator brings Handlebars onto the build classpath; generation uses Mustache. `handlebars-jackson2` stays at its last release, which has no advisory. | CVE-2026-55760, Dependabot #15 | `openapiGenerator` brings handlebars ≥ 4.5.2 itself. |
| `plexusUtils` (root `buildscript` constraint, and a constraint of `build-logic/build.gradle.kts`) | Align licensee and CycloneDX across build classloaders; the root classloader wins. plexus-utils 4 no longer carries `org.codehaus.plexus.util.xml`, so `build-logic` adds `plexusXml` (see *Pinned to match another component*); 4.3.0 plus plexus-xml 3.1.2 hold every public class and member of 3.7.0. | CVE-2025-67030, Dependabot #13 | licensee and CycloneDX bring plexus-utils ≥ 4 themselves; then `plexusXml` goes as well. |
| `commonsLang3` (a constraint of `build-logic/build.gradle.kts` and the frontend `buildscript`; the backend and ingest `buildscript` blocks are gone) | Boot buildpack → commons-compress requests a vulnerable version. Match the root and frontend build classpaths so the submitted dependency graph describes the version actually loaded; OpenAPI Generator's Handlebars requests its own version on the frontend classpath. | CVE-2025-48924, GHSA-j288-q9x7-2f5v, Dependabot #19 | `springBoot` brings commons-lang3 ≥ 3.18.0 itself (commons-compress 1.28.0 does). |
| `minimatch` in the frontend and Markdownlint npm locks | Require SHA-512 integrity and at least 11.0.25 for every 11.x copy resolved by ESLint, glob and markdownlint-cli. The lockfile test covers nested packages. | [GHSA-p9q2-3w37-w9wr](https://github.com/advisories/GHSA-p9q2-3w37-w9wr) (CVE-2026-162207) | Retire the version check once both toolchains exclude affected versions through their dependency ranges or stop resolving minimatch 11. |
| `overrides` in `.github/tools/markdownlint/package.json` (`katex`) | markdownlint → micromark-extension-math pulls a vulnerable KaTeX. Regenerate its lockfile with `npm install --package-lock-only`. Keep markdownlint-cli's globbing path clear of cli2 → micromatch → braces (GHSA-vfj7-8cjw-p6xm, stack exhaustion on nested patterns). | GHSA-238p-pmpm-9mq7 (CVE-2026-103923), Dependabot #48; GHSA-r4xh-jqrq-34v2, Dependabot #49; js-yaml `maxTotalMergeKeys` (5.0.0–5.4.0); GHSA-gfr2-rv44-r23c (CVE-2026-111758), Dependabot #53; GHSA-vfgh-jcmw-g37q (CVE-2026-111766), Dependabot #52; GHSA-g3hv-75wg-m249 (minimatch `< 11.0.1`) | markdownlint-cli brings katex ≥ 0.18.2 itself. |
| `guava` (a constraint of `build-logic/build.gradle.kts`, the frontend `buildscript` and every declarable configuration of `basetool.java-conventions`) | Align Guava on the build and Keycloak classpaths; retain the backend's explicit dependency. | GHSA-xxph-c9ww-hj94 | Every tool and Keycloak bring guava ≥ 33.7.2-jre themselves; the backend's own dependency stays. |
| `parsson` (keycloak-spi, dependency constraints) | Keycloak services bring in Parsson through JBoss Log Manager. Constrain the existing compile and test paths to the patched 1.1.x line. The provider JAR contains no Parsson classes. | [CVE-2026-9563](https://github.com/advisories/GHSA-q86x-4w7f-8hrm) | Remove when all three provider compile and test configurations independently select a patched release (at least 1.1.8) or drop Parsson. |
| `opentelemetry` (keycloak-spi, `platform(libs.opentelemetry.bom)`) | Override Keycloak's Quarkus-managed OpenTelemetry for compilation and tests; the provider JAR does not embed it. Applications follow Boot. | CVE-2026-118259 (GHSA-ccrj-gw8r-854m) | `keycloak` resolves opentelemetry ≥ 1.67.0 on its own. |
| `overrides` in `frontend/package.json` (`glob`) | Requires glob ≥ 15.0.14 for HTMLHint. htmlhint 1.9.2 asks for `^13.0.6`, the v13-legacy line. The htmlhint command line calls `globStream`, which glob 15 dropped, so `lintHtml` runs HTMLHint through its library API ([`scripts/lint-html.mjs`](../frontend/scripts/lint-html.mjs)) and never starts that command line; run `lintHtml` and `testLintHtml`. Frontend lint tooling only. | [GHSA-w4g8-mp59-hhc3](https://github.com/advisories/GHSA-w4g8-mp59-hhc3), GHSA-3g3m-2fjr-6pw4 (glob 9.0.0–13.0.6 and 14.0.0–14.0.1) | HTMLHint requires a patched glob version itself. |
| `overrides` in `frontend/package.json` (`htmlparser2`) | postcss-html 2.0.1 asks for htmlparser2 `^9.1.0`, which brings the vulnerable domutils 3. htmlparser2 12 uses domutils 4. Stylelint reads the inline styles of the templates through it; run `lintCssInline`. Frontend lint tooling only. | GHSA-42h4-gpjh-8xhf, Dependabot #72; GHSA-qx47-vpjg-465w, Dependabot #71; GHSA-pvqx-4ghw-x6gp, Dependabot #68 | postcss-html asks for htmlparser2 ≥ 11 itself. |

## Module-specific and tooling pins

| Entry | Reason | Revisit when |
| --- | --- | --- |
| `junit` (keycloak-spi only) | The SPI uses plain Gradle with no Boot BOM. Keep all modules on the same JUnit line as Boot and skip the 6.2.0-M1 preview. | Move together with the Boot bump that moves the managed JUnit. |
| `mockito` (keycloak-spi only) | The SPI has its own Mockito catalog pin. Its Byte Buddy must read the toolchain's class files without the experimental flag; the apps use Boot-managed Mockito. | Keep it at the newest release; its Byte Buddy must read the class-file version of the toolchain. |
| `test-support`, `logging-support`, `technical-support`, `tls-support` | The Spring library convention imports the apps' Boot BOM and overrides; other dependencies use the catalog. | Review when changing the shared library convention. |
| Java toolchain, the JDK of [`setup-jdk`](../.github/actions/setup-jdk/action.yml) and the `eclipse-temurin:27-*-alpine` images | Use the newest stable JDK within its six-month support window. [ADR-0398](adr/0398-the-stack-leaves-the-java-25-lts-for-java-27.md) | JDK 28 ships (March 2027) and a Spring Boot release supports it; Java 29 (LTS) follows in September 2027. |
| `jacoco` (`basetool.coverage-conventions`) | Override Gradle's bundled JaCoCo while it requires experimental support for the toolchain's class files. | Keep it at the newest release; it must read the class-file version of the toolchain. |
| `pitestCore` (`pitestVersion` in `basetool.mutation-conventions`) | The Gradle plugin's bundled ASM can lag the toolchain; PIT ≥ 1.25.6 supports Java 27. | Keep it at the newest release; it must read the class-file version of the toolchain. |
| `googleJavaFormat` | Older google-java-format reflects on a javac method whose return type changed in JDK 25 and fails every file with `NoSuchMethodError`. | Keep ≥ 1.35.0. |
| `node` | The Node Gradle plugin downloads a native runtime. The native-tool workflow updates both verification entries (REQ-OPS-059). | Move to the next active LTS line by hand; the exchange-docs workflow's `setup-node` major moves with it. |
| pitest `addJUnitPlatformLauncher` (`build-logic`, `basetool.mutation-conventions`) | Keep the detached launcher probe off. It omits the Boot BOM and produces a false dependency graph. The real test runtime classpath already supplies the Boot-managed JUnit Platform launcher (Dependabot #40–#46). | A pitest module's test runtime classpath loses the launcher. |
| refreshVersions plugin (`settings.gradle.kts`) | Declared `apply false` so it still resolves, stays pinned and stays in the dependency verification metadata; applied only with `-PrefreshVersions` because it is not configuration-cache compatible. | Bump by hand. |
| `ubuntu-26.04-arm` in [`.github/actionlint.yaml`](../.github/actionlint.yaml) | The arm64 jobs of the promotion, release, Keycloak and sandbox image workflows run on `ubuntu-26.04-arm`, the newest arm64 image GitHub hosts. actionlint 1.7.12 knows only the 22.04 and 24.04 arm64 labels, so the config lists this GitHub-hosted label beside them. | An actionlint release knows `ubuntu-26.04-arm`; then the config file goes. |

## Deliberate exclusions
| Where | Excluded | Reason | Revisit when |
|---|---|---|---|
| backend `spring-boot-starter-data-jpa` | `org.springframework:spring-aspects`, `org.aspectj:aspectjweaver` | Licence, not size (ADR-0197): the AspectJ jar is `EPL-2.0 AND BSD-3-Clause AND Apache-1.1` with no GPL secondary licence and may not ship in a GPL-3.0-only image. Nothing uses AspectJ; the proxy-based advisors (`@Transactional`, `@PreAuthorize`, `@Cacheable`, `@Async`, `@Scheduled`) work without it. `:backend:licensee` refuses EPL-2.0 if a new path brings it back. | Never, while the images are GPL-3.0-only. |
| backend, frontend, ingest `spring-boot-starter-opentelemetry` | `io.micrometer:micrometer-registry-otlp` | It would switch on Boot's OTLP metrics push to a localhost default endpoint in every environment. Metrics are Prometheus pull only (REQ-OBS-005). | Metrics export moves to OTLP. |

## Pins outside Dependabot

| Pin | Version and checksum source | How it moves |
| --- | --- | --- |
| `TRIVY_VERSION` | [Release images](../.github/workflows/release-images.yml), [promotion](../.github/workflows/promote.yml), [scan](../.github/workflows/vulnerability-scan.yml), [sandbox](../.github/workflows/sandbox-images.yml) | Passed as `version` to `aquasecurity/trivy-action`, which otherwise installs its own default: v0.70.0 in action v0.36.0, affected by CVE-2026-55092 (GHSA-mcj4-mphf-j9ff), CVE-2026-54448 (GHSA-q3fv-x8vg-qqm4) and CVE-2026-63328 (GHSA-8rc5-4fr6-64pw). Dependabot bumps the action, never this value. Bump on a Trivy release, all four together. |
| `ACTIONLINT_VERSION`, `ACTIONLINT_SHA256` | [Repo lint](../.github/workflows/repo-lint.yml) | The `actionlint_<version>_linux_amd64.tar.gz` release asset and its SHA-256 from the release's checksums file. |
| `HADOLINT_VERSION`, `HADOLINT_SHA256` | [Repo lint](../.github/workflows/repo-lint.yml) | The `hadolint-linux-x86_64` release asset and its SHA-256 from the release's `checksums.sha256`. |
| `GITLEAKS_VERSION`, `GITLEAKS_SHA256` | [Commit gates](../.github/workflows/commit-gates.yml) | The `gitleaks_<version>_linux_x64.tar.gz` release asset and its SHA-256 from the release's checksums file. |
| `REDOC_VERSION`, `REDOC_INTEGRITY` | [Exchange docs](../.github/workflows/exchange-docs.yml) | The `redoc` npm tarball, fetched with `npm pack`; the integrity is its registry `dist.integrity` (sha512). `check_exchange_reference_render.py` opens the built page in the workflow, so a release that no longer renders fails the pull request. |
| `COSIGN_RELEASE` | [Release](../.github/workflows/release-images.yml), [stable promotion](../.github/workflows/promote.yml), [testing promotion](../.github/workflows/promote-testing.yml), [verify action](../.github/actions/verify-one-release/action.yml), [controller publisher](../.github/workflows/ansible-controller.yml), [runtime bases](../.github/workflows/base-images.yml), [sandbox](../.github/workflows/sandbox-images.yml), [repository checks](../.github/workflows/repo-lint.yml), [host role](../ansible/roles/basetool_host/defaults/main.yml) | Passed as `cosign-release` to `sigstore/cosign-installer`, which verifies that release's signature with its own bootstrap cosign. Dependabot bumps the installer, never this value. Update all Cosign pins together. The host takes the `cosign-linux-amd64` SHA-256 from the release's `cosign_checksums.txt`. |
| `LOKITOOL_VERSION`, `LOKITOOL_SHA256` | [Loki rule checker](../scripts/check-loki-rules.sh), [monitoring Compose](../docker-compose.monitoring.yml) | The `lokitool-linux-amd64.zip` asset of the grafana/loki release and its SHA-256 from the release's `SHA256SUMS`. Keep the version equal to the `grafana/loki` image in `docker-compose.monitoring.yml`, so the rules are linted with the LogQL parser the server runs. lokitool replaced the archived cortex-tools; `grafana/mimirtool` lints Mimir rules only. |
| `RUNNER_IMAGE` | [Loki rule checker](../scripts/check-loki-rules.sh) | The sealed container (`--network none`) lokitool runs in. Re-resolve the `alpine:3` index digest with `docker buildx imagetools inspect`. |
| `TEMURIN_VERSION`, `TEMURIN_LINUX_X64_SHA256` | [Setup action](../.github/actions/setup-jdk/action.yml) | The `OpenJDK27U-jdk_x64_linux_hotspot_<version>.tar.gz` asset of the adoptium/temurin27-binaries release. Moves by hand with the `eclipse-temurin:27-*-alpine` digests: [moving the JDK of CI](#moving-the-jdk-of-ci) (REQ-OPS-034, ADR-0208 Amendment 3). |
| Ansible controller | [Collection lock](../ansible/collections.lock.json), [Python base](../ansible/controller.Dockerfile), [tools](../.github/requirements/ansible-lint.txt) | Follow the [controller procedure](#ansible-controller) for every update. |

### Ansible controller

The [controller](../ansible/README.md#checking-the-role-and-obtaining-a-controller) uses
the [Ansible 15.1.0 wheel on PyPI](https://pypi.org/project/ansible/15.1.0/#files)
as a source archive. Only the locked collections' runtime files, manifests and licenses
enter the image. Its other collections and Python dependencies are excluded. The separate
[`ansible-lint.txt` lock](../.github/requirements/ansible-lint.txt) supplies the Python
dependencies. The supported Linux/amd64 controller uses Python 3.15, ansible-core 2.22.1
and ansible-lint 26.11.1. Update this combination with the lock and the pinned base.

1. In a review branch, select an independently verified wheel and record its SHA-256 and
   version in `ansible/collections.lock.json`. Review the upstream source changes and the
   release commit for every direct and transitive collection. Keep the immutable source
   link, version and SHA-256 of the wheel's `MANIFEST.json` together.
2. Compare **every** installed `plugins/` and `meta/` file to the corresponding Git tree
   at those commits. The initial comparison covered 867 files. Record results in the pull
   request. A mismatch or a missing file blocks the update. Verify licenses too, resolving
   upstream license symlinks to `COPYING`. Never regenerate pins automatically from a registry.
3. Check core compatibility in each `meta/runtime.yml`. Review the Python base digest and
   tool lock. Keep the Cosign release in [the publisher](../.github/workflows/ansible-controller.yml)
   aligned with the release workflows. Run `bash ansible/controller.sh check` on a fresh builder.
4. After merge, check the signed image digest and the build attestation in the publisher run.
   Use the digest with the same controller input files. For rollback, select the reviewed
   earlier checkout with its corresponding signed digest.

### Verifying CI tools

**Python.** Change the reviewed direct pin in the relevant [input](../.github/requirements/)
and rerun the exact `uv pip compile` command from its lock header. Review the resolved versions
and wheel hashes together. Run the [installer](../.github/actions/setup-python-tools/install.py)
with CPython 3.15, a profile (`pyyaml`, `zizmor` or `edge`) and a new destination. Run
`.github/scripts/test_ci_tools.py` with that environment's Python for the `pyyaml` profile.
The edge test uses an unprivileged user in its pinned [Python image](../scripts/check-edge-firewall.sh)
and combines the PyYAML and Jinja2 locks. Move the image index digest, the setup action's
interpreter, the runtime assertion and all affected lock headers together on a minor upgrade.
Review a new `actions/setup-python` commit before replacing its full SHA.

**Native tools.** Use a clean checkout and a signed-in GitHub CLI with
[`gh release verify-asset`](https://cli.github.com/manual/gh_release_verify-asset) and
[`gh attestation verify`](https://cli.github.com/manual/gh_attestation_verify), plus `gpgv`.
Run `python3 .github/scripts/native_tool_updates.py --selftest` and
`python3 .github/scripts/test_native_release_evidence.py`. Run
`python3 .github/scripts/native_tool_updates.py propose` in the update worktree.
Review the release notes, both platform digests and the catalog diff before running Gradle.
Apply the same checks to a manual move, including a Node.js major change.

| Publisher | Required evidence for Linux and Windows x86-64 |
| --- | --- |
| Ruff | Match both archives against their published digests and the tagged GitHub release attestation. Require SLSA v1 provenance from `astral-sh/ruff/.github/workflows/release.yml`. |
| shfmt | Match both binaries against their published digests and the signed GitHub release attestation for the exact `mvdan/sh` tag. This proves release membership only. |
| Node.js | Verify `SHASUMS256.txt.asc` with `gpgv` and the pinned active keyring. Compare the authenticated text with `SHASUMS256.txt` before using its platform digests. |

For a Node.js key rotation, compare the [active release keys](https://github.com/nodejs/release-keys)
and their fingerprints with the [Node.js release team](https://github.com/nodejs/node#release-keys).
Check additions and removals, then pin the reviewed commit and keyring SHA-256 together in
[`native_release_evidence.py`](../.github/scripts/native_release_evidence.py). Repeat the
signature check on a current release. If a signer cannot be confirmed, keep the current pins.

When evidence is missing, inspect the failing job and retry transient errors. The weekly
updater has no checksum-only switch. A checksum from the same channel alone requires a
separate owner-approved exception before a manual update. Record the tool, version,
platform digests, missing evidence, compensating checks, reviewer and expiry in the decision
and link it from the pin change. An exception never weakens subsequent automatic updates.
JDK changes follow the separate [Temurin procedure](#moving-the-jdk-of-ci).

### Moving the JDK of CI

The JDK of CI has the same release as the `eclipse-temurin:27-*-alpine` images. Nothing checks that,
and the images move in two Dependabot pull requests, one for `docker/app` and one for
`docker/keycloak-server`. So a new release goes into one pull request made by hand that moves all of
them, `TEMURIN_VERSION` and `TEMURIN_LINUX_X64_SHA256` included; close the two of Dependabot. A new
digest can also be a rebuild with the same JDK, which leaves the pin as it is.

1. **Read the release from the image**, `JAVA_VERSION` in its configuration:
   `docker buildx imagetools inspect <image>@<digest> --format '{{json .Image}}'`. A new major version
   also changes the repository and the file name in the action.
2. **Check the archive's `.sig` with the Adoptium key**, fingerprint
   `3B04D753C9050D9A5D343F39843C48A565F8F04B`
   ([Adoptium's own publication](https://adoptium.net/installation/gpg-verification/)), and take the
   SHA-256 of that checked file. The `.sha256.txt` beside the archive shows only a damaged download,
   because whoever can replace one asset can replace the other. The `digest` and `updated_at` GitHub's
   API names for the asset show whether it was replaced after the release.
3. **Take no release published after 2026-12-24 until Adoptium has said whether that key leaked** in the
   incident of that day; this holds for the image digests too. The owner decides about an exception.
4. **A different fingerprint without an announcement means stop.** Confirm a new key with a second source
   outside Adoptium's site and API, because whoever controls those can swap the published fingerprint: a
   security announcement of the Eclipse Foundation, a release of `actions/setup-java` that bundles the
   new key, or a signature of the old key on the new one, which counts only if the old key did not leak.
   After a leak accept only the new key, and only an archive signed again with it.

## Proposals refused on the 2026-09-28 sweep

[Recorded dependency sweeps and refused proposals](archive/dependency-sweeps.md)
