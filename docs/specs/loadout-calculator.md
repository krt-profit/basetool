> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-22.
> **Owner area:** LCALC · **Related ADRs:** [ADR-0493](../adr/0493-the-calculator-shows-evidenced-values-and-p4kx-owns-every-formula.md),
> [ADR-0464](../adr/0464-values-by-crafting-quality-follow-the-p4kx-formula-contract.md),
> [ADR-0491](../adr/0491-a-loadout-stores-only-what-the-member-set.md),
> [ADR-0501](../adr/0501-a-factory-part-without-an-item-keeps-its-values-by-game-guid.md)
> **Status:** In progress: the backend computes the values of a ship's slots on request
> (REQ-LCALC-001, REQ-LCALC-003 to REQ-LCALC-011), and the loadout page shows them. The decisions
> come from the wayfinder map [#4316](https://github.com/krt-profit/basetool/issues/4316); building it belongs to the roadmap
> item [#2820](https://github.com/krt-profit/basetool/issues/2820). The formulas are those of p4kx's
> formula version 3, which adds to versions 1 and 2 and changes none of their rules.

# Loadout calculator

## Context & goal

The calculator shows what a loadout ([`hangar-loadouts.md`](hangar-loadouts.md)) adds up to: damage,
shields, power, flight values and more. The Basetool and VerseKit show the same number for the same
loadout, since both follow one formula contract, that of p4kx.

The game files give inputs, not behaviour. For much of what a player wants to know, such as
sustained damage or signatures, no evidenced rule is known. The calculator says how sure a value is,
and leaves out what has no rule.

The terms are in [arc42 §12.12](../arc42/12-glossary.md#1212-loadouts). Where the calculator stands on
the page is in REQ-LOADOUT-028 and REQ-LOADOUT-035.

## Requirements

### What a value rests on

#### REQ-LCALC-001 — Every value has a level of evidence

| Level | Meaning | Shown |
| --- | --- | --- |
| **evidenced** („belegt") | a stored game value, or a sum whose name says exactly what it adds | plainly |
| **estimated** („geschätzt") | a written formula that predicts behaviour in the game | with the mark and its assumption |
| no rule | nothing is written down | not at all |

- A sum with an estimated contribution is estimated.
- Four assumptions make a value estimated until p4kx confirms them or a measurement stands beside the
  contract: the effect of crafting quality on the **fire rate of ship weapons**, the **damage-type
  names of the six shield ranges** (REQ-P4K-111), the **timing of a fire sequence**, and that a
  **part the export mounts without defining it**, such as a display or a window, draws neither power
  nor coolant.
- **The timing of a fire sequence** is the assumption of formula version 3: each repetition of a step
  fires once and advances after its delay, the last one included, and triggers and restarts add no
  time. It holds for a sequence of a single step as well. The nominal rate of a step's action is no
  estimate of its delay and stands for none.
- **The assumption on undefined parts** is shown beside the sum, in German and in English. Decided by the
  owner on 2026-12-24.
- Any other estimate appears only once measurements on at least three ships stand in p4kx's contract
  as cases with their Build.
- `ValueAssumption` (`catalogue.api`) names the four assumptions. A value that rests on none is
  evidenced; a sum rests on the assumptions of everything it adds. A crafted part's values bring
  theirs from `blueprint.api.CraftedItemValues`, a shield range from `GameItemFact`.

**Acceptance**

- [x] A crafted ship weapon whose fire rate a quality changes shows its DPS as estimated, with the
  assumption, and so does each sum that holds it; its alpha stays evidenced.
- [x] A gun that fires a sequence shows its DPS as estimated, with the assumption, and so does each
  sum that holds it; its alpha stays evidenced.
- [x] A drawn sum of a ship with a part the export does not define carries that assumption.
- [x] The page shows the assumption beside the sum, in German and in English.
- [x] A value without a rule is absent from the answer, not empty or zero.

The answer carries the assumptions of a value; an empty list means evidenced. The recipe view shows the
same mark on one crafted ship weapon, and the same DPS with it for a gun that fires a sequence
(REQ-INV-075).

**Tests:** `RecipeQualitiesTest`, `CraftedItemValueServiceTest`, `GameItemFactTest`,
`LoadoutCalculationServiceTest`, `ValuePanelTest`, `LoadoutDraftMvcTest`

#### REQ-LCALC-002 — Every formula is p4kx's

Every formula, estimates included, stands in p4kx's versioned contract with conformance vectors. The
Basetool implements it and adds none of its own. The travel-time model of ADR-0471 is the one
exception; it belongs to the trade routes and the starmap.

- Every answer names the Build and the formula version it was computed by.
- A new formula version replaces the old one for everyone, once the Basetool ships it.
- When a measurement in the game disagrees, p4kx gets an issue and the contract a new version. Until
  then the value is marked as estimated or left out. The Basetool carries no correction factor.

**Acceptance**

- [x] The parity test compares every loadout sum and every rule of the preset in p4kx's vectors.
- [x] The answer names Build and formula version.

The parity tests run the calculator's own classes on the vectors: one compares every sum, one every
rule of the preset (REQ-LCALC-006).

**Tests:** `LoadoutFormulaParityTest`, `WeaponGroupsTest`, `QualityFormulaParityTest`,
`LoadoutCalculationServiceTest`

### The values

#### REQ-LCALC-003 — The first release shows these values

| Group | Values | Rule |
| --- | --- | --- |
| Damage | alpha and nominal DPS per weapon, weapon group and ship, in total and per damage type | formula version 1; the DPS of a fire sequence version 3 |
| Beam weapons | damage per second as stored, in a row of its own | stored |
| Burst and charge | damage per burst; charge and cooldown times | formula version 2; stored |
| Missiles and torpedoes | damage installed, per damage type | formula version 2 |
| Ballistics | penetration, damage falloff, flight distance, heat and spin-up per weapon | stored; flight distance by formula version 1 |
| Shields | installed shield capacity; regeneration, delays, resistance and absorption per generator | formula version 1; stored |
| Armour and hull | armour health and values; hull health | stored |
| Power and cooling | generated and drawn, installed; power pools of the ship | formula version 2; stored |
| Signatures | EM and IR per part | stored |
| Flight | speeds and rotation, `SCM` and `NAV` side by side | stored |
| Quantum drive | speed, spool-up and cooldown | stored |
| Cargo | capacity of the normal cargo hold | formula version 2 |

- A value with a crafting rule is computed at the qualities of the entry (REQ-INV-074); any other
  value of a crafted part is its stored value.
- Fixed parts count like any other.
- The rotation is pitch, yaw and roll in degrees per second, without boost; REQ-P4K-119 holds the
  assignment of the stored axes and its evidence.
- The data the import does not hold yet is added to [`p4k-catalogue.md`](p4k-catalogue.md) by the
  change that imports it. Until its data is there, a value is absent.

**Not in the first release**, each because no rule is evidenced: quantum range, power distribution
and cooling balance, sustained DPS, signatures of the whole ship, and damage after armour. They come
one at a time, quantum range first, each after its measurements and its rule in p4kx.

**Acceptance**

- [x] The default loadout of a ship gives the values of the vectors' rules for its parts.
- [x] None of the values named as not in the first release appears.

The sums per weapon group come with REQ-LCALC-006. On the page, values that no rule adds up, such as
ballistics, resistances and signatures, stand per part below the sums, equal parts once with their
number.

**Tests:** `LoadoutCalculationServiceTest`, `LoadoutFormulaParityTest`, `PartDetailsTest`

#### REQ-LCALC-004 — A sum says what it adds and what it lacks

- **A missing contribution never counts as zero.** The sum shows its known part, reads
  „unvollständig" and names each part without a value.
- **Power and cooling** read „installiert": generated and drawn, each per unit. Units are never
  mixed, and neither a balance nor a difference between the two is shown.
- **Shields** read „installierte Schildkapazität", since backup shields can be included.
- **Beam DPS** is not part of the DPS sum, and missile damage is not part of the alpha.
- **Cargo** is the normal cargo hold: the grids the ship uses for freight. The storage of a
  workbench or fabricator and of mined goods is left out (REQ-P4K-031).
- **Fire mode.** Each weapon counts with one mode. If a ship weapon has several, the first counts and
  the calculator names it.
- Conditional alternatives of a weapon are not added up. A fire mode with several entries, such as one
  per ammunition, has no value of its own, and neither has a charged one. The steps of a sequence that
  differ in nothing but their rate share one damage per discharge: such a gun keeps its alpha.
- **A fire sequence** has one DPS for all its steps: the damage of every discharge over the time all
  delays take (REQ-P4K-119 stores them). The fire rate stays the nominal rate of the step's action, and
  a crafted fire rate changes that rate alone, not the delays. There is no DPS, and the gun is named,
  while a step has no positive delay, no known unit or no damage, fires a burst or a charge, or has two
  ammunitions to choose from, while the mode is unknown, and until an export of p4kx 0.5.7 was imported.
- **A damage type that is not stated** leaves the damage unknown; the types that are stated are not
  shown as if they were all.
- **A factory part that is no item** counts with what the catalogue states about it (REQ-P4K-123) and is
  named with its slot alone.
- **What a part draws** of power and of coolant, each on its own:
  - it states an amount: the amount counts;
  - it draws nothing by the catalogue: it is not named;
  - it is known to draw the resource without a stated amount, as an EMP device is: it is missing;
  - the export mounts it without defining it, and it is no vehicle: it counts as drawing nothing, by
    the assumption of REQ-LCALC-001;
  - it is a docked vehicle, or the export names it without a GUID: it is missing.
- **A sum to which nothing contributes** is absent, unless an assumption says so: then it has no value and
  carries the assumption. A sum without any known value keeps its assumptions as well.
- Each sum names a missing part once.
- The use of a cargo grid belongs to its port on the ship. It counts for the factory grid of that
  port, also inside a factory module, and never for another part a member mounts. A grid without a
  stated use is left out when it takes nothing but mined goods; any other has no value and is named.
- A part of unknown type on a port that takes a grid may be one and is named; a part known to be
  none is not.
- Where a part is missing in the cargo sum, the page adds that the game data does not say how much normal
  cargo fits in.

**Acceptance**

- [x] A loadout with one weapon without a modelled value gives the sum of the others, marked and with
  that weapon named.
- [x] Two power plants with different units give two sums.
- [x] A ship counts its freight grids and neither its workbench nor its storage of mined goods.
- [x] A grid without a stated use is not counted when it is mining-only, else it is named; so is a
  grid a member mounts in place of the factory one.
- [x] A weapon and a missile with a damage type that is not stated have no value and are named.
- [x] A gun whose steps differ only in their rate keeps its alpha, and one whose steps differ in their
  damage has no alpha; both have the DPS of the whole sequence.
- [x] A sequence with a step the formula has no value for has no DPS and is named in the DPS sum.
- [x] A crafted fire rate changes no DPS of a sequence, a crafted damage does.
- [x] A shield, a cargo grid, a flight controller and a consumer that are no items count with their
  stored values; a door and a crate are not named.
- [x] A part the export does not define leaves the drawn sums complete, with the assumption.
- [x] A part that draws an unstated amount and one the export names without a GUID leave the drawn sum
  incomplete, and each is named once.
- [x] An undefined part on a port that takes a grid is named in the cargo sum.
- [x] A cargo hold of unstated use has no number, and the page says why; another incomplete sum does
  not carry that sentence.
- [x] An assumption stays with a sum that has no known value.

**Tests:** `InstalledSumTest`, `WeaponValuesTest`, `LoadoutCalculationServiceTest`,
`LoadoutFormulaParityTest`, `CargoGridsTest`, `LoadoutPortForestTest`, `ShipLoadoutPageMvcTest`

#### REQ-LCALC-005 — The calculator works on the resolved loadout

It takes each slot's part from the one resolution of REQ-LOADOUT-024. Where a factory part stands in
for a stale entry (REQ-LOADOUT-016), it counts and the calculator names the place. An entry whose slot is gone counts
nowhere and is named without a part. A quality whose recipe position is gone does not count
(REQ-LOADOUT-017). A crafted part counts at its factory values and is named when it is not known which
blueprint made it: several make the item and the entry names none, or the named one is gone. A dormant loadout is not calculated
(REQ-LOADOUT-014).

**Acceptance**

- [x] A stale shield counts as the factory shield, at no quality, and is named.
- [x] A dormant loadout gives no values.
- [x] An entry whose slot is gone is named without a part.
- [x] A crafted part that several blueprints make, none of them named, counts at its factory values and
  is named.

**Tests:** `LoadoutCalculationServiceTest`

### Weapon groups

#### REQ-LCALC-006 — A weapon group is what one person fires

The groups of a ship are the pilot's, one per turret or mount that is a group of its own, and one per
point-defence weapon. A top mount belongs to one group with everything below it. The member's weapon
assignment (REQ-LOADOUT-010) decides; without one the preset does. The first rule that matches
counts:

1. Point defence is a group of its own. No assignment changes that.
2. On a ship type with a crew size of 1, everything else belongs to the pilot.
3. `allowVehiclePilot` decides where p4kx states it: `true` is the pilot, `false` a group of its own.
4. A crewed turret (`TurretBase`), or a turret that itself holds mounts, is a group of its own.
5. Everything else belongs to the pilot.

An unknown crew size matches rule 2 for no ship. The preset is part of formula version 2; where p4kx
corrects it, the contract counts and this list follows. It is an inference and was not checked in the
game.

- **The pilot's sum and each group's sum stand apart.** The ship's sum adds all of them. A group
  without a weapon is left out, and a weapon in no group of its own is the pilot's.
- The crew size is the largest crew of the ship type.

**Known limit:** on a ship with a larger crew, rule 3 can take a weapon from the pilot that the pilot
fires. The member assigns it back.

**Acceptance**

- [x] Each rule decides its case, in this order, and an assignment overrides rules 2 to 5.
- [x] A turret with four guns is one group.
- [x] A weapon group and the pilot's group add up to the ship's sum.

**Tests:** `WeaponGroupsTest`, `LoadoutCalculationServiceTest`, `ValuePanelTest`

### Working with it

#### REQ-LCALC-007 — The backend computes on request and stores no result

The editor sends its current state, unsaved changes included, after a short rest, and drops an answer
that a later request overtook. The backend checks that the ship is the member's own, resolves the
state, judges it by the fit rule and computes. It writes nothing and records no audit event. Missions
and the unit overview compute through the same service, by the access rules of their own surface.

**Target** — At least 95 % of the answers take at most 300 ms on the server.
The [large-ship load test](../research/loadout-calculator-latency.md) checks both the server
request and the calculation timer. The alert keeps the same 300 ms threshold.

The editor reads the ship, catalogue, mounted parts and build from one repeatable-read
snapshot. It reads the seven optional single-row component values together. The component reader batches
all mounted item IDs. The reference calculation uses the same number of statements
with twelve additional guns. No calculated result is cached.

**Acceptance**

- [x] An unsaved change is in the answer, and nothing is stored.
- [x] The five largest eligible ship trees meet the server target with factory and edited loadouts.
  The reference calculation uses at most 14 statements and the component reader at most four
  (`LoadoutCalculationServiceTest`, `LoadoutItemValuesReaderTest`).
- [x] A concurrent change to a component first appears in the next calculation
  (`LoadoutCalculationIsolationTest`).
- [x] A state for a ship of another member is refused.
- [x] In a state with a part the fit rule refuses, the factory part counts in its place and is named.
- [x] The editor, a mission and the unit overview show the same values for one saved loadout.

`POST /api/v1/loadouts/ships/{shipId}/calculation` takes the slots the member sets and names the ship
instead of a loadout, so a loadout that was never saved is computed as well.

**Tests:** `LoadoutCalculationServiceTest`, `LoadoutAccessMvcTest`, `LoadoutSurfacesAgreeTest`

#### REQ-LCALC-008 — A value can be compared with one basis

The member picks one basis; each value shows its difference to it:

- the default loadout of the ship type, which is the preset;
- another loadout of the same ship type that the member may see, without foreign shared loadouts in
  the editor;
- the same loadout without crafting quality, every part with its factory values.

The weapon assignment of the loadout on view holds for both sides, and a hint says so when the basis
is another loadout. Differences then come from parts and quality alone.

- No difference is shown where the value is missing or incomplete on one side.
- A difference with an estimated side is estimated.
- While choosing a part for a slot, each candidate shows its own values, not those of the ship.

**Acceptance**

- [x] A loadout compared with itself shows no difference, whatever its assignment.
- [x] An incomplete sum shows no difference.
- [x] The editor and the page of a share start with the default loadout; „Kein Vergleich" stays chosen when
  the page follows a change.
- [x] A loadout of another ship type and one the member may not see are refused as a basis.

`GET /api/v1/loadouts/ships/{shipId}/comparison` lists the member's stored loadouts of the ship's
type, at most 200, and `POST` to the same address computes the chosen basis. A loadout of another ship
type is refused like one that does not exist. In the list the loadout on view stands for its saved
state, so unsaved changes can be compared with it.

**Tests:** `LoadoutComparisonServiceTest`, `LoadoutAccessMvcTest`, `ValuePanelTest`,
`BasisChoiceTest`, `LoadoutDraftMvcTest`, `ShipLoadoutPageMvcTest`, `SharedLoadoutMvcTest`,
`ship-loadout-draft.test.mjs`, `shared-loadout.test.mjs`

### When the game shows something else

#### REQ-LCALC-009 — A member can report a wrong value

„Wert stimmt nicht" stands in the editor of an own loadout only. It takes the value and the number the
game showed, with an optional sentence on the setup.

- The report holds the ship type, the Build, the formula version, the parts with their qualities, the
  weapon assignment, the calculator's value and the member's. **It never holds notes, the loadout's
  name or its Erkul link.**
- The backend computes the calculator's value itself and takes none from the request.
- The number of reports per member and hour is limited (REQ-LOADOUT-049). A report that is sent again
  because its answer got lost is stored twice and counts twice towards the limit.
- A report never changes a value.

**Acceptance**

- [x] A report holds what is listed and nothing of the notes, the name or the link.
- [x] A calculator value sent along is ignored.
- [x] Over the limit, the report is refused with the reason.

**Tests:** `LoadoutValueReportServiceTest`, `LoadoutValueReportControllerTest`,
`LoadoutDraftMvcTest`, `ship-loadout-values.test.mjs`

> Built: `POST /api/v1/loadouts/{loadoutId}/value-reports`, for the sums of REQ-LCALC-003 and the health of
> the hull (`LoadoutValueKind`). A flow stated in several units has no one number and cannot be
> reported. The dialog in the editor sends the slots and the assignment on view, unsaved ones
> included.

#### REQ-LCALC-010 — Admins close reports as confirmed or rejected

Admins see the reports grouped by value and ship type, and close them as „bestätigt" or „verworfen".
An admin takes a confirmed one to p4kx as an issue by hand; the Basetool sends nothing there.

**Acceptance**

- [x] Only an admin reads and closes reports.
- [x] Closing changes no value.

**Tests:** `LoadoutValueReportControllerTest`, `LoadoutValueReportServiceTest`

> Built: `GET /api/v1/loadouts/reported-values`, `GET …/reports` and `POST …/close`. The page is open.

#### REQ-LCALC-011 — Three agreeing reports mark a value as disputed

**Disputed** („strittig") is a mark on top of the level of evidence; an evidenced value can carry it.

- It is set when three different members report the same value for the same ship type, Build and
  formula version, each more than 2 % off the calculator's value in the same direction. Where the
  calculator's value is 0, any other number is off. Rejected reports do not count.
- The value stays visible, with the mark, for that ship type only. The admins are told.
- It goes when an admin rejects the reports, and with a new Build or formula version. Confirming them
  leaves it.
- It is stored on its own and outlives the deletion of its reports.

**Acceptance**

- [x] Three reports by one member, two above and one below, and three within 2 % set no mark.
- [x] The mark shows on that ship type only, and goes with a new Build or formula version.
- [x] After its confirmed reports are deleted, the mark stays.

**Tests:** `LoadoutValueReportServiceTest`

> Built: the mark, in the answers of the calculator and of a shared loadout (`disputed`), and on
> their pages.

## Specified elsewhere

Audit, metrics, alerts, the limit's number, retention, export and erasure of the reports are in
REQ-LOADOUT-045 to REQ-LOADOUT-054. Connected applications get no computed values (REQ-LXCH-004).
