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

package de.greluc.krt.profit.basetool.backend.loadout.api;

/** Why a factory part counts instead of what a loadout sets on its slot (REQ-LOADOUT-044). */
public enum StandInReason {

  /** The part the loadout names is no longer one a loadout may take. */
  PART_RETIRED,

  /** The part the loadout names does not fit the slot. */
  PART_DOES_NOT_FIT,

  /** The loadout leaves the quantum drive's slot empty, and a journey needs a drive. */
  EMPTY_DRIVE_SLOT
}
