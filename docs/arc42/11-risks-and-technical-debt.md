# 11. Risks and technical debt

> **JobOrder scope limits:** [aUEC holdings](../specs/orders-auec.md) are manually reported order-purpose amounts. The workflow relies on the player to verify the in-game wallet and record actual transfers. [Optional Bank attribution](../specs/orders-auec-bank.md) has its own custody and reservation scope.

Each item says what it costs and what closing it involves. Nothing here is a vague "could be
cleaner" — an entry earns its place by naming a failure that can actually happen.

> [!note] Added 2026-10-17 (ADR-0274 amendment 1, #2673) — the backend keeps a live-sync vocabulary
> it does not serve
> The backend publishes into the frontend's live-sync rooms after a write that arrives over the
> exchange API or from an admin bulk change — writes no browser makes, so the frontend cannot know
> they happened (REQ-XCH-013, ADR-0260/0261). Keeping that publish side means `livesync.api`'s
> `LiveSyncTopicClass` still mirrors six of the frontend's rooms, with their prefixes, arities and
> section keys, in a module that now authorises no subscriber of its own.
>
> **The risk is drift, and it fails silently.** A prefix or section key renamed on the frontend
> leaves the backend publishing frames the browser clips away on arrival: the page simply stays old,
> with nothing broken and nothing logged. `LiveSyncTopicRegistryParityTest` is the only thing
> standing between that and production — it parses the frontend's source and holds the backend's
> registry to a subset of it. Deleting that test is how this debt turns into an incident.
>
> **The way out is named and not taken.** ADR-0143 and ADR-0274 both record it: move the relay into
> the backend and have the frontend consume it, so one registry owns the rooms. It is strictly
> better and strictly more expensive — every mutating service path would have to name its topic and
> sections — and it is not foreclosed.

## 11.1 The cleanup rename — **closed 2026-09-22**

The weekly cleanup job called `docker` directly; ADR-0194 renamed and
fixed it (§7.4a). Because the alert rules ride the config bundle while the scripts come from the
Ansible role, the alert accepted both metric names and Alloy watched both log paths for the length
of the rename, with the stated removal condition *"once both Rocky hosts have run the role"*.

Both have, and the retired Docker host never will, so the second name and the second path were
removed on 2026-09-22 (OPS-SIMP-02). `container_cleanup_rename_test.yml` now locks the one name —
fresh is silent, stale and absent fire, and the retired name alone no longer satisfies the alert.

## 11.2 The frontend hand-mirrors the backend's DTOs

There is no shared module: the frontend declares its own records. A contract change has to be made
twice, and the second one can be forgotten.

**Mitigated, not solved.** `FrontendDtoContractTest` diffs the mirrors against `openapi.json`, and
`GeneratedDtoAgreementTest` compares them field by field against the models generated from the same
document, and `DtoMirrorConsistencyTest` pairs every mirror with its backend record wherever it
lives in the backend source tree (REQ-OPS-038); all of them select the mirrors by their
`@DtoMirror` marker, not by a package (REQ-FE-032). The `PurchasingVersionRequest` pilot is derived
from OpenAPI into production build output (ADR-0369); the remaining manual models retain their
parity guards and duplicate declarations. The pilot does not remove that residual debt.

## 11.4 Derived nullity annotations have no gate

ADR-0192 applied 1,063 nullity annotations derived mechanically from the code. Nothing checks that
they stay true as the code changes: a method that starts returning `null` under a `@NotNull` is a
compile-clean lie. SpotBugs catches some of it at call sites, which is how the ADR's own first
parameter rule was caught being wrong — but that is a backstop, not coverage.

The same shape applies to the accessor sweep (ADR-0192 Amendment 1): it is true on the day it runs,
and three files added after the first sweep had already put six accessors back before anyone
noticed.

**Closing it** is decided: Error Prone with NullAway checks the annotations at compile time,
starting with the module `api` packages and widening package by package
([ADR-0237](../adr/0237-error-prone-and-nullaway-check-the-nullness-annotations-at-compile-time.md),
2026-10-01). Until a package is covered, this entry holds for it. The backend's `compileJava` runs Error Prone with NullAway
over the whole backend tree, with NullAway findings as errors: `NullAway:AnnotatedPackages` names the root package
`de.greluc.krt.profit.basetool.backend`, so a module package added later is covered from its first commit
(REQ-OPS-038). A list of module packages had left four modules added after it (`navigation`, `patchchange`,
`purchasing`, `supply`) unchecked until 2026-12-10. The frontend, `ingest` and the libraries are not covered; for
them this entry still holds.

## 11.5 One host, no failover

A single machine runs the applications, both databases, the session store, the edge and the whole
monitoring plane. There is no standby and no automatic failover.

**This is a deliberate trade, not an oversight** — it matches the one-maintainer constraint, and the
money and complexity go into *recoverability* instead: an off-site backup, a restore drill that
proves the snapshot, and a rebuildable host (ADR-0188). The residual risk is honest: a host loss is
a restore, and a restore is measured in hours, not seconds.

## 11.5a The external probes do not leave the machine

A container on this host cannot reach the machine through its own public address: the container
networks live in the service user's network namespace and outbound leaves through pasta, which does
not fold such a connection back into the host (measured 2026-09-22 on 22, 80 and 443, both
families). [ADR-0196](../adr/0196-a-rootless-host-aliases-its-own-public-names-to-the-container-gateway.md)
therefore aliases every public name a container dials to `host-gateway`, and its Amendment 1 does
the same for IPv6 for the blackbox exporter, the only container with an IPv6 route, so both address
families can be probed. Under Podman 6 its v6 aliases name the host's own public IPv6 address, which a
container reaches directly; a v6 guest-address mapping no longer reaches the host (Amendment 3).

**What that costs is smaller than it sounds.** A probe still traverses TLS, the certificate,
the kernel redirect, the edge, vhost routing and the application. What it does not traverse is
public DNS and internet routing — and it never did: the Docker host's hairpin kept the packet on the
machine too. The probes prove *"the name has a record and the edge answers"*, nothing more.

The same hairpin carries the application traffic that dials a public name, and the edge sees all of
it with one source, the host's own public address (measured 2026-10-24). That address is not on the
`/auth/admin` allow-list — three admin paths answered `403` from it — so a container that hairpins
does not reach the Keycloak console. ADR-0318 takes the frontend's and the backend's Keycloak calls
off the hairpin once `BASETOOL_KEYCLOAK_BACKCHANNEL_URI` is set; their aliases can then go.

Three things to know before changing it. Podman 6 **appends** its own `--map-guest-addr 169.254.1.2`
and `fc00::2` after `pasta_options` and gives the namespace `-a fc00::3`; pasta keeps the last mapping per
IP version and redirects a mapped address to the `-a` one, so only the v4 mapping reaches the host —
measured (ADR-0196 Amendment 3). The setting lives in the drop-in `containers.conf.d/50-basetool.conf`, never
in a main user `containers.conf`, because Podman 6 reads only the highest-precedence main file and
would then skip the vendor one (ADR-0196 Amendment 2); `check-conformance.py`'s
`pasta-maps-host-aliases` reads the running pasta. And if a future podman drops `pasta_options` for
the rootless namespace, the fallback on record is to move the IPv6 assertion to a host-level probe.

## 11.5b The alias drop-ins depend on an inventory this repository cannot see

The role writes the `10-host-alias.conf` drop-ins from `basetool_host_public_name_aliases` — **and
removes them when that variable is empty**, so a play run against an inventory that was not updated
takes the aliases away and stops the backend, Grafana and every probe. The inventory is gitignored,
so review of this repository cannot catch it. The guard is that the role **refuses to run** while it
finds the retired singular variable name, which an un-migrated inventory still carries
(`tasks/50-podman.yml`), turning a silent breakage into a failed play that names the replacement.
**Remove this entry once a full role run has been made against both Rocky hosts and the drop-ins
survived it.**

## 11.5c The edge sits in the host's network namespace, and nftables bounds what it can reach

Since ADR-0439 the edge runs with `Network=host`: it sees each client's own address on IPv4 and
IPv6, and it can serve QUIC. The price is the edge's own isolation. A compromised nginx no longer
sits on a few small container networks; it shares the host's interfaces, loopback included, where
every published port and every host service listens.

The mitigation bounds that, it does not remove it. The edge stays rootless (uid 101, host uid
100100), without capabilities, on a read-only root and confined by SELinux, and the `edge_only`
chain of `inet basetool_edge` admits its outbound packets only as replies or as new connections to
its four upstream ports and its health port on `127.0.0.1`; anything else is rejected and counted.
Each upstream also requires the edge's client certificate (REQ-SEC-093), so reaching a port is not
reaching a service.

Three guards stand against a silent loss of that bound, and their division of labour is the point:

- the role (`tasks/70-edge.yml`) reads the loaded table back and refuses a host where a redirect or
  the egress jump is missing, or where a firewalld zone opens the edge's own ports;
- `edge-firewall-metrics.py`, every minute, reports whether each chain is loaded, the refused
  packets and who listens on a redirect target (`EdgeFirewallNotLoaded`, `EdgeEgressRefused`,
  `EdgeRedirectTargetForeign`, `EdgeFirewallMetricsStale`);
- `check-conformance.py`'s `edge-host-network` and `edge-firewall` on the running host, and the
  daily `edge-deny-probe.yml`, which confirms from outside that the edge's own ports answer nothing.

**Why this is an entry here and not a closed item.** The egress limit keys on the edge's host uid.
A changed subuid base or another process running as host uid 100100 would move or share the limit
without a configuration error; the listener metric and `edge-host-network` see the listening half,
not every outbound connection. Revisit if Podman gains a per-container egress policy for the host
network.

## 11.5d The host scripts can be older than the release — mitigated 2026-10-11

The operational scripts reach a host only through the Ansible role, so a host can apply a release with
older scripts than it was built with. That is how the v1.14.0 promotion failed on 2026-10-10. Since
ADR-0247 the config bundle carries the scripts' hashes and `deploy.sh` compares them (§7.5,
`REQ-OPS-045`). The bootstrap gap remains: **a host whose `deploy.sh` lacks the check cannot
police itself** — its first install comes through the role, and until then the mandatory comparison in
`docs/deployment.md` and the absent-metric alert `HostScriptsCheckStale` are the protection.
The role's operational units, drop-ins, logrotate and tmpfiles files are covered by the shared
[`host-companions.json`](../../scripts/host-companions.json) inventory and release drift comparison
(ADR-0364). The generated ordering file normalizes its service uid before comparison.

## 11.5e The layout and realm cutover — closed

The move to the FHS layout, the account rename and the Keycloak realm rename
([ADR-0319](../adr/0319-the-host-follows-the-rhel-fhs-layout-and-the-product-carries-no-legacy-name.md))
has been carried out on both hosts, and the migration tooling is gone from the repository. Its cost
was a maintenance window, a fresh sign-in for every member and a switch to the new issuer for every
external exchange client; the way back was a server snapshot taken immediately before. The tag
`v1.20.2` still carries the tools and the runbook.

## 11.6 Open follow-ups from the cutover

- **The retired Docker host is shut down, not decommissioned.** It is kept only as the way back
  (§7.7). While it exists it holds a complete copy of production — both databases, `basetool.env`, the
  keystore, the realm export, the certificates — and a power-on would start whatever timers it
  still has enabled. **Closes** when the rollback window is
  declared over and the machine is wiped and deleted at the provider; whether any secret it holds
  needs rotating is part of that decision.
- **Container stdout reaches Loki only once the log-driver release runs.** Every `.container` now
  carries `LogDriver=journald` and the role gives the host a flushed, persistent journal (§7.3) —
  both shipped in v1.9.2, the units with the config bundle and the journal with the role. **Closes**
  when production runs a bundle from v1.9.2 or later, the role has been re-run, and Loki shows the
  `<svc>-stdout` streams.
- **The three host-pressure alerts cannot fire until the host is rebooted.** Rocky compiles PSI in
  and switches it off (`CONFIG_PSI_DEFAULT_DISABLED=y`), so `/proc/pressure` does not exist without
  `psi=1` on the kernel command line — measured on the production host 2026-09-22: zero
  `node_pressure_*` series. `HostMemoryPressureStalled`, `HostCpuPressure` and `HostIoPressure` are
  therefore dead, and five panels on dashboard 01-host read **No data** — on a host whose *designed*
  failure mode is memory pressure. The role sets the parameter and deliberately does **not** reboot;
  **closes** when a window allows one and `ls /proc/pressure` answers. *(2026-09-25: production was
  rebooted at 15:56 UTC for kernel 6.12.0-211.58.1; whether `/proc/pressure` now answers was not
  recorded — re-check before closing this.)*
- **After a reboot, the four `basetool-*` jobs fail once.** On the 2026-09-25 reboot, `basetool-deploy`,
  `basetool-backup`, `basetool-restore-drill` and `basetool-container-cleanup` all started at boot and failed
  within a second with "no lingering user could be found" — a failure shape §7.4b's boot-time wait
  does not cover. The stack is unaffected and the next regular tick succeeds, but the units sit
  `failed` until then. **Fixed in the repository by #2069** (2026-09-25): the timers no longer pull
  their service in, the four units are ordered after the service user's manager, and `rt_detect`
  waits for what a sandboxed job can actually see — §7.4b has both causes.
  **Closes** when the role's `--tags scripts` run has put it on production and a reboot, testing
  host first, leaves no `basetool-*` unit `failed`
  ([`deployment.md` → host patching](../deployment.md#updating-the-operational-scripts-and-units)).
- **A Keycloak restart is a full-app restart.** `backend` `Requires=` keycloak and `frontend` /
  `ingest` require backend, so `systemctl --user restart keycloak.service` — by hand or by a
  provider-JAR delivery — takes the app down with it: about two minutes of maintenance page, measured
  on production 2026-09-25. Documented at every restart in the runbooks
  ([`deployment.md` → *Driving the stack*](../deployment.md#driving-the-stack)); whether those
  dependencies should stay `Requires=` is not decided. `systemctl restart` returns when keycloak is
  healthy, before its dependents are, and the provider-JAR step trusted exactly that: on 2026-09-25
  it logged success while frontend and ingest had no container. **Fixed in the repository** the same
  day — the step now waits for the whole stack (`REQ-OPS-007`); it reaches a host with the role's
  `--tags deploy,scripts` run. **The second outage is closed in the repository** (ADR-0213,
  2026-09-25): a release that moves the JAR used to take two full-app outages, the app apply's and
  the JAR's; the JAR now rides the release apply, which stops every re-defined unit once and starts
  the stack once, so it is one — and ingest and frontend are no longer restarted twice per release.
  It reaches a host with the role's `--tags deploy,scripts` run. **What remains, by decision:** a
  failed gate cannot prove whether the JAR or an app image broke it, and a bad JAR rolls back an app
  release that would have been healthy alone; the deploy log narrows what it can. The runtime-health
  restart (ADR-0083) had the same `Requires=` shape — a `restart` per unhealthy service, reported
  resolved while the dependents it had restarted were still stopped, and a second unhealthy
  dependent started twice. **Closed in the repository** the same day (ADR-0083 amended): the heal is
  the release apply's one stop and one ordered start, resolved only when every unit is up; it
  reaches a host with the same role run. **Still open, not decided:** keycloak, the databases and
  redis are outside the drift check, so an unhealthy keycloak is healed by nobody — and healing it
  automatically would be a full-app restart on one failed probe.
- ~~**A configured Discord precheck can fail open with nobody noticing.**~~ — **closed in the
  repository 2026-11-13** (ADR-0051 amendment). The account-existence precheck (REQ-SEC-022) is
  fail-open by design, and its only witness was a Keycloak `WARN`. On production the truststore
  `basetool.env` named never existed for at least seven days before a rollout step found it
  (2026-09-25); the hand-installed drop-in built then was later lost the same silent way. Now the
  generated keycloak unit mounts the CA-only internal truststore, with path and password fixed in
  `docker-compose.yml`, so the precheck depends on no host file the apps do not need too, and the
  Loki alert `KeycloakBackendTruststoreUnreadable` reads the `WARN` a start writes when it cannot
  load the store, and `KeycloakAccountExistenceProbeFailing` reads the `Account-existence probe
  could not reach the backend` `WARN` a first login writes when the store loads but does not trust
  the backend (or the backend does not answer). Both hosts run it since release 1.26.0
  (2026-11-18).
- **A drift re-apply could destroy the only rollback anchor.** A re-apply of the deployed release
  ("drift: frontend: no container") saved the deployed pin over `previous-digest-pin.yml` — and, with
  the unit files gone, the deployed tree over `config-previous/`. Had that re-apply failed its gate,
  the „rollback" would have restored the same release, paged `DeployRolledBack`, and the release
  before it would have been unreachable by any automatic path. No failed re-apply has happened on
  production; the 2026-09-25 17:43 re-apply succeeded, but by the code it ran it also copied the
  v1.12.0 pin over the anchor (not read on the host). **Fixed in the
  repository** (ADR-0083 amended 2026-09-25, `REQ-OPS-003`): a re-apply rotates no anchor, and a
  failed one rolls nothing back and pages `DeployHealthRestartFailing`. **Closes** when the role's
  `--tags deploy,scripts` run has put it on production. Until the next release after that, the host's
  `previous-digest-pin.yml` may still name v1.12.0 itself rather than v1.11.0 — read it before relying
  on an automatic rollback, and see the `promote.yml` rollback in
  [`deployment.md`](../deployment.md) for going back further.

## 11.7 Security hardening: decided measures and what remains by design

None of these items is required for the members-only posture to be correct — that is enforced in the
application and asserted by the probes — but each is a decided reduction of blast radius. This
section records the decision and the risk it leaves; which host carries which owner-only step at a
given time is the operator's record and is not kept in this public repository.

- ~~**The frontend is still a public OAuth2 client in production.**~~ — **closed 2026-09-25**: both
  rollout steps ran and the provisioner applied `--frontend-client confidential` at 16:15 UTC.
  ADR-0001 decided to make it confidential (PKCE **and** a client secret), closing security-audit
  finding M-6. The code shipped
  on 2026-09-23 (REQ-SEC-069) and is inert until `KEYCLOAK_FRONTEND_CLIENT_SECRET` is set; the
  production switch is two owner steps with no login window —
  [`OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md`](../archive/OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md).
- **The realm hardening is twelve owner-only steps** —
  [`KEYCLOAK_HARDENING_RUNBOOK.md`](../archive/KEYCLOAK_HARDENING_RUNBOOK.md), among them the
  *Forgot password* decision on Keycloak's own SMTP, OTP for `Admin` in the browser flow **and** the
  Discord post-login flow, and the session windows. Every step is a write against the production
  realm, and the provisioner encodes the client-side half of the target shape (ADR-0202).
- **Administration depends on the realm's `amr` claim** (ADR-0427). The backend grants the stored
  `Admin` only to a token whose `amr` lists `otp`. A realm change that drops the AMR mapper or the
  OTP references fails safe — every admin keeps their member rights, loses `Admin` and sees the
  step-up notice — but stops administration until the realm is repaired; the first release with
  the rule waits for the realm run ([`deployment.md` → *Admin needs the second factor in the
  token*](../deployment.md#admin-needs-the-second-factor-in-the-token-adr-0427)).
- **Two realms agree only while someone runs the provisioner.** `scripts/provision-keycloak-realm.py`
  (ADR-0202) encodes production's realm shape, but nothing runs it on a schedule and nothing compares
  the realms automatically: a hand edit on either side drifts until the next
  `keycloak-config-snapshot.sql` diff. It also encodes production **as it is**, so what it marks
  `PROD-AS-IS` travels into every realm it shapes. Three such entries were decided on 2026-09-22 and
  now converge away (the extractor's unused code flow, the ingest scopes on the app, the
  compose-internal frontend origin — ADR-0202 amendment 1). The provisioner was applied to
  **production on 2026-09-23**, so they are gone there; since 1.11.0's audience gate, a provisioned
  realm is a precondition for any backend to start.
- ~~**Redis still has one all-powerful user in production until the per-service rollout.**~~ —
  **closed 2026-09-25.** Backend, frontend and ingest shared `default` (`~* &* +@all`) and one
  password, so any one of them could read every session's OAuth2 tokens. REQ-SEC-068 / ADR-0207
  shipped the per-service users; the owner ran rollout steps 2–5 on production on 2026-09-25 and
  `REDIS_DEFAULT_USER` is `off` there
  ([`deployment.md` → *The Redis ACL*](../deployment.md#the-redis-acl)). Left behind: a release
  rollback to 1.10.0 or older now needs `default` switched back on first.
- ~~**The session store shares one Redis process with the internet-facing ingest gateway.**~~ —
  **closed on production 2026-11-18** (release 1.26.0, #3493). The per-service ACL bounds a
  compromised client, not a fault in the Redis server: a gateway compromise combined with such a
  fault — the Lua faults of October 2025 were that class — could read every member's OAuth2 tokens,
  and a full `noeviction` Redis refused logins first.
  [ADR-0388](../adr/0388-the-session-store-gets-a-redis-the-ingest-gateway-cannot-reach.md) gives
  the sessions `redis-session`, which the gateway cannot reach, and ADR-0389 takes scripting away
  from the gateway's user: its ACL grants no `EVAL`/`EVALSHA` (#3494).
- ~~**One internal TLS key is every service's identity until the per-service rollout.**~~ —
  **closed on production 2026-09-25.** Backend, frontend, ingest and Keycloak served the same
  self-signed `keystore.p12`, which was also the anchor every client pinned — so the
  internet-facing ingest container held the backend's and Keycloak's key, and the relay and the
  frontend's backend client checked no hostname (ING-SEC-04). REQ-SEC-070 / ADR-0211 shipped the
  minter, the switches and the fallback mounts; the owner ran the four-step rollout
  ([`deployment.md` → *Internal TLS*](../deployment.md#internal-tls-per-service-certificates-from-a-private-ca)):
  steps 1–2 at ~15:40/~15:52 UTC, step 3 with v1.12.0 (deployed 17:38–17:44 UTC), step 4 at
  17:58–18:03 UTC. The units mount `/etc/basetool/secrets/tls/<service>.p12`,
  `INTERNAL_TLS_VERIFY_HOSTNAME=true`, and no anchor carries the old certificate. Left behind: a
  release rollback to 1.11.0 or older now needs step 4 undone first, and any rollback to a release
  from before keycloak's managed truststore mount runs the Discord precheck without a truststore,
  so that guard fails open without an outage to notice it by until the release is back.
- **A service that logs in as its database superuser could take over its cluster.** Backend and
  Keycloak logged in as the bootstrap superuser of their cluster, so a compromised service could
  create roles, read the other databases and run `COPY … TO PROGRAM` in the database container.
  REQ-DATA-050 / ADR-0428 ship non-superuser owner roles; each existing host needs the one-time
  hand-over before the release applies
  ([`deployment.md` → *Service database logins*](../deployment.md#service-database-logins)).
  REQ-DATA-051 / ADR-0429 then move the serving backend to a runtime role that owns nothing, with
  Flyway in a one-shot step as the owner role; each existing host needs the runtime role and its
  grants before that release applies
  ([`deployment.md` → *Backend runtime login and migration step*](../deployment.md#backend-runtime-login-and-migration-step)).
  Left behind on purpose: Keycloak still logs in as the role that owns its schema, because Liquibase
  migrates inside Keycloak at every start; and the backend's runtime role can still change every
  row, `flyway_schema_history` included, which only a restore undoes.

## 11.7a Accepted risks of the exchange API

Decided by the owner on 2026-09-26 for epic #2078 and written down so they are not rediscovered as
bugs ([`external-exchange.md`](../specs/external-exchange.md), threat model). The exchange is live
since the go-live of 2026-09-28, so these risks hold now.

- **No repo-reviewed capability ceiling.** The client registry lives in the database, not in the
  repository: one admin click grants a client write access. A taken-over admin account grants it
  at once, and a taken-over maintainer account of an approved client — its GitHub or release
  account — abuses a grant through a malicious update. The controls are detection and reversal,
  not prevention: the „Verbundene Anwendungen" audit area, the `ExchangeRegistryChanged` alert on
  every registry change, the journal and the member's undo, suspending the client (ADR-0217), and
  an admin's undo of the client for every member at once (ADR-0227; until 2026-09-27 the undo was
  per member only, which is no longer accepted).
- **Unsigned client releases.** Code signing is recommended, not required.
- **Device-code phishing** is countered, not prevented (RFC 8628 §5.4). The consent page an
  attacker's `verification_uri_complete` link leads to carries the warning and the user code to
  compare (ADR-0228, REQ-XCH-005); a member who ignores both still connects the attacker's client.
- **A sync book-out can lower or remove Materialbörse offers**, as a web book-out does, and undo
  does not restore them. The change result reports `offersReduced` / `offersRemoved` and each
  offer change is audited (REQ-XCH-016, -022).
- **A sync ship removal detaches the ship from its mission units**, as a web delete does. Mission
  units are org data the client never sees, and undo cannot restore them: it recreates the ship
  under a new id without its mission units. The change result reports `detachedFromMissions` and
  each detachment is audited as `MISSION_UNIT_UPDATED` (REQ-XCH-017, -022).
- **The minimum-version gate is cooperative.** It reads the `User-Agent`, or `Exchange-Client-Agent`
  where a browser extension cannot set one, so it stops honest old releases, never a client that
  lies about its version (REQ-XCH-024).
- **Browser extensions widen two allowlists** (owner decision 2026-10-20, ADR-0303). The gateway
  admits every Firefox extension's origin for a client with a Firefox build. Such a client carries
  `*` as its Keycloak Web Origins, set per client and never realm-wide: Firefox sends a random
  `moz-extension://<uuid>` per installation, and Keycloak 26.8 matches only exactly or by `*` and
  refuses any other `Origin` with `403 Invalid origin`. That `*` admits **every origin, every web
  page included**: for that client, any page can call device authorization, token and revocation
  from a browser. The impact is bounded — the client is public and device-only, its tokens are
  DPoP-bound, none of those endpoints acts on cookies, the gateway never allows credentials, and the
  device verification page keeps its phishing warning. The remaining risk is that a phishing page
  can drive that client's device flow entirely in the victim's browser. **Revisit** when more
  clients with a Firefox build are approved, or when Keycloak changes its CORS behaviour again
  (upstream keycloak/keycloak#51831); the rejected alternative, relaying the sign-in endpoints
  through the gateway, is in ADR-0303. The extension's own permissions are checked against its
  manifest at application, not enforced by the Basetool; a refresh token outlives an uninstalled
  extension until the member disconnects it or the offline session expires.
- **An extension's origin is bound to its client, but only by configuration** (ADR-0304). The
  gateway refuses an extension origin carrying another client's token. The binding lives in the
  gateway's `basetool.env` and is set by hand at approval; a missing entry fails closed (`403
  ORIGIN_NOT_ALLOWED` or a failed CORS check), a wrong one binds the origin to the wrong client
  until it is corrected. A permission-widening release is caught only by the re-review the
  developer asks for — nothing in the Basetool sees the manifest of what members install.
- **An in-browser device phishing run is seen only once members confirm codes.** Keycloak 26.8
  emits no event for a device flow that is started or polled, and the edge log carries neither the
  request's `Origin` nor a public client's `client_id`. `ExchangeClientDeviceLoginSurge` therefore
  compares confirmed device codes per client with that client's own week; a campaign that gets no
  member to confirm stays invisible, and one that does is seen within the hour. Logging the
  `Origin` on Keycloak's device and token paths at the edge would show the attempts too; it is not
  built.
- **The org demand feed has no low-count suppression.** A unit's single open order is recognisable
  to anyone who knows the unit; the feed goes only to a member the web's job-order gate admits
  (`canViewJobOrders`, under the exchange's reduced authorities), who could read the same order in
  the web, and a client may cache it for 7 days (REQ-XCH-018, ADR-0220). Under
  `exchange.demand.details` a Logistician of the unit gets the orders by number with their
  Auftraggeber and comment, free text that may name a person and that no name withholding covers
  (REQ-XCH-047, ADR-0257).
- **Job orders on third-party devices** (owner decision in #3608, ADR-0407). A connected
  application holds the orders of the member's direct units and own assignee entries — units,
  contact on material and item orders, comment, progress and assignee names — on a device the
  Basetool does not control. The read set is narrower than the web's (no Profit-wide read, no
  cascade, no holder link), carries no holder, amount per person or Bank state, leaves out members
  who withhold their name, and is decided anew on every request; the client keeps it at most
  7 days, outside cloud-synced folders, backups and diagnostics, as an approval criterion that only
  the release review checks.
- **The job-order feed names orders a client never held** (owner decision in #3615, ADR-0406). A
  "gone" entry `{ key, removedAt }` reaches every member who may have read the order through a
  unit, for example after joining a unit an order had moved away from, or after leaving a unit,
  whose log is announced to the member whole; the client learns only a UUID that answers `404`
  and ignores it. A change reaches the feed a few seconds late through the fingerprint worker, and
  a closed order can stay one nightly run past its 7 days (REQ-OXCH-003).
- **Overwriting ship updates pass the mass-change guard.** A ship counts as removed only when one
  `upsert` changes both its name and its type; nothing compares it with its state at window start,
  as the stock rule does. A batch that retypes every ship or clears their names and locations is
  not held back; the journal records it and the member's undo restores it. Accepted by the owner
  on 2026-09-27 rather than extending the rule (security review 2 of #2092, L2; REQ-XCH-021).
- **The member catalogue carries UEX gap-fill values in mixed columns** (owner decision in #3089,
  ADR-0465). Where the P4K leads a column and UEX or the SC Wiki fill its gaps, the member variant
  delivers the column as stored; no provenance is tracked to null a UEX value there. The public
  variant is not affected: it takes only values the P4K attested `UNENCRYPTED`.
- **An approved client could pass the catalogue on.** The integration terms forbid it; the control
  is the registry (suspend, revoke), not prevention (ADR-0465).
- **The catalogue publishes structured facts of the game.** The CIG terms address publishing game
  data; the owner accepted that risk with the public variant (#3106, ADR-0465). Descriptions,
  other game texts and media never leave.

## 11.7b Officer reach was a flat role — resolved by the hard cut (ADR-0300)

- **Officer reach is now derived per org unit.** The Keycloak role `OFFICER` is gone: reach comes
  only from leadership seats (REQ-ROLE-002), is checked against the owning unit of the target, and a
  Staffel's Ensign who is a plain member of a second Staffel has no officer power there. The
  oversight scope no longer adds every squadron membership of a role holder.
- **The cut is one release and hard to reverse.** Migrations `V318`–`V320` removed the seeded role
  and its permissions, the special accounts' `GLOBAL_ROLE OFFICER` buckets (each with a bank audit
  event; `V321` later retires the `LOGISTICIAN` and `MISSION_MANAGER` ones) and the `ROLE OFFICER` notification selectors; the provisioner deletes the realm role
  afterwards (ADR-0202 amendment 8). Membership rights rest on `KRT Member`, so a seat holder
  without it loses officer **and** member rights. The guard is the pre-cut report of every seat
  holder lacking `KRT Member` (`scripts/officer-cut-report.sql`, runbook in
  [`deployment.md`](../deployment.md)); the release ships only once that list is empty. A release
  rollback past the cut finds no `OFFICER` grants to fall back on.
- **Closed by** ADR-0300 with REQ-ROLE-002, REQ-ROLE-007, REQ-SEC-004, REQ-SEC-015, REQ-SEC-047,
  REQ-SEC-065, REQ-ORG-029 and REQ-BANK-037
  ([`ROLES_AND_PERMISSIONS.md` §7](../../ROLES_AND_PERMISSIONS.md#7-adr-0300-adr-0301-adr-0302)).

## 11.7c GitHub returns an unidentified installation row

One null can hide an installation that the API cannot identify. The owner accepts this
uncertainty for the five independently reviewed grants and the pinned release identity
([ADR-0518](../adr/0518-repository-policy-monitor.md)). The monitor warns on that response
and rejects other gaps. Reconcile changes with organization administration and follow the
[withdrawal procedure](../ci-policy-monitor.md#known-null-in-the-installation-list) to
remove the allowance.

## 11.8 Smaller, known, and deliberately left

- **Under the AOT cache, Tomcat's webapp class loader is not parallel capable** (opened 2026-12-01). On JDK 27 a class-linking AOT cache AOT-initializes the built-in class loaders without the registry of parallel-capable loaders, so no `URLClassLoader` subclass created at run time can register: Tomcat warns `Registration of org.apache.catalina.loader.ParallelWebappClassLoader … failed` on every start, and the embedded webapp class loader loads one class at a time. Training the cache without class linking would cost 1.6 s per backend start, so the defect is accepted until a Temurin update fixes it; JDK 28 early-access builds still have it, and every Temurin bump re-checks it ([ADR-0209](../adr/0209-the-images-ship-a-java-aot-cache-trained-eagerly-and-verified-at-build.md) Amendment 3, upstream [JDK-8398809](https://bugs.openjdk.org/browse/JDK-8398809) via [adoptium/adoptium-support#1597](https://github.com/adoptium/adoptium-support/issues/1597), #3893).
- **The loaner matrix depends on an article RSI owns** (opened 2026-11-25). The read weighs a weekly, conditional request of a public Help Center API that `robots.txt` leaves open against RSI's Terms of Service § IV, which bar automated means while using the RSI Services; no text of RSI covers that API ([ADR-0419](../adr/0419-the-rsi-loaner-article-is-the-only-loaner-source.md)). RSI can reshape, move or close the article at any time: a reshaped body is refused and recorded `PARTIAL`, a failed read `FAILED`, the kept revisions stay in force, and `LoanerMatrixReadStale` reports a week without a complete read. Dropping the source would be a change of the ADR ([`hangar-loaner-matrix.md`](../specs/hangar-loaner-matrix.md), REQ-HANGAR-021…023).
- **The route tool rests on UEX endpoints read without a token** (opened 2026-12-22, specified, not
  built). About 135 calls a day, the hourly price sync with its version check and the price ranges among
  them, depend on a quota UEX does not document; a failed run keeps the last data, and `TradeRoutePriceSyncStale` reports three hours
  without fresh prices. Taking a token would be a change of the spec
  ([`trade-routes.md`](../specs/trade-routes.md), REQ-TRADE-001, REQ-TRADE-181).
- **The exchange's per-minute limits and the DPoP replay cache are per gateway instance.** Production
  runs one ingest gateway, so they hold as specified; a second instance would multiply the limits,
  let a proof replayed to the other instance pass and reject the other's nonces. Scaling the gateway
  out means moving them to Redis first ([`external-exchange.md`](../specs/external-exchange.md),
  REQ-XCH-023).
- **Purchasing trusts the in-game handover, and the tool only records it** (opened 2026-10-14). A tranche
  puts bank money into a delegate's hands; what happens in the game between the delegate and the partner
  is reported by the delegate, and the raising unit can check only the goods it receives. The controls
  are the limits and the budget cap, the four-eyes rule on every tranche, the risk classes, the overdue
  settlement notice and the pause switch ([`purchasing.md`](../specs/purchasing.md), ADR-0255); a delegate
  who reports a false payment is found by the settlement and the bank's own trail, not prevented.
- **Two certificate directories are carried and served by nothing**: `keycloak.<domain>`, left from
  before identity moved onto the app origin (ADR-0166), and since #2672 `api.<domain>`, left from
  the retired API vhost (ADR-0268). `acme` writes only the directories `ACME_HOSTS` names, so
  neither is renewed and the material in them expires in place. They are documented so the count of
  five directories against three live vhosts does not read as a missing certificate; pruning them is
  a deliberate change on the host's `edge-certs` volume, not a clean-up to do in passing.
- ~~**`versions.properties` is vestigial**~~ — **resolved 2026-09-23.** The file is gone together
  with the refreshVersions plugin's unconditional application (audit items BLD-PERF-04, DOC-20):
  refreshVersions runs only under `-PrefreshVersions`, its recreated file is gitignored, and the
  configuration cache it was blocking is on in CI.
- **The Discord login leaves the app origin for one hop, and cannot be made not to.** ADR-0166 put
  Keycloak on the app origin, but Discord's authorize page stays on `discord.com`. A callback that
  comes back in another browser context — the Discord app, an installed iOS web app's outside view,
  a reopened history entry — finds no Keycloak cookies and ends in `cookie_not_found`. Accepted as
  a client-side condition; `REQ-SEC-071` only makes it recoverable (message + link back), and
  `KeycloakLoginErrorSpike` catches it if it ever becomes the norm rather than the exception.
- **Sessions are not carried across a host move** unless somebody chooses to copy the `redis-session` data.
  Skipping it logs everyone out at the moment of the move — a user-visible choice rather than a
  technical one. The archived cutover runbook has the copy, including the `--numeric-owner` trap.
- **The SPI jar leans on Keycloak internals, and a Keycloak upgrade can break it without a compile
  error at deploy time.** The `krt-freemarker` login forms extend `FreeMarkerLoginFormsProvider`,
  read the device flow's `OAUTH2_DEVICE_VERIFIED_USER_CODE` note and replace the expired page's
  `locale` attribute on a broker path (ADR-0228); the admin
  extension and the Discord providers use other `keycloak-services` classes (ADR-0226). The jar
  compiles against the pinned version only, so every Keycloak bump rebuilds it against the new
  version, re-checks those classes and renders one device consent page (the sandbox smoke test
  asserts the warning and the code). A silently changed default-provider rule would leave the
  consent page without the code but still working. Two build-time checks narrow the gap
  (REQ-OPS-040): `scripts/check-keycloak-version.py` fails when the catalog's `keycloak` version and
  the image pins name different Keycloak lines, and `ServiceRegistrationsTest` fails when one of the
  six service registrations no longer resolves, implements its SPI, instantiates or keeps its
  provider id. Neither runs the SPI inside Keycloak; that stays the sandbox smoke test's job.
- **Three master-data caches still hold entities** (opened 2026-10-03 with thirty-two; the
  catalogue's twenty-nine closed 2026-10-12). `RoleService` and `SquadronService` share the cached
  instance, and their mutators are safe only because they load through self-invocation; a test runs
  every mutator against a cached read and a rule lets the list only shrink until identity and the
  org units cache read models (`REQ-DATA-022`, plan Phase 4).
- **Eight member-referencing columns were not in the Art. 15 export** (opened and closed
  2026-10-03): approval limits, account booking grants, booking requests as counterparty,
  market-request interest, party lead, unit responsibility, grand admiral appointment and realm
  roles. Each has its own export section now, and `GdprParticipantCoverageTest` requires it
  (`REQ-DATA-021`, `REQ-SEC-058`).

## 11.9 The domains are coupled inside correct layers — opened 2026-09-29

The layers are acyclic and guarded (ADR-0047); the business domains are not. The backend is cut by
technical layer, 1,383 of its 1,389 types are `public`, and 21 of its 23 non-kernel domains form one
strongly connected component: 1,565 cross-domain class edges, 206 of them a service using another
domain's repository. Lager rows are created by three foreign domains, GDPR deletion and merge
touch fourteen, and the access hubs (`RequestScopeResolver`, `AccessGateService`) decide for nine.

**Cost.** No domain can be changed, tested or reasoned about alone; any class can bypass another
domain's rules through its repository, and a second write path into an aggregate (the exchange's
stock book-in; the job-order production book-in that APPSEC-01 of the September audit caught
writing into foreign stock) is found by review or not at all. Many security gates are
keyed on package names, class names or paths, so a refactor could disarm them without failing a
build. The backend ArchUnit rules no longer are (re-keyed by role and class literal with selection
floors, 2026-10-02, REQ-SEC-073); SpEL bean names, path lists and the other name-keyed controls are
the plan's remaining guards.

**Closing it** is the [domain modularisation plan](../archive/DOMAIN_MODULARISATION_PLAN.md): package per
domain with a published API, Spring Modulith and a frozen ArchUnit baseline in test scope, guards
that make every name-keyed gate fail loudly before anything moves, and later Gradle modules for the
exchange and the bank. Its decisions are recorded as ADR-0231 (the module cut), ADR-0232 (how modules
interact), ADR-0233 (enforcement), ADR-0234 (the API's hard cut), ADR-0235 (the error model) and
ADR-0236 (access policies per domain); the rules are §8.14. Status on 2026-10-04: the defects found
along the way are fixed (Phase −1, merged 2026-10-01), the guards of Phase 0 are on `main`, and
Phase 1 has begun: `audit.api`, `kernel`, `orgunit.api`/`orgunit.web` and the publishers'
`api.events` packages exist, the former `support` package is split into the kernel, the
`platform` module and the modules' `api`/`internal` packages, and the frozen module baseline has
shrunk from 138 to 110 class edges. Phase 2 has begun (2026-10-05): `dashboard`, `orgchart`
and `admin` are the first domains moved whole into their module packages. `operation` followed
with the first access policy out of the scope hub and the first mission command. `promotion` (removed since, ADR-0330) moved
with its own access policy (`promotionAccessPolicy`), `personalinventory` without one (it had no
scope gate), then `exchange` and the bank as packages (2026-10-10), which enter their "must stay green"
boundary before their Gradle extraction. Phase 3 began with `materialexchange` (2026-10-10), the
Lager reaching it only through its own `StockChangeObserver` and `StockOfferLookup`, then `refinery`
with the second module access policy, `joborder` with the third and `mission` with the fourth;
the inventory followed in five parts (its access policy out of the scope hub, its stock commands,
the job-order and refinery Lager writes through them, its business associations as ids, and the end
of its job-order edges); its move into module packages waits for Phase 4, because layer classes
still consume its API; then `hangar` with the sixth module access policy and its ship
commands; and the blueprint's first part, which ended its `blueprint -> inventory` and
`identity -> blueprint` edges, and its published API for the exchange, the Materialbörse and
the job order. The blueprint's move into module packages waits for the inventory's (Phase
4). The baseline is at 45 class edges.
The frontend is packaged by domain since 2026-10-10 (plan F4, REQ-FE-032): its controllers, mirrors
and forms live in `<domain>.web` and `<domain>.model` beside the typed clients, the kernel in the
nine `kernel.*` packages. The cross-domain references between domains are page composition and no
frontend rule bounds them yet; the kernel's ten reaches into `orgunit`, `identity` and `catalogue`
(§5.3) are frozen by `KernelDomainReachTest` and may only shrink.

Status 2026-10-12 (umbrella pull request #2552): every domain class lies in a module package, the module baseline is empty and
NullAway checks every module as a whole tree. The Gradle extraction of the exchange and the bank is struck (plan §5.8). The four scope fragments moved beside their repositories (REQ-DATA-010, option B1) and the Lager row became a read-only view with id commands, its entities in `inventory.internal` (P4-1 part 3, option A2), both confirmed by the owner 2026-10-12. No item of the plan's backend modularisation is left open.
