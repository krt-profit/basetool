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
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Tells whether leaving some of a planned cargo behind can still reach a value (ADR-0472).
 *
 * <p>A second costs what it is worth at the value. Every lot pays for its own loading as if the
 * ships shared it evenly, and what a landing or a ship at a landing costs once is spread over the
 * lots that need it, by what they earn. What is left behind then saves no more than it was charged,
 * so the lots that still pay add up to a surplus no part of the cargo exceeds.
 */
final class CargoCeiling {

  private final RouteClock clock;
  private final RouteGoal goal;
  private final StopOrder order;
  private final double travel;
  private final double[] surcharges;

  /**
   * Prepares the ceiling of a route.
   *
   * @param clock the times
   * @param goal what counts
   * @param order the stops
   * @param travel the seconds no cargo changes
   */
  CargoCeiling(
      @NotNull RouteClock clock, @NotNull RouteGoal goal, @NotNull StopOrder order, double travel) {
    this.clock = clock;
    this.goal = goal;
    this.order = order;
    this.travel = travel;
    this.surcharges = clock.surchargeShares(order);
  }

  /**
   * Whether some part of a cargo may have a value.
   *
   * @param plans the cargo of each ship
   * @param value the value
   * @return {@code false} only when no part of it has
   */
  boolean allows(@NotNull List<CargoPlan> plans, double value) {
    if (value == RouteGoal.NO_ANSWER) {
      return true;
    }
    return surplus(plans, goal.pricePerSecond(value))
        >= goal.leastSurplus(value, travel - Arrays.stream(surcharges).sum());
  }

  /** Adds up what the lots earn after their time is paid for, as far as they pay. */
  private double surplus(@NotNull List<CargoPlan> plans, double price) {
    double[][] earned = new double[plans.size()][surcharges.length];
    double[] earnedByAll = new double[surcharges.length];
    for (int ship = 0; ship < plans.size(); ship++) {
      for (CargoLot lot : plans.get(ship).lots()) {
        double earnings = earnings(lot, price);
        for (int landing : new int[] {lot.buyStop(), lot.sellStop()}) {
          earned[ship][landing] += earnings;
          earnedByAll[landing] += earnings;
        }
      }
    }
    double surplus = 0;
    for (int ship = 0; ship < plans.size(); ship++) {
      for (CargoLot lot : plans.get(ship).lots()) {
        double earnings = earnings(lot, price);
        if (earnings > 0) {
          double share = 1;
          for (int landing : new int[] {lot.buyStop(), lot.sellStop()}) {
            share -=
                price
                    * (surcharges[landing] / earned[ship][landing]
                        + jobSeconds(landing) / earnedByAll[landing]);
          }
          surplus += Math.max(0, share * earnings);
        }
      }
    }
    return surplus;
  }

  /** Returns what a lot earns after its own loading and unloading, never less than nothing. */
  private double earnings(@NotNull CargoLot lot, double price) {
    double perScu =
        clock.floor(clock.stopAt(order, lot.buyStop()), true).perScu()
            + clock.floor(clock.stopAt(order, lot.sellStop()), false).perScu();
    return Math.max(0, lot.profit() - price * perScu * lot.scu());
  }

  /** Returns the shortest job at a landing. */
  private double jobSeconds(int landing) {
    int stop = clock.stopAt(order, landing);
    if (landing == 0) {
      return clock.floor(stop, true).job();
    }
    double unloading = clock.floor(stop, false).job();
    return landing == surcharges.length - 1
        ? unloading
        : Math.min(unloading, clock.floor(stop, true).job());
  }
}
