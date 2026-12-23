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

import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxRate;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingRules;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;

/** Builds queries for the engine's tests. */
public final class RouteQueries {

  /** Ten seconds per automatic job and nothing per box. */
  public static final LoadingRules LOADING =
      new LoadingRules(
          new BoxRate(10, Map.of(1, 0.0)),
          new BoxRate(10, Map.of(1, 0.0)),
          new BoxRate(0, Map.of(1, 0.0)),
          false,
          20,
          300);

  /** Five minutes per stop and one more per further ship, whatever the place. */
  public static final StopOverheads OVERHEADS = new StopOverheads(everywhere(5), everywhere(1));

  private RouteQueries() {}

  /** Asks for a route without any filter. */
  public static RouteQuery with(RouteObjective objective) {
    RouteQuery query = with(RoutePlaceFilters.DEFAULT);
    return new RouteQuery(
        query.ships(),
        query.maxStops(),
        query.roundTrip(),
        null,
        null,
        objective,
        null,
        null,
        query.places(),
        Set.of(),
        Set.of(),
        Map.of(),
        query.commodities(),
        query.offers(),
        query.overheads(),
        query.plannedRuns());
  }

  public static RouteQuery with(RoutePlaceFilters places) {
    return with(places, null, null, Set.of(), Set.of());
  }

  static RouteQuery with(
      RoutePlaceFilters places,
      @Nullable UUID start,
      @Nullable UUID end,
      Set<UUID> forced,
      Set<UUID> excluded) {
    RouteShip ship = new RouteShip(UUID.randomUUID(), 100, null, true, List.of());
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
        Map.of(),
        RouteCommodityFilters.DEFAULT,
        RouteOfferFilters.DEFAULT,
        OVERHEADS,
        1);
  }

  private static Map<LocationKind, Integer> everywhere(int minutes) {
    return Arrays.stream(LocationKind.values())
        .collect(Collectors.toMap(Function.identity(), _ -> minutes));
  }
}
