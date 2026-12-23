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

package de.greluc.krt.profit.basetool.backend.travel.api;

/** Why a drive's values are an estimate (REQ-TRADE-016). */
public enum DriveEstimate {

  /** The median of the complete drives of the size stands in for missing or implausible values. */
  SUBSTITUTE_VALUES,

  /** The factory drive stands in for a loadout entry the catalogue no longer knows. */
  STALE_LOADOUT_ENTRY,

  /** The factory drive stands in for a drive slot the loadout leaves empty. */
  EMPTY_LOADOUT_SLOT
}
