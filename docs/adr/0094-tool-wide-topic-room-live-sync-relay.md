# ADR-0094 — Tool-wide topic-room live sync over one multiplexed WebSocket with Redis pub/sub fan-out

- **Status:** Accepted (amended 2026-10-01, 2026-11-14, 2026-11-23 — the job-order create publishes from the backend, [ADR-0407](0407-job-orders-on-the-exchange.md); 2026-12-27 — the first join, [ADR-0505](0505-a-page-says-from-when-its-state-is-when-it-joins-a-room.md))
- **Date:** 2026-07-10
- **Deciders:** @greluc
- **Related:** REQ-FE-015 · REQ-FE-010 · REQ-NOTIF-006/-010 · REQ-OBS-011 · ADR-0031 (mission relay — generalized here) · ADR-0016 (notification SSE — its Redis deferral is discharged here) · ADR-0079 (Redis AOF/noeviction) · ADR-0084 (readiness excludes optional externals) · ADR-0085 (5000-account capacity) · #1102 · #1115 · #1120 · #1241 · #1243 (publish-amplification bounds) · #1236 (legacy-alias removal) · #1307/#1309 (Lager) · #1235 (Phase-3 completion)

## Context

REQ-FE-010 states the live multi-user sync standard broadly — *"on any surface where several
users can see the same state, a peer's change propagates to the others without a manual
reload"* — but the implementation covers exactly one surface fully (mission detail, ADR-0031)
plus a hand-forked copy for the Materialbörse board. Three registries of the same
single-instance shape exist side by side:

1. `MissionPresenceWebSocketHandler` / `MissionPresenceService` — per-mission rooms, presence
   dots + `changed` relay, in-memory `sessionsByMission` (ADR-0031 names this the Redis
   swap-out point and knowingly defers it).
2. `MaterialboardPresenceWebSocketHandler` — a fork of (1): one global room, relay-only.
3. `NotificationStreamService` (backend) — per-user SSE emitter queues; its Javadoc carries
   the "multi-instance fan-out via Redis pub/sub is a noted follow-up (ADR-0016)" caveat.

Issue #1102 (owner-confirmed scope) closes the coverage gap tool-wide — operations (#1115),
the mission Verwaltung Organisation panel (#1120), the Aufträge queue and the Kartellbank —
and explicitly forbids a bespoke second sync stack per surface. Two sizing constraints are
binding: **5000 registered accounts and ≥200 concurrently active users** (extending
ADR-0085), and no regression of the shipped mission behaviour (its two-browser-context e2e
tests are the anchor).

Exploration surfaced one requirement that dominates the transport choice: **cross-topic
publishes**. A requester (or an anonymous guest) creating an order on `/orders/create` must
make the staff queue re-fetch, although requesters are *excluded* from viewing that queue; a
bank employee confirming a booking request must reach the staff room, the affected account
room(s) and the org-unit member room in one action; an org-unit responsible holder's owner
approval must reach the staff rooms they cannot join.

## Decision

### One multiplexed socket per tab — `/ws/sync` with topic rooms

Replace the per-resource socket model with **one WebSocket per tab** carrying
`subscribe` / `changed` / presence frames that name a **topic** (`mission:{uuid}`,
`operation:{uuid}`, `order:{uuid}`, `orders`, `bank:{accountId}`, `bank`, `orgunit-bank`,
`materialboard`). A server-side **topic registry** (`LiveSyncTopicClass`) is the single
source of truth for each class: section whitelist, scope (global vs per-resource),
presence flag, and the authorizing check. A parity test derives the client seam maps from
the shipped JS and asserts set-equality with the registry, turning the REQ-FE-010
"three mirror points" convention into a build gate.

Per-page sockets (the straight generalization) were rejected because publish and
subscription would stay welded together: a page that must notify a room it may not join has
no channel at all, and the bank surfaces would need 3–4 parallel sockets per action page.

### Authorization: subscribe strictly, publish loosely, both bounded

- **Subscribe** requires the per-topic authorizing check (the same read the page performs:
  `GET /api/v1/missions/{id}`, `GET /api/v1/operations/{id}`, `GET /api/v1/orders/{id}`,
  capabilities `canViewJobOrders` for the queue, the bank staff/org-unit account reads with
  a try-both fallback, local role checks for the global staff/member rooms). Checks run
  **asynchronously** on a dedicated bounded executor (16 threads, queue 2000) — never on the
  WS container thread — answering `subscribed` / `denied`. Explicit 403/404 denies; an
  indeterminate verdict (a lapsed captured token, a transient backend error, executor
  saturation, a probe that threw) resolves in the class's fail direction: **open** for a
  non-presence class (ADR-0031 semantics: only opaque section keys cross the socket, every
  fragment re-fetch re-authorizes per viewer) but **closed** for the one presence-enabled
  class (`mission`), because an allowed subscribe there immediately emits an editor-presence
  snapshot (pseudonymous ids + callsigns) — cross-user identity data the opaque-keys argument
  does not cover, so an unverified presence subscribe is refused (F1).
- **Publish** (`changed`) requires only an authenticated socket, a known topic, the topic
  class's section whitelist and the per-session token bucket (burst 40, refill 20/s) — **no
  subscription**. This widens ADR-0031's trust delta from "viewers of the resource can emit
  spoofed signals" to "any authenticated member can emit them for any topic". We accept it:
  the signal still carries no data and can only trigger re-fetches each receiver is
  authorized for; receivers clamp to ≤ ~2.5 re-fetches/s/section via coalescing regardless
  of publish rate; and the population able to abuse it (invite-gated realm accounts) is the
  population ADR-0031 already trusts. The spoof-proof server-side trigger interceptor stays
  the not-taken heavier option, unchanged from ADR-0031.
- **Two amplification bounds cap the publish-without-subscription lever** (F2 / #1243): the
  amplification factor is `K sockets × publish-rate × room-viewers`, so beyond the per-session
  bucket (which bounds one socket's rate) we bound the other two multipliers. A **per-user
  socket cap** (`MAX_SOCKETS_PER_USER = 20`, on the multiplexed `/ws/sync` socket — one per tab,
  so far above any legitimate multi-tab use) bounds `K`; a refused socket is closed with an
  application close code (`4029`) the client recognises to back its reconnect off rather than
  hammer. A **per-topic token bucket** (`TOPIC_CHANGED_BURST = 200`, refill 100/s, on top of the
  per-session one) bounds a room's *aggregate* accepted-frame rate across all publishers, so no
  set of sockets can amplify one (chiefly global) room's fragment-refetch fan-out — it is the
  bound that holds when many publishers each stay under their own per-session limit. Server-side
  publishes (`publishFromServer`) and peer-replica deliveries (`deliverFromFanout`) bypass the
  per-topic bucket: the former is trusted and already request-rate-limited upstream, the latter
  was already accepted on its originating replica. Both bounds degrade to a *bounded re-fetch
  rate* (a dropped `changed` frame → a peer reloads on its own cadence), never data loss; the
  per-topic map is reaped of idle buckets so it stays bounded to active rooms. The legacy
  per-resource sockets stayed outside the socket cap — they could only reach their single
  bounded-audience room — and have since been removed (#1236), so every socket is now the
  capped multiplexed one.
- **Server-side publish hook** (`LiveSyncLocalBus.publish`, delegating to
  `LiveSyncWebSocketHandler.publishFromServer`) exists for mutations that reach the frontend
  without a client socket. The job-order create no longer uses it: the backend publishes the
  create's `orders/queue` frame after the commit for the web and the exchange alike (ADR-0407).

### Redis pub/sub fan-out — frontend relay and backend SSE

- **Frontend relay:** on an accepted `changed` frame the handler relays locally first
  (today's exact fan-out, origin session excluded), then publishes
  `{"v":1,"topic":…,"sections":[…],"origin":"<instanceUuid>"}` to `basetool:livesync:changed`
  fire-and-forget. Instances skip their own messages on consume and relay the rest to their
  local rooms. Redis being down therefore degrades to exactly today's single-instance
  behaviour — never worse.
- **Backend SSE:** `NotificationEventListener` publishes through a `NotificationFanout` seam.
  The default bean delivers locally (byte-identical to today); the Redis bean delivers
  locally first, then publishes the recipient subs to `basetool:notify:published` with the
  same origin-skip consume. The polling fallback (REQ-NOTIF-006) remains the correctness
  guarantee. This discharges the ADR-0016 deferral. The backend gains its first Redis
  dependency: `spring-boot-starter-data-redis`, a new `net-redis-backend` compose network,
  and property-gated config (`app.notifications.redis-fanout.enabled`, default **off**, prod
  **on**). Redis is deliberately **not** added to the backend readiness group and the Redis
  health indicator is disabled wherever Redis is absent — the ADR-0084 lesson: an optional
  enhancement must not flip a container unhealthy or trigger deploy-gate rollbacks.
- **Presence dots stay per-instance.** Only `changed` frames cross Redis. Cross-instance
  editing-awareness dots would need shared TTL state or presence-frame mirroring for a
  cosmetic feature; multi-instance *change propagation* is the goal. Consequence: viewers on
  different replicas see different dot sets. Tracked as a follow-up issue.

  > **Superseded by [ADR-0126](0126-cross-instance-editor-presence-via-snapshot-gossip.md)
  > (#1237).** The follow-up landed: presence is mirrored on a second channel
  > (`basetool:livesync:presence`) as a **full per-origin snapshot** re-gossiped every reaper
  > tick, which needs neither shared TTL state nor delta ordering — the assumption that made the
  > cost look prohibitive here. The `changed` relay below is unchanged.

### Migration and compatibility

- The generic handler ports the mission handler 1:1 including all #1149/#1150 hardening
  (`ConcurrentWebSocketSessionDecorator(5 s, 512 KB, TERMINATE)`, bin-lock room registries,
  reaper, `sendSafe` exception set). The presence store is renamed
  `LiveSyncPresenceService` with `String topic` keys; meter names stay unchanged
  (REQ-OBS-011 treats a rename that breaks a dashboard as incomplete) and gain a bounded
  `topic_class` label.
- The legacy paths `/ws/missions/{id}/presence` and `/ws/materialboerse/board` were
  registered on the generic handler for **one release** (handshake stuffs an implicit topic;
  frames without a `topic` field resolve against it) so tabs opened before the deploy kept
  their live sync after reconnect instead of going silently stale. They were **removed in

  # 1236**: the two handshake interceptors and their `addHandler` registrations are gone, the

  `/ws/missions/**` and `/ws/materialboerse/**` `SecurityConfig` matchers dropped, and
  `mission-presence.js` migrated fully onto the `mission:{id}` topic room of `/ws/sync`. The
  generic handler's per-resource (legacy-mode) branch was dead once no path registered it and
  was removed in #1182, so the handler now supports only the multiplexed `/ws/sync` socket.

- The per-frame section count is bounded by two independent gates: each class's section
  whitelist (a `changed` frame keeps only keys in `LiveSyncTopicClass.allowedSections()`, so
  the effective ceiling is that class's size — the order topic has the largest at 9) and a
  defensive raw count cap `MAX_CHANGED_SECTIONS = 16` that also bounds the parse of an
  oversized array. The count cap sits above every class whitelist, so it never clips a
  legitimate frame; it only backstops a crafted one.

### Capacity model (5000 accounts / ≥200 concurrent, extends ADR-0085)

Assume ~300 open tabs per instance (200 users × ~1.5 tabs), 1–3 subscriptions each.
Sockets: ~300 — trivial for Tomcat NIO; decorator buffers only under backpressure
(worst case 150 MB, TERMINATE evicts). The per-user socket cap (20) sits ~13× above that
expected per-user tab count, so it never clips a real user at 200 concurrent, only a crafted
fan-out of sockets. Relay fan-out: largest (global) room ≤ 200
subscribers → ≤ 200 sends of ~60 B per frame; a single hostile publisher is per-session
bucket-capped at 20 frames/s, and the whole room is per-topic bucket-capped at 100 accepted
frames/s regardless of how many sockets publish (F2/#1243) → ≤ 20000 sends/s worst case per
instance (~1.2 MB/s of 60 B frames, trivial), independent of publisher count. These bounds are
deliberately generous — sized to never clip a real 200-user room, only a crafted flood — because
the binding path is not the relay send but the **re-fetch herd**: one frame into a
200-viewer global room triggers per-viewer fragment GETs, so global-room receivers use a
**1500 ms coalesce window** (detail topics keep 400 ms), both full-jittered (#1125), which clamps
the GET herd to ~130/s worst case / ≤ 30/s realistic *independent of the relay rate* (a room
flooded at the full 100/s still coalesces to one refetch per viewer per window) against reads
already slimmed by ADR-0081/#1170; `FrontendBackendFanoutHigh` stays the amplification watchdog.
Deploy reconnect storms (~600 subscribe auths spread over the 1–30 s jitter ≈ ≤ 20/s) sit far
under the 16-thread / 2000-deep authorize executor's capacity, so saturation is not reached at
200 concurrent; if it ever were, the verdict resolves in the class's fail direction (open for a
non-presence class, closed for `mission` presence, F1). SSE stays
within the existing 1000-slot relay pool (~300 emitters expected). Redis pub/sub adds no
keys, so the ADR-0079 384 MB/noeviction budget is untouched; the worst-case recipient
payload (all 5000 subs) is ~180 KB.

The **container envelope** holds at this scale. Both apps run Tomcat on **virtual threads**, so
the ~300 concurrent WS sockets and ~300 SSE emitters are not platform threads and do not count
toward the `pids: 2048` cap — that cap now bounds only the fixed platform-thread pools (Tomcat
carriers, NIO pollers, the bounded subscribe-auth / Redis-listener executors, GC/JIT), a few
hundred threads with the F2/#1243 widening still leaving generous headroom; the July
native-thread-OOM (unbounded per-message spawn) is structurally gone. Frontend heap (~768 MB of
the 1024 MB limit) absorbs the ADR-0094 150 MB decorator-backpressure worst case; backend heap
and `db-backend`'s `max_connections=150` (over the 100-slot Hikari pool) are unchanged by
live-sync (the socket carries no data; refetches hit existing, coalesce-bounded endpoints). The
one envelope gap the epic introduces is **file descriptors**: the frontend now holds one
`/ws/sync` socket per tab plus a notification-SSE relay per viewer, so the previously-inherited
default `nofile` is pinned explicitly and generously (65536, ~25× the ~2-3 k fds expected at 200
concurrent) on both apps so a socket surge can never hit "too many open files".

## Consequences

- **One stack instead of three.** The mission and Materialbörse forks are deleted; new
  surfaces are a registry row + a page seam map + broadcasts, not new transports. The
  notification SSE rides the same pattern on the backend.
- **Multi-instance correctness for change propagation and SSE** the moment a second replica
  ships; a Redis outage degrades to single-instance behaviour with polling as the SSE
  fallback. Delivery stays best-effort (reconnect resync recovers; no ordering guarantees). A change
  between loading a page and its first join is recovered as [ADR-0505](0505-a-page-says-from-when-its-state-is-when-it-joins-a-room.md) says.
- **Peers stop 409ing on stale versions** on every covered surface: a peer's fragment
  re-render ships fresh `data-version`/`data-field-version` attributes (the ADR-0031 benefit,
  now tool-wide — the #1120 party-lead stale-version defect class disappears structurally).
- **Wider publish trust surface, quantified and bounded** (see Decision). Reviewers should
  treat the token bucket, per-class whitelists and receiver coalescing as the load-bearing
  bounds.
- **The backend joins a Redis network for the first time** — compose topology changes, which
  makes this release's deployment a manual, runbook-driven one
  (`docs/archive/LIVESYNC_ROLLOUT_RUNBOOK.md`: clean `down` + redeploy because the in-place `up`
  strands containers on network changes, plus an ACL pre-check that the `default` user's
  explicit `users.acl` entry retains `&*` channel permissions for the two channels).
- **Every deferral recorded here has since been discharged.** Presence dots were per-instance at
  the time of this decision; cross-instance presence landed in #1237
  ([ADR-0126](0126-cross-instance-editor-presence-via-snapshot-gossip.md)), so presence now rides a
  **third** channel, `basetool:livesync:presence`, which the `default` user's `&*` grant already
  covers. The baselined drop-rate alert landed in #1238 (`LiveSyncRelayDropsSustained` plus
  `LiveSyncSectionKeySkew`, thresholds measured over 21 production days). The one-release legacy
  alias removal landed in #1236.

  The **Phase-3 surfaces are done** as well: Lager shipped as the `inventory` room (#1307/#1309),
  and Raffinerie, Rollen (`/members`), Org-Struktur (the admin editor plus the Organigramm) and the
  `/missions` list shipped in #1235 as the `refinery`, `members`, `org-structure` and `missions`
  rooms. All four are global rooms with the 1500 ms coalesce window; three of them publish through
  the `LiveSyncLocalBus` server seam rather than the client, because their mutations navigate away
  or happen on a different page than the list they invalidate — the same reasoning that put the
  anonymous order-create on that seam, now the general rule (see REQ-FE-015).

  Two consequences of that rollout are worth recording. The `org-structure` room is the first
  shared by **two different pages** rendering disjoint parts of one whitelist, so its parity check
  is a subset-plus-union assertion rather than set-equality — set-equality per page is impossible,
  and subsets alone would let an orphaned registry key through. And it is deliberately
  **authenticated-only** rather than ADMIN-gated even though the editor is ADMIN-only: the
  Organigramm is member-visible, so gating the room would cut members off from their own chart.
  The per-fragment authorization the `bank` staff room already relies on for its management-only
  `grants` section is what keeps the admin sections protected.

  The one gap that rollout left was a *page* limitation rather than a relay one: the refinery
  **detail** page published but could not receive, being a classic form-post surface with no
  fragment seam. #1238 closed it — first the REQ-FE-001 conversion (two seams, `?fragment=order` /
  `?fragment=store`, with save and store re-rendering in place), then the scoped
  `refinery-order:{id}` room on top.

- **A surface has to be a fragment-swap surface first.** That ordering is the general lesson, not a
  refinery detail: the registry row is the cheap part, the REQ-FE-001 conversion is the work, and a
  navigate-away write path is the tell that a surface is not ready for a room at all. A room added
  to a page that navigates away has nothing to re-render and no receiver to target.

- **A scoped room and its global sibling need distinct metric labels, not just distinct prefixes.**

  # 1238's class took the wire prefix `refinery-order` and the label `refinery_order` alongside

  # 1235's global `refinery` / `refinery_queue`. `LiveSyncTopic.parse` would have coped with a shared

  `refinery` prefix by its id segment (as `bank` does), so the prefix choice is cosmetic; the
  **labels** are load-bearing, because `order`/`orders` and `mission`/`missions` showed that
  near-identical `topic_class` values read as one accidental duplicate series on the ops dashboard.

- **Cross-publishing belongs wherever the knowledge is, and must not be done twice.** A refinery
  store refreshes the queue, books stock into the Lager, and can consume a job-order earmark. The
  first two are published **server-side** by `RefineryOrderWriteController` (#1235), which also
  covers the no-JS path from the same call site; the third stays **client-side**, because only the
  store dialog knows which job orders its rows picked. #1238 initially broadcast `inventory`/`stock`
  from the client too — a duplicate of the server-side poke that only became visible when the two
  branches merged. A duplicated poke is merely wasteful (receivers coalesce); the opposite mistake —
  a raw `sendChanged` outside any seam map whose key the relay silently drops — strands exactly the
  peers it exists for. So `LiveSyncSectionMapParityTest` pins the surviving client call's keys
  against the target room's whitelist *and* asserts the server-owned ones are absent.

## Amendment 2026-10-01 — subscribe authorization fails closed

The "open for a non-presence class" fail direction of the Decision section is **withdrawn**
(audit S-06). An indeterminate outcome — a 401, a 5xx, a probe timeout or transport error, a
missing or expired captured token, missing captured authorities for a role-gated room, a saturated
authorizer executor — now refuses the subscribe with reason `indeterminate` for **every** class
that needs a check (`LiveSyncTopicClass#needsCheck`: a backend probe, a capability, a local role or
the personal-room subject); the `orders` capability probe also denies on 403/404. The one remaining
admission without a verdict is a class authorized by the socket's authentication alone, whose
verdict is `ALLOW` anyway. Because the handshake token and authorities are a snapshot, a
`subscribe` on a socket whose recorded token expiry has passed (5 s skew) closes the socket with
code `4401`; the client reconnects, the handshake refreshes token and authorities, and the topics
are re-subscribed. A probe that answers 401 on a live socket (a token revoked before its expiry)
takes the same path: the subscribe is denied and the socket is closed with `4401`. For any other
indeterminate outcome the client re-subscribes the topic itself, up to 5 times with a jittered
exponential delay (1 s plus a random share of 1 s doubling to 30 s), so a transient backend fault
does not cost the tab its live updates; a successful subscribe or a new socket restores the budget,
and an `authz` deny stays terminal. The publish side, the bounds and the rest of the decision are
unchanged.

## Amendment 2026-11-14 — a page may ask for its own read first

A class authorized by two reads (the try-both fallback, today `bank:{accountId}`) runs them in a
fixed order, so the page that performs the second read itself paid a routine refusal of the first
at every subscribe and every two-minute re-authorization; production logged the bank staff read's
403 at `WARN` every two to five minutes for a member on an org-unit account page. A `subscribe`
frame may therefore carry `fallbackFirst: true`, and the relay keeps it per room: the subscribe and
every re-authorization of that room run the fallback read first. The bank staff account page sends
it; the org-unit page sends nothing and gets the org-unit read, the class's primary. The hint
orders the reads and never decides: the room is admitted when either read answers 2xx and refused
only when both refuse, an indeterminate first read still fails closed without the second, and a
class without a fallback ignores the field. Owner decision of 2026-11-14 (REQ-FE-015).

## Alternatives considered

- **Per-resource sockets (straight generalization of ADR-0031).** Rejected: cannot express
  publish-without-membership (requester/guest order creates, org-unit owner approvals into
  staff rooms) — no number of parallel sockets fixes an authorization-refused handshake —
  and multiplies connections 3–4× on bank action pages. Grafting a `topic` field onto an
  arbitrary open socket is this decision with extra connection overhead.
- **Server-side triggers on every write route (interceptor + endpoint→section map).**
  Cleanest trust model, but duplicates the mutation→section knowledge that already lives in
  the page seam maps across ~dozens of routes, and diverges from the shipped chokepoint
  pattern. The `LiveSyncLocalBus` seam keeps this door open per-endpoint without adopting it
  wholesale.
- **Uniform Redis path (origin instance consumes its own message instead of local-first).**
  Rejected: makes local delivery depend on Redis health, so a Redis outage would break
  single-instance live sync — a regression the local-first + origin-skip flow avoids at the
  cost of one UUID comparison.
- **Cross-instance presence dots now (shared Redis state or mirrored presence frames).**
  Deferred: meaningful new surface (TTL coordination, snapshot reconciliation) for a
  cosmetic awareness feature; the store is already the single seam, so it retrofits cleanly.
  *Taken in #1237 ([ADR-0126](0126-cross-instance-editor-presence-via-snapshot-gossip.md)),
  and the retrofit was indeed at that seam. The "TTL coordination + snapshot reconciliation"
  cost estimated here turned out to be avoidable: a periodically re-gossiped **full** snapshot
  per origin needs neither. Shared Redis state was rejected there for a reason this ADR would
  have shared — it puts Redis on the read path of every presence broadcast.*
- **STOMP/SockJS or a message broker for the client channel.** Rejected as in ADR-0031: the
  hand-rolled frame protocol is tiny, shipped and hardened; a broker adds dependency and
  operational surface without changing any bound that matters at 200 concurrent users.
