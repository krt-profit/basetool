# Catalogue domains

The Basetool's game catalogue, cut into **catalogue domains**: one slice of the catalogue you fetch
and are granted as a unit, with its own version. Each domain is a snapshot: an entry point that
names the current version, and immutable pages that hold the rows. There is no change feed and no
cursor.

| Domain | Scope | Rows |
| --- | --- | --- |
| `manufacturers` | `exchange.catalog.manufacturers.read` | one per manufacturer |
| `items` | `exchange.catalog.items.read` | one per game item |
| `blueprints` | `exchange.catalog.blueprints.read` | one per blueprint |
| `commodities` | `exchange.catalog.commodities.read` | one per commodity |
| `blueprint-pools` | `exchange.catalog.blueprints.read` | one per blueprint pool |
| `contracts` | `exchange.catalog.contracts.read` | one per contract and sub contract |
| `contract-scenarios` | `exchange.catalog.contracts.read` | one per contract scenario |
| `factions` | `exchange.catalog.factions.read` | one per faction reputation |
| `ships` | `exchange.catalog.ships.read` | one per ship or vehicle type |
| `loadouts` | `exchange.catalog.loadouts.read` | one per type with a default loadout |
| `starmap` | `exchange.catalog.starmap.read` | one per starmap object |
| `shops` | `exchange.catalog.shops.read` | one per shop |

A route needs its domain's scope — `blueprint-pools` is read with the blueprints' scope,
`contract-scenarios` with the contracts' scope; without it the answer is `403 SCOPE_MISSING`.
The [catalogue routes](catalog.md) `resolve` and `locations` are separate.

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
- `redirects` lists rows merged into another. Replace a stored `fromBt` by its `toBt`; chains are
  already resolved.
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
| `defaultLoadout` | `[{path, minSize, maxSize, types, flags, itemBt, itemGuid, slotKind}]`, the ports of the item's own default loadout; `path` joins the port names from the root with `/` and stays stable across versions |
| `defaultMounts` | `[{vehicleGuid, editable, fixed}]`, how often a vehicle's default loadout mounts the item on editable and on fixed ports |
| `ports` | `[{container, ordinal, name, minSize, maxSize, types, flags, portTags, requiredTags, slotKind}]`, the ports the item's definition declares, ordered by `container`, then `ordinal`; `container` and `ordinal` identify a port, as a `name` can repeat within an item; a size of `null` sets no limit |
| `tags`, `requiredTags` | the tags the item carries for the ports it fits and the tags it requires of them, as the game spells them, a leading `$` included |

A port's `slotKind` says which kind of loadout slot it is, e.g. `WEAPON_GUN` or `SHIELD`. A port
without it is not offered: a member's loadout takes no entry on it. A client that lets a member
equip a ship offers the ports with a `slotKind` and leaves the others out. Only members get it.

An item marked unobtainable stays visible in the Basetool. `stats` holds only the values the
Basetool imports today; more arrive within `v1`. Shield, quantum drive and armour values state
times in seconds, distances in metres, speeds in metres per second, and resistances, absorptions,
mitigations, multipliers and ratios as plain numbers, a share being a fraction of one. Resource
flow values state each draw in the unit the game uses for it, named by the property's suffix:
`_SEGMENTS` and a power range's `_START` in power segments, `_SRU` and an unsuffixed draw in
standard resource units per second, `_CENTI_SRU` in hundredths and `_MICRO_SRU` in millionths
of one.

### `blueprints`

| Field | Meaning |
| --- | --- |
| `key` | the blueprint's record name in the game files, e.g. `BP_CRAFT_MiningHead_Helix_S1` |
| `name` | the English display name of the item it produces |
| `itemBt`, `itemGuid` | the item it produces, a row of `items` |
| `categoryBt`, `categoryGuid` | the blueprint's category |
| `craftTimeSeconds` | how long crafting takes, in seconds |
| `availableByDefault` | whether every player holds the blueprint from the start |
| `dismantleTimeSeconds`, `dismantleEfficiency` | how long dismantling takes, in seconds, and the share of the inputs it returns, a fraction of one |
| `recipe` | `{requiredGroupCount, modifiers, groups}`, the recipe, or `null` |
| `dismantleReturns` | `[{resourceGuid, commodityBt, quantityScu}]`, what dismantling returns |

A recipe's `groups` are its requirement groups (build slots) in recipe order, each
`{key, optional, requiredCount, modifiers, ingredients}`: `key` is the slot's name in the game
files, e.g. `FRAME`, and a craft fills `requiredCount` of its ingredients. An ingredient is
`{kind, resourceGuid, itemGuid, commodityBt, itemBt, quantityScu, quantityUnits, minQuality}`,
`kind` `RESOURCE` (a commodity, in SCU) or `ITEM` (an item, in units); `commodityBt` and `itemBt`
are rows of `commodities` and `items`. A modifier changes a stat of the crafted item by the
quality of the inputs: `{propertyGuid, propertyKey, valueKind, qualityMin, qualityMax,
atMinQuality, atMaxQuality, segments}`, `valueKind` `MULTIPLIER` or `ADDITIVE`, and `segments`
`[{qualityMin, qualityMax, atStart, atEnd}]` for a modifier with several ranges. Names and labels
are not delivered.

### `blueprint-pools`

| Field | Meaning |
| --- | --- |
| `className` | the pool's record name in the game files |
| `totalWeight` | the sum of the slot weights |
| `slots` | `[{slot, blueprintBt, blueprintGuid, weight}]`, every slot in the pool's order |

A blueprint pool is a reward table: each of its slots names a blueprint with a weight. `slot` is
the slot's index in the pool, so a pool that names a blueprint twice lists it twice;
`weight / totalWeight` is the slot's share of the pool. `blueprintBt` is a row of `blueprints`,
or `null` for a blueprint the Basetool does not hold.

### `commodities`

| Field | Meaning |
| --- | --- |
| `name` | the English display name |
| `type` | `RAW`, `REFINED` or `NO_REFINE` |
| `density` | grams per cubic centimetre |
| `resourceTypeGuid` | the GUID of the commodity's resource type in the game files |
| `refinedCommodityBt`, `refinedCommodityGuid` | the commodity it refines into, another row of `commodities` |
| `resourceGroups` | `[{bt, guid, className}]`, the commodity's resource group, then each parent group up to the root |
| `resourceType` | `{bt, guid, className, validateDefaultCargoBox, cargoContainers}`, the commodity's resource type, or `null` |

A resource type's `cargoContainers` are `[{slot, entityClassGuid}]`, the default cargo boxes per
size slot (e.g. `oneSCU`), each naming the entity class of the box; `validateDefaultCargoBox`
says whether the game checks the default box. A commodity an administrator hid is delivered with
`visibleInBasetool: false`. `redirects` lists commodities an administrator merged.

### `contracts`

| Field | Meaning |
| --- | --- |
| `contractGuid`, `subContractGuid`, `debugName`, `handler` | the contract's identity in the game files |
| `title`, `contractor`, `missionType` | the English title, contractor and mission type the game shows |
| `generatorGuid`, `generatorRecordPath`, `templateGuid`, `brokerEntryGuid`, `missionTypeGuid` | the records the contract comes from |
| `factionBt`, `factionGuid` | the faction reputation the contract counts for, a row of `factions` |
| `giverFactionBt`, `giverFactionGuid`, `giverFactionSource` | the faction reputation that gives it |
| `minStandingGuid`, `maxStandingGuid` | the standing band the contract needs |
| `release` | `{notForRelease, workInProgress, handlerNotForRelease, handlerWorkInProgress}` |
| `cooldowns` | `{hasPersonalCooldown, personalCooldownTime, personalCooldownTimeVariation, abandonedCooldownTime, abandonedCooldownTimeVariation, layer}` |
| `timeToComplete`, `buyInAmount` | the time limit and the buy-in |
| `rules` | `canBeShared`, `illegal`, `onceOnly`, `maxPlayersPerInstance`, `availableInPrison`, `canReacceptAfterAbandoning`, `canReacceptAfterFailing`, `hideInMobiGlas`, each `{value, layer}` |
| `offer` | `{localityGuids, brokerFallback, places}`, where the contract is offered |
| `pickupPlaces` | `[{starmapObjectGuid, objectType, name}]`, where cargo is picked up |
| `blueprintRewards` | `[{poolBt, poolGuid, source, chance}]`, a row of `blueprint-pools` each |
| `reputationGains` | `[{factionBt, factionGuid, scopeGuid, amount}]` |
| `standingRequirements` | `[{level, exclude, includePrerequisiteWhenSharing, factionBt, factionGuid, scopeGuid, minStandingGuid, maxStandingGuid}]` |
| `fixedRewards` | `[{currency, amount, maxAmount, plusBonuses}]` |
| `locationQueries` | `[{variable, placeholder, level, queryGuid}]`, the location queries that pick the contract's places |
| `locationPrerequisites` | `[{variable, placeholder, level, locationLevelType}]`, the location kinds those places must be |

A rule's `layer` names the layer of the contract definition that set it. An offer place is
`{starmapObjectGuid, objectType, name}` as above. `title`, `contractor`, `missionType`, the
places' `name` and `offer.localityGuids` are member-only; descriptions are not delivered.

### `contract-scenarios`

| Field | Meaning |
| --- | --- |
| `className`, `recordPath` | the scenario's record in the game files |
| `tiers` | the scenario's tiers in order, each with its faction, points and blueprint pools |

A tier is `{faction, gameFactionGuid, factionBt, factionGuid, pointsAsPercent, progression,
completionType, minMultiplierThreshold, tier, minPoints, globalPointsMultiplier, badgeToAward,
blueprintPools}`, a pool `{poolBt, poolGuid}`.

### `factions`

| Field | Meaning |
| --- | --- |
| `className`, `recordName` | the faction reputation's record in the game files |
| `name` | the English display name |
| `lawful`, `npc` | whether the faction is lawful and whether it is run by the game |
| `contextGuid` | the reputation context its scopes come from |
| `hostility`, `allied` | `{sourceType, scopeGuid, standingGuid}`, from which standing on the faction is hostile or allied, or `null` |
| `allies`, `enemies` | `[{bt, guid}]`, other rows of `factions` |
| `earnedScopeGuids` | the scopes a player earns reputation in |
| `scopes` | `[{guid, className, name, scopeName, initialReputation, reputationCeiling, primary, standings}]` |
| `perkLists` | `[{guid, className, perks}]`, the faction's perk lists |
| `gameFactions` | the game factions that use this faction reputation, ordered by `guid` |

A standing is `{guid, className, recordName, name, minReputation, gated, driftReputation,
driftTimeHours}`, lowest `minReputation` first. A perk is `{scopeGuid, standingGuid, perkType,
perkName, name, rewardItemBt, rewardItemGuid}`, `rewardItemBt` a row of `items` or `null`. A
game faction is `{guid, className, name, factionType, defaultReaction, ableToArrest,
policesLawfulTrespass, policesCriminality, noLegalRights, allyGuids, enemyGuids,
friendlyFire}`, an override `{reaction, allowFriendlyFire}`. Every `name` is member-only;
descriptions are not delivered. The public variant carries the values the game files hold
unencrypted; a list whose membership is not attested is empty there.

### `ships`

| Field | Meaning |
| --- | --- |
| `className` | the type's class name in the game files |
| `name` | the English display name |
| `role`, `career` | the English role and career, e.g. `Light Freight` and `Transporter` |
| `manufacturerBt`, `manufacturerGuid` | the manufacturer, a row of `manufacturers` |
| `vehicleKind` | `SPACESHIP`, `GROUND_VEHICLE`, `EXOSUIT` or `UNKNOWN` |
| `variantOfBt`, `variantOfGuid` | the base of the type's variant group, or `null` |
| `size`, `crewSize` | the size class and the crew the type seats |
| `mass`, `hullHealth` | the mass in kilograms and the hull's health |
| `cargoScu` | the normal cargo capacity in SCU, without workbench and mining storage |
| `installedScu` | every cargo grid of the default loadout together in SCU; no cargo capacity |
| `craftingScu`, `miningScu` | the storage of workbenches and fabricators, and of mined material |
| `cargoContainerScu` | the container sizes the freight grids take |
| `itemPortTags`, `requiredItemTags` | the tags the type offers its ports and the tags it requires |
| `paints` | `[{itemBt, itemGuid}]`, the paints that fit the type, each a row of `items` |

`variantOfBt` is `null` when the Basetool holds no type of the base's GUID. A list is `null` when
it is not known. `cargoScu` is `null` when only the installed total is known: never plan with
`installedScu` in its place. `name`, `role` and `career` are member-only; the description,
insurance and fuel are not delivered.

### `loadouts`

| Field | Meaning |
| --- | --- |
| `ports` | `[{path, minSize, maxSize, types, flags, itemBt, itemGuid, slotKind}]`, the default loadout |

A row's `bt` and `guid` are those of the type's row in `ships`; a type without a default loadout
has no row. A port has the shape of an item's `defaultLoadout`: `path` joins the port names from
the type's root with `/`, the ports are ordered by `path`, `itemBt` is a row of `items`. Port
display names are not delivered, and the public variant carries no `flags` and no `slotKind`.

### `starmap`

| Field | Meaning |
| --- | --- |
| `className`, `recordPath` | the object's class name and record path in the game files |
| `name` | the English display name |
| `type` | the object type, e.g. `Planet` or `Station` |
| `parentBt`, `parentGuid` | the parent object, a row of `starmap` |
| `starSystem` | the star system folder that places the object, e.g. `stanton` |
| `positionX`, `positionY`, `positionZ` | the position in metres |
| `storageSlots`, `storageVisibleToPlayer` | the storage registration's slots and visibility |
| `storageLawful`, `storageImpoundLocation` | whether the storage is lawful and an impound |
| `storageInventoryBt`, `storageInventoryGuid` | the object whose storage this one uses |

`visibleInBasetool` says whether the Basetool's starmap shows the object. `name` is member-only;
the German name is not delivered.

Identify a starmap object by its `guid`. A `bt` names the Basetool's row, and the Basetool may
move that row to another object, for example when the game gives a station a new GUID: the `bt`
then carries the new `guid`. Read `bt` and `guid` of a row from the same version, and do not
keep a pair of them across versions. `redirects` lists the former ids of the objects storage places
stand for: replace a stored `fromBt` by its `toBt`.

### `shops`

Members only: the domain has no public variant.

| Field | Meaning |
| --- | --- |
| `key` | the shop's identity, the CryGUID chain down to the shop entity |
| `entityGuid`, `entityName` | the shop entity's CryGUID and name |
| `registryName` | the registry's shop name |
| `starSystem`, `locationName` | the star system folder and the location container |
| `kind` | the shop kind, e.g. `COMMEX`, `BAR` or `DEALERSHIP`, or `UNKNOWN` |
| `brand` | the brand folder |
| `commodityExchange` | whether the shop is a commodity exchange or terminal |
| `inventory` | the inventory file's stem, `null` while the item list is unknown |
| `starmapObjectBt`, `starmapObjectGuid` | the starmap object at the location, a row of `starmap` |
| `items` | `[{itemBt, itemGuid}]`, the items the shop's list names, each a row of `items` |

`guid` is derived from `key`. `items` is ordered by `itemGuid` and `null` while the list is
unknown. Prices are not delivered. The domain has no redirects.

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
a list (`tags`, `requiredTags`, a ship's `itemPortTags`, `requiredItemTags` and
`cargoContainerScu`, or a port's `portTags`, `requiredTags` and `flags`) points at the list and
names the entry in `index`. A port's `name`, `container`, `ordinal`, sizes and tag lists
are marked, e.g. `/ports/2/maxSize`, its `flags` only for members, its `types` not at all.

`raw` is always the raw value of the game-file export, not the row's form of it: for `grade` it is
the export's integer while the row shows the letter.

A pointer into `stats`, `defaultMounts`, `ports`, `slots`, `resourceGroups` or `cargoContainers`
is only valid for the row it arrives with, since the list order can change between versions. A
corrected value of a blueprint's recipe marks `/recipe` as a whole. A commodity row also marks
the corrections of its resource groups and its resource type, after its own; a faction row those
of its scopes, then of its standings, after its own. A ship's corrected `variantOf` marks
`/variantOfGuid`. A starmap object's corrected `system` marks `/starSystem`, a coordinate of its
`position` (index 0, 1, 2) `/positionX`, `/positionY` or `/positionZ`, a field of its `storage`
the matching `storage…` field. A shop's corrected `system` marks `/starSystem`, its `location`
`/locationName`, an entry of its `itemGuids` `/items`.
Only corrections of delivered values are marked: none for names, descriptions or loadouts, and
none while a row is retired as `P4K_DELETED`.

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
- `resolve` counts against the domain of its `kind`: `ITEM` against `items`, `BLUEPRINT` against
  `blueprints`, `MATERIAL` against `commodities` and `SHIP_TYPE` against `ships`, one transfer
  per started block of 500 references.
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

- A members-only domain such as `shops` has no public route; its path answers `404`.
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
