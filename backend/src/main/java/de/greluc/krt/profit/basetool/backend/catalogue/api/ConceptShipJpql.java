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
 * The JPQL form of {@link ConceptShips#isConceptShip(ShipType)} for queries of other modules
 * (REQ-P4K-081). The fragment is a compile-time constant, so a {@code @Query} concatenates it, and
 * a subquery with an alias of its own, so it names nothing of the query around it.
 */
public final class ConceptShipJpql {

  /** The JPQL path of the {@link ConceptOverride} constants. */
  private static final String OVERRIDE =
      " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.";

  /**
   * The ids of every concept ship type, as a parenthesised subquery a query writes after {@code IN}
   * or {@code NOT IN}: the override {@link ConceptOverride#CONCEPT_SHIP}, or {@link
   * ConceptOverride#AUTOMATIC} on a type the sources mark ({@link
   * ConceptShips#sourcesMark(ShipType)}).
   */
  public static final String CONCEPT_SHIP_TYPE_IDS =
      " (SELECT conceptType.id FROM ShipType conceptType WHERE conceptType.conceptOverride ="
          + OVERRIDE
          + "CONCEPT_SHIP OR (conceptType.conceptOverride ="
          + OVERRIDE
          + "AUTOMATIC AND ((conceptType.loanerMatrixGrants = true"
          + " AND conceptType.p4kUuid IS NULL) OR conceptType.rsiPledgeListed = true))) ";

  /** Non-instantiable constant holder. */
  private ConceptShipJpql() {}
}
