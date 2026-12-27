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

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/** The box sizes a job may use. A box of one SCU always exists, so every whole amount fits. */
final class BoxSizes {

  private final int[] largestFirst;

  /**
   * Takes the sizes.
   *
   * @param sizes the sizes in SCU, in any order
   */
  BoxSizes(@NotNull List<Integer> sizes) {
    largestFirst =
        Stream.concat(sizes.stream(), Stream.of(1))
            .distinct()
            .sorted(Comparator.reverseOrder())
            .mapToInt(Integer::intValue)
            .toArray();
  }

  int count() {
    return largestFirst.length;
  }

  int size(int index) {
    return largestFirst[index];
  }

  /**
   * Packs one commodity, the largest boxes first. Commodities share no box, so each is packed on
   * its own.
   *
   * @param scu how much there is
   * @param boxes the number of boxes per size index, to which the new ones are added
   */
  void pack(int scu, int @NotNull [] boxes) {
    int left = scu;
    for (int index = 0; index < largestFirst.length; index++) {
      boxes[index] += left / largestFirst[index];
      left %= largestFirst[index];
    }
  }

  @NotNull
  BoxMix mix(int @NotNull [] boxes) {
    Map<Integer, Integer> bySize = new TreeMap<>();
    for (int index = 0; index < largestFirst.length; index++) {
      if (boxes[index] > 0) {
        bySize.put(largestFirst[index], boxes[index]);
      }
    }
    return new BoxMix(bySize);
  }
}
