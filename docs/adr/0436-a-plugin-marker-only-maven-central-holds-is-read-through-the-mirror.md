# ADR-0436 — A plugin marker only Maven Central holds is read through the mirror

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** @greluc
- **Related:** spec [`deployment-delivery.md`](../specs/deployment-delivery.md) (REQ-OPS-046,
  REQ-OPS-034) · amends [ADR-0401](0401-maven-central-is-read-through-googles-mirror-first.md)
  (decision 2) · ADR-0275 · ADR-0208

## Context

ADR-0401 put Google's Maven Central mirror in front of every repository block and kept every plugin
marker on the Gradle Plugin Portal, because the portal's generated markers are the bytes the
committed checksums pin.

The licensee plugin (`app.cash.licensee`, 1.14.1) is published to Maven Central only, marker
included. The portal does not host that marker: it answers `303 See Other` and redirects to
`repo.maven.apache.org`. Since the plugin joined `build-logic` on 2026-11-30, every build that
resolves `build-logic` from a cold cache asks Central for it again. That is the path ADR-0401 closed.

Between 2026-11-30 and 2026-12-03, eleven failed runs on `main` ended in a Central `429` on this
marker: the Vulnerability Scan five times, Sandbox Images three times, CodeQL twice and Repo Lint
once. Gradle then disabled the portal for the rest of the build. Every other marker of
`:build-logic:compileClasspath` failed with it.

The Vulnerability Scan's SBOM job failed in this way and uploaded none of the `trivy-deps-*`
analyses. GitHub's tool status page marked all 19 Trivy configurations "Workflow runs failing", and
the Security overview showed "Trivy is reporting errors".

Every other marker in the catalogue is hosted by the portal itself (`200`), checked on 2026-12-03.
The mirror holds the licensee marker, and its SHA-256 equals the one committed in
`gradle/verification-metadata.xml`.

## Decision

1. **The mirror's content filter excepts the licensee marker.** Each of the four declarations reads
   `content { excludeModuleByRegex(".*", "(?!app\\.cash\\.licensee\\.gradle\\.plugin$).*\\.gradle\\.plugin") }`.
   The mirror answers that marker. Every other marker still comes from the portal, as decision 2 of
   ADR-0401 says.
2. **The order and the fallbacks stay as ADR-0401 set them.** If the mirror lacks a new licensee
   version, it answers `404`. The portal then redirects to Central, as before.
3. **A plugin added later whose marker only Central publishes joins the exception.** Check for one by
   requesting its marker from `https://plugins.gradle.org/m2/` without following redirects. A `303`
   to `repo.maven.apache.org` means the portal does not host it.

## Consequences

- A cold resolution of `build-logic` fetches nothing from `repo.maven.apache.org`. On 2026-12-03 a
  `help` run from an empty Gradle user home got the licensee marker from the mirror and every other
  marker from the portal, under the strict verification metadata.
- No coordinate and no checksum changed, so `gradle/verification-metadata.xml` needs no
  regeneration. The portal's redirect served Central's bytes, and the mirror serves the same bytes.
- The exception names one module in four places. A rename of the plugin's id or a move of its
  marker to the portal means editing all four, the same as the mirror URL itself (ADR-0401).

## Alternatives considered

- **Let the mirror answer every marker.** For a plugin that also publishes its marker to Central,
  the mirror's bytes differ from the portal's committed ones (ADR-0401, decision 2). A version the
  mirror does not have yet would then come from the portal and fail verification.
- **An `exclusiveContent` block that sends the licensee marker only to the mirror.** This adds a
  fifth mirror declaration to each settings file, and there is no fallback while the mirror lags
  behind a new release.
- **Depend on `licensee-gradle-plugin` directly instead of its marker.** This fixes `build-logic`
  only. It also breaks the one pattern every plugin in `build-logic/build.gradle.kts` follows, and it
  still leaves the marker exposed to any build that applies the plugin by id and version.
- **Re-run the failed jobs.** The block hits shared runner addresses again and again. The scan would
  stay red until someone noticed.
