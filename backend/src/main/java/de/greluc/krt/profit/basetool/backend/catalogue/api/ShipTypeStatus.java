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

/**
 * The status every ship type carries, which its chip shows (REQ-P4K-081); {@link
 * ConceptShips#typeStatus(ShipType)} gives it. Neither the hide toggle nor a P4K retirement changes
 * it.
 */
public enum ShipTypeStatus {

  /** The game files list the type and it is no concept ship. */
  FLIGHT_READY,

  /** The type is a concept ship whose production stage the pledge dataset does not give. */
  CONCEPT_SHIP,

  /** The type is a concept ship RSI shows as a concept (REQ-P4K-083). */
  IN_CONCEPT,

  /** The type is a concept ship RSI shows as in production (REQ-P4K-083). */
  IN_PRODUCTION,

  /** The type holds no P4K GUID and is no concept ship. */
  NOT_IN_GAME;

  /**
   * Whether a type of this status is a concept ship, which members may hold but missions never fly.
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
