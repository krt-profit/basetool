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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One route an ended job found.
 *
 * @param kind what the job computed
 * @param computable whether the route is one of today's data, not a stored one nothing can compute
 * @param request the request it answers
 * @param ships what it counts with for each ship
 * @param route the route
 * @param dataVersion the data it was computed on
 * @param holdings what counts in it and in what it was compared with
 */
public record JobRoute(
    @NotNull RouteJobKind kind,
    boolean computable,
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    @NotNull TradeRoute route,
    @NotNull String dataVersion,
    @NotNull MemberHoldings holdings) {

  /** Copies the ships. */
  public JobRoute {
    ships = List.copyOf(ships);
  }
}
