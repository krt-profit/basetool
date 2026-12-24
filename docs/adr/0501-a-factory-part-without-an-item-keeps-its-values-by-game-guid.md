# ADR-0501 — A factory part without an item keeps its values by game GUID

- **Status:** Accepted
- **Date:** 2026-12-24
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-P4K-123, REQ-P4K-119 ([`p4k-catalogue.md`](../specs/p4k-catalogue.md)), REQ-LCALC-001, REQ-LCALC-004 ([`loadout-calculator.md`](../specs/loadout-calculator.md)), REQ-LOADOUT-010 ([`hangar-loadouts.md`](../specs/hangar-loadouts.md)) · [ADR-0491](0491-a-loadout-stores-only-what-the-member-set.md), [ADR-0493](0493-the-calculator-shows-evidenced-values-and-p4kx-owns-every-formula.md)

## Context

The calculator adds up every part a ship mounts, the fixed and hidden ones included. The import creates
a `game_item` only for what a player can get, so most fixed parts have none, and the port tree keeps
their GUID alone. The calculator knew such a part by the types of its port. It named thrusters, doors
and seats as missing in every power sum, had no flight values for three of four player ships, let a
member assign a point-defence turret, and could not tell a ship without a cargo grid from one whose
grid it did not know.

A few parts are not even defined in the export. It mounts displays and windows by a GUID that leads to
no record.

## Decision

1. **The import stores what the catalogue states about such a part in `loadout_factory_part`**, keyed by
   its game GUID, without creating a `game_item`. Only parts the default loadout of a player ship mounts,
   or that of an item a ship slot takes, get a row. A swapped-in item brings its own port tree, so without
   the second group every gun with barrel ports would leave the sums incomplete.
2. **The values are one JSON document** in the form the calculator reads. Nothing searches, joins or
   edits them, and the import writes them whole.
3. **Where a `game_item` exists, it counts**, and the row goes with the import that resolves the part.
4. **The parts stay internal.** No list, search, picker, exchange route or page shows them.
5. **A part the export mounts without defining it, and that is no vehicle, counts as drawing neither power
   nor coolant.** The sum carries that as an assumption, shown beside it. A part known to draw a resource
   without a stated amount keeps the sum incomplete.

## Consequences

- On the LIVE export (`sc-alpha-5.0.0`, change 13468618) 299 of 327 player ships have a complete power
  sum and 305 a complete coolant sum, 173 and 176 of them by the assumption. These figures describe the
  factory loadouts. What stays incomplete holds a docked vehicle, a part named without a GUID or an EMP
  device.
- **After a swap**, with every item a player gets put once on a slot it fits by type and size, and what it
  adds to the sums looked at alone. The figures are the same for power and for coolant, and none rests on
  the assumption:

  | Item | Fitting a slot | Incomplete without the parts of items | Incomplete with them |
  | --- | --- | --- | --- |
  | Ship guns | 180 | 39 | 1, which names a part without a GUID |
  | Coolers | 71 | 0 | 0 |
  | Shields | 62 | 0 | 0 |
  | Power plants | 84 | 0 | 0 |
  | Modules, those without a stated playability included | 54 | 15 | 0 |

- The table grows by at most 233 rows to at most 6,097.
- If a display turns out to draw power, the sum is too low until the export describes it. The assumption
  beside the sum says so.
- A new value the calculator reads has to be written in two places: the item's table and the row's
  document. `P4kFactoryPartImportTest` compares the two for every kind of value.

## Alternatives considered

- **Create a `game_item` for every mounted part.** Doors and seats would appear in searches, pickers,
  prices and the exchange, and every reader would need a filter.
- **Rows in the value tables of the items.** Their key is the item; a second key column would weaken each
  of the seven tables for one reader.
- **Name every undefined part as missing.** Then 173 ships show an incomplete power sum for their
  displays and windows, and the mark says nothing any more.
- **Count undefined parts as zero without saying so.** That is a value without evidence, which ADR-0493
  rules out.
