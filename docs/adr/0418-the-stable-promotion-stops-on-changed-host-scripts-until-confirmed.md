# ADR-0418 — The stable promotion stops on changed host scripts until the role run is confirmed

- **Status:** Accepted · narrowed for 1.31.0 by [ADR-0522](0522-inactive-testing-host-for-1-31-0.md) and for 1.31.1 by [ADR-0530](0530-release-1-31-1-checks.md)
- **Date:** 2026-11-30
- **Deciders:** @greluc
- **Related:** spec REQ-OPS-045 · amends ADR-0247 · ADR-0188 · runbook `docs/deployment.md` →
  *Before a promotion: the host scripts*, *Promoting to production*

## Context

ADR-0247 made a release carry the hashes of the host scripts, made every host compare its own copies
with them, and made the comparison before a promotion a mandatory runbook step: a mismatch blocks the
promotion until the role has run from the release's tag. The step itself is a command an operator
runs by hand; `promote.yml` neither performs nor mentions it.

On 2026-11-30 v1.27.3 was promoted to `:stable` while both hosts still had the v1.27.2 copy of
`lib/deploy-observability.sh`, an apply-path script. `promote.yml` moved `:testing` along, both
hosts' `deploy.sh` refused the release on every tick with `HOST SCRIPTS:`, and `DeployFailed` mailed
as critical until the role was run. Nothing broke — the host guard did its job — but the mandatory
step was skipped, and the only signal was the alert after the fact.

The workflow cannot reach the hosts, so it cannot see what they have installed. It can see the two
releases: the config image of `:stable` and the config image of the promoted version each carry
`/config/host-scripts.sha256`, the manifest the hosts compare against.

## Decision

We will make `promote.yml` compare the two manifests before the approval and stop on a change unless
the operator confirms the role run.

- **A `host-scripts` job** runs after the input validation, beside the vulnerability scan, and the
  `approve` job needs it. It reads `/config/host-scripts.sha256` from `basetool-config:stable` and from
  `basetool-config:<version>` and runs `scripts/host-scripts-manifest.sh compare`.
- **`compare`** prints one `changed|added|removed <path>` line per path and exits 0 when no path
  changed or was added, 1 when one did, and 2 when a manifest is missing, empty or malformed.
- **On exit 0 the promotion goes on.** A path that only leaves the release is named in the run
  summary; the role's `scripts` tag removes it on its next run, and no host refuses for it.
- **On exit 1 or 2 the job writes the files and the role commands for production and testing into
  the run summary and fails**, unless the run was dispatched with `host_scripts_installed: true`, the
  operator's confirmation that the role ran from the version's tag on both hosts. With the
  confirmation it warns and the promotion goes on; the approval record repeats it.
- **Every change counts**, not only the apply path: the runbook step already blocks on any differing
  file, and a changed collector left uninstalled raises `HostScriptDrift` on the next tick.
- **`promote-testing.yml` stays as it is.** Testing has no users, and a refusal there is the early
  signal the testing host exists for.

## Consequences

- **Easier:** the skipped step from 2026-11-30 cannot happen silently. The operator sees the files and
  the exact commands on the run page before approving, and an unconfirmed promotion stops before
  `:stable` or `:testing` move.
- **Harder / costs accepted:** a release that changes a host script is dispatched twice, or once with
  the confirmation after the role run. The confirmation is a statement, not a check: the workflow
  trusts it, and the host guard of ADR-0247 stays the enforcement. A rollback promotion to an older
  version names the scripts the older tag holds and needs the same confirmation, which matches the
  host refusing it without `--force`.
- **Not covered:** a host that drifted from `:stable` on its own (a hand edit, a role run from
  `main`); `HostScriptDrift` reports that, not the promotion.
- **Costs:** one job pulling the config image twice per promotion.

## Alternatives considered

- **Only report the change in the run summary** — rejected by @greluc: a summary on a page an approver
  clicks through is the same kind of optional signal the runbook step already was.
- **Check the hosts from the workflow** — rejected: the hosts are reachable only over the tailnet, and
  a CI job with SSH access to production is a larger risk than the one it removes.
- **Compare only the apply-path scripts** — rejected: the list lives in `deploy.sh` and would be
  duplicated in the workflow, and the runbook already treats every differing file as blocking.
- **Generate both manifests from git in the workflow** — rejected: the image's manifest is the one the
  hosts compare against, and it exists for versions whose commit is not on `main`.
