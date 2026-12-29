# Sync guide

How a client keeps its local data and the member's Basetool in step without losing or resurrecting
anything. The member edits the same data in the web, in the app and possibly in a second copy of your
client, so the server's state is never "yours". The rules below are what makes a sync safe; the
resource pages have the details of each route.

## Before the first sync

1. Read the [service document](resources/connect.md#service-document--get-exchangev1) and offer only
   the features whose scopes it lists.
2. [Label the installation](resources/connect.md#label-the-installation--post-exchangev1meinstallation)
   and store `installationId`.
3. Run the [account check](resources/connect.md#account-check--post-exchangev1meaccount-check) with
   the handle from the game log. Sync only on `match`, or after the member confirmed the account.
4. Settle names with [`catalog/resolve`](resources/catalog.md) and keep the `guid` it answers for a
   blueprint, else the `bt`.

## The baseline

Keep, per resource and per installation, the **baseline**: the server's state as of your last
completed sync, and the feed cursor that goes with it. Every decision to remove something is made
against the baseline, never against a guess.

## Pull before push

Every sync cycle starts by reading the feed to its end — until `hasMore` is `false` — and applying it
locally, tombstones included. Only then compare, and push what changed locally since the baseline.
After a push, read the feed again: it shows your own writes as the server stored them, and that state
with its cursor is the new baseline. A change result carries no cursor in `v1`: the schema reserves
a `cursor` property, but the server does not send it, so do not wait for one.

## The first sync is add-only

On the first sync there is no baseline, so the client cannot tell "the member removed this" from
"this was never here". Therefore the first sync only **adds**:

- blueprints the server does not have;
- stock lots the server does not have, with `expectedQuantity` 0; a lot both sides have with
  different quantities is for the member to decide, not for the client;
- ships only after the link step below.

It removes nothing and lowers nothing. After it, the snapshot plus your additions is the baseline.

## Ships: link before create

The member's hangar usually already exists. On the first sync, match your ships to the server's
snapshot and send a `link` for each match before any `upsert` without `shipId`; otherwise every
matched ship is created twice. Links belong to one installation, so a second installation links its
own ids. See [ships](resources/ships.md#links).

## Ships: the Basetool's type status

Show whether a ship type is flight ready from the Basetool's `typeStatus`, not from UEX's
`is_concept`, which decides nothing in the Basetool. Every ship of the feed carries the status of its
type and is in the feed again when that status changes; for a type the member holds no ship of,
`catalog/resolve` answers `typeStatus` and `holdable` on each ship type it returns. See
[ships](resources/ships.md#a-ship) and [the catalogue](resources/catalog.md).

Name the type of a ship you read from the RSI hangar by its store name, `rsiName`, beside the
`name` and any key you hold. The Basetool keeps RSI's store names of the ship types its curated
pledge dataset covers, concept ships no game file lists included, so such a type resolves without
a guess from the display name; for a type without a store name the `name` still answers
([catalogue](resources/catalog.md)).

Before you create a ship or change its type, resolve the type: a change set takes exactly the types
`catalog/resolve` answers `holdable: true` and refuses the others with `SHIP_TYPE_NOT_HOLDABLE`.
Keep a refused ship local and resolve its type again on a later sync. Send `origin: PLEDGE`, or no
`origin`, for a ship of a concept type; `IN_GAME` or `UNKNOWN` for it is refused with
`ORIGIN_SET_BY_TYPE`.

## Ships: loaners are not ships

Never send the loaners you read from the RSI hangar as ships. The server cannot tell a loaner from a
ship the member bought, so every one you push becomes an own ship in the member's hangar. See
[ships](resources/ships.md#changing-ships--post-exchangev1meshipschanges).

The Basetool keeps the member's loaners itself, from the ships the member holds, and serves them in
a feed of their own, [`GET /exchange/v1/me/loaners`](resources/loaners.md). Follow it like the ship
feed: a snapshot once, then the changes with the cursor. Loaners appear and disappear without any
write of yours, when the member's ships, the concept marks or the loaner matrix change, so hold
them as the feed says and match them against the loaners of the RSI hangar by their type. A loaner
that ends arrives as a tombstone; one granted again later is a new entry with a new `loanerId`.
Show hidden loaners only where the member asks for them, as the Basetool does.

Change a loaner's location, fitted mark, unit or hide mark through
[the loaner change sets](resources/loaners.md#changing-loaners--post-exchangev1meloanerschanges),
and only when the member asks for it, for example when they hide a loaner in your client. We
recommend not mirroring the RSI hangar's view of the loaners into the Basetool: the member may have
hidden or placed them there on purpose, and a bulk `hide` asks the member to confirm it. No change
set creates or removes a loaner; it ends only when the member stops holding it.

## Ships: loaner entries in third-party exports

Some exports list the member's loaners as ordinary ships without marking them; CCU Game's Fleetview
export does. Before you write ships from such a file, read
[`GET /exchange/v1/loaner-matrix`](resources/loaners.md#the-loaner-matrix--get-exchangev1loaner-matrix)
once per session and recognise the loaner entries with its `possibleLoaners`, as the Basetool's own
import does:

- Only the file's own ship types grant: an entry is a possible loaner when its type is among the
  `loaners` of a `possibleLoaners` entry whose `shipType` the file holds as well.
- Set aside at most one entry per loaner type, preferring one without a name of its own; every
  further entry of that type is a ship the member bought.
- Let the member decide what an entry set aside is; never push one as a ship on your own.

Show the loaners a type grants with `items`, and the member's own loaners from
[`GET /exchange/v1/me/loaners`](resources/loaners.md), never with `possibleLoaners`: it holds pairs
the Basetool does not grant.

## Refinery orders: your own key

Give every order your client creates a `clientKey` of your own and keep it with the order. A
`create` that is retried, or sent by a second installation, is then refused `ALREADY_EXISTS` with
the existing order's `id` instead of making a second order: adopt that id. Two creates under one
key that arrive at once are decided one after the other, so the second also answers
`ALREADY_EXISTS`. Later ops can name the
order by the same key, and the feed and its tombstones carry the key to your client only. Each op
echoes the counters of the sections it touches, `gameData` or `finances`, so your timer updates
never collide with a finance edit in the web. See
[refinery orders](resources/refinery-orders.md#counters-in-a-change-set).

## Removing

Remove on the server only what is **in the baseline and gone locally**: a diff against the last
synced state. Something on the server that is not in your baseline was added elsewhere — take it in
locally, never remove it. Something in your baseline that the feed reports removed was removed
elsewhere — drop it locally.

## Tombstones and never re-adding

A tombstone's `removedBy` names who removed the entry:
`{channel, clientId?, installationId?, patchChange?}`, with `channel` one of `web`, `app`, `client`,
`system` and `patch`, for `client` the client's id and its installation's `installationId`, and for
`patch` the `patchChange` `{id, label}` whose trigger removed the entry: a Star Citizen patch change
an admin recorded for everyone. It touches only what was created or started before the patch went
live, and its `id` names every entry it changed, so you can take it over in one step. A channel you
do not know counts as a removal elsewhere
([reading tolerantly](versioning.md#reading-tolerantly)). When `installationId` is your own, it is
your own removal. Any other tombstone means the member removed the entry elsewhere: remove it locally
and **do not add it back**. The server refuses such an add per op with `REMOVED_ELSEWHERE` while the
tombstone lives (90 days). If you believe the entry should come back, ask the member; only after they
agree resend the op with `override: true`.

Job orders are the exception: their removed entries carry only `key` and `removedAt`, because an
order that left the member's set looks the same whether a relation ended, its 7 days ended or it
was deleted. Drop the order locally; it comes back as an item if it returns to the set
([job orders](resources/job-orders.md#the-feed)).

## Patch changes

When a patch change asks the members for a new home location, the Basetool relocates each member's
stock and ships once the member has chosen, in the Basetool or through the
[patch-change resource](resources/patch-change.md). **The server is the only relocator:** do not
move synced lots or ships to a home location yourself; follow the result in the feeds. The same
resource lists what the patch change wiped, so you can apply the same list to your own items.

- Only lots and ships **created before the patch went live** move. Stock booked or ships added later
  stay where they are.
- A relocated lot reaches the stock feed as a **tombstone for the old key** plus an **item for the
  new key**. The new key's item also includes stock that already lay at the home location. Every
  entry names the channel `patch` and the patch change's `id`, so you can take the relocation over
  in one step. A moved ship arrives as an item with its new location and a new `version`.
- Until the member has chosen, those lots and ships are **locked**. A change set that writes one of
  them answers `409 RELOCATION_PENDING` and writes nothing: from the member's own client, and from
  another member's client on a pool lot the member holds. Reads and booking **new** stock still
  work. Pause the stock and ship sync, keep the local changes and ask the member to choose the home
  location, in the Basetool or through the patch-change resource; then pull and push again, under
  the same `Idempotency-Key` if the change set is unchanged ([idempotency keys](#idempotency-keys)).
- After the move or a wipe, a push against an old lot gets `REMOVED_ELSEWHERE` whatever its
  `expectedQuantity`, and an `upsert` of a wiped ship as well; the result item names the patch
  change's `id`. Drop your pending change for that lot or ship and pull. A lot that kept rows from
  after the live time is no removed lot: a stale op on it is `VERSION_CONFLICT`.
- An org-stock op on an entry the patch change wiped gets `REMOVED_ELSEWHERE`, and a stale op on an
  entry it moved gets `VERSION_CONFLICT`; both name the patch change. The Basetool judges each entry
  by its own last change ([org stock](resources/org-stock.md#the-result)).

## Full resync after a cursor expired

`410 CURSOR_EXPIRED` means the tombstones since your cursor are gone — or the cursor is not one the
server issued. Take a new snapshot and reconcile it against the **last baseline**, entry by entry.
This is **not** add-only:

| In the baseline | In the new snapshot | Changed locally since the baseline | Do |
| --- | --- | --- | --- |
| yes | no | — | It was removed elsewhere: remove it locally. Do not re-add it. |
| no | yes | — | It was added elsewhere: add it locally. |
| yes | yes, different | no | It was changed elsewhere: take the server's state. |
| yes | yes | yes | Merge the two; push the result with the snapshot's quantity or version as the expected one. |
| no | no | added locally | Push it as an add. |

The snapshot is then the new baseline. A client without any baseline (a new install, lost local
data) treats the resync as a first sync: add-only.

## Conflicts

A stock op carries `expectedQuantity`, a ship `upsert` or `remove` carries `version`, and a
refinery-order op the counters of the sections it touches: the value from your baseline. When the
server holds something else, the op is refused per op as `VERSION_CONFLICT` and the rest of the
batch is applied. Pull, merge the server's value with your local change, and resend the op in a
new batch. The server locks what it checks, so of two
concurrent writes to one lot or ship, one wins and the other gets the conflict.

## Idempotency keys

Every change set and draft carries an `Idempotency-Key` of 8 to 128 characters of `A–Z`, `a–z`,
`0–9`, `.`, `_`, `~` and `-`; a random UUID is a good key.

- **One key per logical write.** Reuse a key only to retry the identical request after a timeout, a
  dropped connection, a `5xx`, a `429`, `409 IDEMPOTENCY_IN_PROGRESS`, `409 PESSIMISTIC_LOCK`,
  `409 HANGAR_LOANERS_BUSY` or `409 RELOCATION_PENDING`. After a `502` or no answer, read
  [when the answer was lost](#when-the-answer-was-lost) first.
- For 1 hour the server answers the same request under the same key with its first answer and
  `Idempotency-Replayed: true`. That includes `2xx`, `400`, `404`, `409`, `410` and `422` answers, so
  a request you changed — after a conflict, after a merge — needs a new key. A retry sent later than
  that runs as a new write, except on the routes that keep their key longer (below): retry within the
  hour, or re-read the resource and send what is still missing.
- The same key with a different request — another route or another body — is
  `422 IDEMPOTENCY_KEY_REUSED`. If you meant to repeat a request, read the resource before you send
  anything under a new key: the first request may have been written.
- Keys are kept per client and member, not per installation: two installations of your client for
  one member share them. Random keys never collide.
- An [org-stock](resources/org-stock.md#a-repeated-change-set) change set that applied at least one
  op keeps its key with its result for **7 days**. Its repeat under the key gets that result and books
  nothing, also after the hour, after a `5xx`, after a timeout and after the member confirmed the
  set in the browser. The result is the one of the first request, whatever happened to its entries
  since.
- A [bank raise](resources/bank.md), a [job-order create](resources/job-orders.md#the-create) and the
  [take-over of a shared loadout](resources/loadouts.md#sharing-by-code) keep their key with what they
  created, so a retry under the key answers the first request, order or copy even after the hour and
  after a `5xx`, for as long as it exists. A write on an existing job order keeps none: after the
  hour its moved version answers `409 VERSION_CONFLICT`
  ([writes on an existing order](resources/job-orders.md#writes-on-an-existing-order)).

`401`, `403`, `413`, `415`, `429`, `5xx`, `409 MASS_CHANGE_CONFIRMATION_REQUIRED`,
`409 PESSIMISTIC_LOCK`, `409 HANGAR_LOANERS_BUSY`, `409 RELOCATION_PENDING` and the
`400 SCHEMA_INVALID` for a body that is not a JSON document are never cached, and neither are the
answers about the key itself — `400 IDEMPOTENCY_KEY_MISSING`, `409 IDEMPOTENCY_IN_PROGRESS` and
`422 IDEMPOTENCY_KEY_REUSED`. A retry after `IDEMPOTENCY_IN_PROGRESS` gets the first
request's answer once it is stored, and a retry after `PESSIMISTIC_LOCK`, `HANGAR_LOANERS_BUSY` or
`RELOCATION_PENDING` runs the request again. An answer the server could not store — its store
failed, or the answer exceeded 32 KiB — is not replayed either: a retry under the key runs the
request again, except on the routes that keep their key longer.

No answer to [sharing a loadout or taking one over](resources/loadouts.md#sharing-by-code) is cached,
a refusal included: a retry under the key runs again and tells the present state.

### When the answer was lost

**Shared stock across the 1.31.0 update.** If the request might have reached 1.30.4, check
bookings and current stock first. A confirmation link issued there carries no durable key,
even when opened after the update. A retry can book twice. Stop if the outcome is uncertain.
Request only changes known to be missing. Use a fresh key for a changed request.
The retry instructions below assume the original shared stock request reached 1.31.0 or later.

After a `502` a change set may have been applied: the gateway stopped waiting, the answer is lost, and
a retry under the same key runs the set again, except for org stock. When only your own connection
broke, the gateway normally keeps the answer and the retry gets it. Without any answer you cannot
tell which of the two happened.

Retry the set under the same key. An [org-stock](resources/org-stock.md#a-repeated-change-set) set
that was applied answers its first result for 7 days. An op of any other set that was applied then
answers:

| Op | Answer to the retry |
| --- | --- |
| A refinery-order `create` | `ALREADY_EXISTS` with the order's `id` |
| A refinery-order `delete` | `ORDER_UNKNOWN` |
| Any other | `unchanged`, or `VERSION_CONFLICT` on your own write |

Pull before you treat such an answer as somebody else's change.

## Batches

A change set holds one resource and at most **500 ops**; more is `413 BATCH_TOO_LARGE`. A request
body is at most 2 MiB (`413 PAYLOAD_TOO_LARGE`). A batch is applied in one transaction, and every op
has its own result. Split a large sync into several batches, each under its own key — but keep a stock
move, the fall and its rise, in the same batch.

The gateway relays at most **four change sets of more than 100 ops** at a time, over all clients
and members. A fifth is not relayed but answered `503 RELAY_BUSY` with `Retry-After: 10`; nothing
was written, so retry the same request under the same key after the wait. A batch of at most 100
ops is never refused this way. Send the large batches of one member one after another rather than
in parallel.

## The mass-change guard

A client that suddenly removes much of a member's data is stopped until the member confirms it. The
guard counts, per **client** (all its installations), member and resource, the removals of the last
24 hours that were not undone, plus the batch's own. A batch is held when that total is

- above **25**, or
- at least **5** and more than **a fifth** of the resource's current count plus the removals already
  in the window.

What counts as a removal:

| Resource | Removal |
| --- | --- |
| Blueprints | an applied `remove` |
| Ships | a `remove`, and an `upsert` that changes both the name and the ship type; a loaner that ends because of the batch never counts |
| Loaners | a `hide`, against the member's shown loaners; an `update` and a `show` never count |
| Loadouts | a `delete` that names a stored loadout, once per loadout and whatever counters it sends; emptying or resetting slots never counts |
| Loadout notes | a `delete` that names a stored note, once per note and whatever `version` it sends, against the member's notes on all loadouts; a changed text never counts |
| Stock | a lot set to 0, or cut to at most a tenth of what it held before your client's first change to it within the 24 hours — judged once per lot, by what the batch leaves it with — unless the batch's rises of the same material or item cover the fall (a move) |
| Org stock | a `book-out`, `sell`, `move-pool` or `move-holder` into another pool, counted per pool instead of per resource, against the pool's entries ([org stock](resources/org-stock.md#the-mass-change-guard)) |
| Refinery orders | a `delete` of an order of the member that exists and is not stored, once per order; a `delete` that names no such order, a `cancel`, a `good-remove` and a `pickup` never count |

For example, with 40 blueprints and no removals in the window, a batch may remove 8 (8 × 5 = 40, not
more than 40); a batch removing 9 is held. Spreading removals over many small batches does not help,
since the window counts them all.

A held batch writes nothing and answers `409 MASS_CHANGE_CONFIRMATION_REQUIRED` with a
`confirmationUrl`:

```json
{
  "status": 409,
  "code": "MASS_CHANGE_CONFIRMATION_REQUIRED",
  "confirmationUrl": "https://profit-base.online/connected-apps/confirm?handoff=abc"
}
```

The URL carries a one-time handoff id, like a draft's `frontendUrl`: only the member the batch was
held for can open it, but treat the id and the URL as a secret all the same — never log, store
beyond the 30 minutes or share them, and redact them from diagnostics.

Show the member the URL and **do not resend the batch**. The member reviews it in the browser within
30 minutes and confirms or discards it; a newer held batch of your client replaces your older one for
that member, while other clients' held batches stay. A held batch is
not applied once the member disconnected your client or installation, or your client was
suspended, after it was held back. A confirmed batch is applied as your installation's own write,
and your next pull shows it. `dryRun` does not ask the guard.

If you resend the identical batch anyway — the same bytes, from the same installation, to the same
resource — while it still waits for the member, the server answers the same `409` with the same
`confirmationUrl`, and neither evaluates nor stores the batch again. The link you already showed
stays valid. Each resend still counts against your daily write quota, and the operators see it as a
client that ignores this rule. Any other batch, or the same one after the member opened the link or
its 30 minutes ran out, is evaluated again and, if it is held, gets a new link.

## Several installations

A member may run your client on several devices. Each is its own installation with its own
`installationId`, DPoP key, ship links, cursors and baseline. The server treats the others like any
other channel: an entry another installation removed is `REMOVED_ELSEWHERE` for this one. What the
installations share is the member's rate limit, the daily quota, the idempotency keys and the
mass-change window of your client.

## Rate limits, quota and back-off

| Limit | Default | Counted per |
| --- | --- | --- |
| Requests | 120 per minute, or the service document's `limits.requestsPerMinute` | client and member |
| Requests | 1200 per minute | client, over all its members |
| Requests | 120 per minute | source IP address, over all members and clients, anonymous schema reads included |
| Account checks | 10 per hour | client and member |
| Writes (change sets and drafts; an org-stock change set counts each op) | 500 per UTC day, or `limits.writesPerDay` | client and member |
| Trade-route job starts, instead of a write ([trade routes](resources/trade-routes.md#route-jobs)) | 300 per UTC day | client and member |
| Catalogue domain requests, instead of the two request limits above ([catalogue limits](resources/catalog-domains.md#limits)) | 60 per minute, or `limits.catalogMemberRequestsPerMinute` | client and member |
| Catalogue domain requests | 600 per minute, or `limits.catalogClientRequestsPerMinute` | client, over all its members |
| Catalogue transfers (the first page read of a version; `resolve` counts per 500 references against the domain of its `kind`) | 10 per UTC day, or `limits.catalogTransfersPerDay` | client, member and domain |
| Live DPoP proofs | 600 at a time, each live until just after 30 seconds past its `iat` (`429 DPOP_PROOF_LIMIT`, [details](authentication.md#live-proofs-per-member)) | member, over all clients |
| Live DPoP proofs | 100 000 at a time (`503 SERVICE_UNAVAILABLE`) | gateway, over all members |

Every attempt counts, retries and replays included — except a `503 EXCHANGE_BUDGET_EXHAUSTED`,
which gives its write back. An org-stock change set that is not a dry run counts once more for every
op after its first once it matches its schema; one that does not fit into the day's rest is refused
`429 QUOTA_EXCEEDED` and keeps only its first count, and a replay of its `Idempotency-Key` counts
once. Admitted answers carry `RateLimit` and `RateLimit-Policy` headers for the member's
per-minute limit; slow down before it runs out. The per-IP limit is checked first, before the
token is read: every member and client behind one address shares it, so the per-client 1200
cannot be reached from a single address, and its `429 RATE_LIMITED` carries neither `RateLimit`
headers nor a `DPoP-Nonce`.

The per-minute limits and the account-check limit are counted by each gateway instance on its own,
as is the DPoP `jti` replay check; the daily write quota and the catalogue transfers are shared.
The Basetool runs a single gateway instance, so the table above is what you get; still treat the
`RateLimit` headers, not the table, as the limit, and send a fresh DPoP proof with every request,
retries included.

- `429 RATE_LIMITED`, `429 DPOP_PROOF_LIMIT` and `429 QUOTA_EXCEEDED` carry `Retry-After` in
  seconds — for the quota and the catalogue transfers, until the next UTC day. Wait at least that
  long.
- Every `503` of the gateway carries `Retry-After` too: 30 seconds for `EXCHANGE_DISABLED` and
  `REGISTRY_UNAVAILABLE`, for `EXCHANGE_BUDGET_EXHAUSTED` the seconds until enough of the full
  budget expires (never less than the real wait, so it can be hours), 10 for `RELAY_BUSY`, and for
  `SERVICE_UNAVAILABLE` 60 when a
  store cannot be reached, 30 when the daily write quota or the catalogue transfers cannot be
  counted, 5 when the identity
  provider cannot be reached, and the seconds until the earliest live proof no longer counts when
  all members together hold the gateway's cap of live DPoP proofs. Wait at least that long and
  retry the same request under the same key; read the header rather than these numbers.
- `502 BACKEND_RELAY_FAILED`, a `503` without `Retry-After` and a network error: back off as below
  and retry under the same key. After a `502` or a network error the write may have been applied
  ([when the answer was lost](#when-the-answer-was-lost)).

### Back-off and sync cadence

These numbers are binding; an application is checked against them
([client security](client-security.md#sync-behaviour)).

- **Back-off.** After a refused or failed request, the first wait is **5 seconds**, and each
  further failure of the same request doubles it, up to at most **5 minutes**. Add random jitter to
  every wait, so that installations do not retry in step. Every wait is **at least the
  `Retry-After`** of the answer, when it carries one, even where that is longer than 5 minutes (the
  daily quota). A success ends the back-off; the next failure starts again at 5 seconds.
- **Sync cadence.** Sync on start and after a local change; beyond that, a timed sync runs **at
  most every 5 minutes** while the client is open. Coalescing local changes that arrive close
  together into one sync is recommended.

Never retry in a tight loop, and never sync more often than the member's use needs.

## Undo

The member can undo your client's writes from *Connected applications*. An undo reaches your feed like
any other change made in the web; apply it like one and do not push the undone state back.

After a faulty or malicious release, an admin can undo your client's writes for every member at
once. Your client is suspended first, so every request is refused until the Basetool re-activates
it; after that the undone entries reach your feed like web edits too. Fix the release before you
ask for re-activation, and do not replay the writes that were undone.
