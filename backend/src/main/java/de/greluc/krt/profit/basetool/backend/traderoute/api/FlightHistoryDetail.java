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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An ended flight with what was traded (REQ-TRADE-150).
 *
 * @param line the entry of the list
 * @param request the request of the route
 * @param ships what the route counted with for each ship
 * @param route the final route, without any stop, leg or route time
 * @param dataVersion the data the last plan was made on
 * @param trades the loading jobs in flying order
 */
public record FlightHistoryDetail(
    @NotNull FlightHistoryLine line,
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    @With @NotNull TradeRoute route,
    @NotNull String dataVersion,
    @NotNull @Unmodifiable List<Trade> trades) {

  /** Copies the lists. */
  public FlightHistoryDetail {
    ships = List.copyOf(ships);
    trades = List.copyOf(trades);
  }

  /**
   * One loading job of the ended flight. Prices are aUEC per SCU.
   *
   * @param stop the position of the stop, counted from zero
   * @param ship the number of the ship, counted from zero
   * @param commodityId the commodity
   * @param commodityName its name, or {@code null} when the catalogue no longer has it
   * @param side whether it was bought or sold
   * @param plannedScu the planned quantity
   * @param plannedPrice the planned price
   * @param actualScu what was traded, or {@code null} for a job nobody ticked
   * @param actualPrice the actual price, or {@code null} for a job nobody ticked
   */
  public record Trade(
      int stop,
      int ship,
      @NotNull UUID commodityId,
      @Nullable String commodityName,
      @NotNull TradeSide side,
      int plannedScu,
      @NotNull BigDecimal plannedPrice,
      @Nullable Integer actualScu,
      @Nullable BigDecimal actualPrice) {}
}
