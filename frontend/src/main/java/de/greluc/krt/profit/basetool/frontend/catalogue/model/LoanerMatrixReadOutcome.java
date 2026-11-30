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
 * What one read of the RSI loaner article came to; the constant names are the backend's
 * (REQ-HANGAR-025).
 */
public enum LoanerMatrixReadOutcome {
  /** The article changed and a new revision was kept. */
  NEW_REVISION,

  /** The article is the revision read last. */
  UNCHANGED,

  /** The article's table has another shape; nothing was taken over. */
  RESHAPED,

  /** The article could not be read; nothing was taken over. */
  FAILED
}
