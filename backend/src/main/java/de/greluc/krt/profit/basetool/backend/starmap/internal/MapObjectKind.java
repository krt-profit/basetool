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
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapStationLink;
import java.util.Arrays;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * The nine kinds of map objects (REQ-MAP-010) in the order of their rules; the first that matches
 * decides.
 */
@RequiredArgsConstructor
public enum MapObjectKind {

  /** A star, planet or moon. */
  CELESTIAL_BODY(true),

  /** A landing zone. */
  LANDING_ZONE(true),

  /** The station at a jump tunnel. */
  GATEWAY(true),

  /** Any other station. */
  STATION(true),

  /** An outpost. */
  OUTPOST(true),

  /** A Lagrange point. */
  LAGRANGE_POINT(true),

  /** An asteroid base. */
  ASTEROID_BASE(false),

  /** Any other man-made object. */
  INSTALLATION(false),

  /** A point of interest, a navigation point or an object of any other type. */
  SPECIAL_SITE(false);

  /** Whether the kind is switched on before a member chooses. */
  private final boolean onAtFirst;

  /**
   * Finds the kind of an object.
   *
   * @param facts the object
   * @return its kind
   */
  @NotNull
  static MapObjectKind of(@NotNull MapObjectFacts facts) {
    return Arrays.stream(values())
        .filter(kind -> kind.matches(facts))
        .findFirst()
        .orElse(SPECIAL_SITE);
  }

  /**
   * Whether an object of this kind shows before a member switches a kind: its kind is on, or it has
   * a UEX link or a storage place.
   *
   * @param facts the object
   * @return {@code true} when the starting state shows it
   */
  boolean showsAtFirst(@NotNull MapObjectFacts facts) {
    return onAtFirst || facts.linked() || facts.storage();
  }

  /**
   * Whether an object is of this kind, given that no kind before it matches.
   *
   * @param facts the object
   * @return {@code true} when the kind's rule holds
   */
  private boolean matches(@NotNull MapObjectFacts facts) {
    return switch (this) {
      case CELESTIAL_BODY -> CelestialBody.of(facts.type()) != null;
      case LANDING_ZONE -> "LandingZone".equals(facts.navIcon());
      case GATEWAY -> facts.station() == MapStationLink.GATEWAY;
      case STATION ->
          "Station".equals(facts.navIcon()) || facts.station() == MapStationLink.STATION;
      case OUTPOST -> typeStartsWith(facts, "outpost");
      case LAGRANGE_POINT -> typeStartsWith(facts, "lagrangepoint");
      case ASTEROID_BASE -> typeStartsWith(facts, "asteroid");
      case INSTALLATION -> typeStartsWith(facts, "manmade");
      case SPECIAL_SITE -> true;
    };
  }

  private static boolean typeStartsWith(@NotNull MapObjectFacts facts, @NotNull String prefix) {
    String type = facts.type();
    return type != null && type.toLowerCase(Locale.ROOT).startsWith(prefix);
  }
}
