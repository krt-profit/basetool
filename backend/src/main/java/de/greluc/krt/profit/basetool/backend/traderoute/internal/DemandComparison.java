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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.PlannedStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RoutePlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteSearch;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.SearchEffort;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.SearchResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/** Seeks a comparison that needs no sale of unknown demand (REQ-TRADE-037). */
final class DemandComparison {

  // One of the distinct terminal sets can already belong to the primary route.
  private static final int COMPARISON_SETS = 2;

  private DemandComparison() {}

  @NotNull
  static SearchResult include(
      @NotNull SearchResult ordinary,
      @NotNull ResolvedRequest request,
      @NotNull TravelLegTimes legs,
      int capacity,
      @NotNull BooleanSupplier stopped) {
    List<RoutePlan> routes = ordinary.routes();
    if (capacity < COMPARISON_SETS
        || !ordinary.complete()
        || routes.isEmpty()
        || !routes.stream().allMatch(DemandComparison::reliesOnUnknownDemand)) {
      return ordinary;
    }
    RouteSnapshot snapshot = request.snapshot();
    List<RouteOffer> known =
        snapshot.offers().stream().filter(offer -> offer.scu() != null).toList();
    if (known.stream().noneMatch(offer -> offer.side() == TradeSide.SALE)) {
      return ordinary;
    }
    if (stopped.getAsBoolean()) {
      return new SearchResult(routes, false);
    }
    SearchResult comparisons =
        new RouteSearch(
                request.query(),
                snapshot.withOffers(known),
                legs,
                SearchEffort.THOROUGH.withAnswers(COMPARISON_SETS),
                stopped)
            .runComparison();
    Set<UUID> winner = terminals(routes.getFirst());
    List<RoutePlan> result = new ArrayList<>(routes);
    for (RoutePlan comparison : comparisons.routes()) {
      Set<UUID> places = terminals(comparison);
      if (!places.equals(winner)) {
        result.removeIf(route -> terminals(route).equals(places));
        if (result.size() == capacity) {
          result.removeLast();
        }
        result.add(comparison);
        break;
      }
    }
    return new SearchResult(result, comparisons.complete());
  }

  private static boolean reliesOnUnknownDemand(@NotNull RoutePlan route) {
    return route.stops().stream()
        .flatMap(stop -> stop.trades().stream())
        .anyMatch(line -> line.offer().side() == TradeSide.SALE && line.offer().scu() == null);
  }

  @NotNull
  private static Set<UUID> terminals(@NotNull RoutePlan route) {
    return route.stops().stream()
        .map(PlannedStop::terminalId)
        .collect(Collectors.toUnmodifiableSet());
  }
}
