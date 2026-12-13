# ADR-0370 — The Lager books every item of a stocked type beside the blueprint outputs

- **Status:** Accepted — the Materialbörse consequence is resolved by ADR-0372; access chips join
  the groups by Amendment 1 below; turrets a shop sells join by Amendment 2; turrets an offered ship
  type mounts on an editable port join by Amendment 3
- **Date:** 2026-11-11
- **Deciders:** @greluc
- **Related:** amends the catalog predicate of ADR-0101 · ADR-0087, ADR-0108 (Materialbörse item
  identity) · spec `docs/specs/inventory-items.md` (REQ-INV-029), `docs/specs/supply.md`
  (REQ-SUP-003), `docs/specs/frontend-ajax-mutations.md` (REQ-FE-016)

## Context

ADR-0101 made game items Lager stock and limited the item picker to the output of at least one
active blueprint: the feature was built for what job orders produce, and bought or looted items
were left for later. Members also keep weapons, armour, components, ordnance and loot nobody can
craft. The Scourge Railgun, the Animus Missile Launcher and the Boomtube Rocket Launcher are
catalogue items without a blueprint, so a member could not book them by hand.

The rule had already stopped describing the Lager. A production read on 2026-11-11 found 27 of
103 item rows on items without a blueprint — missiles, mining gadgets and modules, ship guns, a
helmet, a storage container and loot such as artifacts, medals and ingots — because the exchange
API books any listed catalogue item. Of 14,638 listed catalogue items, 1,613 had an active
blueprint.

The catalogue cannot simply be offered whole. Its item types include a ship's fixed parts (seats,
doors, displays, tanks, thrusters, countermeasure launchers, turrets), cargo, clothing, paints,
decoration and consumables, and about 1,400 rows carry no type at all: UEX duplicates of typed
rows, armour sets that are no single item, and stray game-file records.

## Decision

The Lager item picker offers every listed item that a listed active blueprint produces, **and**
every listed item whose P4K type (`GameItem#wikiType`, the SC Wiki filling a gap) belongs to a
`StockableItemGroup`: FPS weapons without grenades and flares, weapon attachments without
magazines and launcher ammunition, armour, jetpacks, every `ShipComponentType` except the turret
plus ground-vehicle missile launchers, mining and salvage modules, storage containers, and loot
(`Misc`) without mineable gems and food.

- The scope is an **allow-list of types** with sub-types left out per group. A type the game adds
  later stays out until a group names it, so the picker cannot fill up with new internal records.
- **Blueprint outputs stay bookable** whatever their type, so a magazine a job order produces can
  still be booked by hand.
- **Rows without a type** are bookable only as blueprint outputs.
- The ship groups reuse `ShipComponentType`, the taxonomy behind the component chips of
  REQ-INV-061, so what the Lager labels as a component is what it books.
- The item-order picker stays on blueprint outputs with a resolved ingredient. The write paths do
  not re-check the picker's rule, as before.
- One query, `GameItemRepository.findStockable`, takes the groups' types and the excluded
  `type:subType` keys as parameters, so `StockableItemGroup` is the rule's only source.
- The supply need, pledge and recorded-donation forms use the same picker through the
  server-searched `remote-game-items` combobox. Their preloaded list of the first 500 items had
  already cut off part of the 1,613 craftable items.

## Consequences

- Members can book their bought and looted gear, and the web picker matches what the exchange
  clients already book.
- The picker grows from about 1,600 to about 4,500 items. It searches by name on the server, so the
  size costs no page weight, but same-name rows become visible (for example eleven "Pyro RYT
  Multi-Tool" rows). A catalogue-level answer to those duplicates is follow-up work.
- A stock-backed Materialbörse offer keys on a blueprint product (ADR-0087, ADR-0108). A Lager row
  of an item without a blueprint has no product, and its release is refused with `400`, as it was
  for the rows the exchange booked. Giving the Börse an identity for such items is a separate
  decision.
- Clothing, paints, decoration and turrets stay out by owner decision (turrets a shop sells join by
  Amendment 2, turrets on an editable port by Amendment 3). Adding a group is a change to
  `StockableItemGroup` and to REQ-INV-029.

## Alternatives considered

- **Every listed catalogue item.** Rejected: about 10,000 further rows — a ship's fixed parts,
  cargo records, consumables, cosmetics and untyped rows — would bury the items members store.
- **A deny-list of consumable types.** Rejected: every new internal record type the game ships
  would appear in the picker until someone listed it.
- **Obtainability from shop, price and loot data.** Rejected: the shop and UEX price links cover a
  fraction of the items (26 of 415 FPS weapons), the catalogue stores no loot flag, and event,
  reward and pledge items would drop out.
- **Rows without a type by their UEX-derived kind.** Rejected: they are mostly duplicates of typed
  rows or bundles, so a member would book the same item under two catalogue rows.

## Amendment 1 (2026-11-12) — access chips join the groups

The DCHS-01 to DCHS-07 Comp-Boards that open the Executive Hangar are catalogue items of the type
`RemovableChip` (sub-type `SystemAccess`), which no group named, so the Lager could not book them.
A production read on 2026-11-12 found 41 listed `RemovableChip` items, none with a blueprint: the
seven Comp-Boards, a server blade and an alignment blade, two passcode disks, four data drives, 25
keycards, access cards and inverter codes, and one mission datachip (sub-type `Utility`).
Comp-Boards and keycards share the type and the sub-type, so no type rule tells them apart.

The owner decided that the Lager books the whole type: the group `ACCESS_CHIPS` names
`RemovableChip` and leaves no sub-type out. Keycards no longer count as consumables, and the
Materialbörse offers them too, because it offers what the Lager books (ADR-0372).

- **Rejected: keeping only the boards by class name** (`Carryable_1H_SQ_…`). It would be a second
  rule beside the type allow-list, and it breaks when the game renames its internal classes.

## Amendment 2 (2026-12-02) — turrets a shop sells join the groups ("Shop jetzt, Ports später")

A VerseKit report showed turrets such as the VariPuck S2 Gimbal Mount and the PPB-116 "Pepperbox"
in players' local inventories. The exchange already books every item it resolves, so such turrets
reach the Lager that way, while the web picker left out every `Turret` and `UtilityTurret`.

The game files carry no field that says a turret can be removed and stored. LIVE 4.10.201 holds
276 `Turret` / `UtilityTurret` records. They show only whether a port in a vehicle's default
loadout is editable: 178 records sit only on fixed ports, 23 only on editable ports, 5 on both (the
VariPuck S1 to S5) and 68 in no default loadout. Only the VariPuck S2 to S6 are on a shop's item
list.

The owner decided on a staged rule:

- **Slice 1 (now): turrets a shop sells.** The group `SHOP_SOLD_TURRETS` names `Turret` and
  `UtilityTurret` with the admission `SHOP_LISTING`: the Lager books such an item only while the
  known item list of a listed shop names it (REQ-P4K-044, the shops the item page shows as
  "available at"). Every other turret stays bookable only as a blueprint output. The other groups
  keep the admission `TYPE`, the type and sub-type alone.
- **Slice 2 (later): turrets with an editable port** in a vehicle's default loadout, once p4kx
  exports a per-item aggregation of the port flags. Not built yet; it needs its own amendment.

Consequences:

- `GameItemRepository.STOCKED_ITEM` is the one predicate of the groups. The picker, the
  Materialbörse read and the single-item check `StockItemCatalogue#isStockedByGroup` (named
  `isStockedByType` before) all run it, so the Börse offers the same turrets (ADR-0372). The shop
  test is an `EXISTS`, so a turret several shops sell stays one row of a page and of its count.
- A turret a shop stops selling leaves the picker after the next P4K APPLY; Lager rows that already
  hold it stay.

Alternatives considered:

- **UEX terminal prices as the shop source.** Rejected: the UEX item-price sync is off in
  production (`krt.uex.item-price-sync-enabled`, no UI reads the prices), its rows are crowd-sourced
  and keep nulled prices for pairs UEX dropped, and it joins by UEX item id, which twin rows make
  ambiguous (REQ-DATA-044). The P4K shop lists come from the same game build as the catalogue.
- **Every turret.** Rejected: most turrets are fixed parts of a ship, such as the Idris's remote
  camera turrets.
- **Turrets by class name.** Rejected: a class name does not mark a turret as removable; the
  VariPuck S1 (`Mount_Gimbal_S1`) follows the pattern of the S2 to S6, yet no shop sells it.

## Amendment 3 (2026-12-13) — turrets on an editable port join the groups (slice 2)

p4kx 0.5.1 exports the port flags Amendment 2 waited for: `items[].defaultMountEditability` counts
an item's mounts in the default loadouts of every surveyed vehicle by flag state, in total and per
vehicle (`byVehicle[]`, keyed by the vehicle's GUID). The reduced LIVE export of 4.10.201 lists 337
`Turret` / `UtilityTurret` records; 29 have at least one editable mount, 28 of them on a vehicle of
playability `player`.

The owner decided:

- **Rule.** The Lager books a `Turret` or `UtilityTurret` while a listed shop sells it (slice 1,
  unchanged) **or** while at least one vehicle row counts an editable mount and its GUID is the P4K
  GUID of an **offered ship type**: listed by the P4K, neither hidden nor retired, no concept ship
  (REQ-P4K-080, `OfferedShipTypeJpql.OFFERED_SHIP`). A mount on any other vehicle, a fixed mount
  and a turret in no default loadout keep the turret out.
- **State mapping, fail-closed.** Only the `editable` count admits. `uneditable` is stored as the
  fixed mounts. `presentUnmarked`, `absentFlags`, `nullFlags`, `conflicting` and `unreadableFlags`
  prove no editable port and are not stored; `swapOnly` is an independent condition and changes
  nothing. A cell that holds no value clears the item's evidence.
- **The rule stays as written for the point-defence turrets.** The M2C "Swarm" and the MRX
  "Torrent" sit on editable ports of player ships and become bookable; no exception list.
- **Monitoring stays minimal.** A count field p4kx 0.5.1 does not define that counts a mount is an
  `UNKNOWN_VALUE` row of the change report on the item (field `defaultMountEditability`); no new
  gauge or alert.

Consequences:

- The import stores the evidence in `game_item_default_mount`, one row per item and vehicle GUID
  with its editable and fixed mounts (REQ-P4K-084). It writes only while the counts cover every
  vehicle loadout (`loadouts` complete, the selection `shipAndVehicleRoots`). An APPLY replaces the
  rows of each listed item whose mounts changed, and a complete item kind drops the rows of items it
  no longer lists. A version-2 catalogue, a partial survey and a preview keep the stored rows. An
  item merge moves the rows onto the survivor.
- The vehicle scope is evaluated when the predicate runs, not at import, so a ship type an admin
  hides or marks as a concept ship stops admitting its turrets at once.
- `GameItemRepository.STOCKED_ITEM` stays the one predicate: the editable-mount test is a second
  `EXISTS` beside the shop test, so a turret several shops sell and several ships carry stays one
  row of a page and of its count, read in two statements per page.
- The group `SHOP_SOLD_TURRETS` is renamed `OBTAINABLE_TURRETS` and its admission `SHOP_LISTING`
  `SHOP_OR_EDITABLE_MOUNT`.
- On the LIVE export the rule adds the VariPuck S1 to S5 gimbal mounts, the Hornet nose and ball
  turrets, the Reliant variant mounts, the Starfarer's and Starlancer's PC2 dual mounts, the
  Scorpius remote turret, a mining gimbal and the two point-defence turrets. The
  Idris's remote camera turrets (fixed only), the PPB-116 "Pepperbox" (in no default loadout) and
  the Buccaneer's spinal mount (editable only on vehicles that are no player ship) stay out.

Alternatives considered:

- **Every vehicle the survey covers.** Rejected: AI, mission and special vehicles carry turrets no
  member can take off a ship they own.
- **`presentUnmarked` as editable.** Rejected: an unmarked flag field proves nothing, and the rule
  is fail-closed.
- **Admitting at import.** Rejected: the stored flag would go stale when an admin hides a ship type
  or marks it as a concept ship.
