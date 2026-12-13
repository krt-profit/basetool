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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

/** The status a ship type's chip shows; the constant names are the backend's (REQ-P4K-081). */
public enum ShipTypeStatus {

  /** The game files list the type and it is no concept ship; it carries no chip. */
  FLIGHT_READY,

  /** The type is a concept ship whose production stage the pledge dataset does not give. */
  CONCEPT_SHIP,

  /** The type is a concept ship RSI shows as a concept (REQ-P4K-086). */
  IN_CONCEPT,

  /** The type is a concept ship RSI shows as in production (REQ-P4K-086). */
  IN_PRODUCTION,

  /** The type holds no P4K GUID and is no concept ship. */
  NOT_IN_GAME;

  /**
   * Whether a type of this status is a concept ship: held, always pledged, never flown.
   *
   * @return {@code true} for {@link #CONCEPT_SHIP}, {@link #IN_CONCEPT} and {@link #IN_PRODUCTION}
   */
  public boolean isConceptShip() {
    return switch (this) {
      case CONCEPT_SHIP, IN_CONCEPT, IN_PRODUCTION -> true;
      case FLIGHT_READY, NOT_IN_GAME -> false;
    };
  }
}
