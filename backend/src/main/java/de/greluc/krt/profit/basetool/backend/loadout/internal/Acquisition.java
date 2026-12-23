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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

/** How a member got the part of a slot (REQ-LOADOUT-007). Only {@link #CRAFTED} changes a value. */
public enum Acquisition {

  /** Bought in the game. */
  PURCHASED,

  /** Made from a blueprint, by whomever. */
  CRAFTED,

  /** Bought with real money, or part of such a package. */
  PLEDGE,

  /** Found or taken. */
  LOOTED,

  /** Not stated. */
  UNKNOWN
}
