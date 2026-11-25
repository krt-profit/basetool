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

/** An administrator's concept-ship override of a ship type (REQ-P4K-081, ADR-0412). */
public enum ConceptOverride {

  /** The sources decide whether the type is a concept ship. */
  AUTOMATIC,

  /** The type is a concept ship, whatever the sources say, a P4K GUID included. */
  CONCEPT_SHIP,

  /** The type is never a concept ship, whatever the sources say. */
  FLIGHT_READY;

  /**
   * Whether the type is a concept ship under this override.
   *
   * @param sourcesMark whether the sources mark the type a concept ship
   * @return the sources' verdict on {@link #AUTOMATIC}, else the forced one
   */
  public boolean resolve(boolean sourcesMark) {
    return switch (this) {
      case AUTOMATIC -> sourcesMark;
      case CONCEPT_SHIP -> true;
      case FLIGHT_READY -> false;
    };
  }

  /**
   * Whether this override forces a verdict the sources do not give.
   *
   * @param sourcesMark whether the sources mark the type a concept ship
   * @return {@code true} when the override is not {@link #AUTOMATIC} and disagrees with the sources
   */
  public boolean contradicts(boolean sourcesMark) {
    return resolve(sourcesMark) != sourcesMark;
  }
}
