# CI identities and release access

[REQ-OPS-077](specs/deployment-delivery.md#req-ops-077--ci-separates-dependency-execution-maintenance-writes-and-release-authority)
and [ADR-0507](adr/0507-ci-trust-boundaries.md) govern these controls.

## Maintenance identity

Register the private GitHub App `basetool-maintenance` in the repository's organization.
Install it only on `krt-profit/basetool`. Grant Contents and Pull requests read/write and the
mandatory read-only Metadata permission. Keep webhooks off. Grant no ruleset exceptions.
Create the `maintenance` environment with a single selected **branch** rule for `main`.
Store the public client ID in the environment variable `MAINTENANCE_APP_CLIENT_ID`.

Configure [GitHub App workload federation](https://docs.github.com/en/enterprise-cloud@latest/actions/how-tos/secure-your-work/security-harden-deployments/workload-federation-in-github-apps)
with one policy per row. Each trusts only GitHub Actions for this repository on branch `main`.
Require the additional claim `environment_node_id` to equal the environment's `node_id` from
`gh api repos/krt-profit/basetool/environments/maintenance --jq .node_id`. Recreating the
environment changes this value. Never widen the trigger set to repair a failed exchange.

| Workflow under `.github/workflows/` | Events | Allowed data |
| --- | --- | --- |
| `base-images.yml` | `schedule`, `workflow_dispatch` | Verified base lock and its two Dockerfile pins (REQ-OPS-085) |
| `dependabot-compose.yml` | `schedule`, `workflow_dispatch` | Independently checked Compose and generated pin substitutions |
| `native-tool-updates.yml` | `schedule`, `workflow_dispatch` | Recomputed publisher pins and validated formatting changes |
| `refresh-versions.yml` | `schedule`, `workflow_dispatch` | Version hint comments only |
| `release-prepare.yml` | `workflow_dispatch` | Four paired CycloneDX reports for the requested version, changelog cut on the trusted runner |

Only the writer runs in the maintenance environment with `id-token: write`. The
[base-image signer](runtime-bases.md) uses OIDC independently for Cosign without that
environment. The base policy also requires `ref_protected=true`. The shared maintenance
action verifies the protected ref, checkout,
App slug and current main tip. If main or a PR head moves, start a new run at the current tip.
Retry a failed artifact transfer by rerunning **all** jobs together. The writer reads only
artifacts of the same run and never executes the proposed toolchain.

Compose discovery schedules a separate `compose-maintenance.yml` call for each pull request.
The caller identity stays `dependabot-compose.yml`. A failed check blocks only that proposal.
Verified follow-ups by either maintenance or release automation are complete. If an open branch
contains mixed commits, review it and request a clean Dependabot recreation before retrying.

Version proposals use the dedicated `chore/refresh-versions` branch. The generator records its
tip or explicit absence before starting Gradle. The writer validates the catalog and uses an
exact Git lease for publication or removal. Keep manual edits on a separate review branch.
A concurrent change fails publication and leaves the new tip intact.

## Cutover and recovery

1. Confirm the installation scope, five policies, branch rule and client ID above. Compare
   `gh api repos/krt-profit/basetool/rulesets` with the reviewed branch and tag settings. The
   maintenance App must have no bypass. Retain the owner's recovery route.
2. Merge through the normal checks and queue. Check that the first successful protected
   maintenance run authenticates as `basetool-maintenance[bot]` and that its proposal reruns
   the required checks. A no-change run without a token exchange cannot prove access.
3. Check that the checkout-free `tag` job in `release-publish.yml` is the only consumer of
   `RELEASE_APP_PRIVATE_KEY`. Keep that secret in the main-only `release` environment.
   After draining old runs and verifying cutover, retire the obsolete Dependabot secret,
   rotate the old release key and reduce the release App to repository Contents write and
   Metadata read. Confirm installation scope and any other consumers before revocation.
   Treat key rotation and permission changes as separate owner operations.
4. On failure pause the affected automation, inspect the failing job, verify the policy
   claims and repair only the affected binding. A reviewed signed manual proposal can go
   through normal PR checks during recovery. Never grant the maintenance identity the
   release exception or copy a release credential into an update job.

Monitor the five workflow conclusions and the first signed commit after each identity change.
Review failed, missed and stale scheduled runs in Actions.
