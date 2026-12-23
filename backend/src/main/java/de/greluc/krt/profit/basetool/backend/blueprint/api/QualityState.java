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

/** The outcome of one target value at the chosen qualities (p4kx formula version 1). */
public enum QualityState {

  /** At least one modifier changed the value. */
  ADJUSTED,

  /** No modifier of the recipe names the value; it keeps its base. */
  UNCHANGED,

  /** A modifier's chosen range lacks a value the evaluation needs. */
  UNSUPPORTED_RANGE,

  /** A value is not finite, or a sum of summands is no exact binary64. */
  UNSUPPORTED_NUMERIC,

  /** Factors and summands, or different properties, act on the same value. */
  UNSUPPORTED_OVERLAP,

  /** A branch that is not chosen could change the value. */
  SELECTION_REQUIRED,

  /** The value's base is not stated. */
  MISSING_INPUT,

  /** The adjusted value is not finite. */
  INVALID_TARGET_VALUE
}
