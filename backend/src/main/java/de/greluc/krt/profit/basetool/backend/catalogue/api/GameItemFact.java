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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A value of an item component the P4K catalogue states beside the blueprint stats (REQ-P4K-111).
 * The names are disjoint from {@link BlueprintStatProperty}'s, so both share the item's {@code
 * stats} of the exchange catalogue; the damage types of a shield's or an armour's values are
 * physical, energy, distortion, thermal, biochemical and stun.
 */
@Getter
@RequiredArgsConstructor
public enum GameItemFact {
  /** Shield health regenerated per second. */
  SHIELD_MAX_REGEN(GameItemFactUnit.HEALTH_PER_SECOND, GameItemFactGroup.SHIELD),
  /** Delay before a damaged shield regenerates. */
  SHIELD_DAMAGED_REGEN_DELAY(GameItemFactUnit.SECOND, GameItemFactGroup.SHIELD),
  /** Delay before a downed shield regenerates. */
  SHIELD_DOWNED_REGEN_DELAY(GameItemFactUnit.SECOND, GameItemFactGroup.SHIELD),
  /** Share of shield health that decays. */
  SHIELD_DECAY_RATIO(GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD),
  /** Resistance of the shield against electrical charge damage. */
  SHIELD_ELECTRICAL_CHARGE_DAMAGE_RESISTANCE(GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD),
  /** Lowest physical damage resistance. */
  SHIELD_RESISTANCE_PHYSICAL_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest physical damage resistance. */
  SHIELD_RESISTANCE_PHYSICAL_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest energy damage resistance. */
  SHIELD_RESISTANCE_ENERGY_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest energy damage resistance. */
  SHIELD_RESISTANCE_ENERGY_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest distortion damage resistance. */
  SHIELD_RESISTANCE_DISTORTION_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest distortion damage resistance. */
  SHIELD_RESISTANCE_DISTORTION_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest thermal damage resistance. */
  SHIELD_RESISTANCE_THERMAL_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest thermal damage resistance. */
  SHIELD_RESISTANCE_THERMAL_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest biochemical damage resistance. */
  SHIELD_RESISTANCE_BIOCHEMICAL_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest biochemical damage resistance. */
  SHIELD_RESISTANCE_BIOCHEMICAL_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest stun damage resistance. */
  SHIELD_RESISTANCE_STUN_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest stun damage resistance. */
  SHIELD_RESISTANCE_STUN_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest physical damage absorption. */
  SHIELD_ABSORPTION_PHYSICAL_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest physical damage absorption. */
  SHIELD_ABSORPTION_PHYSICAL_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest energy damage absorption. */
  SHIELD_ABSORPTION_ENERGY_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest energy damage absorption. */
  SHIELD_ABSORPTION_ENERGY_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest distortion damage absorption. */
  SHIELD_ABSORPTION_DISTORTION_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest distortion damage absorption. */
  SHIELD_ABSORPTION_DISTORTION_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest thermal damage absorption. */
  SHIELD_ABSORPTION_THERMAL_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest thermal damage absorption. */
  SHIELD_ABSORPTION_THERMAL_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest biochemical damage absorption. */
  SHIELD_ABSORPTION_BIOCHEMICAL_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest biochemical damage absorption. */
  SHIELD_ABSORPTION_BIOCHEMICAL_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest stun damage absorption. */
  SHIELD_ABSORPTION_STUN_MIN(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Highest stun damage absorption. */
  SHIELD_ABSORPTION_STUN_MAX(
      GameItemFactUnit.FRACTION, GameItemFactGroup.SHIELD, ValueAssumption.SHIELD_DAMAGE_TYPES),
  /** Lowest share of a hit's alpha damage that stuns the shield. */
  SHIELD_STUN_MIN_ALPHA_DAMAGE_RATIO(GameItemFactUnit.RATIO, GameItemFactGroup.SHIELD),
  /** Highest share of a hit's alpha damage that stuns the shield. */
  SHIELD_STUN_MAX_ALPHA_DAMAGE_RATIO(GameItemFactUnit.RATIO, GameItemFactGroup.SHIELD),
  /** Shortest stun of the shield. */
  SHIELD_STUN_MIN_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.SHIELD),
  /** Longest stun of the shield. */
  SHIELD_STUN_MAX_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.SHIELD),
  /** Initial health of the reserve pool relative to the shield's. */
  SHIELD_RESERVE_POOL_INITIAL_HEALTH_RATIO(GameItemFactUnit.RATIO, GameItemFactGroup.SHIELD),
  /** Maximum health of the reserve pool relative to the shield's. */
  SHIELD_RESERVE_POOL_MAX_HEALTH_RATIO(GameItemFactUnit.RATIO, GameItemFactGroup.SHIELD),
  /** Regeneration rate of the reserve pool relative to the shield's. */
  SHIELD_RESERVE_POOL_REGEN_RATE_RATIO(GameItemFactUnit.RATIO, GameItemFactGroup.SHIELD),
  /** Drain rate of the reserve pool relative to the shield's regeneration. */
  SHIELD_RESERVE_POOL_DRAIN_RATE_RATIO(GameItemFactUnit.RATIO, GameItemFactGroup.SHIELD),

  /** Longest jump of the quantum drive; absent for a drive without a limit. */
  QUANTUM_JUMP_RANGE(GameItemFactUnit.METER, GameItemFactGroup.QUANTUM_DRIVE),
  /** Cooldown after a standard jump. */
  QUANTUM_COOLDOWN_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Spool-up time of a standard jump. */
  QUANTUM_SPOOL_UP_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** First-stage acceleration of a standard jump. */
  QUANTUM_STAGE_ONE_ACCEL_RATE(
      GameItemFactUnit.METER_PER_SECOND_SQUARED, GameItemFactGroup.QUANTUM_DRIVE),
  /** Second-stage acceleration of a standard jump. */
  QUANTUM_STAGE_TWO_ACCEL_RATE(
      GameItemFactUnit.METER_PER_SECOND_SQUARED, GameItemFactGroup.QUANTUM_DRIVE),
  /** Engage speed of a standard jump. */
  QUANTUM_ENGAGE_SPEED(GameItemFactUnit.METER_PER_SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Calibration rate of a standard jump. */
  QUANTUM_CALIBRATION_RATE(GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Lowest calibration requirement of a standard jump. */
  QUANTUM_MIN_CALIBRATION_REQUIREMENT(GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Highest calibration requirement of a standard jump. */
  QUANTUM_MAX_CALIBRATION_REQUIREMENT(GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Angle within which a standard jump calibrates. */
  QUANTUM_CALIBRATION_PROCESS_ANGLE_LIMIT(GameItemFactUnit.DEGREE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Angle beyond which a standard jump's calibration warns. */
  QUANTUM_CALIBRATION_WARNING_ANGLE_LIMIT(GameItemFactUnit.DEGREE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Calibration delay of a standard jump. */
  QUANTUM_CALIBRATION_DELAY(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Drive speed of a spline jump. */
  QUANTUM_SPLINE_DRIVE_SPEED(GameItemFactUnit.METER_PER_SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Cooldown after a spline jump. */
  QUANTUM_SPLINE_COOLDOWN_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Spool-up time of a spline jump. */
  QUANTUM_SPLINE_SPOOL_UP_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** First-stage acceleration of a spline jump. */
  QUANTUM_SPLINE_STAGE_ONE_ACCEL_RATE(
      GameItemFactUnit.METER_PER_SECOND_SQUARED, GameItemFactGroup.QUANTUM_DRIVE),
  /** Second-stage acceleration of a spline jump. */
  QUANTUM_SPLINE_STAGE_TWO_ACCEL_RATE(
      GameItemFactUnit.METER_PER_SECOND_SQUARED, GameItemFactGroup.QUANTUM_DRIVE),
  /** Engage speed of a spline jump. */
  QUANTUM_SPLINE_ENGAGE_SPEED(GameItemFactUnit.METER_PER_SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Calibration rate of a spline jump. */
  QUANTUM_SPLINE_CALIBRATION_RATE(GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Lowest calibration requirement of a spline jump. */
  QUANTUM_SPLINE_MIN_CALIBRATION_REQUIREMENT(
      GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Highest calibration requirement of a spline jump. */
  QUANTUM_SPLINE_MAX_CALIBRATION_REQUIREMENT(
      GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Angle within which a spline jump calibrates. */
  QUANTUM_SPLINE_CALIBRATION_PROCESS_ANGLE_LIMIT(
      GameItemFactUnit.DEGREE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Angle beyond which a spline jump's calibration warns. */
  QUANTUM_SPLINE_CALIBRATION_WARNING_ANGLE_LIMIT(
      GameItemFactUnit.DEGREE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Calibration delay of a spline jump. */
  QUANTUM_SPLINE_CALIBRATION_DELAY(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Thermal energy drawn before the ramp-up. */
  QUANTUM_PRE_RAMP_UP_THERMAL_ENERGY_DRAW(GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Thermal energy drawn during the ramp-up. */
  QUANTUM_RAMP_UP_THERMAL_ENERGY_DRAW(GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Thermal energy drawn in flight. */
  QUANTUM_IN_FLIGHT_THERMAL_ENERGY_DRAW(GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Thermal energy drawn during the ramp-down. */
  QUANTUM_RAMP_DOWN_THERMAL_ENERGY_DRAW(GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Thermal energy drawn after the ramp-down. */
  QUANTUM_POST_RAMP_DOWN_THERMAL_ENERGY_DRAW(
      GameItemFactUnit.NONE, GameItemFactGroup.QUANTUM_DRIVE),
  /** Highest speed of a quantum boost. */
  QUANTUM_BOOST_MAX_SPEED(GameItemFactUnit.METER_PER_SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Time a quantum boost takes to reach its highest speed. */
  QUANTUM_BOOST_TIME_TO_MAX_SPEED(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Duration of a quantum boost. */
  QUANTUM_BOOST_USE_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Recharge time of a quantum boost. */
  QUANTUM_BOOST_RECHARGE_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Time a quantum boost takes to stop. */
  QUANTUM_BOOST_STOP_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Down time of the flight control handover after a quantum boost. */
  QUANTUM_BOOST_IFCS_HANDOVER_DOWN_TIME(GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Respool time of the flight control handover after a quantum boost. */
  QUANTUM_BOOST_IFCS_HANDOVER_RESPOOL_TIME(
      GameItemFactUnit.SECOND, GameItemFactGroup.QUANTUM_DRIVE),
  /** Shortest jump distance of a quantum boost. */
  QUANTUM_BOOST_MIN_JUMP_DISTANCE(GameItemFactUnit.METER, GameItemFactGroup.QUANTUM_DRIVE),

  /** Energy damage mitigation, {@code 1 − multiplier}. */
  ARMOR_MITIGATION_ENERGY(GameItemFactUnit.PERCENT, GameItemFactGroup.SUIT_ARMOR),
  /** Distortion damage mitigation, {@code 1 − multiplier}. */
  ARMOR_MITIGATION_DISTORTION(GameItemFactUnit.PERCENT, GameItemFactGroup.SUIT_ARMOR),
  /** Thermal damage mitigation, {@code 1 − multiplier}. */
  ARMOR_MITIGATION_THERMAL(GameItemFactUnit.PERCENT, GameItemFactGroup.SUIT_ARMOR),
  /** Biochemical damage mitigation, {@code 1 − multiplier}. */
  ARMOR_MITIGATION_BIOCHEMICAL(GameItemFactUnit.PERCENT, GameItemFactGroup.SUIT_ARMOR),
  /** Stun damage mitigation, {@code 1 − multiplier}. */
  ARMOR_MITIGATION_STUN(GameItemFactUnit.PERCENT, GameItemFactGroup.SUIT_ARMOR),
  /** Physical damage threshold. */
  ARMOR_PHYSICAL_THRESHOLD(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Physical damage cap. */
  ARMOR_PHYSICAL_DAMAGE_CAP(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Physical damage cap limit. */
  ARMOR_PHYSICAL_DAMAGE_CAP_LIMIT(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Energy damage threshold. */
  ARMOR_ENERGY_THRESHOLD(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Energy damage cap. */
  ARMOR_ENERGY_DAMAGE_CAP(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Energy damage cap limit. */
  ARMOR_ENERGY_DAMAGE_CAP_LIMIT(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Distortion damage threshold. */
  ARMOR_DISTORTION_THRESHOLD(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Distortion damage cap. */
  ARMOR_DISTORTION_DAMAGE_CAP(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Distortion damage cap limit. */
  ARMOR_DISTORTION_DAMAGE_CAP_LIMIT(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Thermal damage threshold. */
  ARMOR_THERMAL_THRESHOLD(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Thermal damage cap. */
  ARMOR_THERMAL_DAMAGE_CAP(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Thermal damage cap limit. */
  ARMOR_THERMAL_DAMAGE_CAP_LIMIT(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Biochemical damage threshold. */
  ARMOR_BIOCHEMICAL_THRESHOLD(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Biochemical damage cap. */
  ARMOR_BIOCHEMICAL_DAMAGE_CAP(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Biochemical damage cap limit. */
  ARMOR_BIOCHEMICAL_DAMAGE_CAP_LIMIT(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Stun damage threshold. */
  ARMOR_STUN_THRESHOLD(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Stun damage cap. */
  ARMOR_STUN_DAMAGE_CAP(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),
  /** Stun damage cap limit. */
  ARMOR_STUN_DAMAGE_CAP_LIMIT(GameItemFactUnit.NONE, GameItemFactGroup.SUIT_ARMOR),

  /** Power segments drawn while online. */
  POWER_CONSUMPTION_SEGMENTS(GameItemFactUnit.POWER_SEGMENT, GameItemFactGroup.RESOURCE_FLOWS),
  /** Power drawn while online, in standard resource units. */
  POWER_CONSUMPTION_SRU(GameItemFactUnit.SRU_PER_SECOND, GameItemFactGroup.RESOURCE_FLOWS),
  /** Smallest share of its power draw the component works with while online. */
  POWER_MIN_CONSUMPTION_FRACTION(GameItemFactUnit.FRACTION, GameItemFactGroup.RESOURCE_FLOWS),
  /** Power segments drawn while travelling. */
  POWER_CONSUMPTION_TRAVELLING_SEGMENTS(
      GameItemFactUnit.POWER_SEGMENT, GameItemFactGroup.RESOURCE_FLOWS),
  /** Power drawn while travelling, in standard resource units. */
  POWER_CONSUMPTION_TRAVELLING_SRU(
      GameItemFactUnit.SRU_PER_SECOND, GameItemFactGroup.RESOURCE_FLOWS),
  /** Coolant drawn while online. */
  COOLANT_CONSUMPTION(GameItemFactUnit.SRU_PER_SECOND, GameItemFactGroup.RESOURCE_FLOWS),
  /** Fuel drawn while online, in standard resource units. */
  FUEL_CONSUMPTION(GameItemFactUnit.SRU_PER_SECOND, GameItemFactGroup.RESOURCE_FLOWS),
  /** Fuel drawn while online, in hundredths of a standard resource unit. */
  FUEL_CONSUMPTION_CENTI_SRU(
      GameItemFactUnit.CENTI_SRU_PER_SECOND, GameItemFactGroup.RESOURCE_FLOWS),
  /** Quantum fuel drawn while travelling, in standard resource units. */
  QUANTUM_FUEL_CONSUMPTION(GameItemFactUnit.SRU_PER_SECOND, GameItemFactGroup.RESOURCE_FLOWS),
  /** Quantum fuel drawn while travelling, in millionths of a standard resource unit. */
  QUANTUM_FUEL_CONSUMPTION_MICRO_SRU(
      GameItemFactUnit.MICRO_SRU_PER_SECOND, GameItemFactGroup.RESOURCE_FLOWS),
  /** Power segment the low power range starts at. */
  POWER_RANGE_LOW_START(GameItemFactUnit.POWER_SEGMENT, GameItemFactGroup.RESOURCE_FLOWS),
  /** Performance modifier of the low power range. */
  POWER_RANGE_LOW_MODIFIER(GameItemFactUnit.MULTIPLIER, GameItemFactGroup.RESOURCE_FLOWS),
  /** Power segment the medium power range starts at. */
  POWER_RANGE_MEDIUM_START(GameItemFactUnit.POWER_SEGMENT, GameItemFactGroup.RESOURCE_FLOWS),
  /** Performance modifier of the medium power range. */
  POWER_RANGE_MEDIUM_MODIFIER(GameItemFactUnit.MULTIPLIER, GameItemFactGroup.RESOURCE_FLOWS),
  /** Power segment the high power range starts at. */
  POWER_RANGE_HIGH_START(GameItemFactUnit.POWER_SEGMENT, GameItemFactGroup.RESOURCE_FLOWS),
  /** Performance modifier of the high power range. */
  POWER_RANGE_HIGH_MODIFIER(GameItemFactUnit.MULTIPLIER, GameItemFactGroup.RESOURCE_FLOWS),

  /** Infrared signature multiplier of a vehicle armour. */
  ARMOR_SIGNAL_INFRARED(GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Electromagnetic signature multiplier of a vehicle armour. */
  ARMOR_SIGNAL_ELECTROMAGNETIC(GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Cross-section signature multiplier of a vehicle armour. */
  ARMOR_SIGNAL_CROSS_SECTION(GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Physical damage multiplier of a vehicle armour. */
  VEHICLE_ARMOR_DAMAGE_MULTIPLIER_PHYSICAL(
      GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Energy damage multiplier of a vehicle armour. */
  VEHICLE_ARMOR_DAMAGE_MULTIPLIER_ENERGY(
      GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Distortion damage multiplier of a vehicle armour. */
  VEHICLE_ARMOR_DAMAGE_MULTIPLIER_DISTORTION(
      GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Thermal damage multiplier of a vehicle armour. */
  VEHICLE_ARMOR_DAMAGE_MULTIPLIER_THERMAL(
      GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Biochemical damage multiplier of a vehicle armour. */
  VEHICLE_ARMOR_DAMAGE_MULTIPLIER_BIOCHEMICAL(
      GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Stun damage multiplier of a vehicle armour. */
  VEHICLE_ARMOR_DAMAGE_MULTIPLIER_STUN(
      GameItemFactUnit.MULTIPLIER, GameItemFactGroup.VEHICLE_ARMOR),
  /** Total damage of a vehicle armour that states damage parameters instead of multipliers. */
  VEHICLE_ARMOR_DAMAGE_TOTAL(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Base penetration reduction of a vehicle armour. */
  VEHICLE_ARMOR_PENETRATION_BASE_REDUCTION(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Physical penetration absorption of a vehicle armour. */
  VEHICLE_ARMOR_PENETRATION_ABSORPTION_PHYSICAL(
      GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Energy penetration absorption of a vehicle armour. */
  VEHICLE_ARMOR_PENETRATION_ABSORPTION_ENERGY(
      GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Distortion penetration absorption of a vehicle armour. */
  VEHICLE_ARMOR_PENETRATION_ABSORPTION_DISTORTION(
      GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Thermal penetration absorption of a vehicle armour. */
  VEHICLE_ARMOR_PENETRATION_ABSORPTION_THERMAL(
      GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Biochemical penetration absorption of a vehicle armour. */
  VEHICLE_ARMOR_PENETRATION_ABSORPTION_BIOCHEMICAL(
      GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Stun penetration absorption of a vehicle armour. */
  VEHICLE_ARMOR_PENETRATION_ABSORPTION_STUN(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Physical damage a vehicle armour deflects. */
  VEHICLE_ARMOR_DEFLECTION_PHYSICAL(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Energy damage a vehicle armour deflects. */
  VEHICLE_ARMOR_DEFLECTION_ENERGY(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Distortion damage a vehicle armour deflects. */
  VEHICLE_ARMOR_DEFLECTION_DISTORTION(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Thermal damage a vehicle armour deflects. */
  VEHICLE_ARMOR_DEFLECTION_THERMAL(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Biochemical damage a vehicle armour deflects. */
  VEHICLE_ARMOR_DEFLECTION_BIOCHEMICAL(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR),
  /** Stun damage a vehicle armour deflects. */
  VEHICLE_ARMOR_DEFLECTION_STUN(GameItemFactUnit.NONE, GameItemFactGroup.VEHICLE_ARMOR);

  /** The unit the value is stored in. */
  @NotNull private final GameItemFactUnit unit;

  /** The item component the value describes. */
  @NotNull private final GameItemFactGroup group;

  /**
   * The assumption the fact's name rests on, or {@code null} when it is evidenced (REQ-LCALC-001).
   */
  @Nullable private final ValueAssumption assumption;

  /**
   * Creates a fact whose name is evidenced.
   *
   * @param unit the unit the value is stored in
   * @param group the item component the value describes
   */
  GameItemFact(@NotNull GameItemFactUnit unit, @NotNull GameItemFactGroup group) {
    this(unit, group, null);
  }
}
