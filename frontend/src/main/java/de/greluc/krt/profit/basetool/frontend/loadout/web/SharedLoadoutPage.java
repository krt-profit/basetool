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

import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutShareBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.BasisChoice;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.TakeOverShipDto;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/** Fills the model the page of a shared loadout renders from (REQ-LOADOUT-038). */
@Component
@RequiredArgsConstructor
@Slf4j
class SharedLoadoutPage {

  /** Why a shared loadout cannot be taken over; the name ends a message key. */
  enum Obstacle {
    /** Something the owner set no longer holds. */
    STALE,
    /** The member has no ship of the type. */
    NO_SHIP,
    /** Every ship of the type holds as many loadouts as it may. */
    FULL
  }

  private final LoadoutShareBackendClient shares;
  private final LoadoutReadings readings;
  private final LoadoutComparisons comparisons;

  /**
   * Fills the model.
   *
   * @param model receives {@code shared}, {@code shareTopic}, {@code takeOverShips} and {@code
   *     takeOverObstacle}, both {@code null} when the ships could not be read, {@code comparison},
   *     {@code null} without values, and what {@link LoadoutReadings} fills
   * @param shared the shared loadout
   * @param choice what the values are compared with, or {@code null} for no comparison
   * @param locale the page's language
   */
  void fill(
      @NotNull Model model,
      @NotNull SharedLoadoutDto shared,
      @Nullable BasisChoice choice,
      @NotNull Locale locale) {
    List<TakeOverShipDto> ships =
        shared.dormant()
            ? null
            : SectionFallback.load(
                log, "take-over-ships", () -> shares.takeOverShips(shared.shipTypeId()), null);
    model.addAttribute("shared", shared);
    model.addAttribute(
        "shareTopic", LiveSyncTopicClass.LOADOUT_SHARE.topic(shared.shareId().toString()));
    model.addAttribute("takeOverShips", ships);
    model.addAttribute("takeOverObstacle", ships == null ? null : obstacle(shared, ships));
    SharedCalculationDto calculation = shared.calculation();
    LoadoutValuesDto basis =
        calculation == null || choice == null ? null : basis(shared, calculation, choice);
    model.addAttribute(
        "comparison",
        calculation == null
            ? null
            : comparisons.sharePanel(shared.shipTypeId(), choice, basis, locale));
    readings.fill(model, shared, basis, locale);
  }

  private static @Nullable LoadoutValuesDto basis(
      @NotNull SharedLoadoutDto shared,
      @NotNull SharedCalculationDto calculation,
      @NotNull BasisChoice choice) {
    return switch (choice.basis()) {
      case DEFAULT -> calculation.standard();
      case LOADOUT -> shared.basis();
      case WITHOUT_QUALITY -> null;
    };
  }

  private static @Nullable Obstacle obstacle(
      @NotNull SharedLoadoutDto shared, @NotNull List<TakeOverShipDto> ships) {
    if (ships.isEmpty()) {
      return Obstacle.NO_SHIP;
    }
    if (shared.stale()) {
      return Obstacle.STALE;
    }
    return ships.stream().allMatch(TakeOverShipDto::atLimit) ? Obstacle.FULL : null;
  }
}
