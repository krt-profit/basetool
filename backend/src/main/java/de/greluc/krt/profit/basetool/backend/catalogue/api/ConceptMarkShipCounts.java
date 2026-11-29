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
 * What a moved concept mark did to the hangar ships of one ship type, which the type's {@code
 * CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED} event counts (REQ-AUDIT-001).
 *
 * @param shipsSetToPledge the ships whose stored origin was set to {@code PLEDGE}
 * @param fittedCleared the ships whose fitted mark was cleared
 */
public record ConceptMarkShipCounts(int shipsSetToPledge, int fittedCleared) {

  /** The counts of a mark that changed no ship. */
  public static final ConceptMarkShipCounts NONE = new ConceptMarkShipCounts(0, 0);
}
