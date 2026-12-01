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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import org.jetbrains.annotations.NotNull;

/**
 * The loaner-target rule (REQ-HANGAR-027): a loaner text maps only to a flight-ready game type, one
 * that holds a P4K GUID, is not retired and is not a concept ship. Hiding a type does not matter,
 * since hiding governs only the pickers.
 */
public final class LoanerTargets {

  /** Non-instantiable static-helper holder. */
  private LoanerTargets() {}

  /**
   * Whether a ship type may be lent: whether a loaner text may map to it, and whether a mapping to
   * it grants.
   *
   * @param shipType the ship type
   * @return {@code true} for a flight-ready game type
   */
  public static boolean qualifies(@NotNull ShipType shipType) {
    return qualifiesUnder(shipType, shipType.isLoanerMatrixGrants());
  }

  /**
   * Whether a ship type may be lent if a loaner matrix revision other than the applied one gave its
   * share of the concept mark, as the dry run of a pending revision reads it (REQ-HANGAR-037).
   *
   * @param shipType the ship type
   * @param matrixGrants whether that revision lists the type as granting loaners
   * @return {@code true} for a flight-ready game type under that revision
   */
  static boolean qualifiesUnder(@NotNull ShipType shipType, boolean matrixGrants) {
    return shipType.getP4kUuid() != null
        && !shipType.isP4kRetired()
        && !ConceptShips.isConceptShipUnder(shipType, matrixGrants);
  }
}
