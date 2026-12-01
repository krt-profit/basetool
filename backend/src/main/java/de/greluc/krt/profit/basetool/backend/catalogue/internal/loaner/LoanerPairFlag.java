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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

/**
 * A state of a pair the tab „Paare" flags for an administrator to look at (REQ-HANGAR-038). The
 * system never clears an override itself.
 */
public enum LoanerPairFlag {

  /** A *Grant* the applied revision names by now: „Artikel deckt ab · Eintrag kann weg". */
  COVERED_BY_ARTICLE,

  /** A *Do not grant* the applied revision no longer names: „Greift nicht mehr". */
  NO_LONGER_APPLIES,

  /**
   * A *Do not grant* the waiting revision no longer names: „Greift nach der wartenden Revision
   * nicht mehr".
   */
  NO_LONGER_APPLIES_AFTER_WAITING,

  /**
   * A pair in force whose loaner type is no flight-ready game type: „Ruht · Typ nicht flugbereit".
   */
  LOANER_NOT_FLIGHT_READY,

  /** A pair in force whose granting type is no concept ship: „Ruht · kein Konzeptschiff". */
  GRANTING_NOT_CONCEPT_SHIP;

  /**
   * Whether the flag says the pair rests, so it grants nothing.
   *
   * @return {@code true} for the two resting flags
   */
  boolean rests() {
    return this == LOANER_NOT_FLIGHT_READY || this == GRANTING_NOT_CONCEPT_SHIP;
  }
}
