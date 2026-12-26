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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What stands in the way and what lies along the way in one star system.
 *
 * @param obstacles the spheres no jump may cross
 * @param waypoints the objects a jump may go over
 */
public record SystemSpace(
    @NotNull @Unmodifiable List<Sphere> obstacles,
    @NotNull @Unmodifiable List<Waypoint> waypoints) {

  /** A system without an obstacle and without a waypoint. */
  static final SystemSpace EMPTY = new SystemSpace(List.of(), List.of());

  /**
   * Leaves out the waypoints no jump can reach because they lie inside an obstacle.
   *
   * @param obstacles the spheres no jump may cross
   * @param waypoints the objects a jump may go over by the game's flags
   * @return the space
   */
  @NotNull
  static SystemSpace of(@NotNull List<Sphere> obstacles, @NotNull List<Waypoint> waypoints) {
    return new SystemSpace(
        obstacles,
        waypoints.stream()
            .filter(waypoint ->
                obstacles.stream().noneMatch(sphere -> sphere.contains(waypoint.position())))
            .toList());
  }

  /** Copies the lists. */
  public SystemSpace {
    obstacles = List.copyOf(obstacles);
    waypoints = List.copyOf(waypoints);
  }
}
