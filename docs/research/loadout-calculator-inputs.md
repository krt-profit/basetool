# Loadout calculator — inputs and evidenced formulas

> **Doc type:** Research note — a snapshot of findings, not a spec and not a decision. Collected
> 2026-12-22 for [#4319](https://github.com/krt-profit/basetool/issues/4319) against `main` at
> `210fb6286` and p4kx `v0.5.5`. A feature built on it gets its own `REQ-…` and ADR.

## 1. Answer

Only three kinds of ship result rest on a versioned formula: **alpha, nominal DPS and installed
shield capacity**. p4kx's `formulaVersion` 1 defines them
([Ship scenario][combat]). Almost everything else a calculator like Erkul shows is either a stored
item value that can be displayed as it is, or a sum or simulation nobody has published a rule for.

| Class | Outputs |
|---|---|
| **A — can be built today** | Alpha and nominal DPS totals per weapon, group and ship (single and rapid-fire projectile weapons); installed shield capacity; the crafted variant of both; per-item display of shield, power, cooling, armour and quantum values |
| **B — needs more import, p4kx's reduced catalogue already has it** | Alpha and DPS per damage type at ship level; missiles; armour health and deflection curve; cargo of a changed module; burst and charge timing |
| **C — needs p4kx to widen the reduced catalogue** | Weapon and shield power pools; EM and IR per component; flight values; projectile penetration and falloff; weapon heat and spin-up; the "pilot may control" flag of a remote turret |
| **D — no evidenced formula, whatever is imported** | Sustained DPS; power distribution and its effect; cooling balance; combined EM, IR and cross-section; damage after shield and armour; shield recovery time; quantum range; acceleration |

C and D overlap: for EM, IR, power pools and flight, better data still does not supply the rule.

## 2. How to read the table

**Evidence classes**

- **Contract** — p4kx's versioned formula contract.
- **Primary** — another first-party statement: the p4kx dataset contract for what a field means, or
  a CIG publication.
- **Inferred** — plausible arithmetic, or player measurement. Not proof.
- **None** — no source found.

**Reduced** is p4kx's reduced Basetool catalogue, the only one the import accepts (REQ-P4K-001).
**Stored** is what the Basetool keeps today. "Full only" means p4kx exports the field, but not in
the reduced catalogue.

Community tools show what others do and prove nothing. The one read here is
[ScDataDumper][dumper] (commit `f005e70f`), whose calculation code is public. Erkul's formulas were
not found published.

## 3. Table per output

### Weapons

| Output | Inputs | Reduced | Stored | Formula | Evidence | Gap |
|---|---|---|---|---|---|---|
| Alpha, per weapon | Damage `d` per type, projectiles `n`, launcher multiplier `m` | Yes, `weaponCombatBases` | Total only: `game_item_weapon_mode.damage_per_pellet` already holds Σ`d` × `m` | `(d × n) × m` | **Contract** | Damage types are summed away on import |
| Nominal DPS, per weapon | Alpha, rate `r` | Yes | Yes, as a total | `(alpha × r) / 60` | **Contract** | Excludes reload, spin-up, cooldown and charge |
| Alpha and DPS, per group and ship | One chosen mode per weapon, group `pilot` or one turret | Yes, except the grouping | Port trees and modes yes, groups no | Sum over placements, each turret on its own | **Contract** | The group is a scenario input; see §4.1 |
| Beam DPS | Damage per second, ranges | Yes, `weaponActions` | Yes, as a total | Value as authored; its sum with projectile DPS is not defined | **Primary** (value), **Inferred** (sum) | Formula version 1 does not model beams |
| Burst | Shot count, cooldown, rate | Yes | Rate and damage; not shot count or cooldown | Alpha of one discharge and the rate within the burst only | **Contract** (per discharge), **None** (cycle) | Import, then a rule |
| Charge | Charge time, cooldown, maximum multiplier | Yes | Full-charge damage only | — | **None** | The contract says the multiplier alone establishes no curve or cycle |
| Sustained DPS | Weapon energy pool, regeneration, heat, ammunition count | Ammunition count yes. `heatPerShot` full only. No regeneration field found in p4kx's docs or code | No | — | **None** | Data and rule both missing |
| Maximum flight distance | Speed × lifetime | Yes, precomputed | Yes, `flight_distance` | `speed × lifetime` | **Contract** | Not an effective range; falloff is full only |

### Shields

| Output | Inputs | Reduced | Stored | Formula | Evidence | Gap |
|---|---|---|---|---|---|---|
| Installed capacity | `maxHealth` per generator | Yes | Yes, `SHIELD_MAX_HEALTH` | Sum over installed generators, each with its own quality | **Contract** | *Installed*, not *active*; see §4.2 |
| Regeneration | `maxRegen`, delays | Yes | Yes | Per item as stored; a ship sum is not defined | **Primary** (item), **Inferred** (sum) | Effect of assigned power unknown |
| Recovery time | The above, reserve-pool ratios, decay | Yes | Yes | — | **None** | p4kx deliberately states no recovery time |
| Resistance, absorption | Six `min`/`max` ranges | Yes, by position only | Yes, with damage-type names | — | **None** | What moves the value from `min` to `max`, and the type names; see §4.3 |

### Power, cooling, signatures

| Output | Inputs | Reduced | Stored | Formula | Evidence | Gap |
|---|---|---|---|---|---|---|
| Power generated | Generation per plant | Yes, `resourceComponents` | Yes, `POWER_GENERATION`, without its unit | Plain sum | **Inferred** | One community tool uses another rule for several plants; see §4.4 |
| Power drawn | Online draw, minimum share | Yes | Yes, in the stated unit | Sum in one unit | **Inferred** | Segments and standard units must not be mixed; no conversion found |
| Distribution over segments | Pool size, item limit, defaults | **Full only**: `resourceNetworkLinks`, `resourceNetworkGlobals` | No | — | **None** | p4kx: the declarations cannot establish the power delivered at runtime |
| Effect of power on an item | Range `start` and `modifier` | Yes, with `registerRange` | Yes, without `registerRange` | Presumably output × modifier of the reached range | **Inferred** | Which outputs it scales is unstated |
| Cooling | Coolant generated and drawn | Yes | Yes; the unit is kept only for the draw | — | **None** | Whether power use itself creates cooling demand is unknown; `maxPowerToCoolantRatio` is full only |
| EM and IR | Nominal signature and decay per state | **Full only**; the reduced state drops both | Armour multipliers only | — | **None** | Data and rule |
| Cross-section | A base value of the ship | Armour multiplier only; no base value found in p4kx | Armour multiplier only | — | **None** | Base value and rule |

### Armour and hull

| Output | Inputs | Reduced | Stored | Formula | Evidence | Gap |
|---|---|---|---|---|---|---|
| Armour item values | Damage multipliers, deflection, penetration, signal multipliers | Yes, `vehicleArmor` | Yes, except the health curve | Display as stored | **Primary** | The curve is not imported |
| Armour health | `durability.health` of the armour item | Yes | **No**: health is kept only for an item with another stat block | Display as stored | **Primary** | Small import change |
| Damage after armour | The above, projectile penetration, armour state | Penetration is **full only** | Partly | — | **None** complete; see §4.5 | Order of the steps, curve and penetration |
| Hull health | Sum of the vehicle's parts | Yes | Yes, `ship_type.health` | Display as stored | **Primary** | "Effective health" has no evidenced rule |

### Quantum, flight, missiles, cargo

| Output | Inputs | Reduced | Stored | Formula | Evidence | Gap |
|---|---|---|---|---|---|---|
| Quantum speed, spool, cooldown | Drive profile | Yes | Yes | Display as stored | **Primary** | — |
| Quantum range | Tank capacity, `fuelRequirement`, `jumpRange` | Yes | Yes, capacity per tank item as well | Community: capacity ÷ requirement, with a scale factor | **Inferred** | The unit of `fuelRequirement` is unstated; `jumpRange` is a separate limit per jump |
| Quantum travel time | Speeds and two accelerations | Yes | Yes | The two-stage model of ADR-0471 | **Inferred** (player measurement) | Reuse that model and its "estimated" mark |
| Top speeds, rotation, afterburner | `ifcs`, `thrusters` | **Full only** | No | Display as stored | **Primary** once available | p4kx: movement predictions need independent runtime evaluation |
| Acceleration | Thrust, total mass | Thrust full only; masses yes | Hull and item masses | Thrust ÷ mass | **Inferred** | Speed limits, atmosphere and thruster efficiency |
| Missile damage, speed, lock | `explosives`, `missileConfigurations` | Yes | **No** | Values as authored; total = damage × count | **Primary** (values), **Inferred** (total) | Import; range and hit chance have no source |
| Cargo, default loadout | Grid capacity per mount, `miningOnly` | Yes | Ship total in `ship_type.scu` | Sum over mounts, mining grids kept apart | **Primary** ([scope contract][scope]) | — |
| Cargo, changed module | Grids of the new module | Yes: capacity per grid owner, item port trees | Port trees yes, **grid capacity no** | The same sum over the changed tree | **Inferred** extension of the line above | Import the capacity per grid |

## 4. Points that change the design

### 4.1 Control groups are not in the data

The contract takes the group (`pilot` or a named turret) as an input and gives no way to derive it.
A turret can be recognised from the port tree, but not who fires it. p4kx's
[`allowVehiclePilot`][turret] is full only, and it was empty for all 474 turrets of LIVE build
13220821. PTU 13320575 held 12 `true` and 158 `false`. Until it is available, the pilot total needs
a visible assumption or a member's choice.

### 4.2 Installed shields are not always active shields

p4kx sums every installed generator. The game knows backup shields: a copy of CIG's
[4.5.0 patch notes][notes450] lists a known issue that backup shields fail to engage. ScDataDumper
also caps the counted generators at the ship's shield pool `maxItemCount`. That limit is full only,
and p4kx reports dynamic pools with a negative count on a later build. Label the figure "installed
shield capacity".

### 4.3 The damage-type names of shield ranges are our assumption

p4kx leaves them open: "The source evidence leaves damage labels unresolved"
([shield generators][shield]). REQ-P4K-111 names the six positions physical, energy, distortion,
thermal, biochemical and stun. This matches the order p4kx uses for damage elsewhere, but it is an
inference already stored as fact in `game_item_fact`. Confirm it before a calculator uses it.

### 4.4 Plain power and cooling sums may be wrong

ScDataDumper does not add up several power plants. It uses `Σ round(segments / n) + (n − 1) × Σ size`
for `n` plants. It also counts used power segments as cooling demand and scales IR by the cooling
load. No source is given for any of these rules. They show that a plain sum is not a safe default.

CIG's Engineering guide ([copy][guide]) says pool sizes are set per ship and weapons beyond the pool
stay unpowered. It names performance bands of 0–40, 40–80 and 80–100 % and adds that they are not
absolute. It gives no formula.

### 4.5 Armour: one statement, not a formula

A community copy of the [4.5 release notes][wiki45] says penetration scales linearly with armour
health: none at 100 %, full at 0 %. The [4.10.0 copy][wiki410] says destroyed armour no longer
reduces damage. The original CIG pages could not be read, so both count as second-hand. Even if
confirmed, the order of shield, deflection, multiplier and penetration remains open.

CIG's 2015 [Electronic Warfare notes][ew] describe signatures in words only: consuming power creates
EM, and heat creates IR. They predate the current system.

### 4.6 Crafting quality

`QualityFormula` and `NominalProjectile` already implement version 1. ADR-0464 leaves out only the
ship sums. The contract's fire-rate mapping is shown for **personal** weapons; applying it to ship
weapons needs evidence. No rule connects crafted power or coolant values to ship behaviour.

## 5. What each class needs

- **A:** a summing service over the chosen loadout. Follow the contract's partial states: a weapon
  without a modelled value makes the total "partial", never zero.
- **B, import:**
  1. Damage per type and mode.
  2. `missileConfigurations` and `explosives`.
  3. Health of armour items and the deflection curve.
  4. Capacity and `miningOnly` per cargo grid.
  5. `registerRange`, the unit of generated power and coolant, burst and charge timing.
- **C, p4kx requests:**
  1. `resourceNetworkPowerPools` per ship and `resourceNetworkGlobals`.
  2. `nominalSignature` and `decayRate` per resource state.
  3. Selected `ifcs` and `thrusters` fields.
  4. Penetration and falloff of ammunition; heat and spin-up of weapon actions.
  5. `allowVehiclePilot`.
  6. A search for weapon energy regeneration and a base cross-section, which p4kx does not document.
- **D:** leave out, or show as a marked estimate with its assumption, as ADR-0471 does for travel
  time. A shared rule with VerseKit belongs in a new p4kx formula version, so that both tools show
  the same number.

## 6. Still unknown

- Whether the game's own loadout screens show totals that could confirm a sum. No in-game check was
  made.
- What the original CIG patch notes for 4.5 and 4.10 say word for word.
- The unit of `fuelRequirement`, and any conversion between power segments and standard units.
- How often the inputs are present. No catalogue file was opened; coverage per ship is unmeasured.
- Whether p4kx's full catalogue holds regeneration or cross-section data in unnamed raw fields. The
  documentation and a code search showed none.

## 7. Sources

**Basetool:** [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (REQ-P4K-030, 031, 040, 100, 101, 104,
111) · [`personal-inventory-blueprints.md`](../specs/personal-inventory-blueprints.md) (REQ-INV-074) ·
[`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-011) ·
[ADR-0464](../adr/0464-values-by-crafting-quality-follow-the-p4kx-formula-contract.md) ·
[ADR-0471](../adr/0471-route-durations-come-from-an-own-travel-time-model-on-p4k-drive-data.md) ·
`GameItemFact`, `BlueprintStatProperty`, `GameItemWeaponMode`, `ShipType`, `P4kReducedFlowFacts`,
`P4kReducedItemFacts`, `P4kReducedItemStats`, `P4kReducedWeaponModes`

**p4kx `v0.5.5`:** [formula contract][combat] · [reduced scope][scope] · [shields][shield] ·
[turrets][turret] · [resource components][resource] · [power pools][topology] · [armour][armor] ·
[quantum drives][quantum] · [missiles][missile] · [flight][flight] · [ammunition][ammo] ·
[reduced exporter code][exporter], which settles what the reduced catalogue carries

**CIG:** [Electronic Warfare notes, 2015][ew] · copies hosted by the Star Citizen Wiki API of the
[Engineering guide][guide] and the [4.5.0 patch notes][notes450]

**Community, practice only:** [ScDataDumper][dumper] · Star Citizen Wiki on [4.5][wiki45] and
[4.10.0][wiki410]

[combat]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-combat-quality.md#ship-scenario
[scope]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-basetool-scope.md
[shield]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-shield-generators.md
[turret]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-turret-health.md
[resource]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-resource-components.md
[topology]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-resource-topology.md
[armor]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-vehicle-armor.md
[quantum]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-quantum-drives.md
[missile]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-missiles.md
[flight]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-flight-configurations.md
[ammo]: https://github.com/p4kx-org/p4kx/blob/v0.5.5/docs/catalog-ammo-definitions.md
[exporter]: https://github.com/p4kx-org/p4kx/tree/v0.5.5/crates/p4kx-export/src/reduced_basetool
[dumper]: https://github.com/octfx/ScDataDumper/tree/f005e70fe01bb2ab98f94dea5c703dc3e9539eec/src/Services/Vehicle
[ew]: https://robertsspaceindustries.com/comm-link/engineering/14926-Design-Notes-Electronic-Warfare
[guide]: https://api.star-citizen.wiki/comm-links/20935
[notes450]: https://api.star-citizen.wiki/comm-links/20934
[wiki45]: https://starcitizen.tools/4.5
[wiki410]: https://starcitizen.tools/Star_Citizen_Alpha_4.10.0
