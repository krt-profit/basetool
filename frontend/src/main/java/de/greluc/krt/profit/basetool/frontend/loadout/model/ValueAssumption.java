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

/**
 * An assumption that makes a value an estimate until the formula contract confirms it; a value that
 * rests on none is evidenced (REQ-LCALC-001).
 */
public enum ValueAssumption {

  /** Crafting quality changes a ship weapon's fire rate as it does a personal weapon's. */
  SHIP_WEAPON_FIRE_RATE,

  /**
   * Each repetition of a sequence's step fires once and advances after its delay, the last one
   * included; triggers and restarts add no time.
   */
  SEQUENCE_TIMING,

  /**
   * A part the export mounts without defining it, such as a display or a window, draws neither
   * power nor coolant.
   */
  UNDEFINED_PART_DRAWS_NOTHING,

  /** A shield's six ranges follow the order of the damage types of {@code GameItemFact}. */
  SHIELD_DAMAGE_TYPES
}
