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

/** The equipment a slot of a ship loadout takes, one constant per port type (REQ-LOADOUT-029). */
public enum LoadoutSlotKind {

  /** A gun. */
  WEAPON_GUN,

  /** A turret or gimbal mount. */
  TURRET,

  /** A manned or remote turret on its base. */
  TURRET_BASE,

  /** A turret for tools. */
  UTILITY_TURRET,

  /** A tractor beam. */
  TRACTOR_BEAM,

  /** A mining laser. */
  WEAPON_MINING,

  /** A mining module. */
  MINING_MODIFIER,

  /** A salvage head. */
  SALVAGE_HEAD,

  /** A salvage module. */
  SALVAGE_MODIFIER,

  /** An EMP generator. */
  EMP,

  /** A quantum interdiction generator. */
  QUANTUM_INTERDICTION_GENERATOR,

  /** A missile rack. */
  MISSILE_LAUNCHER,

  /** A missile rack of a ground vehicle. */
  GROUND_VEHICLE_MISSILE_LAUNCHER,

  /** A bomb rack. */
  BOMB_LAUNCHER,

  /** A missile or torpedo. */
  MISSILE,

  /** A bomb. */
  BOMB,

  /** A shield generator. */
  SHIELD,

  /** A power plant. */
  POWER_PLANT,

  /** A cooler. */
  COOLER,

  /** A quantum drive. */
  QUANTUM_DRIVE,

  /** A jump drive. */
  JUMP_DRIVE,

  /** A flight controller. */
  FLIGHT_CONTROLLER,

  /** A radar. */
  RADAR,

  /** A life support generator. */
  LIFE_SUPPORT_GENERATOR,

  /** A ship module. */
  MODULE
}
