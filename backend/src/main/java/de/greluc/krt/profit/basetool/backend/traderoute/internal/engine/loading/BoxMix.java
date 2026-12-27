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

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How many boxes of which size a job moves.
 *
 * @param boxes the number of boxes by their size in SCU, the smallest size first
 */
public record BoxMix(@NotNull @Unmodifiable Map<Integer, Integer> boxes) {

  /** Copies the map. */
  public BoxMix {
    boxes = Collections.unmodifiableMap(new TreeMap<>(boxes));
  }

  /**
   * Counts the boxes.
   *
   * @return their number
   */
  public int count() {
    return boxes.values().stream().mapToInt(Integer::intValue).sum();
  }
}
