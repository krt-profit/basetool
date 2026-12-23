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

/** What a starmap object is to the travel model (REQ-TRADE-010). */
public enum TravelObjectKind {

  /** A star system as a whole. */
  STAR_SYSTEM,

  /** The star of a system. */
  STAR,

  /** A planet. */
  PLANET,

  /** A moon. */
  MOON,

  /** An outpost, a landing zone or a point of interest, which may stand on a body's surface. */
  GROUND_PLACE,

  /** A man-made object in space, for example a station. */
  STATION,

  /** Any other object, for example a jump point or an asteroid. */
  OTHER;

  /**
   * Whether objects of this kind have a surface a place can stand on.
   *
   * @return {@code true} for a planet and a moon
   */
  public boolean isBody() {
    return switch (this) {
      case PLANET, MOON -> true;
      case STAR_SYSTEM, STAR, GROUND_PLACE, STATION, OTHER -> false;
    };
  }
}
