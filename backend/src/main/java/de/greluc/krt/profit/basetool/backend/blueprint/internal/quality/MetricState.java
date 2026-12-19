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

/** The outcome of a derived weapon value (p4kx formula version 1, "Weapon projection"). */
public enum MetricState {

  /** Every input is stated and valid and the value is finite. */
  COMPLETE,

  /** An input is not stated. */
  MISSING_INPUT,

  /** An input lies outside its domain: negative, not finite, or a count or rate not positive. */
  INVALID_INPUT,

  /** The inputs are valid but the value is not finite. */
  INVALID_TARGET_VALUE
}
