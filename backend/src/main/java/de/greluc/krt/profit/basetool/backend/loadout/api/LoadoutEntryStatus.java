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

/** How something a loadout sets stands against the current Build (REQ-LXCH-003). */
public enum LoadoutEntryStatus {
  /** It holds. */
  FITS,
  /** No rule fails, but the catalogue lacks a fact the fit rule needs; it counts. */
  UNVERIFIED,
  /** The ship has no such slot that takes an entry. */
  SLOT_GONE,
  /** The slot no longer takes the part, or the paint is none of the ship type. */
  NO_LONGER_FITS,
  /** The part or paint is retired. */
  ITEM_RETIRED
}
