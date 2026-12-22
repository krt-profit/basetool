# What VerseKit stores and shows for loadouts

> **Doc type:** Research note — a snapshot of findings, not a spec and not a decision. Collected
> 2026-12-22 for [#4320](https://github.com/krt-profit/basetool/issues/4320).
>
> **Read:** the public repository [Xharig/VerseKit](https://github.com/Xharig/VerseKit) at
> [`2e8a01f`][vk], which is both `main` and the release v5.12.1 (2026-12-21). The code was read, not
> built or run.

## 1. Answer

- **The 2026-10-22 model is built and released, locally.** Since v5.0.0 (2026-11-02) VerseKit keeps
  several named loadouts per ship, one `active`, as deviations from the default loadout, keyed by
  `portPath`. Its JSON has the agreed field names.
- **The 2026-11-14 amendment is not built.** Quality is keyed by the recipe slot's *displayed
  English name*: neither the new position key nor, strictly, the debugName of 2026-10-22. No code
  mentions a tier index, slot path or formula version.
- **There is no Erkul loadout import.** VerseKit reads Erkul's ship and part files as a fallback
  for slot data. Nothing calls the share API or accepts a share link.
- **There is no loadout sync.** The hangar sync sends no loadout, paint or power data, and the
  exchange contract has no field for them.
- **There is no ship calculator.** Values by quality exist per item, on the crafting page, and are
  not connected to the quality stored in a loadout. Only the mining check computes from a loadout.
- **Paint and power are placeholders.** The page stores a chosen paint as an ordinary slot, not as
  `paintItemGuid`. No page writes or shows the power block.
- **Nothing is waiting on a branch.** The only other public branch is a download counter.

A changed Basetool model therefore breaks no wire format. It costs VerseKit a migration of locally
stored files, and the quality key needs that migration anyway.

## 2. Agreed model and sources

| Decision | Where |
|---|---|
| Loadout model and Erkul import, 2026-10-22 | [#2820][d1] |
| Exchange contract, 2026-10-22 | [#2821][d2] |
| Amendment: quality key and formula, 2026-11-14 | [#2821][d3] |
| VerseKit: "We'll build the quality key and the formula contract on our side exactly like this" | [#2821][d4] |
| p4kx formula version 1 | [`catalog-combat-quality.md`][p4kx] |

## 3. What VerseKit stores

The model is [`equipment.rs`][eq]. Each hangar ship and each planned ship holds two things:

- `belegung`, the working plan the pages edit: exact port path → `{ref, name, weg, erledigt}`. `weg`
  is buy or build, `erledigt` is the tick "fitted".
- `ausstattungen`, the list of named loadouts in the agreed form. After each edit the active one is
  rewritten from the plan ([`sync_entry`][sync]).

| Field | Behaviour |
|---|---|
| `name` | required, unique per ship |
| `active` | exactly one; a new, copied or pasted loadout becomes active at once |
| `slots[].portPath` | lower case, joined with `/` |
| `slots[].itemGuid` | empty string means "emptied on purpose" |
| `slots[].acquisition` | `purchased`, `crafted`, `pledge`, `looted`, `unknown`; an unknown word is read as `unknown` |
| `slots[].blueprintGuid` | only kept while the part is `crafted` |
| `slots[].quality` | object, recipe slot name → 0–1000; 500 is not stored; a value out of range makes that loadout unreadable to the model |
| `slots[].corrected` | `{raw, reason}` as two strings |
| `paintItemGuid` | read, kept and written, but no page sets it from the hangar |
| `power` | opaque JSON object, kept as it came |

Keys the model does not know (its comment names version, origin and game state) survive an edit
([`keep_unknown`][keep]). VerseKit never writes them itself, and [`create`][create] copies a loadout
without them.

**Quality key.** The sliders come from the recipe's first tier only, by
[slot name][recipeinfo]. That name is the English localisation; the debugName is a
[fallback, title-cased][slotname]. Two slots with the same name share one value.

**Paint.** `Paints` is one of the ordinary [swappable slot kinds][swappable], so a chosen paint becomes
a `slots[]` entry on the paint port. `paintItemGuid` is only filled from a
[pasted share code][shareread], and a code made by VerseKit from a page-made loadout carries the
paint as a slot too. A paint port with neither a fit rule nor a known factory paint
[offers no choice][paints], because VerseKit reads the archive without the key.

**Patches.** An entry whose port is gone is [marked `verwaist`][tidy] in the plan, kept, and no longer
counted. A `check` function for missing port, wrong fit and wrong blueprint [exists][check], but only
tests call it. The same holds for `resolve`, the full view.

**Sharing.** VerseKit has its own share code `VK1-…` (deflated JSON, base64url) and a text file with
several codes, since v5.2.0. A code carries ship, name, parts and paint. It leaves out acquisition,
blueprint, quality and power ([`equipment_share.rs`][share]). Nothing is uploaded.

## 4. What it reads from Erkul

| Data | Source | Use |
|---|---|---|
| Ship slots and factory parts | [`cdn.erkul.games/LIVE/…`][erkul], raw deflate JSON | only where the local game data lack a ship; also fills a missing fit rule or size of a known port ([`merged`][merged]) |
| Racks, missiles, bombs, paints, components | same | choice lists |
| Ship file | same | parts found in a wreck ([`salvage.rs`][salvage]) |
| Patch differences | same service | page "Changed game values" |

Parts are matched by Erkul's `ref`, which is the game GUID. A ship without a match simply stays
without slots; there is no list of unmatched ships.

An unknown part is reported only when a **VerseKit** code is pasted. The preview lists each unknown
part and an unknown paint before anything is stored ([`arrival_lines`][arrival]); on import they are left out,
so the factory part stays. The stored loadout does not record what was missing.

[#2821][d0] announced an import of Erkul loadouts for VerseKit 5. The code has neither
`api.erkul.games` nor `erkul.games/s/`, and no open issue tracks it.

## 5. What it computes

| Value | Rule | Loadout-aware? |
|---|---|---|
| Item values by quality | linear within a range; deviations from 1 summed per property; additive values rounded half to even, then summed ([`combined`][combined]) | no; quality comes from the crafting page's own sliders, by material |
| Weapon DPS | rate / 60 × damage × launcher multiplier, for the first firing mode ([`dps`][dps]); the crafting table multiplies by pellets | no |
| Weapon range | speed × lifetime | no |
| Rock check | sum of laser power, averaged resistance factors, community formula at 0.36 per kg ([`rock_crack.rs`][rock]) | yes, from the [active plan][mining], including parts not ticked as fitted |
| Shopping list | price or crafting cost and time of the open parts | yes |
| Ship hover values: size, SCM speed, cargo | [factory state][shipvalues] | no |
| Thrust, fuel, quantum range | [factory loadout][tech], for the patch comparison | no |

No sums of alpha, DPS or shield per ship, no power distribution, no cooling, no SCM/NAV modes.

**Against formula version 1**, the core arithmetic agrees. Four differences remain:

1. Only the first tier and the first material option of each slot count. The contract follows the
   selected tier and branch.
2. For a quality outside every range VerseKit takes the last range. The contract takes the first
   range whose upper bound is high enough.
3. Where a weapon has no impact damage, VerseKit uses detonation damage. The contract leaves such a
   mode unsupported.
4. The recipe reader drops cost entries it cannot read, so an index into its list is not the
   original position the contract asks for.

VerseKit pins p4kx [v0.4.2][cargo]. Its maintainer [stays there for now][stay], because a plain bump
to 0.5.2 made the data refresh 6 to 11 times slower. The formula contract describes catalogue schema 3
of a later p4kx.

## 6. Released versions

| Version | Loadout change |
|---|---|
| 5.0.0 (2026-11-02) | model, named loadouts, acquisition, quality sliders |
| 5.2.0 (2026-11-07) | slots from the game data, one line per slot, "Leave empty", share codes |
| 5.2.1 (2026-11-08) | paints and flight blades only for their own ship |
| 5.2.5 (2026-11-08) | gimbals with their guns; entries of missing ports kept but not counted |
| 5.4.0 (2026-11-16) | quality typed as a number |
| 5.6.0 (2026-11-23) | page rearranged, origin shown as a badge |
| 5.11.0 (2026-12-17) | "from erkul.games" shown where Erkul supplied the slots |
| 5.12.1 (2026-12-21) | latest; same model |

The quality key has not changed since v5.0.0. No open issue is about loadouts themselves. Two touch
their data: [#19](https://github.com/Xharig/VerseKit/issues/19) (p4kx migration, slot data) and
[#13](https://github.com/Xharig/VerseKit/issues/13), where VerseKit [wants][catalogue] the catalogue
to replace Erkul and asks for paint and port data. Its [contract copy][contract] is that of Basetool
v1.30.0, before the `ships` and `loadouts` catalogue domains of 2026-12-21.

## 7. Differences from the agreed model

| Agreed | VerseKit v5.12.1 | Weight |
|---|---|---|
| Quality keyed by blueprint + tier + slot position | displayed English slot name, first tier only | **high**: stored values need a migration |
| `paintItemGuid` per loadout | paint chosen in the page is a slot on the paint port | **high**: a sync would send paint as a part |
| `active` = the loadout fitted in the game | also the one being edited; new and pasted ones become active; "fitted" is a tick per part | **high**: `active` does not prove what is fitted |
| Erkul import with unknown items reported | not built | high |
| Shared, versioned formula with test vectors | scmdb-compatible formula, see section 5; no version, no p4kx vectors | medium |
| `version` per loadout | not modelled; an incoming one would be kept unread | medium |
| Game build per loadout | not recorded | medium |
| Origin `manual` / `erkul` + share id / `versekit` | not recorded, also not for pasted codes | medium |
| Stale ports flagged for port, size, type, tags | only a missing port is marked, in the plan, not in the loadout | medium |
| Power block stored | kept as it came; nothing creates it; lost in share codes | low |
| Link to an inventory item or owned blueprint | none | low |
| `blueprintGuid` must produce `itemGuid` | check exists, not called | low |
| Acquisition per slot | lost for a bought, looted or pledged part that equals the factory part, because only deviations are stored | low |
| `corrected: {raw, reason}` | both read as strings; a number or a `{de, en}` reason becomes empty | low |

The lost acquisition follows from the agreed model as much as from the code. The contract should say
whether a factory part may carry an acquisition, and it must accept a `crafted` part that equals the factory
part, which VerseKit stores on purpose.

## 8. If the Basetool's model moves

Inference from the code above, not a statement by VerseKit.

| Change on our side | Effect in VerseKit |
|---|---|
| Quality key: any position-based shape | needed anyway: keep original tier and slot indices when reading recipes, re-key stored values by blueprint; repeated names cannot be split safely |
| One loadout per ship | remove working features and choose which loadout survives; the costliest change |
| `active` split from "fitted in the game" | small: a second marker, or a rule derived from the ticks |
| Full slots instead of deviations | moderate: an unused `resolve` produces the full view, but it returns parts only, without acquisition or quality |
| Different slot key than `portPath` | costly: plan, loadouts, share codes and mining check all use the path |
| More or fewer acquisition values | small: an unknown word already degrades to `unknown`, silently |
| Paint as its own field, as agreed | moderate: move the paint port's entry into `paintItemGuid`, both ways |
| Structured power block, computed by the Basetool | VerseKit can carry it unread; showing or editing it is new work |
| Ship sums | new work on both sides; no VerseKit formula to stay compatible with |
| `version`, origin, build required on write | new fields; `create` must stop copying without them |

## 9. Unknown

- Whether unpublished work exists. Only `main`, tags and the counter branch are public.
- When VerseKit plans the Erkul import, the new quality key or the formula contract. No public issue
  or date says so.
- Whether Erkul's operator has agreed to VerseKit's or our use. The repository credits Erkul and
  records no permission.
- How many players have stored quality values or several loadouts, which decides how much a
  migration matters.

[vk]: https://github.com/Xharig/VerseKit/commit/2e8a01f86ef5802655788ea62d44e3f144961914
[d0]: https://github.com/krt-profit/basetool/issues/2821#issuecomment-6310150683
[d1]: https://github.com/krt-profit/basetool/issues/2820#issuecomment-6334598593
[d2]: https://github.com/krt-profit/basetool/issues/2821#issuecomment-6334598941
[d3]: https://github.com/krt-profit/basetool/issues/2821#issuecomment-6878138700
[d4]: https://github.com/krt-profit/basetool/issues/2821#issuecomment-6886135061
[p4kx]: https://github.com/p4kx-org/p4kx/blob/50894ae62417d4efbdabc123d8694694f54e4f4f/docs/catalog-combat-quality.md
[eq]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/equipment.rs#L18-L214
[sync]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/equipment.rs#L502-L584
[keep]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/equipment.rs#L446-L485
[create]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/equipment.rs#L720-L748
[check]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/equipment.rs#L352-L431
[recipeinfo]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-ui/src/sample.rs#L1493-L1501
[slotname]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-gamedata/src/recipes.rs#L152-L180
[swappable]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/erkul_slots.rs#L51-L83
[paints]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/erkul_slots.rs#L338-L349
[tidy]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/erkul_slots.rs#L648-L717
[share]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/equipment_share.rs#L18-L34
[shareread]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/equipment_share.rs#L309-L325
[arrival]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-ui/src/equipment_box.rs#L1188-L1231
[erkul]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/erkul_fetch.rs#L18-L40
[merged]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/ships.rs#L463-L487
[salvage]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/salvage.rs#L18-L30
[combined]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-gamedata/src/quality.rs#L105-L139
[dps]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-gamedata/src/quality.rs#L140-L198
[rock]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/rock_crack.rs#L18-L46
[mining]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-core/src/mining_gear.rs#L303-L380
[shipvalues]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-gamedata/src/ship_values.rs#L18-L33
[tech]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/crates/versekit-gamedata/src/tech_values.rs#L18-L25
[cargo]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/Cargo.toml#L39
[stay]: https://github.com/Xharig/VerseKit/issues/19#issuecomment-7758988575
[catalogue]: https://github.com/Xharig/VerseKit/issues/13#issuecomment-6722727683
[contract]: https://github.com/Xharig/VerseKit/blob/2e8a01f86ef5802655788ea62d44e3f144961914/tools/basetool-vertrag/README.md
