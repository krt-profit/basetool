# ADR-0457 — An item's own default loadout is stored as a port tree beside the ship's

- **Status:** Accepted
- **Date:** 2026-12-16
- **Deciders:** Repository owner (@greluc) — chose to show the ports of a part on its item page
  from the game files, with the SC Wiki's ports only where the game files have none, and to build
  it now with technical port names until p4kx publishes the port texts (p4kx-org/p4kx#1221)
- **Related:** REQ-P4K-040 · REQ-P4K-101 · REQ-P4K-033 · REQ-P4K-085 ·
  [ADR-0446](0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md) ·
  [ADR-0447](0447-stored-change-digests-share-one-canonical-encoding-in-the-kernel.md)
  ([`p4k-catalogue.md`](../specs/p4k-catalogue.md))

## Context

The `loadouts` dataset of the reduced catalogue holds the default loadout of ships and of items.
The import stores the ship trees (REQ-P4K-040) and skipped the item roots. From p4kx 0.5.3 the
dataset lists every loadout (selection `all`): 9,779 item roots with 67,687 ports on LIVE, among
them the attachments of 434 of 450 personal weapons, the guns of turrets and the slots of missile
racks. The item page shows ports only from the SC Wiki snapshot, which many parts lack.

A port names its display text by localisation key (`displayNameKey`), not by a text id, and the
catalogue's text tables hold only the texts some record names by id: of the display keys of all
loadout ports, ships' and items', 6,748 resolve and 106,261 do not.

## Decision

1. **Each item's own default loadout is stored as a port tree per item**, in
   `game_item_loadout_port` and `game_item_loadout_digest` (`V510`), beside the ship tables. Both
   port tables share their columns through one mapped superclass (`LoadoutPortColumns`), and one
   pass class (`LoadoutTrees`) builds, digests, writes and sweeps both, so ship trees keep their
   digests unchanged and the item trees follow the same rules.
2. **An item port also stores its display name** in English and German, resolved at import from
   the catalogue's texts by key, case-insensitively, and marked `@GameText` (REQ-P4K-033). A
   resolved name's origin joins the port's (REQ-P4K-085), and the names enter the item tree's
   digest, so a changed text rewrites the tree. A key without a text stores no name; the page
   shows the port's technical name until p4kx publishes the port texts.
3. **The item trees are swept only while every loadout is listed** (completeness key
   `itemLoadouts`, the `loadouts` dataset with selection `all`): the selection
   `shipAndVehicleRoots` stays complete for the ship trees but leaves out the item roots.
4. **The item page prefers the game files.** It shows the stored ports that take an item type and
   are not flagged `invisible`, with their sizes, types, the `uneditable` flag and the factory
   occupant, and hides the SC Wiki's ports when it has them; without stored ports it shows the
   Wiki's as before.
5. **An item merge keeps the trees**: a port holding the retired item holds the survivor and its
   tree's digest is dropped, and the retired item's own tree moves to a survivor without one.

## Consequences

- An item's factory equipment is visible for every item the game files describe, without a Wiki
  snapshot.
- The first APPLY of a 0.5.3 catalogue writes about ten thousand item trees; later runs rewrite
  only changed ones.
- Until p4kx publishes the port texts, most port names on the page are technical names.
- Racks rarely name their missiles in the game files; their ports show as empty from the factory.

## Amendment 1 (2026-12-17) — the port texts arrive, and ship ports are named too

p4kx 0.5.3 publishes the text of every loadout port's `displayNameKey`, of ship and item roots at
every depth, in `texts.gameTexts` (p4kx-org/p4kx#1221); English and German are published each where
the game has them, so a German text may be missing. The key lookup of decision 2 needs no change:
with such a catalogue it resolves nearly every port name, and the item page shows the technical
name only where the game has no text.

- **Ship ports store their display names as well**, in `display_name_en` and `display_name_de` of
  `ship_type_loadout_port` (`V513`). The columns move into `LoadoutPortColumns`, and `LoadoutTrees`
  resolves them for both kinds, so the item pass no longer adds anything of its own.
- **Both kinds share one digest form**, the shared values plus the display names. The item trees'
  digests stay as they are; every ship tree's digest changes once, so the first APPLY after `V513`
  rewrites every listed ship tree and fills the names.
- The ship loadout read (REQ-P4K-103) returns each port's display names; a German name that the
  game lacks is `null`, and a consumer falls back to the English one as the item page does.

The consequence "until p4kx publishes the port texts, most port names on the page are technical
names" ends with the first APPLY of a 0.5.3 catalogue.
