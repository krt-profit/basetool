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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

/**
 * The catalogue trigger that moved a ship type's concept-ship mark, recorded as the {@code cause}
 * of {@code CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED} (REQ-P4K-081, REQ-AUDIT-001).
 */
public enum ConceptMarkCause {

  /** An administrator's concept-ship override. */
  OVERRIDE,

  /**
   * The loaner matrix: a revision applied, or a ship text's mapping changed under the applied one,
   * by an administrator or by a ship-type merge.
   */
  MATRIX,

  /**
   * The P4K catalogue: an import or a review resolution gave a ship type the matrix marks a P4K
   * GUID, or took it away.
   */
  P4K
}
