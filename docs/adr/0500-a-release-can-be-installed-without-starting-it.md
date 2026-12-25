# ADR-0500 — A release can be installed without starting it, and the timer waits until it is applied

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`deployment-delivery.md`](../specs/deployment-delivery.md) (`REQ-OPS-075`,
  `REQ-OPS-003`, `REQ-OPS-013`) · runbooks [`backup.md`](../backup.md),
  [`deployment.md`](../deployment.md)

## Context

A restore needs a release on the host, with its units, before the databases come back, and nothing of it
may run on them before they do. `deploy.sh` could only install and start in one run. The restore steps
therefore deployed onto empty databases first and replaced them afterwards. That does not work:

- An empty Keycloak database has no `basetool` realm, because production does not import one.
- `ingest` reads that realm's OpenID configuration while its context starts, and ends without it.
- The health gate waits for every stack unit, so the run fails, and with an earlier release on the host
  it rolls back to that one.

## Decision

1. **`deploy.sh --install-only`** does everything a deploy does up to the start and then ends. It starts,
   restarts and rolls back nothing. It refuses to run while an application service is not stopped.
2. **`last-deployed.digests` names the installed release.** The units, the pin, the configuration and the
   provider JAR on the host are that release's, and `--reapply` and the drift check read the record to
   know which release belongs there.
3. **A hold, `install-only.hold`, keeps the timer off it.** The record alone would make the next tick
   either bring the "missing" containers back or deploy whatever `:stable` names. It is set directly
   before the first change, so a refused install leaves the timer as it was.
4. **While the hold exists, no `deploy.sh` run but `--reapply` starts anything, and it ends the install.** It
   starts what is not running yet, restarts what ran on under an old definition, and passes the health
   gate. The timer's run does nothing; `--force` and a `--tag` without `--install-only` are refused.
5. **The weekly container cleanup skips while the hold exists.** The images and networks of an installed,
   stopped release look unused to it.
6. **A refusal of `--install-only` or `--reapply` raises no alert.** The operator reads it and repeats the
   command, and neither run stamps the success that would end `DeployFailed`. One function decides that
   for all gates an operator can answer. A failed signature or step is still reported. A completed
   `--reapply` ends the report of the installed release or of an `--install-only`, and leaves the one of
   another release that has not shipped (`REQ-OPS-003`). `HostScriptDrift` is not part of this: it
   describes the host's scripts, not the run, so a refusal for them still writes its metric.

## Consequences

- One way back for every release: stop, install, restore, apply. No release needs steps of its own.
- A restore can start single units in its own order, and a tick or an enabled timer changes nothing
  meanwhile.
- The hold binds `deploy.sh` and the container cleanup, not systemd: a reboot starts the installed units,
  since they are `WantedBy=default.target`. The restore runbook says to stop them again then.
- Another release during a hold takes two commands: `--tag <ref> --install-only`, then `--reapply`.
- A hold that is forgotten also stops updates. No tick verifies the stack then, so
  `DeployHeartbeatStale` fires after an hour.
- A release from before this option is installed by the newer `deploy.sh`. The comparison of the host
  scripts refuses that without `--force`.

## Alternatives considered

- **Deploying onto empty databases** — rejected: it cannot pass the health gate.
- **Leaving `last-deployed.digests` at the release before, or deleting it** — rejected: the next tick
  would take the installed release for a new one, deploy it, and rotate the rollback anchors.
- **Letting `--tag <ref>` start a release during a hold** — rejected: `--tag stable` is what `--force`
  would do, and a failed gate would roll back to, and start, the installed release on databases that
  may still be empty.
- **Stopping the cleanup's timer in the runbook** — rejected: the step can be forgotten, and a reboot
  starts an enabled timer.
- **Only stopping the timer** — not enough alone: a reboot starts an enabled timer, and an operator's
  `deploy.sh` without options is the same run.
