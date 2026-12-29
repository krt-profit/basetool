# Ships

The ships the member owns in the Hangar. Reading needs `exchange.hangar.read`, changing needs
`exchange.hangar.write`. Purchase data is never exchanged in either direction: no pledge id, no
purchase date and no price. The one exception is the coarse `origin` of a ship.

## A ship

| Field | Meaning |
| --- | --- |
| `shipId` | Opaque identifier of the server's ship. |
| `externalId` | Your id for this ship, when **this installation** linked it. |
| `version` | The ship's version; every `upsert` and `remove` of it must send the current one. |
| `shipType` | `{bt, name}`; `bt` is the ship type's Basetool id. |
| `name` | The member's name for the ship; absent when it has none. Up to 255 characters. |
| `insurance` | `{kind: LTI}` or `{kind: MONTHS, months}` with 0 to 120 months. |
| `location` | `{name, uex?, guid?}` of the warehouse location, when the ship has one. |
| `fitted` | Whether the ship is fitted. |
| `orgUnit` | `{id, name, shorthand, kind}` of the [org unit](org-units.md) the ship belongs to; absent when it belongs to none. |
| `orgUnitVersion` | The counter of the ship's org unit. It moves only when the unit changes, and `version` does not move with it. |
| `origin` | `PLEDGE` (bought on the RSI website), `IN_GAME` (bought with in-game currency) or `UNKNOWN` (not chosen yet). A patch wipe can remove only `IN_GAME` ships; `UNKNOWN` counts as pledged. |
| `typeStatus` | The status of the ship's type, the mark the Basetool shows beside it (see below). |

**Origin.** A ship from a hangar file import, or with an RSI pledge id, is locked to `PLEDGE`: it
always reads `PLEDGE`, whatever was chosen before. The lock comes from the server and does not move
`version`, but the ship is in the feed again when an import locks it.

**Type status.** `typeStatus` says whether the ship's type can be flown in the game:

| Value | Meaning |
| --- | --- |
| `FLIGHT_READY` | The game files list the type and it is no concept ship. |
| `IN_CONCEPT` | A concept ship RSI lists as in concept. |
| `IN_PRODUCTION` | A concept ship RSI lists as in production. |
| `CONCEPT_SHIP` | A concept ship whose production status the Basetool does not hold. |
| `NOT_IN_GAME` | The game files do not list the type, and it is no concept ship. |

A concept ship is a type a member may hold but no player can fly yet. A ship of a concept type is an
ordinary entry of the feed and always reads `PLEDGE`. Hiding a ship type in the Basetool does not
change its status. The server always sends `typeStatus`; it stays optional in `v1`, which only
grows, so treat a value you do not know like `CONCEPT_SHIP`. Use it in place of UEX's
`is_concept`, which decides nothing in the Basetool.

## Reading the ships — `GET /exchange/v1/me/ships`

A snapshot without `cursor`, the changes since it with one: the same `cursor`, `limit`, paging and
tombstones as [blueprints](blueprints.md#reading-the-set--get-exchangev1meblueprints). Only the
member's own ships are in it; a ship given to another member arrives as a tombstone. A tombstone's
`key` is the `shipId` of the ship that is gone. The member's loaners are never in the feed; they
have [a feed of their own](loaners.md).

A ship is in the feed again when its unit changes, and when its unit is renamed or gets a new
shorthand; so the `orgUnit` you hold is never stale. It is also in the feed again when the
`name`, `uex` or `guid` of its `location` changes, so the `location` you hold is never stale
either. And it is in the feed again when the status of its type changes, for every member holding
that type: a type the Basetool marks a concept ship or lifts the mark from, or one the game files
come to list or stop listing, so the `typeStatus` you hold is never stale. Read `orgUnit` as the
ship's unit
as it is now: it need not be one of the units `GET /exchange/v1/me/org-units` lists, for example
after the member left that unit.

## Links

A link ties one of your ids to one server ship. Links belong to the **installation**: each
installation links its own ids, so two devices with separate local databases never mistake each
other's ids. Per installation, a server ship has at most one `externalId`, and an `externalId`
points at at most one ship. The feed shows each ship's `externalId` for the calling installation
only.

An `externalId` never carries a purchase identifier such as an RSI pledge id, since purchase data is
never exchanged. Derive it instead, for example as a SHA-256 hash of the pledge id and the ship's
index in the pledge.

**Link before you create.** The member's hangar is usually not empty — it may come from a Fleetview
import or the web. On the first sync, pull the snapshot, match your ships to the server's, and send
a `link` for every match. Only then `upsert` the ships without a match. A client that creates first
duplicates the hangar.

## Changing ships — `POST /exchange/v1/me/ships/changes`

Send an `Idempotency-Key` and a change set of 1 to 500 ops, `dryRun` optional:

```json
{
  "ops": [
    {"op": "link", "externalId": "vk-7", "shipId": "s-1"},
    {
      "op": "upsert",
      "externalId": "vk-8",
      "shipType": {"name": "Ursa Rover"},
      "name": "Pathfinder",
      "insurance": {"kind": "LTI"}
    },
    {"op": "remove", "shipId": "s-2", "version": 4}
  ]
}
```

| Op | Fields | Does |
| --- | --- | --- |
| `link` | `externalId`, `shipId` | Links your id to one of the member's ships. Re-linking an id moves it off its old ship. |
| `upsert` without `shipId` | `externalId`, `shipType`, `insurance`, optional `name`, `location`, `fitted`, `orgUnit`, `origin` | Creates a ship and links it. |
| `upsert` with `shipId` | the same, plus `version`, and `orgUnitVersion` to change the unit | Updates the ship and links it, if it is not linked yet. |
| `remove` | `shipId`, `version` | Deletes the ship. |

An `upsert` writes `shipType`, `name`, `insurance` and `location` as sent: leaving out `name` or
`location` clears it, so send the ship's current values — the server's, or the member's change to
them — with every `upsert`. Only an absent `fitted` or `origin` keeps the ship's value; a new ship
without `fitted` is not fitted, and one without `origin` is `UNKNOWN`, or `PLEDGE` for a concept
type. `shipType` resolves as a `SHIP_TYPE` reference, `location` as in
[the catalogue](catalog.md#warehouse-locations--get-exchangev1cataloglocations). For a ship you read
from the RSI hangar, send its store name as `rsiName`, such as `{"rsiName": "Ironclad Assault"}`;
it also finds a concept ship that no game file lists ([the catalogue](catalog.md)).

**Ship types.** A create, or a change of a ship's type, may name every ship type that
`catalog/resolve` answers with `holdable: true`: a flight-ready type, or a concept ship the
Basetool does not hide. A type with `holdable: false` — a hidden concept ship, a second row of a
game ship, an edition or a module, a type the Basetool hid or retired — is refused with
`SHIP_TYPE_NOT_HOLDABLE`. An `upsert` that keeps the ship's current type applies, whatever that
type has become. Resolve the types before you write and keep a refused one local; see
[the catalogue](catalog.md).

**Origin.** Send `PLEDGE` for a ship you know was pledged, for example one you read from the RSI
hangar with a pledge id, and `IN_GAME` for one the member bought in the game. A ship the member
added by hand without saying stays `UNKNOWN` until they choose. A change of `origin` moves the
ship's `version`. A ship locked to `PLEDGE` refuses any other value with `ORIGIN_LOCKED`; sending
`PLEDGE` for it changes nothing.

A ship of a concept type is always `PLEDGE`: its type sets it, since no one can buy such a ship in
the game. An `upsert` without `origin` stores `PLEDGE` for it, also when it changes a ship to a
concept type, and `IN_GAME` or `UNKNOWN` for it is refused with `ORIGIN_SET_BY_TYPE` — also on a
ship locked to `PLEDGE`, where this reason comes before `ORIGIN_LOCKED`. A ship changed from a
concept type to a flight-ready one keeps `PLEDGE` and takes another `origin` again. A ship of a
concept type is never fitted; `fitted: true` changes nothing for it.

**Loaners are not ships.** Never send the loaners you read from the RSI hangar as ships. The
server cannot tell a loaner from a ship the member bought, so an `upsert` creating one adds an own
ship to the member's hangar. The Basetool keeps the member's loaners itself, from the ships the
member holds; they are never in this feed, and an op naming one of their ids is `rejected` with
`IS_LOANER`. Read the member's loaners from their own feed,
[`GET /exchange/v1/me/loaners`](loaners.md), and change them through
[their own change sets](loaners.md#changing-loaners--post-exchangev1meloanerschanges). A batch that
creates, retypes or removes a ship can change the member's loaners; the mass-change guard counts
only the member's own ships, and a loaner that ends because of the batch is no removal.

**Loss of a loaner.** If the change ends the
loaner, all its loadouts and their shares are lost, including the member's own. Undoing the
change can bring back the loaner, but cannot restore those loadouts or shares. If a deleted
loadout returns on an owned ship, the member must select it again for any mission that used it.

**Org unit.** `orgUnit` works differently: leaving it out never changes the ship's unit. Send it to
choose one: the `id` of one of the units [`GET /exchange/v1/me/org-units`](org-units.md) lists, or
`null` for none. A new ship without `orgUnit` belongs to the member's only unit, or to none when
the member has none or several. To change the unit of an existing ship, send the ship's
`orgUnitVersion` with it; the change does not move the ship's `version`, so an `upsert` you built
before it still applies. Sending the unit the ship already has changes nothing, even when the
member has left that unit, and needs no `orgUnitVersion`.

The server decides the ops in order, as if the earlier ones had already run, in one transaction; a
batch may update or remove a ship only once. How an op that is not applied is reported:

| Case | `result` | `reason` |
| --- | --- | --- |
| `link` to a ship already linked to that id | `unchanged` | — |
| `upsert` that changes nothing on an already linked ship | `unchanged` | — |
| `remove` of a ship that is already gone | `unchanged` | — |
| A `shipId` the member does not own or the server never had, or a ship type that matches nothing | `unmatched` | `UNMATCHED` |
| `upsert` that would create a ship of, or change a ship to, a ship type no member may hold (`holdable: false`) | `rejected` | `SHIP_TYPE_NOT_HOLDABLE` |
| A ship type that matches several | `ambiguous` | `AMBIGUOUS` |
| A place without a warehouse location | `rejected` | `LOCATION_UNKNOWN` |
| `link` or `upsert` of a ship this installation links to another id | `rejected` | `LINK_TARGET_TAKEN` |
| `upsert` or `remove` with a `version` the ship no longer has, or of a ship an earlier op of the batch changed | `rejected` | `VERSION_CONFLICT`; for a stale `version` after a patch change moved the ship the result item names it in `patchChange` ([patch change](patch-change.md#pushing-against-what-a-patch-change-removed)) |
| `upsert` without `shipId` for an id this installation already linked | `rejected` | `VERSION_CONFLICT` |
| `upsert` of a ship the web, the app, the system, another client, another installation or a patch change removed | `rejected` | `REMOVED_ELSEWHERE`; for a patch change the result item names it in `patchChange` |
| `upsert` naming an `orgUnit` the member does not directly belong to | `rejected` | `ORG_UNIT_NOT_ALLOWED` |
| `upsert` changing the unit without `orgUnitVersion`, or with one the ship no longer has | `rejected` | `ORG_UNIT_VERSION_CONFLICT` |
| `upsert` sending `IN_GAME` or `UNKNOWN` for a ship of a concept type: a create, an update, or a change to such a type | `rejected` | `ORIGIN_SET_BY_TYPE` |
| `upsert` sending another `origin` than `PLEDGE` for a ship locked to `PLEDGE`, when no concept type sets it | `rejected` | `ORIGIN_LOCKED` |
| `link`, `upsert` with `shipId` or `remove` naming one of the member's loaners | `rejected` | `IS_LOANER` |

On `VERSION_CONFLICT`, pull the feed, merge, and send the op again under a new `Idempotency-Key`; an
id already linked means the ship exists — update it by its `shipId`. On `LINK_TARGET_TAKEN`, pull and
re-link. On `ORG_UNIT_VERSION_CONFLICT`, pull the feed and ask again with the unit and counter it
shows; on `ORG_UNIT_NOT_ALLOWED`, read the member's units again. On `ORIGIN_LOCKED` or
`ORIGIN_SET_BY_TYPE`, take `PLEDGE` from the feed and send the op again without `origin` or with
`PLEDGE`. On `SHIP_TYPE_NOT_HOLDABLE`, keep the ship local and tell the member that the Basetool
does not take that type; resolve it again later, since a type can become holdable. An `upsert`
naming a ship the server no longer has brings it back only when this installation removed it, or
with `override: true` after the member agreed. It comes back as a **new ship with a new `shipId`**,
linked to your id.

**Missions.** Removing a ship detaches it from the mission units it was assigned to, and the member
sees that audited. Changing a ship to a concept type, which no mission flies, detaches it from the
units of planned and active missions; the units of finished missions keep it. A loaner that ends
because the batch removed or retyped its granting ship leaves its units the same way. The result
counts all these units in `detachedFromMissions`.

**Loaners in the result.** `loanersAdded` and `loanersRemoved` count the loaners the member newly
holds and no longer holds because of the batch. Read the loaner feed for which ones. A `dryRun`
reports 0 for all three counters:

```json
{
  "dryRun": false,
  "applied": 3,
  "unchanged": 0,
  "notApplied": 0,
  "results": [],
  "detachedFromMissions": 1,
  "loanersAdded": 1,
  "loanersRemoved": 2
}
```

**Mass changes.** A `remove`, and an `upsert` that changes both the name and the ship type, also
to or from a concept type, count as removals for the
[mass-change guard](../sync-guide.md#the-mass-change-guard), against all the member's ships,
concept ships included. `dryRun: true` decides every op and writes nothing, without asking the
guard.

## Errors

| Code | When |
| --- | --- |
| `400 SCHEMA_INVALID` | The change set, `limit` or a parameter breaks the contract, for example an `upsert` with `shipId` but no `version`. |
| `400 IDEMPOTENCY_KEY_MISSING` | A change set without a well-formed `Idempotency-Key`. |
| `409 MASS_CHANGE_CONFIRMATION_REQUIRED` | The batch removes too much; the member confirms it. |
| `409 PESSIMISTIC_LOCK` | A patch change is being recorded right now; nothing is written. Retry the same request under the same key after a few seconds. |
| `409 HANGAR_LOANERS_BUSY` | Another change, such as a catalogue update or a patch change, locks the member's ships and loaners; nothing is written. Retry the same request under the same key after a few seconds. |
| `410 CURSOR_EXPIRED` | The cursor is older than the tombstones, or not one the server issued. |
| `413 BATCH_TOO_LARGE` | More than 500 ops, or too large to hold for the member's confirmation. |

The full list is the [error registry](../errors.md).
