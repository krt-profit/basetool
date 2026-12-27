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

import java.util.Comparator;
import org.jetbrains.annotations.NotNull;

/**
 * Ranks the answers of a search, the best first (REQ-TRADE-037): the value as the member sees it,
 * the other main measure, fewer stops, less capital, the fresher oldest price, the terminals.
 */
final class RouteRanking implements Comparator<EvaluatedRoute> {

  private final Comparator<EvaluatedRoute> order;

  /**
   * Prepares the ranking of a search.
   *
   * @param plans tells how old the prices of a route are
   * @param goal what counts
   */
  RouteRanking(@NotNull RoutePlans plans, @NotNull RouteGoal goal) {
    this.order =
        Comparator.comparingLong(
                (EvaluatedRoute route) -> -goal.shown(route.profit(), route.seconds()))
            .thenComparing(otherMeasure(goal))
            .thenComparingInt(route -> route.order().size())
            .thenComparingLong(EvaluatedRoute::capital)
            .thenComparing(plans::oldestPrice, Comparator.nullsFirst(Comparator.reverseOrder()))
            .thenComparing(EvaluatedRoute::order);
  }

  @NotNull
  private static Comparator<EvaluatedRoute> otherMeasure(@NotNull RouteGoal goal) {
    return switch (goal.objective()) {
      case MAX_PROFIT, PROFIT_PER_HOUR -> Comparator.comparingDouble(EvaluatedRoute::seconds);
      case FASTEST -> Comparator.comparingLong(EvaluatedRoute::profit).reversed();
    };
  }

  @Override
  public int compare(@NotNull EvaluatedRoute first, @NotNull EvaluatedRoute second) {
    return order.compare(first, second);
  }
}
