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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoHold;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlanner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.HeldCargo;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.PooledCargo;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds the cargo and the time of a stop order and rates them. Serves one thread.
 *
 * <p>A convoy first shares a hold and purse for an estimate. Its answer uses the budget of each
 * ship (REQ-TRADE-038).
 */
final class RouteEvaluator {

  /** How many orders are remembered; it bounds the memory of a search. */
  private static final int REMEMBERED = 200_000;

  private final RouteMarket market;
  private final RouteClock clock;
  private final RouteGoal goal;
  private final List<CargoHold> holds;
  private final CargoHold pool;
  private final CashGrowth growth;
  private final ValueCeiling ceiling;
  private final CargoPlanner planner = new CargoPlanner();

  /** The cargo aboard, or {@code null} for a whole route. */
  private final @Nullable LoadedHolds loaded;

  /** The value each evaluated order cannot exceed, mostly its own. */
  private final Map<StopOrder, Double> known = new HashMap<>();

  /**
   * Prepares the evaluation of a search.
   *
   * @param query the request
   * @param market the terminals
   * @param clock the times
   * @param goal what counts
   * @param required the stops a route keeps even if it trades nothing there
   */
  RouteEvaluator(
      @NotNull RouteQuery query,
      @NotNull RouteMarket market,
      @NotNull RouteClock clock,
      @NotNull RouteGoal goal,
      @NotNull Set<Integer> required) {
    this.market = market;
    this.clock = clock;
    this.goal = goal;
    int limit = query.commodities().maxDistinctCommodities();
    this.holds = query.ships().stream().map(ship -> holdOf(ship, limit)).toList();
    this.pool = PooledCargo.pool(holds);
    this.loaded =
        query.underway() == null ? null : new LoadedHolds(query.underway(), market, holds);
    this.growth = new CashGrowth(market);
    this.ceiling = new ValueCeiling(market, clock, goal, pool, growth, required);
  }

  @NotNull
  private static CargoHold holdOf(@NotNull RouteShip ship, int limit) {
    Long capital = ship.startingCapital();
    return new CargoHold(
        ship.plannedScu(),
        capital == null ? null : capital * RouteGoal.HUNDREDTHS,
        Set.of(),
        limit,
        Set.of());
  }

  /**
   * Bounds the value of a stop order without working out what limited cash and the loading times
   * leave of it. An order evaluated before is bound by what that showed.
   *
   * @param order the stops
   * @return a value the route cannot exceed, or nothing when it must not be flown
   */
  @NotNull
  OptionalDouble bound(@NotNull StopOrder order) {
    Double value = known.get(order);
    return value == null ? initialBound(order) : OptionalDouble.of(value);
  }

  /**
   * Estimates an order before charging its purchases against the initial budgets. A saved pair can
   * earn more after a sale than when flown on its own.
   *
   * @param order the stops
   * @return the initial estimate, or nothing if the order cannot be flown
   */
  @NotNull
  OptionalDouble initialBound(@NotNull StopOrder order) {
    if (order.size() < StopRules.SMALLEST_ROUTE) {
      return OptionalDouble.of(RouteGoal.NO_ANSWER);
    }
    double travel = clock.travelSeconds(order);
    if (travel == LegTimes.UNREACHABLE || travel > goal.limitSeconds()) {
      return OptionalDouble.empty();
    }
    List<StopOffers> offers = offersAlong(order);
    CargoPlan plan = planner.planWithoutBudget(offers, pool.scu());
    if (loaded != null) {
      return OptionalDouble.of(goal.value(plan.profit() + loaded.mostFrom(offers), travel));
    }
    long most = pool.pays(plan) ? plan.profit() : Math.min(plan.profit(), mostFromCash(order));
    return OptionalDouble.of(goal.value(most, travel));
  }

  /**
   * Whether a stop order that has a bound may reach a value once cash and loading times count. The
   * answer holds for routes that trade at every stop nobody asked for.
   *
   * @param order the stops
   * @param needed the value
   * @return {@code false} when it certainly does not
   */
  boolean mayReach(@NotNull StopOrder order, double needed) {
    if (order.size() < StopRules.SMALLEST_ROUTE
        || loaded != null
        || ceiling.allows(order, needed)) {
      return true;
    }
    remember(order, Math.nextDown(needed));
    return false;
  }

  /**
   * Evaluates a stop order that has a bound.
   *
   * @param order the stops
   * @param needed the value below which the route is of no use
   * @return the route, or nothing when it turned out not to reach that value
   */
  @NotNull
  Optional<EvaluatedRoute> evaluate(@NotNull StopOrder order, double needed) {
    return evaluate(order, needed, false);
  }

  /**
   * Prices the cargo before trimming it to fit the time limit.
   *
   * @param order the stops
   * @param needed the value below which the route is of no use
   * @param byShip whether to replan an unaffordable split before comparing it to the threshold
   * @return the route when it can still be useful
   */
  @NotNull
  Optional<EvaluatedRoute> evaluate(@NotNull StopOrder order, double needed, boolean byShip) {
    if (order.size() < StopRules.SMALLEST_ROUTE) {
      return Optional.of(new EvaluatedRoute(order, List.of(), 0, 0, RouteGoal.NO_ANSWER, true));
    }
    List<StopOffers> offers = offersAlong(order);
    if (loaded != null) {
      return loadedRoute(order, offers, loaded, needed);
    }
    List<CargoPlan> plans = PooledCargo.divide(planner.plan(offers, pool), holds);
    double travel = clock.travelSeconds(order);
    boolean payable = canCarry(holds, plans);
    // A pooled pair can need an earlier sale to fund it and cannot bound other splits.
    if (!payable && !byShip && order.size() == StopRules.SMALLEST_ROUTE) {
      return worthwhile(order, plans, travel, false, RouteGoal.NO_ANSWER);
    }
    if (!payable && (byShip || holds.getFirst().maxDistinctCommodities() > 0)) {
      plans = planner.planWithinBudgets(offers, holds);
      payable = true;
    }
    long profit = plans.stream().mapToLong(CargoPlan::profit).sum();
    double most = goal.value(profit, travel);
    Optional<EvaluatedRoute> route =
        most < needed ? Optional.empty() : worthwhile(order, plans, travel, payable, needed);
    if (payable) {
      double ceiling = Math.min(most, Math.nextDown(needed));
      remember(order, route.map(EvaluatedRoute::value).orElse(ceiling));
    }
    return route;
  }

  /** Evaluates the rest of a flight; what is aboard is never left behind for its loading time. */
  @NotNull
  private Optional<EvaluatedRoute> loadedRoute(
      @NotNull StopOrder order,
      @NotNull List<StopOffers> offers,
      @NotNull LoadedHolds aboard,
      double needed) {
    List<CargoPlan> plans = aboard.replan(offers, planner);
    List<CargoHold> ships = aboard.holdsFor(plans);
    double travel = clock.travelSeconds(order);
    CargoTrim cargo =
        new CargoTrim(
            goal,
            order,
            new CargoAboard(clock, order, plans, travel, ships)
                .holding(HeldCargo.before(Underway.NEXT_LANDING, plans).ships()));
    if (goal.trims()) {
      cargo.run(new CargoCeiling(clock, goal, order, travel), RouteGoal.NO_ANSWER, () -> false);
    }
    EvaluatedRoute route = cargo.route(true);
    remember(order, route.value());
    return Optional.of(route).filter(found -> found.value() >= needed);
  }

  private void remember(@NotNull StopOrder order, double most) {
    if (known.size() < REMEMBERED) {
      known.put(order, most);
    }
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
    EvaluatedRoute paid =
        worthwhile(
                order,
                planner.planWithinBudgets(offersAlong(order), holds),
                clock.travelSeconds(order),
                true,
                RouteGoal.NO_ANSWER)
            .orElseThrow();
    remember(order, paid.value());
    return paid;
  }

  @NotNull
  private Optional<EvaluatedRoute> worthwhile(
      @NotNull StopOrder order,
      @NotNull List<CargoPlan> plans,
      double travel,
      boolean payable,
      double needed) {
    CargoTrim cargo =
        new CargoTrim(
            goal,
            order,
            new CargoAboard(clock, order, plans, travel, payable ? holds : List.of(pool)));
    return !goal.trims()
            || cargo.run(new CargoCeiling(clock, goal, order, travel), needed, () -> false)
        ? Optional.of(cargo.route(payable))
        : Optional.empty();
  }

  static boolean canCarry(@NotNull List<CargoHold> holds, @NotNull List<CargoPlan> plans) {
    return IntStream.range(0, plans.size())
        .allMatch(
            ship -> holds.get(ship).fits(plans.get(ship)) && holds.get(ship).pays(plans.get(ship)));
  }

  /**
   * Finds the cargo that earns most on a stop order and that every ship can pay for.
   *
   * @param order the stops
   * @return the cargo of each ship
   */
  @NotNull
  List<CargoPlan> payablePlans(@NotNull StopOrder order) {
    List<StopOffers> offers = offersAlong(order);
    List<CargoPlan> plans = PooledCargo.divide(planner.plan(offers, pool), holds);
    return canCarry(holds, plans) ? plans : planner.planWithinBudgets(offers, holds);
  }

  /** Returns the cargo aboard, or {@code null} for a whole route. */
  @Nullable
  LoadedHolds loaded() {
    return loaded;
  }

  /** Returns the hold and the cash each ship has for some plans. */
  @NotNull
  @Unmodifiable
  List<CargoHold> holdsFor(@NotNull List<CargoPlan> plans) {
    return loaded == null ? holds : loaded.holdsFor(plans);
  }

  @NotNull
  @Unmodifiable
  List<CargoHold> holdsAfter(@NotNull EvaluatedRoute route) {
    List<CargoHold> ships = holdsFor(route.plans());
    return IntStream.range(0, ships.size())
        .mapToObj(index -> {
          CargoHold ship = ships.get(index).withClosed(Set.of());
          Long cash = ship.capital();
          return cash == null
              ? ship
              : ship.withCapital(Math.max(0, cash + route.plans().get(index).profit()));
        })
        .toList();
  }

  /** Returns the hold and the cash of all ships together after a route. */
  @NotNull
  CargoHold purseAfter(@NotNull EvaluatedRoute route) {
    CargoHold purse = PooledCargo.pool(holdsFor(route.plans()));
    Long capital = purse.capital();
    return purse
        .withClosed(Set.of())
        .withCapital(capital == null ? null : capital + route.profit());
  }

  /** Returns the hold and the cash of each ship. */
  @NotNull
  @Unmodifiable
  List<CargoHold> holds() {
    return holds;
  }

  /** Returns the hold and the cash of all ships together. */
  @NotNull
  CargoHold pool() {
    return pool;
  }

  /** Lists what the landings of a stop order trade. */
  @NotNull
  List<StopOffers> offersAlong(@NotNull StopOrder order) {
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
                    * (growth
                            .fromEachStop(
                                IntStream.range(0, clock.landings(order))
                                    .map(landing -> clock.stopAt(order, landing))
                                    .toArray())[0]
                        - 1));
  }
}
