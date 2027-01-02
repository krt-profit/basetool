> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-10-24.
> **Owner area:** OPS · **Related ADRs:** [ADR-0049](../adr/0049-config-as-promotable-oci-artifact.md), [ADR-0055](../adr/0055-keycloak-spi-jar-as-promotable-oci-artifact.md), [ADR-0213](../adr/0213-a-release-that-moves-the-provider-jar-costs-one-outage.md), [ADR-0397](../adr/0397-the-edge-restarts-outside-the-applications-restart-window.md), [ADR-0075](../adr/0075-host-side-cosign-signature-verification.md), [ADR-0079](../adr/0079-redis-session-store-aof-and-maxmemory-noeviction.md), [ADR-0083](../adr/0083-deploy-bot-health-drift-targeted-restart.md), [ADR-0145](../adr/0145-build-provenance-anchored-outside-the-registry.md), [ADR-0163](../adr/0163-the-container-runtime-becomes-rootless-podman-on-debian-13.md), [ADR-0169](../adr/0169-the-e2e-concurrency-group-is-keyed-on-the-gates-own-verdict.md), [ADR-0187](../adr/0187-the-edge-learns-the-client-address-from-a-proxy-protocol-front-end.md) (superseded by [ADR-0439](../adr/0439-internal-transport-is-mutual-tls-1-3-and-the-edge-serves-http-3-without-haproxy.md)), [ADR-0188](../adr/0188-the-host-bootstrap-is-an-ansible-role.md), [ADR-0189](../adr/0189-stateful-containers-run-as-their-own-uid.md), [ADR-0190](../adr/0190-every-container-but-keycloak-runs-read-only.md), [ADR-0196](../adr/0196-a-rootless-host-aliases-its-own-public-names-to-the-container-gateway.md), [ADR-0199](../adr/0199-the-host-applies-security-updates-unattended-with-the-container-runtime-excluded.md), [ADR-0246](../adr/0246-pull-requests-merge-through-a-merge-queue-not-the-strict-up-to-date-policy.md), [ADR-0248](../adr/0248-the-shared-build-conventions-are-precompiled-plugins-of-an-included-build.md), [ADR-0275](../adr/0275-the-plugin-classpath-resolves-from-the-portal-with-maven-central-behind-it.md)

# Deployment delivery & promotion

## Context & goal

How code and configuration reach the production host, and the safety invariants that
delivery must never violate. The operational runbook (the *how-to*) lives in
[`docs/deployment.md`](../deployment.md); this spec pins the *binding requirements* (the
*what-must-hold*) behind it so they are testable, referenceable, and cannot be silently
eroded. The implementation is `scripts/deploy.sh` driven by `scripts/basetool-deploy.{service,timer}`,
the GitHub Actions workflows `release-images.yml` / `promote.yml`, the
`basetool-config` artifact built from `docker/config/Dockerfile`, and the
`basetool-keycloak-spi` provider-JAR artifact built from `docker/keycloak-spi/Dockerfile`.
See ADR-0049 / ADR-0055 for the decision records behind the artifact delivery.

**Runtime.** Since 2026-09-22 production runs **rootless Podman under Quadlet** on Rocky Linux 10
(ADR-0163): every container is a systemd user unit of the service account, generated from the
compose files by `scripts/generate-quadlet.py` into `quadlet/` and delivered inside the config
bundle. `deploy.sh` drives the runtime through `scripts/lib/container-runtime.sh`, which since
2026-09-22 speaks rootless Podman only (OPS-SIMP-01, ADR-0194 amended); the local and test stacks run
the compose files directly and never go through it. Where a requirement below still names a Compose
mechanism (`up -d --wait`, a compose override, `docker compose run`), that is history from the Docker
host; the Quadlet realisation is stated beside it. The host
itself is provisioned by the Ansible role in `ansible/` (ADR-0188), which is not a delivery path.

These requirements are the first numbered `REQ-OPS-*` ids; the deployment area previously
existed only as a runbook.

## Requirements

### REQ-OPS-001 — Pull-only delivery

The production host **pulls**; nothing pushes to it **for delivery**. There is no inbound SSH
*for the deploy*, no webhook, and no GitHub-issued credential capable of running commands on the
box. The host holds only a **read-only** GHCR pull token. A compromised Actions workflow or stolen
`GITHUB_TOKEN` must not be able to drive code execution on prod — at most it can read images
already published.

> [!note] Corrected 2026-09-16 — this paragraph overstated its own scope
> It read *"There is no inbound SSH"*, flatly, while the acceptance criteria below have always
> scoped it to the **deploy path**. The operator's administrative SSH exists, is the host's sole
> administrative entrance and the only route to the two loopback-bound admin interfaces, and it
> **stays** — confirmed by @greluc on 2026-09-16. This requirement governs the delivery mechanism,
> not human access. A requirement whose prose is false teaches its readers not to trust the ones
> that are true, which is why this is a correction rather than a clarification.

**Acceptance**

- [ ] The host's only inbound deploy credential is a `Packages: Read` GHCR token; no SSH key,
  deploy key, or git credential is provisioned for the deploy path.
- [ ] `deploy.sh` performs only outbound registry operations (`login`; tag resolution with
  `skopeo inspect` under Podman or `buildx imagetools inspect` under Docker; `pull`;
  `create`/`cp` to extract the bundles; `cosign verify`); it opens no listening socket and accepts
  no inbound call.
- [ ] The Ansible role that provisions the host ships no image, unit file or configuration bundle
  and is never scheduled on the host (ADR-0188); the scripts and units it installs carry no image
  digest or application version.
- [ ] `basetool-deploy.timer` polls on the wall-clock grid — at :00, :05, :10 … of every hour, to the
  second (`OnCalendar=*-*-* *:00/5:00`, `AccuracySec=1s`, `RandomizedDelaySec=0`) — and never
  between the marks: no boot or activation-relative trigger, and no catch-up run after downtime
  (`Persistent=false`). A run that outlasts five minutes skips the marks it overlaps; the next
  run is on the grid again (`container-runtime.test.sh`).

**Enforced by:** `scripts/deploy.sh` · `scripts/basetool-deploy.service` (sandbox) ·
`scripts/basetool-deploy.timer` · **Runbook:** `docs/deployment.md` → *Why this design*

### REQ-OPS-002 — Deliberate promotion

Neither application images nor host configuration reach production on a `main` merge or a
release build. Production moves **only** when an operator runs `promote.yml`, which re-tags an
existing, already-validated digest to `:stable`. The app images, the Keycloak image, the
`basetool-config` bundle and the `basetool-keycloak-spi` provider-JAR bundle are promoted **in
lock-step**, so the compose file, the Keycloak provider JAR and the image versions the host applies
always match each other.

A promotion passes four gates before it flips `:stable`, all of them on **one list of digests**: the
`resolve` job turns the requested tag into the six manifest digests once, and no later job reads
the tag again, so a tag moved during the run cannot change what is scanned, approved, verified and
re-tagged. Gate (1) is the **vulnerability** gate —
Trivy scans the three app images and the Keycloak image at those digests, on both architectures,
and a fixed HIGH/CRITICAL finding fails the run before a reviewer is ever asked
([REQ-OPS-024](#req-ops-024--a-promotion-is-gated-on-the-promoted-digests-vulnerability-scan)).
Gate (2) is the **human-approval** gate — a dedicated
`approve` job is bound to the `production` GitHub Environment, so a repo-configured required reviewer
must approve the run before the promote matrix starts (workflow_dispatch alone lets anyone with
Actions-write reach prod). The gate lives on its **own single job**, not on the promote matrix, so the
run mints exactly one GitHub deployment record — a matrix-bound environment minted one deployment per
leg, four of which `auto_inactive` then flipped to `inactive`, leaving the repo home page showing a
misleading permanent "Inactive" badge for `production`. Gate (3) is the
**signature** gate — cosign-verify the source digest against the release-images identity, so only an
image built and signed by our own release pipeline can be promoted. `release-images.yml` also scans
every build with Trivy and uploads SARIF to the Security tab, but *that* scan stays advisory — the
same finding is advisory at build time and blocking at promotion, and REQ-OPS-024 says why. Gate (4),
beside the scan and before the approval, is the **host-scripts** gate: the `host-scripts` job stops a
version that changes a host script against `:stable` until the run confirms the role run with
`host_scripts_installed: true`
([REQ-OPS-045](#req-ops-045--the-host-scripts-that-apply-a-release-are-the-ones-it-was-built-with-and-a-drift-is-visible)).

The two gates answer different threats and neither stands in for the other: **the approval gate
guards against mistakes** — the wrong version, the wrong moment, a promotion nobody meant — and
**the signature gate guards against tampering** — a digest our own release pipeline did not produce.
A reviewer cannot see from a tag whether its digest was forged; a signature cannot tell whether
promoting it now is wise.

`promote.yml` runs **from `main` only**. `workflow_dispatch` executes the workflow file of the ref it
is dispatched on, so a branch's copy could drop a gate; the `production` environment accepts
deployments from `main` only (a repository setting since 2026-09-22), and the workflow's first job
also fails on any other ref, so the refusal is stated before six scan runners are spent. Every job
declares its own permissions; only `promote` and `sync-testing` can write to the registry, and no
job holds `id-token: write` — a keyless `cosign verify` needs no OIDC token (audit item CI-SEC-04).

**Acceptance**

- [ ] `release-images.yml` never writes the `:stable` tag for any artifact (backend/frontend/
  ingest/keycloak/config/keycloak-spi).
- [ ] `promote.yml` is `workflow_dispatch`-only and promotes `backend`, `frontend`, `ingest`,
  `keycloak`, `config` and `keycloak-spi` together: all six are verified and shown to be one release — each
  built or re-tagged by one `release-images.yml` run — before any tag moves (REQ-OPS-036).
- [ ] A dedicated `approve` job (not the promote matrix) declares `environment: production`, so a
  required reviewer configured on that environment gates the run before any `:stable` flip, and the
  run creates exactly one deployment record (no phantom "Inactive" badge on the repo home page).
- [ ] The `promote` job cosign-verifies the resolved digest against the release-images identity
  before re-tagging. The shared promotion action requires the resolved digest and verifies both
  the Buildx result and the destination tag against it. A mismatch fails the run.
- [ ] Only the `resolve` job reads the version tag. `scan`, `host-scripts`, `verify`,
  `same-revision`, `promote` and `sync-testing` take each digest from its `digests` output
  (`retag-verified-digest` with `source-digest`); `scripts/check-promote-digest-pinning.py` fails
  `repo-lint.yml` otherwise.
- [ ] A `scan` job runs ahead of `approve` and fails the run on a fixed HIGH/CRITICAL finding in any
  of the three app images, on either architecture, unless `allow_vulnerable` was set (REQ-OPS-024).
- [ ] A run dispatched from any ref other than `refs/heads/main` fails in `validate-inputs`, before
  any scan, approval or re-tag.
- [ ] No job in `promote.yml` or `promote-testing.yml` holds `id-token: write`; permissions are
  declared per job, and only the re-tagging jobs hold `packages: write`.

**Enforced by:** `.github/workflows/release-images.yml` · `.github/workflows/promote.yml` (`resolve`, `environment`, cosign gate) · `scripts/check-promote-digest-pinning.py` · **Runbook:** `docs/deployment.md` → *Promoting to production*

> Non-production environments are fed by their own channel and their own tag — see
> [REQ-OPS-022](#req-ops-022--non-production-environments-are-fed-by-their-own-promotion-channel).
> `:stable` remains the only tag production reads.

### REQ-OPS-003 — Digest pin + health gate + auto-rollback

`deploy.sh` resolves `:stable` to concrete, immutable digests, pins them, applies them, waits for
health, and on a health-check failure restores the previous state and exits non-zero. Rollback
covers **both** the app-image digest pin **and** the host config tree swapped in this deploy.

The pin has a record and, under Quadlet, a binding. The record is
`/var/lib/basetool/deploy/current-digest-pin.yml` (its predecessor is the rollback anchor); Compose reads it
directly as an override (`up -d --wait --wait-timeout`). Quadlet reads unit files, so the binding
is one drop-in per app service, `<svc>.container.d/10-digest-pin.conf`, whose `Image=` replaces
the unit's tag; the apply is one `systemctl --user stop` naming every service whose pin or unit
changed this run (keycloak too when the provider JAR moved, REQ-OPS-007), which takes what requires
them down with them, followed by a `start` of every stack unit in dependency order — so each affected
unit stops once and starts once. It was a per-service `restart` until 2026-09-25: a restart travels
along `Requires=`, and the restarts that followed ran the dependents again (ADR-0213). The wait is structural — `Notify=healthy` makes the unit
`Type=notify`, bounded by its generated `TimeoutStartSec=` (so `BASETOOL_HEALTH_TIMEOUT` governs the
Compose path only). A rollback that restored the record without re-materialising the drop-ins would
roll forward into the failed release, so both move together, together with the previous unit files.
The rollback applies the units the restored tree has: it retires the units the failed release added
(stopped, then their files removed), derives the stack from the restored units — so a release that
renamed a unit rolls back to the old name, not to a list that names units the host no longer has —
and, with the monitoring stack enabled, starts the monitoring units on their previous definitions,
a unit the release had retired included (non-gating, a `start`, never a `restart`).

**A failure before the health gate is a deploy failure too, and is recorded as one.** Between the
signature verification and the health gate `deploy.sh` extracts the config bundle, mirrors it onto
the host, renders `env.d`, installs the units, writes the pin and pulls the images. A failure
anywhere in that window — a `fail`, a mirror's rsync, an errexit, a pull — must leave the same
evidence as a failed health gate: a `FATAL` line naming the step and the exit code, the previous
config tree, units and pin restored if the run had changed them, a bad-digest backoff record for the
target, and `basetool_deploy_last_failure_timestamp` (`DeployFailed`). An EXIT trap armed for exactly
that window (`on_pre_gate_exit`) is what guarantees it, because errexit ends the process without
passing through any code that could record it. **Nothing is stopped in that window**: a unit the
release retires is stopped only by the gated apply (REQ-OPS-004), so a failure before the gate
leaves the previous release's units running, and the restore removes again the files of units the
release added, which systemd never loaded. Where the cause can be seen beforehand it is refused
**before anything changes**: every directory in a subtree the apply mirrors must be owned and
writable by the deploy account, and the compose directory, the unit directory and `env.d` writable
(`assert_config_tree_writable`), and every host path a new or changed unit mounts must exist
(`assert_unit_mount_sources_exist`). The pin is written only after the config delivery, so a release
the stateful-infra gate holds back (REQ-OPS-006) leaves no pin behind. A restore that fails itself
is reported as an inconsistent tree, and `config-apply.incomplete` stops the next tick from
snapshotting that tree over `config-previous/`.

**The rollback anchors move only with the target.** `previous-digest-pin.yml`, `config-previous/`
(the previous units with it) and `keycloak-spi-previous.jar` name the release *before* the deployed
one, and nothing else on the host remembers it. Only a run whose target differs from the last
deployed one rotates them, and `keycloak-spi-previous.jar` only when the release's JAR differs from
the live one (REQ-OPS-007): it holds the last JAR that was live before the live one. A drift
re-apply of the deployed release (REQ-OPS-013) rewrites the pin,
and on a host whose unit files are gone the config too, but it saves no pin, takes no snapshot and
writes no `config-apply.incomplete`. A re-apply that fails — at its health gate or before it — rolls
nothing back, because its target *is* the deployed release: it leaves the release and the anchors
where they are, records the failure in its **own** backoff record, `reapply-failed.digests` (keyed to
the deployed target), and stamps `basetool_deploy_last_health_restart_failed_timestamp`
(`DeployHealthRestartFailing`, "the running release could not be restored") rather than a deploy
outcome. A re-apply that succeeds is not a deploy outcome either: it stamps the stack-health
heartbeat, not `basetool_deploy_last_success_timestamp`, which would clear a `DeployRolledBack` or
`DeployFailed` raised by a different release that has still not shipped. `deploy-failure.target` in the
state directory names the target of the reported failure. A failure of the deployed release itself, such
as a signature that could not be verified, ends (`basetool_deploy_last_failure_timestamp 0`) with the next
completed re-apply or the next tick that finds the release in place. A failed target is the deployed
release when its three app images and every other digest that was resolved are the deployed ones; a
config, provider JAR or Keycloak image that was not resolved does not make it another release. The failure
of another release ends only when a release ships, and a failure of the deployed release in between does
not take its place; for a withdrawn release
[`incident-response.md`](../../monitoring/incident-response.md#deployrolledback--deployfailed) has the
steps that end it by hand. `DeployRolledBack`
therefore means a rollback to a different release, always.

**An operator re-applies the deployed release with `deploy.sh --reapply`** (since 2026-09-26). The
target is read from `last-deployed.digests` — never resolved from a tag, which may already name a
newer release — and the run is a re-apply in every respect above: it re-delivers the release's config
bundle and units, rewrites its pin, re-stages its provider JAR and swaps it in only when the live one
differs (a byte-identical JAR restarts nothing), passes the health gate, rotates no anchor and rolls
nothing back. It is refused, before any registry call and without a metric or a failure record, on a
host with no deployed release (no marker), together with `--tag`, while another run holds the deploy
lock, and when the pin record names an app digest the marker does not. It bypasses the re-apply backoff — the backoff throttles the timer,
and an operator who asks for a re-apply now has chosen to spend the restart window now — but leaves
the bad-digest backoff (`failed.digests`) and the stateful-infra marker alone, because those may
belong to the newer target the tag names; clearing them would let the next tick retry a release that
just rolled back. **Deleting `last-deployed.digests`** is not a re-apply: the run then cannot tell
that its target is the deployed release, takes the release path, and rotates all three anchors onto
the release that is already deployed.

**Backoff durations.** A failed **release** (a new target) is retried after `BASETOOL_BACKOFF_BASE`
(600 s), doubling per consecutive failure, capped at `BASETOOL_BACKOFF_MAX` (6 h), from
`failed.digests`. A failed **re-apply** of the deployed release — drift or `--reapply` — uses the
self-heal's durations, `BASETOOL_HEALTH_RESTART_BASE` (300 s) doubling to `BASETOOL_HEALTH_RESTART_MAX` (1 h),
from `reapply-failed.digests` (the owner's decision of 2026-09-26): it restores the release
production is on, like the heal, and a missing container should not stay missing for six hours. The
record is kept apart from the heal's `health-restart.digests`, so a failed heal of one service never
holds back the re-apply of another service's missing container. `--force` bypasses either backoff.

> [!bug] Added 2026-09-25 — a re-apply rotated the anchors until then
> The pin save ran on every apply, so a drift re-apply ("drift: frontend: no container") copied the
> deployed pin over `previous-digest-pin.yml`, and a host with no unit files snapshotted the deployed
> tree over `config-previous/`. If that re-apply then failed its gate, the „rollback" restored the
> release it was already on, fired `DeployRolledBack` for a release that had shipped, and the real
> previous release was gone as an anchor. Replayed by `scripts/deploy.test.sh`
> (`scenario_reapply_that_fails_keeps_the_anchors_and_rolls_nothing_back` and the three after it).

> [!bug] Added 2026-09-25 — this path was silent until then
> v1.11.0 met a root-owned `/opt/basetool/docker/acme`. Every tick from 12:25 to 12:35 mirrored three
> subtrees, died on rsync exit 23 inside `mirror_dir`, and ended under `set -e` with no FATAL line, no
> backoff record, no restore and no metric; `DeployFailed` could not fire and production stayed on
> the old release for fifteen minutes. The second tick also snapshotted the half-mirrored tree as
> `config-previous/` and copied the first tick's new pin over the rollback anchor. This paragraph and
> the last three acceptance criteria were written for that incident; `scripts/deploy.test.sh` replays
> it (`scenario_config_mirror_failure_is_recorded_and_undone` and the four scenarios after it).

**Acceptance**

- [ ] A `:stable` tag flip in GHCR mid-deploy cannot partially apply: the deploy applies a
  single resolved digest set or none.
- [ ] When the new images fail to become healthy (within `BASETOOL_HEALTH_TIMEOUT` under Compose, the
  unit's `TimeoutStartSec=` under Quadlet), the previous digest pin — record **and**, under
  Quadlet, the drop-ins — **and** the previous config tree and unit files are restored before the
  run exits non-zero.
- [ ] A service started by hand (`systemctl --user start`) runs the pinned digest, because the pin
  is part of its unit.
- [ ] The container readiness probe cannot hang past the container healthcheck timeout: every
  readiness-group health indicator is bounded so `/actuator/health/readiness` returns *within* the
  probe window (frontend: the reactive Redis `PING` is capped by `spring.data.redis.timeout` = 2 s,
  well below the 5 s HEALTHCHECK timeout — ADR-0114). A slow/stalled dependency therefore yields a
  fast, truthful `DOWN`, so the health gate and the deploy `--wait` see a real, timely signal
  instead of a probe that never completed.
- [ ] A failure between the signature verification and the health gate writes a `FATAL` line that
  names the step and the exit code, a bad-digest backoff record for the target, and
  `basetool_deploy_last_failure_timestamp`; the next tick inside the backoff window skips.
- [ ] Such a failure after part of the config tree was mirrored restores `config-previous/` and the
  previous units, and rolls back the pin if it had been written; a failed restore is reported and
  leaves `config-apply.incomplete`, and a tick that finds it does not re-snapshot `config-previous/`.
- [ ] A directory the apply would mirror into that the deploy account does not own or cannot write
  is refused before the snapshot and before any mirror, with a line naming the path; a release held
  back by the stateful-infra gate writes no digest pin.
- [ ] A failure between the config apply and the health gate — a failed pull included — has stopped
  no unit, so the previous release keeps running; the restore puts back a unit the release would have
  retired and removes the files of the units it added.
- [ ] The rollback of a release that renamed or retired units starts the restored units (none it no
  longer has), stops and removes the units the release added, and, with monitoring enabled, starts a
  restored monitoring unit without restarting the others.
- [ ] A drift re-apply of the deployed release — successful or not, with or without a config
  re-delivery — leaves `previous-digest-pin.yml`, `config-previous/` and
  `keycloak-spi-previous.jar` naming the release before it, and writes no `config-apply.incomplete`.
- [ ] A failed drift re-apply restores nothing, writes neither `basetool_deploy_last_rollback_timestamp`
  nor `basetool_deploy_last_failure_timestamp`, records the deployed target in
  `reapply-failed.digests` and stamps `basetool_deploy_last_health_restart_failed_timestamp`. A later
  release rotates the anchor to the deployed release, and its rollback lands there.
- [ ] A failed re-apply is backed off 300 s, doubling, capped at 1 h (`BASETOOL_HEALTH_RESTART_*`); a
  failed release 600 s, doubling, capped at 6 h (`BASETOOL_BACKOFF_*`). Neither writes the other's record.
- [ ] `deploy.sh --reapply` re-applies the release `last-deployed.digests` names, whatever the tag
  names, and resolves no tag; it rotates no anchor, restarts keycloak only for a live provider JAR
  that differs from the deployed one, stamps no `basetool_deploy_last_success_timestamp`, and leaves
  `failed.digests` of another target as it was. When it fails it behaves like a failed drift
  re-apply.
- [ ] `deploy.sh --reapply` is refused — exit 1, no registry call, no metric, no failure record — on a
  host with no `last-deployed.digests`, together with `--tag`, while another run holds the lock, and when
  `current-digest-pin.yml` names an app digest the marker does not.
- [x] A completed `--reapply` ends the reported failure of the release it applies and leaves the one of a
  release that has not shipped, also when a `--reapply` failed in between.
- [ ] Deleting `last-deployed.digests` still makes the next run a release that rotates all three
  anchors onto the deployed release (documented, not a way to re-apply).

**Enforced by:** `scripts/deploy.sh` (rollback block, `on_pre_gate_exit`, `REAPPLY` / `record_reapply_failure`, `--reapply`, `backoff_seconds`, `assert_config_tree_writable`,
`assert_unit_mount_sources_exist`, `restore_previous_config_tree`) · `scripts/lib/container-runtime.sh`
(`rt_pin_apply`, `rt_pin_rollback`, `rt_apply_stack`, `rt_retire_services`, `rt_use_installed_stack`) · `frontend/src/main/resources/application.yml`
(`spring.data.redis.timeout` / `connect-timeout`, ADR-0114) · `scripts/deploy.test.sh` · **Runbook:** `docs/deployment.md` → *What happens on the host*, *Troubleshooting*

### REQ-OPS-004 — Host configuration delivered as a promotable, digest-pinned artifact

The host configuration — both compose files, the maintenance page (`docker/maintenance/`), the edge
configuration (`docker/edge/`), the ACME publishing loop (`docker/acme/`), the databases' init
scripts (`docker/postgres/`, REQ-DATA-050, REQ-DATA-051 — a changed one restarts no database, because it runs only
on an empty data directory), the Keycloak login theme
(`keycloak-theme/`), the monitoring configuration (`monitoring/`) and the **Quadlet units with their
environment templates** (`quadlet/`) — is delivered to the host as the signed `basetool-config` OCI
artifact over the same pull-only, digest-pinned, deliberately-promoted GHCR channel as the app
images. The idempotence marker (`last-deployed.digests`) **includes the config-bundle digest**, so
a config-only change (e.g. a bumped redis image pin) is detected and applied — it is never skipped
by the app-image idempotence check. No manual file copy and no hand-run apply is required for an
auto-appliable change. `deploy.sh`'s mirror list is explicit, so a directory added to the bundle's
`COPY` allowlist must be added to `apply_config_tree` in the same change or it stops in the staging
area (the 2026-09-12 edge and 2026-09-16 acme gaps).

**Under Quadlet the units are part of the delivered definition.** The compose files stay the source:
`scripts/generate-quadlet.py` generates `quadlet/systemd/` and `quadlet/env.d/*.env.tmpl` from them,
both are committed, and `repo-lint.yml` (`quadlet-drift`) fails a change whose units no longer match
the compose files. A Dependabot compose bump regenerates them on its own branch (REQ-OPS-035). On a config change `deploy.sh` renders one environment file per service from the
host's `basetool.env` (`scripts/render-env-d.py`, which refuses to write a half-rendered set), installs every
unit the bundle names into the service user's delivery directory
(`/etc/containers/systemd/users/<uid>/`), and never touches the `.container.d/` drop-ins beside them.
A host with no units at all is treated as a config change, so the first deploy on a freshly
provisioned host installs them.

**A unit the bundle no longer names is retired inside the release's restart window, not at the
config apply.** The install only notes it (`quadlet units: … retired`); the unit and its file stay as
they are through the pull, so a release that renames a unit others `Requires=` (`redis` →
`redis-session`, which `frontend` and `ingest` require) does not take those down while the images
download. The gated apply then stops each retired unit while systemd still holds the definition its
container was started from, removes the unit file once the unit is down, and only then reloads the
units and starts the stack. A retired unit that is already inactive or not loaded loses its file
without a stop and is no error; one that **cannot be stopped keeps its unit file and fails the
release** (`health gate: the retired unit(s) […] could not be stopped`), and nothing of the release is
reloaded or started, so no container is left running without the unit that manages it — for Redis,
the old instance on its data directory beside the new one. A retired `.network` or `.volume` file is
removed at the install, as before: it reaches nothing until the reload. **The stack is the units the
host has**: the services the gated apply stops, starts and waits for are the installed `.container`
units of the known stack order (`RT_STACK_ORDER`: `edge db-backend db-keycloak redis redis-session
redis-shared keycloak backend frontend ingest acme`, the edge first by REQ-OPS-061 and the frontend
before ingest by REQ-OPS-007; `redis` is the single instance a rollback to
a release before ADR-0388 brings back, and both Redis instances start before the backend that uses
`redis-shared` without `Requires=`), with any installed unit a stack unit `Requires=` placed before the first unit
that requires it; every other installed unit is a monitoring unit. A `Type=oneshot` stack unit —
the backend's migration step `backend-migrate`, REQ-DATA-051 — is neither stopped nor started on its
own: the start of the unit that `Requires=` it runs it, and when that start fails while the one-shot
unit is failed, the gate names the one-shot unit first. Its pin is the backend's digest. The list is derived again after a
config apply and after a rollback's restore, so either side of a rename starts exactly the units its
tree has. **Before anything is stopped or changed**, a new or changed unit whose `Volume=` mounts a
host path that does not exist is refused (`PRE-FLIGHT: required mount source missing: <path> (<unit>)`;
podman does not create a bind-mount source); a named volume and a path inside the release tree, which
the apply itself delivers, are not checked.

**A network change is installed, not applied.** The networks are `.network` units, and Quadlet creates
one with `podman network create --ignore`, so a changed unit leaves the existing network as it was.
Recreating one means stopping its members — a brief full-stack outage — so it is an **operator
maintenance** step with its exact commands in the runbook, never an automatic tick. (Under Compose,
`deploy.sh` detected a changed `networks:` block and ran a gated clean-slate down+up for it — the
2026-07 name-resolution incident, #974. That machinery was removed with the Docker runtime on
2026-09-22, OPS-SIMP-01.)

Pinning guarantees that an *existing* gateway keeps its address. The edge joins no container
network (ADR-0439): it runs in the host's network namespace, so an SSH tunnel to the Keycloak admin
console arrives from host loopback through the kernel's `redirect_local`, and
`docker/edge/include/admin-allow.conf` admits `127.0.0.1` and `::1` alone. A `networks:` change
therefore cannot move the tunnel's source. **A change that puts the edge back on a container network,
or in front of a proxy, MUST be checked against that allow-list and the rate limiter's client
address in the same change.**

**Acceptance**

- [ ] After a promotion whose only change is an infra pin bump, the next timer tick applies
  the new compose and recreates the affected container without operator file copying.
- [ ] `deploy.sh`'s idempotence marker carries five fields
  (`backend|frontend|ingest|config|keycloak-spi`); a changed config OR provider-JAR digest alone
  makes the marker differ and triggers an apply.
- [ ] A missing/unresolvable `basetool-config` artifact degrades to the legacy app-only deploy
  rather than failing the loop.
- [ ] Under Compose, a promotion that changes the compose `networks:` block is applied via a clean
  down+up (not an in-place `up`) on both apply and rollback, so name resolution is not stranded; a
  `networks:`-unchanged config bump keeps the in-place `up`.
- [ ] Under Quadlet, a config change renders `env.d/` before any unit reloads, installs changed
  units, recreates (stop, then start) exactly the application services whose unit or pin changed
  and what requires them, each once, stops a retired unit
  before removing it, and leaves every `.container.d/` drop-in in place. A changed monitoring or
  `acme` unit is restarted too (since 2026-09-22 — see REQ-OPS-013).
- [ ] A release that retires a unit others `Requires=` stops it only inside the gated apply, after
  the pull and before the units are reloaded; nothing is stopped while the images download.
- [ ] A retired unit that cannot be stopped fails the release with a line naming it, keeps its unit
  file, and nothing of the release is reloaded or started; a retired unit that is already inactive or
  not loaded loses its file without a stop.
- [ ] The units the gated apply stops, starts and waits for are the installed stack units — the known
  order filtered to what is installed, an installed unit a stack unit `Requires=` before its first
  dependent — on the release and on its rollback; `backup.sh` tells monitoring units from stack units
  the same way.
- [ ] A `Type=oneshot` stack unit is never stopped, started or listed in the restart window on its
  own and is never taken for a monitoring unit; a failed one is named before the unit whose start it
  failed, and `backend-migrate` is pinned to the backend's digest and rebound with it on a rollback
  (`deploy.test.sh`, `container-runtime.test.sh`, REQ-DATA-051).
- [ ] A new or changed unit that mounts a host path (`Volume=/…:`) the host does not have is refused
  before any snapshot, mirror, stop or start, with a line naming the path and the unit; a named volume
  and a path inside the release tree are not checked.
- [ ] Under Quadlet, a unit whose rendered `env.d/<svc>.env` differs from the file the render
  replaced is re-defined exactly like a unit whose file changed: `deploy.sh` logs one
  `env.d: <svc>.env differs …` line naming it, lists it under `unit definitions […]`, recreates an
  application service in the release's gated restart window and restarts a monitoring unit in the
  non-gating monitoring apply. An unchanged `env.d` file restarts nothing. A failed gate renders the
  previous `env.d/` again from the restored previous tree, so the rollback runs on the previous
  environment.
- [ ] `generate-quadlet.py --check` fails CI when `quadlet/` no longer matches the compose files.
- [ ] The host environment file lives at `/etc/basetool/basetool.env` (`BASETOOL_CONFIG_DIR`,
  `BASETOOL_ENV_FILE`), **outside the release tree** `/opt/basetool` (`BASETOOL_COMPOSE_DIR`): the
  config-tree swap, its snapshot and every rollback never touch it, and `deploy.sh` aborts before `up`
  when it is missing after the swap (ADR-0319).

**Enforced by:** `scripts/deploy.sh` (config-delivery block, `EXPECTED_MARKER`, `apply_config_tree`,
`install_quadlet_units`, `note_env_d_changes`, `assert_unit_mount_sources_exist`,
`retired_container_services`) · `scripts/lib/container-runtime.sh` (`rt_retire_services`,
`rt_installed_stack_services`, `RT_STACK_ORDER`) · `scripts/render-env-d.py` ·
`scripts/deploy.test.sh` (`scenario_podman_env_d_*`, `scenario_rename_*`,
`scenario_retired_unit_that_cannot_be_stopped_fails_the_release`,
`scenario_missing_mount_source_of_a_new_unit_refuses_before_anything_changes`) ·
`scripts/container-runtime.test.sh` ·
`scripts/generate-quadlet.py` (`repo-lint.yml` → `quadlet-drift`) · `docker/config/Dockerfile` ·
`.github/workflows/release-images.yml` (`build-config`) · **Runbook:** `docs/deployment.md` →
*Configuration changes that are not app releases*

### REQ-OPS-005 — No secrets in the delivered bundle

The `basetool-config` bundle is an explicit allowlist and must **never** carry host secrets —
`basetool.env`, `keystore.p12` (or any `*.p12`/`*.jks`/`*.pem`/`*.key`), `realm-export.json`, or the
`keycloak/providers/` JARs. This is enforced at three layers: the Dockerfile's COPY allowlist,
`.dockerignore` barring secrets from the build context, a CI assertion that pulls the built
bundle and fails the release on any secret-shaped file, and a final re-assertion in
`deploy.sh` before the bundle is applied.

**Acceptance**

- [ ] `release-images.yml` fails if the built `basetool-config` bundle contains a
  secret-shaped file or is missing a required payload: both compose files, `docker/maintenance`,
  `keycloak-theme`, `monitoring`, `quadlet/env.d`, and `quadlet/systemd` holding at least one
  `.container` unit.
- [ ] The `env.d` templates carry `${VAR}` references only; every value is rendered on the host
  from its own `basetool.env` and never enters the bundle.
- [ ] `deploy.sh` aborts before applying if the staged bundle contains `basetool.env`, a keystore, a
  `realm-export.json`, or a `keycloak/providers` directory.

**Enforced by:** `docker/config/Dockerfile` · `.dockerignore` · `.github/workflows/release-images.yml` (*Assert config bundle carries no host secrets*) · `scripts/deploy.sh` (`assert_no_secrets`)

### REQ-OPS-006 — Stateful-infra changes are operator-gated

A change to the **postgres** or **Keycloak** image **tag** is a stateful, choreographed upgrade
(PGDATA major migration; Keycloak provider + keystore-SAN dance) that a blind recreate would
break and the health gate would then roll back in a loop. `deploy.sh` must detect such a change
and refuse to auto-apply it, alert once, then skip subsequent ticks quietly until a new
promotion or an explicit operator `--force` after the documented manual upgrade. Every other
image bump (redis, the edge, acme, the monitoring images) is auto-applied. The tags are read from
both definitions the bundle can carry — the compose `image:` lines and the Quadlet units' `Image=`
lines — so a Quadlet host compares like with like (reading only the compose file made the gate
refuse every Quadlet tick on the testing host, 2026-09-18), and a host that has never received a
definition is not treated as an upgrade.

**The gate is on the tag, not on the whole pin.** A *same-tag digest refresh* — a rebuilt base
image, which is normally a security fix — **must** auto-apply. Gating it inverts the purpose of
the gate: it leaves the stack on the vulnerable build precisely when it should move fastest.

**Keycloak's own image is gated on its Keycloak line.** Keycloak runs `basetool-keycloak`
(REQ-OPS-070), which the definitions name by the release tag and `deploy.sh` pins per release by
digest, so its tag never moves. The image carries the Keycloak line of the distribution it is
built from as the label `de.greluc.krt.profit.basetool.keycloak.line` (`26.8`). A release whose
Keycloak image carries another line than the image pinned on the host — or a line that cannot be
read — is gated like a tag change; a rebuild on the pinned line (OS packages, a JRE patch, a
same-tag digest refresh of the distribution) is applied. The release that moves the definitions
from `quay.io/keycloak/keycloak` to `basetool-keycloak` changes the Keycloak image's tag and is
gated once by the tag comparison above.

> [!warning] Corrected 2026-09-17
> This requirement said "image **pin**" and its first acceptance criterion said any `postgres:` or
> `quay.io/keycloak/keycloak:` pin change is not auto-applied. That has been untrue since
> 2026-09-12, when `031e75fed` narrowed the comparison to the tag after the full-reference
> comparison froze the testing host for seven days (1901 skipped ticks, a compose file from
> 2026-08-21) over a Keycloak rebuild. The code and `scenario_infra_digest_refresh_is_not_gated`
> were right and this spec was stale; the wording is corrected here, the behaviour is unchanged.

**Acceptance**

- [ ] A promotion whose compose changes a `postgres:` or `quay.io/keycloak/keycloak:` **tag** is
  not auto-applied; the run records the block and exits non-zero on first encounter, then
  skips quietly on repeat ticks.
- [ ] A promotion that changes only the **digest** behind an unchanged `postgres:` or
  `quay.io/keycloak/keycloak:` tag **is** auto-applied, with no `CARVE-OUT` line.
- [ ] `deploy.sh --force` applies a previously-gated stateful-infra change.
- [ ] Any other image bump (no postgres/Keycloak tag change) is auto-applied.
- [ ] The first config bundle on a host with no previous definition is applied without a
  `CARVE-OUT`.
- [ ] A release whose `basetool-keycloak` image carries another Keycloak line label than the one
  pinned on the host, or an unreadable one, is not auto-applied: the first tick logs `CARVE-OUT`
  with both lines and exits 3, repeat ticks skip quietly, and `--force` applies it.
- [ ] A release whose `basetool-keycloak` image is a rebuild on the pinned Keycloak line is
  auto-applied, with no `CARVE-OUT` line.

**Enforced by:** `scripts/deploy.sh` (`infra_image_pins`, `keycloak_line_change`,
`block_stateful_infra_upgrade`) · `.github/workflows/release-images.yml` (*Select the image
recipe*, the line label) · **Runbook:** `docs/deployment.md` → *Stateful-infra upgrades*; a PostgreSQL major: `docs/postgres-major-upgrade.md` (REQ-OPS-063)

### REQ-OPS-063 — A PostgreSQL major moves beside the untouched old cluster

A change of the `postgres:` image's **major** is applied by dumping each cluster and restoring the
dump into a fresh cluster of the new major, initialised beside the old data directory in the same
mount ([ADR-0399](../adr/0399-a-postgresql-major-moves-by-dump-and-restore-beside-the-old-cluster.md)).
The old cluster is the way back: it is set aside, never deleted or written, until the new one has
proven itself. The new cluster is complete before anything connects to it, because the backend's
Flyway builds a fresh schema on an empty database and Keycloak a fresh realm.

Dependabot does not propose a new major of the `postgres:` image: such a bump passes CI, yet it
needs this procedure and a release of its own, and `deploy.sh` holds every later promotion back
until it runs. A digest refresh of the current tag stays proposed.

**Acceptance**

- [ ] The old cluster's data directory is renamed, not deleted, and nothing writes to it until the
  new cluster has passed the fingerprint check and a backup and a restore drill on the new major
  have succeeded.
- [ ] No application, Keycloak or exporter can connect to the new cluster before its roles, its
  restore and its statistics are complete: it is initialised in a container without a network.
- [ ] The release is applied only when every table's row count, every sequence's value and the
  number of invalid constraints and indexes are identical in the old cluster (taken with the
  writers stopped) and the new one.
- [ ] The cluster-wide roles a dump does not carry are created in the new cluster before the restore.
- [ ] Before production, the procedure has run end to end on the testing host, and production's
  latest backup has been restored into the new major by the restore drill.
- [ ] The release that changes the major changes nothing else.

**Enforced by:** the operator, following the runbook — no script checks the order of its steps;
`scripts/deploy.sh` holds the release back until `--force` (REQ-OPS-006),
`scripts/restore-drill.sh` takes the new major through `BASETOOL_DRILL_IMAGE`, and
`.github/dependabot.yml` ignores `postgres` majors · **Runbook:**
`docs/postgres-major-upgrade.md`

### REQ-OPS-007 — Keycloak provider JAR delivered as a separate promotable artifact

The Keycloak custom provider JAR (`keycloak-spi` — the Discord federation SPI plus the
first-login membership / account-existence gate) is delivered to the host **automatically**, over
the same pull-only, digest-pinned, deliberately-promoted GHCR channel as the app images and the
config bundle, as its **own** signed `basetool-keycloak-spi` OCI artifact (a `FROM scratch` image
carrying only `keycloak-spi.jar`). It is a **separate** artifact from `basetool-config` precisely
because REQ-OPS-005 bars `keycloak/providers/` JARs from the config bundle — that ban is on the
config bundle, not on automated provider delivery. The JAR is architecture-independent Java-21
bytecode (it must load under Keycloak's JDK), built once and cosign-signed like the app images.

**A release costs one restart window, the provider JAR included** ([ADR-0213](../adr/0213-a-release-that-moves-the-provider-jar-costs-one-outage.md),
the owner's decision of 2026-09-25). When the promoted `keycloak-spi` digest moves, `deploy.sh`:

1. **extracts** the JAR into the state directory (`keycloak-spi-stage.jar`) before anything on the
   host changes — a failure there is a pre-gate failure under REQ-OPS-003: a `FATAL … step 'extract
   the keycloak-spi provider JAR'` line, the backoff record and `DeployFailed`, with nothing to undo;
2. after the config delivery, the pin and the pull, as the **last step before the apply**, compares
   the staged JAR with the live `keycloak/providers/keycloak-spi.jar` byte for byte. **Only a JAR that
   differs moves keycloak:** `deploy.sh` snapshots the live one (`keycloak-spi-previous.jar`),
   installs the new one and marks keycloak as re-defined. A byte-identical JAR is dropped — nothing
   is swapped, keycloak is not re-defined and not restarted, `keycloak-spi-previous.jar` stays, and
   the log says `the release's provider JAR is byte-identical to the live one (only its bundle digest
   moved)`. The bundle is rebuilt by every release run (REQ-OPS-021), so its digest moves in every
   release while the JAR inside it changes only with the module's inputs; the marker records the new
   digest either way, so the next tick is a no-op;
3. applies the release **once**: one `systemctl --user stop` takes down every re-defined unit but
   the edge — keycloak, the re-pinned app services, the units the config replaced — and, through
   `Requires=`, what requires them; then every stack unit is **started** in dependency order and
   waited for (`Notify=healthy`). Keycloak's start re-runs the provider build on the new JAR before
   backend starts. Production Keycloak opens its application and management ports only after
   bootstrap (`--server-async-bootstrap=false`). The management probe must still receive a
   successful `/health/ready` before dependent services start.
   **The frontend starts before ingest**, which it does not require, so members do
   not wait for ingest's start. **The edge starts first and the window never stops it** (`edge db-backend
   db-keycloak redis-session redis-shared keycloak backend frontend ingest acme`; a re-defined edge is
   restarted on its own before the stop, REQ-OPS-061): it serves the maintenance page while the
   window is open, and the applications fetch the issuer's discovery document through the public
   name, which the host alias routes through the kernel redirect to the edge, so an edge that is down fails every
   application start with `Remote host terminated the handshake` (ADR-0397). **One health gate** covers the app images, the units and the
   JAR, and the run records success only when every stack unit is healthy.

If the gate fails, **everything the release changed is rolled back together** — the digest pin
(record and drop-ins), the config tree and units, and the previous JAR — and applied the same way; the
run is recorded as rolled back (`DeployRolledBack`) with the bad-digest backoff, and the marker is not
advanced. New app images never run on the old JAR, nor old images on the new one. The log names what
the release changed (`release parts: images […] · unit definitions […] · retired units […] ·
config bundle: … · provider JAR: …`, where `images` names the re-pinned app images and `keycloak`
for a new Keycloak image) and, on a failed gate, the units that did not come up in start order; when keycloak
is the first of them and the JAR is the only change to keycloak, it says the JAR is the likely cause
(the cause, when the JAR is the release's only change); when its image is the only change to it,
it names the image; when both changed, it says either can be the cause. Exact blame between a JAR and an app image is
not possible in one gate, and the log says so rather than guessing. **Expected outage:** the stop,
then one keycloak start when keycloak is re-defined, one backend start and one frontend start — the
stretch members see the maintenance page — for the whole release, JAR or not; ingest starts after
the frontend. On production a window with keycloak took 170 s with ingest before the frontend
(stop 54 s, keycloak 22 s, backend 31 s, ingest 32 s, frontend 31 s). **The window is measured:**
`rt_apply_stack` times it from its one stop until every stack unit started, and a release, re-apply
or heal whose window closed healthy logs `restart window closed after <n>s` and writes
`basetool_deploy_last_restart_window_seconds` and `basetool_deploy_last_restart_window_timestamp`
(`deploy-restart-window.prom`), shown on the *Ops automation* dashboard. A provider-JAR-only change **auto-applies** and is
exactly this apply with only keycloak re-defined; a combined Keycloak-**image** + provider-JAR change
stays operator-gated by the postgres/Keycloak carve-out of REQ-OPS-006 (the image change blocks the
tick until `--force`). A missing/unresolvable `basetool-keycloak-spi` artifact degrades to no
provider-JAR change for that tick (the manual-staging fallback in the runbook still applies).

**Acceptance**

- [ ] `release-images.yml` builds, asserts (only the JAR, no secret-shaped file) and cosign-signs
  a `basetool-keycloak-spi` artifact; it never writes `:stable` (REQ-OPS-002). The JAR is compiled
  in its own job (`keycloak-spi-jar`, `contents: read`, no Gradle cache) and handed over as a
  run-scoped artifact. `build-keycloak-spi` pushes by digest and checks the contents.
  After `merge` verifies the indexes, `sign` signs them and `publish` applies tags.
  None of these jobs runs Gradle.
- [ ] `promote.yml` promotes `keycloak-spi` in lock-step with the five other artifacts.
- [ ] `deploy.sh` resolves + cosign-trusts the `keycloak-spi:stable` digest and, when it changes,
  swaps the JAR into `keycloak/providers/` before the release apply, so keycloak starts on the new
  JAR **inside** the release's single restart window and the single health gate covers it.
- [ ] A release that moves the JAR and the app images starts keycloak, backend, ingest and frontend
  **once each**; no stack unit is `restart`ed, and the re-defined units go down in one `stop`.
- [ ] A release that re-pins app services without moving the JAR does not stop or restart keycloak.
- [x] A release whose `keycloak-spi` digest moved but whose JAR is byte-identical to the live one
  swaps nothing, leaves `keycloak-spi-previous.jar` alone, stops and starts nothing for it, and
  records the new digest in the marker (`scenario_spi_same_jar_under_a_new_digest_restarts_nothing`).
- [ ] On production, a release without a `keycloak-spi` source change logs the identical JAR and
  leaves keycloak out of the window's stop.
- [x] The window starts the frontend before ingest (`RT_STACK_ORDER`, `container-runtime.test.sh`,
  `scenario_spi_and_apps_move_in_one_restart_window`).
- [x] A release, re-apply or heal whose window closed healthy logs its length and exports it as
  `basetool_deploy_last_restart_window_seconds`; a no-op and a window that did not close healthy
  export nothing.
- [ ] On production, the first release with the new order shows a window shorter by about
  ingest's start on the *Ops automation* dashboard.
- [ ] A provider-JAR-only promotion auto-applies as that same apply (one window); a combined
  Keycloak-image + JAR promotion is gated until `--force`.
- [ ] A failed health gate restores the previous digest pin, config tree, units **and** JAR together,
  applies them once, records the rollback for backoff and never reports success; the log names what
  the release changed and what did not come up.
- [ ] A JAR that cannot be extracted is a recorded pre-gate failure (`FATAL`, backoff,
  `DeployFailed`) and changes nothing on the host.

**Enforced by:** `.github/workflows/release-images.yml` (`keycloak-spi-jar`, `build-keycloak-spi`, `merge`, `sign`, `publish`) · `.github/workflows/promote.yml` (matrix) · `docker/keycloak-spi/Dockerfile` · `scripts/deploy.sh` (`stage_keycloak_spi_jar`, `swap_in_keycloak_spi_jar`, `restore_previous_keycloak_spi_jar`, `explain_gate_failure`, the 5-field marker, the rollback block) · `scripts/lib/container-runtime.sh` (`rt_apply_stack`, `rt_await_stack`, `RT_STACK_ORDER`, `RT_WINDOW_SECONDS`) · `scripts/lib/deploy-observability.sh` (`record_restart_window`) · `monitoring/grafana/dashboards/11-ops-automation.json` · `scripts/deploy.test.sh` (`scenario_spi_*`, `scenario_apps_only_restart_each_unit_once`) · `scripts/container-runtime.test.sh` · **Runbook:** `docs/deployment.md` → *Keycloak provider JAR* · **Decisions:** ADR-0055, ADR-0213, ADR-0397

### REQ-OPS-013 — Idempotence fast-exit only over a verified running stack

(The ids REQ-OPS-008..012 are allocated to [`backup-recovery.md`](backup-recovery.md); this
requirement continues the series at the next free number.)

The idempotence marker (`last-deployed.digests`) records what the last **successful** deploy
applied — it says nothing about what is running *now*. Under Compose a manual `docker compose up`
without the digest-pin overlay resolves `:stable` from the **local** image cache (which `deploy.sh`
never refreshes — it always pulls by digest) and can silently start an outdated build; under Quadlet
the pin is part of each unit, so that particular path is closed, but a crash loop, a hand-stopped
service or a half-down stack still leaves the marker untouched on either runtime. `deploy.sh` must
therefore take the "no change" fast-exit **only after verifying the running stack against the
target digest set**: every app service (backend, frontend, ingest) has a container that is running,
healthy (a container without a healthcheck counts as healthy, mirroring `up --wait`), and created
from an image whose RepoDigest equals the target digest. Under Quadlet the containers are found by
the `PODMAN_SYSTEMD_UNIT` label rather than by a compose project, and a host with no unit files is
reported as such first. The run logs one `drift: <service>: <reason>` line per finding and then
distinguishes two classes, and the case where both occur:

- **Structural** — a missing container, or one on a non-target image: the release is wrong, so the
  run falls through to the normal apply path (verify, pin, pull, apply), still honouring a backoff
  so a persistently-failing re-apply does not flap every tick. It re-applies the **same** release,
  so it is not a release: it rotates no rollback anchor, and a re-apply that fails rolls nothing
  back — it is recorded as `DeployHealthRestartFailing`, never as `DeployRolledBack` or
  `DeployFailed` (REQ-OPS-003, since 2026-09-25). Its backoff is the self-heal's durations (300 s
  doubling to 1 h) from its own record, `reapply-failed.digests`, since 2026-09-26 — until then it
  was the release backoff (600 s doubling to 6 h) in `failed.digests`. An operator forces the same
  re-apply over a converged stack with `deploy.sh --reapply` (REQ-OPS-003).
- **Health only** — every divergent container is on the target image but not healthy: the release
  is right and the runtime is sick, so `deploy.sh` restarts **only** those services, with no pull,
  no signature re-verification and no release rollback, throttled by its own backoff
  (`BASETOOL_HEALTH_RESTART_BASE` / `_MAX`, 300 s doubling to 1 h). A restart that does not restore
  health is recorded in `deploy-health.prom` and raises `DeployHealthRestartFailing`, never a false
  `DeployRolledBack` ([ADR-0083](../adr/0083-deploy-bot-health-drift-targeted-restart.md)).
  **Since 2026-09-25 the restart is one restart window** (ADR-0083's amendment, the release apply's
  shape from [ADR-0213](../adr/0213-a-release-that-moves-the-provider-jar-costs-one-outage.md)):
  one `systemctl --user stop` naming the unhealthy services — which takes down with them what
  `Requires=` them and nothing they require — then a `start` of every stack unit in order, each
  waited for until healthy. Each affected unit starts exactly once; an unhealthy frontend never
  touches backend or keycloak. The heal is reported resolved, and the healthy heartbeat stamped,
  only when every one of those starts returned healthy; until then a `restart` per service returned
  once the named unit was up, so an unhealthy backend was reported resolved while ingest and
  frontend still had no container, and a frontend unhealthy beside it was started twice.
- **Both** — a structural finding outranks a health one, so the run re-applies. The re-apply does
  not recreate the unhealthy container (its unit is active, and a `start` of it is a no-op); the
  next tick finds it health-only and heals it. Such a re-apply therefore neither stamps the healthy
  heartbeat nor clears the heal's backoff record.

`--check-only` reports the pending re-apply or restart without acting. Two deliberate exclusions keep the check free of false positives:
a container still inside its healthcheck **start period** (`running/starting`) counts as
converged for that tick (`up --wait` would merely wait on it, and a re-apply racing a slow
cold boot could record a false backoff failure for a good target — a genuinely broken container
surfaces as unhealthy/restarting on a later tick; a wrong image digest drifts regardless of the
start period), and one-off `docker compose run` containers are ignored (they are not part of
the deployed stack; Podman has no equivalent, so the flag is always false there). Incident precedent: 2026-07-02, a pre-V199 backend started manually
off the stale local `:stable` tag against a V201-migrated database crash-looped while
`deploy.sh` reported "no change" and exited 0.

Even this fast-exit path (and the config-changing apply, and every healthy tick in between) runs a
**self-healing monitoring-config reconcile** when the monitoring stack is enabled: Prometheus, Alloy,
the blackbox exporter and Alertmanager serve their config from single-file bind mounts, and so does
every container exporter its mutual-TLS web configuration from the shared `monitoring/tls` tree
(REQ-SEC-093), so `deploy.sh` diffs each component's on-disk config subtree against a persisted
per-service snapshot of what it was last applied (`${STATE_DIR}/monitoring-reload/<svc>`, and
`<svc>-tls` for each unit whose definition mounts a file of `monitoring/tls`) and
**force-recreates** the service on any drift,
refreshing the snapshot only after a successful recreate. A `SIGHUP` is deliberately *not* used: the
new config is written by `mirror_dir`/`rsync` as a fresh inode, and a single-file bind mount is
pinned to the inode it was created with, so the container keeps reading the old file until recreated
(a SIGHUP would just re-read the stale inode). This is decoupled from whether *this* tick swapped a
config bundle in: an apply that was skipped, lost, or bypassed by a rollback is retried on the next
tick until the running config matches on disk — the reason the 2026-07-11 ingest `TargetDown` (a
stale `11262` scrape target after the ADR-0090 port move, held through Prometheus's pinned inode even
though the on-disk file was already correct) could not have persisted. On a Prometheus recreate
`deploy.sh` stamps `basetool_monitoring_config_applied_timestamp{component="prometheus"}`, which backs
the `PrometheusConfigStale` alert (REQ-OBS-014). Alertmanager's routing config carries secrets and is rendered
by hand, so the reconcile cannot apply it; every reconciling tick instead exports the sha256 of the
template the release carries as `basetool_alertmanager_template_info{template_sha256}`, which
`AlertmanagerConfigNotRendered` compares with the hash the render recipe stamps (REQ-OBS-014). The reconcile is best-effort and **never gates** the
deploy — a stopped monitoring service or a failed recreate only logs — and force-recreates only on an
actual content change (config edits are rare, so the brief scrape gap is negligible). Under Quadlet
the recreate is `systemctl --user restart <svc>.service` for the containers and a root
`systemctl restart alloy.service` for Alloy, which runs as a host service (the deploy account holds
exactly that one sudo grant). Before that
per-service config diff the reconcile additionally applies the monitoring **definitions** — a plain
`docker compose -p basetool-monitoring … up -d` (no `--force-recreate`) under Compose, a
`daemon-reload` plus, under Quadlet, a `systemctl --user restart` of each monitoring unit this
release re-defined and a `start` of the others — so a monitoring definition drift — a service's
memory limit, `environment`, `volumes`, or image pin, none of which the config-subtree diff can see —
is applied per service (a fast no-op otherwise).

> [!note] Closed 2026-09-22 — a changed monitoring or `acme` unit is restarted
> Found by the documentation audit the same morning and recorded here as a known gap:
> `systemctl --user start` on an **active** unit re-reads nothing, the monitoring apply said only
> `start`, and `acme` was in neither `RT_STACK_SERVICES` nor `RT_MONITORING_SERVICES` — so a
> release that changed a monitoring or `acme` unit installed it and left the old container running,
> the 2026-07-17 shape below reached by another road. `rt_monitoring_up` now honours
> `RT_CHANGED_SERVICES` exactly as `rt_apply_stack` does, and forgets a service once its restart
> succeeded, because the success path calls it twice (the monitoring apply, then
> `reconcile_monitoring_reloads`); a failed restart stays pending, so the second call is its retry.
> `acme` is the last entry of the stack order (`RT_STACK_ORDER`) and is gated like the rest of the stack, as it was
> under Compose. Locked by `scripts/deploy.test.sh`
> (`scenario_podman_changed_monitoring_and_acme_units_are_restarted`,
> `scenario_podman_acme_is_part_of_the_stack`) and `scripts/container-runtime.test.sh`.

Without the definition apply a compose-definition change
reached the running container only on a full app deploy, so on a quiet host it silently never landed —
the 2026-07-17 case where Alloy ran the stale 256M/230MiB definition for days while disk said
384M/300MiB (and cAdvisor a stale containerd mount), tripping a chronic `ContainerWorkingSetHigh`. A
host that runs the monitoring stack **must** set `BASETOOL_MONITORING_ENABLED=true` — in the host `basetool.env`,
from which `deploy.sh` reads that one key when its environment does not carry it, or as an
`Environment=` drop-in on `basetool-deploy.service`, which wins over the file. If the stack is running but
the flag is unset the reconcile gates itself off, yet the config-bundle rsync keeps rewriting
`monitoring/**` on disk every tick — so on-disk rule/scrape changes silently never reach the running
Prometheus (the 2026-07-13 drift). `PrometheusConfigStale` cannot catch that: its applied-stamp series
is written only from inside the gated reconcile, so the same condition disables both the reconcile and
its alarm. `deploy.sh` therefore logs a per-tick WARN and emits
`basetool_monitoring_reconcile_disabled{component="deploy"}` = 1 on its own textfile path, backing the
`MonitoringReconcileDisabled` alert (REQ-OBS-014). On a host with no monitoring stack running at all the
reconcile is a silent no-op — nothing scrapes the textfile there anyway.

**Acceptance**

- [ ] A matching marker over a converged, healthy stack exits 0 without pulling or restarting
  anything ("no change", running stack verified).
- [ ] On a host with monitoring enabled, a tick whose on-disk Prometheus config differs from the
  last applied snapshot force-recreates Prometheus — including on the converged no-op fast-exit —
  without pulling or re-applying the app stack; a component whose on-disk config already matches its
  snapshot is left untouched, and the reconcile never gates the deploy.
- [ ] On a host with monitoring enabled, a changed `monitoring/tls` tree restarts every monitoring
  unit whose definition mounts a file of it, a changed `monitoring/alertmanager` tree restarts
  Alertmanager, and a unit that mounts neither is left alone; the next tick restarts nothing.
- [ ] On a host with monitoring enabled, every reconciling tick — including the converged no-op
  fast-exit — applies the monitoring definitions (`up -d` under Compose, `start` of the nine units
  under Quadlet) so a definition drift is applied per service, while a fully converged monitoring
  stack (config subtree matching every snapshot) triggers no recreate.
- [ ] On a host with monitoring enabled, every reconciling tick writes
  `basetool_alertmanager_template_info{template_sha256="<sha256 of the deployed template>"} 1` to
  `alertmanager-template.prom`, and writes nothing when the release carries no template.
- [ ] On a host running the monitoring stack with `BASETOOL_MONITORING_ENABLED` unset, every tick logs a
  WARN and emits `basetool_monitoring_reconcile_disabled{component="deploy"} == 1` (the
  `MonitoringReconcileDisabled` signal); with the flag set, the gauge is `0` and the reconcile runs.
- [ ] A matching marker over a container running a non-target image digest, or a missing
  container, triggers a logged drift re-apply of the same digest set.
- [ ] A matching marker over containers that are all on the target image but unhealthy or
  restarting triggers a targeted restart of only those services — no pull, no re-verify, no
  rollback — throttled by the health-restart backoff; a failed restart updates `deploy-health.prom`
  and writes no deploy-outcome metric.
- [ ] That restart is one `stop` of the unhealthy services followed by an ordered `start` of the
  stack, never a `restart`: every unit the stop took down (the unhealthy ones and what `Requires=`
  them) starts exactly once, every other unit zero times, and „resolved" and the healthy heartbeat
  are written only after all of them are up; otherwise the log names what did not come up.
- [ ] A missing container is brought back by a `start` — never a `restart` of a running unit it
  requires — and a drift re-apply that leaves an unhealthy at-target container alone stamps no
  healthy heartbeat.
- [ ] A drift re-apply of a target inside the re-apply backoff window (`reapply-failed.digests`,
  300 s doubling to 1 h) is skipped; a failed drift re-apply records the failure there, stamps the
  `deploy-health.prom` failure gauge, and does not roll back (REQ-OPS-003).
- [ ] `deploy.sh --check-only` over a drifted stack reports "would re-apply" and applies
  nothing.
- [ ] A container inside its healthcheck start period does not trigger a drift re-apply (but a
  non-target image digest does, even during the start period); a one-off `compose run`
  container never does.

**Enforced by:** `scripts/deploy.sh` (`running_stack_drift`, idempotence check, the health-drift branch, `reconcile_monitoring_reload(s)`) · `scripts/lib/container-runtime.sh` (`rt_service_container_ids`, `rt_heal_stack`, `rt_monitoring_recreate`) · `scripts/deploy.test.sh` (self-tests, run by `.github/workflows/deploy-script.yml`) · **Runbook:** `docs/deployment.md` → *What happens on the host*, *Driving the stack*

### REQ-OPS-014 — Every prod service runs with a hardened runtime baseline

**Every** `prod`-profile container runs with the runtime-hardening baseline, not just the edge
proxy: `security_opt: no-new-privileges:true`, `cap_drop: [ALL]` with an explicit, minimal
`cap_add` allow-list, and a `pids` ceiling. The intent is defence-in-depth against a
container-escape or in-container compromise — a service that cannot escalate privileges and holds no
capabilities it does not need is a far smaller blast radius, and it matters most on the two
internet-reachable edges (`edge`, `ingest`).

> [!important] `cap_drop: [ALL]` changes what *root inside the container* may do
> Dropping every capability also drops `DAC_OVERRIDE` and `FOWNER`, and a root process without them
> is not a privileged one: it obeys the file permission bits like any other user, and it may not
> `chmod` a file it does not own. Any container that runs as uid 0 under this baseline and touches
> files owned by another uid has to be written accordingly — set the mode before handing ownership
> away, and keep the directory it writes in. `acme` broke twice on exactly this
> (ADR-0162, REQ-OPS-026).

The capability add-back set is **per service**, defined by what each image's entrypoint actually
needs:

- **App services (`backend`, `frontend`, `ingest`) and `keycloak`** run as a fixed non-root uid
  (10001 for the JVM apps, 1000 for Keycloak/Quarkus) and bind only high ports, so they need **no**
  capabilities — `cap_drop: [ALL]` with an empty add-back.
- **`postgres` (db-backend, db-keycloak) and `redis` (redis-session, redis-shared)** boot as root to chown their data dir and then
  drop to their service user via gosu, so under Docker they keep `CHOWN`/`DAC_OVERRIDE`/`FOWNER` +
  `SETGID`/`SETUID`. `no-new-privileges` still holds because gosu drops via the `CAP_SETUID` syscall,
  not a setuid binary. **That set was measured on 2026-09-16 and is wrong in both directions**
  ([`PODMAN_MIGRATION_PLAN.md` §20](../archive/PODMAN_MIGRATION_PLAN.md)): Postgres needs four of the five, `FOWNER` never among them, and
  redis needs only `SETGID`/`SETUID`. Under Quadlet all four instead run **as their own uid** — 70,
  70, 999 and 999 — read-only and with no capabilities at all ([ADR-0189](../adr/0189-stateful-containers-run-as-their-own-uid.md)).

> [!danger] For redis, a partial capability set is worse than the full one
> Its entrypoint tests `has_cap setuid && has_cap setgid` before dropping privileges and, finding
> neither, **skips the drop and runs as root** — healthy, answering `PING`, and green on every other
> check here. It then writes its append-only files as `0:0`, which the correct configuration can no
> longer open. Never remove `SETGID`/`SETUID` from redis without giving it a uid in the same edit,
> and assert the **uid of pid 1** rather than the capability list: `check-conformance.py`'s
> `containers-unprivileged` is what does that.

- **`edge`** runs as uid 101 on high ports (8080/8443) and needs **no** capabilities at all — an
  empty add-back on the one service most exposed to the internet. It runs in the host's network
  namespace under Quadlet and Compose alike; on a host the kernel redirects 80 and 443 to its ports,
  and nftables admits its outbound connections to its upstreams' loopback ports only (ADR-0439).
- **`acme`** runs as root, because lego writes its state as root, and keeps exactly `CHOWN`: it has
  to hand the issued certificates to uid 101 for the edge to read them. Nothing else — it listens on
  nothing and holds no inbound surface.

The **Quadlet units are the production posture** and are generated from the compose file, so the two
describe the same services with one runtime-specific difference each way: `NoNewPrivileges=true`,
`DropCapability=ALL` and a `PidsLimit=` on every unit, `AddCapability=CHOWN` on `acme` alone, and
`User=` 70/70/999 in place of the stateful services' compose `cap_add` sets.

Because the add-back set is not upstream-documented for the third-party images, it **must be
re-verified on every image bump** of that service before the bump is promoted (a clean boot and its
healthcheck passing). The deploy health-gate is the safety net: a wrong cap set fails the container
at start and is rolled back rather than shipped.

**A read-only root filesystem is part of the baseline under Quadlet** — all twenty units
([ADR-0190](../adr/0190-every-container-but-keycloak-runs-read-only.md)). Earlier revisions of this
requirement said the opposite — *the JVM and DB working dirs write across the filesystem* — and that
was never measured; when it was, on 2026-09-16, it was wrong in both halves. A healthy Spring Boot
module writes Tomcat's work directory, its docbase and the JVM perf data, all three under `/tmp`,
and nothing else; its own source contains no filesystem write API at all. Nine of the ten
third-party images write nothing outside their mounts or write only under `/tmp`. **No `Tmpfs=`
entry was needed for any of them**, because Podman mounts `/run`, `/tmp` and `/var/tmp` itself under
`--read-only` and copies the image's content up into them — which **Docker does not do**, and is why
this lives in the Quadlet units rather than in the compose file.

**`keycloak` needs one `Tmpfs=` to get there, and it is the entry that has to be re-verified on
every image bump.** `kc.sh start` without `--optimized` re-augments the Quarkus application at every
boot, which plain read-only stops dead. A tmpfs over the 4.7M directory it rewrites — with
`tmpcopyup`, so the image content is present — lets it start ready with the real SPI provider
compiled in, at a measured 466M of its 2560M limit. That keeps [ADR-0055](../adr/0055-keycloak-spi-jar-as-promotable-oci-artifact.md)
intact: the provider JAR stays its own promotable artifact, a provider-only change still
auto-applies, and the rollback stays at JAR level. Baking the provider into a custom image and
running `start --optimized` would buy the same property by making every provider change an
operator-gated image rebuild.

Under Docker, `read_only: true` remains required of `edge` specifically — `tmpfs` for nginx's temp
paths and `/var/cache/nginx`, which Podman does **not** supply either — because that service exists
to face the internet.

`scripts/check-conformance.py`'s `containers-read-only` asserts the posture on a running host, in
both directions: a container that should be read-only and is not, and `keycloak` becoming read-only
without this record being updated.

**The config tree is mounted read-only, everywhere** (since 2026-09-22). `/opt/basetool` is what the
deployer rewrites from the signed config bundle on every release; a container that can write into it
can change what the next release applies. `keycloak` mounted its theme, its provider directory and
`realm-export.json` writable until then. The realm export is no longer mounted into the production
container at all — production runs `start` without `--import-realm`, so the file was never read — and
`generate-quadlet.py` refuses any bind mount from the config tree without `:ro`.

**The data networks carry no egress** (since 2026-09-22, ADR-0162 as extended). `net-db-backend`,
`net-db-keycloak` and the four `net-redis-*` networks are `Internal=true` in the Quadlet units, so
`db-backend`, `db-keycloak`, `redis-session` and `redis-shared` — which are on nothing else — have no
outbound path.
*(Status 2026-09-25: applied on production — the five networks recreated `internal=true`, verified
by the missing default route in all three containers; the testing host still runs the old networks,
see `deployment.md` → Network changes are installed, not applied.)* **The compose file keeps all five non-internal, deliberately** (accepted by @greluc on 2026-09-22):
it also runs the local stacks, where the `-dev` twins publish `127.0.0.1:15432`, `:15433`, `:6379` and `:6380`
on these very networks for a developer's `bootRun`, and an internal network carries no DNAT — so
`internal: true` in compose would break every local database and Redis connection with no error at
startup. The list lives in `generate-quadlet.py` (`QUADLET_INTERNAL_NETWORKS`), which adds the key to
the units only; production publishes nothing on these networks.

**A container gets its stop grace** (since 2026-09-22). `stop_grace_period` becomes both
`[Container] StopTimeout=` (what `podman rm -f` waits before `SIGKILL`) and `[Service]
TimeoutStopSec=` fifteen seconds longer; until then only the second was generated and podman killed
every container after its 10 s default, cutting off the JVMs' graceful shutdown, the dskit drains and
PostgreSQL's clean shutdown.

**Acceptance**

- [ ] Every `prod`-profile service in `docker-compose.yml` (backend, frontend, ingest, keycloak,
  redis, db-backend, db-keycloak, edge, acme) sets `no-new-privileges:true`, `cap_drop: [ALL]` with
  an explicit (possibly empty) `cap_add`, and a `pids` ceiling.
- [ ] `backend`/`frontend`/`ingest`/`keycloak`/`edge` carry no `cap_add`; `acme` carries only
  `CHOWN`; `postgres`/`redis` carry only the chown + privilege-drop set (Compose only).
- [ ] `edge` additionally runs `read_only: true` under Compose.
- [ ] Every generated `.container` unit carries `NoNewPrivileges=true`, `DropCapability=ALL`, a
  `PidsLimit=` and `ReadOnly=true`; only `acme` adds a capability (`CHOWN`); `db-backend`,
  `db-keycloak`, `redis-session` and `redis-shared` run with `User=`/`Group=` 70, 70, 999 and 999. `check-conformance.py`'s
  `containers-unprivileged` and `containers-read-only` assert the running host.
- [ ] Every `Volume=` whose source is under `/opt/basetool` ends in `:ro`, and the production
  `keycloak` unit mounts no `realm-export.json` (`generate-quadlet.py` refuses the first,
  `generate-quadlet.test.sh` asserts both).
- [ ] `net-db-backend`, `net-db-keycloak`, `net-redis-backend`, `net-redis-frontend`,
  `net-redis-ingest` and `net-redis-session` are `Internal=true`; no unit whose every network is internal publishes a port or
  aliases the host gateway (`generate-quadlet.py` refuses it).
- [ ] Every unit with a `TimeoutStopSec=` carries a `StopTimeout=` fifteen seconds below it.
- [ ] An image bump for any of these services is only promoted after the new image has been
  booted under its unit's hardening once (clean start + healthcheck).

**Enforced by:** `docker-compose.yml` (all `prod` services) · `scripts/generate-quadlet.py` and the
generated `quadlet/systemd/*.container` · `scripts/check-conformance.py` · **Decisions:** ADR-0189,
ADR-0190

### REQ-OPS-015 — Host-side signature verification before apply

The production host **cryptographically verifies** every artifact it is about to run. Before
`deploy.sh` pulls, extracts or applies any resolved digest — the three app images and, when
present, the `basetool-config` and `basetool-keycloak-spi` bundles — it `cosign verify`s that
`image@digest` against the **release-images** workflow's keyless (Fulcio/OIDC) signature. This is
the **host half** of the supply-chain seam; `promote.yml`'s pre-flight verify (REQ-OPS-002) is the
CI half. Neither alone is sufficient: `promote.yml` verifies at promotion time in CI, but the host
re-resolves `:stable` independently on every tick, so a `:stable` tag moved out-of-band — a leaked
`packages:write` credential retagging an arbitrary digest, or a registry-side tag manipulation —
would otherwise be pulled and run **unverified** — as the service user under rootless Podman, and
as root-equivalent `docker`-group code on a Docker host. The host gate closes that TOCTOU: the tag verified at promote time is no longer
assumed to be the artifact the host pulls later.

The trusted signer identity is pinned to
`^https://github\.com/<repo>/\.github/workflows/release-images\.yml@refs/(heads/main|tags/v[0-9]+\.[0-9]+\.[0-9]+)$`
— a main-branch or release-tagged build only, never a `workflow_dispatch` build off an arbitrary
branch — and the **same** identity is used by `promote.yml`, `promote-testing.yml` and `deploy.sh`
so the halves cannot diverge. It is **anchored at both ends**: cosign matches the regexp anywhere in
the certificate SAN, so the unanchored `…@refs/(heads/main|tags/v.+)` it replaced on 2026-09-22 also
trusted `refs/heads/main-x`, `refs/heads/maintenance` and `refs/tags/vfoo` (audit item CI-SEC-01).
`scripts/check-cosign-identity.py` (repo-lint) asserts every copy is anchored, that the copies are
byte-identical after shell unquoting, and that they accept and refuse the right subjects;
`scripts/deploy.test.sh` runs deploy.sh's default against the same subjects.

The signing side matches it: `release-images.yml`'s `ref-guard` job refuses to build, push or sign
from any ref other than `refs/heads/main` or a `vMAJOR.MINOR.PATCH` tag, and a tag only when its
commit is an ancestor of `main` (audit item CI-SEC-02) — so a release identity never covers code
that did not pass review. Who may create such a tag at all is the tag ruleset's `creation` rule.
The gate is **fail-closed**: a host without `cosign` (with verification enabled) aborts the tick
rather than falling back to trusting an unverified image. A single break-glass override
(`BASETOOL_COSIGN_VERIFY=false`) exists **only** to ride out a Sigstore public-good outage that is
blocking every deploy; it is logged loudly on every skipped verification.

**Version compatibility.** cosign is not backward-compatible across majors: cosign 3.x verifies
both 2.x and 3.x keyless signatures, but cosign 2.x **cannot** verify 3.x signatures. The CI and
the host therefore run **one** pinned cosign release. Release Images, both promotion workflows,
the release verification action, controller publisher, runtime bases, sandbox and repository
checks pass it to `sigstore/cosign-installer` as `cosign-release`. The host role installs the same
release by SHA-256. Update the pins together
([`dependency-pins.md`](../dependency-pins.md)). The host must never run a lower major than the CI
signs with — otherwise the fail-closed gate blocks every deploy. Since 3.1.6, `cosign verify`
accepts a new-format bundle only with the predicate type `cosign sign` writes
(`https://sigstore.dev/cosign/sign/v1`), which every 3.x signature of this pipeline carries, so
another attestation by the same identity never counts as a signature. The binary is also kept
current for its **own** advisories, not only for signature compatibility: cosign ≤ 3.1.2 carries
GHSA-fx35-mq7g-6g98, an identity-pinning bypass that reaches `verify-blob` only and therefore never
exposed this OCI-image gate.

**A transient failure is not a supply-chain alarm.** Verification is a network round-trip — it
fetches the signature layer from GHCR and reaches the Sigstore roots — so it fails for the same
transient reasons `release-images.yml` already wraps `cosign sign` in a 5-attempt retry for. The
gate therefore **retries** (`BASETOOL_COSIGN_VERIFY_ATTEMPTS`, default 3, delay
`BASETOOL_COSIGN_VERIFY_DELAY` doubling per attempt) before it escalates, and it **captures cosign's
stderr** so both the retry log and the abort quote the actual reason. Discarding that output made a
registry blip and a forged image produce byte-identical operator-facing output. On 2026-08-05 that
cost a critical `DeployFailed` page reading "refusing to deploy an unverified/untrusted image":
the identical digest verified cleanly by hand minutes later, and the same tick had also failed to
resolve `keycloak-spi:stable` — one GHCR hiccup, two symptoms. Retrying costs at most a few seconds
on a genuinely bad signature, which still aborts fail-closed.

**Acceptance**

- [ ] A verification that fails transiently is retried before the tick aborts; only an exhausted
  retry budget escalates to the security abort and the deploy-failure metric.
- [ ] The retry log line and the abort both quote cosign's own stderr, so a registry/Sigstore error
  is distinguishable from a signature mismatch without host access.
- [ ] `deploy.sh` runs `cosign verify` (identity
  `^…/release-images\.yml@refs/(heads/main|tags/v[0-9]+\.[0-9]+\.[0-9]+)$`, anchored,
  issuer `token.actions.githubusercontent.com`) against every resolved `image@digest` — backend,
  frontend, ingest, and the config + keycloak-spi bundles when resolved — **before** the first
  `pull`, `create`/`cp` extraction or apply, and aborts the tick non-zero on any verification failure.
- [ ] A `:stable` digest that is unsigned or signed by any other identity is never pulled, extracted
  onto the host, or applied; the failure records a deploy-failure metric (surfacing `DeployFailed`).
- [ ] Verification does not run on the steady-state idempotence no-op tick (on the apply path it
  runs only once the tick is committed to applying, past the no-op and the bad-digest backoff).
- [ ] `deploy.sh --check-only` verifies every resolved digest as a dry-run signature preflight —
  reporting per artifact and exiting non-zero on failure — **without** writing a deploy metric or
  applying anything (so it does not trip `DeployFailed`); it runs even over a converged no-op stack.
- [ ] `cosign` missing on the host with `BASETOOL_COSIGN_VERIFY=true` fails the pre-flight; the sole
  documented override is `BASETOOL_COSIGN_VERIFY=false` for a Sigstore outage. "Not on `PATH`" is not
  "missing": the pre-flight also looks in `/usr/local/bin`, `/usr/bin` and `/opt/cosign/bin`, because
  sudo's `secure_path` on Rocky omits the directory the role installs into.
- [ ] The host cosign is installed by the Ansible role from the upstream release, checked against
  a sha256 pinned in the role's defaults; upgrading it is a reviewed change to that pin.
- [ ] `promote.yml` and `promote-testing.yml` verify against the identical, anchored identity
  regexp; `release-images.yml`'s reuse gate uses the same regexp narrowed to `heads/main`.
  `scripts/check-cosign-identity.py` fails repo-lint on an unanchored or divergent copy, and
  `scripts/deploy.test.sh` refuses `refs/heads/main-x`, `refs/heads/maintenance`, `refs/tags/vfoo`
  and `refs/tags/v1.9.2-rc1` while accepting `refs/heads/main` and `refs/tags/v1.9.2`.
- [ ] `release-images.yml` signs nothing unless the run's ref is `refs/heads/main` or a
  `vMAJOR.MINOR.PATCH` tag whose commit is an ancestor of `main` (`ref-guard` job, which every
  signing job depends on).
- [ ] The host role and the CI install the same pinned cosign release (`COSIGN_RELEASE`, 3.x), and
  the host never runs a lower major than the CI signs with; a host on cosign 2.x cannot verify the
  3.x signatures and is a mis-bootstrap, not a supported mode.

**Enforced by:** `scripts/deploy.sh` (`verify_signature`, `verify_digest_or_die`, cosign pre-flight)
· `scripts/deploy.test.sh` (signature-gate self-tests, including the anchored identity) ·
`.github/workflows/promote.yml` (pinned identity) · `scripts/check-cosign-identity.py` (repo-lint:
every copy anchored and identical) · `.github/workflows/release-images.yml` (`ref-guard`,
`COSIGN_RELEASE`) · `.github/workflows/promote-testing.yml` · `.github/actions/verify-one-release` ·
`.github/workflows/ansible-controller.yml` · `.github/actions/retag-verified-digest` (verification) ·
`ansible/roles/basetool_host/tasks/15-cosign.yml` · **Runbook:** `docs/deployment.md` → *Signature verification (cosign)* · **Decision:** ADR-0075

### REQ-OPS-016 — Deploy host runtime hardening

The deploy path is hardened at the host layer, beyond running as an unprivileged user:

- **The privilege boundary is a named sudo bridge, not a group.** Under rootless Podman the
  `deploy` account reaches the service user's containers through `/etc/sudoers.d/basetool-deploy`:
  the podman sub-commands its scripts run (`basetool_host_deploy_podman_subcommands`, kept equal to
  the `rt_*` seam's calls by `scripts/check-deploy-podman-allowlist.py`) and `systemctl --user *` as
  that one user, and `systemctl restart alloy.service` as root — nothing else (`22-deploy-user.yml`,
  OPS-SEC-08). `podman run` and `exec` are among them, so the boundary is still "any code as that
  user, never root". The Docker deployment's `docker` group, which is
  root-equivalent by design, does not exist on the production host.
- **Systemd sandbox.** `basetool-deploy.service` confines the `deploy.sh` process with
  `ProtectSystem=strict`, `ProtectHome=read-only`, `PrivateTmp`, `PrivateDevices`,
  `ProtectKernelTunables`/`Modules`/`Logs`, `ProtectControlGroups`, `ProtectClock`, `ProtectHostname`,
  `ProtectProc=invisible`, `RestrictRealtime`, `RestrictSUIDSGID`, `RemoveIPC`, `LockPersonality`,
  `RestrictAddressFamilies` limited to AF_UNIX/AF_INET/AF_INET6/AF_NETLINK,
  `SystemCallArchitectures=native`, a `SystemCallFilter=@system-service @mount` seccomp allow-list,
  and a `CapabilityBoundingSet=~` **blocklist** (`CAP_SYS_ADMIN`, `CAP_SYS_MODULE`, `CAP_SYS_RAWIO`,
  `CAP_SYS_BOOT`, `CAP_SYS_TIME`, `CAP_NET_ADMIN`, `CAP_MAC_ADMIN`, `CAP_MAC_OVERRIDE`,
  `CAP_SYS_PTRACE`). `ReadWritePaths` is the **narrow** set the script actually writes
  (`/etc/containers/systemd/users /etc/basetool/env.d /var/lib/basetool/deploy
  /var/lib/basetool/textfile /var/log/basetool /run/lock /opt/basetool`) — NOT the whole
  `/var/lib/basetool`, whose database and redis bind mounts are written by the containers,
  out-of-band from this sandbox.
  `RemoveIPC` makes systemd delete the `deploy` account's IPC objects when the unit stops, and
  SELinux forbids it to unlink a libpod lock (`container_runtime_tmpfs_t`) in `/dev/shm`. So the
  `deploy` account itself never runs `podman`: every podman call goes through the sudo bridge as
  the service user, and the account's own registry credential (`REGISTRY_AUTH_FILE`, read by
  skopeo and cosign) is written by `skopeo login`.
- **The journal is the only sudo record.** sudo logs every bridge call through syslog to the journal
  and `/var/log/secure`, which alloy ships to Loki. No sudoers file sets a `logfile`: the sandboxed
  deploy-account units cannot write one in `/var/log`, and giving them a `ReadWritePaths` entry for
  a second, unshipped copy would widen their sandbox for nothing. The CIS rule that asks for one
  (`sudo_custom_logfile`) is deselected in the role's tailoring, and `60-hardening.yml` removes a
  `Defaults logfile=` line from `/etc/sudoers` and fails while any sudoers file still sets one.

  > [!note] Corrected 2026-09-22 — four directives this requirement named are gone, on purpose
  > It required `NoNewPrivileges`, `RestrictNamespaces`, an **empty** `CapabilityBoundingSet` and a
  > bare `@system-service` filter. Each was measured on 2026-09-18 to make the unit unable to run on
  > the rootless platform: `NoNewPrivileges` forbids the sudo bridge above, rootless Podman *is* a
  > user namespace, sudo's switch and PAM stack need more than no capabilities, and Podman sets up
  > its container filesystem with the `@mount` family. The unit file carries the measurement for
  > each. The boundary they approximated is now the sudo bridge, which is narrower than the docker
  > group they were compensating for.
- **Keystore not world-readable.** The shared `keystore.p12` is `0640` with its group set to the
  app modules' uid and a POSIX ACL granting read to Keycloak's — under rootless Podman the
  **translated** host uids, `root:110000` plus `user:100999:r` (subuid base 100000), and an extra
  `user:basetool:r` so the backup helper, which runs as the service user, can read it. The private-key
  material is never readable by `other`; the Docker host's `root:10001` + `u:1000` is the same rule
  before translation. The per-service keystores under `/etc/basetool/secrets/tls/` (REQ-SEC-070)
  follow the same rule, each readable only by the service it belongs to (and `basetool` for the backup);
  the CA-only truststore and `ca.crt` hold no key and may be `0644`.
- **The pre-flight checks the keystore the stack will actually mount** (since 2026-09-22). Under
  Compose that is `BASETOOL_KEYSTORE_HOST_PATH` from `basetool.env`; under Quadlet it is the source of the units'
  `Volume=…:/run/secrets/keystore.p12`, which `generate-quadlet.py` fixes at
  `/etc/basetool/secrets/keystore.p12` and which never reads `basetool.env` again. `deploy.sh` checked `basetool.env` on
  both runtimes until then, so on the Podman host it could certify a file the units do not mount; it
  now reads the path out of the installed units and falls back to `basetool.env` only while no unit names a
  keystore mount (a host before its first bundle). Since REQ-SEC-070 it checks **every**
  PKCS#12 the units mount under `/run/secrets/` — each service's own keystore and the internal
  truststore — not just the first match.
- **The deployer runs from `/`.** `sudo -u <service user>` keeps the caller's working directory and
  the service user cannot enter `/root`, so `deploy.sh` started by hand from there failed every
  rootless call with `cannot chdir to /root`, which runtime detection reported as "no lingering user
  could be found". It changes to `/` right after resolving its own directory (since 2026-09-22), as
  `container-cleanup.sh` already did. The timer was never affected: systemd starts a service in `/`.
- **The sandboxed jobs start only when they can see the stack, and only when they are due**
  (since 2026-09-25). A timer only *triggers* its service (`Unit=`); none of the `basetool-*.timer`
  files pulls it in with `Requires=`/`Wants=`, which started all four deploy-account jobs at every
  boot without the timer elapsing. The four units are ordered
  `After=systemd-logind.service user@<service uid>.service` by the role's drop-in
  `20-service-user.conf` — ordering only, never a pull-in — because their sandbox
  (`ProtectHome=read-only` covers `/run/user`) never sees a runtime mounted after it was built.
  `rt_detect` runs no podman before the service user's runtime is visible, waits (bounded, 120 s)
  while a visible runtime refuses and its manager is still `initializing`/`starting`, answers a
  refusal from a `running`/`degraded` manager at once, and quotes podman's error in its refusal.
  A normal tick is unchanged: the runtime is visible and podman answers first time.
- **Token expiry is monitored (opt-in).** When the pull token **expires**, `deploy.sh` emits
  `basetool_ghcr_token_expiry_timestamp` from an operator-recorded `${TOKEN_FILE}.expiry` on every
  tick (incl. the no-op); `GhcrPullTokenExpiring` (warning, <14 d) and `GhcrPullTokenExpired`
  (critical) alert before/at the lapse, whose expiry would otherwise silently stop all deploys.
  A deliberately **non-expiring** token omits the `.expiry` file — no metric, and the alerts do
  **not** fire on absence (no `absent()` guard), so a non-expiring token is not falsely warned on.

**Acceptance**

- [ ] `basetool-deploy.service` sets the sandbox baseline above, the capability blocklist, a seccomp
  `SystemCallFilter`, and a `ReadWritePaths` that excludes the database and redis bind mounts.
- [ ] The deploy account holds no privileged group and no sudo grant beyond the three commands of
  the bridge; `22-deploy-user.yml` proves the grant works rather than only that it parses.
- [ ] The keystore is `0640` with a Keycloak read ACL (translated uid on the rootless host), never
  world-readable; the runbook and the restore procedure re-apply the ACL, which restic does not
  carry.
- [ ] `deploy.sh` writes `basetool_ghcr_token_expiry_timestamp` when `${TOKEN_FILE}.expiry` exists
  (and nothing when it does not); `ops-automation.yml` alerts on <14 d / expired only — **not** on
  absence, so a non-expiring token is not false-warned.
- [ ] No `scripts/basetool-*.timer` carries `Requires=`/`Wants=`/`BindsTo=`/`Requisite=`/`Upholds=`, and
  each names its service in `Unit=`; the role installs `20-service-user.conf` beside every unit in
  `basetool_host_deploy_account_units`, with `After=systemd-logind.service user@<uid>.service` and no
  pull-in (`container-runtime.test.sh`). On a host, `systemctl show basetool-backup.service -p After`
  names `user@<uid>.service`.
- [ ] `rt_detect` runs no podman while the runtime is not visible, waits out a refusal while the
  manager is starting, refuses at once for a running/degraded one, and its refusal carries podman's
  last error line (`container-runtime.test.sh`). After a reboot no `basetool-*` unit is `failed`.
- [ ] The role labels `/opt/basetool`, `/etc/basetool`, `/var/lib/basetool` and
  `/var/log/basetool/(backend|frontend|ingest|keycloak)` `container_file_t`, `/opt/basetool/scripts`
  `bin_t`, `/etc/basetool/deploy` `etc_t` and `/var/lib/basetool/deploy` `var_lib_t`; the host-script
  logs in `/var/log/basetool` stay `var_log_t` so logrotate can rotate them (ADR-0319,
  `tasks/40-selinux.yml`).
- [ ] No file under `/etc/sudoers` or `/etc/sudoers.d` sets a sudo `logfile`; the tailoring deselects
  `sudo_custom_logfile` and `60-hardening.yml` removes and refuses one. On a host,
  `/var/log/basetool/*.log` carries no `unable to open log file` line from sudo.

**Enforced by:** `scripts/basetool-deploy.service` (sandbox) · `scripts/deploy.sh` (`write_token_expiry_metric`,
`HOME` for the cosign cache) · `monitoring/prometheus/alerts/ops-automation.yml` (token alerts) ·
`ansible/roles/basetool_host/tasks/22-deploy-user.yml` (the sudoers bridge) ·
`ansible/roles/basetool_host/tasks/60-hardening.yml` and `defaults/main.yml` (no sudo `logfile`) ·
`scripts/basetool-*.timer`, `ansible/roles/basetool_host/templates/basetool-deploy-account-order.conf.j2`,
`scripts/lib/container-runtime.sh` (`rt_runtime_visible`, `rt_probe_service_user`, `rt_login`) ·
`scripts/container-runtime.test.sh` (the caller's credential through `skopeo login`) ·
**Runbook:** `docs/deployment.md` → *Accounts and what runs where*, *Internal keystore and
certificate rotation*, *Token rotation*

### REQ-OPS-052 — Operators log in under a personal account; root never logs in over SSH

**Status:** Accepted · **Decision:** [ADR-0308](../adr/0308-operators-log-in-under-a-personal-account-and-root-never-over-ssh.md)

Every interactive and automated SSH session on the testing and the production host uses one
personal, key-only admin account (`basetool_host_admin_user`, `greluc`), never `root`. The account
becomes root only through `sudo` **with its password**, so a stolen key alone is not root. sshd
admits that account and nothing else.

- **Two phases, and the second proves the first.** The role creates the account, its exact
  `authorized_keys`, its read grant and the audit watches while root can still log in. Root is
  locked (`basetool_host_ssh_lock_root: true`) only by a run that itself connects as the admin
  account and becomes root with its sudo password; the role refuses the lock from any other
  session and refuses an account without a password.
- **The policy** is `/etc/ssh/sshd_config.d/00-basetool-access.conf`, first in lexical order so no
  later drop-in can loosen it: `PermitRootLogin no`, `AllowUsers <admin>`, publickey only, no
  X11 or agent forwarding, local TCP forwarding only (the Loki and Grafana tunnels need it). The
  role checks the effective result with `sshd -T -C user=root` before sshd reloads. Root's
  `authorized_keys` is emptied in the same run.
- **No password for reading.** The admin account is in `adm` and `systemd-journal`, and sudoers
  grants it without a password exactly the read-only `podman` sub-commands of
  `basetool_host_admin_read_podman_subcommands` as the service user, `sshd -T` and
  `fail2ban-client status`. Everything else needs the password. sudo keeps its default
  per-terminal timestamp: an authenticated session never lends root to another session of the
  same account. `check-conformance.py --sudo` asks for the password once, locally and without
  echo, and hands it to `sudo -k -S` on each command's stdin — never on a command line, never
  cached on the host — after proving it once before the first check.
- **Generic accounts are retired.** `sysadm`, created by cloud-init, is removed once root is
  locked (`basetool_host_retired_admin_users`), together with its `NOPASSWD: ALL` grant.

**Acceptance**

- [ ] `sshd -T -C user=root,host=x,addr=192.0.2.1` prints `permitrootlogin no` and
  `allowusers <admin>` on both hosts (`check-conformance.py` → `ssh-root-login-refused`).
- [ ] `sudo -l -U <admin>` shows `(ALL) ALL` without `NOPASSWD`, and no account holds
  `NOPASSWD: ALL`. No sudoers entry sets `timestamp_type=global`: right after the admin used
  `sudo` in one session, `sudo -n true` in another session of the same account is refused.
- [ ] `ssh root@<host> true` is refused; `ssh <admin>@<host> sudo -v` asks for the password.
- [ ] auditd watches `/etc/ssh/sshd_config(.d)`, `/root/.ssh` and the admin's `~/.ssh`
  (`AuditdSshTamper`).
- [ ] An accepted root login is visible as `SshRootLoginAccepted` and on the *SSH / host auth*
  dashboard's *Accepted logins* panel.

**Enforced by:** `ansible/roles/basetool_host/tasks/23-admin-access.yml` ·
`ansible/cloud-init/hetzner-rocky10.yaml.example` · `scripts/check-conformance.py` (`--sudo`,
`ssh-root-login-refused`) · `monitoring/loki/rules/fake/basetool-log-alerts.yml` ·
**Runbook:** `docs/deployment.md` → *Management access*

### REQ-OPS-053 — The host admits only its public services, refuses redirects, and bans repeat offenders

**Status:** Accepted

The host's own firewall is default-deny on its own, not only behind the provider's cloud
firewall, and its kernel takes no routing advice from the network.

- **firewalld.** The default zone admits `ssh` and nothing else: `cockpit` and `dhcpv6-client` are closed (the host has static addresses and ignores router
  advertisements). Forwarding is off in every zone that holds an interface, because the host
  routes nothing. `LogDenied` stays `off`: the internet's background noise would put client
  addresses into the journal and Loki for 31 days without telling anyone anything new.
- **The edge's ports.** `80/tcp`, `443/tcp` and `443/udp` reach the edge through the kernel
  redirect of the `inet basetool_edge` table to its unprivileged `8080` and `8443`, which firewalld
  admits through its `ct status dnat accept` ahead of the zones (ADR-0439); no zone opens the public
  ports or the edge's own, and the role refuses a host where firewalld drops redirected traffic
  (`StrictForwardPorts=yes`) or a zone opens `8080` or `8443`. The same table limits the edge's own
  outbound traffic to its upstreams' loopback ports (REQ-SEC-093).
- **Kernel.** `/etc/sysctl.d/90-basetool-network.conf` refuses ICMP redirects and sends none
  (`all`, `default` **and** every interface — with forwarding off the kernel honours a redirect
  when either `all` or the interface allows it, and IPv6 reads the interface value), turns on
  strict reverse-path filtering and logs martians. The per-interface keys are globs
  (`net.ipv6.conf.*.accept_redirects`), so they reach an interface whatever it is called when
  `systemd-sysctl` runs and stay with it through a later rename (ADR-0402). The role reads the
  running values of every physical interface back and refuses a run whose kernel does not run
  with them. It applies the file only when the file changed, so a boot that misses a key fails
  the next run rather than being healed without a trace.
- **fail2ban.** The `sshd` jail bans after 5 failures in 10 minutes for 1 hour, doubling per
  repeat up to a week, and keeps each ban for 8 days so the doubling has something to count.
  The `recidive` jail bans a source that was banned 3 times in a day on every port for a week.
  The host carries `fail2ban-server` and `fail2ban-systemd` and nothing else of it: the `fail2ban`
  meta package's mail actions need an MTA (`exim` from EPEL), and the jails mail nobody. The jails
  ban through their own nftables table in the input hook (`nftables-multiport`,
  `nftables-allports`), because firewalld's zones never see the redirected 80 and 443, so a ban
  through firewalld would not reach the edge's traffic.

**Acceptance**

- [ ] From the internet only 22/tcp, 80/tcp and 443/tcp+udp answer, over IPv4 and IPv6; with the cloud
  firewall disabled, the host alone still rejects every other port, 8080 and 8443 included.
- [ ] `firewall-cmd --zone=<default> --list-all` lists exactly `services: ssh` and no ports, with
  `forward: no`.
- [ ] `check-conformance.py --only edge-firewall` passes.
- [ ] `check-conformance.py --only network-sysctls` passes: no redirect accepted or sent on `all`
  or any `eth*`/`en*` interface, `rp_filter` and `log_martians` on.
- [ ] It still passes after a reboot of the testing host, whose NICs are renamed after
  `systemd-sysctl` ran, and so does the role's read-back in a `--check --tags firewall` run.
- [ ] `fail2ban-client status sshd` and `fail2ban-client status recidive` both answer.
- [ ] `rpm -q fail2ban fail2ban-sendmail fail2ban-firewalld exim` reports all four as not installed.
- [ ] A ban of the `recidive` jail refuses the banned source on 443/tcp and 443/udp as well.

**Enforced by:** `ansible/roles/basetool_host/tasks/65-firewall.yml` ·
`ansible/roles/basetool_host/templates/basetool-network.sysctl.conf.j2` ·
`ansible/roles/basetool_host/templates/fail2ban-jail.local.j2` ·
`ansible/roles/basetool_host/tasks/70-edge.yml` · `ansible/roles/basetool_host/templates/basetool-edge.nft.j2` ·
`scripts/check-conformance.py` (`network-sysctls`, `edge-firewall`) · **Decision:** ADR-0402, ADR-0439 · **Runbook:** `docs/deployment.md` → *Management
access*

### REQ-OPS-018 — Redis session store: durable persistence and a session-safe memory ceiling

The Redis instance backing Spring Session (frontend) and the ingest handoff staging — and, for the
exchange, the backend's registry mirror, revocations and key deny list under `exchange:*` and the
gateway's quotas, byte budget and idempotency results under `ingest:xch:*` (ADR-0221,
REQ-XCH-023) — runs with a durability and memory posture matched to a store whose loss forces users
to re-login — **not** a throwaway cache (ADR-0074). Two instances carry it since ADR-0388:
`redis-session` holds Spring Session, short-lived order money drafts and opened confirmations.
`redis-shared` holds the cross-service data. Both keep AOF,
RDB and `noeviction` (an evicted revocation re-opens access as surely as an evicted session logs a
member out):

- **Durable persistence — RDB + AOF.** `--appendonly yes --appendfsync everysec` makes AOF the
  primary durability layer (~1 fsync/s regardless of write volume; ~1 s worst-case loss on a crash),
  and `--save "60 1"` keeps a compact RDB snapshot for fast restart. On restart Redis loads the AOF.
  This bullet said the save cadence also existed "to keep the `RedisRdbStale` probe green" until
  2026-09-08; **no cadence can do that**, because Redis snapshots only when a key changed, so an idle
  store's save age climbs regardless — which is what made the unguarded probe page twice that night.
  The probe checks for pending changes (see Observability below). Each instance keeps its RDB and AOF
  files on its own mount: `/var/lib/basetool/redis` for sessions and `/var/lib/basetool/redis-shared`
  for shared data. REQ-OPS-010 excludes both instances' data from off-site backups. The
  `appendfsync always` mode (one fsync per write, the pre-M-7 pathology) is deliberately **not** used.
- **Bounded memory — explicit ceiling below the cgroup.** `redis-shared` runs `--maxmemory 768mb` (ADR-0221; 384mb until WP 2.1 of epic #2078) below its 1024 MB
  container limit and `redis-session` `384mb` below 512 MB (ADR-0388, ADR-0085's session sizing), leaving copy-on-write headroom for the RDB / AOF-rewrite forks and fragmentation,
  so Redis manages the boundary itself instead of ceding it to the kernel OOM-killer. Raised from
  `192mb` / 256 MB by ADR-0085 for the 5000-account session index; this requirement kept quoting the
  pre-ADR-0085 pair until 2026-09-08, so its acceptance list contradicted the shipped compose file.
  The route jobs (REQ-TRADE-039) share `redis-shared`: a stored result with five routes of 10 stops,
  20 commodity lots and 10 ships takes 93 KB (measured with random ids, which compress worst;
  `StoredRouteTest` keeps it below 128 KB), an edit's single route about a fifth of that, a job's request
  a few KB. A member keeps at most 40 jobs (`traderoute.jobs.kept`) for 30 minutes after they end, so
  4 MB at the very most and well below 1 MB with ordinary editing; 100 members at that maximum at the
  same time take about 400 MB.
- **Session-safe eviction — `noeviction`.** `--maxmemory-policy noeviction` is **mandatory**:
  evicting a session key is a silent logout, so at the ceiling Redis refuses **new** writes (a failed
  login) while every live session survives. An evicting policy (`allkeys-*` / `volatile-*`) is a
  defect here.

Each instance's two command lines — its `-dev` service and its prod service (which additionally
carries `--aclfile`) — stay in lockstep on these persistence/memory flags, and `redis-session`'s
carry `--notify-keyspace-events Egx`, which Spring Session needs and the frontend's own ACL user may not
set itself (REQ-SEC-068). The posture is
**observable**: because `--maxmemory` is set (`redis_memory_max_bytes > 0`), the `RedisMemoryHigh`
leading-indicator alert is functional (it self-guards on that being non-zero and was inert while
maxmemory was unset), and `RedisEvictions` is a misconfiguration tripwire (any eviction under
`noeviction` means the policy was wrongly changed) — both in the alert catalog (REQ-OBS-005).

The **persistence** alerts distinguish a broken snapshot from an idle one. `RedisRdbStale` requires
`redis_rdb_changes_since_last_save > 0` alongside the hour-old timestamp: Redis clears that counter
only on a successful save and restores it when a fork fails, so pending-and-unsaved is a real
failure while pending-zero is a quiet store. The failure modes the guard does not cover get their
own direct rules — `RedisRdbSaveFailing` on `rdb_last_bgsave_status:err` (5 min, independent of write
volume) and `RedisAofWriteFailing` on `aof_last_write_status:err`, which is the first alert this
posture has ever had on the **primary** durability layer.

**Acceptance**

- [x] The four Redis command lines in `docker-compose.yml` (`redis-session`, `redis-shared` and their
  `-dev` twins) set `--appendonly yes --appendfsync everysec`, `--save "60 1"` and
  `--maxmemory-policy noeviction`; `redis-session`'s pair sets `--maxmemory 384mb` and
  `--notify-keyspace-events Egx`, `redis-shared`'s `--maxmemory 768mb`; the prod services keep
  `--aclfile`.
- [x] Each `--maxmemory` (384mb, 768mb) is strictly below its container memory limit (512M, 1024M)
  so a snapshot / AOF-rewrite fork has copy-on-write headroom.
- [x] The eviction policy is `noeviction`; no `allkeys-*` / `volatile-*` policy is configured.
- [x] `RedisMemoryHigh`, `RedisEvictions`, `RedisRdbStale`, `RedisRdbSaveFailing` and
  `RedisAofWriteFailing` exist in `infrastructure.yml` and their descriptions match this posture
  (768mb maxmemory, noeviction semantics, AOF-primary durability).
- [x] `RedisRdbStale` carries the `and redis_rdb_changes_since_last_save > 0` guard, so an idle store
  with an ageing snapshot does not page. Pinned by
  `monitoring/prometheus/tests/redisrdbstale_idle_guard_test.yml`.

*Ticked against the repository (`docker-compose.yml`, `quadlet/systemd/redis-session.container`,
`quadlet/systemd/redis-shared.container`, `infrastructure.yml`); production carries these values
through the Quadlet units of the release it runs.*

**Enforced by:** `docker-compose.yml` (`x-redis` template + the `redis-session` / `redis-shared` services) · the generated
`quadlet/systemd/redis-session.container` and `redis-shared.container` (`Exec=` carries the prod line; `quadlet-drift` keeps it equal) ·
`monitoring/prometheus/alerts/infrastructure.yml` (Redis memory/persistence alerts) · **Decision:** ADR-0079

### REQ-OPS-019 — Containers with a wget-HTTPS healthcheck reap orphaned subprocesses (PID-1 zombie reaping)

**Scope rule: this applies to *every* container — in either compose file —
whose PID 1 is not an init and whose healthcheck fetches an `https://` URL with BusyBox `wget`.** It
is not a JVM property: `grafana` carries the identical probe against its own TLS port with a Go
binary as PID 1, and Go does not reap orphans either. Without an init such a container leaks one
`ssl_client` zombie per 30 s probe into its `pids: 512` cap — roughly four hours to exhaustion —
after which every `fork()` is refused: the healthcheck itself can no longer run
(`/bin/sh: can't fork: Resource temporarily unavailable`), so the container reports `unhealthy`
while a server that needs no fork keeps serving. When adding any service, check the probe, not the
runtime.

Every JVM app service (`backend`, `frontend`, `ingest`) runs with a zombie-reaping init as PID 1
(`init: true`, Docker's bundled tini). The image entrypoint `exec java …` makes the JVM PID 1, and a
bare JVM does **not** `wait()` on children reparented to it. Their production healthcheck is the
shared Rust probe `/app/healthcheck` (ADR-0527). It performs TLS in-process and forks nothing.
The init stays, so
an orphan of any later probe or helper is still reaped. A BusyBox `wget https://…` probe, which
these images ran until the probe needed a client certificate, forks an `ssl_client` TLS helper it
does not reap, which on exit reparents to PID 1 and, with
no reaper, lingers as a `<defunct>` zombie. One zombie accumulates **per probe** (≈1 / 30 s) until the
container's `pids` cgroup ceiling (REQ-OPS-014, 2048) is exhausted — at which point the JVM can no
longer create an OS thread (`pthread_create failed (EAGAIN)`, a native-thread OOM) at ≈17 h uptime,
**independent of heap and of `jvm_threads_live`** (which stays flat, so `JvmThreadsHigh` never catches
it — the leak is non-JVM pids). `init: true` inserts tini as PID 1, which reaps these orphans while
still `exec`-ing the JVM and forwarding signals (graceful shutdown and `stop_grace_period` unchanged);
it needs no capability and is compatible with `no-new-privileges` + `cap_drop: [ALL]` (REQ-OPS-014).
Keycloak (bash `/dev/tcp` probe), Postgres (`pg_isready`) and Redis (`redis-cli`) fork no TLS helper
and are unaffected. Incident precedent: 2026-07-12, `ingest` (the longest-lived continuous uptime of
the three) exhausted its `pids` cap this way and entered a restart loop; `716` container processes
were `712 × (ssl_client) Z`.

**Acceptance**

- [ ] `backend`, `frontend` and `ingest` (via their `x-*` compose templates) **and `grafana`** set
  `init: true`, which the generator carries into the units as Quadlet's `RunInit=true` (a
  `PodmanArgs=--init` until 2026-09-22); a prod container
  that runs a wget-HTTPS healthcheck with a bare runtime as PID 1 is a regression.
- [ ] A long-lived (>17 h) app container's `pids` count stays flat instead of climbing ≈1 per 30 s
  healthcheck — no `<defunct>` `ssl_client` accumulation (spot-check: `docker exec <svc> sh -c 'cut
  -d" " -f3 /proc/[0-9]*/stat | sort | uniq -c'` shows no growing `Z` count).
- [ ] Host-side cross-check that needs no working `fork()` in the container (the spot-check above
  cannot run once the cap is hit, which is exactly when it matters): for each container,
  `pids.current` in its cgroup stays well under `pids.max` — under rootless Quadlet that is
  `/sys/fs/cgroup/user.slice/user-<uid>.slice/user@<uid>.service/app.slice/<svc>.service/`
  (the path `scripts/cgroup-container-metrics.py` reads), under Docker
  `/sys/fs/cgroup/system.slice/docker-<id>.scope/` — and
  `ps -eo stat,ppid | awk '$1 ~ /^Z/ && $2 == <container host PID>'` counts zero zombies.
- [ ] `ContainerPidsHigh` (REQ-OBS-014) covers the service — it is cap-relative
  (`basetool:container:pids / basetool:container:pids_max > 0.8`, recording rules fed by the cgroup
  collector on the Podman host and by cAdvisor's `container_threads` on a Docker one) and unscoped by name, so a new service is
  monitored automatically.
- [ ] `.github/scripts/check_pid1_reaping.py` passes. It resolves each service's *effective* probe
  the way Docker does (explicit compose `healthcheck` first, else the image's `HEALTHCHECK` — which
  for our own images it reads out of the Dockerfiles, since the dev-profile services declare no
  compose healthcheck at all) and fails the build on any forking probe without a reaping PID 1.

**Defence in depth.** Three independent layers, because both incidents were silent until the cap was
already exhausted: (1) `init: true` on the **shared** templates — `x-backend` / `x-frontend` /
`x-ingest` in `docker-compose.yml` and `x-mon-base` in `docker-compose.monitoring.yml`, the latter
covering **all 13** monitoring services rather than only grafana, so switching any of them to an
HTTPS probe cannot re-arm the leak; (2) the CI gate above, which blocks the regression at review
time; (3) `ContainerPidsHigh` as the runtime backstop for a task leak from any *other* source.

**Enforced by:** `docker-compose.yml` (`x-backend` / `x-frontend` / `x-ingest` templates, `init:
true`) · `docker-compose.monitoring.yml` (`x-mon-base` anchor, `init: true`) ·
`.github/scripts/check_pid1_reaping.py` (wired into the `pid1-reaping` check of
[`repo-lint.yml`](../../.github/workflows/repo-lint.yml), with a self-test that keeps it from
passing vacuously) · the spot-checks in the acceptance list above

### REQ-OPS-020 — Container resource limits are derived from measurement, never from a ratio

Every `memory:` and `cpus:` limit in `docker-compose.yml` and `docker-compose.monitoring.yml`, and
every runtime sizing knob derived from one (`MaxRAMPercentage`, `GOMEMLIMIT`, Postgres
`shared_buffers` / `effective_cache_size` / `work_mem`, Redis `maxmemory`, HikariCP
`maximum-pool-size`), is **derived from a production measurement, and that measurement is recorded
in the [sizing ledger](#sizing-ledger) below**. Changing any of them without a measurement to point
at is a defect, even when the direction is "safer".

Amended 2026-09-25 (ADR-0214): the measurements moved from compose comments into this ledger.

This requirement exists because the same error class has shipped four separate times, always by
applying a **percentage or a ratio** where a **budget** was needed:

- `alloy` was raised 192M → 256M → 384M → 512M against a working set that was mostly its own
  memory-mapped binary — page cache expands to fill whatever limit it is given, so the ratio always
  crept back (ADR-0085).
- The JVM limits were raised on the reasoning that "the alert keys off the working_set/limit ratio,
  so it auto-adjusts" — but `MaxRAMPercentage` is a ratio too, so the heap ceiling scaled with the
  limit and the watched fraction never moved (PR #1419).
- Postgres `shared_buffers` was scaled up alongside the container RAM for a projected
  "5000-account working set", reaching **4.75× the size of the entire database** (#937).
- `prometheus` and `tempo` carry deliberate deviations from the `GOMEMLIMIT = 75 %` convention;
  both are recorded *as exceptions with their measurement* rather than silently normalised.

**The binding rules:**

1. **Size from a measured peak over a window of at least seven days, and state the multiple.**
   "1536M is 5.2× the measured 295 MB working-set peak" is a sizing; "2/3 of the limit" is not.
2. **Pick the right metric for the runtime.** `container_memory_rss` (anonymous) for Go and JVM
   services — never `container_memory_working_set_bytes`, which counts the reclaimable mapped
   binary and cannot cause an OOM. **Postgres is the exception**: `shared_buffers` is POSIX shared
   memory and lands in the cgroup `cache` term, so a DB container is read from its working set.
3. **Never re-apply a percentage to a limit that moved.** Re-derive the absolute budget:
   `ceiling + measured overhead ≤ ~80 % of the limit`.
4. **Check the floor before tuning a ratio.** If `used + overhead` already exceeds the target, no
   percentage exists that fits and the container is simply undersized.
5. **CPU is sized from absolute throttled seconds**, not from a peak or an average throttle ratio
   (they routinely disagree by two orders of magnitude). A quota is a burst ceiling, not a
   reservation: overcommitting the sum past the physical core count is permitted and expected.
6. **Record what would trigger a re-review** — the growth that would invalidate the multiple.
   And when a re-review finds a rise, **attribute it before reading it as load**: split the peak by
   container generation first, because a resident set that stepped at an image bump did not grow
   with traffic. Tempo's 2026-08-29 re-measurement (#1705) is the worked example — its three
   **3.0.2** container generations peaked at 479.8 / 486.0 / 523.1 MiB and both **3.0.3**
   generations at 595.3 / 665.3 MiB, a ~27 % step at the version boundary that the previous reading
   had attributed to trace volume. (Bare versions on purpose: written as a full `image:tag` this
   sentence reads as a pin, and the image-pin gate would rewrite the historical 3.0.2 to today's
   tag — erasing the very comparison it makes.) `max_over_time(container_memory_rss{name="…"}[30d])` returns one
   series per generation, so the split costs nothing.
7. **The sum of all limits across both compose files stays under the host budget with real
   headroom** (ADR-0085's `~14 GB` review trigger on the 16 GB CPX42). Exceeding it is not
   forbidden but requires an explicit owner decision recorded in ADR-0085, because the sum bounds
   the pathological simultaneous-spike case the limits exist to survive.

#### Sizing ledger

Host: Hetzner CPX42, 8 vCPU / 16 GB (15.24 GiB MemTotal). Unless a row says otherwise, figures are
the 7-day production peaks ending 2026-08-03 (#937); "2026-09-13" rows are the CPU re-measurement
under real use, whose stall is `throttled seconds / throttled periods`. A CPU quota is a burst
ceiling (rule 5), so its headroom is the stall it removes, not a multiple.

**Sum of memory limits** (recomputed 2026-09-26 from the declared values): app 10 304 MiB +
monitoring 4208 MiB = **14 512 MiB (14.17 GiB)**, **above** ADR-0085's ~14 GB trigger since Redis
went to 1024M (ADR-0221) — accepted by the owner on 2026-09-26 as rule 7 requires, recorded in
ADR-0085's status line. It was 14 000 MiB (13.67 GiB) on 2026-09-25. On the production host,
where `alloy` (512M) and `node-exporter` (32M) are host services without a container limit, the
18 Quadlet units' `Memory=` lines sum to **13 968 MiB** with Redis at 1024M (13 456 MiB before it;
read on production 2026-09-28, ADR-0221 amendment 2). ADR-0388's session store and its exporter
add 544 MiB: app 10 816 MiB + monitoring 4240 MiB = **15 056 MiB (14.70 GiB)** declared, and the
20 Quadlet units sum to **14 512 MiB**. The owner's acceptance of that sum under rule 7 is part of
the cut-over (#3493). ADR-0439's healthcheck JVM raises `ingest` 512M → 576M: app 10 880 MiB +
monitoring 4240 MiB = **15 120 MiB (14.77 GiB)** declared, and the 20 Quadlet units sum to
**14 576 MiB**, accepted by the owner on 2026-12-06 under rule 7 and recorded in ADR-0085. Its
amtool healthcheck raises `alertmanager` 48M → 64M: app 10 880 MiB + monitoring 4256 MiB =
**15 136 MiB (14.78 GiB)** declared, and the 20 Quadlet units sum to **14 592 MiB**, accepted by the
owner on 2026-12-06 under rule 7 and recorded in ADR-0085. Neither count includes the one-shot
`backend-migrate` (768M), which exits before the backend starts. The 2026-09-13
figure of 4368 MiB monitoring still counted `cadvisor` (128M) and the docker-socket proxy (32M),
both removed 2026-09-22. CPU quotas total 17.0 vCPU on 8 physical (overcommit is intended).

`docker-compose.yml`

| Service     | Knob                                        | Value                | Measured figure                                                                                                   | Headroom                                                                                   |
|-------------|---------------------------------------------|----------------------|-------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| db-backend  | `memory`                                    | 1536M                | 7 days to 2026-12-31 UTC, 20 160 samples, one container generation. Working-set peak 639.3 MiB at 512 MiB, 495.0 MiB before the import and 634.8 MiB during it.                        | 2.40× peak. At comparable load, peak + 256 MiB projects to 895.3 MiB (58.3%). Review at 80% of the limit.                                                         |
| db-backend  | `cpus`                                      | 4.0                  | 2026-09-13: 161.1 s throttled over 703 events in 29 h (229 ms stall) at 0.024 cores average                       | burst room for one backend process per Hikari connection                                   |
| db-backend  | `shared_buffers`                            | 768MB                | 7-day peak 526.2 MiB after the catalogue import on 2026-12-31 (pg_database_size_bytes)                                                                                             | 1.46× the database. Review on PostgresDatabaseOutgrowsSharedBuffers above 614.4 MiB for an hour.              |
| db-backend  | `effective_cache_size`                      | 1024MB               | Host MemAvailable at least 7.69 GiB in the same seven days                                                        | 1.95× the database (planner estimate, no allocation)                                       |
| db-backend  | `work_mem` / `maintenance_work_mem`         | 8MB / 64MB           | 0 temp files                                                                                                      | proven sufficient; unchanged                                                               |
| db-backend  | `max_connections`                           | 150                  | peak 31 / average 4.7                                                                                             | covers the 100-slot Hikari pool + exporter, Flyway, admin                                  |
| db-backend  | `max_locks_per_transaction`                 | 256                  | 2026-12-19: 962 stock rows in 648 lots; a Lager-wide stock action holds one advisory lock per lot | lock table at least 256 × 150 = 38 400 locks, 59× the lot count (9 600 at the default 64); 13.7 MiB more shared memory than 64, measured on `postgres:18-alpine`; `PostgresLockTableFilling` warns at 50 % |
| db-keycloak | `memory`                                    | 512M                 | working-set peak 87 MB; database 39.4 MB                                                                          | 5.9× peak                                                                                  |
| db-keycloak | `cpus`                                      | 1.0                  | 23 s throttled in 7 days, peak ratio 1.5 %, average 0.132 %                                                       | unchanged                                                                                  |
| db-keycloak | `shared_buffers` / `effective_cache_size`   | 128MB / 384MB        | database 39.4 MB, cache hit 99.998 %                                                                              | 3.3× / ~10× the database                                                                   |
| db-keycloak | `work_mem` / `maintenance_work_mem`         | 4MB / 32MB           | 0 temp files                                                                                                      | proven sufficient; unchanged                                                               |
| db-keycloak | `max_connections`                           | 120                  | peak 20 / average 3.0                                                                                             | covers Keycloak's ~100 pool + exporter, admin                                              |
| keycloak    | `memory` (the image's heap is ~70 % of it)  | 2560M                | working-set peak 922 MB (36 %), `rss` 32.7 %; heap 729 committed / 400 used of ~1792 MB; GC ≤ 0.07 %              | 2.8× working set; kept for the 5000-account token/refresh burst                            |
| keycloak    | `cpus`                                      | 3.0                  | 2026-09-13: 34.3 s over 216 events in 13 h (159 ms stall)                                                         | burst ceiling; each stall is login latency                                                 |
| backend     | `memory`                                    | 2048M                | working set 1108 MB (2026-07-25); `rss` 55.6 %                                                                    | 1.8× working set; the 2048M → 1792M lever (ADR-0085) stays un-taken                        |
| backend     | `MaxRAMPercentage` / `InitialRAMPercentage` | 57 / 35              | heap 684 committed / 647 used; overhead 438 MB (nonheap 230 + other native 208, 2026-07-25)                       | ceiling 1167 MB = 1.7× committed; 1167 + 438 + 45 probe = 1650 MB = 81 % of limit; initial 717 MB |
| backend     | `cpus`                                      | 3.0                  | 2026-09-13: 19.2 s over 418 events in 13 h (46 ms stall)                                                          | burst ceiling                                                                              |
| backend     | Hikari `maximum-pool-size` (application-prod.yml) | 100            | active peak 10, total 30, pending 0, timeouts 0, acquire max 0.444 s                                              | ~10× demand; kept for the ADR-0078 live-update burst; re-open only if pending stays 0 through one |
| redis       | `memory`                                    | 1024M                | `rss` peak 28.5 MB (at the 512M limit then)                                                                       | above `maxmemory` for the RDB/AOF-rewrite fork's copy-on-write pages                       |
| redis       | `maxmemory` (`noeviction`)                  | 768mb                | used peak 7.07 MB (1.8 %), 8191 keys, 0 evictions; linear projection to 5000 accounts ≈ 43 MB                      | the session projection plus the exchange's 128 MiB budget, with room (ADR-0221); at the ceiling writes are refused (ADR-0079) |
| redis       | `cpus`                                      | 1.0                  | 545 s throttled in 7 days (0.661 % average); use 0.015 cores at peak                                              | burst room for the single-threaded loop plus AOF/RDB threads                               |
| frontend    | `memory`                                    | 1792M                | heap 529 committed (2026-07-25), 493 committed / 472 used (#937); overhead ~406–420 MB                            | at HotSpot's 1792 MB server-class line (ADR-0175); G1 is also set explicitly               |
| frontend    | `MaxRAMPercentage` / `InitialRAMPercentage` | 50 / 35              | as above                                                                                                          | ceiling 896 MB = 1.7× committed; 896 + ~420 + 45 probe = 76 % of limit; initial 627 MB      |
| frontend    | `cpus`                                      | 2.0                  | 1506 s throttled in 7 days (0.725 % average, 66.7 % peak ratio); 5-minute peak 0.18 cores                         | burst ceiling for render + JIT bursts                                                      |
| ingest      | `memory`                                    | 576M                 | working set 337 MB (66 % of the 512M then, 2026-07-25); `rss` 69.9 %                                              | 77 % worst case (below); 512M → 576M for the healthcheck JVM (ADR-0439)                    |
| ingest      | `MaxRAMPercentage` / `InitialRAMPercentage` | 53.3 / 44.4          | heap 248 committed / 118 used; overhead 89 MB                                                                     | ceiling 307 MB = 1.2× committed; 307 + 89 + 45 probe = 441 MB = 77 % of limit; initial 256 MB; Serial GC by choice |
| ingest      | `cpus`                                      | 1.5                  | 452 s throttled in 7 days (0.245 % average, 76.7 % peak ratio); 5-minute peak 0.10 cores                          | burst room for handshake + JWT + relay                                                     |
| edge        | `memory` / `cpus`                           | 352M / 1.0           | none recorded; includes the 128m catalogue cache tmpfs                                                            | measure before the next change                                                             |
| acme        | `memory` / `cpus`                           | 128M / 0.5           | none recorded                                                                                                     | measure before the next change                                                             |

JVM overhead is `nonheap + other native` and is budgeted absolutely: `ceiling + overhead ≤ ~80 %` of
the limit (rule 3). The overhead of the three applications retains the budget for the Java
probe (ADR-0439, measured `RssAnon` 45 MB and `VmHWM` 69 MB under a 1.5-CPU quota).
The native production probe (ADR-0527) does not reduce the approved limits.
Every JVM figure above was measured with 96-bit object headers and on the
collector of its time; REQ-OPS-030's pending re-measurement replaces them.

`docker-compose.monitoring.yml` — every service is Go; `GOMEMLIMIT` is 75 % of the limit unless the
row says otherwise, checked against the live heap (`go_memstats_heap_alloc_bytes`). No service here
has a `cpus:` quota, deliberately: all containers together averaged 0.256 cores (3.2 % of the host)
with this stack under half of it, and a throttled exporter or Prometheus gaps the very series an
incident needs. The memory limit plus `oom_score_adj` is the runaway guard.

| Service                    | `memory` | `GOMEMLIMIT`       | Measured figure                                                                                                              | Headroom                                                               |
|----------------------------|----------|--------------------|------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------|
| prometheus                 | 1024M    | 900MiB (88 %)      | live heap 225.1 MiB, resident 336.0 MiB, `rss` 32.8 %                                                                        | 4.0× heap; the 88 % is a recorded exception for 180-day WAL replay     |
| grafana                    | 1024M    | 768MiB             | working-set peak 528.7 MiB (51.6 %); not scraped, so no `go_*`; 192M and 512M both OOM-cycled                                | 1.9× working set                                                       |
| loki                       | 384M     | 288MiB             | live heap 76.7 MiB; anon 261.3 MiB (68.0 %)                                                                                  | 3.8× heap                                                              |
| tempo                      | 1G       | 768MiB             | 7 days to 2026-08-29 (#1705): `rss` peak 665.3 MiB (65.0 %), working set 819.5 MiB; heap sawtooth peak 641.6 MiB             | 1.5× `rss`; re-measure first at an image or trace-volume change        |
| alloy (local stacks only)  | 512M     | 360MiB (budget)    | 21 days to 2026-08-02: `rss` flat 190–217 MB, heap 154 MiB, non-Go overhead ~47 MiB, anon 40.5 %                              | 360 + 47 = 407 MiB ≈ 80 %; on production a host service, same budget   |
| alertmanager               | 64M      | 36MiB (56 %)       | live heap 7.7 MiB; anon 23.2 MiB without a healthcheck; with the amtool healthcheck (ADR-0439, local, 8 min of alert traffic, no swap, 2026-12-06) peak 56.0 MB, anon 31.4 MB, 0 limit hits; at 48M 24 055 limit hits and ~922 000 file refaults in 10 min | 2.1× anon at the healthcheck's peak; `GOMEMLIMIT` stays, the room above it holds amtool |
| node-exporter              | 32M      | 24MiB              | live heap 2.6 MiB; anon 10.7 MiB (33.4 %)                                                                                    | 9.2× heap; on production a host service with its own drop-in           |
| postgres-exporter-backend  | 32M      | 24MiB              | live heap 3.6 MiB; anon 13.6 MiB (42.4 %)                                                                                    | 6.7× heap                                                              |
| postgres-exporter-keycloak | 32M      | 24MiB              | live heap 3.4 MiB; anon 42.3 %                                                                                               | 7.1× heap                                                              |
| redis-exporter             | 32M      | 24MiB              | no `go_*` (Go collector disabled); anon 12.8 MiB (40.0 %)                                                                    | 2.5× anon                                                              |
| blackbox-exporter          | 64M      | 44MiB              | live heap 9.8 MiB; anon 47.6 % (was 30.5 MiB = 95.3 % of the former 32M, 2026-08-02)                                         | 4.5× heap                                                              |

**Enforced by:** the [sizing ledger](#sizing-ledger) above · the measurement runbook in
[`monitoring/README.md`](../../monitoring/README.md) → "Container memory sizing" · the capacity rule
and its measured revisions in [ADR-0085](../adr/0085-scale-user-sync-and-stack-capacity-for-5000-accounts.md).

**Acceptance**

- Every limit and derived knob has a row in the sizing ledger naming the measured figure and the
  headroom it retains; a changed limit changes its row in the same PR.
- No sizing change is merged whose justification is a percentage of the container limit, a
  round-number bump, or "to be safe", without a measurement.
- The sum of limits is recomputed and recorded in the ledger whenever any limit changes.

### REQ-OPS-021 — Each image is built once per change of its inputs; the release tag and main pushes re-tag the rest

A release fires `release-images.yml` **twice for one commit**: the release PR merges to `main`, then
`release-publish.yml` tags that same merge commit `vX.Y.Z`. Both pushes are wanted — the first
produces `:edge` / `:sha-<short>`, the second the semver tags — and the
`release-images-${github.sha}` concurrency group serialises them so they cannot contend for the same
GHCR packages. Serialised, the two pipelines **add up**: v1.5.53 spent 6:56 on the main run and a
further 11:40 on the tag run to produce bit-equivalent images.

A commit is therefore built **once**. The tag run resolves the `:sha-<short>` index the main-branch
run pushed and applies the semver tags to that digest with `docker buildx imagetools create` — a
registry-side manifest operation that moves no layer, and the same operation `promote.yml` performs
for `:stable` (REQ-OPS-002). The release tags then point at the exact digest that was built, scanned
and signed on `main`, which is a **stronger** guarantee than two independent builds of one source
tree: `:1.5.53` and `:sha-<short>` can no longer be two different images.

**One consequence has to be handled rather than inherited: the baked version string.** Because the
tag run does not build, everything baked into the image is fixed while `main` builds — *before*
`release-publish.yml` creates the tag. `git describe --tags` on the release commit therefore
answers with the PREVIOUS release plus a commit count, and the footer of v1.8.4 read
`v1.8.3-9-gc2f77a5cb` — a correct description of the commit, and the wrong name for the release
sitting on it. Measured 2026-09-15: main build 12:50:47, tag run 12:51:14 with the build skipped.
This workflow's own comment promised "tag pushes resolve to the tag name verbatim", which had
quietly stopped being true; a version string cannot be wrong loudly, and it was reported twice by
the owner before it was chased.

Rebuilding on the tag would fix it and is the wrong trade: it is the entire saving above, and it
gives up the byte-identity guarantee that makes a rollback to `:1.8.4` or `:sha-<short>` land on the
same content. **The release version is knowable without the tag** — `release-prepare.yml` writes it
into the CHANGELOG, on the very commit being built. `.github/scripts/app_version.py` therefore
prefers the newest dated CHANGELOG section *when it carries no tag yet*, and falls back to
`git describe` in every other case, so only the release commit is affected.

**A build without `git` still has a version, and still stores its configuration-cache entry.** The
frontend stamps `build-info.properties` from `-PappVersion` when that property is set and from
`git describe --tags --always --dirty` otherwise, falling back to the project version. That `git`
call is a `providers.exec` value source, and a value source whose process cannot start is a
configuration-cache **problem**, not a caught exception: Gradle discards the entry and fails the
build although the version fell back and every task succeeded. Neither `runCatching` around the
read nor `-PappVersion` prevents it, because the source is computed when the entry is stored rather
than when the value is read. `frontend/build.gradle.kts` therefore registers the value source only
when `rootDir/.git` exists **and** a `git` executable is on `PATH`, and takes the project version
when either is missing. The image build is unaffected either way: `docker/app/Dockerfile` passes
`--no-configuration-cache`, which is why its git-less `eclipse-temurin` builder never hit this.

**Nothing but a deliberate check reaches that path**, which is why one exists: an Actions runner
always carries `git`, and the one git-less build this project runs is the image build, which has
the configuration cache off. `scripts/check-gitless-config-cache.sh` therefore makes `git`
unreachable itself. Two things about it are not obvious from reading it. It sets `PATH` to an empty
directory and starts Gradle through `java -jar gradle/wrapper/gradle-wrapper.jar` rather than
through `gradlew`, because the wrapper script resolves `xargs` and `uname` through `PATH` and would
die before Gradle started. And it asserts `Configuration cache entry stored.` and `Configuration
cache entry reused.` by name rather than the absence of a discard, so a `PATH` that still carries
`git`, a stamp that is still `git describe`, or a Gradle release that renames the message fails the
check rather than turning it green without having checked anything.

Reuse is an optimisation, never a weakening of the supply chain. It applies only when **every** gate
passes, and the doubt case is always a full build:

1. the run is the **push** of a version tag (`workflow_dispatch` always rebuilds — it is the
   documented manual kick for a release whose images are missing or suspect);
2. the derived source tag has the expected `sha-<hex>` shape;
3. all four service images resolve under that tag in GHCR;
4. each resolved index carries **both** `linux/amd64` and `linux/arm64` children;
5. each digest cosign-verifies against this workflow's identity pinned to `refs/heads/main` and
   anchored (`^…@refs/heads/main$`) —
   deliberately narrower than promote.yml's `(heads/main|tags/vX.Y.Z)`, because the only legitimate
   producer of a reuse candidate is the main-branch run of that commit. Its certificate must
   also name the full source commit for the selected tag.

The digest is **re-signed** by the tag run even though gate 5 already proved it is signed, so the
invariant "every digest a release tag points at was signed by the run that applied the tag" holds
independently of the gates. Trivy is **not** re-run: the scan is per digest, and that digest was
scanned by the main run under the same SARIF categories. The `basetool-config` and
`basetool-keycloak-spi` bundles are rebuilt on both runs — they are seconds-scale `FROM scratch`
images off the critical path. Reuse applies to the four service images. A rebuilt `basetool-keycloak-spi` bundle therefore has a new digest in every release,
while the JAR inside it is byte-identical as long as its inputs are (the live JARs of v1.26.6 and
v1.26.7 on production share one SHA-256); the host compares the JAR, not the digest, before it
restarts keycloak (REQ-OPS-007).

**A `main` push rebuilds only the images whose inputs it changed, and re-tags the others from the
previous `main` build** (CI-07, 2026-09-23, per module since the same day —
[ADR-0210](../adr/0210-a-main-push-that-changes-no-image-input-re-tags-the-previous-build.md) and its
amendment). Most of what lands on `main` changes no byte of most images, and each push used to rebuild
all three on six runners. The `plan` job's main path applies only to a `push` on `refs/heads/main`.

1. `.github/scripts/image_reuse_plan.py` sorts the files changed between `github.event.before` and
   the pushed commit against the inputs derived from `docker/app/Dockerfile`'s `COPY` lines:
   - a module's **own** inputs rebuild that module only: every `COPY` source written with `${MODULE}`
     (today `<module>/src/main`) and `frontend/oss-bundled-components.json` (copied for every module,
     read only by the frontend's `generateOssLicenses`);
   - everything else is **shared** and rebuilds all three: the Gradle wrapper and `gradle/` (version
     catalog, `verification-metadata.xml`), the root build scripts, `build-logic/` and `gradle.properties`, **all six
     module build scripts** (Gradle configures every project for every build, and the frontend jar
     embeds the Licensee reports of the backend, ingest and keycloak-spi classpaths),
     `logging-support/src/main`, the Dockerfile itself (base-image digests), the root `.dockerignore`,
     `release-images.yml`, `.github/actions/setup-buildx/`, `.github/scripts/release_index.py`
     and `.github/scripts/app_version.py`.

   The Keycloak image `basetool-keycloak` (REQ-OPS-070) is the fourth image of the plan. Its
   `runtime` target copies nothing from the build context — the self-test walks the target's stage
   graph and asserts it — so no source file of the repository is its input: it rebuilds only when
   `docker/keycloak-server/Dockerfile` (the distribution, JRE and UBI digests) or the pipeline
   (`release-images.yml`, `.github/scripts/release_index.py`, `.github/actions/setup-buildx/`) changes, and an input shared by the app
   images alone leaves it re-tagged.

   A base that is missing, all-zero or not an ancestor of the pushed commit rebuilds every image;
2. a range containing a **release commit** (a new dated CHANGELOG section) rebuilds every image;
3. each image the script would re-tag must, **on its own**, resolve under `:sha-<short>` of the
   **reuse base** — the newest first-parent ancestor from `github.event.before` (at most 20 commits
   back) whose four images all exist, so a skipped, cancelled or failed predecessor run does not force
   a full build; the diff of steps 1–2 is taken against that base; no base within the bound is a full
   build — carry both architectures, cosign-verify against this workflow's identity pinned to
   `refs/heads/main` (the tag path's gates 3–5), and have been **built within the last 7 days**
   (`org.opencontainers.image.created`). Rebuild an image that fails a gate and re-tag the others.
   This seven-day limit governs image reuse. After adoption, the approved signed base determines
   OS patch freshness. Rebuilding an application leaves the base and its age unchanged (REQ-OPS-085).

**A superseded `main`-push run skips entirely** (ADR-0137 amendment, 2026-09-23). The concurrency
group stays per commit, so every push to `main` queues a run; when `plan` starts and the pushed commit
is already a strict ancestor of `origin/main`'s tip, `plan` sets `skip=true` and every later job
(`build`, `merge`, `build-config`, `keycloak-spi-jar`, `build-keycloak-spi`, `sign` and `publish`)
is skipped, the run
green, with the reason in the job summary. Never for a range containing a release commit, a tag push or
`workflow_dispatch`, and never when the tip cannot be read or is not a descendant (force push).
Decided by `image_reuse_plan.py --skip-check`.

`plan` emits the re-tagged modules, their verified digests and a `build` matrix of only the images to
build. Each `build` cell scans the image it pushed. `merge` assembles new indexes and verifies
the entire selection (REQ-OPS-078). A failed build cell stops `merge` for **all four**. Only
after `sign` succeeds for every index does `publish` apply the release tags.

**The four images of one `main` tag need not share a build.** A re-tagged image's
`org.opencontainers.image.revision` label, buildx provenance and — for the frontend — version chip name
the commit that **built** it, whose bytes are, by step 1, what the tagging commit would have built.
What reads that, and why it stays correct:

- **Releases are never mixed.** The release commit rebuilds all three (step 2) and the tag run
  re-tags all three from that one commit or builds all three, so a release's images, labels and footer
  all name the release.
- **`promote.yml`'s `sync-testing`** orders `:testing` against `:stable` by the revision label of the
  **`basetool-config`** bundle, not of an app image: the bundle is rebuilt by every run and never
  re-tagged from another commit, so its label is always the commit the tag was published for. (Reading
  `backend`, as it did until this change, could see the same older revision on both sides and move a
  deliberately-ahead testing back.)
- **The one-release gates** of `promote.yml`, `promote-testing.yml` and `deploy.sh` (REQ-OPS-036)
  do not require five equal labels. A re-tagged digest carries the main-branch signature of the run
  that built it and of the run that re-tagged it. The `sign` job covers every index. An artifact
  therefore belongs to the release of commit C when it is built from C or carries a signature of C's
  run. The `:sha-<short>` set of a `main` commit that rebuilt only some images is one release and
  can be promoted to testing and production.
- **The frontend's version chip** (`app_version.py`) may name an earlier commit than the `:edge` /
  `:sha-<short>` tag it is deployed under — only outside releases, i.e. on a testing host fed from a
  `main` build.

The image build carries **no BuildKit layer cache**. `cache-to: type=gha,mode=max` wrote ~5.3 GB per
release across six scopes; with CodeQL, the `ci.yml` Gradle caches and the Trivy DB the repository
sat at 10.5 GB against GitHub's 10 GB per-repo limit, so LRU eviction removed each run's blobs before
the next run could read them. Measured across twelve build jobs, the dependency layer re-ran in
eleven of them while cache export still cost 40–246 s per job — the cost landed exactly where the
benefit was absent. A build cache is semantically transparent, so removing it cannot change the
produced artifact.

**Acceptance**

- [ ] A `plan` job decides build-vs-reuse per image before any build job starts; on a tag push it
  re-tags the four images only when all five gates above pass for each of them, and every other
  outcome yields a full build (a failed `plan` tags nothing).
- [ ] A `main` push that changes neither `docker/keycloak-server/Dockerfile` nor the pipeline
  re-tags `basetool-keycloak` (subject to step 3), whatever application input it changes;
  `image_reuse_plan.py --selftest` asserts that the `runtime` target of the Keycloak Dockerfile
  copies nothing from the build context.
- [ ] Reuse signs and re-tags the digest `plan` **verified** without another source lookup.
  `build` and its scan run only for rebuilt images.
- [ ] A `workflow_dispatch` run always builds — on `main` or a release tag on `main`; any other ref
  is refused by `ref-guard` before anything is built (REQ-OPS-015, since 2026-09-22).
- [ ] The BuildKit image the builds boot is pinned **by digest** in
  `.github/actions/setup-buildx/Dockerfile`, a carrier nothing builds, which the composite action
  reads and Dependabot's `docker` ecosystem bumps; the `mirror.gcr.io` fallback pulls the same
  digest (audit item CI-SEC-13).
- [ ] The version baked on the release commit is the release being cut, not the previous tag plus a
  commit count. `app_version.py --selftest` asserts every branch, including that one, and runs in
  `repo-lint.yml`.
- [ ] `release-images.yml` declares no `cache-from` / `cache-to` for the app images. Before any cache
  is reintroduced, `gh api repos/{owner}/{repo}/actions/cache/usage` is checked against the 10 GB
  limit — at the quota, a new cache consumer only degrades every existing one.
- [ ] Trivy runs as the last steps of each `build` cell, against the digest that cell pushed, with
  `exit-code: 0` and the SARIF category `trivy-<module>-<platform>`. A failure of the scan action or
  of the SARIF upload fails that cell and therefore stops `merge` for all four images.
  Retry the run (ADR-0316).
- [x] A `main` push rebuilds exactly the images whose own or shared inputs its range changed (all
  three on a shared input or a release commit), and re-tags each other image whose predecessor
  verifies and is at most 7 days old; an image that fails a gate is built. `image_reuse_plan.py
  --selftest` pins the git half per module and runs in `repo-lint.yml`; the plan script was exercised
  against stubbed registry answers for every gate, per image (2026-09-23); `image_reuse_plan.py
  --dry-run 30` replays the decision over recent `main` history (2026-09-23: 36 of 90 module builds
  re-tagged over the last 30 commits, 156 of 300 over the last 100).
- [x] `promote.yml`'s `sync-testing` reads the `basetool-config` bundle's revision label, the one
  label that always names the published commit.
- [x] A `main`-push run whose commit is no longer `main`'s tip at plan time skips every job after
  `plan` and ends green, except for a range with a release commit; `workflow_dispatch` and tag pushes
  never skip. `image_reuse_plan.py --selftest` covers each branch of the skip decision and of the
  reuse-base search; the plan script was exercised against stubbed git/registry answers for both
  (2026-09-23).
- [x] With no `git` on `PATH`, `:frontend:bootBuildInfo --configuration-cache` succeeds, stores its
  entry, reuses it on the second run and stamps the project version; with `git` present the stamp
  stays `git describe` and the entry is reused. Before the guard the same run failed because the
  `ProcessOutputValueSource` could not start `git`, which discarded the entry — with and without
  `-PappVersion` (2026-10-17). `scripts/check-gitless-config-cache.sh` asserts those four runs and
  is a step of `ci.yml`'s `gradle-checks` action, after the build that leaves the daemon and the Gradle caches
  warm — 28 s for all four, measured locally.

**Enforced by:** `.github/workflows/release-images.yml` (`plan`, `build`, `merge`, `sign`, `publish`) ·
`.github/scripts/image_reuse_plan.py` · `.github/workflows/promote.yml` (`sync-testing`) ·
`frontend/build.gradle.kts` (`resolvedAppVersion`) · `scripts/check-gitless-config-cache.sh`
(`.github/actions/gradle-checks`) · **Decision:** [ADR-0137](../adr/0137-one-image-build-per-commit-and-no-buildkit-layer-cache.md),
[ADR-0210](../adr/0210-a-main-push-that-changes-no-image-input-re-tags-the-previous-build.md),
[ADR-0316](../adr/0316-the-trivy-scan-runs-inside-the-image-build-job.md)

### REQ-OPS-022 — Non-production environments are fed by their own promotion channel

A non-production environment (today: the testing stack) is delivered by the **same
mechanism** as production, over a **separate tag**. `promote-testing.yml` re-tags an
already-built digest to `:testing`; the host runs `deploy.sh --tag testing` on the standard
timer. Nothing reaches such an environment on a `main` merge — the operator decides what gets
tested, the same principle REQ-OPS-002 applies to production.

Two properties are **identical** to the production path and must stay that way:

1. **Provenance.** The cosign identity is the same anchored regexp pinned to
   `release-images.yml@refs/(heads/main|tags/vMAJOR.MINOR.PATCH)` (REQ-OPS-015). An image built off an arbitrary feature
   branch is not promotable to testing either. A rehearsal that accepts weaker provenance is a
   rehearsal of something else.
2. **Lock-step.** The three app images, the Keycloak image, `basetool-config` and
   `basetool-keycloak-spi` move together with `fail-fast: true`, so compose, provider JAR and images
   never skew. The six digests are resolved once and must be one release (REQ-OPS-036) before any
   `:testing` tag moves.

Exactly one property differs, deliberately: the `approve` job binds the `testing` environment
**without a required reviewer**. On `production` the reviewer separates "may fire a workflow"
(`actions:write`) from "may change production" — a stolen or over-scoped PAT can start the run
but cannot approve it. A testing environment holds no production data and serves no users, so
that seam protects nothing and only adds friction. The environment reference itself stays,
because it mints one deployment record per promotion — the durable answer to *which version has
been on testing since when*. Adding the reviewer later is a repository setting, not a workflow
change.

**Testing is never behind production — `testing >= stable` is an invariant, not a habit.**
Until 2026-09-15 the two tags were flipped by two workflows nobody was required to run in order,
so a production promotion could move `:stable` past `:testing` and testing silently became the
**older** environment. Nothing failed, and every "try it on testing first" instruction quietly
meant "try an older build". `promote.yml`'s `sync-testing` job therefore carries `:testing`
forward whenever it would otherwise fall behind — and **only** then. A testing tag deliberately
placed ahead of production is left where it is, which is what `promote-testing.yml` is now for:
putting testing ahead, not keeping it level.

**The ordering signal is the source commit, not the image's timestamp.** Each image carries
`org.opencontainers.image.revision`; the job reads it — from the `basetool-config` bundle, whose
label always names the published commit, because an app image's may name an older building commit
(REQ-OPS-021, per-module reuse; the backend image was read until 2026-09-23) — from both `:testing`
and the promoted tag and asks `git merge-base --is-ancestor`. Creation time looks like an equivalent signal and is not:
the `workflow_dispatch` escape hatch rebuilds an **old** version, giving old code a new timestamp,
and a timestamp comparison would then march testing backwards while reporting success.

**On an unanswerable question, testing is left alone.** If either revision is missing, or
testing's commit is not in this repository's history — a squashed or deleted branch build, which
is exactly the shape of a deliberately experimental testing deployment — the job warns and does
not move the tag. The failure direction is chosen: moving on a guess can only be wrong by
destroying an ahead state, which is the one thing this must never do.

A non-production environment usually sits behind a NAT that does not hairpin, so the **public**
Keycloak name resolves to a WAN address its own containers cannot reach. Backend, frontend and
ingest load the OIDC metadata from that name at startup, so they never become healthy and the
health gate rolls the deploy back — a failure that looks like a broken image and is a
name-resolution problem. `BASETOOL_KEYCLOAK_HOST_ALIAS` supplies a Docker `extra_hosts` entry that
points the name at the host's own reverse proxy; its default, `localhost:127.0.0.1`, is a no-op.

> [!note] Corrected 2026-09-22 — on a rootless host this is not a non-production concern
> Under rootless Podman **no** container can reach its own host through the host's public address,
> production included: measured on the production host at the cutover, ports 22, 80 and 443 on its
> public IPv4 and IPv6 all refused from inside a container while `host-gateway` answered. Quadlet
> units cannot interpolate `BASETOOL_KEYCLOAK_HOST_ALIAS` either — the generator bakes in the no-op
> default. So every rootless host, production first, aliases **all three** of its public names to
> `host-gateway` through a drop-in the Ansible role writes from `basetool_host_public_name_aliases`
> (`<svc>.container.d/10-host-alias.conf` for backend, frontend, ingest, grafana and
> blackbox-exporter), and the first entry must equal `BASETOOL_KEYCLOAK_HOST_ALIAS` in `basetool.env` —
> `check-conformance.py`'s `env-reaches-the-units` fails when they disagree
> ([ADR-0196](../adr/0196-a-rootless-host-aliases-its-own-public-names-to-the-container-gateway.md)).
> The sentence this replaces said the default left production untouched, which stopped being true
> the day production became rootless.

Resolving the name is not the same as trusting what answers on it. That metadata fetch runs on a
plain `RestTemplate` and therefore validates against the **JVM default trust store** — the
`backend-trust` / `keycloak-trust` SSL bundles cover the inter-service clients only (the frontend's
WebClients, the backend's Keycloak admin client, the ingest's `RestClient`s — ADR-0204). An
environment whose proxy presents a self-signed certificate fails with `PKIX path building failed`
at exactly the same point. `BASETOOL_TRUSTSTORE_HOST_PATH` mounts a trust store at
`/run/secrets/truststore.p12` and `BASETOOL_EXTRA_JAVA_OPTS` appends the `javax.net.ssl.trustStore*`
switches that select it. Both default to no-ops: the mount resolves to the same file as the
keystore, and with no extra options nothing reads it. Under Quadlet the mount path is baked into the
units — since the per-service internal TLS (REQ-SEC-070) at the CA-only
`/etc/basetool/secrets/tls/truststore.p12`, so the shared keystore's private key is no longer mounted into
every app through this path — so a rootless host with a privately signed edge gets its truststore from a
second role-written drop-in instead (`basetool_host_jvm_truststore_path` →
`/run/secrets/jvm-truststore.p12`, `20-jvm-truststore.conf`), and `BASETOOL_EXTRA_JAVA_OPTS` names that
path. Production's edge certificate is publicly signed and sets neither.

That trust store **must be built as a copy of the JVM's own anchors plus the environment's
certificate**, not from the keystore. Two reasons, both load-bearing: `-Djavax.net.ssl.trustStore`
*replaces* the default anchors rather than adding to them, so a bare keystore would leave the app
unable to verify any public certificate; and a file holding no private key can carry the throwaway
`changeit` password, which is what keeps the keystore password — which protects a private key —
off the command line where `ps` would show it.

Because a non-production environment runs the **same promoted config bundle** under a different
domain, the public identity `docker-compose.yml` bakes in is a variable with a production default:
`BASETOOL_KEYCLOAK_HOSTNAME`, which becomes Keycloak's `KC_HOSTNAME`. Unset, it resolves to the
production value, so production behaviour is unchanged. `KC_HOSTNAME_STRICT` stays `true` in every
environment — Keycloak keeps rejecting requests under any name other than the configured one.

**That hostname is the single source, and the issuer is derived from it** (ADR-0167): the backend,
frontend and ingest service templates each read
`${BASETOOL_KEYCLOAK_ISSUER_URI:-${BASETOOL_KEYCLOAK_HOSTNAME:-<production>}/realms/basetool}`. Until then the two
were independent values that had to be kept in agreement by hand — `.env.example` said so in as many
words, and nothing checked it. The failure when they disagree is the one ADR-0166 measured: Keycloak
reports **healthy** while backend, frontend and ingest each die at start-up on `The Issuer "…" did
not match the requested issuer "…"`, which reads as a backend fault and is a failed deploy.
`BASETOOL_KEYCLOAK_ISSUER_URI` remains as an override for a deployment whose advertised issuer genuinely
differs from `KC_HOSTNAME`; setting it wins over the derivation.

**The monitoring stack derives from the same variable.** Grafana's `generic_oauth` provider has no
discovery option, so `docker-compose.monitoring.yml` names the authorize, token and userinfo URLs
individually; all three now share one `${BASETOOL_KEYCLOAK_HOSTNAME:-…}` expansion. Under Compose both
projects run with the same `--project-directory`, so they read the same `basetool.env`; under Quadlet
`render-env-d.py` renders every service's environment, Grafana's included, from that one `basetool.env`.
Either way one value moves the app stack and Grafana together. A monitoring stack started from
elsewhere falls back to the production default, unchanged.

**The agreement is gated rather than documented.** `scripts/check-keycloak-issuer.py` runs in
`repo-lint.yml` and renders every stack through `docker compose config` — compose's own
interpolation, not a re-implementation of it — then asserts that a full-URL `KC_HOSTNAME` carries
exactly the path `KC_HTTP_RELATIVE_PATH` serves under, that every service's issuer is the one that
Keycloak will advertise, that the services in one stack agree with each other, that the
`application*.yml` fallback defaults still name the deployed issuer, that Grafana's three OIDC
endpoints sit on that issuer and follow an override, and that the Prometheus identity probe targets
name the deployed base with all three required probes present (REQ-OBS-012). Its regression suite,
`scripts/check-keycloak-issuer.test.sh`, breaks each of those in turn and requires the gate to say
so, and runs first so the gate cannot pass vacuously.

`monitoring/prometheus/prometheus.yml` is the one identity surface that **cannot** be derived —
nothing interpolates it — which is why it is compared instead, in both directions. See REQ-OBS-012
for why the missing-probe half is not redundant.

**Acceptance**

- [ ] `promote-testing.yml` is `workflow_dispatch`-only, writes **only** the `:testing` tag, and
  never touches `:stable`.
- [ ] Its concurrency group is distinct from `promote-stable`, so a testing promotion neither
  queues behind nor cancels a production one — and `promote.yml`'s `sync-testing` job joins the
  **testing** group, so the two writers of `:testing` cannot interleave.
- [ ] A production promotion leaves `testing >= stable`: it moves `:testing` when testing's source
  commit is an ancestor of the promoted one, and leaves it untouched when testing is ahead.
- [ ] The comparison reads `org.opencontainers.image.revision`, never the image timestamp.
- [ ] An unreadable or unknown revision leaves `:testing` untouched and emits a warning.
- [ ] It cosign-verifies against the **same** release-images identity regexp as `promote.yml`.
  The shared publisher checks the digest returned by Buildx and the destination tag for both
  explicit promotion and automatic testing alignment after production promotion (REQ-OPS-002).
- [ ] Only its `resolve` job reads the version tag; `verify`, `same-revision` and `promote` take each
  digest from the `digests` output, and `same-revision` requires the six to be one release before
  `promote` re-tags any of them (REQ-OPS-036, `scripts/check-promote-digest-pinning.py`).
- [ ] The `approve` job declares `environment: testing` on its own single job (not the matrix),
  so one deployment record is minted per run.
- [ ] `BASETOOL_KEYCLOAK_HOSTNAME` and `BASETOOL_KEYCLOAK_ISSUER_URI` unset ⇒ the rendered compose is
  byte-identical to the pre-change production values.
- [ ] `BASETOOL_KEYCLOAK_HOSTNAME` set **alone** ⇒ the issuer of all three apps moves with it, in the
  rendered compose. This is what distinguishes a derived value from two literals that happen to
  agree today, and it is the case `check-keycloak-issuer.py`'s `prod-hostname-override` scenario
  exists for.
- [ ] `BASETOOL_KEYCLOAK_ISSUER_URI` set as well ⇒ it wins over the derivation.
- [ ] A full-URL `KC_HOSTNAME` whose path differs from `KC_HTTP_RELATIVE_PATH` ⇒ CI fails before
  the configuration can be deployed (ADR-0166's measured broken row).
- [ ] Every `application*.yml` fallback default for `KEYCLOAK_ISSUER_URI` names the issuer
  `docker-compose.yml` deploys, so an app started without the variable does not trust a retired one.
- [ ] `BASETOOL_KEYCLOAK_HOSTNAME` unset ⇒ the rendered `docker-compose.monitoring.yml` Grafana OIDC URLs
  are byte-identical to the pre-change values; set ⇒ all three follow it.
- [ ] Every `monitoring/prometheus/prometheus.yml` target under the identity path sits on the
  deployed identity base, and the discovery document, `/auth/health` and `/auth/metrics` are all
  still probed.
- [ ] `BASETOOL_KEYCLOAK_HOST_ALIAS` unset ⇒ the only `extra_hosts` entry is `localhost:127.0.0.1`,
  which resolves to what `localhost` already resolves to (Compose; the generated units carry exactly
  that default).
- [ ] A rootless host's inventory lists every public name the containers dial in
  `basetool_host_public_name_aliases`; the role writes the drop-ins and removes them when the list
  is empty, and `env-reaches-the-units` fails when its first entry and `BASETOOL_KEYCLOAK_HOST_ALIAS`
  disagree.
- [ ] The running pasta maps every address an alias points at to the host: `host-gateway` and each
  link-local or unique-local target outside the container subnets, judged by pasta's rules (the last
  mapping per IP version, none for a version pasta gives its own `-a` address). Under Podman 6 an
  IPv6 alias names the host's own public IPv6 address (ADR-0196 Amendment 3). The role writes the
  mapping as the service user's drop-in `containers.conf.d/50-basetool.conf` and keeps no main user
  `containers.conf`, so the vendor `containers.conf` stays in force under Podman 6;
  `pasta-maps-host-aliases` fails on an alias pasta does not map to the host.
- [ ] `BASETOOL_EXTRA_JAVA_OPTS` unset ⇒ `JAVA_TOOL_OPTIONS` is character-identical to before, and the
  truststore mount points at the same file as the keystore mount (read, but never consulted).
- [ ] The documented trust store recipe starts from `$JAVA_HOME/lib/security/cacerts`, so selecting
  it does not strip the public anchors; the keystore password appears in no process argument.
- [ ] No production credential, realm export or Discord application is reused by a
  non-production environment (`AGENTS.md`: never use production credentials in test stacks).

**Enforced by:** `.github/workflows/promote-testing.yml` · `docker-compose.yml`
(`KC_HOSTNAME`, `KEYCLOAK_ISSUER_URI`) · `.env.example` · `ansible/roles/basetool_host/tasks/50-podman.yml`
(alias and truststore drop-ins, the pasta mapping drop-in) · `scripts/check-conformance.py`
(`env-reaches-the-units`, `pasta-maps-host-aliases`) ·
**Runbook:** `docs/deployment.md` → *Promoting to testing* · **Decision:** ADR-0196

### REQ-OPS-023 — Build provenance is anchored outside the registry

Every artifact this project publishes carries a **SLSA build provenance attestation in GitHub's
attestation store**, binding the artifact's digest to the workflow, the run and the source commit:
the four service images, both bundles, every CycloneDX SBOM attached to the GitHub Release
and the final release evidence ZIP (REQ-OPS-088). This complements the
in-registry provenance — the buildx `mode=max` attestation manifest and the cosign keyless
signature — which REQ-OPS-015 continues to gate on.

The reason for a second record of the same fact is *where it is kept*, not *what it says*. The
buildx provenance manifest and the cosign signature layer are ordinary manifests in the GHCR
repository, siblings of the image itself. A credential holding `packages: write` on the
organisation can delete a package version and push a replacement, and the provenance and signature
go with it, because they live in the repository that credential controls. REQ-OPS-015 closes the
case where `:stable` is **moved** to point at a different digest — the host re-resolves and
re-verifies on every tick — but it does not close the case where a package is **rewritten as a
coherent set**, provenance included. The attestation store is reached through `attestations: write`
and the `/repos/{owner}/{repo}/attestations` API, neither of which `packages: write` grants, so it
is a second answer to "who built this digest?" with an independent trust root.

For the release assets the gap was absolute rather than partial: the SBOMs (four at the time,
eight since REQ-OPS-025) carried **no** provenance of any kind. A release asset is a bare file behind a URL, indistinguishable from one
uploaded by anyone who ever held `contents: write` — and an SBOM is exactly the artifact worth
doctoring, because it is what a consumer reads *instead of* unpacking the image.

**The attestation is deliberately not pushed back into the registry** (`push-to-registry: false`).
Doing so would place the independent copy in the mutable location whose mutability motivated it,
and would add a referrer manifest to an index whose composition `plan` and `merge` reason about
explicitly (REQ-OPS-021).

**This does not change the host gate, and is not intended to.** `deploy.sh` still verifies with
cosign and nothing else. Verifying a GitHub attestation requires a GitHub API credential, and the
production host deliberately holds only a **read-only GHCR pull token** (REQ-OPS-001); giving it a
GitHub credential to strengthen a verification would weaken the property that credential-minimalism
buys. The attestation store therefore serves the **auditor and the CI half** of the supply-chain
seam — anyone verifying a published artifact after the fact — while the host half stays cosign,
fail-closed, exactly as REQ-OPS-015 specifies.

**Acceptance**

- [ ] Each `sign` cell attests the **manifest digest** it just signed — the subject is a digest, never a tag, so every tag pointing at that
  digest (including a later `:stable` promotion) is covered by one attestation.
- [ ] `release-publish.yml` attests the inventory and **every** SBOM (REQ-OPS-025). It packages
  their signed evidence once, attests the final ZIP separately and verifies that attestation
  **before** creating or changing any draft. Upload the exact verified bytes. A verified,
  complete immutable release needs no new attestation when its workflow is retried.
- [ ] `push-to-registry` is `false` at every call site.
- [ ] The attestation runs on a reuse run too (REQ-OPS-021), so every digest a release tag points
  at was attested by the run that applied the tag, not only by the run that built it.
- [ ] Both workflows declare `id-token: write` **and** `attestations: write`; `release-publish.yml`
  additionally keeps `contents: write` for the release itself. In `release-images.yml` both are
  declared **only on the checkout-free `sign` matrix**. Builds, assembly and publication hold
  neither. In `release-publish.yml` they sit on the `publish` job. Only `tag` enters the protected
  main-only `release` environment. The `detect` job holds only `contents: read` and
  `pull-requests: read` (ADR-0507, ADR-0508).
- [ ] A published artifact verifies with `gh attestation verify` alone — no cosign, and no copy of
  the signer-identity regexp that `deploy.sh` and `promote.yml` must keep in sync.
- [ ] `deploy.sh` is **unchanged**: the host-side gate remains the cosign verification of
  REQ-OPS-015, and the host acquires no GitHub credential.

**Enforced by:** `.github/workflows/release-images.yml` (`merge`, `sign`, `publish`) · `.github/workflows/release-publish.yml` · **Runbook:**
`.github/SECURITY.md` → *Verifying Releases* · **Decision:** ADR-0145

### REQ-OPS-024 — A promotion is gated on the promoted digest's vulnerability scan

`promote.yml` scans the digest it is about to promote and **fails on a fixed HIGH/CRITICAL
finding** in any of the three app images or the Keycloak image, on either architecture, before the human-approval gate is
reached. "The digest it is about to promote" is literal: the scan legs read their digest from the
`resolve` job's output, the same value `verify` checks and `promote` re-tags, never from the tag
(ADR-0155 Amendment 1). The scan uses settings **identical** to the advisory scan in `release-images.yml`
(`severity: HIGH,CRITICAL`, `ignore-unfixed: true`), and the advisory scan's SARIF is limited to
that severity (`limit-severities-for-sarif`, ADR-0460), so the Security tab and the gate can never
disagree about what counts.

The same finding is therefore advisory at build time and blocking at promotion, and the split is
deliberate. A build is speculative: most images produced are never promoted, and the cost of
refusing one is that a fix cannot be shipped at all — which is why `exit-code: 0` stands unchanged
(REQ-OPS-021, ADR-0137, ADR-0316). A promotion is the single
moment a specific digest is chosen to run in production, it already requires a human, and refusing
it costs only the promotion. Until this requirement existed the answer to "what does a Trivy finding
stop?" was "nothing, at any stage", while a vulnerable Java *library* blocked a merge outright at
`failBuildOnCVSS = 7.0` — an ordering no threat model produces on purpose.

**The first run of this gate refused a promotion, and the fix was not a digest bump.** On
2026-09-04 all six scan legs failed on **8 fixed HIGH** findings, every one of them an Alpine
package in the base image — `libcrypto3`/`libssl3`, `libexpat`, `p11-kit` — and none an application
dependency. The pinned base was five weeks stale, so the obvious answer was to bump the digest that
`FROM` names. Measured, that answer is **wrong**: the newest upstream `eclipse-temurin:25-jre-alpine`
still carried 5 of the 8. Eclipse Temurin rebuilds on its own cadence, so between two of its
rebuilds the image lags Alpine's security updates, and **a faster Dependabot cannot close that
window — the newest tag is the thing that lags.**

The dedicated application base target upgrades packages within the pinned Alpine release
(`apk upgrade --no-cache`). The pinned digest alone had 8 findings, the newest upstream digest
still had 5 and the upgraded base had none. The three runtimes share that approved, signed base
by digest (REQ-OPS-085). The health check runs the image's own JVM.

**Break-glass.** The `allow_vulnerable` workflow input flips the scan back to non-blocking. The scan
still runs and still prints every finding; only the failure is withheld. The bypass is written into
the scan job's step summary and raised as a `::warning::` in the approval record, so it cannot be
exercised invisibly, and the reason belongs in the deployment notes.

**Not scanned:** `basetool-config` and `basetool-keycloak-spi`. Both are `FROM scratch` artifacts
with no base image and no OS package database; the provider JAR's Java dependencies are scanned through its
SBOM by the dependency scan of REQ-OPS-054. That scan is a signal, not a merge gate: it is not a
required check.

**Not gated:** `promote-testing.yml`. A vulnerable build must stay exercisable in an environment
that is not production — gating it would make the bypass routine and wear it out.

**Acceptance**

- [ ] The dedicated app and Keycloak base targets run `apk upgrade --no-cache` and `dnf upgrade`
  respectively. The release builds consume the reviewed base pair by digest after bootstrap
  (REQ-OPS-085). The final promotion scan remains mandatory subject to the recorded bypass above.
- [ ] The `scan` matrix covers `backend`, `frontend`, `ingest` and `keycloak`.
- [ ] The `scan` job runs on `needs: resolve` and `approve` runs on
  `needs: [validate-inputs, resolve, same-revision, scan, host-scripts]`, so a reviewer is only asked about the
  listed digests after they passed — or about ones whose bypass the approval step states.
- [ ] Severity and `ignore-unfixed` match `release-images.yml` exactly; a change to one is a change
  to both. `release-images.yml` sets `limit-severities-for-sarif`, so its SARIF carries no finding
  below `HIGH`.
- [ ] `TRIVY_PLATFORM` is pinned to the matrix platform on both legs — the pushed artifact is an OCI
  index (image + provenance + SBOM manifests) and Trivy's default child selection is hardcoded to
  `linux/amd64`, which fails outright on the arm64 leg.
- [ ] The scan job authenticates to GHCR before scanning: the packages are private, and the Trivy
  vulnerability database is itself pulled from GHCR, where an anonymous rate limit would now block a
  promotion rather than lose an advisory scan.
- [ ] `allow_vulnerable` defaults to `false`, and setting it produces a visible warning in the
  approval record and a bypass note in the step summary.
- [ ] `promote-testing.yml` runs no vulnerability scan and is not gated by one.

**Enforced by:** `.github/workflows/promote.yml` (`resolve`, `scan`) ·
`scripts/check-promote-digest-pinning.py` · `.github/workflows/release-images.yml`
(the advisory twin, whose settings this gate mirrors) · **Runbook:** `docs/deployment.md` →
*Promoting to production* · **Decision:** ADR-0155

### REQ-OPS-025 — Every shipped module publishes a current SBOM

Each Gradle module whose output reaches a consumer carries a CycloneDX SBOM that is **generated
from the shipped runtime classpath, committed, regenerated at release time, attested and attached
to the GitHub Release**. Today that is `backend`, `frontend`, `ingest` and `keycloak-spi` — four
modules, eight files.

The standalone Rust application probe (ADR-0527) is inventoried through its checked Cargo
graph and the application images. Ship its manifest, lockfile and notices in
`/app/healthcheck-licenses/`. Retain the four Gradle BOM pairs and include the native
inputs in release evidence (REQ-OPS-088).

The set is derived from `settings.gradle.kts` by `.github/scripts/check_sbom_coverage.py` and
asserted on every pull request, rather than being four hand-maintained lists in four files that
happen to agree. **A module that is not wired fails the check until somebody decides which it is**;
one that genuinely ships nothing is entered in the script's `NOT_SHIPPED` map with the reason.
`test-support` is the only such entry: a test-only helper library that no image carries, whose BOM
would list JUnit and Mockito as components of the delivered product. A module that ships **only
inside** other modules' artifacts is entered in a second map, `SHIPPED_INSIDE`, with those carriers:
it appears as a component of each carrier's BOM, and the script asserts that every carrier still
declares it as `implementation(project(...))`. `logging-support` is the only such entry (ADR-0205).

Applying the plugin is each module's own decision; **what the BOM contains is not**. Since
2026-09-23 (audit item BLD-SIMP-06) the output path, schema version, serial number, licence text,
build-system reference and the `^runtimeClasspath$` restriction are set once, in the
`basetool.sbom-conventions` plugin of `build-logic` (REQ-OPS-046), for every module that
applies it — four copies of the same block had been maintained by hand until then. Verified at the
move: the component lists of all four BOMs were identical before and after.

**Always a fresh generation, and checked against the classpath (2026-09-23).** cyclonedx-gradle
3.4.1 declares `cyclonedxDirectBom` cacheable, and the only input it gives the dependency graph is
the set of resolved artifact **files**. A project dependency contributes no file there, so adding
`implementation(project(":logging-support"))` to the three applications changed no input: the
task reported `UP-TO-DATE` — or came `FROM-CACHE` out of a build cache, which the release workflow
restores — and the BOM kept its old component list. Reproduced on `:ingest` in both directions
(dependency removed, the BOM still listed it; added back, the BOM still did not) until
`--rerun-tasks`. Two measures close it:

- both SBOM tasks are **untracked** (`doNotTrackState` in `basetool.sbom-conventions`), so they
  execute on every invocation and never read or write the build cache; `release-prepare.yml`
  additionally passes `--no-build-cache`, so a release stays fresh even if the build script
  regresses;
- every `cyclonedxBom` is finalized by **`verifyCyclonedxBom`**, which fails unless the written BOM
  lists **exactly** the components of the module's resolved `runtimeClasspath` — every external
  module at its resolved version and every project dependency — in both directions. It runs in
  `release-prepare.yml` and, on every pull request, in `ci.yml` (with the configuration cache), so
  a plugin upgrade that stops seeing a component fails the PR that brings it rather than the next
  release.

**The SBOM names the released version.** The Gradle project version is `0.0.1-SNAPSHOT` unless the
build is given `-PreleaseVersion=<MAJOR.MINOR.PATCH>`; `release-prepare.yml` passes the version it
releases, so `metadata.component.version` of every release SBOM — and the version of every
internal project component listed in it — is the release version. Up to v1.19.13 the property did
not exist and every release SBOM described the software as `0.0.1-SNAPSHOT`. `verifyCyclonedxBom`
also fails when the BOM's `metadata.component.version` differs from the project version.

**Why an assertion and not a habit.** By v1.7.3 the set had drifted in both directions available to
it, and neither drift failed anything:

- **`ingest`** had the plugin, the configuration and a committed BOM — and no release workflow named
  it. Its file was last written on **2026-07-11** and reached v1.7.3 with **126 of its 180
  components at the wrong version**. It was attached to no Release at any point. A stale SBOM is
  worse than an absent one: it is what a scanner reads *instead of* the image, so it answers
  „does this release carry CVE-X?“ with two-month-old evidence, confidently.
- **`keycloak-spi`** had no SBOM at all, while `promote.yml` pushes its provider-JAR bundle into the
  production Keycloak in lock-step with the app images — an artifact under REQ-OPS-023's provenance
  umbrella with nothing describing its contents.

`keycloak-spi`'s BOM lists **zero components**, and that is the correct answer rather than a broken
generation: every Keycloak SPI dependency is `compileOnly` because the runtime provides it, so the
JAR bundles no third-party code. It is published because „nothing bundled“ is a fact a consumer
wants stated, and because the file turns into a tripwire the day an `implementation` dependency
appears.

**Not covered, deliberately.** `keycloak-theme` ships inside the `basetool-config` bundle and
carries exactly one third-party component — the vendored Lato font (SIL OFL) — but no build system
resolves it, so there is nothing to generate and a hand-written BOM would be a hand-maintained one.
Recorded here rather than left to look like an oversight.

**Acceptance**

- [ ] Every module in `settings.gradle.kts` either applies `libs.plugins.cyclonedx.bom` and writes
  `docs/<module>-bom.{json,xml}`, or appears in `NOT_SHIPPED` with a reason.
- [ ] Each shipped module's `cyclonedxDirectBom` restricts `includeConfigs` to `^runtimeClasspath$`,
  so the BOM describes what ships and not the build tooling.
- [ ] `release-prepare.yml` regenerates every shipped module's BOM and stages every
  `<module>/docs` path — a module missing from either list ages in place unnoticed.
- [ ] `release-publish.yml` lists every BOM file **twice**: as an attestation subject and as a
  release asset. Attested but unpublished is useless; published but unattested is the gap
  REQ-OPS-023 closed.
- [ ] Before attestation, check the exact tag object and compare all existing assets against the
  committed bytes by name, upload state, size and SHA-256. A complete immutable release ends the
  retry without writing. Reject missing published assets, unexpected or duplicate files, mismatches,
  ambiguous releases, foreign drafts and unavailable evidence.
- [ ] Only create a draft or resume the same automation run's draft. Upload missing assets by
  release ID, verify the full draft and tag again before publishing, then confirm the published
  release is immutable and still matches. Never replace a release, tag or asset on a retry.
- [ ] `check_sbom_coverage.py` runs on every pull request via `repo-lint.yml` and fails on any of
  the above.
- [ ] `cyclonedxDirectBom` and `cyclonedxBom` are untracked, and `release-prepare.yml` regenerates
  with `--no-build-cache`: a release SBOM is never `UP-TO-DATE` or `FROM-CACHE`.
- [ ] `verifyCyclonedxBom` finalizes every `cyclonedxBom` and fails when the BOM's components differ
  from the resolved `runtimeClasspath` in either direction; `ci.yml` runs it for all four modules on
  every pull request, and `check_sbom_coverage.py` fails if the untracking, the finalizer or the
  `--no-build-cache` flag is removed.
- [ ] `release-prepare.yml` regenerates with `-PreleaseVersion=<version>`, `verifyCyclonedxBom`
  fails when `metadata.component.version` is not the project version, and
  `check_sbom_coverage.py` fails if the flag is removed.

**Enforced by:** `.github/scripts/check_sbom_coverage.py` · `.github/scripts/publish_release.py` ·
`.github/scripts/test_release_tag.py` · `.github/scripts/test_publish_release.py` ·
`.github/workflows/repo-lint.yml`
(`sbom-coverage`) · `verifyCyclonedxBom` (`build-logic`, `basetool.sbom-conventions`) · `.github/workflows/ci.yml` ·
`.github/workflows/release-prepare.yml` · `.github/workflows/release-publish.yml`
· **Related:** REQ-OPS-023 (their provenance), REQ-OPS-024 (what is scanned), REQ-OPS-029 (the
release notes that have to name this same set)

### REQ-OPS-026 — A renewed certificate is not delivered until the edge can open it

The ACME client and the edge are separate containers by design (ADR-0162), which means the renewal
only reaches the internet once a **handover** succeeds: `acme` writes into the shared `edge-certs`
volume, and `edge` opens what it finds there as uid 101. The issuance is the easier half. The handover
is the half that fails silently, because lego reports success either way and the edge keeps serving
the certificate it loaded at startup.

The issuance has one property of its own: **the certificate names exactly the hosts in
`ACME_HOSTS`.** On a renewal lego merges the names of the stored certificate into the `-d` list
unless `LEGO_FORCE_CERT_DOMAINS` is set, so a host dropped from `ACME_HOSTS` stays on every later
order — and once its address record is gone, HTTP-01 fails for it and the whole multi-SAN order
fails with it, every pass, until the served certificate expires. With the flag a changed
`ACME_HOSTS` issues a certificate for the new set on the next pass, inside or outside the 30-day
window. The compose service sets it, the generated `acme.env` carries it, and a changed `acme.env`
restarts `acme`. `AcmeRenewalFailing` reports passes that keep failing anyway and clears on the
next pass that succeeds. The certificate key is ECDSA P-384 (`--key-type EC384`, the size Let's
Encrypt recommends), named in the loop rather than left to lego's default; the edge's ECDHE-ECDSA
suites serve it.

Three properties make the handover correct, and each of them has failed in production:

- **Every host the edge reads a certificate for is published.** lego issues **one** multi-SAN
  certificate for its whole `-d` list, so the publishing step is driven by the host list, never by
  the certificate files it produced. Driving it by files writes exactly one directory and leaves
  every other vhost on whatever seeded it.
- **The files are readable by the edge's uid.** Mode is set before ownership is handed over
  (REQ-OPS-014: `cap_drop: [ALL]` removes `FOWNER`), and the directories stay owned by the writing
  process so it can still replace the files on the next pass.
- **A certificate is replaced atomically.** The edge opens these files on every reload; a
  half-written one is a container that does not start, not a retry.
- **The running edge is made to load it.** nginx reads its certificates at startup and on a reload,
  so a new file in the volume changes nothing on its own. `reconcile_edge` fingerprints them every
  tick and reloads the edge in place when they move (REQ-OPS-061; a recreate only when the reload
  fails for another reason than nginx refusing it) — and it has to read them in a way the **deploy user**
  can. The volume's host path is not readable to that user — under `/var/lib/docker`
  (`0710 root:root`) on a Docker host, inside the service user's own container store under rootless
  Podman — so the fingerprint is taken through the edge (`exec` into it), which already mounts them
  read-only.
- **The volumes are never pruned.** `edge-certs` and `edge-acme-state` exist in no image and are
  "dangling" to Podman whenever the stack is down; `podman volume prune` has no anonymous-only mode,
  so the weekly cleanup skips volume pruning on Podman altogether (ADR-0194).

The certificates the cutover seeds from the previous proxy are valid for weeks, which is exactly why
a broken handover is invisible: nothing is observably wrong until they expire.

The loop itself reaches the running client only through a restart. `acme`'s shell parses
`docker/acme/publish-loop.sh` once, when the container starts, so a script delivered into the
bind-mounted tree changes nothing on its own. `deploy.sh` therefore re-defines `acme` whenever the
release's `docker/acme` tree differs from the live one, exactly like a changed `acme.env`, and
again when a rollback puts the previous tree back.

**Acceptance**

- [ ] The set of hosts `acme` publishes equals the set of hosts the edge names in an
  `ssl_certificate` directive — asserted statically, not by inspection.
- [ ] The `acme` service sets `LEGO_FORCE_CERT_DOMAINS: "true"`, so a renewal requests exactly
  `ACME_HOSTS` and never a name merged in from the stored certificate.
- [ ] `AcmeRenewalFailing` fires on the line the loop writes for a failed pass and on nothing else
  of that pass, asserted against a verbatim production line.
- [ ] `AcmeRenewalFailing` clears on the line the loop writes for a successful pass, which never
  counts as a failure, and the loop's script still writes both lines verbatim.
- [ ] The publishing step runs twice in a row against a volume that already holds certificates, under
  the container's real capability set, and succeeds both times.
- [ ] Every published file can be opened by the edge's uid, verified in the edge's own image.
- [ ] No temporary file is left behind by a publishing pass.
- [ ] A certificate that changed on disk is loaded by the running edge without manual action;
  one that did not change recreates nothing, and a fingerprint read that fails recreates nothing
  either.
- [ ] A release whose `docker/acme` tree differs from the live one restarts `acme`, one with the
  same tree does not stop it, and a rollback restarts it on the previous tree.

**Enforced by:** `scripts/check-acme-publish.sh` (runs `docker/acme/publish-loop.sh` — the file the
`acme` service and unit actually execute, not a copy of it) · `scripts/check-edge-nginx.sh` (host-list agreement) ·
`scripts/container-cleanup.sh` (no volume prune on Podman) ·
`scripts/deploy.test.sh` (`scenario_edge_reloads_a_renewed_certificate`,
`scenario_podman_changed_acme_loop_restarts_acme`,
`scenario_podman_acme_loop_is_rolled_back_with_the_config_tree`) ·
`scripts/check-loki-rule-signatures.py` (`AcmeRenewalFailing`) ·
`.github/workflows/repo-lint.yml` · **Related:** REQ-OPS-014 (the capability baseline that shapes
it), ADR-0162 (why the two containers are separate)

### REQ-OPS-027 — A label-gated check decides on its gate, never on event ordering

A CI check gated on a pull-request **label** must reach the same verdict no matter in which order
GitHub delivers the events that produced it. Concretely, for the E2E suite: if a PR carries the
`e2e` label, the suite **executes** — whether the label was applied at creation alongside four
others, added an hour later, or already present when the branch was pushed.

The hazard is structural rather than a matter of care. GitHub evaluates `concurrency.group` when a
run is **created** and `jobs.<id>.if` only afterwards, so **a run that will skip every job still
claims the group, and under `cancel-in-progress` cancels the incumbent before skipping.** A single
shared group therefore lets the gate be overruled by arrival order: `gh pr create` with several
`--label` flags fires `opened` plus one `labeled` event per label inside a second, and whichever
label lands last decides. Twice — PR #1537 and PR #1871 — that was not `e2e`, and the suite never
executed while the cancelled siblings rendered as `fail` in `gh pr checks`.

Both halves of that outcome are failures, and the second is not cosmetic:

- **A silently skipped suite is indistinguishable from a passing one.** The `E2E flows` jobs are
  not required checks, so the PR merges with no end-to-end coverage and nothing says so.
- **A cancelled run reads as a failed one.** The board goes red for a reason that is not in the
  diff, which is where the diagnosis time goes.

The remedy is that the concurrency group is derived from **the gate's own verdict**: runs the gate
admits share one group, where `cancel-in-progress` legitimately supersedes a stale suite; runs it
rejects are isolated per run and neither cancel nor are cancelled. Because GitHub cannot share one
expression between the two positions, the gate is duplicated into the group verbatim — and a
duplicate that nothing checks is a duplicate that drifts, so the agreement is itself gated. A
selector *looser* than its gate is the specific regression to prevent: it re-admits a skipping run
to the shared group and restores the defect exactly.

**Acceptance**

- [ ] A `gh pr create` applying several labels including `e2e` in one invocation yields **exactly
  one** E2E run that executes, whatever order the events arrive in. Every run whose gate is false
  reports `skipped` and **none of them is cancelled**; a run that is cancelled must be one whose
  gate was true, superseded by a newer qualifying run.
- [ ] Applying `e2e` to an already-open PR starts the suite without waiting for a further push.
- [ ] A draft runs no suite; marking it ready for review starts the suite when it carries `e2e`
  (ADR-0498).
- [ ] Toggling a label other than `e2e` on an `e2e`-labelled PR starts **no** suite.
- [ ] A further push to an `e2e`-labelled PR supersedes the in-flight suite rather than running a
  second one beside it.
- [ ] The gate in `concurrency.group`'s selector is a verbatim `&&` conjunct of the `if` of `e2e`,
  `build-stack` and `build-stack-main`, and CI fails when it stops being one; the checker self-tests
  against known-drifted workflows first, so it cannot pass vacuously (ADR-0317).
- [ ] The E2E images are built once per run for all matrix cells (since 2026-09-22) by exactly one of
  two jobs that carry the gate: `build-stack` (`packages: read`) reads the GHCR layer cache
  `basetool-e2e-cache`; `build-stack-main` (`packages: write`) runs instead on a non-pull-request
  run on `main` and also writes it. A pull request never holds `packages: write`, and a run whose
  gate is false builds nothing (ADR-0317). `e2e-image-cache.yml` writes the cache as well, on a push
  to `main` that changes a build file.
- [ ] Only the E2E images of a pull request that leaves `docker/app/` alone are built without the AOT
  cache (`AOT_TRAINING=false`); every other build runs the training of REQ-OPS-030. `E2ePrebuiltImageParityTest` fails when another
  build definition names the switch.
- [ ] `e2e.yml` carries no `merge_group` trigger: its gate admits any event that is not a pull
  request, so a merge group would start the whole suite (REQ-OPS-044).
- [ ] A pull request runs the whole suite on Chromium, and on Firefox and WebKit the tests tagged
  `browser-sensitive` with the layout sweep on `375x812` and `1600x900`. The nightly `schedule` and
  every `workflow_dispatch` run everything on all three engines (ADR-0498). `check_e2e_matrix.py`
  fails when a list leaves out an engine or a shard, when a leg other than Firefox or WebKit on a
  pull request is restricted, or when a leg names a device class `DEVICE_CLASSES` does not declare.
- [ ] The `Exchange changes carry the e2e label` job runs on `opened`, `synchronize`, `reopened` and
  on `labeled` only for the `e2e` label, for drafts too; any other label starts no runner for it
  (ADR-0311).
- [ ] Isolated E2E stacks disable the UEX and SC Wiki schedulers through their canonical Spring
  properties. Catalogue-dependent flows bootstrap their own synthetic prices, terminals and location
  choices before the first cached read; neither a live upstream feed nor another test's side effects
  supply their preconditions.
- [ ] The Compose E2E override clears the inherited static host mappings for backend, frontend
  and ingest so Keycloak's network alias resolves the issuer from those containers.
- [ ] The E2E and smoke workflows cache Playwright browsers by distribution release, CPU
  architecture, engine and Playwright version, and save them only on `main`. A runner on another
  release downloads its own browser binaries even when Playwright uses the same browser revision.
- [ ] Every E2E and smoke test method runs under a three-minute timeout, so a browser call that is
  never answered fails that one test and names it, instead of holding the shard until the job's
  45-minute limit; a method that legitimately runs longer carries its own `@Timeout`.

**Enforced by:** `frontend/src/e2e/resources/junit-platform.properties` (the default test timeout) ·
`.github/workflows/e2e.yml` (`concurrency.group`, `jobs.e2e.if`,
`jobs.build-stack.if`, `jobs.build-stack-main.if`, `jobs.exchange-label.if`, `jobs.e2e.strategy`) ·
`.github/actions/build-e2e-images` · `.github/actions/cache-playwright-browsers` ·
`.github/scripts/build_e2e_images.sh` ·
`.github/scripts/check_e2e_gate_mirror.py` · `.github/scripts/check_e2e_matrix.py` ·
`.github/workflows/e2e-image-cache.yml` · `E2ePrebuiltImageParityTest` ·
`.github/workflows/repo-lint.yml` (`Repository gates` → `e2e-gate-mirror / …`) · **Decision:** [ADR-0169](../adr/0169-the-e2e-concurrency-group-is-keyed-on-the-gates-own-verdict.md),
[ADR-0311](../adr/0311-the-exchange-label-job-runs-only-on-events-that-can-change-its-verdict.md),
[ADR-0498](../adr/0498-pull-requests-run-the-whole-e2e-suite-on-chromium-and-the-browser-sensitive-part-on-the-others.md),
[ADR-0317](../adr/0317-the-e2e-image-build-reads-a-registry-cache-that-only-main-writes.md)

## Out of scope

- The deploy script (`deploy.sh`), the other operational scripts and their `basetool-*` systemd units
  are **not** delivered via the bundle (self-update hazard). They are installed and updated by the
  Ansible role (`25-scripts.yml`, `27-observability.yml`) as a deliberate, operator-driven host
  change (ADR-0188) — never by a promotion. The Quadlet units of the stack itself, by contrast,
  **are** bundle payload (REQ-OPS-004). Bootstrap, token rotation, keystore rotation and the edge
  mechanics live in `docs/deployment.md` and `ansible/README.md`.
- Application-level configuration delivered as environment variables in `basetool.env` is host-only and
  out of scope here (it is never bundled). The list of env keys lives in `README.md`.

### REQ-OPS-028 — Every JVM container names its garbage collector

A container that passes `-XX:+UseContainerSupport` without a collector flag does not choose its
collector; HotSpot's ergonomics do. G1 is selected only on a *server-class machine* — at least
**2 CPUs and at least 1792 MB** — and under container support that memory figure is the **cgroup
limit**, not the host's. Below either bound it falls back to SerialGC silently: no log line, no
warning, and nothing in any metric that names the collector.

That had been true of `frontend` (1280M) and `ingest` (512M) for the entire life of the limit
scheme, while `backend` (2048M) ran G1 only by the accident of its limit. `keycloak` was the only
module that ever said so, via `-XX:+UseG1GC` in its vendor image.

**Every JVM service therefore names its collector in `JAVA_TOOL_OPTIONS`**, and omitting it is a
defect whether or not ergonomics currently picks the intended one:

|  Service   | Limit |                                                               Collector                                                                |
|------------|-------|----------------------------------------------------------------------------------------------------------------------------------------|
| `frontend` | 1792M | `-XX:+UseG1GC`                                                                                                                         |
| `backend`  | 2048M | `-XX:+UseG1GC`                                                                                                                         |
| `ingest`   | 512M  | `-XX:+UseSerialGC` — deliberate; a relay that is idle between bursts does not benefit from G1, and Serial's native overhead is smaller |

The REQ-OPS-020 sizing rule gains a clause with this: **a memory-limit change that
crosses 1792 MB changes the collector**, with a different heap layout, different native overhead and
different pause behaviour. It must be made deliberately, not discovered afterwards — which is the
whole reason the flag is mandatory rather than advisory.

**Acceptance**

- [x] `frontend`, `backend` and `ingest` each pass an explicit collector flag.
- [x] The backend and its migration job share GC and safepoint diagnostics in both profiles
  and their generated units (REQ-OBS-007). The frontend, ingest and the development probe
  do not inherit those diagnostics.
- [x] The frontend's limit is at or above 1792M, so ergonomics and the explicit flag agree rather
  than contradict each other.
- [x] The sum of limits over all prod-profile services stays under ADR-0085's ~14 GB review trigger
  (9792 MiB app + 4368 MiB monitoring = 14 160 MiB).
- [x] The running collector is verifiable without reading a flag: `jvm_gc_pause_seconds_count`
  carries `gc="G1 Young Generation"` for G1 and `gc="Copy"` + `gc="MarkSweepCompact"` for Serial.

**Code:** `docker-compose.yml` (each service's `JAVA_TOOL_OPTIONS`) · the REQ-OPS-020
[sizing ledger](#sizing-ledger) · **Decision:**
[ADR-0175](../adr/0175-jvm-garbage-collectors-are-set-explicitly.md)

### REQ-OPS-029 — A release announces every artifact it publishes

The GitHub Release body is **generated**, not written: `.github/scripts/extract_release_notes.py`
slices the dated CHANGELOG section and appends a footer naming the container images to pull and the
SBOMs to audit. That footer is the only description of the release most readers ever see, so an
artifact missing from it is not a documentation gap — it is, to every consumer, an artifact the
release does not have.

**The footer's two lists are therefore derived from the pipeline and asserted against it**, not kept
by hand beside it:

- `SERVICE_IMAGES` must equal the service entries of the `module:` signing matrix in
  `release-images.yml` and the four services of the reuse plan. The two bundles are mandatory
  entries in the signing matrix and have separate delivery instructions.
- `SBOM_MODULES` must equal the shipped-module set of REQ-OPS-025 — the modules whose BOM is
  attached and committed under `<module>/docs/`.

Both are checked in **both directions**. A list that omits what the release ships understates it; a
list that names something the release does not build advertises a tag nobody can pull, which is the
worse failure because it looks like a broken registry rather than a stale file.

**Why this is its own requirement.** REQ-OPS-025 made the *set of SBOMs* an assertion across four
places, and the same drift then happened one step further downstream in the fifth. `ingest` was in
the build matrix, the scan matrix, the signing matrix and the SBOM asset list, and absent from the
notes — so **v1.8.1, v1.8.2 and v1.8.3 each announced two of the three images they shipped**, and
pointed readers at two of their four SBOM directories. Nothing failed; the release simply
understated itself three times. The lesson REQ-OPS-025 drew — that a hand-kept list beside a
generated one is a silent-drift machine — did not stop at the artifacts themselves.

**Acceptance**

- [ ] `extract_release_notes.py` builds the image and SBOM lists from `SERVICE_IMAGES` /
  `SBOM_MODULES` rather than from literal lines, so the two sections cannot disagree with each other.
- [ ] `check_sbom_coverage.py` fails if either bundle is absent from the signing matrix or its
  service entries differ from the reuse plan or `SERVICE_IMAGES` in either direction.
- [ ] The same check fails when `SBOM_MODULES` and the REQ-OPS-025 shipped set differ in either
  direction.
- [ ] Both run on every pull request through `repo-lint.yml` (`sbom-coverage`).

**Enforced by:** `.github/scripts/extract_release_notes.py` ·
`.github/scripts/check_sbom_coverage.py` · `.github/workflows/repo-lint.yml` (`sbom-coverage`) ·
**Related:** REQ-OPS-025 (the set it mirrors), REQ-OPS-023 (provenance for those same assets)

### REQ-OPS-030 — The object layout is set once and matched by the baked startup cache

All three application JVMs run **`-XX:+UseCompactObjectHeaders`** (64-bit object headers instead of
96-bit), a product option since JDK 25 (JEP 519) and the default from JDK 27 (JEP 534), the JDK the
stack runs (ADR-0398). It was taken on the 25 LTS ahead of that default because the stack is
memory-constrained: 14 160 MiB of declared limits against a 15.24 GiB host, inside ADR-0085's ~14 GB
review trigger. On JDK 27 the flag stays explicit in both places below, so the parity of the cache
and the runtime never rests on a JDK default.

**The flag is set in two places and both are mandatory:**

|                               Place                               |                               Why                                |
|-------------------------------------------------------------------|------------------------------------------------------------------|
| `docker-compose.yml` / `quadlet/env.d` → each `JAVA_TOOL_OPTIONS` | The runtime layout; beside the collector flag of REQ-OPS-028     |
| `docker/app/Dockerfile` → `layout=` in the AOT-cache training run | The image build's training run, which cannot see `JAVA_TOOL_OPTIONS` |

Each image carries a startup cache created during its build — since 2026-09-23 the Java **AOT
cache** `/app/app.aot` (ADR-0209), before that a dynamic AppCDS archive `/app/application.jsa`. The
cache records the object layout it was created with and the JVM validates it at startup, so the two
settings must agree. They cannot be kept in step by accident: the training run happens during the
**image build**, where `JAVA_TOOL_OPTIONS` is not set. A JVM started with the other layout prints
`Unable to use AOT cache. The AOT cache's UseCompactObjectHeaders setting (enabled) does not equal
the current UseCompactObjectHeaders setting (disabled)` and **starts normally without the cache**
(the AppCDS wording was `Unable to use shared archive file` / `Loading dynamic archive failed`).
Setting the flag on one side only therefore costs the startup saving — measured on the three images
in ADR-0209 — with nothing failing. The check rules in both directions.

**Both halves of that failure are now detected** (IMG-CI-13, 2026-09-23):

- **At build time.** The training run must complete the context refresh, the cache must be written,
  and a second start under `-XX:AOTMode=on` with the image's own layout must accept it — otherwise
  the image build fails. Until 2026-09-23 the AppCDS run was best-effort (`|| true`, an entrypoint
  that only tested whether the archive *existed*), and the backend and frontend training runs had in
  fact been dying at the missing keystore for as long as that code existed, unnoticed.
- **Before an image is built, for the backend.** A test starts the backend in a JVM of its own with the
  training run's options, read from `docker/app/Dockerfile`, and fails when the refresh needs a live
  service.
- **At run time.** A deployment that starts with a different layout — including the documented
  rollback `BASETOOL_EXTRA_JAVA_OPTS=-XX:-UseCompactObjectHeaders` — writes the lines above to its
  `<svc>-stdout` stream, and the Loki rule **`JvmStartupCacheRejected`** (warning) fires on them.
  `scripts/check-loki-rule-signatures.py` holds the rule to the verbatim lines.

**The heap saving does not license a smaller budget until it is measured.** Every JVM figure in the
REQ-OPS-020 [sizing ledger](#sizing-ledger) was measured with 96-bit headers and is the *before*
side of this change. Limits and `MaxRAMPercentage` values stay exactly as REQ-OPS-020 and
ADR-0175 left them until a post-deploy re-measurement replaces the table — the same one-variable-at-
a-time rule the collector change had to learn (ADR-0175: the previous table compared figures taken
on two different collectors).

**Acceptance**

- [x] `backend`, `frontend` and `ingest` each pass `-XX:+UseCompactObjectHeaders` in
  `JAVA_TOOL_OPTIONS`.
- [x] The image's training run passes the same flag; the table above names both places.
  Amended 2026-09-25 (ADR-0214): this item used to require a comment on each side naming the other.
- [x] The image build fails when the training run does not complete the context refresh, when no
  cache is written, or when a start under `-XX:AOTMode=on` with the image's layout refuses the cache
  (verified 2026-09-23 with two deliberately broken ingest builds — a verifying start under the
  other layout, and a training run without its JWK-set stub — each failed with its `[AOT] FAILED`
  message).
- [x] A backend bean that needs a live service while the context refreshes fails a test, not first the
  image build.
- [x] The training run succeeds under the release builder (a `docker-container` BuildKit), not only
  under the local default one: every `OTEL_*` variable BuildKit injects into the `RUN` step is unset
  before the JVM starts (ADR-0209 Amendment 1; verified 2026-09-23 by building the ingest image with
  such a builder — `origin/main`'s Dockerfile fails at `otlpGrpcSpanExporter`, the fixed one passes).
- [x] The cache holds no machine code, so an image trained on one CPU starts on any other: training
  runs with `-XX:-AOTAdapterCaching -XX:-AOTStubCaching`, and the image build fails on any
  `aot,codecache` line of the verifying start other than `AOT Code Cache is empty` (ADR-0209
  Amendments 1 and 2; verified 2026-09-23 — the image from `origin/main` loaded 723 code entries,
  the fixed one none, and a build with adapter caching switched back on failed at that check;
  re-verified 2026-10-31 on Temurin 25.0.4.1, where a cache with code fails the new check, and on
  25.0.5, which logs no code-cache line and passes).
- [x] `JvmStartupCacheRejected` fires on the JVM's rejection lines and stays silent on an accepted
  start (`check-loki-rule-signatures.py`, run in `repo-lint.yml`).
- [x] No memory limit and no `MaxRAMPercentage` changed in the same unit of work.
- [x] No change to the memory monitoring is required: `jvm_memory_*` and the container working-set
  alert are the measurement instrument, and the 90 % `ContainerMemoryHigh` line can only move
  further away.
- [ ] Re-measured on production after a full week under the new layout, with the snapshot queries in
  `monitoring/README.md`, and the new figures written into the REQ-OPS-020 sizing ledger. Freed
  headroom may be spent only after that.
- [x] The cache keeps AOT class linking although JDK 27 then loses the built-in class loaders'
  parallel-capable registration, so Tomcat's `ParallelWebappClassLoader` warns once on every start
  (ADR-0209 Amendment 3, upstream JDK-8398809 via adoptium/adoptium-support#1597). The warning is
  not suppressed,
  and every bump of the runtime digest re-checks it (`monitoring/README.md`, *After a Temurin bump:
  re-check the AOT-cache class-loader defect*; verified present on Temurin 27.0.1.1+4, 2026-12-01).
- [ ] A Temurin update fixes that defect (JDK-8398809): a start under the image's cache logs no
  `capable of loading classes in parallel failed`, and ADR-0209 Amendment 3 records the version
  (#3893).

**Code:** `docker-compose.yml` and `quadlet/env.d/*.env.tmpl` (each service's `JAVA_TOOL_OPTIONS`) ·
`docker/app/Dockerfile` (the training `RUN`) · `monitoring/loki/rules/fake/basetool-log-alerts.yml`
(`JvmStartupCacheRejected`) · **Decision:**
[ADR-0180](../adr/0180-compact-object-headers-on-java-25.md),
[ADR-0209](../adr/0209-the-images-ship-a-java-aot-cache-trained-eagerly-and-verified-at-build.md) ·
**Related:** REQ-OPS-028 (the other JVM flag, same file, same failure class), REQ-OPS-020 (the
measured limits this must not pre-empt)

### REQ-OPS-031 — The image build leaves nothing root-owned behind, and the image starts unmounted

The startup-cache training run of REQ-OPS-030 is a **real application start** — since 2026-09-23 two
of them, the training run and the start under `-XX:AOTMode=on` that verifies its cache — so Logback
builds every
appender `logback-spring.xml` declares and creates `logs/<svc>.log` and `logs/<svc>-error.log`
relative to `WORKDIR /app`. It runs *before* `USER 10001:10001`, and a `USER` switch does not change
an existing file's owner — so without cleanup those files ship inside the image owned by `root`.

**Every artefact the training run writes is removed in the same `RUN` layer.** The same layer is the
whole requirement: a later `RUN rm` only stacks a whiteout on top and still ships the bytes
underneath, so "cleaned up afterwards" would leave the payload in the published image and merely
hide it. `/app/logs` itself must survive, owned by `10001:10001` — it is the mount point the compose
templates bind `/var/log/basetool/<svc>` over. The same `RUN` also removes the empty, root-owned
`/tmp/tomcat.*` and `/tmp/tomcat-docbase.*` working directories each start leaves behind (found
2026-09-23; every image since the training run existed carried two of them).

**The property this protects is that a published image starts with nothing mounted over it.** The
baked files broke it, in a way that reads as an application defect: `/app/logs` *is* writable by the
app user, so creating a new file there succeeds, but appending to a root-owned one does not. Logback
escalates the failed `openFile(logs/<svc>.log,true)` to `Logback configuration error detected` and
the container exits 1 — before any application code runs, and therefore before any of the
configuration errors an operator running the image bare would actually be trying to read.

> [!note] Production never saw this, and that is the point
> `docker-compose.yml` bind-mounts `/var/log/basetool/<svc>` over `/app/logs` on all three services, so
> the baked files were hidden on every deployed start. The defect was **latent for the life of the
> Alpine images**: the artefact was broken while the deployment was not, and no probe, alert or log
> line could have said so. A mount may supply data; it may never be the thing that makes an image
> work.

**The clean-up happens after training, not instead of it.** Suppressing the files by pointing the
training run at a console-only logging config was considered and rejected: it would keep
`AsyncAppender`, `RollingFileAppender`, `SizeAndTimeBasedRollingPolicy` and the module's
`PiiMaskingPatternLayout` out of the archive although every real startup loads them (measured on the
`ingest` image, 2026-09-16: 56 classes and 278 KB less), and a logging config that fails to parse
guts the entire training run — 14 635 classes down to 3 898 — while still producing a `.jsa`, which
the `ENTRYPOINT`'s `if [ -f ... ]` fallback cannot detect, exactly the silent-degradation shape
REQ-OPS-030 exists to prevent. A bare `-Dlogging.config=` suppresses nothing at all: Spring Boot
reads an empty value as *no explicit config* and falls back to the classpath `logback-spring.xml`.

**Acceptance**

- [x] `backend`, `frontend` and `ingest` clear `/app/logs` inside the training `RUN` and recreate the
  directory owned by `10001:10001`.
- [x] `find /app -user 0` returns nothing in each published image. This is the check, rather than
  "the log directory is empty": it catches the whole class, and it was what showed the log files
  were the only instance of it.
- [x] `docker run` on the image with **no** `/app/logs` mount gets past Logback — it fails on missing
  configuration, not on `(Permission denied)`.
- [x] The training run keeps the full logging configuration, so the REQ-OPS-030 cache stays
  representative: the appender and masking classes every real startup loads are in it. (The other
  training flags changed on 2026-09-23 — an eager refresh with per-module stubs instead of
  `lazy-initialization`, ADR-0209.)
- [ ] The `find /app -user 0` assertion runs in `release-images.yml` against the built image, so a
  future build-stage side effect fails the build instead of waiting to be noticed. Not built — today
  the guarantee rests on `docker/app/Dockerfile` and this requirement.

**Code:** `docker/app/Dockerfile` (the training `RUN`; one file for all three images since
2026-09-23) · **Related:** REQ-OPS-030 (the training run this cleans up
after, and the same silent-degradation failure class), REQ-OPS-014 (the runtime posture the fixed
UID/GID serves)

### REQ-OPS-032 — The host applies security updates unattended, and says when it has not

The production host installs **security advisories** without a person, daily, and reports whether it
did (OPS-SEC-01, 2026-09-22). Until then nothing on the Rocky host patched it: the retired Ubuntu
host had unattended-upgrades and the bootstrap role had no successor, so the kernel, openssh,
haproxy, glibc and the host-native `node_exporter` and `alloy` were fixed only when somebody ran
`dnf upgrade` by hand.

- **`dnf-automatic`, `upgrade_type = security`, `apply_updates = yes`, `reboot = never`**, configured
  as a whole file by the bootstrap role (`tasks/45-updates.yml`). A feature update is never applied
  unattended.
- **The container runtime is excluded** — `podman`, `crun`, `conmon`, `netavark`, `aardvark-dns`,
  `containers-common`, `passt` (pasta) and `skopeo` — by the owner's decisions of 2026-09-22 and, for
  `skopeo`, 2026-11-20: they change how every container starts, and they move on a tested maintenance,
  testing host first. `skopeo` is part of the set because Podman 6's `containers-common` sets a skopeo floor that no package relation enforces
  on EL, and because `deploy.sh` resolves and logs in with it (ADR-0199 Amendment 1).
- **The window is 07:00 host-local plus up to 15 minutes**, clear of the backup (04:15, up to an hour),
  the restore drill (Sunday 05:30), the weekly cleanup (Saturday 02:00 UTC) and the certificate
  collector (03:40).
- **A reboot is an owner decision**, never automatic. The host reports that one is due instead:
  `scripts/host-updates-metrics.sh` writes `basetool_host_reboot_required` from `needs-restarting -r`,
  run from `dnf-automatic.service`'s `ExecStopPost=` and again at boot.
- **Every run records itself**: the same script writes the run's timestamp and outcome from systemd's
  `$SERVICE_RESULT`. `HostSecurityUpdatesFailing`, `HostSecurityUpdatesStale` and
  `HostRebootRequired` read them (REQ-OBS-011).
- **The compose pin follows the host-native `alloy` and `node_exporter`.** Both are unpinned host
  packages whose version is chosen in `docker-compose.monitoring.yml`. When the host package moves —
  an advisory applied here or a manual `dnf upgrade` — the image pin moves to the running version in
  a reviewed commit, after the configuration passes `scripts/check-monitoring-configs.sh` against the
  new image; the host package is not rolled back to the pin (ADR-0199).
- **Dependabot does not propose `node-exporter`.** EPEL packages a release only after upstream
  publishes it, so a Dependabot bump would move the pin ahead of a host that cannot follow; the pin
  moves by hand once the host runs the new version. `alloy` stays proposed: Grafana's own repository
  carries the upstream releases, so its bump is the cue for the host's tested maintenance, testing
  host first, and is merged once the host runs that version.
  Verify that the RPM is published and record `rpm -q alloy` on testing and production
  after the rollout.
- **Alloy journal compatibility.** Hold Alloy at 1.22.1 until a stable RPM fixes the
  [EL10 journal crash](https://github.com/grafana/alloy/issues/8046). Before a rollout,
  run [the journal check](../../scripts/check-alloy-journal.sh) with the candidate RPM
  binary in an isolated EL10 environment. Require delivery of the full compressed field
  without a crash. Keep version conformance and new release proposals enabled.

**Acceptance**

- [ ] `scripts/check-alloy-journal.sh` rejects a crash or a missing journal message and
  passes with the approved Alloy RPM on EL10.
- [ ] `check-conformance.py --only host-exporter-versions` passes against the host: the running
  `alloy_build_info` and `node_exporter_build_info` versions equal the compose pins.
- [ ] `check-conformance.py --only security-updates-enabled` passes against the host: the timer is
  enabled and active, the configuration is security-only and applies, and every package of the
  runtime set above is excluded.
- [ ] `host-updates-metrics.test.sh` passes: a run is recorded by the run, a boot refresh keeps it,
  and a reboot state that cannot be read is left out rather than written as `0`.
- [ ] `ops_audit_2026_09_alerts_*_test.yml` pass: each of the three alerts fires and stays silent where
  it must.

**Enforced by:** `ansible/roles/basetool_host/tasks/45-updates.yml` ·
`scripts/host-updates-metrics.sh` · `scripts/basetool-host-updates-metrics.service` ·
`monitoring/prometheus/alerts/infrastructure.yml` · `scripts/check-conformance.py` ·
`scripts/check-monitoring-configs.sh` · `.github/dependabot.yml` · **Decision:**
[ADR-0199](../adr/0199-the-host-applies-security-updates-unattended-with-the-container-runtime-excluded.md)

### REQ-OPS-033 — A realm gets the Basetool's shape from the provisioner, never by hand

Every environment's Keycloak realm carries the **production shape** of what the Basetool owns, and
that shape is applied by `scripts/provision-keycloak-realm.py` rather than rebuilt from runbook
steps. The realm lives in each host's `db-keycloak` and no artifact carries it, so REQ-OPS-022's
lock-step stops at the realm: on 2026-09-22 the testing realm had no audience mapper, no extractor,
gateway or Android client and no DPoP policy, and the backend's audience gate could not be enabled
there.

- **The desired state is production's**, read with the secret-free
  `scripts/keycloak-config-snapshot.sql` and written into the script: the Basetool's clients and
  their flags, attributes, redirect URIs, web origins, scope assignments and mappers; the
  `extractor-ingest` / `extractor-ingest-only` scopes and their audience mappers; the
  service-account roles; the realm's token and session settings. What production carries that looks
  unintended is reproduced and marked `PROD-AS-IS`, and changes in production first.
- **Admin API tokens target the Admin API.** The owned `backend-service` client receives the
  built-in `kc-admin-api` client scope as a default scope. On Keycloak 26.8.2 this supplies both the
  realm's Admin API audience and the required scope claim. The provisioner references the existing
  built-in scope without creating or changing it, assigns it to no other Basetool client, and keeps
  the upstream audience check enabled. Generated sandbox/E2E realms preserve the same contract with
  synthetic fixtures; the existing realm-management role grants remain required.
- **Environment-specific values are arguments** (`--public-origin`, `--grafana-origin`). No
  production hostname is written into another realm.
- **The realm is named `basetool`**, default role `default-roles-basetool`, in every environment.
  Production was renamed from its former name at the host-layout cutover (ADR-0319); no rename tool
  remains in the repository.
- **Dry run by default.** `--apply` writes, then re-plans; the apply fails unless the second plan is
  empty. A realm in shape produces no write at all.
- **Additive.** An object only the target realm has is reported and left alone. The exceptions are
  owner decisions, each named in the script — the retired Android client (below), the
  retirements of 2026-09-22 (below), the frontend's wildcard callback (below, ADR-0202 amendment
  11), every client-level protocol mapper on `basetool-sc-extractor` and on a
  third-party client (2026-09-28, ADR-0202 amendment 4), and `offline_access` on
  `basetool-frontend`, `backend-service`, `basetool-ingest-gateway` and `grafana` (2026-09-28,
  ADR-0202 amendment 5) — and the scope lists of a client the same run created.
- **Least privilege for the backend's Admin API identity** (owner decision on #3151, ADR-0202
  amendment 10): `backend-service`'s service account holds `manage-users` and `view-users` of
  `realm-management`. `view-realm` is taken back wherever it is held — `- service-account roles
  realm-management:view-realm withdrawn (…)` — because no backend, frontend or ingest call reads
  the realm. An identity that cannot read or change the account gets the withdrawal under
  `[manual]`, like a grant it cannot make.
- **Grafana's admins hold the client role `grafana-admin`** (owner decision on #3151, ADR-0202
  amendment 10, REQ-OBS-008): with `--grafana-origin` the `grafana` client carries the role and
  exactly one client-level mapper, `client roles`, which puts the client's roles into the ID token
  and userinfo as `grafana_roles`; any other client-level mapper on it, the former `realm roles`
  mapper included, is a planned removal. The role is assigned by hand.
- **The exchange clients carry no client-level mapper.** A mapper found on `basetool-sc-extractor`
  or on a client of `scripts/keycloak/external-clients.json` is a planned removal, not a report: the
  dry run lists it and exits `2`, the apply deletes it, and the verify pass fails while one is left.
  A hand-added `basetool-backend` audience mapper therefore cannot outlive an apply that verifies
  clean (owner decision 2026-09-28, finding G5-L4 of #2092).
- **Production entries retired on 2026-09-22 converge away wherever they are found** (owner
  decision 2026-09-22, ADR-0202 amendment): `basetool-sc-extractor`'s authorization-code flow and
  its two loopback wildcard redirect URIs (`REQ-INGEST-002`); `basetool-frontend`'s
  `http://frontend:18081` redirect URI and web origin. Gone from production since the owner-approved provisioner apply of 2026-09-23;
  the testing realm keeps them until it is provisioned.
- **`basetool-frontend` returns to its exact callback only** (owner decision, ADR-0202 amendment
  11, `REQ-SEC-091`): its only redirect URI is `<--public-origin>/login/oauth2/code/keycloak` and its
  only post-logout target the bare `<--public-origin>`. The former `<--public-origin>/*` is withheld
  — a planned `- redirect URI <origin>/* withheld (the web login returns to its exact callback only,
  ADR-0202 amendment 11)` line wherever found, never reported as “not in the production shape” —
  and the post-logout attribute converges like every attribute. Production narrows on the owner's
  next apply (`docs/deployment.md` → *Narrowing the web login's callbacks*).
- **`basetool-frontend` carries `baseUrl` = `<--public-origin>/`** (2026-09-25, ADR-0202
  amendment 3, `REQ-SEC-071`) — an added field, not in the 2026-09-22 production snapshot, so that
  Keycloak's error pages for the web login link back to the app. Production carries it, equal to
  what the provisioner converges to.
- **`basetool-frontend` carries the `amr` mapper** (`oidc-amr-mapper`, access token only;
  REQ-SEC-082, ADR-0202 amendment 12): an added mapper that names the login's second factor, which
  hardening step 11 marks on every OTP Form. A frontend without it gets
  `+ basetool-frontend: mapper 'amr' -> oidc-amr-mapper`, a drifted one is corrected. Production and
  the testing host get it before the release that relies on it
  ([`deployment.md` → *Admin OTP in the access token*](../deployment.md#admin-otp-in-the-access-token-amr)).
- **The retired Android client is deleted wherever it is found** (owner decision 2026-10-17,
  ADR-0268, ADR-0202 amendment 7, #2674): the client policy `krt-mobile-dpop-policy` is detached
  first, the client profile `krt-mobile-dpop` removed next, and the client `basetool-android` —
  with its marker role, mappers and scope mappings — deleted last. Each is a planned `-` line in
  the dry run, both client-policy lists are rewritten without only that entry, so no other policy
  or profile is lost, and the verify pass fails while one is left. The client is never reported as
  “not in the production shape”, and the id stays reserved for third-party clients.
- **No secret is printed, logged or sent back.** A confidential client the run creates is reported
  with the Admin Console path to its generated secret and the `basetool.env` variables that need it.
- **Built-in Keycloak objects are never touched**; realm-wide hardening stays in
  `KEYCLOAK_HARDENING_RUNBOOK.md`. The one exception is additive: **every member may hold an
  offline session** (owner decision 2026-09-28, ADR-0202 amendment 5). The provisioner adds the
  `offline_access` realm role to the composites of the realm's default role and maps it on the
  `offline_access` client scope, and never removes either; a realm without the role, the default
  role or the scope is a problem, not a write. This reverses hardening step 10, so **only the
  exchange clients are offered the `offline_access` scope**: the SC Extractor and the approved
  third-party clients, whose offline sessions are pinned at 30/90 days (`REQ-XCH-005`).
  `basetool-frontend`, `backend-service`, `basetool-ingest-gateway` and `grafana` (when managed)
  have it withheld — a planned `- optional scope 'offline_access' withheld (offline sessions are
  for the exchange clients only, ADR-0202 amendment 5)` line wherever found, never offered to one
  the run creates; owner decision 2026-09-28.
  **`offline_access` is no realm default client scope either** (a second exception to „built-in
  objects are never touched", owner decision the same day): the provisioner removes it from the
  realm's default and optional client scopes wherever it is listed —
  `- realm optional client scope 'offline_access' removed (…)` — so a client created by hand does
  not inherit it; the extractor and the third-party template name it themselves.
- **Approved third-party clients come from one template** (2026-09-26, `REQ-XCH-005`,
  ADR-0217): every entry of `scripts/keycloak/external-clients.json` is created and converged as a
  public device-grant client with consent, DPoP-bound tokens, a 30/90-day offline session, `basic`
  as its only default scope and the ten `exchange.*` scopes plus `offline_access` as optional ones;
  what the template never offers is withheld wherever found. The realm pins the device code's
  lifespan and polling interval and the `krt-theme` login theme. A browser extension's entry adds
  `extensionOrigins` (its `chrome-extension://<id>` origins) and `firefoxExtension`; they become the
  client's Web Origins, with `*` on that client alone for a Firefox build (it admits every origin,
  web pages included; ADR-0303), and a malformed one refuses the run
  (ADR-0303).
- **A fresh realm is in shape after one run.** Keycloak 26 keeps its own
  `backchannel.logout.session.required` when a client is created, so the provisioner writes the
  attributes a create did not store right after it.
- **A WebAuthn policy is written whole.** The passwordless policy states its passkey requirement
  with `residentKey` = `required` and leaves the deprecated `requireResidentKey` `not specified`,
  which Keycloak warns about at every policy load while it is `Yes` or `No`. Keycloak 26.8 applies a
  realm update's WebAuthn policy only when the update names that policy's `RpEntityName`, and then
  rebuilds the policy from the update alone, resetting every key it leaves out. The realm-settings
  update therefore carries every live key of a WebAuthn policy it changes, with the managed keys
  overlaid, and no other key of that policy changes.

**Acceptance**

- [ ] `provision-keycloak-realm.test.sh` passes: a dry run writes nothing; an apply from an empty
  realm builds the shape and verifies clean; a second apply sends no write; target-only objects are
  reported and still present; no secret appears in the output or in any payload.
- [ ] After provisioning, `keycloak-config-snapshot.sql` run on the environment and on production
  diffs only in the lines its header lists as environment-specific.
- [ ] `provision-keycloak-realm.test.sh` section 8: against a realm still carrying the entries
  retired on 2026-09-22, the plan removes exactly those and a second apply is empty.
- [x] Section 26: a `basetool-frontend` with the former `<origin>/*` redirect URI and the
  `<origin>/*##<origin>` post-logout list plans exactly the withheld wildcard and the narrowed
  attribute, writes nothing in the dry run, is left with the exact callback and the bare origin by
  the apply, and a second apply sends no write.
- [x] Section 13: a passwordless policy with `requireResidentKey` = `Yes` converges to
  `not specified` and keeps its entity name, signature algorithms, user verification and passkey
  switch; the stub, like Keycloak, ignores a WebAuthn policy update without its `RpEntityName` and
  drops every key such an update leaves out.
- [x] Section 4: a realm still holding `basetool-android`, its marker role, the DPoP policy and
  profile plans exactly the three deletions in order (policy, profile, client), writes nothing in
  the dry run, deletes them on apply while every foreign policy and profile survives, verifies
  clean, and a second apply sends no write; a client whose policy is already gone is deleted on
  its own.
- [x] Section 17: a stray audience and claim mapper on the extractor and a role mapper on a
  third-party client are planned as removals and removed by the apply, which verifies clean; a stray
  mapper on `basetool-frontend` is still only reported and kept.
- [x] Section 18: a realm without `offline_access` on the default role and on the client scope gets
  both planned, applied and verified clean; production's state before the 2026-09-28 fix (scope
  mapped, composite missing) plans only the composite; a realm holding both is in shape and gets
  neither write.
- [x] Section 19: a new realm offers `offline_access` to no first-party client but the extractor;
  a realm in production's shape plans exactly the four withheld lines and nothing else, the apply
  removes them and verifies clean, the default role keeps `offline_access`, and a second apply is
  empty.
- [x] Section 20: a realm listing `offline_access` as a realm optional — or default — client scope
  gets it planned away and removed, the other realm optional scopes stay, the extractor and a
  third-party client still carry it explicitly, and a dry run afterwards reads *in shape*.
- [x] Sections 13–15: the exchange scopes and the third-party template are built, an existing
  third-party client loses what the template withholds, and a malformed client list is refused
  before the realm is read; the stub keeps Keycloak's own `backchannel.logout.session.required` on
  creation like the real server, and the first apply still verifies clean.

**Enforced by:** `scripts/provision-keycloak-realm.py` · `scripts/provision-keycloak-realm.test.sh`
(`.github/workflows/keycloak-provisioner.yml`) · `scripts/keycloak-config-snapshot.sql` ·
**Decision:**
[ADR-0202](../adr/0202-a-realm-is-brought-to-the-production-shape-by-a-provisioner-that-never-deletes.md) ·
**Runbook:** [Provision a realm](../keycloak/README.md#provision-a-realm)

### REQ-OPS-034 — Every artifact the build resolves matches a committed checksum

Every direct or nested Actions dependency uses a full commit SHA from a reviewed repository.
The repository gate rejects unlisted repositories, missing local or remote manifests and mutable references.
Serialize public manifest reads. On HTTP 429 allow at most two retries across the entire graph.
Respect Retry-After within the bounded pauses. Fail the audit if a delay cannot be honored.
Every third-party action path in the resolved graph must have explicit settings coverage.
Review subpaths in `ACTION_PATHS` alongside repository changes before rendering the settings.
The repository settings enforce full SHAs and permit third-party repositories individually.
Maintenance proposals use the dedicated App. The inventory and the monitored settings exclude
an external pull-request writer. Confirm the rollback configuration before retiring an approval.
Keep GitHub-owned platform features available. Check the [inventory](../action-policy.md)
and compare the selected-actions settings before and after a policy change (ADR-0514).

The Keycloak provider constrains transitive Parsson on the compile and test classpaths to a
patched release. Keep it out of the provider runtime classpath and provider JAR. Verify that
strict checksum validation rejects the superseded artifacts. See [dependency pins](../dependency-pins.md).

The build verifies what it downloads, not only which version it asks for (SEC-15, 2026-09-23).
`gradle/verification-metadata.xml` lists a **SHA-256 for every jar, POM and Gradle module file**
the build resolves — the applications' runtime and test classpaths, the Gradle plugins, the tool
configurations (Checkstyle, SpotBugs, PIT, JaCoCo, Spotless) and the Node.js
archive the frontend's linters run on — and Gradle refuses an artifact whose bytes do not match, or
that has no entry at all, before it is used.

- Review refreshVersions proposals on a separate branch. Change the selected catalog entries,
  regenerate their verification metadata and record deferrals in the
  [dependency pins](../dependency-pins.md). Keep MapStruct annotations and the processor on the
  same version and verify that generated mappers still populate the intended DTO fields.
- Keep the Google checks in `config/checkstyle/google_checks.xml` aligned with the pinned
  Checkstyle release, including `BlockCommentEndPosition`. Preserve the project's explicit
  naming rule for empty catch blocks and its size limits (REQ-OPS-048).
- **Strict everywhere a product is built**: CI, the E2E and PIT workflows, the three image builds
  (`docker/app/Dockerfile` copies `gradle/`; verified strict on an empty cache in all three builds
  on 2026-09-23) and the release workflows run in the default strict mode.
  `dependency-submission.yml` also requires strict verification of the graph plugin injected by
  the pinned Gradle action. Include the action's init scripts when generating its metadata.
- **The submitted graph reports what the classpaths resolve.** The submission records every
  resolution, detached ones included, so a plugin probe that resolves without the Boot BOM reports
  versions nothing uses. PIT's `addJUnitPlatformLauncher` probe is switched off for that reason; the
  launcher reaches PIT through the test runtime classpath ([`dependency-pins.md`](../dependency-pins.md)).
- **The Gradle Wrapper pins Gradle 9.9.4.** Its `distributionSha256Sum` verifies the binary
  distribution against Gradle's published SHA-256 before extraction; wrapper upgrades regenerate
  the wrapper JAR and launch scripts with the pinned release. A failed download is retried three
  times, 2, 4 and 8 seconds apart (`retries`, `retryBackOffMs`), so a single network timeout in an
  image build does not fail the release; `./gradlew wrapper` keeps both values.
- **Checksums only.** Gradle does not verify PGP signatures (ADR-0208 says why and when to revisit).
- **CI installs one JDK archive, pinned by version and SHA-256.** Only the composite action
  [`setup-jdk`](../../.github/actions/setup-jdk/action.yml) installs a JDK on a runner; the check of
  REQ-OPS-065 uses the JDK 17 the runner brings along. The action downloads the archive
  of the named Temurin release from GitHub, ends the job when the SHA-256 differs from the committed
  one, and hands the file to `actions/setup-java` as `jdkfile`. No vendor API chooses a version, a
  JDK in the runner's tool cache is not taken (`force-download: true`), and a new release or an
  exchanged file reaches CI only through a commit.
  [`dependency-pins.md`](../dependency-pins.md#moving-the-jdk-of-ci) says how the pin moves.
- **The CI tools outside Gradle are pinned the same way** (CI-SEC-12): pip installs read
  `--require-hashes` requirement files under `.github/requirements/`, markdownlint-cli is installed
  with `npm ci` from `.github/tools/markdownlint/package-lock.json`. Both the frontend and
  Markdownlint npm lockfiles require SHA-512 integrity for every resolved copy of
  [glob](https://github.com/advisories/GHSA-w4g8-mp59-hhc3) and
  [minimatch 11](https://github.com/advisories/GHSA-p9q2-3w37-w9wr), including nested packages.
  Require glob 15.0.14 or newer and minimatch 11.0.25 or newer within major 11
  (`test_glob_and_minimatch_toolchain_locks`).
  Ansible consumes a reviewed, SHA-256-locked wheel of all pinned collections (ADR-0512).
  Galaxy availability and system collection discovery cannot influence a check. CI and provisioning use
  the same digest-pinned base, hashed wheels and verified collection manifests. Syntax and lint
  run offline on a synthetic inventory. Record the input lock before verification, even if a check
  fails. Promotion and drift instructions use the same verified launcher. A provisioner verifies the protected publishing workflow,
  the digest and the input fingerprint before allowing access to a dedicated SSH agent.
  Each requirement file is compiled from the `<name>.in` beside it and keeps
  uv's header, from which Dependabot's `uv` entry takes `--universal` and the Python version when
  it recompiles the file; Dependabot's npm entry covers the markdownlint lockfile. The pins it
  cannot see (the JDK, tool binaries in workflow `env`, the Redoc bundle, the cosign release, the
  lokitool archive and its runner image, the collections) are listed in [`dependency-pins.md`](../dependency-pins.md)
  with how each one moves.
- **CI Python tooling uses a fresh environment.** Every PyYAML consumer, including Compose
  generation and the edge test renderer, and the zizmor job use clean virtual environments
  with wheel-only installs under `--require-hashes`. The CI tool installer checks CPython 3.15
  against the lock policy, direct versions against their inputs and package locations against
  the environment. Setup failure blocks consumers, including steps that normally keep running
  after another check fails.
- **`-sources.jar`, `-javadoc.jar` and the Gradle distribution's `gradle-<version>-src.zip` are
  trusted** by pattern: IDE downloads, never on a build classpath.
- **The change that alters the graph carries the regenerated file**, produced by
  `GRADLE_USER_HOME="$(mktemp -d)" ./gradlew --write-verification-metadata sha256 help build :frontend:compileE2eJava`
  ([`CONTRIBUTING.md`](../../CONTRIBUTING.md) → *Dependency verification*). A catalog bump without it
  fails CI with the offending coordinates.
- **The Node.js archive differs per operating system**, so its component carries one artifact per
  platform the build runs on (`win-x64`, `linux-x64` at introduction). Its bumps, and those of
  Ruff and shfmt, take both platforms' SHA-256 from the publisher's digests (REQ-OPS-059).

**Acceptance**

- [x] On an empty Gradle user home, in Linux, `--dependency-verification strict` resolves and runs
  `help`, `assemble`, `compileTestJava`, `:frontend:compileE2eJava`, `:frontend:nodeSetup`,
  `spotlessCheck`, `checkstyleMain`, `spotbugsMain`, every `licensee` and every `cyclonedxBom` without
  a verification failure (2026-09-23).
- [x] The full CI build (`build :frontend:compileE2eJava`) on the maintainer's Windows
  workstation with the warm cache.
- [x] [`:keycloak-spi:checkParssonIsolation`](../../keycloak-spi/build.gradle.kts) runs with
  `:keycloak-spi:check`. It rejects Parsson on the resolved runtime classpath and rejects
  provider archives containing the Parsson package or a nested Parsson JAR.
- [x] An artifact whose checksum is edited in the file fails the build with
  "Dependency verification failed" (the negative case, run once at introduction).
- [x] `test_ci_tools.py` rejects a pre-existing tool directory, a shadowed PyYAML module and a
  mismatched interpreter. It checks the lock inputs and requires successful tool setup for
  all subsequent checks that can run after failure in Repository gates, Self-tests and
  Container checks, as well as the zizmor scan.
- [x] `check_setup_java_pin.py` fails on a use of `actions/setup-java` outside `setup-jdk`, and in
  it on a use without a checksum before it, with a vendor distribution, or without a literal
  `force-download: true`.

**Enforced by:** `gradle/verification-metadata.xml` (every Gradle invocation) · `ci.yml`,
`e2e.yml`, `pitest.yml`, `release-images.yml`, `docker/app/Dockerfile` (strict by default) ·
`.github/scripts/check_setup_java_pin.py` (`repo-lint.yml`, `Repository gates` →
`jdk-pin / …`) ·
**Decision:** [ADR-0208](../adr/0208-gradle-verifies-every-dependency-against-a-committed-sha-256.md)
· **Related:** REQ-OPS-025 (the SBOMs describing what these artifacts become), REQ-OPS-021 (one
image build per commit)

### REQ-OPS-035 — A Dependabot compose bump carries its regenerated units

Dependabot's `docker-compose` ecosystem edits `docker-compose*.yml` only, while production runs the
Quadlet units generated from them (REQ-OPS-004). A compose image bump is therefore **completed on its
own branch before it can merge**: `.github/workflows/dependabot-compose.yml` re-resolves each digest the
bump pins to the index its tag names now, regenerates `quadlet/` with `scripts/generate-quadlet.py`,
fixes the documented monitoring pins with `scripts/check-monitoring-image-pins.sh --fix`, and commits
the result onto the Dependabot branch.

- **Only a compose bump is completed.** The run refuses a branch holding any commit that is not
  Dependabot's (compose files only) or the `basetool-maintenance` App's, and any merge commit; a refused or
  failed run leaves the PR red on `Repository gates`, as before.
- **Check the live branch tips.** Preparation and publication require the workflow commit to
  match the live `refs/heads/main` and the PR head to match the selected commit. An older base
  SHA in the PR metadata is acceptable only if the affected Compose and generated files still
  match the protected checkout.
- **The commit triggers the required checks.** A scheduled or dispatched run on `main` uses a
  `basetool-maintenance` installation token (REQ-OPS-077) and
  `createCommitOnBranch`, so GitHub signs it; `GITHUB_TOKEN` is never used for it, because its commits
  trigger no workflow.
- **It passes DCO** with a `Signed-off-by` matching the maintenance bot author and email.
- **A digest that cannot be resolved is kept and warned about**, never dropped; the workflow never
  adds or removes a file.
- **The test images follow the compose pins.** Each digest-pinned constant in the test-support
  `TestImages` class (Redis, PostgreSQL) is moved to the digest `docker-compose.yml` pins for the same
  `name:tag`, so `TestImagesTest` stays green on the bump; an image the compose file pins to two
  digests is left alone with a warning.
- **Keycloak is not a compose bump.** The compose file and the Quadlet unit run the project's
  `basetool-keycloak` image by the release tag (REQ-OPS-070); the Keycloak distribution is pinned
  only by the `FROM quay.io/keycloak/keycloak:…` line of `docker/keycloak-server/Dockerfile`, which
  Dependabot's `docker` entry for that directory bumps. A bump to another minor stays red on
  `keycloak-version` (REQ-OPS-040) until a human moves the catalog's `keycloak` with it and the SPI
  is rebuilt and re-tested; a digest bump within the pinned minor is green.
- **No `pull_request_target` or `workflow_run` trigger** is used for it.

**Acceptance**

- [ ] A Dependabot PR that bumps a compose image gains one `basetool-maintenance[bot]` commit updating the
  affected `quadlet/systemd/*.container` files (and any documented monitoring pin), and `Repository
  gates` is green on the new head without a human commit.
- [ ] A second run on the completed head commits nothing.
- [ ] An unrelated change on main before the run permits completion. A changed main tip or
  PR head at validation stops the update.
- [ ] A Dependabot branch carrying a human commit or a merge commit is refused with an error naming
  the commit.
- [x] `dependabot_compose_followup.py --selftest` passes in `repo-lint.yml` (`quadlet-drift`),
  including the `sync-test-images` cases and the checks that the real `TestImages` and
  `docker-compose.yml` still hold the pins they sync.
- [ ] A Redis or PostgreSQL digest bump's `basetool-maintenance[bot]` commit also moves the matching
  `TestImages` constant.
- [ ] A Dependabot digest bump of the Keycloak server Dockerfile's `FROM quay.io/keycloak/keycloak`
  line is green on `keycloak-version` (REQ-OPS-040) without a follow-up commit.

**Enforced by:** `.github/workflows/dependabot-compose.yml` ·
`.github/scripts/dependabot_compose_followup.py` · `.github/scripts/create_signed_commit.py` ·
`.github/workflows/commit-gates.yml` (DCO) · `repo-lint.yml` (`quadlet-drift`,
`monitoring-image-pins`) · **Decision:**
[ADR-0215](../adr/0215-a-dependabot-compose-bump-carries-its-regenerated-units.md) · **Runbook:**
`docs/deployment.md` → *Dependabot image bumps* · **Related:** REQ-OPS-004 (the units as the delivered
definition)

### REQ-OPS-036 — A deploy only applies one release

`:stable` is moved onto six artifacts (`backend`, `frontend`, `ingest`, `keycloak`, `config`,
`keycloak-spi`), and
`deploy.sh` resolves each tag separately every tick, so a promotion that is half done, interrupted or
failed on one artifact would otherwise be deployed as a mixed release. A mixed release is not harmless:
once an API is re-cut between modules, every call across the seam answers 404. Per-image signatures
cannot catch it — each image is validly signed.

**A release is what one `release-images.yml` run published.** Every run builds `config` and
`keycloak-spi` itself and, with per-module reuse (REQ-OPS-021), builds only the images whose
inputs changed and re-tags the others from an earlier `main` build. A re-tagged image keeps the
`org.opencontainers.image.revision` label of the commit that **built** it, so the six labels of one
release can name several commits, and six equal labels are not the test. The run signs every
digest it tags, re-tagged ones included, and the Fulcio certificate of that keyless signature names
the run's commit (GitHub Workflow SHA, OID `1.3.6.1.4.1.57264.1.3`), which
`cosign verify --certificate-github-workflow-sha` checks. **The six artifacts are one release of
commit C when each is built from C (its revision label) or carries a signature of C's run** under the
signature gate's identity and issuer (REQ-OPS-015). C is looked for among the set's own labels,
`config` first, because every run builds `config` itself and its label is the run's commit. A set of
full builds needs no lookup, since every label is C
([ADR-0440](../adr/0440-a-release-is-what-one-release-images-run-published.md)).

The rule still catches an interrupted promotion: a digest left over from the older release carries no
signature of the newer release's run, unless that run re-tagged the very same digest — and then it is
the newer release's artifact.

Two gates close it. **`promote.yml`** and **`promote-testing.yml`** resolve the six digests once,
verify each signature (cosign, same identity as before) and require one release
(`.github/actions/verify-one-release`) **before** they move any tag; `promote.yml` then re-tags all
six in a single job. A source tag without a `basetool-keycloak` image is not a release these
workflows can promote. **`deploy.sh`** refuses a non-`--reapply` target that is not one release —
checked after every digest passed the cosign gate — or whose labels cannot be read. The refusal is
not recorded as a bad target (no backoff): the next tick retries, and the promotion finishing makes
it pass. `config`, `keycloak-spi` and `keycloak` take part when they resolve; an unresolvable
`config` or `keycloak-spi` keeps its existing "no change this tick" behaviour, an unresolvable
`keycloak` leaves Keycloak on its unit's own image unless that unit names `basetool-keycloak`
(REQ-OPS-070), and when neither `config` nor `keycloak-spi` resolves the candidates are the app
images' labels. The deployed-release record `last-deployed.digests` carries the Keycloak digest as
its sixth field when the target has one. Break-glass: `BASETOOL_REQUIRE_ONE_RELEASE=false`,
announced in the log.

Before requesting either environment approval, the promotion jobs require both platform labels
to agree and verify GitHub SLSA build provenance for each digest under the release-images identity
on main or a version tag. Match the repository, exact subject and immutable source revision.
Fetch every page of the digest's attestations and verify the resulting JSON Lines bundle.
For a reused digest require both its build revision and the release revision. Config and provider
bundles must originate from the selected release. Absent or invalid evidence blocks promotion.
These additional checks run in GitHub Actions only (ADR-0509).

The host makes one `cosign verify` per artifact whose label differs from the candidate, without a
retry: the same digest passed the signature gate seconds earlier, and a transient failure reads as
"not one release yet", which the next tick retries. The workflows retry three times, because they
have no next tick. With `BASETOOL_COSIGN_VERIFY=false` the host cannot look a signature up, so only a
set built from one commit is one release; a partially rebuilt set is waited out and then refused.

The single `promote` job still moves the six tags one after another, so a tick can land inside
that window (about 30 s per promotion). Labels that **differ** are therefore first waited out as a
promotion in progress: the tick applies nothing, exits 0 and stamps no failure, and
`mixed-release.since` in the state directory records when that set of digests was first seen,
together with the set. Only the **same** mixed set outlasting `BASETOOL_MIXED_RELEASE_GRACE`
(default 900 s) fails the deploy, because then a promotion was interrupted; a record taken for any
other set restarts the clock, so a sighting left over from an earlier mix — one that ended on a
tick that never reached the gate — never counts against a later promotion. A **missing** label is
never waited out. One release removes the record. A record that cannot be written fails the deploy at
once, because the wait would never end.

**Acceptance**

- [ ] Both promotion paths report six verified subjects before approval. A missing attestation,
  unavailable store, mismatched source or incomplete reuse evidence blocks the approval.
- [ ] `promote.yml` and `promote-testing.yml` re-tag nothing before every artifact verified and the
  six are one release, and verify, compare and re-tag the digests their `resolve` job published,
  not the tag.
- [ ] One release means a commit C among the six revision labels such that each artifact is built
  from C or carries a release-images signature (the REQ-OPS-015 identity) whose GitHub Workflow SHA
  is C. A set of full builds passes without a signature lookup, the `:sha-<short>` set of a run that
  re-tagged earlier builds passes, and a set holding a digest C's run did not tag is refused.
- [ ] `deploy.sh` neither pulls nor applies when the target set is not one release or a label is
  missing, and leaves no `failed.digests` record.
- [ ] Differing labels inside the grace exit 0 without a deploy-failure stamp; past the grace, and
  for a missing label at once, the tick exits non-zero and writes the deploy-failure metric.
- [ ] The grace is measured per mixed set: a `mixed-release.since` record that names another set of
  digests, or none, starts the grace anew at this tick.
- [ ] With signature verification off, `deploy.sh` accepts only a set built from one commit.
- [ ] `--check-only` reports the same refusal; `--reapply` is not gated (it re-applies the deployed set).
- [ ] `scripts/deploy.test.sh` covers the wait, the refusal past the grace, the restart for another
  set's record, missing label, success for one build and for a partially rebuilt release, a
  re-tagged image of an earlier release, the search without the config anchor, verification off,
  break-glass and check-only; `verify-one-release.test.sh` covers the workflow gate the same way.

**Enforced by:** `.github/workflows/promote.yml` and `.github/workflows/promote-testing.yml`
(`resolve`, `verify`, `same-revision`, `promote`) · `.github/actions/resolve-release-digests` ·
`.github/actions/verify-one-release` (`verify-one-release.sh`, `verify-one-release.test.sh`) ·
`.github/actions/retag-verified-digest` (`verify-only`) · `scripts/lib/deploy-release.sh`
(`assert_one_release_or_die`, `release_revision_problem`, `published_by_run`) ·
`scripts/lib/container-runtime.sh` (`rt_image_revision`) · `scripts/deploy.test.sh`
(`scenario_mixed_release_*`, `scenario_partially_rebuilt_release_*`) · **Decision:**
[ADR-0440](../adr/0440-a-release-is-what-one-release-images-run-published.md) · **Runbook:**
`docs/deployment.md` → *Promoting to production* · **Related:** REQ-OPS-002, REQ-OPS-015,
REQ-OPS-021, REQ-OPS-022

### REQ-OPS-037 — Every module declares its own quality settings; none is defaulted

The `build-logic` convention plugins (REQ-OPS-046) apply the shared conventions to every module, but
the values that differ per module are **declared by the module itself** in `<module>/build-settings.properties`,
never derived from the module's name with a fallback. A module carved out of `backend` must not
quietly be held to weaker floors than the code it came from (plan G-20).

| Key | Required when the module applies | Read by |
| --- | --- | --- |
| `test.maxHeap` | `java` | every `Test` task's `maxHeapSize` |
| `coverage.instruction`, `coverage.branch` | `jacoco` | `jacocoTestCoverageVerification`, a ratio in (0, 1] |
| `mutation.targetClasses`, `mutation.targetTests` | `info.solidsoft.pitest` | PIT's target patterns, comma-separated |

- **Absence fails configuration.** A missing file, a missing key for an applied plugin, an unknown
  key or a malformed value stops the build with the module, the file and the key named.
- **The file is a configuration-cache input** (`providers.fileContents`): an edit invalidates the
  cache entry, and the build stays configuration-cache clean.
- **The image builds copy it** next to each module's `build.gradle.kts` (`docker/app/Dockerfile`,
  `docker/keycloak-server/Dockerfile`), so it is a shared image input for the release reuse plan.
- **PIT is judged by its completion**, not its exit code: `scripts/check-pit-result.sh` fails the
  weekly mutation run on a cut-off or empty `mutations.xml` (plan C-02).

Values at introduction, identical to the name-keyed maps they replace:

| Module | Test heap | Instruction / branch floor | PIT targets |
| --- | --- | --- | --- |
| `backend` | 4096m | 0.82 / 0.65 | `…backend.service.*` |
| `frontend` | 2048m | 0.60 / 0.46 | `…frontend.service.*` |
| `ingest` | 1024m | 0.93 / 0.85 | the three former `…ingest.service` classes, by name in their concern packages (`contract`, `handoff`, `relay`); since the ingest PIT leg every concern package but `assembly`, `config`, `problem` and `web`, tests `…ingest.*Test` |
| `keycloak-spi` | 1024m | 0.66 / 0.60 | — |
| `logging-support` | 1024m | 0.50 / 0.40 | — |
| `test-support` | 1024m | — | — |

**Acceptance**

- [x] The effective test heap, JaCoCo limits and PIT targets of every module are unchanged
  (dumped before and after with an init script).
- [x] Removing `coverage.branch` from `logging-support`, `mutation.targetTests` from `ingest`, or
  `test-support`'s whole file, adding an unknown key or setting a floor above 1 each fails
  `./gradlew help` with a message naming the module and key.
- [x] `./gradlew help --configuration-cache` reuses its entry on the second run.

**Enforced by:** `build-logic` (`ModuleBuildSettings`, `Project.moduleBuildSettings()`) ·
`*/build-settings.properties` · `scripts/check-pit-result.sh` (`pitest.yml`) · **Related:**
REQ-OPS-038

### REQ-OPS-038 — Guards keyed on today's layout fail instead of going quiet

Several gates find their subject by a path, a directory listing or a package prefix. A file or
package move — the domain modularisation consists of little else — would narrow them one file at a
time while the build stays green (plan G-20, G-24). Each of them therefore fails when it stops seeing
what it guards:

- **Every input path a build script declares exists.** `scripts/check-gradle-input-paths.py`
  resolves each `inputs.file`, `inputs.files` and `inputs.dir` of every tracked `*.gradle.kts`
  (literals, `file`/`fileTree`, `layout.projectDirectory`, `layout.settingsDirectory`, and a `val` holding
  one) and fails on a missing one; Gradle drops a missing `inputs.files` entry silently, leaving the
  task up to date when the real file changes. A selection floor fails it when the parser stops
  finding today's references (`repo-lint.yml`, `gradle-input-paths`).
- **Content scans walk recursively.** `I18nDictionaryCoverageTest` reads every script below
  `static/js` and `TemplateCommentHygieneTest` every page stylesheet below `static/css/pages`, so a
  per-domain subfolder stays covered; each is proven on a subfolder fixture.
- **A frontend DTO mirror without a backend twin fails.** `DtoMirrorConsistencyTest` finds the twin
  by record name anywhere under `backend/src/main/java`, nested records included, or under the name
  `RENAMED_TWINS` gives it; a frontend record with neither fails unless `UNPAIRED_BY_DESIGN` lists it
  with its reason, and a stale entry in either list fails. The frontend `test` task takes the whole
  backend source tree as its input for this.
- **The application contexts keep their shape.** A `ContextShapeTest` in `backend`, `frontend` and
  `ingest` counts, in the running test context, the `@Scheduled` methods, `@TransactionalEventListener`
  methods and controllers of beans under `de.greluc.krt.profit.basetool`, and the
  `SecurityFilterChain` beans, and asserts today's exact numbers (`test-support`'s `ContextShape`).
  A module that leaves the component scan changes a count.
- **NullAway covers the backend by its root package.** The `basetool { nullAwayPackages }` of
  `backend/build.gradle.kts` holds `de.greluc.krt.profit.basetool.backend` alone. NullAway reads an
  annotated package as a prefix, so every package below the root, a module package added later
  included, is checked from its first commit, and there is no list to keep in step (ADR-0237).

**Acceptance**

- [x] The input-path checker's self-test reports a deleted input file and directory, and finds each
  reference shape without taking an `include` pattern or a `buildDirectory` output for a path.
- [x] Each recursive scan finds a fixture placed in a subfolder.
- [x] The mirror pairing reports an unpaired fixture record, pairs a nested backend twin and a
  renamed one, and reports a stale list entry; the real pairing holds at least 267 mirrors.
- [x] `ContextShape` counts a fixture context exactly (a repeated schedule once) and only inside its
  package prefix.
- [x] A planted `return null` from a method without `@Nullable` in a `supply` class, a module the
  former package list missed, fails `:backend:compileJava`.

**Enforced by:** `scripts/check-gradle-input-paths.py` (`repo-lint.yml`) ·
`frontend/…/i18n/I18nDictionaryCoverageTest` · `frontend/…/template/TemplateCommentHygieneTest` ·
`frontend/…/DtoMirrorConsistencyTest` · `*/…/architecture/ContextShapeTest` ·
`test-support/…/context/ContextShape` · `backend/build.gradle.kts` (`basetool { nullAwayPackages }`)
· `build-logic/…/basetool.errorprone-conventions.gradle.kts` · **Related:** REQ-OPS-037

### REQ-OPS-039 — The build sets the test profile once; no test repeats it

Every Gradle `Test` task sets `spring.profiles.active=test` (`basetool.java-conventions` in `build-logic`). An
`@ActiveProfiles("test")` on a test class therefore changes nothing about the profile — but it is
part of the key under which Spring's test-context cache stores an application context, so two test
classes that differ only by that annotation boot two identical contexts, and with the cache's limit of
32 contexts the backend evicted and rebooted contexts it still needed (BLD-PERF-03).

- **No test class carries `@ActiveProfiles("test")`** in any spelling — `"test"`, `{"test"}`,
  `value =` / `profiles =`, or the fully qualified annotation.
- **A test that needs another profile keeps its annotation**, including one that names `test` beside
  another profile; it is not redundant and the guard does not report it.
- **`TestProfileConventionTest`** in `backend`, `frontend` (unit and E2E sources) and `ingest` scans
  the module's test sources with `test-support`'s `TestProfileScan` and fails on a redundant
  annotation; a selection floor fails it when it stops seeing the sources.

Measured on the full suites with the context-cache statistics
(`logging.level.org.springframework.test.context.cache=DEBUG`), before and after removing the 237
redundant annotations (195 backend, 42 frontend), on a warm workstation, one run each. "Distinct" is
the number of contexts with the cache limit raised to 400; "loads" counts the boots under the default
limit of 32, evictions included:

| Module | Distinct before → after | Loads before → after | `test` wall time before → after |
| --- | --- | --- | --- |
| backend | 48 → 46 | 49 → 47 | 409 s → 330 s |
| frontend | 25 → 21 | 25 → 21 | 126 s → 99 s |
| ingest | 13 → 13 (had none) | 13 → 13 | — |

The backend gain is small because its remaining contexts differ by their `@MockitoBean` sets and
properties, not by the profile; sharing them is REQ-OPS-041.

**Acceptance**

- [x] No `@ActiveProfiles("test")` remains in any test or E2E source.
- [x] `TestProfileScanTest` reports every redundant spelling and none that names another profile.
- [x] A planted `@org.springframework.test.context.ActiveProfiles("test")` in an ingest test failed
  `TestProfileConventionTest` with its file and line.
- [x] The full backend, frontend and ingest suites are green after the removal.

**Enforced by:** `*/…/architecture/TestProfileConventionTest` ·
`test-support/…/profile/TestProfileScan` · `build-logic` (`basetool.java-conventions`,
`systemProperty("spring.profiles.active", "test")`)

### REQ-OPS-040 — The provider JAR is checked against the Keycloak that loads it

`keycloak-spi` compiles against Keycloak's private SPIs at the catalog's `keycloak` version
(`gradle/libs.versions.toml`) and is loaded by the Keycloak distribution that
`docker/keycloak-server/Dockerfile` pins as `quay.io/keycloak/keycloak:<tag>@sha256:…` and builds
into the project's `basetool-keycloak` image (REQ-OPS-070), which `docker-compose.yml` and
`quadlet/systemd/keycloak.container` run. Nothing else ties the two, and a provider that compiles
but is not registered fails only at login, so both are checked at build time.

- **One Keycloak line.** `scripts/check-keycloak-version.py` fails when the distribution's tag
  differs from the catalog version in major and minor (the repository pins a minor tag, `26.8`) or,
  for a tag pinned to a patch, in any part; when a tag is neither form; when the Dockerfile's pin
  disappears or a second pin names another digest; and when the compose file or the unit runs
  anything but the project's `basetool-keycloak` image. Documentation, CHANGELOGs, shell
  self-tests and the licence notice list `frontend/oss-bundled-components.json` are not pins; that
  list names the image by its tag, and `OssBundledComponentsTest` holds the tag to the
  Dockerfile's `FROM` (REQ-UI-021). A Dependabot bump of the distribution to another minor therefore
  stays red until the catalog moves with it and the SPI is rebuilt and re-tested against it; a digest
  bump within the minor passes.
- **Every registration loads.** `ServiceRegistrationsTest` reads the seven files under
  `keycloak-spi/src/main/resources/META-INF/services/` and fails when a file is missing or
  unexpected, an entry does not resolve, does not implement the SPI interface it is registered for,
  cannot be instantiated through its public no-arg constructor as the service loader does, or reports
  another provider id than the realm and the backend use (`discord`, `discord-user-attribute-mapper`,
  `discord-federated-identity-mapper`, `discord-guild-role-gate`, `krt-freemarker`,
  `basetool-exchange`, `basetool-notice`); it also asserts the `ServiceLoader` discovers each one.

**Acceptance**

- [x] `check-keycloak-version.py --selftest` breaks every rule once and passes on a clean fixture;
  the check passes on the repository and fails when the catalog moves to `26.9.0` alone.
- [x] `ServiceRegistrationsTest` passes on the module and its planted fixtures (missing class, wrong
  type, no public no-arg constructor, changed provider id, missing and unexpected registration) each
  yield exactly the expected problem; a services entry left on a moved class's old name fails it.

**Enforced by:** `scripts/check-keycloak-version.py` · `repo-lint.yml` (`keycloak-version`) ·
`keycloak-spi` `ServiceRegistrationsTest` · **Reference:** `docs/dependency-pins.md` (`keycloak`) ·
**Related:** REQ-OPS-035 (the Dependabot compose follow-up), REQ-SEC-016 (the membership gate the
authenticator registration carries), REQ-XCH-005, REQ-XCH-008

### REQ-OPS-041 — Test classes share their application contexts, and a budget keeps it so

Spring's test-context cache keys a context by its merged configuration: the configuration classes,
the inlined properties, the profiles and the context customizers — among them every `@MockitoBean`
and `@MockitoSpyBean`. A mock declared on a field is keyed by its bean type **and its field name**,
so the same mock under two field names, a redundant mock, or a property one class sets and another
does not each boot a further full context (BLD-PERF-03, plan §7.2 step 0.6).

- **A test reuses an existing context configuration** instead of opening a new one: a plain
  `@SpringBootTest`, or `@LeafServiceMockTest` in the backend, which boots the application with one
  agreed set of mocked leaf services that a test obtains with `@Autowired`. A mock that the test
  never stubs, verifies or needs is not declared; the same bean is mocked under the same field name
  everywhere.
- **Security beans stay real in a shared context.** A bean joins `@LeafServiceMockTest`'s set only if
  no security bean reaches it — no `SecurityFilterChain`, servlet filter, `JwtDecoder`, converter,
  argument resolver, interceptor, MVC configurer, `PermissionEvaluator`, and no bean a
  `@PreAuthorize` / `@PostAuthorize` / `@PreFilter` / `@PostFilter` expression names, directly or
  through the beans it depends on. A test that must mock a security bean keeps its own context.
- **The backend test profile names the ingest gateway client** (`app.security.ingest-gateway.
  client-ids: test-ingest-gateway` in `application-test.yml`) instead of repeating it on each test
  class. Only a token whose `azp` is that value is affected, and only the tests that act as the
  gateway use it.
- **Each application holds a budget of distinct contexts**, computed without starting any of them:
  `TestContextBudgetTest` builds the `MergedContextConfiguration` Spring's own bootstrapper builds for
  every Spring test class (`test-support`'s `TestContextKeys`), groups them, and fails above the
  budget with the full grouping. Budgets: backend 36, frontend 22, ingest 15 (raised from 34, 19 and 13
  when the Phase 0 merge chain brought in `CachedCatalogueEntityInvariantTest` and
  `RetiredOperationChainTest`, whose planted configuration classes are contexts of their own, the exchange freeze's ingest golden and route tests, and
  the frontend's backend-origin tests, which point the clients at a local server they start
  (`WebClientBackendSeamTest`, `WebClientHttp2NegotiationTest`); two other new backend tests share
  the default context; the frontend went from 21 to 22 on 2026-10-11 with `PageChromeSnapshotTest`
  (REQ-FE-033), whose planted template resolver and render controller are a context of their own).
  A selection floor fails
  the test when it stops seeing the test classes. A budget is raised only with a reason in the PR.
- **`LeafServiceMockSecurityTest`** runs inside the `@LeafServiceMockTest` context and fails when a
  security root reaches one of its mocks, naming the dependency chain.

Measured on the full backend suite, same workstation, two runs each, with the context-cache
statistics (`LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_TEST_CONTEXT_CACHE=DEBUG`); "loads" is the cache's
miss count under the default limit of 32:

| Backend | Distinct contexts | Loads | `:backend:test` wall time |
| --- | --- | --- | --- |
| before (REQ-OPS-039) | 46 | 47 | 287 s, 281 s |
| after | 34 | 34 | 253 s, 250 s |

Each context now boots exactly once; in the suite's class order no evicted context is needed again.

The backend reached 34 by dropping 80 unused `JwtDecoder` mocks (the auto-configured decoder is lazy
and `jwt()` never calls it) and one unused `OrgUnitMembershipService` mock, moving the ingest
gateway client id into the test profile, and moving eight classes onto `@LeafServiceMockTest`. The
frontend reached 19 by giving two mocks the field name the other classes use. Of the 32 other
backend contexts, 16 pin a property or configuration under test (rate limiting, CSRF, management
port, scrape credentials, tracing, query timeout, the exchange mirror, stolen-stock marking, change
retention, a statement inspector, a test-only controller), 14 mock a bean that a security bean
reaches (`OwnerScopeService`, `MissionAccessPolicy`, `UserService`, `KeycloakService`, the role
and squadron repositories, …) and 2 spy on exchange beans for their own scenario. Sharing the
security-mock ones would put a mock under security, so the backend stays two above the cache limit
of 32.

**Acceptance**

- [x] `TestContextKeysTest` shows that the same mock fields share a key, while another mock set,
  another field name for the same mock, or an inlined property each split it.
- [x] A planted `@SpringBootTest` class with a `@MockitoBean JwtDecoder` failed the backend
  `TestContextBudgetTest` (35 > 34) with the grouping.
- [x] `UserService` planted into `@LeafServiceMockTest`'s set failed `LeafServiceMockSecurityTest`
  with `userService <- missionAccessPolicy`; `BeanReachTest` covers the walk.
- [x] The full backend, frontend and ingest suites are green.

**Enforced by:** `*/…/architecture/TestContextBudgetTest` ·
`test-support/…/context/TestContextKeys` · `backend/…/testcontext/LeafServiceMockTest` ·
`backend/…/testcontext/LeafServiceMockSecurityTest` · **Related:** REQ-OPS-039

### REQ-OPS-042 — The edge's API admission ships as generated config, and the nightly probe checks the same table *(superseded)*

> **Superseded 2026-10-17 (ADR-0268, #2672).** The vhost this requirement delivered no longer
> exists, so neither does its admission. Removed with it: `docker/edge/conf.d/50-api.conf.template`,
> `include/api-admission.conf`, `include/api-allowlist.conf`, the generator `EdgeAdmission` and the
> `:backend:generateEdgeAdmission` task, `EdgeAdmissionTest`, `EdgeAdmissionNginxTest`,
> `EdgeProbeBackendStatusTest`, and the generated probe table in `edge-deny-probe.yml` (639 of its
> 707 lines). The workflow keeps its Keycloak `/admin`, `/actuator` and members-only steps and gains
> three that assert the backend is *not* reachable (REQ-OBS-012). `check-edge-nginx.sh` still
> renders and starts the whole edge in its four shapes; it derives the host variables from the
> templates, so dropping the vhost dropped `EDGE_HOST_API` from it without an edit.
>
> **What the requirement got right outlives it.** "One writer, and the nightly probe asserts the
> generated table from outside" is why the admission map and its probe never drifted apart in the
> two months the vhost existed. The shape to copy, should a generated edge artifact ever return,
> is the pairing — a generator that owns the file and an external probe that reads the deployed
> result — not the map itself.
>
> The text below is the record.

The API vhost's admission (REQ-API-021) is configuration in `docker/edge/`, and it is delivered the
way every edge change is: it rides the config bundle of the release that carries the matching
backend, and `deploy.sh`'s `reconcile_edge` recreates the edge once the on-disk `docker/edge`
differs from the last applied snapshot. A change to the frozen set, the declared-break ledger or the
retired list therefore reaches the public vhost in the same promotion as the API it describes, after
the apps are recreated (the brief all-vhost outage of an edge recreate included).

- **One writer.** `docker/edge/include/api-admission.conf`, `docker/edge/include/api-allowlist.conf`
  and the API vhost table of `.github/workflows/edge-deny-probe.yml` (the rows between
  `done <<'PROBES'` and `PROBES`) are written only by `./gradlew :backend:generateEdgeAdmission`, and
  `EdgeAdmissionTest` fails a pull request whose committed copies differ. A hand edit is a red build,
  not a review question.
- **The nightly probe asserts the generated table from outside.** One row per admitted operation —
  `200` for the two anonymous reads, `401` for every frozen operation, `410` for a retired one — one
  refused verb per admitted path, and a reviewed list of near-misses (`/me/layout`, `/terms/admin`,
  the exchange, `HEAD` on the anonymous reads, the web-only admin trees), each `404`. About 480 rows;
  the job allows 15 minutes. `HEAD` rows are sent with `curl -I`, which does not wait for a body.
- **The table runs from `main` against production.** Between the merge of an admission change and
  its promotion, the probe expects what `main` admits while the edge still serves the previous
  release, so the rows that differ fail for those nights. That is the probe reporting a pending
  deploy, not drift; it clears with the promotion.
- **The whole edge is validated with it.** `scripts/check-edge-nginx.sh` renders every vhost through
  `render-and-run.sh` — the map included at `http` level — and starts nginx without a warning, and
  `EdgeAdmissionNginxTest` drives the committed files through the edge's pinned image.

**Acceptance**

- [x] The generated files and the probe table are committed and equal the generator's output
  (`EdgeAdmissionTest`).
- [x] The edge renders and starts with the map in all four shapes (`check-edge-nginx.sh`).
- [x] The probe table's admitted rows answer as stated at the backend (`EdgeProbeBackendStatusTest`)
  and pass or stop at the edge as stated (`EdgeAdmissionNginxTest.theProbeRowsAgreeWithTheEdge`).

**Enforced by:** `EdgeAdmissionTest`, `EdgeAdmissionNginxTest`, `EdgeProbeBackendStatusTest` ·
`scripts/check-edge-nginx.sh` (`repo-lint.yml`) · `edge-deny-probe.yml` · `scripts/deploy.sh`
(`reconcile_edge`) · **Runbook:** `docs/deployment.md` → *The edge* · **Related:** REQ-API-021,
REQ-SEC-037, ADR-0135, ADR-0162

### REQ-OPS-043 — Only final Java features: no preview flag, no incubator module, no module import

ADR-0223 decision 1: the build, the tests, the images and every launch configuration use final Java
features only. No tracked file outside Markdown and the audit archive names `--enable-preview` or a
`jdk.incubator` module, and no Java source in any source set carries an `import module` declaration
(Checkstyle's `AvoidModuleImport` covers `main` only).

**Acceptance**

- [x] `scripts/check-final-java-only.py` reports a planted preview flag in a build script, an
  incubator module in a Dockerfile and a module import in a test source, and passes the clean files
  beside them (its `--selftest`).
- [x] The check scans at least 5,000 tracked files and 3,800 Java files, so a scan that loses its
  selection fails instead of passing.

**Enforced by:** `scripts/check-final-java-only.py` (`repo-lint.yml`, `final-java-only`) ·
**Related:** ADR-0223, REQ-OPS-038

### REQ-OPS-044 — Pull requests merge through a merge queue, and every required check reports in it

`main` is advanced only through a GitHub merge queue (a `merge_queue` rule in the `main` ruleset:
merge commit, one pull request per group). The strict up-to-date policy is off; the queue builds `main`
plus the pull request before the merge instead.

- **Every required status check runs on the merge group.** Each required context is the name of a
  job in a workflow that triggers on `merge_group`; there are no shim jobs. DCO and gitleaks run there
  too, as steps of `Commit & repo gates` over the group's `base_sha..head_sha` (ADR-0315). A required
  context nothing reports on a merge group wedges the queue and is a defect.
- **CodeQL runs for real in every merge group, and uploads nothing.** `codeql.yml` triggers on
  `merge_group`, runs `Analyze (java-kotlin)` and `Analyze (actions, python, js)` (ADR-0313) and calls
  `analyze` with `upload: never` and `upload-database: false`, so no SARIF upload races the queue's
  deletion of the temporary branch. The group's verdict is that the analysis completes on the
  combined tree; findings are judged on the pull request head and on `main`.
- **A merge group reads its base from `github.event.merge_group`**, never from `github.base_ref` or
  `github.event.pull_request`, which are empty there.
- **No merge group starts the E2E suite.** `e2e.yml` has no `merge_group` trigger.
- **One pull request per group**, so the push to `main` carries the single merge commit the release and
  image workflows inspect.
- **The repository stays public**; the queue exists only for public repositories of an
  organization. The emergency path when `gh pr merge --admin` does not merge past the queue is the
  owner editing the ruleset, never an agent.

**Acceptance**

- [ ] Every context in the `main` ruleset's `required_status_checks` is the `name:` of a job in a
  workflow that triggers on `merge_group`.
- [ ] A queued docs-only pull request reaches `main` with all 8 contexts reported on its
  `gh-readonly-queue/main/...` ref and a GitHub-verified merge commit.
- [ ] A merge group's `Analyze (java-kotlin)` and `Analyze (actions, python, js)` pass without
  creating a code scanning analysis on the `gh-readonly-queue/...` ref.
- [ ] A merge group whose pull request carries a commit without a matching sign-off fails
  `Commit & repo gates`.
- [ ] After a queued merge, `gh pr view <n> --json mergeCommit` equals the new `main` tip.
- [ ] Two queued pull requests that each add the same Flyway version fail the second group, not
  `main`.

**Enforced by:** the ruleset `main`, `.github/workflows/codeql.yml` (matrix and `upload`), the
`merge_group` triggers of `ci.yml`, `repo-lint.yml` and `commit-gates.yml` · **Decision:**
[ADR-0246](../adr/0246-pull-requests-merge-through-a-merge-queue-not-the-strict-up-to-date-policy.md),
[ADR-0313](../adr/0313-codeql-analyses-the-buildless-languages-in-one-job.md),
[ADR-0315](../adr/0315-the-small-required-gates-run-as-one-job-and-for-real-in-the-merge-group.md) ·
**Related:** REQ-OPS-027

### REQ-OPS-045 — The host scripts that apply a release are the ones it was built with, and a drift is visible

The operational scripts reach a host only through the Ansible role, never the config bundle
(REQ-OPS-001, ADR-0188). A host can therefore run older scripts than the release it applies, and
until 2026-10-10 nothing said so: v1.14.0 was applied by a `deploy.sh` that still started the edge
after the apps, and the promotion failed.

- **The release carries the hashes.** `scripts/host-scripts.list` names every file the role installs
  under `/opt/basetool/scripts`. The config image ships `/config/host-scripts.sha256`
  (`<sha256>  <path>` per file, `sha256sum -c` format), generated from the commit by
  `scripts/host-scripts-manifest.sh generate` in the `build-config` job, and the job fails when the
  file is missing or empty. A repo self-test keeps the list equal to what the role installs.
- **A file the role stops installing is removed by it.** When a file leaves the list, the role's
  `scripts` tag deletes it from `/opt/basetool/scripts` (`state: absent`, in the same task file as the
  install), so after that run no retired file shows up as a leftover in the comparison below.
- **The host compares on every tick.** `deploy.sh` keeps the deployed release's manifest as
  `/opt/basetool/host-scripts.sha256` (delivered and rolled back with the config tree) and hashes the
  listed files in its own directory against it on every tick that stages no bundle (a staging tick
  compares the incoming manifest instead). It logs one
  `host scripts:` line per differing or missing file and writes `host-scripts.prom`:
  `basetool_host_scripts_drift{file,kind}` (`differs` | `missing`, one series per drifting file, none
  when in sync) and `basetool_host_scripts_check_timestamp_seconds`. A release without a manifest, or a
  malformed one, is logged and the file is removed; it is never a failure.
- **Alerts.** `HostScriptDrift` (warning, 1 h) names the file and its kind; `HostScriptsCheckStale`
  (warning, 12 h or absent) says no tick has compared. A host whose `deploy.sh` predates the check
  writes nothing, so its absent metric is the alert.
- **The host refuses what its apply path cannot apply.** On a config-changing tick, after the bundle is
  staged and before anything on the host changes, `deploy.sh` compares the incoming manifest. When
  `deploy.sh`, `lib/common.sh`, `lib/container-runtime.sh` or `render-env-d.py` differ or are missing it
  exits 1 with a `HOST SCRIPTS:` FATAL that names them and the role command, stamps a failed deploy, and
  records no backoff and no marker, so the first tick after the role run applies the release. Other
  stale scripts only warn. `--force` and `BASETOOL_REQUIRE_CURRENT_SCRIPTS=false` bypass it, loudly.
- **The comparison before a promotion is mandatory** (`docs/deployment.md` → *Before a promotion: the
  host scripts*): every file under `/opt/basetool/scripts` against the tag, byte-exact, and every
  installed companion of `scripts/host-companions.json` through the host's
  `host_companions.py --inspect` (ordering drop-ins normalized as below), and a mismatch blocks the
  promotion until `--tags deploy,scripts` has been run from that tag. For differing collectors,
  also run the applicable `--tags observability` or `--tags updates` and repeat the comparison.
  The summary names both collector tags when it shows the role commands. Production writes
  require the owner's approval.
- **The stable promotion stops on a change.** Before the approval, `promote.yml`'s `host-scripts` job
  reads `/config/host-scripts.sha256` from `basetool-config:stable` and from the promoted version and
  runs `scripts/host-scripts-manifest.sh compare`, which prints one `changed|added|removed <path>` line
  per path and exits 0 (nothing changed or added), 1 (the role must run) or 2 (a manifest is missing,
  empty or malformed). On 1 or 2 the job names the files and the role commands for production and
  testing in the run summary and fails, unless the run was dispatched with
  `host_scripts_installed: true`, the operator's confirmation that the role ran from the version's tag
  on both hosts. With confirmation the job warns and the approval record repeats the scope. A path
  that only leaves the release is named and does not stop it. `promote-testing.yml` does not compare
  (ADR-0418).
- **Inactive testing host for 1.31.0 only** (ADR-0522). The separate
  `testing_inactive_1_31_0` confirmation defaults to false. Before resolving images, reject it
  unless the exact version is `1.31.0` and `host_scripts_installed` is true. With both confirmations
  the operator attests that the role ran from the tag on production, its scripts and companions
  match, and the deployment record contains evidence that testing is inactive. The job summary
  and approval record state production only and the testing exclusion. List role commands for
  production only in this case. The comparison and all other gates still run. The owner still
  checks the signed publication evidence under REQ-OPS-088. The testing tags
  can still advance. Prevent both automatic and manual deployment there until its scripts, key,
  backup and storage-place check are ready.
- **One production comparison for 1.31.1** ([ADR-0530](../adr/0530-release-1-31-1-checks.md)).
  Only on the upgrade from 1.31.0, with documented shutdown and manual and automatic deployment
  blocked on testing even after reboot, compare production alone. Require identical complete
  script and companion manifests for stable and the target, and a full production match.
  Leave both host confirmations false. Any difference, including a removal, or missing evidence
  stops this path. Keep testing blocked until the prerequisites above are met.
- **Bootstrap.** A host whose `deploy.sh` lacks this check cannot guard itself; its first install comes
  through the role, and the mandatory step is the protection until then (ADR-0247).

**Acceptance**

- [x] `deploy.test.sh`: a tick at target reports a match, warns and exports a differing and a missing
  file, and logs and clears the metric for a release without a manifest or with a malformed one.
- [x] `deploy.test.sh`: a stale apply-path script refuses the release before any change, records no
  backoff, and the next tick applies it once fixed; `--force` and the break-glass apply; a stale
  non-apply script warns and applies; the manifest is applied with the config tree and put back by a
  rollback.
- [x] `host-scripts-manifest.test.sh`: the list equals what the role installs, the apply path is a
  subset of it and covers what `deploy.sh` sources, every file the role removes is neither listed nor
  under `scripts/` (and `redis-users.acl.tmpl` is among them), `generate` is byte-exact from a revision and
  `sha256sum -c` accepts it, the config image and the release workflow ship it.
- [x] `monitoring/prometheus/tests/host_scripts_drift_test.yml` covers both alerts, including the absent
  metric.
- [x] `host-scripts-manifest.test.sh` checks the list against the role in both directions: every file
  the role writes under `scripts/` is listed, and the number of destinations it reads equals the
  list's length, so a parser that matches nothing fails.
- [x] `host-scripts-manifest.test.sh`: `compare` exits 0 for identical manifests, for ones that differ
  only in carriage returns and for a removed path, 1 for a changed script, a changed companion and an
  added path, and 2 for a malformed, unsafe, empty or missing manifest; it names every path once,
  sorted, and reads what `generate` writes. `promote.yml` runs it on both config images and its
  approval needs the `host-scripts` job.
- [x] `host-scripts-manifest.test.sh` exercises the default two-host confirmation, the exact
  1.31.0 exception, rejection of other tags and missing production confirmation, and the
  scope recorded in the summary and approval.

**Enforced by:** `scripts/deploy.sh` (`check_host_scripts_applied`, `assert_host_scripts_current_or_die`) ·
`scripts/host-scripts-manifest.sh` · `scripts/host-scripts.list` · `docker/config/Dockerfile` ·
`.github/workflows/release-images.yml` · `.github/workflows/promote.yml` (`host-scripts`) ·
`monitoring/prometheus/alerts/ops-automation.yml` ·
`scripts/deploy.test.sh`, `scripts/host-scripts-manifest.test.sh`, `scripts/test_promotion_hosts.py` · **Decision:**
[ADR-0247](../adr/0247-a-release-carries-the-hashes-of-the-host-scripts-and-the-host-checks-them.md),
[ADR-0418](../adr/0418-the-stable-promotion-stops-on-changed-host-scripts-until-confirmed.md),
[ADR-0522](../adr/0522-inactive-testing-host-for-1-31-0.md) ·
**Runbook:** `docs/deployment.md` → *Before a promotion: the host scripts* · **Related:** REQ-OPS-001,
REQ-OPS-007, REQ-OPS-036, REQ-OBS-014

**Installed operational companions participate in the same drift result.**
`scripts/host-companions.json` owns the source, installed path, mode and kind for the operational
units/timers, sandbox and ordering drop-ins, logrotate files and lock-file tmpfiles rule. The role's
static installation loops consume that inventory, and the release manifest appends their hashes
under `host/etc/...`. Comparison reads the installed paths; it writes no host configuration.
The generated ordering drop-in is compared after removing non-semantic comments and normalizing
only the detected service user's uid. A different numeric uid remains literal and reports drift.
Other contents remain byte-exact. Existing drift metrics and alerts
cover missing and changed companions; no automatic reconciliation is introduced.

The deploy orchestrator retains state transitions and rollback order. Configuration/runtime apply,
release verification, drift comparison and monitoring functions have focused owners under
`scripts/lib/deploy-*.sh`, all installed, hashed and included in the apply-path gate. The shared
literal environment parser is also part of that gate (ADR-0364).

### REQ-OPS-046 — The shared build conventions are precompiled plugins of an included build

Every build convention the modules share lives in `build-logic/`, an included build
(`pluginManagement { includeBuild("build-logic") }`), as precompiled script plugins applied by id
from the module scripts. The root `build.gradle.kts` carries no `subprojects {}` or `allprojects {}`
configuration of the modules (its `allprojects {}` sets the group and version only), so Gradle's
isolated projects have nothing to reject and a module added later inherits no default (ADR-0248).

- **One plugin per concern**, each applying what it needs: `basetool.java-conventions` (toolchain 27,
  Lombok and JetBrains annotations on `compileOnly`/`annotationProcessor` of `main` and `test`,
  `mockitoAgent`, the SEC-17 jar guard, the `Test` and `JavaCompile` conventions, the `basetool { }`
  extension), `basetool.checkstyle-conventions`, `basetool.spotless-conventions`,
  `basetool.coverage-conventions` (JaCoCo), `basetool.spotbugs-conventions` (with FindSecBugs),
  `basetool.quality-conventions` (those four), `basetool.test-parts-conventions` (a test suite split into
  parts), `basetool.mutation-conventions` (PIT),
  `basetool.sbom-conventions`, `basetool.licensee-conventions`, `basetool.supply-chain-conventions`
  (those two), `basetool.dependency-management-conventions`, `basetool.spring-library-conventions`,
  `basetool.spring-app-conventions`, `basetool.errorprone-conventions` (Error Prone with NullAway),
  `basetool.javadoc-conventions` and, on the root project only, `basetool.repository-format-conventions`
  (Spotless for the non-Java files).
- **A module states what it is** by the plugins in its `plugins {}` block; nothing is applied to it
  from outside. The aggregates exist so that the full set cannot be applied by halves.
- **Typed settings.** What differs per module is declared by the module: in
  `build-settings.properties` (REQ-OPS-037) and in the `basetool { }` extension
  (`javaRelease`, `nullAwayPackages`). The licence policy (`OssLicensePolicy`) is a class of the
  included build; no module reads another project's `extra`.
- **The version catalog is imported** by `build-logic/settings.gradle.kts` from
  `gradle/libs.versions.toml`; the plugin versions are the catalog's `[plugins]` entries, put on the
  included build's classpath through their markers, and the security floors for their transitive
  jars (`plexus-utils`, `commons-lang3`, Jackson) are constraints there.
- **Dependency verification covers the included build** with the one root
  `gradle/verification-metadata.xml` (REQ-OPS-034); the image builds copy `build-logic/`, which makes
  it a shared image input, and `build-logic/**` is a path filter of the vulnerability-scan and
  sandbox-image workflows.
- **The plugin classpath resolves from the portal with Maven Central behind it.** Both settings
  files declare `gradlePluginPortal()` and then `mavenCentral()` in `pluginManagement { repositories
  { … } }`, behind the mirror of the next item, which
  is what seeds every project's `buildscript.repositories` in both builds — the repositories of
  `dependencyResolutionManagement` do not apply to that classpath, so without the declaration the
  default leaves the Gradle Plugin Portal as the only source. The portal answers the plugin markers
  Gradle publishes itself and redirects every other artifact to Maven Central, so a portal outage
  took the whole build down for artifacts Central was serving all along: the Kotlin jars the
  `kotlin-dsl` plugin puts on `build-logic`'s classpath failed to resolve on main on 2026-10-17.
  Central is a fallback, not a second source of truth — the portal stays first and every artifact
  still matches its committed checksum (REQ-OPS-034), the same bytes either way
  ([ADR-0275](../adr/0275-the-plugin-classpath-resolves-from-the-portal-with-maven-central-behind-it.md)).
- **Maven Central is read through Google's mirror first.** Every repository block of both settings
  files — `pluginManagement` and `dependencyResolutionManagement` in `settings.gradle.kts` and in
  `build-logic/settings.gradle.kts`, four declarations — names
  `maven("https://maven-central.storage-download.googleapis.com/maven2/")` (`Maven Central mirror
  (Google)`) first, with
  `content { excludeModuleByRegex(".*", "(?!app\\.cash\\.licensee\\.gradle\\.plugin$).*\\.gradle\\.plugin") }`,
  and the order of the previous item behind it. A build added later with its own settings file
  declares the same. Central limits consumption per source IP and answers shared CI egress addresses
  with `429` blocks of about half an hour, which Gradle's three attempts within seconds cannot
  outlast, and a repository Gradle disables fails the resolution instead of falling through. The
  mirror answers no plugin marker the portal hosts, because the portal's generated markers are the
  bytes the checksums pin and Central's copies differ. It does answer a marker only Central
  publishes, which the portal would only redirect to Central: today the licensee marker
  ([ADR-0436](../adr/0436-a-plugin-marker-only-maven-central-holds-is-read-through-the-mirror.md)).
  The mirror is a cache, not a source of truth: every artifact still
  matches its committed checksum (REQ-OPS-034), an artifact it does not hold yet is a `404` that the
  next repository resolves, and Gradle's internal retry properties stay at their defaults
  ([ADR-0401](../adr/0401-maven-central-is-read-through-googles-mirror-first.md)).
- **No behaviour change by the move.** The task graph (`build -m`, `tasks --all`), every task's
  type, dependencies and inputs, the compiler arguments including Error Prone's, the test JVM
  arguments, the resolved classpaths and the SBOM component lists are identical before and after.

**Acceptance**

- [x] A dump of every project's tasks, configurations, compiler arguments, test arguments and tool
  settings (an init script, not committed) differs before and after only by the `basetool`
  extension and the removed `ossLicense*` extras of the root.
- [x] `./gradlew help --configuration-cache` and `./gradlew build -m --configuration-cache` reuse
  their entry on the second run.
- [x] A cold Gradle user home resolves the whole build under the strict verification metadata.
- [x] An `assemble` from a cold Gradle user home downloads every library artifact from the Maven
  Central mirror and every plugin marker the portal hosts from the portal, and nothing from
  `repo.maven.apache.org`, under the strict verification metadata.
- [x] A `help` from a cold Gradle user home downloads the licensee marker from the Maven Central
  mirror, every other plugin marker from the portal and nothing from `repo.maven.apache.org`, under
  the strict verification metadata.
- [x] `check_sbom_coverage.py` finds the SBOM convention and each module's application of it.

**Enforced by:** `build-logic/` · `settings.gradle.kts` · `.github/scripts/check_sbom_coverage.py`
(`sbom-coverage`) · `.github/scripts/image_reuse_plan.py` (`--selftest`) · **Decision:**
[ADR-0248](../adr/0248-the-shared-build-conventions-are-precompiled-plugins-of-an-included-build.md),
[ADR-0275](../adr/0275-the-plugin-classpath-resolves-from-the-portal-with-maven-central-behind-it.md),
[ADR-0401](../adr/0401-maven-central-is-read-through-googles-mirror-first.md) ·
**Related:** REQ-OPS-034, REQ-OPS-037, REQ-OPS-038

Node script tests register through `registerNodeScriptTest` in `build-logic`, retaining their task
names, setup dependencies, script inputs, precise extra files/directories, nonzero-exit failures and
always-run verification behavior. The included build resolves the Node plugin marker using the
catalog; the frontend applies that already-versioned plugin by id. Configuration-cache reuse and
the affected task graph are checked through the wrapper.

The three application dev images watch `technical-support/` and `tls-support/` in the local Compose
build setup, so changes to their main sources or module build metadata rebuild every image that
carries the libraries.

Operational subprocesses have explicit configurable budgets (`Kcadm.timeout`, default 60 seconds;
GraphQL commit request, default 60 seconds; sandbox HTTP calls, default 120 seconds). A kcadm timeout
kills/waits for the local child; an uncertain write is not retried automatically and names the need
to read server state first. The commit helper similarly requires checking the branch head before a
retry. No diagnostic includes a credential or response payload. Script HTTP reads use a connection/I/O
wait of at most five seconds and check their total deadline after each transport chunk, so an
in-flight chunk may add at most one such I/O wait to the total budget; a slow trickle cannot keep
the operation alive indefinitely.

### REQ-OPS-047 — A library module of an application is named `<app>-<name>`, and the build reads the name

A module that is compiled into an application's boot JAR and ships in its image, without being an
application, is named `<app>-<name>` for `<app>` in `backend`, `frontend`, `ingest` (none exists: `backend-exchange` and `backend-bank` were planned and are not implemented, by decision of the owner on 2026-10-12, plan §5.8). The build and its scripts act on that name, so a library module needs no change to a convention or a script (ADR-0249).

- **Repository paths come from the settings directory.** A module script names a file or directory of
  the repository with `layout.settingsDirectory.file|dir(…)`; none names `rootProject`.
  `scripts/check-gradle-input-paths.py` fails any tracked `*.gradle.kts` other than the root script
  and the settings files that does. The frontend's DTO-mirror input covers `backend/src/main/java`
  and the same path of every `backend-*` directory (`backendModuleDirectories()` in `build-logic`),
  and `DtoMirrorConsistencyTest` looks for a record's twin in all of them.
- **Image reuse.** In `image_reuse_plan.py`, a Dockerfile `COPY` source `<app>-<name>/src/main[/…]` is
  an own input of `<app>`, so a change there rebuilds that application's image only; the module's
  build script and settings stay shared inputs, like every module's.
- **SBOM.** In `check_sbom_coverage.py`, a module `<app>-<name>` is shipped inside `<app>` without an
  entry in `SHIPPED_INSIDE`: it publishes no SBOM and `<app>` must declare it as
  `implementation(project(":<app>-<name>"))`. Both scripts have a self-test run by `repo-lint.yml`.
- **JaCoCo.** `basetool.coverage-conventions` takes the application's project dependencies named
  `<app>-*` from its `implementation` configuration and adds their classes, execution data and source
  directories to `jacocoTestReport` and `jacocoTestCoverageVerification` of the application, so its
  floors cover the code it ships and the libraries' own tests count toward them. An application with
  no such dependency is measured exactly as before.
- **No behaviour change by the move.** The task graph, every task's dependencies, the file inputs of
  the `Test` tasks, the JaCoCo class, execution-data and source sets, and the arguments of
  `generateEdgeAdmission`, `openApiGenerate` and `generateApiTypes` are identical before and after.

**Acceptance**

- [x] A dump of every project's tasks, dependencies, `Test` file inputs, JaCoCo sets and the listed task
  arguments (an init script, not committed) is byte-identical on the parent commit and on the change.
- [x] With a throwaway `backend-probe` module (not committed) depended on by the backend, the backend's
  `jacocoTestReport` lists the probe's classes, its execution data and its sources, and depends on the
  probe's compile and `test` tasks.
- [x] `check-gradle-input-paths.py --selftest` reports a `rootProject` use in a module script and in a
  convention script and allows it in the root script and the settings files.
- [x] `image_reuse_plan.py --selftest`: a `backend-exchange/src/main` change rebuilds the backend only,
  its build script rebuilds all three. `check_sbom_coverage.py --selftest`: `backend-exchange` and
  `backend-bank` classify as shipped inside `backend`.
- [x] `./gradlew help --configuration-cache` and `./gradlew build -m --configuration-cache` reuse their
  entry on the second run.

**Enforced by:** `scripts/check-gradle-input-paths.py` (`gradle-input-paths`) ·
`.github/scripts/image_reuse_plan.py` (`--selftest`) · `.github/scripts/check_sbom_coverage.py`
(`sbom-coverage`, `--selftest`) · `build-logic` (`basetool.coverage-conventions`,
`RepositoryLayout.kt`) · `frontend/…/DtoMirrorConsistencyTest` · **Decision:**
[ADR-0249](../adr/0249-an-applications-library-modules-are-named-app-name-and-the-build-reads-the-name.md) ·
**Related:** REQ-OPS-021, REQ-OPS-025, REQ-OPS-038, REQ-OPS-046

### REQ-OPS-048 — Java files and methods may not grow past their current length

The production Java sources of every module (`checkstyleMain`) are capped in size, and the caps only
go down (ADR-0267).

- **Global ceilings.** A file has at most 1,000 lines (`FileLength`, id `fileLength`) and a method or
  constructor at most 150 (`MethodLength`, id `methodLength`), counted the way Checkstyle counts them.
- **Allow-list at the current size.** A file that exceeded a ceiling when the ratchet was introduced
  and still exceeds it has its own entry in `config/checkstyle/google_checks.xml` — a check instance
  with the id `fileLength<Class>` or `methodLength<Class>` and that file's maximum, confined to the
  file by a `SuppressionSingleFilter`, with the global check lifted from it by another. Removing an
  entry removes all three modules, so the global check applies to the file again.
- **Only down.** No entry is raised and no entry is added. A change that shrinks a listed file or
  method lowers its entry to the new size, or removes it once the file is under the global ceiling.
- **No exemption by annotation.** A size finding is fixed by splitting, not by `@SuppressWarnings` or a
  suppression comment.

**Acceptance**

- [x] `checkstyleMain` of `backend`, `frontend`, `ingest`, `logging-support` and `keycloak-spi` passes
  on `main` with every entry at its file's measured maximum.
- [x] A probe file of 1,011 lines with a 162-line method in `ingest` (not committed) fails
  `checkstyleMain` with a `fileLength` and a `methodLength` finding.
- [x] Lowering the `MissionWriteController` file entry and the `SecurityConfig` method entry by one
  line each fails `checkstyleMain` with `fileLengthMissionWriteController` and
  `methodLengthSecurityConfig`.

**Enforced by:** `config/checkstyle/google_checks.xml` (`checkstyleMain`, `maxWarnings = 0`) ·
**Decision:**
[ADR-0267](../adr/0267-a-size-ratchet-caps-java-files-and-methods-at-their-current-length.md) ·
**Related:** REQ-OPS-046

### REQ-OPS-049 — Every commit on `main` gets a CI verdict or an explicit skip

No push to `main` may have its CI run cancelled by a later push, and a run that is not worth finishing
says so instead of disappearing (ADR-0276).

- **The concurrency group is per commit for a push.** `ci.yml` groups on
  `ci-<workflow>-<github.sha>` for a `push` and on `ci-<workflow>-<github.ref>` for every other event,
  so one `main` merge can never evict another's pending run. Pull requests keep `cancel-in-progress`,
  which is theirs alone.
- **A superseded `main` push skips, green.** The `Superseded check` job runs on a `push` only
  (ADR-0310) and calls `scripts/ci-superseded.sh --check`; a push to `refs/heads/main` whose commit
  is a strict ancestor of `main`'s current tip skips `Build, Test & Lint`, and the run ends successful with a `::notice` and a
  job-summary line naming the tip. The tip's own run carries the verdict for a tree that contains the
  skipped commit.
- **The run of a `main` push builds on what the merge group already did** and is the one writer of the
  Gradle caches (REQ-OPS-074).
- **The decision fails open.** Anything but a confirmed `ahead` comparison builds — an unreadable tip,
  an unreadable comparison, a non-ancestor (force push), any event that is not a `main` push, and the
  gate job's own failure or cancellation. `Build, Test & Lint` is skipped only on an explicit
  `skip=true`, so no failure mode of the gate can leave a required context unreported and wedge the
  merge queue (REQ-OPS-044).
- **It detects, it does not prevent.** A breakage that only appears once two pull requests are
  combined is kept off `main` by the merge queue (REQ-OPS-044), not by this run; and nothing here
  announces a red `main` or stops a merge onto one.

**Acceptance**

- [x] `scripts/ci-superseded.test.sh` covers every decision branch plus three usage errors, sixteen
  cases: a superseded `main` push skips, the tip builds, and a pull request, a merge group, a
  `workflow_dispatch`, a push to another branch, an unreadable tip, a malformed tip, a `diverged`, a
  `behind`, an `identical` and an unreadable comparison all build. A comparison value that is not one
  of GitHub's four reaches the reason text as `unknown`, so an error body cannot leak into it. It runs
  in `repo-lint.yml`'s `Self-tests` job.
- [x] `ci.yml`'s concurrency group resolves to the commit for a `push` and to the ref for every other
  event, and `actionlint`, `zizmor` and `shellcheck` pass on the workflow and the script.
- [ ] A burst of `main` merges leaves every commit's run either with a verdict or with a
  "skipped — superseded" summary, and none `cancelled`.
- [ ] `Build, Test & Lint` still reports on every pull request and on every merge group, where the
  `Superseded check` job is skipped, and on a `main` push whose `Superseded check` job failed.

**Enforced by:** `.github/workflows/ci.yml` (`concurrency`, the `supersede` job) ·
`scripts/ci-superseded.sh` · `scripts/ci-superseded.test.sh` (`repo-lint.yml`, `Self-tests`) ·
**Decision:**
[ADR-0276](../adr/0276-every-main-push-gets-its-own-ci-run-and-a-superseded-one-skips.md),
[ADR-0310](../adr/0310-the-superseded-check-runs-only-on-a-main-push.md) ·
**Related:** REQ-OPS-044, REQ-OPS-074, ADR-0137

### REQ-OPS-050 — The testing system is seeded through its API and emptied by a database wipe

The testing system can be filled with the briefing's test data and emptied again, repeatably, and
neither tool can reach production (ADR-0279).

- **The seed goes through the API.** `scripts/seed-briefing.py seed` creates its Keycloak accounts
  through the Admin API and every Basetool row through `/api/v1`, signed in as the account the row
  belongs to, so permissions, audit and optimistic locking apply as for real users. It writes no SQL.
- **It signs in through a testing-only client.** `basetool-seed` (password grant, service account
  with `manage-users`, `query-users`, `view-users`, `view-realm`, and the `kc-admin-api` default
  scope that carries the Admin API audience Keycloak 26.8.2 enforces) is created only by
  `provision-keycloak-realm.py --seed-client`, which refuses a production origin before it reads the
  realm. The testing backend accepts it through `BASETOOL_BACKEND_ACCEPTED_CLIENT_IDS` in the testing
  `basetool.env` (REQ-SEC-024); the release default stays `basetool-frontend,basetool-ingest-gateway`.
  Its access tokens carry the hardcoded `amr: ["otp"]` (`amr-hardcoded-otp`, REQ-SEC-082) in place
  of the second factor its password grant cannot present, so `seed-admin` keeps its admin rights
  when the backend asks the token for one.
- **It assigns the roles in the Basetool.** Keycloak holds no Basetool role (ADR-0355): `seed-admin`
  earns Admin as a subject of `APP_BOOTSTRAP_ADMIN_SUBS` in the testing `basetool.env` (REQ-SEC-088),
  and the seed then assigns every other planned role through `PUT /api/v1/users/{id}/roles/{role}`
  as `seed-admin`, after the approvals that grant KRT Member. Without Admin the seed stops at the
  activation and names the setting with the account's id; the next run after the setting signs in
  again and goes on.
- **It refuses production.** `seed` and `purge` exit when `--keycloak-url` or `--api-url` names a
  production host, and the client secret is read only from `$SEED_CLIENT_SECRET`.
- **Its accounts are marked and synthetic.** Every seeded account carries an `@briefing.invalid`
  address and a synthetic name; `seed` refuses to take over an account outside that domain, and
  `purge` deletes exactly the accounts inside it.
- **The data is the briefing's:** an Organisationsleitung and two Bereiche, of which only the Profit
  Bereich parents the three Staffeln and the Spezialkommando with leads, so all four are eligible
  responsible units (REQ-ORDERS-050); five presenter accounts (`demo-mitglied`,
  `demo-logistiker`, `demo-offizier`, `demo-staffelleitung` — responsible holder of Alpha's account —
  and `demo-bereichsleitung`) and a numbered participant pool across the Logistiker, Einsatz-Manager,
  officer and lead tracks; `supply.enabled` on and `purchasing.enabled` reported when on; missions in
  every lifecycle state, internal and public, with crew, steps, objectives and frequencies, and an
  operation with payouts of which one is marked paid; ships, blueprints, Lager stock at several
  qualities with a stolen row and allocations; job orders open, in progress and done, created by
  Alpha's Logistiker as a writer of the requesting unit, with priorities, Bearbeiter and the claims
  of two Staffeln on the SK order; refinery orders running, ready and stored plus an extractor sample;
  Materialbörse offers and requests with a minimum quality and a delivery signal; needs, pledged and
  received donations; an org-unit account per Staffel with balance, target and history and one open
  deposit and one open withdrawal request; one registered connected-application client.
- **It needs the game catalogue.** A storage place sits on a starmap object (REQ-P4K-036): on a
  database without one the seed creates `Test-Station Port Olisar` on the first visible starmap
  object that carries none, and without any it stops the catalogue step with the hint to run the P4K
  import first. Ship types and the refinery location come from the UEX sync; without them the hangar
  and refinery domains are reported.
- **Its API calls match the backend.** `scripts/check-seed-api-contract.py` reads every literal API
  call of the seed and fails when its method and path are no operation of the committed `openapi.json`
  or a literal body field is not in the request schema.
- **It is repeatable.** A second run reuses the accounts and the passwords saved in `--out` and skips
  the data once the test org structure exists; `--only` repeats chosen domains. A failing domain is
  reported and the run goes on; the exit code is non-zero.
- **Passwords stay out of the repository.** The handout (`teilnehmer.csv`), the presenter list and
  the saved passwords go into `--out`, which the script refuses inside the repository.
- **The reset empties the Basetool database only.** `scripts/testing-reset.sh
  --wipe-testing-database` refuses without that flag and unless the host `basetool.env` sets
  `APP_INSTANCE_TEST_SYSTEM=true`; it takes the deploy lock, stops `frontend`, `ingest` and `backend`,
  drops and recreates `$POSTGRES_DB`, and starts them again. A failed drop restarts the writers on the
  old database; a failed create leaves them stopped. Keycloak, Redis and every other volume stay.
- **The reset script is not installed on any host.** It is copied to the testing host for the run
  and is not part of `host-scripts.list`.

**Acceptance**

- [x] `seed-briefing.py --selftest` covers the account plan (unique names, every track, the SK lead
  outside every Staffel, the ranked accounts holding the Officer role, no admin among presenters and
  participants), the production refusal, the out-directory refusal, the state round trip and the
  handout, the role assignment through the role API (each missing role once), the stop with the
  bootstrap hint when `seed-admin` is no Admin, that hint for a still-pending `seed-admin`, the
  activation going on in the run whose first login grants the bootstrap Admin, and exactly one Profit
  Bereich in the plan. It runs in `repo-lint.yml`.
- [x] `check-seed-api-contract.py` passes on the seed and, with `--selftest`, reports a missing
  operation, an unknown body field, a body sent to an operation without one and a seed whose calls
  it no longer finds. Both run in `repo-lint.yml`.
- [x] `testing-reset.test.sh` covers the usage refusal, the host-marker refusal, the stop–drop–create–
  start order, that only the Basetool database is touched, and both failure paths. It runs in
  `repo-lint.yml`.
- [x] `provision-keycloak-realm.test.sh` case 21: no seed client without the flag; with it a
  confidential client with password grant, service account, the backend audience and the
  `kc-admin-api` default scope; the frontend
  keeps the password grant off; a later run keeps the client; a production origin is refused before
  kcadm runs.
- [x] Against the local sandbox stack, a fresh seed of twelve participants builds every domain but
  the refinery (no refinery location in the sandbox catalogue, reported), and with a refinery location
  every domain; a second run skips the data and exits 0; `purge` deletes all nineteen accounts.
- [x] Against the local sandbox stack on Keycloak 26.8.2 with an emptied Basetool database holding
  one visible starmap object, a seed of twenty participants activates in one run after the bootstrap
  setting and builds every domain but the hangar and the refinery (no UEX data, reported): one Profit
  Bereich parents all four test units, five job orders carry two Staffel claims, and the storage
  place sits on the starmap object; a second run skips the data and exits 0.
- [ ] The seed runs against the testing host on the release of the briefing, and the reset and a
  second seed restore the same state.

**Enforced by:** `scripts/seed-briefing.py` · `scripts/testing-reset.sh` ·
`scripts/provision-keycloak-realm.py` (`--seed-client`) · `scripts/testing-reset.test.sh`,
`seed-briefing.py --selftest`, `scripts/check-seed-api-contract.py` (`repo-lint.yml`) ·
`scripts/provision-keycloak-realm.test.sh`
(`keycloak-provisioner.yml`) · **Decision:**
[ADR-0279](../adr/0279-the-testing-system-is-seeded-through-its-api-and-emptied-by-a-database-wipe.md) ·
**Runbook:** [`deployment.md` → Seeding and emptying the testing system](../deployment.md#seeding-and-emptying-the-testing-system) ·
**Related:** REQ-OPS-033, REQ-SEC-024, REQ-ORG-017, REQ-ORDERS-050, REQ-P4K-036

### REQ-OPS-051 — A change records its changelog entry as a fragment, and the release folds it in

A pull request does not edit `CHANGELOG.md`. Its user-visible change adds a fragment under
`changelog.d/`, and `release-prepare.yml` folds every fragment into the release section, so two open
pull requests never conflict over the changelog (ADR-0306).

- **The fragment.** `changelog.d/<name>.md`, the name of lowercase letters, digits and hyphens (an
  issue number or a branch slug). Its first line is `### <section>` with one of `Added`, `Changed`,
  `Deprecated`, `Removed`, `Fixed`, `Security`; then one or more `- ` items in the style of
  `CHANGELOG.md`, continuation lines indented by two spaces, blank lines between items allowed, no
  further heading and no loose text. UTF-8 without BOM, LF line endings. `changelog.d/README.md`
  documents the form and is not a fragment.
- **`[Unreleased]` is closed.** A pull request whose `CHANGELOG.md` has an item under
  `[Unreleased]` that the base branch does not have fails `repo-lint.yml`. The items already there
  stay until the next release cuts them; nothing is migrated. The release pull request passes,
  because its `[Unreleased]` is empty.
- **The release folds.** `cut_release.py` cuts `[Unreleased]` into the dated version section as
  before, then adds each fragment's items to their `### <section>` of that version, after the entries
  already there and in the order the fragments were added on `main`; a missing section is created in
  the order above. It then deletes the folded fragments, and the release commit carries the
  deletions.
- **A fragment goes where it shipped.** A fragment whose adding commit is already contained in an
  older release tag joins that tag's section instead, when the CHANGELOG has one: a pull request
  merged while a release pull request was open ships in that release.
- **A broken fragment stops the release.** `cut_release.py` checks every fragment first and changes
  nothing when one is malformed.
- **The release notes see the fragments.** `gather_changes.py` prints the fragments present at the
  window end as their own source, so notes written ahead of a release miss no entry.
- **The release PR fits GitHub's description limit.** Include the merge instructions and artifact
  footer in the 65,536-character budget. If the full preview exceeds it, replace only the changelog
  section with a link to the complete file on the release branch. Keep the published notes intact.

**Acceptance**

- [x] `check_changelog_fragments.py --selftest` covers every malformed shape (section, missing item,
  second heading, loose text, name, CRLF), the README, a new `[Unreleased]` item, legacy items and
  the release pull request.
- [x] `cut_release.py --selftest` covers the fold with section order and continuation lines, the
  deletion, the older-tag attribution, an uncommitted fragment, the unchanged cut without fragments,
  and that a malformed fragment changes nothing.
- [x] `create_signed_commit.py --selftest` covers deletions in `fileChanges`;
  `gather_changes.py --selftest` covers the fragments at the window end.
- [x] `repo-lint.yml` runs `test_release_preview.py` through `python3` without requiring execute
  permission. The test exercises preparation at the limit and one character over and verifies
  that publication keeps every entry and the complete footer.

**Enforced by:** `.github/scripts/check_changelog_fragments.py` (`repo-lint.yml`, `repo-gates`) ·
`.github/scripts/cut_release.py` · `.github/scripts/create_signed_commit.py` (`--delete`) ·
`release-prepare.yml` · `.claude/skills/release-notes/scripts/gather_changes.py` · **Decision:**
[ADR-0306](../adr/0306-changelog-entries-are-fragments-folded-at-the-release.md) ·
**Related:** REQ-OPS-029

### REQ-OPS-054 — Dependencies are checked against the GitHub Advisory Database on every pull request and on `main`

No CI job matches dependencies through the NVD. Two checks read the GitHub Advisory Database,
which identifies packages by Package URL and needs no local dataset (ADR-0325). This supersedes
[ADR-0324](../adr/0324-the-dependency-scan-reads-a-cached-nvd-feed-refreshed-on-its-own-schedule.md), which used a cached NVD feed.

- **The pull-request gate.** `dependency-submission.yml` runs on every pull request to `main`: the
  read-only generation job resolves the Gradle graph. A separate job validates and submits the
  snapshot. The advisory review
  (`actions/dependency-review-action`) fails when the pull request adds a dependency with a HIGH or
  CRITICAL advisory in the `runtime`, `development` or `unknown` scope. On a push to `main` the
  workflow submits the graph that Dependabot alerts and the next review compare against. A pull
  request from a fork skips generation and submission and is reviewed on its manifests. A final
  *Dependency review* job requires success from every applicable prerequisite. Validate each
  resolved Maven package URL including its version, the detector and scan time. Require the
  Spring Boot runtime coordinate so the build tool alone cannot satisfy resolution. Require the
  actual advisory comparison to report no blocking changes and, for internal PRs, no snapshot
  warnings even after a successful preliminary comparison. Unexpected skips,
  cancellation and failure block the PR. A merge group explicitly acknowledges the PR-level gate
  without submitting another graph. On pushes and manual runs the graph is required.
  Each distinct `main` tip produced by a push keeps its own submission, even when a newer
  commit arrives before the upload. A PR can still supersede its own earlier checks. Manual and
  merge-group runs cannot displace the push for the same commit.
- **The full scan.** `vulnerability-scan.yml` runs daily, on `workflow_dispatch`, and on pushes to
  `main` and pull requests that touch the Gradle build files, the catalog, the
  verification metadata, an npm lockfile or the scan's own files. It builds the CycloneDX SBOMs of
  `backend`, `frontend`, `ingest` and `keycloak-spi` from their resolved runtime classpaths
  (REQ-OPS-025) and runs Trivy over each SBOM, `healthcheck/Cargo.lock`, `frontend/package-lock.json` and
  `.github/tools/markdownlint/package-lock.json`, dev dependencies included, with the settings of
  the image scans (REQ-OPS-024) with `HIGH,CRITICAL` and `ignore-unfixed`. One job scans all seven.
  A finding fails that target's `Scan <target>` step and the other targets are still scanned.
  Internal and fork pull requests, dispatches off `main` and runs without branch protection
  keep scanning with read-only jobs. Only protected `main` can retire a category or file a
  scheduled failure report. Only pushes,
  scheduled runs and dispatches on protected `main` run the jobs with `security-events: write`.
  On those runs each target's SARIF goes to the Security tab under
  the category `trivy-deps-<target>`. A failed scheduled scan opens or comments on the issue
  *Scheduled vulnerability scan failed*.
- **Accepted findings expire.** An advisory that does not apply is listed in
  `.github/trivy/ignore.yaml` with its id, the `purls` or `paths` it is limited to, a `statement`
  why it does not apply and an `expired_at` no more than six months ahead; from that day on the
  scan fails on it again.
- **The third-party runtime images are scanned too.** The same workflow, also on pull requests that
  touch `quadlet/systemd/*.container`, lists every digest-pinned `Image=` of the production and
  monitoring units (PostgreSQL, Redis, NGINX, Keycloak, Grafana, Loki, Tempo, Prometheus, the
  exporters, lego) and runs Trivy over each digest. Each `Scan image (<repository>)` job writes the
  number of `HIGH,CRITICAL` findings with and without a fix to the run summary. On protected
  `main` it uploads the fixed ones as SARIF under `trivy-image-<repository>`, the image's repository name
  without tag or digest, so a bump uploads into the same code-scanning configuration and a finding
  the new version fixes closes (ADR-0460). Two pins of one repository fail the listing. The image
  scan is advisory: a finding never fails it, because a digest moves only with the upstream
  rebuild, while a job that cannot scan counts as a failed scheduled scan. The project's own images
  are gated at promotion instead (REQ-OPS-024).
- **A category no unit pins any more is retired.** A configuration that gets no more uploads keeps
  its alerts open. `workflow_dispatch` on protected `main` with `retire_categories` (space-separated `trivy-image-*`
  names) adds a `Retire category (<name>)` leg per name to the same job, which uploads a Trivy
  SARIF with no results under that category and so closes its alerts as fixed. It refuses any other
  name and the category of a pinned image. A change that drops an image repository from the units
  is followed by this dispatch.
- **Grafana's bundled data sources meet their minimum versions.** `scripts/check-monitoring-configs.sh`
  starts the pinned Grafana image and refuses one whose bundled data source plugins fall below
  `monitoring/grafana/plugin-minimums.json` (the Prometheus data source at least `13.2.6`, which fixes
  CVE-2026-106472; Grafana `13.3.2` bundles `13.2.7`), so a Grafana bump cannot bring an older plugin
  back unnoticed. The check starts the image with plugin preinstall off and anonymous admin on a
  loopback port, so it reads the versions the digest bundles, not a catalog download: a Grafana
  with egress and preinstall on may fetch a newer catalog version at startup.
- **Dependabot alerts** report a new advisory against `main` between scans.

**Acceptance**

- [x] No workflow downloads the NVD or holds an NVD API key, and the root build applies no OWASP
  Dependency-Check plugin.
- [x] `test_scan_jobs.py` checks the same lists and images on both paths, the upload permissions
  and the dedicated code-scanning categories.
- [x] The Trivy step of the scan sets `limit-severities-for-sarif`, so the `HIGH,CRITICAL` filter
  applies to the exit code with SARIF output.
- [x] A local Trivy 0.70.0 run over the four SBOMs with these settings exits 0, and exits 1 on the
  MEDIUM finding of the backend SBOM once MEDIUM is included.
- [x] `check_dependency_review.py` checks separate groups for three successive main commits,
  dispatch and merge group isolation, supersession within one PR and the exact comparison SHAs.
- [ ] *Dependency review* and `Scan the dependencies (read-only)` pass on the pull request.
- [ ] Every digest-pinned image of `quadlet/systemd` gets a `Scan image (<repository>)` job whose
  summary counts fixed and unfixed `HIGH,CRITICAL` findings.
- [ ] A runtime image's SARIF category is `trivy-image-<repository>`; two pins of one repository
  fail `List the runtime images`.
- [ ] A dispatch on protected `main` with `retire_categories` uploads an empty Trivy SARIF from
  `scan-runtime-image` for each listed category and refuses a name outside `trivy-image-*` or one
  a unit still pins. Other refs refuse retirement.
- [ ] A bundled Grafana data source below its minimum version fails the monitoring config check
  (`check-monitoring-configs.test.sh`).

**Enforced by:** `.github/workflows/dependency-submission.yml` ·
`.github/workflows/vulnerability-scan.yml` · `.github/scripts/test_scan_jobs.py` ·
`.github/trivy/ignore.yaml` ·
`.github/actions/scan-dependencies` · `.github/actions/report-failed-run` · **Decision:**
[ADR-0325](../adr/0325-dependencies-are-checked-against-the-github-advisory-database.md) ·
[ADR-0460](../adr/0460-a-code-scanning-category-names-the-scanned-image-never-its-version.md) ·
**Related:** REQ-OPS-024, REQ-OPS-025, REQ-OPS-034

### REQ-OPS-055 — Agent instructions live in `AGENTS.md`, stay within the reading limit, and every skill has a stub

Coding agents of every vendor read the same instructions (ADR-0327).

- **One source.** The root, `backend/` and `frontend/` each carry an `AGENTS.md` that names no
  product. Each `CLAUDE.md` imports the `AGENTS.md` of its directory and adds only what is specific
  to Claude Code; no rule exists in a `CLAUDE.md` alone. `.claude/rules/java-conventions.md`
  imports `docs/agents/java-conventions.md`.
- **The reading limit.** For every tracked `AGENTS.md`, the `AGENTS.md` files on its path from the
  repository root total at most 32 768 bytes — the default `project_doc_max_bytes` of Codex. A
  section that does not fit moves into a reference file under `docs/agents/`, and the summary that
  stays names the file and the work it must be read before.
- **Skill stubs.** Every skill `.claude/skills/<name>/` has a stub `.agents/skills/<name>/SKILL.md`
  whose frontmatter `name` and `description` equal the original's and whose body points at the
  original. No stub exists without its skill. A skill that is a submodule absent from the checkout
  is compared by `name` only.

**Acceptance**

- [x] `scripts/check-agent-instructions.py` fails when root plus a module `AGENTS.md` exceed 32 KiB,
  when a skill has no stub, when a stub's `name` or `description` differs, when a stub does not
  name its original and when a stub has no skill; its `--selftest` proves each case.
- [x] Root plus `backend/AGENTS.md` and root plus `frontend/AGENTS.md` are below 32 KiB.

**Enforced by:** `scripts/check-agent-instructions.py` (the `agent-instructions` steps of
`.github/workflows/repo-lint.yml`) · **Decision:**
[ADR-0327](../adr/0327-agents-md-is-the-vendor-neutral-agent-instructions.md) ·
**Related:** REQ-OPS-051

### REQ-OPS-056 — The E2E harness stops the processes it started before it retries or fails

A timed-out or interrupted step of the E2E stack bring-up never leaves a writer behind that
competes with the next attempt for the Docker VM or its log.

- **The owned tree is stopped first.** When a subprocess of `E2eStackExtension` times out or the
  bring-up thread is interrupted, `OwnedProcessTree.run` forcibly stops the root and every
  descendant seen while one of its members was alive, re-reading descendants each round, within a
  bounded stop budget (30 s), before the failure is thrown.
- **Only owned processes.** Nothing is stopped by name, and no Docker or Gradle daemon is touched;
  a `ProcessHandle` carries its start time, so a reused PID is never taken for an owned one.
- **The original failure stays.** The timeout or `InterruptedException` is what propagates;
  processes that outlive the budget are attached to it as a suppressed
  `UnstoppedProcessesException`, and the harness then starts no further attempt.
- **An interrupt is not retried.** `composeUp` and `prePullImages` rethrow an
  `InterruptedException` at once.
- **Every attempt has its own logs.** `compose-up`, `compose-pull`, `compose-logs` and the
  between-attempt teardown logs carry `-attempt-<n>` under `frontend/build/e2e/`.

**Acceptance**

- [x] `OwnedProcessTreeTest` starts a root, child and grandchild JVM, lets the root time out and
  checks that all three are gone when `run` returns, while an unrelated sentinel JVM still runs.
- [x] The same test interrupts the waiting thread and checks the tree is gone and the
  `InterruptedException` propagates; a survivor marker is found through a wrapping failure.
- [x] The test runs in `:test-support:test` on Windows and on the Linux CI runners.

**Enforced by:** `OwnedProcessTreeTest` (`:test-support:test`) · **Runbook:**
[`docs/e2e-test/README.md`](../e2e-test/README.md) · **Related:** REQ-OPS-041

### REQ-OPS-057 — A UI change can be looked at on a running, seeded stack of the checkout

An agent or a developer can look at a UI change in a real browser before calling it done, signed in
and on data, without hand-made credentials or realm files.

- **One bring-up.** `:frontend:previewStackUp` starts the stack `E2eStackExtension` starts for
  `:frontend:e2eTest`, with the same images built from the checkout, the same synthetic realm, the
  same throwaway credentials and the same seeding, and leaves it running. `ServedBuildCheck` proves
  that the stack serves this checkout's assets. It also stacks `docker-compose.preview.yml`, which
  moves the issuer to `keycloak.localhost`, so a browser on the host signs in on a loopback name
  while Keycloak stays published on `127.0.0.1`; `check-keycloak-issuer.py` holds the apps to
  that issuer.
- **It fits the workstation.** Outside the prebuilt CI mode, the four images built from the checkout
  are built one after another before `up`, because four in-image Gradle builds at once exhaust a
  4 GiB Docker VM. `up --build` then reads the BuildKit cache.
- **It says how to get in.** After a successful start, the task prints the frontend URL and every
  throwaway account with its password and roles.
- **Every port is checked.** Before compose starts, the pre-flight checks every host port the dev
  profile publishes and fails naming the container of another checkout that holds one. This
  checkout's own containers do not count, so a running stack can be brought up again in place
  after an edit.
- **It goes away.** `:frontend:previewStackDown` removes the containers and volumes and keeps the
  logs under `frontend/build/e2e/`. A start that fails after compose came up tears itself down.
- **It is documented for every agent.** [`docs/agents/ui-preview.md`](../agents/ui-preview.md)
  carries the workflow, the rule that another checkout's stack is never torn down unasked, and what
  to report. `frontend/AGENTS.md` points to it, and Claude Code's `.claude/launch.json` names the
  running frontend `preview-stack`.

**Acceptance**

- [x] `E2eStackPortsParityTest` keeps the checked ports equal to the loopback ports of
  `docker-compose.yml`.
- [x] JUnit and the preview task share `E2eStackExtension.bringUpAndSeed`; only the teardown
  registrar differs.

**Enforced by:** `E2eStackPortsParityTest` (`:frontend:test`) · **Runbook:**
[`docs/agents/ui-preview.md`](../agents/ui-preview.md) · **Related:** REQ-OPS-055, REQ-OPS-056

### REQ-OPS-058 — One command formats the repository, and every push is held to it

Every file a formatter owns has one format, whoever writes it — a person or the coding agent of any
vendor (ADR-0390).

- **One entry point.** `./gradlew spotlessApply` rewrites and `./gradlew spotlessCheck` checks:
  Java in every source set (google-java-format), the Gradle Kotlin scripts and `build-logic`
  (ktfmt), JSON (Gson), Python (Ruff, `ruff.toml`), the shell scripts and `.githooks/*` (shfmt,
  options in `.editorconfig`), the CSS and JS of the frontend, the Keycloak theme and
  `docs/exchange/assets` (Prettier, `.prettierrc.json`), and whitespace and the final newline of
  YAML, Markdown and `.properties`. `docs/archive/` and vendored or generated files are excluded.
- **CI fails on a difference.** `check` depends on `spotlessCheck`, so the `./gradlew build` of
  `ci.yml` fails on any file a formatter would change.
- **Verified binaries.** Ruff and shfmt are the vendors' release binaries, resolved by Gradle from
  their GitHub releases with the versions in the catalog and the SHA-256 for Linux and Windows on
  x86-64 in `gradle/verification-metadata.xml` (REQ-OPS-034). A checkout installs them under
  `build/tools/` on first use; a platform without a verified binary fails naming itself.
- **The push gate.** `.githooks/pre-push` runs `./gradlew spotlessCheck` and refuses a push that
  carries commits while it fails; before that it scans the pushed commits with gitleaks
  (REQ-SEC-094). `core.hooksPath` is `.githooks`: Claude Code's `SessionStart`
  hook sets it, and `AGENTS.md` tells every other agent to set it once per clone.
- **Editor settings.** `.editorconfig` states UTF-8, LF, the indentation per file type, a final
  newline and no trailing whitespace, except for applied migrations, test resources, golden files
  and the changelogs, whose bytes are checked or historical.

**Acceptance**

- [x] `./gradlew spotlessCheck` fails while a Python, shell, CSS or JS file differs from its
  formatter's output and passes on the formatted tree.
- [x] From a checkout without `build/tools`, `spotlessCheck` installs Ruff and shfmt while the
  configuration cache is stored, and a second run reuses the cache.
- [x] The formatting changed no program: every Python file keeps its AST, every shell script its
  shfmt syntax tree, and shellcheck stays clean.
- [x] shfmt reading `.editorconfig` prints what it prints with the options as flags, for every
  script.
- [x] The hook refuses a push of commits while a file is unformatted, and lets a branch deletion
  through.

**Enforced by:** `basetool.repository-format-conventions` and `basetool.spotless-conventions`
(`spotlessCheck`, `ruffFormatCheck`, `shfmtCheck`) · `:frontend:prettierCheck` · `.githooks/pre-push` ·
`.github/workflows/ci.yml` · **Decision:**
[ADR-0390](../adr/0390-every-formatter-runs-from-spotless-and-a-pre-push-hook-holds-every-agent-to-it.md)
· **Related:** REQ-OPS-034, REQ-OPS-046, REQ-OPS-055, REQ-OPS-059

### REQ-OPS-059 — The native tools Gradle takes from their publishers get a weekly update proposal

Ruff, shfmt and the Node.js archive are resolved through Ivy repositories from their publishers
(REQ-OPS-034, REQ-OPS-058), where neither Dependabot nor refreshVersions looks. A weekly workflow
proposes their bumps, so the formatters every agent runs do not fall behind (ADR-0391).

- **One pull request.** `native-tool-updates.yml` runs every Monday and on dispatch against `main`
  and opens or updates one pull request from `chore/native-tool-updates` through the
  `basetool-maintenance` App (REQ-OPS-077), assigned to @greluc and labelled `dependencies` and
  `automated`. While it is open, every run rebuilds it from the current `main`.
- **Stable releases past a cooldown.** A tool moves to its newest release that is neither a draft
  nor a prerelease and is at least seven days old: Ruff and shfmt from the GitHub releases of
  `astral-sh/ruff` and `mvdan/sh`, Node.js from `https://nodejs.org/dist/index.json` on the major
  line the catalog pins. A Node.js security release qualifies at once. A version never moves down;
  another Node.js major line is a change by hand.
- **Checksums from the publisher.** The catalog version moves, and the tool's component in
  `gradle/verification-metadata.xml` is replaced by one entry per supported platform (Linux and
  Windows on x86-64) carrying the SHA-256 the publisher states — the GitHub release asset `digest`,
  the release's `SHASUMS256.txt` on nodejs.org — never one computed from a download. A file without
  a published SHA-256 fails the run. The run's `./gradlew spotlessApply` verifies the Linux files.
- **Authenticated evidence precedes each edit.** Both the proposal job and the independent
  maintenance job validate release evidence before accepting the Linux and Windows digests.
  Ruff and shfmt assets must match the published digest and GitHub's signed release attestation
  for the expected repository and tag. Ruff also requires SLSA v1 provenance from its pinned
  workflow identity. Node.js requires the signed checksum manifest verified by `gpgv` with a
  commit- and digest-pinned active release keyring, matching the published manifest. A missing
  or invalid proof fails the run. A manual checksum-only update requires a separate,
  version-specific, time-limited owner-approved [exception](../dependency-pins.md#verifying-ci-tools).
- **A reformat is a commit of its own.** Files `spotlessApply` changes after the bump form a second
  commit, and a third appends its hash to `.git-blame-ignore-revs`; the merge queue's merge commit
  keeps that hash on `main` (REQ-OPS-044). Every commit is GitHub-signed through
  `createCommitOnBranch` and signed off by the App, as the `main` ruleset requires.
- **Closing refuses.** A pull request closed unmerged is not proposed again with the same title,
  which names every tool and version; an open one is closed with its branch once `main` carries
  every qualifying release.

**Acceptance**

- [x] `python3 .github/scripts/native_tool_updates.py --selftest` passes: it takes the newest
  stable release past the cooldown, a younger Node.js security release and nothing at or below the
  pin, refuses an asset without a digest, rewrites only the moved tools' catalog entries and
  components, proposes nothing on a second run, and finds each tool in the repository's catalog and
  metadata with the artifact names it writes.
- [x] `test_native_release_evidence.py` covers both platforms, signer constraints, a changed
  archive, an unapproved publisher, missing verifier or evidence, and a mismatched keyring or
  manifest. A failed proposal leaves both Gradle files intact.
- [x] Linux and Windows files for Ruff 0.17.8, shfmt 3.15.0 and Node.js 26.15.1 matched the
  committed SHA-256 entries and the publisher-specific evidence on 2026-12-29.
- [x] On 2026-11-17, against a catalog pinning Ruff 0.17.3, shfmt 3.14.0 and Node.js 26.12.1, the
  lookup proposed Ruff 0.17.4 (0.17.5 was five days old), shfmt 3.14.1 and Node.js 26.13.1, with
  the SHA-256 the committed, Gradle-verified entries carry for shfmt 3.14.1 and Node.js 26.13.1.
- [x] A file `createCommitOnBranch` modifies keeps its mode (`100755` stayed `100755`), and the
  commit is verified.
- [ ] The first run on `main` opens a pull request whose commits are verified and whose required
  checks pass, or ends green without one while every tool is current.

**Enforced by:** `.github/workflows/native-tool-updates.yml` ·
`.github/scripts/native_tool_updates.py` (self-test in `repo-lint.yml`) · **Decision:**
[ADR-0391](../adr/0391-native-tool-versions-are-proposed-weekly-from-their-publishers-digests.md)
and [ADR-0515](../adr/0515-verify-ci-tool-origins.md)
· **Related:** REQ-OPS-034, REQ-OPS-044, REQ-OPS-058

### REQ-OPS-060 — Python passes Ruff's lint, and CI fails on a finding

Every Python file Ruff formats is linted by it as well, so an unused import, a union annotation the
target Python cannot evaluate or a `subprocess.run` that leaves its exit code implicit fails the
build, not a later run of the script.

- **One task, Ruff's defaults.** `./gradlew ruffLint` runs `ruff check --no-fix` with `ruff.toml`
  over the files `ruffFormat` owns: every `*.py` outside `docs/archive/` and the vendored trees. The
  rule set is the default of the Ruff version in the catalog; `ruff.toml` selects none of its own.
- **CI fails on a finding.** The root project's `check` depends on `ruffLint`, so the
  `./gradlew build` of `ci.yml` fails on any finding. A finding is fixed in the code; a `# noqa`
  stays for a line where the rule is wrong.
- **The verified binary.** `ruffLint` runs the Ruff release binary of REQ-OPS-058 and is up to date
  while the Python files, `ruff.toml` and the binary are unchanged.
- **A shebang means executable.** A Python file with a `#!` line is committed as mode `100755`; a
  module that is only imported carries no shebang. Ruff checks this (`EXE001`, `EXE002`) only on a
  filesystem with an executable bit, so the Linux run of CI is the verdict, not a Windows run.
- **A Ruff update brings its rules.** A version bump of REQ-OPS-059 that enables further default
  rules carries the fixes for their findings on its own pull request.

**Acceptance**

- [x] `./gradlew ruffLint` passes on the tree and fails on a planted file with an unused import.
- [x] `./gradlew :check` runs `ruffLint`.
- [x] `ruffLint` passes on Linux, where the `EXE` rules apply: every Python file with a shebang is
  executable in the index, and the import-only modules carry none.
- [x] The sweep to zero findings changed no behaviour: the self-tests and checks CI runs for every
  touched script pass, the checkers print what they printed before, `generate-quadlet.py --check`
  regenerates the committed units unchanged, and the DPoP reference tests pass on Linux and Windows.

**Enforced by:** `basetool.repository-format-conventions` (`ruffLint`, `registerNativeLinter`) ·
`.github/workflows/ci.yml` · **Related:** REQ-OPS-034, REQ-OPS-058, REQ-OPS-059

### REQ-OPS-061 — The maintenance page answers through every restart but the edge's own

While the applications are down for a release, a re-apply or a heal, every request gets an answer:
the edge maps an unreachable upstream (502, 503, 504) to the maintenance page, HTML or problem+json
by `Accept` (`docker/edge/include/maintenance.conf`). A request goes unanswered only while the edge
itself restarts, or the host does.

- **The HTML page reloads every 10 s** (`meta refresh` in `docker/maintenance/static/maintenance.html`,
  and its text says so), so a member is back at most 10 s after the frontend answers. It is a static
  file the edge serves itself. The `Retry-After: 60` header and the problem+json body's
  `retryAfterSeconds` stay at 60 s for API clients such as the desktop extractor.
- **The page is set in Lato**, the design system's one typeface: its two weights, Light 300 for the
  text and Bold 700 for the headings and the badge, lie in `docker/maintenance/static/fonts/` with
  the OFL, byte for byte the frontend's files (`MaintenancePageFontParityTest`). The edge serves them
  itself at `/maintenance/fonts/` (`maintenance.conf`, from disk with a 30-day `expires`), so they
  load while the applications are down; `check-edge-nginx.sh` fails when that location is proxied.
- **Every maintenance answer carries `X-Basetool-Maintenance: 1`**, HTML and problem+json alike, so
  an open page tells it from an application error without reading the body and shows its
  maintenance banner (REQ-FE-040).

- **The edge is never stopped inside a restart window.** It is the first unit of `RT_STACK_ORDER`,
  so every start in order brings the maintenance page up before the databases, keycloak and the
  applications. A release or re-apply that re-defines the edge (its unit, its image pin, its
  `edge.env`) restarts it **on its own**, after the unit reload and before the window's one stop;
  the stop never names it. A sick edge is healed the same way, without stopping anything else. The
  log says so (`the edge is re-defined: restarted on its own before the restart window opens, so the
  maintenance page answers throughout`), and `one restart window: stopping […]` names the units
  without the edge.
- **An edge that does not come back fails the apply before anything else is stopped.** The run
  names it (`did not come up, in start order: [edge]`) and the release is rolled back as any failed
  gate (REQ-OPS-003); the window has not stopped the applications for it.
- **The edge's own restart is short.** A graceful nginx stop closes the listeners at once and then
  waits on open connections; `worker_shutdown_timeout 2s` in `docker/edge/nginx.conf` bounds that
  wait, so an edge restart leaves the public ports without an answer for about two to three
  seconds instead of the ten of Podman's stop timeout. A request or stream still open on the old
  edge is closed after the two seconds.
- **A configuration or certificate change reloads the edge in place.** When the edge configuration
  on disk (`docker/edge`) or a certificate in `edge-certs` differs from the last applied state,
  `deploy.sh` runs `docker/edge/reload.sh` inside the running edge: it renders the vhosts again,
  checks them with `nginx -t` and sends `nginx -s reload`, so new workers take over without a gap
  (`nginx reloaded in place`). Old workers close their open streams after the two seconds above,
  and the live-update clients reconnect. A configuration nginx refuses is **never recreated** — a
  new edge would not start on it — so the running edge keeps serving what it has loaded; the tick
  logs a WARN quoting nginx, sets `basetool_edge_config_stale{component="edge"}` to `1`
  (`EdgeConfigNotLoaded`, warning after 30 minutes) and retries next tick. Any other reload failure,
  and an edge that is not running, falls back to recreating the edge, the short restart above.
- **Nothing bridges the edge's own restart.** The edge holds the public ports itself, in the host's
  network namespace behind the kernel redirect (ADR-0439), so while it restarts a TCP connection is
  refused and a QUIC packet goes unanswered, and the client retries. The exceptions above stay.

**Acceptance**

- [x] A release that re-defines the edge and an application restarts the edge before the window's
  stop, never stops it, restarts it once, and logs both lines.
- [x] A re-defined edge whose restart fails fails the apply with `[edge]` named and nothing stopped.
- [x] A sick edge is healed with one restart of the edge and no stop.
- [x] `RT_STACK_ORDER` starts with `edge`.
- [x] The maintenance page reloads every 10 s and says so in both languages.
- [x] A changed edge configuration or certificate reloads nginx in place without a restart; a
  refused one keeps the running edge, logs nginx's refusal and sets the gauge to `1` until a reload
  succeeds; any other reload failure and a stopped edge fall back to a recreate.
- [x] `scripts/check-edge-nginx.sh` reloads the started edge with `reload.sh` in every shape.
- [x] `EdgeConfigNotLoaded` fires after 30 minutes of a gauge at `1` and stays silent at `0` and
  without the series.
- [ ] On production, the next release that re-defines the edge leaves 443 refusing connections for
  about three seconds at most, measured by a request loop from outside during the release, not for
  the length of the window.

**Enforced by:** `scripts/lib/container-runtime.sh` (`RT_EDGE_SERVICE`, `RT_STACK_ORDER`,
`rt_apply_stack`, `rt_window_services`) · `scripts/deploy.sh` · `scripts/lib/deploy-observability.sh`
(`reconcile_edge`, `load_edge_state`) · `docker/edge/nginx.conf` · `docker/edge/reload.sh` ·
`docker/maintenance/static/maintenance.html` ·
`scripts/check-edge-nginx.sh` · `monitoring/prometheus/alerts/ops-automation.yml`
(`EdgeConfigNotLoaded`) · `monitoring/prometheus/tests/edge_config_not_loaded_test.yml` ·
`scripts/container-runtime.test.sh` · `scripts/deploy.test.sh`
(`scenario_podman_redefined_edge_restarts_alone_before_the_window`,
`scenario_edge_reloads_a_renewed_certificate`, `scenario_edge_config_change_reloads_in_place`) ·
**Related:** REQ-OPS-003, REQ-OPS-007, REQ-OPS-026, ADR-0397, ADR-0083, ADR-0162

### REQ-OPS-062 — The host takes EPEL from its own minor release

**Status:** Accepted

EPEL keeps one branch per RHEL minor release, plus `10s` for CentOS Stream, one minor ahead, and
the moving `epel-10`, which follows the newest RHEL minor. Its packaged repo file leaves the choice
to dnf's variables, which resolved production to `10s` while the testing host was on `10` (#3517).
On 2026-11-14 `dnf-automatic` installed `el10_4` builds of `exim`, `prometheus-podman-exporter` and
`rclone` on a 10.3 host. Since Rocky's release package stopped shipping the `stream` variable
(2026-11-18) both hosts resolve `epel-10`, which leaves their minor when RHEL publishes the next. A build for a later minor either fails to resolve against the host's
libraries, and with `best=True` fails the whole run, or installs one nobody tested on this minor. A
host that resolves another branch also stops rehearsing the other's package set.

- **The role owns `/etc/yum.repos.d/epel.repo`** (`tasks/05-epel.yml`, tags `packages`, `epel`):
  one enabled `[epel]` whose metalink names `epel-<VERSION_ID>`, the minor read from the host's own
  facts at run time, never a dnf variable. `epel-release` stays installed for its signing key;
  `rpm -V epel-release` reports `epel.repo` as a changed config file, and an update of the package
  leaves it alone (`%config(noreplace)`).
- **A release without a minor stops the run.** The role refuses to choose a branch it cannot name.
- **A minor upgrade of the host is followed by `--tags epel`**, testing host first, so EPEL moves
  with the release it serves.
- **A package from a later branch is synced back by hand.** Fixing the branch does not downgrade
  what is installed; `dnf distro-sync <name>` returns it to the host's branch, as a deliberate host
  change.

**Acceptance**

- [x] `check-conformance.py --only epel-branch` asks the host's dnf for its repositories with the
  variables resolved and fails when the release names no minor, no EPEL repository is enabled, an
  enabled one resolves to another branch, or a package dnf took from EPEL carries a later minor's
  dist tag (`check-conformance.test.sh`).
- [x] On a Rocky 10.3 container the role's task file pins `epel-10.3`, a second run reports
  `changed=0`, dnf fetches from `/epel/10.3/` and `epel-branch` passes.
- [ ] `check-conformance.py --only epel-branch` passes against both hosts.

**Enforced by:** `ansible/roles/basetool_host/tasks/05-epel.yml` · `scripts/check-conformance.py`
(`epel-branch`) · `scripts/check-conformance.test.sh` · **Decision:**
[ADR-0199](../adr/0199-the-host-applies-security-updates-unattended-with-the-container-runtime-excluded.md)
Amendment 2 · **Related:** REQ-OPS-032, REQ-OPS-053, ADR-0163

### REQ-OPS-064 — An image carries one digest name per repository

**Status:** Accepted

The stateful and monitoring images are pinned to an index digest, and upstream re-publishes an
index without changing its linux/amd64 image. A pin moved to such an index names an image the store
already holds: Podman adds the new `repo@sha256:` name to it and keeps the old one. The podman
exporter turns every name of an image into its own `podman_image_info`, `podman_image_size` and
`podman_image_created_seconds` series, labelled with the repository and the tag `<none>`, so two
digest names of one repository are two identical series and every scrape fails with *"was collected
before with the same name and label values"* (#3518: redis after the 2026-11-19 bump, postgres
before it).

- **A successful deploy drops every digest name an image carries beyond one per repository**, after
  the monitoring units and the edge are reconciled; a failure is logged and does not fail the
  deploy.
- **The weekly cleanup does the same** as a step of its own, so a pair made outside a deploy (a
  manual stateful-infra upgrade) lasts a week at most, and a failure there withholds its success
  stamp like any other step.
- **The name kept is the one an installed unit pins** (`Image=` of a `.container` or a drop-in),
  else the first one podman lists. Nothing is pulled or removed, and a tagged name is left alone: a
  unit naming a dropped digest resolves to the same image through the digests the image records.

**Acceptance**

- [x] A store whose image holds the old and the new index digest of one repository keeps only the
  pinned one after a deploy, and a pair with no pinned name keeps the first listed
  (`container-runtime.test.sh`, `deploy.test.sh`).
- [x] A tagged name, a second repository and a repeated listing line drop nothing, and a listing
  that fails fails the step (`container-runtime.test.sh`).
- [x] On podman 5.8, two pulls of `redis` by its two index digests give one image with two names;
  `podman image untag` drops one, and the dropped digest still resolves without a pull.
- [ ] After the host step and the next deploy, the production exporter's journal carries no
  `collected before with the same name and label values`.

**Enforced by:** `scripts/lib/container-runtime.sh` (`rt_drop_superseded_digest_names`,
`rt_superseded_digest_names`, `rt_unit_pinned_digests`) · `scripts/deploy.sh` ·
`scripts/container-cleanup.sh` · `ansible/roles/basetool_host/defaults/main.yml`
(`image list`, `image untag` in `basetool_host_deploy_podman_subcommands`) ·
`scripts/container-runtime.test.sh` · `scripts/deploy.test.sh`
(`scenario_podman_drops_a_superseded_digest_name`) · **Related:** REQ-OPS-035, ADR-0194

### REQ-OPS-065 — The Gradle daemon starts on the JDK GitHub Code Quality picks

**Status:** Accepted

GitHub Code Quality extracts Java without a build (`build-mode: none`) and asks Gradle for the
dependency graph first. It starts Gradle with the lowest JDK that the Spring Boot plugin
recommends and the runner has installed, JDK 17. When the Gradle daemon cannot start there, the
extraction carries on without a classpath. It then drops the code after every type it cannot
resolve and reports reads, parameters and format arguments in that code as unused.

- **`org.gradle.jvmargs` holds only options JDK 17 accepts.** An option that needs a later JDK goes
  on the JVM that runs on the project toolchain: the test, PIT and forked compiler JVMs of the
  build conventions.
- **The daemon may print the JDK's `sun.misc.Unsafe` notice.** It names a call that Lombok makes
  inside the compiler. The notice is only a warning, and it does not justify a daemon option that
  JDK 17 rejects.
- **Every classpath resolves without the project's JDK installed.** The runner has no JDK 27.
  Gradle derives a classpath's target JVM from the compile task's `--release`, or else from its
  toolchain compiler, which it cannot find there. So every `JavaCompile` task sets `--release`:
  the module's `basetool.javaRelease`, which defaults to the toolchain's language version.

**Acceptance**

- [x] `./gradlew --no-daemon --no-configuration-cache help` passes with JDK 17 as `JAVA_HOME`, and
  fails while `org.gradle.jvmargs` carries `--sun-misc-unsafe-memory-access=allow`.
- [x] `./gradlew dependencies` passes on a JDK older than 27 with toolchain auto-detection off,
  and fails with `Cannot find a Java installation … languageVersion=27` while the release is unset.
- [ ] The next Code Quality run on `main` logs the resolved dependency graph and no
  `Running gradle to determine the project dependency graph failed`.

**Enforced by:** `gradle.properties` · `build-logic/src/main/kotlin/basetool.java-conventions.gradle.kts`
· `.github/workflows/codeql.yml` (the JDK 17 resolution step) · **Related:** REQ-OPS-046

### REQ-OPS-066 — Every E2E job runs a part of the suite that finishes well inside the job limit

**Status:** Accepted

An `E2E flows` job boots one stack and runs its classes on it one after another, and the suite grows
with every feature. A job the 45-minute limit cancels reports nothing about the code: every test that
ran may have passed, and the job has to run again (ADR-0425).

- **An engine runs in shards.** Each leg of `e2e.yml` names its engine, its shard and the engine's
  number of shards; it is a job of its own with its own stack, and passes
  `-Pe2e.shard=<index>/<total>` to `e2eTest`.
- **A test class runs in exactly one shard of an engine.** `TestShardFilter` keeps a class when the
  hash of its top-level class name selects the shard, so the shards together run the engine's
  selection once and a nested class stays with its outer class.
- **A pull request holds 4 runners, the nightly run 6** (REQ-OPS-027, ADR-0498).
- **The slowest job keeps a third of the limit free.** When its median time passes 30 minutes,
  a runner a third slower would no longer finish, and the engine gets another shard.

**Acceptance**

- [x] For two to four shards every class belongs to exactly one, a nested method stays in its
  top-level class's shard, an unset shard keeps every test and a malformed one fails the run
  (`TestShardTest`, `TestShardFilterTest`).
- [x] `check_e2e_matrix.py` fails when an engine misses or repeats a shard or the run step stops
  passing `-Pe2e.shard`, `-Pe2e.tag` or `-Pe2e.layoutDevices`, and `E2eShardWiringTest` fails when
  `e2eTest` stops handing the shard to the filter or the `e2e` source set stops registering it.
- [x] A dry run of `e2eTest` (`--test-dry-run`) with `-Pe2e.shard=1/2` and `2/2` lists two disjoint
  sets of classes whose union is the unsharded run's.
- [ ] On a pull request with the `e2e` label every job finishes green under 30 minutes, and the
  shards of Chromium report the full test count together.
- [ ] A nightly run completes its 6 jobs without a cancelled one.

**Enforced by:** `.github/workflows/e2e.yml` (`jobs.e2e.strategy`, `-Pe2e.shard`) ·
`frontend/build.gradle.kts` (`e2eTest`) ·
`frontend/src/e2e/resources/META-INF/services/org.junit.platform.launcher.PostDiscoveryFilter` ·
`test-support/src/main/java/de/greluc/krt/profit/basetool/testsupport/shard/TestShard.java`,
`TestShardFilter.java` · `.github/scripts/check_e2e_matrix.py` ·
`frontend/src/test/java/de/greluc/krt/profit/basetool/frontend/architecture/E2eShardWiringTest.java` ·
**Decision:** [ADR-0425](../adr/0425-the-e2e-suite-runs-in-two-shards-per-matrix-cell.md),
[ADR-0498](../adr/0498-pull-requests-run-the-whole-e2e-suite-on-chromium-and-the-browser-sensitive-part-on-the-others.md) ·
**Related:** REQ-OPS-027, REQ-OPS-074

### REQ-OPS-067 — Every E2E SQL seed applies to the migrated schema the way the stack runs it

A migration that breaks an E2E seed script, or a statement the E2E seeder runs over JDBC, fails
`:backend:test`, not a later E2E run.

- **Every script.** `E2eSeedSchemaTest` applies every `.sql` file of `frontend/src/e2e/resources`; a
  new script is covered without editing the test.
- **The stack's database.** The production PostgreSQL image, initialised by the shipped init
  scripts with the owner and the DML-only runtime role (REQ-DATA-050, REQ-DATA-051) and migrated by
  the one-shot migration step as the owner, as `db-backend-dev` and `backend-migrate-dev` do.
- **The stack's base, in its order.** As the database superuser, in autocommit, one statement after
  another as `BackendSeeder.seedSql` cuts them (`E2eSeedScript`): the `app_user` row of every
  account the stack signs in, then the stack's own SQL seeds in order (`E2eStackSeed`, which
  `E2eStackExtension` seeds from). Every other script runs on a copy of that base, and
  `<stem>-update.sql` follows `<stem>-seed.sql`. A `<stem>-cleanup.sql` runs after both.
  What the running backend writes on its own (the
  baseline roles of REQ-DATA-002, so the stored roles too) and what the stack seeds through the REST
  API are not rebuilt; a script that reads such a row fails naming its statement.
- **Twice.** Each script is applied a second time, as a second test class applies it to the same
  stack.
- **Named failures.** A statement that fails, or an `INSERT` or `UPDATE` that changes no row on a
  script's first run, fails the test naming the script, the statement's position and its text.
- **The seeder's own statements.** Every statement `BackendSeeder` runs over JDBC beside the
  scripts is fixed text with bound values in `E2eSeedStatement`; none is written inline. Each runs
  once on a copy of the stack base, in declaration order, bound to the rows the statements before
  it wrote. A write changes one row, except the role grant and the two job-order writes, whose rows
  the base does not hold; a failure names the statement and its text.

**Acceptance**

- [x] Every E2E seed script applies to the migrated schema on the stack base, and again
  (`E2eSeedSchemaTest`).
- [x] A misspelled column, a write that changes no row and a script that cannot run twice each fail
  naming the script and the statement (`E2eSeedSchemaTest`, the proofs).
- [x] `E2eSeedScript` cuts a script as the stack's seeder does, a `;` inside a literal included
  (`E2eSeedScriptTest`).
- [x] Every statement of `E2eSeedStatement` runs on the stack base; a misspelled column and a write
  that misses its row each fail naming the statement (`E2eSeedSchemaTest`, the proofs).

**Enforced by:** `E2eSeedSchemaTest` (`:backend:test`) · `E2eSeedScriptTest` (`:test-support:test`)
· **Code:** `test-support/src/main/java/de/greluc/krt/profit/basetool/testsupport/e2e/` ·
`BackendSeeder` · `E2eStackExtension.bringUpAndSeed` · **Runbook:**
[`docs/e2e-test/README.md`](../e2e-test/README.md) · **Related:** REQ-OPS-057, REQ-DATA-051

### REQ-OPS-068 — E2E and monitoring inventories are generated from their sources

Each concrete E2E test class has one entry in its use case, role reference or diagnostic harness
reference. The [E2E overview](../e2e-test/README.md) is generated from those entries. Each active
alert in the monitored Prometheus and Loki rule files appears in the
[alert inventory](../../monitoring/alerts.md) with its rule summary. The
[operator handbook](../../monitoring/README.md) and [incident response notes](../../monitoring/incident-response.md)
own diagnosis, exceptions and recovery instructions.

**Acceptance**

- [x] The generated E2E overview matches the set of concrete E2E test classes. Missing, obsolete
  and duplicate class assignments fail the repository check.
- [x] Every active alert rule has a summary and one inventory entry. Each `LogStreamSilent` rule
  has its own stream label. Duplicate names, or duplicate streams for that alert, fail the check.
- [x] CI compares both checked-in inventories with their sources. Maintainers can regenerate the
  [E2E overview](../../.github/scripts/check_e2e_docs.py) and the
  [alert inventory](../../scripts/monitoring-alert-catalog.py) locally with `--write`.

### REQ-OPS-069 — The alert rule unit tests finish well inside the Container checks limit

**Status:** Accepted

`Container checks` is a required check of `repo-lint.yml` with a 20-minute limit, and its step
`prometheus-rules / Run alert rule unit tests` runs `promtool test rules` over every file of
`monitoring/prometheus/tests/`. promtool evaluates every rule a test file loads once per
`evaluation_interval`, from the start of each test group up to its latest `eval_time`, so a test
spanning a week at one minute evaluates its rule files ten thousand times. On 2026-12-02 the files
cost 33.5 million rule evaluations, the step took 10 to 18 minutes and a run was cancelled at the
limit (ADR-0434).

- **The cost of the unit tests is counted, not timed.** `scripts/check-promtool-test-cost.py` sums
  over every test file the evaluation steps of each group times the rules its `rule_files` load,
  and fails `Container checks` above a budget of 12 million rule evaluations, naming the costliest
  files. 12 million keep the step at about a third of the limit on the slowest runner measured.
- **A test evaluates no finer than its rule needs.** A file may raise `evaluation_interval` above
  the default `1m` when the interval divides every `eval_time` in it and the `for:` and
  `keep_firing_for:` of each alert it tests, and the tested alert reads no recorded series, unless
  the recording rule stands before the alert in the same rule group. The check that counts the cost
  fails on an interval that does not divide them. For an alert without `keep_firing_for:`, a silent
  result on that grid is silent on the one-minute grid, and an alert that fires on the one-minute
  grid fires on it. An alert that fires on the coarse grid need not fire on the fine one, because a
  gap between two grid points that resets `for:` is not seen. A silent check also pins `for:` only
  to within one grid step.
- **A file on a coarser grid than one minute also passes at 30 seconds**, production's interval,
  above all one whose alert has a `keep_firing_for:`.
- **Every test group sets its own input `interval:`**, which otherwise follows
  `evaluation_interval`. On a grid finer than that interval, a group whose alert reads an instant
  selector takes inputs at most 5 minutes apart, Prometheus' lookback, so that the selector finds a
  sample at every evaluation.
- **A test evaluates no longer than its rule needs.** A group that only waits for an age starts
  shortly before its check with `start_timestamp`, provided that its alert reads no range longer
  than the group. Cases of one alert over the same long timeline share a group, one label value per
  case, and the group asserts the exact set of firing alerts. A long group whose alert allows a
  coarse grid does not share a file with short ones that need a fine one.
- **The tests stay in `Container checks`**, so the required check keeps its name.

**Acceptance**

- [x] The check fails above the budget and names the costliest files; it counts the steps from
  the start of each group to its latest `eval_time`, `promql_expr_test` cases included, reads
  compound durations and rule-file globs, and fails on an unreadable duration, a missing rule file
  or an empty test directory instead of counting zero (`check-promtool-test-cost.test.sh`).
- [x] The check fails and names the file when its `evaluation_interval` does not divide an
  `eval_time` in it or the `for:` or `keep_firing_for:` of an alert it tests, and fails when the
  rule files hold no alert of the tested name (`check-promtool-test-cost.test.sh`).
- [x] The 38 test files that cost more than 100,000 rule evaluations each and whose alerts allow it
  evaluate at 2 to 60 minutes; the total falls from 33.5 to 8.0 million and all 142 files pass.
- [x] The seventeen files that evaluated at one hour against alerts whose `for:` or
  `keep_firing_for:` is shorter evaluate at 10 or 15 minutes on inputs 5 minutes apart. The fourteen
  one-domain audit files share one timeline in two files. Every silent case fails once its input
  is changed so that the alert should fire, every changed file also passes at 30 seconds, and the
  total is 8.6 million.
- [x] The rule tests of `main` cost 4.4 instead of 11.0 million rule evaluations with every case
  kept, and every file on a coarser grid than one minute also passes at 30 seconds. ADR-0434 names
  the broken rule variants the old and the new tests were compared on.
- [x] The unit-test step of `Container checks` takes at most a third of the 10.3 to 17.6 minutes it
  took on 2026-12-02: one run, 183 s.

**Enforced by:** `scripts/check-promtool-test-cost.py` + `.test.sh` (`repo-lint.yml`,
`Container checks` → `prometheus-rules / …`) · `monitoring/prometheus/tests/*_test.yml`
(`evaluation_interval`, per-group `interval`) · **Decision:**
[ADR-0434](../adr/0434-the-alert-rule-unit-tests-are-held-to-a-counted-cost-budget.md) ·
**Related:** REQ-OPS-044, REQ-OPS-066

### REQ-OPS-070 — Keycloak has an image of the project's own, on the Java 25 LTS

**Status:** Accepted

The official Keycloak image runs OpenJDK 21, which offers no hybrid post-quantum TLS group, so every
connection with Keycloak stays classical while the other internal hops prefer `X25519MLKEM768`
(REQ-SEC-093). Keycloak supports OpenJDK 25 as a runtime, and Temurin 25.0.5 offers
`X25519MLKEM768` first. `docker/keycloak-server/Dockerfile` builds the image that runs Keycloak there
(ADR-0443).

- **The distribution is upstream's, the runtime the project's.** The image copies `/opt/keycloak`
  from the `quay.io/keycloak/keycloak:<tag>@sha256:…` it pins, which REQ-OPS-040 holds to
  the catalog, and runs it on the JRE of a pinned `eclipse-temurin:25-jre-ubi10-minimal`. The JRE
  stays on the Java 25 LTS that Keycloak supports; the applications run Java 27 (ADR-0398).
  Check the distribution version on both target architectures when its index digest changes.
  A UBI recipe refresh takes effect in the runtime only through the reviewed base pair (REQ-OPS-085).
- **A bundled library with a fixed finding is replaced.** When the newest Keycloak release bundles a
  library with a fixed HIGH or CRITICAL finding, the image replaces that jar with a fixed release of
  the same package set from Maven Central, pinned by SHA-256 and under the shipped file name, and the
  build fails once the distribution ships another file there (ADR-0443 Amendment 1). Today no jar is
  replaced: Keycloak 26.8.4 ships Guava 33.7.2, the release that fixes CVE-2026-102554.
- **The operating system is UBI 10 Micro** (`registry.access.redhat.com/ubi10-micro`, pinned) plus
  only what `kc.sh` calls beyond it: `grep`, `sed`, `findutils` and `glibc-langpack-en`, installed
  from the pinned UBI 10 image into the micro root after that root is upgraded to the UBI 10
  repositories' current packages. The dedicated base pipeline signs the resulting micro root
  for both architectures. Once bootstrapped, the server and sandbox take that root by approved
  digest (REQ-OPS-085). The image carries no package manager and no download tool
  (`microdnf`, `dnf`, `yum`, `rpm`, `curl`, `wget`, `openssl`).
- **It runs like the official image**: user `1000` with group `0`, `/opt/keycloak` with upstream's
  owners and modes, `LANG=en_US.UTF-8`, `KC_RUN_IN_CONTAINER=true` (so `kc.sh` sizes the heap from
  the container's limit), entrypoint `/opt/keycloak/bin/kc.sh` and ports 8080, 8443 and 9000. The
  mounts, flags and health probes of the Keycloak service apply unchanged.
- **One Dockerfile, two targets.** `runtime`, the last stage and so the default, is the server
  image. `sandbox` builds on it and adds the provider JAR built from source, the theme, the sandbox
  realm and the start-dev guard; it is `basetool-sandbox-keycloak` (REQ-XCH-029) and the E2E stack's
  Keycloak, so E2E runs every sign-in flow on the server image's runtime.
- **Every change to the image is proven.** `scripts/check-keycloak-image.sh` builds the runtime
  target and fails when it does not run `kc.sh` as `1000:0` with `KC_RUN_IN_CONTAINER=true`, runs a
  JDK older than 25.0.5, carries one of the tools above, does not negotiate `X25519MLKEM768` with a
  client that offers that group alone on its HTTPS and its management port, or does not fall back
  to X25519 for a client without it. `keycloak-image.yml` runs it on `linux/amd64` and `linux/arm64`
  for every change to the Dockerfile, the check or its TLS material.
- **Dependabot proposes the base updates** of that directory: digest and version updates of the
  Keycloak distribution (a new minor waits for the catalog, REQ-OPS-040), digest and patch updates
  of the Temurin, UBI 10 and UBI 10 Micro pins, but no Temurin major.
- **It is a release artifact.** `release-images.yml` builds the `runtime` target as
  `ghcr.io/<namespace>/basetool-keycloak` for `linux/amd64` and `linux/arm64`, labels it with the
  Keycloak line it carries (`de.greluc.krt.profit.basetool.keycloak.line`), scans and signs it, and
  rebuilds it only when its own inputs change, on a release commit or after 7 days (REQ-OPS-021).
  `promote.yml` and `promote-testing.yml` move it with the other five artifacts of one release
  (REQ-OPS-036), and `promote.yml` gates it on its scan (REQ-OPS-024).
- **The host runs it by digest.** `docker-compose.yml` and `quadlet/systemd/keycloak.container`
  name `basetool-keycloak` by the release tag; `deploy.sh` resolves the target's Keycloak digest,
  verifies its signature, pins the unit to it like the app images and rolls the pin back with them.
  It refuses a unit that names `basetool-keycloak` when the target has no resolvable Keycloak image,
  so the tag is never pulled unverified, and gates a change of the Keycloak line (REQ-OPS-006). One
  failed lookup is no missing image: a run waits it out for `BASETOOL_MIXED_RELEASE_GRACE` like a mixed
  set (REQ-OPS-036), with `keycloak-unresolved.since` as its record, changes nothing, exits 0 and stamps
  no failure. When the same set stays without the image for longer, the run fails and stamps
  `basetool_deploy_last_failure_timestamp`. `--install-only` and `--reapply` are refused at once
  (REQ-OPS-075).
- **The daily runtime-image scan covers it**: `vulnerability-scan.yml` scans the `:stable` the
  Keycloak unit names, once it has been published.

**Acceptance**

- [x] The runtime image runs Temurin 25.0.5.1 as `1000:0` on UBI 10 Micro with four packages added
  and none of the listed tools, and its `/opt/keycloak` matches the owners and modes of
  `quay.io/keycloak/keycloak:26.8`. *`scripts/check-keycloak-image.sh`; compared on 2026-12-09.*
- [x] Keycloak in the image negotiates `X25519MLKEM768` on ports 8443 and 9000 with a client that
  offers it alone and falls back to X25519; the same proof against the official image fails,
  because it refuses a client that offers `X25519MLKEM768` alone. *`scripts/check-keycloak-image.sh`,
  run against both on 2026-12-09.*
- [ ] The E2E suite passes on the `sandbox` target.
- [ ] `release-images.yml` publishes and signs the image, and the production Keycloak service runs
  it from the compose file and the Quadlet unit.
- [x] `deploy.sh` verifies, pins, pulls and rolls back the Keycloak image with the app images,
  records it as the sixth field of `last-deployed.digests`, refuses a unit naming it without a
  resolvable target image, and gates a change of its Keycloak line. *`scripts/deploy.test.sh`
  (`scenario_keycloak_*`).*
- [x] `check-keycloak-version.py` fails when the compose file or the unit runs anything but
  `basetool-keycloak`. *`--selftest`, rule E.*
- [x] The runtime image carries Guava 33.8.0 under the shipped Guava file name, Trivy reports no
  HIGH or CRITICAL finding for it while it reports CVE-2026-102554 for the official image, and the
  image still passes `scripts/check-keycloak-image.sh`. *Built and scanned on 2026-12-10.*

**Enforced by:** `docker/keycloak-server/Dockerfile` · `scripts/check-keycloak-image.sh`
(`.github/workflows/keycloak-image.yml`) · `.github/dependabot.yml` (`/docker/keycloak-server`) ·
`.github/workflows/release-images.yml` · `.github/workflows/promote.yml` ·
`.github/workflows/promote-testing.yml` · `scripts/deploy.sh` · `scripts/check-keycloak-version.py`
(`keycloak-version`) · `.github/workflows/vulnerability-scan.yml` · **Runbook:**
`docs/deployment.md` → *Stateful-infra upgrades* ·
**Decision:** [ADR-0443](../adr/0443-keycloak-runs-on-an-image-of-our-own-on-the-java-25-lts.md) ·
**Related:** REQ-SEC-093, REQ-OPS-035, REQ-OPS-040, REQ-UI-021, REQ-XCH-029

### REQ-OPS-071 — Chosen Error Prone checks fail the build

**Status:** Accepted

Error Prone runs on the backend's `compileJava` (ADR-0237). A warning that does not fail the build
lets a finding in agent-written code pass CI unnoticed. Checks whose findings are always worth
fixing and that the code base is free of fail the build as errors, and every remaining warning of
the main sources fails it through `-Werror` (ADR-0444).

- **The listed checks are errors.** `basetool.errorprone-conventions` sets `ExposedPrivateType`,
  `InvalidParam`, `JdkObsolete`, `MissingCasesInEnumSwitch`, `ModifyCollectionInEnhancedForLoop`,
  `NonAtomicVolatileUpdate`, `StringCaseLocaleUsage` and `StringSplitter` to `ERROR`, beside
  NullAway.
- **The list only grows.** A check joins once the code base has no finding of it; it leaves only by
  a new decision.
- **Every other compile warning fails the build too.** The backend's `compileJava` runs with
  `-Werror`: javac's `deprecation`, `removal` and `unchecked` warnings and every Error Prone check
  at warning severity. A deprecated API is replaced, not suppressed.
- **No Error Prone or NullAway check is suppressed in the code.** A check that is wrong for the code
  base is switched off in the build script with its reason in an ADR (ADR-0237 decision 3);
  `MultipleNullnessAnnotations` is, because it reads Bean Validation's `@NotNull` as a nullness
  annotation.

**Acceptance**

- [x] A full recompile of the backend (`--rerun`) reports no Error Prone finding and no javac
  warning; the JWK-set decoder fetches through `RestClientJwkSetSource` instead of a `RestTemplate`.
- [x] A planted class with `toLowerCase()`, `counter++` on a `volatile` field and `remove` inside a
  for-each loop over the same list fails `:backend:compileJava` with three errors.
- [x] No `@SuppressWarnings` in `backend/src/main` names an Error Prone or NullAway check.
- [x] `-Werror` for the backend: a planted `new RestTemplate()` (`[removal]`) and a planted `==`
  between two `String`s (Error Prone's `ReferenceEquality`, a warning) each fail
  `:backend:compileJava`.

**Enforced by:** `build-logic/src/main/kotlin/basetool.errorprone-conventions.gradle.kts`
(`errorChecks`, `-Werror`) · **Decision:**
[ADR-0444](../adr/0444-chosen-error-prone-checks-fail-the-build.md) · **Related:** REQ-OPS-038,
REQ-OPS-046

### REQ-OPS-072 — Tests wait for conditions, not for a fixed time

**Status:** Accepted

A test that sleeps guesses how long the code under test needs: on a loaded runner the guess is too
short and the test flakes, on an idle one it wastes the time. On 2026-12-10 the test sources held
46 fixed-time waits in 36 files and nothing stopped the next one.

- **A test waits through Awaitility** for the condition it needs, with a bound and an alias that
  names what it waits for; "nothing happens" is a `during` window. Redis subscriptions are live
  once `RedisSubscriptions.awaitLive` (test-support) sees them on the server.
- **A fixed-time wait fails `repo-lint.yml`.** `scripts/check-test-sleeps.py` scans every tracked
  Java file under `src/test` and `src/e2e` and the `test-support` library for `Thread.sleep`,
  `TimeUnit.*.sleep`, a statically imported unit's `sleep` and `LockSupport.park*`, with comments
  and string literals blanked.
- **A wait that is the behaviour under test is listed** in `config/test-sleeps.txt`: the file, the
  number of waits it may hold and the reason. The list only shrinks: more waits than listed, fewer,
  a file that is gone, a line without a reason or a count below one all fail.
- **The scan fails instead of going quiet** when it finds fewer than 2,500 test sources
  (REQ-OPS-038).

**Acceptance**

- [x] The self-test proves every failure mode: each wait form, a static import, a wait inside a
  comment or string that does not count, a count above and below the listed one, a stale line, a
  duplicate, a missing reason and the selection floor.
- [x] 34 waits in 25 files are conditions through Awaitility; 12 waits in 11 files are listed with
  their reason, and the check passes on the repository.
- [ ] The converted tests pass in CI on the pull request.

**Enforced by:** `scripts/check-test-sleeps.py` (`repo-lint.yml`, `Repository gates` →
`test-sleeps / …`) · `config/test-sleeps.txt` · **Related:** REQ-OPS-038

### REQ-OPS-073 — A fix's regression test fails before the fix

**Status:** Accepted

A regression test that passes with and without the fix proves nothing. Every fix ships with a test
that fails on the code before the fix, and CI says on the pull request whether it does.

- **A fix** is a pull request whose title is a Conventional Commit of type `fix` or that adds a
  `changelog.d` fragment under `### Fixed`.
- **`fail-before.yml`** runs the fix's added or changed concrete test classes of `src/test/java` at
  the head, then in a scratch worktree where every file the pull request changed outside the test
  source sets is reset to the merge base and every file it added there is removed. At least one
  class that passes at the head must fail there.
- **The verdict** — `fails-before`, `passes-before`, `inconclusive`, `no-test` or `not-a-fix` — is
  written to the job summary; `passes-before` and `no-test` raise a warning annotation. The job
  stays green until a decision makes it blocking.
- **Classes that start a Spring Boot context or a container**, on the class or a superclass, are
  listed and not run; a class that fails at the head or does not compile before the fix is
  inconclusive, never a pass. A class without a result before the fix runs once more alone, with
  the other selected classes of its module set back to the merge base.
- **A run whose time is up still ends with a summary.** The single runs stop at the first class
  that fails before the fix, since that settles the verdict. A time budget well below the job's
  `timeout-minutes` (`--budget-minutes`) covers all test runs. A class left out for either reason
  shows as `not-run`. When the budget ends with no class failing before the fix, the verdict is
  `inconclusive`, never `passes-before`. The summary says that the
  budget ran out and for how many classes. If no class with a finished check had a result before
  the fix, it says that as well.

**Acceptance**

- [x] The self-test proves the fix detection by title and fragment, the class selection, the
  context markers through superclasses, the revert of changed, deleted and added files and the
  setting aside of test classes in a real scratch worktree, and every verdict.
- [x] Run on historical fixes, the check reports `fails-before` for #3916 and #3918, both only
  through the single-class rerun, and `inconclusive` for #3935, whose tests call methods the fix
  changed from `void` to `boolean`.
- [x] The self-test proves that the single runs stop at the first class that fails before the fix
  and when the time is up, that a run is cut when its time is up and its classes count as not run,
  that a half-written report says nothing about its class, that a class left out never leads to
  `passes-before`, that the summary is written and says why the verdict is open, and that the
  budget in `fail-before.yml` stays at least ten minutes below the job's timeout.
- [ ] After a period of informative runs, a decision makes `passes-before` fail the job.

**Enforced by:** `scripts/ci-fail-before.py` (`fail-before.yml`; self-test in `repo-lint.yml`,
`Repository gates` → `fail-before / …`) · **Decision:**
[ADR-0445](../adr/0445-a-fix-is-checked-against-the-code-before-the-fix.md) · **Related:**
REQ-OPS-037

### REQ-OPS-074 — CI does each piece of work once, and only `main` writes the shared caches

**Status:** Accepted

The organisation has 20 concurrent runners and one repository has 10 GB of Actions caches. A job that
repeats work, or a cache entry nobody restores, is paid for by every open pull request (ADR-0499).

- **The build runs in three parallel jobs and a following one**, which together run every task of
  `./gradlew build`: part 1 of the backend's tests; part 2 of them with all other checks of the
  backend; `build -x :backend:build`, which also fetches the exchange baseline and checks the SBOMs
  and the git-less configuration cache; and then the coverage of the backend. A task that one job
  leaves out is named by another one.
- **Every backend test class runs in exactly one part** (ADR-0502). `-PbackendTestParts=<n>` replaces
  `:backend:test` by `testPart1` to `testPart<n>`, and `TestShardFilter` keeps a class when the hash of
  its top-level class name selects the part (REQ-OPS-066). The following job compares the results of all
  parts with `testInventory`, a dry run of the unsplit suite, and checks the module's coverage floors
  against the execution data of all parts. That data is kept for one day; after that only a full re-run
  of the workflow helps. Without the property `:backend:test` runs the whole suite.
- **`Build, Test & Lint` judges them.** It runs whatever the result of the jobs it needs and fails
  unless the build jobs of its event succeeded, because GitHub counts a skipped required job as
  passed.
- **A push to `main` takes over the merge group's work.** It restores the build-cache entries the
  successful merge-group run of the same commit uploaded and runs the full `./gradlew build`.
  The lookup checks the repository, event and commit again before downloading any artifact. Without
  such a run it builds everything itself. Only the protected cache job may take 120 minutes.
  Even with a partial cache, its full build runs projects sequentially with at most two Gradle
  workers. Split jobs keep their own limits. Each resource sample reports only elapsed seconds,
  available memory, free swap, free workspace capacity and the kernel OOM kill count where
  available. Missing observations cannot change the build result (ADR-0521).
- **Only the protected `main` push writes the Gradle caches** and receives `GRADLE_ENCRYPTION_KEY`
  for encrypted configuration-cache entries. Other jobs can read dependencies and task outputs
  without receiving the key. A job that disables the cache neither restores nor saves it. The workflow
  `cache-janitor.yml` keeps the newest `gradle-home-` entry per runner platform with the bundles it
  refers to. It also runs after every CodeQL run, because GitHub's Code Quality analysis saves a
  dependency cache of 1.2 GB on each push to a pull request and this repository cannot turn that
  off. Playwright browsers are saved on `main` only. Workflows invoke `setup-jdk-gradle` or
  `gradle/actions/setup-gradle` directly. Nesting either in another composite action can lose
  the read-only setting in the cache post step (`repo-lint.yml`).
- **What a pull request and its merge group already checked is not repeated on the push.** Repo Lint
  runs nightly instead and opens an issue when it fails; the vulnerability scan runs daily and on a
  push that changes a dependency file (REQ-OPS-054).
- **The frontend license test reads the actual boot archive.** Its archive input to the test
  cache is the sorted list of packaged `BOOT-INF/lib/*.jar` names, retaining duplicates. Build
  timestamps and archive paths do not change that list. Normal test classes, classpath and
  resource inputs still participate in the cache key (ADR-0423).
- **A pull request builds only the sandbox images its files go into, for amd64.** A push to `main`, a
  release tag and a change of the build definition build all of them for both architectures.
  Changes under `docker/app/` select all three application sandboxes, and a change to the
  Keycloak build context selects its sandbox. A combined base pin update checks both sets.
  Both internal and fork pull requests run the shared sandbox checks with a read-only token.
  Package writers require protected `main` or a protected release tag verified against `main`.

**Acceptance**

- [x] Dry runs of the jobs together list every task a dry run of `./gradlew build` lists.
- [x] `check_ci_build_jobs.py` fails when a job runs other tasks than this split gives it, when a build job
  or one of its steps can be skipped or may fail, and when the required check does not compare the
  result of every build job.
- [x] `check_test_parts.py` fails when a test class ran in no part or in two, and when a part left no
  results or no execution data.
- [x] On a pull request both backend jobs finish under 30 minutes, and their parts report the full test
  count together.
- [x] `scripts/check-frontend-test-cache.py` reuses the license test across archive metadata
  changes and detects both unexpected and missing libraries in rebuilt archives.
- [x] `sandbox_image_plan.py --selftest` covers each path group, the build definition and an unknown
  path, which plans every image.
- [x] `prune_gradle_caches.py --selftest` drops the home entry of a job that no longer writes one.
- [x] The cache tests check every workflow's Gradle setup and reject handoffs from a pull request,
  another repository, another commit or a failed merge group.
- [x] Cache tests check the time limits, the worker cap, the unmodified split build arguments and
  the Gradle result on both success and failure, including when observations are unavailable.
- [ ] A pull request whose backend build fails has a failed `Build, Test & Lint`.
- [ ] The push run after a queued merge reports the entries it took over and runs no test the merge
  group ran.
- [ ] The Actions caches stay below 10 GB for a week after the change.

**Enforced by:** `.github/workflows/ci.yml` · `.github/actions/gradle-checks` ·
`.github/scripts/check_ci_build_jobs.py` · `.github/scripts/check_test_parts.py` ·
`.github/scripts/test_gradle_cache.py` · `.github/scripts/test_take_over_build_cache.sh` ·
`.github/scripts/main-cache.init.gradle.kts` · `.github/scripts/test_main_cache.py` ·
`.github/scripts/build_resources.py` · `build-logic`
(`basetool.test-parts-conventions`) ·
`backend/src/test/resources/META-INF/services/org.junit.platform.launcher.PostDiscoveryFilter` ·
`.github/scripts/take_over_build_cache.sh` · `.github/actions/setup-jdk-gradle` ·
`.github/actions/cache-playwright-browsers` · `.github/scripts/prune_gradle_caches.py` ·
`.github/scripts/sandbox_image_plan.py` · **Decision:**
[ADR-0499](../adr/0499-the-build-runs-in-two-jobs-and-only-ci-on-main-writes-the-gradle-caches.md),
[ADR-0502](../adr/0502-the-backends-tests-run-in-two-parallel-jobs.md),
[ADR-0521](../adr/0521-bounded-main-build.md) ·
**Related:** REQ-OPS-027, REQ-OPS-041, REQ-OPS-044, REQ-OPS-049, REQ-OPS-054, REQ-OPS-066

### REQ-OPS-075 — A release can be installed without starting it

**Status:** Accepted

A restore puts the databases back between the installation of a release and its first start.
`deploy.sh --install-only`, with `--tag <ref>` or for `:stable`, does everything a deploy does up to the
start: it resolves and verifies the release (REQ-OPS-015), pulls its images, installs its
configuration, units, provider JAR and digest pin, and makes systemd read the units. It starts,
restarts and rolls back nothing. The only unit it stops is one the release retires (REQ-OPS-004).

- **Refused, with nothing changed and exit 1**, while `frontend`, `ingest`, `backend`,
  `backend-migrate` or `keycloak` is not stopped, while another run holds the deploy lock, together with
  `--reapply`, and when the config bundle or the provider JAR of the tag does not resolve.
- **The gates of a deploy hold**: signatures, one release, the host scripts, the Keycloak line and the
  stateful-infra pins; the last three yield to `--force`. A set that is not one release is refused with
  exit 1 at once, without the waiting time of a tick. The bad-digest backoff does not hold it back,
  because nothing is started; its record stays.
- **`last-deployed.digests` names the installed release** afterwards. Installing the release it already
  names rotates no rollback anchor; any other release rotates them like a deploy.
- **`install-only.hold` exists from the first change until `--reapply` has passed the health gate.** An
  installation that is refused before it changes anything does not create it. While it exists, only
  `--reapply`, `--install-only` and `--check-only` run:
  - a run without options, which is the timer's, contacts and changes nothing and exits 0;
  - every other run, `--force` and a `--tag` without `--install-only` included, is refused with exit 1
    before anything is contacted. The databases may be empty or half restored, so exactly one `deploy.sh`
    command starts the release, and another release is installed first;
  - `container-cleanup.sh` removes nothing and stamps no success, since no container uses the images and
    networks of the installed release yet.

  The hold binds these scripts, not systemd: a reboot starts the installed units, and the operator stops
  them again ([`docs/backup.md`](../backup.md) → *Restoring*).
- **`deploy.sh --reapply` applies the installed release** behind the health gate and removes the hold. A
  unit that ran on while its definition changed is restarted by it. The hold lists such a unit as soon
  as it is re-defined, so an installation that failed halfway and was repeated loses none.
- **A refusal or failure names the command that repeats the run**, and promises no automatic retry while
  the hold exists or for an installation.
- **No metric of a deploy outcome or of a healthy stack is written** by a successful installation.
- **A refusal reports no failure.** When a gate an operator can answer (one release, the host scripts, the
  Keycloak line, the stateful-infra pins, the pre-flight checks, an unreadable hold) refuses
  `--install-only` or `--reapply`, nothing was changed, and no metric, backoff or gate marker is written.
  A signature that does not verify and a step that fails are failures and stamp
  `basetool_deploy_last_failure_timestamp` (`DeployFailed`), a failed `--reapply` step
  `basetool_deploy_last_health_restart_failed_timestamp` instead (REQ-OPS-003). A completed `--reapply`
  ends a `DeployFailed` of the installed release or of an `--install-only`. It leaves the one of another
  release (REQ-OPS-003) and a recorded rollback alone.
  **Exception: `basetool_host_scripts_drift`.** Every comparison with a release's host scripts reports its
  result, also when the run is refused for it, because it describes the host and not the run.
- **A failed installation** puts the files of the release before back like any failure before the gate
  (REQ-OPS-003), starts nothing and leaves the hold. **Exception: the release the host already records.**
  What was applied of it stays, since it is that release, and the log says so. It stamps `DeployFailed`,
  records no failed re-apply and does not stamp `DeployHealthRestartFailing`, because the applications are
  stopped on purpose.
- **The advice to install a release's host scripts** is not logged by `--install-only` nor while the hold
  exists: the scripts of an older release know no hold.
- **A restore can be given up**: after a failed installation with `--reapply`, after a successful one by
  installing the release wanted and then `--reapply`. Once a database has been replaced, the deletions made
  since the snapshot are re-applied before that (REQ-DATA-048).

**Acceptance**

- [x] After `--tag <ref> --install-only` the images, configuration, units, provider JAR and pin are the
  release's, the record names it, and no unit was started, restarted or stopped.
- [x] The next run without options changes nothing, whether `:stable` names the installed release or
  another one.
- [x] `--reapply` then starts the stopped services once, restarts a running unit whose definition
  changed, stamps the healthy heartbeat and removes the hold.
- [x] While the hold exists, `--force` and `--tag <ref>` are refused with exit 1 before the registry is
  contacted, `--tag <ref> --install-only` installs another release, and the cleanup removes nothing.
- [x] `--reapply` restarts a running unit whose definition changed in a first installation that failed
  and was then repeated.
- [x] An installation refused for other host scripts, a missing mount source, another database image or a
  mixed release exits 1, changes nothing, leaves no hold and stamps no failure; so does `--reapply`
  refused for other host scripts or an unreadable hold.
- [x] A failed installation of the recorded release keeps what it applied and stamps a failed deploy, not
  a failed restart.
- [x] After a failed installation of another release `--reapply` starts the release before, ends the hold
  and ends `DeployFailed`, unless another release's failure was reported before the installation.
- [x] An installation refused for a directory the config apply cannot write, or for a Keycloak image that
  does not resolve, stamps no failure and records no backoff.
- [x] The cleanup also removes nothing when the hold appears while it waits for the user manager.
- [x] A host without any release gets its units and pins.
- [x] The installation is refused as listed above, and `--check-only --install-only` verifies the release
  under a running stack.

**Enforced by:** `scripts/deploy.sh` · `scripts/lib/deploy-install-only.sh` · `scripts/container-cleanup.sh` ·
`scripts/deploy.test.sh` (`scenario_install_only_*`) · `scripts/container-runtime.test.sh` · **Decision:**
[ADR-0500](../adr/0500-a-release-can-be-installed-without-starting-it.md) · **Runbook:**
[`docs/backup.md`](../backup.md) → *Restoring*, `docs/deployment.md` → *Manual deploy, rollback and checks*

### REQ-OPS-076 — The build runs every Node test

**Status:** Accepted

A Node test of the frontend is a file that Gradle runs only when the build script names it. A file nobody
names is green on the machine of its author and never runs in CI, and nothing says so.

- **Every `frontend/scripts/*.test.mjs` has a task**, registered through `registerNodeScriptTest` in
  `frontend/build.gradle.kts`, and **`:frontend:check` depends on that task**.
- **A test without either fails `repo-lint.yml`.** `scripts/check-node-tests.py` compares the tracked
  test files with the build script and names each file that has no task and each task that `check` leaves
  out. A file that is only the input of another test, or a name in a comment, does not count.
- **The check fails instead of going quiet** when it finds fewer than 170 test files (REQ-OPS-038).

**Acceptance**

- [x] The self-test proves every failure mode: a file without a task, one that is only an input, a task
  outside `check`, a task or a registration in a comment, a registration kept in no `val`, and the
  selection floor.
- [x] The check names each Node test that has no task, and passes once all of them have one.

**Enforced by:** `scripts/check-node-tests.py` (`repo-lint.yml`, `Repository gates` →
`node-tests / …`) · **Related:** REQ-OPS-037, REQ-OPS-038

### REQ-OPS-077 — CI separates dependency execution, maintenance writes and release authority

1. **Proposals.** Unprivileged jobs can propose data. They receive no App credential, writable
   shared Gradle cache or OIDC permission. A fresh runner checks out the protected commit, reads
   only the expected data from this run and validates the proposed change before writing. It
   executes no candidate script or tool. Recheck the main tip and any PR head before committing.
2. **Maintenance.** Only the maintenance jobs of `dependabot-compose.yml`, `refresh-versions.yml`,
   `native-tool-updates.yml`, `base-images.yml` and `release-prepare.yml` can authenticate as
   `basetool-maintenance`. Only the base proposal job may use the maintenance environment in
   `base-images.yml`. Build and signing jobs use separate package permissions (REQ-OPS-085).
   Require the protected main branch, the maintenance environment and a matching workflow and
   event policy. Scope the App to this repository, with no tag bypass. Commit with a matching
   sign-off and a GitHub signature. Reject missing configuration or unexpected identities.
   Isolate each Compose proposal from other PRs. Record the version proposal branch before
   resolution and condition its update or deletion on that same head.
3. **Tagging.** Only the checkout-free tag job of `release-publish.yml` may use the release App
   credential, in the main-only release environment after a confirmed release PR merge.
   A confirmed release without branch protection fails before authorization. Publication and
   attestation run separately. Resolve lightweight and annotated tags to the expected merge.
   Only a successful lookup without the exact version ref permits creation. Keep the verified
   tag object ID for publication.
   Require the same tag object at publication and refuse implicit tag creation.
4. **Evidence.** Report errors through the workflow conclusion. The required `Repository gates`
   job checks the permissions boundary and validates proposal inputs.

**Acceptance**

- [ ] Off-branch jobs cannot authenticate. A changed PR head, unrelated path or modified catalog
      value cannot become a maintenance commit.
- [ ] A release tag can be created by the release identity alone among automated writers.
- [ ] Exercise the deployment settings and verification checklist in the
      [CI runbook](../ci-trust.md) after changing an identity or environment.

**Related:** REQ-OPS-023, 035 and 059 · [ADR-0507](../adr/0507-ci-trust-boundaries.md)

### REQ-OPS-078 — Sign and publish exactly the selected release indexes

Each new service build uploads its per-platform Buildx digest. Trivy scans that immutable
reference on its intended platform (REQ-OPS-021). The assembly job checks the single-platform
indexes and takes the merged index digest from the Buildx result descriptor. It verifies
that the selected index contains exactly those two runtime manifests and their matching
BuildKit evidence. Both the digests and positive integer byte sizes must match. The `:assembly` tag
is a write target only. No job reads it to select an index.

Both bundle jobs push by digest and inspect the contents of both platforms at that build
output. Reuse requires the exact digest selected by the verified plan, including a main
signature from the selected source commit. All six indexes must contain one runtime
manifest and matching BuildKit evidence for each of Linux amd64 and arm64. The platform
configs must agree on their source revision. New builds must name the current commit.

**Acceptance**

- [ ] Missing, duplicate, malformed or changed platform descriptors, evidence subjects,
      inconsistent revisions and an incomplete build or reuse matrix prevent signing.
- [ ] Only the checkout-free `sign` job has signing and attestation rights. It receives
      the validated digest map after all applicable build, scan and assembly steps pass.
- [ ] Publication starts only after all six signatures and GitHub attestations succeed.
      Every release and promotion tag operation checks the Buildx result and reads the
      destination back against the selected digest. A mismatch fails the run.
- [ ] Review the selected indexes and scanned platform digests in the assembly summary.
      Follow the [release checks](../deployment.md#release-index-verification) for retries.

**Enforced by** [Release Images](../../.github/workflows/release-images.yml),
[release index tests](../../.github/scripts/test_release_index.py) and
[tag publication tests](../../.github/actions/retag-verified-digest/retag.test.sh).
See [ADR-0508](../adr/0508-release-index-identity.md).

### REQ-OPS-084 — Limit egress during signing and publication

Use a job-specific destination policy for image and controller signing, runtime base
signing and proposals, release tagging, publication and promotion.
Fetch pinned tools and inputs before the protected operation.
Keep raw destinations local. The policy must collect no payloads, arguments or headers
and must send no telemetry to another service.

**Acceptance**

- [ ] Report packet deltas for each guarded operation in workflow order. Use only a fixed
      destination category, IP family and port class. Keep cumulative enforcement counters
      intact. A missing interval, decreasing counter or unclassified packet disqualifies
      the entire trial (`test_interval_deltas_keep_earlier_unknown_traffic_and_redact_input`).
- [ ] Report setup failures by fixed category for resolver configuration, endpoint
      validation, lookup failure, timeout, empty or rejected responses and rule installation.
      Classify the first rejected address by enrolled service, family and fixed reason in
      report mode. Reject mixed answers before installing rules. Keep enforcement strict.
      Do not add queries or emit raw diagnostics
      (`test_setup_failure_classes_are_fixed_and_need_no_new_lookups`,
      `test_rejected_answers_identify_only_service_family_and_reason`).
- [ ] In report mode classify a rejected loopback answer at setup or a boundary by
      exact local hosts-file match and response composition. Use only a bounded local
      read and the existing answer. Preserve rejection even when the file is unavailable.
      Never publish names, addresses or file contents. Keep enforcement independent of
      the diagnostic (`test_loopback_setup_checks_only_the_local_mapping_and_existing_answer`,
      `test_boundary_loopback_is_redacted_and_disqualifies_observation`).
- [ ] At report setup, classify local resolver configuration and bracket only the
      first attempt for each enrolled GitHub lookup with optional local cache statistics.
      Use fixed classes, bound additional file reads and set a one-second timeout per
      statistics read. Never activate services, add DNS queries, grant access from
      diagnostic data or infer upstream filtering from shared counters. Missing
      evidence stays unknown. Keep enforcement and boundary checks independent
      (`test_setup_classifies_existing_lookup_without_changing_rejection`,
      `test_cache_activity_covers_only_the_first_attempt`,
      `test_enforcement_and_boundaries_do_not_inspect_resolver_context`).
- [ ] During report setup only, retry the same lookup once per job on `EAI_AGAIN`.
      Wait at most three additional seconds. Preserve all address checks and reject
      incomplete setup. Enforcement and boundary comparisons never retry
      (`test_setup_retries_only_the_temporarily_failed_host`).
- [ ] In report mode re-resolve only enrolled services through the runner resolver at
      each operation boundary. Compare with the installed grants in memory. Report only
      fixed change counts by service and IP family and coarse failure categories.
      Distinguish added and removed addresses from changes in service assignment
      (`test_reassignment_is_distinct_from_an_address_outside_the_snapshot`). Bound the comparison
      time, reject incomplete trials, preserve cleanup and never expand grants or
      infer peer identity (`test_partial_report_invalidates_the_trial_but_keeps_counts_and_cleanup`).
- [ ] Report by default. A separate per-job operator approval must identify a successful
      main trial of the same policy with no unknown traffic. Signing and testing promotion
      require exactly one successful marker per expected module. Synchronizing testing
      requires a successful tag move. Creating a release tag and publishing a verified
      draft each require their own completed write. A skipped write cannot qualify.
- [ ] Verify the raw index against the attested digest during each protected signing
      step on `main` and tags. Require a successful read and check for the trial marker.
      Only release tag pushes stage and upload index evidence after cleanup.
- [ ] Install the pinned Cosign release once per promotion job, before the guard or
      verify-only operation. Allow promotion and base proposals to refresh cached TUF
      metadata without granting either job access to signing services. Base proposals
      verify signatures and can qualify without signing traffic.
- [ ] Restrict new runner-user connections on both IP families to the reviewed destinations
      and necessary local services when approved. A missing proof or failed installation
      then stops the protected operation.
- [ ] Exercise allowed and unexpected destinations, missing instrumentation, incomplete
      evidence and rollback offline. Require a valid resolver and readable counters for
      both IP families. In report mode, warn on missing observation data and disqualify
      the trial. In enforcement mode, fail the job. Always request cleanup, even after a
      failed step. A cleanup error is fatal in either mode.
- [ ] Publish only bounded category counts and status. Record activation and rollback
      separately from a code change.

**Enforced by** [runner policy](../../.github/scripts/ci_egress.py) and
[offline fixtures](../../.github/scripts/test_ci_egress.py) in Repo lint.
See [ADR-0516](../adr/0516-runner-egress.md) and the [runbook](../ci-egress.md).

### REQ-OPS-085 — Reviewed, signed runtime bases

**Status:** Accepted

Build the Alpine JRE and UBI Micro root independently from pinned upstream stages
([ADR-0517](../adr/0517-reviewed-runtime-bases.md)). Only the dedicated refresh targets may
update OS packages. During bootstrap the application and Keycloak builds use the same local
targets until both public base packages are available and the first signed pin PR is merged.
After adoption, require the exact pair in `docker/base-images.json` in the Dockerfiles and
reject a return to bootstrap. Retain the previous verified pair for review-based rollback.

- GitHub Actions probes both architectures of both bases daily. Rebuild on fixed HIGH or
  CRITICAL findings, upstream input changes, explicit urgent dispatch, bootstrap or weekly
  renewal. Target a review PR within 24 hours of a critical fix becoming available. Require
  owner review and the usual merge checks. No autonomous merge, release or deployment.
- The daily probe and platform scans share one pinned `aquasecurity/setup-trivy` step
  (REQ-OPS-034). Install the same explicit Trivy version in both jobs using the default
  installation directory with binary caching disabled.
- Verify nonempty package inventories, CycloneDX SBOMs and clean fixed HIGH/CRITICAL scans
  per platform. Bind their checksums, both image indexes, the four exact platform digests,
  build revision and issue time in the signed record. Verify the protected main workflow
  identity before proposing or trusting the pins.
- Require a newly selected pair to match the package recipes of the merged checkout. An unchanged
  pair permits a recipe update, and an explicit rollback can restore the previous verified pair.
- Warn at seven days. After fourteen days block new image publication with stale bases. Decide
  superseded runs first (REQ-OPS-021). Check the original deadline again before each publishing
  step, including re-tagging and partial reruns. Age must never bar a PR, merge, refresh or
  recovery. Report age, proposal and failure on GitHub. See the [runbook](../runtime-bases.md)
  for recovery, signal ownership and the drill.

**Acceptance**

- [ ] Verify deterministic consumption, complete platform coverage, the first pin, refresh,
  rollback, stale evidence, tampering and an urgent patch drill with synthetic inputs.
- [ ] On protected main publish only the two runtime bases, verify public pull access and
  review the first generated pin PR before calling bootstrap complete.

### REQ-OPS-086 — Observe the repository security policy

Schedule a protected, read-only policy comparison every two hours at minute 23 UTC and
allow owner dispatch. Use separate schedules for each pair of slots twelve hours apart. Bind the
App to the approved repository, workflow, main branch and environment. Review baseline updates
by PR and control settings separately. Time-limit access exceptions. Never auto-accept drift.

- [ ] Compare rulesets, hidden bypass revisions, tag protections, Actions settings, App
  installations, environment access and release immutability. Require administrator proof of
  hidden actors when approving a baseline. The release App needs only Contents write and
  Metadata read. Report any added pull request access as installation drift. The owner
  command must emit no candidate for a partial installation list, including a null row
  in an otherwise complete page (`test_release_baseline_requires_every_installation`).
  Compare visible grants on a page containing null entries. Unless the known null rule
  below applies, retain incomplete coverage even when reporting drift.
  Reject duplicate IDs and malformed grants before proposing a baseline. Allow an owner
  to compare privately supplied administration IDs locally against visible API IDs.
  Report both comparisons and raw API completeness. Require both matches, the approved
  release identity and either full coverage or the known null rule for local success.
  Keep this diagnostic separate from candidate generation and hosted checks
  (`test_owner_inventory_reconciles_visible_grants_without_clearing_gaps`,
  `test_untrustworthy_inventory_cannot_become_a_candidate`).
- [ ] Verify the release App cutover separately from overall coverage on protected main.
  Require a unique active organization installation with the reviewed client and installation
  identity, selected repository mode, exactly the approved grant and a matching visible
  inventory fingerprint. Confirm the selected repository separately in administration.
  A null row always prevents candidate generation
  (`test_release_proof_requires_reviewed_identity_and_exact_active_grant`,
  `test_visible_installations_during_incomplete_observations`,
  `test_release_evidence_coverage_is_independent_of_drift`).
- [ ] Accept exactly one additional null in a count-checked six-row page when all five
  distinct organization installations match both the fixed reviewed fingerprint and the
  current baseline, with unique clients and slugs. Require the active release binding
  to match both the separately pinned identity and the baseline.
  This rule has no expiry. A baseline change alone cannot extend it. For the full monitor
  require all six other categories to match. Report the known null with a fixed warning,
  run all seven checks and require complete policy evidence. Reject every other gap or
  change. Publish only fixed statuses and categories. Never identify the null by inference.
  Exercise each signal, partial responses, notification grouping and recovery offline.

**Enforced by** [policy monitor](../../.github/workflows/policy-monitor.yml), REQ-OBS-031,
[ADR-0518](../adr/0518-repository-policy-monitor.md) and [operating procedure](../ci-policy-monitor.md).

### REQ-OPS-087 — Check supply chain evidence independently

A scheduled read-only workflow on protected main checks new download origins, same-version
checksum drift, required PR verdicts, base freshness, release asset coverage and provenance for
six image indexes. A manual dispatch has the same scope. The workflow loads no PR code.

- [ ] Schedule verification every two hours at minute 43 UTC, twenty minutes after the policy
  slot. Use separate schedules for each pair of slots twelve hours apart. Keep the nine-hour
  freshness limit independent of scheduling delays (REQ-OBS-032).
- [ ] Check the preceding 24 hours of first-parent transitions and refuse incomplete history.
  Compare active, non-draft main PRs with the required Actions checks at their current head.
- [ ] Keep checks limited to conclusions and category identifiers. Missing observations,
  failed verifications and fewer than six verified subjects never count as complete success.
- [ ] Verify and exercise each signal, including missing and restored evidence, without host
  credentials. The [runbook](../ci-verification.md) defines thresholds, owner and recovery.
- [ ] For the December 2026 `origins` finding only, before the first production collector
  installation in 1.31.0, document technical recovery from a fresh complete protected run,
  the full input review and a replay of the actual failure and recovery. No retrospective
  email is required for a signal the host never observed. Verify delivery separately under
  [REQ-OBS-032](observability.md#req-obs-032--distinguish-incomplete-evidence-from-failed-checks).
- [ ] For 1.31.1 only, the owner accepts the three reviewed licence references in
  `scripts/healthcheck-notices.py` from #4671 while the 24-hour window is open
  ([ADR-0530](../adr/0530-release-1-31-1-checks.md)). Require a fresh protected observation,
  complete evidence, all six subjects verified and every other verification successful.
  Reproduce the exact input delta. Keep the failure visible and confirm recovery and receipt
  of the resolution after the window. Any other failure or an unknown result stops the release.

**Related** REQ-OPS-086, REQ-OBS-032 and ADR-0519.

### REQ-OPS-088 — Retain and restore signed public release evidence

The release owner keeps a public `release-evidence.zip` beside the eight SBOMs on each
immutable GitHub Release for its entire lifetime and at least three years after publication.
Only the protected publication workflow writes these assets. Record retirement separately
after both limits expire and all preservation holds clear. Require explicit owner approval.

For application recipes that copy the native probe lockfile, also bind
`healthcheck/Cargo.toml`, `healthcheck/Cargo.lock`, `healthcheck/oss-components.json` and
`scripts/healthcheck-notices.py`. Earlier recipes retain their original inventory.

**Acceptance**

- [ ] Bind the approved source commit and tag object, workflow and tool revisions, dependency
      manifests, BOM pairs, scan summaries, six OCI index digests and GitHub signatures to a
      signed inventory. Export only approved public files. Exclude credentials, private data,
      raw scan reports and logs.
- [ ] Include the JDK and Buildx setup actions that declare tool revisions. Before reducing
      a Trivy report, require the exact module BOM path and the pinned scanner version.
      Accept zero findings for an empty provider inventory. Check the version again on restore.
- [ ] Wait for the successful matching release tag push using a separate read-only collector.
      Accept fresh proofs only after successful upload and download. A failed transfer allows
      only recovery of a verified archive. Apply the same rule to a truncated release listing.
      Keep every other prerequisite mandatory.
      Check each approved base inventory and SBOM against the pins when present. Verify the
      image evidence before attesting the inventory and verify the whole archive before writing.
- [ ] Verify and reuse any existing signed archive on retry. If fresh collection fails, the
      writer must verify an existing archive even when the reader cannot see the draft.
      Reject unexpected files, missing proof, altered bytes, wrong coordinates or untrusted
      signers. Monitor both workflow results.
- [ ] Restore an earlier release offline using independent trusted Git coordinates and trust
      roots. Record the original evidence digest and outcome, distinguishing fixtures from
      actual historical drills.

**Enforced by** [Release · Publish](../../.github/workflows/release-publish.yml),
[Release Images](../../.github/workflows/release-images.yml) and
[the recovery exercise](../../.github/scripts/test_release_evidence.py).
See [ADR-0520](../adr/0520-immutable-release-evidence.md),
[the runbook](../release-evidence.md), REQ-OPS-023, REQ-OPS-025 and REQ-OPS-078.

### REQ-OPS-089 — Rehearse a supply chain incident and stopped rebuild

**Status:** Accepted

The repository owner follows the [incident runbook](../supply-chain-response.md) for a registry
outage, suspect dependency, signing identity concern or missing release evidence. Pause affected
publication, preserve sanitised evidence, trace consumers, review access, rebuild from verified
inputs and check rollback compatibility. Require recorded decisions for a controlled candidate,
publication and deployment. Missing evidence keeps the affected operation on hold. The
[production approval rules](../agents/production-host-access.md) apply to every write.

**Acceptance**

- [x] Exercise the four cases with synthetic evidence at least quarterly and after material changes
  to signing, deployment or retention. Record decisions, outcomes, gaps, owners and next due date
  in the [exercise record](../supply-chain-rehearsal.md).
- [x] On a simulated provisioned host without an installed release, each failed check prevents
  recording a release or starting services. A recovered set requires signature verification of all
  six digests before stopped installation. The deployment hold remains until recovery.
- [x] Include an interrupted pull and verify restoration of the previous pins and configuration.
  Keep the live restore drill and the production authorisation boundary separate.

**Enforced by:** `scripts/deploy.test.sh` in `deploy-script.yml` and the operator exercise record.
**Related:** REQ-OPS-015, REQ-OPS-045, REQ-OPS-075.

## Open questions

- Deepening the infra health gate beyond `redis-cli ping` / `pg_isready` (which do not
  exercise the app workload) — e.g. recreating dependents on a config-digest change so their
  healthchecks gate the rollback. Promote to an ADR if pursued.
