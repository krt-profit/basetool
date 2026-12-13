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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

/**
 * A stat source an item has that the catalogue does not carry the values of (REQ-P4K-030): the
 * import neither derives the stats it feeds from another source nor removes their stored values.
 */
public enum P4kStatGap {

  /**
   * The weapon's ammunition: the reduced catalogue links a projectile only for the fire actions it
   * models, so a weapon without that link may still fire one.
   */
  WEAPON_AMMO,

  /** An attachable modifier the reduced catalogue lists as authored, without its values. */
  WEAPON_MODIFIER
}
