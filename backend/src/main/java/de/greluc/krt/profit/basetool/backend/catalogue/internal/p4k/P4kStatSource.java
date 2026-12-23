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
 * A dataset an item's stats are read from, the unit {@link P4kItemStats} keeps a value origin for
 * (REQ-P4K-085).
 */
public enum P4kStatSource {

  /** The item's weapon action graph: fire actions, beams, the tractor beam and the fire modes. */
  WEAPON_ACTIONS,

  /** The item's ammunition selections, which name the ammunition its stats take. */
  AMMO_SELECTIONS,

  /** The item's base values per fire mode and ammunition. */
  COMBAT_BASES,

  /** The ammunition records the item's selections and fire modes name. */
  AMMUNITION,

  /** The item's shield generator. */
  SHIELD,

  /** The item's quantum drive. */
  QUANTUM_DRIVE,

  /** The item's resource flows, a power plant's power and a cooler's coolant. */
  RESOURCE_FLOWS,

  /** The item's suit armour, which links its damage resistance macro. */
  SUIT_ARMOR,

  /** The damage resistance macro the item's suit armour links. */
  DAMAGE_RESISTANCE,

  /** The item's clothing resistances. */
  CLOTHING,

  /** The item's radar. */
  RADAR,

  /** The item's attachable modifiers. */
  MODIFIER,

  /** The item's health. */
  DURABILITY,

  /** The item's vehicle armour, read into item facts only (REQ-P4K-111). */
  VEHICLE_ARMOR
}
