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
 * Why an article body does not have the shape the loaner matrix read accepts (REQ-HANGAR-022); a
 * reshaped read changes nothing.
 */
public enum LoanerMatrixReshape {
  /** The body is larger than 1 MiB. */
  BODY_TOO_LARGE,
  /** The body holds no table at all, or no body at all. */
  NO_TABLE,
  /** The body holds more than one table, a nested one included. */
  TABLE_COUNT,
  /** The table's first row is not the two headers "YOUR SHIP" and "OUR LOANER(S)". */
  HEADER,
  /** The table has no row below its header. */
  NO_ROWS,
  /** The table has more than 200 rows below its header. */
  TOO_MANY_ROWS,
  /** A row does not have exactly two cells, or its ship cell is empty. */
  ROW_SHAPE,
  /** A cell or the "Last Updated" line is longer than 200 characters. */
  CELL_TOO_LONG
}
