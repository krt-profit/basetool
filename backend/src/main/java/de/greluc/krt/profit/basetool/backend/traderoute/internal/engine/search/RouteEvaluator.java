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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoHold;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlanner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.PooledCargo;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers;
import java.util.List;
import java.util.OptionalDouble;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the cargo and the time of a stop order and rates them. Serves one thread.
 *
 * <p>The ships of a convoy are first planned with one common hold and purse, which never earns less
 * than they do (REQ-TRADE-038).
 */
final class RouteEvaluator {

  private static final long HUNDREDTHS = 100;

  private final RouteMarket market;
  private final RouteClock clock;
  private final RouteGoal goal;
  private final List<CargoHold> holds;
  private final CargoHold pool;
  private final CashGrowth growth;
  private final CargoPlanner planner = new CargoPlanner();

  /**
   * Prepares the evaluation of a search.
   *
   * @param query the request
   * @param market the terminals
   * @param clock the times
   * @param goal what counts
   */
  RouteEvaluator(
      @NotNull RouteQuery query,
      @NotNull RouteMarket market,
      @NotNull RouteClock clock,
      @NotNull RouteGoal goal) {
    this.market = market;
    this.clock = clock;
    this.goal = goal;
    this.holds = query.ships().stream().map(RouteEvaluator::holdOf).toList();
    this.pool = PooledCargo.pool(holds);
    this.growth = new CashGrowth(market);
  }

  /** Returns the hold of all ships together. */
  int commonScu() {
    return pool.scu();
  }

  @NotNull
  private static CargoHold holdOf(@NotNull RouteShip ship) {
    Long capital = ship.startingCapital();
    return new CargoHold(
        ship.capacityScu() - ship.reservedScu(), capital == null ? null : capital * HUNDREDTHS);
  }

  /**
   * Bounds the value of a stop order without working out what limited cash and the loading times
   * leave of it.
   *
   * @param order the stops
   * @return a value the route cannot exceed, or nothing when it must not be flown
   */
  @NotNull
  OptionalDouble bound(@NotNull StopOrder order) {
    if (order.size() < StopRules.SMALLEST_ROUTE) {
      return OptionalDouble.of(RouteGoal.NO_ANSWER);
    }
    double travel = clock.travelSeconds(order);
    if (travel == LegTimes.UNREACHABLE || travel > goal.limitSeconds()) {
      return OptionalDouble.empty();
    }
    CargoPlan plan = planner.planWithoutBudget(offersAlong(order), pool.scu());
    long most = pool.pays(plan) ? plan.profit() : Math.min(plan.profit(), mostFromCash(order));
    return OptionalDouble.of(goal.value(most, travel));
  }

  /**
   * Evaluates a stop order that has a bound.
   *
   * @param order the stops
   * @param needed the value below which the route is of no use; one that cannot reach it keeps the
   *     cargo that does not pay
   * @return the route
   */
  @NotNull
  EvaluatedRoute evaluate(@NotNull StopOrder order, double needed) {
    if (order.size() < StopRules.SMALLEST_ROUTE) {
      return new EvaluatedRoute(order, List.of(), 0, 0, RouteGoal.NO_ANSWER, true);
    }
    List<StopOffers> offers = offersAlong(order);
    List<CargoPlan> plans = PooledCargo.divide(planner.plan(offers, pool), holds);
    double travel = clock.travelSeconds(order);
    long profit = plans.stream().mapToLong(CargoPlan::profit).sum();
    boolean payable = eachPays(plans);
    return goal.value(profit, travel) < needed
        ? new CargoTrim(clock, goal, order, plans, travel, this::poolPays).route(payable)
        : worthwhile(order, plans, travel, payable);
  }

  /**
   * Plans a route again so that every ship pays from its own cash.
   *
   * @param route the route
   * @return the route each ship can fly
   */
  @NotNull
  EvaluatedRoute payable(@NotNull EvaluatedRoute route) {
    if (route.payable()) {
      return route;
    }
    StopOrder order = route.order();
    return worthwhile(
        order,
        planner.planWithinBudgets(offersAlong(order), holds),
        clock.travelSeconds(order),
        true);
  }

  @NotNull
  private EvaluatedRoute worthwhile(
      @NotNull StopOrder order, @NotNull List<CargoPlan> plans, double travel, boolean payable) {
    CargoTrim full =
        new CargoTrim(clock, goal, order, plans, travel, payable ? this::eachPays : this::poolPays);
    return (goal.trims() ? full.run() : full).route(payable);
  }

  private boolean eachPays(@NotNull List<CargoPlan> plans) {
    return IntStream.range(0, plans.size()).allMatch(ship -> holds.get(ship).pays(plans.get(ship)));
  }

  private boolean poolPays(@NotNull List<CargoPlan> plans) {
    return pool.pays(new CargoPlan(plans.stream().flatMap(plan -> plan.lots().stream()).toList()));
  }

  @NotNull
  private List<StopOffers> offersAlong(@NotNull StopOrder order) {
    return IntStream.range(0, clock.landings(order))
        .mapToObj(landing -> market.stops().get(clock.stopAt(order, landing)).offers())
        .toList();
  }

  /** Bounds what a limited capital can earn along the stops. */
  private long mostFromCash(@NotNull StopOrder order) {
    Long capital = pool.capital();
    return capital == null
        ? Long.MAX_VALUE
        : (long)
            Math.ceil(
                capital
                    * (growth.along(clock.landings(order), landing -> clock.stopAt(order, landing))
                        - 1));
  }
}
