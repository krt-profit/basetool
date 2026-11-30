# Loaners

A loaner is a ship RSI lends a member while a ship they pledged cannot be flown yet. The Basetool
keeps the member's loaners itself, from the ships the member holds and the loaner matrix: a member
holds a loaner of a type when one of their own ships of a concept type grants it, at most one of
each type, however many ships grant it. Reading needs `exchange.hangar.read`. A loaner is never a
ship of [the ship feed](ships.md) and never something to push as one.

## A loaner

| Field | Meaning |
| --- | --- |
| `loanerId` | Opaque identifier of the held loaner. A loaner that ends and is granted again later gets a new one. |
| `version` | The loaner's version. |
| `shipType` | `{bt, name}` of the loaner's type, always a flight-ready game type. |
| `grantedBy` | `[{bt, name}]`: the distinct types of the member's own ships that grant the loaner, sorted by name. Never a ship id or a ship's name. |
| `location` | `{name, uex?, guid?}` of the warehouse location, when the loaner has one. |
| `fitted` | Whether the loaner is fitted. |
| `orgUnit` | `{id, name, shorthand, kind}` of the [org unit](org-units.md) the loaner belongs to; absent when it belongs to none. |
| `orgUnitVersion` | The counter of the loaner's org unit. It moves only when the unit changes, and `version` does not move with it. |
| `hidden` | Whether the member or an administrator hid the loaner. |

A loaner carries no name, insurance, `origin` or purchase data: it is no ship the member bought.

```json
{
  "loanerId": "4e2a9c7b-1d3f-4a5e-8b6c-7d8e9f0a1b2c",
  "version": 1,
  "shipType": {"bt": "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e", "name": "Polaris"},
  "grantedBy": [{"bt": "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d", "name": "Kraken"}],
  "location": {"name": "Area18", "uex": {"kind": "CITY", "id": 4}},
  "fitted": true,
  "orgUnitVersion": 0,
  "hidden": false
}
```

**Hidden loaners** are in the feed with `hidden: true`. The Basetool shows them only behind a
switch of the member's hangar and offers them to no mission; show them the same way.

## Reading the loaners — `GET /exchange/v1/me/loaners`

A snapshot without `cursor`, the changes since it with one: the same `cursor`, `limit`, paging and
tombstones as [blueprints](blueprints.md#reading-the-set--get-exchangev1meblueprints). Only the
member's own loaners are in it.

The member's loaners change without any write of yours: when the member adds, retypes or removes a
ship, when a type becomes a concept ship or flight ready, when the loaner matrix changes, and when
two accounts or two ship types are merged. Follow the feed and hold the loaners as it says.

- **New and ended loaners.** A loaner the member newly holds arrives as an entry; one the member no
  longer holds arrives as a tombstone. One granted again later is a new entry with a new
  `loanerId`. When the Basetool merges two accounts of one member, a loaner moving to the kept
  account is a tombstone in the feed of the emptied one and an entry in the feed of the kept one;
  when it merges two ship types, a loaner of the merged type arrives with the surviving `shipType`.
- **Never stale.** A loaner is in the feed again when its location, fitted mark or unit changes,
  when its unit is renamed or gets a new shorthand, when the `name`, `uex` or `guid` of its
  `location` changes, when it is hidden or shown, and when its `grantedBy` changes, for example
  because the member added a second ship that grants it. A change of `grantedBy` alone does not
  move `version`.
- **Read `orgUnit`** as the loaner's unit as it is now: it need not be one of the units
  [`GET /exchange/v1/me/org-units`](org-units.md) lists.

Every page counts against the same rate limits as the other feeds; a client that follows the feed
reads one page per pass.

## Loaners are not ships

Never send a loaner you read from the RSI hangar as a ship: the server cannot tell it from a ship
the member bought, so an `upsert` would add an own ship to the member's hangar, and a change set
naming a `loanerId` as a `shipId` is `rejected` with `IS_LOANER`. Match the loaners of the RSI
hangar against this feed by their type instead. See the
[sync guide](../sync-guide.md#ships-loaners-are-not-ships).

## Errors

| Code | When |
| --- | --- |
| `400 SCHEMA_INVALID` | `limit` or a parameter breaks the contract. |
| `403 SCOPE_MISSING` | The token or the client lacks `exchange.hangar.read`. |
| `410 CURSOR_EXPIRED` | The cursor is older than the tombstones, or not one the server issued. |

The full list is the [error registry](../errors.md).
