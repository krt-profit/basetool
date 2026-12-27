# Loaners

A loaner is a ship RSI lends a member while a ship they pledged cannot be flown yet. The Basetool
keeps the member's loaners itself, from the ships the member holds and the loaner matrix: a member
holds a loaner of a type when one of their own ships of a concept type grants it, at most one of
each type, however many ships grant it. Reading needs `exchange.hangar.read`, changing a loaner's
location, fitted mark, unit or hide mark needs `exchange.hangar.write`. No client creates, retypes
or removes a loaner. A loaner is never a ship of [the ship feed](ships.md) and never something to
push as one. The
[loaner matrix](#the-loaner-matrix--get-exchangev1loaner-matrix) tells which loaners each ship type
grants.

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
  longer holds arrives as a tombstone whose `key` is its `loanerId`. One granted again later is a
  new entry with a new `loanerId`. When the Basetool merges two accounts of one member, a loaner
  moving to the kept account is a tombstone in the feed of the emptied one and an entry in the feed
  of the kept one; when it merges two ship types, a loaner of the merged type arrives with the
  surviving `shipType`.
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

## Changing loaners — `POST /exchange/v1/me/loaners/changes`

Send an `Idempotency-Key` and a change set of 1 to 500 ops, `dryRun` optional. Change a loaner only
when the member asks for it; the [sync guide](../sync-guide.md#ships-loaners-are-not-ships) explains
why.

```json
{
  "ops": [
    {"op": "update", "loanerId": "l-1", "version": 2, "location": {"name": "Area18"}, "fitted": true},
    {"op": "update", "loanerId": "l-2", "version": 0, "orgUnit": "ou-squadron-1", "orgUnitVersion": 1},
    {"op": "hide", "loanerId": "l-3"},
    {"op": "show", "loanerId": "l-4"}
  ]
}
```

| Op | Fields | Does |
| --- | --- | --- |
| `update` | `loanerId`, `version`, optional `location`, `fitted`, `orgUnit`, `orgUnitVersion` | Writes the loaner's location, fitted mark and unit. |
| `hide` | `loanerId` | Hides the loaner, as the member's switch in the hangar does. |
| `show` | `loanerId` | Shows a hidden loaner again. |

An `update` writes `location` as sent: leaving it out clears it, so send the loaner's current
location — the server's, or the member's change to it — with every `update`. An absent `fitted`
keeps the loaner's. `orgUnit` works as for a ship: leaving it out keeps the unit; to change it,
send the `id` of one of the member's units or `null` for none, with the loaner's `orgUnitVersion`.
A unit change does not move the loaner's `version`. An `update` that changes nothing is
`unchanged`.

`hide` and `show` set or clear the member's mark of the loaner's type and carry no `version`. A
hidden loaner is offered to no mission: hiding one that is assigned to a mission unit releases it
from the units of planned and active missions, and the mission's leaders hear of it. The result
counts the released units in `detachedFromMissions`; a `dryRun` reports 0.

The server decides the ops in order, as if the earlier ones had already run, in one transaction; a
batch changes a loaner only once. How an op that is not applied is reported:

| Case | `result` | `reason` |
| --- | --- | --- |
| `update` that changes nothing, `hide` of a hidden or `show` of a shown loaner | `unchanged` | — |
| A `loanerId` the member never held, or another member's | `unmatched` | `UNMATCHED` |
| A `loanerId` the member no longer holds: a tombstone in this feed | `rejected` | `REMOVED_ELSEWHERE`; for a patch change the result item names it in `patchChange` |
| The id of one of the member's own ships | `rejected` | `IS_SHIP` |
| `update` with a `version` the loaner no longer has, or an op on a loaner an earlier op of the batch changed | `rejected` | `VERSION_CONFLICT` |
| A place without a warehouse location | `rejected` | `LOCATION_UNKNOWN` |
| `update` naming an `orgUnit` the member does not directly belong to | `rejected` | `ORG_UNIT_NOT_ALLOWED` |
| `update` changing the unit without `orgUnitVersion`, or with one the loaner no longer has | `rejected` | `ORG_UNIT_VERSION_CONFLICT` |

On `VERSION_CONFLICT` or `ORG_UNIT_VERSION_CONFLICT`, pull the feed and send the op again under a
new `Idempotency-Key`. On `REMOVED_ELSEWHERE`, drop the loaner: a loaner granted again later is a
new entry with a new `loanerId`, so there is no `override`. On `IS_SHIP`, the id is a ship; change
it through the [ship change sets](ships.md#changing-ships--post-exchangev1meshipschanges).

**Mass changes.** A `hide` counts as a removal for the
[mass-change guard](../sync-guide.md#the-mass-change-guard), against the member's shown loaners; an
`update` or a `show` never does. `dryRun: true` decides every op and writes nothing, without asking
the guard.

**Undo.** The member can undo your loaner writes under *Connected applications*: a loaner goes back
to its location, fitted mark, unit and hide mark while the member still holds it and nothing else
changed it since.

## The loaner matrix — `GET /exchange/v1/loaner-matrix`

The loaner matrix the Basetool applies, the same for every member and free of member data. Reading
needs `exchange.hangar.read`. The answer holds two lists of the same shape:

- **`items`** — the pairs the Basetool grants: exactly the loaners a member sees for each ship type
  in the Basetool's ship catalogue, after its administrators' corrections. Show them as the loaners
  a type grants, also for types the member holds no ship of. Hidden types are in it.
- **`possibleLoaners`** — every pair the RSI loaner article lists, resolved to the Basetool's ship
  types, as CCU Game's Fleetview export reads it: rows of flight-ready ships are in it, the
  administrators' corrections are not applied.
  Use it only to recognise loaner entries in a third-party export before you write ships; see the
  [sync guide](../sync-guide.md#ships-loaner-entries-in-third-party-exports).

The loaners the member holds come only from
[`GET /exchange/v1/me/loaners`](#reading-the-loaners--get-exchangev1meloaners). Never derive them
from either list.

| Field | Meaning |
| --- | --- |
| `shipType` | `{bt, name}` of the granting ship type. |
| `loaners` | `[{bt, name}]`: the loaner types it grants, or in `possibleLoaners` the ones the article lists for it; at least one. |

Both lists hold only types with at least one pair. They are sorted by the granting type's name, and
each `loaners` list by name, ignoring case. There is no paging; the schema caps each list at 1000
entries. Both lists are empty until the Basetool applies its first matrix revision. No entry carries
a source, a date or a type status: look a type's status up with [`catalog/resolve`](catalog.md).

```json
{
  "items": [
    {
      "shipType": {"bt": "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d", "name": "Kraken"},
      "loaners": [{"bt": "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e", "name": "Polaris"}]
    }
  ],
  "possibleLoaners": [
    {
      "shipType": {"bt": "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d", "name": "Kraken"},
      "loaners": [{"bt": "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e", "name": "Polaris"}]
    },
    {
      "shipType": {"bt": "5c6d7e8f-9a0b-4c1d-8e2f-3a4b5c6d7e8f", "name": "Mantis"},
      "loaners": [{"bt": "6d7e8f9a-0b1c-4d2e-9f3a-4b5c6d7e8f9a", "name": "Guardian QI"}]
    }
  ]
}
```

**Read it once per session.** The matrix changes rarely: when RSI updates its article, and when the
Basetool's administrators correct a pair. It carries no `ETag` and no date; read it once per session
and keep it for that session. Every read counts against the per-minute rate limits.

## Errors

| Code | When |
| --- | --- |
| `400 SCHEMA_INVALID` | The change set, `limit` or a parameter breaks the contract, for example an `update` without `version`. |
| `400 IDEMPOTENCY_KEY_MISSING` | A change set without a well-formed `Idempotency-Key`. |
| `403 SCOPE_MISSING` | The token or the client lacks `exchange.hangar.read`, or `exchange.hangar.write` for a change set. |
| `409 MASS_CHANGE_CONFIRMATION_REQUIRED` | The batch hides too many loaners; the member confirms it. |
| `409 RELOCATION_PENDING` | An `update` names a loaner a pending relocation locks; nothing is written. |
| `409 PESSIMISTIC_LOCK` | A patch change is being recorded right now; nothing is written. Retry the same request under the same key after a few seconds. |
| `409 HANGAR_LOANERS_BUSY` | Another change, such as a catalogue update or a patch change, locks the member's ships and loaners; nothing is written. Retry the same request under the same key after a few seconds. |
| `410 CURSOR_EXPIRED` | The cursor is older than the tombstones, or not one the server issued. |
| `413 BATCH_TOO_LARGE` | More than 500 ops, or too large to hold for the member's confirmation. |

The full list is the [error registry](../errors.md).
