/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedItemStats.Paths;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedStatEvidence.Evidence;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the item facts of shield generators, quantum drives, the damage resistance macros suit
 * armours link, resource components ({@link P4kReducedFlowFacts}) and vehicle armours
 * (REQ-P4K-111). Of several rows for one owner or macro, the first counts. A shield's resistance
 * and absorption lists hold one range per damage type in the order physical, energy, distortion,
 * thermal, biochemical, stun; a list of another length gives no values and leaves its facts
 * unstated. A jump range at or above {@value #UNLIMITED_RANGE} is the game's mark of a drive
 * without a limit and gives no value. An armour's mitigation is {@code 1 − multiplier}; the
 * physical one stays a blueprint stat. A vehicle armour's damage states either a multiplier per
 * damage type or a damage total; its health curve and damage macro give no values.
 */
final class P4kReducedItemFacts {

  /** The smallest jump range read as unlimited; p4kx writes the largest {@code f32} for it. */
  private static final double UNLIMITED_RANGE = 1e38;

  /** The number of damage types of a shield's resistance and absorption lists. */
  private static final int DAMAGE_TYPES = 6;

  /** The single values of a shield generator row. */
  private static final List<Field> SHIELD_FIELDS =
      List.of(
          at(GameItemFact.SHIELD_MAX_REGEN, "maxRegen"),
          at(GameItemFact.SHIELD_DAMAGED_REGEN_DELAY, "damagedRegenDelay"),
          at(GameItemFact.SHIELD_DOWNED_REGEN_DELAY, "downedRegenDelay"),
          at(GameItemFact.SHIELD_DECAY_RATIO, "decayRatio"),
          at(
              GameItemFact.SHIELD_ELECTRICAL_CHARGE_DAMAGE_RESISTANCE,
              "electricalChargeDamageResistance"),
          at(GameItemFact.SHIELD_STUN_MIN_ALPHA_DAMAGE_RATIO, "stunParams", "minAlphaDamageRatio"),
          at(GameItemFact.SHIELD_STUN_MAX_ALPHA_DAMAGE_RATIO, "stunParams", "maxAlphaDamageRatio"),
          at(GameItemFact.SHIELD_STUN_MIN_TIME, "stunParams", "minStunTime"),
          at(GameItemFact.SHIELD_STUN_MAX_TIME, "stunParams", "maxStunTime"),
          at(
              GameItemFact.SHIELD_RESERVE_POOL_INITIAL_HEALTH_RATIO,
              "reservePoolInitialHealthRatio"),
          at(GameItemFact.SHIELD_RESERVE_POOL_MAX_HEALTH_RATIO, "reservePoolMaxHealthRatio"),
          at(GameItemFact.SHIELD_RESERVE_POOL_REGEN_RATE_RATIO, "reservePoolRegenRateRatio"),
          at(GameItemFact.SHIELD_RESERVE_POOL_DRAIN_RATE_RATIO, "reservePoolDrainRateRatio"));

  /** A shield's resistance ranges by damage type. */
  private static final Ranges RESISTANCE =
      new Ranges(
          "shieldResistance",
          List.of(
              GameItemFact.SHIELD_RESISTANCE_PHYSICAL_MIN,
              GameItemFact.SHIELD_RESISTANCE_ENERGY_MIN,
              GameItemFact.SHIELD_RESISTANCE_DISTORTION_MIN,
              GameItemFact.SHIELD_RESISTANCE_THERMAL_MIN,
              GameItemFact.SHIELD_RESISTANCE_BIOCHEMICAL_MIN,
              GameItemFact.SHIELD_RESISTANCE_STUN_MIN),
          List.of(
              GameItemFact.SHIELD_RESISTANCE_PHYSICAL_MAX,
              GameItemFact.SHIELD_RESISTANCE_ENERGY_MAX,
              GameItemFact.SHIELD_RESISTANCE_DISTORTION_MAX,
              GameItemFact.SHIELD_RESISTANCE_THERMAL_MAX,
              GameItemFact.SHIELD_RESISTANCE_BIOCHEMICAL_MAX,
              GameItemFact.SHIELD_RESISTANCE_STUN_MAX));

  /** A shield's absorption ranges by damage type. */
  private static final Ranges ABSORPTION =
      new Ranges(
          "shieldAbsorption",
          List.of(
              GameItemFact.SHIELD_ABSORPTION_PHYSICAL_MIN,
              GameItemFact.SHIELD_ABSORPTION_ENERGY_MIN,
              GameItemFact.SHIELD_ABSORPTION_DISTORTION_MIN,
              GameItemFact.SHIELD_ABSORPTION_THERMAL_MIN,
              GameItemFact.SHIELD_ABSORPTION_BIOCHEMICAL_MIN,
              GameItemFact.SHIELD_ABSORPTION_STUN_MIN),
          List.of(
              GameItemFact.SHIELD_ABSORPTION_PHYSICAL_MAX,
              GameItemFact.SHIELD_ABSORPTION_ENERGY_MAX,
              GameItemFact.SHIELD_ABSORPTION_DISTORTION_MAX,
              GameItemFact.SHIELD_ABSORPTION_THERMAL_MAX,
              GameItemFact.SHIELD_ABSORPTION_BIOCHEMICAL_MAX,
              GameItemFact.SHIELD_ABSORPTION_STUN_MAX));

  /** The values of a quantum drive row besides its jump range. */
  private static final List<Field> QUANTUM_FIELDS =
      List.of(
          at(GameItemFact.QUANTUM_COOLDOWN_TIME, "standard", "cooldownTime"),
          at(GameItemFact.QUANTUM_SPOOL_UP_TIME, "standard", "spoolUpTime"),
          at(GameItemFact.QUANTUM_STAGE_ONE_ACCEL_RATE, "standard", "stageOneAccelRate"),
          at(GameItemFact.QUANTUM_STAGE_TWO_ACCEL_RATE, "standard", "stageTwoAccelRate"),
          at(GameItemFact.QUANTUM_ENGAGE_SPEED, "standard", "engageSpeed"),
          at(GameItemFact.QUANTUM_CALIBRATION_RATE, "standard", "calibrationRate"),
          at(
              GameItemFact.QUANTUM_MIN_CALIBRATION_REQUIREMENT,
              "standard",
              "minCalibrationRequirement"),
          at(
              GameItemFact.QUANTUM_MAX_CALIBRATION_REQUIREMENT,
              "standard",
              "maxCalibrationRequirement"),
          at(
              GameItemFact.QUANTUM_CALIBRATION_PROCESS_ANGLE_LIMIT,
              "standard",
              "calibrationProcessAngleLimit"),
          at(
              GameItemFact.QUANTUM_CALIBRATION_WARNING_ANGLE_LIMIT,
              "standard",
              "calibrationWarningAngleLimit"),
          at(GameItemFact.QUANTUM_CALIBRATION_DELAY, "standard", "calibrationDelayInSeconds"),
          at(GameItemFact.QUANTUM_SPLINE_DRIVE_SPEED, "spline", "driveSpeed"),
          at(GameItemFact.QUANTUM_SPLINE_COOLDOWN_TIME, "spline", "cooldownTime"),
          at(GameItemFact.QUANTUM_SPLINE_SPOOL_UP_TIME, "spline", "spoolUpTime"),
          at(GameItemFact.QUANTUM_SPLINE_STAGE_ONE_ACCEL_RATE, "spline", "stageOneAccelRate"),
          at(GameItemFact.QUANTUM_SPLINE_STAGE_TWO_ACCEL_RATE, "spline", "stageTwoAccelRate"),
          at(GameItemFact.QUANTUM_SPLINE_ENGAGE_SPEED, "spline", "engageSpeed"),
          at(GameItemFact.QUANTUM_SPLINE_CALIBRATION_RATE, "spline", "calibrationRate"),
          at(
              GameItemFact.QUANTUM_SPLINE_MIN_CALIBRATION_REQUIREMENT,
              "spline",
              "minCalibrationRequirement"),
          at(
              GameItemFact.QUANTUM_SPLINE_MAX_CALIBRATION_REQUIREMENT,
              "spline",
              "maxCalibrationRequirement"),
          at(
              GameItemFact.QUANTUM_SPLINE_CALIBRATION_PROCESS_ANGLE_LIMIT,
              "spline",
              "calibrationProcessAngleLimit"),
          at(
              GameItemFact.QUANTUM_SPLINE_CALIBRATION_WARNING_ANGLE_LIMIT,
              "spline",
              "calibrationWarningAngleLimit"),
          at(GameItemFact.QUANTUM_SPLINE_CALIBRATION_DELAY, "spline", "calibrationDelayInSeconds"),
          at(
              GameItemFact.QUANTUM_PRE_RAMP_UP_THERMAL_ENERGY_DRAW,
              "heat",
              "preRampUpThermalEnergyDraw"),
          at(GameItemFact.QUANTUM_RAMP_UP_THERMAL_ENERGY_DRAW, "heat", "rampUpThermalEnergyDraw"),
          at(
              GameItemFact.QUANTUM_IN_FLIGHT_THERMAL_ENERGY_DRAW,
              "heat",
              "inFlightThermalEnergyDraw"),
          at(
              GameItemFact.QUANTUM_RAMP_DOWN_THERMAL_ENERGY_DRAW,
              "heat",
              "rampDownThermalEnergyDraw"),
          at(
              GameItemFact.QUANTUM_POST_RAMP_DOWN_THERMAL_ENERGY_DRAW,
              "heat",
              "postRampDownThermalEnergyDraw"),
          at(GameItemFact.QUANTUM_BOOST_MAX_SPEED, "boost", "maxBoostSpeed"),
          at(GameItemFact.QUANTUM_BOOST_TIME_TO_MAX_SPEED, "boost", "timeToMaxBoostSpeed"),
          at(GameItemFact.QUANTUM_BOOST_USE_TIME, "boost", "boostUseTime"),
          at(GameItemFact.QUANTUM_BOOST_RECHARGE_TIME, "boost", "boostRechargeTime"),
          at(GameItemFact.QUANTUM_BOOST_STOP_TIME, "boost", "stopTime"),
          at(GameItemFact.QUANTUM_BOOST_IFCS_HANDOVER_DOWN_TIME, "boost", "ifcsHandoverDownTime"),
          at(
              GameItemFact.QUANTUM_BOOST_IFCS_HANDOVER_RESPOOL_TIME,
              "boost",
              "ifcsHandoverRespoolTime"),
          at(GameItemFact.QUANTUM_BOOST_MIN_JUMP_DISTANCE, "boost", "minJumpDistance"));

  /** The threshold and caps of a damage resistance macro's channels. */
  private static final List<Field> ARMOR_FIELDS =
      List.of(
          channel(GameItemFact.ARMOR_PHYSICAL_THRESHOLD, "physical", "threshold"),
          channel(GameItemFact.ARMOR_PHYSICAL_DAMAGE_CAP, "physical", "damageCap"),
          channel(GameItemFact.ARMOR_PHYSICAL_DAMAGE_CAP_LIMIT, "physical", "damageCapLimit"),
          channel(GameItemFact.ARMOR_ENERGY_THRESHOLD, "energy", "threshold"),
          channel(GameItemFact.ARMOR_ENERGY_DAMAGE_CAP, "energy", "damageCap"),
          channel(GameItemFact.ARMOR_ENERGY_DAMAGE_CAP_LIMIT, "energy", "damageCapLimit"),
          channel(GameItemFact.ARMOR_DISTORTION_THRESHOLD, "distortion", "threshold"),
          channel(GameItemFact.ARMOR_DISTORTION_DAMAGE_CAP, "distortion", "damageCap"),
          channel(GameItemFact.ARMOR_DISTORTION_DAMAGE_CAP_LIMIT, "distortion", "damageCapLimit"),
          channel(GameItemFact.ARMOR_THERMAL_THRESHOLD, "thermal", "threshold"),
          channel(GameItemFact.ARMOR_THERMAL_DAMAGE_CAP, "thermal", "damageCap"),
          channel(GameItemFact.ARMOR_THERMAL_DAMAGE_CAP_LIMIT, "thermal", "damageCapLimit"),
          channel(GameItemFact.ARMOR_BIOCHEMICAL_THRESHOLD, "biochemical", "threshold"),
          channel(GameItemFact.ARMOR_BIOCHEMICAL_DAMAGE_CAP, "biochemical", "damageCap"),
          channel(GameItemFact.ARMOR_BIOCHEMICAL_DAMAGE_CAP_LIMIT, "biochemical", "damageCapLimit"),
          channel(GameItemFact.ARMOR_STUN_THRESHOLD, "stun", "threshold"),
          channel(GameItemFact.ARMOR_STUN_DAMAGE_CAP, "stun", "damageCap"),
          channel(GameItemFact.ARMOR_STUN_DAMAGE_CAP_LIMIT, "stun", "damageCapLimit"));

  /** The multipliers of a damage resistance macro's non-physical channels, read as mitigation. */
  private static final List<Field> ARMOR_MITIGATIONS =
      List.of(
          channel(GameItemFact.ARMOR_MITIGATION_ENERGY, "energy", "multiplier"),
          channel(GameItemFact.ARMOR_MITIGATION_DISTORTION, "distortion", "multiplier"),
          channel(GameItemFact.ARMOR_MITIGATION_THERMAL, "thermal", "multiplier"),
          channel(GameItemFact.ARMOR_MITIGATION_BIOCHEMICAL, "biochemical", "multiplier"),
          channel(GameItemFact.ARMOR_MITIGATION_STUN, "stun", "multiplier"));

  /** The signature multipliers of a vehicle armour row. */
  private static final List<Field> VEHICLE_ARMOR_SIGNALS =
      List.of(
          at(GameItemFact.ARMOR_SIGNAL_INFRARED, "signalInfrared"),
          at(GameItemFact.ARMOR_SIGNAL_ELECTROMAGNETIC, "signalElectromagnetic"),
          at(GameItemFact.ARMOR_SIGNAL_CROSS_SECTION, "signalCrossSection"));

  /** The damage multipliers of a vehicle armour whose damage is of the kind {@code info}. */
  private static final List<Field> VEHICLE_ARMOR_DAMAGE_MULTIPLIERS =
      List.of(
          at(GameItemFact.VEHICLE_ARMOR_DAMAGE_MULTIPLIER_PHYSICAL, "physical"),
          at(GameItemFact.VEHICLE_ARMOR_DAMAGE_MULTIPLIER_ENERGY, "energy"),
          at(GameItemFact.VEHICLE_ARMOR_DAMAGE_MULTIPLIER_DISTORTION, "distortion"),
          at(GameItemFact.VEHICLE_ARMOR_DAMAGE_MULTIPLIER_THERMAL, "thermal"),
          at(GameItemFact.VEHICLE_ARMOR_DAMAGE_MULTIPLIER_BIOCHEMICAL, "biochemical"),
          at(GameItemFact.VEHICLE_ARMOR_DAMAGE_MULTIPLIER_STUN, "stun"));

  /** The penetration resistance and deflection values of a vehicle armour row. */
  private static final List<Field> VEHICLE_ARMOR_FIELDS =
      List.of(
          penetration(GameItemFact.VEHICLE_ARMOR_PENETRATION_BASE_REDUCTION),
          absorption(GameItemFact.VEHICLE_ARMOR_PENETRATION_ABSORPTION_PHYSICAL, "physical"),
          absorption(GameItemFact.VEHICLE_ARMOR_PENETRATION_ABSORPTION_ENERGY, "energy"),
          absorption(GameItemFact.VEHICLE_ARMOR_PENETRATION_ABSORPTION_DISTORTION, "distortion"),
          absorption(GameItemFact.VEHICLE_ARMOR_PENETRATION_ABSORPTION_THERMAL, "thermal"),
          absorption(GameItemFact.VEHICLE_ARMOR_PENETRATION_ABSORPTION_BIOCHEMICAL, "biochemical"),
          absorption(GameItemFact.VEHICLE_ARMOR_PENETRATION_ABSORPTION_STUN, "stun"),
          deflection(GameItemFact.VEHICLE_ARMOR_DEFLECTION_PHYSICAL, "physical"),
          deflection(GameItemFact.VEHICLE_ARMOR_DEFLECTION_ENERGY, "energy"),
          deflection(GameItemFact.VEHICLE_ARMOR_DEFLECTION_DISTORTION, "distortion"),
          deflection(GameItemFact.VEHICLE_ARMOR_DEFLECTION_THERMAL, "thermal"),
          deflection(GameItemFact.VEHICLE_ARMOR_DEFLECTION_BIOCHEMICAL, "biochemical"),
          deflection(GameItemFact.VEHICLE_ARMOR_DEFLECTION_STUN, "stun"));

  /** The field of a vehicle armour row holding its damage. */
  private static final String DAMAGE_MULTIPLIER = "damageMultiplier";

  /** The field of a vehicle armour's damage holding its total. */
  private static final String DAMAGE_TOTAL = "damageTotal";

  /** The kind of a vehicle armour's damage that states a multiplier per damage type. */
  private static final String DAMAGE_INFO = "info";

  /** The kind of a vehicle armour's damage that states a damage total. */
  private static final String DAMAGE_PARAMETERS = "parameters";

  private final Map<String, Read> shields = new HashMap<>();
  private final Map<String, Read> quantumDrives = new HashMap<>();
  private final Map<String, Read> macros = new HashMap<>();
  private final Map<String, Read> flows = new HashMap<>();
  private final Map<String, Read> vehicleArmors = new HashMap<>();

  /**
   * One value of a row, found by its field path.
   *
   * @param fact the fact the value is stored as
   * @param path the field names from the row down to the number
   */
  private record Field(@NotNull GameItemFact fact, @NotNull List<String> path) {}

  /**
   * A list of ranges, one per damage type.
   *
   * @param name the row's field holding the list
   * @param minimums the facts of each range's minimum, by position
   * @param maximums the facts of each range's maximum, by position
   */
  private record Ranges(
      @NotNull String name,
      @NotNull List<GameItemFact> minimums,
      @NotNull List<GameItemFact> maximums) {}

  /**
   * The facts read from one row.
   *
   * @param values the finite values by fact
   * @param unstated the facts the row states in a form not read
   */
  private record Read(
      @NotNull Map<GameItemFact, Double> values, @NotNull Set<GameItemFact> unstated) {

    /** Creates an empty read to fill. */
    Read() {
      this(new EnumMap<>(GameItemFact.class), EnumSet.noneOf(GameItemFact.class));
    }
  }

  /**
   * Lists the numbers the facts are read from.
   *
   * @return the field paths by dataset path, the entries of a list named by {@code []}
   */
  @NotNull
  @Unmodifiable
  static Map<String, List<String>> numberPaths() {
    return Map.of(
        Paths.SHIELDS,
        Stream.concat(
                paths("", SHIELD_FIELDS),
                Stream.of(RESISTANCE, ABSORPTION)
                    .flatMap(
                        ranges -> Stream.of(ranges.name() + "[].min", ranges.name() + "[].max")))
            .toList(),
        Paths.QUANTUM_DRIVES,
        paths("", QUANTUM_FIELDS).toList(),
        Paths.RESISTANCE_MACROS,
        Stream.concat(paths("", ARMOR_FIELDS), paths("", ARMOR_MITIGATIONS)).toList(),
        Paths.VEHICLE_ARMOR,
        Stream.of(
                paths("", VEHICLE_ARMOR_SIGNALS),
                paths("", VEHICLE_ARMOR_FIELDS),
                paths(DAMAGE_MULTIPLIER + ".", VEHICLE_ARMOR_DAMAGE_MULTIPLIERS),
                Stream.of(DAMAGE_MULTIPLIER + "." + DAMAGE_TOTAL))
            .flatMap(Function.identity())
            .toList());
  }

  @NotNull
  private static Stream<String> paths(@NotNull String prefix, @NotNull List<Field> fields) {
    return fields.stream().map(field -> prefix + String.join(".", field.path()));
  }

  /**
   * Takes a shield generator row.
   *
   * @param owner the item's GUID
   * @param row the {@code configurations.shieldGenerators} row
   */
  void acceptShield(@NotNull String owner, @NotNull JsonNode row) {
    shields.computeIfAbsent(owner, _ -> shield(row));
  }

  /**
   * Takes a quantum drive row.
   *
   * @param owner the item's GUID
   * @param row the {@code configurations.quantumDrives} row
   */
  void acceptQuantumDrive(@NotNull String owner, @NotNull JsonNode row) {
    quantumDrives.computeIfAbsent(owner, _ -> quantumDrive(row));
  }

  /**
   * Takes a damage resistance macro row.
   *
   * @param guid the macro's GUID
   * @param row the {@code definitions.damageResistanceMacros} row
   */
  void acceptMacro(@NotNull String guid, @NotNull JsonNode row) {
    macros.computeIfAbsent(guid, _ -> macro(row));
  }

  /**
   * Takes a resource component row.
   *
   * @param owner the item's GUID
   * @param row the {@code configurations.resourceComponents} row
   */
  void acceptFlows(@NotNull String owner, @NotNull JsonNode row) {
    flows.computeIfAbsent(
        owner, _ -> new Read(P4kReducedFlowFacts.read(row), EnumSet.noneOf(GameItemFact.class)));
  }

  /**
   * Takes a vehicle armour row.
   *
   * @param owner the item's GUID
   * @param row the {@code configurations.vehicleArmor} row
   */
  void acceptVehicleArmor(@NotNull String owner, @NotNull JsonNode row) {
    vehicleArmors.computeIfAbsent(owner, _ -> vehicleArmor(row));
  }

  /**
   * Builds the facts of one item; each group keeps the origin of the rows it is read from, a suit
   * armour's that of its rows and the linked macro's. A group with a cell the catalogue cannot read
   * is unstated as a whole.
   *
   * @param guid the item's GUID
   * @param macroGuid the GUID of the damage resistance macro the item's suit armour links, or
   *     {@code null}
   * @param owned the evidence of the rows the item owns by stat source
   * @param macro the evidence of the linked macro's rows
   * @return the facts, or {@code null} when the item has none
   */
  @Nullable
  P4kItemFacts build(
      @NotNull String guid,
      @Nullable String macroGuid,
      @NotNull Map<P4kStatSource, Evidence> owned,
      @NotNull Evidence macro) {
    Map<GameItemFact, Double> values = new EnumMap<>(GameItemFact.class);
    Map<GameItemFact, P4kValueOrigin> origins = new EnumMap<>(GameItemFact.class);
    Set<GameItemFact> unstated = EnumSet.noneOf(GameItemFact.class);
    Map<GameItemFactGroup, Read> reads = new EnumMap<>(GameItemFactGroup.class);
    reads.put(GameItemFactGroup.SHIELD, shields.get(guid));
    reads.put(GameItemFactGroup.QUANTUM_DRIVE, quantumDrives.get(guid));
    reads.put(GameItemFactGroup.SUIT_ARMOR, macroGuid == null ? null : macros.get(macroGuid));
    reads.put(GameItemFactGroup.RESOURCE_FLOWS, flows.get(guid));
    reads.put(GameItemFactGroup.VEHICLE_ARMOR, vehicleArmors.get(guid));
    reads.forEach((group, read) -> {
      Evidence evidence = evidenceOf(group, owned, macro);
      if (!evidence.unreadable().isEmpty()) {
        unstated.addAll(group.facts());
      } else if (read != null) {
        values.putAll(read.values());
        read.values().keySet().forEach(fact -> origins.put(fact, evidence.origin()));
        unstated.addAll(read.unstated());
      }
    });
    return values.isEmpty() && unstated.isEmpty()
        ? null
        : new P4kItemFacts(values, origins, unstated);
  }

  /**
   * Returns the evidence of the rows a group of facts is read from.
   *
   * @param group the group
   * @param owned the evidence of the item's rows by stat source
   * @param macro the evidence of the linked macro's rows
   * @return the evidence, {@link Evidence#NONE} when the item owns no row of the group
   */
  @NotNull
  private static Evidence evidenceOf(
      @NotNull GameItemFactGroup group,
      @NotNull Map<P4kStatSource, Evidence> owned,
      @NotNull Evidence macro) {
    return switch (group) {
      case SHIELD -> owned.getOrDefault(P4kStatSource.SHIELD, Evidence.NONE);
      case QUANTUM_DRIVE -> owned.getOrDefault(P4kStatSource.QUANTUM_DRIVE, Evidence.NONE);
      case SUIT_ARMOR -> owned.getOrDefault(P4kStatSource.SUIT_ARMOR, Evidence.NONE).and(macro);
      case RESOURCE_FLOWS -> owned.getOrDefault(P4kStatSource.RESOURCE_FLOWS, Evidence.NONE);
      case VEHICLE_ARMOR -> owned.getOrDefault(P4kStatSource.VEHICLE_ARMOR, Evidence.NONE);
    };
  }

  /**
   * Reads a shield generator row.
   *
   * @param row the row
   * @return its facts
   */
  @NotNull
  private static Read shield(@NotNull JsonNode row) {
    Read read = new Read();
    readFields(row, SHIELD_FIELDS, read);
    readRanges(row, RESISTANCE, read);
    readRanges(row, ABSORPTION, read);
    return read;
  }

  /**
   * Reads a quantum drive row.
   *
   * @param row the row
   * @return its facts
   */
  @NotNull
  private static Read quantumDrive(@NotNull JsonNode row) {
    Read read = new Read();
    Double range = P4kReducedCells.number(row.get("jumpRange"));
    if (range != null && range < UNLIMITED_RANGE) {
      read.values().put(GameItemFact.QUANTUM_JUMP_RANGE, range);
    }
    readFields(row, QUANTUM_FIELDS, read);
    return read;
  }

  /**
   * Reads a damage resistance macro row.
   *
   * @param row the row
   * @return its facts
   */
  @NotNull
  private static Read macro(@NotNull JsonNode row) {
    Read read = new Read();
    readFields(row, ARMOR_FIELDS, read);
    for (Field field : ARMOR_MITIGATIONS) {
      Double multiplier = number(row, field.path());
      if (multiplier != null) {
        read.values().put(field.fact(), 1.0 - multiplier);
      }
    }
    return read;
  }

  /**
   * Reads a vehicle armour row: its signals, its damage multipliers or damage total by the kind of
   * its damage, and its penetration resistance and deflection values.
   *
   * @param row the row
   * @return its facts
   */
  @NotNull
  private static Read vehicleArmor(@NotNull JsonNode row) {
    Read read = new Read();
    readFields(row, VEHICLE_ARMOR_SIGNALS, read);
    readFields(row, VEHICLE_ARMOR_FIELDS, read);
    JsonNode damage = P4kReducedCells.field(row, DAMAGE_MULTIPLIER);
    String kind = P4kReducedCells.text(damage.get("kind"));
    if (DAMAGE_INFO.equals(kind)) {
      readFields(damage, VEHICLE_ARMOR_DAMAGE_MULTIPLIERS, read);
    } else if (DAMAGE_PARAMETERS.equals(kind)) {
      putIfFinite(
          read,
          GameItemFact.VEHICLE_ARMOR_DAMAGE_TOTAL,
          P4kReducedCells.field(damage, DAMAGE_TOTAL));
    }
    return read;
  }

  /**
   * Reads single values into a read; a field without a finite number gives none.
   *
   * @param row the row
   * @param fields the fields to read
   * @param read receives the values
   */
  private static void readFields(
      @NotNull JsonNode row, @NotNull List<Field> fields, @NotNull Read read) {
    for (Field field : fields) {
      Double value = number(row, field.path());
      if (value != null) {
        read.values().put(field.fact(), value);
      }
    }
  }

  /**
   * Reads a list of ranges by damage type; a list of another length leaves all its facts unstated.
   *
   * @param row the row
   * @param ranges the list's field and facts
   * @param read receives the values or the unstated facts
   */
  private static void readRanges(
      @NotNull JsonNode row, @NotNull Ranges ranges, @NotNull Read read) {
    List<JsonNode> list = P4kReducedCells.list(row.get(ranges.name()));
    if (list.size() != DAMAGE_TYPES) {
      read.unstated().addAll(ranges.minimums());
      read.unstated().addAll(ranges.maximums());
      return;
    }
    for (int i = 0; i < DAMAGE_TYPES; i++) {
      JsonNode range = list.get(i);
      putIfFinite(read, ranges.minimums().get(i), P4kReducedCells.field(range, "min"));
      putIfFinite(read, ranges.maximums().get(i), P4kReducedCells.field(range, "max"));
    }
  }

  /**
   * Stores one value when it is a finite number.
   *
   * @param read receives the value
   * @param fact the fact
   * @param node the node holding the number
   */
  private static void putIfFinite(
      @NotNull Read read, @NotNull GameItemFact fact, @NotNull JsonNode node) {
    Double value = P4kReducedCells.number(node);
    if (value != null) {
      read.values().put(fact, value);
    }
  }

  /**
   * Reads the number at a field path, unwrapping each cell on the way.
   *
   * @param row the row
   * @param path the field names
   * @return the number, or {@code null} when a field is absent or holds no finite number
   */
  @Nullable
  private static Double number(@NotNull JsonNode row, @NotNull List<String> path) {
    JsonNode node = row;
    for (String name : path) {
      node = P4kReducedCells.field(node, name);
    }
    return P4kReducedCells.number(node);
  }

  /**
   * Names a value of a row.
   *
   * @param fact the fact
   * @param path the field names from the row down to the number
   * @return the field
   */
  @NotNull
  private static Field at(@NotNull GameItemFact fact, @NotNull String... path) {
    return new Field(fact, List.of(path));
  }

  /**
   * Names a value of one channel of a damage resistance macro row.
   *
   * @param fact the fact
   * @param channel the channel, e.g. {@code energy}
   * @param name the channel's field
   * @return the field
   */
  @NotNull
  private static Field channel(
      @NotNull GameItemFact fact, @NotNull String channel, @NotNull String name) {
    return at(fact, "damageResistance", channel, name);
  }

  /**
   * Names the base penetration reduction of a vehicle armour row.
   *
   * @param fact the fact
   * @return the field
   */
  @NotNull
  private static Field penetration(@NotNull GameItemFact fact) {
    return at(fact, "armorPenetrationResistance", "basePenetrationReduction");
  }

  /**
   * Names one damage type's penetration absorption of a vehicle armour row.
   *
   * @param fact the fact
   * @param type the damage type's field, e.g. {@code energy}
   * @return the field
   */
  @NotNull
  private static Field absorption(@NotNull GameItemFact fact, @NotNull String type) {
    return at(fact, "armorPenetrationResistance", "penetrationAbsorptionForType", type);
  }

  /**
   * Names one damage type's deflection value of a vehicle armour row.
   *
   * @param fact the fact
   * @param type the damage type's field, e.g. {@code energy}
   * @return the field
   */
  @NotNull
  private static Field deflection(@NotNull GameItemFact fact, @NotNull String type) {
    return at(fact, "armorDeflection", "deflectionValue", type);
  }
}
