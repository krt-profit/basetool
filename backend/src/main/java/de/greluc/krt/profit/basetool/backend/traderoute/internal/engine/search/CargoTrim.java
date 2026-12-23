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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Leaves cargo behind whose loading costs more time than it is worth (REQ-TRADE-034): one trade,
 * everything loaded at a landing or everything unloaded there, whichever helps most, until nothing
 * helps any more. What pays for a later purchase stays aboard.
 */
final class CargoTrim {

  private final RouteClock clock;
  private final RouteGoal goal;
  private final StopOrder order;
  private final double travel;
  private final Predicate<List<CargoPlan>> affordable;

  private List<CargoPlan> plans;
  private final double[] handling;
  private long profit;
  private double seconds;

  /**
   * Starts with full holds.
   *
   * @param clock the times
   * @param goal what counts
   * @param order the stops
   * @param plans the cargo of each ship
   * @param travel the seconds no cargo changes
   * @param affordable whether the ships can pay for what is left aboard
   */
  CargoTrim(
      @NotNull RouteClock clock,
      @NotNull RouteGoal goal,
      @NotNull StopOrder order,
      @NotNull List<CargoPlan> plans,
      double travel,
      @NotNull Predicate<List<CargoPlan>> affordable) {
    this.clock = clock;
    this.affordable = affordable;
    this.goal = goal;
    this.order = order;
    this.plans = plans;
    this.travel = travel;
    this.handling =
        IntStream.range(0, clock.landings(order))
            .mapToDouble(landing -> clock.handlingSeconds(order, landing, plans))
            .toArray();
    this.profit = plans.stream().mapToLong(CargoPlan::profit).sum();
    this.seconds = travel + Arrays.stream(handling).sum() + clock.surchargeSeconds(order, plans);
  }

  /**
   * Leaves behind what does not pay.
   *
   * @return this trim, whose route is as good as leaving cargo behind makes it
   */
  @NotNull
  CargoTrim run() {
    Drop best = bestDrop();
    while (best != null) {
      keep(best);
      best = bestDrop();
    }
    return this;
  }

  /**
   * Returns the route with what is left aboard.
   *
   * @param payable whether every ship can pay for its cargo
   * @return the route
   */
  @NotNull
  EvaluatedRoute route(boolean payable) {
    return new EvaluatedRoute(order, plans, profit, seconds, goal.value(profit, seconds), payable);
  }

  /** Finds the drop that helps most: past the limit the cheapest second, else the best value. */
  @Nullable
  private Drop bestDrop() {
    boolean late = seconds > goal.limitSeconds();
    if (!late && goal.limitSeconds() < Double.POSITIVE_INFINITY) {
      return null;
    }
    Drop best = null;
    double bestRating = late ? Double.NEGATIVE_INFINITY : goal.value(profit, seconds);
    for (BiPredicate<Integer, CargoLot> group : groups()) {
      Drop drop = without(group);
      if (rate(late, drop.profit, drop.leastSeconds) <= bestRating) {
        continue;
      }
      double shorter = secondsOf(drop);
      if (shorter >= seconds) {
        continue;
      }
      double rating = rate(late, drop.profit, shorter);
      if (rating > bestRating && affordable.test(drop.plans)) {
        best = drop;
        bestRating = rating;
      }
    }
    return best;
  }

  private double rate(boolean late, long profitLeft, double secondsLeft) {
    return late
        ? (profitLeft - profit) / (seconds - secondsLeft)
        : goal.value(profitLeft, secondsLeft);
  }

  /**
   * Lists what can be left behind together: for all ships, and in a convoy for each one as well.
   */
  @NotNull
  private Collection<BiPredicate<Integer, CargoLot>> groups() {
    List<BiPredicate<Integer, CargoLot>> groups = new ArrayList<>();
    plans.stream()
        .flatMap(plan -> plan.lots().stream())
        .map(Trade::of)
        .distinct()
        .forEach(trade -> groups.add((_, lot) -> trade.equals(Trade.of(lot))));
    for (int landing = 0; landing < handling.length; landing++) {
      int at = landing;
      groups.add((_, lot) -> lot.buyStop() == at);
      groups.add((_, lot) -> lot.sellStop() == at);
      for (int ship = 0; plans.size() > 1 && ship < plans.size(); ship++) {
        int only = ship;
        groups.add((owner, lot) -> owner == only && lot.buyStop() == at);
        groups.add((owner, lot) -> owner == only && lot.sellStop() == at);
      }
    }
    return groups;
  }

  @NotNull
  private Drop without(@NotNull BiPredicate<Integer, CargoLot> group) {
    List<CargoPlan> left = new ArrayList<>();
    BitSet changed = new BitSet(handling.length);
    for (int ship = 0; ship < plans.size(); ship++) {
      List<CargoLot> kept = new ArrayList<>();
      for (CargoLot lot : plans.get(ship).lots()) {
        if (group.test(ship, lot)) {
          changed.set(lot.buyStop());
          changed.set(lot.sellStop());
        } else {
          kept.add(lot);
        }
      }
      left.add(new CargoPlan(kept));
    }
    double least = travel;
    for (int landing = 0; landing < handling.length; landing++) {
      least += changed.get(landing) ? 0 : handling[landing];
    }
    return new Drop(left, left.stream().mapToLong(CargoPlan::profit).sum(), changed, least);
  }

  private double secondsOf(@NotNull Drop drop) {
    double duration = drop.leastSeconds + clock.surchargeSeconds(order, drop.plans);
    return duration
        + drop.changed.stream()
            .mapToDouble(landing -> clock.handlingSeconds(order, landing, drop.plans))
            .sum();
  }

  private void keep(@NotNull Drop drop) {
    seconds = secondsOf(drop);
    plans = drop.plans;
    profit = drop.profit;
    for (int landing = 0; landing < handling.length; landing++) {
      handling[landing] = clock.handlingSeconds(order, landing, plans);
    }
  }

  /**
   * What is left after leaving something behind.
   *
   * @param plans the cargo of each ship
   * @param profit what it earns
   * @param changed the landings whose loading changes
   * @param leastSeconds the duration without the loading at those landings and without surcharges
   */
  private record Drop(
      @NotNull List<CargoPlan> plans, long profit, @NotNull BitSet changed, double leastSeconds) {}

  /** What the ships of a convoy buy and sell together. */
  private record Trade(int commodity, int buyStop, int sellStop) {

    @NotNull
    private static Trade of(@NotNull CargoLot lot) {
      return new Trade(lot.commodity(), lot.buyStop(), lot.sellStop());
    }
  }
}
