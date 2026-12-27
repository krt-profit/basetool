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
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Walks the aggregates in an answer and cuts each one to what may be shown. */
@UtilityClass
public class RatedAnswers {

  /**
   * Cuts one aggregate.
   *
   * @param rating the aggregate, or {@code null} without one
   * @param cut what to leave of an aggregate
   * @return what may be shown of it, or {@code null}
   */
  @Nullable
  public static RatingAggregate rating(@Nullable RatingAggregate rating, @NotNull RatingCut cut) {
    return rating == null ? null : cut.of(rating);
  }

  /**
   * Cuts the aggregates of a list and drops the ones of which nothing may be shown.
   *
   * @param ratings the aggregates
   * @param cut what to leave of an aggregate
   * @return what may be shown, in the same order
   */
  @NotNull
  @Unmodifiable
  public static List<RatingAggregate> list(
      @NotNull List<RatingAggregate> ratings, @NotNull RatingCut cut) {
    return ratings.stream().map(cut::of).filter(Objects::nonNull).toList();
  }

  /**
   * Cuts the aggregates of a route's stops and trades.
   *
   * @param route the route
   * @param cut what to leave of an aggregate
   * @return the route
   */
  @NotNull
  public static TradeRoute route(@NotNull TradeRoute route, @NotNull RatingCut cut) {
    return route.withStops(route.stops().stream().map(stop -> stop(stop, cut)).toList());
  }

  /**
   * Cuts the aggregates of what a job found.
   *
   * @param job the job
   * @param cut what to leave of an aggregate
   * @return the job
   */
  @NotNull
  public static RouteJob job(@NotNull RouteJob job, @NotNull RatingCut cut) {
    TradeRouteResult found = job.result();
    if (found == null) {
      return job;
    }
    TradeRouteCandidates offered = found.candidates();
    return job.withResult(
        found
            .withRoutes(found.routes().stream().map(route -> route(route, cut)).toList())
            .withCandidates(offered == null ? null : candidates(offered, cut)));
  }

  @NotNull
  private static TradeRouteCandidates candidates(
      @NotNull TradeRouteCandidates offered, @NotNull RatingCut cut) {
    List<TradeRouteCandidate> onward = offered.withOnwardFlight();
    return new TradeRouteCandidates(
        offered.now(),
        candidates(offered.upToHere(), cut),
        onward == null ? null : candidates(onward, cut),
        candidates(offered.forced(), cut));
  }

  @NotNull
  private static List<TradeRouteCandidate> candidates(
      @NotNull List<TradeRouteCandidate> offered, @NotNull RatingCut cut) {
    return offered.stream()
        .map(candidate -> candidate.withStop(stop(candidate.stop(), cut)))
        .toList();
  }

  /** A hidden aggregate takes the violation along that its value caused. */
  @NotNull
  private static TradeRouteStop stop(@NotNull TradeRouteStop stop, @NotNull RatingCut cut) {
    RatingAggregate danger = rating(stop.danger(), cut);
    RatingAggregate bugs = rating(stop.bugs(), cut);
    return stop.withDanger(danger)
        .withBugs(bugs)
        .withViolations(
            stop.violations().stream()
                .filter(violation -> violation != StopViolation.DANGER || danger != null)
                .filter(violation -> violation != StopViolation.BUGS || bugs != null)
                .collect(Collectors.toSet()))
        .withTrades(stop.trades().stream().map(trade -> trade(trade, cut)).toList());
  }

  @NotNull
  private static TradeRouteTrade trade(@NotNull TradeRouteTrade trade, @NotNull RatingCut cut) {
    return trade.withAvailability(rating(trade.availability(), cut));
  }
}
