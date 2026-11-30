# ADR-0423 — The licence page lists the libraries the images carry

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** @greluc
- **Related:** spec REQ-UI-021 · amends ADR-0197 · ADR-0422 · `build-logic`
  (`ShippedLicenseReport`, `basetool.licensee-conventions`) · `frontend/build.gradle.kts`
  (`generateOssLicenses`)

## Context

ADR-0197 builds `/licenses` from each shipped module's Licensee report, and Licensee reads the
module's `runtimeClasspath`. That classpath is not what the application images carry. Spring Boot
packs `BOOT-INF/lib` from the runtime classpath without the `developmentOnly` and
`testAndDevelopmentOnly` dependencies and without every jar whose manifest declares a
`Spring-Boot-Jar-Type` of `dependencies-starter` or `development-tool` (Boot 4.2's
`JarTypeFileSpec`); the Dockerfile's `extract` then leaves the `spring-boot-jarmode-tools` jar
behind, so `/app/lib` holds exactly the remaining third-party jars plus the project's own libraries.

On v1.27.3 the page listed 26 entries no image carries: `spring-boot-devtools`, 23 Spring Boot
starter jars, and the multiplatform root coordinates `com.squareup.okhttp3:okhttp` and
`com.squareup.okio:okio`, whose `-jvm` variants are the jars that ship. The page says it lists
what ships, and the over-listing made that untrue. Nothing failed either when a jar shipped without
a Licensee entry; the page was complete only because both lists came from the same graph.

## Decision

We will build the library rows from what each deliverable packs, and fail the build when a packed
jar is missing from the report.

1. **Every shipped module exports a `shippedLicenseReport`** through the consumable
   `ossLicenseReportElements` variant, in place of the copy of its Licensee report. It keeps the
   Licensee entries of the external libraries the deliverable packs, in Licensee's JSON shape.
2. **What a deliverable packs** is, for a module with the Spring Boot plugin, every external module
   `productionRuntimeClasspath` resolves except a jar whose `Spring-Boot-Jar-Type` is
   `dependencies-starter` or `development-tool`; for any other module (`keycloak-spi`) it is the
   module's `runtimeClasspath`. The jar-type rule copies Boot's own and lives in
   `ShippedLicenseReport.BOOT_UNPACKED_JAR_TYPES`.
3. **A packed library without a Licensee entry fails the task** and with it the frontend's build,
   so the page can no longer leave out a jar that ships.
4. **The Licensee gate is unchanged.** It keeps checking the whole `runtimeClasspath`, so a
   development-only dependency still has to carry an allowed licence.

## Consequences

- The page lists 225 libraries instead of 251 for the same build; nothing that ships disappears.
  Checked against boot jars built from the tree: each report equals `BOOT-INF/lib` minus the
  project's own libraries and `spring-boot-jarmode-tools`.
- A Spring Boot release that changes which jar types it leaves out, or how `bootJar` assembles its
  classpath, needs `BOOT_UNPACKED_JAR_TYPES` re-read against the new plugin. A missed addition
  fails the build (a packed jar Licensee did not report); a missed removal over-lists silently.
- The frontend build resolves each Boot module's `productionRuntimeClasspath` and reads the
  manifests of its jars, which `bootJar` resolves anyway.

## Alternatives considered

- **Read the built boot jars.** Exact, but the frontend's resources would depend on the frontend's
  own boot jar, a cycle, and every page build would assemble all three applications.
- **Filter the starters by name** (`spring-boot-starter*`) — rejected: it misses a starter of
  another group, and `development-tool` is a manifest property, not a name.
- **Keep listing the runtime classpath and say so on the page** — rejected: the notice is owed for
  what is distributed, and a list that includes unshipped jars invites the reading that the shipped
  ones were checked against something less than the images.
