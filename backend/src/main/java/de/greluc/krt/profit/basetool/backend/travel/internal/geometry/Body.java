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
 * A planet or moon with a surface places stand on.
 *
 * @param objectId the starmap object
 * @param centre the body's centre
 * @param reach the distance in metres from the centre within which a ground place stands on it
 */
record Body(@NotNull UUID objectId, @NotNull StarmapPosition centre, double reach) {

  /**
   * Measures the way over the surface between two places (REQ-TRADE-010). Its radius is the mean
   * distance of the places from the centre.
   *
   * @param from the one place
   * @param to the other place
   * @return the length of the arc in metres
   */
  double arcMetres(@NotNull StarmapPosition from, @NotNull StarmapPosition to) {
    double ax = from.x() - centre.x();
    double ay = from.y() - centre.y();
    double az = from.z() - centre.z();
    double bx = to.x() - centre.x();
    double by = to.y() - centre.y();
    double bz = to.z() - centre.z();
    double dot = ax * bx + ay * by + az * bz;
    double cx = ay * bz - az * by;
    double cy = az * bx - ax * bz;
    double cz = ax * by - ay * bx;
    double angle = Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz), dot);
    return angle * (centre.distanceTo(from) + centre.distanceTo(to)) / 2;
  }
}
