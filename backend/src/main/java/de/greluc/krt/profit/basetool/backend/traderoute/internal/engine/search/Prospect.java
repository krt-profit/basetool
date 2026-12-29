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

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An order with an upper bound on its value.
 *
 * @param order the stops to evaluate
 * @param bound the most the order can earn by the search objective
 */
record Prospect(@NotNull StopOrder order, double bound) {

  /** Highest bound first, breaking ties by terminal order. */
  static final Comparator<Prospect> BEST_FIRST =
      Comparator.comparingDouble(Prospect::bound).reversed().thenComparing(Prospect::order);

  /**
   * Joins trades at a common stop before either can drop out of the shortlist.
   *
   * @param pairs two-stop prospects in descending profit bound order
   * @param terminals the number of terminals
   * @param limit how many different middle stops to try
   * @return orders to price with the actual ship budgets
   */
  static @NotNull List<StopOrder> chains(@NotNull List<Prospect> pairs, int terminals, int limit) {
    Prospect[] incoming = new Prospect[terminals];
    Prospect[] outgoing = new Prospect[terminals];
    Chain[] best = new Chain[terminals];
    for (Prospect pair : pairs) {
      if (pair.bound() <= 0) {
        break;
      }
      int from = pair.order().at(0);
      int to = pair.order().at(1);
      if (incoming[to] == null) {
        incoming[to] = pair;
      }
      if (outgoing[from] == null) {
        outgoing[from] = pair;
      }
    }
    // A return to the start is invalid. The best valid link uses the strongest trade on one side.
    for (Prospect pair : pairs) {
      if (pair.bound() <= 0) {
        break;
      }
      consider(best, incoming[pair.order().at(0)], pair);
      consider(best, pair, outgoing[pair.order().at(1)]);
    }
    return Arrays.stream(best)
        .filter(Objects::nonNull)
        .sorted(Comparator.comparingDouble(Chain::score).reversed())
        .limit(limit)
        .map(Chain::order)
        .toList();
  }

  private static void consider(Chain[] best, @Nullable Prospect first, @Nullable Prospect second) {
    if (first == null || second == null || first.order().at(0) == second.order().at(1)) {
      return;
    }
    int middle = first.order().at(1);
    double score = first.bound() + second.bound();
    if (best[middle] == null || score > best[middle].score()) {
      best[middle] = new Chain(first.order(), second.order(), score);
    }
  }

  /** The sum of pair bounds ranks a chain for exploration only. */
  private record Chain(StopOrder first, StopOrder second, double score) {
    StopOrder order() {
      return new StopOrder(first.at(0), first.at(1), second.at(1));
    }
  }
}
