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

package de.greluc.krt.profit.basetool.backend.blueprint.internal.quality;

/** Why the chosen qualities yield no crafted values at all (p4kx formula version 1). */
public enum QualityRejection {

  /** A quality is no integer from 0 through 1000. */
  INVALID_QUALITY,

  /** Two qualities name the same position. */
  DUPLICATE_SLOT,

  /** A quality names a position that is not active in the chosen branch. */
  UNKNOWN_SLOT
}
