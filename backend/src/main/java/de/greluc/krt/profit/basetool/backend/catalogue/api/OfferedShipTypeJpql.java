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
 * The JPQL forms of {@link OfferedShipTypes#isOffered(ShipType)}, {@link
 * OfferedShipTypes#isHoldable(ShipType)} and {@link ConceptShips#isConceptShip(ShipType)}
 * (REQ-P4K-080, REQ-P4K-081). The fragments are compile-time constants, so a {@code @Query}
 * concatenates them. With no source marking a concept ship ({@link
 * ConceptShips#sourcesMark(ShipType)}), only the override {@link ConceptOverride#CONCEPT_SHIP}
 * makes one.
 */
public final class OfferedShipTypeJpql {

  /**
   * The ship type aliased {@code s} is listed by the P4K, neither hidden nor retired, and no
   * concept ship.
   */
  public static final String OFFERED_SHIP =
      " s.hidden = false AND s.p4kUuid IS NOT NULL AND s.p4kDeletedAt IS NULL"
          + " AND s.p4kHiddenAt IS NULL AND s.conceptOverride <>"
          + " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.CONCEPT_SHIP ";

  /**
   * The ship type aliased {@code s} is not hidden and is a concept ship, or listed by the P4K and
   * not retired.
   */
  public static final String HOLDABLE_SHIP =
      " s.hidden = false AND (s.conceptOverride ="
          + " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.CONCEPT_SHIP"
          + " OR (s.p4kUuid IS NOT NULL AND s.p4kDeletedAt IS NULL AND s.p4kHiddenAt IS NULL)) ";

  /**
   * A subquery of the ids of every concept ship type; its own alias {@code cst} keeps it apart from
   * the enclosing query's aliases, so a bulk update can use it too.
   */
  public static final String CONCEPT_SHIP_TYPE_IDS =
      " (SELECT cst.id FROM ShipType cst WHERE cst.conceptOverride ="
          + " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.CONCEPT_SHIP) ";

  /** Non-instantiable constant holder. */
  private OfferedShipTypeJpql() {}
}
