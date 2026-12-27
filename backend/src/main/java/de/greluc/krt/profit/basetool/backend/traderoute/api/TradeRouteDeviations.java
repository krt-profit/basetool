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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What became of a stored route on today's data (REQ-TRADE-085). New cargo lines are part of the
 * route's {@link TradeRouteChange}, passed-over avoidances of the {@link RouteJob}.
 *
 * @param computable whether the stored stops still make a route; if not, the shown route is the
 *     stored one
 * @param profit the profit in aUEC
 * @param seconds the duration in seconds
 * @param profitPerHour the profit per hour in aUEC
 * @param stops the stops with a deviation, in flying order
 * @param ships the ships with a deviation, in the order of the request
 * @param changedDetours the positions of the legs whose detour is another one than before
 */
public record TradeRouteDeviations(
    boolean computable,
    @NotNull TradeRouteDifference profit,
    @NotNull TradeRouteDifference seconds,
    @NotNull TradeRouteDifference profitPerHour,
    @NotNull @Unmodifiable List<TradeRouteStopDeviation> stops,
    @NotNull @Unmodifiable List<TradeRouteShipDeviation> ships,
    @NotNull @Unmodifiable List<Integer> changedDetours) {

  /** Copies the lists. */
  public TradeRouteDeviations {
    stops = List.copyOf(stops);
    ships = List.copyOf(ships);
    changedDetours = List.copyOf(changedDetours);
  }
}
