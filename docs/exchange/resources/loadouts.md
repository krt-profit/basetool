# Loadouts

A loadout is what a member plans or flies in the slots of one of their ships: the parts, how they
got them, the paint and who fires a top mount. A ship or a loaner has up to ten, and at most one of
them is its active one. Reading needs `exchange.loadouts.read`, which is granted only with
`exchange.hangar.read`. Two further capabilities add to what the read shows:
`exchange.loadouts.notes` the mark of the private notes, `exchange.loadouts.share` the code of a
share.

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
| `qualities` | `[{position, quality}]` of a crafted part. A recipe position that is not named has quality 500. |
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

## Errors

| Code | When |
| --- | --- |
| `400 SCHEMA_INVALID` | `limit` is not an integer from 1 to 100. |
| `403 SCOPE_MISSING` | The token or the client lacks `exchange.loadouts.read`. |
| `410 CURSOR_EXPIRED` | The cursor is older than the tombstones, or not one the server issued. |

The full list is the [error registry](../errors.md).
