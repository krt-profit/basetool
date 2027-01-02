> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-20.
> **Owner area:** P4K · **Related ADRs:** ADR-0335, ADR-0336, ADR-0337, ADR-0338, ADR-0339,
> ADR-0340, ADR-0341, ADR-0342, ADR-0343, ADR-0344, ADR-0345, ADR-0346, ADR-0347, ADR-0373,
> ADR-0404, ADR-0420, ADR-0446, ADR-0454

# P4K catalogue import

## Context & goal

The P4K catalogue is the JSON export p4kx writes from the game archive (`Data.p4k`). This spec
governs how the Basetool imports it and which source leads which attribute: the catalogue leads
everything the game archive holds (identity by DataForge GUID, class names, names, type, size,
grade, class, mass, crew, recipes, categories, the starmap, loadouts, paints, shops); UEX stays
leading for what the archive does not hold (prices, stock, terminals, refinery yields, store URLs);
the SC Wiki fills gaps and cross-checks, and disagreements are reported, never overwritten in
silence (REQ-DATA-015's `external_sync_report`).

The catalogue's shape is its contract, read and not restated here. The import reads one format
(ADR-0446): the reduced Basetool catalogue p4kx 0.5.7 and later write with `p4kx catalog
basetool`, an envelope `{format: "p4kx-basetool-catalog", formatVersion: 1, catalog}` whose
`catalog` is `schemaVersion` 3 and holds only the datasets the Basetool reads. Field names below
name the import's model; REQ-P4K-082 says which datasets of the reduced catalogue fill it.

The decisions come from the wayfinder map #2884 and its tickets (#2885–#2897, #2901, #2902,
#2927, #3027–#3029).

> [!note] Implemented
> Every requirement of this spec is implemented: REQ-P4K-001…016 and REQ-P4K-045 (#3031, #3033),
> REQ-P4K-017…019 (#3035), REQ-P4K-020…023 (#3036), REQ-P4K-024…026 (#3037), REQ-P4K-027 and
> REQ-P4K-028 (#3038), REQ-P4K-029 (#3039), REQ-P4K-030 (#3040), REQ-P4K-031 and REQ-P4K-032
> (#3042), REQ-P4K-033 (#3041), REQ-P4K-034…038 (#3044), REQ-P4K-039 (#3043), REQ-P4K-040 and
> REQ-P4K-041 (#3045), REQ-P4K-042…044 (#3046), REQ-P4K-046 (#3032), REQ-P4K-047 (#3034) and
> REQ-P4K-048 (ADR-0373), REQ-P4K-091…095 (#3092, ADR-0454) and REQ-P4K-096…099 (#3108,
> ADR-0456). The
> import is `P4kImportService`, which hands the kinds to `P4kReconcilers` in dependency order, with one reconciler per kind (`P4kManufacturerReconciler`,
> `P4kItemReconciler`, `P4kShipReconciler`, `P4kResourceGroupReconciler`, `P4kCommodityReconciler`,
> `P4kBlueprintCategoryReconciler`, `P4kBlueprintReconciler`) sharing `P4kRowMatcher`, then
> `P4kPaintReconciler` and `P4kLoadoutReconciler`, which link to the rows the base kinds matched,
> the starmap tree and its UEX links (`P4kStarmapReconciler`, `P4kStarmapLinker`), and the shops
> and their UEX terminal links (`P4kShopReconciler`, `P4kShopLinker`); the import's model of the
> catalogue is `catalogue.internal.p4k`, and the reader of the reduced catalogue
> `catalogue.internal.p4k.reduced`.

Related requirements in other specs: the monitoring of the import (REQ-OBS-022 and REQ-OBS-023 in [`observability.md`](observability.md)), the catalogue audit domain (REQ-AUDIT-001 in
[`audit.md`](audit.md)), the exchange guard for game texts and media (REQ-XCH-050 in
[`external-exchange.md`](external-exchange.md)), the `SHIP_TYPE` reference resolution (REQ-XCH-012)
and the personal-blueprint name matching (REQ-INV-006, REQ-INV-019 in
[`blueprint-import-name-matching.md`](blueprint-import-name-matching.md)). The tombstone census of
the page-walking syncs stays REQ-DATA-014; the P4K sweep has its own rule here (REQ-P4K-011).

## Upload and import runs

### REQ-P4K-001 — the upload gate accepts only a complete LIVE reduced catalogue of p4kx 0.5.7 or later that names its Build

The upload endpoint reads only the head of the file with a streaming parser and answers `400`
problem+json, creating no job and storing no payload, when the head is no reduced Basetool
catalogue (`format` `p4kx-basetool-catalog` and `formatVersion` `1` ahead of `catalog`, whose
`schemaVersion` is `3`, then its `source` and `exportHealth`), when `source.channel` is not
`LIVE`, or when `source.build` is `null`. The catalogue is read only when p4kx 0.5.7 or later
wrote it: `source.toolVersion` is a semantic version not older than `0.5.7`, a pre-release of
0.5.7 counting as older, and `exportHealth.scope` lists the dataset
`placements.locationInventories`, which marks the reduced profile. A reduced catalogue of an
older p4kx, or one that names no version, is refused as `schema_version`, and so is every other format, the version-2 catalogue of p4kx 0.4 included. A
catalogue is also refused when p4kx did not read the whole archive: `exportHealth.status` is not
`complete`, `source.archiveKey` is not `given`, or `source.encryptedEntriesUnread` is not 0. It is refused as
`unstorable_text` when a text anywhere in it holds the character `\u0000`, which PostgreSQL stores
in no text, so that no import fails on it half-way. The Channel rule is hard-wired in every profile: no property, no allow-list; tests use LIVE fixtures. A
catalogue of `PTU`, `EPTU`, `TECH-PREVIEW` or `HOTFIX` is never read in any form, not even as a
preview. Each refusal is logged and counted in `basetool_p4k_import_rejected_total{reason}`
(`schema_version`, `channel`, `build_missing`, `incomplete_export`, `unstorable_text`; see
REQ-OBS-022 and REQ-OBS-023).

**Acceptance**

- [x] A version-2 catalogue of p4kx 0.4, the old flat format and content that is no JSON are a
  `400` `schema_version`; no `p4k_import_job` row exists.
- [x] A `PTU` catalogue is a `400` under the `dev`, `test` and `prod` profiles alike.
- [x] A LIVE catalogue whose `source.build` is `null` is a `400`.
- [x] Each refusal increments the counter with its reason and logs one line.
- [x] A reduced catalogue of `formatVersion` 0 or 2, of another `format` or with
  `catalog.schemaVersion` 2 or 4 is a `400` `schema_version`.
- [x] A reduced catalogue whose `exportHealth.scope` does not list `placements.locationInventories`,
  or that has no scope, is a `400` `schema_version`.
- [x] A reduced catalogue whose `source.toolVersion` is `0.5.6`, a pre-release of `0.5.7`, no
  semantic version or absent is a `400` `schema_version`; one of `0.5.7`, `0.5.8`, `0.6.0` or `1.0.0` is
  accepted.
- [x] A reduced catalogue read without the archive key, with encrypted entries unread or with an
  export health other than `complete` is a `400` `incomplete_export`.
- [x] A catalogue with the character `\u0000` in a text is a `400` `unstorable_text`; one whose text
  only spells the six characters of the escape is accepted.

The refusal is the problem code `P4K_UPLOAD_REJECTED` with the extension property `reason`. A
head that cannot be read (not JSON, a broken compressed stream) counts as `schema_version`, and
a `changeNumber` that is no decimal integer as `build_missing`.

**Enforced by:** `P4kUploadGateTest`, `P4kReducedCatalogueReaderTest`, `P4kToolVersionTest`,
`P4kImportControllerMvcTest` · **Code:** `P4kUploadGate`, `P4kReducedCatalogueReader`,
`P4kToolVersion`,
`P4kRejections`, `P4kUploadRejectedException` · **ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md), [ADR-0446](../adr/0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md) ·
**Issues:** #2885

### REQ-P4K-002 — the upload accepts plain, gzip and zstd JSON within its size limits

The upload accepts `.json`, `.json.gz` and `.json.zst`, recognised by their magic bytes, not by the
file name. The 64 MB limit applies to the uploaded (compressed) file; the decompressed content is
capped at 1 GB, an `@ConfigurationProperties` default that also guards against decompression bombs.
The parser reads the decompressed stream without holding it in memory, and the payload is stored
compressed. zstd is decoded in the backend by zstd-jni, whose jar bundles the native library for
every image platform (`linux/amd64`, `linux/arm64`, glibc and musl), with a window of at most
2^27 = 128 MiB, the window p4kx writes (`--long=27`); a larger window is unreadable and refused as
`schema_version`. A file above either limit is refused by the gate with reason `too_large`. In practice a
LIVE catalogue arrives as `.json.zst` (p4kx writes level 19 with long-distance matching): the
reduced LIVE export of p4kx 0.5.6 is 767 MB as JSON and 7.2 MB as `.json.zst`.

The upload limit is the contract's `UPLOAD_LIMIT`, 64,000,000 bytes (`P4kUploadGate`), and the
multipart `max-file-size` of the frontend and the backend is the same 64,000,000 bytes, so a larger
file is refused by the frontend as `413` and the admin page names the limit in its toast; the
decompressed limit is `krt.p4k-import.decompressed-limit-bytes` (`P4kImportProperties`,
1,000,000,000 bytes). A third limit bounds what the import holds in memory: the datasets the
reader holds (everything but the streamed loadouts and the skipped datasets) may span at most
`krt.p4k-import.held-limit-bytes` of catalogue JSON (`P4kImportProperties`, 512,000,000 bytes).
The reader counts them after every row, so a preview or APPLY never holds more than that plus one
row. The reduced LIVE export of p4kx 0.5.6 (change 13468618, 767 MB decompressed) spells every
value out as a sourced cell: its held datasets span about 324 MB of JSON, of which the reader
keeps only the fields it maps, about 150 MB of heap; its loadouts stream and do not count. Of
`projections.contracts` (45.6 MB) and `projections.missionTitles` (8.0 MB) the reader reads and
counts only the fields its parts keep (REQ-P4K-089). Its head fields `source`, `exportHealth`
and each `completeness` row are bound to the fields the gate and the completeness read; everything
else in them is skipped unread, and only the rows of datasets a kind is built from are kept.
A fourth limit bounds one loadout of the reduced catalogue: an APPLY builds each streamed loadout
row whole, so every row of `catalog.loadouts` may span at most
`krt.p4k-import.loadout-row-limit-bytes` of catalogue JSON (`P4kImportProperties`, 16,000,000
bytes). On the reduced LIVE export of change 13468618 by p4kx 0.5.6 the largest loadout row is
2,198,144 bytes, the median 6,600; the limit leaves about seven times the largest. A row counts
from its first byte up to the token after it (`P4kStreamedRowLimit`), so a string row counts in
full although it is skipped unread.
The gate drains the decompressed stream once to enforce the decompressed limit and, in the same
pass and without binding a record, the held limit and the loadout row limit; a file over any of
them is refused as `too_large`.
The text scan in that pass checks escapes across buffer boundaries. It skips runs of ordinary
bytes when no escape is pending and distinguishes an escaped backslash from a zero character.
A plain upload is stored gzipped, a compressed one as it came. zstd-jni extracts its library to
`java.io.tmpdir` on first use; the backend's `/tmp` is the container runtime's tmpfs, writable
and without `noexec`. A host that mounts it `noexec` sets `-DZstdTempFolder=<exec-allowed dir>`.

**Acceptance**

- [x] The same catalogue as `.json`, `.json.gz` and `.json.zst`, each under a wrong extension,
  imports to the same result.
- [x] A compressed file above 64 MB, and one whose decompressed content passes 1 GB, is refused with
  `too_large` before the content is read to the end.
- [x] A LIVE-sized `.json.zst` fixture imports with a heap bound well below its decompressed size.
- [x] A file whose held kinds pass the held limit is refused with `too_large` by the gate, and the
  reader stops before the end of the content; kinds the import skips do not count.
- [x] A field the head does not read, inside the reduced catalogue's `source`, `exportHealth` or a
  `completeness` row, is skipped without being held.
- [x] A catalogue with one loadout row above the loadout row limit, an object or a string, is
  refused with `too_large` by the gate, before any job exists; rows below the limit pass
  whatever their total, and a row as large as the largest of the LIVE export passes the default.

**Enforced by:** `P4kCatalogueStreamTest`, `P4kUploadGateTest`, `P4kReducedCatalogueReaderTest`,
`P4kImportPropertiesTest` · **Code:** `P4kCompression`, `P4kReducedCatalogueReader`,
`P4kStreamedRowLimit`, `P4kUploadGate`, `P4kImportProperties` · **ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md) ·
**Issues:** #2887, #4009

### REQ-P4K-003 — the import reads the contract's additive rules and nothing of the old formats

- **Unknown kinds and fields are ignored**, as the contract's additive rule allows. This speaks of
  whole record kinds and of additional fields, never of a part of a list that is read whole: an
  entry of a kind the import does not know is a part it cannot read.
- **An unknown value of a closed value set reads as `null`** (a new `playability`, `itemClass`,
  `vehicleKind`, shop `kind`, …). For an item or a ship that means the review list (REQ-P4K-009),
  never seeding. The change report counts the unknown values per field. A word nobody knows is a
  value nobody knows, not a value that is missing: it hides, removes and settles nothing. A stored
  item, ship or commodity of an unknown `playability` is led like any other and never put aside as
  `SEEDED_NOT_CREATABLE`; a facility of an unknown `kind` may be a cargo grid; a loadout of an unknown
  `entityKind` names no owner; a link of an unknown `status` or `kind` is unreadable. Where a word tells
  how to read the rest — the model of a combat base, the kind of an action node, an effect, a delta or
  a damage, a resource, a unit, a magazine, an explosive or a mount's configuration — an unknown one is
  a part the import cannot read, and what it would tell stays as it is stored.
- **The reduced catalogue reads like its contract says:** a sourced cell whose `state` is not
  `present` reads as `null`, a link whose `status` is `dangling` as no link, a text id as the
  text `texts.publicNames` or `texts.gameTexts` holds for it, and a dataset the import does not
  map is skipped unread.
- **A cell nobody can read is no missing value.** `absent` and `null` say that the source states
  none; `unreadable`, `unsupported` and `invalid` say that it states one the catalogue cannot give.
  In every kind such a cell keeps the stored value and is one `UNKNOWN_VALUE` row with the new value
  `unreadable`, in a preview and for a new row too. A text id the text tables do not hold is such a
  cell. A field its row lacks says nothing: the stored value stays, unreported, except the default
  mounts of an item, which are then reported as unreadable. **A value the import stores or shows and
  that has the wrong form is reported, whatever kind it is.** Unreported stay only what is stored
  nowhere — the `recordPath` of any record but a starmap object, the containers of a shop and the
  `entityName` of a starmap object, which only help to match — and a `null` entry in a list of links.
  The name of a blueprint, its presentation's `ingredients` and the name and groups of a resource type
  are reported although no column of their row holds them, because the materials follow from them.
  An unreadable text that no record names has no record to be reported with. A text whose parts are not all readable gives none of them. A title,
  description, mission type or contractor of a contract stated as absent keeps the stored text too,
  unreported, since an absent text has no wrong form. A record whose name the catalogue cannot give is
  not created where a row needs one, a ship, an item or a manufacturer, and the report names the
  field; a commodity or a resource group is created under its class name. A record link whose text is
  no GUID is an unreadable cell as well, and a ship whose base record is such a link is taken neither for a base
  nor for a variant of its own. A loadout is read whole or not at all: one port with a value nobody can
  read, be it its item, its sizes, types, flags, tags or its own ports, leaves its owner's stored tree
  as it is, and the report names the first such field once. A facility that does not tell its kind may be
  the cargo grid of its owner and keeps the stored one. A port that lacks a field does the same;
  only `mountFlags` and `visibility` may be missing (REQ-P4K-040). The fuel capacities worked out from
  such a loadout stay as well. The one stored value that does not stay is the name of an object's
  jurisdiction once the object has another (REQ-P4K-034).
- **The RSI store data follow the same rule.** A slug, a store name or a production status nobody can
  read keeps the stored one and is reported, an `rsiId` is a whole number above zero, and an entry
  without one binds no ship and creates none. A store slug whose `retired` cannot be read counts as
  retired. The report names the unreadable keys and the unreadable fields of the snapshot; a snapshot
  that is no object counts as a missing dataset.
- **A value its column cannot hold** is one the import cannot read, as the cargo of a ship beyond seven
  digits before the point or a shop's star system longer than 64 characters. The column's mapping
  tells the limit (`P4kColumnLimits`), and a test compares every mapped text length of the catalogue
  with the schema. The rule holds for a stored row, for a row the run would create and for every
  entry of a list. A new row whose name or class name is too long is not created and is unmatched; an
  optional text that is too long is left out of the new row; both are reported. A list with an entry
  its table cannot hold stays as it is stored and is reported. A text with the character U+0000, which
  PostgreSQL stores in no column, is unread everywhere. A number is read without losing a digit: a
  fraction or a number out of range is unread where a whole number is expected, and so is `NaN`. One
  such cell never ends the run.
- **A list is read whole or not at all.** One entry that cannot be read makes its list unreadable, so
  the stored list stays complete instead of losing an entry; a list the source leaves out empties
  the stored one. A correction is laid before the list is judged, so it replaces an entry, or a field
  of one, that nobody can read (REQ-P4K-092); while another entry of the list is unread, the list stays
  and the correction opens `CORRECTION_TARGET_MISSING`. The ships of a paint are such a list, in which an entry without a GUID cannot be
  read. A text id the text tables do not hold, a GUID that is none, a value of another type and an
  entry that is no object make an entry unreadable too. An entry that only lacks a field leaves the
  stored list as it is, unreported.
- **A playability nobody can read hides nothing.** The import reports it and does not hide the item
  (REQ-P4K-056): only a playability it knows tells that no player gets it. An item only a shop sells or
  a blueprint produces stays visible too while that shop's `itemGuids` or that blueprint's
  `producedItemGuid` cannot be read or its row lacks it: what is stored of the shop or the blueprint
  then tells that somebody gets the item, the other shops and blueprints tell as usual. Where nothing
  is stored yet, as on a first import, the unread list tells of no item. It is reported all the same,
  and an item it might have named is only counted as unmatched: the import does not guess, creates
  nothing for it and hides nothing, since there is no row to hide. The next run that can read the list
  opens the item's case.
- **What nobody can read joins no commodity to nothing.** While the ingredients of a blueprint, the
  `subtypeGuid` or the `refinedSubtypeGuid` of a commodity or the name of a resource type cannot be
  read, no seeded commodity is retired or deleted (REQ-P4K-076), no case that rests on a missing or a
  single reference is opened or settled (REQ-P4K-026) and no material is hidden as unknown to the game
  (REQ-P4K-075). A matched material stands in for the subtype its record does not tell. The report
  names each of these values.
- **A stat value of another form is unread.** An item's stats, facts and fire modes come from rows whose
  fields each have one form: a number, a whole number, a text, a flag, a list, an object or a link
  (`P4kReducedStatForms`). A value of another form, a plain `null` in place of a list's entry and a
  linked ammunition, resistance macro or node of a weapon's action the catalogue does not list leave
  every value of that source as it is stored, and the report names the field. A typed number that says it is not finite states no
  value, and an entry whose cell states none is an empty place, as the free slot of a multi-tool. A
  row that lacks one of the fields the import reads leaves its source as it is stored too, unreported.
- **Not covered** are two cases p4kx rules out: a field missing altogether inside a nested value, which
  can read as a value the source leaves out, and a link to a manufacturer or a commodity whose own GUID
  cannot be read, which reads as a link to no record. Only a field missing from a row itself, or from an
  entry of a list, a loadout or a recipe that is read whole, keeps the stored value. The head of the
  catalogue (`source`, `exportHealth`, `completeness`) is not covered either: the gate refuses a file
  whose head it cannot use. A correction finds no single entry to replace in an unreadable tag list of
  a vehicle, position or amenity list of a starmap object or list of cargo box values, nor a perk whose
  own object cannot be read: it opens `CORRECTION_TARGET_MISSING`, and the stored value stays.
- **A recipe is read whole or not at all.** A value of the tier's costs that cannot be read or used, as
  a number that is not finite, a fraction of a unit or a number out of range, a cost the tier names but
  no row states, a line without a kind, one of a kind the import does not know, one without the GUID of
  its resource or item, or one whose name, quantity times its multiplier, slot or place its column
  cannot hold keeps the stored recipe and dismantle returns and reports both columns. So does a modifier
  whose property the catalogue does not list or lists without a name; a link to a dismantling process
  it does not list keeps the stored efficiency, time and returns. So does a field
  its row lacks: every
  part of the tier has to state the fields of its kind, a selection its count, name and options, a
  resource or item line its GUID, quantity and minimum quality; a field stated as `null` or `absent`
  says that there is none. A stat link is a GUID, a link that says it leads to no record, or a tag; one
  of any other form is unread. When a blueprint has several tiers and their indices do not count up
  from 0, nobody can tell the first one, so none gives a recipe or a craft time. The returns also need the dismantle link, the
  process's efficiency and every GUID of the excluded resources. The import remembers which values are
  unread and judges the tier with its corrections, so one that supplies the last of them makes the
  recipe readable (REQ-P4K-092). A cell that feeds no value of the recipe holds nothing back.
- **An item's list is written as a whole or not at all.** The fire modes, default mounts and
  declared ports of an item are lists. An APPLY writes such a list when the catalogue gives every
  row, key and value of it and the list's dataset is complete. Otherwise the stored list stays as it
  is and the report says so; only a correction can still change a value in it (REQ-P4K-092). What an
  item's list needs is every cell that feeds an entry or places it: a fire mode's slot and model, the
  role of its ammunition, a mount's vehicle, a port's ordinals and name.
- **A repeated key does not hold a list back.** The catalogue may state one key several times, as
  some repeaters state one slot and ammunition at several rates. A list the import can read is
  written with all of them, in the catalogue's order.
- **A kept value is no confirmed value.** Whatever keeps a stored value the catalogue does not
  confirm — an unreadable cell, an unstated value, a dataset that is not complete or the mass guard
  — it loses its attestation (REQ-P4K-085) until an APPLY confirms it again.
- **A row nobody can place is no missing row.** A row whose key cell — the GUID or ordinal that
  names its record — holds no value, or a text that is no GUID, belongs to a record the import cannot
  tell. Every kind and every table built from its dataset then counts as not fully readable
  (`partial`, REQ-P4K-006), so
  the run removes nothing the lost row may have stated, and one `UNKNOWN_VALUE` row names the
  dataset, the key field, the number of such rows and `unreadable`, in a preview too. A row that is no
  object has none of its keys, and a storage registration needs the object of each of its entries. An
  unreadable `className`, and the `recordPath` of a starmap object, are counted in the same way,
  since most kinds store it; a row that lacks it is not. The watched datasets are those of the items and their values, ships, loadouts, starmap objects, commodities,
  resource groups, resource types, manufacturers, shops (by their `key`), paints, blueprints (also by
  the record index that joins their tiers and their presentation) and their categories, blueprint
  pools, contracts, contract scenarios, cargo loading rules, factions, faction reputations, standings, scopes, contexts and perk lists (`P4kReducedRowKeys`). A sub
  contract without a readable GUID of its own is such a row, never its contract. Two blueprints or two
  ships that state the same record index, and two contracts that state the same source, are such rows
  as well: the number joins their tiers, presentation, cargo grids or title to neither, so what the
  import stored of them stays.
- **The old formats are gone:** the flat format of the KRT P4K Reader and the version-2 catalogue
  of p4kx 0.4 have no reader; such a file fails the gate as `schema_version`.

**Acceptance**

- [x] A catalogue with an extra dataset and extra fields on every row imports like one without.
- [x] An item whose `playability` is `"crew"` (unknown) is not created, and the word is counted; a
  stored seeded item or ship of such a playability stays visible and is led like any other.
- [x] No reader of an old format remains (`P4kCatalogDto`, `P4kCatalogueReader`,
  `P4kCatalogueReaders`).
- [x] A sourced cell whose `state` is not `present` reads as `null` even when it holds a value.
- [x] For each cell state the schema lists, a fact of a starmap object is written, cleared or kept,
  and of these states only `unreadable`, `unsupported` and `invalid` are reported.
- [x] A stat, a weapon's fire modes, an item's P4K attributes, a ship's port tree, a starmap object's
  position and a resource group's parent stay when the key of the row that stated them cannot be
  read, no item is swept, and preview and APPLY report the dataset and the key field.
- [x] Two blueprints that state one record index keep their name, product, recipe and craft time, two
  contracts of one source keep their description, and preview and APPLY count the rows.
- [x] A value, a link list and a list of entries of every kind stay without their attestation when
  their cell cannot be read, and preview and APPLY report the column; a value and a list the source
  leaves out are cleared.
- [x] A contract or a ship the run creates reports the cells it cannot read.
- [x] From one valid catalogue that states every value the import's model holds, every place outside
  the head that the reader reads is changed in turn, in every way one of its rows allows: a field of a
  row left out, `null`, unreadable, of another type, a fraction, `1e30`, beyond a `long`, `NaN`,
  negative, an unknown word, a text of 5,000 characters, a list with one bad entry. The reader reads
  each changed catalogue to its end, and the model names every value of it that has the wrong form,
  except for the places `P4kFaultVerdict` lists with their reason.
- [x] After the import of that valid catalogue, one change per dataset, part of the model it reaches
  and what becomes of that part there is imported, and another usable value at every place of a
  loadout and of a weapon's actions. Each run ends and its preview reports what its
  APPLY reports. A value the import cannot use replaces no stored value, and a report row names it
  with its own record and field, except for the places `P4kFaultVerdict` lists. Another usable value
  may only store itself or nothing, except in the columns listed there, which the import derives; a
  usable key of another record may change any row.
- [x] An item whose `playability` cannot be read is reported and stays visible, and so does one that
  only a shop with an unread `itemGuids` sells or a blueprint with an unread `producedItemGuid`
  produces.
- [x] A seeded commodity stays while an ingredient, a `subtypeGuid` or a `refinedSubtypeGuid` that
  might name it cannot be read, and the report names the value.
- [x] A correction of an unreadable entry, or of an unreadable field of one, is stored for the
  reputation gains and places of a contract, the enemies and friendly fire of a faction, a perk list, a
  blueprint pool, the tiers of a contract scenario, a standing rule and the items of a shop; with a
  second unreadable entry the stored list stays and the correction opens its case.
- [x] A record without a row is not created, or created without the text, when a text of it is longer
  than its column; a list with such a text in one entry stays; preview and APPLY report both. A text
  with U+0000 ends no run either.
- [x] Every text column of the catalogue is mapped with the length it has in the schema.
- [x] A ship's insurance and an RSI slug or store name stay and are reported when they cannot be read.
- [x] The cargo grid of an item stays and is reported when the kind of its facility cannot be read. The
  earned scopes of a reputation, the reward sources of a blueprint pool, the ammunition roles of a
  weapon and the P4K name of an item stay when a row they are joined from lacks a field.
- [x] A blueprint with a cost line or a modifier range of an unknown kind keeps its recipe and
  dismantle returns, and preview and APPLY name the blueprint; a new blueprint with one stays without a
  recipe.

An unknown value is an `UNKNOWN_VALUE` report row (field and value) and counts in the run's
`unknownValues`. The reduced
fixtures `p4k/catalogue-reduced-live-trimmed.json` and `p4k/catalogue-reduced-import-trimmed.json`,
the one the import tests share, validate against `p4k/basetool-catalog-reduced.schema.json`, the
output of `p4kx catalog schema --profile basetool` of p4kx 0.5.7.

**Enforced by:** `P4kCatalogueContractTest`, `P4kImportServiceSeedingTest`, `P4kReducedCellsTest`,
`P4kReducedRowKeysTest`, `P4kUnreadableKeyImportTest`, `P4kUnreadableValueImportTest`,
`P4kUnreadableCellImportTest`, `P4kGeneratedFaultImportTest`, `P4kGeneratedValueImportTest`,
`P4kSeededItemRetirementImportTest`, `P4kReportedCellImportTest`, `P4kCommodityJoinTest`, `P4kReducedEntryTest`,
`P4kReducedStatFormsTest`,
`P4kColumnLimitsTest`, `P4kColumnLengthTest`, `P4kOverlongValueImportTest`,
`P4kCorrectedGapImportTest`, `P4kCorrectionImportTest`, `P4kDraftTest`,
`P4kReducedLiveCatalogueTest`, `P4kReducedFixtureSchemaTest` · **ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md), [ADR-0446](../adr/0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md) · **Issues:** #2885,
#2887

### REQ-P4K-082 — the reduced Basetool catalogue fills the import's model

The reader maps the datasets of the reduced catalogue onto the import's model, which states:

- **Exosuits** (`ships[].vehicleKind` `exosuit`, such as the ATLS) are ship types of the vehicle
  kind `EXOSUIT` (REQ-P4K-031).
- **Loadouts** name the subtypes of vehicle ports (REQ-P4K-040).
- **Shops** list their items, **paints** their ships, and `shipStoreSlugs` the store slugs of more
  ships.
- **Resource types** carry their resource group (REQ-P4K-073).
- **A blueprint without a name** has none, and so has a blueprint category without one.
- **A stat the catalogue states it cannot give** is unstated, and the stored value stays
  (REQ-P4K-030).
- **Starmap objects** carry the player storage the game registers for them (REQ-P4K-083).

A kind of the reduced catalogue is `complete` (REQ-P4K-006) when the export is complete and every
dataset the kind is built from is listed in `completeness` with the selection `all`; the loadouts
of `shipAndVehicleRoots` and the starmap placements of `boundStarmapObjects` are every row the
import stores and count as `all`.

The reader joins datasets by key; of several rows for one key, the first counts. So the catalogue
lists every GUID of a kind once, with its first record, before any step reads it, and a preview and
its APPLY report its values once. The report counts the records left out in one `UNKNOWN_VALUE` row
per kind: `class_name` names the catalogue field, `field` is `guid`, `old_value` the number and
`new_value` `repeated`. A kind that repeats a GUID is not swept (REQ-P4K-011). Of a weapon's
ammunition selections (`projections.weaponProjectileAmmoSelections`), the first primary one (`role`
`primary`, or the type `declaredPrimary`) that names an ammunition counts, else the first that
names one; the types `noAmmunition` and `noAdmittedOwnContainer` state that the weapon fires none.
A weapon that fires its attached magazine takes the ammunition its default attachments agree on;
where they state the container they match, the attachments standing in for the primary container
count alone when there are any, and an attachment p4kx could not place only for a port or an
entity the game lacks (`undeclaredPort`, `unknownEntity`) leaves the list complete (ADR-0446,
Amendment 4). An attachable modifier's salvage values are read from its first `weapon` effect, also inside an
`itemPortTraversal`; an `authored` effect before it names the gap only when its `sourceType` is
missing or may hold a weapon modifier (`ItemWeaponModifiersParams`,
`ItemportTraversingModifiersParams`). A weapon's action
graph (`configurations.weaponActions`) and a blueprint tier's cost tree
(`configurations.blueprintTiers`) are walked depth first from their roots: a node more than 32
levels below a root or already on the path to it counts as absent, and a walk that enters more
than 4,096 nodes makes the catalogue unreadable, so its PREVIEW or APPLY job fails.

**Acceptance**

- [x] The trimmed reduced LIVE export reads as a complete LIVE catalogue with the exosuit as a
  vehicle, resource types with their group, loadouts that name the subtypes of vehicle ports, and
  per item the stat values and unstated stats recorded in `p4k/catalogue-reduced-live-stats.json`.
- [x] An APPLY of the reduced LIVE export keeps a stored stat the export leaves unstated and
  stores the exosuit as a vehicle of the kind `EXOSUIT`.
- [x] Of two records of one GUID, in every kind whose records carry one, a stored row takes the values
  of the first, and the preview and the APPLY report each change once.
- [x] A dataset listed with a restricted selection makes only the kinds built from it `partial`.
- [x] An action node or a cost option that names a node on its own path is absent, and an action
  graph or a cost tree that expands past 4,096 nodes makes the catalogue unreadable.
- [x] An ammunition, resistance, starmap type or placement row repeated for its key changes
  nothing.
- [x] A weapon whose secondary fire's ammunition is listed before its primary fire's takes the
  primary fire's.
- [x] A weapon stated to fire no ammunition names no gap. A weapon that fires the magazine
  attached to it (`otherMagazineRoute` for the reason `attachmentMagazine`) takes the ammunition
  its default attachments agree on while their list is complete; one whose attachments disagree,
  name no ammunition or are listed incompletely, one of another magazine route and one whose
  ammunition is missing name the gap.
- [x] Where the default attachments state the container they match (`declaredContainer`, p4kx
  0.5.3), those standing in for the primary container decide alone when there are any; an
  incomplete list whose every unplaced attachment carries `undeclaredPort` or `unknownEntity`
  counts as complete, and an unplaced attachment of another reason, or an incomplete list that
  names none, names the gap.
- [x] Salvage values inside an item-port traversal are read; an authored effect of another source
  names no gap.

**Enforced by:** `P4kReducedLiveCatalogueTest`, `P4kReducedImportTest`,
`P4kReducedCatalogueReaderTest`, `P4kReducedItemStatsTest`, `P4kReducedWeaponActionsTest`,
`P4kReducedBlueprintsTest` ·
**Code:** `P4kReducedCatalogueReader`, `P4kReducedParts`, `P4kReducedItemStats`,
`P4kReducedCompleteness`, `P4kReducedGraphWalk` · **ADR:** [ADR-0446](../adr/0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md)

### REQ-P4K-085 — every value the import stores keeps whether it comes from unencrypted files only

p4kx marks every sourced cell with `containsEncryptedSource`. The reader carries the marker into
the import's model as the value's origin (`P4kValueOrigin`): `UNENCRYPTED` when the innermost cell
holding the value states `false`, `ENCRYPTED` when it states `true`, `null` or anything else, and
for a value outside a cell. A text takes the stricter origin of the record's text id and of its
text row; a value built from several cells takes the strictest of them, so an item's stat value
takes the strictest of the stat rows it is read from.

An APPLY stores the origins of the item, blueprint stat, manufacturer, ship type, loadout port,
starmap object, shop, link, commodity, resource-group, blueprint-category and blueprint values it
states:

- **Items, manufacturers and ship types** keep, per column, the origin and a digest of the value it
  describes in `p4k_value_origins` (`P4kValueOrigins`: the first 16 bytes of the value's SHA-256
  under the canonical encoding of ADR-0447, an entity by its id). After the run's writes, a column
  that holds the value the record states is attested with that value's origin, and a column that
  holds another loses its attestation. An item attests `class_name`, `name`, `name_de`,
  `manufacturer_id`, `wiki_type`, `wiki_sub_type`, `size_class`, `grade` (from the grade and the
  type), `item_class`, `mass`, `description_en`, `description_de` and `name_key`; a manufacturer
  `abbreviation`, `name`, `name_de`, `description` and `description_de`; a record borrowing
  another brand's name (REQ-P4K-058) attests only `abbreviation` and withdraws the other four.
- **A ship type** attests `class_name`, `name`, `name_de`, `manufacturer_id`, `crew_max`, `role`,
  `career`, `mass`, `health`, `size_class`, `vehicle_kind`, `item_port_tags`,
  `required_item_tags`, `cargo_container_scu`, `freight_scu`, `freight_complete`, `installed_scu`,
  `crafting_scu`, `mining_scu`, `power_pools`, the five insurance facts, `fuel_hydrogen`, `fuel_quantum`, `description_en`, `description_de`, `name_key` and `scu`. Its
  manufacturer (REQ-P4K-059) takes
  the stricter origin of the ship's name, which decides between brand and GUID, and of the value
  that names the manufacturer: the GUID, or every manufacturer name, code and class name that
  carries the brand word. The insurance facts take the strictest origin of the insurance cell; a
  record without insurance withdraws their attestations. `scu` is attested only while p4kx states
  the freight complete (REQ-P4K-031). A fuel sum takes the strictest origin of its tanks'
  capacities and ports.
- **A starmap object** attests `class_name`, `record_path`, `type` (the stricter origin of the type
  link and the type's name), `star_system`, `hide_in_starmap`, `position_x`, `position_y` and
  `position_z` (the strictest origin of the position), `name`, `name_de` and `parent_id`. While the
  catalogue states the storage registrations completely (REQ-P4K-083), it also attests
  `storage_slots`, the three storage flags, which take the strictest origin of every slot folded
  into the registration, and `storage_inventory_id`, which takes the strictest of its redirect;
  otherwise those columns keep their values and lose their attestations. A storage place proposal
  (REQ-P4K-086) reads these columns, so it has their origins.
- **A shop** attests `shop_key`, `entity_guid`, `entity_name`, `registry_name`, `star_system`,
  `location_name`, `kind`, `brand`, `commodity_exchange`, `inventory` and `starmap_object_id`. A
  commodity-exchange flag p4kx leaves unstated is stored as `false` and has no origin.
- **A commodity** (`material`) attests `name` (with the class name's origin while the class name
  stands in for a missing name), `name_de`, `category_id` (the origin of `typeGuid`),
  `density_g_per_cc`, `p4k_subtype_uuid`, `description`, `name_key`, `type` and
  `refined_material_id`. `type` is attested as `RAW` with the origin of the `refinedSubtypeGuid`,
  and as `REFINED` with the origin of the join that links another commodity to it: the stricter
  origin of that commodity's `refinedSubtypeGuid` and of this one's `subtypeGuid`, the strictest
  when several refine into it. `refined_material_id` takes the origin of the same join, or that of
  the `refinedSubtypeGuid` alone for a material an administrator assigned to the resource
  (REQ-P4K-024). A type UEX leads and the default `NO_REFINE` are not stated by the P4K and have
  none. A material no record reconciles that takes the group of its `ResourceType` (REQ-P4K-073)
  attests `category_id` with the stricter origin of the type's identity and its group list.
- **A resource group** (`material_category`) attests `name` and `name_de`, which also take the
  class name's origin where the class name tells a shared name apart (REQ-P4K-025) or stands in
  for a missing name, `class_name` and `parent_id`. **A blueprint category** attests `class_name`,
  `name` and `name_de`.
- **A blueprint** attests `scwiki_key` (the identity's origin), `output_item_id` and
  `produced_item_guid` (the produced-item link), `output_name` (the stricter origin of that link
  and of the item's own attested name), `category_id`, `craft_time_seconds` and
  `is_available_by_default` with their `p4k_*` mirrors, and `dismantle_time_seconds` and
  `dismantle_efficiency` with their mirrors (the stricter origin of the dismantle link and of the
  process's value). **The recipe** is attested as one value, `requirement_groups`, and **the
  dismantle returns** as another, `dismantle_returns`. Each covers only the values the P4K alone
  writes on a recipe it owns (REQ-P4K-027): the required group count, per group its key, whether
  it is optional and its required count, per modifier its stat GUID, value kind, quality bounds,
  values and segments, per line its kind, GUIDs, quantities and minimum quality, and per return
  its resource GUID and quantity. The names, stat keys, labels, directions and links the SC Wiki
  may fill have no origin, so a filled gap keeps the attestation. The recipe takes the strictest
  origin of every cell of its tier; the returns take the strictest of the dismantle link, the
  process's efficiency, the cells of the tier the dismantle names and the excluded resources of
  the crafting globals.
- **A column's origin holds only while the column holds the attested value.** A value UEX, the SC
  Wiki or an administrator stores later has none, until an APPLY leads the P4K value back.
- **A value the current catalogue does not confirm has no origin.** An APPLY withdraws the origin of
  every column, list entry, stat, fire mode, item fact, default mount, declared port, loadout tree,
  link row and row of a value table (REQ-P4K-012) it keeps without the catalogue stating it alike:
  its cell cannot be read or leaves the value unstated, its dataset is not complete, the catalogue
  does not list its owner, or the mass guard holds its removal back. A loadout tree loses the
  origins of all its ports and its digest, so the next APPLY that lists it writes it anew. A kept
  list a correction changes (REQ-P4K-092) has none either. A row of a kind the run neither lists nor
  stamps, because the kind is empty, partial, repeats a GUID or is held by the mass guard, loses every
  attestation of its columns and of its list entries. So does a row whose listed record has a GUID but
  no readable class name, in the kinds the GUID alone identifies: blueprint pools, cargo
  loading rules, contracts, contract scenarios, factions, faction reputations, reputation standings,
  scopes, contexts and perk lists, and resource types. A row without an origin is not written again.
  The value stays in the Basetool, counts as `ENCRYPTED` and so leaves
  the public exchange until an APPLY confirms it. A row of a dataset that is not complete keeps its
  origin while the catalogue states the same values with the same origin.
- **A stamped row keeps its own origins**, those of its columns and list entries, whichever way the
  run fails to confirm it: it is out of the game and shown as such. The rows other tables hold for an
  item or a shop — stats, fire modes, facts, mounts, ports, value tables, shop items — follow the
  catalogue instead: once it does not list their owner they have no origin, whether the owner is
  stamped or not.
- **Blueprint stat base values** keep, per value, in `game_item_stat.p4k_value_origin` the
  strictest origin of the rows the value is read from: the item's own row of the dataset the
  value's stat field lives in, joined with the ammunition record its selections link for a
  projectile's `WEAPON_DAMAGE` (the weapon action row for a mining beam's), and with the linked
  damage resistance macro for `ARMOR_DAMAGE_MITIGATION`; `HEALTH_MAX_HEALTH` takes its durability
  row. A value whose rows carry no origin is `ENCRYPTED`. An APPLY rewrites a changed origin of an
  unchanged value. Only a P4K value has one (a database check); an SC Wiki value has none, and an
  item merge that moves a P4K value onto the survivor moves its origin with it.
- **A weapon's entries per fire mode and ammunition** (REQ-P4K-030) keep the strictest origin of
  every stat row the item owns or links in
  `game_item_weapon_mode.p4k_value_origin`; a list has one origin or none, and an item merge that
  moves the entries moves their origin with them.
- **Item facts** (REQ-P4K-111) keep, per value, in `game_item_fact.p4k_value_origin` the
  strictest origin of the rows they are read from: the item's shield generator or quantum drive
  rows, or its suit armour rows joined with the linked damage resistance macro's. An APPLY rewrites
  a changed origin of an unchanged value.
- **Loadout ports** keep in `ship_type_loadout_port.p4k_value_origin` the strictest origin of the
  cells the port stores (`name`, `minSize`, `maxSize`, `types`, `flags`, `mountFlags`, `portTags`,
  `requiredTags`, `displayNameKey`, `itemGuid`), its nested ports left out; its `visibility` keeps an
  origin of its own in `visibility_value_origin`, since p4kx states it for every port and leaves its
  marker open where no file does; an empty port whose absent item p4kx
  leaves unmarked is `ENCRYPTED`. The origin enters the tree digest of REQ-P4K-040, so a changed
  origin rewrites the tree; a port stored before has none.
- **Link rows only the P4K import writes** keep their origin in `p4k_value_origin`: a shop's item
  row (`shop_item`) the origin of the item's GUID cell; a paint's ship link (`ship_type_paint`) the
  stricter origin of the paint's and the ship's GUID, which p4kx states in the paint row's
  `fieldOrigins`; an item's default mounts (`game_item_default_mount`) the strictest origin of its
  `defaultMountEditability` cell; a fuel tank's capacity (`game_item_fuel_capacity`) the strictest
  origin of its containers' capacity cells; a mining laser's values (`game_item_mining_laser`,
  REQ-P4K-105) and the values of REQ-P4K-119 the strictest origin of the cells they are read from;
  an item's tags
  (`game_item_tags`, REQ-P4K-102) the stricter origin of its two tag texts; a ship variant
  (`ship_type_p4k_variant`) the stricter origin of the variant's identity and its `variantOf` link.
  An APPLY sets the origin of a row it keeps as
  well as of one it adds, and a changed origin rewrites an item's default mounts like changed
  counts. A row stored before has none.

A preview stores no origin, and a value without a stored origin counts as `ENCRYPTED`. The pledge
dataset and `shipStoreSlugs` are curated by p4kx and carry no marker, so the RSI identities and
pledge facts built from them (REQ-P4K-087) have no origin to keep.

**Acceptance**

- [x] A cell marked `false` reads `UNENCRYPTED`; `true`, `null`, another marker or none reads
  `ENCRYPTED`; of nested cells the innermost decides.
- [x] On the import fixture the AllStop shield and its manufacturer read `UNENCRYPTED` throughout;
  a mass marked `true` reads `ENCRYPTED` and leaves the other values unencrypted; an encrypted text
  row or text id makes the text `ENCRYPTED`; an encrypted stat row makes only the stat values read
  from it `ENCRYPTED`, so one item's stat rows can carry different origins.
- [x] An APPLY attests every listed column of a matched item and manufacturer and stores the
  origin on each P4K stat value; a value marked encrypted is stored as `ENCRYPTED`.
- [x] An APPLY stores the origin of the weapon's stats on each fire-mode entry; a combat-base
  cell marked encrypted stores every entry of the weapon as `ENCRYPTED`.
- [x] A name and a mass another writer stores have no origin; the next APPLY leads them back and
  attests them again.
- [x] A stat, a fire mode, a fact, a default mount, a declared port and a row of a value table lose
  their origin when the catalogue cannot read or no longer states them and the run keeps them, and
  those of an item a partial catalogue does not list as well; the next APPLY that states them
  attests them again.
- [x] On the import fixture the Titan's identity, name, manufacturer, crew, size and insurance read
  `UNENCRYPTED`, its mass, hull health and vehicle kind `ENCRYPTED`, and its cargo, whose marker
  p4kx leaves `null`, `ENCRYPTED`; one encrypted insurance cell makes the whole insurance
  `ENCRYPTED`.
- [x] An APPLY attests every listed column of a matched and of a created ship type; a cargo no
  longer stated complete and a missing insurance lose their attestations while the values stay.
- [x] A ship's manufacturer takes the origin of the brand in its name over the GUID it beats; an
  encrypted manufacturer name carrying the brand word makes it `ENCRYPTED`.
- [x] Each loadout port stores the origin of its own cells, whatever its nested ports hold; a
  changed origin rewrites the tree.
- [x] On the reduced fixture the rest stop's identity, type, parent and starmap flag read
  `UNENCRYPTED` and its star system and position, whose markers p4kx leaves `null`, `ENCRYPTED`;
  an encrypted type name makes the type `ENCRYPTED`; one encrypted slot makes the whole storage
  registration `ENCRYPTED`. The shop's key, names, system, location and flag read `UNENCRYPTED`,
  its starmap link and inventory `ENCRYPTED`.
- [x] An APPLY attests every listed column of a starmap object and a shop; a storage registration
  a later catalogue does not state completely keeps its values and loses its attestations.
- [x] A paint's GUIDs read the origin its `fieldOrigins` state, a GUID without an entry
  `ENCRYPTED`; a shop's item GUIDs, an item's default mounts and a ship's `variantOf` read the
  origin of their own cells.
- [x] An APPLY stores the origin on every shop item, paint link, default mount and ship variant
  row it writes, and a later APPLY that states another origin moves the kept rows to it.
- [x] On the import fixture Borase's identity, name, group, subtype and density read
  `UNENCRYPTED`, and a density marked `true` reads `ENCRYPTED` alone; a resource group's parent
  and a resource type's group list read the origin of their own cells, and a group without a name
  reads its class name's origin.
- [x] An APPLY attests every listed column of a commodity, a resource group and a blueprint
  category; a refined link and the `REFINED` type it sets take the strictest origin of the join;
  a material that takes its type's group takes the origin of the type's group list; a later APPLY
  moves an unchanged value to the origin it states now.
- [x] On the import fixture a blueprint's identity, links, craft time, default availability,
  dismantle link, tiers, dismantle process and crafting globals read `UNENCRYPTED`; an encrypted
  cost makes its tier `ENCRYPTED` and leaves the craft time; an encrypted efficiency leaves the
  dismantle time.
- [x] An APPLY attests every listed column, the recipe and the dismantle returns of a matched and
  of a created blueprint; an encrypted cost makes the recipe and the returns of its tier
  `ENCRYPTED`; a slot name or stat label the SC Wiki fills keeps the recipe attested and a changed
  quantity removes it; a later run without a dismantle removes the dismantle attestations.
- [x] A preview stores no origin.

**Enforced by:** `P4kValueOriginsTest`, `P4kReducedCellsTest`, `P4kValueOriginReaderTest`,
`P4kValueOriginImportTest`, `GameItemStatWriterTest`, `P4kWeaponModeImportTest`,
`P4kFireModeReconcilerTest`, `P4kShipValueOriginImportTest`, `P4kLoadoutImportTest`,
`LoadoutTreeDigestTest`, `P4kPlaceValueOriginReaderTest`, `P4kPlaceValueOriginImportTest`,
`P4kLinkValueOriginReaderTest`, `P4kLinkValueOriginImportTest`, `P4kResourceGroupNamesTest`,
`P4kResourceValueOriginReaderTest`, `P4kResourceValueOriginImportTest`,
`P4kBlueprintValueOriginReaderTest`, `P4kBlueprintValueOriginImportTest`,
`P4kItemValueGuardImportTest`, `P4kLoadoutValueImportTest`, `P4kItemPortImportTest`,
`P4kDefaultMountImportTest`, `GameItemFactWriterTest` ·
**Code:** `P4kRowAttestations`, `P4kItemListReconciler`, V554, `P4kValueOrigin`, `P4kValueOrigins`, `P4kSourced`, `P4kReducedCells`, `P4kReducedShips`,
`P4kReducedLoadouts`, `P4kReducedStarmap`, `P4kReducedStorage`, `P4kReducedListings`,
`P4kReducedResources`, `P4kReducedBlueprints`, `P4kItemReconciler`, `P4kManufacturerReconciler`,
`GameItemStatWriter`, `P4kFireModeReconciler`, `P4kShipBaseData`, `P4kShipReconciler`,
`P4kShipBrands`, `P4kLoadoutReconciler`, `P4kStarmapReconciler`, `P4kShopReconciler`,
`P4kPaintReconciler`, `P4kDefaultMountReconciler`, `P4kShipVariants`, `P4kCommodityReconciler`,
`P4kMaterialTypeGroups`, `P4kResourceTypes`, `P4kResourceGroupReconciler`,
`P4kResourceGroupNames`, `P4kBlueprintCategoryReconciler`, `P4kBlueprintValues`,
`P4kRecipeOriginValues`, `P4kBlueprintRecipeReader` · **ADR:**
[ADR-0448](../adr/0448-the-p4k-import-stores-each-values-origin-bound-to-the-value-by-a-digest.md) ·
**Issues:** #3098, #4005

### REQ-P4K-004 — an APPLY never rolls the catalogue back to an older Build

APPLY refuses a catalogue whose `source.build.changeNumber`, compared as a number, is lower than
that of the last applied run, with reason `older_build` (counted like the gate's refusals).
Applying the same Build again needs the admin's override (REQ-P4K-107); the import stays idempotent.
Only LIVE runs exist, so the
comparison is always within one Channel, where the contract guarantees the number is monotonic.

**Acceptance**

- [x] After a run of change `12913470`, an APPLY of change `12900000` is refused and writes nothing,
  and its PREVIEW is refused too.
- [x] Re-applying change `12913470` on the override succeeds and changes no row a second time.
- [x] `"9"` is lower than `"10"` (numeric, not text, comparison).

The refusal fails the APPLY job with its reason (REQ-P4K-122); a PREVIEW of such a catalogue is
refused, failed and counted the same way, so no preview offers an APPLY that would be refused. A
re-applied run moves `p4k_seen_run_id` to the new run and writes no other value.

An APPLY runs under the `SyncCoordinator` lock the Wiki and UEX syncs share, so it never runs
beside their duplicate merges (ADR-0349); it waits up to `krt.sync.coordinator.max-wait-ms`, and
when that elapses the job fails with its reason and writes nothing. A PREVIEW takes no lock.

**Enforced by:** `P4kImportServiceBuildOrderTest`, `P4kImportJobRunnerTest`,
`P4kManufacturerFamilyImportTest` · **ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md) · **Issues:** #2885

### REQ-P4K-107 — the admin page flags an applied or older Build, and the same Build applies again only on an override

The admin page shows the Build of every job whose result names one, and compares the Build of each
finished PREVIEW with the newest applied run, the one with the highest change number (of equal ones
the last applied):

- **Standing.** The job carries `buildCheck` for a `SUCCEEDED` PREVIEW: `standing` `NEWER`,
  `ALREADY_APPLIED` (the same change number) or `OLDER`, with that run's change number, Build version
  and apply time. It is computed on every read of the job, so the list the page reads once an APPLY
  has finished shows the standing against that run.
- **Job list.** A column shows each job's Build version and change number; a preview row of the
  newest run's Build carries the chip "Bereits angewendet", one of an older Build "Älter als
  angewendet".
- **Apply dialog.** "Anwenden" opens a dialog (REQ-UI-013) with the preview read afresh, naming the
  file and its Build. For `ALREADY_APPLIED` a warning names the applied run's version, change number
  and time and offers the box "Gleichen Build trotzdem erneut anwenden"; the confirm button stays
  disabled until it is ticked. For `OLDER` a danger notice says the APPLY is refused (REQ-P4K-004),
  and the confirm button stays disabled.
- **Block.** An APPLY of the newest applied run's Build runs only with the parameter
  `overrideAppliedBuild`, stored on the job (`override_applied_build`, V524). Without it the APPLY is
  refused under the `SyncCoordinator` lock before it writes, the job fails with its reason, and
  `basetool_p4k_import_rejected_total` counts reason `same_build`. A PREVIEW of that Build is not
  refused.
- **Audit.** An APPLY that applied the newest run's Build again on the override records
  `CATALOGUE_P4K_BUILD_REAPPLIED` (subject the new run, label its Build version, details `branch` and
  `change`, REQ-AUDIT-001); the override on a newer Build records nothing.

**Acceptance**

- [x] After a run of the fixture's change, an APPLY of the same change without the override is
  refused, writes no run and counts `same_build`; on the override it runs, changes no value a second
  time and records one audit event; a newer Build on the override records none.
- [x] A PREVIEW of the newest run's change is not refused.
- [x] A finished preview of the newest run's change is `ALREADY_APPLIED` and names that run's change
  number, version and apply time; one below is `OLDER`, one above or before the first run `NEWER`;
  a list reads the newest run once, and an APPLY or an unfinished job carries no check.
- [x] The jobs proxy relays the check; the page renders the dialog with the Build line, both notice
  texts and the override box; the APPLY passes `overrideAppliedBuild` to the backend.

**Enforced by:** `P4kImportServiceBuildOrderTest`, `P4kImportJobMapperTest`,
`P4kImportJobServiceTest`, `P4kRejectionsTest`, `AdminP4kImportPageControllerTest`,
`CatalogueBackendClientTest`, `AdminP4kImportPagePatternRenderTest`,
`AdminP4kImportPageControllerMvcTest` · **Code:** `P4kBuildOrder`, `P4kBuildStanding`,
`P4kApplyChoices`, `P4kImportJobMapper`, `AdminP4kImportController`, `AdminP4kImportPageController`,
`p4k-import.js`, V524 · **ADR:**
[ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md)
Amendment 1

### REQ-P4K-122 — a failed import job says why, and a preview has one APPLY at a time

A P4K import job that ends `FAILED` tells the admin, in the page's language, why it ended and what to
do next:

- **Known reasons.** `p4k_import_job.failure_reason` (nullable, V555) holds one constant of
  `P4kImportFailure`: `INTERRUPTED` (the backend restarted), `CATALOGUE_LOCKED` (a sync held the
  catalogue past the wait limit), `OLDER_BUILD` (REQ-P4K-004), `SAME_BUILD` (REQ-P4K-107),
  `UNREADABLE`, `TOO_LARGE` or `UNSUPPORTED` (the stored catalogue). The page has a German and an
  English text for each.
- **Any other failure** has no reason; the page shows the message stored in `error_message`.
- **Applied nevertheless.** A failed APPLY whose run exists (`p4k_import_run.job_id`) carries
  `applied`. The page then shows it as applied with open follow-up work: the data are committed, and
  at most the settlement of concept ship marks and loaners after the commit is missing, which the
  daily loaner check makes up (REQ-HANGAR-036). Every other failed job wrote nothing.
- **One APPLY per preview.** An APPLY of a preview that has one waiting or running, or whose first
  one is still being created, is refused with 409 and creates no job. After the first one has ended,
  the preview can be applied again.
- **An APPLY request without an answer** may have created its job, since the request copies the stored
  upload. The page says so, closes the dialog and reads the job list for two more minutes, until a
  job of the same preview appears that the list did not hold when the request was sent. A read that
  fails, a dialog cancelled meanwhile and the APPLY of another preview do not end that wait; a second
  APPLY without an answer is waited for beside the first, and a job ends the wait of the oldest
  one it can answer. An answer refused as redirected counts as a
  failed read; only a gate that sends the browser to its page ends the poll.
- **An upload has 80 seconds.** The backend reads and checks the whole catalogue before it creates
  the preview job, so the frontend waits up to 80 seconds for its answer instead of the ordinary
  call budget, inside the edge's 90-second proxy read timeout.
- **An upload without an answer** (504, 502 or none) may have created its preview job, too. The page
  says so and waits like for an APPLY, here for a preview of a file of the same size that no list
  received before the upload held; choosing a file reads the list for that. Until the job is listed
  or the two minutes are over, the upload button stays off and the name of the sent file stays
  visible. The file is dropped once its job is listed, and can be sent again once the time is over.
  While an upload is under way, neither the button nor the file picker can be used.
- **A lost answer is told in the page, not as a toast.** These answers turn the maintenance mode on,
  which silences every error toast (REQ-FE-040). A note beside the upload or above the list says
  that the import may exist, and stays until the job is listed or the end of the wait is told. It
  says not to repeat the request although the Basetool answers again, since the maintenance banner
  then announces that saving works.
- **The page follows a job to its end.** It reads the list every three seconds while a job waits or
  runs, and from the moment the server created one. Up to 19 failed reads in a row change nothing;
  with the 20th it stops. The same holds before the first list has arrived, when the page cannot
  know whether a job runs. When it stops for that reason, or because the two minutes are over and no
  job is active, a note above the list says which and asks to reload the page; the note goes once
  the page follows a job again. Opening the APPLY dialog reads the list again. Of two answers under way
  the one asked for last counts.
- **A finished APPLY refreshes the page.** The run list, the review list and the due banner reload
  once the job list shows an APPLY as finished that it never showed so before, also one that
  finished before the page ever saw it running. An older list that arrives late refreshes nothing.

**Acceptance**

- [x] Each known reason is stored as its code without a message, and any other failure as its message
  without a code.
- [x] Every reason has a German and an English text on the page.
- [x] A failed APPLY whose run was committed is `applied`; one without a run and a running one are not,
  and a list reads the runs once.
- [x] A second APPLY is refused while the first is being created, waits or runs, and admitted once it
  has ended.
- [x] After a 504, a 502 or no answer the page reloads the job list and keeps reading it; after any
  other error it reloads the list and keeps the dialog.
- [x] An upload the backend answers after the ordinary call budget succeeds, and another call to the
  import still ends at that budget.
- [x] After a 504, a 502 or no answer to an upload or an APPLY the page says that the import may
  exist, with the real transport, maintenance mode and toasts, until the job is listed or the time
  is over.
- [x] The upload button stays off for the whole wait, also for a newly chosen file; the sent file is
  dropped when its job is listed and can be sent again when the time is over. A refused upload keeps
  its file and can be sent again at once.
- [x] Only a preview of a file of the same size that no list received before the upload held ends the
  wait; a list asked for before the upload but received after it can hold that preview.
- [x] The page keeps waiting for its APPLY when the first read of the list fails and when the APPLY of
  another preview starts or finishes meanwhile.
- [x] An APPLY without an answer that finishes between two reads of the list refreshes the page once;
  one that finished before the page opened refreshes nothing.
- [x] A job the list shows before the answer is lost, and one whose dialog was cancelled during the
  request, is still recognised as the awaited one.
- [x] Two APPLYs without an answer are both awaited: a job ends one wait only, and the missing one is
  named when its time is over.
- [x] An answer refused as redirected leaves the page reading and is named like any failed read; a
  gate ends the poll without a note.
- [x] Failed reads leave the poll of an active job running until the 20th in a row, and so they do
  before the first list; the end of the poll and the end of the wait are each named on the page.
- [x] An answer older than the one shown, or asked for before a job was created, changes nothing.

**Enforced by:** `P4kImportJobServiceTest`, `P4kImportJobRunnerTest`, `P4kImportJobMapperTest`,
`P4kApplyJobClaimIntegrationTest`, `P4kImportServiceBuildOrderTest`, `P4kEnumCheckConstraintTest`,
`P4kImportFailureTextTest`, `catalogue-admin.test.mjs`, `p4k-job-poll.test.mjs`,
`p4k-lost-answer.test.mjs`, `BackgroundReadGateContractTest`, `CatalogueBackendClientTest` · **Code:** `P4kImportFailure`,
`P4kImportRefusedException`, `P4kImportJobService`, `P4kImportJobMapper`, `p4k-import.js`,
`p4k-job-poll.js`, `CatalogueBackendClient#UPLOAD_RESPONSE_BUDGET`, V555

### REQ-P4K-005 — every successful APPLY is recorded as a run, and every matched row names it

- **`p4k_import_run`:** one row per successful APPLY, holding the Channel, the Build (`branch`,
  `version`, `changeNumber`, `buildId`), the patch version and its origin (below), `toolVersion`,
  `exportedAt`, `completeness` per kind, the result counts per kind (matched, unmatched, added,
  vanished, reappeared, changed), the uploading admin and the apply time. A PREVIEW writes no run.
  Runs are never pruned; the reference to `p4k_import_job` is `ON DELETE SET NULL`, since jobs are
  pruned by age.
- **Patch version:** `source.build.publicPatch` when it is set and reads `major.minor.patch` (a
  value of any other shape reads as unset); p4kx reads it from the RSI
  Launcher's install log and writes `null` until the launcher logs this build. The archive holds no
  public patch number (p4kx ADR-0053), and a branch serves several public patches (4.7.0, 4.7.1 and
  4.7.2 all came from `sc-alpha-4.7.0`). When `publicPatch` is `null`, the run keeps the version
  of `source.build.branch` as a **lower bound**, only when the branch matches exactly
  `sc-alpha-<major>.<minor>.<patch>` (`sc-alpha-4.10.2` → at least `4.10.2`); otherwise the
  version is unknown and the run is no comparison basis for "import due" (REQ-P4K-047). The run
  records whether its version is a public patch or a branch lower bound, and the UI shows a lower
  bound marked as the branch, never as a public patch.
- **`p4k_seen_run_id`:** a foreign key to `p4k_import_run` on every P4K-keyed table (the five base
  kinds, the commodity and blueprint categories, starmap objects, shops), set on every row the
  catalogue matched in that run, changed or not. The Build of a row is read through the join; no
  text column copies it.

**Acceptance**

- [x] An APPLY writes one run with the Build, completeness and counts; a PREVIEW writes none.
- [x] A run with `publicPatch` `4.10.2` records the public patch `4.10.2`; one with `publicPatch`
  `null` and branch `sc-alpha-4.10.2` records the branch lower bound `4.10.2` and shows it as a
  branch; one with branch `sc-alpha-4.10` or `sc-beta-4.10.2` records no version; a `publicPatch`
  such as `LIVE` falls back to the branch rule.
- [x] Every matched row carries the run's id, also when no value changed.
- [x] Pruning the job leaves the run with a `null` job reference.

The run is `p4k_import_run` (V342) with one `p4k_import_run_kind` row per kind (completeness, its
Filter and the six counts); `p4k_seen_run_id` exists on the five base kinds, `starmap_object` and
`shop`, and on the commodity categories (`material_category`, V348); the blueprint category
table adds it with its area.

Each enum column of the run, change, review, shop, starmap and loadout tables carries a `CHECK`
that lists exactly the constants of the enum it stores.

**Enforced by:** `P4kImportRunTest`, `P4kEnumCheckConstraintTest` · **ADR:**
[ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md) · **Issues:** #2885

### REQ-P4K-006 — a partial catalogue is imported, and only its complete kinds are swept

A catalogue whose `completeness.<kind>` is `partial` (written with a p4kx Filter) is accepted.
Matching runs as usual; the run records the completeness per kind, and the orphan sweep acts only on
a `complete` kind (REQ-P4K-011). A kind of the reduced catalogue is `complete` as REQ-P4K-082 says.

**Acceptance**

- [x] A catalogue with `items` partial and `ships` complete updates matched items and ships, and
  sweeps ships only.

**Enforced by:** `P4kImportServiceSweepTest` · **ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md), [ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md) ·
**Issues:** #2885

### REQ-P4K-007 — the first version-2 APPLY makes the P4K GUID the unique identity of every kind

The clean-up of diverging canonical UUIDs happens at the first `schemaVersion` 2 APPLY, not in a
separate migration. That run sets the P4K GUID (`p4k_uuid`) as the identity of each matched row,
keeps the Wiki UUID in `external_uuid` (`game_item`, `ship_type`) or `scwiki_uuid` (the other
kinds) and records each mismatch in the change report (`IDENTITY_MISMATCH`). Matching runs per
kind: the P4K GUID, then the Wiki UUID (a commodity's Wiki key, REQ-P4K-070), then a class name
and a name that each identify exactly one row and one record of the catalogue. A run loads each kind's rows once and matches them in
memory (`P4kRowIndex`), answering every step as its query on the rows' current values would, so an
APPLY's length does not grow with one round trip per record. A preview writes no GUID, so every
step of its match, the kinds' rules included, reads a row under the GUID the run gave it
(`P4kImportContext.p4kUuid`): a later record finds, covers or passes over a row an earlier record
matched exactly as in the APPLY, and the preview reports the same rows. A preview writes no class
name or name either, so the class-name and name steps, the kinds' rules and a blueprint's output
name read a row's class name (a blueprint's SC Wiki key) and name as the run led them
(`P4kImportContext.key`): a later record finds, covers or passes over a row under the name an
earlier record gave it, and leaves the name that row gave up free, as the APPLY does. A preview keeps
each manufacturer, item, ship, commodity, resource group, blueprint category and blueprint it would
create as an unsaved row for the rest of its run, and judges a group's parent by the links of its run, so the
later records and the pledge dataset (REQ-P4K-087) find it as the APPLY finds the saved one, and every
reference to a listed record, as a paint's ship, a perk's reward, a shop's item or a loadout's owner,
resolves to it (`P4kRowIds`). The steps after the match read a row the same way: the pledge dataset
finds a manufacturer under the code the run gave it, and a ship under its manufacturer of this run;
it does not see a ship twin the run merges, whose RSI identities count for the survivor; the sweep
counts neither that twin nor a row that moved to another GUID; the check of the concept overrides
asks the sources as this run leaves them (`P4kRunShips`, `P4kKnownRows`); and the review of the
materials without a resource group (REQ-P4K-025) names a material by the name the run gives it and
leaves out one the run merges or hides. The starmap links, the storage places, the shops and the UEX
factions are joined by the names, keys and links this run gives.

A step reads what identifies a row (GUID, class name, name, SC Wiki key and UUID, abbreviation,
resource group, category, manufacturer, output item) through the run's view: `P4kImportContext`,
`P4kPreviewKeys`, `P4kRunRows` and `P4kRunShips`. The reads that still go to the row are listed in
`backend/src/test/resources/architecture/p4k-run-view-reads.txt`, each class, entity and getter with
the number of its uses per reason: the getter is
handed to the view (`HANDED_TO_VIEW`), rows of the kind are found by GUID alone (`KIND_NEVER_MOVES`),
the run has not written the row yet (`BEFORE_WRITE`), the step reads the value only where the run keeps
the stored one (`KEPT_BY_RUN`), or only an APPLY or an admin's action reads it (`APPLY_ONLY`).
`P4kRunViewArchitectureTest` fails on a direct read outside the list and on one more use of a listed
one, and the list only shrinks. It sees the getters of names, keys, GUIDs, groups, manufacturers and
products, not every column and no query. `P4kRandomParityImportTest` guards what the list leaves open: it compares the preview
with the APPLY over small random stores and catalogues, three catalogues in a row per seed.

The name of a manufacturer, a ship type and a material is unique. A row takes a name another row
gives up earlier in the same run, and an APPLY writes the giving row first (`P4kReleasedNames`). A
name, class name or GUID another row gives up later in the run is free for the next run only.

A row that two P4K GUIDs would claim, or a P4K GUID that
two rows would claim (also two catalogue records sharing a name), is not resolved by the import:
the conflict goes to the review list (REQ-P4K-016) and the admin merges or splits; the import never
merges. A ship record a stored ship type already stands for is covered instead and opens no case
(REQ-P4K-050); an item row that belongs to another listed item is no candidate (REQ-P4K-054), and an
item row whose own SC Wiki UUID or class name names a free record moves to it (REQ-P4K-055). The
packagings of one commodity, as the three "SLAM" records, are one commodity (REQ-P4K-071), and a
commodity or resource-group row holding another listed record's GUID is no candidate
(REQ-P4K-072). The Wiki/UEX duplicate merge
(`ItemReconciliationService.mergeExisting`, ADR-0349) keeps the same rule: it never joins two items
with different P4K GUIDs but opens a `GUID_CONFLICT` case for each GUID and leaves both rows as they
are; a GUID only the retired row holds moves with all its P4K columns (`P4kItemParticipation`, the
admin's hide included) onto the survivor before the
retired row is archived; and a survivor with a P4K GUID, like a P4K-seeded one, keeps its name and
manufacturer against the UEX values. `p4k_uuid` becomes unique per kind in the
same release (V343): the migration first clears `p4k_uuid` on every row of a duplicate group, then
adds the unique index, and the next APPLY matches those rows again. The SC Wiki and UEX item syncs
take the same view of the key: they look a record's UUID up as `external_uuid`, then as the
`p4k_uuid` of a row without an `external_uuid` (`GameItemRepository.findBySourceUuid`), so a
P4K-seeded item gains its Wiki UUID instead of a second row.

**Acceptance**

- [x] A row matched by class name whose Wiki UUID differs from the P4K GUID ends with the P4K GUID
  as `p4k_uuid`, the Wiki UUID in `external_uuid` / `scwiki_uuid` and a report row of the
  mismatch.
- [x] Two rows claiming one P4K GUID produce a review case and keep their values.
- [x] An item row holding a departed GUID moves to the free record its class name names; one whose
  class names a record another row holds keeps its GUID.
- [x] The unique-constraint migration clears every duplicate group's `p4k_uuid`, then enforces
  uniqueness.
- [x] The Wiki/UEX duplicate merge refuses two different P4K GUIDs with a review case per GUID,
  moves a GUID only the retired row holds, and keeps a P4K-matched survivor's name.
- [x] A Wiki or UEX item sync of a P4K-seeded item's GUID writes onto that row and creates none.
- [x] A preview covers a ship edition and an item copy by the stored row without a GUID that their
  base or item matched earlier in the run, as the APPLY does, and reports the same rows.
- [x] A preview covers an item copy and a ship edition by the name their item or base takes
  earlier in the run, finds a commodity row under the name it takes, leaves the name a renamed
  manufacturer or a retired seeded ship gives up free, and reads a blueprint's output name off the
  name its item takes, as the APPLY does, and reports the same rows.
- [x] A preview reports the perk list whose reward is an item it would create as changed, as the
  APPLY does.
- [x] Of two new blueprints with one key, a preview adds the first and lists the other as a GUID
  conflict, it adds two new resource groups with one class name both, and it adds a new blueprint,
  category or group listed twice once, as the APPLY does. Of two groups naming each other as parent,
  both link the first only.
- [x] Over a catalogue with a changed manufacturer code, a ship twin, a departed twin, a moved GUID, a
  forced concept override and a pledge entry, a preview reports the rows of its APPLY with the same
  GUIDs, old and new values, and the same counts.
- [x] A preview that would rename, merge or hide a material opens the resource-group cases of its APPLY,
  also for one that returns to the catalogue without a group.
- [x] A preview names the resource, item and category of a blueprint as its run leaves them, and links a
  new shop, a new storage place and a renamed faction as its APPLY does.
- [x] Over random stores and catalogues with renamed, merged, new, dropped and repeated records, a
  preview reports the rows of its APPLY.
- [x] A row takes the name another row gives up in the same run.

**Enforced by:** `P4kIdentityCleanupTest`, `P4kRowIdsTest`, `P4kGameFactionImportTest`, `V343MigrationTest`, `ItemReconciliationServiceTest`,
`ScWikiItemSyncServiceBackfillTest`, `ScWikiItemSyncServiceClosureTest`, `UexItemSyncServiceTest`,
`P4kMergeConflictRecorderTest`, `P4kRowIndexTest`, `P4kItemParticipationTest`,
`P4kPreviewRunGuidImportTest`, `P4kPreviewLedKeysImportTest`, `P4kPreviewParityImportTest`,
`P4kPlaceParityImportTest`, `P4kRandomParityImportTest`, `P4kRunViewArchitectureTest` ·
**Code:** `P4kRowMatcher`, `P4kRowIndex`, `P4kImportContext`, `P4kPreviewKeys`, `P4kRunRows`,
`P4kRunShips`, `P4kReleasedNames`, `P4kKnownRows`, `P4kRowWriter`, `P4kItemParticipation`,
`P4kMergeConflictRecorder` ·
**ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md) · **Issues:** #3029

## Matching and seeding

### REQ-P4K-008 — the import matches and enriches; a record without a match creates nothing

For every kind the import enriches and reconciles the rows it matches; a catalogue record without a
match creates no row unless a kind's seeding rule below says so. The `seedNew` request parameter,
the `seed_new` column of `p4k_import_job`, the admin checkbox and the seeding code paths of the old
import are removed. Each run records the number of unmatched records per kind, and the change report
of the latest run that read the kind completely lists them by GUID (`UNMATCHED`, REQ-P4K-014), so
an admin can add a missing row by hand.

The kind-specific seeding rules are REQ-P4K-009 (items, ships), REQ-P4K-021 (manufacturers),
REQ-P4K-026 (commodities) and REQ-P4K-028 (blueprints).

**Acceptance**

- [x] An APPLY without the seeding checkbox creates no row of any kind and lists every unmatched
  record in the report.
- [x] The run's unmatched count per kind equals the number of `UNMATCHED` report rows it wrote; a
  later run that reads the kind completely replaces those rows and keeps the count (REQ-P4K-014).

**Enforced by:** `P4kImportServiceMatchOnlyTest`, `P4kChangeReportTest` · **ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md) · **Issues:** #2886

### REQ-P4K-009 — items and ships are seeded only when playable, behind a per-run checkbox

APPLY offers a per-run admin checkbox "create new items and ships", **off by default**; the preview
shows how many rows it would create. With it ticked, an unmatched item or ship is created only when
its `playability` is `player`:

- `ai` and `mission` are never created and only counted;
- `null` and `special` are **unclear**: the record goes on the review list (REQ-P4K-016) instead of
  being created; an unknown value reads as `null` (REQ-P4K-003). An unclear **item** goes there only
  when the catalogue shows a player can obtain it — a shop's item list names it, or a blueprint
  produces it; any other unclear item is only counted (ADR-0393);
- an item without a usable name — none, an unresolved key, or a placeholder such as
  `PH - hdh_boots_01_01_13` or `PLACEHOLDER - …` — is never created and only counted;
- an item of type `Module` whose `playability` is `null` or `special` is created as well, without a
  review case, when it has a usable name and fits an exchangeable slot of a ship whose
  `playability` is `player` (ADR-0393, last amendment). A slot is exchangeable when it is shown and
  not fixed (REQ-P4K-103), and an item fits it when the fit rule does not refuse it. A module with
  any other value, `ai` and `mission` among them, stays uncreated. While a run does not decide on a
  module, its stored row is neither hidden nor reviewed as one no rule would create (REQ-P4K-010,
  REQ-P4K-056). That is so for every module while the run does not state every loadout, or while the
  loadout of a player ship or the `playability` of a ship with a loadout cannot be read, and for one
  whose own `playability`, type or name cannot be read (REQ-P4K-003).

A created row is visible to members at once; items and ships carry no review flag of their own.

**Acceptance**

- [x] With the box ticked, a `player` ship is created; an `ai` and a `mission` ship are counted and
  not created; a `special` and a `null` ship each open a review case.
- [x] An unclear item opens a review case only once a blueprint or a shop makes it obtainable; an
  item without a usable name, placeholders included, is neither created nor reviewed.
- [x] Without the box, nothing is created and the preview still shows the would-be count.
- [x] A named `Module` without `playability` that fits a slot of a player ship is created without a
  case; one that fits no such slot is only counted.
- [x] A stored module stays shown and gets no case while its slot's port, the `playability` of the ship
  or its own `playability`, type or name cannot be read.

The box is the APPLY parameter `createItemsAndShips`; a preview counts as if it were ticked. A
created row has `source_systems = P4K`, and a created ship needs a name no ship holds yet.

**Enforced by:** `P4kImportServiceSeedingTest`, `P4kItemCaseRulesImportTest`,
`P4kModuleSeedingImportTest` · **Code:** `P4kItemSeeding`, `P4kFittingModules` · **ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md),
[ADR-0393](../adr/0393-p4k-item-cases-open-only-where-an-admin-can-decide.md) · **Issues:** #2886, #2897

### REQ-P4K-010 — rows an earlier seeding created are kept, and those no rule would create are reviewed

No row created by an earlier `seedNew` run is deleted or soft-deleted automatically, for any kind:
members may reference it in inventory, hangar or orders. Where the current seeding rule of its kind
would not create such a row, it goes on the review list and the admins decide (REQ-P4K-016); a
ship type nothing references retires itself instead (REQ-P4K-052), an item no member references
hides itself (REQ-P4K-056), and a commodity no member references hides itself or hands its P4K
identity to its twin (REQ-P4K-076). That commodity is the one seeded row an APPLY deletes: once its
twin holds its identity and no catalogue row references it.

**Acceptance**

- [x] A previously seeded `ai` ship is not stamped and opens a review case on the next APPLY.
- [x] A seeded commodity whose twin takes its identity and that nothing references is deleted;
  one a member references stays a case.

An earlier seeding is recognised by `source_systems = P4K` on `game_item`, `ship_type` and
`material`; `manufacturer` and `blueprint` carry no such marker, so their seeded rows are matched
like any other.

**Enforced by:** `P4kImportServiceSeedingTest`, `P4kMaterialLeftoversImportTest` · **ADR:** [ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md),
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md) · **Issues:** #2886

## Orphan sweep, change report and review

### REQ-P4K-011 — a complete kind sweeps the rows it no longer lists, on a valid census only

The sweep runs per kind on a **valid census**: the kind's `completeness` is `complete`, the run
carries at least one record of it, every record of it has a readable GUID, and no GUID occurs twice
within it. A record without a readable GUID makes the kind `partial` for the sweep, whichever kind it
is; a duplicate voids the census (each a `WARN`, and the sweep of that kind is skipped). It sets `p4k_deleted_at` only on rows with a
`p4k_uuid` that this run did not match; rows the P4K never knew (UEX-only, Wiki-only) are never
stamped. A `partial` kind is neither stamped nor cleared, and the report records "sweep skipped:
partial". A later match sets `p4k_deleted_at` back to `null` and the report lists the row as
`REAPPEARED`; the GUID stays, so no new row is created.

**What counts as complete.** A kind, and a value of the items with a completeness key of its own
(REQ-P4K-119), is complete when the export is complete and **every dataset it is built from is
available, holds at least one row and is listed in full**. The selection alone does not tell: p4kx
states `all` for a dataset without rows as well, for example when a patch renames the component type
it is read from. A dataset that is absent, unavailable or empty therefore removes nothing anywhere:
its kind is not swept, and no stored value is taken for one the game no longer states.

The sweep covers the five base kinds (items, ships, manufacturers, commodities, blueprints), the
two category tables (commodity categories from `resourceGroups`, REQ-P4K-025, and blueprint
categories from `blueprintCategories`, REQ-P4K-027), the starmap objects (REQ-P4K-034) and the shops
(REQ-P4K-042).

**Acceptance**

- [x] A complete kind stamps a P4K-known row it no longer lists and leaves a UEX-only row alone.
- [x] A kind with a repeated GUID, a record without a readable GUID, an empty kind and a partial kind
  each stamp nothing, and the report says why.
- [x] A record without a readable GUID leaves a hold of its kind standing.
- [x] A row the run keeps although the catalogue does not list it loses its attestations, whatever
  held the sweep back.
- [x] A stamped row matched again is cleared and reported `REAPPEARED`.
- [x] A dataset without a row, or one the export marks unavailable, leaves every kind built from
  it incomplete, whatever its selection says.

`P4kSweeper` runs after the reconcilers, in the APPLY's transaction; a preview computes the same
outcome from the GUIDs its rows would hold and writes nothing. What holds a sweep back is one verdict
(`P4kSweepVerdict`), which the blueprints of a covered item ask as well (REQ-P4K-028). A row whose GUID the catalogue lists is never stamped, also when the
import held it for review. The stamp goes through the entity, so the row's version and update time
move. Each kind's outcome is `p4k_import_run_kind.sweep` (`SWEPT`, `SKIPPED_PARTIAL`,
`SKIPPED_EMPTY`, `SKIPPED_DUPLICATE_GUID`, `SKIPPED_MASS_GUARD`) and, when skipped, a
`SWEEP_SKIPPED` report row with the kind's live P4K-known rows and the rows it would have stamped.

The starmap objects are the target `STARMAP_OBJECT`; their name is a game text, so a report row
names them by class name, and no other source lists them. The commodity categories are the target
`RESOURCE_GROUP` (`material_category`); no other source lists a resource group either. The blueprint
categories are the target `BLUEPRINT_CATEGORY` (`blueprint_category`), named by class name; no other
source lists them either.

The shops are the target `SHOP`, keyed by the name-based UUID of their `key`; a report row names a
shop by its entity name, and no other source lists them.

**Enforced by:** `P4kImportServiceSweepTest`, `P4kReducedCatalogueReaderTest` · **Code:** `P4kSweeper`, `P4kReducedCompleteness`, `P4kSweepTarget`,
`P4kSweepOutcome` · **ADR:** [ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md) · **Issues:** #2888

### REQ-P4K-012 — a sweep that would stamp more than 5 % of a kind needs the admin's confirmation

The preview shows per kind how many rows the sweep would stamp. When that exceeds **5 %** (a code
constant, not a property) of the kind's live P4K-known rows, those with a `p4k_uuid` that no earlier
sweep stamped, counted before the run writes a row, APPLY stamps that kind only when the admin
ticks a separate "apply marking anyway" box. Without it the import runs normally, only that kind's
sweep is skipped, and the report records it. Each override is an audit event
(`CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN`, REQ-P4K-046) with the number the dialog showed; rows that
took a new object over instead of being stamped (REQ-P4K-116) count in it and are named beside it. A
row an earlier sweep stamped counts in neither number.

**A held run does not make room for what it held back.** Once the guard held a kind back, the share
is taken of the smaller of two numbers: the live rows, and the rows the last APPLY that was held
measured against. So the rows a run adds never make room for a removal, neither in that run nor in the
next APPLY of the same catalogue. A hold is per kind and per table below, and it ends in two ways only:

- the admin applies with the box a preview that named the hold, whatever that run can judge;
- an APPLY without the box judges every stored row and removes no more than 5 % of the smaller number.

**The rows of a stamped owner do not count.** Item values, fire modes and the item rows of a shop stay
when the sweep stamps their item or shop. As stamped rows do for a kind, they count neither for the
share nor as rows a run must judge, so they keep no hold standing. They count again once the catalogue
lists the owner again; the run then writes them like those of any listed owner. When its record
matches no row because it is held for review, only the fire modes count and are written, since they
belong to the listed GUID. Stats and facts need a matched item: those of a held one stay uncounted
and as stored, without their attestation (REQ-P4K-085).

An APPLY judges every row of a kind when it can sweep the kind: not partial, not empty, no repeated
and no unreadable GUID. It judges every row of a table when it keeps none for another reason than the
guard. Such reasons are an owner it does not list, because the owners are partial or empty or because
the rows outlive their owner, and a list, a value or a listed ship's class name it cannot read.
Otherwise the hold and its number stand, and the report says so in one `SWEEP_SKIPPED` row of the reason `MASS_GUARD_HOLD_STANDS`. Such an APPLY
still removes, within the guard, what the list of a listed item no longer names. A value p4kx can
never read therefore keeps a hold until the admin uses the box.

Every APPLY reports the holds it leaves, so they are read from the `SWEEP_SKIPPED` rows of the newest
applied run, which no pruning removes: it deletes jobs and older `UNMATCHED` rows, never a run or its
other rows. The preview and the result list the holds they leave (`standingHolds`: kind, table and the
number). The APPLY dialog names each of them and shows the box whenever there is one, also when this
run itself holds nothing back.

**The box covers what the preview named, and nothing else.** The APPLY reads the stored result of its
preview: the kinds and tables that preview held back and the holds it listed as standing. With the box
it removes there past the guard and ends those holds, and each one the run could not judge is an audit
event of its own. What the preview did not name stays held and is reported.

**An outdated preview releases nothing.** A preview stores the newest applied run it was computed
against (`basedOnRunId`). When the APPLY finds another newest run, its numbers are no longer those the
admin saw: the run then holds as without the box, and its result says why
(`massGuardIgnored` = `PREVIEW_OUTDATED`). A result stored without that run counts as outdated once any
run was applied. The job list marks such a preview (`outdated`), and the APPLY dialog says so and does
not offer the box; the check inside the APPLY decides, under the lock it holds. A preview whose result
cannot be read releases nothing either (`PREVIEW_UNREADABLE`), and the server log warns. The page shows
the reason in the result panel, above the holds that stand.

**The box releases no more than the preview showed.** A merge, a correction or an assigned review
case can add rows a run would remove without any run in between. So a named kind or table is let go
only while its removal is not larger than the number the preview showed; for a hold the preview only
listed as standing that number is 0. A larger removal stays held, the other named ones are still
released, and the result says so (`massGuardIgnored` = `REMOVAL_GREW`). Both conditions hold
together: the same newest run, and no larger removal. The pledge dataset is also held for too many
new marks (REQ-P4K-087); the preview shows no number for them, and the same file and the same newest
run bound them.

While the smaller number counts, the preview and the
result name it with a note and the stored number beside it, and the row's reason is
`SKIPPED_MASS_GUARD_HELD_BASE`. A preview measures and reports as the APPLY does.

**Acceptance**

- [x] With 6 % to stamp and no box, the kind is matched and updated but not swept; the report says
  "sweep skipped: mass guard".
- [x] With the box, the kind is swept and one audit event names the kind, the count and the share.
- [x] 5 % exactly sweeps without the box.
- [x] Rows an earlier sweep stamped do not count: 2 of 21 live rows hold the kind back, however many
  stamped rows it keeps.
- [x] The same guard and the same box hold for each table below; a table whose rows were kept is
  one `SWEEP_SKIPPED` row in the preview and in the APPLY's report.
- [x] A loadout tree, a paint's ship link, a shop's item row and a ship variant the guard holds stay
  without their attestation; with the box they go, and the audit event names their kind.
- [x] The rows a run adds itself do not count: a preview and the APPLY of the same file decide and
  report alike.
- [x] A second APPLY of a held catalogue is held again and reports the same, also when the first one
  added rows, a partial run came in between or the jobs were pruned.
- [x] The hold of a table outlives an APPLY with partial items, with an empty item dataset, with an
  unreadable list or value of a listed item and with rows whose item is not listed; the report names
  the hold, and the next complete catalogue is held against the same number.
- [x] An APPLY with partial items still removes the rows a listed item's list no longer names.
- [x] The hold of item values, fire modes and shop rows ends once the sweep stamped the owners of the
  rows nobody can judge; a preview counts the rows of a relisted owner as its APPLY does.
- [x] A listed ship whose class name cannot be read or is repeated keeps its stored variant.
- [x] With the box, an APPLY of a preview releases nothing once a run was applied since, for a
  kind and for a table, whether the preview named it or not; the result names the reason. Without a
  run in between the box releases what the preview named.
- [x] Without a run in between, a kind and a table whose removal has become larger than the preview
  showed stay held, and the result names that reason; one that has not is released.
- [x] The dialog of an outdated preview says so and offers no box; the result panel lists the holds
  that stand.
- [x] An APPLY with the box ends the hold also when it cannot judge every row, and so does one that
  judges every row and removes at most 5 % of the smaller number; the next run measures against the
  live rows again.
- [x] A held kind or table does not change what another one is measured against.
- [x] The dialog shows the box and names the hold when a hold merely stands; an APPLY with the box
  records each hold it ended, of a kind and of a table.

**Tables only the import writes.** What a run removes from such a table is guarded like a kind, per
table with the share of that table's rows, and the result lists each table beside the kinds:

| Table | Name in the report | Counted |
| --- | --- | --- |
| Blueprint stat base values (REQ-P4K-030) | `itemStats` | the P4K values |
| Fire modes (REQ-P4K-030) | `weaponModes` | the entries |
| Item facts (REQ-P4K-111) | `itemFacts` | the facts but the vehicle armour's |
| Vehicle armour facts (REQ-P4K-111) | `vehicleArmor` | the facts of that group |
| Default mounts (REQ-P4K-084) | `defaultMounts` | the rows per item and vehicle |
| Declared ports (REQ-P4K-112) | `itemPorts` | the ports |
| Values of REQ-P4K-100, 102, 105 and 119 | their completeness key | one row per item |
| Ship loadouts (REQ-P4K-040) | `loadouts` | the trees |
| Item loadouts (REQ-P4K-101) | `itemLoadouts` | the trees |
| Paints of the ships (REQ-P4K-041) | `paints` | the links of paint and ship |
| Item lists of the shops (REQ-P4K-044) | `shopItems` | the rows per shop and item |
| Ship variants (REQ-P4K-032) | `shipVariants` | the variants |

The report files ship loadouts and variants under the kind `SHIP`, shop items under `SHOP` and every
other table under `ITEM`. A link an owner's readable list no longer names goes while the owner's
kind is not complete, since the list itself is stated; the links of owners the catalogue does not
list stay then, the report names the table as skipped (`partial` or empty) and a hold of it stands.
The owners are the paints, the shops and the ships; a catalogue without any ship variant counts as
empty for the variants, and one without a shop still reports the item lists.

Every stored row the catalogue no longer lists counts, whatever else changes in its list; only the
value, entry or row that a correction itself removes is neither counted nor held back (REQ-P4K-092).
The rows of a list are compared by key, and rows of one key by their number: of two stored entries
with one key, a catalogue that lists one leaves one vanished row. A table the guard holds still takes
changed and new values. The rows it keeps stand in their list behind the written ones of the same
key, lose their attestation (REQ-P4K-085), and a second APPLY of the same catalogue changes nothing
and reports the same.

The box is the APPLY parameter `overrideMassGuard`, stored on the job (`override_mass_guard`); the
audit event's subject is the run, its details `kind`, for a table also `dataset`, then `count` and
`sharePercent`, or for a hold the box ended without the run judging it `endedHoldOf`, the number the
hold measured against. A box that did not count is no such event; `CATALOGUE_P4K_APPLIED` then
carries `massGuardIgnored` with the reason.

**Enforced by:** `P4kImportServiceSweepTest`, `P4kImportReportControllerMvcTest`,
`P4kTableSweepTest`, `P4kItemValueGuardImportTest`, `P4kDefaultMountImportTest`,
`P4kItemPortImportTest`, `P4kLoadoutValueImportTest`, `P4kLinkGuardImportTest`,
`P4kMassGuardImportTest`, `P4kMassGuardReleaseTest`, `P4kTableHoldImportTest`, `P4kSweeperTest`,
`P4kImportJobRunnerTest`, `P4kImportJobMapperTest`, `P4kImportResultDtoTest`,
`catalogue-admin.test.mjs` · **Code:** `P4kMassGuard`,
`P4kMassGuardRelease`, `P4kMassGuardHistory`, `P4kSweeper`, `P4kTableSweep` · **ADR:**
[ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md) · **Issues:** #2888, #2901

### REQ-P4K-013 — a row the P4K stamped leaves every picker and keeps its references

A row with `p4k_deleted_at` set drops out of every picker and search used to create a new
reference. Existing references (inventory, hangar, job orders, missions) stay and show a "no longer
in the game" notice; nothing is deleted. The P4K stamp wins over UEX and the Wiki: a stamped row is
hidden even while UEX or the Wiki still list it as live, and the report flags that case ("VANISHED,
still live in UEX/Wiki"). The other sources' markers stay independent, and UEX stays leading for
prices and terminals.

**Acceptance**

- [x] A stamped item is absent from the item pickers and searches; an inventory row referencing it
  still renders, with the notice.
- [x] A stamped ship that UEX still lists is hidden and reported with the "still live" flag.
- [x] A write that sets a retired game item on an entry, or keeps one on an entry it edits, is
  refused with `400` and code `CATALOGUE_ITEM_RETIRED`; reading, listing and deleting the entry
  still work.
- [x] A write that sets a retired blueprint on an item-order line by its id, or keeps one on a line
  it edits, is refused with `400` and code `CATALOGUE_BLUEPRINT_RETIRED`.
- [x] An exchange write that would book a retired game item in is refused per op as `rejected`
  `ITEM_RETIRED`; a fall, and a move the batch's falls cover, still apply.
- [x] A Lager book-in of a material the material pickers do not offer is refused with `400` and
  code `CATALOGUE_MATERIAL_RETIRED`; an exchange write that would book one in is refused per op as
  `rejected` `MATERIAL_RETIRED`, while a fall and a covered move still apply.

A row is retired when `p4k_deleted_at` (the sweep) or `p4k_hidden_at` (a hide, REQ-P4K-016) is
set. The pickers that filter it: the Lager, Materialbörse and item-order item pickers
(`GameItemRepository.findStockable`, `findStockedWithoutBlueprint`,
`BlueprintRepository.findOrderableItems`), the blueprint pickers,
the ship-type, manufacturer and material pickers and searches; the ship-type pickers also leave
out a ship type the P4K never matched (REQ-P4K-080). A game item an admin hid as not
obtainable leaves the same item pickers and is refused on the same writes, without being retired
(REQ-P4K-048). A blueprint recipe leaves the product
search, the product-key resolution of a new personal blueprint, default blueprint, Materialbörse
offer or request, the name and Wiki-key matches of the imports and the exchange's catalogue
resolution (`BlueprintRepository.findOfferableProductRows`, `findExchangeKeyRows`); an owned
product's recipe, its craftability, a product-key upgrade and the output item of an existing
exchange item still read it (`findActiveProductRows`, `findActiveIdNameRows`); there a live recipe
of the product represents it before a retired one, and the variant count counts only the recipes of
the representative's liveness. The notice is `noLongerInGame` on
`InventoryGameItemReferenceDto`, `GameItemReferenceDto` and `ShipTypeDto`, shown in the Lager, the
hangar, the job-order items, handovers and item collection, and the mission units.

**The backend refuses a retired game item on every write.** A create or edit that sets a retired
item, or edits an entry that keeps one, answers `400` with code `CATALOGUE_ITEM_RETIRED` and the
property `gameItemId`, and writes nothing; the user picks another item. This covers a Lager item
stock booked in (REQ-INV-029), a minimum stock level set or changed (REQ-INV-067), a need raised or
edited (REQ-SUP-003), a donation pledged or recorded (REQ-SUP-007, REQ-SUP-011), an item-order line
added or edited (REQ-ORDERS-032), a trade deal created or edited for a need (REQ-PUR-007) and a
Materialbörse item offer or request named by its catalogue row (REQ-MARKET-012, REQ-MARKET-014,
REQ-MARKET-015). Reads,
lists, deletes, withdrawals and the state changes of an existing entry (pause, resume, receive,
decline) stay open. Every such write resolves the item through `SelectableGameItems` in
`catalogue.api`, which refuses an item that is not `GameItem#isSelectable()`; an item-order line
reads the same rule from its write facts (`BlueprintRepository.findItemOrderDirectItems`,
`findItemOrderRetainedItems`). The item pickers and those facts concatenate
`SelectableGameItemJpql.SELECTABLE_ITEM`, its query form; the other JPQL queries that keep only
listed items and recipes concatenate `P4kRetirementJpql`, the query form of
`P4kKeyedRow.isP4kRetired()`. The frontend shows `error.catalogue.itemRetired` for the code
(`krtFetch.catalogueRetiredMessage`), a wording that names both causes.

The exchange refuses the same per op, with the change-result reason `ITEM_RETIRED` instead of a
`400`: an org-stock `book-in` of a retired item (REQ-XCH-045), and a stock `set-quantity` that
raises a retired item's lot beyond what the batch's falls of that item cover (REQ-XCH-016), so a
move or stolen marking of held stock still applies. Falls, shares, unshares and the ops on an
existing org-stock entry stay open. Both resolve the lot through `ExchangeLotCatalogue`, whose entry
reports the retirement.

**Stock of a material the pickers do not offer is not booked in either.** A material is selectable
while `Material#isSelectable()` holds, the Java form of `SelectableMaterialJpql.SELECTABLE_MATERIAL`:
it is visible, neither swept nor hidden through a review case, and not hidden as a commodity no game
source knows (REQ-P4K-075). A Lager book-in of another material (REQ-INV-029) resolves it through
`SelectableMaterials` in `catalogue.api` and answers `400` with code `CATALOGUE_MATERIAL_RETIRED` and
the property `materialId`, writing nothing; the frontend shows `error.catalogue.materialRetired`
through the same `krtFetch.catalogueRetiredMessage`. The exchange refuses a rise of such a material's
lot and an org-stock `book-in` of it as `rejected` `MATERIAL_RETIRED`, by the same rules and the same
cover as a retired item (`ExchangeRetiredStockCover`); falls, moves, shares and unshares stay open.
The other writes that name a material (needs, donations, stock levels, trade deals, the
Materialbörse, job orders and refinery stores) do not check it.

**The backend refuses a retired blueprint the same way.** The one write that names a blueprint by
its id, an item-order line added or edited (REQ-ORDERS-032), resolves it through
`SelectableBlueprints` in `catalogue.api` and answers `400` with code `CATALOGUE_BLUEPRINT_RETIRED`
and the property `blueprintId`, also when the edited line keeps it; the user picks another
blueprint of the item. The frontend shows `error.catalogue.blueprintRetired`. The writes that name a
blueprint by product key (a personal or default blueprint, a Materialbörse offer or request, the
exchange's blueprint changes) already resolve only offerable products, so a product whose recipes
are all retired answers as unknown there.

**Enforced by:** `P4kStampedRowVisibilityTest`, `JobOrderItemDetailRenderTest`,
`SelectableGameItemsTest`, `SelectableMaterialsTest`, `SelectableBlueprintsTest`, `StockLevelIntegrationTest`, `SupplyNeedServiceTest`,
`SupplyDonationServiceTest`, `JobOrderItemServiceTest`, `InventoryItemServiceTest`,
`PurchasingDealServiceTest`, `MaterialExchangeServiceTest`, `GlobalExceptionHandlerTest` (frontend),
`krt-fetch-read.test.mjs`, `ExchangeStockWriteControllerTest`, `ExchangeOrgStockWriteControllerTest`,
`ExchangeGoldenAnswerTest` (ingest)
· **ADR:** [ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md) · **Issues:** #2888

### REQ-P4K-014 — every run keeps a change report, and only its unmatched list is replaced

`p4k_import_change` references `p4k_import_run` and holds one row per change: kind, GUID, change
type, field name, old value, new value, and the record's `class_name`, `name_en` and
`record_path`. The change types:

- `ADDED`, `VANISHED`, `REAPPEARED`, compared by GUID;
- `CHANGED`, old → new, only for the fields the import writes; the old value is read from the row
  before it is overwritten, so no catalogue snapshot is kept;
- `UNMATCHED`: one row per catalogue record with no Basetool row, with GUID, `className`, `name.en`
  and `recordPath`;
- `REVIEW`: a review case this run found (REQ-P4K-016).

The report also records skipped sweeps (partial, void census, mass guard), the identity mismatches
of REQ-P4K-007, the unknown closed-set values per field (REQ-P4K-003), each concept-ship override
that contradicts the run's result (`CONCEPT_OVERRIDE_CONTRADICTED`, REQ-P4K-081), each blueprint
conflict of a covered item (`BLUEPRINT_CONFLICT`, REQ-P4K-028) and each
disagreement the area rules route to it. `external_sync_report` receives only the run summary.
Report rows hold identifiers, short names and fact values only, never a game text.

Report rows are never pruned, with one exception: the `UNMATCHED` rows of a kind describe the
catalogue's state rather than a change, and every run that reads the kind completely lists them all
again. Such an APPLY drops the `UNMATCHED` rows of that kind that every other run wrote, in its own
transaction, so a kind's unmatched list is the one of the latest run that read it completely; a
partial kind replaces nothing. `V517` applied the rule to the runs before it. The run's counts in
`p4k_import_run_kind` stay, the report panel says that only the latest complete run lists the
unmatched entries, and `CATALOGUE_P4K_APPLIED` records the number of rows dropped as
`unmatchedRowsDropped`. Before the rule, the same ~13 000 rows came with every APPLY and the
report grew by about 5 MB per run (2026-12-18, REQ-DATA-016).

**Acceptance**

- [x] A run that renames an item, adds a ship and vanishes a blueprint writes one `CHANGED`, one
  `ADDED` and one `VANISHED` row with the right old and new values.
- [x] No report row holds a `description` or `displayType` value.
- [x] A later APPLY drops an earlier run's `UNMATCHED` rows of the kinds it read completely, and
  keeps every other row of that run.
- [x] `V517` keeps a kind's `UNMATCHED` rows only under the latest run that read the kind
  completely.

A `CHANGED` row names the column the import wrote (`class_name`, `manufacturer_id`, `mass`,
`name_key`, …); a game-text column (`description_en`, `description_de`, `description`) is logged
by name with both values `null`. An item's rename shows as its `name` and its `name_key`.
`position` keeps the order the run found its rows in, and `still_live_elsewhere` carries the
"still live in UEX/Wiki" flag of a `VANISHED` row. A row of the pledge dataset names the step that
found its ship type in `match_key` (`RSI_ID`, `SLUG`, `STORE_NAME`, REQ-P4K-087).

**Enforced by:** `P4kChangeReportTest`, `V517P4kUnmatchedRowsMigrationTest` · **Code:** `P4kImportReport`, `P4kRowWriter`, `P4kImportRecorder` · **ADR:** [ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md) · **Issues:** #2888

### REQ-P4K-015 — the admin page lists the runs and shows each report, the preview included

`/admin/p4k-import` lists the applied runs (Build, time, admin, counts per kind). Opening a run shows
its report, filterable by kind and change type, paginated and updated in place via `krtFetch`
(REQ-FE-001…010). The sync-reports page gets a P4K tab. A PREVIEW computes the same report and shows
it on the job without writing `p4k_import_run` or `p4k_import_change`; the preview expires with the
job after 7 days. The job holds the starting admin's id (`created_by`) and is pruned 7 days after it
was created (`P4kImportJobService.pruneOldJobs`); the privacy policy names that window in section 18.
The report and run history use the shared list panel for headings, filters,
results and pagination (REQ-UI-028).

**Acceptance**

- [x] Filtering a run's report by kind and change type, and paging it, swaps the list without a
  page reload.
- [x] A preview job shows the report it would write; after APPLY the run shows the same rows.

The run list is `GET /api/v1/catalog/admin/import/p4k/runs`, a run's report
`GET …/runs/{id}/changes` and a preview's `GET …/jobs/{id}/changes`, both filtered by `kind` and
`type`; the page proxies them under `/admin/p4k-import` and names each run's admin. A preview's
report is stored gzipped beside its upload (`p4k_import_job_payload.preview_report`). A preview
computes as if "create new items and ships" were ticked and without the mass-guard override, so
an APPLY with other choices writes other rows. The P4K tab of the sync-reports page comes with the
Wiki/UEX reconciliation hardening (#3053).

**Enforced by:** `AdminP4kImportPageControllerMvcTest`, `P4kImportReportControllerMvcTest`,
`P4kChangeReportTest`, `P4kImportReportE2eTest` · **ADR:** [ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md) · **Issues:** #2888

### REQ-P4K-016 — a review case is a lasting status on the row, resolved as keep or hide

The review list is a status on the case (`open` / `reviewed`), not a per-run copy: `p4k_review_case`
holds one case per kind, GUID and reason, with the run that found it first and last. Each run sets newly
found cases to `open` and logs them as `REVIEW` in its report; a case an admin closed (keep, hide,
assign) is neither counted nor logged again, so the report and the open list agree.
`/admin/p4k-import` lists the open cases. A case arises from:

- a row an earlier seeding created that no current rule would create (REQ-P4K-010);
- an unmatched item or ship of unclear playability (REQ-P4K-009);
- a manufacturer name conflict (REQ-P4K-020, REQ-P4K-021) and a GUID conflict (REQ-P4K-007); an
  APPLY settles the ship cases (REQ-P4K-050) and the item cases itself: an open case of a GUID,
  conflict, seeded row or unclear playability that the run no longer raises closes as `RESOLVED`,
  one it raises again reopens, and a partial kind settles only the GUIDs it lists (ADR-0393); the
  commodity cases `GUID_CONFLICT`, `SEEDED_NOT_CREATABLE`, `RESOURCE_JOIN_NONE` and
  `RESOURCE_JOIN_SEVERAL` and the resource-group `GUID_CONFLICT` settle the same way after their
  pass (ADR-0396), and a leftover material nothing references is retired before that pass instead
  of opening a case where nothing is left to decide (REQ-P4K-076…078);
- a starmap link and a shop link that is ambiguous or not found (REQ-P4K-035, REQ-P4K-043), unless
  the case could settle nothing (REQ-P4K-060): a row without a game counterpart, a terminal, an
  orbit, a POI or outpost whose link feeds nothing, a shop without a place, without an item list or
  without a free terminal around it opens none;
- a blueprint ingredient's `resourceGuid` or a `refinedSubtypeGuid` that joins no commodity or
  several (REQ-P4K-024);
- a material the game files know without a resource group after an APPLY, resolved by assigning
  a group (REQ-P4K-025, REQ-P4K-074);
- a personal-blueprint row that resolves to no produced-item GUID or to several (REQ-P4K-029);
- a pledge-dataset entry that finds several rows, a row holding a playable ship's GUID or a retired
  row, or that cannot create its type (REQ-P4K-087); such a case is resolved as keep only;
- a starmap object of an offered storage place that left the game, or at which the game no longer
  offers player storage (REQ-P4K-088), which an APPLY settles itself; its hide hides the places, not the
  object;
- a correction whose value the export now carries, whose raw value changed or whose path reaches
  nothing (REQ-P4K-094), resolved as keep or lift (REQ-P4K-095);
- a curator's correction whose value differs from scmdb's on the same address, resolved as keep or
  lift; an scmdb entry that maps onto nothing, or a disabled scmdb address whose value scmdb
  changed, resolved as keep only (REQ-P4K-098, REQ-P4K-099).

An admin resolves a case as **keep** or **hide**. Hide works like the P4K stamp (REQ-P4K-013): the
row leaves the pickers and its references stay. A hide is an admin decision a later match never
lifts. The row records who resolved the case and when, and each resolution is an audit event
(REQ-P4K-046).

**Acceptance**

- [x] A case found by two runs is one open case, logged as `REVIEW` in both reports.
- [x] A case an admin kept is not logged or counted by the next APPLY or preview.
- [x] "Hide" removes the row from the pickers; the next APPLY that matches it leaves it hidden.
- [x] The resolution stores the admin and the time and writes one audit event.
- [x] An APPLY closes the item cases it no longer raises and leaves an admin's decision; a refused
  duplicate merge opens its closed case again.
- [x] An APPLY closes a commodity `GUID_CONFLICT` it no longer raises.
- [x] An APPLY closes the `SEEDED_NOT_CREATABLE` case of a seeded commodity it retires, and the
  `GUID_CONFLICT` case of a name an admin twin gave up.

`p4k_review_case` holds `status` (`OPEN`, `REVIEWED`), `resolution` (`KEEP`, `HIDE`),
`resolved_by` and `resolved_at`; a resolution echoes the case version (`409` when stale), and a
resolved case is never resolved again. A resolution takes the `SyncCoordinator` lock an APPLY and
the Wiki and UEX syncs hold for its whole transaction, without waiting: while one of them runs it
is refused with `409`, so it never writes a row beside them. An `ASSIGN` of a missing group whose
material no longer exists is refused and leaves the case open. A hide stamps `p4k_hidden_at` on
the row. A GUID conflict
between two rows, such as one the SC Wiki / UEX duplicate merge refuses (`P4kMergeConflictRecorder`),
is one case per GUID about the row holding it, naming the row it collides with in `other_row_id`;
the merge opens such a case again when an APPLY closed it.
A hide and an assignment evict the P4K-written caches after the commit and publish the global
`CATALOGUE` event, as a committed APPLY does (REQ-DATA-011, `P4kCatalogueChange`).
`/admin/p4k-import` reloads the resource groups and materials a case can assign after an APPLY,
before it renders the cases again, so a case an APPLY opened offers what that APPLY created; a
resolution alone reloads only the cases, whose pickers share the options read once. A resolution
announces the `catalogue-admin` room's `review` section and an APPLY its `runs` and `review`
sections, so a peer admin's open import page reloads its cases, its run history and its import-due
banner in place (`CatalogueAdminLiveSync`, REQ-FE-015); a finished PREVIEW reloads none of them. A
hide of an item also announces the room's `items` section in the same frame, so an open admin items
page drops the item (REQ-P4K-048); the frame goes out after the commit, never for a rolled-back
resolution. A list that shrank below the page it shows reloads its last page.

**Enforced by:** `P4kReviewServiceTest`, `P4kItemCaseRulesImportTest`, `P4kCommodityRulesImportTest`,
`P4kMaterialLeftoversImportTest`, `P4kMergeConflictRecorderTest`,
`P4kCatalogueChangeTest`, `CatalogueAdminLiveSyncTest`, `P4kReviewItemsLiveSyncTest`,
`frontend/scripts/catalogue-admin.test.mjs`, `AdminP4kImportPageControllerMvcTest`,
`P4kImportReportControllerMvcTest`, `P4kImportReportE2eTest` · **Code:** `P4kReviewService` · **ADR:**
[ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md) · **Issues:** #2886, #2888

## Items

### REQ-P4K-017 — the P4K leads a game item's attributes, and the SC Wiki fills only its gaps

On a matched `game_item` the import writes `type`, `sub_type`, `size`, `grade` (REQ-P4K-018),
`item_class` (REQ-P4K-019), `mass`, the manufacturer (by `manufacturerGuid`), `name`, `name_de` and
the name keys. The SC Wiki item sync writes these columns only where the P4K value is `null`; a Wiki
value that differs from a P4K value goes to `external_sync_report` and the P4K value stays. Columns
the catalogue does not carry keep their source: the dimensions stay with the Wiki, the UEX category
and every price or terminal field with UEX. The admin acts on a disagreement at its source; there is
no override column and no review status for item disagreements.

**The canonical `name`** follows the same order: the import writes it on every matched row whose
catalogue carries a real name (`p4k_name` set); the Wiki item sync writes it on a row whose
`p4k_name` is `null` and only from a name that holds text, no markup and no marker of the game files
(REQ-P4K-121); UEX writes it only on a row with no name, or one that neither the P4K
(`p4k_name` set) nor a live Wiki record (a usable `scwiki_name`, `scwiki_deleted_at` null) names. Each
source keeps its own copy in `p4k_name` / `scwiki_name` / `uex_name`. UEX lists some items twice
under one UUID, with a wrong name on the second id, so a UEX name never replaces an archive or Wiki
name. The Wiki/UEX duplicate merge applies the same rule to the survivor.

**Acceptance**

- [x] A UEX sync of id 5277 ("Breakneck S4 Gatling") leaves `BEHR_BallisticGatling_S6` named
  "AD6B Ballistic Gatling" when the Wiki or the P4K names it so; `uex_name` keeps the UEX value.
- [x] A Wiki sync renames a UEX-named `BEHR_LaserCannon_S3` to "M5A Cannon"; the
  `BEHR_LaserCannon_S3_CleanAir` variant keeps its own Wiki name "M5A Cannon Defense Division".
- [x] A P4K APPLY replaces a matched item's stale name with the catalogue name and leaves it alone
  for a placeholder.
- [x] A P4K `size` 2 survives a Wiki sync that serves `size` 3, and the disagreement is reported.
- [x] A Wiki `mass` is written where the P4K `mass` is `null`.
- [x] A P4K APPLY leaves `dimension_x/y/z` and the UEX category alone.

The P4K's own value of each attribute is kept in a column of its own (`p4k_name`,
`p4k_manufacturer_id`, `p4k_type`, `p4k_sub_type`, `p4k_size`, `p4k_grade_raw`, `p4k_item_class`,
`p4k_mass`; V346), mirrored by every APPLY, a `null` included. V346 fills `p4k_name`,
`p4k_manufacturer_id` and `p4k_mass` from the displayed columns on a P4K-seeded row, and `p4k_name`
on every other row an earlier import matched (`p4k_synced_at`). The displayed columns are `name`,
`manufacturer_id`, `wiki_type`, `wiki_sub_type`, `size_class`, `grade`, `item_class` and `mass`; an
APPLY overwrites one only with a non-null P4K value, so a P4K value that turns `null` leaves the
displayed value for the Wiki to refresh. "The P4K value is `null`" means the `p4k_*` column is
`null`; for the grade it is the letter `p4k_type` and `p4k_grade_raw` map to. UEX writes the
manufacturer only while `p4k_manufacturer_id` is `null`, and the Wiki/UEX duplicate merge carries the `p4k_*` columns with the GUID onto the survivor, where they lead. A
disagreement is the sync-report event `P4K_DISAGREEMENT` with `column=…;stored=…;source=…`; strings
compare ignoring case. A matched row is not rewritten when its values already agree, and a preview
writes nothing. The import writes `name_de` by REQ-P4K-023. The descriptions stay with the Wiki:
the import fills `description_en` / `_de` only where they are empty or blank, and the Wiki writes a
locale only when it carries a non-blank text, so a locale the Wiki lacks keeps the P4K's text.

**Enforced by:** `P4kItemPrecedenceTest`, `GameItemNamePrecedenceTest`, `ScWikiItemFieldWriterTest`,
`UexItemSyncServiceTest`, `ItemReconciliationServiceTest`, `V346MigrationTest` · **Code:**
`P4kItemReconciler`, `P4kItemValues`, `GameItemNamePrecedence`, `ScWikiItemFieldWriter` · **ADR:** [ADR-0337](../adr/0337-the-p4k-catalogue-leads-a-game-items-attributes-and-the-sc-wiki-fills-gaps.md)
(supersedes [ADR-0283](../adr/0283-a-game-items-size-grade-and-class-come-from-the-sc-wiki-only.md); replaces REQ-DATA-024) · **Issues:** #2889, #3062

### REQ-P4K-018 — the grade letter comes from the integer for five component types only, and the raw integer is kept

The catalogue carries the raw DataForge `grade` integer. The import maps **1 → A, 2 → B, 3 → C,
4 → D** only for the item `type`s `Cooler`, `PowerPlant`, `QuantumDrive`, `Radar` and `Shield`.
Everywhere else the P4K grade counts as `null` for the letter column, so the Wiki fills it. The
import never reads the `Grade:` line of a description (a game text).

The contract names 19 grade-1 items whose `Grade:` line disagrees with the integer only by type,
not by GUID or class name, so the import cannot single them out. Seven are of an unmapped type
(`JumpDrive`, `QuantumInterdictionGenerator`, `Misc`, `WeaponMining`) and get no letter from the
P4K. The others (a `Radar`, two `Cooler`s, and those of the nine ship-specific `Bespoke`
components whose type is one of the five) map like their type, to `A`; a differing Wiki letter is
reported as a disagreement (REQ-P4K-017).

A nullable `p4k_grade_raw` stores the integer for every matched item, whatever its type. It is a
fact value, may reach the exchange, and has no UI. A value outside 1–4 (5 to 7 on
`WeaponAttachment`, anything higher) leaves the letter `null`, keeps the raw value and counts in
`basetool_catalogue_item_grade_unknown_total`.

**Acceptance**

- [x] A `Shield` of grade 3 stores `C` and `p4k_grade_raw` 3; a `WeaponPersonal` of grade 1 stores
  no letter from the P4K and `p4k_grade_raw` 1.
- [x] A grade-1 item of an unmapped type the contract lists among the 19 (`JumpDrive`,
  `QuantumInterdictionGenerator`, `Misc`, `WeaponMining`) stores no letter from the P4K.
- [x] A grade 6 counts once in the unknown-grade counter and keeps `p4k_grade_raw` 6.

An unknown grade is also an `UNKNOWN_VALUE` row of the change report (field `grade`); the counter
moves on an APPLY only, once per matched item.

**Enforced by:** `P4kGradeMappingTest`, `P4kItemPrecedenceTest`, `ScWikiItemFieldWriterTest` ·
**Code:** `P4kGradeMapping` · **ADR:** [ADR-0337](../adr/0337-the-p4k-catalogue-leads-a-game-items-attributes-and-the-sc-wiki-fills-gaps.md) · **Issues:** #2889

### REQ-P4K-019 — an item's class comes from the P4K, a `null` never clears it, and an unknown value is counted

`itemClass` maps to `ShipComponentClass` as REQ-DATA-024 described for the Wiki (trimmed,
case-insensitive, the CHECK constraint `ck_game_item_item_class`). A `null` `itemClass` (an FPS
weapon, an item without the line) never clears a stored class; the Wiki fills it. An unknown value is
stored as no class, logged once per value and counted in
`basetool_catalogue_item_class_unknown_total`. The share of `null` per run is a gauge of the P4K
import monitoring.

**Acceptance**

- [x] `"Military"` stores `MILITARY`; a `null` leaves a stored `STEALTH` in place.
- [x] An unknown value stores no class and increments the counter once per item.

"Stored as no class" means `p4k_item_class` stays `null`, so a stored class stays and the Wiki
fills it. An unknown class is also an `UNKNOWN_VALUE` row of the change report (field
`itemClass`); the counter and the log line move on an APPLY only. `ItemClassResolver` serves both
sources. `p4k_item_class` carries the CHECK `ck_game_item_p4k_item_class`.

**Enforced by:** `P4kItemPrecedenceTest`, `ShipComponentClassTest`, `ScWikiItemFieldWriterTest` ·
**Code:** `ItemClassResolver` · **ADR:** [ADR-0337](../adr/0337-the-p4k-catalogue-leads-a-game-items-attributes-and-the-sc-wiki-fills-gaps.md) ·
**Issues:** #2889

### REQ-P4K-048 — an admin hides an item as not obtainable in the game and offers it again

The catalogue lists every player item of the game files, also items that cannot be obtained in the
game yet (REQ-P4K-009). An admin hides such an item on `/admin/items` and offers it again there. The
decision is the item's own state, `game_item.unobtainable_since`: no APPLY, sweep, Wiki or UEX sync
and no duplicate merge writes it, and it is no P4K retirement (REQ-P4K-013).

A hidden item:

- leaves every item picker: the Lager picker (`findStockable`), the item-order picker
  (`findOrderableItems`) and the Materialbörse item pickers — the stocked items without a blueprint
  (`findStockedWithoutBlueprint`) and the blueprint-product search, which also backs the personal
  and default blueprint pickers;
- is refused on every write that names it by id like a retired item (REQ-P4K-013): `400` with code
  `CATALOGUE_ITEM_RETIRED`, an edit that keeps it included;
- keeps its existing references, which show no notice; reads, lists, deletes, withdrawals and the
  state changes of an existing entry stay open, and its minimum stock levels stay listed.

The exchange's book-ins (REQ-XCH-045), the blueprint imports and the writes that name a blueprint
product by key are not refused: they carry observed game data or follow the blueprint
(ADR-0373).

**Acceptance**

- [x] A hidden item leaves the Lager, item-order and blueprint-product pickers; offered again, it is
  back.
- [x] A write that sets a hidden item, or edits an entry that keeps one, answers `400` with code
  `CATALOGUE_ITEM_RETIRED`; the entry stays listed and can be removed.
- [x] A hide and an offer-again write one `CATALOGUE_GAME_ITEM_OBTAINABILITY_CHANGED` event each;
  repeating either writes none.
- [x] A change while an APPLY or a Wiki or UEX sync holds the catalogue is refused with `409` and
  writes nothing.
- [x] The admin page swaps the changed row in place and reloads its list on a peer admin's change.
- [x] An APPLY that wrote an item reloads an open items page once after its commit; an APPLY that
  wrote none does not.
- [x] A P4K review that hides an item reloads an open items page once after its commit; a keep, a
  hide of another kind and a rolled-back hide do not.

`/admin/items` is a tab of the P4K data-import tabs beside the starmap. It lists every item the P4K
lists, searched by name, or only the hidden items, the retired among them. A change names the wanted
state (`PUT /api/v1/catalog/admin/game-items/{id}/obtainability` with `obtainable`), so a repeated
change records nothing, and it takes the `SyncCoordinator` lock without waiting, as a review
resolution does (REQ-P4K-016). The Lager, Materialbörse and item-order pickers and the item-order
write facts concatenate `SelectableGameItemJpql.SELECTABLE_ITEM`, the query form of
`GameItem#isSelectable()`;
the blueprint-product search drops a product whose output item `findUnobtainableIds` names; the
reads of existing entries keep `P4kRetirementJpql.LISTED_ITEM`. Each change announces the
`catalogue-admin` room's `items` section (`CatalogueAdminLiveSync`, REQ-FE-015), the frontend proxy
evicts the item-order picker's probe (`CacheDomain.ITEM_CATALOG`), and the gauge
`basetool_catalogue_items_unobtainable` counts the hidden items (REQ-OBS-022). An APPLY that wrote
an item — added, changed, retired or brought one back, its change report says — announces the same
section once in its transaction, so it goes out after the commit and never for a rolled-back APPLY;
an APPLY that wrote no item announces none (`P4kImportReport#wroteRowsOf`). A P4K review that hides
an item announces it the same way (REQ-P4K-016).

**Enforced by:** `GameItemAdminServiceTest`, `AdminGameItemControllerTest`,
`SelectableGameItemsTest`, `BlueprintProductServiceTest`, `InventoryBookableItemsTest`,
`StockLevelIntegrationTest`, `JobOrderItemServiceTest`, `UnobtainableItemBusinessGaugesTest`,
`CatalogueAdminLiveSyncTest`, `AdminItemsControllerMvcTest`,
`frontend/scripts/catalogue-admin.test.mjs`, `P4kApplyItemsLiveSyncTest`, `P4kImportReportTest`,
`P4kReviewItemsLiveSyncTest` ·
**Code:** `GameItemAdminService`, `SelectableGameItemJpql`, `P4kImportService`, `P4kReviewService` · **ADR:** [ADR-0373](../adr/0373-an-admin-hides-a-game-item-as-not-obtainable-in-a-column-of-its-own.md)

### REQ-P4K-054 — a row holding another listed item is no name candidate, and covers that item's copies

The class-name and name steps of the item match (REQ-P4K-007) skip a stored item that holds the P4K
GUID of **another item this catalogue lists**: that row already belongs to its own record, so it can
neither take the found record nor make it a conflict. When both records carry the same English name,
`type`, `subType` and `size` — a copy of an item such as `_tow`, `_LowPoly`, `invisible_…` — the row
**covers** the record: it needs no row of its own and no case, and the report logs it `COVERED`
(REQ-P4K-050). Any other such record is unmatched and follows the seeding rule (REQ-P4K-009). A row
holding a GUID the catalogue no longer lists stays a candidate.

Of several rows covering a record a blueprint of it goes to one (REQ-P4K-028): a row hidden from members
(REQ-P4K-016, REQ-P4K-056) only when every one is hidden; among the rest the one the blueprint is
already linked to; then one another stored blueprint of the record is linked to; then any. Where that
leaves several, the one whose own record has the smallest GUID counts. A preview, its APPLY and the next
run pick the same row, also when the row holding the record's GUID moves to its own record
(REQ-P4K-055).

A row an earlier seeding created for one record ("Door Control", "Door", "Corpse") therefore no
longer turns every other record of that name into a `GUID_CONFLICT` case.

**Acceptance**

- [x] A copy of a stored item with the same name, type, sub-type and size is covered: no row, no
  case, `COVERED` in the report.
- [x] A namesake of another size opens no case; with the box ticked it is created as its own row.
- [x] An item the run creates covers the later copies of its record, and the preview counts neither
  those copies nor their blueprints as created.

**Enforced by:** `P4kItemCaseRulesImportTest`, `P4kRowIndexTest` · **Code:** `P4kItemCoverage`,
`P4kRowMatcher`, `P4kRowIndex` ·
**ADR:** [ADR-0393](../adr/0393-p4k-item-cases-open-only-where-an-admin-can-decide.md)

### REQ-P4K-055 — a stored item's P4K identity follows the record its own SC Wiki UUID or class name names

A stored item can hold the GUID of a record its own facts do not describe: a same-name copy
(`KLWE_LaserRepeater_S5` stamped with `…_S5_Turret`, a glowstick with its `_Active` variant) or a
GUID the catalogue no longer lists while its SC Wiki UUID names a listed record. The import then
moves the row to the record its facts name — the record of its SC Wiki UUID, else the only record
of its class name — when:

- no stored item holds that record's GUID, and
- the row's SC Wiki UUID and class name do not also name the listed record of the GUID it holds.

The move is reported `CHANGED p4k_uuid`; a row the sweep had retired reappears. The GUID the row
held no longer finds it: that record matches its own row, is covered by the moved row when it is a
copy (REQ-P4K-054), or stays unmatched. Neither record opens a `GUID_CONFLICT` case. Facts that
name both records leave the row as it is.

A GUID never lands on a second row. A run matches the records rows move to before every other
record, and an APPLY writes those moves to the database before it goes on, so the GUID a row gives
up has left it before another row takes it. A row whose move does not happen in the run — its
record goes to another row or is held for review — keeps the GUID it holds, and that record matches
it. A preview reports the same outcome as the APPLY.

**Acceptance**

- [x] A row stamped with a copy moves to the item its SC Wiki UUID names; the copy is covered and no
  case opens.
- [x] A swept row holding a departed GUID moves to the item its SC Wiki UUID names and reappears.
- [x] The GUID a moving row gives up lands on the row whose SC Wiki UUID it is in the same APPLY,
  whichever of the two rows loads first, and a preview reports the same.
- [x] A row whose move does not happen keeps its GUID, and no second row takes it.

**Enforced by:** `P4kItemCaseRulesImportTest` · **Code:** `P4kItemCoverage`, `P4kRowMatcher` ·
**ADR:** [ADR-0393](../adr/0393-p4k-item-cases-open-only-where-an-admin-can-decide.md)

### REQ-P4K-056 — a seeded item no rule would create and no member references hides itself

An item an earlier seeding created (`source_systems = P4K`) whose record the seeding rule would
now only count — not `player`, and neither sold in a shop nor produced by a blueprint
(REQ-P4K-009), as far as the catalogue tells (REQ-P4K-003) — is hidden by the next run (`p4k_hidden_at`, as an admin's hide would) instead of
opening a `SEEDED_NOT_CREATABLE` case, unless a member row references it. The member references
are asked through `GameItemReferenceParticipant`: stock entries and stock floors, job-order lines,
supply needs and donations, purchasing deals, Materialbörse offers and requests, and personal and
default blueprints and blueprint aliases. Catalogue references (loadout ports, stats, shop lists)
do not block it; a hidden item keeps them (REQ-P4K-013). The report logs `CHANGED p4k_hidden_at`;
a preview reports what the APPLY would hide. A referenced item stays a case.

**Acceptance**

- [x] An unreferenced seeded item of a record with `playability` `null` is hidden and opens no
  case.
- [x] A seeded item a default blueprint produces, or one a catalogue blueprint makes obtainable,
  stays a case.

**Enforced by:** `P4kSeededItemRetirementImportTest` · **Code:** `P4kSeededItemRetirement`,
`GameItemReferenceParticipant` · **ADR:**
[ADR-0393](../adr/0393-p4k-item-cases-open-only-where-an-admin-can-decide.md)

### REQ-P4K-057 — an item every source dropped leaves the pickers

An item no source lists any more, and that a source dropped, is no longer selectable:

- the P4K never matched it (`p4k_uuid` null),
- the SC Wiki lists it not: it never wrote the row (`scwiki_synced_at` null) or deleted it
  (`scwiki_deleted_at` set),
- UEX lists it under no live id (`uex_item_id` null or `uex_deleted_at` set),
- and the SC Wiki or UEX stamped its deletion (`scwiki_deleted_at` or `uex_deleted_at` set).

`GameItem#isWithoutSource()` then makes `isSelectable()` false, and
`SelectableGameItemJpql.SELECTABLE_ITEM` leaves it out of every item picker, as for a retired item
(REQ-P4K-013). Its references stay readable. Such rows are mostly ship records an older Wiki served
as items ("Aegis Avenger Stalker"), debris templates, and `UEX_ONLY` rows whose only listing UEX
deleted. A row no source ever stamped as deleted stays selectable. A source listing the item again
makes it selectable again.

**Acceptance**

- [x] An item every source dropped is refused like a retired one, a `UEX_ONLY` row the Wiki never
  wrote whose UEX listing UEX deleted included (`SelectableGameItemsTest`,
  `InventoryBookableItemsTest`).
- [x] An item the Wiki dropped stays selectable while the P4K or a live UEX id lists it; one UEX
  dropped stays selectable while the Wiki lists it.
- [x] An item no source stamped as deleted stays selectable.

**Enforced by:** `SelectableGameItemsTest`, `InventoryBookableItemsTest` · **Code:** `GameItem`,
`SelectableGameItemJpql` · **ADR:**
[ADR-0393](../adr/0393-p4k-item-cases-open-only-where-an-admin-can-decide.md)

## Manufacturers

### REQ-P4K-020 — the P4K leads a manufacturer's identity, name, abbreviation and description

- **Identity and match order:** `manufacturer.p4k_uuid` is unique and the first match key, then the
  UEX alias (`manufacturer_uex_company`, still the join key for UEX items and vehicles), then the
  name. The abbreviation is never an identity (REQ-DATA-004). `scwiki_uuid` stays a cross-reference.
  The catalogue carries no UEX id, so the import matches by P4K GUID, then by SC Wiki UUID
  (REQ-P4K-007), then by name; the UEX alias is the key the UEX sync matches by, and the import
  adopts a row UEX created by its name. The SC Wiki sync matches a row by its P4K GUID before its
  own UUID.
- **Name and abbreviation:** on a row with a P4K GUID only the import writes `name` and
  `abbreviation` (from `code`); UEX writes them only on rows the P4K does not know. A name that
  differs from the P4K's goes to `external_sync_report` as `P4K_DISAGREEMENT` with
  `column=…;stored=…;source=…`, the source being UEX or the SC Wiki; a value equal ignoring
  case is no disagreement. The abbreviation is never compared: the UEX nickname ("Anvil", "C.O.")
  and the SC Wiki code (class-name style, `AEGS`) are no P4K codes, so the comparison reported a
  difference for nearly every manufacturer on every run.
- **Name conflict:** when another row already holds the P4K name (`name` is unique), the import does
  not rename; it records the conflict in the report and opens a review case (`NAME_CONFLICT`, about
  the row the import would have renamed). Merging two rows is an admin action; the import never
  merges.
- **Description:** the P4K leads `description` and a new `description_de`, both game texts
  (REQ-P4K-033). UEX no longer writes the description; rows without a P4K match keep theirs.
- **UEX keeps** `nickname`, `industry`, `wiki`, `is_item_manufacturer`, `is_vehicle_manufacturer` and
  the alias table.
- **The SC Wiki manufacturer sync** is a cross-check: it writes only its `scwiki_*` columns, never the
  name or abbreviation, and is never an identity source; a name that differs from the P4K goes to
  `external_sync_report`.

**Acceptance**

- [x] A UEX sync leaves the name of a P4K-known manufacturer as the P4K wrote it and reports the
  difference.
- [x] A P4K name already held by another row leaves both rows unchanged and opens a review case.
- [x] A UEX sync no longer writes `description`.

**Enforced by:** `P4kManufacturerPrecedenceTest`, `UexManufacturerServiceTest`,
`ScWikiManufacturerSyncServiceTest`, `SyncReportServiceTest` · **Code:**
`P4kManufacturerReconciler`, `UexManufacturerService`, `ScWikiManufacturerSyncService`,
`SyncReportService#logP4kDisagreement` · **ADR:** [ADR-0338](../adr/0338-the-p4k-catalogue-leads-a-manufacturers-identity-name-and-description.md) · **Issues:** #2890

### REQ-P4K-021 — a manufacturer is created only for an item or ship seeded in the same run

The import creates a manufacturer only when an item or ship seeded in the same run (REQ-P4K-009)
references it. Pseudo-manufacturers are never referenced by anything playable and so are never
created; unmatched records appear in the change report only. UEX keeps creating manufacturers, and
the next P4K import adopts such a row by UEX alias or name.

**Acceptance**

- [x] A seeded ship with an unknown `manufacturerGuid` creates that manufacturer; an unreferenced
  unmatched manufacturer creates nothing and is reported `UNMATCHED`.
- [x] Two seeded manufacturers sharing a name create the first and open a `NAME_CONFLICT` case for
  the second; a seeded manufacturer whose name an existing row holds is not created and opens one.
- [x] A preview reports the `manufacturer_id` change a manufacturer created earlier in the run
  brings to a later matched item or ship, with the brand's name, as the APPLY does.

The import holds an unmatched manufacturer until the items and ships of the run are reconciled; the
first seeded row that references it creates it (`ADDED`, with its name, `code`, German name and
descriptions), and the rest are reported `UNMATCHED` afterwards. A preview reports the same rows: it
builds the manufacturer it would create without saving it, so a later item or ship of its run
resolves the brand, by GUID or by its name (REQ-P4K-059), and reports the `manufacturer_id` change
the APPLY writes. A manufacturer to be created whose name a row already holds, or an earlier
creation of the same run took (`name` is unique), is not created: it opens a `NAME_CONFLICT` review
case about the row holding the name, and the seeded row that referenced it gets no manufacturer. A
seeded row naming a held brand's sibling references the brand (REQ-P4K-058).

**Enforced by:** `P4kManufacturerPrecedenceTest`, `P4kManufacturerFamilyImportTest`,
`P4kPreviewRunGuidImportTest` · **Code:** `P4kManufacturerReconciler`, `P4kHeldManufacturers`,
`P4kShipBrands` · **ADR:** [ADR-0338](../adr/0338-the-p4k-catalogue-leads-a-manufacturers-identity-name-and-description.md) · **Issues:** #2890, #3036

### REQ-P4K-022 — manufacturer logos are unmodified Fan Kit images mapped by P4K GUID

Unmodified Fan Kit PNGs ship as static frontend resources, mapped from the P4K GUID to the file name
by a versioned mapping file; there is no database column and no upload. Logos show in the Ship-Data
manufacturer list, the personal and squadron hangar, the ship-type form picker, and the item and
inventory views. A manufacturer without a logo shows an abbreviation badge. Logos never reach the
exchange. They come from the Fan Kit, not from the game archive, so the no-media scope of this spec
does not apply to them; the Fan Kit compliance test covers the PNGs.

**Acceptance**

- [x] Every mapping entry names an existing PNG and a well-formed GUID; every PNG is mapped.
- [x] A manufacturer without a mapping renders the abbreviation badge.
- [x] No exchange DTO or schema carries a logo field.

The mapping is `frontend/src/main/resources/catalogue/manufacturer-logos.json`, a JSON object of
lower-case P4K GUID to PNG file name; the PNGs ship under `static/images/manufacturers/`. The
mapping ships empty until the Fan Kit PNGs are added, so every manufacturer shows its badge.
`ManufacturerDto` carries the `p4kUuid` the page looks the logo up by; the exchange schemas carry
no logo field, which `ExchangeFieldRatchetTest` holds. The logo or badge shows on Ship-Data (the
manufacturer list and the ship types), in the personal and squadron hangar lists, beside the
ship-type pickers of both hangar dialogs (the mark of the chosen type's manufacturer, else of the
chosen manufacturer; opening a dialog clears its manufacturer filter, so the ship's own type is
selected and marked), and in the inventory item views (the item list, the item groups and the item
page), whose item references carry a `ManufacturerRefDto` with the GUID.

**Enforced by:** `ManufacturerLogoMappingTest`, `ShipDataPageControllerMvcTest`,
`ExchangeFieldRatchetTest`, the Fan Kit compliance test · **Code:** `ManufacturerLogos`,
`catalogue/fragments/manufacturer-mark.html` · **ADR:**
[ADR-0338](../adr/0338-the-p4k-catalogue-leads-a-manufacturers-identity-name-and-description.md) · **Issues:** #2890

### REQ-P4K-058 — a brand's sibling records resolve to its row, and a borrowed name is never led

The catalogue lists some brands more than once, and some records carry another brand's name.

- **Brand siblings.** Canonical records sharing a `@manufacturer_Name…` key with the same or a
  blank `code` are one brand (`RSI` / `RSI_2025`, `MISC` / `MISC_ENV`, `XNAA` / `XIAN`). The
  brand's **primary** is the record whose class name is the key's suffix, else the one with the
  shortest class name; the others are its **siblings**.
  - A sibling is covered by the brand's row: it needs no row and no case, the report logs it
    `COVERED`, and items and ships naming it resolve to that row.
  - While the brand has no row, its unmatched sibling is held with the brand's primary: the first
    item or ship the run seeds that names the brand or a sibling creates the brand's row
    (REQ-P4K-021), and the siblings are logged `COVERED` and resolve to that row in the same run.
    A sibling of a brand no seeded row names is logged `UNMATCHED`.
  - A row holding a sibling moves to the primary while no row holds the primary, reported as
    `CHANGED p4k_uuid`, and then leads the primary's name, code and description.
  - A brand's name repeats in no repetition count, so a sibling never turns its brand's name step
    into a conflict.
- **Borrowed names.** A record sharing a brand's key under a different `code` borrows the brand's
  name and description (`FSKI`, `MXOX`, `PRAR`, `TRAS` named "Aegis Dynamics"; `GHEX` named
  "ArcCorp"). It never matches a row by that name, never leads the name, the German name or the
  descriptions, and is never created; matched by its GUID it leads only its `code`. On its matched
  row, the run drops a `name_de`, `description` or `description_de` equal to the borrowed text,
  reported as a `CHANGED` row by column, and keeps one a curator or another source wrote that
  differs; an APPLY attests only the row's `abbreviation` (REQ-P4K-085). A row holding
  such a record that carries the brand's name moves to the brand while no row holds the brand
  (ArcCorp from `GHEX` to `ARCC`).
- **Moves first.** As for items (REQ-P4K-055), the run matches the records a row moves to before the
  others and an APPLY writes those moves first, so a GUID never lands on a second row; a row whose
  move does not happen keeps the GUID it holds. A brand's siblings come after every other record,
  whatever the catalogue order, so a sibling never takes the row its primary matches by name.
- **Cases settle.** After items and ships, an APPLY closes the open manufacturer `GUID_CONFLICT`
  and `NAME_CONFLICT` cases it no longer raises and reopens those it raises again (REQ-P4K-016); a
  partial kind settles only the GUIDs it lists.

**Acceptance**

- [x] A sibling is covered by the brand's row, and an item naming it gets the brand as
  manufacturer.
- [x] Without a row of the brand, an item seeded in the run that names a sibling gets the brand the
  same run creates, whether an earlier or a later seeded row creates it, and a second APPLY of the
  unchanged catalogue writes nothing.
- [x] A sibling listed before its primary is covered by the stored brand row the primary takes by
  name, and a second APPLY writes nothing.
- [x] A preview covers a sibling by the stored brand row without a GUID that its primary takes by
  name, and reports the same manufacturer rows as the APPLY.
- [x] A row holding a sibling moves to the free primary and takes its code.
- [x] A record borrowing a brand's name keeps its own row's name and opens no name conflict.
- [x] A borrower's row holding the lender's German name and descriptions loses them on the next
  APPLY and keeps only its `abbreviation` attested; a description that differs from the lender's
  stays.
- [x] An APPLY closes a manufacturer case it no longer raises.

**Enforced by:** `P4kManufacturerFamilyImportTest` · **Code:** `P4kManufacturerFamilies`,
`P4kManufacturerRules`, `P4kManufacturerReconciler`, `P4kHeldManufacturers` · **ADR:**
[ADR-0394](../adr/0394-the-p4k-import-resolves-manufacturer-families-and-borrowed-names-itself.md)

## Names

### REQ-P4K-023 — every page shows English catalogue source text

Every server-rendered page, live fragment and client-rendered catalogue view shows the English
variant of text imported from p4kx, UEX or the SC Wiki. This applies to names, descriptions and
source-owned type and category labels. A missing English description leaves the description
empty. The member catalogue snapshot and its domain slices expose the English source name as
their display name (issue #3098). Basetool UI text and curated labels, including quality tiers,
keep their own translations.

**Acceptance**

- [x] Pages and live fragments in both languages show the English name whether or not a German
  name exists, and show a ship type's English description where available.
- [x] A ship type with only a German description has an empty description on both pages and
  live fragments.
- [x] Search and matching keep their existing rules, including German matches where supported.

The P4K import writes `name_de` for manufacturers, items, ship types, materials, commodity
categories and starmap objects from `name.de` (REQ-P4K-025, REQ-P4K-034). A blank German text or
the game's missing-translation marker (REQ-P4K-121) leaves the stored value intact.
The item merge of the SC Wiki / UEX reconciliation moves `name_de` with the P4K GUID. Imports,
storage and existing API representations keep the German variants. The ship type DTO's
`descriptionInEnglish` flag indicates the source of its `description` for the display seam.

The display seams set the game-text language to English (`LocalisedNames.SHOWN` in Java and
`GAME_TEXT_LANGUAGE` in `krt-localised-name.js`). The ship catalogue uses
`ShipTypeDto.displayDescription()` for the description on the initial page and in the results
fragment. Only one source value reaches views of commodity category and blueprint names, through
the corresponding catalogue DTO's canonical English name. Every page
that names a manufacturer, item, ship or material picks it this way: Ship-Data, the hangars and missions with their pickers, the materials list, overview,
matrix, profit calculation and detail, the material and item pickers, job orders, supply,
purchasing, the dashboard widgets, inventory and stock levels, refinery, the material exchange and
the blueprint recipe pane. The page-specific DTOs carry the German name beside the name they
denormalise (`nameDe`, `materialNameDe`, `manufacturerNameDe`). Search, filters, sorting, matching
and every value sent back to the server stay on `name`. Admin pages where an admin edits or maps a
name, and the file exports (the handover report PDF, the purchasing CSV), show `name`.

The German SC Wiki descriptions (`description_de`, read from the API's `de_DE`) are the Star Citizen
Community Translation Team's work under CC BY-NC-SA 4.0. A change that shows one on a page or in a
file export adds, in the same change, that licence's notice where the text appears: the authors,
the licence with its link, and whether the text was changed.

**Enforced by:** `P4kNamesTest`, `LocalisedNamesTest`, `:frontend:testLocalisedNameJs`,
`:frontend:testCatalogueAdminJs`,
`ShipTypeMapperTest`, `ShipDataPageControllerMvcTest`, `ItemPickerLabelsTest`,
`ItemReconciliationServiceTest` ·
**ADR:** [ADR-0338](../adr/0338-the-p4k-catalogue-leads-a-manufacturers-identity-name-and-description.md) · **Issues:** #2890, #3213

## Commodities and categories

### REQ-P4K-024 — the P4K leads a commodity's identity, name, group, density and refined-from link

- **Identity:** the commodity's own `guid` in a unique `material.p4k_uuid`; match order P4K GUID,
  then the Wiki key (REQ-P4K-070), then the name. `subtypeGuid` is an n:1, nullable link to the
  `ResourceType` of
  the commodity's first composition entry, not a key (p4kx #1044: on LIVE 4.10.2, 170 commodities
  hold 167 distinct values; the three SLAM packagings share one, MedPens and the counterfeit Redfin
  Energy Modulators share one, and `Special_HolidayLetter` has none). It is stored in a non-unique
  column and serves only as the join for a blueprint ingredient's `resourceGuid` and for
  `refinedSubtypeGuid`, which therefore yields zero, one or several commodities. Zero or several
  open a review case (REQ-P4K-016); the commodity an admin assigns survives re-imports. Should
  p4kx add a kind of its own for the `ResourceType` records (p4kx #1044), the join runs through it
  and the identity stays the commodity's `guid`.
- **The P4K leads** `name`, `name_de`, the group (`typeGuid`), the density
  (`densityGramsPerCubicCentimetre`) and the one-step refined-from link (`refinedSubtypeGuid`). The
  Wiki and UEX write these only on rows without a P4K GUID, and the Wiki fills the density of a
  P4K-known row while it is empty (`P4kLedColumns`); a disagreement goes to
  `external_sync_report`.
- **UEX keeps** trade flags, prices, terminals, stock, refinery yields and the RAW / REFINED type. On
  a row UEX does not know, the import sets RAW on a commodity that has a `refinedSubtypeGuid` and
  REFINED on its target; otherwise the type stays `null`.
- **Not imported:** instability (it lives on `mineableElements`, with no consumer) and refining
  methods (`refiningProcesses`); the existing refinery data stays.

**Acceptance**

- [x] Three commodities of different names sharing one `subtypeGuid` import as three rows keyed by
  their `guid`.
- [x] An ingredient whose `resourceGuid` matches two commodities, or none, opens a review case.
- [x] The admin's assignment of such an ingredient survives the next APPLY.
- [x] A UEX commodity sync leaves the P4K name and density of a P4K-known material and reports a
  different name.
- [x] A material UEX does not know becomes RAW when it has `refinedSubtypeGuid` and its target
  REFINED; a material UEX knows keeps the UEX type.
- [x] A curator's correction of a record's `refinedSubtypeGuid` links the material it joins on every
  APPLY.
- [x] The admin edit refuses to change the refined material or the resource group of a material
  with a `p4k_uuid`, and changes both on a material without one.

`P4kCommodityReconciler` writes the led values through `P4kRowWriter.lead` (a `CHANGED` row each);
`subtypeGuid` is `material.p4k_subtype_uuid`, and the join is `P4kCommodityJoin`. The two review
reasons are `RESOURCE_JOIN_NONE` and `RESOURCE_JOIN_SEVERAL`, one case per `ResourceType` GUID.
An admin resolves such a case as `ASSIGN` with a live material from
`GET /api/v1/catalog/admin/import/p4k/materials` (`CATALOGUE_P4K_REVIEW_MATERIAL_ASSIGNED`), or keeps
it; the case holds the material as its row, and every later APPLY links that resource's recipe
lines to it and makes it the refined material of every commodity whose `refinedSubtypeGuid` is
that resource (`P4kResourceAssignments`).
Several catalogue records sharing a name match no row by name; each opens a `GUID_CONFLICT` case,
unless they are packagings of one commodity (REQ-P4K-071) or the row belongs to another listed
record (REQ-P4K-072). A name the P4K leads that another material already holds is not written and
opens a `GUID_CONFLICT` case on the row, unless that material is an admin twin that gives way
(REQ-P4K-077). `material.type` is never `null`: "stays `null`" means
it keeps its value, and a created row starts as `NO_REFINE`. A UEX name or SC Wiki density that
differs on a row with a `p4k_uuid` is reported as `P4K_DISAGREEMENT`. The P4K also leads
`material.name_de` (REQ-P4K-023).

**Corrections, not overrides.** The refined material and the resource group (REQ-P4K-025) of a
material with a `p4k_uuid` follow its commodity record on every APPLY. A curator changes them with
a P4K correction of the record's `refinedSubtypeGuid` or `typeGuid` (kind `COMMODITY`, REQ-P4K-091),
which the overlay applies before the reconciler, so a corrected `refinedSubtypeGuid` reaches the
material its `subtypeGuid` joins or the material an admin assigned to it (`P4kResourceAssignments`).
`MaterialService.updateMaterial` refuses with `400`, before any write, an edit that changes either
field of such a material; `/admin/materials` shows both read-only, each with a link "Korrigieren"
that opens a new correction of that field on the corrections page (REQ-P4K-108). A material without
a `p4k_uuid` keeps both editable. The material carries its record's GUID as `p4kRecordGuid`.
V525 turned each manual override the earlier `resource_group_manual` / `refined_material_manual`
flags held into a curator's correction with the reason "Aus einer manuellen Übersteuerung
übernommen." / "Migrated from a manual override.", authored by the override's latest audit actor,
else the resolver of the material's "no resource group" case; an override whose material or value
has no P4K identity, or that has no author, only lost its flag. It then dropped the flags; the
audit events `CATALOGUE_MATERIAL_P4K_OVERRIDE_SET` and `CATALOGUE_MATERIAL_P4K_OVERRIDE_RELEASED`
are no longer written and stay readable in the audit log.

**Enforced by:** `P4kCommodityPrecedenceTest`, `P4kCommodityRulesImportTest`,
`UexCommodityServiceTest`, `P4kMaterialCorrectionTest`, `MaterialP4kLedFieldsServiceTest`,
`AdminMaterialsPageControllerMvcTest`
· **Code:** `P4kCommodityReconciler`, `P4kCommodityJoin`, `MaterialService` · **ADR:**
[ADR-0339](../adr/0339-the-p4k-catalogue-leads-commodities-and-its-resource-groups-become-the-commodity-categories.md),
[ADR-0454](../adr/0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md) · **Issues:** #2891,
#3094

### REQ-P4K-025 — the resource groups are the commodity categories

The `resourceGroups` kind becomes the commodity categories: P4K GUID as identity, `name` /
`name_de` from the P4K (the `className` when the name is a placeholder and `en` is `null`),
`parentGuid` as the parent with a cycle guard (a group never becomes its own ancestor). The
admin-maintained categories are not mapped onto groups: each P4K-matched material takes its group
from its catalogue record on APPLY (`typeGuid`, REQ-P4K-024), as a curator's correction of that
record states it where one is live. A material no record matches takes the group of the
`ResourceType` it stands for (REQ-P4K-073). A material the game files know that has no group after
an APPLY (its record names no group, or its type no single group) opens a review case "no resource
group", which an admin resolves by assigning an existing group; one the game files lack opens none
(REQ-P4K-074). Admins never create or rename a group or a category. An admin category is retired once no material references it; until then it
stays readable, so no material shows without a category. A group that vanishes from a complete
kind is stamped like any other P4K row (REQ-P4K-011). (Owner decision on #3037: production's two
admin categories "Erz" and "Raffiniertes Erz" each spread over three resource groups, so no
category-to-group mapping holds.)

**Acceptance**

- [x] A group with a placeholder name shows its `className`.
- [x] Two groups listing each other are imported without a cycle.
- [x] A P4K-matched material takes the group its record names, and an admin category no material
  references any longer is gone after the APPLY.
- [x] A material without a group after an APPLY opens one case, the admin's assignment of an
  existing group resolves it with an audit event, and an admin category or a keep is refused.
- [x] No admin endpoint creates or renames a category.
- [x] Of two groups sharing a name, the one of the higher GUID shows its class name in parentheses,
  in English and German, whatever the catalogue's order.
- [x] A curator's correction of a record's `typeGuid` holds the material's group on every APPLY
  and opens no "no resource group" case; the case's `ASSIGN` makes such a correction for a material
  with a `p4k_uuid`.

The groups are the rows of `material_category` (V348: `p4k_uuid`, `class_name`, `name_de`,
`parent_id` and the P4K stamps; the name is not unique). Groups of one catalogue sharing an English
or a German name, ignoring case, stay distinguishable wherever the category shows: of each set of
namesakes the group of the lowest GUID keeps the plain name, and every other takes its class name
in readable form in parentheses (underscores as blanks, words split at a lower-case letter or digit
before an upper-case one), so LIVE 4.10.200's two "Man-made" / "Hergestellte Produkte" groups write
"Hergestellte Produkte" (`SyntheticMaterials`) and "Hergestellte Produkte (Bulk Supplies)"
(`Bulk_Supplies`); `P4kResourceGroupNames` decides it for the name and the German name alike. They
match like every kind (REQ-P4K-007): the GUID, then a class name and a name that each identify one
row and one record, so an admin category named like a group becomes that group and keeps its
materials; a group holding another listed group's GUID is no candidate (REQ-P4K-072). A group is
created when a commodity record of the run names it as `typeGuid`, when the `ResourceType` of a
material without a group names it (REQ-P4K-073), or when it is an ancestor of such a group; every
other unmatched group is listed `UNMATCHED`. A commodity's
category is its group. A parent link that would make a group its own ancestor is left out, so of
two groups listing each other the first in record order keeps the link. The pickers offer no
stamped or hidden group. `MaterialCategoryController` is read-only, and the admin page has no
category editor.

The case is `NO_RESOURCE_GROUP` (kind `COMMODITY`, one per live material the game files know, its
GUID a name-based UUID of the material's name); a later run closes it as `RESOLVED` once the
material has a group or the game files no longer know it.
It is resolved only as `ASSIGN` with a live resource group from
`GET /api/v1/catalog/admin/import/p4k/resource-groups` (`CATALOGUE_P4K_REVIEW_GROUP_ASSIGNED`),
which sets the group and, for a material with a `p4k_uuid`, makes a curator's correction of its
record's `typeGuid` (reasons "Ressourcengruppe im P4K-Review zugewiesen." / "Resource group assigned
in the P4K review.", refused while a curator's correction of that address is live), so every later
APPLY keeps the group; a material without one keeps the assigned resource group, which the type
grouping of REQ-P4K-073 never replaces. Keep and hide do not apply. An admin category is a
`material_category` row without `p4k_uuid`; the
APPLY deletes the unreferenced ones (it is no P4K row, so REQ-P4K-013's stamp does not apply) and
records the number as `adminCategoriesRetired` on `CATALOGUE_P4K_APPLIED`.

**Enforced by:** `P4kResourceGroupImportTest`, `P4kMaterialGroupReviewTest`,
`P4kCommodityRulesImportTest`, `P4kResourceGroupNamesTest`, `MaterialCategoryControllerTest`,
`P4kMaterialCorrectionTest` · **Code:** `P4kResourceGroupReconciler`, `P4kResourceGroupNames`,
`P4kMaterialGroupReview`, `P4kMaterialTypeGroups`
· **ADR:**
[ADR-0339](../adr/0339-the-p4k-catalogue-leads-commodities-and-its-resource-groups-become-the-commodity-categories.md) · **Issues:** #2891, #2825

### REQ-P4K-026 — a commodity is created only when a record of the same run references it

The import creates a commodity only when a record imported in the same run references it: a
blueprint ingredient (`resourceGuid`) or a `refinedSubtypeGuid`, both joined by `subtypeGuid`
(REQ-P4K-024). Such a row is visible at once. A reference that joins several commodities creates
none of them and opens the review case of REQ-P4K-024 instead; the packagings of one commodity join
as that commodity's leading record (REQ-P4K-071).
Every other unmatched commodity stays match-only and appears in the report's unmatched list. A
reference nobody can read leaves the cases that rest on references as they are (REQ-P4K-003).

**Acceptance**

- [x] An ingredient naming an unknown `ResourceType` creates that material; an unreferenced
  unmatched commodity creates nothing.

A created material has `source_systems = P4K` and `is_visible = true`; a material an earlier
seeding created invisible turns visible when the run would create it.

**Enforced by:** `P4kImportServiceSeedingTest` · **ADR:** [ADR-0339](../adr/0339-the-p4k-catalogue-leads-commodities-and-its-resource-groups-become-the-commodity-categories.md) · **Issues:** #2891

### REQ-P4K-070 — the SC Wiki keys a commodity by its `ResourceType`

The SC Wiki keys every commodity by the GUID of its `ResourceType`, the record's `subtypeGuid`,
not by the commodity's own GUID. A commodity record's **Wiki key** is therefore its `subtypeGuid`
when that type joins this commodity alone (`P4kCommodityJoin`, REQ-P4K-024), else its GUID. The
match's Wiki step (REQ-P4K-007) looks the key up in `material.scwiki_uuid`, and a matched row
reports `IDENTITY_MISMATCH` only when its Wiki UUID is neither the GUID nor the key. Every other
kind keeps its GUID as its Wiki key (`P4kMatchRules.wikiKey`).

On the LIVE 4.10.197 rows the key agrees with every match by GUID, settles the two Redfin Energy
Modulator conflicts and the unmatched `raw_hephaestanite`, and ends the 123 `IDENTITY_MISMATCH`
rows every APPLY reported for commodities matched by name.

**Acceptance**

- [x] A material whose Wiki UUID is a record's `subtypeGuid` is matched by it and reports no
  mismatch.
- [x] A material matched by GUID whose Wiki UUID is its record's `ResourceType` reports no
  mismatch; one whose Wiki UUID names neither does.

**Enforced by:** `P4kCommodityRulesImportTest` · **Code:** `P4kCommodityRules`, `P4kRowMatcher`,
`P4kMatchRules` · **ADR:** [ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-071 — the packagings of one commodity are one commodity

Commodity records sharing the `subtypeGuid`, the English name (ignoring case) and the `typeGuid`
are packagings of one commodity, as the three "SLAM" records of LIVE 4.10.200 are. The record whose
class name is the `ResourceType`'s class name, ignoring case, leads the commodity, else the record
of the lowest class name: it alone matches, is created and joins (REQ-P4K-024, REQ-P4K-026). The
others are covered: no row, no case, `COVERED` in the report (REQ-P4K-050). Their shared name
counts once in the name step. A material holding the GUID of a packaging moves to the leading
record while no material holds that one, reported `CHANGED p4k_uuid`.

**Acceptance**

- [x] Three records of one type, name and group match one row through the record of the type's
  class name; the others are covered and open no case.
- [x] Without the type's class name the lowest class name leads.

**Enforced by:** `P4kCommodityRulesImportTest`, `P4kCommodityPrecedenceTest` · **Code:**
`P4kCommodityJoin`, `P4kCommodityRules`, `P4kCommodityReconciler` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-072 — a commodity or group row of another listed record is no name candidate

The name step of the commodity match skips a material that belongs to another listed commodity
record: the one whose GUID it holds, or the one whose Wiki key (REQ-P4K-070) its Wiki UUID is. The
class-name and name steps of the resource-group match skip a group holding another listed group's
GUID (`P4kListedGuidRules`). Such a record is unmatched and follows its seeding rule instead of
opening a `GUID_CONFLICT` case. This ends the counterfeit "Redfin Energy Modulators" record's
conflict with the real one's row and the second "Man-made" group's (`Bulk_Supplies`) conflict with
`SyntheticMaterials`.

**Acceptance**

- [x] A record whose name a material of another listed commodity holds opens no conflict, and the
  material keeps its GUID.
- [x] A group named like a stored group of another listed GUID opens no conflict and is created as
  its own group when a record needs it.

**Enforced by:** `P4kCommodityRulesImportTest` · **Code:** `P4kCommodityRules`,
`P4kListedGuidRules` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-073 — a material without a group takes the group of its `ResourceType`

The import reads the catalogue's `resourceTypes` when it lists them (`P4kResourceTypeDto`: GUID,
class name, name and the `groupGuids` that list the type; every type of LIVE 4.10.200 has exactly
one); a catalogue without the kind is read as before, and a type a commodity names is then known
by that record's `typeGuid`. The import also stores the types as rows of their own
(REQ-P4K-113). A live material no commodity record of the run reconciles, whose
group is none or an admin category, takes the group of the type it stands for:

- **G1:** the type of its SC Wiki UUID, else of its stored `p4k_subtype_uuid`;
- **G2:** else the only type whose English name, reduced to `[a-z0-9]`, equals the material's
  reduced name ("Ship Ammunition – Size 1" → `ShipAmmoSize1` → `Bulk_Supplies`).

The group reconciler creates the groups those types name (REQ-P4K-025). The write is reported
`CHANGED category_id` on the material; a preview writes nothing. A material whose group is a
resource group keeps it. A **placeholder group** is a resource group whose
English name is the placeholder (`name.en` absent) and that no commodity record of the catalogue
names as its `typeGuid` (LIVE 4.10.200: `HeatPlaceholder`, `CleanAir`, `LifeSupportPlaceholder`,
`PowerPlaceholder`; the named-by-commodities `UnrefinedOres`, `Raw_Minerals` and `Halogen` are
none). A material is never given a placeholder group, and the run never creates one for it: a
material whose type only a placeholder group lists, such as the Wiki row "Molina Mold"
(`CleanAir`), stays without a group.

**Acceptance**

- [x] A Wiki-only material takes the group of the type its Wiki UUID names, created by the run.
- [x] A UEX material takes the group of the only type of its reduced name.
- [x] A material whose group is a resource group keeps it when its type names another.
- [x] A material whose type only a placeholder group lists takes no group, the placeholder group is
  not created, and no case opens.
- [x] The reader reads the resource types with their groups, and none from a file without them.

**Enforced by:** `P4kCommodityRulesImportTest`, `P4kCatalogueStreamTest` · **Code:**
`P4kResourceTypes`, `P4kMaterialTypeGroups`, `P4kResourceGroupReconciler`, `P4kReducedResources` ·
**ADR:** [ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-074 — a material the game files lack opens no group case

A material without a resource group opens the `NO_RESOURCE_GROUP` case of REQ-P4K-025 only when
the game files know it: a record of the run matched or created it, it holds a listed commodity's
GUID, or it stands for a `ResourceType` of the catalogue that no placeholder group lists
(REQ-P4K-073). A material none of them knows, such as an element UEX lists that the game never had,
opens none, and neither does one whose type only a placeholder group lists, since it has no
meaningful group; an APPLY closes such an open case as `RESOLVED` (owner decision N1, 2026-11-17).

**Acceptance**

- [x] A material without any game identity opens no case, nor does one whose type only a
  placeholder group lists.
- [x] A material the game files know whose record names no listed group opens one.

**Enforced by:** `P4kMaterialGroupReviewTest`, `P4kCommodityRulesImportTest` · **Code:**
`P4kMaterialGroupReview`, `P4kCommodityReconciler`, `P4kMaterialTypeGroups` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-075 — a UEX commodity no game source knows, without price or reference, is hidden

A material only UEX lists (`source_systems = UEX_ONLY`) without a P4K GUID, a SC Wiki UUID and a
`p4k_subtype_uuid`, that the game files do not know by name either (REQ-P4K-074), with neither a
positive buy nor a positive sell price, is marked `material.sourceless_hidden_at` (V436) by an
APPLY unless something references it, but not while the name of a resource type cannot be read
(REQ-P4K-003). The member modules answer through the observer SPI
`MaterialReferenceParticipant`: stock entries and stock floors, job-order material lines,
item-order material lines, handovers, claims and provision credits, supply needs and donations,
purchasing deals, Materialbörse requests and refinery goods; the same SPI moves them when a
material merges into another (REQ-DATA-046). The catalogue reads its own references itself
(`CatalogueMaterialReferences`): recipe ingredients, dismantle returns, refinery yields, terminal
prices, external aliases, refined-from links and the redirect of a material merged into it.
`P4kMaterialReferences` asks both, so the leftover rules (REQ-P4K-076…078) can tell a member's
reference from a catalogue row's.

A marked material leaves every list and picker (`SelectableMaterialJpql.SELECTABLE_MATERIAL`,
`Material#isSourcelessHidden()`) only while it stays without a game source and without a price, so
a Wiki UUID, a P4K match or a UEX price brings it back at once; the next APPLY lifts the mark of a
material that no longer qualifies. Its references stay readable; while it is marked it takes no new
stock, in the Lager nor through the exchange (REQ-P4K-013). The report logs `CHANGED
sourceless_hidden_at`; a preview reports what the APPLY would do. Every mark and every lift is an
audit event `CATALOGUE_MATERIAL_SOURCELESS_VISIBILITY_CHANGED` (`hidden`, `run`; REQ-AUDIT-001).
On the LIVE 4.10.197 rows this hides 26 materials (Boron, Xenon, Coal, …); the priced "Ship
Ammunition – Size N" and the three "Construction Material …" rows a refinery alias names stay.

**Acceptance**

- [x] An unpriced, unreferenced UEX commodity no game source knows is hidden and audited.
- [x] It is offered again once it gets a price or a Wiki UUID, and the next APPLY lifts the mark.
- [x] A referenced, a priced or a game-known material stays.
- [x] A preview reports the hide and writes nothing.

**Enforced by:** `P4kSourcelessMaterialsImportTest` · **Code:** `P4kSourcelessMaterials`,
`P4kMaterialReferences`, `MaterialReferenceParticipant`, `CatalogueMaterialReferences`,
`SelectableMaterialJpql` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-076 — a seeded commodity no rule would create gives way to its twin or is hidden

A commodity an earlier seeding created (`source_systems = P4K`, invisible, without a UEX id) that
holds the GUID of a listed record the seeding rule would not create (REQ-P4K-026) and that no member
row references (`MaterialReferenceParticipant`) is settled before the commodity pass instead of
opening a `SEEDED_NOT_CREATABLE` case:

- **Twin.** When the record's Wiki key (REQ-P4K-070) is its `subtypeGuid` and another live material
  without a P4K GUID holds it as its SC Wiki UUID, that material is the twin. The seeded row gives
  up its P4K identity (GUID and `p4k_subtype_uuid`); the run then matches the twin by its Wiki key
  and stamps it as usual, so it takes the name, the German name and the group the P4K leads and the
  description where it has none. The seeded row is **deleted** when no catalogue row references it
  (`CatalogueMaterialReferences`: a recipe line, a dismantle return, a refinery yield, a price, an
  alias, a refined-from link or a merged material's redirect would refuse the deletion); while one
  does, it is **hidden**
  (`p4k_hidden_at`) under its name followed by its GUID in parentheses, so the twin can take the
  name, and the catalogue row keeps pointing at it.
- **No twin.** Otherwise the seeded row is hidden as an admin's hide would (REQ-P4K-016), as items
  are (REQ-P4K-056).

A row a member references stays a case, and every row stays while a value that might reference its
record cannot be read (REQ-P4K-003). The report logs a deletion as `MERGED name` (the seeded
name and the twin's), a hide as `CHANGED p4k_hidden_at` (with `CHANGED p4k_uuid` and `CHANGED name`
for a hidden row that hands its identity over); a preview reports and writes nothing. Each
retirement is an audit event `CATALOGUE_MATERIAL_LEFTOVER_RETIRED` on the seeded row (`rule`,
`deleted`, `twin`, `run`; REQ-AUDIT-001). On the LIVE 4.10.197 rows Audio-Visual Equipment,
Lastaprene and Lunes (Spiral Fruit) hand their identity to Audio Visual Equipment, Lastaphrene and
Lunes and are deleted; MedPens, OxyPens and Mixed Mining, whose types join no single commodity or
no live twin, are hidden.

**Acceptance**

- [x] An unreferenced seeded commodity whose Wiki key names a twin is deleted, and the twin holds
  its GUID and name after the APPLY and is audited.
- [x] One a catalogue row references hands its identity over and is hidden under a freed name.
- [x] One without a twin is hidden; one a member references stays a case.
- [x] A preview reports the handover and writes nothing.

**Enforced by:** `P4kMaterialLeftoversImportTest` · **Code:** `P4kSeededCommodityRetirement`,
`P4kMaterialRetirement`, `P4kMaterialReferences` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-077 — an admin twin holding the P4K name of a matched material gives way

An invisible material an admin created (`source_systems = MANUAL`) without a UEX id, a P4K GUID, a
`p4k_subtype_uuid` and a SC Wiki UUID, whose name an alias of any source maps to one other
material whose record (by its GUID or its Wiki key) carries that name as its P4K name, is deleted
before the commodity pass when nothing references it (members or catalogue). The run then writes
the P4K name onto the matched material, which would otherwise open a `GUID_CONFLICT` case
(REQ-P4K-024). The report logs `MERGED name`; the audit event is
`CATALOGUE_MATERIAL_LEFTOVER_RETIRED` (`rule=MANUAL_TWIN`). On the LIVE 4.10.197 rows the admin's
"Raw Ouratite" gives way to "Ouratite (Raw)", which the SC Wiki alias "Raw Ouratite" names and
which then takes the name "Raw Ouratite".

**Acceptance**

- [x] An unreferenced admin twin is deleted and the matched material takes the P4K name without a
  case.
- [x] A referenced one stays, and the name conflict stays a case.

**Enforced by:** `P4kMaterialLeftoversImportTest` · **Code:** `P4kMaterialTwins`,
`P4kMaterialRetirement` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-078 — an invisible Wiki-only twin hands its Wiki identity to the material an alias names

An invisible `WIKI_ONLY` material without a UEX id and a P4K GUID, whose name an alias of another
source than the SC Wiki (UEX, refinery screen) maps to one other live material without a SC Wiki
UUID, hands its SC Wiki UUID, key and slug to that material and is deleted, when nothing references
it. The material keeps its UEX name and prices and becomes `BOTH`; the next SC Wiki sync finds it
by the UUID and fills the Wiki-owned columns, and the same APPLY gives it the group of the
`ResourceType` the UUID names, if the catalogue lists one (REQ-P4K-073). Two Wiki-only twins naming
one material settle neither. The run
happens in the P4K APPLY, which sees the row, the alias and the references in one transaction and
holds the lock the SC Wiki and UEX syncs share. The report logs `MERGED name` and `CHANGED
scwiki_uuid`; the audit event is `CATALOGUE_MATERIAL_LEFTOVER_RETIRED` (`rule=WIKI_TWIN`). On the
LIVE 4.10.197 rows "Construction Salvage" and "Construction Rubble" hand their Wiki UUIDs to
"Construction Material Salvage" and "Construction Material Rubble".

**Acceptance**

- [x] An unreferenced Wiki-only twin hands its Wiki UUID to the material a refinery-screen alias
  names and is deleted; the material keeps its name.
- [x] A twin only a SC Wiki alias names stays.

**Enforced by:** `P4kMaterialLeftoversImportTest` · **Code:** `P4kMaterialTwins`,
`P4kMaterialRetirement` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)


## Blueprints

### REQ-P4K-027 — the P4K leads every recipe attribute, and the SC Wiki blueprint sync fills gaps

- **The P4K leads:** the produced item (`producedItemGuid`), `tiers`, mandatory and optional cost
  lines, choose-n selections (`count`, `options`), quantities (the Basetool applies
  `quantityMultiplier`), minimum quality (clamped as REQ-DATA-023 says), craft time, modifiers
  (`propertyGuid`, linear `ranges`), category (`categoryGuid`), `defaultAvailable` and dismantle
  (`{processGuid, tierIndex}` with the exclusions of `craftingGlobal`).
- **Naming:** a blueprint is named through its produced item, never through its own `name`: when
  the produced item resolves, every APPLY sets `output_name` to the item's current name, also on a
  recipe the SC Wiki named; an unresolved item leaves the stored name.
- **Categories:** `blueprintCategories` become the blueprint categories, P4K GUID as identity; they
  do not nest. They carry the run stamp and are swept like the five kinds (REQ-P4K-011). A category
  whose `name` is `null` shows its `className`, as a resource group does (REQ-P4K-025).
- **The SC Wiki blueprint sync** writes only fields the P4K delivers as `null` on a row, and keeps
  writing rows the P4K does not know. Where both have a value and they differ, the P4K value stays
  and the difference goes to `external_sync_report`.
- **Pools:** `blueprintPools` become the blueprint pools (REQ-P4K-106).
- **Unreadable cells** of the produced item, the category, the craft time, `defaultAvailable` and the
  dismantle keep the stored values and their `p4k_*` mirrors (REQ-P4K-003). A recipe and the dismantle
  returns are kept whole and reported when one of their cells cannot be read and no correction
  supplies it.
- **Not imported:** `qualityDistributions`, `qualityQuantizations` and `crafters`.

**Acceptance**

- [x] A line with `quantityScu` 2 and `quantityMultiplier` 1.15 stores 2.3 SCU.
- [x] A choose-2-of-3 selection is stored as one selection with three options.
- [x] A choose-n root's own modifiers are stored as recipe-wide modifiers, an unchanged one is not
  rewritten, the admin recipe view shows them for the whole recipe, and they set no slot's floor.
- [x] A Wiki craft time that differs from the P4K value leaves the P4K value and is reported; on a
  P4K-unknown blueprint the Wiki writes it.
- [x] Every P4K slot and modifier stores the position of its cost; a matching recipe without
  positions gets them in place, neither reported nor rewritten; a Wiki-only slot keeps none.

The first tier is the recipe: LIVE holds one tier per blueprint, and `craftTimeSeconds` and the
dismantle's `tierIndex` name it; a further tier is not stored. The mandatory cost's root selection
is the blueprint's `required_group_count` when it lets the player leave options out (`null` when
every option is required). Each option becomes a `blueprint_requirement_group` (its `slot` the
`group_key`, its `count` the `required_count`, the modifiers of the option and of its nested
selections the group's modifiers) with the resource and item lines under it, depth first, as its
`blueprint_ingredient` lines. The root selection's own modifiers belong to no option: they are the
blueprint's recipe-wide modifiers, `blueprint_requirement_modifier` rows owned by `blueprint_id`
instead of a group (exactly one owner is set), compared, rewritten and carried over like a group's.
The blueprint DTOs expose them as `recipeModifiers`, the recipe views show them as applying to the
whole recipe, and they set no slot's quality floor: the craftability reads only a slot's own
modifiers, and an item order snapshots lines, not modifiers. Each optional cost becomes a group
with `is_optional`, which the craftability and item orders leave out. Both select through `RecipeGroupSelection`: the
craftability counts, of a choose-n recipe, the `n` option groups the member's inventory covers best
(REQ-INV-048), and an item order snapshots the `n` groups the same selection picks against no
stock, the ones with the smallest demand (REQ-ORDERS-025), and the recipe views show an `ADDITIVE` modifier's
values as summands, not factors (REQ-INV-069). A line keeps its `ResourceType` or entity GUID (`p4k_resource_guid`,
`p4k_item_guid`) and links the one commodity the join yields (REQ-P4K-024), else the material an
admin assigned, and an item by its P4K GUID. A modifier keeps `property_guid`; its `property_key`
is the `gameplayProperties` class name without `GPP_` in lower case (the SC Wiki's key), its label
the property's English name, its `value_kind` `MULTIPLIER` or `ADDITIVE`; one range is its band,
several are its segments. The returns are the resource lines of the dismantle's tier, each the
process's `efficiency` share of its stored quantity, without `dismantleExcludedResourceGuids`; the
dismantle time and efficiency come from the process. A recipe or returns equal to the stored ones
are neither reported nor rewritten; a change is one `CHANGED` row (`requirement_groups`,
`dismantle_returns`). A stored recipe equals the P4K's when it holds every value the P4K delivers:
a line's material, item or name and a modifier's stat key or label the P4K leaves `null` are the
Wiki's fill and do not count. A rewrite keeps, where the P4K delivers `null`, what the Wiki filled
on the stored rows: slot names, stat labels, keys and directions, the lines' names, Wiki identities
and links.

**Recipe positions.** Each P4K group and modifier keeps the position of its cost in the tier, the
key a crafting quality belongs to in the p4kx formula contract (`docs/catalog-combat-quality.md`
there, `formulaVersion` 1): `recipe_tier_index`, `recipe_root` (`MANDATORY`, or `OPTIONAL` with
`recipe_root_index`) and `recipe_option_path`, the zero-based option indices from the root cost
down, all as the catalogue's cost `position` states them. A group carries its own cost's position,
a modifier the position of the cost that holds it (an option or a nested selection), a recipe-wide
modifier the mandatory cost's. A position the catalogue states incompletely is stored as none, and
an unknown root is reported as an unknown value (`costLine.position.root`). A row the SC Wiki wrote
has no position. Positions do not count for "equal": an APPLY gives a matching recipe whose
positions differ the P4K's in place, neither reported nor rewritten. The blueprint DTOs expose them
as `recipePosition`, `{tierIndex, slotPath}` in the contract's wire shape: a `mandatory` or
`optional` (with `index`) first step, then one `option` step per index.

The P4K's own value of each led scalar is kept beside it (`p4k_craft_time_seconds`,
`p4k_default_available`, `p4k_dismantle_time_seconds`, `p4k_dismantle_efficiency`), and
`p4k_recipe` marks a recipe the P4K wrote. The SC Wiki blueprint sync writes a led column only where
that value is `null` and reports a differing value as `P4K_DISAGREEMENT`; on a P4K recipe it fills
only the slot names, the stat labels and directions and the lines' Wiki identities and missing
links, and reports a differing quantity. A Wiki line fills only the P4K line of its slot whose
`p4k_resource_guid` / `p4k_item_guid` (or Wiki identity) equals the Wiki's resource-type or item
UUID; a P4K line no Wiki line names stays unfilled. On a P4K-known blueprint a list row that stands
in for a missed detail leaves the recipe, its summary properties, `ingredient_count` and
`game_version_seen` alone, and a `null` Wiki value never clears a led column. The Wiki's tombstone
(`scwiki_deleted_at`) never stamps a blueprint the P4K still lists (`p4k_uuid` set,
`p4k_deleted_at` unset). A Wiki UUID binds to a P4K-seeded blueprint of its key that the P4K still
lists before a retired one, then by P4K GUID. The categories are `blueprint_category` (`p4k_uuid`,
`class_name`, `name`, `name_de` and the P4K stamps), linked as `blueprint.category_id`; every listed
category is created. The SC Wiki's `category_uuid` stays as the Wiki serves it.

**Enforced by:** `P4kBlueprintImportTest`, `P4kBlueprintRecipePositionImportTest`,
`BlueprintRecipePositionDtoTest`, `ScWikiBlueprintSyncServiceTest`,
`BlueprintCraftabilityServiceTest`, `JobOrderItemServiceTest`, `BlueprintMapperTest`,
`AdminBlueprintsPageControllerMvcTest` · **Code:**
`P4kBlueprintReconciler`, `P4kBlueprintRecipeReader`, `P4kBlueprintRecipe`, `P4kRecipeWikiFills`,
`P4kBlueprintCategoryReconciler`,
`ScWikiBlueprintGapFiller`, `RecipeGroupSelection` · **ADR:**
[ADR-0340](../adr/0340-the-p4k-catalogue-leads-blueprints-and-the-sc-wiki-blueprint-sync-fills-gaps.md) · **Issues:** #2892

### REQ-P4K-028 — a blueprint is created when its produced item exists, behind the per-run checkbox

With the per-run checkbox of REQ-P4K-009 ticked, the import creates an unmatched blueprint when its
`producedItemGuid` resolves to an item that exists or is created in the same run; the preview counts
them. Other unmatched blueprints stay match-only and are listed as `UNMATCHED`.

**Acceptance**

- [x] With the box ticked, a blueprint of an existing item is created; one whose item is unknown and
  not seeded is reported `UNMATCHED`.
- [x] A blueprint naming a covered item is linked to the covering item when that item has no
  blueprint of its own, also one known by default and one the SC Wiki listed first.
- [x] A blueprint repeating the item's own is left out and reported `COVERED`; one with another
  recipe or craft time is not linked and reported `BLUEPRINT_CONFLICT` with both blueprints named.
- [x] Two covered items whose blueprints differ, for an item without one, are a conflict; two
  identical ones link the same one. The order of the catalogue changes neither.
- [x] A preview reports the same as the APPLY, and a second import changes nothing.
- [x] A curator's correction of the produced item and a stored blueprint of the item win.
- [x] The SC Wiki blueprint sync leaves the link in place.

**Blueprints of a covered item.** An item record another item's row covers (REQ-P4K-054) has no row,
so a blueprint naming it would have no item. Such a blueprint is decided against the covering
item's other blueprints:

- **None there:** it is linked to the covering item, which gives it its `output_item_id` and its
  name. `produced_item_guid` keeps the GUID the record states (REQ-P4K-029), and the blueprint keeps
  its own GUID, so the pools and contracts that name it reach it.
- **An identical one there:** it is left out as a duplicate, `COVERED` in the report, also when the
  Basetool already stores it. Identical means the same recipe and the same craft time, both known.
- **A differing one there:** it is not linked. The report lists it as `BLUEPRINT_CONFLICT`: the row's
  record is the blueprint, `old_value` the item's name and `new_value` the keys of the item's other
  blueprints. It opens no review case. A conflicting blueprint the Basetool does not store is listed
  as `UNMATCHED` as well.

"There" means: a listed blueprint that names the item itself, an active stored blueprint of the item
that this run does not retire, and a blueprint an earlier import linked. A run whose blueprint sweep
is held back (REQ-P4K-011) retires none. A link once made therefore stays while its item covers the
record and is not hidden beside a visible covering one, also when the item later gets a blueprint of
its own; the report then lists the conflict, whether the two differ or not. A blueprint that moves to
another item of the same name is reported with the GUIDs of both. When
several blueprints of covered items compete for an item without one, they must all be identical; a
stored one is linked before a new one, one a GUID conflict holds for review (REQ-P4K-007) after all
others, then the one with the smallest GUID. When the sweep retires the stored row of a GUID the
catalogue no longer lists, an identical record that waits for the item gets the link in the same run,
also when the record under the retired row's key is held for review;
should an admin later give that stored row the new GUID, both are linked and the report lists the
conflict. The origin of the link is the strictest
one of the produced item's GUID and of the name, type, sub-type and size of both items
(REQ-P4K-085).

A created blueprint has no `scwiki_uuid` until the SC Wiki lists it; the Wiki sync then finds it by
its P4K GUID or its key and fills the UUID. It is named through its produced item: `output_name` is
the item's name.

**Enforced by:** `P4kImportServiceSeedingTest`, `P4kCoveredBlueprintImportTest`, `P4kCoveringItemsTest`,
`ScWikiBlueprintSyncServiceTest`, `catalogue-admin.test.mjs` · **Code:** `P4kCoveredBlueprints`,
`P4kPlacedBlueprint`, `P4kCoveringItems`,
`P4kBlueprintReconciler`, V591 · **ADR:** [ADR-0340](../adr/0340-the-p4k-catalogue-leads-blueprints-and-the-sc-wiki-blueprint-sync-fills-gaps.md) · **Issues:** #2892

### REQ-P4K-029 — the import stores the produced item's GUID that keys a member's blueprints

The import stores `producedItemGuid` on every matched `blueprint` row. It is the key of a member's
personal blueprints (a product, keyed by the produced item's DataForge GUID, never a Wiki UUID), so
the key does not depend on a matched `game_item`. A personal-blueprint row that resolves to no GUID
or to several keeps its name key as a fallback, opens a review case (REQ-P4K-016), and is upgraded
by a later run that resolves it. A name key still resolves after an APPLY or the SC Wiki sync
renamed its blueprint, since the replaced output name stays a name of the product (REQ-P4K-079). The name resolution, the
merge of a fallback row into a GUID row and the exchange's `guid` field are the personal-blueprint
and exchange requirements' (REQ-INV-006, REQ-INV-019, REQ-XCH-012's blueprint reference).

**Acceptance**

- [x] A matched blueprint stores its `producedItemGuid`, also when no `game_item` carries that GUID.
- [x] A fallback row whose product resolves in a later run is upgraded to the GUID key and its
  review case closed.

The import writes `blueprint.produced_item_guid` as a P4K-owned column. A fallback name key's
case is a `BLUEPRINT` case with the reason `PRODUCT_KEY_UNRESOLVED` (no GUID) or
`PRODUCT_KEY_AMBIGUOUS` (several), keyed by a name-based UUID of the name key; its report row
names the key as class name and the product as English name. A run that resolves the key
closes the case as `RESOLVED`, which only a run sets. Only an APPLY moves keys and opens or
closes cases; a preview reports the same `REVIEW` rows, read against the GUIDs already stored.

**Enforced by:** `PersonalBlueprintKeyBackfillTest`, `P4kBlueprintFormerNameImportTest` · **ADR:**
[ADR-0343](../adr/0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md) · **Issues:** #2893

### REQ-P4K-079 — an output name a rename replaces stays a name of the blueprint's product

When an APPLY writes a new `output_name` onto a blueprint (REQ-P4K-027), or the SC Wiki blueprint
sync does on a blueprint the P4K does not know, the replaced name stays a name of the blueprint's
product: `blueprint_former_name` (V437) keeps it, unless it normalises to the new name or to a name
already kept. Moving the members' fallback keys (REQ-P4K-029, `PersonalBlueprintKeyUpgrade`)
resolves a name key through the current output names and the kept ones alike, so a key derived
from the old name moves to the product in the APPLY that renames it, or in the next APPLY after a
Wiki rename, while no other product carries that name; a name two products carry stays
`PRODUCT_KEY_AMBIGUOUS`. The new products a member may pick are still offered by their current
names only. A preview keeps nothing.

V437 derives the names earlier APPLYs replaced from their change reports (`p4k_import_change`,
`kind = BLUEPRINT`, `change_type = CHANGED`, `field_name = output_name`): each old name that
belonged to one product (the produced-item GUID, else the current name) is kept on its blueprint.
V518 recovers the names no change report holds, those the Wiki sync replaced while it kept none: a
name key the members' blueprints, the default set or the aliases hold, which no active blueprint
carries as output name or kept name, and whose held rows that name an item all name the same one,
is kept, as the rows' name, on the active blueprints producing that item while they make one
product. On LIVE these are the six `PRODUCT_KEY_UNRESOLVED` cases of the racing helmets and suits
the Wiki renamed before the P4K knew them ("BlackFire Racing Helmet" → "Neutrino Racing Helmet
BlackFire", and the BlueFlame and WhiteHot sets); the next APPLY closes them as `RESOLVED`.

**Acceptance**

- [x] A member's key of a blueprint's former name moves to the product's GUID key in the APPLY that
  renames it, and no case opens.
- [x] A former name another product carries keeps the member's key and its ambiguous case.
- [x] A preview keeps no former name.
- [x] V437 keeps a replaced name of one product and leaves out a name several products carried.
- [x] The SC Wiki sync keeps the output name it replaces, and not a name that keys the same as the
  new one.
- [x] V518 keeps the name of a held key whose rows name one item on the blueprint producing it, and
  the next APPLY moves the member's key to the product's GUID key; it leaves out a key whose rows
  name two items, a name an active blueprint carries and an item two products produce.

**Enforced by:** `P4kBlueprintFormerNameImportTest`, `V437BlueprintFormerNameMigrationTest`,
`V518BlueprintFormerNameRecoveryMigrationTest`, `ScWikiBlueprintSyncServiceTest` · **Code:**
`P4kBlueprintReconciler`, `ScWikiBlueprintSyncService`, `Blueprint#keepFormerName`,
`BlueprintProductService` · **ADR:**
[ADR-0396](../adr/0396-the-p4k-import-keys-commodities-by-their-resource-type.md)

### REQ-P4K-030 — a crafted item's blueprint stat base values come from the P4K, and the SC Wiki fills gaps

A blueprint modifier names a gameplay property (`propertyGuid`), joined to the `className` of its
`gameplayProperties` entry; `BlueprintStatProperty` maps that `className` to the stat field by the
contract's fixed table "From a gameplay property to a stat field". `game_item_stat` gains a `source`
column (`P4K`, `SCWIKI`):

- the import writes the base value from `stats` for every item the catalogue covers
  (`P4kItemStatReconciler`), replacing an SC Wiki value; a P4K value an item no longer carries is
  removed while the catalogue's `items` are `complete`, unless the catalogue leaves it unstated or
  the mass guard holds it (REQ-P4K-012);
- a property is unstated when the reduced catalogue names the gap of its source in the item's
  stats and holds no value for it: a weapon that may fire ammunition the catalogue does not link
  leaves `GPP_Weapon_Damage` unstated, and an attachable modifier with an authored effect that may
  hold its weapon modifier leaves its three salvage values unstated (REQ-P4K-082); a stored P4K
  value of an unstated property stays, and a mining laser, which fires no ammunition, keeps its
  beam damage;
- the SC Wiki writes only where no P4K value exists; a Wiki value that differs from the P4K value by
  more than **1 % relative** goes to `external_sync_report` as one `P4K_DISAGREEMENT` event of the
  Wiki run, its `detail` `column=game_item_stat.<property>;stored=…;source=…`;
- a duplicate merge (REQ-DATA-032…038) keeps the retired row's P4K value over the survivor's Wiki
  value of the same stat;
- the three recoil keys stay without a source (p4kx maps recoil and reload to no stat field); the
  spread (five numbers, no single base value) and the two crafter properties map to none either,
  so 22 of the table's 29 class names map to a `BlueprintStatProperty`;
- where the table names a list or a damage object, the value is one number: `GPP_Weapon_Damage`
  is the sum of a gun's six `weapon.ammo.damage` types, else of the mining beam's (`hitType`
  `ElectricArc`) `damagePerSecond`, which never stands in for an unstated ammunition damage; an
  unstated or negative damage type leaves the sum without a value, never with the sum of the
  others; `GPP_Weapon_FireRate` is the first fire mode that states a `fireRate`;
  `GPP_Armor_DamageMitigation` reads `physical.multiplier`, as the SC Wiki does;
- a weapon's damage and fire rate are also stored per fire mode and ammunition in
  `game_item_weapon_mode` (ADR-0449), written by the P4K import only, from
  `projections.weaponCombatBases`: one entry per ammunition a mode fires, the primary first, with
  the mode's slot and kind, the ammunition's role, the projectiles per discharge, the damage of one
  projectile (the sum of its six damage types times the launcher multiplier, none when a type is
  unstated or negative), the discharges per minute, a beam's damage per second and the origin of
  the weapon's stats (REQ-P4K-085). A row of model `nominalBullet` or `burst`
  carries values; a burst's discharges per minute are the rate within the burst, and a burst of a
  projectile without damage states its rate only. A charged mode lists the shot its `charge` row
  links at full charge: the shot's damage times `maxChargeModifier.damageMultiplier`, with no
  fire rate, which the charge time decides. A row of model `beam` carries no values of its own:
  its entry states the damage per second (`damage_per_second`) of the beam node it names in
  `configurations.weaponActions` — joined by `ownerGuid` and `componentOrdinal`, the row's
  `actionSourceValueOrdinal` matching the node's `sourceValueOrdinal` — read from
  `kind.value.damagePerSecond` in `damagePointsPerSecond`: the sum of a `channels` payload's six
  damage types or a `parameters` payload's `damageTotal`, without projectiles, damage per
  projectile or fire rate. Another payload or unit, an unstated or negative damage type, a total
  that is not positive and a node that is not there state none; identical beams of a parallel mode
  add up, and a charged beam states none. The entry also states the node's damage ranges in metres
  (`full_damage_range`, `zero_damage_range`), read from `kind.value.fullDamageRange` and
  `zeroDamageRange` where `fullDamageRangeUnit` and `zeroDamageRangeUnit` are `metres` (p4kx 0.5.3
  and later): a range that is absent, in another unit or not positive is unstated, a pair whose
  zero-damage range lies below its full-damage range states neither, and parallel beams keep the
  ranges of one. A tool beam's mode has a kind of its own, after the node its slot points at: a
  salvage or repair beam (`salvageRepair`) is `SALVAGE_REPAIR`, a healing beam (`healingBeam`)
  `HEALING`, a gathering beam (`gatheringBeam`) `GATHERING` and a tractor beam (`tractorBeam`)
  `TRACTOR`. A mode that names no node, or one without a kind or whose kind names no type, is `OTHER`;
  a type of the wrong form or an unknown one is reported and keeps the stored modes (REQ-P4K-003).
  Every entry of a tool beam's mode states the node's own values from its `kind.value`, which no
  quality changes: a salvage or repair beam's `maxHealthRepairRate`, `maxDamageMapRepairRate`
  and `materialEfficiency` (`health_repair_rate`, `damage_map_repair_rate`,
  `material_efficiency`), a healing beam's `mSCUPerSec` in thousandths of an SCU per second
  (`healing_dose_rate`) and a gathering beam's `collectionRate` (`collection_rate`); a value that
  is absent or not positive is unstated, and a weapon whose modes state tool values only lists
  them. A tractor beam's values stay the item's stats. A charged mode without a charge, a multiplier or a linked shot, and a mode of another
  model, list one entry without values; a weapon none of whose modes states a value lists none. A weapon whose ammunition is unstated or whose
  entries the import cannot all read and place keeps its stored list (REQ-P4K-003), and entries the
  weapon no longer carries are removed while `items` are `complete` and the mass guard
  (REQ-P4K-012) allows it.
  `GPP_Weapon_Damage` and `GPP_Weapon_FireRate` stay the single value beside it, the one the SC Wiki
  is compared with; a duplicate merge moves the retired item's entries to a survivor without any
  and archives both lists. The recipe response carries the list as `weaponModes`;
- a projectile entry also stores its flight distance in metres (`flight_distance`), read from the
  row's `nominalFlightDistance` (speed times lifetime); absent, unreadable or not positive is
  unstated, and a charged shot keeps the distance of the shot it charges. Each entry of `weaponModes`
  carries `flightDistance` and the two values the Basetool derives from its stored inputs by the
  p4kx weapon projection (`formulaVersion` 1): `alpha`, projectiles per discharge times the damage
  of one projectile, and `nominalDps`, alpha times the discharges per minute over 60. A burst,
  charged, beam or tool entry has neither, and a missing input leaves them `null` (ADR-0449
  Amendment 6). The `nominalDps` of a sequence is that of all its steps (REQ-P4K-119, REQ-LCALC-004),
  the same on each entry of the mode, and `nominalDpsAssumptions` names what it rests on (ADR-0449
  Amendment 7). p4kx's own `alpha` and `nominalDps` are not stored; a test checks the derivation
  against them;
- the catalogue carries the raw damage multiplier; the `1 − multiplier` mitigation conversion stays
  in the Basetool for both sources;
- the recipe view shows every value as REQ-INV-069 says, and its tooltip names the source (P4K or SC
  Wiki); no Build stamp is shown;
- `basetool_catalogue_items_with_stats` gains a bounded `source` label, and the
  `ScWikiItemStatsMissing` alert fires only for items neither source covers;
  `basetool_catalogue_weapons_with_fire_modes` counts the weapons with a list, and
  `P4kWeaponFireModesMissing` fires when none has one while P4K values exist;
  `basetool_catalogue_weapon_projectile_modes{flight_distance}` counts the projectile entries with
  and without a flight distance, and `P4kWeaponFlightDistanceMissing` fires when none has one.

**Acceptance**

- [x] An item with a P4K shield `maxHealth` stores it with source `P4K`; a Wiki value 0.5 % off is
  not reported, 2 % off is.
- [x] An item the catalogue does not cover takes the Wiki value with source `SCWIKI`.
- [x] The armour mitigation is `1 − multiplier` for both sources.
- [x] Every `className` of the contract's table maps to a `BlueprintStatProperty`, or to none
  where the table names no stat field.
- [x] A stored P4K weapon damage stays when the reduced catalogue lacks the weapon's ammunition.
- [x] A shotgun's mode lists each ammunition, the primary first, with its projectiles per discharge,
  damage per projectile and fire rate; a charged mode lists its shot at full charge without a
  fire rate, and a burst its rate within the burst.
- [x] A projectile or a mining beam with an unstated or negative damage type states no damage, in
  the fire modes and as `GPP_Weapon_Damage`; the mode keeps its other values.
- [x] A beam mode lists the damage per second of the beam node it names, its summed channels or its
  parameters' total; a node that is not there, an absent payload and another payload or unit state
  none, never zero.
- [x] A beam mode lists the damage ranges of its beam node in metres; a range in another unit, one
  that is not positive and a pair out of order state none, and a beam with ranges but no damage
  states its ranges.
- [x] An unchanged catalogue keeps the same entries; an unstated ammunition keeps the stored ones; a
  list the weapon no longer carries is removed only from a complete catalogue.
- [x] A salvage or repair, healing, gathering and tractor beam's mode takes its own kind; the first
  three state their repair rates and material efficiency, dose rate and collection rate, a value
  that is not positive states none, and a weapon with tool values only lists its modes.
- [x] A shotgun entry with 8 projectiles has an alpha of 8 × the damage per projectile and a damage
  per second of alpha × fire rate / 60; a burst or charged entry has neither.
- [x] The flight distance is imported per entry in metres; an unreadable or non-positive one is
  unstated and counted as `unstated` by the gauge.
- [x] The derived alpha and damage per second equal p4kx's projection for every `nominalBullet`
  row of the fixture; for a sequence's row, whose damage per second is that of one action, the alpha
  alone.

**Enforced by:** `P4kItemStatImportTest`, `P4kItemStatExtractorTest`, `BlueprintStatPropertyTest`,
`GameItemStatWriterTest`, `ScWikiItemStatExtractorTest`, `ItemReconciliationIntegrationTest`,
`P4kReducedImportTest`, `P4kReducedWeaponModesTest`, `P4kReducedWeaponActionsTest`,
`P4kReducedLiveCatalogueTest`,
`P4kFireModeReconcilerTest`, `P4kWeaponModeImportTest`, `BlueprintProductServiceTest`,
`BlueprintWeaponModeDtoTest`, `P4kWeaponProjectionParityTest`, `CatalogueStatBusinessGaugesTest` ·
**Code:** `GameItemStatSource`, `P4kItemStatExtractor`, `P4kItemStatReconciler`,
`GameItemStatWriter`, `P4kReducedWeaponModes`, `P4kReducedWeaponActions`,
`P4kReducedWeaponPlaces`, `P4kFireModeReconciler`, `GameItemWeaponMode`, `BlueprintWeaponModeDto`, V356, V490, V507, V508, V515,
V522 · **ADR:** [ADR-0342](../adr/0342-blueprint-stat-base-values-come-from-the-p4k-catalogue-and-the-sc-wiki-fills-gaps.md) (supersedes [ADR-0309](../adr/0309-blueprint-stat-base-values-come-from-the-sc-wiki-item-payload.md)'s source decision; replaces
REQ-DATA-027), [ADR-0449](../adr/0449-a-weapons-damage-and-fire-rate-are-stored-per-fire-mode-and-ammunition.md) · **Issues:** #2927, #3040, #4005, #4129

## Ships

### REQ-P4K-031 — the P4K leads a ship type's base data; cargo is the complete freight only

- **The P4K leads** a matched `ship_type`'s identity (unique `p4k_uuid`), `class_name`,
  manufacturer (`manufacturerGuid`), `name`, `name_de`, `crewSize`, `role`, `career`, `mass`,
  `hullHealth`, `size`, `vehicleKind` and the `insurance` facts. The Wiki and UEX write these only on
  rows without a P4K GUID; disagreements go to `external_sync_report`.
- **Cargo:** the normal cargo capacity is the freight alone: `projections.shipBaseFacts[].cargo`
  states `freight`, `crafting` (workbenches and fabricators) and `mining` (mined material) apart, and
  `scu` as the installed total of all three. A role counts only while its `complete` is `true`.
  - The complete freight leads `scu` and `freight_scu`; crafting and mining go into `crafting_scu`
    and `mining_scu`, the installed total, while `scuComplete`, into `installed_scu` (`V592`), each
    with the origin of its own marker; an empty marker counts as encrypted and leaves the value
    confirmed. No planning reads those three.
  - An incomplete role changes no stored value of it; a confirmed freight stays confirmed and loses
    its origin (REQ-P4K-085). While all three are incomplete, only the installed total is written. A
    corrected cargo stands either way. A stored `scu` that differs from the installed total goes to `external_sync_report` with
    `freightComplete=false` while the freight is incomplete.
  - A `scu` that equals the installed total while the freight was never confirmed
    (`freight_complete` `false`) is that total, not a capacity: every reader gets an unknown
    capacity, UEX may replace the value, and it is cleared once the installed total changes.
  - A negative total, and a total, a `complete` or a list of mounts of another form, is unreadable
    (REQ-P4K-003): the stored values stay and the report names the column, for the mounts
    `cargo.mounts`.
  - Each default grid's purpose is stored on its loadout port (REQ-P4K-040). Capacities are never
    added up from the mounts: a complete role is taken as stated, also when a workbench's mount leads
    to no placement or its grids add up to another amount. The import does not compare the two.
- **Fuel:** the catalogue states no fuel total, so the import sums it: `fuel_hydrogen` is the
  capacity (REQ-P4K-100) of every item of type `FuelTank` the ship's default loadout mounts, nested
  ports included, and `fuel_quantum` that of every `QuantumFuelTank`, both in SCU rounded to three
  decimals. An `ExternalFuelTank` carries fuel for other ships and does not count. A sum is derived
  only while the items, the loadouts and the fuel tanks are complete; it stays unstated when a port
  that admits a fuel tank holds an occupant the catalogue cannot name or a tank whose capacity is
  unreadable, and a fuel without a tank in the loadout stays unstated as well. Each sum takes the
  strictest origin of its tanks' capacities and ports. Only the P4K import writes the fuel; UEX
  states it for a handful of ships in mixed units.
- **UEX keeps** store URLs, purchasability and prices. `shipStoreSlugs` is curated, not extracted:
  it cross-checks the UEX store URL into `external_sync_report` and gives the row holding each
  active binding's GUID its RSI identity (REQ-P4K-087). Dimensions stay with the Wiki.
- **Seeding** follows REQ-P4K-009.

**Acceptance**

- [x] A ship with 12 SCU freight and a 2 SCU workbench has a cargo of 12, a workbench storage of 2
  and an installed total of 14 SCU; a stored 14 becomes 12 with the next import.
- [x] A ship whose freight is incomplete keeps the stored value and reports a difference; a stored
  value that is only the installed total is no capacity for any reader, and UEX may replace it.
- [x] Incomplete roles write the installed total alone; a confirmed 0 stays 0.
- [x] Incomplete roles and then complete ones turn a stored 14 into unknown and then 12, and a
  corrected cargo stands through both.
- [x] A complete role counts although a workbench's mount leads to no placement.
- [x] A freight or a list of mounts that cannot be read, or a negative total, keeps the stored values
  and is reported.
- [x] An encrypted role is left out of the public Exchange row alone; the other roles stay in it.
- [x] A corrected cargo or workbench storage replaces the catalogue's value on every import.
- [x] A UEX sync leaves the P4K crew and role of a P4K-known ship.
- [x] A store slug that maps to another ship than the UEX URL is reported, nothing is written.
- [x] An exosuit of the reduced catalogue is stored with the vehicle kind `EXOSUIT`.
- [x] A ship's hydrogen and quantum fuel are the sums of its default loadout's fuel tanks, external
  tanks left out; an unresolved tank port, an unnamed occupant of one or an unreadable tank
  capacity leaves the fuel unstated, and the stored value stays.
- [x] A UEX sync leaves a ship's fuel as it is.
- [x] A freight that turns incomplete leaves the confirmed one in place, without its origin
  (REQ-TRADE-018).
- [x] The hangar shows workbench and mining storage as chips of their own, none for 0 or unknown.

The columns: `crewSize` → `crew_max` (the game has no minimum crew, so `crew_min` stays with UEX;
the UEX sync and an APPLY lower a `crew_min` above `crew_max` to it), `role` and `career` → `role` and `career` (the English label), `mass` → `mass`, `hullHealth` →
`health`, `size` → `size_class`, `vehicleKind` → `vehicle_kind` (`SPACESHIP`, `GROUND_VEHICLE`,
`EXOSUIT`; another value is an unknown closed-set value of REQ-P4K-003), `itemPortTags` and
`requiredItemTags` → `item_port_tags` and `required_item_tags` (REQ-P4K-102), the container sizes
its freight grids take → `cargo_container_scu` (REQ-P4K-104), its power pools → `power_pools`
(REQ-P4K-119), `insurance` → `insurance_*`,
`cargo.freight` → `scu`, `freight_scu` and `freight_complete` (`V549`), `cargo.crafting` →
`crafting_scu`, `cargo.mining` → `mining_scu`, `cargo.scu` → `installed_scu` (`V592`), the fuel sums → `fuel_hydrogen` and
`fuel_quantum`; `name_de` comes with REQ-P4K-023. On a matched row the import writes a non-null
catalogue value over a different stored one and logs it as `CHANGED`; a `null` never clears. A
name another ship type already holds is not taken (`name` is unique) and is reported instead. The
Wiki and UEX write a led column on a P4K-known row only while it is empty (`P4kLedColumns`); every
disagreement is one `P4K_DISAGREEMENT` event of the writing source's run, its `detail` holding
`column=…;stored=…;source=…` entries.

**Enforced by:** `P4kShipPrecedenceTest`, `UexVehicleServiceUuidMatchTest`,
`ScWikiVehicleSyncServiceTest`, `P4kReducedImportTest`, `P4kEnumCheckConstraintTest`,
`P4kShipFuelsTest`, `P4kFuelCapacityImportTest`, `P4kVehicleTagImportTest`,
`P4kCargoContainerImportTest`, `P4kCargoRoleImportTest`, `P4kReducedShipCargoTest`,
`ShipTypeTradeCapacityTest`,
`HangarPageControllerMvcTest` · **Code:** `P4kShipBaseData`, `P4kReducedShips`,
`P4kReducedShipCargo`, `ShipType.cargoCapacityScu`, `P4kShipFuels`, `P4kShipStoreSlugCheck`,
`P4kLedColumns`, V484, V509, V512, V514, V549, V592 · **ADR:** [ADR-0341](../adr/0341-the-p4k-catalogue-leads-a-ship-types-base-data-and-ship-types-match-by-class-name-before-name.md) · **Issues:** #2897

### REQ-P4K-032 — ship types match by GUID and class name first, by name last, and never pick a duplicate

The hangar import (`ShipTypeMatcher`) and the exchange's `SHIP_TYPE` reference (REQ-XCH-012) match
in this order: P4K GUID / class name, then the UEX id and the curated alias of [ADR-0307](../adr/0307-uex-vehicles-reach-their-ship-type-through-a-curated-class-name-alias.md)
(REQ-DATA-026), then, for the exchange, the store name of an RSI identity (`rsiName`,
REQ-P4K-087), then the name as the last step. A name that matches several ship types answers
`ambiguous` with at most ten `{bt, name}` candidates, never the first duplicate. Every step asks the
live ship types first; a retired one (REQ-P4K-013) answers only when no live one does, so it never
ties with or shadows its live successor.

The P4K import's own ship matching tries, after the GUID, follower and Wiki-UUID steps and before
the class name, the single row holding the RSI ship id an active `shipStoreSlugs` binding ties to
the record's GUID (REQ-P4K-087), so a type the pledge dataset created takes its GUID once the game
files list the ship.

**Variants:** a class name resolves to the `ship_type` that carries exactly that class name; if none
does and the record has `variantOf`, it resolves to the ship type of the group's base. Variants are
never merged automatically.

**Acceptance**

- [x] Two ship types with the same normalised name answer `ambiguous` with both candidates.
- [x] A variant's class name resolves to its own ship type when one exists, else to its base's.
- [x] A class-name match wins over a different ship type of the same name.
- [x] A live ship type wins over a retired one that shares its keys; a retired one still answers
  when no live one matches.

An APPLY keeps the variant groups in `ship_type_p4k_variant` (variant GUID, class name, base GUID);
a complete ships kind deletes the variants it no longer lists as far as the mass guard allows
(REQ-P4K-012), and one that lists no variant at all deletes nothing. A variant whose `variantOf`
cannot be read stays (REQ-P4K-003). The hangar import's uploads carry
only names and slugs, so it takes the name stages, which there also match each catalogue name
without its manufacturer word, and then the slug; rows of one ship count as one, and a name or slug
that finds several ships is left for the member to choose
([REQ-HANGAR-019](personal-hangar-overview.md#req-hangar-019--the-import-matches-names-without-the-manufacturer-word-and-lets-the-member-choose)).

**Enforced by:** `ShipTypeMatcherTest`, `ExchangeResolveServiceTest`, `P4kShipPrecedenceTest` ·
**Code:** `ShipTypeMatcher`, `P4kShipVariants` · **ADR:** [ADR-0341](../adr/0341-the-p4k-catalogue-leads-a-ship-types-base-data-and-ship-types-match-by-class-name-before-name.md) ·
**Issues:** #2897

### REQ-P4K-050 — a ship a stored ship type already stands for needs no row and no review case

Most ship records of a build are copies of a ship that already has a ship type: NPC crews, mission
targets, wrecks, tutorial and event editions. They share the ship's in-game name and often its
variant group (`variantOf`). A copy does not get a row of its own, and it does not open a
`GUID_CONFLICT` case. It is **covered** by the stored ship type when the class or name step of the
match (REQ-P4K-007) finds a ship type that carries the same in-game name and either

- holds a P4K GUID of the copy's variant group, the copy being a variant (`variantOf` set), or
- the copy is a ship no player owns (`playability` `ai`, `mission` or `special`).

A record its `_GS` record supersedes is covered when no ship type holds it and one holds the `_GS`
record (REQ-P4K-053).

The base of a group is never covered by a ship type holding one of its variants: that ship type is
stamped with the wrong member of the group, which stays a case. A covered record is listed as
`COVERED` in the change report; nothing is stamped, created or reviewed.

An APPLY settles the ship cases (`GUID_CONFLICT`, `UNCLEAR_PLAYABILITY`, `SEEDED_NOT_CREATABLE`)
itself, as it does those of rows without a GUID of their own (REQ-P4K-016): an open case the run
no longer finds is closed as `RESOLVED`, and a closed one it finds again reopens. A complete ships
kind settles every case, a partial one only those of the GUIDs it lists; a case an admin decided is
never touched, nor one with a queued ship repair.

**Acceptance**

- [x] An NPC ship of a stored ship type's name and a player variant of a stored base are covered:
  no row, no case, a `COVERED` report row.
- [x] The base of a group stays a `GUID_CONFLICT` case against a ship type holding one of its
  variants.
- [x] An APPLY closes an open ship case it no longer finds, also one whose record left the
  catalogue.

**Enforced by:** `P4kShipCoverageTest`, `P4kShipCoverageImportTest` · **Code:** `P4kShipCoverage`,
`P4kRowMatcher`, `P4kShipReconciler`, `P4kRunResolvedCases` · **ADR:**
[ADR-0392](../adr/0392-the-p4k-import-resolves-ship-identity-conflicts-itself.md)

### REQ-P4K-051 — a ship type's P4K identity follows its base and the record that replaced it

A complete APPLY moves a ship type to another P4K GUID by itself, as a confirmed repair would
(REQ-P4K-049), in two cases:

- **Edition to base.** The ship type holds the GUID of a `player` variant whose group base carries
  the same in-game name, is a `player` ship and is held by no ship type (as `p4k_uuid` or as
  `external_uuid`); `ANVL_Carrack_BIS2950` gives way to `ANVL_Carrack`. A ship type holding an NPC
  variant never moves to the base.
- **Departed to successor.** The ship type's GUID is no longer in the complete catalogue, and
  exactly one `player` ship heading its group, held by no ship type, carries one of the ship type's
  names (`name`, UEX `name_full`, Wiki `game_name`) as its in-game name; `AEGS_Hammerhead` gives
  way to `AEGS_Hammerhead_GS`.

A target two ship types would take moves neither, and a ship type an admin queued a repair for,
hid or retired through a case is left to that. The move must pass every check of a confirmed
repair: a player base with a known vehicle kind and a class name no other record repeats; GUID,
class name and name held by no other live ship type; every same-name record a variant of the base
that no other live ship type holds; resolvable paints, one whose ship list cannot be read included;
a ship loadout with a port tree; base data that replaces every stored fact.

A stored description stays where it differs from the target's: it describes the same ship,
usually comes from the SC Wiki, and the P4K only fills a description that is empty. Only a
description, English or German, that is the edition's own P4K text where that differs from the
base's holds the move back, since no later run would replace it; an admin's confirmed repair
(REQ-P4K-049) is held back the same way. A departed ship type has no edition text and keeps its
descriptions. It alone needs no resolvable paints, since its own record and its paint links left
with its GUID: a successor paint whose item the Basetool lacks links nothing, as for any other
ship (REQ-P4K-041), until an import finds the item.

A moved ship type's issues are reported as for every other ship. The run writes the base data as
for a matched ship and reports the move as `CHANGED p4k_uuid`; the sweep then finds the GUID
listed.

A game UUID (`external_uuid`) that was the GUID the ship type leaves moves with it to the target
and is reported as `CHANGED external_uuid`, unless another ship type holds the target as its game
UUID. The game UUID stays the one the P4K GUID confirms, so the UEX and SC Wiki syncs keep writing
the ship type (REQ-DATA-041); left on the edition's GUID, it would be unconfirmed and would differ
from the base's UUID both sources serve, and each sync would refuse the row as a conflicting
identity. Any other game UUID stays. Migration V519 moves the game UUID of every ship type a
recorded `CHANGED p4k_uuid` took from it, under the same condition.

**Acceptance**

- [x] A ship type stamped with an edition moves to its unclaimed base of the same name without a
  case.
- [x] A ship type whose GUID left the catalogue follows the one player record carrying its name,
  and the sweep does not stamp it.
- [x] Two candidate successors, a target another ship type holds and a target two ship types would
  take move nothing.
- [x] A departed ship type follows its successor though a paint of the successor has no item or
  its descriptions differ, and keeps them; an edition still waits while a paint of its base has
  no item.
- [x] An edition, and an admin's confirmed repair of one, moves to its base though its English and
  German descriptions differ from the base's, and keeps them; an edition waits while its English
  or its German description is its own P4K text that differs from the base's.
- [x] A game UUID that was the edition's or the departed GUID moves with the ship type and is
  reported, a preview reports it without writing it, and a game UUID of another vehicle stays
  (`P4kShipIdentityFollowImportTest`); V519 moves only the game UUID a recorded move left behind
  and no other ship type holds as its game UUID (`V519ShipTypeGameUuidMoveMigrationTest`).

**Enforced by:** `P4kShipIdentityMovesTest`, `P4kShipIdentityFollowImportTest`,
`P4kShipBaseRepairImportTest`, `V519ShipTypeGameUuidMoveMigrationTest` · **Code:**
`P4kShipIdentityMoves`, `P4kShipBaseRepairs`, `P4kShipBaseData`, `P4kShipReconciler` · **ADR:**
[ADR-0392](../adr/0392-the-p4k-import-resolves-ship-identity-conflicts-itself.md)

### REQ-P4K-052 — a seeded NPC ship type nothing references retires itself

An earlier seeding created ship types for records that are NPC ships (`ai`) or mission targets
(`mission`), which no rule creates any more (REQ-P4K-009). Before it matches, an APPLY retires each
such ship type that no module references. The modules are asked through
`ShipTypeReferenceParticipant`: hangar ships, mission units, mission template units, journaled
exchange ship states, the items the catalogue links to a vehicle and the ship types the loaner
matrix's texts map to (REQ-HANGAR-027). A retired ship type is hidden
as by an admin's hide (REQ-P4K-016) and gives its in-game name up for its record's class name,
unless another ship type already carries that class name. The ship it copies can then take the
name. Matching leaves it alone and opens no `SEEDED_NOT_CREATABLE` case for it, now or in a later
run. A referenced one stays a case (REQ-P4K-010). The report lists the hide and the rename as
`CHANGED`; a preview reports them and writes nothing.

**Acceptance**

- [x] An unreferenced seeded NPC ship type is hidden, renamed to its class name and opens no case,
  also in the next APPLY.
- [x] A seeded NPC ship type a hangar ship, an exchange journal entry or an item references stays
  visible and opens a case.

**Enforced by:** `P4kSeededShipRetirementImportTest` · **Code:** `P4kSeededShipRetirement`,
`ShipTypeReferenceParticipant` and its implementations · **ADR:**
[ADR-0392](../adr/0392-the-p4k-import-resolves-ship-identity-conflicts-itself.md)

### REQ-P4K-053 — a second ship type of a record's ship is merged into the row of its GUID

The Wiki and UEX create a ship type when their name steps find none, so a game ship can end up
with a second row beside the one holding its P4K GUID. After retiring the seeded NPC ship types
(REQ-P4K-052) and before it matches, an APPLY merges such a twin into the row of its ship through
the ship-type merge (REQ-DATA-042). The row it is merged into holds a GUID the catalogue lists and
is neither retired nor retiring. A row without a P4K GUID is a twin of, in this order:

1. the row whose GUID is its Wiki UUID — the Wiki files a vehicle under the UUID the game gives the
   record;
2. else the single live row holding an RSI identity whose slug is the last path segment of its UEX
   store URL (REQ-P4K-087, merge reason `RSI_SLUG_OF_IDENTITY`); a slug several rows hold names no
   row, and so does a slug the store URL of a row holding another UEX vehicle id ends in: UEX then
   files two vehicles under one store page (`Starlancer BLD` under `Starlancer-TAC`, `CSV-FM` under
   `CSV-SM`). Migration V520 restores a ship type this rule merged away while the survivor's own UEX
   listing carried the same slug, from its merge snapshot, when the merge moved no reference and no
   other ship type holds its name, UEX vehicle id or game UUID;
3. else the single row holding a record of the same variant group and in-game name as its own
   record, which its Wiki UUID or its class name names;
4. else the single row whose name is its Wiki in-game name;
5. else, for a row only UEX wrote, the single row whose name is its UEX full name. The row it is
   merged into keeps its own UEX vehicle id when it has one; the UEX sync then settles which of the
   two listings it keeps (REQ-DATA-043);
6. else the single row one of whose names, English or German, agrees with its name once each drops
   its leading manufacturer word (the words of REQ-HANGAR-019, compared folded to letters and
   digits): "Aurora CL" with "RSI Aurora Mk I CL", whose German name is "RSI Aurora CL";
   "Skylark" with "RSI Skylark". Rows whose names agree so are one ship to the hangar import too.
   A row whose name agrees with several rows stays.

Rules 4 to 6 also find a row whose GUID left the catalogue and that moves to a successor no other
row holds.

A row whose GUID left a complete catalogue is a twin of the row holding the record that succeeds it:
the single player base carrying one of its names (REQ-P4K-051); else the single player record, a
variant included, carrying one of its names (4.10.200: the old Taurus Wikelo War Special and
`RSI_Constellation_Taurus_GS_Military`); else, for a vanished edition of a ship, the row holding that
ship. A row is a vanished edition when its class name extends the class name of a player base, or
of that base's `_GS` record, by a suffix and one of its names begins with that base's in-game name
(`AEGS_Hammerhead_Showdown`, "Aegis Hammerhead 2949 Best In Show Edition", now a livery of the
Hammerhead; `RSI_Constellation_Phoenix_Emerald`, now only a shop display of the Phoenix). The row
holding the base, or the single row moving to it in this run (REQ-P4K-051), takes the edition.

A game build can carry a reworked ship as a new record whose class name is the old one plus `_GS`
while the old record stays in the files (4.10.200: `RSI_Constellation_Phoenix` and
`RSI_Constellation_Phoenix_GS`, both "RSI Constellation Mk IV Phoenix"; the same for Taurus). When
both are player ships heading no variant group under the same in-game name, the `_GS` record
supersedes the old one: the row holding the old record is a twin of the row holding the `_GS`
record, and the old record is covered from then on (REQ-P4K-050) while no row holds it. A row
holding the old record stays while no row holds the `_GS` record.

Only the rules for a departed or a superseded record merge away a row holding a P4K GUID; otherwise
a P4K row is never merged away (REQ-P4K-007). A twin whose row is itself merged away is merged into that row's survivor.

The twins are set aside while the run decides which rows move to their base or successor
(REQ-P4K-051), since a twin's identity would block such a move. When the row a twin is merged into
moves, it keeps its own Wiki UUID. The report lists each merge as `MERGED`, with both names; a
preview reports the merges, writes nothing, and matches without the merged rows as the APPLY does.

**Acceptance**

- [x] A Wiki row whose UUID is a stored row's GUID is merged into that row in an APPLY: its hangar
  ships, mission units and linked items move, its id resolves to the survivor, and the survivor takes
  the Wiki UUID.
- [x] A Wiki row of the edition a row leaves for its base is merged, and the row keeps its own Wiki
  UUID.
- [x] A Wiki row of an edition, or a row carrying an edition's class, is merged into the row of its
  base; so is a Wiki row whose in-game name is a row's name, and a row only UEX wrote whose full name
  is a row's name. A row both sources wrote is no twin by its full name.
- [x] A row whose name is a row's English or German name without its manufacturer word is merged
  into it, whatever source wrote it; one whose name agrees so with two rows stays.
- [x] A row without a GUID whose UEX store URL ends in the slug of a single live row's RSI identity
  is merged into that row; a slug two rows hold merges nothing, nor does a slug the store URL of a
  row holding another UEX vehicle id ends in (`P4kShipTwinsRsiSlugTest`). V520 restores only an
  unreferenced RSI-slug merge whose survivor's own UEX listing carried the slug, and only while its
  name is free (`V520RestoreSharedStoreSlugMergesMigrationTest`).
- [x] A row whose record left is merged into the row of its successor, with its hangar ships and its
  UEX vehicle id; also into the row of a variant of its name, and, as a vanished edition, into the
  row of its ship. A vanished row whose name is no ship's stays.
- [x] The row of a record a `_GS` record supersedes is merged into the row holding the `_GS` record,
  and the old record is covered in the next APPLY; it stays while no row holds the `_GS` record.
- [x] A preview reports the merge as `MERGED` and changes no row.
- [x] A second APPLY finds nothing to merge.

**Enforced by:** `P4kShipTwinsImportTest`, `P4kShipTwinRulesImportTest`,
`P4kShipTwinsRsiSlugTest`, `P4kShipGoldStandardImportTest`, `P4kShipGoldStandardTest`,
`V520RestoreSharedStoreSlugMergesMigrationTest` · **Code:** `P4kShipTwins`,
`P4kShipGoldStandard`, `ShipTypeMergeService`, V520 ·
**ADR:** [ADR-0392](../adr/0392-the-p4k-import-resolves-ship-identity-conflicts-itself.md)

### REQ-P4K-059 — the brand a ship's name begins with beats a contradicting manufacturer GUID

The game files give some ships another brand's manufacturer GUID: `VNCL_Stinger` ("Esperia
Stinger") carries Vanduul's, `VNCL_Scythe` ("Vanduul Scythe") and the NPC Blade and Glaive carry
Esperia's. The import leads, and seeds, a ship's manufacturer from the brand its English name
begins with: the matched manufacturer whose name's first word, `code` or class name is the ship
name's first word, when exactly one manufacturer carries that word. A borrowed name (REQ-P4K-058)
names no brand. Otherwise the manufacturer GUID decides, as before. A change is logged as
`CHANGED manufacturer_id`.

**Acceptance**

- [x] A ship named "Aegis …" whose GUID names Anvil gets Aegis as manufacturer.
- [x] A ship whose name agrees with its GUID keeps that brand.

**Enforced by:** `P4kShipBrandImportTest` · **Code:** `P4kShipBrands`,
`P4kImportContext#shipManufacturer` · **ADR:**
[ADR-0394](../adr/0394-the-p4k-import-resolves-manufacturer-families-and-borrowed-names-itself.md)

### REQ-P4K-080 — a ship type the game files list is offered; an offered type or a concept ship is holdable

A ship type is **offered** when the game files list it and it can be flown: it holds a P4K GUID,
is neither hidden nor retired (REQ-P4K-013) and is no concept ship (REQ-P4K-081). A row only UEX or
the Wiki wrote, such as an edition or module the game carries as no vehicle of its own or a stale
second row of a game ship, and every concept ship, the Javelin with its GUID included, is offered
by no mission, template or profit picker and no search used to create a new reference; the hangar
dialogs offer concept ships as holdable types (below). The pickers read the ship-type list
(`/api/v1/ship-types` without `includeHidden`), so the rule reaches the profit calculation, the
mission units and the mission templates at once. UEX's `is_concept` decides nothing.

A ship type is **holdable** when it is offered, or when it is a concept ship that is not hidden,
with or without a GUID and also when retired (`OfferedShipTypes#isHoldable`, ADR-0420). Every
hangar write sets a holdable type: „Meine Schiffe", the admin member hangar and the hangar import
(`OfferedShipTypes#requireHoldable`, `#requireHoldableOrCurrent`), and the Exchange's ship change
sets (REQ-XCH-017). The hangar dialogs read the holdable list (`/api/v1/ship-types?holdable=true`;
`includeHidden` wins over it). Missions, mission templates and the profit calculation take only an
offered type and refuse a concept type, as a type and as a ship: a mission unit refuses a ship of
a concept type unless it is the unit's current ship, reading the type's concept mark from the
database after it locks the ship, whatever its transaction loaded before; the unit-ship picker
(`GET /api/v1/missions/{id}/unit-ship-options`) leaves the participants' concept ships out, and a
concept ship a unit of the mission already carries stays among its options; the unit dialogs' type
list says under it that
it offers no concept ship; and `ProfitCalculationService#calculateProfit` refuses a type that is
not offered. A hangar write that retypes a ship to a concept type releases it from the units of
planned and active missions with the gap notice (REQ-HANGAR-006), an Exchange retype included.

Every write that sets a ship type anew refuses one it may not set with `400` and code
`CATALOGUE_SHIP_TYPE_NOT_OFFERED`: a hangar ship created or changed to a type that is not holdable,
by the member or an admin; a mission unit given a type that is not offered without a ship, or a
ship of a concept type; a mission template unit naming such a type the template did not hold; a
profit calculation for a type that is not offered. A write that keeps an entry's current type
passes, and a mission unit takes the type of the ship assigned to it as the ship reads after the
unit write locked it, whatever its transaction loaded before; a type the write names must be that
one, or the write is refused with `400`. The Exchange
plans an `upsert` that would create a ship of a type that is not holdable, or change a ship to it,
as `rejected / SHIP_TYPE_NOT_HOLDABLE` instead of failing the batch, reading the `holdable` that
`catalog/resolve` answers (REQ-XCH-012, REQ-XCH-017); its undo restores a ship only with its
current or a holdable type, and a ship it restores with a concept type reads `PLEDGE`. The hangar
import resolves entries against the holdable types and the types the
member's importable ships already have: an entry matching an existing ship updates it, and one that
would add a ship of a type that is not holdable is reported among the skipped names
(REQ-HANGAR-019).

Existing references stay. A hangar ship, mission unit or template unit keeps its type and stays
editable while it keeps it; its edit dialog shows the current type as an option of its own.
`ShipTypeDto.notInGame` makes the hangar, the admin's view of a member's hangar, the unit overview
and the mission units show "Nicht im Spiel" beside such a type; `ShipTypeDto.typeStatus`
(REQ-P4K-081) carries the status every chip reads. A mission unit of a concept type shows the chip
„Konzeptschiff" in place of "Nicht im Spiel" (`catalogue/fragments/type-status :: chips`), and so
does a template unit of one in the template editor (REQ-MISSION-035).

**Acceptance**

- [x] A ship type without a P4K GUID is absent from the ship-type list and search, and its DTO
  carries `notInGame`.
- [x] A concept ship is absent from the ship-type list and search, also with a P4K GUID; a mission
  unit typed without a ship and a mission template unit naming it anew are refused with `400`
  `CATALOGUE_SHIP_TYPE_NOT_OFFERED`.
- [x] An offered type and a concept ship that is not hidden are holdable, the latter also without
  a GUID and when retired; a hidden concept ship and a type neither offered nor a concept ship are
  not.
- [x] Every hangar write, the hangar import included, accepts a holdable concept type and refuses
  a hidden one (REQ-HANGAR-015, REQ-HANGAR-017). *`HangarConceptShipIntegrationTest`.*
- [x] A mission unit refuses a ship of a concept type, whether the write names the type or takes
  it from the ship, and stays editable while it keeps its concept type or its concept ship; the
  unit-ship picker leaves concept ships out. *`MissionUnitManagementTest`,
  `MissionUnitShipOptionsTest`.*
- [x] A mission unit write refuses a ship whose type was marked a concept ship after its
  transaction loaded the type. *`MissionUnitConceptMarkReadIntegrationTest`.*
- [x] A mission unit write takes the type of a ship retyped after its transaction loaded the ship,
  refuses the ship's former type and still makes a retype that comes second wait.
  *`MissionUnitShipTypeReadIntegrationTest`.*
- [x] The profit calculation refuses a concept type and a type that is not offered.
  *`ProfitCalculationServiceTest`.*
- [x] A hangar write retyping an assigned ship to a concept type releases it from the units of
  planned and active missions. *`HangarRetypeToConceptShipIntegrationTest`.*
- [x] A mission unit and a template unit of a concept type show the concept chip; the unit dialogs
  say that the type list offers no concept ship. *`MissionPageControllerMvcTest`,
  `mission-refused-ship-types.test.mjs`.*
- [x] The Exchange refuses a ship type that is not holdable, and its undo restores a ship with its
  current or a holdable type. *`ExchangeShipWriteControllerTest`, `ExchangeJournalStateTest`,
  `ExchangeUndoControllerTest`.*
- [x] Creating a hangar ship or a mission unit of such a type, or changing one to it, is refused
  with `400` `CATALOGUE_SHIP_TYPE_NOT_OFFERED`; an edit that keeps the type passes.
- [x] A mission template saved with a new unit of such a type is refused; one keeping it passes.
- [x] A hangar import updates an existing ship of such a type, adds none, and reports the entry as
  skipped.
- [x] An Exchange `upsert` creating a ship of a type that is not holdable, or retyping one to it,
  is `rejected / SHIP_TYPE_NOT_HOLDABLE`; one creating or retyping to a holdable concept type
  applies and stores `PLEDGE`; one updating a ship that keeps its type applies.

**Enforced by:** `OfferedShipTypesTest`, `ConceptShipsTest`, `P4kStampedRowVisibilityTest`,
`ShipTypeConceptOverrideControllerTest`, `HangarOfferedShipTypeIntegrationTest`,
`HangarConceptShipIntegrationTest`, `ShipTypeControllerTest`,
`HangarImportServiceTest`, `MissionUnitManagementTest`, `MissionUnitShipOptionsTest`,
`MissionTemplateHttpTest`, `HangarRetypeToConceptShipIntegrationTest`,
`ProfitCalculationServiceTest`, `ExchangeShipWriteControllerTest`, `ExchangeJournalStateTest`,
`ExchangeUndoControllerTest`,
`HangarPageControllerMvcTest`, `MissionPageControllerMvcTest`, `GlobalExceptionHandlerTest`,
`mission-refused-ship-types.test.mjs` · **Code:** `OfferedShipTypes`, `OfferedShipTypeJpql`,
`ShipTypeNotOfferedException`, `MissionStructureService`, `ProfitCalculationService`,
`HangarService#updateShip`, `ExchangeShipTypeResolution`, `ExchangeShipJournal`,
`kernel/krt-current-option.js`,
`mission/mission-refused-ship-types.js`, `catalogue/fragments/type-status.html` · **ADR:**
[ADR-0404](../adr/0404-only-a-ship-type-the-game-files-list-is-offered-and-set-anew.md),
[ADR-0420](../adr/0420-a-concept-ship-may-be-held-but-never-flown.md)

### REQ-P4K-081 — a concept ship is marked by its sources and the administrator's override

A **concept ship** is a ship type RSI lists as not flight ready for players (in concept or in
production), whether or not the game files hold a record for it. An edition of a concept ship is a
concept ship (Nautilus Solstice Edition); editions of game ships, stale second rows of game ships
and modules are not. The mark lives in `catalogue` (`ConceptShips`); no member and no client
writes it.

**Sources.** Three sources mark a type, behind the one rule:

- p4kx's curated dataset of non-flight-ready pledges, read by the P4K import from p4kx 0.5.1's
  reduced catalogue (REQ-P4K-087); it never marks a row holding a record the game files list as
  `player`;
- the loaner matrix, for a type it lists as granting loaners that holds no P4K GUID
  ([`hangar-loaner-matrix.md`](hangar-loaner-matrix.md));
- the administrator's **override** of the type.

The applied matrix revision marks the types it lists as granting loaners that hold no GUID
(`ship_type.loaner_matrix_grants`, REQ-HANGAR-032); before the first applied revision it marks
none. The dataset marks the types it lists, with or without a GUID (`ship_type.rsi_pledge_listed`),
so the Javelin, which holds a P4K GUID, is a concept ship through it, and an override on it agrees
with it.

**The override** has three states: *Automatic* (the sources decide), *Concept ship* (forced, also
with a GUID) and *Flight ready* (never a concept ship, whatever the sources list). It takes the
permission of the hide toggle on `/ship-data`, `ADMIN`, checked in the frontend and the backend
(`PUT /api/v1/ship-types/{id}/concept-override` with `state` and `version`). The override carries a
counter of its own (`ship_type.concept_override_version`), independent of the row version the
catalogue syncs bump: one conditional statement checks and bumps it, a stale counter answers `409
OPTIMISTIC_LOCK`, and a request for the current state changes and records nothing. No other write of
the row writes the override, so a sync never carries a stale one back. A ship-type merge keeps the
survivor's override, as it keeps its hide flag.

**Type status.** `ConceptShips#typeStatus` gives every type one status, and `ShipTypeDto.typeStatus`
carries it to every surface: `CONCEPT_SHIP` for a concept ship, `NOT_IN_GAME` for a type without a
P4K GUID that is no concept ship, `FLIGHT_READY` otherwise; neither the hide toggle nor a P4K
retirement changes it. The chips read it: „Konzeptschiff" (warning) and „Nicht im Spiel"
(warning). With the dataset read, a concept ship the dataset lists carries RSI's status instead,
`IN_CONCEPT` („Im Konzept", warning) or `IN_PRODUCTION` („In Produktion", info), and
`CONCEPT_SHIP` stays for a type only the matrix or the override marks.

**Contradiction.** An override other than *Automatic* contradicts the sources when it forces a
verdict they do not give. `/ship-data` flags it („Widerspricht den Quellen"), every P4K run's
report lists it as a `CONCEPT_OVERRIDE_CONTRADICTED` row (REQ-P4K-014: `field_name`
`conceptOverride`, `old_value` the status the sources give, `new_value` the override), the matrix
sync report lists it too, and `basetool_catalogue_concept_overrides_contradicted` counts it
(REQ-OBS-022), without an alert.

**`/ship-data`.** Every member sees each type's chip beside its name. For administrators a chevron
opens a row below the type with the setting „Automatisch · Konzeptschiff · Flugbereit", the sources
line („Matrix: gewährt Loaner" while the applied matrix lists the type, „P4K-GUID: ja / nein",
and what the pledge dataset says: listed or not, with its stage) and the chip
„Widerspricht den Quellen" when the override disagrees with them. A change applies at once and
updates the list in place with the open rows kept; it announces the global catalogue room
(REQ-FE-010), so every open catalogue page and the frontend's ship-type caches follow without a
reload.

**What a moved mark does.** Every catalogue trigger that moves the marks of types (the override,
an applied matrix revision and a mapping edit of the applied one, a P4K GUID arriving on or leaving
a type the matrix lists, the pledge dataset marking or unmarking a type, a ship-type merge handing the merged type's matrix mark to the survivor,
REQ-HANGAR-041) hands them through `ConceptMarkRecorder`
to every `ShipTypeStatusObserver` in one call (see *Observers* below), inside its own transaction
and under the global loaner-grants lock (REQ-HANGAR-031), then the trigger to every
`LoanerGrantsObserver` (`CatalogueTriggerEffects`, REQ-HANGAR-036); the hangar's
`HangarConceptMarks` is one of the former and `HangarCatalogueLoaners` the latter, so the
dependency points from `hangar` to `catalogue`. A review resolution that attaches a GUID takes the
lock and notes which types hold a GUID before its first ship-type write and settles at its end, in
the order every catalogue trigger keeps (lock, then ship-type rows). The P4K APPLY takes no lock for
this: it notes the GUID holders at its start and, at its end, every type whose mark its GUIDs moved
in `p4k_concept_mark_pending`, and a follow-up transaction settles them under the lock right after
its commit (`P4kConceptMarks`, `P4kLoanerSettlement`, REQ-HANGAR-036, ADR-0421 amendment 1), so a
member's hangar write never waits for the APPLY; between the commit and the settlement, a few
seconds, the marks read as the APPLY committed them while their consequences below are still to
come. A settlement that fails leaves them pending for the daily loaner repair run. An APPLY that
merges ship-type twins takes the lock before its first ship-type write and holds it to its commit
(REQ-HANGAR-041). When a type becomes a concept ship, at its first mark and every later one:

- its ships stored `IN_GAME` or `UNKNOWN` are set to `PLEDGE`, so the patch wipe never deletes a
  pledge, and their fitted marks are cleared; `originLocked` is not set, so the origin is editable
  again once the type is flight ready. Each changed ship writes `HANGAR_SHIP_UPDATED` with the
  changed fields (`changed=origin`, `fitted` or both) and `cause=CONCEPT_MARK`, target its owner;
- each of its ships leaves the units of `PLANNED` and `ACTIVE` missions with the gap notice of
  REQ-HANGAR-006 (cause `NOT_FLIGHT_READY`); the unit keeps its type and name, and units of
  `COMPLETED` and `CANCELLED` missions keep the ship.

When a type becomes flight ready again, only the mark goes: no ship changes. Either way each member
holding a ship of the type hears it once (REQ-HANGAR-030), and their hangar pages, the unit hangar
overviews and the touched missions' crew boards refresh in place after the commit (REQ-FE-010). A
mark that leaves a type without a GUID (*Flight ready* on it) makes it „Nicht im Spiel", not flight
ready: no ship changes and nobody is told.

**Audit** (REQ-P4K-046, REQ-AUDIT-001): `CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED` with the
override's `from` and `to`, and, when the mark moves with it,
`CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED` with `cause=OVERRIDE`, the type status `from` and `to`
and the counts `shipsSetToPledge` and `fittedCleared`; subject the ship type, no target user, the
administrator as actor. A mark the loaner matrix moves records the same event with `cause=MATRIX`,
the administrator as actor for a mapping edit and for a revision released past the half-rows
threshold, `system` for a revision applied automatically (REQ-HANGAR-031). A mark a P4K GUID or the
pledge dataset moves records it with `cause=P4K`, under the import's actor, the administrator who enqueued it, and in
the settlement's transaction, which records `CATALOGUE_P4K_LOANERS_SETTLED` (subject the run,
label its Build version, details `settledBy` `APPLY` or `REPAIR`, `marks` and the loaner totals
`members`, `loanersAdded` and `loanersRemoved`, REQ-HANGAR-036); `CATALOGUE_P4K_APPLIED` carries
`conceptMarksPending`, the marks it left for the settlement. A settlement the daily repair run
makes up for acts as `system`. The override's event carries the loaner totals too.

**Observers.** The status changes of one catalogue trigger are handed, inside the trigger's
transaction, to every `catalogue.api.ShipTypeStatusObserver` (an `@ObserverSpi`) in one call,
each type with its status `from` and `to` (`ShipTypeStatusChange`); each observer returns the
counts of the ships it changed per type, which each type's mark event, recorded after them, adds
up. One call per trigger lets an observer tell a member once however many of their types moved. The hangar refreshes the open unit overviews through it
([REQ-HANGAR-013](hangar-squadron-overview.md)) and brings the type's ships and mission units in
line with the mark (above); the exchange brings every ship of the type into the ship feed again,
so a client's `typeStatus` is never stale ([REQ-XCH-017](external-exchange.md)). Queries of
other modules read the mark through `ConceptShipJpql.CONCEPT_SHIP_TYPE_IDS`, the subquery form of
`ConceptShips.isConceptShip`; the unit overview leaves concept types out of its type rows and counts
them in the box „Nicht flugbereit" ([REQ-HANGAR-001](hangar-squadron-overview.md)). A module that
compares the catalogue before and after an APPLY run implements `catalogue.api.CatalogueApplyObserver`:
it is called before the first write and again after the last one, in the run's transaction. The loadouts
find the entries a Build made stale that way ([REQ-LOADOUT-022](hangar-loadouts.md)).

**Acceptance**

- [x] The override *Concept ship* marks a type with or without a GUID; *Automatic* and *Flight
  ready* mark none while no source marks one.
- [x] An administrator sets the override; a member, a Logistician or a client cannot (`403`), a
  stale counter answers `409` and changes nothing, and the current state records nothing.
- [x] A write of the row's other columns keeps the override.
- [x] Each status follows from the mark and the GUID; neither the hide toggle nor a retirement
  changes it.
- [x] An override change records its event, and a mark change its own; *Flight ready* on a
  flight-ready type records only the override change.
- [x] A type that becomes a concept ship sets its `IN_GAME` and `UNKNOWN` ships to `PLEDGE` and
  clears their fitted marks, each changed ship recorded and the mark event counting both; its ships
  leave the units of unfinished missions, finished missions keeping them.
- [x] A type that becomes flight ready changes no ship; its holders are told.
- [x] A preview and an APPLY report every contradicting override, with and without a GUID, and no
  override that agrees with the sources, as the run's GUIDs and pledge marks leave them.
- [x] The gauge counts the contradicting overrides.
- [x] `/ship-data` shows the chip to every member and the override row to administrators only.
- [x] A press on another segment of the setting sends that state with the override's counter, a
  press on the segment already set sends nothing; a saved override toasts its state for the type and
  re-renders the list in place, a refused one does neither, and the rows opened before a swap of the
  list are open after it.
- [x] A mark the override moves reaches every status observer in its transaction; an override that
  leaves the mark alone reaches none.
- [x] The matrix marks the types it grants loaners for that hold no GUID, and its sync report lists
  the contradicting overrides.
- [x] An APPLY that gives or takes a marked type's GUID notes the moved mark and takes no
  loaner-grants lock for it; the settlement after its commit moves the mark with `cause=P4K` and
  records `CATALOGUE_P4K_LOANERS_SETTLED`, and a failed one leaves the mark pending for the daily
  loaner repair run.
- [x] The dataset marks the types it lists, never a `player` record, and the chips show RSI's
  status (REQ-P4K-087).

**Enforced by:** `ConceptShipsTest`, `ShipTypeConceptOverrideControllerTest`,
`ShipTypeConceptOverrideServiceTest`, `ShipRepositoryUnitOverviewTest`,
`P4kConceptOverrideReportTest`, `ConceptOverrideBusinessGaugesTest`,
`ShipTypeConceptOverrideRelayControllerTest`, `ShipDataPageControllerMvcTest`,
`frontend/scripts/ship-data-concept.test.mjs`,
`ConceptMarkConsequencesIntegrationTest`, `LoanerMatrixApplyIntegrationTest`,
`P4kConceptMarksIntegrationTest`, `P4kLoanerSettlementIntegrationTest`,
`P4kConceptMarksLockOrderIntegrationTest` · **Code:**
`ConceptShips`, `ConceptShipJpql`, `ConceptOverride`, `ShipTypeStatus`, `ShipTypeStatusObserver`,
`ShipTypeStatusChange`, `LoanerMatrixMarks`,
`ShipTypeConceptOverrideService`, `ConceptMarkRecorder`, `CatalogueTriggerEffects`,
`P4kConceptMarks`, `P4kLoanerSettlement`, `P4kPendingConceptMark`, `ConceptMarkShipCounts`,
`HangarConceptMarks`, `P4kConceptOverrideCheck`, `ConceptOverrideBusinessGauges`,
`ShipTypeConceptOverrideRelayController`, `catalogue/ship-data.html`,
`catalogue/fragments/type-status.html`, `catalogue/ship-data.js` ·
**ADR:** [ADR-0420](../adr/0420-a-concept-ship-may-be-held-but-never-flown.md)

### REQ-P4K-087 — ship types carry RSI identities, and p4kx's pledge dataset marks the concept ships

p4kx 0.5.1 ships two curated sources about RSI's pledge store beside the game data, and the reduced
catalogue (REQ-P4K-082) carries both: `shipStoreSlugs`, which ties a ship's P4K GUID to its RSI
ship id, store slug and store name, and `shipStorePledges`, the dataset of the ships RSI sells that
players cannot fly yet, each with its RSI ship id, slug, store name, manufacturer code and production
stage (`in-concept`, `in-production`), stamped by a `snapshot` (source, source revision, capture
date, review date, revision, scope). The import reads both in every run, preview and APPLY alike,
after the orphan sweep and before the review of the materials (`P4kPledgeReconciler`).

**RSI identities.** A ship type holds any number of RSI identities (`ship_type_rsi_identity`): the
RSI ship id, unique across all types, its slug and store name, and its source (`PLEDGE_DATASET` or
`STORE_SLUGS`). An active `shipStoreSlugs` binding gives the row holding its ship's GUID the
binding's identity, moving it from another row when the binding now ties it to another GUID
(report row `CHANGED`, field `rsiIdentity`, the old and the new type's name); a retired or vanished
binding leaves its identity where it is. A ship-type merge moves the merged type's identities to the
survivor (REQ-DATA-042). Nothing removes an identity.

**Matching a dataset entry.** An entry finds its ship type by the first step with a hit: the type
holding a stored identity of its RSI ship id (`RSI_ID`); else the type whose UEX store URL ends in
its slug (`SLUG`); else the type whose name, with or without its manufacturer word (REQ-HANGAR-019),
is its store name (`STORE_NAME`). An entry without an RSI ship id takes no part. The report rows of
an entry carry its key, a GUID derived from its RSI ship id, so they and its review cases stay
stable across runs, and the step that found the row (`p4k_import_change.match_key`).

- **Several rows** on one step → review case `PLEDGE_AMBIGUOUS`, no mark. Two entries that reach one
  row by RSI ship id or slug are both stored on it; one that reaches it by name only while another
  reaches it too goes to review. A row several entries reach takes the earlier stage.
- **A row holding the GUID of a record the game files list as `player`** → `PLEDGE_PLAYABLE_SHIP`,
  never marked; **a retired row** (REQ-P4K-013) → `PLEDGE_RETIRED_ROW`, not marked. Neither stores
  the entry's identity, and either loses a mark it carries. A row an admin hid from the pickers is
  matched and marked and stays hidden.
- **No row** → the entry creates its ship type only while the admin ticked "create items and ships"
  (REQ-P4K-009): named by its store name, with the manufacturer whose abbreviation is its code, and
  marked as created by the dataset (`ship_type.rsi_pledge_created`); such a type is no seeded type
  of REQ-P4K-052. An unknown or ambiguous code, or a name a type already holds, →
  `PLEDGE_NOT_CREATABLE`. Without the tick the entry is reported `UNMATCHED`.
- A stage the import does not know is reported as an unknown value of REQ-P4K-003 (`productionStatus`)
  and marks the type without a stage.

A case of the dataset is resolved as keep only; hiding answers `400` (REQ-P4K-016).

**Marks.** A found or created type is marked (`ship_type.rsi_pledge_listed`) with its stage
(`ship_type.rsi_production_status`), the dataset's share of the concept-ship sources of
REQ-P4K-081: a listed type is a concept ship, with or without a GUID, under the *Automatic*
override, and the chips show its stage. Only a present and complete dataset (the export read every
entry and the snapshot's scope is `reviewedCandidates`) removes the mark of a type it no longer
lists; the identity stays. A type an entry in review names (`PLEDGE_AMBIGUOUS`) keeps its mark. A
type the dataset created that no source lists any more (no GUID, no
matrix mark, no live UEX or SC Wiki listing) keeps its row, is no longer holdable, shows „Nicht im
Spiel" and is reported `VANISHED` once; any other type that loses its mark is reported `CHANGED`
(`rsiPledgeListed`). The marks move through `P4kConceptMarks` like the marks a GUID moves
(REQ-P4K-081): each settled change records `CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED` with
`cause=P4K`.

**Mass guard.** The dataset part of a run is held as a whole when it would remove more than half of
the marks in force, or newly mark more than five types holding a P4K GUID: it writes no identity
and no mark, and the sweep result lists the kind `SHIP_PLEDGE` as `SKIPPED_MASS_GUARD`, which the
preview shows. The admin's "apply anyway" of REQ-P4K-012 releases it and records
`CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN` for the kind. An APPLY that held it raises
`basetool_p4k_import_last_run_pledge_dataset_held` and the alert `P4kPledgeDatasetHeld`
(REQ-OBS-022); its review cases count in `basetool_p4k_review_cases_open` and
`P4kReviewCaseStale`.

**Report and run.** The dataset is its own kind in the change report, the counts and the sweep
result (`SHIP_PLEDGE`); the run stores the snapshot stamp (`p4k_import_run.pledge_*`), which the run
list and the report header show. `/ship-data` shows administrators what the dataset says about a
type (listed or not, its stage); members see only the chip.

**Elsewhere.** The UEX vehicle sync finds the one type holding an identity whose slug is the last
path segment of a vehicle's store URL (REQ-DATA-026); an APPLY merges a type without a GUID whose
store URL ends in the slug of another single live type's identity into that type (REQ-P4K-053);
neither trusts a slug the store URLs of two UEX vehicles end in; the
P4K ship matching tries, after the GUID steps and before the class name, the row holding the RSI
ship id an active binding ties to the record's GUID (REQ-P4K-032); the loaner matrix proposes a type
by its identities' store names before the name matching (REQ-HANGAR-028); and an Exchange
`SHIP_TYPE` reference resolves by `rsiName` (REQ-XCH-012).

**Acceptance**

- [x] An entry found by RSI ship id, slug or store name marks its type with its stage and stores its
  identity; the report row names the key.
- [x] Two entries on one row by id or slug are both stored, the earlier stage wins; by name only,
  both go to review.
- [x] A row holding a `player` record's GUID and a retired row go to review and are not marked; a
  hidden row is marked and stays hidden.
- [x] An unmatched entry creates its type only with the tick and a known code; an unknown code or a
  taken name goes to review.
- [x] Only a present and complete dataset removes a mark, and never from a type an ambiguous entry
  names; a type the dataset created that no source
  lists any more is reported `VANISHED` and is no longer holdable.
- [x] A binding gives its GUID's row the identity and moves it on a new GUID; a merge moves the
  identities to the survivor.
- [x] The mass guard holds the dataset part as a whole and the override releases it with its audit
  event; a preview writes nothing and reports the same rows, also for a ship type that gets its GUID,
  its name or its retirement in the same run and for a ship type or manufacturer the run creates.
- [x] A pledge case cannot be hidden.

**Enforced by:** `P4kPledgeReconcilerIntegrationTest`, `P4kPledgeMatcherTest`,
`P4kShipRsiBindingTest`, `P4kShipStorePledgesTest`, `P4kReducedPledgesTest`,
`P4kReducedCatalogueReaderTest`, `P4kImportRunTest`, `P4kReviewServiceTest`, `ConceptShipsTest`,
`RsiProductionStatusTest`, `ShipTypeP4kSeededTest`, `P4kShipTwinsRsiSlugTest`,
`P4kRowMatcherRsiStepTest`, `P4kSeededShipRetirementImportTest`, `ShipTypeMergeServiceTest`,
`UexVehicleServiceUuidMatchTest`, `LoanerTextProposalsTest`, `P4kCatalogueBusinessGaugesTest` ·
**Code:** `P4kPledgeReconciler`, `P4kPledgeShips`, `P4kPledgeMatcher`,
`P4kShipRsiBinding`, `ShipTypeRsiIdentity`, `P4kReducedPledges`, `P4kShipStorePledges`,
`RsiProductionStatus`, `ConceptShips`, V492 · **ADR:**
[ADR-0451](../adr/0451-ship-types-carry-rsi-identities-from-p4kxs-curated-sources.md) ·
**Issues:** #3729

## Game texts

### REQ-P4K-033 — every column holding a game text is classified, and game texts and media stay with members

A column is classified by its content, not its source, and has exactly one class:

- **`@GameText`** sits on every description column, whichever writer fills it (Wiki, UEX, P4K,
  admin): `GameItem.description_en/_de`, `ShipType.description_en/_de`, `Manufacturer.description`
  and `description_de`, `Material.description`, and on every column filled from a catalogue field
  that holds a game text, an id of the table `texts.gameTexts` the contract marks `"x-gameText":
  true` (`displayType` should it be persisted, the starmap object's `name` and `name_de`), and on
  every column filled from a text the catalogue names by key (a ship or item loadout port's
  `display_name_en` and `display_name_de`, REQ-P4K-040, REQ-P4K-101).
- A catalogue description column that no game-data source fills, only an admin in the Basetool,
  holds no game text and stays unmarked: `Location.description`, `StarSystem.description`,
  `FrequencyType.description`, `RefiningMethod.description` and `JobType.description`. Should a
  game-data source ever fill one, it becomes `@GameText`.
- A shop's names (`Shop.entityName`, `registryName`, `locationName`, `brand`) are names of
  containers and entities, which the contract marks as no game text; they stay unmarked.
- The catalogue import stores no archive media. UEX link and image columns stay unmarked UEX
  data. Only the separate starmap path (REQ-MAP-037,
  [ADR-0531](../adr/0531-private-starmap-media.md)) may import the approved surface media.
  Mark every column carrying such media, including staging bytes, optical profiles and derivatives,
  **`@GameMedia`**. Keep the same protection for transient buffers and previews. Neither a source
  claim nor an encryption flag grants publication rights.

Both annotations live in the backend's `kernel` package (`GameText`, `GameMedia`).

A `@GameText` or `@GameMedia` column is shown to logged-in members only and never leaves the
Basetool to a third party; the exchange enforces this with the guards of REQ-XCH-050.
The import never reads a game text to derive a fact (the `Grade:` and `Class:` lines are p4kx's or
nobody's).

**Acceptance**

- [x] Every entity field filled from a game-text field of the reduced catalogue carries
  `@GameText`. *The schema vendored at
  `backend/src/test/resources/p4k/basetool-catalog-reduced.schema.json` (p4kx `v0.5.7`,
  provenance in the `README.md` beside it) marks the table `texts.gameTexts`; every record field
  of the reduced fixtures that holds an id of it is mapped to the fields it fills or listed as not
  imported, so a new one fails the test until it is classified.*
- [x] Every catalogue description column carries `@GameText` unless it is one of the admin-authored
  columns above. No column carries both annotations. No catalogue import column carries `@GameMedia`.
- [ ] Surface persistence classifies every media field and the exchange guards exclude those
  fields, derived representations and references from every outward contract (REQ-XCH-050).

**Enforced by:** `GameTextClassificationTest` · **ADR:** [ADR-0344](../adr/0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md) · **Issues:** #2894,
#2887

## Starmap and locations

### REQ-P4K-034 — the starmap objects form the leading location tree

The `starmapObjects` kind is imported into `starmap_object`: unique P4K GUID, `type`, a parent
foreign key (`parentGuid`), `position` (metres, in the star system's frame), `system`,
`hideInStarmap`, `name` and `name_de`, and for the starmap (REQ-MAP-010, REQ-MAP-016) its `navIcon`,
`amenities`, `affiliation`, `jurisdiction` with its name, and description, both texts in both
languages and the description a game text (REQ-P4K-033). It holds P4K-only objects too (jump points, Lagrange points,
POIs without UEX). A P4K-only object never becomes a trade or storage place by itself. A vanished
object follows the sweep (REQ-P4K-011) unless its storage place moves to a new GUID (REQ-P4K-116); a
UEX row linked to it stays usable.

**Acceptance**

- [x] An object whose parent is imported in the same run gets its parent link, whatever the order.
- [x] A jump point without a UEX counterpart is imported and is no trade place.
- [x] An APPLY stores the `navIcon` of an object, and a changed one is a `CHANGED` row, in a PREVIEW
  as in the APPLY.
- [x] An APPLY stores the name of an object's jurisdiction in English and German, and a changed one is
  a `CHANGED` row. A name the catalogue does not give keeps the stored one while the object keeps its
  jurisdiction, and clears it once the object has another. One it cannot read is reported in both
  cases.
- [x] An APPLY stores the amenities in the catalogue's order, the records of the affiliation and the
  jurisdiction, the body radius and the description of an object, and a changed one is a `CHANGED`
  row.
- [x] An APPLY stores an object's quantum travel radii, the routing rules of its type and its travel
  block with their origins; an absent radius stays unstated, an explicit zero stays zero.
- [x] A jump gate stores the largest ship its configuration admits, `TINY` included; a catalogue that
  states none keeps the stored size, and an unknown code is reported.
- [x] A fact the catalogue leaves out clears its column; one it cannot read keeps the stored value,
  loses its attestation and is reported.
- [x] A gate with an unreadable part states no size, and a configuration of another owner is not joined.

For routing (REQ-TRADE-012) an object stores `obstruction_radius`, `arrival_radius` and
`adoption_radius` in metres (`quantumTravelData`), `block_travel` (`blockTravel`) and from its type
`quantum_destination` (`validQuantumTravelDestination`) and `ignored_as_obstacle`
(`ignoreAsRoutingObstacle`). A radius counts only when present and finite. Each carries its origin
(REQ-P4K-085), a value of the type the stricter one of the value and the link.

For the starmap (REQ-MAP-003, REQ-MAP-010, REQ-MAP-016) an object stores:

- `nav_icon`, the game's navigation icon as the archive writes it (`navIcon`, e.g. `LandingZone`);
- `amenities`, the names of the `definitions.starmapAmenities` it links to in the catalogue's order,
  repeats included. An object without any holds an empty list; when a link leads to no name, the
  stored list stays without its attestation;
- `affiliation` and `jurisdiction`, the linked record (the last segment of its path, e.g.
  `headhunters`), which is no name to show. The catalogue names no affiliation, so the starmap takes
  the faction's name from UEX (REQ-MAP-016);
- `jurisdiction_name` and `jurisdiction_name_de`, the public name of the linked jurisdiction in
  `definitions.jurisdictions`. It is an id of `texts.publicNames`, so no game text (REQ-P4K-033). A
  jurisdiction without a German name leaves the German column empty. A link to a jurisdiction the
  catalogue lists no row for, such as one of a derived type, states no name;
- `body_radius`, the surface radius of a celestial body in metres (`planetRadius` of its placement);
- `description` and `description_de`, game texts like the name.

A jump gate stores `largest_ship_size` (`TINY`, `XS`, `S`, `M`, `L` or `XL`, REQ-TRADE-031): the
`largestShipSizeCode` of the `configurations.jumpPointConfigurations` its gate entities operate, joined
through `placements.jumpEndpoints` by the owner's GUID, its record index and the component's ordinal.
p4kx documents `TINY` as one step below `XS`; no ship class of the Basetool has it. An object without
a joined configuration states no size. A gate with a part the catalogue cannot read, with a
configuration it does not list, or with several that disagree is not completely read and is reported.
In each of these cases the stored size stays without its attestation. Any other code is an unknown
value (REQ-P4K-003) and keeps the stored size too.

Every record with a GUID is matched by that GUID or added (`ADDED`); the P4K writes every column
but the admin's visibility override, and a changed column is a `CHANGED` report row. One rule holds
for all these facts, the position, the parent and the storage registration (REQ-P4K-083) included:

- a fact the source leaves out (`absent`, `null`) clears the column;
- a fact the catalogue cannot read (REQ-P4K-003), a position with an unreadable coordinate included,
  keeps the stored value without its attestation and is one `UNKNOWN_VALUE` row. Each column reports for
  itself: a jurisdiction's name that cannot be read is one row in English and one in German, while a link
  to a jurisdiction that cannot be read is one row, for the link;
- a fact the catalogue does not tell about, such as the type of an object that names one the export
  does not list, keeps the stored value without its attestation.

The name of a jurisdiction is the exception: once the object has another jurisdiction, a name the
catalogue does not give is cleared, because the stored one belongs to the old record. One it cannot read
is reported all the same.

The parent is set once the whole kind is read; a `parentGuid` the catalogue does not list
leaves the parent `null`. A GUID the catalogue repeats is read once. `name`, `name_de` and the
descriptions are game texts (`@GameText`): a report row names the object by its class name only. A catalogue without
starmap objects leaves the tree and the links as they are. The result's `starmapObjects` counts the
objects (`matched`, `enriched`, `created`) and the UEX rows left unlinked (`unmatched`, `review`).

**Enforced by:** `P4kStarmapImportTest`, `P4kReducedStarmapTest`, `P4kReducedJumpPointsTest`,
 `GameTextClassificationTest` ·
**Code:** `P4kStarmapReconciler`, `P4kStarmapFacts`, `P4kMirroredFacts`, `P4kReducedStarmap`,
`P4kReducedJumpPoints`, `P4kReducedStarmapAmenities`, `P4kReducedJurisdictions`, `P4kSourced`,
`P4kGap`, `JumpTunnelSize`, `StarmapObject` (V352, V546, V550, V551, V553, V572, V573) · **ADR:** [ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md) · **Issues:** #2896, #3044, #4182, #4185, #4387

### REQ-P4K-083 — a starmap object carries the player storage the game registers for it

The reduced catalogue's `placements.locationInventories` lists the game's player storage: each
`LandingZoneInventory` row names starmap objects in its slots (`locations`), each slot with the
flags `visibleToPlayer`, `lawful` and `impoundLocation`, and redirects (`locationRedirects`), each
naming an object whose storage another object (`inventoryLocation`) holds. The import mirrors this
onto `starmap_object`: `storage_slots` (how many slots name the object, `NULL` for none), the three
flags folded over its slots (`true` when a slot states `true`, `false` when every slot states
`false`, else `NULL`), and `storage_inventory_id`, the object a redirect names for it. Of several
redirects of one object, the first counts. A registration is data: it creates no storage place
(REQ-P4K-036).

The columns are written only when the catalogue states the registrations completely: the reduced
catalogue's `storageRegistrations` completeness (`placements.locationInventories` with the
selection `all`, REQ-P4K-082). Then an object the catalogue lists without a registration or a
redirect has none, and a changed registration is one `CHANGED` report row `storage` (old and new
as `slots=…, visibleToPlayer=…, lawful=…, impoundLocation=…`), a changed redirect one
`storage_inventory_id` row naming the GUIDs. A restricted selection or an incomplete export
leaves the columns as they are. The admin starmap page shows the registration in
the column "P4K: Lager" of the object list: a chip for the registration, one for more than one slot,
for storage hidden from players, for an impound and for an unlawful one, and the object whose
storage the row uses.

**Acceptance**

- [x] An object two slots name stores one registration with its flags folded; an object a redirect
  names stores the redirect's target.
- [x] A later APPLY whose complete registrations omit the object clears both and reports each as a
  `CHANGED` row.
- [x] An APPLY of a restricted selection keeps the stored registrations.
- [x] The admin object list shows the registration and the redirect target by name.

**Enforced by:** `P4kStorageRegistrationImportTest`, `P4kStorageRegistrationTest`,
`P4kReducedCatalogueReaderTest`, `catalogue-admin.test.mjs` · **Code:** `P4kReducedStorage`,
`P4kStorageRegistration`, `P4kStarmapReconciler`, `StarmapAdminService`, `StarmapObject` (V487) ·
**Issues:** #4020

### REQ-P4K-086 — a registration proposes a storage place, which an admin confirms or dismisses for good

The admin starmap page lists the **storage-place proposals**: every visible object (REQ-P4K-038)
with a registration of its own (REQ-P4K-083) that players see (`visibleToPlayer` not `false`) and
that holds no impounded goods (`impoundLocation` not `true`), that uses no other object's storage,
lies inside no object with a registration of its own (its parent, its parent's parent and so on),
carries no storage place, is linked by no city or space station and was not dismissed. Every live
UEX city or space station that is linked to an object (REQ-P4K-035) without a storage place is
proposed as well, also when the game registers no player storage there; its proposal then says so.
Such a proposal names its UEX places and needs no position and no live star system; only a retired
object, one an admin set hidden and a dismissed proposal are left out.
A city and a station linked to one object share one proposal. An object
the game hides in the starmap (`hideInStarmap` not `false`) is proposed under the same conditions
when it has a position in a live star system, is not retired and carries no admin override; its
proposal says „in der Sternenkarte versteckt", and the object stays hidden when an admin confirms
it. An object whose storage a redirect hands to another is never proposed; the object holding the
storage is, through its own registration, and its proposal names the objects that use it. The list
is ordered by star system, then by English name, else class name.

Below the proposals the page lists the live cities and space stations without a storage place as
„wartet auf ein Kartenobjekt" that link to no object, or to a retired one or one an admin hid, unless
its proposal was dismissed. Once linked to another object, by the import or by hand, they become
proposals. The alert
`StoragePlaceUnconfirmed` (`warning`) fires when a live city or space station has had no storage
place for more than seven days and its proposal was not dismissed
([`observability.md`](observability.md)). The days count from when UEX first reported the place live
or its last storage place was deleted (`storage_place_missing_since`, V561).

A proposal creates nothing. An admin confirms it through the storage-place dialog of REQ-P4K-036,
typing the curated name, which for a city or space station opens with the UEX name; the created
place settles the proposal. An admin dismisses a proposal for
good, after a confirmation that says so and names the object with its class name: the dismissal is a row of
`starmap_storage_proposal_dismissal` (V491), deleted only with its object, audited
`CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED` with the object's GUID, and there is no restore. The
list is computed from the stored registrations, so a later APPLY that drops or changes a
registration drops or changes the proposal, and it never deletes a confirmed place.

`GET /api/v1/catalog/admin/starmap/storage-proposals` pages the list;
`POST /api/v1/catalog/admin/starmap/storage-proposals/{id}/dismissal` dismisses one (`204`, `404`
for an unknown object, `409` when the object carries no open proposal or its id stands for another
object of the game than the one the admin saw, REQ-P4K-117);
`GET /api/v1/catalog/admin/starmap/waiting-places` pages the waiting cities and stations. All are
admin-only. A changed link reloads the proposals and the waiting places in place. A
dismissal and a created place announce the admin room's `starmap` section, so a peer admin's page
reloads the list (REQ-FE-010). The gauge `basetool_catalogue_storage_place_proposals_open` counts
the open proposals.

**Acceptance**

- [x] A visible object with a registration of its own is proposed with it; one hidden from
  players, an impound and an object without a registration are not.
- [x] An object outside the live systems or unplaced is not proposed unless an admin sets it
  visible; one an admin set hidden is not proposed, and a retired one never is.
- [x] An object the game hides in the starmap is proposed, marked hidden, when it has a position in
  a live star system; without one, outside the live systems or with an admin override it is not.
- [x] An object inside another object with a registration of its own is not proposed, visible or
  hidden.
- [x] A redirect's target is proposed and names the objects that use it; the redirected object is
  not.
- [x] An object with a storage place is not proposed.
- [x] A live city or station linked to an object without a place is proposed, one without player
  storage included; its dialog opens with the UEX name.
- [x] A live city or station without a link is listed as waiting, and becomes a proposal once linked.
- [x] One without a storage place whose object left the game or was hidden by an admin is listed as
  waiting as well, and counts for the alert.
- [x] The alert fires for a live city without a place after seven days, and not for a dismissed one.
- [x] A dismissed proposal does not come back and is audited once; a second dismissal is a `409`.
- [x] A later APPLY that drops the registration drops the proposal.
- [x] A dismissal and a place created from a proposal update the list in place.

**Enforced by:** `StarmapStorageProposalsTest`, `StarmapStorageProposalDismissalTest`,
`P4kStorageRegistrationImportTest`, `StorageProposalBusinessGaugesTest`,
`UnconfirmedUexPlacesTest`, `UnconfirmedUexPlaceGaugesTest`, `UexSyncStoragePlacesTest`,
`AdminStarmapControllerMvcTest`, `StarmapBackendClientTest`, `LocationStarmapNodeTest`,
`catalogue-admin.test.mjs`, `storage_place_alerts_test.yml` · **Code:** `StarmapStorageProposals`,
`StarmapObjectRepository`, `StarmapVisibility`, `UexStoragePlaceRows`, `UnconfirmedUexPlaces`,
`StorageProposalBusinessGauges`, `UnconfirmedUexPlaceGauges`, `AdminStarmapController`,
`starmap-proposals.js`, `starmap-waiting.js` (V491, V561) · **ADR:**
[ADR-0450](../adr/0450-the-p4k-import-proposes-storage-places-and-an-admin-confirms-or-dismisses-them.md)
amendment 2 · **Issues:** #4020

### REQ-P4K-088 — a storage place without its object or without player storage becomes a review case

Every APPLY checks each offered storage place that is not hidden against the starmap object it shares
its id with (REQ-P4K-115). Two findings each open one review case of kind `STARMAP_OBJECT`
(REQ-P4K-016) with the object's GUID and row; the report names it by the curated name of its place:

- **The object left the game** (`STORAGE_PLACE_OBJECT_GONE`): a complete starmap catalogue does not
  list it.
- **The object offers no player storage** (`STORAGE_REGISTRATION_GONE`): the catalogue lists it and
  states the registrations completely (REQ-P4K-083), and it has neither a registration of its own nor a
  redirect to a known object, or its own registration is hidden from players (`visibleToPlayer`
  `false`) or holds impounded goods (`impoundLocation` `true`).

They are separate facts, so an admin's answer to one never closes or hides the other: a place kept
without player storage opens a case when its object leaves the game. An object has one open case of the
two at most, the one of its present state.

A place whose GUID moves in the same run (REQ-P4K-116) is checked against its new game data, and one
whose link case that requirement opens gets no second case. When an admin closed that link case before,
the run opens the case of the lost object, so a place never loses its object unseen. Every run closes the
case of an object no offered place sits on, whatever its catalogue states. With a place on the object a
run closes the case once the object or the storage is back, and reopens a case it closed; a run
that does not state the registrations checks only which objects are in the game, and a partial starmap
catalogue settles only the objects it lists. A registration or redirect the
catalogue states and cannot give (REQ-P4K-003) is no missing one: it opens no case and, unless the other
one offers storage, settles none. The import never deletes
or hides a place.

An admin resolves the case as **keep**, which leaves the places offered and is never reopened, or
**hide**, which sets „In Auswahllisten ausblenden" (`location.hidden`) on the offered place on
the object instead of hiding the object. The place a hide hides records
`CATALOGUE_LOCATION_UPDATED`, the review event `CATALOGUE_P4K_REVIEW_HIDDEN` carries
`placesHidden`, and the catalogue event evicts the location caches of backend and frontend
(REQ-DATA-011). The review workspace offers no proposal for the case and shows the object's starmap
path. V494 and V565 add the reasons to `p4k_review_case`; the open cases count in
`basetool_p4k_review_cases_open{kind="STARMAP_OBJECT"}`.

**Acceptance**

- [x] A place on an object whose registration a later APPLY drops opens one case; an APPLY that
  brings the registration back closes it.
- [x] A registration hidden from players or holding impounded goods opens the case; a redirect to a
  known object opens none.
- [x] A hidden place opens no case.
- [x] An object a complete starmap catalogue no longer lists opens the case for the place on it, also
  when an admin kept or settled the link case of its city or station before.
- [x] A run that does not state the registrations opens no case for an object it lists and leaves an
  open one open.
- [x] A registration or a redirect the catalogue cannot read opens no case and leaves an open one open,
  unless no offered place sits on the object any more.
- [x] An object that leaves the game opens its case also when an admin kept the place without player
  storage before; an admin who keeps that one too is not asked again.
- [x] An object that leaves the game, returns without player storage and leaves again has one open case
  each time, the one of its present state; one that returns in a catalogue without the registrations has
  none.
- [x] Hide hides the places, not the object, and audits the case and each place; keep leaves them
  offered, and the next APPLY does not reopen the case.
- [x] The workspace shows the object's starmap path, offers no proposal and asks for a decision.

**Enforced by:** `P4kStoragePlaceReviewTest`, `P4kStorageRegistrationTest`,
`AdminP4kImportPageControllerMvcTest` · **Code:** `P4kStoragePlaceReview`, `LocationRepository`,
`LocationService`, `P4kReviewService`, `P4kStarmapReviewActions` (V494) · **ADR:**
[ADR-0450](../adr/0450-the-p4k-import-proposes-storage-places-and-an-admin-confirms-or-dismisses-them.md)
amendment 1 · **Issues:** #4020

### REQ-P4K-089 — the import keeps the game's reputation ladders and faction reputations

The import reads the reduced catalogue's reputation datasets into four tables, each keyed by the
record's P4K GUID: `definitions.reputationStandings` into `reputation_standing` (the record name,
the display name, the perk text, the minimum reputation, whether the standing is gated, the drift
per period and the period in hours), `definitions.reputationScopes` into `reputation_scope` (the
scope key, the display name, the starting reputation, the ceiling and the ladder of standings,
in the game files' order, in `reputation_scope_standing`), `definitions.reputationContexts` into
`reputation_context` (the sort scope, the primary scope and the scopes the context shows, in
`reputation_context_scope`) and `definitions.factionReputations` into `faction_reputation` (the
record name, the display name, lawful, NPC, the context, the hostility and alliance thresholds as a
source type, a scope and a standing, and the allies and enemies in `faction_reputation_ally` and
`faction_reputation_enemy`). A list keeps the catalogue's order.

From `projections.contracts` the import keeps, for each faction reputation, the scopes a released
contract grants its reputation in, in GUID order, in `faction_reputation_earned_scope`. A contract
is released when none of `notForRelease`, `workInProgress`, `handlerNotForRelease` and
`handlerWorkInProgress` is set. The game ranks some factions in scopes their context does not name
(the United Wayfarers Club and Rayari in `FactionReputation`), so these scopes complete the ones
the context shows. The reader keeps only those fields of a contract (REQ-P4K-002). The earned
scopes count as stated only while the contracts are complete (completeness key `earnedScopes`);
otherwise a faction keeps its stored ones.

No other source lists these records, so every record with a GUID and a class name is matched by its
GUID or added, and one without is `UNMATCHED`. The P4K's values are mirrored onto the row; one that
cannot be read keeps the stored value (REQ-P4K-003). A faction reputation keeps its earned scopes
while the scope or a release flag of a gain naming it cannot be read, every one while the faction of
a gain cannot or a contract does not tell its gains. The
display names and the perk text are game texts (REQ-P4K-033); a text the game does not localise
keeps the stored one. The standings are written first, then the scopes, the contexts and the faction
reputations; a link to a record the catalogue does not list is left out. A changed link is a
`CHANGED` row named by the GUID it points at, a changed list by its length. The sweep stamps a row a
complete catalogue no longer lists (REQ-P4K-011), and the report names a row by its class name. The
import opens no review case for the standings, scopes and contexts; a faction reputation links to a
UEX faction, or opens a link case, as REQ-P4K-110 says. Each row attests the origins of its values
and links in `p4k_value_origins` (REQ-P4K-114).

The faction and scope descriptions, the faction background, icons and marker settings are not
stored; the factions and the perk lists follow in REQ-P4K-090. The kinds count in the run's result, its report filter and the per-kind gauges
(`basetool_p4k_import_last_run_rows`, `basetool_p4k_catalogue_stamped_rows`). V499 creates the
tables and adds the kinds to `p4k_import_run_kind`, `p4k_import_change` and `p4k_review_case`.

**Acceptance**

- [x] An APPLY of the LIVE fixture creates the standings, scopes, contexts and faction reputations
  it lists, with each scope's ladder in order and each faction's context, thresholds, allies and
  enemies.
- [x] A second APPLY of the same catalogue matches every row and changes none.
- [x] A ladder that gains a standing is one `CHANGED` row; a link to an unlisted record is left out.
- [x] A preview reports what the APPLY writes and writes nothing.
- [x] A complete catalogue that no longer lists a faction reputation stamps its row.
- [x] A faction reputation keeps the scopes its released contracts grant; a contract not for
  release grants none, and partial contracts keep the stored scopes.
- [x] Of a contract, only the kept fields count against the held limit, and a skipped field is
  not built.

**Enforced by:** `P4kReputationImportTest`, `P4kReducedCatalogueReaderTest`,
`GameTextClassificationTest` · **Code:** `P4kReducedReputation`, `P4kReducedCatalogueReader`,
`P4kReputationReconciler`, `P4kGuidRows`, `P4kSweepTarget` (V499) · **Decision:** ADR-0452 ·
**Issues:** #3096, #3601

### REQ-P4K-090 — the import keeps the game's factions and the perks of a faction reputation

The import reads two more reduced datasets, each keyed by the record's P4K GUID:
`definitions.factions` into `game_faction` (the display name, the faction type, the reaction to a
stranger, whether the faction may arrest a player, acts on trespass in lawful space and on a
player's crime status and whether its members have no legal rights, the faction reputation that
rates a player's standing with it, the allies and enemies in `game_faction_ally` and
`game_faction_enemy` and the friendly-fire overrides in `game_faction_friendly_fire`) and
`definitions.reputationPerks` into `reputation_perk_list` with its perks in `reputation_perk` (the
scope and the standing a perk is earned at, the perk's type and own name, its display name and
description and the item it rewards). A faction reputation's perk lists
(`perkReputationRewardList`) go into `faction_reputation_perk_list`. A list keeps the catalogue's
order; a perk entry without a perk is left out.

The faction type (`Lawful`, `Unlawful`, `PrivateSecurity`, `LawEnforcement`) and the reaction
(`Friendly`, `Neutral`, `Hostile`) are closed sets (REQ-P4K-003): a value the Basetool does not
know is stored as none and reported as `UNKNOWN_VALUE`. A faction's display name is a public name
of the game, like an item's; a perk's display name and description are game texts (REQ-P4K-033)
and are written as the game states them, placeholder texts included.

Matching, mirroring, links and the sweep work as for the records of REQ-P4K-089: the perk lists
are written after the scopes and the standings and before the faction reputations, the factions
last; a link to a record the catalogue does not list, a reward item included, is left out, and an
item merge moves a perk's reward onto the surviving item. A
changed perk list or friendly-fire list is one `CHANGED` row logged by its length. A faction and a
perk list attest their origins in `p4k_value_origins`, and a perk and a friendly-fire override
carry their own `p4k_value_origin` (REQ-P4K-114). The import opens
no review case for these kinds. The faction description is not stored. The kinds count in the
run's result, its report filter and the per-kind gauges. V501 creates the tables and adds the kinds
to `p4k_import_run_kind`, `p4k_import_change` and `p4k_review_case`.

**Acceptance**

- [x] An APPLY of the LIVE fixture creates the factions it lists with their type, reaction, flags,
  faction reputation, enemies and friendly-fire overrides, leaving out an ally it does not list.
- [x] An APPLY creates the perk lists with their perks in order and leaves out an entry without a
  perk; a perk links its scope, standing and reward item, and a faction reputation its perk lists,
  where the catalogue lists them.
- [x] A second APPLY of the same catalogue matches every row and changes none.
- [x] A changed reaction is one `CHANGED` row, which the preview reports alike.
- [x] An unknown faction type is stored as none and reported as `UNKNOWN_VALUE`.
- [x] A complete catalogue that no longer lists a faction or a perk list stamps its row.
- [x] An item merge moves a perk's reward onto the surviving item.

**Enforced by:** `P4kGameFactionImportTest`, `GameTextClassificationTest`,
`P4kEnumCheckConstraintTest` · **Code:** `P4kReducedGameFactions`, `P4kReducedPerkLists`,
`P4kGameFactionReconciler`, `P4kPerkListReconciler`, `P4kReputationReconciler`, `P4kSweepTarget`
(V501), `CatalogueItemReassignmentRepository` · **Decision:** ADR-0452 · **Issues:** #3096, #3601

### REQ-P4K-035 — the UEX locations link to the starmap tree; ambiguity goes to review, manual links win

The nine UEX tables (`star_system`, `orbit`, `planet`, `moon`, `city`, `outpost`, `space_station`,
`poi`, `terminal`) stay the trade layer and gain a nullable `starmap_object_id`. On APPLY the import
links a row by normalised name + type + the already-linked parent: a unique hit links; an ambiguous
hit or no hit opens a review case unless the case could settle nothing (REQ-P4K-060). A UEX-only
row keeps its terminals and prices, unlinked, counted as unmatched in the report, absent from the
starmap and without a storage place. An admin can set or clear a link by hand; a manual link is never
overwritten by an import, and each manual change is an audit event (REQ-P4K-046).

**The link of a city or space station with a storage place is protected.** An import neither clears
nor moves it while its object is alive, and links such a row to no object but the place's: a run that
would relink or unlink it, or that finds no successor for a vanished object (REQ-P4K-116), leaves the
link and opens a review case. An admin's
`CLEAR` is refused with `409`, and `SET` to another object says whether the storage place moves along
or stays (REQ-P4K-117). A `SET` names the object by id and P4K GUID (REQ-P4K-117).

**Acceptance**

- [x] A city whose name, type and linked planet match one object is linked.
- [x] Two candidates open one review case and link nothing.
- [x] A manual link survives an APPLY that would link elsewhere.
- [x] An APPLY that would relink or unlink a station with a storage place changes nothing and opens
  one review case; clearing that link by hand is refused.
- [x] A station UEX names under a planet that the game hangs below the star system links through
  the next linked parent.
- [x] `Area 18`, `Pyro Gateway (Stanton)`, the nickname `Grim HEX`, `Mining Base #4RO-NVX` and
  `Deakins Research` link to `Area18`, `Pyro Gateway`, `Grim HEX`, `Mining Base #4R0-NVX` and
  `Deakins Research Outpost`; `Delamar`, a UEX planet, links to the game's only `Delamar`, a moon.
- [x] Of a placed and an unplaced record of one name, the placed one links.
- [x] An orbit takes the link of the planet with its UEX id; a terminal is never name-matched.
- [x] A search for `Area 18` finds the object `Area18`, and the other way round.

The tables are linked parents first: `star_system`, `planet`, `orbit`, `moon`, `city`,
`space_station`, `outpost`, `poi`, `terminal`. A name is normalised to lower case without
accents, every other run of characters one space, and compared with the object's English name. The
type is compared as a family, the type's lower-case name up to its first `_` (`Outpost_InvalidQT` is
`outpost`), taken from the types of the LIVE catalogue: `star_system` takes `star` (the star
carries the system's name, `Stanton`) and `solarsystem`; `orbit` `planet`, `jumppoint` and
`anomaly` (the jump points of Pyro and Nyx); `planet` `planet`; `moon` `moon`; `city`
`landingzone` and `manmade` (Levski); `space_station` `manmade` (Everus Harbor) and
`manmade_visibleoninteraction`'s family `manmade` (the Lagrange stations), and `landingzone`;
`outpost` `outpost`, `manmade`; `poi` `pointofinterest`, `outpost`, `manmade`, `asteroid`,
`navpoint`, `anomaly`; `terminal` `manmade`, `pointofinterest`, `outpost`, `landingzone`. A
row's linked parents are the parents it names (UEX's `*_name` columns: city, space station,
outpost, moon, planet, orbit) that are linked, nearest first, then its star system. A parent name
that rows of one table in one star system link to different objects names no parent. A stamped or
hidden object links nothing new.

A row's candidates come from the first of these steps that yields one (`StarmapCandidates`):

1. Each of the row's names in turn (`StarmapNameKeys`): its UEX name, the name without a trailing
   `(<its star system>)` or `(<its star system> system)` (`Pyro Gateway (Stanton)`), its UEX
   nickname (`Grim HEX` for Green Imperial Housing Exchange). A name finds the objects of its
   normalised form, else those of its compact form without spaces (`Area 18`, `Area18`). Of these,
   the objects of the row's type families below its nearest linked parent, else below the next
   linked parent up to its star system; else the one object of the name in its star system,
   whatever its type (`Delamar`, a moon in the game).
2. The one object of the row's type families in its star system whose compact name equals the
   row's with every `o` read as `0`, for a name that holds a digit (`Mining Base #4RO-NVX`).
3. The one object of the row's type families below its nearest linked parent whose normalised name
   is the row's plus whole trailing words, or the other way round (`Deakins Research`,
   `Kudre Ore Mine (Closed)`).

Of several candidates of one step, the only one the catalogue placed (with a `position`) wins; the
others are unplaced duplicate records. A star system's candidates are the objects of its name and
type. A terminal is never name-matched: it is no starmap object, its place is its nearest linked
parent (REQ-P4K-043), and its own link is only ever an admin's. An orbit that shares its UEX id
with a planet (`orbit.id_orbit = planet.id_planet`) takes that planet's link, and any other orbit
(Lagrange point, jump point, belt, star) links nothing. A row of a star system that links to no
object links nothing (`StarmapLinkRun`).

One candidate links. A row left unlinked is one `UNMATCHED` row and, unless REQ-P4K-060 says the
case could settle nothing, one case `STARMAP_LINK_AMBIGUOUS` or `STARMAP_LINK_NOT_FOUND` of kind
`STARMAP_OBJECT`, whose GUID is a name-based UUID of the table and the row; the report names the row
by its table and its UEX name, and a run that links the row closes the case as `RESOLVED`. A link
the run changes is a `CHANGED` row (`<table>.starmap_object_id`, old and new GUID). A protected link
the run would change opens the case `STARMAP_LINK_PROTECTED` of the same kind and GUID instead; the
row counts as linked, and the P4K import page offers the other objects that match it. While the
catalogue does not list the place's object and the run cannot tell whether it left the game, the run
neither opens nor closes that case.

The link columns are not mapped on the UEX entities, so a UEX sync never writes them. An admin sets
(`SET`), clears (`CLEAR`) or hands back to the import (`RELEASE`) a link at
`PUT /api/v1/catalog/admin/starmap/places/{kind}/{id}/link`; the request echoes the link and the
manual flag the admin saw and is a `409` when either changed meanwhile, so it never collides with an
edit of the row's UEX data. The row names its storage place, and the page offers no `CLEAR` for
such a row. The search for the object to link compares class names and names without case and blanks,
so `Area 18` finds `Area18`; the search of the UEX rows compares their names the same way. `SET` and
`CLEAR` mark the link manual (`starmap_link_manual`), which every APPLY leaves alone.

**Enforced by:** `P4kStarmapLinkTest`, `StarmapCandidatesTest`, `StarmapNameKeysTest`,
`StarmapLinkRunTest`, `StarmapPlaceKindTest`, `StarmapParentLinksTest`,
`P4kLocationReviewActionsTest`, `frontend/scripts/catalogue-admin.test.mjs` ·
**Code:** `P4kStarmapLinker`, `StarmapLinkRun`, `StarmapCandidates`, `StarmapNameKeys`,
`StarmapPlaceKind`, `StarmapParentLinks`, `StarmapPlaceRows`, `StarmapAdminService`,
`P4kRunResolvedCases` · **ADR:** [ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md),
[ADR-0395](../adr/0395-the-p4k-import-links-starmap-objects-and-shops-by-more-keys-and-opens-no-case-without-a-counterpart.md) · **Issues:** #2896, #3044

### REQ-P4K-036 — a storage place exists only on a starmap object and by an admin's confirmation

A storage place sits on an imported starmap object and shares its id (REQ-P4K-115). It exists only
once an admin created it on a visible object (REQ-P4K-038) or on a hidden one with an open proposal
(REQ-P4K-086), as an audit event. That holds for cities and space stations too: neither the UEX sync
nor the import creates one. The import proposes places (REQ-P4K-086) and puts one whose player
storage is gone up for review (REQ-P4K-088). A new place on an object a city or space station links
to takes over both references, and a city and a station on one object share the place; of several
cities or several stations on one object a live one wins, then the lowest UEX id. The refinery
rule (REQ-REFINERY-020) and the exchange `uex` reference keep running through city and station.

**A place completes its references.** A place without a city, or without a station, takes the one the
same rule picks as soon as one links to its object. A place whose city or station UEX no longer
reports live, or that the last complete UEX feed no longer contained, takes a live one on its object
instead, and the row it leaves behind is without a storage place from then on (REQ-P4K-086). A feed
with a failed part or a row without an id decides nothing (REQ-DATA-014). A live reference stays, and
a row another place references is never taken. This happens in every APPLY for all places, which reports each new reference as a
`CHANGED` row `location.city_id` or `location.space_station_id` by UEX name and which a preview shows
without writing it; after every UEX sync; and for the one place when an admin links a row to its
object.

**A link by which a place takes a city or station needs a confirmation.** Such a link is protected
from then on, so the page names the place before it is set, for a row without a place and for one
that leaves its own. The request says so with `joinsStoragePlace`; without it the link is refused
with `409` and changes nothing. A P4K review case offers it as `JOIN_STORAGE_PLACE` and names the
place. A link to an object whose place keeps its own live city or station takes nothing and needs no
confirmation.

**Acceptance**

- [x] The UEX sync creates no `location` row for a new live city or station.
- [x] A place confirmed for a city's object carries the city, and a refinery there is offered.
- [x] A station linked after its place exists becomes the place's station: its refinery is offered,
  the feeds announce the entries at the place, and its link is protected (REQ-P4K-035).
- [x] A live station replaces one UEX no longer reports, whether UEX marks it as not live or drops it
  from the feed; a second live station replaces none, and an incomplete feed replaces none.
- [x] A link by which a place would take a city or station is refused without the admin's
  confirmation; the page and the review case ask for it and name the place.
- [x] An admin creates a storage place on a visible outpost; a hidden object is refused.
- [x] An admin creates a storage place on a hidden object with an open proposal; the object stays
  hidden, and a second place on it is refused.
- [x] An APPLY creates no `location` row.
- [x] A taken name is refused as such at the name field, and the dialog stays open with the input; a
  second place on one object is another conflict and closes it.

`city.uex_reported` and `space_station.uex_reported` note whether the last complete feed contained the
row; the UEX sync alone writes them, and only this rule reads them. `is_available_live` stays as UEX
last stated it.

`POST /api/v1/locations` creates a storage place only on a starmap object (`starmapObjectId`, `400`
without one or on an object that is neither visible nor carries an open proposal) that carries none
yet (`409`), audited `CATALOGUE_STORAGE_PLACE_CREATED`. The request names the object by id and P4K
GUID (REQ-P4K-117). The object is set on create only; the shared
id lets one object carry at most one place. A new name that another place has, ignoring case, is refused;
a taken name is the only `409` with the code `DUPLICATE_ENTITY`, for a new place and for a renamed one.

Many objects share a name, so the dialog that creates a place shows the object's class name and star
system beside its name. A taken name is told at the name field, where a screen reader announces it, and the
dialog keeps the input; when the dialog was closed meanwhile, a toast tells it. The check before the
write ignores case; the unique constraint of the database does not. Of two admins who save the same
spelling at the same moment, the second gets the same answer, because the constraint is mapped to that
code; two spellings that differ in case can both be saved then. A fresh installation has no storage
places before its first P4K import; demo and E2E data create their own starmap objects.

**Enforced by:** `LocationStarmapNodeTest`, `LocationServiceTest`, `P4kStarmapImportTest`,
`UexSyncStoragePlacesTest`, `StoragePlaceRelinkTest`, `P4kStoragePlaceFollowTest`,
`UexSchedulerTest` · **Code:** `LocationService`, `UexStoragePlaceRows`, `P4kStoragePlaceFollower`,
`UexScheduler` · **ADR:** [ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md),
[ADR-0450](../adr/0450-the-p4k-import-proposes-storage-places-and-an-admin-confirms-or-dismisses-them.md),
[ADR-0480](../adr/0480-a-storage-place-and-its-starmap-object-share-one-id.md) · **Issues:** #2896, #3044, #4020, #4361

### REQ-P4K-115 — a storage place and its starmap object share one id

`location.id` is a foreign key to `starmap_object.id`. `location` holds only what the administration
writes: name, description, `hidden`, the home-location mark, and its references to city and space
station; the import writes `starmap_object` only, apart from the admin columns there. Of `location`,
UEX and the P4K import write nothing but the references to city and space station, by the rule of
REQ-P4K-036. `location.starmap_object_id` and `location.reference_only` do not exist.

The migration keeps the storage place's id. The seven tables that point at `location`, and the
exchange's stock lot keys, stay as they are; the references to the starmap object's id move: the nine
UEX tables, the parent, the storage inventory, the shops and the dismissed proposals. It runs in one
transaction and stops, naming the ids, when a storage place has no object, two places share one, a
place is marked `reference_only`, a place's id is already the id of an object, or the object a place
would take gives another `guid` than the place has; nothing changes then and the backend does not
start. The read-only `scripts/storage-place-id-precheck.sql` reports those states, and cities and
stations that link elsewhere than their place, on the schema of 1.30.4; the
[1.31.0 runbook](../RELEASE_1.31.0_PRODUCTION_RUNBOOK.md) says when it runs and how each is resolved.
The moved ids of the starmap objects are published as redirects (REQ-CATX-008), and the feeds announce nothing,
since name, `uex` and `guid` of every place stay.

**Acceptance**

- [x] After the migration every stock row, ship, refinery order and lot key names the same place as
  before, and every place reads its game data through its own id.
- [x] A database with an unlinked place, a shared object or a reference-only place stops the
  migration with the ids and keeps its data.
- [x] The check finds each state that stops the migration, and a database it calls clean migrates.
- [x] A `location` without a starmap object of its id is refused by the database.
- [x] The migration writes no entry into an exchange feed, and lists each moved id as a redirect.

`V562` finds every foreign key to `starmap_object` in the schema itself. Where a column carries an
origin attestation (REQ-P4K-085), its digest covers the id and moves with it, so a public value stays
public. The review cases of a starmap object move as well; an audit event keeps the id it was written
with, which `starmap_object_redirect` resolves.

**Enforced by:** `V562StoragePlaceIdMigrationTest`, `StoragePlaceIdPrecheckTest`,
`LocationStarmapNodeTest`,
`ExchangeLocationReannounceIntegrationTest`, `ExchangeLocationGuidIntegrationTest`,
`CatalogueRedirectServiceTest`, `ExchangeCatalogStarmapRowsTest` · **Code:** `catalogue.api.Location`,
`catalogue.internal.StarmapObjectRedirect`,
`V562__give_a_storage_place_and_its_starmap_object_one_id.sql` · **ADR:** [ADR-0480](../adr/0480-a-storage-place-and-its-starmap-object-share-one-id.md) · **Issues:** #4361

### REQ-P4K-116 — a storage place follows its station to a new GUID

When a complete starmap catalogue no longer lists the object of a storage place, and the place's city
or space station matches one new object beyond doubt, the APPLY moves the new GUID and game data onto
the place's row and keeps its id. The new object's own row is absorbed, and its id redirects to the
place (REQ-CATX-008). The change report lists the move, and it is an audit event of its own
(REQ-P4K-046). In doubt nothing moves: members' stock at the wrong place is worse than a review case.

Two APPLY runs that follow each other directly settle it: the first lists the old object, the second
marks it as gone and adds the new one. A sweep the mass guard holds back (REQ-P4K-012) moves nothing,
and neither does a catalogue that lists an object without a readable GUID or one GUID twice. The place
moves when every condition of this list holds, in the order the code checks them. The conditions 1 to 3
are about one row of the place, its city or its space station (`StarmapSoleMatch`,
`StarmapGonePlaces.match`); the others are about the place (`StarmapGonePlaces.successors`).

1. **One object only.** In the row's whole star system exactly one object may be the row's. An object may
   be it when it carries one of the row's names (REQ-P4K-035: the UEX name, the name without its star
   system, the nickname) in the normalised or the compact form, or a name the catalogue does not
   confirm; when the row's table accepts its type or the catalogue does not confirm the type; and when
   its parents lead to the star system or to an open end. An open end is a parent the catalogue cannot
   give, a link to a record the game does not have, an object the run does not list, or a circle. No
   object is preferred: neither a nearer nor a placed one, nor one found by an earlier name.
   An object that left the game, in this run or an earlier one, or that an admin hid is never the row's,
   but it holds the place when it carries one of the row's names, its stored type is unknown or accepted
   by the row's table, and its stored parents do not lead to a star system of another name: the new object
   may be its successor. The place's own object holds nothing, and neither do objects that left the game
   when each has a successor of its own already: the place's object or another one of them, first listed
   by the run that found it gone or by a later one (`StarmapSuccession`).
   **Limit:** a stored object without a name holds nothing. When the game never gave a readable name for a
   namesake and that one leaves with the place's object or before it, the place can move to a new object
   that is the namesake's successor. A row does not keep whether its object has no name or one that was
   never readable. The game has nameless objects of a fitting type without a star system, which could
   belong to any, so holding the place for them would hold every place that moves correctly.
2. **Confirmed.** The catalogue confirms its name, its type, its position and every parent up to the
   star system. A kept value is no confirmed value (REQ-P4K-003); that the object has no position is one.
3. **Found by the import too.** The steps of REQ-P4K-035 find exactly this object for the row. They may
   find another one, as they also take an object of another type.
4. **The same for every row.** The place's city and its space station have the same object. A row an
   admin linked has none.
5. **New.** The APPLY directly before compared the whole starmap with its catalogue (`SWEPT` or
   `SKIPPED_MASS_GUARD`, so it was complete and every record had a readable GUID) and listed the old
   object, and this run is the first that lists the other one: it had no row before. Everything else is
   not new: an object that returns, one a partial or held-back run added, and any object once the old
   one was gone for longer than one run. A GUID a place gave up when it moved has no row any more, so an
   object that returns under it is new. A new object therefore carries no storage place and no link.
6. **No other claim.** The object is not found by the steps of REQ-P4K-035 for another row of a city, a
   space station or a table linked before them, nor is it the only object of such a row by condition 1
   and 2, also when that row keeps another link because its own place protects it. An outpost or a point
   of interest no admin linked claims it too when it has a name, a type and a star system of the object
   by condition 1.

Otherwise the place keeps its id, its stock and its mark „nicht mehr im Spiel" until an admin decides.
While the old object stays away, no later run moves it either.

**The mass guard.** A run it holds back adds the new objects without moving a place, so they are not new
to the next run and an admin decides about every such place. The first APPLY of a patch that changes many
GUIDs therefore needs the "apply marking anyway" box (REQ-P4K-012).

When a row matches any object by the steps of REQ-P4K-035, the case is `STARMAP_LINK_PROTECTED` of the
first such row, the city before the space station; without a match it is `STORAGE_PLACE_OBJECT_GONE`
(REQ-P4K-088). When the newest APPLY that compared the whole starmap did not list the place's object,
marked as gone or not, the case asks for a check, also when one object fits exactly. It offers up to 20
objects: the exact matches below the row's nearest parent first, then what the row matches by another
type or spelling, then every other object of any type that carries a name of the row, except those below
the object of another UEX star system, and without an exact match also every object of a fitting type
below the nearest parent. The signals of an object show what fits: one below another parent lacks the
matching parent.

The rule reads the facts as they are after the run, so a preview decides like the APPLY. The report
lists every name the catalogue states and cannot give, also one whose text it lacks; a name a
correction gives (REQ-P4K-092) is read.

The place's row takes every column the import writes, so what an admin set on it stays: its
visibility override and its hiding (REQ-P4K-038). Every reference to the absorbed row names the
place's row then, open review cases and origin attestations (REQ-P4K-085) included, and a preview
reports the move without making it. Another module moves its own references in the same transaction
through `catalogue.api.StarmapObjectReassignmentParticipant`: the danger reports about a place
(REQ-TRADE-115) follow the object. The
change report shows the move as a `CHANGED` row `p4k_uuid` with the old and the new GUID, named by the
place, and lists the old GUID as no vanished object. `V563` makes
the unique constraint on `starmap_object.p4k_uuid` deferrable, so one statement moves a GUID between
two rows and the feeds announce a place's entries once.

**Acceptance**

- [x] A station that returns under a new GUID keeps its storage place, its stock and its id, and the
  feeds announce its entries with the new `guid`.
- [x] Two possible successors move nothing and open one review case, which stays when only one of them
  is left.
- [x] A partial starmap catalogue moves nothing.
- [x] A second object of the name whose type, position or parent, its own or one further up, the
  catalogue cannot read moves nothing and opens one review case; an object without a readable GUID
  moves nothing and opens none.
- [x] A new object of a longer name or of another type moves nothing, and its review case offers it.
- [x] An object the game had beside the vanished one moves nothing, also when it left the game before the
  vanished one or with it and returns alone.
- [x] A namesake below the same or another parent that vanished in the same run or an earlier one, or that
  an admin hid, moves nothing.
- [x] A station that got a new GUID before it had a place keeps its place at every later change.
- [x] Two namesakes that left before one object came move nothing.
- [x] An outpost or a point of interest of the name moves nothing.
- [x] An object another city links to moves nothing, and neither does one the city of a living place
  matches while that place protects its link, nor one an admin linked to an outpost before.
- [x] A station for which the import finds an object of another type by its name, and another one by its
  nickname, moves nothing, and the only object of two stations moves neither place.
- [x] An object of the name below another parent, an unplaced duplicate, an object of the nickname or one
  spelled without spaces beside the match moves nothing. The only object moves the place also when the
  catalogue states that it has no position.
- [x] Nothing moves when the APPLY directly before was partial, held an object without a readable GUID,
  or no longer listed the old object; after one the mass guard held back that listed it the place moves.
- [x] A run the mass guard holds back moves nothing, and a later one with the box leaves the place to the
  admin.
- [x] The review case of a vanished object asks for a check, also when the mass guard kept its mark off,
  and offers the other objects of the name, those without a readable type included.
- [x] A place on a city and a space station of which only the city matches moves nothing, in a second
  APPLY of the same catalogue either.
- [x] A match whose name, type, position or parent the catalogue cannot read moves nothing, and neither
  does one beside a namesake with a kept type of another table.
- [x] A namesake with a dangling parent, in a circle of parents, or below a stored object the catalogue
  does not list moves nothing, and neither does a match below such an object.
- [x] An object without a readable name, or whose text the catalogue lacks, is reported and holds the
  move back; one of another type or in another star system does not. A corrected name does neither.
- [x] A preview reports the move the APPLY makes, none to an object that returns to the game, and none
  when a second object of the name gets its type in the run.
- [x] A run that cannot tell whether the object left the game leaves an open link case open.

**Enforced by:** `P4kStoragePlaceFollowTest`, `StarmapSoleMatchTest`, `StarmapLinkRunTest`,
`P4kLocationReviewActionsTest`,
`StarmapObjectMoverColumnsTest` · **Code:**
`P4kStarmapLinker`, `StarmapSoleMatch`, `StarmapGonePlaces`, `StarmapRunHistory`, `StarmapMatchFacts`,
`P4kStarmapAbsence`, `P4kStarmapReviewIndex`, `P4kStoragePlaceFollower`,
`StarmapObjectMover`, `StarmapObjectReference`, `P4kSweeper` (V563) · **ADR:** [ADR-0480](../adr/0480-a-storage-place-and-its-starmap-object-share-one-id.md) · **Issues:** #4361

### REQ-P4K-117 — an admin moves a storage place to another object by relinking its station

Setting the link of a city or space station with a storage place from object A to object B asks what
the place does, and names the place and both objects: **move along**, or **stay at A**.

**The place moves along.** The rows of A and B swap GUID,
game data and the time they were first listed: the place keeps its id and now stands for B, and every reference to one of the objects
follows its GUID. The request is refused with `409` when B already carries a place or when the link
changed meanwhile. The move is an audit event of its own (REQ-P4K-046) and announces the feeds'
entries at the place (REQ-XCH-018).

**The place stays at A.** Only the row links to B: the place keeps its id, its object, its name and
everything stored there, and no longer references the row. Another city or station that links to A
takes the free reference (REQ-P4K-036), and the row is without a storage place from then on
(REQ-P4K-086) unless B carries one that takes it, which needs its own confirmation (REQ-P4K-036).
That is how an admin takes back a wrong link; the link of the row can then be cleared again. It is
one `CATALOGUE_STARMAP_LINK_SET` event that names the place left behind and the row that takes it
(REQ-P4K-046). When B already carries a place, the page offers this choice only.

The request names the row's storage place (`expectedStoragePlaceId`) and what it does
(`storagePlaceChange`, `MOVE` or `LEAVE`; `400` without it); a `SET` to another object
than the place's that names none, or another place, is refused with `409`, and so is a move onto an
object that left the game or while an import or a source sync runs. A may have left the game: that is
how an admin settles the `STARMAP_LINK_PROTECTED` case of a place without a clear successor
(REQ-P4K-116). The case offers the possible objects that carry no place as `MOVE_STORAGE_PLACE` and
names the place and its present object.

**An admin's write names the object of the game it means.** After a move an object's id stands for
another object of the game, so a page read before the move would name the wrong one. Creating a storage
place (REQ-P4K-036), dismissing a proposal (REQ-P4K-086), setting a link (REQ-P4K-035) and moving a
place therefore send, beside each object's id, the P4K GUID the admin saw: `starmapObjectGuid`, and
`expectedStoragePlaceGuid` for the object the moved place stands for. The backend locks the objects,
so a running move finishes first, and then compares: an id without its GUID is `400`, an id that stands
for another object by now is `409` and changes nothing. The page then says so and reloads its list.
A page that sends no GUID, or no body at all, was loaded from an older version of the app; the
frontend answers `422` with the message to reload the page, which the scripts of that version show.

**A link change locks before it reads.** Like a move it runs under the `SyncCoordinator` lock. It waits
at most 1.5 s for it, half the frontend's shortest limit on a backend call, so the answer arrives before
the page gives up. That lets another admin's change end first; while an import or a source sync runs on,
the change is refused with `409`, so the two never wait for each other's objects. It locks the picked
object, the one the row links to so far and the one of the place left behind, in the order of their
ids, and only then reads the row and its storage place. A place created meanwhile is therefore seen, and
its link stays protected.

What an admin set on an object, its visibility override and its hiding (REQ-P4K-038), follows the
GUID too. The station's link counts as set by hand afterwards. The place then references the city and
the space station that link to B; one that stays with A is without a storage place from then on
(REQ-P4K-086).

**Acceptance**

- [x] After the move the place's stock stands at B, A has no place, and a UEX terminal or shop linked
  to A still is.
- [x] A move onto an object that carries a place is refused.
- [x] A place that stays keeps its id, name and stock at A; the row links to B without a place, and
  its link can be cleared.
- [x] A `CLEAR` or a `SET` that meets a storage place created at the same moment waits and is refused.
- [x] A link change while an import runs is refused with `409` and changes nothing.
- [x] A link change or a move waits for another admin's change that ends within 1.5 s, and its wait
  stays at or below half of the frontend's shortest limit.
- [x] A creation, a dismissal, a link and a move with a GUID the object no longer has are refused with
  `409`, also when the move that changed it is still running; without the GUID they are `400`.

**Enforced by:** `StoragePlaceRelinkTest`, `StarmapLinkWaitBoundTest`, `StarmapObjectLocksTest`,
`StarmapObjectWriteContractTest`,
`StarmapStorageProposalDismissalTest`, `LocationStarmapNodeTest`, `P4kLocationReviewActionsTest`,
`StarmapObjectMoverColumnsTest`, `AdminStarmapControllerTest`, `AdminStarmapControllerMvcTest`,
`frontend/scripts/catalogue-admin.test.mjs` · **Code:** `StoragePlaceRelinker`,
`StarmapLinkChanger`, `StarmapAdminService`, `StarmapObjectLocks`, `StarmapObjectMover`,
`UexStoragePlaceRows`, `P4kStarmapReviewActions`, `static/js/catalogue/starmap.js`,
`static/js/catalogue/starmap-link-choice.js` · **ADR:** [ADR-0480](../adr/0480-a-storage-place-and-its-starmap-object-share-one-id.md) · **Issues:** #4361

### REQ-P4K-118 — an admin sets the surface type of a celestial body

`starmap_object.surface_type` selects the generated surface of a planet or moon shown large
(REQ-MAP-029): rock, ice, desert, gas, city, temperate or volcanic. A body without one is drawn as
rock; an object that is no planet or moon has none. An admin sets it on `/admin/starmap` with the
object's version, or clears it. The import never writes it, so it survives every APPLY; only an object
the game turns into something else than a planet or moon loses it. A change is an audit event
(REQ-P4K-046) and announces the rooms `catalogue-admin` and `catalogue`. A migration (`V571`) sets the
first values of the 29 planets and moons the owner approved, keyed by their P4K GUIDs.

The change goes to `PUT /api/v1/catalog/admin/starmap/objects/{id}/surface-type`; any other object
answers `400`. When a storage place moves to another object (REQ-P4K-116, REQ-P4K-117), the type goes
with the object of the game.

**Acceptance**

- [x] A set type survives the next APPLY; a stale version answers `409`.
- [x] A type on a station is refused by the database.
- [x] Every planet and moon of the approved list has its type after the migration.

**Enforced by:** `StarmapSurfaceTypeTest`, `V571StarmapSurfaceTypeMigrationTest`,
`AdminStarmapControllerMvcTest`, `frontend/scripts/catalogue-admin.test.mjs`

**Issues:** #4357

### REQ-P4K-037 — a linked place shows its P4K name, and only the curated name reaches the exchange

The UI shows the English P4K name of a linked place (REQ-P4K-023).
`location.name` stays the curated name, which only an admin writes: the UEX sync neither sets nor
resets it. The admin locations page shows the UEX name of a city or space station beside it when the
two differ. The curated name is no game text and the only location name that reaches the exchange. A
place additionally carries `guid` in the exchange, additive in `v1`; `uex:{kind,id}` stays, and the
write resolver tries `guid`, then `uex`, then the exact name (specified in
[`external-exchange.md`](external-exchange.md)).

**Acceptance**

- [x] A German page shows the English P4K name of a linked city; the exchange serves its
  `location.name`.
- [x] A UEX sync that renames a city leaves the curated name, and the admin page shows both names.

A place reads its starmap object through its own id; an object the sweep stamped or an admin hid
gives no `guid`.
`LocationDto` carries the object's `p4kName` and `p4kNameDe` and the `uexName` of the place's city,
else its space station (all read-only); the admin locations page shows the English P4K name under the
curated name, and the UEX name where it differs. The storage-place dialog of
`/admin/starmap` names the object by its P4K name. Its name field opens empty, or with the UEX name
on the proposal of a city or space station (REQ-P4K-086): the admin decides the curated name, and no
P4K text is copied into `location.name`.

**Enforced by:** `LocationNameDisplayTest`, `LocationStarmapNodeTest`,
`ExchangeLocationGuidIntegrationTest`, `ExchangeCatalogControllerTest`, `UexSyncStoragePlacesTest`,
`frontend/scripts/catalogue-admin.test.mjs` · **ADR:**
[ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md) · **Issues:** #2896, #3044

### REQ-P4K-038 — a starmap object is visible only inside a linked live star system

An object is **visible** when its `system` is linked to a UEX star system that is live-available,
`hideInStarmap` is `false` and `position` is set. Only a visible object can carry a new storage
place, apart from a hidden object with an open storage-place proposal (REQ-P4K-086). The starmap shows
the visible objects and, by the rules of REQ-MAP-009, the hidden ones that carry a storage place.
Everything else is imported and hidden, including objects outside any linked system.
An admin can set an object to visible or hidden explicitly; the override wins over the rule,
survives re-imports and is an audit event (REQ-P4K-046).

**Acceptance**

- [x] An object in a linked live system with a position and `hideInStarmap` `false` is visible; the
  same object with `hideInStarmap` `null` or `true`, or without a position, is hidden.
- [x] An admin override to visible survives the next APPLY.
- [x] An override, a link and a storage-place change announce the room `catalogue` beside
  `catalogue-admin` (REQ-MAP-014). *`CatalogueAdminLiveSyncTest`, `LocationServiceTest`.*

The object's `system` is the folder of its star system (`stanton`); it is linked to the UEX star
system whose normalised name equals it. An object the sweep stamped or an admin hid through a review
case is never visible. The override is `starmap_object.visibility_override` (`VISIBLE`, `HIDDEN`, or
`null` for the rule), set at `PUT /api/v1/catalog/admin/starmap/objects/{id}/visibility` with the
object's version and audited `CATALOGUE_STARMAP_VISIBILITY_OVERRIDDEN` (`visibility=VISIBLE|HIDDEN|RULE`).
The admin page `/admin/starmap` lists the objects with their visibility and the UEX rows with their
links. It names each P4K fact of an object, on a phone also the visibility, the setting, the system and the
linked object, which carry their column's label there, and every action and setting of a row is reachable on
every device class without scrolling the list sideways. A peer admin's link, visibility or storage-place change and an APPLY reload both lists in
place through the `catalogue-admin` room's `starmap` section (REQ-FE-010), and each announces the
`catalogue` room's `starmap` section for the open starmaps, as a UEX sync does. A dismissed
storage-place proposal stays with the admins. Every list read of the admin
starmap, shops and P4K import pages names its render target (`catalogue-link-admin.js`,
`readJson`): a later read of the target aborts the earlier one through the `krtFetch` supersede
key, and an answer that still arrives after it is dropped (REQ-FE-013). A link change refused as
`409` closes the picker and reloads the list, so no further pick is sent against the stale link;
a list that shrank below the page it shows reloads its last page.

**Enforced by:** `StarmapVisibilityTest`, `AdminStarmapControllerMvcTest`,
`CatalogueAdminLiveSyncTest`, `LiveSyncSectionMapParityTest` · **Code:** `StarmapVisibility`,
`StarmapAdminService`, `CatalogueAdminLiveSync` · **ADR:** [ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md) · **Issues:** #2902, #3044

### REQ-P4K-039 — no feature references a location by an external id

`personal_inventory_item.location_uex_id` and `location_type` move to a UUID foreign key on the
storage place, `personal_inventory_item.location_id` → `location.id` (`ON DELETE SET NULL`); the name
snapshot stays. This step is independent of the P4K import and may ship at any time.

The owner's decision (@greluc, 2026-11-05) fixes the edges:

- **Every resolvable row has a key.** The move (V344) gave a city or space station without a
  `location` row one of its own. No row is marked for reference only any more (REQ-P4K-115).
- **The member picker** (`GET /api/v1/personal-inventory/locations`, the admin twin
  `…/admin/{userId}/locations`) offers every non-hidden location plus every
  location one of the owner's own items already references. A write accepts exactly those, so every
  existing row stays editable, including one on a hidden place.
- **A squadron write takes only an offered place** (@greluc, 2026-11-07). A write that sets a
  storage place no picker offers, a hidden one, is a `400` with code
  `LOCATION_NOT_OFFERED`, which the frontend shows as `error.location.notOffered`. An entry whose
  place does not change stays editable whatever that place has become. The rule covers the Lager's
  Einbuchen, transfer and bulk Umbuchung (REQ-INV-065), the production book-in (REQ-INV-032), the
  purchasing delivery and its acceptance (REQ-PUR-015, REQ-PUR-016), the supply receipt and the
  recorded donation (REQ-SUP-009, REQ-SUP-011), the refinery order's create, update and store
  (REQ-REFINERY-020, REQ-INV-035), and the hangar's ship create, update and home location; an
  exchange undo does not put a ship back on such a place unless it is still there. The exchange
  resolver finds no such place by GUID, UEX link or name. Every path runs the one guard
  `catalogue.api.OfferedLocations`; the personal inventory keeps the member picker's rule above.
- **An unresolvable row stays.** A row whose UEX id resolves to no city or station keeps its
  snapshot with a `null` key; an update may keep it so, while dropping the key of a row that has one
  is a `400`. The API shows such a row with `locationId` and `locationType` `null`.
- `locationType` (`CITY`, `SPACE_STATION`, `OTHER`) is derived from the location's link for the
  marker only and is no longer stored.
- **The legacy columns go in the same migration** (@greluc, 2026-11-07): V344 drops
  `location_uex_id` and `location_type` together with the move, an owner-approved single-phase
  exception to the migration README's two-phase drop (ADR-0345 decision 8). An unresolvable row
  keeps only its snapshot.

**Acceptance**

- [x] The migration maps every personal-inventory row with a resolvable UEX id onto the location's
  UUID and keeps the name snapshot; the test covers an existing location, a created one shared by
  two rows, a taken name, and two unresolvable rows (a city and a station id).
- [x] No code and no column marks a place for reference only.
- [x] The member picker and the write accept an offered location or one the owner already uses, and
  nothing else.
- [x] Every squadron write refuses a hidden place with `LOCATION_NOT_OFFERED`,
  keeps an entry's unchanged place, and accepts an offered one; the exchange resolver and the ship
  undo find no such place.

**Enforced by:** `V344MigrationTest`, `V562StoragePlaceIdMigrationTest`, `LocationRepositoryTest`, `UexUniverseSyncServiceTest`,
`PersonalInventoryItemRepositoryTest`, `PersonalInventoryItemServiceTest`, `OfferedLocationsTest`,
`InventoryItemServiceTest`, `InventoryItemServiceBookOutTest`,
`InventoryCheckoutServiceBulkRebookTest`, `JobOrderItemProductionServiceTest`,
`PurchasingDeliveryServiceTest`, `SupplyDonationServiceTest`, `RefineryOrderServiceLifecycleTest`,
`RefineryOrderStoreServiceTest`, `HangarServiceTest`, `ExchangeLocationGuidIntegrationTest`,
`ExchangeJournalStateTest`, `DomainProblemContractTest` · **Code:**
`catalogue.api.OfferedLocations`, `catalogue.api.LocationNotOfferedException` · **ADR:**
[ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md) · **Issues:** #2896, #3043

## Loadouts and paints

### REQ-P4K-040 — a ship type's default loadout is stored as its port tree

The P4K is the only source. The `loadouts` kind is stored as a port tree per `ship_type`
(`entityKind = ship`): port `name`, `minSize`, `maxSize`, `types`, `flags`, `portTags` and
`requiredTags` (REQ-P4K-102), the default item (`itemGuid`, a nullable reference to `game_item`), `source`, and nested ports through a
parent reference. Item loadouts (`entityKind = item`) are stored per item (REQ-P4K-101). A ship
port keeps `displayNameKey` when it is a localisation key, a text that begins with `@`: a text from an
encrypted source and a `@LOC…` placeholder count as no key, and any other text of an open source is a
value of the wrong form (REQ-P4K-003). It stores its display name in `display_name_en` and `display_name_de`
(`V513`), resolved as an item port's (REQ-P4K-101): p4kx 0.5.3 publishes the text of every
loadout port's key in `texts.gameTexts` (p4kx#1221), English and German each where the game has
them. APPLY stores the tree of every ship the `loadouts` kind
lists; a `partial` kind leaves the trees of unlisted ships as they are, a `complete` kind also
removes the trees of ships it no longer lists, as far as the mass guard allows (REQ-P4K-012); a tree
that stays although the catalogue does not list it loses its attestation (REQ-P4K-085). APPLY
rewrites a tree only when it changed: `ship_type_loadout_digest` (`V485`) keeps
the kernel's canonical digest (`CanonicalDigest`, ADR-0447) of every stored value of the tree's
ports in write order (each parent by its place in that order, the resolved item row included, the
random row ids and the ship type left out), and a tree whose digest equals the stored one keeps its
rows; a missing digest rewrites the tree. A `complete` kind removes the digests of the trees it
removes, and an item merge that repoints a tree's ports removes that tree's digest. Ports with
`issues` and `unresolved` ports are counted in the change report, which counts every listed tree
whether it was rewritten or not.
`ship.fitted` stays independent of the ship type's default loadout. The exchange catalogue's
`loadouts` domain serves the ports, sizes, flags and default items to member clients. The public
variant includes only ports attested as `UNENCRYPTED` and omits the flags
([REQ-CATX-025](catalogue-exchange.md)).

The tree is `ship_type_loadout_port` (`V353`): one row per port with its ship type, its parent, its
place among its siblings, `types` as `Type` or `Type.SubType` per entry (the reduced catalogue
also names the subtypes of vehicle ports), `item_guid` (the
catalogue's GUID, kept for an entity without a row, a docked vehicle included), `item_unresolved`
(REQ-P4K-123), `game_item_id` and
`p4k_value_origin` (REQ-P4K-085). `V541` adds what p4kx reads from the port's flags,
`mount_editability` (`EDITABLE`, `UNEDITABLE`, `CONFLICTING` or `PRESENT_UNMARKED`) and
`mount_swap_only`, from `mountFlags`, and `visibility` (`VISIBLE`, `INVISIBLE` or `UNSPECIFIED`); all
are `null` when the export omits them, an item port's (REQ-P4K-101) the same. A word in
`unknownWords` is never interpreted. `V592` adds
`cargo_purpose` (`FREIGHT`, `CRAFTING` or `MINING`) and `cargo_purpose_value_origin` to a ship's port:
what the ship uses the grid at that port for, from `cargo.mounts[].purpose` of its base facts
(REQ-P4K-031). It belongs to the mount and never to the grid's item. A purpose the catalogue leaves
open or cannot read, and every other one of a ship whose mounts cannot all be read, keeps the stored
one without its origin while the port holds the same item, else it is `null`; the purposes that can be
read are stored all the same; a loadout of a stored ship whose record the catalogue lacks keeps them
the same way; `null` means unknown, not freight. Most are ordinary words of the game for a place, a side or a
body slot, which `P4kPortFlagWords` lists; every other word is one `UNKNOWN_VALUE` row per run and
kind (field `mountFlags.unknownWords`, `new_value` the word, `old_value` the ports that carry it) on
the first listed ship or item with such a port, whether the Basetool holds its row or not. A damaged
spelling of `editable` or `uneditable` is not listed, since it leaves open whether the port can be
changed. An unknown `source`,
`editability` or `visibility` reads as `null` and is one `UNKNOWN_VALUE` row (REQ-P4K-003) per listed ship
or item and value, whether the Basetool holds its row or not, so a preview shows what the APPLY that
creates the ship reports; a loadout that was not read in full is reported the same way. A negative
`minSize` or `maxSize`, which the contract declares unsigned, is stored as `null`. A ship loadout
with `issues` or unresolved ports is one `LOADOUT_ISSUES` report row (`old_value` the issue codes,
`new_value` the unresolved ports). A complete but empty kind removes nothing, as the sweep skips an
empty kind. The import streams the kind in a second pass over the upload, one loadout at a time,
because it is most of the file. An item merge moves the default item of a port onto the survivor.

**Acceptance**

- [x] A ship's tree is stored with nested ports and default items; a second APPLY replaces it.
- [x] An `itemGuid` without a `game_item` row stores the port with a `null` item reference.
- [x] An unchanged APPLY rewrites no tree; a changed port rewrites only its ship's tree, and a
  missing digest rewrites the tree.
- [x] The digest covers every stored value of a port and its place in the tree, not the row ids.
- [x] A ship port stores the display names of its key with their origin; a changed text rewrites
  the tree. A text of an open source that is no key keeps the ship's tree and is reported.
- [x] A ship port and an item port store `mountFlags` and `visibility`; an export without them leaves
  both `null`.
- [x] A flag neither p4kx nor the list of known words knows is one report row per run and kind with
  its ports, and a known one is none; an unknown
  source, editability or visibility is stored as `null` and reported once per ship.
- [x] A ship's port stores the purpose of its cargo grid with its origin; an unreadable purpose keeps
  the stored one without an origin until the port's item changes, and an unknown one is reported.
- [x] A preview reports the unknown source, editability and visibility and the issues of a ship the
  APPLY would create, as the APPLY does.

**Enforced by:** `P4kLoadoutImportTest`, `P4kItemLoadoutImportTest`, `LoadoutTreeDigestTest`,
`CanonicalDigestTest`, `P4kEnumCheckConstraintTest` ·
**Related:** ADR-0447, ADR-0457 · **Issues:** #3027, #3045, #2822

### REQ-P4K-041 — a paint is an item, and its ships are a link table

A paint is a `game_item` like any other item: the same matching, precedence and seeding. The link
table `ship_type_paint` holds the `shipGuids` assignment. APPLY replaces the links of every paint
the `paints` kind lists with a readable `shipGuids`; a `partial` kind leaves unlisted paints as they
are, a `complete` kind also removes the links of paints it no longer lists. Removing more links than
the mass guard allows needs the admin's box (REQ-P4K-012), and a link that stays unconfirmed loses its
attestation (REQ-P4K-085).

A link needs both rows: a paint whose item or a ship whose ship type the Basetool lacks links
nothing. A complete but empty kind removes nothing, and an item merge moves the paint's links onto
the survivor.

**Acceptance**

- [x] A paint fitting three ship types yields three link rows; one fitting none yields none.
- [x] A paint whose ship list or one entry of it cannot be read keeps its links without their
  attestation, and preview and APPLY report `shipGuids`; a list the source leaves out removes them.
- [x] A paint row without a readable item GUID leaves the links of every unlisted paint in place.

**Enforced by:** `P4kPaintImportTest` · **Issues:** #3027, #3045

### REQ-P4K-084 — an item's default mounts are stored per vehicle, with their editable and fixed ports

The reduced catalogue's `items[].defaultMountEditability` (p4kx 0.5.1) counts an item's mounts in
the default loadouts of the surveyed vehicles by flag state, per vehicle in `byVehicle[]`. The
import stores it in `game_item_default_mount` (`V488`): one row per item and vehicle GUID with the
mounts on a port flagged `editable` and on a port flagged `uneditable` (the fixed mounts); the
counts of several rows of one GUID are summed, and a vehicle with neither stores no row, whether
the export or a correction says so and also in a list that stays as stored (REQ-P4K-092). A row
without a readable vehicle GUID or count makes the whole cell unreadable.
`presentUnmarked`, `absentFlags`, `nullFlags`, `conflicting`, `unreadableFlags`, `swapOnly` and a
cell that holds no value prove no editable port and add nothing. The vehicle GUID is the P4K GUID
of a ship type where the Basetool holds one, and carries no reference, so a mount on a vehicle the
Basetool lacks is kept. The Lager reads the rows to book turrets (REQ-INV-029, ADR-0370
Amendment 3), and the catalogue exchange's `items` domain delivers them (REQ-CATX-013).

An APPLY writes only while the counts cover every vehicle loadout: the reduced catalogue's
`loadouts` complete with the selection `shipAndVehicleRoots` (completeness key `defaultMounts`). It
then replaces the rows of every listed item whose mounts changed, an item whose cell holds no value
losing its rows and one whose cell cannot be read keeping them (REQ-P4K-003), and a complete item
kind also removes the rows of items it no longer lists; removing more than the mass guard allows
needs the admin's box (REQ-P4K-012). A partial survey and a preview keep the stored rows, so a
correction of a mount waits for a complete survey (REQ-P4K-092).
An item merge moves the rows onto the survivor; a vehicle the survivor already has mounts on keeps
the survivor's row. A count field p4kx 0.5.1 does not define that counts a mount is an
`UNKNOWN_VALUE` row of the item (field `defaultMountEditability`, REQ-P4K-003), in a preview too.
The rows hold no game text (REQ-P4K-033).

**Acceptance**

- [x] An APPLY stores an item's editable and fixed mounts per vehicle, sums a repeated vehicle GUID
  and stores no vehicle without a flagged mount.
- [x] A second APPLY replaces an item's rows, and an item whose cell holds no value loses them.
- [x] A complete item kind removes the rows of an item it no longer lists.
- [x] A partial vehicle survey keeps the stored rows; a preview writes none.
- [x] An unknown count field is one `UNKNOWN_VALUE` row of the item.
- [x] A cell the catalogue cannot read is one `UNKNOWN_VALUE` row and keeps the item's rows.
- [x] An item merge moves the rows onto the survivor.

**Enforced by:** `P4kDefaultMountImportTest`, `P4kReducedDefaultMountsTest`,
`ItemReconciliationServiceTest` · **Code:** `P4kDefaultMountReconciler`, `GameItemDefaultMount`,
`P4kReducedDefaultMounts`, `CatalogueItemReassignmentRepository#defaultMounts` · **ADR:**
[ADR-0370](../adr/0370-the-lager-books-every-item-of-a-stocked-type-beside-blueprint-outputs.md)
(Amendment 3) · **Issues:** #3917

## Shops

### REQ-P4K-042 — shops are imported by their unique key, and UEX stays the price key

The `shops` kind is imported into `shop`, keyed by the catalogue's unique `key` (`entityGuid` is not
unique), with `system`, `kind`, `brand`, `commodityExchange` and the `starmapObjectGuid` reference.
A shop that vanishes from a complete `shops` kind is stamped (REQ-P4K-011); a partial kind never
sweeps. Prices, stock and demand never come from the P4K.

**Acceptance**

- [x] Two shops sharing an `entityGuid` with different keys are two rows.

The table is `shop` (V354), unique on `shop_key`; its `p4k_uuid` is a name-based UUID of the key, so
the run stamp, the sweep, the report and the review list key a shop like any other P4K row. Every
record with a key is matched by it or added (`ADDED`), and the P4K writes every column but the
terminal link: one the source leaves out is cleared, one that cannot be read keeps the stored value
(REQ-P4K-003). A changed column is a `CHANGED` report row. `kind` is a closed
set read through `P4kShopKind` (the 20 values of LIVE); an unknown one reads as `null` and is an
`UNKNOWN_VALUE`. `starmapObjectGuid` resolves to `starmap_object_id`, `null` when the tree lacks
the object. A key the catalogue repeats is read once. A catalogue without shops removes no shop, no
row of an item list and no terminal link; the shops and the rows of their lists lose their origins, as
those of any shop a catalogue does not list (REQ-P4K-044, REQ-P4K-085). The result's `shops` counts the shops (`matched`,
`enriched`, `created`) and the shops left without a terminal (`unmatched`, `review`).

**Enforced by:** `P4kShopImportTest`, `P4kTableHoldImportTest` · **Code:** `P4kShopReconciler`, `Shop`, `P4kShopDto` ·
**ADR:** [ADR-0347](../adr/0347-p4k-shops-join-uex-terminals-by-place.md) · **Issues:** #3028, #3046

### REQ-P4K-043 — a shop links to a UEX terminal by place, then by name

On APPLY a shop links to a UEX terminal through its starmap object (REQ-P4K-035), then by name at
or around that place. An ambiguous match opens a review case unless the case could settle nothing
(REQ-P4K-060); a manual link by an admin wins, survives re-imports and is an audit event
(REQ-P4K-046). An unlinked shop stays usable on the P4K side.

**Acceptance**

- [x] A shop whose place holds one terminal of the matching name is linked; two candidates open a
  review case.
- [x] A manual link survives the next APPLY.
- [x] A shop whose record names no place is reported `UNMATCHED` and opens no review case.
- [x] A shop inside a city links to the city's terminal; a shop whose containers place an outpost
  below its coarser place links to the outpost's terminal.
- [x] An item and a commodity terminal of one name are told apart by the shop's commodity facts,
  two districts of a city by the shop's containers.
- [x] A `Medical Shop` terminal links a pharmacy.

A terminal's place is its own starmap link (only ever an admin's), else the link of its nearest
linked UEX parent (REQ-P4K-035). A shop's places are, nearest first (`ShopPlaces`): its starmap
object, refined to the deepest object at or below it whose placing entity (the starmap record's
`entityName`) is one of the shop's `containers`, ignoring case; then that object's ancestors up to,
not including, the first celestial body (type family `star`, `solarsystem`, `planet`, `moon`,
`asteroid`, `jumppoint` or `anomaly`). The entity names come from the run's catalogue, so a
catalogue without starmap objects refines no place. The terminals whose place is one of these are
the terminals around the shop.

The name match reads UEX's `<shop> - <place>` naming: a terminal's part before its first ` - `,
normalised like a starmap name and without spaces, at least three characters, matches when the
shop's registry name, entity name or brand, compacted the same way, contains it; the longest match
at the nearest place that holds one wins (`ShopTerminalNames`). Of several equally long matches
(`ShopTerminalTieBreaks`), where they differ in UEX type, a commodity exchange or terminal, or a
shop of no known kind whose compact names hold `commodit`, takes the `commodity` or `commodity_raw`
terminal and any other shop the `item` terminal; else the terminal named
`<shop> - <district> - <place>` whose compact district, or one of the district's words of at least
five letters, is part of the shop's compact containers. Without a name match, a terminal around the
shop matches by alias (`ShopTerminalAliases`) when its compact shop part is one of these and the
shop's compact registry or entity name holds one of its words: `medicalshop` → `pharmacy`; `guns` →
`blackmarketfpsitems`, `weaponsmith`; `shipparts` → `shipitems`, `shipweapons`; `refineryshop` →
`refinerystore`, `refineryitemshop`; `refineryoresales` → `miningkiosks`; `filteredwater` →
`waterstall`; `cargoservices` → `cargooffice`; `shopterminal` → `trdpst`, `tradingpost`;
`friedgrubs` → `grubstallfried`; `clothingshop` → `clothingstall`; `hotdogs` → `hotdog`;
`torpedoburrito` and `burritobar` → `burritocart`; `landingservices` → `cryastroresupply`.

One candidate links; several or none leave the shop unlinked, one `UNMATCHED` row and, unless
REQ-P4K-060 says the case could settle nothing, one case `SHOP_LINK_AMBIGUOUS` or
`SHOP_LINK_NOT_FOUND` of kind `SHOP` with the shop's GUID; a run that links the shop closes the
case as `RESOLVED`, and a run whose catalogue leaves the shop out (a partial catalogue,
REQ-P4K-006) leaves its case as it is, as does one that cannot read the item list or the place of
a shop it cannot link. A shop whose record has no `starmapObjectGuid` has no place
to link by: it is one `UNMATCHED` row of the change report and opens no case (owner decision,
2026-11-07), and a run closes such a shop's earlier case as `RESOLVED`. A link the run changes is a
`CHANGED` row (`terminal_id`). A run links the shops against the starmap links and the places it has
just made, and a preview does so without writing them.

The link columns `shop.terminal_id` and `terminal_link_manual` are mapped read only and written
only by `ShopRepository`'s statements. An admin sets (`SET`), clears (`CLEAR`) or hands back to the
import (`RELEASE`) a link at `PUT /api/v1/catalog/admin/shops/{id}/terminal-link`, echoing the link
and the manual flag seen (`409` when either changed); `SET` and `CLEAR` mark the link manual, which
every APPLY leaves alone. The admin page `/admin/shops` lists the shops with their links and finds
terminals by name (`GET …/admin/shops/terminals`); a peer admin's link change and an APPLY reload
the list in place through the `catalogue-admin` room's `shops` section (REQ-FE-010).

**Enforced by:** `P4kShopTerminalLinkTest`, `ShopTerminalNamesTest`, `ShopPlacesTest`,
`ShopTerminalTieBreaksTest`, `ShopTerminalAliasesTest`, `AdminShopsControllerMvcTest` · **Code:**
`P4kShopLinker`, `ShopPlaces`, `ShopTerminalNames`, `ShopTerminalTieBreaks`,
`ShopTerminalAliases`, `ShopAdminService` · **ADR:**
[ADR-0347](../adr/0347-p4k-shops-join-uex-terminals-by-place.md),
[ADR-0395](../adr/0395-the-p4k-import-links-starmap-objects-and-shops-by-more-keys-and-opens-no-case-without-a-counterpart.md) · **Issues:** #3028, #3046

### REQ-P4K-044 — a shop's item list shows on the item as "available at"

Where a shop has an item list (`itemGuids`), it is stored as shop-to-`game_item` rows and shown on
the item to members as "available at". A `null` list means unknown, never "sells nothing"; an empty
list means the file lists no item.

**Acceptance**

- [x] An item listed by two shops shows both; a shop with a `null` list contributes nothing and is
  not shown as empty.

The rows are `shop_item` (V354); `shop.inventory` is `null` exactly while the list is unknown. APPLY
replaces the rows of every listed shop with the GUIDs that resolve to a `game_item`; a list the
source leaves out leaves none, and one that cannot be read keeps the rows and `inventory` without
their origins (REQ-P4K-003). Removing more rows than the mass guard allows needs the admin's box
(REQ-P4K-012), and the rows of a shop the catalogue does not list lose their origins (REQ-P4K-085).
`GET /api/v1/game-items/{id}/catalogue` carries `availableAt`: the shops that are neither stamped nor
hidden and whose list names the item, each with the name members read (REQ-MAP-018), its star system
and its place's names, one per name and place, by star system and then by that name. The item page
shows an empty list as unknown, never as "not available". An item merge moves the rows onto the
survivor.

**Enforced by:** `P4kShopImportTest`, `InventoryPageControllerMvcTest` · **Code:**
`ItemCatalogueDetailsService`, `catalogue/fragments/item-catalogue.html` · **ADR:**
[ADR-0347](../adr/0347-p4k-shops-join-uex-terminals-by-place.md) · **Issues:** #3028, #3046

### REQ-P4K-060 — a link case opens only where the game has a counterpart and the link feeds something

A UEX location row, a shop or a faction reputation the import leaves unlinked opens a review case
only where an admin's decision could settle something (owner decision, 2026-11-17). It opens none,
and stays one `UNMATCHED` row of the change report, for:

- a terminal, which is never a starmap object (REQ-P4K-035);
- an orbit, which takes its planet's link or none (REQ-P4K-035);
- a row of a star system that links to no object, as UEX lists systems the game lacks;
- a row UEX does not report live (`is_available_live` false) for which the game has no candidate;
- a POI or an outpost whose link would feed nothing: no UEX terminal names it as its place (the
  terminal rows name outposts, never a POI) and no storage place sits on or below one of its
  candidates;
- a shop whose record names no place (REQ-P4K-043);
- a shop without an item list, unknown or empty, whose link would show on no item (REQ-P4K-044);
- a shop without a match around which every UEX terminal is linked to a shop of the run, none at
  all included;
- a faction reputation without a name, its own or that of a game faction it rates (REQ-P4K-110);
- a faction reputation without a match while every UEX faction is linked to a faction reputation
  after the run, none at all included.

**Acceptance**

- [x] A planet of a UEX star system the game lacks links nothing and opens no case, even where an
  object of its name exists in another system.
- [x] A terminal and a Lagrange orbit open no case.
- [x] A POI without terminals and storage places opens no case; an outpost a terminal names does.
- [x] A shop with no terminal around it, one whose terminals around are all taken and one without
  an item list open no case.
- [x] A station UEX stops reporting live and a shop that loses its item list close their open
  cases on the next APPLY.
- [x] A faction reputation without a match opens no case while every UEX faction is linked.

An APPLY closes an open case of such a row or shop as `RESOLVED`, as it does for every link case
it no longer finds (REQ-P4K-016); an admin's link, clear or case resolution is never touched. A
shop's surroundings are its places of REQ-P4K-043, and a terminal is taken when a shop of the run
links to it after the run, an admin's link included.

**Enforced by:** `StarmapLinkRunTest`, `P4kStarmapLinkTest`, `P4kShopTerminalLinkTest`,
`P4kFactionLinkTest` · **Code:** `StarmapLinkRun`, `StarmapCaseRules`, `P4kShopLinker`,
`P4kFactionLinker` · **ADR:**
[ADR-0395](../adr/0395-the-p4k-import-links-starmap-objects-and-shops-by-more-keys-and-opens-no-case-without-a-counterpart.md)

### REQ-P4K-110 — a faction reputation links to a UEX faction by name, then by its game faction

On APPLY each faction reputation links to the UEX faction (`faction`) of its name (owner decision,
2026-12-20): the reputation's English name, normalised like a starmap name (REQ-P4K-035), is
compared with each UEX faction's normalised name; where it names none, the English names of the
game factions that rate the reputation (`game_faction.faction_reputation_id`, REQ-P4K-090) are
compared the same way. UEX lists no faction code, so the name is the only key. One UEX faction
links; several open a case `FACTION_LINK_AMBIGUOUS`, none a case `FACTION_LINK_NOT_FOUND`, both of
kind `FACTION_REPUTATION` with the reputation's GUID, unless REQ-P4K-060 says the case could
settle nothing. Each unlinked reputation is one `UNMATCHED` row of the change report, and a link
the run changes is a `CHANGED` row (`uex_faction_id`). A run that links the reputation closes its
case as `RESOLVED`, and a run whose catalogue leaves it out leaves the case as it is. The UEX
factions are read as stored, so a preview links against the last UEX sync.

The link columns `faction_reputation.uex_faction_id` and `uex_faction_link_manual` (V527) are
mapped read only and written only by `FactionReputationRepository`'s statements. An admin sets
(`SET`), clears (`CLEAR`) or hands back to the import (`RELEASE`) a link at
`PUT /api/v1/catalog/admin/factions/{id}/uex-link`, echoing the link and the manual flag seen
(`409` when either changed); `SET` and `CLEAR` mark the link manual, which every APPLY leaves
alone. Each change is an audit event `CATALOGUE_FACTION_LINK_SET`, `…_CLEARED` or `…_RELEASED`
(REQ-AUDIT-001). The admin page `/admin/factions` (`CATALOGUE_CORRECT`, palette) lists the faction
reputations with their links and finds UEX factions by name
(`GET …/admin/factions/uex-factions`); a peer admin's link change and an APPLY reload the list in
place through the `catalogue-admin` room's `factions` section (REQ-FE-010). A faction case on the
import page proposes the UEX factions of the reputation's names, else every UEX faction no
reputation links to, and its action `LINK_UEX_FACTION` sets the link as the page does. The link
feeds no member page; no UEX value enters the interface beyond the admin's choice of a UEX
faction.

**Acceptance**

- [x] A faction reputation whose name matches one UEX faction links; two matches open a case.
- [x] A reputation without an own match links through the name of a game faction that rates it.
- [x] A manual link and a manual clear survive the next APPLY; a release hands the link back.
- [x] A stale link change is `409`, and every change is audited.
- [x] A preview reports the link changes the APPLY writes.

**Enforced by:** `P4kFactionLinkTest`, `UexFactionMatchesTest`, `P4kFactionReviewActionsTest`,
`AdminFactionsControllerMvcTest`, `CatalogueAdminLiveSyncTest`, `LiveSyncSectionMapParityTest` ·
**Code:** `P4kFactionLinker`, `UexFactionMatches`, `FactionLinkAdminService`,
`AdminFactionLinkController`, `P4kFactionReviewActions`, `factions.js` · **Issues:** #4050

## Texts, audit and monitoring

### REQ-P4K-045 — a P4K description is stored with real line breaks

The game's localisation writes a line break inside a text as backslash and `n`. Every description
the import stores (`material.description`, `manufacturer.description` and `description_de`, the
`description_en` / `description_de` of `game_item` and `ship_type`) holds real line breaks, never
the escaped form: the import decodes every remaining escaped pair before it matches, fills or seeds
anything. V308 decoded the rows stored before. The material detail page shows the line breaks
(`white-space: pre-line`).

**Acceptance**

- [x] An imported description `NDR: 08\nEffect: Toxic` (escaped) is stored with a real line break.
- [x] V308 turns a stored escaped line break into a real one and leaves other text unchanged.
- [x] The material detail page renders each line of the description on its own line.
- [x] A description that already holds a line feed is stored unchanged.

**Enforced by:** `P4kTextTest`, `V308MigrationTest` · **Code:** `P4kText`, `P4kLocalisedText`,
V308, `catalogue/material-detail.css` · **Moved from:**
REQ-DATA-025

### REQ-P4K-121 — a marker of the game files is no text

Where the game has no text, its localisation sometimes writes a marker instead. A display text of
the catalogue that is, as a whole and apart from surrounding blanks, one of these markers reads as
absent, in either language and whatever field it fills:

- `$%/3.0_N/A`, with any version number;
- `PLACEHOLDER`, `PH` and `TBD`, in capitals;
- an engine marker in arrow brackets, such as `<= DEBUG =>`, `<= PLACEHOLDER =>` or `<-=MISSING=->`;
- the missing translation, `! GERMAN_(GERMANY) TRANSLATION NOT FOUND FOR LOCID: … !`.

A text that holds anything beside a marker is kept as it is, so a stub such as
`PH - Navy Surplus Description` or `(PH) S42 Towel Rod` stays, and so does a weapon description with
the line `Attachments: N/A`. Whether a stub is good enough to name a new item is decided by
REQ-P4K-009. The localisation key of a marked text is kept.

An absent text never clears a stored one, and the P4K import fills an item's and a ship type's
description only where there is none, so `V552` clears the markers earlier imports stored in their
`description_en` and `description_de`, with their attestation (REQ-P4K-085).

The SC Wiki takes its descriptions from the same game files, so its sync reads an item's and a
vehicle's description by the same rule: a marker is no text, and a locale without a text keeps the
stored one, a ship type's German description included. An item name that is a marker names no item
either: it renames none, UEX may name the item, the full item sync creates no item from it, and one
a blueprint needs is stored under its GUID until a source names it.

Measured on the LIVE export of p4kx 0.5.6 (30,809 texts): 980 are a marker, 957 of them missing
German translations of item names and descriptions; the others are eight times `$%/3.0_N/A` (four
texts in both languages, the descriptions of six starmap objects), eight times `PLACEHOLDER` and once `PH` (item names),
three times `TBD`, twice `<-=MISSING=->` (the Bengal and a jetpack) and once `<= DEBUG =>`. No text
that says anything is among them.

**Acceptance**

- [x] Each marker reads as absent in both languages; the key stays.
- [x] A text that holds more than a marker is kept.
- [x] A starmap object whose description is a marker has none, and an item whose German description
  is the missing translation has only its English one.
- [x] V552 clears a stored marker of every form with its attestation and leaves every other
  description.
- [x] A marker the SC Wiki delivers writes no description and keeps the stored one, for an item and
  for a vehicle.
- [x] A marker the SC Wiki delivers as an item's name names no item.

**Enforced by:** `P4kTextTest`, `P4kStarmapImportTest`, `P4kNamesTest`,
`V552ClearGameMarkerDescriptionsMigrationTest`, `ScWikiItemFieldWriterTest`,
`ScWikiVehicleSyncServiceTest`, `GameItemNamePrecedenceTest`, `ScWikiItemSyncServiceClosureTest` ·
**Code:** `P4kText`, `P4kLocalisedText`, `ScWikiDescriptions`, `GameItemNamePrecedence`, V552

### REQ-P4K-046 — catalogue admin activity is audited

The catalogue admin area is the audited area `AuditDomain.CATALOGUE` (REQ-AUDIT-001). Within this
spec that covers: a P4K preview enqueued (one event per job, with the Build) and an APPLY (one event
per run, with Build, run id and counts per kind; actor the admin who enqueued it), each mass-guard override (REQ-P4K-012), each review resolution (REQ-P4K-016) and each place a
storage case's hide hides (REQ-P4K-088), each
manual starmap link (REQ-P4K-035), shop link (REQ-P4K-043), visibility override (REQ-P4K-038) and
surface type (REQ-P4K-118),
each storage place an admin creates on a non-UEX node (REQ-P4K-036), each storage-place proposal
an admin dismisses (REQ-P4K-086), each storage place an APPLY moves to a new GUID (REQ-P4K-116)
or an admin moves to another object (REQ-P4K-117),
each item an admin hides
as not obtainable or offers again (REQ-P4K-048), each concept-ship override an admin changes and
each concept mark that moves with it (REQ-P4K-081), each material an APPLY hides as sourceless
(REQ-P4K-075) or retires as a leftover (REQ-P4K-076…078), and each correction a curator makes,
changes or lifts (REQ-P4K-093). `p4k_import_change` stays the
detail record of a run, whose `UNMATCHED` rows a later complete run of the kind replaces
(REQ-P4K-014); the audit event carries no free text.

**Acceptance**

- [x] A P4K preview enqueued and an APPLY each write exactly one `CATALOGUE` event with the job or
  run id as subject, the Build and, for the APPLY, the counts per kind.
- [x] Each mass-guard override, review resolution, manual starmap or shop link, visibility
  override and storage place writes exactly one `CATALOGUE` event with the row UUID as subject;
  the event types of the override and the review resolution exist.

The starmap's events are recorded: `CATALOGUE_STARMAP_LINK_SET`, `…_LINK_CLEARED` and
`…_LINK_RELEASED` (subject the UEX row, details `kind`, `starmapObjectId`,
`previousStarmapObjectId`, and for a set link the storage place left behind as `leftStoragePlaceId`
and the row's own as `storagePlaceId`, the other rows these places took as `leftStoragePlaceTakenBy`
and `storagePlaceTakenBy`, and the rows a place gave up for a live one as `replacedRowIds`, each when
there is one),
`CATALOGUE_STARMAP_VISIBILITY_OVERRIDDEN` and `CATALOGUE_STARMAP_SURFACE_TYPE_CHANGED` (subject
the starmap object), `CATALOGUE_STORAGE_PLACE_CREATED` (subject the place, details
`starmapObjectId`, `hidden`) and
`CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED` (subject the starmap object, details `guid`), and `CATALOGUE_STORAGE_PLACE_GUID_MOVED` and
`CATALOGUE_STORAGE_PLACE_RELINKED` (subject the place, details `guid`, `previousGuid`); the shop's are `CATALOGUE_SHOP_LINK_SET`, `…_LINK_CLEARED` and
`…_LINK_RELEASED` (subject the shop, details `terminalId`, `previousTerminalId`); an item's hide
and offer-again is `CATALOGUE_GAME_ITEM_OBTAINABILITY_CHANGED` (subject the item, details
`obtainable`); a ship type's concept-ship override is `CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED`
(subject the ship type, details `from`, `to`) and the mark it moves
`CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED` (details `cause`, `from`, `to`).

**Enforced by:** `CatalogueAuditTest` (the catalogue admin edits), `P4kImportAuditTest`,
`P4kImportJobServiceTest`, `P4kImportJobRunnerTest`, `P4kImportServiceSweepTest` (the mass-guard
override), `P4kReviewServiceTest` (the review
resolutions), `P4kStarmapLinkTest`, `StarmapVisibilityTest`, `LocationStarmapNodeTest`,
`P4kStoragePlaceFollowTest` and `StoragePlaceRelinkTest` (the moved storage place),
`P4kShopTerminalLinkTest`, `GameItemAdminServiceTest` (the item hide),
`ShipTypeConceptOverrideControllerTest` (the concept-ship override) · **ADR:** [ADR-0346](../adr/0346-catalogue-admin-activity-is-audited-in-its-own-domain.md) · **Issues:** #2901, #3032

### REQ-P4K-047 — the import is monitored and says when it is due

The P4K import's metrics, alerts and dashboard are REQ-OBS-022 and REQ-OBS-023 in
[`observability.md`](observability.md): the upload rejections by reason, the last-run gauges per kind
and outcome, unknown grade and class values, the `itemClass` null share, stamped rows, open review
cases, and the "P4K import due" signal. `/admin/p4k-import` shows a "P4K import due" banner as soon
as the UEX or the Wiki game version is newer than the patch version (REQ-P4K-005) of the last
successful APPLY whose version is known, or no such APPLY exists. Every APPLY run also records
the share of the catalogue's items without `itemClass` (`p4k_import_run.item_class_null_share`).

**Acceptance**

- [x] With no run, and with a Wiki version newer than the last run's patch, the banner shows; with
  equal versions it does not.
- [x] A later run with an unknown version does not replace the earlier run as the comparison basis.

**Enforced by:** `P4kImportDueTest`, `P4kItemClassShareTest`, `AdminP4kImportDueMvcTest` ·
**Issues:** #2895, #3034

## Corrections

A **correction** replaces one value of the P4K export with the value a curator or scmdb says is
right, on every import until it is lifted. The **raw value** is the value the export carries, the
**corrected value** the one the import uses instead; to **lift** a correction ends it, so the next
APPLY imports the raw value again (ADR-0454).

### REQ-P4K-091 — a correction addresses one value of the export and keeps its reasons

A correction's address is the record's kind and GUID, a field path through the import's parsed
record and, for a list, the index of one entry. The path names record components separated by
`.`, and a list on the way narrows to one entry by its position (`tiers[1].craftTimeSeconds`) or by
the one entry whose plain component holds a value (`optional[slot=second].count`); it has at most
255 characters, never names the record's GUID or a value's origin, and ends at a plain value, a
record, or, with an index, one list entry. Every kind but the pledge dataset is correctable. Not
correctable are the values the import joins from several rows of the export with one origin: an
item's facts (`facts`, REQ-P4K-111) and loadout values (`loadoutValues`, REQ-P4K-119) and a ship's
power pools (`powerPools`, REQ-P4K-119); a path to or into them is refused. So is a path to or into a
ship's mounted grids (`cargo.mounts`) and one to its `cargo` as a whole: the container sizes are
derived from the grids' purposes while the export is read (REQ-P4K-104), so a corrected purpose would
change the port alone. The sizes (`cargoContainerScu`) and each capacity (`cargoScu`,
`cargo.craftingScu`) are corrected directly. A
value is stored as the canonical JSON of the field's type, so two equal values have equal text; a
dangling reference is a valid value. A `null` removes a list entry only by its index; a path that
itself ends at an entry (`fireModes[0]`) does not take one.

A correction stores the corrected value, the raw value it stands against (set by the first run
that applies it), the raw value the last run saw, its source (`CURATOR` or `SCMDB`), the reason in
German and English, an optional `http(s)` evidence link, its author, its creation time, the run it
was made against and the last run that applied it. A curator's reasons are mandatory, one line and
at most 300 characters each; an scmdb correction carries scmdb's note as the English reason only.
One correction per address and source is live (`uq_p4k_correction_live`); a lifted correction stays
with who lifted it and when. A changed reason or evidence keeps the earlier one in the
correction's reason history (`p4k_correction_reason_history`) with who replaced it and when.

A target change after an APPLY keeps the last applying run and the raw observation.
`p4k_correction.replacement_pending` hides the marker until a run applies the replacement.
Changing the reason alone updates a visible marker immediately. V804 identifies outstanding
curator edits through the changed fields recorded after that run in the catalogue audit trail.
The scmdb overlay updates its values within the APPLY itself.
V805 checks the order and targets of retained correction reports. It compares steps
within the same import run, record kind and GUID. The migration stages active corrections,
relevant steps and their resolved paths in temporary tables that expire at commit.
The upgrade test covers 2,500 steps across 1,250 items under a 30-second limit per statement.

An applied target that contradicts the current replacement keeps its marker hidden even if the
audit event has expired. Redacted values and a shared truncated prefix alone cannot
establish such a mismatch. A fresh APPLY records the full observation.

The author, the lifter and who replaced a reason outlive their accounts as catalogue acts: never
merged, exported to the member as their own acts (`catalogueCorrectionsMade`,
`catalogueCorrectionReasonsReplaced`, REQ-SEC-058) and set to the sentinel id three years after
the act (`catalogue_acts`, REQ-DATA-047). The reasons and the link are searched by the
Personensuche and reviewed by hand on an erasure. The live corrections per source are the gauge
`basetool_p4k_corrections_live{source}` (REQ-OBS-022).

**Acceptance**

- [x] A path reaches a component, a list entry by position or by selector, and a sourced value
  or list entry through to its value; a replaced value lands in a copy of the record and keeps its
  origin.
- [x] A path to the GUID, to an origin, to a missing component, a list without an index, an index
  on a plain value, a selector on a record value and a `null` at a path that ends at a list entry
  are refused, and so is a path to an item's facts or loadout values or a ship's power pools, its
  mounted grids or its whole cargo.
- [x] One count of an item's mounts on a vehicle is corrected alone
  (`defaultMounts.vehicles[vehicleGuid=…].editable`); a count below zero or a `null` changes nothing.
- [x] A value a list's table cannot hold, such as a fire rate of 0, a port without a name or a size
  below 0, is refused with `400`, and the answer names the field.
- [x] A second live correction on the same address and source is refused; a lifted one does not
  block a new one.

**Enforced by:** `P4kRecordPathsTest`, `AdminP4kCorrectionControllerMvcTest`,
`P4kCorrectionBusinessGaugesTest`, `GdprParticipantCoverageTest`, `DataExportEndStateTest`,
`P4kCorrectionImportTest` (every kind but the pledge dataset is stored and applied) ·
**Code:** `P4kCorrection`, `P4kCorrectionPath`, `P4kRecordPaths`, `P4kCorrectionValues`,
`P4kCorrectableKinds`, `CatalogueActorNameRetention` (V502) · **ADR:**
[ADR-0454](../adr/0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md) · **Issues:** #3092

### REQ-P4K-092 — the corrections overlay applies before any reconciler

An APPLY and a preview apply the live corrections to the parsed catalogue before any reconciler
reads it (`P4kCorrectionOverlay`); the reconcilers read the corrected records unchanged. A
curator's correction wins over an scmdb one on the same address, which then rests. Within a record
the replacements apply in the order they were made, then the removals from the highest index down.
A list entry is replaced, or removed by a corrected value of `null`; nothing is inserted. A
correction changes only the record it names; what other rows derive from it follows through the
reconcilers.

A correction is stored, or opens the case `CORRECTION_TARGET_MISSING` (REQ-P4K-094) and changes
nothing:

- **The corrections of a record are judged together**, so the outcome does not depend on the order
  they were made in. One that cannot be stored is left out, and the others are judged again without
  it.
- **A stat** is stored even while its source holds a cell the catalogue cannot read, the corrected
  one included (REQ-P4K-003), as long as the corrections settle its value. A stat built from several
  values, as a weapon's damage from its damage types, is computed only when each one can be read or
  is corrected; a correction of the whole object (`stats.weapon.ammo.damage`) settles all of them, a
  damage type it does not name being zero.
- **A list the import writes** (REQ-P4K-003) takes a correction at its place in the catalogue's list,
  a repeated key included. An entry the correction removes goes whatever the mass guard says
  (REQ-P4K-012).
- **A list that stays as stored** takes a correction of a value inside one entry only, and only in the
  stored entry with the same key. That key must occur exactly once in the catalogue's list and once
  in the stored one, and the correction must not change it. A position never stands in for a key. When
  a row of the list cannot be placed or the list's dataset is not complete, no entry is certain. A
  correction of a whole entry or of the whole list waits for a catalogue the import can read. The
  list has no attestation (REQ-P4K-085).
- **A list its table would refuse** is not written with the correction that causes it: two ports of
  one container at one place, or two rows of one vehicle whose counts add up to more than the column
  holds. The list is stored without that correction. A value that no list could hold is refused when
  the correction is made (REQ-P4K-091); one stored before opens the case.
- **A shop's item list** (REQ-P4K-044) takes the correction of an entry the export cannot read, once
  every other entry can be read; until then the stored list stays and the correction opens its case.
  An item a correction takes off the list and a ship a correction states is no variant go without
  the box of the mass guard (REQ-P4K-012).
- **The costs of a blueprint's tier** are judged on the tier with all its corrections, as a recipe is
  stored whole or not at all (REQ-P4K-003). A correction supplies an unread value by replacing it, its
  line or the entry the export does not give, or by removing that entry. Once no value stays unread
  the recipe is stored; while one does, every correction in the tier's costs opens its case. A
  correction that spoils readable costs is left out alone; when others spoil costs the export leaves
  unread as well, the one that supplies the unread value is left out with them. A correction also
  opens its case when the import would drop a line or a range for it: a kind the import does not know,
  or a line without its quantity or options. A recipe whose tier the export did not give whole counts
  as encrypted (REQ-P4K-085), since no export confirms what the correction supplied. The removal of a tier is judged on the tier that is the first one then. The
  craft time is corrected at the blueprint (`craftTimeSeconds`); nothing reads it inside a tier, so a
  correction there opens its case, as does a replaced tier that states another one.
- **The origin of a corrected value** never comes from the correction, whatever `origin` its JSON
  states. A value or part that replaces one of the export keeps that one's origin. One that stands
  where the export states none, and a part without an origin of its own that is replaced as a whole,
  as a cost line or a tier with its costs, counts as `ENCRYPTED`, and so does every origin that
  encloses it. The recipe with such a line is therefore not public (REQ-P4K-085).
- **A number that is not finite** is refused when the correction is made (REQ-P4K-091); one stored
  before opens the case.
- **The stored item** a list belongs to is the one that holds the record's GUID or moves to it in
  this run (REQ-P4K-055), so a correction reaches its entry in the run of the move. A list whose
  stored item is not the only one is left as it is.
- **A value table** (REQ-P4K-119) takes none: a path to or into its values is refused (REQ-P4K-091),
  and a stored correction of one opens the case.
- **A `null` at a path that ends at a list entry**, which a stored correction may hold, reaches
  nothing.

Resolve a selector against the record at that step. Use the original export entry at
the resolved position for the raw value, accounting for removals in enclosing lists.
The review case and report keep the correction's declared path.

Each replaced value is a `CORRECTED` row of the run's change report with the field path and index,
the raw and the corrected value; a game text's row carries neither value. A preview applies and
reports the corrections and stores nothing of them.

**Acceptance**

- [x] A correction replaces its value on every APPLY, and the run reports it as `CORRECTED`.
- [x] A curator's correction wins over an scmdb one on the same address.
- [x] A list entry is replaced or removed.
- [x] A preview reports the corrected value and writes neither the row nor the correction.
- [x] A corrected stat, fire mode, default mount and port is stored while another cell of its source,
  or its own, cannot be read; what no correction reaches stays as it is stored.
- [x] Whichever single cell of an item's rows the catalogue cannot read, with and without
  corrections, no stored value of its lists, stats, facts and value tables is lost or moved; each
  correction is stored or has its case, a preview reports the same, and a second APPLY changes
  nothing.
- [x] A correction in a kept list whose entry is missing or whose key repeats changes nothing and
  opens `CORRECTION_TARGET_MISSING`; in a list the import reads it changes the entry at its place.
- [x] A correction of one damage type beside an unreadable one stores nothing and opens the case; one
  of the whole damage, or one of each unreadable type in either order, is stored.
- [x] A mount count corrected to 0 beside a count of 0 stores no row, in a list the import reads and
  in one that stays, and the preview reports the same.
- [x] A correction that puts a port at a taken place opens the case, and the run stores the list
  without it.
- [x] A correction of the only unread value of a recipe, one for each of two unread values, one of the
  line that holds it and one that removes the cost no row states are stored; a correction of one of
  two unread values or of a value beside one opens the case and the stored recipe stays.
- [x] A correction in the kept list of an item whose GUID moves to another row applies in that run,
  to that row.
- [x] A stored `null` at the place of a list entry opens the case, and the run goes on.

**Enforced by:** `P4kCorrectionImportTest`, `P4kCorrectedRecipeImportTest`, `P4kCorrectedStatImportTest`,
`P4kUnreadableCellImportTest`, `P4kWeaponModeImportTest`, `P4kDefaultMountImportTest`,
`P4kItemPortImportTest`, `P4kMovedItemListImportTest`, `P4kRecordPathsTest` ·
**Code:** `P4kCorrectionOverlay`, `P4kLaidCorrections`, `P4kRecordCorrections`, `P4kKeptEntries`,
`P4kRecordLists`, `P4kUnreadStats`, `P4kTierCosts`, `P4kPartlyRead`, `P4kItemListReconciler`, `P4kImportService`, `P4kImportReport` ·
**ADR:**
[ADR-0454](../adr/0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md) · **Issues:** #3092

### REQ-P4K-093 — curators make, change and lift corrections through the API, audited

`/api/v1/catalog/admin/import/p4k/corrections` lists the live corrections, or the lifted ones,
page by page and narrowed by source, kind, record GUID and path (an unknown source or kind is
`400`), reads one, creates a curator's correction (`201`), changes its value, reasons or
evidence, and lifts it (`DELETE`, with the version); all of it under `CATALOGUE_CORRECT`
(REQ-SEC-095). A change and a lift echo the version (`409` when stale) and reach only a live
curator's correction: an scmdb correction is written by its sync alone (#3108). A path or a value
that does not fit the kind's record, a reason that is blank or longer than one line, and a link
that is not `http(s)` are refused with `400`. Every write takes the `SyncCoordinator` lock without
waiting and is refused with `409` while an import or a sync runs.

Each write is one `CATALOGUE` audit event about the correction: `CATALOGUE_CORRECTION_CREATED`,
`CATALOGUE_CORRECTION_CHANGED` (with the changed fields) and `CATALOGUE_CORRECTION_LIFTED`. The
details carry the kind, path, index, source, the lengths of the reasons and whether a link is set,
never the reasons or the link.

**Acceptance**

- [x] A curator creates, changes and lifts a correction; a change of the reason keeps the earlier
  one in the history; a stale version is `409`.
- [x] Each write writes one audit event whose details hold no reason or link.
- [x] An invalid path, value, reason or link is `400`; a member without `CATALOGUE_CORRECT` is
  `403`.
- [x] The list narrows to the source, kind, record and path given.

**Enforced by:** `AdminP4kCorrectionControllerMvcTest`, `AuthorizationMatrixTest` · **Code:**
`AdminP4kCorrectionController`, `P4kCorrectionService` · **ADR:**
[ADR-0454](../adr/0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md),
[ADR-0453](../adr/0453-catalogue-upkeep-is-a-permission-the-catalogue-curator-role-carries.md) ·
**Issues:** #3092

### REQ-P4K-094 — a run opens a correction's case on its condition and settles it

An APPLY opens a review case (REQ-P4K-016) about a correction, of the corrected record's kind and
naming the correction, when the export carries the corrected value (`CORRECTION_SOURCE_FIXED`; the
correction changes nothing), when the raw value differs from the one the correction stands against
(`CORRECTION_RAW_CHANGED`; the correction still applies) or when the run did not apply it: the path
reaches nothing in the record, or no value the run can store for sure (`CORRECTION_TARGET_MISSING`,
REQ-P4K-092). The page says that the correction was not applied in this import and not that it is
wrong, because it may apply again with the next catalogue. One case stands per correction, reason and
raw value, so a raw value that moves again opens a case anew. A correction whose record the export does not list
rests: it opens no case and its cases stay as they are. The run records the raw value it saw on
every correction it reaches and itself on every correction it applied.

The run settles the correction cases like the item cases: an open case it no longer raises closes
as `RESOLVED`, a `RESOLVED` case it raises again reopens, a case a curator decided stays decided;
the case of a lifted correction closes at the next APPLY. V502 adds the reasons and `LIFT` to
`p4k_review_case` and `CORRECTED` to `p4k_import_change`.

**Acceptance**

- [x] Each of the three cases opens on its condition.
- [x] A resting correction opens no case.
- [x] A case the next run no longer raises closes as resolved and reopens when a run raises it
  again; the case of a lifted correction closes.

**Enforced by:** `P4kCorrectionImportTest` · **Code:** `P4kCorrectionOverlay`,
`P4kCorrectionRunSettlement`, `P4kRunResolvedCases` (V502) · **ADR:**
[ADR-0454](../adr/0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md) · **Issues:** #3092

### REQ-P4K-095 — a correction's case is kept or lifts its correction

A curator resolves a correction's case as **keep** or **lift**. Keep leaves the correction live;
for a changed raw value it takes the raw value the last run saw as the one the correction stands
against. Lift lifts the correction, as the API's lift does, and is the audit event
`CATALOGUE_P4K_REVIEW_LIFTED` (with `correctionId`) beside `CATALOGUE_CORRECTION_LIFTED`. A
correction's case is never hidden or assigned, and no other case is lifted (`400`); of the scmdb
cases only `SCMDB_CURATOR_DIFFERS` names a curator's correction and takes lift (REQ-P4K-098). The
review page offers lift on a correction's case that takes it and labels the reasons and the
`CORRECTED` change.

**Acceptance**

- [x] Lift lifts the correction and writes both events; hide is refused.
- [x] Keep of a changed raw value makes it the one the correction stands against.
- [x] Lift on another case is refused.

**Enforced by:** `AdminP4kCorrectionControllerMvcTest`, `AdminP4kImportPageControllerMvcTest`,
`frontend/scripts/catalogue-admin.test.mjs` · **Code:** `P4kReviewService`, `P4kCorrectionService`,
`p4k-review.js` · **ADR:**
[ADR-0454](../adr/0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md) · **Issues:** #3092

### REQ-P4K-096 — scmdb's correction list is a source of corrections

scmdb publishes known errors in CIG's game data per build in the public repository
`KrovaxCode/SCMDB_DATA`; the owner holds scmdb's consent to import, apply and pass them on. The
backend reads `data/latest.json` and the list `data/cig_data_issues-<version>.json` from
`raw.githubusercontent.com` only (`ScmdbDataClient`): fixed host, repository and path, no
redirect, at most 4 MiB per file, the product User-Agent. It takes the LIVE channel only, and
only when the index names that file for that version; a version is
`<major>.<minor>[.<patch>[.<n>]]-<channel>.<change number>`. A list's sections are
`blueprintRecords`, `blueprintPools`, `entities` and `contracts`, at most 5000 entries each; a
key starting with `_` is prose and no entry. A transport, status, size or decode failure is
`basetool_external_fetch_errors_total{source="scmdb",reason="fetch"}` and the read's outcome
`FAILED`.

**Acceptance**

- [x] The index and the list are read from the fixed address with the User-Agent; an index that
  names another file, another channel or a malformed version yields no list.
- [x] A failed or oversized read counts one fetch error; a list that is not an object of objects,
  or a section past its limit, does not decode.

**Enforced by:** `ScmdbDataClientTest`, `ScmdbVersionTest`, `ScmdbIssuesTest` · **Code:**
`ScmdbDataClient`, `ScmdbVersion`, `ScmdbIssues`, `ExternalUserAgent` · **ADR:**
[ADR-0456](../adr/0456-scmdb-corrections-are-read-per-build-and-followed-at-apply.md) · **Issues:**
#3108, #3106

### REQ-P4K-097 — the list is read for the imported build and the last one stays in force

Before every APPLY the job reads scmdb's list for the build it imports, matched by the P4 change
number of the catalogue's `source.build`, inside the APPLY's lock and outside its transaction
(`ScmdbSync`, `ScheduledJob` `scmdb_sync`); `krt.scmdb.read-before-apply` switches that read off.
A curator reads it again for the last applied build (`POST
/api/v1/catalog/admin/import/p4k/scmdb/read`, `CATALOGUE_CORRECT`, `400` without an applied run,
`409` while an import or a sync runs). A read never fails the APPLY.

The state (`p4k_scmdb_state`, one row for LIVE) keeps the list in force whole with its version,
change number, read time and entries per section, and the last read: the build it looked for,
when, its outcome (`READ`, `UNCHANGED`, `NO_FILE_FOR_BUILD`, `FAILED`), the last read that
reached scmdb and decoded, and since when the list in force is not the build's. A list equal to
the one in force is `UNCHANGED`. Without a list for the build, or on a failure, the list in force
stays; no review case opens. Each read is the audit event `CATALOGUE_SCMDB_READ` with its outcome,
the two change numbers and the entries per section. The state is `ScmdbBusinessGauges`
(REQ-OBS-022). `P4kScmdbSetMismatch` fires when the list in force has not been the build's for
more than seven days, and `P4kScmdbReadFailed` when a read broke off before it stored its outcome.

**Acceptance**

- [x] A list for the build replaces the one in force; the same list again is `UNCHANGED`.
- [x] Without a list for the build, or on a failure, the list in force stays and the mismatch
  time is set once and kept; the first read that finds the build's list clears it.
- [x] The curator's read needs `CATALOGUE_CORRECT`; it is `400` without an applied run and `409`
  while the lock is held.

**Enforced by:** `ScmdbSyncTest`, `ScmdbStateTest`, `ScmdbBusinessGaugesTest`,
`AdminP4kScmdbControllerMvcTest`, `P4kImportJobRunnerTest`, `p4k_scmdb_alerts_test.yml` · **Code:** `ScmdbSync`,
`ScmdbState`, `P4kImportJobRunner`, `ScmdbBusinessGauges` (V504) · **ADR:**
[ADR-0456](../adr/0456-scmdb-corrections-are-read-per-build-and-followed-at-apply.md) · **Issues:**
#3108

### REQ-P4K-098 — an APPLY follows the list onto the parsed export

In the APPLY's transaction, before the overlay (REQ-P4K-092), `ScmdbCorrections` maps each entry
of the list in force onto a correction address of the parsed record (`ScmdbMapper`) and brings
the `SCMDB` corrections in line: it makes one where none is live, changes the value or the note of
a live one, and lifts a live one the list no longer names on a record the export lists. An entry
whose value the export already carries makes none. Each write is a `CATALOGUE_CORRECTION_*` event
with `source=SCMDB` (REQ-P4K-093) and no actor. The note becomes the English reason on one line of
at most 2000 characters and replaces the earlier note without a reason history.

| Section | Entry | Address |
| --- | --- | --- |
| `entities` | `attachType` (`cgItemType` alongside it is ignored) | the item's `type` |
| `entities` | `manufacturer` | the item's `manufacturerGuid`: the one brand (REQ-P4K-058) that text names, case ignored. A canonical record names its brand by its code and by its own English name, and the Basetool's manufacturer row holding a record's GUID names that record's brand by its name; a borrowed English name, a paint-logo record and a shop record name none. A sibling stands for its brand's primary, and an item already of the named brand keeps its GUID |
| `blueprintRecords` | `kind: label`, `name` | the English name (`name.en`) of the item the blueprint produces, which names the blueprint (REQ-P4K-027) |
| `blueprintRecords` | `kind: entity`, `entityClass` | the blueprint's `producedItemGuid` |
| `blueprintRecords` | `slot`, `propertyKey`, `modifierAtStart` / `modifierAtEnd` | `atStart` / `atEnd` of the one range of the one modifier whose property class is `GPP_<propertyKey>` under the cost line whose slot is `slot`, case ignored, in any tier |

An entry maps whole or not at all. An entry about an exported record that maps onto nothing opens
a review case `SCMDB_ENTRY_UNMAPPED`, among them a label of a blueprint that produces no item; an
entry whose corrected record the export does not list rests, like a correction (REQ-P4K-094), and
for a label that record is the produced item. `blueprintPools` and `contracts` entries are stored
and counted only.
A curator's correction wins at the same address (REQ-P4K-092), including when a selector
and an index identify the same scalar. Preserve that resolved target when replaying the
record without the displaced scmdb correction. When the two values differ, a case
`SCMDB_CURATOR_DIFFERS` about the curator's correction opens. Both cases settle like the other
correction cases (REQ-P4K-094). V504 adds the three reasons to `p4k_review_case`.

**Acceptance**

- [x] A list for the imported build makes corrections that win on the next APPLY; a changed entry
  changes its correction and a removed one lifts it.
- [x] A curator's correction beats scmdb's; a differing pair opens one case about it.
- [x] An entry that maps onto nothing opens a case; an entry about a record the export does not
  list makes nothing and lifts nothing.
- [x] A manufacturer named by its Basetool row's name or by a borrower's code maps onto that
  record; a borrowed English name maps onto the lender's brand only; an item already of the named
  brand gets no correction.
- [x] A label corrects the English name of the blueprint's produced item; a label whose produced
  item the export does not list rests.

**Enforced by:** `ScmdbMapperTest`, `ScmdbModifierSearchTest`, `ScmdbApplyIntegrationTest` ·
**Code:** `ScmdbCorrections`, `ScmdbMapper`, `ScmdbManufacturers`, `ScmdbModifierSearch`,
`P4kManufacturerFamilies`, `P4kCorrectionOverlay`, `P4kImportService` (V504) · **ADR:**
[ADR-0456](../adr/0456-scmdb-corrections-are-read-per-build-and-followed-at-apply.md) · **Issues:**
#3108

### REQ-P4K-099 — a curator disables one scmdb correction and enables it again

`/api/v1/catalog/admin/import/p4k/scmdb` shows the state of REQ-P4K-097, the live scmdb
corrections and the disabled addresses; a curator (`CATALOGUE_CORRECT`) disables a live scmdb
correction (`POST /disables`, `201`) with its version and a reason of one line and at most 300
characters, and enables a disabled address again (`DELETE /disables/{id}?version=`, `204`). A
disable (`p4k_scmdb_disable`) is keyed by the correction's address, keeps the value scmdb named,
lifts the correction at once (`CATALOGUE_CORRECTION_LIFTED`) and keeps every later APPLY from
making a correction there; when scmdb later names another value there, a case
`SCMDB_DISABLED_CHANGED` opens. Enabling deletes the disable, and the next APPLY makes the
correction again. The events are `CATALOGUE_SCMDB_DISABLED` and `CATALOGUE_SCMDB_ENABLED` with the
address and the reason's length, never the reason. A curator's correction, a lifted correction, a
second disable of an address and a blank or multi-line reason are refused (`400` / `409`); a stale
version is `409`; both writes take the `SyncCoordinator` lock without waiting (`409` while an
import or a sync runs).

The reason is a curator's free text: the Personensuche searches it and an erasure reviews it by
hand; the disable records no actor. A case `SCMDB_ENTRY_UNMAPPED` or `SCMDB_DISABLED_CHANGED` is
resolved as keep only; a case `SCMDB_CURATOR_DIFFERS` as keep or lift, which lifts the curator's
correction (REQ-P4K-095). The P4K corrections page (REQ-P4K-108) shows the state, reads the list
again, and disables and enables in place; a read, a disable, an enable and an APPLY announce the
sections `scmdb` and `corrections` of the room `catalogue-admin` after the commit (REQ-FE-015), so
a peer's page follows without a reload.

**Acceptance**

- [x] A disabled address stays without a correction across APPLYs and builds until it is enabled;
  a changed scmdb value there opens a case.
- [x] Disable and enable write their events without the reason; a stale version is `409`.
- [x] A member without `CATALOGUE_CORRECT` gets `403` on every route.

**Enforced by:** `AdminP4kScmdbControllerMvcTest`, `ScmdbApplyIntegrationTest`,
`AuthorizationMatrixTest`, `CatalogueAdminLiveSyncTest`, `AdminP4kScmdbRelayControllerMvcTest`,
`frontend/scripts/catalogue-admin.test.mjs` · **Code:**
`AdminP4kScmdbController`, `ScmdbService`, `ScmdbDisable`, `p4k-scmdb.js` (V504) · **ADR:**
[ADR-0456](../adr/0456-scmdb-corrections-are-read-per-build-and-followed-at-apply.md) · **Issues:**
#3108

### REQ-P4K-108 — curators manage corrections and members see applied values

`/admin/p4k-corrections` (`CATALOGUE_CORRECT`, palette and the tabs of the P4K import page) lists
the live corrections, or the lifted ones, 25 per page, narrowed by source, kind, record GUID and
path, with the record, the field, the corrected and the raw value, the source, the reasons and
whether a run applied it yet. A curator creates a correction, changes the value, reasons or link of
a live curator's correction and lifts it after an inline confirmation; an scmdb correction is
read-only there and offers to override it with a curator's correction of the same address. The
form says that the reasons are shown to members and the corrected and raw values publicly. The
page holds the scmdb panel of REQ-P4K-099.

The import page links to it: a correction's review case opens its correction, a `CORRECTED` change
the record's corrections, and any other change of a correctable record a new correction of that
record. Each write updates the list in place and announces the section `corrections` of the room
`catalogue-admin` after the commit (REQ-FE-015); a peer's page reloads its list, and a stale
version shows the problem and the row's current state.

Item and material details, ship data, the blueprint overview and personal blueprints mark applied
corrections with an expandable chip. Its tooltip and details identify the field, list index where
applicable, raw value from the latest applying run, source and reason in the display language.
Use the other language for a missing translation and identify an absent reason explicitly. The
source is the catalogue curator or scmdb. The member sees neither the author nor an evidence URL.

A marker belongs to the last run that saw the record. Resolve named selectors and list indices
against the record at each applied step. If a later step replaces or removes the same field or
an enclosing entry, keep both steps in the import report and suppress the superseded marker
until another APPLY makes it effective. Removing a sibling leaves the marker in place.
On upgrade, use the order of the retained `CORRECTED` report entries to identify earlier
changes that a later step may have overwritten. Where a named selector or a shortened value
makes the match ambiguous, defer the affected marker until the next APPLY. This includes
a selector redirected to a different raw entry by a preceding removal, rename or replacement. The upgrade
cannot reconstruct steps outside the retained reports.
The raw value must be a JSON scalar,
including JSON null. Apply the source precedence and active-value checks of
[REQ-CATX-015](catalogue-exchange.md). A corrected display name may be marked on a member page.
Its raw name stays inside the Basetool. Other game texts stay unmarked.
On the inventory item page a catalogue refresh replaces the heading, manufacturer and
browser title together with the markers. The page has a single heading after each swap.
The overview groups the recipes by variant family (REQ-INV-012). Each corrected variant names
its own recipe. The personal view matches the exact product of the selected entry.
The shared family index keeps the original output spellings for products without a GUID.
A name lookup reads only corrections for those spellings on the requested page.
A failed lookup shows one warning for the
affected section. The ordinary page permissions apply. Reads are batched by up to 100 local ids
or product keys and disclose no ownership. They change no state.
A product key contains 1–255 Unicode code points after the name is trimmed and NFC-normalized
(REQ-API-024). A magazine family carries the additional literal prefix ` mag:`, including the
leading space. The lookup and the response preserve that prefix. An ordinary name starting with
`mag:` counts those four characters toward the limit.
The personal blueprint editor reads a single owned row by its stable id, resolves its current
product key and returns 404 for a foreign or missing row.

**Acceptance**

- [x] A curator creates, changes and lifts a correction without a reload; a peer's list follows.
- [x] A link from a review case or a change opens the page on that correction or record.
- [x] A member without `CATALOGUE_CORRECT` gets `403` on the page and every relay.
- [x] Applied corrections appear on the corresponding member records and recipe variants.
- [x] A catalogue update refreshes the markers in place. Pending, superseded and lifted
  corrections do not label a record.

**Enforced by:** `AdminP4kCorrectionsPageControllerMvcTest`, `AdminP4kImportPageControllerMvcTest`,
`CatalogueAdminLiveSyncTest`, `LiveSyncSectionMapParityTest`, `P4kCorrectionsE2eTest`,
`CatalogueCorrectionMarkerControllerMvcTest`, `CatalogueCorrectionBackendClientTest`,
`V804CorrectionReplacementsMigrationTest`, `P4kCorrectionOverlayTest`,
`P4kItemPortImportTest`, `P4kResourceTypeImportTest`,
`BlueprintOverviewPageControllerMvcTest`, `PersonalInventoryBlueprintsPageControllerMvcTest`,
`CatalogueEnrichmentE2eTest` · **Code:**
`AdminP4kCorrectionsPageController`, `AdminP4kCorrectionRelayController`,
`P4kCorrectionBackendClient`, `p4k-corrections.js`,
`p4k-corrections-link.js`, `CatalogueAdminLiveSync`, `CatalogueCorrectionMarkerService`,
`CatalogueCorrectionMarkers`, `correction-markers.html` · **ADR:**
[ADR-0454](../adr/0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md) · **Issues:** #3093, #2899

### REQ-P4K-100 — a fuel tank's capacity is stored per item and shown on its page

The reduced catalogue of p4kx 0.5.3 lists the resource containers of every fuel tank in
`configurations.resourceContainers` (selection `fuelTankOwners`). The import reads each row's
`capacity` into SCU (`standardCargoUnit` as it is, `centiCargoUnit` divided by 100,
`microCargoUnit` by 1,000,000), adds the containers of one owner and stores the sum in
`game_item_fuel_capacity` (`V509`): one row per item, the capacity above 0, with the strictest
origin of its capacity cells (REQ-P4K-085). A container whose capacity is no positive amount of a
known unit leaves the item's capacity unreadable, which every run, a preview too, reports as an
`UNKNOWN_VALUE` row of the item (field `resourceContainers.capacity`, REQ-P4K-003).

An APPLY writes only while the catalogue lists every fuel tank's containers (completeness key
`fuelTanks`, the dataset with the selection `all` or `fuelTankOwners`); an older catalogue states
no key and writes nothing. It then stores each listed item's changed capacity, removes the row of a
listed item without containers, keeps the row of one whose capacity is unreadable, and a complete
item kind also removes the rows of items it no longer lists. A partial catalogue and a preview keep
the stored rows. An item merge moves the row onto a survivor that has none. The capacities give the
ships their fuel sums (REQ-P4K-031). The Lager's item page shows a stored capacity as the tank
capacity (`GET /api/v1/game-items/{id}/catalogue`, `fuelCapacityScu`).

**Acceptance**

- [x] Capacities in SCU, hundredths and millionths of an SCU are read in SCU; the containers of one
  tank add up with the strictest origin.
- [x] A container without a positive amount of a known unit leaves the tank's capacity unreadable.
- [x] An APPLY stores a tank's capacity, a second one updates it and removes the row of an item
  without containers; an unreadable capacity is reported and keeps the stored one.
- [x] A complete item kind removes the row of an item it no longer lists; a partial catalogue, a
  catalogue without the dataset and a preview write nothing.
- [x] An item merge moves the row onto a survivor without one and keeps a survivor's own.
- [x] The item page shows the tank capacity; another item shows none.

**Enforced by:** `P4kReducedFuelTanksTest`, `P4kFuelCapacityImportTest`,
`P4kEnumCheckConstraintTest`, `ItemReconciliationIntegrationTest`,
`InventoryPageControllerMvcTest` · **Code:** `P4kReducedFuelTanks`, `P4kFuelCapacityReconciler`,
`P4kItemRowReconciler`, `GameItemFuelCapacity`, `CatalogueItemReassignmentRepository`,
`ItemCatalogueDetailsService`, V509
· **ADR:** [ADR-0341](../adr/0341-the-p4k-catalogue-leads-a-ship-types-base-data-and-ship-types-match-by-class-name-before-name.md)
Amendment 2

### REQ-P4K-101 — an item's own default loadout is stored per item and shown on its page

The `loadouts` kind also lists the default loadout of items (`entityKind = item`). The import stores
each listed item's tree in `game_item_loadout_port` (`V510`) with the columns of
`ship_type_loadout_port` (REQ-P4K-040; mount flags and visibility included), the item as `owner_item_id`, and the port's display name
in `display_name_en` and `display_name_de`: the catalogue names it by localisation key
(`displayNameKey`), which the import resolves through the text tables, case-insensitively. The names
are game texts (REQ-P4K-033); a resolved name's origin joins the port's (REQ-P4K-085), and a key
without a text stores no name. An item the import cannot match stores no tree, and a repeated item
keeps its first tree.

An APPLY rewrites an item's tree only when it changed: `game_item_loadout_digest` keeps the digest
of REQ-P4K-040, which covers the display names, so a changed text rewrites the tree.
An APPLY removes the trees and digests of items it no longer lists only while the catalogue lists
every loadout (completeness key `itemLoadouts`, the `loadouts` dataset with selection `all`) and the
mass guard allows it (REQ-P4K-012); a tree it keeps unconfirmed loses its attestation
(REQ-P4K-085). The
selection `shipAndVehicleRoots` leaves the item trees as they are, and a run that lists no item
loadout removes nothing. An item loadout with `issues` or unresolved ports is one `LOADOUT_ISSUES`
report row of the item, and the run summary counts the item trees and their ports beside the ship
trees. A preview writes nothing. An item merge repoints the ports that hold the retired item and
drops the digests of their trees, and moves the retired item's own tree and digest onto a survivor
without a tree of its own.

The Lager's item page (`GET /api/v1/game-items/{id}/catalogue`, `loadoutPorts`) shows the stored
ports in game order with their display name, else their name, their sizes, their item types, the
`uneditable` flag as fixed equipment and the item they hold from the factory: a catalogue item by
name with a link to its page, an occupant the catalogue cannot name by its GUID, no occupant as
empty. A port flagged `invisible` or taking no item type is left out with its nested ports. Where
the item has stored ports, the page shows them in place of the SC Wiki's ports; without them it
shows the Wiki's as before. The catalogue exchange's `items` domain delivers the ports without
their display names (REQ-CATX-013).

**Acceptance**

- [x] An item's tree is stored with nested ports, occupants and the display names of their keys;
  an encrypted text makes its port encrypted.
- [x] An unchanged APPLY keeps the tree; a changed display text rewrites it.
- [x] The selection `shipAndVehicleRoots` keeps the trees of unlisted items; the selection `all`
  removes them, and a run without item loadouts removes nothing.
- [x] An item loadout with issues is reported under its item; a preview stores nothing.
- [x] An item merge repoints the occupant and drops the digest, moves the retired item's tree onto
  a survivor without one and keeps a survivor's own.
- [x] The item page shows the fittable ports with their occupants in place of the Wiki's ports.

**Enforced by:** `P4kItemLoadoutImportTest`, `ItemLoadoutPortTreeTest`, `LoadoutTreeDigestTest`,
`P4kGameTextsTest`, `P4kReducedCatalogueReaderTest`, `P4kEnumCheckConstraintTest`,
`ItemReconciliationIntegrationTest`, `InventoryPageControllerMvcTest` · **Code:**
`LoadoutTrees`, `ItemLoadoutTrees`, `GameItemLoadoutPort`, `P4kGameTexts`, `ItemLoadoutPortTree`,
`ItemCatalogueDetailsService`, V510 · **ADR:**
[ADR-0457](../adr/0457-an-items-own-default-loadout-is-stored-as-a-port-tree-beside-the-ships.md)

### REQ-P4K-102 — an item's tags and a port's tags are stored as the catalogue spells them

Besides its types and sizes (REQ-P4K-040), a port takes an item by tags: the tags an item's
attachment carries (`definitions.items[]`, component `attachment`, `tags`) hold the port's
`requiredTags`, and the port's `portTags` hold the tags the attachment requires (`requiredTags`).
The import stores both sides as the catalogue spells them, a leading `$` included:

- An item's tags go to `game_item_tags` (`V511`): one row per item whose attachment states both tag
  texts, each text split at its whitespace into a list without repeats in catalogue order, a blank
  text an empty list, with the stricter origin of the two texts (REQ-P4K-085). An attachment that
  leaves either text without a value stores no row.
- A port's `portTags` go to `port_tags` of `ship_type_loadout_port` and `game_item_loadout_port`
  beside `required_tags`. The tree digest of REQ-P4K-040 covers them, so the first APPLY after
  `V511` rewrites every tree it lists.
- A vehicle's own tags, the root attributes of its implementation that p4kx 0.5.3 publishes on
  each ship (`ships[].itemPortTags`, `ships[].requiredItemTags`, p4kx#1222), go to
  `item_port_tags` and `required_item_tags` of `ship_type` (`V512`): the tags the vehicle gives its
  own ports and those it requires of the items on them, each a list without repeats in catalogue
  order. An attribute the vehicle leaves out (state `absent`) is an empty list; a cell the
  catalogue cannot read and a catalogue without the field state nothing. They are led ship facts
  of REQ-P4K-031: a stated list replaces a different stored one, and nothing never clears it.

An APPLY replaces the row of each listed item whose tags or their origin changed and keeps the row
of a listed item whose attachment states no tags; a complete item kind also removes the rows of
items it no longer lists. A partial item kind and a preview keep the stored rows. An item merge
moves the row onto a survivor that has none. The tags are no game text (REQ-P4K-033); the catalogue
exchange's `items` domain serves them (REQ-CATX-013). The catalogue leaves open whether a vehicle's tags reach the ports of
items mounted on it; REQ-P4K-103 judges them accordingly.

**Acceptance**

- [x] The tag texts are read as lists split at whitespace without repeats; a blank text is an
  empty list, an encrypted text makes the tags encrypted, and a text without a value states none.
- [x] An APPLY stores an item's tags with their origin; a second one replaces changed tags, and an
  attachment that states none keeps the stored ones.
- [x] A complete item kind removes the row of an item it no longer lists; a partial one keeps it,
  and a preview writes nothing.
- [x] An item merge moves the row onto a survivor without one and keeps a survivor's own.
- [x] A port's tags are stored beside its required tags, and the tree digest covers them.
- [x] A vehicle's tags are read as lists without repeats or blanks; an omitted attribute is an
  empty list, an unreadable cell or a missing field states nothing.
- [x] An APPLY stores a vehicle's tags with their origin; an unreadable cell or a catalogue without
  the field keeps the stored ones and withdraws their origin.

**Enforced by:** `P4kReducedCatalogueReaderTest`, `P4kItemTagImportTest`, `P4kLoadoutImportTest`,
`LoadoutTreeDigestTest`, `P4kEnumCheckConstraintTest`, `ItemReconciliationIntegrationTest`,
`P4kReducedVehicleTagsTest`, `P4kVehicleTagImportTest` · **Code:** `P4kReducedItems`,
`P4kReducedLoadouts`, `P4kReducedShips#vehicleTags`, `P4kItemTagReconciler`,
`P4kItemRowReconciler`, `GameItemTags`, `LoadoutPortColumns`, `LoadoutTreeDigest`,
`CatalogueItemReassignmentRepository#itemTags`, `P4kShipBaseData`, V511, V512 · **Issues:** #2822

### REQ-P4K-103 — a fit rule judges which catalogue item a ship's loadout port takes

A port of a ship type's default loadout (REQ-P4K-040) takes an item by type, size and tags
(REQ-P4K-102). The backend judges one item against one port by these rules, from the stored port
and the item's stored type, subtype, size and tags. Each rule that fails adds a reason, and the worst
reason decides the verdict (`FITS`, `UNVERIFIED`, `DOES_NOT_FIT`):

- **Factory occupant:** the item the port holds from the factory always fits, whatever the other
  rules say; the game files hold default occupants that break their port's stated size or type.
- **Fixed port:** takes no other item (`FIXED_PORT`, does not fit). A port is fixed when its
  `mountFlags.editability` is `uneditable` or `conflicting`; without `mountFlags` the raw `uneditable`
  flag decides, ignoring case.
- **Hidden port:** takes no other item (`HIDDEN_PORT`, does not fit), except an unfixed one that is
  shown nevertheless. A port is hidden when its `visibility` is `invisible`; without `visibility` the
  raw `invisible` flag decides, ignoring case. **Six hidden types are shown** while they are not fixed,
  with the visible ports below them: a port that takes a shield, a cooler, a power plant, a radar, a
  quantum drive or a flight controller (`FlightController`, the flight blade). Every other hidden port
  stays out. Whether a player can refit such a port in the game is undecided; p4kx states that the
  files do not settle it.
- **Repeated names:** a path that several ports share takes no other item than each port's factory
  occupant (`PATH_SHARED`, does not fit).
- **Type:** the item's type must equal an entry of the port's types, ignoring case: an entry
  `Type` takes every subtype, an entry `Type.SubType` that subtype; a subtype that is absent, blank
  or `UNDEFINED` on either side matches any. A port without types takes no other item
  (`TYPE_MISMATCH`, does not fit); an item without a type cannot be checked (`TYPE_UNKNOWN`,
  unverified).
- **Size:** the item's size must lie within the port's bounds; an absent bound is open. A size
  outside does not fit (`SIZE_OUT_OF_RANGE`); an item without a size against a bounded port cannot
  be checked (`SIZE_UNKNOWN`, unverified).
- **Tags**, compared ignoring case and a leading `$`: the item must carry every tag the port
  requires (`MISSING_REQUIRED_TAG`, does not fit), and the port must offer every tag the item
  requires. The vehicle's own tags (REQ-P4K-102) count by where the port sits:
  - At a vehicle's own port, a top-level port of its tree, the vehicle's tags add to the port's:
    the item must also carry every tag the vehicle requires (`MISSING_REQUIRED_TAG`), and a tag the
    item requires that neither the port nor the vehicle offers does not fit (`PORT_LACKS_TAG`).
  - At a port of a mounted item, whether the vehicle's tags reach it is undecided: an item that
    lacks a tag the vehicle requires is unverified (`LACKS_VEHICLE_TAG`), and so is an item that
    requires a tag the port does not show (`PORT_TAGS_INCOMPLETE`).
  - A ship type whose vehicle tags the catalogue has not stated leaves every fit unverified
    (`VEHICLE_TAGS_UNKNOWN`), and a tag the item requires that the port does not show is
    `PORT_TAGS_INCOMPLETE` at every port.

  An item without a stored tag row cannot be checked against either side (`ITEM_TAGS_UNKNOWN`,
  unverified).

Two member reads (`ADMIN`, `LOGISTICIAN`, `KRT_MEMBER`) serve the hangar loadouts (#2820):

- `GET /api/v1/ship-types/{id}/loadout` returns the vehicle's tags (`itemPortTags`,
  `requiredItemTags`, `null` while the catalogue has not stated them) and the ship type's shown
  ports in game order (a hidden port that is not shown, or one taking no item type, is left out with
  its nested ports; the item page, REQ-P4K-101, leaves out every hidden one), each with its `path`,
  name, display names (`displayName`, `displayNameDe`), sizes, types, fixed flag, whether another port
  shares its path (`pathShared`), `portTags`, `requiredTags`, factory occupant and nested ports. A
  port's `path` is the port names from the ship down, joined with `/`; it names the port in the second
  read and in a stored loadout.
- `GET /api/v1/ship-types/{id}/loadout/fitting-items?path=…&mountedItemId=…` finds the port by path,
  ignoring case and including hidden ports, and judges every catalogue item a new reference may take
  whose type the port names, plus the port's factory occupant. `mountedItemId` names the item mounted
  at the port above: a part that is not that port's factory occupant is read by its own port tree
  (REQ-P4K-101), whose top-level ports are ports of a mounted item, never the vehicle's own. The path
  must start at a top-level port of the ship. It lists the items that fit and those the rule cannot
  verify, each with its verdict and reasons, the factory occupant first, then by verdict and name;
  items that do not fit are left out. The list is paged (REQ-API-005).

An unknown ship type or path is `404`. A ship type without a stored tree returns no ports.

Other modules, the hangar loadouts first ([`hangar-loadouts.md`](hangar-loadouts.md)), call the rule
through `catalogue.api.LoadoutCatalogueReader`: it reads the port trees of some ship types and items
and the facts of their parts with a fixed number of queries, and judges on that snapshot.

**Acceptance**

- [x] The factory occupant fits; a fixed port takes no other item.
- [x] The type rule matches an entry ignoring case, treats a missing or `UNDEFINED` subtype as
  any, refuses every item at a port without types and cannot check an item without a type.
- [x] The size rule keeps an item within the bounds, treats an absent bound as open and cannot
  check an item without a size against a bounded port.
- [x] A missing required tag does not fit; an item without tags leaves the fit unverified; tags
  compare ignoring case and a leading `$`.
- [x] At a vehicle's own port the vehicle's tags add to the port's, and a tag the item requires
  that neither offers does not fit; at a port of a mounted item the vehicle's tags only leave the
  fit unverified; unknown vehicle tags leave every fit unverified.
- [x] The worst reason decides the verdict, and every reason is listed.
- [x] The loadout read shows the shown ports with their paths, constraints and occupants; the
  fitting-items read lists the occupant first, then the items that fit, then the unverified ones,
  paged, and leaves out the items that do not fit and those a new reference may not take.
- [x] An unknown ship type or path is `404`; a signed-in user without a member role is refused.
- [x] A hidden, unfixed port of the six types is shown and takes a fitting item; another hidden port and a
  fixed one of the six types do not.
- [x] The fitting items of a slot below a swapped part follow that part's ports, and the vehicle's tags
  only leave them unverified.
- [x] A path two ports share is reported and lists only their factory occupants.

**Enforced by:** `LoadoutFitRuleTest`, `LoadoutPortForestTest`, `LoadoutCatalogueReaderTest`,
`ShipLoadoutControllerMvcTest`, `ListPagesTest`, `AuthorizationMatrixTest` · **Code:**
`LoadoutFitRule`, `LoadoutPortForest`, `LoadoutPort`, `LoadoutCatalogueReader`, `ShipLoadoutService`,
`LoadoutItemRepository`, `ShipLoadoutController`, `LoadoutFitReason`, `LoadoutFitVerdict` · **ADR:**
[ADR-0458](../adr/0458-a-loadout-fit-rule-judges-conservatively-and-trusts-the-factory-occupant.md)
· **Issues:** #2822, #2820

### REQ-P4K-104 — a ship type's container sizes derive from its freight grids and the cargo items

The import derives the container sizes a ship type's freight grids take and stores them ascending in
`ship_type.cargo_container_scu` (`V514`), a fact the P4K leads (REQ-P4K-031). It reads three parts
of the reduced catalogue of p4kx 0.5.3 (p4kx#1223): the cargo grids of `configurations.facilities`
(kind `cargoGrid`: `interiorDimensions`, `minPermittedItemSize` and `maxPermittedItemSize` in
metres, `miningOnly`), the grids each ship mounts with their purpose
(`projections.shipBaseFacts[].cargo.mounts`, joined to `placements.facilityInstances` by ship record,
loadout record and port ordinals, and from there by owner GUID and component ordinal), and the occupancy a cargo item's attachment states in
`definitions.items` (`inventoryOccupancyVolume` in SCU, hundredths or millionths of an SCU, and
`inventoryOccupancyDimensions` in metres).

- **Containers.** A container size is an occupancy volume that is a whole number of SCU; a
  hand-carried box, an eighth-SCU box and the placeholder volume of a prop state other volumes and
  are no container. A size takes the dimensions most items of that volume state; on a tie, the
  box whose extents, compared from the smallest, are shorter. A few items state a container's
  volume with another shape's dimensions, and they do not decide the size's shape.
- **Fit.** A grid takes a container whose dimensions, each sorted by length, are no longer than the
  grid's interior and its largest permitted item size and no shorter than its smallest permitted
  item size, with 1 mm of slack: a container lies in a grid in any orientation. A grid without a
  smallest permitted size has no lower limit. A grid marked mining-only takes no container, nor
  does any other facility.
- **Ship.** A ship's sizes are those any of its mounted grids of purpose `freight` takes; a
  workbench's or a mining grid counts for nothing. A ship without a freight grid has none (an empty
  list). The sizes do not depend on the totals of REQ-P4K-031 being complete.
- **Unknown.** The import states no sizes, so the stored ones stay (REQ-P4K-031), while the
  catalogue lists one of the three datasets with a restricted selection or states no container, for a
  ship with an unresolved loadout and an incomplete freight total, for a grid of a missing purpose or
  without a place, for a freight grid whose port leads to no placement, to several grids or to a
  facility the catalogue does not list, and for a mount or a grid that lacks a field. None of these
  is reported. An export without purposes therefore states none.
- **Unreadable.** The stored sizes stay and the report names the ship (REQ-P4K-003): with
  `cargo_container_scu` when the kind or owner of what a freight grid's port holds, its list of
  configurations, or the kind, mining flag, interior or a limit of that grid has the wrong form, also
  when the place of any facility of the ship in `placements.facilityInstances` has, since it may sit
  at the grid's port, and with `cargo.mounts` when the place or purpose of one of the ship's grids
  has. A placement whose ship number cannot be read names no ship: every ship keeps its sizes, and
  the file gets one row with the dataset and `shipRecordIndex`. The occupancy of a
  cargo item in the wrong form leaves open what a container is: it keeps the sizes of every ship.
  The unit `base` states no amount and is no wrong form.
- **Record number.** A ship is named by its GUID; its record number (`shipRecordIndex`) only joins it
  to its grids. A number that cannot be read or that several ships state keeps the stored sizes of
  these ships and is reported with its dataset; the ship list stays complete and is swept
  (REQ-P4K-011).
- **Origin.** The sizes take the strictest origin of the mounts, grids and container shapes they
  rest on (REQ-P4K-085); a shape several items state takes the most open of their origins.
- **Read.** The ship catalogue projection carries the sizes (`ShipCatalogueFacts.cargoContainerScu`,
  REQ-DATA-037). The hangar shows them beside the fuel as one chip from the smallest to the largest
  size ("Containers: 1–32 SCU"), or the one size ("Container: 32 SCU"); no chip for a ship without
  sizes or with unknown ones. The stored list keeps every size.

**Acceptance**

- [x] A grid takes the containers that fit it in any orientation and its interior; the sizes of a
  ship's grids join ascending and distinct, with their origin.
- [x] A smallest permitted size leaves out smaller containers; a mining-only grid and another
  facility take none; a ship without a freight grid stores an empty list.
- [x] A complete freight total gives the sizes also while another part of the loadout is unresolved.
- [x] A workbench's grid adds no size, also while the ship's totals are incomplete; a freight grid
  without a placement or with two, an unreadable purpose and an export without purposes keep the
  stored sizes.
- [x] An occupancy of no whole number of SCU is no container; each size takes the shape most items
  of its volume state, and a tie the shorter box.
- [x] An absent mining flag, a limit the row lacks, a mount of an unlisted facility, a partial dataset
  and a catalogue without containers state no sizes and keep the stored ones, unreported.
- [x] A mining flag, a limit, an interior, a mount or an occupancy in the wrong form keeps the stored
  sizes and is reported.
- [x] An encrypted grid cell or container shape marks the sizes encrypted; a volume in hundredths
  of an SCU is converted.
- [x] The hangar shows the range, a single size, and no chip without sizes.

**Enforced by:** `P4kReducedCargoGridsTest`, `P4kCargoBoxTest`, `P4kReducedCargoShapesTest`,
`P4kCargoContainerImportTest`, `HangarPageControllerMvcTest` · **Code:** `P4kReducedCargoGrids`,
`P4kCargoBox`, `P4kCargoShape`, `P4kCargoContainers`, `P4kReducedItems`, `P4kReducedCargoUnits`,
`P4kShipBaseData`, `ShipCatalogueFacts`, `hangar/fragments/ship-meta.html`, V514 · **ADR:**
[ADR-0459](../adr/0459-a-ships-container-sizes-are-derived-from-its-cargo-grids-in-any-orientation.md)
· **Issues:** #2822
### REQ-P4K-105 — a mining laser's own values are stored per item and shown in its recipe

The reduced catalogue of p4kx 0.5.3 lists the mining laser component of every ship and personal
mining laser in `configurations.miningLasers` (selection `miningLaserItems`, p4kx#1224), joined to
its item by `ownerGuid`. The import reads the laser's `throttleMinimum`, the share of its full power
it can be throttled down to, and its modifiers: from `miningLaserModifiers` the `laserInstability`,
`optimalChargeWindowSizeModifier`, `optimalChargeWindowRateModifier`, `resistanceModifier`,
`shatterdamageModifier`, `clusterFactorModifier` and `catastrophicChargeWindowRateModifier`, and
from `filterParams` the ore filter's `filterModifier`. The laser's power and ranges are its beams'
damage per second and damage ranges (REQ-P4K-030).

- **Values.** A modifier counts as a `FloatModifierMultiplicative`, whose value is a change in
  percent. A modifier or group that is absent or holds `null` states no value; a present zero is a
  value. A throttle minimum outside 0 to 1, a modifier of another kind, a value that is no finite
  number, a field the row or a group lacks and a cell in another state (`unreadable`,
  `unsupported`, `invalid`) cannot be read.
- **Components.** An item with several mining laser components takes the one with the lowest
  `componentOrdinal`.
- **Storage.** The values go into `game_item_mining_laser` (`V516`), one row per item that states at
  least one value, with the strictest origin of the cells read (REQ-P4K-085).
- **Unreadable.** Every run, a preview too, reports each value it cannot read as an
  `UNKNOWN_VALUE` row of the item (field `miningLasers.<path>`, such as
  `miningLasers.miningLaserModifiers.resistanceModifier`, REQ-P4K-003).
- **Writes.** An APPLY writes only while the catalogue lists every item's mining laser (completeness
  key `miningLasers`, the dataset with the selection `all` or `miningLaserItems`); an older
  catalogue states no key and writes nothing. It then stores each listed laser's changed values,
  removes the row of a listed item without a laser that states a value, keeps the row of one with a
  value it cannot read, and a complete item kind also removes the rows of items it no longer lists.
  A partial catalogue and a preview keep the stored rows. An item merge moves the row onto a
  survivor that has none.
- **Read.** The recipe response carries a crafted mining laser's values as `miningLaser`, the ore
  filter as the change of the inert material, its share negated: the game's item text states a
  filter of 40 as an inert material level of -40 %. The recipe's fire-mode list shows them in a
  line of their own after the modes, which ingredient quality does not change (REQ-INV-069).

**Acceptance**

- [x] A laser's throttle minimum and modifiers are read with their origin; a present zero is a
  value, an absent or `null` modifier none; an encrypted value cell marks the laser encrypted.
- [x] A modifier of another kind, an unreadable group, a field the row or a group lacks and a
  throttle minimum that is no share are unreadable and state no value; a `null` group states none;
  of several components the lowest ordinal stands for the item.
- [x] An APPLY stores a laser's values, a second one updates them and removes the row of an item
  without a laser; an unreadable value is reported and keeps the stored row.
- [x] A complete item kind removes the row of an item it no longer lists; a partial catalogue, a
  catalogue without the dataset and a preview write nothing.
- [x] An item merge moves the row onto a survivor without one and keeps a survivor's own.
- [x] The recipe carries the crafted laser's values with the filter as the change of the inert
  material, and its fire-mode list shows them in a laser line; an item without values has none.

**Enforced by:** `P4kReducedMiningLasersTest`, `P4kMiningLaserImportTest`,
`P4kEnumCheckConstraintTest`, `ItemReconciliationIntegrationTest`, `BlueprintProductServiceTest`,
`blueprint-weapon-modes.test.mjs` · **Code:** `P4kReducedMiningLasers`, `P4kMiningLaser`,
`P4kMiningLaserReconciler`, `P4kItemRowReconciler`, `GameItemMiningLaser`,
`CatalogueItemReassignmentRepository`, `BlueprintMiningLaserDto`, `BlueprintProductService`,
`personal-inventory-blueprint-weapon-modes.js`, V516 · **ADR:**
[ADR-0449](../adr/0449-a-weapons-damage-and-fire-rate-are-stored-per-fire-mode-and-ammunition.md)
Amendment 5 · **Issues:** #2822

### REQ-P4K-106 — a blueprint pool is imported with its slots, total weight and reward sources

The reduced catalogue lists the blueprint pools a contract reward draws from in
`definitions.blueprintPools`, their total weights in `projections.blueprintPoolWeights` and the
contracts that draw from each pool in `declarations.blueprintRewardSources`. The import reads them
as the kind `BLUEPRINT_POOL` (completeness key `blueprintPools`, complete while all three datasets
are listed with the selection `all`), keyed by the pool's GUID, and stores them in
`blueprint_pool` (`V523`).

- **Slots.** `blueprint_pool_slot` keeps every slot in the catalogue's order: the blueprint's GUID
  and the slot's weight. A blueprint named twice stays two slots, a slot that names no blueprint
  stays a slot without one, and a blueprint the Basetool lacks keeps its GUID; the slot carries no
  foreign key and joins `blueprint.p4k_uuid`. The list index addresses a slot for a correction
  (REQ-P4K-091).
- **Total weight.** `total_weight` mirrors the pool's weight row; a pool without one stores none.
  While the kind is not complete, a pool without a weight row or a reward source keeps what it holds.
- **Reward sources.** `blueprint_pool_reward_source` keeps each contract that draws from the pool,
  in the catalogue's order: its generator record's GUID and record path, its contract id, its
  chance and its title, a game text (REQ-P4K-033) delivered only on the member route.
- **Origins.** The pool's class name and total weight are attested in `p4k_value_origins`; a slot
  and a reward source carry the strictest origin of their cells (REQ-P4K-085).
- **Runs.** A matched pool's slots and reward sources are replaced by the catalogue's and kept when
  they cannot be read (REQ-P4K-003); the pool is stamped and swept like the other kinds (REQ-P4K-011), and opens no review case.

**Acceptance**

- [x] A pool is read with its slots in order, its total weight and its reward sources with their
  titles and origins; a slot that names no blueprint is read without one.
- [x] An APPLY stores every slot, a repeated blueprint twice and an empty slot in its place, and
  the reward sources with their English titles.
- [x] A second APPLY matches every pool and changes none; a changed total weight is one changed
  pool in the preview and the APPLY alike.
- [x] A complete catalogue without a pool stamps its row.

**Enforced by:** `P4kReducedCatalogueReaderTest`, `P4kBlueprintPoolImportTest`,
`P4kEnumCheckConstraintTest`, `GameTextClassificationTest` · **Code:**
`P4kReducedBlueprintPools`, `P4kBlueprintPoolDto`, `P4kBlueprintPoolReconciler`, `BlueprintPool`,
V523 · **Issues:** #3095

### REQ-P4K-109 — contracts, sub contracts and contract scenarios are imported with their lists

The reduced catalogue lists every contract and sub contract in `projections.contracts`, the
description of each in `projections.missionTitles` and the contract scenarios in
`contractScenarios`. The import reads them as the kinds `CONTRACT` (completeness key `contracts`,
complete while both projections are listed with the selection `all`) and `CONTRACT_SCENARIO`
(completeness key `contractScenarios`), and stores them in `game_contract` and
`game_contract_scenario` (`V526`). The delivery to VerseKit is #3104; this requirement is the
import alone.

- **Identity.** A contract is keyed by its own GUID, a sub contract by its sub-contract GUID; a sub
  contract keeps its contract's GUID beside its own. Its debug name is the row's class name, its
  generator record path the record path. A scenario is keyed by its GUID.
- **Every row, flags as facts.** All rows are stored, unreleased and work-in-progress ones
  included: `not_for_release`, `work_in_progress` and the handler's two flags are stored as the
  catalogue states them, and a consumer filters on them.
- **Texts.** The title, the description, the mission type and the contractor are English game texts
  (REQ-P4K-033, #3213) delivered only on the member route; a text the catalogue cannot resolve
  stays empty. The description is joined from `missionTitles` by the row's source indices.
- **Rules and cooldowns.** Each layered rule (shareable, illegal, once only, players per instance,
  available in prison, re-acceptance after abandoning or failing, hidden in mobiGlas) stores its
  value and the layer that set it; the cooldowns, the time to complete and the buy-in are stored as
  stated.
- **Lists.** Child tables keep each list in the catalogue's order, joined by GUID without a foreign
  key so a record the Basetool lacks keeps its entry: the pickup places and offering places with
  their English names (`game_contract_pickup_place`, `game_contract_offer_place`), the blueprint
  rewards with their pool GUID, source and chance, the reputation gains, the standing requirements
  and the fixed rewards. The offering localities are a `uuid[]`; the location queries and location
  prerequisites are opaque links and stay JSONB.
- **Scenarios.** A scenario's faction reward tiers are flattened into
  `game_contract_scenario_tier`, one row per tier with its faction, progression and tier index, its
  minimum points, multiplier, badge and blueprint pool GUIDs.
- **Origins.** A column or list entry is attested with the strictest origin of the cells it is read
  from (REQ-P4K-085); a plain value without an origin marker counts as encrypted. A location query
  and a location prerequisite carry their `origin` in the JSONB entry, the strictest of the
  entry's cells; an entry the catalogue writes without cells, or one stored without an origin,
  reads as encrypted.
- **Runs.** A matched contract's values and lists are replaced by the catalogue's; one that cannot be
  read, as `canBeShared` and `illegal` of 58 LIVE contracts, stays as stored (REQ-P4K-003). Contracts
  and scenarios are stamped and swept like the other kinds (REQ-P4K-011), open no review case and can
  be corrected on the corrections page (REQ-P4K-108).
- **Left out.** Contract templates, mission broker entries and cargo manifests are not read.

**Acceptance**

- [x] A contract and its sub contract are read and stored under their own GUIDs, with their texts in
  English, their rules with layers, their lists in order and their origins.
- [x] An unreleased contract is stored with its flags; a title the catalogue cannot resolve stays
  empty.
- [x] A scenario is stored with its tiers in order and their blueprint pool GUIDs.
- [x] A second APPLY matches every contract and scenario and changes none; a changed time to
  complete is one changed contract in the preview and the APPLY alike.
- [x] A complete catalogue without a contract stamps its row.

**Enforced by:** `P4kReducedCatalogueReaderTest`, `P4kContractImportTest`,
`P4kEnumCheckConstraintTest`, `GameTextClassificationTest` · **Code:** `P4kReducedContracts`,
`P4kReducedContractScenarios`, `P4kContractReconciler`, `P4kContractScenarioReconciler`,
`GameContract`, `GameContractScenario`, V526 · **Issues:** #3097

### REQ-P4K-111 — shield, quantum drive, armour and resource flow facts are stored per item beside the stats

Beside the blueprint stat base values (REQ-P4K-030) the import stores the values a shield
generator, a quantum drive, a suit armour, a vehicle armour or a resource component states as
**item facts** in `game_item_fact` (`V530`, `V531`), one row per item and fact (`GameItemFact`,
each with its unit and group: `SHIELD`, `QUANTUM_DRIVE`, `SUIT_ARMOR`, `RESOURCE_FLOWS`,
`VEHICLE_ARMOR`). The blueprint stat
vocabulary (`BlueprintStatProperty`) stays the crafting vocabulary; a fact's name never equals a
stat's.

- **Shield** (`configurations.shieldGenerators`): `maxRegen` (health per second),
  `damagedRegenDelay` and `downedRegenDelay` (seconds), `decayRatio` and
  `electricalChargeDamageResistance` (fractions), the `stunParams` alpha damage ratios and stun
  times, and the four reserve pool ratios. `shieldResistance` and `shieldAbsorption` hold one
  `min`/`max` range per damage type in the order physical, energy, distortion, thermal,
  biochemical, stun (`SHIELD_RESISTANCE_<TYPE>_{MIN,MAX}`, `SHIELD_ABSORPTION_<TYPE>_{MIN,MAX}`);
  a list of another length gives no values and leaves its facts unstated. `maxHealth` stays the
  blueprint stat `SHIELD_MAX_HEALTH`. The order of the damage types is an inference: p4kx states
  that its evidence leaves the labels unresolved. These facts therefore carry the assumption
  `SHIELD_DAMAGE_TYPES` (REQ-LCALC-001).
- **Quantum drive** (`configurations.quantumDrives`): `jumpRange` (metres; a range at or above
  10^38, the game's mark of a drive without a limit, gives no value); every `standard` value but
  `driveSpeed`, which stays `QUANTUM_SPEED`; every `spline` value with its `driveSpeed`; the five
  `heat` thermal energy draws; and the `boost` values when the drive has a boost.
- **Suit armour** (the damage resistance macro `configurations.suitArmor` links): the energy,
  distortion, thermal, biochemical and stun mitigation as `1 − multiplier`
  (`ARMOR_MITIGATION_<TYPE>`, the physical one stays `ARMOR_DAMAGE_MITIGATION`) and each
  channel's `threshold`, `damageCap` and `damageCapLimit`
  (`ARMOR_<TYPE>_{THRESHOLD,DAMAGE_CAP,DAMAGE_CAP_LIMIT}`).
- **Resource flows** (`configurations.resourceComponents`): of the `Online` state, the first
  `Power` draw of a consumption or conversion delta in power segments
  (`POWER_CONSUMPTION_SEGMENTS`) or standard resource units per second (`POWER_CONSUMPTION_SRU`)
  and that delta's `minimumConsumptionFraction` (`POWER_MIN_CONSUMPTION_FRACTION`), the `Coolant`
  draw (`COOLANT_CONSUMPTION`), the `Fuel` draw in standard or hundredth units
  (`FUEL_CONSUMPTION`, `FUEL_CONSUMPTION_CENTI_SRU`) and the `low`, `medium` and `high` power
  ranges' `start` (power segment) and `modifier` (`POWER_RANGE_<RANGE>_{START,MODIFIER}`); of the
  `Travelling` state, the `Power` draw (`POWER_CONSUMPTION_TRAVELLING_{SEGMENTS,SRU}`) and the
  `QuantumFuel` draw in standard or millionth units (`QUANTUM_FUEL_CONSUMPTION`,
  `QUANTUM_FUEL_CONSUMPTION_MICRO_SRU`). Each draw is stored in the unit the row states, never
  converted; of several deltas of one resource and unit, the first counts. Other states and what a
  component generates give no fact; the first `Power` and `Coolant` generation stay the blueprint
  stats `POWER_GENERATION` and `COOLANT_GENERATION`.
- **Vehicle armour** (`configurations.vehicleArmor`): the infrared, electromagnetic and
  cross-section signal multipliers (`ARMOR_SIGNAL_<SIGNAL>`); a `damageMultiplier` of the kind
  `info` gives one multiplier per damage type (`VEHICLE_ARMOR_DAMAGE_MULTIPLIER_<TYPE>`), one of
  the kind `parameters` its `damageTotal` (`VEHICLE_ARMOR_DAMAGE_TOTAL`); the penetration
  resistance's `basePenetrationReduction` and per-type absorption
  (`VEHICLE_ARMOR_PENETRATION_{BASE_REDUCTION,ABSORPTION_<TYPE>}`) and the deflection value per
  type (`VEHICLE_ARMOR_DEFLECTION_<TYPE>`). The health curve and the damage macro link give no
  value. The dataset has its own completeness key `vehicleArmor`; the items' completeness does not
  depend on it.
- **Values.** Only a finite number is stored; a present zero is a value. Of several rows for one
  owner or macro, the first counts. The facts add no stat block, so they do not change whether an
  item's health counts.
- **Origins.** Each fact keeps the strictest origin of the rows it is read from: the item's shield
  generator, quantum drive, resource component or vehicle armour rows, or its suit armour rows
  joined with the linked macro's (REQ-P4K-085).
- **Writes.** An APPLY writes the facts of every item the run matched or created, beside its stat
  base values: a changed value is updated, an unchanged one takes a changed origin, and while the
  catalogue's items are complete a stored fact the item no longer carries is removed unless it is
  unstated or the mass guard holds it (REQ-P4K-012); a vehicle armour fact only while
  `vehicleArmor` is complete as well. A partial
  catalogue and a preview keep the stored rows. An item merge moves each fact
  the survivor lacks onto it, and the redirect archive keeps both items' facts.
- **Read.** The exchange catalogue's items carry the facts in their `stats` beside the stat base
  values, with the P4K as their source and their own origin (REQ-CATX-013).
- **Monitoring.** `basetool_catalogue_items_with_facts` counts the items with a stored fact;
  `P4kItemFactsMissing` fires when none has one for 48h while P4K stat base values exist
  (REQ-OBS-023).

**Acceptance**

- [x] A shield row gives its values with resistance and absorption by damage-type position; a list
  of another length gives none from it and leaves them unstated; a zero is a value.
- [x] A quantum drive gives its standard, spline, heat and boost values; an unlimited jump range and
  a missing boost give none.
- [x] A suit armour gives the five non-physical mitigations as `1 − multiplier` and every threshold
  and cap; each group keeps the origin of its rows.
- [x] The `Online` state gives each draw in its stated unit, the power fraction and the power
  ranges; the `Travelling` state gives its power and quantum fuel draws; the first delta of a
  resource and unit counts; another state and a generation give none.
- [x] A vehicle armour gives its finite signals, its damage multipliers or damage total by kind, its
  penetration and deflection values, and adds no stat block.
- [x] An APPLY inserts, updates and removes facts as stated and keeps an unstated one; a partial
  catalogue keeps them, and a partial `vehicleArmor` keeps the vehicle armour facts.
- [x] An item merge moves the facts the survivor lacks and archives both items' facts.
- [x] The exchange catalogue's item stats carry the facts in property order.
- [x] Every fact that names the damage type of a shield range, and no other, carries the assumption.
- [ ] A page that names the damage types of the shield ranges marks them as estimated
  (REQ-LCALC-001). No page names them yet.

**Enforced by:** `P4kReducedItemFactsTest`, `GameItemFactTest`, `GameItemFactWriterTest`,
`P4kItemValueGuardImportTest`, `P4kReducedLiveCatalogueTest`,
`ItemReconciliationIntegrationTest`, `CatalogueItemReaderServiceTest`,
`CatalogueStatBusinessGaugesTest`, `P4kEnumCheckConstraintTest` · **Code:** `GameItemFact`,
`P4kReducedItemFacts`, `P4kReducedFlowFacts`, `P4kItemFacts`, `GameItemFactWriter`,
`GameItemFactValue`, `P4kItemStatReconciler`, `CatalogueItemReassignmentRepository`,
`CatalogueItemReaderService`, V530, V531
· **Issues:** #3098

### REQ-P4K-112 — the ports an item's definition declares are stored per item with their display names

The catalogue's `configurations.itemPorts` lists, per port container of a record, the ports the
record's definition declares (p4kx `declared_ports`). The import stores the ports of every item in
`game_item_port` (`V532`), one row per port, keyed by the item, the container's ordinal
(`componentOrdinal`) and the port's ordinal in it (`portOrdinal`); a port name can repeat within an
item. Each row holds the name, the display name (`display_name_key`, `display_name_en`,
`display_name_de`, resolved through the text tables), the smallest and the largest size, the item
types (each `Type` or `Type.SubType`, flattened as REQ-P4K-101 stores them), the flags without
their leading `$`, the port's tags and its required tags as the catalogue spells them
(REQ-P4K-102), and the origin.

- **Owner.** A row names its owner by GUID and record index. A ship's own ports (the record index
  of a ship sharing an item's GUID) are not stored here.
- **Values.** An absent size, type list, flag or tag text states none: no limit, an empty list. A
  type entry without a type is skipped.
- **Unreadable.** A port container or a port whose ordinal, name, display name, size, type, flag or
  tag cell the import cannot read, a display name id the text tables lack, or two ports on one place, make the item's reading unknown: every run reports
  it as an `UNKNOWN_VALUE` row of the item with the field `itemPorts` and the unreadable value, and
  an APPLY keeps the item's stored ports. No unknown reading is ever stored as empty. A port keeps
  its index for a correction (REQ-P4K-092) while its place and name can be read; without one of them
  no index of the item is certain, so a correction by index changes nothing and opens a case
  (REQ-P4K-092).
- **Origins.** A port's origin is the strictest of every cell read for it, its container's and the
  port list's included; a resolved display name joins its text's origin, as REQ-P4K-101 does
  (REQ-P4K-085).
- **Writes.** An APPLY writes only while the catalogue lists every item's port containers
  (completeness key `itemPorts`, the dataset with selection `all`): it replaces the ports of a
  listed item whose ports or origins changed, removes those of a listed item without a container,
  and, while the item kind is complete, those of items it no longer lists; removing more than the
  mass guard allows needs the admin's box (REQ-P4K-012). A partial dataset and a preview store
  nothing. An item merge moves the ports onto a survivor that has none.
- **Read.** The display names are game texts (REQ-P4K-033) and never leave the Basetool's own
  pages; the catalogue exchange's `items` domain delivers the ports without them (REQ-CATX-013).
- **Attachment constraints.** `configurations.itemAttachmentConstraints` repeats for items the
  type, sub type, size and tags of `definitions.items`; the import does not store it.
- **Monitoring.** `basetool_catalogue_items_with_ports` counts the items with a stored port;
  `P4kItemPortsMissing` fires when none has one for 48h while items with a stored fact exist
  (REQ-OBS-023).

**Acceptance**

- [x] A row's ports are read with their sizes, types, flags, tags and display name; two containers
  join in container and ordinal order; another record index and a ship's ports give none.
- [x] An unreadable cell, a missing ordinal or name and a repeated place make the reading unknown;
  an encrypted cell or display text makes the port encrypted.
- [x] An APPLY stores the ports with their display names; a second one replaces changed ports, and
  an item without a container loses its ports.
- [x] An unknown reading is reported under the item and keeps the stored ports; a preview and a
  partial dataset write nothing; a complete item kind removes an unlisted item's ports.
- [x] An item merge moves the ports onto a survivor without ports and keeps a survivor's own.
- [x] The exchange's item rows carry the ports without display names.
- [x] `basetool_catalogue_items_with_ports` reports the number of items with a stored port.

**Enforced by:** `P4kReducedItemPortsTest`, `P4kItemPortImportTest`, `P4kReducedCellsTest`,
`CatalogueItemReaderServiceTest`, `ExchangeCatalogItemRowsTest`, `P4kEnumCheckConstraintTest`,
`ArchitectureTest`, `CatalogueStatBusinessGaugesTest` · **Code:** `P4kReducedItemPorts`,
`P4kItemPorts`, `P4kItemPort`, `P4kItemPortReconciler`, `GameItemPort`, `GameItemPortRepository`,
`CatalogueItemReassignmentRepository#itemPorts`, `CatalogueItemReaderService`, V532 · **Issues:**
#3098

### REQ-P4K-113 — a resource type is imported with its default cargo containers

The reduced catalogue lists the `ResourceType` records in `definitions.resourceTypes`. Beside the
commodity joins that read them in memory (REQ-P4K-024, REQ-P4K-073), the import stores each as the
kind `RESOURCE_TYPE` (completeness key `resourceTypes`, complete while the dataset is listed with
the selection `all`), keyed by the type's GUID, in `resource_type` (`V536`).

- **Columns.** The class name and `validate_default_cargo_box`, the record's
  `validateDefaultCargoBox` mirrored as the catalogue states it; a type without one stores none.
  p4kx states no volatility, and the import stores none.
- **Default cargo containers.** `resource_type_cargo_container` keeps every entry of
  `defaultCargoContainers` in the catalogue's order: its size slot (e.g. `oneSCU`) and the GUID of
  the entity class the game spawns for it. A slot that names no entity class stays a slot without
  one, and an entity the Basetool lacks keeps its GUID; the container carries no foreign key. An
  entry without a slot is not stored.
- **Left out.** The thumbnails (`defaultThumbnailPath`, `defaultThumbnailPathSVG`,
  `rttThumbnailEntityClass`) are game media and are not read (ADR-0344); `properties`, the density,
  the refined version and the name are not stored with the row.
- **Origins.** The class name and `validate_default_cargo_box` are attested in
  `p4k_value_origins` with the origin of their cells; a container carries the strictest origin of
  its cells, so a container whose slot or entity link is encrypted carries `ENCRYPTED`
  (REQ-P4K-085).
- **Runs.** A matched type's containers are replaced by the catalogue's list, emptied when it states
  none and kept when it cannot be read (REQ-P4K-003); the type is
  stamped and swept like the other kinds (REQ-P4K-011), opens no review case and can be corrected
  on the corrections page (REQ-P4K-108).

**Acceptance**

- [x] A type is read with its default cargo box check and its containers in order, a slot without
  an entity class read without one, each with its origin.
- [x] An APPLY stores every type with its containers in order and attests its columns.
- [x] A second APPLY matches every type and changes none.
- [x] A complete catalogue without a type stamps its row.
- [x] An encrypted default cargo box check or container is stored with the origin `ENCRYPTED`.

**Enforced by:** `P4kReducedCatalogueReaderTest`, `P4kResourceTypeImportTest`,
`P4kEnumCheckConstraintTest` · **Code:** `P4kReducedResources`, `P4kResourceTypeDto`,
`P4kResourceTypeCargoContainer`, `P4kResourceTypeReconciler`, `ResourceType`,
`ResourceTypeCargoContainer`, V536 · **Issues:** #3102

### REQ-P4K-120 — the game's cargo loading times and fees are imported

The game keeps the times and fees of loading cargo in two global records: `cargoLoadingGlobals` and
`shopCommodityGlobals`. The import stores each as the kind `CARGO_LOADING_RULE` (completeness key
`cargoLoadingRules`, complete while both datasets are listed with the selection `all`), keyed by its
GUID, in `cargo_loading_rule` (`V548`), for the loading time and the auto-load fee of a trade route
(REQ-TRADE-015).

- **Times**, in seconds: `base_loading_seconds` and `base_unloading_seconds` of a job, the seconds
  each box adds (`box_loading_seconds`, `box_unloading_seconds`) and `deck_seconds_per_scu` at a
  cargo deck.
- **Fee**, in aUEC: `base_fee` of a job and what each box adds (`box_fees`).
- **Per box size.** Such a column holds one entry per size the record states, by ascending size,
  from 0.125 to 32 SCU. A stated zero is a value; a size without a value has no entry.
- **One record, its own columns.** The columns of the other record stay `NULL`. Each mirrors the
  record, an unstated value as `NULL`, and carries its origin in `p4k_value_origins` (REQ-P4K-085);
  one the catalogue cannot read stays as it is stored and is reported (REQ-P4K-003).
- **Runs.** A record is matched by its GUID, reported, stamped and swept like the other kinds
  (REQ-P4K-011), opens no review case and can be corrected (REQ-P4K-108).

**Acceptance**

- [x] An APPLY stores the times and the fee per box size in order, an explicit zero included, and
  leaves what a record does not state `NULL`.
- [x] Each column is attested with the origin of its cells.
- [x] A second APPLY changes nothing, and a changed time is one `CHANGED` row.

**Enforced by:** `P4kCargoLoadingImportTest`, `P4kEnumCheckConstraintTest` · **Code:**
`P4kReducedCargoLoading`, `P4kCargoLoadingRuleDto`, `P4kCargoLoadingReconciler`,
`CargoLoadingRule`, `CargoBoxValue`, V548 · **Issues:** #4183

### REQ-P4K-114 — the reputation records, the perk lists and the game factions keep their origins

The records of REQ-P4K-089 and REQ-P4K-090 keep, beside their values, whether each value comes
from unencrypted files (REQ-P4K-085, `V538`). An APPLY attests a column in the row's
`p4k_value_origins` with the origin of the cells it is read from, confirmed against the value
stored after the write; a column whose stored value differs from the stated one, or is none, has
no attestation. A value without an origin marker counts as encrypted, and so does a row the
import has not attested yet.

- **Identity.** `class_name` carries the origin of the record's GUID, class name and path.
- **Values.** `reputation_standing`: `record_name`, `min_reputation`, `gated`,
  `drift_reputation`, `drift_time_hours`. `reputation_scope`: `scope_name`,
  `initial_reputation`, `reputation_ceiling`. `reputation_context`: `sort_order_scope`.
  `faction_reputation`: `record_name`, `lawful`, `npc`. `game_faction`: `faction_type`,
  `default_reaction`, `able_to_arrest`, `polices_lawful_trespass`, `polices_criminality`,
  `no_legal_rights`.
- **Links.** A link or a link list carries the strictest origin of every cell of its list or
  link: `standing_ids` of a scope; `primary_scope_id` and `scope_ids` of a context;
  `context_id`, `hostility`, `allied`, `ally_ids`, `enemy_ids` and `perk_list_ids` of a faction
  reputation; `faction_reputation_id`, `ally_ids` and `enemy_ids` of a game faction.
- **Earned scopes.** A faction reputation's `earned_scope_ids` carries the strictest origin of
  every contract gain that names the faction, released or not, joined with the origins of each
  such contract's release flags; a faction no gain names has the origin `ENCRYPTED`. Earned
  scopes the run does not state (REQ-P4K-089) lose their attestation.
- **Entries.** A perk carries in `reputation_perk.p4k_value_origin` the strictest origin of its
  list, its entry, its scope and standing links, its type, its own name and its reward link; a
  friendly-fire override carries in `game_faction_friendly_fire.p4k_value_origin` that of its
  list and its cells. A changed origin is a changed entry, so its list is replaced.
- **Texts.** The display names, the perk texts and the descriptions are game texts
  (REQ-P4K-033) and carry no origin.
- **Preview.** A preview attests nothing.

**Acceptance**

- [x] The reader gives every value, link list and entry the origin of its cells; one encrypted
  cell makes its value, list or entry encrypted and leaves its neighbours unencrypted.
- [x] An APPLY attests each column of the standings, scopes, contexts, faction reputations, perk
  lists and game factions with the origin of its cells; an encrypted cell is attested
  `ENCRYPTED`.
- [x] A faction reputation's earned scopes are attested from the gains naming it; with no such
  gain they are `ENCRYPTED`.
- [x] A perk and a friendly-fire override are stored with their own origin.
- [x] A preview attests nothing.

**Enforced by:** `P4kReducedCatalogueReaderTest`, `P4kReputationImportTest`,
`P4kGameFactionImportTest` · **Code:** `P4kReducedReputation`, `P4kReducedPerkLists`,
`P4kReducedGameFactions`, `P4kReputationReconciler`, `P4kPerkListReconciler`,
`P4kGameFactionReconciler`, `ReputationPerk`, `GameFactionFriendlyFire`, V538 · **Issues:** #3104

### REQ-P4K-119 — the values a ship loadout adds up are stored per item

The loadout calculator (REQ-LCALC-003) reads values the catalogue states about a part and no page
shows on its own. The import stores each kind in a table of its own, written by the import only.

| Value | Table | Dataset | Completeness key |
| --- | --- | --- | --- |
| Cargo grid | `game_item_cargo_grid` (`V542`) | `configurations.facilities` | `cargoGrids` |
| Missile, torpedo and bomb | `game_item_missile` (`V543`) | `configurations.explosives`, `configurations.bombs` | `missiles` |
| Generated power and coolant | `game_item_resource_output` (`V543`) | `configurations.resourceComponents` | `resourceOutput` |
| Signature | `game_item_signature` (`V544`) | `configurations.resourceComponents` | `signatures` |
| Flight controller | `game_item_flight_controller` (`V545`) | `configurations.ifcs` | `flightControllers` |
| Pilot control | `game_item_pilot_control` (`V547`) | `configurations.turretHealth` | `pilotControl` |
| Draw without an amount | `game_item_unstated_draw` (`V609`, `V622`) | `configurations.resourceComponents` | `unstatedDraw` |
| Power pools of a ship | `ship_type.power_pools` (`V544`, JSON) | `declarations.resourceNetworkLinks` | the ships' |
| Fire mode | `game_item_weapon_mode.details` (`V543`, JSON) | the stat sources of REQ-P4K-030 | the items' |

- **One row per item** that states a value, with the strictest origin of the cells read
  (REQ-P4K-085). An item with several components of a kind takes the one with the lowest
  `componentOrdinal`. An absent or `null` value is stored as `NULL`, a present zero as zero.
- **Cargo grid.** A `cargoGrid` facility states its capacity in SCU (`capacity.scu`) and whether it
  holds only mined material (`miningOnly`). Its container sizes are judged by the rule of
  REQ-P4K-104 for this one grid: empty for a mining-only grid, `NULL` where the catalogue states no
  mining flag, no limits or no container shape.
- **Missile, torpedo and bomb.** The damage of one explosion in damage points, one column per damage
  type, and its radii in metres, from the `explosionParams` of the `missile` or the `bomb`
  configuration. The selections `missileItems` and `bombItems` list every one. A damage payload other
  than `info` is unreadable. The table is complete only while the catalogue lists both datasets: an
  export older than p4kx 0.5.7 has no bombs, so its APPLY leaves the table as it is.
- **Generated power and coolant.** The first generation flow of each, the one the blueprint stat
  reads (REQ-P4K-030), with the unit it is stated in: power segments, or standard, hundredth or
  millionth resource units per second. Amounts of different units are never converted. An unknown
  unit is unreadable. What a component draws is an item fact (REQ-P4K-111).
- **Signature.** The nominal electromagnetic and infrared signature of the resource component while
  `Online` and while `Travelling`, the only states with one; the first state of a name counts. The
  decay rate is not stored, since no value is calculated from it.
- **Flight controller.** Its speed limits in metres per second (`scmSpeed`, `maxSpeed`,
  `boostSpeedForward`, `boostSpeedBackward`) and its highest rotation rate per axis
  (`maxAngularVelocity`) in degrees per second: `x` is pitch, `y` roll and `z` yaw (evidence below).
  A ship's values are those of the controller its loadout mounts. The two afterburner blocks are not
  stored: REQ-LCALC-003 shows the plain rotation, and the catalogue does not state which block the
  game uses.
- **Pilot control.** Whether a turret or mount lets the vehicle's pilot fire it
  (`allowVehiclePilot`), the mark the preset of the weapon groups reads (REQ-LCALC-006). A turret
  whose mark is `null` or absent has no row, which differs from `false`.
- **Draw without an amount.** An item that draws power or coolant although the catalogue does not
  state how much it draws while online: its `Online` state consumes the resource in a unit or an
  amount the import does not read, or it has no `Online` state and another state consumes it, as an
  EMP device does. An item that states each draw (REQ-P4K-111) or draws nothing has a row that says
  neither, one without a resource component has none. A draw the import cannot read keeps the row as
  every value here does. An item without a row gets one all the same, unattested: it may draw what
  cannot be told, and its sum has to say so (REQ-LCALC-004).
- **Power pools of a ship.** Whether the ship distributes power at most by default and its pools in
  slot order: the kind (`FixedPowerPool`, `DynamicPowerPool`), the item type it feeds, a fixed
  pool's size and a dynamic pool's most items, negative for no limit. An empty slot has no pool; the
  others keep their slot number. The column is a fact the P4K leads (REQ-P4K-031), so an unstated or
  unreadable value keeps the stored one; an unknown kind is reported on the ship (field
  `powerPools.<path>`).
- **Fire mode.** Beside its base values (REQ-P4K-030) a fire-mode entry states the damage of one
  projectile per damage type, with the launcher's multiplier and only when all six types are
  stated and none is negative; of a burst the discharges and the
  cooldown in seconds; of a charged mode the charge time and cooldown in seconds, whether a partial
  charge counts, whether it fires at full charge only and the damage multiplier. A charged entry's
  damage is the one at full charge. From the action that fires it states the heat of a discharge and
  a rapid mode's spin-up, spin-down and whether it fires meanwhile; from the ammunition's record the
  penetration (`penetrationParams`, `maxPenetrationThickness`) and the damage falloff per damage type
  (`damageDropParams`), as the ammunition states it and before any multiplier. Heat and times are in
  the game's own units. The details carry the entry's origin, follow its writes and never decide
  which entries a weapon lists. A detail the rows of one entry disagree on is unknown, never the
  first of them: the `Looping` sequence of `TOAG_LaserRepeater_S3` fires one action without heat and
  one with 1200, and nothing in the record says which counts.
- **Fire sequence.** An entry of a `sequence` mode states which steps of the sequence fire its shot:
  the mode (`Individually`, `Automatically`, `Looping`), how many steps the whole sequence has, and of
  each step its position from zero, its delay with the unit (`RPM` or `Seconds`) and its repetitions,
  as the catalogue states them, a zero delay included. The timing is part of every accepted export.
  Each step also states whether it fires a single shot, which it does when the combat base of its
  action has the model `nominalBullet`; a burst is none, with or without a stated timing. The mark
  stays with the step, so rows that share one entry share its steps and no burst is lost. An
  entry holds steps only when every row it stands for is fired by a step of the sequence itself. A
  delay the catalogue leaves out stays unstated. The nominal rate of the action stays the entry's
  fire rate and never stands in for a delay. A mode or a unit the import does not know is unreadable.
- **Unreadable.** Every run, a preview too, reports each value it cannot read as an
  `UNKNOWN_VALUE` row of the item (field `<key>.<path>`, such as `cargoGrids.capacity.scu`,
  REQ-P4K-003) and keeps the item's stored row. This holds for every cell of a cargo grid the import
  uses, the mining mark, the interior and the limits included, and an occupancy in the wrong form is
  reported on every grid as `cargoGrids.containers`. A grid whose row lacks a field keeps its stored
  row too, unreported. The stat sources report `<dataset>.<path>`, such as
  `weaponActions.actionNodes.kind.value.heatPerShot`; one unreadable cell in a row keeps everything
  that source feeds: the stats (REQ-P4K-030), the facts of its group (REQ-P4K-111) and, for the
  actions, the ammunition and its choice and the charge, all fire modes of the weapon. A state list or
  the name of a state a resource component cannot give keeps its signature, its output and its draws,
  and so does an unreadable resource or amount for the draws.
- **Writes.** An APPLY writes a table only while the catalogue lists its dataset completely, which an
  absent, unavailable or empty dataset does not (REQ-P4K-011). It stores changed values, removes the
  row of a listed item that states none, and a complete item kind also removes the rows of items it
  no longer lists. An item merge moves a row onto a survivor that has none.
- **Nothing is removed unseen.** Removing more than 5 % of a table's rows needs the admin's box of
  REQ-P4K-012; without it the run keeps those rows and still stores what changed. The result lists
  each table beside the kinds with its rows and the rows to remove, a preview too, and a table whose
  rows were kept is one `SWEEP_SKIPPED` report row of the kind `ITEM` with the completeness key as
  its record and `SKIPPED_EMPTY`, `SKIPPED_PARTIAL` or `SKIPPED_MASS_GUARD` as its field. The fuel
  tank capacities (REQ-P4K-100), the mining lasers (REQ-P4K-105) and the item tags (REQ-P4K-102)
  follow the same rule.
- **Not on the exchange.** The exchange's `stats` do not carry these values.

**Evidence for the axes and the unit of the rotation.** Neither the game records nor the p4kx
documentation name them. The publisher's ship matrix
(`https://robertsspaceindustries.com/ship-matrix`) lists pitch, yaw and roll per ship in `deg/s`. Of
its 258 ships 195 state speeds and rotation. For each of them a flight controller of the LIVE export
(`sc-alpha-5.0.0`, change 13468618) with the same `scmSpeed` and `maxSpeed` holds exactly those
numbers under `x` = pitch, `y` = roll and `z` = yaw. For the 112 ships whose three rates differ no
other assignment fits, for example:

| Ship | Pitch, roll, yaw in the ship matrix | `x`, `y`, `z` in the export |
| --- | --- | --- |
| Gladius | 68, 200, 52 | 68, 200, 52 |
| Avenger Titan | 53, 190, 48 | 53, 190, 48 |
| Cutlass Black | 39, 110, 35 | 39, 110, 35 |

**Acceptance**

- [x] A cargo grid's capacity, mining flag and container sizes are read with their origin; a
  mining-only grid takes no container, and one the catalogue does not state enough of has unknown
  sizes.
- [x] A capacity the catalogue cannot read is reported, never zero, and keeps the stored row.
- [x] A missile's and a bomb's damage per type and radii are read; another damage payload and an
  unreadable type are reported.
- [x] A catalogue without the bombs removes neither a missile nor a bomb.
- [x] What a component generates keeps its unit; a zero is a value, an unknown unit is reported.
- [x] The signature online and travelling is stored, a zero included; other states have none.
- [x] A flight controller's speed and rotation limits are stored; a missing one is unstated.
- [x] A ship's power pools are stored in slot order with their origin; an unknown kind is reported
  and keeps the stored pools.
- [x] A burst's and a charge's timing and the damage per type are stored with the fire mode, at full
  charge for a charged one; a changed detail updates the entry.
- [x] An entry of a sequence stores the delay, unit and repetitions of each of its steps, and two
  steps with one shot are one entry with both steps; another mode stores none.
- [x] A sequence of two bursts that differ in their timing, one of a burst beside a plain shot, and one
  with a burst without a timing keep the mark of the burst, so the sequence has no DPS.
- [x] A delay the catalogue cannot read, a step that names its action by no ordinal and an unknown
  unit or mode keep the stored entries and are reported, in a preview too; a corrected delay is stored.
- [x] A mode's heat and spin-up are those of its action, its penetration and falloff those of its
  ammunition; a projectile without a falloff has none, and rows differing in these values alone stay
  one entry in which the differing value is unknown.
- [x] A charge time, a heat or a grid's mining mark, interior or limit the catalogue cannot read keeps
  the stored entries or row and is reported, in a preview too; a field a grid's row lacks keeps the
  row unreported.
- [x] A turret's mark is stored with `true` and `false`; one without a mark has no row.
- [x] An item without an `Online` state that draws power in another one is marked, and so is one whose
  online draw is in a unit the import does not read; one that states its draw or draws nothing has a
  row that marks neither.
- [x] A draw the catalogue cannot read keeps the stored row, unattested, and is reported; an item
  without a row is marked for both resources when its states, the kind of a delta or a resource cannot
  be read.
- [x] A second APPLY of unchanged values writes none of the seven tables.
- [x] A second APPLY updates a changed value and removes the row of an item without the component; a
  partial dataset and a preview change nothing.
- [x] An absent or empty dataset removes no row, and the preview and the report say so.
- [x] A dataset that shrinks past the mass guard removes no row but still updates the others; with the
  box the rows go and one audit event names the table, the count and the share. The same holds for
  the fuel tanks, the mining lasers and the item tags.
- [x] An item merge moves a row onto a survivor without one and keeps a survivor's own.

**Enforced by:** `P4kLoadoutValueImportTest`, `P4kFuelCapacityImportTest`,
`P4kMiningLaserImportTest`, `P4kItemTagImportTest`, `P4kReducedCargoGridsTest`,
`P4kReducedLoadoutValuesTest`, `P4kReducedPowerPoolsTest`, `P4kPowerPoolImportTest`,
`P4kReducedWeaponModesTest`, `P4kWeaponModeImportTest`,
`P4kUnreadableCellImportTest`, `P4kFireModeReconcilerTest` · **Code:** `P4kItemLoadoutValues`, `P4kReducedLoadoutValues`,
`P4kReducedFields`, `P4kReducedComponents`, `P4kItemValueReconciler`, `P4kLoadoutValueReconciler`,
`P4kReducedPowerPools`, `GameItemCargoGrid`, `GameItemMissile`, `GameItemResourceOutput`,
`GameItemSignature`, `GameItemFlightController`, `GameItemPilotControl`, `GameItemUnstatedDraw`,
`ShipPowerPools`, `WeaponModeDetails`, `P4kReducedWeaponSequences`, `WeaponSequence`, V542–V545, V547, V609, V622 · **Issues:** #4447, #4448, #4449, #4450, #4451

### REQ-P4K-123 — what the catalogue states about a factory part that is no item is stored for the loadouts

A ship mounts parts the Basetool holds no `game_item` for: controllers, doors, seats, armour, grids
and turrets no player can get. The loadout calculator (REQ-LCALC-003) and the weapon assignment
(REQ-LOADOUT-010) need to know what they are. `loadout_factory_part` (`V610`) holds one row per
such part, keyed by its game GUID (ADR-0501).

- **Which parts.** Every part that resolves to no `game_item`, is no ship or vehicle, and is mounted,
  nested ports included, by the default loadout
  - of a **player** ship, or
  - of an **item a ship slot takes**: one the Basetool holds, of a type `LoadoutSlotKind` names
    (REQ-LOADOUT-029). A gun brings its barrel parts along, a cargo module its grid.

  A part of any other ship and of any other item, such as clothing, has no row.
- **What it holds.** The type, subtype and size, and as JSON (`part_values`) what an item keeps in the
  tables of REQ-P4K-119 and beside the blueprint stats: the base values (REQ-P4K-030), the facts
  (REQ-P4K-111), the fire modes, the cargo grid, the missile, the output, the signature, the flight
  limits, the unstated draw and whether the pilot can fire it. A value the import cannot read stays
  as it is stored (REQ-P4K-003), and the row is unattested then. The row carries the strictest origin
  of all of it (REQ-P4K-085).
- **Who fires a turret** is allowed for the pilot, not allowed or not stated, since the preset of the
  weapon groups differs for each (REQ-LCALC-006). A statement the import cannot read is reported;
  only a stated absence clears the stored one.
- **Defined or not.** The export mounts some parts, such as displays and windows, without defining them.
  Their row says so (`defined`) and states nothing else, which differs from a part that states no
  value.
- **An item counts first.** A row is read only for a port without an item. Once an import resolves the
  part to an item, the row goes, and the mass guard does not count it: the item holds its values.
- **It stays internal.** No list, search, picker, exchange route or page shows such a part, and it fits no
  slot. A loadout names it by its slot alone.
- **Writes.** An APPLY writes the table only while the catalogue lists every ship, ship and item loadout, item
  and value dataset a row rests on completely, every loadout tells whose it is, and the loadouts that
  count are whole. A loadout counts as open, too, while the `playability` of its ship or the type of its
  item cannot be read (REQ-P4K-003). The rest follows REQ-P4K-119: only a changed row is written, a
  removal past the mass guard needs the admin's box, and rows that were kept are one `SWEEP_SKIPPED`
  report row with `factoryParts` as its record. A row an APPLY keeps without the catalogue confirming it
  loses its attestation (REQ-P4K-085, `V613`).
- **A part without a GUID.** A port whose default item the export names without finding its GUID has
  nothing to key a row by. Both port tables keep that as `item_unresolved` (`V611`); the port is not
  empty.

The LIVE export (`sc-alpha-5.0.0`, change 13468618) mounts 5,864 distinct parts on its 327 player
ships, 36 of them undefined, and 233 more in the items of a slot type, one of them undefined. These
6,097 are the most rows the table can hold; each one with an item has none. The 1,558 parts of all other
items stay out.
The items are in memory when the table is written, so the import reads nothing twice.

**Acceptance**

- [x] The parts of a player ship without an item are stored with type, size and values; one the export
  does not define is stored as undefined.
- [x] The parts of an item a ship slot takes are stored down to the last nested port; those of
  another item, and of one the Basetool does not hold, are not.
- [x] A gun with barrel parts, swapped in, leaves the power and coolant sums complete, and a cargo
  module brings the capacity of its grid.
- [x] The values of a part, each kind of them, are those the import stores for the same part as an item.
- [x] Whether the pilot can fire a part is stored as allowed, not allowed or not stated; an unreadable
  statement keeps the stored one and is reported, and a row stored without the statement gets it from
  the next APPLY.
- [x] An unreadable type, size or value keeps the stored one, and the row is unattested until the
  catalogue gives it again. A loadout with an unreadable port, or of a ship with an unknown
  `playability`, keeps every row.
- [x] A part that is or becomes an item, a mounted vehicle and a part of any other ship have no row; the
  row of a part that becomes an item goes without the box of the mass guard.
- [x] A changed part is rewritten; an unchanged APPLY and a preview write nothing.
- [x] An incomplete dataset, a loadout without a readable owner, no mounted part at all and a removal past
  the mass guard keep the rows, and the report says so; a kept row the run does not confirm loses its
  attestation until an APPLY confirms it.
- [x] A port whose item the export names without a GUID is stored as unresolved.

**Enforced by:** `P4kFactoryPartImportTest`, `P4kLoadoutImportTest`, `SwappedInItemCalculationTest`,
`LoadoutCalculationServiceTest` ·
**Code:** `P4kFactoryPartReconciler`, `P4kFactoryPartFacts`, `P4kMountedParts`,
`LoadoutFactoryPartRow`, V610, V611 · **ADR:**
[ADR-0501](../adr/0501-a-factory-part-without-an-item-keeps-its-values-by-game-guid.md)

## Out of scope

- **Media in the catalogue** (3D models, icons, textures, UI renders, #2826). The catalogue
  reader and its upload, schema and history exclude archive media. The separate surface importer
  has its own lifecycle under REQ-MAP-037. Fan Kit manufacturer logos follow REQ-P4K-022.
- **PTU preview:** no catalogue of `PTU`, `EPTU`, `TECH-PREVIEW` or `HOTFIX` is read in any form.
- **Further catalogue kinds without a consumer** (missions beyond the contracts of REQ-P4K-109,
  reputation, loot, mining
  beyond the mining laser values of REQ-P4K-105, crafters, quality distributions and quantizations,
  mineable elements, refining processes, item recovery): ignored by the import. scmdb's pool and
  contract entries are therefore stored and counted, not applied (REQ-P4K-098).
- **scmdb's PTU lists and its attribution on the member route:** only the LIVE list is read
  (REQ-P4K-096); the member route names scmdb as a correction's source once it shows corrections
  (#3100).
- **Item stats beyond blueprints and the item facts:** only the stat base values blueprints need
  (REQ-P4K-030) and the shield, quantum drive, suit and vehicle armour and resource flow facts
  (REQ-P4K-111) are imported.
- **Trade-route calculation and the starmap view** (#2824, #2827, #2828): this spec supplies their
  data basis (starmap objects with positions and visibility, ship cargo); the route calculation and
  the map view are designed there.
- **Features on top of loadouts and paints** (hangar configuration, Erkul import, VerseKit sync;
  #2820, #2821); the fit rule they use is REQ-P4K-103.

### REQ-P4K-049 — the review workspace presents evidence and records explicit catalogue decisions

The admin workspace lists open findings in groups. Logo and generic asset findings can share a
group when their source records share a family and the cases carry no competing linked row.
Reciprocal identity conflicts share a card, with both cases retained. The admin can inspect the
record class, source path and current P4K, UEX and SC Wiki identity evidence in place. The queue
orders groups by the next available action and supports filtering by readiness, kind and reason.
The review list and its group member list each use one list panel for controls and results
(REQ-UI-028).

An available proposal names the target, its identity evidence and its current version. The admin
confirms a single proposal or explicitly selects versioned members of a compatible group. Name
matches alone qualify a record for inspection. Identity writes recheck the candidate and case
under the import and synchronization lock. One stale member rejects the entire selected group.
The case records the resolution and the audit log records the action. Review changes update peers
through the catalogue admin room (REQ-FE-015). An open preview stays available when a refresh
returns the same comparison. A changed comparison requires a fresh preview. The confirmation
control scrolls clear of the bottom navigation on touch devices.

Manufacturer branding records do not supply canonical company fields. Confirmed manufacturer
aliases survive later imports. Manufacturer and item merges retain source identities and catalogue
references. A manufacturer row only UEX created beside the row of its brand that holds the P4K GUID
needs no case: the UEX sync merges it through the same merge (REQ-DATA-045). Ship variant links
preserve the distinct identity of the variant and its base. A ship case whose GUID is the base of
recorded variants offers each ship type holding one of those variants for inspection, so a base
that no ship type holds still names the editions to check instead of being blocked. A confirmed
base repair stays open and waits for a compatible complete import that can rebuild the stored
source data and its dependent catalogue relationships. The administrator can withdraw a pending
repair and review the case again. The repair passes the same checks as the catalogue's own move
(REQ-P4K-051), so an SC Wiki description that differs from the base's does not hold it back.
UEX place and terminal proposals use the resolved place hierarchy. Confirming a parent link updates
candidate eligibility for its children and shops. Resource grouping reviews use the live catalogue
after the P4K sweep.

**Code:** `P4kReviewWorkspaceService`, `P4kReviewActionProvider`,
`AdminP4kReviewWorkspaceController`. **ADR:** [ADR-0377](../adr/0377-review-actions-validate-current-source-identities.md). **Audit:** REQ-P4K-046, REQ-AUDIT-001.
