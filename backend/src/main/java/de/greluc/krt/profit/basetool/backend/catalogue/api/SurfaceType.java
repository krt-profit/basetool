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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Locale;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** How the starmap draws the surface of a planet or moon shown large (REQ-P4K-118). */
public enum SurfaceType {

  /** Bare rock, also the look of a body without a surface type. */
  ROCK,

  /** Ice and snow. */
  ICE,

  /** Sand. */
  DESERT,

  /** The cloud bands of a gas giant. */
  GAS,

  /** A city that spans the body. */
  CITY,

  /** Land, water and clouds. */
  TEMPERATE,

  /** Dark rock with glowing cracks. */
  VOLCANIC;

  private static final Set<String> BODIES = Set.of("planet", "moon");

  /**
   * Whether an object of a type has a surface to describe.
   *
   * @param objectType the game's object type, or {@code null}
   * @return {@code true} for a planet or moon
   */
  public static boolean fits(@Nullable String objectType) {
    return objectType != null && BODIES.contains(objectType.toLowerCase(Locale.ROOT));
  }
}
