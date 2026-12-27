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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlanner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.ToDoubleFunction;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the pairs of stops worth adding to a route together: those that earn most once cash is no
 * concern, and those that multiply cash most. Neither stop of such a pair needs a trade with the
 * stops the route has already. A round trip can also trade on the way back to the first of the two.
 */
final class TradePairs {

  private final RouteMarket market;
  private final RouteClock clock;
  private final int scu;
  private final boolean roundTrip;
  private final BooleanSupplier stopped;
  private final CargoPlanner planner = new CargoPlanner();

  /**
   * Prepares the choice.
   *
   * @param market the terminals
   * @param clock the times
   * @param scu the hold of all ships together
   * @param roundTrip whether the route returns to its first stop
   * @param stopped asked for every first stop; once it says yes, the rest is left out
   */
  TradePairs(
      @NotNull RouteMarket market,
      @NotNull RouteClock clock,
      int scu,
      boolean roundTrip,
      @NotNull BooleanSupplier stopped) {
    this.market = market;
    this.clock = clock;
    this.scu = scu;
    this.roundTrip = roundTrip;
    this.stopped = stopped;
  }

  /**
   * Returns the best pairs of either kind, each once.
   *
   * @param perKind how many of each kind
   * @return the pairs
   */
  @NotNull
  Set<StopOrder> best(int perKind) {
    List<Pair> pairs = new ArrayList<>();
    for (int from = 0; from < market.stops().size() && !stopped.getAsBoolean(); from++) {
      for (int to = 0; to < market.stops().size(); to++) {
        if (from != to) {
          add(new StopOrder(from, to), pairs);
        }
      }
    }
    Set<StopOrder> best = new LinkedHashSet<>();
    for (ToDoubleFunction<Pair> kind :
        List.<ToDoubleFunction<Pair>>of(Pair::profit, Pair::profitRate, Pair::growth)) {
      pairs.stream()
          .sorted(Comparator.comparingDouble(kind).reversed().thenComparing(Pair::order))
          .limit(perKind)
          .forEach(pair -> best.add(pair.order()));
    }
    return best;
  }

  private void add(@NotNull StopOrder order, @NotNull List<Pair> pairs) {
    StopCandidate from = market.stops().get(order.at(0));
    StopCandidate to = market.stops().get(order.at(1));
    double growth = from.offers().bestRatioTo(to.offers());
    double seconds = clock.travelSeconds(order);
    if (growth > 1 && seconds != LegTimes.UNREACHABLE) {
      List<StopOffers> landings =
          roundTrip
              ? List.of(from.offers(), to.offers(), from.offers())
              : List.of(from.offers(), to.offers());
      long profit = planner.profitWithoutBudget(landings, scu);
      pairs.add(new Pair(order, profit, Double.isNaN(seconds) ? 0 : profit / seconds, growth));
    }
  }

  /** What two stops trade with each other. */
  private record Pair(@NotNull StopOrder order, long profit, double profitRate, double growth) {}
}
