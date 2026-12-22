> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-22.
> **Owner area:** LOADOUT · **Related ADRs:** [ADR-0490](../adr/0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md),
> [ADR-0491](../adr/0491-a-loadout-stores-only-what-the-member-set.md),
> [ADR-0492](../adr/0492-erkul-is-linked-and-never-read.md),
> [ADR-0458](../adr/0458-a-loadout-fit-rule-judges-conservatively-and-trusts-the-factory-occupant.md)
> **Status:** Specified, not implemented. The decisions come from the wayfinder map
> [#4316](https://github.com/krt-profit/basetool/issues/4316); building them belongs to the roadmap
> item [#2820](https://github.com/krt-profit/basetool/issues/2820).

# Loadouts of hangar ships

## Context & goal

A member records how a ship of their hangar is equipped: which item sits in which slot, how they
got it, and at which quality a crafted part was made. The Basetool holds every ship type's default
loadout as a port tree (REQ-P4K-040) and a rule that judges whether an item fits a port
(REQ-P4K-103). A loadout stores only what the member set; everything else follows the default
loadout.

This file holds the model, its checks and its lifecycle. The editor, who sees a loadout, and sharing
follow in their own sections of this file. The calculator has its own spec,
[`loadout-calculator.md`](loadout-calculator.md), and the exchange contract gets one. The terms are in [arc42 §12.12](../arc42/12-glossary.md#1212-loadouts).

Only the game knows what a ship really carries. A loadout is the member's statement or plan, and no
source confirms it.

## Requirements

### The loadout

#### REQ-LOADOUT-001 — A hangar ship holds up to ten named loadouts

A loadout belongs to exactly one hangar ship and its owner. A ship holds at most 10. The name is
required, has 1 to 60 characters and is unique per ship, ignoring case.

**Acceptance**

- [ ] The eleventh loadout of a ship is refused.
- [ ] A missing name, one over 60 characters and one that differs from another of the ship only in
  case are refused.

#### REQ-LOADOUT-002 — None or one loadout is active, and only the member says so

**Active** means that the loadout is fitted in the ship in the game. At most one loadout of a ship
is active. With none active, the default loadout counts as the active one.

- Creating, copying or editing a loadout never changes which one is active.
- The time at which a loadout was marked active is stored, for the patch change
  (REQ-LOADOUT-023).
- Deleting the active loadout is allowed; none is active then.
- The mark is independent of the ship's `fitted` mark („Einsatzbereit"): neither changes the other,
  and an officer's reset clears `fitted` only.

**Acceptance**

- [ ] Marking a second loadout active takes the mark from the first; clearing it leaves none.
- [ ] Creating, copying and editing leave the mark as it is.
- [ ] Setting `fitted`, and its reset, leave the active loadout as it is, and the other way round.

#### REQ-LOADOUT-003 — A loadout stores a slot entry only where the member set one

A **slot entry** holds, for one slot, an item, explicitly nothing, or the factory part itself. An
entry that equals the factory part is kept: the member may hold it across Builds or record a crafted
one. A slot without an entry follows the default loadout of the current Build; below a part the
member swapped in, it follows that part's own default loadout (REQ-P4K-101), else it is empty.

**Acceptance**

- [ ] A loadout without entries reads as the default loadout.
- [ ] An entry with the factory part is stored and stays when a new Build changes the factory part.
- [ ] An explicitly empty slot reads as empty, not as the default.

#### REQ-LOADOUT-004 — A slot is named by its path

A slot is a port of the ship as a loadout sees it. Its key is the port's path (REQ-P4K-103), compared
ignoring case. Which ports are slots follows REQ-P4K-103, with the hidden ports of six equipment
types.

**A path that names several ports is no slot a member can set.** The game files hold a few ships
with sibling ports of one name. The ports of such a path show what the factory put there and take no
entry, no note and no weapon assignment, since a stored value could not be told to belong to one of
them.

**Acceptance**

- [ ] Paths that differ only in case name the same slot.
- [ ] An entry on a path that two ports share is refused, and both show their factory part.

#### REQ-LOADOUT-005 — Saving is judged by the fit rule, for new and changed entries only

- `FITS` and `UNVERIFIED` are accepted; an unverified entry is marked as such wherever its owner
  reads it. `DOES_NOT_FIT` is refused, for a connected application too.
- A nested slot is judged against the part that is mounted above it.
- An unchanged entry is not judged again: one that went stale blocks no other change.
- An entry on a paint port is refused; the paint has its own field (REQ-LOADOUT-011).

**Acceptance**

- [ ] An entry the rule refuses is not saved; an unverified one is saved and marked.
- [ ] A loadout with a stale entry takes a change to another slot.
- [ ] A part below a swapped part is judged by the swapped part's ports.

#### REQ-LOADOUT-006 — Swapping a part carries over what still fits below it

When the member replaces a part that has ports, the editor carries over every part below it whose
port exists by name on the new part and accepts it, and saves each as an entry with its acquisition
and qualities. What does not fit is dropped from the slots and named to the member. A slot below the
new part that takes nothing over follows REQ-LOADOUT-003.

**Acceptance**

- [ ] After a turret is swapped for one with the same port names, its guns are entries of the new
  one, with acquisition and qualities.
- [ ] A gun the new turret refuses is not carried over, and the member sees which.

#### REQ-LOADOUT-007 — An entry records how the member got the part, and the qualities of a crafted one

| Field | Rule |
| --- | --- |
| `acquisition` | `purchased`, `crafted`, `pledge`, `looted` or `unknown`; default `unknown`. An entry with the factory part may carry one, an empty entry may not. Only `crafted` changes a computed value. |
| `blueprintGuid` | Only with `crafted`. The server derives it from the item. One that a client sends must produce that item, or the write is refused. If an item has several blueprints, one must be named. |
| `quality` | Only with `crafted`. An integer from 0 to 1000 per recipe position, keyed by blueprint, tier and slot path (REQ-P4K-027, REQ-INV-074). |

- A missing quality means 500. A 500 that is sent is not stored.
- `crafted` does not require that the member owns the blueprint; someone else may have built the
  part. An item without a known blueprint can be `crafted`, without qualities.
- A recipe with a real choice between ingredients accepts `crafted` but no qualities.
- Replacing the item drops its acquisition, blueprint and qualities. Changing the acquisition away
  from `crafted` drops the qualities.

**Acceptance**

- [ ] A quality without `crafted`, one outside 0 to 1000 and one on an unknown position are refused.
- [ ] A blueprint that does not produce the item is refused; without one the server fills it in.
- [ ] An acquisition on an empty entry is refused.
- [ ] A sent 500 reads back as a missing quality.

#### REQ-LOADOUT-008 — A loadout books nothing

Entries link to no Lager row, no Mein Inventar entry and no owned blueprint. The same part may stand
in any number of loadouts. The owner is told, looked up on read, whether they own the blueprint of
an entry's item.

**Acceptance**

- [ ] Saving, activating and deleting a loadout change no stock and no blueprint.
- [ ] The blueprint hint follows a blueprint added or removed later.

#### REQ-LOADOUT-009 — Each slot can carry a private note

A note belongs to a slot of one loadout, not to the part: it stays when the part is replaced. It has
at most 2000 characters. A slot without an entry and an explicitly empty one can carry one.

- **Only the owner reads and writes it,** and the owner's connected applications with the right to.
  It is never part of a share, a mission or a unit overview, and never enters an audit detail or a
  log.
- Copying a loadout copies its notes; deleting it deletes them.
- A note whose slot is gone stays, listed under „Notizen ohne Slot", until the member deletes or
  moves it. If the slot returns, it shows there again.
- Notes are part of the data export and of the erasure.

**Acceptance**

- [ ] A note stays through a swap of the part and through a Build that removes the slot.
- [ ] No read for anyone but the owner and the owner's applications returns a note.
- [ ] A note over 2000 characters is refused.

#### REQ-LOADOUT-010 — A loadout stores who fires a weapon mount

The **weapon assignment** says for a **top mount**, the topmost slot on the ship that holds a weapon
or a weapon mount, whether the pilot fires it or it is a group of its own, everything below it
included. Only what the member set is stored; without it the preset of the calculator counts (REQ-LCALC-006).

- Point defence always forms groups of its own and takes no assignment.
- It is keyed by the slot's path and belongs to the slot, not to the part. While the slot is gone or
  holds no weapon it stays stored, does not count and is not reported.
- Copying a loadout copies it. Moving an entry to another slot does not move it.
- **No other calculator setting is stored:** no power distribution, no fire mode, no gimbal mode and
  no `SCM`/`NAV` switch (ADR-0491).

**Acceptance**

- [ ] An assignment stays through a swap of the weapon and is removed by „Vorgabe".
- [ ] An assignment on a slot below a top mount, and one on point defence, are refused.

#### REQ-LOADOUT-011 — The paint is a field of the loadout

A loadout names at most one paint, checked against the ship type's paints (REQ-P4K-041). None means
the factory paint.

**Acceptance**

- [ ] A paint that does not belong to the ship type is refused.

#### REQ-LOADOUT-012 — A loadout can link to an Erkul build

A loadout carries at most one link: an `https` address on `erkul.games` or `www.erkul.games`, with
any path. The Basetool never calls it ([ADR-0492](../adr/0492-erkul-is-linked-and-never-read.md)). It
shows as an external link with `rel="noopener noreferrer"`.

**Acceptance**

- [ ] Another host, another scheme, an address with user info and one with a port are refused.
- [ ] No code path requests the link.

#### REQ-LOADOUT-013 — The server stamps the Build

When slots, paint or weapon assignment are saved, the server stores the Build of the last applied
P4K import with the loadout. No client sets it. Renaming, linking and activating leave it alone. The
loadout shows it as the Build it was last saved with.

**Acceptance**

- [ ] Saving an entry stamps the current Build; renaming and activating keep the old stamp.

#### REQ-LOADOUT-014 — Every flight-ready ship type with a port tree carries loadouts

Ground vehicles and loaners included. A concept ship (REQ-P4K-081) carries none, even with a tree.
For a type without a tree the editor's place shows a notice.

A loadout whose ship type stops carrying loadouts is **dormant**: it can be read and deleted, and
nothing else, and it counts nowhere.

**Acceptance**

- [ ] A loadout for a concept ship and for a type without a tree is refused.
- [ ] A dormant loadout refuses every write but its deletion, and no calculation uses it.

#### REQ-LOADOUT-015 — Independent parts lock independently

| Counter | Guards |
| --- | --- |
| per loadout, 1 | name and Erkul link |
| per loadout, 2 | slot entries, paint and weapon assignment |
| per note | that note |
| per ship | which loadout is active |

None of them collides with an edit of the ship's other fields. The slots share one counter because a
swap changes the slots below it. A stale counter answers `409`.

**Acceptance**

- [ ] Renaming a loadout while another tab saves its slots, notes or active mark conflicts with
  none of them.
- [ ] Two edits of slots on one version: the second is refused.
- [ ] Editing the ship's location while a loadout is saved conflicts with nothing.

### When something around it changes

#### REQ-LOADOUT-016 — An entry that no longer holds stays, is flagged, and the factory part counts

An entry is **stale** when its slot is gone, its item no longer fits, or its item is retired. A paint
is stale when it is retired or no longer belongs to the ship type. Being stale is computed against
the current Build, not stored.

- A stale entry stays until the member changes, moves or deletes it.
- In its place the factory part of the current Build counts, everywhere: in the calculator, in
  missions and in trade routes. Each of them names every place where a factory part stands in. An
  entry whose slot is gone counts nowhere.
- Entries below a part that is replaced this way are judged against the factory part.
- A default loadout that changed under a loadout is not announced; the Build of REQ-LOADOUT-013
  shows.
- Entries whose slot is gone are listed under „Einträge ohne Slot". If the slot returns, they count
  again.

**Acceptance**

- [ ] After a Build that removes a slot, its entry is listed without a slot and counts nowhere; after
  a Build that brings the slot back, it counts.
- [ ] An item that stopped fitting is flagged, and reads give the factory part with the place named.
- [ ] A new Build writes no loadout.

#### REQ-LOADOUT-017 — Qualities of a moved recipe wait until the next save

When a new Build moves a recipe, qualities whose blueprint or position is gone stay stored, are
flagged and do not count; a new position reads 500. The part stays `crafted`. The next save of that
entry drops them. If the position returns first, they count again.

**Acceptance**

- [ ] A quality on a removed position is flagged and has no effect on a value.
- [ ] Saving another slot keeps it; saving its own entry drops it.

#### REQ-LOADOUT-018 — An entry can be moved to another slot

„Auf anderen Slot übertragen" moves an entry, valid or without a slot, with its acquisition, its
qualities, its note and everything below it to another slot of the same loadout.

- The fit rule judges each part at the target. What does not fit or finds no slot there stays where
  it was.
- An entry at the target is replaced after a confirmation.
- A note at the target stays, and the moved entry's note then stays at its old slot. A note without a
  slot can be moved alone.
- The Basetool proposes no target.

**Acceptance**

- [ ] Moving a turret moves its guns; a gun that does not fit stays and is named.
- [ ] Moving onto a slot with a note keeps both notes.

#### REQ-LOADOUT-019 — What a change of the ship does to its loadouts

| Change | Loadouts | Active mark |
| --- | --- | --- |
| Ship type edited, in the web or by a connected application | stay; what does not fit is flagged | cleared |
| Two ship types merged in the catalogue | stay | stays |
| Type becomes a concept ship | dormant | cleared |
| Port tree missing after an import | dormant | stays |
| Ship deleted, hangar emptied, in-game ship wiped | go with the ship | – |
| Loaner ends, or a merge drops a duplicate loaner | go with the loaner; one that returns starts afresh | – |
| Loaner hidden | stay | stays |
| Fleet import runs again, home-location relocation | stay | stays |

- The confirmation before a member deletes a ship or empties the hangar names the number of loadouts
  that go with it.
- The undo of a ship deletion by a connected application restores the ship's loadouts and its active
  mark, but not the notes.

**Acceptance**

- [ ] Each row of the table holds, for loadouts, entries and notes.
- [ ] The confirmation shows the number, and none when there is none.

#### REQ-LOADOUT-020 — Catalogue merges move entries

An item merge moves slot entries and paints onto the surviving item. A ship-type merge follows
REQ-LOADOUT-019.

**Acceptance**

- [ ] After an item merge every entry of the retired item names the survivor.

#### REQ-LOADOUT-021 — Account merge and erasure

An account merge (REQ-SEC-046) moves the loadouts with their ships; a loaner that the merge drops
takes its loadouts with it. An erasure removes every loadout and note of the member.

**Acceptance**

- [ ] After a merge the target account holds the moved ships' loadouts with notes and active marks.
- [ ] After an erasure no loadout, entry or note of the member is left.

#### REQ-LOADOUT-022 — A loadout that needs attention is flagged, and its owner hears once

- A loadout with a stale entry, a stale paint or a flagged quality carries a flag, and so does its
  ship in „Meine Schiffe".
- **After a P4K import** each affected member gets at most one inbox notice, with the number of their
  ships and loadouts that this import made stale, inactive loadouts included. What was stale before
  is not announced again. The member can mute it.
- **After a patch change that cleared active marks** each affected member gets one notice with the
  number of ships.

**Acceptance**

- [ ] An import that makes three loadouts of one member stale sends that member one notice.
- [ ] The next import, which changes nothing about them, sends none.

#### REQ-LOADOUT-023 — A patch change can clear the active marks

The option „Aktive Loadouts zurücksetzen" of a patch change (REQ-PATCH-002) clears the active mark of
every loadout marked before the live time (REQ-PATCH-003). It is on for a full wipe and off for a
rebuild, and adjustable. The loadouts stay. There is no exception for loadouts of pledged parts:
whether the game returns them fitted is not evidenced. `fitted` is not touched.

**Acceptance**

- [ ] A mark set before the live time is cleared, one set after it stays.
- [ ] The preview counts the ships whose mark would go.

#### REQ-LOADOUT-024 — Reads resolve a loadout in one place

Every surface reads a loadout **resolved**: each slot with the part that counts, where it comes from
(entry, default loadout, or a factory part standing in for a stale entry) and its verdict. The
resolution exists once, in the `loadout` module, and works on the stored port trees without a query
per slot.

**Acceptance**

- [ ] The editor's read, the calculator and the trade-route read agree on the part of every slot.
- [ ] The number of queries does not grow with the number of slots.

### The module

#### REQ-LOADOUT-025 — The module `loadout` owns everything about loadouts

The backend module `loadout` has rank 8 ([ADR-0490](../adr/0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md)).
It depends on `hangar`, `blueprint`, `catalogue` and lower-ranked modules. `mission`, `traderoute` and
`exchange` depend on it and read through `loadout.api`; it names none of them.

**Acceptance**

- [ ] The domain map declares the module, and the module rules hold without a frozen violation.

#### REQ-LOADOUT-026 — The hangar reports ship changes through observer SPIs

The hangar calls an observer SPI of its own, inside its transaction, when a ship's type changes, its
type becomes or stops being a concept ship, or a ship is deleted, restored, merged or wiped.
`loadout` implements it and applies REQ-LOADOUT-019. „Meine Schiffe" reads the loadout marks of its
ships in a second request to the module, one request per page.

**Acceptance**

- [ ] A ship write whose loadout effect fails is rolled back as a whole.
- [ ] No class of `hangar` names a type of `loadout`.
