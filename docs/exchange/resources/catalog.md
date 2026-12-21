# Catalogue

Two routes that turn a client's own names for things into the Basetool's. Each needs the read scope
of the catalogue domain it serves ([scopes](#scopes)), and neither is a write.
Which loaners a ship type grants is no catalogue route: the
[loaner matrix](loaners.md#the-loaner-matrix--get-exchangev1loaner-matrix) needs
`exchange.hangar.read`.
The catalogue itself, as versioned snapshots per domain, is in
[catalogue domains](catalog-domains.md).

## Scopes

| Route | Scope |
| --- | --- |
| `GET /exchange/v1/catalog/locations` | `exchange.catalog.starmap.read` |
| `POST /exchange/v1/catalog/resolve`, `kind` `BLUEPRINT` | `exchange.catalog.blueprints.read` |
| `POST /exchange/v1/catalog/resolve`, `kind` `ITEM` | `exchange.catalog.items.read` |
| `POST /exchange/v1/catalog/resolve`, `kind` `MATERIAL` | `exchange.catalog.commodities.read` |
| `POST /exchange/v1/catalog/resolve`, `kind` `SHIP_TYPE` | `exchange.catalog.ships.read` |

A resolve whose `kind` needs a scope the token lacks is `403 SCOPE_MISSING`; a body without a known
`kind` stays `400 SCHEMA_INVALID`.

**Transition.** Both routes used to be open to any exchange scope. Until the transition ends, a
token with any other exchange scope still passes; the
[service document](connect.md#service-document--get-exchangev1) lists this under
`deprecations`, with the end as `sunset`. From that date such a token gets `403 SCOPE_MISSING`, so
request the catalogue scopes your client uses now.

## Resolve references — `POST /exchange/v1/catalog/resolve`

The body is a [`resolve-request`](../schemas/): one `kind` and 1 to 500
[item references](../formats.md) of that kind.

```json
{
  "kind": "BLUEPRINT",
  "refs": [
    {"bt": "bp-cf-337-panther-repeater", "name": "CF-337 Panther Repeater"},
    {"scRecord": "bp_craft_arclight"},
    {"name": "Unknown Thing"}
  ]
}
```

What each field is matched against, per kind:

| `kind` | `guid` | `bt` | `scRecord` | `scGuid` | `uexId` | `locKey` | `rsiName` | `name` |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `BLUEPRINT` | the produced item's GUID, the product's key | the product key, the same value as a blueprint's feed `key`, or a name key stored earlier (deprecated) | the blueprint's Wiki key | the blueprint's Wiki or game-file UUID, or its output item's | the output item's UEX id | the output item's name key | — | the web import's chain: exact, alias, pack-tag strip, fuzzy |
| `ITEM` | — | the item id, or the id of an item merged into it | the class name | the Wiki or game-file UUID | the UEX item id | the name key | — | exact, ignoring case; current items before retired ones |
| `MATERIAL` | — | the material id, or the id of a material merged into it | the Wiki key | the Wiki or game-file UUID | the UEX commodity id | the name key | — | exact, canonical, alias, fuzzy |
| `SHIP_TYPE` | — | the ship type id, or the id of a ship type merged into it | the class name, else the base of its variant group | the game-file GUID or the Wiki UUID | the UEX vehicle id, else its curated class-name alias | the name key | the store name of one of the type's RSI identities, ignoring case (below) | the full name, manufacturer word included: exact ignoring case, folded, then word by word (below); a name several ship types share is `ambiguous` |

A reference takes the first of its fields, in the order `guid`, `bt`, `scRecord`, `scGuid`, `uexId`,
`locKey`, `rsiName`, that resolves to exactly one entry. If none does, a `name` that resolves to
exactly one entry wins; otherwise the first field that resolved to several decides, and a reference
with nothing that resolved is `unmatched`. `v1` accepts `nameLocale` but does not use it for
matching: send `locKey`, which is the same in every language, whenever you have it.

For `ITEM`, an item the game no longer has, or one the Basetool hid, counts under `scRecord`,
`scGuid`, `uexId`, `locKey` and `name` only when no current item carries the same value. Such a
twin therefore never makes the current item `ambiguous`, while a value only such items carry still
resolves, so a member can lower or move the stock they hold. Booking such an item in is refused with
`ITEM_RETIRED`.

For `SHIP_TYPE`, the `name` of a type is its in-game name, which opens with the manufacturer word:
`Anvil Carrack`, `MISC Starlancer TAC`, `Mirai Guardian QI`. A `name` you send is compared with that
full name: first exactly, ignoring case, then folded to letters and digits, then word by word, first
the ship types whose name contains all the words of yours and, only when there are none, those whose
name consists of words yours contains. Unlike the Basetool's own hangar import, `resolve` never drops
the manufacturer word, so a bare model name such as `Carrack` is found only word by word and answers
`ambiguous` between `Anvil Carrack` and `Anvil Carrack Expedition`. Send the name with its
manufacturer word, as the game spells it. A type found word by word resolves under a `name` other
than the one you sent: compare `ref.name` with yours when only an exact match may be taken.

For `SHIP_TYPE`, `rsiName` is RSI's store name of a ship, as the pledge store and the RSI hangar
show it, such as `Ironclad Assault`. It is compared, ignoring case, with the store names of the
ship types' RSI identities, which the Basetool reads from a curated pledge dataset, so it also finds
a concept ship that no game file lists yet. A store name several ship types share is `ambiguous`; a
type the game no longer has, or one the Basetool hid, counts under it only when no current type
holds the same store name. Send `rsiName` for a ship you read from the RSI hangar. Every other
`kind` ignores it.

When the Basetool merges two entries of one thing, such as a commodity UEX listed twice, the `bt`
of the merged entry keeps resolving to the one that stays. The answer carries the current `bt`;
store it in place of the old one. The merged entry's `name` is not kept as an alias, so send the
`bt`, not the old name.

The answer is a [`resolve-response`](../schemas/) with one result per reference, in request order:

```json
{
  "results": [
    {"index": 0, "status": "resolved",
     "ref": {"guid": "de20695c-eb2f-4b68-be6f-9806cbd205a7",
             "bt": "de20695c-eb2f-4b68-be6f-9806cbd205a7", "name": "CF-337 Panther Repeater"}},
    {"index": 1, "status": "ambiguous",
     "candidates": [{"bt": "a", "name": "A"}, {"bt": "b", "name": "B"}]},
    {"index": 2, "status": "unmatched"}
  ]
}
```

| `status` | Carries | What a client does |
| --- | --- | --- |
| `resolved` | `ref` with `bt`, the Basetool's `name` and, for a blueprint keyed by its produced item, `guid` | Store `guid` for a blueprint, else `bt`, and send it from then on. |
| `ambiguous` | `candidates`, at most ten `{guid, bt, name}` | Let the member pick. A fuzzy suggestion is always `ambiguous`, even alone. |
| `unmatched` | nothing | Show it to the member; do not send it in a change set. |

Every `name` in `ref` and `candidates` holds at most 200 characters, the length `item-ref` allows;
a longer catalogue name is cut to it. Refer to the entry again by `guid` or `bt`, not by that
`name`.

A ship type, as `ref` and as each of the `candidates`, carries two more fields, for every exchange
scope:

| Field | Meaning |
| --- | --- |
| `holdable` | `true` when a member may hold a ship of the type: the Basetool offers it, or it is a concept ship the Basetool does not hide. `false` for every other type, such as a hidden one, or one the game files no longer list or never listed that is no concept ship. |
| `typeStatus` | The status of the type, the same values a ship carries in the [ship feed](ships.md#a-ship): `FLIGHT_READY`, `IN_CONCEPT`, `IN_PRODUCTION`, `CONCEPT_SHIP` or `NOT_IN_GAME`. |

```json
{"index": 0, "status": "resolved",
 "ref": {"bt": "5a4d0000-0000-4000-8000-000000001303", "name": "Sandbox Concept Cruiser",
         "holdable": true, "typeStatus": "CONCEPT_SHIP"}}
```

Read `typeStatus` for the Basetool's mark of any type, also of one the member holds no ship of, in
place of UEX's `is_concept`. Resolve again from time to time: an administrator can mark a type a
concept ship or hide it, and the next answer carries the change. A ship change set reads the same
`holdable`: it creates a ship, or changes one to a type, only when the type is `holdable: true`,
and refuses the others with `SHIP_TYPE_NOT_HOLDABLE` ([ships](ships.md)).

`warnings[]` holds at most 50 `{pointer, code}`: `LOC_KEY_UNRESOLVED` at `/refs/<i>/locKey` for a
reference with a `locKey` whose key fields did not resolve, and `UNKNOWN_FIELD` for a field the
schema does not declare.

The change sets resolve their references the same way, so resolving first is optional. It lets a
client settle `ambiguous` and `unmatched` with the member before it writes, instead of reading them
back as per-op results. A stock op resolves its `material` as a `MATERIAL` first and, when no
material matches, as an `ITEM`.

## Warehouse locations — `GET /exchange/v1/catalog/locations`

No parameters. The answer is a [`location-list`](../schemas/): the warehouse's non-hidden locations,
ordered by name, each with its UEX city or space station when it is linked to one (a city link wins)
and with `guid`, the DataForge GUID of its starmap object, when it is linked to one: its own, else
its city's, else its space station's. `name` is the warehouse's own name for the place, cut to the
200 characters `location` allows.

```json
{
  "items": [
    {
      "name": "Area18",
      "uex": {"kind": "CITY", "id": 4},
      "guid": "5b0a2c7e-1f3d-4e8a-9c6b-2d4f8a1e7c30"
    },
    {"name": "Seraphim Station"}
  ]
}
```

These are the only places a stock lot or a ship can be at. A `location` in a change set resolves by
its `guid` first, then by its `uex` link, then by the exact `name` of a non-hidden location, then
by the cut `name` this list answered for a longer one; a value that matches nothing falls through to
the next, and a place none of them matches is refused per op as `LOCATION_UNKNOWN` and is never
created. So is a cut `name` that several locations' names cut to. Offer the member a place from
this list instead. The list changes rarely; reading it once per session is enough.

## Errors

| Code | When |
| --- | --- |
| `400 SCHEMA_INVALID` | The request breaks `resolve-request`, for example more than 500 references or a reference without any field. |
| `403 SCOPE_MISSING` | The token carries no exchange scope at all that the registry grants. |

The full list is the [error registry](../errors.md).
