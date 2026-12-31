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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoHold;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlanner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.PooledCargo;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;

/**
 * Estimates the best flight after a route: one hop to a terminal it does not visit, with the hold
 * of all ships together and the cash they have by then (REQ-TRADE-044). Serves one thread.
 */
final class OnwardFlights {

  private final RouteGround ground;
  private final CargoPlanner planner = new CargoPlanner();

  /** The most a hop earns with unlimited cash, by its two stops; negative while nobody asked. */
  private final long[] most;

  /**
   * Prepares the estimates.
   *
   * @param ground the request
   */
  OnwardFlights(@NotNull RouteGround ground) {
    this.ground = ground;
    int stops = ground.market().stops().size();
    this.most = new long[stops * stops];
    Arrays.fill(most, -1);
  }

  /**
   * Finds the hop that makes the most of a route.
   *
   * @param route the route, no round trip
   * @param exact whether to enforce the individual ships' commodity limits
   * @return the hop, or nothing when none earns anything or fits the time limit
   */
  @NotNull
  Optional<OnwardHop> bestFrom(@NotNull EvaluatedRoute route, boolean exact) {
    int from = route.order().at(route.order().size() - 1);
    List<CargoHold> ships =
        exact ? ground.evaluator().holdsAfter(route) : ground.evaluator().holds();
    CargoHold purse = ground.evaluator().purseAfter(route);
    RouteGoal goal = ground.goal();
    OnwardHop best = null;
    double bestRate = Double.NEGATIVE_INFINITY;
    for (int to = 0; to < ground.market().stops().size(); to++) {
      if (route.order().contains(to)) {
        continue;
      }
      StopOrder hop = new StopOrder(from, to);
      double travel = ground.clock().legSeconds(hop, 1) + ground.clock().overheadSeconds(hop, 1);
      long limit = mostOf(hop);
      if (limit == 0
          || travel == LegTimes.UNREACHABLE
          || goal.isExceededBy(route.seconds() + travel)
          || goal.rate(route.profit() + limit, route.seconds() + travel) <= bestRate) {
        continue;
      }
      EvaluatedRoute flown = fly(hop, purse, ships, travel, exact);
      double seconds = route.seconds() + flown.seconds();
      double rate = goal.rate(route.profit() + flown.profit(), seconds);
      if (flown.profit() > 0 && !goal.isExceededBy(seconds) && rate > bestRate) {
        best = describe(flown);
        bestRate = rate;
      }
    }
    return Optional.ofNullable(best);
  }

  private long mostOf(@NotNull StopOrder hop) {
    int index = hop.at(0) * ground.market().stops().size() + hop.at(1);
    if (most[index] < 0) {
      most[index] =
          planner.profitWithoutBudget(
              ground.evaluator().offersAlong(hop), ground.evaluator().pool().scu());
    }
    return most[index];
  }

  @NotNull
  private EvaluatedRoute fly(
      @NotNull StopOrder hop,
      @NotNull CargoHold purse,
      @NotNull List<CargoHold> ships,
      double travel,
      boolean exact) {
    var offers = ground.evaluator().offersAlong(hop);
    List<CargoPlan> plans = PooledCargo.divide(planner.plan(offers, purse), ships);
    boolean pooled = true;
    for (int i = 0; exact && i < ships.size(); i++) {
      if (!ships.get(i).fits(plans.get(i))) {
        plans = planner.planWithinBudgets(offers, ships);
        pooled = false;
        break;
      }
    }
    CargoTrim cargo =
        new CargoTrim(
            ground.goal(),
            hop,
            new CargoAboard(ground.clock(), hop, plans, travel, pooled ? List.of(purse) : ships));
    if (ground.goal().trims()) {
      cargo.run(
          new CargoCeiling(ground.clock(), ground.goal(), hop, travel),
          RouteGoal.NO_ANSWER,
          () -> false);
    }
    return cargo.route(false);
  }

  @NotNull
  private OnwardHop describe(@NotNull EvaluatedRoute hop) {
    Map<Integer, Integer> scu = new TreeMap<>();
    hop.plans().stream()
        .flatMap(plan -> plan.lots().stream())
        .forEach(lot -> scu.merge(lot.commodity(), lot.scu(), Integer::sum));
    return new OnwardHop(
        ground.market().stops().get(hop.order().at(1)).terminal().id(),
        scu.entrySet().stream()
            .sorted(Map.Entry.<Integer, Integer>comparingByValue().reversed())
            .map(entry ->
                new OnwardHop.Cargo(
                    ground.market().commodities().get(entry.getKey()).id(), entry.getValue()))
            .toList(),
        hop.profit(),
        ground.plans().expectedProfit(hop),
        hop.seconds());
  }
}
