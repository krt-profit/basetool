# ADR-0458 — A loadout fit rule judges conservatively and trusts the factory occupant

- **Status:** Accepted · amended by
  [ADR-0491](0491-a-loadout-stores-only-what-the-member-set.md) (which hidden ports the reads show)
- **Date:** 2026-12-17
- **Deciders:** Repository owner (@greluc). He chose a backend rule with its member reads and no
  page of its own for now, consumed by the hangar loadouts (#2820). He also chose to mark an item
  whose required tag the catalogue cannot confirm as not verifiable rather than as fitting, and to
  ask p4kx for the vehicles' port tags (p4kx-org/p4kx#1222).
- **Related:** REQ-P4K-103 · REQ-P4K-040 · REQ-P4K-101 · REQ-P4K-102 · REQ-API-005 ·
  [ADR-0457](0457-an-items-own-default-loadout-is-stored-as-a-port-tree-beside-the-ships.md)
  ([`p4k-catalogue.md`](../specs/p4k-catalogue.md))

## Context

The hangar loadouts (#2820) let members store which item sits in which port of a ship. They need
to know which catalogue items a port takes, and to flag a stored item that no longer fits after a
patch. The import stores every port with its sizes, item types, flags, the tags it requires and
those it offers, and every item with its type, subtype, size and attachment tags (REQ-P4K-040,
REQ-P4K-102).

Three gaps in the game data shape the rule:

- The default occupants in the game files sometimes break their port's stated size or type.
- A port that names no item type still holds a factory occupant, and REQ-P4K-101 treats it as one
  that cannot be fitted.
- The tags a vehicle gives its own top-level ports (`itemPortTags` of its implementation) are not
  in the reduced catalogue. A ship-specific part (a nose turret, a ship's own shield) requires such
  a tag, so the stored port cannot confirm that it offers it.

## Decision

1. **One rule, in the backend.** `LoadoutFitRule` judges an item against a port and returns a
   verdict (`FITS`, `UNVERIFIED`, `DOES_NOT_FIT`) with every reason that applies; the worst reason
   decides. The reasons are an enum, so a consumer can show each one and a new reason is a
   compile-time change at every switch.
2. **The factory occupant always fits.** The game ships it there, so the rule does not contradict
   the game files even where the port's stated constraints do.
3. **Unknown is not fitting.** An item without a type or a size, or without stored tags, and an
   item that requires a tag the port does not show, are `UNVERIFIED`, not `FITS`. The list of
   fitting items shows them after those that fit, marked as such, so a member sees them and a
   later catalogue can confirm them; an item that breaks a stated rule is left out.
4. **An untyped port takes nothing but its occupant**, and a port flagged `uneditable` nothing but
   its occupant, in line with the item page (REQ-P4K-101).
5. **Comparisons follow the game's spelling loosely**: types and subtypes ignore case, a subtype
   that is absent, blank or `UNDEFINED` matches any, and tags ignore case and a leading `$`, which
   the game writes on some tags and not on others.
6. **A port is named by its path**, the port names from the ship down joined with `/`, compared
   ignoring case. The path is what a stored loadout keeps, so it survives an import that rewrites
   the port rows with new ids.
7. **Two member reads serve the rule** under `/api/v1/ship-types/{id}/loadout`: the shown ports
   with their constraints, and the judged items of one port, paged in memory through the kernel's
   `ListPages` (REQ-API-005), since the verdicts are computed and not stored.

## Consequences

- #2820 gets a single rule to list choices and to flag a stored item that no longer fits.
- Until p4kx publishes the vehicles' port tags, ship-specific parts at top-level ports show as not
  verifiable instead of fitting; nothing needs to change here when the tags arrive, since the
  stored `portTags` then hold them.
- Items without stored tags (before the first APPLY of a catalogue with tags) are all not
  verifiable at every port.
- The fitting-items read judges every item of the port's types on each call and stores no
  verdicts, so a new catalogue changes them without a migration.

## Amendment 1 (2026-12-17) — the vehicle's own tags

p4kx 0.5.3 publishes the root tag attributes of each vehicle's implementation on its ship
(`itemPortTags`, `requiredItemTags`, p4kx-org/p4kx#1222), and the import stores them on the ship
type (REQ-P4K-102). The export states that they apply to the vehicle's own ports and leaves open
whether they reach the ports of items mounted on it. The rule now weighs them by where the port
sits:

- **At a vehicle's own port** (a top-level port) the vehicle's tags add to the port's. An item that
  lacks a tag the vehicle requires does not fit (`MISSING_REQUIRED_TAG`), and an item that requires
  a tag neither the port nor the vehicle offers does not fit either (`PORT_LACKS_TAG`): with the
  vehicle's tags known, the port's offer is complete.
- **At a port of a mounted item** the vehicle's tags cannot decide: an item that lacks a tag the
  vehicle requires is `LACKS_VEHICLE_TAG`, and an item that requires a tag the port does not show
  stays `PORT_TAGS_INCOMPLETE`, both not verifiable.
- **A ship type whose vehicle tags are unknown** (no 0.5.3 catalogue applied yet, or an
  implementation p4kx cannot read) leaves every fit `VEHICLE_TAGS_UNKNOWN`, not verifiable, in
  line with decision 3: the vehicle may require a tag the item lacks.

The loadout read returns the vehicle's tags beside its ports, so a consumer can show why a part
fits. The consequence that ship-specific parts stay not verifiable "until p4kx publishes the
vehicles' port tags" ends with the first APPLY of a 0.5.3 catalogue; until then every fit of a ship
is not verifiable.
