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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.Channels;
import de.greluc.krt.profit.basetool.frontend.loadout.model.KeyValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutArmourDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDamageDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFlightDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFlowsDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutQuantumDriveDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSumDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponGroupDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Reads the calculator's answer as the lists of the values panel (REQ-LCALC-003). */
final class StatedValues {

  private static final String METER_PER_SECOND = "METER_PER_SECOND";
  private static final String DEGREE_PER_SECOND = "DEGREE_PER_SECOND";
  private static final String SECOND = "SECOND";
  private static final String CARGO_UNIT = "SCU";

  private StatedValues() {}

  /**
   * Lists the values by their heading. A sum nothing contributes to is left out.
   *
   * @param values the calculator's answer
   * @return the values by the group's part of the message key, in the order of the panel
   */
  static @NotNull Map<String, List<StatedValue>> of(@NotNull LoadoutValuesDto values) {
    Map<String, List<StatedValue>> groups = new LinkedHashMap<>();
    groups.put("damage", damage(values.damage()));
    groups.put("defence", defence(values));
    groups.put(
        "power",
        flows(
            values.resources().power(),
            "power",
            LoadoutValueKind.POWER_GENERATED,
            LoadoutValueKind.POWER_DRAWN));
    groups.put(
        "cooling",
        flows(
            values.resources().cooling(),
            "cooling",
            LoadoutValueKind.COOLING_GENERATED,
            LoadoutValueKind.COOLING_DRAWN));
    groups.put("travel", travel(values));
    groups.put("cargo", cargo(values));
    return groups;
  }

  /**
   * Lists the values a line about a loadout can name.
   *
   * @param values the values
   * @return those the ship has
   */
  static @NotNull List<StatedValue> of(@NotNull KeyValuesDto values) {
    List<StatedValue> stated = new ArrayList<>();
    addDamage(stated, "dps", LoadoutValueKind.NOMINAL_DPS, values.nominalDps());
    addSum(stated, "beamDps", LoadoutValueKind.BEAM_DPS, values.beamDps(), StatedValues::plain);
    addSum(
        stated,
        "shieldCapacity",
        LoadoutValueKind.SHIELD_CAPACITY,
        values.shieldCapacity(),
        StatedValues::plain);
    addDamage(stated, "missiles", LoadoutValueKind.MISSILES, values.missiles());
    if (values.quantumSpeed() != null) {
      stated.add(quantumSpeed(values.quantumSpeed()));
    }
    addSum(
        stated,
        "cargo",
        LoadoutValueKind.CARGO,
        values.cargo(),
        amount -> Map.of(CARGO_UNIT, amount));
    return stated;
  }

  private static @NotNull StatedValue quantumSpeed(@Nullable Double metersPerSecond) {
    return StatedValue.stored(
        "quantumSpeed",
        null,
        metersPerSecond == null ? null : metersPerSecond / Quantities.METERS_PER_KILOMETER,
        Quantities.KILOMETER_PER_SECOND);
  }

  /**
   * Lists the values of one weapon group.
   *
   * @param group the group
   * @return the values
   */
  static @NotNull List<StatedValue> ofGroup(@NotNull LoadoutWeaponGroupDto group) {
    List<StatedValue> stated = new ArrayList<>();
    addDamage(stated, "alpha", null, group.alpha());
    addDamage(stated, "dps", null, group.nominalDps());
    addSum(stated, "beamDps", null, group.beamDps(), StatedValues::plain);
    return stated;
  }

  private static @NotNull List<StatedValue> damage(@NotNull LoadoutDamageDto damage) {
    List<StatedValue> stated = new ArrayList<>();
    addDamage(stated, "alpha", LoadoutValueKind.ALPHA, damage.alpha());
    addDamage(stated, "dps", LoadoutValueKind.NOMINAL_DPS, damage.nominalDps());
    addSum(stated, "beamDps", LoadoutValueKind.BEAM_DPS, damage.beamDps(), StatedValues::plain);
    addDamage(stated, "missiles", LoadoutValueKind.MISSILES, damage.missiles());
    return stated;
  }

  private static @NotNull List<StatedValue> defence(@NotNull LoadoutValuesDto values) {
    List<StatedValue> stated = new ArrayList<>();
    addSum(
        stated,
        "shieldCapacity",
        LoadoutValueKind.SHIELD_CAPACITY,
        values.defence().shieldCapacity(),
        StatedValues::plain);
    for (LoadoutArmourDto armour : values.defence().armour()) {
      stated.add(StatedValue.stored("armourHealth", null, armour.health(), StatedValue.PLAIN));
    }
    stated.add(
        StatedValue.stored(
            "hullHealth",
            LoadoutValueKind.HULL_HEALTH,
            values.defence().hullHealth(),
            StatedValue.PLAIN));
    return stated;
  }

  /** A flow in several units has no one number a report could name. */
  private static @NotNull List<StatedValue> flows(
      @NotNull LoadoutFlowsDto flows,
      @NotNull String resource,
      @NotNull LoadoutValueKind generated,
      @NotNull LoadoutValueKind drawn) {
    List<StatedValue> stated = new ArrayList<>();
    addSum(
        stated,
        resource + "Generated",
        inOneUnit(flows.generated()) ? generated : null,
        flows.generated(),
        Function.identity());
    addSum(
        stated,
        resource + "Drawn",
        inOneUnit(flows.drawn()) ? drawn : null,
        flows.drawn(),
        Function.identity());
    return stated;
  }

  private static boolean inOneUnit(@Nullable LoadoutSumDto<Map<String, Double>> flow) {
    return flow != null && flow.value() != null && flow.value().size() == 1;
  }

  private static @NotNull List<StatedValue> travel(@NotNull LoadoutValuesDto values) {
    List<StatedValue> stated = new ArrayList<>();
    for (LoadoutFlightDto flight : values.travel().flight()) {
      stated.add(StatedValue.stored("scmSpeed", null, flight.scmSpeed(), METER_PER_SECOND));
      stated.add(StatedValue.stored("navSpeed", null, flight.navSpeed(), METER_PER_SECOND));
      stated.add(
          StatedValue.stored("boostForward", null, flight.boostSpeedForward(), METER_PER_SECOND));
      stated.add(
          StatedValue.stored("boostBackward", null, flight.boostSpeedBackward(), METER_PER_SECOND));
      stated.add(StatedValue.stored("pitch", null, flight.pitch(), DEGREE_PER_SECOND));
      stated.add(StatedValue.stored("yaw", null, flight.yaw(), DEGREE_PER_SECOND));
      stated.add(StatedValue.stored("roll", null, flight.roll(), DEGREE_PER_SECOND));
    }
    for (LoadoutQuantumDriveDto drive : values.travel().quantumDrives()) {
      stated.add(quantumSpeed(drive.speed()));
      stated.add(StatedValue.stored("spoolUpTime", null, drive.spoolUpTime(), SECOND));
      stated.add(StatedValue.stored("cooldownTime", null, drive.cooldownTime(), SECOND));
    }
    return stated;
  }

  private static @NotNull List<StatedValue> cargo(@NotNull LoadoutValuesDto values) {
    List<StatedValue> stated = new ArrayList<>();
    addSum(
        stated,
        "cargo",
        LoadoutValueKind.CARGO,
        values.resources().cargo(),
        amount -> Map.of(CARGO_UNIT, amount));
    return stated;
  }

  private static void addDamage(
      @NotNull List<StatedValue> stated,
      @NotNull String label,
      @Nullable LoadoutValueKind kind,
      @Nullable LoadoutSumDto<Channels> sum) {
    if (sum != null) {
      stated.add(StatedValue.damage(label, kind, sum));
    }
  }

  private static <V> void addSum(
      @NotNull List<StatedValue> stated,
      @NotNull String label,
      @Nullable LoadoutValueKind kind,
      @Nullable LoadoutSumDto<V> sum,
      @NotNull Function<V, Map<String, Double>> amounts) {
    if (sum != null) {
      stated.add(StatedValue.sum(label, kind, sum, amounts));
    }
  }

  private static @NotNull Map<String, Double> plain(@NotNull Double amount) {
    return Map.of(StatedValue.PLAIN, amount);
  }
}
