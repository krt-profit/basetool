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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import java.util.List;
import java.util.function.UnaryOperator;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

/** Walks the stops of a route and of what a job found. */
@UtilityClass
public class AnswerStops {

  /**
   * Changes the stops of a route.
   *
   * @param route the route
   * @param change what to make of a stop
   * @return the route
   */
  @NotNull
  public static TradeRoute route(
      @NotNull TradeRoute route, @NotNull UnaryOperator<TradeRouteStop> change) {
    return route.withStops(route.stops().stream().map(change).toList());
  }

  /**
   * Changes the stops of a job's routes and candidates.
   *
   * @param job the job
   * @param change what to make of a stop
   * @return the job
   */
  @NotNull
  public static RouteJob job(@NotNull RouteJob job, @NotNull UnaryOperator<TradeRouteStop> change) {
    TradeRouteResult found = job.result();
    if (found == null) {
      return job;
    }
    TradeRouteCandidates offered = found.candidates();
    return job.withResult(
        found
            .withRoutes(found.routes().stream().map(route -> route(route, change)).toList())
            .withCandidates(offered == null ? null : candidates(offered, change)));
  }

  @NotNull
  private static TradeRouteCandidates candidates(
      @NotNull TradeRouteCandidates offered, @NotNull UnaryOperator<TradeRouteStop> change) {
    List<TradeRouteCandidate> onward = offered.withOnwardFlight();
    return new TradeRouteCandidates(
        offered.now(),
        candidates(offered.upToHere(), change),
        onward == null ? null : candidates(onward, change),
        candidates(offered.forced(), change));
  }

  @NotNull
  private static List<TradeRouteCandidate> candidates(
      @NotNull List<TradeRouteCandidate> offered, @NotNull UnaryOperator<TradeRouteStop> change) {
    return offered.stream()
        .map(candidate -> candidate.withStop(change.apply(candidate.stop())))
        .toList();
  }
}
