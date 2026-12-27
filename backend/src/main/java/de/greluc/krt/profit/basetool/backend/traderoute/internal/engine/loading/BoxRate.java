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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading;

import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What an automatic loading job takes or costs: a base and a value for each box.
 *
 * @param base the value of every job
 * @param perBox the value of a box by its size in SCU, never empty
 */
public record BoxRate(double base, @NotNull @Unmodifiable Map<Integer, Double> perBox) {

  /**
   * Copies the map.
   *
   * @throws IllegalArgumentException when it is empty
   */
  public BoxRate {
    perBox = Map.copyOf(perBox);
    if (perBox.isEmpty()) {
      throw new IllegalArgumentException("A rate needs the value of at least one box size");
    }
  }

  /**
   * Lays the values out for some sizes. A size without a value takes the next larger one's, the
   * largest one's above all.
   *
   * @param sizes the sizes
   * @return the value of a box per size index
   */
  double @NotNull [] per(@NotNull BoxSizes sizes) {
    TreeMap<Integer, Double> bySize = new TreeMap<>(perBox);
    return IntStream.range(0, sizes.count())
        .mapToDouble(index -> {
          Map.Entry<Integer, Double> value = bySize.ceilingEntry(sizes.size(index));
          return (value == null ? bySize.lastEntry() : value).getValue();
        })
        .toArray();
  }
}
