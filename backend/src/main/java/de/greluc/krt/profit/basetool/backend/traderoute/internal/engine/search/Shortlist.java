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
import java.util.List;
import java.util.TreeSet;
import java.util.function.ToDoubleFunction;
import org.jetbrains.annotations.NotNull;

/**
 * The most promising stop orders of one length, each once. Those that do something at every stop
 * come first, so that one good trade does not fill the list with every detour around it; orders
 * without a value yet come last with the shorter flight first.
 */
final class Shortlist {

  private static final Comparator<Entry> MOST_PROMISING =
      Comparator.comparing(Entry::busy)
          .thenComparingDouble(Entry::score)
          .reversed()
          .thenComparingDouble(entry -> entry.route().seconds())
          .thenComparing(entry -> entry.route().order());

  private final int width;
  private final ToDoubleFunction<EvaluatedRoute> score;
  private final TreeSet<Entry> entries = new TreeSet<>(MOST_PROMISING);

  /**
   * Starts empty.
   *
   * @param width how many orders to keep
   */
  Shortlist(int width) {
    this(width, EvaluatedRoute::value);
  }

  /**
   * Ranks orders for extension independently of how they rank as answers.
   *
   * @param width how many orders to keep
   * @param score the value to maximise
   */
  Shortlist(int width, @NotNull ToDoubleFunction<EvaluatedRoute> score) {
    this.width = width;
    this.score = score;
  }

  /** Returns the value below which no order is kept. */
  double threshold() {
    return entries.size() < width || !entries.last().busy()
        ? RouteGoal.NO_ANSWER
        : entries.last().score();
  }

  /**
   * Keeps an order when it is promising enough.
   *
   * @param route the order with its cargo
   * @param busy whether it does something at every stop
   */
  void offer(@NotNull EvaluatedRoute route, boolean busy) {
    entries.add(new Entry(route, busy, score.applyAsDouble(route)));
    if (entries.size() > width) {
      entries.pollLast();
    }
  }

  @NotNull
  List<EvaluatedRoute> inOrder() {
    return entries.stream().map(Entry::route).toList();
  }

  private record Entry(@NotNull EvaluatedRoute route, boolean busy, double score) {}
}
