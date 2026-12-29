# Runtime bases

[REQ-OPS-085](specs/deployment-delivery.md#req-ops-085--reviewed-signed-runtime-bases)
and [ADR-0517](adr/0517-reviewed-runtime-bases.md) govern these two GHCR packages.

| Consumer | Public base under `ghcr.io/krt-profit/` | Contents |
| --- | --- | --- |
| Backend, frontend and ingest | `basetool-base-app` | Temurin Alpine JRE with OS fixes |
| Keycloak runtime and sandbox | `basetool-base-keycloak` | Patched UBI Micro root with the required utilities and runtime user |

Use BuildKit. The `runtime-base` target owns all package management. The application and
Keycloak Dockerfiles name the reviewed multi-architecture indexes literally, by SHA-256.
BuildKit skips the package targets when building those consumers. A release therefore uses
the same OS bytes even if an upstream package mirror changes. The Java application build,
Keycloak distribution and Keycloak JRE keep their independent locks and tests.

## First use

1. Configure the repository-scoped maintenance App for `.github/workflows/base-images.yml`,
   protected `main`, the `maintenance` environment and `schedule` or `workflow_dispatch` only.
   This additional OIDC policy needs no key or protected-tag exception. The App writes only
   the review branch and PR. GitHub's job token publishes the two base packages.
2. Run [Runtime Bases](https://github.com/krt-profit/basetool/actions/workflows/base-images.yml)
   on main. The four builds use the isolated OS target. Require all four platform scans and
   the signing job to pass. During bootstrap both consumers can still use their local OS targets.
3. [GHCR initially publishes packages privately](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry).
   After confirming contents and approval, make just the two packages above public. Leave all
   application packages untouched. The proposal job verifies each public digest without registry
   credentials. If it ran too early, rerun that failed job while the signed candidate is fresh.
   When main has advanced or the evidence is no longer available, dispatch a fresh run.
4. Review the generated PR, including the complete checks below. Only the merge of that PR
   activates the first pair. It removes the local target references from both consumer stages.
   Repository gates compare the submitted lock with the parent commit on PRs and in the queue.
   A new pair must match the merged package recipes. If the recipes changed during review,
   rerun the refresh workflow on main. An unchanged pair permits the recipe update itself.
   An empty lock cannot replace an approved pair.

## Routine checks and patch targets

GitHub Actions runs daily at 03:17 UTC. The check scans all four approved platform digests
for fixed HIGH and CRITICAL findings. A fix, changed package-stage input or seven-day renewal
triggers native amd64 and arm64 builds of the pair. Bootstrap, manual repair and renewal scan
fresh output directly. The workflow reuses an open review when its candidate is still current.
A manual dispatch always produces a fresh proposal. No AI agent, workstation job or routine
operator launch is involved. The maintenance App creates a new signed branch for each proposal
and never rewrites an existing one.

Aim for a review PR within 24 hours of an available critical fix. Dispatch immediately on an
advisory. Daily scheduling is best effort. Registry failures, late vulnerability data and
delayed runners can prevent the target. The owner assesses exposure and pauses publication
until a clean replacement is available. Report fixes that cannot be obtained from the pinned
distro line to the owner for a reviewed upstream update.

| Signal | Owner and action |
| --- | --- |
| Critical fix or failed verification | Repository owner, urgent. Inspect GitHub Actions notifications, block affected publication and dispatch the repair from main. |
| No daily result within 30 hours | Repository owner, high. Check the scheduled workflow and runner access. Dispatch manually, then confirm the next scheduled result. |
| Pending review or age of 7 days or more | Repository owner, warning. Review the proposed pair before the 14-day deadline. |
| Age over 14 days | Repository owner, high. New release and sandbox publication fail. Normal PRs, merges, base repair and existing deployments remain available. |

Release and sandbox jobs check the signed issue time plus fourteen days again immediately before
publishing, including when a failed job runs again or a release reuses an existing image. A retry
cannot extend the deadline. The separate seven-day image reuse limit on main can force a rebuild
without refreshing any OS packages. A superseded main push skips publication and its age check
unless the push includes a release commit.

Subscribe to failed Actions runs and review the workflow summary for the bounded decision
(`current`, `pending`, `bootstrap`, `upstream`, `fix`, `renewal` or `manual`). A missing run
is unknown health. Do not rely on a delivery notification from a job that never ran.

## Review and rollback

- Inspect the two literal `FROM` edits and `docker/base-images.json`. The current record names the
  protected build revision, run and attempt, original plan time, input checksum, two indexes and four
  platform digests. Signing a plan more than a day old requires a fresh run. The previous record must equal the last current record. Reject extra files,
  missing platform coverage or an unrecognized source. Compare the per-platform package changes.
- Download the four `base-<name>-<arch>-<run>-<attempt>` artifacts of that run for review.
  Compare `sha256sum inventory.json sbom.json scan.json` in each with the signed platform record.
  Each OS inventory must be nonempty and the CycloneDX SBOM must contain components. No fixed
  HIGH or CRITICAL finding is accepted. These working copies have 90-day retention. The
  protected lock history and signed image digests remain the durable selection record.
- Run `python3 .github/scripts/refresh_bases.py verify` with Cosign installed. It checks the
  literal pins and signed annotation on both indexes against the exact main workflow and
  GitHub issuer. The proposal job also verifies every platform signature. Require the complete
  normal gates, E2E and both native Keycloak checks before merging. Promotion still performs
  its independent scan of the final images.
- Keep the current and previous indexes, child manifests and signatures out of registry cleanup.
  If a regression requires rollback, use `python3 .github/scripts/refresh_bases.py rollback`
  on a fresh branch. It verifies the previous pair and swaps the two records and pins.
  Submit those three files through a signed PR. An old pair does not bypass the publication
  age limit. For an expired or vulnerable rollback, build a replacement from the reviewed
  last-good recipe. For an incident during initial adoption use the last approved **application**
  release while repairing the bases. Never restore an empty lock.
- A review PR is the only result of automation. A merge, release, promotion and production
  intervention are separate decisions. Production operations require the per-action approval
  in the [host access rules](agents/production-host-access.md).

## Urgent patch drill

Run `python3 .github/scripts/test_runtime_bases.py -v` with the repository's pinned PyYAML
environment after changing the policy and at least quarterly. The offline exercise injects one
fixable CRITICAL report on the fourth platform, checks the refresh decision and manual route,
rejects the wrong run, selects the synthetic pair, and restores the former signed selection.
The same tests check an incomplete index, tampered evidence, stale publication and reproducible
consumer inputs. No package is published and no host or real credential is used. Record a live
bootstrap separately with the run and review PR links.
