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

/**
 * A state of a pair the tab „Paare" flags; the constant names are the backend's (REQ-HANGAR-038).
 */
public enum LoanerPairFlag {

  /** „Artikel deckt ab · Eintrag kann weg". */
  COVERED_BY_ARTICLE,

  /** „Greift nicht mehr · Eintrag kann weg". */
  NO_LONGER_APPLIES,

  /** „Greift nach der wartenden Revision nicht mehr". */
  NO_LONGER_APPLIES_AFTER_WAITING,

  /** „Ruht · Typ nicht flugbereit". */
  LOANER_NOT_FLIGHT_READY,

  /** „Ruht · kein Konzeptschiff". */
  GRANTING_NOT_CONCEPT_SHIP
}
