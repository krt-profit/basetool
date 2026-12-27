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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.Collection;
import org.jetbrains.annotations.NotNull;

/**
 * How many loadouts a ship change concerns.
 *
 * @param loadouts the loadouts of the ships
 * @param activeMarks the active marks the change removed
 * @param shares the shares by code the change ended
 */
public record ShipLoadoutCount(long loadouts, long activeMarks, long shares) {

  /** A change that concerns no loadout. */
  public static final ShipLoadoutCount NONE = new ShipLoadoutCount(0, 0, 0);

  /**
   * Adds up the counts of several ships.
   *
   * @param counts the count of each ship
   * @return their sum
   */
  public static @NotNull ShipLoadoutCount total(@NotNull Collection<ShipLoadoutCount> counts) {
    return counts.stream()
        .reduce(
            NONE,
            (sum, count) ->
                new ShipLoadoutCount(
                    sum.loadouts + count.loadouts,
                    sum.activeMarks + count.activeMarks,
                    sum.shares + count.shares));
  }
}
