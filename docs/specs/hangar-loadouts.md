> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-22.
> **Owner area:** LOADOUT · **Related ADRs:** [ADR-0490](../adr/0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md),
> [ADR-0491](../adr/0491-a-loadout-stores-only-what-the-member-set.md),
> [ADR-0492](../adr/0492-erkul-is-linked-and-never-read.md),
> [ADR-0494](../adr/0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md),
> [ADR-0458](../adr/0458-a-loadout-fit-rule-judges-conservatively-and-trusts-the-factory-occupant.md)
> **Status:** In progress: a ticked box is built and tested, an open one is specified only. The
> decisions come from the wayfinder map [#4316](https://github.com/krt-profit/basetool/issues/4316);
> building them belongs to the roadmap item
> [#2820](https://github.com/krt-profit/basetool/issues/2820).

# Loadouts of hangar ships

## Context & goal

A member records how a ship of their hangar is equipped: which item sits in which slot, how they
got it, and at which quality a crafted part was made. The Basetool holds every ship type's default
loadout as a port tree (REQ-P4K-040) and a rule that judges whether an item fits a port
(REQ-P4K-103). A loadout stores only what the member set; everything else follows the default
loadout.

This file holds the model, its checks, its lifecycle, the editor, who sees a loadout, sharing, and the
audit, notices, live update, data protection and monitoring of all of it. The calculator has its own spec,
[`loadout-calculator.md`](loadout-calculator.md), and so has the exchange contract,
[`loadouts-exchange.md`](loadouts-exchange.md). The terms are in [arc42 §12.12](../arc42/12-glossary.md#1212-loadouts).

Only the game knows what a ship really carries. A loadout is the member's statement or plan, and no
source confirms it.

## Requirements

### The loadout

#### REQ-LOADOUT-001 — A hangar ship holds up to ten named loadouts

A loadout belongs to exactly one hangar ship and its owner. A ship holds at most 10. The name is
required, has 1 to 60 characters and is unique per ship, ignoring case. A name that shows nothing, because
it holds only blanks and invisible characters, counts as missing.

**Acceptance**

- [x] The eleventh loadout of a ship is refused.
- [x] A missing name, one over 60 characters and one that differs from another of the ship only in
  case are refused.

Both rules are constraints of the table `ship_loadout` (V600): a loadout holds one of the ship's
places 1 to 10, unique per ship, and a unique index covers the lower-cased name. A write locks the
ship first, so racing creations wait and the loser gets `LOADOUT_LIMIT_REACHED` or
`LOADOUT_NAME_TAKEN` (`409`).

A member reaches only their own ships and loadouts. Another member's ship or loadout answers `404`
with the same body as an id that does not exist, so no answer tells that an id is taken.

**Tests:** `LoadoutServiceTest`, `LoadoutConcurrencyTest`, `LoadoutRequestValidationTest`,
`LoadoutAccessMvcTest`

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

- [x] Marking a second loadout active takes the mark from the first; clearing it leaves none.
- [x] Creating, copying and editing leave the mark as it is.
- [x] Setting `fitted`, and its reset, leave the active loadout as it is, and the other way round.

The mark is one row per ship (`ship_active_loadout`, V601), tied by its foreign key to a loadout of
the same ship. Every change raises the ship's counter, also the deletion of the active loadout and the
reset of a patch change. Marking the active loadout again changes nothing, its time included.

**Tests:** `ActiveLoadoutServiceTest`, `LoadoutConcurrencyTest`

#### REQ-LOADOUT-003 — A loadout stores a slot entry only where the member set one

A **slot entry** holds, for one slot, an item, explicitly nothing, or the factory part itself. An
entry that equals the factory part is kept: the member may hold it across Builds or record a crafted
one. A slot without an entry follows the default loadout of the current Build; below a part the
member swapped in, it follows that part's own default loadout (REQ-P4K-101), else it is empty.

**Acceptance**

- [x] A loadout without entries reads as the default loadout.
- [x] An entry with the factory part is stored and stays when a new Build changes the factory part.
- [x] An explicitly empty slot reads as empty, not as the default.

**Tests:** `LoadoutViewServiceTest`

#### REQ-LOADOUT-004 — A slot is named by its path

A slot is a port of the ship as a loadout sees it. Its key is the port's path (REQ-P4K-103), compared
ignoring case. Which ports are slots follows REQ-P4K-103, with the hidden ports of six equipment
types.

**A path that names several ports is no slot a member can set.** The game files hold a few ships
with sibling ports of one name. The ports of such a path show what the factory put there and take no
entry, no note and no weapon assignment, since a stored value could not be told to belong to one of
them.

**Acceptance**

- [x] Paths that differ only in case name the same slot.
- [x] An entry on a path that two ports share is refused, and both show their factory part.

**Tests:** `LoadoutEquipmentServiceTest`, `LoadoutViewServiceTest`

#### REQ-LOADOUT-005 — Saving is judged by the fit rule, for new and changed entries only

- `FITS` and `UNVERIFIED` are accepted; an unverified entry is marked as such wherever its owner
  reads it. `DOES_NOT_FIT` is refused, for a connected application too.
- A nested slot is judged against the part that is mounted above it.
- An unchanged entry is not judged again: one that went stale blocks no other change.
- An entry on a paint port is refused; the paint has its own field (REQ-LOADOUT-011).
- A save carries every slot the member sets, at most 500; a slot it does not name follows the default
  loadout again. It is all or nothing: nothing is stored, and the refusal names the rule that is broken
  first with every slot that breaks it. A slot named twice is refused.
- A new or changed entry with an item the catalogue retired or does not hold is refused with its slot,
  the slot's own factory part apart; a paint of that kind is refused without one. A fixed slot takes no
  entry but its factory part.

**Acceptance**

- [x] An entry the rule refuses is not saved; an unverified one is saved and marked.
- [x] A loadout with a stale entry takes a change to another slot.
- [x] A part below a swapped part is judged by the swapped part's ports.
- [x] Two retired items, two unknown ones and two slots named twice are each refused with both slots.

**Tests:** `LoadoutEquipmentServiceTest`, `LoadoutViewServiceTest`, `LoadoutRequestValidationTest`,
`LoadoutCommandsTest`

#### REQ-LOADOUT-006 — Swapping a part carries over what still fits below it

When the member replaces a part that has ports, the editor carries over every part below it whose
port exists by name on the new part and accepts it, and saves each as an entry with its acquisition
and qualities. What does not fit is dropped from the slots and named to the member. A slot below the
new part that takes nothing over follows REQ-LOADOUT-003.

The server works this out on the slots as the editor holds them, unsaved changes included
(`POST /api/v1/loadouts/{id}/swap-plan`), and stores nothing. A factory part is carried over with the
acquisition `unknown`. A slot the member emptied holds no part to carry over, and an entry that had no slot
before the swap stays as it is.

**Acceptance**

- [x] After a turret is swapped for one with the same port names, its guns are entries of the new
  one, with acquisition and qualities.
- [x] A gun the new turret refuses is not carried over, and the member sees which.

**Tests:** `LoadoutSwapServiceTest`, `LoadoutDraftMvcTest`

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

- [x] A quality without `crafted`, one outside 0 to 1000 and one on an unknown position are refused.
- [x] A blueprint that does not produce the item is refused; without one the server fills it in.
- [x] An acquisition on an empty entry is refused.
- [x] A sent 500 reads back as a missing quality.
- [x] A refusal names every slot that breaks the rule.

**Tests:** `LoadoutAcquisitionTest`, `LoadoutRequestValidationTest`, `LoadoutCommandsTest`

#### REQ-LOADOUT-008 — A loadout books nothing

Entries link to no Lager row, no Mein Inventar entry and no owned blueprint. The same part may stand
in any number of loadouts. The owner is told, looked up on read, whether they own the blueprint of
an entry's item.

**Acceptance**

- [x] Saving, activating and deleting a loadout change no stock and no blueprint.
- [x] The blueprint hint follows a blueprint added or removed later.

**Tests:** `LoadoutAcquisitionTest`

#### REQ-LOADOUT-009 — Each slot can carry a private note

A note belongs to a slot of one loadout, not to the part: it stays when the part is replaced. It has
at most 2000 characters. A slot without an entry and an explicitly empty one can carry one.

- **Only the owner reads and writes it,** and the owner's connected applications with the right to.
  It is never part of a share, a mission or a unit overview, and never enters an audit detail or a
  log.
- Copying a loadout copies its notes; deleting it deletes them. A caller without the right to notes learns
  neither from a copy nor from a move that there are any.
- A note whose slot is gone stays, listed under „Notizen ohne Slot", until the member deletes or
  moves it. If the slot returns, it shows there again.
- Notes are part of the data export and of the erasure.
- Each note has a counter of its own (REQ-LOADOUT-015). A second note for a slot that has one is refused
  as stale, since its writer did not see the first. A path that is no slot a member can set takes no
  note (REQ-LOADOUT-004).

**Acceptance**

- [x] A note stays through a swap of the part and through a Build that removes the slot.
- [x] A note edited while a peer refresh is in flight keeps the version the member saw. A concurrent
  edit still gives a conflict (`ship-loadout-notes.test.mjs`, REQ-FE-015).
- [x] No read for anyone but the owner and the owner's applications returns a note.
- [x] A note over 2000 characters is refused.
- [x] Without the right to notes, a copy and a move take them along and say nothing of them.
- [x] After a conflict the editor keeps the typed note, shows the stored one, and the next save
  replaces it.

**Code:** `LoadoutNoteService`, `/api/v1/loadouts/{loadoutId}/notes` · **Tests:**
`LoadoutNoteServiceTest`, `LoadoutConcurrencyTest`, `LoadoutAccessMvcTest`, `LoadoutRequestValidationTest`,
`LoadoutCommandsTest`, `ship-loadout-notes.test.mjs`

#### REQ-LOADOUT-010 — A loadout stores who fires a weapon mount

The **weapon assignment** says for a **top mount**, the topmost slot on the ship that holds a weapon
or a weapon mount, whether the pilot fires it or it is a group of its own, everything below it
included. Only what the member set is stored; without it the preset of the calculator counts (REQ-LCALC-006).

- Point defence always forms groups of its own and takes no assignment.
- It is keyed by the slot's path and belongs to the slot, not to the part. While the slot is gone or
  holds no weapon it stays stored, does not count and is not reported.
- Weapons and weapon mounts are the parts of the types `WeaponGun`, `Turret` and `TurretBase`; point
  defence is the subtype `PDCTurret`. A factory part that is no item is judged by what the catalogue
  states about it (REQ-P4K-123). Where that is nothing, the types of its port decide, and only a port
  that takes weapons and mounts alone holds one.
- Copying a loadout copies it. Moving an entry to another slot does not move it.
- **No other calculator setting is stored:** no power distribution, no fire mode, no gimbal mode and
  no `SCM`/`NAV` switch (ADR-0491).

**Acceptance**

- [x] An assignment stays through a swap of the weapon and is removed by „Vorgabe".
- [x] An assignment on a slot below a top mount, and one on point defence, are refused.
- [x] A point-defence turret that is no item is refused as well, though its port states only `Turret`.
- [x] A part of unknown type is no weapon mount on a port that takes a module too.

**Tests:** `LoadoutWeaponAssignmentTest`

#### REQ-LOADOUT-011 — The paint is a field of the loadout

A loadout names at most one paint, checked against the ship type's paints (REQ-P4K-041). None means
the factory paint.

**Acceptance**

- [x] A paint that does not belong to the ship type is refused.

**Tests:** `LoadoutEquipmentServiceTest`

#### REQ-LOADOUT-012 — A loadout can link to an Erkul build

A loadout carries at most one link: an `https` address on `erkul.games` or `www.erkul.games`, with
any path. The Basetool never calls it ([ADR-0492](../adr/0492-erkul-is-linked-and-never-read.md)). It
shows as an external link with `rel="noopener noreferrer"`.

**Acceptance**

- [x] Another host, another scheme, an address with user info and one with a port are refused.
- [x] No code path requests the link: the backend checks it as text (`@ErkulLink`) and stores it. The
  loadout module uses no HTTP client and no other module reads a loadout's link.

**Tests:** `LoadoutRequestValidationTest`, `ErkulLinkIsNeverRequestedTest`

#### REQ-LOADOUT-013 — The server stamps the Build

When slots, paint or weapon assignment are saved, the server stores the Build of the last applied
P4K import with the loadout. No client sets it. Renaming, linking and activating leave it alone. The
loadout shows it as the Build it was last saved with.

**Acceptance**

- [x] Saving an entry stamps the current Build; renaming and activating keep the old stamp.

**Tests:** `LoadoutEquipmentServiceTest`

#### REQ-LOADOUT-014 — Every flight-ready ship type with a port tree carries loadouts

Ground vehicles and loaners included. A concept ship (REQ-P4K-081) carries none, even with a tree.
For a type without a tree the editor's place shows a notice.

A loadout whose ship type stops carrying loadouts is **dormant**: it can be read and deleted, and
nothing else, and it counts nowhere.

**Acceptance**

- [x] A loadout for a concept ship and for a type without a tree is refused.
- [x] A dormant loadout refuses every write but its deletion, and no calculation uses it.

**Tests:** `LoadoutServiceTest`, `ShipLoadoutEffectsTest`, `LoadoutCalculationServiceTest`

#### REQ-LOADOUT-015 — Independent parts lock independently

| Counter | Guards |
| --- | --- |
| per loadout, 1 | name and Erkul link |
| per loadout, 2 | slot entries, paint and weapon assignment |
| per note | that note |
| per ship | which loadout is active |

None of them collides with an edit of the ship's other fields. The slots share one counter because a
swap changes the slots below it. A stale counter answers `409`; a write without one is refused with `400`.

**Acceptance**

- [x] Renaming a loadout while another tab saves its slots, notes or active mark conflicts with
  none of them.
- [x] Two edits of slots on one version: the second is refused.
- [x] Editing the ship's location while a loadout is saved conflicts with nothing.

**Tests:** `LoadoutServiceTest`, `LoadoutEquipmentServiceTest`, `LoadoutConcurrencyTest`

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

- [x] After a Build that removes a slot, its entry is listed without a slot and counts nowhere; after
  a Build that brings the slot back, it counts.
- [x] An item that stopped fitting is flagged, and reads give the factory part with the place named.
- [x] A new Build writes no loadout.

**Tests:** `LoadoutViewServiceTest`

#### REQ-LOADOUT-017 — Qualities of a moved recipe wait until the next save

When a new Build moves a recipe, qualities whose blueprint or position is gone stay stored, are
flagged and do not count; a new position reads 500. The part stays `crafted`. The next save of that
entry drops them. If the position returns first, they count again.

**Acceptance**

- [x] A quality on a removed position is flagged and has no effect on a value.
- [x] Saving another slot keeps it; saving its own entry drops it.

**Tests:** `LoadoutAcquisitionTest`, `LoadoutCalculationServiceTest`

#### REQ-LOADOUT-018 — An entry can be moved to another slot

„Auf anderen Slot übertragen" moves an entry, valid or without a slot, with its acquisition, its
qualities, its note and everything below it to another slot of the same loadout.

- The fit rule judges each part at the target. What does not fit or finds no slot there stays where
  it was.
- An entry at the target is replaced after a confirmation, and so is every entry below it. The
  confirmation names the entry and each entry below it that goes.
- A note at the target stays, and the moved entry's note then stays at its old slot. A note without a
  slot can be moved alone.
- The Basetool proposes no target.
- A target that refuses the entry itself refuses the move. A note on a slot below moves with its slot's
  entry; where the slot has none, it moves when the target has such a slot without a note.
- A move works on the saved loadout, raises its equipment counter and leaves one
  `LOADOUT_EQUIPMENT_CHANGED` row, like a save. The editor therefore asks to save or discard first.

**Acceptance**

- [x] Moving a turret moves its guns; a gun that does not fit stays and is named.
- [x] Moving onto a slot with a note keeps both notes.
- [x] The confirmation names the entry at the target and every entry below it that goes with it.
- [x] The editor starts no move while something is not saved.

**Tests:** `LoadoutMoveServiceTest`, `LoadoutConcurrencyTest`, `LoadoutDraftMvcTest`,
`ship-loadout-notes.test.mjs`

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
  mark, but not the notes. The exchange's journal keeps them with the ship's state for its 90 days,
  without the notes; the mark keeps its time, so a later patch change treats it like any other
  (REQ-LOADOUT-023). An item the catalogue no longer holds is left out,
  and the answer of the undo says which.
- **The member's undo names each left-out item** with its loadout, its slot or the paint, and the name it
  had when the journal kept the state; a row without names shows the slot alone. The slot has the name of
  the loadout page, below the slots it sits in (REQ-LOADOUT-030); a slot the game no longer knows shows its
  path. It lists 100 at most and always the total. This holds for every loadout an undo sets back (REQ-LXCH-008). An admin's undo lists
  none: its run keeps the entries it skipped and the loadouts that came back inactive, not the parts that
  were left out.

**Acceptance**

- [x] Each row of the table holds, for loadouts, entries and notes.
- [x] The confirmation shows the number, and none when there is none.
- [x] The undo of a ship deletion names, per loadout, the parts that were left out, and their slots as the
  loadout page does. *`ExchangeLoadoutUndoLeftOutTest`, `MemberSlotTrailsTest`,
  `ConnectedAppsPageControllerMvcTest`*

The number of a ship's loadouts and the number of all loadouts of a member come with the marks of
REQ-LOADOUT-026. When it cannot be read, the confirmation says that loadouts go too. A new type for a
ship with loadouts is confirmed as well: the dialog says what stays, what is marked and that shares end
(REQ-LOADOUT-040).

**Tests:** `ShipLoadoutEffectsTest`, `ShipTypeMergeLoanersIntegrationTest`, `ExchangeUndoControllerTest`,
`HangarServiceTest`, `LoadoutMarksControllerTest`, `hangar-page.test.mjs`

#### REQ-LOADOUT-055 — A member hears when a ship they did not remove took loadouts along

Loadouts go with their ship (REQ-LOADOUT-019). When the member did not remove the ship themself, one
notice names the types of the ships, each once, and the number of loadouts that went. Decided by the
owner on 2026-12-24.

| The ship goes by | Notice |
| --- | --- |
| a patch change that wipes in-game ships, the loaners it ends included | yes |
| an administrator's write in another member's hangar, the loaners it ends included | yes |
| a catalogue import, an override or a loaner matrix that ends a loaner | yes |
| the daily repair run of the loaners | yes |
| a merge of ship types that drops a duplicate loaner | yes |
| a merge of two accounts that drops a duplicate loaner | yes, to the account that stays |
| the member's own delete, „Hangar leeren" or change of a ship, the loaners it ends included | no |
| the member's hangar import | no |
| a connected application's own write | no |
| an administrator's bulk undo of an application's writes, for the loaners it ends | yes |
| the member's undo of them, for the loaners it ends | no, its answer names the loadouts |
| the erasure of the account | no |

- The import and a connected application act for the member, so their writes count as the member's own.
- An undo that takes back a ship the application created takes only the application's own loadouts along
  (REQ-LXCH-008), so it sends nothing for that ship.
- An administrator who works in their own hangar is the member. Their own bulk undo tells them all the
  same, because its result names no loadout.
- One change sends a member one notice, however many ships go and in however many steps. None is sent
  when no loadout went.
- The notice carries no name of a loadout or of a ship.

**Acceptance**

- [x] A wipe that takes several ships of a member sends one notice with their types and the sum of the
  loadouts; a member whose ships had none hears nothing.
- [x] Each row of the table holds.
- [x] The text reads in the singular for one loadout, in German and in English.
- [x] A change that rolls back sends nothing.

**Tests:** `LostLoadoutNoticesTest`, `LoanerTriggerTest`, `ExchangeUndoLoanersTest`,
`ShipTypeMergeLoanersIntegrationTest`, `LoanerAccountMergeIntegrationTest`, `LoadoutsLostNoticeWordingTest`

#### REQ-LOADOUT-020 — Catalogue merges move entries

An item merge moves slot entries and paints onto the surviving item and raises the equipment counter of
each loadout it touches, so an open editor's save that still names the retired item answers `409`. A
ship-type merge follows REQ-LOADOUT-019.

**Acceptance**

- [x] After an item merge every entry of the retired item names the survivor.
- [x] A save that meets a merge waits for it, the merge finishes, and a save that names the retired item
  answers `409`.
- [x] A copy of a loadout that names the retired item answers `409` in the same case, and an undo leaves
  the item out.
- [x] A write whose item stays locked, as during a P4K APPLY, answers `409 PESSIMISTIC_LOCK` before the
  page gives up, and nothing is stored later.
- [x] A merge that meets a loadout another write holds gives up at once and moves its entries in a later
  attempt.

A save, a copy, a take-over and an undo hold the items they name before they write a loadout, in the
order in which a merge locks both. A member's write waits for its ship and its items together at most as
long as REQ-DATA-034 allows. A change set of a connected application holds the items of all its ops at once
and waits for them that long after it locked its ships (REQ-LXCH-006), and an undo waits that long for each of
its locks (REQ-LXCH-008). A merge never waits for a loadout, because a transaction that
writes several can hold one and then wait for an item of the next: it rolls back and is tried again, as
with a held stock lot.

**Tests:** `LoadoutItemReassignmentTest`, `LoadoutItemMergeRaceTest`, `BusyItemRefusalTest`

#### REQ-LOADOUT-021 — Account merge and erasure

An account merge (REQ-SEC-046) moves the loadouts with their ships; a loaner that the merge drops
takes its loadouts with it. An erasure removes every loadout and note of the member.

**Acceptance**

- [x] After a merge the target account holds the moved ships' loadouts with notes and active marks.
- [x] After an erasure no loadout, entry or note of the member is left.

**Tests:** `LoadoutAccountLifecycleTest`

#### REQ-LOADOUT-022 — A loadout that needs attention is flagged, and its owner hears once

- A loadout with a stale entry, a stale paint or a flagged quality carries a flag, and so does its
  ship in „Meine Schiffe".
- **After a P4K import** each affected member gets at most one inbox notice, with the number of their
  ships and loadouts that this import made stale, inactive loadouts included. What was stale before
  is not announced again. The member can mute it.
- **A loadout that wakes up stale** from being dormant is flagged and not announced.
- **After a patch change that cleared active marks** each affected member gets one notice with the
  number of ships.

**Acceptance**

- [x] An import that makes three loadouts of one member stale sends that member one notice.
- [x] The next import, which changes nothing about them, sends none.
- [x] A loadout that is stale when it wakes up is flagged and not announced.

A dormant loadout carries no flag. The import compares the loadouts before and after its writes, so an
admin's hide of an item shows the flag at once and sends no notice. A loadout that was dormant before an
import is not announced by it either, since its owner may have heard of it before; its flag shows.

**Tests:** `LoadoutConditionsTest`, `P4kLoadoutStalenessImportTest`, `HangarLoadoutWaysMvcTest`

#### REQ-LOADOUT-023 — A patch change can clear the active marks

The option „Aktive Loadouts zurücksetzen" of a patch change (REQ-PATCH-002) clears the active mark of
every loadout marked before the live time (REQ-PATCH-003). It is on for a full wipe and off for a
rebuild, and adjustable. The loadouts stay. There is no exception for loadouts of pledged parts:
whether the game returns them fitted is not evidenced. `fitted` is not touched.

**Acceptance**

- [x] A mark set before the live time is cleared, one set after it stays.
- [x] The preview counts the ships whose mark would go.
- [x] Emptying a hangar, an account deletion and a catalogue trigger that marks two types as concept
  ships take marks in another order than the reset and do not deadlock with it.
- [x] A mark that comes back while the patch change waits for a member is cleared too; one that comes
  back beside another hangar write of its member refuses the patch change, which rolls back whole.

The effect runs after the ship wipe, so a mark that went with its ship is not counted, in the preview
either. The same holds for the mark of a loaner that ends because the wipe takes the ships granting
it. The reset takes the marks' locks in ascending ship order and no ship's; a member's write that waited
for one is refused as stale. Before the patch change locks its first ship it takes the loaner locks of
every member whose mark the reset clears (REQ-PATCH-065, REQ-HANGAR-036), so a hangar write that takes
several marks runs before or after it. `patchchange` reaches it through `loadout.api.LoadoutPatchReset`.

**Tests:** `LoadoutPatchResetServiceTest`, `LoadoutPatchResetRaceTest`, `MemberLockEffectTest`, `LoadoutFullWipeIntegrationTest`, `PatchChangeOptionsTest`,
`PatchChangeTriggerIntegrationTest`, `AdminPatchChangePageControllerMvcTest`

#### REQ-LOADOUT-024 — Reads resolve a loadout in one place

Every surface reads a loadout **resolved**: each slot with the part that counts, where it comes from
(entry, default loadout, or a factory part standing in for a stale entry) and its verdict. The
resolution exists once, in the `loadout` module, and works on the stored port trees without a query
per slot. The owner reads it from `GET /api/v1/loadouts/{id}/resolved`: the slots of REQ-LOADOUT-029 in
game order, each with the path of the next listed slot above it. A slot whose factory part the
catalogue does not know says so instead of reading as empty. A dormant loadout
reads without slots, with every entry listed as one without a slot. `POST
/api/v1/loadouts/ships/{shipId}/preview` resolves slots, paint and weapon assignments the owner sends, saved or
not, in the same way; without any it answers the default loadout. It stores nothing. The answer also
lists the blueprints of the crafted parts with the recipe positions that take a quality.

**Acceptance**

- [x] The editor's read, the calculator and the trade-route read agree on the part of every slot.
- [x] The number of queries does not grow with the number of slots.

**Tests:** `LoadoutViewServiceTest`, `LoadoutSurfacesAgreeTest`

### The module

#### REQ-LOADOUT-025 — The module `loadout` owns everything about loadouts

The backend module `loadout` has rank 8 ([ADR-0490](../adr/0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md)).
It depends on `hangar`, `blueprint`, `catalogue` and lower-ranked modules. `mission`, `traderoute` and
`exchange` depend on it and read through `loadout.api`; it names none of them.

Every write goes through `LoadoutCommands` and `LoadoutNoteCommands` in `loadout.api`, the web's as well as
another module's. They need no web request: each write checks its limits and rules itself, joins the
caller's transaction and records its audit event. A broken rule or limit is one refusal type with a code
and the slots concerned. The caller says whether it has the right to the notes.

- **The limits are the same for every caller.** Names and notes are stripped and composed (Unicode NFC)
  before they are checked and stored. A name holds no control character and none of the bidirectional
  controls U+202A to U+202E and U+2066 to U+2069, which reorder the text around it; the joiner of an emoji
  is allowed. A note holds no control character but line breaks and tabs. A write that lacks its slots, a
  path or a weapon assignment is `LOADOUT_REQUEST_INCOMPLETE`. A path over 1000 characters names no slot,
  and a change of single slots leaves at most 500.
- **Several writes in one transaction** go through `LoadoutBatch`. A write that is refused, stale or finds
  nothing answers with that outcome and leaves the others in place; each decides everything with the ship
  locked and before it writes. A caller that writes several ships takes them in ascending order of their
  ids, and reads its own entities again after a write, since a write may detach them.
- **A change of single slots** (`changeSlots`) names the slots to set and to reset; every other slot and,
  unless it names one, the paint stay as they are. It holds the rules of a save.
- **A deletion** takes both counters of the loadout (`deleteUnchanged`) or none (`delete`). The web deletes
  without them, because the member confirms the deletion of this loadout.

**Acceptance**

- [x] The domain map declares the module, and the module rules hold without a frozen violation.
- [x] Each limit on names, links, notes, counters, paths and the number of slots is refused without a web
  request.
- [x] A write without its slots, a path, an assignment or a recipe position is refused with a code.
- [x] Of three writes in one committed transaction, a refused, unknown or stale second one leaves the first
  and the third stored.
- [x] A change of one slot leaves a stale entry in another slot as it is.
- [x] A deletion that names a stale counter is refused.

**Tests:** `DomainMapTest`, `ModuleBaselineTest`, `ModularityTest`, `LoadoutCommandsTest`,
`LoadoutBatchTest`, `LoadoutItemMergeRaceTest`

#### REQ-LOADOUT-026 — The hangar reports ship changes through observer SPIs

The hangar calls an observer SPI of its own, inside its transaction, when a ship's type changes, its
type becomes or stops being a concept ship, or a ship is deleted, restored, merged or wiped.
`loadout` implements it and applies REQ-LOADOUT-019. „Meine Schiffe" reads the loadout marks of its
ships in a second request to the module, one request per page.

The SPI is `ShipLoadoutObserver`. A type that stops being a concept ship changes nothing stored: a
loadout is dormant by its ship's type at the time it is read. Neither does a merge of ship types. The
second request is `GET /api/v1/loadouts/marks`.

**Acceptance**

- [x] A ship write whose loadout effect fails is rolled back as a whole.
- [x] No class of `hangar` names a type of `loadout`.

**Tests:** `ShipLoadoutRollbackTest`, `LoadoutMarksControllerTest`, `ModuleBaselineTest`,
`ModularityTest`

#### REQ-LOADOUT-044 — One batched read gives drive and cargo of up to ten ships

`loadout.api` answers for up to ten hangar ships at once, each with a loadout choice: "the active one",
"the default one" or a loadout by its id. Per ship it returns:

- the loadout used, and whether the chosen one was gone, so that the active one counts;
- the drive item with the inputs of the travel-time model, crafted values applied, and whether it is
  crafted;
- the cargo as "as the type", an amount or "unknown", with the container sizes;
- each factory part standing in, with its slot, its kind and the reason.

**Rules**

- The **effective cargo capacity** is the sum over the freight grids mounted in the loadout
  (REQ-LCALC-003). When the loadout changes no part that carries a grid, the answer is "as the
  type", which is the ship type's normal cargo capacity (REQ-P4K-031). The container sizes come
  from the same grids (REQ-P4K-104).
- A grid whose capacity or use the catalogue does not state, such as one in a cargo module the member
  mounts, or that it does not know, makes the answer
  "unknown", and so does a module of the member whose ports the catalogue does not state, because it may
  carry a grid. A loadout that mounts no grid answers with 0 SCU.
- The reason of a part standing in is one of: the loadout's part is retired, it does not fit, or the
  drive slot is empty.
- An explicitly empty drive slot answers with the factory drive, named as standing in. In the
  calculator the slot stays empty.
- One read takes at most ten ships. A ship the hangar does not hold has no answer.
- The answer has no loadout name, note, acquisition or link.
- The caller checks access. The module does not know what a route or a mission is.
  `loadout.api.StoredLoadouts` tells it to which of a member's ships a loadout belongs; another
  member's loadout is absent like an unknown one.
- `loadout` implements the SPI through which `travel` reads a stored ship's drive, in place of the
  hangar ([`module-boundaries.md`](module-boundaries.md)). It answers with the drive of the active
  loadout.

**Acceptance**

- [x] Ten ships cost no more queries than one.
- [x] When every choice is the default or an active choice with no marked loadout, resolving
  the loadouts takes just the hangar query. Reading the drives remains a separate step.
- [x] A ship without one of its factory cargo modules answers with the sum of the others, one without a
  changed grid "as the type".
- [x] A cargo module the member mounts makes the cargo unknown, since the export states no use for
  its grid.
- [x] A dormant loadout, chosen or active, answers like the default one.
- [x] The starmap and a trade route give the same flight time for a ship with an active loadout.

The read is `loadout.api.ShipOutfitReader`. The flight values come from `travel.api.ShipDrives`, which the
starmap and the trade routes ask as well, so an active loadout has one drive for all three. The
measuring tool takes a ship of the member's own hangar with the drive of its active loadout
(REQ-MAP-004).

**Tests:** `ShipOutfitServiceTest`, `EffectiveShipDrivesTest`, `JourneyTimesAgreeTest`

### The editor

The layout and the read views were chosen on two clickable prototypes with real slot trees; they are
design sources, never merged:
[`prototype/loadout-editor`](https://github.com/krt-profit/basetool/tree/prototype/loadout-editor/frontend/prototype/loadout-editor)
(variant A) and
[`prototype/loadout-surfaces`](https://github.com/krt-profit/basetool/tree/prototype/loadout-surfaces/frontend/prototype/loadout-surfaces)
(variant D). The patterns the design system lacks (the slot table with nested, opening rows, the value
bar on a phone, icons for copying and sharing) are added to it by the change that builds them.

#### REQ-LOADOUT-027 — „Meine Schiffe" leads to the editor, one page per ship

- Below a ship's name and type, a line links its active loadout, with „+n weitere", and a button in
  the action column opens the editor. A loadout that needs attention (REQ-LOADOUT-022) shows „Loadout
  prüfen" there. With loadouts and none active, the line says so and counts them. A ship without a
  loadout has the button alone, a concept ship without one neither (REQ-LOADOUT-014).
- The editor's switcher lists the ship's loadouts. Its first entry is the **default loadout**: read
  only, with parts and values and „Als neues Loadout übernehmen". It does not count towards the ten.
- „Als aktiv markieren" stands on an inactive loadout. Name, Erkul link, copying and deleting are in
  the overflow menu.
- Beside the active mark the editor says who sees that loadout: officer reach in the ship's unit, and
  managers and participants of a mission the ship is assigned to.
- On an inactive loadout it says that admins see it. When the loadout is shared or chosen for a mission, it
  names those circles too; otherwise it says that sharing or choosing it widens the circle.
- Deleting asks first. The confirmation says that notes go too, that the default loadout counts from
  then on when the active one is deleted, and which unfinished missions the member had chosen it for.
- A loadout that is gone when the deletion arrives, as after one whose answer got lost, counts as deleted.
- A dormant loadout opens read only, with the reason and „Löschen".
- Saving a name or link that another page changed meanwhile keeps the typed text in the dialog and shows
  what is stored; saving again replaces it. The dialog says that a copy takes the private notes along.
- After a switch the focus rests on the loadout's name above the editor, so the page keeps following other
  pages. REQ-LOADOUT-032 says where it rests after every other action.
- **A press works on the loadout it was made on.** A dialog and a write keep the loadout they were opened
  for. A late answer closes only its own dialog, a second press waits for the first one's outcome instead
  of being refused, and a dialog never opens over another one.

**Acceptance**

- [x] A ship without loadouts opens on the default loadout, and taking it over makes an inactive one.
- [x] The delete confirmation names the unfinished missions with that choice, and none without.
- [x] The page of another member's ship is refused.
- [x] After a conflict the name dialog keeps the typed text, names what is stored only when it could be
  read, and saves with the next press; a loadout that can no longer be named closes it with a message.
- [x] The focus moves above the editor only when the loadout was shown, and the heading of a ship without
  a name follows its type.
- [x] A second press while the first one is answered shows no error, and a late answer leaves a dialog that
  was opened meanwhile alone.

**Tests:** `HangarLoadoutWaysMvcTest`, `ShipLoadoutPageMvcTest`, `LoadoutBackendClientTest`,
`LoadoutServiceTest`, `ship-loadouts.test.mjs`, `ship-loadout-hands.test.mjs`, `dialog-presses.test.mjs`,
`ShipLoadoutsE2eTest`, `ShipLoadoutTypingE2eTest`

#### REQ-LOADOUT-028 — The editor is one table of slots with the values beside it

- The slots stand in one table, grouped into weapons, missiles and torpedoes, defence, power and
  cooling, drive, systems, and the paint. Nested slots are indented and stay in the group of their
  topmost slot. A row shows slot, part, marks and two key values.
- An estimated value carries „Geschätzt" beside it, and its group writes out the assumption it rests
  on. An incomplete sum names the parts without a value. Both are readable without hovering.
- A row opens in place: choose a part, empty the slot, back to default, move to another slot
  (REQ-LOADOUT-018), acquisition with the blueprint hint, quality per recipe position, private note,
  and for a top mount who fires it: „Vorgabe", „Pilot" or „eigene Gruppe".
- A part is chosen in a dialog with only the parts that fit, a search, sortable value columns, and
  marks for the factory part, an unverified fit and an owned blueprint. `POST
  /api/v1/loadouts/ships/{shipId}/candidates` lists them for a slot of the state the editor holds, each
  with its own values (REQ-LCALC-008). A retired part is left out, the slot's own factory part apart; a
  fixed slot lists its factory part only. `GET …/paints` lists the paints of the ship type.
- A fixed part with changeable slots below it shows as „Fest" and cannot be changed.
- The calculator ([`loadout-calculator.md`](loadout-calculator.md)) stays in view beside the table; on
  a phone a bar at the bottom shows damage and shield and opens all values. It sticks together with the
  save bar, so neither covers the other, however many lines they take. The bars keep their height: the
  open list of values takes what the window leaves between header and tab bar, and scrolls.
- „Einträge ohne Slot" and „Notizen ohne Slot" stand above the table, each with move and remove.

**Acceptance**

- [x] Every action of a row works by keyboard and at phone width.
- [x] The part dialog offers no part the fit rule refuses.

**Tests:** `LoadoutCandidateServiceTest`, `ShipLoadoutsE2eTest`, `LoadoutSharingE2eTest` (the note),
`ShipLoadoutTypingE2eTest` (the bars on four phone sizes)

#### REQ-LOADOUT-029 — Only equipment slots are listed

A slot is listed when one of its port types is equipment:

| Group | Port types |
| --- | --- |
| Weapons | `WeaponGun`, `Turret`, `TurretBase`, `UtilityTurret`, `TractorBeam`, `WeaponMining`, `MiningModifier`, `SalvageHead`, `SalvageModifier`, `EMP`, `QuantumInterdictionGenerator` |
| Missiles and torpedoes | `MissileLauncher`, `GroundVehicleMissileLauncher`, `BombLauncher`, `Missile`, `Bomb` |
| Defence | `Shield` |
| Power and cooling | `PowerPlant`, `Cooler` |
| Drive | `QuantumDrive`, `JumpDrive`, `FlightController` |
| Systems | `Radar`, `LifeSupportGenerator`, `Module` |

- A port that states no type counts by the type of its factory part.
- **Every other type is left out,** such as displays, seats, decals, fuses, personal weapons, batteries,
  avionics, gravity generators, containers and external fuel tanks. Saving an entry on such a port is
  refused.
- The list is one place in the backend, which the editor, the read views and the exchange follow.
- A second list holds the types known to be left out. **A type on neither list** is not shown and is
  reported after the import that brings it: one `UNKNOWN_VALUE` row per type and kind in the change
  report (`field_name` `types`), with the number of ports, and the gauge
  `basetool_catalogue_port_types_unknown`. A change of the code then puts it on one of the lists.
- The lists are `LoadoutSlotKind` and `LoadoutPortTypes` in `catalogue.api`. A port with several
  equipment types is the kind of the first one.

**Acceptance**

- [x] A display port and a battery port are not listed and take no entry.
- [x] An import with a type on neither list reports it by name.

#### REQ-LOADOUT-030 — A slot's name is derived, in German and English

The game's own port names are often empty or repeated, and none is German. A name is the word of the
slot's type followed by the position words found in the port name, such as „Waffenplatz Flügel
links" / "weapon mount wing left".

- Position words are `nose`, `wing`, `side`, `left`, `right`, `top`, `upper`, `bottom`, `lower`,
  `front`, `rear`, `aft`, `outer`, `inner` and `center`. Other words are ignored. Each has a word of
  its own in either language: `top` is „Oberseite", `upper` is „oben".
- Slots under one parent with the same kind and the same positions are numbered in game order. The
  backend derives kind, positions and number once, for the pages and for the clients of the exchange
  (REQ-LXCH-004), so a slot has the same number everywhere.
- The page words them. A torpedo bay, a remote turret and point defence have type words of their own.
  They do not change the number, so a remote turret can be a „2" without a „1" beside it.
- Both word lists stand in the message bundles. The path stays the key; the name is never stored.

**Acceptance**

- [x] No two slots under one parent share a name, in either language.
- [x] A port name without any known word gives the type word, numbered if needed.
- [x] The page and the exchange give a slot the same number.

**Tests:** `ResolvedLoadoutServiceTest`, `SlotNamesTest`

#### REQ-LOADOUT-031 — Equal neighbours form one row

Three or more neighbouring slots of the same type and size under one parent, with nothing below them
and the same part, acquisition and qualities, form one row such as „Rakete 1–12" with „Alle ändern".
It can be opened. A slot that differs, or that has a note or a mark of its own, stands alone.

**Acceptance**

- [x] „Alle ändern" sets every slot of the row in one save.
- [x] A note on one of twelve missiles splits it from the row.

**Tests:** `LoadoutTableTest`, `LoadoutDraftsTest`, `ship-loadout-draft.test.mjs`

#### REQ-LOADOUT-032 — Changes are saved together, and a conflict loses nothing

- A save bar appears with the first change and counts the changes of slots, paint and weapon
  assignment. A note saves on its own (REQ-LOADOUT-015).
- Leaving with unsaved changes asks first. An edit whose answer is still under way and a quality that is
  typed and not sent count as unsaved: another tab waits for them and then asks, and marking, naming,
  copying or sharing a loadout leaves the loadout on view.
- **Nothing typed is lost without a word, and nothing is saved to another loadout**, however late the
  answers come or whether they come at all. An answer is shown only while its loadout is on view; a
  quality without an answer stays in its field.
- **An answer never takes the page from under the member's hands.** It waits for a press inside the
  editor and for text an input method composes there (REQ-FE-038), keeps the text and the caret of the
  field being typed in and the focus on the control in use, and a choice whose write got no answer goes
  back to what is stored. Text whose slot, field or loadout is gone after an answer is shown in a message,
  so it can be copied. Only what the member gives up is not: the changes they discard, and what they typed
  before confirming the deletion of its loadout. While the tool is being updated, the page shows no error
  messages, these included ([REQ-FE-040](frontend-ajax-mutations.md)). A quality whose request got lost
  after its field was gone is told when the tool answers again, and leaving asks until then; one the
  server failed to handle is told at once. No text moves into the field of another part: it is told, and
  the focus goes to the line of the slot.
- **A deletion ends on the default loadout.** When its request gets lost, it comes once the tool answers
  again. When the server fails to load it, a message asks for a reload, and the deleted loadout stays on
  view until then. A change made after confirming the deletion is told as lost with the loadout, not as a
  change made elsewhere.
- **A held Enter presses one button of the editor once**, also when the focus goes on to the next one.
- **The focus is never lost.** It stays on the control in use, also after its write, its dialog or its
  question. When that control is gone or cannot be used any more, the focus goes to the line of its slot
  or to the button of its menu. From an entry or a note without a slot it goes to the same button of the
  next one, and from the button that reapplies unsaved changes to „Speichern". It goes to the loadout's
  name above the editor only
  - when another loadout is on view, and
  - from the controls that go with what they did: the buttons that save or discard unsaved changes,
    „Als aktiv markieren", „Freigabe beenden", „Link kopieren" of a sharing that has ended, the buttons of
    the last entry or note without a slot, and the tab of a loadout that is gone.
- **A dialog belongs to the loadout on view.** A press on „Name" or „Auf anderen Slot übertragen" that
  waits for a save keeps its loadout on view, so a copy made meanwhile only gets its tab.
- **What a lost answer left stored counts as saved.** When the server refuses the next press because it
  already holds the same slots, note, or name and link, the page says so instead of naming a change made
  elsewhere.
- Leaving asks as long as an edit, a save, a note, a move, a name, a deletion or a value report is under
  way, also after its form was sent, and while a dialog holds a name or a report that could not be stored.
  The active mark and sharing hold nothing typed and do not ask.
- **On a conflict** nothing is saved and the member's changes stay. The notice names what changed
  elsewhere and offers two ways: apply the own changes to the new state, check and save; or drop them.
  Where both changed the same slot, the own change wins. A save made after an edit that was sent while an
  own move was still under way meets the same notice, which then names the move as changed elsewhere;
  applying the own changes keeps both.

**Acceptance**

- [x] After a conflict, applying the own changes keeps the other tab's change to another slot.
- [x] Dropping them shows the new state, and nothing was written.
- [x] An edit right before another tab or another active loadout is kept or asked about, and never
  reaches the other loadout, also in random order and with lost answers.
- [x] A number typed while an answer arrives is the number that is stored, and a press on „Speichern"
  across an answer saves.
- [x] Leaving asks while a save is under way.
- [x] After every action, in a wide and a narrow window, the focus is on the page, and on the loadout's
  name only in the cases above.
- [x] A note and a name whose answer got lost are saved by the next press, without a conflict.
- [x] A note whose stored state cannot be read after a refusal is not called saved.
- [x] After a deletion made on another page, a message holds each text that was typed and not saved.

**Tests:** `ship-loadout-draft.test.mjs`, `ship-loadout-notes.test.mjs`, `ship-loadout-hands.test.mjs`,
`ShipLoadoutTypingE2eTest`, `ShipLoadoutsE2eTest`

> `ship-loadout-hands.test.mjs` runs the page's own scripts in a model of the browser and the server and
> also plays random members, from a seed. `LOADOUT_SEEDS=<from>-<to>` chooses other seeds.

### Who sees a loadout

#### REQ-LOADOUT-033 — Beside owner and admins, two circles read a loadout

| Circle | Where | Which loadout | Until |
| --- | --- | --- | --- |
| Owner | „Meine Schiffe", own connected applications | all, every field | – |
| Managers (whoever may edit the mission) and registered participants of a mission, as far as they can see it | the unit the ship is assigned to | the owner's choice for this mission (REQ-MISSION-040), else the active one | the mission is `COMPLETED` or `CANCELLED` |
| Officer reach in the ship's owning unit (REQ-SEC-015) | the owner rows of the unit tab (REQ-HANGAR-003) | the active one | – |
| Admin | the member hangar, missions, the unit tab | all of them in the member hangar | – |

- Everyone else reads none: a member who only reads the mission, a unit member without officer reach,
  and an external participant.
- **Whoever is refused the mission is refused its loadouts**, with the answer of an unknown mission. That
  holds for its owner and co-managers too, for example of an internal mission of a unit they left, and
  for the owner's choice (REQ-MISSION-040).
- **In a mission** managers and participants see a loadout only while its owner is a registered
  participant and the ship is assigned. The managers' ship picker shows no loadout and no value.
- **There is no switch to hide a loadout.** Whoever wants to show nothing marks none as active and
  chooses none for a mission.
- Views are live and hold no copy: a finished mission shows no loadout, and none is kept in it, except
  the drive in a route's stored plan, for the ship's owner and admins (REQ-TRADE-104, REQ-TRADE-197).
- Without a choice and an active loadout, the view says „kein aktives Loadout" and shows the values
  of the default loadout.
- A dormant loadout is not shown to either circle.

**Acceptance**

- [x] Each circle reads what the table says, and every other caller is refused by the backend.
- [x] After the owner leaves the roster, and after the mission is completed, the read is refused.
- [x] A ship without an org unit gives the OL its count and no loadout.

**Tests:** `UnitLoadoutReadsTest`, `MissionLoadoutReadsTest`, `HangarUnitOverviewServiceTest`

#### REQ-LOADOUT-034 — The two circles never see what is private

| Shown to both circles | Kept from both |
| --- | --- |
| parts, empty slots, paint | notes, and that there are any |
| qualities per recipe position | the acquisition |
| values with the owner's weapon assignment | the loadout's name |
| Build, stale and unverified marks, factory parts standing in | the Erkul link |

- A part with qualities reads „Qualität 640" and does not say how it was obtained; a quality still
  implies that it was crafted.
- Entries without a slot show as a count.
- A loadout has a read of its own for each circle and is never a field of a ship or mission response
  (REQ-SEC-040). The kept fields are absent from the answer, not only from the page.

**Acceptance**

- [x] The answer for either circle has no field for a note, a name, an acquisition or a link. The list of
  a mission's ships names the loadouts of an own ship to its owner alone, for the choice of
  REQ-MISSION-040.

**Tests:** `UnitLoadoutReadsTest`, `MissionLoadoutReadsTest`, `UnitLoadoutsMvcTest`

#### REQ-LOADOUT-035 — Another member's loadout opens in a window

A line with DPS and shield leads to it. The window shows the editor's table without its controls; a
row opens to all values of the part. The calculator stands beside it, in a narrow window in a bar at
the bottom, and compares with the default loadout only.

- The switch „Nur Abweichungen vom Standard" is off when the window opens.
- „Wert stimmt nicht" is not offered: a report would keep another member's parts.
- There is no address of its own for a loadout of a mission or unit.

**Acceptance**

- [x] With the switch on, only slots whose part differs from the factory part are listed, with the
  slots above them.
- [x] A loadout that changes while the window is open is shown anew; one the reader may no longer see
  closes with a notice.

**Tests:** `MemberLoadoutsMvcTest`, `UnitLoadoutsMvcTest`, `MissionLoadoutsMvcTest`,
`SharedLoadoutServiceTest`, `loadout-window.test.mjs`, `loadout-lines.test.mjs`,
`mission-loadouts.test.mjs`, `HangarLoadoutWaysMvcTest`, `hangar-squadron.test.mjs`,
`LoadoutSharingE2eTest`

The page behind a share code shows the same table. In the unit overview the lines are read when the rows
of a type open. After the window closes, the focus returns to the line that opened it, also when a new list
has replaced that line.

#### REQ-LOADOUT-036 — An admin reads a member's loadouts and can delete one

The member hangar (REQ-HANGAR-011) shows per ship the number of loadouts and the active one, and opens
the window of REQ-LOADOUT-035 with a switcher over all of them, the names, the acquisition and the
Erkul link. A shared loadout says so there, and the admin can end the share (REQ-LOADOUT-041); its code is
not shown.

- **Notes stay hidden from admins,** and so does whether there are any.
- A ship change, a loadout change or a reconnect refreshes an open loadout window independently
  of the list. If the admin is filtering or changing pages, the list refresh waits and uses the
  resulting address. *`hangar-page.test.mjs`*
- An admin can delete a loadout but not create or edit one. The confirmation says that notes would go
  with it and that the admin cannot see whether there are any. The member is told.

**Acceptance**

- [x] An admin's read has no field for notes, and an admin's create or edit is refused.
- [x] After an admin deleted a loadout, its owner has a notice.

**Tests:** `MemberLoadoutControllerTest`, `MemberLoadoutsMvcTest`, `loadout-window.test.mjs`

### Sharing by code

Recorded in [ADR-0494](../adr/0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md).
The code itself, its lookup budget and its masking are the same as for a shared route: REQ-TRADE-088 to
REQ-TRADE-090.

#### REQ-LOADOUT-037 — The owner shares a loadout by one code, live

- Only the owner shares, any stored loadout that is not dormant: active or not, on a loaner as well.
  „Teilen" asks first and says that every later change is visible at once.
- A loadout has at most one code. Its link is `/loadouts/code/<code>`. Every signed-in member who has
  the code can open it, across all org units. There is no list of shared loadouts and no named
  recipient.
- **The share is live.** The page follows the owner's changes without a reload.
- The editor always shows that a loadout is shared, with its code, its link and „Freigabe beenden".
  The dialog to end sharing names that action in both its title and its confirmation button.
- The owner is not told who opens or takes it over, and no such count is shown to them.
- A copy of a loadout is not shared.

**Acceptance**

- [x] Sharing a shared loadout again gives the same code; after ending it, a new one.
- [x] Every member with the code reads the loadout; a visitor without a login signs in first.
- [x] A change by the owner shows on an open share page without a reload.

**Tests:** `LoadoutShareServiceTest`, `LoadoutShareControllerTest`, `LoadoutAccessMvcTest`,
`SharedLoadoutMvcTest`, `ShipLoadoutPageMvcTest`, `loadout-sharing.test.mjs`,
`LoadoutSharingE2eTest`

The owner's side is `PUT` and `DELETE /api/v1/loadouts/{loadoutId}/share`. The answer of
`GET /api/v1/loadouts/ships/{shipId}` carries the running shares and whether the owner is banned.

#### REQ-LOADOUT-038 — A share shows the build, not how the owner got it

| Shown | Not shown |
| --- | --- |
| ship type, parts, empty slots, paint | crafting qualities |
| the loadout's current name | the acquisition, „hergestellt" included |
| weapon assignment, Build, stale and unverified marks, factory parts standing in | the owner, except to an admin |
| every value, calculated without crafting quality | the Erkul link and the notes |

- A fixed hint says that the values are calculated without crafting quality. It stands on every share,
  so it does not tell whether the owner stored any.
- The page compares with the default loadout or with an own loadout of the same ship type. Both sides
  are calculated without crafting quality and with the weapon assignment of the share.
- Entries without a slot show as a count.

**Acceptance**

- [x] The answer has no field for a quality, an acquisition, a link, a note or, but for an admin, the
  owner.
- [x] The hint stands on a share whose loadout has no quality.
- [x] An own loadout of the ship type is a basis without its quality. One of another member or type
  gives none, like an unknown one, and the share stays readable.

**Tests:** `SharedLoadoutServiceTest`, `SharedLoadoutMvcTest`, `LoadoutComparisonServiceTest`,
`shared-loadout.test.mjs`

> Built: `POST /api/v1/loadouts/shared` with the code in the body, at one lookup of the budget per read.
> The provenance is dropped before anything is resolved or calculated. A dormant loadout answers with
> `dormant` and without slots, paint and values. The body may name an own loadout as `basisLoadoutId`,
> whose values come back as `basis`; `GET /api/v1/loadouts/shared/comparable` lists the own loadouts of
> a ship type, at most 200.

#### REQ-LOADOUT-039 — A recipient takes a shared loadout over as an own one

„Übernehmen" creates a new, inactive loadout on an own ship of the **same ship type**, loaners
included. Without such a ship the member can only view the share.

- It copies parts, empty slots, paint and weapon assignment as they are at that moment. Every part
  starts with the acquisition `unknown`; an unverified part comes along with its mark. It is
  independent of the share and stays when that ends. Neither the Erkul link nor the notes come along.
- The name is prefilled and editable; on a clash it gets „(2)", or the next free number, and is cut so
  that the number fits.
- **All or nothing.** It is blocked while an entry or the paint is stale, and when the ship holds ten
  loadouts; the page says why.

**Acceptance**

- [x] A share changed between opening and taking over is copied in its current state.
- [x] A share with a stale entry, a ship of another type and a ship with ten loadouts are refused.
- [x] A save of the owner at the same moment never leaves a mixture of two states.

**Tests:** `LoadoutTakeOverServiceTest`, `LoadoutNamesTest`, `SharedLoadoutMvcTest`

`POST /api/v1/loadouts/shared/take-over` answers `409` with `LOADOUT_SHARE_OF_OTHER_SHIP_TYPE`,
`LOADOUT_SHARE_STALE` or `LOADOUT_LIMIT_REACHED`; `GET /api/v1/loadouts/shared/ships` lists the own ships
of a type.

#### REQ-LOADOUT-040 — A share lasts until something ends it

| What happens | The share |
| --- | --- |
| the owner or an admin ends it, or the owner is banned from sharing | ends |
| the loadout, its ship or the account is deleted; a loaner ends | ends |
| the ship type is edited | ends; the confirmation says so |
| a client's deletion of the ship is undone | the loadout returns, the share does not |
| the loadout becomes dormant | stays, and reads „derzeit nicht verfügbar" meanwhile |

There is no expiry. An ended code answers like an unknown one (REQ-TRADE-090), on an open page too, and
is never used again.

**Acceptance**

- [x] Each row of the table holds.
- [x] An open share page turns into „Signal verloren" when the share ends.

**Tests:** `LoadoutShareServiceTest`, `ShipLoadoutEffectsTest`, `SharedLoadoutMvcTest`,
`HangarLoadoutWaysMvcTest`, `hangar-page.test.mjs`, `LoadoutSharingE2eTest`

> Built: every row.

#### REQ-LOADOUT-041 — A member can report a shared loadout

„Melden" stands on the share page, with an optional sentence of at most 500 characters.

- The sentence has no control character but line breaks and tabs, and none that turns the reading
  direction.
- A report stores the name as it was at that moment, the ship type, the owner and the reporter. A
  member has at most one open report per share. The number per hour is limited, together with the
  reports of REQ-LCALC-009.
- Admins are told of the first report on a share. They see the reporter; the owner is not notified
  and never learns who reported. The data export lists the reports about a member's loadouts without
  the reporter. The reporter is not told the outcome.
- A report sent while the reporter's account is being deleted is refused and leaves no text.
- Admins close a report as „bestätigt" or „verworfen"; one click closes every open report of a share.
  Ending the share and banning are actions of their own.
- An admin who opens a code sees the owner and the number of open reports, and can end the share there
  or in the member hangar. The owner is told and may share again.

**Acceptance**

- [x] A second report by the same member on the same share is refused while the first is open.
- [x] A renamed loadout's report still shows the reported name, beside today's.
- [x] No answer to the owner but the data export tells of a report.
- [x] A report and its closing beside an account's deletion or merge do not deadlock, and keep no name
  and no text of an account that is gone. One case remains: a merge moved the loadout while the report
  waited, and a second merge joins the new owner and the reporter at that moment. PostgreSQL then ends
  one of the two, and its caller gets `409`.

**Tests:** `LoadoutShareReportServiceTest`, `LoadoutShareReportControllerTest`,
`LoadoutShareReportRaceTest`, `LoadoutReportAccountRaceTest`, `SharedLoadoutMvcTest`,
`shared-loadout.test.mjs`

> Built: everything. A member reports with `POST /api/v1/loadouts/shared/reports`;
> an admin lists `GET /api/v1/loadouts/reported-shares`, closes with `POST …/{loadoutId}/close` and ends a
> share with `DELETE …/{loadoutId}/share`. Closing names the number of open reports the admin saw and
> answers `409` when another one came.

#### REQ-LOADOUT-042 — An admin can ban a member from sharing

The **sharing ban** covers every share by code, routes included. It ends all of the member's shares and
refuses new ones until an admin lifts it. Lifting revives no code.

- The member's own loadouts and routes, and opening and taking over other shares, stay as they are.
- The member is told of the ban and of its end, and sees in place of „Teilen" why it is not available.

**Acceptance**

- [x] A ban ends loadout shares and route shares in one step, and both kinds are refused afterwards.
- [x] After lifting, old codes stay ended and a new share works.
- [x] A share started at the same moment as the ban does not survive it.

**Tests:** `SharingBanServiceTest`, `SharingBanRaceTest`, `SharingAccountLocksTest`, `ShareLookupServiceTest`,
`SharingBanControllerTest`, `ShipLoadoutPageMvcTest`

The endpoints for admins are `GET /api/v1/loadouts/sharing-bans` and `PUT` and `DELETE …/{memberId}`; a
refused share answers `409` with `SHARING_BANNED`.

#### REQ-LOADOUT-043 — One admin page holds reports and bans

„Loadout-Meldungen" has three tabs: shared loadouts, wrong values (REQ-LCALC-010) and sharing bans. The
first lists the reported name and, if it changed, today's, the owner, the reporter, the sentence, the
number of further reports and whether the share still runs. The third lists the banned members and
bans or lifts.

**Acceptance**

- [x] Only an admin opens the page and calls its endpoints.
- [x] A ban set on the page, on a share or in the member hangar shows in the third tab.

**Tests:** `AdminLoadoutReportsMvcTest`, `SharingBanControllerTest`, `loadout-sharing.test.mjs`,
`loadout-window.test.mjs`

### Audit, notices and live update

#### REQ-LOADOUT-045 — Loadout writes are audited in an area of their own

A new `AuditDomain` `LOADOUT` („Loadouts"), `ADMIN` only like every area, with its enum
`LoadoutAuditEventType` (ADR-0430):

| Event type | When | Details beyond the subject |
| --- | --- | --- |
| `LOADOUT_CREATED` | a loadout is created, copied, taken over from a share or restored by an undo | which of the four; number of entries |
| `LOADOUT_DELETED` | the owner or an admin deletes it | number of entries; whether it was shared; number of choices for missions it ended |
| `LOADOUT_LABEL_CHANGED` | name or Erkul link changed | which of the two, never the value |
| `LOADOUT_EQUIPMENT_CHANGED` | a save changed slots, paint or weapon assignment, or an entry was moved, one row each | slots set, emptied and reset; whether paint or assignment changed; the version written |
| `LOADOUT_ACTIVE_CHANGED` | the member sets or clears the active mark | set or cleared |
| `LOADOUT_SHARED`, `LOADOUT_SHARE_ENDED` | a share starts, ends | who ended it: owner, admin, ban or an undo |
| `LOADOUT_REPORTS_CLOSED` | an admin closes reports | kind, `confirmed` or `rejected`, number of reports |
| `SHARING_BAN_SET`, `SHARING_BAN_LIFTED` | an admin bans a member or lifts the ban | loadout and route shares ended |
| `LOADOUT_ACTIVE_CLEARED_BY_PATCH` | a patch change cleared active marks, one summary | ships and members |
| `LOADOUT_REPORT_CLEANUP_FINISHED` | the daily cleanup deleted reports, actor `system` | number deleted |
| `LOADOUTS_PURGED_ON_USER_DELETION` | an account's deletion removed its loadouts, one summary | loadouts, shares |
| `LOADOUT_AUDIT_EXPORTED`, `LOADOUT_AUDIT_PURGED` | the area's export and purge | as every area |

- The subject is the loadout, labelled by its ship type; the target is its owner. A client's write names
  the client (REQ-AUDIT-005).
- **Never in a row:** a loadout's name, a share code, an Erkul link, a part, an acquisition, a quality, a
  report's text, the reporter, and anything about notes.
- `loadout` sets and lifts a ban through `sharing.api` and records it; `traderoute` records the route
  shares it ends.
- **In other areas:** the owner's choice for a mission is `MISSION_UNIT_LOADOUT_CHOSEN` in `MISSION`. A
  route share ended by a ban is `SHARED_ROUTE_REVOKED` in `TRADE_ROUTE` with the ban as cause. Where a
  ship or loaner changes, is deleted or ends, the hangar's event gains the numbers of loadouts, active
  marks and shares concerned (`loadouts`, `activeMarks`, `shares`), when it concerns a loadout.
- The area is exempt from `AuditDomainSilenceAnomaly`.

**Acceptance**

- [x] Each write of the table records exactly one event of its type, in the transaction of the write. The
  end of a share by an undo has the box below.
- [x] A share an undo ends is recorded as `LOADOUT_SHARE_ENDED` with the undo as its cause, in the
  transaction of the undo. *`ExchangeLoadoutUndoSharesTest`*
- [x] A test with a name, a link, a code, a part and a note in the request finds none of them in a row.
- [x] Deleting a ship with loadouts records the hangar's event with the numbers and no event per loadout.

**Tests:** `LoadoutAuditRollbackTest`, `LoadoutAuditContentTest`, `AuditServiceTest`

#### REQ-LOADOUT-046 — Notes, reports and reads leave no audit row

Documented exceptions of REQ-AUDIT-001:

- **Note writes,** from the web and from clients: a row would tell admins that notes exist
  (REQ-LOADOUT-036).
- **Making a report:** a row would keep the reporter's name far longer than the report. The disputed mark
  that reports set belongs to them.
- **Calculating, reading, and opening a code.**
- **An item merge in the catalogue,** which moves entries and paints onto the surviving item
  (REQ-LOADOUT-020): the member's choice stays the same part, and the merge leaves its own record, the
  merge of a sync in the sync report and that of the P4K review in the audit log.

Loadouts that an import makes stale are measured (REQ-LOADOUT-053), not audited.

**Acceptance**

- [x] Writing and deleting a note and making a report record no row.

**Tests:** `LoadoutNoteServiceTest`, `LoadoutShareReportServiceTest`, `LoadoutValueReportServiceTest`

#### REQ-LOADOUT-047 — Seven events tell someone, and an admin's acts cannot be muted

| Notice | To | Can be muted |
| --- | --- | --- |
| an admin deleted a loadout or ended a share | the owner | no |
| an admin set or lifted a sharing ban | the member | no |
| an import made loadouts stale, at most one per import | the member | yes |
| a patch change cleared active marks, one per change | the member | yes |
| ships the member did not remove took loadouts along, one per change (REQ-LOADOUT-055) | the member | yes |
| the first report on a share | the admins | yes |
| a value became disputed (REQ-LCALC-011) | the admins | yes |

No notice carries a loadout's name, a code, a report's text or the reporter.

> Built: the notice of a patch change, `LOADOUT_ACTIVE_CLEARED_BY_PATCH`, with the patch label and the
> number of ships, and the notice of an import, `LOADOUT_STALE_AFTER_IMPORT`, with the numbers of ships
> and loadouts (`LoadoutPatchResetServiceTest`, `LoadoutConditionsTest`,
> `SeededNotificationRulesIntegrationTest`), and `HANGAR_LOADOUTS_LOST` of REQ-LOADOUT-055, which the
> hangar sends, and the notices of a sharing ban, `SHARING_BAN_SET` and `SHARING_BAN_LIFTED`
> (`SharingBanControllerTest`), and those of a reported share and of a share an admin ended,
> `LOADOUT_SHARE_REPORTED` and `LOADOUT_SHARE_ENDED_BY_ADMIN`, and that of a disputed value,
> `LOADOUT_VALUE_DISPUTED`, and that of a loadout an admin deleted, `LOADOUT_DELETED_BY_ADMIN`
> (`MemberLoadoutControllerTest`).

**Acceptance**

- [x] Muting one of the first two is refused (REQ-NOTIF-027; `NotificationMuteServiceTest`).
- [x] A second report on the same share sends no notice while the first is open
  (`LoadoutShareReportServiceTest`).

#### REQ-LOADOUT-048 — Live-update rooms reach only those who may see the loadout

| Room | Heard by | Says that |
| --- | --- | --- |
| `loadouts:{userId}` | that member only, no admin | a loadout, a note or a share changed |
| `hangar:{userId}`, new section `loadouts` | the member, and admins in the member hangar | a loadout changed; **never that a note did** |
| `mission-loadouts:{missionId}` | managers, registered participants and admins, until the mission ends | a loadout of a member with a ship there changed, or a choice for the mission |
| `hangar-unit:{orgUnitId}`, `hangar-units` | as today | the existing section `ships` changed, also by a loadout of a ship's owner; **never by a note** |
| `loadout-share:{id}` | signed-in members with the page open | the share changed or ended |
| `loadout-admin` | admins | reports or bans changed, or a reported loadout's name or share |

- No signal carries data; each page fetches what its reader may see.
- A mission has a room of its own because readers outside the circle listen to `mission:{id}` and would
  notice each change.
- Every loadout of a ship's owner counts for that room, since the owner finds all loadouts of the ship
  in the choice for the mission. The circle can notice that the owner changed something, never what.
- `mission-loadouts:{missionId}` is authorized by a check of its own for managers and participants. The
  re-check of REQ-FE-015 repeats it at most every two minutes, so a participant who leaves the roster
  stops hearing the room. The read itself refuses at once.
- The id in `loadout-share:{id}` is the share's own: random, never the code, and told only by a read with
  the code. The room is authorized by a check that answers while the share runs. An ended share, the id
  of a loadout and an unknown id are refused alike.
- The end of a share is the last signal in its room. A new share of the loadout has another id, so a page
  that stayed open hears nothing of it; the re-check of REQ-FE-015 then evicts the page.
- A client's write, an import and a patch change announce like a web write. An import announces to every
  member with a loadout that it made stale, healed, put to rest or woke up, or whose stored quality it
  flagged or cleared. A type change announces to the ship's owner, and a concept mark to every owner of a
  ship of that type, when it is set and when it is lifted.
- A value that becomes disputed or is settled (REQ-LCALC-011) announces like a concept mark, and to the
  rooms of the running shares of that ship type.

**Acceptance**

- [x] An admin's subscribe to `loadouts:{userId}` of another member is refused
  (`LiveSyncSubscriptionAuthorizerTest`).
- [x] A note write sends nothing to `hangar:{userId}` (`LoadoutRoomsTest`).
- [x] Only the id a read with the code gave admits to `loadout-share:{id}`; an ended share, the loadout's
  id and an unknown id get the same answer.
- [x] After the end by the owner, a deletion or a ban, the room of the ended share carries no signal of a
  later share.
- [x] A participant who left the roster is evicted from the mission's room by the next re-check
  (`MissionLoadoutReadsTest`, `LiveSyncSubscriptionAuthorizerTest`, `LiveSyncWebSocketHandlerTest`).
- [x] The admin page hears a renamed or ended reported loadout, a deleted or merged account and a report
  that is closed; a loadout without an open report is not announced there (`LoadoutAdminRoomTest`).
- [x] Setting and settling a disputed value reaches the owners and the open shares of that ship type
  (`LoadoutRoomsTest`).

### Data protection

#### REQ-LOADOUT-049 — Reports are limited and go 90 days after they are closed

- A member makes at most **10 reports an hour,** shares and values together
  (`app.loadouts.reports-per-hour`). The number is an estimate.
- An open report stays until it is closed. A daily job deletes closed ones after **90 days**
  (`app.loadouts.report-retention.max-age`).

**Acceptance**

- [x] The eleventh report within an hour is refused, whatever the mix of kinds.
- [x] The job deletes a report closed 91 days ago and no open one.

**Tests:** `LoadoutReportRetentionTest`, `LoadoutShareReportServiceTest`, `LoadoutValueReportServiceTest`

#### REQ-LOADOUT-050 — Export, account deletion and merge cover loadouts, shares, reports and the ban

- **Data export** (REQ-SEC-058): loadouts with entries, weapon assignment and notes, shares with their
  code, choices for missions, the member's own reports and a sharing ban; journal entries come with the
  exchange's sections. **Reports about the member** come with time, reported name, ship type and
  outcome. The reporter and the text are left out, and the export says so.
- **Account deletion** removes loadouts, notes, shares, choices and the ban, and reports about the
  member's shares. Of the member's own reports, an open one on another member's share stays without name
  and text; value reports go, since they hold the member's parts and qualities.
- **Account merge** (REQ-SEC-046): loadouts move with their ships, and so do own reports and those about
  the member. Two merged accounts count as one reporter. **If either account was banned, the surviving
  one is,** and its running shares end.

**Acceptance**

- [x] The export of a reported member names neither the reporter nor the text
  (`LoadoutReportPersonalDataTest`).
- [x] After a deletion, no row names the member, and an open report on another's share is still there
  (`LoadoutReportPersonalDataTest`).
- [x] Merging a banned account into a free one bans the survivor and ends its shares
  (`SharingBanServiceTest`).

#### REQ-LOADOUT-051 — The person search names the owner of a note, never its text

A private note is free text, so REQ-SEC-060 searches it. A hit shows the area and the member and **leaves
the text out**; the admin turns to the member. Loadout names and report texts are searched like any
other text. An admin can thereby learn that a member has a note with the searched name in it; this is
an accepted exception to REQ-LOADOUT-036.

**Acceptance**

- [x] A hit in a note carries no excerpt, not in the page's source either.

**Tests:** `LoadoutNoteMentionTest`, `AdminPersonSearchPatternRenderTest`

#### REQ-LOADOUT-052 — The privacy documents change with the first slice that stores loadouts

The record of processing activities, the retention table and the privacy policy describe what the
Basetool does. They change in the pull request that first stores the data, and then say:

- **What:** loadouts with notes, acquisition and qualities; shares; reports; the sharing ban; the drive
  values kept in flights and in shared and unit routes.
- **Who sees it:** managers and participants of a mission, and officer reach in the ship's unit, each with
  the fields of REQ-LOADOUT-034; everyone with a share code; admins; connected applications by their
  scopes.
- **Legal basis:** Art. 6(1)(b) GDPR for a member's own loadouts, notes and shares; Art. 6(1)(f) for the
  view of others, the reports and the ban, with a short balancing of interests.
- **How long:** with the ship or the account; closed reports 90 days. An issued share code stays for good
  without a member or a target, so that none is issued twice.

The threshold assessment is due before the processing starts and is recorded in
[`dpia-threshold-assessment.md`](../privacy/dpia-threshold-assessment.md).

**Acceptance**

- [x] No release stores loadouts without these entries.

> Built: the entries for loadouts, shares, reports, the ban and both circles. The drive values kept in
> flights and in shared and unit routes come with the change that stores them.

### Monitoring

#### REQ-LOADOUT-053 — The module is measured without naming anyone

- calculator: duration and outcome;
- loadouts: total, active, shared, stale and dormant;
- reports: open and closed by kind, the age of the oldest open one, and disputed values;
- lookups of share codes by outcome, and active bans;
- ship weapons with more than one fire mode, and port types on neither list of REQ-LOADOUT-029;
- the daily cleanup through `TaskMetrics`.

No label carries a member, ship, loadout, mission, share or code. A dashboard of its own shows them. The
metric names and the monitoring's view are in REQ-OBS-030.

**Acceptance**

- [x] Every metric exists at zero before its first event; the last-success time of the daily cleanup
  exists from its first run on.

**Tests:** `LoadoutMetricsTest`

#### REQ-LOADOUT-054 — Five warnings watch the calculator, the reports and the catalogue

| Alert | Fires when |
| --- | --- |
| calculator slow | the 95th percentile is above 300 ms for 15 minutes, with enough requests to judge |
| calculator failing | more than 5 % of calculations fail over 30 minutes |
| several fire modes | a ship weapon in the catalogue has more than one, so that "exactly one fire mode" no longer holds |
| report waiting | the oldest open report is older than 7 days |
| port type unknown | an import brought a type on neither list of REQ-LOADOUT-029 |

- The cleanup joins `ScheduledJobStale`. Stale loadouts have no alert; the dashboard shows them.
- The [largest-ship measurements](../research/loadout-calculator-latency.md) support keeping
  the 300 ms threshold. The alert stays silent when exactly 95 % finish within the target.

**Acceptance**

- [x] Every alert has a promtool rule test that fires and stays silent.
