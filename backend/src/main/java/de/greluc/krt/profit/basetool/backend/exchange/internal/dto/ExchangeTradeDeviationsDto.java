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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShipDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStopDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTradeDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What became of an opened route since its snapshot (REQ-TXCH-014).
 *
 * @param computable whether its stops still make a route; if not, the shown route is the snapshot
 * @param profit the profit in aUEC
 * @param seconds the duration in whole seconds
 * @param profitPerHour the profit per hour in aUEC
 * @param stops the stops with a deviation
 * @param ships the ships with a deviation
 * @param changedLegs the indexes of the legs whose way around closed connections changed
 */
public record ExchangeTradeDeviationsDto(
    boolean computable,
    @NotNull ExchangeTradeDifferenceDto profit,
    @NotNull ExchangeTradeDifferenceDto seconds,
    @NotNull ExchangeTradeDifferenceDto profitPerHour,
    @NotNull List<ExchangeTradeStopDeviationDto> stops,
    @NotNull List<ExchangeTradeShipDeviationDto> ships,
    @NotNull List<Integer> changedLegs) {

  /**
   * A figure of the snapshot and of today.
   *
   * @param before the snapshot's, or {@code null} when unknown
   * @param now today's, or {@code null} when there is none
   * @param percent the change in percent with one decimal, or {@code null} without two figures
   */
  public record ExchangeTradeDifferenceDto(
      @Nullable Long before, @Nullable Long now, @Nullable BigDecimal percent) {}

  /**
   * What became of a stop.
   *
   * @param stop its index
   * @param obstacle why it cannot be flown, or {@code null}
   * @param trades its trades with a deviation
   */
  public record ExchangeTradeStopDeviationDto(
      int stop,
      @Nullable TradeRouteStopDeviation.Obstacle obstacle,
      @NotNull List<ExchangeTradeTradeDeviationDto> trades) {}

  /**
   * What became of a planned trade.
   *
   * @param commodity the commodity
   * @param side purchase or sale
   * @param kinds what is wrong with it
   * @param plannedScu the planned amount
   * @param offeredScu what the terminal takes or has now, or {@code null} when unknown
   * @param price the expected price of one SCU
   * @param lastPrice the last reported price of one SCU
   * @param priceHighlighted whether one of the prices moved far enough for the web to highlight it
   */
  public record ExchangeTradeTradeDeviationDto(
      @NotNull ExchangeTradeNamedDto commodity,
      @NotNull TradeSide side,
      @NotNull List<TradeRouteTradeDeviation.Kind> kinds,
      int plannedScu,
      @Nullable Integer offeredScu,
      @NotNull ExchangeTradeDifferenceDto price,
      @NotNull ExchangeTradeDifferenceDto lastPrice,
      boolean priceHighlighted) {}

  /**
   * What became of a ship.
   *
   * @param ship its index
   * @param kinds what is wrong with it
   * @param plannedScuBefore the hold it was planned with
   * @param plannedScuNow the hold it plans with now, or {@code null} when it cannot fly
   * @param quantumDriveBtBefore its drive then, or {@code null} when unknown
   * @param quantumDriveBtNow its drive now, or {@code null} when unknown
   */
  public record ExchangeTradeShipDeviationDto(
      int ship,
      @NotNull List<TradeRouteShipDeviation.Kind> kinds,
      int plannedScuBefore,
      @Nullable Integer plannedScuNow,
      @Nullable UUID quantumDriveBtBefore,
      @Nullable UUID quantumDriveBtNow) {}
}
