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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Which stops a route must have, and how it may change without breaking that (REQ-TRADE-020). */
final class StopRules {

  /** The fewest stops of a route. */
  static final int SMALLEST_ROUTE = 2;

  private static final int NONE = -1;

  private final int maxStops;
  private final int stopCount;
  private final int end;

  /** The position a stop has to have, by its number, or {@link #NONE}. */
  private final int[] positions;

  private final List<Integer> required;

  /** Whether every order of the required stops will do. */
  private final boolean free;

  /**
   * Reads the rules of a request.
   *
   * @param query the request
   * @param market the terminals, among them every named one
   */
  StopRules(@NotNull RouteQuery query, @NotNull RouteMarket market) {
    this.maxStops = query.maxStops();
    this.stopCount = market.stops().size();
    this.positions = new int[stopCount];
    Arrays.fill(positions, NONE);
    query
        .pinnedPositions()
        .forEach((terminal, position) -> positions[market.numberOf(terminal)] = position);
    if (query.startTerminalId() != null) {
      positions[market.numberOf(query.startTerminalId())] = 0;
    }
    this.end = query.endTerminalId() == null ? NONE : market.numberOf(query.endTerminalId());
    this.required =
        query.namedTerminalIds().stream()
            .map(market::numberOf)
            .sorted(
                Comparator.comparing((Integer stop) -> positions[stop] == NONE)
                    .thenComparing(Comparator.naturalOrder()))
            .toList();
    this.free = end == NONE && Arrays.stream(positions).allMatch(position -> position == NONE);
  }

  /** Returns the stops every route has, first those with a given position. */
  @NotNull
  @Unmodifiable
  List<Integer> required() {
    return required;
  }

  /** Whether an order has every stop it must have, each where it must be. */
  boolean allows(@NotNull StopOrder order) {
    return canBecomeAllowed(order)
        && IntStream.range(0, order.size())
            .allMatch(at -> positions[order.at(at)] == NONE || positions[order.at(at)] == at)
        && required.stream().allMatch(order::contains);
  }

  /**
   * Whether further stops can still bring every stop to its place. A stop moves back by those
   * inserted before it, which move the stops after it as far.
   */
  private boolean canBecomeAllowed(@NotNull StopOrder order) {
    if (free) {
      return true;
    }
    int missingBefore = 0;
    for (int at = 0; at < order.size(); at++) {
      int stop = order.at(at);
      if (stop == end && at != order.size() - 1) {
        return false;
      }
      if (positions[stop] != NONE) {
        int missing = positions[stop] - at;
        if (missing < missingBefore) {
          return false;
        }
        missingBefore = missing;
      }
    }
    return missingBefore == 0 || missingBefore <= maxStops - order.size();
  }

  /**
   * Lists the orders with one more stop, at every position it may take.
   *
   * @param order the order
   * @param stop the new stop
   * @param longer takes the orders
   */
  void insert(@NotNull StopOrder order, int stop, @NotNull Consumer<StopOrder> longer) {
    for (int position = 0; position <= order.size(); position++) {
      offer(order.insert(position, stop), longer);
    }
  }

  /**
   * Lists the orders with two more stops in a row, wherever they may be.
   *
   * @param order the order
   * @param pair the new stops
   * @param longer takes the orders
   */
  void insertPair(
      @NotNull StopOrder order, @NotNull StopOrder pair, @NotNull Consumer<StopOrder> longer) {
    if (order.contains(pair.at(0)) || order.contains(pair.at(1))) {
      return;
    }
    for (int position = 0; position <= order.size(); position++) {
      offer(order.insert(position, pair.at(1)).insert(position, pair.at(0)), longer);
    }
  }

  private void offer(@NotNull StopOrder order, @NotNull Consumer<StopOrder> longer) {
    if (canBecomeAllowed(order)) {
      longer.accept(order);
    }
  }

  /**
   * Lists the orders with one more stop out of all that are not in it yet.
   *
   * @param order the order
   * @param longer takes the orders
   */
  void insertAny(@NotNull StopOrder order, @NotNull Consumer<StopOrder> longer) {
    IntStream.range(0, stopCount)
        .filter(stop -> !order.contains(stop))
        .forEach(stop -> insert(order, stop, longer));
  }

  /**
   * Lists the orders one step away: a stop removed, replaced, moved or swapped with another, or
   * added while there is room.
   *
   * @param order the order
   * @param maxStops the most stops
   * @return the orders that keep the rules
   */
  @NotNull
  List<StopOrder> neighbours(@NotNull StopOrder order, int maxStops) {
    List<StopOrder> neighbours = new ArrayList<>();
    Consumer<StopOrder> allowed =
        changed -> {
          if (allows(changed)) {
            neighbours.add(changed);
          }
        };
    if (order.size() < maxStops) {
      insertAny(order, allowed);
    }
    for (int position = 0; position < order.size(); position++) {
      StopOrder without = order.remove(position);
      int moved = order.at(position);
      if (without.size() >= SMALLEST_ROUTE) {
        allowed.accept(without);
      }
      for (int target = 0; target <= without.size(); target++) {
        if (target != position) {
          allowed.accept(without.insert(target, moved));
        }
      }
      for (int other = position + 2; other < order.size(); other++) {
        allowed.accept(order.swap(position, other));
      }
      for (int stop = 0; stop < stopCount; stop++) {
        if (!order.contains(stop)) {
          allowed.accept(order.replace(position, stop));
        }
      }
    }
    return neighbours;
  }
}
