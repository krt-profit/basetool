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
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFactDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFlightDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutQuantumDriveDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShieldDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSumDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Picks the key values a part shows in the slot table and in the part dialog (REQ-LOADOUT-028). */
@Component
@RequiredArgsConstructor
class RowValues {

  private static final String LABEL = "loadout.value.";

  /** The message keys of every value {@link #ofPart} can state, in the order of the columns. */
  static final List<String> PART_LABELS =
      Stream.of(
              "alpha",
              "dps",
              "beamDps",
              "missiles",
              "part.shieldCapacity",
              "shieldRegeneration",
              "quantumSpeed",
              "spoolUpTime",
              "scmSpeed",
              "navSpeed",
              "part.powerGenerated",
              "part.coolingGenerated",
              "part.powerDrawn")
          .map(LABEL::concat)
          .toList();

  private static final String SHIELD_REGENERATION = "SHIELD_MAX_REGEN";
  private static final String METER_PER_SECOND = "METER_PER_SECOND";
  private static final String SECOND = "SECOND";

  private final Quantities quantities;

  /**
   * Lists the two key values of each part by slot path.
   *
   * @param values the calculator's answer, or {@code null} without one
   * @param locale the page's language
   * @return the values of every part that states one
   */
  @NotNull
  Map<String, List<RowValue>> bySlot(@Nullable LoadoutValuesDto values, @NotNull Locale locale) {
    Map<String, List<RowValue>> bySlot = new HashMap<>();
    if (values == null) {
      return bySlot;
    }
    values
        .damage()
        .weapons()
        .forEach(weapon -> bySlot.put(weapon.part().slot(), weapon(weapon, locale)));
    values
        .defence()
        .shields()
        .forEach(shield -> bySlot.put(shield.part().slot(), shield(shield, locale)));
    values
        .travel()
        .quantumDrives()
        .forEach(drive -> bySlot.put(drive.part().slot(), quantumDrive(drive, locale)));
    values
        .travel()
        .flight()
        .forEach(flight -> bySlot.put(flight.part().slot(), flight(flight, locale)));
    return bySlot;
  }

  /**
   * Lists the values of one part.
   *
   * @param values the values of the part alone
   * @param locale the page's language
   * @return what it states, resources in more than one unit left out
   */
  @NotNull
  List<RowValue> ofPart(@NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    bySlot(values, locale).values().forEach(shown::addAll);
    LoadoutSumDto<Channels> missiles = values.damage().missiles();
    if (missiles != null && missiles.value() != null) {
      shown.add(
          value(
              "missiles",
              missiles.value().total(),
              quantities::plain,
              estimated(missiles),
              locale));
    }
    addFlow(shown, "part.powerGenerated", values.resources().power().generated(), locale);
    addFlow(shown, "part.coolingGenerated", values.resources().cooling().generated(), locale);
    addFlow(shown, "part.powerDrawn", values.resources().power().drawn(), locale);
    return shown;
  }

  private @NotNull List<RowValue> weapon(@NotNull LoadoutWeaponDto weapon, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    if (weapon.alpha() != null) {
      shown.add(value("alpha", weapon.alpha().total(), quantities::plain, false, locale));
    }
    if (weapon.nominalDps() != null) {
      shown.add(
          value(
              "dps",
              weapon.nominalDps().total(),
              quantities::plain,
              !weapon.nominalDpsAssumptions().isEmpty(),
              locale));
    } else if (weapon.beam() != null && weapon.beam().damagePerSecond() != null) {
      shown.add(
          value("beamDps", weapon.beam().damagePerSecond(), quantities::plain, false, locale));
    }
    return shown;
  }

  private @NotNull List<RowValue> shield(@NotNull LoadoutShieldDto shield, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    if (shield.capacity() != null) {
      shown.add(value("part.shieldCapacity", shield.capacity(), quantities::plain, false, locale));
    }
    for (LoadoutFactDto fact : shield.facts()) {
      if (SHIELD_REGENERATION.equals(fact.fact())) {
        shown.add(
            value(
                "shieldRegeneration",
                fact.value(),
                in(fact.unit()),
                fact.assumption() != null,
                locale));
      }
    }
    return shown;
  }

  private @NotNull List<RowValue> quantumDrive(
      @NotNull LoadoutQuantumDriveDto drive, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    if (drive.speed() != null) {
      shown.add(value("quantumSpeed", drive.speed(), quantities::quantumSpeed, false, locale));
    }
    if (drive.spoolUpTime() != null) {
      shown.add(value("spoolUpTime", drive.spoolUpTime(), in(SECOND), false, locale));
    }
    return shown;
  }

  private @NotNull List<RowValue> flight(@NotNull LoadoutFlightDto flight, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    if (flight.scmSpeed() != null) {
      shown.add(value("scmSpeed", flight.scmSpeed(), in(METER_PER_SECOND), false, locale));
    }
    if (flight.navSpeed() != null) {
      shown.add(value("navSpeed", flight.navSpeed(), in(METER_PER_SECOND), false, locale));
    }
    return shown;
  }

  private void addFlow(
      @NotNull List<RowValue> shown,
      @NotNull String label,
      @Nullable LoadoutSumDto<Map<String, Double>> flow,
      @NotNull Locale locale) {
    if (flow == null || flow.value() == null || flow.value().size() != 1) {
      return;
    }
    flow.value()
        .forEach(
            (unit, amount) -> shown.add(value(label, amount, in(unit), estimated(flow), locale)));
  }

  private static boolean estimated(@NotNull LoadoutSumDto<?> sum) {
    return !sum.assumptions().isEmpty();
  }

  private @NotNull BiFunction<Double, Locale, String> in(@NotNull String unit) {
    return (amount, locale) -> quantities.of(amount, unit, locale);
  }

  private static @NotNull RowValue value(
      @NotNull String label,
      double amount,
      @NotNull BiFunction<Double, Locale, String> writer,
      boolean estimated,
      @NotNull Locale locale) {
    return new RowValue(LABEL + label, writer.apply(amount, locale), amount, estimated);
  }
}
