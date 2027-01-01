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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the loading modes and box sizes of a ship at a terminal (REQ-TRADE-015).
 *
 * @param rules the values to compute with
 * @param allowed the loading modes the request allows
 */
public record LoadingTimes(@NotNull LoadingRules rules, @NotNull Set<LoadingMode> allowed) {

  /** The box sizes of the game in SCU. */
  private static final List<Integer> GAME_SIZES = List.of(1, 2, 4, 8, 16, 24, 32);

  /**
   * Prepares the jobs of a ship at a terminal. A terminal that offers no allowed mode is a stop
   * only because the member named it; it then uses the modes it has.
   *
   * @param terminal the terminal, which offers at least one mode
   * @param ship the ship
   * @return its loading and unloading there
   */
  @NotNull
  public ShipLoading at(@NotNull RouteTerminal terminal, @NotNull RouteShip ship) {
    Set<LoadingMode> modes = EnumSet.copyOf(terminal.loadingModes());
    modes.retainAll(allowed);
    return new ShipLoading(
        rules,
        modes.isEmpty() ? terminal.loadingModes() : modes,
        sizesFor(terminal, ship),
        ship.containerSizes().isEmpty());
  }

  /**
   * Describes the boxes the timing model assumes for one commodity.
   *
   * @param terminal the terminal
   * @param ship the ship
   * @param scu the amount moved
   * @return the assumed mix of boxes
   */
  @NotNull
  public static BoxMix assumedBoxes(
      @NotNull RouteTerminal terminal, @NotNull RouteShip ship, int scu) {
    BoxSizes sizes = sizesFor(terminal, ship);
    int[] counts = new int[sizes.count()];
    sizes.pack(scu, counts);
    return sizes.mix(counts);
  }

  /**
   * Finds the sizes both sides take. Without a list of the ship the game's sizes up to the
   * terminal's largest count, without a size of the terminal the ship's list alone.
   */
  @NotNull
  private static BoxSizes sizesFor(@NotNull RouteTerminal terminal, @NotNull RouteShip ship) {
    List<Integer> sizes = ship.containerSizes().isEmpty() ? GAME_SIZES : ship.containerSizes();
    Integer largest = terminal.maxContainerScu();
    return new BoxSizes(sizes.stream().filter(size -> largest == null || size <= largest).toList());
  }
}
