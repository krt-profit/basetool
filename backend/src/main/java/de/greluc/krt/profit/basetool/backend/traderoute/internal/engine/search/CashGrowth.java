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

import java.util.List;
import java.util.function.IntUnaryOperator;
import org.jetbrains.annotations.NotNull;

/**
 * How often a route can multiply cash when neither hold, stock nor demand limits it. Every aUEC is
 * then traded in a chain of buying and selling, so no plan turns a capital into more. Serves one
 * thread.
 */
final class CashGrowth {

  /** Marks a pair nobody asked for yet; no pair multiplies cash by less than one. */
  private static final double UNASKED = 0;

  private final List<StopCandidate> stops;
  private final double[] between;

  /**
   * Prepares the bound of a market.
   *
   * @param market the terminals
   */
  CashGrowth(@NotNull RouteMarket market) {
    this.stops = market.stops();
    this.between = new double[stops.size() * stops.size()];
  }

  /**
   * Returns the largest factor along a route.
   *
   * @param landings how many landings the route has
   * @param stopAt the terminal's number at a landing
   * @return the factor, at least one
   */
  double along(int landings, @NotNull IntUnaryOperator stopAt) {
    double[] factors = new double[landings];
    double best = 1;
    for (int landing = 0; landing < landings; landing++) {
      for (int before = 0; before < landing; before++) {
        best =
            Math.max(
                best,
                factors[before] * between(stopAt.applyAsInt(before), stopAt.applyAsInt(landing)));
      }
      factors[landing] = best;
    }
    return best;
  }

  private double between(int from, int to) {
    int index = from * stops.size() + to;
    if (between[index] == UNASKED) {
      between[index] = stops.get(from).offers().bestRatioTo(stops.get(to).offers());
    }
    return between[index];
  }
}
