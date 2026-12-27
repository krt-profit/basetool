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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

/** The values of the calculator a member can report as wrong (REQ-LCALC-009). */
public enum LoadoutValueKind {
  /** The damage of one discharge. */
  ALPHA,
  /** The damage per second in continuous fire. */
  NOMINAL_DPS,
  /** The damage per second of the beam weapons. */
  BEAM_DPS,
  /** The damage of the missiles, torpedoes and bombs. */
  MISSILES,
  /** The installed shield capacity. */
  SHIELD_CAPACITY,
  /** The health of the hull. */
  HULL_HEALTH,
  /** The power generated. */
  POWER_GENERATED,
  /** The power drawn. */
  POWER_DRAWN,
  /** The coolant generated. */
  COOLING_GENERATED,
  /** The coolant drawn. */
  COOLING_DRAWN,
  /** The capacity of the normal cargo hold. */
  CARGO
}
