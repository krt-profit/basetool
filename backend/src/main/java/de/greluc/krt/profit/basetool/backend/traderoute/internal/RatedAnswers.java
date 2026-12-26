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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Walks the aggregates in an answer and takes out the ones that may not be shown. */
@UtilityClass
public class RatedAnswers {

  /**
   * Shows or hides one aggregate.
   *
   * @param rating the aggregate, or {@code null} without one
   * @param shown whether an aggregate may be shown
   * @return the aggregate, or {@code null} when it may not
   */
  @Nullable
  public static RatingAggregate rating(
      @Nullable RatingAggregate rating, @NotNull Predicate<RatingAggregate> shown) {
    return rating != null && shown.test(rating) ? rating : null;
  }

  /**
   * Hides aggregates of a route's stops and trades.
   *
   * @param route the route
   * @param shown whether an aggregate may be shown
   * @return the route
   */
  @NotNull
  public static TradeRoute route(
      @NotNull TradeRoute route, @NotNull Predicate<RatingAggregate> shown) {
    return route.withStops(route.stops().stream().map(stop -> stop(stop, shown)).toList());
  }

  /**
   * Hides aggregates of what a job found.
   *
   * @param job the job
   * @param shown whether an aggregate may be shown
   * @return the job
   */
  @NotNull
  public static RouteJob job(@NotNull RouteJob job, @NotNull Predicate<RatingAggregate> shown) {
    TradeRouteResult found = job.result();
    if (found == null) {
      return job;
    }
    TradeRouteCandidates offered = found.candidates();
    return job.withResult(
        found
            .withRoutes(found.routes().stream().map(route -> route(route, shown)).toList())
            .withCandidates(offered == null ? null : candidates(offered, shown)));
  }

  @NotNull
  private static TradeRouteCandidates candidates(
      @NotNull TradeRouteCandidates offered, @NotNull Predicate<RatingAggregate> shown) {
    List<TradeRouteCandidate> onward = offered.withOnwardFlight();
    return new TradeRouteCandidates(
        offered.now(),
        candidates(offered.upToHere(), shown),
        onward == null ? null : candidates(onward, shown),
        candidates(offered.forced(), shown));
  }

  @NotNull
  private static List<TradeRouteCandidate> candidates(
      @NotNull List<TradeRouteCandidate> offered, @NotNull Predicate<RatingAggregate> shown) {
    return offered.stream()
        .map(candidate -> candidate.withStop(stop(candidate.stop(), shown)))
        .toList();
  }

  /** A hidden aggregate takes the violation along that its value caused. */
  @NotNull
  private static TradeRouteStop stop(
      @NotNull TradeRouteStop stop, @NotNull Predicate<RatingAggregate> shown) {
    RatingAggregate danger = rating(stop.danger(), shown);
    RatingAggregate bugs = rating(stop.bugs(), shown);
    return stop.withDanger(danger)
        .withBugs(bugs)
        .withViolations(
            stop.violations().stream()
                .filter(violation -> violation != StopViolation.DANGER || danger != null)
                .filter(violation -> violation != StopViolation.BUGS || bugs != null)
                .collect(Collectors.toSet()))
        .withTrades(stop.trades().stream().map(trade -> trade(trade, shown)).toList());
  }

  @NotNull
  private static TradeRouteTrade trade(
      @NotNull TradeRouteTrade trade, @NotNull Predicate<RatingAggregate> shown) {
    return trade.withAvailability(rating(trade.availability(), shown));
  }
}
