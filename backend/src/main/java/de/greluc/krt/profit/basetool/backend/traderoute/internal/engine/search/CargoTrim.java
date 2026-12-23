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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.CargoAboard.Cut;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Leaves cargo behind whose loading costs more time than it is worth (REQ-TRADE-034): one trade, in
 * full or down to a number of boxes, everything loaded at a landing or everything unloaded there,
 * whichever helps most, until nothing helps any more. What pays for a later purchase stays aboard.
 */
final class CargoTrim {

  private final RouteGoal goal;
  private final StopOrder order;
  private final CargoAboard cargo;

  /** The best cut of the current round and its rating. */
  @Nullable private Cut best;

  private double bestRating;

  /**
   * Starts with full holds.
   *
   * @param clock the times
   * @param goal what counts
   * @param order the stops
   * @param plans the cargo of each ship
   * @param travel the seconds no cargo changes
   * @param purses the hold and cash of each ship, or the common one of all ships
   */
  CargoTrim(
      @NotNull RouteClock clock,
      @NotNull RouteGoal goal,
      @NotNull StopOrder order,
      @NotNull List<CargoPlan> plans,
      double travel,
      @NotNull List<CargoHold> purses) {
    this.goal = goal;
    this.order = order;
    this.cargo = new CargoAboard(clock, order, plans, travel, purses);
  }

  /**
   * Leaves behind what does not pay.
   *
   * @param ceiling tells whether what is left aboard may reach a value
   * @param needed the value below which the route is of no use
   * @return whether the route may have that value; if not, cargo that does not pay is still aboard
   */
  boolean run(@NotNull CargoCeiling ceiling, double needed) {
    do {
      if (!ceiling.allows(cargo.plans(), needed)) {
        return false;
      }
      findBest();
      if (best != null) {
        cargo.keep(best);
      }
    } while (best != null);
    return true;
  }

  /**
   * Returns the route with what is left aboard.
   *
   * @param payable whether every ship can pay for its cargo
   * @return the route
   */
  @NotNull
  EvaluatedRoute route(boolean payable) {
    return new EvaluatedRoute(
        order,
        cargo.plans(),
        cargo.profit(),
        cargo.seconds(),
        goal.value(cargo.profit(), cargo.seconds()),
        payable);
  }

  private boolean isLate() {
    return cargo.seconds() > goal.limitSeconds();
  }

  /** Finds the cut that helps most: past the limit the cheapest second, else the best value. */
  private void findBest() {
    best = null;
    if (!isLate() && goal.limitSeconds() < Double.POSITIVE_INFINITY) {
      return;
    }
    bestRating = isLate() ? Double.NEGATIVE_INFINITY : goal.value(cargo.profit(), cargo.seconds());
    for (int trade = 0; trade < cargo.trades(); trade++) {
      weighTrade(trade);
    }
    for (int landing = 0; landing < cargo.landings(); landing++) {
      weigh(cargo.withoutLoading(landing, Cut.EVERY_SHIP));
      weigh(cargo.withoutUnloading(landing, Cut.EVERY_SHIP));
      for (int ship = 0; cargo.ships() > 1 && ship < cargo.ships(); ship++) {
        if (!cargo.repeatsEarlier(ship)) {
          weigh(cargo.withoutLoading(landing, ship));
          weigh(cargo.withoutUnloading(landing, ship));
        }
      }
    }
  }

  /**
   * Weighs leaving a trade behind, leaving its smaller boxes behind and, past the limit, keeping
   * just the boxes that fit.
   */
  private void weighTrade(int trade) {
    Cut whole = cargo.reduce(trade, 0);
    double least = cargo.secondsAfter(whole);
    weigh(whole, least);
    int most = cargo.most(trade);
    List<Integer> sizes = cargo.boxSizes(trade);
    int before = 0;
    for (int size : sizes) {
      int amount = most - most % size;
      if (amount > before && amount < most) {
        Cut smallerBoxes = cargo.reduce(trade, amount);
        if (rate(cargo.profitAfter(smallerBoxes), least) > bestRating) {
          weigh(smallerBoxes, cargo.secondsAfter(smallerBoxes));
        }
      }
      before = Math.max(before, amount);
    }
    if (isLate() && least <= goal.limitSeconds()) {
      int fitting = fitting(trade, most, sizes);
      if (fitting > 0) {
        Cut fits = cargo.reduce(trade, fitting);
        weigh(fits, cargo.secondsAfter(fits));
      }
    }
  }

  /** Finds how much of a trade fits the limit, adding boxes from the largest size down. */
  private int fitting(int trade, int most, @NotNull List<Integer> sizes) {
    int kept = 0;
    for (int size : sizes) {
      int fits = 0;
      int tooMany = (most - kept) / size + 1;
      while (tooMany - fits > 1) {
        int boxes = (fits + tooMany) >>> 1;
        if (cargo.secondsAfter(cargo.reduce(trade, kept + boxes * size)) <= goal.limitSeconds()) {
          fits = boxes;
        } else {
          tooMany = boxes;
        }
      }
      kept += fits * size;
    }
    return kept;
  }

  private void weigh(@NotNull Cut cut) {
    if (rate(cargo.profitAfter(cut), cargo.leastSecondsAfter(cut)) > bestRating) {
      weigh(cut, cargo.secondsAfter(cut));
    }
  }

  private void weigh(@NotNull Cut cut, double secondsLeft) {
    if (secondsLeft >= cargo.seconds()) {
      return;
    }
    double rating = rate(cargo.profitAfter(cut), secondsLeft);
    if (rating > bestRating && cargo.paysAfter(cut)) {
      best = cut;
      bestRating = rating;
    }
  }

  /** Rates a cut: past the limit by what each second it needs costs, else by the route's value. */
  private double rate(long profitLeft, double secondsLeft) {
    return isLate()
        ? (profitLeft - cargo.profit())
            / (cargo.seconds() - Math.max(secondsLeft, goal.limitSeconds()))
        : goal.value(profitLeft, secondsLeft);
  }
}
