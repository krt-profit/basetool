# ADR-0448 — The P4K import stores each value's origin, bound to the value by a digest

- **Status:** Accepted
- **Date:** 2026-12-13
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (`REQ-P4K-085`) ·
  [ADR-0446](0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md) (the reduced
  catalogue) · [ADR-0447](0447-stored-change-digests-share-one-canonical-encoding-in-the-kernel.md)
  (the canonical encoding) · #3098 · #3109 · p4kx-org/p4kx#1207

## Context

The reduced catalogue of p4kx 0.5.1 marks every value with `containsEncryptedSource`: whether a
source it was read from is an encrypted archive entry. Where a value may be shown outside the
organisation depends on that (#3109), so the Basetool has to know it per stored value, not per
run.

Most catalogue columns have more than one writer. UEX, the SC Wiki, the material service and the
administrator write `name`, `mass`, `description` and others beside the P4K import. An origin
stored without its value would outlive the value: once another writer replaces a P4K value, the
column would still claim an origin the new value does not have.

## Decision

1. **The reader keeps the marker per value, fail-closed.** A value is `UNENCRYPTED` only when the
   innermost cell holding it states `false`; `true`, `null`, any other marker and a value outside a
   cell read as `ENCRYPTED`. A value built from several cells takes the strictest of them.
2. **A row stores, per column, the origin and a digest of the value it describes**
   (`p4k_value_origins`, jsonb). The digest is the first 16 bytes of the value's SHA-256 under the
   canonical encoding of ADR-0447; an entity counts by its id. A reader asks for the origin of the
   value it holds; a different value has none.
3. **The import attests after its writes.** At the end of each write path, matched or created, it
   attests every column that holds the value the record states, with that value's origin, and
   withdraws every other attestation of the columns it states. A value the P4K confirms keeps its
   origin whichever writer stored it.
4. **A stat value keeps its origin in a plain column.** Only the P4K writes a P4K stat value, so
   `game_item_stat.p4k_value_origin` needs no digest; a database check keeps it beside the source
   `P4K` only.
5. **The kinds follow one at a time.** Items, their stats and manufacturers come first; ships and
   loadouts next, then the starmap, shops, commodities, blueprints and the rest. A kind without
   stored origins counts as `ENCRYPTED`.

## Consequences

- No writer besides the P4K import has to know about origins: its write invalidates the
  attestation by changing the value.
- An origin survives a value that changes back and forth only if the import confirms it again on
  its next APPLY.
- Each attested column costs about 60 bytes of jsonb per row.
- p4kx leaves the marker `null` on every starmap placement and on shop and cargo facts
  (p4kx-org/p4kx#1207); those values read `ENCRYPTED` until p4kx states them.

## Alternatives considered

- **An origin per column without a digest, cleared by every other writer.** Every writer of a
  shared column would have to clear it; one forgotten writer leaves a false origin, and a missing
  clear fails open.
- **One origin per row or per run.** One encrypted value would hide the whole row, and an
  unencrypted run would vouch for values other writers replaced.
- **Copies of each value in `p4k_*` columns with their origin.** The P4K's own columns exist for
  some item attributes only; extending them to every attested column duplicates the row for no
  gain over the digest.

## Amendment 1 (2026-12-13) — ships and loadouts

- **A ship type stores its origins like an item**, in `ship_type.p4k_value_origins`. A value the
  import derives takes the strictest origin of what decides it: the manufacturer of the brand in a
  ship's name takes the stricter of the name and of every manufacturer value that carries the
  brand word, as the GUID it beats no longer decides the value.
- **A loadout port keeps its origin in a plain column**, as a stat value does (decision 4): only
  the P4K writes a port. The origin is the strictest of the cells the port stores, its nested
  ports left out, so an encrypted child does not hide an unencrypted parent. The origin enters the
  tree digest of REQ-P4K-040, so a changed origin rewrites the tree and the first APPLY after the
  change rewrites every tree once.

## Amendment 2 (2026-12-13) — starmap objects and shops

- **A starmap object and a shop store their origins per column, with the digest**, in
  `p4k_value_origins`, although only the P4K writes their data columns. Their columns carry
  different origins (p4kx leaves a placement's markers `null` while the object's identity is
  unencrypted), so one plain column per row would hide every unencrypted value behind one
  encrypted one; the digest keeps the rule of decision 2 for every row with several values.
- **A storage registration takes the strictest origin of every slot folded into it**, as the
  registration is built from all of them. A catalogue that does not state the registrations
  completely keeps the stored registration (REQ-P4K-083) but states nothing to attest, so the
  storage columns lose their attestations until a complete catalogue confirms them again.

## Amendment 3 (2026-12-13) — link rows

- **A link row only the P4K writes keeps one origin in a plain column**, as a loadout port does:
  a shop's item row, a paint's ship link, an item's default mounts per vehicle and a ship variant.
  Each row holds the values of one catalogue fact (a GUID, a pair of GUIDs, one mounts cell), so
  one origin per row hides nothing, and no other writer changes it.
- **A row the APPLY keeps takes the origin the catalogue states now.** The link diffs write only
  added and removed rows; they also update the origin of a kept row whose origin changed, and the
  default mounts compare the origin with the counts, so a changed origin rewrites them.
- **A paint reads its markers from `fieldOrigins`**, the map of JSON Pointers p4kx writes on a row
  whose values are plain JSON; a field without an entry is `ENCRYPTED`, as a value outside a cell
  is.

## Amendment 4 (2026-12-14) — commodities, resource groups and blueprint categories

- **Commodities, resource groups and blueprint categories store their origins per column, with
  the digest**, in `p4k_value_origins`. UEX, the SC Wiki and administrators write the same
  `material` and `material_category` columns, so decision 2 holds for them as for items.
- **A value built from a join takes the strictest origin of both sides.** A material's refined
  material and the `REFINED` type it gives the target come from one commodity's
  `refinedSubtypeGuid` meeting another's `subtypeGuid`. A resource-group name the class name tells
  apart, and a group a material takes from its `ResourceType`, are built the same way.
- **A value the P4K does not state has no origin**, even where the import writes it: the default
  type `NO_REFINE` of a created commodity is a rule of the import, not a fact of the game files,
  and a type UEX leads is UEX's.

## Amendment 5 (2026-12-14) — blueprints and their recipes

- **A blueprint stores its origins per column, with the digest**, in `p4k_value_origins`: the SC
  Wiki writes the same led columns where the P4K states nothing (REQ-P4K-027).
- **The recipe and the dismantle returns are attested as one value each**, as
  `requirement_groups` and `dismantle_returns` in the blueprint's origins, not per row of the
  five recipe tables. The SC Wiki writes into the same rows: it fills slot names, stat labels,
  directions and links on a recipe the P4K owns and writes whole recipes where the P4K has none.
  A plain origin per row would need every such writer to clear it, which decision 2 rejects; a
  digest per row and column would put the mechanism on five tables. One digest per recipe fails
  closed with no new column, and on the LIVE export every recipe cell is unencrypted, so the
  coarser grain hides nothing today. Considered and rejected: an origin per recipe row, and a
  digest per recipe row and column.
- **The digest covers only the values the P4K alone writes on its recipe**: structure, keys,
  counts, GUIDs, quantities, qualities and modifier values. A gap the SC Wiki fills keeps the
  attestation; the filled names, labels and links have no origin. A value the P4K changes, or a
  recipe that stops being the P4K's, removes it.
- **A recipe takes the strictest origin of every cell of its tier**; the plain type tags p4kx
  writes outside the cells count through the cells around them. The returns take the strictest of the
  dismantle link, the process's efficiency, the cells of the tier the dismantle names and the
  excluded resources of the crafting globals, since each decides which lines return how much.

## Amendment 6 (2026-12-14) — p4kx 0.5.2 states the missing markers

p4kx 0.5.2 states `containsEncryptedSource` on every present value of the starmap placements, the
shops and the cargo facts (p4kx-org/p4kx#1207, closed); on the LIVE Build every value that had no
marker is unencrypted. Those values now take the origin p4kx states instead of `ENCRYPTED`. A value p4kx leaves absent or unreadable still has no
marker and reads `ENCRYPTED`, but the import stores no value for it. Nothing in the import changes.

## Amendment 7 (2026-12-23) — a value the current catalogue does not confirm has no origin

**Context.** Decision 3 withdraws the attestation of a column the record states otherwise. The rows
with a plain origin column (decision 4, Amendments 1 and 3) kept the origin of an earlier run when an
APPLY kept the row without reading its value: an unreadable cell, a dataset that is not complete, an
item the catalogue does not list, or a removal the mass guard holds. The public exchange went on
showing such a value as unencrypted.

**Decision.** One rule holds for a stat, a fire mode, an item fact, a default mount, a declared port
and a row of a value table: an APPLY withdraws the origin of every row it keeps without the catalogue
stating it alike, and the next APPLY that states it attests it again. The origin columns of these
tables are therefore nullable (`V554`), and no origin counts as `ENCRYPTED`. A kept list that a
correction changes has none.

**Consequences.** Such a value leaves the public exchange until an export confirms it, and stays for
members. An export with an incomplete dataset hides that dataset's values until a complete one is
applied.

## Amendment 8 (2026-12-23) — the rows of a kind and the loadout trees follow the same rule

**Context.** Amendment 7 covers the tables of item values. An item, a ship or a row of another kind
that the export does not list kept the attestations of its columns while the sweep left it alone, and
so did the ports of a loadout tree a run kept without its loadout.

**Decision.** When the sweep of a kind is held back, an APPLY withdraws every attestation of the rows
the catalogue does not list, those of their list entries included. A row whose listed record has a GUID
but no readable class name is treated alike in the kinds the GUID alone identifies: blueprint pools,
cargo loading rules, contracts, contract scenarios, factions, faction reputations, reputation
standings, scopes, contexts and perk lists, and resource types. A loadout tree loses the origins of its ports
together with its digest, since the digest covers the origins; the next APPLY that lists the loadout
writes the tree again (ADR-0336 Amendment 4). The sweep decides this for every kind in one place.

A stamped row keeps the attestations of its columns and list entries, whether the sweep stamps it now
or did so earlier and whatever the run lists: it is out of the game and shown as such. The rows another
table holds for an item or a shop — stats, fire modes, facts, mounts, ports, value tables, shop items —
have none while the catalogue does not list their owner, stamped or not. When the catalogue lists a
stamped item again but holds its record for review, only the fire modes are written and attested; stats
and facts need a matched item and stay without an attestation.

A recipe whose tier the export does not give whole is stored only with a correction that supplies the
rest. It counts as `ENCRYPTED`, whatever the markers of its other cells say, so a value an admin
entered never reaches the public exchange as one the export confirms. The same holds for a value a
correction puts where a readable tier states none and for a line or tier it replaces as a whole. The
origin comes from the export alone: a part a correction replaces keeps the origin of the one it
replaces, and an origin in the corrected value counts for nothing.

**Consequences.** An export of a selection, or one whose sweep the mass guard holds, hides the values
of the rows it does not list from the public exchange until an APPLY lists them again.
