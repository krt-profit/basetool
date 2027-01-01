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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteSearch;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.SearchEffort;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.SearchResult;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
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
    return run(request, List.of(), 1 + properties.search().alternatives(), improved, stopped);
  }

  /**
   * Searches a route that is better than a given one (REQ-TRADE-058).
   *
   * @param request the request with its pinned stops
   * @param stops the given route's terminals in flying order
   * @param improved takes the best route so far while the search goes on
   * @param stopped asked again and again; once it says yes, the best found so far is the result
   * @return the best route, the given stops when nothing beats them, or none when the request
   *     allows neither them nor others
   */
  @NotNull
  public RouteComputationResult optimise(
      @NotNull ResolvedRequest request,
      @NotNull List<UUID> stops,
      @NotNull Consumer<ComputedRoute> improved,
      @NotNull BooleanSupplier stopped) {
    return run(request, stops, 1, improved, stopped);
  }

  @NotNull
  private static RouteComputationResult run(
      @NotNull ResolvedRequest request,
      @NotNull List<UUID> given,
      int answers,
      @NotNull Consumer<ComputedRoute> improved,
      @NotNull BooleanSupplier stopped) {
    TravelLegTimes legs = TravelLegTimes.of(request);
    SearchResult result =
        new RouteSearch(
                request.query(),
                request.snapshot(),
                legs,
                SearchEffort.THOROUGH.withAnswers(answers),
                stopped)
            .startingFrom(given)
            .run(plan -> improved.accept(ComputedRoute.of(plan, legs)));
    SearchResult selected = DemandComparison.include(result, request, legs, answers, stopped);
    return new RouteComputationResult(
        selected.routes().stream().map(plan -> ComputedRoute.of(plan, legs)).toList(),
        selected.complete());
  }
}
