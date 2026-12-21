# Catalogue domains

The Basetool's game catalogue, cut into **catalogue domains**: one slice of the catalogue you fetch
and are granted as a unit, with its own version. Each domain is a snapshot: an entry point that
names the current version, and immutable pages that hold the rows. There is no change feed and no
cursor.

| Domain | Scope | Rows |
| --- | --- | --- |
| `manufacturers` | `exchange.catalog.manufacturers.read` | one per manufacturer |
| `items` | `exchange.catalog.items.read` | one per game item |

A route needs its domain's scope; without it the answer is `403 SCOPE_MISSING`. The
[catalogue routes](catalog.md) `resolve` and `locations` are separate.

The Basetool is an unofficial fan project, not affiliated with Cloud Imperium Games. The catalogue
holds structured facts of the game and display names, never descriptions or media.

## The entry point — `GET /exchange/v1/catalog/<domain>`

The answer is a [`catalog-entry`](../schemas/):

```json
{
  "domain": "manufacturers",
  "variant": "MEMBER",
  "version": 12,
  "generatedAt": "2026-12-20T09:15:02Z",
  "rowCount": 1412,
  "pageCount": 2,
  "pages": [
    "/exchange/v1/catalog/manufacturers/v/12/1",
    "/exchange/v1/catalog/manufacturers/v/12/2"
  ],
  "build": {"version": "4.4.0-live.13220821", "changeNumber": 13220821},
  "patch": {"version": "4.4.0", "origin": "PUBLIC_PATCH"},
  "importRun": {
    "id": "0e3c58b0-4a77-4f42-9d55-3a7c2b0f6a10",
    "exportedAt": "2026-12-19T21:40:00Z",
    "appliedAt": "2026-12-19T22:05:13Z"
  },
  "completeness": [{"kind": "MANUFACTURER", "completeness": "COMPLETE"}],
  "lastCorrectionChangeAt": "2026-12-20T08:51:44Z",
  "attribution": [
    {
      "source": "P4K",
      "credit": "Star Citizen®, Cloud Imperium Games",
      "url": "https://support.robertsspaceindustries.com/hc/en-us/articles/360006895793-Star-Citizen-Fankit-and-Fandom-FAQ",
      "license": "https://support.robertsspaceindustries.com/hc/en-us/articles/360006895793-Star-Citizen-Fankit-and-Fandom-FAQ"
    }
  ],
  "redirects": [
    {
      "fromBt": "5d0c8d4e-2b1a-4c3e-9f2a-7c1d2e3f4a5b",
      "toBt": "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"
    }
  ]
}
```

- `version` is also the `ETag`. Send it back as `If-None-Match`: while it is current the answer is
  `304` without a body, which costs nothing.
- The entry point is `Cache-Control: private, max-age=300`. Asking more often than every five
  minutes gains nothing.
- `completeness` names each catalogue kind behind the domain. `PARTIAL` means the last import read
  only part of that kind; its rows stay as the Basetool holds them.
- `redirects` lists rows an administrator merged into another. Replace a stored `fromBt` by its
  `toBt`; chains are already resolved.
- `attribution` lists the sources the values come from, with their credit and terms. Show the
  credit wherever you show the data.
- Before the first snapshot of a domain exists, the answer is `503 CATALOG_NOT_READY` with
  `Retry-After`.

## Pages — `GET /exchange/v1/catalog/<domain>/v/<version>/<n>`

The answer is a [`catalog-page`](../schemas/): the rows of one page, ordered by `bt`.

```json
{
  "domain": "manufacturers",
  "variant": "MEMBER",
  "version": 12,
  "page": 1,
  "pageCount": 2,
  "rows": [
    {
      "bt": "0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
      "guid": "7f6e5d4c-3b2a-4190-8f7e-6d5c4b3a2918",
      "retired": null,
      "visibleInBasetool": true,
      "sources": ["P4K", "SC_WIKI"],
      "code": "AEGS",
      "name": "Aegis Dynamics",
      "itemManufacturer": false,
      "vehicleManufacturer": true
    }
  ]
}
```

- A page holds at most 1000 rows and at most 1 MiB. It takes no query parameter and has no cursor;
  the entry point names every page.
- Pages never change: `Cache-Control: private, max-age=604800, immutable`.
- A version stays readable for 7 days after the next one appears. After that its pages answer
  `410 CATALOG_VERSION_EXPIRED`: fetch the entry point again and read the new version.
- A version above the current one, or a page beyond `pageCount`, is `404`.

## Rows

Every row carries:

| Field | Meaning |
| --- | --- |
| `bt` | the Basetool id, always present; the key to store |
| `guid` | the game-file GUID, or `null` for a row the game files do not hold |
| `retired` | `null`, or `{reason, at}` for a row its leading source retired; still delivered in full |
| `visibleInBasetool` | whether the Basetool shows the row |
| `sources` | `P4K`, `SC_WIKI`, or `UNKNOWN` |
| `corrections` | the markers of the row's corrected values, empty when there are none |

`retired.reason` is `P4K_DELETED` (gone from the game files), `P4K_HIDDEN` (hidden after review),
`SC_WIKI_DELETED`, `UEX_DELETED` or `UNKNOWN`. A reference to another domain's row is a pair
`<target>Bt` and `<target>Guid`.

Values are the corrected values the Basetool holds; `corrections` marks them (see below). Treat an
unknown enum value as `UNKNOWN` and ignore fields you do not know: new fields and values arrive
within `v1`.

### `manufacturers`

| Field | Meaning |
| --- | --- |
| `code` | the manufacturer's code, e.g. `AEGS` |
| `name` | the English display name |
| `itemManufacturer` | whether the manufacturer makes items, or `null` when unknown |
| `vehicleManufacturer` | whether the manufacturer makes vehicles, or `null` when unknown |

### `items`

| Field | Meaning |
| --- | --- |
| `className` | the item's class name in the game files |
| `name` | the English display name |
| `manufacturerBt`, `manufacturerGuid` | the manufacturer, a row of `manufacturers` |
| `type`, `subType` | the item type and sub type, e.g. `Cooler` |
| `size` | the size, or `null` |
| `grade` | the grade letter, or `null` |
| `itemClass` | the component class, e.g. `MILITARY`, or `null` |
| `mass` | the mass, or `null` |
| `kind` | the Basetool's own item kind, e.g. `VEHICLE_ITEM` |
| `unobtainableSince` | since when the item cannot be obtained in the game, or `null` |
| `stats` | `[{property, value}]`, the item's base stat values and component values, ordered by `property`, e.g. `WEAPON_DAMAGE`, `SHIELD_MAX_REGEN`, `QUANTUM_JUMP_RANGE`, `ARMOR_ENERGY_THRESHOLD`, `POWER_CONSUMPTION_SEGMENTS`, `VEHICLE_ARMOR_DEFLECTION_PHYSICAL` |
| `defaultLoadout` | `[{path, minSize, maxSize, types, flags, itemBt, itemGuid}]`, the ports of the item's own default loadout; `path` joins the port names from the root with `/` and stays stable across versions |
| `defaultMounts` | `[{vehicleGuid, editable, fixed}]`, how often a vehicle's default loadout mounts the item on editable and on fixed ports |
| `ports` | `[{container, ordinal, name, minSize, maxSize, types, flags, portTags, requiredTags}]`, the ports the item's definition declares, ordered by `container`, then `ordinal`; `container` and `ordinal` identify a port, as a `name` can repeat within an item; a size of `null` sets no limit |
| `tags`, `requiredTags` | the tags the item carries for the ports it fits and the tags it requires of them, as the game spells them, a leading `$` included |

An item marked unobtainable stays visible in the Basetool. `stats` holds only the values the
Basetool imports today; more arrive within `v1`. Shield, quantum drive and armour values state
times in seconds, distances in metres, speeds in metres per second, and resistances, absorptions,
mitigations, multipliers and ratios as plain numbers, a share being a fraction of one. Resource
flow values state each draw in the unit the game uses for it, named by the property's suffix:
`_SEGMENTS` and a power range's `_START` in power segments, `_SRU` and an unsuffixed draw in
standard resource units per second, `_CENTI_SRU` in hundredths and `_MICRO_SRU` in millionths
of one.

### Correction markers

Curators and scmdb correct values the game files get wrong. Each entry of a row's `corrections`
marks one value the row delivers that a correction replaced:

| Field | Meaning |
| --- | --- |
| `pointer` | the JSON Pointer of the corrected field in the row, e.g. `/type` or `/stats/0/value` |
| `exportPath`, `index` | where the game-file export holds the value; `index` names a list entry |
| `raw` | the value the game files carry, a string, number, boolean or `null` |
| `since` | when the correction was made |
| `state` | `ACTIVE`, or `RAW_CHANGED` when the game files changed since the correction |
| `reason` | `{de, en}`, why the value was corrected; scmdb gives at most an English note |
| `evidence` | a link backing the correction, or `null` |
| `source` | `CURATOR` or `SCMDB` |
| `confirmedBuild` | `{version, changeNumber}`, the latest build the correction applied to |

`reason`, `evidence`, `source` and `confirmedBuild` are member-only. A correction of one entry of
a list (`tags`, `requiredTags`, or a port's `portTags`, `requiredTags` and `flags`) points at the
list and names the entry in `index`. A port's `name`, `container`, `ordinal`, sizes and tag lists
are marked, e.g. `/ports/2/maxSize`, its `flags` only for members, its `types` not at all.

`raw` is always the raw value of the game-file export, not the row's form of it: for `grade` it is
the export's integer while the row shows the letter.

A pointer into `stats`, `defaultMounts` or `ports` is only valid for the row it arrives with, since
the list order can change between versions. Only corrections of delivered values are marked: none
for names, descriptions or loadouts, and none while a row is retired as `P4K_DELETED`.

## Limits

The entry points and pages have limits of their own, apart from the general
[per-minute limits](../sync-guide.md#rate-limits-quota-and-back-off):

| Limit | Default |
| --- | --- |
| catalogue requests per minute, per member of your client | 60 |
| catalogue requests per minute, over all members of your client | 600 |
| transfers per UTC day, per member and domain | 10 |

- A **transfer** is the first page you read of a version on a UTC day. Every further page of that
  version the same day is free, so a full download, a retry or a resumed one costs one transfer.
- The entry point and every `304` are free. A page read that does not end in `200` costs nothing.
- `resolve` of kind `ITEM` counts against `items`: one transfer per started block of 500 references.
- `RateLimit` and `RateLimit-Policy` on a catalogue answer describe your catalogue bucket.
- Your client's own limits, when the Basetool set any, are in the
  [service document](connect.md) as `catalogMemberRequestsPerMinute`,
  `catalogClientRequestsPerMinute` and `catalogTransfersPerDay`.

A domain's version rises at most every 15 minutes. Poll the entry point, which is free, and fetch
the pages only when its version changed.

## Public route

The `public` variant of each domain is served without a token, for clients whose users hold no
Basetool account. It is switched off unless the Basetool says otherwise; while it is off, every
`/catalog/**` path answers `404`.

| Route | Answer |
| --- | --- |
| `GET`/`HEAD /catalog/v1/public/<domain>` | the entry point, `catalog-entry#/$defs/public` |
| `GET`/`HEAD /catalog/v1/public/<domain>/v/<version>/<n>` | a page, the domain's public page |

- Send no `Authorization`, `DPoP` or query string; the gateway ignores them.
- The entry point and pages have the member route's shape. `variant` is `PUBLIC`, the page URLs
  start with `/catalog/v1/public/`, and `attribution` lists the P4K entry only.
- Public rows carry only the values REQ-CATX-002 marks public, without `visibleInBasetool` and
  `sources`.
- Caching: the entry point is `public, max-age=300` with the version as `ETag`, `304` on a
  matching `If-None-Match`; a page is `public, max-age=604800, immutable`; `410` is
  `public, max-age=3600`; `404`, `429`, `502` and `503` are `no-store`.
- No CORS headers are sent; a browser page cannot read the route across origins.
- `503 EXCHANGE_DISABLED` means the exchange is switched off; wait for `Retry-After`.

### Public route limits

The gateway counts per network: your IPv4 address, or the `/64` of your IPv6 address.

| Limit | Value | Over it |
| --- | --- | --- |
| requests per network | 120 per minute | `429 RATE_LIMITED`, `Retry-After` until a slot frees |
| requests to the whole route | 1200 per minute | `503 PUBLIC_CATALOG_BUSY`, `Retry-After: 60` |
| transfers per network and domain | 50 per UTC day | `429 QUOTA_EXCEEDED`, `Retry-After` until midnight UTC |

- A transfer is an entry point answered `200`. A page and a `304` are free.
- Over the daily cap, `If-None-Match` with the version you hold still gets `304`; only a new
  version is refused until midnight UTC. Poll with `If-None-Match` and the cap rarely matters.
- `503 SERVICE_UNAVAILABLE` with `Retry-After: 30` means the gateway cannot count transfers just
  now; it refuses a `200` rather than skip the cap.
- Every refusal is `no-store` and carries `Retry-After`; wait for it before you retry.

## Recommended client behaviour

- Keep the last complete snapshot of each domain, and replace it only once every page of a new
  version arrived.
- Poll the entry point with `If-None-Match` at most every five minutes.
- On `410`, fetch the entry point again. On `429` or `503`, wait for `Retry-After`.
- Fall back to reading the game files yourself only while you hold no snapshot.

## Errors

| Status | `code` | When |
| --- | --- | --- |
| `403` | `SCOPE_MISSING` | the token lacks the domain's scope |
| `404` | `NOT_FOUND` | an unknown version or page |
| `410` | `CATALOG_VERSION_EXPIRED` | the version expired |
| `429` | `RATE_LIMITED` | a catalogue per-minute limit is exhausted; honour `Retry-After` |
| `429` | `QUOTA_EXCEEDED` | the day's transfers are used up; `Retry-After` runs to midnight UTC |
| `503` | `CATALOG_NOT_READY` | no snapshot of the domain exists yet |
| `503` | `SERVICE_UNAVAILABLE` | the transfers cannot be counted; `Retry-After: 30` |
| `429` | `RATE_LIMITED` | public route: the network sent more than 120 requests this minute |
| `429` | `QUOTA_EXCEEDED` | public route: the network spent its 50 transfers of the domain today |
| `503` | `PUBLIC_CATALOG_BUSY` | public route: the route's budget of the minute is spent |
| `503` | `SERVICE_UNAVAILABLE` | public route: the daily cap cannot be counted |

The gateway's general errors are in [Errors](../errors.md).
