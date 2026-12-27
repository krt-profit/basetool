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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The routes of a mission in their order (REQ-TRADE-112).
 *
 * @param routesVersion the counter of the order; adding, removing and reordering echo it
 * @param limit how many routes a mission holds
 * @param manageable whether the caller may change the routes
 * @param frozen whether the mission is over: the routes show only what was planned, none is
 *     computed or added, and no flight starts (REQ-TRADE-197)
 * @param units the units of the mission, for the choice of a fleet
 * @param routes the routes
 * @param chains what each unit in a fleet flies in turn
 */
public record MissionRoutesResponse(
    long routesVersion,
    int limit,
    boolean manageable,
    boolean frozen,
    @NotNull @Unmodifiable List<MissionFleetUnit> units,
    @NotNull @Unmodifiable List<MissionRouteSummary> routes,
    @NotNull @Unmodifiable List<RouteChain> chains) {

  /** Copies the lists. */
  public MissionRoutesResponse {
    units = List.copyOf(units);
    routes = List.copyOf(routes);
    chains = List.copyOf(chains);
  }
}
