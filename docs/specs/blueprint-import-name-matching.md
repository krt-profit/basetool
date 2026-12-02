> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-09-26.
> **Owner area:** INV · **Related ADRs:** [ADR-0008](../adr/0008-refinery-extract-json-contract.md)
> (its additive-v1 evolution rule is mirrored by REQ-INV-014),
> [ADR-0033](../adr/0033-scmdb-net-export-and-structural-tag-matching.md) (scmdb.net export +
> structural tag match) · **Plan:** [`SC_WIKI_SYNC_PLAN.md`](../archive/SC_WIKI_SYNC_PLAN.md) (historical)

# Blueprint import — product name matching

## Context & goal

The personal-inventory blueprint feature ([#327](https://github.com/krt-profit/basetool/issues/327))
lets a user own crafting blueprints and import them from the game. The in-game
`"Received Blueprint: <name>"` notification — captured by the SCMDB log-watcher / Basetool
Blueprint Extractor — is matched, by name, against the blueprint **product master**.
`BlueprintProductService` builds that master from `blueprint.output_name`, which
`ScWikiBlueprintSyncService` syncs verbatim from the SC Wiki `/api/blueprints` feed. So the
import only finds a product if the in-game name it sends equals a stored `output_name` — after
both are normalized. This spec governs that name-matching contract, the correction layer that
keeps it working when CIG mislabels a name at the source, and the tolerance rules for the
uploaded export file's envelope.

## Requirements

### REQ-INV-006 — Import matches on the normalized `output_name`

> [!note] The name chain ends at a GUID key (REQ-INV-070, [ADR-0343](../adr/0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md))
> A product's key is its produced item's DataForge GUID (`ProductKeys`), or its normalised name
> while the P4K import has given it none. The match below compares names and resolves to that
> key: a name that names one product is `MATCHED`; a name that names several — recipes of one
> name producing items with different GUIDs — is `SUGGESTED` with every one of them, unless a
> personal or approved alias decides it. The member's pick applies to that member's imports.

The blueprint import and product search match the in-game/log product name against the master
list of `blueprint.output_name`s, comparing both sides through the single
`BlueprintNameNormalizer` (trim, collapse internal whitespace, fold Unicode quote/apostrophe
glyphs to ASCII, lowercase). Normalization is conservative — it must not strip punctuation
wholesale, which could collide genuinely distinct products. The master product list is built
from `output_name` (not the resolved `output_item`/`game_item` name), so a blueprint whose
`output_name` is wrong cannot be matched under its true name.

**Acceptance**

- [ ] Search and import normalize names through `BlueprintNameNormalizer` before comparing.
- [ ] The product master is grouped by the normalized `output_name`.
- [ ] Casing / surrounding & internal whitespace / quote-glyph differences do not defeat a match.

**Enforced by:** `BlueprintNameNormalizerTest`, `BlueprintProductServiceTest` · **Code:**
`BlueprintNameNormalizer`, `BlueprintProductService`, `ScWikiBlueprintSyncService` · **Issues:**
[#327](https://github.com/krt-profit/basetool/issues/327)

### REQ-INV-047 — Curated, guarded, self-healing correction of CIG-mislabeled `output_name`s

> **Renumbered 2026-09-22:** this requirement was `REQ-INV-007` until 2026-09-22; that id also named the personal-marker rebooking (Umbuchung) in [`inventory-lager.md`](inventory-lager.md), which keeps it.

Some blueprints carry a wrong English `output_name` because CIG's game data (`Data.p4k`) has a
mislabeled localization string; the SC Wiki mirrors it faithfully and the basetool copies it, so
the correct in-game name exists under no entry and the import can only fuzzy-suggest a wrong
piece. The sync applies a curated correction layer — a small, immutable, developer-maintained
code map (`BlueprintOutputNameOverrides`) keyed on the structurally-correct `scwiki_key`, each
entry `(expectedWrongName, correctedName)` — immediately before persisting `output_name`. The
correction is:

- **Guarded:** it fires only when the incoming `output_name`, normalized via
  `BlueprintNameNormalizer`, equals the equally-normalized `expectedWrongName` for that key.
  Otherwise the upstream value passes through unchanged.
- **Self-healing:** once CIG (or the Wiki) fixes or changes the string the guard stops matching
  and upstream wins automatically — the override never overwrites a name it does not recognise,
  so it cannot silently go stale.
- **Observable when obsolete:** when a registered override's `scwiki_key` is present in the feed
  this run but its `expectedWrongName` no longer matches (so the override did not fire), the sync
  emits a `SyncEventType.BLUEPRINT_NAME_OVERRIDE_OBSOLETE` event so an operator removes the entry.

The SC Wiki sync applies the correction when it supplies `output_name`, including when the P4K
left a gap. It preserves the resolved item's name. On P4K APPLY, the resolved produced item's
catalogue name takes precedence as specified by [REQ-P4K-027](p4k-catalogue.md#req-p4k-027--the-p4k-leads-every-recipe-attribute-and-the-sc-wiki-blueprint-sync-fills-gaps).
The two curated entries are:

|                  `scwiki_key`                   | wrong `output_name` | corrected (in-game) name |
|-------------------------------------------------|---------------------|--------------------------|
| `BP_CRAFT_qrt_specialist_heavy_arms_01_01_13`   | `Antium Helmet Jet` | `Antium Arms Maroon`     |
| `BP_CRAFT_qrt_specialist_heavy_helmet_01_01_12` | `Antium Core Jet`   | `Antium Helmet Jet`      |

A DB-backed, admin-managed table is an explicit non-goal: this is a small, developer-curated set
of known upstream bugs that need the correct name in code review, not a runtime-editable list.

**Acceptance**

- [ ] The correction fires (stores `correctedName`) when the registered wrong name is present.
- [ ] It passes the upstream value through when CIG fixed/changed the name (different/correct
  incoming name) and for any unregistered `scwiki_key`.
- [ ] The guard is normalization-insensitive (differing case/spacing still corrects).
- [ ] A `BLUEPRINT_NAME_OVERRIDE_OBSOLETE` event is emitted when a registered key is seen but its
  wrong name is gone.
- [ ] The two seed entries above are present.

**Enforced by:** `BlueprintOutputNameOverridesTest`, `ScWikiBlueprintSyncServiceTest`,
`P4kBlueprintImportTest` · **Code:** `BlueprintOutputNameOverrides`,
`ScWikiBlueprintSyncService.upsertBlueprintWithinTransaction`, `P4kBlueprintReconciler` · **Issues:**
[#327](https://github.com/krt-profit/basetool/issues/327)

### REQ-INV-014 — Tolerant export-envelope parsing (additive v1 evolution)

The import accepts **five** upload shapes: a bare JSON array of entries, the SCMDB log-watcher
document, the Basetool Blueprint Extractor `BlueprintExport` document (`schemaVersion` 1), the
[scmdb.net](https://scmdb.net) profile / tracking export (`version` 3), and the exchange's
`basetool.blueprints` envelope (`formatVersion` 1.0, REQ-XCH-019). The envelope is recognised by its
`format`, previewed as the exchange's blueprint draft is — each `items[].ref` resolved as
`catalog/resolve` resolves it — and refused with `400` when it breaks its shape (at most 2000 items,
every item with a `ref`); `generator`, `generatedAt`, `provenance` and `extensions` are ignored
(owner decision 2026-09-27). `formatVersion` may be absent; when present it must be a `1.x`:
every minor of major 1 is read as 1.0, a well-formed version of another major is refused with the
localised message `error.personalBlueprint.formatVersionUnsupported`, and a malformed one as a
broken envelope (owner decision 2026-09-28, REQ-XCH-019). *Until 2026-09-28 the field was ignored
and any `<major>.<minor>` read as 1.0.*
Every upload is at most 8 MiB: the frontend proxy (`PersonalBlueprintImportProxyController`) and
`BlueprintExportParser` refuse a larger file before reading it.

**Who can teach an import name.** An unambiguous name from the verified P4K or SC Wiki catalogue
resolves for all members. When a spelling is unknown or ambiguous, the import first checks the
owner's personal choice, then the global alias. Applying a choice saves it for that owner
immediately. A name supplied alongside a valid tag in an upload has the same scope.

Catalogue administrators review proposals under `/admin/blueprint-alias-reviews`. The queue
shows who submitted the proposal (including an administrator importing on a member’s behalf), the
proposed product and the number of distinct owners using that mapping. A legacy or deleted
submitter is shown as unknown. An anonymised handle displays the localised erasure label.
Merging accounts carries the personal choices to the survivor;
its own choice wins when both accounts mapped the same spelling. Approval
publishes the proposed product. Retargeting publishes the selected catalogue product. Rejection
closes the proposal. Each decision checks the version reviewed and writes a Blueprint audit event.
Review decisions preserve personal choices. Older member-created aliases enter review and keep
their personal effect where their owner can be identified. Curated system aliases retain global
scope. See [ADR-0431](../adr/0431-global-blueprint-aliases-require-catalogue-evidence-or-review.md).

**The matching work of one import is bounded.** File size and entry count do not bound the CPU
the fuzzy search spends, so two further limits apply:

- **Name length.** `BlueprintExportParser` refuses a file in which a kept entry's trimmed product
  name is longer than 255 characters (`MAX_NAME_LENGTH`, the width of `blueprint.output_name` and
  `blueprint_external_alias.external_name`: such a name can neither name a product nor be learned
  as an alias) with `400` and the localised `error.personalBlueprint.import.nameTooLong`, before
  the catalogue is read. The envelope's names are capped at 200 characters by its own schema
  (REQ-XCH-019).
- **Fuzzy lookups.** One preview runs the fuzzy search for at most 500 entries
  (`BlueprintImportService.MAX_FUZZY_LOOKUPS_PER_IMPORT`), in file order — well above the names a
  real export leaves to the search, well below the 20 000 entries a file may hold, each of which
  would otherwise scan the whole catalogue. A later entry that the tag, exact-name, alias and
  untagged steps leave open is `UNMATCHED` without suggestions: it stays in the preview under
  „Nicht zugeordnet", where the member picks the product with the search, and the preview
  succeeds — nothing is dropped. A preview that hits the budget counts once in
  `basetool_blueprint_import_fuzzy_budget_exhausted_total` (REQ-OBS-011). `catalog/resolve`
  (REQ-XCH-012) runs the same chain without a budget; its requests are capped at 500 references.

The fuzzy search computes each product's name key once per preview and skips the edit distance
where the length ceiling shows it cannot change the outcome (`FuzzyNameMatcher`), so it suggests
exactly what a full scan suggests. No candidate is dropped by length alone, because the token-set
score does not depend on it.

**Every refusal tells the member why, in their language** (owner decision 2026-09-28). Each
refusal of the preview carries a localised `detail` from `error.personalBlueprint.*` (backend:
empty, too large, not JSON or an entry of the wrong shape, no blueprint list, too many entries, a
name that is too long, a broken envelope, another `formatVersion` major) or
`personalInventory.blueprints.import.error.*` (the frontend proxy's own empty and too-large checks).
Both proxies — the member's `/personal-inventory/blueprints/import/*` and the admin's
`/admin/personal-blueprints/{sub}/import/*` — relay a backend refusal of the preview and of the
apply as `application/problem+json` with its status, `code`, `detail` and
`correlationId` (`BackendErrorResponses`), and the page's `krtFetch` call shows that `detail` in
its error toast, the generic „Import fehlgeschlagen." only when there is none. *Until 2026-09-28
the page showed the generic toast for every refusal and the proxies answered a backend refusal
with the frontend's generic status text.* In every document form only
the top-level `blueprints` array is consumed; every other envelope field is tolerated and ignored
(`@JsonIgnoreProperties(ignoreUnknown = true)` on `BlueprintExportFileDto`). The extractor evolves
its export contract additively within schema version 1 — the same rule ADR-0008 fixes for the
refinery extract (precedent: `capturedAt` on `sourceImages`, 2026-06-11) — so new nullable envelope
fields appear without a version bump and must never break the import.

One such extractor field is `additionalSourceFolders` (`List<String>`, nullable, default `null`):
the extra game-channel folders the extractor scanned beside its primary `sourceFolder`
(the `HOTFIX` sibling of a picked `LIVE`, and since extractor 2026-09-26 also the `LIVE` sibling of
a picked `HOTFIX`). Because the extractor encodes defaults, the key is
always present in its exports — as JSON `null` when only the primary folder was scanned. The
field is mirrored on `BlueprintExportFileDto` for contract explicitness but is provenance only;
the import does not consume it.

The extractor also added a per-entry `localizationKey` (`String`, nullable): set only when the game
wrote a raw localisation key instead of a name, in which case the extractor has already replaced
`productName` with that key's value from the member's installed `global.ini`. The entry DTO ignores
unknown fields (`@JsonIgnoreProperties(ignoreUnknown = true)` on `BlueprintExportEntryDto`), so the
import tolerates it and does not read it.

The **scmdb.net export** is a manually-curated checklist rather than a `Game.log` capture, so its
`blueprints` entries differ from the watcher / extractor shape and the parser adapts to them at the
entry level (`BlueprintExportEntryDto`):

- the product name is under **`name`**, read as an alias of the watcher/extractor `productName` key
  (Jackson `@JsonAlias({"name"})`);
- a **`completed`** flag is present; an entry with `completed == false` is a not-yet-unlocked
  placeholder and is **skipped** before resolution. A `null` flag (watcher / extractor exports list
  only acquired blueprints) and `true` both count as owned;
- a structural **`tag`** (the DataForge blueprint key) drives the tag match (REQ-INV-019), and the
  parse de-duplication itself keys on this `tag` when present (else on the trimmed product name), so
  two distinct blueprints scmdb.net displays under one name never collapse into one (REQ-INV-019);
- there is **no acquisition timestamp** (`suggestedAcquiredAt` stays `null`); the sibling top-level
  `missions` array, `profile`, `url`, and `favorite` are all ignored.

**Acceptance**

- [x] Bare-array, SCMDB-document, Extractor-document, and scmdb.net-document uploads all parse.
  *`BlueprintImportServiceTest#preview_acceptsBareArrayForm`,
  `#preview_acceptsFullScmdbWatcherDocumentShape`, `#preview_acceptsBpExtractorReceivedAtFormat`,
  `#preview_acceptsFullScmdbNetProfileExportIgnoringMissions`.*
- [x] An Extractor export with `additionalSourceFolders` populated, explicitly `null`, or absent
  (older extractor version) imports identically.
  *`#preview_acceptsBpExtractorWithAdditionalSourceFolders`,
  `#preview_acceptsBpExtractorWithNullAdditionalSourceFolders`,
  `#preview_acceptsBpExtractorReceivedAtFormat` (absent).*
- [x] An scmdb.net entry naming the product under `name` resolves the same product as `productName`.
  *`#preview_acceptsScmdbNetNameAlias`.*
- [x] An scmdb.net entry with `completed == false` is dropped; `true` / absent is kept.
  *`#preview_skipsNotCompletedScmdbNetEntries`, `#preview_acceptsScmdbNetNameAlias` (absent).*
- [x] The scmdb.net `missions` array, `profile`, `url`, and `favorite` never affect the import.
  *`#preview_acceptsFullScmdbNetProfileExportIgnoringMissions`.*
- [x] Unknown envelope fields never fail the parse. *`#preview_acceptsFullScmdbWatcherDocumentShape`,
  `#preview_acceptsBpExtractorReceivedAtFormat` (envelope fields the DTO does not declare).*
- [x] The `basetool.blueprints` envelope is previewed like the exchange's draft, the older exports
  still import, a broken envelope is refused with a localised detail, any `formatVersion` `1.x` is
  read and another major refused.
  *`ExchangeDraftControllerTest#theWebImportReadsTheEnvelopeAndStillTheOldExport`.*
- [x] A refused import reaches the page with its localised detail: the backend resolves its
  refusals to messages, and both proxies relay them as `problem+json` or answer their own checks
  with one (`ExchangeDraftControllerTest`, `PersonalBlueprintImportProxyControllerTest`,
  `AdminPersonalBlueprintsControllerTest`, `RelayedBackendStatusMvcTest`).
- [x] An upload that is not JSON, or holds an entry of the wrong shape, is refused as unreadable
  (`400`) and logged by class, position and property path, never with its content (REQ-OBS-001).
  *`BlueprintExportParserTest`.*
- [x] A trimmed name longer than 255 characters is refused with its localised detail before the
  catalogue is read; a trimmed name of 255 characters imports.
  *`BlueprintImportServiceTest#preview_aTooLongNameIsRefusedBeforeTheCatalogueIsRead`,
  `#preview_aTrimmedNameOfTheFullColumnWidthIsPreviewed`.*
- [x] A preview runs at most 500 fuzzy lookups against any catalogue size; the later entries are
  `UNMATCHED` without suggestions, the preview succeeds and the exhaustion is counted once.
  *`#preview_fuzzyLookupsStopAtTheBudgetAndTheLaterNamesStayUnmatched`,
  `#preview_withinTheBudgetEveryUnknownNameIsSearchedAndNothingIsCounted`.*
- [x] Skipping the edit distance by its length ceiling leaves every ranking unchanged.
  *`FuzzyNameMatcherTest#topMatches_ranksExactlyAsTheUnboundedScore`.*

**Enforced by:** `BlueprintImportServiceTest` (`preview_acceptsBareArrayForm`,
`preview_acceptsFullScmdbWatcherDocumentShape`, `preview_acceptsBpExtractorReceivedAtFormat`,
`preview_acceptsBpExtractorWithAdditionalSourceFolders`,
`preview_acceptsBpExtractorWithNullAdditionalSourceFolders`, `preview_acceptsScmdbNetNameAlias`,
`preview_acceptsFullScmdbNetProfileExportIgnoringMissions`, `preview_skipsNotCompletedScmdbNetEntries`,
`preview_acceptsBareArrayOfScmdbNetEntries`, the name-length and fuzzy-budget tests above),
`FuzzyNameMatcherTest`, `ExchangeDraftControllerTest`
(`theWebImportReadsTheEnvelopeAndStillTheOldExport`), `BlueprintExportParserTest` · **Code:**
`BlueprintExportFileDto`,
`BlueprintExportEntryDto`, `BlueprintExportParser#parse` (called from `BlueprintImportService`),
`BlueprintUploadPreviewService` (the envelope), `BlueprintImportService#previewEntries`,
`BlueprintFuzzySearch`, `kernel/FuzzyNameMatcher`, `blueprint/api/BlueprintMetricNames` ·
**Issues:**
[#327](https://github.com/krt-profit/basetool/issues/327)

### REQ-INV-015 — Variant family key (cosmetic-variant grouping)

Two features that count blueprint ownership across members — the item-order coverage view
(`REQ-ORDERS-015`) and the org-unit availability overview (`REQ-INV-012`) — group a base item and
its **cosmetic variants** into one craftable *family*, so owning any family member counts. The
grouping is **name-based** (the catalog's `game_item.is_base_variant` / `class_name` are nullable,
ship dark by default, and unreachable from a `PersonalBlueprint`, which is keyed by `product_key`
string only), via a single `BlueprintVariantFamilyResolver.familyKey(name)` both sides call:

- A cosmetic variant is the base name with a **quoted nickname** spliced in (`Fresnel Energy LMG` →
  `Fresnel "Molten" Energy LMG`; `Novian Crossbow` → `Novian "Wildshot" Crossbow`). The family key is
  the `BlueprintNameNormalizer`-normalized name with every ASCII double-quoted span removed and
  whitespace re-collapsed — so all family members reduce to the same key. The rule is **conservative**:
  it keeps the full unquoted residue (incl. the weapon-type word like `Rifle`/`SMG`/`Crossbow`), which
  prevents cross-family collisions (`Sawtooth "Sirocco" Combat Knife` ≠ a `Karna` rifle) and leaves
  genuinely distinct unquoted products distinct (ship sub-models `Aurora MR` vs `Aurora LN`).
- **Magazines are never variants.** A name detected as an ammo container — a `(NNN cap)` capacity
  parenthetical (a digit run + the whole word `cap`), or the standalone noun `magazine` / `battery` /
  `ammo box` — gets an **atomic** family key that can only equal an identical magazine. It folds into
  no weapon family, and two capacities of the "same" magazine stay distinct.
- A small, curated, guarded/self-healing **alias map** (`BlueprintVariantAliasOverrides`, mirroring
  `BlueprintOutputNameOverrides`, `REQ-INV-047`) canonicalizes the residual same-line cases the
  structural rule cannot merge — base-name spelling drift (`Pulse "Blacklist" Pistol` → `pulse pistol`
  folded onto `pulse laser pistol`) and confirmed unquoted sub-models (`Salvo Esteban Frag Pistol`,
  `Model II Arclight`). Each entry is a deliberate game-domain judgement; a non-matching key is a no-op.

**Acceptance**

- [ ] `familyKey(base) == familyKey(variant)` for every quoted-nickname cosmetic variant, in both
  directions, surviving the normalizer (case, spacing, curly quotes, apostrophes inside the nickname).
- [ ] A magazine's family key is atomic and never equals its weapon's; the `cap` test never matches a
  substring (`capacitor`/`capstone`) nor a non-capacity parenthetical (`(Modified)`).
- [ ] Genuinely distinct unquoted products (ship sub-models, cross-family names) do not merge.
- [ ] A registered alias canonicalizes; an unregistered key passes through unchanged.

**Enforced by:** `BlueprintVariantFamilyResolverTest`, `BlueprintVariantAliasOverridesTest` ·
**Code:** `BlueprintVariantFamilyResolver`, `BlueprintVariantAliasOverrides` · **Issues:** —

### REQ-INV-019 — Structural tag match for the scmdb.net export

> [!note] The tag match ends at a GUID key (REQ-INV-070, [ADR-0343](../adr/0343-a-personal-blueprint-is-keyed-by-its-produced-items-guid.md))
> The `scwiki_key → product_key` index maps to the product key, the produced item's DataForge
> GUID where the P4K import stored one.

The scmdb.net export uniquely carries, per blueprint, the **DataForge blueprint key** under `tag`
(e.g. `BP_CRAFT_behr_rifle_ballistic_02_civilian`). That key is the same identifier the basetool
stores as `blueprint.scwiki_key` and already matches against in the P4K import
(`findFirstByScwikiKeyOrderByScwikiUuidAsc`). The blueprint import therefore resolves an entry's
`tag` **first**, before the name chain (REQ-INV-006): `BlueprintProductService.scwikiKeyToProductKeyIndex()`
builds a `scwiki_key → product_key` index over all active recipes, and a tag that maps to a known
product short-circuits to a `MATCHED` resolution carrying that product. On any miss the entry falls
through to the existing exact → alias → fuzzy name chain unchanged, so the tag step is **strictly
additive** and never regresses an import. The index is built lazily — only when at least one parsed
entry carries a `tag` — so the watcher / extractor / bare-array imports do not pay for it.

The match is deliberately robust and conservative:

- **Case-insensitive.** The Wiki keeps the DataForge key in CamelCase (`BP_CRAFT_AMRS_LaserCannon_S1`)
  while scmdb.net lower-cases it; the index and the lookup both fold to lower case (`Locale.ROOT`).
- **Unambiguous-only.** `scwiki_key` is not UNIQUE; if one key maps to two recipes with **diverging**
  output names (hence diverging product keys) it is **excluded** from the index, so the tag match
  never silently picks an arbitrary product — that entry falls back to the name chain.
- **De-duplication keys on the tag.** Because a tag identifies a blueprint structurally, the parse
  de-duplicates by `tag` when present (else by name). Two **distinct** blueprints scmdb.net displays
  under one name — e.g. a genuine piece and a CIG-mislabeled one both shown as `Antium Core Jet`
  (REQ-INV-047) — therefore stay separate and each resolves via its own tag, instead of collapsing
  by name and importing only one of the two owned products.
- **Immune to the name-mislabel problem.** Because the tag identifies the blueprint structurally, an
  entry still resolves correctly even when the blueprint's `output_name` is one of the CIG-mislabeled
  names REQ-INV-047 has to correct, or a cosmetic-variant spelling the name match would only
  fuzzy-suggest.
- **Self-healing for future name imports.** A tag-resolved entry whose `name` does not normalize to
  the catalogue spelling learns a personal alias on apply, so that member's next name-only import
  can resolve it.

The tag match reuses the `MATCHED` status (it *is* an automatic match); no new status enum value and
no API/`openapi.json` change are introduced.

**Acceptance**

- [ ] An scmdb.net entry whose `tag` is in the index resolves to that product even when its `name`
  would not match any product.
- [ ] The tag match is case-insensitive (CamelCase Wiki key vs lower-cased scmdb.net tag).
- [ ] A `tag` absent from the index (unsynced or ambiguous blueprint) falls back to the name chain
  without error.
- [ ] A `scwiki_key` shared by two recipes with different output names is excluded from the index.
- [ ] Two scmdb.net entries sharing a display name but carrying different tags stay separate and each
  resolves via its own tag (no name-collapse).
- [ ] Watcher / extractor exports (no `tag`) are unaffected — the step is a no-op for them.

**Enforced by:** `BlueprintImportServiceTest` (`preview_matchesByTagWhenNameWouldNotMatch`,
`preview_tagMatchIsCaseInsensitive`, `preview_tagMissFallsBackToNameChain`,
`preview_keepsDistinctTagsUnderSameName`, plus `preview_acceptsBpExtractorReceivedAtFormat` for the
tag-less no-op), `BlueprintProductServiceTest`
(`scwikiKeyToProductKeyIndex_mapsLowercasedKeyToProductKey`,
`scwikiKeyToProductKeyIndex_excludesAmbiguousKeys`) · **Code:**
`BlueprintProductService#scwikiKeyToProductKeyIndex`, `BlueprintImportService#resolveViaTag`,
`BlueprintExportParser#parse` (tag-vs-name de-duplication) · **ADR:**
[ADR-0033](../adr/0033-scmdb-net-export-and-structural-tag-matching.md)

### REQ-INV-020 — Case-insensitive blueprint-alias uniqueness

A source and case-folded external spelling identify at most one global mapping and one personal
mapping per member. Case variants in the same apply request count once. Members can choose
different products for the same spelling. A repeat choice of the same product is idempotent.
A changed personal choice returns to the review queue.

**Acceptance**

- [ ] The database rejects duplicate global mappings and duplicate personal mappings within one
  member's scope, including case variants.
- [ ] Two members can use different personal mappings for the same spelling. Approving,
  rejecting or retargeting a proposal preserves those choices.
- [ ] Direct catalogue matches take precedence over either kind of alias.

**Enforced by:** `BlueprintImportServiceTest`, `V127MigrationTest`.

### REQ-INV-021 — Localised client names: seeded aliases for the German capacity suffix

The SC Extractor reads blueprint notifications from **localised** Star Citizen clients, so
`productName` can arrive spelled the way a non-English client renders it. The German community
translation keeps the base item name in English and translates only the parenthetical capacity unit:

```
S71 Rifle Magazine (30 cap)      ← English client
S71 Rifle Magazine (30 Schuss)   ← German client
```

`blueprint_external_alias` rows mapping the German spelling onto the English catalogue product are
**seeded** for every active craftable whose `output_name` carries a `(N cap)` suffix.

*Why seed rather than match at runtime:* `productName` is written byte-verbatim from the game log on
purpose — it **is** the key this chain resolves on — so the extractor must not fold the suffix
itself; that would invent a name the game never wrote and would diverge from what the user sees
in-game. Equally, `BlueprintNameNormalizer` must stay conservative (REQ-INV-006): folding a unit word
inside parentheses would be a per-language word list bolted onto a class whose whole value is that it
only touches whitespace, quote glyphs and case. The alias table is the documented place for a curated
cross-reference, and using it needs no change to the fixed resolution chain.

*Derivation, not a hand-written list:* the German spelling is produced from the local catalogue by
rewriting the suffix, and `product_key` is computed exactly as `BlueprintNameNormalizer` does. The
seed therefore cannot drift from a hand-copied name and covers every `(N cap)` craftable present at
migration time, not merely those observed in a sample corpus.

*`source_system` stays `SCMDB`*, deliberately not a new localisation-specific value:
`BlueprintImportService` hardcodes `SOURCE = BlueprintExternalAliasSource.SCMDB` for its lookup, so
any other value would produce rows the import never queries. The name genuinely is an SCMDB-format
log-export name — the German rendering of one.

**This is a convenience, not a correctness fix.** Without it nothing breaks: the extractor export
carries no structural `tag` (REQ-INV-019 is a no-op for it), the exact match misses, and the fuzzy
matcher resolves these names well above threshold with the correct product at rank 1. The seed
removes a one-time manual pass that would otherwise land on exactly the users localisation support
just enabled, and that reads like the tool failing to recognise ordinary ammunition.

**Known limit, accepted:** the seed is one-shot. Ammo added by a later SC-Wiki sync gets no alias and
falls back to the fuzzy matcher — the same outcome as before the seed, for one item instead of
thirteen. The reserved `system` provenance marks these catalogue-derived rows as global when inserted. A rerun of the statement is safe and idempotent.

A genuinely different translated name (not just the suffix) is **out of scope**: it scores below
threshold, the matcher correctly declines to suggest, and the user resolves it once — which the
alias-learning path then persists for that member (REQ-INV-014).

**Acceptance**

- [ ] A German `(N Schuss)` name resolves to the English catalogue product via the alias step, with
  `product_key` identical to `BlueprintNameNormalizer`'s output for the English name.
- [ ] Both the `(N cap)` and `(N Cap)` spellings the English catalogue itself uses are covered.
- [ ] Several catalogue variants of one product yield exactly one alias row.
- [ ] Products without a capacity suffix and soft-deleted rows are skipped.
- [ ] The seed is idempotent and never overwrites an approved global alias or a member's personal choice for the same
  spelling.
- [ ] A German spelling the seed did not cover is still offered by the fuzzy matcher at rank 1.

**Enforced by:** `V228GermanAmmoAliasSeedMigrationTest` (executes the shipped migration file against
fixtures — derivation, case variants, one-row-per-product, skip rules, idempotency, curated-alias
precedence), `FuzzyNameMatcherTest#topMatches_stillCatchesAGermanCapacitySuffixTheV228SeedDidNotCover`
· **Code:**
[`V228__seed_german_ammo_capacity_blueprint_aliases.sql`](../../backend/src/main/resources/db/migration/V228__seed_german_ammo_capacity_blueprint_aliases.sql),
`BlueprintImportService#resolveViaAlias` (unchanged) · **Issue:** [#1485](https://github.com/krt-profit/basetool/issues/1485)

### REQ-INV-050 — Localisation-pack class tags are removed before a second name attempt

Community localisation packs replace the game's `global.ini` and write an item's class, size and
grade **into its name**; the vanilla game never does (its English `global.ini` in `Data.p4k` has no
such tag on any of 9,615 `item_Name…` values, checked 2026-09-26). The name the extractor exports is
therefore pack-dependent — `Cirrus` arrives as `Sth/2/C Cirrus` (MrKraken's StarStrings, 23 of 177
distinct names in the owner's own log corpus), `[STH-S2-C] Cirrus` (a „Smart Citizen" English pack)
or `Cirrus (S2 C Stealth)` (the German pack) — and the exact match misses.

When the tag, exact-name and alias steps all miss, `BlueprintImportService#resolve` removes **one**
leading and **one** trailing pack tag (`BlueprintPackTags`) and repeats the exact-name and alias
steps on the rest. A hit is `MATCHED` (or `MATCHED_BY_ALIAS`); the entry keeps its external name. A
miss runs the fuzzy matcher on the untagged name. `BlueprintNameNormalizer` is **not** widened
(REQ-INV-006): stored `product_key`s stay exactly as they are.

The shapes are a **closed list**, each taken from a real pack file, never guessed:

| Shape | Example | Source |
| --- | --- | --- |
| `Xxx/n/G ` prefix, class `Civ/Mil/Ind/Sth/Cmp` | `Sth/2/C Cirrus` | StarStrings; the extractor's own corpus |
| `[XXX-Sn-G] ` prefix, class as above or `BRK` | `[STH-S2-C] Cirrus` | „Smart Citizen" English pack |
| `[E-Sn] ` / `[P-Sn] ` / `[B-Sn] ` / `[D-Sn] ` / `[IR-Sn] ` / `[EM-Sn] ` / `[CS-Sn] ` prefix, and `[E] ` / `[P] ` / `[B] ` / `[D] ` / `[Sn] ` | `[E-S1] Omnisky III Cannon` | the same pack |
| ` (Xxx/n/G)` suffix | `Citadel (Ind/2/B)` | VerseKit's name injection and the SC Deutsch Launcher, per VerseKit's source |
| ` (Sn G Civilian/Military/Industrial/Stealth/Competition)` suffix | `Cirrus (S2 C Stealth)` | German pack (SC Deutsch Launcher) |

CIG's own placeholders (`[PH] …`) and genuine name parts such as `(30 cap)` or `(TR4)` are not
pack tags and are never removed; a name that would be left empty is not touched.

**Acceptance**

- [ ] A name carrying one of the listed tags resolves to the untagged catalogue product as
  `MATCHED`, and through a learned alias of the untagged name as `MATCHED_BY_ALIAS`.
- [ ] A tagged name with no untagged hit gets fuzzy suggestions computed on the untagged name.
- [ ] Untagged names, `[PH]` placeholders, capacity suffixes and a bare tag are left alone.
- [ ] `BlueprintNameNormalizer` and every stored `product_key` are unchanged.

**Enforced by:** `BlueprintPackTagsTest`, `BlueprintImportServiceTest`
(`preview_matchesAPackTaggedNameByItsUntaggedName`,
`preview_matchesAPackTaggedNameThroughTheAliasOfItsUntaggedName`,
`preview_aTaggedNameWithoutAnUntaggedMatchIsSuggestedFromTheUntaggedName`) · **Code:**
`BlueprintPackTags`, `BlueprintImportService#resolve`

## Out of scope

- Non-suffix localisation differences (a genuinely different translated item name) — below the fuzzy
  threshold by design, resolved once by the user and then persisted by the alias-learning path
  (REQ-INV-021).
- The resolved `output_item` / `game_item` name (the recipe-detail view may still show a wrong
  item name) — a separate concern resolved by `external_uuid`, not by this name-correction layer.
- The fuzzy-suggestion ranking of the import matcher itself (it consumes the corrected master).
- The broader SC Wiki / UEX / P4K catalog-sync mechanics, documented in the historical
  [`SC_WIKI_SYNC_PLAN.md`](../archive/SC_WIKI_SYNC_PLAN.md) and the sync services' Javadoc.

## Open questions

None.
