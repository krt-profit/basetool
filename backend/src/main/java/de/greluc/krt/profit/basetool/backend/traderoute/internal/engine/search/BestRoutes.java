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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The best routes found so far, only so many of them with the same set of terminals. */
final class BestRoutes {

  private final int capacity;
  private final int perTerminals;
  private final Comparator<EvaluatedRoute> ranking;
  private final List<EvaluatedRoute> routes = new ArrayList<>();

  /**
   * Starts empty.
   *
   * @param capacity how many routes to keep
   * @param perTerminals how many of them may have the same set of terminals
   * @param ranking which route is better
   */
  BestRoutes(int capacity, int perTerminals, @NotNull Comparator<EvaluatedRoute> ranking) {
    this.capacity = capacity;
    this.perTerminals = perTerminals;
    this.ranking = ranking;
  }

  /**
   * Keeps each stop order at most once among the best routes.
   *
   * @param route the route
   */
  void offer(@NotNull EvaluatedRoute route) {
    if (routes.size() == capacity && ranking.compare(route, routes.getLast()) >= 0) {
      return;
    }
    StopOrder terminals = route.order().sorted();
    List<EvaluatedRoute> alike =
        routes.stream().filter(other -> other.order().sorted().equals(terminals)).toList();
    if (alike.stream().anyMatch(other -> other.order().equals(route.order()))) {
      return;
    }
    if (alike.size() == perTerminals) {
      if (ranking.compare(route, alike.getLast()) >= 0) {
        return;
      }
      routes.remove(alike.getLast());
    }
    routes.add(route);
    routes.sort(ranking);
    if (routes.size() > capacity) {
      routes.removeLast();
    }
  }

  /** Whether the search still needs its first answer. */
  boolean isEmpty() {
    return routes.isEmpty();
  }

  /** Whether a route would become the first choice. */
  boolean improvedBy(@NotNull EvaluatedRoute route) {
    return routes.isEmpty() || ranking.compare(route, routes.getFirst()) < 0;
  }

  /** Returns the value of the last route kept, or no value at all while there is room. */
  double threshold() {
    return routes.size() < capacity ? RouteGoal.NO_ANSWER : routes.getLast().value();
  }

  @NotNull
  @Unmodifiable
  List<EvaluatedRoute> inOrder() {
    return List.copyOf(routes);
  }
}
