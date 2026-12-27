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

import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RatingAdmission;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Shows a stored route with the ratings a computed one has on the same data (REQ-TRADE-131). */
public final class RatedRoutes {

  private RatedRoutes() {}

  /**
   * Replaces the ratings a route was stored with, and what its stops broke by them.
   *
   * @param content the stored route with its request, which stays as it is
   * @param terminals today's terminals by id; a stop at any other has no danger rating
   * @param ratings today's ratings
   * @return the route with today's danger, bugs and availability
   */
  @NotNull
  public static TradeRoute of(
      @NotNull RouteContent content,
      @NotNull Map<UUID, RouteTerminal> terminals,
      @NotNull RouteRatings ratings) {
    TradeRoute route = content.getRoute();
    RatingAdmission thresholds = new RatingAdmission(content.getRequest().offers());
    return route.withStops(
        route.stops().stream()
            .map(stop -> rated(stop, terminals.get(stop.terminalId()), ratings))
            .map(stop -> judged(stop, thresholds))
            .toList());
  }

  @NotNull
  private static TradeRouteStop rated(
      @NotNull TradeRouteStop stop,
      @Nullable RouteTerminal terminal,
      @NotNull RouteRatings ratings) {
    return stop.withDanger(terminal == null ? null : ratings.dangerAt(terminal))
        .withBugs(ratings.bugsOf(stop.terminalId()))
        .withTrades(
            stop.trades().stream().map(trade -> rated(trade, stop.terminalId(), ratings)).toList());
  }

  @NotNull
  private static TradeRouteTrade rated(
      @NotNull TradeRouteTrade trade, @NotNull UUID terminalId, @NotNull RouteRatings ratings) {
    return trade.withAvailability(
        ratings.availabilityOf(terminalId, trade.commodityId(), trade.side()));
  }

  @NotNull
  private static TradeRouteStop judged(
      @NotNull TradeRouteStop stop, @NotNull RatingAdmission thresholds) {
    Set<StopViolation> violations = thresholds.brokenBy(stop.danger(), stop.bugs());
    stop.violations().stream()
        .filter(violation -> !RatingAdmission.VIOLATIONS.contains(violation))
        .forEach(violations::add);
    return stop.withViolations(violations);
  }
}
