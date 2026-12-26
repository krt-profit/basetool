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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the body each object of one star system belongs to (REQ-MAP-011): a moon to the nearest
 * planet, a place to the nearest planet or moon within reach. A star, a planet and a Lagrange point
 * stand free.
 */
final class BodyGroups {

  /** The drawn planets of the system. */
  private final List<MapObjectFacts> planets;

  /** The drawn planets and moons of the system. */
  private final List<MapObjectFacts> planetsAndMoons;

  /** How far a place may lie from a body's centre to belong to it, in metres. */
  private final double reach;

  /**
   * Picks the bodies out of a system's drawn objects.
   *
   * @param drawn the drawn objects of one system
   * @param reach how far a place may lie from a body's centre to belong to it, in metres
   */
  BodyGroups(@NotNull List<MapObjectFacts> drawn, double reach) {
    this.planets =
        drawn.stream().filter(o -> CelestialBody.of(o.type()) == CelestialBody.PLANET).toList();
    this.planetsAndMoons =
        drawn.stream()
            .filter(o -> {
              CelestialBody body = CelestialBody.of(o.type());
              return body == CelestialBody.PLANET || body == CelestialBody.MOON;
            })
            .toList();
    this.reach = reach;
  }

  /**
   * Finds the body of an object.
   *
   * @param object an object of the system
   * @param kind its kind
   * @return the planet or moon, or {@code null} when the object stands free or has no position
   */
  @Nullable
  UUID bodyOf(@NotNull MapObjectFacts object, @NotNull MapObjectKind kind) {
    StarmapPosition position = object.position();
    if (position == null || kind == MapObjectKind.LAGRANGE_POINT) {
      return null;
    }
    CelestialBody body = CelestialBody.of(object.type());
    if (body == null) {
      return nearest(planetsAndMoons, position, reach);
    }
    return body == CelestialBody.MOON ? nearest(planets, position, Double.POSITIVE_INFINITY) : null;
  }

  @Nullable
  private static UUID nearest(
      @NotNull List<MapObjectFacts> bodies, @NotNull StarmapPosition position, double reach) {
    return bodies.stream()
        .filter(body -> distance(body.position(), position) <= reach)
        .min(
            Comparator.<MapObjectFacts>comparingDouble(body -> distance(body.position(), position))
                .thenComparing(MapObjectFacts::id))
        .map(MapObjectFacts::id)
        .orElse(null);
  }

  private static double distance(@Nullable StarmapPosition a, @NotNull StarmapPosition b) {
    return a == null
        ? Double.POSITIVE_INFINITY
        : Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
  }
}
