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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RoutePlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.TradeLine;
import de.greluc.krt.profit.basetool.backend.travel.api.Detour;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A route with the way of each of its legs (REQ-TRADE-030, REQ-TRADE-187).
 *
 * @param plan the stops, their cargo and their times
 * @param legs the leg to each stop after the first, the one its flight time was computed on
 */
public record ComputedRoute(@NotNull RoutePlan plan, @NotNull @Unmodifiable List<TravelLeg> legs) {

  /** Copies the legs. */
  public ComputedRoute {
    legs = List.copyOf(legs);
  }

  /**
   * Adds the legs to a route.
   *
   * @param plan the route
   * @param legs the legs its flight times were computed on
   * @return the route with its legs
   */
  @NotNull
  public static ComputedRoute of(@NotNull RoutePlan plan, @NotNull TravelLegTimes legs) {
    return new ComputedRoute(
        plan,
        IntStream.range(1, plan.stops().size())
            .mapToObj(stop ->
                legs.leg(
                    plan.stops().get(stop - 1).terminalId(), plan.stops().get(stop).terminalId()))
            .toList());
  }

  /**
   * Lists the offers the route trades on.
   *
   * @return the offers, one per trade
   */
  @NotNull
  public Stream<RouteOffer> offers() {
    return plan.stops().stream().flatMap(stop -> stop.trades().stream()).map(TradeLine::offer);
  }

  /**
   * Lists the detours the route takes because something is closed.
   *
   * @return the detours in flying order
   */
  @NotNull
  @Unmodifiable
  public List<Detour> detours() {
    return known().map(TravelLeg.Known::detour).filter(Objects::nonNull).toList();
  }

  /**
   * Adds up how much longer the detours take.
   *
   * @return the seconds, zero for a detour without a known time
   */
  public double detourSeconds() {
    return detours().stream()
        .map(Detour::extraSeconds)
        .filter(Objects::nonNull)
        .mapToDouble(Double::doubleValue)
        .sum();
  }

  /**
   * Whether the time of a leg or a stop is an estimate for one of the reasons of REQ-TRADE-016. The
   * ships have reasons of their own.
   *
   * @return {@code false} when every value behind these times is known
   */
  public boolean isEstimated() {
    return known().anyMatch(leg -> !leg.estimates().isEmpty())
        || plan.stops().stream()
            .flatMap(stop -> stop.ships().stream())
            .anyMatch(ship -> !ship.estimates().isEmpty());
  }

  @NotNull
  private Stream<TravelLeg.Known> known() {
    return legs.stream().filter(TravelLeg.Known.class::isInstance).map(TravelLeg.Known.class::cast);
  }
}
