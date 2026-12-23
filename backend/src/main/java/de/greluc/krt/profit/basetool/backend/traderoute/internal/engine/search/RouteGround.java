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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingTimes;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * What the engine works out once for a request on some data. It keeps working memory and serves one
 * thread.
 *
 * @param market the terminals
 * @param clock the times
 * @param goal what counts
 * @param rules which stops a route must have
 * @param evaluator rates stop orders
 * @param plans describes routes in full
 */
record RouteGround(
    @NotNull RouteMarket market,
    @NotNull RouteClock clock,
    @NotNull RouteGoal goal,
    @NotNull StopRules rules,
    @NotNull RouteEvaluator evaluator,
    @NotNull RoutePlans plans) {

  /**
   * Prepares a request.
   *
   * @param query the request
   * @param snapshot the data
   * @param legTimes the flight times of the request's ships
   * @return the ground of every computation on it
   */
  @NotNull
  static RouteGround of(
      @NotNull RouteQuery query, @NotNull RouteSnapshot snapshot, @NotNull LegTimes legTimes) {
    RouteGoal goal = RouteGoal.of(query);
    RouteMarket market = RouteMarket.of(query, snapshot);
    StopRules rules = new StopRules(query, market);
    RouteClock clock =
        new RouteClock(
            query,
            market,
            new LoadingTimes(snapshot.loading(), query.places().loadingModes()),
            legTimes);
    return new RouteGround(
        market,
        clock,
        goal,
        rules,
        new RouteEvaluator(query, market, clock, goal, Set.copyOf(rules.required())),
        new RoutePlans(market, clock));
  }
}
