# Trade-route facts in the released p4kx reduced Basetool catalogue (v0.5.0 → v0.5.4)

Read on 2026-12-21 from `p4kx-org/p4kx` at the tags, from release notes, issues and PRs. Nothing
from p4kx was executed; no game Archive or export was opened. What the Basetool's P4K import reads
on `main` (b8590fc43) and the impact on the trade-route map follow at the end.

## Sources and conventions

| Label | What it is |
|---|---|
| **draft** | The study read on 2026-11-15 from the unmerged branch `codex/implement-v0.5.0` at `e6c11832` (full catalogue docs), summarised in krt-profit/basetool#3452 comment 6898499452. |
| **0.5.0** | Tag `v0.5.0` = `baaad34bcd8b6b8c07944f8b76e3a4e061c63d18`, released 2026-12-13. Baseline is the owner's re-check in krt-profit/basetool#3471 (third comment). |
| **0.5.1 … 0.5.3** | Tags `v0.5.1` (2026-12-13), `v0.5.2` (2026-12-14), `v0.5.3` (2026-12-17); individual files fetched with `gh api …/contents/<path>?ref=v0.5.X`. |
| **0.5.4** | Tag `v0.5.4` = `fc4469fa9bf08922b99ad5364ed722a6927888cf`, released 2026-12-18 (latest). |

- `@0.5.4:path#Ln` means `https://github.com/p4kx-org/p4kx/blob/fc4469fa9bf08922b99ad5364ed722a6927888cf/path#Ln`;
  `@0.5.0:path#Ln` the same at `baaad34b…`.
- The brief names `docs/basetool-catalog.md`; that file does not exist at any 0.5.x tag. The
  reduced catalogue's contract is **`docs/catalog-basetool-scope.md`**. The reduced JSON schema is
  **not checked in**: it is generated (`p4kx catalog schema --profile basetool`, or
  `p4kx_export::basetool_catalog_schema()`; @0.5.4:docs/catalog-basetool-scope.md#L35-L42). The
  field shapes below are therefore read from the producer code in
  `crates/p4kx-export/src/reduced_basetool/*.rs`, which serialises the rows.
- Envelope unchanged through 0.5.4: `format: "p4kx-basetool-catalog"`, `formatVersion: 1`,
  `catalog.schemaVersion: 3` (@0.5.4:docs/catalog-basetool-scope.md#L33-L35). Growth is additive
  within version 1: 76 scope paths / 65 completeness entries at 0.5.0, 83 / 72 at 0.5.4; the
  schema still accepts the older 76/65 and the 77/66 (with `placements.locationInventories`)
  profiles (@0.5.4:docs/catalog-basetool-scope.md#L8-L17). The v0.5.3 notes say "Update pinned
  strict validators before importing the expanded profile."
- Every reduced value is a "cell" (`value`, `state`, `containsEncryptedSource`); numbers are
  `{"type":"f32","finite":…}` etc. **No unit field travels in the JSON**; units exist only in the
  docs (`reduced_basetool/number.rs`).

## Short summary

- **Quantum drives:** the reduced row grew in **0.5.1** from `fuelRequirement`, `jumpRange` and the
  `standard` profile to also `spline`, `heat` and `boost`. Acceleration stages carry a documented
  consumer convention of **m/s²** (from player measurements in p4kx#1152; DataForge declares no
  unit) — already at the 0.5.0 tag, but new against the draft. `fuelRequirement` stays "raw", no
  fuel-per-distance formula. `disconnectRange` is not in the reduced row.
- **Starmap:** reduced rows unchanged 0.5.0 → 0.5.4. Static system-frame positions in metres, no
  orbit/rotation, QT obstruction/arrival/adoption radii, `blockTravel`, type flags
  `validQuantumTravelDestination` / `ignoreAsRoutingObstacle`, `classification`, amenities by name,
  jurisdiction/affiliation as opaque links. Still no station/city/outpost kind, no pads per place,
  no armistice zones.
- **Jumps:** `projections.jumpConnections` is still empty by contract in format v1; endpoints still
  `unavailable` on LIVE with `verifiedMissingContainerTargets` (3 occurrences, 7 endpoint rows). New:
  `largestShipSizeCode` (`TINY`…`XL`) in **0.5.1**, endpoint `gate` joins to the configuration in
  **0.5.1**, the missing container paths listed in **0.5.2**. p4kx#1154 and #1200 are closed, but
  both concluded that the Archive holds **no authored cross-system partner or direction**. The
  reduced catalogue never carries `requiredFuel` or `linkingRange`.
- **Cargo:** **0.5.1** adds `cargo.scuComplete` and per-grid `sourceType`, `dimensions`,
  `interiorDimensions`, `minPermittedItemSize`, `maxPermittedItemSize`, and makes inventory-backed
  grids (no `SCItemCargoGridParams`) count as `cargoGrid` facilities with a derived
  `miningOnly: false` — the reason LIVE had 0 typed grids and `freight` null on 572 ships at 0.5.0.
  No post-0.5.1 LIVE census of freight is published. **0.5.3** adds each cargo box's
  `inventoryOccupancyVolume` and `inventoryOccupancyDimensions` (metres).
- **Fuel tanks:** new in **0.5.3**: `configurations.resourceContainers` (fuel-tank owners only), each
  container's capacity in its authored unit, joined to ships through `loadouts[].…itemRecordIndex`;
  no per-ship total.
- **Loading and fees:** tables and field set unchanged since 0.5.0; consumer convention seconds and
  aUEC (already at the 0.5.0 tag, new against the draft); `cargoDeckLoadingTimePerSCU` time unit
  unknown.
- **Shops:** `definitions.shopInventories` lines unchanged (`id`, `buyPrice`, `sellPrice`,
  `currentInventory`, `maxInventory`), no restock/refill field. The stale "never exported" sentence
  in `docs/catalog.md` is **gone from 0.5.1 on** (p4kx#1201).
- **Added for routing-adjacent use:** `placements.locationInventories` (0.5.1, storage
  registrations per starmap object, with `lawful` / `impoundLocation` flags and explicit redirects —
  explicitly not proof of a working freight elevator) and `definitions.missionLocalities` (0.5.3).
  **Nothing dropped or renamed** among route-relevant reduced fields.

## Fact table

"—" = not in that state. "draft" refers to the full-catalogue draft unless marked.

| Fact | draft (0.5.0 branch, full catalogue) | 0.5.0 tag (reduced) | 0.5.4 (reduced) | Source |
|---|---|---|---|---|
| QD fields in the reduced row | n/a (full: flat v0.4.2 fields → `standard`/`spline`, calibration, heat, boost) | `fuelRequirement`, `jumpRange`, `standard{driveSpeed, cooldownTime, spoolUpTime, stageOneAccelRate, stageTwoAccelRate, engageSpeed, calibrationRate, min/maxCalibrationRequirement, calibrationProcess/WarningAngleLimit, calibrationDelayInSeconds}`; "Spline, heat, boost and effects are outside the selection" | same + `spline` (same 12 fields), `heat{pre/rampUp/inFlight/rampDown/postRampDown ThermalEnergyDraw}`, `boost{maxBoostSpeed, timeToMaxBoostSpeed, boostUseTime, boostRechargeTime, stopTime, minJumpDistance, ifcsHandoverDownTime, ifcsHandoverRespoolTime}` — **changed in 0.5.1** | @0.5.0:docs/catalog-basetool-scope.md#L129, #L419; @0.5.0:crates/p4kx-export/src/reduced_basetool/quantum_drives.rs#L40-L62; @0.5.4:…/quantum_drives.rs#L40-L157; @0.5.4:docs/catalog-basetool-scope.md#L218, #L671-L681; v0.5.1 notes; p4kx#1201 |
| `disconnectRange` | in full catalogue | — | — (full catalogue only) | @0.5.4:docs/catalog-quantum-drives.md#L12 vs reduced `quantum_drives.rs` |
| QD units | m/s speeds, s times, m ranges; none for accel and fuel | doc: `driveSpeed`, `engageSpeed` m/s; `cooldownTime`, `spoolUpTime`, `calibrationDelayInSeconds` s; `jumpRange` m; accel "can interpret … as m/s²" from player measurements (#1152); `fuelRequirement` "Raw fuel requirement" | unchanged (doc identical) | @0.5.4:docs/catalog-quantum-drives.md#L10-L25, #L47-L51 (same text at 0.5.0); p4kx#1152 closing comment |
| Fuel-per-distance formula | none | none: "Fuel, acceleration, travel time and efficiency calculations belong to consumers" | unchanged | @0.5.4:docs/catalog-quantum-drives.md#L44-L45 |
| Starmap datasets | `definitions.starmapObjects`, `placements.starmapPlacements` | `definitions.starmapObjects`, `definitions.starmapTypes`, `definitions.starmapAmenities`, `placements.starmapPlacements` (`boundStarmapObjects`) | unchanged (code identical 0.5.0 ↔ 0.5.4) | @0.5.4:docs/catalog-basetool-scope.md#L275-L277, #L298; `starmap_objects.rs`, `starmap_definitions.rs`, `starmap_placements.rs` (no diff) |
| Position | `[x,y,z]` m, system frame, static | `position` `[f64;3]` "in system-frame metres", plus `system`, `entityName`, `placedUnderGuid`, `objectGuid`, `objectRecordIndex` | unchanged; LIVE 13220821: 1,189 placement rows, all position markers `false` (clear) | @0.5.4:…/starmap_placements.rs#L83-L92; @0.5.4:docs/catalog-basetool-scope.md#L118-L123, #L298 |
| Orbits / rotation over time | none | none in reduced rows | none | reduced row structs above (no such fields) |
| QT radii and flags | `quantumTravelData` (5 fields), `blockTravel`, `hideInWorld`, type `validQuantumTravelDestination`, `ignoreAsRoutingObstacle` | object: `quantumTravelData{obstructionRadius, arrivalRadius, adoptionRadius}` (no unit stated), `hideInStarmap`, `hideInWorld`, `hideWhenInAdoptionRadius`, `onlyShowWhenParentSelected`, `blockTravel`, `size`; type: `name`, `classification`, `validQuantumTravelDestination`, `ignoreAsRoutingObstacle` | unchanged | @0.5.4:…/starmap_objects.rs#L96-L232; @0.5.4:…/starmap_definitions.rs#L105-L114 |
| Station / city / outpost kind | only the type name | only type `name` + `classification`; amenities by `name` only (25 on LIVE 13220821) | unchanged | @0.5.4:docs/catalog-starmap-definitions.md (table at "Installed Build", LIVE 13220821: 2,094 objects, 21 types, 25 amenities) |
| Landing pads per place | none | none | none (only `LandingPadSize` via jump config) | search of 0.5.4 docs/code |
| Jurisdiction / armistice / monitored | `jurisdiction` link + full `definitions.jurisdictions`; no zones | `jurisdiction`, `affiliation` as opaque record links; no jurisdictions table in reduced; no zones | unchanged; no armistice/green-zone dataset (only `greenZoneCheckRange` on quantum interdiction in the full catalogue) | @0.5.4:…/starmap_objects.rs#L146-L184; grep of 0.5.4 tree |
| `placements.jumpEndpoints` | endpoint occurrences with pose, gate evidence, `declaredPartner`, `targetPath`, `targetCandidates` | `instanceId`, `system`, `starmapRecordGuid/Index`, `starmapType`, `worldPosition`, `targetPath`, `targetCandidates`, `declaredPartner`; LIVE: `unavailable`, `verifiedMissingContainerTargets`, 7 rows | + `gate{marker, entities[cryGuid, operatingEntity, operatingConfigurations]}` (**0.5.1**); diagnostic + `missingContainerPaths` (**0.5.2**). LIVE 13220821: 7 endpoints, 3 systems, 3 missing paths, still `unavailable` | @0.5.4:…/jump_inventory.rs#L113-L182; @0.5.4:docs/catalog-jump-points.md#L62-L116; v0.5.2 notes |
| `projections.jumpConnections` | empty by design | empty | "Empty in format version 1"; `absent` on a complete survey, `unavailable` with the endpoint diagnostic otherwise | @0.5.4:docs/catalog-basetool-scope.md#L303, #L631-L639 |
| `largestShipSize` | full: `LandingPadSize` reference | `largestShipSize` link only | + `largestShipSizeCode` `TINY/XS/S/M/L/XL` (**0.5.1**); LIVE `jumppoint_permanent` → `XL` (id 6); 6 gate links joined to a configuration with a code | @0.5.4:…/jump_point_configuration.rs; @0.5.4:docs/catalog-jump-points.md#L73-L111 |
| `requiredFuel`, `linkingRange` | full catalogue, units unconfirmed | — not in reduced | — not in reduced (full catalogue only, units still unconfirmed) | @0.5.4:docs/catalog-jump-points.md#L3-L6; reduced row has only owner, `largestShipSize`, `largestShipSizeCode` |
| Typed cargo grids (`configurations.facilities`) | full: dimensions, flags, container interior, min/max item size | `kind`, owner, `capacity{scu,status}`, `miningOnly`, `invisible`; LIVE: 0 typed configurations | + `sourceType`, `dimensions`, `interiorDimensions`, `minPermittedItemSize`, `maxPermittedItemSize` (**0.5.1**); inventory-backed grids (`SAttachableComponentParams` `AttachDef.Type=CargoGrid` + inventory container) now count, derived `miningOnly:false` for an unrestricted open container (**0.5.1**) | @0.5.0:…/cargo_grids.rs#L157-L162; @0.5.4:…/cargo_grids.rs#L175-L195; @0.5.4:docs/catalog-ship-facilities.md#L103-L115, #L134-L138; p4kx#1197 |
| Per-ship cargo / freight (`projections.shipBaseFacts.cargo`) | full: `cargoScu` total | `scu`, `gridsWithIssue`, `unresolvedLoadout`, `mounts[{position, capacityScu}]`, `freight{scu, complete, containsEncryptedSource}`; LIVE: freight complete-and-0 on 461, null on 572 ships | + `scuComplete` (**0.5.1**); freight completeness now starts from `scuComplete` instead of `!unresolvedLoadout`; `freight.scu` null unless `complete`. No post-0.5.1 LIVE census published | @0.5.0:…/ship_cargo.rs#L119-L170; @0.5.4:…/ship_cargo.rs#L42-L181; @0.5.4:docs/catalog-basetool-scope.md#L306, #L558-L573, #L886-L892 |
| Mining-only separation | flag per grid | `miningOnly` flag; freight excludes `true` | same; only an explicit flag establishes `true`; mining pods' resource containers are not grids | p4kx#1153 (closed 2026-11-15, v0.5.0); @0.5.4:docs/catalog-ship-facilities.md#L103-L115 |
| Crates per commodity | `resourceTypes[].defaultCargoContainers` | same | same + `validateDefaultCargoBox`, thumbnails (**0.5.1**) | @0.5.4:docs/catalog-basetool-scope.md#L273, #L610-L615 |
| Cargo box size | crate bounds via `itemBounds` | — | `definitions.items` Cargo attachments: `inventoryOccupancyVolume` (authored unit) and `inventoryOccupancyDimensions` x/y/z m, e.g. 32 SCU box 2.5 × 10 × 2.5 m (**0.5.3**) | @0.5.4:docs/catalog-basetool-scope.md#L265, #L279-L289; p4kx#1223 |
| Fuel tanks | full: `resourceContainers[].capacity`, `fuelTanks`, `fuelIntakes` | — not delivered | `configurations.resourceContainers` (selection `fuelTankOwners`): owner GUID/index/ordinal, `capacity{sourceType, kind: standardCargoUnit/centiCargoUnit/microCargoUnit/base/unknownUnit, amount}`, `inclusiveResources`, `inclusiveGroups`; "No derived total" (**0.5.3**). Hydrogen vs quantum is only via the resource links | @0.5.4:docs/catalog-basetool-scope.md#L220; @0.5.4:…/resource_containers.rs#L76-L84; @0.5.4:…/cargo_measurements.rs#L14-L42; p4kx#1219 |
| `cargoLoadingGlobals` | not in draft | `autoLoadingBaseLoadingTime`, `autoLoadingBaseUnloadingTime`, `cargoDeckLoadingTimePerSCU`, `autoLoadingBoxSizeLoadingTime.byScu`, `autoLoadingBoxSizeUnloadingTime.byScu` (keys `"0.125"…"32"`, Float32) | unchanged (code identical) | @0.5.4:…/cargo_globals.rs#L81-L92; @0.5.4:docs/catalog-cargo-loading.md#L8-L33 |
| `shopCommodityGlobals` | not in draft | `autoLoadingBasePrice` (Int32), `autoLoadingBoxSizePrices.byScu` (Int32) | unchanged | @0.5.4:…/cargo_globals.rs#L113-L120 |
| Loading/fee units | none | DataForge leaves units open; consumers "may" use seconds and aUEC; `cargoDeckLoadingTimePerSCU` time unit unknown | unchanged | @0.5.4:docs/catalog-cargo-loading.md#L41-L44 (same at 0.5.0) |
| Manual loading, freight elevators, loading docks | none | none | none as data; `locationInventories` registration "does not establish a working freight elevator"; freight-elevator texts and SOC attachments only via SDK/loc | @0.5.4:docs/catalog-basetool-scope.md#L296; @0.5.4:docs/catalog-location-inventories.md#L12-L15, #L115-L173; @0.5.4:docs/catalog-sdk.md#L252-L256 |
| Shop inventory lines | `BuyPrice`, `SellPrice`, `CurrentInventory`, `MaxInventory` (`offlineDesignTime`) | `shopId`, lines `{id.alternatives, buyPrice, sellPrice, currentInventory, maxInventory}` as exact JSON tokens | unchanged (code identical); no restock/refill field | @0.5.4:…/inventory.rs#L37-L45; @0.5.4:docs/catalog-basetool-scope.md#L274 |
| "Prices and stock never exported" sentence | present (draft L2514-2515) | present (`docs/catalog.md` L2971-2972) | **removed in 0.5.1**; now: "Read authored buy and sell prices and current and maximum stock from `definitions.shopInventories`. … Live market prices, stock and demand require a separate source." | @0.5.0:docs/catalog.md#L2971-L2972; @0.5.4:docs/catalog.md#L2986-L2988; @0.5.4:docs/shops-and-terminals.md#L129-L132; p4kx#1201 |
| Offline values mirror 3.x shops (21 files, 36 commodities, no Pyro, dead IDs at Area18 TDD) | claimed by the earlier check | docs still state for LIVE 4.10.197: all 21 GUIDs of `inv_commex_tdd_area18` resolve to no Record | same doc text; the 0.5.4 LIVE 13220821 readback: 31 of 14,838 shop references and 118 inventory identifiers match no DataForge Record. File/commodity counts per inventory and Pyro coverage: **not checkable from docs** | @0.5.4:docs/catalog.md#L2978-L2986; @0.5.4:docs/catalog-basetool-scope.md#L849-L857 |
| Storage registrations | — | — | `placements.locationInventories`: owner, `locations[{location, visibleToPlayer, lawful, impoundLocation}]`, `locationRedirects[{location, inventoryLocation}]` (**0.5.1**); LIVE: 782 slots / 776 GUIDs, 8 Pyro redirects | @0.5.4:…/location_inventories.rs#L48-L71; @0.5.4:docs/catalog-starmap-definitions.md (LIVE paragraph before "Original source verification"); p4kx#1198 |
| Mission localities | — | — | `definitions.missionLocalities`: contract-referenced localities with ordered `availableLocations` → starmap objects (**0.5.3**) | @0.5.4:docs/catalog-basetool-scope.md#L267; p4kx#1220 |
| Size on LIVE | 2.8 GB starmap-filtered full export (#1151) | reduced ≈ 5.9 MB compressed / 545 MB decoded (limits 64 MB / 1 GB) | last published reduced measurement 5.92 MB / 549 MB (at `1f7afe765`) | @0.5.4:docs/catalog-basetool-scope.md#L821-L827, #L1259-L1263 |

## Issues checked

| Issue | Title | State | Milestone | Outcome for routing |
|---|---|---|---|---|
| [p4kx#1152](https://github.com/p4kx-org/p4kx/issues/1152) | cargo loading times, auto-load fees and acceleration units | closed completed 2026-11-15 | v0.5.0 | Tables `cargoLoadingGlobals` / `shopCommodityGlobals`; doc conventions s, aUEC, m/s². |
| [p4kx#1153](https://github.com/p4kx-org/p4kx/issues/1153) | cargo capacity without mining-only grids | closed completed 2026-11-15 | v0.5.0 | `facilities.capacity` + `miningOnly`/`invisible`; LIVE and PTU had zero `SCItemCargoGridParams` instances. |
| [p4kx#1154](https://github.com/p4kx-org/p4kx/issues/1154) | resolve jump connections from endpoint target evidence | closed completed 2026-11-15 | v0.5.0 | Survey of LIVE 13165946: XML and DataForge "supply no authored cross-system partner and direction"; connections stay empty. |
| [p4kx#1197](https://github.com/p4kx-org/p4kx/issues/1197) | Distinguish total cargo completeness from usable freight capacity | closed 2026-12-13 | v0.5.1 | `scuComplete`, grid dimensions and size limits, inventory-backed grids. |
| [p4kx#1198](https://github.com/p4kx-org/p4kx/issues/1198) | location inventory registrations and redirects | closed 2026-12-13 | v0.5.1 | `placements.locationInventories`. |
| [p4kx#1200](https://github.com/p4kx-org/p4kx/issues/1200) | Expose evidenced jump routes and resolved landing pad sizes | closed 2026-12-13 | v0.5.1 | Size codes and gate joins; no routes ("Missing gate targets do not imply a travel route", PR #1203). |
| [p4kx#1201](https://github.com/p4kx-org/p4kx/issues/1201) | reduced component and resource metadata | closed 2026-12-13 | v0.5.1 | QD spline/heat/boost; doc scope of shop prices/stock. |
| [p4kx#1219](https://github.com/p4kx-org/p4kx/issues/1219) | carry the capacity of fuel tanks | closed 2026-12-17 | v0.5.3 | `configurations.resourceContainers`. |
| [p4kx#1223](https://github.com/p4kx-org/p4kx/issues/1223) | occupancy volume and dimensions of cargo containers | closed 2026-12-17 | v0.5.3 | Box sizes in metres. |
| [p4kx#1220](https://github.com/p4kx-org/p4kx/issues/1220) | mission localities | closed 2026-12-17 | v0.5.3 | `definitions.missionLocalities`. |
| [p4kx#1225](https://github.com/p4kx-org/p4kx/issues/1225) | GUI: write the reduced Basetool catalog from the Export menu | closed 2026-12-18 | v0.5.4 | Only change in 0.5.4; no data change. |

Milestones v0.5.5 and v0.6.0 have no issues (queried 2026-12-21). No open p4kx issue for jump
connections, armistice zones, landing pads per place, restock or `globalshopparams` was found in
the 0.5.1–0.5.4 milestones.

## Changed or new facts against the draft

1. Acceleration stages: documented convention m/s² (p4kx#1152) — at the 0.5.0 tag already.
2. Loading/fee tables exist, with consumer conventions seconds and aUEC — at the 0.5.0 tag already.
3. QD `spline`, `heat`, `boost` in the reduced catalogue — 0.5.1. `disconnectRange` is not reduced.
4. Jump: `largestShipSizeCode` — 0.5.1; `gate` joins — 0.5.1; `missingContainerPaths` — 0.5.2;
   `requiredFuel`/`linkingRange` never in the reduced catalogue; connections empty by contract.
5. Cargo grids: `sourceType`, dimensions, interior dimensions, min/max item size, inventory-backed
   grids with derived `miningOnly:false`, `scuComplete` — 0.5.1.
6. Cargo box physical dimensions and occupancy volume — 0.5.3.
7. Fuel-tank capacity per tank (no ship total) — 0.5.3; at the 0.5.0 tag it was "not delivered".
8. Stale "never exported" sentence removed; docs now point to `definitions.shopInventories` and
   call live values "a separate source" — 0.5.1.
9. Storage registrations per starmap object (`locationInventories`) — 0.5.1; mission localities —
   0.5.3.
10. Unchanged against the 0.5.0 tag: starmap rows, QT radii, shop inventory line fields, loading
    globals, absence of armistice zones, pads per place, restock rate and orbits.

## Open points

- **Freight counts after 0.5.1.** The inventory-backed grid rule should change LIVE's "0 typed
  grids, freight null on 572 ships", but no p4kx doc, issue or PR publishes a post-0.5.1 census;
  the scope doc's LIVE readbacks (L886-L892, L945-L948) predate it. Needs a 0.5.4 export.
- **Offline shop values vs 3.x shops** (21 files, 36 commodities, no Pyro): not checkable from docs;
  needs a 0.5.4 export of `definitions.shopInventories`.
- **Units** of `fuelRequirement`, `cargoDeckLoadingTimePerSCU`'s time and fuel-tank
  `base`/`unknownUnit` capacities remain unstated by p4kx. The QT radii are settled below.

## QT radius unit (p4kx#1234)

p4kx commit [`9c22d75e`](https://github.com/p4kx-org/p4kx/commit/9c22d75e18d68083a76816d9b08cdb10c0b2cb83)
on `codex/release-0.5.5` (not on `main`, not released; p4kx#1234 still open on 2026-12-21) documents
the unit in `docs/catalog-starmap-definitions.md`, section "Quantum travel radius units":

- `obstructionRadius`, `arrivalRadius` and `adoptionRadius` are **metres by consumer convention**,
  compared directly with distances between `placements.starmapPlacements` positions of the same
  system. DataForge declares no length unit; all three are `Single` fields, and the reduced export
  keeps their original scale. The change is documentation only: exports of 0.5.4 carry the same
  values.
- Evidence on LIVE build 13468618 (1,642 of 2,134 `StarMapObject` Records have the travel data):
  Lorville lies about 1,001 km from Hurston's centre, Hurston's obstruction and arrival radii read as
  metres are about 1,009 km and 1,050 km, just beyond the surface location; each Stanton planet's
  adoption radius is about 1.10 times the distance to its farthest placed moon (an observed scale,
  not a travel rule).
- Reading rule: take `definitions.starmapObjects.rows[].quantumTravelData.value`, use a radius cell's
  `value.finite` only when the travel data and the radius are present and the number is finite, keep
  an explicit zero, and leave a missing or non-finite radius unknown.
- **Amenity names** (25 on LIVE) are only names; whether one stands for refuel, cargo or a pad is
  not settled by the docs.
- **Schema file:** the generated reduced schema was not produced here (no binary run), so field
  shapes rely on the producer source, not on the schema.

## The Basetool's P4K import on `main` (b8590fc43)

Read from `origin/main` on 2026-12-21; paths below are under
`backend/src/main/java/de/greluc/krt/profit/basetool/backend/catalogue/internal/p4k/`.

- **Version gate:** the import reads only the reduced catalogue (ADR-0446, Amendments 1–4) and
  accepts `source.toolVersion` 0.5.2 or later (`reduced/P4kToolVersion.OLDEST_READ`), so 0.5.4
  imports; ADR-0446 carries no amendment that names 0.5.4.
- **Quantum drives:** `driveSpeed` and `fuelRequirement` as stat base values (REQ-P4K-030), and as
  item facts (REQ-P4K-111, `reduced/P4kReducedItemFacts`) `jumpRange`, `cooldownTime`,
  `spoolUpTime`, `stageOneAccelRate`, `stageTwoAccelRate`, `engageSpeed` and the calibration fields
  of `standard`. `spline`, `heat` and `boost` are not read.
- **Starmap:** objects, types and placements with `position` `[x, y, z]` in system-frame metres
  (`reduced/P4kReducedStarmap`, `P4kStarmapObjectDto`). `quantumTravelData`,
  `validQuantumTravelDestination`, `ignoreAsRoutingObstacle` and `blockTravel` are not read.
- **Jump points:** `placements.jumpEndpoints`, `projections.jumpConnections` and the jump-point
  configurations (`largestShipSizeCode`) are not read.
- **Cargo:** `projections.shipBaseFacts.cargo.scu` with `scuComplete` as the ship's `cargoScu`
  (`reduced/P4kReducedShips`); this is the total, mining-only grids included. `cargo.freight` is not
  read. The container sizes a ship's grids take come from `configurations.facilities` and
  `placements.facilityInstances`; a mining-only grid takes no container (REQ-P4K-104, ADR-0459,
  `reduced/P4kReducedCargoGrids`). Crates per commodity: `defaultCargoContainers`
  (`reduced/P4kReducedResources`).
- **Fuel tanks:** capacity per tank from `configurations.resourceContainers` (REQ-P4K-100,
  `reduced/P4kReducedFuelTanks`); hydrogen and quantum fuel capacity per ship (REQ-P4K-031).
- **Loading and fees:** `configurations.cargoLoadingGlobals` and `configurations.shopCommodityGlobals`
  are not read.
- **Shops:** the item lists of the shops (inventory stem and item GUIDs); no prices or stock from
  `definitions.shopInventories`.

## Cargo completeness on production

A read-only query on the production database (2026-12-21) answers the open freight count. The import
writes a ship's `scu` from the P4K, and attests its origin in `ship_type.p4k_value_origins` under
`scu`, only when the catalogue states `cargo.scuComplete` (REQ-P4K-031, REQ-P4K-085); an attested
`scu` therefore marks a complete cargo total. The last APPLY was the LIVE 5.0.0 build
(5.0.205.33738, change 13468618) on 2026-12-19.

| Vehicle kind | With a P4K GUID | `scu` complete from the P4K | Not complete |
|---|---|---|---|
| Spaceship | 259 | 252 | 7 |
| Ground vehicle | 30 | 24 | 6 |
| Exosuit | 9 | 9 | 0 |
| Unknown kind | 5 | 0 | 5 |
| **All** | **303** | **285** | **18** |

- Of the 40 types UEX flags `is_cargo`, 39 are complete; only the MISC Hull A (64 SCU, kept) is not.
- All 7 types UEX flags `is_mining` are complete: ATLS GEO, Golem, ROC, ROC-DS and Prospector at
  0 SCU, MOLE and Hyun at 32 SCU. Mining pods are resource containers, not grids, so the ore
  capacity UEX lists (MOLE 96, Golem 32) is not in the P4K total.
- The stored value is the total, not `cargo.freight`. Whether the 32 SCU of the MOLE and the Hyun
  are freight or a mining-only grid needs `cargo.freight`, which the import does not read yet.

## Impact on the trade-route map

No decision of the map is reopened: every p4kx fact a decision rests on still holds at 0.5.4, or
moved in the direction the decision already provided for.

| Decision | p4kx fact it rests on | At 0.5.4 | Consequence |
|---|---|---|---|
| How long quantum travel and cargo loading take; Travel and loading time model | drive fields exported, acceleration without unit | fields present; acceleration documented as m/s² by convention (p4kx#1152); the import already stores the fields | holds; the drive-field import slice is done |
| Travel and loading time model | QT obstruction radii and `validQuantumTravelDestination` (0.5.0) | present; metres by consumer convention, with LIVE evidence (p4kx#1234, commit `9c22d75e`, release 0.5.5) | holds; the import must read the radii and flags by p4kx's reading rule (a missing or non-finite radius unknown, an explicit zero kept) |
| Travel and loading time model | auto-load from the game's loading record via p4kx | `cargoLoadingGlobals` and `shopCommodityGlobals`, seconds and aUEC by convention | holds; the import must read both tables. `cargoDeckLoadingTimePerSCU` has no unit, but manual loading uses the Basetool's own per-box constant |
| Travel and loading time model | static positions in metres | unchanged; imported | holds |
| Ship, quantum drive and cargo capacity of a route | mining-only grids not separable (p4kx#1153) | separated: `freight` excludes `miningOnly`, complete from `scuComplete` (0.5.1) | the decision's own switch applies: P4K freight capacity decides when complete, the UEX mining exclusion stays the fallback (owner, 2026-12-21). The import reads the total `cargo.scu` today, so it must add `cargo.freight` |
| Ship, quantum drive and cargo capacity of a route | no consumption formula, `fuelRequirement` without unit | unchanged; per-tank capacity added (0.5.3) | holds; quantum-fuel range stays out of scope |
| Jump-point avoidance and cross-system routing | `jumpConnections` empty; p4kx leads once it projects connections | empty by contract in format version 1; p4kx#1154 and #1200 closed without an authored partner | holds; UEX stays the source of the system graph |
| Jump-point avoidance and cross-system routing | `largestShipSize` per jump point | `largestShipSizeCode` (0.5.1), every LIVE gate `XL`; endpoints still `unavailable` | holds; with every gate `XL` it closes nothing today |
| Trade data basis: UEX prices, freshness and availability | offline shop values only, no restock rate | unchanged; the stale "never exported" sentence is gone (0.5.1) | holds; the restock map's verdict stands |
| Route request: parameters, filters and objective | location kind, armistice and loading modes from UEX | p4kx still has no station/city/outpost kind, no armistice zones, no cargo handling at places; `locationInventories` is no proof of a freight elevator | holds |

Import work for the implementation epic: read `quantumTravelData` with the routing flags, the two
loading tables, and `cargo.freight`.
