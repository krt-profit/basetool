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

import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A terminal a stop can be added at (REQ-TRADE-055).
 *
 * @param stop the terminal and what the route would do there
 * @param rank its place in the list whose key it is shown under, counted from one, or {@code null}
 *     when it ranks below the ones shown
 * @param figures the figures of the route with the stop
 * @param overTimeLimit whether that route breaks the time limit
 * @param reachesMinimumProfit whether that route reaches the minimum profit
 * @param onward the best hop after it, or {@code null} when none is worth it or none is asked for
 * @param movedSales the sales that move to it from an earlier stop
 * @param addedPurchases what earlier stops load in addition for it
 * @param changedLines how many purchases with their sales change before it
 * @param pricesExpired whether every price of the terminal is too old for a route (REQ-TRADE-004)
 */
public record TradeRouteCandidate(
    @With @NotNull TradeRouteStop stop,
    @With @Nullable Integer rank,
    @NotNull TradeRouteFigures figures,
    boolean overTimeLimit,
    boolean reachesMinimumProfit,
    @Nullable TradeRouteOnwardHop onward,
    @NotNull @Unmodifiable List<TradeRouteChangeLine> movedSales,
    @NotNull @Unmodifiable List<TradeRouteChangeLine> addedPurchases,
    int changedLines,
    boolean pricesExpired) {

  /** Copies the lists. */
  public TradeRouteCandidate {
    movedSales = List.copyOf(movedSales);
    addedPurchases = List.copyOf(addedPurchases);
  }
}
