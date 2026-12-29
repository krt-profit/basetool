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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * Follows the counter of a ship's active mark over the moves that count as nobody else's: a
 * client's own deletes of the active loadout, and what earlier undos took back (REQ-LXCH-008).
 *
 * @param steps the counter each move left, by the counter it found; the later one is higher
 */
record ExchangeMarkTrail(@NotNull Map<Long, Long> steps) {

  /**
   * Puts the moves together.
   *
   * @param moves the moves; of two that found the same counter the one that led further counts
   * @return the trail
   */
  static @NotNull ExchangeMarkTrail of(@NotNull Stream<Step> moves) {
    Map<Long, Long> steps = new HashMap<>();
    moves.forEach(move -> steps.merge(move.found(), move.left(), Math::max));
    return new ExchangeMarkTrail(steps);
  }

  /**
   * Follows the moves from a counter on.
   *
   * @param counter the counter after a write of the client
   * @return the counter the mark has now, unless somebody else moved it
   */
  long follow(long counter) {
    long end = counter;
    for (Long next = steps.get(end); next != null; next = steps.get(end)) {
      end = next;
    }
    return end;
  }

  /**
   * One move of a mark, which raises its counter.
   *
   * @param found the counter before it
   * @param left the counter after it
   */
  record Step(long found, long left) {}
}
