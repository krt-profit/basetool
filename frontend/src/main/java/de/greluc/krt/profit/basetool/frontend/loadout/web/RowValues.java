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

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFactDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFlightDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutQuantumDriveDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShieldDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Picks the two key values a row of the slot table shows for its part (REQ-LOADOUT-028). */
@Component
@RequiredArgsConstructor
class RowValues {

  private static final String LABEL = "loadout.value.";
  private static final String SHIELD_REGENERATION = "SHIELD_MAX_REGEN";
  private static final String METER_PER_SECOND = "METER_PER_SECOND";
  private static final String SECOND = "SECOND";

  private final Quantities quantities;

  /**
   * Lists the key values by slot path.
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

  private @NotNull List<RowValue> weapon(@NotNull LoadoutWeaponDto weapon, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    if (weapon.alpha() != null) {
      add(shown, "alpha", quantities.plain(weapon.alpha().total(), locale), false);
    }
    if (weapon.nominalDps() != null) {
      add(
          shown,
          "dps",
          quantities.plain(weapon.nominalDps().total(), locale),
          !weapon.fireRateAssumptions().isEmpty());
    } else if (weapon.beam() != null && weapon.beam().damagePerSecond() != null) {
      add(shown, "beamDps", quantities.plain(weapon.beam().damagePerSecond(), locale), false);
    }
    return shown;
  }

  private @NotNull List<RowValue> shield(@NotNull LoadoutShieldDto shield, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    if (shield.capacity() != null) {
      add(shown, "shieldCapacity", quantities.plain(shield.capacity(), locale), false);
    }
    for (LoadoutFactDto fact : shield.facts()) {
      if (SHIELD_REGENERATION.equals(fact.fact())) {
        add(
            shown,
            "shieldRegeneration",
            quantities.of(fact.value(), fact.unit(), locale),
            fact.assumption() != null);
      }
    }
    return shown;
  }

  private @NotNull List<RowValue> quantumDrive(
      @NotNull LoadoutQuantumDriveDto drive, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    if (drive.speed() != null) {
      add(shown, "quantumSpeed", quantities.quantumSpeed(drive.speed(), locale), false);
    }
    if (drive.spoolUpTime() != null) {
      add(shown, "spoolUpTime", quantities.of(drive.spoolUpTime(), SECOND, locale), false);
    }
    return shown;
  }

  private @NotNull List<RowValue> flight(@NotNull LoadoutFlightDto flight, @NotNull Locale locale) {
    List<RowValue> shown = new ArrayList<>();
    if (flight.scmSpeed() != null) {
      add(shown, "scmSpeed", quantities.of(flight.scmSpeed(), METER_PER_SECOND, locale), false);
    }
    if (flight.navSpeed() != null) {
      add(shown, "navSpeed", quantities.of(flight.navSpeed(), METER_PER_SECOND, locale), false);
    }
    return shown;
  }

  private static void add(
      @NotNull List<RowValue> shown,
      @NotNull String label,
      @NotNull String text,
      boolean estimated) {
    shown.add(new RowValue(LABEL + label, text, estimated));
  }
}
