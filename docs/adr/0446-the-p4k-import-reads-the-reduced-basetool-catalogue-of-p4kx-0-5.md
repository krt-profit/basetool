# ADR-0446 — The P4K import reads the reduced Basetool catalogue of p4kx 0.5

- **Status:** Accepted — Amendment 1 reads the profile of p4kx 0.5.1 only; Amendment 2 removes
  the version-2 import; Amendment 3 reads p4kx 0.5.2 or later only; Amendment 5 reads p4kx 0.5.6
  or later only and raises the held limit to 512,000,000 bytes; Amendment 6 reads p4kx 0.5.7 or
  later only
- **Date:** 2026-12-13
- **Deciders:** Repository owner (@greluc) — asked for the import of the reduced catalogue of
  p4kx 0.5.0, with the version-2 import kept working; asked to remove the version-2 import once
  the reduced catalogue of p4kx 0.5.1 imports without error (Amendment 2); asked to adapt the
  import to p4kx 0.5.2 and chose to refuse the exports of older versions (Amendment 3); asked to
  move the import to the Basetool catalogue of p4kx 0.5.6 (Amendment 5);
  asked that the import can use what p4kx 0.5.7 adds (Amendment 6)
- **Related:** REQ-P4K-001 · REQ-P4K-002 · REQ-P4K-003 · REQ-P4K-006 · REQ-P4K-030 · REQ-P4K-031 ·
  REQ-P4K-040 · REQ-P4K-082 · REQ-OBS-022 · ADR-0335 · ADR-0342 · ADR-0344
  ([`p4k-catalogue.md`](../specs/p4k-catalogue.md))

## Context

p4kx 0.5.0 writes a second export for the Basetool, `p4kx catalog basetool`: an envelope
`{format: "p4kx-basetool-catalog", formatVersion: 1, catalog}` whose `catalog` (`schemaVersion` 3)
holds only the datasets the Basetool reads. It differs from the version-2 catalogue of p4kx 0.4
(ADR-0335) in shape, not in source:

- every value is a sourced cell (`state`, `value`, `containsEncryptedSource`), every reference a
  link that may dangle, every localised text an id into `texts.publicNames` or `texts.gameTexts`;
- the records the version-2 catalogue nests are split into datasets (`definitions.items`,
  `configurations.weaponActions`, `projections.shipBaseFacts`, …) joined by GUID or record index;
- the head states how p4kx read the archive (`source.archiveKey`, `source.encryptedEntriesUnread`,
  `exportHealth`) and, per dataset, which rows it selected (`completeness`);
- the item stats say where p4kx cannot give a value instead of leaving it out: a weapon whose
  ammunition the catalogue does not link, an attachable modifier whose values are authored
  elsewhere.

An export of the same LIVE Build in both formats was compared record for record. Manufacturers,
commodities, starmap objects, resource groups, blueprint categories, the crafting globals and the
item rows are equal; the reduced catalogue adds the nine ATLS exosuits, the item lists of the shops,
the ship lists of the paints, 22 store slugs, the resource types with their groups and the subtypes
of vehicle ports. It differs only where it states less: blueprints without a name carry none
instead of the key `@LOC_PLACEHOLDER`, 317 weapons whose damage version 2 states lack their
ammunition link, and 43 modifiers their salvage values. Taking such a weapon's electric-arc beam
instead, as the version-2 import does for a weapon without ammunition, would have changed 45 of
them to a beam they do not fire as their weapon (a multitool's 18 instead of its ammunition's 0.1).

## Decision

1. **The import reads both formats behind one interface.** `P4kCatalogueFormatReader` reads the
   head, the held part and the streamed loadouts; `P4kCatalogueReader` implements it for version
   2, `P4kReducedCatalogueReader` (`catalogue.internal.p4k.reduced`) for the reduced catalogue.
   `P4kCatalogueReaders` hands a file to the reduced reader when the root's first field is
   `format`, otherwise to the version-2 reader. Both build the same `P4kCatalogue`, so the
   reconcilers do not know the format. The head records the format (`P4kCatalogueFormat`) instead of
   a schema version.
2. **The gate refuses an incomplete reduced export** with the new reason `incomplete_export`:
   `exportHealth.status` other than `complete`, `source.archiveKey` other than `given`, or
   `source.encryptedEntriesUnread` other than 0. An export without the key misses the values of
   encrypted records, and a complete kind would retire them. `P4kImportIncompleteExportRejected`
   alerts on one.
3. **A reduced kind is complete only when every dataset it is built from is**, listed with the
   selection `all`, or with a restriction that still lists every row the import stores (loadouts of
   `shipAndVehicleRoots`, placements of `boundStarmapObjects`). A complete kind lets the import
   retire rows and remove values, so a partial stat dataset makes the items partial.
4. **A stat the catalogue states it cannot give is unstated** (`P4kStatGap`,
   `P4kItemStatExtractor.unstated`): the import neither writes nor removes its P4K value, and no
   other field stands in for it; the beam damage of a weapon whose ammunition is missing is not
   taken. A mining laser fires no ammunition and keeps its beam damage. The stored value stays until
   a catalogue states the value again.
5. **Exosuits are ship types of their own vehicle kind** `EXOSUIT` (V484).
6. **The held limit rises to 256,000,000 bytes.** The reduced LIVE export's held datasets span
   about 166 MB of JSON, because every value is spelled out as a cell; the reader keeps about 30 MB
   of it. The limit bounds the span the reader parses; the heap it keeps stays far below.
7. **The version-2 import stays** for as long as a version-2 catalogue can be uploaded; nothing in
   the reconcilers depends on which format was read.

## Consequences

- An admin can upload either export; a LIVE Build imports to the same rows from both, apart from
  the additions above. An APPLY of the reduced export after APPLYs of the version-2 export of its
  Build reports nothing but the exosuits it adds.
- Weapon damages of weapons without an ammunition link and the salvage values of authored modifiers
  no longer follow the catalogue until p4kx states them; the values stored from version 2 stay.
- The reduced catalogue's game texts are read and stored like those of version 2 (ADR-0344).
- Two readers are maintained until version 2 is retired; the parity test over the paired fixtures
  of one Build catches a reader that drifts.

## Amendment 1 (2026-12-13) — the import reads the profile of p4kx 0.5.1 only

p4kx 0.5.1 keeps `formatVersion` 1 and `schemaVersion` 3 and states what 0.5.0 left as a gap:

- an ammunition selection names its type and role: `noAmmunition` for a weapon that fires none
  (mining lasers, props), `declaredPrimary`, and `role` `primary` or `secondary` on the selected
  rows;
- an attachable modifier's weapon modifier is a typed `weapon` effect, inside an
  `itemPortTraversal` where the game applies it through a port; other authored effects carry their
  `sourceType`;
- the dataset `placements.locationInventories` is added.

Compared record for record with the version-2 export of the same Build, the reduced export of
0.5.1 read under these rules differs in stats only for 28 weapons whose ammunition comes through
another magazine (`otherMagazineRoute`: multitools, salvage-repair tools), down from 317 weapons and
43 modifiers.

1. **The gate requires the 0.5.1 profile.** A reduced catalogue whose `exportHealth.scope` does not
   list `placements.locationInventories` is refused as `schema_version`, as the contract marks an
   addition to a version by path; an export of 0.5.0 states too few of its gaps to keep stored
   values right.
2. **The first primary ammunition counts**, else the first one named; `noAmmunition` and
   `noAdmittedOwnContainer` are no gap.
3. **Salvage values are read from the first `weapon` effect**, inside a traversal too. An authored
   effect before it is a gap only when it may hold a weapon modifier: no `sourceType`, or
   `ItemWeaponModifiersParams` or `ItemportTraversingModifiersParams`.

## Amendment 2 (2026-12-13) — the version-2 import is removed

The reduced catalogue of p4kx 0.5.1 imports the LIVE Build without error, and an APPLY of it
after APPLYs of the version-2 export of that Build changes nothing but the exosuits it adds. The
owner decided that neither the version-2 catalogue of p4kx 0.4 nor the reduced catalogue of
0.5.0 needs to be importable any more. Decision 7 is replaced:

7. **The import reads the reduced catalogue of p4kx 0.5.1 or later only.**
   `P4kReducedCatalogueReader` is the one `P4kCatalogueFormatReader`; the version-2 reader
   `P4kCatalogueReader`, the dispatcher `P4kCatalogueReaders`, the version-2 fixtures and the
   vendored version-2 schema are removed. Any other content, a version-2 catalogue included, is
   refused by the gate as `schema_version`. The records of `catalogue.internal.p4k` are the
   import's model, bound by no JSON mapper.

The parity test over the paired fixtures gives way to the stat values each item of the trimmed
reduced LIVE export yields, recorded in `p4k/catalogue-reduced-live-stats.json`; those values
were equal to the version-2 reader's when the parity test last ran. `GameTextClassificationTest`
reads the game-text fields from the reduced fixtures: a field holds a game text when its value is
an id of `texts.gameTexts`, the table the reduced schema marks `"x-gameText": true`.

## Amendment 3 (2026-12-14) — the import reads p4kx 0.5.2 or later only

p4kx 0.5.2 keeps `formatVersion` 1 and `schemaVersion` 3 and adds no dataset; it adds values to
rows the import already reads:

- an ammunition selection of the type `otherMagazineRoute` for the reason `attachmentMagazine`, a
  weapon that ignores its own magazine and fires the one attached to it, lists its
  `defaultAttachments` with the ammunition each names, and `defaultAttachmentsComplete`;
- a `burst` combat base carries the values of a `nominalBullet` one, and a `charge` row links the
  shot it charges with its damage multiplier at full charge (ADR-0449, Amendment 1);
- every present starmap placement, shop and cargo fact states its `containsEncryptedSource`
  (ADR-0448, Amendment 6).

On the LIVE Build 13220821, 25 of the 27 weapons that fire their attached magazine name one
ammunition through their attachments, the one the version-2 export named. The grapple multitool
lists no default attachment, and one salvage-repair multitool's two attachments name different
ammunition; both keep the gap, as do a weapon with conflicting magazine alternatives and one whose
ammunition is missing.

1. **The gate requires p4kx 0.5.2 or later.** `source.toolVersion` must be a semantic version not
   older than `0.5.2` (`P4kToolVersion`; a pre-release of 0.5.2 is older); a catalogue of an older
   p4kx, or one that names no version, is refused as `schema_version`. The scope check of
   Amendment 1 stays. With no new dataset the version is the only mark of the profile, and an
   export of 0.5.1 would leave the attachment ammunition and the burst and charge values as gaps.
2. **A weapon that fires its attached magazine** takes the ammunition its default attachments agree
   on while their list is complete; a list that is incomplete or empty, or attachments that name
   different ammunition or none, keep the gap. An ammunition the selection names itself still
   wins, and the first primary one still counts first.

## Amendment 4 (2026-12-16) — a default attachment names the container it matches

p4kx 0.5.3 keeps `formatVersion` 1 and `schemaVersion` 3 and adds two fields to the selection of a
weapon that fires its attached magazine. Each default attachment states the weapon's container its
magazine matches (`declaredContainer.type`: `primary`, `secondary` with its `slotIndex`, or
`none`), and an incomplete list names each attachment p4kx could not place with its reasons
(`unplacedAttachments[].reasons`). Two of the reasons describe a default loadout the game cannot
mount either: `undeclaredPort`, a port the weapon does not declare, and `unknownEntity`, an entity
the Build does not hold. The others leave open whether the game mounts it.

On the LIVE Build 13220821 the salvage-repair multitool mounts the weapon's primary magazine on
`magazine_attach` and a canister that matches no container on `canister_attach`; the charge-drain
multitool's one attachment matches no container because the weapon declares no primary magazine,
and names the ammunition of the weapon's own container. The grapple multitool's only entry names
a port and an entity the game does not have.

3. **The attachments standing in for the primary container decide.** Where the attachments state
   `declaredContainer`, a weapon that fires its attached magazine takes the ammunition its
   `primary` attachments agree on; with none of them, the ammunition all its attachments agree on.
   An incomplete list counts as complete when every unplaced entry carries `undeclaredPort` or
   `unknownEntity`; any other reason, or an incomplete list that names no entry, keeps the gap. A
   catalogue whose attachments state no container keeps decision 2, so the gate stays at 0.5.2.
   On the LIVE Build the salvage-repair multitool now takes the ammunition of its primary
   magazine, and three weapons keep the gap: the grapple multitool, the weapon with conflicting
   magazine alternatives and the one whose ammunition is missing.

## Amendment 5 (2026-12-23) — the import reads p4kx 0.5.6 or later only

p4kx 0.5.6 keeps `formatVersion` 1 and `schemaVersion` 3 and adds what the loadouts, the trade
routes and the starmap need: `mountFlags` and `visibility` of every loadout port, the radius of a
placed planet or moon, the cargo a ship carries without its mining grids, power pools, flight
controllers, thrusters, turret access, missile payloads, signatures, projectile penetration and
falloff, heat and spin-up. Its loadouts list every root, items included.

1. **The gate requires p4kx 0.5.6 or later.** `source.toolVersion` must be a semantic version not
   older than `0.5.6`; a pre-release of 0.5.6 is older. An export of an older p4kx would leave the new
   values empty, and an APPLY of a complete kind would then remove stored ones. The scope check of
   Amendment 1 stays.
2. **The held limit rises to 512,000,000 bytes.** The held datasets of the reduced LIVE export of
   change 13468618 span about 324 MB of JSON, more than the 256,000,000 bytes of decision 6, so the gate
   would have refused every LIVE export as `too_large`. The reader keeps about 150 MB of heap of it and
   reads it with a heap of 260 MB.

## Amendment 6 (2026-12-25) — the import reads p4kx 0.5.7 or later only

p4kx 0.5.7 keeps `formatVersion` 1 and `schemaVersion` 3. It states the cargo of a ship by purpose
(`freight`, `crafting`, `mining`) and the purpose of every mounted grid, and adds the navigation
icon of every starmap object, the jurisdictions, the bombs and the timing of a weapon's sequence
steps.

1. **The gate requires p4kx 0.5.7 or later.** `source.toolVersion` must be a semantic version not
   older than `0.5.7`; a pre-release of 0.5.7 is older. An export of 0.5.6 states no freight for a
   ship with a workbench and no navigation icon, so it would leave both unknown. The scope check of
   Amendment 1 stays.
2. **A role can still be incomplete.** p4kx states a role it cannot add up as `null` with
   `complete` `false`; the import keeps the confirmed value and never derives one from the
   installed total (REQ-P4K-031).
