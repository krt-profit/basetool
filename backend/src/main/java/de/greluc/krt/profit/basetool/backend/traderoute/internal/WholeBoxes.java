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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RoutePacking;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/** Bounds on whole boxes in the reported sizes (REQ-TRADE-015). */
final class WholeBoxes {
  private WholeBoxes() {}

  /** The greatest reachable volume up to the limit, with as many boxes of each size as needed. */
  static int upTo(int limit, @NotNull Set<Integer> sizes) {
    if (sizes.isEmpty() || limit <= 0) {
      return 0;
    }
    int smallest = Collections.min(sizes);
    if (smallest > limit || sizes.size() == 1) {
      return limit - limit % smallest;
    }
    if (limit % smallest == 0) {
      return limit;
    }
    // The lightest sum per residue suffices since the smallest box can fill every further step.
    int[] first = new int[smallest];
    Arrays.fill(first, Integer.MAX_VALUE);
    first[0] = 0;
    for (int pass = 1; pass < smallest; pass++) {
      boolean changed = false;
      for (int sum : first) {
        if (sum == Integer.MAX_VALUE) {
          continue;
        }
        for (int size : sizes) {
          int next = sum + size;
          int residue = next % smallest;
          if (next < first[residue]) {
            first[residue] = next;
            changed = true;
          }
        }
      }
      if (!changed) {
        break;
      }
    }
    int best = 0;
    for (int sum : first) {
      if (sum <= limit) {
        best = Math.max(best, limit - (limit - sum) % smallest);
      }
    }
    return best;
  }

  /** An upper bound that lets each freight grid choose its own box mix. */
  static int space(@NotNull List<RoutePacking.Grid> grids, @NotNull Set<Integer> sizes) {
    int total = 0;
    for (RoutePacking.Grid grid : grids) {
      Set<Integer> admitted = new HashSet<>(sizes);
      admitted.retainAll(grid.sizes());
      total += upTo(grid.capacityScu(), admitted);
    }
    return total;
  }
}
