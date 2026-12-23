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

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The celestial bodies of the starmap, by the game's object type. */
@RequiredArgsConstructor
public enum CelestialBody {

  /** The star of a system. */
  STAR("Star"),

  /** A planet. */
  PLANET("Planet"),

  /** A moon. */
  MOON("Moon");

  /** The game's object type. */
  @NotNull private final String type;

  /**
   * Finds the body an object type names.
   *
   * @param type the game's object type, or {@code null}
   * @return the body, or {@code null} for any other type
   */
  @Nullable
  static CelestialBody of(@Nullable String type) {
    for (CelestialBody body : values()) {
      if (body.type.equalsIgnoreCase(type)) {
        return body;
      }
    }
    return null;
  }
}
