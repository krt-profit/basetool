# 6. Runtime view

> [aUEC procurement](../specs/orders-auec.md) owns the order runtime. The [optional Bank coupling](../specs/orders-auec-bank.md) owns selected-account actions, delayed effects, repair and reversal.

These scenarios exercise rules that are not visible in the static view. Their canonical
requirements own behavior and verification status.

## 6.1 Sign-in

1. The browser hits a protected page; the frontend, as an OAuth2 *client*, redirects to Keycloak —
   served under `/auth` on the same origin (ADR-0166).
2. Keycloak authenticates — either directly, or through the **Discord identity provider** in
   `keycloak-spi`.
   The Discord path is the one hop that leaves the origin (`discord.com`); a callback that returns
   in another browser context cannot be resumed and ends on a recoverable error page (REQ-SEC-071).
3. On the Discord path the guild/role gate runs: guild membership and an in-guild role are checked
   **fail-closed**. If Discord cannot be reached, the login is refused rather than allowed.
4. A new sign-up that passes the gate lands in the **approval queue** instead of the application:
   while it is pending the account sees nothing but its own registration status, and an admin
   approves it, rejects it, or links it onto an existing account.
5. The frontend receives the tokens, creates a Spring Session in **`redis-session`** (ADR-0388), and calls the backend
   as a *resource server* with a bearer token. The backend never sees a credential. The code-for-token
   exchange, the ID token's keys and the userinfo call are the frontend's own requests to Keycloak:
   with `BASETOOL_KEYCLOAK_BACKCHANNEL_URI` set they go to the internal connector, otherwise through the
   edge (REQ-SEC-087, ADR-0318).

The session lives in Redis rather than in memory so it survives a frontend restart — which a deploy
performs routinely.

## 6.2 A scoped read

1. A controller takes the request; `@PreAuthorize` decides whether the caller may perform the
   operation at all.
2. The **service layer** applies scope through the scope kernel (`RequestScopeResolver`, `AccessGateService`): which org units this caller may
   see, and by which of the aggregate's scope kinds. The active org unit the frontend relays narrows
   that to one unit only when the caller may select it; any other pin counts as none, and without a
   pin the caller sees all of their units (REQ-ORG-032). The stored choice is read into the session
   at the first page request after sign-in (REQ-ORG-031); a switch stores it first, and two
   overlapping switches of one member retry the write, so the latest wins without a conflict.
3. The repository is asked only for what the scope allows.

The order matters. Scoping in the service layer rather than the controller means every path into
the aggregate is covered, including ones added later; scoping there rather than in the repository
means the rule is visible where the business decision is.

## 6.3 Two people edit the same thing

1. Both clients hold the aggregate's `version` and echo it back in the write DTO.
2. The first write succeeds and bumps the counter.
3. The second write fails with `ObjectOptimisticLockingFailureException`, which the API surfaces as
   **HTTP 409** with a problem document — never a silent overwrite.
4. The UI tells the user their copy is stale and offers to reload that part.

**The granularity is the design.** Where an aggregate is large, sections carry independent counters,
so two people editing unrelated parts of one mission do not collide. After any successful AJAX
update the frontend must propagate the **new** version to every DOM element that carries it —
missing one turns the next edit into a spurious 409.

## 6.4 A peer's change appears without a reload

1. A mutation succeeds; the client replaces the affected fragment **in place** — no full-page
   reload on success, which is a binding requirement, not a nicety (`REQ-FE-001…010`).
2. The browser that made the change announces it: a `changed` frame on its one multiplexed
   **`/ws/sync`** WebSocket, naming the topic room (`mission:{id}`, …). Publishing needs no
   subscription; only *receiving* needs an authorised subscribe, which the relay checks again for as
   long as the socket holds the room (REQ-FE-015). Where no browser is involved, the server
   publishes the same frame itself. A command that more than one channel calls announces its write
   from the backend after the commit, so the web and an exchange client reach the same rooms
   through one path: the job-order create refreshes the `orders` room this way
   ([REQ-ORDERS-056](../specs/orders-core.md#req-orders-056--one-shared-overview-leads-to-a-central-detail)),
   as the exchange writes do (REQ-XCH-030).
3. The frontend relays the frame to the room's local members and onto **`redis-shared` pub/sub**
   (`basetool:livesync:changed`), so every other frontend replica reaches its own members.
4. Each receiving client re-reads the named sections and swaps them in place. If the page is already
   refreshing a container after its own write, the receiver waits for that result and reads again
   only for changes it did not cover (REQ-FE-010).
5. A page that joins a room for the first time names from when its state is, and the relay answers
   whether it missed a change since. If so, or if the relay cannot tell, the page re-reads its
   sections ([ADR-0505](../adr/0505-a-page-says-from-when-its-state-is-when-it-joins-a-room.md)).

A draft from a readable mission uses the regular mission detail read and saves through the same
template create request as a blank draft ([REQ-MISSION-036](../specs/mission-templates.md)).
When creating a mission, the planner can preview a template, choose which of its parts to apply
and submit the edited draft with the selected revision checked in the mission create transaction
([REQ-MISSION-037](../specs/mission-templates.md), [ADR-0387](../adr/0387-mission-template-parts-are-optional-and-applied-by-choice.md)).

For a mission template write, the backend publishes to the owning unit's room after commit. The
list section refreshes while open editors retain their inputs and saved revision
([REQ-MISSION-035](../specs/mission-templates.md)).

An installed PWA is the frontend in its own window and takes the same `/ws/sync` door as any other
tab; there is no second door (ADR-0274). Design: ADR-0094.

## 6.5 An exchange client sends a refinery draft

1. The approved client, holding a sender-constrained (DPoP) token for the member, `POST`s the order as a
   draft to `ingest.profit-base.online/exchange/v1/me/drafts/refinery-orders` (or
   `…/drafts/blueprints`).
2. The **ingest** gateway checks the token and its proof, the client registry and the draft
   capability — an unapproved caller is refused `403 CLIENT_NOT_ALLOWED` — and enforces rate and
   payload limits (§6.8).
3. It relays to the backend's exchange layer over the internal network under **its own**
   service-account token, naming the member in an on-behalf-of header; the member's bound token
   stops at the gateway. If the backend refuses that token (`401`/`403`), the fault is the
   gateway's, not the member's: the client gets `502 BACKEND_RELAY_FAILED`.
4. The backend matches the payload and returns a **draft**. Ingest stages it in Redis for a single
   browser pickup and answers with the review URL the client opens.
5. The member reviews the pre-filled form and saves it through the **ordinary** create path — so the
   draft route cannot bypass a validation, a permission check or an audit event.

The client reaches the backend only through ingest. That is the entire reason this module is
its own deployable. Specification: [`desktop-ingest.md`](../specs/desktop-ingest.md) and
REQ-XCH-019. *Until 2026-09-28 the extractor posted to the gateway's own `/v1/refinery-extract` and
`/v1/blueprint-preview`, behind a client allowlist; both are removed (REQ-XCH-033).*

## 6.6 A deploy

The only way the running application and its configuration change, and nobody drives it (the host
itself changes only through the Ansible role, which never delivers):

1. `basetool-deploy.timer` fires on the host every five minutes and runs `deploy.sh` as the `deploy`
   account.
2. It resolves the `:stable` tags of the app images, the **config bundle** and the
   **Keycloak provider-JAR bundle** to immutable digests.
3. **Every digest is Cosign-verified on the host** against the release workflow's keyless identity
   *before* anything is pulled, extracted or applied. A `:stable` tag moved out-of-band to an
   untrusted digest is rejected here — which is what makes a blind `:stable` pull safe.
4. Verified content is unpacked, `env.d` files are rendered from `basetool.env` by `render-env-d.py`, and
   the Quadlet units are reconciled through the service user's systemd instance, behind a health
   gate that rolls back on failure (`REQ-OPS-003`). A failure *before* the gate — an unwritable
   directory, a failed mirror, a failed pull — is refused up front where it can be, and otherwise
   recorded like any other failed deploy: the host tree and the pin are put back, the target backs
   off, and `DeployFailed` fires (since 2026-09-25; until then it ended the run in silence).
   A moved **provider JAR** rides the same apply (`REQ-OPS-007`, ADR-0213): extracted before
   anything changes, swapped in as the last step before the gate, and keycloak recreated together
   with the app images — only when the JAR differs byte for byte from the live one; the bundle's
   digest moves in every release, the JAR only with the module's inputs. The apply takes every re-defined unit down in **one** `systemctl stop` —
   `Requires=` takes what depends on them along — and then starts the stack in dependency order, so
   a release is one restart window in which each unit restarts once, and one gate covers images,
   units and JAR. The start of the backend runs its one-shot migration step first, as the owner role,
   so a release's migrations land inside that window and a failed one fails the gate like an
   unhealthy unit (`REQ-DATA-051`, ADR-0429). The edge is the exception: it starts first, and a re-defined edge is restarted on
   its own before the stop, so the maintenance page answers through the whole window
   (`REQ-OPS-061`, ADR-0397). Open pages show the maintenance notice through the window, and a page
   rendered by the old version offers a reload once the new one answers (`REQ-FE-040`,
   `REQ-FE-042`). A unit the release retires is stopped inside that window, never before the pull,
   and the stack it starts is the units the host has, so a renamed unit rolls forward and back by
   name (`REQ-OPS-004`). A failed gate rolls all of them back together; the log names what the release
   changed and what did not come up, because a single gate cannot tell a bad JAR from a bad image.
   (Until 2026-09-25 the JAR was swapped only *after* the gate, and its keycloak restart took the
   app down a second time.)
5. Nothing is promoted automatically: `:stable` moves only by a deliberate act in the promote
   workflow. The deploy is the *consumer* of that decision, never its author.

A restore splits this in two: `deploy.sh --install-only` ends before the start, the databases are put
back, and `deploy.sh --reapply` starts the stack behind the gate. In between the timer and the weekly
container cleanup wait, and every other run that would start something is refused (`REQ-OPS-075`,
ADR-0500).

## 6.7 Every night a backup, every week the drill that proves it

1. `basetool-backup.timer` (daily, 04:15) runs `backup.sh`: `pg_dump` of both databases, Grafana's
   SQLite, the monitoring secrets, the three `edge-*` volumes, `basetool.env`, the keystore and the
   internal TLS material, the realm export, the Keycloak providers and the **two redis ACLs** — pushed with **restic** to the
   append-only backup store, into one repository per month. The store deletes expired months itself
   (ADR-0496).
2. `basetool-restore-drill.timer` (weekly, Sunday 05:30) runs `restore-drill.sh`, which restores the
   **latest snapshot** into a throwaway PostgreSQL and checks eight artifacts, writing the result
   as Prometheus textfile metrics (`basetool_restore_drill_artifact_ok`).

The drill inspects **what a restored snapshot contains**, not what the host happens to have. That
distinction is the whole value: a host can be perfectly healthy while its backups have been
unrestorable for weeks, and only the drill can tell those apart. Procedure:
[`docs/backup.md`](../backup.md); requirements: [`backup-recovery.md`](../specs/backup-recovery.md).

## 6.8 An approved client syncs through the exchange

The building blocks are in §5.5; every rule is in
[`external-exchange.md`](../specs/external-exchange.md).

1. **Connect.** The client runs the device grant against its product's public Keycloak client; the
   member consents per capability, and the tokens are bound to the client's DPoP key. That key's
   thumbprint is the **installation**; its first request notifies the member.
2. **Service document.** `GET /exchange/v1` answers the granted capabilities, limits, the minimum
   client version and the `installationId`. The first proof lacks a server nonce and is retried
   once with the one the `401` carries.
3. **The gateway's chain**, on every request: token gate → registry gate (mirror through a 5 s
   cache, revocations uncached, scope ∩ grant, version) → limits and quota → idempotency for writes
   → schema check → relay under the gateway's own identity. The backend swaps in the acting
   member's reduced authentication and re-checks the capability (`@exchangeGate`).
4. **Pull.** A snapshot pages the resource and ends with a feed cursor; later pulls read the change
   feed since that cursor — each changed key once, its current state or a tombstone naming who
   removed it. A cursor older than the 90-day horizon is `410 CURSOR_EXPIRED` and means a new
   snapshot.
5. **Push.** A change set of at most 500 ops, with an `Idempotency-Key`. The backend plans every op
   (`REMOVED_ELSEWHERE`, `VERSION_CONFLICT`, …), asks the mass-change guard, writes through the
   domain's own services and journals each entry, all in one transaction; the feed triggers record
   the write as `client|<id>|<installation>`.
6. **Live sync.** After the commit `ExchangeLiveSync` raises the frames the member's pages listen
   on — Hangar, Blueprints, Lager, and the Materialbörse when an offer changed (§6.4); the Hangar
   frame through the hangar's `HangarLiveSync`, which builds that room for every writer. A ship
   write also reaches the open unit overviews through `HangarUnitLiveSync` (ADR-0260).

**A refinery order, written directly** (ADR-0351, REQ-XCH-051…056). Beside the draft, a
client reads the member's own orders from the refinery-order feed and writes them in one change
set: it creates an order under its own `clientKey`, follows the game's timer with updates, and
reports the pickup — without store lines when its own stock sync books the yield, with them when the
Basetool should store it as the web does. Each op echoes the section counter it touches, so a web
edit of the finances never collides with a timer update. The refinery list and detail pages follow
live, and the web shows the client's chip and „Abgeholt via <client>".

**A mass change held for confirmation.** When a batch would take the rolling 24-hour removals of
one resource past the guard's limit, the backend writes nothing and answers
`MASS_CHANGE_CONFIRMATION_REQUIRED`. The gateway stages the batch in Redis and answers `409` with a
link to `/connected-apps/confirm`. A client that resends the identical batch while it still waits
gets the same link from the gateway, and nothing reaches the backend (ADR-0281). That page consumes the staging only by an explicit request
(ADR-0110) and keeps the batch in `redis-session` for the rest of its 30 minutes. The backend checks switch, client,
capability and disconnects again, shows a dry run, and on confirmation applies it without the guard
as the installation's own write; „Verwerfen" drops it.

**An undo.** On „Verbundene Anwendungen" the member undoes a client's writes since a chosen time,
at most as far back as the journal is kept (90 days by default). The backend client waits up to 80 seconds
for the result, below the edge timeout, without retrying the write. If the answer is lost, the page
asks the member to check the result (REQ-XCH-022). From the journal, each entry goes back to
its state before the client's first write in that span, through the same domain services.
An entry changed afterwards by anything else
is skipped as `CHANGED_AFTERWARDS`, a vanished one as `GONE`. Materialbörse offers a book-out
lowered stay lowered, and a removed ship comes back under a new id without the mission units it was
detached from (§11.7a). The client sees the undo in its feed, like any web edit. A Logistician's
undo also takes back the org-stock writes journaled under them, in pools they still are a
Logistician of: the Lager's `PoolEntryCommands.restore` locks every lot involved in one ascending
pass, then removes, recreates under its own id or rewrites each entry that is still exactly as the
client left it, and audits it as `INVENTORY_ITEM_RESTORED` (REQ-XCH-046, ADR-0257 amendment 6). The
guard counts such a writer's removals per pool, not per member.

**A bulk undo.** After a malicious or faulty release, an admin undoes one client's writes for
every member on *Administration → Verbundene Anwendungen*: the dialog checks the scope (since
when, optionally one installation or resource) and shows the members and entries it reaches;
on confirmation the backend suspends the client through the registry — mirror first, so the
gateway refuses it — records the run and answers at once. A single-thread executor then works
through the members under the admin's authentication, one transaction each, with the member's
own undo semantics; a failing member rolls back alone, and one whose data another transaction keeps
locked is tried again. Each member whose data changed gets one
notification, the page refreshes the run list while it runs, and the run ends `COMPLETED` or
`FAILED` (then `ExchangeBulkUndoFailed` alerts). Re-activating the client is a separate admin
action (REQ-XCH-034, ADR-0227).

**Faulty release on job orders.** Job-order writes have no journal and no undo, so the bulk undo
leaves them alone; the operator stops the damage and the units repair it (REQ-OXCH-009):

1. switch the job-order writes off on *Administration → Verbundene Anwendungen* — every job-order
   write answers `503 JOB_ORDER_WRITES_DISABLED`, the reads go on;
2. if that is not enough, switch job orders off as a whole (`503 JOB_ORDER_EXCHANGE_DISABLED`) or
   suspend the client;
3. list the client's job-order writes in the audit viewer with its client filter;
4. have the units repair them in the web: reopen a client's cancel, set a target back, rewrite a
   comment, cancel a client's create.

Until the operator acts, the open-order cap and the daily create cap bound a looping create to 20
orders a member and UTC day, cancelled ones included; `JobOrderExchangeCapHit` fires when the caps
keep refusing.

**A draft.** `drafts/blueprints` and `drafts/refinery-orders` write nothing: the backend builds the
same preview the web's own upload builds, the gateway stages it for a one-time browser pickup and
answers the review URL, and the member saves through the ordinary path — as in §6.5.

## 6.9 A member arranges the navigation

1. **Edit.** „Anpassen" shows the star, hide and move controls; each change is a `krtFetch` write of
   one section (favourites, hidden pages, order, tab bar, appearance) with the section's `version`,
   relayed by the frontend to `/api/v1/navigation/**`.
2. **Store.** The backend writes the owner's own rows and bumps only that section's counter; a
   change that moves a page between favourites and hidden pages writes both sections in one request.
3. **Conflict.** A stale version is `409`: the write is dropped, only that section reloads and the
   hint „In einem anderen Fenster geändert" shows.
4. **Next load.** The frontend renders the registry's default with the stored choices on top; a key
   the member may no longer see is deleted through the backend, and an entry unavailable only in the
   active org unit renders greyed. Another tab shows the change on its next page load; the open
   dashboard re-reads every ten minutes (REQ-UI-032, REQ-UI-034).

## 6.10 An external catalogue run applies a source snapshot

1. Persist a running source attempt before resolving the Wiki build; nested aggregate attempts
   inherit that build. Fetch outside a database transaction through the shared paced/retry client.
2. Validate source identities and multiplicities before matching. Preserve the fetched census
   independently of committed writes; conflicting strong identities cannot be rebound by a name.
3. Apply short chunks, retrying a failed chunk row by row. Reconcile proven item duplicates in
   one owner-participating transaction, archiving source rows and preserving old local ids.
4. Permit absence cleanup only with complete, compatible presence evidence. For known Wiki
   items/vehicles omitted by the relevant scope, verify all-asset existence without importing
   internal assets; restore known false tombstones in bounded batches.
5. Persist the actual outcome and publish the catalogue change after committed writes. Readers
   invalidate catalogue caches before rendering live fragments; no-op and failed-before-write
   attempts publish no data-change event. Metrics and run history distinguish the latest attempt
   from the last complete source sweep.

Authority: [REQ-DATA-032…038](../specs/data-persistence.md),
[REQ-OBS-011](../specs/observability.md),
[ADR-0349](../adr/0349-external-catalogue-identity-presence-and-application.md).

## 6.11 An admin imports the P4K catalogue

1. **Upload.** `/admin/p4k-import` sends the file (`.json`, `.json.gz` or `.json.zst`) to
   `POST /api/v1/catalog/admin/import/p4k/jobs`. `P4kUploadGate` checks it synchronously: the size
   limits, the form by magic bytes, and the head (a complete reduced Basetool catalogue of p4kx
   0.5.7 or later, Channel `LIVE`, a Build). A refusal is a `400` `P4K_UPLOAD_REJECTED` with
   its reason, counted in
   `basetool_p4k_import_rejected_total`; no job exists (REQ-P4K-001, REQ-P4K-002).
2. **Preview.** The accepted upload is stored compressed on a PREVIEW job; the async runner streams
   it through `P4kReducedCatalogueReader` (ADR-0446), the per-kind reconcilers and
   `P4kSweeper` and writes the
   would-be result on the job and its change report beside the upload; the report expires with the
   job (REQ-P4K-015). Nothing else is written.
3. **APPLY.** An APPLY job takes the `SyncCoordinator` lock of the Wiki and UEX syncs (or fails
   when a sync holds it past the wait cap) and reads the same payload in one transaction: an older
   Build than the last run is refused; otherwise it writes `p4k_import_run`, matches every kind by
   P4K GUID first, stamps the matched rows with the run, creates playable items and ships only when
   the admin ticked the box, and stores the change report and the review cases
   (REQ-P4K-004…010). Inside the lock and before the transaction, `ScmdbSync` reads scmdb's list
   for the Build; a missing list or a failed read keeps the list in force (REQ-P4K-097). Before any
   kind is matched, `ScmdbCorrections` brings the `SCMDB` corrections in line with that list
   (REQ-P4K-098), then `P4kCorrectionOverlay` replaces the values the
   live corrections name in the parsed catalogue and reports each as `CORRECTED`; after the run,
   `P4kCorrectionRunSettlement` records the raw value each saw and opens or closes their review
   cases (REQ-P4K-092, REQ-P4K-094). A preview applies the corrections and stores nothing of them. The blueprints come after the items, the commodities and the blueprint
   categories: each matched blueprint takes the recipe of its first tier, its category, craft time and
   dismantle from the P4K, and with the box ticked a blueprint of an existing or created item is
   created (REQ-P4K-027, REQ-P4K-028). The SC Wiki blueprint sync later fills only what the P4K left
   empty and reports what differs.
4. **Sweep.** In the same transaction `P4kSweeper` stamps `p4k_deleted_at` on the P4K-known rows a
   complete kind no longer lists, on a valid census and within the 5 % mass guard unless the admin
   ticked "apply marking anyway"; a matched stamped row is cleared. Every outcome is a report row
   (REQ-P4K-011…014). Then, still in that transaction, `P4kProductKeyReview` hands the blueprints'
   produced-item GUIDs to the `ProducedItemGuidFollower`s: `PersonalBlueprintKeyUpgrade` moves every
   personal-blueprint name key that names exactly one GUID product onto that GUID — aliases, default
   set, `ProductKeyChangeParticipant`s (Materialbörse, exchange feed and journal), then the members'
   rows, merging a member's fallback row into an existing GUID row — and the name keys left over
   become `BLUEPRINT` review cases (REQ-P4K-029, REQ-INV-070).
5. **Review.** The run list, each run's report and the open review cases are read through
   `P4kImportReportService` and `P4kReviewService`; resolving a case as keep, hide or an assignment
   (a resource group, or the material of a resource that joins no single commodity) is audited, and
   a hide stamps `p4k_hidden_at`, which the pickers filter like the sweep's stamp (REQ-P4K-013,
   REQ-P4K-016). The grouped workspace checks source proposals and selected case versions under
   the import lock. A queued ship repair waits for an eligible complete APPLY (REQ-P4K-049).

## 6.12 Material provision and a connected correction

1. Inventory resolves the complete set of actual source/destination rows, lots and affected
   order/material scopes. The common lock protocol and revalidation reject a changed selection
   instead of silently widening the action after locks.
2. A normal stock provision may carry an explicit Staffel contribution selection. The Inventory-owned
   observer lets JobOrder apply that credit and reconcile final uncovered demand in the same
   transaction. Readable contribution history and privacy-safe audit accompany the effective facts.
3. An explicit correction resolves the retained provision and all known intersecting later facts
   before changing physical quantity. Current contribution and, where stock changes, Inventory
   authority are rechecked for the connected action. A historical attribution-only correction
   needs no nonexistent stock row; it does not reverse manufacture or invent a physical return.
4. After a successful commit, affected shared views refresh through the existing live mechanisms.
   A conflicting edit keeps its input and requires a deliberate retry. History explains the
   correction independently of current stock placement and notification retention.

The quantity/evidence contract and its acceptance status live in
[REQ-ORDERS-024](../specs/orders-material-claims.md); this runtime map is not a second acceptance
record.

## 6.13 Order money movements, correction and response recovery

1. The common creation command records the aUEC order and its independently versioned target in
   one transaction. Reporting an own holding, selecting a linked account, or naming an accountless
   holder begins in the order's money section. Each new applicable operation selects Bank
   handling by default. The actor can choose Bank-free handling for that operation.
2. The order edit acquires the involved account identity guards, then the hierarchy and order
   write guards. It checks current authority and compares an existing accepted attempt before
   considering the holder version of a new submission.
3. A Bank-free movement applies the source debit, recipient credit, explicit new funds and fixed
   fee in one booking. If a handover can reach the current target, the edit locks the priority
   queue before its order row. The movement, lifecycle change and audit commit together.
   Participants receive section invalidations after commit. An affected linked account can
   receive a targeted notice.
4. A selected-Bank operation uses the Bank's normal admission and decision, including the
   active-unit check for member debits. The composition
   adapter applies the linked Order effect and both domains' audit in the decision transaction.
   Pending requests can bind available order funds. Participants receive live updates and
   grouped notices after commit.
5. A purpose reassignment or its correction locks both orders in PostgreSQL ID order. A linked
   correction appends revised effects without removing its original amounts. An actual requester
   return uses the same net handover projection as the lifecycle decision.
6. Before sending, the frontend stages the original command for one hour in Redis under the
   member, login session and order. After reload the same login can query its outcome and retry
   with its original operation ID. The order rechecks
   access and reconstructs exact amounts from the accepted monetary facts; current holder and actor
   labels follow the privacy rules.

See [the aUEC order contract](../specs/orders-auec.md) for settlement and correction, and the
[Bank integration contract](../specs/orders-auec-bank.md) for coupled outcomes.

## 6.14 An admin triggers a patch change

1. The admin's page on the danger-zone tab loads the form's defaults: the label the latest P4K import
   suggests, the previous patch change's label and live time, and each kind's preset. Every change
   of the kind, the live time or an option asks the backend for a preview: each effect bean of the
   `patchchange` module counts what its module would touch before the live time, read-only.
2. Typing the label enables the trigger. The backend checks the typed label, assigns the patch
   change's id and opens one transaction inside `PatchChangeWrites.runFor`, so the exchange's change
   source writes `patch|<id>` into the transaction variable the feed triggers read.
3. Under the history's advisory lock and the Profit hierarchy's exclusive lock, which holds every
   order write off until the trigger ends
   ([ADR-0461](../adr/0461-the-patch-change-trigger-holds-the-profit-hierarchy-exclusively.md)), it
   checks the label against the previous one and the live time against the previous live time and
   now, records the patch change and runs every effect bean in a fixed order: stock, ships, refinery
   orders, currency, reputation, home location. The stock wipe reads the rows created before the
   live time, classifies them by wipe group and exception, locks the selected rows through the
   Lager's order planning (material scopes and rows, the lots needing no lock under the exclusive
   hold; the responsibility check excepted,
   [ADR-0382](../adr/0382-patch-effects-are-excepted-from-the-invalid-responsibility-gate.md)),
   classifies them again on their locked facts, ends the offers and withdraws the pledges on them and
   deletes them by id. The ship wipe locks the unlocked in-game ships created before the live time
   and deletes them through the hangar's ordinary deletion path. The refinery effect locks the
   running orders started before the live time in id order and cancels them with the patch change
   as their reason. With the currency wipe on, the job orders lock every aUEC order with money from
   before the live time in id order under the hierarchy guard, cancel the waiting Bank attempts with their Bank requests, book the holdings
   of the live time as real shortages and end the earlier commitments; then the Bank cancels the
   remaining earlier requests, locks every account and books one reset of the balances as of the
   live time, each offset stopping at zero rather than overdrawing an account, and none at all
   when a standalone reset since the live time already zeroed them
   ([ADR-0384](../adr/0384-the-currency-wipe-resets-the-bank-as-of-the-live-time.md)). An effect
   that refuses rolls the whole patch change back.
4. The record keeps the effects' counts; `PATCH_CHANGE_TRIGGERED` and each area's summary event
   commit with it. After the commit the refinery, order and Bank pages and every open
   patch-change page refresh in place, and the exchange feeds show the changes with the `patch`
   source and the patch change's `{id, label}`.
5. From then on the write-time stock merge skips every row created before the live time
   ([ADR-0381](../adr/0381-the-live-time-decides-what-a-patch-change-touches.md)).

The contract lives in [`patch-change.md`](../specs/patch-change.md) (REQ-PATCH-001…018, -040…046).

## 6.15 A member chooses a new home location after a patch change

1. A trigger with the home-location option opens its phase. After the commit the asked members'
   notification streams close; on reconnect the backend's `HomeLocationGate` (run by
   `SessionGateAccessFilter`) refuses the stream with `403 HOME_LOCATION_REQUIRED`, and the
   frontend relay hands the browser the event `home-location-gate`. A page load meets the frontend's
   `HomeLocationGate` (run by `SessionGateFilter`) instead, an AJAX call the header
   `X-Home-Location-Required`; a backend `403` of the gate discards the frontend's cached verdict
   and hands the browser over at once (ADR-0385).
2. The page `/home-location` reads the member's prompt: the curated home locations and, per current
   location, the rows (with the pool shares) and ships from before the live time. An exchange client
   reads the same prompt with the latest patch change and its wipe list through
   `GET /exchange/v1/me/patch-change` and may send the choice through
   `POST …/home-location`, which runs the same step 3 recorded as `CLIENT` (REQ-PATCH-050…052).
3. The choice names the phase its prompt showed and opens one transaction inside
   `PatchChangeWrites.runFor` of that phase. It takes the history's lock in shared mode and refuses
   with `409 HOME_LOCATION_PHASE_CHANGED` unless the named phase is the open one (REQ-PATCH-062),
   claims the member's
   `patch_change_relocation` row, takes the shared hierarchy lock, the lot locks of the old and new
   lot keys in ascending order and the rows, moves the rows in place with a new version, then locks
   the member's ships and moves them.
4. `PATCH_CHANGE_RELOCATED` commits with it; after the commit the Lager, Materialbörse and hangar
   rooms and the admin's patch-change room refresh, the exchange feed shows a tombstone for each old
   lot key and an item for each new one from the `patch` source, and the gate lets the member
   through on the next request. A client's later push against an old lot is `REMOVED_ELSEWHERE`
   with the patch change's id (REQ-PATCH-053). Each moved pool row's org-stock feed entries name the
   row, so a Logistician's stale op on it is `VERSION_CONFLICT` naming the patch change
   (REQ-PATCH-057).

Until then the member's rows and ships from before the live time are locked: the Lager's entity
listener notes every row a writing transaction changes and checks them before the commit, the
hangar checks its ship writes, and a write the lock forbids answers `409 RELOCATION_PENDING`
(REQ-PATCH-020…029, [ADR-0383](../adr/0383-a-patch-change-relocation-moves-stock-in-place.md)).

## 6.16 The weekly read of the RSI loaner article

1. **When.** The read runs a week after the last read attempt, scheduled or „Jetzt lesen“, shifted
   by up to 12 hours by a seed of that attempt, so a restart keeps the instant; an overdue read
   follows shortly after the start.
2. **Under the lock.** It waits for the `SyncCoordinator` behind a running catalogue sync or P4K
   import; an administrator's „Jetzt lesen“ is refused with `409` while the lock is held.
3. **The request.** `LoanerArticleClient` asks the Help Center API of
   `support.robertsspaceindustries.com` with the newest revision's `ETag`; a `304` confirms that
   revision.
4. **The revision.** A new content hash becomes a kept revision with its rows; a reshaped or failed
   read changes nothing. The attempt is stored with its outcome, and the open pages „Loaner-Matrix“
   refresh from the `catalogue-admin` room.

Authority: [REQ-HANGAR-021…026](../specs/hangar-loaner-matrix.md),
[ADR-0419](../adr/0419-the-rsi-loaner-article-is-the-only-loaner-source.md).

## 6.17 A ship type becomes a concept ship

1. **The trigger.** The administrator's override, an applied matrix revision or a mapping edit of
   it (6.18), a P4K review that gives or takes a type's GUID, or a ship-type merge moves the
   concept marks of types and hands every moved type to `ConceptMarkRecorder` in its own
   transaction. A P4K import only notes the marks its GUIDs moved and commits; a short follow-up
   transaction right after its commit settles them under the loaner-grants lock, and the daily
   loaner repair run settles what a failed follow-up left.
2. **The hangar and the Exchange follow.** The recorder calls every
   `catalogue.api.ShipTypeStatusObserver` once: the hangar sets the type's ships to `PLEDGE`
   without a fitted mark and releases them from planned and active missions with the gap notice,
   and the Exchange re-announces them in the ship feed.
3. **The loaners follow.** The trigger then calls `catalogue.api.LoanerGrantsObserver` (6.19) and
   records the totals it returns on its own audit event.
4. **After the commit.** Each affected member gets one `HANGAR_CHANGED_BY_CATALOGUE`, and the
   hangar, unit-overview, mission and catalogue pages refresh in place. A type that becomes flight
   ready again changes no ship; the Exchange still re-announces its ships.

A hangar write that retypes one ship to a concept type, from „Meine Schiffe“, the admin member
hangar or an Exchange change set, releases it from missions the same way in the write's
transaction; the mission side never lets a concept ship back in.

Authority: [REQ-P4K-080 and -081](../specs/p4k-catalogue.md),
[REQ-XCH-017](../specs/external-exchange.md),
[REQ-HANGAR-006 and -030](../specs/hangar-notifications.md),
[ADR-0420](../adr/0420-a-concept-ship-may-be-held-but-never-flown.md).

## 6.18 A loaner matrix revision applies

1. **The trigger.** A read keeps a new revision (6.16), an administrator resolves its last open
   text, or a read finds the article unchanged; each takes the global loaner-grants lock first.
2. **The judgement.** The pending revision waits while a text of it is open or while it drops more
   than half of the rows in force; otherwise it applies as a whole.
3. **The apply.** The revision's granting types without a P4K GUID carry the matrix's mark; every
   type whose concept mark moves goes through 6.17, and the members' loaners follow through 6.19,
   in the same transaction.
4. **Waiting, overrides and rollback.** A waiting revision tells the administrators until one of
   them applies it. Mapping edits and pair overrides take effect at once, since every read goes
   through the current ones, and an administrator can put an earlier kept revision in force again
   after its dry run.

Authority: [REQ-HANGAR-031…033, REQ-HANGAR-038…040](../specs/hangar-loaner-matrix.md),
[REQ-P4K-081](../specs/p4k-catalogue.md),
[REQ-ADMIN-001](../specs/admin-catalog-completeness.md),
[ADR-0419](../adr/0419-the-rsi-loaner-article-is-the-only-loaner-source.md).

## 6.19 The loaners follow a trigger

1. **The locks.** A catalogue trigger holds the global loaner-grants lock exclusively for its own
   short transaction; a P4K import holds it only after its commit, in its settlement. Every write
   that can change a member's loaners takes it shared, then the members' loaner locks, before any
   ship row; a member's own write waits at most 1.5 s for both and is otherwise refused with
   `409 HANGAR_LOANERS_BUSY`
   ([backend-concurrency](../agents/backend-concurrency.md), ADR-0421 amendment 1).
2. **The reconcile.** `LoanerHoldings` computes what the members' own ships grant through
   `catalogue.api.LoanerGrants` and applies the difference: a new loaner is inserted, an ended one
   is removed like a ship with the gap notice, and a kept one's stored granting types are rewritten
   when they changed. The change log carries each of these into the Exchange's loaner feed. A
   member's write reconciles that member; a catalogue trigger the owners of the concept types it
   regranted (step 3) or whose mark it moved, and a ship-type merge every member who holds a loaner
   or a granting ship (ADR-0421 amendment 3).
3. **The record.** Each changed member gets `HANGAR_LOANERS_RECONCILED`, and the hangar pages
   refresh after the commit. The unit overviews refresh where a held concept type's loaners
   changed: the trigger compares the concept-ship grants it started from, noted with its lock, with
   those it leaves (REQ-HANGAR-013, ADR-0421 amendment 2). The loaner matrix pages and the column
   „Loaner" of `/ship-data` refresh when the trigger wrote the matrix's pairs, settings or names,
   or when the grants or a ship type's name, P4K GUID or retirement changed since its start
   (REQ-HANGAR-040, ADR-0421 amendment 3).
4. **The daily repair.** `loaner_reconcile` runs the same reconcile for every member who holds a
   loaner or a granting ship and counts what it repairs; a repaired member also refreshes the unit
   overviews of their concept ships, since the run cannot tell what left the loaners stale
   (ADR-0421 amendment 3).
5. **Merges and the import.** The account and ship-type merges drop a loaner the member would hold
   twice; the hangar import sets aside the possible loaners its file lists and asks the member.

Authority: [REQ-HANGAR-034…037, REQ-HANGAR-041](../specs/hangar-loaners.md),
[REQ-HANGAR-015](../specs/personal-hangar-overview.md),
[REQ-HANGAR-043](../specs/hangar-notifications.md),
[REQ-XCH-058…060](../specs/external-exchange.md),
[ADR-0421](../adr/0421-loaners-are-system-managed-ship-rows.md).

## 6.20 A client reads a catalogue domain

1. **The build.** Every 15 minutes `ExchangeCatalogSnapshotScheduler` asks the catalogue for its
   sync lock without waiting; while an import or sync holds it, the tick is skipped. Holding it, the
   builder reads each catalogue domain in one read-only transaction through `catalogue.api` and
   packs the `member` and `public` rows, ordered by `bt`, into pages of at most 1 MiB or 1000 rows.
   A variant whose SHA-256 over pages and redirects differs from its current version's gets the
   next version; the previous one is marked superseded (REQ-CATX-006, ADR-0466).
2. **The entry point.** The client sends `GET /exchange/v1/catalog/<domain>` with
   `If-None-Match`. The gateway checks the token, the route's scope and the registry grant, relays
   to the backend, checks the answer against `catalog-entry` and answers `304` when the version is
   unchanged, else `200` with the version as ETag and `private, max-age=300` (REQ-CATX-004).
3. **The pages.** After a version change the client fetches the pages the entry point names; each
   is immutable and checked against `catalog-page` (REQ-CATX-005). A page of a version superseded
   more than 7 days ago answers `410 CATALOG_VERSION_EXPIRED`; the client fetches the entry point
   again (REQ-CATX-007).
4. **The cleanup.** Every night `ExchangeCatalogRetentionTask` deletes the expired versions with
   their pages.

Authority: [REQ-CATX-001…027](../specs/catalogue-exchange.md),
[ADR-0465](../adr/0465-the-catalogue-reaches-clients-in-a-member-and-a-public-variant.md),
[ADR-0466](../adr/0466-catalogue-domains-are-delivered-as-versioned-snapshots.md).

## 6.21 A member computes a trade route

1. **The gate.** The planner's request passes the member gate and the tool switch; while the switch
   is off it answers `404 TRADE_ROUTES_DISABLED` (REQ-TRADE-165, REQ-TRADE-168).
   The ship picker requests a summary. Selecting or restoring a ship with saved loadouts
   resolves its outfits after checking the gates, ownership and visibility again (REQ-TRADE-017).
2. **The job.** The backend answers `202` with a route job held in Redis, or the result of a matching
   finished job at once (REQ-TRADE-039, REQ-TRADE-040). A worker of the search lane runs it on its
   replica's snapshot; a full lane answers `503` and counts the refusal (REQ-TRADE-042,
   REQ-TRADE-178). If every result needs an unconfirmed sale, the same worker uses the remaining
   time to seek an alternative with known sale quantities on the same snapshot. The comparison never
   starts another job ([ADR-0524](../adr/0524-trade-route-demand-evidence.md)).
3. **The progress.** Each status change and intermediate result publishes to the member's room
   `traderoutes:{userId}`; the page fetches the job state and replaces the route in place, polling
   while the socket is down (REQ-TRADE-041, REQ-TRADE-183).
4. **The end.** The job ends at completion, at the 60-second deadline or on "stop"; the outcome
   counts in the route-job metrics and writes no audit row (REQ-TRADE-175).
5. **The price ranges.** They are read when an answer is written and enter no computation, so a stored
   or cached route shows today's (REQ-TRADE-199). Leaving a stop or completing the flight at its
   last stop updates the anonymous daily range in the same transaction.
6. **New data.** After the next price sync the room `traderoutes-data` makes the open page show "new
   prices – check route"; the route changes only on the member's click (REQ-TRADE-008,
   REQ-TRADE-186). The same price chunks keep changed public quotes for offline comparison
   ([ADR-0525](../adr/0525-uex-market-observations.md)). The price range job expires these
   observations separately from the reports it uses to calculate ranges.

Authority: [`trade-routes.md`](../specs/trade-routes.md),
[ADR-0473](../adr/0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md),
[ADR-0504](../adr/0504-trade-routes-count-with-average-prices-and-a-margin-and-show-ranges-as-a-hint.md).
