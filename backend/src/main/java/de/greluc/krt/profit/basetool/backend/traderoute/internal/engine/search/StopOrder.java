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
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The terminals of a route in flying order, by their numbers and without a round trip's return. */
final class StopOrder implements Comparable<StopOrder> {

  static final StopOrder EMPTY = new StopOrder();

  private final int[] stops;

  /**
   * Takes the stops.
   *
   * @param stops the numbers in flying order, each once
   */
  StopOrder(int @NotNull ... stops) {
    this.stops = stops.clone();
  }

  int size() {
    return stops.length;
  }

  int at(int position) {
    return stops[position];
  }

  boolean contains(int stop) {
    for (int other : stops) {
      if (other == stop) {
        return true;
      }
    }
    return false;
  }

  /** Returns the same stops regardless of their order. */
  @NotNull
  StopOrder sorted() {
    return new StopOrder(Arrays.stream(stops).sorted().toArray());
  }

  @NotNull
  StopOrder insert(int position, int stop) {
    int[] longer = new int[stops.length + 1];
    System.arraycopy(stops, 0, longer, 0, position);
    longer[position] = stop;
    System.arraycopy(stops, position, longer, position + 1, stops.length - position);
    return new StopOrder(longer);
  }

  @NotNull
  StopOrder remove(int position) {
    return new StopOrder(
        IntStream.range(0, stops.length).filter(i -> i != position).map(i -> stops[i]).toArray());
  }

  @NotNull
  StopOrder replace(int position, int stop) {
    int[] changed = stops.clone();
    changed[position] = stop;
    return new StopOrder(changed);
  }

  @NotNull
  StopOrder swap(int first, int second) {
    return replace(first, stops[second]).replace(second, stops[first]);
  }

  @Override
  public int compareTo(@NotNull StopOrder other) {
    return Arrays.compare(stops, other.stops);
  }

  @Override
  public boolean equals(@Nullable Object other) {
    return other instanceof StopOrder order && Arrays.equals(stops, order.stops);
  }

  @Override
  public int hashCode() {
    return Arrays.hashCode(stops);
  }
}
