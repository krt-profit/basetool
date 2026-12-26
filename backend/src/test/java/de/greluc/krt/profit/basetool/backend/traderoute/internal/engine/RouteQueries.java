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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** Builds queries for the engine's tests. */
final class RouteQueries {

  private RouteQueries() {}

  static RouteQuery with(RoutePlaceFilters places) {
    return with(places, null, null, Set.of(), Set.of());
  }

  static RouteQuery with(
      RoutePlaceFilters places,
      @Nullable UUID start,
      @Nullable UUID end,
      Set<UUID> forced,
      Set<UUID> excluded) {
    RouteShip ship = new RouteShip(UUID.randomUUID(), null, 100, 0, null, null, true);
    return new RouteQuery(
        List.of(ship),
        3,
        false,
        start,
        end,
        RouteObjective.PROFIT_PER_HOUR,
        null,
        null,
        places,
        forced,
        excluded,
        RouteCommodityFilters.DEFAULT,
        RouteOfferFilters.DEFAULT);
  }
}
