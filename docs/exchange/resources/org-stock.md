# Org stock

`GET /exchange/v1/org-stock`, scope `exchange.orgstock.read`: the shared warehouse stock of the org
units the member directly belongs to, one pool per unit. With `exchange.orgstock.write`, a
Logistician of a unit also books, sells, moves, earmarks and edits the stock of that unit's
pool, see [Writing](#writing).

## Which pools

Each unit the member is a **direct member** of is a **pool**: the stock its members booked into the
unit's shared warehouse. All four kinds of unit count, as for [org units](org-units.md). A unit the
member only oversees — the squadrons below an area they lead — is not served, and an administrator's
role adds nothing: the exchange acts with the member's own memberships only. Personal stock of any
member and shared stock booked to no unit never appear.

## A lot

An [`org-stock-lot`](../schemas/) is one pool's stock of one material or item at one warehouse
location, quality and stolen state, **summed over every member** who holds stock there. The same
material at the same place in two of the member's units is two lots. A lot names no holder; the
single entries are an extra, see [Entries](#entries).

| Field | Meaning |
| --- | --- |
| `key` | Opaque identifier of the lot. |
| `unit` | `{id, name}` of the unit whose pool holds the lot. |
| `material` | `{bt, name}`: a material, or a game item, as in a [stock lot](stock.md#a-lot). |
| `materialKind` | Materials only, as in a [stock lot](stock.md#material-kind). |
| `component` | Ship components only, as in a [stock lot](stock.md#component). |
| `location` | `{name, uex?, guid?}` of the warehouse location. |
| `quality` | 0 to 1000; an item lot has 0. |
| `stolen` | Whether the stock is marked stolen. |
| `quantity` | `{amount, unit}`, the summed amount in the material's own unit. |
| `earmarked` | `{jobOrders, missions}`: how much of `quantity` is reserved for job orders and for missions, each a `{amount, unit}` in the lot's unit; `0` when nothing is. |
| `entries` | Only with `exchange.orgstock.details`, in a pool where the member is a Logistician: the single entries, see [Entries](#entries). Absent otherwise. |

```json
{
  "key": "u:7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10|m:c3b1e0c2-8a4e-4f64-9a51-2b9f5c7e0a11|l:5e2a9d71-0c4b-4f8e-b3a6-1d7c8e9f0a22|q:500|s:0",
  "unit": {"id": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10", "name": "Alpha"},
  "material": {"bt": "c3b1e0c2-8a4e-4f64-9a51-2b9f5c7e0a11", "name": "Laranite"},
  "materialKind": {"type": "RAW", "commodity": true},
  "location": {"name": "Area18", "uex": {"kind": "CITY", "id": 4}},
  "quality": 500,
  "stolen": false,
  "quantity": {"amount": 48.25, "unit": "SCU"},
  "earmarked": {
    "jobOrders": {"amount": 12, "unit": "SCU"},
    "missions": {"amount": 0, "unit": "SCU"}
  }
}
```

## Entries

With the additional scope `exchange.orgstock.details`, every lot of a pool in which the member is a
**Logistician of that unit** carries `entries`: one per holder's stock, as the Basetool shows a
Logistician in its warehouse. The member is a Logistician of a unit when their membership in exactly
that unit carries the Logistician flag or a leadership rank; leading an area does not make them one
of the squadrons below it. In every other pool, and without the scope, lots carry no `entries`. The
scope asks nothing of its own: a request without it is answered without entries, not refused.
When the member becomes or stops being a Logistician of a unit, the feed delivers that unit's lots
again, with or without `entries`. When your token gains the scope, read a new snapshot; when it
loses it, drop the entries you kept.

| Field | Meaning |
| --- | --- |
| `id`, `version` | The entry and its version. |
| `holder` | `{withheld: false, name, ref}`: the name the Basetool shows and `ref`, a pseudonym of the member that stays the same at your client and differs at every other client. Use `ref`, not the name, to recognise a holder. `{withheld: true}` alone when the member keeps their name away from connected applications. |
| `quantity` | The entry's amount, in the lot's unit. |
| `note` | The entry's note, when it has one and the holder is not withheld. |
| `jobOrders` | `[{id, number?, quantity, delivered}]`: the job orders it is earmarked to, `number` shown as `#number`. |
| `missions` | `[{id, name?, quantity}]`: the missions it is earmarked to. |
| `free` | `{jobOrders, missions}`: the part not earmarked, per dimension. |

For example, the `entries` field can contain the following array.

```json
[
  {
    "id": "9a7c2e10-4f3b-4d21-8c6e-2b1a0f9d8e31",
    "version": 3,
    "holder": {"withheld": false, "name": "Hauler One", "ref": "q0Fh3kB9xV7m2LwP5nR8tY1cZ4dE6gJ0sU3aH7bK9fM"},
    "quantity": {"amount": 30, "unit": "SCU"},
    "note": "Hangar 3",
    "jobOrders": [{"id": "4b2d6f80-1a3c-4e57-9b0d-7c5e3a1f2d42", "number": 412, "quantity": {"amount": 12, "unit": "SCU"}, "delivered": false}],
    "missions": [],
    "free": {"jobOrders": {"amount": 18, "unit": "SCU"}, "missions": {"amount": 30, "unit": "SCU"}}
  },
  {
    "id": "1f3e5a7c-9b2d-4c64-8e0a-3d5f7b9c1e75",
    "version": 0,
    "holder": {"withheld": true},
    "quantity": {"amount": 18.25, "unit": "SCU"},
    "jobOrders": [],
    "missions": [],
    "free": {"jobOrders": {"amount": 18.25, "unit": "SCU"}, "missions": {"amount": 18.25, "unit": "SCU"}}
  }
]
```

## The answer

A [`page`](../schemas/) of org-stock lots with one more member, `units`: the
[`org-unit`](../schemas/) entries of every pool the member reads now. Every page lists them. A unit
that is no longer listed — the member left it — is gone for your client together with all its lots;
a departure takes effect on the next request.

Each unit in `units` carries `logistician`: whether the member is a Logistician of exactly that unit
(see [Entries](#entries)). It is current on every page, also for a pool that holds no stock. Offer
[writes](#writing), the [roster](#the-roster) and the [targets](#the-targets) only for a unit with
`logistician: true`; the others answer them `403 NOT_PERMITTED`. Do not probe the roster to find out.

```json
{
  "items": [ ],
  "removed": [],
  "units": [
    {"id": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10", "name": "Alpha", "shorthand": "ALP", "kind": "SQUADRON", "logistician": true}
  ],
  "nextCursor": "f1.4711.0",
  "hasMore": false
}
```

Page the snapshot with `limit` (1 to 1000, default 500) and the `nextCursor` of the previous page
while `hasMore` is `true`. A lot whose stock changes while you page may move to a later page.

## Following changes

As for every resource, the last snapshot page carries a feed cursor: store it, and read with it
later to get only what changed since ([sync guide](../sync-guide.md)). A feed page holds each
changed lot once, in `items` with its current state or in `removed` as a tombstone keyed like the
lot when the pool no longer holds any of it. Store the new `nextCursor` after every page.

A lot changes when someone books stock into or out of the pool, moves it to another place, holder or
unit, changes its quality, its stolen marker or its note, rebooks it between personal and shared,
or earmarks it for a job order or a mission, and when the `name`, `uex` or `guid` of its
`location` changes. For the entries it also changes when a holder's name
changes or they start or stop withholding it, and when an earmarked mission is renamed. A
tombstone names the channel that removed the lot and, for a client, its `clientId`;
`installationId` is set only when one of the member's own installations removed it.

Every feed page lists `units` too. Drop the lots of a unit that is no longer listed. When the
member joins a unit, the feed delivers every lot of its pool, so you never need a new snapshot for
it. A cursor older than the 90-day tombstones is answered `410 CURSOR_EXPIRED`: read a new snapshot
without `cursor`.

```json
{
  "items": [ ],
  "removed": [
    {
      "key": "u:7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10|m:c3b1e0c2-8a4e-4f64-9a51-2b9f5c7e0a11|l:5e2a9d71-0c4b-4f8e-b3a6-1d7c8e9f0a22|q:500|s:0",
      "removedAt": "2026-10-16T09:12:44Z",
      "removedBy": {"channel": "web"}
    }
  ],
  "units": [ ],
  "nextCursor": "f1.4802.0",
  "hasMore": false
}
```

You may keep org stock for up to 7 days. It is other members' stock, and the entries name them:
show it to the member who connected your client, and do not pass it on.

## Writing

With `exchange.orgstock.write`, a member who is a **Logistician of a unit** (see [Entries](#entries))
books stock into that unit's pool for any member of the unit, and books out, sells, moves, earmarks
and edits any entry of the pool, as the Basetool's warehouse lets them. Send a change set to
`POST /exchange/v1/org-stock/changes`
with an `Idempotency-Key`, as for every write ([sync guide](../sync-guide.md)). The ops run one after
the other in one request; **each op counts against the daily write quota** (a `dryRun` counts
once), and a change set that would exceed it is refused `429 QUOTA_EXCEEDED` as a whole. Every
write is checked and booked by the Basetool's warehouse with its own rules: reservations stay
protected, linked offers of the Basetool's material exchange are lowered, the holder is notified
of a book-out, a sale or a move by someone else, the Basetool's warehouse audit names the member and
your client, and every change is journaled under the member.

Every op names its pool in `unit`. An op on a pool whose unit the member is not a Logistician and
direct member of, on a personal entry, or on an entry of another pool is rejected `NOT_PERMITTED`
and changes nothing. Use the entries' `id` and `version` from the [entries](#entries).

### A repeated change set

**The seven-day protection starts with requests made on 1.31.0.** If the request or its
confirmation link may predate the update, [check the outcome first](../sync-guide.md#when-the-answer-was-lost).
The same key can book twice across that boundary.

If an answer is lost on 1.31.0 or later, you can retry a set first sent on that version
under the same `Idempotency-Key` for up to 7 days.

- When the first request applied at least one op, you get its result, and nothing is booked again. The
  gateway adds `Idempotency-Replayed: true` only while it still holds the answer itself, for 1 hour.
- When the first request still runs, the gateway answers `409 IDEMPOTENCY_IN_PROGRESS` at once as
  long as it waits for that request itself. After that the repeat waits for the first request; if
  that takes too long, the answer is `409 PESSIMISTIC_LOCK`. The repeat booked nothing in either case,
  so try again after a short wait.
- When the first request failed or never arrived, the set runs now.
- When the first request applied nothing, you get the same answer again for 1 hour if the gateway
  still holds that answer; otherwise the set runs now. Use a new key to have it evaluated again at
  once. Nothing can be booked twice in either case.
- When the member had to confirm the set in the browser and did so, you get the result of the
  confirmed set. Repeat it under the key of the request that was held first: a held set you sent again
  under another key is still confirmed under the first one.

The result is the one of the first request, also after the member undid the write, after somebody
changed or removed the entries, or after the member lost the unit or the right to write to its pool.
To know what is in the pool, read the [entries](#entries).

A repeat the gateway relays counts each of its ops against the daily write quota again. When they do
not fit, it is `429 QUOTA_EXCEEDED`; send it again after `Retry-After`, under the same key.

Another change set under the key is `422 IDEMPOTENCY_KEY_REUSED` and books nothing. If you meant to
repeat a request, read the entries before you send anything under a new key. After the 7 days the set
runs as a new one: read the entries first. A `dryRun` keeps no key for 7 days.

### The roster

`GET /exchange/v1/org-stock/members?unit=<unit id>`, scope `exchange.orgstock.write`: the members a
book-in into that unit's pool may name as holder — the unit's direct members with their `ref` (the
same pseudonym the entries carry) and name, ordered by name. Members who keep their name away from
connected applications are left out and cannot be booked in for; their entries stay writable by id.
A unit the member is not a Logistician of is answered `403 NOT_PERMITTED`.

```json
{
  "unit": {"id": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10", "name": "Alpha"},
  "items": [
    {"ref": "q0Fh3kB9xV7m2LwP5nR8tY1cZ4dE6gJ0sU3aH7bK9fM", "name": "Hauler One"}
  ]
}
```

### The targets

`GET /exchange/v1/org-stock/targets?unit=<unit id>&material=<bt>`, scope `exchange.orgstock.write`:
the job orders and missions an entry of that unit's pool may be earmarked to, for the material or
item that `material` names — the `material.bt` of a lot. These are the targets the Basetool's
warehouse offers a Logistician of the unit: the open and in-progress job orders that need the
material or item and that the unit, a special command or no unit is responsible for, each with its
`id`, its `number` (shown as `#number`) and `status`; and the missions the warehouse lists for the
unit, each with `id`, `name` and `status`. An item gets no missions. Job orders appear only when the
member may see job orders at all, as for the [org demand](org-demand.md). A `material` that names
nothing answers empty lists; a unit the member is not a Logistician of is answered
`403 NOT_PERMITTED`.

```json
{
  "unit": {"id": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10", "name": "Alpha"},
  "jobOrders": [
    {"id": "4b2d6f80-1a3c-4e57-9b0d-7c5e3a1f2d42", "number": 412, "status": "OPEN"}
  ],
  "missions": [
    {"id": "2c4e6a81-9b3d-4f75-8e1a-0d2c4f6b8a93", "name": "Laranite run", "status": "PLANNED"}
  ]
}
```

### `book-in`

A new shared entry of the pool, held by the member whose `ref` you name in `holder`, with
`material`, `location`, `quality`, `stolen` and `quantity` as in a [stock write](stock.md), an
optional `note` and optional earmarks: `jobOrders` (`[{jobOrder, quantity}]`, job orders that need
the material or item) and `missions` (`[{mission, quantity}]`, not for an item), each adding up to at
most the amount. Piece-counted stock joins the holder's entry of the same lot in the pool; for an SCU
material set `mergeScu: true` to do the same, as the warehouse's merge option does.

### `book-out`

Takes `quantity` out of the entry `entry` at the `version` you last read. By default only the part of
the entry that is free of earmarks can be booked out; to take earmarked stock, name how much comes out
of each earmark in `fromJobOrders` and `fromMissions` (`[{jobOrder, quantity}]`,
`[{mission, quantity}]`). An entry booked out completely is removed.

### `sell`

A `book-out` that records a sale: `quantity`, `fromJobOrders` and `fromMissions` as for a
`book-out`, plus the `terminal` the stock was sold at and the `proceeds` in aUEC. Each mission in
`fromMissions` receives its share of the proceeds, `proceeds × mission's amount ÷ quantity`, as
mission income — only when the member takes part in that mission, as in the Basetool's warehouse.

### `move-location` and `move-holder`

Moves `quantity` of the entry `entry` to a new entry. `move-location` keeps holder and pool and names
the new `location`. `move-holder` keeps the location and names the new `holder` by its `ref` from
the roster of `toUnit`, the unit whose pool receives the stock: `unit` itself or another unit the
member is a Logistician of. The earmarks named in `fromJobOrders` and `fromMissions` move along;
everything else must come from the free part, as for a `book-out`. Piece-counted stock joins the
receiving holder's entry of the same lot; for an SCU material set `mergeScu: true` to do the same.
The previous and the new holder are notified. A move to the entry's own holder and place is
`unchanged`; a `move-holder` to the entry's own holder into another pool is `NOT_PERMITTED`, use
`move-pool` for that.

### `move-pool`

Moves the entry `entry` into the pool of `toUnit`, another unit the member is a Logistician of and
the entry's holder directly belongs to; holder and location stay. Without `quantity` the whole entry
moves with its earmarks; an entry pledged as a donation cannot move whole. With `quantity` that part
is split off the free stock as a new entry, and the earmarks stay on the rest. `mergeScu` works as
for the other moves. The holder is notified. Naming the entry's own pool is `unchanged`.

### `note` and `stolen`

`note` sets the entry's `note`; without `note`, or with a blank one, it clears it. `stolen` sets
the marker in `stolen` on the whole entry or, with a `quantity`, on that part of it, which becomes
an entry of its own. Either op is `unchanged` when the entry already is as asked.

### `allocation-add`, `allocation-change` and `allocation-remove`

To create a mission earmark by `allocation-add` or `book-in`, the acting member must be able to
read the mission. A hidden mission and an unknown id both return `EARMARK_TARGET_INVALID`.
Existing mission earmarks can still be changed, removed and restored by undo.

Each names one earmark of the entry `entry` at the `version` you last read: by `jobOrder` or by
`mission`, never both. `allocation-add` earmarks `quantity` of the entry to a target it is not
earmarked to yet; `allocation-change` sets the `quantity` of an earmark the entry has;
`allocation-remove` removes one and returns its amount to the free part. Take the targets from
[the targets](#the-targets); a job order must need the entry's material or item, and an item cannot
be earmarked to a mission. The earmarks of one kind add up to at most the entry's amount. Each op
that changes the entry raises its version by one, so a second op on the same entry in the same
change set names the next version. A change to the amount the earmark has, a removal of an earmark
the entry does not have and an amount that rounds to nothing are `unchanged`; to drop an earmark,
remove it.

### A change set

The ops of one change set run in their order, each against the entry as the ops before it left it,
so a later op on the same entry carries the version the earlier one produced:

```json
{
  "ops": [
    {
      "op": "book-in",
      "unit": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10",
      "holder": "q0Fh3kB9xV7m2LwP5nR8tY1cZ4dE6gJ0sU3aH7bK9fM",
      "material": {"bt": "c3b1e0c2-8a4e-4f64-9a51-2b9f5c7e0a11", "name": "Laranite"},
      "location": {"name": "Area18", "uex": {"kind": "CITY", "id": 4}},
      "quality": 500,
      "stolen": false,
      "quantity": {"amount": 12.5, "unit": "SCU"},
      "note": "Hangar 3"
    },
    {
      "op": "book-out",
      "unit": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10",
      "entry": "9a7c2e10-4f3b-4d21-8c6e-2b1a0f9d8e31",
      "version": 3,
      "quantity": {"amount": 14, "unit": "SCU"},
      "fromJobOrders": [{"jobOrder": "4b2d6f80-1a3c-4e57-9b0d-7c5e3a1f2d42", "quantity": {"amount": 2, "unit": "SCU"}}]
    },
    {
      "op": "sell",
      "unit": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10",
      "entry": "1f3e5a7c-9b2d-4c64-8e0a-3d5f7b9c1e75",
      "version": 0,
      "quantity": {"amount": 6, "unit": "SCU"},
      "terminal": "TDD Area18",
      "proceeds": 48250
    },
    {
      "op": "move-holder",
      "unit": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10",
      "entry": "1f3e5a7c-9b2d-4c64-8e0a-3d5f7b9c1e75",
      "version": 1,
      "quantity": {"amount": 4, "unit": "SCU"},
      "toUnit": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10",
      "holder": "q0Fh3kB9xV7m2LwP5nR8tY1cZ4dE6gJ0sU3aH7bK9fM"
    },
    {
      "op": "stolen",
      "unit": "7d1c2f4e-3b8a-4c55-9e21-6a0f3b2d9c10",
      "entry": "9a7c2e10-4f3b-4d21-8c6e-2b1a0f9d8e31",
      "version": 4,
      "stolen": true,
      "quantity": {"amount": 2, "unit": "SCU"}
    }
  ]
}
```

### The result

A [change result](../schemas/) as for every write: an applied op is counted, an op that was not is
listed with its reason. The entries an op created or changed reach you through the feed.
`dryRun: true` checks every op without writing.

| Reason | Op | Meaning |
| --- | --- | --- |
| `NOT_PERMITTED` | all | The pool, or the `toUnit` of a `move-holder` or `move-pool`, is not one of the member's Logistician units; the entry is unknown, personal or in another pool; or a `move-holder` names the entry's own holder for another pool. |
| `REMOVED_ELSEWHERE` | all but `book-in` | A patch change wiped the entry: it is gone, and its last change in the pool was the patch change's. The result item names the patch change in `patchChange` ([patch change](patch-change.md#pushing-against-what-a-patch-change-removed)). Drop the pending op and pull. Every other gone entry stays `NOT_PERMITTED`. |
| `HOLDER_UNKNOWN` | `book-in`, `move-holder`, `move-pool` | `holder` is not on the roster of the receiving unit: not a direct member, withholding their name, or not a ref of your client; for `move-pool`, the entry's holder is not a direct member of `toUnit`. Read the roster again. |
| `VERSION_CONFLICT` | all but `book-in` | The entry changed since you read it; an earlier op of the same change set counts. Pull the feed and retry. When the entry's own last change was a patch change's, typically the relocation that moved it to the holder's new home location, the result item names it in `patchChange`. |
| `INSUFFICIENT_STOCK` | `book-out`, `sell`, moves, `stolen` | The entry holds less than `quantity`. |
| `STOCK_EARMARKED` | `book-out`, `sell`, moves, `stolen` | The part of `quantity` that `fromJobOrders` and `fromMissions` do not cover is earmarked, or pledged as a donation; for a partial `stolen` or `move-pool`, the rest of the entry would hold less than its earmarks; a whole `move-pool` of an entry pledged as a donation. |
| `STOCK_OFFERED` | `stolen`, `move-pool` | The rest of the entry after a partial `stolen` or `move-pool` would hold less than it offers on the Basetool's material exchange. |
| `OVER_ALLOCATION` | `book-in`, `allocation-add`, `allocation-change` | The earmarks of one kind add up to more than `quantity`, or, for an earmark op, to more than the entry holds. |
| `EARMARK_TARGET_INVALID` | `book-in`, `book-out`, `sell`, moves, earmark ops | An earmark names a job order that does not need the material or item, an unknown mission or a hidden mission for a new earmark, a mission for an item, a target twice, or — when taking from an entry — a target the entry is not earmarked to or more than it holds there; `allocation-add` names a target the entry is already earmarked to, `allocation-change` one it is not. |
| `ITEM_RETIRED` | `book-in` | `material` resolves to an item the game no longer has, or one the Basetool hid; it cannot be booked in. The entries that hold it can still be taken from, moved and marked. |
| `MATERIAL_RETIRED` | `book-in` | `material` resolves to a material the game no longer has, or one the Basetool hid; it cannot be booked in. The entries that hold it can still be taken from, moved and marked. |
| `UNIT_MISMATCH`, `LOCATION_UNKNOWN`, `STOLEN_MARKING_DISABLED`, `UNMATCHED`, `AMBIGUOUS` | as for [stock](stock.md) | |

### The mass-change guard

Per pool, the Basetool counts the ops of a change set that take stock out of it — `book-out`,
`sell`, `move-pool` and a `move-holder` into another pool — together with those your client made
for the same member and pool in the last 24 hours. A change set that takes one pool above 25 such
ops, or above a fifth of its entries with at least 5, writes nothing and answers
`409 MASS_CHANGE_CONFIRMATION_REQUIRED` with a `confirmationUrl`; the member confirms it in the
browser, as described in the [sync guide](../sync-guide.md#the-mass-change-guard). Each op counts
once, whatever amount it takes; a move within the pool, a note, a marking and an earmark op do not
count. A dry run is never held.

### Undo

The member can undo your client's org-stock writes under *Connected applications*, and an
administrator can undo them for every member. Each entry goes back to what it was before your
first write in the chosen span: entries you booked in disappear, entries you emptied come back
under their old `id`, and the rest get back their holder, pool, place, amount and earmarks. An
entry someone changed since your last write stays as it is. The undo does not bring back a note
or a sale's proceeds. The changes reach you through the feed like any other.
