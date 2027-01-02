# ADR-0449 — A weapon's damage and fire rate are stored per fire mode and ammunition

- **Status:** Accepted — Amendment 1 reads burst values and a charged mode at full charge;
  Amendment 2 reads a beam's damage per second; Amendment 3 reads a beam's damage ranges;
  Amendment 4 gives a tool beam's mode a kind and values of its own; Amendment 5 shows a mining
  laser's own values in the fire-mode list; Amendment 6 adds a projectile's flight distance, alpha
  and damage per second; Amendment 7 stores the steps of a fire sequence;
  Amendment 8 states no damage for an incomplete set of damage types
- **Date:** 2026-12-13
- **Deciders:** Repository owner (@greluc) — asked for the values per fire mode and ammunition
  (#4005); chose one entry per mode even where the catalogue states no value, the single value as
  the fallback beside the list, and the backend and the display as two changes; chose to show a
  charged mode's damage at full charge (Amendment 1); chose a beam's damage per second as a value
  of its own and to leave its damage ranges to p4kx (Amendment 2); chose to import the damage
  ranges at once, in their own change (Amendment 3); chose kinds of their own for tool beams, with
  their repair rates, material efficiency, dose and collection rate in the recipe's fire-mode list
  (Amendment 4, #2822); chose to ask p4kx for a mining laser's throttle and modifiers and to show
  them there too (Amendment 5, #2822, p4kx#1224); chose to derive the alpha and the damage per
  second from the stored inputs and to import only the flight distance (Amendment 6, #4129)
- **Related:** REQ-P4K-030 · REQ-P4K-085 · REQ-P4K-105
  ([`p4k-catalogue.md`](../specs/p4k-catalogue.md)) · REQ-OBS-023 · REQ-INV-069 · ADR-0342 ·
  ADR-0446 · ADR-0448

## Context

A crafted weapon carries one `GPP_Weapon_Damage` and one `GPP_Weapon_FireRate` in `game_item_stat`
(ADR-0342). The damage is one projectile of the first ammunition, the fire rate the first fire mode
that states one. A shotgun's eight pellets, a second ammunition and a second fire mode are lost, so
the recipe view understates a shotgun eightfold and cannot show a weapon's other modes.

The reduced catalogue of p4kx 0.5.1 (ADR-0446) states the values per mode in
`projections.weaponCombatBases`: one row per fire-mode slot and child action, joined to the weapon by
`ownerGuid` and to its ammunition selection by `actionSourceValueOrdinal`. Only a row of model
`nominalBullet` carries values — `fireRateRpm`, `projectilesPerDischarge`,
`launcherDamageMultiplier` and the damage of one projectile per damage type. The other models
(`burst`, `charge`, `beam`, `conditional`, `unsupportedAction`, …) name a shape p4kx does not
compute. The catalogue names no mode, only its kind, the root node's kind in
`configurations.weaponActions`.

Of the 304 crafted weapons of the LIVE Build 13220821, 179 have only bullet modes, 80 have bullet
modes beside modes without values (50 charge, 27 burst, 12 conditional) and 45 have no mode with
values; 41 modes fire 3, 8 or 12 projectiles, and 6 weapons fire more than one ammunition, each with
a primary or secondary role. A charged root's children describe the uncharged shot.

## Decision

1. **A table of its own.** `game_item_weapon_mode` (V490) holds a weapon's list: one row per entry
   with its list position, the mode's slot (`mode_index`) and kind (`WeaponFireModeKind`), the
   ammunition's role (`WeaponAmmunitionRole`, or none), the projectiles per discharge, the damage of
   one projectile and the discharges per minute. A value is `NULL` where the catalogue states none.
   Only the P4K import writes it; the SC Wiki states no values per mode. Every entry carries the
   origin of the weapon's stats (`p4k_value_origin`, REQ-P4K-085, ADR-0448), which covers every
   row the entries are built from.
2. **The entries of a mode** (`P4kReducedWeaponModes`): the mode's `nominalBullet` rows are grouped
   by ammunition, the primary first, then the secondary, then one without a role. Identical rows of
   one ammunition are one entry; in a parallel mode they fire together, so their projectiles add up.
   The damage of one projectile is the sum of its stated damage types times the launcher multiplier;
   a value that is absent, not positive or not finite is `NULL`.
3. **Every mode keeps its place.** A charged mode, whose rows describe the uncharged shot, and a mode
   without a bullet row list one entry without values, so the list shows every mode a weapon has. A
   weapon none of whose modes states a value lists none, and its recipe view keeps the single value.
4. **The gap rules of ADR-0446 hold.** A weapon whose ammunition the catalogue leaves unstated
   (`P4kStatGap.WEAPON_AMMO`) keeps its stored entries. A list the weapon no longer carries is
   removed only while the catalogue's `items` are complete. The writer updates entries in place by
   position, so an unchanged catalogue changes no row.
5. **The single value stays.** `GPP_Weapon_Damage` and `GPP_Weapon_FireRate` keep their meaning and
   their source rules; the SC Wiki still fills them and is compared with them. The recipe view shows
   the list where it exists and the single value otherwise.
6. **Quality applies to every entry.** A blueprint's `weapon_damage` factor multiplies the damage of
   one projectile, its `weapon_firerate` factor the fire rate, in every entry.
7. **A duplicate merge** moves the retired item's entries to a survivor without any and otherwise
   deletes them; `retired_snapshot` archives both lists (`retiredWeaponModes`,
   `survivingWeaponModes`).
8. **Monitoring.** `basetool_catalogue_weapons_with_fire_modes` counts the weapons with a list;
   `P4kWeaponFireModesMissing` fires when it stays at zero for 48h while P4K stat values exist.

## Consequences

- The recipe response carries the list as `weaponModes`; a shotgun shows its pellets and the damage
  of one pellet and of one shot, a multi-ammunition weapon each ammunition.
- The list states no mode name; the view labels an entry by its kind, slot and ammunition role.
- A charged or burst mode shows no values until p4kx computes them; the entry says so instead of
  showing the uncharged shot as the charged one.
- A new p4kx model that carries values needs a reader change; until then its modes list without
  values, and the alert stays silent as long as other weapons carry values.

## Alternatives considered

- **More rows in `game_item_stat`, keyed by mode and ammunition.** Rejected: its key is item and
  property, the SC Wiki comparison and the quality modifiers read one value per property, and every
  reader would have to pick an entry.
- **A JSON column on `game_item`.** Rejected: no check constraints on kind, role and values, and a
  merge or a query by kind would parse JSON.
- **Only the modes with values.** Rejected by the owner: a weapon's charged or burst mode would vanish
  from the view instead of showing that the catalogue states no value for it.

## Amendment 1 (2026-12-14) — burst values and the full charge

p4kx 0.5.2 (ADR-0446, Amendment 3) computes two of the models Decision 2 left without values. On
the LIVE Build 13220821:

- **`burst`** carries the fields of `nominalBullet`. Its `fireRateRpm` is the rate within a burst,
  without the cooldown after it; `shotCount` and `cooldownTime` say how many shots a burst fires and
  how long it rests. Of 179 burst rows 79 state a damage; the other 100 are countermeasure launchers
  whose projectile p4kx does not compute, and they state only the rate.
- **`charge`** is the root row of a charged mode. It links the shot it charges by
  `actionSourceValueOrdinal`, a `nominalBullet` (58) or `burst` (15) child under the same mode, and
  states `chargeTime`, `cooldownTime` and `maxChargeModifier.damageMultiplier`, the factor on the
  shot's damage at full charge: from 0.25 to 300, 1.0 for seven of the 73.

Decisions 2 and 3 change:

2. **The entries of a mode** come from its `nominalBullet` and `burst` rows alike; a burst's fire
   rate is the rate within the burst.
3. **A charged mode lists its shot at full charge.** Its entries are those of the shot its `charge`
   row links, with the shot's damage of one projectile times the multiplier at full charge and no
   fire rate, which the charge time decides. The owner chose the full charge over the uncharged shot
   and over one entry each. A charged mode without a charge row, a multiplier or a linked shot, and a
   mode of another model, still list one entry without values.

The consequence that a charged or burst mode shows no values is void. A charged entry states the
damage of a full charge only; a burst entry states no burst length or cooldown.

## Amendment 2 (2026-12-14) — a beam's damage per second

A row of model `beam` carries no values of its own. Its value sits on the beam node it names in
`configurations.weaponActions`, joined by `ownerGuid` and `componentOrdinal`, the row's
`actionSourceValueOrdinal` matching the node's `sourceValueOrdinal`: `kind.value.damagePerSecond`
in `damagePerSecondUnit` `damagePointsPerSecond`, a `channels` payload with the six damage types or
a `parameters` payload with `damageTotal`. On the LIVE Build 13220821 all 62 beam rows, of 47 items
(the mining lasers, the `volt_smg_energy_01` family, `none_smg_energy_01`, ship beams of Hurston,
Vanduul and others, `grin_cutter_01`), carry `channels`. The reduced catalogue of p4kx 0.5.2 carries
neither `fullDamageRange` nor `zeroDamageRange` of a beam.

1. **A value of its own.** `game_item_weapon_mode` gains `damage_per_second` (V507). A beam entry
   states it alone; its projectiles, damage per projectile and fire rate stay `NULL`. The owner
   chose this over reusing `damage_per_pellet`, with the unit taken from the mode's kind or from a
   unit column, which would give one column two meanings.
2. **The value** is the sum of a `channels` payload's six damage types or a `parameters` payload's
   `damageTotal`. Another payload (`base`, `authored`), another unit, an unstated or negative
   damage type, a total that is not positive and a row whose node is not there state none, never
   zero. Identical beams of a parallel mode add up; a charged beam states none.
3. **Quality** applies as Decision 6 says: the `weapon_damage` factor multiplies the damage per
   second.
4. **The ranges are left out.** Showing them needs p4kx to carry them in the reduced catalogue
   first; the owner chose to ask for that there (p4kx-org/p4kx#1214) instead of waiting with this
   change.

A beam mode shows its damage per second instead of no value; it states no fire rate, since a beam
hits without pause.

## Amendment 3 (2026-12-16) — a beam's damage ranges

The reduced catalogue of p4kx 0.5.3 carries both damage ranges of a beam node as sourced cells:
`kind.value.fullDamageRange` and `zeroDamageRange`, with `fullDamageRangeUnit` and
`zeroDamageRangeUnit` `metres`. On the LIVE Build 13220821 all 105 beam nodes state both, from 5 m
to 10,000 m, and none states a zero-damage range below its full-damage one. Amendment 2 decision 4
is void.

1. **Two values of their own.** `game_item_weapon_mode` gains `full_damage_range` and
   `zero_damage_range` (V508), each positive and the second never below the first. They sit beside
   the damage per second on the beam's entry; a projectile entry leaves them `NULL`.
2. **The values** are read in `metres` only. A range that is absent, in another unit or not
   positive is unstated; a pair whose zero-damage range lies below its full-damage range states
   neither. A beam with ranges but no damage per second states its ranges. Identical beams of a
   parallel mode keep the ranges of one; a charged beam states none.
3. **Quality does not apply.** No recipe modifier names a range, so the recipe shows the ranges
   beside the damage per second as they are.

A catalogue before 0.5.3 leaves both ranges unstated; the next import of a 0.5.3 catalogue fills
them.

## Amendment 4 (2026-12-17) — a tool beam's kind and values

A tool's fire-mode slot points at a node of its own kind in `configurations.weaponActions`: a
salvage head and the multitool at `salvageRepair`, a medical gun at `healingBeam`, the Hofstede S0
at `gatheringBeam`, a tractor beam at `tractorBeam`. Until now these modes were `OTHER` and listed
one entry without values, although each node's `kind.value` states the tool's own values in the
reduced catalogue of p4kx 0.5.2: a salvage or repair beam's `maxHealthRepairRate`,
`maxDamageMapRepairRate` and `materialEfficiency`, a healing beam's `mSCUPerSec` (p4kx: a dose
rate, no direct health gain), a gathering beam's `collectionRate`. A mining laser's `mining` node
is never a slot's node; its beams stay `BEAM`.

1. **Kinds of their own.** `WeaponFireModeKind` gains `SALVAGE_REPAIR`, `HEALING`, `GATHERING` and
   `TRACTOR`; V515 widens the check constraint. The owner chose these over `OTHER`, which stays for
   an authored or unknown action.
2. **Values of their own.** `game_item_weapon_mode` gains `health_repair_rate`,
   `damage_map_repair_rate`, `material_efficiency`, `healing_dose_rate` (thousandths of an SCU per
   second) and `collection_rate` (V515), each positive. Every entry of a tool beam's mode carries
   the node's values; a value that is absent or not positive is unstated, and a weapon whose modes
   state tool values only lists its modes. A tractor beam states none here: its force and ranges
   are the item's stats.
3. **Quality does not apply.** No recipe modifier names a tool value, so the recipe's fire-mode
   list shows them beside the mode's other values as they are.
4. **The gauge keeps counting weapons.** `basetool_catalogue_weapons_with_fire_modes` counts the
   items with an entry that states a projectile's or a beam's value, so a tool with tool values
   only does not keep `P4kWeaponFireModesMissing` silent while the combat bases yield nothing.

## Amendment 5 (2026-12-17) — a mining laser's own values

A mining laser fires two beams whose damage per second and damage ranges are its power and ranges
(Amendment 2, Amendment 3). The values a miner compares lasers by are not on its beams: the game
states them on the laser's `SEntityComponentMiningLaserParams`, and p4kx 0.5.3 lists them in
`configurations.miningLasers` (p4kx#1224): the throttle minimum, the laser's modifiers and its ore
filter (REQ-P4K-105).

1. **A row per item, not per mode.** The values belong to the laser, not to one of its beams, so
   they go into `game_item_mining_laser` (V516), one row per item, which the import keeps like a
   fuel tank's capacity (REQ-P4K-100): written only while the dataset is complete, a value it
   cannot read reported and the stored row kept.
2. **The catalogue's numbers.** The table stores the values as the catalogue states them: the
   throttle minimum as a share, each modifier as a change in percent, the ore filter as its share.
   Only a `FloatModifierMultiplicative` is read; another modifier kind is reported, not guessed.
3. **Shown as the game shows them.** The recipe's fire-mode list shows the values in a line of their
   own after the modes, each modifier as a signed change. The ore filter shows as the change of the
   inert material, its share negated, because the game's item text states a filter of 40 as
   "Inert Material Level: -40%". No recipe modifier names these values, so quality does not change
   them.
4. **One component.** An item with several mining laser components takes the one with the lowest
   ordinal.

## Amendment 6 (2026-12-19) — a projectile's flight distance, alpha and damage per second

p4kx states per `nominalBullet` row of `projections.weaponCombatBases` the damage of one discharge
(`alpha`), its theoretical damage per second (`nominalDps`) and the distance a projectile flies
(`nominalFlightDistance`, speed times lifetime), by the formula of its combat-quality contract
(`formulaVersion` 1): `alpha = d × n × m`, `nominalDps = alpha × r / 60`.

1. **The Basetool derives alpha and DPS itself.** The stored entry holds every input: the damage of
   one projectile with the launcher multiplier applied, the projectiles per discharge and the
   discharges per minute. `BlueprintWeaponModeDto` derives `alpha` as projectiles times damage and
   `nominalDps` as alpha times the fire rate over 60, so a factory value and a value at a crafting
   quality (#4128) come from one calculation. p4kx's own `alpha` and `nominalDps` are not stored;
   `P4kWeaponProjectionParityTest` checks the derivation against them for every `nominalBullet`
   row of the fixture.
2. **Which entries have one.** An entry of a single, rapid, sequence, parallel, conditional or
   other mode has an alpha when it states its projectiles and their damage, and a damage per second
   when it also states its fire rate. A conditional mode lists one entry per ammunition, each a
   `nominalBullet` row of its own, so each has the alpha p4kx states. A burst (its rate is the rate
   within the burst) and a charged mode (no fire rate, the damage at full charge) have neither;
   a beam keeps its own damage per second and ranges.
3. **The flight distance is imported.** It needs the ammunition's speed and lifetime, which the
   Basetool does not store, so `game_item_weapon_mode.flight_distance` (V522, metres) takes
   `nominalFlightDistance` under the rules of the other values: absent, unreadable or not positive
   is `NULL`. A charged shot keeps the distance of the shot it charges.
4. **Shown as base values.** The recipe's fire-mode list shows alpha, DPS and flight distance per
   entry as base values before any ingredient quality.
5. **Reported in monitoring.** `basetool_catalogue_weapon_projectile_modes{flight_distance}` counts
   the projectile entries with and without a flight distance; `P4kWeaponFlightDistanceMissing`
   fires when none has one for 48h (REQ-OBS-023).

## Amendment 7 (2026-12-25) — the steps of a fire sequence

p4kx 0.5.7 states the delay, its unit and the repetitions of every step of a `sequence` node. The
damage per second of a whole sequence (p4kx formula version 3) needs them for every step, while the
stored list merges the steps that fire one and the same shot into one entry.

1. **The steps are a detail of the entry.** `WeaponModeDetails` (JSON) gains the sequence's mode, its
   length and the steps that fire the entry's shot. Merged rows join their steps, so the list of
   entries stays what the recipe view shows. A table of its own would repeat the mode's key for
   values nothing queries.
2. **The length makes a gap visible.** A reader has the whole sequence only when the entries of the
   mode hold every position exactly once. A position held twice means alternatives, such as two
   ammunitions; a missing one a step without a stated shot. Neither gives a damage per second.
3. **Stored as stated.** A zero delay stays zero, and a missing delay stays missing: the nominal rate
   of the step's action is another value and never replaces it.
4. **A step says whether it fires a single shot.** The formula covers no burst, and the burst timing
   of an entry does not tell: rows that disagree on it state none. The mark on the step survives the
   merge.
5. **One formula for both views.** `SequenceDps` (`catalogue.api`) computes the damage per second of a
   sequence for the loadout page and for the recipe view, so a gun has one value. It replaces the
   value from the action's rate that Amendment 6 gave a sequence. Every entry of the mode states it,
   under a name of its own, since it belongs to none of them alone.
6. **No migration.** Entries stored before hold no sequence until the next APPLY of an export of
   p4kx 0.5.7 or later.

## Amendment 8 (2027-01-02) — an incomplete set of damage types states no damage

Decision 2 summed the damage types a projectile states and skipped the others, so a gap in the
catalogue would have shown as a damage that is too low. p4kx's contract says a complete total needs
the declared channels (`docs/catalog-combat-quality.md`), and Amendment 2 already holds a beam to
it. The LIVE export of p4kx 0.5.11 has no such gap in 852 projectile rows, 246 bullet definitions and
106 beams, so no stored value changes.

1. **All six or none.** A projectile's damage, its damage per type and `GPP_Weapon_Damage`, the
   mining beam's included, have a value only when all six types are stated and none is negative.
   `DamageByType.total` is the one rule for projectiles and beams.
2. **The other values stay.** The mode keeps its projectiles, fire rate and flight distance; its
   alpha and damage per second are then unknown.
3. **No beam fallback.** A mining beam never stands in for an ammunition damage that is incomplete.
4. **A correction names what it means.** A curator's correction of a whole damage object settles all
   six types (REQ-P4K-092): one it does not name is zero.
5. **Rejected:** keeping the stored damage, which could be outdated without a sign of it and would
   hold every fire mode of the weapon; and keeping the partial sum.
