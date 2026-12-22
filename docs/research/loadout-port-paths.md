# Loadout port paths — is the path a good slot key, and what a swapped part needs

> **Doc type:** Research note — a snapshot of findings, not a spec and not a decision.
> Dated 2026-12-22, code read at `210fb6286`. Answers issue #4318 for the loadout model (#2820).
>
> **Builds measured:** 4.10.201.48085 for every count unless stated; 5.0.205.33738 for the comparison
> in §6.
>
> **The Erkul import is out of scope** since 2026-12-22 (#4328): Erkul does not permit automated
> access. Its recorded sample is used here only as outside evidence for the slot key.

## 1. Answer

1. **The path works as the slot key.** All 19 paths of the recorded Ironclad sample are found exactly
   once in the ship's tree, with no conversion, and all 19 parts fit by our rule.
2. **Names are not strictly unique**, but on player ships no swappable port shares its path with
   another: the 11 duplicates are all fixed ports.
3. **A swap changes the ports below it, and the fit rule ignores that.** It reads the factory tree
   only. For 1,905 ports a possible swap has a nested port the rule answers with `404`; for 863 it
   judges one against the wrong constraints.
4. **A swapped-in part usually arrives empty.** Its own tree rarely names occupants.
5. **The member view hides swappable components on half of the player ships.** 157 of 313 have a
   shield, power plant, cooler, quantum drive or radar port that is `invisible` but not `uneditable`.
6. **Every player ship has a tree**, in both Builds.
7. **Paths are very stable, but not permanent.** From 4.10.201 to 5.0.205, 21,185 of the 21,204 paths a
   member can edit survive on the 302 ships in both. Of the 19 lost, 14 were renamed with their turret.

Evidence marks: **[measured]** counted in the Build, **[code]** read in this repository, **[doc]** stated
by a spec, an ADR or the p4kx documentation, **[inferred]** concluded, not observed.

## 2. Method and its limits

p4kx 0.5.4 wrote the catalogue as a **filtered diagnostic export** (records under `entities/`). A script
applied the import's reading rules and re-implemented `LoadoutFitRule`; the Java code itself was not
run. The 4.10.201 file holds 1,024 ship trees with 216,814 ports and 9,779 item trees with 67,687
ports. The item figures equal those of ADR-0457, so the item trees are complete. The 5.0.205 file was
written the same way and holds 1,040 ship trees and 9,344 item trees.

- **Left out by the filter:** records outside `entities/`, so shops, blueprints, contracts and the
  `ARGO_ATLS` suit. An item's `playability` can depend on such records, so item counts may differ
  from a full import.
- **Vehicle tags** are not in this export form. For 4.10.201 they were read from the root element of each
  vehicle definition, without modification patches; one player ship has none. For 5.0.205 they were not
  read, so fit was not judged there.
- **"Player ship"** means `playability` = `player` (313; 318 in 5.0.205). **"Possible swap"** means a `player` item the
  rule does not refuse; the import's own list of selectable items may differ.
- **"Shown"** follows `LoadoutPortForest`: neither the port nor a parent is `invisible` or untyped.

## 3. The path as slot key

The 19 paths cover 8 guns nested three levels deep, 4 shields, 3 coolers, 2 power plants, the quantum
drive and the radar. Each matches one of the Ironclad's 406 ports, even in case [measured]. The sample
changes no mount, rack, missile or module, so it says nothing about those.

**Duplicate paths, compared ignoring case [measured]:**

| Trees | Count | With a duplicate path |
|---|---:|---:|
| Player ships | 313 | 11 |
| All ships | 1,024 | 63 |
| Items | 9,779 | 40 |

- On player ships the duplicates are engineering buffs and screens, armour, a life support unit and a
  thruster, all `uneditable`.
- No name contains `/`. Two ports on player ships and 12 in item trees have an empty name.
- Nothing in the import enforces uniqueness, and `find` returns the first match [code]. An item's
  declared ports may repeat a name [doc: REQ-P4K-112].

## 4. Swapping in a part that has ports

**Which parts bring ports [measured, `player` items]:**

| Item type | Items | With an own tree | Tree names an occupant |
|---|---:|---:|---:|
| Gun mount or turret (`Turret`) | 112 | 109 | 1 |
| Missile rack | 121 | 118 | 6 |
| Bomb rack | 16 | 16 | 9 |
| Quantum drive (holds the jump drive) | 56 | 56 | 0 |
| Shield, cooler, power plant | 217 | 0 | – |

The last column counts shown ports. Every item of these types that declares ports also has a tree, so
`game_item_loadout_port` is a sufficient source and `game_item_port` is not needed for this.

**Swapping a quantum drive empties the jump drive slot** if the new part's own tree is taken as it is:
the ship's tree names the jump drive, no drive's own tree does. The same holds for the gun in nearly
every mount. More generally, the occupants in a ship's tree differ from the item's own tree at 3,491 of
8,121 mounted parts, while the port names agree at 8,104.

**What the rule does today [code].** `ShipLoadoutService.fittingItems` looks a path up in the ship's
factory tree only. For a nested port of a non-factory item it answers `404` if the factory part has no
port of that name; otherwise it judges against the factory part's port, whose occupant always fits.

**How often [measured].** Of 22,418 shown, editable ports on player ships, 2,249 on 261 ships accept a
non-factory part with equipment ports of its own (guns, mounts, racks, missiles, jump drives and similar;
gun attachments are not counted). A port can fall into several rows:

| At least one possible part has a nested port … | Ports |
|---|---:|
| missing in the factory tree (`404`) | 1,905 |
| of the same name with other constraints | 863 |
| – of these, with another size | 617 |
| of the same name with the same constraints | 763 |

Shared names are therefore no proof of a match. On the Avenger Titan's wing rack, `missile_01_attach`
is size 2; a four-missile rack uses the same name for size 1.

**Reusing the rule needs one change [code].** `LoadoutFitRule` treats a port without a parent as the
vehicle's own port. A top-level port of an item tree has no parent either, so the vehicle's tags would
count for it. The caller has to say where the port sits.

## 5. Ships without a tree, hidden and fixed ports

**Without a tree:** none of the 313 player ships; one `special` record has an empty one. 21 player ships
have a tree with import issues, such as an unknown class [measured]. A Basetool ship type without a tree
is thus one the game files do not hold, such as a concept ship [inferred]; only the database can tell how
many there are. The loadout read returns no ports in both cases [code].

**Ports of the player ships [measured]:** 57,732 in all, 30,380 `uneditable`, 8,333 `invisible`, 2,825
without a type; 45,044 are shown and 22,418 of those editable. 16,978 editable ports sit below a fixed
parent, for example every gun of the Ironclad's turrets, so a fixed parent must not lock its children.

**Hidden but not fixed is the problem.** The member view drops these ports, although the files mark
nearly all of them `editable` and all but a few hold a factory part [measured]:

| Type | Ports | Hidden, not fixed | Ships |
|---|---:|---:|---:|
| Shield | 570 | 221 | 126 |
| Cooler | 546 | 212 | 119 |
| Power plant | 414 | 138 | 120 |
| Radar | 332 | 140 | 140 |
| Quantum drive | 260 | 98 | 98 |
| Flight controller | 298 | 154 | 154 |
| Life support | 239 | 33 | 33 |

A hidden quantum drive port also takes its visible jump drive port with it, on all 98 ships. The Avenger
Titan is affected in the first five types. `invisible` therefore probably does not mean "cannot be
fitted", as REQ-P4K-101 and ADR-0457 treat it [inferred: the files say `editable`; not checked in the
game]. `fittingItems` does find these ports by path [code]; only the listing leaves them out.

**Does p4kx's `visibility` agree?** Almost always. The full catalogue gives each port a `visibility`: the
flag of the vehicle's own part where there is one, else of the port definition [doc: p4kx `docs/catalog.md`].
Of the 8,333 ports with the flag, 8,329 are `invisible` there too and 4 are `visible`, all life support
ports. Another 17 are `invisible` without the flag, 14 of them shield and 2 power plant ports (Redeemer,
Hull C, Prospector) [measured]. Read by `visibility`, 159 ships instead of 157 are affected. 5.0.205 shows
the same 4 and 17. The field confirms the hidden ports; it does not say whether their part can be exchanged.

**Misspelt flags.** The code compares the exact word `uneditable`. On player ships [measured]:

| Word | 4.10.201 | 5.0.205 | Ports | Read today as |
|---|---:|---:|---|---|
| `Uneditable` | 6 | 6 | a tractor turret on 2 Prowler Utility, 4 interior ports of the Tiburon | editable, wrong |
| `£uneditable` | 1 | 1 | a seat access on the Redeemer | editable, wrong |
| `4uneditable` | 1 | 1 | the door controller of the STV | editable, wrong |
| `£editable` | 3 | 3 | the left cooler on 3 Terrapin variants | editable, right |
| `eneditable` | 2 | 0 | `hardpoint_power_plant_b` on both Ironclads | editable, plausible |

So eight ports are misread and 13 carry a variant in all; 11 in 5.0.205. `eneditable` is one letter from
either word, but the ship's other power plant port says `editable`. A similarity search over all flag
words found no further variant. Over all ship and item trees the counts are 18, 4, 1, 8 and 2 in 4.10.201
and 22, 4, 1, 8 and 0 in 5.0.205, in the order of the table.

p4kx-org/p4kx is asked for an editability per port and for reporting unknown flag words:
[p4kx#1235](https://github.com/p4kx-org/p4kx/issues/1235).

## 6. Name stability between Builds

Compared were the 302 player ships of both Builds by GUID, paths ignoring case, a repeated path counted
once [measured]. "Editable" means shown and not `uneditable`.

| | All ports | Editable ports |
|---|---:|---:|
| Paths in 4.10.201 | 54,799 | 21,204 |
| Kept | 54,744 | 21,185 |
| Gone | 55 | 19 |
| Added | 140 | 93 |
| Ships that lose a path | 11 | 6 |
| Ships that gain a path | 20 | 15 |

No kept path changed its spelling, and no ship its class name. All 19 Ironclad sample paths exist in
5.0.205. 11 player ships have a duplicate path in 5.0.205 as well.

**The 55 lost paths.** 42 look renamed or moved, because a like port appears elsewhere on the ship; 13 have
no counterpart. That reading is [inferred] from type, size and occupant.

| Ship | Lost | What happened |
|---|---:|---|
| Ballista | 25 | `hardpoint_torpedo_turret` became `hardpoint_remote_turret`, with its racks and missiles (15); a mount was put between turret and gun, so 8 gun attachments moved a level down; 2 missile controllers removed |
| Hammerhead GS | 10 | `screen_radar` became `radar_helper`, `hardpoint_oc` became `hardpoint_lighting_oc` |
| Centurion | 4 | `hardpoint_lifesupport` became `hardpoint_life_support`, with its slots |
| Apollo Medivac, Triage, Triage Collector, Hermes | 2 each | a screen moved a level down; the door's third control panel removed |
| MPUV-1T | 3 | a display renamed; the empty radar port and the cargo grid removed |
| Starlifter C2, M2 | 2 each | two hidden, fixed, empty bomb rack ports removed |
| 85X | 1 | a hidden, empty second shield port removed |

Of the 19 editable ones, 14 are the Ballista's racks and missiles; the MPUV-1T's radar and four door panels
were removed. No shield, cooler, power plant or quantum drive port was renamed.

**A kept path can still change.** 47 editable paths are no longer editable: 24 displays and 3 seats on the
Origin 300 series, 11 guns (Centurion, Ballista, Spartan, MTC), 8 turrets on two Polaris and one battery. 14
editable ports changed their size range and 12 their types. On the Ballista, `hardpoint_turret/hardpoint_gunmount_left`
held a gun and now holds a fixed mount with the gun in `hardpoint_class_2` below it.

**Whole ships disappear.** 11 player ships of 4.10.201 are absent from the 5.0.205 export, all special
editions such as `ANVL_Carrack_BIS2950` or `DRAK_Cutlass_Black_ShipShowdown`. An import of a complete
catalogue removes the tree of a ship it no longer lists [doc: REQ-P4K-040], so a stored loadout on such a ship would lose its base.

**Items.** Of 1,017 equipment items with a tree in both Builds, 7 lost a path, all Hammerhead GS turrets and
only screens or lighting.

## 7. Consequences for the loadout model

1. Keep `portPath` as the key. Report a path that is not unique instead of taking the first match.
   After a Build change, keep a stored entry whose path is gone and flag it. One renamed parent loses
   its whole subtree, so offer to move the entries together. Re-judge kept paths too: size, type or
   editability can change under the same name. Say what a loadout shows when its ship has lost the tree.
2. Resolve a loadout from the top down: at an overridden port, replace the subtree by the new part's own
   tree before looking up the next level.
3. Decide what happens to the parts below a swap: carry them over where the same path exists and the part
   still fits, or leave the slot empty. The jump drive shows why empty is a poor default.
4. Judge a nested port against the part that is mounted, so the fit read needs the loadout or the parent
   item, not only ship type and path.
5. Decide whether to show ports that are `invisible` but not `uneditable`, at least for the component
   types above. This changes REQ-P4K-103 and matters to anything that reads the drive from a loadout,
   such as trade routes. The answer may come from p4kx (p4kx#1235).
6. Do not compare flag words exactly: ignore case, and treat an unknown word that resembles `uneditable`
   as a finding to report, not as "editable".
