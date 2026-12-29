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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeChangeLineDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeFiguresDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeStopDto;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The terminals for one more stop, the best first under each key (REQ-TXCH-016).
 *
 * @param now the figures without the stop, or {@code null} for a single stop
 * @param upToHere the ranking by the route with the stop
 * @param withOnwardFlight the ranking that adds the best flight after it, or {@code null} where
 *     none applies
 * @param forced the forced terminals the route does not visit yet
 */
public record ExchangeTradeCandidatesDto(
    @Nullable ExchangeTradeFiguresDto now,
    @NotNull List<ExchangeTradeCandidateDto> upToHere,
    @Nullable List<ExchangeTradeCandidateDto> withOnwardFlight,
    @NotNull List<ExchangeTradeCandidateDto> forced) {

  /**
   * A terminal the stop can be added at.
   *
   * @param stop the terminal and what the route would do there
   * @param rank its rank counted from one, or {@code null} below the ones shown
   * @param figures the figures of the route with the stop
   * @param overTimeLimit whether that route breaks the time limit
   * @param reachesMinimumProfit whether that route reaches the minimum profit
   * @param onward the best flight after it, or {@code null} without one
   * @param movedSales the sales that move to it from an earlier stop
   * @param addedPurchases what earlier stops load in addition for it
   * @param changedLines how many purchases with their sales change before it
   */
  public record ExchangeTradeCandidateDto(
      @NotNull ExchangeTradeStopDto stop,
      @Nullable Integer rank,
      @NotNull ExchangeTradeFiguresDto figures,
      boolean overTimeLimit,
      boolean reachesMinimumProfit,
      @Nullable ExchangeTradeOnwardDto onward,
      @NotNull List<ExchangeTradeChangeLineDto> movedSales,
      @NotNull List<ExchangeTradeChangeLineDto> addedPurchases,
      int changedLines) {}

  /**
   * An estimate of the best flight after the stop.
   *
   * @param terminal where it leads
   * @param cargo what it carries
   * @param profit its profit in aUEC
   * @param cautiousProfit its profit with the safety margin in aUEC
   * @param seconds how long it takes, or {@code null} when unknown
   * @param estimated always {@code true}: one flight with the hold and the money at hand then
   */
  public record ExchangeTradeOnwardDto(
      @NotNull ExchangeTradeNamedDto terminal,
      @NotNull List<ExchangeTradeOnwardCargoDto> cargo,
      long profit,
      long cautiousProfit,
      @Nullable Long seconds,
      boolean estimated) {}

  /**
   * A commodity of the flight.
   *
   * @param commodity the commodity
   * @param scu how much
   */
  public record ExchangeTradeOnwardCargoDto(@NotNull ExchangeTradeNamedDto commodity, int scu) {}
}
