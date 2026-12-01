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

import org.jetbrains.annotations.NotNull;

/**
 * What a ship type's status change did to its hangar ships, as a {@link ShipTypeStatusObserver}
 * reports it; the type's {@code CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED} counts it
 * (REQ-AUDIT-001).
 *
 * @param shipsSetToPledge the ships whose stored origin was set to {@code PLEDGE}
 * @param fittedCleared the ships whose fitted mark was cleared
 */
public record ConceptMarkShipCounts(int shipsSetToPledge, int fittedCleared) {

  /** The counts of a change that touched no ship. */
  public static final ConceptMarkShipCounts NONE = new ConceptMarkShipCounts(0, 0);

  /**
   * Adds the counts another observer reported for the same change.
   *
   * @param other the other observer's counts
   * @return the sum of both
   */
  @NotNull
  public ConceptMarkShipCounts plus(@NotNull ConceptMarkShipCounts other) {
    return new ConceptMarkShipCounts(
        shipsSetToPledge + other.shipsSetToPledge, fittedCleared + other.fittedCleared);
  }
}
