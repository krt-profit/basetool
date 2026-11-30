# ADR-0422 — The licence page also lists the third-party layers of the public sandbox images

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** @greluc
- **Related:** spec REQ-UI-021 · amends ADR-0197 · `frontend/oss-bundled-components.json` ·
  `docker-compose.sandbox-build.yml` · `.github/workflows/sandbox-images.yml` ·
  [`docs/exchange/sandbox.md`](../exchange/sandbox.md)

## Context

ADR-0197 lists on `/licenses` every runtime library of the four shipped modules and, from the
hand-kept `frontend/oss-bundled-components.json`, the Lato font and the Temurin JRE and Alpine
layers of the application images. It keeps Keycloak, PostgreSQL, Redis and the monitoring stack out
of scope as "separate programs we do not build or ship".

A check of the page against the published images on 2026-11-30 (v1.27.3) found:

- **Every third-party jar of the backend, frontend and ingest images is listed**; the only jars in
  `/app/lib` without a row are the project's own `logging-support` and `technical-support`.
- **`sandbox-images.yml` publishes four public images**, and one of them,
  `basetool-sandbox-keycloak`, is built `FROM quay.io/keycloak/keycloak:26.8`. It carries a
  complete Keycloak distribution, the Red Hat build of OpenJDK 21 it runs on and the Red Hat
  Universal Base Image 9 Micro layer. The project builds and publishes that image, so the
  out-of-scope sentence of ADR-0197 does not hold for it. Its OCI label declares `GPL-3.0-only`.
  The application, config and provider images do not answer an anonymous pull; the sandbox images
  are the ones anybody can receive.
- **The Alpine row names three of the licences in the layer.** The layer also holds
  GPL-3.0-or-later (coreutils), LGPL-2.1-or-later, LGPL-3.0-only, MPL-2.0, the DejaVu fonts'
  Bitstream-Vera licence and further permissive licences.
- **The maintenance page carries a fourth Lato copy** under `docker/maintenance/static/fonts/`, with
  its `OFL.txt`, outside the roots `OssBundledComponentsTest` scans.
- **The backend jar carried the Java, Spring, PostgreSQL and GPLv3 logos** under
  `META-INF/resources/logos/`, referenced nowhere and labelled with the project's own GPL header.
  The frontend's copies were already gone (REQ-UI-019).
- **Nothing ties a bundled row to the image it describes.** A base-image bump leaves the hand-kept
  version text behind without any failure, and a module name without a `licenses.module.*` label
  renders as a `??…??` chip.

## Decision

We will list the third-party layers of every image the project publishes, the public sandbox images
included, and pin the hand-kept rows to the Dockerfiles.

1. **The sandbox Keycloak image is listed.** `oss-bundled-components.json` gains Keycloak
   (Apache-2.0), the Red Hat build of OpenJDK 21 (GPL-2.0 with Classpath exception) and the
   Red Hat UBI 9 Micro layer (per package, redistributable under the UBI EULA), each with the
   module `sandbox-keycloak` („Sandbox-Keycloak“). The sandbox backend, frontend and ingest images
   carry the same jars and base layers as the application images, so their rows already cover them.
   The image's own notice files (`/opt/keycloak/LICENSE.txt`, `/usr/share/licenses`) stay where
   upstream puts them.
2. **The sandbox Keycloak image's OCI label reads `Apache-2.0 AND GPL-3.0-only`**: Keycloak plus
   the project's provider and theme.
3. **The Alpine row names every licence family found in the layer**, behind "incl." and the link to
   Alpine's package index, which stays the per-package source.
4. **The maintenance page is a place Lato ships** (`maintenance`, „Wartungsseite“), and its font
   directory is one of the roots `OssBundledComponentsTest` scans for `OFL.txt`.
5. **A bundled row is pinned to its image.** Every image reference a row names in its version —
   `eclipse-temurin:27-jre-alpine`, `quay.io/keycloak/keycloak:26.8` — must be a `FROM` of
   `docker/app/Dockerfile` or `docker/sandbox/keycloak/Dockerfile`; a tag bump fails
   `OssBundledComponentsTest` until the row moves with it. The rows name the tag, not the digest, so
   `check-keycloak-version.py` (REQ-OPS-040) counts the list among the files that name the image
   rather than pin it, and a digest-only bump leaves the list alone.
6. **Every module chip has a label**: `OssLicenseCatalogTest` fails when a module of the generated
   report has no `licenses.module.*` entry in the German or the English bundle.
7. **Unused third-party artwork is deleted, not listed.** The four logos leave the backend jar.

## Consequences

- The page names everything a recipient of a published image receives, and the sandbox's own
  frontend serves the same page to the developers who pull the sandbox.
- A Dependabot bump of a pinned base-image tag needs the bundled row updated in the same pull
  request. A digest-only bump does not, because the rows name the tag.
- The production page shows three rows that ship only in the sandbox; the chip says where.
- ADR-0197's open question stays open and now applies to a public download: whether naming the
  Alpine and UBI layers and linking their package sources satisfies GPL-2.0 §3 for the GPL packages
  in them, or whether a written offer is also needed, has not been assessed by anyone qualified.
- Upstream services the host runs beside the images (PostgreSQL, Redis, the monitoring stack) stay
  out of scope: the project neither builds nor publishes them.

## Alternatives considered

- **A separate notice in the sandbox documentation** — rejected: a second, hand-kept list beside
  the generated page is the drift ADR-0197 rejected, and the sandbox frontend already serves
  `/licenses`.
- **Rely on the notice files inside the Keycloak image** — rejected: they satisfy Apache-2.0 §4 on
  their own, but the page already lists the Temurin and Alpine layers on the same footing, and a
  page that lists some published base layers and not others reads as complete when it is not.
- **List the Keycloak distribution's bundled libraries one by one** — rejected: they are Keycloak's
  dependencies, not ours, carry their own licence files in the image, and no build of ours resolves
  them.
