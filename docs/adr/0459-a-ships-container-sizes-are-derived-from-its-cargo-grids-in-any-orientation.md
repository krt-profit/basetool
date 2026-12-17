# ADR-0459 — A ship's container sizes are derived from its cargo grids, in any orientation

- **Status:** Accepted
- **Date:** 2026-12-17
- **Deciders:** Repository owner (@greluc). He chose to show the container sizes a ship takes as
  one hangar chip from the smallest to the largest size, and to ask p4kx for the space a cargo item
  takes (p4kx-org/p4kx#1223), whose data the import reads.
- **Related:** REQ-P4K-104 · REQ-P4K-031 · REQ-P4K-085 · REQ-DATA-037 ·
  [ADR-0341](0341-the-p4k-catalogue-leads-a-ship-types-base-data-and-ship-types-match-by-class-name-before-name.md)
  ([`p4k-catalogue.md`](../specs/p4k-catalogue.md))

## Context

A member planning a cargo run needs to know which containers a ship's grids take: a Hull C takes
none smaller than its grid's lower limit, and a small ship's grid may not take a 32 SCU container
at all. The game files state no such list. They state, per cargo grid, its interior and the
smallest and largest item size it permits (`configurations.facilities`), which grids each ship
mounts (`placements.facilityInstances`), and with p4kx 0.5.3, per cargo item, the volume and
dimensions it occupies (`inventoryOccupancyVolume`, `inventoryOccupancyDimensions`).

A survey of the 0.5.2 LIVE export (531 ships with grids) showed:

- The game lays a container in a grid in any orientation: compared axis by axis, 116 ships would
  lose a size the game admits, among them the 32 SCU of the Zeus CL and the Asgard.
- Some grids cannot be judged: the facility of the AEGS Javelin and the ANVL Hornet F7C variants
  references a container the export cannot resolve, so its limits and mining flag are missing.
- Within the admitted sizes there are no gaps, so a range names them for the member.

The 0.5.3 LIVE export states an occupancy for 1708 item definitions, all of type `Cargo`, and
not only for freight containers: hand-carried boxes state odd volumes (a 2.207166 SCU box of
1.302 m), eighth-SCU boxes 0.125 SCU, props a placeholder of one millionth of an SCU. A few
definitions state a container's volume with another shape's dimensions (a 2 SCU canister in a
1 SCU cube, a 4 SCU crate of 0.65 × 2 × 2.5 m), while about 190 definitions per size agree on the
seven freight containers of 1, 2, 4, 8, 16, 24 and 32 SCU.

## Decision

1. **Derived at import, stored as a list.** The import derives a ship's container sizes and stores
   them ascending and distinct in `ship_type.cargo_container_scu`, a P4K-led column with its
   origin (REQ-P4K-031, REQ-P4K-085). The list keeps every size; a reader may present it shorter.
2. **A container size is a whole number of SCU, with the shape most items state.** A size is an
   occupancy volume without a fractional part; its dimensions are the ones most definitions of
   that volume state, and on a tie the box whose extents, compared from the smallest, are shorter.
   Neither the volume nor the item names are listed in the code, so a new container size in a
   patch is taken up as it comes.
3. **Sorted extents, 1 mm of slack.** A grid takes a container whose extents, each sorted by
   length, are within the grid's interior and largest permitted size and not below its smallest
   permitted size. The slack absorbs the 32-bit floats of the export.
4. **Only cargo grids that are not mining-only take containers.** Another facility and a grid for
   mined material take none.
5. **Unknown is not none.** When a ship mounts a grid the import cannot judge (an unknown mining
   flag, an unreadable limit or interior, a facility or owner it cannot resolve), or the catalogue
   states one of the three datasets partially or names no container, the import states no sizes and
   the stored ones stay. A ship whose grids are all judged and that takes no container stores an
   empty list, which the hangar shows like an unknown value: no chip.
6. **The origin is the strictest of what the sizes rest on**: the mounts, the grids and the shapes;
   a container shape stated by several items takes the most open of their origins.
7. **The hangar shows one chip** with the range from the smallest to the largest size, or the one
   size.

## Consequences

- The sizes appear with the first APPLY of a p4kx 0.5.3 catalogue; until then, and for ships with
  an unresolvable grid, the column stays empty and the hangar shows no chip.
- A new container size in a patch reaches every ship that takes it without a migration.
- The derivation reads three datasets that the catalogue already carries; its completeness key
  `cargoContainers` covers all three, so a restricted selection of any of them states nothing.
- The list is a fact of the ship type, not of a ship's configuration: a ship whose grids change
  with a module or a loadout takes the sizes of its default loadout.
