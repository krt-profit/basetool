# ADR-0482 — A loadout stores only what the member set

- **Status:** Accepted (specified, not implemented)
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`hangar-loadouts.md`](../specs/hangar-loadouts.md) (REQ-LOADOUT-001…024) ·
  amends [ADR-0458](0458-a-loadout-fit-rule-judges-conservatively-and-trusts-the-factory-occupant.md)
  · [ADR-0457](0457-an-items-own-default-loadout-is-stored-as-a-port-tree-beside-the-ships.md) ·
  #4321 · #4322 · #4323 · #4325 · #4334

## Context

Members want to record how their ships are equipped and to compare what a change would bring. The
Basetool holds every ship type's default loadout as a port tree that each game Build may change,
and a rule that judges whether an item fits a port (ADR-0458). It holds no knowledge of what a
member really mounted; only the member can say that.

The loadout editor of a ship lists every slot, while a member usually states something about a few.

## Decision

1. **Only the slots the member set are stored,** as slot entries over the default loadout of the
   current Build: an item, explicitly nothing, or the factory part itself. Every other slot follows
   the default loadout, also when a new Build changes it.
2. **Up to ten named loadouts per ship, none or one of them active.** Active means "fitted in the
   game", and only the member says so. With none active, the default loadout counts.
3. **A loadout is a plan.** It goes only when its owner deletes it, or with its ship or account. A
   Build, a merge or a patch flags entries or clears the active mark. Where an entry no longer
   holds, the factory part counts in its place, and every view says so.
4. **A loadout books nothing.** Entries link to no stock and to no owned blueprint. The same part
   may stand in any number of loadouts.
5. **The fit rule decides what may be saved:** `FITS` and `UNVERIFIED` are accepted, `DOES_NOT_FIT`
   is refused, for a connected application too. Only new and changed entries are judged. A nested
   slot is judged against the part mounted above it.
6. **Hidden ports of six equipment types are part of a loadout:** shields, coolers, power plants,
   radars, quantum drives and flight controllers. This amends decision 7 of ADR-0458, whose reads
   leave every `invisible` port out.
7. **Locks follow the parts:** one counter for name and link and one for slots, paint and weapon
   assignment per loadout, one per note, and one on the ship for which loadout is active.
8. **One calculator setting is stored, the weapon assignment.** Power distribution, fire mode,
   gimbal mode and `SCM`/`NAV` are not: nothing computes from the first, and the others are no
   choice in the present data.

## Consequences

- A factory part a member wants to keep across Builds has to be stored as an entry.
- A loadout can change its values with a new Build without anyone editing it. It shows the Build it
  was last saved with.
- Whether a hidden port can really be refitted in the game is not known. p4kx states that the game
  files do not settle it. A member can plan a part they cannot mount.
- Two members reading one ship see the same sums, since the owner's weapon assignment is stored.
- A power distribution can be added later as an optional block, without a change to what is stored.

## Alternatives considered

- **Store the full resolved loadout:** nobody could tell a part the member chose from a copied
  factory part, and each Build would leave the copies outdated.
- **One loadout per ship:** a member could not keep several fits for one ship, nor compare them.
- **Exactly one active loadout, always:** the Basetool would claim to know what is mounted from the
  moment a loadout exists.
- **Link entries to stock or owned blueprints:** a Mein Inventar entry is free text without a
  catalogue item, and a Lager item row has no quality and is merged and split by bookings.
- **Delete or replace stale entries on import:** 19 of 21,204 editable slot paths were lost between
  two Builds measured, 14 of them with one renamed turret. A renamed slot needs a move by hand,
  and a deletion would lose what the member entered.
