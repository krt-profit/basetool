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

package de.greluc.krt.profit.basetool.backend.travel.api;

import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** The way from one place to another. */
public sealed interface TravelLeg {

  /**
   * A leg whose path is known.
   *
   * @param path the points in flying order, a single one when both ends are the same place
   * @param sections the way between each two points, one less than the points
   * @param straightMetres the straight line between the ends in metres, or {@code null} when their
   *     positions do not tell it
   * @param seconds the travel time of the slowest ship in seconds, or {@code null} without a ship
   * @param estimates why the leg is an estimate, empty when it is none
   * @param detour how it differs from the leg without a closure, or {@code null} when that leg
   *     would take no closed tunnel
   */
  record Known(
      @NotNull @Unmodifiable List<PathPoint> path,
      @NotNull @Unmodifiable List<PathSection> sections,
      @Nullable Double straightMetres,
      @Nullable Double seconds,
      @NotNull @Unmodifiable Set<TravelEstimate> estimates,
      @Nullable Detour detour)
      implements TravelLeg {

    /**
     * Copies the collections.
     *
     * @throws IllegalArgumentException when the sections do not join the points
     */
    public Known {
      path = List.copyOf(path);
      sections = List.copyOf(sections);
      estimates = Set.copyOf(estimates);
      if (path.size() != sections.size() + 1) {
        throw new IllegalArgumentException("A path has one section between each two points");
      }
    }

    /**
     * Adds up the sections.
     *
     * @return the flown distance in metres
     */
    public double metres() {
      return sections.stream().mapToDouble(PathSection::metres).sum();
    }
  }

  /**
   * A leg whose distance nothing tells.
   *
   * @param from where it starts
   * @param to where it leads
   * @param gap what is missing
   */
  record Unknown(@NotNull PathPoint from, @NotNull PathPoint to, @NotNull TravelGap gap)
      implements TravelLeg {}

  /**
   * A leg that cannot be flown because of what is closed.
   *
   * @param from where it starts
   * @param to where it leads
   * @param reasons why an end is no stop, else what closes the ways that take the fewest closed
   *     tunnels; never empty
   */
  record Unreachable(
      @NotNull PathPoint from,
      @NotNull PathPoint to,
      @NotNull @Unmodifiable Set<ClosureReason> reasons)
      implements TravelLeg {

    /** Copies the reasons. */
    public Unreachable {
      reasons = Set.copyOf(reasons);
    }
  }
}
