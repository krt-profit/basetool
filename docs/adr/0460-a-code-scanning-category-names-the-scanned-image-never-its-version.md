# ADR-0460 — A code-scanning category names the scanned image, never its version

- **Status:** Accepted
- **Date:** 2026-12-17
- **Deciders:** @greluc
- **Related:** REQ-OPS-054 · REQ-OPS-024 ·
  [ADR-0325](0325-dependencies-are-checked-against-the-github-advisory-database.md) ·
  [ADR-0155](0155-vulnerability-findings-are-advisory-at-build-and-blocking-at-promotion.md) ·
  [`vulnerability-scan.yml`](../../.github/workflows/vulnerability-scan.yml) ·
  [`release-images.yml`](../../.github/workflows/release-images.yml)

## Context

The runtime image scan of `vulnerability-scan.yml` uploaded each pinned image's fixed `HIGH,CRITICAL`
findings as SARIF under the category `trivy-image-<name>-<tag>`. GitHub keeps an alert open while
the latest analysis of any configuration on `main` still reports it, and a configuration is the
uploading workflow job together with its category. A configuration that receives no more uploads
keeps its last result for good, so every tag bump left one behind with its alerts open. On
2026-12-17 seven of them (Grafana 13.3.2, lego v5.8.1, Prometheus v3.16.0, Tempo 3.1.1, the
blackbox and Redis exporters, upstream Keycloak 26.8) held 34 of the 284 open alerts, and more were
hidden behind current ones: an NGINX `busybox` alert was still held by the `1.31.10-alpine`
configuration. A digest change under the same tag kept its configuration (the alert instances
name one configuration across the bump), so the tag in the category is what split them.

The Trivy step of `release-images.yml` also set no `limit-severities-for-sarif`, so its SARIF
carried every severity although REQ-OPS-024 has the Security tab and the promotion gate count the
same `HIGH,CRITICAL` findings: five `MEDIUM`/`LOW` alerts on the Keycloak image were open.

## Decision

1. **A runtime image's category is `trivy-image-<repository>`**: the last path segment of the
   image reference, without tag or digest (`trivy-image-grafana`, `trivy-image-postgres`). A tag
   or digest bump uploads into the same configuration. The listing rejects duplicate targets.
   Only the backend and Keycloak database units may pin different images of `docker.io/postgres`.
   In that case `db-keycloak.container` keeps `trivy-image-postgres` and `db-backend.container`
   uses `trivy-image-postgres-backend`. The cluster role keeps the two sets of findings separate
   across version changes. A shared pin has a single scan under `trivy-image-postgres`.
2. **A category no unit pins any more is retired by an empty upload.** `workflow_dispatch` of
   `vulnerability-scan.yml` takes `retire_categories`, a space-separated list, on protected `main`.
   Every other ref runs read-only scans and refuses retirement. Each listed category
   becomes a matrix leg of the same `scan-runtime-image` job that uploads a Trivy SARIF with no
   results, so the upload lands in the stale configuration itself and closes its alerts as fixed,
   history kept. A name outside `trivy-image-*` or the category of a pinned image is refused.
3. **The release images' SARIF carries `HIGH,CRITICAL` only** (`limit-severities-for-sarif`), the
   threshold of the promotion gate.

## Consequences

- A bump no longer orphans alerts: a finding the new version fixes closes on the next `main` push.
- The rename leaves the tag-named configurations stale once; one dispatch listing them retires
  them. A unit that drops an image repository needs the same dispatch, or its configuration keeps
  its alerts open and shows as stale on the tool status page.
- An alert closed by retirement reads *fixed*; for a retired image that means it no longer runs.
- When both database units share a pin again, verify the shared scan on protected `main` before
  retiring `trivy-image-postgres-backend` through the same dispatch.
- Release-image alerts below `HIGH` close on the next build of their image.
- GitHub occasionally marks a SARIF that uploaded and processed as an analysis with
  `Unknown Error` (fourteen since 2026-09, in both workflows); the next upload of that category
  supersedes it. The upload action refuses a second upload per job and category, so there is no
  retry inside the job.

## Alternatives considered

- **Delete stale configurations on the tool status page.** A manual step per configuration in the
  web UI, recorded nowhere in the repository.
- **Find stale categories through the API on every run.** The analyses of `main` hold some 15,000
  Trivy analyses with no category filter, and an open alert names only its most recent instance,
  which hides a stale configuration behind a current one.
- **Dismiss the orphaned alerts.** It hides findings instead of tracking the images that run.
