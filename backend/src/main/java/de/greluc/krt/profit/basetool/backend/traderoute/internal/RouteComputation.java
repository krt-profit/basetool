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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RoutePlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteSearch;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.SearchEffort;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.SearchResult;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Runs the engine for a resolved request on the data version the request was checked against. */
@Component
@RequiredArgsConstructor
public class RouteComputation {

  private final TradeRouteProperties properties;

  /**
   * Searches the best route and its alternatives (REQ-TRADE-037).
   *
   * @param request the request
   * @param improved takes the best route so far while the search goes on (REQ-TRADE-041)
   * @param stopped asked again and again; once it says yes, the best found so far is the result
   * @return the routes
   */
  @NotNull
  public RouteComputationResult search(
      @NotNull ResolvedRequest request,
      @NotNull Consumer<ComputedRoute> improved,
      @NotNull BooleanSupplier stopped) {
    TravelLegTimes legs = new TravelLegTimes(request.data().geometry(), request.travel());
    SearchResult result =
        new RouteSearch(
                request.query(),
                request.snapshot(),
                legs,
                SearchEffort.THOROUGH.withAnswers(1 + properties.search().alternatives()),
                stopped)
            .run(plan -> improved.accept(withLegs(plan, legs)));
    return new RouteComputationResult(
        request.data().version(),
        result.routes().stream().map(plan -> withLegs(plan, legs)).toList(),
        result.complete(),
        request.vanished());
  }

  @NotNull
  private static ComputedRoute withLegs(@NotNull RoutePlan plan, @NotNull TravelLegTimes legs) {
    return new ComputedRoute(
        plan,
        IntStream.range(1, plan.stops().size())
            .mapToObj(stop ->
                legs.leg(
                    plan.stops().get(stop - 1).terminalId(), plan.stops().get(stop).terminalId()))
            .toList());
  }
}
