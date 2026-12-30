# Loadouts

A loadout is what a member plans or flies in the slots of one of their ships: the parts, how they
got them, the paint and who fires a top mount. A ship or a loaner has up to ten, and at most one of
them is its active one. Reading needs `exchange.loadouts.read`, which is granted only with
`exchange.hangar.read`. Changing needs `exchange.loadouts.write`. Two further capabilities add to
what the read shows: `exchange.loadouts.notes` the mark of the private notes,
`exchange.loadouts.share` the code of a share. The notes themselves have
[two routes of their own](#private-notes--get-and-post-exchangev1meloadoutsidnotes).

## A loadout

| Field | Meaning |
| --- | --- |
| `loadoutId` | Opaque identifier of the loadout. |
| `externalId` | Your installation's own id for it; absent until you link one. |
| `shipId` / `loanerId` | The [ship](ships.md) or the [loaner](loaners.md) it belongs to; exactly one of the two. |
| `name` | Its name, at most 60 characters. |
| `erkulUrl` | The member's link to erkul.games, when they set one. |
| `build` | The game Build the slots were last saved against. |
| `version` | The counter of `name` and `erkulUrl`. |
| `slotsVersion` | The counter of `slots`, `paint` and `assignments`. |
| `activeVersion` | The counter of the ship's active mark, the same in every loadout of the ship. |
| `active` | Whether it is the ship's active loadout. |
| `shared` | Whether a share code opens it. |
| `shareCode` | The code; only with `exchange.loadouts.share`. |
| `dormant` | Whether the ship's type carries no loadouts at present; see below. |
| `paint` | `{itemBt, status?}`; absent for the factory paint. |
| `slots` | The slots the member set, by path. |
| `assignments` | `[{slot, assignment}]`: who fires a top mount, `PILOT` or `OWN_GROUP`, only where the member decided it. |
| `notes` | `{count, revision}`; only with `exchange.loadouts.notes`. The `revision` differs after every write of a note. |

**A loadout holds what is stored, not what is flown.** `slots` names only the slots the member set.
A slot it does not name holds the factory part, which the [catalogue domains](catalog-domains.md)
carry as the ship type's default loadout.

An entry of `slots`:

| Field | Meaning |
| --- | --- |
| `slot` | The slot's path: the port names from the ship down, joined with `/`. |
| `itemBt` | The part. Without it the member left the slot explicitly empty. |
| `acquisition` | How the member got the part: `PURCHASED`, `CRAFTED`, `PLEDGE`, `LOOTED` or `UNKNOWN`. |
| `blueprintGuid` | The blueprint a crafted part was made from, when the member named one. |
| `qualities` | `[{position, quality}]` for a [crafted part](#crafted-qualities). An omitted position has quality 500. |
| `status` | How the entry stands against the current Build. |

| `status` | Meaning |
| --- | --- |
| `FITS` | The entry counts. |
| `UNVERIFIED` | The game files do not say whether the part fits; it counts. |
| `SLOT_GONE` | The ship type has no such slot any more. |
| `NO_LONGER_FITS` | The part does not fit the slot any more. |
| `ITEM_RETIRED` | The Basetool does not offer the part any more. |

**A dormant loadout** belongs to a ship whose type carries no loadouts at present. It is kept as it
is, nothing in it is judged, and no entry has a `status`. It wakes up by itself.

```json
{
  "loadoutId": "9b1d6a52-0c3e-4f7a-8d21-5e6f7a8b9c01",
  "shipId": "4e2a9c7b-1d3f-4a5e-8b6c-7d8e9f0a1b2c",
  "name": "Escort",
  "build": "4.3.0-LIVE.10452200",
  "version": 1,
  "slotsVersion": 4,
  "activeVersion": 2,
  "active": true,
  "shared": false,
  "dormant": false,
  "slots": [
    {
      "slot": "hardpoint_shield_generator",
      "itemBt": "5c6d7e8f-9a0b-4c1d-8e2f-3a4b5c6d7e8f",
      "acquisition": "LOOTED",
      "status": "FITS"
    },
    {"slot": "hardpoint_missile_rack", "status": "FITS"}
  ],
  "assignments": []
}
```

## Crafted qualities

For a `CRAFTED` part, send up to 64 entries in `qualities`. Each needs both a recipe position and a
quality. This array sets quality 870 on the first option of the mandatory cost in tier 0.

```json
[
  {
    "position": {
      "tierIndex": 0,
      "slotPath": [
        {"type": "mandatory"},
        {"type": "option", "index": 0}
      ]
    },
    "quality": 870
  }
]
```

All indices start at zero. Use the original tier for `tierIndex`. Start `slotPath` with
`mandatory` without an index or `optional` with the index of the optional cost. For each step
down the recipe, append an `option` with its index within the parent cost.

Reuse a `position` from the feed only for the same crafted part and blueprint. Drop the qualities
when replacing the part or changing its acquisition. The Exchange catalogue flattens the recipe.
The order of `recipe.groups` and the group `key` cannot tell you the path. Only add a new quality
if you know the original path, for example from the game files.

Use an integer from 0 to 1000. The default of 500 reads back as an omitted entry. Send each
position at most once. If the recipe offers a choice between ingredients, omit `qualities`.

## Reading the loadouts — `GET /exchange/v1/me/loadouts`

A snapshot without `cursor`, the changes since it with one: the same `cursor`, paging and
tombstones as [blueprints](blueprints.md#reading-the-set--get-exchangev1meblueprints). **A page
holds at most 100 loadouts**; `limit` goes from 1 to 100. Only the member's own loadouts are in it.

A loadout is in the feed again when one of these changes:

- its name, link, slots, paint or assignments;
- the ship's active mark, a share, or `dormant`;
- the `status` of an entry, for example after a game patch, or when an administrator hides a part;
- with `exchange.loadouts.notes`, one of its notes.

Take the entry as a whole each time. A change of a `status`, a share or `dormant` moves none of the
three counters.

A deleted loadout arrives as a tombstone whose `key` is its `loadoutId`. A ship that goes takes its
loadouts along. When a [patch change](patch-change.md) wiped the ship, the tombstone names it; you
may keep a copy of the loadout of your own.

## One loadout resolved — `GET /exchange/v1/me/loadouts/{id}/resolved`

What the ship flies with this loadout: every slot of the ship with the part that counts, as the
Basetool's editor shows it. It carries no computed value.

| Field | Meaning |
| --- | --- |
| `loadoutId`, `shipId` / `loanerId`, `paint` | As in the feed. |
| `version`, `slotsVersion`, `activeVersion` | The counters the answer was read at. |
| `slots` | Every slot in game order, each before the ones below it. |
| `weaponGroups` | `[{firedBy, slots}]`: who fires the top mounts, the pilot's group first. A mount belongs to its group with everything below it. |

An entry of `slots`:

| Field | Meaning |
| --- | --- |
| `slot`, `parentSlot` | The slot's path and the path of the next slot above it, absent at the top. |
| `slotKind` | The equipment the slot takes, as in the [catalogue domains](catalog-domains.md). |
| `positions` | The position words of the slot, such as `["WING", "LEFT"]`, in the order of its port name. |
| `number` | Counts from 1 in game order where slots below one parent share `slotKind` and `positions`; absent for the only one. |
| `minSize`, `maxSize` | The sizes it takes, when the game files say so. |
| `fixed` | Whether the slot takes its factory part only. |
| `settable` | Whether an entry can name the slot; `false` where two slots share one path. |
| `itemBt` | The part that counts; absent for an empty slot and for an unknown factory part. |
| `unknownPart` | Whether the slot holds a factory part the Basetool does not know. |
| `memberSet` | Whether the part, or the emptiness, is what the member set. |
| `standIn` | Why the factory part counts instead: `PART_RETIRED`, `PART_DOES_NOT_FIT` or `EMPTY_DRIVE_SLOT`. |

Word a slot's name yourself from `slotKind`, `positions` and `number`; no two slots below one parent
share all three.

A loadout the member does not have answers `404 NOT_FOUND`, whether it is unknown or another
member's. A dormant one has no resolved view and answers `409 LOADOUT_DORMANT`.

## Changing loadouts — `POST /exchange/v1/me/loadouts/changes`

Needs `exchange.loadouts.write`. Send an `Idempotency-Key` and a change set of 1 to 100 ops, `dryRun`
optional. All ops of a set together name at most 2,000 slots, resets and assignments; a larger set is
refused `413 BATCH_TOO_LARGE` as a whole. A set costs one write of the daily quota.

```json
{
  "ops": [
    {"op": "link", "externalId": "vk-41", "loadoutId": "9b1d6a52-0c3e-4f7a-8d21-5e6f7a8b9c01"},
    {
      "op": "slots",
      "loadoutId": "9b1d6a52-0c3e-4f7a-8d21-5e6f7a8b9c01",
      "slotsVersion": 4,
      "slots": [{"slot": "hardpoint_missile_rack"}],
      "resetSlots": ["hardpoint_shield_generator"],
      "paint": {"itemBt": null}
    }
  ]
}
```

| Op | Fields | Does |
| --- | --- | --- |
| `link` | `externalId`, `loadoutId` | Attaches your id to a loadout on the server, a dormant one too. An id that was linked to another loadout moves. |
| `create` | `externalId`, `shipId` or `loanerId`, `name`, optional `erkulUrl`, `paint`, `slots`, `assignments`, `loadoutId`, `override` | Creates a loadout that is not active, linked to your id. |
| `update` | `loadoutId`, `version`, optional `name`, `erkulUrl` | Changes name and link; what you leave out stays, `"erkulUrl": null` removes the link. |
| `slots` | `loadoutId`, `slotsVersion`, optional `slots`, `resetSlots`, `assignments`, `resetAssignments`, `paint` | Changes the slots, assignments and paint you name. |
| `activate` | `shipId` or `loanerId`, `loadoutId` or `null`, `activeVersion` | Marks a loadout of that ship active, or none. |
| `delete` | `loadoutId`, `version`, `slotsVersion` | Deletes the loadout with its notes and its share. |

**Name only what you change.** A slot no op names stays as it is, one with a stale entry included. An
entry of `slots` has the fields of the feed without `status`: without `itemBt` the slot stays
explicitly empty. `resetSlots` gives a slot its factory part back. To move a part, set the target and
reset the source in one op. `"paint": {"itemBt": null}` takes the factory paint.

A recipe position you leave out of `qualities` has quality 500. Leave `blueprintGuid` out when only
one blueprint makes the part; the Basetool then adds it, so take the entry from your next pull.

**The first sync links before it creates.** Match your loadouts with the feed, link the matches over
all your sets, then create the rest. Never set the active mark in it.

**Creating a deleted loadout again.** Send its former `loadoutId` with the `create`. When it was deleted
elsewhere, or went with its ship, the op is refused `REMOVED_ELSEWHERE`; ask the member and send it
with `override: true`. The new loadout has a new `loadoutId`.

The server decides the ops in order, each on what the earlier ones left, in one transaction. **An op
applies as a whole or not at all**: one refused slot refuses the op, and the result names every slot
concerned in `slots`. The other ops still apply. After an op applied, its counter is one higher, so
a second op of the set on the same part sends the raised counter.

| Case | `result` | `reason` |
| --- | --- | --- |
| The state is already the one asked for, or a loadout of the member to delete is already gone | `unchanged` | — |
| An id the member never had, or another member's | `unmatched` | `UNMATCHED` |
| `shipId` names a loaner, `loanerId` an own ship | `rejected` | `IS_LOANER`, `IS_SHIP` |
| A counter the loadout or the mark no longer has; a `create` under an `externalId` you already linked or with the `loadoutId` of a stored loadout | `rejected` | `VERSION_CONFLICT` |
| The loadout has another `externalId` of your installation | `rejected` | `LINK_TARGET_TAKEN` |
| The former loadout was deleted elsewhere or went with its ship | `rejected` | `REMOVED_ELSEWHERE`; for a patch change the result item names it in `patchChange` |
| Another loadout of the ship has the name, ignoring case | `rejected` | `NAME_TAKEN`; `id` is that loadout |
| A name that shows nothing, over 60 characters or with a control or direction character | `rejected` | `NAME_NOT_ALLOWED` |
| A link outside `erkul.games`, or over 500 characters | `rejected` | `LINK_NOT_ALLOWED` |
| The ship has ten loadouts | `rejected` | `LOADOUT_LIMIT` |
| The ship's type carries no loadouts at present; only `link` and `delete` apply | `rejected` | `LOADOUT_DORMANT` |
| A slot the catalogue gives no `slotKind`, two slots that share the path, or a path over 1000 characters | `rejected` | `SLOT_NOT_OFFERED` |
| The loadout would have more than 500 entries or 500 assignments | `rejected` | `TOO_MANY_SLOTS` |
| A part that does not fit its slot, a paint of another ship type, or an item the Basetool does not know or offer | `rejected` | `ITEM_DOES_NOT_FIT` |
| `acquisition` on an empty slot; `qualities` without `CRAFTED`, over 1000 or on an unknown or repeated position | `rejected` | `ACQUISITION_INVALID` |
| A blueprint that does not make the part, or none named though several do | `rejected` | `BLUEPRINT_MISMATCH` |
| An assignment on a slot that is no top mount, or on point defence | `rejected` | `ASSIGNMENT_NOT_ALLOWED` |

A slot named twice in one op, by whatever case, is a malformed request: `400 SCHEMA_INVALID`, and
nothing of the set is written.

**Mass changes.** A `delete` counts as a removal for the
[mass-change guard](../sync-guide.md#the-mass-change-guard), against the member's loadouts, once
per stored loadout it names, whatever counters it sends; emptying or resetting slots never does.
`dryRun: true` decides every op and writes nothing, without asking the guard.

**Undo.** The member can undo your loadout writes under *Connected applications*. If the member or
another application edited a loadout between two of your changes, undo leaves that loadout
in place with its current settings. The same protection applies to intervening edits of a
private note and to a ship you created that holds the member's work. A deleted loadout
comes back under a new `loadoutId` with its slots, without its notes and its share. It is active again
when it was active, unless somebody else moved the ship's active mark since. The member must
select it again for each mission that used it. Restoring the active mark leaves mission choices
untouched. If a change to a ship ends a loaner, all loadouts on that loaner and their shares
are lost, including the member's own. Undo cannot restore them even if the loaner returns.
Loadouts you created go, unless the member shared one or chose it for an open mission, and names you
gave from one loadout to another go back. **The shares you started in that span end**, so their codes
stop working; a share the member started stays. Only when the undo sets a ship back to its earlier
type or takes a loaner away does every share of the loadouts on it end, the member's own included, as
with every such change. A ship you deleted returns with its loadouts as they were before your first
write to them.

## Private notes — `GET` and `POST /exchange/v1/me/loadouts/{id}/notes`

A member can keep one private note on every slot of a loadout. Both routes need
`exchange.loadouts.notes`; `exchange.loadouts.write` is not needed and does not replace it.

`GET …/notes` answers `{loadoutId, notes}`, every note of the loadout:

| Field | Meaning |
| --- | --- |
| `noteId` | Opaque identifier of the note. |
| `slot` | The slot's path. |
| `text` | The note, at most 2,000 characters. |
| `version` | The counter to send back with a change. |
| `slotGone` | Whether the ship has no such slot at present; always `true` for a dormant loadout. |

`POST …/notes/changes` takes an `Idempotency-Key` and a change set of 1 to 100 ops, `dryRun`
optional; a larger one is refused `413 BATCH_TOO_LARGE`. It costs one write of the daily quota.

```json
{
  "ops": [
    {"op": "set", "slot": "hardpoint_missile_rack", "text": "Swap before the escort run."},
    {
      "op": "set",
      "noteId": "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d",
      "version": 2,
      "text": "Bought at Lorville."
    },
    {"op": "delete", "noteId": "8b9c0d1e-2f3a-4b4c-9d5e-6f7a8b9c0d1e", "version": 0}
  ]
}
```

A `set` with `slot` writes a new note, for a slot without an entry as well. A `set` with `noteId` and
`version` changes the text, and a `delete` takes the note away. The ops are decided in order and
each on its own.

| Case | `result` | `reason` |
| --- | --- | --- |
| The note already has this text | `unchanged` | — |
| A `noteId` this loadout does not have | `unmatched` | `UNMATCHED` |
| A `version` the note no longer has, or a new note for a slot that has one | `rejected` | `VERSION_CONFLICT` |
| A slot the ship does not offer | `rejected` | `SLOT_NOT_OFFERED` |
| A text that is empty, over 2,000 characters, or with a control character other than a line break or tab | `rejected` | `NOTE_TOO_LONG` |

**A note you overwrite or delete is gone.** The Basetool keeps no copy of its text, and the member's
undo leaves notes alone. A `delete` counts as a removal for the
[mass-change guard](../sync-guide.md#the-mass-change-guard), against the member's notes on all
loadouts, once per stored note it names, whatever `version` it sends.

## Sharing by code

A share code opens the loadout as it is now, read-only, for every member, until the share ends. A
loadout has at most one. **A code travels in a body only**: keep it out of paths, logs and
diagnostics. The feed carries the code of a running share with `exchange.loadouts.share`.

| Route | Needs | Does |
| --- | --- | --- |
| `POST /exchange/v1/me/loadouts/{id}/share` | `exchange.loadouts.share` | Shares the loadout and answers `{loadoutId, shareCode}`. |
| `POST /exchange/v1/me/loadouts/{id}/share/end` | `exchange.loadouts.share` | Ends the share, whoever started it, and answers `{loadoutId}`. |
| `POST /exchange/v1/share-codes/open` | `exchange.loadouts.read` or `exchange.traderoutes.plan` | Says what a code opens. |
| `POST /exchange/v1/me/loadouts/take-over` | `exchange.loadouts.write` | Copies a shared loadout onto a ship or loaner of the member. |

Sharing and ending take no body. Sharing a loadout that is shared already answers with the running
code. That share stays the member's when the member started it, and an undo of your writes leaves it
alone, unless it sets the ship back to its earlier type or takes the loaner away. Ending a share that
does not run succeeds and changes nothing.

`open` takes `{"code": "k7m2p-q9xwb"}` and answers `{kind, loadout?}`. For `LOADOUT` the `loadout`
carries `name`, `shipTypeBt`, `buildVersion`, `dormant`, `paint`, `slots` and `weaponGroups` as in the
resolved view, and `entriesWithoutSlot`, the number of entries whose slot the ship type no longer has.
It names no owner and no way the parts were got. Without `exchange.loadouts.read` only the kind comes,
and so for a trade route (`ROUTE`):
[open it as a job](trade-routes.md#opening-a-saved-or-a-shared-route), which costs a lookup of its
own. A client that knows it has a route's code goes there directly.

`take-over` takes the code and the ship:

```json
{
  "code": "k7m2p-q9xwb",
  "shipId": "4f1c2d3e-5a6b-4c7d-8e9f-0a1b2c3d4e5f",
  "name": "Escort, borrowed"
}
```

Name `shipId` or `loanerId`, a ship of the same type. Without `name`, or with an empty one, the copy
takes the name of the shared loadout; a name the ship has already gets the next free number, such as
`Escort (2)`. It answers `{loadoutId, name, version, slotsVersion}`; the copy is not active, carries
no `externalId` until you `link` one, and says of no part how it was got. All of it is copied or
nothing. The member's undo takes the copy back.

**The key is kept with the copy, not the answer.** Every take-over runs, also within the hour in which
the gateway replays the answers of other writes. A key your client already took a loadout over under
for this member answers that copy with its current name and counters, whatever the body asks, also
after a `5xx` that came once the copy was stored and after the share ended. It copies nothing and
costs no lookup. The key goes with the copy: once that is deleted or undone, the same key copies
again.

**When the owner saves the loadout while you copy it,** the answer is `409 VERSION_CONFLICT` and
nothing is written. There is nothing to pull: send the same request again under the same key. Any other
refusal can be sent again under its key as well, once its cause is gone.

**Opening and taking over share one budget of 30 lookups a minute** with the member's web session.
Beyond it the answer is `429 RATE_LIMITED` with `Retry-After`. A code that opens nothing costs one
too, a take-over for an unknown ship none.

Sharing, ending and taking over need an `Idempotency-Key` and cost one write of the daily quota each;
opening needs none and costs none. An answer with a code is not kept for a replay: the same request
under the same key runs again and gives the running code. If the member ended the share meanwhile, the
repeat starts a new share with a new code.

## Errors

| Code | When |
| --- | --- |
| `400 SCHEMA_INVALID` | `limit` is not an integer from 1 to 100, or the id in the path is no loadout id. |
| `403 SCOPE_MISSING` | The token or the client lacks `exchange.loadouts.read`, for opening a code both that and `exchange.traderoutes.plan`, for a change set `exchange.loadouts.write`, for the notes `exchange.loadouts.notes`, for sharing `exchange.loadouts.share`. |
| `400 NAME_NOT_ALLOWED` | The name for a copy shows nothing, is over 60 characters or holds a control or direction character. |
| `404 NOT_FOUND` | The member has no loadout with this id, or no ship or loaner to copy onto. |
| `404 SHARE_NOT_FOUND` | The code opens nothing, or no loadout to take over: unknown and ended answer alike. |
| `409 LOADOUT_DORMANT` | The ship's type carries no loadouts at present, so there is no resolved view, share or copy. |
| `409 SHARING_BANNED` | An administrator barred the member from sharing. |
| `409 SHIP_TYPE_MISMATCH` | The ship to copy onto is of another type than the shared loadout. |
| `409 SHARE_NOT_COPYABLE` | A part or the paint of the shared loadout no longer fits. |
| `409 LOADOUT_LIMIT` | The ship to copy onto has ten loadouts. |
| `409 VERSION_CONFLICT` | The owner saved the shared loadout while it was copied; nothing is written. Pull nothing and send the same take-over again under the same key. |
| `409 MASS_CHANGE_CONFIRMATION_REQUIRED` | The guard holds the change set back until the member confirms it. |
| `409 HANGAR_LOANERS_BUSY` | Another change, such as a catalogue update or a write of the same ship, locks the member's ships or loaners; nothing is written. Retry the same request under the same key after a few seconds. |
| `409 PESSIMISTIC_LOCK` | Another change, such as a catalogue import, locks a part or paint the change set names or the take-over copies, or the active mark of one of the change set's ships, for longer than 1.5 seconds; nothing is written. Retry the same request under the same key after a short wait. |
| `410 CURSOR_EXPIRED` | The cursor is older than the tombstones, or not one the server issued. |
| `413 BATCH_TOO_LARGE` | A change set has more than 100 ops, or one of loadouts more than 2,000 slot changes. |
| `429 RATE_LIMITED` | The member's budget of share-code lookups is spent, or a [rate limit](../sync-guide.md#rate-limits-quota-and-back-off). |

The full list is the [error registry](../errors.md).
