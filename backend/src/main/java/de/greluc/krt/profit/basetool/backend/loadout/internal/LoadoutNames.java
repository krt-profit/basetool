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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

/** Finds a name for a loadout that no other of the ship has (REQ-LOADOUT-039). */
@UtilityClass
class LoadoutNames {

  /**
   * Numbers a name from 2 on until it is free; a long one is cut so that the number fits.
   *
   * @param wished the name the member wants
   * @param taken tells whether a loadout of the ship has a name
   * @return the name, or the first free one with a number
   */
  static @NotNull String free(@NotNull String wished, @NotNull Predicate<String> taken) {
    if (!taken.test(wished)) {
      return wished;
    }
    return IntStream.iterate(2, number -> number + 1)
        .mapToObj(number -> numbered(wished, " (" + number + ")"))
        .filter(taken.negate())
        .findFirst()
        .orElseThrow();
  }

  private static @NotNull String numbered(@NotNull String name, @NotNull String suffix) {
    int end = Math.min(name.length(), LoadoutLimits.MAX_NAME - suffix.length());
    if (end < name.length() && Character.isHighSurrogate(name.charAt(end - 1))) {
      end--;
    }
    return name.substring(0, end).stripTrailing() + suffix;
  }
}
