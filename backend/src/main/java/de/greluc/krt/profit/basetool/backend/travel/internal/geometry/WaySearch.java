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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** What a search for the way between two ends comes to: the ways or what is missing for one. */
sealed interface WaySearch {

  /**
   * At least one way is known.
   *
   * @param ways the ways, never empty: the best one, then those only some ship is faster on
   */
  record Found(@NotNull @Unmodifiable List<LegPath> ways) implements WaySearch {

    /**
     * Wraps a single way.
     *
     * @param way the way
     * @return the result
     */
    @NotNull
    static Found of(@NotNull LegPath way) {
      return new Found(List.of(way));
    }

    /**
     * Returns the way to take.
     *
     * @return the best way
     */
    @NotNull
    LegPath best() {
      return ways.getFirst();
    }
  }

  /**
   * No way is known.
   *
   * @param gap what is missing
   */
  record Blocked(@NotNull TravelGap gap) implements WaySearch {}
}
