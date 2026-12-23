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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChange;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A purchase and its sale, named by their terminals, so that they can be found on other stops.
 *
 * @param commodityId the commodity
 * @param buyTerminalId where it is bought
 * @param sellTerminalId where it is sold
 * @param scuPerShip how much each ship carries, in the order of the ships
 */
public record PlannedTrade(
    @NotNull UUID commodityId,
    @NotNull UUID buyTerminalId,
    @NotNull UUID sellTerminalId,
    @NotNull @Unmodifiable List<Integer> scuPerShip) {

  /** Copies the list. */
  public PlannedTrade {
    scuPerShip = List.copyOf(scuPerShip);
  }

  /**
   * Reads the cargo a route carries.
   *
   * @param route the route
   * @return its purchases with their sales, in flying order
   */
  @NotNull
  @Unmodifiable
  static List<PlannedTrade> of(@NotNull TradeRoute route) {
    return route.lots().stream()
        .map(lot ->
            new PlannedTrade(
                lot.commodityId(),
                route.stops().get(lot.buyStop()).terminalId(),
                route.stops().get(lot.sellStop()).terminalId(),
                lot.scuPerShip()))
        .toList();
  }

  /**
   * Reads the last full plan behind a route (REQ-TRADE-057).
   *
   * @param route the route
   * @return its own cargo, or that of the plan it was cut from
   */
  @NotNull
  @Unmodifiable
  static List<PlannedTrade> ofLastFullPlan(@NotNull TradeRoute route) {
    TradeRouteChange change = route.change();
    return change == null || !change.keptPlan()
        ? of(route)
        : change.lines().stream()
            .map(line ->
                new PlannedTrade(
                    line.commodityId(),
                    line.buyTerminalId(),
                    line.sellTerminalId(),
                    line.scuPerShipBefore()))
            .toList();
  }

  int scu() {
    return scuPerShip.stream().mapToInt(Integer::intValue).sum();
  }

  /** Whether another trade buys and sells the same at the same terminals. */
  boolean isLike(@NotNull PlannedTrade other) {
    return isBoughtLike(other) && sellTerminalId.equals(other.sellTerminalId);
  }

  /** Whether another trade buys the same at the same terminal. */
  boolean isBoughtLike(@NotNull PlannedTrade other) {
    return commodityId.equals(other.commodityId) && buyTerminalId.equals(other.buyTerminalId);
  }
}
