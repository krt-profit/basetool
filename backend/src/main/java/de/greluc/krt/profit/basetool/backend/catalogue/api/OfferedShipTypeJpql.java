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
 * The JPQL forms of {@link OfferedShipTypes#isOffered(ShipType)} and {@link
 * OfferedShipTypes#isHoldable(ShipType)} (REQ-P4K-080, REQ-P4K-081). The fragments are compile-time
 * constants, so a {@code @Query} concatenates them; they name the alias {@code s}. A type with a
 * P4K GUID is a concept ship through the override {@link ConceptOverride#CONCEPT_SHIP} or the
 * pledge dataset, since the loaner matrix marks only types without one ({@link
 * ConceptShips#sourcesMark(ShipType)});
 * {@link ConceptShipJpql#CONCEPT_SHIP_TYPE_IDS} is the concept mark's own form.
 */
public final class OfferedShipTypeJpql {

  /**
   * The ship type aliased {@code s} is listed by the P4K, neither hidden nor retired, and no
   * concept ship.
   */
  public static final String OFFERED_SHIP =
      " s.hidden = false AND s.p4kUuid IS NOT NULL AND s.p4kDeletedAt IS NULL"
          + " AND s.p4kHiddenAt IS NULL AND (s.conceptOverride ="
          + " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.FLIGHT_READY"
          + " OR (s.conceptOverride ="
          + " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.AUTOMATIC"
          + " AND s.rsiPledgeListed = false)) ";

  /**
   * The ship type aliased {@code s} is not hidden and is a concept ship, or listed by the P4K and
   * not retired.
   */
  public static final String HOLDABLE_SHIP =
      " s.hidden = false AND (s.conceptOverride ="
          + " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.CONCEPT_SHIP"
          + " OR (s.conceptOverride ="
          + " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.AUTOMATIC"
          + " AND ((s.loanerMatrixGrants = true AND s.p4kUuid IS NULL) OR s.rsiPledgeListed = true))"
          + " OR (s.p4kUuid IS NOT NULL AND s.p4kDeletedAt IS NULL AND s.p4kHiddenAt IS NULL)) ";

  /** Non-instantiable constant holder. */
  private OfferedShipTypeJpql() {}
}
