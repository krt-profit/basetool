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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoHold;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlanner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.HeldCargo;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.PooledCargo;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the cargo of stop orders a member gives, whether or not a search would have found them. A
 * route that cannot keep the time limit gets its best cargo without one.
 */
@RequiredArgsConstructor
final class GivenOrders {

  private final RouteGround ground;

  /** Once it says yes, cargo that does not pay may stay aboard. */
  private final BooleanSupplier stopped;

  private final CargoPlanner planner = new CargoPlanner();

  /** Plans the cargo of an order anew. */
  @NotNull
  EvaluatedRoute replan(@NotNull StopOrder order) {
    LoadedHolds loaded = ground.evaluator().loaded();
    if (loaded != null) {
      List<CargoPlan> plans = loaded.replan(offersAlong(order), planner);
      return trimmed(
          order, plans, loaded.holdsFor(plans), boughtBefore(Underway.NEXT_LANDING, plans));
    }
    return trimmed(order, ground.evaluator().payablePlans(order), holds(), nothing(holds().size()));
  }

  /**
   * Keeps of some cargo what the order allows.
   *
   * @param order the stops
   * @param wanted the cargo of each ship
   * @return the route, with nothing left behind for its loading time
   */
  @NotNull
  EvaluatedRoute keep(@NotNull StopOrder order, @NotNull List<CargoPlan> wanted) {
    List<StopOffers> offers = offersAlong(order);
    LoadedHolds loaded = ground.evaluator().loaded();
    if (loaded == null) {
      return route(order, planner.keep(offers, holds(), wanted));
    }
    HeldCargo aboard = loaded.sold(offers, wanted).asPlanned();
    return route(
        order, planner.keepBeyond(offers, loaded.holdsFor(aboard.ships()), wanted, aboard));
  }

  /**
   * Plans the cargo of an order beside what was bought before some stop.
   *
   * @param order the stops
   * @param held the cargo that stays
   * @return the route
   */
  @NotNull
  EvaluatedRoute beyond(@NotNull StopOrder order, @NotNull HeldCargo held) {
    LoadedHolds loaded = ground.evaluator().loaded();
    if (held.openFrom() == Underway.NEXT_LANDING && loaded != null && loaded.canShareDemand()) {
      return replan(order);
    }
    List<CargoHold> holds = ground.evaluator().holdsFor(held.ships());
    List<CargoPlan> plans = planner.planBeyond(offersAlong(order), holds, held);
    return trimmed(order, plans, holds, boughtBefore(held.openFrom(), plans));
  }

  /**
   * Rates an order as if the ships shared their holds and their cash, which takes less time than
   * planning every ship. Ships with cargo aboard are planned one by one all the same.
   *
   * @param order the stops
   * @param held the cargo that stays, or {@code null} without any
   * @return a route no ship may be able to pay for on its own
   */
  @NotNull
  EvaluatedRoute pooled(@NotNull StopOrder order, @Nullable HeldCargo held) {
    if (ground.evaluator().loaded() != null) {
      return held == null ? replan(order) : beyond(order, held);
    }
    CargoHold pool = ground.evaluator().pool();
    List<StopOffers> offers = offersAlong(order);
    CargoPlan plan =
        held == null
            ? planner.plan(offers, pool)
            : planner.planBeyond(offers, List.of(pool), inOneHold(held)).getFirst();
    List<CargoPlan> plans = PooledCargo.divide(plan, holds());
    return trimmed(
        order,
        plans,
        List.of(pool),
        held == null ? nothing(plans.size()) : boughtBefore(held.openFrom(), plans));
  }

  /** Rates given cargo as it is. */
  @NotNull
  EvaluatedRoute route(@NotNull StopOrder order, @NotNull List<CargoPlan> plans) {
    return trim(
            order, plans, ground.evaluator().holdsFor(plans), nothing(plans.size()), ground.goal())
        .route(true);
  }

  @NotNull
  private EvaluatedRoute trimmed(
      @NotNull StopOrder order,
      @NotNull List<CargoPlan> plans,
      @NotNull List<CargoHold> purses,
      @NotNull List<CargoPlan> held) {
    EvaluatedRoute route = trimmed(order, plans, purses, held, ground.goal());
    return route.value() == RouteGoal.NO_ANSWER
        ? trimmed(order, plans, purses, held, ground.goal().withoutLimits())
        : route;
  }

  @NotNull
  private EvaluatedRoute trimmed(
      @NotNull StopOrder order,
      @NotNull List<CargoPlan> plans,
      @NotNull List<CargoHold> purses,
      @NotNull List<CargoPlan> held,
      @NotNull RouteGoal goal) {
    CargoTrim cargo = trim(order, plans, purses, held, goal);
    if (goal.trims()) {
      cargo.run(
          new CargoCeiling(ground.clock(), goal, order, ground.clock().travelSeconds(order)),
          RouteGoal.NO_ANSWER,
          stopped);
    }
    return cargo.route(purses.size() == plans.size());
  }

  @NotNull
  private CargoTrim trim(
      @NotNull StopOrder order,
      @NotNull List<CargoPlan> plans,
      @NotNull List<CargoHold> purses,
      @NotNull List<CargoPlan> held,
      @NotNull RouteGoal goal) {
    RouteClock clock = ground.clock();
    return new CargoTrim(
        goal,
        order,
        new CargoAboard(clock, order, plans, clock.travelSeconds(order), purses).holding(held));
  }

  /** Puts the held cargo of all ships into one hold. */
  @NotNull
  private static HeldCargo inOneHold(@NotNull HeldCargo held) {
    return new HeldCargo(
        held.openFrom(),
        List.of(
            new CargoPlan(held.ships().stream().flatMap(plan -> plan.lots().stream()).toList())),
        held.movable());
  }

  @NotNull
  private static List<CargoPlan> boughtBefore(int stop, @NotNull List<CargoPlan> plans) {
    return HeldCargo.before(stop, plans).ships();
  }

  @NotNull
  private static List<CargoPlan> nothing(int ships) {
    return Collections.nCopies(ships, CargoPlan.EMPTY);
  }

  @NotNull
  private List<CargoHold> holds() {
    return ground.evaluator().holds();
  }

  @NotNull
  private List<StopOffers> offersAlong(@NotNull StopOrder order) {
    return ground.evaluator().offersAlong(order);
  }
}
