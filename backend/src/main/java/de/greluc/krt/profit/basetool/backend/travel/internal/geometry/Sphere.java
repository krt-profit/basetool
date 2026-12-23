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

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The sphere around a starmap object no quantum jump may cross (REQ-TRADE-012).
 *
 * @param objectId the object
 * @param centre the object's position
 * @param radius the radius in metres, above zero
 */
public record Sphere(@NotNull UUID objectId, @NotNull StarmapPosition centre, double radius) {

  /**
   * Whether a place lies inside, the surface left out.
   *
   * @param place the place
   * @return {@code true} when it is nearer to the centre than the radius
   */
  boolean contains(@NotNull StarmapPosition place) {
    return centre.distanceTo(place) < radius;
  }

  /**
   * Whether a jump line crosses the sphere; one that only touches it does not.
   *
   * @param from where the line starts
   * @param to where it ends
   * @return {@code true} when a point of the line lies inside
   */
  boolean blocks(@NotNull StarmapPosition from, @NotNull StarmapPosition to) {
    double dx = to.x() - from.x();
    double dy = to.y() - from.y();
    double dz = to.z() - from.z();
    double lengthSquared = dx * dx + dy * dy + dz * dz;
    if (lengthSquared == 0) {
      return contains(from);
    }
    double alongLine =
        ((centre.x() - from.x()) * dx + (centre.y() - from.y()) * dy + (centre.z() - from.z()) * dz)
            / lengthSquared;
    double nearest = Math.clamp(alongLine, 0.0, 1.0);
    return contains(
        new StarmapPosition(
            from.x() + nearest * dx, from.y() + nearest * dy, from.z() + nearest * dz));
  }
}
