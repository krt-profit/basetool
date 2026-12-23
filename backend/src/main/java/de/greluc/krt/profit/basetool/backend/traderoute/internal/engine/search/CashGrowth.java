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
   * Returns the largest factor from each landing of a route to its end.
   *
   * @param stops the terminal's number of each landing
   * @return the factors, at least one each, the one of the whole route first
   */
  double @NotNull [] fromEachStop(int @NotNull [] stops) {
    double[] factors = new double[stops.length];
    double best = 1;
    for (int landing = stops.length - 1; landing >= 0; landing--) {
      for (int later = landing + 1; later < stops.length; later++) {
        best = Math.max(best, factors[later] * between(stops[landing], stops[later]));
      }
      factors[landing] = best;
    }
    return factors;
  }

  private double between(int from, int to) {
    int index = from * stops.size() + to;
    if (between[index] == UNASKED) {
      between[index] = stops.get(from).offers().bestRatioTo(stops.get(to).offers());
    }
    return between[index];
  }
}
