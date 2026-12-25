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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

/** What became of a fleet ship since the plan was stored (REQ-TRADE-102). */
public enum FleetChange {
  /** The mission no longer has the unit. */
  UNIT_GONE,

  /** The unit has no ship any more. */
  SHIP_REMOVED,

  /** The unit flies another ship, or its ship counts as its type since the owner left. */
  SHIP_SWAPPED,

  /** The loadout gives the ship another hold or other box sizes. */
  CAPACITY_CHANGED,

  /** The loadout gives the ship another quantum drive. */
  DRIVE_CHANGED
}
