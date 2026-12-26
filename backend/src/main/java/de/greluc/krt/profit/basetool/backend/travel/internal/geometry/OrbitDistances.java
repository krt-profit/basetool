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

import de.greluc.krt.profit.basetool.backend.catalogue.api.OrbitDistanceFacts;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** UEX's distances between orbits, which stand in for a missing position (REQ-TRADE-010). */
final class OrbitDistances {

  private static final double METRES_PER_GM = 1e9;

  private final Map<Way, Double> metres;

  /**
   * Indexes the distances.
   *
   * @param distances the distances UEX lists
   */
  OrbitDistances(@NotNull List<OrbitDistanceFacts> distances) {
    metres =
        distances.stream()
            .collect(
                Collectors.toMap(
                    distance -> new Way(distance.originOrbitId(), distance.destinationOrbitId()),
                    distance -> distance.distanceGm() * METRES_PER_GM));
  }

  /**
   * Finds the distance from one orbit to another.
   *
   * @param from the orbit it starts from, or {@code null} when unknown
   * @param to the orbit it leads to, or {@code null} when unknown
   * @return the distance in metres, zero within one orbit, or {@code null} when UEX lists none
   */
  @Nullable
  Double metresBetween(@Nullable UUID from, @Nullable UUID to) {
    if (from == null || to == null) {
      return null;
    }
    return from.equals(to) ? Double.valueOf(0) : metres.get(new Way(from, to));
  }

  /**
   * A direction between two orbits.
   *
   * @param from the orbit it starts from
   * @param to the orbit it leads to
   */
  private record Way(@NotNull UUID from, @NotNull UUID to) {}
}
